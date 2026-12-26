//! JSON-file persistence layer (SQLite replacement, atomic tmp+rename writes).
//!
//! Data directory layout (`/data/adb/traeclock/` on device):
//!   config.json          — AppConfig
//!   accounts.json        — AccountsFile (all apps' accounts with credentials)
//!   cooldowns.json       — CooldownMap
//!   state.json           — RunState (last round results, credits history rollup)
//!   logs/checkin.log     — human-readable summary lines
//!   events.ndjson        — machine-readable event stream (rotated)

use serde::de::DeserializeOwned;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::io::Write;
use std::path::{Path, PathBuf};

use crate::config::AppConfig;
use crate::error::CooldownMap;

// ── account model (union across the three apps) ─────────────────────────────

pub const APP_TRAE: &str = "trae";
pub const APP_WB: &str = "wb";
/// v0.5.28：Qoder 签到由官方取消（2026-11-19 起体验版不再签发送积分），整个
/// 产品线已移除。此常量仅用于清理历史数据（accounts.json 里残留的 qoder 账号）。
pub const LEGACY_APP_QODER: &str = "qoder";

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Account {
    /// App id: trae | wb.
    pub app: String,
    /// Canonical user id (uid from JWT / server info).
    pub user_id: String,
    /// Display name.
    pub name: String,
    /// Group label (organizational only).
    pub group: Option<String>,
    /// Enabled accounts participate in rounds.
    pub enabled: bool,
    // ── Trae ──
    /// Trae access JWT (Cloud-IDE-JWT token, without prefix).
    pub jwt: Option<String>,
    /// Trae refresh token (OAuth).
    pub refresh_token: Option<String>,
    pub refresh_token_expires_at: Option<i64>,
    pub refresh_token_fails: i64,
    pub refresh_token_invalid: bool,
    // ── WorkBuddy / CodeBuddy ──
    pub access_token: Option<String>,
    pub access_token_expires_at: Option<i64>,
    pub domain: Option<String>,
    pub needs_relogin: bool,
    pub relogin_reason: String,
    /// 最近一次观测到 401 的 unix 秒（上游 issue #298 P3 近期 401 探活窗口；
    /// 落盘持久化是因为 Android 上 daemon 与一次性 CLI credits 是不同进程，
    /// 上游进程内静态表跨不了本端进程边界）。恢复可用/刷新成功/换新凭证时清除。
    pub last_401_at: Option<i64>,
    // ── shared lifecycle ──
    pub created_at: Option<String>,
    pub updated_at: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct AccountsFile {
    pub accounts: Vec<Account>,
    pub updated_at: Option<String>,
}

// ── run state ────────────────────────────────────────────────────────────────

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct RoundRecord {
    pub time: String,
    pub app: String,
    pub ok: usize,
    pub already: usize,
    pub failed: usize,
    /// "No check-in task today" bucket (upstream 3.9.5 skip semantics):
    /// neither a success nor a failure — must not trigger the failure retry gate.
    #[serde(default)]
    pub skipped: usize,
    /// Permanent failures subset of failed (upstream wb_checkin event permanent
    /// flag: RefreshFail::Auth / NoRefreshToken / post-refresh 401). Excluded
    /// from retry scheduling — re-login is the only cure, not another retry.
    #[serde(default)]
    pub permanent_failed: usize,
    /// Daily attempt counter (v0.5.25): how many rounds ran for this app
    /// today, used to cap full-failure retries. Resets each new day.
    #[serde(default)]
    pub attempts: usize,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct CreditRecord {
    pub date: String,
    pub user_id: String,
    pub credits: i64,
    pub delta: i64,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct RunState {
    /// Last round per app (trae/wb).
    pub last_rounds: HashMap<String, RoundRecord>,
    /// Rolling credits history (90 days), one record per account per day.
    pub credits_history: Vec<CreditRecord>,
    /// Rolling check-in credit diffs (90 days): balance read before + after
    /// each round, latest per (date, app, user_id).
    pub credit_diffs: Vec<CreditDiff>,
}

/// One account's credit balance change across a check-in round: the balance
/// is queried right before the round and right after, and the movement is
/// recorded (positive = earned, negative = consumed meanwhile).
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct CreditDiff {
    /// Local date (YYYY-MM-DD).
    pub date: String,
    /// Local time of the AFTER reading (HH:MM:SS).
    pub time: String,
    pub app: String,
    pub user_id: String,
    pub name: String,
    /// Balance before the round (None if the pre-read failed).
    pub before: Option<i64>,
    /// Balance after the round (None if the post-read failed).
    pub after: Option<i64>,
    /// after − before (None when either side is missing).
    pub delta: Option<i64>,
}

impl RunState {
    /// Append a credit record; keeps the latest per (date, user_id); prunes >90 days.
    pub fn push_credit(&mut self, rec: CreditRecord) {
        self.credits_history
            .retain(|r| !(r.date == rec.date && r.user_id == rec.user_id));
        self.credits_history.push(rec);
        let cutoff = (chrono::Local::now().date_naive() - chrono::Duration::days(90))
            .format("%Y-%m-%d")
            .to_string();
        self.credits_history.retain(|r| r.date >= cutoff);
    }

    /// Append a BEFORE/AFTER credit diff record (check-in credit-change
    /// tracking). Same 90-day retention; latest wins per
    /// (date, app, user_id).
    pub fn push_credit_diff(&mut self, rec: CreditDiff) {
        self.credit_diffs
            .retain(|r| !(r.date == rec.date && r.user_id == rec.user_id && r.app == rec.app));
        self.credit_diffs.push(rec);
        let cutoff = (chrono::Local::now().date_naive() - chrono::Duration::days(90))
            .format("%Y-%m-%d")
            .to_string();
        self.credit_diffs.retain(|r| r.date >= cutoff);
    }
}

// ── store ────────────────────────────────────────────────────────────────────

#[derive(Debug, Clone)]
pub struct Store {
    pub data_dir: PathBuf,
}

impl Store {
    pub fn new(data_dir: &Path) -> Store {
        Store { data_dir: data_dir.to_path_buf() }
    }

    pub fn ensure_dirs(&self) -> std::io::Result<()> {
        std::fs::create_dir_all(self.data_dir.join("logs"))?;
        Ok(())
    }

    fn read_json<T: DeserializeOwned>(&self, rel: &str) -> Option<T> {
        let raw = std::fs::read_to_string(self.data_dir.join(rel)).ok()?;
        serde_json::from_str(&raw).ok()
    }

    /// Public typed read for helper files (pending login sessions etc.).
    pub fn read_json_opt<T: DeserializeOwned>(&self, rel: &str) -> Option<T> {
        self.read_json::<T>(rel)
    }

    fn write_json(&self, rel: &str, value: &impl Serialize) -> Result<(), String> {
        let path = self.data_dir.join(rel);
        if let Some(parent) = path.parent() {
            std::fs::create_dir_all(parent).map_err(|e| e.to_string())?;
        }
        let tmp = path.with_extension("tmp");
        let body = serde_json::to_string_pretty(value).map_err(|e| e.to_string())?;
        {
            let mut f = std::fs::File::create(&tmp).map_err(|e| e.to_string())?;
            f.write_all(body.as_bytes()).map_err(|e| e.to_string())?;
            f.sync_all().ok();
        }
        std::fs::rename(&tmp, &path).map_err(|e| e.to_string())
    }

    pub fn config(&self) -> AppConfig {
        self.read_json::<AppConfig>("config.json").unwrap_or_default().sanitized()
    }

    pub fn save_config(&self, cfg: &AppConfig) -> Result<(), String> {
        self.write_json("config.json", cfg)
    }

    /// Persist an arbitrary helper JSON file (pending login sessions etc.).
    pub fn save_json(&self, rel: &str, value: &impl Serialize) -> Result<(), String> {
        self.write_json(rel, value)
    }

    pub fn accounts(&self) -> AccountsFile {
        let mut file = self.read_json::<AccountsFile>("accounts.json").unwrap_or_default();
        // v0.5.28：Qoder 产品线移除——残留的 qoder 账号在首次加载时清掉并回写，
        // 不留死数据（旧文件里的 qoder_creds 等多余键由 serde 忽略）。
        let before = file.accounts.len();
        file.accounts.retain(|a| a.app != LEGACY_APP_QODER);
        if file.accounts.len() != before {
            let _ = self.save_accounts(&file);
        }
        file
    }

    pub fn save_accounts(&self, acc: &AccountsFile) -> Result<(), String> {
        let mut acc = acc.clone();
        acc.updated_at = Some(crate::util::now_iso_local());
        self.write_json("accounts.json", &acc)
    }

    pub fn cooldowns(&self) -> CooldownMap {
        self.read_json::<CooldownMap>("cooldowns.json").unwrap_or_default()
    }

    pub fn save_cooldowns(&self, cd: &CooldownMap) -> Result<(), String> {
        self.write_json("cooldowns.json", cd)
    }

    /// v0.5.28：清除账号冷却（uid = None 清全部），返回清除条数。
    /// 永久冷却（AuthRejected / SessionDead / NoJwt / BadJwt 落 9_999_999_999）
    /// 此前没有任何解除入口，账号一旦被判死就永远静默跳过——重登换凭证也救不回来。
    /// v0.5.35：粘贴 JWT 登录——不经过 Trae 的授权页（那页是纯 CSR，WebView 里常白屏），
    /// 直接从已有凭证建/更新账号。返回 (user_id, 剩余有效小时数, 解除的冷却条数)。
    pub fn add_trae_jwt(
        &self,
        jwt_full: &str,
        name: Option<&str>,
    ) -> Result<(String, Option<f64>, usize), String> {
        let raw = jwt_full.trim();
        if raw.is_empty() {
            return Err("缺少 JWT（可带 Cloud-IDE-JWT / Bearer 前缀）".into());
        }
        let token = raw
            .strip_prefix("Cloud-IDE-JWT ")
            .or_else(|| raw.strip_prefix("Bearer "))
            .unwrap_or(raw)
            .trim();
        let info = crate::jwt::parse(token);
        let Some(user_id) = info.user_id.clone() else {
            return Err("JWT 里没有 user_id（data.id / auth_id / sub 都没有）".into());
        };
        let now = crate::util::now_iso_local();
        let mut file = self.accounts();
        let clean_name = name.map(str::trim).filter(|s| !s.is_empty());
        if let Some(existing) = file
            .accounts
            .iter_mut()
            .find(|a| a.app == "trae" && a.user_id == user_id)
        {
            existing.jwt = Some(token.to_string());
            existing.refresh_token_invalid = false;
            if let Some(n) = clean_name {
                existing.name = n.to_string();
            }
        } else {
            let fallback = user_id.clone();
            file.accounts.push(Account {
                app: "trae".to_string(),
                user_id: user_id.clone(),
                name: clean_name.map(String::from).unwrap_or(fallback),
                enabled: true,
                created_at: Some(now),
                jwt: Some(token.to_string()),
                ..Default::default()
            });
        }
        self.save_accounts(&file)?;
        // 换了新凭证 → 旧的永久冷却（AuthRejected/NoJwt/BadJwt）前提已失效
        let cleared = self.clear_cooldowns(Some(user_id.as_str())).unwrap_or(0);
        Ok((user_id, info.exp_hours, cleared))
    }

    pub fn clear_cooldowns(&self, uid: Option<&str>) -> Result<usize, String> {
        let mut cd = self.cooldowns();
        let before = cd.cooldowns.len();
        match uid {
            Some(u) => {
                cd.cooldowns.remove(u);
            }
            None => cd.cooldowns.clear(),
        }
        let removed = before - cd.cooldowns.len();
        cd.updated_at = Some(crate::util::now_iso_local());
        self.save_cooldowns(&cd)?;
        Ok(removed)
    }

    /// 清除 WorkBuddy 账号的重登标记与近期 401 可疑标记（uid = None 清全部 WB 账号），
    /// 返回实际清除的账号数。与 Trae cooldowns.json 分开：WB 判死走 needs_relogin。
    pub fn clear_wb_relogin_marks(&self, uid: Option<&str>) -> Result<usize, String> {
        let mut file = self.accounts();
        let mut cleared = 0usize;
        for a in file.accounts.iter_mut() {
            if a.app != APP_WB {
                continue;
            }
            if let Some(u) = uid {
                if a.user_id != u {
                    continue;
                }
            }
            if a.needs_relogin || !a.relogin_reason.is_empty() || a.last_401_at.is_some() {
                a.needs_relogin = false;
                a.relogin_reason.clear();
                a.last_401_at = None;
                a.updated_at = Some(crate::util::now_iso_local());
                cleared += 1;
            }
        }
        if cleared > 0 {
            self.save_accounts(&file)?;
        }
        Ok(cleared)
    }

    pub fn state(&self) -> RunState {
        self.read_json::<RunState>("state.json").unwrap_or_default()
    }

    pub fn save_state(&self, st: &RunState) -> Result<(), String> {
        self.write_json("state.json", st)
    }

    /// Append a summary line to logs/checkin.log.
    pub fn append_checkin_log(&self, line: &str) {
        let path = self.data_dir.join("logs").join("checkin.log");
        if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(&path) {
            let _ = writeln!(f, "{line}");
        }
    }

    /// Append an NDJSON event line to logs/events.ndjson (with size rotation ~2MB).
    pub fn append_event(&self, line: &str) {
        let path = self.data_dir.join("logs").join("events.ndjson");
        if let Ok(meta) = std::fs::metadata(&path) {
            if meta.len() > 2_000_000 {
                let _ = std::fs::rename(&path, self.data_dir.join("logs").join("events.ndjson.1"));
            }
        }
        if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(&path) {
            let _ = writeln!(f, "{line}");
        }
    }

    /// Read the last N lines of logs/events.ndjson (for the manager app).
    pub fn tail_events(&self, n: usize) -> Vec<String> {
        let path = self.data_dir.join("logs").join("events.ndjson");
        let Ok(raw) = std::fs::read_to_string(&path) else { return Vec::new() };
        let lines: Vec<&str> = raw.lines().collect();
        let start = lines.len().saturating_sub(n);
        lines[start..].iter().map(|s| s.to_string()).collect()
    }

    /// Clean up log files older than days days (manager 清理日志):
    /// - logs/checkin.log: keep only lines dated within the window (parse the
    ///   leading "[YYYY-MM-DD ...]" timestamp; undated legacy lines are kept),
    ///   rewriting the file in place
    /// - logs/events.ndjson + rotated events.ndjson.1: NDJSON events carry
    ///   "ts" - files whose every line is older than the window are dropped
    ///   outright; the current file is filtered line-by-line otherwise
    ///
    /// Returns (removed_files, kept_lines) for the confirmation toast.
    /// Never touches anything outside the logs/ directory.
    pub fn clean_logs_older_than(&self, days: u32) -> Result<(usize, usize), String> {
        use chrono::NaiveDate;
        let logs = self.data_dir.join("logs");
        let cutoff = chrono::Local::now().date_naive() - chrono::Duration::days(days as i64);
        let mut removed_files = 0usize;
        let mut kept_lines = 0usize;

        // 1. checkin.log - filter by leading [YYYY-MM-DD timestamp
        let cl = logs.join("checkin.log");
        if let Ok(raw) = std::fs::read_to_string(&cl) {
            let mut kept: Vec<&str> = Vec::new();
            for line in raw.lines() {
                let dated = line
                    .strip_prefix('[')
                    .and_then(|rest| rest.get(..10))
                    .and_then(|s| NaiveDate::parse_from_str(s, "%Y-%m-%d").ok());
                match dated {
                    Some(d) if d < cutoff => {} // drop: older than the window
                    _ => {
                        kept.push(line);
                        kept_lines += 1;
                    }
                }
            }
            let body = if kept.is_empty() { String::new() } else { kept.join("
") + "
" };
            std::fs::write(&cl, body).map_err(|e| e.to_string())?;
        }

        // 2. events.ndjson(.1) - drop the file when every dated line is stale,
        //    else rewrite with only fresh lines; undated lines are kept.
        for name in ["events.ndjson", "events.ndjson.1"] {
            let p = logs.join(name);
            let Ok(raw) = std::fs::read_to_string(&p) else { continue };
            let lines: Vec<&str> = raw.lines().collect();
            let mut fresh: Vec<&str> = Vec::new();
            for l in &lines {
                let keep = serde_json::from_str::<serde_json::Value>(l)
                    .ok()
                    .and_then(|v| v.get("ts").and_then(|t| t.as_str()).map(String::from))
                    .and_then(|ts| NaiveDate::parse_from_str(&ts[..10.min(ts.len())], "%Y-%m-%d").ok())
                    .map(|d| d >= cutoff)
                    .unwrap_or(true); // no ts / unparsable -> keep
                if keep {
                    fresh.push(*l);
                }
            }
            if fresh.is_empty() && !lines.is_empty() {
                let _ = std::fs::remove_file(&p);
                removed_files += 1;
            } else if fresh.len() < lines.len() {
                let body: String = fresh.join("
") + "
";
                std::fs::write(&p, body).map_err(|e| e.to_string())?;
                kept_lines += fresh.len();
            } else {
                kept_lines += fresh.len();
            }
        }
        Ok((removed_files, kept_lines))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::config::AppConfig;
    use crate::fingerprint::DeviceEntry;

    fn tmpdir() -> PathBuf {
        static SEQ: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
        let n = SEQ.fetch_add(1, std::sync::atomic::Ordering::SeqCst);
        let d = std::env::temp_dir().join(format!(
            "tc-core-test-{}-{}-{}",
            std::process::id(),
            chrono::Utc::now().timestamp_millis(),
            n
        ));
        std::fs::create_dir_all(&d).unwrap();
        d
    }

    /// v0.5.35：粘贴 JWT 登录——从 payload 解出 user_id 建账号，重复粘贴只更新不重复建。
    #[test]
    fn add_trae_jwt_creates_updates_and_rejects_garbage() {
        use base64::Engine;
        let dir = tmpdir();
        let st = Store::new(&dir);
        st.ensure_dirs().unwrap();
        let enc = |s: &str| base64::engine::general_purpose::URL_SAFE_NO_PAD.encode(s.as_bytes());
        let payload = enc("{\"data\":{\"id\":\"uid-77\"},\"exp\":4102444800}");
        let jwt = format!("{}.{}.sig", enc("{\"alg\":\"none\"}"), payload);
        let (uid, exp_hours, cleared) = st
            .add_trae_jwt(&format!("Cloud-IDE-JWT {jwt}"), Some("测试号"))
            .unwrap();
        assert_eq!(uid, "uid-77");
        assert!(exp_hours.unwrap_or(0.0) > 0.0);
        assert_eq!(cleared, 0);
        let accounts = st.accounts();
        assert_eq!(accounts.accounts.len(), 1);
        assert_eq!(accounts.accounts[0].app, "trae");
        assert_eq!(accounts.accounts[0].name, "测试号");
        assert_eq!(accounts.accounts[0].jwt.as_deref(), Some(jwt.as_str()));

        // 再粘一次（不带名字、不带前缀）：不新增账号，只更新凭证
        let (uid2, _, _) = st.add_trae_jwt(&jwt, None).unwrap();
        assert_eq!(uid2, "uid-77");
        let again = st.accounts();
        assert_eq!(again.accounts.len(), 1);
        assert_eq!(again.accounts[0].name, "测试号");

        // 垃圾输入必须报错，而不是建出空账号
        assert!(st.add_trae_jwt("not-a-jwt", None).is_err());
        assert!(st.add_trae_jwt("   ", None).is_err());
    }
    /// v0.5.28：永久冷却（AuthRejected/NoJwt/BadJwt）此前无解除入口——
    /// 账号一旦被判死就永远静默跳过，重登也救不回来。
    #[test]
    fn clear_cooldowns_single_and_all() {
        let dir = tmpdir();
        let st = Store::new(&dir);
        st.ensure_dirs().unwrap();
        let mut cd = crate::error::CooldownMap::default();
        for (uid, until) in [("a", 9_999_999_999i64), ("b", 9_999_999_999), ("c", 60)] {
            cd.cooldowns.insert(
                uid.to_string(),
                crate::error::CooldownEntry {
                    error_type: "AuthRejected".into(),
                    until,
                    reason: "x".into(),
                    error_count: 0,
                },
            );
        }
        st.save_cooldowns(&cd).unwrap();
        assert_eq!(st.clear_cooldowns(Some("a")).unwrap(), 1);
        assert_eq!(st.cooldowns().cooldowns.len(), 2);
        assert!(!st.cooldowns().cooldowns.contains_key("a"));
        assert_eq!(st.clear_cooldowns(None).unwrap(), 2);
        assert!(st.cooldowns().cooldowns.is_empty());
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// v0.5.28：Qoder 产品线移除——残留的 qoder 账号在加载时清理并回写。
    #[test]
    fn legacy_qoder_accounts_are_purged_on_load() {
        let dir = tmpdir();
        let st = Store::new(&dir);
        st.ensure_dirs().unwrap();
        let raw = r#"{"accounts":[
            {"app":"trae","user_id":"t1","name":"T","enabled":true},
            {"app":"qoder","user_id":"q1","name":"Q","enabled":true,"qoder_creds":{"access_token":"x"}}
        ]}"#;
        std::fs::write(dir.join("accounts.json"), raw).unwrap();
        let file = st.accounts();
        assert_eq!(file.accounts.len(), 1);
        assert_eq!(file.accounts[0].app, "trae");
        // the rewrite persists: a second read has no qoder left either
        assert_eq!(st.accounts().accounts.len(), 1);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn roundtrip_config_accounts_state() {
        let dir = tmpdir();
        let st = Store::new(&dir);
        st.ensure_dirs().unwrap();

        let mut cfg = AppConfig::default();
        cfg.header_overrides.insert("trae:x-test".into(), "v".into());
        st.save_config(&cfg).unwrap();
        assert_eq!(st.config().header_overrides["trae:x-test"], "v");

        let mut acc = AccountsFile::default();
        acc.accounts.push(Account {
            app: APP_TRAE.into(),
            user_id: "u1".into(),
            name: "n1".into(),
            enabled: true,
            jwt: Some("abc".into()),
            ..Default::default()
        });
        st.save_accounts(&acc).unwrap();
        let loaded = st.accounts();
        assert_eq!(loaded.accounts.len(), 1);
        assert_eq!(loaded.accounts[0].jwt.as_deref(), Some("abc"));
        assert!(loaded.updated_at.is_some());

        let mut state = RunState::default();
        state.push_credit(CreditRecord {
            date: "2026-10-11".into(),
            user_id: "u1".into(),
            credits: 100,
            delta: 5,
        });
        state.push_credit(CreditRecord {
            date: "2026-10-11".into(),
            user_id: "u1".into(),
            credits: 105,
            delta: 5,
        });
        st.save_state(&state).unwrap();
        assert_eq!(st.state().credits_history.len(), 1); // same-day dedup
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn device_map_persists_and_wins_over_derivation() {
        let dir = tmpdir();
        let st = Store::new(&dir);
        let mut cfg = AppConfig::default();
        cfg.device_map.insert(
            "u9".into(),
            DeviceEntry { device_id: "123456789012345".into(), ..Default::default() },
        );
        st.save_config(&cfg).unwrap();
        let cfg2 = st.config();
        assert_eq!(cfg2.device_map["u9"].device_id, "123456789012345");
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn events_rotate_and_tail() {
        let dir = tmpdir();
        let st = Store::new(&dir);
        st.ensure_dirs().unwrap();
        for i in 0..50 {
            st.append_event(&format!("{{\"i\":{i}}}"));
        }
        let tail = st.tail_events(5);
        assert_eq!(tail.len(), 5);
        assert!(tail[4].contains("\"i\":49"));
        std::fs::remove_dir_all(&dir).ok();
    }

    /// clean_logs_older_than: checkin.log lines dated older than the window
    /// are dropped (undated legacy lines kept); events.ndjson lines with a
    /// fresh ts survive, all-stale files are removed entirely.
    #[test]
    fn clean_logs_drops_old_keeps_fresh() {
        let dir = tmpdir();
        let st = Store::new(&dir);
        st.ensure_dirs().unwrap();
        let old = (chrono::Local::now().date_naive() - chrono::Duration::days(10))
            .format("%Y-%m-%d").to_string();
        let fresh = (chrono::Local::now().date_naive() - chrono::Duration::days(1))
            .format("%Y-%m-%d").to_string();
        // checkin.log: old dated + fresh dated + undated legacy line
        let cl = dir.join("logs").join("checkin.log");
        std::fs::write(&cl, format!(
            "[{old} 08:00:00] [trae] 成功0/已签到0/失败1/总计1\n[{fresh} 09:00:00] [trae] 成功1/总计1\nlegacy undated line\n"
        )).unwrap();
        // events.ndjson: one stale (10d old ts) + one fresh line
        let ev = dir.join("logs").join("events.ndjson");
        std::fs::write(&ev, format!(
            "{{\"type\":\"account\",\"ts\":\"{old}T08:00:00\"}}\n{{\"type\":\"done\",\"ts\":\"{fresh}T09:00:00\"}}\n"
        )).unwrap();
        // rotated file entirely stale → should be removed
        let ev1 = dir.join("logs").join("events.ndjson.1");
        std::fs::write(&ev1, format!("{{\"type\":\"done\",\"ts\":\"{old}T08:00:00\"}}\n")).unwrap();

        let (removed_files, kept_lines) = st.clean_logs_older_than(7).unwrap();

        let after = std::fs::read_to_string(&cl).unwrap();
        assert!(!after.contains(&old), "old checkin line dropped");
        assert!(after.contains(&fresh), "fresh checkin line kept");
        assert!(after.contains("legacy undated line"), "undated line kept");
        let ev_after = std::fs::read_to_string(&ev).unwrap();
        assert!(ev_after.contains("\"done\""), "fresh event kept");
        assert!(!ev_after.contains("account"), "stale event dropped");
        assert!(!ev1.exists(), "fully stale rotated file removed");
        assert_eq!(removed_files, 1);
        assert!(kept_lines >= 2);
        std::fs::remove_dir_all(&dir).ok();
    }
}
