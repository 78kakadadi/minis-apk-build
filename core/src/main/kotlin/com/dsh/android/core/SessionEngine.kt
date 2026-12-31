package com.dsh.android.core

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
data class SessionCreatedPayload(val session: Session)

@Serializable
data class SessionRenamedPayload(val title: String)

@Serializable
data class SessionPinnedPayload(val pinned: Boolean)

@Serializable
data class ModelChangedPayload(val modelRef: String)

@Serializable
data class UserMessagePayload(val messageId: String, val text: String, val interjection: Boolean = false)

@Serializable
data class AssistantStartedPayload(val messageId: String)

@Serializable
data class AssistantDeltaPayload(val messageId: String, val part: String, val text: String)

@Serializable
data class AssistantCompletedPayload(val messageId: String, val stopReason: String)

@Serializable
data class ToolCallStartedPayload(val messageId: String, val callId: String, val name: String)

@Serializable
data class ToolCallArgsDeltaPayload(val messageId: String, val callId: String, val fragment: String)

@Serializable
data class ToolCallFinishedPayload(val messageId: String, val callId: String)

@Serializable
data class ToolResultPayload(
    val messageId: String,
    val callId: String,
    val name: String,
    val contentJson: String,
    val isError: Boolean,
    val errorCode: String? = null,
    val durationMs: Long? = null
)

@Serializable
data class InterruptedPayload(val messageId: String, val reason: String)

@Serializable
data class FailedPayload(val messageId: String, val error: AppError)

@Serializable
data class ReplayMarkerPayload(val note: String)

data class SessionState(
    val session: Session,
    val messages: List<Message>,
    val nextSeq: Long,
    val lastError: AppError? = null
)

class SessionReducer(private val json: kotlinx.serialization.json.Json = DshJson.instance) {
    fun emptyState(): SessionState = SessionState(
        session = Session(
            id = SessionId(""),
            title = "",
            createdAt = 0L,
            updatedAt = 0L,
            modelRef = null,
            status = SessionStatus.ACTIVE,
            pinned = false
        ),
        messages = emptyList(),
        nextSeq = 1L,
        lastError = null
    )

