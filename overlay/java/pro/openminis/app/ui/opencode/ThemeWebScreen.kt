package pro.openminis.app.ui.opencode

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import pro.openminis.app.ext.plugin.PluginStore
import java.io.File

/**
 * HTML 美化宿主。
 *
 * 插件包里的 HTML 在这里全屏渲染，等于给应用套了一层自定义外观。
 * 左下角固定一个「设置」按钮：美化再彻底，用户也必须有一条回到原版设置的路，
 * 否则一旦 HTML 里的入口坏掉，就再也改不回来了。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ThemeWebScreen(
    pluginId: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val entry = remember(pluginId) {
        val store = PluginStore(context)
        val plugin = store.find(pluginId)
        val rel = plugin?.spec?.themeEntry.orEmpty()
        if (rel.isBlank()) null else File(store.dirOf(pluginId), rel)
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (entry != null && entry.exists()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = true
                        settings.allowContentAccess = true
                        webViewClient = WebViewClient()
                        loadUrl("file://" + entry.absolutePath)
                    }
                },
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "这个美化插件缺少 HTML 入口（theme.entry）",
                    color = Color(0xFFFF9F0A),
                )
            }
        }

        // 左上：返回
        FloatingActionButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .size(44.dp),
            containerColor = Color(0xCC1C1C1E),
            contentColor = Color.White,
        ) {
            Text("←", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        }

        // 左下：原版设置。美化可能挡住原生入口，这里必须常驻。
        FloatingActionButton(
            onClick = onOpenSettings,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp),
            containerColor = Color(0xE61C1C1E),
            contentColor = Color.White,
            shape = CircleShape,
        ) {
            Text("设置", style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
        }
    }
}
