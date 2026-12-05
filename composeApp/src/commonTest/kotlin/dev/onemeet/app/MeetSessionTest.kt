package dev.onemeet.app

import dev.onemeet.core.model.Course
import dev.onemeet.core.seeding.SeedingMethod
import dev.onemeet.core.time.AgeCalculator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MeetSessionTest {
    private val session = MeetSession(SampleMeet.create())

    @Test fun sampleDataIsDeterministic() = assertEquals(SampleMeet.create(), SampleMeet.create())

    @Test fun sampleEntriesAreEligible() {
        session.entries.forEach { entry ->
            val event = session.events.single { it.id == entry.eventId }
            val athlete = session.athlete((entry.swimmer as dev.onemeet.core.model.Swimmer.Individual).athleteId)!!
            assertTrue(event.gender.accepts(athlete.gender))
            assertTrue(AgeCalculator.ageOn(athlete.birthDate, session.meet.ageUpDate) in event.ageGroup)
        }
    }

    @Test fun seedingIncludesEveryEntry() {
        session.events.forEach { event ->
            for (method in listOf(SeedingMethod.Standard, SeedingMethod.Circle(3))) {
                val seeded = session.seed(event.id, method).flatMap { h -> h.lanes.map { it.entry } }
                assertEquals(session.entriesFor(event.id).toSet(), seeded.toSet())
            }
        }
    }

    @Test fun seedingIsStableForAnEvent() {
        val event = session.events.first()
        assertEquals(session.seed(event.id, SeedingMethod.Standard), session.seed(event.id, SeedingMethod.Standard))
    }

    @Test fun longCourseSeedsAreConvertedToMeetCourse() {
        val lcm = session.entries.first { it.seedCourse == Course.LCM }
        val effective = session.effectiveSeed(lcm)!!
        assertNotEquals(lcm.seedTime, effective)
        assertTrue(effective < lcm.seedTime!!, "SCY equivalent of an LCM time is faster")
    }

    @Test fun searchMatchesNameAndTeamCaseInsensitively() {
        val someone = session.athletes.first()
        assertTrue(someone in session.searchAthletes(someone.lastName.lowercase()))
        val team = session.teams.first()
        assertTrue(session.searchAthletes(team.name.uppercase()).all { it.teamId == team.id })
        assertEquals(session.athletes.size, session.searchAthletes("  ").size)
        assertEquals(emptyList(), session.searchAthletes("zzzz-nobody"))
    }

    @Test fun swimmerNamesResolve() {
        session.entries.take(20).forEach { assertTrue(session.swimmerName(it.swimmer).contains(",")) }
    }
}

class SeedingRulesTest {
    private val sample = SampleMeet.create()

    @Test fun anEventsSeedingRulesApplyToItsFirstRound() {
        // Sample event 1 has two heats; make its fastest swimmer an exhibition swim.
        val e1 = sample.events.first { it.number == 1 }
        val normal = MeetSession(sample).seed(e1.id, dev.onemeet.core.seeding.SeedingMethod.Standard)
        val fastest = normal.last().lanes.minBy { MeetSession(sample).effectiveSeed(it.entry)?.hundredths ?: Int.MAX_VALUE }.entry
        val rules = sample.copy(
            events = sample.events.map { if (it.id == e1.id) it.copy(fastestHeatFirst = true, exhibitionsInSlowHeats = true) else it },
            entries = sample.entries.map { if (it.id == fastest.id) it.copy(exhibition = true) else it },
        )
        val heats = MeetSession(rules).seed(e1.id, dev.onemeet.core.seeding.SeedingMethod.Standard)
        assertTrue(fastest.id in heats.last().lanes.map { it.entry.id }, "fastest heat first: the slowest heat is last, and the exhibition swim is in it")
        assertTrue(heats.first().size >= heats.last().size)
    }
}

class MoreSeedingRulesTest {
    private val sample = SampleMeet.create()
    private val e1 = sample.events.first { it.number == 1 }
    private fun with(change: (dev.onemeet.core.model.Event) -> dev.onemeet.core.model.Event) =
        MeetSession(sample.copy(events = sample.events.map { if (it.id == e1.id) change(it) else it }))

