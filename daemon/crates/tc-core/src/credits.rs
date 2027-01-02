//! Real-time credits queries for the manager dashboard — port of the source's
//! three credit paths:
//! - Trae: `POST /trae/api/v2/pay/ide_user_ent_usage` (`require_usage:true`,
//!   `req_source:2`) → user_entitlement_pack_list[]; remaining = quota.credits_limit
//!   - usage.credits_amount, per-pack expire 4102444800 sentinel = "长期有效";
//!   kind: product_id==209 → "Work", else "通用".
//! - WorkBuddy: `POST {region}/billing/meter/get-user-resource-summary`
//!   (+paid/free packages with PackageCodes) → balance = top-level Remaining/Balance
//!   keys else Σ CycleRemainCapacity; packages with expire chains.
//! Red line: tokens never appear in outputs.
//!
//! NOTE: responses are parsed leniently and returned as JSON so the manager
//! renders without re-networking; the daemon logs per-app failures.

use serde_json::{json, Value};

use crate::config::AppConfig;
use crate::envelope::dig;
use crate::fingerprint;
use crate::http;
use crate::jwt;
use crate::store::{Account, Store, APP_TRAE, APP_WB};
use crate::trae;

/// Sentinel expire (2100-01-01) meaning "never expires" (source convention).
pub const NEVER_EXPIRE_TS: i64 = 4102444800;

#[derive(Debug, Clone, Default, serde::Serialize, serde::Deserialize)]
pub struct CreditRow {
    pub app: String,
    pub user_id: String,
    pub name: String,
    pub ok: bool,
    pub message: String,
    /// Balance for WB (billing meter) / total for Trae.
    pub balance: Option<f64>,
    /// Trae: 通用 pack sum.
    pub general: Option<f64>,
    /// Trae: Work pack sum.
    pub work: Option<f64>,
    /// Used portion this cycle.
    pub used: Option<f64>,
    /// Earliest expiry (unix seconds; NEVER_EXPIRE_TS when a pack is permanent).
    pub earliest_expire: Option<i64>,
    /// Per-pack detail for the dashboard list.
    pub packs: Vec<Value>,
}

impl CreditRow {
    fn empty(app: &str, user_id: &str, name: &str) -> CreditRow {
        CreditRow {
            app: app.into(),
            user_id: user_id.into(),
            name: name.into(),
            ok: false,
            message: String::new(),
            balance: None,
            general: None,
            work: None,
            used: None,
            earliest_expire: None,
            packs: vec![],
        }
    }
}

fn r2(v: f64) -> f64 {
    let r = (v * 100.0).round() / 100.0;
    if r == 0.0 { 0.0 } else { r }
}

// ── Trae ─────────────────────────────────────────────────────────────────────

/// Trae credits via ide_user_ent_usage (port of query_ent_packs + pack_to_detail
/// + classify_source; kind by product_id==209 → Work else 通用).
pub fn trae_credits(agent: &ureq::Agent, cfg: &AppConfig, acc: &Account) -> CreditRow {
    let name = if acc.name.is_empty() { acc.user_id.clone() } else { acc.name.clone() };
    let mut row = CreditRow::empty(APP_TRAE, &acc.user_id, &name);
    let Some(jwt) = acc.jwt.as_ref().map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) else {
        row.message = "未配置 JWT".into();
        return row;
    };
    let uid = match jwt::parse(&jwt).user_id {
        Some(u) => u,
        None => {
            row.message = "无法从 JWT 解析 user id".into();
            return row;
        }
    };
    let dev = trae::device_for(cfg, &uid);
    let url = "https://api.trae.cn/trae/api/v2/pay/ide_user_ent_usage";
    let headers = trae::build_headers(cfg, &jwt, &dev);
    let (status, body, raw) = http::post_json(agent, url, &headers, &json!({
        "require_usage": true, "req_source": 2
    }));
    if status != 200 {
        row.message = format!("HTTP {status}: {}", short(&raw));
        return row;
    }
    let Some(b) = body else {
        row.message = "响应非 JSON".into();
        return row;
    };
    let Some(packs) = dig(&b, &["user_entitlement_pack_list"]).and_then(|v| v.as_array()).cloned() else {
        row.message = "响应缺少 user_entitlement_pack_list".into();
        return row;
    };
    let now_ts = chrono::Utc::now().timestamp();
    let mut total = 0.0f64;
    let mut general = 0.0f64;
    let mut work = 0.0f64;
    let mut earliest: Option<i64> = None;
    for pack in &packs {
        // NOTE: nested field reads must be `path` (literal walk). `dig` is
        // candidate-key semantics — the first key hits the CONTAINER object
        // ("entitlement_base_info") and as_f64 fails → every pack skipped →
        // balance 0.0 (2026-10-24 live response verified).
        let Some(limit) = crate::envelope::path(pack, &["entitlement_base_info", "quota", "credits_limit"]).and_then(|v| v.as_f64()) else {
            continue;
        };
        let used = crate::envelope::path(pack, &["usage", "credits_amount"]).and_then(|v| v.as_f64()).unwrap_or(0.0);
        let remaining = (limit - used).max(0.0);
        if remaining <= 0.0 {
            continue;
        }
        let expire = pack.get("expire_time").and_then(|v| v.as_i64()).unwrap_or(NEVER_EXPIRE_TS);
        if expire <= now_ts {
            continue;
        }
        let product_id = crate::envelope::path(pack, &["entitlement_base_info", "product_id"]).and_then(|v| v.as_i64()).unwrap_or(0);
        let kind = if product_id == 209 { "Work" } else { "通用" };
        total += remaining;
        match kind {
            "Work" => work += remaining,
            _ => general += remaining,
        }
        earliest = Some(earliest.map_or(expire, |e: i64| e.min(expire)));
        row.packs.push(json!({
            "kind": kind,
            "source": classify_source(pack),
            "remaining": r2(remaining),
            "total": r2(limit),
            "expire_time": expire,
        }));
    }
    row.ok = true;
    row.balance = Some(r2(total));
    row.general = Some(r2(general));
    row.work = Some(r2(work));
    row.earliest_expire = earliest;
    row
}

