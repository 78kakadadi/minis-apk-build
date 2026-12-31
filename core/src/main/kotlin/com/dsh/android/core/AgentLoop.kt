package com.dsh.android.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.util.concurrent.ConcurrentHashMap

data class ModelRequest(
    val sessionId: SessionId,
    val messageId: MessageId,
    val profileId: String,
    val modelId: String,
    val messages: List<Message>,
    val tools: List<ToolSchema>,
    val stream: Boolean = true
)

interface ModelGateway {
    fun stream(request: ModelRequest): Flow<StreamEvent>
}

sealed interface LoopInput {
    val profileId: String
    val modelId: String

    data class UserMessage(
        val text: String,
        val attachments: List<String> = emptyList(),
        override val profileId: String = "default",
        override val modelId: String = "default"
    ) : LoopInput

    data class RetryLast(
        override val profileId: String = "default",
        override val modelId: String = "default"
    ) : LoopInput

    data class Resume(
        val fromSeq: Long,
        override val profileId: String = "default",
        override val modelId: String = "default"
    ) : LoopInput
}

data class Interjection(val text: String, val atStep: Int? = null)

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

interface AgentLoop {
    fun start(sessionId: SessionId, input: LoopInput): Flow<StreamEvent>

    suspend fun interrupt(sessionId: SessionId)

    suspend fun interject(sessionId: SessionId, interjection: Interjection): Boolean
}

class InterjectionQueue {
    private val channels = ConcurrentHashMap<String, Channel<Interjection>>()

    private fun channelOf(sessionId: SessionId): Channel<Interjection> =
        channels.computeIfAbsent(sessionId.value) { Channel(Channel.UNLIMITED) }

    suspend fun enqueue(sessionId: SessionId, interjection: Interjection) {
        channelOf(sessionId).send(interjection)
    }

    fun drain(sessionId: SessionId): List<Interjection> {
        val channel = channels[sessionId.value] ?: return emptyList()
        val drained = mutableListOf<Interjection>()
        while (true) {
            val result = channel.tryReceive()
            if (result.isSuccess) {
                drained.add(result.getOrThrow())
            } else {
                break
            }
        }
        return drained
    }

    fun close() {
        channels.values.forEach { it.close() }
        channels.clear()
    }
}

private data class PendingToolCall(val callId: ToolCallId, val name: String, val argumentsJson: String)

