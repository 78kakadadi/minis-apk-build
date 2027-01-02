use crate::error::{SandboxError, SandboxResult, CAP_DENIED, INVALID_REQUEST};
use std::collections::{BTreeSet, HashMap};

pub const SESSION_READ: &str = "session.read";
pub const SESSION_WRITE: &str = "session.write";
pub const MODEL_INVOKE: &str = "model.invoke";
pub const TOOL_INVOKE: &str = "tool.invoke";
pub const MCP_CALL: &str = "mcp.call";
pub const FILE_READ: &str = "file.read:scoped";
pub const FILE_WRITE: &str = "file.write:scoped";
pub const NET_HOST_PREFIX: &str = "net.host:";
pub const SHARE_CREATE: &str = "share.create";
pub const NOTIFY_POST: &str = "notify.post";
pub const NET_HOST_ANY: &str = "net.host:<host>";

pub const FIXED: [&str; 9] = [
    SESSION_READ,
    SESSION_WRITE,
    MODEL_INVOKE,
    TOOL_INVOKE,
    MCP_CALL,
    FILE_READ,
    FILE_WRITE,
    SHARE_CREATE,
    NOTIFY_POST,
];

const DESCRIPTIONS: [(&str, &str); 10] = [
    (SESSION_READ, "读取沙盒内会话数据"),
    (SESSION_WRITE, "写入沙盒内会话数据"),
    (MODEL_INVOKE, "经宿主代理发起模型调用"),
    (TOOL_INVOKE, "经宿主白名单工具调用"),
    (MCP_CALL, "经宿主代理调用 MCP 工具"),
    (FILE_READ, "读取沙盒作用域文件"),
    (FILE_WRITE, "写入沙盒作用域文件"),
    (NET_HOST_ANY, "向指定主机发起出站请求"),
    (SHARE_CREATE, "请求宿主生成加密分享"),
    (NOTIFY_POST, "请求宿主发送通知"),
];

pub fn all_capabilities() -> Vec<String> {
    let mut list: Vec<String> = FIXED.iter().map(|s| s.to_string()).collect();
    list.push(NET_HOST_ANY.to_string());
    list
}

pub fn is_known(capability: &str) -> bool {
    if all_capabilities().iter().any(|c| c == capability) {
        return true;
    }
    if let Some(host) = capability.strip_prefix(NET_HOST_PREFIX) {
        return !host.trim().is_empty() && !host.contains(' ');
    }
    false
}

pub fn description_of(capability: &str) -> String {
    if let Some((_, desc)) = DESCRIPTIONS.iter().find(|(c, _)| *c == capability) {
        return desc.to_string();
    }
    if capability.starts_with(NET_HOST_PREFIX) {
        if let Some((_, desc)) = DESCRIPTIONS.iter().find(|(c, _)| *c == NET_HOST_ANY) {
            return desc.to_string();
        }
    }
    String::new()
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CapabilityView {
    pub capability: String,
    pub description: String,
    pub granted: bool,
    pub last_used_at: Option<u64>,
}

pub struct CapabilityRegistry {
    granted: BTreeSet<String>,
    last_used: HashMap<String, u64>,
}

impl Default for CapabilityRegistry {
    fn default() -> Self {
        Self::new()
    }
}

impl CapabilityRegistry {
    pub fn new() -> Self {
        Self {
            granted: BTreeSet::new(),
            last_used: HashMap::new(),
        }
    }

    pub fn grant(&mut self, capability: &str) -> SandboxResult<()> {
        if !is_known(capability) {
            return Err(SandboxError::new(
                INVALID_REQUEST,
                format!("unknown capability: {capability}"),
            ));
        }
        self.granted.insert(capability.to_string());
        Ok(())
    }

    pub fn revoke(&mut self, capability: &str) {
        self.granted.remove(capability);
    }

    pub fn sync(&mut self, grants: impl IntoIterator<Item = String>) {
        self.granted.clear();
        for capability in grants {
            if is_known(&capability) {
                self.granted.insert(capability);
            }
        }
    }

    pub fn is_granted(&self, capability: &str) -> bool {
        self.granted.contains(capability)
    }

    pub fn require_all(&self, capabilities: &[&str]) -> SandboxResult<()> {
        if let Some(missing) = capabilities.iter().find(|c| !self.is_granted(c)) {
            return Err(SandboxError::new(
                CAP_DENIED,
                format!("capability denied: {missing}"),
            ));
        }
        Ok(())
    }

    pub fn mark_used(&mut self, capability: &str, timestamp: u64) {
        self.last_used.insert(capability.to_string(), timestamp);
    }

    pub fn snapshot(&self) -> Vec<CapabilityView> {
        all_capabilities()
            .into_iter()
            .map(|capability| {
                let granted = self.is_granted(&capability);
                let description = description_of(&capability);
                let last_used_at = self.last_used.get(&capability).copied();
                CapabilityView {
                    capability,
                    description,
                    granted,
                    last_used_at,
                }
            })
            .collect()
    }

    pub fn granted_set(&self) -> BTreeSet<String> {
        self.granted.clone()
    }
}
