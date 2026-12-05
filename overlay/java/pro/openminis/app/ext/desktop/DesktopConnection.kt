package pro.openminis.app.ext.desktop

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pro.openminis.app.data.repository.ProviderRepository

sealed interface DesktopState {
    data object Idle : DesktopState
    data class Connecting(val hostId: String) : DesktopState
    data class Connected(val hostId: String, val name: String, val modelCount: Int) : DesktopState
    data class Reconnecting(val hostId: String, val attempt: Int) : DesktopState
    data class Failed(val hostId: String, val message: String) : DesktopState
}

/**
 * 电脑连接的唯一入口。
 *
 * 生命周期刻意做得很轻：只在 App 前台时保持心跳，退到后台就断，
 * 不起前台服务——常驻通知和耗电是这类功能最容易招骂的地方。
 */
object DesktopConnection {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _hosts = MutableStateFlow<List<DesktopHost>>(emptyList())
    val hosts: StateFlow<List<DesktopHost>> = _hosts.asStateFlow()

    private val _state = MutableStateFlow<DesktopState>(DesktopState.Idle)
    val state: StateFlow<DesktopState> = _state.asStateFlow()

    private var store: DesktopStore? = null
    private var repo: ProviderRepository? = null
    private var heartbeatJob: Job? = null
    private var activeHostId: String? = null

    fun init(context: Context) {
        if (store != null) return
        val s = DesktopStore(context)
        store = s
        repo = (context.applicationContext as? pro.openminis.app.MinisApp)?.providerRepositoryOrNull
        _hosts.value = s.hosts().sortedByDescending { it.lastSeenAt }
    }

    fun refresh() {
        _hosts.value = store?.hosts().orEmpty().sortedByDescending { it.lastSeenAt }
    }

    fun hostOf(id: String): DesktopHost? = store?.get(id)

    /**
     * 配对并连上。
     *
     * 失败时抛 [DesktopApiException]（电脑端明确报错）或 [IllegalStateException]
     * （网络/格式问题），UI 直接把 message 展示出来即可。
     */
    suspend fun pairAndConnect(
        context: Context,
        rawBaseUrl: String,
        code: String,
    ): DesktopHost = withContext(Dispatchers.IO) {
        init(context)
        val s = store ?: throw IllegalStateException("初始化失败")
        val r = repo ?: throw IllegalStateException("供应商仓库未就绪，请重启应用")

        val baseUrl = normalizeUrl(rawBaseUrl)
        if (!DesktopClient.ping(baseUrl, 2500)) {
            throw IllegalStateException("连不上 $baseUrl，检查地址、端口和是否在同一网络")
        }

        val info = DesktopClient.pair(
            baseUrl = baseUrl,
            code = code,
            deviceName = s.deviceName(),
            deviceId = s.deviceId(),
        )

        var host = DesktopHost(
            id = info.serverId.ifBlank { baseUrl },
            name = info.serverName,
            baseUrl = baseUrl,
            token = info.token,
            fingerprint = info.fingerprint,
            os = info.os,
            arch = info.arch,
            version = info.version,
            lastSeenAt = System.currentTimeMillis(),
            modelCount = 0,
            conversationCount = info.conversationCount,
            online = true,
        )

        val models = DesktopClient.models(host)
        val attached = DesktopProviderBridge.attach(r, host, models)

        host = host.copy(modelCount = attached, lastSeenAt = System.currentTimeMillis())
        s.upsert(host)
        refresh()

        activeHostId = host.id
        _state.value = DesktopState.Connected(host.id, host.name, attached)
        startHeartbeat(host.id)
        // V46：连上即开启常驻自动同步（WorkBuddy 式多端体验）
        DesktopAutoSync.start(context, host.id)
        host
    }

