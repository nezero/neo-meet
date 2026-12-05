package dev.onemeet.app.reports

import dev.onemeet.app.shown
import dev.onemeet.app.MeetSession
import dev.onemeet.app.edit.display
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.Round
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.SessionId
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.seeding.SeedingMethod
import dev.onemeet.core.time.formatSeed
import dev.onemeet.app.ui.eventLabel

enum class ReportKind(val title: String) {
    /** Heats and lanes for every event, in swimming order. */
    HEAT_SHEET("Heat Sheet"),

    /** Every event's entries ranked by seed time, before seeding. */
    PSYCH_SHEET("Psych Sheet"),

    /** Places and times of every event with results. */
    RESULTS("Results"),

    /** One page per lane for its timers: every seeded heat in that lane, with space for their watch times. */
    LANE_TIMER_SHEETS("Lane Timer Sheets"),

    /** Each team's swimmers with their times, places and points, a page per team. */
    RESULTS_BY_TEAM("Results by Team"),

    /** The time standards each swimmer achieved, by team. */
    STANDARDS_ACHIEVED("Standards Achieved"),

    /** Team standings: all events, then by gender and age group. */
    TEAM_SCORES("Team Scores"),

    /** High-point swimmers in each gender and age group. */
    HIGH_POINT("High-Point Awards"),

    /** Each team's swimmers and their events, for coaches to check. */
    ENTRIES_BY_TEAM("Entries by Team"),

    /** What each team owes under the meet's entry fees, a page per team. */
    INVOICES("Invoices"),

    /** Award labels for placed swimmers, on 3 × 10 label sheets. */
    AWARD_LABELS("Award Labels"),

    /** Award labels for the top high-point swimmers of each gender and age group. */
    HIGH_POINT_LABELS("High-Point Labels"),
    ;

    /** Made event by event, so it can be printed for one session or one event ([ReportRequest.eventNumber]). */
    val perEvent: Boolean get() = this in listOf(HEAT_SHEET, PSYCH_SHEET, RESULTS, LANE_TIMER_SHEETS, AWARD_LABELS)
}

/** What to print: which report, for the whole meet or one session, and how heats are seeded. */
data class ReportRequest(
    val kind: ReportKind,
    /** `null` = the whole meet. */
    val sessionId: SessionId? = null,
    /** Heat sheets only: circle-seed the fastest three heats. */
    val circleSeed: Boolean = false,
    /** Award labels only: places 1 to this get a label (`null` = every placed swimmer). */
    val labelPlaces: Int? = 8,
    /** High-point labels only: the swimmers ranked 1 to this in each category get one (`null` = every one). */
    val highPointPlaces: Int? = 3,
    /** Only the events with this number (every round of it); `null` = as [sessionId] says. Reports of the whole meet ignore it. */
    val eventNumber: Int? = null,
)

