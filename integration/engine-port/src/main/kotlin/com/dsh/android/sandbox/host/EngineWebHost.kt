package com.dsh.android.sandbox.host

import com.dsh.android.sandbox.internal.SandboxProtocol
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

class EngineWebHost(
    private val port: Int = 3080,
    private val token: String,
    private val sessions: EngineSessionRegistry = EngineSessionRegistry(),
    private val portName: String = SandboxProtocol.PORT_NAME,
    private val portVersion: String = SandboxProtocol.PORT_VERSION,
    private val protocolVersion: String = SandboxProtocol.PORT_PROTOCOL_VERSION
) : NanoHTTPD("127.0.0.1", port) {
    private val startedAt = AtomicLong(0)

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
}
