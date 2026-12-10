package dev.onemeet.app.live

import dev.onemeet.app.MeetSession
import dev.onemeet.app.edit.display
import dev.onemeet.app.reports.Reports
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Round
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.results.Result
import dev.onemeet.core.results.ResultStatus
import dev.onemeet.core.seeding.Heat
import dev.onemeet.core.time.formatSeed
import dev.onemeet.live.LiveAthlete
import dev.onemeet.live.LiveEvent
import dev.onemeet.live.LiveEventSummary
import dev.onemeet.live.LiveHeat
import dev.onemeet.live.LiveJson
import dev.onemeet.live.LiveLane
import dev.onemeet.live.LiveMeet
import dev.onemeet.live.LiveNow
import dev.onemeet.live.LivePaths
import dev.onemeet.live.LiveResult
import dev.onemeet.live.LiveResultGroup
import dev.onemeet.live.LiveScoreTable
import dev.onemeet.live.LiveScores
import dev.onemeet.live.LiveSession
import dev.onemeet.live.LiveStanding
import dev.onemeet.live.LiveStatus
import dev.onemeet.live.LiveSwimmer
import dev.onemeet.live.LiveTeam
import dev.onemeet.live.LiveTeams
import dev.onemeet.live.LiveTime
import kotlinx.datetime.LocalDateTime

/** What the person going live chose to publish. */
data class LiveOptions(
    /** Publish DQ reasons ("SW 7.7 Did not touch…"); otherwise results only say "DQ". */
    val dqReasons: Boolean = false,
)

/**
 * The live results documents for a meet (see docs/live-results.md): `meet.json`, one document per event
 * round, `scores.json` and `teams.json`, as path → JSON. Pure: the same meet, options and time give the same
 * text, so a publisher can compare documents to find what changed.
 *
 * Only what a printed heat sheet or results sheet shows is published: never birth dates, registration ids,
 * team contacts, fees, check-in or watch times.
 */
object LiveFeed {
    fun build(session: MeetSession, published: LocalDateTime, options: LiveOptions = LiveOptions()): Map<String, String> {
        val order = session.eventsInOrder
        val starts = Reports.estimatedStarts(session)
        val now = nowSwimming(session, order)
        val others = linkedMapOf<String, String>()
        order.forEach { event -> others[LivePaths.event(keyOf(event))] = LiveJson.encode(event(session, event, starts[event.id], options)) }
        others[LivePaths.SCORES] = LiveJson.encode(scores(session))
        others[LivePaths.TEAMS] = LiveJson.encode(teams(session, order))
        // meet.json fingerprints the others, so a reader re-reading it knows which of them changed.
        val meet = meet(session, order, starts, now, published).copy(docs = others.mapValues { LiveJson.fingerprint(it.value) })
        return linkedMapOf(LivePaths.MEET to LiveJson.encode(meet)) + others
    }

    /** "12" for a timed final, else the number and the round's letters: "12P", "12S", "12F", "12SO". */
    fun keyOf(event: Event): String = "${event.number}" + when (event.round) {
        Round.TIMED_FINAL -> ""
        Round.PRELIM -> "P"
        Round.SEMI_FINAL -> "S"
        Round.FINAL -> "F"
        Round.SWIM_OFF -> "SO"
    }

    /** The stored heats only: a preview of unseeded heats isn't news to spectators. */
    private fun heatsOf(session: MeetSession, event: Event): List<Heat> = Heat.of(session.entriesFor(event.id))

    /** Whether anyone in [heat] has a result other than a scratch. */
    private fun swum(session: MeetSession, heat: Heat) =
        heat.lanes.any { lane -> session.resultOf(lane.entry.id)?.let { it.status != ResultStatus.SCRATCHED } == true }

    fun statusOf(session: MeetSession, event: Event): LiveStatus {
        val seeded = heatsOf(session, event).flatMap { it.lanes }.map { it.entry }.filter { !session.isScratched(it.id) }
        return when {
            event.official -> LiveStatus.OFFICIAL
            seeded.isNotEmpty() && seeded.all { session.resultOf(it.id) != null } -> LiveStatus.DONE
            session.hasSwum(event.id) -> LiveStatus.SWIMMING
            session.isSeeded(event.id) -> LiveStatus.SEEDED
            else -> LiveStatus.NOT_SEEDED
        }
    }

    /** The heat after the last heat with a result, in swimming order; `null` before the first result or after the last heat. */
    private fun nowSwimming(session: MeetSession, order: List<Event>): LiveNow? {
        val heats = order.flatMap { event -> heatsOf(session, event).let { hs -> hs.map { Triple(event, it, hs.size) } } }
        val last = heats.indexOfLast { swum(session, it.second) }
        if (last < 0) return null
        val next = heats.drop(last + 1).firstOrNull { (_, heat) -> heat.lanes.any { !session.isScratched(it.entry.id) } } ?: return null
        val (event, heat, count) = next
        return LiveNow(keyOf(event), heat.number, session.heatLabel(event, heat.number, count))
    }

