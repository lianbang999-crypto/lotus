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

rootProject.name = "Lotus"
include(":app")
// Generates the app's baseline profile on a device; never part of the app (docs/PERFORMANCE.md).
include(":baselineprofile")
