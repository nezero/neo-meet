import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// The spectators' app (docs/live-results.md, phase 3): follow a live meet, its heats, results and scores,
// and the swimmers you care about. One Compose Multiplatform UI with a client for the live results format.
// Targets: JVM (tests, screenshots, a desktop preview), the browser (wasm), Android (the app is
// :androidApp) and iOS (the framework `Spectator` that iosApp/ wraps; linking it needs a Mac, but the
// Kotlin compiles anywhere, and `check` compiles it).
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Spectator"
            isStatic = true
        }
    }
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
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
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

// The iOS code can't be linked or run off a Mac, but it compiles anywhere: keep it compiling.
tasks.named("check") { dependsOn("compileKotlinIosSimulatorArm64", "compileTestKotlinIosSimulatorArm64") }

// `-Pscreenshots=<dir>` makes the Screenshots test write PNGs of the app at phone size into <dir>.
tasks.withType<Test>().configureEach {
    providers.gradleProperty("screenshots").orNull?.let { systemProperty("onemeet.screenshots", it) }
}

// A results server with the test meet, for trying the apps by hand and CI's iOS screenshots (DemoServer.kt).
tasks.register<JavaExec>("demoServer") {
    description = "Runs a results server on 127.0.0.1 with a sample meet (-Pport=8090, -PlinkFile=<file>)"
    group = "application"
    val test = kotlin.jvm().compilations.getByName("test")
    classpath = files(test.output.allOutputs, test.runtimeDependencyFiles)
    mainClass = "dev.onemeet.spectator.DemoServerKt"
    args(listOfNotNull(providers.gradleProperty("port").orNull ?: "8090", providers.gradleProperty("linkFile").orNull))
}

// A desktop window with the app, for trying it on a computer: ./gradlew :spectator:run (needs a display).
compose.desktop {
    application {
        mainClass = "dev.onemeet.spectator.PreviewKt"
    }
}

// -PiosSimulator=<device UDID or name>: run the iOS tests on that (already booted) simulator instead of Kotlin's
// default, which is a device of the newest runtime; tools/ios-check.sh passes the one it booted.
providers.gradleProperty("iosSimulator").orNull?.let { chosen ->
    tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
        device.set(chosen)
        standalone.set(false)
    }
}
