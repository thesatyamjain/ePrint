package io.openprint.engine.raster

import java.io.OutputStream

/**
 * Clean-room ESC/POS thermal receipt raster encoder (`ESC @`, `GS v 0`, `ESC d`, `GS V`).
 * Converts ARGB8888 pixels into 1-bit monochrome thermal dots using Floyd-Steinberg dithering.
 */
object EscposEncoder {

    const val WIDTH_58MM_PX = 384
    const val WIDTH_80MM_PX = 576
    const val THERMAL_DPI = 203

    fun writeInit(out: OutputStream) {
        out.write(byteArrayOf(0x1B, '@'.code.toByte()))
    }

    /**
     * Encodes one ARGB8888 bitmap into an ESC/POS `GS v 0` raster bit-image block.
     * Width is padded to a multiple of 8 pixels.
     */
    fun writeRasterImage(
        out: OutputStream,
        width: Int,
        height: Int,
        argbPixels: IntArray
    ) {
        require(width > 0 && height > 0) { "Dimensions must be positive" }
        val widthBytes = (width + 7) / 8
        require(widthBytes <= 0xFFFF) { "Width in bytes exceeds 16-bit GS v 0 bound: $widthBytes" }
        require(height <= 0xFFFF) { "Height exceeds 16-bit GS v 0 bound: $height" }
        require(argbPixels.size >= width * height) { "Pixel buffer smaller than width*height" }

        val mono = RasterDither.floydSteinberg1Bit(width, height, argbPixels)

        // GS v 0 m xL xH yL yH d1...dk (m = 0 normal)
        out.write(
            byteArrayOf(
                0x1D,
                'v'.code.toByte(),
                '0'.code.toByte(),
                0x00,
                (widthBytes and 0xFF).toByte(),
                ((widthBytes ushr 8) and 0xFF).toByte(),
                (height and 0xFF).toByte(),
                ((height ushr 8) and 0xFF).toByte()
            )
        )

        val rowBytes = ByteArray(widthBytes)
        for (y in 0 until height) {
            rowBytes.fill(0)
            val rowBase = y * width
            for (x in 0 until width) {
                if (mono[rowBase + x]) {
                    rowBytes[x ushr 3] = (rowBytes[x ushr 3].toInt() or (0x80 ushr (x and 7))).toByte()
                }
            }
            out.write(rowBytes)
        }
    }

    fun writeFeedAndCut(out: OutputStream, feedLines: Int = 4) {
        // ESC d <n> (feed n lines)
        out.write(byteArrayOf(0x1B, 'd'.code.toByte(), feedLines.coerceIn(0, 20).toByte()))
        // GS V 66 0 (feed and partial cut; ignored harmlessly by cutter-less printers)
        out.write(byteArrayOf(0x1D, 'V'.code.toByte(), 66, 0))
    }
}

internal object RasterDither {
    /**
     * Converts ARGB8888 pixels to a 1-bit black-dot boolean array (true = ink/heat dot)
     * using Floyd-Steinberg error diffusion. Transparent pixels are treated as white.
     */
    fun floydSteinberg1Bit(width: Int, height: Int, argbPixels: IntArray): BooleanArray {
        val lum = FloatArray(width * height)
        for (i in 0 until width * height) {
            val c = argbPixels[i]
            val a = (c ushr 24) and 0xFF
            if (a < 16) {
                lum[i] = 255f
            } else {
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val gray = 0.299f * r + 0.587f * g + 0.114f * b
                lum[i] = if (a == 255) gray else (gray * a + 255f * (255 - a)) / 255f
            }
        }

        val out = BooleanArray(width * height)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                val oldVal = lum[idx]
                val isBlack = oldVal < 128f
                out[idx] = isBlack
                val newVal = if (isBlack) 0f else 255f
                val err = oldVal - newVal
                if (x + 1 < width) lum[idx + 1] += err * (7f / 16f)
                if (y + 1 < height) {
                    val nextRow = row + width
                    if (x > 0) lum[nextRow + x - 1] += err * (3f / 16f)
                    lum[nextRow + x] += err * (5f / 16f)
                    if (x + 1 < width) lum[nextRow + x + 1] += err * (1f / 16f)
                }
            }
        }
        return out
    }
}