    @Test fun excludedAndAlternateLanesAreLeftEmpty() {
        val heats = with { it.copy(excludedLanes = setOf(1, 8), alternateLanes = true) }.seed(e1.id, dev.onemeet.core.seeding.SeedingMethod.Standard)
        heats.flatMap { it.lanes }.forEach { assertTrue(it.lane in setOf(2, 4, 6), "lane ${it.lane}") }
        assertEquals(MeetSession(sample).entriesFor(e1.id).size, heats.sumOf { it.size })
    }

    @Test fun anEventsCircleSettingOverridesTheChoice() {
        val normal = MeetSession(sample).seed(e1.id, dev.onemeet.core.seeding.SeedingMethod.Standard)
        val never = with { it.copy(circleHeats = 0) }.seed(e1.id, dev.onemeet.core.seeding.SeedingMethod.Circle(3))
        assertEquals(normal, never)
        val circled = with { it.copy(circleHeats = 2) }.seed(e1.id, dev.onemeet.core.seeding.SeedingMethod.Standard)
        assertEquals(MeetSession(sample).seed(e1.id, dev.onemeet.core.seeding.SeedingMethod.Circle(2)), circled)
    }

    @Test fun ageGroupsGetTheirOwnHeatsInOrder() {
        val session0 = MeetSession(sample)
        val ages = session0.entriesFor(e1.id).mapNotNull { (it.swimmer as? dev.onemeet.core.model.Swimmer.Individual)?.let { s -> session0.ageOf(session0.athlete(s.athleteId)!!) } }.toSet().sorted()
        assertTrue(ages.size >= 2, "sample event 1 has swimmers of several ages: $ages")
        val older = dev.onemeet.core.model.AgeGroup.andOver(ages.last())
        val session = with { it.copy(seedAgeGroups = listOf(older)) }
        val heats = session.seed(e1.id, dev.onemeet.core.seeding.SeedingMethod.Standard)
        val ageOfHeat = heats.map { heat -> heat.lanes.map { session.ageOf(session.athlete((it.entry.swimmer as dev.onemeet.core.model.Swimmer.Individual).athleteId)!!) in older }.toSet() }
        ageOfHeat.forEach { assertEquals(1, it.size, "a heat holds one age group") }
        // The listed group swims first, everyone else after.
        assertEquals(ageOfHeat.map { it.single() }.sortedDescending(), ageOfHeat.map { it.single() })
        assertEquals(heats.indices.map { it + 1 }, heats.map { it.number })
    }
}

class SessionTimelineTest {
    @Test fun eventsStartOneAfterTheOther() {
        val sample = SampleMeet.create()
        val session = MeetSession(sample)
        val first = sample.sessions.first()
        val timeline = session.timeline(first)
        val withEntries = timeline.events.filter { it.heats > 0 }
        assertTrue(withEntries.size >= 2)
        assertEquals(0, withEntries.first().startSeconds)
        withEntries.zipWithNext().forEach { (a, b) -> assertEquals(a.startSeconds + a.seconds + 60, b.startSeconds, "a minute between events") }
        assertEquals(withEntries.last().let { it.startSeconds + it.seconds }, timeline.totalSeconds)
        val heats = session.heats(withEntries.first().eventId)
        assertEquals(heats.size, withEntries.first().heats)
    }
}

class EventPointsFactorTest {
    @Test fun swimPointsFollowTheEventsFactor() {
        val sample = SampleMeet.create()
        val e1 = sample.events.first { it.number == 1 }
        val swum = sample.entries.filter { it.eventId == e1.id }.mapIndexed { i, e -> dev.onemeet.core.results.Result(e, dev.onemeet.core.time.SwimTime(6000 + i)) }
        val base = MeetSession(sample.copy(results = swum))
        val double = MeetSession(sample.copy(results = swum, events = sample.events.map { if (it.id == e1.id) it.copy(pointsFactor = 2) else it }))
        val first = swum.first().entry.id
        assertEquals(base.pointsOf(e1.id).getValue(first) * 2, double.pointsOf(e1.id).getValue(first))
        assertEquals(base.teamStandings().sumOf { it.points } * 2, double.teamStandings().sumOf { it.points })
    }
}

