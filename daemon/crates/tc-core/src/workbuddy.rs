//! WorkBuddy / CodeBuddy check-in + credential lifecycle — port of
//! `tasks/wb_common.rs` (headers, fingerprints, region routing, refresh) and
//! `tasks/wb_checkin.rs` (status → do → 401-refresh-once-retry → reward
//! tolerant parsing → balance-diff fallback).
//!
//! Simplifications vs desktop (documented, behavior-preserving where it
//! matters): no desktop auth-file double source (the module store is the only
//! source), no cross-process named mutex (single daemon), WB-credits-domain
//! balance layer omitted (billing meter diff retained).

use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::config::AppConfig;
use crate::envelope::dig;
use crate::events::{Event, Sink};
use crate::http;
use crate::store::{Account, CreditRecord, Store, APP_WB};
use crate::util::sha256_hex;

// ── constants (port of wb_common) ────────────────────────────────────────────

/// Desktop UA must carry a version — bare "WorkBuddy" is detected as "-" in
/// the personal-center request log (issue #48, a detectable fingerprint).
/// v0.5.49 对齐上游 wb_common::WB_DESKTOP_UA：上游实测桌面端 5.8.4，旧值 5.5.6
/// 已是淘汰版本，与在网客户端主流版本偏离本身是弱风控特征（P4）。
pub const WB_DESKTOP_UA: &str = "WorkBuddy/5.8.4";

pub const BILLING_BASE_CN: &str = "https://www.codebuddy.cn";
pub const BILLING_BASE_GLOBAL: &str = "https://www.workbuddy.ai";
pub const REFRESH_URL: &str = "https://www.codebuddy.cn/v2/plugin/auth/token/refresh";

pub fn is_global_region(domain: &str) -> bool {
    domain.contains(".workbuddy.ai")
}

pub fn region_billing_base(domain: &str) -> &'static str {
    if is_global_region(domain) {
        BILLING_BASE_GLOBAL
    } else {
        BILLING_BASE_CN
    }
}

/// Domain dual-probe: main base first, fallback second.
pub fn billing_bases(domain: &str) -> [&'static str; 2] {
    let main = region_billing_base(domain);
    let alt = if main == BILLING_BASE_CN { BILLING_BASE_GLOBAL } else { BILLING_BASE_CN };
    [main, alt]
}

/// Account-stable device fingerprint (port of `derive_device_fingerprint`):
/// sha256("wb-fingerprint:{kind}:{uid}") first 16 bytes → 32 hex chars.
pub fn derive_device_fingerprint(uid: &str, kind: &str) -> Option<String> {
    if uid.trim().is_empty() {
        return None;
    }
    Some(sha256_hex(&format!("wb-fingerprint:{kind}:{uid}"))[..32].to_string())
}

/// refresh token 指纹（上游 issue #312 P2 `rt_fp12`）：sha256 前 6 字节 → 12 位小写 hex。
/// 用于刷新链日志与重登原因的「RT 轮换挤兑」诊断——对照 fp 序列可判定 RT 是否被
/// 非本工具一方（官方客户端/他机/其他网关工具）刷新轮换；绝不落 RT 明文。
pub fn rt_fp12(rt: &str) -> String {
    sha256_hex(rt)[..12].to_string()
}

// ── creds ────────────────────────────────────────────────────────────────────

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct Creds {
    #[serde(default)]
    pub access_token: String,
    #[serde(default)]
    pub refresh_token: String,
    #[serde(default)]
    pub expires_at_ms: Option<i64>,
    #[serde(default)]
    pub refresh_expires_at_ms: Option<i64>,
    #[serde(default)]
    pub uid: String,
    #[serde(default)]
    pub domain: String,
    #[serde(default)]
    pub nickname: String,
    #[serde(default)]
    pub edition: String,
}

impl Creds {
    pub fn from_account(a: &Account) -> Creds {
        Creds {
            access_token: a.access_token.clone().unwrap_or_default(),
            refresh_token: a.refresh_token.clone().unwrap_or_default(),
            expires_at_ms: a.access_token_expires_at.map(|s| s * 1000),
            refresh_expires_at_ms: a.refresh_token_expires_at.map(|s| s * 1000),
            uid: a.user_id.clone(),
            domain: a.domain.clone().unwrap_or_default(),
            nickname: a.name.clone(),
            edition: String::new(),
        }
    }
}

/// Auth headers (port of `build_auth_headers`): Bearer + X-User-Id + stable
/// machine/session fingerprints + X-Domain; web_platform adds X-Client-Platform.
pub fn build_auth_headers(
    cfg: &AppConfig,
    creds: &Creds,
    web_platform: bool,
) -> Vec<(String, String)> {
    let mut h = vec![
        ("Authorization".to_string(), format!("Bearer {}", creds.access_token)),
        ("User-Agent".to_string(), WB_DESKTOP_UA.to_string()),
        ("Content-Type".to_string(), "application/json".to_string()),
    ];
    if creds.uid.is_empty() {
        h.push(("X-No-User-Id".to_string(), "1".to_string()));
    } else {
        h.push(("X-User-Id".to_string(), creds.uid.clone()));
        if let Some(mid) = derive_device_fingerprint(&creds.uid, "machine") {
            h.push(("X-Machine-ID".to_string(), mid));
        }
        if let Some(sid) = derive_device_fingerprint(&creds.uid, "session") {
            h.push(("X-Session-ID".to_string(), sid));
        }
    }
    if !creds.domain.is_empty() {
        h.push(("X-Domain".to_string(), creds.domain.clone()));
    }
    if web_platform {
        h.push(("X-Client-Platform".to_string(), "web".to_string()));
    }
    cfg.apply_overrides("wb", &mut h);
    h
}

// ── refresh (F-09) ───────────────────────────────────────────────────────────

/// Refresh failure taxonomy (port of `RefreshFail`): only `Auth` may mark
/// needs_relogin — network failures must not kill credentials.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RefreshFail {
    NoRefreshToken,
    /// 网络不可达 / 5xx / 429 限流 / 408 超时（瞬态，不标记重登录）
    Network,
    /// 真凭证级 4xx（401/403/400 invalid_grant 等）拒绝：refresh token 已失效
    Auth,
    /// 200 但响应无 accessToken / 非 JSON（响应结构异常，不标记重登录）
    BadResponse,
}

/// 非 200 HTTP 状态 → 刷新失败分类（移植上游 classify_refresh_status，2026-12-24 A）：
/// 429（限流）/408（请求超时）归 Network 瞬态——若归 Auth 会被置位链升级为不可逆
/// needs_relogin，上游 refresh 端点限流时全池健康账号被误杀。其余 4xx 归 Auth，
/// 5xx 及其余非 200 状态归 Network。
pub fn classify_refresh_status(status: i32) -> RefreshFail {
    if status == 429 || status == 408 {
        RefreshFail::Network
    } else if (400..500).contains(&status) {
        RefreshFail::Auth
    } else {
        RefreshFail::Network
    }
}

/// refresh 失败是否凭证级永久失效（上游 refresh_fail_permanent）：仅 Auth 与
/// NoRefreshToken 归永久；Network / BadResponse 属瞬态，保留重试窗口。
pub fn refresh_fail_permanent(f: RefreshFail) -> bool {
    matches!(f, RefreshFail::Auth | RefreshFail::NoRefreshToken)
}

