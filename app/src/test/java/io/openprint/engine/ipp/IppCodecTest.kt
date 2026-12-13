package io.openprint.engine.ipp

import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.MediaType
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PaperSource
import io.openprint.engine.model.PrintJobOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets

class IppCodecTest {

    @Test
    fun getPrinterAttributesEncodesValidIpp2HeaderAndSetOfAttributes() {
        val bytes = IppCodec.buildGetPrinterAttributesRequest(
            requestId = 7,
            printerUri = "ipp://192.168.1.50:631/ipp/print"
        )
        assertEquals(2, bytes[0].toInt())
        assertEquals(0, bytes[1].toInt())
        assertEquals(0x000B, ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF))
        assertEquals(7, ((bytes[4].toInt() and 0xFF) shl 24) or ((bytes[5].toInt() and 0xFF) shl 16) or ((bytes[6].toInt() and 0xFF) shl 8) or (bytes[7].toInt() and 0xFF))
        assertEquals(IppCodec.TAG_END_OF_ATTRIBUTES, bytes.last().toInt())
    }

    @Test
    fun printJobHeaderIncludesCopiesMediaColorAndDuplex() {
        val header = IppCodec.buildPrintJobHeader(
            requestId = 99,
            printerUri = "ipp://10.0.0.5:631/ipp/print",
            documentFormat = "application/pdf",
            options = PrintJobOptions(
                jobName = "Invoice-42",
                copies = 3,
                paperSize = PaperSize.LETTER,
                colorMode = ColorMode.MONOCHROME,
                duplexMode = DuplexMode.LONG_EDGE
            )
        )
        val ascii = String(header, StandardCharsets.UTF_8)
        assertTrue(ascii.contains("application/pdf"))
        assertTrue(ascii.contains("na_letter_8.5x11in"))
        assertTrue(ascii.contains("monochrome"))
        assertTrue(ascii.contains("two-sided-long-edge"))
    }

    @Test
    fun parsePrinterCapabilitiesExtractsMultiValueFormatsAndInkLevels() {
        val respBytes = buildCapabilitiesResponseBytes(
            requestId = 15,
            printerName = "EPSON ET-4850",
            makeModel = "EPSON ET-4850 Series",
            formats = listOf("application/pdf", "image/pwg-raster", "image/jpeg"),
            markers = listOf(Triple("Black", "#000000", 85), Triple("Cyan", "#00FFFF", 62)),
            duplexSides = listOf("one-sided", "two-sided-long-edge")
        )
        val parsed = IppCodec.parseResponse(respBytes)
        assertNotNull(parsed)
        assertTrue(parsed!!.isSuccess)
        assertEquals(15, parsed.requestId)

        val caps = IppCodec.parseCapabilities(parsed)
        assertEquals("EPSON ET-4850", caps.printerName)
        assertTrue(caps.supportsPdf)
        assertTrue(caps.supportsPwgRaster)
        assertTrue(caps.supportsJpeg)
        assertTrue(caps.duplexSupported)
        assertEquals(2, caps.inkSupplies.size)
        assertEquals("Black", caps.inkSupplies[0].name)
        assertEquals(85, caps.inkSupplies[0].levelPercent)
        assertEquals(0xFF000000L, caps.inkSupplies[0].colorHex)
        assertEquals(62, caps.inkSupplies[1].levelPercent)
        assertFalse(caps.state == "stopped")
    }

    @Test
    fun getJobAttributesRoundTripParsesStateImpressionsAndReasons() {
        val req = IppCodec.buildGetJobAttributesRequest(
            requestId = 21,
            printerUri = "ipp://192.168.1.50:631/ipp/print",
            jobId = 42
        )
        assertEquals(IppCodec.OP_GET_JOB_ATTRIBUTES, ((req[2].toInt() and 0xFF) shl 8) or (req[3].toInt() and 0xFF))

        val respBytes = buildJobStatusResponseBytes(
            requestId = 21,
            jobId = 42,
            jobState = 5, // processing
            reasons = listOf("job-printing", "media-needed"),
            completed = 2,
            total = 5
        )
        val parsed = IppCodec.parseResponse(respBytes)!!
        val status = IppCodec.parseJobStatus(42, parsed)
        assertEquals(42, status.jobId)
        assertEquals(5, status.jobState)
        assertEquals("printing", status.stateLabel)
        assertEquals(listOf("job-printing", "media-needed"), status.reasons)
        assertEquals(2, status.impressionsCompleted)
        assertEquals(5, status.impressionsTotal)
    }

    @Test
    fun buildPrintJobHeaderHonorsIpp11AndSupportedJobAttrsFilter() {
        val header = IppCodec.buildPrintJobHeader(
            requestId = 5,
            printerUri = "ipp://192.168.1.50:631/ipp/print",
            documentFormat = "image/pwg-raster",
            options = PrintJobOptions(),
            versionMajor = 1,
            versionMinor = 1,
            supportedJobAttrs = setOf("copies", "media")
        )
        assertEquals(1, header[0].toInt())
        assertEquals(1, header[1].toInt())
        val text = String(header, StandardCharsets.UTF_8)
        assertTrue(text.contains("media"))
        assertFalse(text.contains("two-sided"))
        assertFalse(text.contains("print-color-mode"))
    }

    @Test
    fun parsesTextWithLanguageAndNameWithLanguageInCapabilitiesAndStatus() {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(2); out.writeByte(0); out.writeShort(0x0001); out.writeInt(31)
            out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
            strAttr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
            strAttr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            withLangAttr(out, IppCodec.VAL_TEXT_WITH_LANG, "status-message", "en-us", "successful-ok-ignored-or-substituted-attributes")
            out.writeByte(IppCodec.TAG_PRINTER_ATTRIBUTES)
            withLangAttr(out, IppCodec.VAL_NAME_WITH_LANG, "printer-name", "en", "EPSON ET-8550")
            withLangAttr(out, IppCodec.VAL_TEXT_WITH_LANG, "printer-make-and-model", "en", "EPSON ET-8550 Series")
            withLangAttr(out, IppCodec.VAL_NAME_WITH_LANG, "marker-names", "en", "Photo Black")
            strAttr(out, IppCodec.VAL_NAME_NO_LANG, "marker-colors", "#000000")
            intAttr(out, IppCodec.VAL_INTEGER, "marker-levels", 88)
            out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
        }
        val parsed = IppCodec.parseResponse(baos.toByteArray())!!
        assertTrue(parsed.isSuccess)
        assertEquals("successful-ok-ignored-or-substituted-attributes", parsed.firstString("status-message"))
        val caps = IppCodec.parseCapabilities(parsed)
        assertEquals("EPSON ET-8550", caps.printerName)
        assertEquals("EPSON ET-8550 Series", caps.makeAndModel)
        assertEquals("Photo Black", caps.inkSupplies.single().name)
        assertEquals(88, caps.inkSupplies.single().levelPercent)
    }

    @Test
    fun preservesMarkerAlignmentAcrossOutOfBandValues() {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(2); out.writeByte(0); out.writeShort(0); out.writeInt(41)
            out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
            strAttr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
            strAttr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            out.writeByte(IppCodec.TAG_PRINTER_ATTRIBUTES)
            strAttr(out, IppCodec.VAL_NAME_NO_LANG, "marker-names", "Black")
            strAttr(out, IppCodec.VAL_NAME_NO_LANG, "", "Maintenance Box")
            strAttr(out, IppCodec.VAL_NAME_NO_LANG, "", "Magenta")

            strAttr(out, IppCodec.VAL_NAME_NO_LANG, "marker-colors", "#000000")
            emptyValAttr(out, 0x13, "") // no-value for Maintenance Box
            strAttr(out, IppCodec.VAL_NAME_NO_LANG, "", "#FF00FF")

            intAttr(out, IppCodec.VAL_INTEGER, "marker-levels", 91)
            emptyValAttr(out, 0x12, "") // unknown for Maintenance Box
            intAttr(out, IppCodec.VAL_INTEGER, "", 64)
            out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
        }
        val caps = IppCodec.parseCapabilities(IppCodec.parseResponse(baos.toByteArray())!!)
        assertEquals(3, caps.inkSupplies.size)
        assertEquals(91, caps.inkSupplies[0].levelPercent)
        assertEquals(0xFF000000L, caps.inkSupplies[0].colorHex)
        assertEquals(-1, caps.inkSupplies[1].levelPercent)
        assertNull(caps.inkSupplies[1].colorHex)
        assertEquals(64, caps.inkSupplies[2].levelPercent)
        assertEquals(0xFFFF00FFL, caps.inkSupplies[2].colorHex)
    }

    @Test
    fun isolatesUnsupportedGroupAndNestedCollectionsAndRejectsTruncatedPackets() {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(2); out.writeByte(0); out.writeShort(0x0001); out.writeInt(51)
            out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
            strAttr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
            strAttr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            out.writeByte(IppCodec.TAG_PRINTER_ATTRIBUTES)
            // Collection attribute: media-col-ready { media-size { x-dimension = 21000 } }
            emptyValAttr(out, IppCodec.VAL_BEG_COLLECTION, "media-col-ready")
            strAttr(out, IppCodec.VAL_MEMBER_ATTR_NAME, "", "media-size")
            emptyValAttr(out, IppCodec.VAL_BEG_COLLECTION, "")
            strAttr(out, IppCodec.VAL_MEMBER_ATTR_NAME, "", "x-dimension")
            intAttr(out, IppCodec.VAL_INTEGER, "", 21000)
            emptyValAttr(out, IppCodec.VAL_END_COLLECTION, "")
            emptyValAttr(out, IppCodec.VAL_END_COLLECTION, "")
            strAttr(out, IppCodec.VAL_NAME_NO_LANG, "printer-name", "AfterCollection")
            out.writeByte(IppCodec.TAG_UNSUPPORTED_ATTRIBUTES)
            intAttr(out, IppCodec.VAL_ENUM, "job-state", 8)
            out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
        }
        val bytes = baos.toByteArray()
        val parsed = IppCodec.parseResponse(bytes)!!
        assertEquals("AfterCollection", parsed.firstString("printer-name"))
        assertTrue(parsed.intList("media-col-ready").isEmpty())
        assertNull(parsed.firstInt("job-state"))
        assertEquals(8, (parsed.unsupportedAttributes["job-state"]?.firstOrNull() as? IppCodec.IppValue.IntVal)?.value)

        // Truncated before end-of-attributes must return null
        assertNull(IppCodec.parseResponse(bytes.copyOf(bytes.size - 1)))
        // Zero-filled garbage must return null
        assertNull(IppCodec.parseResponse(ByteArray(16)))
    }

    @Test
    fun decodesResolutionIso88591CharsetAndTruncatesUtf8JobNameSafely() {
        assertEquals(0x32, IppCodec.VAL_RESOLUTION)
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(1); out.writeByte(1); out.writeShort(0); out.writeInt(61)
            out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
            strAttr(out, IppCodec.VAL_CHARSET, "attributes-charset", "iso-8859-1")
            strAttr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "de")
            out.writeByte(IppCodec.TAG_PRINTER_ATTRIBUTES)
            val latinBytes = "Büro Drucker".toByteArray(StandardCharsets.ISO_8859_1)
            val n = "printer-name".toByteArray(StandardCharsets.UTF_8)
            out.writeByte(IppCodec.VAL_NAME_NO_LANG); out.writeShort(n.size); out.write(n)
            out.writeShort(latinBytes.size); out.write(latinBytes)
            val resName = "printer-resolution-default".toByteArray(StandardCharsets.UTF_8)
            out.writeByte(IppCodec.VAL_RESOLUTION); out.writeShort(resName.size); out.write(resName)
            out.writeShort(9); out.writeInt(600); out.writeInt(600); out.writeByte(3)
            out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
        }
        val parsed = IppCodec.parseResponse(baos.toByteArray())!!
        assertEquals("Büro Drucker", parsed.firstString("printer-name"))
        val resVal = parsed.attributes["printer-resolution-default"]?.firstOrNull() as? IppCodec.IppValue.ResolutionVal
        assertNotNull(resVal)
        assertEquals(600, resVal!!.crossFeed)
        assertEquals(3, resVal.units)

        val longUtf8 = "印刷テスト".repeat(25) // 3 bytes per char = 375 bytes
        val header = IppCodec.buildPrintJobHeader(
            requestId = 71,
            printerUri = "ipp://192.168.1.10:631/ipp/print",
            documentFormat = "application/pdf",
            options = PrintJobOptions(jobName = longUtf8),
            includeMedia = false,
            includeColorAndSides = false,
            includeCopies = false
        )
        val reqParsed = IppCodec.parseResponse(header)!!
        val encodedJobName = reqParsed.firstString("job-name")!!
        assertTrue(encodedJobName.toByteArray(StandardCharsets.UTF_8).size <= 127)
        assertFalse(encodedJobName.contains('\uFFFD'))
        assertNull(reqParsed.firstInt("copies"))
    }

    @Test
    fun supportsIpp11ForGetJobAttributesAndCancelJob() {
        val statusReq = IppCodec.buildGetJobAttributesRequest(
            requestId = 12,
            printerUri = "ipp://192.168.1.50:631/ipp/print",
            jobId = 88,
            versionMajor = 1,
            versionMinor = 1
        )
        assertEquals(1, statusReq[0].toInt())
        assertEquals(1, statusReq[1].toInt())

        val cancelReq = IppCodec.buildCancelJobRequest(
            requestId = 13,
            printerUri = "ipp://192.168.1.50:631/ipp/print",
            jobId = 88,
            versionMajor = 1,
            versionMinor = 1
        )
        assertEquals(1, cancelReq[0].toInt())
        assertEquals(1, cancelReq[1].toInt())
        assertEquals(IppCodec.OP_CANCEL_JOB, ((cancelReq[2].toInt() and 0xFF) shl 8) or (cancelReq[3].toInt() and 0xFF))
    }

    @Test
    fun resolvesEpsonPhotoMediaAliasesInPaperSizeAndPrintHeader() {
        assertEquals(PaperSize.PHOTO_4X6, PaperSize.fromPwgMedia("na_4x6_4x6in"))
        assertEquals(PaperSize.PHOTO_5X7, PaperSize.fromPwgMedia("na_index-5x7_5x7in"))
        val resolved = PaperSize.PHOTO_4X6.resolvePwgMediaName(listOf("iso_a4_210x297mm", "na_4x6_4x6in"))
        assertEquals("na_4x6_4x6in", resolved)
        val header = IppCodec.buildPrintJobHeader(
            requestId = 90,
            printerUri = "ipp://192.168.1.50:631/ipp/print",
            documentFormat = "image/pwg-raster",
            options = PrintJobOptions(paperSize = PaperSize.PHOTO_4X6),
            mediaNameOverride = resolved
        )
        assertEquals("na_4x6_4x6in", IppCodec.parseResponse(header)!!.firstString("media"))
    }

    @Test
    fun parsesOperationsAndPwgResolutionsAndEncodesCreateJobSendDocument() {
        assertEquals(2480, PaperSize.A4.pixelWidth(300))
        assertEquals(3508, PaperSize.A4.pixelHeight(300))

        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(2); out.writeByte(0); out.writeShort(0); out.writeInt(81)
            out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
            strAttr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
            strAttr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            out.writeByte(IppCodec.TAG_PRINTER_ATTRIBUTES)
            intAttr(out, IppCodec.VAL_ENUM, "operations-supported", IppCodec.OP_CREATE_JOB)
            intAttr(out, IppCodec.VAL_ENUM, "", IppCodec.OP_SEND_DOCUMENT)
            resAttr(out, "pwg-raster-document-resolution-supported", 360, 360, 3)
            resAttr(out, "", 720, 720, 3)
            out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
        }
        val caps = IppCodec.parseCapabilities(IppCodec.parseResponse(baos.toByteArray())!!)
        assertTrue(caps.supportsOperation(IppCodec.OP_CREATE_JOB))
        assertFalse(caps.supportsOperation(IppCodec.OP_PRINT_JOB))
        assertEquals(listOf(360, 720), caps.pwgRasterResolutionsSupported)
        assertEquals(360, caps.resolvePwgDpi(300))

        val createHdr = IppCodec.buildCreateJobRequest(
            requestId = 82,
            printerUri = "ipp://192.168.1.33:631/ipp/print",
            options = PrintJobOptions(jobName = "Aadhaar"),
            versionMajor = 1,
            versionMinor = 1,
            includeFidelity = false
        )
        assertEquals(IppCodec.OP_CREATE_JOB, ((createHdr[2].toInt() and 0xFF) shl 8) or (createHdr[3].toInt() and 0xFF))
        assertFalse(String(createHdr, StandardCharsets.UTF_8).contains("ipp-attribute-fidelity"))

        val sendHdr = IppCodec.buildSendDocumentHeader(
            requestId = 83,
            printerUri = "ipp://192.168.1.33:631/ipp/print",
            jobId = 55,
            documentFormat = "image/pwg-raster",
            lastDocument = true,
            versionMajor = 1,
            versionMinor = 1
        )
        assertEquals(IppCodec.OP_SEND_DOCUMENT, ((sendHdr[2].toInt() and 0xFF) shl 8) or (sendHdr[3].toInt() and 0xFF))
        val parsedSend = IppCodec.parseResponse(sendHdr)!!
        assertEquals(55, parsedSend.firstInt("job-id"))
        assertEquals(true, parsedSend.firstBool("last-document"))
        assertEquals("image/pwg-raster", parsedSend.firstString("document-format"))
    }

    @Test
    fun encodesMediaColForBorderlessMediaTypeAndTrayAndParsesSupportedLists() {
        val opts = PrintJobOptions(
            paperSize = PaperSize.PHOTO_4X6,
            mediaType = MediaType.GLOSSY_PHOTO,
            paperSource = PaperSource.REAR_FEED,
            borderless = true
        )
        val colHeader = IppCodec.buildPrintJobHeader(
            requestId = 81,
            printerUri = "ipp://192.168.1.33:631/ipp/print",
            documentFormat = "image/pwg-raster",
            options = opts,
            supportedJobAttrs = setOf("media-col", "print-color-mode")
        )
        val colLatin = String(colHeader, StandardCharsets.ISO_8859_1)
        assertTrue(colLatin.contains("media-col"))
        assertTrue(colLatin.contains("media-top-margin"))
        assertTrue(colLatin.contains("media-bottom-margin"))
        assertTrue(colLatin.contains("photographic-glossy"))
        assertTrue(colLatin.contains("alternate"))

        val standaloneHeader = IppCodec.buildPrintJobHeader(
            requestId = 82,
            printerUri = "ipp://192.168.1.33:631/ipp/print",
            documentFormat = "image/pwg-raster",
            options = opts,
            supportedJobAttrs = setOf("media", "media-type", "media-source")
        )
        val standaloneLatin = String(standaloneHeader, StandardCharsets.ISO_8859_1)
        assertFalse(standaloneLatin.contains("media-col"))
        assertTrue(standaloneLatin.contains("media-type"))
        assertTrue(standaloneLatin.contains("photographic-glossy"))
        assertTrue(standaloneLatin.contains("media-source"))
        assertTrue(standaloneLatin.contains("alternate"))

        val capRespBytes = ByteArrayOutputStream().also { raw ->
            DataOutputStream(raw).use { out ->
                out.writeByte(2); out.writeByte(0); out.writeShort(0); out.writeInt(83)
                out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
                strAttr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
                strAttr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
                out.writeByte(IppCodec.TAG_PRINTER_ATTRIBUTES)
                strAttr(out, IppCodec.VAL_KEYWORD, "media-type-supported", "stationery")
                strAttr(out, IppCodec.VAL_KEYWORD, "", "photographic-glossy")
                strAttr(out, IppCodec.VAL_KEYWORD, "media-source-supported", "auto")
                strAttr(out, IppCodec.VAL_KEYWORD, "", "main")
                out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
            }
        }.toByteArray()
        val parsedCaps = IppCodec.parseCapabilities(IppCodec.parseResponse(capRespBytes)!!)
        assertEquals(listOf("stationery", "photographic-glossy"), parsedCaps.mediaTypesSupported)
        assertEquals(listOf("auto", "main"), parsedCaps.mediaSourcesSupported)
    }

    @Test
    fun `minimal fallback requests still preserve sides when includeSides is true`() {
        val opts = PrintJobOptions(duplexMode = DuplexMode.LONG_EDGE)
        val createBytes = IppCodec.buildCreateJobRequest(
            requestId = 90,
            printerUri = "ipp://192.168.1.34:631/ipp/print",
            options = opts,
            includeMedia = false,
            includeColorAndSides = false,
            includeSides = true
        )
        val createLatin = String(createBytes, StandardCharsets.ISO_8859_1)
        assertTrue(createLatin.contains("sides"))
        assertTrue(createLatin.contains("two-sided-long-edge"))
        assertFalse(createLatin.contains("print-color-mode"))
        assertFalse(createLatin.contains("print-quality"))

        val printBytes = IppCodec.buildPrintJobHeader(
            requestId = 91,
            printerUri = "ipp://192.168.1.34:631/ipp/print",
            documentFormat = "application/pdf",
            options = opts,
            includeMedia = false,
            includeColorAndSides = false,
            includeSides = true
        )
        val printLatin = String(printBytes, StandardCharsets.ISO_8859_1)
        assertTrue(printLatin.contains("sides"))
        assertTrue(printLatin.contains("two-sided-long-edge"))
        assertFalse(printLatin.contains("print-color-mode"))
    }

    companion object {
        fun buildCapabilitiesResponseBytes(
            requestId: Int,
            printerName: String,
            makeModel: String,
            formats: List<String>,
            markers: List<Triple<String, String, Int>>,
            duplexSides: List<String>
        ): ByteArray {
            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).use { out ->
                out.writeByte(2)
                out.writeByte(0)
                out.writeShort(0x0000) // successful-ok
                out.writeInt(requestId)
                out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
                strAttr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
                strAttr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")

                out.writeByte(IppCodec.TAG_PRINTER_ATTRIBUTES)
                strAttr(out, IppCodec.VAL_NAME_NO_LANG, "printer-name", printerName)
                strAttr(out, IppCodec.VAL_TEXT_NO_LANG, "printer-make-and-model", makeModel)
                intAttr(out, IppCodec.VAL_ENUM, "printer-state", 3)
                boolAttr(out, "color-supported", true)

                formats.forEachIndexed { idx, fmt ->
                    strAttr(out, IppCodec.VAL_MIME_TYPE, if (idx == 0) "document-format-supported" else "", fmt)
                }
                duplexSides.forEachIndexed { idx, side ->
                    strAttr(out, IppCodec.VAL_KEYWORD, if (idx == 0) "sides-supported" else "", side)
                }
                markers.forEachIndexed { idx, (name, _, _) ->
                    strAttr(out, IppCodec.VAL_NAME_NO_LANG, if (idx == 0) "marker-names" else "", name)
                }
                markers.forEachIndexed { idx, (_, hex, _) ->
                    strAttr(out, IppCodec.VAL_NAME_NO_LANG, if (idx == 0) "marker-colors" else "", hex)
                }
                markers.forEachIndexed { idx, (_, _, lvl) ->
                    intAttr(out, IppCodec.VAL_INTEGER, if (idx == 0) "marker-levels" else "", lvl)
                }
                out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
            }
            return baos.toByteArray()
        }

        fun buildJobStatusResponseBytes(
            requestId: Int,
            jobId: Int,
            jobState: Int,
            reasons: List<String>,
            completed: Int,
            total: Int
        ): ByteArray {
            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).use { out ->
                out.writeByte(2); out.writeByte(0); out.writeShort(0); out.writeInt(requestId)
                out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
                strAttr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
                strAttr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
                out.writeByte(IppCodec.TAG_PRINTER_ATTRIBUTES)
                intAttr(out, IppCodec.VAL_INTEGER, "job-id", jobId)
                intAttr(out, IppCodec.VAL_ENUM, "job-state", jobState)
                intAttr(out, IppCodec.VAL_INTEGER, "job-impressions-completed", completed)
                intAttr(out, IppCodec.VAL_INTEGER, "job-impressions", total)
                reasons.forEachIndexed { idx, r ->
                    strAttr(out, IppCodec.VAL_KEYWORD, if (idx == 0) "job-state-reasons" else "", r)
                }
                out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
            }
            return baos.toByteArray()
        }

        private fun strAttr(out: DataOutputStream, tag: Int, name: String, value: String) {
            val n = name.toByteArray(StandardCharsets.UTF_8)
            val v = value.toByteArray(StandardCharsets.UTF_8)
            out.writeByte(tag)
            out.writeShort(n.size)
            out.write(n)
            out.writeShort(v.size)
            out.write(v)
        }

        private fun intAttr(out: DataOutputStream, tag: Int, name: String, value: Int) {
            val n = name.toByteArray(StandardCharsets.UTF_8)
            out.writeByte(tag)
            out.writeShort(n.size)
            out.write(n)
            out.writeShort(4)
            out.writeInt(value)
        }

        private fun resAttr(out: DataOutputStream, name: String, xDpi: Int, yDpi: Int, units: Int) {
            val n = name.toByteArray(StandardCharsets.UTF_8)
            out.writeByte(IppCodec.VAL_RESOLUTION)
            out.writeShort(n.size)
            out.write(n)
            out.writeShort(9)
            out.writeInt(xDpi)
            out.writeInt(yDpi)
            out.writeByte(units)
        }

        private fun boolAttr(out: DataOutputStream, name: String, value: Boolean) {
            val n = name.toByteArray(StandardCharsets.UTF_8)
            out.writeByte(IppCodec.VAL_BOOLEAN)
            out.writeShort(n.size)
            out.write(n)
            out.writeShort(1)
            out.writeByte(if (value) 1 else 0)
        }

        private fun withLangAttr(out: DataOutputStream, tag: Int, name: String, lang: String, value: String) {
            val n = name.toByteArray(StandardCharsets.UTF_8)
            val l = lang.toByteArray(StandardCharsets.US_ASCII)
            val v = value.toByteArray(StandardCharsets.UTF_8)
            out.writeByte(tag)
            out.writeShort(n.size)
            out.write(n)
            out.writeShort(4 + l.size + v.size)
            out.writeShort(l.size)
            out.write(l)
            out.writeShort(v.size)
            out.write(v)
        }

        private fun emptyValAttr(out: DataOutputStream, tag: Int, name: String) {
            val n = name.toByteArray(StandardCharsets.UTF_8)
            out.writeByte(tag)
            out.writeShort(n.size)
            out.write(n)
            out.writeShort(0)
        }
    }

    @Test
    fun parseJobListAlignsOptionalAttributesPerJobGroup() {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(2)
            out.writeByte(0)
            out.writeShort(0x0000)
            out.writeInt(77)
            out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
            strAttr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
            strAttr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            // Job 1 omits job-impressions and job-impressions-completed
            out.writeByte(IppCodec.TAG_JOB_ATTRIBUTES)
            intAttr(out, IppCodec.VAL_INTEGER, "job-id", 101)
            strAttr(out, IppCodec.VAL_NAME_NO_LANG, "job-name", "First")
            intAttr(out, IppCodec.VAL_ENUM, "job-state", 3)
            // Job 2 includes job-impressions and job-impressions-completed
            out.writeByte(IppCodec.TAG_JOB_ATTRIBUTES)
            intAttr(out, IppCodec.VAL_INTEGER, "job-id", 102)
            strAttr(out, IppCodec.VAL_NAME_NO_LANG, "job-name", "Second")
            intAttr(out, IppCodec.VAL_ENUM, "job-state", 5)
            intAttr(out, IppCodec.VAL_INTEGER, "job-impressions-completed", 2)
            intAttr(out, IppCodec.VAL_INTEGER, "job-impressions", 4)
            out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
        }
        val parsed = IppCodec.parseResponse(baos.toByteArray())!!
        val jobs = IppCodec.parseJobList(parsed)
        assertEquals(2, jobs.size)
        assertEquals(101, jobs[0].jobId)
        assertNull(jobs[0].impressionsCompleted)
        assertNull(jobs[0].impressionsTotal)
        assertEquals(102, jobs[1].jobId)
        assertEquals(2, jobs[1].impressionsCompleted)
        assertEquals(4, jobs[1].impressionsTotal)
    }

    @Test
    fun parseCapabilitiesDistinguishesOmittedSidesFromExplicitOneSided() {
        val omittedBytes = buildCapabilitiesResponseBytes(
            requestId = 88,
            printerName = "Generic IPP",
            makeModel = "Generic",
            formats = listOf("application/pdf"),
            markers = emptyList(),
            duplexSides = emptyList()
        )
        val omittedCaps = IppCodec.parseCapabilities(IppCodec.parseResponse(omittedBytes)!!)
        assertTrue(omittedCaps.duplexSupported)
        assertTrue(omittedCaps.sidesSupported.isEmpty())
        assertTrue(omittedCaps.supportsSides(DuplexMode.LONG_EDGE.ippValue))

        val explicitOneSidedBytes = buildCapabilitiesResponseBytes(
            requestId = 89,
            printerName = "Simplex Only",
            makeModel = "Simplex",
            formats = listOf("application/pdf"),
            markers = emptyList(),
            duplexSides = listOf("one-sided")
        )
        val oneSidedCaps = IppCodec.parseCapabilities(IppCodec.parseResponse(explicitOneSidedBytes)!!)
        assertFalse(oneSidedCaps.duplexSupported)
        assertEquals(listOf("one-sided"), oneSidedCaps.sidesSupported)
        assertFalse(oneSidedCaps.supportsSides(DuplexMode.LONG_EDGE.ippValue))
    }
}
