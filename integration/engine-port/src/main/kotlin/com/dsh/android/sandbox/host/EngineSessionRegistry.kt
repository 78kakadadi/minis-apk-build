package com.dsh.android.sandbox.host

import java.util.concurrent.atomic.AtomicLong

class EngineSessionRegistry {
    data class Snapshot(val id: String, val title: String, val createdAt: Long)

    private val sessions = LinkedHashMap<String, Snapshot>()
    private val counter = AtomicLong(0)
    private val lock = Any()

    fun listJson(): String {
        synchronized(lock) {
            val items = sessions.values.joinToString(",") { snapshot ->
                "{\"id\":\"" + snapshot.id + "\",\"title\":\"" + escape(snapshot.title) +
                    "\",\"createdAt\":" + snapshot.createdAt + "}"
            }
            return "{\"ok\":true,\"sessions\":[" + items + "]}"
        }
    }

    fun createJson(body: String): String {
        val title = extractString(body, "title").ifEmpty { "新对话" }
        val id = "01J" + counter.incrementAndGet().toString()
        val snapshot = Snapshot(id, title, System.currentTimeMillis())
        synchronized(lock) { sessions[id] = snapshot }
        return "{\"ok\":true,\"id\":\"" + id + "\",\"title\":\"" + escape(title) + "\"}"
    }

    fun sendJson(body: String): String {
        val id = extractString(body, "id")
        val text = extractString(body, "text")
        synchronized(lock) {
            if (id.isEmpty() || !sessions.containsKey(id)) {
                return "{\"ok\":false,\"error\":\"session not found\"}"
            }
        }
        return "{\"ok\":true,\"id\":\"" + id + "\",\"accepted\":true,\"echo\":\"" + escape(text.take(64)) + "\"}"
    }

    private fun extractString(body: String, key: String): String {
        if (body.isBlank()) return ""
        val marker = "\"" + key + "\""
        val start = body.indexOf(marker)
        if (start < 0) return ""
        val colon = body.indexOf(':', start + marker.length)
        if (colon < 0) return ""
        var index = colon + 1
        while (index < body.length && body[index].isWhitespace()) index++
        if (index >= body.length || body[index] != '"') return ""
        val builder = StringBuilder()
        index++
        while (index < body.length) {
            val ch = body[index]
            if (ch == '\\' && index + 1 < body.length) {
                builder.append(body[index + 1])
                index += 2
                continue
            }
            if (ch == '"') break
            builder.append(ch)
            index++
        }
        return builder.toString()
    }

    private fun escape(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")
}
