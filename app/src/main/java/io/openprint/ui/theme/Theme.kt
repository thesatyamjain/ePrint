package io.openprint.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch

/**
 * Semantic studio color tokens for warm unbleached cotton-paper daylight (#F6F2EA)
 * and authentic darkroom night charcoal (#12161A).
 */
data class StudioColors(
    val paperCanvas: Color,
    val sheetSurface: Color,
    val matteWell: Color,
    val hairline: Color,
    val inkPrimary: Color,
    val inkMuted: Color,
    val inkSubtle: Color,
    val accentPress: Color,
    val accentPressSoft: Color,
    val accentPressInk: Color,
    val readyPine: Color,
    val readyPineSoft: Color,
    val alertVenetian: Color,
    val alertVenetianSoft: Color,
    val scanAccent: Color,
    val scanAccentSoft: Color,
    val scanAccentSurface: Color,
    val scanAccentInk: Color,
    val scanOnAccent: Color,
    val platenSurface: Color = Color(0xFF11161C),
    val platenOverlay: Color = Color(0xB80E141B),
    val platenOverlayStrong: Color = Color(0xE00E141B),
    val platenBorder: Color = Color(0x28FFFFFF),
    val platenBorderStrong: Color = Color(0x38FFFFFF),
    val platenInk: Color = Color(0xFFD2DCE6),
    val platenInkMuted: Color = Color(0x78FFFFFF),
    val platenLaserGlow: Color = Color(0xFFFFD4C4),
    val platenTickMajor: Color = Color(0x52FFFFFF),
    val platenTickMinor: Color = Color(0x26FFFFFF),
    val platenPaperTint: Color = Color(0xFFF6F2EA),
    val isDark: Boolean = false
)

val StudioLightColors = StudioColors(
    paperCanvas = Color(0xFFF6F2EA),
    sheetSurface = Color(0xFFFCF9F4),
    matteWell = Color(0xFFECE6DA),
    hairline = Color(0xFFD8D0C1),
    inkPrimary = Color(0xFF18222C),
    inkMuted = Color(0xFF4F5A65),
    inkSubtle = Color(0xFF595F66),
    accentPress = Color(0xFFBA522B),
    accentPressSoft = Color(0xFFF3E2DA),
    accentPressInk = Color(0xFF8C391A),
    readyPine = Color(0xFF236B52),
    readyPineSoft = Color(0xFFE1EFEA),
    alertVenetian = Color(0xFFA6342A),
    alertVenetianSoft = Color(0xFFF6E3E1),
    scanAccent = Color(0xFF00838F),
    scanAccentSoft = Color(0xFFE0F7FA),
    scanAccentSurface = Color(0xFFEBF7F9),
    scanAccentInk = Color(0xFF006064),
    scanOnAccent = Color.White,
    isDark = false
)

val StudioDarkColors = StudioColors(
    paperCanvas = Color(0xFF12161A),
    sheetSurface = Color(0xFF1B2228),
    matteWell = Color(0xFF242D35),
    hairline = Color(0xFF323D47),
    inkPrimary = Color(0xFFF5F2EA),
    inkMuted = Color(0xFF9BA5B0),
    inkSubtle = Color(0xFF919CA8),
    accentPress = Color(0xFFE07048),
    accentPressSoft = Color(0xFF3D241C),
    accentPressInk = Color(0xFFF9A488),
    readyPine = Color(0xFF34A87C),
    readyPineSoft = Color(0xFF1B362C),
    alertVenetian = Color(0xFFF27A6F),
    alertVenetianSoft = Color(0xFF3D1F1C),
    scanAccent = Color(0xFF00BCD4),
    scanAccentSoft = Color(0xFF102830),
    scanAccentSurface = Color(0xFF14242A),
    scanAccentInk = Color(0xFF80DEEA),
    scanOnAccent = Color(0xFF091418),
    isDark = true
)

val LocalStudioColors = staticCompositionLocalOf { StudioLightColors }

/**
 * Strict 4dp/8dp atelier spacing rhythm and Apple HIG minimum touch target.
 */
object StudioSpacing {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 24.dp
    val xxl: Dp = 32.dp
    val MinTouchTarget: Dp = 44.dp
}