/** Builds the meet's printable reports from a [MeetSession]. */
object Reports {
    fun build(session: MeetSession, request: ReportRequest): Report {
        val meet = session.meet
        val dates = if (meet.endDate == meet.startDate) meet.startDate.shown() else "${meet.startDate.shown()} – ${meet.endDate.shown()}"
        val title = request.kind.title + (request.sessionId?.let { id -> session.session(id)?.let { " · Session ${it.number}" } } ?: "") +
            (request.eventNumber?.takeIf { request.kind.perEvent }?.let { " · Event $it" } ?: "")
        val method = if (request.circleSeed) SeedingMethod.Circle(3) else SeedingMethod.Standard
        if (request.kind == ReportKind.TEAM_SCORES) return Report(title, meet.name, dates, teamScores(session))
        if (request.kind == ReportKind.HIGH_POINT) return Report(title, meet.name, dates, highPoint(session))
        if (request.kind == ReportKind.ENTRIES_BY_TEAM) return Report(title, meet.name, dates, entriesByTeam(session))
        if (request.kind == ReportKind.RESULTS_BY_TEAM) return Report(title, meet.name, dates, resultsByTeam(session))
        if (request.kind == ReportKind.STANDARDS_ACHIEVED) return Report(title, meet.name, dates, standardsAchieved(session))
        if (request.kind == ReportKind.INVOICES) return Report(title, meet.name, dates, invoices(session))
        if (request.kind == ReportKind.AWARD_LABELS) {
            val labels = groups(session, request.sessionId, request.eventNumber).flatMap { it.second }.flatMap { awardLabels(session, it, request.labelPlaces) }
            return Report(title, meet.name, dates, listOf(if (labels.isEmpty()) Block.Note("There are no placed results yet.") else Block.Labels(labels)))
        }
        if (request.kind == ReportKind.HIGH_POINT_LABELS) {
            val labels = highPointLabels(session, request.highPointPlaces)
            return Report(title, meet.name, dates, listOf(if (labels.isEmpty()) Block.Note("No swimmer has high points yet.") else Block.Labels(labels)))
        }
        if (request.kind == ReportKind.LANE_TIMER_SHEETS) {
            return Report(title, meet.name, dates, laneTimerSheets(session, groups(session, request.sessionId, request.eventNumber).flatMap { it.second }))
        }
        val starts = if (request.kind == ReportKind.HEAT_SHEET) estimatedStarts(session) else emptyMap()
        val blocks = groups(session, request.sessionId, request.eventNumber).flatMap { (heading, events) ->
            listOfNotNull(heading) + events.flatMap { event ->
                when (request.kind) {
                    ReportKind.HEAT_SHEET -> heatSheet(session, event, method, starts[event.id])
                    ReportKind.PSYCH_SHEET -> psychSheet(session, event)
                    ReportKind.RESULTS -> results(session, event)
                    ReportKind.LANE_TIMER_SHEETS, ReportKind.TEAM_SCORES, ReportKind.HIGH_POINT, ReportKind.ENTRIES_BY_TEAM, ReportKind.INVOICES, ReportKind.AWARD_LABELS,
                    ReportKind.RESULTS_BY_TEAM, ReportKind.STANDARDS_ACHIEVED -> emptyList()
                }
            }
        }.dropHeadingsWithoutContent()
        val empty = when {
            request.eventNumber != null && session.events.none { it.number == request.eventNumber } -> "There's no event ${request.eventNumber}."
            request.kind == ReportKind.RESULTS && request.eventNumber != null -> "Event ${request.eventNumber} has no results yet."
            request.kind == ReportKind.RESULTS -> "There are no results yet."
            else -> "There are no events to print."
        }
        return Report(title, meet.name, dates, blocks.ifEmpty { listOf(Block.Note(empty)) })
    }

    /** Events in swimming order, under their session's heading (when the meet has sessions). */
    private fun groups(session: MeetSession, only: SessionId?, eventNumber: Int? = null): List<Pair<Block.Heading?, List<Event>>> {
        val schedule = session.schedule
        fun List<Event>.picked() = if (eventNumber == null) this else filter { it.number == eventNumber }
        if (schedule.sessions.isEmpty()) return listOf(null to session.events.sortedWith(compareBy({ it.number }, { it.round })).picked())
        val sessions = schedule.sessions.filter { only == null || it.id == only }
            .map { Block.Heading(it.title, it.whenText(), level = 1) to schedule.eventsOf(it).picked() }
        val unscheduled = schedule.unscheduled.picked().takeIf { only == null && it.isNotEmpty() }
            ?.let { listOf(Block.Heading("Events not in a session", level = 1) to it) }.orEmpty()
        return (sessions + unscheduled).filter { eventNumber == null || it.second.isNotEmpty() }
    }

    /**
     * When each event of a session with a start time should start, from the Sessions screen's estimate
     * (`MeetSession.timeline`). Events without swimmers have none.
     */
    fun estimatedStarts(session: MeetSession): Map<dev.onemeet.core.model.EventId, kotlinx.datetime.LocalTime> =
        session.sessions.filter { it.startTime != null }.flatMap { s ->
            val timeline = session.timeline(s)
            timeline.events.filter { it.heats > 0 }.mapNotNull { slot -> timeline.startOf(slot.eventId, s.startTime!!)?.let { slot.eventId to it } }
        }.toMap()

