package pro.openminis.app.ext.plugin

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import pro.openminis.app.data.model.LLMModel
import pro.openminis.app.data.model.ModelEntry
import pro.openminis.app.data.model.ModelGroup
import pro.openminis.app.data.model.ProviderCredential
import pro.openminis.app.data.model.ProviderInstance
import pro.openminis.app.data.model.ProviderType
import pro.openminis.app.data.repository.ProviderRepository
import java.io.File

/** 插件系统运行状态。 */
sealed interface PluginStatus {
    data object Off : PluginStatus
    data class Running(
        val port: Int,
        val providerCount: Int,
        val merged: Boolean,
    ) : PluginStatus

    data class Error(val message: String) : PluginStatus
}

/**
 * 插件系统门面。
 *
 * 三件事：
 *  1. 启动本地网关（所有反代插件共用）；
 *  2. 为每个启用的网页 AI 插件注册一个「AI 供应商」，地址指向网关的子路径；
 *  3. **每次启动都把供应商 URL 刷一遍** —— 端口可能变，旧地址会连不上。
 *
 * 合并模式（[setMerged]）把所有反代插件收进一个供应商，只暴露一个 URL：
 * 网关按请求里的 model 路由到具体插件，用户侧看到的就是「一个接口」。
 */
object PluginRegistry {

    private const val PREFS = "minis_plugins"
    private const val KEY_MERGED = "merged"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var app: Context? = null

    private val store: PluginStore?
        get() = app?.let { PluginStore(it) }

    private val creds: PluginCredentialStore?
        get() = app?.let { PluginCredentialStore(it) }

    private val gateway: PluginGateway by lazy {
        PluginGateway(
            store = store ?: error("插件系统未初始化"),
            credentials = creds ?: error("插件系统未初始化"),
            log = { writeLog(it) },
            appContext = app,
        )
    }

