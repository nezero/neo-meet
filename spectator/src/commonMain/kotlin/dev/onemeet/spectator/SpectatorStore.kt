package dev.onemeet.spectator

import dev.onemeet.live.LiveAthlete
import dev.onemeet.live.LiveTeam

/** A meet opened before, for the start screen. */
data class RecentMeet(val address: MeetAddress, val name: String)

/**
 * A swimmer someone follows: their team code and name as the meet shows them, so the same swimmer is
 * followed at the next meet too.
 */
data class FollowedSwimmer(val team: String, val name: String) {
    fun matches(team: LiveTeam, athlete: LiveAthlete) = team.code == this.team && athlete.name == name

    companion object {
        fun of(team: LiveTeam, athlete: LiveAthlete) = FollowedSwimmer(team.code, athlete.name)
    }
}

/** What the app remembers on this device: recent meets and followed swimmers. Nothing leaves the device. */
interface SpectatorStore {
    fun recent(): List<RecentMeet>
    fun remember(meet: RecentMeet)
    fun followed(): Set<FollowedSwimmer>
    fun setFollowed(swimmers: Set<FollowedSwimmer>)

    companion object {
        const val MAX_RECENT = 10
    }
}

class InMemorySpectatorStore(
    private var recent: List<RecentMeet> = emptyList(),
    private var followed: Set<FollowedSwimmer> = emptySet(),
) : SpectatorStore {
    override fun recent() = recent
    override fun remember(meet: RecentMeet) {
        recent = (listOf(meet) + recent.filter { it.address != meet.address }).take(SpectatorStore.MAX_RECENT)
    }
    override fun followed() = followed
    override fun setFollowed(swimmers: Set<FollowedSwimmer>) {
        followed = swimmers
    }
}

/** Stored lines for [SpectatorStore]s that keep text: one recent meet or followed swimmer per line, tab-separated. */
object StoreText {
    fun recent(lines: String): List<RecentMeet> = lines.lines().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size == 2) RecentMeet(MeetAddress(parts[0]), parts[1]) else null
    }

    fun recent(meets: List<RecentMeet>) = meets.joinToString("\n") { "${it.address.base}\t${clean(it.name)}" }

    fun followed(lines: String): Set<FollowedSwimmer> = lines.lines().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size == 2) FollowedSwimmer(parts[0], parts[1]) else null
    }.toSet()

    fun followed(swimmers: Set<FollowedSwimmer>) = swimmers.joinToString("\n") { "${clean(it.team)}\t${clean(it.name)}" }

    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ')
}
