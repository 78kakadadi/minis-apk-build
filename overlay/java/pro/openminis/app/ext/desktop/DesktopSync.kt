package pro.openminis.app.ext.desktop

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import pro.openminis.app.MinisApp
import pro.openminis.app.data.db.ChatSessionEntity
import pro.openminis.app.data.db.MessageEntity
import java.util.concurrent.TimeUnit

/**
 * V45 双向对话同步（手机 ↔ Minis Pro 电脑端）。
 *
 * 用户要求：连上电脑后，进入 Minis Pro 的所有对话都要同步；
 * 手机端对话更全面（updatedAt 更新 / 消息更多）时，以手机端为准向电脑端推。
 * 电脑端新对话也要拉到手机端，出现在会话列表里。
 *
 * 数据通道：契约 §7 —— /api/sync/manifest + /api/sync/pull + /api/sync/push。
 * 本地读写：直接用上游 ChatDao（MinisApp.database.chatDao()），不绕 UI 层。
 *
 * 合并规则（与契约 §7 一致）：
 *  - 会话按 id 对齐；两边都有 → updatedAt 大者胜；
 *  - 消息按 id 取并集，本端已有同 id 且内容一致的不重插；
 *  - 删除走墓碑（deletedAt），这里只做「补齐」，不主动删本地会话。
 */
object DesktopSync {

    private const val TAG = "DesktopSync"
    private const val PULL_PAGE_LIMIT = 50

    data class Result(
        val pulledConversations: Int = 0,
        val pulledMessages: Int = 0,
        val pushedConversations: Int = 0,
        val conflicts: Int = 0,
        val error: String = "",
    ) {
        val ok: Boolean get() = error.isBlank()
    }

    // ---- HTTP -----------------------------------------------------------

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun get(host: DesktopHost, path: String): JSONObject? {
        val req = Request.Builder()
            .url(host.baseUrl.trimEnd('/') + path)
            .header("Authorization", "Bearer ${host.token}")
            .get()
            .build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string()?.let { runCatching { JSONObject(it) }.getOrNull() }
        }
    }

    private fun post(host: DesktopHost, path: String, body: JSONObject): JSONObject? {
        val req = Request.Builder()
            .url(host.baseUrl.trimEnd('/') + path)
            .header("Authorization", "Bearer ${host.token}")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string()?.let { runCatching { JSONObject(it) }.getOrNull() }
        }
    }

    // ---- 入口 -----------------------------------------------------------

    /**
     * 全量同步一轮：先推（手机赢则覆盖电脑），再拉（电脑新内容补进手机）。
     * 顺序很重要：先推可以让「手机更全」的会话先在电脑端落地，
     * 再拉时 manifest 里的 updatedAt 就是合并后的新值，不会来回覆盖。
     */
    suspend fun syncNow(context: Context, host: DesktopHost): Result =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext as? MinisApp
                ?: return@withContext Result(error = "应用未就绪")
            val dao = app.database.chatDao()
            val chat = app.chatRepositoryOrNull
                ?: return@withContext Result(error = "会话仓库未就绪")

            if (!DesktopClient.ping(host.baseUrl)) {
                return@withContext Result(error = "电脑不在线")
            }

            val out0 = Result()
            var out = out0
            try {
                // ---- 推：手机会话 → 电脑 ------------------------------------
                val pushBody = JSONObject()
                    .put("deviceId", DesktopStore(context).deviceId())
                val convs = JSONArray()
                var pushedCount = 0
                val sessions = runCatching { dao.observeSessions().first() }
                    .getOrDefault(emptyList())
                val since = host.lastSyncAt
                for (s in sessions) {
                    // 只推上次同步后有变化的，首次全量
                    if (since > 0 && s.updatedAt <= since) continue
                    val messages = runCatching { chat.loadMessages(s.id) }
                        .getOrDefault(emptyList())
                    val arr = JSONArray()
                    for (m in messages) {
                        arr.put(messageToJson(m))
                    }
                    if (arr.length() == 0) continue
                    convs.put(
                        JSONObject()
                            .put("id", s.id)
                            .put("title", s.title ?: "")
                            .put("createdAt", s.createdAt)
                            .put("updatedAt", s.updatedAt)
                            .put("messageCount", arr.length())
                            .put("messages", arr),
                    )
                    pushedCount++
                }
                pushBody.put("conversations", convs)
                if (pushedCount > 0) {
                    post(host, "/api/sync/push", pushBody)?.let { r ->
                        out = out.copy(
                            pushedConversations = r.optInt("applied", pushedCount),
                            conflicts = r.optJSONArray("conflicts")?.length() ?: 0,
                        )
                    }
                }

                // ---- 拉：电脑会话 → 手机 ------------------------------------
                val manifest = get(host, "/api/sync/manifest")
                if (manifest == null) {
                    return@withContext out.copy(
                        error = if (pushedCount > 0) out.error else "拿不到电脑端对话清单",
                    )
                }
                val remote = manifest.optJSONArray("conversations") ?: JSONArray()
                val localIds = sessions.associate { it.id to it.updatedAt }.toMutableMap()
                var pulled = 0
                var pulledMsgs = 0
                for (i in 0 until remote.length()) {
                    val item = remote.optJSONObject(i) ?: continue
                    val rid = item.optString("id")
                    val rUpd = item.optLong("updatedAt")
                    if (rid.isBlank()) continue
                    val localUpd = localIds[rid]
                    // 本端更新 → 跳过（手机更全，刚才已经推过去了）
                    if (localUpd != null && localUpd >= rUpd) continue

                    val detail = get(host, "/api/conversations/$rid")
                        ?.optJSONObject("conversation") ?: continue
                    val remoteMsgs = detail.optJSONArray("messages") ?: JSONArray()

                    val session = if (localUpd == null) {
                        // 新会话：直接按远端 id 建（合并按 id 对齐，id 必须一致，
                        // 不能用 createSession 的随机 UUID）
                        val now = System.currentTimeMillis()
                        ChatSessionEntity(
                            id = rid,
                            title = detail.optString("title").ifBlank { "来自电脑" },
                            modelId = detail.optString("modelId").ifBlank { "desktop" },
                            createdAt = detail.optLong("createdAt", now),
                            updatedAt = rUpd,
                            lastMessage = detail.optString("lastMessage").ifBlank { null },
                            source = "desktop-sync",
                        ).also { dao.insertSession(it) }.also {
                            localIds[rid] = it.updatedAt
                        }
                    } else null

                    // 消息并集：按远端 id 补缺
                    val existing = runCatching { chat.loadMessages(rid) }
                        .getOrDefault(emptyList())
                        .associateBy { it.id }
                    var order = existing.values.maxOfOrNull { it.sortOrder } ?: 0
                    for (j in 0 until remoteMsgs.length()) {
                        val m = remoteMsgs.optJSONObject(j) ?: continue
                        val mid = m.optString("id").ifBlank { "rsync_${rid}_$j" }
                        if (existing.containsKey(mid)) continue
                        val text = m.optString("text")
                        dao.insertMessage(
                            MessageEntity(
                                id = mid,
                                sessionId = rid,
                                role = m.optString("role").ifBlank { "assistant" },
                                partsJson = JSONArray()
                                    .put(JSONObject().put("type", "text").put("value", text))
                                    .toString(),
                                createdAt = m.optLong("createdAt", System.currentTimeMillis()),
                                reasoningContent = m.optString("reasoning").ifBlank { null },
                                sortOrder = ++order,
                            ),
                        )
                        pulledMsgs++
                    }
                    dao.updateLastMessage(
                        rid,
                        detail.optString("lastMessage").ifBlank { null },
                        rUpd,
                    )
                    pulled++
                }
                out = out.copy(pulledConversations = pulled, pulledMessages = pulledMsgs)
            } catch (e: Exception) {
                Log.w(TAG, "sync failed", e)
                out = out.copy(error = e.message ?: "同步失败")
            }

            // 记录同步时间，下次增量
            if (out.ok) {
                DesktopStore(context).upsert(host.copy(lastSyncAt = System.currentTimeMillis()))
            }
            out
        }

    // ---- 序列化 ---------------------------------------------------------

    /** 本地 MessageEntity → 契约消息格式。 */
    private fun messageToJson(m: MessageEntity): JSONObject {
        val text = runCatching {
            val arr = JSONArray(m.partsJson)
            buildString {
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    if (p.optString("type") == "text") append(p.optString("value"))
                }
            }
        }.getOrDefault(m.partsJson)
        return JSONObject()
            .put("id", m.id)
            .put("role", m.role)
            .put("text", text)
            .put("createdAt", m.createdAt)
            .put("reasoning", m.reasoningContent ?: "")
            .put("error", m.errorInfo ?: "")
    }
}

