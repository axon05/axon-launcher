import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("androidx.baselineprofile")
}

// A release key is optional and never part of the repository. When ~/.config/axon-launcher/signing.properties
// exists (storeFile, storePassword, keyAlias, keyPassword), release builds are signed with it; otherwise with
// the debug key.
val releaseKey: Map<String, String> = File(System.getProperty("user.home"), ".config/axon-launcher/signing.properties")
    .takeIf { it.isFile }
    ?.let { file -> Properties().also { props -> file.reader().use(props::load) } }
    ?.let { props -> props.stringPropertyNames().associateWith { props.getProperty(it) } }
    .orEmpty()

android {
    namespace = "app.axon.launcher"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.axon.launcher"
        // Override for older devices, e.g. Fire TV Stick Lite (Fire OS 7, API 28): ./gradlew -PminSdk=28 assembleRelease
        minSdk = (findProperty("minSdk") as String?)?.toInt() ?: 28
        targetSdk = 36
        versionCode = 43
        versionName = "1.1.10"
        ndk {
            // Google TV Streamer (mt8696, armeabi-v7a) + 64-bit Google TV / emulator.
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64")
        }
    }

    signingConfigs {
        if (releaseKey.isNotEmpty()) register("axon") {
            storeFile = file(releaseKey.getValue("storeFile"))
            storePassword = releaseKey["storePassword"]
            keyAlias = releaseKey["keyAlias"]
            keyPassword = releaseKey["keyPassword"]
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("axon") ?: signingConfigs.getByName("debug")
        }
    }

    packaging { jniLibs.useLegacyPackaging = true }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        JavaVersion.VERSION_17.let { sourceCompatibility = it; targetCompatibility = it }
    }
    // Android calls in unit tests return defaults instead of throwing.
    testOptions.unitTests.isReturnDefaultValues = true
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.graphics:graphics-shapes:1.0.1") // Material 3 Expressive shapes and morphs
    implementation("androidx.activity:activity-compose:1.10.1")

    // Reads Google TV's account slice (profile name and picture) with the person's consent.
    implementation("androidx.slice:slice-view:1.1.0-alpha02")
    implementation("androidx.slice:slice-core:1.1.0-alpha02")
    implementation("androidx.core:core-ktx:1.19.1")
    // Installs the Baseline Profile (app/src/release/generated/baselineProfiles) on sideloaded installs too.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    baselineProfile(project(":benchmark"))

    // org.json is part of Android; the JVM tests need a real copy of it.
    testImplementation("org.json:json:20250517")
    testImplementation("junit:junit:4.13.2")
}
