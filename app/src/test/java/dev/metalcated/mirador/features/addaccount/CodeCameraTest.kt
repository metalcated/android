package dev.metalcated.mirador.features.addaccount

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The QR code in a picture of the camera: read from its light alone, rows padded as a camera's are. */
class CodeCameraTest {
    private val text = "mirador-setup:2:" + "A".repeat(43) + ":49152:192.168.1.20,10.0.0.7"

    /** A dim, unevenly lit [width] by [height] picture with the code of [text] in it, [side] wide, rows [stride] bytes apart. */
    private fun picture(width: Int, height: Int, stride: Int, side: Int): ByteArray {
        val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, side, side)
        val light = ByteArray(stride * height)
        for (y in 0 until height) for (x in 0 until width) {
            val (cx, cy) = x - (width - side) / 2 to y - (height - side) / 2
            val dark = cx in 0 until side && cy in 0 until side && code[cx, cy]
            light[y * stride + x] = ((if (dark) 40 else 170) + 40 * x / width).toByte()
        }
        return light
    }

    @Test fun aCodeInThePictureIsRead() = assertEquals(text, codeIn(picture(1280, 720, 1344, 420), 1344, 1280, 720))

    @Test fun aLastRowWithoutItsPaddingIsRead() {
        val whole = picture(1280, 720, 1344, 420)
        assertEquals(text, codeIn(whole.copyOf(whole.size - 64), 1344, 1280, 720))
    }

    @Test fun aPictureWithoutACodeHasNone() = assertNull(codeIn(ByteArray(640 * 480) { 120 }, 640, 640, 480))
}