/// POST plugin refresh (X-Refresh-Token only allowed on this endpoint).
/// New expires fields backfilled from expiresIn/refreshExpiresIn seconds.
/// Third item = upstream `error`/`error_description` detail (issue #118，经脱敏；
/// 仅 Auth 携带，瞬态 Network/BadResponse 一律 None，避免文案误导用户去重登).
/// `store` 提供时把非 200 / 200 非 JSON 原始响应脱敏落入 checkin.log（上游 3.9.15
/// log_upstream_response_detail 口径）。成功时 fail 槽沿用上游 _ex 的 NoRefreshToken
/// 占位，消费方按 new.is_some() 先判成功（或取 fail_out）。
/// 同时按上游 issue #312 P2 把刷新被拒（Auth）的提交 RT 指纹与刷新成功的 RT 轮换
/// 指纹序列落入 checkin.log（仅 12 位哈希前缀，不落明文）。
pub fn refresh_token_once_ex(
    agent: &ureq::Agent,
    creds: &Creds,
    store: Option<&Store>,
) -> (Option<Creds>, RefreshFail, Option<String>) {
    if creds.refresh_token.is_empty() {
        return (None, RefreshFail::NoRefreshToken, None);
    }
    let mut h = build_auth_headers(&crate::config::AppConfig::default(), creds, false);
    h.push(("X-Refresh-Token".to_string(), creds.refresh_token.clone()));
    h.push(("X-Auth-Refresh-Source".to_string(), "workbuddy".to_string()));
    let (status, body, _raw) = http::post_json(agent, REFRESH_URL, &h, &json!({}));
    if status == 0 {
        return (None, RefreshFail::Network, None);
    }
    if status != 200 {
        if let Some(s) = store {
            http::log_upstream_response_detail(s, "wb_refresh", status, &_raw);
        }
        let fail = classify_refresh_status(status);
        let detail = if matches!(fail, RefreshFail::Auth) {
            if let Some(s) = store {
                let who = if creds.uid.is_empty() { "unknown" } else { creds.uid.as_str() };
                s.append_checkin_log(&format!(
                    "wb: 账号 {who} 刷新被拒（HTTP {status}），提交 RT fp={}——若刚轮换即失效，排查官方客户端/他机/其他工具同号登录",
                    rt_fp12(&creds.refresh_token)
                ));
            }
            refresh_fail_detail(body.as_ref(), &_raw)
        } else {
            None // 瞬态结论不携带上游细节，调用方走「稍后自动重试」干净文案
        };
        return (None, fail, detail);
    }
    let Some(body) = body else {
        if let Some(s) = store {
            http::log_upstream_response_detail(s, "wb_refresh 200-non-json", 200, &_raw);
        }
        return (None, RefreshFail::BadResponse, None);
    };
    let acc = dig(&body, &["accessToken"]).and_then(|v| v.as_str()).unwrap_or("").to_string();
    if acc.is_empty() {
        return (None, RefreshFail::BadResponse, None);
    }
    let now_ms = chrono::Utc::now().timestamp_millis();
    let mut out = creds.clone();
    out.access_token = acc;
    let ref_tok = dig(&body, &["refreshToken"]).and_then(|v| v.as_str()).unwrap_or("").to_string();
    if !ref_tok.is_empty() && ref_tok != creds.refresh_token {
        if let Some(s) = store {
            let who = if creds.uid.is_empty() { "unknown" } else { creds.uid.as_str() };
            s.append_checkin_log(&format!(
                "wb: 账号 {who} 刷新成功，RT 已轮换 fp {}→{}",
                rt_fp12(&creds.refresh_token),
                rt_fp12(&ref_tok)
            ));
        }
        out.refresh_token = ref_tok;
    } else if !ref_tok.is_empty() {
        out.refresh_token = ref_tok;
    }
    // v0.5.28（上游第五/六轮收敛）：expiresIn/refreshExpiresIn 宽容解析——
    // 负值/0 会算出过去时刻的 exp_ms 覆盖旧有效值（池恒过期、每轮必刷），
    // 数字串属字段漂移；非法形态返回 None 表示「到期未知」，不覆盖旧值。
    out.expires_at_ms = dig(&body, &["expiresIn"])
        .and_then(|v| expires_in_secs(&v))
        .map(|e| now_ms + e * 1000);
    out.refresh_expires_at_ms = dig(&body, &["refreshExpiresIn"])
        .and_then(|v| expires_in_secs(&v))
        .map(|e| now_ms + e * 1000);
    (Some(out), RefreshFail::NoRefreshToken, None)
}

/// expiresIn/refreshExpiresIn 秒数宽容解析：数字或数字字符串；仅接受
/// `0 < s < 10 年`——负值/0 算出过去时刻、异常大值属字段漂移，一律 None。
pub fn expires_in_secs(v: &Value) -> Option<i64> {
    const TEN_YEARS_SECS: i64 = 10 * 365 * 24 * 3600;
    let s = v
        .as_i64()
        .or_else(|| v.as_str().and_then(|x| x.trim().parse::<i64>().ok()))?;
    if s > 0 && s < TEN_YEARS_SECS {
        Some(s)
    } else {
        None
    }
}

/// 上游失败详情透传（issue #118）：取 `error` / `error_description` / `message`，
/// 按上游 refresh_fail_detail 合并去重（另含 msg / errorMessage / description），
/// JSON 无识别字段时回退原文（先净化再按字符截断 ≤160，防中文多字节 panic）。
pub fn refresh_fail_detail(parsed: Option<&Value>, raw: &str) -> Option<String> {
    let collapse = |s: &str| s.split_whitespace().collect::<Vec<_>>().join(" ");
    if let Some(v) = parsed {
        let mut parts: Vec<&str> = Vec::new();
        for k in [
            "error",
            "error_description",
            "message",
            "msg",
            "errorMessage",
            "description",
        ] {
            if let Some(s) = v
                .get(k)
                .and_then(Value::as_str)
                .map(str::trim)
                .filter(|s| !s.is_empty())
            {
                if !parts.contains(&s) {
                    parts.push(s);
                }
            }
        }
        if !parts.is_empty() {
            return Some(http::sanitize_upstream_body_for_log(&collapse(&parts.join(": "))));
        }
    }
    let raw_c = collapse(raw.trim());
    if raw_c.is_empty() {
        return None;
    }
    let sanitized = http::sanitize_upstream_body_for_log(&raw_c);
    let cut = sanitized
        .char_indices()
        .nth(160)
        .map(|(i, _)| i)
        .unwrap_or(sanitized.len());
    Some(sanitized[..cut].to_string())
}

