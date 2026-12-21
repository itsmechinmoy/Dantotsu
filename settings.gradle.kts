@file:Suppress("UnstableApiUsage")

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
        maven("https://jitpack.io")
        // 1DM SDK (google flavor only): https://www.apps2sd.info/idm/sdk_help.html
        maven("https://www.apps2sd.info/idm/sdk/maven") {
            content { includeGroup("info.apps2sd.idm") }
        }
    }
}

rootProject.name = "Dantotsu"
include(":app")