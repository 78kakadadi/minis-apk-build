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
            token = UUID.randomUUID().toString().replace("-", "")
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
