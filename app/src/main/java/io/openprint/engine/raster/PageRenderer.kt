package io.openprint.engine.raster

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import io.openprint.engine.model.PageLayoutMode
import io.openprint.engine.model.PageOrientation
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PrintJobOptions
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Clean-room platform document staging, format sniffing, and page renderer using Android
 * PdfRenderer, BitmapFactory, ExifInterface, and StaticLayout. Stages any content:// or file://
 * URI to a local seekable file so non-seekable pipes from Drive/Gmail/messaging/Downloads work.
 */
object PageRenderer {

    enum class SourceKind { PDF, IMAGE, TEXT }

    enum class SniffedType { PDF, IMAGE, TEXT, ARCHIVE_OR_OFFICE, UNKNOWN }

    data class DocumentInfo(
        val kind: SourceKind,
        val pageCount: Int,
        val displayName: String,
        val mimeType: String,
        val stagedFile: File,
        val contentAspect: Float? = null
    )

    /**
     * Resolves [PageOrientation.AUTO] from the document's width/height ratio; explicit orientations win.
     */
    fun resolveOrientation(orientation: PageOrientation, contentAspect: Float?): PageOrientation {
        if (orientation != PageOrientation.AUTO) return orientation
        val aspect = contentAspect?.takeIf { it.isFinite() && it > 0f } ?: return PageOrientation.PORTRAIT
        return if (aspect > 1.0f) PageOrientation.LANDSCAPE else PageOrientation.PORTRAIT
    }

    data class LayoutAwareness(
        val suggestedMode: PageLayoutMode,
        val disabledModes: Set<PageLayoutMode>,
        val hint: String?
    )

    /**
     * Recommends and gates layout modes based on document type, selected page count, and aspect ratio.
     */
    fun computeLayoutAwareness(
        kind: SourceKind,
        pageCount: Int,
        contentAspect: Float?
    ): LayoutAwareness {
        val disabled = buildSet {
            if (pageCount < 2) add(PageLayoutMode.TWO_UP)
            if (pageCount < 3) add(PageLayoutMode.FOUR_UP)
        }
        val aspect = contentAspect?.takeIf { it.isFinite() && it > 0f }
        val (suggested, reason) = when {
            kind == SourceKind.IMAGE && aspect != null && aspect in 1.45f..1.75f ->
                PageLayoutMode.ID_CARD_2IN1 to "Card ratio detected — try ID Card 2-in-1."
            kind == SourceKind.IMAGE && aspect != null && aspect in 0.65f..0.88f ->
                PageLayoutMode.PASSPORT_GRID to "Portrait photo ratio — try Passport Grid."
            kind == SourceKind.PDF && pageCount == 2 && aspect != null && aspect in 1.40f..1.75f ->
                PageLayoutMode.ID_CARD_2IN1 to "2 card-sized pages — try ID Card 2-in-1."
            else -> PageLayoutMode.STANDARD to null
        }
        val hint = reason ?: when {
            pageCount <= 1 -> "2-up and 4-up require multi-page documents."
            pageCount == 2 -> "4-up requires 3 or more pages."
            else -> null
        }
        return LayoutAwareness(
            suggestedMode = suggested,
            disabledModes = disabled,
            hint = hint
        )
    }

