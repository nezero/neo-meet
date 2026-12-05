package dev.onemeet.core.io

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.RecordId
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.time.SwimTime
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MastersRecordsTest {
    private var n = 0
    private fun id() = RecordId("r${++n}")

    // The examples from Hy-Tek's "Masters Record File Format" help page.
    @Test fun readsWorldIndividualRecords() {
        val text = """
            WOMEN,25-29, 50   M.  FREE,SARA SHAND,USA ,08-18-91,   26.68
            WOMEN,25-29,200  M.  FREE,SARA SHAND,USA ,    -    -89, 2:07.11
        """.trimIndent()
        val read = MastersRecords.read(text, "IWRL.LCM", ::id)
        assertEquals(emptyList(), read.problems)
        val (a, b) = read.records
        assertEquals("World", a.set)
        assertEquals(EventGender.FEMALE, a.gender)
        assertEquals(AgeGroup(25, 29), a.ageGroup)
        assertEquals(50 to Stroke.FREESTYLE, a.distance to a.stroke)
        assertEquals(Course.LCM, a.course)
        assertEquals(SwimTime.parse("26.68"), a.time)
        assertEquals("SARA SHAND" to "USA", a.holder to a.team)
        assertEquals(LocalDate(1991, 8, 18), a.date)
        assertEquals(SwimTime.parse("2:07.11"), b.time)
        assertNull(b.date, "an unknown day")
    }

    @Test fun readsNationalIndividualRecords() {
        val read = MastersRecords.read("WOMEN,25-29,100  M.  FREE,SHEILA TAORMINA, 03-18-95, 57.76", "INAT.scy", ::id)
        val r = read.records.single()
        assertEquals("National", r.set)
        assertEquals(Course.SCY, r.course)
        assertEquals("SHEILA TAORMINA" to "", r.holder to r.team)
        assertEquals(LocalDate(1995, 3, 18), r.date)
    }

    @Test fun readsRelayRecords() {
        val text = "WOMEN,200  M.   FREE,120-159,LONE STAR ,MONICA BURK, BRIGITTE HEUER , L. MORRISON-CASEY,JACKI HIRSTY, 08-24-87, 1:53.05\n" +
            "MIXED,200 M. MEDLEY,360+,D. C. MASTERS, A, B, C, D, 01-02-05, 2:03.48"
        val (free, medley) = MastersRecords.read(text, "RNAT.SCM", ::id).records
        assertTrue(free.isRelay)
        assertEquals(AgeGroup(120, 159), free.ageGroup)
        assertEquals("LONE STAR", free.team)
        assertEquals("MONICA BURK, BRIGITTE HEUER, L. MORRISON-CASEY, JACKI HIRSTY", free.holder)
        assertEquals(SwimTime.parse("1:53.05"), free.time)
        assertEquals(EventGender.MIXED, medley.gender)
        assertEquals(AgeGroup.andOver(360), medley.ageGroup)
        assertEquals(Stroke.MEDLEY, medley.stroke)
        assertEquals(LocalDate(2005, 1, 2), medley.date)
    }

    @Test fun badLinesAreReportedAndOthersKept() {
        val read = MastersRecords.read("WOMEN,25-29,50 M. FREE,A, 01-01-90, 26.00\nPEOPLE,25-29,50 M. FREE,B, 01-01-90, 26.00\nWOMEN,25-29,50 M. SWIM,C, 01-01-90, 26.00", "club.lcm", ::id)
        assertEquals(1, read.records.size)
        assertEquals("club", read.records.single().set)
        assertEquals(2, read.problems.size)
        assertTrue(read.problems[0].startsWith("Line 2"))
    }

    @Test fun onlyMastersExtensionsAreMastersFiles() {
        assertEquals(Course.SCM, MastersRecords.courseOf("RWRL.scm"))
        assertNull(MastersRecords.courseOf("records.csv"))
        assertTrue(MastersRecords.read("x", "records.csv", ::id).problems.isNotEmpty())
    }
}
