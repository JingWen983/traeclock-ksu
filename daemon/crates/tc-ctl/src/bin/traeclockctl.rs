//! traeclockctl — management CLI. All subcommands print a single JSON object
//! on the last line (the manager app parses this via `su -c`).
//!
//! Subcommands:
//!   status                      — daemon/config/next-run overview
//!   accounts [app]              — list accounts (credentials masked)
//!   add <app> <json>            — upsert one account from a JSON blob
//!   remove <app> <user_id>      — remove one account
//!   enable/disable <app> <uid>  — toggle an account
//!   run-now [app]               — run a round immediately (skips window wait)
//!   config [json]               — get (no arg) or merge-set config
//!   log [n]                     — last n NDJSON events
//!   checkin-log                 — human summary log
//!   trae-login-url              — start a Trae OAuth session → {url, state}
//!   trae-callback <url>         — finish a Trae OAuth login from the callback
//!   trae-add-jwt <jwt> [name]   — 直接粘贴 Trae JWT 建账号（不经过网页授权，v0.5.35）
//!   trae-import-local [dir...]  — 从本机 Trae 客户端数据里直接导入 JWT（v0.5.40）
//!   trae-refresh <uid>          — force refresh one Trae account
//!   wb-start <name?>            — WorkBuddy OAuth: state → {state, auth_url}
//!   wb-poll <state>             — WorkBuddy OAuth: poll once → token if done
//!   wb-refresh <uid>            — force refresh one WorkBuddy account (v0.5.49)
//!   clear-cooldown [uid|all]    — 清除账号冷却 / WB 重登标记（永久冷却与 needs_relogin 均在范围内）

use std::io::Write;
use std::path::PathBuf;

use tc_core::config::AppConfig;
use tc_core::events::{Event, Sink};
use tc_core::store::{Account, AccountsFile, Store, APP_TRAE, APP_WB};

const DATA_DIR_ENV: &str = "TRAECLOCK_DATA_DIR";
const DEFAULT_DATA_DIR: &str = "/data/adb/traeclock";

struct StdoutSink;

impl Sink for StdoutSink {
    fn emit(&mut self, ev: &Event) {
        println!("{}", ev.to_line());
        let _ = std::io::stdout().flush();
    }
}

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let data_dir = PathBuf::from(
        std::env::var(DATA_DIR_ENV).unwrap_or_else(|_| DEFAULT_DATA_DIR.to_string()),
    );
    let store = Store::new(&data_dir);
    let _ = store.ensure_dirs();

    let code = match args.first().map(String::as_str) {
        Some("status") => cmd_status(&store),
        Some("credits") => cmd_credits(&store),
        Some("credit-diffs") => cmd_credit_diffs(&store),
        Some("debug-credits") => cmd_debug_credits(&store),
        Some("accounts") => cmd_accounts(&store, args.get(1).map(String::as_str)),
        Some("add") => cmd_add(&store, &args[1..]),
        Some("remove") => cmd_remove(&store, &args[1..]),
        Some("enable") => cmd_set_enabled(&store, &args[1..], true),
        Some("disable") => cmd_set_enabled(&store, &args[1..], false),
        Some("run-now") => cmd_run_now(&store, args.get(1).map(String::as_str)),
        Some("config") => cmd_config(&store, &args[1..]),
        Some("log") => cmd_log(&store, args.get(1)),
        Some("clean-logs") => cmd_clean_logs(&store, args.get(1)),
        Some("clear-cooldown") => cmd_clear_cooldown(&store, args.get(1).map(String::as_str)),
        Some("checkin-log") => cmd_checkin_log(&store),
        Some("trae-login-url") => cmd_trae_login_url(&store),
        Some("trae-wait") => cmd_trae_wait(args.get(1).map(|s| s.as_str())),
        Some("trae-callback") => cmd_trae_callback(&store, args.get(1).map(|s| s.as_str())),
        Some("trae-add-jwt") => cmd_trae_add_jwt(&store, &args[1..]),
        Some("trae-import-local") => cmd_trae_import_local(&store, &args[1..]),
        Some("trae-import-probe") => cmd_trae_import_probe(&store, &args[1..]),
        Some("trae-refresh") => cmd_trae_refresh(&store, args.get(1).map(String::as_str)),
        Some("wb-start") => cmd_wb_start(&store),
        Some("wb-poll") => cmd_wb_poll(&store, args.get(1).map(String::as_str)),
        Some("wb-refresh") => cmd_wb_refresh(&store, args.get(1).map(String::as_str)),
        Some("daemon-pid") => cmd_daemon_pid(&store),
        _ => {
            print_usage();
            2
        }
    };
    std::process::exit(code);
}

fn print_usage() {
    eprintln!(
        "usage: traeclockctl <status|accounts|add|remove|enable|disable|run-now|config|log|checkin-log|clean-logs|\
trae-login-url|trae-callback|trae-add-jwt|trae-import-local|trae-import-probe|trae-refresh|wb-start|wb-poll|wb-refresh|clear-cooldown|credits|credit-diffs|debug-credits|daemon-pid> [args]"
    );
}

fn ok_json(v: serde_json::Value) -> i32 {
    println!("{}", v);
    0
}

fn err_json(msg: String) -> i32 {
    println!("{}", serde_json::json!({ "ok": false, "error": msg }));
    1
}

fn cmd_credits(store: &Store) -> i32 {
    let cfg = store.config();
    ok_json(tc_core::credits::refresh_all(store, &cfg))
}

/// Check-in credit changes (before/after per round), newest first.
fn cmd_credit_diffs(store: &Store) -> i32 {
    let state = store.state();
    let mut diffs = state.credit_diffs;
    diffs.sort_by(|a, b| (b.date.clone() + " " + &b.time).cmp(&(a.date.clone() + " " + &a.time)));
    ok_json(serde_json::json!({ "ok": true, "diffs": diffs }))
}

/// RAW credit endpoint responses per account (diagnostics for parse bugs such
/// as the doubled WB balance). Response bodies only — tokens never included.
fn cmd_debug_credits(store: &Store) -> i32 {
    let cfg = store.config();
    let agent = tc_core::http::agent(30);
    let mut out: Vec<serde_json::Value> = Vec::new();
    for a in store.accounts().accounts.iter().filter(|a| a.enabled) {
        let entry = match a.app.as_str() {
            APP_WB => {
                let (status, body) = tc_core::credits::wb_summary_raw(&agent, &cfg, a);
                serde_json::json!({
                    "app": "wb", "user_id": a.user_id,
                    "http_status": status, "response": body,
                })
            }
            APP_TRAE => {
                let (status, body) = tc_core::credits::trae_usage_raw(&agent, &cfg, a);
                serde_json::json!({
                    "app": "trae", "user_id": a.user_id,
                    "http_status": status, "response": body,
                })
            }
            _ => continue,
        };
        out.push(entry);
    }
    ok_json(serde_json::json!({ "ok": true, "debug": out }))
}

