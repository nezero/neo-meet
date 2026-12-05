package dev.onemeet.app

import dev.onemeet.app.reports.Align
import dev.onemeet.app.reports.Block
import dev.onemeet.app.reports.Column
import dev.onemeet.app.reports.Report
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.fontbox.ttf.TTFParser
import org.apache.fontbox.ttf.TrueTypeFont
import org.apache.pdfbox.io.RandomAccessReadBuffer
import org.apache.pdfbox.pdmodel.font.PDFont
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.printing.PDFPageable
import java.awt.print.PrinterJob
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.absolute
import kotlin.io.path.createDirectories

/**
 * Lays a [Report] out on pages and writes it as a PDF, or prints it. Printing sends the same PDF to
 * the printer, so paper and PDF match.
 *
 * Text uses Liberation Sans (bundled, SIL Open Font License; the same letter widths as Helvetica and
 * Arial), embedded in each PDF with only the letters it uses, so the PDF looks the same everywhere.
 * It covers Latin (including Central European), Greek and Cyrillic; other letters print as "?".
 */
class PdfReport(private val pageSize: PDRectangle = defaultPageSize()) {
    /** The fonts of the document being built (embedded per document). */
    private lateinit var regular: Font
    private lateinit var bold: Font

    /** An embedded font, and which characters it can show. */
    private class Font(val pdf: PDFont, private val ttf: TrueTypeFont) {
        private val cmap = ttf.getUnicodeCmapLookup()
        fun canShow(codePoint: Int): Boolean = cmap.getGlyphId(codePoint) != 0
    }

    private val margin = 40f
    private val headerHeight = 34f
    private val footerHeight = 22f
    private val bodySize = 9.5f
    private val rowHeight = 13f
    private val captionHeight = 17f
    private val detailHeight = 11f
    private val writeInHeight = 26f
    private val headingHeight = 22f
    private val sessionHeight = 34f
    private val gap = 6f

    private val left get() = margin
    private val right get() = pageSize.width - margin
    private val bodyTop get() = pageSize.height - margin - headerHeight
    private val bodyBottom get() = margin + footerHeight
    private val bodyHeight get() = bodyTop - bodyBottom

    /** Writes [report] to [path] as a PDF (replacing a file that's already there). */
    fun save(report: Report, path: Path) {
        path.absolute().parent?.createDirectories()
        document(report).use { doc -> java.nio.file.Files.newOutputStream(path).use(doc::save) }
    }

    /** Shows the system print dialog and prints [report]. Returns `false` if the user cancelled. */
    fun print(report: Report, jobName: String): Boolean = document(report).use { doc ->
        val job = PrinterJob.getPrinterJob()
        job.jobName = jobName
        job.setPageable(PDFPageable(doc))
        if (!job.printDialog()) return false
        job.print()
        true
    }

    /** The laid-out PDF. The caller closes it. */
    fun document(report: Report): PDDocument {
        val doc = PDDocument()
        regular = embed(doc, REGULAR)
        bold = embed(doc, BOLD)
        (report.blocks.singleOrNull() as? Block.Labels)?.let { labels ->
            drawLabels(doc, labels.labels)
            doc.documentInformation.title = "${report.meetName} – ${report.title}"
            doc.documentInformation.creator = "One Meet"
            return doc
        }
        val pages = paginate(report.blocks)
        try {
            pages.forEachIndexed { i, layout ->
                val page = PDPage(pageSize)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { out ->
                    drawFrame(out, report, layout.session, i + 1, pages.size)
                    layout.items.forEach { (y, piece) -> draw(out, piece, y) }
                }
            }
            doc.documentInformation.title = "${report.meetName} – ${report.title}"
            doc.documentInformation.creator = "One Meet"
        } catch (e: Throwable) {
            doc.close()
            throw e
        }
        return doc
    }

    // --- Labels ---------------------------------------------------------------------------------

