package com.dsh.android.security

import com.dsh.android.core.Redactor

class RedactorImpl(private val extraSecrets: () -> Collection<String> = { emptyList() }) : Redactor {
    override fun redact(text: String): String {
        var result = text
        result = PRIVATE_KEY.replace(result) { "[REDACTED_PRIVATE_KEY]" }
        result = API_KEY.replace(result) { "[REDACTED_API_KEY]" }
        result = BEARER.replace(result) { "Bearer [REDACTED]" }
        result = AWS_KEY.replace(result) { "[REDACTED]" }
        result = QUERY_PARAM.replace(result) { match ->
            "${match.groupValues[1]}=[REDACTED]"
        }
        val secrets = extraSecrets().filter { it.length >= 6 }
        secrets.forEach { secret ->
            if (result.contains(secret)) {
                result = result.replace(secret, "[REDACTED]")
            }
        }
        return result
    }

    override fun redactFields(fields: Map<String, String>): Map<String, String> = fields.mapValues { (key, value) ->
        if (key.lowercase() in SENSITIVE_FIELDS) {
            "[REDACTED]"
        } else {
            redact(value)
        }
    }

    private companion object {
        val PRIVATE_KEY = Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----")
        val API_KEY = Regex("sk-[A-Za-z0-9_-]{8,}")
        val BEARER = Regex("(?i)Bearer\\s+[A-Za-z0-9._~+/=-]{8,}")
        val AWS_KEY = Regex("AKIA[0-9A-Z]{16}")
        val QUERY_PARAM = Regex("(?i)(token|access_token|key|secret|password)=([^&\\s]+)")
        val SENSITIVE_FIELDS = setOf(
            "apikey",
            "api_key",
            "authorization",
            "password",
            "secret",
            "token",
            "privatekey",
            "private_key"
        )
    }
}
