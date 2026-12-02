import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            implementation(projects.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.material3)
            implementation(libs.compose.material.icons)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        named("desktopMain") {
            dependencies {
                implementation(projects.data)
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.pdfbox) // heat sheets and psych sheets as PDF, and printing them
            }
        }
        named("desktopTest") {
            dependencies {
                implementation(libs.compose.ui.test)
            }
        }
    }
}

// `-Pscreenshots=<dir>` makes the Screenshots test write PNGs of the app (rendered headless) into <dir>.
tasks.withType<Test>().configureEach {
    providers.gradleProperty("screenshots").orNull?.let { systemProperty("neomeet.screenshots", it) }
}

// The user guide (built by :userguide) is bundled with the app so Help → User Guide works offline.
val userGuide = configurations.create("userGuide") {
    isCanBeConsumed = false
    isCanBeResolved = true
}
dependencies {
    add(userGuide.name, project(mapOf("path" to ":userguide", "configuration" to "userGuideSite")))
}
val appResourcesDir = layout.buildDirectory.dir("appResources")
val syncUserGuide = tasks.register<Sync>("syncUserGuide") {
    from(userGuide)
    into(appResourcesDir.map { it.dir("common/userguide") })
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(syncUserGuide) }

compose.desktop {
    application {
        mainClass = "dev.neomeet.app.MainKt"

        jvmArgs += listOf("-Xms64m", "-XX:+UseSerialGC", "-Xshare:auto")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Dmg, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "NeoMeet"
            packageVersion = providers.gradleProperty("neomeet.version").get()
            appResourcesRootDir.set(appResourcesDir)
            description = "Swim meet manager"
            vendor = "Neo Meet"

            // Bundle only the JDK modules we use, which keeps the installer small.
            // Re-run `./gradlew :composeApp:suggestRuntimeModules` after adding dependencies.
            // java.sql: SQLite JDBC driver. java.prefs: recent meets list.
            modules("java.instrument", "java.prefs", "java.sql", "jdk.unsupported")

            // Double-clicking a meet file opens it in Neo Meet.
            fileAssociation(
                mimeType = "application/x-neomeet",
                extension = "neomeet",
                description = "Neo Meet file",
            )

            windows {
                // Never change this: Windows uses it to upgrade an existing install in place.
                upgradeUuid = "5d5cdc5c-552b-4172-8d2b-d5d01c343739"
                perUserInstall = true // installs without admin rights (school/club laptops)
                menuGroup = "Neo Meet"
                shortcut = true
                dirChooser = true
            }
            macOS {
                bundleID = "dev.neomeet.app"
                appCategory = "public.app-category.sports"
            }
            linux {
                shortcut = true
                menuGroup = "Sports"
            }
        }
    }
}
