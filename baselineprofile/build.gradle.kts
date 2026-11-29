// Generates the app's baseline profile: the code a phone runs as the app starts and as each tab first opens, written
// down so that it is compiled ahead instead of interpreted on the way (docs/PERFORMANCE.md). Run by hand on a throwaway
// emulator, never on one holding beta data:
//   ANDROID_SERIAL=<emulator> ./gradlew :app:generateSiteReleaseBaselineProfile
// The result lands in app/src/main/generated/baselineProfiles and is committed; nothing here goes into the app.
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "org.foyue.lotus.baselineprofile"
    compileSdk = 37

    defaultConfig {
        // What BaselineProfileRule needs; the app itself still runs from 26.
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"

    // The app's two builds (docs/PLAY.md), so each has its own profile task.
    flavorDimensions += "store"
    productFlavors {
        create("site") { dimension = "store" }
        create("play") { dimension = "store" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

baselineProfile {
    // The emulator named by ANDROID_SERIAL, not a device Gradle would make.
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro)
}
