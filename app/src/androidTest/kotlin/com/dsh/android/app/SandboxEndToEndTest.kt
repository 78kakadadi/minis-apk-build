package com.dsh.android.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dsh.android.core.SandboxGrantRepository
import com.dsh.android.sandbox.SandboxClient
import com.dsh.android.sandbox.SandboxRequest
import com.dsh.android.sandbox.SandboxState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SandboxEndToEndTest {
    private class InMemoryGrants : SandboxGrantRepository {
        private val state = MutableStateFlow<Set<String>>(emptySet())

        override fun observeGrants(): Flow<Set<String>> = state

        override suspend fun grant(capability: String) {
            state.value = state.value + capability
        }

        override suspend fun revoke(capability: String) {
            state.value = state.value - capability
        }
    }

    @Test
    fun sandboxEndToEndFlow() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val grants = InMemoryGrants()
        val client = SandboxClient(context, grants)
        assertTrue(client.bind().isSuccess)
        assertEquals(SandboxState.READY, client.state.value)
        val info = client.portInfo.value
        assertTrue(info != null)
        assertEquals("0.1.0", info?.portVersion)
        val denied = client.invoke(
            SandboxRequest("t1", "port.selftest", "{\"echo\":\"hi\"}", listOf("session.read"), 5_000L)
        )
        assertFalse(denied.ok)
        assertEquals("DSH-E-4001", denied.error?.code)
        assertTrue(client.grant("session.read").isSuccess)
        val ok = client.invoke(
            SandboxRequest("t2", "port.selftest", "{\"echo\":\"hi\"}", listOf("session.read"), 5_000L)
        )
        assertTrue(ok.ok)
        assertTrue(ok.resultJson?.contains("\"echo\":\"hi\"") == true)
        val deniedStream = runCatching {
            client.stream(
                SandboxRequest("t3", "port.stream.echo", "{\"echo\":\"abc\"}", listOf("session.write"), 5_000L)
            ).toList()
        }
        assertTrue(deniedStream.isFailure)
        assertTrue(deniedStream.exceptionOrNull()?.message?.contains("capability denied") == true)
        assertTrue(client.grant("session.write").isSuccess)
        val chunks = client.stream(
            SandboxRequest("t4", "port.stream.echo", "{\"echo\":\"abcdef\"}", listOf("session.write"), 5_000L)
        ).toList()
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.last().isFinal)
        val capabilityStatuses = client.capabilities()
        assertTrue(capabilityStatuses.any { it.capability == "session.read" && it.granted })
        val stats = client.stats()
        assertEquals("0.1.0", stats.portVersion)
        assertTrue(client.revoke("session.read").isSuccess)
        val deniedAgain = client.invoke(
            SandboxRequest("t5", "port.selftest", "{}", listOf("session.read"), 5_000L)
        )
        assertEquals("DSH-E-4001", deniedAgain.error?.code)
        client.shutdown()
        val disabled = client.invoke(
            SandboxRequest("t6", "port.selftest", "{}", listOf("session.write"), 5_000L)
        )
        assertEquals("DSH-E-4010", disabled.error?.code)
        client.unbind()
    }
}