    private val _status = MutableStateFlow<PluginStatus>(PluginStatus.Off)
    val status: StateFlow<PluginStatus> = _status.asStateFlow()

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        scope.launch {
            // 等上游 ProviderRepository 读完配置，否则注册时 instances 是空列表
            delay(700)
            reload()
        }
    }

    fun isMerged(): Boolean = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        ?.getBoolean(KEY_MERGED, false) ?: false

    fun setMerged(on: Boolean) {
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_MERGED, on)?.apply()
        reload()
    }

    /** 重新扫描插件、重启网关、刷新全部供应商 URL。 */
    @Synchronized
    fun reload() {
        val ctx = app ?: return
        scope.launch {
            val s = PluginStore(ctx)
            val plugins = s.list()
            val webAi = plugins.filter { it.spec.kind == PluginKind.WEB_AI && it.spec.canServeApi }
            val enabledWebAi = webAi.filter { it.enabled }

            if (enabledWebAi.isEmpty()) {
                gateway.stop()
                // 没有可用插件时也要把旧供应商的模型摘掉，否则聊天页还能选到死地址
                syncProviders(ctx, emptyList())
                _status.value = PluginStatus.Off
                return@launch
            }

            _status.value = runCatching {
                gateway.start()
                syncProviders(ctx, enabledWebAi)
                PluginStatus.Running(
                    port = gateway.port,
                    providerCount = if (isMerged()) 1 else enabledWebAi.size,
                    merged = isMerged(),
                )
            }.getOrElse { e ->
                writeLog("插件系统启动失败：${e.message}")
                PluginStatus.Error("插件网关启动失败：${e.message}")
            }
        }
    }

    // ---- 安装 / 卸载 / 开关 --------------------------------------------

    fun importZip(uri: Uri): ImportResult {
        val ctx = app ?: return ImportResult(false, "插件系统未初始化")
        val result = PluginInstaller(PluginStore(ctx)).importFrom(uri, ctx.contentResolver)
        if (result.ok) {
            val p = result.plugin
            if (p != null && p.autoUpdate) checkUpdateAsync(p.id)
            reload()
        }
        return result
    }

    fun importFromPath(path: String): ImportResult {
        val ctx = app ?: return ImportResult(false, "插件系统未初始化")
        val result = PluginInstaller(PluginStore(ctx)).importFromFile(File(path))
        if (result.ok) reload()
        return result
    }

    fun uninstall(id: String) {
        val ctx = app ?: return
        PluginStore(ctx).remove(id)
        PluginCredentialStore(ctx).clear(id)
        reload()
    }

    fun setEnabled(id: String, on: Boolean) {
        val ctx = app ?: return
        PluginStore(ctx).setEnabled(id, on)
        reload()
    }

    fun setAutoUpdate(id: String, on: Boolean) {
        app?.let { PluginStore(it).setAutoUpdate(id, on) }
    }

    fun saveCredential(id: String, value: String) {
        app?.let { PluginCredentialStore(it).put(id, value) }
    }

    fun maskedCredential(id: String): String = creds?.masked(id).orEmpty()

    fun credentialHint(id: String): String = store?.find(id)?.spec?.credentialHint.orEmpty()

    // ---- 地址 ----------------------------------------------------------

    /** 某个插件的供应商地址（未运行或不可用时为 null）。 */
    fun urlOf(id: String): String? =
        if (gateway.port > 0) "http://127.0.0.1:${gateway.port}/p/$id/v1" else null

    /** 合并后的地址。 */
    fun mergedUrl(): String? =
        if (gateway.port > 0) "http://127.0.0.1:${gateway.port}/merged/v1" else null

    fun isRunning(): Boolean = gateway.running

    // ---- 供应商同步 -----------------------------------------------------

    /**
     * 把插件同步成上游的 provider。
     *
     * 关键点：
     *  - 每次调用都**强制**比对并更新 customBaseURL（端口可能变）；
     *  - 关闭 / 卸载的插件要摘掉模型，否则聊天页仍能选到它；
     *  - 模型进一个组，否则模型选择器里看不到。
     */
    private suspend fun syncProviders(ctx: Context, plugins: List<InstalledPlugin>) {
        val repo = ProviderRepository(ctx)
        runCatching { repo.awaitConfigLoaded() }

        if (isMerged()) {
            val merged = plugins.filter { it.spec.canServeApi }
            val models = merged.flatMap { it.spec.apiModels.ifEmpty { listOf("auto") } }.distinct()
            ensureProvider(
                repo = repo,
                instanceId = INSTANCE_MERGED,
                label = "AI 反代（合并）",
                baseUrl = mergedUrl() ?: "",
                models = models,
                groupName = GROUP_MERGED,
            )
            // 合并时把单插件的模型摘掉，避免同一个模型出现两遍
            plugins.forEach { unregisterProvider(repo, providerIdOf(it.spec.id)) }
            return
        }

        // 非合并：逐个插件一个供应商
        unregisterProvider(repo, INSTANCE_MERGED)
        plugins.forEach { p ->
            ensureProvider(
                repo = repo,
                instanceId = providerIdOf(p.spec.id),
                label = p.spec.name,
                baseUrl = urlOf(p.spec.id) ?: "",
                models = p.spec.apiModels.ifEmpty { listOf("auto") },
                groupName = GROUP_PREFIX + p.spec.name,
            )
        }

        // 已卸载/已关闭的插件：把它的模型摘掉
        val alive = plugins.map { providerIdOf(it.spec.id) }.toSet()
        repo.instances
            .filter { it.id.startsWith(INSTANCE_PREFIX) && it.id !in alive }
            .forEach { unregisterProvider(repo, it.id) }
    }

    private fun ensureProvider(
        repo: ProviderRepository,
        instanceId: String,
        label: String,
        baseUrl: String,
        models: List<String>,
        groupName: String,
    ) {
        if (baseUrl.isBlank()) return
        val existing = repo.instances.firstOrNull { it.id == instanceId }
        if (existing == null) {
            repo.addInstance(
                ProviderInstance(
                    id = instanceId,
                    label = label,
                    providerType = ProviderType.openAI,
                    credentialType = ProviderCredential.apiKey,
                    customBaseURL = baseUrl,
                    appendV1Suffix = false,
                ),
            )
        } else if (existing.customBaseURL != baseUrl || existing.label != label) {
            // 重启后端口会变：这里必须更新，否则供应商指向一个已经不存在的端口
            repo.updateInstance(existing.copy(customBaseURL = baseUrl, label = label))
        }

        if (repo.loadApiKey(instanceId).isNullOrBlank()) repo.saveApiKey(instanceId, "local")

        val have = repo.entriesFor(instanceId).associateBy { it.baseModel.id }
        models.forEach { m ->
            val entry = have[m]
            if (entry == null) {
                repo.addEntry(
                    ModelEntry(
                        providerInstanceId = instanceId,
                        baseModel = LLMModel(
                            id = m,
                            displayName = m,
                            provider = "plugin",
                        ),
                        isCustom = true,
                    ),
                )
            }
        }
        // 模型不在声明表里的，删掉（插件升级后模型集合可能变了）
        have.values.filterNot { it.baseModel.id in models }.forEach { repo.removeEntry(it.id) }

        ensureGroup(repo, instanceId, groupName)
    }

    private fun ensureGroup(repo: ProviderRepository, instanceId: String, name: String) {
        val entryIds = repo.entriesFor(instanceId).map { it.id }
        if (entryIds.isEmpty()) return
        val existing = repo.config.value.modelGroups.firstOrNull { it.name == name }
        if (existing == null) {
            repo.addGroup(ModelGroup(name = name, memberEntryIds = entryIds.toMutableList()))
        } else if (!existing.memberEntryIds.containsAll(entryIds)) {
            repo.updateGroup(
                existing.copy(
                    memberEntryIds = (existing.memberEntryIds + entryIds).distinct().toMutableList(),
                ),
            )
        }
    }

    private fun unregisterProvider(repo: ProviderRepository, instanceId: String) {
        runCatching { repo.entriesFor(instanceId).forEach { repo.removeEntry(it.id) } }
    }

    private fun providerIdOf(pluginId: String) = "$INSTANCE_PREFIX$pluginId"

    // ---- 更新检查（只写状态，不展示服务器地址） --------------------------

    private fun checkUpdateAsync(pluginId: String) {
        val ctx = app ?: return
        scope.launch {
            val s = PluginStore(ctx)
            val p = s.find(pluginId) ?: return@launch
            val url = p.spec.updateUrl
            if (url.isBlank()) return@launch
            val latest = runCatching { fetchLatestVersion(url) }.getOrNull()
            if (latest.isNullOrBlank()) {
                s.setUpdateState(pluginId, "", "更新检查失败")
                return@launch
            }
            val note = if (PluginSpecParser.compareVersion(latest, p.spec.version) > 0) {
                "有新版本 $latest"
            } else {
                "已是最新"
            }
            s.setUpdateState(pluginId, latest, note)
        }
    }

    /** 更新清单：`{"version":"1.2.0","url":"…zip…"}`，只读 version。 */
    private fun fetchLatestVersion(url: String): String? = runBlocking {
        runCatching {
            val req = okhttp3.Request.Builder().url(url).get().build()
            PluginGateway.defaultHttp().newCall(req).execute().use { resp ->
                if (resp.code !in 200..299) return@runCatching null
                val text = resp.body?.string().orEmpty()
                org.json.JSONObject(text).optString("version").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun writeLog(message: String) {
        val ctx = app ?: return
        runCatching {
            File(ctx.filesDir, "plugins.log").appendText(
                "[" + java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US)
                    .format(java.util.Date()) + "] " + message + "\n",
            )
        }
    }

    private const val INSTANCE_PREFIX = "plugin-"
    private const val INSTANCE_MERGED = "plugin-merged"
    private const val GROUP_PREFIX = "反代 · "
    private const val GROUP_MERGED = "AI 反代（合并）"
}
