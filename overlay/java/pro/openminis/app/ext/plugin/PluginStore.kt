package pro.openminis.app.ext.plugin

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 已安装插件：清单 + 用户开关 + 本地状态。 */
data class InstalledPlugin(
    val spec: PluginSpec,
    val enabled: Boolean = true,
    val autoUpdate: Boolean = true,
    val installedAt: Long = 0L,
    /** 上次检查到的远端版本，仅用于提示「有更新」，不参与展示逻辑。 */
    val latestVersion: String = "",
    /** 更新检查的最近结果，例如「已是最新」「下载失败：…」。 */
    val updateNote: String = "",
) {
    val id: String get() = spec.id
    val hasUpdate: Boolean
        get() = latestVersion.isNotBlank() &&
            PluginSpecParser.compareVersion(latestVersion, spec.version) > 0
}

/**
 * 插件索引与目录管理。
 *
 * 两处数据：
 *  - `filesDir/plugins/index.json`：清单 + 开关。启动时一次读入，之后每次变更整体写回
 *    （插件数量上限只有几十，整体写回比增量 MERGE 可靠得多）。
 *  - `filesDir/plugins/<id>/`：插件自己的文件，卸载时整目录删除。
 *
 * 所有写操作都加锁：导入、开关、卸载可能同时被 UI 与网关线程触发。
 */
class PluginStore(context: Context) {

    private val app = context.applicationContext
    private val lock = Any()

    val root: File = File(app.filesDir, "plugins").apply { mkdirs() }
    private val indexFile: File = File(root, "index.json")

    fun list(): List<InstalledPlugin> = synchronized(lock) { readIndex() }

    fun find(id: String): InstalledPlugin? = list().firstOrNull { it.id == id }

    fun dirOf(id: String): File = File(root, id)

    /** 某个类型已安装的数量（上限判定用）。 */
    fun countOf(kind: PluginKind): Int = list().count { it.spec.kind == kind }

    fun upsert(plugin: InstalledPlugin) = synchronized(lock) {
        val all = readIndex().toMutableList()
        val idx = all.indexOfFirst { it.id == plugin.id }
        if (idx >= 0) all[idx] = plugin else all += plugin
        writeIndex(all)
    }

    fun setEnabled(id: String, on: Boolean) = update(id) { it.copy(enabled = on) }

    fun setAutoUpdate(id: String, on: Boolean) = update(id) { it.copy(autoUpdate = on) }

    fun setUpdateState(id: String, latest: String, note: String) =
        update(id) { it.copy(latestVersion = latest, updateNote = note) }

    fun remove(id: String) = synchronized(lock) {
        writeIndex(readIndex().filterNot { it.id == id })
        runCatching { dirOf(id).deleteRecursively() }
    }

    /** 一键关闭全部（闪退保护触发时调用）。 */
    fun disableAll(): Int = synchronized(lock) {
        val all = readIndex()
        writeIndex(all.map { it.copy(enabled = false) })
        all.count { it.enabled }
    }

    fun anyEnabled(): Boolean = list().any { it.enabled }

    private fun update(id: String, block: (InstalledPlugin) -> InstalledPlugin) = synchronized(lock) {
        val all = readIndex().toMutableList()
        val idx = all.indexOfFirst { it.id == id }
        if (idx >= 0) {
            all[idx] = block(all[idx])
            writeIndex(all)
        }
    }

    private fun readIndex(): List<InstalledPlugin> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let(::fromJson)
            }
        }.getOrElse { emptyList() }
    }

    private fun writeIndex(all: List<InstalledPlugin>) {
        runCatching {
            root.mkdirs()
            val arr = JSONArray()
            all.forEach { arr.put(toJson(it)) }
            // 先写临时文件再改名：写一半被杀不会留下半截 JSON
            val tmp = File(root, "index.json.tmp")
            tmp.writeText(arr.toString())
            if (indexFile.exists()) indexFile.delete()
            tmp.renameTo(indexFile)
        }
    }

    private fun toJson(p: InstalledPlugin): JSONObject = JSONObject()
        .put("id", p.spec.id)
        .put("name", p.spec.name)
        .put("version", p.spec.version)
        .put("author", p.spec.author)
        .put("description", p.spec.description)
        .put("kind", p.spec.kind.wire)
        .put("webUrl", p.spec.webUrl)
        .put("apiBaseUrl", p.spec.apiBaseUrl)
        .put("models", PluginSpecParser.modelArray(p.spec.apiModels))
        .put("credentialHint", p.spec.credentialHint)
        .put("updateUrl", p.spec.updateUrl)
        .put("themeEntry", p.spec.themeEntry)
        .put("webAdapter", p.spec.webAdapter)
        .put("enabled", p.enabled)
        .put("autoUpdate", p.autoUpdate)
        .put("installedAt", p.installedAt)
        .put("latestVersion", p.latestVersion)
        .put("updateNote", p.updateNote)

    private fun fromJson(o: JSONObject): InstalledPlugin? {
        val id = o.optString("id").trim()
        if (id.isBlank()) return null
        val models = mutableListOf<String>()
        o.optJSONArray("models")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).trim().takeIf { it.isNotBlank() }?.let(models::add)
            }
        }
        return InstalledPlugin(
            spec = PluginSpec(
                id = id,
                name = o.optString("name", id),
                version = o.optString("version", "0.0.0"),
                author = o.optString("author", "未知作者"),
                description = o.optString("description"),
                kind = PluginKind.of(o.optString("kind")),
                webUrl = o.optString("webUrl"),
                apiBaseUrl = o.optString("apiBaseUrl"),
                apiModels = models,
                credentialHint = o.optString("credentialHint"),
                updateUrl = o.optString("updateUrl"),
                themeEntry = o.optString("themeEntry"),
                webAdapter = o.optString("webAdapter"),
            ),
            enabled = o.optBoolean("enabled", true),
            autoUpdate = o.optBoolean("autoUpdate", true),
            installedAt = o.optLong("installedAt"),
            latestVersion = o.optString("latestVersion"),
            updateNote = o.optString("updateNote"),
        )
    }
}

/** 插件凭证（反代网页 AI 时需要 Cookie / Token）。加密保存，界面只显示尾号。 */
class PluginCredentialStore(context: Context) {

    private val app = context.applicationContext
    private val prefs by lazy {
        pro.openminis.app.util.EncryptedPrefsFactory.safeCreate(app, "plugin_credentials")
    }

    fun get(pluginId: String): String = prefs.getString(key(pluginId), null).orEmpty()

    fun put(pluginId: String, value: String) {
        prefs.edit().putString(key(pluginId), value.trim()).apply()
    }

    fun clear(pluginId: String) {
        prefs.edit().remove(key(pluginId)).apply()
    }

    fun masked(pluginId: String): String {
        val v = get(pluginId)
        if (v.isBlank()) return ""
        return if (v.length <= 8) "••••" else "••••" + v.takeLast(4)
    }

    private fun key(id: String) = "cred_$id"
}
