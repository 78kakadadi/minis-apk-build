# 03 · DSH Core 接口清单

| 项 | 值 |
|---|---|
| 文档版本 | v0.1-beta |
| 对应 App 版本 | v0.1-beta（第一版 · 规格冻结版） |
| 生成日期 | 2026-12-31 |
| 性质 | **规格草案**：仅声明接口、数据结构与状态机，无函数体，不构成实现代码；实际 Kotlin 实现在首个编码版落地 |

---

## 1. 约定

| 项 | 约定 |
|---|---|
| 语言 | Kotlin，协程 + `Flow`，`kotlinx.serialization` |
| 标识 | `SessionId`、`MessageId`、`ToolCallId`、`TaskId` 为字符串值类；ID 生成使用 ULID |
| 时间 | epoch 毫秒（Long）；耗时毫秒（Long） |
| 错误 | 统一 `AppError(code, message, retriable, details)`；码段见第 4 节 |
| 异步 | 接口默认 `suspend` 或返回 `Flow`；取消必须传播；禁止 `GlobalScope` |
| 数据约束 | 跨进程（沙盒）参数只允许纯数据（JSON / 基础 Parcelable），禁止 `File`、`Uri`、`Intent` |
| 未知协议 | 所有与 DSH 原版对应的字段由 `DshMapper` 映射；映射细节 TBD |

---

## 2. 领域模型（规格草案）

### 2.1 会话与消息

```kotlin
@JvmInline value class SessionId(val value: String)
@JvmInline value class MessageId(val value: String)
@JvmInline value class ToolCallId(val value: String)

@Serializable
data class Session(
    val id: SessionId,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val modelRef: String?,
    val status: SessionStatus,
    val pinned: Boolean
)

enum class SessionStatus { ACTIVE, ARCHIVED, ERROR }

enum class Role { USER, ASSISTANT, SYSTEM, TOOL }

enum class MessageStatus { SENDING, STREAMING, DELIVERED, STOPPED, FAILED }

@Serializable
data class Message(
    val id: MessageId,
    val sessionId: SessionId,
    val role: Role,
    val parts: List<MessagePart>,
    val createdAt: Long,
    val status: MessageStatus,
    val error: AppError? = null
)

@Serializable
sealed interface MessagePart {
    @Serializable data class Text(val text: String) : MessagePart
    @Serializable data class Thinking(val text: String, val durationMs: Long? = null) : MessagePart
    @Serializable data class ToolCall(
        val callId: ToolCallId,
        val name: String,
        val argumentsJson: String,
        val status: ToolCallStatus
    ) : MessagePart
    @Serializable data class ToolResult(
        val callId: ToolCallId,
        val name: String,
        val contentJson: String,
        val isError: Boolean,
        val errorCode: String? = null,
        val durationMs: Long? = null
    ) : MessagePart
    @Serializable data class Image(val uri: String, val mime: String) : MessagePart
    @Serializable data class Error(val code: String, val message: String, val retriable: Boolean) : MessagePart
}

enum class ToolCallStatus { PENDING, RUNNING, SUCCEEDED, FAILED, CANCELLED }
```

### 2.2 流式事件

```kotlin
@Serializable
sealed interface StreamEvent {
    val messageId: MessageId

    @Serializable data class Started(override val messageId: MessageId) : StreamEvent
    @Serializable data class TextDelta(override val messageId: MessageId, val text: String) : StreamEvent
    @Serializable data class ThinkingDelta(override val messageId: MessageId, val text: String) : StreamEvent
    @Serializable data class ToolCallStarted(
        override val messageId: MessageId,
        val callId: ToolCallId,
        val name: String
    ) : StreamEvent
    @Serializable data class ToolCallArgsDelta(
        override val messageId: MessageId,
        val callId: ToolCallId,
        val fragment: String
    ) : StreamEvent
    @Serializable data class ToolCallFinished(
        override val messageId: MessageId,
        val callId: ToolCallId
    ) : StreamEvent
    @Serializable data class ToolResultPart(
        override val messageId: MessageId,
        val callId: ToolCallId,
        val name: String,
        val contentJson: String,
        val isError: Boolean,
        val errorCode: String? = null,
        val durationMs: Long? = null
    ) : StreamEvent
    @Serializable data class Usage(
        override val messageId: MessageId,
        val promptTokens: Long?,
        val completionTokens: Long?
    ) : StreamEvent
    @Serializable data class Completed(
        override val messageId: MessageId,
        val stopReason: String
    ) : StreamEvent
    @Serializable data class Stopped(
        override val messageId: MessageId,
        val reason: String
    ) : StreamEvent
    @Serializable data class Failed(
        override val messageId: MessageId,
        val error: AppError
    ) : StreamEvent
}
```

