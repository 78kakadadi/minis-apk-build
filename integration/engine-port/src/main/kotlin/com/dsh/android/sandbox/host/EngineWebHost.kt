package com.dsh.android.sandbox.host

import com.dsh.android.sandbox.internal.SandboxProtocol
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import fi.iki.elonen.NanoWSD.WebSocket
import fi.iki.elonen.NanoWSD.WebSocketFrame
import fi.iki.elonen.NanoWSD.WebSocketFrame.CloseCode
import java.io.IOException
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class EngineWebHost(
    private val port: Int = 3080,
    private val token: String,
    private val sessions: EngineSessionRegistry = EngineSessionRegistry(),
    private val portName: String = SandboxProtocol.PORT_NAME,
    private val portVersion: String = SandboxProtocol.PORT_VERSION,
    private val protocolVersion: String = SandboxProtocol.PORT_PROTOCOL_VERSION
) : NanoWSD("127.0.0.1", port) {
    private val startedAt = AtomicLong(0)
    private val clientId: String = UUID.randomUUID().toString()

    override fun serve(session: IHTTPSession): Response {
        if (!authorized(session)) {
            return json(401, "{\"error\":\"unauthorized\"}")
        }
        val body = if (session.method == Method.POST) readBody(session) else ""
        return when (session.uri) {
            "/", "" -> json(200, launchInfo())
            "/api/health" -> json(200, health())
            "/api/session/list" -> json(200, sessions.listJson())
            "/api/session/create" -> json(200, sessions.createJson(body))
            "/api/session/send" -> json(200, sessions.sendJson(body))
            else -> json(404, "{\"error\":\"unknown endpoint\",\"path\":\"" + session.uri + "\"}")
        }
    }

    override fun openWebSocket(handshake: IHTTPSession): WebSocket = EngineMuxSocket(handshake)

    fun startHost(): Int {
        start(SOCKET_READ_TIMEOUT, true)
        startedAt.set(System.currentTimeMillis())
        return port
    }

    private fun authorized(session: IHTTPSession): Boolean {
        val queryToken = session.parameters["token"]?.firstOrNull()
        val headerToken = session.headers["authorization"]?.removePrefix("Bearer ")?.trim()
        return queryToken == token || headerToken == token
    }

    private fun readBody(session: IHTTPSession): String {
        val files = HashMap<String, String>()
        return try {
            session.parseBody(files)
            files["postData"] ?: ""
        } catch (error: Exception) {
            ""
        }
    }

    private fun launchInfo(): String = "{\"ok\":true,\"engine\":\"" + portName + "\",\"portVersion\":\"" + portVersion +
        "\",\"protocolVersion\":\"" + protocolVersion + "\",\"web\":\"dsh-compatible\"}"

    private fun health(): String = "{\"status\":\"ok\",\"engine\":\"" + portName + "\",\"portVersion\":\"" + portVersion +
        "\",\"protocolVersion\":\"" + protocolVersion + "\",\"uptimeMs\":" +
        (if (startedAt.get() == 0L) 0 else System.currentTimeMillis() - startedAt.get()) + "}"

    private fun json(status: Int, body: String): Response {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val response = newFixedLengthResponse(
            Response.Status.lookup(status) ?: Response.Status.OK,
            "application/json",
            ByteArrayInputStream(bytes),
            bytes.size.toLong()
        )
        response.addHeader("Access-Control-Allow-Origin", "null")
        return response
    }

    private fun muxFrame(type: String, streamId: String, value: String): String =
        "{\"type\":\"" + type + "\",\"streamId\":\"" + streamId + "\",\"value\":" + value + "}"

    private fun muxError(streamId: String, code: String, message: String): String =
        "{\"type\":\"error\",\"streamId\":\"" + streamId + "\",\"error\":{\"code\":\"" + code +
            "\",\"message\":\"" + message + "\"}}"

    private fun muxEnd(streamId: String): String =
        "{\"type\":\"end\",\"streamId\":\"" + streamId + "\"}"

    private fun readyValue(): String = "{\"type\":\"ready\",\"clientId\":\"" + clientId +
        "\",\"host\":{\"home\":\"/data/data/io.github.ccch1mneyyy.dsh_app/files\"}}"

    private inner class EngineMuxSocket(handshake: IHTTPSession) : WebSocket(handshake) {
        override fun onOpen() {}

        override fun onClose(code: CloseCode, reason: String, initiatedByRemote: Boolean) {}

        override fun onMessage(frame: WebSocketFrame) {
            if (frame.opCode != WebSocketFrame.OpCode.Text) return
            val payload = frame.textPayload ?: return
            val streamId = jsonField(payload, "streamId") ?: return
            when (jsonField(payload, "type")) {
                "open" -> {
                    val endpoint = jsonField(payload, "endpoint") ?: ""
                    if (endpoint == "\$events") {
                        send(muxFrame("item", streamId, readyValue()))
                    } else {
                        send(muxError(streamId, "unsupported", "endpoint not available on the port engine: " + endpoint))
                        send(muxEnd(streamId))
                    }
                }
                "cancel", "end", "item" -> {}
            }
        }

        override fun onPong(frame: WebSocketFrame) {}

        override fun onException(error: IOException) {}

        private fun jsonField(payload: String, field: String): String? {
            val key = "\"" + field + "\""
            val start = payload.indexOf(key)
            if (start < 0) return null
            var index = payload.indexOf(':', start + key.length) + 1
            while (index < payload.length && payload[index].isWhitespace()) index++
            if (index >= payload.length) return null
            if (payload[index] == '"') {
                val end = payload.indexOf('"', index + 1)
                return if (end < 0) null else payload.substring(index + 1, end)
            }
            var end = index
            while (end < payload.length && ",}]}".indexOf(payload[end]) < 0) end++
            return payload.substring(index, end).trim()
        }
    }
}
