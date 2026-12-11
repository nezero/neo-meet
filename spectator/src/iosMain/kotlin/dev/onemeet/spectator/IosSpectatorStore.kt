package dev.onemeet.spectator

import platform.Foundation.NSUserDefaults

/** Keeps recent meets and followed swimmers in the app's user defaults on the iPhone. */
class IosSpectatorStore(private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults) : SpectatorStore {
    override fun recent() = StoreText.recent(defaults.stringForKey(RECENT) ?: "")
    override fun remember(meet: RecentMeet) {
        val list = (listOf(meet) + recent().filter { it.address != meet.address }).take(SpectatorStore.MAX_RECENT)
        defaults.setObject(StoreText.recent(list), RECENT)
    }
    override fun followed() = StoreText.followed(defaults.stringForKey(FOLLOWED) ?: "")
    override fun setFollowed(swimmers: Set<FollowedSwimmer>) {
        defaults.setObject(StoreText.followed(swimmers), FOLLOWED)
    }

    private companion object {
        const val RECENT = "spectator.recent"
        const val FOLLOWED = "spectator.followed"
    }
}
