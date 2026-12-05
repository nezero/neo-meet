package dev.onemeet.core.io

import dev.onemeet.core.model.Course
import dev.onemeet.core.model.Gender
import dev.onemeet.core.time.SwimTime
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EntriesCsvTest {
    private val text = """
        team,team_name,last_name,first_name,gender,birth_date,event,seed_time,seed_course,exhibition
        aq,Aqua Club,Adams,Ava,F,2014-03-02,1,1:05.30,SCY,
        AQ,Aqua Club,Adams,Ava,F,2014-03-02,#7,NT,,yes
        RT,,"Ito, Jr",Zoe,F,04/05/2015,3,32.10,L,
        RT,,Ito,Zoe,X,2015-04-05,3,32.10,,
        RT,,Ito,Zoe,F,2015-04-05,0,32.10,,
    """.trimIndent()

    @Test fun readsSwimmersOnceAndEveryEntry() {
        val file = EntriesCsv.read(text)
        assertEquals(listOf("AQ", "RT"), file.teams.map { it.code })
        assertEquals("Aqua Club", file.teams.first().name)
        assertEquals("RT", file.teams.last().name, "no team name: the code")
        assertEquals(2, file.athletes.size, "Ava's two lines are one swimmer")
        val ava = file.athletes.first()
        assertEquals(Triple("Ava", Gender.FEMALE, LocalDate(2014, 3, 2)), Triple(ava.firstName, ava.gender, ava.birthDate))
        assertEquals("Ito, Jr", file.athletes.last().lastName)
        assertEquals(LocalDate(2015, 4, 5), file.athletes.last().birthDate, "MM/DD/YYYY")
        val (first, second, third) = file.entries.map { it as ImportedEntry.Individual }
        assertEquals(1 to SwimTime.parse("1:05.30"), first.event.number to first.seedTime)
        assertEquals(Course.SCY, first.seedCourse)
        assertTrue(first.event.byNumberOnly)
        assertEquals("event 7", second.event.describe())
        assertEquals(null to true, second.seedTime to second.exhibition)
        assertEquals(Course.LCM, third.seedCourse)
        assertEquals(listOf("Line 5: gender must be F or M", "Line 6: event must be the meet's event number"), file.problems)
    }

    @Test fun recognisedByItsHeader() {
        assertEquals(3, EntryFiles.read(text).entries.size)
        assertEquals(listOf("The first line must name the columns; missing: birth_date, event, seed_time"), EntriesCsv.read("team,last_name,first_name,gender\nAQ,A,B,F").problems)
    }

    @Test fun relayLinesNameTheirLegs() {
        val file = EntriesCsv.read(
            """
            team,last_name,first_name,gender,birth_date,event,seed_time,relay,leg1,leg2,leg3,leg4
            AQ,,,,,9,2:05.00,A,"Adams, Ava",Ben Brown,,
            AQ,Adams,Ava,F,2014-03-02,1,1:05.30,,,,,
            AQ,,,,,9,,B,,,,
            AQ,,,,,9,,AB,,,,
            AQ,,,,,9,,C,Cher,,,
            """.trimIndent(),
        )
        val relays = file.entries.filterIsInstance<ImportedEntry.Relay>()
        assertEquals(listOf('A', 'B'), relays.map { it.letter })
        val a = relays.first()
        assertEquals(9 to SwimTime.parse("2:05.00"), a.event.number to a.seedTime)
        assertTrue(a.event.isRelay && a.event.byNumberOnly)
        val ava = file.athletes.first { it.firstName == "Ava" }
        assertEquals(ava.key, a.legs[0], "a leg who has her own line is that swimmer, wherever the line is")
        val ben = file.athletes.single { it.key == a.legs[1] }
        assertEquals(Triple("Ben", "Brown", null), Triple(ben.firstName, ben.lastName, ben.birthDate))
        assertEquals(emptyList(), relays[1].legs)
        assertEquals(listOf("Line 5: relay must be a letter, like A", "Line 6: relay swimmer \"Cher\" needs a first and last name"), file.problems)
    }
}
