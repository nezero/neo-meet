package dev.onemeet.spectator

import dev.onemeet.live.LiveAthlete
import dev.onemeet.live.LiveEventSummary
import dev.onemeet.live.LivePaths
import dev.onemeet.live.LiveResult
import dev.onemeet.live.LiveSwimmer
import dev.onemeet.live.LiveTeam

/** One of a followed swimmer's swims: where they are in the heats, and their result once there is one. */
data class Swim(
    val event: LiveEventSummary,
    /** "Heat 3, lane 4" once seeded, else `null`. */
    val heatAndLane: String? = null,
    /** Their place and time (or a relay's, for a leg), once swum. */
    val result: LiveResult? = null,
    /** Whether their heat is the one swimming now. */
    val swimmingNow: Boolean = false,
)

/** A followed swimmer in this meet, with their swims in swimming order. */
data class FollowedInMeet(val team: LiveTeam, val athlete: LiveAthlete, val swims: List<Swim>)

object Swims {
    /** The followed swimmers who are in this meet, and their swims (from the event documents read so far). */
    fun followed(state: MeetState, followed: Set<FollowedSwimmer>): List<FollowedInMeet> {
        val meet = state.meet ?: return emptyList()
        val teams = state.teams?.teams ?: return emptyList()
        val summaries = meet.events.associateBy { it.key }
        return teams.flatMap { team -> team.swimmers.filter { a -> followed.any { it.matches(team, a) } }.map { team to it } }
            .map { (team, athlete) -> FollowedInMeet(team, athlete, athlete.events.mapNotNull { key -> summaries[key]?.let { swim(state, it, team, athlete) } }) }
    }

    /** The event documents needed to show [followed]'s swims. */
    fun paths(state: MeetState, followed: Set<FollowedSwimmer>): Set<String> {
        val teams = state.teams?.teams ?: return emptySet()
        return teams.flatMap { team -> team.swimmers.filter { a -> followed.any { it.matches(team, a) } }.flatMap { it.events } }
            .map(LivePaths::event).toSet()
    }

    private fun swim(state: MeetState, summary: LiveEventSummary, team: LiveTeam, athlete: LiveAthlete): Swim {
        val event = state.event(summary.key) ?: return Swim(summary)
        fun isThem(s: LiveSwimmer) = s.team == team.code && (s.name == athlete.name || athlete.name in s.legs)
        val heat = event.heats.firstOrNull { h -> h.lanes.any { isThem(it.swimmer) } }
        val lane = heat?.lanes?.first { isThem(it.swimmer) }
        val result = event.results.flatMap { it.results }.firstOrNull { isThem(it.swimmer) }
        val now = state.meet?.now
        return Swim(
            summary,
            heatAndLane = if (heat != null && lane != null) "${heat.label}, lane ${lane.lane}" else null,
            result = result,
            swimmingNow = heat != null && now != null && now.event == summary.key && now.heat == heat.number,
        )
    }
}
