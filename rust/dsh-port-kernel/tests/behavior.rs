use dsh_port_kernel::*;
use std::collections::HashSet;
use std::fs;
use tempfile::tempdir;

#[test]
fn built_in_manifest_matches_pinned_digest() {
    let manifest = built_in_manifest();
    assert_eq!(manifest.port_name, PORT_NAME);
    assert_eq!(manifest.port_version, PORT_VERSION);
    assert_eq!(manifest.protocol_version, PORT_PROTOCOL_VERSION);
    assert_eq!(manifest.sha256(), PORT_MANIFEST_SHA256);
    assert!(verify_manifest(&manifest, PORT_MANIFEST_SHA256).is_ok());
}

#[test]
fn tampered_manifest_is_rejected() {
    let manifest = PortManifest {
        port_name: "tampered".into(),
        port_version: PORT_VERSION.into(),
        protocol_version: PORT_PROTOCOL_VERSION.into(),
    };
    let error = verify_manifest(&manifest, PORT_MANIFEST_SHA256).unwrap_err();
    assert_eq!(error.code, VERSION);
    let error = verify_manifest(&built_in_manifest(), "deadbeef").unwrap_err();
    assert_eq!(error.code, VERSION);
}

#[test]
fn protocol_compatibility_compares_major_versions() {
    assert!(is_compatible("1.2.0", "1.9.1"));
    assert!(!is_compatible("2.0.0", "1.0.0"));
    assert!(!is_compatible("x", "1.0.0"));
    assert_eq!(major("3.7"), 3);
    assert_eq!(major(""), -1);
    assert_eq!(major("x"), -1);
}

#[test]
fn capabilities_are_default_closed_and_revocable() {
    let mut registry = CapabilityRegistry::new();
    assert!(registry.snapshot().iter().all(|view| !view.granted));
    assert!(registry.grant("bogus.cap").is_err());

    registry.grant("session.read").unwrap();
    registry.grant("net.host:example.com").unwrap();
    assert!(registry.is_granted("session.read"));
    assert_eq!(
        registry.require_all(&["session.read", "net.host:example.com"]),
        Ok(())
    );
    assert_eq!(
        registry
            .require_all(&["session.read", "model.invoke"])
            .unwrap_err()
            .code,
        CAP_DENIED
    );

    registry.mark_used("session.read", 123);
    let snapshot = registry.snapshot();
    let view = snapshot
        .iter()
        .find(|v| v.capability == "session.read")
        .unwrap();
    assert!(view.granted);
    assert_eq!(view.last_used_at, Some(123));
    assert!(!view.description.is_empty());

    registry.revoke("session.read");
    assert!(!registry.is_granted("session.read"));

    registry.sync([
        "session.write".to_string(),
        "bogus.cap".to_string(),
        "net.host:a.com".to_string(),
    ]);
    assert!(registry.is_granted("session.write"));
    assert!(registry.is_granted("net.host:a.com"));
    assert!(!registry.is_granted("session.read"));

    assert!(is_known("net.host:api.example.com"));
    assert!(!is_known("net.host:"));
    assert!(!is_known("net.host:has space"));
    assert!(is_known("net.host:<host>"));
}

#[test]
fn fs_guard_blocks_traversal_and_absolute_paths() {
    let dir = tempdir().unwrap();
    let guard = SandboxFsGuard::new(dir.path());
    assert!(guard.resolve("").is_err());
    assert!(guard.resolve("../escape").is_err());
    assert!(guard.resolve("a/../../escape").is_err());
    assert!(guard.resolve("/etc/passwd").is_err());
    assert!(guard.resolve("bad\u{0000}name").is_err());
    assert!(guard.resolve("nested/file.txt").is_ok());

    let size = guard.write_text("nested/note.txt", "hello").unwrap();
    assert_eq!(size, 5);
    assert_eq!(guard.read_text("nested/note.txt").unwrap(), "hello");
    assert_eq!(guard.usage_bytes(), 5);
}

#[test]
fn binary_guard_rejects_elf_and_unexpected_shared_objects() {
    let dir = tempdir().unwrap();
    fs::write(dir.path().join("fake.elf"), [0x7F, b'E', b'L', b'F', 0, 0]).unwrap();
    fs::write(dir.path().join("libstranger.so"), [0u8; 8]).unwrap();
    fs::write(dir.path().join("note.txt"), "plain").unwrap();

    let violations = scan_directory(dir.path(), &HashSet::new());
    assert!(violations.iter().any(|v| v.starts_with("ELF:")));
    assert!(violations.iter().any(|v| v.starts_with("SO:")));
    assert!(violations.iter().any(|v| v.contains("fake.elf")));
    assert!(violations.iter().any(|v| v.contains("libstranger.so")));

    let error = assert_safe(dir.path(), &HashSet::new()).unwrap_err();
    assert_eq!(error.code, FORBIDDEN_BINARY);

    let mut whitelist = HashSet::new();
    whitelist.insert("libstranger.so".to_string());
    let scanned = scan_directory(dir.path(), &whitelist);
    assert!(scanned.iter().all(|v| !v.starts_with("SO:")));
    assert!(scanned.iter().any(|v| v.starts_with("ELF:")));

    assert!(is_elf(&dir.path().join("fake.elf")));
    assert!(!is_elf(&dir.path().join("note.txt")));
    assert!(!is_elf(&dir.path().join("missing")));
}

