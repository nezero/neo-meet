package dev.onemeet.spectator.android

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Finds a QR code in a camera frame's brightness (the Y plane of CameraX's YUV images) with ZXing. The code
 * can be at any angle, so the frame's rotation doesn't matter. One decoder per camera: not thread-safe.
 */
class QrDecoder {
    private val reader = QRCodeReader()
    private val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.CHARACTER_SET to "UTF-8")

    /**
     * [luminance] holds [height] rows of [width] pixels, each row starting [rowStride] bytes after the last
     * (cameras pad rows). Returns the code's text, or `null` when there's no readable code in the frame.
     */
    fun decode(luminance: ByteArray, width: Int, height: Int, rowStride: Int = width): String? {
        require(rowStride >= width && luminance.size >= (height - 1) * rowStride + width) { "frame smaller than $width × $height" }
        val source = PlanarYUVLuminanceSource(luminance, rowStride, height, 0, 0, width, height, false)
        return try {
            reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (_: ReaderException) {
            null
        } finally {
            reader.reset()
        }
    }
}
