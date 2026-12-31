package com.dsh.build

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction

abstract class DumpCodeIndexTask : DefaultTask() {
    @get:Internal
    abstract val rootDir: DirectoryProperty

    @TaskAction
    fun run() {
        val root = rootDir.get().asFile
        val modules = listOf("app", "core", "protocol", "mcp", "security", "data", "sandbox", "test-fixtures", "ui")
        val moduleDirs = modules.map { module ->
            java.io.File(root, "$module/src/main/kotlin/com/dsh/android")
        }
        val entries = CodeIndex.collect(root, moduleDirs).sortedWith(compareBy({ it.path }, { it.startLine }))
        val out = StringBuilder()
        entries.forEach { out.append("${it.path}|${it.fqName}|${it.startLine}-${it.endLine}\n") }
        val outFile = java.io.File(root, "build/code-index.txt")
        outFile.parentFile.mkdirs()
        outFile.writeText(out.toString())
        logger.lifecycle("dumpCodeIndex entries: ${entries.size}, file: ${outFile.path}")
    }
}
