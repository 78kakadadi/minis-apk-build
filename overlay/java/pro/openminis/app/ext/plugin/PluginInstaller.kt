package pro.openminis.app.ext.plugin

import android.content.ContentResolver
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

/** 导入结果。失败时 [message] 必须能直接展示给用户。 */
data class ImportResult(
    val ok: Boolean,
    val message: String,
    val plugin: InstalledPlugin? = null,
)

/**
 * .zip 插件安装器。
 *
 * 只接受 zip：插件包内必须有 `plugin.json`（允许整体套一层目录，因为很多打包工具
 * 会默认加一层）。解压之前先把所有条目名过一遍 [ZipSlip]，出现越界条目就整包拒绝——
 * 这本身就是恶意包的特征，跳过单个条目并不能让包变安全。
 *
 * 数量上限按类型施加：网页 AI 反代最多 10 个（这是产品规则，不是技术限制）。
 */
class PluginInstaller(private val store: PluginStore) {

    companion object {
        /** 网页反代插件的硬上限。 */
        const val MAX_WEB_AI = 10

        /** 单个文件上限。反代插件通常只有几十 KB，32MB 已经非常宽松。 */
        private const val MAX_ENTRY_BYTES = 32L * 1024 * 1024

        /** 整包解压上限，防 zip bomb。 */
        private const val MAX_TOTAL_BYTES = 64L * 1024 * 1024

        private const val MAX_ENTRIES = 2000
    }

    fun importFrom(uri: Uri, resolver: ContentResolver): ImportResult {
        val name = resolveName(uri)
        if (!name.lowercase().endsWith(".zip")) {
            return ImportResult(false, "只能导入 .zip 插件包，当前是「$name」")
        }
        val stream = runCatching { resolver.openInputStream(uri) }.getOrNull()
            ?: return ImportResult(false, "读不到这个文件，换一个位置再试")
        return stream.use { importStream(it, name) }
    }

    fun importFromFile(file: File): ImportResult {
        if (!file.name.lowercase().endsWith(".zip")) {
            return ImportResult(false, "只能导入 .zip 插件包")
        }
        val stream = runCatching { file.inputStream() }.getOrNull()
            ?: return ImportResult(false, "读不到 ${file.name}")
        return stream.use { importStream(it, file.name) }
    }

    private fun importStream(input: InputStream, fileName: String): ImportResult {
        val tmp = File(store.root, ".import-" + UUID.randomUUID().toString().take(8))
        tmp.mkdirs()

        try {
            val err = unzip(input, tmp)
            if (err != null) {
                tmp.deleteRecursively()
                return ImportResult(false, err)
            }

            val base = findBaseDir(tmp)
                ?: run {
                    tmp.deleteRecursively()
                    return ImportResult(false, "包里没有 plugin.json，不是有效的插件包")
                }

            val manifestFile = File(base, "plugin.json")
            val parsed = PluginSpecParser.parse(manifestFile.readText())
            if (!parsed.ok) {
                tmp.deleteRecursively()
                val detail = parsed.issues.joinToString("；") { "${it.field}：${it.message}" }
                return ImportResult(false, "插件清单有问题：$detail")
            }
            val spec = parsed.spec!!

            // 数量上限：已安装的同类型 + 本次
            if (spec.kind == PluginKind.WEB_AI) {
                val existing = store.list()
                val sameId = existing.firstOrNull { it.id == spec.id }
                val webAiCount = existing.count { it.spec.kind == PluginKind.WEB_AI }
                if (sameId == null && webAiCount >= MAX_WEB_AI) {
                    tmp.deleteRecursively()
                    return ImportResult(
                        false,
                        "网页 AI 反代插件最多 $MAX_WEB_AI 个，已经装满了。先卸载一个再导入。",
                    )
                }
            }

            // 已有同 id：只允许升级（版本必须更高），避免误覆盖导致降级
            val old = store.find(spec.id)
            if (old != null) {
                val cmp = PluginSpecParser.compareVersion(spec.version, old.spec.version)
                if (cmp <= 0) {
                    tmp.deleteRecursively()
                    return ImportResult(
                        false,
                        "已安装 ${old.spec.name} ${old.spec.version}，这个包是 ${spec.version}，不是更新版本",
                    )
                }
            }

            // 落地：先清空旧目录再整体搬过去
            val dest = store.dirOf(spec.id)
            if (dest.exists()) dest.deleteRecursively()
            dest.mkdirs()
            if (!base.copyRecursivelyInto(dest)) {
                tmp.deleteRecursively()
                dest.deleteRecursively()
                return ImportResult(false, "写入插件目录失败（存储空间不足？）")
            }

            val installed = InstalledPlugin(
                spec = spec,
                enabled = old?.enabled ?: true,
                autoUpdate = old?.autoUpdate ?: true,
                installedAt = old?.installedAt ?: System.currentTimeMillis(),
            )
            store.upsert(installed)

            val extra = if (parsed.warnings.isEmpty()) "" else "（${parsed.warnings.joinToString("；")}）"
            val verb = if (old == null) "已安装" else "已更新"
            return ImportResult(true, "$verb ${spec.name} ${spec.version}$extra", installed)
        } catch (e: Exception) {
            tmp.deleteRecursively()
            return ImportResult(false, "导入失败：${e.message ?: e.javaClass.simpleName}")
        } finally {
            tmp.deleteRecursively()
        }
    }