fn cmd_status(store: &Store) -> i32 {
    let cfg = store.config();
    let acc = store.accounts();
    let state = store.state();
    let cds = store.cooldowns();
    let now = chrono::Local::now();
    let now_ts = now.timestamp();
    let mut next: Option<serde_json::Value> = None;
    for app in [APP_TRAE, APP_WB] {
        // v0.5.45: same next_due() the daemon sleeps on — countdown and actual
        // behavior share one implementation (fixes 24h drift / premature 0).
        let enabled_accounts = acc
            .accounts
            .iter()
            .filter(|a| a.app == app && a.enabled)
            .count();
        let earliest = acc
            .accounts
            .iter()
            .filter(|a| a.app == app && a.enabled)
            .filter_map(|a| cds.cooldowns.get(&a.user_id))
            .map(|e| e.until)
            .filter(|u| *u > now_ts && *u < 9_999_999_999)
            .min();
        let last = state.last_rounds.get(app);
        let facts = tc_core::schedule::SchedFacts {
            enabled_accounts,
            last_round: last.cloned(),
            earliest_cooldown_until: earliest,
        };
        let ran_today = last
            .map(|r| tc_core::schedule::closed_today(r, now))
            .unwrap_or(false);
        let (st, in_secs, at) = match tc_core::schedule::next_due(&cfg, app, &facts, now) {
            tc_core::schedule::NextDue::RunNow => ("run_now", 0i64, now_ts),
            tc_core::schedule::NextDue::At(t) => ("at", (t - now_ts).max(0), t),
            tc_core::schedule::NextDue::DoneForToday => ("done", -1i64, 0i64),
        };
        if st == "done" {
            continue;
        }
        let entry = serde_json::json!({
            "app": app, "state": st, "in_secs": in_secs, "at": at, "ran_today": ran_today,
        });
        if next.as_ref().map(|n| n["in_secs"].as_i64().unwrap_or(i64::MAX) > in_secs).unwrap_or(true) {
            next = Some(entry);
        }
    }
    ok_json(serde_json::json!({
        "ok": true,
        "data_dir": store.data_dir.display().to_string(),
        "daemon_pid": std::fs::read_to_string(store.data_dir.join("daemon.pid")).ok()
            .and_then(|s| s.trim().parse::<u32>().ok()),
        "config": cfg,
        "counts": count_accounts(&acc),
        "last_rounds": state.last_rounds,
        "next": next,
    }))
}

fn count_accounts(acc: &AccountsFile) -> serde_json::Value {
    let mut m = serde_json::Map::new();
    for app in [APP_TRAE, APP_WB] {
        let list: Vec<&Account> = acc.accounts.iter().filter(|a| a.app == app).collect();
        m.insert(
            app.to_string(),
            serde_json::json!({
                "total": list.len(),
                "enabled": list.iter().filter(|a| a.enabled).count(),
                "needs_relogin": list.iter().filter(|a| a.needs_relogin).count(),
            }),
        );
    }
    serde_json::Value::Object(m)
}

fn mask(s: &Option<String>) -> String {
    match s {
        Some(v) if v.len() > 12 => format!("{}…{}", &v[..6], &v[v.len() - 4..]),
        Some(v) if !v.is_empty() => "…".to_string(),
        _ => String::new(),
    }
}

fn cmd_accounts(store: &Store, app: Option<&str>) -> i32 {
    let acc = store.accounts();
    let cfg = store.config();
    let mut out = Vec::new();
    for a in &acc.accounts {
        if let Some(filter) = app {
            if a.app != filter {
                continue;
            }
        }
        let jwt_info = a.jwt.as_deref().map(tc_core::jwt::parse);
        out.push(serde_json::json!({
            "app": a.app,
            "user_id": a.user_id,
            "name": a.name,
            "group": a.group,
            "enabled": a.enabled,
            "needs_relogin": a.needs_relogin,
            "relogin_reason": a.relogin_reason,
            "jwt_status": tc_core::jwt::status_of(jwt_info.as_ref().and_then(|i| i.exp_hours)),
            "jwt_exp_hours": jwt_info.as_ref().and_then(|i| i.exp_hours),
            "jwt_masked": mask(&a.jwt),
            "has_refresh_token": a.refresh_token.as_ref().map(|s| !s.is_empty()).unwrap_or(false),
            "access_token_expires_at": a.access_token_expires_at,
            "device_id": cfg.device_map.get(&a.user_id).map(|d| d.device_id.clone())
                .or_else(|| tc_core::fingerprint::derive_device(&a.user_id).device_id.into()),
        }));
    }
    ok_json(serde_json::json!({ "ok": true, "accounts": out }))
}

fn cmd_add(store: &Store, args: &[String]) -> i32 {
    let Some(app) = args.first() else { return err_json("缺少 app 参数".into()) };
    let raw = args.get(1..).map(|r| r.join(" ")).unwrap_or_default();
    let Ok(v) = serde_json::from_str::<serde_json::Value>(&raw) else {
        return err_json("账号 JSON 解析失败".into());
    };
    let user_id = tc_core::envelope::dig(&v, &["user_id", "userId", "uid"])
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .to_string();
    if user_id.is_empty() {
        return err_json("账号 JSON 缺少 user_id/uid".into());
    }
    let mut file = store.accounts();
    let now = tc_core::util::now_iso_local();
    if let Some(existing) = file
        .accounts
        .iter_mut()
        .find(|a| a.app == *app && a.user_id == user_id)
    {
        merge_account(existing, &v, app, &now);
    } else {
        let mut a = Account {
            app: app.to_string(),
            user_id: user_id.clone(),
            name: tc_core::envelope::dig(&v, &["name", "nickname"])
                .and_then(|x| x.as_str())
                .unwrap_or(&user_id)
                .to_string(),
            enabled: true,
            created_at: Some(now.clone()),
            ..Default::default()
        };
        merge_account(&mut a, &v, app, &now);
        file.accounts.push(a);
    }
    match store.save_accounts(&file) {
        Ok(_) => ok_json(serde_json::json!({ "ok": true, "user_id": user_id })),
        Err(e) => err_json(e),
    }
}


