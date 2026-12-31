plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.protobuf) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

subprojects {
    apply(plugin = "io.gitlab.arturbosch.detekt")
    apply(plugin = "org.jlleitschuh.gradle.ktlint")

    configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        parallel = true
        source.setFrom(files("src/main/kotlin", "src/test/kotlin", "src/androidTest/kotlin"))
    }

    tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
        jvmTarget = "17"
        reports {
            html.required.set(false)
            xml.required.set(false)
            txt.required.set(false)
        }
    }

    tasks.withType<io.gitlab.arturbosch.detekt.DetektCreateBaselineTask>().configureEach {
        jvmTarget = "17"
    }
}

tasks.register<com.dsh.build.CheckNoCommentsTask>("checkNoComments") {
    rootDir.set(layout.projectDirectory.asFile)
}

tasks.register<com.dsh.build.VerifyCodeNotesTask>("verifyCodeNotes") {
    rootDir.set(layout.projectDirectory.asFile)
}

tasks.register<com.dsh.build.DumpCodeIndexTask>("dumpCodeIndex") {
    rootDir.set(layout.projectDirectory.asFile)
}

tasks.register<com.dsh.build.VerifySandboxBoundaryTask>("verifySandboxBoundary") {
    rootDir.set(layout.projectDirectory.asFile)
}

tasks.register<com.dsh.build.GenTokensTask>("genTokens") {
    tokensFile.set(layout.projectDirectory.file("design/tokens.json"))
    outputFile.set(layout.buildDirectory.file("generated/tokens/com/dsh/android/ui/theme/GeneratedTokens.kt"))
}
