package com.dsh.android.data

import java.io.File
import java.security.MessageDigest

sealed interface StoredPayload {
    data class Inline(val content: ByteArray) : StoredPayload

    data class External(val messageId: String, val sha256: String, val path: String) : StoredPayload
}

class LargeMessageStore(
    private val directory: File,
    private val thresholdBytes: Int = 64 * 1024
) {
    init {
        if (!directory.exists()) {
            directory.mkdirs()
        }
    }

    fun saveIfLarge(messageId: String, content: ByteArray): StoredPayload {
        if (content.size <= thresholdBytes) {
            return StoredPayload.Inline(content)
        }
        val file = File(directory, "${messageId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.bin")
        file.writeBytes(content)
        return StoredPayload.External(messageId, sha256Hex(content), file.absolutePath)
    }

    fun read(payload: StoredPayload): ByteArray = when (payload) {
        is StoredPayload.Inline -> payload.content
        is StoredPayload.External -> File(payload.path).readBytes()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
