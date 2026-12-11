package dev.onemeet.app

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import dev.onemeet.app.ui.QrMatrix
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Reads the QR code in [image] the way a phone's scanner does (ZXing). */
fun decodeQr(image: BufferedImage): String {
    val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
    val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width, image.height, pixels)))
    return QRCodeReader().decode(bitmap, mapOf(DecodeHintType.PURE_BARCODE to false)).text
}

/** [matrix] drawn [scale] pixels per module with a four-module quiet zone, black on white. */
fun render(matrix: QrMatrix, scale: Int = 4): BufferedImage {
    val side = (matrix.size + 8) * scale
    val image = BufferedImage(side, side, BufferedImage.TYPE_INT_RGB)
    for (y in 0 until side) for (x in 0 until side) {
        val mx = x / scale - 4
        val my = y / scale - 4
        val dark = mx in 0 until matrix.size && my in 0 until matrix.size && matrix.isDark(mx, my)
        image.setRGB(x, y, if (dark) 0x000000 else 0xFFFFFF)
    }
    return image
}

class QrCodesTest {
    @Test fun anAddressReadsBack() {
        for (address in listOf("http://192.168.1.20:8080/", "https://live.example.org/meets/K7WQ3P/", "https://résultats.example.fr/meets/K7WQ3P/")) {
            assertEquals(address, decodeQr(render(qrCodeOf(address))))
        }
    }

    @Test fun anAddressMakesASmallCode() {
        // Version 2 or 3 (25 or 29 modules): coarse enough to scan off a laptop screen across a table.
        assertTrue(qrCodeOf("https://live.example.org/meets/K7WQ3P/").size <= 29)
    }
}
