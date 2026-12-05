package dev.onemeet.app

import dev.onemeet.app.reports.ReportKind
import dev.onemeet.app.reports.ReportRequest
import dev.onemeet.app.reports.Reports
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.pdmodel.common.PDRectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PdfPreviewTest {
    private val report = Reports.build(MeetSession(SampleMeet.create()), ReportRequest(ReportKind.HEAT_SHEET))

    @Test fun drawsTheSamePagesAsThePdf() = runBlocking {
        val pdfPages = PdfReport(PDRectangle.LETTER).document(report).use { it.numberOfPages }
        val preview = PdfPreview(report, PDRectangle.LETTER, dpi = 50f)
        assertEquals(pdfPages, preview.pageCount)
        assertEquals(8.5f / 11f, preview.aspectRatio, 0.001f)
        val page = assertNotNull(preview.render(0))
        assertTrue(page.width in 424..425, "8.5 inches at 50 dpi: ${page.width}")
        assertTrue(page.height in 549..550, "11 inches at 50 dpi: ${page.height}")
        assertNull(preview.render(pdfPages), "no page after the last")
        preview.close()
        assertNull(preview.render(0), "nothing is drawn once closed")
    }

    @Test fun a4Pages() = runBlocking {
        val preview = PdfPreview(report, PDRectangle.A4, dpi = 30f)
        assertTrue(preview.aspectRatio in 0.70f..0.71f)
        preview.close()
    }
}
