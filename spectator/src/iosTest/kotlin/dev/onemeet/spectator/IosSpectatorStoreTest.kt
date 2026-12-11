package dev.onemeet.spectator

import platform.Foundation.NSUserDefaults
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Runs on the iOS simulator (CI's macOS job): the store keeps what it's given in user defaults. */
class IosSpectatorStoreTest {
    private val suite = "dev.onemeet.spectator.test"
    private val defaults = NSUserDefaults(suiteName = suite)

    @AfterTest fun cleanUp() = defaults.removePersistentDomainForName(suite)

    @Test fun recentMeetsAndFollowedSwimmersAreKept() {
        val winter = RecentMeet(MeetAddress("https://live.example.org/meets/K7WQ3P/"), "Winter Invitational")
        val pool = RecentMeet(MeetAddress("http://192.168.1.20:8080/"), "Pool Party")
        IosSpectatorStore(defaults).apply {
            remember(winter)
            remember(pool)
            remember(winter)
            setFollowed(setOf(FollowedSwimmer("AQ", "Adams, Ava")))
        }
        // A new store on the same defaults: as after restarting the app.
        val again = IosSpectatorStore(defaults)
        assertEquals(listOf(winter, pool), again.recent())
        assertEquals(setOf(FollowedSwimmer("AQ", "Adams, Ava")), again.followed())
    }
}
