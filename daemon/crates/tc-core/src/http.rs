//! Shared HTTP layer: direct-connect agents (ureq never reads system/env
//! proxies — same as the source's "NO_PROXY=*" convention) and small JSON
//! POST/GET helpers returning (status, parsed, raw).
//!
//! status == 0 means transport-level failure (timeout / connection error),
//! mirroring the source's python-inherited convention.

use serde_json::Value;

/// 传输层错误 → 用户可读文案（移植自上游 friendly_net_err，issue #209）。
/// 原文保留在括号里方便排障；不认识的错误原样返回，避免吞掉诊断信息。
pub fn friendly_net_err(e: &str) -> String {
    let lower = e.to_lowercase();
    let hint = if lower.contains("dns") || lower.contains("resolve") || lower.contains("no such host") {
        "DNS 解析失败"
    } else if lower.contains("timed out") || lower.contains("timeout") {
        "连接超时"
    } else if lower.contains("refused") {
        "连接被拒绝"
    } else if lower.contains("reset") {
        "连接被重置"
    } else if lower.contains("certificate") || lower.contains("tls") {
        "TLS 握手失败"
    } else if lower.contains("unreachable") {
        "网络不可达"
    } else {
        return e.to_string();
    };
    format!("{hint}（{e}）")
}

/// Blocking agent with a total timeout. Direct-connect semantics.
pub fn agent(timeout_secs: u64) -> ureq::Agent {
    ureq::AgentBuilder::new()
        .timeout(std::time::Duration::from_secs(timeout_secs))
        .max_idle_connections(8)
        .max_idle_connections_per_host(8)
        .build()
}

/// POST JSON with headers → (http_status, parsed, raw_text).
pub fn post_json(
    agent: &ureq::Agent,
    url: &str,
    headers: &[(String, String)],
    body: &Value,
) -> (i32, Option<Value>, String) {
    let mut req = agent.post(url);
    for (k, v) in headers {
        req = req.set(k, v);
    }
    match req.send_string(&body.to_string()) {
        Ok(resp) => {
            let raw = resp.into_string().unwrap_or_default();
            let parsed = serde_json::from_str(&raw).ok();
            (200, parsed, raw)
        }
        Err(ureq::Error::Status(code, resp)) => {
            let raw = resp.into_string().unwrap_or_else(|e| format!("<read failed: {e}>"));
            let parsed = serde_json::from_str(&raw).ok();
            (code as i32, parsed, raw)
        }
        Err(e) => (0, None, friendly_net_err(&e.to_string())),
    }
}

/// GET with headers → (http_status, parsed, raw_text).
pub fn get_json(
    agent: &ureq::Agent,
    url: &str,
    headers: &[(String, String)],
) -> (i32, Option<Value>, String) {
    let mut req = agent.get(url);
    for (k, v) in headers {
        req = req.set(k, v);
    }
    match req.call() {
        Ok(resp) => {
            let raw = resp.into_string().unwrap_or_default();
            let parsed = serde_json::from_str(&raw).ok();
            (200, parsed, raw)
        }
        Err(ureq::Error::Status(code, resp)) => {
            let raw = resp.into_string().unwrap_or_else(|e| format!("<read failed: {e}>"));
            let parsed = serde_json::from_str(&raw).ok();
            (code as i32, parsed, raw)
        }
        Err(e) => (0, None, friendly_net_err(&e.to_string())),
    }
}

/// 净化后落日志的最大字符数（上游 fs_utils::UPSTREAM_BODY_LOG_MAX_CHARS = 2000）。
pub const UPSTREAM_BODY_LOG_MAX_CHARS: usize = 2000;

