rootProject.name = "one-meet"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":core")
include(":live")
include(":data")
include(":composeApp")
include(":userguide")
include(":server")
include(":spectator")
include(":androidApp")
