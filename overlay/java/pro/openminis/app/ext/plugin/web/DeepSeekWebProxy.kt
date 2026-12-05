package pro.openminis.app.ext.plugin.web

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebView
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * V47 真·网页反代：把消息发到 DeepSeek 网页版（chat.deepseek.com），
 * 拿网页版的回复流式转成 OpenAI 分片，显示到 Minis Pro 内。
 *
 * 协议（逆向自网页前端，与 DeepSeek-Free-API 系实现一致）：
 *  1. 登录态 = 网页 localStorage 的 bearer token（插件端内登录页自动抓，见
 *     [pro.openminis.app.ui.opencode.PluginWebLogin]）+ Cookie。
 *  2. 每次发消息前请求 PoW 挑战（/api/v0/chat/create_pow_challenge），
 *     用前端自带的 sha3 wasm 在端内 WebView 里求解，X-Ds-Pow-Response 头携带。
 *  3. POST /api/v0/chat/completion，SSE 增量用「p/o/v」操作符格式；
 *     fragments[].type 区分 THINK（→ reasoning_content）与 RESPONSE（→ content）。
 *  4. 输出统一转成 OpenAI chat.completion.chunk 分片，最后一帧 data: [DONE]。
 */
/**
 * 网页反代路由：按 spec.webAdapter 分发。目前支持 "deepseek"。
 * 其余值（含 workbuddy）：网页协议未公开，直接报错并提示。
 */
object WebProxyRouter {

    fun route(
        spec: pro.openminis.app.ext.plugin.PluginSpec,
        credential: String,
        body: ByteArray,
        out: OutputStream,
        appContext: Context?,
        log: (String) -> Unit,
    ) {
        when (spec.webAdapter) {
            "deepseek" -> DeepSeekWebProxy.chatCompletions(appContext, credential, body, out, log)
            else -> DeepSeekWebProxy.chatCompletionsError(
                out,
                "插件「${spec.name}」声明了不支持的网页适配器：${spec.webAdapter}。" +
                    "当前仅支持 deepseek（WorkBuddy 网页协议未公开，暂无法真反代）",
            )
        }
    }
}

object DeepSeekWebProxy {

    private const val TAG = "DeepSeekWebProxy"
    private const val BASE = "https://chat.deepseek.com/api/v0"
    const val WASM_URL =
        "https://fe-static.deepseek.com/chat/static/sha3_wasm_bg.7b9ca65ddd.wasm"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Mobile Safari/537.36"

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .build()

    private val main = Handler(Looper.getMainLooper())

    class ProxyException(msg: String) : Exception(msg)

    // ---- 凭证 -----------------------------------------------------------

    /** 凭证格式：V47 起为 JSON {"token":..,"cookie":..}；兼容旧版纯 token/Cookie 串。 */
    data class Cred(val token: String, val cookie: String)

    fun parseCred(raw: String): Cred = when {
        raw.isBlank() -> Cred("", "")
        raw.trimStart().startsWith("{") -> {
            val o = runCatching { JSONObject(raw) }.getOrNull()
            Cred(o?.optString("token").orEmpty(), o?.optString("cookie").orEmpty())
        }
        else -> Cred(raw, "")
    }

    // ---- OpenAI 入口 ----------------------------------------------------

    /**
     * 处理一次 /v1/chat/completions。输出：流式=true 时写 chat.completion.chunk
     * 分片 + [DONE]；否则写完整 chat.completion JSON。出错写 502 JSON。
     */
    fun chatCompletions(
        appContext: Context?,
        credential: String,
        body: ByteArray,
        out: OutputStream,
        log: (String) -> Unit,
    ) {
        try {
            val cred = parseCred(credential)
            if (cred.token.isBlank()) {
                // 注意：这里故意用 502 而不是 401——上游聊天层把一切 401 显示成
                // 「Invalid API key」，用户会误以为是 Key 错了；502 会透出我们的文案。
                writeError(out, 502, "还没登录 DeepSeek：请到 设置›插件，点本插件的「打开网页」用端内登录页登录一次（token 自动抓取，不用手动复制）")
                return
            }
            val req = JSONObject(String(body, Charsets.UTF_8))
            val stream = req.optBoolean("stream", false)
            val model = req.optString("model", "deepseek-web")
            val prompt = buildPrompt(req.optJSONArray("messages"))

            val session = createSession(cred)
            val pow = solvePow(appContext, cred, log)
            val chatSse = completion(cred, session, prompt, model, pow)

            emit(chatSse, stream, out, model)
        } catch (e: Exception) {
            log("$TAG: ${e.message}")
            writeError(out, 502, e.message ?: "网页反代失败")
        }
    }

