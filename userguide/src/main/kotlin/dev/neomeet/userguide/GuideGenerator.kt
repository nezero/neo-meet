package dev.neomeet.userguide

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.walk
import kotlin.io.path.writeText

/** Every problem found while building, reported together so they can all be fixed in one go. */
class GuideException(val problems: List<String>) :
    Exception("The user guide has ${problems.size} problem(s):\n" + problems.joinToString("\n") { "  - $it" })

data class GuideReport(val pages: Int, val assets: Int)

/**
 * Builds the static user guide site.
 *
 * Input: `contentDir` with `nav.txt`, Markdown pages and any images; `themeDir` with `page.html`,
 * `guide.css` and `guide.js`. The output is plain relative-linked HTML that works from a web server
 * or straight from disk (file://), which is how the desktop app opens it offline.
 */
@OptIn(ExperimentalPathApi::class)
class GuideGenerator(private val contentDir: Path, private val themeDir: Path) {
    private val renderer = MarkdownRenderer()

    fun generate(outDir: Path, version: String): GuideReport {
        val problems = mutableListOf<String>()
        val navFile = contentDir.resolve(NAV_FILE)
        if (!navFile.exists()) throw GuideException(listOf("Missing ${navFile.name}"))
        val sections = try {
            Navigation.parse(navFile.readText())
        } catch (e: IllegalArgumentException) {
            throw GuideException(listOf(e.message ?: "Invalid nav.txt"))
        }
        val order = sections.flatMap { it.pages }

        order.groupBy { it }.filter { it.value.size > 1 }.keys.forEach { problems += "$it is listed more than once in nav.txt" }
        order.filterNot { contentDir.resolve(it).exists() }.forEach { problems += "nav.txt lists $it but the file does not exist" }
        val markdownFiles = contentFiles().filter { it.extension == "md" }.map { it.relativeTo(contentDir).invariantSeparatorsPathString }
        (markdownFiles - order.toSet()).forEach { problems += "$it is not listed in nav.txt" }
        if (order.firstOrNull() != INDEX) problems += "The first page in nav.txt must be $INDEX"

        val pages = order.distinct().filter { contentDir.resolve(it).exists() }.mapNotNull { source ->
            try {
                renderer.render(source, contentDir.resolve(source).readText())
            } catch (e: IllegalArgumentException) {
                problems += e.message ?: "$source could not be rendered"
                null
            }
        }
        val bySource = pages.associateBy { it.source }
        pages.forEach { page -> checkLinks(page, bySource, problems) }
        if (problems.isNotEmpty()) throw GuideException(problems)

        val template = themeDir.resolve("page.html").readText()
        if (outDir.exists()) outDir.deleteRecursively()
        outDir.resolve("assets").createDirectories()

        pages.forEachIndexed { i, page ->
            val html = fill(
                template,
                mapOf(
                    "title" to escapeHtml(page.title),
                    "nav" to navHtml(sections, bySource, page),
                    "toc" to tocHtml(page),
                    "content" to page.html,
                    "pager" to pagerHtml(pages.getOrNull(i - 1), pages.getOrNull(i + 1)),
                    "version" to escapeHtml(version),
                ),
            )
            outDir.resolve(page.output).writeText(html)
        }
        outDir.resolve("assets/search-index.js").writeText(searchIndexJs(pages))
        listOf("guide.css", "guide.js").forEach { Files.copy(themeDir.resolve(it), outDir.resolve("assets/$it")) }

        val assets = contentFiles().filter { it.extension != "md" && it.name != NAV_FILE }
        assets.forEach { file ->
            val target = outDir.resolve(file.relativeTo(contentDir).invariantSeparatorsPathString)
            target.parent.createDirectories()
            Files.copy(file, target)
        }
        return GuideReport(pages.size, assets.size)
    }

    private fun contentFiles(): List<Path> = contentDir.walk().filter { it.isRegularFile() }.sorted().toList()