/// 上游错误细节 → 用户可读处置提示（上游 refresh_fail_hint，issue #118）：
/// 封禁/限制关键词优先于会话失效词（防混合文案被误安抚为「重登可恢复」）；
/// 其次 `revoked`/`rotated` 整族吊销单列（issue #312：常见于 RT 轮换挤兑/设备校验，
/// 直接重登而不先断其他刷新源会再次被吊销）；不含 forbidden（WAF/HTTP 403 拦截页
/// 普遍含该词，避免误判封禁）。
pub fn refresh_fail_hint(detail: &str) -> &'static str {
    let d = detail.to_ascii_lowercase();
    if d.contains("disabled")
        || d.contains("banned")
        || d.contains("suspended")
        || d.contains("blocked")
    {
        "疑似账号被禁用/限制，请到官方平台确认"
    } else if d.contains("revoked") || d.contains("rotated") {
        "refresh token 已被服务端吊销（多见于 RT 轮换挤兑或设备校验拦截）：先确认该账号没有同时在官方客户端/其他机器/其他工具中登录刷新，断开其他刷新源后再重新登录"
    } else if d.contains("invalid_grant") || d.contains("session") || d.contains("token is not active") {
        "服务端会话已失效（被迫下线，非账号封禁），重新登录即可恢复"
    } else {
        "refresh token 已被服务端拒绝，重新登录或重新导入凭证可恢复"
    }
}

/// 识别 APISIX/openresty 边缘网关返回的 HTML 401（上游 #278 is_edge_html_401）：
/// HTML 文档特征与网关指纹/标题必须同现——这类 401 是请求形态被上游风控拒绝，
/// 而非账号 token 失效，不得据此走刷新失败置位 needs_relogin。
pub fn is_edge_html_401(status: i32, raw: &str) -> bool {
    if status != 401 {
        return false;
    }
    let b = raw.to_ascii_lowercase();
    let html_doc = b.contains("<html") || b.contains("<!doctype html");
    let gw_fp = b.contains("openresty") || b.contains("apisix");
    html_doc && (gw_fp || b.contains("authorization required"))
}

/// 近期 401 探活观察窗口（上游 issue #298 P3：6 小时）。
pub const WB_401_PROBE_WINDOW_SECS: i64 = 6 * 3600;

/// 窗口内观测过 401 → AT 即使本地显示剩余有效期充足也可能已被服务端吊销，
/// 惰性续期门放行一次真刷新探活（成功=自愈清标记，Auth 失败=置位重登）。
pub fn recent_wb_401(last_401_at: Option<i64>, now_secs: i64) -> bool {
    last_401_at
        .map(|ts| now_secs - ts < WB_401_PROBE_WINDOW_SECS)
        .unwrap_or(false)
}

/// Lazy renewal gate (port of `lazy_renew_skippable`): access_token remaining
/// > lazy_hours → skip refresh (fewer upstream token fetches).
pub fn lazy_renew_skippable(expires_at_ms: Option<i64>, lazy_hours: i64, now_ms: i64) -> bool {
    match expires_at_ms {
        Some(exp) => {
            let remain_h = (exp - now_ms) as f64 / 3_600_000.0;
            remain_h > lazy_hours as f64
        }
        None => false, // unknown expiry → try refresh path
    }
}

// ── endpoints (port of wb_checkin urls / status / do) ────────────────────────

struct Urls {
    base: &'static str,
    checkin_status: String,
    checkin_status_old: String,
    checkin_do: String,
}

fn urls_for(base: &'static str) -> Urls {
    Urls {
        base,
        checkin_status: format!("{base}/v2/billing/meter/checkin-activity-status"),
        checkin_status_old: format!("{base}/v2/billing/meter/checkin-status"),
        checkin_do: format!("{base}/v2/billing/meter/daily-checkin"),
    }
}

impl Urls {
    fn alt(&self) -> Urls {
        let [main, alt_b] = billing_bases("");
        let alt = if main == self.base { alt_b } else { main };
        urls_for(alt)
    }
}

fn s_of(v: Option<&Value>) -> String {
    v.and_then(Value::as_str).unwrap_or("").to_string()
}

/// python bool() semantics (0/""/null/false → false, else true).
fn py_truthy(v: Option<&Value>) -> bool {
    match v {
        None | Some(Value::Null) => false,
        Some(Value::Bool(b)) => *b,
        Some(Value::Number(n)) => n.as_f64().map_or(true, |f| f != 0.0),
        Some(Value::String(s)) => !s.is_empty(),
        Some(Value::Array(a)) => !a.is_empty(),
        Some(Value::Object(_)) => true,
    }
}

fn num_or_none(v: Option<&Value>) -> Option<f64> {
    let v = v?;
    match v {
        Value::Bool(_) => None,
        Value::Number(n) => n.as_f64(),
        Value::String(s) => s.trim().parse::<f64>().ok(),
        _ => None,
    }
}

/// Recursive reward deep-dig: numeric fields whose key hints a reward
/// (deliberately excludes balance/total/remaining — never mistake the
/// account balance for this round's reward).
fn deep_reward_dig(v: &Value, depth: usize) -> Option<f64> {
    if depth > 4 {
        return None;
    }
    const HINTS: [&str; 10] = [
        "reward", "integral", "score", "bonus", "earn", "gain", "obtain", "add", "claim", "credit",
    ];
    match v {
        Value::Object(m) => {
            for (k, val) in m {
                let kl = k.to_ascii_lowercase();
                if HINTS.iter().any(|h| kl.contains(h)) {
                    if let Some(n) = num_or_none(Some(val)) {
                        return Some(n);
                    }
                }
                if let Some(n) = deep_reward_dig(val, depth + 1) {
                    return Some(n);
                }
            }
            None
        }
        Value::Array(a) => a.iter().find_map(|x| deep_reward_dig(x, depth + 1)),
        _ => None,
    }
}

/// Today checked-in? New path falls back to old path. → (checked, status_ok)
fn checkin_status(
    agent: &ureq::Agent,
    store: &Store,
    headers: &[(String, String)],
    urls: &Urls,
) -> (Option<bool>, bool) {
    for url in [&urls.checkin_status, &urls.checkin_status_old] {
        let (status, body, raw) = http::post_json(agent, url, headers, &json!({}));
        if status == 401 {
            if is_edge_html_401(status, &raw) {
                http::log_upstream_response_detail(store, "wb_checkin status edge401", status, &raw);
                continue; // 边缘网关风控 HTML 401：不当凭证失效，尝试旧路径/执行链
            }
            return (None, false);
        }
        if status == 200 {
            if let Some(b) = body.as_ref().filter(|b| b.is_object()) {
                let mut v = dig(&b, &["today_checked_in", "todayCheckedIn", "checked_in", "checkedIn"]);
                if v.is_none() {
                    v = dig(&b, &["checked", "is_checked"]);
                }
                if let Some(v) = v {
                    return (Some(py_truthy(Some(v))), true);
                }
                return (None, true); // 200 but field missing: unknown, not fatal
            }
            if body.is_none() {
                http::log_upstream_response_detail(store, "wb_checkin status 200-non-json", 200, &raw);
            }
        } else if status != 0 {
            http::log_upstream_response_detail(store, "wb_checkin status", status, &raw);
        }
        // other statuses try the old path
    }
    (None, false)
}

fn delayed_credit_pending(body: &Value) -> bool {
    py_truthy(dig(body, &["credit_delayed", "creditDelayed"]))
}

