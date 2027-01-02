use crate::error::{SandboxError, SandboxResult, INVALID_REQUEST};
use std::fs::{self, OpenOptions};
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::Mutex;

pub const DEFAULT_MAX_BYTES: usize = 2 * 1024 * 1024;

pub struct SandboxAuditLog {
    file: PathBuf,
    max_bytes: usize,
    lock: Mutex<()>,
}

impl SandboxAuditLog {
    pub fn new(file: &Path, max_bytes: usize) -> Self {
        if let Some(parent) = file.parent() {
            let _ = fs::create_dir_all(parent);
        }
        Self {
            file: file.to_path_buf(),
            max_bytes,
            lock: Mutex::new(()),
        }
    }

    pub fn record(
        &self,
        caller: &str,
        capability: &str,
        target: &str,
        result_code: &str,
        detail: &str,
        timestamp: u64,
    ) -> SandboxResult<()> {
        let _guard = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        let entry = serde_json::json!({
            "timestamp": timestamp,
            "caller": caller,
            "capability": capability,
            "target": target,
            "resultCode": result_code,
            "detail": detail,
        })
        .to_string();
        let mut bytes = entry.into_bytes();
        bytes.push(b'\n');
        let existing_len = fs::metadata(&self.file)
            .map(|m| m.len() as usize)
            .unwrap_or(0);
        if existing_len > 0 && existing_len + bytes.len() > self.max_bytes {
            self.trim(bytes.len())?;
        }
        let mut handle = OpenOptions::new()
            .create(true)
            .append(true)
            .open(&self.file)
            .map_err(io_error)?;
        handle.write_all(&bytes).map_err(io_error)?;
        Ok(())
    }

    fn trim(&self, incoming_bytes: usize) -> SandboxResult<()> {
        let lines: Vec<String> = self
            .lines()
            .into_iter()
            .filter(|line| !line.trim().is_empty())
            .collect();
        let mut kept: Vec<String> = Vec::new();
        let mut size: usize = 0;
        for line in lines {
            let line_bytes = line.len() + 1;
            while !kept.is_empty() && size + line_bytes + incoming_bytes > self.max_bytes {
                let removed = kept.remove(0);
                size -= removed.len() + 1;
            }
            if size + line_bytes + incoming_bytes > self.max_bytes {
                continue;
            }
            kept.push(line);
            size += line_bytes;
        }
        let mut content = kept.join("\n");
        if !kept.is_empty() {
            content.push('\n');
        }
        fs::write(&self.file, content).map_err(io_error)
    }

    pub fn lines(&self) -> Vec<String> {
        match fs::read_to_string(&self.file) {
            Ok(text) => text
                .lines()
                .filter(|line| !line.trim().is_empty())
                .map(|line| line.to_string())
                .collect(),
            Err(_) => Vec::new(),
        }
    }

    pub fn last(&self, count: usize) -> Vec<String> {
        let lines = self.lines();
        let take = count.min(lines.len());
        lines[lines.len() - take..].to_vec()
    }
}

fn io_error(error: std::io::Error) -> SandboxError {
    SandboxError::new(INVALID_REQUEST, format!("audit io: {error}"))
}
