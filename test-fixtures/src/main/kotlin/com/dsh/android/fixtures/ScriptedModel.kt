package com.dsh.android.fixtures

import com.dsh.android.core.AppError
import com.dsh.android.core.AppErrors
import com.dsh.android.core.ErrorCodes
import com.dsh.android.core.JsonSchema
import com.dsh.android.core.MessageId
import com.dsh.android.core.ModelGateway
import com.dsh.android.core.ModelRequest
import com.dsh.android.core.StreamEvent
import com.dsh.android.core.Tool
import com.dsh.android.core.ToolCall
import com.dsh.android.core.ToolContext
import com.dsh.android.core.ToolResult
import com.dsh.android.core.ToolRisk
import com.dsh.android.core.ToolSchema
import com.dsh.android.protocol.WireCodec
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

sealed interface ScriptStep {
    data class Emit(val event: StreamEvent, val delayMs: Long = 0L) : ScriptStep

    data class Fail(val error: AppError, val delayMs: Long = 0L) : ScriptStep

    data class Throw(val message: String, val delayMs: Long = 0L) : ScriptStep
}

class ScriptedModel(
    private val script: List<ScriptStep> = emptyList(),
    private val defaultText: String? = "ok"
) : ModelGateway {
    val requests: MutableList<ModelRequest> = mutableListOf()

    override fun stream(request: ModelRequest): Flow<StreamEvent> {
        requests.add(request)
        return flow {
            if (script.isEmpty()) {
                emit(StreamEvent.Started(request.messageId))
                if (defaultText != null) {
                    emit(StreamEvent.TextDelta(request.messageId, defaultText))
                }
                emit(StreamEvent.Completed(request.messageId, "stop"))
                return@flow
            }
            script.forEach { step ->
                when (step) {
                    is ScriptStep.Emit -> {
                        if (step.delayMs > 0L) {
                            delay(step.delayMs)
                        }
                        val event = step.event
                        if (event.messageId.value.isEmpty()) {
                            emit(WireCodec.withMessageId(event, request.messageId))
                        } else {
                            emit(event)
                        }
                    }
                    is ScriptStep.Fail -> {
                        if (step.delayMs > 0L) {
                            delay(step.delayMs)
                        }
                        emit(StreamEvent.Failed(request.messageId, step.error))
                    }
                    is ScriptStep.Throw -> {
                        if (step.delayMs > 0L) {
                            delay(step.delayMs)
                        }
                        throw IllegalStateException(step.message)
                    }
                }
            }
        }
    }
}

class FakeTool(
    override val schema: ToolSchema = ToolSchema(
        name = "fake_tool",
        title = "Fake Tool",
        description = "test tool",
        inputSchema = JsonSchema("object")
    ),
    private val handler: suspend (ToolCall) -> ToolResult = { call ->
        ToolResult(call.id, "{\"ok\":true}", false, null, 1L)
    }
) : Tool {
    val calls: MutableList<ToolCall> = mutableListOf()

    override suspend fun execute(call: ToolCall, context: ToolContext): ToolResult {
        calls.add(call)
        return handler(call)
    }
}

object Fixtures {
    fun sse(events: List<StreamEvent>): String =
        events.joinToString("") { event -> "data: " + WireCodec.encode(event) + "\n\n" }

    fun toolSchema(name: String, risk: ToolRisk = ToolRisk.SAFE): ToolSchema =
        ToolSchema(name = name, title = name, description = name, inputSchema = JsonSchema("object"), risk = risk)

    fun error(code: String = ErrorCodes.TOOL_EXECUTION_FAILED): AppError = AppErrors.of(code, "fixture error")

    fun assistantEvents(messageId: MessageId, text: String): List<StreamEvent> = listOf(
        StreamEvent.Started(messageId),
        StreamEvent.TextDelta(messageId, text),
        StreamEvent.Completed(messageId, "stop")
    )
}
