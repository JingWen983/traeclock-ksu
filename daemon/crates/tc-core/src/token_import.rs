//! 从本机已登录的应用数据里捞 JWT（root 读 /data/data/<pkg>）。
//!
//! 用途：Trae 的授权页（accounts.doubao.com）在 WebView 里被字节风控拦死，
//! 但用户手机上的 Trae 客户端本身是登录状态，它的 shared_prefs / files / databases
//! 里就躺着可用的 `Cloud-IDE-JWT`。与其让用户去浏览器里绕，不如直接读出来。

use std::path::{Path, PathBuf};

/// 单次导入的候选结果。
#[derive(Debug, Clone)]
pub struct TokenHit {
    pub user_id: String,
    pub exp_hours: Option<f64>,
    pub source: String,
    pub jwt: String,
}

/// 默认扫描上限：单个文件 8 MiB（数据库/偏好文件之外的巨大文件一律跳过）。
pub const DEFAULT_MAX_FILE_BYTES: u64 = 8 * 1024 * 1024;

/// 递归深度上限：Android 数据目录两层就够（shared_prefs/、files/、databases/）。
const MAX_DEPTH: usize = 4;

/// 扫描多个根目录，按 JWT 去重，按剩余有效小时数降序返回。
pub fn scan_roots(roots: &[PathBuf], max_bytes: u64) -> Vec<TokenHit> {
    let mut hits: Vec<TokenHit> = Vec::new();
    for root in roots {
        scan_dir(root, max_bytes, &mut hits, 0);
    }
    dedupe_sorted(hits)
}

/// 去重（同一 token 可能在多个文件/内存块里出现）并按剩余有效期降序。
pub fn dedupe_sorted(mut hits: Vec<TokenHit>) -> Vec<TokenHit> {
    hits.sort_by(|a, b| b.jwt.cmp(&a.jwt));
    hits.dedup_by(|a, b| a.jwt == b.jwt);
    // 剩余时间长的优先；无 exp 的排最后
    hits.sort_by(|a, b| {
        b.exp_hours
            .unwrap_or(f64::NEG_INFINITY)
            .partial_cmp(&a.exp_hours.unwrap_or(f64::NEG_INFINITY))
            .unwrap_or(std::cmp::Ordering::Equal)
    });
    hits
}

fn scan_dir(dir: &Path, max_bytes: u64, out: &mut Vec<TokenHit>, depth: usize) {
    if depth > MAX_DEPTH {
        return;
    }
    let Ok(rd) = std::fs::read_dir(dir) else { return };
    for entry in rd.flatten() {
        let path = entry.path();
        let Ok(meta) = entry.metadata() else { continue };
        if meta.is_dir() {
            scan_dir(&path, max_bytes, out, depth + 1);
            continue;
        }
        if !meta.is_file() || meta.len() == 0 || meta.len() > max_bytes {
            continue;
        }
        let Ok(bytes) = std::fs::read(&path) else { continue };
        for jwt in extract_jwts(&bytes) {
            let info = crate::jwt::parse(&jwt);
            let Some(user_id) = info.user_id else { continue };
            out.push(TokenHit {
                user_id,
                exp_hours: info.exp_hours,
                source: path.to_string_lossy().to_string(),
                jwt,
            });
        }
    }
}

/// 从任意字节流里抓形如 `xxx.yyy.zzz` 的 JWT（前缀 eyJ = `{"`）。
pub fn extract_jwts(bytes: &[u8]) -> Vec<String> {
    let mut found = Vec::new();
    let mut i = 0usize;
    while i + 3 <= bytes.len() {
        if bytes[i] == b'e' && bytes[i + 1] == b'y' && bytes[i + 2] == b'J' {
            let start = i;
            let mut j = i;
            while j < bytes.len() && is_jwt_byte(bytes[j]) {
                j += 1;
            }
            let candidate = &bytes[start..j];
            let dots = candidate.iter().filter(|b| **b == b'.').count();
            if candidate.len() >= 60 && dots >= 2 {
                found.push(String::from_utf8_lossy(candidate).to_string());
            }
            i = j.max(i + 1);
            continue;
        }
        i += 1;
    }
    found
}

fn is_jwt_byte(b: u8) -> bool {
    b.is_ascii_alphanumeric() || b == b'-' || b == b'_' || b == b'.' || b == b'='
}

#[cfg(test)]
mod tests {
    use super::*;
    use base64::Engine;

    fn enc(s: &str) -> String {
        base64::engine::general_purpose::URL_SAFE_NO_PAD.encode(s.as_bytes())
    }

