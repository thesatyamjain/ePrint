package io.openprint.engine.raster

import io.openprint.engine.model.MaintenanceAction
import io.openprint.engine.model.PageLayoutMode
import io.openprint.engine.model.PageOrientation
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PrintJobOptions
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLayoutTest {

    @Test
    fun parsesPageRangesWithOrderDuplicatesAndBounds() {
        assertEquals(listOf(0, 1, 2, 3, 4), PageRenderer.parsePageRange("", 5))
        assertEquals(listOf(0, 1, 2, 3, 4), PageRenderer.parsePageRange("   ", 5))
        assertEquals(emptyList<Int>(), PageRenderer.parsePageRange("", 0))

        assertEquals(
            listOf(0, 1, 2, 4, 7, 6, 5),
            PageRenderer.parsePageRange("1-3, 5, 8-6", 10)
        )
        assertEquals(
            listOf(0, 1, 2, 3),
            PageRenderer.parsePageRange("1-3, 2-4, 1", 6)
        )
        assertEquals(
            listOf(3, 4),
            PageRenderer.parsePageRange("4-10", 5)
        )
        assertEquals(emptyList<Int>(), PageRenderer.parsePageRange("99", 5))
        assertEquals(emptyList<Int>(), PageRenderer.parsePageRange("0", 5))
        assertEquals(emptyList<Int>(), PageRenderer.parsePageRange("8-12", 5))

        // Syntactically invalid specs return empty list (never silently print all pages)
        assertEquals(emptyList<Int>(), PageRenderer.parsePageRange("abc", 4))
        assertEquals(emptyList<Int>(), PageRenderer.parsePageRange("1-2-3", 4))
        assertEquals(emptyList<Int>(), PageRenderer.parsePageRange("-2", 4))
        assertEquals(emptyList<Int>(), PageRenderer.parsePageRange("1,", 4))

        assertEquals(listOf(2, 3, 4), PageRenderer.parsePageRange("3-", 5))
        assertEquals(listOf(0, 3, 4), PageRenderer.parsePageRange("1, 4-", 5))
        assertEquals(emptyList<Int>(), PageRenderer.parsePageRange("6-", 5))
        assertTrue(PageRenderer.isValidPageRangeSpec("3-", 5))
        assertTrue(PageRenderer.isValidPageRangeSpec("1, 4-", 5))
        assertFalse(PageRenderer.isValidPageRangeSpec("6-", 5))
        assertFalse(PageRenderer.isValidPageRangeSpec("0-", 5))

        assertTrue(PageRenderer.isValidPageRangeSpec("", 5))
        assertTrue(PageRenderer.isValidPageRangeSpec("1-3, 5, 8-6", 8))
        assertFalse(PageRenderer.isValidPageRangeSpec("1-10", 5))
        assertFalse(PageRenderer.isValidPageRangeSpec("0", 5))
        assertFalse(PageRenderer.isValidPageRangeSpec("abc", 5))
        assertFalse(PageRenderer.isValidPageRangeSpec("1,", 5))
    }

    @Test
    fun computesOutputPageCountsAcrossLayoutModes() {
        assertEquals(0, PageRenderer.computeOutputPageCount(0, PageLayoutMode.STANDARD))
        assertEquals(1, PageRenderer.computeOutputPageCount(1, PageLayoutMode.STANDARD))
        assertEquals(5, PageRenderer.computeOutputPageCount(5, PageLayoutMode.STANDARD))

        assertEquals(1, PageRenderer.computeOutputPageCount(1, PageLayoutMode.TWO_UP))
        assertEquals(1, PageRenderer.computeOutputPageCount(2, PageLayoutMode.TWO_UP))
        assertEquals(2, PageRenderer.computeOutputPageCount(3, PageLayoutMode.TWO_UP))
        assertEquals(2, PageRenderer.computeOutputPageCount(4, PageLayoutMode.TWO_UP))

        assertEquals(1, PageRenderer.computeOutputPageCount(1, PageLayoutMode.FOUR_UP))
        assertEquals(1, PageRenderer.computeOutputPageCount(4, PageLayoutMode.FOUR_UP))
        assertEquals(2, PageRenderer.computeOutputPageCount(5, PageLayoutMode.FOUR_UP))
        assertEquals(2, PageRenderer.computeOutputPageCount(8, PageLayoutMode.FOUR_UP))

        assertEquals(1, PageRenderer.computeOutputPageCount(1, PageLayoutMode.ID_CARD_2IN1))
        assertEquals(1, PageRenderer.computeOutputPageCount(2, PageLayoutMode.ID_CARD_2IN1))
        assertEquals(2, PageRenderer.computeOutputPageCount(3, PageLayoutMode.ID_CARD_2IN1))

        assertEquals(1, PageRenderer.computeOutputPageCount(1, PageLayoutMode.PASSPORT_GRID))
        assertEquals(3, PageRenderer.computeOutputPageCount(3, PageLayoutMode.PASSPORT_GRID))
    }

    @Test
    fun buildsColorAdjustmentMatrixAndClampsInputs() {
        assertNull(PageRenderer.buildColorAdjustmentArray(0, 0, 0))

        val bright = PageRenderer.buildColorAdjustmentArray(25, 0, 0)
        assertNotNull(bright)
        assertEquals(20, bright!!.size)
        assertEquals(50f, bright[4], 0.01f)
        assertEquals(50f, bright[9], 0.01f)
        assertEquals(50f, bright[14], 0.01f)
        assertEquals(1f, bright[18], 0.001f)

        // Clamping beyond -50..50 matches +/-50
        assertArrayEquals(
            PageRenderer.buildColorAdjustmentArray(50, -50, 50),
            PageRenderer.buildColorAdjustmentArray(120, -90, 99),
            0.0001f
        )

        // Saturation -50 produces grayscale luminance row weights
        val mono = PageRenderer.buildColorAdjustmentArray(0, 0, -50)!!
        assertEquals(0.213f, mono[0], 0.001f)
        assertEquals(0.715f, mono[1], 0.001f)
        assertEquals(0.072f, mono[2], 0.001f)
        assertEquals(0.213f, mono[5], 0.001f)
        assertEquals(0.715f, mono[6], 0.001f)
        assertEquals(0.072f, mono[7], 0.001f)

        // Contrast preserves midpoint 128: scale * 128 + offset == 128
        val contrastOnly = PageRenderer.buildColorAdjustmentArray(0, 30, 0)!!
        assertEquals(128f, contrastOnly[0] * 128f + contrastOnly[4], 0.01f)
        assertTrue(contrastOnly.all { it.isFinite() })
    }

    @Test
    fun computesEffectivePaperSizeUnderOrientations() {
        val portraitW = PaperSize.A4.effectiveWidth(300, PageOrientation.PORTRAIT)
        val portraitH = PaperSize.A4.effectiveHeight(300, PageOrientation.PORTRAIT)
        assertEquals(PaperSize.A4.pixelWidth(300), portraitW)
        assertEquals(PaperSize.A4.pixelHeight(300), portraitH)
        assertTrue(portraitW < portraitH)

        val landscapeW = PaperSize.A4.effectiveWidth(300, PageOrientation.LANDSCAPE)
        val landscapeH = PaperSize.A4.effectiveHeight(300, PageOrientation.LANDSCAPE)
        assertEquals(portraitH, landscapeW)
        assertEquals(portraitW, landscapeH)
        assertTrue(landscapeW > landscapeH)

        assertEquals(PaperSize.LETTER.pixelWidth(300), PaperSize.LETTER.effectiveWidth(300, PageOrientation.AUTO))
        assertEquals(PaperSize.LETTER.pixelHeight(300), PaperSize.LETTER.effectiveHeight(300, PageOrientation.AUTO))

        val (previewW, previewH) = PageRenderer.effectivePixelSize(
            paperSize = PaperSize.A4,
            dpi = 300,
            orientation = PageOrientation.LANDSCAPE,
            maxEdgePx = 760
        )
        assertEquals(760, previewW)
        assertTrue(previewH in 500..600)
    }

    @Test
    fun computesNonOverlappingGridSlotsForAllLayoutModes() {
        val a4W = PaperSize.A4.effectiveWidth(300, PageOrientation.PORTRAIT)
        val a4H = PaperSize.A4.effectiveHeight(300, PageOrientation.PORTRAIT)

        val stdSlots = PageRenderer.computeGridSlots(a4W, a4H, PageLayoutMode.STANDARD)
        assertEquals(1, stdSlots.size)
        assertEquals(a4W.toFloat(), stdSlots[0].width, 0.1f)
        assertEquals(a4H.toFloat(), stdSlots[0].height, 0.1f)

        val twoUpPortrait = PageRenderer.computeGridSlots(a4W, a4H, PageLayoutMode.TWO_UP)
        assertEquals(2, twoUpPortrait.size)
        assertTrue(twoUpPortrait[0].bottom < twoUpPortrait[1].top)
        assertAllWithinSheet(twoUpPortrait, a4W, a4H)

        val twoUpLandscape = PageRenderer.computeGridSlots(a4H, a4W, PageLayoutMode.TWO_UP)
        assertEquals(2, twoUpLandscape.size)
        assertTrue(twoUpLandscape[0].right < twoUpLandscape[1].left)
        assertAllWithinSheet(twoUpLandscape, a4H, a4W)

        val fourUp = PageRenderer.computeGridSlots(a4W, a4H, PageLayoutMode.FOUR_UP)
        assertEquals(4, fourUp.size)
        assertAllWithinSheet(fourUp, a4W, a4H)
        assertAllDisjoint(fourUp)

        val idSlots = PageRenderer.computeGridSlots(
            a4W,
            a4H,
            PageLayoutMode.ID_CARD_2IN1,
            PaperSize.A4.widthMm.toFloat(),
            PaperSize.A4.heightMm.toFloat()
        )
        assertEquals(2, idSlots.size)
        assertAllWithinSheet(idSlots, a4W, a4H)
        assertAllDisjoint(idSlots)
        val idAspect = idSlots[0].width / idSlots[0].height
        assertEquals(85.6f / 54.0f, idAspect, 0.02f)

        val passportA4 = PageRenderer.computeGridSlots(
            a4W,
            a4H,
            PageLayoutMode.PASSPORT_GRID,
            PaperSize.A4.widthMm.toFloat(),
            PaperSize.A4.heightMm.toFloat()
        )
        assertTrue(passportA4.size >= 20)
        assertAllWithinSheet(passportA4, a4W, a4H)
        assertAllDisjoint(passportA4)
        assertEquals(35f / 45f, passportA4[0].width / passportA4[0].height, 0.02f)

        // Small 4x6 Photo paper in landscape should fit 6 (3x2) 35x45mm tiles cleanly
        val photoW = PaperSize.PHOTO_4X6.effectiveWidth(300, PageOrientation.LANDSCAPE)
        val photoH = PaperSize.PHOTO_4X6.effectiveHeight(300, PageOrientation.LANDSCAPE)
        val passport4x6 = PageRenderer.computeGridSlots(
            photoW,
            photoH,
            PageLayoutMode.PASSPORT_GRID,
            PaperSize.PHOTO_4X6.widthMm.toFloat(),
            PaperSize.PHOTO_4X6.heightMm.toFloat()
        )
        assertEquals(6, passport4x6.size)
        assertAllWithinSheet(passport4x6, photoW, photoH)
        assertAllDisjoint(passport4x6)
    }

    @Test
    fun preservesBackwardsCompatibleDefaultsAndExtendedMaintenanceEnum() {
        val defaults = PrintJobOptions()
        assertEquals("", defaults.pageRangeSpec)
        assertEquals(PageOrientation.AUTO, defaults.orientation)
        assertEquals(PageLayoutMode.STANDARD, defaults.layoutMode)
        assertEquals(0, defaults.rotationDegrees)
        assertEquals(0, defaults.brightness)
        assertEquals(0, defaults.contrast)
        assertEquals(0, defaults.saturation)

        assertTrue(MaintenanceAction.POWER_CLEAN in MaintenanceAction.entries)
        assertTrue(MaintenanceAction.PRINTHEAD_ALIGNMENT in MaintenanceAction.entries)
    }

    private fun assertAllWithinSheet(slots: List<PageRenderer.GridSlot>, sheetW: Int, sheetH: Int) {
        for (slot in slots) {
            assertTrue("left=${slot.left} < 0", slot.left >= -0.1f)
            assertTrue("top=${slot.top} < 0", slot.top >= -0.1f)
            assertTrue("right=${slot.right} > $sheetW", slot.right <= sheetW + 0.1f)
            assertTrue("bottom=${slot.bottom} > $sheetH", slot.bottom <= sheetH + 0.1f)
            assertTrue("width=${slot.width} <= 0", slot.width > 0f)
            assertTrue("height=${slot.height} <= 0", slot.height > 0f)
        }
    }

    private fun assertAllDisjoint(slots: List<PageRenderer.GridSlot>) {
        for (i in slots.indices) {
            for (j in i + 1 until slots.size) {
                val a = slots[i]
                val b = slots[j]
                val separated = a.right <= b.left + 0.1f ||
                    b.right <= a.left + 0.1f ||
                    a.bottom <= b.top + 0.1f ||
                    b.bottom <= a.top + 0.1f
                assertTrue("Slots $i and $j overlap: $a vs $b", separated)
            }
        }
    }
}
