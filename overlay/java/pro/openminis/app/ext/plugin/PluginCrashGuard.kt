package pro.openminis.app.ext.plugin

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 闪退保护。
 *
 * 判定方式：应用每次启动都记一个时间戳。如果「上一次启动」离这次不到
 * [UNSTABLE_WINDOW_MS]，说明上次根本没活下来——正常使用不会在 20 秒内反复冷启动。
 * 连续 [MAX_UNSTABLE_BOOTS] 次这样的启动，就认为插件把应用拖崩了，
 * 于是**关闭全部插件**，把控制权还给用户。
 *
 * 为什么不用 Thread.setDefaultUncaughtExceptionHandler：插件导致的崩溃可能发生在
 * 任意线程（包括 WebView 与网关线程），而且有些是 ANR 被系统杀掉，根本不会走
 * 异常处理器。用启动间隔判断能覆盖这两类。
 */
object PluginCrashGuard {

    private const val PREFS = "minis_plugin_crash"
    private const val KEY_LAST_BOOT = "last_boot"
    private const val KEY_STREAK = "streak"

    /** 20 秒内再次启动 = 上次异常退出。 */
    private const val UNSTABLE_WINDOW_MS = 20_000L

    /** 连续 3 次异常启动（streak 从 0 递增到 2）就关闭全部插件。 */
    private const val MAX_UNSTABLE_BOOTS = 3

    /** 稳定运行多久算「这一次没问题」。 */
    private const val HEALTHY_DELAY_MS = 30_000L

    @Volatile
    private var disabledThisBoot: Boolean = false

    fun onAppCreate(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_BOOT, 0L)
        var streak = prefs.getInt(KEY_STREAK, 0)

        streak = if (last > 0 && now - last < UNSTABLE_WINDOW_MS) streak + 1 else 0
        prefs.edit().putLong(KEY_LAST_BOOT, now).putInt(KEY_STREAK, streak).apply()

        if (streak >= MAX_UNSTABLE_BOOTS - 1) {
            val closed = runCatching { PluginStore(app).disableAll() }.getOrDefault(0)
            disabledThisBoot = true
            prefs.edit().putInt(KEY_STREAK, 0).apply()
            log(app, "连续异常启动 ${streak + 1} 次，已关闭 $closed 个插件")
        }

        // 活过 30 秒就清零：说明这次是正常启动，不是崩溃循环
        Handler(Looper.getMainLooper()).postDelayed({
            prefs.edit().putInt(KEY_STREAK, 0).apply()
        }, HEALTHY_DELAY_MS)
    }

    /** 本次启动是否因闪退保护而强制关了插件（UI 可据此提示一次）。 */
    fun wasDisabledThisBoot(): Boolean = disabledThisBoot

    fun clearFlag() {
        disabledThisBoot = false
    }

    private fun log(context: Context, message: String) {
        runCatching {
            File(context.filesDir, "plugins.log").appendText(
                "[" + SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date()) +
                    "] crash-guard: " + message + "\n",
            )
        }
    }
}
