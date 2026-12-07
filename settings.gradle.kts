pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // MuPDF for Android (com.artifex.mupdf:fitz), the engine the desktop ShenzhenPDF uses.
        maven("https://maven.ghostscript.com") { content { includeGroup("com.artifex.mupdf") } }
        // Boox (Onyx) pen SDK, for fast ink on e-ink tablets.
        maven("https://repo.boox.com/repository/maven-public/") { content { includeGroupByRegex("com\\.onyx.*") } }
    }
}

rootProject.name = "shenzhenpdf-mobile"

include(":core", ":app", ":pdf", ":markdown", ":annotate", ":review", ":friends", ":friends-core", ":agents", ":updates")