    fun reduce(state: SessionState, event: SessionEvent): SessionState {
        val nextState = when (event.type) {
            SessionEventType.SESSION_CREATED -> {
                val payload = json.decodeFromString<SessionCreatedPayload>(event.payloadJson)
                state.copy(session = payload.session)
            }
            SessionEventType.SESSION_RENAMED -> {
                val payload = json.decodeFromString<SessionRenamedPayload>(event.payloadJson)
                state.copy(session = state.session.copy(title = payload.title, updatedAt = event.timestamp))
            }
            SessionEventType.SESSION_PINNED -> {
                val payload = json.decodeFromString<SessionPinnedPayload>(event.payloadJson)
                state.copy(session = state.session.copy(pinned = payload.pinned, updatedAt = event.timestamp))
            }
            SessionEventType.MODEL_CHANGED -> {
                val payload = json.decodeFromString<ModelChangedPayload>(event.payloadJson)
                state.copy(session = state.session.copy(modelRef = payload.modelRef, updatedAt = event.timestamp))
            }
            SessionEventType.USER_MESSAGE, SessionEventType.INTERJECTION -> {
                val payload = json.decodeFromString<UserMessagePayload>(event.payloadJson)
                val message = Message(
                    id = MessageId(payload.messageId),
                    sessionId = event.sessionId,
                    role = Role.USER,
                    parts = listOf(MessagePart.Text(payload.text)),
                    createdAt = event.timestamp,
                    status = MessageStatus.DELIVERED
                )
                state.copy(session = state.session.copy(updatedAt = event.timestamp), messages = state.messages + message)
            }
            SessionEventType.ASSISTANT_STARTED -> {
                val payload = json.decodeFromString<AssistantStartedPayload>(event.payloadJson)
                val message = Message(
                    id = MessageId(payload.messageId),
                    sessionId = event.sessionId,
                    role = Role.ASSISTANT,
                    parts = emptyList(),
                    createdAt = event.timestamp,
                    status = MessageStatus.STREAMING
                )
                state.copy(messages = state.messages + message)
            }
            SessionEventType.ASSISTANT_DELTA -> {
                val payload = json.decodeFromString<AssistantDeltaPayload>(event.payloadJson)
                val id = MessageId(payload.messageId)
                val messages = state.messages.map { message ->
                    if (message.id != id) {
                        message
                    } else {
                        message.copy(parts = appendDeltaPart(message.parts, payload.part, payload.text))
                    }
                }
                state.copy(messages = messages)
            }
            SessionEventType.ASSISTANT_COMPLETED -> {
                val payload = json.decodeFromString<AssistantCompletedPayload>(event.payloadJson)
                val id = MessageId(payload.messageId)
                val messages = state.messages.map { message ->
                    if (message.id == id && message.status == MessageStatus.STREAMING) {
                        message.copy(status = MessageStatus.DELIVERED)
                    } else {
                        message
                    }
                }
                state.copy(messages = messages, session = state.session.copy(updatedAt = event.timestamp))
            }
            SessionEventType.TOOL_CALL_STARTED -> {
                val payload = json.decodeFromString<ToolCallStartedPayload>(event.payloadJson)
                val id = MessageId(payload.messageId)
                val callId = ToolCallId(payload.callId)
                val messages = state.messages.map { message ->
                    if (message.id != id) {
                        message
                    } else {
                        message.copy(parts = upsertToolCall(message.parts, callId, payload.name, ""))
                    }
                }
                state.copy(messages = messages)
            }
            SessionEventType.TOOL_CALL_ARGS_DELTA -> {
                val payload = json.decodeFromString<ToolCallArgsDeltaPayload>(event.payloadJson)
                val id = MessageId(payload.messageId)
                val callId = ToolCallId(payload.callId)
                val messages = state.messages.map { message ->
                    if (message.id != id) {
                        message
                    } else {
                        val parts = message.parts.map { part ->
                            if (part is MessagePart.ToolCall && part.callId == callId) {
                                part.copy(argumentsJson = part.argumentsJson + payload.fragment)
                            } else {
                                part
                            }
                        }
                        message.copy(parts = parts)
                    }
                }
                state.copy(messages = messages)
            }
            SessionEventType.TOOL_CALL_FINISHED -> {
                val payload = json.decodeFromString<ToolCallFinishedPayload>(event.payloadJson)
                val id = MessageId(payload.messageId)
                val callId = ToolCallId(payload.callId)
                val messages = state.messages.map { message ->
                    if (message.id != id) {
                        message
                    } else {
                        val parts = message.parts.map { part ->
                            if (part is MessagePart.ToolCall && part.callId == callId) {
                                part.copy(status = ToolCallStatus.RUNNING)
                            } else {
                                part
                            }
                        }
                        message.copy(parts = parts)
                    }
                }
                state.copy(messages = messages)
            }
            SessionEventType.TOOL_RESULT -> {
                val payload = json.decodeFromString<ToolResultPayload>(event.payloadJson)
                val id = MessageId(payload.messageId)
                val callId = ToolCallId(payload.callId)
                val messages = state.messages.map { message ->
                    if (message.id != id) {
                        message
                    } else {
                        val parts = message.parts.map { part ->
                            if (part is MessagePart.ToolCall && part.callId == callId) {
                                part.copy(status = if (payload.isError) ToolCallStatus.FAILED else ToolCallStatus.SUCCEEDED)
                            } else {
                                part
                            }
                        } + MessagePart.ToolResult(
                            callId = callId,
                            name = payload.name,
                            contentJson = payload.contentJson,
                            isError = payload.isError,
                            errorCode = payload.errorCode,
                            durationMs = payload.durationMs
                        )
                        message.copy(parts = parts)
                    }
                }
                state.copy(messages = messages, session = state.session.copy(updatedAt = event.timestamp))
            }
            SessionEventType.INTERRUPTED -> {
                val payload = json.decodeFromString<InterruptedPayload>(event.payloadJson)
                val id = MessageId(payload.messageId)
                val messages = state.messages.map { message ->
                    if (message.id == id && message.status == MessageStatus.STREAMING) {
                        message.copy(status = MessageStatus.STOPPED)
                    } else {
                        message
                    }
                }
                state.copy(messages = messages, session = state.session.copy(updatedAt = event.timestamp))
            }
            SessionEventType.FAILED -> {
                val payload = json.decodeFromString<FailedPayload>(event.payloadJson)
                val id = MessageId(payload.messageId)
                val messages = state.messages.map { message ->
                    if (message.id == id) {
                        message.copy(status = MessageStatus.FAILED, error = payload.error)
                    } else {
                        message
                    }
                }
                state.copy(messages = messages, lastError = payload.error, session = state.session.copy(status = SessionStatus.ERROR))
            }
            SessionEventType.REPLAY_MARKER -> state
        }
        return nextState.copy(nextSeq = maxOf(state.nextSeq, event.seq + 1))
    }

