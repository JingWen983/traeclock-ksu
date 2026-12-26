//! traeclockd — the KernelSU module daemon.
//!
//! Low-power design: single-threaded, no wake locks, no timers beyond a
//! nanosleep main loop. Per app, the next check-in instant is derived from the
//! config window (with per-day jitter); deep sleep defers the timer and the
//! round simply runs at wake. RSS target < 5 MB, CPU ≈ 0 between rounds.
//!
//! Scheduling guarantee (missed-round recovery): each wake, EVERY enabled app
//! whose daily pick has passed and that has not run today runs IMMEDIATELY —
//! deep sleep pushing us past the window never silently skips a day.

use std::io::Write;
use std::path::PathBuf;

use chrono::{DateTime, Local, Timelike};
use tc_core::config::AppConfig;
use tc_core::events::{Event, Sink};
use tc_core::schedule;
use tc_core::store::{Store, APP_TRAE, APP_WB};

const DATA_DIR_ENV: &str = "TRAECLOCK_DATA_DIR";
const DEFAULT_DATA_DIR: &str = "/data/adb/traeclock";
/// Max no-network backoff attempts per round trigger.
const NET_RETRY_MAX: u32 = 3;
// MAX_DAILY_ATTEMPTS now lives in tc_core::schedule (shared with ctl status).
const PID_FILE: &str = "daemon.pid";

/// INFO logger: every line carries a local timestamp, e.g.
/// `[2026-10-11 16:03:29] [INFO] traeclockd: sleeping 600s`.
struct Log {
    store: Store,
}

impl Log {
    fn info(&self, msg: &str) {
        let line = format!("[{}] [INFO] {}", Local::now().format("%Y-%m-%d %H:%M:%S"), msg);
        eprintln!("{line}");
        self.store.append_checkin_log(&line);
    }
}

struct FileSink {
    store: Store,
}

impl Sink for FileSink {
    fn emit(&mut self, ev: &Event) {
        self.store.append_event(&ev.to_line());
    }
}

fn main() {
    let data_dir = PathBuf::from(
        std::env::var(DATA_DIR_ENV).unwrap_or_else(|_| DEFAULT_DATA_DIR.to_string()),
    );
    let store = Store::new(&data_dir);
    if let Err(e) = store.ensure_dirs() {
        eprintln!("traeclockd: cannot create data dir {data_dir:?}: {e}");
        std::process::exit(1);
    }
    let log = Log { store: store.clone() };

    // single-instance guard: refuse to start if a live daemon PID exists
    write_pid(&store);
    if let Some(pid) = read_pid(&store) {
        if pid != std::process::id() && process_alive(pid) {
            log.info(&format!("another daemon is running (pid {pid}), exiting"));
            std::process::exit(0);
        }
    }

    log.info(&format!(
        "traeclockd started, data dir {}, local TZ {} (offset {}), pid {}",
        data_dir.display(),
        iana_tz_name(),
        Local::now().format("%z"),
        std::process::id()
    ));
    let cfg0 = store.config();
    log.info(&format!(
        "window {:02}:{:02}-{:02}:{:02} jitter={} gap={}s apps(t/w)={}/{}",
        cfg0.window_start_min / 60,
        cfg0.window_start_min % 60,
        cfg0.window_end_min / 60,
        cfg0.window_end_min % 60,
        cfg0.jitter,
        cfg0.account_gap_secs,
        cfg0.enable_trae,
        cfg0.enable_wb,
    ));

    let mut last_logged: i64 = -1;
    loop {
        let cfg = store.config();
        // cap the sleep to 10-minute chunks so config changes take effect promptly
        let wake = next_wake_secs(&store, &cfg).clamp(60, 600);
        // v0.5.45: only log when the wake bucket moves by >= 1 min (the old code
        // wrote one line every loop even while idling through the same chunk)
        if last_logged < 0 || (wake - last_logged).abs() >= 60 {
            log.info(&format!("sleeping {wake}s until next scheduled check"));
            last_logged = wake;
        }
        std::thread::sleep(std::time::Duration::from_secs(wake as u64));

        let cfg = store.config();
        run_due_apps(&store, &cfg, &log);
    }
}

/// Run every enabled app whose next_due says RunNow. next_due is shared with
/// `traeclockctl status`, so the countdown shown in the app and what the daemon
/// does can never drift apart again.
fn run_due_apps(store: &Store, cfg: &AppConfig, log: &Log) {
    let now = Local::now();
    for app in [APP_TRAE, APP_WB] {
        let facts = sched_facts(store, app, now.timestamp());
        if schedule::next_due(cfg, app, &facts, now) != schedule::NextDue::RunNow {
            continue;
        }
        let pick_min = schedule::pick_min_for_day(cfg, &now.format("%Y-%m-%d").to_string(), app);
        log.info(&format!(
            "round due: {app} (pick {:02}:{:02}, now {:02}:{:02})",
            pick_min / 60,
            pick_min % 60,
            now.hour(),
            now.minute(),
        ));
        run_with_net_backoff(store, cfg, app, log);
    }
}