#[test]
fn audit_log_records_and_trims_old_entries() {
    let dir = tempdir().unwrap();
    let log = SandboxAuditLog::new(&dir.path().join("audit.jsonl"), 500);
    for index in 0..8 {
        log.record(
            "host",
            "session.read",
            &format!("target-{index}"),
            "OK",
            &format!("detail-{index}"),
            42,
        )
        .unwrap();
    }
    let lines = log.lines();
    assert!(!lines.is_empty());
    assert!(lines.len() < 8);
    let last: serde_json::Value = serde_json::from_str(lines.last().unwrap()).unwrap();
    assert_eq!(last["target"], "target-7");
    assert_eq!(last["caller"], "host");
    assert_eq!(last["resultCode"], "OK");
    assert_eq!(last["timestamp"], 42);
    assert_eq!(log.last(1).len(), 1);
    assert_eq!(log.last(0).len(), 0);
}

#[test]
fn forbidden_api_guard_blocks_linux_launch_and_unknown_methods() {
    let linux = reject_linux_binary_launch("proot -0 /bin/dsh --version").unwrap_err();
    assert_eq!(linux.code, LINUX_BINARY);
    assert!(reject_linux_binary_launch("echo safe").is_ok());
    let qemu = reject_linux_binary_launch("QEMU-aarch64 thing").unwrap_err();
    assert_eq!(qemu.code, LINUX_BINARY);

    let unknown = reject_unknown_method("exec", &["port.selftest"]).unwrap_err();
    assert_eq!(unknown.code, INVALID_REQUEST);

    let mut engine = LinuxCompatEngine::new(SandboxRuntimeConfig::default(), Box::new(|| 99));
    let invoke_err = engine.invoke("shell.exec", "{}").unwrap_err();
    assert_eq!(invoke_err.code, INVALID_REQUEST);
}

#[tokio::test]
async fn linux_compat_engine_selftest_and_stream() {
    let mut engine = LinuxCompatEngine::new(SandboxRuntimeConfig::default(), Box::new(|| 7));
    let raw = engine
        .invoke("port.selftest", r#"{"echo":"ping"}"#)
        .unwrap();
    let parsed: serde_json::Value = serde_json::from_str(&raw).unwrap();
    assert_eq!(parsed["echo"], "ping");
    assert_eq!(parsed["portVersion"], PORT_VERSION);
    assert_eq!(parsed["timestamp"], 7);
    assert_eq!(parsed["runtime"]["base"], "alpine");

    let mut chunks: Vec<String> = Vec::new();
    engine
        .stream("port.stream.echo", r#"{"echo":"hello world"}"#, |chunk| {
            chunks.push(chunk.to_string());
        })
        .await
        .unwrap();
    assert!(chunks.len() >= 2);
    let rebuilt: String = chunks
        .iter()
        .map(|chunk| {
            let value: serde_json::Value = serde_json::from_str(chunk).unwrap();
            value["text"].as_str().unwrap().to_string()
        })
        .collect();
    assert_eq!(rebuilt, "hello world");
    let seqs: Vec<u64> = chunks
        .iter()
        .map(|chunk| {
            let value: serde_json::Value = serde_json::from_str(chunk).unwrap();
            value["seq"].as_u64().unwrap()
        })
        .collect();
    assert_eq!(seqs, (0..chunks.len() as u64).collect::<Vec<_>>());

    let err = engine
        .stream("port.stream.other", "{}", |_| {})
        .await
        .unwrap_err();
    assert_eq!(err.code, INVALID_REQUEST);

    let invalid = engine.invoke("port.selftest", "not-json").unwrap_err();
    assert_eq!(invalid.code, INVALID_REQUEST);
}

#[tokio::test]
async fn selftest_exposes_runtime_caps() {
    let config = SandboxRuntimeConfig {
        memory_cap_bytes: 256,
        storage_cap_bytes: 512,
        ..SandboxRuntimeConfig::default()
    };
    let mut engine = LinuxCompatEngine::new(config, Box::new(|| 1));
    let parsed: serde_json::Value =
        serde_json::from_str(&engine.invoke("port.selftest", "{}").unwrap()).unwrap();
    assert_eq!(parsed["runtime"]["base"], "alpine");
    assert_eq!(parsed["runtime"]["memoryCapBytes"], 256);
    assert_eq!(parsed["runtime"]["storageCapBytes"], 512);
    assert_eq!(parsed["runtime"]["perWindowLimit"], 120);
    assert_eq!(parsed["runtime"]["dailyLimit"], 2000);
}

