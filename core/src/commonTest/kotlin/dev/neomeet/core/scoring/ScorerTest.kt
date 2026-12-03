package dev.neomeet.core.scoring

import dev.neomeet.core.Fixtures.result
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.results.Ranker
import dev.neomeet.core.results.ResultStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ScorerTest {
    private val simple = ScoringRules(individualPoints = listOf(5.0, 3.0, 1.0), relayPoints = listOf(10.0, 6.0, 2.0))

    private fun points(rules: ScoringRules, isRelay: Boolean = false, vararg rs: dev.neomeet.core.results.Result) =
        Scorer.scoreEvent(Ranker.rank(rs.toList()), isRelay, rules).associate { it.ranked.result.entry.id.value to it.points }

    @Test fun awardsPointsByPlace() = assertEquals(
        mapOf("a" to 5.0, "b" to 3.0, "c" to 1.0, "d" to 0.0),
        points(simple, false, result("a", "1:00.00"), result("b", "1:01.00"), result("c", "1:02.00"), result("d", "1:03.00")),
    )

    @Test fun relaysUseRelayTable() = assertEquals(
        mapOf("a" to 10.0, "b" to 6.0),
        points(simple, true, result("a", "1:00.00"), result("b", "1:01.00")),
    )

    @Test fun tiedSwimmersSplitPoints() = assertEquals(
        mapOf("a" to 4.0, "b" to 4.0, "c" to 1.0),
        points(simple, false, result("a", "1:00.00"), result("b", "1:00.00"), result("c", "1:02.00")),
    )

    @Test fun tieAtEdgeOfScoringSplitsRemainingPoints() = assertEquals(
        mapOf("a" to 5.0, "b" to 3.0, "c" to 0.5, "d" to 0.5),
        points(simple, false, result("a", "1:00.00"), result("b", "1:01.00"), result("c", "1:02.00"), result("d", "1:02.00")),
    )

    @Test fun exhibitionAndDisqualifiedDoNotScoreOrTakePositions() = assertEquals(
        mapOf("x" to 0.0, "a" to 5.0, "b" to 3.0, "dq" to 0.0),
        points(
            simple, false,
            result("x", "50.00", exhibition = true),
            result("a", "1:00.00"),
            result("dq", "55.00", status = ResultStatus.DISQUALIFIED),
            result("b", "1:01.00"),
        ),
    )

    @Test fun swimmersOverTeamLimitDoNotScoreAndOthersMoveUp() {
        val rules = simple.copy(maxIndividualScorersPerTeam = 1)
        assertEquals(
            mapOf("a1" to 5.0, "a2" to 0.0, "b1" to 3.0, "c1" to 1.0),
            points(
                rules, false,
                result("a1", "1:00.00", team = "A"),
                result("a2", "1:00.50", team = "A"),
                result("b1", "1:01.00", team = "B"),
                result("c1", "1:02.00", team = "C"),
            ),
        )
    }

    @Test fun relayLimitIsSeparateFromIndividualLimit() {
        val rules = simple.copy(maxIndividualScorersPerTeam = 1, maxRelayScorersPerTeam = 2)
        assertEquals(
            mapOf("a1" to 10.0, "a2" to 6.0, "a3" to 0.0, "b1" to 2.0),
            points(
                rules, true,
                result("a1", "1:00.00", team = "A"),
                result("a2", "1:00.50", team = "A"),
                result("a3", "1:00.70", team = "A"),
                result("b1", "1:01.00", team = "B"),
            ),
        )
    }

    @Test fun preservesInputOrder() {
        val ranked = Ranker.rank(listOf(result("a", "1:00.00"), result("b", "1:01.00")))
        assertEquals(ranked, Scorer.scoreEvent(ranked, false, simple).map { it.ranked })
    }

    @Test fun teamStandingsSumAndRankWithTies() {
        val scored = Scorer.scoreEvent(
            Ranker.rank(
                listOf(
                    result("a1", "1:00.00", team = "A"),
                    result("b1", "1:01.00", team = "B"),
                    result("c1", "1:02.00", team = "C"),
                    result("a2", "1:03.00", team = "A"),
                ),
            ),
            isRelay = false,
            rules = ScoringRules(listOf(4.0, 3.0, 3.0, 2.0), emptyList()),
        )
        val standings = Scorer.teamStandings(scored)
        assertEquals(listOf(TeamId("A") to 6.0, TeamId("B") to 3.0, TeamId("C") to 3.0), standings.map { it.teamId to it.points })
        assertEquals(listOf(1, 2, 2), standings.map { it.rank })
    }

    @Test fun presetTablesAreSane() {
        assertEquals(16, ScoringRules.CHAMPIONSHIP_16.individualPoints.size)
        assertEquals(40.0, ScoringRules.CHAMPIONSHIP_16.relayPoints.first())
        assertEquals(ScoringRules.CHAMPIONSHIP_8.individualPoints.map { it * 2 }, ScoringRules.CHAMPIONSHIP_8.relayPoints)
        listOf(ScoringRules.CHAMPIONSHIP_16, ScoringRules.CHAMPIONSHIP_8, ScoringRules.DUAL_MEET).forEach { rules ->
            assertEquals(rules.individualPoints.sortedDescending(), rules.individualPoints)
        }
    }

    @Test fun rejectsInvalidRules() {
        assertFailsWith<IllegalArgumentException> { ScoringRules(listOf(-1.0), emptyList()) }
        assertFailsWith<IllegalArgumentException> { ScoringRules(emptyList(), emptyList(), maxIndividualScorersPerTeam = 0) }
    }
}

