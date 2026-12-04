package pro.openminis.app.ui.opencode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pro.openminis.app.ext.keypool.KeyPoolConfig
import pro.openminis.app.ext.keypool.KeyPoolRegistry
import pro.openminis.app.ext.keypool.KeyPoolStatus
import pro.openminis.app.ext.keypool.KeyPoolStore
import pro.openminis.app.ext.keypool.PooledKey

private val POOL_OK = Color(0xFF32D74B)
private val POOL_WARN = Color(0xFFFF9F0A)
private val POOL_ERR = Color(0xFFFF453A)

/**
 * API Key 号池：**一个接口地址 + 多把 Key，哪把不能用就自动换下一把**。
 *
 * 页面刻意只保留三件事：填地址、贴 Key、看状态。权重、默认模型这些
 * 不参与「能不能用」的概念收进「高级」，免得把主流程淹掉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiKeyPoolScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { KeyPoolStore(context) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { KeyPoolRegistry.init(context) }
    val status by KeyPoolRegistry.status.collectAsState()

    var config by remember { mutableStateOf(store.load()) }
    var baseUrl by remember { mutableStateOf(config.baseUrl) }
    var defaultModel by remember { mutableStateOf(config.defaultModel) }
    var hostHeader by remember { mutableStateOf(config.hostHeader) }
    var enabled by remember { mutableStateOf(store.enabled) }
    var advanced by remember { mutableStateOf(false) }

    val pendingSecrets = remember { mutableStateMapOf<String, String>() }
    var removedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var dirty by remember { mutableStateOf(false) }

    var showAdd by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    var currentId by remember { mutableStateOf("") }

    LaunchedEffect(status) {
        if (status is KeyPoolStatus.Running) {
            while (true) {
                delay(1000)
                tick += 1
                currentId = KeyPoolRegistry.lastPickedId()
            }
        }
    }

    fun apply(updated: KeyPoolConfig) {
        config = updated
        dirty = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("API Key 号池") },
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
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusCard(status, enabled, tick) { on ->
                enabled = on
                KeyPoolRegistry.setEnabled(on)
            }

            ExtCard(
                title = "接口地址",
                subtitle = "所有 Key 共用这一个地址。填到根路径或 /v1 都可以。",
            ) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        dirty = true
                    },
                    label = { Text("Base URL") },
                    placeholder = { Text("https://api.example.com/v1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            ExtCard(
                title = "Key（${config.keys.size}）",
                subtitle = "请求时按顺序取一把可用的；某把额度用完或失效，自动换下一把。",
            ) {
                if (config.keys.isEmpty()) {
                    Text(
                        text = "还没有 Key。点「添加 Key」，支持一次粘贴多行。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                config.keys.forEachIndexed { index, key ->
                    KeyRow(
                        index = index + 1,
                        key = key,
                        masked = pendingSecrets[key.id]?.let { mask(it) } ?: store.maskedTail(key.id),
                        statusText = keyStatusText(key.id, tick),
                        isCurrent = currentId == key.id,
                        onToggle = { on ->
                            apply(
                                config.copy(
                                    keys = config.keys.map {
                                        if (it.id == key.id) it.copy(enabled = on) else it
                                    },
                                ),
                            )
                        },
                        onDelete = {
                            apply(config.copy(keys = config.keys.filterNot { it.id == key.id }))
                            removedIds = removedIds + key.id
                        },
                        onTest = {
                            val secret = pendingSecrets[key.id] ?: store.secret(key.id).orEmpty()
                            scope.launch {
                                testResult = "测试「${key.label}」中…"
                                val probe = config.copy(
                                    baseUrl = baseUrl,
                                    defaultModel = defaultModel,
                                    keys = listOf(key),
                                )
                                testResult = "「${key.label}」：" +
                                    KeyPoolRegistry.testConnection(probe, key.id, secret)
                            }
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                }

                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showAdd = true }) { Text("添加 Key") }
                    OutlinedButton(
                        onClick = {
                            val keys = config.keys.filter { it.enabled }
                            if (keys.isEmpty()) {
                                testResult = "先添加至少一把启用的 Key"
                                return@OutlinedButton
                            }
                            scope.launch {
                                testResult = "逐个测试中…"
                                val lines = mutableListOf<String>()
                                keys.forEach { k ->
                                    val secret = pendingSecrets[k.id] ?: store.secret(k.id).orEmpty()
                                    val r = KeyPoolRegistry.testConnection(
                                        config.copy(baseUrl = baseUrl, defaultModel = defaultModel),
                                        k.id,
                                        secret,
                                    )
                                    lines += "${k.label}：$r"
                                }
                                testResult = lines.joinToString("\n")
                            }
                        },
                    ) { Text("测试全部") }
                }
                testResult?.let {
                    Spacer(Modifier.height(8.dp))
                    ExtCode(it, tint = if (it.contains("正常")) POOL_OK else POOL_WARN)
                }
            }

            TextButton(onClick = { advanced = !advanced }) {
                Text(if (advanced) "收起高级设置" else "高级设置")
            }
            if (advanced) {
                ExtCard(
                    title = "高级",
                    subtitle = "不改也能正常用。",
                ) {
                    OutlinedTextField(
                        value = defaultModel,
                        onValueChange = {
                            defaultModel = it
                            dirty = true
                        },
                        label = { Text("强制模型（留空则原样透传）") },
                        placeholder = { Text("例如 gpt-4o-mini") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "只有当中转站不认识客户端传来的模型名时才需要填。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = hostHeader,
                        onValueChange = {
                            hostHeader = it
                            dirty = true
                        },
                        label = { Text("自定义 Host 请求头") },
                        placeholder = { Text("例如 api.example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "有些中转站按 Host 分流或校验域名，用 IP 直连时请求会 403。" +
                            "填上对方要求的域名即可。留空则用地址里的域名。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = {
                            hostHeader = ""
                            defaultModel = ""
                            dirty = true
                            testResult = "已恢复默认：Host 头与强制模型已清空，记得点「保存并启用」"
                        },
                    ) {
                        Text("一键恢复默认")
                    }
                }
            }

            Button(
                onClick = {
                    removedIds.forEach { store.removeKey(it) }
                    val merged = config.copy(
                        baseUrl = baseUrl.trim(),
                        defaultModel = defaultModel.trim(),
                        hostHeader = hostHeader.trim(),
                    )
                    KeyPoolRegistry.save(merged, pendingSecrets.toMap())
                    config = merged
                    pendingSecrets.clear()
                    removedIds = emptySet()
                    dirty = false
                    testResult = "已保存，正在重建网关…"
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (dirty) "保存并启用" else "已保存")
            }

            ExtCard(title = "生效位置", subtitle = null) {
                ExtRow("模型选择器", "「API Key 号池」分组", valueColor = POOL_OK, labelWidth = 84)
                ExtRow("群聊成员", "来源选「已存 API」", valueColor = POOL_OK, labelWidth = 84)
                ExtRow("免费通道兜底", "额度用尽时自动接手", valueColor = POOL_OK, labelWidth = 84)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Key 保存在系统加密存储里，界面与日志只显示尾号。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showAdd) {
        AddKeysDialog(
            onDismiss = { showAdd = false },
            onAdd = { lines ->
                val existing = config.keys.toMutableList()
                var added = 0
                lines.forEach { raw ->
                    val text = raw.trim()
                    if (text.isEmpty()) return@forEach
                    val eq = text.indexOf('=')
                    val label: String
                    val secret: String
                    if (eq in 1 until text.length - 1) {
                        label = text.substring(0, eq).trim()
                        secret = text.substring(eq + 1).trim()
                    } else {
                        label = ""
                        secret = text
                    }
                    if (secret.length < 8) return@forEach
                    val key = store.newKey(existing, label)
                    pendingSecrets[key.id] = secret
                    existing.add(key)
                    added++
                }
                apply(config.copy(keys = existing))
                showAdd = false
                if (added > 0) testResult = "已添加 $added 把 Key，点「保存并启用」后生效"
            },
        )
    }
}

@Composable
private fun StatusCard(
    status: KeyPoolStatus,
    enabled: Boolean,
    tick: Int,
    onEnabled: (Boolean) -> Unit,
) {
    ExtCard(title = "状态", subtitle = null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = when (status) {
                    is KeyPoolStatus.Running -> "运行中"
                    is KeyPoolStatus.Starting -> "启动中"
                    is KeyPoolStatus.Error -> "异常"
                    KeyPoolStatus.Off -> "未启用"
                },
                color = when (status) {
                    is KeyPoolStatus.Running -> POOL_OK
                    is KeyPoolStatus.Error -> POOL_ERR
                    else -> POOL_WARN
                },
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = when (val s = status) {
                    is KeyPoolStatus.Running -> "${s.keyCount} 把 Key · 可用 ${s.available}"
                    is KeyPoolStatus.Starting -> s.step
                    is KeyPoolStatus.Error -> s.message
                    KeyPoolStatus.Off -> "填好地址和 Key 后保存"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = onEnabled)
        }
        if (status is KeyPoolStatus.Running) {
            Spacer(Modifier.height(8.dp))
            ExtRow("本地地址", status.baseUrl, mono = true, labelWidth = 72)
            val current = KeyPoolRegistry.lastPickedLabel()
            ExtRow(
                label = "当前使用",
                value = if (current.isBlank()) "（还没发过请求）" else current,
                valueColor = if (current.isBlank()) null else POOL_OK,
                labelWidth = 72,
            )
            if (tick >= 0 && KeyPoolRegistry.lastPickedAt() > 0) {
                ExtRow(
                    label = "最近切换",
                    value = formatAgo(System.currentTimeMillis() - KeyPoolRegistry.lastPickedAt()),
                    labelWidth = 72,
                )
            }
        }
    }
}

@Composable
private fun KeyRow(
    index: Int,
    key: PooledKey,
    masked: String,
    statusText: String,
    isCurrent: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onTest: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = key.label.ifBlank { "Key $index" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (isCurrent) {
                        Spacer(Modifier.width(6.dp))
                        ExtChip("使用中", POOL_OK)
                    }
                }
                Text(
                    text = "$masked · $statusText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = key.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "删除", tint = POOL_ERR)
            }
        }
        TextButton(onClick = onTest) { Text("测试这把") }
    }
}

@Composable
private fun AddKeysDialog(onDismiss: () -> Unit, onAdd: (List<String>) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加 Key") },
        text = {
            Column {
                Text(
                    text = "一行一把，可写「备注=Key」。例如：\n主账号=sk-abc...\n备用=sk-def...",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Key 列表") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(text.lines()) }) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun keyStatusText(keyId: String, tick: Int): String {
    val s = KeyPoolRegistry.keyState(keyId)
    val now = System.currentTimeMillis()
    if (s.cooldownUntil > now) {
        return "冷却 ${(s.cooldownUntil - now) / 1000}s"
    }
    return when {
        s.consecutiveFailures > 0 -> "连续失败 ${s.consecutiveFailures} 次"
        s.successCount > 0 -> "成功 ${s.successCount} 次"
        else -> "待使用"
    }
}

private fun formatAgo(ms: Long): String = when {
    ms < 1000 -> "刚刚"
    ms < 60_000 -> "${ms / 1000} 秒前"
    ms < 3_600_000 -> "${ms / 60_000} 分钟前"
    else -> "${ms / 3_600_000} 小时前"
}

private fun mask(secret: String): String =
    if (secret.length <= 8) "••••" else "••••" + secret.takeLast(4)
