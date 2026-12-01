package dev.neomeet.userguide

import java.nio.file.Path
import kotlin.system.exitProcess

/** Usage: `<contentDir> <themeDir> <outDir> <version>`. Run via `./gradlew :userguide:buildUserGuide`. */
fun main(args: Array<String>) {
    require(args.size == 4) { "Usage: <contentDir> <themeDir> <outDir> <version>" }
    val (content, theme, out, version) = args
    try {
        val report = GuideGenerator(Path.of(content), Path.of(theme)).generate(Path.of(out), version)
        println("User guide: ${report.pages} pages, ${report.assets} images/assets → $out")
    } catch (e: GuideException) {
        System.err.println(e.message)
        exitProcess(1)
    }
}
