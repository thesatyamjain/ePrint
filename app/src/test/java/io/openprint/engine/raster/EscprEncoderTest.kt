package io.openprint.engine.raster

import io.openprint.engine.PrintCoordinator
import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.MediaType
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PaperSource
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrintQuality
import io.openprint.engine.model.PrinterCapabilities
import io.openprint.engine.model.PrinterTransport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class EscprEncoderTest {

    @Test
    fun emitsValidEjlRemoteEscprRasterJobAndDsndBands() {
        val w = 4
        val h = 2
        val argb = IntArray(w * h) { 0xFF224466.toInt() }
        val opts = PrintJobOptions(
            jobName = "PhotoPrint",
            copies = 2,
            paperSize = PaperSize.PHOTO_4X6,
            colorMode = ColorMode.COLOR,
            dpi = EscprEncoder.ESCPR_BASE_DPI
        )

        val compressedWire = encodeFullJob(w, h, argb, opts, compress = true)
        assertEquals(0x00, compressedWire[0].toInt())
        assertEquals(0x00, compressedWire[1].toInt())
        assertEquals(0x00, compressedWire[2].toInt())
        assertEquals(0x1B, compressedWire[3].toInt() and 0xFF)
        assertEquals(0x01, compressedWire[4].toInt() and 0xFF)
        val latin = String(compressedWire, StandardCharsets.ISO_8859_1)
        assertTrue(latin.contains("@EJL 1284.4"))
        assertTrue(latin.contains("REMOTE1"))
        assertTrue(latin.contains("ESCPR"))
        assertTrue(latin.contains("setq"))
        assertTrue(latin.contains("seti"))
        assertTrue(latin.contains("seto"))
        assertTrue(latin.contains("setn"))
        assertTrue(latin.contains("setc"))
        assertTrue(latin.contains("setj"))
        assertTrue(latin.contains("sttp"))
        assertTrue(latin.contains("dsnd"))
        assertTrue(latin.contains("endp"))
        assertTrue(latin.contains("endj"))

        // Compressed solid 4px RGB row: FD (-3 => repeat 4) + 22 44 66 (4 bytes -> packetLen 11)
        val firstCompIdx = latin.indexOf("\u001Bd")
        assertTrue(firstCompIdx >= 0)
        assertEquals(11, readLeInt(compressedWire, firstCompIdx + 2))
        assertEquals(1, compressedWire[firstCompIdx + 14].toInt() and 0xFF)
        assertEquals(4, readBeShort(compressedWire, firstCompIdx + 15))

        // Uncompressed band header: LE32 length (12 + 7 = 19) at +2, compress=0, BE16 dataLen=12 at +15..+16
        val rawWire = encodeFullJob(w, h, argb, opts, compress = false)
        val rawLatin = String(rawWire, StandardCharsets.ISO_8859_1)
        val firstRawIdx = rawLatin.indexOf("\u001Bd")
        assertTrue(firstRawIdx >= 0)
        assertEquals(19, readLeInt(rawWire, firstRawIdx + 2))
        assertEquals(0, rawWire[firstRawIdx + 14].toInt() and 0xFF)
        assertEquals(12, readBeShort(rawWire, firstRawIdx + 15))
    }

    @Test
    fun mapsPaperSizesQualityColorDuplexAndGridDpiPerLibescprlib() {
        val expectedMediaIds = mapOf(
            PaperSize.A4 to 0,
            PaperSize.LETTER to 1,
            PaperSize.LEGAL to 2,
            PaperSize.A5 to 3,
            PaperSize.PHOTO_4X6 to 10,
            PaperSize.PHOTO_5X7 to 28
        )
        for ((paper, expectedId) in expectedMediaIds) {
            val header = headerBytes(PrintJobOptions(paperSize = paper, dpi = 360))
            val setc = findEscprCommand(header, "setc")
            assertEquals("Unexpected setc length for $paper", 11, setc.size)
            assertEquals("Wrong Epson mediaSizeId for $paper", expectedId, setc[10].toInt() and 0xFF)
        }

        val qualityMap = mapOf(PrintQuality.DRAFT to 0, PrintQuality.NORMAL to 1, PrintQuality.HIGH to 2)
        for ((q, expectedQ) in qualityMap) {
            val header = headerBytes(PrintJobOptions(quality = q, colorMode = ColorMode.MONOCHROME))
            val setq = findEscprCommand(header, "setq")
            assertEquals(19, setq.size)
            assertEquals(0, setq[10].toInt() and 0xFF) // Plain paper
            assertEquals(expectedQ, setq[11].toInt() and 0xFF)
            assertEquals(1, setq[12].toInt() and 0xFF) // Monochrome
            assertEquals(0, setq[16].toInt() and 0xFF) // cmdType = 0 (RGB24 3 bpp, no palette)
            assertEquals(0, readBeShort(setq, 17))    // paletteSize = 0
        }

        val duplexCases = listOf(
            DuplexMode.SIMPLEX to 0,
            DuplexMode.LONG_EDGE to 2,
            DuplexMode.SHORT_EDGE to 1
        )
        for ((mode, expectedFlag) in duplexCases) {
            val baos = ByteArrayOutputStream()
            val opts = PrintJobOptions(duplexMode = mode, dpi = 600, copies = 3)
            EscprEncoder.writeJobHeader(baos, 100, 200, opts)
            EscprEncoder.writePageEnd(baos, hasMorePages = true)
            EscprEncoder.writeJobEnd(baos, duplexEnabled = mode != DuplexMode.SIMPLEX)
            val wire = baos.toByteArray()
            val latin = String(wire, StandardCharsets.ISO_8859_1)

            val hasDp = latin.contains("DP\u0002\u0000\u0000\u0002")
            val hasLd = latin.contains("LD\u0000\u0000JE")
            if (mode == DuplexMode.SIMPLEX) {
                assertFalse(hasDp)
                assertFalse(hasLd)
            } else {
                assertTrue(hasDp)
                assertTrue(hasLd)
            }

            val seti = findEscprCommand(wire, "seti")
            assertEquals(20, seti.size)
            assertEquals(expectedFlag, seti[19].toInt() and 0xFF)

            val seto = findEscprCommand(wire, "seto")
            assertEquals(3, readBeShort(seto, 10))
            assertEquals(0, seto[12].toInt() and 0xFF)

            val setj = findEscprCommand(wire, "setj")
            assertEquals(32, setj.size)
            assertEquals(100, readBeInt(setj, 10))
            assertEquals(200, readBeInt(setj, 14))
            assertEquals(100, readBeInt(setj, 22))
            assertEquals(200, readBeInt(setj, 26))
            assertEquals(3, setj[30].toInt() and 0xFF) // 600 DPI -> 3

            val endp = findEscprCommand(wire, "endp")
            assertEquals(1, endp[10].toInt() and 0xFF)
        }
    }

    @Test
    fun monochromeAndAlphaCompositeRoundTripThroughDsndDecoder() {
        val w = 160
        val h = 3
        val argb = IntArray(w * h)
        for (x in 0 until w) {
            // Row 0: long solid run > 128 + trailing literal tail
            argb[x] = if (x < 145) 0xFF336699.toInt() else ((0xFF shl 24) or ((x * 7 and 0xFF) shl 16) or 0x1122)
            // Row 1: alternating incompressible RGB pairs
            argb[w + x] = (0xFF shl 24) or ((x * 13 and 0xFF) shl 16) or ((x * 29 and 0xFF) shl 8) or (x * 41 and 0xFF)
            // Row 2: transparent and semi-transparent pixels over white paper
            argb[2 * w + x] = when {
                x < 40 -> 0x00000000 // transparent -> white (255,255,255)
                x < 80 -> 0x80000000.toInt() // ~50% black over white -> gray (127,127,127)
                else -> 0xFF102030.toInt()
            }
        }

        val colorStream = ByteArrayOutputStream()
        EscprEncoder.writePageRasterData(colorStream, w, h, argb, isColor = true, compress = true)
        val colorDecoded = decodeDsndImage(colorStream.toByteArray(), w, h)
        // Row 0 pixel 0 & pixel 149
        assertEquals(0x33, colorDecoded[0][0].toInt() and 0xFF)
        assertEquals(0x66, colorDecoded[0][1].toInt() and 0xFF)
        assertEquals(0x99, colorDecoded[0][2].toInt() and 0xFF)
        assertEquals((149 * 7) and 0xFF, colorDecoded[0][149 * 3].toInt() and 0xFF)
        // Row 1 literal fallback lossless match
        for (x in 0 until w) {
            assertEquals((x * 13) and 0xFF, colorDecoded[1][x * 3].toInt() and 0xFF)
            assertEquals((x * 29) and 0xFF, colorDecoded[1][x * 3 + 1].toInt() and 0xFF)
            assertEquals((x * 41) and 0xFF, colorDecoded[1][x * 3 + 2].toInt() and 0xFF)
        }
        // Row 2 transparent -> white; half black -> ~127
        assertArrayEquals(byteArrayOf(255.toByte(), 255.toByte(), 255.toByte()), colorDecoded[2].copyOfRange(0, 3))
        val semi = colorDecoded[2][40 * 3].toInt() and 0xFF
        assertTrue("Expected ~127 gray after alpha composite, got $semi", semi in 126..128)

        // Monochrome emits 3-bpp grayscale (Y, Y, Y) pixels matching cmdType=0
        val monoStream = ByteArrayOutputStream()
        EscprEncoder.writePageRasterData(monoStream, w, h, argb, isColor = false, compress = true)
        val monoDecoded = decodeDsndImage(monoStream.toByteArray(), w, h)
        assertEquals(monoDecoded[2][0], monoDecoded[2][1])
        assertEquals(monoDecoded[2][1], monoDecoded[2][2])
        assertEquals(255, monoDecoded[2][0].toInt() and 0xFF)
        val expectedLuma = ((299 * 0x10 + 587 * 0x20 + 114 * 0x30 + 500) / 1000)
        assertEquals(expectedLuma, monoDecoded[2][80 * 3].toInt() and 0xFF)
        assertEquals(expectedLuma, monoDecoded[2][80 * 3 + 1].toInt() and 0xFF)
        assertEquals(expectedLuma, monoDecoded[2][80 * 3 + 2].toInt() and 0xFF)
    }

    @Test
    fun splitsLargeWidthRowsAcross16BitDsndBandsWithoutTruncation() {
        val w = 25_000 // 75,000 raw bytes > 65,535 single-band limit
        val h = 1
        val argb = IntArray(w) { x ->
            // Incompressible distinct pixels so RLE falls back to raw and forces horizontal x-band splitting
            (0xFF shl 24) or ((x and 0xFF) shl 16) or (((x ushr 8) and 0xFF) shl 8) or ((x * 37) and 0xFF)
        }
        val baos = ByteArrayOutputStream()
        EscprEncoder.writePageRasterData(baos, w, h, argb, isColor = true, compress = true)
        val decoded = decodeDsndImage(baos.toByteArray(), w, h)

        for (x in listOf(0, 21_844, 21_845, 24_999)) {
            assertEquals(x and 0xFF, decoded[0][x * 3].toInt() and 0xFF)
            assertEquals((x ushr 8) and 0xFF, decoded[0][x * 3 + 1].toInt() and 0xFF)
            assertEquals((x * 37) and 0xFF, decoded[0][x * 3 + 2].toInt() and 0xFF)
        }

        assertThrows(IllegalArgumentException::class.java) {
            EscprEncoder.writeRasterBand(ByteArrayOutputStream(), 0, 0, ByteArray(70_000))
        }
        assertThrows(IllegalArgumentException::class.java) {
            EscprEncoder.writePageRasterData(ByteArrayOutputStream(), 4, 2, IntArray(7), isColor = true)
        }
    }

    @Test
    fun encodesMediaTypePaperSourceBorderlessDiscAndRemoteMaintenanceCommands() {
        val trayCases = listOf(
            PaperSource.AUTO to Pair(0x01, 0xFF),
            PaperSource.FRONT_CASSETTE to Pair(0x01, 0x01),
            PaperSource.REAR_FEED to Pair(0x01, 0x00),
            PaperSource.CD_TRAY to Pair(0x02, 0x01)
        )
        for ((tray, expectedPair) in trayCases) {
            val hdr = headerBytes(PrintJobOptions(paperSource = tray))
            val ppToken = byteArrayOf('P'.code.toByte(), 'P'.code.toByte(), 0x03, 0x00, 0x00, expectedPair.first.toByte(), expectedPair.second.toByte())
            assertTrue("Missing REMOTE1 PP bytes for $tray", indexOfBytes(hdr, ppToken) >= 0)
        }

        val mediaCases = mapOf(
            MediaType.PLAIN to 0,
            MediaType.GLOSSY_PHOTO to 11,
            MediaType.MATTE_PHOTO to 5,
            MediaType.CD_DVD to 91
        )
        for ((mediaType, expectedId) in mediaCases) {
            val setq = findEscprCommand(headerBytes(PrintJobOptions(mediaType = mediaType)), "setq")
            assertEquals("Wrong setq mediaType byte for $mediaType", expectedId, setq[10].toInt() and 0xFF)
        }

        val discHeader = headerBytes(
            PrintJobOptions(
                paperSize = PaperSize.CD_DVD,
                mediaType = MediaType.CD_DVD,
                paperSource = PaperSource.CD_TRAY,
                borderless = true
            )
        )
        val setcDisc = findEscprCommand(discHeader, "setc")
        assertEquals(88, setcDisc[10].toInt() and 0xFF)
        val setjBorderless = findEscprCommand(discHeader, "setj")
        assertEquals(1, setjBorderless[31].toInt() and 0xFF)

        val ncCmd = EscprEncoder.buildHardwareNozzleCheckCommand()
        assertTrue(indexOfBytes(ncCmd, "REMOTE1".toByteArray(StandardCharsets.US_ASCII)) >= 0)
        assertTrue(indexOfBytes(ncCmd, byteArrayOf('N'.code.toByte(), 'C'.code.toByte(), 0x02, 0x00, 0x00, 0x00)) >= 0)
        assertTrue(indexOfBytes(ncCmd, byteArrayOf('J'.code.toByte(), 'E'.code.toByte(), 0x01, 0x00, 0x00)) >= 0)

        val chCmd = EscprEncoder.buildHardwareHeadCleanCommand()
        assertTrue(indexOfBytes(chCmd, "REMOTE1".toByteArray(StandardCharsets.US_ASCII)) >= 0)
        assertTrue(indexOfBytes(chCmd, byteArrayOf('C'.code.toByte(), 'H'.code.toByte(), 0x02, 0x00, 0x00, 0x00)) >= 0)
        assertTrue(indexOfBytes(chCmd, byteArrayOf('J'.code.toByte(), 'E'.code.toByte(), 0x01, 0x00, 0x00)) >= 0)

        val powerCleanCmd = EscprEncoder.buildHardwarePowerCleanCommand()
        val chToken = byteArrayOf('C'.code.toByte(), 'H'.code.toByte(), 0x02, 0x00, 0x00, 0x00)
        val firstChIdx = indexOfBytes(powerCleanCmd, chToken)
        assertTrue(firstChIdx >= 0)
        val secondChIdx = indexOfBytes(powerCleanCmd.copyOfRange(firstChIdx + chToken.size, powerCleanCmd.size), chToken)
        assertTrue("Expected two sequential CH cycles in power clean command", secondChIdx >= 0)
        assertEquals(chCmd.size * 2, powerCleanCmd.size)
    }

    @Test
    fun encodesSignedBrightnessContrastSaturationInSetq() {
        val positiveSetq = findEscprCommand(
            headerBytes(PrintJobOptions(brightness = 25, contrast = 50, saturation = 12)),
            "setq"
        )
        assertEquals(25, positiveSetq[13].toInt())
        assertEquals(50, positiveSetq[14].toInt())
        assertEquals(12, positiveSetq[15].toInt())

        val negativeSetq = findEscprCommand(
            headerBytes(PrintJobOptions(brightness = -30, contrast = -50, saturation = -1)),
            "setq"
        )
        assertEquals(-30, negativeSetq[13].toInt())
        assertEquals((-30).toByte(), negativeSetq[13])
        assertEquals(-50, negativeSetq[14].toInt())
        assertEquals((-50).toByte(), negativeSetq[14])
        assertEquals(-1, negativeSetq[15].toInt())
        assertEquals(0xFF, negativeSetq[15].toInt() and 0xFF)

        val clampedSetq = findEscprCommand(
            headerBytes(PrintJobOptions(brightness = 99, contrast = -120, saturation = 65)),
            "setq"
        )
        assertEquals(50, clampedSetq[13].toInt())
        assertEquals(-50, clampedSetq[14].toInt())
        assertEquals(50, clampedSetq[15].toInt())
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun encodeFullJob(
        w: Int,
        h: Int,
        argb: IntArray,
        opts: PrintJobOptions,
        compress: Boolean
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        EscprEncoder.writeJobHeader(baos, w, h, opts)
        EscprEncoder.writePageStart(baos)
        EscprEncoder.writePageRasterData(baos, w, h, argb, isColor = true, compress = compress)
        EscprEncoder.writePageEnd(baos, hasMorePages = false)
        EscprEncoder.writeJobEnd(baos)
        return baos.toByteArray()
    }

    @Test
    fun skipsBlankWhiteRowsAndTrimsHorizontalMarginsInDsnd() {
        val w = 20
        val h = 4
        val argb = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        // Only row 2 has printed pixels at x = 6..11
        for (x in 6..11) {
            argb[2 * w + x] = 0xFF102030.toInt()
        }

        val out = ByteArrayOutputStream()
        EscprEncoder.writePageRasterData(out, w, h, argb, isColor = true, compress = false)
        val wire = out.toByteArray()

        // Exactly 1 dsnd packet at x=6, y=2, 6 pixels (18 bytes)
        assertEquals(17 + 18, wire.size)
        assertEquals(6, readBeShort(wire, 10))
        assertEquals(2, readBeShort(wire, 12))
        assertEquals(18, readBeShort(wire, 15))

        val decoded = decodeDsndImage(wire, w, h)
        assertEquals(0x10, decoded[2][6 * 3].toInt() and 0xFF)
        assertEquals(0x20, decoded[2][6 * 3 + 1].toInt() and 0xFF)
        assertEquals(0x30, decoded[2][6 * 3 + 2].toInt() and 0xFF)
        assertEquals(255, decoded[0][0].toInt() and 0xFF)

        // All-white page emits a single 1-pixel white fallback dsnd at (0, 0)
        val blankOut = ByteArrayOutputStream()
        EscprEncoder.writePageRasterData(blankOut, 8, 4, IntArray(32) { 0xFFFFFFFF.toInt() }, isColor = true, compress = false)
        val blankWire = blankOut.toByteArray()
        assertEquals(17 + 3, blankWire.size)
        assertEquals(0, readBeShort(blankWire, 10))
        assertEquals(0, readBeShort(blankWire, 12))
        assertEquals(3, readBeShort(blankWire, 15))
    }

    @Test
    fun prefersNative360DpiForEpsonPwgRaster() {
        val epsonCaps = PrinterCapabilities(
            makeAndModel = "EPSON L3250 Series",
            pwgRasterResolutionsSupported = listOf(300, 360, 720)
        )
        val otherCaps = PrinterCapabilities(
            makeAndModel = "HP LaserJet Pro",
            pwgRasterResolutionsSupported = listOf(300, 360, 600)
        )
        assertEquals(360, epsonCaps.resolvePwgDpi(300))
        assertEquals(300, otherCaps.resolvePwgDpi(300))
    }

    @Test
    fun resolvesRawPort9100WhenFallingBackFromIppPorts() {
        val ippPrinter = DiscoveredPrinter("id1", "EPSON L6170", "192.168.1.34", 631, transport = PrinterTransport.IPP)
        val ippsPrinter = DiscoveredPrinter("id2", "EPSON L6170", "192.168.1.34", 443, transport = PrinterTransport.IPPS)
        val customRaw = DiscoveredPrinter("id3", "PrintServer", "192.168.1.50", 9101, transport = PrinterTransport.RAW_ESCPR)
        assertEquals(9100, PrintCoordinator.resolveRawPort(ippPrinter))
        assertEquals(9100, PrintCoordinator.resolveRawPort(ippsPrinter))
        assertEquals(9101, PrintCoordinator.resolveRawPort(customRaw))
    }

    private fun headerBytes(opts: PrintJobOptions): ByteArray =
        ByteArrayOutputStream().apply {
            EscprEncoder.writeJobHeader(this, 2976, 4209, opts)
        }.toByteArray()

    private fun findEscprCommand(wire: ByteArray, cmdName: String): ByteArray {
        val target = cmdName.toByteArray(StandardCharsets.US_ASCII)
        for (i in 0..wire.size - 10) {
            if (wire[i] == 0x1B.toByte() &&
                wire[i + 6] == target[0] &&
                wire[i + 7] == target[1] &&
                wire[i + 8] == target[2] &&
                wire[i + 9] == target[3]
            ) {
                val payloadLen = readLeInt(wire, i + 2)
                return wire.copyOfRange(i, i + 10 + payloadLen)
            }
        }
        error("ESCPR command '$cmdName' not found")
    }

    private fun decodeDsndImage(wire: ByteArray, width: Int, height: Int): Array<ByteArray> {
        val rows = Array(height) { ByteArray(width * 3) { 0xFF.toByte() } }
        var pos = 0
        while (pos < wire.size) {
            assertEquals(0x1B, wire[pos].toInt() and 0xFF)
            assertEquals('d'.code, wire[pos + 1].toInt() and 0xFF)
            val pktLen = readLeInt(wire, pos + 2)
            assertEquals("dsnd", String(wire, pos + 6, 4, StandardCharsets.US_ASCII))
            val xStart = readBeShort(wire, pos + 10)
            val y = readBeShort(wire, pos + 12)
            val compress = wire[pos + 14].toInt() and 0xFF
            val dataLen = readBeShort(wire, pos + 15)
            assertEquals(dataLen + 7, pktLen)
            assertTrue("Unexpected y=$y", y in 0 until height)

            var cur = pos + 17
            val end = cur + dataLen
            var px = xStart
            if (compress == 0) {
                assertTrue("Raw dsnd overflow at y=$y x=$xStart len=$dataLen", xStart * 3 + dataLen <= width * 3)
                System.arraycopy(wire, cur, rows[y], xStart * 3, dataLen)
            } else {
                assertEquals(1, compress)
                while (cur < end) {
                    val ctrl = wire[cur++].toInt() // signed byte
                    assertTrue("Invalid RLE control byte 0x80", ctrl != -128)
                    if (ctrl < 0) {
                        val repeat = 1 - ctrl
                        val r = wire[cur++]
                        val g = wire[cur++]
                        val b = wire[cur++]
                        repeat(repeat) {
                            val dst = px * 3
                            rows[y][dst] = r
                            rows[y][dst + 1] = g
                            rows[y][dst + 2] = b
                            px++
                        }
                    } else {
                        val lit = ctrl + 1
                        val byteLen = lit * 3
                        System.arraycopy(wire, cur, rows[y], px * 3, byteLen)
                        cur += byteLen
                        px += lit
                    }
                }
                assertEquals(end, cur)
            }
            pos = end
        }
        return rows
    }

    private fun readLeInt(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun readBeShort(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private fun readBeInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)
}
