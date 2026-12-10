import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "org.foyue.lotus"
    compileSdk = 37

    defaultConfig {
        applicationId = "org.foyue.lotus"
        minSdk = 26
        targetSdk = 36
        versionCode = 24
        versionName = "0.3.11"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SERVICE_URL", "\"https://lotus-api.foyue.org/v1\"")

        // The one native library in the app is sherpa-onnx, which makes a recording into words on the
        // phone itself (docs/VOICE-OFFLINE.md). An APK that carries native code installs only where one
        // of its builds fits, so the three that phones and emulators actually are stay in: 64-bit ARM,
        // 32-bit ARM (older phones, which must go on being able to install the APK they already have)
        // and 64-bit Intel (the emulator on an Intel Mac or a PC). 32-bit Intel is left out: no phone is
        // one.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    // The release key lives outside the repo (../keys/keystore.properties beside the project, or
    // LOTUS_KEYSTORE naming another file). Every update must be signed with it, or phones refuse it:
    // keep a copy somewhere safe.
    val keystoreFile = File(System.getenv("LOTUS_KEYSTORE") ?: "${rootDir.parentFile}/keys/keystore.properties")
    val keystore = keystoreFile.takeIf { it.isFile }?.let { f -> Properties().apply { f.reader(Charsets.UTF_8).use(::load) } }
    signingConfigs {
        if (keystore != null) create("release") {
            // A store file named without a folder sits beside the properties file.
            storeFile = keystoreFile.resolveSibling(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }

    // Two ways the same app is given out (docs/PLAY.md): the APK on lotus.foyue.org, which updates itself and is paid
    // for on Waffo's page, and Google Play's, which Play updates and whose credits are bought through Play's billing.
    // One application id, one run of version codes and one key, so a phone can move from one to the other and keep
    // everything. What only one of them holds lives in src/site or src/play.
    flavorDimensions += "store"
    productFlavors {
        create("site") {
            dimension = "store"
            // What Android Studio builds and runs unless told otherwise, as the site's APK is the one most phones have.
            isDefault = true
            buildConfigField("String", "STORE", "\"site\"")
        }
        create("play") {
            dimension = "store"
            buildConfigField("String", "STORE", "\"play\"")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
            // A debug build may talk to the service run on this machine (`wrangler dev`, reached through
            // `adb reverse`): ./gradlew -PlotusService=http://localhost:8787/v1 … Release builds never can.
            providers.gradleProperty("lotusService").orNull?.let { buildConfigField("String", "SERVICE_URL", "\"$it\"") }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Google Play's bundle carries all three interfaces in every install. 設定 › 顯示 › 語言 changes the
    // language while the app runs (docs/LANGUAGE.md), and a language split would leave the resources it
    // asks for undownloaded. There are three of them and they are small.
    bundle {
        language {
            enableSplit = false
        }
    }

    // What a clean lint run is worth. Anything that can crash the app, lose what the user wrote or
    // leave a door open fails the build (`./gradlew :app:lintDebug`, and CI on every push); matters of
    // style stay warnings, to be read rather than obeyed. A finding kept on purpose is suppressed where
    // it is written, with the reason beside it, never silenced here.
    lint {
        abortOnError = true
        // So the log of a failed run says what it found, without opening the HTML.
        textReport = true
        // Raised from warning: each of these is a crash, a loss or a way in, not a matter of taste.
        error += setOf(
            // An API above minSdk: the kind that crashed the journal on Android 8 to 13 for weeks.
            "NewApi", "InlinedApi",
            // A broadcast acted on without looking at what it is; a cursor or a recorder left open.
            "UnsafeProtectedBroadcastReceiver", "Recycle",
            // SQL built out of objects, and an indentation that does not say what the code does.
            "SQLiteString", "SuspiciousIndentation",
            // Compose state that does not survive, or work started again on every frame.
            "UnrememberedMutableState", "CoroutineCreationDuringComposition",
            "StateFlowValueCalledInComposition", "ProduceStateDoesNotAssignValue",
        )
    }

    packaging {
        jniLibs {
            // The APK on lotus.foyue.org is downloaded over mobile data and updates itself, so what
            // counts there is how big the download is: compressed in the APK, sherpa-onnx's library is
            // about a third of what it is unpacked. The phone unpacks it once when the app is
            // installed, so it costs that much disk instead.
            useLegacyPackaging = true
        }
    }

    testOptions {
        // android.util.Log and friends return defaults in JVM tests instead of throwing.
        unitTests.isReturnDefaultValues = true
    }

    sourceSets {
        // Room schema history doubles as migration-test input.
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
        // The sealing's vectors, shared with the browser's reference (sync/seal.ts), read by SealTest.
        getByName("test").resources.directories.add("$rootDir/sync/vectors")
    }
}

// The code a phone runs as the app starts and as each tab first opens, compiled ahead from the profile :baselineprofile
// wrote (docs/PERFORMANCE.md); profileinstaller puts it in place on a phone the APK was sideloaded to, and Play does
// for its own. Made by hand on an emulator, never during a build, and kept in src/main/generated/baselineProfiles for
// both builds alike.
baselineProfile {
    automaticGenerationDuringBuild = false
    saveInSrc = true
    mergeIntoMain = true
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.profileinstaller)
    "baselineProfile"(project(":baselineprofile"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.datasource)
    implementation(libs.media3.database)
    "playImplementation"(libs.play.billing)
    // Makes a recording into words on the phone, with no network (docs/VOICE-OFFLINE.md). The model it
    // runs is not in the APK: it is the download pack 設定 offers.
    // Its releases hold the .aar itself, with no metadata beside it, so the file is named here.
    implementation(libs.sherpa.onnx) { artifact { name = "sherpa-onnx-static-link-onnxruntime"; type = "aar"; extension = "aar" } }

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