/// v0.5.35：应用内「粘贴 JWT」登录。不经过 Trae 的授权页（那页是纯 CSR，WebView 里容易白屏），
/// 直接从用户已有的凭证建账号：JWT payload 里的 data.id / auth_id / sub 就是 user_id。
fn cmd_trae_add_jwt(store: &Store, args: &[String]) -> i32 {
    let raw = args.first().map(String::as_str).unwrap_or("").trim();
    if raw.is_empty() {
        return err_json("缺少 JWT 参数（可带 Cloud-IDE-JWT / Bearer 前缀）".into());
    }
    let name = args
        .get(1)
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());
    match store.add_trae_jwt(raw, name.as_deref()) {
        Ok((user_id, exp_hours, cleared)) => ok_json(serde_json::json!({
            "ok": true,
            "user_id": user_id,
            "expires_in_hours": exp_hours,
            "cooldowns_cleared": cleared
        })),
        Err(e) => err_json(e),
    }
}

/// v0.5.40：从本机已登录的 Trae 客户端数据里直接捞 JWT —— 完全不经过网页。
/// 授权页在 WebView 里被风控拦死时，这是唯一「点一下就能用」的路。
fn cmd_trae_import_local(store: &Store, args: &[String]) -> i32 {
    let explicit: Vec<std::path::PathBuf> = args
        .iter()
        .map(|s| s.trim())
        .filter(|s| !s.is_empty())
        .map(std::path::PathBuf::from)
        .collect();
    let used_default_roots = explicit.is_empty();
    let roots = if used_default_roots { default_app_roots() } else { explicit };
    // 第一梯队：磁盘上的应用数据（明文 / 可读的 prefs·db）
    let mut hits = if roots.is_empty() {
        Vec::new()
    } else {
        tc_core::token_import::scan_roots(&roots, tc_core::token_import::DEFAULT_MAX_FILE_BYTES)
    };
    let mut via = "files";
    // 第二梯队（参考 Buddy2api 的 wb_atrest.py）：客户端把凭证加密落盘时，磁盘上只剩
    // `$wbEncrypted` 之类信封，明文只在运行中的进程内存里 —— root 直接读 /proc/<pid>/mem。
    let mut mem_stats: Option<tc_core::proc_import::ScanStats> = None;
    if hits.is_empty() {
        let matchers = vec!["trae".to_string()];
        let (mem_hits, stats) = tc_core::proc_import::scan_running_apps(
            &matchers,
            tc_core::proc_import::DEFAULT_MAX_BYTES,
        );
        mem_stats = Some(stats);
        if !mem_hits.is_empty() {
            hits = mem_hits;
            via = "proc";
        }
    }
    let Some(best) = hits.first() else {
        let scanned = mem_stats.unwrap_or_default();
        return err_json(format!(
            "没找到可用的 Trae JWT：应用目录 {} 个、进程内存匹配 {} 个进程 / 读 {} 个区域 / {} KiB。\
             确认 Trae 客户端已登录并在运行，或改用「粘贴 JWT」登录。",
            roots.len(),
            scanned.pids_matched,
            scanned.regions,
            scanned.bytes / 1024
        ));
    };
    match store.add_trae_jwt(&best.jwt, None) {
        Ok((user_id, exp_hours, cleared)) => {
            let stats = mem_stats.unwrap_or_default();
            ok_json(serde_json::json!({
                "ok": true,
                "user_id": user_id,
                "expires_in_hours": exp_hours,
                "cooldowns_cleared": cleared,
                "candidates": hits.len(),
                "source": best.source,
                "via": via,
                "scanned_app_dirs": roots.len(),
                "used_default_roots": used_default_roots,
                "mem_pids_matched": stats.pids_matched,
                "mem_pids_scanned": stats.pids_scanned,
                "mem_regions": stats.regions,
                "mem_bytes": stats.bytes
            }))
        }
        Err(e) => err_json(e),
    }
}

/// 见 cmd_trae_import_probe

/// v0.5.44：导入自检 —— 只回答「扫了哪些目录 / 哪些进程、读不读得动、为什么读不到」，
/// 不返回 token 本身。给真机排查用：pids_matched > 0 但 mem != ok 就是 SELinux 拦在读上。
fn cmd_trae_import_probe(_store: &Store, args: &[String]) -> i32 {
    let explicit: Vec<std::path::PathBuf> = args
        .iter()
        .filter(|s| !s.starts_with("--"))
        .map(|s| s.trim())
        .filter(|s| !s.is_empty())
        .map(std::path::PathBuf::from)
        .collect();
    let roots = if explicit.is_empty() { default_app_roots() } else { explicit };
    let dirs = tc_core::token_import::probe_roots(&roots, tc_core::token_import::DEFAULT_MAX_FILE_BYTES);
    let all = args.iter().any(|a| a == "--all");
    let matchers: Vec<String> = if all {
        Vec::new()
    } else {
        vec!["trae".to_string(), "codebuddy".to_string(), "workbuddy".to_string()]
    };
    let procs = tc_core::proc_import::probe_proc_root(&tc_core::proc_import::proc_root(), &matchers);
    let selinux = std::fs::read_to_string("/sys/fs/selinux/enforce")
        .ok()
        .map(|s| s.trim().to_string());
    let dirs_json: Vec<serde_json::Value> = dirs
        .iter()
        .map(|d| {
            serde_json::json!({
                "path": d.path,
                "exists": d.exists,
                "files": d.files,
                "bytes": d.bytes,
                "hits": d.hits,
                "error": d.error,
            })
        })
        .collect();
    let procs_json: Vec<serde_json::Value> = procs
        .iter()
        .map(|p| {
            serde_json::json!({
                "pid": p.pid,
                "cmdline": p.cmdline.chars().take(120).collect::<String>(),
                "matched": p.matched,
                "mem": p.mem,
                "regions": p.regions,
                "bytes": p.bytes,
            })
        })
        .collect();
    let uid = proc_uid();
    ok_json(serde_json::json!({
        "ok": true,
        "uid": uid,
        "selinux_enforce": selinux,
        "app_root_count": roots.len(),
        "app_dirs": dirs_json,
        "process_matched": procs_json.iter().filter(|p| p["matched"] == true).count(),
        "processes": procs_json,
    }))
}

fn proc_uid() -> i64 {
    std::fs::read_to_string("/proc/self/status")
        .ok()
        .and_then(|s| {
            s.lines()
                .find(|l| l.starts_with("Uid:"))
                .and_then(|l| l.split_whitespace().nth(1).and_then(|v| v.parse().ok()))
        })
        .unwrap_or(-1)
}

