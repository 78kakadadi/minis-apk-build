package com.dsh.android.sandbox.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Path
import java.security.MessageDigest
import java.util.ArrayDeque

object SandboxErrors {
    const val CAP_DENIED = "DSH-E-4001"
    const val OOM = "DSH-E-4002"
    const val TIMEOUT = "DSH-E-4003"
    const val QUOTA = "DSH-E-4004"
    const val BUSY = "DSH-E-4005"
    const val RATE_LIMIT = "DSH-E-4006"
    const val VERSION = "DSH-E-4007"
    const val FORBIDDEN_BINARY = "DSH-E-4008"
    const val LINUX_BINARY = "DSH-E-4009"
    const val DISABLED = "DSH-E-4010"
    const val CRASHED = "DSH-E-4011"
    const val INVALID_REQUEST = "DSH-E-4012"
    const val DEAD = "DSH-E-4013"
    const val NETWORK_DENIED = "DSH-E-4014"
    const val NOT_READY = "DSH-E-4015"

    val retriableCodes: Set<String> = setOf(BUSY, RATE_LIMIT, NOT_READY, CRASHED, OOM, TIMEOUT, QUOTA)
}

class SandboxException(
    val code: String,
    message: String,
    val retriable: Boolean = code in SandboxErrors.retriableCodes
) : Exception(message)

object SandboxProtocol {
    const val HOST_PROTOCOL_VERSION = "1.0.0"
    const val PORT_NAME = "DSH Linux 版 Android 移植版（兼容实现（非官方移植））"
    const val PORT_VERSION = "0.1.0"
    const val PORT_PROTOCOL_VERSION = "1.0.0"
    const val PORT_MANIFEST_SHA256 = "4847840a7bbce6ebe6694d2e936b70510aaca578fea21bb345d1b020d3d692a3"
    const val MAX_MEMORY_MB = 256
    const val MAX_CONCURRENT_TASKS = 4
    const val MAX_PARAMS_BYTES = 256 * 1024
    const val MAX_RESULT_BYTES = 512 * 1024
}

object Capabilities {
    const val SESSION_READ = "session.read"
    const val SESSION_WRITE = "session.write"
    const val MODEL_INVOKE = "model.invoke"
    const val TOOL_INVOKE = "tool.invoke"
    const val MCP_CALL = "mcp.call"
    const val FILE_READ = "file.read:scoped"
    const val FILE_WRITE = "file.write:scoped"
    const val NET_HOST_PREFIX = "net.host:"
    const val SHARE_CREATE = "share.create"
    const val NOTIFY_POST = "notify.post"
    const val NET_HOST_ANY = "net.host:<host>"

    val fixed: List<String> = listOf(
        SESSION_READ,
        SESSION_WRITE,
        MODEL_INVOKE,
        TOOL_INVOKE,
        MCP_CALL,
        FILE_READ,
        FILE_WRITE,
        SHARE_CREATE,
        NOTIFY_POST
    )

    val all: List<String> = fixed + NET_HOST_ANY

    val descriptions: Map<String, String> = mapOf(
        SESSION_READ to "读取沙盒内会话数据",
        SESSION_WRITE to "写入沙盒内会话数据",
        MODEL_INVOKE to "经宿主代理发起模型调用",
        TOOL_INVOKE to "经宿主白名单工具调用",
        MCP_CALL to "经宿主代理调用 MCP 工具",
        FILE_READ to "读取沙盒作用域文件",
        FILE_WRITE to "写入沙盒作用域文件",
        NET_HOST_ANY to "向指定主机发起出站请求",
        SHARE_CREATE to "请求宿主生成加密分享",
        NOTIFY_POST to "请求宿主发送通知"
    )

    fun isKnown(capability: String): Boolean {
        if (capability in all) {
            return true
        }
        if (capability.startsWith(NET_HOST_PREFIX)) {
            val host = capability.removePrefix(NET_HOST_PREFIX)
            return host.isNotBlank() && !host.contains(' ')
        }
        return false
    }