    /** 已配对设备的重新连接。 */
    suspend fun connect(context: Context, hostId: String): DesktopHost = withContext(Dispatchers.IO) {
        init(context)
        val s = store ?: throw IllegalStateException("初始化失败")
        val r = repo ?: throw IllegalStateException("供应商仓库未就绪")
        val existing = s.get(hostId) ?: throw IllegalStateException("设备不存在")

        _state.value = DesktopState.Connecting(hostId)
        if (!DesktopClient.ping(existing.baseUrl, 2500)) {
            _state.value = DesktopState.Failed(hostId, "连不上，可能在另一个网络")
            throw IllegalStateException("连不上 ${existing.baseUrl}")
        }

        val models = DesktopClient.models(existing)
        val attached = DesktopProviderBridge.attach(r, existing, models)
        val host = existing.copy(
            online = true,
            modelCount = attached,
            lastSeenAt = System.currentTimeMillis(),
        )
        s.upsert(host)
        refresh()

        activeHostId = hostId
        _state.value = DesktopState.Connected(hostId, host.name, attached)
        startHeartbeat(hostId)
        // V46：重连成功同样恢复自动同步
        DesktopAutoSync.start(context, hostId)
        host
    }

    fun disconnect(hostId: String) {
        heartbeatJob?.cancel()
        heartbeatJob = null
        DesktopAutoSync.stop()
        repo?.let { DesktopProviderBridge.detach(it, hostId) }
        val h = store?.get(hostId)?.copy(online = false)
        if (h != null) {
            store?.upsert(h)
            refresh()
        }
        if (activeHostId == hostId) {
            activeHostId = null
            _state.value = DesktopState.Idle
        }
    }

    fun remove(hostId: String) {
        disconnect(hostId)
        store?.remove(hostId)
        refresh()
    }

    /** 冷启动后对已配对设备做一次探活，只更新在线点，不自动注册供应商。 */
    fun probeAll() {
        val s = store ?: return
        scope.launch {
            val updated = s.hosts().map { h ->
                val ok = DesktopClient.ping(h.baseUrl, 1500)
                h.copy(online = ok, lastSeenAt = if (ok) System.currentTimeMillis() else h.lastSeenAt)
            }
            s.save(updated)
            _hosts.value = updated.sortedByDescending { it.lastSeenAt }
        }
    }

    private fun startHeartbeat(hostId: String) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            var fails = 0
            while (isActive) {
                delay(15_000)
                val h = store?.get(hostId) ?: break
                val ok = DesktopClient.ping(h.baseUrl, 2000)
                if (ok) {
                    fails = 0
                    markOnline(hostId, true)
                } else {
                    fails += 1
                    markOnline(hostId, false)
                    if (fails == 2) _state.value = DesktopState.Reconnecting(hostId, fails)
                    if (fails >= 5) {
                        _state.value = DesktopState.Failed(hostId, "电脑已离线")
                        break
                    }
                }
            }
        }
    }

    private fun markOnline(hostId: String, online: Boolean) {
        val s = store ?: return
        val h = s.get(hostId)?.copy(
            online = online,
            lastSeenAt = if (online) System.currentTimeMillis() else s.get(hostId)?.lastSeenAt ?: 0L,
        ) ?: return
        s.upsert(h)
        refresh()
    }

    /** 用户手输的地址可能只写 IP；补上协议和默认端口。 */
    fun normalizeUrl(raw: String): String {
        var v = raw.trim()
        if (v.isEmpty()) throw IllegalArgumentException("地址不能为空")

        if (!v.startsWith("http://") && !v.startsWith("https://")) {
            val looksLikeDomain = v.any { it.isLetter() } && v.contains(".")
            v = if (looksLikeDomain) "https://$v" else "http://$v"
        }

        val authority = v.substringAfter("://").substringBefore('/')
        val hasPort = Regex(":[0-9]+").containsMatchIn(authority)
        // 只有 http 才补 7420；https 走 443 或隧道，不能硬加端口
        if (!hasPort && v.startsWith("http://")) {
            v = v.trimEnd('/') + ":7420"
        }
        return v.trimEnd('/')
    }
}
