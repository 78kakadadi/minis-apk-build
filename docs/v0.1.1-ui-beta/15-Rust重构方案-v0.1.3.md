# 15-Rust 重构方案（v0.1.3）

## 目标（用户约束）

- 用 Rust 重构：内核层 + 逻辑层
- UI 界面不变：Flutter 渲染层原样保留（Flutter 的控件/动画/主题无法用 Rust 逐像素复刻，UI 不变=不让 Flutter UI 变）
- 功能不减少：全部现有功能保留

## 分层边界

| 层 | 语言 | 策略 |
|---|---|---|
| Flutter UI（lib/ui，1079 文件） | Dart/Flutter | **不动**（保证 UI 100% 不变） |
| 状态/业务逻辑（lib/state） | Dart → Rust | flutter_rust_bridge 逐模块迁移，UI 调用面不变 |
| Android 原生 runtime（89 个 .kt） | Kotlin → Rust | Rust 实现 + JNI，保留对外 MethodChannel 契约 |
| 沙盒内核/引擎宿主 | Kotlin → Rust | ✅ 本次完成（dsh-port-kernel crate） |
| DSH 原版内核（Node） | Node | 不改（用户既有约束） |

## 本次完成：阶段 1 — Rust 沙盒内核 `rust/dsh-port-kernel`

- 1:1 对齐 Kotlin `sandbox` + `integration/engine-port` 行为：
  - 错误码 DSH-E-4001..4015（含 retriable 集合）
  - SandboxProtocol 常量、PortManifest canonical+sha256 校验（pinned digest 一致）
  - CapabilityRegistry / Capabilities（固定能力 + net.host:* 通配校验）
  - SandboxQuota（60s 窗口 120 次 / 日 2000 次，窗口与日重置语义）
  - SandboxFsGuard（拒绝绝对路径/空/..溢出/NUL）
  - SandboxAuditLog（jsonl 追加 + 超限裁剪最旧行）
  - BinaryGuard（ELF 魔数扫描、.so 白名单）、ForbiddenApiGuard（proot/qemu/termux/dsh-go/dsh 拦截）
  - LinuxCompatEngine（invoke 自检、stream 3 分片回显、配额消耗）
  - EngineSessionRegistry（list/create/send 往返）
  - EngineWebHost：axum 托管 `127.0.0.1:3080`，双鉴权（?token= / Bearer），
    `/`、`/api/health`、`/api/session/list|create|send`、404、CORS:null；
    `/api/remote.mux` WebSocket：`$events` → ready 帧；未知端点 → error(unsupported)+end
- 自检：`cargo test` 17/17 通过；`cargo clippy --all-targets -- -D warnings` 0 警告；`cargo fmt --check` 通过
- 自检中修过的错：is_known/DEFAULT_HOME 未导出、clippy manual_contains、div_ceil、fmt

## 后续阶段（待续）

1. 阶段 2：Android 原生层（RuntimeController/DshProcess/RuntimeInstaller 等）Rust 化 + JNI 桥
2. 阶段 3：flutter_rust_bridge 接入 Rust 逻辑到 Flutter，保持 lib/ui 调用面

## 阶段 2 首块：Android JNI 桥（✅ 已完成）

- crate `rust/dsh-port-kernel-android`（cdylib，jni 0.21），交叉编译到 `aarch64-linux-android`
- 导出 JNI（类 `io.github.ccch1mneyyy.dsh_app.runtime.RustPortKernel`）：
  - `nativeStart(port, token) -> Int`（返回实际绑定端口，0 可自动分配）
  - `nativeStop()`
  - `nativeHealth() -> String`
  - `nativeInvoke(method, params) -> String`（沙盒自检/流式回显配额链）
  - `nativeVersion() -> String`
- 产物：`libdsh_port_kernel_android.so`（AArch64、ELF64、856KB，5 个 JNI 符号已导出）
- 构建脚本：`tools/build_rust_android.sh`（fmt + clippy -D warnings + test + NDK 交叉编译）
- 自查修复：clippy `needless_borrow`（serde_error 传参）

## 阶段 2 接入 APK 实测（✅ 已通过，Redroid Android 14）

- 接入方式：`tools/inject_rust_kernel.py` 拷 `RustPortKernel.kt` + `libdsh_port_kernel_android.so` 进 jniLibs，并在 `RuntimePlugin.onAttachedToEngine` 打探针日志
- **实测抓到的真 bug**：`UnsatisfiedLinkError` —— 包名 `dsh_app` 含下划线，JNI 符号必须转义为 `dsh_1app`（原导出 `dsh_app` 找不到）；已全部修正并重新导出验证
- 修复后设备日志：
  - `dsh-rust: kernel version=0.1.3`
  - `dsh-rust: selftest={"echo":"","portName":"…移植版…","runtime":{"base":"alpine","dailyLimit":2000,"memoryCapBytes":536870912,"perWindowLimit":120,"storageCapBytes":1073741824},…}`
  - `dsh-rust: host port=34113 health={"engine":"…","status":"ok","uptimeMs":0}`（Rust axum WebHost 在手机上真实启动并响应）
- APK 内含 `lib/arm64-v8a/libdsh_port_kernel_android.so`（856 KB）
