package dev.neomeet.app

import dev.neomeet.app.reports.Align
import dev.neomeet.app.reports.Block
import dev.neomeet.app.reports.Column
import dev.neomeet.app.reports.Report
import dev.neomeet.app.reports.ReportKind
import dev.neomeet.app.reports.ReportRequest
import dev.neomeet.app.reports.Reports
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.text.PDFTextStripper
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class PdfReportTest {
    private val dir: Path = createTempDirectory("neomeet-pdf")

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    private fun pagesOf(report: Report, size: PDRectangle = PDRectangle.LETTER): List<String> {
        val path = dir.resolve("report.pdf")
        PdfReport(size).save(report, path)
        Loader.loadPDF(path.toFile()).use { doc ->
            val stripper = PDFTextStripper()
            return (1..doc.numberOfPages).map { stripper.startPage = it; stripper.endPage = it; stripper.getText(doc) }
        }
    }

    @Test fun savesEveryFormat() {
        val report = Reports.build(MeetSession(SampleMeet.create()), ReportRequest(ReportKind.PSYCH_SHEET))
        for (format in dev.neomeet.app.reports.ReportFormat.entries) {
            val path = dir.resolve("psych.${format.extension}")
            saveReport(report, format, path)
            val bytes = java.nio.file.Files.readAllBytes(path)
            when (format) {
                dev.neomeet.app.reports.ReportFormat.PDF -> assertEquals("%PDF", String(bytes, 0, 4, Charsets.US_ASCII))
                dev.neomeet.app.reports.ReportFormat.HTML -> assertTrue(String(bytes, Charsets.UTF_8).startsWith("<!DOCTYPE html>"))
                dev.neomeet.app.reports.ReportFormat.CSV -> {
                    val text = String(bytes, Charsets.UTF_8)
                    assertTrue(text.startsWith("\uFEFFSection,Event,Group,"), "a BOM so spreadsheets read it as UTF-8")
                    assertTrue(text.lines().size > 100)
                }
            }
        }
    }

    @Test fun heatSheetOfTheSampleMeet() {
        val session = MeetSession(SampleMeet.create())
        val pages = pagesOf(Reports.build(session, ReportRequest(ReportKind.HEAT_SHEET)))
        assertTrue(pages.size > 4, "${pages.size} pages")
        pages.forEachIndexed { i, text ->
            assertTrue("Neo Meet Winter Invitational" in text && "Heat Sheet" in text, "header on page ${i + 1}")
            assertTrue("Page ${i + 1} of ${pages.size}" in text, "footer on page ${i + 1}")
        }
        assertTrue("Session 1: Saturday Morning" in pages.first())
        assertTrue("Event 1 Girls 10 & Under 100 Yard Freestyle" in pages.first().replace("  ", " "))
        assertTrue(pages.any { it.body().first().startsWith("Session 2") }, "session 2 starts on a new page")
        // A page never starts with a bare heat: it names its event.
        pages.forEach { page -> assertTrue(!page.body().first().startsWith("Heat "), "page starts with: ${page.body().first()}") }
        assertTrue(pages.any { it.body().first().endsWith("(continued)") })
        assertTrue(pages.drop(1).first().lines()[1].endsWith("Session 1: Saturday Morning"), "the page header names the session")
        // Each event heading is followed on its page by the start of its heats.
        pages.forEach { page -> assertTrue(!page.body().last().startsWith("Event "), "no heading left at the bottom") }
    }

    /** The page's text without the header (2 lines) and footer, which the text extractor lists third. */
    @Test fun psychSheetListsSplitButHeadingsStayWithTheirRows() {
        val pages = pagesOf(Reports.build(MeetSession(SampleMeet.create()), ReportRequest(ReportKind.PSYCH_SHEET)))
        pages.forEach { page ->
            val body = page.body()
            assertTrue(!body.last().startsWith("Event "), "no heading left at the bottom")
            body.forEachIndexed { i, line -> if (line.startsWith("Event ")) assertTrue(body.size > i + 2, "a heading has its titles and rows: $line") }
        }
        assertTrue(pages.any { p -> p.body().first().let { it.startsWith("Event ") && it.endsWith("(continued)") } }, "long lists continue on the next page, naming the event")
    }

    private fun String.body() = lines().filter { it.isNotBlank() }.drop(3)

    @Test fun longTablesContinueWithTheirHeaders() {
        val columns = listOf(Column("Lane", 1f, Align.RIGHT), Column("Name", 4f))
        val report = Report("Test", "Meet", "2026-12-12", listOf(Block.Heading("Event 1  Long"), Block.Table("Heat 1 of 1", columns, (1..120).map { listOf("$it", "Swimmer $it") })))
        val pages = pagesOf(report)
        assertTrue(pages.size >= 3)
        assertTrue(pages.drop(1).all { "Event 1 Long, Heat 1 of 1 (continued)" in it.replace("  ", " ") && "Lane Name" in it })
        assertEquals(120, pages.sumOf { p -> p.lines().count { it.startsWith("Swimmer ") || Regex("""^\d+ Swimmer \d+$""").matches(it) } })
    }

    @Test fun namesInManyAlphabetsPrintAndLongTextIsShortened() {
        val columns = listOf(Column("Name", 1f), Column("Team", 1f))
        val names = listOf("Żofia Łukasiewicz", "Ayşe Şahin", "Анна Иванова", "Ελένη Παπαδοπούλου", "Nguyễn Thị Lan")
        val rows = names.map { listOf(it, "AQ") } + listOf(listOf("Long " + "very long ".repeat(20), "李"))
        val text = pagesOf(Report("Test", "Meet", "2026-12-12", listOf(Block.Table(null, columns, rows)))).single()
        names.forEach { assertTrue(it in text, "$it prints") }
        assertTrue("…" in text, "long text is shortened")
        assertTrue(text.lines().any { it.trimEnd().endsWith("?") && it.startsWith("Long") }, "letters the font lacks print as ?")
    }

    @Test fun theFontIsEmbedded() {
        val path = dir.resolve("font.pdf")
        PdfReport().save(Report("Test", "Meet", "2026-12-12", listOf(Block.Note("Hello"))), path)
        Loader.loadPDF(path.toFile()).use { doc ->
            val fonts = doc.getPage(0).resources.fontNames.map { doc.getPage(0).resources.getFont(it) }
            assertTrue(fonts.isNotEmpty() && fonts.all { it.isEmbedded && "LiberationSans" in it.name }, fonts.map { it.name }.toString())
        }
    }

    @Test fun labelsFillSheetsOfThirty() {
        val labels = (1..31).map { listOf("${it}th place", "Swimmer $it", "Team", "Event 1", "1:00.00", "Meet") }
        val pages = pagesOf(Report("Award Labels", "Meet", "2026-12-12", listOf(Block.Labels(labels))))
        assertEquals(2, pages.size, "3 × 10 labels a page on Letter")
        assertTrue("Swimmer 30" in pages[0] && "Swimmer 31" in pages[1])
        assertTrue("Page 1 of" !in pages[0], "label sheets have no page header or footer")
        assertEquals(2, pagesOf(Report("Award Labels", "Meet", "2026-12-12", listOf(Block.Labels(labels.take(22)))), PDRectangle.A4).size, "3 × 7 on A4")
    }

    @Test fun paperSizeFollowsTheCountry() {
        assertEquals(PDRectangle.LETTER, PdfReport.defaultPageSize(Locale.US))
        assertEquals(PDRectangle.A4, PdfReport.defaultPageSize(Locale.UK))
        assertEquals(PDRectangle.A4, PdfReport.defaultPageSize(Locale.GERMANY))
    }
}
