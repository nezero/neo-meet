package dev.neomeet.app

import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.seeding.Heat
import dev.neomeet.core.seeding.Seeder
import dev.neomeet.core.seeding.SeedingMethod
import dev.neomeet.core.time.AgeCalculator
import dev.neomeet.core.time.CourseConverter
import dev.neomeet.core.time.SwimTime
import kotlin.random.Random

/**
 * Read-only, indexed view of one meet's data, built from a [MeetSnapshot] loaded from the meet file.
 */
class MeetSession(
    val meet: Meet,
    val teams: List<Team>,
    val athletes: List<Athlete>,
    val events: List<Event>,
    val entries: List<Entry>,
    private val converter: CourseConverter = CourseConverter(),
) {
    constructor(snapshot: MeetSnapshot) : this(
        snapshot.meet, snapshot.teams, snapshot.athletes, snapshot.events, snapshot.entries,
    )

    private val teamsById = teams.associateBy { it.id }
    private val athletesById = athletes.associateBy { it.id }
    private val eventsById = events.associateBy { it.id }
    private val entriesByEvent = entries.groupBy { it.eventId }

    fun team(id: TeamId): Team? = teamsById[id]
    fun athlete(id: AthleteId): Athlete? = athletesById[id]
    fun entriesFor(eventId: EventId): List<Entry> = entriesByEvent[eventId].orEmpty()
    fun ageOf(athlete: Athlete): Int = AgeCalculator.ageOn(athlete.birthDate, meet.ageUpDate)
    fun athletesOf(teamId: TeamId): List<Athlete> = athletes.filter { it.teamId == teamId }

    fun swimmerName(swimmer: Swimmer): String = when (swimmer) {
        is Swimmer.Individual -> athlete(swimmer.athleteId)?.sortName ?: swimmer.athleteId.value
        is Swimmer.Relay -> "${team(swimmer.teamId)?.name ?: swimmer.teamId.value} '${swimmer.letter}'"
    }

    /** Seed time converted into the meet's course, so mixed-course entries seed fairly. */
    fun effectiveSeed(entry: Entry): SwimTime? {
        val seed = entry.seedTime ?: return null
        val from = entry.seedCourse ?: return seed
        val event = eventsById.getValue(entry.eventId)
        val distance = converter.equivalentDistance(event.distance, meet.course, from)
        return converter.convert(seed, distance, event.stroke, from, meet.course)
    }

    fun seed(eventId: EventId, method: SeedingMethod, random: Random = Random(eventId.hashCode())): List<Heat> =
        Seeder(meet.pool, random = random).seed(entriesFor(eventId), method, ::effectiveSeed)

    /** Case-insensitive search on name, team code and team name. */
    fun searchAthletes(query: String): List<Athlete> {
        val q = query.trim()
        val sorted = athletes.sortedBy { it.sortName }
        if (q.isEmpty()) return sorted
        return sorted.filter { a ->
            val team = team(a.teamId)
            listOfNotNull(a.firstName, a.lastName, a.preferredName, team?.code, team?.name).any { it.contains(q, ignoreCase = true) }
        }
    }
}
