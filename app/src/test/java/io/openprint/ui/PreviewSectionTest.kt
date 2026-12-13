package io.openprint.ui

import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.PageOrientation
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrinterCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewSectionTest {

    @Test
    fun previewAspectRatioStaysWithinReasonableRangeAcrossAllPaperSizesAndOrientations() {
        val testSizes = listOf(
            PaperSize.A4,
            PaperSize.LETTER,
            PaperSize.PHOTO_4X6,
            PaperSize.CD_DVD,
            PaperSize.A5,
            PaperSize.LEGAL,
            PaperSize.PHOTO_5X7
        )

        for (paper in testSizes) {
            for (orientation in PageOrientation.entries) {
                val ratio = MainActivity.previewAspectRatio(paper, orientation)
                assertTrue(
                    "Ratio $ratio for paper $paper and orientation $orientation should be in 0.4f..2.5f",
                    ratio in 0.4f..2.5f
                )
            }
        }
    }

    @Test
    fun previewAspectRatioReflectsPortraitVsLandscapeInversion() {
        val a4Portrait = MainActivity.previewAspectRatio(PaperSize.A4, PageOrientation.PORTRAIT)
        val a4Landscape = MainActivity.previewAspectRatio(PaperSize.A4, PageOrientation.LANDSCAPE)
        assertTrue("A4 portrait aspect ratio should be < 1.0f (taller than wide)", a4Portrait < 1.0f)
        assertTrue("A4 landscape aspect ratio should be > 1.0f (wider than tall)", a4Landscape > 1.0f)
        assertEquals(1f / a4Portrait, a4Landscape, 0.05f)

        val cdDvdPortrait = MainActivity.previewAspectRatio(PaperSize.CD_DVD, PageOrientation.PORTRAIT)
        val cdDvdLandscape = MainActivity.previewAspectRatio(PaperSize.CD_DVD, PageOrientation.LANDSCAPE)
        assertEquals("CD/DVD is square (120x120mm), ratio should be 1.0f", 1.0f, cdDvdPortrait, 0.01f)
        assertEquals("CD/DVD is square (120x120mm), ratio should be 1.0f", 1.0f, cdDvdLandscape, 0.01f)

        val photoPortrait = MainActivity.previewAspectRatio(PaperSize.PHOTO_4X6, PageOrientation.PORTRAIT)
        val photoLandscape = MainActivity.previewAspectRatio(PaperSize.PHOTO_4X6, PageOrientation.LANDSCAPE)
        assertTrue("4x6 Photo portrait ratio should be < 1.0f", photoPortrait < 1.0f)
        assertTrue("4x6 Photo landscape ratio should be > 1.0f", photoLandscape > 1.0f)
    }

    @Test
    fun clampPageIndexHandlesSingleAndMultiPageBoundaries() {
        // Multi-page document (5 pages -> indices 0..4)
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = 0, pageCount = 5))
        assertEquals(2, MainActivity.clampPageIndex(pageIndex = 2, pageCount = 5))
        assertEquals(4, MainActivity.clampPageIndex(pageIndex = 4, pageCount = 5))
        // Clamping underflow and overflow
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = -1, pageCount = 5))
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = -10, pageCount = 5))
        assertEquals(4, MainActivity.clampPageIndex(pageIndex = 5, pageCount = 5))
        assertEquals(4, MainActivity.clampPageIndex(pageIndex = 99, pageCount = 5))

        // Single-page document (1 page -> index 0 only)
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = 0, pageCount = 1))
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = 1, pageCount = 1))
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = -1, pageCount = 1))
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = 42, pageCount = 1))

        // Empty or invalid page count safely clamps to 0
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = 0, pageCount = 0))
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = 3, pageCount = 0))
        assertEquals(0, MainActivity.clampPageIndex(pageIndex = -2, pageCount = -1))
    }

    @Test
    fun sanitizeDisplayFileNameCleansSpecialCharactersAndEnforcesBounds() {
        assertEquals("document.pdf", MainActivity.sanitizeDisplayFileName("document.pdf"))
        assertEquals("my_invoice_2026.pdf", MainActivity.sanitizeDisplayFileName("my invoice 2026.pdf"))
        assertEquals("Doc_________.pdf", MainActivity.sanitizeDisplayFileName("Doc<>:\"/\\|?*.pdf"))
        assertEquals("report.pdf", MainActivity.sanitizeDisplayFileName("   report.pdf   "))

        // Null and blank handling
        assertNull(MainActivity.sanitizeDisplayFileName(null))
        assertNull(MainActivity.sanitizeDisplayFileName(""))
        assertNull(MainActivity.sanitizeDisplayFileName("   "))

        // 60-character length truncation
        val longName = "A".repeat(100) + ".pdf"
        val sanitized = MainActivity.sanitizeDisplayFileName(longName)
        assertNotNull(sanitized)
        assertEquals(60, sanitized!!.length)
    }

    @Test
    fun fallbackNameFromSegmentExtractsTerminalSegmentOrDefault() {
        assertEquals("Selected Document", MainActivity.fallbackNameFromSegment(null))
        assertEquals("Selected Document", MainActivity.fallbackNameFromSegment(""))
        assertEquals("Selected Document", MainActivity.fallbackNameFromSegment("   "))
        assertEquals("Selected Document", MainActivity.fallbackNameFromSegment("///"))

        assertEquals("invoice.pdf", MainActivity.fallbackNameFromSegment("invoice.pdf"))
        assertEquals("receipt.pdf", MainActivity.fallbackNameFromSegment("documents/subfolder/receipt.pdf"))
        assertEquals("photo.jpg", MainActivity.fallbackNameFromSegment("  images/photo.jpg  "))
    }

    @Test
    fun formatSignedIntAndClampOptionsWorkCorrectly() {
        assertEquals("+15", MainActivity.formatSignedInt(15))
        assertEquals("0", MainActivity.formatSignedInt(0))
        assertEquals("-20", MainActivity.formatSignedInt(-20))

        val baseOptions = PrintJobOptions(copies = 10, colorMode = ColorMode.COLOR, duplexMode = DuplexMode.LONG_EDGE)
        val monoSimplexCaps = PrinterCapabilities(colorSupported = false, duplexSupported = false, maxCopies = 5)
        val clamped = MainActivity.clampOptionsToCapabilities(baseOptions, monoSimplexCaps)

        assertEquals(5, clamped.copies)
        assertEquals(ColorMode.MONOCHROME, clamped.colorMode)
        assertEquals(DuplexMode.SIMPLEX, clamped.duplexMode)
    }

    @Test
    fun printOptionsSaverListRoundtripPreservesPreviewState() {
        val original = PrintJobOptions(
            jobName = "Test Blueprint",
            copies = 3,
            paperSize = PaperSize.PHOTO_4X6,
            colorMode = ColorMode.COLOR,
            duplexMode = DuplexMode.SIMPLEX,
            orientation = PageOrientation.LANDSCAPE,
            rotationDegrees = 90,
            brightness = 10,
            contrast = -5,
            saturation = 15
        )
        val saved = MainActivity.saveOptionsToList(original)
        val restored = MainActivity.restoreOptionsFromList(saved)

        assertEquals(original.jobName, restored.jobName)
        assertEquals(original.copies, restored.copies)
        assertEquals(original.paperSize, restored.paperSize)
        assertEquals(original.colorMode, restored.colorMode)
        assertEquals(original.duplexMode, restored.duplexMode)
        assertEquals(original.orientation, restored.orientation)
        assertEquals(original.rotationDegrees, restored.rotationDegrees)
        assertEquals(original.brightness, restored.brightness)
        assertEquals(original.contrast, restored.contrast)
        assertEquals(original.saturation, restored.saturation)
    }

    @Test
    fun canFlipDuplexSheetOnlyAllowsFlipWhenOppositeSideExists() {
        // Simplex mode can never flip
        assertEquals(false, MainActivity.canFlipDuplexSheet(pageIndex = 0, pageCount = 3, isDuplex = false))
        assertEquals(false, MainActivity.canFlipDuplexSheet(pageIndex = 1, pageCount = 3, isDuplex = false))

        // Single page in duplex cannot flip
        assertEquals(false, MainActivity.canFlipDuplexSheet(pageIndex = 0, pageCount = 1, isDuplex = true))

        // 3-page document in duplex:
        // Page 0 (Sheet 1 Front) -> Page 1 exists (Sheet 1 Back) -> can flip
        assertEquals(true, MainActivity.canFlipDuplexSheet(pageIndex = 0, pageCount = 3, isDuplex = true))
        // Page 1 (Sheet 1 Back) -> Page 0 exists (Sheet 1 Front) -> can flip
        assertEquals(true, MainActivity.canFlipDuplexSheet(pageIndex = 1, pageCount = 3, isDuplex = true))
        // Page 2 (Sheet 2 Front, last page of 3) -> Page 3 (Sheet 2 Back) DOES NOT exist -> cannot flip!
        assertEquals(false, MainActivity.canFlipDuplexSheet(pageIndex = 2, pageCount = 3, isDuplex = true))

        // 4-page document in duplex: Sheet 2 has both front (Page 2) and back (Page 3)
        assertEquals(true, MainActivity.canFlipDuplexSheet(pageIndex = 2, pageCount = 4, isDuplex = true))
        assertEquals(true, MainActivity.canFlipDuplexSheet(pageIndex = 3, pageCount = 4, isDuplex = true))
    }

    @Test
    fun canPrintDocumentRequiresValidRangeAndPositiveOutputPages() {
        assertEquals(true, MainActivity.canPrintDocument(hasPrinter = true, hasDoc = true, outputPageCount = 3, pageRangeSpec = "", totalPages = 3))
        assertEquals(true, MainActivity.canPrintDocument(hasPrinter = true, hasDoc = true, outputPageCount = 2, pageRangeSpec = "1-2", totalPages = 3))

        // Invalid output page count or syntax disables printing
        assertEquals(false, MainActivity.canPrintDocument(hasPrinter = true, hasDoc = true, outputPageCount = 0, pageRangeSpec = "", totalPages = 3))
        assertEquals(false, MainActivity.canPrintDocument(hasPrinter = true, hasDoc = true, outputPageCount = 3, pageRangeSpec = "abc", totalPages = 3))
        assertEquals(false, MainActivity.canPrintDocument(hasPrinter = true, hasDoc = true, outputPageCount = 2, pageRangeSpec = "1-10", totalPages = 3))

        // Missing printer or doc disables printing
        assertEquals(false, MainActivity.canPrintDocument(hasPrinter = false, hasDoc = true, outputPageCount = 3, pageRangeSpec = "", totalPages = 3))
        assertEquals(false, MainActivity.canPrintDocument(hasPrinter = true, hasDoc = false, outputPageCount = 3, pageRangeSpec = "", totalPages = 3))
    }
}