    fun descriptionOf(capability: String): String =
        descriptions[capability] ?: if (capability.startsWith(NET_HOST_PREFIX)) descriptions[NET_HOST_ANY] ?: "" else ""
}

data class CapabilityView(
    val capability: String,
    val description: String,
    val granted: Boolean,
    val lastUsedAt: Long?
)

class CapabilityRegistry {
    private val granted = linkedSetOf<String>()
    private val lastUsed = mutableMapOf<String, Long>()

    fun grant(capability: String) {
        if (!Capabilities.isKnown(capability)) {
            throw SandboxException(SandboxErrors.INVALID_REQUEST, "unknown capability: $capability")
        }
        granted.add(capability)
    }

    fun revoke(capability: String) {
        granted.remove(capability)
    }

    fun sync(grants: Set<String>) {
        granted.clear()
        grants.forEach { if (Capabilities.isKnown(it)) granted.add(it) }
    }

    fun isGranted(capability: String): Boolean = capability in granted

    fun requireAll(capabilities: List<String>) {
        val missing = capabilities.firstOrNull { !isGranted(it) }
        if (missing != null) {
            throw SandboxException(SandboxErrors.CAP_DENIED, "capability denied: $missing")
        }
    }

    fun markUsed(capability: String, timestamp: Long) {
        lastUsed[capability] = timestamp
    }

    fun snapshot(): List<CapabilityView> = Capabilities.all.map { capability ->
        CapabilityView(
            capability = capability,
            description = Capabilities.descriptionOf(capability),
            granted = isGranted(capability),
            lastUsedAt = lastUsed[capability]
        )
    }

    fun grantedSet(): Set<String> = granted.toSet()
}

data class SandboxRuntimeConfig(
    val memoryCapBytes: Long = 512L * 1024 * 1024,
    val storageCapBytes: Long = 1L * 1024 * 1024 * 1024,
    val perWindowLimit: Int = 120,
    val dailyLimit: Int = 2_000
)

class SandboxQuota(
    private val config: SandboxRuntimeConfig = SandboxRuntimeConfig(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val window = ArrayDeque<Long>()
    private var dayAnchor = 0L
    private var dayCount = 0

    fun consume(timestamp: Long = clock()) {
        if (timestamp - dayAnchor >= DAY_MS) {
            dayAnchor = if (dayAnchor == 0L) timestamp else dayAnchor + DAY_MS
            dayCount = 0
        }
        if (dayCount >= config.dailyLimit) {
            throw SandboxException(SandboxErrors.QUOTA, "daily invocation budget exhausted")
        }
        while (window.isNotEmpty() && timestamp - window.first() >= WINDOW_MS) {
            window.removeFirst()
        }
        if (window.size >= config.perWindowLimit) {
            throw SandboxException(SandboxErrors.RATE_LIMIT, "per-minute invocation limit reached")
        }
        window.addLast(timestamp)
        dayCount++
    }

    fun windowUsed(timestamp: Long = clock()): Int {
        while (window.isNotEmpty() && timestamp - window.first() >= WINDOW_MS) {
            window.removeFirst()
        }
        return window.size
    }

    fun dayUsed(): Int = dayCount

    companion object {
        const val WINDOW_MS = 60_000L
        const val DAY_MS = 24L * 60 * 60 * 1000L
    }
}

data class PortManifest(
    val portName: String,
    val portVersion: String,
    val protocolVersion: String
) {
    fun canonical(): String =
        "{\"portName\":\"$portName\",\"portVersion\":\"$portVersion\",\"protocolVersion\":\"$protocolVersion\"}"

    fun sha256(): String = sha256Hex(canonical().toByteArray(Charsets.UTF_8))
}

fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
}

object SandboxPackageLoader {
    fun builtInManifest(): PortManifest = PortManifest(
        portName = SandboxProtocol.PORT_NAME,
        portVersion = SandboxProtocol.PORT_VERSION,
        protocolVersion = SandboxProtocol.PORT_PROTOCOL_VERSION
    )

