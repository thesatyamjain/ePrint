package io.openprint.engine.raster

import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.MediaType
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PaperSource
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrintQuality
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Clean-room ESC/P-R Raw TCP/9100 stream encoder matching the binary wire framing observed in
 * Epson libescprlib.so (`FUN_001479d4`, `FUN_0014b750`, `FUN_0014b8d4`, `FUN_0014b940`,
 * `FUN_0014b238`, `FUN_001494fc`, `clsPrvCmdSeti`):
 * 3-byte NUL sync + IEEE-1284.4 EJL header + REMOTE1 + ESCPR + setq/seti/seto/setn/setc/setj
 * + big-endian (x, y, len) dsnd RGB24 scanlines + endp/endj + REMOTE1 JE.
 */
object EscprEncoder {

    const val RAW_PORT = 9100
    const val ESCPR_BASE_DPI = 360
    private const val BYTES_PER_PIXEL_RGB24 = 3
    private const val MAX_BAND_PIXELS = 0xFFFF / BYTES_PER_PIXEL_RGB24 // 21845 px * 3 = 65535 bytes

    // Leading 00 00 00 flushes any active state before \x1B\x01 @EJL 1284.4 so raw printers
    // do not treat the EJL header as plain ASCII text on paper.
    private val EJL_ENTER = byteArrayOf(
        0x00, 0x00, 0x00,
        0x1B, 0x01,
        '@'.code.toByte(), 'E'.code.toByte(), 'J'.code.toByte(), 'L'.code.toByte(), ' '.code.toByte(),
        '1'.code.toByte(), '2'.code.toByte(), '8'.code.toByte(), '4'.code.toByte(), '.'.code.toByte(),
        '4'.code.toByte(), 0x0A,
        '@'.code.toByte(), 'E'.code.toByte(), 'J'.code.toByte(), 'L'.code.toByte(),
        ' '.code.toByte(), ' '.code.toByte(), ' '.code.toByte(), ' '.code.toByte(), ' '.code.toByte(), 0x0A,
        0x1B, '@'.code.toByte()
    )

    private val REMOTE1_ENTER = byteArrayOf(
        0x1B, '('.code.toByte(), 'R'.code.toByte(), 0x08, 0x00, 0x00,
        'R'.code.toByte(), 'E'.code.toByte(), 'M'.code.toByte(), 'O'.code.toByte(),
        'T'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte()
    )

    private val REMOTE_JS = byteArrayOf(
        'J'.code.toByte(), 'S'.code.toByte(), 0x04, 0x00, 0x00, 0x00, 0x00, 0x00
    )

    // DAT_00118fbc: last byte = printJob[0x128] = 0x04 initialized in epsInit
    private val REMOTE_HD = byteArrayOf(
        'H'.code.toByte(), 'D'.code.toByte(), 0x03, 0x00, 0x00, 0x03, 0x04
    )

    // DAT_00118dbe with paperSource=0 (EPS_MPID_NOT_SPEC) -> 0x01, 0xFF (auto/printer tray)
    private val REMOTE_PP = byteArrayOf(
        'P'.code.toByte(), 'P'.code.toByte(), 0x03, 0x00, 0x00, 0x01, 0xFF.toByte()
    )

    // DAT_00118fc3: duplex flag inside REMOTE1 block
    private val REMOTE_DP = byteArrayOf(
        'D'.code.toByte(), 'P'.code.toByte(), 0x02, 0x00, 0x00, 0x02
    )

    // Word placed before JE in FUN_001494fc when duplex != 0
    private val REMOTE_LD = byteArrayOf(
        'L'.code.toByte(), 'D'.code.toByte(), 0x00, 0x00
    )

    private val REMOTE_EXIT = byteArrayOf(0x1B, 0x00, 0x00, 0x00)

    private val ESCPR_ENTER = byteArrayOf(
        0x1B, '('.code.toByte(), 'R'.code.toByte(), 0x06, 0x00, 0x00,
        'E'.code.toByte(), 'S'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte(), 'R'.code.toByte()
    )

    private val START_PAGE = byteArrayOf(
        0x1B, 'p'.code.toByte(), 0x00, 0x00, 0x00, 0x00,
        's'.code.toByte(), 't'.code.toByte(), 't'.code.toByte(), 'p'.code.toByte()
    )

