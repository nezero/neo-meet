package dev.neomeet.app.reports

import dev.neomeet.app.MeetSession
import dev.neomeet.app.edit.display
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.Session
import dev.neomeet.core.model.SessionId
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.seeding.SeedingMethod
import dev.neomeet.core.time.formatSeed

enum class ReportKind(val title: String) {
    /** Heats and lanes for every event, in swimming order. */
    HEAT_SHEET("Heat Sheet"),

    /** Every event's entries ranked by seed time, before seeding. */
    PSYCH_SHEET("Psych Sheet"),
}

/** What to print: which report, for the whole meet or one session, and how heats are seeded. */
data class ReportRequest(
    val kind: ReportKind,
    /** `null` = the whole meet. */
    val sessionId: SessionId? = null,
    /** Heat sheets only: circle-seed the fastest three heats. */
    val circleSeed: Boolean = false,
)

/** Builds the meet's printable reports from a [MeetSession]. */
object Reports {
    fun build(session: MeetSession, request: ReportRequest): Report {
        val meet = session.meet
        val dates = if (meet.endDate == meet.startDate) "${meet.startDate}" else "${meet.startDate} – ${meet.endDate}"
        val title = request.kind.title + (request.sessionId?.let { id -> session.session(id)?.let { " · Session ${it.number}" } } ?: "")
        val method = if (request.circleSeed) SeedingMethod.Circle(3) else SeedingMethod.Standard
        val blocks = groups(session, request.sessionId).flatMap { (heading, events) ->
            listOfNotNull(heading) + events.flatMap { event ->
                when (request.kind) {
                    ReportKind.HEAT_SHEET -> heatSheet(session, event, method)
                    ReportKind.PSYCH_SHEET -> psychSheet(session, event)
                }
            }
        }
        return Report(title, meet.name, dates, blocks.ifEmpty { listOf(Block.Note("There are no events to print.")) })
    }

    /** Events in swimming order, under their session's heading (when the meet has sessions). */
    private fun groups(session: MeetSession, only: SessionId?): List<Pair<Block.Heading?, List<Event>>> {
        val schedule = session.schedule
        if (schedule.sessions.isEmpty()) return listOf(null to session.events.sortedWith(compareBy({ it.number }, { it.round })))
        val sessions = schedule.sessions.filter { only == null || it.id == only }
            .map { Block.Heading(it.title, it.whenText(), level = 1) to schedule.eventsOf(it) }
        val unscheduled = schedule.unscheduled.takeIf { only == null && it.isNotEmpty() }
            ?.let { listOf(Block.Heading("Events not in a session", level = 1) to it) }.orEmpty()
        return sessions + unscheduled
    }

    private fun eventHeading(session: MeetSession, event: Event, preview: Boolean = false): Block.Heading {
        val detail = listOfNotNull(
            event.round.takeIf { it != Round.TIMED_FINAL }?.label,
            event.qualifyingTime?.let { "Qualifying time ${it.format()}" },
            "Not seeded yet".takeIf { preview },
        ).joinToString(" · ").ifEmpty { null }
        return Block.Heading("Event ${event.number}  ${event.title(session.meet.course)}", detail)
    }

    private fun heatSheet(session: MeetSession, event: Event, method: SeedingMethod): List<Block> {
        val heats = session.heats(event.id, method)
        val heading = eventHeading(session, event, preview = heats.isNotEmpty() && !session.isSeeded(event.id))
        val waiting = session.notInAHeat(event.id).takeIf { it.isNotEmpty() }
            ?.let { Block.Note("Not in a heat: " + it.joinToString(", ") { e -> session.swimmerName(e.swimmer) }) }
        if (heats.isEmpty()) return listOf(heading, waiting ?: Block.Note("No entries"))
        val columns = swimmerColumns(event, first = Column("Lane", 0.55f, Align.RIGHT))
        return listOf(heading) + listOfNotNull(waiting) + heats.map { heat ->
            Block.Table(
                "Heat ${heat.number} of ${heats.size}", columns,
                heat.lanes.map { (lane, entry) -> listOf("$lane") + swimmerCells(session, entry) },
                details(session, event, heat.lanes.map { it.entry }),
            )
        }
    }

    private fun psychSheet(session: MeetSession, event: Event): List<Block> {
        val entries = session.entriesFor(event.id)
        if (entries.isEmpty()) return listOf(eventHeading(session, event), Block.Note("No entries"))
        // Fastest first, no-time entries last; equal times share a rank.
        val ranked = entries.sortedWith(compareBy(nullsLast()) { e: Entry -> session.effectiveSeed(e)?.hundredths })
        val rows = ranked.map { entry ->
            val seed = session.effectiveSeed(entry)
            val rank = if (seed == null) "" else "${1 + ranked.count { other -> session.effectiveSeed(other)?.let { it < seed } == true }}"
            listOf(rank) + swimmerCells(session, entry)
        }
        return listOf(eventHeading(session, event), Block.Table(null, swimmerColumns(event, first = Column("#", 0.55f, Align.RIGHT)), rows, details(session, event, ranked)))
    }

    /** Relays list their swimmers under each row. */
    private fun details(session: MeetSession, event: Event, entries: List<Entry>): List<String?> =
        if (!event.isRelay) emptyList() else entries.map { (it.swimmer as? Swimmer.Relay)?.let(session::relaySwimmers) }

    private fun swimmerColumns(event: Event, first: Column) =
        if (event.isRelay) listOf(first, Column("Relay", 3.4f), Column("Team", 0.9f), Column("Seed time", 1.3f, Align.RIGHT))
        else listOf(first, Column("Name", 3.4f), Column("Age", 0.6f, Align.RIGHT), Column("Team", 0.9f), Column("Seed time", 1.3f, Align.RIGHT))

    /** Name (or relay), [age], team code and seed time; exhibition swims are marked with an x. */
    private fun swimmerCells(session: MeetSession, entry: Entry): List<String> {
        val team = session.team(entry.teamId)?.code.orEmpty()
        val seed = (if (entry.exhibition) "x" else "") + entry.seedTime.formatSeed() + (entry.seedCourse?.let { " ${it.code}" } ?: "")
        return when (val s = entry.swimmer) {
            is Swimmer.Individual -> listOf(session.swimmerName(s), session.athlete(s.athleteId)?.let { "${session.ageOf(it)}" }.orEmpty(), team, seed)
            is Swimmer.Relay -> listOf(session.swimmerName(s), team, seed)
        }
    }
}

/** "Saturday 2026-12-12 · Warm-up 07:30–08:45 · Starts 09:00"; [short] leaves out the warm-up. */
fun Session.whenText(short: Boolean = false): String = buildList {
    add("${day.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }} $day")
    if (!short) {
        val from = warmUpStart?.display()
        val to = warmUpEnd?.display()
        when {
            from != null && to != null -> add("Warm-up $from–$to")
            from != null -> add("Warm-up from $from")
            to != null -> add("Warm-up until $to")
        }
    }
    startTime?.let { add("Starts ${it.display()}") }
}.joinToString(" · ")
