package io.openprint.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.openprint.R

/**
 * Custom geometric hardware-atelier icons backed by Android Vector Drawables
 * (`res/drawable/ic_studio_*.xml`) for Android Studio previews, SVG editing,
 * and standard Compose Icon tinting/semantics.
 */
object StudioIcons {

    @Composable
    private fun VectorIcon(
        @DrawableRes resId: Int,
        tint: Color,
        modifier: Modifier,
        size: Dp,
        contentDescription: String? = null
    ) {
        Icon(
            painter = painterResource(id = resId),
            contentDescription = contentDescription,
            tint = tint,
            modifier = modifier.size(size)
        )
    }

    @Composable
    fun Printer(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) = VectorIcon(R.drawable.ic_studio_printer, tint, modifier, size)

    @Composable
    fun Document(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) = VectorIcon(R.drawable.ic_studio_document, tint, modifier, size)

    @Composable
    fun PhotoFrame(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) = VectorIcon(R.drawable.ic_studio_photo_frame, tint, modifier, size)

    @Composable
    fun Wifi(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_wifi, tint, modifier, size)

    @Composable
    fun RadarScan(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_radar_scan, tint, modifier, size)

    @Composable
    fun Plus(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_plus, tint, modifier, size)

    @Composable
    fun Minus(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_minus, tint, modifier, size)

    @Composable
    fun Camera(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_camera, tint, modifier, size)

    @Composable
    fun Scanner(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_scanner, tint, modifier, size)

    @Composable
    fun Sliders(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_sliders, tint, modifier, size)

    @Composable
    fun Chevron(
        tint: Color,
        pointRight: Boolean = true,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) = VectorIcon(
        if (pointRight) R.drawable.ic_studio_chevron_right else R.drawable.ic_studio_chevron_left,
        tint,
        modifier,
        size
    )

    @Composable
    fun Checkmark(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) = VectorIcon(R.drawable.ic_studio_checkmark, tint, modifier, size)

    @Composable
    fun AlertTriangle(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) = VectorIcon(R.drawable.ic_studio_alert_triangle, tint, modifier, size)

    @Composable
    fun Reset(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) = VectorIcon(R.drawable.ic_studio_reset, tint, modifier, size)

    @Composable
    fun ExternalLink(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) = VectorIcon(R.drawable.ic_studio_external_link, tint, modifier, size)

    @Composable
    fun Chip(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_chip, tint, modifier, size)

    @Composable
    fun Close(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) = VectorIcon(R.drawable.ic_studio_close, tint, modifier, size)

    @Composable
    fun Rotate(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) = VectorIcon(R.drawable.ic_studio_rotate, tint, modifier, size)

    @Composable
    fun Globe(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_globe, tint, modifier, size)

    @Composable
    fun Queue(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_queue, tint, modifier, size)

    @Composable
    fun Crop(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_crop, tint, modifier, size)

    @Composable
    fun Trash(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_trash, tint, modifier, size)

    @Composable
    fun Share(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_share, tint, modifier, size)

    @Composable
    fun Folder(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_folder, tint, modifier, size)

    @Composable
    fun Eye(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) = VectorIcon(R.drawable.ic_studio_eye, tint, modifier, size)

    @Composable
    fun ArrowVertical(
        tint: Color,
        pointUp: Boolean = true,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) = VectorIcon(
        if (pointUp) R.drawable.ic_studio_arrow_up else R.drawable.ic_studio_arrow_down,
        tint,
        modifier,
        size
    )
}
