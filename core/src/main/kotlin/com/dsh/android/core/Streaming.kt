package com.dsh.android.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withTimeoutOrNull

class StreamAggregator {
    fun aggregate(upstream: Flow<StreamEvent>, windowMs: Long = 50L): Flow<StreamEvent> = channelFlow {
        val input = upstream.produceIn(this)
        try {
            while (true) {
                val first = input.receiveCatching().getOrNull() ?: break
                if (first is StreamEvent.TextDelta) {
                    val builder = StringBuilder(first.text)
                    val messageId = first.messageId
                    var pending: StreamEvent? = null
                    while (true) {
                        val received = withTimeoutOrNull(windowMs) { input.receiveCatching() }
                        if (received == null) {
                            break
                        }
                        val event = received.getOrNull() ?: break
                        if (event is StreamEvent.TextDelta && event.messageId == messageId) {
                            builder.append(event.text)
                        } else {
                            pending = event
                            break
                        }
                    }
                    send(StreamEvent.TextDelta(messageId, builder.toString()))
                    if (pending != null) {
                        send(pending)
                    }
                } else {
                    send(first)
                }
            }
        } finally {
            input.cancel()
        }
    }
}

data class ReplayStep(
    val index: Int,
    val event: SessionEvent,
    val displayText: String?,
    val durationMs: Long
)

interface ReplayEngine {
    fun replay(sessionId: SessionId, speed: Double): Flow<ReplayStep>
}

class DefaultReplayEngine(
    private val store: SessionStore,
    private val delayFn: suspend (Long) -> Unit = { delay(it) }
) : ReplayEngine {
    override fun replay(sessionId: SessionId, speed: Double): Flow<ReplayStep> = flow {
        val events = store.loadEvents(sessionId)
        val factor = speed.coerceIn(0.1, 8.0)
        var previousTimestamp = events.firstOrNull()?.timestamp ?: 0L
        events.forEachIndexed { index, event ->
            val delta = (event.timestamp - previousTimestamp).coerceAtLeast(0L)
            val scaled = (delta / factor).toLong()
            if (scaled > 0L) {
                delayFn(scaled)
            }
            previousTimestamp = event.timestamp
            emit(ReplayStep(index, event, extractText(event), scaled))
        }
    }

    private fun extractText(event: SessionEvent): String? = when (event.type) {
        SessionEventType.ASSISTANT_DELTA -> runCatching {
            DshJson.instance.decodeFromString<AssistantDeltaPayload>(event.payloadJson).text
        }.getOrNull()
        SessionEventType.USER_MESSAGE, SessionEventType.INTERJECTION -> runCatching {
            DshJson.instance.decodeFromString<UserMessagePayload>(event.payloadJson).text
        }.getOrNull()
        else -> null
    }
}
