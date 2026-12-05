package dev.onemeet.userguide

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarkdownRendererTest {
    private val renderer = MarkdownRenderer()
    private fun render(md: String) = renderer.render("page.md", md)

    @Test fun titleComesFromFirstH1() {
        val page = render("# Meet *files*\n\ntext\n\n# Second")
        assertEquals("Meet files", page.title)
        assertEquals("page.html", page.output)
    }

    @Test fun missingTitleIsAnError() {
        val e = assertFailsWith<IllegalArgumentException> { render("## Not a title") }
        assertTrue("page.md" in e.message!!)
    }

    @Test fun headingsGetIdsAndAreCollected() {
        val page = render("# T\n\n## Opening a meet\n\n### Tips & tricks")
        assertEquals(
            listOf(PageHeading(1, "t", "T"), PageHeading(2, "opening-a-meet", "Opening a meet"), PageHeading(3, "tips--tricks", "Tips & tricks")),
            page.headings,
        )
    }

    @Test fun markdownLinksAreRewrittenToHtml() {
        val html = render("# T\n\n[a](other.md) [b](other.md#part) [c](#local) [d](images/x.png)").html
        assertTrue("href=\"other.html\"" in html)
        assertTrue("href=\"other.html#part\"" in html)
        assertTrue("href=\"#local\"" in html)
        assertTrue("href=\"images/x.png\"" in html)
    }

    @Test fun externalLinksOpenInNewTab() {
        val html = render("# T\n\n[site](https://example.com/a.md)").html
        assertTrue("href=\"https://example.com/a.md\"" in html, html)
        assertTrue("target=\"_blank\"" in html && "rel=\"noopener\"" in html)
    }

    @Test fun linksAreCollectedAsWritten() =
        assertEquals(listOf("a.md#x", "https://e.com", "img.png"), render("# T\n\n[a](a.md#x) <https://e.com> ![i](img.png)").links)

    @Test fun calloutsGetClasses() {
        val html = render("# T\n\n> **Tip:** do this\n\n> **Warning** careful\n\n> plain quote\n\n> **Bold** not a callout").html
        assertTrue("<blockquote class=\"callout callout-tip\">" in html)
        assertTrue("<blockquote class=\"callout callout-warning\">" in html)
        assertEquals(2, Regex("class=\"callout").findAll(html).count())
    }

    @Test fun tablesAreRendered() = assertTrue("<table>" in render("# T\n\n| a | b |\n|---|---|\n| 1 | 2 |").html)

    @Test fun inlineHtmlKbdIsKept() = assertTrue("<kbd>Ctrl</kbd>" in render("# T\n\nPress <kbd>Ctrl</kbd>").html)

    @Test fun plainTextIsCollapsedForSearch() {
        val text = render("# Title\n\n> **Note:** quoted\n\nSome   *text*\nover lines").text
        assertEquals("Title Note: quoted Some text over lines", text)
        assertFalse('«' in text)
    }

    @Test fun hrefRewriting() {
        assertEquals("a.html", MarkdownRenderer.rewriteHref("a.md"))
        assertEquals("dir/a.html#x", MarkdownRenderer.rewriteHref("dir/a.md#x"))
        assertEquals("#x", MarkdownRenderer.rewriteHref("#x"))
        assertEquals("a.pdf", MarkdownRenderer.rewriteHref("a.pdf"))
        assertTrue(MarkdownRenderer.isExternal("mailto:x@example.com"))
        assertFalse(MarkdownRenderer.isExternal("page.md"))
    }
}
