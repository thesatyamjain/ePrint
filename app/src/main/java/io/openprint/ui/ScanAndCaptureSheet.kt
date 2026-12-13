package io.openprint.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import io.openprint.engine.scan.DocumentScanProcessor
import io.openprint.engine.scan.EsclCapabilities
import io.openprint.engine.scan.EsclScannerEndpoint
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CapturedScanPage(
    val id: Long,
    val label: String,
    val sourceBitmap: Bitmap,
    val processedBitmap: Bitmap,
    val highContrast: Boolean = false,
    val rotationDegrees: Int = 0,
    val cropCorners: List<Offset>? = null
)

internal object ScanCaptureHelpers {
    private val nextPageId = AtomicLong(1L)

    fun nextId(): Long = nextPageId.getAndIncrement()

    fun resolveDpiOptions(caps: EsclCapabilities?): List<Int> {
        val supported = caps?.resolutionsDpi.orEmpty()
        if (supported.isEmpty()) return listOf(150, 300, 600)
        val standard = listOf(150, 300, 600).filter { it in supported }
        return standard.ifEmpty { supported.distinct().sorted().take(4) }
    }

    fun resolveColorOptions(caps: EsclCapabilities?): List<String> {
        val supported = caps?.colorModes.orEmpty()
        if (supported.isEmpty()) return listOf("RGB24", "Grayscale8")
        val preferred = listOf("RGB24", "Grayscale8").filter { target ->
            supported.any { it.equals(target, ignoreCase = true) }
        }
        return preferred.ifEmpty { supported.distinct() }
    }

    fun resolveSourceOptions(caps: EsclCapabilities?): List<String> {
        val supported = caps?.sources.orEmpty()
        if (supported.isEmpty()) return listOf("Platen", "Feeder")
        val preferred = listOf("Platen", "Feeder").filter { target ->
            supported.any { it.equals(target, ignoreCase = true) }
        }
        return preferred.ifEmpty { supported.distinct() }
    }

    fun buildManualEndpoint(
        rawHost: String,
        portText: String,
        rawPath: String,
        useTls: Boolean
    ): EsclScannerEndpoint? {
        val host = AddPrintersActivity.validateHost(rawHost) ?: return null
        val defaultPort = if (useTls) 443 else 80
        val trimmedPort = portText.trim()
        val port = if (trimmedPort.isEmpty()) {
            defaultPort
        } else {
            trimmedPort.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        }
        val path = rawPath.trim().let { p ->
            when {
                p.isEmpty() -> "/eSCL"
                p.startsWith("/") -> p.trimEnd('/').ifEmpty { "/" }
                else -> "/${p.trimEnd('/')}"
            }
        }
        val schemeTag = if (useTls) "tls" else "http"
        return EsclScannerEndpoint(
            id = "manual:$host:$schemeTag:$port:$path",
            name = "Manual Scanner ($host)",
            host = host,
            port = port,
            rootPath = path,
            useTls = useTls,
            discoverySource = "Manual"
        )
    }

    fun formatColorModeLabel(mode: String): String = when {
        mode.equals("RGB24", ignoreCase = true) -> "Color"
        mode.equals("Grayscale8", ignoreCase = true) -> "Black & White"
        mode.equals("BlackAndWhite1", ignoreCase = true) -> "Text (B&W)"
        else -> mode
    }

    fun formatSourceLabel(source: String): String = when {
        source.equals("Platen", ignoreCase = true) -> "Flatbed"
        source.equals("Feeder", ignoreCase = true) || source.equals("ADF", ignoreCase = true) -> "Document Feeder"
        else -> source
    }

    fun formatDpiLabel(dpi: Int): String = when (dpi) {
        150 -> "Fast (150)"
        300 -> "Standard (300)"
        600 -> "High Detail (600)"
        else -> "$dpi DPI"
    }

    /** Deduplicates endpoints sharing host:port:path so mDNS _uscan/_uscans pairs don't render identical chips. */
    fun mergeScannerEndpoints(
        discovered: List<EsclScannerEndpoint>,
        manual: List<EsclScannerEndpoint>
    ): List<EsclScannerEndpoint> {
        val byLocation = linkedMapOf<String, EsclScannerEndpoint>()
        fun insert(ep: EsclScannerEndpoint) {
            val normalized = if (ep.port == 443 && !ep.useTls) ep.copy(useTls = true) else ep
            val key = "${normalized.host.trim().lowercase()}:${normalized.port}:${normalized.normalizedRootPath().lowercase()}"
            val existing = byLocation[key]
            if (existing == null ||
                (normalized.discoverySource == "Manual" && existing.discoverySource != "Manual") ||
                (normalized.useTls && !existing.useTls)
            ) {
                byLocation[key] = normalized
            }
        }
        discovered.forEach(::insert)
        manual.forEach(::insert)
        return byLocation.values.toList()
    }

