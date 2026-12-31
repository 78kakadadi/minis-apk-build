package com.dsh.android.mcp

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class McpClientTest {
    private fun sse(json: String): String = "event: message\ndata: $json\n\n"

    private fun response(id: String, result: String): String =
        sse("""{"jsonrpc":"2.0","id":"$id","result":$result}""")

    @Test
    fun initializeListCallAndPing() = runBlocking {
        val server = MockWebServer()
        val sessionHeaderSeen = AtomicReference<String?>(null)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                val root = Json.parseToJsonElement(body).jsonObject
                val method = root["method"]?.jsonPrimitive?.contentOrNull
                val id = root["id"]?.jsonPrimitive?.contentOrNull ?: ""
                return when (method) {
                    "initialize" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setHeader("Mcp-Session-Id", "sess-1")
                        .setBody(response(id, """{"protocolVersion":"2024-11-05","capabilities":{"tools":{}},"serverInfo":{"name":"mock","version":"1"}}"""))
                    "notifications/initialized", "notifications/cancelled" -> MockResponse().setResponseCode(202)
                    "tools/list" -> {
                        sessionHeaderSeen.set(request.getHeader("Mcp-Session-Id"))
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "text/event-stream")
                            .setBody(response(id, """{"tools":[{"name":"echo","description":"Echo tool","inputSchema":{"type":"object"}}]}"""))
                    }
                    "tools/call" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(
                            response(
                                id,
                                """{"content":[{"type":"text","text":"ok"}],"isError":false}"""
                            )
                        )
                    "ping" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(response(id, "{}"))
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }
        server.start()
        val client = McpHttpClient(server.url("/").toString(), timeoutMs = 2_000L)
        val session = McpSession(client, delayFn = { })
        val info = session.connect()
        assertEquals("2024-11-05", info["protocolVersion"]?.jsonPrimitive?.contentOrNull)
        assertEquals("sess-1", client.currentSessionId())
        assertEquals("sess-1", sessionHeaderSeen.get())
        assertEquals(1, session.tools.size)
        assertEquals("echo", session.tools.single().name)
        val result = session.callTool("echo", buildJsonObject { put("text", "hi") })
        assertEquals("ok", result.content.single().text)
        assertTrue(client.ping())
        client.cancel("req-1")
        server.shutdown()
    }

    @Test
    fun rpcErrorMapsToProtocolError() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val root = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                val id = root["id"]?.jsonPrimitive?.contentOrNull ?: ""
                val method = root["method"]?.jsonPrimitive?.contentOrNull
                return if (method == "initialize") {
                    MockResponse()
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(response(id, """{"protocolVersion":"2024-11-05","capabilities":{}}"""))
                } else {
                    MockResponse()
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(sse("""{"jsonrpc":"2.0","id":"$id","error":{"code":-32601,"message":"method not found"}}"""))
                }
            }
        }
        server.start()
        val client = McpHttpClient(server.url("/").toString(), timeoutMs = 2_000L)
        client.initialize()
        val error = runCatching { client.listTools() }.exceptionOrNull()
        server.shutdown()
        assertTrue(error is McpException)
        val mcp = error as McpException
        assertEquals(com.dsh.android.core.ErrorCodes.MCP_PROTOCOL_ERROR, mcp.code)
        assertEquals(-32601, mcp.rpcCode)
    }

    @Test
    fun requestTimeoutReturnsMcpTimeout() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val root = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                val id = root["id"]?.jsonPrimitive?.contentOrNull ?: ""
                val method = root["method"]?.jsonPrimitive?.contentOrNull
                return when (method) {
                    "initialize" -> MockResponse()
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(response(id, """{"protocolVersion":"2024-11-05","capabilities":{}}"""))
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    else -> MockResponse()
                        .setHeader("Content-Type", "text/event-stream")
                        .setHeadersDelay(2, TimeUnit.SECONDS)
                        .setBody(response(id, "{}"))
                }
            }
        }
        server.start()
        val client = McpHttpClient(server.url("/").toString(), timeoutMs = 400L)
        client.initialize()
        val error = runCatching { client.ping() }.exceptionOrNull()
        server.shutdown()
        assertTrue(error is McpException)
        assertEquals(com.dsh.android.core.ErrorCodes.MCP_TIMEOUT, (error as McpException).code)
    }

    @Test
    fun sessionReconnectsAfterExpiry() = runBlocking {
        val server = MockWebServer()
        val callCount = AtomicInteger()
        val sessionCounter = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val root = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                val id = root["id"]?.jsonPrimitive?.contentOrNull ?: ""
                val method = root["method"]?.jsonPrimitive?.contentOrNull
                return when (method) {
                    "initialize" -> {
                        val session = "sess-${sessionCounter.incrementAndGet()}"
                        MockResponse()
                            .setHeader("Content-Type", "text/event-stream")
                            .setHeader("Mcp-Session-Id", session)
                            .setBody(response(id, """{"protocolVersion":"2024-11-05","capabilities":{}}"""))
                    }
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    "tools/list" -> MockResponse()
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(response(id, """{"tools":[{"name":"echo","description":"echo"}]}"""))
                    "tools/call" -> {
                        val count = callCount.incrementAndGet()
                        if (count == 1) {
                            MockResponse().setResponseCode(404)
                        } else {
                            MockResponse()
                                .setHeader("Content-Type", "text/event-stream")
                                .setBody(response(id, """{"content":[{"type":"text","text":"recovered"}]}"""))
                        }
                    }
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }
        server.start()
        val client = McpHttpClient(server.url("/").toString(), timeoutMs = 2_000L)
        val session = McpSession(client, maxReconnectAttempts = 1, delayFn = { })
        session.connect()
        val result = session.callTool("echo")
        server.shutdown()
        assertEquals("recovered", result.content.single().text)
        assertEquals("sess-2", client.currentSessionId())
        assertEquals(2, callCount.get())
    }

    @Test
    fun toolNameMappingTruncatesToSixtyFour() {
        val name = McpToolMapper.toolName("server-identifier", "a".repeat(100))
        assertEquals(64, name.length)
        assertTrue(name.startsWith("mcp:server-i:"))
    }

    private fun emptyObject(): JsonObject = JsonObject(emptyMap())
}
