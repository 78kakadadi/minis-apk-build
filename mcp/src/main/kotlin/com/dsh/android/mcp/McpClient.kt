package com.dsh.android.mcp

import com.dsh.android.core.DshJson
import com.dsh.android.core.ErrorCodes
import com.dsh.android.core.Ulid
import com.dsh.android.protocol.HttpClients
import com.dsh.android.protocol.JsonRpcRequest
import com.dsh.android.protocol.JsonRpcResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class McpException(val code: String, message: String, val rpcCode: Int? = null) : Exception(message)

@Serializable
data class McpToolDefinition(
    val name: String,
    val description: String = "",
    val inputSchema: JsonElement? = null
)

@Serializable
data class McpContent(val type: String = "text", val text: String? = null)

@Serializable
data class McpToolCallResult(val content: List<McpContent> = emptyList(), val isError: Boolean = false)

class McpHttpClient(
    private val baseUrl: String,
    private val client: OkHttpClient = HttpClients.default(),
    private val headerProvider: () -> Map<String, String> = { emptyMap() },
    private val timeoutMs: Long = 30_000L,
    private val idGenerator: () -> String = { Ulid.next() },
    private val initialProtocolVersion: String = "2024-11-05",
    private val json: Json = DshJson.instance
) {
    @Volatile
    private var sessionId: String? = null

    @Volatile
    private var negotiatedProtocolVersion: String = initialProtocolVersion

    fun currentSessionId(): String? = sessionId

    fun negotiatedProtocolVersion(): String = negotiatedProtocolVersion

    fun resetSession() {
        sessionId = null
    }

    suspend fun initialize(clientName: String = "dsh-android", clientVersion: String = "v0.1.1-beta"): JsonObject {
        val params = buildJsonObject {
            put("protocolVersion", negotiatedProtocolVersion)
            putJsonObject("clientInfo") {
                put("name", clientName)
                put("version", clientVersion)
            }
            putJsonObject("capabilities") {
                putJsonObject("tools") {
                }
            }
        }
        val result = request("initialize", params, includeSession = false, captureSession = true)
        val resultObject = result?.jsonObject ?: JsonObject(emptyMap())
        val negotiated = resultObject["protocolVersion"]?.jsonPrimitive?.contentOrNull
        if (negotiated != null) {
            negotiatedProtocolVersion = negotiated
        }
        notify("notifications/initialized", null)
        return resultObject
    }

    suspend fun listTools(): List<McpToolDefinition> {
        val result = request("tools/list", buildJsonObject { }, includeSession = true)
        val resultObject = result?.jsonObject ?: throw McpException(
            ErrorCodes.MCP_PROTOCOL_ERROR,
            "empty tools/list result"
        )
        val array = resultObject["tools"] as? JsonArray ?: JsonArray(emptyList())
        return array.map { element ->
            val obj = element.jsonObject
            val name = obj["name"]?.jsonPrimitive?.contentOrNull
                ?: throw McpException(ErrorCodes.MCP_PROTOCOL_ERROR, "tool without name")
            McpToolDefinition(
                name = name,
                description = obj["description"]?.jsonPrimitive?.contentOrNull ?: "",
                inputSchema = obj["inputSchema"]
            )
        }
    }

    suspend fun callTool(name: String, arguments: JsonObject = buildJsonObject { }): McpToolCallResult {
        val params = buildJsonObject {
            put("name", name)
            put("arguments", arguments)
        }
        val result = request("tools/call", params, includeSession = true)
        val resultObject = result?.jsonObject ?: throw McpException(
            ErrorCodes.MCP_PROTOCOL_ERROR,
            "empty tools/call result"
        )
        val contentArray = resultObject["content"] as? JsonArray
        val content = contentArray?.map { item ->
            val obj = item.jsonObject
            McpContent(
                type = obj["type"]?.jsonPrimitive?.contentOrNull ?: "text",
                text = obj["text"]?.jsonPrimitive?.contentOrNull
            )
        } ?: emptyList()
        val isError = resultObject["isError"]?.jsonPrimitive?.booleanOrNull ?: false
        return McpToolCallResult(content = content, isError = isError)
    }

    suspend fun ping(): Boolean {
        request("ping", null, includeSession = true)
        return true
    }

    suspend fun cancel(requestId: String, reason: String = "cancelled") {
        runCatching {
            notify(
                "notifications/cancelled",
                buildJsonObject {
                    put("requestId", requestId)
                    put("reason", reason)
                }
            )
        }
    }

    suspend fun close() {
        resetSession()
    }

    private suspend fun notify(method: String, params: JsonElement?) {
        val body = json.encodeToString(JsonRpcRequest(id = null, method = method, params = params))
        executePost(body, expectResponse = false, captureSession = false)
    }

    private suspend fun request(
        method: String,
        params: JsonElement?,
        includeSession: Boolean,
        captureSession: Boolean = false
    ): JsonElement? {
        val requestId = idGenerator()
        val body = json.encodeToString(JsonRpcRequest(id = requestId, method = method, params = params))
        val responseBody = executePost(
            body = body,
            expectResponse = true,
            captureSession = captureSession,
            includeSession = includeSession
        )
        val parsed = parseResponse(responseBody, requestId)
        val rpcError = parsed.error
        if (rpcError != null) {
            throw McpException(ErrorCodes.MCP_PROTOCOL_ERROR, rpcError.message, rpcError.code)
        }
        return parsed.result
    }

    private suspend fun executePost(
        body: String,
        expectResponse: Boolean,
        captureSession: Boolean,
        includeSession: Boolean = true
    ): String {
        val builder = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/message")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
        val currentSession = sessionId
        if (includeSession && currentSession != null) {
            builder.header("Mcp-Session-Id", currentSession)
        }
        headerProvider().forEach { (key, value) -> builder.header(key, value) }
        val call = client.newCall(builder.build())
        val response = try {
            withTimeout(timeoutMs) {
                awaitResponse(call)
            }
        } catch (timeout: TimeoutCancellationException) {
            call.cancel()
            throw McpException(ErrorCodes.MCP_TIMEOUT, "MCP request timeout")
        } catch (cancel: CancellationException) {
            call.cancel()
            throw cancel
        } catch (error: IOException) {
            throw McpException(ErrorCodes.MCP_UNAVAILABLE, error.message ?: "MCP transport failed")
        }
        response.use { res ->
            if (captureSession) {
                val header = res.header("Mcp-Session-Id")
                if (header != null) {
                    sessionId = header
                }
            }
            if (res.code == 404 || (res.code == 400 && expectResponse)) {
                resetSession()
                throw McpException(ErrorCodes.MCP_UNAVAILABLE, "MCP session expired")
            }
            if (!res.isSuccessful) {
                throw McpException(ErrorCodes.MCP_UNAVAILABLE, "MCP HTTP ${res.code}")
            }
            val payload = withContext(Dispatchers.IO) { res.body?.string() ?: "" }
            return if (expectResponse) {
                val contentType = res.header("Content-Type") ?: ""
                if (contentType.contains("text/event-stream")) {
                    extractSsePayload(payload)
                } else {
                    payload
                }
            } else {
                ""
            }
        }
    }

    private suspend fun awaitResponse(call: Call): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) {
                    continuation.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (continuation.isActive) {
                    continuation.resume(response)
                } else {
                    response.close()
                }
            }
        })
    }

    private fun extractSsePayload(body: String): String {
        val payload = StringBuilder()
        var found: String? = null
        body.split("\n").forEach { line ->
            if (line.isEmpty()) {
                if (payload.isNotEmpty()) {
                    found = payload.toString()
                    payload.setLength(0)
                }
            } else if (line.startsWith("data:")) {
                if (payload.isNotEmpty()) {
                    payload.append('\n')
                }
                payload.append(line.removePrefix("data:").removePrefix(" "))
            }
        }
        if (payload.isNotEmpty()) {
            found = payload.toString()
        }
        return found ?: throw McpException(ErrorCodes.MCP_PROTOCOL_ERROR, "MCP SSE response without data")
    }

    private fun parseResponse(body: String, requestId: String): JsonRpcResponse {
        val response = try {
            json.decodeFromString<JsonRpcResponse>(body)
        } catch (error: Exception) {
            throw McpException(ErrorCodes.MCP_PROTOCOL_ERROR, "invalid MCP response: ${error.message}")
        }
        if (response.id != null && response.id != requestId) {
            throw McpException(ErrorCodes.MCP_PROTOCOL_ERROR, "MCP response id mismatch")
        }
        return response
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

class McpSession(
    private val client: McpHttpClient,
    private val maxReconnectAttempts: Int = 1,
    private val delayFn: suspend (Long) -> Unit = { delay(it) }
) {
    var tools: List<McpToolDefinition> = emptyList()
        private set

    var connected: Boolean = false
        private set

    suspend fun connect(): JsonObject {
        val info = client.initialize()
        tools = client.listTools()
        connected = true
        return info
    }

    suspend fun refreshTools(): List<McpToolDefinition> {
        val refreshed = client.listTools()
        tools = refreshed
        return refreshed
    }

    suspend fun callTool(name: String, arguments: JsonObject = buildJsonObject { }): McpToolCallResult = try {
        client.callTool(name, arguments)
    } catch (error: McpException) {
        if (error.code == ErrorCodes.MCP_UNAVAILABLE && maxReconnectAttempts > 0) {
            reconnect()
            client.callTool(name, arguments)
        } else {
            throw error
        }
    }

    suspend fun reconnect() {
        connected = false
        client.resetSession()
        delayFn(10L)
        connect()
    }

    suspend fun close() {
        client.close()
        connected = false
    }
}

object McpToolMapper {
    fun toolName(serverId: String, toolName: String): String = "mcp:${serverId.take(8)}:$toolName".take(64)

    fun description(definition: McpToolDefinition): String = definition.description.take(1024)

    fun rpcErrorToCode(errorCode: Int): String = when (errorCode) {
        -32700, -32600, -32601, -32602, -32603 -> ErrorCodes.MCP_PROTOCOL_ERROR
        else -> ErrorCodes.MCP_PROTOCOL_ERROR
    }
}
