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
