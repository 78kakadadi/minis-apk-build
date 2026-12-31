# dsh-go-port

把 **DSH Linux 版 Android 移植内核**装进 **DSH Go**：fork 上游（`ccch1mneyyy/dsh-go`，AGPL-3.0），
保留其 Flutter 界面与全部功能，只把内置的 Node/DSH 运行时替换为本仓库的 Kotlin 引擎（`engine-port/`）。

## 目录

| 路径 | 内容 |
|---|---|
| `engine-port/` | 可直接拷进上游工程的 Kotlin 引擎模块（HTTP 宿主 + 会话注册表 + 协议常量） |
| `docs/engine-port-spec.md` | 端点规格、与上游接缝、秒加载策略、合规说明 |
| `.github/workflows/build-apk.yml` | CI：构建引擎 AAR/独立引擎 APK，并在可联网时尝试构建上游 fork 的 arm64 APK |

## 集成三步

1. 把 `engine-port/` 拷到上游工程的 `app/android/engine-port/`，在 `settings.gradle.kts` 里 `include(":engine-port")`，
   并在 `app/android/app/build.gradle.kts` 增加 `implementation(project(":engine-port"))`。
2. 在 `DshProcess` / `DshFlutterEngine` 中，把启动 `dsh web --host 127.0.0.1 --port 3080` 的分支改为启动
   `engine-port` 的 `EngineWebHost`（端口 3080、token 仍由宿主生成）。
3. 按 `packages/dsh_client` 的调用面补齐 `/api/*` 与 `/api/remote.mux`（WebSocket 多路复用）。

## 构建

```bash
cd engine-port && ./gradlew :engine-port:assembleRelease
```

CI 见 `.github/workflows/build-apk.yml`，产物为 Actions artifact（引擎 AAR、引擎 APK、fork arm64 APK）。