    /**
     * Reads the first page's width/height ratio without allocating a full bitmap.
     */
    fun probeFirstPageAspect(info: DocumentInfo): Float? = runCatching {
        when (info.kind) {
            SourceKind.PDF -> ParcelFileDescriptor.open(info.stagedFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return@runCatching null
                    renderer.openPage(0).use { page ->
                        if (page.height <= 0) null else page.width.toFloat() / page.height.toFloat()
                    }
                }
            }
            SourceKind.IMAGE -> {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(info.stagedFile.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                val exif = runCatching {
                    ExifInterface(info.stagedFile.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
                val swapped = exif == ExifInterface.ORIENTATION_ROTATE_90 ||
                    exif == ExifInterface.ORIENTATION_ROTATE_270 ||
                    exif == ExifInterface.ORIENTATION_TRANSPOSE ||
                    exif == ExifInterface.ORIENTATION_TRANSVERSE
                val w = if (swapped) bounds.outHeight else bounds.outWidth
                val h = if (swapped) bounds.outWidth else bounds.outHeight
                if (h <= 0) null else w.toFloat() / h.toFloat()
            }
            SourceKind.TEXT -> null
        }
    }.getOrNull()

    private const val STAGE_DIR_NAME = "openprint_staged"
    private const val TEXT_REF_WIDTH_PX = 1080
    private const val TEXT_REF_HEIGHT_PX = 1528
    private const val TEXT_MARGIN_PX = 84
    private const val MAX_TEXT_BYTES = 2 * 1024 * 1024
    private const val MAX_DECODE_PIXELS = 16_777_216L // ~64 MiB ARGB_8888 ceiling per decoded source bitmap

    fun inspectDocument(
        context: Context,
        uri: Uri,
        displayName: String = "Document"
    ): Result<DocumentInfo> = runCatching {
        val staged = stageUriToCache(context, uri)
            ?: error("Permission denied or provider returned empty stream for '$displayName'.")

        try {
            val rawMime = runCatching { context.contentResolver.getType(uri)?.lowercase() }.getOrNull()
            val header = readHeaderBytes(staged, 2048)
            val sniffed = sniffSourceKind(header, rawMime, displayName)

            when (sniffed) {
                SniffedType.PDF -> openPdfInfo(staged, displayName)
                SniffedType.IMAGE -> openImageInfo(staged, displayName, rawMime)
                SniffedType.TEXT -> openTextInfo(staged, displayName, rawMime)
                SniffedType.ARCHIVE_OR_OFFICE -> {
                    val effectiveOfficeName = resolveOfficeFileName(displayName, rawMime)
                    if (io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat(effectiveOfficeName)) {
                        val stageDir = context.cacheDir.resolve(STAGE_DIR_NAME).apply { mkdirs() }
                        val convertedPdf = io.openprint.engine.office.OfficeDocumentConverter.convertOfficeToPdf(
                            inputFile = staged,
                            outputDir = stageDir,
                            displayName = effectiveOfficeName
                        )
                        staged.delete()
                        openPdfInfo(convertedPdf, displayName)
                    } else {
                        val ext = displayName.substringAfterLast('.', "").uppercase().ifBlank { "Archive/Office" }
                        error("$ext files are not directly printable. For legacy binary formats (.doc, .xls, .ppt), please resave as modern .docx, .xlsx, .pptx, or PDF.")
                    }
                }
                SniffedType.UNKNOWN -> {
                    // Last-chance check via OS BitmapFactory in case of uncommon image container (e.g. DNG/HEIF)
                    runCatching { openImageInfo(staged, displayName, rawMime) }.getOrElse {
                        val mimeNote = rawMime?.takeIf { it.isNotBlank() } ?: "unknown"
                        error("Unsupported format ($mimeNote) for '$displayName'. Supported: PDF, JPG/PNG/WEBP/HEIC/GIF/BMP, and plain text.")
                    }
                }
            }
        } catch (t: Throwable) {
            staged.delete()
            throw t
        }
    }

    internal fun sniffSourceKind(
        header: ByteArray,
        rawMime: String?,
        displayName: String
    ): SniffedType {
        if (header.isEmpty()) return SniffedType.UNKNOWN

        val scanLimit = min(header.size, 1024)
        for (i in 0..scanLimit - 5) {
            if (header[i] == '%'.code.toByte() &&
                header[i + 1] == 'P'.code.toByte() &&
                header[i + 2] == 'D'.code.toByte() &&
                header[i + 3] == 'F'.code.toByte() &&
                header[i + 4] == '-'.code.toByte()
            ) {
                return SniffedType.PDF
            }
        }

        if (looksLikeImageMagic(header)) {
            return SniffedType.IMAGE
        }

        // ZIP / OOXML (DOCX, XLSX, PPTX, ODT, APK) or legacy OLE2 (.doc/.xls)
        val isZip = header.size >= 4 &&
            header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            ((header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
                (header[2] == 0x05.toByte() && header[3] == 0x06.toByte()) ||
                (header[2] == 0x07.toByte() && header[3] == 0x08.toByte()))
        val isOle = header.size >= 4 &&
            header[0] == 0xD0.toByte() && header[1] == 0xCF.toByte() &&
            header[2] == 0x11.toByte() && header[3] == 0xE0.toByte() &&
            (header.size < 8 || (header[4] == 0xA1.toByte() && header[5] == 0xB1.toByte() &&
                header[6] == 0x1A.toByte() && header[7] == 0xE1.toByte()))
        if (isZip || isOle) {
            return SniffedType.ARCHIVE_OR_OFFICE
        }

        val ext = displayName.substringAfterLast('.', "").lowercase()
        val mime = rawMime?.lowercase().orEmpty()

        if (ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "dng", "tif", "tiff") ||
            mime.startsWith("image/")
        ) {
            return SniffedType.IMAGE
        }
        if (ext == "pdf" || mime == "application/pdf" || mime == "application/x-pdf") {
            return SniffedType.PDF
        }
        if (ext in setOf("zip", "rar", "7z", "apk", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp") ||
            mime == "application/zip" ||
            mime == "application/msword" ||
            mime.startsWith("application/vnd.openxmlformats-officedocument") ||
            mime.startsWith("application/vnd.ms-")
        ) {
            return SniffedType.ARCHIVE_OR_OFFICE
        }
        if (mime.startsWith("text/") ||
            mime in setOf("application/json", "application/xml", "application/csv") ||
            ext in setOf("txt", "md", "markdown", "csv", "tsv", "log", "json", "xml", "yaml", "yml", "ini", "conf", "html", "htm") ||
            looksLikePrintableText(header)
        ) {
            return SniffedType.TEXT
        }

        return SniffedType.UNKNOWN
    }

    private fun looksLikeImageMagic(h: ByteArray): Boolean {
        if (h.size >= 3 && h[0] == 0xFF.toByte() && h[1] == 0xD8.toByte() && h[2] == 0xFF.toByte()) return true // JPEG
        if (h.size >= 4 && h[0] == 0x89.toByte() && h[1] == 0x50.toByte() && h[2] == 0x4E.toByte() && h[3] == 0x47.toByte()) return true // PNG
        if (h.size >= 4 && h[0] == 'G'.code.toByte() && h[1] == 'I'.code.toByte() && h[2] == 'F'.code.toByte() && h[3] == '8'.code.toByte()) return true // GIF
        if (h.size >= 2 && h[0] == 'B'.code.toByte() && h[1] == 'M'.code.toByte()) return true // BMP
        // TIFF little-endian ("II*\0") and big-endian ("MM\0*")
        if (h.size >= 4 && h[0] == 'I'.code.toByte() && h[1] == 'I'.code.toByte() && h[2] == 0x2A.toByte() && h[3] == 0x00.toByte()) return true
        if (h.size >= 4 && h[0] == 'M'.code.toByte() && h[1] == 'M'.code.toByte() && h[2] == 0x00.toByte() && h[3] == 0x2A.toByte()) return true
        if (h.size >= 12 &&
            h[0] == 'R'.code.toByte() && h[1] == 'I'.code.toByte() && h[2] == 'F'.code.toByte() && h[3] == 'F'.code.toByte() &&
            h[8] == 'W'.code.toByte() && h[9] == 'E'.code.toByte() && h[10] == 'B'.code.toByte() && h[11] == 'P'.code.toByte()
        ) return true // WEBP
        if (h.size >= 12 &&
            h[4] == 'f'.code.toByte() && h[5] == 't'.code.toByte() && h[6] == 'y'.code.toByte() && h[7] == 'p'.code.toByte()
        ) {
            val brand = String(h, 8, 4, StandardCharsets.US_ASCII).lowercase()
            if (brand in setOf("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1", "avif", "avis")) return true
        }
        return false
    }

    private fun looksLikePrintableText(h: ByteArray): Boolean {
        if (h.isEmpty()) return false
        // UTF-16LE (FF FE) or UTF-16BE (FE FF) BOM text
        val isUtf16Le = h.size >= 2 && h[0] == 0xFF.toByte() && h[1] == 0xFE.toByte()
        val isUtf16Be = h.size >= 2 && h[0] == 0xFE.toByte() && h[1] == 0xFF.toByte()
        if (isUtf16Le || isUtf16Be) {
            val units = (h.size - 2) / 2
            if (units == 0) return false
            var badUnits = 0
            for (i in 0 until units) {
                val off = 2 + i * 2
                val cu = if (isUtf16Le) {
                    (h[off].toInt() and 0xFF) or ((h[off + 1].toInt() and 0xFF) shl 8)
                } else {
                    ((h[off].toInt() and 0xFF) shl 8) or (h[off + 1].toInt() and 0xFF)
                }
                if (cu == 0 || (cu < 0x20 && cu != '\n'.code && cu != '\r'.code && cu != '\t'.code)) {
                    badUnits++
                }
            }
            return badUnits * 20 <= units
        }

        // Skip UTF-8 BOM (EF BB BF) if present
        val start = if (h.size >= 3 && h[0] == 0xEF.toByte() && h[1] == 0xBB.toByte() && h[2] == 0xBF.toByte()) 3 else 0
        val count = h.size - start
        if (count <= 0) return start > 0

        var bad = 0
        for (idx in start until h.size) {
            val u = h[idx].toInt() and 0xFF
            if (u == 0) return false
            if (u < 0x20 && u != '\n'.code && u != '\r'.code && u != '\t'.code) {
                bad++
            }
        }
        return bad * 20 <= count // < 5% control chars
    }

    private fun openPdfInfo(staged: File, displayName: String): DocumentInfo {
        ParcelFileDescriptor.open(staged, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) error("PDF file contains no pages.")
                val aspect = renderer.openPage(0).use { page ->
                    if (page.height <= 0) null else page.width.toFloat() / page.height.toFloat()
                }
                return DocumentInfo(
                    kind = SourceKind.PDF,
                    pageCount = renderer.pageCount,
                    displayName = displayName,
                    mimeType = "application/pdf",
                    stagedFile = staged,
                    contentAspect = aspect
                )
            }
        }
    }

    private fun openImageInfo(staged: File, displayName: String, rawMime: String?): DocumentInfo {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(staged.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            error("Unable to decode image '$displayName'.")
        }
        val exif = runCatching {
            ExifInterface(staged.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val swapped = exif == ExifInterface.ORIENTATION_ROTATE_90 ||
            exif == ExifInterface.ORIENTATION_ROTATE_270 ||
            exif == ExifInterface.ORIENTATION_TRANSPOSE ||
            exif == ExifInterface.ORIENTATION_TRANSVERSE
        val w = if (swapped) bounds.outHeight else bounds.outWidth
        val h = if (swapped) bounds.outWidth else bounds.outHeight
        val aspect = if (h <= 0) null else w.toFloat() / h.toFloat()
        return DocumentInfo(
            kind = SourceKind.IMAGE,
            pageCount = 1,
            displayName = displayName,
            mimeType = rawMime?.takeIf { it.startsWith("image/") } ?: "image/jpeg",
            stagedFile = staged,
            contentAspect = aspect
        )
    }

    private fun openTextInfo(staged: File, displayName: String, rawMime: String?): DocumentInfo {
        val text = readBoundedText(staged)
        val slices = paginateText(text)
        return DocumentInfo(
            kind = SourceKind.TEXT,
            pageCount = slices.size.coerceAtLeast(1),
            displayName = displayName,
            mimeType = rawMime ?: "text/plain",
            stagedFile = staged
        )
    }

    fun cleanupStagedFile(file: File?) {
        runCatching {
            if (file != null && file.exists()) {
                file.delete()
            }
        }
    }

    fun pruneStagedFiles(context: Context, maxAgeMs: Long = 0L) {
        runCatching {
            val stageDir = File(context.cacheDir, STAGE_DIR_NAME)
            val now = System.currentTimeMillis()
            stageDir.listFiles()?.forEach { old ->
                if (old.isFile && (maxAgeMs <= 0L || now - old.lastModified() > maxAgeMs)) {
                    old.delete()
                }
            }
        }
    }

    private fun resolveOfficeFileName(displayName: String, rawMime: String?): String {
        if (io.openprint.engine.office.OfficeDocumentConverter.isSupportedOfficeFormat(displayName)) {
            return displayName
        }
        val inferredExt = when (rawMime?.lowercase()) {
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
            else -> null
        }
        return if (inferredExt != null) "$displayName.$inferredExt" else displayName
    }

    private fun stageUriToCache(context: Context, uri: Uri): File? {
        val stageDir = File(context.cacheDir, STAGE_DIR_NAME).apply { mkdirs() }
        val fileObj = if ("file".equals(uri.scheme, ignoreCase = true)) {
            uri.path?.let { File(it) }?.takeIf { it.isFile && it.canRead() }
        } else null

        // If the file is already inside our staged cache directory (e.g. converted Office or Web PDF), reuse directly
        if (fileObj != null && fileObj.parentFile?.canonicalPath == stageDir.canonicalPath) {
            return fileObj
        }

        val now = System.currentTimeMillis()
        stageDir.listFiles()?.forEach { old ->
            if (old.isFile && now - old.lastModified() > 2 * 60 * 60_000L) {
                old.delete()
            }
        }

        val input: InputStream? = fileObj?.inputStream() ?: openContentInputStream(context.contentResolver, uri)

        if (input == null) return null
        val dest = File.createTempFile("doc_", ".bin", stageDir)
        return try {
            input.use { src ->
                FileOutputStream(dest).use { dst ->
                    val copied = src.copyTo(dst, bufferSize = 64 * 1024)
                    dst.flush()
                    if (copied <= 0L) {
                        dest.delete()
                        null
                    } else {
                        dest
                    }
                }
            }
        } catch (t: Throwable) {
            dest.delete()
            throw t
        }
    }

    private fun openContentInputStream(cr: ContentResolver, uri: Uri): InputStream? {
        runCatching { cr.openInputStream(uri) }.getOrNull()?.let { return it }
        val afd = runCatching { cr.openAssetFileDescriptor(uri, "r") }.getOrNull()
            ?: runCatching { cr.openTypedAssetFileDescriptor(uri, "*/*", null) }.getOrNull()
            ?: return null
        return try {
            afd.createInputStream()
        } catch (_: Throwable) {
            runCatching { afd.close() }
            null
        }
    }

    private fun readHeaderBytes(file: File, maxBytes: Int): ByteArray {
        val len = file.length().coerceAtMost(maxBytes.toLong()).toInt()
        if (len <= 0) return ByteArray(0)
        val out = ByteArray(len)
        file.inputStream().use { s ->
            var read = 0
            while (read < len) {
                val n = s.read(out, read, len - read)
                if (n <= 0) break
                read += n
            }
            return if (read == len) out else out.copyOf(read)
        }
    }

    private fun readBoundedText(file: File): String {
        val maxRead = file.length().coerceAtMost(MAX_TEXT_BYTES.toLong()).toInt()
        if (maxRead <= 0) return ""
        val buf = ByteArray(maxRead)
        var read = 0
        file.inputStream().use { s ->
            while (read < maxRead) {
                val n = s.read(buf, read, maxRead - read)
                if (n <= 0) break
                read += n
            }
        }
        if (read == 0) return ""
        val (charset: Charset, offset: Int) = when {
            read >= 3 && buf[0] == 0xEF.toByte() && buf[1] == 0xBB.toByte() && buf[2] == 0xBF.toByte() ->
                StandardCharsets.UTF_8 to 3
            read >= 2 && buf[0] == 0xFF.toByte() && buf[1] == 0xFE.toByte() ->
                StandardCharsets.UTF_16LE to 2
            read >= 2 && buf[0] == 0xFE.toByte() && buf[1] == 0xFF.toByte() ->
                StandardCharsets.UTF_16BE to 2
            else -> StandardCharsets.UTF_8 to 0
        }
        return String(buf, offset, read - offset, charset)
    }

    data class GridSlot(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    private sealed interface RangeToken {
        data class Single(val page: Int) : RangeToken
        data class Span(val start: Int, val end: Int) : RangeToken
        data class OpenEnd(val start: Int) : RangeToken
    }

    private fun parseRangeTokens(spec: String): List<RangeToken>? {
        val rawTokens = spec.split(',')
        val tokens = ArrayList<RangeToken>(rawTokens.size)
        for (raw in rawTokens) {
            val token = raw.trim()
            if (token.isEmpty()) return null
            val dashIdx = token.indexOf('-')
            if (dashIdx < 0) {
                val n = token.toIntOrNull() ?: return null
                tokens += RangeToken.Single(n)
            } else {
                if (dashIdx == 0 || token.indexOf('-', dashIdx + 1) >= 0) return null
                val a = token.substring(0, dashIdx).trim().toIntOrNull() ?: return null
                val endPart = token.substring(dashIdx + 1).trim()
                if (endPart.isEmpty()) {
                    tokens += RangeToken.OpenEnd(a)
                } else {
                    val b = endPart.toIntOrNull() ?: return null
                    tokens += RangeToken.Span(a, b)
                }
            }
        }
        return tokens
    }

    /**
     * Parses a 1-based page range spec such as `"1-3, 5, 8-6"` or open-ended `"4-"` into distinct, ordered 0-based
     * page indices within `0 until totalPages`. Blank specs return all pages (`0 until totalPages`),
     * while syntactically invalid specs or specs whose tokens are all outside `1..totalPages`
     * return an empty list.
     */
    fun parsePageRange(spec: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return (0 until totalPages).toList()
        val tokens = parseRangeTokens(trimmed) ?: return emptyList()

        val selected = LinkedHashSet<Int>()
        for (token in tokens) {
            when (token) {
                is RangeToken.Single -> {
                    if (token.page in 1..totalPages) selected.add(token.page - 1)
                }
                is RangeToken.Span -> {
                    if (token.start <= token.end) {
                        val lo = max(token.start, 1)
                        val hi = min(token.end, totalPages)
                        if (lo <= hi) {
                            for (p in lo..hi) selected.add(p - 1)
                        }
                    } else {
                        val hi = min(token.start, totalPages)
                        val lo = max(token.end, 1)
                        if (hi >= lo) {
                            for (p in hi downTo lo) selected.add(p - 1)
                        }
                    }
                }
                is RangeToken.OpenEnd -> {
                    val lo = max(token.start, 1)
                    if (lo <= totalPages) {
                        for (p in lo..totalPages) selected.add(p - 1)
                    }
                }
            }
        }
        return selected.toList()
    }

    internal fun isValidPageRangeSpec(spec: String, totalPages: Int): Boolean {
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return true
        if (totalPages <= 0) return false
        val tokens = parseRangeTokens(trimmed) ?: return false
        return tokens.all { token ->
            when (token) {
                is RangeToken.Single -> token.page in 1..totalPages
                is RangeToken.Span -> token.start in 1..totalPages && token.end in 1..totalPages
                is RangeToken.OpenEnd -> token.start in 1..totalPages
            }
        }
    }

    internal fun computeOutputPageCount(selectedPageCount: Int, layoutMode: PageLayoutMode): Int {
        if (selectedPageCount <= 0) return 0
        return when (layoutMode) {
            PageLayoutMode.STANDARD, PageLayoutMode.PASSPORT_GRID -> selectedPageCount.coerceAtLeast(1)
            PageLayoutMode.TWO_UP, PageLayoutMode.ID_CARD_2IN1 -> (selectedPageCount + 1) / 2
            PageLayoutMode.FOUR_UP -> (selectedPageCount + 3) / 4
        }
    }

    internal fun effectivePixelSize(
        paperSize: PaperSize,
        dpi: Int,
        orientation: PageOrientation,
        maxEdgePx: Int? = null
    ): Pair<Int, Int> {
        val fullW = paperSize.effectiveWidth(dpi, orientation)
        val fullH = paperSize.effectiveHeight(dpi, orientation)
        if (maxEdgePx == null || maxEdgePx <= 0 || maxEdgePx == Int.MAX_VALUE) {
            return fullW to fullH
        }
        val longEdge = max(fullW, fullH).toDouble().coerceAtLeast(1.0)
        val scale = maxEdgePx.toDouble() / longEdge
        val w = (fullW * scale).roundToInt().coerceAtLeast(1)
        val h = (fullH * scale).roundToInt().coerceAtLeast(1)
        return w to h
    }

    /**
     * Builds a 20-float 4x5 row-major ColorMatrix array for Brightness/Contrast/Saturation
     * (each clamped to -50..50), or returns `null` when all three are 0.
     */
    internal fun buildColorAdjustmentArray(brightness: Int, contrast: Int, saturation: Int): FloatArray? {
        val b = brightness.coerceIn(-50, 50)
        val c = contrast.coerceIn(-50, 50)
        val s = saturation.coerceIn(-50, 50)
        if (b == 0 && c == 0 && s == 0) return null

        val sat = 1f + (s / 50f)
        val invSat = 1f - sat
        val rw = 0.213f * invSat
        val gw = 0.715f * invSat
        val bw = 0.072f * invSat

        val contrastScale = 1f + (c / 50f) * 0.75f
        val offset = 128f * (1f - contrastScale) + (b * 2f)

        return floatArrayOf(
            (rw + sat) * contrastScale, gw * contrastScale, bw * contrastScale, 0f, offset,
            rw * contrastScale, (gw + sat) * contrastScale, bw * contrastScale, 0f, offset,
            rw * contrastScale, gw * contrastScale, (bw + sat) * contrastScale, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        )
    }

    internal fun computeGridSlots(
        sheetWidthPx: Int,
        sheetHeightPx: Int,
        layoutMode: PageLayoutMode,
        paperWidthMm: Float = PaperSize.A4.widthMm.toFloat(),
        paperHeightMm: Float = PaperSize.A4.heightMm.toFloat()
    ): List<GridSlot> {
        val w = sheetWidthPx.toFloat().coerceAtLeast(1f)
        val h = sheetHeightPx.toFloat().coerceAtLeast(1f)
        if (layoutMode == PageLayoutMode.STANDARD) {
            return listOf(GridSlot(0f, 0f, w, h))
        }

        val effWmm = if ((w >= h) == (paperWidthMm >= paperHeightMm)) paperWidthMm else paperHeightMm
        val effHmm = if ((w >= h) == (paperWidthMm >= paperHeightMm)) paperHeightMm else paperWidthMm
        val pxPerMm = min(w / effWmm.coerceAtLeast(1f), h / effHmm.coerceAtLeast(1f))

        return when (layoutMode) {
            PageLayoutMode.STANDARD -> listOf(GridSlot(0f, 0f, w, h))
            PageLayoutMode.TWO_UP -> {
                val margin = min(w, h) * 0.04f
                val gutter = min(w, h) * 0.03f
                if (w >= h) {
                    val slotW = ((w - 2f * margin - gutter) / 2f).coerceAtLeast(1f)
                    val slotH = (h - 2f * margin).coerceAtLeast(1f)
                    listOf(
                        GridSlot(margin, margin, margin + slotW, margin + slotH),
                        GridSlot(margin + slotW + gutter, margin, margin + 2f * slotW + gutter, margin + slotH)
                    )
                } else {
                    val slotW = (w - 2f * margin).coerceAtLeast(1f)
                    val slotH = ((h - 2f * margin - gutter) / 2f).coerceAtLeast(1f)
                    listOf(
                        GridSlot(margin, margin, margin + slotW, margin + slotH),
                        GridSlot(margin, margin + slotH + gutter, margin + slotW, margin + 2f * slotH + gutter)
                    )
                }
            }
            PageLayoutMode.FOUR_UP -> {
                val margin = min(w, h) * 0.04f
                val gutter = min(w, h) * 0.03f
                val slotW = ((w - 2f * margin - gutter) / 2f).coerceAtLeast(1f)
                val slotH = ((h - 2f * margin - gutter) / 2f).coerceAtLeast(1f)
                listOf(
                    GridSlot(margin, margin, margin + slotW, margin + slotH),
                    GridSlot(margin + slotW + gutter, margin, margin + 2f * slotW + gutter, margin + slotH),
                    GridSlot(margin, margin + slotH + gutter, margin + slotW, margin + 2f * slotH + gutter),
                    GridSlot(margin + slotW + gutter, margin + slotH + gutter, margin + 2f * slotW + gutter, margin + 2f * slotH + gutter)
                )
            }
            PageLayoutMode.ID_CARD_2IN1 -> {
                // ISO/IEC 7810 ID-1 card dimensions: 85.6mm x 54.0mm
                var cardW = 85.6f * pxPerMm
                var cardH = 54.0f * pxPerMm
                var gap = 10f * pxPerMm
                val margin = min(w, h) * 0.05f
                if (w >= h) {
                    val scale = min(
                        (w - 2f * margin) / (2f * cardW + gap).coerceAtLeast(1f),
                        (h - 2f * margin) / cardH.coerceAtLeast(1f)
                    ).coerceAtMost(1f)
                    cardW *= scale
                    cardH *= scale
                    gap *= scale
                    val startX = (w - (2f * cardW + gap)) / 2f
                    val topY = (h - cardH) / 2f
                    listOf(
                        GridSlot(startX, topY, startX + cardW, topY + cardH),
                        GridSlot(startX + cardW + gap, topY, startX + 2f * cardW + gap, topY + cardH)
                    )
                } else {
                    val scale = min(
                        (w - 2f * margin) / cardW.coerceAtLeast(1f),
                        (h - 2f * margin) / (2f * cardH + gap).coerceAtLeast(1f)
                    ).coerceAtMost(1f)
                    cardW *= scale
                    cardH *= scale
                    gap *= scale
                    val leftX = (w - cardW) / 2f
                    val startY = (h - (2f * cardH + gap)) / 2f
                    listOf(
                        GridSlot(leftX, startY, leftX + cardW, startY + cardH),
                        GridSlot(leftX, startY + cardH + gap, leftX + cardW, startY + 2f * cardH + gap)
                    )
                }
            }
            PageLayoutMode.PASSPORT_GRID -> {
                // Standard 35mm x 45mm passport photo tiles
                var tileW = 35f * pxPerMm
                var tileH = 45f * pxPerMm
                val gap = 3f * pxPerMm
                val margin = 4f * pxPerMm
                val usableW = (w - 2f * margin).coerceAtLeast(w * 0.85f)
                val usableH = (h - 2f * margin).coerceAtLeast(h * 0.85f)
                if (tileW > usableW || tileH > usableH) {
                    val scale = min(usableW / tileW, usableH / tileH)
                    tileW *= scale
                    tileH *= scale
                }
                val cols = floor(((usableW + gap) / (tileW + gap)).toDouble()).toInt().coerceAtLeast(1)
                val rows = floor(((usableH + gap) / (tileH + gap)).toDouble()).toInt().coerceAtLeast(1)
                val gridW = cols * tileW + (cols - 1) * gap
                val gridH = rows * tileH + (rows - 1) * gap
                val startX = (w - gridW) / 2f
                val startY = (h - gridH) / 2f
                val out = ArrayList<GridSlot>(cols * rows)
                for (r in 0 until rows) {
                    val top = startY + r * (tileH + gap)
                    for (c in 0 until cols) {
                        val left = startX + c * (tileW + gap)
                        out += GridSlot(left, top, left + tileW, top + tileH)
                    }
                }
                out
            }
        }
    }

    /**
     * Renders one page from a staged [DocumentInfo] to a white-backed ARGB_8888 Bitmap sized for
     * either on-screen preview ([maxEdgePx] > 0) or physical print target ([options].paperSize at [options].dpi).
     */
    fun renderPageBitmap(
        info: DocumentInfo,
        pageIndex: Int,
        options: PrintJobOptions,
        maxEdgePx: Int? = null
    ): Bitmap? {
        val effectiveOrientation = resolveOrientation(options.orientation, info.contentAspect)
        val (targetW, targetH) = effectivePixelSize(
            paperSize = options.paperSize,
            dpi = options.dpi,
            orientation = effectiveOrientation,
            maxEdgePx = maxEdgePx
        )
        if (targetW <= 0 || targetH <= 0) return null
        val fitInside = !options.borderless && options.fitToPage
        val previewScale = targetW.toFloat() / options.paperSize.effectiveWidth(options.dpi, effectiveOrientation).coerceAtLeast(1)
        val marginPx = if (!options.borderless && options.fitToPage) {
            (3.5f / 25.4f * options.dpi * previewScale).roundToInt()
        } else {
            0
        }
        val fullSlot = GridSlot(
            marginPx.toFloat(),
            marginPx.toFloat(),
            (targetW - marginPx).toFloat(),
            (targetH - marginPx).toFloat()
        )

        val baseBitmap = when (info.kind) {
            SourceKind.PDF -> ParcelFileDescriptor.open(info.stagedFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return@use null
                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(Color.WHITE)
                        renderer.openPage(pageIndex).use { page ->
                            val destMatrix = computeRotatedFitMatrix(
                                srcW = page.width.toFloat(),
                                srcH = page.height.toFloat(),
                                slot = fullSlot,
                                rotationDegrees = options.rotationDegrees,
                                fitInside = fitInside
                            )
                            page.render(bitmap, null, destMatrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        }
                        bitmap
                    } catch (t: Throwable) {
                        bitmap.recycle()
                        throw t
                    }
                }
            }
            SourceKind.IMAGE -> {
                if (pageIndex != 0) return null
                val raw = decodeOrientedFileBitmap(info.stagedFile, max(targetW, targetH))
                    ?: return null
                val pageBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(pageBitmap)
                    canvas.drawColor(Color.WHITE)
                    val matrix = computeRotatedFitMatrix(
                        srcW = raw.width.toFloat(),
                        srcH = raw.height.toFloat(),
                        slot = fullSlot,
                        rotationDegrees = options.rotationDegrees,
                        fitInside = fitInside
                    )
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                    canvas.drawBitmap(raw, matrix, paint)
                    pageBitmap
                } catch (t: Throwable) {
                    pageBitmap.recycle()
                    throw t
                } finally {
                    raw.recycle()
                }
            }
            SourceKind.TEXT -> renderRotatedTextPage(
                staged = info.stagedFile,
                pageIndex = pageIndex,
                targetW = targetW,
                targetH = targetH,
                rotationDegrees = options.rotationDegrees
            )
        } ?: return null

        return applyBitmapTransforms(baseBitmap, options)
    }

    /**
     * Composes one physical output sheet for [options].layoutMode using 0-based [selectedPageIndices].
     * Supports `STANDARD`, `TWO_UP`, `FOUR_UP`, `ID_CARD_2IN1` (with optional [secondaryIdBackBitmap]),
     * and `PASSPORT_GRID` (35x45mm photo tiles with hairline crop marks).
     */
    fun renderComposedPageBitmap(
        info: DocumentInfo,
        selectedPageIndices: List<Int>,
        outputPageIndex: Int,
        options: PrintJobOptions,
        maxEdgePx: Int = Int.MAX_VALUE,
        secondaryIdBackBitmap: Bitmap? = null
    ): Bitmap? {
        if (selectedPageIndices.isEmpty()) return null
        val outputCount = computeOutputPageCount(selectedPageIndices.size, options.layoutMode)
        if (outputPageIndex !in 0 until outputCount) return null

        if (options.layoutMode == PageLayoutMode.STANDARD) {
            val previewCap = if (maxEdgePx == Int.MAX_VALUE) null else maxEdgePx
            return renderPageBitmap(info, selectedPageIndices[outputPageIndex], options, previewCap)
        }

        val effectiveOrientation = resolveOrientation(options.orientation, info.contentAspect)
        val (targetW, targetH) = effectivePixelSize(
            paperSize = options.paperSize,
            dpi = options.dpi,
            orientation = effectiveOrientation,
            maxEdgePx = if (maxEdgePx == Int.MAX_VALUE) null else maxEdgePx
        )
        if (targetW <= 0 || targetH <= 0) return null

        val slots = computeGridSlots(
            sheetWidthPx = targetW,
            sheetHeightPx = targetH,
            layoutMode = options.layoutMode,
            paperWidthMm = options.paperSize.widthMm.toFloat(),
            paperHeightMm = options.paperSize.heightMm.toFloat()
        )
        if (slots.isEmpty()) return null

        val sheet = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(sheet)
            canvas.drawColor(Color.WHITE)

            when (options.layoutMode) {
                PageLayoutMode.TWO_UP, PageLayoutMode.FOUR_UP -> {
                    val perSheet = if (options.layoutMode == PageLayoutMode.TWO_UP) 2 else 4
                    val baseIdx = outputPageIndex * perSheet
                    val slotEntries = (0 until min(perSheet, slots.size)).mapNotNull { i ->
                        val listIdx = baseIdx + i
                        if (listIdx < selectedPageIndices.size) slots[i] to selectedPageIndices[listIdx] else null
                    }
                    renderSourcePagesIntoSlots(
                        info = info,
                        canvas = canvas,
                        sheetBitmap = sheet,
                        slotPages = slotEntries,
                        rotationDegrees = options.rotationDegrees,
                        fitInside = !options.borderless && options.fitToPage,
                        maxSheetDim = max(targetW, targetH)
                    )
                    drawSubtleSlotBorders(canvas, slotEntries.map { it.first }, min(targetW, targetH))
                }
                PageLayoutMode.ID_CARD_2IN1 -> {
                    val baseIdx = outputPageIndex * 2
                    val frontIdx = selectedPageIndices[baseIdx]
                    val backIdx = selectedPageIndices.getOrNull(baseIdx + 1)
                    val slotEntries = mutableListOf(slots[0] to frontIdx)
                    if (backIdx != null && slots.size > 1) {
                        slotEntries += slots[1] to backIdx
                    }
                    renderSourcePagesIntoSlots(
                        info = info,
                        canvas = canvas,
                        sheetBitmap = sheet,
                        slotPages = slotEntries,
                        rotationDegrees = options.rotationDegrees,
                        fitInside = true,
                        maxSheetDim = max(targetW, targetH)
                    )
                    if (backIdx == null && slots.size > 1) {
                        val backSlot = slots[1]
                        val backBmp = secondaryIdBackBitmap?.takeIf { !it.isRecycled }
                        if (backBmp != null) {
                            drawBitmapIntoSlot(canvas, backBmp, backSlot, options.rotationDegrees, fitInside = true)
                        } else {
                            drawIdBackPlaceholder(canvas, backSlot, min(targetW, targetH))
                        }
                    }
                    drawIdCutGuides(canvas, slots, targetW, targetH)
                }
                PageLayoutMode.PASSPORT_GRID -> {
                    val srcPageIdx = selectedPageIndices[outputPageIndex]
                    renderPassportGridTiles(
                        info = info,
                        pageIndex = srcPageIdx,
                        canvas = canvas,
                        slots = slots,
                        rotationDegrees = options.rotationDegrees,
                        maxSheetDim = max(targetW, targetH)
                    )
                    drawPassportCropMarks(canvas, slots, min(targetW, targetH))
                }
                PageLayoutMode.STANDARD -> Unit
            }

            return applyBitmapTransforms(sheet, options)
        } catch (t: Throwable) {
            sheet.recycle()
            throw t
        }
    }

    private fun applyBitmapTransforms(bmp: Bitmap, options: PrintJobOptions): Bitmap {
        val matrixArray = buildColorAdjustmentArray(
            brightness = options.brightness,
            contrast = options.contrast,
            saturation = options.saturation
        ) ?: return bmp

        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix(matrixArray))
            }
            canvas.drawBitmap(bmp, 0f, 0f, paint)
            if (out !== bmp) bmp.recycle()
            out
        } catch (t: Throwable) {
            out.recycle()
            throw t
        }
    }

    private fun renderSourcePagesIntoSlots(
        info: DocumentInfo,
        canvas: Canvas,
        sheetBitmap: Bitmap,
        slotPages: List<Pair<GridSlot, Int>>,
        rotationDegrees: Int,
        fitInside: Boolean,
        maxSheetDim: Int
    ) {
        if (slotPages.isEmpty()) return
        when (info.kind) {
            SourceKind.PDF -> ParcelFileDescriptor.open(info.stagedFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for ((slot, pageIdx) in slotPages) {
                        if (pageIdx !in 0 until renderer.pageCount) continue
                        renderer.openPage(pageIdx).use { page ->
                            val matrix = computeRotatedFitMatrix(
                                srcW = page.width.toFloat(),
                                srcH = page.height.toFloat(),
                                slot = slot,
                                rotationDegrees = rotationDegrees,
                                fitInside = fitInside
                            )
                            val clip = Rect(
                                floor(slot.left.toDouble()).toInt().coerceIn(0, sheetBitmap.width),
                                floor(slot.top.toDouble()).toInt().coerceIn(0, sheetBitmap.height),
                                ceil(slot.right.toDouble()).toInt().coerceIn(0, sheetBitmap.width),
                                ceil(slot.bottom.toDouble()).toInt().coerceIn(0, sheetBitmap.height)
                            )
                            if (clip.width() > 0 && clip.height() > 0) {
                                page.render(sheetBitmap, clip, matrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            }
                        }
                    }
                }
            }
            SourceKind.IMAGE -> {
                val raw = decodeOrientedFileBitmap(info.stagedFile, maxSheetDim) ?: return
                try {
                    for ((slot, pageIdx) in slotPages) {
                        if (pageIdx == 0) {
                            drawBitmapIntoSlot(canvas, raw, slot, rotationDegrees, fitInside)
                        }
                    }
                } finally {
                    raw.recycle()
                }
            }
            SourceKind.TEXT -> {
                for ((slot, pageIdx) in slotPages) {
                    val slotW = slot.width.roundToInt().coerceAtLeast(1)
                    val slotH = slot.height.roundToInt().coerceAtLeast(1)
                    val normDeg = normalizeRotationDegrees(rotationDegrees)
                    val renderW = if (normDeg == 90 || normDeg == 270) slotH else slotW
                    val renderH = if (normDeg == 90 || normDeg == 270) slotW else slotH
                    val textBmp = renderTextPage(info.stagedFile, pageIdx, renderW, renderH) ?: continue
                    try {
                        drawBitmapIntoSlot(canvas, textBmp, slot, rotationDegrees, fitInside = true)
                    } finally {
                        textBmp.recycle()
                    }
                }
            }
        }
    }

    private fun renderPassportGridTiles(
        info: DocumentInfo,
        pageIndex: Int,
        canvas: Canvas,
        slots: List<GridSlot>,
        rotationDegrees: Int,
        maxSheetDim: Int
    ) {
        if (slots.isEmpty()) return
        val sampleSlot = slots.first()
        val tileW = ceil(sampleSlot.width.toDouble()).toInt().coerceAtLeast(1)
        val tileH = ceil(sampleSlot.height.toDouble()).toInt().coerceAtLeast(1)

        val tileBmp: Bitmap? = when (info.kind) {
            SourceKind.PDF -> ParcelFileDescriptor.open(info.stagedFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return@use null
                    val bmp = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
                    try {
                        bmp.eraseColor(Color.WHITE)
                        renderer.openPage(pageIndex).use { page ->
                            val matrix = computeRotatedFitMatrix(
                                srcW = page.width.toFloat(),
                                srcH = page.height.toFloat(),
                                slot = GridSlot(0f, 0f, tileW.toFloat(), tileH.toFloat()),
                                rotationDegrees = rotationDegrees,
                                fitInside = false
                            )
                            page.render(bmp, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        }
                        bmp
                    } catch (t: Throwable) {
                        bmp.recycle()
                        throw t
                    }
                }
            }
            SourceKind.IMAGE -> {
                if (pageIndex != 0) null else decodeOrientedFileBitmap(info.stagedFile, max(maxSheetDim, max(tileW, tileH)))
            }
            SourceKind.TEXT -> renderRotatedTextPage(info.stagedFile, pageIndex, tileW, tileH, rotationDegrees)
        }

        if (tileBmp == null) return
        try {
            val usePreRotated = info.kind != SourceKind.IMAGE
            val deg = if (usePreRotated) 0 else rotationDegrees
            for (slot in slots) {
                drawBitmapIntoSlot(canvas, tileBmp, slot, deg, fitInside = false)
            }
        } finally {
            tileBmp.recycle()
        }
    }

    private fun drawBitmapIntoSlot(
        canvas: Canvas,
        src: Bitmap,
        slot: GridSlot,
        rotationDegrees: Int,
        fitInside: Boolean
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val matrix = computeRotatedFitMatrix(
            srcW = src.width.toFloat(),
            srcH = src.height.toFloat(),
            slot = slot,
            rotationDegrees = rotationDegrees,
            fitInside = fitInside
        )
        canvas.save()
        canvas.clipRect(slot.left, slot.top, slot.right, slot.bottom)
        canvas.drawBitmap(src, matrix, paint)
        canvas.restore()
    }

    private fun drawSubtleSlotBorders(canvas: Canvas, slots: List<GridSlot>, minDim: Int) {
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(55, 110, 118, 126)
            style = Paint.Style.STROKE
            strokeWidth = (minDim / 900f).coerceIn(1f, 2.5f)
        }
        for (slot in slots) {
            canvas.drawRect(slot.left, slot.top, slot.right, slot.bottom, borderPaint)
        }
    }

    private fun drawIdBackPlaceholder(canvas: Canvas, slot: GridSlot, minDim: Int) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(248, 246, 242)
            style = Paint.Style.FILL
        }
        canvas.drawRect(slot.left, slot.top, slot.right, slot.bottom, bgPaint)
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(130, 136, 144)
            textSize = (minDim * 0.022f).coerceIn(14f, 44f)
            textAlign = Paint.Align.CENTER
        }
        val cy = (slot.top + slot.bottom) / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText("BACK SIDE", (slot.left + slot.right) / 2f, cy, textPaint)
    }

    private fun drawIdCutGuides(canvas: Canvas, slots: List<GridSlot>, sheetW: Int, sheetH: Int) {
        val minDim = min(sheetW, sheetH)
        val stroke = (minDim / 800f).coerceIn(1f, 3f)
        val dash = (minDim * 0.012f).coerceIn(6f, 24f)
        val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(140, 145, 152)
            style = Paint.Style.STROKE
            strokeWidth = stroke
            pathEffect = DashPathEffect(floatArrayOf(dash, dash * 0.7f), 0f)
        }
        for (slot in slots) {
            canvas.drawRect(slot.left, slot.top, slot.right, slot.bottom, guidePaint)
        }
        if (slots.size >= 2) {
            val s0 = slots[0]
            val s1 = slots[1]
            if (sheetW >= sheetH) {
                val midX = (s0.right + s1.left) / 2f
                val pad = minDim * 0.04f
                canvas.drawLine(midX, pad, midX, sheetH - pad, guidePaint)
            } else {
                val midY = (s0.bottom + s1.top) / 2f
                val pad = minDim * 0.04f
                canvas.drawLine(pad, midY, sheetW - pad, midY, guidePaint)
            }
        }
    }

    private fun drawPassportCropMarks(canvas: Canvas, slots: List<GridSlot>, minDim: Int) {
        val stroke = (minDim / 900f).coerceIn(1f, 2.5f)
        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 115, 122)
            style = Paint.Style.STROKE
            strokeWidth = stroke
        }
        for (slot in slots) {
            val len = min(slot.width, slot.height) * 0.09f
            // Top-left
            canvas.drawLine(slot.left, slot.top, slot.left + len, slot.top, markPaint)
            canvas.drawLine(slot.left, slot.top, slot.left, slot.top + len, markPaint)
            // Top-right
            canvas.drawLine(slot.right - len, slot.top, slot.right, slot.top, markPaint)
            canvas.drawLine(slot.right, slot.top, slot.right, slot.top + len, markPaint)
            // Bottom-left
            canvas.drawLine(slot.left, slot.bottom, slot.left + len, slot.bottom, markPaint)
            canvas.drawLine(slot.left, slot.bottom - len, slot.left, slot.bottom, markPaint)
            // Bottom-right
            canvas.drawLine(slot.right - len, slot.bottom, slot.right, slot.bottom, markPaint)
            canvas.drawLine(slot.right, slot.bottom - len, slot.right, slot.bottom, markPaint)
        }
    }

    private fun renderRotatedTextPage(
        staged: File,
        pageIndex: Int,
        targetW: Int,
        targetH: Int,
        rotationDegrees: Int
    ): Bitmap? {
        val normDeg = normalizeRotationDegrees(rotationDegrees)
        if (normDeg == 0) {
            return renderTextPage(staged, pageIndex, targetW, targetH)
        }
        val quarterTurn = normDeg == 90 || normDeg == 270
        val srcW = if (quarterTurn) targetH else targetW
        val srcH = if (quarterTurn) targetW else targetH
        val rendered = renderTextPage(staged, pageIndex, srcW, srcH) ?: return null
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            drawBitmapIntoSlot(
                canvas = canvas,
                src = rendered,
                slot = GridSlot(0f, 0f, targetW.toFloat(), targetH.toFloat()),
                rotationDegrees = normDeg,
                fitInside = true
            )
            out
        } catch (t: Throwable) {
            out.recycle()
            throw t
        } finally {
            rendered.recycle()
        }
    }

    private fun renderTextPage(staged: File, pageIndex: Int, targetW: Int, targetH: Int): Bitmap? {
        if (targetW <= 0 || targetH <= 0) return null
        val text = runCatching { readBoundedText(staged) }.getOrNull() ?: return null
        val slices = paginateText(text)
        if (pageIndex !in slices.indices) return null

        val fitScale = min(
            targetW.toFloat() / TEXT_REF_WIDTH_PX.toFloat(),
            targetH.toFloat() / TEXT_REF_HEIGHT_PX.toFloat()
        )
        val margin = (TEXT_MARGIN_PX * fitScale).roundToInt().coerceAtMost(min(targetW, targetH) / 4)
        val contentWidth = (targetW - margin * 2).coerceAtLeast(1)
        val contentHeight = (targetH - margin * 2).coerceAtLeast(1)
        val pageText = slices[pageIndex]
        val lineExtra = 4f * fitScale

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 34, 44)
            textSize = 18.5f * fitScale
            typeface = android.graphics.Typeface.MONOSPACE
        }
        var layout = StaticLayout.Builder.obtain(pageText, 0, pageText.length, paint, contentWidth)
            .setLineSpacing(lineExtra, 1.15f)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        if (layout.height > contentHeight && layout.height > 0) {
            paint.textSize *= (contentHeight.toFloat() / layout.height.toFloat()) * 0.98f
            layout = StaticLayout.Builder.obtain(pageText, 0, pageText.length, paint, contentWidth)
                .setLineSpacing(lineExtra * (contentHeight.toFloat() / layout.height.toFloat()), 1.15f)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
        }

        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.save()
            canvas.translate(margin.toFloat(), margin.toFloat())
            layout.draw(canvas)
            canvas.restore()
            return bitmap
        } catch (t: Throwable) {
            bitmap.recycle()
            throw t
        }
    }

    internal fun paginateText(raw: String, maxCharsPerLine: Int = 78, linesPerPage: Int = 48): List<String> {
        val safeCols = maxCharsPerLine.coerceAtLeast(1)
        val safeRows = linesPerPage.coerceAtLeast(1)
        if (raw.isBlank()) return listOf("")
        val wrapped = mutableListOf<String>()
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        for (paragraph in normalized.split('\n')) {
            if (paragraph.length <= safeCols) {
                wrapped += paragraph
            } else {
                var i = 0
                while (i < paragraph.length) {
                    val end = min(i + safeCols, paragraph.length)
                    wrapped += paragraph.substring(i, end)
                    i = end
                }
            }
        }
        if (wrapped.isEmpty()) return listOf("")
        val pages = mutableListOf<String>()
        var idx = 0
        while (idx < wrapped.size) {
            val end = min(idx + safeRows, wrapped.size)
            pages += wrapped.subList(idx, end).joinToString("\n")
            idx = end
        }
        return pages
    }

    fun renderPfdPagesToBitmaps(
        pfd: ParcelFileDescriptor,
        targetWidth: Int,
        targetHeight: Int,
        fitInside: Boolean = true,
        onPage: (pageIndex: Int, totalPages: Int, bitmap: Bitmap) -> Boolean
    ) {
        require(targetWidth > 0 && targetHeight > 0) {
            "Invalid target dimensions: ${targetWidth}x$targetHeight"
        }
        val marginPx = if (fitInside) {
            val pxPerMm = min(targetWidth / 210f, targetHeight / 297f)
            (pxPerMm * 3.5f).roundToInt()
        } else {
            0
        }
        val slot = GridSlot(
            marginPx.toFloat(),
            marginPx.toFloat(),
            (targetWidth - marginPx).toFloat(),
            (targetHeight - marginPx).toFloat()
        )
        PdfRenderer(pfd).use { renderer ->
            val total = renderer.pageCount
            for (i in 0 until total) {
                val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                val continueJob = try {
                    renderer.openPage(i).use { page ->
                        val matrix = computeRotatedFitMatrix(
                            srcW = page.width.toFloat(),
                            srcH = page.height.toFloat(),
                            slot = slot,
                            rotationDegrees = 0,
                            fitInside = fitInside
                        )
                        page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    }
                    onPage(i, total, bitmap)
                } finally {
                    bitmap.recycle()
                }
                if (!continueJob) break
            }
        }
    }

    /**
     * Generates a clean-room CMYK + Black nozzle-check & alignment page for IPP-only printers
     * or printers that do not expose REMOTE1 diagnostics over raw TCP 9100.
     */
    fun renderNozzleCheckBitmap(widthPx: Int, heightPx: Int): Bitmap {
        val w = widthPx.coerceAtLeast(600)
        val h = heightPx.coerceAtLeast(800)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val margin = w * 0.08f
        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (w * 0.026f).coerceAtLeast(22f)
            isFakeBoldText = true
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(48, 48, 48)
            textSize = (w * 0.018f).coerceAtLeast(15f)
        }
        canvas.drawText("OpenPrint Studio - Printhead Nozzle Check Pattern", margin, margin + titlePaint.textSize, titlePaint)
        canvas.drawText("Verify all stepped channel bars below have unbroken fine lines and solid density.", margin, margin + titlePaint.textSize * 2.2f, labelPaint)

        val channels = listOf(
            "BK (Black)" to Color.BLACK,
            "C (Cyan)" to Color.CYAN,
            "M (Magenta)" to Color.MAGENTA,
            "Y (Yellow)" to Color.YELLOW
        )
        var topY = margin + titlePaint.textSize * 3.5f
        val bandH = ((h - topY - margin * 2f) / channels.size).coerceAtLeast(80f)
        val contentW = w - margin * 2f

        channels.forEach { (name, color) ->
            canvas.drawText(name, margin, topY + labelPaint.textSize, labelPaint)
            val barTop = topY + labelPaint.textSize * 1.6f
            val blockH = (bandH * 0.48f).coerceAtLeast(36f)

            // Solid swatch on left for ink density check
            inkPaint.color = color
            inkPaint.style = Paint.Style.FILL
            canvas.drawRect(margin, barTop, margin + contentW * 0.16f, barTop + blockH, inkPaint)
            inkPaint.color = Color.BLACK
            inkPaint.style = Paint.Style.STROKE
            inkPaint.strokeWidth = 2f
            canvas.drawRect(margin, barTop, margin + contentW * 0.16f, barTop + blockH, inkPaint)

            // Stepped micro-nozzle grid lines across the rest of the band
            val gridStart = margin + contentW * 0.20f
            val gridW = contentW * 0.80f
            val cols = 20
            val colW = gridW / cols
            val rows = 4
            val segH = blockH / (rows * 2f)
            inkPaint.color = color
            inkPaint.strokeWidth = (h / 900f).coerceIn(1.5f, 4f)
            for (c in 0 until cols) {
                val x0 = gridStart + c * colW + colW * 0.1f
                val x1 = x0 + colW * 0.8f
                val y = barTop + (c % rows) * (blockH / rows) + segH
                canvas.drawLine(x0, y, x1, y, inkPaint)
                canvas.drawLine(x0, y + segH * 0.8f, x1, y + segH * 0.8f, inkPaint)
            }
            topY += bandH
        }
        return bitmap
    }

    /**
     * Generates a clean-room Printhead Alignment calibration sheet with horizontal and vertical
     * Vernier calibration pairs numbered `#1` through `#7` across three alignment banks.
     */
    fun renderAlignmentPatternBitmap(widthPx: Int, heightPx: Int): Bitmap {
        val w = widthPx.coerceAtLeast(600)
        val h = heightPx.coerceAtLeast(800)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val margin = w * 0.08f
        val contentW = w - margin * 2f

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (w * 0.026f).coerceAtLeast(22f)
            isFakeBoldText = true
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(48, 48, 48)
            textSize = (w * 0.017f).coerceAtLeast(14f)
        }
        val bankLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (w * 0.019f).coerceAtLeast(16f)
            isFakeBoldText = true
        }
        val numPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(32, 32, 32)
            textSize = (w * 0.017f).coerceAtLeast(14f)
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 184, 190)
            style = Paint.Style.STROKE
            strokeWidth = (w / 1000f).coerceIn(1f, 2.5f)
        }
        val refPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val vernierPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 120, 190)
            style = Paint.Style.FILL
        }

        canvas.drawText(
            "OpenPrint Studio - Printhead Alignment Sheet",
            margin,
            margin + titlePaint.textSize,
            titlePaint
        )
        canvas.drawText(
            "Select the pair (#1-#7) in each bank where upper and lower bars align with minimal offset.",
            margin,
            margin + titlePaint.textSize * 2.15f,
            subtitlePaint
        )

        val banks = listOf(
            Triple("Bank A: Bi-Directional Carriage (Coarse)", true, (w * 0.0032f).coerceAtLeast(2f)),
            Triple("Bank B: Bi-Directional Carriage (Fine)", true, (w * 0.0014f).coerceAtLeast(1f)),
            Triple("Bank C: Paper Feed / Vertical Alignment", false, (h * 0.0018f).coerceAtLeast(1.2f))
        )

        var topY = margin + titlePaint.textSize * 3.2f
        val bankStride = ((h - topY - margin) / banks.size).coerceAtLeast(120f)
        val colCount = 7
        val colW = contentW / colCount

        for ((title, horizontalVernier, stepPx) in banks) {
            canvas.drawText(title, margin, topY + bankLabelPaint.textSize, bankLabelPaint)
            val boxTop = topY + bankLabelPaint.textSize * 1.45f
            val boxH = (bankStride * 0.72f).coerceAtLeast(70f)
            canvas.drawRect(margin, boxTop, margin + contentW, boxTop + boxH, framePaint)

            val labelY = boxTop + numPaint.textSize * 1.2f
            val patternTop = labelY + numPaint.textSize * 0.6f
            val patternH = (boxTop + boxH - patternTop - boxH * 0.08f).coerceAtLeast(30f)

            for (idx in 0 until colCount) {
                val colCenterX = margin + colW * (idx + 0.5f)
                canvas.drawText("#${idx + 1}", colCenterX, labelY, numPaint)

                val offset = (idx - 3) * stepPx
                if (horizontalVernier) {
                    // Upper fixed vertical tick bars + lower Vernier-shifted vertical tick bars
                    val barW = (colW * 0.08f).coerceIn(2f, 8f)
                    val halfH = patternH * 0.44f
                    val gapY = patternH * 0.10f
                    val tickSpacing = barW * 2.2f
                    for (t in -1..1) {
                        val baseX = colCenterX + t * tickSpacing
                        canvas.drawRect(
                            baseX - barW / 2f,
                            patternTop,
                            baseX + barW / 2f,
                            patternTop + halfH,
                            refPaint
                        )
                        canvas.drawRect(
                            baseX + offset - barW / 2f,
                            patternTop + halfH + gapY,
                            baseX + offset + barW / 2f,
                            patternTop + halfH * 2f + gapY,
                            vernierPaint
                        )
                    }
                } else {
                    // Left fixed horizontal bars + right Vernier-shifted horizontal bars
                    val barH = (patternH * 0.10f).coerceIn(2f, 7f)
                    val halfW = colW * 0.34f
                    val gapX = colW * 0.06f
                    val midY = patternTop + patternH / 2f
                    for (t in -1..1) {
                        val baseY = midY + t * (barH * 2.4f)
                        canvas.drawRect(
                            colCenterX - gapX / 2f - halfW,
                            baseY - barH / 2f,
                            colCenterX - gapX / 2f,
                            baseY + barH / 2f,
                            refPaint
                        )
                        canvas.drawRect(
                            colCenterX + gapX / 2f,
                            baseY + offset - barH / 2f,
                            colCenterX + gapX / 2f + halfW,
                            baseY + offset + barH / 2f,
                            vernierPaint
                        )
                    }
                }
            }
            topY += bankStride
        }

        return bitmap
    }

    fun encodeBitmapToJpegBytes(bitmap: Bitmap, quality: Int = 92): ByteArray {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), baos)
        return baos.toByteArray()
    }

    private fun decodeOrientedFileBitmap(file: File, maxDim: Int): Bitmap? {
        val path = file.absolutePath
        val safeMax = maxDim.coerceAtLeast(1)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (
            bounds.outWidth / sampleSize > safeMax * 2 ||
            bounds.outHeight / sampleSize > safeMax * 2 ||
            (bounds.outWidth.toLong() / sampleSize) * (bounds.outHeight.toLong() / sampleSize) > MAX_DECODE_PIXELS
        ) {
            sampleSize *= 2
        }

        var decoded: Bitmap? = null
        for (attempt in 0 until 3) {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            try {
                decoded = BitmapFactory.decodeFile(path, opts)
                break
            } catch (_: OutOfMemoryError) {
                System.gc()
                sampleSize *= 2
            }
        }
        val baseBitmap = decoded ?: return null

        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = exifTransformMatrix(orientation) ?: return baseBitmap

        return try {
            val transformed = Bitmap.createBitmap(
                baseBitmap,
                0,
                0,
                baseBitmap.width,
                baseBitmap.height,
                matrix,
                true
            )
            if (transformed !== baseBitmap) baseBitmap.recycle()
            transformed
        } catch (_: OutOfMemoryError) {
            // Fall back to already-decoded bitmap rather than aborting render on low-RAM devices
            baseBitmap
        }
    }

    private fun exifTransformMatrix(orientation: Int): Matrix? = when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Matrix().apply { postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { postRotate(180f) }
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> Matrix().apply { postScale(1f, -1f) }
        ExifInterface.ORIENTATION_TRANSPOSE -> Matrix().apply {
            postRotate(90f)
            postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { postRotate(90f) }
        ExifInterface.ORIENTATION_TRANSVERSE -> Matrix().apply {
            postRotate(270f)
            postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { postRotate(270f) }
        else -> null
    }

    /**
     * Computes `[scale, translateX, translateY]` for centered aspect-preserving placement.
     * `fitInside = true` fits cleanly inside the paper bounds; `fitInside = false` performs
     * borderless center-crop fill across the entire sheet.
     */
    internal fun computeFitTransform(
        srcW: Float,
        srcH: Float,
        dstW: Float,
        dstH: Float,
        fitInside: Boolean
    ): FloatArray {
        val sx = dstW / srcW.coerceAtLeast(1f)
        val sy = dstH / srcH.coerceAtLeast(1f)
        val scale = if (fitInside) min(sx, sy) else max(sx, sy)
        val dx = (dstW - srcW * scale) / 2f
        val dy = (dstH - srcH * scale) / 2f
        return floatArrayOf(scale, dx, dy)
    }

    private fun normalizeRotationDegrees(degrees: Int): Int = ((degrees % 360) + 360) % 360

    private fun computeRotatedFitMatrix(
        srcW: Float,
        srcH: Float,
        slot: GridSlot,
        rotationDegrees: Int,
        fitInside: Boolean
    ): Matrix {
        val normDeg = normalizeRotationDegrees(rotationDegrees)
        val safeSrcW = srcW.coerceAtLeast(1f)
        val safeSrcH = srcH.coerceAtLeast(1f)
        val (effSrcW, effSrcH) = when (normDeg) {
            0, 180 -> safeSrcW to safeSrcH
            90, 270 -> safeSrcH to safeSrcW
            else -> {
                val rad = Math.toRadians(normDeg.toDouble())
                val cosA = abs(cos(rad)).toFloat()
                val sinA = abs(sin(rad)).toFloat()
                (safeSrcW * cosA + safeSrcH * sinA).coerceAtLeast(1f) to
                    (safeSrcW * sinA + safeSrcH * cosA).coerceAtLeast(1f)
            }
        }
        val sx = slot.width / effSrcW
        val sy = slot.height / effSrcH
        val scale = if (fitInside) min(sx, sy) else max(sx, sy)
        return Matrix().apply {
            postTranslate(-srcW / 2f, -srcH / 2f)
            if (normDeg != 0) postRotate(normDeg.toFloat())
            postScale(scale, scale)
            postTranslate(slot.left + slot.width / 2f, slot.top + slot.height / 2f)
        }
    }

    private fun computeFitMatrix(
        srcW: Float,
        srcH: Float,
        dstW: Float,
        dstH: Float,
        fitInside: Boolean
    ): Matrix {
        val (scale, dx, dy) = computeFitTransform(srcW, srcH, dstW, dstH, fitInside)
        return Matrix().apply {
            postScale(scale, scale)
            postTranslate(dx, dy)
        }
    }
}
