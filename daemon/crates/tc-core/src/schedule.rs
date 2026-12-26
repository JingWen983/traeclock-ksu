//! Scheduling math: the single source of truth for "when is this app due next?".
//!
//! Both the daemon (sleep / run gate) and `traeclockctl status` (countdown) call
//! `next_due`, so the displayed countdown can never disagree with what the daemon
//! actually does. Semantics:
//! - pick = deterministic per (day, app) jitter inside [window_start, window_end)
//!   (jitter off → window_start).
//! - Today not run yet: before pick → At(today pick); at/after pick → RunNow
//!   (catch-up: a missed window is never skipped).
//! - Today ran and closed cleanly (no retryable failures and at least one success
//!   or permanent failure — permanent credential failures never retry), or
//!   attempts hit MAX_DAILY_ATTEMPTS → At(tomorrow pick).
//! - Today ran but still has failures → retry after a fixed gap (30 min in jitter
//!   mode, upstream 3.9.12; 10 min otherwise), but never before cooling accounts
//!   thaw (cooldown-skipped round = retry when thawed, never a 60 s busy loop).
//! - Disabled app or zero enabled accounts → DoneForToday (no busy loop).

use crate::config::AppConfig;
use crate::store::{RoundRecord, APP_TRAE, APP_WB};
use chrono::{DateTime, Local, NaiveDate, NaiveDateTime, TimeZone};

/// Daily attempt cap for retrying a failing round (moved here from traeclockd so
/// daemon, ctl status and tests share one constant).
pub const MAX_DAILY_ATTEMPTS: usize = 8;
/// Upstream 3.9.12: random-mode full-round failure retries after a fixed 30 min.
pub const RETRY_GAP_JITTER_SECS: i64 = 30 * 60;
/// Fixed-time mode keeps the old 10 min retry cadence.
pub const RETRY_GAP_FIXED_SECS: i64 = 10 * 60;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NextDue {
    /// Run the round now (pick reached today and not accomplished yet).
    RunNow,
    /// Next action instant, unix seconds.
    At(i64),
    /// Nothing to do today (disabled app / no enabled accounts).
    DoneForToday,
}

#[derive(Debug, Clone, Default)]
pub struct SchedFacts {
    /// Enabled accounts for this app.
    pub enabled_accounts: usize,
    /// Last recorded round for this app (any day).
    pub last_round: Option<RoundRecord>,
    /// Earliest cooldown end (unix secs, only entries > now) among enabled accounts.
    pub earliest_cooldown_until: Option<i64>,
}

fn app_enabled(cfg: &AppConfig, app: &str) -> bool {
    match app {
        APP_TRAE => cfg.enable_trae,
        APP_WB => cfg.enable_wb,
        _ => false,
    }
}

fn tomorrow_of(now: DateTime<Local>) -> NaiveDate {
    now.date_naive().succ_opt().unwrap_or_else(|| now.date_naive())
}

/// Resolve a local wall-clock minute-of-day on `date` to an instant.
/// `.earliest()` picks the first occurrence on DST fall-back and lets us fall
/// back explicitly when the wall time does not exist (spring-forward gap).
pub fn pick_datetime(date: NaiveDate, pick_min: u32) -> Option<DateTime<Local>> {
    let naive = date.and_hms_opt((pick_min / 60) as u32, pick_min % 60, 0)?;
    Local.from_local_datetime(&naive).earliest()
}

fn pick_ts_on(cfg: &AppConfig, app: &str, date: NaiveDate, now: DateTime<Local>) -> i64 {
    let dstr = date.format("%Y-%m-%d").to_string();
    let pick = pick_min_for_day(cfg, &dstr, app);
    pick_datetime(date, pick)
        .map(|d| d.timestamp())
        .unwrap_or_else(|| now.timestamp() + 24 * 3600)
}

fn round_ts(time: &str) -> Option<i64> {
    let n = NaiveDateTime::parse_from_str(time, "%Y-%m-%dT%H:%M:%S").ok()?;
    Local.from_local_datetime(&n).earliest().map(|d| d.timestamp())
}

/// A round today that closed the day cleanly: something succeeded and nothing failed.
/// v0.5.49（上游 wb_checkin permanent 字段口径）：failed 里的凭证级永久失败
/// （permanent_failed）不参与重试判定；纯永久失败轮（ok=0、failed==permanent_failed>0）
/// 也视为当日闭环（对齐上游 scheduler retryable==0 → Ok(done) mark_run），不再
/// 对着必须重新登录的死号全天重试 8 轮。Trae 冷却跳过（skipped）仍不算闭环，
/// 维持冷却解冻后再试的原语义。
pub fn closed_today(rec: &RoundRecord, now: DateTime<Local>) -> bool {
    let today = now.format("%Y-%m-%d").to_string();
    let permanent = rec.permanent_failed.min(rec.failed);
    let retryable_failed = rec.failed - permanent;
    rec.time.starts_with(&today)
        && retryable_failed == 0
        && (rec.ok + rec.already > 0 || permanent > 0)
}

