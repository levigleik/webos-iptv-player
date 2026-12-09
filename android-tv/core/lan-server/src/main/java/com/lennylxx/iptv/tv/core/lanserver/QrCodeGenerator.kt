package com.lennylxx.iptv.tv.core.lanserver

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

data class QrMatrix(
    val size: Int,
    val modules: BooleanArray,
) {
    fun isDark(x: Int, y: Int): Boolean = modules[y * size + x]
}

object QrCodeGenerator {
    fun encodeMatrix(content: String, sizePx: Int = 256): QrMatrix {
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = bitMatrix.width
        val h = bitMatrix.height
        val arr = BooleanArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                arr[y * w + x] = bitMatrix.get(x, y)
            }
        }
        return QrMatrix(size = w, modules = arr)
    }

    fun generateBitmap(content: String, sizePx: Int = 360): Bitmap {
        val matrix = encodeMatrix(content, sizePx)
        val pixels = IntArray(matrix.size * matrix.size) { idx ->
            if (matrix.modules[idx]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(matrix.size, matrix.size, Bitmap.Config.RGB_565).apply {
            setPixels(pixels, 0, matrix.size, 0, 0, matrix.size, matrix.size)
        }
    }
}
