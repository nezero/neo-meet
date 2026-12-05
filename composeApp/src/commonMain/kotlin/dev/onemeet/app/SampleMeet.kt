package dev.onemeet.app

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Athlete
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.core.model.PoolConfig
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.time.AgeCalculator
import dev.onemeet.core.time.SwimTime
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.SessionId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.random.Random

/** Deterministic demo data so the UI has something to show until import/persistence exist. */
object SampleMeet {
    private val FIRST_F = listOf("Ava", "Mia", "Zoe", "Lily", "Emma", "Nora", "Ruby", "Ella", "Ivy", "Maya", "Leah", "Sara")
    private val FIRST_M = listOf("Liam", "Noah", "Owen", "Eli", "Jack", "Leo", "Finn", "Max", "Sam", "Theo", "Ben", "Luke")
    private val LAST = listOf(
        "Adams", "Baker", "Chen", "Diaz", "Evans", "Fischer", "Garcia", "Hughes", "Ito", "Jensen", "Kim", "Lopez",
        "Morris", "Nguyen", "Ortiz", "Patel", "Quinn", "Reyes", "Silva", "Turner", "Usman", "Vance", "Walsh", "Young",
    )

    fun create(seed: Int = 2026): MeetSnapshot {
        val random = Random(seed)
        val meet = Meet(
            name = "One Meet Winter Invitational",
            startDate = LocalDate(2026, 12, 12),
            endDate = LocalDate(2026, 12, 13),
            course = Course.SCY,
            pool = PoolConfig(8),
            maxIndividualEntriesPerAthlete = 5,
        )
        val teams = listOf(
            Team(TeamId("AQ"), "AQ", "Aqua Comets", "PC"),
            Team(TeamId("BS"), "BS", "Bay Sharks", "PC"),
            Team(TeamId("RT"), "RT", "Riptide Swim Club", "SI"),
            Team(TeamId("WV"), "WV", "Wave Runners", "SI"),
        )

        val athletes = (1..96).map { i ->
            val gender = if (i % 2 == 0) Gender.FEMALE else Gender.MALE
            val first = (if (gender == Gender.FEMALE) FIRST_F else FIRST_M).random(random)
            Athlete(
                id = AthleteId("A$i"),
                firstName = first,
                lastName = LAST.random(random),
                gender = gender,
                birthDate = LocalDate(2010 + random.nextInt(8), 1 + random.nextInt(12), 1 + random.nextInt(28)),
                teamId = teams[i % teams.size].id,
            )
        }

        val ageGroups = listOf(AgeGroup.andUnder(10), AgeGroup.range(11, 12), AgeGroup.andOver(13))
        val strokes = listOf(100 to Stroke.FREESTYLE, 50 to Stroke.BACKSTROKE, 100 to Stroke.BREASTSTROKE, 200 to Stroke.MEDLEY)
        var number = 0
        val events = strokes.flatMap { (distance, stroke) ->
            ageGroups.flatMap { group ->
                listOf(EventGender.FEMALE, EventGender.MALE).map { gender ->
                    number++
                    Event(EventId("E$number"), number, gender, group, distance, stroke)
                }
            }
        }

        val entries = buildList {
            for (event in events) {
                val eligible = athletes.filter { a ->
                    event.gender.accepts(a.gender) && AgeCalculator.ageOn(a.birthDate, meet.ageUpDate) in event.ageGroup
                }
                eligible.filter { random.nextInt(100) < 75 }.forEach { a ->
                    val base = when (event.stroke) {
                        Stroke.FREESTYLE -> 55.0
                        Stroke.BACKSTROKE -> 30.0
                        Stroke.BREASTSTROKE -> 68.0
                        else -> 140.0
                    }
                    val age = AgeCalculator.ageOn(a.birthDate, meet.ageUpDate)
                    val seconds = base * (1.0 + (17 - age) * 0.06) * (0.92 + random.nextDouble() * 0.25)
                    val noTime = random.nextInt(100) < 8
                    val fromLongCourse = !noTime && random.nextInt(100) < 15
                    add(
                        Entry(
                            id = EntryId("${event.id.value}-${a.id.value}"),
                            eventId = event.id,
                            swimmer = Swimmer.Individual(a.id, a.teamId),
                            seedTime = if (noTime) null else SwimTime.fromSeconds(if (fromLongCourse) seconds * 1.12 else seconds),
                            seedCourse = if (fromLongCourse) Course.LCM else null,
                        ),
                    )
                }
            }
        }
        // Freestyle and backstroke on Saturday, breaststroke and IM on Sunday.
        fun session(n: Int, day: LocalDate, name: String, events: List<Event>) = Session(
            SessionId("S$n"), n, day, name, LocalTime(7, 30), LocalTime(8, 45), LocalTime(9, 0), events.map { it.id },
        )
        val sessions = listOf(
            session(1, meet.startDate, "Saturday Morning", events.take(12)),
            session(2, meet.endDate, "Sunday Morning", events.drop(12)),
        )
        return MeetSnapshot(meet, teams, athletes, events, entries, sessions = sessions)
    }
}
