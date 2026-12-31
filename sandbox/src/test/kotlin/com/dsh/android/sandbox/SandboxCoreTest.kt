package com.dsh.android.sandbox

import com.dsh.android.sandbox.internal.BinaryGuard
import com.dsh.android.sandbox.internal.Capabilities
import com.dsh.android.sandbox.internal.CapabilityRegistry
import com.dsh.android.sandbox.internal.ForbiddenApiGuard
import com.dsh.android.sandbox.internal.LinuxCompatEngine
import com.dsh.android.sandbox.internal.PortManifest
import com.dsh.android.sandbox.internal.SandboxAuditLog
import com.dsh.android.sandbox.internal.SandboxErrors
import com.dsh.android.sandbox.internal.SandboxException
import com.dsh.android.sandbox.internal.SandboxFsGuard
import com.dsh.android.sandbox.internal.SandboxPackageLoader
import com.dsh.android.sandbox.internal.SandboxProtocol
import com.dsh.android.sandbox.internal.SandboxQuota
import com.dsh.android.sandbox.internal.SandboxRuntimeConfig
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SandboxCoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun builtInManifestMatchesPinnedDigest() {
        val manifest = SandboxPackageLoader.builtInManifest()
        assertEquals(SandboxProtocol.PORT_MANIFEST_SHA256, manifest.sha256())
        val verified = SandboxPackageLoader.verify(manifest, SandboxProtocol.PORT_MANIFEST_SHA256)
        assertEquals("0.1.0", verified.portVersion)
        assertEquals("1.0.0", verified.protocolVersion)
    }

    @Test
    fun tamperedManifestIsRejected() {
        val tampered = PortManifest(SandboxProtocol.PORT_NAME, "0.2.0", "1.0.0")
        val error = assertThrows(SandboxException::class.java) {
            SandboxPackageLoader.verify(tampered, tampered.sha256())
        }
        assertEquals(SandboxErrors.VERSION, error.code)
        val mismatch = assertThrows(SandboxException::class.java) {
            SandboxPackageLoader.verify(SandboxPackageLoader.builtInManifest(), "00")
        }
        assertEquals(SandboxErrors.VERSION, mismatch.code)
    }

    @Test
    fun protocolCompatibilityComparesMajorVersions() {
        assertTrue(SandboxPackageLoader.isCompatible("1.0.0", "1.4.2"))
        assertFalse(SandboxPackageLoader.isCompatible("1.0.0", "2.0.0"))
        assertFalse(SandboxPackageLoader.isCompatible("1.0.0", "not-a-version"))
    }

    @Test
    fun capabilitiesAreDefaultClosedAndRevocable() {
        val registry = CapabilityRegistry()
        assertEquals(10, registry.snapshot().size)
        val denied = assertThrows(SandboxException::class.java) {
            registry.requireAll(listOf(Capabilities.SESSION_READ))
        }
        assertEquals(SandboxErrors.CAP_DENIED, denied.code)
        registry.grant(Capabilities.SESSION_READ)
        registry.requireAll(listOf(Capabilities.SESSION_READ))
        registry.revoke(Capabilities.SESSION_READ)
        assertThrows(SandboxException::class.java) {
            registry.requireAll(listOf(Capabilities.SESSION_READ))
        }
        assertThrows(SandboxException::class.java) {
            registry.grant("unknown.capability")
        }
        assertTrue(Capabilities.isKnown("net.host:example.com"))
        assertFalse(Capabilities.isKnown("net.host:"))
    }

    @Test
    fun fsGuardBlocksTraversalAndAbsolutePaths() {
        val root = temporaryFolder.newFolder("sandbox-root")
        val guard = SandboxFsGuard(root)
        assertThrows(SandboxException::class.java) { guard.resolve("../evil.txt") }
        assertThrows(SandboxException::class.java) { guard.resolve("/etc/passwd") }
        assertThrows(SandboxException::class.java) { guard.resolve("a/../../evil.txt") }
        guard.writeText("nested/file.txt", "hello")
        assertEquals("hello", guard.readText("nested/file.txt"))
        assertTrue(guard.usageBytes() >= 5L)
    }

    @Test
    fun binaryGuardRejectsElfAndUnexpectedSharedObjects() {
        val root = temporaryFolder.newFolder("binary-root")
        File(root, "fake.elf").writeBytes(byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 0, 0))
        File(root, "libstranger.so").writeBytes(ByteArray(8))
        File(root, "note.txt").writeText("plain")
        val violations = BinaryGuard.scanDirectory(root)
        assertTrue(violations.any { it.startsWith("ELF:") })
        assertTrue(violations.any { it.startsWith("SO:") })
        val error = assertThrows(SandboxException::class.java) { BinaryGuard.assertSafe(root) }
        assertEquals(SandboxErrors.FORBIDDEN_BINARY, error.code)
        val whitelisted = BinaryGuard.scanDirectory(root, setOf("libstranger.so"))
        assertTrue(whitelisted.none { it.startsWith("SO:") })
    }

    @Test
    fun auditLogRecordsAndTrimsOldEntries() {
        val file = File(temporaryFolder.newFolder("audit"), "audit.jsonl")
        val log = SandboxAuditLog(file, maxBytes = 500, clock = { 42L })
        repeat(8) { index ->
            log.record("host", "session.read", "target-$index", "OK", "detail-$index")
        }
        val lines = log.lines()
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.size < 8)
        val last = Json.parseToJsonElement(lines.last()).jsonObject
        assertEquals("target-7", last["target"]?.jsonPrimitive?.content)
        assertEquals("host", last["caller"]?.jsonPrimitive?.content)
        assertEquals(1, log.last(1).size)
        assertEquals("OK", last["resultCode"]?.jsonPrimitive?.content)
    }

    @Test
    fun forbiddenApiGuardBlocksLinuxLaunchAndUnknownMethods() {
        val linux = assertThrows(SandboxException::class.java) {
            ForbiddenApiGuard.rejectLinuxBinaryLaunch("proot -0 /bin/dsh --version")
        }
        assertEquals(SandboxErrors.LINUX_BINARY, linux.code)
        ForbiddenApiGuard.rejectLinuxBinaryLaunch("echo safe")
        val unknown = assertThrows(SandboxException::class.java) {
            ForbiddenApiGuard.rejectUnknownMethod("exec", setOf("port.selftest"))
        }
        assertEquals(SandboxErrors.INVALID_REQUEST, unknown.code)
        val engine = LinuxCompatEngine(clock = { 99L })
        val unknownInvoke = assertThrows(SandboxException::class.java) { engine.invoke("shell.exec", "{}") }
        assertEquals(SandboxErrors.INVALID_REQUEST, unknownInvoke.code)
    }

    @Test
    fun linuxCompatEngineSelftestAndStream() = runBlocking {
        val engine = LinuxCompatEngine(clock = { 7L })
        val raw = engine.invoke("port.selftest", "{\"echo\":\"ping\"}")
        val parsed = Json.parseToJsonElement(raw).jsonObject
        assertEquals("ping", parsed["echo"]?.jsonPrimitive?.content)
        assertEquals(SandboxProtocol.PORT_VERSION, parsed["portVersion"]?.jsonPrimitive?.content)
        assertEquals("7", parsed["timestamp"]?.jsonPrimitive?.content)
        val chunks = mutableListOf<String>()
        engine.stream("port.stream.echo", "{\"echo\":\"hello world\"}") { chunk -> chunks.add(chunk) }
        assertTrue(chunks.size >= 2)
        val rebuilt = chunks.joinToString("") { chunk ->
            Json.parseToJsonElement(chunk).jsonObject["text"]?.jsonPrimitive?.content ?: ""
        }
        assertEquals("hello world", rebuilt)
        val error = assertThrows(SandboxException::class.java) {
            runBlocking { engine.stream("port.stream.other", "{}") { } }
        }
        assertEquals(SandboxErrors.INVALID_REQUEST, error.code)
    }
}