    fn fake_jwt(user_id: &str, exp: i64) -> String {
        let payload = format!(r#"{{"data":{{"id":"{user_id}"}},"exp":{exp}}}"#);
        format!("{}.{}.sigx", enc(r#"{"alg":"HS256"}"#), enc(&payload))
    }

    fn tmpdir(name: &str) -> PathBuf {
        let d = std::env::temp_dir().join(format!(
            "tc-import-{}-{}-{}",
            std::process::id(),
            chrono::Utc::now().timestamp_millis(),
            name
        ));
        std::fs::create_dir_all(&d).unwrap();
        d
    }

    #[test]
    fn extract_finds_embedded_token_only() {
        let jwt = fake_jwt("u1", 4102444800);
        let blob = format!(r#"{{"token":"{jwt}","other":"eyJshort"}}"#);
        let found = extract_jwts(blob.as_bytes());
        assert_eq!(found.len(), 1);
        assert_eq!(found[0], jwt);
        assert!(extract_jwts(b"no token here at all").is_empty());
    }

    #[test]
    fn scan_finds_dedupes_and_sorts_by_expiry() {
        let root = tmpdir("root");
        let prefs = root.join("shared_prefs");
        std::fs::create_dir_all(&prefs).unwrap();
        let jwt_soon = fake_jwt("uid-soon", 1893456000);
        let jwt_late = fake_jwt("uid-late", 4102444800);
        // 同一个 late token 写两处 -> 必须去重
        std::fs::write(prefs.join("a.xml"), format!(r#"<string name="jwt">{jwt_late}</string>"#)).unwrap();
        std::fs::write(prefs.join("b.json"), format!(r#"{{"t":"{jwt_late}"}}"#)).unwrap();
        // 小文件里是 soon；超大文件里也是 soon -> 必须被 max_bytes 跳过
        std::fs::write(root.join("small.db"), format!("binary-ish {jwt_soon} tail")).unwrap();
        let big = format!("{jwt_soon}{}", "~".repeat(4096));
        std::fs::write(root.join("big.bin"), &big).unwrap();
        assert!(big.len() as u64 > 4096);

        let all = scan_roots(std::slice::from_ref(&root), DEFAULT_MAX_FILE_BYTES);
        assert_eq!(all.len(), 2, "late 出现两次只算一条，soon 两条路径算一条");
        assert_eq!(all[0].user_id, "uid-late", "剩余时间长的排前面");
        assert!(all[0].exp_hours.unwrap_or(0.0) > all[1].exp_hours.unwrap_or(0.0));
        assert!(all[0].source.ends_with("a.xml") || all[0].source.ends_with("b.json"));

        let capped = scan_roots(std::slice::from_ref(&root), 4096);
        assert_eq!(capped.len(), 2, "small.db 与 a.xml/b.json 都在 4096 以内");
        assert!(!capped.iter().any(|h| h.source.ends_with("big.bin")), "big.bin 被跳过");

        let _ = std::fs::remove_dir_all(&root);
    }
    #[test]
    fn scan_ignores_tokens_without_user_id() {
        let root = tmpdir("nouser");
        let payload = enc(r#"{"sub":""}"#);
        let bad = format!("{}.{}.sigx", enc(r#"{"alg":"none"}"#), payload);
        std::fs::write(root.join("x.txt"), format!("token={bad}")).unwrap();
        assert!(scan_roots(std::slice::from_ref(&root), DEFAULT_MAX_FILE_BYTES).is_empty());
        let _ = std::fs::remove_dir_all(&root);
    }
}

/// 目录探测结果：不看内容，只回答「这个目录到底能不能读、读了多少」。
#[derive(Debug, Clone)]
pub struct DirProbe {
    pub path: String,
    pub exists: bool,
    pub files: usize,
    pub bytes: u64,
    pub hits: usize,
    pub error: String,
}

/// 对每个根目录做一次「可读性体检」，用于真机排查（不返回 token 本身）。
pub fn probe_roots(roots: &[PathBuf], max_bytes: u64) -> Vec<DirProbe> {
    let mut out = Vec::new();
    for root in roots {
        let mut probe = DirProbe {
            path: root.to_string_lossy().to_string(),
            exists: root.exists(),
            files: 0,
            bytes: 0,
            hits: 0,
            error: String::new(),
        };
        if !probe.exists {
            probe.error = "目录不存在".into();
            out.push(probe);
            continue;
        }
        let mut hits: Vec<TokenHit> = Vec::new();
        probe_walk(root, max_bytes, &mut probe, &mut hits, 0);
        probe.hits = dedupe_sorted(hits).len();
        out.push(probe);
    }
    out
}

fn probe_walk(dir: &Path, max_bytes: u64, probe: &mut DirProbe, hits: &mut Vec<TokenHit>, depth: usize) {
    if depth > MAX_DEPTH {
        return;
    }
    let rd = match std::fs::read_dir(dir) {
        Ok(rd) => rd,
        Err(e) => {
            if probe.error.is_empty() {
                probe.error = format!("{}: {}", dir.display(), e);
            }
            return;
        }
    };
    for entry in rd.flatten() {
        let path = entry.path();
        let Ok(meta) = entry.metadata() else { continue };
        if meta.is_dir() {
            probe_walk(&path, max_bytes, probe, hits, depth + 1);
            continue;
        }
        if !meta.is_file() || meta.len() == 0 || meta.len() > max_bytes {
            continue;
        }
        match std::fs::read(&path) {
            Ok(bytes) => {
                probe.files += 1;
                probe.bytes += bytes.len() as u64;
                for jwt in extract_jwts(&bytes) {
                    let info = crate::jwt::parse(&jwt);
                    if let Some(user_id) = info.user_id {
                        hits.push(TokenHit {
                            user_id,
                            exp_hours: info.exp_hours,
                            source: path.to_string_lossy().to_string(),
                            jwt,
                        });
                    }
                }
            }
            Err(e) => {
                if probe.error.is_empty() {
                    probe.error = format!("{}: {}", path.display(), e);
                }
            }
        }
    }
}
