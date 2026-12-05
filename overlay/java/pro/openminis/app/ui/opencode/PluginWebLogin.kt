package pro.openminis.app.ui.opencode

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import pro.openminis.app.ext.plugin.InstalledPlugin
import pro.openminis.app.ext.plugin.PluginRegistry

/**
 * 插件端内登录（V44）。
 *
 * 以前「打开网页」跳系统浏览器，用户要自己翻 Cookie / Token 再手动粘贴——
 * 太麻烦且容易错。现在改成端内 WebView：登录过程中每次页面加载完，
 * 自动把该域名的 Cookie 抓下来加密落库（PluginRegistry.saveCredential），
 * 用户登录完成后点「完成」即可，全程无需手动复制。
 *
 * 抓到的就是完整 Cookie 串，网关侧的凭证规则原本就兼容：
 * 含 = 的按 Cookie 头发送；如果站点把 token 放在 cookie 里（绝大多数网页 AI 是这样），
 * 反代请求天然带上。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginWebLoginOverlay(
    plugin: InstalledPlugin,
    onDismiss: () -> Unit,
) {
    if (plugin.spec.webUrl.isBlank()) return

    var captured by remember { mutableStateOf(false) }
    var pageUrl by remember { mutableStateOf(plugin.spec.webUrl) }

    BackHandler { onDismiss() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text("登录 ${plugin.spec.name}", maxLines = 1) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        TextButton(onClick = onDismiss) { Text("完成登录") }
                    },
                )

                // 状态条：自动捕获进度，用户不用猜
                Text(
                    text = when {
                        captured -> "已自动获取登录凭证，直接点「完成登录」即可"
                        else -> "在下面登录，凭证会自动获取，无需手动复制"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (captured) Color(0xFF32D74B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )

                val context = LocalContext.current
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            @SuppressLint("SetJavaScriptEnabled")
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): Boolean {
                                    // 全程在端内打开，绝不跳系统浏览器
                                    return false
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    pageUrl = url
                                    val cookies = CookieManager.getInstance().getCookie(url)
                                    // DeepSeek 网页版登录态在 localStorage 的 bearer token，
                                    // Cookie 里没有。用 JS 抓出来与 Cookie 一起存成 JSON。
                                    if (url.contains("deepseek.com")) {
                                        // 多键名兜底 + 全表扫描：token 抓取失败会直接导致
                                        // 聊天报「Invalid API key」，所以这里宁滥勿缺。
                                        view.evaluateJavascript(
                                            "(function(){try{" +
                                                "var k=['deepseek_token','userToken','token','__deepseek_token'];" +
                                                "for(var i=0;i<k.length;i++){var v=localStorage.getItem(k[i]);if(v&&v.length>20)return v}" +
                                                "for(var i=0;i<localStorage.length;i++){var kk=localStorage.key(i),vv=localStorage.getItem(kk);" +
                                                "if(vv&&vv.length>40&&!/\\s|\\{/.test(vv)&&/^[A-Za-z0-9._-]+$/.test(vv))return vv}" +
                                                "return ''}catch(e){return ''}})()",
                                        ) { token ->
                                            val t = token?.trim()?.trim('"').orEmpty()
                                            val cred = JSONObject()
                                                .put("token", t)
                                                .put("cookie", cookies.orEmpty())
                                            PluginRegistry.saveCredential(plugin.id, cred.toString())
                                            captured = t.isNotBlank() || !cookies.isNullOrBlank()
                                        }
                                    } else if (!cookies.isNullOrBlank()) {
                                        PluginRegistry.saveCredential(plugin.id, cookies)
                                        captured = true
                                    }
                                }
                            }

                            loadUrl(plugin.spec.webUrl)
                        }
                    },
                    onRelease = { it.destroy() },
                )

                // 底部提示当前页面，方便确认是否登录到了正确站点
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = pageUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = {
                        val cookies = CookieManager.getInstance().getCookie(pageUrl)
                        if (!cookies.isNullOrBlank()) {
                            PluginRegistry.saveCredential(plugin.id, cookies)
                            captured = true
                        }
                    }) { Text("重新获取") }
                }
            }
        }
    }
}