/// 包名猜不出来，就把 /data/data、/data/user/0、/sdcard/Android/data 里名字带 trae 的都扫一遍
/// （排除本模块自己的 manager 包）。
fn default_app_roots() -> Vec<std::path::PathBuf> {
    let mut out: Vec<std::path::PathBuf> = Vec::new();
    for base in ["/data/data", "/data/user/0", "/sdcard/Android/data"] {
        let Ok(rd) = std::fs::read_dir(base) else { continue };
        for entry in rd.flatten() {
            let name = entry.file_name().to_string_lossy().to_lowercase();
            let is_trae = name.contains("trae") && !name.contains("traeclock");
            if is_trae && entry.path().is_dir() && !out.contains(&entry.path()) {
                out.push(entry.path());
            }
        }
    }
    out
}

fn merge_account(a: &mut Account, v: &serde_json::Value, app: &str, now: &str) {
    let dig = |keys: &[&str]| {
        tc_core::envelope::dig(v, keys).and_then(|x| x.as_str()).map(String::from)
    };
    if let Some(n) = dig(&["name", "nickname"]) {
        if !n.is_empty() {
            a.name = n;
        }
    }
    if let Some(g) = dig(&["group"]) {
        a.group = Some(g);
    }
    a.updated_at = Some(now.to_string());
    match app {
        APP_TRAE => {
            if let Some(j) = dig(&["jwt", "access_token", "accessToken"]) {
                a.jwt = Some(j);
            }
            if let Some(rt) = dig(&["refresh_token", "refreshToken"]) {
                a.refresh_token = Some(rt);
            }
            if let Some(exp) = tc_core::envelope::dig(v, &["refresh_token_expires_at"]).and_then(|x| x.as_i64()) {
                a.refresh_token_expires_at = Some(if exp > 10_000_000_000 { exp / 1000 } else { exp });
            }
        }
        APP_WB => {
            if let Some(at) = dig(&["access_token", "accessToken", "token"]) {
                a.access_token = Some(at);
            }
            if let Some(rt) = dig(&["refresh_token", "refreshToken"]) {
                a.refresh_token = Some(rt);
            }
            if let Some(d) = dig(&["domain"]) {
                a.domain = Some(d);
            }
            a.needs_relogin = false;
            a.relogin_reason.clear();
            a.last_401_at = None;
        }
        _ => {}
    }
}

fn cmd_remove(store: &Store, args: &[String]) -> i32 {
    let (Some(app), Some(uid)) = (args.first(), args.get(1)) else {
        return err_json("用法: remove <app> <user_id>".into());
    };
    let mut file = store.accounts();
    let before = file.accounts.len();
    file.accounts.retain(|a| !(a.app == *app && a.user_id == *uid));
    if file.accounts.len() == before {
        return err_json("账号不存在".into());
    }
    match store.save_accounts(&file) {
        Ok(_) => ok_json(serde_json::json!({ "ok": true })),
        Err(e) => err_json(e),
    }
}

fn cmd_set_enabled(store: &Store, args: &[String], enabled: bool) -> i32 {
    let (Some(app), Some(uid)) = (args.first(), args.get(1)) else {
        return err_json("用法: enable|disable <app> <user_id>".into());
    };
    let mut file = store.accounts();
    let mut hit = false;
    for a in file.accounts.iter_mut() {
        if a.app == *app && a.user_id == *uid {
            a.enabled = enabled;
            a.updated_at = Some(tc_core::util::now_iso_local());
            hit = true;
        }
    }
    if !hit {
        return err_json("账号不存在".into());
    }
    match store.save_accounts(&file) {
        Ok(_) => ok_json(serde_json::json!({ "ok": true })),
        Err(e) => err_json(e),
    }
}

fn cmd_run_now(store: &Store, app: Option<&str>) -> i32 {
    let cfg = store.config();
    let mut sink = StdoutSink;
    let v = match app {
        Some(a) => match tc_core::runner::run_one(store, &cfg, a, &mut sink) {
            Some(v) => v,
            None => return err_json(format!("未知或未启用的 app: {a}")),
        },
        None => tc_core::runner::run_all(store, &cfg, &mut sink),
    };
    ok_json(serde_json::json!({ "ok": true, "result": v }))
}

fn cmd_config(store: &Store, args: &[String]) -> i32 {
    if args.is_empty() {
        return ok_json(serde_json::json!({ "ok": true, "config": store.config() }));
    }
    let raw = args.join(" ");
    let Ok(patch) = serde_json::from_str::<serde_json::Value>(&raw) else {
        return err_json("config JSON 解析失败".into());
    };
    let cfg = store.config();
    let merged: AppConfig = match serde_json::from_value::<AppConfig>(merge_json(
        serde_json::to_value(&cfg).unwrap_or_default(),
        patch,
    )) {
        Ok(c) => c.sanitized(),
        Err(_) => cfg.clone(),
    };
    match store.save_config(&merged) {
        Ok(_) => ok_json(serde_json::json!({ "ok": true, "config": merged })),
        Err(e) => err_json(e),
    }
}

/// Shallow-deep merge for config patches (objects merge, arrays replace).
fn merge_json(base: serde_json::Value, patch: serde_json::Value) -> serde_json::Value {
    match (base, patch) {
        (serde_json::Value::Object(mut b), serde_json::Value::Object(p)) => {
            for (k, v) in p {
                let nv = if v.is_object() {
                    merge_json(b.get(&k).cloned().unwrap_or(serde_json::Value::Null), v)
                } else {
                    v
                };
                b.insert(k, nv);
            }
            serde_json::Value::Object(b)
        }
        (_, p) => p,
    }
}

fn cmd_log(store: &Store, n: Option<&String>) -> i32 {
    let n: usize = n.and_then(|s| s.parse().ok()).unwrap_or(200);
    ok_json(serde_json::json!({ "ok": true, "lines": store.tail_events(n) }))
}

/// clean-logs [days] — drop log lines/files older than the window (default 7
/// days). Operates only on logs/ inside the data dir.
fn cmd_clean_logs(store: &Store, days: Option<&String>) -> i32 {
    let days: u32 = days.and_then(|s| s.parse().ok()).unwrap_or(7);
    if days == 0 {
        return err_json("days must be >= 1 (0 would wipe all logs; remove logs/ manually if needed)".into());
    }
    match store.clean_logs_older_than(days) {
        Ok((removed_files, kept_lines)) => ok_json(serde_json::json!({
            "ok": true,
            "days": days,
            "removed_files": removed_files,
            "kept_lines": kept_lines,
        })),
        Err(e) => err_json(e),
    }
}

