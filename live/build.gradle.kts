import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// The live results format: the documents One Meet publishes for phones and the web viewer. Shared by the
// desktop publisher, the results server and the apps (iOS too), so it has no dependency on the rest of One Meet.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvm()
    iosArm64()
    iosSimulatorArm64()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
