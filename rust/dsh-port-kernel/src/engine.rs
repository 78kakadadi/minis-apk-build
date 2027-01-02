use crate::binary_guard::{reject_linux_binary_launch, reject_unknown_method};
use crate::error::{SandboxError, SandboxResult, INVALID_REQUEST};
use crate::protocol::{PORT_NAME, PORT_PROTOCOL_VERSION, PORT_VERSION};
use crate::quota::{SandboxQuota, SandboxRuntimeConfig};
use serde_json::{json, Map, Value};

const ALLOWED_INVOKE: [&str; 1] = ["port.selftest"];
const ALLOWED_STREAM: [&str; 1] = ["port.stream.echo"];
const STREAM_DELAY: std::time::Duration = std::time::Duration::from_millis(5);

pub struct LinuxCompatEngine {
    config: SandboxRuntimeConfig,
    pub quota: SandboxQuota,
    now: Box<dyn Fn() -> u64 + Send + Sync>,
}

impl Default for LinuxCompatEngine {
    fn default() -> Self {
        Self::new(SandboxRuntimeConfig::default(), Box::new(now_millis))
    }
}

impl LinuxCompatEngine {
    pub fn new(config: SandboxRuntimeConfig, now: Box<dyn Fn() -> u64 + Send + Sync>) -> Self {
        Self {
            quota: SandboxQuota::new(config.clone()),
            config,
            now,
        }
    }

    pub fn runtime_config(&self) -> &SandboxRuntimeConfig {
        &self.config
    }

    pub fn port_name(&self) -> &'static str {
        PORT_NAME
    }

    pub fn port_version(&self) -> &'static str {
        PORT_VERSION
    }

    pub fn protocol_version(&self) -> &'static str {
        PORT_PROTOCOL_VERSION
    }

    pub fn invoke(&mut self, method: &str, params_json: &str) -> SandboxResult<String> {
        reject_unknown_method(method, &ALLOWED_INVOKE)?;
        self.quota.consume((self.now)())?;
        let echo = parse_echo(params_json)?;
        let runtime = json!({
            "base": "alpine",
            "memoryCapBytes": self.config.memory_cap_bytes,
            "storageCapBytes": self.config.storage_cap_bytes,
            "perWindowLimit": self.config.per_window_limit,
            "dailyLimit": self.config.daily_limit,
        });
        let mut response = Map::new();
        response.insert(
            "portName".into(),
            Value::String(self.port_name().to_string()),
        );
        response.insert(
            "portVersion".into(),
            Value::String(self.port_version().to_string()),
        );
        response.insert(
            "protocolVersion".into(),
            Value::String(self.protocol_version().to_string()),
        );
        response.insert("echo".into(), Value::String(echo));
        response.insert("timestamp".into(), Value::from((self.now)()));
        response.insert("runtime".into(), runtime);
        Ok(Value::Object(response).to_string())
    }

    pub async fn stream<F>(
        &mut self,
        method: &str,
        params_json: &str,
        mut emit: F,
    ) -> SandboxResult<()>
    where
        F: FnMut(&str),
    {
        reject_unknown_method(method, &ALLOWED_STREAM)?;
        self.quota.consume((self.now)())?;
        let echo = parse_echo(params_json)?;
        let text = if echo.is_empty() {
            "echo".to_string()
        } else {
            echo
        };
        let chars: Vec<char> = text.chars().collect();
        let chunk_size = chars.len().div_ceil(3).max(1);
        let mut index = 0;
        let mut seq = 0u32;
        while index < chars.len() {
            let end = (index + chunk_size).min(chars.len());
            let chunk: String = chars[index..end].iter().collect();
            let payload = json!({"seq": seq, "text": chunk}).to_string();
            emit(&payload);
            seq += 1;
            index = end;
            tokio::time::sleep(STREAM_DELAY).await;
        }
        Ok(())
    }

    pub fn reject_launch(command_line: &str) -> SandboxResult<()> {
        reject_linux_binary_launch(command_line)
    }
}

fn parse_echo(params_json: &str) -> SandboxResult<String> {
    if params_json.trim().is_empty() {
        return Ok(String::new());
    }
    let value: Value = serde_json::from_str(params_json)
        .map_err(|_| SandboxError::new(INVALID_REQUEST, "invalid params json"))?;
    let object = match value.as_object() {
        Some(object) => object,
        None => return Err(SandboxError::new(INVALID_REQUEST, "invalid params json")),
    };
    for key in ["echo", "text"] {
        match object.get(key) {
            None | Some(Value::Null) => continue,
            Some(Value::String(text)) => return Ok(text.clone()),
            Some(Value::Number(number)) => return Ok(number.to_string()),
            Some(Value::Bool(flag)) => return Ok(flag.to_string()),
            Some(_) => return Err(SandboxError::new(INVALID_REQUEST, "invalid params json")),
        }
    }
    Ok(String::new())
}

pub fn now_millis() -> u64 {
    use std::time::{SystemTime, UNIX_EPOCH};
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}