fn cmd_checkin_log(store: &Store) -> i32 {
    let path = store.data_dir.join("logs").join("checkin.log");
    let raw = std::fs::read_to_string(path).unwrap_or_default();
    let lines: Vec<&str> = raw.lines().collect();
    let start = lines.len().saturating_sub(200);
    ok_json(serde_json::json!({ "ok": true, "lines": lines[start..] }))
}

// ── Trae OAuth (login_url + loopback callback receiver) ─────────────────────

const TRAE_LOOPBACK_PORT: u16 = tc_core::trae_oauth::LOOPBACK_PORT;

fn cmd_trae_login_url(store: &Store) -> i32 {
    let identity = load_identity_sync_cfg(store);
    // KEY FIX: persist the identity NOW — the authorization page registers
    // this device; if load_identity regenerated a different key on the
    // exchange call, the server rejects with 20403 Device not match.
    if let Err(e) = store.save_json("trae_identity.json", &identity) {
        return err_json(e);
    }
    let (url, pending) = match tc_core::trae_oauth::login_url(&identity, "Android", "15") {
        Ok(x) => x,
        Err(e) => return err_json(e),
    };
    if let Err(e) = store.save_json("trae_pending_login.json", &pending) {
        return err_json(e);
    }
    ok_json(serde_json::json!({ "ok": true, "url": url, "state": pending.state, "port": TRAE_LOOPBACK_PORT }))
}

fn cmd_trae_callback(store: &Store, url: Option<&str>) -> i32 {
    let Some(url) = url else { return err_json("缺少回调 URL 参数".into()) };
    finish_trae_login(store, url)
}

fn cmd_trae_refresh(store: &Store, uid: Option<&str>) -> i32 {
    let Some(uid) = uid else { return err_json("缺少 user_id 参数".into()) };
    let file = store.accounts();
    let Some(acc) = file.accounts.iter().find(|a| a.app == APP_TRAE && a.user_id == uid) else {
        return err_json("账号不存在".into());
    };
    let Some(rt) = acc.refresh_token.as_ref().filter(|s| !s.is_empty()) else {
        return err_json("该账号无 refresh_token".into());
    };
    let identity = load_identity_sync_cfg(store);
    let agent = tc_core::http::agent(30);
    match tc_core::trae_oauth::exchange_token_refresh(&agent, &identity, rt) {
        Ok(r) => {
            let jwt_full = format!("Cloud-IDE-JWT {}", r.access_token);
            let info = tc_core::jwt::parse(&jwt_full);
            if let Some(new_uid) = &info.user_id {
                if new_uid != uid {
                    return err_json(format!("刷新后 user_id 不匹配: 期望={uid}, 实际={new_uid}"));
                }
            }
            // refreshed JWT re-binds to the module identity device — write the
            // device_map entry too (same as fresh logins, issue #76 semantics)
            let mut cfg = store.config();
            let dev_entry = cfg
                .device_map
                .entry(uid.to_string())
                .or_insert_with(|| tc_core::fingerprint::derive_device(uid));
            let mut dev_entry = dev_entry.clone();
            dev_entry.device_id = identity.device_id.clone();
            cfg.device_map.insert(uid.to_string(), dev_entry);
            let _ = store.save_config(&cfg);
            let mut file = file.clone();
            for a in file.accounts.iter_mut() {
                if a.app == APP_TRAE && a.user_id == uid {
                    a.jwt = Some(jwt_full.clone());
                    if let Some(ref rt2) = r.refresh_token {
                        a.refresh_token = Some(rt2.clone());
                    }
                    a.refresh_token_fails = 0;
                    a.refresh_token_invalid = false;
                    a.updated_at = Some(tc_core::util::now_iso_local());
                }
            }
            let _ = store.save_accounts(&file);
            // v0.5.28：换到新凭证 → 旧冷却的前提（旧 JWT 被拒）已失效，顺手解除
            let _ = store.clear_cooldowns(Some(uid));
            let _ = store.save_json("trae_identity.json", &identity);
            ok_json(serde_json::json!({ "ok": true, "exp_hours": info.exp_hours }))
        }
        Err(e) => {
            // record failure (server-refused semantics simplified: count only)
            let mut file = file.clone();
            for a in file.accounts.iter_mut() {
                if a.app == APP_TRAE && a.user_id == uid {
                    a.refresh_token_fails += 1;
                }
            }
            let _ = store.save_accounts(&file);
            err_json(e)
        }
    }
}

fn load_identity(store: &Store) -> tc_core::trae_oauth::ModuleIdentity {
    let saved: Option<tc_core::trae_oauth::ModuleIdentity> = store.read_json_opt("trae_identity.json");
    tc_core::trae_oauth::ModuleIdentity::load_or_create(
        saved.as_ref().map(|s| s.private_key_pem.as_str()),
    )
    .unwrap_or_default()
}

/// Load identity AND persist its device_id into config.module_device_id so
/// `device_for` can fall back to the JWT-bound device for accounts without
/// a device_map entry (e.g. logged in before the writeback existed).
fn load_identity_sync_cfg(store: &Store) -> tc_core::trae_oauth::ModuleIdentity {
    let identity = load_identity(store);
    let mut cfg = store.config();
    if cfg.module_device_id != identity.device_id {
        cfg.module_device_id = identity.device_id.clone();
        let _ = store.save_config(&cfg);
    }
    identity
}

// ── WorkBuddy OAuth (state → browser → poll) ────────────────────────────────

const WB_OAUTH_BASE: &str = "https://copilot.tencent.com";
const WB_OAUTH_ORIGIN: &str = "https://www.codebuddy.cn";
const WB_OAUTH_UA: &str = "CLI/2.63.2 CodeBuddy/2.63.2";

fn wb_headers() -> Vec<(String, String)> {
    vec![
        ("User-Agent".to_string(), WB_OAUTH_UA.to_string()),
        ("Accept".to_string(), "application/json, text/plain, */*".to_string()),
        ("X-Requested-With".to_string(), "XMLHttpRequest".to_string()),
        ("Origin".to_string(), WB_OAUTH_ORIGIN.to_string()),
        ("Referer".to_string(), format!("{WB_OAUTH_ORIGIN}/")),
        ("Content-Type".to_string(), "application/json".to_string()),
    ]
}

