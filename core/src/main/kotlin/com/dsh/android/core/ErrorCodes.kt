package com.dsh.android.core

object ErrorCodes {
    const val INPUT_INVALID = "DSH-E-1001"
    const val CONFIG_INVALID = "DSH-E-1002"
    const val PROVIDER_NOT_FOUND = "DSH-E-1003"
    const val MODEL_NOT_FOUND = "DSH-E-1004"
    const val API_KEY_MISSING = "DSH-E-1005"
    const val CREDENTIAL_DECRYPT_FAILED = "DSH-E-1006"
    const val KEYSTORE_UNAVAILABLE = "DSH-E-1007"
    const val IMPORT_FORMAT_INVALID = "DSH-E-1008"
    const val IMPORT_VERSION_UNSUPPORTED = "DSH-E-1009"
    const val PERMISSION_DENIED = "DSH-E-1010"

    const val NETWORK_UNAVAILABLE = "DSH-E-2001"
    const val DNS_ERROR = "DSH-E-2002"
    const val TCP_CONNECT_FAILED = "DSH-E-2003"
    const val TLS_ERROR = "DSH-E-2004"
    const val HTTP_CLIENT_ERROR = "DSH-E-2005"
    const val HTTP_SERVER_ERROR = "DSH-E-2006"
    const val SSE_PARSE_ERROR = "DSH-E-2007"
    const val RATE_LIMITED = "DSH-E-2008"
    const val CONTEXT_LENGTH_EXCEEDED = "DSH-E-2009"
    const val STREAM_INTERRUPTED = "DSH-E-2010"
    const val STREAM_FIRST_TOKEN_TIMEOUT = "DSH-E-2011"
    const val PROVIDER_AUTH_FAILED = "DSH-E-2012"
    const val RETRY_EXHAUSTED = "DSH-E-2013"
    const val PROTOCOL_INCOMPATIBLE = "DSH-E-2014"
    const val REMOTE_SSH_HANDSHAKE_FAILED = "DSH-E-2015"
    const val REMOTE_SSH_AUTH_FAILED = "DSH-E-2016"
    const val REMOTE_HOST_KEY_MISMATCH = "DSH-E-2017"
    const val REMOTE_HEALTH_CHECK_FAILED = "DSH-E-2018"
    const val LOCAL_INIT_FAILED = "DSH-E-2019"
    const val REMOTE_EXEC_FAILED = "DSH-E-2020"
    const val STREAM_RESUME_FAILED = "DSH-E-2021"

    const val TOOL_NOT_FOUND = "DSH-E-3001"
    const val TOOL_TIMEOUT = "DSH-E-3002"
    const val TOOL_DENIED = "DSH-E-3003"
    const val TOOL_EXECUTION_FAILED = "DSH-E-3004"
    const val TOOL_CIRCUIT_OPEN = "DSH-E-3005"
    const val MCP_UNAVAILABLE = "DSH-E-3006"
    const val MCP_PROTOCOL_ERROR = "DSH-E-3007"
    const val MCP_TIMEOUT = "DSH-E-3008"
    const val PLUGIN_MANIFEST_INVALID = "DSH-E-3009"
    const val PLUGIN_SIGNATURE_INVALID = "DSH-E-3010"
    const val PLUGIN_PERMISSION_DENIED = "DSH-E-3011"
    const val PLUGIN_INCOMPATIBLE = "DSH-E-3012"
    const val CONNECTOR_AUTH_FAILED = "DSH-E-3013"
    const val CONNECTOR_TOKEN_EXPIRED = "DSH-E-3014"
    const val SHARE_INVALID = "DSH-E-3015"
    const val SHARE_LINK_EXPIRED = "DSH-E-3016"
    const val SHARE_BAD_PASSWORD = "DSH-E-3017"
    const val SHARE_VERSION_UNSUPPORTED = "DSH-E-3018"

    const val SANDBOX_CAP_DENIED = "DSH-E-4001"
    const val SANDBOX_OOM = "DSH-E-4002"
    const val SANDBOX_TIMEOUT = "DSH-E-4003"
    const val SANDBOX_QUOTA = "DSH-E-4004"
    const val SANDBOX_BUSY = "DSH-E-4005"
    const val SANDBOX_RATE_LIMIT = "DSH-E-4006"
    const val SANDBOX_VERSION = "DSH-E-4007"
    const val SANDBOX_FORBIDDEN_BINARY = "DSH-E-4008"
    const val SANDBOX_LINUX_BINARY = "DSH-E-4009"
    const val SANDBOX_DISABLED = "DSH-E-4010"
    const val SANDBOX_CRASHED = "DSH-E-4011"
    const val SANDBOX_INVALID_REQUEST = "DSH-E-4012"
    const val SANDBOX_DEAD = "DSH-E-4013"
    const val SANDBOX_NETWORK_DENIED = "DSH-E-4014"
    const val SANDBOX_NOT_READY = "DSH-E-4015"

    const val DB_ERROR = "DSH-E-5001"
    const val FILE_IO_ERROR = "DSH-E-5002"
    const val NOTIFICATION_PERMISSION_DENIED = "DSH-E-5003"
    const val FOREGROUND_SERVICE_FAILED = "DSH-E-5004"
    const val UNKNOWN = "DSH-E-5005"

    val retriableCodes: Set<String> = setOf(
        KEYSTORE_UNAVAILABLE,
        NETWORK_UNAVAILABLE,
        DNS_ERROR,
        TCP_CONNECT_FAILED,
        HTTP_SERVER_ERROR,
        RATE_LIMITED,
        STREAM_INTERRUPTED,
        STREAM_FIRST_TOKEN_TIMEOUT,
        REMOTE_SSH_HANDSHAKE_FAILED,
        REMOTE_HEALTH_CHECK_FAILED,
        LOCAL_INIT_FAILED,
        REMOTE_EXEC_FAILED,
        STREAM_RESUME_FAILED,
        TOOL_TIMEOUT,
        TOOL_EXECUTION_FAILED,
        TOOL_CIRCUIT_OPEN,
        MCP_UNAVAILABLE,
        MCP_TIMEOUT,
        CONNECTOR_TOKEN_EXPIRED,
        SANDBOX_BUSY,
        SANDBOX_RATE_LIMIT,
        SANDBOX_CRASHED,
        SANDBOX_NOT_READY,
        SANDBOX_OOM,
        SANDBOX_TIMEOUT,
        SANDBOX_QUOTA,
        DB_ERROR,
        FILE_IO_ERROR,
        FOREGROUND_SERVICE_FAILED
    )
}

object AppErrors {
    fun of(code: String, message: String, details: Map<String, String> = emptyMap()): AppError =
        AppError(code = code, message = message, retriable = code in ErrorCodes.retriableCodes, details = details)

    fun unknown(message: String, details: Map<String, String> = emptyMap()): AppError =
        of(ErrorCodes.UNKNOWN, message, details)
}