### 2.3 会话事件（事件溯源）

```kotlin
@Serializable
data class SessionEvent(
    val seq: Long,
    val sessionId: SessionId,
    val type: SessionEventType,
    val payloadJson: String,
    val timestamp: Long
)

enum class SessionEventType {
    SESSION_CREATED,
    SESSION_RENAMED,
    SESSION_PINNED,
    MODEL_CHANGED,
    USER_MESSAGE,
    INTERJECTION,
    ASSISTANT_STARTED,
    ASSISTANT_DELTA,
    ASSISTANT_COMPLETED,
    TOOL_CALL_STARTED,
    TOOL_CALL_ARGS_DELTA,
    TOOL_CALL_FINISHED,
    TOOL_RESULT,
    INTERRUPTED,
    FAILED,
    REPLAY_MARKER
}

data class SessionState(
    val session: Session,
    val messages: List<Message>,
    val nextSeq: Long,
    val lastError: AppError? = null
)
```

### 2.4 配置、服务商与能力

```kotlin
@Serializable
data class ProviderProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val authType: AuthType,
    val models: List<ModelInfo>,
    val capabilities: ModelCapabilities
)

enum class AuthType { NONE, BEARER, API_KEY_HEADER, OAUTH }

@Serializable
data class ModelInfo(
    val id: String,
    val displayName: String,
    val capabilities: ModelCapabilities? = null
)

@Serializable
data class ModelCapabilities(
    val stream: Boolean,
    val tools: Boolean,
    val vision: Boolean,
    val contextWindowTokens: Long?,
    val maxOutputTokens: Long?
)
```

### 2.5 错误模型

```kotlin
@Serializable
data class AppError(
    val code: String,
    val message: String,
    val retriable: Boolean,
    val details: Map<String, String> = emptyMap()
)
```

### 2.6 工具、诊断与启动

```kotlin
@Serializable
data class ToolSchema(
    val name: String,
    val title: String,
    val description: String,
    val inputSchema: JsonSchema,
    val outputSchema: JsonSchema? = null,
    val risk: ToolRisk = ToolRisk.SAFE
)

enum class ToolRisk { SAFE, CONFIRM, DANGER }

@Serializable
data class JsonSchema(
    val type: String,
    val properties: Map<String, JsonSchema> = emptyMap(),
    val required: List<String> = emptyList(),
    val items: JsonSchema? = null,
    val enumValues: List<String> = emptyList(),
    val description: String? = null,
    val additionalProperties: Boolean = false
)

@Serializable
data class DiagnosticEvent(
    val kind: String,
    val timestamp: Long,
    val fields: Map<String, String> = emptyMap()
)

data class StartupMark(
    val name: String,
    val startOffsetMs: Long,
    val durationMs: Long?,
    val status: String,
    val detail: String? = null
)

sealed interface StartupState {
    data object ConfigCheck : StartupState
    data class RemoteProbe(val host: String) : StartupState
    data class HealthCheck(val target: String) : StartupState
    data class LocalInit(val step: String, val done: Int, val total: Int) : StartupState
    data class Fallback(val reason: AppError) : StartupState
    data object Ready : StartupState
    data class Diagnostic(val error: AppError) : StartupState
}

sealed interface LocalInitStep { EXTRACT, RUNTIME_PREPARE, ENGINE_START, HEALTH_CHECK, PLUGIN_LOAD }
```

---

## 3. 核心接口（签名草案，无实现体）

### 3.1 AgentLoop 与会话

