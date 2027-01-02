pub mod audit;
pub mod binary_guard;
pub mod capabilities;
pub mod engine;
pub mod error;
pub mod fs_guard;
pub mod protocol;
pub mod quota;
pub mod session_registry;
pub mod webhost;

pub use audit::SandboxAuditLog;
pub use binary_guard::{
    assert_safe, is_elf, reject_linux_binary_launch, reject_unknown_method, scan_directory,
};
pub use capabilities::{
    all_capabilities, description_of, is_known, CapabilityRegistry, CapabilityView,
};
pub use engine::{now_millis, LinuxCompatEngine};
pub use error::{
    SandboxError, SandboxResult, BUSY, CAP_DENIED, CRASHED, DEAD, DISABLED, FORBIDDEN_BINARY,
    INVALID_REQUEST, LINUX_BINARY, NETWORK_DENIED, NOT_READY, OOM, QUOTA, RATE_LIMIT, TIMEOUT,
    VERSION,
};
pub use fs_guard::SandboxFsGuard;
pub use protocol::{
    built_in_manifest, is_compatible, major, sha256_hex, verify_manifest, PortManifest,
    DEFAULT_HOST, DEFAULT_PORT, HOST_PROTOCOL_VERSION, MAX_CONCURRENT_TASKS, MAX_MEMORY_MB,
    MAX_PARAMS_BYTES, MAX_RESULT_BYTES, PORT_MANIFEST_SHA256, PORT_NAME, PORT_PROTOCOL_VERSION,
    PORT_VERSION,
};
pub use quota::{SandboxQuota, SandboxRuntimeConfig, DAY_MS, WINDOW_MS};
pub use session_registry::{EngineSessionRegistry, SessionSnapshot};
pub use webhost::{EngineWebHost, HostState, RunningHost, DEFAULT_HOME};
