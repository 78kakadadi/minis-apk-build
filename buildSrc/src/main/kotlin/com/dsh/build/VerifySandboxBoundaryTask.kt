package com.dsh.build

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class VerifySandboxBoundaryTask : DefaultTask() {
    @get:Internal
    abstract val rootDir: DirectoryProperty

    @TaskAction
    fun run() {
        val root = rootDir.get().asFile
        val modules = listOf("app", "core", "protocol", "mcp", "security", "data", "test-fixtures", "sandbox")
        val errors = mutableListOf<String>()
        modules.forEach { module ->
            val srcDir = File(root, "$module/src")
            if (!srcDir.exists()) {
                return@forEach
            }
            srcDir.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .forEach { file ->
                    val rel = file.relativeTo(root).path
                    val text = file.readText()
                    if (module != "sandbox") {
                        if (text.contains("com.dsh.android.sandbox.internal")) {
                            errors.add("$rel imports sandbox internal package")
                        }
                        if (text.contains("LinuxCompatEngine")) {
                            errors.add("$rel references LinuxCompatEngine")
                        }
                        if (text.contains("SandboxService")) {
                            errors.add("$rel references SandboxService directly")
                        }
                    }
                    if (file.path.contains("/src/main/")) {
                        listOf(
                            "Runtime.getRuntime().exec",
                            "ProcessBuilder(",
                            "DexClassLoader(",
                            "System.load("
                        ).forEach { token ->
                            if (text.contains(token)) {
                                errors.add("$rel contains forbidden api $token")
                            }
                        }
                    }
                }
        }
        logger.lifecycle("verifySandboxBoundary scanned modules: ${modules.size}")
        if (errors.isNotEmpty()) {
            throw GradleException("Sandbox boundary check failed:\n" + errors.joinToString("\n"))
        }
        logger.lifecycle("verifySandboxBoundary result: PASS")
    }
}