    /** A label sheet: where the first label is, label size, and the step to the next label. */
    private data class LabelSheet(val left: Float, val top: Float, val width: Float, val height: Float, val stepX: Float, val stepY: Float, val columns: Int, val rows: Int)

    /** Avery 5160 on Letter (3 × 10, 2⅝" × 1"); Avery L7160 on A4 (3 × 7, 63.5 × 38.1 mm). */
    private val labelSheet: LabelSheet
        get() = if (pageSize.width < 600f && pageSize.height > 800f) LabelSheet(20.5f, 43f, 180f, 108f, 187.2f, 108f, 3, 7)
        else LabelSheet(13.5f, 36f, 189f, 72f, 198f, 72f, 3, 10)

    private fun drawLabels(doc: PDDocument, labels: List<List<String>>) {
        val sheet = labelSheet
        labels.chunked(sheet.columns * sheet.rows).forEach { pageLabels ->
            val page = PDPage(pageSize)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { out ->
                pageLabels.forEachIndexed { i, lines ->
                    val x = sheet.left + (i % sheet.columns) * sheet.stepX + 8f
                    val top = pageSize.height - sheet.top - (i / sheet.columns) * sheet.stepY
                    val lineHeight = minOf(10.5f, (sheet.height - 10f) / lines.size.coerceAtLeast(1))
                    lines.forEachIndexed { n, line ->
                        text(out, if (n == 0) bold else regular, if (n == 0) 9f else 7.5f, line, x, top - 12f - n * lineHeight, sheet.width - 16f)
                    }
                }
            }
        }
    }

    // --- Layout ---------------------------------------------------------------------------------

    private sealed interface Piece {
        val height: Float
    }

    private inner class SessionTitle(val text: String, val detail: String?) : Piece { override val height = sessionHeight }
    private inner class EventTitle(val text: String, val detail: String?) : Piece { override val height = headingHeight }
    private inner class Caption(val text: String) : Piece { override val height = captionHeight }
    private inner class HeaderRow(val columns: List<Column>) : Piece { override val height = rowHeight }
    private inner class Row(val columns: List<Column>, val cells: List<String>, val detail: String?, val writeIn: Boolean = false) : Piece {
        override val height = (if (writeIn) writeInHeight else rowHeight) + if (detail != null) detailHeight else 0f
    }
    private inner class Note(val text: String) : Piece { override val height = rowHeight + gap }
    private inner class Gap : Piece { override val height = gap }

    /** One page: the session it's in (for the page header) and its pieces with their top y. */
    private class PageLayout(var session: String?) {
        val items = mutableListOf<Pair<Float, Piece>>()
    }

    private fun paginate(blocks: List<Block>): List<PageLayout> {
        var session: String? = null
        val pages = mutableListOf(PageLayout(session))
        var y = bodyTop
        fun newPage() {
            pages += PageLayout(session)
            y = bodyTop
        }
        fun place(piece: Piece) {
            pages.last().items += y to piece
            y -= piece.height
        }
        fun room() = y - bodyBottom
        fun pageIsEmpty() = pages.last().items.isEmpty()
        var eventTitle = ""

        blocks.forEachIndexed { index, block ->
            when (block) {
                is Block.Heading -> {
                    val piece: Piece = if (block.level == 1) SessionTitle(block.text, block.detail) else EventTitle(block.text, block.detail)
                    // A session starts a new page; any heading keeps with the start of what follows it.
                    if (block.level == 1 && !pageIsEmpty()) newPage()
                    val next = blocks.getOrNull(index + 1)?.let(::minimumStart) ?: 0f
                    if (room() < piece.height + next && !pageIsEmpty()) newPage()
                    if (block.level == 1) {
                        session = block.text
                        pages.last().session = session
                        eventTitle = ""
                    }
                    place(piece)
                    if (block.level == 2) eventTitle = block.text
                }
                is Block.Table -> {
                    val caption = block.caption?.let(::Caption)
                    // A heat (a table with a caption) stays on one page when it can; a long list just
                    // needs its column titles and a few rows before the page ends.
                    val afterHeading = index > 0 && blocks[index - 1] is Block.Heading
                    if (room() < tableStart(block, afterHeading) && !pageIsEmpty()) {
                        newPage()
                        // A heat that moved to a new page says which event it belongs to.
                        if (!afterHeading && eventTitle.isNotEmpty()) place(EventTitle("$eventTitle (continued)", null))
                    }
                    caption?.let(::place)
                    place(HeaderRow(block.columns))
                    block.rows.forEachIndexed { r, cells ->
                        val row = Row(block.columns, cells, block.details.getOrNull(r), block.writeIn)
                        if (room() < row.height) {
                            // Continue the table on the next page with its caption and column titles.
                            newPage()
                            place(Caption("${listOf(eventTitle, block.caption.orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")} (continued)"))
                            place(HeaderRow(block.columns))
                        }
                        place(row)
                    }
                    if (room() >= gap) place(Gap())
                }
                is Block.Labels -> {} // labels print on their own, as label sheets (see document)
                is Block.Note -> {
                    if (room() < rowHeight + gap) newPage()
                    place(Note(block.text))
                }
            }
        }
        return pages
    }

