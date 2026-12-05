package pro.openminis.app.ext.plugin

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * 插件网关：把每个「网页 AI 反代」插件暴露成一个本地 OpenAI 兼容端点。
 *
 * 路径即隔离边界：
 *
 * ```
 * http://127.0.0.1:<port>/p/<pluginId>/v1   →  该插件自己的 api.baseUrl
 * http://127.0.0.1:<port>/merged/v1         →  多插件合并，按 model 路由
 * ```
 *
 * 为什么必须走本地网关：Minis 的供应商只认「一个 baseURL + 一个凭据」。
 * 想同时挂 N 个反代插件、还要能合并成一个 URL，只能在本地做一层路由。
 *
 * 端口优先固定（[PREFERRED_PORT]），被占用才退到随机端口。固定端口的好处是
 * 重启后供应商地址大概率不变；但即便变了，[PluginRegistry] 每次启动都会刷新
 * 供应商的 customBaseURL —— 这是「重启后必须刷新 URL」的落点。
 */
class PluginGateway(
    private val store: PluginStore,
    private val credentials: PluginCredentialStore,
    private val http: OkHttpClient = defaultHttp(),
    private val log: (String) -> Unit = {},
    /** V47：真·网页反代适配器需要 WebView，必须有 appContext。 */
    val appContext: android.content.Context? = null,
) {

    companion object {
        /** 首选端口。落在动态端口区间，冲突概率低，又不会撞系统服务。 */
        const val PREFERRED_PORT = 41521

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(300, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var server: ServerSocket? = null

    @Volatile
    var port: Int = 0
        private set

    private val workers = Executors.newFixedThreadPool(8) { r ->
        Thread(r, "plugin-gateway").apply { isDaemon = true }
    }

    /** 合并模式下的轮询指针，避免总打第一个插件。 */
    private val rr = AtomicInteger(0)

    val running: Boolean get() = server != null

    val baseUrl: String get() = "http://127.0.0.1:$port"

    fun start(): Int {
        server?.let { return port }
        val s = runCatching {
            ServerSocket(PREFERRED_PORT, 24, InetAddress.getByName("127.0.0.1"))
        }.getOrElse {
            ServerSocket(0, 24, InetAddress.getByName("127.0.0.1"))
        }
        port = s.localPort
        server = s
        Thread({
            while (!s.isClosed) {
                val client = runCatching { s.accept() }.getOrNull() ?: break
                workers.execute { handle(client) }
            }
        }, "plugin-gateway-accept").apply { isDaemon = true }.start()
        log("插件网关监听 $baseUrl")
        return port
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        port = 0
    }

    // ---- 路由 ----------------------------------------------------------

    private data class Req(
        val method: String,
        val path: String,
        val body: ByteArray,
        val headers: Map<String, String>,
    )

    private fun handle(client: Socket) {
        client.use { socket ->
            socket.soTimeout = 300_000
            try {
                val input = BufferedInputStream(socket.getInputStream())
                val req = readRequest(input) ?: return
                val out = socket.getOutputStream()
                when {
                    req.path.startsWith("/health") ->
                        writeJson(out, 200, """{"ok":true,"service":"plugin-gateway","port":$port}""")

                    req.path.contains("/merged/") -> routeMerged(req, out)

                    req.path.startsWith("/p/") -> routeSingle(req, out)

                    req.path.endsWith("/models") -> writeModels(out, allWebAi())

                    else -> writeJson(out, 404, errorJson("未知路径：${req.path}"))
                }
            } catch (e: Exception) {
                log("网关异常：${e.javaClass.simpleName}: ${e.message}")
                runCatching {
                    writeJson(
                        client.getOutputStream(),
                        502,
                        errorJson("插件网关内部错误：${e.message}"),
                    )
                }
            }
        }
    }

    /** `/p/<pluginId>/v1/chat/completions` */
    private fun routeSingle(req: Req, out: OutputStream) {
        val rest = req.path.removePrefix("/p/")
        val id = rest.substringBefore('/')
        val plugin = store.find(id)
        if (plugin == null) {
            writeJson(out, 404, errorJson("插件不存在：$id"))
            return
        }
        if (!plugin.enabled) {
            writeJson(out, 503, errorJson("插件「${plugin.spec.name}」已关闭，请到插件页启用"))
            return
        }
        proxyTo(plugin, req, out)
    }

    /** `/merged/v1/...`：按 model 找插件，找不到就轮询。 */
    private fun routeMerged(req: Req, out: OutputStream) {
        val plugins = allWebAi().filter { it.enabled && it.spec.canServeApi }
        if (plugins.isEmpty()) {
            writeJson(out, 503, errorJson("没有可用的网页 AI 插件"))
            return
        }
        if (req.path.endsWith("/models")) {
            writeModels(out, plugins)
            return
        }
        val model = runCatching {
            JSONObject(String(req.body, Charsets.UTF_8)).optString("model")
        }.getOrDefault("")

        val matched = plugins.firstOrNull { p ->
            p.spec.apiModels.isEmpty() || p.spec.apiModels.any { it.equals(model, true) }
        } ?: plugins[Math.floorMod(rr.getAndIncrement(), plugins.size)]

        proxyTo(matched, req, out)
    }

    private fun proxyTo(plugin: InstalledPlugin, req: Req, out: OutputStream) {
        val spec = plugin.spec

        // 模型列表永远在本地生成，不进适配器（否则未登录时会被误判成鉴权失败）
        if (req.path.endsWith("/models")) {
            writeModels(out, listOf(plugin))
            return
        }

        // V47：声明了 webAdapter 的插件走真·网页反代（消息发到网页版、流式转回）
        if (spec.webAdapter.isNotBlank()) {
            pro.openminis.app.ext.plugin.web.WebProxyRouter.route(
                spec, credentials.get(spec.id), req.body, out, appContext, log,
            )
            return
        }

        val upstream = buildUpstream(spec.apiBaseUrl, req.path)
        if (upstream.isBlank()) {
            writeJson(out, 400, errorJson("插件「${spec.name}」没有配置 api.baseUrl"))
            return
        }

        val cred = credentials.get(spec.id)
        val builder = Request.Builder().url(upstream)
        applyCredential(builder, cred)
        builder.header("Content-Type", "application/json")

        val request = if (req.method == "GET") {
            builder.get().build()
        } else {
            builder.post(req.body.toRequestBody("application/json".toMediaType())).build()
        }

        val resp = runCatching { http.newCall(request).execute() }.getOrElse { e ->
            log("插件 ${spec.id} 连接失败：${e.message}")
            writeJson(out, 502, errorJson("连不上「${spec.name}」背后的接口：${e.message}"))
            return
        }

        resp.use {
            val code = it.code
            val ctype = it.header("Content-Type") ?: "application/json"
            if (code !in 200..299) {
                val text = runCatching { it.body?.string().orEmpty() }.getOrElse { "" }
                log("插件 ${spec.id} 返回 $code：${text.take(160)}")
                writeRaw(out, code, ctype, text)
                return
            }
            val body = it.body
            if (body == null) {
                writeRaw(out, code, ctype, "")
                return
            }
            if (ctype.contains("event-stream")) {
                writeSseHeader(out)
                body.byteStream().use { src -> src.copyTo(out, 8192) }
                out.flush()
            } else {
                writeRaw(out, code, ctype, body.string())
            }
        }
    }

    /** 凭证：支持 Bearer、Cookie、以及「原始头」三种写法。 */
    private fun applyCredential(builder: Request.Builder, cred: String) {
        if (cred.isBlank()) return
        when {
            cred.startsWith("Cookie:", true) ->
                builder.header("Cookie", cred.substringAfter(':').trim())

            cred.contains('=') && !cred.startsWith("sk-") ->
                builder.header("Cookie", cred)

            else -> builder.header("Authorization", "Bearer $cred")
        }
    }

    private fun allWebAi(): List<InstalledPlugin> =
        store.list().filter { it.spec.kind == PluginKind.WEB_AI }

    private fun writeModels(out: OutputStream, plugins: List<InstalledPlugin>) {
        val data = JSONArray()
        // 按模型名去重：多个插件都声明 gpt-4o 时，合并视图里只应出现一次
        val seen = HashSet<String>()
        plugins.filter { it.enabled }.forEach { p ->
            val models = p.spec.apiModels.ifEmpty { listOf("auto") }
            models.forEach { m ->
                if (seen.add(m)) {
                    data.put(
                        JSONObject()
                            .put("id", m)
                            .put("object", "model")
                            .put("owned_by", p.spec.name),
                    )
                }
            }
        }
        writeJson(out, 200, JSONObject().put("object", "list").put("data", data).toString())
    }

    /** 拼接上游地址：`https://x` / `https://x/v1` / 完整 completions 地址都兼容。 */
    private fun buildUpstream(baseUrl: String, localPath: String): String {
        if (baseUrl.isBlank()) return ""
        var base = baseUrl.trim().trimEnd('/')
        // 从本地路径里取出 /v1 之后的部分
        var tail = localPath
        val v1 = tail.indexOf("/v1")
        tail = if (v1 >= 0) tail.substring(v1 + 3) else "/chat/completions"
        if (!tail.startsWith("/")) tail = "/$tail"

        if (base.endsWith("/chat/completions")) base = base.removeSuffix("/chat/completions")
        if (!base.endsWith("/v1")) base = "$base/v1"
        return base + tail
    }

    // ---- HTTP 工具 ------------------------------------------------------

    private fun readRequest(input: InputStream): Req? {
        val line = readLine(input) ?: return null
        val parts = line.split(' ')
        if (parts.size < 2) return null
        val headers = LinkedHashMap<String, String>()
        while (true) {
            val h = readLine(input) ?: break
            if (h.isEmpty()) break
            val idx = h.indexOf(':')
            if (idx > 0) headers[h.substring(0, idx).trim().lowercase()] = h.substring(idx + 1).trim()
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        val body = ByteArray(len)
        var read = 0
        while (read < len) {
            val n = input.read(body, read, len - read)
            if (n <= 0) break
            read += n
        }
        return Req(parts[0].uppercase(), parts[1], body, headers)
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
        }
        return sb.toString()
    }

    private fun writeJson(out: OutputStream, code: Int, body: String) =
        writeRaw(out, code, "application/json; charset=utf-8", body)

    private fun writeRaw(out: OutputStream, code: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code ${reason(code)}\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private fun writeSseHeader(out: OutputStream) {
        out.write(
            ("HTTP/1.1 200 OK\r\n" +
                "Content-Type: text/event-stream; charset=utf-8\r\n" +
                "Cache-Control: no-cache\r\n" +
                "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII),
        )
        out.flush()
    }

    private fun reason(code: Int): String = when (code) {
        200 -> "OK"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        429 -> "Too Many Requests"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        else -> "Error"
    }

    private fun errorJson(message: String): String =
        JSONObject()
            .put("error", JSONObject().put("message", message).put("type", "plugin_gateway"))
            .toString()
}
