package com.dsh.android.protocol

import com.dsh.android.core.AppError
import com.dsh.android.core.DshJson
import com.dsh.android.core.MessageId
import com.dsh.android.core.StreamEvent
import com.dsh.android.core.ToolCallId
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class StreamParseException(message: String) : Exception(message)

@Serializable
data class WireEvent(
    val type: String,
    val messageId: String = "",
    val text: String? = null,
    val callId: String? = null,
    val name: String? = null,
    val fragment: String? = null,
    val contentJson: String? = null,
    val isError: Boolean = false,
    val errorCode: String? = null,
    val durationMs: Long? = null,
    val promptTokens: Long? = null,
    val completionTokens: Long? = null,
    val stopReason: String? = null,
    val reason: String? = null,
    val error: AppError? = null
)

object WireCodec {
    private val json: Json = DshJson.instance

    fun encode(event: StreamEvent): String {
        val wire = when (event) {
            is StreamEvent.Started -> WireEvent("started", event.messageId.value)
            is StreamEvent.TextDelta -> WireEvent("text_delta", event.messageId.value, text = event.text)
            is StreamEvent.ThinkingDelta -> WireEvent("thinking_delta", event.messageId.value, text = event.text)
            is StreamEvent.ToolCallStarted -> WireEvent(
                "tool_call_started",
                event.messageId.value,
                callId = event.callId.value,
                name = event.name
            )
            is StreamEvent.ToolCallArgsDelta -> WireEvent(
                "tool_call_args_delta",
                event.messageId.value,
                callId = event.callId.value,
                fragment = event.fragment
            )
            is StreamEvent.ToolCallFinished -> WireEvent(
                "tool_call_finished",
                event.messageId.value,
                callId = event.callId.value
            )
            is StreamEvent.ToolResultPart -> WireEvent(
                "tool_result",
                event.messageId.value,
                callId = event.callId.value,
                name = event.name,
                contentJson = event.contentJson,
                isError = event.isError,
                errorCode = event.errorCode,
                durationMs = event.durationMs
            )
            is StreamEvent.Usage -> WireEvent(
                "usage",
                event.messageId.value,
                promptTokens = event.promptTokens,
                completionTokens = event.completionTokens
            )
            is StreamEvent.Completed -> WireEvent("completed", event.messageId.value, stopReason = event.stopReason)
            is StreamEvent.Stopped -> WireEvent("stopped", event.messageId.value, reason = event.reason)
            is StreamEvent.Failed -> WireEvent("failed", event.messageId.value, error = event.error)
        }
        return json.encodeToString(wire)
    }

    fun decode(raw: String): StreamEvent {
        val wire = try {
            json.decodeFromString<WireEvent>(raw)
        } catch (error: Exception) {
            throw StreamParseException("invalid wire event: ${error.message}")
        }
        val messageId = MessageId(wire.messageId)
        return when (wire.type) {
            "started" -> StreamEvent.Started(messageId)
            "text_delta" -> StreamEvent.TextDelta(messageId, wire.text ?: "")
            "thinking_delta" -> StreamEvent.ThinkingDelta(messageId, wire.text ?: "")
            "tool_call_started" -> StreamEvent.ToolCallStarted(
                messageId,
                ToolCallId(wire.callId ?: throw StreamParseException("missing callId")),
                wire.name ?: throw StreamParseException("missing name")
            )
            "tool_call_args_delta" -> StreamEvent.ToolCallArgsDelta(
                messageId,
                ToolCallId(wire.callId ?: throw StreamParseException("missing callId")),
                wire.fragment ?: ""
            )
            "tool_call_finished" -> StreamEvent.ToolCallFinished(
                messageId,
                ToolCallId(wire.callId ?: throw StreamParseException("missing callId"))
            )
            "tool_result" -> StreamEvent.ToolResultPart(
                messageId,
                ToolCallId(wire.callId ?: throw StreamParseException("missing callId")),
                wire.name ?: "",
                wire.contentJson ?: "{}",
                wire.isError,
                wire.errorCode,
                wire.durationMs
            )
            "usage" -> StreamEvent.Usage(messageId, wire.promptTokens, wire.completionTokens)
            "completed" -> StreamEvent.Completed(messageId, wire.stopReason ?: "stop")
            "stopped" -> StreamEvent.Stopped(messageId, wire.reason ?: "interrupted")
            "failed" -> StreamEvent.Failed(
                messageId,
                wire.error ?: AppError("DSH-E-2010", "stream failed")
            )
            else -> throw StreamParseException("unknown wire event type: ${wire.type}")
        }
    }

    fun withMessageId(event: StreamEvent, messageId: MessageId): StreamEvent = when (event) {
        is StreamEvent.Started -> event.copy(messageId = messageId)
        is StreamEvent.TextDelta -> event.copy(messageId = messageId)
        is StreamEvent.ThinkingDelta -> event.copy(messageId = messageId)
        is StreamEvent.ToolCallStarted -> event.copy(messageId = messageId)
        is StreamEvent.ToolCallArgsDelta -> event.copy(messageId = messageId)
        is StreamEvent.ToolCallFinished -> event.copy(messageId = messageId)
        is StreamEvent.ToolResultPart -> event.copy(messageId = messageId)
        is StreamEvent.Usage -> event.copy(messageId = messageId)
        is StreamEvent.Completed -> event.copy(messageId = messageId)
        is StreamEvent.Stopped -> event.copy(messageId = messageId)
        is StreamEvent.Failed -> event.copy(messageId = messageId)
    }
}

interface StreamParser {
    fun parseLine(line: String): List<StreamEvent>

    fun reset()
}

class DefaultStreamParser : StreamParser {
    private val dataLines = StringBuilder()

    override fun parseLine(line: String): List<StreamEvent> {
        if (line.isEmpty()) {
            return flush()
        }
        if (line.startsWith(":")) {
            return emptyList()
        }
        if (line.startsWith("data:")) {
            if (dataLines.isNotEmpty()) {
                dataLines.append('\n')
            }
            dataLines.append(line.removePrefix("data:").removePrefix(" "))
        }
        return emptyList()
    }

    override fun reset() {
        dataLines.setLength(0)
    }

    private fun flush(): List<StreamEvent> {
        if (dataLines.isEmpty()) {
            return emptyList()
        }
        val payload = dataLines.toString()
        dataLines.setLength(0)
        return listOf(WireCodec.decode(payload))
    }
}