fn cmd_wb_start(store: &Store) -> i32 {
    let agent = tc_core::http::agent(15);
    let (status, body, raw) = tc_core::http::post_json(
        &agent,
        &format!("{WB_OAUTH_BASE}/v2/plugin/auth/state?platform=CLI"),
        &wb_headers(),
        &serde_json::json!({}),
    );
    if status != 200 {
        return err_json(format!("auth/state 失败（HTTP {status}）: {}", trunc(&raw, 120)));
    }
    let b = body.ok_or(()).unwrap_or(serde_json::Value::Null);
    let Some(state_id) = tc_core::envelope::dig(&b, &["state", "authState", "auth_state"])
        .and_then(|v| v.as_str())
        .map(String::from)
    else {
        return err_json("auth/state 响应中未找到 state".into());
    };
    // authUrl from server only when it already carries the state param
    let auth_url = tc_core::envelope::dig(
        &b,
        &["auth_url", "authUrl", "login_url", "loginUrl", "redirect_url", "url"],
    )
    .and_then(|v| v.as_str())
    .filter(|u| u.starts_with("https://") && u.contains("state="))
    .map(String::from)
    .unwrap_or_else(|| format!("{WB_OAUTH_BASE}/login?platform=CLI&state={state_id}"));
    let pending = serde_json::json!({ "state": state_id, "started_at": tc_core::util::now_iso_local() });
    if let Err(e) = store.save_json("wb_pending_login.json", &pending) {
        return err_json(e);
    }
    ok_json(serde_json::json!({ "ok": true, "state": state_id, "auth_url": auth_url }))
}

fn cmd_wb_poll(store: &Store, state_id: Option<&str>) -> i32 {
    let Some(state_id) = state_id else { return err_json("缺少 state 参数".into()) };
    let agent = tc_core::http::agent(15);
    let (status, body, _raw) = tc_core::http::get_json(
        &agent,
        &format!("{WB_OAUTH_BASE}/v2/plugin/auth/token?state={state_id}"),
        &wb_headers(),
    );
    if status != 200 {
        return ok_json(serde_json::json!({ "ok": true, "pending": true, "http": status }));
    }
    let b = body.unwrap_or(serde_json::Value::Null);
    let token = tc_core::envelope::dig(&b, &["accessToken"])
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    if token.is_empty() {
        return ok_json(serde_json::json!({ "ok": true, "pending": true }));
    }
    let refresh = tc_core::envelope::dig(&b, &["refreshToken"])
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let expires_in = tc_core::envelope::dig(&b, &["expiresIn"]).and_then(|v| v.as_i64());
    // ④ account profile
    let auth_h = {
        let mut h = wb_headers();
        h.push(("Authorization".to_string(), format!("Bearer {token}")));
        h
    };
    let (_s2, acct_body, _r) = tc_core::http::get_json(
        &agent,
        &format!("{WB_OAUTH_BASE}/v2/plugin/login/account?state={state_id}"),
        &auth_h,
    );
    let acct = acct_body.unwrap_or(serde_json::Value::Null);
    let mut uid = tc_core::envelope::dig(&acct, &["uid", "userId", "user_id"])
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let nickname = tc_core::envelope::dig(&acct, &["nickname", "nickName", "name"])
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    if uid.is_empty() {
        uid = tc_core::jwt::claims(&token)
            .and_then(|c| c.get("sub").and_then(|v| v.as_str()).map(String::from))
            .unwrap_or_default();
    }
    if uid.is_empty() {
        uid = format!("wb-{}", tc_core::util::sha256_hex(&token)[..12].to_string());
    }
    let exp_s = expires_in
        .map(|s| chrono::Utc::now().timestamp() + s)
        .or_else(|| tc_core::jwt::claims(&token).and_then(|c| c.get("exp").and_then(|v| v.as_i64())));
    // upsert account
    let mut file = store.accounts();
    let now = tc_core::util::now_iso_local();
    if let Some(existing) = file
        .accounts
        .iter_mut()
        .find(|a| a.app == APP_WB && (a.user_id == uid || a.user_id.is_empty()))
    {
        existing.user_id = uid.clone();
        if !nickname.is_empty() {
            existing.name = nickname.clone();
        }
        existing.access_token = Some(token);
        existing.refresh_token = Some(refresh);
        existing.access_token_expires_at = exp_s;
        existing.needs_relogin = false;
        existing.relogin_reason.clear();
        existing.last_401_at = None;
        existing.updated_at = Some(now);
    } else {
        file.accounts.push(Account {
            app: APP_WB.into(),
            user_id: uid.clone(),
            name: if nickname.is_empty() { uid.clone() } else { nickname.clone() },
            enabled: true,
            access_token: Some(token),
            refresh_token: Some(refresh),
            access_token_expires_at: exp_s,
            created_at: Some(now),
            ..Default::default()
        });
    }
    if let Err(e) = store.save_accounts(&file) {
        return err_json(e);
    }
    ok_json(serde_json::json!({ "ok": true, "pending": false, "user_id": uid, "name": nickname }))
}

fn store_at_data_dir() -> Store {
    Store::new(&data_dir())
}

// ── Trae loopback callback receiver (the missing piece for mobile login) ─────

