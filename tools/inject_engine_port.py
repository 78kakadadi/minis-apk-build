import pathlib
import re
import shutil
import sys

SERVICE_TEMPLATE = '''package {pkg}

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.dsh.android.sandbox.host.EngineWebHost
import java.io.File
import java.util.UUID

class EnginePortService : Service() {{
    private var host: EngineWebHost? = null
    private var token: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {{
        startForegroundNotification()
        if (host == null) {{
            token = PortEngine.token(applicationContext) ?: UUID.randomUUID().toString().replace("-", "")
            val engine = EngineWebHost(port = 3080, token = token)
            engine.startHost()
            host = engine
            val info = File(filesDir, "engine-port.json")
            info.writeText("{{\\"baseUrl\\":\\"http://127.0.0.1:3080\\",\\"token\\":\\"$token\\"}}")
        }}
        return START_STICKY
    }}

    override fun onDestroy() {{
        host?.stop()
        host = null
        super.onDestroy()
    }}

    private fun startForegroundNotification() {{
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL, "DSH Engine", NotificationManager.IMPORTANCE_LOW)
        manager.createNotificationChannel(channel)
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("DSH 引擎运行中")
            .setContentText("本机引擎 · 移植内核")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }}

    companion object {{
        private const val CHANNEL = "engine_port"
        private const val NOTIFICATION_ID = 3080
    }}
}}
'''