class RelayHelpersTest {
    private val sample = SampleMeet.create()
    private val relay = dev.onemeet.core.model.Event(
        dev.onemeet.core.model.EventId("R"), 99, dev.onemeet.core.model.EventGender.FEMALE, dev.onemeet.core.model.AgeGroup.range(11, 12), 200, dev.onemeet.core.model.Stroke.MEDLEY, isRelay = true,
    )
    private val team = sample.teams.first().id
    private fun session(vararg entries: dev.onemeet.core.model.Entry) = MeetSession(sample.copy(events = sample.events + relay, entries = sample.entries + entries))

    @Test fun candidatesAreTheTeamLessThoseOnAnotherRelay() {
        val base = session()
        val teamAthletes = base.athletesOf(team)
        val onB = teamAthletes.take(2).map { it.id }
        val withB = session(dev.onemeet.core.model.Entry(dev.onemeet.core.model.EntryId("b"), relay.id, dev.onemeet.core.model.Swimmer.Relay(team, 'B', onB.take(1), onB.drop(1))))
        assertEquals(teamAthletes.size - 2, withB.relayCandidates(relay, team).size)
        assertEquals(teamAthletes.size, withB.relayCandidates(relay, team, editing = dev.onemeet.core.model.EntryId("b")).size, "the relay being edited keeps its swimmers")
        assertEquals(teamAthletes.sortedBy { it.sortName }, base.relayCandidates(relay, team))
    }

    @Test fun warningsAndTheSwimmersLine() {
        val base = session()
        val boy = base.athletes.first { it.gender == dev.onemeet.core.model.Gender.MALE } // (the warning doesn't check the team)
        val girl = base.athletesOf(team).first { it.gender == dev.onemeet.core.model.Gender.FEMALE && base.ageOf(it) in 11..12 }
        val r = dev.onemeet.core.model.Swimmer.Relay(team, 'A', listOf(girl.id, boy.id))
        assertEquals(listOf("${boy.displayName} doesn't match this event's gender"), base.relayWarnings(relay, r))
        assertTrue(base.fitsRelay(girl, relay))
        assertEquals("1) ${girl.sortName}  2) ${boy.sortName}", base.relaySwimmers(r))
        assertEquals(null, base.relaySwimmers(dev.onemeet.core.model.Swimmer.Relay(team, 'A')))
    }

    @Test fun mastersRelaysWarnAboutTheSummedAge() {
        // In a Masters meet the 11-12 relay's age group is for the four ages added up: 11-12 can't be met.
        val masters = MeetSession(sample.copy(meet = sample.meet.copy(masters = true), events = sample.events + relay))
        val girls = masters.athletesOf(team).filter { it.gender == dev.onemeet.core.model.Gender.FEMALE }.take(4)
        val ages = girls.sumOf { masters.ageOf(it) }
        assertEquals(
            girls.map { "${it.displayName} is ${masters.ageOf(it)}, under the Masters minimum of 18" } +
                "The swimmers' ages add up to $ages, outside the 11-12 age group",
            masters.relayWarnings(relay, dev.onemeet.core.model.Swimmer.Relay(team, 'A', girls.map { it.id })),
        )
        assertTrue(!masters.fitsRelay(girls.first(), relay))
    }
}

class EntryLimitWarningsTest {
    private val sample = SampleMeet.create()

    @Test fun dailyAndSessionLimitsWarn() {
        // Session 1 (Saturday) swims events 1-12; limit the session and the day to 1 individual event.
        val sessions = sample.sessions.map { if (it.number == 1) it.copy(maxIndividualEntries = 1) else it }
        val session = MeetSession(sample.copy(meet = sample.meet.copy(maxIndividualEntriesPerDay = 1), sessions = sessions))
        // Someone with two Saturday events: re-checking one of them (as when editing it) counts the other.
        val (athlete, saturday) = session.athletes.map { a -> a to session.individualEntriesOf(a.id).filter { session.event(it.eventId)!!.number <= 12 } }
            .first { (_, entries) -> entries.size >= 2 }
        val entry = saturday.first()
        val warnings = session.entryWarnings(athlete.id, entry.eventId, entry.seedTime, entry.seedCourse, ignoring = entry.id)
        assertTrue(warnings.any { "maximum of 1 individual events in Session 1: Saturday Morning" in it }, "$warnings")
        assertTrue(warnings.any { "maximum of 1 individual events on 2026-12-12" in it }, "$warnings")
        val sunday = session.individualEntriesOf(athlete.id).first { session.event(it.eventId)!!.number > 12 }
        assertTrue(session.entryWarnings(athlete.id, sunday.eventId, sunday.seedTime, sunday.seedCourse, ignoring = sunday.id).none { "on 2026-12-1" in it }, "Sunday's limit counts Sunday only")
    }