    fun verify(manifest: PortManifest, expectedDigest: String): PortManifest {
        if (manifest.sha256() != expectedDigest || expectedDigest != SandboxProtocol.PORT_MANIFEST_SHA256) {
            throw SandboxException(SandboxErrors.VERSION, "port manifest digest mismatch")
        }
        return manifest
    }

    fun major(version: String): Int = version.substringBefore('.').toIntOrNull() ?: -1

    fun isCompatible(hostProtocolVersion: String, portProtocolVersion: String): Boolean {
        val hostMajor = major(hostProtocolVersion)
        val portMajor = major(portProtocolVersion)
        return hostMajor >= 0 && hostMajor == portMajor
    }
}

class SandboxFsGuard(rootDirectory: File) {
    private val root: Path = rootDirectory.toPath().toAbsolutePath().normalize()

    fun resolve(relativePath: String): Path {
        if (relativePath.isBlank() || relativePath.startsWith("/") || relativePath.contains('\u0000')) {
            throw SandboxException(SandboxErrors.INVALID_REQUEST, "invalid sandbox path")
        }
        val candidate = root.resolve(relativePath).normalize()
        if (!candidate.startsWith(root)) {
            throw SandboxException(SandboxErrors.INVALID_REQUEST, "path escapes sandbox")
        }
        return candidate
    }

    fun writeText(relativePath: String, text: String): Long {
        val target = resolve(relativePath)
        target.parent?.toFile()?.mkdirs()
        target.toFile().writeText(text)
        return target.toFile().length()
    }

    fun readText(relativePath: String): String = resolve(relativePath).toFile().readText()

    fun usageBytes(): Long = root.toFile().walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

class SandboxAuditLog(
    private val file: File,
    private val maxBytes: Int = 2 * 1024 * 1024,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    init {
        file.parentFile?.mkdirs()
    }

    @Synchronized
    fun record(caller: String, capability: String, target: String, resultCode: String, detail: String = "") {
        val entry = buildJsonObject {
            put("timestamp", clock())
            put("caller", caller)
            put("capability", capability)
            put("target", target)
            put("resultCode", resultCode)
            put("detail", detail)
        }.toString()
        val bytes = (entry + "\n").toByteArray(Charsets.UTF_8)
        if (file.exists() && file.length() + bytes.size > maxBytes) {
            trim(bytes.size)
        }
        file.appendBytes(bytes)
    }

    private fun trim(incomingBytes: Int) {
        val lines = file.readLines().filter { it.isNotBlank() }
        val kept = ArrayDeque<String>()
        var size = 0L
        for (line in lines) {
            val lineBytes = (line + "\n").toByteArray(Charsets.UTF_8).size.toLong()
            while (kept.isNotEmpty() && size + lineBytes + incomingBytes > maxBytes) {
                val removed = kept.removeFirst()
                size -= (removed + "\n").toByteArray(Charsets.UTF_8).size.toLong()
            }
            if (size + lineBytes + incomingBytes > maxBytes) {
                continue
            }
            kept.addLast(line)
            size += lineBytes
        }
        file.writeText(kept.joinToString("\n") + if (kept.isEmpty()) "" else "\n")
    }

    @Synchronized
    fun lines(): List<String> = if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()

    @Synchronized
    fun last(count: Int): List<String> = lines().takeLast(count.coerceAtLeast(0))
}

object BinaryGuard {
    fun scanDirectory(root: File, whitelistSo: Set<String> = emptySet()): List<String> {
        if (!root.exists()) {
            return emptyList()
        }
        val violations = mutableListOf<String>()
        root.walkTopDown().filter { it.isFile }.forEach { file ->
            if (isElf(file)) {
                violations.add("ELF:" + file.relativeTo(root).path)
            }
            if (file.name.endsWith(".so") && file.name !in whitelistSo) {
                violations.add("SO:" + file.relativeTo(root).path)
            }
        }
        return violations
    }