```kotlin
interface AgentLoop {
    fun start(sessionId: SessionId, input: LoopInput): Flow<StreamEvent>
    suspend fun interrupt(sessionId: SessionId)
    suspend fun interject(sessionId: SessionId, interjection: Interjection): Boolean
}

sealed interface LoopInput {
    data class UserMessage(val text: String, val attachments: List<String> = emptyList()) : LoopInput
    data class RetryLast(val messageId: MessageId) : LoopInput
    data class Resume(val fromSeq: Long) : LoopInput
}

data class Interjection(val text: String, val atStep: Int?)

sealed interface LoopState {
    data object Idle : LoopState
    data class Preparing(val sessionId: SessionId) : LoopState
    data class ModelStreaming(val messageId: MessageId) : LoopState
    data class ToolRunning(val callId: ToolCallId, val name: String) : LoopState
    data class DrainingInterjections(val count: Int) : LoopState
    data class Completed(val messageId: MessageId) : LoopState
    data class Stopped(val messageId: MessageId) : LoopState
    data class Failed(val error: AppError) : LoopState
}

interface SessionReducer {
    fun reduce(state: SessionState, event: SessionEvent): SessionState
}

interface SessionStore {
    fun observeSessions(): Flow<List<Session>>
    fun observeMessages(sessionId: SessionId): Flow<List<Message>>
    suspend fun getSession(sessionId: SessionId): Session?
    suspend fun createSession(title: String, modelRef: String?): Session
    suspend fun append(event: SessionEvent): Long
    suspend fun loadEvents(sessionId: SessionId): List<SessionEvent>
    suspend fun deleteSession(sessionId: SessionId)
}

interface SessionRepository {
    fun observeSessions(query: String, filter: SessionFilter): Flow<List<Session>>
    suspend fun rename(sessionId: SessionId, title: String): Result<Unit>
    suspend fun setPinned(sessionId: SessionId, pinned: Boolean)
    suspend fun delete(sessionId: SessionId)
    suspend fun export(sessionId: SessionId, format: ExportFormat): Result<ByteArray>
    suspend fun import(bytes: ByteArray): Result<Session>
}
```

### 3.2 流式与协议

```kotlin
interface StreamParser {
    fun parseLine(line: String): List<StreamEvent>
    fun reset()
}

interface StreamAggregator {
    fun aggregate(upstream: Flow<StreamEvent>, windowMs: Long = 50L): Flow<StreamEvent>
}

interface ModelGateway {
    fun stream(request: ModelRequest): Flow<StreamEvent>
    suspend fun testProvider(profile: ProviderProfile, secretAlias: String): Flow<TestStep>
}

data class ModelRequest(
    val sessionId: SessionId,
    val messageId: MessageId,
    val profileId: String,
    val modelId: String,
    val messages: List<Message>,
    val tools: List<ToolSchema>,
    val stream: Boolean = true
)

data class TestStep(val name: String, val status: TestStepStatus, val durationMs: Long?, val errorCode: String? = null)

enum class TestStepStatus { PENDING, RUNNING, DONE, FAILED }

interface SseClient {
    fun connect(request: SseRequest): Flow<SseFrame>
}

data class SseRequest(val url: String, val headers: Map<String, String>, val lastEventId: String?)

sealed interface SseFrame {
    data class Event(val id: String?, val type: String?, val data: String) : SseFrame
    data class Retry(val millis: Long) : SseFrame
    data object Closed : SseFrame
}
```

### 3.3 工具

```kotlin
interface Tool {
    val schema: ToolSchema
    suspend fun execute(call: ToolCall, context: ToolContext): ToolResult
}

data class ToolCall(val id: ToolCallId, val name: String, val argumentsJson: String)

data class ToolResult(
    val callId: ToolCallId,
    val contentJson: String,
    val isError: Boolean,
    val errorCode: String? = null,
    val durationMs: Long
)

data class ToolContext(
    val sessionId: SessionId,
    val messageId: MessageId,
    val cancelling: Boolean
)

interface ToolRegistry {
    fun register(tool: Tool)
    fun lookup(name: String): Tool?
    fun list(): List<ToolSchema>
}

interface ToolExecutor {
    suspend fun execute(call: ToolCall, policy: ToolPolicy): ToolOutcome
}

data class ToolPolicy(
    val timeoutMs: Long = 60_000L,
    val maxAttempts: Int = 3,
    val backoffBaseMs: Long = 1_000L,
    val backoffMaxMs: Long = 8_000L,
    val confirmRequired: Boolean = false
)

sealed interface ToolOutcome {
    data class Success(val result: ToolResult) : ToolOutcome
    data class Failure(val error: AppError, val attempts: Int) : ToolOutcome
    data object Denied : ToolOutcome
}

interface RetryPolicy {
    fun nextDelayMs(attempt: Int): Long?
}

interface CircuitBreaker {
    fun allow(): Boolean
    fun recordSuccess()
    fun recordFailure()
}
```

