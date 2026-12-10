import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// The spectators' app (docs/live-results.md, phase 3): follow a live meet, its heats, results and scores,
// and the swimmers you care about. One Compose Multiplatform UI with a client for the live results format.
// Targets: JVM (tests, screenshots, a desktop preview), the browser (wasm) and Android (the app is
// :androidApp). iOS needs a Mac (phase 3b).
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    jvm()
    android {
        namespace = "dev.onemeet.spectator"
        compileSdk = 37
        minSdk = 26
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            commonWebpackConfig { outputFileName = "spectator.js" }
            testTask { enabled = false } // the tests run on the JVM; a browser test run needs Karma and a browser
        }
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.live)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.ktor.client.core)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.material3)
            implementation(libs.compose.material.icons)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.cio)
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.android)
            implementation(libs.androidx.activity.compose)
        }
        wasmJsMain.dependencies {
            implementation(libs.ktor.client.js)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.compose.ui.test)
            implementation(projects.server) // a real results server to follow
            implementation(libs.ktor.server.core)
            implementation(libs.ktor.server.cio)
        }
    }
}

// `-Pscreenshots=<dir>` makes the Screenshots test write PNGs of the app at phone size into <dir>.
tasks.withType<Test>().configureEach {
    providers.gradleProperty("screenshots").orNull?.let { systemProperty("onemeet.screenshots", it) }
}

// A desktop window with the app, for trying it on a computer: ./gradlew :spectator:run (needs a display).
compose.desktop {
    application {
        mainClass = "dev.onemeet.spectator.PreviewKt"
    }
}