class SandboxQuotaTest {
    @Test
    fun perWindowLimitThrowsRateLimitAndRecovers() {
        val quota = SandboxQuota(SandboxRuntimeConfig(perWindowLimit = 2, dailyLimit = 100))
        quota.consume(1_000L)
        quota.consume(1_500L)
        val limited = assertThrows(SandboxException::class.java) { quota.consume(2_000L) }
        assertEquals(SandboxErrors.RATE_LIMIT, limited.code)
        assertEquals(2, quota.windowUsed(2_000L))
        assertEquals(1, quota.windowUsed(61_001L))
    }

    @Test
    fun dailyBudgetThrowsQuotaAndResetsNextDay() {
        val quota = SandboxQuota(SandboxRuntimeConfig(perWindowLimit = 10, dailyLimit = 2))
        quota.consume(0L)
        quota.consume(1_000L)
        val exhausted = assertThrows(SandboxException::class.java) { quota.consume(2_000L) }
        assertEquals(SandboxErrors.QUOTA, exhausted.code)
        quota.consume(SandboxQuota.DAY_MS + 1_000L)
        assertEquals(1, quota.dayUsed())
    }

    @Test
    fun selftestExposesRuntimeCaps() {
        val engine = LinuxCompatEngine(SandboxRuntimeConfig(memoryCapBytes = 256L, storageCapBytes = 512L))
        val response = Json.parseToJsonElement(engine.invoke("port.selftest", "{}")).jsonObject
        val runtime = response["runtime"]!!.jsonObject
        assertEquals("alpine", runtime["base"]!!.jsonPrimitive.content)
        assertEquals(256L, runtime["memoryCapBytes"]!!.jsonPrimitive.long)
        assertEquals(512L, runtime["storageCapBytes"]!!.jsonPrimitive.long)
    }
}
