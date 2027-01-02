use crate::engine::now_millis;
use crate::error::{SandboxError, SandboxResult};
use crate::protocol::{DEFAULT_HOST, DEFAULT_PORT, PORT_NAME, PORT_PROTOCOL_VERSION, PORT_VERSION};
use crate::session_registry::EngineSessionRegistry;
use axum::body::Bytes;
use axum::extract::ws::{Message, WebSocket, WebSocketUpgrade};
use axum::extract::State;
use axum::http::{header, HeaderMap, HeaderValue, Method, StatusCode, Uri};
use axum::response::{IntoResponse, Response};
use axum::routing::any;
use axum::Router;
use futures_util::{SinkExt, StreamExt};
use serde_json::{json, Value};
use std::net::SocketAddr;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use tokio::sync::oneshot;

pub const DEFAULT_HOME: &str = "/data/data/io.github.ccch1mneyyy.dsh_app/files";

pub struct HostState {
    pub token: String,
    pub sessions: Arc<EngineSessionRegistry>,
    pub started_at: AtomicU64,
    pub client_id: String,
    pub port_name: String,
    pub port_version: String,
    pub protocol_version: String,
    pub home: String,
}

impl HostState {
    pub fn new(token: String) -> Self {
        Self {
            token,
            sessions: Arc::new(EngineSessionRegistry::default()),
            started_at: AtomicU64::new(0),
            client_id: uuid_like(),
            port_name: PORT_NAME.to_string(),
            port_version: PORT_VERSION.to_string(),
            protocol_version: PORT_PROTOCOL_VERSION.to_string(),
            home: DEFAULT_HOME.to_string(),
        }
    }

    fn authorized(&self, uri: &Uri, headers: &HeaderMap) -> bool {
        if let Some(query) = uri.query() {
            for pair in query.split('&') {
                let mut parts = pair.splitn(2, '=');
                let key = parts.next().unwrap_or("");
                let value = parts.next().unwrap_or("");
                if key == "token" && value == self.token {
                    return true;
                }
            }
        }
        if let Some(value) = headers.get(header::AUTHORIZATION) {
            if let Ok(text) = value.to_str() {
                if let Some(rest) = text.strip_prefix("Bearer ") {
                    if rest.trim() == self.token {
                        return true;
                    }
                }
            }
        }
        false
    }

    fn launch_info(&self) -> String {
        json!({
            "ok": true,
            "engine": self.port_name,
            "portVersion": self.port_version,
            "protocolVersion": self.protocol_version,
            "web": "dsh-compatible",
        })
        .to_string()
    }

    pub fn health_json(&self) -> String {
        let started = self.started_at.load(Ordering::SeqCst);
        let uptime = if started == 0 {
            0
        } else {
            now_millis().saturating_sub(started)
        };
        json!({
            "status": "ok",
            "engine": self.port_name,
            "portVersion": self.port_version,
            "protocolVersion": self.protocol_version,
            "uptimeMs": uptime,
        })
        .to_string()
    }
}

pub struct EngineWebHost {
    port: u16,
    host: String,
    state: HostState,
}

impl EngineWebHost {
    pub fn new(port: u16, token: impl Into<String>) -> Self {
        Self {
            port,
            host: DEFAULT_HOST.to_string(),
            state: HostState::new(token.into()),
        }
    }

    pub fn default_port(token: impl Into<String>) -> Self {
        Self::new(DEFAULT_PORT, token)
    }

    pub fn with_sessions(mut self, sessions: Arc<EngineSessionRegistry>) -> Self {
        self.state.sessions = sessions;
        self
    }

    pub fn with_identity(mut self, name: &str, version: &str, protocol: &str) -> Self {
        self.state.port_name = name.to_string();
        self.state.port_version = version.to_string();
        self.state.protocol_version = protocol.to_string();
        self
    }

    pub fn with_home(mut self, home: &str) -> Self {
        self.state.home = home.to_string();
        self
    }

    pub fn state(&self) -> &HostState {
        &self.state
    }

    pub fn router(self) -> Router {
        router_for(Arc::new(self.state))
    }

    pub async fn start(self) -> SandboxResult<RunningHost> {
        let port = self.port;
        let host = self.host.clone();
        let state = Arc::new(self.state);
        let router = router_for(state.clone());
        let listener = tokio::net::TcpListener::bind((host.as_str(), port))
            .await
            .map_err(|error| {
                SandboxError::new(
                    crate::error::NOT_READY,
                    format!("bind {host}:{port} failed: {error}"),
                )
            })?;
        let addr = listener.local_addr().map_err(|error| {
            SandboxError::new(crate::error::NOT_READY, format!("local_addr: {error}"))
        })?;
        let (shutdown_tx, shutdown_rx) = oneshot::channel::<()>();
        let task = tokio::spawn(async move {
            let server = axum::serve(listener, router).with_graceful_shutdown(async move {
                let _ = shutdown_rx.await;
            });
            let _ = server.await;
        });
        Ok(RunningHost {
            addr,
            state,
            started_at: None,
            shutdown_tx: Some(shutdown_tx),
            task,
        })
    }
}

