package io.openprint.engine.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.min

/**
 * Clean-room document scan bitmap enhancement and PDF/JPEG export utilities.
 */
object DocumentScanProcessor {

    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842

    /**
     * Rotates [source] by [rotationDegrees] and optionally applies a high-contrast
     * monochrome document filter (desaturate + contrast boost) via ColorMatrix.
     */
    fun enhanceDocumentBitmap(
        source: Bitmap,
        highContrastMono: Boolean,
        rotationDegrees: Int = 0
    ): Bitmap {
        val normalizedDeg = ((rotationDegrees % 360) + 360) % 360
        if (normalizedDeg == 0 && !highContrastMono) {
            return source
        }

        val matrix = Matrix().apply {
            if (normalizedDeg != 0) {
                postRotate(normalizedDeg.toFloat())
            }
        }
        val bounds = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
        matrix.mapRect(bounds)
        val outW = ceil(bounds.width().toDouble()).toInt().coerceAtLeast(1)
        val outH = ceil(bounds.height().toDouble()).toInt().coerceAtLeast(1)

        val drawMatrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            if (normalizedDeg != 0) {
                postRotate(normalizedDeg.toFloat())
            }
            postTranslate(outW / 2f, outH / 2f)
        }

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (highContrastMono) {
            val gray = ColorMatrix().apply { setSaturation(0f) }
            val contrast = 2.0f
            val shift = (-0.5f * contrast + 0.5f) * 255f + 16f
            val boost = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, shift,
                    0f, contrast, 0f, 0f, shift,
                    0f, 0f, contrast, 0f, shift,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            gray.postConcat(boost)
            paint.colorFilter = ColorMatrixColorFilter(gray)
        }

        canvas.drawBitmap(source, drawMatrix, paint)
        return out
    }

    /**
     * Renders [bitmaps] onto A4 (595x842 pt) pages centered and aspect-fitted, writing a PDF to [outFile].
     */
    fun saveBitmapsAsPdf(
        context: Context,
        bitmaps: List<Bitmap>,
        outFile: File
    ): File {
        require(bitmaps.isNotEmpty()) { "Cannot create PDF from an empty bitmap list" }
        outFile.parentFile?.mkdirs()

        val pdf = PdfDocument()
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            bitmaps.forEachIndexed { index, bitmap ->
                val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, index + 1).create()
                val page = pdf.startPage(pageInfo)
                try {
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    val bw = bitmap.width.coerceAtLeast(1).toFloat()
                    val bh = bitmap.height.coerceAtLeast(1).toFloat()
                    val scale = min(A4_WIDTH_PT / bw, A4_HEIGHT_PT / bh)
                    val dstW = bw * scale
                    val dstH = bh * scale
                    val left = (A4_WIDTH_PT - dstW) / 2f
                    val top = (A4_HEIGHT_PT - dstH) / 2f
                    canvas.drawBitmap(bitmap, null, RectF(left, top, left + dstW, top + dstH), paint)
                } finally {
                    pdf.finishPage(page)
                }
            }
            FileOutputStream(outFile).use { out ->
                pdf.writeTo(out)
                out.flush()
            }
        } finally {
            pdf.close()
        }
        return outFile
    }

    fun saveBitmapAsJpeg(
        bitmap: Bitmap,
        outFile: File,
        quality: Int = 92
    ): File {
        outFile.parentFile?.mkdirs()
        val safeQuality = quality.coerceIn(1, 100)
        FileOutputStream(outFile).use { out ->
            val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, safeQuality, out)
            check(ok) { "Failed to compress bitmap as JPEG to ${outFile.absolutePath}" }
            out.flush()
        }
        return outFile
    }
}
