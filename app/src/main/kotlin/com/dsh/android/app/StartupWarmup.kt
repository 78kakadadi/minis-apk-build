package com.dsh.android.app

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WarmupState(
    val firstFrameMs: Long,
    val settingsReady: Boolean,
    val engineReady: Boolean,
    val coldStartMs: Long
)

class StartupWarmup(private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
    private val processStart = SystemClock.elapsedRealtime()
    private val mutable = MutableStateFlow(WarmupState(0L, false, false, 0L))
    val state: StateFlow<WarmupState> = mutable.asStateFlow()

    private var settingsTask: Deferred<Unit>? = null
    private var engineTask: Deferred<Unit>? = null

    fun markFirstFrame() {
        val now = SystemClock.elapsedRealtime()
        mutable.value = mutable.value.copy(firstFrameMs = now - processStart)
    }

    fun warmSettings(block: suspend () -> Unit) {
        settingsTask = scope.async { block() }
        settingsTask?.invokeOnCompletion { mutable.value = mutable.value.copy(settingsReady = true) }
    }

    fun warmEngine(block: suspend () -> Unit) {
        engineTask = scope.async { block() }
        engineTask?.invokeOnCompletion { mutable.value = mutable.value.copy(engineReady = true) }
    }

    fun coldStartMs(): Long = SystemClock.elapsedRealtime() - processStart
}
