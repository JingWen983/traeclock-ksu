//! NDJSON event contract — port of the source's check-in progress pipeline:
//! start {type,total} / account {…} / done {type,ok,already,failed}.
//! Red line: JWT / tokens never appear in events (only sanitized fields).

use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum EventKind {
    Start,
    Account,
    Done,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Event {
    #[serde(rename = "type")]
    pub kind: String,
    #[serde(flatten)]
    pub fields: Value,
}

impl Event {
    pub fn start(total: usize) -> Event {
        Event { kind: "start".into(), fields: json!({ "total": total }) }
    }

    pub fn done(ok: usize, already: usize, failed: usize) -> Event {
        Event { kind: "done".into(), fields: json!({ "ok": ok, "already": already, "failed": failed }) }
    }

    /// Round summary including the "no check-in task" skip bucket (upstream
    /// 3.9.5): skipped accounts are neither successes nor failures.
    pub fn done_with_skip(ok: usize, already: usize, failed: usize, skipped: usize) -> Event {
        Event {
            kind: "done".into(),
            fields: json!({
                "ok": ok, "already": already, "failed": failed, "skipped": skipped
            }),
        }
    }

    /// Round summary with structured permanent-failure count (upstream M16 回提配套:
    /// failed 中属于凭证级永久失效、重试无解的部分单列 permanent_failed)。
    pub fn done_with_permanent(
        ok: usize,
        already: usize,
        failed: usize,
        skipped: usize,
        permanent_failed: usize,
    ) -> Event {
        Event {
            kind: "done".into(),
            fields: json!({
                "ok": ok,
                "already": already,
                "failed": failed,
                "skipped": skipped,
                "permanent_failed": permanent_failed
            }),
        }
    }

    /// Account skipped: "no check-in task today" (activities not open / not in
    /// the campaign pool). Deliberately not a failure — no retry, no fail push.
    pub fn account_skip(index: usize, user_id: &str, name: &str, message: &str) -> Event {
        Event {
            kind: "account".into(),
            fields: json!({
                "index": index,
                "user_id": user_id,
                "name": name,
                "status": "skip",
                "message": message,
            }),
        }
    }

    pub fn account_success(
        index: usize,
        user_id: &str,
        name: &str,
        code: Option<i64>,
        message: &str,
        credits: Option<i64>,
        delta: Option<i64>,
    ) -> Event {
        Event {
            kind: "account".into(),
            fields: json!({
                "index": index,
                "user_id": user_id,
                "name": name,
                "status": "success",
                "code": code,
                "message": message,
                "credits": credits,
                "delta": if delta.unwrap_or(0) != 0 { delta } else { None },
            }),
        }
    }

    pub fn account_already(index: usize, user_id: &str, name: &str, credits: Option<i64>) -> Event {
        Event {
            kind: "account".into(),
            fields: json!({
                "index": index,
                "user_id": user_id,
                "name": name,
                "status": "already",
                "credits": credits,
            }),
        }
    }

    /// Account skipped because it is cooling down (or permanently dead):
    /// status=cooldown, carries error type, reason and the cooldown end
    /// (unix seconds; 9_999_999_999 = permanent → needs re-login).
    pub fn account_cooldown(
        index: usize,
        user_id: &str,
        name: &str,
        error_type: &str,
        cooldown_until: i64,
        reason: &str,
    ) -> Event {
        Event {
            kind: "account".into(),
            fields: json!({
                "index": index,
                "user_id": user_id,
                "name": name,
                "status": "cooldown",
                "error_type": error_type,
                "cooldown_until": cooldown_until,
                "message": if reason.is_empty() { "冷却中，本轮跳过".to_string() } else { format!("冷却中，本轮跳过（{reason}）") },
            }),
        }
    }

    pub fn account_fail(
        index: usize,
        user_id: &str,
        name: &str,
        message: &str,
        code: Option<i64>,
        error_type: Option<&str>,
        cooldown_until: Option<i64>,
    ) -> Event {
        Event {
            kind: "account".into(),
            fields: json!({
                "index": index,
                "user_id": user_id,
                "name": name,
                "status": "fail",
                "message": message,
                "code": code,
                "error_type": error_type,
                "cooldown_until": cooldown_until,
            }),
        }
    }

    pub fn to_json(&self) -> Value {
        let mut v = json!({
            "type": self.kind,
            // every NDJSON event carries a local timestamp — the manager log
            // page renders it directly (previously undated, user complaint)
            "ts": crate::util::now_iso_local(),
        });
        if let Value::Object(map) = &self.fields {
            for (k, val) in map {
                v[k] = val.clone();
            }
        }
        v
    }

    pub fn to_line(&self) -> String {
        self.to_json().to_string()
    }
}

/// Progress sink — daemon writes to log file, CLI prints, tests collect.
pub trait Sink {
    fn emit(&mut self, ev: &Event);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[derive(Default)]
    struct Collect(Vec<Event>);
    impl Sink for Collect {
        fn emit(&mut self, ev: &Event) {
            self.0.push(ev.clone());
        }
    }

    #[test]
    fn cooldown_event_shape() {
        let e = Event::account_cooldown(1, "u1", "a", "DeviceSigned", 12345, "设备当日已签");
        let line = e.to_line();
        assert!(line.contains("\"status\":\"cooldown\""));
        assert!(line.contains("\"error_type\":\"DeviceSigned\""));
        assert!(line.contains("\"cooldown_until\":12345"));
        assert!(line.contains("冷却中"));
        // permanent dead account keeps the sentinel, message carries reason
        let dead = Event::account_cooldown(2, "u2", "b", "SessionDead", 9_999_999_999, "401");
        assert!(dead.to_line().contains("9999999999"));
    }

    #[test]
    fn event_pipeline_shape() {
        let mut sink = Collect::default();
        sink.emit(&Event::start(2));
        sink.emit(&Event::account_already(1, "u1", "a", Some(100)));
        sink.emit(&Event::account_success(2, "u2", "b", Some(0), "ok", Some(105), Some(5)));
        sink.emit(&Event::done(1, 1, 0));
        let lines: Vec<String> = sink.0.iter().map(|e| e.to_line()).collect();
        assert!(lines[0].contains("\"total\":2"));
        assert!(lines[1].contains("\"status\":\"already\""));
        assert!(lines[2].contains("\"delta\":5"));
        assert!(lines[3].contains("\"ok\":1"));
        // every event carries a local timestamp (manager log renders it)
        assert!(lines.iter().all(|l| l.contains("\"ts\":")));
        // no token fields anywhere
        assert!(lines.iter().all(|l| !l.contains("jwt") && !l.contains("token")));
    }
}
