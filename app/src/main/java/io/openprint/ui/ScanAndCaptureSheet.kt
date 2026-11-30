package io.openprint.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.openprint.engine.discovery.MdnsDiscovery
import io.openprint.engine.discovery.PrinterStore
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.UserFacingErrorFormatter
import io.openprint.engine.scan.DocumentScanProcessor
import io.openprint.engine.scan.EsclCapabilities
import io.openprint.engine.scan.EsclScannerClient
import io.openprint.engine.scan.EsclScannerEndpoint
import io.openprint.ui.theme.StudioBadgeTone
import io.openprint.ui.theme.StudioCard
import io.openprint.ui.theme.StudioChoiceChip
import io.openprint.ui.theme.StudioIconButton
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioMotion
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.StudioPrimaryButton
import io.openprint.ui.theme.StudioSecondaryButton
import io.openprint.ui.theme.StudioSectionLabel
import io.openprint.ui.theme.StudioSegmentedControl
import io.openprint.ui.theme.StudioSpacing
import io.openprint.ui.theme.StudioStatusBadge
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.dialogEntrance
import io.openprint.ui.theme.isReducedMotion
import io.openprint.ui.theme.studioImpact
import io.openprint.ui.theme.studioTick
import io.openprint.ui.theme.tabular
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Design Read: Precision darkroom capture workbench combining warm paper / darkroom charcoal
 * surfaces, a calibrated flatbed platen viewport, 4-point perspective straightening, and
 * a tactile multi-page batch queue with per-page BCS adjustments, >=44dp controls, and
 * reduced-motion support.
 */

data class CapturedScanPage(
    val id: Long,
    val label: String,
    val sourceBitmap: Bitmap,
    val processedBitmap: Bitmap,
    val highContrast: Boolean = false,
    val rotationDegrees: Int = 0
)

private data class ScanPageBcs(
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f
) {
    val isDefault: Boolean
        get() = brightness == 0f && contrast == 1f && saturation == 1f
}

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
}

private fun processScanPageBitmap(
    source: Bitmap,
    highContrast: Boolean,
    rotationDegrees: Int,
    bcs: ScanPageBcs
): Bitmap {
    val enhanced = DocumentScanProcessor.enhanceDocumentBitmap(
        source = source,
        highContrastMono = highContrast,
        rotationDegrees = rotationDegrees
    )
    if (bcs.isDefault || enhanced.isRecycled) return enhanced

    val out = Bitmap.createBitmap(
        enhanced.width.coerceAtLeast(1),
        enhanced.height.coerceAtLeast(1),
        Bitmap.Config.ARGB_8888
    )
    val canvas = AndroidCanvas(out)
    val satMatrix = AndroidColorMatrix().apply { setSaturation(bcs.saturation.coerceIn(0f, 2f)) }
    val c = bcs.contrast.coerceIn(0.4f, 2.2f)
    val translate = (-0.5f * c + 0.5f) * 255f + (bcs.brightness.coerceIn(-60f, 60f) * 2.55f)
    val bcMatrix = AndroidColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, translate,
            0f, c, 0f, 0f, translate,
            0f, 0f, c, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    satMatrix.postConcat(bcMatrix)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(satMatrix)
    }
    canvas.drawBitmap(enhanced, 0f, 0f, paint)
    return out
}