    /** Space the start of [block] needs, so a heading isn't stranded above it. */
    private fun minimumStart(block: Block): Float = when (block) {
        is Block.Heading -> if (block.level == 1) 0f else headingHeight
        is Block.Table -> tableStart(block, afterHeading = false)
        is Block.Note -> rowHeight
        is Block.Labels -> 0f
    }

    /** How much of [table] must fit before the page ends: a whole heat if it fits a page, else the titles and 3 rows. */
    private fun tableStart(table: Block.Table, afterHeading: Boolean): Float {
        val perRow = if (table.writeIn) writeInHeight else rowHeight
        val whole = (if (table.caption != null) captionHeight else 0f) + rowHeight + perRow * table.rows.size + detailHeight * table.details.count { it != null }
        val keepWhole = table.caption != null && whole <= bodyHeight - (if (afterHeading) headingHeight else 0f)
        return if (keepWhole) whole else (if (table.caption != null) captionHeight else 0f) + rowHeight + perRow * minOf(table.rows.size, 3)
    }

    // --- Drawing --------------------------------------------------------------------------------

    private fun drawFrame(out: PDPageContentStream, report: Report, session: String?, page: Int, pages: Int) {
        val top = pageSize.height - margin
        text(out, bold, 12f, report.meetName, left, top - 12f, right - left - 160f)
        textRight(out, bold, 12f, report.title, right, top - 12f)
        text(out, regular, 9f, report.meetDates, left, top - 25f, (right - left) / 2)
        session?.let { textRight(out, regular, 9f, it, right, top - 25f) }
        line(out, top - headerHeight + 4f)
        val bottom = margin
        line(out, bottom + footerHeight - 8f)
        text(out, regular, 8f, "One Meet", left, bottom + 2f, 100f)
        textRight(out, regular, 8f, "Page $page of $pages", right, bottom + 2f)
    }

    private fun draw(out: PDPageContentStream, piece: Piece, top: Float) {
        when (piece) {
            is SessionTitle -> {
                out.setNonStrokingColor(0.90f, 0.90f, 0.93f)
                out.addRect(left, top - 30f, right - left, 28f)
                out.fill()
                out.setNonStrokingColor(0f, 0f, 0f)
                text(out, bold, 12.5f, piece.text, left + 6f, top - 13f, right - left - 12f)
                piece.detail?.let { text(out, regular, 9f, it, left + 6f, top - 25f, right - left - 12f) }
            }
            is EventTitle -> {
                text(out, bold, 11f, piece.text, left, top - 15f, right - left - 150f)
                piece.detail?.let { textRight(out, regular, 9f, it, right, top - 15f) }
            }
            is Caption -> text(out, bold, bodySize, piece.text, left, top - 12f, right - left)
            is HeaderRow -> {
                cells(out, bold, piece.columns, piece.columns.map { it.title }, top)
                line(out, top - rowHeight + 1f, width = 0.4f)
            }
            is Row -> {
                // Write-in rows sit their text near the bottom, on the line where times are written.
                cells(out, regular, piece.columns, piece.cells, if (piece.writeIn) top - (writeInHeight - rowHeight) else top)
                piece.detail?.let {
                    // Under the second column (the name), in small type.
                    val total = piece.columns.sumOf { c -> c.width.toDouble() }.toFloat()
                    val x = left + (right - left) * piece.columns.first().width / total
                    text(out, regular, 8f, it, x, top - rowHeight - 7f, right - x)
                }
            }
            is Note -> text(out, regular, bodySize, piece.text, left, top - 10f, right - left)
            is Gap -> {}
        }
    }

