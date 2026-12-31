# CODE_NOTES.md

文档版本：v0.1.1-ui-beta
对应 App 版本：v0.1.1-ui-beta
生成日期：2026-12-31

| 版本 | 文件路径 | 行号范围 | 符号名 | 功能说明 | 关联需求 |
|---|---|---|---|---|---|
| v0.1.1-beta | app/src/main/kotlin/com/dsh/android/app/DshApp.kt | 6-9 | com.dsh.android.app.DshApp | Hilt 应用入口，无 UI 的首个编码版宿主 | v0.1.1-beta 工程骨架 |
| v0.1.1-beta | app/src/main/kotlin/com/dsh/android/app/AppModule.kt | 26-73 | com.dsh.android.app.AppModule | Hilt 绑定 Redactor、Logger、CryptoBox、SecretStore、配置仓库、沙盒授权仓库与 SandboxClient | v0.1.1-beta 依赖注入 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Models.kt | 112-180 | com.dsh.android.core.StreamEvent | 流式事件密封接口与各事件数据类 | v0.1.1-beta 流式输出 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Models.kt | 79-110 | com.dsh.android.core.MessagePart | 消息分段模型（文本、思考、工具调用、工具结果、图片、错误） | v0.1.1-beta 消息模型 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/ErrorCodes.kt | 3-109 | com.dsh.android.core.ErrorCodes | 统一错误码分段 DSH-E-1xxx 至 5xxx 与可重试表 | v0.1.1-beta 错误模型 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/ErrorCodes.kt | 111-117 | com.dsh.android.core.AppErrors | 依据错误码构造带可重试标记的 AppError | v0.1.1-beta 错误模型 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Ulid.kt | 15-42 | com.dsh.android.core.Ulid | ULID 生成器（时间戳 10 字符加 80bit 随机） | v0.1.1-beta 标识生成 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/SessionEngine.kt | 67-290 | com.dsh.android.core.SessionReducer | 事件溯源纯函数归约器，重建会话与消息状态 | v0.1.1-beta 会话状态机 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/SessionEngine.kt | 292-308 | com.dsh.android.core.SessionStore | 会话存储抽象接口（观察、创建、追加事件、恢复、删除） | v0.1.1-beta 会话恢复 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/InMemorySessionStore.kt | 8-66 | com.dsh.android.core.InMemorySessionStore | 内存会话存储实现，用于单测与夹具 | v0.1.1-beta 会话恢复 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/AgentLoop.kt | 114-369 | com.dsh.android.core.DefaultAgentLoop | Agent 循环状态机：流式收集、工具执行、打断、插话与失败处理 | v0.1.1-beta AgentLoop |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/AgentLoop.kt | 82-110 | com.dsh.android.core.InterjectionQueue | 插话队列（无界 Channel，每步边界 drain） | v0.1.1-beta 插话 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Tools.kt | 153-226 | com.dsh.android.core.DefaultToolExecutor | 工具执行器：超时、重试退避、熔断与风险确认 | v0.1.1-beta 工具调用 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Tools.kt | 110-151 | com.dsh.android.core.DefaultCircuitBreaker | 工具熔断器（连续失败打开、半开试探、成功关闭） | v0.1.1-beta 工具调用 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Tools.kt | 232-270 | com.dsh.android.core.ObjectSchemaBuilder | JSON Schema DSL 构建器输出工具参数 schema | v0.1.1-beta 工具 Schema |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Streaming.kt | 10-45 | com.dsh.android.core.StreamAggregator | 50ms 窗口合并文本增量，避免逐 token 触发重组 | v0.1.1-beta 流式聚合 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Streaming.kt | 58-86 | com.dsh.android.core.DefaultReplayEngine | 事件重放引擎，支持速度倍率与注入延迟 | v0.1.1-beta 回放 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Contracts.kt | 109-131 | com.dsh.android.core.DshMapper | DSH 协议双向映射接口，字段映射待协议资料补齐 | v0.1.1-beta 兼容映射 |
| v0.1.1-beta | core/src/main/kotlin/com/dsh/android/core/Contracts.kt | 133-155 | com.dsh.android.core.TbdDshMapper | DSH 协议映射 TBD 占位实现，显式报告不可用 | v0.1.1-beta 兼容映射 |
| v0.1.1-beta | protocol/src/main/kotlin/com/dsh/android/protocol/WireProtocol.kt | 147-178 | com.dsh.android.protocol.DefaultStreamParser | SSE data 行累积与空行触发的流式事件解析 | v0.1.1-beta 流式解析 |
| v0.1.1-beta | protocol/src/main/kotlin/com/dsh/android/protocol/SseClient.kt | 43-138 | com.dsh.android.protocol.SseClient | SSE 客户端：retry 字段、Last-Event-ID、指数退避重连、取消 | v0.1.1-beta SSE 重连 |
| v0.1.1-beta | protocol/src/main/kotlin/com/dsh/android/protocol/ModelGatewayImpl.kt | 38-178 | com.dsh.android.protocol.OkHttpModelGateway | 基于 OkHttp 的模型流式网关，首包与空闲超时、错误映射 | v0.1.1-beta 模型流式 |
| v0.1.1-beta | protocol/src/main/kotlin/com/dsh/android/protocol/JsonRpc.kt | 6-12 | com.dsh.android.protocol.JsonRpcRequest | JSON-RPC 2.0 请求数据结构，供 MCP 客户端使用 | v0.1.1-beta MCP 客户端 |
| v0.1.1-beta | mcp/src/main/kotlin/com/dsh/android/mcp/McpClient.kt | 55-303 | com.dsh.android.mcp.McpHttpClient | MCP HTTP/SSE 客户端：initialize、tools/list、tools/call、取消、超时与会话头 | v0.1.1-beta MCP 客户端 |
| v0.1.1-beta | mcp/src/main/kotlin/com/dsh/android/mcp/McpClient.kt | 305-351 | com.dsh.android.mcp.McpSession | MCP 会话封装，会话失效后自动重连并重建 | v0.1.1-beta MCP 客户端 |
| v0.1.1-beta | security/src/main/kotlin/com/dsh/android/security/KeystoreCryptoBox.kt | 14-80 | com.dsh.android.security.KeystoreCryptoBox | Android Keystore AES-256-GCM 加解密与随机 IV 前置 | v0.1.1-beta 凭据安全 |
| v0.1.1-beta | security/src/main/kotlin/com/dsh/android/security/SecretStoreImpl.kt | 9-75 | com.dsh.android.security.SecretStoreImpl | 凭据别名存取、掩码、删除密文与密钥 | v0.1.1-beta 凭据安全 |
| v0.1.1-beta | security/src/main/kotlin/com/dsh/android/security/RedactorImpl.kt | 5-49 | com.dsh.android.security.RedactorImpl | 日志与分享脱敏器：正则、敏感字段白名单、额外密钥掩码 | v0.1.1-beta 日志脱敏 |
| v0.1.1-beta | security/src/main/kotlin/com/dsh/android/security/DefaultLogger.kt | 87-127 | com.dsh.android.security.DefaultLogger | 结构化脱敏日志，内存环形缓冲与导出 | v0.1.1-beta 日志 |
| v0.1.1-beta | security/src/main/kotlin/com/dsh/android/security/DefaultLogger.kt | 15-76 | com.dsh.android.security.FileLogSink | JSONL 日志文件轮转（3 文件上限） | v0.1.1-beta 日志 |
| v0.1.1-beta | data/src/main/kotlin/com/dsh/android/data/DshDatabase.kt | 117-137 | com.dsh.android.data.DshDatabase | Room 数据库（sessions、messages、session_events、api_keys_meta），WAL 与 schema 导出 | v0.1.1-beta 持久化 |
| v0.1.1-beta | data/src/main/kotlin/com/dsh/android/data/RoomSessionStore.kt | 26-171 | com.dsh.android.data.RoomSessionStore | Room 会话存储：追加事件后重建会话与消息快照 | v0.1.1-beta 会话恢复 |
| v0.1.1-beta | data/src/main/kotlin/com/dsh/android/data/SettingsRepositoryImpl.kt | 65-79 | com.dsh.android.data.SettingsRepositoryImpl | DataStore Proto 设置读写、脱敏导出与导入 | v0.1.1-beta 配置 |
| v0.1.1-beta | data/src/main/kotlin/com/dsh/android/data/SettingsRepositoryImpl.kt | 81-97 | com.dsh.android.data.SandboxGrantRepositoryImpl | 沙盒能力授权持久化于设置 Proto 的 repeated 字段 | v0.1.1-beta 沙盒能力 |
| v0.1.1-beta | data/src/main/kotlin/com/dsh/android/data/LargeMessageStore.kt | 12-40 | com.dsh.android.data.LargeMessageStore | 超过 64KB 的消息正文落盘并记录 sha256 | v0.1.1-beta 大字段存储 |
| v0.1.1-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/SandboxModels.kt | 18-26 | com.dsh.android.sandbox.SandboxRequest | AIDL 沙盒请求数据结构（taskId、方法、参数、能力、截止时间） | v0.1.1-beta 沙盒接口 |
| v0.1.1-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/internal/SandboxCore.kt | 224-245 | com.dsh.android.sandbox.internal.SandboxPackageLoader | 移植版清单摘要校验与协议主版本兼容判断 | v0.1.1-beta 沙盒装载校验 |
| v0.1.1-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/internal/SandboxCore.kt | 115-158 | com.dsh.android.sandbox.internal.CapabilityRegistry | 沙盒能力注册表：默认关闭、逐项授权、运行期校验 | v0.1.1-beta 沙盒能力 |
| v0.1.1-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/internal/SandboxCore.kt | 385-453 | com.dsh.android.sandbox.internal.LinuxCompatEngine | 移植版最小引擎：port.selftest 与 port.stream.echo | v0.1.1-beta 移植版最小闭环 |
| v0.1.1-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/internal/SandboxCore.kt | 325-363 | com.dsh.android.sandbox.internal.BinaryGuard | 沙盒目录 ELF 魔数与非白名单 so 扫描拒绝 | v0.1.1-beta 反绕过 |
| v0.1.1-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/internal/SandboxCore.kt | 273-323 | com.dsh.android.sandbox.internal.SandboxAuditLog | 环形 JSONL 沙盒审计日志，超限裁剪旧记录 | v0.1.1-beta 沙盒审计 |
| v0.1.1-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/SandboxService.kt | 29-311 | com.dsh.android.sandbox.SandboxService | :sandbox 独立进程 Service：握手、调用、流式、能力、统计、关闭 | v0.1.1-beta 沙盒最小闭环 |
| v0.1.1-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/SandboxClient.kt | 30-290 | com.dsh.android.sandbox.SandboxClient | 宿主侧沙盒客户端：绑定、握手、授权、调用、流式、取消、重绑与禁用态 | v0.1.1-beta 沙盒最小闭环 |
| v0.1.1-beta | test-fixtures/src/main/kotlin/com/dsh/android/fixtures/ScriptedModel.kt | 30-76 | com.dsh.android.fixtures.ScriptedModel | 可脚本化假模型，支持延迟、失败与异常注入 | v0.1.1-beta 测试夹具 |
| v0.1.1-beta | test-fixtures/src/main/kotlin/com/dsh/android/fixtures/ScriptedModel.kt | 78-95 | com.dsh.android.fixtures.FakeTool | 可配置返回与调用记录的假工具 | v0.1.1-beta 测试夹具 |
| v0.1.1-ui-beta | ui/src/main/kotlin/com/dsh/android/ui/theme/DshSkin.kt | 3-11 | com.dsh.android.ui.theme.DshSkin | 三套皮肤枚举与旧版结构标记 | v0.1.1-ui-beta 三皮肤 |
| v0.1.1-ui-beta | ui/src/main/kotlin/com/dsh/android/ui/theme/DshPalette.kt | 3-16 | com.dsh.android.ui.theme.DshPalette | 皮肤调色板数据结构 | v0.1.1-ui-beta 三皮肤 |
| v0.1.1-ui-beta | ui/src/main/kotlin/com/dsh/android/ui/theme/DshTokens.kt | 3-36 | com.dsh.android.ui.theme.DshTokens | 由生成 token 读取三皮肤的调色板、圆角与结构标记 | v0.1.1-ui-beta 三皮肤 |
| v0.1.1-ui-beta | app/src/main/kotlin/com/dsh/android/app/MainActivity.kt | 11-27 | com.dsh.android.app.MainActivity | Compose 入口 Activity，挂载 DshApp | v0.1.1-ui-beta 安卓版首个页面 |
| v0.1.1-ui-beta | ui/src/main/kotlin/com/dsh/android/ui/DshApp.kt | 18-63 | com.dsh.android.ui.DshApp | 根 Composable：返回栈导航、皮肤状态与三页面切换 | v0.1.1-ui-beta 安卓版首个页面 |
| v0.1.1-ui-beta | ui/src/main/kotlin/com/dsh/android/ui/theme/DshTheme.kt | 16-41 | com.dsh.android.ui.theme.DshTheme | 按皮肤提供配色与 MaterialTheme 包装 | v0.1.1-ui-beta 三皮肤 |
| v0.1.1-ui-beta | ui/src/main/kotlin/com/dsh/android/ui/screen/ChatScreen.kt | 31-146 | com.dsh.android.ui.screen.ChatScreen | DSH Go 形态聊天页：胶囊顶栏、消息、交付/改动文件卡、输入条 | v0.1.1-ui-beta DSH Go 形态 |
| v0.1.1-ui-beta | ui/src/main/kotlin/com/dsh/android/ui/screen/SessionsScreen.kt | 30-129 | com.dsh.android.ui.screen.SessionsScreen | 对话列表：品牌头、新对话、搜索、筛选、分组列表、底部主机与设置 | v0.1.1-ui-beta DSH Go 形态 |
| v0.1.1-ui-beta | ui/src/main/kotlin/com/dsh/android/ui/screen/SettingsScreen.kt | 29-87 | com.dsh.android.ui.screen.SettingsScreen | 设置页：三皮肤切换与分组入口 | v0.1.1-ui-beta DSH Go 形态 |
| v0.1.1-ui-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/host/EngineWebHost.kt | 9-74 | com.dsh.android.sandbox.host.EngineWebHost | DSH Go 内嵌引擎 HTTP 宿主：token 鉴权、/api/health 与会话端点最小闭环 | v0.1.1-ui-beta 引擎替换 |
| v0.1.1-ui-beta | sandbox/src/main/kotlin/com/dsh/android/sandbox/host/EngineSessionRegistry.kt | 5-68 | com.dsh.android.sandbox.host.EngineSessionRegistry | 引擎侧会话注册表：创建、列表、发送接受 | v0.1.1-ui-beta 引擎替换 |
| v0.1.1-ui-beta | app/src/main/kotlin/com/dsh/android/app/StartupWarmup.kt | 20-44 | com.dsh.android.app.StartupWarmup | 启动预热：并行预热设置与引擎、首帧与冷启动耗时计时 | v0.1.1-ui-beta 秒加载 |
