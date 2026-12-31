# 05 · MCP 边界

| 项 | 值 |
|---|---|
| 文档版本 | v0.1-beta |
| 对应 App 版本 | v0.1-beta（第一版 · 规格冻结版） |
| 生成日期 | 2026-12-31 |
| 资料状态 | MCP 规范版本号、Streamable HTTP 要求、resources/prompts 范围尚未确认（`TBD-014`）；本文件定义基线边界 |

---

## 1. 支持范围

| 能力 | 支持 | 归属版本 | 说明 |
|---|---|---|---|
| MCP over HTTP + SSE（POST `/message` + SSE 响应通道） | 是（优先） | 生态扩展版 | JSON-RPC 2.0；宿主原生 OkHttp + okhttp-sse 实现，不使用 WebView |
| MCP Streamable HTTP（单端点） | 待定 | 若规范要求则生态扩展版补齐 | 依 `TBD-014` 决定 |
| `initialize` / `notifications/initialized` | 是 | 生态扩展版 | 协商协议版本、serverInfo、capabilities |
| `tools/list` / `tools/call` | 是 | 生态扩展版 | 工具列表与调用 |
| `notifications/cancelled` | 是 | 生态扩展版 | 请求超时/用户取消时发送 |
| `notifications/tools/list_changed` 等通知 | 是（忽略未识别通知并记日志） | 生态扩展版 | 刷新工具列表 |
| `ping` | 是 | 生态扩展版 | 健康检查 |
| MCP `resources/*`、`prompts/*` | 否（本基线不纳入） | 未排期 | 如后续需要，另行规格评审并更新本文件 |
| MCP `sampling/*`、`roots/*`、`elicitation/*` | 否 | 未排期 | 不实现 |
| MCP OAuth 授权 | 否（基线仅无认证/Bearer/自定义 Header） | 未排期 | 认证方式见第 4 节 |
| stdio 传输（本机） | 否 | 不承诺 | 本机不执行 stdio 进程；仅远程 SSH 桥接 |
| stdio 远程桥接 | 是（实验） | 生态扩展版 | 通过 SSH 在远程主机执行并读取 stdout；UI 明确标注“实验” |

> 依据第 13.4 节：MCP HTTP/SSE 采用 JSON-RPC 2.0，POST `/message` + SSE 响应通道，`Mcp-Session-Id` 头，实现 `initialize` / `tools/list` / `tools/call` / `notifications/*`，请求 id 使用 ULID。本基线与此一致。

---

## 2. 配置模型

| 字段 | 类型 | 必填 | 约束 / 默认 | 说明 |
|---|---|---|---|---|
| `id` | String（ULID） | 是 | 唯一 | 服务器 ID |
| `name` | String | 是 | 1–40 字符 | 展示名 |
| `type` | enum | 是 | `HTTP` / `SSE` / `STDIO` | `STDIO` 仅允许远程桥接；本机选择即提示不支持 |
| `url` | String | 是 | 仅 `https://`；`http://` 仅允许用户显式配置的本地回环例外（默认 Network Security Config 禁止明文） | 服务器地址 |
| `authType` | enum | 是 | `NONE` / `BEARER` / `HEADER` | 认证方式 |
| `headerName` | String | 否 | 仅 `HEADER` 时必填；长度 ≤ 64；禁止 `Host`、`Content-Length` 等保留头 | 自定义头名 |
| `secretAlias` | String | 否 | 非 `NONE` 时必填 | 凭据只存 Keystore alias，DB 存 alias |
| `timeoutMs` | Long | 是 | 默认 30 000ms；范围 5 000–120 000ms | 单请求超时（`tools/call` 可单独放宽到 120s） |
| `enabled` | Boolean | 是 | 默认 `true` | 禁用后列表置灰、不发起调用 |
| `trusted` | Boolean | 否 | 默认 `false` | 仅影响工具风险降级（见文档 04 第 4 节），不自动授权 |

---

## 3. 会话生命周期与传输

| 阶段 | 行为 | 失败处理 |
|---|---|---|
| 建立 | 打开 SSE 通道；`POST /message` 发送 `initialize`（含 `protocolVersion`、`clientInfo`、`capabilities`） | 连接失败 `DSH-E-3006`；超时 `DSH-E-3008` |
| 初始化 | 服务端返回 `Mcp-Session-Id`；宿主保存会话 ID 并发送 `notifications/initialized` | 协议错误 `DSH-E-3007` |
| 发现 | `tools/list`，缓存工具列表与 schema（刷新时机：连接建立、`tools/list_changed`、用户手动刷新） | 失败保留旧缓存并提示 |
| 调用 | `tools/call`（携带 `Mcp-Session-Id`）；流式响应经 SSE 回传；请求 id 为 ULID | 超时发送 `notifications/cancelled` 并返回 `DSH-E-3008` |
| 断线重连 | 指数退避 1/2/4/8s 上限 30s；重连后重建 session（若服务端返回会话失效）并重新 `initialize`；最多 3 次连续失败后置为错误态 | 重连失败 `DSH-E-3006` |
| 关闭 | 关闭 SSE、取消在途请求、发送 `notifications/cancelled` | 忽略关闭异常 |
| 禁用 | 取消在途请求、关闭通道、保留配置与缓存 | — |

