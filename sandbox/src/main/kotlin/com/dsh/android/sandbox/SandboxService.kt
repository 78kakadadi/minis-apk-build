package com.dsh.android.sandbox

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.dsh.android.sandbox.internal.BinaryGuard
import com.dsh.android.sandbox.internal.Capabilities
import com.dsh.android.sandbox.internal.CapabilityRegistry
import com.dsh.android.sandbox.internal.ForbiddenApiGuard
import com.dsh.android.sandbox.internal.LinuxCompatEngine
import com.dsh.android.sandbox.internal.SandboxAuditLog
import com.dsh.android.sandbox.internal.SandboxErrors
import com.dsh.android.sandbox.internal.SandboxException
import com.dsh.android.sandbox.internal.SandboxPackageLoader
import com.dsh.android.sandbox.internal.SandboxProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class SandboxService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val registry = CapabilityRegistry()
    private val engine = LinuxCompatEngine()
    private val tasks = ConcurrentHashMap<String, Job>()
    private lateinit var sandboxRoot: File
    private lateinit var filesRoot: File
    private lateinit var auditLog: SandboxAuditLog

    @Volatile
    private var state: SandboxState = SandboxState.UNINITIALIZED

    @Volatile
    private var loadError: SandboxException? = null

    @Volatile
    private var lastErrorCode: String? = null

    private val binder = object : ISandboxService.Stub() {
        override fun handshake(hostProtocolVersion: String): SandboxInfo = handleHandshake()

        override fun invoke(request: SandboxRequest): SandboxResult = handleInvoke(request)

        override fun stream(request: SandboxRequest, callback: ISandboxStreamCallback?) {
            handleStream(request, callback)
        }

        override fun cancel(taskId: String) {
            tasks.remove(taskId)?.cancel()
            auditLog.record("host", "-", "cancel:$taskId", "CANCELLED")
        }

        override fun capabilities(): MutableList<CapabilityStatus> {
            val statuses = registry.snapshot().map { view ->
                CapabilityStatus(
                    capability = view.capability,
                    description = view.description,
                    granted = view.granted,
                    lastUsedAt = view.lastUsedAt
                )
            }
            return statuses.toMutableList()
        }

        override fun grant(capability: String) {
            try {
                registry.grant(capability)
                auditLog.record("host", capability, "grant", "OK")
            } catch (error: SandboxException) {
                auditLog.record("host", capability, "grant", error.code, error.message ?: "")
            }
        }

        override fun revoke(capability: String) {
            registry.revoke(capability)
            auditLog.record("host", capability, "revoke", "OK")
        }

        override fun stats(): SandboxStats = buildStats()

        override fun shutdown() {
            tasks.values.forEach { it.cancel() }
            tasks.clear()
            state = SandboxState.STOPPED
            auditLog.record("host", "-", "shutdown", "OK")
        }
    }

    override fun onCreate() {
        super.onCreate()
        initializeSandbox()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        tasks.values.forEach { it.cancel() }
        tasks.clear()
        scope.cancel()
        state = SandboxState.STOPPED
        super.onDestroy()
    }

    private fun initializeSandbox() {
        val baseDir = applicationContext.filesDir.parentFile ?: applicationContext.filesDir
        sandboxRoot = File(baseDir, "sandbox")
        filesRoot = File(sandboxRoot, "files")
        filesRoot.mkdirs()
        auditLog = SandboxAuditLog(File(sandboxRoot, "audit.jsonl"))
        try {
            val manifest = SandboxPackageLoader.builtInManifest()
            SandboxPackageLoader.verify(manifest, SandboxProtocol.PORT_MANIFEST_SHA256)
            BinaryGuard.assertSafe(sandboxRoot)
            state = SandboxState.READY
            auditLog.record("service", "-", "loader", "OK")
        } catch (error: SandboxException) {
            loadError = error
            lastErrorCode = error.code
            state = SandboxState.CRASHED
            auditLog.record("service", "-", "loader", error.code, error.message ?: "")
        }
    }

    private fun handleHandshake(): SandboxInfo {
        val error = loadError
        if (error != null) {
            return SandboxInfo(
                portName = engine.portName,
                portVersion = engine.portVersion,
                protocolVersion = engine.protocolVersion,
                capabilities = Capabilities.all,
                maxMemoryMb = SandboxProtocol.MAX_MEMORY_MB,
                maxConcurrentTasks = SandboxProtocol.MAX_CONCURRENT_TASKS,
                loadErrorCode = error.code,
                loadErrorMessage = error.message
            )
        }
        if (state == SandboxState.UNINITIALIZED) {
            initializeSandbox()
        }
        if (state == SandboxState.READY) {
            auditLog.record("host", "-", "handshake", "OK")
        }
        return SandboxInfo(
            portName = engine.portName,
            portVersion = engine.portVersion,
            protocolVersion = engine.protocolVersion,
            capabilities = Capabilities.all,
            maxMemoryMb = SandboxProtocol.MAX_MEMORY_MB,
            maxConcurrentTasks = SandboxProtocol.MAX_CONCURRENT_TASKS
        )
    }

    private fun handleInvoke(request: SandboxRequest): SandboxResult {
        val preflight = preflight(request)
        if (preflight != null) {
            auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, preflight.code)
            return SandboxResult(request.taskId, false, error = preflight)
        }
        state = SandboxState.RUNNING
        return try {
            ForbiddenApiGuard.rejectUnknownMethod(request.method, setOf("port.selftest"))
            val result = runBlocking {
                withTimeout(request.deadlineMs.coerceIn(1L, MAX_DEADLINE_MS)) {
                    engine.invoke(request.method, request.paramsJson)
                }
            }
            if (result.toByteArray(Charsets.UTF_8).size > SandboxProtocol.MAX_RESULT_BYTES) {
                throw SandboxException(SandboxErrors.INVALID_REQUEST, "result exceeds limit")
            }
            request.requiredCapabilities.forEach { registry.markUsed(it, System.currentTimeMillis()) }
            auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, "OK")
            SandboxResult(request.taskId, true, resultJson = result)
        } catch (timeout: TimeoutCancellationException) {
            auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, SandboxErrors.TIMEOUT)
            SandboxResult(request.taskId, false, error = toWire(SandboxErrors.TIMEOUT, "invoke timeout"))
        } catch (error: SandboxException) {
            lastErrorCode = error.code
            auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, error.code)
            SandboxResult(request.taskId, false, error = toWire(error.code, error.message ?: error.code, error.retriable))
        } catch (error: Exception) {
            auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, SandboxErrors.INVALID_REQUEST)
            SandboxResult(request.taskId, false, error = toWire(SandboxErrors.INVALID_REQUEST, error.message ?: "invoke failed"))
        } finally {
            if (tasks.isEmpty() && state == SandboxState.RUNNING) {
                state = SandboxState.READY
            }
        }
    }

    private fun handleStream(request: SandboxRequest, callback: ISandboxStreamCallback?) {
        if (callback == null) {
            return
        }
        val preflight = preflight(request)
        if (preflight != null) {
            auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, preflight.code)
            runCatching { callback.onError(preflight) }
            return
        }
        if (tasks.size >= SandboxProtocol.MAX_CONCURRENT_TASKS && !tasks.containsKey(request.taskId)) {
            val busy = toWire(SandboxErrors.BUSY, "too many concurrent tasks")
            auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, SandboxErrors.BUSY)
            runCatching { callback.onError(busy) }
            return
        }
        val job = scope.launch {
            var seq = 0
            state = SandboxState.RUNNING
            try {
                ForbiddenApiGuard.rejectUnknownMethod(request.method, setOf("port.stream.echo"))
                withTimeout(request.deadlineMs.coerceIn(1L, MAX_DEADLINE_MS)) {
                    engine.stream(request.method, request.paramsJson) { payload ->
                        runCatching { callback.onChunk(SandboxChunk(request.taskId, seq, payload, false)) }
                        seq++
                    }
                }
                runCatching { callback.onChunk(SandboxChunk(request.taskId, seq, "{}", true)) }
                request.requiredCapabilities.forEach { registry.markUsed(it, System.currentTimeMillis()) }
                auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, "OK")
            } catch (timeout: TimeoutCancellationException) {
                lastErrorCode = SandboxErrors.TIMEOUT
                auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, SandboxErrors.TIMEOUT)
                runCatching { callback.onError(toWire(SandboxErrors.TIMEOUT, "stream timeout")) }
            } catch (cancel: CancellationException) {
                auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, "CANCELLED")
            } catch (error: SandboxException) {
                lastErrorCode = error.code
                auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, error.code)
                runCatching { callback.onError(toWire(error.code, error.message ?: error.code, error.retriable)) }
            } catch (error: Exception) {
                lastErrorCode = SandboxErrors.INVALID_REQUEST
                auditLog.record("host", request.requiredCapabilities.joinToString(","), request.method, SandboxErrors.INVALID_REQUEST)
                runCatching { callback.onError(toWire(SandboxErrors.INVALID_REQUEST, error.message ?: "stream failed")) }
            } finally {
                tasks.remove(request.taskId)
                if (tasks.isEmpty() && state == SandboxState.RUNNING) {
                    state = SandboxState.READY
                }
            }
        }
        tasks[request.taskId] = job
    }

    private fun preflight(request: SandboxRequest): SandboxError? {
        val error = loadError
        if (error != null) {
            return SandboxError(error.code, error.message ?: error.code, error.retriable)
        }
        if (state == SandboxState.STOPPED) {
            return SandboxError(SandboxErrors.DISABLED, "sandbox is disabled", false)
        }
        if (request.method.isBlank() || request.method.length > 64) {
            return SandboxError(SandboxErrors.INVALID_REQUEST, "invalid method", false)
        }
        if (request.paramsJson.toByteArray(Charsets.UTF_8).size > SandboxProtocol.MAX_PARAMS_BYTES) {
            return SandboxError(SandboxErrors.INVALID_REQUEST, "params exceed limit", false)
        }
        if (request.deadlineMs <= 0L) {
            return SandboxError(SandboxErrors.INVALID_REQUEST, "invalid deadline", false)
        }
        if (request.requiredCapabilities.any { !Capabilities.isKnown(it) }) {
            return SandboxError(SandboxErrors.INVALID_REQUEST, "unknown capability", false)
        }
        return try {
            registry.requireAll(request.requiredCapabilities)
            null
        } catch (error: SandboxException) {
            toWire(error.code, error.message ?: error.code, error.retriable)
        }
    }

    private fun buildStats(): SandboxStats {
        val runtime = Runtime.getRuntime()
        val usedMemory = runtime.totalMemory() - runtime.freeMemory()
        val fileUsed = if (::filesRoot.isInitialized) {
            filesRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } else {
            0L
        }
        return SandboxStats(
            state = state.name,
            memoryUsedBytes = usedMemory,
            memoryLimitBytes = SandboxProtocol.MAX_MEMORY_MB.toLong() * 1024L * 1024L,
            fileUsedBytes = fileUsed,
            fileQuotaBytes = 512L * 1024L * 1024L,
            outboundLastMinute = 0,
            outboundLimitPerMinute = 30,
            activeTasks = tasks.size,
            maxConcurrentTasks = SandboxProtocol.MAX_CONCURRENT_TASKS,
            portVersion = engine.portVersion,
            protocolVersion = engine.protocolVersion,
            lastErrorCode = lastErrorCode
        )
    }

    private fun toWire(code: String, message: String, retriable: Boolean = code in SandboxErrors.retriableCodes): SandboxError =
        SandboxError(code = code, message = message, retriable = retriable)

    private companion object {
        const val MAX_DEADLINE_MS = 120_000L
    }
}
