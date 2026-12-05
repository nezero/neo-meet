package dev.onemeet.app

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import dev.onemeet.app.reports.Report
import dev.onemeet.app.ui.PagePreview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.rendering.PDFRenderer

/**
 * A report's pages for Print preview, drawn from the same PDF that printing sends ([PdfReport]), so the
 * preview matches the paper. Pages are drawn one at a time on a single background thread (a PDFBox
 * document isn't thread-safe); [close] frees the document once the drawing in progress is done.
 */
class PdfPreview(report: Report, pageSize: PDRectangle = PdfReport.defaultPageSize(), private val dpi: Float = 110f) : PagePreview, AutoCloseable {
    private val doc: PDDocument = PdfReport(pageSize).document(report)
    private val renderer = PDFRenderer(doc)
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val thread = Dispatchers.IO.limitedParallelism(1)
    private var closed = false

    override val pageCount: Int = doc.numberOfPages
    override val aspectRatio: Float = (if (pageCount > 0) doc.getPage(0).mediaBox else pageSize).let { it.width / it.height }

    override suspend fun render(index: Int): ImageBitmap? = withContext(thread) {
        if (closed || index !in 0 until pageCount) null
        else runCatching { renderer.renderImageWithDPI(index, dpi).toComposeImageBitmap() }.getOrNull()
    }

    override fun close() {
        CoroutineScope(SupervisorJob() + thread).launch { closed = true; doc.close() }
    }
}
