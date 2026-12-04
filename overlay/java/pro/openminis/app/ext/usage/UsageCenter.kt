package pro.openminis.app.ext.usage

import android.content.Context
import pro.openminis.app.ext.opencode.api.TokenUsage
import org.json.JSONObject
import java.io.File

/**
 * Token 用量的真实采集入口（热力图 / Token 用量页的数据源）。
 *
 * 落盘用 JSONL 追加：追加写几乎不耗 IO，崩溃最多丢最后一行，
 * 也不会像整文件重写那样在写一半时读到残缺 JSON。
 *
 * 采集点：
 * - 免费 token（普通对话 + 群聊免费成员）：[pro.openminis.app.ext.opencode.bridge.OpenAiBridgeServer]
 *   在收到 opencode 的用量事件后记录；
 * - 群聊里绑定已存 API 的成员：直连外部 API，bridge 看不到，由群聊引擎记录。
 *
 * 为什么要持有 applicationContext：记账可能发生在任何线程、任何时机（桥接线程、
 * 群聊协程），不能指望界面先打开过。之前只在 FreeTokenManager 构造时初始化，
 * 结果「先聊天、后进热力图」的用户第一屏全是空的——现在 record 自己会补初始化。
 */
object UsageCenter {

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var file: File? = null

    private val heatmap = TokenHeatmap()

    /** 累计写入的事件数（含冷启动载入的历史），用于界面诊断。 */
    @Volatile
    var recordedEvents: Long = 0L
        private set

    /** 因文件不可写而丢弃的事件数。>0 说明存储有问题。 */
    @Volatile
    var droppedEvents: Long = 0L
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
        ensureInit(context.applicationContext)
    }

    /** 幂等初始化：读取历史事件、确定落盘文件。 */
    fun ensureInit(context: Context) {
        if (file != null) return
        synchronized(this) {
            if (file != null) return
            appContext = context.applicationContext
            val f = File(context.filesDir, "token-usage-events.jsonl")
            file = f
            if (f.exists()) {
                runCatching {
                    var n = 0L
                    f.forEachLine { line ->
                        if (line.isBlank()) return@forEachLine
                        runCatching { eventFromJson(JSONObject(line)) }.getOrNull()?.let {
                            heatmap.record(it)
                            n++
                        }
                    }
                    recordedEvents = n
                }
            }
        }
    }

    /** 一次真实调用的用量。bridge（免费）与群聊引擎（绑定 API）可能并发记账，这里串行化。 */
    fun record(event: UsageEvent) {
        // 没初始化过就自己补上：否则事件只进内存，进程一重启就全丢了
        if (file == null) {
            appContext?.let { ensureInit(it) }
        }
        synchronized(this) {
            heatmap.record(event)
            recordedEvents += 1
            val f = file
            if (f == null) {
                droppedEvents += 1
                return
            }
            runCatching {
                f.parentFile?.mkdirs()
                f.appendText(eventToJson(event).toString() + "\n")
            }.onFailure { droppedEvents += 1 }
        }
    }

    fun heatmap(): TokenHeatmap = heatmap

    /** 落盘文件的大小与路径，界面上用来判断「是不是根本没写进去」。 */
    fun storageInfo(): String {
        val f = file ?: return "未初始化"
        if (!f.exists()) return "文件还不存在（还没有任何调用）"
        val kb = (f.length() / 1024.0).let { String.format("%.1f", it) }
        return "${f.name} · $kb KB"
    }

    fun clearAll() {
        synchronized(this) {
            heatmap.clear()
            recordedEvents = 0
            droppedEvents = 0
            runCatching { file?.delete() }
        }
    }

    // ---- JSONL 序列化 ------------------------------------------------------

    private fun eventToJson(e: UsageEvent): JSONObject = JSONObject()
        .put("provider", e.provider)
        .put("model", e.model)
        .put("input", e.usage.input)
        .put("output", e.usage.output)
        .put("cacheRead", e.usage.cacheRead)
        .put("cacheWrite", e.usage.cacheWrite)
        .put("timestamp", e.timestamp)
        .put("sessionId", e.sessionId)
        .put("memberId", e.memberId)
        .put("personaId", e.personaId)
        .put("tokenReported", e.tokenReported)

    private fun eventFromJson(o: JSONObject): UsageEvent = UsageEvent(
        provider = o.optString("provider"),
        model = o.optString("model"),
        usage = TokenUsage(
            input = o.optLong("input"),
            output = o.optLong("output"),
            cacheRead = o.optLong("cacheRead"),
            cacheWrite = o.optLong("cacheWrite"),
        ),
        timestamp = o.optLong("timestamp"),
        sessionId = o.optString("sessionId"),
        memberId = o.optString("memberId"),
        personaId = o.optString("personaId"),
        tokenReported = o.optBoolean("tokenReported", true),
    )
}
