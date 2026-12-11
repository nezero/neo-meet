package dev.onemeet.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A QR code's modules: [size] × [size], `true` = dark. The desktop makes them (`qrCodeOf`, ZXing). */
class QrMatrix(val size: Int, private val dark: BooleanArray) {
    init {
        require(dark.size == size * size) { "a QR code is square" }
    }

    fun isDark(x: Int, y: Int): Boolean = dark[y * size + x]
}

/**
 * Draws [matrix] dark on white with the quiet zone (four modules) the standard asks for, whatever the
 * theme: phone cameras read dark-on-light codes best. [text] is what it encodes, for screen readers.
 */
@Composable
fun QrCode(matrix: QrMatrix, text: String, modifier: Modifier = Modifier, size: Dp = 160.dp) {
    Canvas(modifier.size(size).semantics { contentDescription = "QR code of $text" }) {
        val quiet = 4
        val module = this.size.minDimension / (matrix.size + 2 * quiet)
        drawRect(Color.White)
        for (y in 0 until matrix.size) for (x in 0 until matrix.size) {
            if (matrix.isDark(x, y)) {
                // A little overlap so neighbouring modules don't show hairline gaps.
                drawRect(Color.Black, Offset((x + quiet) * module, (y + quiet) * module), Size(module + 0.5f, module + 0.5f))
            }
        }
    }
}