/// Listen on 127.0.0.1:17388 for the OAuth redirect, print a one-line status,
/// then finish the login exactly like `trae-callback <url>`.
/// The browser lands on `http://127.0.0.1:17388/authorize?refreshToken=…`;
/// we answer 302 to a local success page and complete the flow.
fn cmd_trae_wait(timeout: Option<&str>) -> i32 {
    use std::net::TcpListener;
    let timeout_s: u64 = timeout.and_then(|s| s.parse().ok()).unwrap_or(300);
    let listener = match TcpListener::bind(("127.0.0.1", tc_core::trae_oauth::LOOPBACK_PORT)) {
        Ok(l) => l,
        Err(e) => return err_json(format!("监听 127.0.0.1:{} 失败（端口被占用?）: {e}", tc_core::trae_oauth::LOOPBACK_PORT)),
    };
    println!(
        "{}",
        serde_json::json!({ "ok": true, "stage": "listening", "port": tc_core::trae_oauth::LOOPBACK_PORT })
    );
    let _ = std::io::stdout().flush();
    listener.set_nonblocking(true).ok();
    let deadline = std::time::Instant::now() + std::time::Duration::from_secs(timeout_s);
    loop {
        if std::time::Instant::now() > deadline {
            return err_json("等待回调超时：请确认在浏览器完成了登录并允许跳转 127.0.0.1".into());
        }
        match listener.accept() {
            Ok((mut stream, _)) => {
                // read until end of headers (the request line carries the callback)
                let mut buf = [0u8; 8192];
                let mut req = Vec::new();
                stream.set_read_timeout(Some(std::time::Duration::from_secs(5))).ok();
                loop {
                    match std::io::Read::read(&mut stream, &mut buf) {
                        Ok(0) | Err(_) => break,
                        Ok(n) => {
                            req.extend_from_slice(&buf[..n]);
                            if req.windows(4).any(|w| w == b"\r\n\r\n") || req.len() > 16384 {
                                break;
                            }
                        }
                    }
                }
                let req_text = String::from_utf8_lossy(&req);
                // request line: GET /authorize?refreshToken=... HTTP/1.1
                let target = req_text
                    .split_whitespace()
                    .nth(1)
                    .unwrap_or("")
                    .to_string();
                let full_url = format!("http://127.0.0.1:{}{target}", tc_core::trae_oauth::LOOPBACK_PORT);
                // friendly browser page
                let body = "<html><body style='font-family:sans-serif;text-align:center;padding-top:80px'><h2>✅ 登录信息已接收</h2><p>可以关闭此页面，回到 TraeClock 查看结果。</p></body></html>";
                let resp = format!(
                    "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                    body.len(),
                    body
                );
                let _ = stream.write_all(resp.as_bytes());
                drop(stream);
                // accept any callback carrying login payload (main path is
                // authCodeInfo=…, compat paths refreshToken=/code=)
                let has_params = full_url.contains("authCodeInfo=")
                    || full_url.contains("refreshToken=")
                    || full_url.contains("code=");
                if !has_params {
                    continue; // favicon or stray request; keep listening
                }
                let store = store_at_data_dir();
                return finish_trae_login(&store, &full_url);
            }
            Err(ref e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                std::thread::sleep(std::time::Duration::from_millis(200));
            }
            Err(e) => return err_json(format!("accept 失败: {e}")),
        }
    }
}

/// Shared finish path for trae-callback and trae-wait.
/// Main path (抓包固化): native_ide callback carries authCodeInfo →
/// ExchangeToken with PKCE verifier; compat: refreshToken / code / accessToken.
fn finish_trae_login(store: &Store, callback_url: &str) -> i32 {
    let cb = match tc_core::trae_oauth::parse_callback(callback_url) {
        Ok(c) => c,
        Err(e) => return err_json(e),
    };
    let pending: Option<tc_core::trae_oauth::PendingLogin> =
        store.read_json_opt("trae_pending_login.json");
    // CSRF（桌面 oauth.rs:622 语义）：回调带 loginTraceID 且有在途会话时必须一致；
    // authCode 回调缺 loginTraceID 且本机有在途会话 → 拒绝
    if let Some(p) = &pending {
        match &cb.login_trace_id {
            Some(tid) if *tid != p.state => {
                return err_json("loginTraceID 与会话 state 不匹配（CSRF 防护），已拒绝".into())
            }
            None if cb.auth_code.is_some() => {
                return err_json("OAuth 回调缺少 loginTraceID，无法确认与本机登录请求的对应关系，已拒绝".into())
            }
            _ => {}
        }
    }
    let identity = load_identity_sync_cfg(store);
    let agent = tc_core::http::agent(30);
    let exchange = if let Some(code) = cb.auth_code.clone().or_else(|| {
        // 标准 code 参数也走 AuthCode 交换
        if cb.refresh_token.is_empty() && callback_url.contains("code=") {
            callback_url
                .split("code=")
                .nth(1)
                .map(|s| s.split('&').next().unwrap_or("").to_string())
        } else {
            None
        }
    }) {
        // 主路径：AuthCode + PKCE verifier（桌面 exchange_code 同款）
        let verifier = pending.map(|p| p.pkce_verifier).unwrap_or_default();
        tc_core::trae_oauth::exchange_token_auth_code(&agent, &identity, &code, &verifier, cb.host.as_deref())
    } else if !cb.refresh_token.is_empty() {
        tc_core::trae_oauth::exchange_token_refresh(&agent, &identity, &cb.refresh_token)
    } else {
        Err("回调缺少 authCodeInfo/refreshToken".into())
    };
    let result = match exchange {
        Ok(r) => r,
        Err(e) => return err_json(e),
    };
    let jwt_full = if result.access_token.starts_with("Cloud-IDE-JWT ") {
        result.access_token.clone()
    } else {
        format!("Cloud-IDE-JWT {}", result.access_token)
    };
    let info = tc_core::jwt::parse(&jwt_full);
    let uid = info
        .user_id
        .clone()
        .or_else(|| cb.user_id.clone())
        .unwrap_or_default();
    if uid.is_empty() {
        return err_json("无法从回调或 JWT 中获取 user_id".into());
    }
    // 换发 token 归属校验（refresh 交换场景）
    if let Some(cb_uid) = &cb.user_id {
        if !cb_uid.is_empty() && info.user_id.is_some() && &info.user_id.unwrap() != cb_uid {
            return err_json(format!("换发 token 归属不匹配: 期望={cb_uid}"));
        }
    }
    let _ = store.save_json("trae_identity.json", &identity);
    // issue #76 次因修复：新 JWT 绑定本次登录设备 → device_map 回写，
    // 签到/积分查询的 x-device-id 必须与 JWT 同源，否则严格指纹校验 401
    let mut cfg = store.config();
    let dev_entry = cfg
        .device_map
        .entry(uid.clone())
        .or_insert_with(|| tc_core::fingerprint::derive_device(&uid));
    let mut dev_entry = dev_entry.clone();
    dev_entry.device_id = identity.device_id.clone();
    cfg.device_map.insert(uid.clone(), dev_entry);
    if let Err(e) = store.save_config(&cfg) {
        eprintln!("device_map 回写失败（不阻断登录）: {e}");
    }
    // 昵称兜底：GetUserInfo（桌面 oauth.rs get_user_info 同款端点）
    let name = cb.user_name.clone().unwrap_or_else(|| {
        get_user_info(&agent, &jwt_full)
            .map(|(_, n)| if n.is_empty() { uid.clone() } else { n })
            .unwrap_or_else(|| {
                let head: String = uid.chars().take(8).collect();
                format!("账号_{head}")
            })
    });
    let mut file = store.accounts();
    let now = tc_core::util::now_iso_local();
    let merged = if let Some(existing) = file
        .accounts
        .iter_mut()
        .find(|a| a.app == APP_TRAE && a.user_id == uid)
    {
        existing.jwt = Some(jwt_full.clone());
        existing.refresh_token = result.refresh_token.clone().or(existing.refresh_token.clone());
        existing.updated_at = Some(now);
        true
    } else {
        file.accounts.push(Account {
            app: APP_TRAE.into(),
            user_id: uid.clone(),
            name: name.clone(),
            enabled: true,
            jwt: Some(jwt_full),
            refresh_token: result.refresh_token.clone(),
            created_at: Some(now),
            ..Default::default()
        });
        false
    };
    if let Err(e) = store.save_accounts(&file) {
        return err_json(e);
    }
    // v0.5.28：重新登录成功即解除该账号的旧冷却——永久冷却（AuthRejected/
    // SessionDead/NoJwt/BadJwt）此前无解除入口，重登换新 JWT 也会被永久跳过。
    let cleared = store.clear_cooldowns(Some(&uid)).unwrap_or(0);
    ok_json(serde_json::json!({
        "ok": true, "user_id": uid,
        "name": name, "merged": merged,
        "exp_hours": info.exp_hours,
        "cooldown_cleared": cleared,
    }))
}

