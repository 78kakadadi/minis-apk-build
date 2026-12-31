package com.dsh.android.sandbox

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import com.dsh.android.core.SandboxGrantRepository
import com.dsh.android.sandbox.internal.SandboxErrors
import com.dsh.android.sandbox.internal.SandboxException
import com.dsh.android.sandbox.internal.SandboxPackageLoader
import com.dsh.android.sandbox.internal.SandboxProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

class SandboxClient(
    private val context: Context,
    private val grantRepository: SandboxGrantRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val bindTimeoutMs: Long = 5_000L,
    private val rebindDelayMs: Long = 200L
) {
    private val _state = MutableStateFlow(SandboxState.UNINITIALIZED)
    val state: StateFlow<SandboxState> = _state.asStateFlow()
    private val _portInfo = MutableStateFlow<SandboxInfo?>(null)
    val portInfo: StateFlow<SandboxInfo?> = _portInfo.asStateFlow()
    private val _lastError = MutableStateFlow<SandboxError?>(null)
    val lastError: StateFlow<SandboxError?> = _lastError.asStateFlow()

    @Volatile
    private var service: ISandboxService? = null

    @Volatile
    private var connection: ServiceConnection? = null

    @Volatile
    private var enabled: Boolean = true

    @Volatile
    private var shutdownRequested: Boolean = false

    private val rebindAttempted = AtomicBoolean(false)

    suspend fun bind(): Result<Unit> = runCatching {
        if (!enabled) {
            throw SandboxException(SandboxErrors.DISABLED, "sandbox is disabled")
        }
        if (service != null && (_state.value == SandboxState.READY || _state.value == SandboxState.RUNNING)) {
            return@runCatching
        }
        connectOnce()
    }.onFailure { error ->
        if (_state.value != SandboxState.CRASHED) {
            _state.value = SandboxState.CRASHED
        }
        _lastError.value = error.toSandboxError()
        unbindInternal()
    }

    suspend fun invoke(request: SandboxRequest): SandboxResult {
        if (!enabled || shutdownRequested) {
            return SandboxResult(request.taskId, false, error = disabledError())
        }
        val svc = service ?: return SandboxResult(
            request.taskId,
            false,
            error = SandboxError(SandboxErrors.NOT_READY, "sandbox not bound", true)
        )
        return try {
            svc.invoke(request)
        } catch (error: RemoteException) {
            _state.value = SandboxState.CRASHED
            _lastError.value = SandboxError(SandboxErrors.CRASHED, "invoke failed", true)
            SandboxResult(request.taskId, false, error = _lastError.value)
        }
    }

    fun stream(request: SandboxRequest): Flow<SandboxChunk> = channelFlow {
        if (!enabled || shutdownRequested) {
            throw SandboxException(SandboxErrors.DISABLED, "sandbox is disabled")
        }
        val svc = service ?: throw SandboxException(SandboxErrors.NOT_READY, "sandbox not bound")
        val callback = object : ISandboxStreamCallback.Stub() {
            override fun onChunk(chunk: SandboxChunk) {
                trySend(chunk)
                if (chunk.isFinal) {
                    close()
                }
            }

            override fun onError(error: SandboxError) {
                close(SandboxException(error.code, error.message, error.retriable))
            }
        }
        try {
            svc.stream(request, callback)
        } catch (error: RemoteException) {
            throw SandboxException(SandboxErrors.CRASHED, "stream failed")
        }
        if (!isClosedForSend) {
            awaitClose { runCatching { svc.cancel(request.taskId) } }
        }
    }

    suspend fun cancel(taskId: String) {
        runCatching { service?.cancel(taskId) }
    }

    suspend fun capabilities(): List<CapabilityStatus> = try {
        service?.capabilities() ?: emptyList()
    } catch (error: RemoteException) {
        emptyList()
    }

    suspend fun grant(capability: String): Result<Unit> = runCatching {
        grantRepository.grant(capability)
        service?.grant(capability)
    }

    suspend fun revoke(capability: String): Result<Unit> = runCatching {
        grantRepository.revoke(capability)
        service?.revoke(capability)
    }

    fun stats(): SandboxStats {
        if (!enabled || shutdownRequested) {
            throw SandboxException(SandboxErrors.DISABLED, "sandbox is disabled")
        }
        val svc = service ?: throw SandboxException(SandboxErrors.NOT_READY, "sandbox not bound")
        return try {
            svc.stats()
        } catch (error: RemoteException) {
            throw SandboxException(SandboxErrors.CRASHED, "stats failed")
        }
    }

    fun shutdown() {
        shutdownRequested = true
        runCatching { service?.shutdown() }
        _state.value = SandboxState.STOPPED
    }

    fun setEnabled(value: Boolean) {
        if (enabled == value) {
            return
        }
        enabled = value
        if (!value) {
            unbindInternal()
            _state.value = SandboxState.STOPPED
            _portInfo.value = null
        } else {
            shutdownRequested = false
            _state.value = SandboxState.UNINITIALIZED
        }
    }

    fun unbind() {
        unbindInternal()
        _state.value = if (shutdownRequested) SandboxState.STOPPED else SandboxState.UNINITIALIZED
        _portInfo.value = null
    }

    private suspend fun connectOnce() {
        _state.value = SandboxState.BINDING
        val svc = awaitService()
        val info = try {
            svc.handshake(SandboxProtocol.HOST_PROTOCOL_VERSION)
        } catch (error: RemoteException) {
            throw SandboxException(SandboxErrors.CRASHED, "handshake failed")
        }
        if (info.loadErrorCode != null) {
            throw SandboxException(info.loadErrorCode, info.loadErrorMessage ?: "port load failed")
        }
        if (!SandboxPackageLoader.isCompatible(SandboxProtocol.HOST_PROTOCOL_VERSION, info.protocolVersion)) {
            _state.value = SandboxState.CRASHED
            throw SandboxException(
                SandboxErrors.VERSION,
                "protocol mismatch host=${SandboxProtocol.HOST_PROTOCOL_VERSION} port=${info.protocolVersion}"
            )
        }
        service = svc
        _portInfo.value = info
        linkDeath(svc)
        grantRepository.observeGrants().first().forEach { capability ->
            runCatching { svc.grant(capability) }
        }
        _lastError.value = null
        rebindAttempted.set(false)
        _state.value = SandboxState.READY
    }

    private suspend fun awaitService(): ISandboxService {
        val deferred = CompletableDeferred<ISandboxService>()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder == null) {
                    deferred.completeExceptionally(SandboxException(SandboxErrors.CRASHED, "null binder"))
                    return
                }
                deferred.complete(ISandboxService.Stub.asInterface(binder))
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
            }

            override fun onBindingDied(name: ComponentName?) {
                service = null
                deferred.completeExceptionally(SandboxException(SandboxErrors.CRASHED, "binding died"))
            }

            override fun onNullBinding(name: ComponentName?) {
                deferred.completeExceptionally(SandboxException(SandboxErrors.CRASHED, "null binding"))
            }
        }
        connection = conn
        val intent = Intent(context, SandboxService::class.java)
        val bound = try {
            context.bindService(intent, conn, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)
        } catch (error: SecurityException) {
            throw SandboxException(SandboxErrors.CRASHED, "bind denied")
        }
        if (!bound) {
            throw SandboxException(SandboxErrors.NOT_READY, "bindService returned false")
        }
        return withTimeoutOrNull(bindTimeoutMs) { deferred.await() }
            ?: throw SandboxException(SandboxErrors.NOT_READY, "bind timeout")
    }

    private fun linkDeath(svc: ISandboxService) {
        val recipient = IBinder.DeathRecipient {
            service = null
            if (!enabled || shutdownRequested) {
                return@DeathRecipient
            }
            scope.launch { handleDeath() }
        }
        runCatching { svc.asBinder().linkToDeath(recipient, 0) }
    }

    private suspend fun handleDeath() {
        if (_state.value == SandboxState.CRASHED) {
            return
        }
        if (!rebindAttempted.compareAndSet(false, true)) {
            _state.value = SandboxState.CRASHED
            _lastError.value = SandboxError(SandboxErrors.CRASHED, "sandbox crashed", true)
            return
        }
        _state.value = SandboxState.BINDING
        unbindInternal()
        delay(rebindDelayMs)
        runCatching { connectOnce() }.onFailure { error ->
            _state.value = SandboxState.CRASHED
            _lastError.value = error.toSandboxError()
        }
    }

    private fun unbindInternal() {
        val conn = connection
        connection = null
        if (conn != null) {
            runCatching { context.unbindService(conn) }
        }
        service = null
    }

    private fun disabledError(): SandboxError =
        SandboxError(SandboxErrors.DISABLED, "sandbox is disabled", false)

    private fun Throwable.toSandboxError(): SandboxError = when (this) {
        is SandboxException -> SandboxError(code, message ?: code, retriable)
        else -> SandboxError(SandboxErrors.CRASHED, message ?: "sandbox crashed", true)
    }
}