@Composable
fun ScanAndCaptureSheet(
    selectedPrinter: DiscoveredPrinter?,
    scanPages: List<CapturedScanPage>,
    isPrinting: Boolean,
    onScanPagesChange: (List<CapturedScanPage>) -> Unit,
    onPrintBitmaps: (List<Bitmap>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var discoverySeed by remember { mutableIntStateOf(0) }
    var discoveredScanners by remember { mutableStateOf<List<EsclScannerEndpoint>>(emptyList()) }
    var manualScanners by remember { mutableStateOf<List<EsclScannerEndpoint>>(emptyList()) }
    var isDiscovering by remember { mutableStateOf(true) }
    var selectedScannerId by rememberSaveable { mutableStateOf<String?>(PrinterStore.getLastSelectedScannerId(context)) }

    var showManualForm by rememberSaveable { mutableStateOf(false) }
    var manualHost by rememberSaveable { mutableStateOf("") }
    var manualPort by rememberSaveable { mutableStateOf("80") }
    var manualPath by rememberSaveable { mutableStateOf("/eSCL") }
    var manualTls by rememberSaveable { mutableStateOf(false) }
    var manualError by remember { mutableStateOf<String?>(null) }

    var capabilities by remember { mutableStateOf<EsclCapabilities?>(null) }
    var capsLoading by remember { mutableStateOf(false) }
    var capsError by remember { mutableStateOf<String?>(null) }
    var capsSeed by remember { mutableIntStateOf(0) }

    var selectedDpi by rememberSaveable { mutableIntStateOf(PrinterStore.getLastScanDpi(context)) }
    var selectedColorMode by rememberSaveable { mutableStateOf(PrinterStore.getLastScanColorMode(context)) }
    var selectedSource by rememberSaveable { mutableStateOf(PrinterStore.getLastScanSource(context)) }
    var isScanningPage by remember { mutableStateOf(false) }
    var scanPhaseText by remember { mutableStateOf("Connecting to scanner...") }
    var scanStatusMessage by remember { mutableStateOf<String?>(null) }
    var scanStatusIsError by remember { mutableStateOf(false) }

    var isExportingPdf by remember { mutableStateOf(false) }
    var queueStatusMessage by remember { mutableStateOf<String?>(null) }
    var queueStatusIsError by remember { mutableStateOf(false) }

    var editingPageId by remember { mutableStateOf<Long?>(null) }
    var pageBcsMap by remember { mutableStateOf<Map<Long, ScanPageBcs>>(emptyMap()) }

    LaunchedEffect(selectedScannerId) {
        if (!selectedScannerId.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                PrinterStore.setLastSelectedScannerId(context, selectedScannerId)
            }
        }
    }

    LaunchedEffect(selectedDpi, selectedColorMode, selectedSource) {
        withContext(Dispatchers.IO) {
            PrinterStore.setLastScanDpi(context, selectedDpi)
            PrinterStore.setLastScanColorMode(context, selectedColorMode)
            PrinterStore.setLastScanSource(context, selectedSource)
        }
    }

    val allScanners = remember(discoveredScanners, manualScanners) {
        ScanCaptureHelpers.mergeScannerEndpoints(discoveredScanners, manualScanners)
    }
    val selectedScanner = remember(allScanners, selectedScannerId) {
        allScanners.firstOrNull { it.id == selectedScannerId } ?: allScanners.firstOrNull()
    }

    LaunchedEffect(discoverySeed) {
        isDiscovering = true
        discoveredScanners = emptyList()
        try {
            MdnsDiscovery(context).discoverScanners().collect { endpoint ->
                val updated = ScanCaptureHelpers.mergeScannerEndpoints(discoveredScanners, listOf(endpoint))
                if (updated != discoveredScanners) {
                    discoveredScanners = updated
                }
                if (selectedScannerId == null) {
                    selectedScannerId = updated.firstOrNull()?.id ?: endpoint.id
                }
                isDiscovering = false
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            isDiscovering = false
        }
    }

    LaunchedEffect(selectedScanner?.id, capsSeed) {
        val target = selectedScanner
        if (target == null) {
            capabilities = null
            capsLoading = false
            capsError = null
            return@LaunchedEffect
        }
        capsLoading = true
        capsError = null
        val result = EsclScannerClient.getCapabilities(target)
        result.onSuccess { caps ->
            capabilities = caps
            val dpis = ScanCaptureHelpers.resolveDpiOptions(caps)
            if (selectedDpi !in dpis) selectedDpi = dpis.firstOrNull { it == 300 } ?: dpis.first()
            val colors = ScanCaptureHelpers.resolveColorOptions(caps)
            if (colors.none { it.equals(selectedColorMode, ignoreCase = true) }) {
                selectedColorMode = colors.first()
            }
            val sources = ScanCaptureHelpers.resolveSourceOptions(caps)
            if (sources.none { it.equals(selectedSource, ignoreCase = true) }) {
                selectedSource = sources.first()
            }
        }.onFailure { err ->
            capabilities = null
            capsError = err.message ?: "Could not query scanner capabilities"
        }
        capsLoading = false
    }

    val importImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                decodeSampledOrientedUri(context, uri, maxEdgePx = 2200)
            }
            if (bmp == null) {
                queueStatusMessage = "Could not decode selected image"
                queueStatusIsError = true
            } else {
                val nextNum = scanPages.size + 1
                val page = CapturedScanPage(
                    id = ScanCaptureHelpers.nextId(),
                    label = "Imported Page $nextNum",
                    sourceBitmap = bmp,
                    processedBitmap = bmp
                )
                onScanPagesChange(scanPages + page)
                haptic.studioImpact()
                queueStatusMessage = "Added Imported Page $nextNum to scan tray"
                queueStatusIsError = false
            }
        }
    }

    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri == null || scanPages.isEmpty()) return@rememberLauncherForActivityResult
        isExportingPdf = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val tempPdf = File(context.cacheDir, "scan_export_${System.currentTimeMillis()}.pdf")
                    try {
                        DocumentScanProcessor.saveBitmapsAsPdf(
                            context = context,
                            bitmaps = scanPages.map { it.processedBitmap },
                            outFile = tempPdf
                        )
                        val outStream = context.contentResolver.openOutputStream(destUri)
                            ?: error("Could not open destination PDF file")
                        outStream.use { dst ->
                            tempPdf.inputStream().use { src ->
                                src.copyTo(dst)
                                dst.flush()
                            }
                        }
                    } finally {
                        tempPdf.delete()
                    }
                }
            }
            isExportingPdf = false
            result.onSuccess {
                haptic.studioImpact()
                queueStatusMessage = "Exported ${scanPages.size} page(s) as PDF"
                queueStatusIsError = false
            }.onFailure { err ->
                queueStatusMessage = err.message ?: "PDF export failed"
                queueStatusIsError = true
            }
        }
    }

    editingPageId?.let { targetId ->
        val page = scanPages.firstOrNull { it.id == targetId }
        if (page != null) {
            val activeBcs = pageBcsMap[targetId] ?: ScanPageBcs()
            DocumentEdgeAdjusterDialog(
                page = page,
                onDismiss = { editingPageId = null },
                onApplyCropped = { warpedSource ->
                    scope.launch {
                        val processed = withContext(Dispatchers.IO) {
                            processScanPageBitmap(
                                source = warpedSource,
                                highContrast = page.highContrast,
                                rotationDegrees = page.rotationDegrees,
                                bcs = activeBcs
                            )
                        }
                        onScanPagesChange(
                            scanPages.map {
                                if (it.id == targetId) {
                                    it.copy(sourceBitmap = warpedSource, processedBitmap = processed)
                                } else {
                                    it
                                }
                            }
                        )
                        editingPageId = null
                        haptic.studioImpact()
                        queueStatusMessage = "Applied perspective crop to ${page.label}"
                        queueStatusIsError = false
                    }
                }
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)) {
        FlatbedScannerCard(
            allScanners = allScanners,
            selectedScanner = selectedScanner,
            capabilities = capabilities,
            capsLoading = capsLoading,
            capsError = capsError,
            isDiscovering = isDiscovering,
            showManualForm = showManualForm,
            manualHost = manualHost,
            manualPort = manualPort,
            manualPath = manualPath,
            manualTls = manualTls,
            manualError = manualError,
            selectedDpi = selectedDpi,
            selectedColorMode = selectedColorMode,
            selectedSource = selectedSource,
            isScanningPage = isScanningPage,
            scanPhaseText = scanPhaseText,
            scanStatusMessage = scanStatusMessage,
            scanStatusIsError = scanStatusIsError,
            onSelectScanner = { selectedScannerId = it },
            onToggleManualForm = { showManualForm = !showManualForm },
            onManualHostChange = { manualHost = it; manualError = null },
            onManualPortChange = { manualPort = it; manualError = null },
            onManualPathChange = { manualPath = it },
            onManualTlsChange = {
                val next = !manualTls
                manualTls = next
                if (manualPort == "80" && next) manualPort = "443"
                else if (manualPort == "443" && !next) manualPort = "80"
            },
            onConnectManual = {
                val ep = ScanCaptureHelpers.buildManualEndpoint(
                    rawHost = manualHost,
                    portText = manualPort,
                    rawPath = manualPath,
                    useTls = manualTls
                )
                if (ep == null) {
                    manualError = "Enter a valid scanner IP/hostname and port (1-65535)."
                } else {
                    manualError = null
                    manualScanners = manualScanners.filterNot { it.baseUrl() == ep.baseUrl() } + ep
                    selectedScannerId = ep.id
                    showManualForm = false
                    capsSeed++
                    haptic.studioImpact()
                }
            },
            onRefreshDiscovery = {
                haptic.studioTick()
                discoverySeed++
            },
            onRetryCaps = {
                haptic.studioTick()
                capsSeed++
            },
            onSelectDpi = { selectedDpi = it },
            onSelectColorMode = { selectedColorMode = it },
            onSelectSource = { selectedSource = it },
            onDismissStatus = { scanStatusMessage = null },
            onScanPage = {
                val ep = selectedScanner ?: return@FlatbedScannerCard
                if (isScanningPage) return@FlatbedScannerCard
                isScanningPage = true
                scanPhaseText = "Submitting scan job to ${ep.name}..."
                scanStatusMessage = null
                scope.launch {
                    val caps = capabilities
                    val reqW = caps?.maxWidth300ths?.takeIf { it in 300..2480 } ?: 2480
                    val reqH = caps?.maxHeight300ths?.takeIf { it in 300..3508 } ?: 3508
                    val scanRes = EsclScannerClient.scanPage(
                        endpoint = ep,
                        dpi = selectedDpi,
                        colorMode = selectedColorMode,
                        source = selectedSource,
                        width300ths = reqW,
                        height300ths = reqH,
                        onStatus = { phase -> scanPhaseText = phase }
                    )
                    scanPhaseText = "Reconstructing raster image..."
                    val decoded = scanRes.mapCatching { bytes ->
                        withContext(Dispatchers.IO) {
                            decodeSampledBitmapFromBytes(bytes, maxEdgePx = 2200)
                                ?: error("Scanner returned unsupported image format (${bytes.size} bytes)")
                        }
                    }
                    isScanningPage = false
                    decoded.onSuccess { bmp ->
                        val nextNum = scanPages.size + 1
                        val page = CapturedScanPage(
                            id = ScanCaptureHelpers.nextId(),
                            label = "Scan Page $nextNum (${selectedDpi} DPI)",
                            sourceBitmap = bmp,
                            processedBitmap = bmp
                        )
                        onScanPagesChange(scanPages + page)
                        haptic.studioImpact()
                        scanStatusMessage = "Scanned page $nextNum from ${ep.name}"
                        scanStatusIsError = false
                    }.onFailure { err ->
                        scanStatusMessage = err.message ?: "Scan failed"
                        scanStatusIsError = true
                    }
                }
            }
        )

        MultiPageQueueCard(
            scanPages = scanPages,
            pageBcsMap = pageBcsMap,
            isPrinting = isPrinting,
            isExportingPdf = isExportingPdf,
            queueStatusMessage = queueStatusMessage,
            queueStatusIsError = queueStatusIsError,
            selectedPrinter = selectedPrinter,
            onDismissStatus = { queueStatusMessage = null },
            onImportImage = { importImageLauncher.launch("image/*") },
            onClearPages = {
                haptic.studioTick()
                pageBcsMap = emptyMap()
                onScanPagesChange(emptyList())
            },
            onEditPageEdges = { pageId -> editingPageId = pageId },
            onToggleHighContrast = { page ->
                val nextContrast = !page.highContrast
                val activeBcs = pageBcsMap[page.id] ?: ScanPageBcs()
                scope.launch {
                    val updatedBmp = withContext(Dispatchers.IO) {
                        processScanPageBitmap(
                            source = page.sourceBitmap,
                            highContrast = nextContrast,
                            rotationDegrees = page.rotationDegrees,
                            bcs = activeBcs
                        )
                    }
                    onScanPagesChange(
                        scanPages.map {
                            if (it.id == page.id) it.copy(highContrast = nextContrast, processedBitmap = updatedBmp) else it
                        }
                    )
                    haptic.studioTick()
                }
            },
            onRotatePage = { page ->
                val nextRot = (page.rotationDegrees + 90) % 360
                val activeBcs = pageBcsMap[page.id] ?: ScanPageBcs()
                scope.launch {
                    val updatedBmp = withContext(Dispatchers.IO) {
                        processScanPageBitmap(
                            source = page.sourceBitmap,
                            highContrast = page.highContrast,
                            rotationDegrees = nextRot,
                            bcs = activeBcs
                        )
                    }
                    onScanPagesChange(
                        scanPages.map {
                            if (it.id == page.id) it.copy(rotationDegrees = nextRot, processedBitmap = updatedBmp) else it
                        }
                    )
                    haptic.studioTick()
                }
            },
            onUpdatePageBcs = { page, nextBcs ->
                pageBcsMap = if (nextBcs.isDefault) pageBcsMap - page.id else pageBcsMap + (page.id to nextBcs)
                scope.launch {
                    val updatedBmp = withContext(Dispatchers.IO) {
                        processScanPageBitmap(
                            source = page.sourceBitmap,
                            highContrast = page.highContrast,
                            rotationDegrees = page.rotationDegrees,
                            bcs = nextBcs
                        )
                    }
                    onScanPagesChange(
                        scanPages.map {
                            if (it.id == page.id) it.copy(processedBitmap = updatedBmp) else it
                        }
                    )
                }
            },
            onRemovePage = { page ->
                haptic.studioTick()
                pageBcsMap = pageBcsMap - page.id
                onScanPagesChange(scanPages.filterNot { it.id == page.id })
            },
            onMovePage = { from, to ->
                if (from in scanPages.indices && to in scanPages.indices && from != to) {
                    val list = scanPages.toMutableList()
                    val item = list.removeAt(from)
                    list.add(to, item)
                    onScanPagesChange(list)
                    haptic.studioTick()
                }
            },
            onExportPdf = { exportPdfLauncher.launch("OpenPrint_Scan.pdf") },
            onPrintBitmaps = onPrintBitmaps
        )
    }
}

