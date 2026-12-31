package com.dsh.android.protocol

import com.dsh.android.core.MessageId
import com.dsh.android.core.SessionId
import com.dsh.android.core.StreamEvent
import com.dsh.android.core.ToolCallId
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class WireProtocolTest {
    @Test
    fun wireCodecRoundTripsAllEvents() {
        val id = MessageId("m1")
        val callId = ToolCallId("c1")
        val events = listOf(
            StreamEvent.Started(id),
            StreamEvent.TextDelta(id, "hi"),
            StreamEvent.ThinkingDelta(id, "think"),
            StreamEvent.ToolCallStarted(id, callId, "echo"),
            StreamEvent.ToolCallArgsDelta(id, callId, "{}"),
            StreamEvent.ToolCallFinished(id, callId),
            StreamEvent.ToolResultPart(id, callId, "echo", "{\"ok\":true}", false, null, 4L),
            StreamEvent.Usage(id, 3L, 5L),
            StreamEvent.Completed(id, "stop"),
            StreamEvent.Stopped(id, "user"),
            StreamEvent.Failed(id, com.dsh.android.core.AppErrors.of(com.dsh.android.core.ErrorCodes.STREAM_INTERRUPTED, "x"))
        )
        events.forEach { original ->
            val encoded = WireCodec.encode(original)
            val decoded = WireCodec.decode(encoded)
            assertEquals(original, decoded)
        }
    }

    @Test
    fun parserHandlesMultiLineDataAndComments() {
        val parser = DefaultStreamParser()
        assertTrue(parser.parseLine(": keepalive").isEmpty())
        assertTrue(parser.parseLine("event: message").isEmpty())
        assertTrue(parser.parseLine("id: 5").isEmpty())
        assertTrue(parser.parseLine("data: {\"type\":\"text_delta\",\"messageId\":\"m1\",").isEmpty())
        assertTrue(parser.parseLine("data: \"text\":\"hello\"}").isEmpty())
        val events = parser.parseLine("")
        assertEquals(1, events.size)
        assertEquals(StreamEvent.TextDelta(MessageId("m1"), "hello"), events.single())
        assertTrue(parser.parseLine("").isEmpty())
    }

    @Test
    fun parserRejectsUnknownType() {
        val parser = DefaultStreamParser()
        parser.parseLine("data: {\"type\":\"mystery\",\"messageId\":\"m1\"}")
        assertThrows(StreamParseException::class.java) { parser.parseLine("") }
    }

    @Test
    fun sseClientReconnectsAfterFailureAndEmitsRetryAndEvents() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("retry: 55\nid: 9\ndata: hello\n\n")
        )
        server.start()
        val sleeps = mutableListOf<Long>()
        val client = SseClient(
            client = HttpClients.streaming(),
            maxRetries = 3,
            backoffMs = listOf(1000L, 2000L, 4000L, 8000L),
            sleeper = { sleeps.add(it) }
        )
        val frames = mutableListOf<SseFrame>()
        val flow = client.connect(SseRequest(server.url("/events").toString(), mapOf("X-Test" to "1"), "last-1"))
        kotlinx.coroutines.runBlocking {
            flow.collect { frames.add(it) }
        }
        server.shutdown()
        assertEquals(listOf(1000L), sleeps)
        assertEquals(2, server.requestCount)
        val firstRequest = server.takeRequest()
        assertEquals("1", firstRequest.getHeader("X-Test"))
        assertEquals("last-1", firstRequest.getHeader("Last-Event-ID"))
        assertTrue(frames.any { it is SseFrame.Retry && it.millis == 55L })
        val event = frames.filterIsInstance<SseFrame.Event>().single()
        assertEquals("9", event.id)
        assertEquals("hello", event.data)
    }

    @Test
    fun sseClientFailsAfterMaxRetries() {
        val server = MockWebServer()
        repeat(3) { server.enqueue(MockResponse().setResponseCode(503)) }
        server.start()
        val sleeps = mutableListOf<Long>()
        val client = SseClient(HttpClients.streaming(), maxRetries = 2, backoffMs = listOf(5L, 10L), sleeper = { sleeps.add(it) })
        val result = runCatching {
            kotlinx.coroutines.runBlocking {
                client.connect(SseRequest(server.url("/e").toString())).collect { }
            }
        }
        server.shutdown()
        assertTrue(result.isFailure)
        assertEquals(listOf(5L, 10L), sleeps)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun modelGatewayStreamsEventsAndRewritesMessageId() {
        val server = MockWebServer()
        val body = buildString {
            append("data: ").append(WireCodec.encode(StreamEvent.Started(MessageId("wire")))).append("\n\n")
            append("data: ").append(WireCodec.encode(StreamEvent.TextDelta(MessageId("wire"), "Hi"))).append("\n\n")
            append("data: ").append(WireCodec.encode(StreamEvent.Completed(MessageId("wire"), "stop"))).append("\n\n")
        }
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "text/event-stream").setBody(body))
        server.start()
        val gateway = OkHttpModelGateway(server.url("/").toString(), headersProvider = { mapOf("Authorization" to "Bearer test") })
        val request = com.dsh.android.core.ModelRequest(
            sessionId = com.dsh.android.core.SessionId("s1"),
            messageId = MessageId("local"),
            profileId = "p",
            modelId = "demo",
            messages = emptyList(),
            tools = emptyList()
        )
        val events = mutableListOf<StreamEvent>()
        kotlinx.coroutines.runBlocking { gateway.stream(request).collect { events.add(it) } }
        val recorded = server.takeRequest()
        assertEquals("Bearer test", recorded.getHeader("Authorization"))
        assertTrue(recorded.body.readUtf8().contains("\"model\":\"demo\""))
        server.shutdown()
        assertEquals(3, events.size)
        assertTrue(events.all { it.messageId == MessageId("local") })
        assertEquals("Hi", (events[1] as StreamEvent.TextDelta).text)
    }

    @Test
    fun modelGatewayMapsAuthFailure() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(401))
        server.start()
        val gateway = OkHttpModelGateway(server.url("/").toString())
        val request = com.dsh.android.core.ModelRequest(
            SessionId("s1"), MessageId("m1"), "p", "demo", emptyList(), emptyList()
        )
        val events = mutableListOf<StreamEvent>()
        kotlinx.coroutines.runBlocking { gateway.stream(request).collect { events.add(it) } }
        server.shutdown()
        val failed = events.filterIsInstance<StreamEvent.Failed>().single()
        assertEquals(com.dsh.android.core.ErrorCodes.PROVIDER_AUTH_FAILED, failed.error.code)
    }

    @Test
    fun modelGatewayTimesOutFirstToken() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setHeadersDelay(2, TimeUnit.SECONDS)
                .setBody("data: {}\n\n")
        )
        server.start()
        val gateway = OkHttpModelGateway(server.url("/").toString(), firstTokenTimeoutMs = 100L)
        val request = com.dsh.android.core.ModelRequest(
            SessionId("s1"), MessageId("m1"), "p", "demo", emptyList(), emptyList()
        )
        val events = mutableListOf<StreamEvent>()
        kotlinx.coroutines.runBlocking { gateway.stream(request).collect { events.add(it) } }
        server.shutdown()
        val failed = events.filterIsInstance<StreamEvent.Failed>().single()
        assertEquals(com.dsh.android.core.ErrorCodes.STREAM_FIRST_TOKEN_TIMEOUT, failed.error.code)
    }

    @Test
    fun modelGatewayReportsParseError() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"type\":\"unknown\"}\n\n")
        )
        server.start()
        val gateway = OkHttpModelGateway(server.url("/").toString())
        val request = com.dsh.android.core.ModelRequest(
            SessionId("s1"), MessageId("m1"), "p", "demo", emptyList(), emptyList()
        )
        val events = mutableListOf<StreamEvent>()
        kotlinx.coroutines.runBlocking { gateway.stream(request).collect { events.add(it) } }
        server.shutdown()
        val failed = events.filterIsInstance<StreamEvent.Failed>().single()
        assertEquals(com.dsh.android.core.ErrorCodes.SSE_PARSE_ERROR, failed.error.code)
    }
}
