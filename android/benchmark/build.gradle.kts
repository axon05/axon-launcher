// Macrobenchmarks and the Baseline Profile generator. They run on a connected TV over ADB:
//   ./gradlew :app:generateBaselineProfile                     writes app/src/release/generated/baselineProfiles
//   ./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest  start and frame timings
// See docs/DEVELOPERS.md, "Benchmarks and Baseline Profile".
plugins {
    id("com.android.test")
    id("androidx.baselineprofile")
}

android {
    namespace = "app.axon.launcher.benchmark"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    targetProjectPath = ":app"
    compileOptions {
        JavaVersion.VERSION_17.let { sourceCompatibility = it; targetCompatibility = it }
    }
}

baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation("androidx.test.ext:junit:1.3.0")
    implementation("androidx.test.uiautomator:uiautomator:2.3.0")
    implementation("androidx.benchmark:benchmark-macro-junit4:1.5.0")
}
