package com.dsh.android.sandbox

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

enum class SandboxState {
    UNINITIALIZED,
    BINDING,
    READY,
    RUNNING,
    STOPPING,
    STOPPED,
    CRASHED,
    QUOTA_EXCEEDED,
    DEAD
}

@Parcelize
data class SandboxRequest(
    val taskId: String,
    val method: String,
    val paramsJson: String,
    val requiredCapabilities: List<String>,
    val deadlineMs: Long,
    val sessionKey: String? = null
) : Parcelable

@Parcelize
data class SandboxError(
    val code: String,
    val message: String,
    val retriable: Boolean
) : Parcelable

@Parcelize
data class SandboxResult(
    val taskId: String,
    val ok: Boolean,
    val resultJson: String? = null,
    val error: SandboxError? = null
) : Parcelable

@Parcelize
data class SandboxInfo(
    val portName: String,
    val portVersion: String,
    val protocolVersion: String,
    val capabilities: List<String>,
    val maxMemoryMb: Int,
    val maxConcurrentTasks: Int,
    val loadErrorCode: String? = null,
    val loadErrorMessage: String? = null
) : Parcelable

@Parcelize
data class SandboxChunk(
    val taskId: String,
    val seq: Int,
    val payloadJson: String,
    val isFinal: Boolean
) : Parcelable

@Parcelize
data class SandboxStats(
    val state: String,
    val memoryUsedBytes: Long,
    val memoryLimitBytes: Long,
    val fileUsedBytes: Long,
    val fileQuotaBytes: Long,
    val outboundLastMinute: Int,
    val outboundLimitPerMinute: Int,
    val activeTasks: Int,
    val maxConcurrentTasks: Int,
    val portVersion: String,
    val protocolVersion: String,
    val lastErrorCode: String? = null
) : Parcelable

@Parcelize
data class CapabilityStatus(
    val capability: String,
    val description: String,
    val granted: Boolean,
    val lastUsedAt: Long? = null
) : Parcelable