/**
 * Named motion vocabulary: crisp exponential ease-out and low-bouncy hardware springs.
 */
object StudioMotion {
    val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    const val QuickDurationMs: Int = 150
    const val StandardDurationMs: Int = 220

    fun <T> snappySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> settleSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
}

/**
 * Design Read: Warm unbleached cotton-paper canvas (#F6F2EA) daylight paired with
 * authentic darkroom night charcoal (#12161A), single terracotta press accent (#BA522B/#E07048),
 * hairline borders, stated corner-radius scale (8/10/14/20/pill), and strict 4dp/8dp layout rhythm.
 */
object StudioPalette {
    // Static base tokens preserving compatibility across Composable and non-Composable (e.g. Canvas DrawScope) call sites
    val PaperCanvas: Color = StudioLightColors.paperCanvas
    val SheetSurface: Color = StudioLightColors.sheetSurface
    val MatteWell: Color = StudioLightColors.matteWell
    val Hairline: Color = StudioLightColors.hairline

    val InkPrimary: Color = StudioLightColors.inkPrimary
    val InkMuted: Color = StudioLightColors.inkMuted
    val InkSubtle: Color = StudioLightColors.inkSubtle

    val AccentPress: Color = StudioLightColors.accentPress
    val AccentPressSoft: Color = StudioLightColors.accentPressSoft
    val AccentPressInk: Color = StudioLightColors.accentPressInk

    val ReadyPine: Color = StudioLightColors.readyPine
    val ReadyPineSoft: Color = StudioLightColors.readyPineSoft

    val AlertVenetian: Color = StudioLightColors.alertVenetian
    val AlertVenetianSoft: Color = StudioLightColors.alertVenetianSoft

    // Stated corner-radius scale: badges 8dp, controls/inputs 8dp, cards 12dp, sheets 20dp, pills 24dp
    val BadgeRadius: Dp = 8.dp
    val ControlRadius: Dp = 8.dp
    val CardRadius: Dp = 12.dp
    val SheetRadius: Dp = 20.dp
    val PillRadius: Dp = 24.dp

    // Direct access to light and dark definitions
    val Light: StudioColors = StudioLightColors
    val Dark: StudioColors = StudioDarkColors

    /**
     * Active palette tokens for the current theme (light vs darkroom night).
     */
    val current: StudioColors
        @Composable
        get() = LocalStudioColors.current

    val colors: StudioColors
        @Composable
        get() = LocalStudioColors.current

    val isDark: Boolean
        @Composable
        get() = LocalStudioColors.current.isDark
}

/**
 * Composable helper for accessing active StudioColors tokens.
 */
@Composable
fun studioPalette(): StudioColors = LocalStudioColors.current

val StudioLightColorScheme: ColorScheme = lightColorScheme(
    primary = StudioLightColors.accentPress,
    onPrimary = StudioLightColors.sheetSurface,
    primaryContainer = StudioLightColors.accentPressSoft,
    onPrimaryContainer = StudioLightColors.accentPressInk,
    secondary = StudioLightColors.inkPrimary,
    onSecondary = StudioLightColors.sheetSurface,
    secondaryContainer = StudioLightColors.matteWell,
    onSecondaryContainer = StudioLightColors.inkPrimary,
    background = StudioLightColors.paperCanvas,
    onBackground = StudioLightColors.inkPrimary,
    surface = StudioLightColors.sheetSurface,
    onSurface = StudioLightColors.inkPrimary,
    surfaceVariant = StudioLightColors.matteWell,
    onSurfaceVariant = StudioLightColors.inkMuted,
    outline = StudioLightColors.hairline,
    error = StudioLightColors.alertVenetian,
    onError = StudioLightColors.sheetSurface,
    errorContainer = StudioLightColors.alertVenetianSoft,
    onErrorContainer = StudioLightColors.alertVenetian
)