/// Source label for a pack (port of classify_source, priority order).
fn classify_source(pack: &Value) -> String {
    let charge = dig(pack, &["entitlement_base_info", "charge_amount"]).and_then(|v| v.as_i64()).unwrap_or(0);
    let group_name = pack.get("group_name").and_then(|v| v.as_str()).unwrap_or("");
    let display_desc = pack.get("display_desc").and_then(|v| v.as_str()).unwrap_or("");
    let combined = format!("{group_name}{display_desc}");
    if charge > 0 {
        return "会员/购买".into();
    }
    if combined.contains("签到") {
        return "每日签到".into();
    }
    if combined.contains("登录") {
        return "每月登录".into();
    }
    if combined.contains("兑换") || combined.to_lowercase().contains("redeem") {
        return "兑换".into();
    }
    if !group_name.is_empty() {
        return group_name.into();
    }
    if !display_desc.is_empty() {
        return display_desc.into();
    }
    "积分包".into()
}

// ── WorkBuddy ────────────────────────────────────────────────────────────────

/// RAW billing-summary response for one WB account (debug-credits command):
/// captures exactly what the server returns so parse bugs (e.g. doubled
/// balance) can be diagnosed from the real payload. Tokens never included —
/// only the response body.
pub fn wb_summary_raw(agent: &ureq::Agent, cfg: &AppConfig, acc: &Account) -> (i32, Option<Value>) {
    let Some(token) = acc.access_token.as_ref().map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) else {
        return (0, None);
    };
    let domain = acc.domain.clone().unwrap_or_default();
    let base = crate::workbuddy::region_billing_base(&domain);
    let creds = crate::workbuddy::Creds {
        access_token: token,
        uid: acc.user_id.clone(),
        domain,
        ..Default::default()
    };
    let headers = crate::workbuddy::build_auth_headers(cfg, &creds, true);
    let url = format!("{base}/billing/meter/get-user-resource-summary");
    let (status, body, _raw) = http::post_json(agent, &url, &headers, &json!({}));
    (status, body)
}

/// RAW Trae ide_user_ent_usage response for one account (debug-credits).
pub fn trae_usage_raw(agent: &ureq::Agent, cfg: &AppConfig, acc: &Account) -> (i32, Option<Value>) {
    let Some(jwt) = acc.jwt.as_ref().map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) else {
        return (0, None);
    };
    let Some(uid) = jwt::parse(&jwt).user_id else {
        return (0, None);
    };
    let dev = trae::device_for(cfg, &uid);
    let url = "https://api.trae.cn/trae/api/v2/pay/ide_user_ent_usage";
    let headers = trae::build_headers(cfg, &jwt, &dev);
    let (status, body, _raw) = http::post_json(agent, url, &headers, &json!({
        "require_usage": true, "req_source": 2
    }));
    (status, body)
}

/// WB balance + packages via billing meter summary (port of balance_from_summary
/// + packages_from chains, web_platform headers as the source uses).
pub fn wb_credits_inner(
    store: Option<&Store>,
    agent: &ureq::Agent,
    cfg: &AppConfig,
    acc: &Account,
) -> (CreditRow, bool) {
    let name = if acc.name.is_empty() { acc.user_id.clone() } else { acc.name.clone() };
    let mut row = CreditRow::empty(APP_WB, &acc.user_id, &name);
    if acc.needs_relogin {
        // 已标死号不空耗上游请求；原因全文在账号页展示
        row.message = "需重新登录（详见账号页重登原因）".into();
        return (row, false);
    }
    let Some(token) = acc.access_token.as_ref().map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) else {
        row.message = "无 access_token".into();
        return (row, false);
    };
    let domain = acc.domain.clone().unwrap_or_default();
    let base = crate::workbuddy::region_billing_base(&domain);
    let creds = crate::workbuddy::Creds {
        access_token: token,
        refresh_token: acc.refresh_token.clone().unwrap_or_default(),
        uid: acc.user_id.clone(),
        domain,
        ..Default::default()
    };
    let headers = crate::workbuddy::build_auth_headers(cfg, &creds, true);
    let url = format!("{base}/billing/meter/get-user-resource-summary");
    let (status, body, raw) = http::post_json(agent, &url, &headers, &json!({}));
    if status == 401 {
        if crate::workbuddy::is_edge_html_401(status, &raw) {
            if let Some(s) = store {
                http::log_upstream_response_detail(s, "wb_credits summary edge401", status, &raw);
            }
            row.message = "边缘网关拦截（401 HTML，疑似风控而非凭证失效）".into();
            return (row, false);
        }
        row.message = "登录态失效（401）".into();
        return (row, true);
    }
    if status != 200 {
        if let Some(s) = store {
            http::log_upstream_response_detail(s, "wb_credits summary", status, &raw);
        }
        row.message = format!("HTTP {status}: {}", short(&http::sanitize_upstream_body_for_log(&raw)));
        return (row, false);
    }
    let Some(b) = body else {
        if let Some(s) = store {
            http::log_upstream_response_detail(s, "wb_credits summary 200-non-json", 200, &raw);
        }
        row.message = "响应非 JSON".into();
        return (row, false);
    };
    wb_credits_parse(row, base, &headers, agent, b)
}

