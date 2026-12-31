package com.dsh.android.core

import kotlinx.serialization.json.Json
import java.security.SecureRandom

object DshJson {
    val instance: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
        explicitNulls = false
    }
}

object Ulid {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private val random = SecureRandom()

    fun next(timestamp: Long = System.currentTimeMillis()): String {
        val chars = CharArray(26)
        var time = timestamp
        for (i in 9 downTo 0) {
            chars[i] = ALPHABET[(time and 31L).toInt()]
            time = time ushr 5
        }
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        var bitBuffer = 0
        var bitCount = 0
        var index = 10
        for (b in bytes) {
            bitBuffer = (bitBuffer shl 8) or (b.toInt() and 0xFF)
            bitCount += 8
            while (bitCount >= 5 && index < 26) {
                bitCount -= 5
                chars[index] = ALPHABET[(bitBuffer ushr bitCount) and 31]
                index++
            }
        }
        return String(chars)
    }
}
