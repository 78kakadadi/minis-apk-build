package com.dsh.build

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.json.JSONObject

abstract class GenTokensTask : DefaultTask() {

    @get:InputFile
    abstract val tokensFile: RegularFileProperty

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val root = JSONObject(tokensFile.get().asFile.readText(Charsets.UTF_8))
        val skins = root.getJSONObject("skins")
        val meta = root.getJSONObject("meta")
        val builder = StringBuilder()
        builder.append("package com.dsh.android.ui.theme\n\n")
        builder.append("object GeneratedTokens {\n")
        builder.append("    const val DEFAULT_SKIN: String = \"").append(meta.getString("defaultSkin")).append("\"\n")
        val names = mutableListOf<String>()
        for (key in skins.keys()) {
            names.add(key)
        }
        builder.append("    val skinNames: List<String> = listOf(").append(names.joinToString(", ") { "\"$it\"" }).append(")\n")
        builder.append("    val iaBySkin: Map<String, String> = mapOf(\n")
        for (key in names) {
            val skin = skins.getJSONObject(key)
            val ia = if (skin.has("ia")) skin.getString("ia") else "dshgo"
            builder.append("        \"").append(key).append("\" to \"").append(ia).append("\",\n")
        }
        builder.append("    )\n")
        builder.append("    val lightColors: Map<String, Map<String, Long>> = mapOf(\n")
        for (key in names) {
            builder.append("        \"").append(key).append("\" to mapOf(\n")
            val colors = skins.getJSONObject(key).getJSONObject("light").getJSONObject("color")
            for (name in colors.keys()) {
                val value = colors.getString(name)
                val argb = parseColor(value)
                if (argb != null) {
                    builder.append("            \"").append(name).append("\" to ").append(argb).append("L,\n")
                }
            }
            builder.append("        ),\n")
        }
        builder.append("    )\n")
        builder.append("    val darkColors: Map<String, Map<String, Long>> = mapOf(\n")
        for (key in names) {
            builder.append("        \"").append(key).append("\" to mapOf(\n")
            val colors = skins.getJSONObject(key).getJSONObject("dark").getJSONObject("color")
            for (name in colors.keys()) {
                val value = colors.getString(name)
                val argb = parseColor(value)
                if (argb != null) {
                    builder.append("            \"").append(name).append("\" to ").append(argb).append("L,\n")
                }
            }
            builder.append("        ),\n")
        }
        builder.append("    )\n")
        builder.append("    val shape: Map<String, Map<String, Int>> = mapOf(\n")
        for (key in names) {
            val skin = skins.getJSONObject(key)
            val shape = if (skin.has("shape")) skin.getJSONObject("shape") else skins.getJSONObject("dshgo").getJSONObject("shape")
            val card = shape.optInt("card", 12)
            val input = shape.optInt("input", 12)
            val dialog = shape.optInt("dialog", 24)
            val sheet = shape.optInt("sheet", 28)
            val tile = shape.optInt("tile", 14)
            builder.append("        \"").append(key).append("\" to mapOf(\n")
            builder.append("            \"card\" to ").append(card).append(",\n")
            builder.append("            \"input\" to ").append(input).append(",\n")
            builder.append("            \"dialog\" to ").append(dialog).append(",\n")
            builder.append("            \"sheet\" to ").append(sheet).append(",\n")
            builder.append("            \"tile\" to ").append(tile).append(",\n")
            builder.append("        ),\n")
        }
        builder.append("    )\n")
        builder.append("}\n")
        outputFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText(builder.toString(), Charsets.UTF_8)
        }
    }

    private fun parseColor(value: String): Long? {
        if (value.startsWith("rgba(") || value.startsWith("rgb(")) {
            val inner = value.substringAfter("(").substringBefore(")")
            val parts = inner.split(",").map { it.trim() }
            if (parts.size >= 3) {
                val r = parts[0].toLongOrNull() ?: return null
                val g = parts[1].toLongOrNull() ?: return null
                val b = parts[2].toLongOrNull() ?: return null
                val a = if (parts.size > 3) ((parts[3].toDoubleOrNull() ?: 1.0) * 255).toLong() else 255L
                return ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
            }
            return null
        }
        if (!value.startsWith("#")) {
            return null
        }
        val hex = value.substring(1)
        if (hex.length == 6) {
            return 0xFF000000L or hex.toLong(16)
        }
        if (hex.length == 8) {
            return hex.toLong(16)
        }
        return null
    }
}
