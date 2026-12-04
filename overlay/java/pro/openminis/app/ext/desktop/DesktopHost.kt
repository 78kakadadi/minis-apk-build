package pro.openminis.app.ext.desktop

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 一台已配对的电脑。
 *
 * 只存连接必需的信息；对话本身不在这里（那是上游 Room 的事）。
 */
data class DesktopHost(
    val id: String,
    val name: String,
    val baseUrl: String,
    val token: String,
    val fingerprint: String? = null,
    val os: String = "",
    val arch: String = "",
    val version: String = "",
    val kind: String = "local",
    val lastSeenAt: Long = 0L,
    val lastSyncAt: Long = 0L,
    val modelCount: Int = 0,
    val conversationCount: Int = 0,
    val online: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("baseUrl", baseUrl)
        .put("token", token)
        .put("fingerprint", fingerprint ?: "")
        .put("os", os)
        .put("arch", arch)
        .put("version", version)
        .put("kind", kind)
        .put("lastSeenAt", lastSeenAt)
        .put("lastSyncAt", lastSyncAt)
        .put("modelCount", modelCount)
        .put("conversationCount", conversationCount)
        .put("online", online)

    companion object {
        fun fromJson(o: JSONObject) = DesktopHost(
            id = o.optString("id"),
            name = o.optString("name"),
            baseUrl = o.optString("baseUrl"),
            token = o.optString("token"),
            fingerprint = o.optString("fingerprint").ifBlank { null },
            os = o.optString("os"),
            arch = o.optString("arch"),
            version = o.optString("version"),
            kind = o.optString("kind", "local"),
            lastSeenAt = o.optLong("lastSeenAt"),
            lastSyncAt = o.optLong("lastSyncAt"),
            modelCount = o.optInt("modelCount"),
            conversationCount = o.optInt("conversationCount"),
            online = o.optBoolean("online"),
        )
    }
}

/**
 * 设备列表的落盘。
 *
 * 用 SharedPreferences 存一段 JSON：数量级只有个位数，不值得为它开一张 Room 表、
 * 更不值得动上游 AppDatabase 的版本号（一动就要写 migration，写错就启动崩溃）。
 */
class DesktopStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("minis_desktop", Context.MODE_PRIVATE)

    fun hosts(): List<DesktopHost> {
        val raw = prefs.getString(KEY_HOSTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { DesktopHost.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<DesktopHost>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_HOSTS, arr.toString()).apply()
    }

    fun upsert(host: DesktopHost): List<DesktopHost> {
        val list = hosts().toMutableList()
        val idx = list.indexOfFirst { it.id == host.id }
        if (idx >= 0) list[idx] = host else list.add(host)
        save(list)
        return list
    }

    fun remove(id: String): List<DesktopHost> {
        val list = hosts().filterNot { it.id == id }
        save(list)
        return list
    }

    fun get(id: String): DesktopHost? = hosts().firstOrNull { it.id == id }

    /** 本机生成的稳定设备标识，配对时上报给电脑端做去重。 */
    fun deviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val id = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        return id
    }

    fun deviceName(): String {
        val model = android.os.Build.MODEL ?: "Android"
        return "手机 · $model"
    }

    private companion object {
        const val KEY_HOSTS = "hosts"
        const val KEY_DEVICE_ID = "device_id"
    }
}