/// Execute check-in → (kind, message, reward, delayed, dbg_keys).
/// kind ∈ success / already / fail / auth (caller refreshes + retries once);
/// delayed = credit_delayed 真值次日到账（上游 issue #180，跳过当场差值兜底与误报）；
/// 边缘网关 HTML 401 归 fail 不归 auth（#278：风控拦截非凭证失效）。
#[allow(clippy::type_complexity)]
fn checkin_do(
    agent: &ureq::Agent,
    store: &Store,
    headers: &[(String, String)],
    urls: &Urls,
) -> (String, String, Option<f64>, bool, Option<String>) {
    let (mut status, mut body, mut raw) = http::post_json(agent, &urls.checkin_do, headers, &json!({}));
    if status == 0 {
        let alt = urls.alt().checkin_do;
        if alt != urls.checkin_do {
            let r = http::post_json(agent, &alt, headers, &json!({}));
            status = r.0;
            body = r.1;
            raw = r.2;
        }
    }
    if is_edge_html_401(status, &raw) {
        http::log_upstream_response_detail(store, "wb_checkin daily-checkin edge401", status, &raw);
        return (
            "fail".into(),
            "边缘网关拦截（HTTP 401 HTML，疑似请求风控而非凭证失效，稍后重试）".into(),
            None,
            false,
            None,
        );
    }
    if status == 401 {
        return ("auth".into(), "登录态失效（401）".into(), None, false, None);
    }
    let code: Option<i64> = body
        .as_ref()
        .and_then(|b| b.get("code"))
        .and_then(Value::as_i64)
        .or_else(|| body.as_ref().and_then(|b| dig(b, &["code"])).and_then(Value::as_i64));
    let message = body.as_ref().and_then(|b| dig(b, &["message", "msg"])).map(|v| s_of(Some(v)));
    if status == 0 {
        let head: String = raw.chars().take(120).collect();
        return ("fail".into(), format!("网络不可达: {head}"), None, false, None);
    }
    if (200..=201).contains(&status) || code.is_some_and(|c| c == 0 || c == 200) {
        if status == 200 && body.is_none() {
            http::log_upstream_response_detail(store, "wb_checkin daily-checkin 200-non-json", 200, &raw);
        }
        let reward = body.as_ref().and_then(|b| {
            num_or_none(dig(
                b,
                &[
                    "reward", "credits", "credit", "points", "amount", "integral", "score", "bonus",
                    "reward_amount", "add_integral", "addCredits", "earned",
                ],
            ))
            .or_else(|| deep_reward_dig(b, 0))
        });
        let delayed = reward.is_none() && body.as_ref().is_some_and(delayed_credit_pending);
        let dbg_keys = if reward.is_none() && !delayed {
            body.as_ref().map(|b| {
                let mut paths = Vec::new();
                collect_key_paths(b, "", 0, &mut paths);
                paths.join(" | ")
            })
        } else {
            None
        };
        return ("success".into(), "签到成功".into(), reward, delayed, dbg_keys);
    }
    // already-checked-in tolerance (F-15): code:10001 / message contains 已签到 / repeat
    let msg_low = message.as_deref().unwrap_or("").to_ascii_lowercase();
    if code == Some(10001)
        || ["已签到", "repeat", "already"].iter().any(|k| msg_low.contains(k))
    {
        return ("already".into(), "今日已签到".into(), None, false, None);
    }
    if status != 0 {
        http::log_upstream_response_detail(store, "wb_checkin daily-checkin", status, &raw);
    }
    let head: String = raw.chars().take(120).collect();
    let shown = message
        .filter(|m| !m.is_empty())
        .unwrap_or_else(|| if head.is_empty() { format!("HTTP {status}") } else { head });
    (
        "fail".into(),
        format!("{shown}（code={}）", code.map(|c| c.to_string()).unwrap_or_else(|| "None".into())),
        None,
        false,
        None,
    )
}

/// Collect JSON key paths (depth/count capped; keys only, never values —
/// diagnostics must not leak sensitive payloads).
fn collect_key_paths(v: &Value, prefix: &str, depth: usize, out: &mut Vec<String>) {
    if depth > 6 || out.len() >= 40 {
        return;
    }
    match v {
        Value::Object(m) => {
            for (k, val) in m {
                let p = if prefix.is_empty() { k.clone() } else { format!("{prefix}.{k}") };
                out.push(p.clone());
                collect_key_paths(val, &p, depth + 1, out);
            }
        }
        Value::Array(a) => {
            for (i, x) in a.iter().enumerate().take(3) {
                collect_key_paths(x, &format!("{prefix}[{i}]"), depth + 1, out);
            }
        }
        _ => {}
    }
}

/// Billing-meter balance query (for reward-by-diff fallback). None on failure.
fn fetch_balance(agent: &ureq::Agent, headers: &[(String, String)], base: &str) -> Option<f64> {
    let path = "/billing/meter/get-user-resource-summary";
    let (mut status, mut body, _raw) =
        http::post_json(agent, &format!("{base}{path}"), headers, &json!({}));
    if status == 0 {
        let alt = if base == BILLING_BASE_CN { BILLING_BASE_GLOBAL } else { BILLING_BASE_CN };
        if alt != base {
            let r = http::post_json(agent, &format!("{alt}{path}"), headers, &json!({}));
            status = r.0;
            body = r.1;
        }
    }
    if status != 200 {
        return None;
    }
    let b = body?;
    num_or_none(dig(&b, &["RemainingCapacity", "remaining", "TotalRemaining", "Balance", "balance"]))
}

// ── round ────────────────────────────────────────────────────────────────────

