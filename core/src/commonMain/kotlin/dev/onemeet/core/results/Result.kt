package dev.onemeet.core.results

import dev.onemeet.core.model.Entry
import dev.onemeet.core.time.SwimTime

/** Outcome of a swim. Declaration order is the order statuses appear in results listings. */
enum class ResultStatus(val code: String) {
    OK(""),
    DISQUALIFIED("DQ"),
    DID_NOT_FINISH("DNF"),
    DECLARED_FALSE_START("DFS"),
    NO_SHOW("NS"),
    SCRATCHED("SCR"),
}

data class Result(
    val entry: Entry,
    /** Final time. Required for [ResultStatus.OK]; kept for DQs when known. */
    val time: SwimTime?,
    val status: ResultStatus = ResultStatus.OK,
    /** Cumulative split times. */
    val splits: List<SwimTime> = emptyList(),
    /** Rule-book DQ code or free-text reason. */
    val dqReason: String? = null,
    /** Backup watch times from the lane timers (up to three), kept with the official [time]. */
    val watches: List<SwimTime> = emptyList(),
) {
    init {
        require(watches.size <= BackupTimes.MAX_WATCHES) { "At most ${BackupTimes.MAX_WATCHES} watch times" }
        require(status != ResultStatus.OK || time != null) { "A valid swim must have a time" }
        require(splits.zipWithNext().all { (a, b) -> a <= b }) { "Splits must be cumulative" }
        require(time == null || splits.isEmpty() || splits.last() <= time) { "Splits cannot exceed final time" }
    }

    val isValidSwim: Boolean get() = status == ResultStatus.OK
}

/** Turning lane timers' watch times into an official time when there are no touchpads. */
object BackupTimes {
    const val MAX_WATCHES = 3

    /**
     * The official time from watch times: with three watches the middle time (which is also the time two
     * of them agree on, when two agree); with two, their average with the thousandths dropped; with one,
     * that time. `null` without watches.
     */
    fun official(watches: List<SwimTime>): SwimTime? = when (watches.size) {
        0 -> null
        1 -> watches.single()
        2 -> SwimTime((watches[0].hundredths + watches[1].hundredths) / 2)
        else -> watches.take(3).sortedBy { it.hundredths }[1]
    }
}

/** A result with its place; [place] is `null` for exhibition swims and non-OK statuses. */
data class RankedResult(val result: Result, val place: Int?)