    private fun appendDeltaPart(parts: List<MessagePart>, partType: String, text: String): List<MessagePart> {
        val result = parts.toMutableList()
        val last = result.lastOrNull()
        if (partType == "thinking") {
            if (last is MessagePart.Thinking) {
                result[result.lastIndex] = last.copy(text = last.text + text)
            } else {
                result.add(MessagePart.Thinking(text))
            }
        } else {
            if (last is MessagePart.Text) {
                result[result.lastIndex] = last.copy(text = last.text + text)
            } else {
                result.add(MessagePart.Text(text))
            }
        }
        return result
    }

    private fun upsertToolCall(parts: List<MessagePart>, callId: ToolCallId, name: String, argumentsJson: String): List<MessagePart> {
        val exists = parts.any { it is MessagePart.ToolCall && it.callId == callId }
        if (exists) {
            return parts.map { part ->
                if (part is MessagePart.ToolCall && part.callId == callId) {
                    part.copy(name = name, status = ToolCallStatus.RUNNING)
                } else {
                    part
                }
            }
        }
        return parts + MessagePart.ToolCall(callId, name, argumentsJson, ToolCallStatus.PENDING)
    }
}

interface SessionStore {
    fun observeSessions(): Flow<List<Session>>

    fun observeMessages(sessionId: SessionId): Flow<List<Message>>

    suspend fun getSession(sessionId: SessionId): Session?

    suspend fun createSession(title: String, modelRef: String?): Session

    suspend fun append(event: SessionEvent): Long

    suspend fun loadEvents(sessionId: SessionId): List<SessionEvent>

    suspend fun messages(sessionId: SessionId): List<Message>

    suspend fun deleteSession(sessionId: SessionId)
}

enum class ExportFormat { INTERNAL_JSON, DSH_JSON }

interface SessionRepository {
    fun observeSessions(query: String, filter: SessionFilter): Flow<List<Session>>

    suspend fun rename(sessionId: SessionId, title: String): Result<Unit>

    suspend fun setPinned(sessionId: SessionId, pinned: Boolean)

    suspend fun delete(sessionId: SessionId)

    suspend fun export(sessionId: SessionId, format: ExportFormat): Result<ByteArray>

    suspend fun import(bytes: ByteArray): Result<Session>
}

enum class SessionFilter { ALL, UNREAD, ERROR, PINNED }

class SessionEventFactory(private val clock: () -> Long = { System.currentTimeMillis() }) {
    fun event(sessionId: SessionId, type: SessionEventType, payloadJson: String, timestamp: Long = clock()): SessionEvent =
        SessionEvent(seq = 0L, sessionId = sessionId, type = type, payloadJson = payloadJson, timestamp = timestamp)
}

fun encodePayload(payload: Any): String = when (payload) {
    is SessionCreatedPayload -> DshJson.instance.encodeToString(payload)
    is SessionRenamedPayload -> DshJson.instance.encodeToString(payload)
    is SessionPinnedPayload -> DshJson.instance.encodeToString(payload)
    is ModelChangedPayload -> DshJson.instance.encodeToString(payload)
    is UserMessagePayload -> DshJson.instance.encodeToString(payload)
    is AssistantStartedPayload -> DshJson.instance.encodeToString(payload)
    is AssistantDeltaPayload -> DshJson.instance.encodeToString(payload)
    is AssistantCompletedPayload -> DshJson.instance.encodeToString(payload)
    is ToolCallStartedPayload -> DshJson.instance.encodeToString(payload)
    is ToolCallArgsDeltaPayload -> DshJson.instance.encodeToString(payload)
    is ToolCallFinishedPayload -> DshJson.instance.encodeToString(payload)
    is ToolResultPayload -> DshJson.instance.encodeToString(payload)
    is InterruptedPayload -> DshJson.instance.encodeToString(payload)
    is FailedPayload -> DshJson.instance.encodeToString(payload)
    is ReplayMarkerPayload -> DshJson.instance.encodeToString(payload)
    else -> DshJson.instance.encodeToString(ReplayMarkerPayload(payload.toString()))
}
