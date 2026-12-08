package io.openprint.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ThemeAndHapticsTest {

    @Test
    fun studioDarkColorsMatchDarkroomNightPaletteSpecification() {
        assertEquals(Color(0xFF12161A), StudioDarkColors.paperCanvas)
        assertEquals(Color(0xFF1B2228), StudioDarkColors.sheetSurface)
        assertEquals(Color(0xFF242D35), StudioDarkColors.matteWell)
        assertEquals(Color(0xFF323D47), StudioDarkColors.hairline)
        assertEquals(Color(0xFFF5F2EA), StudioDarkColors.inkPrimary)
        assertEquals(Color(0xFF9BA5B0), StudioDarkColors.inkMuted)
        assertEquals(Color(0xFF919CA8), StudioDarkColors.inkSubtle)
        assertEquals(Color(0xFFE07048), StudioDarkColors.accentPress)
        assertEquals(Color(0xFF3D241C), StudioDarkColors.accentPressSoft)
        assertEquals(Color(0xFFF9A488), StudioDarkColors.accentPressInk)
        assertEquals(Color(0xFF34A87C), StudioDarkColors.readyPine)
        assertEquals(Color(0xFF1B362C), StudioDarkColors.readyPineSoft)
        assertEquals(Color(0xFFF27A6F), StudioDarkColors.alertVenetian)
        assertEquals(Color(0xFF3D1F1C), StudioDarkColors.alertVenetianSoft)
        assertTrue(StudioDarkColors.isDark)
    }

    @Test
    fun studioLightColorsMatchPaperStudioSpecification() {
        assertEquals(Color(0xFFF6F2EA), StudioLightColors.paperCanvas)
        assertEquals(Color(0xFFFCF9F4), StudioLightColors.sheetSurface)
        assertEquals(Color(0xFFECE6DA), StudioLightColors.matteWell)
        assertEquals(Color(0xFFD8D0C1), StudioLightColors.hairline)
        assertEquals(Color(0xFF18222C), StudioLightColors.inkPrimary)
        assertEquals(Color(0xFF4F5A65), StudioLightColors.inkMuted)
        assertEquals(Color(0xFF595F66), StudioLightColors.inkSubtle)
        assertEquals(Color(0xFFBA522B), StudioLightColors.accentPress)
        assertEquals(Color(0xFFF3E2DA), StudioLightColors.accentPressSoft)
        assertEquals(Color(0xFF8C391A), StudioLightColors.accentPressInk)
        assertEquals(Color(0xFF236B52), StudioLightColors.readyPine)
        assertEquals(Color(0xFFE1EFEA), StudioLightColors.readyPineSoft)
        assertEquals(Color(0xFFA6342A), StudioLightColors.alertVenetian)
        assertEquals(Color(0xFFF6E3E1), StudioLightColors.alertVenetianSoft)
        assertTrue(!StudioLightColors.isDark)
    }

    @Test
    fun studioPaletteExposesStaticColorSets() {
        assertEquals(StudioLightColors, StudioPalette.Light)
        assertEquals(StudioDarkColors, StudioPalette.Dark)
    }

    @Test
    fun lightThemeMeetsWcagContrastRequirements() {
        val bgCanvas = StudioLightColors.paperCanvas
        val bgSheet = StudioLightColors.sheetSurface

        val primaryOnCanvas = computeContrastRatio(StudioLightColors.inkPrimary, bgCanvas)
        val primaryOnSheet = computeContrastRatio(StudioLightColors.inkPrimary, bgSheet)
        val mutedOnCanvas = computeContrastRatio(StudioLightColors.inkMuted, bgCanvas)
        val accentOnCanvas = computeContrastRatio(StudioLightColors.accentPress, bgCanvas)
        val accentInkOnCanvas = computeContrastRatio(StudioLightColors.accentPressInk, bgCanvas)

        assertTrue("Light InkPrimary on Canvas ($primaryOnCanvas) must be >= 4.5:1", primaryOnCanvas >= 4.5)
        assertTrue("Light InkPrimary on Sheet ($primaryOnSheet) must be >= 4.5:1", primaryOnSheet >= 4.5)
        assertTrue("Light InkMuted on Canvas ($mutedOnCanvas) must be >= 4.5:1", mutedOnCanvas >= 4.5)
        assertTrue("Light AccentPress on Canvas ($accentOnCanvas) must be >= 3.0:1 for graphical UI components", accentOnCanvas >= 3.0)
        assertTrue("Light AccentPressInk on Canvas ($accentInkOnCanvas) must be >= 4.5:1", accentInkOnCanvas >= 4.5)
    }

    @Test
    fun darkThemeMeetsWcagContrastRequirements() {
        val bgCanvas = StudioDarkColors.paperCanvas
        val bgSheet = StudioDarkColors.sheetSurface

        val primaryOnCanvas = computeContrastRatio(StudioDarkColors.inkPrimary, bgCanvas)
        val primaryOnSheet = computeContrastRatio(StudioDarkColors.inkPrimary, bgSheet)
        val mutedOnCanvas = computeContrastRatio(StudioDarkColors.inkMuted, bgCanvas)
        val accentOnCanvas = computeContrastRatio(StudioDarkColors.accentPress, bgCanvas)
        val readyOnCanvas = computeContrastRatio(StudioDarkColors.readyPine, bgCanvas)
        val alertOnCanvas = computeContrastRatio(StudioDarkColors.alertVenetian, bgCanvas)

        assertTrue("Dark InkPrimary on Canvas ($primaryOnCanvas) must be >= 4.5:1", primaryOnCanvas >= 4.5)
        assertTrue("Dark InkPrimary on Sheet ($primaryOnSheet) must be >= 4.5:1", primaryOnSheet >= 4.5)
        assertTrue("Dark InkMuted on Canvas ($mutedOnCanvas) must be >= 4.5:1", mutedOnCanvas >= 4.5)
        assertTrue("Dark AccentPress on Canvas ($accentOnCanvas) must be >= 4.5:1", accentOnCanvas >= 4.5)
        assertTrue("Dark ReadyPine on Canvas ($readyOnCanvas) must be >= 4.5:1", readyOnCanvas >= 4.5)
        assertTrue("Dark AlertVenetian on Canvas ($alertOnCanvas) must be >= 4.5:1", alertOnCanvas >= 4.5)
    }

    @Test
    fun studioHapticsPunctuationDispatchesExpectedTypes() {
        val fake = FakeHapticFeedback()

        StudioHaptics.tick(fake)
        assertEquals(listOf(HapticFeedbackType.TextHandleMove), fake.dispatched)

        fake.clear()
        StudioHaptics.impact(fake)
        assertEquals(listOf(HapticFeedbackType.LongPress), fake.dispatched)

        fake.clear()
        fake.studioTick()
        fake.studioImpact()
        assertEquals(
            listOf(HapticFeedbackType.TextHandleMove, HapticFeedbackType.LongPress),
            fake.dispatched
        )
    }

    @Test
    fun adaptiveIconAndStudioIconDefinitionsExist() {
        val resDir = java.io.File("src/main/res")
        val manifest = java.io.File("src/main/AndroidManifest.xml")
        assertTrue("Manifest must exist", manifest.exists())
        val manifestContent = manifest.readText()
        assertTrue("Manifest must declare @mipmap/ic_launcher", manifestContent.contains("android:icon=\"@mipmap/ic_launcher\""))
        assertTrue("Manifest must declare @mipmap/ic_launcher_round", manifestContent.contains("android:roundIcon=\"@mipmap/ic_launcher_round\""))

        assertTrue("Adaptive icon XML must exist", java.io.File(resDir, "mipmap-anydpi-v26/ic_launcher.xml").exists())
        assertTrue("Adaptive round icon XML must exist", java.io.File(resDir, "mipmap-anydpi-v26/ic_launcher_round.xml").exists())
        assertTrue("Foreground icon drawable must exist", java.io.File(resDir, "drawable/ic_launcher_foreground.xml").exists())
        assertTrue("Monochrome icon drawable must exist", java.io.File(resDir, "drawable/ic_launcher_monochrome.xml").exists())
        assertTrue("Launcher background color must exist", java.io.File(resDir, "values/colors.xml").exists())

        val iconMethods = StudioIcons::class.java.methods.map { it.name }
        assertTrue("StudioIcons must define Scanner", iconMethods.any { it.startsWith("Scanner") })
        assertTrue("StudioIcons must define Printer", iconMethods.any { it.startsWith("Printer") })
    }

    @Test
    fun previewGesturePhysicsCalculatesRubberBandElasticOffsetCorrectly() {
        // Within boundaries: 1:1 direct tracking
        assertEquals(50f, PreviewGesturePhysics.calculateElasticOffset(50f, -100f, 100f), 0.001f)
        assertEquals(-30f, PreviewGesturePhysics.calculateElasticOffset(-30f, -100f, 100f), 0.001f)
        assertEquals(0f, PreviewGesturePhysics.calculateElasticOffset(0f, 0f, 0f), 0.001f)

        // Past upper boundary: bounded elasticity (0.25f)
        val overMax = PreviewGesturePhysics.calculateElasticOffset(140f, -100f, 100f, elasticity = 0.25f)
        assertEquals(110f, overMax, 0.001f)

        // Past lower boundary: bounded elasticity (0.25f)
        val underMin = PreviewGesturePhysics.calculateElasticOffset(-140f, -100f, 100f, elasticity = 0.25f)
        assertEquals(-110f, underMin, 0.001f)
    }

    @Test
    fun previewGesturePhysicsCalculatesRubberBandElasticScaleCorrectly() {
        // Within boundaries: 1:1 scale tracking
        assertEquals(2.5f, PreviewGesturePhysics.calculateElasticScale(2.5f, 1f, 5f), 0.001f)
        assertEquals(1.0f, PreviewGesturePhysics.calculateElasticScale(1.0f, 1f, 5f), 0.001f)

        // Pinch below 1.0f: resistance dampening
        val pinchedBelow = PreviewGesturePhysics.calculateElasticScale(0.6f, 1.0f, 5.0f, elasticity = 0.25f)
        assertEquals(0.9f, pinchedBelow, 0.001f)

        // Zoom above 5.0f: resistance dampening
        val zoomedAbove = PreviewGesturePhysics.calculateElasticScale(6.0f, 1.0f, 5.0f, elasticity = 0.25f)
        assertEquals(5.25f, zoomedAbove, 0.001f)
    }

    @Test
    fun previewGesturePhysicsCalculatesMaxPanOffsetProportionalToScale() {
        // At 1.0x (unzoomed): max pan is zero
        val (zeroX, zeroY) = PreviewGesturePhysics.maxPanOffset(1.0f)
        assertEquals(0f, zeroX, 0.001f)
        assertEquals(0f, zeroY, 0.001f)

        // At 2.0x zoom: base max is 600f, 800f
        val (twoX, twoY) = PreviewGesturePhysics.maxPanOffset(2.0f)
        assertEquals(600f, twoX, 0.001f)
        assertEquals(800f, twoY, 0.001f)

        // At 2.5x double-tap zoom: max is 1.5 * base
        val (doubleTapX, doubleTapY) = PreviewGesturePhysics.maxPanOffset(2.5f)
        assertEquals(900f, doubleTapX, 0.001f)
        assertEquals(1200f, doubleTapY, 0.001f)
    }

    private class FakeHapticFeedback : HapticFeedback {
        val dispatched = mutableListOf<HapticFeedbackType>()

        override fun performHapticFeedback(feedbackConstant: HapticFeedbackType) {
            dispatched.add(feedbackConstant)
        }

        fun clear() {
            dispatched.clear()
        }
    }

    private fun computeRelativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val v = channel.toDouble()
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }

        val r = linearize(color.red)
        val g = linearize(color.green)
        val b = linearize(color.blue)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun computeContrastRatio(fg: Color, bg: Color): Double {
        val l1 = computeRelativeLuminance(fg)
        val l2 = computeRelativeLuminance(bg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