/// One WorkBuddy round (port of `run_checkin_round` core): serial accounts,
/// 401 → refresh-once → single retry (never a second refresh, F-09),
/// needs_relogin marked only on confirmed credential death.
/// v0.5.49 上游同步（M16 回提 + issue #298 + 2026-12-24 审查批）：
/// - 失败事件显式 `permanent` 字段（RefreshFail::Auth/NoRefreshToken、刷新后仍 401、
///   needs_relogin 跳过、无凭证 → true；Network/BadResponse/业务失败 → false）；
///   `done` 单列 `permanent_failed`，调度层不再对死号全天重试；
/// - 近期 401 探活旁路：窗口内观测过 401 的账号绕过 lazy 门强制刷新探活，续期段
///   遇到 Auth 拒绝直接置位 needs_relogin，瞬态失败不误标、继续用现有 AT 试签；
/// - 边缘网关 HTML 401 走普通可重试 fail，不进入刷新判死链。
pub fn run_round(store: &Store, cfg: &AppConfig, sink: &mut dyn Sink) -> Value {
    let accounts_file = store.accounts();
    let accounts: Vec<Account> = accounts_file
        .accounts
        .iter()
        .filter(|a| a.app == APP_WB && a.enabled)
        .cloned()
        .collect();
    let agent = http::agent(30);
    let lazy_hours = 24i64;
    let mut ok = 0usize;
    let mut already = 0usize;
    let mut failed = 0usize;
    let mut permanent_failed = 0usize;
    let mut state = store.state();
    let mut accounts_file_mut = accounts_file.clone();

    sink.emit(&Event::start(accounts.len()));

    for (i, acc) in accounts.iter().enumerate() {
        if i > 0 && cfg.account_gap_secs > 0 {
            // P4 防风控：间隔叠加 0.5–1.5× 抖动，打散固定节奏（上游移植）
            std::thread::sleep(std::time::Duration::from_secs(
                crate::util::jittered_gap_secs(cfg.account_gap_secs),
            ));
        }
        let idx = i + 1;
        let aid = acc.user_id.clone();
        let name = if acc.name.is_empty() { aid.chars().take(8).collect() } else { acc.name.clone() };

        if acc.needs_relogin {
            failed += 1;
            permanent_failed += 1;
            emit_wb_fail(sink, idx, &aid, &name, "需重新登录，已跳过", true);
            continue;
        }
        let mut creds = Creds::from_account(acc);
        if creds.access_token.is_empty() {
            failed += 1;
            permanent_failed += 1;
            emit_wb_fail(sink, idx, &aid, &name, "无可用凭证（no_credential）", true);
            continue;
        }
        // lazy refresh gate + 近期 401 探活旁路（issue #298 P3）
        let now_ms = chrono::Utc::now().timestamp_millis();
        let now_s = now_ms / 1000;
        let cur_401_at = accounts_file_mut
            .accounts
            .iter()
            .find(|a| a.app == APP_WB && a.user_id == aid)
            .and_then(|a| a.last_401_at)
            .or(acc.last_401_at);
        let suspicious_401 = recent_wb_401(cur_401_at, now_s);
        let expired_no_rt = matches!(creds.expires_at_ms, Some(exp) if exp <= now_ms)
            && creds.refresh_token.is_empty();
        if expired_no_rt || (suspicious_401 && creds.refresh_token.is_empty()) {
            let reason = if expired_no_rt {
                "凭证已过期且无 refreshToken（不可自愈），需重新登录"
            } else {
                "近期观测到 401 且无 refreshToken（不可自愈），需重新登录"
            };
            mark_needs_relogin(store, &mut accounts_file_mut, &aid, reason);
            failed += 1;
            permanent_failed += 1;
            emit_wb_fail(sink, idx, &aid, &name, reason, true);
            continue;
        }
        if (!lazy_renew_skippable(creds.expires_at_ms, lazy_hours, now_ms) || suspicious_401)
            && !creds.refresh_token.is_empty()
        {
            let (new_opt, fail_kind, detail) = refresh_token_once_ex(&agent, &creds, Some(store));
            if let Some(new) = new_opt {
                persist_creds(store, &mut accounts_file_mut, &aid, &new);
                creds = new;
            } else if refresh_fail_permanent(fail_kind) {
                // issue #298 P1-2：续期段凭证级失败也在此置位 needs_relogin
                // （NoRefreshToken 仅近期有 401 证据才走到这里，无 401 的无 RT 未过期
                // 账号不受 lazy 门触发或沿用原凭证试签）。
                let mut reason = "凭证刷新被上游拒绝（凭证级失效），需重新登录".to_string();
                if let Some(d) = detail.as_deref() {
                    reason.push_str(&format!("；上游: {d}（{}）", refresh_fail_hint(d)));
                }
                // issue #312 P2：提交的 RT 指纹落原因（挤兑诊断锚点，不落明文）。
                // 无 RT 时不落空串哈希噪声；位于「；上游:」后不影响主干去重。
                if !creds.refresh_token.is_empty() {
                    reason.push_str(&format!("；提交 RT fp={}", rt_fp12(&creds.refresh_token)));
                }
                mark_needs_relogin(store, &mut accounts_file_mut, &aid, &reason);
                let message = match detail.as_deref() {
                    Some(d) => format!("凭证刷新被上游拒绝，需重新登录；上游: {d}（{}）", refresh_fail_hint(d)),
                    None => reason,
                };
                failed += 1;
                permanent_failed += 1;
                emit_wb_fail(sink, idx, &aid, &name, &message, true);
                continue;
            } else {
                store.append_checkin_log(&format!(
                    "wb: 账号 {aid} 凭证预刷新暂时失败（{fail_kind:?}），沿用现有凭证尝试签到"
                ));
            }
        }

        let base = region_billing_base(&creds.domain);
        let urls = urls_for(base);
        let mut headers = build_auth_headers(cfg, &creds, false);
        let (checked, ok_status) = checkin_status(&agent, store, &headers, &urls);
        if ok_status && checked == Some(true) {
            clear_wb_401_mark(&mut accounts_file_mut, &aid);
            already += 1;
            sink.emit(&Event::account_already(idx, &aid, &name, None));
            continue;
        }

        let pre_balance = fetch_balance(&agent, &headers, base);
        let (mut kind, mut message, mut reward, mut delayed, mut dbg_keys) =
            checkin_do(&agent, store, &headers, &urls);
        let mut permanent_mark: Option<bool> = None;
        if kind == "auth" {
            // 401: refresh once, retry the failure branch only (no second refresh)
            note_wb_401_mark(&mut accounts_file_mut, &aid, now_s);
            let (new_opt, fail_reason, fail_detail) = refresh_token_once_ex(&agent, &creds, Some(store));
            match new_opt {
                Some(new) => {
                    persist_creds(store, &mut accounts_file_mut, &aid, &new);
                    creds = new;
                    headers = build_auth_headers(cfg, &creds, false);
                    let r = checkin_do(&agent, store, &headers, &urls);
                    kind = r.0;
                    message = r.1;
                    reward = r.2;
                    delayed = r.3;
                    dbg_keys = r.4;
                    if kind == "auth" {
                        mark_needs_relogin(store, &mut accounts_file_mut, &aid, "签到重试后仍 401");
                        kind = "fail".into();
                        message = "登录态失效（刷新后仍 401），需重新登录".into();
                        permanent_mark = Some(true);
                        reward = None;
                        delayed = false;
                    }
                }
                None => {
                    // 上游 M16：按 RefreshFail 类型定格 permanent——仅 Auth/NoRefreshToken
                    // 为凭证级失效（此处已有一次签到 401 证据）；429/408 已归 Network，
                    // Network/BadResponse 为瞬态，文案不含「需重新登录」并保留当日重试。
                    let auth_dead = refresh_fail_permanent(fail_reason);
                    if auth_dead {
                        let reason = match fail_reason {
                            RefreshFail::NoRefreshToken => {
                                "签到 refresh 失败：缺少 refresh_token".to_string()
                            }
                            _ => "签到 refresh 失败".to_string(),
                        };
                        let reason = match fail_detail.as_deref() {
                            Some(d) => format!("{reason}；上游: {d}"),
                            None => reason,
                        };
                        let reason = if !creds.refresh_token.is_empty() {
                            format!("{reason}；提交 RT fp={}", rt_fp12(&creds.refresh_token))
                        } else {
                            reason
                        };
                        mark_needs_relogin(store, &mut accounts_file_mut, &aid, &reason);
                        message = match fail_detail.as_deref() {
                            Some(d) => format!(
                                "登录态失效且刷新失败，需重新登录；上游: {d}（{}）",
                                refresh_fail_hint(d)
                            ),
                            None => {
                                if fail_reason == RefreshFail::NoRefreshToken {
                                    "登录态失效且缺少 refresh_token，需重新登录".into()
                                } else {
                                    "登录态失效且刷新失败，需重新登录".into()
                                }
                            }
                        };
                    } else {
                        message = match fail_detail.as_deref() {
                            Some(d) => format!(
                                "刷新暂时失败（网络/响应异常或他方进程刷新中），稍后自动重试；上游: {d}（{}）",
                                refresh_fail_hint(d)
                            ),
                            None => "刷新暂时失败（网络/响应异常或他方进程刷新中），稍后自动重试".into(),
                        };
                    }
                    kind = "fail".into();
                    permanent_mark = Some(auth_dead);
                    reward = None;
                    delayed = false;
                }
            }
        }
        // reward-by-diff fallback: only a positive diff is trusted
        // delayed（credit_delayed 次日到账）跳过当场差值兜底（上游 issue #180）
        if kind == "success" && reward.is_none() && !delayed {
            if let Some(pre) = pre_balance {
                if let Some(post) = fetch_balance(&agent, &headers, base) {
                    if post > pre {
                        reward = Some(((post - pre) * 100.0).round() / 100.0);
                    }
                }
            }
        }
        if kind == "success" && reward.is_none() {
            if delayed {
                message = "签到成功（积分次日到账）".into();
            } else {
                store.append_checkin_log(&format!(
                    "wb: 奖励未识别（{name}）响应键: {}",
                    dbg_keys.clone().unwrap_or_default()
                ));
            }
        }
        match kind.as_str() {
            "success" => {
                clear_wb_401_mark(&mut accounts_file_mut, &aid);
                ok += 1;
                if let Some(r) = reward {
                    state.push_credit(CreditRecord {
                        date: chrono::Local::now().format("%Y-%m-%d").to_string(),
                        user_id: aid.clone(),
                        credits: r as i64,
                        delta: r as i64,
                    });
                }
                sink.emit(&Event::account_success(
                    idx, &aid, &name, Some(0), &message, reward.map(|r| r as i64),
                    reward.map(|r| r as i64),
                ));
            }
            "already" => {
                clear_wb_401_mark(&mut accounts_file_mut, &aid);
                already += 1;
                sink.emit(&Event::account_already(idx, &aid, &name, None));
            }
            _ => {
                let perm = permanent_mark.unwrap_or(false);
                failed += 1;
                if perm {
                    permanent_failed += 1;
                }
                emit_wb_fail(sink, idx, &aid, &name, &message, perm);
            }
        }
    }

    if let Err(e) = store.save_accounts(&accounts_file_mut) {
        store.append_checkin_log(&format!("wb: 账号文件落盘失败（{e}），部分刷新凭证可能未持久化"));
    }
    let _ = store.save_state(&state);
    let now_txt = chrono::Local::now().format("%Y-%m-%d %H:%M:%S").to_string();
    store.append_checkin_log(&format!(
        "[{now_txt}] [wb] 成功{ok}/已签到{already}/失败{failed}(永久{permanent_failed})/总计{}",
        accounts.len()
    ));
    // v0.5.45: WorkBuddy has no cooldown-skip bucket → skipped is always 0.
    let done_ev = Event::done_with_permanent(ok, already, failed, 0, permanent_failed);
    sink.emit(&done_ev);
    done_ev.to_json()
}

