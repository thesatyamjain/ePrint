package io.openprint.engine.raster

import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.PrintJobOptions
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Clean-room PWG Raster v2 (PWG 5102.4) encoder: "RaS2" sync + 1796-byte page header +
 * PackBits-compressed RGB24/Gray8 scanlines. Works cleanly with pure JVM ByteArrays or IntArrays.
 */
object PwgRasterEncoder {

    const val HEADER_SIZE_BYTES = 1796
    // PWG 5102.4 Section 4.1 (CUPS_RASTER_SYNCv2 = 0x52615332 = "RaS2", uppercase 'S')
    val SYNC_BYTES = byteArrayOf('R'.code.toByte(), 'a'.code.toByte(), 'S'.code.toByte(), '2'.code.toByte())

    private const val COLOR_SPACE_SGRAY = 18
    private const val COLOR_SPACE_SRGB = 19

    fun writeStreamHeader(out: OutputStream) {
        out.write(SYNC_BYTES)
    }

    /**
     * Encodes an ARGB_8888 pixel buffer ([argbPixels] of size [width] * [height]) into a single
     * PWG Raster page (1796-byte header + PackBits compressed scanlines).
     */
    fun writePage(
        out: OutputStream,
        width: Int,
        height: Int,
        argbPixels: IntArray,
        options: PrintJobOptions,
        totalPages: Int = 1,
        mediaNameOverride: String? = null
    ) {
        require(width > 0 && height > 0) { "Invalid page dimensions: ${width}x$height" }
        require(options.dpi > 0) { "Invalid DPI: ${options.dpi}" }
        val isColor = options.colorMode == ColorMode.COLOR
        val bytesPerPixel = if (isColor) 3 else 1
        require(width.toLong() * bytesPerPixel <= Int.MAX_VALUE) { "Row byte length overflow: $width" }
        val pixelCount = width.toLong() * height.toLong()
        require(pixelCount <= Int.MAX_VALUE && argbPixels.size.toLong() >= pixelCount) {
            "Pixel buffer too small"
        }

        val header = buildPageHeader(
            width = width,
            height = height,
            dpi = options.dpi,
            isColor = isColor,
            duplexMode = options.duplexMode,
            copies = options.copies,
            mediaName = mediaNameOverride?.takeIf { it.isNotBlank() } ?: options.paperSize.pwgMediaName,
            totalPages = totalPages,
            printQuality = options.quality.ippEnum
        )
        out.write(header)

        var prevRow = ByteArray(width * bytesPerPixel)
        var currRow = ByteArray(width * bytesPerPixel)
        val packScratch = ByteArrayOutputStream(width * bytesPerPixel + (width + 127) / 128 + 16)
        var repeatCount = 0

        for (y in 0 until height) {
            extractRow(argbPixels, y * width, width, isColor, currRow)
            if (y == 0) {
                prevRow = currRow.also { currRow = prevRow }
                repeatCount = 1
            } else if (prevRow.contentEquals(currRow) && repeatCount < 256) {
                repeatCount++
            } else {
                writeRepeatedRow(out, prevRow, repeatCount, width, bytesPerPixel, packScratch)
                prevRow = currRow.also { currRow = prevRow }
                repeatCount = 1
            }
        }
        if (repeatCount > 0) {
            writeRepeatedRow(out, prevRow, repeatCount, width, bytesPerPixel, packScratch)
        }
    }

    fun buildPageHeader(
        width: Int,
        height: Int,
        dpi: Int = 300,
        isColor: Boolean = true,
        duplexMode: DuplexMode = DuplexMode.SIMPLEX,
        copies: Int = 1,
        mediaName: String = "iso_a4_210x297mm",
        totalPages: Int = 1,
        printQuality: Int = 0
    ): ByteArray {
        require(width > 0 && height > 0) { "Invalid header dimensions: ${width}x$height" }
        require(dpi > 0) { "Invalid DPI: $dpi" }
        val bytesPerPixel = if (isColor) 3 else 1
        val bytesPerLine = width.toLong() * bytesPerPixel
        require(bytesPerLine <= Int.MAX_VALUE) { "Row byte length overflow: $bytesPerLine" }

        val buf = ByteArray(HEADER_SIZE_BYTES)
        putFixedAscii(buf, 0, "PwgRaster")

        val duplexFlag = if (duplexMode != DuplexMode.SIMPLEX) 1 else 0
        val tumbleFlag = if (duplexMode == DuplexMode.SHORT_EDGE) 1 else 0
        val pagePtsW = ((width.toDouble() / dpi.toDouble()) * 72.0).toInt().coerceAtLeast(1)
        val pagePtsH = ((height.toDouble() / dpi.toDouble()) * 72.0).toInt().coerceAtLeast(1)

        // Integer fields starting at offset 256 (per CUPS raster v2 / PWG 5102.4 Table 6)
        putBeInt(buf, 272, duplexFlag)               // Duplex
        putBeInt(buf, 276, dpi)                      // HWResolution[0]
        putBeInt(buf, 280, dpi)                      // HWResolution[1]
        putBeInt(buf, 340, copies.coerceIn(1, 999))  // NumCopies
        putBeInt(buf, 352, pagePtsW)                 // PageSize[0] (points)
        putBeInt(buf, 356, pagePtsH)                 // PageSize[1] (points)
        putBeInt(buf, 368, tumbleFlag)               // Tumble
        putBeInt(buf, 372, width)                    // cupsWidth
        putBeInt(buf, 376, height)                   // cupsHeight
        putBeInt(buf, 384, 8)                        // cupsBitsPerColor
        putBeInt(buf, 388, if (isColor) 24 else 8)   // cupsBitsPerPixel
        putBeInt(buf, 392, bytesPerLine.toInt())     // cupsBytesPerLine
        putBeInt(buf, 396, 0)                        // cupsColorOrder = CHUNKED
        putBeInt(buf, 400, if (isColor) COLOR_SPACE_SRGB else COLOR_SPACE_SGRAY)
        putBeInt(buf, 420, if (isColor) 3 else 1)    // cupsNumColors

        // PWG vendor integers at offset 452 (cupsInteger[0..15])
        putBeInt(buf, 452, totalPages.coerceAtLeast(0)) // TotalPageCount (0 = unknown)
        putBeInt(buf, 456, 1)                           // CrossFeedTransform
        putBeInt(buf, 460, 1)                           // FeedTransform
        putBeInt(buf, 480, 0x00FFFFFF)                  // AlternatePrimary (sRGB white / PWG 5102.4)
        if (printQuality in 3..5) {
            putBeInt(buf, 484, printQuality)            // PrintQuality (3=draft, 4=normal, 5=high)
        }

        putFixedAscii(buf, 1668, "perceptual")          // cupsRenderingIntent
        putFixedAscii(buf, 1732, mediaName)             // cupsPageSizeName
        return buf
    }