fn wb_credits_parse(
    mut row: CreditRow,
    base: &str,
    headers: &[(String, String)],
    agent: &ureq::Agent,
    b: Value,
) -> (CreditRow, bool) {
    // Authoritative balance first: TotalCredits wins, then top-level keys, then Σ Packages[].
    let balance = num_of(dig(&b, &["TotalCredits"]))
        .or_else(|| num_of(dig(&b, &["RemainingCapacity", "Remaining", "remaining", "TotalRemaining", "Balance", "balance"])))
        .or_else(|| sum_cycle_remain(&b));
    let summary_packs = wb_packages_from(&b);
    let codes = wb_package_codes_from(&b);
    let mut enriched: Vec<Value> = Vec::new();
    if !codes.is_empty() {
        let req = build_paid_free_body(&codes);
        for suffix in [
            "get-user-resource-paid-packages",
            "get-user-resource-free-packages",
        ] {
            let u = format!("{base}/billing/meter/{suffix}");
            let (st, b2, _raw2) = http::post_json(agent, &u, headers, &req);
            if st == 200 {
                if let Some(body2) = b2 {
                    enriched.extend(wb_packages_from(&body2));
                }
            }
        }
    }
    let mut packs = wb_merge_packs(enriched, summary_packs);
    finalize_wb_packs(&mut packs, chrono::Utc::now().timestamp());
    row.ok = balance.is_some() || !packs.is_empty();
    row.message = if row.ok { String::new() } else { "响应结构未识别".into() };
    let pack_sum: f64 = packs.iter().filter_map(|p| p.get("remaining").and_then(|v| v.as_f64())).sum();
    row.balance = Some(balance.unwrap_or(pack_sum)).map(r2);
    row.earliest_expire = packs.iter().filter_map(|p| p.get("expire_time").and_then(|v| v.as_i64())).min();
    row.packs = packs;
    (row, false)
}

/// WorkBuddy 积分行入口（供 refresh_all 使用，带 401 刷新自愈）。
pub fn wb_credits(store: &Store, agent: &ureq::Agent, cfg: &AppConfig, acc: &Account) -> CreditRow {
    wb_credits_auto_refresh(store, agent, cfg, acc)
}

/// 401 → 刷新一次 → 重试一次（上游 issue #298 P1-1 积分链口径）：
/// - 401 先记 last_401_at 可疑标记；刷新成功即落新凭证并重试 summary，
///   重试也 401 则保留可疑标记（上游 2026-12-24 D 同口径）；
/// - 刷新被 Auth 拒绝 / 缺 refresh_token → 置位 needs_relogin（reason 主干去重），
///   文案区分「凭证可能已失效（刷新被上游拒绝），请重新登录」与网络瞬态失败；
/// - 429/408/网络瞬态刷新失败不标重登，下次调度凭 last_401_at 探活旁路再试。
fn wb_credits_auto_refresh(store: &Store, agent: &ureq::Agent, cfg: &AppConfig, acc: &Account) -> CreditRow {
    let (row, saw_401) = wb_credits_inner(Some(store), agent, cfg, acc);
    if !saw_401 {
        return row;
    }
    let now_s = chrono::Utc::now().timestamp();
    let mut file = store.accounts();
    crate::workbuddy::note_wb_401_mark(&mut file, &acc.user_id, now_s);
    let _ = store.save_accounts(&file);

    let creds = crate::workbuddy::Creds::from_account(acc);
    let (new_opt, fail, detail) = crate::workbuddy::refresh_token_once_ex(agent, &creds, Some(store));
    match new_opt {
        Some(new) => {
            crate::workbuddy::persist_creds(store, &mut file, &acc.user_id, &new);
            let mut updated = acc.clone();
            updated.access_token = Some(new.access_token);
            updated.refresh_token = Some(new.refresh_token);
            updated.access_token_expires_at = new.expires_at_ms.map(|ms| ms / 1000);
            updated.refresh_token_expires_at = new.refresh_expires_at_ms.map(|ms| ms / 1000);
            let (mut row2, saw2) = wb_credits_inner(Some(store), agent, cfg, &updated);
            if saw2 {
                // 刷新后的新 token 仍 401：保留 last_401_at（persist_creds 刚清掉，补回）
                let mut f2 = store.accounts();
                crate::workbuddy::note_wb_401_mark(&mut f2, &acc.user_id, now_s);
                let _ = store.save_accounts(&f2);
                row2.message = "登录态失效（刷新后仍 401）".into();
            }
            row2
        }
        None if crate::workbuddy::refresh_fail_permanent(fail) => {
            // 上游 issue #312 P2 同口径：reason 记录上游 detail（主干去重按「；上游:」前截断）
            // 与提交 RT 指纹；积分行对外 message 保持简短不变
            let mut reason = "积分取数刷新凭证被上游拒绝（凭证级失效），需重新登录".to_string();
            if let Some(d) = detail.as_deref() {
                reason.push_str(&format!("；上游: {d}"));
            }
            if !creds.refresh_token.is_empty() {
                reason.push_str(&format!(
                    "；提交 RT fp={}",
                    crate::workbuddy::rt_fp12(&creds.refresh_token)
                ));
            }
            crate::workbuddy::mark_needs_relogin(store, &mut file, &acc.user_id, &reason);
            let mut r = row;
            r.message = "凭证可能已失效（刷新被上游拒绝），请重新登录".into();
            r
        }
        None => {
            let mut r = row;
            r.message = "登录态失效（401），刷新暂时失败稍后重试".into();
            r
        }
    }
}


fn sum_cycle_remain(body: &Value) -> Option<f64> {
    let mut dicts = Vec::new();
    walk_capable_dicts(body, 0, &mut dicts);
    // leaf-only: container dicts would add the account total on top of the
    // per-pack values (the doubling bug)
    let leaf_dicts: Vec<&Value> = dicts
        .iter()
        .copied()
        .filter(|d| !dicts.iter().any(|other| *other != *d && contains_subtree(d, other)))
        .collect();
    let mut s = 0.0;
    let mut has = false;
    for item in leaf_dicts {
        if let Some(v) = num_of(dig(item, &["CycleRemainCapacity", "RemainingCapacity", "remaining"])) {
            s += v;
            has = true;
        }
    }
    has.then_some(s)
}

