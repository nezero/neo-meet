package dev.neomeet.core.model

/**
 * Competitive stroke. [sdifCode] is the individual-event stroke code used in SDIF files.
 * For relays, [FREESTYLE] means a freestyle relay and [MEDLEY] a medley relay.
 */
enum class Stroke(val sdifCode: Int, val individualLabel: String, val relayLabel: String) {
    FREESTYLE(1, "Freestyle", "Freestyle Relay"),
    BACKSTROKE(2, "Backstroke", "Backstroke Relay"),
    BREASTSTROKE(3, "Breaststroke", "Breaststroke Relay"),
    BUTTERFLY(4, "Butterfly", "Butterfly Relay"),
    MEDLEY(5, "IM", "Medley Relay");

    fun label(isRelay: Boolean): String = if (isRelay) relayLabel else individualLabel
}