SSE 解析规则：支持 `event:`、`data:`、`id:`、`retry:` 字段；多行 `data:` 拼接；忽略空行与心跳注释行；单条事件大小上限 2MB；`Last-Event-ID` 仅在服务端支持时携带。

---

## 4. 认证与安全

| 项 | 规则 |
|---|---|
| 凭据存储 | Bearer token 或 Header 值存入 `SecretStore`，DB 只存 alias；界面只显示掩码 |
| 传输 | 默认仅 HTTPS；Network Security Config `cleartextTrafficPermitted=false`；本地回环例外需用户显式配置并标注风险 |
| 日志 | 请求头中的认证值、URL query 中的敏感参数经 `Redactor` 脱敏；不记录工具参数全文（默认仅记录长度与哈希） |
| 工具风险 | MCP 工具默认 `CONFIRM`；`destructiveHint=true` 升为 `DANGER`；用户可在详情页查看/切换启用状态 |
| 工具白名单 | 每个 MCP 工具可单独启用/停用；停用后不出现在模型可用工具列表中 |
| 审计 | 调用时间、serverId、方法、耗时、结果码写入日志；不记录明文凭据 |
| stdio | 本机不支持；远程桥接标记“实验”，首次启用需风险确认弹窗 |

---

## 5. 工具命名与映射

| 项 | 规则 |
|---|---|
| 工具名 | `mcp:<serverId 前 8 位>:<toolName>`，总长 ≤ 64；冲突时拒绝注册并日志记录 |
| 描述 | 取 MCP `description`，超长截断至 1024 字符并保留完整版在详情页 |
| 输入 schema | MCP `inputSchema` 转为内部 `JsonSchema` 子集；不支持的关键字剥离并在详情页提示 |
| 结果 | MCP `content` 数组转为 `contentJson`；`isError` 透传；结构化内容保留 JSON |
| 错误映射 | JSON-RPC 解析错误 `-32700`、非法请求 `-32600`、方法不存在 `-32601`、参数错误 `-32602` → `DSH-E-3007`；服务端错误 `-32000..-32099` → `DSH-E-3007` 并保留原码；HTTP 连接失败 → `DSH-E-3006`；超时 → `DSH-E-3008` |

---

## 6. UI 规格对应

| 页面/组件 | 要求 |
|---|---|
| MCP 管理页 | 列表行 88：名称、类型标签、状态胶囊、工具数、最后测试时间；添加入口 |
| 详情页 | 基本信息卡、测试连接分步结果、工具列表（名称/描述/权限/启用开关）、日志卡 |
| 表单 | 名称、类型分段（HTTP/SSE/stdio）、URL、认证（无/Bearer/Header）、超时、启用 |
| stdio 警告 | 选择 `STDIO` 时表单下方显示警告横幅：“stdio 需远程桥接，本机不支持” |
| 状态 | 测试失败显示错误码可复制；已禁用置灰；删除/禁用危险弹窗；空/加载/离线横幅 |
| 双皮肤 | 同一结构，按文档 08 与 `design/tokens.json` 渲染 |

---

## 7. 验收标准

1. 模拟 MCP 服务器完成 `initialize` → `tools/list` → `tools/call` → 结果展示全链路。
2. 会话头 `Mcp-Session-Id` 在后续请求中携带；会话失效时能重建并重新初始化。
3. `tools/call` 超时/取消时发送 `notifications/cancelled`，UI 显示 `DSH-E-3008` 且不残留加载态。
4. 断线后自动重连（1/2/4s 退避），超过 3 次失败显示错误与重试。
5. 认证凭据只存 Keystore；日志与诊断导出中不出现明文 token/Header 值。
6. stdio 在本机不可用且有明确 UI 文案；不会尝试启动本机 stdio 进程。
7. JSON-RPC 各类错误码正确映射并可在 UI 复制。
8. 工具默认 `CONFIRM`；`destructiveHint` 升级为 `DANGER` 并每次确认。
9. 禁用服务器后不再发起请求；重新启用后可恢复。
10. 不支持项（resources/prompts/sampling/roots/elicitation/OAuth）在文档与 UI 中不误导。

---

## 8. TBD

| ID | 内容 | 影响 |
|---|---|---|
| TBD-014 | MCP 规范版本、Streamable HTTP 是否必需、`initialize` 字段与版本协商细节 | 传输与协议字段最终形态 |
| TBD-017 | MCP 是否需要 OAuth 认证 | 认证方式扩展 |
| TBD-020 | DSH 与 MCP 的集成约定（若有） | 工具来源与命名 |
