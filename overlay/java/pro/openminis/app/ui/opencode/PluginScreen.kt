package pro.openminis.app.ui.opencode

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pro.openminis.app.ext.plugin.InstalledPlugin
import pro.openminis.app.ext.plugin.PluginKind
import pro.openminis.app.ext.plugin.PluginRegistry
import pro.openminis.app.ext.plugin.PluginStatus
import pro.openminis.app.ext.plugin.PluginStore

private val PLUGIN_OK = Color(0xFF32D74B)
private val PLUGIN_WARN = Color(0xFFFF9F0A)
private val PLUGIN_ERR = Color(0xFFFF453A)

/** 反代插件超过这个数量就把列表折起来，避免一屏全是卡片。 */
private const val FOLD_THRESHOLD = 5

/**
 * 插件页。
 *
 * 交互规则（都是产品硬要求）：
 *  - 只能通过 .zip 导入；
 *  - 每张卡显示作者与版本；
 *  - 每张卡两个独立开关：启用、自动更新；
 *  - 网页 AI 反代卡显示自己的 URL，并有「打开网页」按钮去拿登录信息；
 *  - 反代插件超过 5 个自动堆叠，点一下展开；重新进入页面自动折叠；
 *  - 页面内有一块「插件设置」，放合并开关与总开关。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginScreen(
    onBack: () -> Unit,
    onOpenTheme: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { PluginStore(context) }
    var plugins by remember { mutableStateOf(store.list()) }
    var message by remember { mutableStateOf("") }
    var merged by remember { mutableStateOf(PluginRegistry.isMerged()) }
    var expanded by remember { mutableStateOf(false) }
    var credentialFor by remember { mutableStateOf<InstalledPlugin?>(null) }

    val status by PluginRegistry.status.collectAsState()

    fun refresh() {
        plugins = store.list()
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val result = PluginRegistry.importZip(uri)
        message = result.message
        refresh()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("插件") },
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
            StatusCard(status, plugins.size)

            Button(
                onClick = { picker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("导入 .zip 插件包")
            }
            Text(
                text = "插件包内必须有 plugin.json（含 id / 名称 / 版本 / 作者）。" +
                    "网页 AI 反代插件最多 10 个。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (message.isNotBlank()) {
                ExtCode(message, tint = if (message.startsWith("已")) PLUGIN_OK else PLUGIN_WARN)
            }

            val webAi = plugins.filter { it.spec.kind == PluginKind.WEB_AI }
            val themes = plugins.filter { it.spec.kind == PluginKind.THEME }
            val others = plugins.filter {
                it.spec.kind != PluginKind.WEB_AI && it.spec.kind != PluginKind.THEME
            }

            if (webAi.isNotEmpty()) {
                SectionTitle("网页 AI 反代（${webAi.size}/10）")

                if (webAi.size > FOLD_THRESHOLD) {
                    FoldHeader(
                        count = webAi.size,
                        expanded = expanded,
                        onToggle = { expanded = !expanded },
                    )
                    if (expanded) {
                        webAi.forEach { p ->
                            PluginCard(
                                plugin = p,
                                onToggle = {
                                    PluginRegistry.setEnabled(p.id, it)
                                    refresh()
                                },
                                onAutoUpdate = {
                                    PluginRegistry.setAutoUpdate(p.id, it)
                                    refresh()
                                },
                                onCredential = { credentialFor = p },
                                onUninstall = {
                                    PluginRegistry.uninstall(p.id)
                                    message = "已卸载 ${p.spec.name}"
                                    refresh()
                                },
                                onOpenWeb = { openExternal(context, p.spec.webUrl) },
                            )
                        }
                    }
                } else {
                    webAi.forEach { p ->
                        PluginCard(
                            plugin = p,
                            onToggle = {
                                PluginRegistry.setEnabled(p.id, it)
                                refresh()
                            },
                            onAutoUpdate = {
                                PluginRegistry.setAutoUpdate(p.id, it)
                                refresh()
                            },
                            onCredential = { credentialFor = p },
                            onUninstall = {
                                PluginRegistry.uninstall(p.id)
                                message = "已卸载 ${p.spec.name}"
                                refresh()
                            },
                            onOpenWeb = { openExternal(context, p.spec.webUrl) },
                        )
                    }
                }
            }

            if (themes.isNotEmpty()) {
                SectionTitle("界面美化")
                themes.forEach { p ->
                    PluginCard(
                        plugin = p,
                        onToggle = {
                            PluginRegistry.setEnabled(p.id, it)
                            refresh()
                        },
                        onAutoUpdate = {
                            PluginRegistry.setAutoUpdate(p.id, it)
                            refresh()
                        },
                        onCredential = { credentialFor = p },
                        onUninstall = {
                            PluginRegistry.uninstall(p.id)
                            message = "已卸载 ${p.spec.name}"
                            refresh()
                        },
                        onOpenWeb = {
                            if (p.spec.webUrl.isNotBlank()) openExternal(context, p.spec.webUrl)
                            else onOpenTheme(p.id)
                        },
                        actionLabel = "应用美化",
                    )
                }
            }

            if (others.isNotEmpty()) {
                SectionTitle("其他插件")
                others.forEach { p ->
                    PluginCard(
                        plugin = p,
                        onToggle = {
                            PluginRegistry.setEnabled(p.id, it)
                            refresh()
                        },
                        onAutoUpdate = {
                            PluginRegistry.setAutoUpdate(p.id, it)
                            refresh()
                        },
                        onCredential = { credentialFor = p },
                        onUninstall = {
                            PluginRegistry.uninstall(p.id)
                            message = "已卸载 ${p.spec.name}"
                            refresh()
                        },
                        onOpenWeb = { openExternal(context, p.spec.webUrl) },
                    )
                }
            }

            SectionTitle("插件设置")
            SettingsArea(
                merged = merged,
                onMerged = {
                    merged = it
                    PluginRegistry.setMerged(it)
                    message = if (it) "已合并：所有反代插件只暴露一个地址" else "已取消合并"
                },
                onDisableAll = {
                    val n = store.disableAll()
                    message = "已关闭 $n 个插件"
                    refresh()
                    PluginRegistry.reload()
                },
                onOpenSettings = onOpenSettings,
            )

            Spacer(Modifier.height(24.dp))
        }
    }

    credentialFor?.let { p ->
        CredentialDialog(
            plugin = p,
            current = PluginRegistry.maskedCredential(p.id),
            onDismiss = { credentialFor = null },
            onSave = { value ->
                PluginRegistry.saveCredential(p.id, value)
                credentialFor = null
                message = "已保存 ${p.spec.name} 的凭证"
                refresh()
            },
        )
    }
}

@Composable
private fun StatusCard(status: PluginStatus, count: Int) {
    ExtCard(title = "状态", subtitle = null) {
        val (text, color) = when (status) {
            is PluginStatus.Running -> "运行中 · ${status.providerCount} 个供应商" to PLUGIN_OK
            is PluginStatus.Error -> status.message to PLUGIN_ERR
            PluginStatus.Off -> "未运行（没有启用的反代插件）" to PLUGIN_WARN
        }
        Text(text = text, color = color, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "已安装 $count 个插件",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (status is PluginStatus.Running) {
            Spacer(Modifier.height(6.dp))
            ExtRow("网关端口", status.port.toString(), mono = true)
            if (status.merged) {
                ExtRow("合并地址", PluginRegistry.mergedUrl().orEmpty(), mono = true)
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** 折叠条：只显示一行，点开才铺卡片。 */
@Composable
private fun FoldHeader(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "$count 个反代插件（已折叠）",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (expanded) "收起" else "展开",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onToggle) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.KeyboardArrowUp
                        else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (expanded) "收起" else "展开",
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginCard(
    plugin: InstalledPlugin,
    onToggle: (Boolean) -> Unit,
    onAutoUpdate: (Boolean) -> Unit,
    onCredential: () -> Unit,
    onUninstall: () -> Unit,
    onOpenWeb: () -> Unit,
    actionLabel: String = "打开网页",
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = plugin.spec.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${plugin.spec.author} · v${plugin.spec.version}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = plugin.enabled, onCheckedChange = onToggle)
            }

            if (plugin.spec.description.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = plugin.spec.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (plugin.spec.isWebAi) {
                val url = PluginRegistry.urlOf(plugin.id)
                Spacer(Modifier.height(8.dp))
                ExtRow(
                    label = "供应商 URL",
                    value = url ?: "（未运行）",
                    mono = true,
                    valueColor = if (url != null) PLUGIN_OK else PLUGIN_WARN,
                )
                if (plugin.spec.webUrl.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    ExtRow("网页地址", plugin.spec.webUrl, mono = true)
                }
                val cred = PluginRegistry.maskedCredential(plugin.id)
                if (cred.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    ExtRow("凭证", cred, mono = true)
                }
            }

            if (plugin.latestVersion.isNotBlank() || plugin.spec.updateUrl.isNotBlank()) {
                // 更新服务器地址绝不显示，只显示结果
                val note = plugin.updateNote
                if (note.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (plugin.hasUpdate) PLUGIN_WARN else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
            )
            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "自动更新",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = plugin.autoUpdate, onCheckedChange = onAutoUpdate)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onOpenWeb, modifier = Modifier.weight(1f)) {
                    Text(actionLabel)
                }
                OutlinedButton(onClick = onCredential, modifier = Modifier.weight(1f)) {
                    Text("凭证")
                }
                TextButton(onClick = onUninstall) {
                    Text("卸载", color = PLUGIN_ERR)
                }
            }
        }
    }
}

@Composable
private fun SettingsArea(
    merged: Boolean,
    onMerged: (Boolean) -> Unit,
    onDisableAll: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    ExtCard(title = "插件设置", subtitle = null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("AI 反代多 API 合并", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "合并后所有反代插件只暴露一个 URL，按模型自动路由",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = merged, onCheckedChange = onMerged)
        }
        if (merged) {
            Spacer(Modifier.height(6.dp))
            ExtRow("合并 URL", PluginRegistry.mergedUrl() ?: "（未运行）", mono = true)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDisableAll) { Text("全部关闭") }
            OutlinedButton(onClick = onOpenSettings) { Text("打开设置") }
        }
    }
}

@Composable
private fun CredentialDialog(
    plugin: InstalledPlugin,
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${plugin.spec.name} 凭证") },
        text = {
            Column {
                Text(
                    text = plugin.spec.credentialHint.ifBlank {
                        "点「打开网页」登录后，把 Cookie 或 Token 粘到这里。" +
                            "以 sk- 开头的按 Bearer 发送，含 = 的按 Cookie 发送。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                if (current.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "当前：$current",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Cookie / Token") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun openExternal(context: android.content.Context, url: String) {
    if (url.isBlank()) return
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
