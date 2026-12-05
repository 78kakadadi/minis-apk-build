package pro.openminis.app.ext.plugin

import org.json.JSONArray
import org.json.JSONObject

/**
 * 插件类型。
 *
 * 用户装进来的 .zip 分为三类，界面按类型分组、按类型施加不同的规则：
 *  - [WEB_AI]：反代某个网页版 AI。会额外生成一个「AI 供应商」，有「打开网页」按钮，
 *    全场最多 10 个；超过 5 个时列表折叠成一组。
 *  - [THEME]：界面美化，提供一份 HTML。
 *  - [TOOL]：其它能力。
 */
enum class PluginKind(val wire: String, val label: String) {
    WEB_AI("webai", "网页 AI 反代"),
    THEME("theme", "界面美化"),
    TOOL("tool", "工具"),
    OTHER("other", "其他"),
    ;

    companion object {
        fun of(raw: String?): PluginKind {
            val v = raw?.trim()?.lowercase() ?: return OTHER
            return entries.firstOrNull { it.wire == v } ?: when (v) {
                "web", "webai-proxy", "proxy", "reverse" -> WEB_AI
                "beautify", "skin", "ui" -> THEME
                else -> OTHER
            }
        }
    }
}

/**
 * 插件清单。字段全部来自 zip 内的 `plugin.json`。
 *
 * [updateUrl] 是「更新服务器地址」：只用于后台检查更新，**任何界面上都不展示**。
 * [author] 与 [version] 是硬性要求——插件列表必须能显示它们。
 */
data class PluginSpec(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String = "",
    val kind: PluginKind = PluginKind.OTHER,
    /** 反代目标网页；「打开网页」按钮用它。 */
    val webUrl: String = "",
    /** 反代背后真实的 API 地址。 */
    val apiBaseUrl: String = "",
    /** 该插件声称支持的模型；为空时按 `auto` 处理，转发时原样透传模型名。 */
    val apiModels: List<String> = emptyList(),
    /** 获取登录信息的提示文案，显示在凭证输入框上方。 */
    val credentialHint: String = "",
    /** 更新清单地址。绝不展示。 */
    val updateUrl: String = "",
    /** 美化 HTML 在包内的相对路径。 */
    val themeEntry: String = "",
    /**
     * V47 真·网页反代适配器名。非空时网关不再原样转发 OpenAI 格式，
     * 而是走对应适配器：把消息发到目标网页版对话、解析网页 SSE、
     * 转成 OpenAI 流式分片（含 reasoning_content）。目前支持 "deepseek"。
     */
    val webAdapter: String = "",
) {
    val isWebAi: Boolean get() = kind == PluginKind.WEB_AI
    val isTheme: Boolean get() = kind == PluginKind.THEME

    /** 能否作为 AI 供应商使用：有 API 地址且有模型（或允许 auto）；
     *  V47 起声明了 webAdapter 的真·网页反代也满足（网关内转换协议）。 */
    val canServeApi: Boolean get() = isWebAi && (apiBaseUrl.isNotBlank() || webAdapter.isNotBlank())
}

/** 校验结果。每条问题都要是用户看得懂的话。 */
data class SpecIssue(val field: String, val message: String)

data class SpecResult(
    val spec: PluginSpec?,
    val issues: List<SpecIssue> = emptyList(),
    val warnings: List<String> = emptyList(),
) {
    val ok: Boolean get() = spec != null && issues.isEmpty()
}

/**
 * `plugin.json` 解析器。
 *
 * 兼容几种常见写法，因为插件作者不会都按同一个模板写：
 *  - `kind` / `type` / `category` 都认；
 *  - 作者支持 `author`（字符串）或 `author.name`（对象）；
 *  - 更新地址支持 `update.url` / `updateUrl` / `updates.server`；
 *  - API 地址支持 `api.baseUrl` / `apiBaseUrl` / `api.url` / `baseUrl`。
 */
object PluginSpecParser {

    private val ID_PATTERN = Regex("^[a-zA-Z][a-zA-Z0-9_-]*(\\.[a-zA-Z0-9_-]+)+$")
    private val VERSION_PATTERN = Regex("^\\d+(\\.\\d+){0,3}([-+][0-9A-Za-z.-]+)?$")

