package com.dsh.android.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LargeMessageStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun smallPayloadStaysInline() {
        val store = LargeMessageStore(temporaryFolder.newFolder("small"), thresholdBytes = 16)
        val payload = store.saveIfLarge("m1", ByteArray(8) { 1 })
        assertTrue(payload is StoredPayload.Inline)
        assertArrayEquals(ByteArray(8) { 1 }, store.read(payload))
    }

    @Test
    fun largePayloadIsWrittenToDiskWithChecksum() {
        val dir = temporaryFolder.newFolder("large")
        val store = LargeMessageStore(dir, thresholdBytes = 16)
        val bytes = ByteArray(64) { it.toByte() }
        val payload = store.saveIfLarge("m2", bytes)
        assertTrue(payload is StoredPayload.External)
        val external = payload as StoredPayload.External
        assertEquals(64, external.sha256.length)
        assertTrue(java.io.File(external.path).exists())
        assertArrayEquals(bytes, store.read(payload))
    }
}
