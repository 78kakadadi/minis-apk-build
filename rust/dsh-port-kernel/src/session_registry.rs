use serde_json::{json, Value};
use std::collections::HashMap;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Mutex;

#[derive(Debug, Clone)]
pub struct SessionSnapshot {
    pub id: String,
    pub title: String,
    pub created_at: u64,
}

pub struct EngineSessionRegistry {
    sessions: Mutex<HashMap<String, SessionSnapshot>>,
    order: Mutex<Vec<String>>,
    counter: AtomicU64,
    now: Box<dyn Fn() -> u64 + Send + Sync>,
}

impl Default for EngineSessionRegistry {
    fn default() -> Self {
        Self::new(Box::new(crate::engine::now_millis))
    }
}

impl EngineSessionRegistry {
    pub fn new(now: Box<dyn Fn() -> u64 + Send + Sync>) -> Self {
        Self {
            sessions: Mutex::new(HashMap::new()),
            order: Mutex::new(Vec::new()),
            counter: AtomicU64::new(0),
            now,
        }
    }

    pub fn list_json(&self) -> String {
        let order = self.order.lock().unwrap_or_else(|e| e.into_inner()).clone();
        let sessions = self.sessions.lock().unwrap_or_else(|e| e.into_inner());
        let items: Vec<Value> = order
            .iter()
            .filter_map(|id| sessions.get(id))
            .map(|snapshot| {
                json!({
                    "id": snapshot.id,
                    "title": snapshot.title,
                    "createdAt": snapshot.created_at,
                })
            })
            .collect();
        json!({"ok": true, "sessions": items}).to_string()
    }

    pub fn create_json(&self, body: &str) -> String {
        let extracted = extract_string(body, "title");
        let title = if extracted.is_empty() {
            "新对话".to_string()
        } else {
            extracted
        };
        let id = format!("01J{}", self.counter.fetch_add(1, Ordering::SeqCst) + 1);
        let snapshot = SessionSnapshot {
            id: id.clone(),
            title: title.clone(),
            created_at: (self.now)(),
        };
        self.sessions
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(id.clone(), snapshot);
        self.order
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .push(id.clone());
        json!({"ok": true, "id": id, "title": title}).to_string()
    }

    pub fn send_json(&self, body: &str) -> String {
        let id = extract_string(body, "id");
        let text = extract_string(body, "text");
        let exists = !id.is_empty()
            && self
                .sessions
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .contains_key(&id);
        if !exists {
            return json!({"ok": false, "error": "session not found"}).to_string();
        }
        let short: String = text.chars().take(64).collect();
        json!({"ok": true, "id": id, "accepted": true, "echo": short}).to_string()
    }

    pub fn count(&self) -> usize {
        self.sessions
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .len()
    }
}

fn extract_string(body: &str, key: &str) -> String {
    if body.trim().is_empty() {
        return String::new();
    }
    let marker = format!("\"{key}\"");
    let start = match body.find(&marker) {
        Some(index) => index,
        None => return String::new(),
    };
    let after_marker = start + marker.len();
    let colon = match body[after_marker..].find(':') {
        Some(offset) => after_marker + offset,
        None => return String::new(),
    };
    let rest: Vec<char> = body[colon + 1..].chars().collect();
    let mut cursor = 0usize;
    while cursor < rest.len() && rest[cursor].is_whitespace() {
        cursor += 1;
    }
    if cursor >= rest.len() || rest[cursor] != '"' {
        return String::new();
    }
    cursor += 1;
    let mut out = String::new();
    while cursor < rest.len() {
        let ch = rest[cursor];
        if ch == '\\' && cursor + 1 < rest.len() {
            out.push(rest[cursor + 1]);
            cursor += 2;
            continue;
        }
        if ch == '"' {
            break;
        }
        out.push(ch);
        cursor += 1;
    }
    out
}
