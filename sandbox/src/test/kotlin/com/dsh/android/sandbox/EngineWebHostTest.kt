package com.dsh.android.sandbox

import com.dsh.android.sandbox.host.EngineWebHost
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineWebHostTest {
    private val client = OkHttpClient()
    private var port: Int = 0
    private var server: EngineWebHost? = null

    private fun start(): Int {
        val host = EngineWebHost(port = 0, token = "test-token")
        host.start(NANO_TIMEOUT_MS, false)
        port = host.listeningPort
        server = host
        return port
    }

    @After
    fun stop() {
        server?.stop()
    }

    private fun get(path: String, token: String = "test-token"): okhttp3.Response {
        val separator = if (path.contains('?')) "&" else "?"
        val request = Request.Builder().url("http://127.0.0.1:$port$path${separator}token=$token").build()
        return client.newCall(request).execute()
    }

    private fun post(path: String, body: String, token: String = "test-token"): okhttp3.Response {
        val request = Request.Builder()
            .url("http://127.0.0.1:$port$path")
            .post(body.toRequestBody("application/json".toMediaType()))
            .header("Authorization", "Bearer $token")
            .build()
        return client.newCall(request).execute()
    }

    @Test
    fun healthReportsEngineIdentity() {
        start()
        val response = get("/api/health")
        assertEquals(200, response.code)
        val body = response.body!!.string()
        assertTrue(body.contains("\"status\":\"ok\""))
        assertTrue(body.contains("DSH Linux 版 Android 移植版"))
    }

    @Test
    fun unauthorizedRequestIsRejected() {
        start()
        assertEquals(401, get("/api/health", token = "wrong").code)
        assertEquals(401, post("/api/session/list", "{}", token = "wrong").code)
    }

    @Test
    fun sessionCreateListSendRoundtrip() {
        start()
        val created = post("/api/session/create", "{\"title\":\"移植验证\"}").body!!.string()
        assertTrue(created.contains("\"ok\":true"))
        val list = post("/api/session/list", "{}").body!!.string()
        assertTrue(list.contains("移植验证"))
        val id = created.substringAfter("\"id\":\"").substringBefore("\"")
        val sentResponse = post("/api/session/send", "{\"id\":\"$id\",\"text\":\"hello\"}")
        val sent = sentResponse.body!!.string()
        assertTrue("send status=" + sentResponse.code + " body=" + sent, sent.contains("\"accepted\":true"))
        val missing = post("/api/session/send", "{\"id\":\"missing\",\"text\":\"x\"}").body!!.string()
        assertTrue(missing.contains("session not found"))
    }

    companion object {
        private const val NANO_TIMEOUT_MS = 5000
    }
}