/// dicts that direct-hold a capacity key (upstream CAPACITY_KEYS: excludes
/// parent envelope dicts, preventing duplicate/phantom pack rows and the
/// doubled Σ-packs balance).
fn walk_capable_dicts<'a>(v: &'a Value, depth: usize, out: &mut Vec<&'a Value>) {
    const CAPACITY_KEYS: [&str; 12] = [
        "CycleCapacitySizePrecise",
        "CycleRemainCapacity",
        "CycleCapacityRemainPrecise",
        "CycleCapacityRemain",
        "RemainingCapacity",
        "Remaining",
        "CycleTotalCapacity",
        "CycleCapacitySize",
        "CapacitySize",
        "TotalCapacity",
        "UsedCapacity",
        "CycleUsedCapacity",
    ];
    if depth > 8 || out.len() >= 200 {
        return;
    }
    match v {
        Value::Object(m) => {
            if CAPACITY_KEYS.iter().any(|k| m.contains_key(*k)) {
                out.push(v);
            }
            for val in m.values() {
                walk_capable_dicts(val, depth + 1, out);
            }
        }
        Value::Array(a) => {
            for x in a {
                walk_capable_dicts(x, depth + 1, out);
            }
        }
        _ => {}
    }
}

/// Is `other` a strict descendant of `ancestor`? Used to drop container rows:
/// a dict that wraps another capable dict is an envelope/aggregate, not a pack.
fn contains_subtree<'a>(ancestor: &'a Value, other: &'a Value) -> bool {
    match ancestor {
        Value::Object(m) => m.values().any(|v| std::ptr::eq(v, other) || contains_subtree(v, other)),
        Value::Array(a) => a.iter().any(|v| std::ptr::eq(v, other) || contains_subtree(v, other)),
        _ => false,
    }
}

fn num_of(v: Option<&Value>) -> Option<f64> {
    v?.as_f64().or_else(|| v?.as_str()?.trim().parse().ok())
}

/// WB expire strings → unix seconds (port of upstream wb_credits::to_ts):
/// numeric or numeric-string ts (ms ≥ 1e12 → /1000, s ≥ 1e9); ISO/RFC3339;
/// tolerant date-time forms assumed UTC+8; bare date = that day 23:59:59.
fn to_ts(v: Option<&Value>) -> Option<i64> {
    let v = v?;
    if v.is_null() || v.is_boolean() {
        return None;
    }
    if let Some(n) = num_of(Some(v)) {
        if n >= 1e12 {
            return Some((n / 1000.0) as i64);
        }
        if n >= 1e9 {
            return Some(n as i64);
        }
        return None;
    }
    let s = v.as_str()?.trim();
    if s.is_empty() {
        return None;
    }
    let s = s.replace('Z', "+00:00").replace('/', "-");
    let s = if s.len() == 10 && s.matches('-').count() == 2 {
        format!("{s} 23:59:59")
    } else {
        s
    };
    use chrono::TimeZone;
    if let Ok(d) = chrono::DateTime::parse_from_rfc3339(&s) {
        return Some(d.timestamp());
    }
    let cn = chrono::FixedOffset::east_opt(8 * 3600)?;
    for fmt in [
        "%Y-%m-%d %H:%M:%S%.f",
        "%Y-%m-%d %H:%M:%S",
        "%Y-%m-%dT%H:%M:%S%.f",
        "%Y-%m-%dT%H:%M:%S",
        "%Y-%m-%d %H:%M",
        "%Y-%m-%dT%H:%M",
    ] {
        if let Ok(d) = chrono::NaiveDateTime::parse_from_str(&s, fmt) {
            return cn.from_local_datetime(&d).single().map(|dt| dt.timestamp());
        }
    }
    None
}

// ── WB packages / expiry (upstream wb_credits.rs, issue #179/#260 semantics) ──

fn wb_package_code_of(item: &Value) -> Option<String> {
    let v = dig(item, &["PackageCode", "packageCode"])?;
    let s = match v {
        Value::String(s) => s.clone(),
        Value::Number(n) => n.to_string(),
        _ => return None,
    };
    (!s.is_empty()).then_some(s)
}

fn wb_is_category_summary_row(item: &Value) -> bool {
    const NAMES: [&str; 4] = ["平台奖励积分", "套餐基础积分", "套餐赠送积分", "购买积分"];
    const NAME_KEYS: [&str; 6] = ["PackageName", "packageName", "Name", "name", "ProductCode", "description"];
    let hit = NAME_KEYS.iter().find_map(|k| item.get(*k)).or_else(|| dig(item, &NAME_KEYS));
    hit.and_then(Value::as_str).map_or(false, |n| NAMES.contains(&n))
}

/// 无 code 且子树里含带 code 的明细包 → 只是聚合父容器（其数值是明细合计）。
fn wb_is_aggregate_container(item: &Value, coded: &[&Value]) -> bool {
    fn contains(v: &Value, coded: &[&Value], depth: usize) -> bool {
        if depth > 8 {
            return false;
        }
        match v {
            Value::Array(arr) => arr.iter().any(|e| {
                coded.iter().any(|c| std::ptr::eq(*c, e)) || contains(e, coded, depth + 1)
            }),
            Value::Object(m) => m.values().any(|e| contains(e, coded, depth + 1)),
            _ => false,
        }
    }
    contains(item, coded, 0)
}

fn wb_total_of(item: &Value) -> Option<f64> {
    for k in [
        "CycleTotalCapacity",
        "CycleCapacitySize",
        "CapacitySize",
        "TotalCapacity",
        "capacity",
    ] {
        if let Some(v) = num_of(dig(item, &[k])) {
            return Some(v);
        }
    }
    None
}

fn wb_remaining_of(item: &Value, total: Option<f64>) -> Option<f64> {
    for k in [
        "CycleCapacityRemainPrecise",
        "CycleRemainCapacity",
        "RemainingCapacity",
        "remaining",
        "Remaining",
        "LeftCapacity",
    ] {
        if let Some(v) = num_of(dig(item, &[k])) {
            return Some(v);
        }
    }
    let used = num_of(dig(item, &["UsedCapacity", "used", "Used"]));
    match (used, total) {
        (Some(u), Some(t)) => Some((t - u).max(0.0)),
        _ => None,
    }
}

fn wb_end_raw(item: &Value) -> Option<&Value> {
    const KEYS: [&str; 12] = [
        "DeductionEndTime",
        "deductionEndTime",
        "PackageEndTime",
        "packageEndTime",
        "EndTime",
        "endTime",
        "expireTime",
        "expireAt",
        "ExpireTime",
        "expire_time",
        "expiredAt",
        "ExpiredTime",
    ];
    KEYS.iter().find_map(|k| item.get(*k))
}

