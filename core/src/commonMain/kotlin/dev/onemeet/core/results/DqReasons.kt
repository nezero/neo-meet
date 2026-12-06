package dev.onemeet.core.results

import dev.onemeet.core.model.Event
import dev.onemeet.core.model.Stroke

/** One disqualification to pick from: the rule broken ([code], e.g. "SW 7.7") and what happened. */
data class DqCode(val code: String, val reason: String, val section: Section) {
    enum class Section(val title: String) {
        START("The start"),
        FREESTYLE("Freestyle"),
        BACKSTROKE("Backstroke"),
        BREASTSTROKE("Breaststroke"),
        BUTTERFLY("Butterfly"),
        MEDLEY("Medley"),
        RACE("The race"),
    }

    /** As stored on the result and printed: "SW 7.7 Did not touch at the turn or finish with both hands…". */
    val text: String get() = "$code $reason"

    /** A relay rule: only offered for relays. */
    val relayOnly: Boolean get() = code.startsWith("SW 10.4") || code == "SW 9.2"
}

/**
 * The common infractions to pick from when disqualifying a swimmer, with the World Aquatics swimming rule
 * each breaks. Taken word for word from the World Aquatics "Swimming Rule Quick Reference Infraction Sheet"
 * (13 March 2026), which officials use to write up infractions; like that card, it doesn't cover every
 * rule. The card lists rule numbers only; "SW" is the prefix of the World Aquatics swimming rules.
 */
object DqReasons {
    /** Where the list comes from, for the user guide and About. */
    const val SOURCE = "World Aquatics Swimming Rule Quick Reference Infraction Sheet, 13 March 2026"

    private fun section(section: DqCode.Section, vararg rows: Pair<String, String>) = rows.map { (reason, rule) -> DqCode("SW $rule", reason, section) }

    val all: List<DqCode> = listOf(
        section(DqCode.Section.START, "Initiating a start before the signal" to "4.4"),
        section(
            DqCode.Section.FREESTYLE,
            "Did not touch the wall at the turn or finish" to "5.2",
            "Head did not break the surface of the water at or before the 15m mark following the start or turn" to "5.3",
            "Completely submerged during stroke (except within 5m whilst reaching for the finish)" to "5.4",
        ),
        section(
            DqCode.Section.BACKSTROKE,
            "Left position on the back except when executing a turn" to "6.2",
            "Head did not break the surface of the water at or before the 15m mark following the start or turn" to "6.3",
            "Did not start executing the turn immediately after turning onto the breast" to "6.4",
            "Turn not initiated at completion of the arm pull after leaving position on the back" to "6.4",
            "Did not touch the wall during the turn" to "6.4",
            "Not on the back upon leaving the wall after the turn" to "6.4",
            "Completely submerged during stroke (except within 5m whilst reaching for the finish)" to "6.5",
            "Did not finish the race while on the back" to "6.5",
        ),
        section(
            DqCode.Section.BREASTSTROKE,
            "More than one downward butterfly kick prior to first breaststroke kick after the start or turn" to "7.1",
            "Head did not break the surface before the hands turned inward at the widest part of the second stroke after the start or turn" to "7.1",
            "Body not on the breast during stroke" to "7.2",
            "Stroke cycle not 1 arm stroke to 1 leg kick in that order" to "7.3",
            "Arm movements not simultaneous" to "7.3",
            "Hands not pushed forward together from the breast" to "7.4",
            "Elbows not under the water during stroke" to "7.4",
            "Hands brought back beyond the hip line during stroke" to "7.4",
            "Head did not break the surface during each stroke cycle" to "7.5",
            "Leg movements not simultaneous" to "7.5",
            "Feet not turned out during propulsive part of the kick" to "7.6",
            "Executed a downward butterfly kick during stroke, prior to X turn, or immediately prior to the finish" to "7.6",
            "Did not touch at the turn or finish with both hands; separated; simultaneously" to "7.7",
        ),
        section(
            DqCode.Section.BUTTERFLY,
            "Body not on the breast during stroke" to "8.1",
            "Arms not brought forward simultaneously over the water" to "8.3",
            "Arms not brought backward simultaneously under the water" to "8.3",
            "Alternating movement of legs or feet" to "8.4",
            "Leg movements not simultaneous" to "8.4",
            "Breaststroke kicking movement" to "8.4",
            "Did not touch at the turn or finish with both hands; separated; simultaneously" to "8.5",
            "More than one arm pull under water following the start or turn" to "8.6",
            "Head did not break the surface of the water at or before the 15m mark following the start or turn" to "8.6",
            "Completely submerged during stroke (except within 5m whilst reaching for the finish)" to "8.6",
        ),
        section(
            DqCode.Section.MEDLEY,
            "Backstroke, breaststroke or butterfly swum in the freestyle section" to "5.1",
            "Incorrect individual medley stroke order" to "9.1",
            "Incorrect medley relay stroke order" to "9.2",
            "In the freestyle section, did not return to the breast before any kick or stroke" to "9.3",
            "Finish of section not in accordance with rule of the stroke concerned (complete with stroke infraction above)" to "9.4",
        ),
        section(
            DqCode.Section.RACE,
            "Did not complete the whole distance" to "10.2.1",
            "Did not remain in the same lane in which they started" to "10.2.2",
            "When turning did not make contact with the end of the pool" to "10.2.3",
            "Took a stride or step from the bottom of the pool" to "10.2.3",
            "Stood on the bottom of the pool (except in freestyle)" to "10.2.4",
            "Pulled on the lane rope" to "10.2.5",
            "Obstructing another swimmer" to "10.2.6",
            "Entered the water during a race not entered in" to "10.2.7",
            "Device or plan used for pace-making" to "10.2.9",
            "Relay team did not swim in the order listed" to "10.4.2",
            "Relay exchange did not commence from the starting platform" to "10.4.4",
            "Feet lost touch with the starting platform before the preceding team-mate touched the wall" to "10.4.5",
            "Relay team member re-entered the water before all teams finished the race" to "10.4.6",
            "Failed to leave the pool as soon as possible at the end of the race or section in a relay" to "10.4.7",
            "Use of non-approved device, swimsuit, adhesive substance or body tape" to "14.2, 14.3 and 14.4",
        ),
    ).flatten()

