package io.openprint.engine.raster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class PageFormatSniffTest {

    @Test
    fun sniffsPdfImagesTextAndOfficeMagicAccurately() {
        assertEquals(
            PageRenderer.SniffedType.PDF,
            PageRenderer.sniffSourceKind("%PDF-1.7\n...".toByteArray(), "application/octet-stream", "doc123")
        )
        assertEquals(
            PageRenderer.SniffedType.PDF,
            PageRenderer.sniffSourceKind(ByteArray(32) { 0x20 } + "%PDF-1.4\n".toByteArray(), null, "offset.bin")
        )
        assertEquals(
            PageRenderer.SniffedType.IMAGE,
            PageRenderer.sniffSourceKind(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()), null, "photo")
        )
        assertEquals(
            PageRenderer.SniffedType.IMAGE,
            PageRenderer.sniffSourceKind(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A), null, "scan")
        )
        assertEquals(
            PageRenderer.SniffedType.IMAGE,
            PageRenderer.sniffSourceKind("GIF89a...".toByteArray(StandardCharsets.US_ASCII), null, "anim")
        )
        assertEquals(
            PageRenderer.SniffedType.IMAGE,
            PageRenderer.sniffSourceKind(byteArrayOf('B'.code.toByte(), 'M'.code.toByte(), 0, 0), null, "bmp")
        )
        assertEquals(
            PageRenderer.SniffedType.IMAGE,
            PageRenderer.sniffSourceKind("RIFF....WEBP".toByteArray(StandardCharsets.US_ASCII), null, "pic")
        )
        assertEquals(
            PageRenderer.SniffedType.IMAGE,
            PageRenderer.sniffSourceKind("....ftypheic...".toByteArray(StandardCharsets.US_ASCII), null, "IMG_001")
        )
        assertEquals(
            PageRenderer.SniffedType.IMAGE,
            PageRenderer.sniffSourceKind("....ftypavif...".toByteArray(StandardCharsets.US_ASCII), null, "IMG_002")
        )
        assertEquals(
            PageRenderer.SniffedType.IMAGE,
            PageRenderer.sniffSourceKind(byteArrayOf('I'.code.toByte(), 'I'.code.toByte(), 0x2A, 0x00), null, "scan_le")
        )
        assertEquals(
            PageRenderer.SniffedType.IMAGE,
            PageRenderer.sniffSourceKind(byteArrayOf('M'.code.toByte(), 'M'.code.toByte(), 0x00, 0x2A), null, "scan_be")
        )
        assertEquals(
            PageRenderer.SniffedType.ARCHIVE_OR_OFFICE,
            PageRenderer.sniffSourceKind(byteArrayOf(0x50, 0x4B, 0x03, 0x04), null, "report.docx")
        )
        assertEquals(
            PageRenderer.SniffedType.ARCHIVE_OR_OFFICE,
            PageRenderer.sniffSourceKind(byteArrayOf(0x50, 0x4B, 0x07, 0x08), null, "spanned")
        )
        assertEquals(
            PageRenderer.SniffedType.ARCHIVE_OR_OFFICE,
            PageRenderer.sniffSourceKind(
                byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte()),
                null,
                "legacy.doc"
            )
        )
        assertEquals(
            PageRenderer.SniffedType.ARCHIVE_OR_OFFICE,
            PageRenderer.sniffSourceKind(
                byteArrayOf(0x00, 0x01, 0x02, 0x03),
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "doc"
            )
        )
        assertEquals(
            PageRenderer.SniffedType.TEXT,
            PageRenderer.sniffSourceKind("Invoice #104\nTotal: 42.00\n".toByteArray(), "text/plain", "notes.txt")
        )
        assertEquals(
            PageRenderer.SniffedType.TEXT,
            PageRenderer.sniffSourceKind(
                byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "UTF-8 BOM text".toByteArray(),
                null,
                "notes"
            )
        )
        val utf16LeBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hello".toByteArray(StandardCharsets.UTF_16LE)
        val utf16BeBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "Hello".toByteArray(StandardCharsets.UTF_16BE)
        assertEquals(PageRenderer.SniffedType.TEXT, PageRenderer.sniffSourceKind(utf16LeBom, null, "win.bin"))
        assertEquals(PageRenderer.SniffedType.TEXT, PageRenderer.sniffSourceKind(utf16BeBom, null, "mac.bin"))

        assertEquals(PageRenderer.SniffedType.UNKNOWN, PageRenderer.sniffSourceKind(ByteArray(0), null, "empty"))
        assertEquals(
            PageRenderer.SniffedType.UNKNOWN,
            PageRenderer.sniffSourceKind(byteArrayOf(0x00, 0x01, 0x02, 0x03, 0x00), null, "blob.bin")
        )
    }

    @Test
    fun paginatesMultiPageTextAndBoundsSafely() {
        val sample = (1..110).joinToString("\r\n") { "Line $it: Epson EcoTank test print line" }
        val pages = PageRenderer.paginateText(sample, maxCharsPerLine = 60, linesPerPage = 40)
        assertEquals(3, pages.size)
        assertTrue(pages.first().contains("Line 1:"))
        assertTrue(pages.last().contains("Line 110:"))

        val longLine = "A".repeat(125)
        val wrapped = PageRenderer.paginateText(longLine, maxCharsPerLine = 50, linesPerPage = 2)
        assertEquals(2, wrapped.size)
        assertEquals("${"A".repeat(50)}\n${"A".repeat(50)}", wrapped[0])
        assertEquals("A".repeat(25), wrapped[1])

        assertEquals(listOf(""), PageRenderer.paginateText("   \r\n  "))

        // Non-positive column/line limits must clamp to >= 1 and never loop infinitely
        val clamped = PageRenderer.paginateText("abc", maxCharsPerLine = 0, linesPerPage = -3)
        assertEquals(listOf("a", "b", "c"), clamped)
    }

    @Test
    fun verifiesOfficeDocumentFormatSupportAndLegacyRejection() {
        assertTrue(io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat("resume.docx"))
        assertTrue(io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat("Report_2026.DOCX"))
        assertTrue(io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat("budget.xlsx"))
        assertTrue(io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat("presentation.pptx"))

        org.junit.Assert.assertFalse(io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat("legacy.doc"))
        org.junit.Assert.assertFalse(io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat("legacy.xls"))
        org.junit.Assert.assertFalse(io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat("legacy.ppt"))
        org.junit.Assert.assertFalse(io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat("document.pdf"))
        org.junit.Assert.assertFalse(io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat("notes.txt"))

        val tempFile = java.io.File.createTempFile("legacy", ".doc").apply {
            writeBytes(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte()))
            deleteOnExit()
        }
        val tempDir = java.io.File(System.getProperty("java.io.tmpdir") ?: ".")

        var legacyCaught = false
        try {
            io.openprint.engine.office.OfficeDocumentConverter.convertOfficeToPdf(tempFile, tempDir, "legacy.doc")
        } catch (e: IllegalArgumentException) {
            legacyCaught = true
            assertTrue(e.message?.contains("Legacy binary format") == true)
        }
        assertTrue("Legacy doc format should throw informative exception", legacyCaught)
    }
}
