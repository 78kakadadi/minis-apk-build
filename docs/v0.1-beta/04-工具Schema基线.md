# 04 · 工具 Schema 基线

| 项 | 值 |
|---|---|
| 文档版本 | v0.1-beta |
| 对应 App 版本 | v0.1-beta（第一版 · 规格冻结版） |
| 生成日期 | 2026-12-31 |
| 资料状态 | DSH 原版工具 schema 字段与调用/返回格式为 `TBD-004`、`TBD-005`，本文件定义内部基线，不声称等同原版 |

---

## 1. 工具 schema 结构

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| `name` | String | 是 | 正则 `^[a-z][a-z0-9_-]{0,63}$`；全局唯一；MCP 工具使用 `mcp:<server>:<tool>` 前缀（总长 ≤ 64） | 工具标识 |
| `title` | String | 是 | 1–64 字符 | 展示名 |
| `description` | String | 是 | 1–1024 字符 | 模型与用户可见说明 |
| `inputSchema` | JsonSchema | 是 | `type=object`；`properties` 不超过 64 个；嵌套深度 ≤ 4 | 参数结构 |
| `outputSchema` | JsonSchema | 否 | 同上 | 结果结构（不阻塞调用） |
| `risk` | enum | 是 | `SAFE` / `CONFIRM` / `DANGER` | 风险分级，决定是否二次确认 |
| `experimental` | Boolean | 否 | 默认 `false` | 实验功能须在 UI 显著标注 |
| `source` | enum | 是 | `LOCAL` / `MCP` / `PLUGIN` / `PORT` | 来源 |

### 1.1 JSON Schema 子集

内部 `JsonSchema` 仅支持以下关键字，避免不同模型服务商/工具实现差异：

| 关键字 | 支持 | 约束 |
|---|---|---|
| `type` | 是 | `object` / `string` / `number` / `integer` / `boolean` / `array` / `null` |
| `properties` | 是 | 仅 `type=object` |
| `required` | 是 | 仅 `type=object` |
| `items` | 是 | 仅 `type=array` |
| `enum` | 是 | 字符串枚举；最多 64 项 |
| `description` | 是 | ≤ 256 字符 |
| `additionalProperties` | 是 | 默认 `false` |
| `default` / `minimum` / `maximum` / `minLength` / `maxLength` / `pattern` | 否 | 需要时由工具执行器自行校验，不写入发给模型的 schema |

---

## 2. 调用与返回信封

### 2.1 工具调用（模型 → 宿主）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `callId` | String | 是 | 服务商返回的调用 ID；缺失时由宿主生成 ULID 并回填 |
| `name` | String | 是 | 工具名，必须在 `ToolRegistry` 中注册 |
| `argumentsJson` | String | 是 | 参数 JSON 文本；最大 64KB；超限拒绝 `DSH-E-1001` |
| `streamed` | Boolean | 否 | 参数是否为流式增量拼接 |

### 2.2 工具返回（宿主 → 模型）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `callId` | String | 是 | 与调用对应 |
| `name` | String | 是 | 工具名 |
| `contentJson` | String | 是 | 结果内容；纯文本包装为 `{"type":"text","text":"..."}`；最大 256KB，超限截断并在 `truncated=true` 标注，完整结果落盘引用 |
| `isError` | Boolean | 是 | 是否为错误结果 |
| `errorCode` | String | 否 | 失败时的内部错误码（`DSH-E-3xxx`） |
| `durationMs` | Long | 是 | 执行耗时 |
| `truncated` | Boolean | 否 | 默认 `false` |

### 2.3 流式调用事件顺序

`ToolCallStarted` → `ToolCallArgsDelta`（0..n）→ `ToolCallFinished` →（执行）→ `ToolResultPart` → 继续模型流式输出。取消时事件流以 `Stopped` 结束，不产生 `ToolResultPart` 之外的半截结果；已完成的工具结果保留在消息中。

---

## 3. 默认策略（基线值，可配置）