    /** 取最后一条用户消息作为网页 prompt；多轮历史拼进去保证上下文。 */
    private fun buildPrompt(messages: JSONArray?): String {
        if (messages == null || messages.length() == 0) return "你好"
        val sb = StringBuilder()
        for (i in 0 until messages.length()) {
            val m = messages.optJSONObject(i) ?: continue
            val role = m.optString("role")
            if (role == "system") continue
            val text = runCatching {
                val c = m.optJSONArray("content")
                if (c != null) {
                    buildString {
                        for (j in 0 until c.length()) {
                            val part = c.optJSONObject(j) ?: continue
                            if (part.optString("type") == "text") append(part.optString("text"))
                        }
                    }
                } else m.optString("content")
            }.getOrDefault(m.optString("content"))
            if (text.isBlank()) continue
            sb.append(if (role == "assistant" || role == "user") "【$role】" else "")
                .append(text).append("\n")
        }
        return sb.toString().trim().ifBlank { "你好" }
    }

    // ---- DeepSeek 网页 API ----------------------------------------------

    private fun api(cred: Cred, path: String, body: String): Request.Builder =
        Request.Builder()
            .url(BASE + path)
            .header("User-Agent", UA)
            .header("Authorization", "Bearer ${cred.token}")
            .apply {
                if (cred.cookie.isNotBlank()) header("Cookie", cred.cookie)
                header("Referer", "https://chat.deepseek.com/")
                header("Origin", "https://chat.deepseek.com")
                header("Accept", "application/json")
            }
            .post(body.toRequestBody("application/json".toMediaType()))

    private fun bizData(resp: okhttp3.Response, what: String): JSONObject {
        val text = resp.body?.string().orEmpty()
        val root = runCatching { JSONObject(text) }.getOrNull()
        val data = root?.optJSONObject("data")
        val bizCode = data?.optInt("biz_code", 0) ?: -1
        if (bizCode != 0) {
            throw ProxyException("$what 失败：${data?.optString("biz_msg")?.ifBlank { text.take(160) } ?: text.take(160)}")
        }
        return data?.optJSONObject("biz_data")
            ?: throw ProxyException("$what 失败：响应里没有 biz_data")
    }

    private fun createSession(cred: Cred): String {
        http.newCall(api(cred, "/chat_session/create", "{}").build()).execute().use { resp ->
            if (!resp.isSuccessful) throw ProxyException("建会话失败：HTTP ${resp.code}")
            return bizData(resp, "建会话")
                .optJSONObject("chat_session")?.optString("id").orEmpty()
                .also { if (it.isBlank()) throw ProxyException("建会话失败：拿不到会话 id") }
        }
    }