    internal fun encodePackBitsRow(row: ByteArray, width: Int, bytesPerPixel: Int): ByteArray {
        require(width > 0 && bytesPerPixel > 0) { "Invalid PackBits dimensions: width=$width bpp=$bytesPerPixel" }
        require(row.size.toLong() >= width.toLong() * bytesPerPixel) { "Row buffer too small" }
        val baos = ByteArrayOutputStream(width * bytesPerPixel + (width + 127) / 128 + 16)
        encodePackBitsRowTo(row, width, bytesPerPixel, baos)
        return baos.toByteArray()
    }

    private fun encodePackBitsRowTo(
        row: ByteArray,
        width: Int,
        bytesPerPixel: Int,
        out: ByteArrayOutputStream
    ) {
        out.reset()
        var px = 0
        while (px < width) {
            // Check for a run of >= 2 identical pixels starting at px
            var run = 1
            while (px + run < width && run < 128 && pixelsEqual(row, px, px + run, bytesPerPixel)) {
                run++
            }
            if (run >= 2) {
                out.write(run - 1) // 1..127 -> repeat (run) times
                out.write(row, px * bytesPerPixel, bytesPerPixel)
                px += run
            } else {
                // Collect literal run up to 128 pixels until a run of >= 2 identical pixels begins
                val startPx = px
                var lit = 0
                while (px < width && lit < 128) {
                    if (px + 1 < width && pixelsEqual(row, px, px + 1, bytesPerPixel)) {
                        break
                    }
                    px++
                    lit++
                }
                if (lit == 1) {
                    out.write(0) // Repeat 1 time
                    out.write(row, startPx * bytesPerPixel, bytesPerPixel)
                } else {
                    out.write(257 - lit) // Literal run of 2..128 pixels (255 down to 129)
                    out.write(row, startPx * bytesPerPixel, lit * bytesPerPixel)
                }
            }
        }
    }

    private fun writeRepeatedRow(
        out: OutputStream,
        row: ByteArray,
        repeatCount: Int,
        width: Int,
        bytesPerPixel: Int,
        scratchOut: ByteArrayOutputStream
    ) {
        out.write(repeatCount - 1)
        encodePackBitsRowTo(row, width, bytesPerPixel, scratchOut)
        scratchOut.writeTo(out)
    }

    private fun extractRow(
        argbPixels: IntArray,
        rowStart: Int,
        width: Int,
        isColor: Boolean,
        dest: ByteArray
    ) {
        if (isColor) {
            var di = 0
            for (x in 0 until width) {
                val p = argbPixels[rowStart + x]
                val a = (p ushr 24) and 0xFF
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                // Composite over white paper background
                dest[di++] = blendWhite(r, a).toByte()
                dest[di++] = blendWhite(g, a).toByte()
                dest[di++] = blendWhite(b, a).toByte()
            }
        } else {
            for (x in 0 until width) {
                val p = argbPixels[rowStart + x]
                val a = (p ushr 24) and 0xFF
                val r = blendWhite((p ushr 16) and 0xFF, a)
                val g = blendWhite((p ushr 8) and 0xFF, a)
                val b = blendWhite(p and 0xFF, a)
                val luma = (299 * r + 587 * g + 114 * b + 500) / 1000
                dest[x] = luma.coerceIn(0, 255).toByte()
            }
        }
    }

    private fun blendWhite(channel: Int, alpha: Int): Int =
        if (alpha >= 255) channel else (channel * alpha + 255 * (255 - alpha) + 127) / 255

    private fun pixelsEqual(row: ByteArray, p0: Int, p1: Int, bpp: Int): Boolean {
        val o0 = p0 * bpp
        val o1 = p1 * bpp
        for (i in 0 until bpp) {
            if (row[o0 + i] != row[o1 + i]) return false
        }
        return true
    }

    private fun putFixedAscii(buf: ByteArray, offset: Int, text: String) {
        val bytes = text.toByteArray(StandardCharsets.US_ASCII)
        val n = bytes.size.coerceAtMost(63)
        System.arraycopy(bytes, 0, buf, offset, n)
    }

    private fun putBeInt(buf: ByteArray, offset: Int, v: Int) {
        buf[offset] = ((v ushr 24) and 0xFF).toByte()
        buf[offset + 1] = ((v ushr 16) and 0xFF).toByte()
        buf[offset + 2] = ((v ushr 8) and 0xFF).toByte()
        buf[offset + 3] = (v and 0xFF).toByte()
    }
}
