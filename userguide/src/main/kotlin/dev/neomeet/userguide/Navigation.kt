package dev.neomeet.userguide

/** A page in the navigation. [label] overrides the page's `# Title` in the sidebar. */
data class NavItem(val file: String, val label: String? = null)

data class NavSection(val title: String, val items: List<NavItem>) {
    val pages: List<String> get() = items.map { it.file }
}

/**
 * Parses `nav.txt`: `# Section title` lines start a section; every other non-blank line is a page,
 * optionally followed by `| Sidebar label`. Lines starting with `//` are comments.
 */
object Navigation {
    fun parse(text: String): List<NavSection> {
        val sections = mutableListOf<NavSection>()
        var title: String? = null
        var items = mutableListOf<NavItem>()
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }.forEach { line ->
            if (line.startsWith("#")) {
                title?.let { sections += NavSection(it, items) }
                title = line.removePrefix("#").trim()
                items = mutableListOf()
            } else {
                requireNotNull(title) { "nav.txt: page '$line' is listed before any '# Section' line" }
                val file = line.substringBefore('|').trim()
                val label = line.substringAfter('|', "").trim().ifEmpty { null }
                items += NavItem(file, label)
            }
        }
        title?.let { sections += NavSection(it, items) }
        return sections
    }
}
