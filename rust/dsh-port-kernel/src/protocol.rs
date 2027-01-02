use crate::error::{SandboxError, SandboxResult, VERSION};
use sha2::{Digest, Sha256};

pub const HOST_PROTOCOL_VERSION: &str = "1.0.0";
pub const PORT_NAME: &str = "DSH Linux 版 Android 移植版（兼容实现（非官方移植））";
pub const PORT_VERSION: &str = "0.1.0";
pub const PORT_PROTOCOL_VERSION: &str = "1.0.0";
pub const PORT_MANIFEST_SHA256: &str =
    "4847840a7bbce6ebe6694d2e936b70510aaca578fea21bb345d1b020d3d692a3";
pub const MAX_MEMORY_MB: u64 = 256;
pub const MAX_CONCURRENT_TASKS: u32 = 4;
pub const MAX_PARAMS_BYTES: usize = 256 * 1024;
pub const MAX_RESULT_BYTES: usize = 512 * 1024;
pub const DEFAULT_HOST: &str = "127.0.0.1";
pub const DEFAULT_PORT: u16 = 3080;

pub fn sha256_hex(bytes: &[u8]) -> String {
    let mut hasher = Sha256::new();
    hasher.update(bytes);
    let digest = hasher.finalize();
    let mut out = String::with_capacity(digest.len() * 2);
    for byte in digest {
        use std::fmt::Write as _;
        let _ = write!(out, "{byte:02x}");
    }
    out
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PortManifest {
    pub port_name: String,
    pub port_version: String,
    pub protocol_version: String,
}

impl PortManifest {
    pub fn canonical(&self) -> String {
        format!(
            "{{\"portName\":\"{}\",\"portVersion\":\"{}\",\"protocolVersion\":\"{}\"}}",
            self.port_name, self.port_version, self.protocol_version
        )
    }

    pub fn sha256(&self) -> String {
        sha256_hex(self.canonical().as_bytes())
    }
}

pub fn built_in_manifest() -> PortManifest {
    PortManifest {
        port_name: PORT_NAME.to_string(),
        port_version: PORT_VERSION.to_string(),
        protocol_version: PORT_PROTOCOL_VERSION.to_string(),
    }
}

pub fn verify_manifest(
    manifest: &PortManifest,
    expected_digest: &str,
) -> SandboxResult<PortManifest> {
    if manifest.sha256() != expected_digest || expected_digest != PORT_MANIFEST_SHA256 {
        return Err(SandboxError::new(VERSION, "port manifest digest mismatch"));
    }
    Ok(manifest.clone())
}

pub fn major(version: &str) -> i32 {
    let head = version.split('.').next().unwrap_or("");
    head.parse::<i32>().unwrap_or(-1)
}

pub fn is_compatible(host_protocol_version: &str, port_protocol_version: &str) -> bool {
    let host_major = major(host_protocol_version);
    let port_major = major(port_protocol_version);
    host_major >= 0 && host_major == port_major
}