class DefaultAgentLoop(
    private val gateway: ModelGateway,
    private val tools: ToolRegistry,
    private val executor: ToolExecutor,
    private val store: SessionStore,
    private val interjections: InterjectionQueue = InterjectionQueue(),
    private val aggregator: StreamAggregator = StreamAggregator(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { Ulid.next() },
    private val maxTurns: Int = 8,
    private val windowMs: Long = 50L
) : AgentLoop {
    private val activeJobs = ConcurrentHashMap<String, Job>()

    override fun start(sessionId: SessionId, input: LoopInput): Flow<StreamEvent> = channelFlow {
        val job = launch {
            runLoop(sessionId, input)
        }
        activeJobs[sessionId.value] = job
        job.invokeOnCompletion {
            activeJobs.remove(sessionId.value, job)
            close()
        }
        awaitClose { job.cancel() }
    }

    override suspend fun interrupt(sessionId: SessionId) {
        activeJobs[sessionId.value]?.cancel()
    }

    override suspend fun interject(sessionId: SessionId, interjection: Interjection): Boolean {
        interjections.enqueue(sessionId, interjection)
        return true
    }

    private suspend fun ProducerScope<StreamEvent>.runLoop(sessionId: SessionId, input: LoopInput) {
        val scope = this
        if (store.getSession(sessionId) == null) {
            store.createSession("New session", input.modelId)
        }
        if (input is LoopInput.UserMessage) {
            appendEvent(
                sessionId,
                SessionEventType.USER_MESSAGE,
                DshJson.instance.encodeToString(UserMessagePayload(idGenerator(), input.text))
            )
        }
        var turn = 0
        while (turn < maxTurns && isActive) {
            turn++
            val assistantId = MessageId(idGenerator())
            appendEvent(
                sessionId,
                SessionEventType.ASSISTANT_STARTED,
                DshJson.instance.encodeToString(AssistantStartedPayload(assistantId.value))
            )
            send(StreamEvent.Started(assistantId))
            val history = store.messages(sessionId).filter { it.id != assistantId }
            val request = ModelRequest(
                sessionId = sessionId,
                messageId = assistantId,
                profileId = input.profileId,
                modelId = input.modelId,
                messages = history,
                tools = tools.list()
            )
            val toolCalls = linkedMapOf<String, PendingToolCall>()
            val names = mutableMapOf<String, String>()
            val arguments = mutableMapOf<String, StringBuilder>()
            var failedError: AppError? = null
            try {
                aggregator.aggregate(gateway.stream(request), windowMs).collect { event ->
                    when (event) {
                        is StreamEvent.Started -> Unit
                        is StreamEvent.TextDelta -> {
                            appendEvent(
                                sessionId,
                                SessionEventType.ASSISTANT_DELTA,
                                DshJson.instance.encodeToString(AssistantDeltaPayload(assistantId.value, "text", event.text))
                            )
                            send(event)
                        }
                        is StreamEvent.ThinkingDelta -> {
                            appendEvent(
                                sessionId,
                                SessionEventType.ASSISTANT_DELTA,
                                DshJson.instance.encodeToString(AssistantDeltaPayload(assistantId.value, "thinking", event.text))
                            )
                            send(event)
                        }
                        is StreamEvent.ToolCallStarted -> {
                            names[event.callId.value] = event.name
                            arguments.putIfAbsent(event.callId.value, StringBuilder())
                            appendEvent(
                                sessionId,
                                SessionEventType.TOOL_CALL_STARTED,
                                DshJson.instance.encodeToString(
                                    ToolCallStartedPayload(assistantId.value, event.callId.value, event.name)
                                )
                            )
                            send(event)
                        }
                        is StreamEvent.ToolCallArgsDelta -> {
                            arguments.getOrPut(event.callId.value) { StringBuilder() }.append(event.fragment)
                            appendEvent(
                                sessionId,
                                SessionEventType.TOOL_CALL_ARGS_DELTA,
                                DshJson.instance.encodeToString(
                                    ToolCallArgsDeltaPayload(assistantId.value, event.callId.value, event.fragment)
                                )
                            )
                            send(event)
                        }
                        is StreamEvent.ToolCallFinished -> {
                            appendEvent(
                                sessionId,
                                SessionEventType.TOOL_CALL_FINISHED,
                                DshJson.instance.encodeToString(
                                    ToolCallFinishedPayload(assistantId.value, event.callId.value)
                                )
                            )
                            val name = names[event.callId.value] ?: ""
                            val args = arguments[event.callId.value]?.toString().takeUnless { it.isNullOrEmpty() } ?: "{}"
                            toolCalls[event.callId.value] = PendingToolCall(event.callId, name, args)
                            send(event)
                        }
                        is StreamEvent.ToolResultPart -> send(event)
                        is StreamEvent.Usage -> send(event)
                        is StreamEvent.Completed -> {
                            appendEvent(
                                sessionId,
                                SessionEventType.ASSISTANT_COMPLETED,
                                DshJson.instance.encodeToString(
                                    AssistantCompletedPayload(assistantId.value, event.stopReason)
                                )
                            )
                            send(event)
                        }
                        is StreamEvent.Stopped -> send(event)
                        is StreamEvent.Failed -> {
                            failedError = event.error
                            appendEvent(
                                sessionId,
                                SessionEventType.FAILED,
                                DshJson.instance.encodeToString(FailedPayload(assistantId.value, event.error))
                            )
                            send(event)
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                withContext(NonCancellable) {
                    runCatching {
                        appendEvent(
                            sessionId,
                            SessionEventType.INTERRUPTED,
                            DshJson.instance.encodeToString(InterruptedPayload(assistantId.value, "interrupted"))
                        )
                        scope.send(StreamEvent.Stopped(assistantId, "interrupted"))
                    }
                }
                return
            } catch (error: Exception) {
                val appError = AppErrors.of(ErrorCodes.STREAM_INTERRUPTED, error.message ?: "stream failed")
                runCatching {
                    appendEvent(
                        sessionId,
                        SessionEventType.FAILED,
                        DshJson.instance.encodeToString(FailedPayload(assistantId.value, appError))
                    )
                    scope.send(StreamEvent.Failed(assistantId, appError))
                }
                return
            }
            if (failedError != null) {
                return
            }
            val pendingTools = toolCalls.values.toList()
            for (pending in pendingTools) {
                if (!isActive) {
                    break
                }
                val outcome = executor.execute(
                    ToolCall(pending.callId, pending.name, pending.argumentsJson),
                    ToolPolicy()
                )
                val resultPart = when (outcome) {
                    is ToolOutcome.Success -> StreamEvent.ToolResultPart(
                        messageId = assistantId,
                        callId = pending.callId,
                        name = pending.name,
                        contentJson = outcome.result.contentJson,
                        isError = outcome.result.isError,
                        errorCode = outcome.result.errorCode,
                        durationMs = outcome.result.durationMs
                    )
                    is ToolOutcome.Failure -> StreamEvent.ToolResultPart(
                        messageId = assistantId,
                        callId = pending.callId,
                        name = pending.name,
                        contentJson = DshJson.instance.encodeToString(mapOf("error" to outcome.error.message)),
                        isError = true,
                        errorCode = outcome.error.code,
                        durationMs = 0L
                    )
                    ToolOutcome.Denied -> StreamEvent.ToolResultPart(
                        messageId = assistantId,
                        callId = pending.callId,
                        name = pending.name,
                        contentJson = DshJson.instance.encodeToString(mapOf("error" to "denied")),
                        isError = true,
                        errorCode = ErrorCodes.TOOL_DENIED,
                        durationMs = 0L
                    )
                }
                appendEvent(
                    sessionId,
                    SessionEventType.TOOL_RESULT,
                    DshJson.instance.encodeToString(
                        ToolResultPayload(
                            messageId = assistantId.value,
                            callId = pending.callId.value,
                            name = pending.name,
                            contentJson = resultPart.contentJson,
                            isError = resultPart.isError,
                            errorCode = resultPart.errorCode,
                            durationMs = resultPart.durationMs
                        )
                    )
                )
                send(resultPart)
            }
            val drained = interjections.drain(sessionId)
            drained.forEach { interjection ->
                appendEvent(
                    sessionId,
                    SessionEventType.INTERJECTION,
                    DshJson.instance.encodeToString(UserMessagePayload(idGenerator(), interjection.text, interjection = true))
                )
            }
            if (pendingTools.isEmpty() && drained.isEmpty()) {
                return
            }
        }
    }

    private suspend fun appendEvent(sessionId: SessionId, type: SessionEventType, payloadJson: String): Long = store.append(
        SessionEvent(
            seq = 0L,
            sessionId = sessionId,
            type = type,
            payloadJson = payloadJson,
            timestamp = clock()
        )
    )
}
