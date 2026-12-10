package dev.onemeet.spectator

import android.content.Context

/** Keeps recent meets and followed swimmers in the app's private preferences on the phone. */
class AndroidSpectatorStore(context: Context) : SpectatorStore {
    private val prefs = context.getSharedPreferences("spectator", Context.MODE_PRIVATE)

    override fun recent() = StoreText.recent(prefs.getString(RECENT, "") ?: "")
    override fun remember(meet: RecentMeet) {
        val list = (listOf(meet) + recent().filter { it.address != meet.address }).take(SpectatorStore.MAX_RECENT)
        prefs.edit().putString(RECENT, StoreText.recent(list)).apply()
    }
    override fun followed() = StoreText.followed(prefs.getString(FOLLOWED, "") ?: "")
    override fun setFollowed(swimmers: Set<FollowedSwimmer>) {
        prefs.edit().putString(FOLLOWED, StoreText.followed(swimmers)).apply()
    }

    private companion object {
        const val RECENT = "recent"
        const val FOLLOWED = "followed"
    }
}
