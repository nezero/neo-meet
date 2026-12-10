// The live results server (docs/live-results.md, phase 2): One Meet uploads a meet's documents, phones and
// browsers read them. A small JVM service keeping documents in a SQLite file or S3-compatible object storage.
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

dependencies {
    implementation(projects.live)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.sqlite.jdbc)
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.core)
}

application {
    mainClass.set("dev.onemeet.server.MainKt")
    applicationName = "onemeet-server"
}

tasks.test {
    useJUnitPlatform()
}
