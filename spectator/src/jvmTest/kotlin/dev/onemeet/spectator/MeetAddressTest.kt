package dev.onemeet.spectator

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MeetAddressTest {
    private fun base(text: String, server: String? = null) = MeetAddress.parse(text, server)?.base

    @Test fun meetLinksInEveryShape() {
        val link = "https://live.example.org/meets/K7WQ3P/"
        assertEquals(link, base("https://live.example.org/meets/K7WQ3P/"))
        assertEquals(link, base("https://live.example.org/meets/K7WQ3P"))
        assertEquals(link, base("live.example.org/meets/k7wq3p"), "no scheme: HTTPS; codes in capitals")
        assertEquals(link, base("  https://LIVE.example.org/meets/K7WQ3P/index.html#/event/12F  "))
        assertEquals(link, base("https://live.example.org/meets/K7WQ3P/meet.json?x=1"))
        assertEquals("K7WQ3P", MeetAddress.parse(link)!!.code)
        assertEquals("live.example.org/meets/K7WQ3P", MeetAddress.parse(link)!!.short)
    }

    @Test fun aLaptopAtThePoolIsPlainHttp() {
        assertEquals("http://192.168.1.20:8080/", base("192.168.1.20:8080"))
        assertEquals("http://192.168.1.20:8080/", base("http://192.168.1.20:8080/#/scores"))
        assertEquals("http://localhost:8080/", base("localhost:8080"))
        assertEquals("http://meet-laptop.local:8080/", base("meet-laptop.local:8080"))
        assertNull(MeetAddress.parse("http://192.168.1.20:8080/")!!.code)
    }

    @Test fun aCodeNeedsAServer() {
        assertEquals("https://live.example.org/meets/K7WQ3P/", base("k7wq3p", "https://live.example.org/"))
        assertNull(base("K7WQ3P"), "no server to look it up on")
        assertNull(base("K0WQ3P", "https://live.example.org"), "0 isn't in codes, and it isn't a link")
    }

    @Test fun nonsenseIsRefused() {
        listOf("", "   ", "hello", "two words", "://x", "https://", "live:", "meet:", "https://live:/", "a..b", "https://-x.org/", "http://intranet/")
            .forEach { assertNull(base(it), it) }
    }
}
