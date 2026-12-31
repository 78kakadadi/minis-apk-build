package com.dsh.android.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap

class InMemorySessionStore(
    private val reducer: SessionReducer = SessionReducer(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { Ulid.next() }
) : SessionStore {
    private val states = MutableStateFlow<Map<String, SessionState>>(emptyMap())
    private val events = ConcurrentHashMap<String, MutableList<SessionEvent>>()

    override fun observeSessions(): Flow<List<Session>> =
        states.map { map -> map.values.map { it.session }.sortedByDescending { it.updatedAt } }

    override fun observeMessages(sessionId: SessionId): Flow<List<Message>> =
        states.map { it[sessionId.value]?.messages ?: emptyList() }

    override suspend fun getSession(sessionId: SessionId): Session? = states.value[sessionId.value]?.session

    override suspend fun createSession(title: String, modelRef: String?): Session {
        val now = clock()
        val session = Session(
            id = SessionId(idGenerator()),
            title = title,
            createdAt = now,
            updatedAt = now,
            modelRef = modelRef,
            status = SessionStatus.ACTIVE,
            pinned = false
        )
        appendSessionEvent(session.id, SessionEventType.SESSION_CREATED, encodePayload(SessionCreatedPayload(session)), now)
        return session
    }

    override suspend fun append(event: SessionEvent): Long {
        val list = events.computeIfAbsent(event.sessionId.value) { mutableListOf() }
        val currentState = states.value[event.sessionId.value] ?: reducer.emptyState()
        val seq = if (event.seq > 0L) event.seq else currentState.nextSeq
        val stored = event.copy(seq = seq)
        synchronized(list) {
            list.add(stored)
        }
        val newState = reducer.reduce(currentState, stored)
        states.value = states.value + (event.sessionId.value to newState)
        return seq
    }

    override suspend fun loadEvents(sessionId: SessionId): List<SessionEvent> =
        events[sessionId.value]?.toList() ?: emptyList()

    override suspend fun messages(sessionId: SessionId): List<Message> =
        states.value[sessionId.value]?.messages ?: emptyList()

    override suspend fun deleteSession(sessionId: SessionId) {
        events.remove(sessionId.value)
        states.value = states.value - sessionId.value
    }

    private suspend fun appendSessionEvent(sessionId: SessionId, type: SessionEventType, payloadJson: String, timestamp: Long) {
        append(SessionEvent(seq = 0L, sessionId = sessionId, type = type, payloadJson = payloadJson, timestamp = timestamp))
    }
}
