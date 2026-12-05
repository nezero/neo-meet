package dev.onemeet.core.time

import dev.onemeet.core.model.Course
import dev.onemeet.core.model.Stroke

/**
 * Converts times between courses so that entries with seed times from different courses can be
 * seeded together.
 *
 * Conversions go through short course meters:
 * - SCY ↔ SCM: multiplicative factor ([yardsToMetersFactor], or a distance-specific factor for
 *   distance freestyle where 500/1000/1650 yd map to 400/800/1500 m).
 * - SCM ↔ LCM: a per-100 turn increment that depends on the stroke ([lcmIncrementPer100]).
 *
 * The default factors are reasonable approximations. TODO(conversion): replace with the
 * governing body's published table and allow meet-level overrides.
 */
class CourseConverter(
    private val yardsToMetersFactor: Double = 1.11,
    private val distanceFreeFactors: Map<Int, Double> = mapOf(500 to 0.8925, 1000 to 0.8925, 1650 to 1.02),
    private val lcmIncrementPer100: Map<Stroke, Double> = mapOf(
        Stroke.FREESTYLE to 0.8,
        Stroke.BACKSTROKE to 1.0,
        Stroke.BREASTSTROKE to 1.0,
        Stroke.BUTTERFLY to 0.7,
        Stroke.MEDLEY to 0.8,
    ),
) {

    /** Equivalent distance in another course, e.g. 500 SCY ↔ 400 SCM/LCM. */
    fun equivalentDistance(distance: Int, from: Course, to: Course): Int {
        if (from.isYards == to.isYards) return distance
        return if (from.isYards) YARDS_TO_METERS[distance] ?: distance else METERS_TO_YARDS[distance] ?: distance
    }

    /**
     * Converts [time] swum over [distance] (in [from]'s units) with [stroke] to the equivalent time in [to].
     */
    fun convert(time: SwimTime, distance: Int, stroke: Stroke, from: Course, to: Course): SwimTime {
        if (from == to) return time
        val metersDistance = equivalentDistance(distance, from, Course.SCM)
        val yardsDistance = equivalentDistance(distance, from, Course.SCY)
        val scmSeconds = toScm(time.seconds, from, yardsDistance, metersDistance, stroke)
        val result = fromScm(scmSeconds, to, yardsDistance, metersDistance, stroke)
        return SwimTime.fromSeconds(result.coerceAtLeast(0.0))
    }

    private fun toScm(seconds: Double, from: Course, yards: Int, meters: Int, stroke: Stroke): Double = when (from) {
        Course.SCM -> seconds
        Course.SCY -> seconds * yardFactor(yards, stroke)
        Course.LCM -> seconds - increment(meters, stroke)
    }

    private fun fromScm(seconds: Double, to: Course, yards: Int, meters: Int, stroke: Stroke): Double = when (to) {
        Course.SCM -> seconds
        Course.SCY -> seconds / yardFactor(yards, stroke)
        Course.LCM -> seconds + increment(meters, stroke)
    }

    private fun yardFactor(yards: Int, stroke: Stroke): Double =
        if (stroke == Stroke.FREESTYLE) distanceFreeFactors[yards] ?: yardsToMetersFactor else yardsToMetersFactor

    private fun increment(meters: Int, stroke: Stroke): Double =
        (lcmIncrementPer100[stroke] ?: 0.0) * meters / 100.0

    companion object {
        private val YARDS_TO_METERS = mapOf(500 to 400, 1000 to 800, 1650 to 1500)
        private val METERS_TO_YARDS = YARDS_TO_METERS.entries.associate { (y, m) -> m to y }
    }
}