### 3.4 凭据、配置与分享

```kotlin
interface CryptoBox {
    fun encrypt(plain: ByteArray, alias: String): ByteArray
    fun decrypt(cipher: ByteArray, alias: String): ByteArray
    fun deleteKey(alias: String)
    fun keyExists(alias: String): Boolean
}

interface SecretStore {
    suspend fun put(alias: String, secret: String): Result<Unit>
    suspend fun resolve(alias: String): Result<String>
    suspend fun delete(alias: String): Result<Unit>
    suspend fun listAliases(): List<String>
    fun mask(secret: String): String
}

interface ConfigRepository {
    fun observeSettings(): Flow<Settings>
    suspend fun update(transform: (Settings) -> Settings)
    suspend fun exportRedacted(): String
    suspend fun import(json: String): Result<Unit>
}

data class Settings(
    val skin: String = "material3",
    val dynamicColor: Boolean = true,
    val reducedTransparency: Boolean = false,
    val logLevel: String = "INFO",
    val startupMode: String = "REMOTE_FIRST",
    val localEngineMode: String = "COMPAT",
    val engineNotificationEnabled: Boolean = true,
    val sandboxEnabled: Boolean = true
)
```

### 3.5 诊断、回放、执行器与健康检查

```kotlin
interface Logger {
    fun log(level: String, tag: String, message: String, fields: Map<String, String> = emptyMap())
    fun export(lines: Int, redacted: Boolean = true): String
}

interface Redactor {
    fun redact(text: String): String
}

interface StartupTrace {
    fun mark(name: String, status: String = "ok", detail: String? = null)
    fun snapshot(): List<StartupMark>
    fun reset()
}

interface ReplayEngine {
    fun replay(sessionId: SessionId, speed: Double): Flow<ReplayStep>
}

data class ReplayStep(val index: Int, val event: SessionEvent, val displayText: String?, val durationMs: Long)

interface RemoteExecutor {
    suspend fun testConnection(hostId: String): Flow<TestStep>
    suspend fun exec(hostId: String, command: String, timeoutMs: Long): ExecResult
}

data class ExecResult(val exitCode: Int, val stdout: String, val stderr: String, val durationMs: Long)

interface LocalExecutor {
    fun availableTools(): List<ToolSchema>
    suspend fun execute(name: String, argumentsJson: String): ToolResult
}

interface HealthChecker {
    suspend fun checkRemote(hostId: String): Flow<TestStep>
    suspend fun checkLocal(): Flow<TestStep>
}
```

### 3.6 兼容映射与启动编排

```kotlin
interface DshMapper {
    val protocolVersion: String
    fun sessionToDsh(session: Session): String
    fun sessionFromDsh(raw: String): Result<Session>
    fun messageToDsh(message: Message): String
    fun messageFromDsh(raw: String): Result<Message>
    fun eventToDsh(event: StreamEvent): String
    fun eventFromDsh(raw: String): Result<StreamEvent>
    fun toolSchemaToDsh(schema: ToolSchema): String
    fun toolSchemaFromDsh(raw: String): Result<ToolSchema>
    fun errorToDsh(error: AppError): String
    fun errorFromDsh(raw: String): Result<AppError>
}

interface StartupOrchestrator {
    val state: StateFlow<StartupState>
    fun start()
    suspend fun cancelLocalInit()
    suspend fun retry()
    fun routeDiagnostic(error: AppError)
}
```

### 3.7 沙盒客户端（宿主侧，详见文档 11）

