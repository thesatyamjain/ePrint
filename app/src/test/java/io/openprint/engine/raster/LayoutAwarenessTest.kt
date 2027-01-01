package io.openprint.engine.raster

import io.openprint.engine.model.PageLayoutMode
import io.openprint.engine.model.PageOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutAwarenessTest {

    @Test
    fun resolvesAutoOrientationFromDocumentAspectAndRespectsExplicitChoice() {
        assertEquals(PageOrientation.LANDSCAPE, PageRenderer.resolveOrientation(PageOrientation.AUTO, 1.414f))
        assertEquals(PageOrientation.PORTRAIT, PageRenderer.resolveOrientation(PageOrientation.AUTO, 0.707f))
        assertEquals(PageOrientation.PORTRAIT, PageRenderer.resolveOrientation(PageOrientation.AUTO, null))
        assertEquals(PageOrientation.PORTRAIT, PageRenderer.resolveOrientation(PageOrientation.PORTRAIT, 1.5f))
        assertEquals(PageOrientation.LANDSCAPE, PageRenderer.resolveOrientation(PageOrientation.LANDSCAPE, 0.7f))
    }

    @Test
    fun disablesMultiUpForSinglePageAndSuggestsByAspect() {
        val portraitPhoto = PageRenderer.computeLayoutAwareness(
            kind = PageRenderer.SourceKind.IMAGE,
            pageCount = 1,
            contentAspect = 0.75f
        )
        assertEquals(PageLayoutMode.PASSPORT_GRID, portraitPhoto.suggestedMode)
        assertTrue(PageLayoutMode.TWO_UP in portraitPhoto.disabledModes)
        assertTrue(PageLayoutMode.FOUR_UP in portraitPhoto.disabledModes)

        val idCardPhoto = PageRenderer.computeLayoutAwareness(
            kind = PageRenderer.SourceKind.IMAGE,
            pageCount = 1,
            contentAspect = 1.585f
        )
        assertEquals(PageLayoutMode.ID_CARD_2IN1, idCardPhoto.suggestedMode)
    }

    @Test
    fun gatesFourUpForTwoPagesAndEnablesAllForFourPages() {
        val twoPageCardPdf = PageRenderer.computeLayoutAwareness(
            kind = PageRenderer.SourceKind.PDF,
            pageCount = 2,
            contentAspect = 1.58f
        )
        assertEquals(PageLayoutMode.ID_CARD_2IN1, twoPageCardPdf.suggestedMode)
        assertFalse(PageLayoutMode.TWO_UP in twoPageCardPdf.disabledModes)
        assertTrue(PageLayoutMode.FOUR_UP in twoPageCardPdf.disabledModes)

        val fourPagePdf = PageRenderer.computeLayoutAwareness(
            kind = PageRenderer.SourceKind.PDF,
            pageCount = 4,
            contentAspect = 0.707f
        )
        assertEquals(PageLayoutMode.STANDARD, fourPagePdf.suggestedMode)
        assertTrue(fourPagePdf.disabledModes.isEmpty())
        assertNull(fourPagePdf.hint)
    }
}