/**
 * V46 常驻自动同步：连上电脑后体验对齐 WorkBuddy 多端——
 * 对话全自动双向同步，用户不需要点任何按钮。
 *
 * 两条触发线：
 *  1. 监听本地会话变化（新增消息 / 改标题）→ 防抖后自动推送；
 *  2. 每 90 秒定时做一轮完整同步（拉电脑新对话 + 兜底推送）。
 * 断开连接即停，不后台空转。
 */
object DesktopAutoSync {

    private const val TAG = "DesktopAutoSync"
    private const val TICK_MS = 90_000L
    private const val DEBOUNCE_MS = 4_000L

    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO,
    )
    @Volatile private var runningHostId: String? = null
    @Volatile private var lastPushAt = 0L
    private var job: kotlinx.coroutines.Job? = null

    @Synchronized
    fun start(context: Context, hostId: String) {
        if (runningHostId == hostId) return
        stop()
        val app = context.applicationContext as? MinisApp ?: return
        runningHostId = hostId
        job = scope.launch {
            Log.i(TAG, "auto sync started for $hostId")
            // 1) 先做一轮，让电脑对话立刻出现在手机列表（WorkBuddy 体验的关键）
            syncQuietly(context, hostId)

            val dao = app.database.chatDao()
            // 2) 本地会话变化 → 防抖推送
            val collector = launch {
                runCatching {
                    dao.observeSessions()
                        .debounce(DEBOUNCE_MS)
                        .collect {
                            if (runningHostId == null) return@collect
                            val now = System.currentTimeMillis()
                            // 避免拉取写入又触发一轮推送的回环：8 秒内不重复推
                            if (now - lastPushAt < 8_000) return@collect
                            lastPushAt = now
                            syncQuietly(context, hostId)
                        }
                }
            }
            // 3) 定时兜底
            val ticker = launch {
                while (runningHostId != null) {
                    kotlinx.coroutines.delay(TICK_MS)
                    lastPushAt = System.currentTimeMillis()
                    syncQuietly(context, hostId)
                }
            }
            kotlinx.coroutines.joinAll(collector, ticker)
        }
    }

    @Synchronized
    fun stop() {
        runningHostId = null
        job?.cancel()
        job = null
    }

    private suspend fun syncQuietly(context: Context, hostId: String) {
        val host = DesktopConnection.hostOf(hostId) ?: return
        val r = DesktopSync.syncNow(context, host)
        if (!r.ok) Log.d(TAG, "auto sync skip: ${r.error}")
    }
}