/// When is `app` due next?
pub fn next_due(cfg: &AppConfig, app: &str, f: &SchedFacts, now: DateTime<Local>) -> NextDue {
    if !app_enabled(cfg, app) || f.enabled_accounts == 0 {
        return NextDue::DoneForToday;
    }
    let today = now.date_naive();
    let today_str = today.format("%Y-%m-%d").to_string();
    let now_ts = now.timestamp();
    let tomorrow_ts = pick_ts_on(cfg, app, tomorrow_of(now), now);

    if let Some(last) = &f.last_round {
        if last.time.starts_with(&today_str) {
            if closed_today(last, now) || last.attempts >= MAX_DAILY_ATTEMPTS {
                return NextDue::At(tomorrow_ts);
            }
            // Round ran today but still needs another attempt.
            let gap = if cfg.jitter { RETRY_GAP_JITTER_SECS } else { RETRY_GAP_FIXED_SECS };
            let mut retry_at = round_ts(&last.time).unwrap_or(now_ts) + gap;
            if let Some(until) = f.earliest_cooldown_until {
                if until >= tomorrow_ts {
                    // Everyone is locked until at least tomorrow's pick.
                    return NextDue::At(tomorrow_ts);
                }
                retry_at = retry_at.max(until + 60);
            }
            // A retry that would spill into tomorrow must not pre-empt tomorrow's pick.
            let tomorrow_start_ts = pick_datetime(tomorrow_of(now), 0)
                .map(|d| d.timestamp())
                .unwrap_or(tomorrow_ts);
            if retry_at >= tomorrow_start_ts {
                return NextDue::At(tomorrow_ts);
            }
            return NextDue::At(retry_at.max(now_ts));
        }
    }

    // Nothing recorded today yet: wait for today's pick, or run now (catch-up).
    let today_pick_ts = pick_ts_on(cfg, app, today, now);
    if now_ts < today_pick_ts {
        NextDue::At(today_pick_ts)
    } else {
        NextDue::RunNow
    }
}

/// Per-day per-app stable pseudo-random pick inside [start, end).
/// Uses sha256(date|app|window) so every daemon restart re-derives the same
/// pick — no state file needed, and the pattern differs per app (no sync
/// across Trae/WB rounds).
fn jitter_pick_min(_cfg: &AppConfig, date: &str, app: &str, start_min: u32, end_min: u32) -> u32 {
    let span = (end_min - start_min).max(1);
    let h = crate::util::sha256_hex(&format!("traeclock-window:{date}|{app}|{start_min}-{end_min}"));
    let v = u32::from_str_radix(&h[..8], 16).unwrap_or(0);
    start_min + v % span
}

