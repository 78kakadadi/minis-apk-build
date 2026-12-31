package com.dsh.android.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ToolsAndStreamingTest {
    private fun schema(name: String, risk: ToolRisk = ToolRisk.SAFE) =
        ToolSchema(name = name, title = name, description = name, inputSchema = JsonSchema("object"), risk = risk)

    @Test
    fun toolRetriesRetriableFailureThenSucceeds() = runTest {
        val attempts = AtomicInteger()
        val registry = InMemoryToolRegistry()
        registry.register(object : Tool {
            override val schema = schema("flaky")

            override suspend fun execute(call: ToolCall, context: ToolContext): ToolResult {
                val attempt = attempts.incrementAndGet()
                if (attempt < 3) {
                    error("boom")
                }
                return ToolResult(call.id, "ok", false, null, 1L)
            }
        })
        val delays = mutableListOf<Long>()
        val executor = DefaultToolExecutor(
            registry = registry,
            delayFn = { delays.add(it) },
            retryPolicyFactory = { ExponentialBackoffRetryPolicy(maxAttempts = 3, baseMs = 10, maxMs = 100, jitterRatio = 0.0) }
        )
        val outcome = executor.execute(ToolCall(ToolCallId("c1"), "flaky", "{}"), ToolPolicy(maxAttempts = 3))
        assertTrue(outcome is ToolOutcome.Success)
        assertEquals(3, attempts.get())
        assertEquals(listOf(10L, 20L), delays)
    }

    @Test
    fun toolTimeoutReturnsTimeoutError() = runTest {
        val registry = InMemoryToolRegistry()
        registry.register(object : Tool {
            override val schema = schema("slow")

            override suspend fun execute(call: ToolCall, context: ToolContext): ToolResult {
                delay(5_000)
                return ToolResult(call.id, "late", false, null, 5_000)
            }
        })
        val executor = DefaultToolExecutor(registry, delayFn = {}, retryPolicyFactory = { ExponentialBackoffRetryPolicy(maxAttempts = 1) })
        val outcome = executor.execute(ToolCall(ToolCallId("c2"), "slow", "{}"), ToolPolicy(timeoutMs = 20, maxAttempts = 1))
        assertTrue(outcome is ToolOutcome.Failure)
        val failure = outcome as ToolOutcome.Failure
        assertEquals(ErrorCodes.TOOL_TIMEOUT, failure.error.code)
        assertEquals(1, failure.attempts)
    }

    @Test
    fun toolCircuitBreakerOpensAfterThreshold() = runTest {
        val registry = InMemoryToolRegistry()
        registry.register(object : Tool {
            override val schema = schema("broken")

            override suspend fun execute(call: ToolCall, context: ToolContext): ToolResult = error("always")
        })
        var now = 0L
        val executor = DefaultToolExecutor(
            registry = registry,
            delayFn = {},
            retryPolicyFactory = { ExponentialBackoffRetryPolicy(maxAttempts = 1) },
            breakerFactory = { DefaultCircuitBreaker(failureThreshold = 2, openDurationMs = 1_000, clock = { now }) }
        )
        val policy = ToolPolicy(maxAttempts = 1)
        val first = executor.execute(ToolCall(ToolCallId("1"), "broken", "{}"), policy)
        val second = executor.execute(ToolCall(ToolCallId("2"), "broken", "{}"), policy)
        val third = executor.execute(ToolCall(ToolCallId("3"), "broken", "{}"), policy)
        assertTrue(first is ToolOutcome.Failure)
        assertTrue(second is ToolOutcome.Failure)
        assertTrue(third is ToolOutcome.Failure)
        assertEquals(ErrorCodes.TOOL_CIRCUIT_OPEN, (third as ToolOutcome.Failure).error.code)
        now = 2_000L
        val fourth = executor.execute(ToolCall(ToolCallId("4"), "broken", "{}"), policy)
        assertEquals(ErrorCodes.TOOL_EXECUTION_FAILED, (fourth as ToolOutcome.Failure).error.code)
    }

    @Test
    fun dangerousToolNeedsConfirmation() = runTest {
        val registry = InMemoryToolRegistry()
        registry.register(object : Tool {
            override val schema = schema("rm", ToolRisk.DANGER)

            override suspend fun execute(call: ToolCall, context: ToolContext): ToolResult =
                ToolResult(call.id, "done", false, null, 1L)
        })
        val executor = DefaultToolExecutor(registry)
        val call = ToolCall(ToolCallId("c"), "rm", "{}")
        assertEquals(ToolOutcome.Denied, executor.execute(call, ToolPolicy(maxAttempts = 1), null))
        assertEquals(ToolOutcome.Denied, executor.execute(call, ToolPolicy(maxAttempts = 1)) { false })
        val approved = executor.execute(call, ToolPolicy(maxAttempts = 1)) { true }
        assertTrue(approved is ToolOutcome.Success)
    }

    @Test
    fun missingToolReturnsNotFound() = runTest {
        val executor = DefaultToolExecutor(InMemoryToolRegistry())
        val outcome = executor.execute(ToolCall(ToolCallId("x"), "absent", "{}"), ToolPolicy(maxAttempts = 1))
        assertEquals(ErrorCodes.TOOL_NOT_FOUND, (outcome as ToolOutcome.Failure).error.code)
    }

    @Test
    fun streamAggregatorMergesTextWithinWindow() = runTest {
        val id = MessageId("m1")
        val upstream = flow {
            emit(StreamEvent.Started(id))
            emit(StreamEvent.TextDelta(id, "a"))
            delay(5)
            emit(StreamEvent.TextDelta(id, "b"))
            delay(5)
            emit(StreamEvent.TextDelta(id, "c"))
            emit(StreamEvent.Completed(id, "stop"))
        }
        val events = mutableListOf<StreamEvent>()
        StreamAggregator().aggregate(upstream, windowMs = 50).collect { events.add(it) }
        assertEquals(3, events.size)
        assertEquals("abc", (events[1] as StreamEvent.TextDelta).text)
        assertTrue(events[2] is StreamEvent.Completed)
    }

    @Test
    fun replayUsesVirtualClock() = runTest {
        val store = InMemorySessionStore(clock = { 0L })
        val session = store.createSession("s", null)
        val sid = session.id
        store.append(SessionEvent(0, sid, SessionEventType.USER_MESSAGE, DshJson.instance.encodeToString(UserMessagePayload("u1", "one")), 0))
        store.append(SessionEvent(0, sid, SessionEventType.ASSISTANT_STARTED, DshJson.instance.encodeToString(AssistantStartedPayload("a1")), 100))
        store.append(SessionEvent(0, sid, SessionEventType.ASSISTANT_COMPLETED, DshJson.instance.encodeToString(AssistantCompletedPayload("a1", "stop")), 300))
        val delays = mutableListOf<Long>()
        val engine = DefaultReplayEngine(store, delayFn = { delays.add(it) })
        val steps = mutableListOf<ReplayStep>()
        engine.replay(sid, 2.0).collect { steps.add(it) }
        assertEquals(4, steps.size)
        assertEquals(listOf(50L, 100L), delays)
        assertEquals(3, steps.last().index)
    }

    @Test
    fun ulidHasExpectedShape() {
        val first = Ulid.next(1_000L)
        val second = Ulid.next(1_000L)
        assertEquals(26, first.length)
        assertEquals(first.substring(0, 10), second.substring(0, 10))
        assertTrue(first != second)
    }

    @Test
    fun schemaBuilderCreatesRequiredFields() {
        val schema = JsonSchemaBuilder().obj {
            string("name", description = "name", required = true)
            number("count")
        }
        assertEquals("object", schema.type)
        assertEquals(listOf("name"), schema.required)
        assertEquals("string", schema.properties["name"]?.type)
        assertTrue(!schema.additionalProperties)
    }
}
