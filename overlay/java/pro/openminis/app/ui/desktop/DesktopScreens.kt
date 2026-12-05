package pro.openminis.app.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject
import pro.openminis.app.ext.desktop.DesktopConnection
import pro.openminis.app.ext.desktop.DesktopSync
import pro.openminis.app.ext.desktop.DesktopHost
import pro.openminis.app.ext.desktop.DesktopState
import pro.openminis.app.ui.opencode.ExtCard
import pro.openminis.app.ui.opencode.ExtRow

private val OnlineGreen = Color(0xFF34C759)
private val OfflineGray = Color(0xFF8E8E93)

/** 我的电脑：已配对设备列表。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesktopHostsScreen(
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val context = LocalContext.current
    val hosts by DesktopConnection.hosts.collectAsState()
    val state by DesktopConnection.state.collectAsState()

    LaunchedEffect(Unit) {
        DesktopConnection.init(context)
        DesktopConnection.probeAll()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("我的电脑", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onAdd) {
                        Icon(Icons.Default.Add, contentDescription = "添加电脑")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            when (val s = state) {
                is DesktopState.Connected -> Hint(
                    text = "已连接 ${s.name}，${s.modelCount} 个模型可用",
                    color = OnlineGreen,
                )
                is DesktopState.Connecting -> Hint("正在连接…", MaterialTheme.colorScheme.primary)
                is DesktopState.Reconnecting -> Hint("连接不稳定，正在重连（第 ${s.attempt} 次）", Color(0xFFF5A524))
                is DesktopState.Failed -> Hint(s.message, Color(0xFFFF453A))
                else -> Unit
            }

            if (hosts.isEmpty()) {
                Spacer(Modifier.height(60.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("还没有连接电脑", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "在电脑上装好 Minis Pro，打开「手机连接」拿到地址和配对码",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = onAdd) { Text("添加电脑") }
                }
            } else {
                Spacer(Modifier.height(10.dp))
                hosts.forEach { h ->
                    HostCard(host = h, onClick = { onOpen(h.id) })
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Spacer(Modifier.size(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
private fun HostCard(host: DesktopHost, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        RoundedCornerShape(10.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text("PC", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .background(if (host.online) OnlineGreen else OfflineGray, CircleShape)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(host.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "${host.baseUrl.removePrefix("http://").removePrefix("https://")}  ${host.os} ${host.arch}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    if (host.online) "${host.modelCount} 个模型 · 在线"
                    else "离线 · 上次 ${relativeTime(host.lastSeenAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 添加电脑：地址 + 配对码。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesktopConnectScreen(
    onBack: () -> Unit,
    onConnected: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("添加电脑", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            ExtCard(title = "电脑地址", subtitle = "在电脑端「设置 › 手机连接」里能看到") {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = "" },
                    label = { Text("地址") },
                    placeholder = { Text("192.168.1.23:7420 或 https://minis.example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { v ->
                        // 兼容 6 位数字契约码与电脑端实现的字母数字码，统一转小写去空格
                        code = v.filter { it.isLetterOrDigit() }.take(6).lowercase()
                        error = ""
                    },
                    label = { Text("配对码") },
                    placeholder = { Text("6 位配对码") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "第一次连接需要配对码，之后会自动记住",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, color = Color(0xFFFF453A), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        if (busy) return@Button
                        if (url.isBlank()) { error = "先填电脑地址"; return@Button }
                        if (code.length != 6) { error = "配对码是 6 位（数字或字母）"; return@Button }
                        busy = true
                        error = ""
                        scope.launch {
                            runCatching {
                                DesktopConnection.pairAndConnect(context, url, code)
                            }.onSuccess { host ->
                                busy = false
                                onConnected(host.id)
                            }.onFailure { e ->
                                busy = false
                                error = e.message ?: "连接失败"
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(if (busy) "连接中…" else "连接")
                }
            }

            Spacer(Modifier.height(12.dp))
            ExtCard(title = "地址怎么填") {
                Text(
                    "• 同一个 WiFi：填电脑上显示的 192.168.x.x:7420\n" +
                        "• 异地（Cloudflare 隧道）：填 https://你的域名\n" +
                        "• 中继：填中继地址，端口后面会要房间码",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 设备详情。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesktopHostDetailScreen(
    hostId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hosts by DesktopConnection.hosts.collectAsState()
    val state by DesktopConnection.state.collectAsState()
    val host = hosts.firstOrNull { it.id == hostId }

    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf(false) }
    var syncBusy by remember { mutableStateOf(false) }
    var syncMsg by remember { mutableStateOf("") }

    // V45：连上后自动同步一轮（首连 lastSyncAt==0 时全量；之后增量）
    LaunchedEffect(hostId, state) {
        val h = hosts.firstOrNull { it.id == hostId } ?: return@LaunchedEffect
        if (state is DesktopState.Connected && !syncBusy && syncMsg.isBlank() &&
            h.lastSyncAt == 0L
        ) {
            syncBusy = true
            val r = DesktopSync.syncNow(context, h)
            syncBusy = false
            syncMsg = when {
                r.ok -> "已自动同步：拉取 ${r.pulledConversations} 会话 · 推送 ${r.pushedConversations} 会话"
                else -> ""
            }
        }
    }

    LaunchedEffect(hostId) {
        host?.let { h -> detail = DesktopClientState(h) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(host?.name ?: "电脑", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        if (host == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("设备不存在", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            when (val s = state) {
                is DesktopState.Connected -> if (s.hostId == hostId) Hint("已连接 · ${s.modelCount} 个模型", OnlineGreen)
                is DesktopState.Reconnecting -> if (s.hostId == hostId) Hint("重连中（第 ${s.attempt} 次）", Color(0xFFF5A524))
                is DesktopState.Failed -> if (s.hostId == hostId) Hint(s.message, Color(0xFFFF453A))
                else -> Hint(if (host.online) "在线" else "离线", if (host.online) OnlineGreen else OfflineGray)
            }

            Spacer(Modifier.height(12.dp))
            ExtCard(title = "这台电脑") {
                ExtRow("地址", host.baseUrl, mono = true)
                ExtRow("系统", "${host.os} ${host.arch}".trim().ifBlank { "—" })
                ExtRow("版本", host.version.ifBlank { "—" })
                ExtRow("模型", "${host.modelCount}")
                ExtRow("对话", "${host.conversationCount}")
                ExtRow("上次连接", relativeTime(host.lastSeenAt))
            }

            Spacer(Modifier.height(12.dp))
            ExtCard(
                title = "对话同步",
                subtitle = "手机与电脑的对话双向同步；手机端更全面时以手机为准",
            ) {
                ExtRow("上次同步", relativeTime(host.lastSyncAt))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (syncBusy) return@Button
                            syncBusy = true
                            syncMsg = ""
                            scope.launch {
                                val r = DesktopSync.syncNow(context, host)
                                syncBusy = false
                                syncMsg = when {
                                    r.ok -> "同步完成：推送 ${r.pushedConversations} · 拉取 ${r.pulledConversations} 会话 / ${r.pulledMessages} 条消息"
                                    else -> "同步失败：${r.error}"
                                }
                            }
                        },
                        enabled = !syncBusy,
                    ) {
                        if (syncBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(if (syncBusy) "同步中…" else "立即同步")
                    }
                }
                if (syncMsg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(syncMsg, style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(Modifier.height(12.dp))
            ExtCard(
                title = "可用模型",
                subtitle = "连接成功后，它们会出现在聊天页的模型选择器里",
            ) {
                Text(
                    "在聊天页右上角选「${host.name}」分组即可；回复由电脑执行，手机上只负责显示。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (error.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(error, color = Color(0xFFFF453A), style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    if (busy) return@Button
                    busy = true
                    error = ""
                    scope.launch {
                        runCatching { DesktopConnection.connect(context, hostId) }
                            .onFailure { error = it.message ?: "连接失败" }
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (busy) "连接中…" else "重新连接") }

            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { DesktopConnection.disconnect(hostId) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("断开（保留配置）") }

            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = { confirmRemove = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("移除这台电脑", color = Color(0xFFFF453A)) }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("移除这台电脑？") },
            text = { Text("会同时删除它的模型条目，下次需要重新配对。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    DesktopConnection.remove(hostId)
                    onBack()
                }) { Text("移除", color = Color(0xFFFF453A)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text("取消") }
            },
        )
    }
}

private fun DesktopClientState(h: DesktopHost): JSONObject? =
    runCatching { pro.openminis.app.ext.desktop.DesktopClient.state(h) }.getOrNull()

private fun relativeTime(ts: Long): String {
    if (ts <= 0) return "—"
    val diff = System.currentTimeMillis() - ts
    return when {
        diff < 60_000 -> "刚刚"
        diff < 3_600_000 -> "${diff / 60_000} 分钟前"
        diff < 86_400_000 -> "${diff / 3_600_000} 小时前"
        else -> "${diff / 86_400_000} 天前"
    }
}
