package dev.neomeet.core.results

import dev.neomeet.core.model.Entry
import dev.neomeet.core.time.SwimTime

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
) {
    init {
        require(status != ResultStatus.OK || time != null) { "A valid swim must have a time" }
        require(splits.zipWithNext().all { (a, b) -> a <= b }) { "Splits must be cumulative" }
        require(time == null || splits.isEmpty() || splits.last() <= time) { "Splits cannot exceed final time" }
    }

    val isValidSwim: Boolean get() = status == ResultStatus.OK
}

/** A result with its place; [place] is `null` for exhibition swims and non-OK statuses. */
data class RankedResult(val result: Result, val place: Int?)