    private val END_JOB_ESCPR = byteArrayOf(
        0x1B, 'j'.code.toByte(), 0x00, 0x00, 0x00, 0x00,
        'e'.code.toByte(), 'n'.code.toByte(), 'd'.code.toByte(), 'j'.code.toByte()
    )

    fun writeJobHeader(
        out: OutputStream,
        widthPx: Int,
        heightPx: Int,
        options: PrintJobOptions
    ) {
        require(widthPx > 0 && heightPx > 0) { "Invalid ESC/P-R page dimensions: ${widthPx}x$heightPx" }
        val copies = options.copies.coerceIn(1, 999)

        out.write(EJL_ENTER)
        out.write(REMOTE1_ENTER)
        out.write(REMOTE_JS)
        out.write(buildJobIdRemotePacket(options.jobName))
        out.write(REMOTE_HD)
        out.write(buildSetPaperSource(options.paperSource))
        if (options.duplexMode != DuplexMode.SIMPLEX) {
            out.write(REMOTE_DP)
        }
        out.write(REMOTE_EXIT)
        out.write(ESCPR_ENTER)
        out.write(buildSetQuality(options))
        out.write(buildSetDuplexAndMode(options.duplexMode))
        if (copies > 1) {
            out.write(buildSetCopies(copies))
        }
        out.write(buildSetPageCount(0))
        out.write(buildSetMediaSize(options.paperSize))
        out.write(buildSetGeometry(widthPx, heightPx, options.dpi, options.borderless))
    }

    fun writePageStart(out: OutputStream) {
        out.write(START_PAGE)
    }

    fun writeRasterBand(
        out: OutputStream,
        y: Int,
        x: Int,
        rgbScanlines: ByteArray,
        compressed: Boolean = false
    ) {
        require(x in 0..0xFFFF && y in 0..0xFFFF) { "dsnd coordinate out of 16-bit range: ($x, $y)" }
        require(rgbScanlines.isNotEmpty() && rgbScanlines.size <= 0xFFFF) {
            "dsnd band byte length out of 1..65535 range: ${rgbScanlines.size}"
        }
        writeDsndPacket(out, y, x, rgbScanlines, rgbScanlines.size, compressed)
    }

