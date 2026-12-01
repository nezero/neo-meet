package dev.neomeet.core

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.results.Result
import dev.neomeet.core.results.ResultStatus
import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate

/** Small builders that keep tests focused on the behaviour under test. */
object Fixtures {
    val EVENT_ID = EventId("e1")

    fun t(text: String): SwimTime = SwimTime.parse(text)

    fun event(
        number: Int = 1,
        gender: EventGender = EventGender.FEMALE,
        ageGroup: AgeGroup = AgeGroup.OPEN,
        distance: Int = 100,
        stroke: Stroke = Stroke.FREESTYLE,
        isRelay: Boolean = false,
        qualifyingTime: SwimTime? = null,
    ) = Event(EventId("e$number"), number, gender, ageGroup, distance, stroke, isRelay, qualifyingTime = qualifyingTime)

    fun athlete(
        id: String = "a1",
        gender: Gender = Gender.FEMALE,
        birthDate: LocalDate = LocalDate(2014, 6, 15),
        team: String = "T1",
    ) = Athlete(AthleteId(id), "First$id", "Last$id", gender, birthDate, TeamId(team))

    fun entry(
        id: String,
        seed: String? = null,
        team: String = "T1",
        exhibition: Boolean = false,
    ) = Entry(
        id = EntryId(id),
        eventId = EVENT_ID,
        swimmer = Swimmer.Individual(AthleteId(id), TeamId(team)),
        seedTime = seed?.let(SwimTime::parse),
        exhibition = exhibition,
    )

    /** Entries `s1..sN` where `s1` is fastest. */
    fun entries(count: Int, baseHundredths: Int = 6_000): List<Entry> =
        (1..count).map { i ->
            Entry(EntryId("s$i"), EVENT_ID, Swimmer.Individual(AthleteId("s$i"), TeamId("T1")), SwimTime(baseHundredths + i * 10))
        }

    fun result(
        id: String,
        time: String?,
        team: String = "T1",
        status: ResultStatus = ResultStatus.OK,
        exhibition: Boolean = false,
    ) = Result(entry(id, team = team, exhibition = exhibition), time?.let(SwimTime::parse), status)
}