#[test]
fn per_window_limit_throws_rate_limit_and_recovers() {
    let config = SandboxRuntimeConfig {
        per_window_limit: 2,
        daily_limit: 100,
        ..SandboxRuntimeConfig::default()
    };
    let mut quota = SandboxQuota::new(config);
    quota.consume(1_000).unwrap();
    quota.consume(1_500).unwrap();
    let limited = quota.consume(2_000).unwrap_err();
    assert_eq!(limited.code, RATE_LIMIT);
    assert!(limited.retriable);
    assert_eq!(quota.window_used(2_000), 2);
    assert_eq!(quota.window_used(61_001), 1);
    quota.consume(61_001).unwrap();
    assert_eq!(quota.window_used(61_001), 2);
}

#[test]
fn daily_budget_throws_quota_and_resets_next_day() {
    let config = SandboxRuntimeConfig {
        per_window_limit: 10,
        daily_limit: 2,
        ..SandboxRuntimeConfig::default()
    };
    let mut quota = SandboxQuota::new(config);
    quota.consume(0).unwrap();
    quota.consume(1_000).unwrap();
    let exhausted = quota.consume(2_000).unwrap_err();
    assert_eq!(exhausted.code, QUOTA);
    quota.consume(DAY_MS + 1_000).unwrap();
    assert_eq!(quota.day_used(), 1);
}