```kotlin
interface SandboxClient {
    val state: StateFlow<SandboxState>
    val portInfo: StateFlow<SandboxInfo?>
    suspend fun bind(): Result<Unit>
    suspend fun unbind()
    suspend fun invoke(request: SandboxRequest): SandboxResult
    fun stream(request: SandboxRequest): Flow<SandboxChunk>
    suspend fun cancel(taskId: String)
    suspend fun capabilities(): List<CapabilityStatus>
    suspend fun grant(capability: String): Result<Unit>
    suspend fun revoke(capability: String): Result<Unit>
    suspend fun stats(): SandboxStats
    suspend fun shutdown(): Result<Unit>
}
```

---

## 4. 错误码分段（本项目内部定义）

> 以下编号为本项目内部规划，与 DSH 原版错误码的映射为 `TBD-006`；协议层透传的原版错误码保留原文并附加内部码。

### 4.1 DSH-E-1xxx 输入 / 配置 / 凭据

| 码 | 名称 | 可重试 | 说明 |
|---|---|---|---|
| DSH-E-1001 | `INPUT_INVALID` | 否 | 输入参数校验失败 |
| DSH-E-1002 | `CONFIG_INVALID` | 否 | 配置文件/设置非法 |
| DSH-E-1003 | `PROVIDER_NOT_FOUND` | 否 | 服务商未配置 |
| DSH-E-1004 | `MODEL_NOT_FOUND` | 否 | 模型不存在 |
| DSH-E-1005 | `API_KEY_MISSING` | 否 | 缺少 API Key 引用 |
| DSH-E-1006 | `CREDENTIAL_DECRYPT_FAILED` | 否 | Keystore 解密失败/密钥失效 |
| DSH-E-1007 | `KEYSTORE_UNAVAILABLE` | 是 | Keystore 暂不可用 |
| DSH-E-1008 | `IMPORT_FORMAT_INVALID` | 否 | 导入文件格式错误 |
| DSH-E-1009 | `IMPORT_VERSION_UNSUPPORTED` | 否 | 导入文件版本不支持 |
| DSH-E-1010 | `PERMISSION_DENIED` | 否 | 系统权限被拒 |

### 4.2 DSH-E-2xxx 模型 / 网络 / 流式

| 码 | 名称 | 可重试 | 说明 |
|---|---|---|---|
| DSH-E-2001 | `NETWORK_UNAVAILABLE` | 是 | 设备离线 |
| DSH-E-2002 | `DNS_ERROR` | 是 | DNS 解析失败 |
| DSH-E-2003 | `TCP_CONNECT_FAILED` | 是 | TCP 连接失败 |
| DSH-E-2004 | `TLS_ERROR` | 否 | TLS 握手/证书失败 |
| DSH-E-2005 | `HTTP_CLIENT_ERROR` | 否 | HTTP 4xx |
| DSH-E-2006 | `HTTP_SERVER_ERROR` | 是 | HTTP 5xx |
| DSH-E-2007 | `SSE_PARSE_ERROR` | 否 | SSE 数据解析失败 |
| DSH-E-2008 | `RATE_LIMITED` | 是 | 触发限流（429） |
| DSH-E-2009 | `CONTEXT_LENGTH_EXCEEDED` | 否 | 上下文超限 |
| DSH-E-2010 | `STREAM_INTERRUPTED` | 是 | 流式连接中断 |
| DSH-E-2011 | `STREAM_FIRST_TOKEN_TIMEOUT` | 是 | 首包超时 |
| DSH-E-2012 | `PROVIDER_AUTH_FAILED` | 否 | 服务商鉴权失败（401/403） |
| DSH-E-2013 | `RETRY_EXHAUSTED` | 否 | 重试耗尽 |
| DSH-E-2014 | `PROTOCOL_INCOMPATIBLE` | 否 | 协议版本不兼容 |
| DSH-E-2015 | `REMOTE_SSH_HANDSHAKE_FAILED` | 是 | SSH 握手失败 |
| DSH-E-2016 | `REMOTE_SSH_AUTH_FAILED` | 否 | SSH 认证失败 |
| DSH-E-2017 | `REMOTE_HOST_KEY_MISMATCH` | 否 | 主机指纹变更 |
| DSH-E-2018 | `REMOTE_HEALTH_CHECK_FAILED` | 是 | 远程健康检查失败 |
| DSH-E-2019 | `LOCAL_INIT_FAILED` | 是 | 本机首次初始化失败 |
| DSH-E-2020 | `REMOTE_EXEC_FAILED` | 是 | 远程命令执行失败 |
| DSH-E-2021 | `STREAM_RESUME_FAILED` | 是 | 断线后恢复未完成流失败 |

