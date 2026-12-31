# engine-port · DSH Go 内嵌引擎（DSH Linux 版 Android 移植内核）

## 作用

在 DSH Go 的 Android 宿主里，用本模块替换上游 Node/DSH 运行时：本模块在 `127.0.0.1:3080` 起一个
HTTP 服务，沿用上游的 token 鉴权与 `/api/*` 路由约定，使 Flutter 侧 `packages/dsh_client` 无需改动即可连上。

## 端点

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/` | 启动信息（引擎名、版本、协议版本） |
| GET | `/api/health` | 健康检查与运行时上限 |
| POST | `/api/session/list` | 会话列表 |
| POST | `/api/session/create` | 新建会话（`{"title":"..."}`） |
| POST | `/api/session/send` | 发送消息（`{"id":"...","text":"..."}`） |

鉴权：`?token=` 或 `Authorization: Bearer <token>`；未授权返回 401。未实现的端点返回结构化 404，不冒充。

## 与上游的接缝

- 上游启动命令为 `dsh web --host 127.0.0.1 --port 3080 --no-open`（PRoot/direct/tawcroot 三种方式）。
- 替换方式：宿主改为启动本引擎服务（独立 `:sandbox` 进程），保持端口与 token 约定不变。
- 上游扩展桥 `/dsh-go/v1/*` 与 `packages/dsh_client` 的其余域 API 需按调用面逐个补齐。

## 秒加载

去掉 PRoot Ubuntu 解压（首启不再需要解包约 1 GB rootfs）后，冷启动只做：进程启动 → 端口就绪 → 首帧。
配合 R8 full mode、Baseline Profile 与并行预热（设置读取、引擎握手并行），首帧目标 ≤ 1s，远程模式冷启动 ≤ 2s。

## 合规

上游 DSH Go 核心为 AGPL-3.0，fork 与分发须保留其 `LICENSE` 与第三方声明；其 `ASSETS.md` 声明名称、Logo 与
吉祥物不在 AGPL 授权范围内，是否沿用这些素材由项目所有者承担风险并自行决定。
