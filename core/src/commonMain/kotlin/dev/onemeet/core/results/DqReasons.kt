package dev.onemeet.core.results

import dev.onemeet.core.model.Event
import dev.onemeet.core.model.Stroke

/**
 * Common disqualification descriptions to pick from, by stroke. These are plain descriptions officials
 * write, not a governing body's numbered DQ codes (those differ between rule books).
 */
object DqReasons {
    private val general = listOf(
        "False start",
        "Delay of meet",
        "Did not finish",
        "Walked on or pushed off the bottom",
        "Pulled on the lane rope",
        "Interfered with another swimmer",
        "Unsportsmanlike conduct",
    )

    private val byStroke = mapOf(
        Stroke.FREESTYLE to listOf(
            "Freestyle: did not touch the wall on the turn",
            "Freestyle: did not touch the wall at the finish",
            "Freestyle: no part of the body broke the surface by 15 m",
        ),
        Stroke.BACKSTROKE to listOf(
            "Backstroke: past vertical towards the breast (not part of the turn)",
            "Backstroke: not on the back when leaving the wall",
            "Backstroke: did not touch the wall on the turn",
            "Backstroke: continuous turning action not used after leaving the back",
            "Backstroke: head did not break the surface by 15 m",
            "Backstroke: not on the back at the finish",
        ),
        Stroke.BREASTSTROKE to listOf(
            "Breaststroke: one-hand touch",
            "Breaststroke: non-simultaneous touch",
            "Breaststroke: alternating kick",
            "Breaststroke: scissors kick",
            "Breaststroke: downward butterfly kick (other than the one allowed after the start or turn)",
            "Breaststroke: hands brought back beyond the hipline",
            "Breaststroke: head did not break the surface during the stroke cycle",
            "Breaststroke: not on the breast",
            "Breaststroke: more than one arm stroke under water after the start or turn",
        ),
        Stroke.BUTTERFLY to listOf(
            "Butterfly: one-hand touch",
            "Butterfly: non-simultaneous touch",
            "Butterfly: alternating kick",
            "Butterfly: breaststroke kick",
            "Butterfly: non-simultaneous arms",
            "Butterfly: arms not brought forward over the water",
            "Butterfly: not on the breast",
            "Butterfly: head did not break the surface by 15 m",
        ),
        Stroke.MEDLEY to listOf("Individual medley: strokes out of order", "Individual medley: did not finish each stroke as its rules require"),
    )

    private val relay = listOf(
        "Relay: early take-off",
        "Relay: swimmers swam out of the declared order",
        "Relay: a swimmer swam more than one leg",
        "Relay: swimmer entered the water before their leg",
        "Relay: medley strokes out of order",
    )

    /** Reasons for [event]: its stroke's (all strokes' for medley events), relay ones for relays, then general ones. */
    fun forEvent(event: Event): List<String> {
        val strokes = if (event.stroke == Stroke.MEDLEY) {
            byStroke.getValue(Stroke.MEDLEY) + listOf(Stroke.BUTTERFLY, Stroke.BACKSTROKE, Stroke.BREASTSTROKE, Stroke.FREESTYLE).flatMap { byStroke.getValue(it) }
        } else byStroke.getValue(event.stroke)
        return (if (event.isRelay) relay else emptyList()) + strokes.filterNot { event.isRelay && it.startsWith("Individual medley") } + general
    }
}
