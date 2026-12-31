package com.dsh.build

import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.com.intellij.openapi.Disposable
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import java.io.File

data class CodeEntry(
    val path: String,
    val fqName: String,
    val startLine: Int,
    val endLine: Int
)

object CodeIndex {
    fun collect(rootDir: File, moduleDirs: List<File>): List<CodeEntry> {
        val disposable: Disposable = Disposer.newDisposable()
        try {
            val configuration = CompilerConfiguration()
            val environment = KotlinCoreEnvironment.createForProduction(
                disposable,
                configuration,
                EnvironmentConfigFiles.JVM_CONFIG_FILES
            )
            val factory = KtPsiFactory(environment.project, false)
            val result = mutableListOf<CodeEntry>()
            for (dir in moduleDirs) {
                if (!dir.exists()) {
                    continue
                }
                dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                    val text = file.readText()
                    val ktFile: KtFile = factory.createFile(file.name, text)
                    val rel = file.relativeTo(rootDir).path
                    val packageName = ktFile.packageFqName.asString()
                    ktFile.accept(object : KtTreeVisitorVoid() {
                        override fun visitClassOrObject(classOrObject: KtClassOrObject) {
                            val name = classOrObject.name ?: return
                            val container = containerName(classOrObject)
                            val fq = listOf(packageName, container, name).filter { it.isNotEmpty() }.joinToString(".")
                            val range = rangeOf(text, classOrObject)
                            result.add(CodeEntry(rel, fq, range.first, range.second))
                            super.visitClassOrObject(classOrObject)
                        }

                        override fun visitNamedFunction(function: KtNamedFunction) {
                            val name = function.name ?: return
                            val parent = function.parent
                            val isTopLevel = parent is KtFile
                            val isMember = parent is org.jetbrains.kotlin.psi.KtClassBody
                            if (isTopLevel || isMember) {
                                val container = containerName(function)
                                val fq = if (isTopLevel) {
                                    listOf(packageName, name).filter { it.isNotEmpty() }.joinToString(".")
                                } else {
                                    listOf(packageName, container, name).filter { it.isNotEmpty() }.joinToString(".")
                                }
                                val range = rangeOf(text, function)
                                result.add(CodeEntry(rel, fq, range.first, range.second))
                            }
                            super.visitNamedFunction(function)
                        }
                    })
                }
            }
            return result
        } finally {
            Disposer.dispose(disposable)
        }
    }

    private fun containerName(element: PsiElement): String {
        val names = mutableListOf<String>()
        var parent = element.parent
        while (parent != null) {
            if (parent is KtClassOrObject) {
                val n = parent.name
                if (n != null) {
                    names.add(0, n)
                }
            }
            parent = parent.parent
        }
        return names.joinToString(".")
    }

    private fun rangeOf(text: String, element: PsiElement): Pair<Int, Int> {
        val range = element.textRange
        val start = text.substring(0, range.startOffset.coerceAtMost(text.length)).count { it == '\n' } + 1
        val endOffset = (range.endOffset - 1).coerceAtLeast(0).coerceAtMost(text.length)
        val end = text.substring(0, endOffset).count { it == '\n' } + 1
        return start to end
    }
}
