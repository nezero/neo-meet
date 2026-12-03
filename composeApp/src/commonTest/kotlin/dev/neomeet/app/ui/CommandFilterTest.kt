package dev.neomeet.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class CommandFilterTest {
    private val commands = listOf(
        Command("Add athlete…", "Athletes", keywords = "new swimmer") {},
        Command("Go to Athletes", "Screen") {},
        Command("Adams, Maya", "Athlete", keywords = "RT Maya Adams") {},
        Command("Event 5: Girls 13 & Over 100 Yard Freestyle", "Event") {},
        Command("Print or save as PDF…", "File", keywords = "heat sheet results") {},
    )
    private fun labels(q: String) = filterCommands(commands, q).map { it.label }

    @Test fun everyWordMustMatchAnywhere() {
        assertEquals(listOf("Adams, Maya"), labels("maya rt"))
        assertEquals(listOf("Event 5: Girls 13 & Over 100 Yard Freestyle"), labels("girls free 100"))
        assertEquals(listOf("Print or save as PDF…"), labels("heat sheet"), "keywords count")
        assertEquals(listOf("Add athlete…"), labels("new swimmer"))
    }

    @Test fun labelPrefixesComeFirst() {
        assertEquals("Add athlete…", labels("add")[0])
        assertEquals("Go to Athletes", labels("athlete").let { l -> l.first { it.startsWith("Go") } })
        assertEquals(commands.size, labels("  ").size)
    }
}