    private fun solvePow(appContext: Context?, cred: Cred, log: (String) -> Unit): String {
        http.newCall(
            api(cred, "/chat/create_pow_challenge", """{"target_path":"/api/v0/chat/completion"}""").build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) throw ProxyException("拿 PoW 挑战失败：HTTP ${resp.code}")
            val ch = bizData(resp, "拿 PoW 挑战").optJSONObject("challenge")
                ?: throw ProxyException("拿 PoW 挑战失败：响应里没有 challenge")
            return DeepSeekPow.solve(appContext, WASM_URL, ch)
                ?: throw ProxyException("PoW 求解失败（需要 WebView 环境）")
        }
    }

    private fun completion(
        cred: Cred,
        sessionId: String,
        prompt: String,
        model: String,
        powHeader: String,
    ): okhttp3.Response {
        val payload = JSONObject()
            .put("chat_session_id", sessionId)
            .put("parent_message_id", JSONObject.NULL)
            .put("model_type", if (model.contains("expert", true)) "expert" else "default")
            .put("prompt", prompt)
            .put("ref_file_ids", JSONArray())
            .put("thinking_enabled", true)
            .put("search_enabled", false)
            .put("preempt", false)
        val req = api(cred, "/chat/completion", payload.toString())
            .header("X-Ds-Pow-Response", powHeader)
            .header("Accept", "text/event-stream")
            .build()
        val resp = http.newCall(req).execute()
        if (!resp.isSuccessful) {
            val t = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
            resp.close()
            throw ProxyException("网页对话失败：HTTP ${resp.code} ${t.take(120)}")
        }
        return resp
    }

    // ---- SSE 转换 -------------------------------------------------------

    private val sseId = "web-" + System.currentTimeMillis()

    /** 网页 SSE → OpenAI 分片（流式）或完整 JSON（非流式）。 */
    private fun emit(
        resp: okhttp3.Response,
        stream: Boolean,
        out: OutputStream,
        model: String,
    ) {
        val content = StringBuilder()
        val reasoning = StringBuilder()
        var errored = false
        var errMsg = ""

        fun openAiChunk(delta: JSONObject, finish: String? = null) {
            val c = JSONObject()
                .put("id", sseId)
                .put("object", "chat.completion.chunk")
                .put("model", model)
                .put(
                    "choices",
                    JSONArray().put(
                        JSONObject()
                            .put("index", 0)
                            .put("delta", delta)
                            .put("finish_reason", finish ?: JSONObject.NULL),
                    ),
                )
            writeSse(out, "data: $c\n\n")
        }

        resp.body!!.byteStream().buffered().use { src ->
            if (stream) writeSseHeader(out)

            // 「p/o/v」操作符解析状态
            var path = ""
            var fragType = "RESPONSE"

            fun appendTo(chunk: String, p: String) {
                if (p.endsWith("/elapsed_secs")) return
                val target = when {
                    p.contains("search_results") || p.contains("search_status") -> return
                    else -> if (fragType == "THINK") reasoning else content
                }
                target.append(chunk)
                if (stream) {
                    val delta = JSONObject().put(
                        if (fragType == "THINK") "reasoning_content" else "content",
                        chunk,
                    )
                    openAiChunk(delta)
                }
            }

            val sb = StringBuilder()
            var sawFinish = false
            val buf = ByteArray(8192)
            while (!sawFinish) {
                val n = src.read(buf)
                if (n < 0) break
                sb.append(String(buf, 0, n, Charsets.UTF_8))
                var idx: Int
                while (sb.indexOf("\n\n").also { idx = it } >= 0) {
                    val block = sb.substring(0, idx)
                    sb.delete(0, idx + 2)
                    val lines = block.split('\n')
                    for (line in lines) {
                        val l = line.trim()
                        when {
                            l.startsWith("event:") -> {
                                val ev = l.removePrefix("event:").trim()
                                if (ev == "finish") sawFinish = true
                            }
                            l.startsWith("data:") -> {
                                val data = l.removePrefix("data:").trim()
                                if (data.isEmpty() || data == "[DONE]") continue
                                val o = runCatching { JSONObject(data) }.getOrNull()
                                if (o == null) continue

                                // hint 错误：直接终止
                                val hint = o.optString("type")
                                if (o.has("content") && (hint == "error")) {
                                    errored = true
                                    errMsg = o.optString("content")
                                    sawFinish = true
                                    break
                                }

                                if (o.has("p")) {
                                    path = o.optString("p")
                                    if (o.optString("o") == "APPEND" &&
                                        path == "response/fragments"
                                    ) {
                                        val arr = o.optJSONArray("v")
                                        if (arr != null && arr.length() > 0) {
                                            fragType = arr.optJSONObject(0)
                                                ?.optString("type", "RESPONSE")
                                                ?.uppercase() ?: "RESPONSE"
                                        }
                                        continue
                                    }
                                } else if (o.has("v") && o.optJSONObject("v") != null) {
                                    // 初始快照：读 fragments 类型
                                    val frags = o.optJSONObject("v")
                                        ?.optJSONObject("response")
                                        ?.optJSONArray("fragments")
                                    if (frags != null && frags.length() > 0) {
                                        fragType = frags.optJSONObject(0)
                                            ?.optString("type", "RESPONSE")
                                            ?.uppercase() ?: "RESPONSE"
                                    }
                                    continue
                                }

                                val hasO = o.has("o")
                                if (o.has("p") || hasO || o.has("v")) {
                                    if (hasO && o.optString("o").uppercase() != "APPEND") continue
                                    if (o.opt("v") == null || o.opt("v") == JSONObject.NULL) continue
                                    val v = o.opt("v")
                                    if (v !is String) continue
                                    if (path.endsWith("/content")) appendTo(v, path)
                                }
                            }
                        }
                        if (errored) break
                    }
                }
            }

            if (stream) {
                if (errored && errMsg.isNotBlank()) {
                    openAiChunk(JSONObject().put("content", "[网页端错误] $errMsg"))
                }
                openAiChunk(JSONObject(), finish = if (errored) "error" else "stop")
                writeSse(out, "data: [DONE]\n\n")
                out.flush()
            } else {
                if (errored) {
                    writeError(out, 400, errMsg)
                } else {
                    val msg = JSONObject()
                        .put("role", "assistant")
                        .put("content", content.toString())
                        .put("reasoning_content", reasoning.toString())
                    writeJson(
                        out, 200,
                        JSONObject()
                            .put("id", sseId)
                            .put("object", "chat.completion")
                            .put("model", model)
                            .put(
                                "choices",
                                JSONArray().put(
                                    JSONObject()
                                        .put("index", 0)
                                        .put("message", msg)
                                        .put("finish_reason", "stop"),
                                ),
                            )
                            .toString(),
                    )
                }
            }
        }
    }

    // ---- HTTP 工具 ------------------------------------------------------

    private fun writeSse(out: OutputStream, s: String) {
        out.write(s.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun writeSseHeader(out: OutputStream) {
        val h = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: text/event-stream; charset=utf-8\r\n" +
            "Cache-Control: no-cache\r\n" +
            "Connection: close\r\n\r\n"
        out.write(h.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun writeJson(out: OutputStream, code: Int, body: String) {
        val h = "HTTP/1.1 $code ${if (code == 200) "OK" else "Error"}\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(h.toByteArray(Charsets.UTF_8))
        out.write(body.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun writeError(out: OutputStream, code: Int, msg: String) {
        writeJson(out, code, JSONObject().put("error", JSONObject().put("message", msg)).toString())
    }

    /** 供 WebProxyRouter 直接写错误（保持 OpenAI 风格）。 */
    fun chatCompletionsError(out: OutputStream, msg: String) = writeError(out, 501, msg)
}

/**
 * PoW 求解器：在端内无头 WebView 里加载 DeepSeek 前端自带的 sha3 wasm，
 * 复刻 wasm_solve 的调用约定（与 ds-free-api 的 Rust 实现一致）：
 *
 *  - prefix = "salt_expireAt_"
 *  - solve(retptr, challengePtr, len, prefixPtr, len, difficulty)
 *  - retptr: [0..4)=status i32, [8..16)=answer f64
 *  - X-Ds-Pow-Response = base64(JSON{algorithm, challenge, salt, answer, signature, target_path})
 */
object DeepSeekPow {

    private const val JS_TEMPLATE = """(async () => {
  try {
    const c = JSON.parse('__CH__');
    const wasmUrl = '__WASM__';
    const resp = await fetch(wasmUrl, { credentials: 'omit' });
    if (!resp.ok) throw new Error('wasm http ' + resp.status);
    const bytes = await resp.arrayBuffer();
    const mod = await WebAssembly.instantiate(bytes, {});
    const exp = mod.instance.exports;
    const names = Object.keys(exp);
    const addS = exp['__wbindgen_add_to_stack_pointer'];
    let alloc = exp['__wbindgen_malloc'];
    if (!alloc) {
      alloc = names
        .filter(n => n.startsWith('__wbindgen_export'))
        .map(n => exp[n])
        .find(f => typeof f === 'function' && f.length === 2);
    }
    let solve = exp['wasm_solve'];
    if (!solve) {
      solve = names
        .filter(n => n.toLowerCase().indexOf('solve') >= 0)
        .map(n => exp[n])
        .find(f => typeof f === 'function');
    }
    if (!addS || !alloc || !solve || !exp['memory']) throw new Error('wasm exports not found');
    const mem = exp['memory'];
    const enc = new TextEncoder();
    function writeStr(s) {
      const b = enc.encode(s);
      const ptr = alloc(b.length, 1);
      new Uint8Array(mem.buffer, ptr, b.length).set(b);
      return [ptr, b.length];
    }
    const prefix = c.salt + '_' + c.expire_at + '_';
    const retptr = addS(-16);
    const pc = writeStr(c.challenge);
    const pp = writeStr(prefix);
    solve(retptr, pc[0], pc[1], pp[0], pp[1], c.difficulty);
    const dv = new DataView(mem.buffer);
    const status = dv.getInt32(retptr, true);
    const value = dv.getFloat64(retptr + 8, true);
    addS(16);
    if (!status) return JSON.stringify({ error: 'PoW no solution' });
    const header = JSON.stringify({
      algorithm: c.algorithm, challenge: c.challenge, salt: c.salt,
      answer: Math.trunc(value), signature: c.signature, target_path: c.target_path,
    });
    const b64 = btoa(header);
    return JSON.stringify({ pow: b64 });
  } catch (e) {
    return JSON.stringify({ error: String(e && e.message || e) });
  }
})()
"""

    private val main = Handler(Looper.getMainLooper())

    /** 阻塞求解（网关 worker 线程可调）；返回 base64 的 X-Ds-Pow-Response，失败 null。 */
    fun solve(appContext: Context?, wasmUrl: String, challenge: JSONObject): String? {
        val ctx = appContext ?: return null
        val latch = CountDownLatch(1)
        var result: String? = null
        main.post {
            try {
                @SuppressLint("SetJavaScriptEnabled")
                val wv = WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    CookieManager.getInstance().setAcceptCookie(true)
                }
                val js = JS_TEMPLATE
                    .replace("__CH__", challenge.toString().replace("'", "\\'"))
                    .replace("__WASM__", wasmUrl)
                wv.evaluateJavascript(js) { v ->
                    result = runCatching {
                        val o = JSONObject(v.trim().trim('"').replace("\\\"", "\"").replace("\\\\", "\\"))
                        if (o.optString("error").isBlank()) o.optString("pow") else null
                    }.getOrNull()
                    latch.countDown()
                    main.post { wv.destroy() }
                }
            } catch (e: Exception) {
                latch.countDown()
            }
        }
        if (!latch.await(20, TimeUnit.SECONDS)) return null
        return result
    }
}
