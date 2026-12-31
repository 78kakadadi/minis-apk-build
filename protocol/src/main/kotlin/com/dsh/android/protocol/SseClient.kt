package com.dsh.android.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

object HttpClients {
    fun streaming(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    fun default(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
}

data class SseRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val lastEventId: String? = null
)

sealed interface SseFrame {
    data class Event(val id: String?, val type: String?, val data: String) : SseFrame

    data class Retry(val millis: Long) : SseFrame
}

class SseClient(
    private val client: OkHttpClient,
    private val maxRetries: Int = 3,
    private val backoffMs: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L),
    private val sleeper: suspend (Long) -> Unit = { delay(it) }
) {
    fun connect(request: SseRequest): Flow<SseFrame> = channelFlow {
        var lastEventId = request.lastEventId
        var serverRetryMs: Long? = null
        var attempt = 0
        while (isActive) {
            val call = client.newCall(buildRequest(request, lastEventId))
            val handle = coroutineContext.job.invokeOnCompletion { call.cancel() }
            var opened = false
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("SSE HTTP ${response.code}")
                    }
                    opened = true
                    val source = response.body?.source() ?: throw IOException("empty SSE body")
                    val data = StringBuilder()
                    var eventId: String? = null
                    var eventType: String? = null
                    while (isActive) {
                        val line = source.readUtf8Line() ?: break
                        when {
                            line.isEmpty() -> {
                                if (data.isNotEmpty()) {
                                    if (eventId != null) {
                                        lastEventId = eventId
                                    }
                                    send(SseFrame.Event(eventId, eventType, data.toString()))
                                }
                                data.setLength(0)
                                eventId = null
                                eventType = null
                            }
                            line.startsWith(":") -> Unit
                            line.startsWith("data:") -> {
                                if (data.isNotEmpty()) {
                                    data.append('\n')
                                }
                                data.append(line.removePrefix("data:").removePrefix(" "))
                            }
                            line.startsWith("id:") -> eventId = line.removePrefix("id:").trim()
                            line.startsWith("event:") -> eventType = line.removePrefix("event:").trim()
                            line.startsWith("retry:") -> {
                                val millis = line.removePrefix("retry:").trim().toLongOrNull()
                                if (millis != null && millis >= 0L) {
                                    serverRetryMs = millis
                                    send(SseFrame.Retry(millis))
                                }
                            }
                        }
                    }
                }
                if (opened && isActive) {
                    return@channelFlow
                }
                if (!isActive) {
                    throw CancellationException("cancelled")
                }
                throw IOException("SSE closed before open")
            } catch (cancel: CancellationException) {
                call.cancel()
                throw cancel
            } catch (error: IOException) {
                call.cancel()
                if (!isActive) {
                    throw CancellationException("cancelled")
                }
                attempt++
                if (attempt > maxRetries) {
                    throw error
                }
                val backoff = backoffMs.getOrElse(attempt - 1) { backoffMs.lastOrNull() ?: 1_000L }
                val wait = minOf(maxOf(backoff, serverRetryMs ?: 0L), 30_000L)
                sleeper(wait)
            } finally {
                handle.dispose()
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun buildRequest(request: SseRequest, lastEventId: String?): Request {
        val builder = Request.Builder()
            .url(request.url)
            .header("Accept", "text/event-stream")
        request.headers.forEach { (key, value) -> builder.header(key, value) }
        if (lastEventId != null) {
            builder.header("Last-Event-ID", lastEventId)
        }
        return builder.build()
    }
}