    fun assertSafe(root: File, whitelistSo: Set<String> = emptySet()) {
        val violations = scanDirectory(root, whitelistSo)
        if (violations.isNotEmpty()) {
            throw SandboxException(
                SandboxErrors.FORBIDDEN_BINARY,
                "forbidden binary in sandbox: " + violations.joinToString(",")
            )
        }
    }

    fun isElf(file: File): Boolean {
        if (!file.isFile || file.length() < 4) {
            return false
        }
        val header = ByteArray(4)
        file.inputStream().use { input -> if (input.read(header) < 4) return false }
        return header[0] == 0x7F.toByte() &&
            header[1] == 'E'.code.toByte() &&
            header[2] == 'L'.code.toByte() &&
            header[3] == 'F'.code.toByte()
    }
}

object ForbiddenApiGuard {
    private val forbiddenTokens = listOf("proot", "qemu", "termux", "dsh-go")

    fun rejectLinuxBinaryLaunch(commandLine: String) {
        val lower = commandLine.lowercase()
        if (forbiddenTokens.any { lower.contains(it) } || lower.contains(" dsh")) {
            throw SandboxException(
                SandboxErrors.LINUX_BINARY,
                "proot/qemu/termux launch of DSH Linux binary is forbidden"
            )
        }
    }

    fun rejectUnknownMethod(method: String, allowed: Set<String>) {
        if (method !in allowed) {
            throw SandboxException(SandboxErrors.INVALID_REQUEST, "method not allowed: $method")
        }
    }
}

class LinuxCompatEngine(
    private val runtimeConfig: SandboxRuntimeConfig = SandboxRuntimeConfig(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    val quota = SandboxQuota(runtimeConfig, clock)
    val runtimeConfigPublic: SandboxRuntimeConfig = runtimeConfig
    val portName: String = SandboxProtocol.PORT_NAME
    val portVersion: String = SandboxProtocol.PORT_VERSION
    val protocolVersion: String = SandboxProtocol.PORT_PROTOCOL_VERSION

    private val allowedInvoke = setOf("port.selftest")
    private val allowedStream = setOf("port.stream.echo")

    fun invoke(method: String, paramsJson: String): String {
        ForbiddenApiGuard.rejectUnknownMethod(method, allowedInvoke)
        quota.consume()
        val echo = parseEcho(paramsJson)
        return buildJsonObject {
            put("portName", portName)
            put("portVersion", portVersion)
            put("protocolVersion", protocolVersion)
            put("echo", echo)
            put("timestamp", clock())
            put(
                "runtime",
                buildJsonObject {
                    put("base", "alpine")
                    put("memoryCapBytes", runtimeConfigPublic.memoryCapBytes)
                    put("storageCapBytes", runtimeConfigPublic.storageCapBytes)
                    put("perWindowLimit", runtimeConfigPublic.perWindowLimit)
                    put("dailyLimit", runtimeConfigPublic.dailyLimit)
                }
            )
        }.toString()
    }

    suspend fun stream(method: String, paramsJson: String, emit: suspend (String) -> Unit) {
        ForbiddenApiGuard.rejectUnknownMethod(method, allowedStream)
        quota.consume()
        val text = parseEcho(paramsJson).ifEmpty { "echo" }
        val chunkSize = (text.length + 2) / 3
        var index = 0
        var seq = 0
        while (index < text.length) {
            val end = minOf(index + chunkSize.coerceAtLeast(1), text.length)
            val payload = buildJsonObject {
                put("seq", seq)
                put("text", text.substring(index, end))
            }.toString()
            emit(payload)
            seq++
            index = end
            kotlinx.coroutines.delay(5L)
        }
    }

    private fun parseEcho(paramsJson: String): String {
        if (paramsJson.isBlank()) {
            return ""
        }
        return try {
            val element = Json.parseToJsonElement(paramsJson)
            val obj: JsonObject = element.jsonObject
            obj["echo"]?.jsonPrimitive?.contentOrNull ?: obj["text"]?.jsonPrimitive?.contentOrNull ?: ""
        } catch (error: Exception) {
            throw SandboxException(SandboxErrors.INVALID_REQUEST, "invalid params json")
        }
    }
}