    fun parse(raw: String): SpecResult {
        val root = runCatching { JSONObject(raw) }.getOrElse {
            return SpecResult(null, listOf(SpecIssue("plugin.json", "不是合法 JSON：${it.message?.take(60)}")))
        }

        val issues = mutableListOf<SpecIssue>()
        val warnings = mutableListOf<String>()

        val id = root.optString("id").trim().ifBlank { root.optString("package").trim() }
        if (id.isBlank()) {
            issues += SpecIssue("id", "缺少插件 id（建议反向域名，例如 com.example.chatgpt）")
        } else if (!ID_PATTERN.matches(id)) {
            issues += SpecIssue("id", "id 格式不对：$id（需要至少两段，用点分隔）")
        }

        val name = root.optString("name").trim()
        if (name.isBlank()) issues += SpecIssue("name", "缺少插件名称")

        val version = root.optString("version").trim()
        if (version.isBlank()) {
            issues += SpecIssue("version", "缺少版本号（例如 1.0.0）")
        } else if (!VERSION_PATTERN.matches(version)) {
            issues += SpecIssue("version", "版本号格式不对：$version（建议 1.0.0）")
        }

        // 作者：字符串或对象都认。缺作者直接拒绝——列表里必须显示作者。
        val author = root.opt("author").let { a ->
            when (a) {
                is String -> a.trim()
                is JSONObject -> a.optString("name").trim().ifBlank { a.optString("id").trim() }
                else -> ""
            }
        }.ifBlank { root.optString("publisher").trim() }
        if (author.isBlank()) issues += SpecIssue("author", "缺少作者（插件列表必须显示作者）")

        val kind = PluginKind.of(
            root.optString("kind").ifBlank {
                root.optString("type").ifBlank { root.optString("category") }
            },
        )

        val api = root.optJSONObject("api")
        val apiBase = api?.let {
            it.optString("baseUrl").ifBlank { it.optString("url") }
        }?.trim()
            ?: root.optString("apiBaseUrl").trim().ifBlank { root.optString("baseUrl").trim() }

        val webUrl = root.optString("webUrl").trim()
            .ifBlank { root.optString("homepage").trim() }
            .ifBlank { root.optString("url").trim() }

        val models = mutableListOf<String>()
        val arr = api?.optJSONArray("models") ?: root.optJSONArray("models")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val m = arr.optString(i).trim()
                if (m.isNotBlank()) models += m
            }
        }

        val updateUrl = root.optJSONObject("update")?.let {
            it.optString("url").ifBlank { it.optString("server") }
        }?.trim()
            ?: root.optString("updateUrl").trim()
                .ifBlank { root.optJSONObject("updates")?.optString("server").orEmpty() }

        val theme = root.optJSONObject("theme")
        val themeEntry = theme?.optString("entry").orEmpty().trim()
            .ifBlank { root.optString("themeEntry").trim() }

        // V47：真·网页反代适配器（webProxy.adapter 或顶层 adapter）
        val webAdapter = root.optJSONObject("webProxy")?.optString("adapter").orEmpty().trim()
            .ifBlank { root.optString("adapter").trim() }.lowercase()

        if (kind == PluginKind.WEB_AI) {
            if (apiBase.isBlank() && webUrl.isBlank()) {
                issues += SpecIssue("api.baseUrl", "网页反代插件至少要提供 api.baseUrl 或 webUrl")
            }
            if (apiBase.isBlank()) {
                warnings += "没有 api.baseUrl：只能打开网页，无法生成 AI 供应商"
            }
        }
        if (kind == PluginKind.THEME && themeEntry.isBlank()) {
            issues += SpecIssue("theme.entry", "美化插件必须声明 theme.entry（HTML 文件路径）")
        }

        if (issues.isNotEmpty()) return SpecResult(null, issues, warnings)

        return SpecResult(
            spec = PluginSpec(
                id = id,
                name = name,
                version = version,
                author = author,
                description = root.optString("description").trim(),
                kind = kind,
                webUrl = webUrl,
                apiBaseUrl = apiBase,
                apiModels = models,
                credentialHint = root.optString("credentialHint").trim()
                    .ifBlank { api?.optString("authHint").orEmpty() },
                updateUrl = updateUrl,
                themeEntry = themeEntry,
                webAdapter = webAdapter,
            ),
            warnings = warnings,
        )
    }

    /** 语义化版本比较；返回 >0 表示 a 更新。 */
    fun compareVersion(a: String, b: String): Int {
        val pa = a.split('.', '-', '+')
        val pb = b.split('.', '-', '+')
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrNull(i)?.toIntOrNull()
            val y = pb.getOrNull(i)?.toIntOrNull()
            if (x == null || y == null) {
                val sx = pa.getOrNull(i).orEmpty()
                val sy = pb.getOrNull(i).orEmpty()
                if (sx == sy) continue
                return if (sx.isEmpty()) 1 else if (sy.isEmpty()) -1 else sx.compareTo(sy)
            }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    /** 从 JSON 数组里抽取模型名，供更新清单复用。 */
    fun modelArray(models: List<String>): JSONArray {
        val arr = JSONArray()
        models.forEach { arr.put(it) }
        return arr
    }
}