val StudioDarkColorScheme: ColorScheme = darkColorScheme(
    primary = StudioDarkColors.accentPress,
    onPrimary = StudioDarkColors.paperCanvas,
    primaryContainer = StudioDarkColors.accentPressSoft,
    onPrimaryContainer = StudioDarkColors.accentPressInk,
    secondary = StudioDarkColors.inkPrimary,
    onSecondary = StudioDarkColors.paperCanvas,
    secondaryContainer = StudioDarkColors.matteWell,
    onSecondaryContainer = StudioDarkColors.inkPrimary,
    background = StudioDarkColors.paperCanvas,
    onBackground = StudioDarkColors.inkPrimary,
    surface = StudioDarkColors.sheetSurface,
    onSurface = StudioDarkColors.inkPrimary,
    surfaceVariant = StudioDarkColors.matteWell,
    onSurfaceVariant = StudioDarkColors.inkMuted,
    outline = StudioDarkColors.hairline,
    error = StudioDarkColors.alertVenetian,
    onError = StudioDarkColors.paperCanvas,
    errorContainer = StudioDarkColors.alertVenetianSoft,
    onErrorContainer = StudioDarkColors.alertVenetian
)

val StudioColorScheme: ColorScheme get() = StudioLightColorScheme
val DarkStudioColorScheme: ColorScheme get() = StudioDarkColorScheme

private val StudioTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.35).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.25).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum"
    )
)

private val StudioShapes = Shapes(
    small = RoundedCornerShape(StudioPalette.BadgeRadius),
    medium = RoundedCornerShape(StudioPalette.ControlRadius),
    large = RoundedCornerShape(StudioPalette.CardRadius)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenPrintTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme
    val studioColors = if (darkTheme) StudioDarkColors else StudioLightColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity()
            val window = activity?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, view)
                // Match system bar icon contrast to active theme (dark icons on paper daylight, light icons on darkroom night).
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalStudioColors provides studioColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StudioTypography,
            shapes = StudioShapes
        ) {
            CompositionLocalProvider(
                LocalRippleConfiguration provides null,
                content = content
            )
        }
    }
}

/**
 * Traverses context hierarchy to unwrap ContextWrapper and retrieve host Activity.
 */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Enables edge-to-edge drawing with status bar and navigation bar icons
 * matched to the active theme or explicit dark-mode override.
 */
fun ComponentActivity.enableStudioEdgeToEdge(forceDarkMode: Boolean? = null) {
    val statusStyle = when (forceDarkMode) {
        true -> SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        false -> SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        null -> SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
    }
    val navStyle = when (forceDarkMode) {
        true -> SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        false -> SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        null -> SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
    }
    enableEdgeToEdge(statusBarStyle = statusStyle, navigationBarStyle = navStyle)
}

/**
 * Haptics as Punctuation (Appllama Law 10).
 * Selection tick on discrete steps/tabs/toggles; tactile impact on outcome actions.
 */
object StudioHaptics {
    /**
     * Subtle tactile tick for discrete selection, segmented tab switch, or stepper click.
     */
    fun tick(haptic: HapticFeedback) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    /**
     * Tactile confirmation impact for successful print dispatch, destructive action, or outcome completion.
     */
    fun impact(haptic: HapticFeedback) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
}

/**
 * Extension on HapticFeedback for subtle selection tick.
 */
fun HapticFeedback.studioTick() {
    performHapticFeedback(HapticFeedbackType.TextHandleMove)
}

/**
 * Extension on HapticFeedback for positive outcome impact.
 */
fun HapticFeedback.studioImpact() {
    performHapticFeedback(HapticFeedbackType.LongPress)
}

/**
 * Modifier for controls that triggers a subtle tactile tick punctuation on press.
 */
fun Modifier.hapticPress(): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            waitForUpOrCancellation()
        }
    }
}

/**
 * Checks whether system animation duration scale is zero or reduced motion is requested via accessibility.
 */
fun Context.isReducedMotionEnabled(): Boolean {
    return try {
        val durationScale = Settings.Global.getFloat(
            contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f
        )
        val transitionScale = Settings.Global.getFloat(
            contentResolver,
            Settings.Global.TRANSITION_ANIMATION_SCALE,
            1.0f
        )
        durationScale == 0f || transitionScale == 0f
    } catch (_: Exception) {
        false
    }
}

/**
 * Composable query for system reduced motion status.
 */
@Composable
fun isReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.isReducedMotionEnabled() }
}

/**
 * Choreographed dialog entrance ("Nothing appears from nothing").
 * Smoothly scales from 0.95f to 1.0f and fades from 0f to 1f upon entering,
 * respecting system accessibility settings for animation scales.
 */
