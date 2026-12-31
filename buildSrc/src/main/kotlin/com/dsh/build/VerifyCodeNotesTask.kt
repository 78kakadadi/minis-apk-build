package com.dsh.build

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class VerifyCodeNotesTask : DefaultTask() {
    @get:Internal
    abstract val rootDir: DirectoryProperty

    @TaskAction
    fun run() {
        val root = rootDir.get().asFile
        val notes = File(root, "CODE_NOTES.md")
        if (!notes.exists()) {
            throw GradleException("CODE_NOTES.md is missing")
        }
        val modules = listOf("app", "core", "protocol", "mcp", "security", "data", "sandbox", "test-fixtures", "ui")
        val moduleDirs = modules.map { module ->
            File(root, "$module/src/main/kotlin/com/dsh/android")
        }
        val sourceFiles = modules.flatMap { module ->
            val dir = File(root, module)
            if (!dir.exists()) emptyList() else dir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" && it.path.contains("/src/main/kotlin/") }
                .map { it.relativeTo(root).path }
                .toList()
        }.toSortedSet()
        val entries = CodeIndex.collect(root, moduleDirs)
        val byPathSymbol = entries.associateBy { it.path + "#" + it.fqName }
        val entriesByPath = entries.groupBy { it.path }
        val errors = mutableListOf<String>()
        val coveredFiles = mutableSetOf<String>()
        var rows = 0
        notes.readLines().forEachIndexed { index, raw ->
            val line = raw.trim()
            if (!line.startsWith("|")) {
                return@forEachIndexed
            }
            val cols = line.trim('|').split("|").map { it.trim() }
            if (cols.size < 6 || cols[0] == "版本" || cols[0].startsWith("---") || cols[0].isBlank()) {
                return@forEachIndexed
            }
            rows++
            val version = cols[0]
            val path = cols[1]
            val range = cols[2]
            val symbol = cols[3]
            if (version.isBlank() || path.isBlank() || range.isBlank() || symbol.isBlank()) {
                errors.add("CODE_NOTES line ${index + 1}: incomplete row")
                return@forEachIndexed
            }
            coveredFiles.add(path)
            val entry = byPathSymbol[path + "#" + symbol]
            if (entry == null) {
                errors.add("CODE_NOTES line ${index + 1}: symbol not found $path $symbol")
                return@forEachIndexed
            }
            val actual = "${entry.startLine}-${entry.endLine}"
            if (range != actual) {
                errors.add("CODE_NOTES line ${index + 1}: range mismatch $symbol expected $actual got $range")
            }
            if (path !in sourceFiles) {
                errors.add("CODE_NOTES line ${index + 1}: path not in scanned sources $path")
            }
        }
        if (rows == 0) {
            errors.add("CODE_NOTES.md has no entries")
        }
        val missing = sourceFiles.filter { it !in coveredFiles }
        missing.forEach { errors.add("missing CODE_NOTES entry for file $it") }
        entriesByPath.keys.filter { it !in coveredFiles }.forEach {
            if (it in sourceFiles) {
                errors.add("file without documented symbol $it")
            }
        }
        logger.lifecycle("verifyCodeNotes sources: ${sourceFiles.size}, entries: ${entries.size}, rows: $rows")
        if (errors.isNotEmpty()) {
            throw GradleException("CODE_NOTES check failed:\n" + errors.joinToString("\n"))
        }
        logger.lifecycle("verifyCodeNotes result: PASS")
    }
}