pub struct RunningHost {
    pub addr: SocketAddr,
    pub state: Arc<HostState>,
    started_at: Option<u64>,
    shutdown_tx: Option<oneshot::Sender<()>>,
    task: tokio::task::JoinHandle<()>,
}

impl RunningHost {
    pub fn port(&self) -> u16 {
        self.addr.port()
    }

    pub fn mark_started(&mut self) -> &mut Self {
        self.started_at = Some(now_millis());
        self
    }

    pub async fn stop(mut self) {
        if let Some(tx) = self.shutdown_tx.take() {
            let _ = tx.send(());
        }
        let _ = self.task.await;
    }
}

fn router_for(state: Arc<HostState>) -> Router {
    Router::new()
        .route("/api/remote.mux", any(mux_handler))
        .fallback(any(http_handler))
        .with_state(state)
}

async fn http_handler(
    State(state): State<Arc<HostState>>,
    method: Method,
    uri: Uri,
    headers: HeaderMap,
    body: Bytes,
) -> Response {
    if !state.authorized(&uri, &headers) {
        return json_response(
            StatusCode::UNAUTHORIZED,
            json!({"error": "unauthorized"}).to_string(),
        );
    }
    let path = uri.path();
    let payload = if method == Method::POST {
        String::from_utf8_lossy(&body).to_string()
    } else {
        String::new()
    };
    let status_and_body = match path {
        "/" | "" => (StatusCode::OK, state.launch_info()),
        "/api/health" => (StatusCode::OK, state.health_json()),
        "/api/session/list" => (StatusCode::OK, state.sessions.list_json()),
        "/api/session/create" => (StatusCode::OK, state.sessions.create_json(&payload)),
        "/api/session/send" => (StatusCode::OK, state.sessions.send_json(&payload)),
        other => (
            StatusCode::NOT_FOUND,
            json!({"error": "unknown endpoint", "path": other}).to_string(),
        ),
    };
    json_response(status_and_body.0, status_and_body.1)
}

async fn mux_handler(
    State(state): State<Arc<HostState>>,
    ws: WebSocketUpgrade,
    uri: Uri,
    headers: HeaderMap,
) -> Response {
    if !state.authorized(&uri, &headers) {
        return json_response(
            StatusCode::UNAUTHORIZED,
            json!({"error": "unauthorized"}).to_string(),
        );
    }
    ws.on_upgrade(move |socket| handle_mux_socket(socket, state))
}

async fn handle_mux_socket(socket: WebSocket, state: Arc<HostState>) {
    let (mut sender, mut receiver) = socket.split();
    while let Some(message) = receiver.next().await {
        let frame = match message {
            Ok(Message::Text(text)) => text,
            Ok(Message::Close(_)) => break,
            Ok(_) => continue,
            Err(_) => break,
        };
        let parsed: Value = match serde_json::from_str(&frame) {
            Ok(value) => value,
            Err(_) => continue,
        };
        let kind = parsed.get("type").and_then(Value::as_str).unwrap_or("");
        let stream_id = match parsed.get("streamId").and_then(Value::as_str) {
            Some(value) => value.to_string(),
            None => continue,
        };
        match kind {
            "open" => {
                let endpoint = parsed.get("endpoint").and_then(Value::as_str).unwrap_or("");
                if endpoint == "$events" {
                    let ready = json!({
                        "type": "item",
                        "streamId": stream_id,
                        "value": {
                            "type": "ready",
                            "clientId": state.client_id,
                            "host": {"home": state.home},
                        },
                    });
                    if sender
                        .send(Message::Text(ready.to_string().into()))
                        .await
                        .is_err()
                    {
                        break;
                    }
                } else {
                    let error = json!({
                        "type": "error",
                        "streamId": stream_id,
                        "error": {
                            "code": "unsupported",
                            "message": format!("endpoint not available on the port engine: {endpoint}"),
                        },
                    });
                    if sender
                        .send(Message::Text(error.to_string().into()))
                        .await
                        .is_err()
                    {
                        break;
                    }
                    let end = json!({"type": "end", "streamId": stream_id});
                    if sender
                        .send(Message::Text(end.to_string().into()))
                        .await
                        .is_err()
                    {
                        break;
                    }
                }
            }
            "cancel" | "end" | "item" => {}
            _ => {}
        }
    }
}

fn json_response(status: StatusCode, body: String) -> Response {
    let mut response = (status, body).into_response();
    response.headers_mut().insert(
        header::CONTENT_TYPE,
        HeaderValue::from_static("application/json"),
    );
    response.headers_mut().insert(
        header::ACCESS_CONTROL_ALLOW_ORIGIN,
        HeaderValue::from_static("null"),
    );
    response
}

fn uuid_like() -> String {
    use sha2::{Digest, Sha256};
    let seed = now_millis().to_be_bytes();
    let digest = Sha256::digest(seed);
    let mut hex = String::with_capacity(32);
    for byte in &digest[..16] {
        use std::fmt::Write as _;
        let _ = write!(hex, "{byte:02x}");
    }
    format!(
        "{}-{}-{}-{}-{}",
        &hex[0..8],
        &hex[8..12],
        &hex[12..16],
        &hex[16..20],
        &hex[20..32]
    )
}