    private fun cells(out: PDPageContentStream, font: Font, columns: List<Column>, cells: List<String>, top: Float) {
        val total = columns.sumOf { it.width.toDouble() }.toFloat()
        val padding = 6f
        var x = left
        columns.forEachIndexed { i, column ->
            val width = (right - left) * column.width / total
            val baseline = top - 10f
            when (column.align) {
                Align.LEFT -> text(out, font, bodySize, cells[i], x, baseline, width - padding)
                Align.RIGHT -> textRight(out, font, bodySize, fit(font, bodySize, cells[i], width - padding), x + width - padding, baseline)
            }
            x += width
        }
    }

    private fun text(out: PDPageContentStream, font: Font, size: Float, text: String, x: Float, y: Float, maxWidth: Float) {
        out.beginText()
        out.setFont(font.pdf, size)
        out.newLineAtOffset(x, y)
        out.showText(fit(font, size, text, maxWidth))
        out.endText()
    }

    private fun textRight(out: PDPageContentStream, font: Font, size: Float, text: String, x: Float, y: Float) {
        val safe = printable(font, text)
        text(out, font, size, safe, x - width(font, size, safe), y, Float.MAX_VALUE)
    }

    private fun line(out: PDPageContentStream, y: Float, width: Float = 0.6f) {
        out.setLineWidth(width)
        out.moveTo(left, y)
        out.lineTo(right, y)
        out.stroke()
    }

    private fun width(font: Font, size: Float, text: String) = font.pdf.getStringWidth(text) / 1000f * size

    /** [text] shortened with "…" to fit [maxWidth]. */
    private fun fit(font: Font, size: Float, text: String, maxWidth: Float): String {
        val safe = printable(font, text)
        if (width(font, size, safe) <= maxWidth) return safe
        var end = safe.length
        while (end > 0 && width(font, size, safe.take(end) + "…") > maxWidth) end--
        return safe.take(end) + "…"
    }

    /** Replaces characters the font can't show with "?". */
    private fun printable(font: Font, text: String): String = buildString {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (font.canShow(cp)) appendCodePoint(cp) else append('?')
            i += Character.charCount(cp)
        }
    }

    companion object {
        private const val REGULAR = "/fonts/LiberationSans-Regular.ttf"
        private const val BOLD = "/fonts/LiberationSans-Bold.ttf"

        /** Font files, read from the app once. */
        private val fontBytes = mutableMapOf<String, ByteArray>()

        private fun embed(doc: PDDocument, resource: String): Font {
            val bytes = synchronized(fontBytes) {
                fontBytes.getOrPut(resource) {
                    PdfReport::class.java.getResourceAsStream(resource)?.use { it.readBytes() } ?: error("Missing font $resource")
                }
            }
            val ttf = TTFParser().parse(RandomAccessReadBuffer(bytes))
            return Font(PDType0Font.load(doc, ttf, true), ttf)
        }

        /** US Letter in the US, Canada and other Letter countries; A4 elsewhere. */
        fun defaultPageSize(locale: Locale = Locale.getDefault()): PDRectangle =
            if (locale.country in setOf("US", "CA", "MX", "PH", "CL", "CO", "VE", "GT", "PR")) PDRectangle.LETTER else PDRectangle.A4
    }
}
