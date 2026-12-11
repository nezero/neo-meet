// The spectators' app for Android (docs/live-results.md, phase 3b): a thin shell around :spectator's
// shared UI. Needs the Android SDK (local.properties `sdk.dir`, or ANDROID_HOME).
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

/** 1.2.3 → 10203: Play needs a version code that only goes up. */
fun versionCodeOf(version: String): Int {
    val (major, minor, patch) = (version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 } + listOf(0, 0, 0)).take(3)
    return major * 10_000 + minor * 100 + patch
}

android {
    namespace = "dev.onemeet.spectator.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.onemeet.live"
        minSdk = 26
        targetSdk = 37
        val version = providers.gradleProperty("onemeet.version").get()
        versionName = version
        versionCode = versionCodeOf(version)
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    testOptions {
        // Robolectric runs the app's activity on the JVM, with its resources.
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("robolectric.logging", "stderr") }
    }

    lint {
        // Newer libraries appearing upstream isn't a build failure; versions are pinned on purpose.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "ObsoleteLintCustomCheck")
        warningsAsErrors = false
        abortOnError = true
    }
}

dependencies {
    implementation(projects.spectator)
    implementation(libs.androidx.activity.compose)
    implementation(libs.ktor.client.android)
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    // Scanning a meet's QR code: the camera (CameraX) and decoding (ZXing; no Google Play services needed).
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(projects.server) // a real results server for the app to follow
    testImplementation(libs.ktor.server.core)
    testImplementation(libs.ktor.server.cio)
}
