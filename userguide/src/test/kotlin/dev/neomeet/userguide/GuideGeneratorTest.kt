package dev.neomeet.userguide

import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalPathApi::class)
class GuideGeneratorTest {
    private val root: Path = createTempDirectory("guide-test")
    private val content = root.resolve("content").createDirectories()
    private val theme = root.resolve("theme").createDirectories()
    private val out = root.resolve("out")

    init {
        theme.resolve("page.html").writeText("<title>{{title}}</title>{{nav}}|{{toc}}|{{content}}|{{pager}}|v{{version}}")
        theme.resolve("guide.css").writeText("body{}")
        theme.resolve("guide.js").writeText("// js")
    }

    @AfterTest fun cleanUp() = root.deleteRecursively()

    private fun page(name: String, md: String) = content.resolve(name).writeText(md)
    private fun nav(text: String) = content.resolve("nav.txt").writeText(text)
    private fun generate() = GuideGenerator(content, theme).generate(out, "1.2.3")
    private fun problems(): List<String> = assertFailsWith<GuideException> { generate() }.problems

    private fun validSite() {
        nav("# Start\nindex.md | Welcome\nfiles.md\n# Ref\nfaq.md")
        page("index.md", "# Home\n\nSee [files](files.md#copying).")
        page("files.md", "# Meet files\n\n## Opening\n\ntext\n\n## Copying\n\n![shot](images/shot.png)")
        page("faq.md", "# FAQ\n\nBack to [top](#faq).")
        content.resolve("images").createDirectories().resolve("shot.png").writeBytes(byteArrayOf(1, 2, 3))
    }

    @Test fun buildsEveryPageAndAsset() {
        validSite()
        assertEquals(GuideReport(pages = 3, assets = 1), generate())
        listOf("index.html", "files.html", "faq.html", "assets/guide.css", "assets/guide.js", "assets/search-index.js", "images/shot.png")
            .forEach { assertTrue(out.resolve(it).exists(), it) }
        assertFalse(out.resolve("nav.txt").exists())
        assertFalse(out.resolve("index.md").exists())
    }

    @Test fun pageUsesTemplateNavTocPagerAndVersion() {
        validSite()
        generate()
        val html = out.resolve("files.html").readText()
        assertTrue(html.startsWith("<title>Meet files</title>"))
        assertTrue("<a href=\"files.html\" class=\"active\" aria-current=\"page\">Meet files</a>" in html)
        assertTrue("<a href=\"index.html\">Welcome</a>" in html, "nav label override")
        assertTrue("<h2>Start</h2>" in html && "<h2>Ref</h2>" in html)
        assertTrue("<a href=\"#opening\">Opening</a>" in html, "table of contents")
        assertTrue("class=\"prev\" href=\"index.html\"" in html && "class=\"next\" href=\"faq.html\"" in html)
        assertTrue(html.endsWith("|v1.2.3"))
    }

    @Test fun firstAndLastPagesHaveOneSidedPager() {
        validSite()
        generate()
        assertFalse("class=\"prev\"" in out.resolve("index.html").readText())
        assertFalse("class=\"next\"" in out.resolve("faq.html").readText())
    }

    @Test fun tocOnlyWithTwoOrMoreSections() {
        validSite()
        generate()
        assertFalse("On this page" in out.resolve("faq.html").readText())
        assertTrue("On this page" in out.resolve("files.html").readText())
    }

    @Test fun searchIndexListsPagesWithHeadings() {
        validSite()
        generate()
        val js = out.resolve("assets/search-index.js").readText()
        assertTrue(js.startsWith("window.NEO_GUIDE_INDEX = ["))
        assertTrue("\"url\":\"files.html\"" in js && "{\"id\":\"copying\",\"text\":\"Copying\"}" in js)
    }

    @Test fun rebuildRemovesStaleFiles() {
        validSite()
        generate()
        out.resolve("stale.html").writeText("old")
        generate()
        assertFalse(out.resolve("stale.html").exists())
    }

    @Test fun reportsAllProblemsTogether() {
        nav("# S\nindex.md\nmissing.md\nindex.md")
        page("index.md", "# Home\n\n[a](nowhere.md) [b](#nope) [c](other.html) ![d](images/none.png)")
        page("orphan.md", "# Orphan")
        val p = problems()
        listOf(
            "index.md is listed more than once",
            "nav.txt lists missing.md but the file does not exist",
            "orphan.md is not listed in nav.txt",
            "'nowhere.md' points to a page that does not exist",
            "'#nope' points to a heading that does not exist",
            "'other.html' should point to the .md file",
            "'images/none.png' does not exist",
        ).forEach { expected -> assertTrue(p.any { expected in it }, "missing '$expected' in $p") }
        assertFalse(out.exists(), "nothing is written when there are problems")
    }

    @Test fun brokenAnchorOnAnotherPage() {
        nav("# S\nindex.md\nb.md")
        page("index.md", "# Home\n\n[x](b.md#missing)")
        page("b.md", "# B")
        assertTrue(problems().single().contains("does not exist in b.md"))
    }

    @Test fun indexMustComeFirst() {
        nav("# S\nb.md\nindex.md")
        page("index.md", "# Home")
        page("b.md", "# B")
        assertTrue(problems().any { "must be index.md" in it })
    }

    @Test fun pageWithoutTitle() {
        nav("# S\nindex.md")
        page("index.md", "no heading")
        assertTrue(problems().single().contains("has no '# Title'"))
    }

    @Test fun missingNav() {
        page("index.md", "# Home")
        assertTrue(problems().single().contains("Missing nav.txt"))
    }

    @Test fun fillReplacesPlaceholdersOnce() {
        assertEquals("a {{x}} b", GuideGenerator.fill("a {{v}} b", mapOf("v" to "{{x}}")))
        assertFailsWith<IllegalArgumentException> { GuideGenerator.fill("{{unknown}}", emptyMap()) }
    }

    @Test fun jsonEscaping() {
        assertEquals("\"a\\\"b\\\\c\\nd\\u003c/script>\\u2028\"", GuideGenerator.json("a\"b\\c\nd</script>\u2028"))
        assertEquals("\"\\u0001\"", GuideGenerator.json("\u0001"))
    }

    @Test fun htmlEscaping() = assertEquals("&lt;a href=&quot;x&quot;&gt;&amp;", GuideGenerator.escapeHtml("<a href=\"x\">&"))
}

/** Builds the real guide in userguide/content, so broken links fail `test` as well as `buildUserGuide`. */
@OptIn(ExperimentalPathApi::class)
class RealGuideTest {
    @Test fun realGuideBuilds() {
        val out = createTempDirectory("real-guide")
        try {
            val report = GuideGenerator(Path.of("content"), Path.of("theme")).generate(out, "test")
            assertTrue(report.pages >= 5)
            assertTrue(out.resolve("index.html").readText().contains("Welcome"))
        } finally {
            out.deleteRecursively()
        }
    }
}