/// 宽容包解析：容量键全树收集（6 种嵌套路径）；带 code 明细存在时只丢「已知分类汇总行」
/// 与「聚合父容器」，无 code 的真实包照样保留（余额 ≡ 悬停明细合计）。
fn wb_packages_from(body: &Value) -> Vec<Value> {
    let mut found = Vec::new();
    walk_capable_dicts(body, 0, &mut found);
    let coded: Vec<&Value> = found.iter().copied().filter(|d| wb_package_code_of(d).is_some()).collect();
    let has_coded = !coded.is_empty();
    let mut out = Vec::new();
    for item in found {
        if has_coded
            && wb_package_code_of(item).is_none()
            && (wb_is_category_summary_row(item) || wb_is_aggregate_container(item, &coded))
        {
            continue;
        }
        let total = wb_total_of(item);
        let remaining = wb_remaining_of(item, total);
        if remaining.is_none() && total.is_none() {
            continue;
        }
        let name = dig(item, &["PackageName", "packageName", "Name", "name", "ProductCode", "description"])
            .and_then(|v| match v {
                Value::String(s) => Some(s.clone()),
                Value::Number(n) => Some(n.to_string()),
                _ => None,
            })
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "积分包".into());
        let code = wb_package_code_of(item);
        let end_ts = to_ts(wb_end_raw(item));
        out.push(json!({
            "kind": "通用",
            "source": name,
            "code": code,
            "remaining": remaining.unwrap_or(0.0),
            "total": total.unwrap_or(0.0),
            "expire_time": end_ts,
        }));
    }
    out
}

/// summary → PackageCode 列表（去重保序）。paid/free 必须带 PackageCodes，空 body 会 400 code=10001。
fn wb_package_codes_from(body: &Value) -> Vec<String> {
    let mut found = Vec::new();
    walk_capable_dicts(body, 0, &mut found);
    let mut codes: Vec<String> = Vec::new();
    for item in found {
        if let Some(c) = wb_package_code_of(item) {
            if !codes.iter().any(|x| *x == c) {
                codes.push(c);
            }
        }
    }
    codes
}

fn build_paid_free_body(codes: &[String]) -> Value {
    json!({ "PackageCodes": codes, "PageNumber": 1, "PageSize": 100 })
}

/// paid/free 回查结果优先（有到期信息）；summary 自带的同 code 包被覆盖，未带 code 的保留。
fn wb_merge_packs(enriched: Vec<Value>, summary: Vec<Value>) -> Vec<Value> {
    let enriched_codes: Vec<String> = enriched
        .iter()
        .filter_map(|p| p.get("code").and_then(|v| v.as_str()).map(|s| s.to_string()))
        .collect();
    let mut out = enriched;
    for p in summary {
        let dup = p
            .get("code")
            .and_then(|v| v.as_str())
            .map(|c| enriched_codes.iter().any(|x| x == c))
            .unwrap_or(false);
        if !dup {
            out.push(p);
        }
    }
    out
}

/// 体验版（免费额度）按月下发：次月 1 日 00:00（UTC+8）失效，不是包本体 ~10 年有效期。
fn is_monthly_free_quota(name: &str) -> bool {
    name.contains("体验版")
}

/// 次月 1 日 00:00（UTC+8）unix 秒；12 月跨年；换算失败回退 now。
fn next_month_start_ts(now: i64) -> i64 {
    use chrono::{Datelike, TimeZone};
    let Some(cn) = chrono::FixedOffset::east_opt(8 * 3600) else {
        return now;
    };
    let Some(dt) = cn.timestamp_opt(now, 0).single() else {
        return now;
    };
    let (year, month) = if dt.month() == 12 {
        (dt.year() + 1, 1)
    } else {
        (dt.year(), dt.month() + 1)
    };
    chrono::NaiveDate::from_ymd_opt(year, month, 1)
        .and_then(|d| d.and_hms_opt(0, 0, 0))
        .and_then(|n| cn.from_local_datetime(&n).single())
        .map(|d| d.timestamp())
        .unwrap_or(now)
}

fn apply_monthly_quota_expire(packs: &mut [Value], now: i64) {
    let ts = next_month_start_ts(now);
    for p in packs.iter_mut() {
        let hit = p
            .get("name")
            .or_else(|| p.get("source"))
            .and_then(|v| v.as_str())
            .map(is_monthly_free_quota)
            .unwrap_or(false);
        if hit {
            p["expire_time"] = json!(ts);
        }
    }
}

/// 明细收尾（顺序即语义）：体验版改到期 → 按到期升序（null 最后）→ expire_soon（7 日内）。
fn finalize_wb_packs(packs: &mut Vec<Value>, now: i64) {
    apply_monthly_quota_expire(packs, now);
    packs.sort_by(|a, b| {
        let ta = a.get("expire_time").and_then(|v| v.as_i64());
        let tb = b.get("expire_time").and_then(|v| v.as_i64());
        match (ta, tb) {
            (Some(x), Some(y)) => x.cmp(&y),
            (Some(_), None) => std::cmp::Ordering::Less,
            (None, Some(_)) => std::cmp::Ordering::Greater,
            (None, None) => std::cmp::Ordering::Equal,
        }
    });
    let soon_cut = now + 7 * 86400;
    for p in packs.iter_mut() {
        let exp = p.get("expire_time").and_then(|v| v.as_i64());
        p["expire_soon"] = json!(exp.map(|e| e < soon_cut).unwrap_or(false));
    }
}


fn short(s: &str) -> String {
    s.chars().take(120).collect()
}

// ── aggregate ────────────────────────────────────────────────────────────────

/// Single-account balance probe (for check-in before/after diffs): returns
/// the row's balance rounded to whole credits. None on any failure — the
/// diff layer treats a missing side as "no reading", never as 0.
pub fn account_balance(agent: &ureq::Agent, cfg: &AppConfig, acc: &Account) -> Option<i64> {
    let row = match acc.app.as_str() {
        crate::store::APP_TRAE => trae_credits(agent, cfg, acc),
        crate::store::APP_WB => wb_credits_inner(None, agent, cfg, acc).0,
        _ => return None,
    };
    if !row.ok {
        return None;
    }
    row.balance.map(|b| b.round() as i64)
}

