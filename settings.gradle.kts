pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "dsh-android"

include(":app")
include(":core")
include(":protocol")
include(":mcp")
include(":security")
include(":data")
include(":sandbox")
include(":test-fixtures")
include(":ui")
