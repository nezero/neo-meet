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

class RecordsCsvTest {
    private var n = 0
    private val newId = { RecordId("r${++n}") }

    @Test fun readsAndWritesRecords() {
        val text = """
            set,gender,min_age,max_age,distance,stroke,relay,course,time,holder,team,date
            Meet,F,11,12,50,free,no,SCY,26.80,"Adams, Ava",AQ,2024-12-14
            Pool,X,,,200,IM,yes,LCM,1:55.00,Riptide 'A',RT,
            Meet,F,11,12,50,crawl,no,SCY,26.80,x,,
        """.trimIndent()
        val read = RecordsCsv.read(text, newId)
        assertEquals(listOf("Line 4: unknown stroke \"crawl\""), read.problems)
        val (ava, relay) = read.records
        assertEquals("Adams, Ava", ava.holder)
        assertEquals(AgeGroup.range(11, 12), ava.ageGroup)
        assertEquals(SwimTime.parse("26.80"), ava.time)
        assertEquals(LocalDate(2024, 12, 14), ava.date)
        assertEquals(EventGender.MIXED to Stroke.MEDLEY, relay.gender to relay.stroke)
        assertEquals(true to Course.LCM, relay.isRelay to relay.course)
        assertEquals(AgeGroup.OPEN, relay.ageGroup)
        // Writing and reading back gives the same records.
        assertEquals(read.records.map { it.copy(id = RecordId("x")) }, RecordsCsv.read(RecordsCsv.write(read.records), newId).records.map { it.copy(id = RecordId("x")) })
    }

    @Test fun headerIsRequired() {
        assertEquals(listOf("The first line must name the columns; missing: set, gender, min_age, max_age, distance, stroke, relay, course, time"), RecordsCsv.read("a,b\n1,2", newId).problems)
        assertEquals(listOf("a", "b, c", "d\"e"), RecordsCsv.split("a,\"b, c\",\"d\"\"e\""))
    }
}