/// Snapshot the facts next_due needs for one app.
fn sched_facts(store: &Store, app: &str, now_ts: i64) -> schedule::SchedFacts {
    let acc = store.accounts();
    let enabled: Vec<_> = acc.accounts.iter().filter(|a| a.app == app && a.enabled).collect();
    let cds = store.cooldowns();
    let earliest = enabled
        .iter()
        .filter_map(|a| cds.cooldowns.get(&a.user_id))
        .map(|e| e.until)
        .filter(|u| *u > now_ts && *u < 9_999_999_999)
        .min();
    schedule::SchedFacts {
        enabled_accounts: enabled.len(),
        last_round: store.state().last_rounds.get(app).cloned(),
        earliest_cooldown_until: earliest,
    }
}

fn run_with_net_backoff(store: &Store, cfg: &AppConfig, app: &str, log: &Log) {
    let mut sink = FileSink { store: store.clone() };
    for attempt in 0..NET_RETRY_MAX {
        let net_ok = net_probe();
        if !net_ok {
            log.info(&format!(
                "network unreachable before {app} round (attempt {}/{})",
                attempt + 1,
                NET_RETRY_MAX
            ));
        }
        let result = tc_core::runner::run_one(store, cfg, app, &mut sink);
        let Some(v) = result else { return };
        let ok = v.get("ok").and_then(|x| x.as_i64()).unwrap_or(0);
        let already = v.get("already").and_then(|x| x.as_i64()).unwrap_or(0);
        let failed = v.get("failed").and_then(|x| x.as_i64()).unwrap_or(0);
        let skipped = v.get("skipped").and_then(|x| x.as_i64()).unwrap_or(0);
        let permanent_failed = v.get("permanent_failed").and_then(|x| x.as_i64()).unwrap_or(0);
        log.info(&format!("{app} round done: ok={ok} already={already} failed={failed} (permanent={permanent_failed}) skipped={skipped}"));
        // retry only when the whole round failed AND the network is actually down;
        // 纯永久失败（需重新登录）轮即使断网也不空耗轮内退避重试。
        let retryable = (failed - permanent_failed.min(failed)).max(0);
        if retryable == 0 || ok > 0 || already > 0 || net_ok {
            return;
        }
        if attempt + 1 < NET_RETRY_MAX {
            log.info(&format!("retrying {app} in {}s (all failed + no network)", cfg.backoff_secs));
            std::thread::sleep(std::time::Duration::from_secs(cfg.backoff_secs));
        }
    }
}

/// Seconds until the nearest next_due action across enabled apps (0 = due now).
/// main() clamps to [60, 600] so config changes take effect promptly.
fn next_wake_secs(store: &Store, cfg: &AppConfig) -> i64 {
    let now: DateTime<Local> = Local::now();
    let now_ts = now.timestamp();
    let mut best: Option<i64> = None;
    for app in [APP_TRAE, APP_WB] {
        let facts = sched_facts(store, app, now_ts);
        let secs = match schedule::next_due(cfg, app, &facts, now) {
            schedule::NextDue::RunNow => 0,
            schedule::NextDue::At(t) => (t - now_ts).max(0),
            schedule::NextDue::DoneForToday => continue,
        };
        best = Some(best.map_or(secs, |b: i64| b.min(secs)));
    }
    best.unwrap_or(86_400)
}
/// Cheap connectivity probe.
fn net_probe() -> bool {
    let agent = tc_core::http::agent(5);
    let (status, _, _) = tc_core::http::get_json(&agent, "https://www.trae.cn/favicon.ico", &[]);
    status != 0
}

fn write_pid(store: &Store) {
    let path = store.data_dir.join(PID_FILE);
    if let Ok(mut f) = std::fs::File::create(&path) {
        let _ = writeln!(f, "{}", std::process::id());
    }
}

fn read_pid(store: &Store) -> Option<u32> {
    std::fs::read_to_string(store.data_dir.join(PID_FILE))
        .ok()
        .and_then(|s| s.trim().parse::<u32>().ok())
}

fn process_alive(pid: u32) -> bool {
    std::path::Path::new(&format!("/proc/{pid}")).exists()
}

/// Best-effort timezone name for the startup log (Android: TZ env or
/// persist.sys.timezone property file; fall back to the UTC offset).
fn iana_tz_name() -> String {
    if let Ok(tz) = std::env::var("TZ") {
        if !tz.is_empty() {
            return tz;
        }
    }
    if let Ok(out) = std::process::Command::new("getprop").arg("persist.sys.timezone").output() {
        let s = String::from_utf8_lossy(&out.stdout).trim().to_string();
        if !s.is_empty() {
            return s;
        }
    }
    format!("unknown({})", Local::now().format("%z"))
}