fun Modifier.dialogEntrance(
    initialScale: Float = 0.95f,
    durationMillis: Int = StudioMotion.StandardDurationMs
): Modifier = composed {
    val isReduced = isReducedMotion()
    val progress = remember { Animatable(if (isReduced) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (!isReduced) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = durationMillis,
                    easing = StudioMotion.EaseOutExpo
                )
            )
        }
    }

    this.graphicsLayer {
        val p = progress.value
        val s = initialScale + (1f - initialScale) * p
        scaleX = s
        scaleY = s
        alpha = p
    }
}

/**
 * Pure physics calculation helper for zoom, pan, and rubber-band elasticity.
 */
object PreviewGesturePhysics {
    /**
     * Calculates rubber-band elastic offset when dragged past physical boundaries.
     * Elasticity is bounded to ~0.25f.
     */
    fun calculateElasticOffset(raw: Float, min: Float, max: Float, elasticity: Float = 0.25f): Float {
        return when {
            raw < min -> min - (min - raw) * elasticity
            raw > max -> max + (raw - max) * elasticity
            else -> raw
        }
    }

    /**
     * Calculates rubber-band elastic scale when pinched below 1.0f or above 5.0f.
     */
    fun calculateElasticScale(
        rawScale: Float,
        minScale: Float = 1.0f,
        maxScale: Float = 5.0f,
        elasticity: Float = 0.25f
    ): Float {
        return when {
            rawScale < minScale -> minScale - (minScale - rawScale) * elasticity
            rawScale > maxScale -> maxScale + (rawScale - maxScale) * elasticity
            else -> rawScale
        }
    }

    /**
     * Calculates maximum pan offset boundaries based on current scale.
     */
    fun maxPanOffset(scale: Float, baseMaxX: Float = 600f, baseMaxY: Float = 800f): Pair<Float, Float> {
        val s = (scale - 1f).coerceAtLeast(0f)
        return Pair(baseMaxX * s, baseMaxY * s)
    }
}

/**
 * Detects multi-touch zoom and pan gestures with 1:1 finger tracking.
 * Distinguishes taps from transform gestures via touch slop, and invokes [onGestureEnd]
 * on release so physics springs can settle any rubber-banded overscroll.
 */
suspend fun PointerInputScope.detectZoomPanGestures(
    canPanSingleFinger: () -> Boolean = { true },
    onGesture: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
    onGestureEnd: () -> Unit
) {
    awaitEachGesture {
        var pastTouchSlop = false
        val touchSlop = viewConfiguration.touchSlop
        var totalPan = Offset.Zero
        var totalZoom = 1f

        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            val canceled = event.changes.any { it.isConsumed }
            val pointerCount = event.changes.count { it.pressed }
            if (!canceled && (pointerCount >= 2 || canPanSingleFinger())) {
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()
                val centroid = event.calculateCentroid(useCurrent = false)

                if (!pastTouchSlop) {
                    totalZoom *= zoomChange
                    totalPan += panChange
                    val panDistance = totalPan.getDistance()
                    if (panDistance > touchSlop || kotlin.math.abs(1f - totalZoom) > 0.05f) {
                        pastTouchSlop = true
                    }
                }

                if (pastTouchSlop) {
                    if (zoomChange != 1f || panChange != Offset.Zero) {
                        onGesture(centroid, panChange, zoomChange)
                        event.changes.forEach { it.consume() }
                    }
                }
            }
        } while (!canceled && event.changes.any { it.pressed })

        if (pastTouchSlop) {
            onGestureEnd()
        }
    }
}

/**
 * Enforces Apple HIG >= 44dp minimum interactive touch target dimensions.
 */
fun Modifier.studioTouchTarget(): Modifier = this.defaultMinSize(
    minWidth = StudioSpacing.MinTouchTarget,
    minHeight = StudioSpacing.MinTouchTarget
)

/**
 * Tactile physics micro-interaction for cards, buttons, and segmented options.
 * Scales down with a low-bouncy spring on touch-down and springs back smoothly on release or cancel.
 * Optionally triggers a tactile punctuation tick on down. Respects system reduced motion settings.
 */