    private fun meet(session: MeetSession, order: List<Event>, starts: Map<EventId, kotlinx.datetime.LocalTime>, now: LiveNow?, published: LocalDateTime): LiveMeet {
        val meet = session.meet
        val sessionOf = session.sessions.flatMap { s -> s.eventIds.map { it to s.number } }.toMap()
        return LiveMeet(
            name = meet.name,
            startDate = meet.startDate.toString(),
            endDate = meet.endDate.toString(),
            course = meet.course.name,
            lanes = meet.pool.laneCount,
            published = published.toString(),
            sessions = session.sessions.map { s ->
                LiveSession(
                    s.number, s.title, s.day.toString(), s.warmUpStart?.display(), s.warmUpEnd?.display(), s.startTime?.display(),
                    session.schedule.eventsOf(s).map(::keyOf),
                )
            },
            events = order.map { event ->
                val heats = heatsOf(session, event)
                LiveEventSummary(
                    key = keyOf(event), number = event.number, round = event.round.label, title = event.title(meet.course),
                    relay = event.isRelay, status = statusOf(session, event), heats = heats.size,
                    heatsSwum = heats.count { swum(session, it) }, entries = session.entriesFor(event.id).count { !session.isScratched(it.id) },
                    estimatedStart = starts[event.id]?.display(), session = sessionOf[event.id],
                )
            },
            now = now,
            scored = meet.scoring.rules != null,
        )
    }

    private fun event(session: MeetSession, event: Event, start: kotlinx.datetime.LocalTime?, options: LiveOptions): LiveEvent {
        val heats = heatsOf(session, event)
        val points = if (session.meet.scoring.rules != null) session.pointsOf(event.id) else emptyMap()
        return LiveEvent(
            key = keyOf(event), number = event.number, round = event.round.label, title = event.title(session.meet.course),
            relay = event.isRelay, status = statusOf(session, event), official = event.official, estimatedStart = start?.display(),
            records = session.recordsFor(event).map { it.describe() },
            heats = heats.map { heat ->
                LiveHeat(
                    heat.number, session.heatLabel(event, heat.number, heats.size), swum(session, heat),
                    heat.lanes.map { LiveLane(it.lane, swimmer(session, it.entry), session.resultOf(it.entry.id)?.let(::time)) },
                )
            },
            notInAHeat = session.notInAHeat(event.id).filter { !session.isScratched(it.id) }.map { swimmer(session, it) },
            results = session.rankedGroups(event.id).map { group ->
                LiveResultGroup(
                    if (event.isCombined) group.group?.label ?: event.outsideGroupsLabel else null,
                    group.ranked.filter { it.result.status != ResultStatus.SCRATCHED }.map { r ->
                        LiveResult(
                            place = r.place,
                            swimmer = swimmer(session, r.result.entry),
                            result = time(r.result),
                            splits = r.result.splits.map { it.format() },
                            dqReason = r.result.dqReason.takeIf { options.dqReasons && r.result.status == ResultStatus.DISQUALIFIED },
                            records = session.recordsBrokenBy(r.result).map { "New ${it.set} record (was ${it.time.format()})" },
                            standard = session.standardsAchievedBy(r.result).firstOrNull()?.set,
                            points = points[r.result.entry.id]?.takeIf { it > 0.0 },
                        )
                    },
                )
            }.filter { it.results.isNotEmpty() },
        )
    }

    private fun time(result: Result): LiveTime = when (result.status) {
        ResultStatus.OK -> LiveTime(result.time!!.format(), result.time!!.hundredths)
        else -> LiveTime(result.status.code, result.time?.hundredths, result.status.code)
    }

    private fun swimmer(session: MeetSession, entry: Entry): LiveSwimmer {
        val team = session.team(entry.teamId)
        val seed = entry.seedTime.formatSeed() + (entry.seedCourse?.takeIf { it != session.meet.course }?.let { " ${it.name}" } ?: "")
        return when (val s = entry.swimmer) {
            is Swimmer.Individual -> LiveSwimmer(
                name = session.swimmerName(s), age = session.athlete(s.athleteId)?.let(session::ageOf),
                team = team?.code.orEmpty(), teamName = team?.name.orEmpty(), seed = seed, exhibition = entry.exhibition,
            )
            is Swimmer.Relay -> LiveSwimmer(
                name = session.swimmerName(s), team = team?.code.orEmpty(), teamName = team?.name.orEmpty(), seed = seed,
                exhibition = entry.exhibition, legs = s.legs.mapNotNull { id -> session.athlete(id)?.let(session::nameOf) },
            )
        }
    }

    private fun scores(session: MeetSession): LiveScores {
        if (session.meet.scoring.rules == null) return LiveScores()
        return LiveScores(
            scoring = session.meet.scoring.label,
            tables = dev.onemeet.app.ui.scoreFilters(session).map { (label, filter) ->
                val counted = session.events.filter(filter::includes)
                LiveScoreTable(
                    label = label,
                    eventsScored = counted.count { session.resultsFor(it.id).isNotEmpty() },
                    events = counted.size,
                    standings = session.teamStandings(filter).map { s ->
                        val team = session.team(s.teamId)
                        LiveStanding(s.rank, team?.code ?: s.teamId.value, team?.name.orEmpty(), s.points, s.scoringSwims)
                    },
                )
            },
        )
    }

    private fun teams(session: MeetSession, order: List<Event>): LiveTeams {
        val position = order.withIndex().associate { it.value.id to it.index }
        fun keysOf(entries: List<Entry>) = entries.filter { !session.isScratched(it.id) }.mapNotNull { e -> session.event(e.eventId) }
            .sortedBy { position[it.id] ?: Int.MAX_VALUE }.map(::keyOf).distinct()
        return LiveTeams(
            teams = session.teams.sortedBy { it.code }.map { team ->
                LiveTeam(
                    team.code, team.name,
                    session.athletesOf(team.id).sortedBy { it.sortName }.map { a ->
                        val relayLegs = session.relayEntriesWith(a.id).filter { (it.swimmer as Swimmer.Relay).legs.contains(a.id) }
                        LiveAthlete(session.nameOf(a), session.ageOf(a), "${a.gender.code}", keysOf(session.individualEntriesOf(a.id) + relayLegs))
                    },
                )
            },
        )
    }
}