PORT_ENGINE_TEMPLATE = '''package {pkg}

import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.util.UUID

object PortEngine {{
    const val ENABLED: Boolean = true
    private const val FILE_NAME = "engine-port.json"
    private const val DEFAULT_BASE = "http://127.0.0.1:3080"

    @Volatile
    private var running: Boolean = false

    @Synchronized
    fun ensureStarted(app: Context): String {{
        val info = info(app) ?: create(app)
        running = true
        val intent = Intent(app, EnginePortService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {{
            app.startForegroundService(intent)
        }} else {{
            app.startService(intent)
        }}
        return info.second
    }}

    @Synchronized
    fun stop(app: Context) {{
        running = false
        app.stopService(Intent(app, EnginePortService::class.java))
    }}

    fun token(app: Context): String? = info(app)?.second

    fun info(app: Context): Pair<String, String>? {{
        return try {{
            val file = File(app.filesDir, FILE_NAME)
            if (!file.exists()) return null
            val json = JSONObject(file.readText())
            val base = json.optString("baseUrl", DEFAULT_BASE)
            val token = json.optString("token", "")
            if (token.isEmpty()) null else base to token
        }} catch (error: Exception) {{
            null
        }}
    }}

    private fun create(app: Context): Pair<String, String> {{
        val token = UUID.randomUUID().toString().replace("-", "")
        val file = File(app.filesDir, FILE_NAME)
        file.writeText("{{\\\"baseUrl\\\":\\\"$DEFAULT_BASE\\\",\\\"token\\\":\\\"$token\\\"}}")
        return DEFAULT_BASE to token
    }}

    fun status(app: Context): Map<String, Any?> {{
        val info = info(app)
        return mapOf(
            "phase" to if (running) "running" else "installed",
            "remoteOnly" to false,
            "abi" to Build.SUPPORTED_ABIS.firstOrNull(),
            "bundledVersion" to "0.1.0-port",
            "installedVersion" to "0.1.0-port",
            "dshVersion" to "0.1.0-port",
            "nodeVersion" to "22",
            "baseUrl" to (info?.first ?: DEFAULT_BASE),
            "token" to info?.second,
            "managedSkillGeneration" to 1,
            "mode" to "normal",
            "safeState" to "off",
            "strikes" to 0,
            "autoSafe" to true,
            "networkBlocked" to false,
            "directEngineEnabled" to false,
            "directEngineAvailable" to false,
            "tawcEngineEnabled" to false,
            "tawcEngineAvailable" to false
        )
    }}
}}
'''


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: inject_engine_port.py <upstream-root>")
        return 2
    upstream = pathlib.Path(sys.argv[1]).resolve()
    here = pathlib.Path(__file__).resolve().parent
    source = here.parent / "integration" / "engine-port"
    android_root = upstream / "app" / "android"
    destination = android_root / "engine-port"
    if not android_root.exists():
        print("android root missing:", android_root)
        return 1
    if destination.exists():
        shutil.rmtree(destination)
    shutil.copytree(source, destination)

    settings = android_root / "settings.gradle.kts"
    text = settings.read_text(encoding="utf-8")
    text = text.replace('version "9.1.0"', 'version "9.1.1"')
    if 'id("org.jetbrains.kotlin.jvm")' not in text:
        marker = 'id("org.jetbrains.kotlin.android") version "2.4.0" apply false'
        if marker in text:
            text = text.replace(marker, marker + '\n    id("org.jetbrains.kotlin.jvm") version "2.4.0" apply false')
        else:
            text = text.replace('plugins {', 'plugins {\n    id("org.jetbrains.kotlin.jvm") version "2.4.0" apply false', 1)
    if "engine-port" not in text:
        text = text.rstrip() + '\ninclude(":engine-port")\n'
    settings.write_text(text, encoding="utf-8")

    props = android_root / "gradle.properties"
    if props.exists():
        pt = props.read_text(encoding="utf-8")
        pt = re.sub(
            r"^org\.gradle\.jvmargs=.*$",
            "org.gradle.jvmargs=-Xmx6g -XX:MaxMetaspaceSize=1g -XX:ReservedCodeCacheSize=512m -XX:+HeapDumpOnOutOfMemoryError",
            pt,
            flags=re.M,
        )
        pt = re.sub(r"^kotlin\.daemon\.jvmargs=.*$", "kotlin.daemon.jvmargs=-Xmx3g", pt, flags=re.M)
        props.write_text(pt, encoding="utf-8")

    app_gradle = android_root / "app" / "build.gradle.kts"
    text = app_gradle.read_text(encoding="utf-8")
    if ':engine-port' not in text:
        text = text.replace("dependencies {", 'dependencies {\n    implementation(project(":engine-port"))', 1)
        app_gradle.write_text(text, encoding="utf-8")

    runtime_files = list((android_root / "app" / "src" / "main" / "kotlin").rglob("runtime/DshProcess.kt"))
    if not runtime_files:
        print("runtime package not found")
        return 1
    runtime_dir = runtime_files[0].parent
    package_name = None
    for line in runtime_files[0].read_text(encoding="utf-8").splitlines():
        if line.startswith("package "):
            package_name = line.removeprefix("package ").strip()
            break
    if not package_name:
        print("package name not found")
        return 1
    service_file = runtime_dir / "EnginePortService.kt"
    service_file.write_text(SERVICE_TEMPLATE.format(pkg=package_name), encoding="utf-8")

    runtime_dir.joinpath("PortEngine.kt").write_text(
        PORT_ENGINE_TEMPLATE.format(pkg=package_name), encoding="utf-8"
    )

    controller = runtime_dir / "RuntimeController.kt"
    text = controller.read_text(encoding="utf-8")
    probe_line = "if (BuildConfig.DSH_REMOTE_ONLY) return@execute"
    if probe_line in text and "PortEngine.ENABLED" not in text:
        text = text.replace(probe_line, "if (BuildConfig.DSH_REMOTE_ONLY || PortEngine.ENABLED) return@execute")
    maint_line = "if (!BuildConfig.DSH_REMOTE_ONLY && safShare.state.rootMaintenanceEnabled) {"
    if maint_line in text:
        text = text.replace(
            maint_line,
            "if (!BuildConfig.DSH_REMOTE_ONLY && !PortEngine.ENABLED && safShare.state.rootMaintenanceEnabled) {",
        )
    snapshot_sig = "    internal fun statusSnapshot(): Map<String, Any?> {"
    if snapshot_sig in text and "PortEngine.status(app)" not in text:
        text = text.replace(
            snapshot_sig,
            snapshot_sig + "\n        if (PortEngine.ENABLED) return PortEngine.status(app)",
            1,
        )
    controller.write_text(text, encoding="utf-8")

    plugin = runtime_dir / "RuntimePlugin.kt"
    text = plugin.read_text(encoding="utf-8")
    hook_sig = "    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {"
    hook = """    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        if (PortEngine.ENABLED) {
            when (call.method) {
                "getStatus" -> {
                    PortEngine.ensureStarted(appContext)
                    result.success(PortEngine.status(appContext))
                    return
                }
                "start" -> {
                    PortEngine.ensureStarted(appContext)
                    main.post { sink?.emit(mapOf("type" to "status", "status" to PortEngine.status(appContext))) }
                    result.success(null)
                    return
                }
                "stop" -> {
                    PortEngine.stop(appContext)
                    main.post { sink?.emit(mapOf("type" to "status", "status" to PortEngine.status(appContext))) }
                    result.success(null)
                    return
                }
            }
        }"""
    if hook_sig in text and "PortEngine.ENABLED" not in text:
        text = text.replace(hook_sig, hook, 1)
    plugin.write_text(text, encoding="utf-8")

    api_key_page = destination / "app" / "lib" / "ui" / "onboarding" / "api_key_page.dart"
    if api_key_page.exists():
        text = api_key_page.read_text(encoding="utf-8")
        old_skip = """  Future<void> _skip() async {
    FocusScope.of(context).unfocus();
    await ref.read(onboardingPrefsProvider.notifier).setKeySkipped(true);
    widget.onDone?.call();
  }"""
        new_skip = """  Future<void> _skip() async {
    FocusScope.of(context).unfocus();
    widget.onDone?.call();
    unawaited(ref.read(onboardingPrefsProvider.notifier).setKeySkipped(true));
  }"""
        if old_skip in text:
            text = text.replace(old_skip, new_skip, 1)
            if "import 'dart:async';" not in text:
                text = text.replace("import 'package:flutter/material.dart';", "import 'dart:async';\n\nimport 'package:flutter/material.dart';", 1)
            api_key_page.write_text(text, encoding="utf-8")

    manifest = android_root / "app" / "src" / "main" / "AndroidManifest.xml"
    text = manifest.read_text(encoding="utf-8")
    if "EnginePortService" not in text:
        service_tag = (
            '        <service\n'
            '            android:name=".runtime.EnginePortService"\n'
            '            android:exported="false"\n'
            '            android:foregroundServiceType="specialUse"\n'
            '            android:process=":engine_port" />\n'
            '</application>'
        )
        text = text.replace("</application>", service_tag, 1)
        manifest.write_text(text, encoding="utf-8")

    print("engine-port injected:", destination)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