/// 上游异常响应体净化（移植自上游 fs_utils::sanitize_upstream_body_for_log，
/// 2026-12-24 docker sec / M 审查版）：JWT / token=value / 敏感键后随值 / 长 hex /
/// 长 opaque / sk- 密钥一律掩码；保留 invalid_grant / token is not active /
/// revoked 等分类关键词与 ≤6 位纯数字字段；折叠空白、去控制字符、限长 2000 字符。
pub fn sanitize_upstream_body_for_log(body: &str) -> String {
    let is_run_char = |c: char| {
        c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-' | '+' | '/' | '~' | '=')
    };
    let is_sensitive_key = |key: &str| {
        key.contains("token")
            || key.contains("secret")
            || key.contains("password")
            || key.contains("passwd")
            || key.contains("bearer")
            || key.contains("auth")
            || key.contains("credential")
            || key.contains("session")
            || key.contains("cookie")
            || key.contains("sid_guard")
            || key.contains("ttwid")
            || key.contains("accesskey")
            || key.contains("api_key")
            || key.contains("apikey")
            || key.ends_with("key")
    };
    let mut out = String::with_capacity(body.len().min(8192));
    let mut prev_token_key = false;
    let mut last_ws = false;
    let mut iter = body.chars().peekable();
    while let Some(&c) = iter.peek() {
        if is_run_char(c) {
            let mut run = String::new();
            while let Some(&nc) = iter.peek() {
                if is_run_char(nc) {
                    run.push(nc);
                    iter.next();
                } else {
                    break;
                }
            }
            let lc = run.to_ascii_lowercase();
            let eq_masked = match run.find('=') {
                Some(eq) => {
                    let key = run[..eq].to_ascii_lowercase();
                    if is_sensitive_key(&key) {
                        Some(format!("{}<token>", &run[..=eq]))
                    } else {
                        None
                    }
                }
                None => None,
            };
            let masked: Option<String> = if run.starts_with("eyJ") && run.matches('.').count() >= 2 {
                Some("<jwt>".to_string())
            } else if let Some(m) = eq_masked {
                Some(m)
            } else if run.len() >= 32 && run.chars().all(|c| c.is_ascii_hexdigit()) {
                Some("<hex>".to_string())
            } else if run.len() >= 64 {
                Some("<token>".to_string())
            } else if run.starts_with("sk-") && run.len() >= 16 {
                Some("<token>".to_string())
            } else if prev_token_key
                && (run.chars().any(|c| c.is_ascii_digit()) || run.len() >= 16)
                && !(run.chars().all(|c| c.is_ascii_digit()) && run.len() <= 6)
            {
                Some("<token>".to_string())
            } else {
                None
            };
            prev_token_key = if lc == "basic" || lc == "bearer" {
                prev_token_key
            } else {
                masked.is_none() && is_sensitive_key(&lc)
            };
            out.push_str(&masked.unwrap_or(run));
            last_ws = false;
        } else {
            iter.next();
            if c.is_whitespace() {
                if !last_ws {
                    out.push(' ');
                    last_ws = true;
                }
            } else if c.is_control() {
                continue;
            } else {
                out.push(c);
                last_ws = false;
            }
        }
    }
    let char_count = out.chars().count();
    if char_count <= UPSTREAM_BODY_LOG_MAX_CHARS {
        return out;
    }
    let cut = out
        .char_indices()
        .nth(UPSTREAM_BODY_LOG_MAX_CHARS)
        .map(|(i, _)| i)
        .unwrap_or(out.len());
    format!("{}…(净化后 {} 字符已截断)", &out[..cut], char_count)
}

/// 上游异常响应详情写入签到摘要日志（上游 3.9.15 log_upstream_response_detail 的本端落地：
/// 写 logs/checkin.log 便于在 App 内直接查看；经脱敏净化，绝不落 token）。
pub fn log_upstream_response_detail(
    store: &crate::store::Store,
    tag: &str,
    status: i32,
    body: &str,
) {
    let clean = sanitize_upstream_body_for_log(body);
    if clean.is_empty() {
        return;
    }
    store.append_checkin_log(&format!(
        "[{}] 上游异常响应[{}] HTTP {}: {}",
        chrono::Local::now().format("%Y-%m-%d %H:%M:%S"),
        tag,
        status,
        clean
    ));
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn agent_builds() {
        // no network involved — just ensure construction is sane
        let _a = agent(5);
    }

    #[test]
    fn sanitizer_masks_jwt_tokens_hex_and_sk_keys() {
        let jwt = "eyJhbGciOiJIUzI1NiJ9.eyJ1c2VyIjoxMjM0NX0.signaturepart123456";
        let s = sanitize_upstream_body_for_log(&format!("bad token {{\"access_token\":\"{jwt}\"}} jwt={jwt}"));
        assert!(!s.contains("eyJhbGci"), "{s}");
        assert!(s.contains("<jwt>"), "{s}");
        // token=value 同 run 形态
        let q = sanitize_upstream_body_for_log("https://x/cb?token=AbCdEf123456&code=42");
        assert!(q.contains("token=<token>"), "{q}");
        assert!(!q.contains("AbCdEf123456"), "{q}");
        // Authorization Bearer 头值
        let b = sanitize_upstream_body_for_log("Authorization: Bearer shorttok123 ok");
        assert!(!b.contains("shorttok123"), "{b}");
        assert!(b.contains("<token>"), "{b}");
        // ≥32 hex / ≥64 opaque / sk-
        assert_eq!(sanitize_upstream_body_for_log(&"a".repeat(300)), "<hex>");
        assert_eq!(sanitize_upstream_body_for_log(&"Z".repeat(64)), "<token>");
        assert_eq!(
            sanitize_upstream_body_for_log(&format!("sk-{}", "x".repeat(40))).as_str(),
            "<token>"
        );
    }

    #[test]
    fn sanitizer_preserves_classification_keywords_and_small_numbers() {
        let d = "invalid_grant: refresh token revoked; token is not active";
        let s = sanitize_upstream_body_for_log(d);
        assert_eq!(s, d, "会话分类与吊销关键词不得被掩码破坏: {s}");
        assert_eq!(
            sanitize_upstream_body_for_log("{\"total_tokens\": 4096}"),
            "{\"total_tokens\": 4096}"
        );
        // 多行 HTML 折叠单行
        assert_eq!(
            sanitize_upstream_body_for_log("<html>\r\n  <body>Blocked\r\n</body>\n</html>"),
            "<html> <body>Blocked </body> </html>"
        );
    }

    #[test]
    fn sanitizer_caps_length_after_masking() {
        let body = format!("{} 结尾", "错".repeat(2500));
        let s = sanitize_upstream_body_for_log(&body);
        assert!(s.contains("已截断"), "{s}");
        let prefix = s.split('…').next().unwrap_or("");
        assert_eq!(prefix.chars().count(), UPSTREAM_BODY_LOG_MAX_CHARS);
    }
}
