package pro.openminis.app.ext.desktop

import okhttp3.CertificatePinner
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 电脑端返回的业务错误。 */
class DesktopApiException(
    val code: String,
    override val message: String,
    val retryAfter: Int = 0,
) : Exception(message)

data class RemoteModel(val id: String, val name: String)

data class PairInfo(
    val token: String,
    val serverId: String,
    val serverName: String,
    val version: String,
    val os: String,
    val arch: String,
    val fingerprint: String?,
    val modelCount: Int,
    val conversationCount: Int,
)

/**
 * 与电脑端通信的最小客户端。
 *
 * 只做四件事：探活、配对、拉模型、拉状态。聊天不走这里——聊天走上游的
 * OpenAI provider 通道（把电脑注册成供应商），这样流式渲染/思考折叠/用量
 * 统计全部复用，不用重写一遍。
 */
object DesktopClient {

    private val JSON = "application/json; charset=utf-8".toMediaType()

    private val plain: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    /** 有指纹时做证书钉扎；没有就用默认信任链。 */
    private fun clientFor(host: DesktopHost): OkHttpClient {
        val fp = host.fingerprint
        if (fp.isNullOrBlank()) return plain
        val hostName = runCatching { java.net.URI(host.baseUrl).host }.getOrNull() ?: return plain
        val pin = if (fp.startsWith("sha256/")) fp else "sha256/$fp"
        return plain.newBuilder()
            .certificatePinner(
                CertificatePinner.Builder().add(hostName, pin).build()
            )
            .build()
    }

    fun apiBase(host: DesktopHost): String = host.baseUrl.trimEnd('/')

    /** 探活。不需要 token，超时要短——它只用来判断"在不在"。 */
    fun ping(baseUrl: String, timeoutMs: Long = 2000): Boolean {
        val url = baseUrl.trimEnd('/') + "/api/ping"
        val client = plain.newBuilder()
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
        return runCatching {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { r ->
                r.isSuccessful
            }
        }.getOrDefault(false)
    }

    /**
     * 用配对码换 token。
     *
     * 失败时把电脑端的 error code 原样抛出来，UI 按 code 分支
     * （配对码错 / 试错超限 / 版本不匹配），不要匹配 message 文案。
     */
    fun pair(
        baseUrl: String,
        code: String,
        deviceName: String,
        deviceId: String,
        clientVersion: String = "2.0.0",
    ): PairInfo {
        val body = JSONObject()
            .put("code", code.trim())
            .put("deviceName", deviceName)
            .put("deviceId", deviceId)
            .put("clientVersion", clientVersion)
            .toString()
        val req = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/api/pair")
            .post(body.toRequestBody(JSON))
            .build()

        client(plain, baseUrl).newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val obj = runCatching { JSONObject(text) }.getOrNull()
            if (!resp.isSuccessful) {
                val codeName = obj?.optString("error").orEmpty().ifBlank { "http_${resp.code}" }
                val msg = obj?.optString("message").orEmpty()
                    .ifBlank { "连接失败（HTTP ${resp.code}）" }
                throw DesktopApiException(codeName, msg, obj?.optInt("retryAfter") ?: 0)
            }
            if (obj == null) throw DesktopApiException("bad_response", "电脑端返回了无法解析的内容")
            val token = obj.optString("token")
            if (token.isBlank()) throw DesktopApiException("bad_response", "配对成功但没拿到 token")
            return PairInfo(
                token = token,
                serverId = obj.optString("serverId"),
                serverName = obj.optString("serverName").ifBlank { "电脑" },
                version = obj.optString("serverVersion"),
                os = obj.optString("os"),
                arch = obj.optString("arch"),
                fingerprint = obj.optString("tlsFingerprint").ifBlank { null },
                modelCount = obj.optInt("modelCount"),
                conversationCount = obj.optInt("conversationCount"),
            )
        }
    }

    /** 拉 OpenAI 兼容的模型清单。 */
    fun models(host: DesktopHost): List<RemoteModel> {
        val req = Request.Builder()
            .url(apiBase(host) + "/v1/models")
            .header("Authorization", "Bearer ${host.token}")
            .get()
            .build()
        clientFor(host).newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw DesktopApiException("http_${resp.code}", "拉模型失败（HTTP ${resp.code}）")
            }
            val root = runCatching { JSONObject(text) }.getOrNull()
                ?: throw DesktopApiException("bad_response", "模型清单不是 JSON")
            val data = root.optJSONArray("data") ?: throw DesktopApiException("bad_response", "模型清单缺少 data")
            val out = ArrayList<RemoteModel>(data.length())
            for (i in 0 until data.length()) {
                val m = data.optJSONObject(i) ?: continue
                val id = m.optString("id")
                if (id.isBlank()) continue
                out.add(RemoteModel(id = id, name = m.optString("name").ifBlank { id }))
            }
            return out
        }
    }

    /** 设备详情用。失败返回 null，不抛——详情页可以降级显示。 */
    fun state(host: DesktopHost): JSONObject? {
        val req = Request.Builder()
            .url(apiBase(host) + "/api/state")
            .header("Authorization", "Bearer ${host.token}")
            .get()
            .build()
        return runCatching {
            clientFor(host).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null
                else runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
            }
        }.getOrNull()
    }

    /** http://1.2.3.4:7420 → http://1.2.3.4:7420/v1，给上游 provider 用。 */
    fun openAiBase(host: DesktopHost): String = apiBase(host) + "/v1"

    private fun client(ok: OkHttpClient, baseUrl: String): OkHttpClient = ok
}
