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
        // sherpa-onnx (k2-fsa, Apache-2.0) runs SenseVoice on the phone itself, so that one can
        // speak with no network (docs/VOICE-OFFLINE.md). It publishes no Maven artifact: its own
        // releases on GitHub are the only place its Android build comes from, and this names one
        // version of one file there. Gradle keeps it in its cache like any other dependency.
        ivy("https://github.com/k2-fsa/sherpa-onnx/releases/download") {
            name = "sherpa-onnx releases"
            patternLayout { artifact("v[revision]/[artifact]-[revision].[ext]") }
            metadataSources { artifact() }
            content { includeGroup("com.k2fsa.sherpa.onnx") }
        }
    }
}

rootProject.name = "Lotus"
include(":app")
// Generates the app's baseline profile on a device; never part of the app (docs/PERFORMANCE.md).
include(":baselineprofile")
