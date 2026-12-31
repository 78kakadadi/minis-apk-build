package com.dsh.android.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreEngineTest {
    private val json = DshJson.instance
    private val reducer = SessionReducer()

    @Test
    fun reducerBuildsAssistantMessageFromDeltas() {
        val sid = SessionId("s1")
        val session = Session(sid, "title", 1L, 1L, null, SessionStatus.ACTIVE, false)
        var state = reducer.emptyState()
        state = reducer.reduce(state, event(sid, 1, SessionEventType.SESSION_CREATED, json.encodeToString(SessionCreatedPayload(session)), 1))
        state = reducer.reduce(
            state,
            event(sid, 2, SessionEventType.USER_MESSAGE, json.encodeToString(UserMessagePayload("u1", "hello")), 2)
        )
        state = reducer.reduce(
            state,
            event(sid, 3, SessionEventType.ASSISTANT_STARTED, json.encodeToString(AssistantStartedPayload("a1")), 3)
        )
        state = reducer.reduce(
            state,
            event(sid, 4, SessionEventType.ASSISTANT_DELTA, json.encodeToString(AssistantDeltaPayload("a1", "text", "Hel")), 4)
        )
        state = reducer.reduce(
            state,
            event(sid, 5, SessionEventType.ASSISTANT_DELTA, json.encodeToString(AssistantDeltaPayload("a1", "text", "lo")), 5)
        )
        state = reducer.reduce(
            state,
            event(sid, 6, SessionEventType.ASSISTANT_COMPLETED, json.encodeToString(AssistantCompletedPayload("a1", "stop")), 6)
        )
        assertEquals("title", state.session.title)
        assertEquals(2, state.messages.size)
        val assistant = state.messages.last()
        assertEquals(MessageStatus.DELIVERED, assistant.status)
        assertEquals("Hello", (assistant.parts.first() as MessagePart.Text).text)
        assertEquals(7L, state.nextSeq)
    }

    @Test
    fun reducerMarksInterruptedAndFailed() {
        val sid = SessionId("s2")
        var state = reducer.emptyState()
        state = reducer.reduce(
            state,
            event(sid, 1, SessionEventType.ASSISTANT_STARTED, json.encodeToString(AssistantStartedPayload("a1")), 1)
        )
        state = reducer.reduce(
            state,
            event(sid, 2, SessionEventType.INTERRUPTED, json.encodeToString(InterruptedPayload("a1", "user")), 2)
        )
        assertEquals(MessageStatus.STOPPED, state.messages.single().status)
        val failure = AppErrors.of(ErrorCodes.STREAM_INTERRUPTED, "broken")
        state = reducer.reduce(
            state,
            event(sid, 3, SessionEventType.FAILED, json.encodeToString(FailedPayload("a1", failure)), 3)
        )
        assertEquals(MessageStatus.FAILED, state.messages.single().status)
        assertEquals(ErrorCodes.STREAM_INTERRUPTED, state.lastError?.code)
        assertTrue(state.lastError?.retriable == true)
    }

    @Test
    fun agentLoopStreamsAndPersistsText() = runTest {
        val store = InMemorySessionStore(clock = { 1L })
        val session = store.createSession("t", "m")
        val gateway = FakeGateway { request ->
            flow {
                emit(StreamEvent.Started(request.messageId))
                emit(StreamEvent.TextDelta(request.messageId, "Hello"))
                emit(StreamEvent.TextDelta(request.messageId, " world"))
                emit(StreamEvent.Completed(request.messageId, "stop"))
            }
        }
        val loop = DefaultAgentLoop(gateway, InMemoryToolRegistry(), DefaultToolExecutor(InMemoryToolRegistry()), store, windowMs = 10)
        val events = loop.start(session.id, LoopInput.UserMessage("hi")).toListCompat()
        assertTrue(events.any { it is StreamEvent.Completed })
        assertTrue(events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text } == "Hello world")
        val messages = store.messages(session.id)
        assertEquals(2, messages.size)
        assertEquals("Hello world", (messages.last().parts.first() as MessagePart.Text).text)
    }

    @Test
    fun agentLoopInterruptKeepsPartialContent() = runTest {
        val store = InMemorySessionStore(clock = { 1L })
        val session = store.createSession("t", "m")
        val gateway = FakeGateway { request ->
            flow {
                emit(StreamEvent.Started(request.messageId))
                emit(StreamEvent.TextDelta(request.messageId, "partial"))
                kotlinx.coroutines.delay(10_000)
                emit(StreamEvent.Completed(request.messageId, "stop"))
            }
        }
        val loop = DefaultAgentLoop(gateway, InMemoryToolRegistry(), DefaultToolExecutor(InMemoryToolRegistry()), store, windowMs = 5)
        val events = mutableListOf<StreamEvent>()
        val job = launch {
            loop.start(session.id, LoopInput.UserMessage("hi")).collect { event ->
                events.add(event)
                if (event is StreamEvent.TextDelta) {
                    loop.interrupt(session.id)
                }
            }
        }
        job.join()
        assertTrue(events.any { it is StreamEvent.Stopped })
        val assistant = store.messages(session.id).last()
        assertEquals(MessageStatus.STOPPED, assistant.status)
        assertTrue((assistant.parts.first() as MessagePart.Text).text.contains("partial"))
    }

    @Test
    fun agentLoopInterjectionStartsAnotherTurn() = runTest {
        val store = InMemorySessionStore(clock = { 1L })
        val session = store.createSession("t", "m")
        var calls = 0
        val gateway = FakeGateway { request ->
            calls++
            flow {
                emit(StreamEvent.Started(request.messageId))
                emit(StreamEvent.TextDelta(request.messageId, "turn-$calls"))
                emit(StreamEvent.Completed(request.messageId, "stop"))
            }
        }
        val loop = DefaultAgentLoop(gateway, InMemoryToolRegistry(), DefaultToolExecutor(InMemoryToolRegistry()), store, windowMs = 5)
        loop.interject(session.id, Interjection("more"))
        val events = loop.start(session.id, LoopInput.UserMessage("hi")).toListCompat()
        assertEquals(2, calls)
        assertTrue(events.filterIsInstance<StreamEvent.Completed>().size == 2)
        val messages = store.messages(session.id)
        assertTrue(messages.any { it.role == Role.USER && (it.parts.first() as MessagePart.Text).text == "more" })
    }

    @Test
    fun agentLoopExecutesToolAndContinues() = runTest {
        val store = InMemorySessionStore(clock = { 1L })
        val session = store.createSession("t", "m")
        val registry = InMemoryToolRegistry()
        registry.register(object : Tool {
            override val schema = ToolSchema(
                name = "echo",
                title = "Echo",
                description = "echo",
                inputSchema = JsonSchema("object")
            )

            override suspend fun execute(call: ToolCall, context: ToolContext): ToolResult =
                ToolResult(call.id, "{\"ok\":true}", false, null, 5L)
        })
        var calls = 0
        val gateway = FakeGateway { request ->
            calls++
            flow {
                emit(StreamEvent.Started(request.messageId))
                if (calls == 1) {
                    val callId = ToolCallId("c1")
                    emit(StreamEvent.ToolCallStarted(request.messageId, callId, "echo"))
                    emit(StreamEvent.ToolCallArgsDelta(request.messageId, callId, "{}"))
                    emit(StreamEvent.ToolCallFinished(request.messageId, callId))
                    emit(StreamEvent.Completed(request.messageId, "tool_calls"))
                } else {
                    emit(StreamEvent.TextDelta(request.messageId, "done"))
                    emit(StreamEvent.Completed(request.messageId, "stop"))
                }
            }
        }
        val loop = DefaultAgentLoop(gateway, registry, DefaultToolExecutor(registry), store, windowMs = 5)
        val events = loop.start(session.id, LoopInput.UserMessage("go")).toListCompat()
        assertEquals(2, calls)
        assertTrue(events.any { it is StreamEvent.ToolResultPart && !it.isError })
        val assistants = store.messages(session.id).filter { it.role == Role.ASSISTANT }
        assertTrue(assistants.any { message -> message.parts.any { it is MessagePart.ToolResult && !it.isError } })
        assertTrue(assistants.last().parts.any { it is MessagePart.Text && it.text == "done" })
    }

    @Test
    fun agentLoopEmitsFailureWhenGatewayThrows() = runTest {
        val store = InMemorySessionStore(clock = { 1L })
        val session = store.createSession("t", "m")
        val gateway = FakeGateway { throw IllegalStateException("network down") }
        val loop = DefaultAgentLoop(gateway, InMemoryToolRegistry(), DefaultToolExecutor(InMemoryToolRegistry()), store, windowMs = 5)
        val events = loop.start(session.id, LoopInput.UserMessage("hi")).toListCompat()
        val failed = events.filterIsInstance<StreamEvent.Failed>().single()
        assertEquals(ErrorCodes.STREAM_INTERRUPTED, failed.error.code)
        assertEquals(MessageStatus.FAILED, store.messages(session.id).last().status)
    }

    @Test
    fun tbdMapperReportsUnavailable() {
        val mapper = TbdDshMapper()
        assertEquals("0.0.0-tbd", mapper.protocolVersion)
        assertTrue(mapper.messageFromDsh("{}").isFailure)
        val thrown = runCatching { mapper.eventToDsh(StreamEvent.Started(MessageId("m1"))) }.exceptionOrNull()
        assertNotNull(thrown)
        assertTrue(thrown is DshMappingUnavailableException)
    }

    private fun event(sid: SessionId, seq: Long, type: SessionEventType, payload: String, timestamp: Long) =
        SessionEvent(seq, sid, type, payload, timestamp)

    private class FakeGateway(private val handler: (ModelRequest) -> Flow<StreamEvent>) : ModelGateway {
        override fun stream(request: ModelRequest): Flow<StreamEvent> = handler(request)
    }
}

private suspend fun kotlinx.coroutines.flow.Flow<StreamEvent>.toListCompat(): List<StreamEvent> {
    val result = mutableListOf<StreamEvent>()
    collect { result.add(it) }
    return result
}
