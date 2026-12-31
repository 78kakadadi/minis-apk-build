package com.dsh.android.core

import kotlinx.serialization.Serializable

@Serializable
@JvmInline
value class SessionId(val value: String)

@Serializable
@JvmInline
value class MessageId(val value: String)

@Serializable
@JvmInline
value class ToolCallId(val value: String)

enum class SessionStatus { ACTIVE, ARCHIVED, ERROR }

enum class Role { USER, ASSISTANT, SYSTEM, TOOL }

enum class MessageStatus { SENDING, STREAMING, DELIVERED, STOPPED, FAILED }

enum class ToolCallStatus { PENDING, RUNNING, SUCCEEDED, FAILED, CANCELLED }

enum class ToolRisk { SAFE, CONFIRM, DANGER }

enum class AuthType { NONE, BEARER, API_KEY_HEADER, OAUTH }

enum class TestStepStatus { PENDING, RUNNING, DONE, FAILED }

sealed interface StartupState {
    data object ConfigCheck : StartupState

    data class RemoteProbe(val host: String) : StartupState

    data class HealthCheck(val target: String) : StartupState

    data class LocalInit(val step: String, val done: Int, val total: Int) : StartupState

    data class Fallback(val reason: AppError) : StartupState

    data object Ready : StartupState

    data class Diagnostic(val error: AppError) : StartupState
}

enum class LocalInitStep { EXTRACT, RUNTIME_PREPARE, ENGINE_START, HEALTH_CHECK, PLUGIN_LOAD }

@Serializable
data class AppError(
    val code: String,
    val message: String,
    val retriable: Boolean = false,
    val details: Map<String, String> = emptyMap()
)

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
    @Serializable
    data class Text(val text: String) : MessagePart

    @Serializable
    data class Thinking(val text: String, val durationMs: Long? = null) : MessagePart

    @Serializable
    data class ToolCall(
        val callId: ToolCallId,
        val name: String,
        val argumentsJson: String,
        val status: ToolCallStatus
    ) : MessagePart

    @Serializable
    data class ToolResult(
        val callId: ToolCallId,
        val name: String,
        val contentJson: String,
        val isError: Boolean,
        val errorCode: String? = null,
        val durationMs: Long? = null
    ) : MessagePart

    @Serializable
    data class Image(val uri: String, val mime: String) : MessagePart

    @Serializable
    data class Error(val code: String, val message: String, val retriable: Boolean) : MessagePart
}

@Serializable
sealed interface StreamEvent {
    val messageId: MessageId

    @Serializable
    data class Started(override val messageId: MessageId) : StreamEvent

    @Serializable
    data class TextDelta(override val messageId: MessageId, val text: String) : StreamEvent

    @Serializable
    data class ThinkingDelta(override val messageId: MessageId, val text: String) : StreamEvent

    @Serializable
    data class ToolCallStarted(
        override val messageId: MessageId,
        val callId: ToolCallId,
        val name: String
    ) : StreamEvent

    @Serializable
    data class ToolCallArgsDelta(
        override val messageId: MessageId,
        val callId: ToolCallId,
        val fragment: String
    ) : StreamEvent

    @Serializable
    data class ToolCallFinished(
        override val messageId: MessageId,
        val callId: ToolCallId
    ) : StreamEvent

    @Serializable
    data class ToolResultPart(
        override val messageId: MessageId,
        val callId: ToolCallId,
        val name: String,
        val contentJson: String,
        val isError: Boolean,
        val errorCode: String? = null,
        val durationMs: Long? = null
    ) : StreamEvent

    @Serializable
    data class Usage(
        override val messageId: MessageId,
        val promptTokens: Long?,
        val completionTokens: Long?
    ) : StreamEvent

    @Serializable
    data class Completed(
        override val messageId: MessageId,
        val stopReason: String
    ) : StreamEvent

    @Serializable
    data class Stopped(
        override val messageId: MessageId,
        val reason: String
    ) : StreamEvent

    @Serializable
    data class Failed(
        override val messageId: MessageId,
        val error: AppError
    ) : StreamEvent
}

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

@Serializable
data class ModelCapabilities(
    val stream: Boolean,
    val tools: Boolean,
    val vision: Boolean,
    val contextWindowTokens: Long? = null,
    val maxOutputTokens: Long? = null
)

@Serializable
data class ModelInfo(
    val id: String,
    val displayName: String,
    val capabilities: ModelCapabilities? = null
)

@Serializable
data class ProviderProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val authType: AuthType,
    val models: List<ModelInfo>,
    val capabilities: ModelCapabilities
)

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
data class ToolSchema(
    val name: String,
    val title: String,
    val description: String,
    val inputSchema: JsonSchema,
    val outputSchema: JsonSchema? = null,
    val risk: ToolRisk = ToolRisk.SAFE,
    val experimental: Boolean = false,
    val source: String = "LOCAL"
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

@Serializable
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

@Serializable
data class StartupSnapshot(
    val firstFrameMs: Long = 0L,
    val settingsReady: Boolean = false,
    val engineReady: Boolean = false,
    val coldStartMs: Long = 0L
)