    /**
     * 解压。返回 null 表示成功，否则为可直接展示的错误。
     *
     * 先扫一遍所有条目名再写盘：一个越界条目就整包拒绝。
     */
    private fun unzip(input: InputStream, dest: File): String? {
        val zip = ZipInputStream(input.buffered())
        var total = 0L
        var count = 0
        val buf = ByteArray(8192)

        while (true) {
            val entry = zip.nextEntry ?: break
            count += 1
            if (count > MAX_ENTRIES) return "包内条目过多（超过 $MAX_ENTRIES 个），拒绝导入"

            val original = entry.name
            if (entry.isDirectory) {
                zip.closeEntry()
                continue
            }
            val safe = ZipSlip.safeRelativePath(original)
                ?: return "包内路径越界：$original（不允许 ../ 或绝对路径）"

            val out = File(dest, safe)
            // 双保险：归一化后的绝对路径必须仍在 dest 之内
            if (!out.canonicalPath.startsWith(dest.canonicalPath + File.separator)) {
                return "包内路径越界：$original"
            }
            out.parentFile?.mkdirs()

            out.outputStream().use { os ->
                while (true) {
                    val n = zip.read(buf)
                    if (n < 0) break
                    if (n == 0) continue
                    total += n
                    if (total > MAX_TOTAL_BYTES) return "包解压后超过 64MB，拒绝导入"
                    os.write(buf, 0, n)
                }
            }
            if (out.length() > MAX_ENTRY_BYTES) return "文件过大：$safe"
            zip.closeEntry()
        }
        if (count == 0) return "这个 zip 是空的"
        return null
    }

    /**
     * 找到 plugin.json 所在目录。
     *
     * 允许两层：包根目录，或唯一的一层子目录（`myplugin/plugin.json`）。
     */
    private fun findBaseDir(tmp: File): File? {
        if (File(tmp, "plugin.json").exists()) return tmp
        val dirs = tmp.listFiles()?.filter { it.isDirectory }.orEmpty()
        if (dirs.size == 1) {
            val only = dirs.first()
            if (File(only, "plugin.json").exists()) return only
            val nested = only.listFiles()?.filter { it.isDirectory }.orEmpty()
            if (nested.size == 1 && File(nested.first(), "plugin.json").exists()) return nested.first()
        }
        // 兜底：任意深度找一个（上限 3 层）
        return tmp.walkTopDown().maxDepth(3)
            .firstOrNull { it.isFile && it.name == "plugin.json" }
            ?.parentFile
    }

    private fun File.copyRecursivelyInto(dest: File): Boolean = runCatching {
        copyRecursively(dest, overwrite = true)
        true
    }.getOrElse { false }

    private fun resolveName(uri: Uri): String {
        val path = uri.lastPathSegment ?: return "plugin.zip"
        return path.substringAfterLast('/').ifBlank { "plugin.zip" }
    }
}