    @Test fun relayLimitCountsLegsOnly() {
        val team = sample.teams.first().id
        fun relay(n: Int) = dev.onemeet.core.model.Event(dev.onemeet.core.model.EventId("R$n"), 90 + n, dev.onemeet.core.model.EventGender.MIXED, dev.onemeet.core.model.AgeGroup.OPEN, 200, dev.onemeet.core.model.Stroke.FREESTYLE, isRelay = true)
        val swimmer = sample.athletes.first { it.teamId == team }.id
        val other = sample.athletes.last { it.teamId == team }.id
        val existing = listOf(
            dev.onemeet.core.model.Entry(dev.onemeet.core.model.EntryId("x1"), relay(1).id, dev.onemeet.core.model.Swimmer.Relay(team, 'A', listOf(swimmer))),
            dev.onemeet.core.model.Entry(dev.onemeet.core.model.EntryId("x2"), relay(2).id, dev.onemeet.core.model.Swimmer.Relay(team, 'A', alternates = listOf(other))),
        )
        val session = MeetSession(sample.copy(meet = sample.meet.copy(maxRelaysPerAthlete = 1), events = sample.events + (1..3).map(::relay), entries = sample.entries + existing))
        val name = session.athlete(swimmer)!!.displayName
        assertEquals(listOf("$name already swims the maximum of 1 relays"), session.relayWarnings(relay(3), dev.onemeet.core.model.Swimmer.Relay(team, 'A', listOf(swimmer, other))))
        assertEquals(emptyList(), session.relayWarnings(relay(1), dev.onemeet.core.model.Swimmer.Relay(team, 'A', listOf(swimmer)), editing = dev.onemeet.core.model.EntryId("x1")), "its own relay doesn't count")
        assertEquals(emptyList(), session.relayWarnings(relay(3), dev.onemeet.core.model.Swimmer.Relay(team, 'A', alternates = listOf(swimmer))), "alternates don't count")
    }

    @Test fun eventsInAllCountIndividualAndRelaySwims() {
        val team = sample.teams.first().id
        fun relay(n: Int) = dev.onemeet.core.model.Event(dev.onemeet.core.model.EventId("R$n"), 90 + n, dev.onemeet.core.model.EventGender.MIXED, dev.onemeet.core.model.AgeGroup.OPEN, 200, dev.onemeet.core.model.Stroke.FREESTYLE, isRelay = true)
        val swimmer = sample.entries.mapNotNull { (it.swimmer as? dev.onemeet.core.model.Swimmer.Individual)?.athleteId }
            .first { id -> sample.athletes.first { it.id == id }.teamId == team }
        val individual = sample.entries.count { (it.swimmer as? dev.onemeet.core.model.Swimmer.Individual)?.athleteId == swimmer }
        val existing = dev.onemeet.core.model.Entry(dev.onemeet.core.model.EntryId("x1"), relay(1).id, dev.onemeet.core.model.Swimmer.Relay(team, 'A', listOf(swimmer)))
        val session = MeetSession(sample.copy(meet = sample.meet.copy(maxEventsPerAthlete = individual + 1), events = sample.events + (1..2).map(::relay), entries = sample.entries + existing))
        val name = session.athlete(swimmer)!!.displayName
        val limit = individual + 1
        assertEquals(
            listOf("$name already swims the maximum of $limit events (individual and relay)"),
            session.relayWarnings(relay(2), dev.onemeet.core.model.Swimmer.Relay(team, 'A', listOf(swimmer))),
        )
        assertEquals(emptyList(), session.relayWarnings(relay(1), dev.onemeet.core.model.Swimmer.Relay(team, 'A', listOf(swimmer)), editing = dev.onemeet.core.model.EntryId("x1")), "its own relay doesn't count")
        val notEntered = session.events.first { e -> !e.isRelay && session.entriesFor(e.id).none { (it.swimmer as? dev.onemeet.core.model.Swimmer.Individual)?.athleteId == swimmer } }
        assertTrue(session.entryWarnings(swimmer, notEntered.id, null, null).any { "maximum of $limit events (individual and relay)" in it })
    }
}