/// GetUserInfo（桌面 oauth.rs:1313 同款端点与解析）
fn get_user_info(agent: &ureq::Agent, jwt_full: &str) -> Option<(String, String)> {
    let auth = if jwt_full.starts_with("Cloud-IDE-JWT ") {
        jwt_full.to_string()
    } else {
        format!("Cloud-IDE-JWT {}", jwt_full.trim())
    };
    let headers = vec![
        ("authorization".to_string(), auth),
        ("content-type".to_string(), "application/json".to_string()),
        ("accept".to_string(), "*/*".to_string()),
    ];
    let (status, body, _) = tc_core::http::post_json(
        agent,
        "https://api.trae.com.cn/cloudide/api/v3/trae/GetUserInfo",
        &headers,
        &serde_json::json!({}),
    );
    if status != 200 {
        return None;
    }
    let b = body?;
    let data = b.get("data").or_else(|| b.get("result"))?;
    let user_id = tc_core::envelope::dig(data, &["user_id", "UserID", "userId"])
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let user_name = tc_core::envelope::dig(data, &["name", "user_name", "userName", "nickname"])
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    Some((user_id, user_name))
}

fn cmd_daemon_pid(store: &Store) -> i32 {
    let pid = std::fs::read_to_string(store.data_dir.join("daemon.pid"))
        .ok()
        .and_then(|s| s.trim().parse::<u32>().ok());
    ok_json(serde_json::json!({ "ok": true, "pid": pid }))
}

/// v0.5.28：清除账号冷却（不给 uid = 清全部）。
/// 永久冷却（AuthRejected / SessionDead / NoJwt / BadJwt）此前无任何解除入口，
/// 账号一旦被判死就永远静默跳过——这里是管理器「解除冷却」按钮的落地命令。
fn cmd_clear_cooldown(store: &Store, uid: Option<&str>) -> i32 {
    let uid = uid.map(str::trim).filter(|s| !s.is_empty());
    let uid = match uid {
        Some(u) if u != "all" => Some(u),
        _ => None,
    };
    match store.clear_cooldowns(uid) {
        Ok(n) => {
            // v0.5.49：WB 判死走 needs_relogin（非 cooldowns.json）——同一入口一并解除，
            // 解除后由下一轮签到/手动 wb-refresh 重新探测凭证。按 user_id 跨池同 uid 清理无副作用
            // （clear_wb_relogin_marks 只匹配 app == wb）。
            let wb_cleared = store.clear_wb_relogin_marks(uid).unwrap_or(0);
            ok_json(serde_json::json!({
                "ok": true,
                "cleared": n + wb_cleared,
                "cleared_cooldowns": n,
                "cleared_relogin": wb_cleared,
                "scope": uid.unwrap_or("all"),
            }))
        }
        Err(e) => err_json(e),
    }
}

/// 手动刷新一个 WorkBuddy 账号凭证（对应 Trae 的 trae-refresh）：
/// 成功落新 AT/RT 并清 needs_relogin 与近期 401 标记；Auth 拒绝置位 needs_relogin
/// （reason 主干去重）；429/408/网络瞬态失败不标死，返回干净重试文案。
fn cmd_wb_refresh(store: &Store, uid: Option<&str>) -> i32 {
    let Some(uid) = uid.map(str::trim).filter(|s| !s.is_empty()) else {
        return err_json("缺少 user_id 参数".into());
    };
    let file = store.accounts();
    let Some(acc) = file.accounts.iter().find(|a| a.app == APP_WB && a.user_id == uid) else {
        return err_json("WorkBuddy 账号不存在".into());
    };
    let creds = tc_core::workbuddy::Creds::from_account(acc);
    if creds.refresh_token.is_empty() {
        return err_json("该账号无 refresh_token，请重新登录".into());
    }
    let agent = tc_core::http::agent(30);
    let (new_opt, fail, detail) =
        tc_core::workbuddy::refresh_token_once_ex(&agent, &creds, Some(store));
    let mut cur = store.accounts();
    match new_opt {
        Some(new) => {
            let exp_s = new.expires_at_ms.map(|ms| ms / 1000);
            tc_core::workbuddy::persist_creds(store, &mut cur, uid, &new);
            ok_json(serde_json::json!({
                "ok": true,
                "access_token_expires_at": exp_s,
                "needs_relogin": false
            }))
        }
        None => {
            let msg = if fail == tc_core::workbuddy::RefreshFail::Auth {
                tc_core::workbuddy::mark_needs_relogin(
                    store,
                    &mut cur,
                    uid,
                    &match detail.as_deref() {
                        Some(d) => format!("手动刷新凭证被上游拒绝，需重新登录；上游: {d}"),
                        None => "手动刷新凭证被上游拒绝，需重新登录".to_string(),
                    },
                );
                match detail.as_deref() {
                    Some(d) => format!(
                        "凭证被上游拒绝，需重新登录；上游: {d}（{}）",
                        tc_core::workbuddy::refresh_fail_hint(d)
                    ),
                    None => "凭证被上游拒绝，需重新登录".into(),
                }
            } else {
                "刷新暂时失败（网络异常 / 上游限流或响应异常），请稍后重试，未标记重登录".into()
            };
            err_json(msg)
        }
    }
}

// ── helpers ──────────────────────────────────────────────────────────────────

fn data_dir() -> PathBuf {
    PathBuf::from(std::env::var(DATA_DIR_ENV).unwrap_or_else(|_| DEFAULT_DATA_DIR.to_string()))
}

fn trunc(s: &str, n: usize) -> String {
    s.chars().take(n).collect()
}