    /**
     * Warps [source] from normalized quadrilateral [corners] (TL, TR, BR, BL in 0..1)
     * into a straight rectangular bitmap using Matrix.setPolyToPoly.
     */
    fun applyPerspectiveCrop(source: Bitmap, corners: List<Offset>): Bitmap {
        if (corners.size != 4 || source.isRecycled) return source
        val sw = source.width.toFloat()
        val sh = source.height.toFloat()
        val tl = Offset(corners[0].x * sw, corners[0].y * sh)
        val tr = Offset(corners[1].x * sw, corners[1].y * sh)
        val br = Offset(corners[2].x * sw, corners[2].y * sh)
        val bl = Offset(corners[3].x * sw, corners[3].y * sh)

        val topW = hypot((tr.x - tl.x).toDouble(), (tr.y - tl.y).toDouble())
        val botW = hypot((br.x - bl.x).toDouble(), (br.y - bl.y).toDouble())
        val leftH = hypot((bl.x - tl.x).toDouble(), (bl.y - tl.y).toDouble())
        val rightH = hypot((br.x - tr.x).toDouble(), (br.y - tr.y).toDouble())

        val outW = max(topW, botW).roundToInt().coerceIn(64, 2400)
        val outH = max(leftH, rightH).roundToInt().coerceIn(64, 3200)

        val srcPts = floatArrayOf(tl.x, tl.y, tr.x, tr.y, br.x, br.y, bl.x, bl.y)
        val dstPts = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())

        val matrix = Matrix()
        if (!matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)) {
            return source
        }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return out
    }

    fun isFeederSource(source: String): Boolean =
        source.equals("Feeder", ignoreCase = true) || source.equals("ADF", ignoreCase = true)

    fun nextRotationDegrees(current: Int): Int = ((current + 90) % 360 + 360) % 360

    fun defaultCropCorners(): List<Offset> = listOf(
        Offset(0.06f, 0.06f),
        Offset(0.94f, 0.06f),
        Offset(0.94f, 0.94f),
        Offset(0.06f, 0.94f)
    )

    fun reprocessPage(page: CapturedScanPage): CapturedScanPage {
        val cropped = page.cropCorners?.takeIf { it.size == 4 }?.let { corners ->
            applyPerspectiveCrop(page.sourceBitmap, corners)
        } ?: page.sourceBitmap
        val enhanced = DocumentScanProcessor.enhanceDocumentBitmap(
            source = cropped,
            highContrastMono = page.highContrast,
            rotationDegrees = page.rotationDegrees
        )
        return page.copy(processedBitmap = enhanced)
    }

    fun <T> movePageUp(pages: List<T>, index: Int): List<T> {
        if (index <= 0 || index >= pages.size) return pages
        val copy = pages.toMutableList()
        val item = copy.removeAt(index)
        copy.add(index - 1, item)
        return copy
    }

    fun <T> movePageDown(pages: List<T>, index: Int): List<T> {
        if (index < 0 || index >= pages.lastIndex) return pages
        val copy = pages.toMutableList()
        val item = copy.removeAt(index)
        copy.add(index + 1, item)
        return copy
    }

    fun <T> deletePageAt(pages: List<T>, index: Int): List<T> {
        if (index !in pages.indices) return pages
        return pages.toMutableList().apply { removeAt(index) }
    }
}

// -------------------------------------------------------------------------
// Bitmap Decoders & Helpers
// -------------------------------------------------------------------------

internal fun decodeSampledOrientedUri(context: Context, uri: Uri, maxEdgePx: Int = 2048): Bitmap? {
    val dir = File(context.cacheDir, "scan_imports").apply { mkdirs() }
    val temp = File.createTempFile("import_", ".bin", dir)
    return try {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        input.use { src ->
            FileOutputStream(temp).use { dst ->
                src.copyTo(dst)
                dst.flush()
            }
        }
        decodeSampledOrientedFile(temp, maxEdgePx)
    } catch (_: Throwable) {
        null
    } finally {
        temp.delete()
    }
}

internal fun decodeSampledOrientedFile(file: File, maxEdgePx: Int = 2048): Bitmap? {
    if (!file.isFile || file.length() <= 0L) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    val longEdge = max(bounds.outWidth, bounds.outHeight)
    while (longEdge / sample > maxEdgePx) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    val orientation = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
    }
    val needsScaleDown = max(decoded.width, decoded.height) > maxEdgePx
    if (needsScaleDown) {
        val ratio = min(
            maxEdgePx.toFloat() / decoded.width.toFloat(),
            maxEdgePx.toFloat() / decoded.height.toFloat()
        )
        matrix.postScale(ratio, ratio)
    }
    if (matrix.isIdentity) return decoded
    val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (transformed !== decoded) decoded.recycle()
    return transformed
}

internal fun decodeSampledBitmapFromBytes(bytes: ByteArray, maxEdgePx: Int = 2200): Bitmap? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    val longEdge = max(bounds.outWidth, bounds.outHeight)
    while (longEdge / sample > maxEdgePx) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}