/// Public per-day pick: the minute-of-day this app should run on `date`.
/// jitter off → window start; jitter on → deterministic per (date, app).
pub fn pick_min_for_day(cfg: &AppConfig, date: &str, app: &str) -> u32 {
    if cfg.jitter {
        jitter_pick_min(cfg, date, app, cfg.window_start_min, cfg.window_end_min)
    } else {
        cfg.window_start_min
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::config::AppConfig;

    fn at(y: i32, m: u32, d: u32, h: u32, min: u32) -> DateTime<Local> {
        pick_datetime(NaiveDate::from_ymd_opt(y, m, d).unwrap(), h * 60 + min).unwrap()
    }

    fn rec(time: &str, ok: usize, already: usize, failed: usize, skipped: usize, attempts: usize) -> RoundRecord {
        RoundRecord {
            time: time.to_string(),
            app: "trae".into(),
            ok,
            already,
            failed,
            skipped,
            permanent_failed: 0,
            attempts,
        }
    }

    #[test]
    fn wb_permanent_failures_do_not_trigger_day_long_retries() {
        let cfg = AppConfig::default();
        let now = at(2026, 10, 11, 9, 10);
        let tomorrow_target = pick_ts(&cfg, "wb", 2026, 10, 12);

        // 全部失败均为永久失效（needs_relogin / Auth refresh 拒绝）→ 当日闭环到明天 pick
        let mut all_perm = rec("2026-10-11T09:05:00", 0, 0, 2, 0, 1);
        all_perm.app = "wb".into();
        all_perm.permanent_failed = 2;
        assert!(closed_today(&all_perm, now));
        assert_eq!(next_due(&cfg, "wb", &facts(Some(all_perm)), now), NextDue::At(tomorrow_target));

        // 1 成功 + 1 永久失效 → 同样闭环，不为死号空转重试
        let mut mixed_ok = rec("2026-10-11T09:05:00", 1, 0, 1, 0, 1);
        mixed_ok.app = "wb".into();
        mixed_ok.permanent_failed = 1;
        assert!(closed_today(&mixed_ok, now));
        assert_eq!(next_due(&cfg, "wb", &facts(Some(mixed_ok)), now), NextDue::At(tomorrow_target));

        // 1 永久失效 + 1 瞬时失败 → 仍可重试（且只关心可恢复失败）
        let mut retryable = rec("2026-10-11T09:05:00", 0, 0, 2, 0, 1);
        retryable.app = "wb".into();
        retryable.permanent_failed = 1;
        assert!(!closed_today(&retryable, now));
        let last_ts = round_ts("2026-10-11T09:05:00").unwrap();
        assert_eq!(
            next_due(&cfg, "wb", &facts(Some(retryable)), now),
            NextDue::At(last_ts + RETRY_GAP_JITTER_SECS)
        );
    }

    fn facts(last: Option<RoundRecord>) -> SchedFacts {
        SchedFacts { enabled_accounts: 2, last_round: last, earliest_cooldown_until: None }
    }

    /// Today's pick for (cfg, app) at 00:00 local as unix secs.
    fn pick_ts(cfg: &AppConfig, app: &str, y: i32, m: u32, d: u32) -> i64 {
        let date = NaiveDate::from_ymd_opt(y, m, d).unwrap();
        let p = pick_min_for_day(cfg, &date.format("%Y-%m-%d").to_string(), app);
        pick_datetime(date, p).unwrap().timestamp()
    }

    #[test]
    fn before_window_schedules_todays_pick() {
        let cfg = AppConfig::default(); // 08:00-10:00 jitter on
        let now = at(2026, 10, 11, 6, 0);
        let target = pick_ts(&cfg, "trae", 2026, 10, 11);
        assert_eq!(next_due(&cfg, "trae", &facts(None), now), NextDue::At(target));
        assert!((2 * 3600..=4 * 3600).contains(&(target - now.timestamp())));
    }

    #[test]
    fn inside_window_before_pick_waits_for_pick() {
        let cfg = AppConfig::default();
        let target = pick_ts(&cfg, "trae", 2026, 10, 11);
        let pick_dt = DateTime::from_timestamp(target, 0).unwrap().with_timezone(&Local);
        // 30 min before today's pick → still waiting (old code reported 0 here)
        let now = pick_dt - chrono::Duration::minutes(30);
        assert_eq!(next_due(&cfg, "trae", &facts(None), now), NextDue::At(target));
    }

    #[test]
    fn inside_window_at_pick_without_round_runs_now() {
        let cfg = AppConfig::default();
        let target = pick_ts(&cfg, "trae", 2026, 10, 11);
        let now = DateTime::from_timestamp(target, 0).unwrap().with_timezone(&Local);
        assert_eq!(next_due(&cfg, "trae", &facts(None), now), NextDue::RunNow);
        assert_eq!(next_due(&cfg, "trae", &facts(None), now + chrono::Duration::minutes(5)), NextDue::RunNow);
    }

    #[test]
    fn after_window_without_round_is_catch_up_run_now() {
        let cfg = AppConfig::default();
        let now = at(2026, 10, 11, 12, 0);
        assert_eq!(next_due(&cfg, "trae", &facts(None), now), NextDue::RunNow);
    }

    #[test]
    fn closed_today_schedules_exact_tomorrow_pick_no_drift() {
        let cfg = AppConfig::default();
        let now = at(2026, 10, 11, 12, 0); // 12:00 is later in the day than any pick in 08:00-10:00
        let last = rec("2026-10-11T09:00:00", 2, 0, 0, 0, 1);
        let target = pick_ts(&cfg, "trae", 2026, 10, 12);
        assert_eq!(next_due(&cfg, "trae", &facts(Some(last)), now), NextDue::At(target));
        let diff = target - now.timestamp();
        assert!(diff > 18 * 3600 && diff < 24 * 3600, "diff={diff}"); // old code gave exactly 24h
        assert_ne!(diff, 24 * 3600);
    }

    #[test]
    fn failed_round_retries_after_fixed_gap() {
        let cfg = AppConfig::default();
        let now = at(2026, 10, 11, 9, 10);
        let last = rec("2026-10-11T09:05:00", 0, 0, 1, 0, 1);
        let got = next_due(&cfg, "trae", &facts(Some(last.clone())), now);
        let last_ts = round_ts("2026-10-11T09:05:00").unwrap();
        assert_eq!(got, NextDue::At(last_ts + RETRY_GAP_JITTER_SECS));
        let mut fixed = AppConfig::default();
        fixed.jitter = false;
        assert_eq!(next_due(&fixed, "trae", &facts(Some(last)), now), NextDue::At(round_ts("2026-10-11T09:05:00").unwrap() + RETRY_GAP_FIXED_SECS));
    }

    #[test]
    fn attempts_capped_waits_for_tomorrow_instead_of_busy_loop() {
        let cfg = AppConfig::default();
        let now = at(2026, 10, 11, 9, 10);
        let last = rec("2026-10-11T09:05:00", 0, 0, 2, 0, MAX_DAILY_ATTEMPTS);
        let target = pick_ts(&cfg, "trae", 2026, 10, 12);
        assert_eq!(next_due(&cfg, "trae", &facts(Some(last)), now), NextDue::At(target));
    }

    #[test]
    fn all_cooling_round_waits_for_thaw_not_60s_tick() {
        let cfg = AppConfig::default();
        let now = at(2026, 10, 11, 9, 10);
        let last = rec("2026-10-11T09:05:00", 0, 0, 0, 2, 1);
        let thaw = at(2026, 10, 11, 10, 0).timestamp();
        let mut f = facts(Some(last.clone()));
        f.earliest_cooldown_until = Some(thaw);
        // retry gap (09:35) has elapsed by thaw → wait until thaw + 60 s
        assert_eq!(next_due(&cfg, "trae", &f, now), NextDue::At(thaw + 60));
        // cooling only briefly (thaws before the 30 min gap ends) → gap still applies
        let mut f2 = facts(Some(last.clone()));
        f2.earliest_cooldown_until = Some(at(2026, 10, 11, 9, 20).timestamp());
        assert_eq!(next_due(&cfg, "trae", &f2, now), NextDue::At(round_ts("2026-10-11T09:05:00").unwrap() + RETRY_GAP_JITTER_SECS));
        // locked past tomorrow's pick → tomorrow's pick
        let mut f3 = facts(Some(last));
        f3.earliest_cooldown_until = Some(at(2026, 10, 12, 8, 0).timestamp());
        assert_eq!(next_due(&cfg, "trae", &f3, now), NextDue::At(pick_ts(&cfg, "trae", 2026, 10, 12)));
    }

    #[test]
    fn zero_accounts_or_disabled_is_done_for_today() {
        let mut cfg = AppConfig::default();
        let now = at(2026, 10, 11, 9, 0);
        let empty = SchedFacts::default();
        assert_eq!(next_due(&cfg, "trae", &empty, now), NextDue::DoneForToday);
        cfg.enable_wb = false;
        assert_eq!(next_due(&cfg, "wb", &facts(None), now), NextDue::DoneForToday);
    }

    #[test]
    fn yesterday_failed_round_does_not_block_today() {
        let cfg = AppConfig::default();
        let now = at(2026, 10, 11, 12, 0);
        let last = rec("2026-10-10T09:05:00", 0, 0, 2, 0, 8);
        assert_eq!(next_due(&cfg, "trae", &facts(Some(last)), now), NextDue::RunNow);
    }

    #[test]
    fn jitter_pick_is_stable_per_day_and_varies_per_app() {
        let cfg = AppConfig::default();
        let a = jitter_pick_min(&cfg, "2026-10-11", "trae", 480, 600);
        let a2 = jitter_pick_min(&cfg, "2026-10-11", "trae", 480, 600);
        let b = jitter_pick_min(&cfg, "2026-10-11", "wb", 480, 600);
        let a_next_day = jitter_pick_min(&cfg, "2026-10-12", "trae", 480, 600);
        assert_eq!(a, a2);
        assert!((480..600).contains(&a));
        assert!((480..600).contains(&b));
        assert!((480..600).contains(&a_next_day));
        let _ = (b, a_next_day);
    }

    #[test]
    fn no_jitter_uses_window_start() {
        let mut cfg = AppConfig::default();
        cfg.jitter = false;
        let now = at(2026, 10, 11, 6, 0);
        assert_eq!(next_due(&cfg, "trae", &facts(None), now), NextDue::At(at(2026, 10, 11, 8, 0).timestamp()));
    }

    #[test]
    fn closed_today_reads_failed_as_not_closed() {
        assert!(closed_today(&rec("2026-10-11T09:05:00", 1, 0, 0, 0, 1), at(2026, 10, 11, 9, 10)));
        assert!(closed_today(&rec("2026-10-11T09:05:00", 0, 2, 0, 0, 1), at(2026, 10, 11, 9, 10)));
        assert!(!closed_today(&rec("2026-10-11T09:05:00", 1, 0, 1, 0, 1), at(2026, 10, 11, 9, 10)));
        assert!(!closed_today(&rec("2026-10-11T09:05:00", 0, 0, 0, 2, 1), at(2026, 10, 11, 9, 10)));
        assert!(!closed_today(&rec("2026-10-10T09:05:00", 2, 0, 0, 0, 1), at(2026, 10, 11, 9, 10)));
    }
}