    /**
     * The infractions for [event], most likely first: the start, its stroke's (every stroke's and the
     * medley rules for medley events), then the race. Relay rules only for relays; the individual medley
     * order only for individual medleys.
     */
    fun forEvent(event: Event): List<DqCode> {
        val sections = when (event.stroke) {
            Stroke.FREESTYLE -> listOf(DqCode.Section.FREESTYLE)
            Stroke.BACKSTROKE -> listOf(DqCode.Section.BACKSTROKE)
            Stroke.BREASTSTROKE -> listOf(DqCode.Section.BREASTSTROKE)
            Stroke.BUTTERFLY -> listOf(DqCode.Section.BUTTERFLY)
            Stroke.MEDLEY -> listOf(DqCode.Section.MEDLEY, DqCode.Section.BUTTERFLY, DqCode.Section.BACKSTROKE, DqCode.Section.BREASTSTROKE, DqCode.Section.FREESTYLE)
        }
        val ordered = listOf(DqCode.Section.START) + sections + DqCode.Section.RACE
        return ordered.flatMap { s -> all.filter { it.section == s } }.filter { c ->
            when {
                event.isRelay -> c.code != "SW 9.1"
                else -> !c.relayOnly
            }
        }
    }

    /**
     * What a typed reason means: a bare rule number ("7.7", "sw 7.7") that names exactly one of [event]'s
     * infractions becomes that infraction's [DqCode.text]; anything else is kept as typed.
     */
    fun expand(typed: String, event: Event): String {
        val t = typed.trim()
        val number = t.removePrefix("SW").removePrefix("sw").removePrefix("Sw").trim()
        if (number.isEmpty() || !number.first().isDigit() || number.any { it.isWhitespace() }) return typed
        return forEvent(event).filter { it.code == "SW $number" }.singleOrNull()?.text ?: typed
    }
}