### 4.3 DSH-E-3xxx 工具 / MCP / 插件 / 连接器 / 分享

| 码 | 名称 | 可重试 | 说明 |
|---|---|---|---|
| DSH-E-3001 | `TOOL_NOT_FOUND` | 否 | 工具未注册 |
| DSH-E-3002 | `TOOL_TIMEOUT` | 是 | 工具执行超时 |
| DSH-E-3003 | `TOOL_DENIED` | 否 | 危险工具确认被拒/权限拒绝 |
| DSH-E-3004 | `TOOL_EXECUTION_FAILED` | 视情况 | 工具执行失败 |
| DSH-E-3005 | `TOOL_CIRCUIT_OPEN` | 是 | 熔断打开 |
| DSH-E-3006 | `MCP_UNAVAILABLE` | 是 | MCP 服务器不可用 |
| DSH-E-3007 | `MCP_PROTOCOL_ERROR` | 否 | JSON-RPC 协议错误 |
| DSH-E-3008 | `MCP_TIMEOUT` | 是 | MCP 请求超时 |
| DSH-E-3009 | `PLUGIN_MANIFEST_INVALID` | 否 | manifest 校验失败 |
| DSH-E-3010 | `PLUGIN_SIGNATURE_INVALID` | 否 | 签名/摘要校验失败 |
| DSH-E-3011 | `PLUGIN_PERMISSION_DENIED` | 否 | 插件权限被拒 |
| DSH-E-3012 | `PLUGIN_INCOMPATIBLE` | 否 | 插件与 App 版本不兼容 |
| DSH-E-3013 | `CONNECTOR_AUTH_FAILED` | 否 | 连接器授权失败 |
| DSH-E-3014 | `CONNECTOR_TOKEN_EXPIRED` | 是 | 连接器 token 过期/刷新失败 |
| DSH-E-3015 | `SHARE_INVALID` | 否 | 分享内容格式无效 |
| DSH-E-3016 | `SHARE_LINK_EXPIRED` | 否 | 分享已过期 |
| DSH-E-3017 | `SHARE_BAD_PASSWORD` | 否 | 分享密码错误 |
| DSH-E-3018 | `SHARE_VERSION_UNSUPPORTED` | 否 | 分享版本不兼容 |

### 4.4 DSH-E-4xxx 沙盒

| 码 | 名称 | 可重试 | 说明 |
|---|---|---|---|
| DSH-E-4001 | `E_SANDBOX_CAP_DENIED` | 否 | 能力未授权 |
| DSH-E-4002 | `E_SANDBOX_OOM` | 否 | 沙盒内存超限 |
| DSH-E-4003 | `E_SANDBOX_TIMEOUT` | 否 | 单次调用/单任务超时 |
| DSH-E-4004 | `E_SANDBOX_QUOTA` | 否 | 文件配额超限 |
| DSH-E-4005 | `E_SANDBOX_BUSY` | 是 | 并发任务已满 |
| DSH-E-4006 | `E_SANDBOX_RATE_LIMIT` | 是 | 出站请求限流 |
| DSH-E-4007 | `E_SANDBOX_VERSION` | 否 | 移植版/协议版本不兼容 |
| DSH-E-4008 | `E_SANDBOX_FORBIDDEN_BINARY` | 否 | 检测到 ELF/非白名单 so |
| DSH-E-4009 | `E_SANDBOX_LINUX_BINARY` | 否 | 检测到 proot/qemu/Termux 启动 DSH Linux 版二进制 |
| DSH-E-4010 | `E_SANDBOX_DISABLED` | 否 | 沙盒已关闭 |
| DSH-E-4011 | `E_SANDBOX_CRASHED` | 是 | 沙盒进程崩溃且重绑失败 |
| DSH-E-4012 | `E_SANDBOX_INVALID_REQUEST` | 否 | 请求体非法/超限 |
| DSH-E-4013 | `E_SANDBOX_DEAD` | 否 | 沙盒进程已死亡 |
| DSH-E-4014 | `E_SANDBOX_NETWORK_DENIED` | 否 | 未授权主机/直连被拒 |
| DSH-E-4015 | `E_SANDBOX_NOT_READY` | 是 | 未完成握手/装载 |