    private fun checkLinks(page: RenderedPage, bySource: Map<String, RenderedPage>, problems: MutableList<String>) {
        for (link in page.links) {
            if (MarkdownRenderer.isExternal(link)) continue
            val path = link.substringBefore('#')
            val anchor = link.substringAfter('#', "")
            when {
                path.isEmpty() -> if (page.headings.none { it.id == anchor }) {
                    problems += "${page.source}: link '$link' points to a heading that does not exist"
                }
                path.endsWith(".html") -> problems += "${page.source}: link '$link' should point to the .md file"
                path.endsWith(".md") -> {
                    val target = bySource[path]
                    when {
                        target == null -> problems += "${page.source}: link '$link' points to a page that does not exist"
                        anchor.isNotEmpty() && target.headings.none { it.id == anchor } ->
                            problems += "${page.source}: link '$link' points to a heading that does not exist in $path"
                    }
                }
                !contentDir.resolve(path).exists() -> problems += "${page.source}: '$link' does not exist"
            }
        }
    }

    private fun navHtml(sections: List<NavSection>, pages: Map<String, RenderedPage>, current: RenderedPage) = buildString {
        append("<nav aria-label=\"User guide\">")
        for (section in sections) {
            append("<div class=\"nav-section\"><h2>").append(escapeHtml(section.title)).append("</h2><ul>")
            for (item in section.items) {
                val page = pages.getValue(item.file)
                val active = page == current
                append("<li><a href=\"").append(page.output).append('"')
                if (active) append(" class=\"active\" aria-current=\"page\"")
                append('>').append(escapeHtml(item.label ?: page.title)).append("</a></li>")
            }
            append("</ul></div>")
        }
        append("</nav>")
    }

    private fun tocHtml(page: RenderedPage): String {
        val h2 = page.headings.filter { it.level == 2 }
        if (h2.size < 2) return ""
        return buildString {
            append("<nav aria-label=\"On this page\"><h2>On this page</h2><ul>")
            h2.forEach { append("<li><a href=\"#").append(it.id).append("\">").append(escapeHtml(it.text)).append("</a></li>") }
            append("</ul></nav>")
        }
    }

    private fun pagerHtml(previous: RenderedPage?, next: RenderedPage?) = buildString {
        previous?.let { append("<a class=\"prev\" href=\"${it.output}\"><span>Previous</span>${escapeHtml(it.title)}</a>") }
        next?.let { append("<a class=\"next\" href=\"${it.output}\"><span>Next</span>${escapeHtml(it.title)}</a>") }
    }

    companion object {
        const val NAV_FILE = "nav.txt"
        const val INDEX = "index.md"

        private val PLACEHOLDER = Regex("""\{\{(\w+)}}""")

        /** Replaces `{{name}}` placeholders in a single pass; inserted values are not re-scanned. */
        fun fill(template: String, values: Map<String, String>): String =
            PLACEHOLDER.replace(template) { m ->
                values[m.groupValues[1]] ?: throw IllegalArgumentException("Template uses unknown placeholder {{${m.groupValues[1]}}}")
            }

        fun escapeHtml(text: String): String =
            text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

        /** Loaded with a <script> tag (not fetch) so search also works when the guide is opened from disk. */
        fun searchIndexJs(pages: List<RenderedPage>): String = buildString {
            append("window.NEO_GUIDE_INDEX = [\n")
            pages.forEachIndexed { i, page ->
                append("{\"url\":").append(json(page.output))
                append(",\"title\":").append(json(page.title))
                append(",\"headings\":[")
                page.headings.filter { it.level in 2..3 }.forEachIndexed { j, h ->
                    if (j > 0) append(',')
                    append("{\"id\":").append(json(h.id)).append(",\"text\":").append(json(h.text)).append('}')
                }
                append("],\"text\":").append(json(page.text)).append('}')
                if (i < pages.lastIndex) append(',')
                append('\n')
            }
            append("];\n")
        }

        fun json(value: String): String = buildString {
            append('"')
            for (c in value) {
                when {
                    c == '"' -> append("\\\"")
                    c == '\\' -> append("\\\\")
                    c == '\n' -> append("\\n")
                    c == '\r' -> append("\\r")
                    c == '\t' -> append("\\t")
                    c == '<' -> append("\\u003c")
                    c < ' ' || c == ' ' || c == ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                    else -> append(c)
                }
            }
            append('"')
        }
    }
}