class TeamScoresTest {
    private val rules = ScoringRules(individualPoints = listOf(5.0, 3.0, 1.0), relayPoints = listOf(10.0, 6.0))
    private fun event(id: String, gender: dev.neomeet.core.model.EventGender, age: dev.neomeet.core.model.AgeGroup) =
        dev.neomeet.core.model.Event(dev.neomeet.core.model.EventId(id), 1, gender, age, 50, dev.neomeet.core.model.Stroke.FREESTYLE)
    private fun res(entry: String, team: String, time: String) = dev.neomeet.core.results.Result(
        dev.neomeet.core.model.Entry(
            dev.neomeet.core.model.EntryId(entry), dev.neomeet.core.model.EventId("?"),
            dev.neomeet.core.model.Swimmer.Individual(dev.neomeet.core.model.AthleteId(entry), TeamId(team)),
        ),
        dev.neomeet.core.time.SwimTime.parse(time),
    )

    private val girls = event("g", dev.neomeet.core.model.EventGender.FEMALE, dev.neomeet.core.model.AgeGroup.range(11, 12))
    private val boys = event("b", dev.neomeet.core.model.EventGender.MALE, dev.neomeet.core.model.AgeGroup.andUnder(10))
    private val results = mapOf(
        "g" to listOf(res("g1", "AQ", "30.00"), res("g2", "BS", "31.00"), res("g3", "AQ", "32.00")),
        "b" to listOf(res("b1", "BS", "30.00"), res("b2", "BS", "31.00")),
    )
    private val teams = listOf(TeamId("AQ"), TeamId("BS"), TeamId("RT"))
    private fun standings(filter: ScoreFilter = ScoreFilter()) =
        TeamScores.standings(listOf(girls, boys).map { ScoringUnit.of(it, Ranker.rank(results.getValue(it.id.value))) }, rules, teams, filter)

    @Test fun combinedAndFiltered() {
        assertEquals(listOf(TeamStanding(TeamId("BS"), 11.0, 1, 3), TeamStanding(TeamId("AQ"), 6.0, 2, 2), TeamStanding(TeamId("RT"), 0.0, 3, 0)), standings())
        assertEquals(6.0, standings(ScoreFilter(gender = dev.neomeet.core.model.EventGender.FEMALE)).first().points)
        assertEquals(TeamId("AQ"), standings(ScoreFilter(gender = dev.neomeet.core.model.EventGender.FEMALE)).first().teamId)
        assertEquals(8.0, standings(ScoreFilter(ageGroup = dev.neomeet.core.model.AgeGroup.andUnder(10))).first().points)
    }

    @Test fun eventsCanScoreDoubleOrNotAtAll() {
        val score = { g: dev.neomeet.core.model.Event, b: dev.neomeet.core.model.Event ->
            TeamScores.standings(listOf(g, b).map { ScoringUnit.of(it, Ranker.rank(results.getValue(it.id.value))) }, rules, teams).associate { it.teamId.value to it.points }
        }
        // Girls: AQ 5 + 1, BS 3. Boys: BS 5 + 3.
        assertEquals(mapOf("AQ" to 12.0, "BS" to 14.0, "RT" to 0.0), score(girls.copy(pointsFactor = 2), boys))
        assertEquals(mapOf("BS" to 3.0, "AQ" to 6.0, "RT" to 0.0).toSortedMapByKey(), score(girls, boys.copy(pointsFactor = 0)).toSortedMapByKey())
    }

    private fun Map<String, Double>.toSortedMapByKey() = entries.sortedBy { it.key }.map { it.key to it.value }

    @Test fun tiedTeamsShareARank() {
        val tie = TeamScores.standings(listOf(ScoringUnit.of(girls, listOf(res("a", "AQ", "30.00"), res("b", "BS", "30.00")).let(Ranker::rank))), rules, teams)
        assertEquals(listOf(1, 1, 3), tie.map { it.rank })
    }
}
