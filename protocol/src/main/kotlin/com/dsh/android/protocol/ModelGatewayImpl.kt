package com.dsh.android.protocol

import com.dsh.android.core.AppError
import com.dsh.android.core.AppErrors
import com.dsh.android.core.ErrorCodes
import com.dsh.android.core.ModelGateway
import com.dsh.android.core.ModelRequest
import com.dsh.android.core.StreamEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.coroutines.coroutineContext

@Serializable
data class WireMessage(val role: String, val content: String)

@Serializable
data class WireModelRequest(
    val model: String,
    val stream: Boolean = true,
    val messages: List<WireMessage>,
    val tools: List<String>
)

class OkHttpModelGateway(
    private val baseUrl: String,
    private val client: OkHttpClient = HttpClients.streaming(),
    private val headersProvider: () -> Map<String, String> = { emptyMap() },
    private val firstTokenTimeoutMs: Long = 10_000L,
    private val idleTimeoutMs: Long = 30_000L,
    private val json: Json = com.dsh.android.core.DshJson.instance
) : ModelGateway {
    override fun stream(request: ModelRequest): Flow<StreamEvent> = channelFlow {
        val call = client.newCall(buildRequest(request))
        val handle = coroutineContext.job.invokeOnCompletion { call.cancel() }
        val lines = Channel<String>(Channel.UNLIMITED)
        val reader = launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val code = when (response.code) {
                            401, 403 -> ErrorCodes.PROVIDER_AUTH_FAILED
                            in 400..499 -> ErrorCodes.HTTP_CLIENT_ERROR
                            else -> ErrorCodes.HTTP_SERVER_ERROR
                        }
                        lines.send(HTTP_ERROR_PREFIX + code)
                        return@use
                    }
                    val source = response.body?.source()
                    if (source == null) {
                        lines.send(HTTP_ERROR_PREFIX + ErrorCodes.STREAM_INTERRUPTED)
                        return@use
                    }
                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        lines.send(line)
                    }
                    lines.close()
                }
            } catch (cancel: CancellationException) {
                lines.close(cancel)
                throw cancel
            } catch (error: Exception) {
                lines.close(error)
            }
        }
        val parser = DefaultStreamParser()
        var firstEvent = true
        var completed = false
        try {
            while (true) {
                val result = if (firstEvent) {
                    withTimeoutOrNull(firstTokenTimeoutMs) { lines.receiveCatching() }
                } else {
                    withTimeoutOrNull(idleTimeoutMs) { lines.receiveCatching() }
                }
                if (result == null) {
                    call.cancel()
                    send(StreamEvent.Failed(request.messageId, timeoutError(firstEvent)))
                    return@channelFlow
                }
                val line = result.getOrNull()
                if (line == null) {
                    if (result.isClosed) {
                        if (!completed && isActive) {
                            send(
                                StreamEvent.Failed(
                                    request.messageId,
                                    AppErrors.of(ErrorCodes.STREAM_INTERRUPTED, "stream closed before completion")
                                )
                            )
                        }
                        return@channelFlow
                    }
                    send(StreamEvent.Failed(request.messageId, transportError(result.exceptionOrNull())))
                    return@channelFlow
                }
                if (line.startsWith(HTTP_ERROR_PREFIX)) {
                    val code = line.removePrefix(HTTP_ERROR_PREFIX)
                    send(StreamEvent.Failed(request.messageId, AppErrors.of(code, "provider http error")))
                    return@channelFlow
                }
                val events = try {
                    parser.parseLine(line)
                } catch (error: StreamParseException) {
                    send(StreamEvent.Failed(request.messageId, AppErrors.of(ErrorCodes.SSE_PARSE_ERROR, error.message ?: "parse error")))
                    return@channelFlow
                }
                if (events.isNotEmpty()) {
                    firstEvent = false
                    events.forEach { event ->
                        val mapped = WireCodec.withMessageId(event, request.messageId)
                        if (mapped is StreamEvent.Completed) {
                            completed = true
                        }
                        send(mapped)
                    }
                }
            }
        } catch (cancel: CancellationException) {
            call.cancel()
            throw cancel
        } finally {
            call.cancel()
            reader.cancel()
            handle.dispose()
        }
    }

    private fun timeoutError(firstEvent: Boolean): AppError =
        if (firstEvent) {
            AppErrors.of(ErrorCodes.STREAM_FIRST_TOKEN_TIMEOUT, "first token timeout")
        } else {
            AppErrors.of(ErrorCodes.STREAM_INTERRUPTED, "stream idle timeout")
        }

    private fun transportError(error: Throwable?): AppError =
        AppErrors.of(ErrorCodes.NETWORK_UNAVAILABLE, error?.message ?: "stream transport error")

    private fun buildRequest(request: ModelRequest): Request {
        val wire = WireModelRequest(
            model = request.modelId,
            stream = request.stream,
            messages = request.messages.map { message ->
                WireMessage(
                    role = message.role.name.lowercase(),
                    content = message.parts.filterIsInstance<com.dsh.android.core.MessagePart.Text>().joinToString("\n") { it.text }
                )
            },
            tools = request.tools.map { it.name }
        )
        val body = json.encodeToString(wire).toRequestBody(JSON_MEDIA_TYPE)
        val builder = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/stream")
            .header("Accept", "text/event-stream")
            .post(body)
        headersProvider().forEach { (key, value) -> builder.header(key, value) }
        return builder.build()
    }

    private companion object {
        const val HTTP_ERROR_PREFIX = "__HTTP_ERROR__"
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
