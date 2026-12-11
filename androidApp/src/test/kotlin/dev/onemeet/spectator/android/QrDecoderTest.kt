package dev.onemeet.spectator.android

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Camera frames (brightness only, rows padded like a camera's) with a meet's QR code somewhere in them. */
class QrDecoderTest {
    private val link = "https://live.example.org/meets/K7WQ3P/"

    /**
     * A [width] × [height] grey frame with rows [stride] bytes apart, holding [text]'s QR code [side] pixels
     * wide at ([left], [top]), turned a quarter [turns] times.
     */
    private fun frame(text: String, width: Int = 640, height: Int = 480, stride: Int = width, side: Int = 240, left: Int = 200, top: Int = 120, turns: Int = 0): ByteArray {
        val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, side, side, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 4))
        val noise = Random(7)
        val bytes = ByteArray(stride * height) { (90 + noise.nextInt(60)).toByte() } // a grey, slightly noisy background
        for (y in 0 until side) for (x in 0 until side) {
            val (cx, cy) = when (turns % 4) { 0 -> x to y; 1 -> y to side - 1 - x; 2 -> side - 1 - x to side - 1 - y; else -> side - 1 - y to x }
            bytes[(top + y) * stride + left + x] = (if (code[cx, cy]) 20 else 235).toByte()
        }
        return bytes
    }

    @Test fun readsACodeInAFrame() {
        assertEquals(link, QrDecoder().decode(frame(link), 640, 480))
    }

    @Test fun rowsPaddedLikeACamerasAreSkipped() {
        // Many phones pad each 640-pixel row to 704 bytes.
        assertEquals(link, QrDecoder().decode(frame(link, stride = 704), 640, 480, rowStride = 704))
    }

    @Test fun anyAngle() {
        val decoder = QrDecoder()
        for (turns in 0..3) assertEquals(link, decoder.decode(frame(link, turns = turns), 640, 480), "turned $turns quarters")
    }

    @Test fun aSmallCodeFarAway() {
        assertEquals("http://192.168.1.20:8080/", QrDecoder().decode(frame("http://192.168.1.20:8080/", side = 120, left = 40, top = 300), 640, 480))
    }

    @Test fun noCodeNoText() {
        val decoder = QrDecoder()
        assertNull(decoder.decode(ByteArray(640 * 480) { 128.toByte() }, 640, 480))
        // The decoder carries on after a frame without a code.
        assertEquals(link, decoder.decode(frame(link), 640, 480))
    }

    @Test fun aShortFrameIsRefused() {
        assertFailsWith<IllegalArgumentException> { QrDecoder().decode(ByteArray(100), 640, 480) }
    }
}