fun Modifier.pressDamp(
    targetScale: Float = 0.96f,
    hapticFeedback: Boolean = false,
    enabled: Boolean = true
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val isReduced = isReducedMotion()
    val effectiveTarget = if (isReduced || !enabled) 1f else targetScale
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(enabled) {
        if (!enabled && scale.value != 1f) {
            scale.snapTo(1f)
        }
    }

    this
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .pointerInput(effectiveTarget, hapticFeedback, isReduced, enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                if (hapticFeedback) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                if (!isReduced) {
                    val downJob = scope.launch {
                        scale.animateTo(
                            effectiveTarget,
                            StudioMotion.snappySpring()
                        )
                    }
                    waitForUpOrCancellation()
                    downJob.cancel()
                    scope.launch {
                        scale.animateTo(
                            1f,
                            StudioMotion.snappySpring()
                        )
                    }
                } else {
                    waitForUpOrCancellation()
                }
            }
        }
}

/**
 * Clickable element with tactile physical press dampening and haptic punctuation micro-interaction,
 * eliminating the harsh rectangular grey ripple overlay in favor of clean 60fps spring physics.
 */
fun Modifier.bouncyClickable(
    enabled: Boolean = true,
    targetScale: Float = 0.96f,
    hapticFeedback: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    this
        .pressDamp(targetScale = targetScale, hapticFeedback = hapticFeedback, enabled = enabled)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick
        )
}

/**
 * Convenience helper for tabular numerals to prevent layout jitter during live counter/percentage changes.
 */
fun TextStyle.tabular(): TextStyle = this.copy(fontFeatureSettings = "tnum")

/**
 * Semantic tone for [StudioStatusBadge].
 */
enum class StudioBadgeTone {
    Neutral,
    Accent,
    Ready,
    Alert
}

/**
 * Uppercase tracked section header with optional trailing slot (e.g. count or action link).
 */
@Composable
fun StudioSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val c = StudioPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold
            ),
            color = c.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            trailing()
        }
    }
}

/**
 * Tactile atelier card container with hairline 1dp border, consistent CardRadius (14dp),
 * optional diffuse elevation, and optional spring-damped click interaction.
 */
@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    elevated: Boolean = false,
    containerColor: Color = StudioPalette.current.sheetSurface,
    borderColor: Color = StudioPalette.current.hairline,
    contentPadding: PaddingValues = PaddingValues(StudioSpacing.lg),
    content: @Composable ColumnScope.() -> Unit
) {
    val c = StudioPalette.current
    val shape = RoundedCornerShape(StudioPalette.CardRadius)
    val interactiveModifier = if (onClick != null) {
        Modifier
            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
            .clip(shape)
            .bouncyClickable(enabled = enabled, targetScale = 0.985f, role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }

    Surface(
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (elevated) (if (c.isDark) 6.dp else 4.dp) else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .then(interactiveModifier)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

/**
 * High-contrast status pill with semantic tone, optional leading indicator dot or icon,
 * smooth reduced-motion-aware tone transitions, and WCAG AA contrast in both modes.
 */
@Composable
fun StudioStatusBadge(
    text: String,
    tone: StudioBadgeTone = StudioBadgeTone.Neutral,
    modifier: Modifier = Modifier,
    leadingDot: Boolean = true,
    icon: (@Composable (Color) -> Unit)? = null
) {
    val c = StudioPalette.current
    val isReduced = isReducedMotion()
    val animSpec = if (isReduced) snap<Color>() else tween(StudioMotion.QuickDurationMs, easing = StudioMotion.EaseOutExpo)

    val (targetBg, targetFg, targetBorder) = when (tone) {
        StudioBadgeTone.Neutral -> Triple(c.matteWell, c.inkMuted, c.hairline)
        StudioBadgeTone.Accent -> Triple(c.accentPressSoft, c.accentPressInk, c.accentPress.copy(alpha = 0.30f))
        StudioBadgeTone.Ready -> Triple(
            c.readyPineSoft,
            if (c.isDark) c.inkPrimary else c.readyPine,
            c.readyPine.copy(alpha = 0.35f)
        )
        StudioBadgeTone.Alert -> Triple(
            c.alertVenetianSoft,
            if (c.isDark) c.inkPrimary else c.alertVenetian,
            c.alertVenetian.copy(alpha = 0.35f)
        )
    }
    val targetDot = when (tone) {
        StudioBadgeTone.Neutral -> c.inkMuted
        StudioBadgeTone.Accent -> c.accentPress
        StudioBadgeTone.Ready -> c.readyPine
        StudioBadgeTone.Alert -> c.alertVenetian
    }

    val bgColor by animateColorAsState(targetValue = targetBg, animationSpec = animSpec, label = "badge-bg")
    val fgColor by animateColorAsState(targetValue = targetFg, animationSpec = animSpec, label = "badge-fg")
    val borderTint by animateColorAsState(targetValue = targetBorder, animationSpec = animSpec, label = "badge-border")
    val dotColor by animateColorAsState(targetValue = targetDot, animationSpec = animSpec, label = "badge-dot")

    Surface(
        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
        color = bgColor,
        border = BorderStroke(1.dp, borderTint),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = StudioSpacing.sm, vertical = StudioSpacing.xs)
        ) {
            if (icon != null) {
                icon(dotColor)
            } else if (leadingDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Composed empty state with a tactile icon well, concise heading, 65ch-capped guidance body,
 * and an optional >= 44dp primary action button.
 */
@Composable
fun StudioEmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: (@Composable (Color) -> Unit)? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val c = StudioPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.xl)
    ) {
        if (icon != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                    .background(c.matteWell)
                    .border(1.dp, c.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
            ) {
                icon(c.inkMuted)
            }
            Spacer(modifier = Modifier.height(StudioSpacing.xs))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = c.inkPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = c.inkMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp)
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(StudioSpacing.sm))
            StudioSecondaryButton(
                label = actionLabel,
                onClick = onAction
            )
        }
    }
}