class CombinedEventTest {

    private val team = dev.onemeet.core.model.Team(dev.onemeet.core.model.TeamId("T"), "T", "Team")
    private val other = dev.onemeet.core.model.Team(dev.onemeet.core.model.TeamId("U"), "U", "Other")
    private val meet = dev.onemeet.core.model.Meet(
        "Combined", kotlinx.datetime.LocalDate(2026, 6, 1), course = Course.SCY, pool = dev.onemeet.core.model.PoolConfig(8),
        ageUpDate = kotlinx.datetime.LocalDate(2026, 6, 1), scoring = dev.onemeet.core.scoring.ScoringPreset.CHAMPIONSHIP_8,
    )
    private fun athlete(id: String, gender: dev.onemeet.core.model.Gender, age: Int, t: dev.onemeet.core.model.Team = team) =
        dev.onemeet.core.model.Athlete(dev.onemeet.core.model.AthleteId(id), id, id.uppercase(), gender, kotlinx.datetime.LocalDate(2026 - age, 1, 1), t.id)
    private val athletes = listOf(
        athlete("g9", dev.onemeet.core.model.Gender.FEMALE, 9), athlete("g11", dev.onemeet.core.model.Gender.FEMALE, 11, other),
        athlete("g12", dev.onemeet.core.model.Gender.FEMALE, 12), athlete("b10", dev.onemeet.core.model.Gender.MALE, 10, other),
    )
    private val event = dev.onemeet.core.model.Event(
        dev.onemeet.core.model.EventId("E"), 1, dev.onemeet.core.model.EventGender.MIXED, dev.onemeet.core.model.AgeGroup.range(9, 12), 50, dev.onemeet.core.model.Stroke.BUTTERFLY,
        resultsByGender = true, resultAgeGroups = listOf(dev.onemeet.core.model.AgeGroup.range(9, 10), dev.onemeet.core.model.AgeGroup.range(11, 12)),
    )
    private val times = mapOf("g9" to "40.00", "g11" to "36.00", "g12" to "35.00", "b10" to "37.00")
    private val results = athletes.map { a ->
        val entry = dev.onemeet.core.model.Entry(dev.onemeet.core.model.EntryId("n" + a.id.value), event.id, dev.onemeet.core.model.Swimmer.Individual(a.id, a.teamId), heat = 1, lane = 1)
        dev.onemeet.core.results.Result(entry, dev.onemeet.core.time.SwimTime.parse(times.getValue(a.id.value)))
    }
    private val snapshot = dev.onemeet.core.model.MeetSnapshot(meet, listOf(team, other), athletes, listOf(event), results.map { it.entry }, results)
    private val session = MeetSession(snapshot)

    @Test fun placedAndScoredInEachGroup() {
        val groups = session.rankedGroups(event.id)
        assertEquals(listOf("Girls 9-10", "Boys 9-10", "Girls 11-12"), groups.map { it.group!!.label }, "groups without swimmers are left out")
        assertEquals(listOf(listOf("ng9" to 1), listOf("nb10" to 1), listOf("ng12" to 1, "ng11" to 2)), groups.map { g -> g.ranked.map { it.result.entry.id.value to it.place } })
        // 8-place scoring: each group's winner gets 9 points, a second place 7.
        assertEquals(mapOf("ng9" to 9.0, "nb10" to 9.0, "ng12" to 9.0, "ng11" to 7.0), session.pointsOf(event.id).mapKeys { it.key.value })
        assertEquals(mapOf("T" to 18.0, "U" to 16.0), session.teamStandings().associate { it.teamId.value to it.points })
        assertEquals(9.0, session.teamStandings(dev.onemeet.core.scoring.ScoreFilter(gender = dev.onemeet.core.model.EventGender.MALE)).first().points)
        assertEquals(listOf("All events", "Girls", "Boys", "9-10", "11-12"), dev.onemeet.app.ui.scoreFilters(session).map { it.first }, "filters by the groups, not the mixed event")
        assertEquals(1, session.swimsOf(dev.onemeet.core.model.AthleteId("g12")).single().place)
    }

