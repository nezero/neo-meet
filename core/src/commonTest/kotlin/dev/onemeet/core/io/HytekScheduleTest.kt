package dev.onemeet.core.io

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.Round
import dev.onemeet.core.model.Stroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HytekScheduleTest {
    @Test fun readsEventsAsMeetManagerWritesThem() {
        val file = HytekSchedule.read(
            "501;Female 200 SC Meter IM;4;F;0;109;200;E;I;F\r\n" +
                "12;Open / Male 10-11 50 SC Meter Backstroke;1;M;0;109;50;B;I;F\r\n" +
                "5;Female 12-13 4x50M Medley;4;F;0;109;200;E;R;F\r\n" +
                "51;Mixed Squadron 8x50M Free;8;X;0;109;400;A;R;F\r\n",
        )
        assertEquals(emptyList(), file.problems)
        val (im, back, medley, squadron) = file.events
        assertEquals(ScheduledEvent(501, "Female 200 SC Meter IM", EventGender.FEMALE, AgeGroup.OPEN, 200, Stroke.MEDLEY, false, Round.TIMED_FINAL, null, Course.SCM), im)
        assertEquals(EventGender.MALE to AgeGroup(10, 11), back.gender to back.ageGroup)
        assertEquals(Triple(true, Stroke.MEDLEY, 4), Triple(medley.isRelay, medley.stroke, medley.relaySwimmers))
        assertEquals(AgeGroup(12, 13), medley.ageGroup)
        assertEquals(Triple(EventGender.MIXED, 400, 8), Triple(squadron.gender, squadron.distance, squadron.relaySwimmers))
    }

    @Test fun ageGroupsComeFromTheAgeColumnsOrElseTheName() {
        val file = HytekSchedule.read(
            "1;Girls 100 Free;2;F;11;12;100;A;I;F\n" +
                "2;Boys 100 Free;2;M;0;8;100;A;I;F\n" +
                "3;Women 100 Free;2;F;15;109;100;A;I;F\n" +
                "4;Female 16+ 100 Free;2;F;0;109;100;A;I;F\n",
        )
        assertEquals(listOf(AgeGroup(11, 12), AgeGroup.andUnder(8), AgeGroup.andOver(15), AgeGroup.andOver(16)), file.events.map { it.ageGroup })
        assertEquals(AgeGroup.andUnder(10), HytekSchedule.ageGroupIn("Girls 10 & Under 50 Free"))
        assertEquals(AgeGroup.andUnder(8), HytekSchedule.ageGroupIn("Boys 8&U 25 Back"))
        assertEquals(AgeGroup.andOver(15), HytekSchedule.ageGroupIn("Women 15 & Over 200 IM"))
        assertEquals(AgeGroup(9, 11), HytekSchedule.ageGroupIn("Male/Open 9-11 4x50M Free"))
        assertNull(HytekSchedule.ageGroupIn("Mixed Squadron 8x50M Free"))
        assertNull(HytekSchedule.ageGroupIn("Female 200 SC Meter IM"))
    }

    @Test fun prelimsAndFinalsShareANumber() {
        val file = HytekSchedule.read(
            "1;Women 100 Free;2;F;0;109;100;A;I;P\n" +
                "1;Women 100 Free;2;F;0;109;100;A;I;F\n" +
                "2;Men 100 Free;2;M;0;109;100;A;I;F\n",
        )
        assertEquals(listOf(Round.PRELIM, Round.FINAL, Round.TIMED_FINAL), file.events.map { it.round })
    }

    @Test fun linesItCantReadAreListed() {
        val file = HytekSchedule.read(
            "1;Women 100 Free;2;F;0;109;100;A;I;F\n" +
                "\n" +
                "2A;Men 100 Free;2;M;0;109;100;A;I;F\n" +
                "3;Men 100 Free;2;Q;0;109;100;A;I;F\n" +
                "4;Men 100 Free;2;M;0;109;100;Z;I;F\n" +
                "5;Men 100 Free;2;M\n",
        )
        assertEquals(listOf(1), file.events.map { it.number })
        assertEquals(
            listOf(
                "Line 3 (Men 100 Free): event number '2A' isn't a whole number",
                "Line 4 (Men 100 Free): gender 'Q' isn't F, M or X",
                "Line 5 (Men 100 Free): stroke 'Z' isn't A to E",
                "Line 6 (Men 100 Free): expected 10 fields separated by ';', found 4",
            ),
            file.problems,
        )
    }

    @Test fun courseFromTheName() {
        assertEquals(Course.SCM, HytekSchedule.courseIn("Female 100 SC Meter Freestyle"))
        assertEquals(Course.LCM, HytekSchedule.courseIn("Women 100 LC Meter Freestyle"))
        assertEquals(Course.SCY, HytekSchedule.courseIn("Girls 100 Yard Freestyle"))
        assertNull(HytekSchedule.courseIn("Female 12-13 4x50M Medley"))
    }
}