/**
 * Primary terracotta press CTA with >= 48dp touch height, tabular label, and loading state.
 */
@Composable
fun StudioPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: (@Composable (Color) -> Unit)? = null
) {
    val c = StudioPalette.current
    val isReduced = isReducedMotion()
    val animSpec = if (isReduced) snap<Color>() else tween(StudioMotion.QuickDurationMs, easing = StudioMotion.EaseOutExpo)
    val isInteractive = enabled && !loading
    val targetBg = if (enabled) c.accentPress else c.matteWell
    val targetFg = if (enabled) (if (c.isDark) c.paperCanvas else c.sheetSurface) else c.inkSubtle
    val targetBorder = if (enabled) c.accentPressInk.copy(alpha = 0.25f) else c.hairline
    val bgColor by animateColorAsState(targetValue = targetBg, animationSpec = animSpec, label = "primary-btn-bg")
    val fgColor by animateColorAsState(targetValue = targetFg, animationSpec = animSpec, label = "primary-btn-fg")
    val borderColor by animateColorAsState(targetValue = targetBorder, animationSpec = animSpec, label = "primary-btn-border")
    val shape = RoundedCornerShape(StudioPalette.ControlRadius)

    Surface(
        shape = shape,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (enabled) 2.dp else 0.dp,
        modifier = modifier
            .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = 48.dp)
            .clip(shape)
            .bouncyClickable(
                enabled = isInteractive,
                targetScale = 0.97f,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md)
        ) {
            if (loading) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = fgColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(StudioSpacing.sm))
            } else if (icon != null) {
                icon(fgColor)
                Spacer(modifier = Modifier.width(StudioSpacing.sm))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Secondary hairline-framed tactile button with >= 44dp touch height.
 */
@Composable
fun StudioSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable (Color) -> Unit)? = null
) {
    val c = StudioPalette.current
    val isReduced = isReducedMotion()
    val animSpec = if (isReduced) snap<Color>() else tween(StudioMotion.QuickDurationMs, easing = StudioMotion.EaseOutExpo)
    val shape = RoundedCornerShape(StudioPalette.ControlRadius)
    val bgColor by animateColorAsState(
        targetValue = if (enabled) c.sheetSurface else c.matteWell,
        animationSpec = animSpec,
        label = "secondary-btn-bg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (enabled) c.inkPrimary else c.inkSubtle,
        animationSpec = animSpec,
        label = "secondary-btn-fg"
    )

    Surface(
        shape = shape,
        color = bgColor,
        border = BorderStroke(1.dp, c.hairline),
        shadowElevation = if (enabled) 1.dp else 0.dp,
        modifier = modifier
            .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
            .alpha(if (enabled) 1f else 0.7f)
            .clip(shape)
            .bouncyClickable(
                enabled = enabled,
                targetScale = 0.97f,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.sm)
        ) {
            if (icon != null) {
                icon(fgColor)
                Spacer(modifier = Modifier.width(StudioSpacing.sm))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Square >= 44dp icon button with explicit contentDescription semantics and tactile press dampening.
 */
@Composable
fun StudioIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = StudioPalette.current.matteWell,
    borderColor: Color = StudioPalette.current.hairline,
    icon: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(StudioPalette.ControlRadius)
    Surface(
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .size(StudioSpacing.MinTouchTarget)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .semantics { this.contentDescription = contentDescription }
            .bouncyClickable(
                enabled = enabled,
                targetScale = 0.94f,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            icon()
        }
    }
}

/**
 * iOS/macOS-style sliding segmented control inside a recessed MatteWell tray,
 * featuring smooth spring physics, haptic ticks, reduced-motion support, and >= 44dp touch height.
 */
@Composable
fun <T> StudioSegmentedControl(
    items: List<T>,
    selectedItem: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    labelProvider: (T) -> String = { it.toString() }
) {
    if (items.isEmpty()) return
    val c = StudioPalette.current
    val isReduced = isReducedMotion()
    val selectedIndex = items.indexOf(selectedItem).coerceAtLeast(0)
    val trackShape = RoundedCornerShape(StudioPalette.ControlRadius)
    val pillShape = RoundedCornerShape(StudioPalette.BadgeRadius)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(c.matteWell, trackShape)
            .border(1.dp, c.hairline, trackShape)
            .padding(StudioSpacing.xs)
    ) {
        val totalWidth = maxWidth
        val count = items.size
        val itemWidth = totalWidth / count

        val animatedIndex by animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec = if (isReduced) snap() else StudioMotion.snappySpring(),
            label = "pill-slide"
        )

        // Gliding active pill
        Surface(
            shape = pillShape,
            color = c.sheetSurface,
            border = BorderStroke(1.dp, c.hairline),
            shadowElevation = 2.dp,
            modifier = Modifier
                .graphicsLayer { translationX = (itemWidth * animatedIndex).toPx() }
                .width(itemWidth)
                .height(40.dp)
        ) {}

        // Interactive Segment Labels (>= 40dp inner + 4dp outer padding = 48dp touch height)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == selectedIndex
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) c.accentPressInk else c.inkMuted,
                    animationSpec = if (isReduced) snap() else tween(StudioMotion.QuickDurationMs, easing = StudioMotion.EaseOutExpo),
                    label = "segment-label"
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pillShape)
                        .semantics { selected = isSelected }
                        .bouncyClickable(targetScale = 0.96f, role = Role.Tab) { onSelect(item) }
                ) {
                    Text(
                        text = labelProvider(item),
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = labelColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = StudioSpacing.xs)
                    )
                }
            }
        }
    }
}

/**
 * Standard tactile option chip for multi-choice discrete attributes,
 * enforcing >= 44dp touch height and theme-aware colors.
 */
@Composable
fun StudioChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val c = StudioPalette.current
    val isReduced = isReducedMotion()
    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled -> c.matteWell
            selected -> c.accentPressSoft
            else -> c.paperCanvas
        },
        animationSpec = if (isReduced) snap() else tween(StudioMotion.QuickDurationMs),
        label = "chip-bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected && enabled) c.accentPress else c.hairline,
        animationSpec = if (isReduced) snap() else tween(StudioMotion.QuickDurationMs),
        label = "chip-border"
    )
    val shape = RoundedCornerShape(StudioPalette.ControlRadius)

    Surface(
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
            .clip(shape)
            .semantics { this.selected = selected }
            .bouncyClickable(targetScale = 0.96f, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.tabular(),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = when {
                    !enabled -> c.inkMuted
                    selected -> c.accentPressInk
                    else -> c.inkPrimary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm)
            )
        }
    }
}