    @Test fun highPointByAgeGroup() {
        val hp = session.highPoint()
        assertEquals(listOf("Girls 9-10", "Boys 9-10", "Girls 11-12"), hp.map { it.first.label })
        assertEquals(listOf("g12" to 9.0, "g11" to 7.0), hp.last().second.map { it.athleteId.value to it.points })
        val report = dev.onemeet.app.reports.Reports.build(session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.HIGH_POINT)).blocks
        val tables = report.filterIsInstance<dev.onemeet.app.reports.Block.Table>()
        assertEquals(listOf("Girls 9-10", "Boys 9-10", "Girls 11-12"), tables.map { it.caption })
        assertEquals(listOf("2", "G11, g11", "U", "2nd", "7"), tables.last().rows.last())
        assertEquals("1st ×2, 3rd", dev.onemeet.app.ui.placesSummary(listOf(2, 0, 1)))
        val none = MeetSession(snapshot.copy(meet = meet.copy(scoring = dev.onemeet.core.scoring.ScoringPreset.NONE)))
        assertEquals(emptyList(), none.highPoint())
    }

    @Test fun highPointLabelsForTheTopSwimmers() {
        fun labels(places: Int?) = (dev.onemeet.app.reports.Reports.build(session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.HIGH_POINT_LABELS, highPointPlaces = places))
            .blocks.single() as dev.onemeet.app.reports.Block.Labels).labels
        assertEquals(listOf("High point · Girls 9-10 · 1st", "High point · Boys 9-10 · 1st", "High point · Girls 11-12 · 1st"), labels(1).map { it.first() })
        assertEquals(listOf("G12, g12", "Team (T)", "9 points"), labels(1).last().subList(1, 4))
        assertEquals(4, labels(null).size)
        // With chosen age groups, everyone 9-12 is in one group.
        val chosen = MeetSession(snapshot.copy(meet = meet.copy(highPointAgeGroups = listOf(dev.onemeet.core.model.AgeGroup.range(9, 12)))))
        assertEquals(listOf("Girls 9-12", "Boys 9-12"), chosen.highPoint().map { it.first.label })
    }

    @Test fun resultsAndLabelsArePerGroup() {
        val results = dev.onemeet.app.reports.Reports.build(session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.RESULTS)).blocks
        val tables = results.filterIsInstance<dev.onemeet.app.reports.Block.Table>()
        assertEquals(listOf("Girls 9-10", "Boys 9-10", "Girls 11-12"), tables.map { it.caption })
        assertEquals(listOf("1", "2"), tables.last().rows.map { it.first() })
        val labels = dev.onemeet.app.reports.Reports.build(session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.AWARD_LABELS))
            .blocks.filterIsInstance<dev.onemeet.app.reports.Block.Labels>().single().labels
        assertEquals(listOf("1st place · Girls 9-10", "1st place · Boys 9-10", "1st place · Girls 11-12", "2nd place · Girls 11-12"), labels.map { it.first() })
    }

    @Test fun recordsAreTheGroups() {
        val record = dev.onemeet.core.model.SwimRecord(
            dev.onemeet.core.model.RecordId("r"), "Meet", dev.onemeet.core.model.EventGender.FEMALE, dev.onemeet.core.model.AgeGroup.range(9, 10), 50,
            dev.onemeet.core.model.Stroke.BUTTERFLY, false, Course.SCY, dev.onemeet.core.time.SwimTime.parse("41.00"),
        )
        val withRecord = MeetSession(snapshot.copy(records = listOf(record)))
        assertEquals(listOf(record), withRecord.recordsBrokenBy(results.first { it.entry.id.value == "ng9" }))
        assertEquals(emptyList(), withRecord.recordsBrokenBy(results.first { it.entry.id.value == "nb10" }), "a boy can't break the girls' record")
    }

    @Test fun swimmersInNoGroupAreNotPlaced() {
        val narrow = MeetSession(snapshot.copy(events = listOf(event.copy(resultAgeGroups = listOf(dev.onemeet.core.model.AgeGroup.range(11, 12))))))
        val groups = narrow.rankedGroups(event.id)
        assertEquals(listOf("Girls 11-12", null), groups.map { it.group?.label })
        assertEquals(listOf(null, null), groups.last().ranked.map { it.place })
        assertEquals(setOf("ng12", "ng11"), narrow.pointsOf(event.id).filterValues { it > 0 }.keys.map { it.value }.toSet())
    }
}

