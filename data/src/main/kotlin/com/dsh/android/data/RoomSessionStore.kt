package com.dsh.android.data

import androidx.room.withTransaction
import com.dsh.android.core.AppError
import com.dsh.android.core.DshJson
import com.dsh.android.core.Message
import com.dsh.android.core.MessageId
import com.dsh.android.core.MessagePart
import com.dsh.android.core.MessageStatus
import com.dsh.android.core.Role
import com.dsh.android.core.Session
import com.dsh.android.core.SessionEvent
import com.dsh.android.core.SessionEventType
import com.dsh.android.core.SessionId
import com.dsh.android.core.SessionReducer
import com.dsh.android.core.SessionState
import com.dsh.android.core.SessionStatus
import com.dsh.android.core.SessionStore
import com.dsh.android.core.Ulid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

class RoomSessionStore(
    private val database: DshDatabase,
    private val reducer: SessionReducer = SessionReducer(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { Ulid.next() }
) : SessionStore {
    private val json = DshJson.instance

    override fun observeSessions(): Flow<List<Session>> =
        database.sessionDao().observeAll().map { list -> list.map { it.toModel() } }

    override fun observeMessages(sessionId: SessionId): Flow<List<Message>> =
        database.messageDao().observeBySession(sessionId.value).map { list -> list.map { it.toModel() } }

    override suspend fun getSession(sessionId: SessionId): Session? = withContext(Dispatchers.IO) {
        database.sessionDao().findById(sessionId.value)?.toModel()
    }

    override suspend fun createSession(title: String, modelRef: String?): Session = withContext(Dispatchers.IO) {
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
        val payload = json.encodeToString(com.dsh.android.core.SessionCreatedPayload(session))
        append(
            SessionEvent(
                seq = 0L,
                sessionId = session.id,
                type = SessionEventType.SESSION_CREATED,
                payloadJson = payload,
                timestamp = now
            )
        )
        session
    }

    override suspend fun append(event: SessionEvent): Long = withContext(Dispatchers.IO) {
        database.withTransaction {
            val eventDao = database.sessionEventDao()
            val seq = if (event.seq > 0L) event.seq else (eventDao.maxSeq(event.sessionId.value) ?: 0L) + 1L
            eventDao.insert(
                SessionEventEntity(
                    sessionId = event.sessionId.value,
                    seq = seq,
                    type = event.type.name,
                    payloadJson = event.payloadJson,
                    timestamp = event.timestamp
                )
            )
            val stored = event.copy(seq = seq)
            val allEvents = eventDao.findBySession(event.sessionId.value).map { it.toModel() }
            var state: SessionState = reducer.emptyState()
            allEvents.forEach { item -> state = reducer.reduce(state, item) }
            if (state.session.id.value.isNotEmpty()) {
                database.sessionDao().upsert(state.session.toEntity())
            }
            database.messageDao().deleteBySession(event.sessionId.value)
            database.messageDao().insertAll(state.messages.map { it.toEntity() })
            seq
        }
    }

    override suspend fun loadEvents(sessionId: SessionId): List<SessionEvent> = withContext(Dispatchers.IO) {
        database.sessionEventDao().findBySession(sessionId.value).map { it.toModel() }
    }

    override suspend fun messages(sessionId: SessionId): List<Message> = withContext(Dispatchers.IO) {
        database.messageDao().findBySession(sessionId.value).map { it.toModel() }
    }

    override suspend fun deleteSession(sessionId: SessionId) = withContext(Dispatchers.IO) {
        database.withTransaction {
            database.sessionEventDao().deleteBySession(sessionId.value)
            database.messageDao().deleteBySession(sessionId.value)
            database.sessionDao().delete(sessionId.value)
        }
    }

    private fun SessionEntity.toModel(): Session = Session(
        id = SessionId(id),
        title = title,
        createdAt = createdAt,
        updatedAt = updatedAt,
        modelRef = modelRef,
        status = runCatching { SessionStatus.valueOf(status) }.getOrDefault(SessionStatus.ACTIVE),
        pinned = pinned
    )

    private fun Session.toEntity(): SessionEntity = SessionEntity(
        id = id.value,
        title = title,
        createdAt = createdAt,
        updatedAt = updatedAt,
        modelRef = modelRef,
        status = status.name,
        pinned = pinned
    )

    private fun MessageEntity.toModel(): Message {
        val parts = runCatching { json.decodeFromString<List<MessagePart>>(partsJson) }.getOrDefault(emptyList())
        val error = if (errorCode != null) {
            AppError(
                code = errorCode,
                message = errorMessage ?: "",
                retriable = errorRetriable ?: false
            )
        } else {
            null
        }
        return Message(
            id = MessageId(id),
            sessionId = SessionId(sessionId),
            role = runCatching { Role.valueOf(role) }.getOrDefault(Role.USER),
            parts = parts,
            createdAt = createdAt,
            status = runCatching { MessageStatus.valueOf(status) }.getOrDefault(MessageStatus.DELIVERED),
            error = error
        )
    }

    private fun Message.toEntity(): MessageEntity = MessageEntity(
        id = id.value,
        sessionId = sessionId.value,
        role = role.name,
        status = status.name,
        partsJson = json.encodeToString(parts),
        createdAt = createdAt,
        errorCode = error?.code,
        errorMessage = error?.message,
        errorRetriable = error?.retriable
    )

    private fun SessionEventEntity.toModel(): SessionEvent = SessionEvent(
        seq = seq,
        sessionId = SessionId(sessionId),
        type = runCatching { SessionEventType.valueOf(type) }.getOrDefault(SessionEventType.REPLAY_MARKER),
        payloadJson = payloadJson,
        timestamp = timestamp
    )
}
