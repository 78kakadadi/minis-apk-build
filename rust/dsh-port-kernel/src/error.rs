use std::fmt;

pub const CAP_DENIED: &str = "DSH-E-4001";
pub const OOM: &str = "DSH-E-4002";
pub const TIMEOUT: &str = "DSH-E-4003";
pub const QUOTA: &str = "DSH-E-4004";
pub const BUSY: &str = "DSH-E-4005";
pub const RATE_LIMIT: &str = "DSH-E-4006";
pub const VERSION: &str = "DSH-E-4007";
pub const FORBIDDEN_BINARY: &str = "DSH-E-4008";
pub const LINUX_BINARY: &str = "DSH-E-4009";
pub const DISABLED: &str = "DSH-E-4010";
pub const CRASHED: &str = "DSH-E-4011";
pub const INVALID_REQUEST: &str = "DSH-E-4012";
pub const DEAD: &str = "DSH-E-4013";
pub const NETWORK_DENIED: &str = "DSH-E-4014";
pub const NOT_READY: &str = "DSH-E-4015";

pub fn is_retriable(code: &str) -> bool {
    matches!(
        code,
        BUSY | RATE_LIMIT | NOT_READY | CRASHED | OOM | TIMEOUT | QUOTA
    )
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SandboxError {
    pub code: &'static str,
    pub message: String,
    pub retriable: bool,
}

impl SandboxError {
    pub fn new(code: &'static str, message: impl Into<String>) -> Self {
        Self {
            code,
            message: message.into(),
            retriable: is_retriable(code),
        }
    }
}

impl fmt::Display for SandboxError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{}: {}", self.code, self.message)
    }
}

impl std::error::Error for SandboxError {}

pub type SandboxResult<T> = Result<T, SandboxError>;