### 4.5 DSH-E-5xxx 存储 / 系统

| 码 | 名称 | 可重试 | 说明 |
|---|---|---|---|
| DSH-E-5001 | `DB_ERROR` | 是 | 数据库读写失败 |
| DSH-E-5002 | `FILE_IO_ERROR` | 是 | 文件读写失败 |
| DSH-E-5003 | `NOTIFICATION_PERMISSION_DENIED` | 否 | 通知权限被拒 |
| DSH-E-5004 | `FOREGROUND_SERVICE_FAILED` | 是 | 前台服务启动失败 |
| DSH-E-5005 | `UNKNOWN` | 否 | 未分类错误 |

---

## 5. 状态机

### 5.1 会话 / AgentLoop 状态

| 当前状态 | 触发 | 下一状态 | 副作用 |
|---|---|---|---|
| Idle | 用户发送消息 | Preparing | 追加 `USER_MESSAGE` 事件 |
| Preparing | 上下文构建完成 | ModelStreaming | 追加 `ASSISTANT_STARTED`；开始 SSE |
| ModelStreaming | 收到文本/思考增量 | ModelStreaming | 追加 `ASSISTANT_DELTA`，50ms 聚合上抛 |
| ModelStreaming | 收到完整工具调用 | ToolRunning | 追加 `TOOL_CALL_*` 事件 |
| ToolRunning | 工具返回 | ModelStreaming 或 Completed | 追加 `TOOL_RESULT`；工具失败按策略重试/熔断 |
| ModelStreaming | 流正常结束 | Completed | 追加 `ASSISTANT_COMPLETED` |
| 任意运行态 | 用户停止 | Stopped | `Job.cancel()`；追加 `INTERRUPTED`；保留已生成内容 |
| 任意运行态 | 用户插话 | 运行态不变 | `InterjectionQueue` 入队；每步边界 drain 并合并为高优先级用户消息 |
| 任意运行态 | 不可恢复错误 | Failed | 追加 `FAILED`；`AppError` 落状态 |
| Failed / Stopped | 用户重试 | Preparing | 追加 `USER_MESSAGE` 或 `REPLAY_MARKER`（按重试类型） |

### 5.2 启动状态机

| 当前状态 | 触发 | 下一状态 | 记录 |
|---|---|---|---|
| ConfigCheck | 配置有效 | RemoteProbe（已配置远程）或 LocalInit（仅本机/无远程） | 启动时间线 `config_check` |
| RemoteProbe | 连接成功 | HealthCheck | `remote_probe` |
| HealthCheck | 健康检查通过 | Ready | `health_check` |
| RemoteProbe / HealthCheck | 失败且允许回退 | Fallback + LocalInit | 错误码（DNS/TCP/SSH_HANDSHAKE/AUTH/HEALTH/PROTOCOL_MISMATCH） |
| LocalInit | 各步骤推进 | LocalInit 或 Ready | 五个步骤分别计时：解压、运行时准备、引擎启动、健康检查、插件加载 |
| 任意 | 不可恢复失败 | Diagnostic | `AppError` + 诊断入口 |
| Fallback | 本机就绪 | Ready（模式=本机） | 警告横幅“远程不可用，已回退本机” |

### 5.3 沙盒状态机

详见文档 11 第 9 节：`UNINITIALIZED → BINDING → READY → RUNNING → STOPPING → STOPPED`，异常分支 `CRASHED / QUOTA_EXCEEDED / DEAD`。

---

## 6. 并发、取消与流式规则

