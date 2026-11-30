package io.openprint.engine.raster

import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.PrintJobOptions
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Clean-room PostScript Level 2 raster encoder using `/ASCII85Decode` + `/RunLengthDecode`
 * filters for compact streaming over Raw TCP 9100 and USB OTG.
 */
object PostScriptEncoder {

    const val PS_DEFAULT_DPI = 300

    fun writeJobHeader(out: OutputStream, options: PrintJobOptions, totalPages: Int) {
        val wPt = (options.paperSize.widthMm * 72.0 / 25.4).toInt().coerceAtLeast(72)
        val hPt = (options.paperSize.heightMm * 72.0 / 25.4).toInt().coerceAtLeast(72)
        val sb = StringBuilder()
        sb.append("%!PS-Adobe-3.0\n")
        sb.append("%%Creator: OpenPrint\n")
        sb.append("%%LanguageLevel: 2\n")
        sb.append("%%Pages: ").append(totalPages.coerceAtLeast(1)).append('\n')
        sb.append("%%EndComments\n")
        val duplexDict = when (options.duplexMode) {
            DuplexMode.SIMPLEX -> "/Duplex false"
            DuplexMode.LONG_EDGE -> "/Duplex true /Tumble false"
            DuplexMode.SHORT_EDGE -> "/Duplex true /Tumble true"
        }
        sb.append("<< /PageSize [").append(wPt).append(' ').append(hPt).append("] ").append(duplexDict).append(" >> setpagedevice\n")
        out.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
    }

    fun writePageRaster(
        out: OutputStream,
        pageNumber: Int,
        width: Int,
        height: Int,
        argbPixels: IntArray,
        options: PrintJobOptions
    ) {
        require(width > 0 && height > 0) { "Dimensions must be positive" }
        require(argbPixels.size >= width * height) { "Pixel buffer smaller than width*height" }

        val wPt = options.paperSize.widthMm * 72.0 / 25.4
        val hPt = options.paperSize.heightMm * 72.0 / 25.4
        val isColor = options.colorMode == ColorMode.COLOR

        val header = buildString {
            append("%%Page: ").append(pageNumber).append(' ').append(pageNumber).append('\n')
            append("gsave\n")
            append(String.format(java.util.Locale.US, "%.2f %.2f scale\n", wPt, hPt))
            append(width).append(' ').append(height).append(" 8\n")
            append("[").append(width).append(" 0 0 -").append(height).append(" 0 ").append(height).append("]\n")
            append("currentfile /ASCII85Decode filter /RunLengthDecode filter\n")
            if (isColor) {
                append("false 3 colorimage\n")
            } else {
                append("image\n")
            }
        }
        out.write(header.toByteArray(StandardCharsets.US_ASCII))

        val rleStream = ByteArrayOutputStream(width * 2)
        val rowBuf = ByteArray(if (isColor) width * 3 else width)
        for (y in 0 until height) {
            val rowBase = y * width
            var pos = 0
            for (x in 0 until width) {
                val c = argbPixels[rowBase + x]
                val a = (c ushr 24) and 0xFF
                var r = (c ushr 16) and 0xFF
                var g = (c ushr 8) and 0xFF
                var b = c and 0xFF
                if (a < 255) {
                    val invA = 255 - a
                    r = (r * a + 255 * invA) / 255
                    g = (g * a + 255 * invA) / 255
                    b = (b * a + 255 * invA) / 255
                }
                if (isColor) {
                    rowBuf[pos++] = r.toByte()
                    rowBuf[pos++] = g.toByte()
                    rowBuf[pos++] = b.toByte()
                } else {
                    val lum = ((77 * r + 150 * g + 29 * b) ushr 8).coerceIn(0, 255)
                    rowBuf[pos++] = lum.toByte()
                }
            }
            Pcl5Encoder.packBits(rowBuf, rleStream)
        }
        rleStream.write(128) // RunLengthDecode EOD marker
        writeAscii85(rleStream.toByteArray(), out)
        out.write("\ngrestore\nshowpage\n".toByteArray(StandardCharsets.US_ASCII))
    }

    internal fun writeAscii85(data: ByteArray, out: OutputStream) {
        var i = 0
        val n = data.size
        var col = 0
        val tuple = ByteArray(5)
        while (i < n) {
            val remaining = n - i
            val count = minOf(4, remaining)
            var v = 0L
            for (j in 0 until 4) {
                val b = if (j < count) (data[i + j].toInt() and 0xFF) else 0
                v = (v shl 8) or b.toLong()
            }
            if (count == 4 && v == 0L) {
                out.write('z'.code)
                col++
            } else {
                var rem = v
                for (j in 4 downTo 0) {
                    tuple[j] = ((rem % 85L) + 33L).toInt().toByte()
                    rem /= 85L
                }
                out.write(tuple, 0, count + 1)
                col += count + 1
            }
            if (col >= 76) {
                out.write('\n'.code)
                col = 0
            }
            i += count
        }
        out.write('~'.code)
        out.write('>'.code)
    }

    fun writeJobEnd(out: OutputStream) {
        out.write("%%Trailer\n%%EOF\n".toByteArray(StandardCharsets.US_ASCII))
    }
}
