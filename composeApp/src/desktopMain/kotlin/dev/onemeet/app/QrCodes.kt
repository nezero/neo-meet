package dev.onemeet.app

import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import dev.onemeet.app.ui.QrMatrix

/**
 * The QR code of [text] (a live results address), for phones to scan. Error correction M (15 %) copes
 * with a glare on a laptop screen or a crease in a printout while keeping the code coarse enough to scan
 * from a distance.
 */
fun qrCodeOf(text: String): QrMatrix {
    val code = Encoder.encode(text, ErrorCorrectionLevel.M, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
    val m = code.matrix
    return QrMatrix(m.width, BooleanArray(m.width * m.height) { i -> m.get(i % m.width, i / m.width).toInt() == 1 })
}