    private fun eventHeading(session: MeetSession, event: Event, preview: Boolean = false, start: kotlinx.datetime.LocalTime? = null): Block.Heading {
        val detail = listOfNotNull(
            start?.let { "Starts about ${it.display()}" },
            event.round.takeIf { it != Round.TIMED_FINAL }?.label,
            event.qualifyingTime?.let { "Qualifying time ${it.format()}" },
            event.cutoffTime?.let { "Slower than ${it.format()}" },
            "Not seeded yet".takeIf { preview },
        ).joinToString(" · ").ifEmpty { null }
        return Block.Heading("Event ${event.number}  ${event.title(session.meet.course)}", detail)
    }

    private fun heatSheet(session: MeetSession, event: Event, method: SeedingMethod, start: kotlinx.datetime.LocalTime? = null): List<Block> {
        val heats = session.heats(event.id, method)
        val heading = eventHeading(session, event, preview = heats.isNotEmpty() && !session.isSeeded(event.id), start = start)
        val records = session.recordsFor(event).map { Block.Note(it.describe()) }
        val waiting = session.notInAHeat(event.id).takeIf { it.isNotEmpty() }
            ?.let { Block.Note("Not in a heat: " + it.joinToString(", ") { e -> session.swimmerName(e.swimmer) }) }
        if (heats.isEmpty()) return listOf(heading) + records + (waiting ?: Block.Note("No entries"))
        val columns = swimmerColumns(event, first = Column("Lane", 0.55f, Align.RIGHT))
        return listOf(heading) + records + listOfNotNull(waiting) + heats.map { heat ->
            Block.Table(
                session.heatLabel(event, heat.number, heats.size), columns,
                heat.lanes.map { (lane, entry) ->
                    val cells = listOf("$lane") + swimmerCells(session, entry)
                    if (session.isScratched(entry.id)) cells.dropLast(1) + "SCR" else cells
                },
                details(session, event, heat.lanes.map { it.entry }),
            )
        }
    }

