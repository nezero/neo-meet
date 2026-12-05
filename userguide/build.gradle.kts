plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    implementation(libs.commonmark)
    implementation(libs.commonmark.tables)
    implementation(libs.commonmark.heading.anchor)
    testImplementation(libs.kotlin.test)
}

tasks.test {
    useJUnitPlatform()
}

val siteDir = layout.buildDirectory.dir("site")

val buildUserGuide = tasks.register<JavaExec>("buildUserGuide") {
    group = "documentation"
    description = "Builds the HTML user guide into build/site (fails on broken links)."
    val content = layout.projectDirectory.dir("content")
    val theme = layout.projectDirectory.dir("theme")
    val version = providers.gradleProperty("onemeet.version")
    inputs.dir(content)
    inputs.dir(theme)
    inputs.property("version", version)
    outputs.dir(siteDir)
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("dev.onemeet.userguide.MainKt")
    args(content.asFile.path, theme.asFile.path, siteDir.get().asFile.path, version.get())
}

tasks.check {
    dependsOn(buildUserGuide)
}

// Lets :composeApp bundle the built site into the installer.
configurations.consumable("userGuideSite")
artifacts {
    add("userGuideSite", siteDir) { builtBy(buildUserGuide) }
}