fn emit_wb_fail(
    sink: &mut dyn Sink,
    index: usize,
    user_id: &str,
    name: &str,
    message: &str,
    permanent: bool,
) {
    let mut ev = Event::account_fail(index, user_id, name, message, None, None, None);
    if let Value::Object(map) = &mut ev.fields {
        map.insert("permanent".to_string(), json!(permanent));
        if permanent {
            map.insert("fail_kind".to_string(), json!("permanent_auth"));
        }
    }
    sink.emit(&ev);
}

pub(crate) fn note_wb_401_mark(file: &mut crate::store::AccountsFile, uid: &str, now_s: i64) {
    for a in file.accounts.iter_mut() {
        if a.app == APP_WB && a.user_id == uid {
            a.last_401_at = Some(now_s);
        }
    }
}

pub(crate) fn clear_wb_401_mark(file: &mut crate::store::AccountsFile, uid: &str) -> bool {
    let mut changed = false;
    for a in file.accounts.iter_mut() {
        if a.app == APP_WB && a.user_id == uid && a.last_401_at.is_some() {
            a.last_401_at = None;
            changed = true;
        }
    }
    changed
}

pub fn persist_creds(store: &Store, file: &mut crate::store::AccountsFile, uid: &str, creds: &Creds) {
    // 覆盖前先取旧 RT：若落库最终失败且 RT 已轮换，日志附新旧指纹锚点（上游 wb_upstream
    // refreshed_unsaved 口径——「已轮换且无法持久化」最需要 fp 对照）。
    let old_rt = file
        .accounts
        .iter()
        .find(|a| a.app == APP_WB && a.user_id == uid)
        .and_then(|a| a.refresh_token.clone())
        .unwrap_or_default();
    for a in file.accounts.iter_mut() {
        if a.app == APP_WB && a.user_id == uid {
            a.access_token = Some(creds.access_token.clone());
            a.refresh_token = Some(creds.refresh_token.clone());
            a.access_token_expires_at = creds.expires_at_ms.map(|ms| ms / 1000);
            a.refresh_token_expires_at = creds.refresh_expires_at_ms.map(|ms| ms / 1000);
            a.needs_relogin = false;
            a.relogin_reason.clear();
            a.last_401_at = None; // clear_wb_401：刷新成功即凭证自愈，清除近期 401 标记
            a.updated_at = Some(crate::util::now_iso_local());
        }
    }
    // 上游审查 C-M2 + #316 退避重试口径：RT 一次性轮换下旧 RT 已作废，先短退避重试
    // 3 次（本端 JSON 原子替换无 vault 写锁，重试主要兜 Android 闪存瞬时 I/O 抖动）；
    // 仍失败则显式留痕，绝不静默吞错。
    let mut last_err = String::new();
    for attempt in 0..3u64 {
        if attempt > 0 {
            std::thread::sleep(std::time::Duration::from_millis(200 * attempt));
        }
        match store.save_accounts(file) {
            Ok(()) => return,
            Err(e) => last_err = e,
        }
    }
    let mut msg = format!(
        "wb: 账号 {uid} 刷新成功但落库失败（{last_err}，已重试 3 次）——新凭证仅本轮内存有效，重启后需重新登录"
    );
    if !creds.refresh_token.is_empty() && creds.refresh_token != old_rt {
        msg.push_str(&format!(
            "（RT 已轮换 fp {}→{}）",
            rt_fp12(&old_rt),
            rt_fp12(&creds.refresh_token)
        ));
    }
    store.append_checkin_log(&msg);
}

/// reason 主干（「；上游: {detail}」之前的稳定部分，上游 relogin_reason_trunk）。
pub(crate) fn relogin_reason_trunk(reason: &str) -> &str {
    match reason.find("；上游:") {
        Some(i) => &reason[..i],
        None => reason,
    }
}