| 规则 | 说明 |
|---|---|
| 结构化并发 | `coroutineScope` + `SupervisorJob`；子任务异常不自动取消兄弟任务由 `SupervisorJob` 控制；禁止 `GlobalScope` |
| 打断 | `Job.cancel()` + `CancellationException` 传播；网络层 `call.cancel()`；写入 `Stopped` 事件并保留内容 |
| 插话 | `Channel<Interjection>(UNLIMITED)`；loop 每步边界 drain；合并为高优先级用户消息并标记“插话” |
| 节流 | `StreamAggregator` 50ms 窗口合并 token 增量，避免逐 token 重组 |
| 背压 | `callbackFlow` + `buffer(64)`；下游慢时挂起上游读取 |
| 超时 | 连接 10s；写入 15s；流式不设总读超时，设首包超时与空闲超时（默认值写入 `04`/`05`，可配置） |
| SSE 重连 | 解析 `retry` 字段；指数退避 1/2/4/8s 上限 30s；携带 `Last-Event-ID` 续传；超过 3 次进入错误态并保留内容 |
| 会话恢复 | 断线/进程恢复时从 `SessionEvent` 重放；未完成流先显示“正在恢复…”再续流；恢复失败给出 `DSH-E-2021` 并提供重试 |
| 取消传播 | 用户取消/超时取消均传播至工具与网络层；取消后不再发射事件 |

---

## 7. 持久化模型

| 表 / 文件 | 关键字段 | 说明 |
|---|---|---|
| `sessions` | id, title, created_at, updated_at, model_ref, status, pinned, last_seq | 索引 `updated_at`、`pinned` |
| `messages` | id, session_id, role, status, created_at, error_code, body_ref | 正文/parts 序列化；>64KB 落盘 |
| `session_events` | session_id, seq, type, payload_json, timestamp | 主键 (session_id, seq)；事件溯源唯一真相 |
| `api_keys_meta` | alias, name, provider, masked, created_at, last_tested_at, test_status | 密文在 `filesDir/secrets/<alias>.enc` |
| `plugins` | id, version, manifest_json, signature_status, permissions_json, enabled, installed_at | 详见文档 06 |
| `mcp_servers` | id, name, type, url, auth_type, header_name, timeout_ms, enabled, last_test_at, last_status | 密钥字段仅存 alias |
| `connectors` | id, platform, status, account_label, connected_at, expires_at, scopes_json | token 密文存 SecretStore |
| `hosts` | id, name, host, port, user, auth_type, key_alias, fingerprint_sha256, last_connected_at, is_default | 主机密钥记录存加密 DataStore 或加密文件 |
| `filesDir/msg/<id>.bin` | 大消息正文 | DB 只存 sha256 + 路径 |
| `filesDir/secrets/<alias>.enc` | 凭据密文 | AES-256-GCM，随机 12B IV 前置 |
| DataStore `settings.proto` | 设置键值 | 见 `Settings` 数据结构 |
| `sandbox/files/` | 沙盒独立目录 | 宿主仅经沙盒 API 访问 |
| `logs/` | 内存环形 5MB + 文件 3×10MB JSONL | 脱敏后导出 |

数据库要求：Room 2.6 + KSP，`exportSchema=true`，WAL，手写 `Migration` 并配迁移测试。表结构为规格基线，首个编码版实现时以本表为准；字段若在协议资料到位后需扩展，使用新增列与迁移。

---

## 8. 诊断事件与启动时间线

| 事件 kind | 关键 fields | 用途 |
|---|---|---|
| `startup.mark` | name, startOffsetMs, durationMs, status | 启动时间线 |
| `provider.test` | providerId, step, durationMs, errorCode | 模型连接测试 |
| `remote.test` | hostId, step, durationMs, errorCode | SSH/健康检查分步 |
| `local.init` | step, done, total, errorCode | 本机初始化 |
| `stream.start` / `stream.end` | sessionId, messageId, firstTokenMs, durationMs, outcome | 流式性能与诊断 |
| `tool.call` | sessionId, toolName, durationMs, outcome, errorCode | 工具调用诊断 |
| `mcp.call` | serverId, method, durationMs, outcome | MCP 诊断 |
| `sandbox.call` | taskId, capability, durationMs, resultCode | 沙盒调用（另写沙盒审计） |

`StartupTrace` 以 `Process.getStartUptimeMillis()` 为零点，环形缓冲 200 条；同时使用 `Trace.beginSection` 输出 systrace 段。日志字段全部经 `Redactor` 后再写入。

---

## 9. 备注

- 本文档中的所有接口签名、数据结构、错误码均为**规格草案**，最终实现以首个编码版代码为准；偏离需在版本变动总结中说明。
- 涉及 DSH 原版协议的部分（映射字段、错误码对照、协议版本）等待文档 `10` 的 P0 资料后填入。
