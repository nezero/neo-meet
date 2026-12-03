package dev.neomeet.app.reports

/**
 * A printable document as plain data: what to print, not where on the page. The desktop app lays it
 * out on pages and writes it as a PDF or sends it to a printer, so the same report looks the same
 * either way. Building reports is pure, so their contents are unit-tested without a printer.
 */
data class Report(
    /** e.g. "Heat Sheet"; printed at the top of every page. */
    val title: String,
    val meetName: String,
    /** e.g. "2026-12-12 – 2026-12-13". */
    val meetDates: String,
    val blocks: List<Block>,
)

enum class Align { LEFT, RIGHT }

/** A table column; [width] is relative to the other columns. */
data class Column(val title: String, val width: Float, val align: Align = Align.LEFT)

sealed interface Block {
    /** A session (level 1) or event (level 2) title. Never left alone at the bottom of a page. */
    data class Heading(val text: String, val detail: String? = null, val level: Int = 2) : Block

    /** Rows under a [caption] (e.g. "Heat 1 of 3"). Kept on one page when it fits, else continued with its header. */
    data class Table(
        val caption: String?,
        val columns: List<Column>,
        val rows: List<List<String>>,
        /** An optional smaller line under each row (e.g. a relay's swimmers); empty, or one per row. */
        val details: List<String?> = emptyList(),
        /** Rows get room to write in by hand (lane timer sheets). */
        val writeIn: Boolean = false,
    ) : Block {
        init {
            require(rows.all { it.size == columns.size }) { "Every row needs one cell per column" }
            require(details.isEmpty() || details.size == rows.size) { "Details are one per row" }
        }
    }

    /** A line of text, e.g. "No entries". */
    data class Note(val text: String) : Block

    /** Sticky labels (each a few lines; the first is printed bold). A report with labels prints only them, on label sheets. */
    data class Labels(val labels: List<List<String>>) : Block
}
