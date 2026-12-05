package dev.onemeet.core.io

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.time.SwimTime
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Builds a fixed-width record: each pair puts text at a 1-based column. */
internal fun record(type: String, width: Int, vararg fields: Pair<Int, String>): String {
    val line = StringBuilder(type.padEnd(width))
    for ((column, text) in fields) {
        for ((i, c) in text.withIndex()) line[column - 1 + i] = c
    }
    return line.toString().trimEnd()
}

class Hy3ReaderTest {
    private fun hy3(vararg fields: Pair<Int, String>, type: String) = record(type, 130, *fields)

    private val file = listOf(
        hy3(5 to "Entries", 30 to "Team Manager", type = "A1"),
        hy3(3 to "Winter Invitational", 93 to "12122026", type = "B1"),
        hy3(3 to "AQ", 8 to "Aqua Comets", 54 to "PC", type = "C1"),
        hy3(3 to "F", 4 to "  101", 9 to "Adams", 29 to "Ava", 49 to "Avie", 70 to "061514AVAADAMS", 89 to "06152014", type = "D1"),
        hy3(3 to "F", 4 to "  102", 9 to "Baker", 29 to "Mia", 89 to "02012013", type = "D1"),
        // 100 free, girls 11-12, event 5, seed 65.32 SCY
        hy3(4 to "  101", 14 to "F", 15 to "G", 16 to "   100", 22 to "A", 23 to " 11", 26 to " 12", 39 to "   5", 52 to "   65.32", 60 to "Y", type = "E1"),
        // 50 back, 10 & under, no seed time, exhibition
        hy3(4 to "  102", 14 to "F", 15 to "G", 16 to "    50", 22 to "B", 23 to "  0", 26 to " 10", 39 to "   9", 52 to "    0.00", 60 to "L", 84 to "X", type = "E1"),
        // 200 medley relay, open, team AQ 'A', legs Mia (1) and Ava (2)
        hy3(3 to "AQ", 8 to "A", 14 to "F", 15 to "W", 16 to "   200", 22 to "E", 23 to "  0", 26 to "109", 39 to "  12", 52 to "  150.10", 60 to "Y", type = "F1"),
        hy3(4 to "  101", 15 to "2", 17 to "  102", 28 to "1", type = "F3"),
    ).joinToString("\r\n")

    @Test fun readsTeamsSwimmersAndEntries() {
        val read = EntryFiles.read(file)
        assertEquals("Winter Invitational", read.meetName)
        assertEquals(listOf(ImportedTeam("AQ", "Aqua Comets", "PC")), read.teams)
        val ava = read.athletes.first()
        assertEquals(ImportedAthlete("id:101", "AQ", "Ava", "Adams", Gender.FEMALE, LocalDate(2014, 6, 15), "Avie", "061514AVAADAMS"), ava)
        val (free, back, relay) = read.entries
        free as ImportedEntry.Individual
        assertEquals(ImportedEvent(5, EventGender.FEMALE, AgeGroup.range(11, 12), 100, Stroke.FREESTYLE, false), free.event)
        assertEquals(SwimTime.parse("1:05.32"), free.seedTime)
        assertEquals(Course.SCY, free.seedCourse)
        back as ImportedEntry.Individual
        assertEquals(AgeGroup.andUnder(10), back.event.ageGroup)
        assertNull(back.seedTime, "0.00 is no time")
        assertTrue(back.exhibition)
        relay as ImportedEntry.Relay
        assertEquals(ImportedEvent(12, EventGender.FEMALE, AgeGroup.OPEN, 200, Stroke.MEDLEY, true), relay.event)
        assertEquals('A', relay.letter)
        assertEquals(SwimTime.parse("2:30.10"), relay.seedTime)
        assertEquals(listOf("id:102", "id:101"), relay.legs, "in leg order, not slot order")
        assertEquals(emptyList(), read.problems)
    }

    @Test fun unreadableLinesAreReported() {
        val bad = listOf(hy3(type = "A1"), hy3(3 to "AQ", type = "C1"), hy3(4 to "  1", 14 to "Q", type = "E1")).joinToString("\n")
        assertEquals(listOf("Line 3: an entry whose event can't be read"), EntryFiles.read(bad).problems)
        assertFailsWith<IllegalArgumentException> { EntryFiles.read("hello") }
    }
}

