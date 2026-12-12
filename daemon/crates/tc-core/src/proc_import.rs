//! 从「正在运行的客户端进程内存」里捞 JWT（root 直接读 /proc/<pid>/mem）。
//!
//! 参考 wicm84266964/Buddy2api 的 `wb_atrest.py`：桌面端把 accessToken/refreshToken
//! 落盘时换成了 `$wbEncrypted` 信封，静态密钥只存在于**运行中的进程内存**里，所以它的
//! 做法不是去解磁盘文件，而是 OpenProcess + 遍历可读区域把密钥捞回来。
//!
//! Android 上 root 能直接读 `/proc/<pid>/mem`，于是连「先找密钥再解密」都省了：
//! 直接在内存字节里找明文 JWT。客户端把凭证加密存储时，这条路仍然有效。

use std::io::{Read, Seek, SeekFrom};
use std::path::{Path, PathBuf};

use crate::token_import::{dedupe_sorted, extract_jwts, TokenHit};

/// 单进程扫描上限（默认 96 MiB，够覆盖 Dalvik/ART 堆里的字符串常量）。
pub const DEFAULT_MAX_BYTES: u64 = 96 * 1024 * 1024;
const CHUNK: usize = 1 << 20;
/// 每个分块尾部多读一点，避免 JWT 正好跨在块边界上被截断。
const OVERLAP: usize = 8 * 1024;

/// 扫描统计（写进 CLI 的 JSON，便于真机排查）。
#[derive(Default, Debug, Clone, Copy)]
pub struct ScanStats {
    pub pids_matched: usize,
    pub pids_scanned: usize,
    pub regions: usize,
    pub bytes: u64,
}

/// `/proc` 根目录；测试用 `TRAECLOCK_PROC_ROOT` 指向假目录。
pub fn proc_root() -> PathBuf {
    std::env::var("TRAECLOCK_PROC_ROOT")
        .map(PathBuf::from)
        .unwrap_or_else(|_| PathBuf::from("/proc"))
}

/// 扫所有 cmdline 命中 `matchers` 的进程。
pub fn scan_running_apps(matchers: &[String], max_bytes: u64) -> (Vec<TokenHit>, ScanStats) {
    scan_proc_root(&proc_root(), matchers, max_bytes)
}

pub fn scan_proc_root(
    root: &Path,
    matchers: &[String],
    max_bytes: u64,
) -> (Vec<TokenHit>, ScanStats) {
    let mut hits: Vec<TokenHit> = Vec::new();
    let mut stats = ScanStats::default();
    let Ok(rd) = std::fs::read_dir(root) else { return (hits, stats) };
    let mut pids: Vec<u32> = rd
        .flatten()
        .filter_map(|e| e.file_name().to_string_lossy().parse::<u32>().ok())
        .collect();
    pids.sort_unstable();
    for pid in pids {
        let dir = root.join(pid.to_string());
        let raw_cmd = std::fs::read(dir.join("cmdline")).unwrap_or_default();
        let cmd = String::from_utf8_lossy(&raw_cmd)
            .replace('\0', " ")
            .trim()
            .to_lowercase();
        if cmd.is_empty() || cmd.contains("traeclock") {
            continue;
        }
        if !matchers.iter().any(|m| cmd.contains(&m.to_lowercase())) {
            continue;
        }
        stats.pids_matched += 1;
        let Ok(maps) = std::fs::read_to_string(dir.join("maps")) else { continue };
        let Ok(mut mem) = std::fs::File::open(dir.join("mem")) else { continue };
        stats.pids_scanned += 1;
        let mut budget = max_bytes;
        for region in parse_maps(&maps) {
            if budget == 0 {
                break;
            }
            let len = region.end.saturating_sub(region.start);
            if len == 0 {
                continue;
            }
            let take = len.min(budget);
            budget -= take;
            stats.regions += 1;
            stats.bytes += take;
            read_region(&mut mem, region.start, take, pid, &mut hits);
        }
    }
    (dedupe_sorted(hits), stats)
}

#[derive(Debug, Clone, Copy)]
struct Region {
    start: u64,
    end: u64,
}

