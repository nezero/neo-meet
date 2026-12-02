plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            api(projects.core)
            api(libs.kotlinx.coroutines.core) // MeetRepository.revision is a StateFlow
            implementation(libs.kotlinx.serialization.json)
        }
        jvmMain.dependencies {
            implementation(libs.sqldelight.sqlite.driver)
            implementation(libs.sqlite.jdbc)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

sqldelight {
    databases {
        create("MeetDb") {
            packageName.set("dev.neomeet.data.db")
            dialect(libs.sqldelight.dialect)
            // Committed snapshots of every released schema version; migrations (.sqm) are verified against them.
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
            verifyMigrations.set(true)
        }
    }
}

// Debugging aid: inspect, verify and rebuild a meet file from its change history.
//   ./gradlew :data:meetHistory --args="log /path/to/meet.neomeet"
tasks.register<JavaExec>("meetHistory") {
    group = "neo meet"
    description = "Inspect a meet file's change history (log, record, show, verify, restore). Use absolute paths."
    val main = kotlin.jvm().compilations.getByName("main")
    classpath = files(main.output.allOutputs, main.runtimeDependencyFiles)
    mainClass.set("dev.neomeet.data.tools.MeetHistoryToolKt")
}
