package io.openprint.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
 * Semantic studio color tokens for warm unbleached paper daylight and authentic darkroom night modes.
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
    isDark = false
)

val StudioDarkColors = StudioColors(
    paperCanvas = Color(0xFF12161A),
    sheetSurface = Color(0xFF1B2228),
    matteWell = Color(0xFF242D35),
    hairline = Color(0xFF323D47),
    inkPrimary = Color(0xFFF5F2EA),
    inkMuted = Color(0xFF9BA5B0),
    inkSubtle = Color(0xFF7A8794),
    accentPress = Color(0xFFE07048),
    accentPressSoft = Color(0xFF3D241C),
    accentPressInk = Color(0xFFF9A488),
    readyPine = Color(0xFF34A87C),
    readyPineSoft = Color(0xFF1B362C),
    alertVenetian = Color(0xFFE05A4E),
    alertVenetianSoft = Color(0xFF3D1F1C),
    isDark = true
)

val LocalStudioColors = staticCompositionLocalOf { StudioLightColors }

/**
 * Design Read: Warm unbleached cotton-paper canvas (#F6F2EA) daylight paired with
 * authentic darkroom night charcoal (#12161A), desaturated press terracotta accents,
 * hairline borders, and strict 4px/8px layout rhythm.
 */
object StudioPalette {
    // Static base tokens preserving full compatibility across Composable and non-Composable (e.g. Canvas DrawScope) call sites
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

    // Geometry rhythm constants
    val CardRadius: Dp = 14.dp
    val ControlRadius: Dp = 10.dp
    val BadgeRadius: Dp = 8.dp

    // Direct access to light and dark definitions
    val Light: StudioColors = StudioLightColors
    val Dark: StudioColors = StudioDarkColors

    /**
     * Active palette tokens for the current theme (light vs darkroom night).
     * Usage in Composable: StudioPalette.current.paperCanvas or StudioPalette.colors.paperCanvas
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
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.5).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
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
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp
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
        lineHeight = 14.sp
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
                // Force dark status bar and navigation bar icons so notification icons, clock, and battery
                // are ALWAYS clearly visible on the signature light paper canvas (#F6F2EA).
                insetsController.isAppearanceLightStatusBars = true
                insetsController.isAppearanceLightNavigationBars = true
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
 * Enables edge-to-edge drawing with dark status bar and navigation bar icons
 * ensuring notifications, clock, and battery are always clearly visible over the
 * warm paper studio canvas (#F6F2EA).
 */
fun ComponentActivity.enableStudioEdgeToEdge(forceDarkMode: Boolean? = null) {
    val statusStyle = when (forceDarkMode) {
        true -> SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        else -> SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
    }
    val navStyle = when (forceDarkMode) {
        true -> SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        else -> SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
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
 * Choreographed dialog entrance following Emil Kowalski's rule ("Nothing appears from nothing").
 * Smoothly scales from 0.95f to 1.0f and fades from 0f to 1f upon entering,
 * respecting system accessibility settings for animation scales.
 */
fun Modifier.dialogEntrance(
    initialScale: Float = 0.95f,
    durationMillis: Int = 220
): Modifier = composed {
    val isReduced = isReducedMotion()
    val progress = remember { Animatable(if (isReduced) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (!isReduced) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = durationMillis,
                    easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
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
     * Elasticity is bounded to ~0.25f per /gestures skill.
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
            if (!canceled) {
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
 * Benchmark 60fps/120fps tactile physics micro-interaction for cards, buttons, and segmented options.
 * Scales down with a low-bouncy spring on touch-down and springs back smoothly on release or cancel.
 * Optionally triggers a tactile punctuation tick on down. Respects system reduced motion settings.
 */
fun Modifier.pressDamp(
    targetScale: Float = 0.96f,
    hapticFeedback: Boolean = false
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val isReduced = remember(context) { context.isReducedMotionEnabled() }
    val effectiveTarget = if (isReduced) 1f else targetScale
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    this
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .pointerInput(effectiveTarget, hapticFeedback, isReduced) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                if (hapticFeedback) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                if (!isReduced) {
                    val downJob = scope.launch {
                        scale.animateTo(
                            effectiveTarget,
                            spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                    waitForUpOrCancellation()
                    downJob.cancel()
                    scope.launch {
                        scale.animateTo(
                            1f,
                            spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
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
        .pressDamp(targetScale = targetScale, hapticFeedback = hapticFeedback)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role
        ) {
            onClick()
        }
}

/**
 * Convenience helper for tabular numerals to prevent layout jitter during live counter/percentage changes.
 */
fun TextStyle.tabular(): TextStyle = this.copy(fontFeatureSettings = "tnum")

/**
 * iOS/macOS-style sliding segmented control inside a recessed MatteWell tray,
 * featuring smooth spring physics, haptic ticks, and an elevated active pill surface.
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
    val selectedIndex = items.indexOf(selectedItem).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.ControlRadius))
            .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(StudioPalette.ControlRadius))
            .padding(4.dp)
    ) {
        val totalWidth = maxWidth
        val count = items.size
        val itemWidth = totalWidth / count

        val animatedIndex by animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "pill-slide"
        )

        // Gliding active pill
        Surface(
            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline),
            shadowElevation = 2.dp,
            modifier = Modifier
                .offset(x = itemWidth * animatedIndex)
                .width(itemWidth)
                .height(38.dp)
        ) {}

        // Interactive Segment Labels
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == selectedIndex
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                        .bouncyClickable(targetScale = 0.96f, role = Role.Tab) { onSelect(item) }
                ) {
                    Text(
                        text = labelProvider(item),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) StudioPalette.AccentPressInk else StudioPalette.InkMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

/**
 * Standard tactile option chip for multi-choice discrete attributes.
 */
@Composable
fun StudioChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(StudioPalette.ControlRadius),
        color = if (selected) StudioPalette.AccentPressSoft else StudioPalette.PaperCanvas,
        border = BorderStroke(1.dp, if (selected) StudioPalette.AccentPress else StudioPalette.Hairline),
        modifier = modifier
            .clip(RoundedCornerShape(StudioPalette.ControlRadius))
            .bouncyClickable(targetScale = 0.96f, role = Role.RadioButton, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.defaultMinSize(minHeight = 38.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) StudioPalette.AccentPressInk else StudioPalette.InkPrimary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