#[test]
fn session_registry_create_list_send_roundtrip() {
    let registry = EngineSessionRegistry::new(Box::new(|| 42));
    let created = registry.create_json(r#"{"title":"移植验证"}"#);
    let created_value: serde_json::Value = serde_json::from_str(&created).unwrap();
    assert_eq!(created_value["ok"], true);
    assert_eq!(created_value["id"], "01J1");
    assert_eq!(created_value["title"], "移植验证");

    let list = registry.list_json();
    assert!(list.contains("移植验证"));
    let list_value: serde_json::Value = serde_json::from_str(&list).unwrap();
    assert_eq!(list_value["ok"], true);
    assert_eq!(list_value["sessions"][0]["createdAt"], 42);

    let sent: serde_json::Value =
        serde_json::from_str(&registry.send_json(r#"{"id":"01J1","text":"hello"}"#)).unwrap();
    assert_eq!(sent["accepted"], true);
    assert_eq!(sent["echo"], "hello");

    let missing: serde_json::Value =
        serde_json::from_str(&registry.send_json(r#"{"id":"missing","text":"x"}"#)).unwrap();
    assert_eq!(missing["ok"], false);
    assert_eq!(missing["error"], "session not found");

    let default_title: serde_json::Value =
        serde_json::from_str(&registry.create_json("{}")).unwrap();
    assert_eq!(default_title["title"], "新对话");
    assert_eq!(default_title["id"], "01J2");
    assert_eq!(registry.count(), 2);
}

async fn http_request(port: u16, request: &str) -> (u16, String, String) {
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    let mut stream = tokio::net::TcpStream::connect(("127.0.0.1", port))
        .await
        .unwrap();
    stream.write_all(request.as_bytes()).await.unwrap();
    let mut raw = Vec::new();
    stream.read_to_end(&mut raw).await.unwrap();
    let text = String::from_utf8_lossy(&raw).to_string();
    let (head, body) = text.split_once("\r\n\r\n").unwrap_or((text.as_str(), ""));
    let status = head
        .lines()
        .next()
        .and_then(|line| line.split_whitespace().nth(1))
        .and_then(|code| code.parse::<u16>().ok())
        .unwrap_or(0);
    (status, head.to_string(), body.to_string())
}

async fn get(port: u16, path: &str, token: &str) -> (u16, String, String) {
    let separator = if path.contains('?') { "&" } else { "?" };
    let request = format!(
        "GET {path}{separator}token={token} HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n"
    );
    http_request(port, &request).await
}

async fn post(port: u16, path: &str, body: &str, token: &str) -> (u16, String, String) {
    let request = format!(
        "POST {path} HTTP/1.1\r\nHost: 127.0.0.1\r\nAuthorization: Bearer {token}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
        body.len()
    );
    http_request(port, &request).await
}

#[tokio::test]
async fn webhost_health_and_auth() {
    let host = EngineWebHost::new(0, "test-token").start().await.unwrap();
    let port = host.port();

    let (status, _head, body) = get(port, "/api/health", "test-token").await;
    assert_eq!(status, 200);
    assert!(body.contains("\"status\":\"ok\""));
    assert!(body.contains("DSH Linux 版 Android 移植版"));
    assert!(body.contains("\"uptimeMs\":"));

    let (status, head, _) = get(port, "/api/health", "wrong").await;
    assert_eq!(status, 401);
    assert!(head.contains("access-control-allow-origin: null"));

    let (status, _, _) = post(port, "/api/session/list", "{}", "wrong").await;
    assert_eq!(status, 401);

    let (status, _, body) = get(port, "/", "test-token").await;
    assert_eq!(status, 200);
    assert!(body.contains("\"ok\":true"));
    assert!(body.contains("\"web\":\"dsh-compatible\""));

    let (status, _, body) = get(port, "/api/unknown", "test-token").await;
    assert_eq!(status, 404);
    assert!(body.contains("unknown endpoint"));

    host.stop().await;
}

#[tokio::test]
async fn webhost_session_roundtrip() {
    let host = EngineWebHost::new(0, "test-token").start().await.unwrap();
    let port = host.port();

    let (status, _, created) = post(
        port,
        "/api/session/create",
        r#"{"title":"移植验证"}"#,
        "test-token",
    )
    .await;
    assert_eq!(status, 200);
    assert!(created.contains("\"ok\":true"));
    let created_value: serde_json::Value = serde_json::from_str(&created).unwrap();
    let id = created_value["id"].as_str().unwrap().to_string();

    let (_, _, list) = post(port, "/api/session/list", "{}", "test-token").await;
    assert!(list.contains("移植验证"));

    let (status, _, sent) = post(
        port,
        "/api/session/send",
        &format!(r#"{{"id":"{id}","text":"hello"}}"#),
        "test-token",
    )
    .await;
    assert_eq!(status, 200);
    assert!(
        sent.contains("\"accepted\":true"),
        "send status={status} body={sent}"
    );

    let (_, _, missing) = post(
        port,
        "/api/session/send",
        r#"{"id":"missing","text":"x"}"#,
        "test-token",
    )
    .await;
    assert!(missing.contains("session not found"));

    host.stop().await;
}

#[tokio::test]
async fn webhost_mux_websocket() {
    use futures_util::{SinkExt, StreamExt};
    use tokio_tungstenite::tungstenite::Message;

    let host = EngineWebHost::new(0, "test-token").start().await.unwrap();
    let port = host.port();
    let url = format!("ws://127.0.0.1:{port}/api/remote.mux?token=test-token");
    let (mut socket, _) = tokio_tungstenite::connect_async(url).await.unwrap();

    socket
        .send(Message::Text(
            r#"{"type":"open","streamId":"s1","endpoint":"$events","payload":{"args":{}}}"#.into(),
        ))
        .await
        .unwrap();
    let first = socket.next().await.unwrap().unwrap();
    let first_text = match first {
        Message::Text(text) => text.to_string(),
        other => panic!("expected text frame, got {other:?}"),
    };
    let ready: serde_json::Value = serde_json::from_str(&first_text).unwrap();
    assert_eq!(ready["type"], "item");
    assert_eq!(ready["streamId"], "s1");
    assert_eq!(ready["value"]["type"], "ready");
    assert_eq!(ready["value"]["host"]["home"], DEFAULT_HOME);
    assert!(!ready["value"]["clientId"].as_str().unwrap().is_empty());

    socket
        .send(Message::Text(
            r#"{"type":"open","streamId":"s2","endpoint":"account/startSignIn","payload":{"args":{}}}"#.into(),
        ))
        .await
        .unwrap();
    let error_frame = socket.next().await.unwrap().unwrap();
    let error_text = match error_frame {
        Message::Text(text) => text.to_string(),
        other => panic!("expected text frame, got {other:?}"),
    };
    let error_value: serde_json::Value = serde_json::from_str(&error_text).unwrap();
    assert_eq!(error_value["type"], "error");
    assert_eq!(error_value["streamId"], "s2");
    assert_eq!(error_value["error"]["code"], "unsupported");
    assert!(error_value["error"]["message"]
        .as_str()
        .unwrap()
        .contains("account/startSignIn"));

    let end_frame = socket.next().await.unwrap().unwrap();
    let end_text = match end_frame {
        Message::Text(text) => text.to_string(),
        other => panic!("expected text frame, got {other:?}"),
    };
    let end_value: serde_json::Value = serde_json::from_str(&end_text).unwrap();
    assert_eq!(end_value["type"], "end");
    assert_eq!(end_value["streamId"], "s2");

    drop(socket);
    host.stop().await;
}

#[tokio::test]
async fn webhost_mux_rejects_bad_token() {
    let host = EngineWebHost::new(0, "test-token").start().await.unwrap();
    let port = host.port();
    let url = format!("ws://127.0.0.1:{port}/api/remote.mux?token=wrong");
    let result = tokio_tungstenite::connect_async(url).await;
    assert!(result.is_err());
    host.stop().await;
}
