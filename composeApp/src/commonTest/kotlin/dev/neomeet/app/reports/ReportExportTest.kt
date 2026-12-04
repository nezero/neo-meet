package dev.neomeet.app.reports

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReportExportTest {
    private val report = Report(
        "Results", "Winter <Invite>", "2026-12-12",
        listOf(
            Block.Heading("Session 1", "Saturday", level = 1),
            Block.Heading("Event 1  Girls 50 Free"),
            Block.Note("Unofficial results"),
            Block.Table(
                "Heat 1", listOf(Column("Place", 1f, Align.RIGHT), Column("Name", 3f)),
                listOf(listOf("1", "Adams, Ava"), listOf("2", "O\"Neil, Kim")), listOf(null, "DQ: One-hand touch"),
            ),
            Block.Heading("Event 2  Relay"),
            Block.Table(null, listOf(Column("Relay", 3f)), listOf(listOf("AQ 'A'"))),
        ),
    )

    @Test fun htmlIsOneEscapedPage() {
        val html = ReportHtml.write(report)
        assertTrue(html.startsWith("<!DOCTYPE html>"))
        assertTrue("<title>Winter &lt;Invite&gt; · Results</title>" in html)
        assertTrue("<h2>Session 1</h2><p class=\"detail\">Saturday</p>" in html)
        assertTrue("<h3>Event 1  Girls 50 Free</h3>" in html)
        assertTrue("<caption>Heat 1</caption>" in html)
        assertTrue("<td class=\"r\">1</td><td>Adams, Ava</td>" in html, "right-aligned columns keep their alignment")
        assertTrue("O&quot;Neil, Kim" in html)
        assertTrue("<tr class=\"more\"><td colspan=\"2\">DQ: One-hand touch</td></tr>" in html)
        assertEquals(1, Regex("<tr class=\"more\">").findAll(html).count(), "no empty detail rows")
        assertTrue("prefers-color-scheme: dark" in html)
        assertFalse("<script" in html || "http" in html, "self-contained: nothing loaded from elsewhere")
    }

    @Test fun htmlLabels() {
        val html = ReportHtml.write(Report("Award Labels", "M", "d", listOf(Block.Labels(listOf(listOf("1st place", "Ava"))))))
        assertTrue("<div class=\"label\"><strong>1st place</strong><br>Ava</div>" in html)
    }

    @Test fun csvHasTheTablesWithTheirHeadings() {
        val lines = ReportCsv.write(report).split("\r\n")
        assertEquals(
            listOf(
                "Section,Event,Group,Place,Name,Details",
                "Session 1,Event 1  Girls 50 Free,Heat 1,1,\"Adams, Ava\",",
                "Session 1,Event 1  Girls 50 Free,Heat 1,2,\"O\"\"Neil, Kim\",DQ: One-hand touch",
                "",
                "Section,Event,Group,Relay,Details",
                "Session 1,Event 2  Relay,,AQ 'A',",
                "",
            ),
            lines,
        )
        assertEquals("1st place,Ava\r\n", ReportCsv.write(Report("L", "M", "d", listOf(Block.Labels(listOf(listOf("1st place", "Ava")))))))
        assertEquals("\"a\nb\"", ReportCsv.cell("a\nb"))
    }
}