class SdifReaderTest {
    private fun sdif(type: String, vararg fields: Pair<Int, String>) = record(type, 160, *fields)

    private val file = listOf(
        sdif("A0", 3 to "1", 4 to "V3", 12 to "01"),
        sdif("B1", 3 to "1", 12 to "Winter Invitational", 122 to "12122026"),
        sdif("C1", 3 to "1", 12 to "PCAQ", 18 to "Aqua Comets"),
        sdif("D0", 3 to "1", 12 to "Adams, Ava M", 40 to "061514AVAADA", 56 to "06152014", 64 to "12", 66 to "F",
            67 to "F", 68 to " 100", 72 to "1", 73 to "   5", 77 to "1112", 89 to " 1:05.32", 97 to "Y"),
        sdif("D3", 3 to "061514AVAADAMS", 17 to "Avie"),
        sdif("D0", 3 to "1", 12 to "Baker, Mia", 40 to "020113MIABAK", 56 to "02012013", 66 to "F",
            67 to "F", 68 to "  50", 72 to "2", 73 to "   9", 77 to "UN10", 89 to "NT      "),
        sdif("E0", 3 to "1", 12 to "A", 13 to "PCAQ", 21 to "F", 22 to " 200", 26 to "7", 27 to "  12", 31 to "UNOV", 46 to " 2:30.10", 54 to "L"),
        sdif("F0", 3 to "1", 16 to "PCAQ", 22 to "A", 23 to "Adams, Ava M", 51 to "061514AVAADA", 66 to "06152014", 76 to "F", 77 to "2", 79 to "2"),
        sdif("F0", 3 to "1", 16 to "PCAQ", 22 to "A", 23 to "Baker, Mia", 51 to "020113MIABAK", 66 to "02012013", 76 to "F", 77 to "1", 79 to "1"),
        sdif("F0", 3 to "1", 16 to "PCAQ", 22 to "A", 23 to "Chen, Zoe", 66 to "03092014", 76 to "F", 77 to "A", 79 to "A"),
        sdif("Z0", 3 to "1", 12 to "01"),
    ).joinToString("\r\n")

    @Test fun readsTeamsSwimmersAndEntries() {
        val read = EntryFiles.read(file)
        assertEquals("Winter Invitational", read.meetName)
        assertEquals(listOf(ImportedTeam("AQ", "Aqua Comets", "PC")), read.teams)
        assertEquals(
            ImportedAthlete("uss:061514AVAADA", "AQ", "Ava", "Adams", Gender.FEMALE, LocalDate(2014, 6, 15), "Avie", "061514AVAADA"),
            read.athletes.first(),
        )
        assertEquals(3, read.athletes.size, "relay-only swimmers are added from F0")
        val (free, back, relay) = read.entries
        assertEquals(ImportedEvent(5, EventGender.FEMALE, AgeGroup.range(11, 12), 100, Stroke.FREESTYLE, false), free.event)
        assertEquals(SwimTime.parse("1:05.32"), free.seedTime)
        assertEquals(Course.SCY, free.seedCourse)
        assertEquals(AgeGroup.andUnder(10), back.event.ageGroup)
        assertNull(back.seedTime)
        relay as ImportedEntry.Relay
        assertEquals(ImportedEvent(12, EventGender.FEMALE, AgeGroup.OPEN, 200, Stroke.MEDLEY, true), relay.event)
        assertEquals(Course.LCM, relay.seedCourse)
        assertEquals(listOf("uss:020113MIABAK", "uss:061514AVAADA"), relay.legs)
        assertEquals(1, relay.alternates.size)
        assertEquals(emptyList(), read.problems)
    }

    @Test fun names() {
        assertEquals("Adams" to "Ava", SdifReader.splitName("Adams, Ava M"))
        assertEquals("Van Der Berg" to "Mary Ann", SdifReader.splitName("Van Der Berg, Mary Ann"))
        assertEquals("O'Neil" to "Kate", SdifReader.splitName("O'Neil, Kate J."))
        assertNull(SdifReader.splitName("Nobody"))
    }
}