// -------------------------------------------------------------------------
// Sub-Components: Flatbed Scanner Card with Calibrated Platen Viewport
// -------------------------------------------------------------------------

@Composable
private fun FlatbedScannerCard(
    allScanners: List<EsclScannerEndpoint>,
    selectedScanner: EsclScannerEndpoint?,
    capabilities: EsclCapabilities?,
    capsLoading: Boolean,
    capsError: String?,
    isDiscovering: Boolean,
    showManualForm: Boolean,
    manualHost: String,
    manualPort: String,
    manualPath: String,
    manualTls: Boolean,
    manualError: String?,
    selectedDpi: Int,
    selectedColorMode: String,
    selectedSource: String,
    isScanningPage: Boolean,
    scanPhaseText: String,
    scanStatusMessage: String?,
    scanStatusIsError: Boolean,
    onSelectScanner: (String) -> Unit,
    onToggleManualForm: () -> Unit,
    onManualHostChange: (String) -> Unit,
    onManualPortChange: (String) -> Unit,
    onManualPathChange: (String) -> Unit,
    onManualTlsChange: () -> Unit,
    onConnectManual: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onRetryCaps: () -> Unit,
    onSelectDpi: (Int) -> Unit,
    onSelectColorMode: (String) -> Unit,
    onSelectSource: (String) -> Unit,
    onDismissStatus: () -> Unit,
    onScanPage: () -> Unit
) {
    val colors = StudioPalette.current
    val reducedMotion = isReducedMotion()

    StudioCard(elevated = true) {
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
            // Atelier Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .background(colors.matteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                            .border(1.dp, colors.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                    ) {
                        StudioIcons.Scanner(tint = colors.inkPrimary, size = 20.dp)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Scan Studio",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = when {
                                isDiscovering && allScanners.isEmpty() -> "Searching local network..."
                                allScanners.isEmpty() -> "No eSCL scanners detected"
                                allScanners.size == 1 -> "1 scanner online"
                                else -> "${allScanners.size} scanners online"
                            },
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = colors.inkMuted
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.xs)) {
                    TextButton(
                        onClick = onToggleManualForm,
                        modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                    ) {
                        Text(
                            text = if (showManualForm) "Hide IP" else "Manual IP",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accentPressInk
                        )
                    }
                    StudioIconButton(
                        onClick = onRefreshDiscovery,
                        contentDescription = "Refresh scanner discovery"
                    ) {
                        StudioIcons.RadarScan(tint = colors.inkPrimary, size = 18.dp)
                    }
                }
            }

            // Composed Empty State when no scanners are discovered
            if (allScanners.isEmpty() && !showManualForm) {
                ScannerEmptyState(
                    isDiscovering = isDiscovering,
                    onRefreshDiscovery = onRefreshDiscovery,
                    onEnterManualIp = onToggleManualForm
                )
            }

            // Manual Endpoint Form
            AnimatedVisibility(
                visible = showManualForm,
                enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(StudioMotion.StandardDurationMs)) + expandVertically(),
                exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkVertically()
            ) {
                ManualScannerForm(
                    manualHost = manualHost,
                    manualPort = manualPort,
                    manualPath = manualPath,
                    manualTls = manualTls,
                    manualError = manualError,
                    onManualHostChange = onManualHostChange,
                    onManualPortChange = onManualPortChange,
                    onManualPathChange = onManualPathChange,
                    onManualTlsChange = onManualTlsChange,
                    onConnectManual = onConnectManual
                )
            }

            // Scanner Endpoint Selection Strip
            if (allScanners.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                ) {
                    allScanners.forEach { ep ->
                        val isSelected = ep.id == selectedScanner?.id
                        Surface(
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            color = if (isSelected) colors.accentPressSoft else colors.paperCanvas,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) colors.accentPress else colors.hairline
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                .bouncyClickable(targetScale = 0.97f, role = Role.RadioButton) {
                                    onSelectScanner(ep.id)
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = ep.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) colors.accentPressInk else colors.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${AddPrintersActivity.formatHostPort(ep.host, ep.port)}${ep.normalizedRootPath()} • ${if (ep.useTls) "HTTPS" else "HTTP"}",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = colors.inkMuted
                                )
                            }
                        }
                    }
                }
            }

            // Elevated Calibrated Flatbed Platen Viewport
            FlatbedPlatenViewport(
                isScanning = isScanningPage,
                scanPhaseText = scanPhaseText,
                selectedDpi = selectedDpi,
                selectedSource = selectedSource,
                hasScanner = selectedScanner != null
            )

            // Capabilities & Acquisition Controls
            if (selectedScanner != null) {
                HorizontalDivider(color = colors.hairline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(StudioSpacing.xs)
                    ) {
                        Text(
                            text = capabilities?.makeAndModel?.takeIf { it.isNotBlank() } ?: selectedScanner.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        StudioStatusBadge(
                            text = when {
                                capsLoading -> "Querying capabilities..."
                                capsError != null -> "Capabilities unavailable"
                                capabilities != null -> "Ready • ${selectedScanner.discoverySource}"
                                else -> selectedScanner.baseUrl()
                            },
                            tone = when {
                                capsError != null -> StudioBadgeTone.Alert
                                capsLoading -> StudioBadgeTone.Accent
                                else -> StudioBadgeTone.Ready
                            }
                        )
                    }
                    if (capsLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = colors.accentPress,
                            modifier = Modifier.size(20.dp)
                        )
                    } else if (capsError != null) {
                        TextButton(
                            onClick = onRetryCaps,
                            modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                        ) {
                            Text(
                                text = "Retry",
                                color = colors.accentPressInk,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                val dpiOptions = remember(capabilities) { ScanCaptureHelpers.resolveDpiOptions(capabilities) }
                val colorOptions = remember(capabilities) { ScanCaptureHelpers.resolveColorOptions(capabilities) }
                val sourceOptions = remember(capabilities) { ScanCaptureHelpers.resolveSourceOptions(capabilities) }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioSectionLabel(text = "Resolution (DPI)")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                    ) {
                        dpiOptions.forEach { dpi ->
                            StudioChoiceChip(
                                label = ScanCaptureHelpers.formatDpiLabel(dpi),
                                selected = selectedDpi == dpi,
                                onClick = { onSelectDpi(dpi) }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioSectionLabel(text = "Color Mode")
                    if (colorOptions.size in 2..3) {
                        val activeColor = colorOptions.firstOrNull { it.equals(selectedColorMode, ignoreCase = true) }
                            ?: colorOptions.first()
                        StudioSegmentedControl(
                            items = colorOptions,
                            selectedItem = activeColor,
                            onSelect = onSelectColorMode,
                            labelProvider = { ScanCaptureHelpers.formatColorModeLabel(it) }
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                        ) {
                            colorOptions.forEach { mode ->
                                StudioChoiceChip(
                                    label = ScanCaptureHelpers.formatColorModeLabel(mode),
                                    selected = selectedColorMode.equals(mode, ignoreCase = true),
                                    onClick = { onSelectColorMode(mode) }
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioSectionLabel(text = "Feed Source")
                    if (sourceOptions.size in 2..3) {
                        val activeSource = sourceOptions.firstOrNull { it.equals(selectedSource, ignoreCase = true) }
                            ?: sourceOptions.first()
                        StudioSegmentedControl(
                            items = sourceOptions,
                            selectedItem = activeSource,
                            onSelect = onSelectSource,
                            labelProvider = { ScanCaptureHelpers.formatSourceLabel(it) }
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                        ) {
                            sourceOptions.forEach { src ->
                                StudioChoiceChip(
                                    label = ScanCaptureHelpers.formatSourceLabel(src),
                                    selected = selectedSource.equals(src, ignoreCase = true),
                                    onClick = { onSelectSource(src) }
                                )
                            }
                        }
                    }
                }

                if (scanStatusMessage != null) {
                    StatusStrip(
                        message = scanStatusMessage,
                        isError = scanStatusIsError,
                        onDismiss = onDismissStatus
                    )
                }

                StudioPrimaryButton(
                    label = if (isScanningPage) "Scanning Page..." else "Scan Page",
                    enabled = !isScanningPage,
                    loading = isScanningPage,
                    onClick = onScanPage,
                    icon = { tint -> StudioIcons.Scanner(tint = tint, size = 18.dp) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ScannerEmptyState(
    isDiscovering: Boolean,
    onRefreshDiscovery: () -> Unit,
    onEnterManualIp: () -> Unit
) {
    val colors = StudioPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.matteWell, RoundedCornerShape(StudioPalette.ControlRadius))
            .border(1.dp, colors.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
            .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.xl)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .background(colors.sheetSurface, RoundedCornerShape(StudioPalette.ControlRadius))
                .border(1.dp, colors.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
        ) {
            if (isDiscovering) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = colors.accentPress,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                StudioIcons.RadarScan(tint = colors.inkMuted, size = 22.dp)
            }
        }
        StudioStatusBadge(
            text = if (isDiscovering) "Discovering" else "No Signal",
            tone = if (isDiscovering) StudioBadgeTone.Accent else StudioBadgeTone.Neutral
        )
        Text(
            text = if (isDiscovering) "Scanning for eSCL Devices" else "No Network Scanners Found",
            style = MaterialTheme.typography.titleMedium,
            color = colors.inkPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Ensure your AirScan / eSCL scanner is on the same Wi-Fi network, or connect directly by IP address.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp)
        )
        Spacer(modifier = Modifier.height(StudioSpacing.xs))
        Row(
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioSecondaryButton(
                label = "Rescan",
                onClick = onRefreshDiscovery,
                icon = { tint -> StudioIcons.RadarScan(tint = tint, size = 16.dp) }
            )
            StudioPrimaryButton(
                label = "Manual IP",
                onClick = onEnterManualIp
            )
        }
    }
}

@Composable
private fun ManualScannerForm(
    manualHost: String,
    manualPort: String,
    manualPath: String,
    manualTls: Boolean,
    manualError: String?,
    onManualHostChange: (String) -> Unit,
    onManualPortChange: (String) -> Unit,
    onManualPathChange: (String) -> Unit,
    onManualTlsChange: () -> Unit,
    onConnectManual: () -> Unit
) {
    val colors = StudioPalette.current
    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accentPress,
        unfocusedBorderColor = colors.hairline,
        focusedTextColor = colors.inkPrimary,
        unfocusedTextColor = colors.inkPrimary,
        focusedLabelColor = colors.accentPressInk,
        unfocusedLabelColor = colors.inkMuted
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.paperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
            .border(1.dp, colors.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
            .padding(StudioSpacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Manual eSCL Endpoint (Default 80 /eSCL)",
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
        ) {
            OutlinedTextField(
                value = manualHost,
                onValueChange = onManualHostChange,
                label = { Text("Host / IP") },
                placeholder = { Text("192.168.1.50") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                colors = tfColors,
                modifier = Modifier.weight(1.7f)
            )
            OutlinedTextField(
                value = manualPort,
                onValueChange = onManualPortChange,
                label = { Text("Port") },
                placeholder = { Text("80") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next
                ),
                colors = tfColors,
                modifier = Modifier.weight(0.9f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = manualPath,
                onValueChange = onManualPathChange,
                label = { Text("Path") },
                placeholder = { Text("/eSCL") },
                singleLine = true,
                colors = tfColors,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                color = if (manualTls) colors.accentPressSoft else colors.sheetSurface,
                border = BorderStroke(
                    1.dp,
                    if (manualTls) colors.accentPress else colors.hairline
                ),
                modifier = Modifier
                    .defaultMinSize(minWidth = 76.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                    .bouncyClickable(targetScale = 0.96f, role = Role.Switch, onClick = onManualTlsChange)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                    Text(
                        text = if (manualTls) "HTTPS" else "HTTP",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (manualTls) colors.accentPressInk else colors.inkPrimary
                    )
                }
            }
        }
        if (manualError != null) {
            Text(
                text = manualError,
                style = MaterialTheme.typography.labelSmall,
                color = colors.alertVenetian
            )
        }
        StudioSecondaryButton(
            label = "Connect Scanner",
            onClick = onConnectManual,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun FlatbedPlatenViewport(
    isScanning: Boolean,
    scanPhaseText: String,
    selectedDpi: Int,
    selectedSource: String,
    hasScanner: Boolean
) {
    val colors = StudioPalette.current
    val reducedMotion = isReducedMotion()

    val laserSweepFraction = if (isScanning && !reducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "scannerLaserSweep")
        val anim by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "laserSweep"
        )
        anim
    } else {
        0.5f
    }

    val targetHeight = if (isScanning) 156.dp else 118.dp
    val platenHeight by animateDpAsState(
        targetValue = targetHeight,
        animationSpec = if (reducedMotion) snap() else StudioMotion.snappySpring(),
        label = "platenHeight"
    )

    Surface(
        shape = RoundedCornerShape(StudioPalette.ControlRadius),
        color = Color(0xFF11161C),
        border = BorderStroke(1.dp, if (isScanning) colors.accentPress.copy(alpha = 0.65f) else colors.hairline),
        shadowElevation = if (isScanning) 4.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(platenHeight)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Precision calibration ruler markings along top & left optical bezel
                val majorTickColor = Color(0x52FFFFFF)
                val minorTickColor = Color(0x26FFFFFF)
                for (x in 12..w.toInt() step 12) {
                    val isMajor = x % 48 == 0
                    val isMedium = x % 24 == 0
                    val len = when {
                        isMajor -> 11f
                        isMedium -> 7f
                        else -> 4f
                    }
                    drawLine(
                        color = if (isMajor) majorTickColor else minorTickColor,
                        start = Offset(x.toFloat(), 0f),
                        end = Offset(x.toFloat(), len),
                        strokeWidth = if (isMajor) 1.5f else 1f
                    )
                }
                for (y in 12..h.toInt() step 12) {
                    val isMajor = y % 48 == 0
                    val isMedium = y % 24 == 0
                    val len = when {
                        isMajor -> 11f
                        isMedium -> 7f
                        else -> 4f
                    }
                    drawLine(
                        color = if (isMajor) majorTickColor else minorTickColor,
                        start = Offset(0f, y.toFloat()),
                        end = Offset(len, y.toFloat()),
                        strokeWidth = if (isMajor) 1.5f else 1f
                    )
                }

                // Aspect-locked A4 platen target frame
                val targetAspect = 0.707f
                val maxPaperH = h * 0.80f
                val maxPaperW = w * 0.68f
                val paperH = min(maxPaperH, maxPaperW / targetAspect)
                val paperW = paperH * targetAspect
                val pLeft = (w - paperW) / 2f
                val pTop = (h - paperH) / 2f

                drawRoundRect(
                    color = Color(0xFFF6F2EA).copy(alpha = if (isScanning) 0.14f else 0.08f),
                    topLeft = Offset(pLeft, pTop),
                    size = Size(paperW, paperH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = if (hasScanner) 0.28f else 0.14f),
                    topLeft = Offset(pLeft, pTop),
                    size = Size(paperW, paperH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx())
                )

                // Crisp corner registration brackets on the platen sheet
                val bracket = 10.dp.toPx()
                val bracketColor = if (hasScanner) colors.accentPress.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.25f)
                val bStroke = 1.5.dp.toPx()
                // Top-left
                drawLine(bracketColor, Offset(pLeft, pTop), Offset(pLeft + bracket, pTop), strokeWidth = bStroke)
                drawLine(bracketColor, Offset(pLeft, pTop), Offset(pLeft, pTop + bracket), strokeWidth = bStroke)
                // Top-right
                drawLine(bracketColor, Offset(pLeft + paperW - bracket, pTop), Offset(pLeft + paperW, pTop), strokeWidth = bStroke)
                drawLine(bracketColor, Offset(pLeft + paperW, pTop), Offset(pLeft + paperW, pTop + bracket), strokeWidth = bStroke)
                // Bottom-left
                drawLine(bracketColor, Offset(pLeft, pTop + paperH - bracket), Offset(pLeft, pTop + paperH), strokeWidth = bStroke)
                drawLine(bracketColor, Offset(pLeft, pTop + paperH), Offset(pLeft + bracket, pTop + paperH), strokeWidth = bStroke)
                // Bottom-right
                drawLine(bracketColor, Offset(pLeft + paperW - bracket, pTop + paperH), Offset(pLeft + paperW, pTop + paperH), strokeWidth = bStroke)
                drawLine(bracketColor, Offset(pLeft + paperW, pTop + paperH - bracket), Offset(pLeft + paperW, pTop + paperH), strokeWidth = bStroke)

                // Active scan laser beam
                if (isScanning) {
                    val currentY = pTop + paperH * laserSweepFraction
                    if (!reducedMotion) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    colors.accentPress.copy(alpha = 0.40f),
                                    colors.accentPress,
                                    Color.Transparent
                                ),
                                startY = (currentY - 24f).coerceAtLeast(pTop),
                                endY = (currentY + 14f).coerceAtMost(pTop + paperH)
                            ),
                            topLeft = Offset(pLeft, (currentY - 24f).coerceAtLeast(pTop)),
                            size = Size(paperW, 38f)
                        )
                    }
                    drawLine(
                        color = Color(0xFFFFD4C4),
                        start = Offset(pLeft, currentY),
                        end = Offset(pLeft + paperW, currentY),
                        strokeWidth = 2.5f,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Top-right telemetry chip
            if (hasScanner) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(StudioSpacing.sm)
                        .background(Color(0xB80E141B), RoundedCornerShape(StudioPalette.BadgeRadius))
                        .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(StudioPalette.BadgeRadius))
                        .padding(horizontal = StudioSpacing.sm, vertical = 3.dp)
                ) {
                    Text(
                        text = "$selectedDpi DPI • ${ScanCaptureHelpers.formatSourceLabel(selectedSource).uppercase()}",
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFD2DCE6),
                            letterSpacing = 0.6.sp
                        ).tabular()
                    )
                }
            }

            if (isScanning) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(StudioSpacing.md)
                        .background(Color(0xE00E141B), RoundedCornerShape(StudioPalette.BadgeRadius))
                        .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(StudioPalette.BadgeRadius))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(colors.accentPress, CircleShape)
                        )
                        Text(
                            text = "ACQUIRING RASTER • $selectedDpi DPI",
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            ).tabular()
                        )
                    }
                    Text(
                        text = scanPhaseText,
                        style = TextStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 11.sp,
                            color = Color(0xFFD2DCE6)
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (hasScanner) "PLATEN READY • PLACE DOCUMENT" else "NO PLATEN CONNECTED",
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0x78FFFFFF),
                            letterSpacing = 1.sp
                        )
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// Sub-Components: 4-Point Perspective Crop Dialog
// -------------------------------------------------------------------------

