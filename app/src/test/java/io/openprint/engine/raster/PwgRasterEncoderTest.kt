package io.openprint.engine.raster

import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PrintJobOptions
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class PwgRasterEncoderTest {

    @Test
    fun pageHeaderMatchesPwg51024LayoutAndSize() {
        assertArrayEquals(
            byteArrayOf('R'.code.toByte(), 'a'.code.toByte(), 'S'.code.toByte(), '2'.code.toByte()),
            PwgRasterEncoder.SYNC_BYTES
        )

        val header = PwgRasterEncoder.buildPageHeader(
            width = 300,
            height = 400,
            dpi = 300,
            isColor = true,
            duplexMode = DuplexMode.SHORT_EDGE,
            copies = 2,
            mediaName = "iso_a4_210x297mm",
            totalPages = 3
        )
        assertEquals(1796, header.size)
        assertEquals("PwgRaster", String(header, 0, 9, StandardCharsets.US_ASCII))
        assertEquals(1, readBeInt(header, 272)) // Duplex = 1
        assertEquals(300, readBeInt(header, 276)) // HWResolution[0]
        assertEquals(300, readBeInt(header, 280)) // HWResolution[1]
        assertEquals(2, readBeInt(header, 340)) // NumCopies
        assertEquals(72, readBeInt(header, 352)) // PageSize[0] = 1 inch = 72 pt
        assertEquals(96, readBeInt(header, 356)) // PageSize[1] = 400/300 * 72 = 96 pt
        assertEquals(1, readBeInt(header, 368)) // Tumble = 1
        assertEquals(300, readBeInt(header, 372)) // cupsWidth
        assertEquals(400, readBeInt(header, 376)) // cupsHeight
        assertEquals(8, readBeInt(header, 384)) // cupsBitsPerColor
        assertEquals(24, readBeInt(header, 388)) // cupsBitsPerPixel
        assertEquals(900, readBeInt(header, 392)) // cupsBytesPerLine
        assertEquals(0, readBeInt(header, 396)) // cupsColorOrder = CHUNKED
        assertEquals(19, readBeInt(header, 400)) // sRGB color space = 19
        assertEquals(3, readBeInt(header, 420)) // cupsNumColors
        assertEquals(3, readBeInt(header, 452)) // TotalPageCount = 3
        assertEquals(1, readBeInt(header, 456)) // CrossFeedTransform = 1
        assertEquals(1, readBeInt(header, 460)) // FeedTransform = 1
        assertEquals("perceptual", String(header, 1668, 10, StandardCharsets.US_ASCII))
        assertEquals("iso_a4_210x297mm", String(header, 1732, 16, StandardCharsets.US_ASCII))

        val monoHeader = PwgRasterEncoder.buildPageHeader(
            width = 100,
            height = 200,
            dpi = 300,
            isColor = false,
            mediaName = "x".repeat(80),
            totalPages = 0
        )
        assertEquals(8, readBeInt(monoHeader, 388)) // cupsBitsPerPixel
        assertEquals(100, readBeInt(monoHeader, 392)) // cupsBytesPerLine
        assertEquals(18, readBeInt(monoHeader, 400)) // sGray color space = 18
        assertEquals(1, readBeInt(monoHeader, 420)) // cupsNumColors
        assertEquals(0, readBeInt(monoHeader, 452)) // TotalPageCount = 0 (unknown)
        assertEquals(0, monoHeader[1795].toInt()) // NUL terminator preserved for 64-byte string
    }

    @Test
    fun packBitsAndLineRepeatRoundTripColorAndMonoImagesLosslessly() {
        // 150x4 synthetic image: identical lines 0..1, mixed run + literal pixels on line 2, translucent on line 3
        val w = 150
        val h = 4
        val argb = IntArray(w * h)
        for (x in 0 until w) {
            argb[x] = 0xFF112233.toInt()
            argb[w + x] = 0xFF112233.toInt()
            argb[2 * w + x] = if (x in 10..29) 0xFFAA5500.toInt() else ((0xFF shl 24) or ((x * 3 and 0xFF) shl 16) or ((x * 5 and 0xFF) shl 8) or (x and 0xFF))
            argb[3 * w + x] = if (x < 75) 0x00000000 else 0x80000000.toInt() // transparent -> white, 50% black -> gray
        }

        val baos = ByteArrayOutputStream()
        PwgRasterEncoder.writeStreamHeader(baos)
        PwgRasterEncoder.writePage(
            out = baos,
            width = w,
            height = h,
            argbPixels = argb,
            options = PrintJobOptions(colorMode = ColorMode.COLOR, paperSize = PaperSize.A4, dpi = 300),
            totalPages = 1
        )

        val stream = baos.toByteArray()
        assertArrayEquals(PwgRasterEncoder.SYNC_BYTES, stream.copyOfRange(0, 4))

        val decodedRgb = decodePwgRasterPage(stream, offset = 4, width = w, height = h, bpp = 3)
        // Row 0 and 1 identical: #11 #22 #33
        assertEquals(0x11, decodedRgb[0][0].toInt() and 0xFF)
        assertEquals(0x22, decodedRgb[0][1].toInt() and 0xFF)
        assertEquals(0x33, decodedRgb[0][2].toInt() and 0xFF)
        assertArrayEquals(decodedRgb[0], decodedRgb[1])
        // Row 2 pixel x=15 -> AA 55 00; pixel x=40 -> mixed literal exact match
        assertEquals(0xAA, decodedRgb[2][15 * 3].toInt() and 0xFF)
        assertEquals(0x55, decodedRgb[2][15 * 3 + 1].toInt() and 0xFF)
        assertEquals((40 * 3) and 0xFF, decodedRgb[2][40 * 3].toInt() and 0xFF)
        // Row 3 transparent -> white paper background; 50% alpha black -> ~127 gray
        assertEquals(255, decodedRgb[3][0].toInt() and 0xFF)
        assertEquals(255, decodedRgb[3][1].toInt() and 0xFF)
        assertEquals(255, decodedRgb[3][2].toInt() and 0xFF)
        assertTrue((decodedRgb[3][75 * 3].toInt() and 0xFF) in 126..128)

        // Verify Gray8 monochrome round-trip
        val monoOut = ByteArrayOutputStream()
        PwgRasterEncoder.writePage(
            out = monoOut,
            width = w,
            height = h,
            argbPixels = argb,
            options = PrintJobOptions(colorMode = ColorMode.MONOCHROME, paperSize = PaperSize.A4, dpi = 300),
            totalPages = 1
        )
        val decodedGray = decodePwgRasterPage(monoOut.toByteArray(), offset = 0, width = w, height = h, bpp = 1)
        val expectedRow0Luma = (299 * 0x11 + 587 * 0x22 + 114 * 0x33 + 500) / 1000
        assertEquals(expectedRow0Luma, decodedGray[0][0].toInt() and 0xFF)
        assertArrayEquals(decodedGray[0], decodedGray[1])
        assertEquals(255, decodedGray[3][0].toInt() and 0xFF)
    }

    @Test
    fun encodesOver256IdenticalLinesAndPackBitsCornerCasesLosslessly() {
        // 280 px wide row covering: lit=130 (>128 split), run=140 (>128 split), single-pixel tail, A B B C
        val w = 280
        val h = 520 // > 256 identical lines => 256 + 256 + 8 repeat chunks
        val rowPixels = IntArray(w) { x ->
            when {
                x < 130 -> (0xFF shl 24) or (x shl 16) or ((x * 3 and 0xFF) shl 8) or 0x11 // 130 distinct pixels
                x < 270 -> 0xFF4488CC.toInt() // 140 identical pixels
                x == 270 -> 0xFF010203.toInt()
                x in 271..272 -> 0xFFEEDDCC.toInt() // 2-repeat bounded by literals
                else -> (0xFF shl 24) or (x shl 8)
            }
        }
        val argb = IntArray(w * h)
        for (y in 0 until h) {
            System.arraycopy(rowPixels, 0, argb, y * w, w)
        }

        val baos = ByteArrayOutputStream()
        PwgRasterEncoder.writePage(
            out = baos,
            width = w,
            height = h,
            argbPixels = argb,
            options = PrintJobOptions(colorMode = ColorMode.COLOR, dpi = 300)
        )
        val decoded = decodePwgRasterPage(baos.toByteArray(), offset = 0, width = w, height = h, bpp = 3)
        for (y in listOf(0, 255, 256, 511, 512, 519)) {
            assertEquals(0, decoded[y][0].toInt() and 0xFF)
            assertEquals(129, decoded[y][129 * 3].toInt() and 0xFF)
            assertEquals(0x44, decoded[y][269 * 3].toInt() and 0xFF)
            assertEquals(0x01, decoded[y][270 * 3].toInt() and 0xFF)
            assertEquals(0xEE, decoded[y][272 * 3].toInt() and 0xFF)
        }

        // Verify 1-pixel row width and PackBits encoder never emits forbidden 0x80 opcode
        val onePx = ByteArray(3) { it.toByte() }
        assertArrayEquals(byteArrayOf(0x00, 0x00, 0x01, 0x02), PwgRasterEncoder.encodePackBitsRow(onePx, 1, 3))
    }

    @Test
    fun rejectsInvalidDimensionsZeroDpiAndBufferOverflow() {
        assertThrows(IllegalArgumentException::class.java) {
            PwgRasterEncoder.buildPageHeader(width = 0, height = 100)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PwgRasterEncoder.buildPageHeader(width = 100, height = 100, dpi = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PwgRasterEncoder.writePage(
                ByteArrayOutputStream(),
                width = 50_000,
                height = 50_000, // 2.5e9 overflows signed 32-bit Int if multiplied without Long
                argbPixels = IntArray(16),
                options = PrintJobOptions()
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PwgRasterEncoder.encodePackBitsRow(ByteArray(2), width = 1, bytesPerPixel = 3)
        }
    }

    private fun decodePwgRasterPage(
        data: ByteArray,
        offset: Int,
        width: Int,
        height: Int,
        bpp: Int
    ): Array<ByteArray> {
        var pos = offset + PwgRasterEncoder.HEADER_SIZE_BYTES
        val rows = Array(height) { ByteArray(width * bpp) }
        var y = 0
        while (y < height) {
            val lineRepeat = (data[pos++].toInt() and 0xFF) + 1
            val lineBuf = ByteArray(width * bpp)
            var px = 0
            while (px < width) {
                val ctrl = data[pos++].toInt() and 0xFF
                assertTrue("Reserved PackBits opcode 128 must not be emitted", ctrl != 128)
                if (ctrl <= 127) {
                    val count = ctrl + 1
                    repeat(count) {
                        System.arraycopy(data, pos, lineBuf, px * bpp, bpp)
                        px++
                    }
                    pos += bpp
                } else {
                    val literalCount = 257 - ctrl
                    val bytes = literalCount * bpp
                    System.arraycopy(data, pos, lineBuf, px * bpp, bytes)
                    pos += bytes
                    px += literalCount
                }
            }
            repeat(lineRepeat) {
                rows[y++] = lineBuf.copyOf()
            }
        }
        assertEquals(data.size, pos)
        return rows
    }

    private fun readBeInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)
}
