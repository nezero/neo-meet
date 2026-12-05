package dev.onemeet.app.reports

/** The file formats a report can be saved in. */
enum class ReportFormat(val label: String, val extension: String) {
    PDF("PDF", "pdf"),

    /** A single web page, e.g. to post results online. */
    HTML("Web page", "html"),

    /** The tables as comma-separated values, for spreadsheets. */
    CSV("Spreadsheet (CSV)", "csv"),
}

/**
 * Writes a [Report] as one self-contained web page: headings, notes and tables in order, the meet and
 * report names on top, styles inline (no files to go with it). Labels become a grid of boxes.
 */
object ReportHtml {
    fun write(report: Report): String = buildString {
        val title = "${report.meetName} · ${report.title}"
        appendLine("<!DOCTYPE html>")
        appendLine("<html lang=\"en\">")
        appendLine("<head>")
        appendLine("<meta charset=\"utf-8\">")
        appendLine("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        appendLine("<title>${esc(title)}</title>")
        appendLine("<style>$STYLE</style>")
        appendLine("</head>")
        appendLine("<body>")
        appendLine("<header><h1>${esc(report.meetName)}</h1><p>${esc(report.meetDates)} · ${esc(report.title)}</p></header>")
        appendLine("<main>")
        for (block in report.blocks) when (block) {
            is Block.Heading -> {
                val tag = if (block.level == 1) "h2" else "h3"
                append("<$tag>${esc(block.text)}</$tag>")
                block.detail?.let { append("<p class=\"detail\">${esc(it)}</p>") }
                appendLine()
            }
            is Block.Note -> appendLine("<p class=\"note\">${esc(block.text)}</p>")
            is Block.Table -> table(block)
            is Block.Labels -> {
                appendLine("<div class=\"labels\">")
                block.labels.forEach { lines ->
                    append("<div class=\"label\">")
                    lines.forEachIndexed { i, line -> append(if (i == 0) "<strong>${esc(line)}</strong>" else "<br>${esc(line)}") }
                    appendLine("</div>")
                }
                appendLine("</div>")
            }
        }
        appendLine("</main>")
        appendLine("</body>")
        appendLine("</html>")
    }

    private fun StringBuilder.table(t: Block.Table) {
        appendLine("<table>")
        t.caption?.let { appendLine("<caption>${esc(it)}</caption>") }
        fun cls(c: Column) = if (c.align == Align.RIGHT) " class=\"r\"" else ""
        appendLine("<thead><tr>" + t.columns.joinToString("") { "<th${cls(it)}>${esc(it.title)}</th>" } + "</tr></thead>")
        appendLine("<tbody>")
        t.rows.forEachIndexed { i, row ->
            appendLine("<tr>" + row.mapIndexed { c, cell -> "<td${cls(t.columns[c])}>${esc(cell)}</td>" }.joinToString("") + "</tr>")
            t.details.getOrNull(i)?.let { appendLine("<tr class=\"more\"><td colspan=\"${t.columns.size}\">${esc(it)}</td></tr>") }
        }
        appendLine("</tbody>")
        appendLine("</table>")
    }

    /** Text with HTML's special characters escaped. */
    fun esc(text: String): String = buildString {
        for (ch in text) when (ch) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(ch)
        }
    }

    private const val STYLE = """
:root { color-scheme: light dark; --ink: #1b1b1f; --muted: #5d5e66; --line: #d6d6dc; --bg: #ffffff; --band: #f3f3f7; }
@media (prefers-color-scheme: dark) { :root { --ink: #e4e4ea; --muted: #a8a9b3; --line: #3a3b42; --bg: #141418; --band: #1d1d23; } }
body { margin: 0; padding: 16px; font: 15px/1.4 system-ui, -apple-system, "Segoe UI", sans-serif; color: var(--ink); background: var(--bg); }
header, main { max-width: 900px; margin: 0 auto; }
header h1 { margin: 0; font-size: 1.5em; }
header p, .detail { margin: 2px 0 0; color: var(--muted); }
h2 { margin: 32px 0 0; font-size: 1.3em; border-bottom: 2px solid var(--line); padding-bottom: 4px; }
h3 { margin: 20px 0 0; font-size: 1.1em; }
.note { margin: 8px 0; color: var(--muted); }
table { width: 100%; border-collapse: collapse; margin: 10px 0; display: block; overflow-x: auto; }
caption { text-align: left; font-weight: 600; padding: 4px 0; }
th, td { padding: 4px 8px; text-align: left; border-bottom: 1px solid var(--line); white-space: nowrap; }
th { background: var(--band); }
.r { text-align: right; font-variant-numeric: tabular-nums; }
tr.more td { color: var(--muted); font-size: 0.9em; white-space: normal; border-bottom: 1px solid var(--line); }
tr:has(+ tr.more) td { border-bottom: none; }
.labels { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 8px; margin-top: 16px; }
.label { border: 1px solid var(--line); border-radius: 6px; padding: 8px; }
"""
}

/**
 * Writes a [Report]'s tables as CSV for spreadsheets: one line per row, after the section (level-1
 * heading), event (level-2 heading) and caption it's under. A header line comes before the first table
 * and again whenever the columns change. Notes are left out; a row's detail line (a relay's swimmers, a
 * DQ reason…) goes in a last "Details" column. Labels are one line each.
 */
object ReportCsv {
    fun write(report: Report): String = buildString {
        var section = ""
        var event = ""
        var header: List<String>? = null
        for (block in report.blocks) when (block) {
            is Block.Heading -> if (block.level == 1) { section = block.text; event = "" } else event = block.text
            is Block.Note -> {}
            is Block.Table -> {
                val columns = listOf("Section", "Event", "Group") + block.columns.map { it.title } + "Details"
                if (columns != header) {
                    if (header != null) append("\r\n")
                    line(columns)
                    header = columns
                }
                block.rows.forEachIndexed { i, row -> line(listOf(section, event, block.caption.orEmpty()) + row + block.details.getOrNull(i).orEmpty()) }
            }
            is Block.Labels -> block.labels.forEach { line(it) }
        }
    }

    private fun StringBuilder.line(cells: List<String>) {
        append(cells.joinToString(",") { cell(it) })
        append("\r\n")
    }

    /** A cell, quoted when it holds a comma, quote or line break. */
    fun cell(text: String): String =
        if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + text.replace("\"", "\"\"") + "\"" else text
}