class CombinedRelayTest {
    private val team = dev.onemeet.core.model.Team(dev.onemeet.core.model.TeamId("T"), "T", "Team")
    private val meet = dev.onemeet.core.model.Meet(
        "Masters", kotlinx.datetime.LocalDate(2026, 6, 1), course = Course.SCY, pool = dev.onemeet.core.model.PoolConfig(8), masters = true,
        ageUpDate = kotlinx.datetime.LocalDate(2026, 12, 31), scoring = dev.onemeet.core.scoring.ScoringPreset.CHAMPIONSHIP_8,
    )
    private val f = dev.onemeet.core.model.Gender.FEMALE
    private val m = dev.onemeet.core.model.Gender.MALE
    private fun athlete(id: String, gender: dev.onemeet.core.model.Gender, age: Int) =
        dev.onemeet.core.model.Athlete(dev.onemeet.core.model.AthleteId(id), id, id.uppercase(), gender, kotlinx.datetime.LocalDate(2026 - age, 1, 1), team.id)
    // Women aged 20 (sum 80), women aged 30 (sum 120 → 120-159), and a mixed relay aged 20 (sum 80).
    private val athletes = (1..4).map { athlete("w$it", f, 20) } + (1..4).map { athlete("o$it", f, 30) } + listOf(athlete("x1", f, 20), athlete("x2", m, 20), athlete("x3", f, 20), athlete("x4", m, 20))
    private val event = dev.onemeet.core.model.Event(
        dev.onemeet.core.model.EventId("R"), 1, dev.onemeet.core.model.EventGender.MIXED, dev.onemeet.core.model.AgeGroup.andOver(72), 200, dev.onemeet.core.model.Stroke.FREESTYLE,
        isRelay = true, resultsByGender = true, resultAgeGroups = dev.onemeet.core.model.Event.MASTERS_RELAY_AGE_GROUPS,
    )
    private fun relay(letter: Char, prefix: String, time: String, legs: Int = 4): dev.onemeet.core.results.Result {
        val swimmer = dev.onemeet.core.model.Swimmer.Relay(team.id, letter, (1..legs).map { dev.onemeet.core.model.AthleteId("$prefix$it") })
        return dev.onemeet.core.results.Result(dev.onemeet.core.model.Entry(dev.onemeet.core.model.EntryId("$letter"), event.id, swimmer, heat = 1, lane = letter - 'A' + 1), dev.onemeet.core.time.SwimTime.parse(time))
    }
    private val results = listOf(relay('A', "w", "1:50.00"), relay('B', "o", "1:40.00"), relay('C', "x", "1:45.00"), relay('D', "w", "1:30.00", legs = 3))
    private val session = MeetSession(dev.onemeet.core.model.MeetSnapshot(meet, listOf(team), athletes, listOf(event), results.map { it.entry }, results))

    @Test fun relaysArePlacedBySummedAgeAndGender() {
        val groups = session.rankedGroups(event.id)
        assertEquals(listOf("Women 72-99", "Mixed 72-99", "Women 120-159", null), groups.map { it.group?.label })
        assertEquals(listOf(1, 1, 1, null), groups.map { it.ranked.single().place }, "each relay wins its group; one without four legs isn't placed")
        // Each group scores as a relay: 8-place relay points are 18 for a win.
        assertEquals(54.0, session.teamStandings().single().points)
        assertEquals(listOf(true, true, true), session.scoringUnits(event).map { it.isRelay })
        assertEquals("Not all swimmers named, or in no group (not placed)", event.outsideGroupsLabel)
        val tables = dev.onemeet.app.reports.Reports.build(session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.RESULTS)).blocks
            .filterIsInstance<dev.onemeet.app.reports.Block.Table>()
        assertEquals(listOf("Women 72-99", "Mixed 72-99", "Women 120-159", event.outsideGroupsLabel), tables.map { it.caption })
    }
}
