package dev.neomeet.userguide

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NavigationTest {
    @Test fun parsesSectionsPagesLabelsAndComments() {
        val nav = Navigation.parse(
            """
            // comment
            # Getting started
            index.md | Welcome
            install.md

            # Reference
            faq.md
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                NavSection("Getting started", listOf(NavItem("index.md", "Welcome"), NavItem("install.md"))),
                NavSection("Reference", listOf(NavItem("faq.md"))),
            ),
            nav,
        )
        assertEquals(listOf("index.md", "install.md"), nav.first().pages)
    }

    @Test fun emptySectionIsKept() = assertEquals(listOf(NavSection("Empty", emptyList())), Navigation.parse("# Empty"))

    @Test fun pageBeforeSectionIsAnError() {
        assertFailsWith<IllegalArgumentException> { Navigation.parse("index.md\n# Section") }
    }

    @Test fun blankLabelMeansNoOverride() = assertEquals(NavItem("a.md"), Navigation.parse("# S\na.md |  ").single().items.single())
}