    private fun writeDsndPacket(
        out: OutputStream,
        y: Int,
        x: Int,
        payload: ByteArray,
        payloadLen: Int,
        compressed: Boolean
    ) {
        // Wire format from FUN_0014b238:
        // [0..1]   0x1B 'd'
        // [2..5]   LE32 (7 + dataLen)
        // [6..9]   "dsnd"
        // [10..11] BE16 x
        // [12..13] BE16 y
        // [14]     compress (0 = uncompressed, 1 = per-pixel PackBits RLE)
        // [15..16] BE16 dataLen
        require(x in 0..0xFFFF && y in 0..0xFFFF && payloadLen in 0..0xFFFF) {
            "dsnd band header fields exceed 16-bit bounds: x=$x, y=$y, len=$payloadLen"
        }
        val header = ByteArray(17)
        header[0] = 0x1B
        header[1] = 'd'.code.toByte()
        ByteBuffer.wrap(header, 2, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(payloadLen + 7)
        header[6] = 'd'.code.toByte()
        header[7] = 's'.code.toByte()
        header[8] = 'n'.code.toByte()
        header[9] = 'd'.code.toByte()
        ByteBuffer.wrap(header, 10, 2).order(ByteOrder.BIG_ENDIAN).putShort(x.toShort())
        ByteBuffer.wrap(header, 12, 2).order(ByteOrder.BIG_ENDIAN).putShort(y.toShort())
        header[14] = if (compressed) 0x01 else 0x00
        ByteBuffer.wrap(header, 15, 2).order(ByteOrder.BIG_ENDIAN).putShort(payloadLen.toShort())
        out.write(header)
        out.write(payload, 0, payloadLen)
    }

    fun writePageRasterData(
        out: OutputStream,
        width: Int,
        height: Int,
        argbPixels: IntArray,
        isColor: Boolean,
        compress: Boolean = true
    ) {
        require(width > 0 && height > 0) { "Invalid page dimensions: ${width}x$height" }
        require(height <= 0xFFFF) { "Height exceeds 16-bit dsnd y bound: $height" }
        require(width <= 0xFFFF) {
            "Width exceeds 16-bit dsnd x bound: $width"
        }
        val pixelCount = width.toLong() * height.toLong()
        require(pixelCount <= Int.MAX_VALUE && argbPixels.size.toLong() >= pixelCount) {
            "Pixel buffer too small"
        }

        // Plain ESC/P-R (setq[16] = 0) expects 3-byte RGB24 pixels for both Color and Mono
        // (luma replicated to R=G=B for mono), matching FUN_00147480 cmdType=0 (bpp=3).
        val bandRaw = ByteArray(minOf(width, MAX_BAND_PIXELS) * BYTES_PER_PIXEL_RGB24)
        val bandRle = if (compress) ByteArray(bandRaw.size + 4) else ByteArray(0)
        var emittedAnyBand = false

        for (y in 0 until height) {
            val rowOff = y * width
            var firstNonWhiteX = -1
            var lastNonWhiteX = -1
            for (x in 0 until width) {
                if (!isWhitePixel(argbPixels[rowOff + x])) {
                    if (firstNonWhiteX < 0) firstNonWhiteX = x
                    lastNonWhiteX = x
                }
            }
            if (firstNonWhiteX < 0) continue

            var xStart = firstNonWhiteX
            val rowEnd = lastNonWhiteX + 1
            while (xStart < rowEnd) {
                val chunkPx = minOf(rowEnd - xStart, MAX_BAND_PIXELS)
                val rawLen = chunkPx * BYTES_PER_PIXEL_RGB24
                var di = 0
                for (i in 0 until chunkPx) {
                    val p = argbPixels[rowOff + xStart + i]
                    val a = (p ushr 24) and 0xFF
                    val r = blendWhite((p ushr 16) and 0xFF, a)
                    val g = blendWhite((p ushr 8) and 0xFF, a)
                    val b = blendWhite(p and 0xFF, a)
                    if (isColor) {
                        bandRaw[di++] = r.toByte()
                        bandRaw[di++] = g.toByte()
                        bandRaw[di++] = b.toByte()
                    } else {
                        val luma = ((299 * r + 587 * g + 114 * b + 500) / 1000).coerceIn(0, 255).toByte()
                        bandRaw[di++] = luma
                        bandRaw[di++] = luma
                        bandRaw[di++] = luma
                    }
                }
                if (compress) {
                    val rleLen = encodeEscprRleRgb24(bandRaw, chunkPx, bandRle)
                    if (rleLen in 1 until rawLen && rleLen <= 0xFFFF) {
                        writeDsndPacket(out, y = y, x = xStart, payload = bandRle, payloadLen = rleLen, compressed = true)
                    } else {
                        writeDsndPacket(out, y = y, x = xStart, payload = bandRaw, payloadLen = rawLen, compressed = false)
                    }
                } else {
                    writeDsndPacket(out, y = y, x = xStart, payload = bandRaw, payloadLen = rawLen, compressed = false)
                }
                emittedAnyBand = true
                xStart += chunkPx
            }
        }
        if (!emittedAnyBand) {
            bandRaw[0] = 0xFF.toByte()
            bandRaw[1] = 0xFF.toByte()
            bandRaw[2] = 0xFF.toByte()
            writeDsndPacket(out, y = 0, x = 0, payload = bandRaw, payloadLen = BYTES_PER_PIXEL_RGB24, compressed = false)
        }
    }

    private fun isWhitePixel(argb: Int): Boolean {
        val a = (argb ushr 24) and 0xFF
        if (a == 0) return true
        val r = blendWhite((argb ushr 16) and 0xFF, a)
        val g = blendWhite((argb ushr 8) and 0xFF, a)
        val b = blendWhite(argb and 0xFF, a)
        return r == 255 && g == 255 && b == 255
    }

    /**
     * Per-pixel PackBits RLE matching FUN_0014b238 (`uVar13 = 1`):
     * repeat 2..128 RGB24 pixels -> `(1 - run).toByte()` (0xFF..0x81) + 3 bytes;
     * literal 1..128 RGB24 pixels -> `(lit - 1).toByte()` (0x00..0x7F) + lit * 3 bytes.
     * Returns compressed byte count, or -1 if output would reach [rawByteLen].
     */
    private fun encodeEscprRleRgb24(rgb: ByteArray, pixelCount: Int, dest: ByteArray): Int {
        val rawByteLen = pixelCount * BYTES_PER_PIXEL_RGB24
        var outPos = 0
        var px = 0
        while (px < pixelCount) {
            var run = 1
            while (px + run < pixelCount && run < 128 && rgbPixelEquals(rgb, px, px + run)) {
                run++
            }
            if (run >= 2) {
                if (outPos + 1 + BYTES_PER_PIXEL_RGB24 >= rawByteLen) return -1
                dest[outPos++] = (1 - run).toByte()
                val off = px * BYTES_PER_PIXEL_RGB24
                dest[outPos++] = rgb[off]
                dest[outPos++] = rgb[off + 1]
                dest[outPos++] = rgb[off + 2]
                px += run
            } else {
                val startPx = px
                var lit = 0
                while (px < pixelCount && lit < 128) {
                    if (px + 1 < pixelCount && rgbPixelEquals(rgb, px, px + 1)) {
                        break
                    }
                    px++
                    lit++
                }
                val bytes = lit * BYTES_PER_PIXEL_RGB24
                if (outPos + 1 + bytes >= rawByteLen) return -1
                dest[outPos++] = (lit - 1).toByte()
                System.arraycopy(rgb, startPx * BYTES_PER_PIXEL_RGB24, dest, outPos, bytes)
                outPos += bytes
            }
        }
        return outPos
    }

    private fun rgbPixelEquals(rgb: ByteArray, p0: Int, p1: Int): Boolean {
        val o0 = p0 * BYTES_PER_PIXEL_RGB24
        val o1 = p1 * BYTES_PER_PIXEL_RGB24
        return rgb[o0] == rgb[o1] && rgb[o0 + 1] == rgb[o1 + 1] && rgb[o0 + 2] == rgb[o1 + 2]
    }

    private fun blendWhite(channel: Int, alpha: Int): Int =
        if (alpha >= 255) channel else (channel * alpha + 255 * (255 - alpha) + 127) / 255

    fun writePageEnd(out: OutputStream, hasMorePages: Boolean) {
        val flag: Byte = if (hasMorePages) 1 else 0
        out.write(
            byteArrayOf(
                0x1B, 'p'.code.toByte(), 0x01, 0x00, 0x00, 0x00,
                'e'.code.toByte(), 'n'.code.toByte(), 'd'.code.toByte(), 'p'.code.toByte(),
                flag
            )
        )
    }

    fun writeJobEnd(out: OutputStream, duplexEnabled: Boolean = false) {
        out.write(END_JOB_ESCPR)
        out.write(byteArrayOf(0x1B, '@'.code.toByte()))
        out.write(REMOTE1_ENTER)
        if (duplexEnabled) {
            out.write(REMOTE_LD)
        }
        out.write(byteArrayOf('J'.code.toByte(), 'E'.code.toByte(), 0x01, 0x00, 0x00))
        out.write(REMOTE_EXIT)
    }

    /**
     * Builds the REMOTE1 hardware Printhead Cleaning (`CH`) command stream for TCP 9100 / USB OTG.
     */
    fun buildHardwareHeadCleanCommand(): ByteArray = ByteArrayOutputStream(96).apply {
        writeHeadCleanCycle(this)
    }.toByteArray()

    /**
     * Builds a clean-room Power Ink Flush command stream for TCP 9100 / USB OTG.
     * `epsMakeMainteCmd` only defines `CH` (`param_1=2`) and `NC` (`param_1=3`), so power
     * cleaning runs two sequential REMOTE1 `CH` cleaning cycles.
     */
    fun buildHardwarePowerCleanCommand(): ByteArray = ByteArrayOutputStream(192).apply {
        writeHeadCleanCycle(this)
        writeHeadCleanCycle(this)
    }.toByteArray()

    private fun writeHeadCleanCycle(out: OutputStream) {
        out.write(EJL_ENTER)
        out.write(0x1B)
        out.write('@'.code)
        out.write(REMOTE1_ENTER)
        out.write(byteArrayOf('C'.code.toByte(), 'H'.code.toByte(), 0x02, 0x00, 0x00, 0x00))
        out.write(REMOTE_EXIT)
        writeRemoteJobEndSequence(out)
    }

    /**
     * Builds the REMOTE1 hardware Nozzle Check (`NC`) command stream for TCP 9100 / USB OTG.
     */
    fun buildHardwareNozzleCheckCommand(): ByteArray = ByteArrayOutputStream(160).apply {
        write(EJL_ENTER)
        write(0x1B)
        write('@'.code)
        write(REMOTE1_ENTER)
        write(REMOTE_JS)
        write(byteArrayOf('P'.code.toByte(), 'P'.code.toByte(), 0x03, 0x00, 0x00, 0x01, 0xFE.toByte()))
        write(
            byteArrayOf(
                'E'.code.toByte(), 'X'.code.toByte(),
                0x08, 0x00,
                0x00, 0x00, 0x00, 0x00, 0x33, 0xFF.toByte(), 0x01, 0x00
            )
        )
        write(byteArrayOf('N'.code.toByte(), 'C'.code.toByte(), 0x02, 0x00, 0x00, 0x00))
        write(REMOTE_EXIT)
        write(byteArrayOf(0x0D, 0x0A, 0x0D, 0x0A))
        write(REMOTE1_ENTER)
        write(byteArrayOf('V'.code.toByte(), 'I'.code.toByte(), 0x02, 0x00, 0x00, 0x00))
        write(REMOTE_LD)
        write(0x0C)
        write(REMOTE_EXIT)
        writeRemoteJobEndSequence(this)
    }.toByteArray()

    private fun writeRemoteJobEndSequence(out: OutputStream) {
        out.write(0x1B)
        out.write('@'.code)
        out.write(0x1B)
        out.write('@'.code)
        out.write(REMOTE1_ENTER)
        out.write(byteArrayOf('J'.code.toByte(), 'E'.code.toByte(), 0x01, 0x00, 0x00))
        out.write(REMOTE_EXIT)
    }

    private fun buildSetPaperSource(source: PaperSource): ByteArray =
        byteArrayOf(
            'P'.code.toByte(),
            'P'.code.toByte(),
            0x03,
            0x00,
            0x00,
            source.escprTrayType.toByte(),
            source.escprTrayNum.toByte()
        )

    private fun buildJobIdRemotePacket(jobName: String): ByteArray {
        val sanitized = jobName.ifBlank { "OpenPrint" }.map { ch ->
            if (ch.code in 0x20..0x7E) ch else ' '
        }.joinToString("").trim().ifBlank { "OpenPrint" }
        val label = sanitized.toByteArray(StandardCharsets.US_ASCII).copyOf(16)
        val baos = ByteArrayOutputStream(26)
        baos.write('J'.code)
        baos.write('H'.code)
        baos.write(0x16)
        baos.write(0x00)
        baos.write(byteArrayOf(0x00, 0x00))
        baos.write(byteArrayOf(0x00, 0x00, 0x03, 0xEA.toByte()))
        baos.write(label)
        return baos.toByteArray()
    }

    // clsPrvCmdSeti (DAT_0011c20c): 20 bytes, byte[19] = 0 (simplex), 2 (long edge), 1 (short edge)
    private fun buildSetDuplexAndMode(duplexMode: DuplexMode): ByteArray {
        val buf = ByteArray(20)
        buf[0] = 0x1B
        buf[1] = 'q'.code.toByte()
        buf[2] = 0x0A
        buf[6] = 's'.code.toByte()
        buf[7] = 'e'.code.toByte()
        buf[8] = 't'.code.toByte()
        buf[9] = 'i'.code.toByte()
        buf[19] = when (duplexMode) {
            DuplexMode.SIMPLEX -> 0x00
            DuplexMode.LONG_EDGE -> 0x02
            DuplexMode.SHORT_EDGE -> 0x01
        }
        return buf
    }

    // DAT_00118fe0: seto (13 bytes, sent when copies > 1)
    private fun buildSetCopies(copies: Int): ByteArray =
        byteArrayOf(
            0x1B, 'c'.code.toByte(), 0x03, 0x00, 0x00, 0x00,
            's'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(), 'o'.code.toByte(),
            ((copies ushr 8) and 0xFF).toByte(),
            (copies and 0xFF).toByte(),
            0x00
        )

    // DAT_00118fed: setn (12 bytes, page count 0 = unspecified)
    private fun buildSetPageCount(pageCount: Int): ByteArray =
        byteArrayOf(
            0x1B, 'n'.code.toByte(), 0x02, 0x00, 0x00, 0x00,
            's'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(), 'n'.code.toByte(),
            ((pageCount ushr 8) and 0xFF).toByte(),
            (pageCount and 0xFF).toByte()
        )

    // DAT_00118ff9 & FUN_001479d4 line 561: setc carries Epson mediaSizeId from DAT_001173f4
    private fun buildSetMediaSize(paperSize: PaperSize): ByteArray {
        val mediaId = when (paperSize) {
            PaperSize.A4 -> 0
            PaperSize.LETTER -> 1
            PaperSize.LEGAL -> 2
            PaperSize.A5 -> 3
            PaperSize.PHOTO_4X6 -> 10 // 4x6 in (1440x2160 @ 360 dpi)
            PaperSize.PHOTO_5X7 -> 28 // 5x7 in (1800x2522 @ 360 dpi)
            PaperSize.CD_DVD -> 88 // 1800x1800 @ 360 dpi (~127mm square disc tray canvas)
        }
        return byteArrayOf(
            0x1B, 'm'.code.toByte(), 0x01, 0x00, 0x00, 0x00,
            's'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(), 'c'.code.toByte(),
            mediaId.toByte()
        )
    }

    // FUN_0014b750: 19 bytes: [10]=mediaType, [11]=quality, [12]=colorMode, [13..15]=BCS, [16]=cmdType(0=RGB24), [17..18]=paletteSize(0)
    private fun buildSetQuality(options: PrintJobOptions): ByteArray {
        val qualityId = when (options.quality) {
            PrintQuality.DRAFT -> 0
            PrintQuality.NORMAL -> 1
            PrintQuality.HIGH -> 2
        }
        val colorFlag = if (options.colorMode == ColorMode.MONOCHROME) 1 else 0

        return byteArrayOf(
            0x1B, 'q'.code.toByte(), 0x09, 0x00, 0x00, 0x00,
            's'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(), 'q'.code.toByte(),
            options.mediaType.escprId.toByte(),
            qualityId.toByte(),
            colorFlag.toByte(),
            options.brightness.coerceIn(-50, 50).toByte(),
            options.contrast.coerceIn(-50, 50).toByte(),
            options.saturation.coerceIn(-50, 50).toByte(),
            0x00, // cmdType: 0 = RGB24 (3 bpp) for both color and mono per FUN_00147480
            0x00,
            0x00
        )
    }

    // FUN_0014b940: 32 bytes: BE32 mediaW, mediaH, BE16 left, top, BE32 printW, printH, inRes, borderless
    private fun buildSetGeometry(widthPx: Int, heightPx: Int, dpi: Int, borderless: Boolean): ByteArray {
        val inResCode = when (dpi) {
            720 -> 1
            300 -> 2
            600 -> 3
            else -> 0 // 360 DPI standard ESC/P-R grid
        }
        val baos = ByteArrayOutputStream(32)
        DataOutputStream(baos).use { out ->
            out.writeByte(0x1B)
            out.writeByte('j'.code)
            out.write(byteArrayOf(0x16, 0x00, 0x00, 0x00))
            out.writeBytes("setj")
            out.writeInt(widthPx)
            out.writeInt(heightPx)
            out.writeShort(0) // left margin
            out.writeShort(0) // top margin
            out.writeInt(widthPx)
            out.writeInt(heightPx)
            out.writeByte(inResCode)
            out.writeByte(if (borderless) 1 else 0)
        }
        return baos.toByteArray()
    }
}