| 参数 | 默认值 | 上限 / 约束 | 说明 |
|---|---|---|---|
| 工具执行超时 `timeoutMs` | 60 000ms | 最大 120 000ms | `withTimeout(toolTimeoutMs)`；超时返回 `DSH-E-3002` |
| 重试次数 `maxAttempts` | 3 | 1–5 | 仅对可重试错误生效（网络、超时、5xx）；参数/权限/校验错误不重试 |
| 退避 `backoffBaseMs` | 1 000ms | — | 指数退避 1/2/4/8s + ±20% jitter |
| 退避上限 `backoffMaxMs` | 8 000ms | — | — |
| 熔断失败阈值 | 连续 5 次 | — | 同一工具在窗口内连续失败 5 次打开熔断 |
| 熔断打开时长 | 30 000ms | — | 打开期间直接返回 `DSH-E-3005` |
| 半开试探 | 1 次 | — | 成功则关闭，失败则重新计时 |
| 单会话并发工具调用 | 4 | 最大 8 | 超出排队 |
| 参数大小上限 | 64KB | 固定 | 超限拒绝 `DSH-E-1001` |
| 结果大小上限（内存） | 256KB | 固定 | 超限截断并落盘，`truncated=true` |

> 说明：上述默认值为本项目基线，DSH 原版是否定义默认值属 `TBD-005`；后续可整体调整并在版本变动总结中说明。

---

## 4. 风险分级与二次确认

| 风险级别 | 定义 | 示例 | 确认要求 |
|---|---|---|---|
| `SAFE` | 只读、无外部副作用、结果可复现 | 时间、系统信息、文件校验和（作用域内）、网络连通性探测 | 无需确认 |
| `CONFIRM` | 有副作用但可撤销/影响有限；读取隐私数据 | 读取剪贴板、读取作用域内文件、MCP 工具（默认） | 首次调用展示权限说明；会话内可按“本次会话允许”记住（默认不勾选） |
| `DANGER` | 删除/覆盖/发送/付费/不可逆操作；沙盒外写入 | 删除数据、发送消息/通知、修改外部系统 | **每次调用都必须二次确认**；弹窗写明影响与“不可恢复”，默认焦点“取消”，禁止“不再提示” |

MCP 工具映射规则：默认 `CONFIRM`；若服务端声明 `destructiveHint=true` 则提升为 `DANGER`；若声明 `readOnlyHint=true` 且服务器被用户标记为可信，可降为 `SAFE`（需在 UI 明示）。`ToolRisk` 由 `ToolSchema` 携带，`ToolExecutor` 在 `confirmRequired=true` 且确认未通过时返回 `Denied`，对应 `DSH-E-3003`。

---

## 5. LocalExecutor 白名单工具

本机执行器只暴露以下 Android 原生安全工具，不执行任意 shell，不提供通用命令执行入口：

| 工具名 | 功能 | 参数约束 | 风险 |
|---|---|---|---|
| `local.time_now` | 返回当前时间与时区 | 无 | SAFE |
| `local.system_info` | 返回设备型号、Android 版本、ABI、屏幕尺寸、语言、是否低内存设备 | 无；不返回 IMEI、序列号、Mac 等标识 | SAFE |
| `local.file_checksum` | 计算应用沙盒允许目录内文件的 SHA-256/MD5 | 仅限应用自有目录且必须经 `SandboxFs`/`LocalExecutor` 路径校验；单文件 ≤ 64MB | SAFE |
| `local.net_probe` | DNS 解析 + TCP 连接探测 | 仅允许 443/80 端口；单次 ≤ 10s；仅返回连通性与耗时；禁止任意 HTTP 内容请求 | SAFE |

白名单之外的能力一律不支持；UI 不得暗示支持 shell 或本机任意工具。本机执行器的扩展需在后续版本规格中更新并经评审，不得静默新增。

---

## 6. 注册、校验与执行流程