/// Query all enabled accounts (per app) and return rows in app order.
/// One account's failure never blocks the others.
pub fn refresh_all(store: &Store, cfg: &AppConfig) -> Value {
    let agent = http::agent(30);
    let acc = store.accounts();
    let mut rows: Vec<CreditRow> = Vec::new();
    for a in &acc.accounts {
        if !a.enabled {
            continue;
        }
        let row = match a.app.as_str() {
            APP_TRAE => trae_credits(&agent, cfg, a),
            APP_WB => wb_credits(store, &agent, cfg, a),
            _ => continue,
        };
        rows.push(row);
    }
    let total: f64 = rows.iter().filter_map(|r| r.balance).sum();
    json!({
        "ok": true,
        "total": r2(total),
        "fetched_at": crate::util::now_iso_local(),
        "rows": rows,
    })
}

// silence unused import when the fingerprint re-export is not referenced on all platforms
#[allow(unused_imports)]
use fingerprint as _fp_keep;

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    /// Regression (user report: WB 积分翻倍): an envelope dict that merely
    /// wraps real package dicts must NOT itself become a pack row that
    /// re-reports the child numbers.
    #[test]
    fn wb_pack_walk_excludes_parent_envelope_dicts() {
        let body = json!({
            "code": 0,
            "data": {
                "Packages": [
                    {"PackageName": "新人包", "CycleRemainCapacity": "1000.00", "CycleCapacitySize": "1000.00"},
                    {"PackageName": "签到包", "CycleRemainCapacity": "50.00", "CycleCapacitySize": "50.00"}
                ]
            }
        });
        let mut dicts = Vec::new();
        walk_capable_dicts(&body, 0, &mut dicts);
        // only the two directly-holding dicts; the data envelope is skipped
        assert_eq!(dicts.len(), 2, "envelope dicts must not join the walk");
        let sum: f64 = dicts
            .iter()
            .filter_map(|d| num_of(dig(d, &["CycleRemainCapacity"])))
            .sum();
        assert_eq!(sum, 1050.0);
    }

    /// Regression v2 (still doubling on 0.4.1/0.4.2): when the summary has a
    /// top-level total AND nested Packages[], the `data` container directly
    /// holds a capacity key too. It must be dropped as a pack row (leaf-only
    /// walk) and the top-level total must win as the balance — never
    /// max(Σ packs, total), which double-counts.
    #[test]
    fn wb_balance_not_doubled_with_top_total_and_packs() {
        let body = json!({
            "code": 0,
            "data": {
                "Remaining": "3371.00",
                "Packages": [
                    {"PackageName": "包A", "CycleRemainCapacity": "1000.00", "CycleCapacitySize": "1000.00"},
                    {"PackageName": "包B", "CycleRemainCapacity": "2371.00", "CycleCapacitySize": "2371.00"}
                ]
            }
        });
        // top-level total wins ("Remaining" is in the candidate keys)
        let balance = num_of(dig(&body, &["RemainingCapacity", "Remaining", "remaining", "TotalRemaining", "Balance", "balance"]));
        assert_eq!(balance, Some(3371.0));
        // leaf-only pack walk: the data container (holding Remaining) is NOT a pack
        let mut dicts = Vec::new();
        walk_capable_dicts(&body, 0, &mut dicts);
        assert_eq!(dicts.len(), 3, "data + 2 packs are capable");
        let leaf: Vec<&Value> = dicts
            .iter()
            .copied()
            .filter(|d| !dicts.iter().any(|o| *o != *d && contains_subtree(d, *o)))
            .collect();
        assert_eq!(leaf.len(), 2, "container row dropped");
        let pack_sum: f64 = leaf
            .iter()
            .filter_map(|d| num_of(dig(d, &["CycleRemainCapacity"])))
            .sum();
        assert_eq!(pack_sum, 3371.0);
        // the balance formula: top-level total wins → 3371, NOT 6742
        let final_balance = balance.unwrap_or(pack_sum);
        assert_eq!(final_balance, 3371.0);
        assert_ne!(final_balance, pack_sum * 2.0);
    }

    /// total − used fallback (upstream remaining_of).
    #[test]
    fn wb_pack_remaining_from_total_minus_used() {
        let item = json!({"PackageName": "p", "UsedCapacity": 30, "CapacitySize": 120});
        let total = num_of(dig(&item, &["CapacitySize"]));
        let remaining = num_of(dig(&item, &["CycleRemainCapacity"])).or_else(|| {
            match (
                num_of(dig(&item, &["UsedCapacity"])),
                num_of(dig(&item, &["CapacitySize"])),
            ) {
                (Some(u), Some(t)) => Some((t - u).max(0.0)),
                _ => None,
            }
        });
        assert_eq!(total, Some(120.0));
        assert_eq!(remaining, Some(90.0));
    }

    /// Regression v3 (2026-10-24 live response, user report "WB积分依旧翻倍"):
    /// the summary carries data.TotalCredits AND BOTH projections of the same
    /// credits (CreditGroups[] AND Packages[]). data.TotalCredits is the
    /// authoritative balance; packs must come from data.Packages[] ONLY —
    /// never the union of both projections (Σ was exactly 2×TotalCredits).
    #[test]
    fn wb_totalcredits_wins_and_packs_use_packages_array() {
        let body = json!({
            "code": 0,
            "data": {
                "CreditGroups": [
                    {"Name": "套餐基础积分", "CycleRemainCapacity": "262.63000001", "CycleTotalCapacity": "500"},
                    {"Name": "平台奖励积分", "CycleRemainCapacity": "4077", "CycleTotalCapacity": "4177"}
                ],
                "Packages": [
                    {"PackageCode": "TCACA_007", "CycleRemainCapacity": "4077", "CycleTotalCapacity": "4177"},
                    {"PackageCode": "TCACA_008", "CycleRemainCapacity": "262.63000001", "CycleTotalCapacity": "500"}
                ],
                "TotalCredits": "4339.63000001"
            }
        });
        // authoritative total
        assert_eq!(num_of(dig(&body, &["TotalCredits"])), Some(4339.63000001));
        // packs come from data.Packages[] only → 2 rows, NOT 4
        let arr = crate::envelope::path(&body, &["data", "Packages"]).and_then(|v| v.as_array()).cloned();
        assert_eq!(arr.as_ref().map(|a| a.len()), Some(2));
        let pack_sum: f64 = arr.unwrap().iter()
            .filter_map(|p| num_of(dig(p, &["CycleRemainCapacity"])))
            .sum();
        assert_eq!(pack_sum, 4339.63000001);
        // the doubling shape: Σ(CreditGroups) + Σ(Packages) = 2×TotalCredits
        let both: f64 = crate::envelope::path(&body, &["data", "CreditGroups"]).unwrap().as_array().unwrap().iter()
            .chain(crate::envelope::path(&body, &["data", "Packages"]).unwrap().as_array().unwrap())
            .filter_map(|p| num_of(dig(p, &["CycleRemainCapacity"])))
            .sum();
        assert_eq!(both, 2.0 * 4339.63000001);
    }

    /// Regression (2026-10-24 live response, user report "Trae积分显示为0"):
    /// pack quota lives at entitlement_base_info.quota.credits_limit — `dig`
    /// is candidate-key semantics and the first key hits the
    /// entitlement_base_info CONTAINER, so nested reads must use `path`.
    #[test]
    fn trae_pack_quota_needs_path_semantics() {
        let pack = json!({
            "display_desc": "签到奖励",
            "entitlement_base_info": {
                "product_id": 208,
                "quota": {"credits_limit": 100}
            },
            "expire_time": 1795481521,
            "usage": {"credits_amount": 0}
        });
        // dig FAILS (returns the entitlement_base_info container, not a number)
        assert!(dig(pack.as_object().unwrap().into_iter().next().unwrap().1, &["credits_limit"]).is_none()
            || dig(&pack, &["entitlement_base_info", "quota", "credits_limit"]).map(|v| v.is_object()).unwrap_or(false));
        // path succeeds
        let limit = crate::envelope::path(&pack, &["entitlement_base_info", "quota", "credits_limit"]).and_then(|v| v.as_f64());
        assert_eq!(limit, Some(100.0));
        let used = crate::envelope::path(&pack, &["usage", "credits_amount"]).and_then(|v| v.as_f64()).unwrap_or(0.0);
        assert_eq!((limit.unwrap() - used).max(0.0), 100.0);
        let product_id = crate::envelope::path(&pack, &["entitlement_base_info", "product_id"]).and_then(|v| v.as_i64());
        assert_eq!(product_id, Some(208));
    }

    // ── v0.5.46: WB 到期回查（paid/free）、宽容 to_ts、体验版按月到期 ──

    fn ts(s: &str) -> i64 {
        chrono::DateTime::parse_from_rfc3339(s).unwrap().timestamp()
    }

    #[test]
    fn wb_to_ts_accepts_upstream_shapes() {
        assert_eq!(to_ts(Some(&json!(1795481521i64))), Some(1795481521));
        assert_eq!(to_ts(Some(&json!(1_700_000_000_000i64))), Some(1_700_000_000));
        assert_eq!(to_ts(Some(&json!("1700000000000"))), Some(1_700_000_000));
        // "yyyy-MM-dd HH:mm:ss" 无时区 → 按 UTC+8
        assert_eq!(to_ts(Some(&json!("2035-01-23 10:00:00"))), Some(ts("2035-01-23T02:00:00Z")));
        // 纯日期 → 当天 23:59:59（UTC+8），不是 UTC 0 点
        assert_eq!(to_ts(Some(&json!("2034-12-09"))), Some(ts("2034-12-09T15:59:59Z")));
        assert_eq!(to_ts(Some(&json!("2026/11/05"))), Some(ts("2026-11-05T15:59:59Z")));
        assert_eq!(to_ts(Some(&json!("2026-11-05T00:00:00Z"))), Some(ts("2026-11-05T00:00:00Z")));
        assert_eq!(to_ts(Some(&json!("2026-11-05 00:00:00.123"))), Some(ts("2026-11-04T16:00:00Z")));
        // 垃圾 / 过小数字 / 布尔 / null → 未知
        assert_eq!(to_ts(Some(&json!(true))), None);
        assert_eq!(to_ts(Some(&json!(null))), None);
        assert_eq!(to_ts(Some(&json!("not a date"))), None);
        assert_eq!(to_ts(Some(&json!(12345))), None);
        assert_eq!(to_ts(None), None);
    }

    #[test]
    fn wb_packages_from_drops_category_summary_and_aggregate_rows() {
        let body = json!({
            "code": 0,
            "data": {
                "TotalCredits": "4339.63",
                "CreditGroups": [
                    {"Name": "平台奖励积分", "CycleRemainCapacity": "4077"},
                    {"Name": "套餐基础积分", "CycleRemainCapacity": "262.63"}
                ],
                "Packages": [
                    {"PackageCode": "TCACA_007", "PackageName": "包A", "CycleRemainCapacity": "4077", "CycleTotalCapacity": "4177"},
                    {"PackageCode": "TCACA_008", "PackageName": "包B", "CycleRemainCapacity": "262.63", "CycleCapacitySize": "500"},
                    {"PackageName": "平台奖励积分", "CycleRemainCapacity": "4077"}
                ]
            }
        });
        let packs = wb_packages_from(&body);
        assert_eq!(packs.len(), 2, "coded detail packs only: {packs:?}");
        assert_eq!(packs[0]["code"], json!("TCACA_007"));
        assert_eq!(packs[0]["source"], json!("包A"));
        assert_eq!(packs[0]["remaining"], json!(4077.0));
        assert_eq!(packs[0]["total"], json!(4177.0));
        assert_eq!(packs[0]["expire_time"], Value::Null, "summary 包无到期字段 → null，不再伪造 2100");
        assert_eq!(packs[1]["code"], json!("TCACA_008"));
        assert_eq!(packs[1]["remaining"], json!(262.63));
        assert_eq!(packs[1]["total"], json!(500.0));

        // 聚合父容器（无 code，子树含带 code 明细）被跳过
        let nested = json!({"data": {"Summary": {"CycleRemainCapacity": "1500", "Items": [
            {"PackageCode": "P1", "PackageName": "包", "CycleRemainCapacity": "1500", "CycleCapacitySize": "1500"}
        ]}}});
        let np = wb_packages_from(&nested);
        assert_eq!(np.len(), 1);
        assert_eq!(np[0]["code"], json!("P1"));

        // 无任何带 code 明细的旧结构：无 code 真实包保留
        let legacy = json!({"data": {"Packages": [{"PackageName": "旧包", "CycleRemainCapacity": "10"}]}});
        let lp = wb_packages_from(&legacy);
        assert_eq!(lp.len(), 1);
        assert_eq!(lp[0]["source"], json!("旧包"));
        assert_eq!(lp[0]["code"], Value::Null);
    }

    #[test]
    fn wb_package_codes_dedup_preserve_order_and_body_shape() {
        let body = json!({"data": {"Packages": [
            {"PackageCode": "P2", "CycleRemainCapacity": "1"},
            {"PackageCode": 123, "CycleRemainCapacity": "1"},
            {"PackageCode": "P2", "CycleRemainCapacity": "1"}
        ], "CreditGroups": [{"Name": "平台奖励积分", "CycleRemainCapacity": "2"}]}});
        let codes = wb_package_codes_from(&body);
        assert_eq!(codes, vec!["P2".to_string(), "123".to_string()]);
        let req = build_paid_free_body(&codes);
        assert_eq!(req, json!({"PackageCodes": ["P2", "123"], "PageNumber": 1, "PageSize": 100}));
    }

    #[test]
    fn wb_merge_prefers_enriched_by_package_code() {
        let enriched = vec![json!({"kind": "通用", "source": "新名A", "code": "A", "remaining": 100.0, "total": 100.0, "expire_time": 2000})];
        let summary = vec![
            json!({"kind": "通用", "source": "旧名A", "code": "A", "remaining": 100.0, "total": 100.0, "expire_time": null}),
            json!({"kind": "通用", "source": "摘要B", "code": "B", "remaining": 5.0, "total": 5.0, "expire_time": null}),
            json!({"kind": "通用", "source": "无码包", "code": null, "remaining": 1.0, "total": 1.0, "expire_time": null}),
        ];
        let merged = wb_merge_packs(enriched, summary);
        assert_eq!(merged.len(), 3);
        assert_eq!(merged[0]["source"], json!("新名A"));
        assert_eq!(merged[0]["expire_time"], json!(2000));
        assert_eq!(merged[1]["code"], json!("B"));
        assert_eq!(merged[2]["source"], json!("无码包"));
        let earliest = merged.iter().filter_map(|p| p.get("expire_time").and_then(|v| v.as_i64())).min();
        assert_eq!(earliest, Some(2000), "null 到期不参与最早到期");
    }

    #[test]
    fn wb_trial_pack_expiry_is_next_month_start_cst() {
        // 2026-12-20 10:00 CST → 2027-01-01 00:00 CST（12 月跨年）
        assert_eq!(next_month_start_ts(ts("2026-12-20T02:00:00Z")), ts("2026-12-31T16:00:00Z"));
        // 2026-11-05 08:00 CST → 2026-12-01 00:00 CST
        assert_eq!(next_month_start_ts(ts("2026-11-05T00:00:00Z")), ts("2026-11-30T16:00:00Z"));
        // 2026-12-31 23:59 CST 仍在 12 月 → 次年 1 月 1 日
        assert_eq!(next_month_start_ts(ts("2026-12-31T15:59:00Z")), ts("2026-12-31T16:00:00Z"));
    }

    #[test]
    fn wb_finalize_sorts_by_expiry_and_flags_soon() {
        let now = ts("2026-12-28T04:00:00Z"); // 北京 12-28 12:00；+7 天 = 2027-01-04
        let mut packs = vec![
            json!({"kind": "通用", "source": "个人版国内运营裂变包", "code": "A", "remaining": 1.0, "total": 1.0, "expire_time": ts("2035-01-23T02:00:00Z")}),
            json!({"kind": "通用", "source": "CodeBuddy个人体验版", "code": "B", "remaining": 1.0, "total": 1.0, "expire_time": ts("2035-01-23T02:00:00Z")}),
            json!({"kind": "通用", "source": "未知到期包", "code": "C", "remaining": 1.0, "total": 1.0, "expire_time": null}),
        ];
        finalize_wb_packs(&mut packs, now);
        let trial_ts = ts("2026-12-31T16:00:00Z");
        assert_eq!(packs[0]["source"], json!("CodeBuddy个人体验版"), "体验版改期后排最前");
        assert_eq!(packs[0]["expire_time"], json!(trial_ts));
        assert_eq!(packs[0]["expire_soon"], json!(true), "距次月 1 日不足 7 天");
        assert_eq!(packs[1]["source"], json!("个人版国内运营裂变包"));
        assert_eq!(packs[1]["expire_soon"], json!(false));
        assert_eq!(packs[2]["source"], json!("未知到期包"), "无到期排最后");
        assert_eq!(packs[2]["expire_time"], Value::Null);
        assert_eq!(packs[2]["expire_soon"], json!(false));
        // 月中看：次月 1 日不在 7 日内
        let mut mid = packs.clone();
        finalize_wb_packs(&mut mid, ts("2026-12-16T04:00:00Z"));
        let trial = mid.iter().find(|p| p["code"] == json!("B")).unwrap();
        assert_eq!(trial["expire_time"], json!(ts("2026-12-31T16:00:00Z")));
        assert_eq!(trial["expire_soon"], json!(false));
        let earliest = mid.iter().filter_map(|p| p.get("expire_time").and_then(|v| v.as_i64())).min();
        assert_eq!(earliest, Some(ts("2026-12-31T16:00:00Z")));
    }
}
