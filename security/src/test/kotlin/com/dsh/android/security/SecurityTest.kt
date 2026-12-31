package com.dsh.android.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SecurityTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun redactorMasksSecretsInTextAndFields() {
        val redactor = RedactorImpl()
        val raw = "key sk-abcdefgh12345678 header Bearer abcdEFGH12345678 aws AKIA1234567890ABCDEF " +
            "private -----BEGIN RSA PRIVATE KEY-----secretbody-----END RSA PRIVATE KEY----- token=abc123"
        val masked = redactor.redact(raw)
        assertFalse(masked.contains("sk-abcdefgh"))
        assertFalse(masked.contains("abcdEFGH12345678"))
        assertFalse(masked.contains("AKIA1234567890ABCDEF"))
        assertFalse(masked.contains("secretbody"))
        assertFalse(masked.contains("abc123"))
        assertTrue(masked.contains("[REDACTED]"))
        val fields = redactor.redactFields(mapOf("apiKey" to "plain", "note" to "sk-zzzzzzzz9999"))
        assertTrue(fields["apiKey"] == "[REDACTED]")
        assertFalse(fields["note"]!!.contains("sk-zzzzzzzz"))
    }

    @Test
    fun redactorMasksExtraSecrets() {
        val redactor = RedactorImpl(extraSecrets = { listOf("my-very-secret") })
        val masked = redactor.redact("value is my-very-secret here")
        assertFalse(masked.contains("my-very-secret"))
    }

    @Test
    fun loggerRedactsAndRotatesFile() {
        val dir = temporaryFolder.newFolder("logs")
        val sink = FileLogSink(dir, maxBytes = 120L, maxFiles = 3)
        val logger = DefaultLogger(RedactorImpl(), sink, maxMemoryBytes = 200)
        logger.log("INFO", "test", "token sk-abcdefgh12345678", mapOf("authorization" to "Bearer xx", "safe" to "ok"))
        logger.log("WARN", "test", "second line with sk-1234567890abcdef", emptyMap())
        logger.log("ERROR", "test", "third line with sk-0987654321fedcba", emptyMap())
        val exported = logger.export(50, redacted = true)
        assertFalse(exported.contains("sk-abcdefgh"))
        assertFalse(exported.contains("sk-1234567890"))
        assertTrue(exported.contains("REDACTED"))
        val fileContent = sink.readAll().joinToString("\n")
        assertTrue(fileContent.contains("third line"))
        assertFalse(fileContent.contains("sk-0987654321"))
        val rotated = java.io.File(dir, "dsh.log.1")
        assertTrue(rotated.exists())
    }

    @Test
    fun loggerMemoryRingDropsOldLines() {
        val logger = DefaultLogger(RedactorImpl(), null, maxMemoryBytes = 200)
        logger.log("INFO", "t", "first-line-aaaaaaaaaaaaaaaaaaaaaaaaaaaa", emptyMap())
        logger.log("INFO", "t", "second-line-bbbbbbbbbbbbbbbbbbbbbbbbbbbb", emptyMap())
        val exported = logger.export(10, redacted = true)
        assertFalse(exported.contains("first-line"))
        assertTrue(exported.contains("second-line"))
    }
}
