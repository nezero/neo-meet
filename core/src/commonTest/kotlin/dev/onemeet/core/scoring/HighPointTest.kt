package dev.onemeet.core.scoring

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.results.Ranker
import dev.onemeet.core.results.Result
import dev.onemeet.core.time.SwimTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HighPointTest {
    private val rules = ScoringRules(individualPoints = listOf(5.0, 3.0, 1.0), relayPoints = listOf(10.0, 6.0))
    private var n = 0
    private fun swim(athlete: String, time: String, team: String = "T") =
        Result(Entry(EntryId("e${++n}"), EventId("?"), Swimmer.Individual(AthleteId(athlete), TeamId(team))), SwimTime.parse(time))
    private fun unit(gender: EventGender, age: AgeGroup, vararg swims: Result, factor: Int = 1, relay: Boolean = false) =
        ScoringUnit(gender, age, relay, factor, Ranker.rank(swims.toList()))

    private val nineTen = AgeGroup.range(9, 10)
    private val swimmers = mapOf(
        "ann" to (Gender.FEMALE to 10), "bea" to (Gender.FEMALE to 9), "cat" to (Gender.FEMALE to 10),
        "dan" to (Gender.MALE to 10), "old" to (Gender.FEMALE to 14),
    )

    @Test fun categoriesAndTheNarrowestFit() {
        val units = listOf(
            unit(EventGender.FEMALE, nineTen), unit(EventGender.MIXED, AgeGroup.andUnder(10)), unit(EventGender.FEMALE, AgeGroup.OPEN),
            unit(EventGender.MALE, AgeGroup.OPEN, relay = true),
        )
        val categories = HighPoint.categories(units)
        assertEquals(listOf("Girls 10 & Under", "Boys 10 & Under", "Women", "Girls 9-10"), categories.map { it.label }, "relays add no category")
        assertEquals("Girls 9-10", HighPoint.categoryOf(categories, Gender.FEMALE, 10)!!.label)
        assertEquals("Girls 10 & Under", HighPoint.categoryOf(categories, Gender.FEMALE, 8)!!.label)
        assertEquals("Women", HighPoint.categoryOf(categories, Gender.FEMALE, 30)!!.label)
        assertNull(HighPoint.categoryOf(categories, Gender.MALE, 30))
    }

    @Test fun pointsAddUpAndTiesGoToMoreWins() {
        val units = listOf(
            // ann 1st (5), bea 2nd (3), cat 3rd (1)
            unit(EventGender.FEMALE, nineTen, swim("ann", "30.00"), swim("bea", "31.00"), swim("cat", "32.00")),
            // cat 1st (5), ann 3rd (1), bea 2nd (3)
            unit(EventGender.FEMALE, nineTen, swim("cat", "40.00"), swim("bea", "41.00"), swim("ann", "42.00")),
            // A relay doesn't count; dan's mixed event counts for the boys.
            unit(EventGender.FEMALE, nineTen, swim("bea", "1:00.00"), relay = true),
            unit(EventGender.MIXED, nineTen, swim("dan", "35.00"), swim("old", "36.00")),
        )
        val result = HighPoint.standings(units, rules) { swimmers[it.value] }
        assertEquals(listOf("Girls 9-10", "Boys 9-10"), result.map { it.first.label }, "the 14-year-old fits no category")
        val girls = result.first().second
        // ann and cat both have 6 points and one win; ann has no second, cat neither; both have a third: tied.
        // bea has 6 points with no win: behind them.
        assertEquals(listOf("ann" to 1, "cat" to 1, "bea" to 3), girls.map { it.athleteId.value to it.rank })
        assertEquals(listOf(1, 0, 1), girls.first().places)
        assertEquals(listOf(6.0, 6.0, 6.0), girls.map { it.points })
        assertEquals(listOf(0, 2, 0), girls.last().places)
        assertEquals(listOf("dan" to 5.0), result.last().second.map { it.athleteId.value to it.points })
    }

    @Test fun pointsFactorCountsAndSecondsBreakTies() {
        val units = listOf(
            unit(EventGender.FEMALE, nineTen, swim("ann", "30.00"), swim("bea", "31.00"), factor = 2), // ann 10, bea 6
            unit(EventGender.FEMALE, nineTen, swim("bea", "30.00"), swim("cat", "31.00"), swim("ann", "32.00")), // bea 5, cat 3, ann 1
            unit(EventGender.FEMALE, nineTen, swim("cat", "30.00"), swim("ann", "31.00")), // cat 5, ann 3
            unit(EventGender.FEMALE, nineTen, swim("cat", "30.00"), swim("x", "31.00")), // cat 5; x isn't a known swimmer
            unit(EventGender.FEMALE, nineTen, swim("ann", "1:00.00"), factor = 0), // doesn't score
        )
        val girls = HighPoint.standings(units, rules) { swimmers[it.value] }.single().second
        assertEquals(listOf("ann" to 14.0, "cat" to 13.0, "bea" to 11.0), girls.map { it.athleteId.value to it.points })
        assertEquals(listOf(1, 2, 3), girls.map { it.rank })
    }

    private fun relay(team: String, time: String, vararg legs: String) =
        Result(Entry(EntryId("r${++n}"), EventId("?"), Swimmer.Relay(TeamId(team), 'A', legs.map(::AthleteId))), SwimTime.parse(time))

    @Test fun relayPointsCanCount() {
        val units = listOf(
            unit(EventGender.FEMALE, nineTen, swim("bea", "30.00"), swim("ann", "31.00")),
            // ann, cat, bea and old win the relay (10 points).
            unit(EventGender.FEMALE, nineTen, relay("T", "2:00.00", "ann", "cat", "bea", "old"), relay = true),
        )
        fun points(relays: HighPointRelays) = HighPoint.standings(units, rules, relays) { swimmers[it.value] }
            .first().second.associate { it.athleteId.value to it.points }
        assertEquals(mapOf("bea" to 5.0, "ann" to 3.0), points(HighPointRelays.NONE))
        assertEquals(mapOf("bea" to 7.5, "ann" to 5.5, "cat" to 2.5), points(HighPointRelays.SHARED), "a quarter each; old is in no category")
        assertEquals(mapOf("bea" to 15.0, "ann" to 13.0, "cat" to 10.0), points(HighPointRelays.FULL))
        val cat = HighPoint.standings(units, rules, HighPointRelays.FULL) { swimmers[it.value] }.first().second.first { it.athleteId.value == "cat" }
        assertEquals(listOf(0, 0), cat.places, "relay places don't break ties")
        assertEquals(1, cat.scoringSwims)
    }

    @Test fun chosenAgeGroups() {
        val units = listOf(unit(EventGender.FEMALE, AgeGroup.OPEN, swim("bea", "30.00"), swim("old", "31.00"), swim("dan", "32.00")))
        val groups = listOf(AgeGroup.andUnder(10), AgeGroup.range(11, 14))
        assertEquals(listOf("Girls 10 & Under", "Boys 10 & Under", "Girls 11-14", "Boys 11-14"), HighPoint.categories(units, groups).map { it.label })
        val result = HighPoint.standings(units, rules, ageGroups = groups) { swimmers[it.value] }
        assertEquals(listOf("Girls 10 & Under" to "bea", "Boys 10 & Under" to "dan", "Girls 11-14" to "old"), result.map { (c, s) -> c.label to s.single().athleteId.value })
    }
}
