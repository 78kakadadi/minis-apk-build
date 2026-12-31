# 13 · 引擎替换方案：把 DSH Linux 版 Android 移植内核装进 DSH Go（fork 方案）

## 1. 产品形态修正

交付形态从「自研外壳 + 自研移植内核」修正为：**fork DSH Go（AGPL-3.0），只替换其中的 DSH 引擎**——Flutter UI、插件面板、蜂巢、酒馆等全部保留，内部运行的引擎由上游 Node/DSH 运行时换成本项目的 **DSH Linux 版 Android 移植内核（Kotlin，路径 A）**。此前自研 Compose 外壳停止扩展，仅保留作为对照稿。

## 2. DSH Go 的引擎接缝（源自源码事实）

| 接缝 | 事实 | 替换点 |
|---|---|---|
| 启动 | Android 宿主以 `dsh web --host 127.0.0.1 --port 3080 --no-open` 启动引擎（PRoot/direct/tawcroot 三种方式，见 `app/android/.../runtime/`） | 该启动方式改为拉起本项目的 `:sandbox` 进程内 `EngineWebHost`，监听同一 `127.0.0.1:3080` |
| 鉴权 | 启动链接 `http://127.0.0.1:3080/?token=...`，token 由宿主生成 | `EngineWebHost` 校验 query `?token=` 与 `Authorization: Bearer`，同一 token 约定 |
| RPC | `packages/dsh_client`：`POST /api/<endpoint>`（JSON envelope） | `EngineWebHost` 逐步实现同名端点 |
| 流式 | `/api/remote.mux` WebSocket（多路复用，一帧一 JSON） | 第二阶段实现 WebSocket mux |
| 文件 | `GET /api/file?path=` | 第三阶段实现，受 `SandboxFsGuard` 约束 |
| 扩展桥 | `runtime/bridge/dsh-go-bridge`：`/dsh-go/v1/*` | 保留原桥（Node）或移植为 Kotlin 端点；先保留 |
| 健康等待 | 宿主等待 3080 端口可连 + token 可用 | `GET /api/health` 返回引擎身份与运行时上限 |

## 3. 已落地（本仓库）

- `sandbox: host/EngineWebHost`（NanoHTTPD，仅监听 127.0.0.1，token 鉴权）：`GET /`、`GET /api/health`、`POST /api/session/list`、`POST /api/session/create`、`POST /api/session/send` 最小闭环；未实现端点返回结构化 404。
- `host/EngineSessionRegistry`：会话注册表（创建/列表/发送接受）。
- 单测：`EngineWebHostTest`（健康/鉴权/会话回路），与既有 `SandboxCoreTest`、`SandboxQuotaTest` 共 15 个全绿。

## 4. 后续阶段（fork 侧补丁清单）

1. fork `ccch1mneyyy/dsh-Go` → 改名（名称/Logo/吉祥物不在 AGPL 授权内，见其 `ASSETS.md`，必须换名换素材），保留 `LICENSE` 与第三方声明。
2. 删除 `runtime/` 的 PRoot/tawcroot/Node 打包；`DshProcess` 改为绑定本引擎服务（同 APK 内 `:sandbox` 进程或独立宿主 App）。
3. 按 `packages/dsh_client` 的调用面逐步补齐 `/api/*` 端点与 `remote.mux`；用 dsh-go 的 Dart 侧单测做兼容验证。
4. Flutter 构建回归：`tooling/build-apk.sh`（无本机 runtime 依赖后 APK 体积显著下降）。

## 5. 合规与标注

- AGPL-3.0：对 fork 的修改必须以同许可证公开源码；保留上游版权与 `THIRD_PARTY_NOTICES.md`。
- 品牌：不得使用 DSH Go 名称、Logo、吉祥物（Deepy/鲸娘）；对外名称采用自有名称（占位 `DSH Port`，待定稿）。
- 引擎标注：兼容实现（非官方移植）；未获 DeepSeek Harness 规范前，端点兼容性按"推导实现、逐项验证"推进，全部登记 TBD。

## 6. 风险

- `/api/*` 端点数量大、行为细节多：以 dsh_client 源码 + 抓包为准逐个对齐，未对齐项在 UI 上表现为对应功能不可用（不冒充）。
- Flutter fork 构建在本环境尚未执行（工具链较重）；先以 Kotlin 引擎单测与 fork 补丁清单推进，Flutter 构建在 CI 或本地完成。


## 7. 素材与秒加载（用户决定，ADR-111 / ADR-112）

- 素材沿用原版 DSH Go：代码按 AGPL-3.0 使用并保留上游 LICENSE 与第三方声明；其 `ASSETS.md` 声明名称、Logo 与吉祥物不在授权范围内，公开分发前由项目所有者自行评估与承担。
- 秒加载：取消 PRoot Ubuntu 解压（首启不再解包约 1 GB rootfs），改由 Kotlin 引擎直接启动；宿主并行预热设置与引擎握手，记录首帧与冷启动耗时；release 构建启用 R8 + 资源压缩，APK 体积 11 MB → 1.1 MB。