pub fn mark_needs_relogin(
    store: &Store,
    file: &mut crate::store::AccountsFile,
    uid: &str,
    reason: &str,
) {
    // 上游 2026-12-24 B②/C：已标记且 reason 主干相同（仅上游 detail 抖动）→ 去重命中，
    // 跳过重复落库与日志刷屏，并保留首次完整 reason。
    for a in file.accounts.iter() {
        if a.app == APP_WB && a.user_id == uid {
            if a.needs_relogin
                && relogin_reason_trunk(&a.relogin_reason) == relogin_reason_trunk(reason)
            {
                return;
            }
        }
    }
    for a in file.accounts.iter_mut() {
        if a.app == APP_WB && a.user_id == uid {
            a.needs_relogin = true;
            a.relogin_reason = reason.to_string();
            a.updated_at = Some(crate::util::now_iso_local());
        }
    }
    match store.save_accounts(file) {
        Ok(()) => store.append_checkin_log(&format!("wb: 账号 {uid} 已标记需重新登录（{reason}）")),
        Err(e) => store.append_checkin_log(&format!(
            "wb: 账号 {uid} needs_relogin 落库失败，本次标记未持久化，下轮重试自动重写（原因: {e}）"
        )),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fingerprint_matches_source() {
        // deterministic: sha256("wb-fingerprint:machine:uid")[:16]
        assert_eq!(
            derive_device_fingerprint("u1", "machine").unwrap(),
            &sha256_hex("wb-fingerprint:machine:u1")[..32]
        );
        assert_eq!(derive_device_fingerprint("", "machine"), None);
    }

    #[test]
    fn region_routing() {
        assert_eq!(region_billing_base(""), BILLING_BASE_CN);
        assert_eq!(region_billing_base("cn.example"), BILLING_BASE_CN);
        assert_eq!(region_billing_base("x.workbuddy.ai"), BILLING_BASE_GLOBAL);
        let [a, b] = billing_bases("x.workbuddy.ai");
        assert_eq!(a, BILLING_BASE_GLOBAL);
        assert_eq!(b, BILLING_BASE_CN);
    }

    #[test]
    fn headers_carry_fingerprints_and_web_platform() {
        let mut creds = Creds::default();
        creds.access_token = "tok".into();
        creds.uid = "u1".into();
        creds.domain = "cn".into();
        let cfg = crate::config::AppConfig::default();
        let h = build_auth_headers(&cfg, &creds, false);
        let get = |k: &str| h.iter().find(|(hk, _)| hk == k).map(|(_, v)| v.clone());
        assert_eq!(get("Authorization").unwrap(), "Bearer tok");
        assert_eq!(get("User-Agent").unwrap(), WB_DESKTOP_UA);
        assert_eq!(get("X-Machine-ID").unwrap(), derive_device_fingerprint("u1", "machine").unwrap());
        assert_eq!(get("X-Session-ID").unwrap(), derive_device_fingerprint("u1", "session").unwrap());
        assert!(get("X-Client-Platform").is_none());
        let h2 = build_auth_headers(&cfg, &creds, true);
        assert_eq!(h2.iter().find(|(k, _)| k == "X-Client-Platform").unwrap().1, "web");
    }

    /// v0.5.28（上游第五/六轮收敛）：expiresIn 宽容解析——负值/0 会算出过去
    /// 时刻覆盖旧有效值，数字串是字段漂移，超 10 年一律当作「到期未知」。
    #[test]
    fn expires_in_secs_tolerates_drift() {
        assert_eq!(expires_in_secs(&json!(3600)), Some(3600));
        assert_eq!(expires_in_secs(&json!("7200")), Some(7200));
        assert_eq!(expires_in_secs(&json!(0)), None);
        assert_eq!(expires_in_secs(&json!(-60)), None);
        assert_eq!(expires_in_secs(&json!(10 * 365 * 24 * 3600i64)), None);
        assert_eq!(expires_in_secs(&json!("abc")), None);
        assert_eq!(expires_in_secs(&json!(null)), None);
    }

    #[test]
    fn lazy_renew_semantics() {
        let now = 1_700_000_000_000i64;
        // 25h remaining, lazy 24h → skip
        assert!(lazy_renew_skippable(Some(now + 25 * 3_600_000), 24, now));
        // 23h remaining → refresh
        assert!(!lazy_renew_skippable(Some(now + 23 * 3_600_000), 24, now));
        // unknown expiry → not skippable
        assert!(!lazy_renew_skippable(None, 24, now));
        // negative remaining → refresh
        assert!(!lazy_renew_skippable(Some(now - 1000), 24, now));
    }

    #[test]
    fn reward_deep_dig_excludes_balance() {
        // exact-key list hit wins (add_integral is in the caller's candidate list)
        let body = json!({"data": {"result": {"add_integral": 100, "balance": 5000}}});
        assert_eq!(
            num_or_none(dig(&body, &["reward", "credits", "credit", "integral", "add_integral"])),
            Some(100.0)
        );
        // no exact key → deep dig hits a reward-hint key (bonus), never balance/total
        let body2 = json!({"data": {"result": {"bonus": 50, "balance": 5000, "total": 5000}}});
        assert_eq!(deep_reward_dig(&body2, 0), Some(50.0));
        // a body with only balance-like keys yields nothing
        assert_eq!(deep_reward_dig(&json!({"balance": 99, "total": 99}), 0), None);
        // regression (2026-10-18 device log): WB claim returns data.credit (singular)
        let body3 = json!({"code": 0, "data": {"credit": 20, "is_streak_day": 3, "streak_days": 3}, "msg": "ok"});
        assert_eq!(
            num_or_none(dig(&body3, &["reward", "credits", "credit", "integral", "add_integral"])),
            Some(20.0)
        );
        assert_eq!(deep_reward_dig(&body3, 0), Some(20.0));
    }

    #[test]
    fn py_bool_semantics() {
        assert!(!py_truthy(None));
        assert!(!py_truthy(Some(&json!(false))));
        assert!(!py_truthy(Some(&json!(0))));
        assert!(!py_truthy(Some(&json!(""))));
        assert!(py_truthy(Some(&json!(1))));
        assert!(py_truthy(Some(&json!("x"))));
        assert!(py_truthy(Some(&json!({}))));
    }

    #[test]
    fn desktop_ua_matches_upstream_584() {
        assert_eq!(WB_DESKTOP_UA, "WorkBuddy/5.8.4");
    }

    #[test]
    fn classify_refresh_status_429_408_are_transient() {
        assert_eq!(classify_refresh_status(429), RefreshFail::Network);
        assert_eq!(classify_refresh_status(408), RefreshFail::Network);
        assert_eq!(classify_refresh_status(500), RefreshFail::Network);
        assert_eq!(classify_refresh_status(503), RefreshFail::Network);
        assert_eq!(classify_refresh_status(400), RefreshFail::Auth);
        assert_eq!(classify_refresh_status(401), RefreshFail::Auth);
        assert_eq!(classify_refresh_status(403), RefreshFail::Auth);
        assert_eq!(classify_refresh_status(404), RefreshFail::Auth);
        assert!(refresh_fail_permanent(RefreshFail::Auth));
        assert!(refresh_fail_permanent(RefreshFail::NoRefreshToken));
        assert!(!refresh_fail_permanent(RefreshFail::Network));
        assert!(!refresh_fail_permanent(RefreshFail::BadResponse));
    }

    #[test]
    fn refresh_detail_extracts_sanitizes_and_falls_back_to_raw() {
        let parsed = json!({
            "error": "invalid_grant",
            "error_description": "invalid_grant",
            "message": "token is not active eyJhbGciOiJIUzI1NiJ9.eyJhIjoxfQ.sig123"
        });
        let d = refresh_fail_detail(Some(&parsed), "ignored").unwrap();
        assert!(d.starts_with("invalid_grant: token is not active"), "{d}");
        assert!(d.contains("<jwt>"), "{d}");
        assert!(!d.contains("eyJhbGci"), "{d}");

        let raw = format!("<html>\r\n <body>token=Secret123456789 {}</body>\n</html>", "错".repeat(300));
        let d2 = refresh_fail_detail(None, &raw).unwrap();
        assert!(!d2.contains("Secret123456789"), "{d2}");
        assert!(!d2.contains('\n'), "{d2}");
        assert_eq!(d2.chars().count(), 160);
        assert_eq!(refresh_fail_detail(None, "   "), None);

        assert_eq!(
            refresh_fail_hint("session revoked (account banned)"),
            "疑似账号被禁用/限制，请到官方平台确认"
        );
        // 封禁词优先于 revoked（上游 issue #312 分级顺序）
        assert_eq!(
            refresh_fail_hint("invalid_grant: Session doesn't have required client"),
            "服务端会话已失效（被迫下线，非账号封禁），重新登录即可恢复"
        );
        assert_eq!(
            refresh_fail_hint("token is not active"),
            "服务端会话已失效（被迫下线，非账号封禁），重新登录即可恢复"
        );
        assert_eq!(
            refresh_fail_hint("HTTP 403 Forbidden"),
            "refresh token 已被服务端拒绝，重新登录或重新导入凭证可恢复"
        );
    }

    #[test]
    fn edge_html_401_requires_double_feature_and_recent_401_window() {
        let html = r#"<!DOCTYPE html><html><head><title>401 Authorization Required</title></head><body><center>nginx</center><hr><center>openresty</center></body></html>"#;
        assert!(is_edge_html_401(401, html));
        assert!(!is_edge_html_401(403, html));
        assert!(!is_edge_html_401(401, r#"{"code":401,"msg":"token invalid, APISIX"}"#));
        assert!(!is_edge_html_401(401, r#"{"msg":"authorization required"}"#));

        assert!(!recent_wb_401(None, 10_000));
        assert!(recent_wb_401(Some(10_000 - 3600), 10_000));
        assert!(!recent_wb_401(Some(10_000 - 7 * 3600), 10_000));
    }

    #[test]
    fn delayed_credit_pending_flags_t1_reward() {
        assert!(delayed_credit_pending(&json!({"code": 0, "data": {"credit_delayed": true}})));
        assert!(delayed_credit_pending(&json!({"creditDelayed": 1})));
        assert!(!delayed_credit_pending(&json!({"code": 0, "data": {"credit_delayed": false}})));
        assert!(!delayed_credit_pending(&json!({"credit": 50})));
    }

    #[test]
    fn relogin_trunk_dedup_persist_and_clear_roundtrip() {
        let dir = std::env::temp_dir().join(format!("tc-wb-mark-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let store = Store::new(&dir);
        store.ensure_dirs().unwrap();
        let mut file = crate::store::AccountsFile {
            accounts: vec![Account {
                app: APP_WB.into(),
                user_id: "w1".into(),
                name: "wb1".into(),
                enabled: true,
                access_token: Some("old-at".into()),
                refresh_token: Some("old-rt".into()),
                ..Default::default()
            }],
            ..Default::default()
        };
        store.save_accounts(&file).unwrap();

        assert_eq!(
            relogin_reason_trunk("签到 refresh 失败；上游: a（提示1）"),
            "签到 refresh 失败"
        );
        mark_needs_relogin(&store, &mut file, "w1", "签到 refresh 失败；上游: detail-A");
        let saved1 = store.accounts();
        assert!(saved1.accounts[0].needs_relogin);
        assert_eq!(saved1.accounts[0].relogin_reason, "签到 refresh 失败；上游: detail-A");

        mark_needs_relogin(&store, &mut file, "w1", "签到 refresh 失败；上游: detail-B（提示）");
        assert_eq!(
            store.accounts().accounts[0].relogin_reason,
            "签到 refresh 失败；上游: detail-A"
        );
        mark_needs_relogin(&store, &mut file, "w1", "签到重试后仍 401；上游: detail-C");
        assert_eq!(store.accounts().accounts[0].relogin_reason, "签到重试后仍 401；上游: detail-C");

        note_wb_401_mark(&mut file, "w1", 12345);
        let nc = Creds {
            access_token: "new-at".into(),
            refresh_token: "new-rt".into(),
            expires_at_ms: Some(1_800_000_000_000),
            ..Default::default()
        };
        persist_creds(&store, &mut file, "w1", &nc);
        let after_refresh = store.accounts().accounts[0].clone();
        assert!(!after_refresh.needs_relogin);
        assert!(after_refresh.relogin_reason.is_empty());
        assert_eq!(after_refresh.last_401_at, None);
        assert_eq!(after_refresh.access_token.as_deref(), Some("new-at"));
        assert_eq!(after_refresh.refresh_token.as_deref(), Some("new-rt"));

        mark_needs_relogin(&store, &mut file, "w1", "手动测试标记");
        assert_eq!(store.clear_wb_relogin_marks(Some("w1")).unwrap(), 1);
        assert_eq!(store.clear_wb_relogin_marks(Some("w1")).unwrap(), 0);
        assert!(!store.accounts().accounts[0].needs_relogin);

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn rt_fp12_stable_hex_and_distinct() {
        let a = rt_fp12("eyJhbGciOi.example.refresh.token.a");
        let a2 = rt_fp12("eyJhbGciOi.example.refresh.token.a");
        let b = rt_fp12("eyJhbGciOi.example.refresh.token.b");
        assert_eq!(a, a2);
        assert_eq!(a.len(), 12);
        assert!(a.chars().all(|c| c.is_ascii_hexdigit() && !c.is_ascii_uppercase()));
        assert_ne!(a, b);
        assert_eq!(rt_fp12("").len(), 12);
    }

    #[test]
    fn refresh_fail_hint_revoked_and_rotated_distinct_from_session_expired() {
        let upstream_12153 = "12153:refresh token failed:idsvc token: invalid_grant: refresh token revoked (http 401)";
        let h1 = refresh_fail_hint(upstream_12153);
        assert!(h1.contains("吊销"), "{h1}");
        assert!(h1.contains("轮换挤兑"), "{h1}");
        assert!(h1.contains("断开其他刷新源"), "{h1}");
        assert!(!h1.contains("重登即可恢复"), "{h1}");
        assert!(!h1.contains("重新登录即可恢复"), "{h1}");

        let h2 = refresh_fail_hint("token has been rotated");
        assert!(h2.contains("吊销") && h2.contains("轮换挤兑"), "{h2}");

        // 封禁词优先于 revoked / rotated
        assert_eq!(
            refresh_fail_hint("account disabled: refresh token revoked"),
            "疑似账号被禁用/限制，请到官方平台确认"
        );
        // 不含 revoked/rotated 的普通 invalid_grant 仍归会话失效
        assert_eq!(
            refresh_fail_hint("invalid_grant: bad credentials"),
            "服务端会话已失效（被迫下线，非账号封禁），重新登录即可恢复"
        );
    }

    #[test]
    fn relogin_reason_trunk_handles_upstream_detail_followed_by_rt_fp() {
        let r1 = format!("凭证刷新被上游拒绝（凭证级失效），需重新登录；上游: detail-A（提示A）；提交 RT fp={}", rt_fp12("rt-1"));
        let r2 = format!("凭证刷新被上游拒绝（凭证级失效），需重新登录；上游: detail-B（提示B）；提交 RT fp={}", rt_fp12("rt-2"));
        assert_eq!(relogin_reason_trunk(&r1), "凭证刷新被上游拒绝（凭证级失效），需重新登录");
        assert_eq!(relogin_reason_trunk(&r1), relogin_reason_trunk(&r2));
    }
}