@Composable
private fun DocumentEdgeAdjusterDialog(
    page: CapturedScanPage,
    onDismiss: () -> Unit,
    onApplyCropped: (Bitmap) -> Unit
) {
    val colors = StudioPalette.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = isReducedMotion()
    val density = LocalDensity.current

    val defaultCorners = remember {
        listOf(
            Offset(0.06f, 0.06f),
            Offset(0.94f, 0.06f),
            Offset(0.94f, 0.94f),
            Offset(0.06f, 0.94f)
        )
    }
    val corners = remember(page.id) {
        mutableStateListOf(
            defaultCorners[0],
            defaultCorners[1],
            defaultCorners[2],
            defaultCorners[3]
        )
    }
    var activePinIndex by remember { mutableIntStateOf(-1) }
    var viewportSizePx by remember { mutableStateOf(IntSize.Zero) }

    val sourceAspect = remember(page.sourceBitmap) {
        if (page.sourceBitmap.isRecycled || page.sourceBitmap.height <= 0) 0.707f
        else (page.sourceBitmap.width.toFloat() / page.sourceBitmap.height.toFloat()).coerceIn(0.45f, 1.8f)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = colors.sheetSurface,
            border = BorderStroke(1.dp, colors.hairline),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 20.dp)
                .dialogEntrance()
        ) {
            Column(
                modifier = Modifier.padding(StudioSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Perspective Edge Crop",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = "Drag the 4 corner pins to straighten document edges.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkMuted
                        )
                    }
                    StudioIconButton(
                        onClick = onDismiss,
                        contentDescription = "Cancel perspective crop"
                    ) {
                        StudioIcons.Close(tint = colors.inkMuted, size = 16.dp)
                    }
                }

                // Aspect-locked viewport so normalized 0..1 pins map 1:1 to sourceBitmap pixels
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF12161A), RoundedCornerShape(StudioPalette.ControlRadius))
                        .border(1.dp, colors.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                        .padding(StudioSpacing.md)
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(max = 340.dp)
                            .aspectRatio(sourceAspect)
                            .clip(RoundedCornerShape(6.dp))
                            .onSizeChanged { viewportSizePx = it }
                    ) {
                        if (!page.sourceBitmap.isRecycled) {
                            Image(
                                bitmap = page.sourceBitmap.asImageBitmap(),
                                contentDescription = "Crop preview for ${page.label}",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val p0 = Offset(corners[0].x * w, corners[0].y * h)
                            val p1 = Offset(corners[1].x * w, corners[1].y * h)
                            val p2 = Offset(corners[2].x * w, corners[2].y * h)
                            val p3 = Offset(corners[3].x * w, corners[3].y * h)

                            val polyPath = Path().apply {
                                moveTo(p0.x, p0.y)
                                lineTo(p1.x, p1.y)
                                lineTo(p2.x, p2.y)
                                lineTo(p3.x, p3.y)
                                close()
                            }

                            drawPath(
                                path = polyPath,
                                color = colors.accentPress,
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )

                            // Rule-of-thirds perspective grid
                            for (i in 1..2) {
                                val f = i / 3f
                                val topPt = Offset(p0.x + (p1.x - p0.x) * f, p0.y + (p1.y - p0.y) * f)
                                val btmPt = Offset(p3.x + (p2.x - p3.x) * f, p3.y + (p2.y - p3.y) * f)
                                drawLine(
                                    color = colors.accentPress.copy(alpha = 0.45f),
                                    start = topPt,
                                    end = btmPt,
                                    strokeWidth = 1.dp.toPx()
                                )

                                val leftPt = Offset(p0.x + (p3.x - p0.x) * f, p0.y + (p3.y - p0.y) * f)
                                val rightPt = Offset(p1.x + (p2.x - p1.x) * f, p1.y + (p2.y - p1.y) * f)
                                drawLine(
                                    color = colors.accentPress.copy(alpha = 0.45f),
                                    start = leftPt,
                                    end = rightPt,
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }

                        if (viewportSizePx.width > 0 && viewportSizePx.height > 0) {
                            val halfPinPx = with(density) { 24.dp.roundToPx() }
                            corners.forEachIndexed { index, normPt ->
                                val isBeingDragged = activePinIndex == index
                                val pinScale by animateFloatAsState(
                                    targetValue = if (isBeingDragged && !reducedMotion) 1.25f else 1.0f,
                                    animationSpec = if (reducedMotion) snap() else StudioMotion.snappySpring(),
                                    label = "pinScale"
                                )

                                val xPx = (normPt.x * viewportSizePx.width).roundToInt() - halfPinPx
                                val yPx = (normPt.y * viewportSizePx.height).roundToInt() - halfPinPx

                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(xPx, yPx) }
                                        .size(48.dp)
                                        .graphicsLayer {
                                            scaleX = pinScale
                                            scaleY = pinScale
                                        }
                                        .pointerInput(index, viewportSizePx) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    activePinIndex = index
                                                    haptic.studioTick()
                                                },
                                                onDragEnd = { activePinIndex = -1 },
                                                onDragCancel = { activePinIndex = -1 },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    val w = viewportSizePx.width.toFloat().coerceAtLeast(1f)
                                                    val h = viewportSizePx.height.toFloat().coerceAtLeast(1f)
                                                    val current = corners[index]
                                                    val nextX = (current.x + dragAmount.x / w).coerceIn(0f, 1f)
                                                    val nextY = (current.y + dragAmount.y / h).coerceIn(0f, 1f)
                                                    corners[index] = Offset(nextX, nextY)
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = colors.sheetSurface,
                                        border = BorderStroke(2.5.dp, colors.accentPress),
                                        shadowElevation = 4.dp,
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .background(colors.accentPress, CircleShape)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StudioSecondaryButton(
                        label = "Reset",
                        onClick = {
                            defaultCorners.forEachIndexed { i, pt -> corners[i] = pt }
                            haptic.studioTick()
                        },
                        icon = { tint -> StudioIcons.Reset(tint = tint, size = 16.dp) },
                        modifier = Modifier.weight(1f)
                    )

                    StudioPrimaryButton(
                        label = "Apply Crop",
                        onClick = {
                            val bmp = page.sourceBitmap
                            if (!bmp.isRecycled) {
                                val cropped = ScanCaptureHelpers.applyPerspectiveCrop(bmp, corners.toList())
                                onApplyCropped(cropped)
                            } else {
                                onDismiss()
                            }
                        },
                        icon = { tint -> StudioIcons.Crop(tint = tint, size = 16.dp) },
                        modifier = Modifier.weight(1.4f)
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// Sub-Components: Multi-Page Batch Queue Card
// -------------------------------------------------------------------------

@Composable
private fun MultiPageQueueCard(
    scanPages: List<CapturedScanPage>,
    pageBcsMap: Map<Long, ScanPageBcs>,
    isPrinting: Boolean,
    isExportingPdf: Boolean,
    queueStatusMessage: String?,
    queueStatusIsError: Boolean,
    selectedPrinter: DiscoveredPrinter?,
    onDismissStatus: () -> Unit,
    onImportImage: () -> Unit,
    onClearPages: () -> Unit,
    onEditPageEdges: (Long) -> Unit,
    onToggleHighContrast: (CapturedScanPage) -> Unit,
    onRotatePage: (CapturedScanPage) -> Unit,
    onUpdatePageBcs: (CapturedScanPage, ScanPageBcs) -> Unit,
    onRemovePage: (CapturedScanPage) -> Unit,
    onMovePage: (fromIndex: Int, toIndex: Int) -> Unit,
    onExportPdf: () -> Unit,
    onPrintBitmaps: (List<Bitmap>) -> Unit
) {
    val colors = StudioPalette.current
    val reducedMotion = isReducedMotion()
    var expandedBcsPageId by remember { mutableStateOf<Long?>(null) }

    StudioCard {
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Scan Batch (${scanPages.size})",
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = colors.inkPrimary
                    )
                    Text(
                        text = if (scanPages.isEmpty()) {
                            "Scanned and imported pages queue here."
                        } else {
                            "Reorder, crop perspective, tune BCS, or export."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkMuted
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.xs)) {
                    TextButton(
                        onClick = onImportImage,
                        modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                    ) {
                        Text(
                            text = "Import",
                            color = colors.accentPressInk,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    if (scanPages.isNotEmpty()) {
                        TextButton(
                            onClick = onClearPages,
                            modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                        ) {
                            Text(
                                text = "Clear",
                                color = colors.alertVenetian,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            if (queueStatusMessage != null) {
                StatusStrip(
                    message = queueStatusMessage,
                    isError = queueStatusIsError,
                    onDismiss = onDismissStatus
                )
            }

            if (scanPages.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.matteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                        .border(1.dp, colors.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                        .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.xl)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .background(colors.sheetSurface, RoundedCornerShape(StudioPalette.ControlRadius))
                            .border(1.dp, colors.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                    ) {
                        StudioIcons.Document(tint = colors.inkMuted, size = 22.dp)
                    }
                    Text(
                        text = "Batch Tray Empty",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Scan a page from your network scanner above or import a document image from your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 360.dp)
                    )
                    Spacer(modifier = Modifier.height(StudioSpacing.xs))
                    StudioSecondaryButton(
                        label = "Import Image",
                        onClick = onImportImage,
                        icon = { tint -> StudioIcons.PhotoFrame(tint = tint, size = 16.dp) }
                    )
                }
            } else {
                scanPages.forEachIndexed { idx, page ->
                    val pageBcs = pageBcsMap[page.id] ?: ScanPageBcs()
                    val isBcsOpen = expandedBcsPageId == page.id

                    Surface(
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        color = colors.paperCanvas,
                        border = BorderStroke(1.dp, colors.hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(StudioSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .width(72.dp)
                                        .height(96.dp)
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .background(Color.White)
                                        .border(1.dp, colors.hairline, RoundedCornerShape(StudioPalette.BadgeRadius))
                                ) {
                                    if (!page.processedBitmap.isRecycled) {
                                        Image(
                                            bitmap = page.processedBitmap.asImageBitmap(),
                                            contentDescription = page.label,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "${idx + 1}. ${page.label}",
                                            style = MaterialTheme.typography.titleMedium.tabular(),
                                            color = colors.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = buildString {
                                            append("${page.processedBitmap.width} × ${page.processedBitmap.height} px")
                                            if (page.rotationDegrees != 0) append(" • ${page.rotationDegrees}°")
                                            if (page.highContrast) append(" • B&W Doc")
                                            if (!pageBcs.isDefault) append(" • BCS")
                                        }
                                        Text(
                                            text = meta,
                                            style = TextStyle(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = colors.inkMuted
                                            ).tabular()
                                        )
                                    }

                                    // Reorder & Per-page Tool Strip (all >=44dp)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (idx > 0) {
                                            StudioIconButton(
                                                onClick = { onMovePage(idx, idx - 1) },
                                                contentDescription = "Move ${page.label} up"
                                            ) {
                                                StudioIcons.ArrowVertical(tint = colors.inkPrimary, pointUp = true, size = 16.dp)
                                            }
                                        }
                                        if (idx < scanPages.size - 1) {
                                            StudioIconButton(
                                                onClick = { onMovePage(idx, idx + 1) },
                                                contentDescription = "Move ${page.label} down"
                                            ) {
                                                StudioIcons.ArrowVertical(tint = colors.inkPrimary, pointUp = false, size = 16.dp)
                                            }
                                        }
                                        StudioChoiceChip(
                                            label = "Crop",
                                            selected = false,
                                            onClick = { onEditPageEdges(page.id) }
                                        )
                                        StudioChoiceChip(
                                            label = "B&W",
                                            selected = page.highContrast,
                                            onClick = { onToggleHighContrast(page) }
                                        )
                                        StudioChoiceChip(
                                            label = "Rotate",
                                            selected = page.rotationDegrees != 0,
                                            onClick = { onRotatePage(page) }
                                        )
                                        StudioChoiceChip(
                                            label = "BCS",
                                            selected = isBcsOpen || !pageBcs.isDefault,
                                            onClick = {
                                                expandedBcsPageId = if (isBcsOpen) null else page.id
                                            }
                                        )

                                        StudioIconButton(
                                            onClick = { onRemovePage(page) },
                                            contentDescription = "Remove ${page.label}",
                                            containerColor = colors.alertVenetianSoft,
                                            borderColor = colors.alertVenetian.copy(alpha = 0.4f)
                                        ) {
                                            StudioIcons.Trash(tint = colors.alertVenetian, size = 16.dp)
                                        }
                                    }
                                }
                            }

                            // Inline Per-Page BCS Panel
                            AnimatedVisibility(
                                visible = isBcsOpen,
                                enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(StudioMotion.StandardDurationMs)) + expandVertically(),
                                exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkVertically()
                            ) {
                                PageBcsControls(
                                    bcs = pageBcs,
                                    onUpdate = { updated -> onUpdatePageBcs(page, updated) }
                                )
                            }
                        }
                    }
                }

                // Batch Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StudioSecondaryButton(
                        label = if (isExportingPdf) "Exporting..." else "Export PDF",
                        enabled = !isExportingPdf,
                        onClick = onExportPdf,
                        icon = { tint -> StudioIcons.Share(tint = tint, size = 16.dp) },
                        modifier = Modifier.weight(1f)
                    )

                    StudioPrimaryButton(
                        label = when {
                            selectedPrinter == null -> "Select Printer"
                            isPrinting -> "Printing..."
                            else -> "Print Batch (${scanPages.size})"
                        },
                        enabled = selectedPrinter != null && !isPrinting,
                        loading = isPrinting,
                        onClick = { onPrintBitmaps(scanPages.map { it.processedBitmap }) },
                        icon = { tint -> StudioIcons.Printer(tint = tint, size = 18.dp) },
                        modifier = Modifier.weight(1.3f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PageBcsControls(
    bcs: ScanPageBcs,
    onUpdate: (ScanPageBcs) -> Unit
) {
    val colors = StudioPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.matteWell, RoundedCornerShape(StudioPalette.BadgeRadius))
            .border(1.dp, colors.hairline, RoundedCornerShape(StudioPalette.BadgeRadius))
            .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Tone & Color (BCS)",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkPrimary
            )
            TextButton(
                onClick = { onUpdate(ScanPageBcs()) },
                enabled = !bcs.isDefault,
                modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
            ) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (bcs.isDefault) colors.inkSubtle else colors.accentPressInk
                )
            }
        }

        BcsSliderRow(
            label = "Brightness",
            valueText = "${if (bcs.brightness >= 0f) "+" else ""}${bcs.brightness.roundToInt()}",
            value = bcs.brightness,
            valueRange = -50f..50f,
            onValueChange = { onUpdate(bcs.copy(brightness = it)) }
        )
        BcsSliderRow(
            label = "Contrast",
            valueText = "${(bcs.contrast * 100f).roundToInt()}%",
            value = bcs.contrast,
            valueRange = 0.5f..2.0f,
            onValueChange = { onUpdate(bcs.copy(contrast = it)) }
        )
        BcsSliderRow(
            label = "Saturation",
            valueText = "${(bcs.saturation * 100f).roundToInt()}%",
            value = bcs.saturation,
            valueRange = 0f..2.0f,
            onValueChange = { onUpdate(bcs.copy(saturation = it)) }
        )
    }
}

@Composable
private fun BcsSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val colors = StudioPalette.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkMuted
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = colors.inkPrimary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = colors.accentPress,
                activeTrackColor = colors.accentPress,
                inactiveTrackColor = colors.hairline
            )
        )
    }
}

