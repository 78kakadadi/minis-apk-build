use dsh_port_kernel::{
    now_millis, EngineWebHost, LinuxCompatEngine, RunningHost, SandboxRuntimeConfig,
};
use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;
use std::sync::{Mutex, OnceLock};
use tokio::runtime::Runtime;

const ERR_BAD_TOKEN: jint = -1;
const ERR_START_FAILED: jint = -2;
const ERR_NO_RUNTIME: jint = -3;

static RUNTIME: OnceLock<Option<Runtime>> = OnceLock::new();
static HOST: Mutex<Option<RunningHost>> = Mutex::new(None);
static ENGINE: Mutex<Option<LinuxCompatEngine>> = Mutex::new(None);

fn runtime() -> Option<&'static Runtime> {
    RUNTIME
        .get_or_init(|| {
            tokio::runtime::Builder::new_multi_thread()
                .enable_all()
                .worker_threads(2)
                .thread_name("dsh-rust-kernel")
                .build()
                .ok()
        })
        .as_ref()
}

fn lock_host() -> std::sync::MutexGuard<'static, Option<RunningHost>> {
    HOST.lock().unwrap_or_else(|error| error.into_inner())
}

fn lock_engine() -> std::sync::MutexGuard<'static, Option<LinuxCompatEngine>> {
    ENGINE.lock().unwrap_or_else(|error| error.into_inner())
}

fn new_java_string(env: &mut JNIEnv, text: &str) -> jstring {
    match env.new_string(text) {
        Ok(value) => value.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn read_java_string(env: &mut JNIEnv, value: &JString) -> Option<String> {
    env.get_string(value).ok().map(|text| text.into())
}

#[no_mangle]
pub extern "system" fn Java_io_github_ccch1mneyyy_dsh_1app_runtime_RustPortKernel_nativeStart(
    mut env: JNIEnv,
    _class: JClass,
    port: jint,
    token: JString,
) -> jint {
    let token = match read_java_string(&mut env, &token) {
        Some(text) => text,
        None => return ERR_BAD_TOKEN,
    };
    let runtime = match runtime() {
        Some(runtime) => runtime,
        None => return ERR_NO_RUNTIME,
    };
    let mut guard = lock_host();
    if let Some(existing) = guard.as_ref() {
        return existing.port() as jint;
    }
    let host = match runtime.block_on(EngineWebHost::new(port as u16, token).start()) {
        Ok(host) => host,
        Err(_) => return ERR_START_FAILED,
    };
    let bound = host.port() as jint;
    *guard = Some(host);
    bound
}

#[no_mangle]
pub extern "system" fn Java_io_github_ccch1mneyyy_dsh_1app_runtime_RustPortKernel_nativeStop(
    _env: JNIEnv,
    _class: JClass,
) {
    let host = lock_host().take();
    if let (Some(host), Some(runtime)) = (host, runtime()) {
        runtime.block_on(host.stop());
    }
}

#[no_mangle]
pub extern "system" fn Java_io_github_ccch1mneyyy_dsh_1app_runtime_RustPortKernel_nativeHealth(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let payload = match lock_host().as_ref() {
        Some(host) => host.state.health_json(),
        None => "{\"status\":\"stopped\"}".to_string(),
    };
    new_java_string(&mut env, &payload)
}

#[no_mangle]
pub extern "system" fn Java_io_github_ccch1mneyyy_dsh_1app_runtime_RustPortKernel_nativeInvoke(
    mut env: JNIEnv,
    _class: JClass,
    method: JString,
    params: JString,
) -> jstring {
    let method = match read_java_string(&mut env, &method) {
        Some(text) => text,
        None => return std::ptr::null_mut(),
    };
    let params = read_java_string(&mut env, &params).unwrap_or_default();
    let mut guard = lock_engine();
    if guard.is_none() {
        *guard = Some(LinuxCompatEngine::new(
            SandboxRuntimeConfig::default(),
            Box::new(now_millis),
        ));
    }
    let payload = match guard.as_mut() {
        Some(engine) => match engine.invoke(&method, &params) {
            Ok(body) => body,
            Err(error) => serde_error(error.code, &error.message),
        },
        None => serde_error("DSH-E-4015", "engine unavailable"),
    };
    new_java_string(&mut env, &payload)
}

#[no_mangle]
pub extern "system" fn Java_io_github_ccch1mneyyy_dsh_1app_runtime_RustPortKernel_nativeVersion(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    new_java_string(&mut env, env!("CARGO_PKG_VERSION"))
}

fn serde_error(code: &str, message: &str) -> String {
    let escaped = message.replace('\\', "\\\\").replace('"', "\\\"");
    format!("{{\"ok\":false,\"error\":\"{code}\",\"message\":\"{escaped}\"}}")
}
