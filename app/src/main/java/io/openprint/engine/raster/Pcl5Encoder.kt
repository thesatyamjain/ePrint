package io.openprint.engine.raster

import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.PageOrientation
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PrintJobOptions
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Clean-room HP PCL 5e monochrome raster encoder with Mode 2 TIFF PackBits compression
 * (`ESC *b2M`) for fast transmission over Raw TCP 9100 and USB OTG.
 */
object Pcl5Encoder {

    const val PCL_DEFAULT_DPI = 300

    private fun pclPaperCode(paperSize: PaperSize): Int = when (paperSize) {
        PaperSize.LETTER -> 2
        PaperSize.LEGAL -> 3
        PaperSize.A5 -> 25
        PaperSize.A4,
        // PCL 5e defines no standard page-size codes for 4x6, 5x7, or disc media; fall back to A4 (26).
        PaperSize.PHOTO_4X6,
        PaperSize.PHOTO_5X7,
        PaperSize.CD_DVD -> 26
    }

    fun writeJobHeader(out: OutputStream, options: PrintJobOptions) {
        val duplexCode = when (options.duplexMode) {
            DuplexMode.SIMPLEX -> 0
            DuplexMode.LONG_EDGE -> 1
            DuplexMode.SHORT_EDGE -> 2
        }
        val sb = StringBuilder()
        sb.append("\u001BE") // Printer reset
        sb.append("\u001B&l").append(pclPaperCode(options.paperSize)).append('A')
        sb.append("\u001B&l").append(options.copies.coerceIn(1, 99)).append('X')
        sb.append("\u001B&l").append(duplexCode).append('S')
        val orientationCode = if (options.orientation == PageOrientation.LANDSCAPE) 1 else 0
        sb.append("\u001B&l").append(orientationCode).append('O') // Logical page orientation (0=portrait, 1=landscape)
        sb.append("\u001B*t").append(PCL_DEFAULT_DPI).append('R')
        out.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
    }

    fun writePageRaster(
        out: OutputStream,
        width: Int,
        height: Int,
        argbPixels: IntArray
    ) {
        require(width > 0 && height > 0) { "Dimensions must be positive" }
        require(argbPixels.size >= width * height) { "Pixel buffer smaller than width*height" }

        val widthBytes = (width + 7) / 8
        val mono = RasterDither.floydSteinberg1Bit(width, height, argbPixels)

        // Start raster graphics at (0, 0) and enable Mode 2 TIFF PackBits compression
        out.write("\u001B*p0x0Y\u001B*r1A\u001B*b2M".toByteArray(StandardCharsets.US_ASCII))

        val rowBytes = ByteArray(widthBytes)
        val compressed = ByteArrayOutputStream(widthBytes + 16)
        for (y in 0 until height) {
            rowBytes.fill(0)
            val rowBase = y * width
            for (x in 0 until width) {
                if (mono[rowBase + x]) {
                    rowBytes[x ushr 3] = (rowBytes[x ushr 3].toInt() or (0x80 ushr (x and 7))).toByte()
                }
            }
            compressed.reset()
            packBits(rowBytes, compressed)
            out.write("\u001B*b${compressed.size()}W".toByteArray(StandardCharsets.US_ASCII))
            compressed.writeTo(out)
        }

        // End raster graphics + form feed
        out.write("\u001B*rB\u000C".toByteArray(StandardCharsets.US_ASCII))
    }

    internal fun packBits(input: ByteArray, out: ByteArrayOutputStream) {
        var i = 0
        val n = input.size
        while (i < n) {
            var run = 1
            while (i + run < n && run < 128 && input[i + run] == input[i]) {
                run++
            }
            if (run >= 2) {
                out.write((257 - run) and 0xFF)
                out.write(input[i].toInt() and 0xFF)
                i += run
            } else {
                val litStart = i
                i++
                while (i < n && (i - litStart) < 128) {
                    if (i + 1 < n && input[i] == input[i + 1]) break
                    i++
                }
                val litLen = i - litStart
                out.write((litLen - 1) and 0x7F)
                out.write(input, litStart, litLen)
            }
        }
    }

    fun writeJobEnd(out: OutputStream) {
        out.write("\u001BE".toByteArray(StandardCharsets.US_ASCII))
    }
}
