// This repository built on its own (a plugin maker's checkout, JitPack). Inside an Axtra MP
// checkout it is the `network/` submodule instead, and Axtra's settings include its modules.
pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "axtra-network"
// Not build.gradle.kts: inside Axtra this folder is the project `:network`, which must stay empty.
rootProject.buildFileName = "sdk.gradle.kts"

include(":contract", ":sample")
