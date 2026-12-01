package dev.neomeet.userguide

import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.heading.anchor.HeadingAnchorExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.BlockQuote
import org.commonmark.node.Code
import org.commonmark.node.Heading
import org.commonmark.node.Image
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.Paragraph
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.AttributeProvider
import org.commonmark.renderer.html.HtmlRenderer
import org.commonmark.renderer.text.TextContentRenderer

data class PageHeading(val level: Int, val id: String, val text: String)

data class RenderedPage(
    /** Markdown file name, e.g. `meet-files.md`. */
    val source: String,
    /** Output file name, e.g. `meet-files.html`. */
    val output: String,
    val title: String,
    val html: String,
    val headings: List<PageHeading>,
    /** Plain text, for the search index. */
    val text: String,
    /** Every link and image destination as written in the Markdown. */
    val links: List<String>,
)

/**
 * Markdown → HTML for guide pages. Adds GitHub-style tables and heading ids, rewrites `page.md`
 * links to `page.html`, opens external links in a new tab, and turns block quotes that start with
 * **Tip**, **Note**, **Warning** or **Important** into styled callouts.
 */
class MarkdownRenderer {
    private val extensions = listOf(TablesExtension.create(), HeadingAnchorExtension.create())
    private val parser = Parser.builder().extensions(extensions).build()
    private val htmlRenderer = HtmlRenderer.builder()
        .extensions(extensions)
        .attributeProviderFactory { GuideAttributes }
        .build()
    private val textRenderer = TextContentRenderer.builder().build()

    fun render(source: String, markdown: String): RenderedPage {
        val document = parser.parse(markdown)
        val links = mutableListOf<String>()
        var title: String? = null
        document.accept(object : AbstractVisitor() {
            override fun visit(link: Link) {
                links += link.destination
                visitChildren(link)
            }

            override fun visit(image: Image) {
                links += image.destination
                visitChildren(image)
            }

            override fun visit(heading: Heading) {
                if (heading.level == 1 && title == null) title = plainText(heading)
                visitChildren(heading)
            }
        })
        val html = htmlRenderer.render(document)
        return RenderedPage(
            source = source,
            output = outputName(source),
            title = title ?: throw IllegalArgumentException("$source has no '# Title' heading"),
            html = html,
            headings = HEADING.findAll(html).map { m ->
                PageHeading(m.groupValues[1].toInt(), m.groupValues[2], unescapeHtml(stripTags(m.groupValues[3])))
            }.toList(),
            text = textRenderer.render(document).replace(Regex("[«»]"), "").replace(Regex("\\s+"), " ").trim(),
            links = links,
        )
    }

    private object GuideAttributes : AttributeProvider {
        override fun setAttributes(node: Node, tagName: String, attributes: MutableMap<String, String>) {
            when (node) {
                is Link -> attributes["href"]?.let { href ->
                    if (isExternal(href)) {
                        attributes["target"] = "_blank"
                        attributes["rel"] = "noopener"
                    } else {
                        attributes["href"] = rewriteHref(href)
                    }
                }
                is BlockQuote -> calloutKind(node)?.let { attributes["class"] = "callout callout-$it" }
            }
        }
    }

    companion object {
        private val HEADING = Regex("""<h([1-6]) id="([^"]*)">(.*?)</h\1>""", RegexOption.DOT_MATCHES_ALL)
        private val CALLOUTS = setOf("tip", "note", "warning", "important")

        fun outputName(source: String): String = source.removeSuffix(".md") + ".html"

        fun isExternal(href: String): Boolean = "://" in href || href.startsWith("mailto:")

        /** `page.md#part` → `page.html#part`; anchors and other files are left alone. */
        fun rewriteHref(href: String): String {
            val path = href.substringBefore('#')
            val anchor = href.substring(path.length)
            return if (path.endsWith(".md")) outputName(path) + anchor else href
        }

        internal fun calloutKind(quote: BlockQuote): String? {
            val strong = (quote.firstChild as? Paragraph)?.firstChild as? StrongEmphasis ?: return null
            val word = plainText(strong).trim().removeSuffix(":").lowercase()
            return word.takeIf { it in CALLOUTS }
        }

        internal fun plainText(node: Node): String = buildString {
            node.accept(object : AbstractVisitor() {
                override fun visit(text: Text) {
                    append(text.literal)
                }

                override fun visit(code: Code) {
                    append(code.literal)
                }
            })
        }

        private fun stripTags(html: String) = html.replace(Regex("<[^>]+>"), "")

        private fun unescapeHtml(text: String) = text
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
    }
}
