package com.dsh.android.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dsh.android.core.AssistantCompletedPayload
import com.dsh.android.core.AssistantDeltaPayload
import com.dsh.android.core.AssistantStartedPayload
import com.dsh.android.core.DshJson
import com.dsh.android.core.SessionEvent
import com.dsh.android.core.SessionEventType
import com.dsh.android.core.SessionId
import com.dsh.android.core.UserMessagePayload
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomSessionStoreTest {
    private lateinit var database: DshDatabase
    private lateinit var store: RoomSessionStore
    private val json = DshJson.instance

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DshDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        store = RoomSessionStore(database, clock = { 100L }, idGenerator = { "session-1" })
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun appendEventsRebuildsSessionAndMessages() = runBlocking {
        val session = store.createSession("first", "model-a")
        val sid = session.id
        assertEquals(SessionId("session-1"), sid)
        store.append(
            SessionEvent(
                0L, sid, SessionEventType.USER_MESSAGE, json.encodeToString(UserMessagePayload("u1", "hello")), 101L
            )
        )
        store.append(
            SessionEvent(
                0L, sid, SessionEventType.ASSISTANT_STARTED, json.encodeToString(AssistantStartedPayload("a1")), 102L
            )
        )
        store.append(
            SessionEvent(
                0L,
                sid,
                SessionEventType.ASSISTANT_DELTA,
                json.encodeToString(AssistantDeltaPayload("a1", "text", "Hi ")),
                103L
            )
        )
        store.append(
            SessionEvent(
                0L,
                sid,
                SessionEventType.ASSISTANT_DELTA,
                json.encodeToString(AssistantDeltaPayload("a1", "text", "there")),
                104L
            )
        )
        store.append(
            SessionEvent(
                0L,
                sid,
                SessionEventType.ASSISTANT_COMPLETED,
                json.encodeToString(AssistantCompletedPayload("a1", "stop")),
                105L
            )
        )
        val messages = store.messages(sid)
        assertEquals(2, messages.size)
        assertEquals("Hi there", (messages.last().parts.first() as com.dsh.android.core.MessagePart.Text).text)
        val loadedSession = store.getSession(sid)
        assertNotNull(loadedSession)
        assertEquals("first", loadedSession?.title)
        val sessions = store.observeSessions().first()
        assertEquals(1, sessions.size)
        val observedMessages = store.observeMessages(sid).first()
        assertEquals(2, observedMessages.size)
        val events = store.loadEvents(sid)
        assertEquals(6, events.size)
        assertEquals(6L, events.last().seq)
    }

    @Test
    fun deleteSessionRemovesAllRows() = runBlocking {
        val session = store.createSession("to-delete", null)
        store.append(
            SessionEvent(
                0L,
                session.id,
                SessionEventType.USER_MESSAGE,
                json.encodeToString(UserMessagePayload("u1", "x")),
                200L
            )
        )
        store.deleteSession(session.id)
        assertNull(store.getSession(session.id))
        assertTrue(store.messages(session.id).isEmpty())
        assertTrue(store.loadEvents(session.id).isEmpty())
    }
}
