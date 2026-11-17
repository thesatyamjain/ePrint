package io.openprint.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Custom geometric Canvas icons tailored for the Print Studio aesthetic.
 */
object StudioIcons {

    @Composable
    fun Printer(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            // Top paper feed sheet (open bottom, resting into slot)
            val topPaper = Path().apply {
                moveTo(s * 0.28f, s * 0.34f)
                lineTo(s * 0.28f, s * 0.12f)
                lineTo(s * 0.72f, s * 0.12f)
                lineTo(s * 0.72f, s * 0.34f)
            }
            drawPath(topPaper, color = tint, style = stroke)
            // Chassis main body
            drawRoundRect(
                color = tint,
                topLeft = Offset(s * 0.10f, s * 0.32f),
                size = Size(s * 0.80f, s * 0.38f),
                cornerRadius = CornerRadius(s * 0.08f, s * 0.08f),
                style = stroke
            )
            // Paper exit slot slit
            drawLine(
                color = tint,
                start = Offset(s * 0.24f, s * 0.54f),
                end = Offset(s * 0.76f, s * 0.54f),
                strokeWidth = s * 0.075f,
                cap = StrokeCap.Round
            )
            // Output printed sheet emerging down
            val outPaper = Path().apply {
                moveTo(s * 0.28f, s * 0.54f)
                lineTo(s * 0.28f, s * 0.88f)
                lineTo(s * 0.72f, s * 0.88f)
                lineTo(s * 0.72f, s * 0.54f)
            }
            drawPath(outPaper, color = tint, style = stroke)
            // Printed text line on output sheet
            drawLine(
                color = tint,
                start = Offset(s * 0.36f, s * 0.72f),
                end = Offset(s * 0.64f, s * 0.72f),
                strokeWidth = s * 0.07f,
                cap = StrokeCap.Round
            )
            // Power / Ready indicator dot
            drawCircle(
                color = tint,
                radius = s * 0.04f,
                center = Offset(s * 0.76f, s * 0.43f)
            )
        }
    }

    @Composable
    fun Document(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            // Page perimeter with folded top-right corner
            val outline = Path().apply {
                moveTo(s * 0.22f, s * 0.12f)
                lineTo(s * 0.58f, s * 0.12f)
                lineTo(s * 0.78f, s * 0.32f)
                lineTo(s * 0.78f, s * 0.88f)
                lineTo(s * 0.22f, s * 0.88f)
                close()
            }
            drawPath(outline, color = tint, style = stroke)
            // Fold flap
            val fold = Path().apply {
                moveTo(s * 0.58f, s * 0.12f)
                lineTo(s * 0.58f, s * 0.32f)
                lineTo(s * 0.78f, s * 0.32f)
            }
            drawPath(fold, color = tint, style = stroke)
            // Document text lines
            drawLine(tint, Offset(s * 0.34f, s * 0.48f), Offset(s * 0.66f, s * 0.48f), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.34f, s * 0.63f), Offset(s * 0.60f, s * 0.63f), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.34f, s * 0.77f), Offset(s * 0.50f, s * 0.77f), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
        }
    }

    @Composable
    fun PhotoFrame(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawRoundRect(
                color = tint,
                topLeft = Offset(s * 0.12f, s * 0.16f),
                size = Size(s * 0.76f, s * 0.68f),
                cornerRadius = CornerRadius(s * 0.08f, s * 0.08f),
                style = stroke
            )
            val ridge = Path().apply {
                moveTo(s * 0.20f, s * 0.70f)
                lineTo(s * 0.42f, s * 0.46f)
                lineTo(s * 0.58f, s * 0.62f)
                lineTo(s * 0.68f, s * 0.52f)
                lineTo(s * 0.80f, s * 0.66f)
            }
            drawPath(ridge, color = tint, style = stroke)
            drawCircle(tint, radius = s * 0.055f, center = Offset(s * 0.68f, s * 0.34f))
        }
    }

    /** Concentric 90-degree Wi-Fi arcs anchored on the dot origin so arms stay visually balanced. */
    @Composable
    fun Wifi(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round)
            val origin = Offset(s * 0.50f, s * 0.745f)
            for (radiusFraction in floatArrayOf(0.50f, 0.335f, 0.17f)) {
                val r = s * radiusFraction
                drawArc(
                    color = tint,
                    startAngle = -135f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(origin.x - r, origin.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke
                )
            }
            drawCircle(tint, radius = s * 0.06f, center = origin)
        }
    }

    /** Distinct circular network scan radar with concentric range rings and directional scan beam. */
    @Composable
    fun RadarScan(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val center = Offset(s * 0.50f, s * 0.50f)
            // Outer radar boundary
            drawCircle(color = tint, radius = s * 0.40f, center = center, style = stroke)
            // Inner target range ring
            drawCircle(color = tint, radius = s * 0.20f, center = center, style = stroke)
            // Center blip
            drawCircle(color = tint, radius = s * 0.05f, center = center)
            // Directional sweep ray
            drawLine(
                color = tint,
                start = center,
                end = Offset(s * 0.78f, s * 0.22f),
                strokeWidth = s * 0.085f,
                cap = StrokeCap.Round
            )
        }
    }

    @Composable
    fun Plus(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val w = s * 0.11f
            drawLine(tint, Offset(s * 0.50f, s * 0.20f), Offset(s * 0.50f, s * 0.80f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.20f, s * 0.50f), Offset(s * 0.80f, s * 0.50f), strokeWidth = w, cap = StrokeCap.Round)
        }
    }

    @Composable
    fun Minus(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val w = s * 0.11f
            drawLine(tint, Offset(s * 0.20f, s * 0.50f), Offset(s * 0.80f, s * 0.50f), strokeWidth = w, cap = StrokeCap.Round)
        }
    }

    @Composable
    fun Camera(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val body = Path().apply {
                moveTo(s * 0.14f, s * 0.34f)
                lineTo(s * 0.34f, s * 0.34f)
                lineTo(s * 0.40f, s * 0.22f)
                lineTo(s * 0.60f, s * 0.22f)
                lineTo(s * 0.66f, s * 0.34f)
                lineTo(s * 0.86f, s * 0.34f)
                lineTo(s * 0.86f, s * 0.82f)
                lineTo(s * 0.14f, s * 0.82f)
                close()
            }
            drawPath(body, color = tint, style = stroke)
            drawCircle(color = tint, radius = s * 0.15f, center = Offset(s * 0.50f, s * 0.58f), style = stroke)
            drawCircle(color = tint, radius = s * 0.035f, center = Offset(s * 0.74f, s * 0.44f))
        }
    }

    @Composable
    fun Scanner(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            // Scanner base chassis / bed
            drawRoundRect(
                color = tint,
                topLeft = Offset(s * 0.12f, s * 0.54f),
                size = Size(s * 0.76f, s * 0.32f),
                cornerRadius = CornerRadius(s * 0.07f, s * 0.07f),
                style = stroke
            )
            // Optical scanning glass bed / carriage bar
            drawLine(
                color = tint,
                start = Offset(s * 0.24f, s * 0.65f),
                end = Offset(s * 0.64f, s * 0.65f),
                strokeWidth = s * 0.075f,
                cap = StrokeCap.Round
            )
            // Power / Ready LED indicator dot
            drawCircle(
                color = tint,
                radius = s * 0.035f,
                center = Offset(s * 0.76f, s * 0.65f)
            )
            // Raised scanner lid angled upward from left hinge
            val lid = Path().apply {
                moveTo(s * 0.14f, s * 0.52f)
                lineTo(s * 0.82f, s * 0.22f)
            }
            drawPath(lid, color = tint, style = stroke)
            // Document paper sheet resting on the glass
            val sheet = Path().apply {
                moveTo(s * 0.28f, s * 0.50f)
                lineTo(s * 0.64f, s * 0.36f)
            }
            drawPath(sheet, color = tint, style = Stroke(width = s * 0.065f, cap = StrokeCap.Round))
        }
    }

    @Composable
    fun Sliders(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            // Top track
            drawLine(tint, Offset(s * 0.14f, s * 0.32f), Offset(s * 0.86f, s * 0.32f), strokeWidth = s * 0.085f, cap = StrokeCap.Round)
            // Bottom track
            drawLine(tint, Offset(s * 0.14f, s * 0.68f), Offset(s * 0.86f, s * 0.68f), strokeWidth = s * 0.085f, cap = StrokeCap.Round)
            // Top knob vertical pill
            drawRoundRect(
                color = tint,
                topLeft = Offset(s * 0.32f, s * 0.18f),
                size = Size(s * 0.14f, s * 0.28f),
                cornerRadius = CornerRadius(s * 0.06f, s * 0.06f)
            )
            // Bottom knob vertical pill
            drawRoundRect(
                color = tint,
                topLeft = Offset(s * 0.54f, s * 0.54f),
                size = Size(s * 0.14f, s * 0.28f),
                cornerRadius = CornerRadius(s * 0.06f, s * 0.06f)
            )
        }
    }

    @Composable
    fun Chevron(
        tint: Color,
        pointRight: Boolean = true,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val path = Path().apply {
                if (pointRight) {
                    moveTo(s * 0.36f, s * 0.22f)
                    lineTo(s * 0.66f, s * 0.50f)
                    lineTo(s * 0.36f, s * 0.78f)
                } else {
                    moveTo(s * 0.64f, s * 0.22f)
                    lineTo(s * 0.34f, s * 0.50f)
                    lineTo(s * 0.64f, s * 0.78f)
                }
            }
            drawPath(path, color = tint, style = stroke)
        }
    }

    @Composable
    fun Checkmark(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val path = Path().apply {
                moveTo(s * 0.22f, s * 0.52f)
                lineTo(s * 0.42f, s * 0.74f)
                lineTo(s * 0.78f, s * 0.28f)
            }
            drawPath(path, color = tint, style = stroke)
        }
    }

    @Composable
    fun AlertTriangle(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val tri = Path().apply {
                moveTo(s * 0.50f, s * 0.14f)
                lineTo(s * 0.86f, s * 0.84f)
                lineTo(s * 0.14f, s * 0.84f)
                close()
            }
            drawPath(tri, color = tint, style = stroke)
            drawLine(tint, Offset(s * 0.50f, s * 0.38f), Offset(s * 0.50f, s * 0.58f), strokeWidth = s * 0.09f, cap = StrokeCap.Round)
            drawCircle(tint, radius = s * 0.045f, center = Offset(s * 0.50f, s * 0.71f))
        }
    }

    @Composable
    fun Reset(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val r = s * 0.32f
            val center = Offset(s * 0.50f, s * 0.52f)
            drawArc(
                color = tint,
                startAngle = -220f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(center.x - r, center.y - r),
                size = Size(r * 2f, r * 2f),
                style = stroke
            )
            // Arrowhead at start
            val arrow = Path().apply {
                moveTo(s * 0.26f, s * 0.20f)
                lineTo(s * 0.32f, s * 0.36f)
                lineTo(s * 0.16f, s * 0.38f)
            }
            drawPath(arrow, color = tint, style = stroke)
        }
    }

    @Composable
    fun ExternalLink(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            // Box
            val box = Path().apply {
                moveTo(s * 0.44f, s * 0.22f)
                lineTo(s * 0.22f, s * 0.22f)
                lineTo(s * 0.22f, s * 0.78f)
                lineTo(s * 0.78f, s * 0.78f)
                lineTo(s * 0.78f, s * 0.56f)
            }
            drawPath(box, color = tint, style = stroke)
            // Arrow
            drawLine(tint, Offset(s * 0.46f, s * 0.54f), Offset(s * 0.78f, s * 0.22f), strokeWidth = s * 0.09f, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.58f, s * 0.22f), Offset(s * 0.78f, s * 0.22f), strokeWidth = s * 0.09f, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.78f, s * 0.22f), Offset(s * 0.78f, s * 0.42f), strokeWidth = s * 0.09f, cap = StrokeCap.Round)
        }
    }

    @Composable
    fun Chip(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawRoundRect(
                color = tint,
                topLeft = Offset(s * 0.26f, s * 0.26f),
                size = Size(s * 0.48f, s * 0.48f),
                cornerRadius = CornerRadius(s * 0.06f, s * 0.06f),
                style = stroke
            )
            // Pins
            for (offsetFraction in floatArrayOf(0.36f, 0.64f)) {
                // Top & bottom
                drawLine(tint, Offset(s * offsetFraction, s * 0.12f), Offset(s * offsetFraction, s * 0.26f), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
                drawLine(tint, Offset(s * offsetFraction, s * 0.74f), Offset(s * offsetFraction, s * 0.88f), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
                // Left & right
                drawLine(tint, Offset(s * 0.12f, s * offsetFraction), Offset(s * 0.26f, s * offsetFraction), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
                drawLine(tint, Offset(s * 0.74f, s * offsetFraction), Offset(s * 0.88f, s * offsetFraction), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
            }
        }
    }

    @Composable
    fun Close(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val w = s * 0.11f
            drawLine(tint, Offset(s * 0.24f, s * 0.24f), Offset(s * 0.76f, s * 0.76f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.76f, s * 0.24f), Offset(s * 0.24f, s * 0.76f), strokeWidth = w, cap = StrokeCap.Round)
        }
    }

    @Composable
    fun Rotate(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val r = s * 0.32f
            val center = Offset(s * 0.50f, s * 0.52f)
            drawArc(
                color = tint,
                startAngle = -220f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(center.x - r, center.y - r),
                size = Size(r * 2f, r * 2f),
                style = stroke
            )
            val arrow = Path().apply {
                moveTo(s * 0.26f, s * 0.20f)
                lineTo(s * 0.32f, s * 0.36f)
                lineTo(s * 0.16f, s * 0.38f)
            }
            drawPath(arrow, color = tint, style = stroke)
        }
    }

    @Composable
    fun Globe(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val s = this.size.minDimension
            val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            // Outer circle
            drawCircle(color = tint, radius = s * 0.38f, center = Offset(s * 0.5f, s * 0.5f), style = stroke)
            // Equator horizontal line
            drawLine(tint, Offset(s * 0.12f, s * 0.5f), Offset(s * 0.88f, s * 0.5f), strokeWidth = s * 0.085f, cap = StrokeCap.Round)
            // Vertical meridian ellipse
            drawArc(
                color = tint,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(s * 0.32f, s * 0.12f),
                size = Size(s * 0.36f, s * 0.76f),
                style = stroke
            )
        }
    }
}