| 步骤 | 规则 |
|---|---|
| 注册 | 显式 `ToolRegistry.register(tool)`，禁止反射扫描；本地工具、MCP 工具、插件工具、移植版工具分别由各自适配器注册 |
| 名称冲突 | 后注册者拒绝并记录日志；MCP/插件前缀降低冲突概率 |
| 参数校验 | 先按 `inputSchema` 校验，再交给工具；校验失败返回 `DSH-E-1001`，不执行工具 |
| 危险确认 | `ToolExecutor` 在调用前发起确认事件；确认超时/拒绝返回 `DSH-E-3003` |
| 超时与取消 | `withTimeout` 包裹执行；取消传播到工具协程；迟到结果丢弃 |
| 重试 | 仅 `retriable=true` 的错误重试；每次重试重新检查熔断与取消 |
| 结果校验 | `contentJson` 大小检查；`outputSchema` 存在时做结构校验（失败仅标注，不改变 `isError`） |
| 审计 | 工具名、调用 ID、耗时、结果码写入日志；沙盒内工具调用另写沙盒审计 |

---

## 7. MCP 与插件工具适配

| 来源 | 名称规则 | 描述来源 | 风险映射 | 结果映射 |
|---|---|---|---|---|
| MCP | `mcp:<serverId>:<toolName>`（serverId 截断使总长 ≤ 64） | MCP `tools/list` 的 description | 依据 annotations，默认 `CONFIRM` | MCP `content` 转 `contentJson`，`isError` 透传；JSON-RPC 错误映射 `DSH-E-3007` |
| 插件 | `plugin:<pluginId>:<toolName>` | manifest/插件声明（TBD-015） | 由插件声明的风险等级限制，最低 `CONFIRM`，可被用户配置提升 | 待插件运行形态确定（TBD-015） |
| 移植版 | 通过沙盒 `invoke` 的 `tool.invoke` 能力调用 | 移植版 `capabilities()`/握手信息 | 宿主按工具名白名单二次校验 | 失败映射 `DSH-E-4xxx` |

---

## 8. FakeTool 规格（test-fixtures）

| 能力 | 说明 |
|---|---|
| 可配置返回值 | 返回预设 `contentJson`、`isError`、`errorCode` |
| 可注入延迟 | 按毫秒延迟，用于超时/取消测试 |
| 可注入失败序列 | 按调用次数定义失败类型（超时、异常、`DSH-E-3004`），用于重试与熔断测试 |
| 调用记录 | 记录入参、时间、取消状态，供断言 |
| 风险级别 | 可配置 `SAFE`/`CONFIRM`/`DANGER`，用于确认流程测试 |

---

## 9. 验收清单

1. schema 校验：非法名称、缺字段、超长描述、枚举超限均被拒绝并返回 `DSH-E-1001` 或 `DSH-E-3009`（插件场景）。
2. 调用信封：参数 >64KB 拒绝；结果 >256KB 截断并标注；`callId` 缺失时生成并回填。
3. 超时与重试：60s 超时返回 `DSH-E-3002`；可重试错误按 1/2/4s 退避；不可重试错误只尝试 1 次。
4. 熔断：连续 5 次失败后返回 `DSH-E-3005`；30s 后半开一次；成功恢复。
5. 危险确认：`DANGER` 每次确认；拒绝返回 `DSH-E-3003`；弹窗默认焦点取消。
6. 取消：打断时工具协程取消，迟到结果不写入会话。
7. 白名单：本机执行器不存在任意 shell 工具；非白名单工具调用不存在入口。
8. MCP/插件/移植版适配：名称前缀、风险映射、错误码映射符合第 7 节。

---

## 10. TBD

| ID | 内容 | 阻塞 |
|---|---|---|
| TBD-004 | DSH 原版工具 schema 字段、命名限制、注解 | 兼容映射 |
| TBD-005 | DSH 原版工具调用与返回信封、默认超时/重试语义 | 兼容映射 |
| TBD-013 | 各模型服务商工具调用格式差异与能力声明 | 多服务商支持 |
| TBD-015 | 插件工具的声明方式与运行形态 | 插件工具执行 |
