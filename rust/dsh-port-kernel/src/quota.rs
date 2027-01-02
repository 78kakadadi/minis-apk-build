use crate::error::{SandboxError, SandboxResult, QUOTA, RATE_LIMIT};
use std::collections::VecDeque;

pub const WINDOW_MS: u64 = 60_000;
pub const DAY_MS: u64 = 24 * 60 * 60 * 1000;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SandboxRuntimeConfig {
    pub memory_cap_bytes: u64,
    pub storage_cap_bytes: u64,
    pub per_window_limit: usize,
    pub daily_limit: u32,
}

impl Default for SandboxRuntimeConfig {
    fn default() -> Self {
        Self {
            memory_cap_bytes: 512 * 1024 * 1024,
            storage_cap_bytes: 1024 * 1024 * 1024,
            per_window_limit: 120,
            daily_limit: 2_000,
        }
    }
}

pub struct SandboxQuota {
    config: SandboxRuntimeConfig,
    window: VecDeque<u64>,
    day_anchor: u64,
    day_count: u32,
}

impl SandboxQuota {
    pub fn new(config: SandboxRuntimeConfig) -> Self {
        Self {
            config,
            window: VecDeque::new(),
            day_anchor: 0,
            day_count: 0,
        }
    }

    pub fn config(&self) -> &SandboxRuntimeConfig {
        &self.config
    }

    pub fn consume(&mut self, timestamp: u64) -> SandboxResult<()> {
        if timestamp.saturating_sub(self.day_anchor) >= DAY_MS {
            self.day_anchor = if self.day_anchor == 0 {
                timestamp
            } else {
                self.day_anchor + DAY_MS
            };
            self.day_count = 0;
        }
        if self.day_count >= self.config.daily_limit {
            return Err(SandboxError::new(
                QUOTA,
                "daily invocation budget exhausted",
            ));
        }
        while let Some(&front) = self.window.front() {
            if timestamp.saturating_sub(front) >= WINDOW_MS {
                self.window.pop_front();
            } else {
                break;
            }
        }
        if self.window.len() >= self.config.per_window_limit {
            return Err(SandboxError::new(
                RATE_LIMIT,
                "per-minute invocation limit reached",
            ));
        }
        self.window.push_back(timestamp);
        self.day_count += 1;
        Ok(())
    }

    pub fn window_used(&mut self, timestamp: u64) -> usize {
        while let Some(&front) = self.window.front() {
            if timestamp.saturating_sub(front) >= WINDOW_MS {
                self.window.pop_front();
            } else {
                break;
            }
        }
        self.window.len()
    }

    pub fn day_used(&self) -> u32 {
        self.day_count
    }
}
