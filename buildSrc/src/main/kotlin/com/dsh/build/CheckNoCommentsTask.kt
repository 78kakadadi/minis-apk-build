package com.dsh.build

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class CheckNoCommentsTask : DefaultTask() {
    @get:Internal
    abstract val rootDir: DirectoryProperty

    @TaskAction
    fun run() {
        val root = rootDir.get().asFile
        val extensions = setOf(
            "kt", "kts", "java", "xml", "gradle", "properties", "toml", "yml", "yaml",
            "sh", "sql", "proto", "pro", "html", "css", "js"
        )
        val skipDirs = setOf(".git", ".gradle", "build", ".idea", ".codebuddy", "docs", "design", "prototype")
        val hits = mutableListOf<String>()
        var scanned = 0
        root.walkTopDown()
            .onEnter { dir -> dir.name !in skipDirs }
            .filter { it.isFile && it.extension.lowercase() in extensions }
            .forEach { file ->
                scanned++
                val rel = file.relativeTo(root).path
                val ext = file.extension.lowercase()
                file.readLines().forEachIndexed { index, raw ->
                    val lineNo = index + 1
                    val line = raw
                    if (Regex("\\b(TODO|FIXME|NOTE|HACK)\\b").containsMatchIn(line)) {
                        hits.add("$rel:$lineNo token")
                    }
                    if (hasSlashComment(line)) {
                        hits.add("$rel:$lineNo slash-comment")
                    }
                    if (line.contains("/*")) {
                        hits.add("$rel:$lineNo block-comment")
                    }
                    if (line.contains("<!--")) {
                        hits.add("$rel:$lineNo xml-comment")
                    }
                    if (ext in setOf("yml", "yaml", "toml", "sh", "properties") && line.trimStart().startsWith("#")) {
                        hits.add("$rel:$lineNo hash-comment")
                    }
                    if (ext == "properties" && line.trimStart().startsWith("!")) {
                        hits.add("$rel:$lineNo properties-comment")
                    }
                    if (ext == "sql" && line.trimStart().startsWith("--")) {
                        hits.add("$rel:$lineNo sql-comment")
                    }
                }
            }
        logger.lifecycle("checkNoComments scanned files: $scanned")
        if (hits.isNotEmpty()) {
            throw GradleException("Forbidden comments found:\n" + hits.joinToString("\n"))
        }
        logger.lifecycle("checkNoComments result: PASS")
    }

    private fun hasSlashComment(line: String): Boolean {
        var idx = line.indexOf("//")
        while (idx >= 0) {
            val prev = if (idx > 0) line[idx - 1] else ' '
            val prevTwo = if (idx > 1) line.substring(idx - 2, idx) else ""
            if (prev != ':' && prevTwo != ":\\") {
                return true
            }
            idx = line.indexOf("//", idx + 2)
        }
        return false
    }
}