/// 解析 `/proc/<pid>/maps`：只保留可读的匿名/堆区域（`[heap]`、`[anon:…]`、无名段）。
fn parse_maps(maps: &str) -> Vec<Region> {
    let mut out = Vec::new();
    for line in maps.lines() {
        let mut it = line.split_whitespace();
        let Some(range) = it.next() else { continue };
        let Some(perms) = it.next() else { continue };
        if !perms.starts_with('r') {
            continue;
        }
        let Some((s, e)) = range.split_once('-') else { continue };
        let (Ok(start), Ok(end)) = (u64::from_str_radix(s, 16), u64::from_str_radix(e, 16)) else {
            continue;
        };
        // 第 6 列起是 pathname；跳过内核特殊页与文件映射（.so/.dex 里不会有我们要的 token）
        let path = line.split_whitespace().nth(5).unwrap_or("");
        if path.starts_with('[')
            && path != "[heap]"
            && !path.starts_with("[anon:")
        {
            continue;
        }
        if !path.is_empty() && !path.starts_with('[') {
            continue;
        }
        out.push(Region { start, end });
    }
    out
}

fn read_region(mem: &mut std::fs::File, start: u64, len: u64, pid: u32, hits: &mut Vec<TokenHit>) {
    let mut offset = 0u64;
    let mut carry: Vec<u8> = Vec::new();
    while offset < len {
        let want = ((len - offset) as usize).min(CHUNK);
        if mem.seek(SeekFrom::Start(start + offset)).is_err() {
            return;
        }
        let mut buf = vec![0u8; want];
        match mem.read(&mut buf) {
            Ok(0) => return,
            Ok(n) => buf.truncate(n),
            Err(_) => return,
        }
        let mut window = Vec::with_capacity(carry.len() + buf.len());
        window.extend_from_slice(&carry);
        window.extend_from_slice(&buf);
        for jwt in extract_jwts(&window) {
            let info = crate::jwt::parse(&jwt);
            let Some(user_id) = info.user_id else { continue };
            hits.push(TokenHit {
                user_id,
                exp_hours: info.exp_hours,
                source: format!("pid {pid} /proc/{pid}/mem"),
                jwt,
            });
        }
        let keep = window.len().min(OVERLAP);
        carry = window[window.len() - keep..].to_vec();
        offset += want as u64;
    }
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

    fn tmp(name: &str) -> PathBuf {
        let d = std::env::temp_dir().join(format!(
            "tc-proc-{}-{}-{}",
            std::process::id(),
            chrono::Utc::now().timestamp_millis(),
            name
        ));
        let _ = std::fs::remove_dir_all(&d);
        std::fs::create_dir_all(&d).unwrap();
        d
    }

    #[test]
    fn scans_only_matching_processes_and_only_anon_readable_regions() {
        let root = tmp("root");
        let jwt = fake_jwt("uid-proc-1", 4102444800);

        // pid 1：命中的客户端进程
        let p1 = root.join("1");
        std::fs::create_dir_all(&p1).unwrap();
        std::fs::write(p1.join("cmdline"), b"com.trae.client\0").unwrap();
        std::fs::write(
            p1.join("maps"),
            "1000-2000 rw-p 00000000 00:00 0 [heap]\n\
             2000-3000 r-xp 00000000 00:00 0 /system/lib64/libc.so\n\
             3000-4000 rw-p 00000000 00:00 0 [anon:dalvik-main space]\n\
             4000-5000 rw-p 00000000 00:00 0 [vvar]\n",
        )
        .unwrap();
        let mut mem = vec![0u8; 0x5000];
        mem[0x1010..0x1010 + jwt.len()].copy_from_slice(jwt.as_bytes());
        std::fs::write(p1.join("mem"), &mem).unwrap();

        // pid 2：本模块自己的 manager 包，必须跳过
        let p2 = root.join("2");
        std::fs::create_dir_all(&p2).unwrap();
        std::fs::write(p2.join("cmdline"), b"cn.traeclock.manager\0").unwrap();
        std::fs::write(p2.join("maps"), "1000-2000 rw-p 00000000 00:00 0 [heap]\n").unwrap();
        std::fs::write(p2.join("mem"), &mem).unwrap();

        // pid 3：无关进程
        let p3 = root.join("3");
        std::fs::create_dir_all(&p3).unwrap();
        std::fs::write(p3.join("cmdline"), b"com.android.systemui\0").unwrap();
        std::fs::write(p3.join("maps"), "1000-2000 rw-p 00000000 00:00 0 [heap]\n").unwrap();
        std::fs::write(p3.join("mem"), &mem).unwrap();

        let (hits, stats) = scan_proc_root(&root, &["trae".to_string()], DEFAULT_MAX_BYTES);
        assert_eq!(hits.len(), 1, "只从命中且非 traeclock 的进程里取到一条");
        assert_eq!(hits[0].user_id, "uid-proc-1");
        assert!(hits[0].source.contains("pid 1"));
        assert_eq!(stats.pids_matched, 1);
        assert_eq!(stats.pids_scanned, 1);
        assert_eq!(stats.regions, 2, "[heap] 与 [anon:…] 读，.so 与 [vvar] 跳过");
        assert!(stats.bytes > 0);

        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn missing_mem_is_skipped_without_panic() {
        let root = tmp("nomem");
        let p = root.join("42");
        std::fs::create_dir_all(&p).unwrap();
        std::fs::write(p.join("cmdline"), b"com.trae.client\0").unwrap();
        std::fs::write(p.join("maps"), "1000-2000 rw-p 00000000 00:00 0 [heap]\n").unwrap();
        let (hits, stats) = scan_proc_root(&root, &["trae".to_string()], DEFAULT_MAX_BYTES);
        assert!(hits.is_empty());
        assert_eq!(stats.pids_matched, 1);
        assert_eq!(stats.pids_scanned, 0, "打不开 mem 的不计为已扫");
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn respects_byte_budget() {
        let root = tmp("budget");
        let jwt = fake_jwt("uid-budget", 4102444800);
        let p = root.join("7");
        std::fs::create_dir_all(&p).unwrap();
        std::fs::write(p.join("cmdline"), b"com.trae.client\0").unwrap();
        std::fs::write(p.join("maps"), "0-400000 rw-p 00000000 00:00 0 [heap]\n").unwrap();
        let mut mem = vec![0u8; 0x400000];
        mem[0x200000..0x200000 + jwt.len()].copy_from_slice(jwt.as_bytes());
        std::fs::write(p.join("mem"), &mem).unwrap();

        let (hits, stats) = scan_proc_root(&root, &["trae".to_string()], 0x1000);
        assert!(hits.is_empty(), "预算只有 4 KiB，覆盖不到 2 MiB 处的 token");
        assert_eq!(stats.bytes, 0x1000);
        let _ = std::fs::remove_dir_all(&root);
    }
}

/// 进程探测结果：能不能读、读了多少、为什么读不到（SELinux 会挡在 open 上）。
#[derive(Debug, Clone)]
pub struct ProcProbe {
    pub pid: u32,
    pub cmdline: String,
    pub matched: bool,
    pub mem: String,
    pub regions: usize,
    pub bytes: u64,
}

/// 列出所有进程并逐个试读，给出可解释的结论（不返回 token 本身）。
pub fn probe_proc_root(root: &Path, matchers: &[String]) -> Vec<ProcProbe> {
    let mut out = Vec::new();
    let Ok(rd) = std::fs::read_dir(root) else { return out };
    let mut pids: Vec<u32> = rd
        .flatten()
        .filter_map(|e| e.file_name().to_string_lossy().parse::<u32>().ok())
        .collect();
    pids.sort_unstable();
    for pid in pids {
        let dir = root.join(pid.to_string());
        let raw = std::fs::read(dir.join("cmdline")).unwrap_or_default();
        let cmdline = String::from_utf8_lossy(&raw).replace('\0', " ").trim().to_string();
        if cmdline.is_empty() {
            continue;
        }
        let lower = cmdline.to_lowercase();
        // matchers 为空 = 全部列出（自检用），否则按名字命中且排除本模块 manager 包
        let matched = (matchers.is_empty()
            || matchers.iter().any(|m| lower.contains(&m.to_lowercase())))
            && !lower.contains("traeclock");
        let region_list = std::fs::read_to_string(dir.join("maps"))
            .map(|m| parse_maps(&m))
            .unwrap_or_default();
        let regions = region_list.len();
        let bytes = region_list
            .iter()
            .map(|r| r.end.saturating_sub(r.start))
            .sum::<u64>()
            .min(DEFAULT_MAX_BYTES);
        let mem = match std::fs::File::open(dir.join("mem")) {
            Ok(_) => "ok".to_string(),
            Err(e) => format!("{:?}", e.kind()),
        };
        out.push(ProcProbe {
            pid,
            cmdline,
            matched,
            mem,
            regions,
            bytes,
        });
    }
    out
}
