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
        val heekmaRepo = System.getenv("HAAFIDH_HEEKMA_REPO")
        if (!heekmaRepo.isNullOrBlank()) {
            maven { url = uri(heekmaRepo) }
            maven { url = uri("https://storage.googleapis.com/download.flutter.io") }
        }
        val carryoverRepo = System.getenv("HAAFIDH_CARRYOVER_REPO")
        if (!carryoverRepo.isNullOrBlank()) {
            maven { url = uri(carryoverRepo) }
            maven { url = uri("https://storage.googleapis.com/download.flutter.io") }
        }
        val phoneticRepo = System.getenv("HAAFIDH_PHONETIC_REPO")
        if (!phoneticRepo.isNullOrBlank()) {
            maven { url = uri(phoneticRepo) }
            maven { url = uri("https://storage.googleapis.com/download.flutter.io") }
        }
    }
}

rootProject.name = "QuranSafeguard"
include(":app")
include(":migration-fixture")
include(":hifz-core")
include(":safeguard-core")
include(":hifz-app")