// -------------------------------------------------------------------------
// Helpers: Status Strip
// -------------------------------------------------------------------------

@Composable
private fun StatusStrip(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val colors = StudioPalette.current
    val bg = if (isError) colors.alertVenetianSoft else colors.readyPineSoft
    val fg = if (isError) colors.alertVenetian else colors.readyPine

    Surface(
        shape = RoundedCornerShape(StudioPalette.ControlRadius),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (!isError) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudioIcons.Checkmark(tint = fg, size = 14.dp)
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = fg
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                ) {
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.labelSmall,
                        color = fg
                    )
                }
            }
        } else {
            val err = remember(message) {
                UserFacingErrorFormatter.format(message, fallbackTitle = "Scan Error")
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StudioIcons.AlertTriangle(tint = fg, size = 16.dp)
                        Text(
                            text = err.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = fg
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                    ) {
                        Text(
                            text = "Dismiss",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = fg
                        )
                    }
                }
                Text(
                    text = err.explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkPrimary
                )
                if (err.actionHint.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                        color = colors.paperCanvas,
                        border = BorderStroke(1.dp, colors.hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "What to do:",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.accentPressInk
                            )
                            Text(
                                text = err.actionHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.inkPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (!err.technicalDetail.isNullOrBlank() && err.technicalDetail != err.explanation) {
                    Text(
                        text = err.technicalDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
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
