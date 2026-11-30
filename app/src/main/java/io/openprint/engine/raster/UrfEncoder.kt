package io.openprint.engine.raster

import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.PrintJobOptions
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Clean-room Apple Raster (`image/urf`, `UNIRAST`) encoder for AirPrint-only printers.
 * Format: "UNIRAST\0" (8 bytes) + uint32be pageCount + per-page 32-byte header + PackBits scanlines.
 */
object UrfEncoder {

    private val MAGIC = "UNIRAST\u0000".toByteArray(StandardCharsets.US_ASCII)

    fun writeStreamHeader(out: OutputStream, pageCount: Int) {
        require(pageCount >= 1) { "pageCount must be >= 1" }
        out.write(MAGIC)
        val dos = DataOutputStream(out)
        dos.writeInt(pageCount)
    }

    fun writePage(
        out: OutputStream,
        width: Int,
        height: Int,
        argbPixels: IntArray,
        options: PrintJobOptions
    ) {
        require(width > 0 && height > 0) { "Invalid page dimensions: ${width}x$height" }
        require(options.dpi > 0) { "Invalid DPI: ${options.dpi}" }
        val isColor = options.colorMode == ColorMode.COLOR
        val bpp = if (isColor) 24 else 8
        val bytesPerPixel = if (isColor) 3 else 1
        require(argbPixels.size.toLong() >= width.toLong() * height.toLong()) { "Pixel buffer too small" }

        // 32-byte big-endian URF page header
        val dos = DataOutputStream(out)
        dos.writeByte(bpp) // bitsPerPixel (24 = RGB24, 8 = Gray8)
        dos.writeByte(if (isColor) 1 else 0) // colorSpace (1 = sRGB, 0 = Gray)
        dos.writeByte(
            when (options.duplexMode) {
                DuplexMode.SIMPLEX -> 1
                DuplexMode.SHORT_EDGE -> 2
                DuplexMode.LONG_EDGE -> 3
            }
        )
        dos.writeByte(options.quality.ippEnum.coerceIn(3, 5)) // quality: 3=draft, 4=normal, 5=high
        dos.writeInt(0) // mediaType / reserved
        dos.writeInt(0) // unknown / inputSlot
        dos.writeInt(options.dpi) // hwResX
        dos.writeInt(options.dpi) // hwResY
        dos.writeInt(width)
        dos.writeInt(height)
        dos.writeInt(0) // reserved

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

    private fun extractRow(
        argbPixels: IntArray,
        rowOffset: Int,
        width: Int,
        isColor: Boolean,
        dest: ByteArray
    ) {
        if (isColor) {
            var pos = 0
            for (x in 0 until width) {
                val c = argbPixels[rowOffset + x]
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
                dest[pos++] = r.toByte()
                dest[pos++] = g.toByte()
                dest[pos++] = b.toByte()
            }
        } else {
            for (x in 0 until width) {
                val c = argbPixels[rowOffset + x]
                val a = (c ushr 24) and 0xFF
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val gray = (77 * r + 150 * g + 29 * b) ushr 8
                val blended = if (a == 255) gray else (gray * a + 255 * (255 - a)) / 255
                dest[x] = blended.coerceIn(0, 255).toByte()
            }
        }
    }

    private fun writeRepeatedRow(
        out: OutputStream,
        rowBytes: ByteArray,
        repeatCount: Int,
        width: Int,
        bytesPerPixel: Int,
        packScratch: ByteArrayOutputStream
    ) {
        packScratch.reset()
        var px = 0
        while (px < width) {
            val runPx = countPixelRun(rowBytes, px, width, bytesPerPixel)
            if (runPx >= 2) {
                packScratch.write((runPx - 1) and 0x7F)
                val base = px * bytesPerPixel
                for (b in 0 until bytesPerPixel) packScratch.write(rowBytes[base + b].toInt() and 0xFF)
                px += runPx
            } else {
                val litStart = px
                px++
                while (px < width && (px - litStart) < 128) {
                    if (countPixelRun(rowBytes, px, width, bytesPerPixel) >= 2) break
                    px++
                }
                val litCount = px - litStart
                packScratch.write(257 - litCount)
                packScratch.write(rowBytes, litStart * bytesPerPixel, litCount * bytesPerPixel)
            }
        }
        out.write((repeatCount - 1) and 0xFF)
        packScratch.writeTo(out)
    }

    private fun countPixelRun(rowBytes: ByteArray, startPx: Int, width: Int, bpp: Int): Int {
        var count = 1
        val base0 = startPx * bpp
        while (startPx + count < width && count < 128) {
            val baseN = (startPx + count) * bpp
            var same = true
            for (b in 0 until bpp) {
                if (rowBytes[base0 + b] != rowBytes[baseN + b]) {
                    same = false
                    break
                }
            }
            if (!same) break
            count++
        }
        return count
    }
}