    private fun psychSheet(session: MeetSession, event: Event): List<Block> {
        val entries = session.entriesFor(event.id).filter { !session.isScratched(it.id) }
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

    /** An event's places and times; events without results are left out. */
    private fun results(session: MeetSession, event: Event): List<Block> {
        val groups = session.rankedGroups(event.id)
        if (groups.isEmpty()) return emptyList()
        val columns = swimmerColumns(event, first = Column("Place", 0.6f, Align.RIGHT)).let { it.dropLast(1) + Column("Seed", 1.1f, Align.RIGHT) + Column("Time", 1.3f, Align.RIGHT) }
        // A combined event has a table per result group, captioned with the group.
        val tables = groups.map { g -> resultsTable(session, columns, g.ranked, if (event.isCombined) g.group?.label ?: event.outsideGroupsLabel else null) }
        // Until the referee makes them official, results say so (posted results can still change).
        return listOfNotNull(eventHeading(session, event), Block.Note("Unofficial results").takeIf { !event.official }) + tables
    }

    private fun resultsTable(session: MeetSession, columns: List<Column>, ranked: List<dev.onemeet.core.results.RankedResult>, caption: String?): Block.Table {
        val rows = ranked.map { r ->
            val result = r.result
            val time = timeText(result)
            listOf(r.place?.toString().orEmpty()) + swimmerCells(session, result.entry).dropLast(1) + seedText(result.entry) + time
        }
        val details = ranked.map { r ->
            listOfNotNull(
                session.recordsBrokenBy(r.result).takeIf { it.isNotEmpty() }?.joinToString(", ") { "New ${it.set} record (was ${it.time.format()})" },
                session.standardsAchievedBy(r.result).firstOrNull()?.let { "Achieved ${it.set}" },
                r.result.dqReason?.let { "DQ: $it" },
                (r.result.entry.swimmer as? Swimmer.Relay)?.let(session::relaySwimmers),
            ).joinToString("   ").ifEmpty { null }
        }
        return Block.Table(caption, columns, rows, details.takeIf { d -> d.any { it != null } }.orEmpty())
    }

    /**
     * One page per lane: every heat swum in that lane (seeded events only, in swimming order), with
     * blank columns for the timers' watch times.
     */
    private fun laneTimerSheets(session: MeetSession, events: List<Event>): List<Block> {
        val seeded = events.filter { session.isSeeded(it.id) }
        val notSeeded = events.filter { !session.isSeeded(it.id) && session.entriesFor(it.id).isNotEmpty() }
        val note = notSeeded.takeIf { it.isNotEmpty() }
            ?.let { Block.Note("Not seeded yet, so not on these sheets: event " + it.joinToString(", ") { e -> "${e.number}" }) }
        val columns = listOf(
            Column("Event", 0.6f, Align.RIGHT), Column("Heat", 0.5f, Align.RIGHT), Column("Swimmer", 2.6f), Column("Team", 0.7f),
            Column("Watch 1", 1f), Column("Watch 2", 1f), Column("Watch 3", 1f),
        )
        val blank = "________"
        val lanes = session.meet.pool.usableLanes
        val sheets = lanes.mapNotNull { lane ->
            val rows = seeded.flatMap { event ->
                session.heats(event.id).mapNotNull { heat ->
                    heat.lanes.firstOrNull { it.lane == lane }?.let { (_, entry) ->
                        listOf("${event.number}", "${heat.number}", session.swimmerName(entry.swimmer), session.team(entry.teamId)?.code.orEmpty(), blank, blank, blank)
                    }
                }
            }
            if (rows.isEmpty()) null else listOf(Block.Heading("Lane $lane", "Write each swimmer's time from your watch", level = 1), Block.Table(null, columns, rows, writeIn = true))
        }.flatten()
        return listOfNotNull(note) + sheets.ifEmpty { listOf(Block.Note("No seeded heats to print. Seed the events first.")) }
    }

    /** A page per team: each swimmer (by name) and their events, then the team's relays. */
    private fun entriesByTeam(session: MeetSession): List<Block> {
        val teams = session.teams.sortedBy { it.code }.filter { t -> session.entries.any { it.teamId == t.id } }
        if (teams.isEmpty()) return listOf(Block.Note("There are no entries yet."))
        val columns = listOf(Column("Event", 0.6f, Align.RIGHT), Column("Swim", 3.6f), Column("Seed", 1.1f, Align.RIGHT), Column("Heat / lane", 1.1f, Align.RIGHT))
        fun where(e: Entry) = e.heat?.let { "${it} / ${e.lane}" } ?: if (session.isScratched(e.id)) "scratched" else ""
        return teams.flatMap { team ->
            val swimmers = session.athletesOf(team.id).sortedBy { it.sortName }.mapNotNull { a ->
                val entries = session.individualEntriesOf(a.id).mapNotNull { e -> session.event(e.eventId)?.let { it to e } }.sortedBy { it.first.number }
                if (entries.isEmpty()) null else Block.Table(
                    "${session.nameOf(a)} (${session.ageOf(a)})", columns,
                    entries.map { (ev, e) -> listOf("${ev.number}", eventLabel(ev, session.meet.course), seedText(e), where(e)) },
                )
            }
            val relays = session.entries.filter { it.teamId == team.id && it.swimmer is Swimmer.Relay }
                .mapNotNull { e -> session.event(e.eventId)?.let { it to e } }.sortedBy { it.first.number }
            val relayTable = relays.takeIf { it.isNotEmpty() }?.let { list ->
                Block.Table(
                    "Relays", columns,
                    list.map { (ev, e) -> listOf("${ev.number}", eventLabel(ev, session.meet.course) + " '${(e.swimmer as Swimmer.Relay).letter}'", seedText(e), where(e)) },
                    list.map { (_, e) -> session.relaySwimmers(e.swimmer as Swimmer.Relay) },
                )
            }
            val count = session.entries.count { it.teamId == team.id }
            listOf(Block.Heading("${team.code}  ${team.name}", "${swimmers.size} swimmers, $count entries", level = 1)) +
                listOfNotNull(team.contactLine?.let(Block::Note)) + swimmers + listOfNotNull(relayTable)
        }
    }

    /** "x1:02.34" (exhibition), "DQ 1:05.00", "NS". */
    private fun timeText(result: dev.onemeet.core.results.Result): String = when (result.status) {
        dev.onemeet.core.results.ResultStatus.OK -> (if (result.entry.exhibition) "x" else "") + result.time!!.format()
        else -> result.status.code + (result.time?.let { " ${it.format()}" } ?: "")
    }

    /** A page per team: each swimmer's swims with results (time, place, points), then the relays. */
    private fun resultsByTeam(session: MeetSession): List<Block> {
        val course = session.meet.course
        val columns = listOf(Column("Event", 0.6f, Align.RIGHT), Column("Swim", 3.2f), Column("Time", 1.3f, Align.RIGHT), Column("Place", 0.7f, Align.RIGHT), Column("Points", 0.8f, Align.RIGHT))
        fun row(s: MeetSession.Swim, swim: String) = listOf(
            "${s.event.number}", swim, timeText(s.result!!), s.place?.toString().orEmpty(), if (s.points > 0) dev.onemeet.app.ui.formatPoints(s.points) else "",
        )
        fun detail(s: MeetSession.Swim) = listOfNotNull(
            s.event.round.takeIf { it != Round.TIMED_FINAL }?.label,
            session.recordsBrokenBy(s.result!!).takeIf { it.isNotEmpty() }?.joinToString(", ") { "New ${it.set} record" },
            session.standardsAchievedBy(s.result).firstOrNull()?.let { "Achieved ${it.set}" },
            s.result.dqReason?.let { "DQ: $it" },
        ).joinToString("   ").ifEmpty { null }
        val teams = session.teams.sortedBy { it.code }.filter { t -> session.results.any { it.entry.teamId == t.id } }
        if (teams.isEmpty()) return listOf(Block.Note("There are no results yet."))
        return teams.flatMap { team ->
            val swimmers = session.athletesOf(team.id).sortedBy { it.sortName }.mapNotNull { a ->
                val swims = session.swimsOf(a.id).filter { it.relayRole == null && it.result != null }
                if (swims.isEmpty()) null else Block.Table(
                    "${session.nameOf(a)} (${session.ageOf(a)})", columns,
                    swims.map { row(it, eventLabel(it.event, course)) }, swims.map(::detail),
                )
            }
            val relays = session.eventsInOrder.flatMap { ev ->
                session.entriesFor(ev.id).filter { it.teamId == team.id && it.swimmer is Swimmer.Relay }.mapNotNull { e ->
                    val result = session.resultOf(e.id) ?: return@mapNotNull null
                    MeetSession.Swim(ev, e, result, session.ranked(ev.id).firstOrNull { it.result.entry.id == e.id }?.place, session.pointsOf(ev.id)[e.id] ?: 0.0, null)
                }
            }
            val relayTable = relays.takeIf { it.isNotEmpty() }?.let { list ->
                Block.Table(
                    "Relays", columns,
                    list.map { row(it, eventLabel(it.event, course) + " '${(it.entry.swimmer as Swimmer.Relay).letter}'") },
                    list.map { s -> listOfNotNull(detail(s), session.relaySwimmers(s.entry.swimmer as Swimmer.Relay)).joinToString("   ").ifEmpty { null } },
                )
            }
            val points = session.teamStandings(dev.onemeet.core.scoring.ScoreFilter()).firstOrNull { it.teamId == team.id }?.points
            val summary = listOfNotNull(plural(swimmers.size, "swimmer"), points?.takeIf { session.meet.scoring.rules != null }?.let { "${dev.onemeet.app.ui.formatPoints(it)} points" }).joinToString(", ")
            listOf(Block.Heading("${team.code}  ${team.name}", summary, level = 1)) + swimmers + listOfNotNull(relayTable)
        }
    }

    /** By team, each swimmer who achieved a time standard: the swims and the hardest standard each made. */
    private fun standardsAchieved(session: MeetSession): List<Block> {
        if (session.standards.isEmpty()) return listOf(Block.Note("This meet has no time standards. Add them in Meet → Time standards."))
        val course = session.meet.course
        val columns = listOf(Column("Event", 0.6f, Align.RIGHT), Column("Swim", 3.6f), Column("Time", 1.3f, Align.RIGHT), Column("Standard", 1.3f))
        val blocks = session.teams.sortedBy { it.code }.flatMap { team ->
            val swimmers = session.athletesOf(team.id).sortedBy { it.sortName }.mapNotNull { a ->
                val made = session.swimsOf(a.id).filter { it.relayRole == null }
                    .mapNotNull { s -> s.result?.let(session::standardsAchievedBy)?.firstOrNull()?.let { s to it } }
                if (made.isEmpty()) null else Block.Table(
                    "${session.nameOf(a)} (${session.ageOf(a)}): " + session.standardsAchieved(a.id).joinToString(", ") { (set, n) -> if (n > 1) "$set ×$n" else set },
                    columns,
                    made.map { (s, std) -> listOf("${s.event.number}", eventLabel(s.event, course), s.result!!.time!!.format(), std.set) },
                )
            }
            if (swimmers.isEmpty()) emptyList()
            else listOf(Block.Heading("${team.code}  ${team.name}", plural(swimmers.size, "swimmer"))) + swimmers
        }
        return blocks.ifEmpty { listOf(Block.Note("No swimmer has achieved a time standard yet.")) }
    }

    private fun plural(n: Int, one: String) = "$n ${if (n == 1) one else one + "s"}"

    /** One label per placed swimmer (up to [places]): place, swimmer, team, event, time, meet. */
    private fun awardLabels(session: MeetSession, event: Event, places: Int?): List<List<String>> = session.rankedGroups(event.id).flatMap { g ->
        g.ranked.filter { r -> r.place != null && (places == null || r.place!! <= places) }.sortedBy { it.place }.map { r ->
            val entry = r.result.entry
            val team = session.team(entry.teamId)
            listOf(
                "${ordinal(r.place!!)} place" + (g.group?.let { " · ${it.label}" } ?: ""),
                session.swimmerName(entry.swimmer),
                team?.let { "${it.name} (${it.code})" }.orEmpty(),
                "Event ${event.number} · ${eventLabel(event, session.meet.course)}",
                r.result.time?.format().orEmpty(),
                "${session.meet.name} · ${session.meet.startDate.shown()}",
            )
        }
    }

    /** How the meet's high points are counted, for the Scores screen and the printout. */
    fun highPointNote(meet: dev.onemeet.core.model.Meet): String {
        val from = when (meet.highPointRelays) {
            dev.onemeet.core.scoring.HighPointRelays.NONE -> "Points from individual events."
            dev.onemeet.core.scoring.HighPointRelays.SHARED -> "Points from individual events, plus a quarter of each relay's points for each of its swimmers."
            dev.onemeet.core.scoring.HighPointRelays.FULL -> "Points from individual events, plus each relay's points for each of its swimmers."
        }
        return "$from Ties go to the swimmer with more first places in individual events, then more seconds, and so on."
    }

    /** One label per high-point swimmer ranked 1 to [places] (ties included) in each gender and age group. */
    private fun highPointLabels(session: MeetSession, places: Int?): List<List<String>> = session.highPoint().flatMap { (category, standings) ->
        standings.filter { places == null || it.rank <= places }.map { s ->
            val team = session.team(s.teamId)
            listOf(
                "High point · ${category.label} · ${ordinal(s.rank)}",
                session.athlete(s.athleteId)?.let(session::nameOf) ?: s.athleteId.value,
                team?.let { "${it.name} (${it.code})" }.orEmpty(),
                "${dev.onemeet.app.ui.formatPoints(s.points)} points",
                "",
                "${session.meet.name} · ${session.meet.startDate.shown()}",
            )
        }
    }

    /** 1st, 2nd, 3rd, 4th … 11th, 12th, 13th, 21st … */
    fun ordinal(n: Int): String {
        val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        return "$n$suffix"
    }

    /** A page per team with entries: its invoice lines and total. */
    private fun invoices(session: MeetSession): List<Block> {
        val fees = session.meet.fees
        if (fees.isFree) return listOf(Block.Note("This meet has no entry fees. Set them in meet setup."))
        val snapshot = dev.onemeet.core.model.MeetSnapshot(session.meet, session.teams, session.athletes, session.events, session.entries, session.results, session.sessions)
        val columns = listOf(Column("Item", 3f), Column("Quantity", 1f, Align.RIGHT), Column("Price", 1f, Align.RIGHT), Column("Amount", 1.2f, Align.RIGHT))
        val invoices = session.teams.sortedBy { it.code }.map { it to dev.onemeet.core.model.Invoices.forTeam(snapshot, it.id) }.filter { it.second.lines.isNotEmpty() }
        if (invoices.isEmpty()) return listOf(Block.Note("There are no entries yet."))
        return invoices.flatMap { (team, invoice) ->
            listOfNotNull(
                Block.Heading("${team.code}  ${team.name}", "Invoice for entries", level = 1),
                team.contactLine?.let(Block::Note),
                Block.Table(
                    null, columns,
                    invoice.lines.map { listOf(it.description, "${it.quantity}", fees.format(it.unitPrice), fees.format(it.amount)) } +
                        listOf(listOf("Total", "", "", fees.format(invoice.total))),
                ),
            )
        }
    }

    /** The high-point swimmers of each gender and age group, with their scoring places. */
    private fun highPoint(session: MeetSession): List<Block> {
        if (session.meet.scoring.rules == null) return listOf(Block.Note("This meet has no team scoring, so no high-point awards."))
        val categories = session.highPoint()
        if (categories.isEmpty()) return listOf(Block.Note("No swimmer has scored yet."))
        val columns = listOf(Column("Place", 0.6f, Align.RIGHT), Column("Swimmer", 2.8f), Column("Team", 0.8f), Column("Places", 2f), Column("Points", 0.9f, Align.RIGHT))
        return listOf(Block.Note(highPointNote(session.meet))) +
            categories.map { (category, standings) ->
                Block.Table(
                    category.label, columns,
                    standings.map { s ->
                        listOf(
                            "${s.rank}", session.athlete(s.athleteId)?.let(session::nameOf) ?: s.athleteId.value, session.team(s.teamId)?.code.orEmpty(),
                            dev.onemeet.app.ui.placesSummary(s.places), dev.onemeet.app.ui.formatPoints(s.points),
                        )
                    },
                )
            }
    }

    /** Standings for all events, then for each gender and age group (when the meet has more than one). */
    private fun teamScores(session: MeetSession): List<Block> {
        if (session.meet.scoring.rules == null) return listOf(Block.Note("This meet has no team scoring."))
        val columns = listOf(Column("Place", 0.6f, Align.RIGHT), Column("Team", 3.5f), Column("Scoring swims", 1.2f, Align.RIGHT), Column("Points", 1f, Align.RIGHT))
        return dev.onemeet.app.ui.scoreFilters(session).flatMap { (label, filter) ->
            val rows = session.teamStandings(filter).map { s ->
                val team = session.team(s.teamId)
                listOf("${s.rank}", team?.let { "${it.code}  ${it.name}" } ?: s.teamId.value, "${s.scoringSwims}", dev.onemeet.app.ui.formatPoints(s.points))
            }
            val counted = session.events.filter(filter::includes)
            listOf(
                Block.Heading(label, "${counted.count { session.resultsFor(it.id).isNotEmpty() }} of ${counted.size} events scored · ${session.meet.scoring.label}"),
                Block.Table(null, columns, rows),
            ) + headToHead(session, filter)
        }
    }

    /**
     * With three or more teams (tri and quad meets), each pair's dual meet score and each team's record.
     * With two, the standings already are the dual meet.
     */
    private fun headToHead(session: MeetSession, filter: dev.onemeet.core.scoring.ScoreFilter): List<Block> {
        if (session.dualTeams.size < 3) return emptyList()
        val scores = session.headToHead(filter)
        fun name(id: dev.onemeet.core.model.TeamId) = session.team(id)?.let { "${it.code}  ${it.name}" } ?: id.value
        val pairs = Block.Table(
            "Head to head", listOf(Column("Team", 3f), Column("Points", 1f, Align.RIGHT), Column("Points", 1f, Align.RIGHT), Column("Team", 3f)),
            scores.map { listOf(name(it.teamA), dev.onemeet.app.ui.formatPoints(it.pointsA), dev.onemeet.app.ui.formatPoints(it.pointsB), name(it.teamB)) },
        )
        val records = Block.Table(
            "Dual meet records", listOf(Column("Team", 3f), Column("Won", 0.8f, Align.RIGHT), Column("Lost", 0.8f, Align.RIGHT), Column("Tied", 0.8f, Align.RIGHT)),
            dev.onemeet.core.scoring.HeadToHead.records(scores, session.dualTeams).map { listOf(name(it.teamId), "${it.wins}", "${it.losses}", "${it.ties}") },
        )
        return listOf(pairs, records)
    }

    /** Session headings whose events printed nothing (e.g. no results yet) are dropped. */
    private fun List<Block>.dropHeadingsWithoutContent(): List<Block> = filterIndexed { i, block ->
        !(block is Block.Heading && block.level == 1 && (getOrNull(i + 1) == null || (getOrNull(i + 1) as? Block.Heading)?.level == 1))
    }

    private fun seedText(entry: Entry) = entry.seedTime.formatSeed() + (entry.seedCourse?.let { " ${it.code}" } ?: "")

    /** Relays list their swimmers under each row. */
    private fun details(session: MeetSession, event: Event, entries: List<Entry>): List<String?> =
        if (!event.isRelay) emptyList() else entries.map { (it.swimmer as? Swimmer.Relay)?.let(session::relaySwimmers) }

    private fun swimmerColumns(event: Event, first: Column) =
        if (event.isRelay) listOf(first, Column("Relay", 3.4f), Column("Team", 0.9f), Column("Seed time", 1.3f, Align.RIGHT))
        else listOf(first, Column("Name", 3.4f), Column("Age", 0.6f, Align.RIGHT), Column("Team", 0.9f), Column("Seed time", 1.3f, Align.RIGHT))

    /** Name (or relay), [age], team code and seed time; exhibition swims are marked with an x. */
    private fun swimmerCells(session: MeetSession, entry: Entry): List<String> {
        val team = session.team(entry.teamId)?.code.orEmpty()
        // The hardest standard the seed time meets follows it ("1:02.34 AAAA").
        val seed = (if (entry.exhibition) "x" else "") + entry.seedTime.formatSeed() + (entry.seedCourse?.let { " ${it.code}" } ?: "") +
            (session.seedStandard(entry)?.let { " ${it.set}" } ?: "")
        return when (val s = entry.swimmer) {
            is Swimmer.Individual -> listOf(session.swimmerName(s), session.athlete(s.athleteId)?.let { "${session.ageOf(it)}" }.orEmpty(), team, seed)
            is Swimmer.Relay -> listOf(session.swimmerName(s), team, seed)
        }
    }
}

/** "Saturday 2026-12-12 · Warm-up 07:30–08:45 · Starts 09:00"; [short] leaves out the warm-up. */
fun Session.whenText(short: Boolean = false): String = buildList {
    add("${day.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }} ${day.shown()}")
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
