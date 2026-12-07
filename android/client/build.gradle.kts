import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Optional release key from local.properties (git-ignored); without one, release builds use the shared test key.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// One version for every app: the VERSION file at the repository root (tools/release.sh writes it). versionCode:
// major*1000000 + minor*10000 + patch*100 + 99 (a pre-release, 1.2.0-rc.3, takes its number in place of 99), but at
// most 1050099, 1.5.0's: every release from 1.5.0 on has that same versionCode, so any of them installs over any other,
// an older one too (Android refuses only a lower versionCode). The updaters compare version names (core Versions.kt).
val tetherVersion = rootProject.file("../VERSION").readText().trim()
val tetherVersionCode = Regex("""(\d+)\.(\d+)\.(\d+)(?:-[A-Za-z]+\.?(\d+)?)?""").matchEntire(tetherVersion)
    ?.destructured?.let { (ma, mi, pa, pre) ->
        ma.toInt() * 1_000_000 + mi.toInt() * 10_000 + pa.toInt() * 100 +
            (if (tetherVersion.contains('-')) (pre.toIntOrNull() ?: 0).coerceAtMost(98) else 99)
    }?.coerceAtMost(1_050_099) ?: error("VERSION must look like 1.2.3 or 1.2.3-rc.1, not '$tetherVersion'")

// The Android client: a second Android phone that does what the iPhone app does (calls, texts, contacts, recents,
// switches) with the Android phone that holds the SIMs. Talks protocol/PROTOCOL.md as a BLE central.
android {
    namespace = "app.tether.client"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.tether.client"
        minSdk = 29          // L2CAP connection-oriented channels (BluetoothDevice.createInsecureL2capChannel)
        targetSdk = 36
        versionCode = tetherVersionCode
        versionName = tetherVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Builds without the release key (CI, pull requests, any computer) are signed with one shared test key
        // (android/test-signing.keystore, public on purpose), not each machine's own random debug key, so every
        // test build installs over the previous one. Release builds with the key below are unaffected.
        getByName("debug") {
            storeFile = rootProject.file("test-signing.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        localProps.getProperty("tether.signing.storeFile")?.let { store ->
            create("own") {
                storeFile = file(store)
                storePassword = localProps.getProperty("tether.signing.storePassword")
                keyAlias = localProps.getProperty("tether.signing.keyAlias")
                keyPassword = localProps.getProperty("tether.signing.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("own") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true   // the screen tests (Robolectric) read the app's resources
    }
    lint { abortOnError = false }
    sourceSets["test"].resources.srcDir("../../protocol")
    sourceSets["androidTest"].assets.srcDir("../../protocol")
}

kotlin { jvmToolchain(17) }

apply(from = rootProject.file("gradle/robolectric.gradle.kts"))   // screen tests on the JVM

dependencies {
    implementation(project(":core")) { exclude(group = "org.json") }
    implementation("com.google.zxing:core:3.5.4")   // reading the pairing QR code
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    testImplementation("org.json:json:20260814")
}
