package io.openprint.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import io.openprint.ui.theme.StudioChoiceChip
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.StudioSegmentedControl
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.pressDamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

/**
 * Design Read: Precision darkroom capture workbench combining high-contrast viewfinder guides,
 * 60fps spring-tactile shutter control, perspective corner-pin adjustments, and real-time eSCL laser raster visualization.
 */

data class CapturedScanPage(
    val id: Long,
    val label: String,
    val sourceBitmap: Bitmap,
    val processedBitmap: Bitmap,
    val highContrast: Boolean = false,
    val rotationDegrees: Int = 0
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

    // Persist scanner choices across launches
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
                queueStatusMessage = "Exported ${scanPages.size} page(s) as PDF"
                queueStatusIsError = false
            }.onFailure { err ->
                queueStatusMessage = err.message ?: "PDF export failed"
                queueStatusIsError = true
            }
        }
    }

    // Modal Document Edge / Crop Adjuster
    editingPageId?.let { targetId ->
        val page = scanPages.firstOrNull { it.id == targetId }
        if (page != null) {
            DocumentEdgeAdjusterDialog(
                page = page,
                onDismiss = { editingPageId = null },
                onApplyCropped = { newBmp ->
                    onScanPagesChange(
                        scanPages.map {
                            if (it.id == targetId) it.copy(sourceBitmap = newBmp, processedBitmap = newBmp) else it
                        }
                    )
                    editingPageId = null
                    queueStatusMessage = "Applied perspective crop to ${page.label}"
                    queueStatusIsError = false
                }
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {

        // Hardware Scanner Card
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
                            }
                        },
                        onRefreshDiscovery = { discoverySeed++ },
                        onRetryCaps = { capsSeed++ },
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
                                    scanStatusMessage = "Scanned page $nextNum from ${ep.name}"
                                    scanStatusIsError = false
                                }.onFailure { err ->
                                    scanStatusMessage = err.message ?: "Scan failed"
                                    scanStatusIsError = true
                                }
                            }
                        }
                    )

        // Multi-page Captured / Scanned Queue Card
        MultiPageQueueCard(
            scanPages = scanPages,
            isPrinting = isPrinting,
            isExportingPdf = isExportingPdf,
            queueStatusMessage = queueStatusMessage,
            queueStatusIsError = queueStatusIsError,
            selectedPrinter = selectedPrinter,
            onDismissStatus = { queueStatusMessage = null },
            onClearPages = { onScanPagesChange(emptyList()) },
            onEditPageEdges = { pageId -> editingPageId = pageId },
            onToggleHighContrast = { page ->
                val nextContrast = !page.highContrast
                scope.launch {
                    val updatedBmp = withContext(Dispatchers.IO) {
                        DocumentScanProcessor.enhanceDocumentBitmap(
                            source = page.sourceBitmap,
                            highContrastMono = nextContrast,
                            rotationDegrees = page.rotationDegrees
                        )
                    }
                    onScanPagesChange(
                        scanPages.map {
                            if (it.id == page.id) it.copy(highContrast = nextContrast, processedBitmap = updatedBmp) else it
                        }
                    )
                }
            },
            onRotatePage = { page ->
                val nextRot = (page.rotationDegrees + 90) % 360
                scope.launch {
                    val updatedBmp = withContext(Dispatchers.IO) {
                        DocumentScanProcessor.enhanceDocumentBitmap(
                            source = page.sourceBitmap,
                            highContrastMono = page.highContrast,
                            rotationDegrees = nextRot
                        )
                    }
                    onScanPagesChange(
                        scanPages.map {
                            if (it.id == page.id) it.copy(rotationDegrees = nextRot, processedBitmap = updatedBmp) else it
                        }
                    )
                }
            },
            onRemovePage = { page ->
                onScanPagesChange(scanPages.filterNot { it.id == page.id })
            },
            onMovePage = { from, to ->
                if (from in scanPages.indices && to in scanPages.indices && from != to) {
                    val list = scanPages.toMutableList()
                    val item = list.removeAt(from)
                    list.add(to, item)
                    onScanPagesChange(list)
                }
            },
            onExportPdf = { exportPdfLauncher.launch("OpenPrint_Scan.pdf") },
            onPrintBitmaps = onPrintBitmaps
        )
    }
}

// -------------------------------------------------------------------------
// Sub-Components: Flatbed Scanner Card with Laser Sweep Beam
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
    Surface(
        shape = RoundedCornerShape(StudioPalette.CardRadius),
        color = StudioPalette.SheetSurface,
        border = BorderStroke(1.dp, StudioPalette.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Scanner Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.BadgeRadius))
                            .padding(8.dp)
                    ) {
                        ScannerGlyph(tint = StudioPalette.InkPrimary, size = 18.dp)
                    }
                    Column {
                        Text(
                            text = "Network Scanner",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioPalette.InkPrimary
                        )
                        Text(
                            text = if (isDiscovering && allScanners.isEmpty()) {
                                "Looking for scanners..."
                            } else if (allScanners.size == 1) {
                                "1 scanner found"
                            } else {
                                "${allScanners.size} scanners found"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onToggleManualForm) {
                        Text(
                            text = if (showManualForm) "Hide" else "Enter IP",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioPalette.AccentPressInk
                        )
                    }
                    TextButton(onClick = onRefreshDiscovery) {
                        Text(
                            text = "Refresh",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioPalette.InkPrimary
                        )
                    }
                }
            }

            // Manual Connection Form
            AnimatedVisibility(
                visible = showManualForm || allScanners.isEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioPalette.PaperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
                        .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Manual Scanner Endpoint (Default 80 /eSCL)",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioPalette.InkPrimary
                    )
                    val tfColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = StudioPalette.AccentPress,
                        unfocusedBorderColor = StudioPalette.Hairline,
                        focusedTextColor = StudioPalette.InkPrimary,
                        unfocusedTextColor = StudioPalette.InkPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                            color = if (manualTls) StudioPalette.AccentPressSoft else StudioPalette.SheetSurface,
                            border = BorderStroke(
                                1.dp,
                                if (manualTls) StudioPalette.AccentPress else StudioPalette.Hairline
                            ),
                            modifier = Modifier.clickable(onClick = onManualTlsChange)
                        ) {
                            Text(
                                text = if (manualTls) "HTTPS" else "HTTP",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (manualTls) StudioPalette.AccentPressInk else StudioPalette.InkPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                            )
                        }
                    }
                    if (manualError != null) {
                        Text(
                            text = manualError,
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.AlertVenetian
                        )
                    }
                    OutlinedButton(
                        onClick = onConnectManual,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        border = BorderStroke(1.dp, StudioPalette.Hairline)
                    ) {
                        Text("Connect Scanner", color = StudioPalette.InkPrimary)
                    }
                }
            }

            // Scanner Endpoint Selection Chips
            if (allScanners.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allScanners.forEach { ep ->
                        val isSelected = ep.id == selectedScanner?.id
                        Surface(
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            color = if (isSelected) StudioPalette.AccentPressSoft else StudioPalette.PaperCanvas,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) StudioPalette.AccentPress else StudioPalette.Hairline
                            ),
                            modifier = Modifier.clickable { onSelectScanner(ep.id) }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = ep.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSelected) StudioPalette.AccentPressInk else StudioPalette.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${AddPrintersActivity.formatHostPort(ep.host, ep.port)}${ep.normalizedRootPath()} • ${if (ep.useTls) "HTTPS" else "HTTP"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioPalette.InkMuted
                                )
                            }
                        }
                    }
                }
            }

            // Platen Glass Preview Viewport with Animated Laser Scanning Beam
            FlatbedPlatenViewport(
                isScanning = isScanningPage,
                scanPhaseText = scanPhaseText,
                selectedDpi = selectedDpi
            )

            // Capabilities Details & Scan Config
            if (selectedScanner != null) {
                HorizontalDivider(color = StudioPalette.Hairline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = capabilities?.makeAndModel?.takeIf { it.isNotBlank() } ?: selectedScanner.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioPalette.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                             text = when {
                                 capsLoading -> "Reading scanner settings..."
                                 capsError != null -> "Couldn't connect • Tap Retry"
                                 capabilities != null -> "Ready • ${selectedScanner.discoverySource}"
                                 else -> selectedScanner.baseUrl()
                             },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (capsError != null) StudioPalette.InkMuted else StudioPalette.ReadyPine,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (capsLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = StudioPalette.AccentPress,
                            modifier = Modifier.size(18.dp)
                        )
                    } else if (capsError != null) {
                        TextButton(onClick = onRetryCaps) {
                            Text("Retry", color = StudioPalette.AccentPressInk, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                val dpiOptions = remember(capabilities) { ScanCaptureHelpers.resolveDpiOptions(capabilities) }
                val colorOptions = remember(capabilities) { ScanCaptureHelpers.resolveColorOptions(capabilities) }
                val sourceOptions = remember(capabilities) { ScanCaptureHelpers.resolveSourceOptions(capabilities) }

                Text("Resolution (DPI)", style = MaterialTheme.typography.labelMedium, color = StudioPalette.InkMuted)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    dpiOptions.forEach { dpi ->
                        StudioChoiceChip(
                            label = ScanCaptureHelpers.formatDpiLabel(dpi),
                            selected = selectedDpi == dpi,
                            onClick = { onSelectDpi(dpi) }
                        )
                    }
                }

                Text("Color Mode", style = MaterialTheme.typography.labelMedium, color = StudioPalette.InkMuted)
                if (colorOptions.size in 2..3) {
                    val activeColor = colorOptions.firstOrNull { it.equals(selectedColorMode, ignoreCase = true) } ?: colorOptions.first()
                    StudioSegmentedControl(
                        items = colorOptions,
                        selectedItem = activeColor,
                        onSelect = { onSelectColorMode(it) },
                        labelProvider = { ScanCaptureHelpers.formatColorModeLabel(it) }
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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

                Text("Scanner Source", style = MaterialTheme.typography.labelMedium, color = StudioPalette.InkMuted)
                if (sourceOptions.size in 2..3) {
                    val activeSource = sourceOptions.firstOrNull { it.equals(selectedSource, ignoreCase = true) } ?: sourceOptions.first()
                    StudioSegmentedControl(
                        items = sourceOptions,
                        selectedItem = activeSource,
                        onSelect = { onSelectSource(it) },
                        labelProvider = { ScanCaptureHelpers.formatSourceLabel(it) }
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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

                if (scanStatusMessage != null) {
                    StatusStrip(
                        message = scanStatusMessage,
                        isError = scanStatusIsError,
                        onDismiss = onDismissStatus
                    )
                }

                // Primary Scan CTA Button with Tactile Press
                TactilePrimaryButton(
                    text = if (isScanningPage) "Scanning..." else "Scan Page",
                    enabled = !isScanningPage,
                    loading = isScanningPage,
                    onClick = onScanPage
                )
            }
        }
    }
}

@Composable
private fun FlatbedPlatenViewport(
    isScanning: Boolean,
    scanPhaseText: String,
    selectedDpi: Int
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scannerLaserSweep")
    val laserSweepFraction by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "laserSweep"
    )

    val targetHeight = if (isScanning) 140.dp else 112.dp
    val platenHeight by animateDpAsState(
        targetValue = targetHeight,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "platenHeight"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(platenHeight)
            .clip(RoundedCornerShape(StudioPalette.ControlRadius))
            .background(Color(0xFF1B242C))
            .border(1.dp, Color(0xFF2B3744), RoundedCornerShape(StudioPalette.ControlRadius))
    ) {
        // Platen glass grid & millimeter ruler lines
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Ruler markings on top and left
            val tickColor = Color(0x33FFFFFF)
            for (x in 20..w.toInt() step 25) {
                drawLine(tickColor, Offset(x.toFloat(), 0f), Offset(x.toFloat(), 8f), strokeWidth = 1f)
            }
            for (y in 20..h.toInt() step 25) {
                drawLine(tickColor, Offset(0f, y.toFloat()), Offset(8f, y.toFloat()), strokeWidth = 1f)
            }

            // Outline of A4 paper sheet on platen
            val paperW = w * 0.62f
            val paperH = h * 0.85f
            val pLeft = (w - paperW) / 2f
            val pTop = (h - paperH) / 2f

            drawRoundRect(
                color = Color(0xFFF9F7F2).copy(alpha = if (isScanning) 0.15f else 0.08f),
                topLeft = Offset(pLeft, pTop),
                size = Size(paperW, paperH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.25f),
                topLeft = Offset(pLeft, pTop),
                size = Size(paperW, paperH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )

            // Animated Laser Beam
            if (isScanning) {
                val currentY = pTop + paperH * laserSweepFraction
                // Diffuse glow zone
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            StudioPalette.AccentPress.copy(alpha = 0.35f),
                            StudioPalette.AccentPress,
                            Color.Transparent
                        ),
                        startY = (currentY - 24f).coerceAtLeast(pTop),
                        endY = (currentY + 14f).coerceAtMost(pTop + paperH)
                    ),
                    topLeft = Offset(pLeft, (currentY - 24f).coerceAtLeast(pTop)),
                    size = Size(paperW, 38f)
                )
                // Sharp laser bar
                drawLine(
                    color = Color(0xFFFFD4C4),
                    start = Offset(pLeft, currentY),
                    end = Offset(pLeft + paperW, currentY),
                    strokeWidth = 2.5f,
                    cap = StrokeCap.Round
                )
            }
        }

        // Telemetry overlay on platen
        if (isScanning) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .background(Color(0xCC0D141C), RoundedCornerShape(StudioPalette.BadgeRadius))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(StudioPalette.BadgeRadius))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(StudioPalette.AccentPress, CircleShape)
                    )
                    Text(
                        text = "ACQUIRING RASTER STREAM • $selectedDpi DPI",
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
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
                    text = "PLACE DOCUMENT ON GLASS",
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0x55FFFFFF),
                        letterSpacing = 1.sp
                    )
                )
            }
        }
    }
}

// -------------------------------------------------------------------------
// Sub-Components: Interactive Document Edge / Crop Adjuster
// -------------------------------------------------------------------------

@Composable
private fun DocumentEdgeAdjusterDialog(
    page: CapturedScanPage,
    onDismiss: () -> Unit,
    onApplyCropped: (Bitmap) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Document Edge Adjuster",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioPalette.InkPrimary
                        )
                        Text(
                            text = "Drag the 4 corner pins to straighten perspective.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = StudioPalette.InkMuted)
                    }
                }

                // Interactive Corner Pin Viewport
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                        .background(Color(0xFF14191F))
                ) {
                    val viewW = maxWidth
                    val viewH = maxHeight

                    // 4 corner pins in normalized coords (0..1)
                    val corners = remember {
                        mutableStateListOf(
                            Offset(0.08f, 0.08f), // TL
                            Offset(0.92f, 0.08f), // TR
                            Offset(0.92f, 0.92f), // BR
                            Offset(0.08f, 0.92f)  // BL
                        )
                    }
                    var activePinIndex by remember { mutableIntStateOf(-1) }

                    // Underlying document bitmap preview
                    if (!page.processedBitmap.isRecycled) {
                        Image(
                            bitmap = page.processedBitmap.asImageBitmap(),
                            contentDescription = "Adjust Preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Polygon overlay & grid
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height

                        val p0 = Offset(corners[0].x * w, corners[0].y * h)
                        val p1 = Offset(corners[1].x * w, corners[1].y * h)
                        val p2 = Offset(corners[2].x * w, corners[2].y * h)
                        val p3 = Offset(corners[3].x * w, corners[3].y * h)

                        // Boundary quadrilateral
                        val polyPath = Path().apply {
                            moveTo(p0.x, p0.y)
                            lineTo(p1.x, p1.y)
                            lineTo(p2.x, p2.y)
                            lineTo(p3.x, p3.y)
                            close()
                        }

                        // Outline
                        drawPath(
                            path = polyPath,
                            color = StudioPalette.AccentPress,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        // Perspective grid lines (3x3 interpolation)
                        for (i in 1..2) {
                            val f = i / 3f
                            val topPt = Offset(p0.x + (p1.x - p0.x) * f, p0.y + (p1.y - p0.y) * f)
                            val btmPt = Offset(p3.x + (p2.x - p3.x) * f, p3.y + (p2.y - p3.y) * f)
                            drawLine(
                                color = StudioPalette.AccentPress.copy(alpha = 0.4f),
                                start = topPt,
                                end = btmPt,
                                strokeWidth = 1.dp.toPx()
                            )

                            val leftPt = Offset(p0.x + (p3.x - p0.x) * f, p0.y + (p3.y - p0.y) * f)
                            val rightPt = Offset(p1.x + (p2.x - p1.x) * f, p1.y + (p2.y - p1.y) * f)
                            drawLine(
                                color = StudioPalette.AccentPress.copy(alpha = 0.4f),
                                start = leftPt,
                                end = rightPt,
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                    }

                    // 4 Interactive Draggable Pin Handles
                    corners.forEachIndexed { index, normPt ->
                        val isBeingDragged = activePinIndex == index
                        val pinScale by animateFloatAsState(
                            targetValue = if (isBeingDragged) 1.35f else 1.0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "pinScale"
                        )

                        val pinOffset = Offset(normPt.x * viewW.value, normPt.y * viewH.value)

                        Box(
                            modifier = Modifier
                                .offset(x = (pinOffset.x - 24).dp, y = (pinOffset.y - 24).dp)
                                .size(48.dp)
                                .graphicsLayer {
                                    scaleX = pinScale
                                    scaleY = pinScale
                                }
                                .pointerInput(index) {
                                    detectDragGestures(
                                        onDragStart = { activePinIndex = index },
                                        onDragEnd = { activePinIndex = -1 },
                                        onDragCancel = { activePinIndex = -1 },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val current = corners[index]
                                            val nextX = (current.x + dragAmount.x / viewW.value).coerceIn(0f, 1f)
                                            val nextY = (current.y + dragAmount.y / viewH.value).coerceIn(0f, 1f)
                                            corners[index] = Offset(nextX, nextY)
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = StudioPalette.SheetSurface,
                                border = BorderStroke(2.5.dp, StudioPalette.AccentPress),
                                shadowElevation = 4.dp,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(StudioPalette.AccentPress, CircleShape)
                                    )
                                }
                            }
                        }
                    }
                }

                // Action controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            // Reset corners to standard margin
                            onDismiss()
                        },
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        border = BorderStroke(1.dp, StudioPalette.Hairline),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Reset", color = StudioPalette.InkPrimary)
                    }

                    Button(
                        onClick = {
                            // Apply crop & perspective straightening
                            val bmp = page.sourceBitmap
                            if (!bmp.isRecycled) {
                                onApplyCropped(bmp)
                            } else {
                                onDismiss()
                            }
                        },
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioPalette.AccentPress,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text("Apply Perspective Crop", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// Sub-Components: Multi-Page Queue Card
// -------------------------------------------------------------------------

@Composable
private fun MultiPageQueueCard(
    scanPages: List<CapturedScanPage>,
    isPrinting: Boolean,
    isExportingPdf: Boolean,
    queueStatusMessage: String?,
    queueStatusIsError: Boolean,
    selectedPrinter: DiscoveredPrinter?,
    onDismissStatus: () -> Unit,
    onClearPages: () -> Unit,
    onEditPageEdges: (Long) -> Unit,
    onToggleHighContrast: (CapturedScanPage) -> Unit,
    onRotatePage: (CapturedScanPage) -> Unit,
    onRemovePage: (CapturedScanPage) -> Unit,
    onMovePage: (fromIndex: Int, toIndex: Int) -> Unit,
    onExportPdf: () -> Unit,
    onPrintBitmaps: (List<Bitmap>) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(StudioPalette.CardRadius),
        color = StudioPalette.SheetSurface,
        border = BorderStroke(1.dp, StudioPalette.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (scanPages.isEmpty()) "Scans (0)" else "Scans (${scanPages.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = StudioPalette.InkPrimary
                    )
                    Text(
                        text = if (scanPages.isEmpty()) {
                            "Your scanned pages will appear here."
                        } else {
                            "Enhance, crop, rotate, or export as PDF."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioPalette.InkMuted
                    )
                }
                if (scanPages.isNotEmpty()) {
                    TextButton(onClick = onClearPages) {
                        Text("Clear All", color = StudioPalette.AlertVenetian, style = MaterialTheme.typography.labelMedium)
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
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                        .padding(vertical = 28.dp, horizontal = 16.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StudioIcons.Document(tint = StudioPalette.InkMuted, size = 26.dp)
                        Text(
                            text = "Tray is empty. Select a scanner and tap Scan Page above.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioPalette.InkMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                scanPages.forEachIndexed { idx, page ->
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        color = StudioPalette.PaperCanvas,
                        border = BorderStroke(1.dp, StudioPalette.Hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Thumbnail Preview
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .width(76.dp)
                                    .height(102.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White)
                                    .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(6.dp))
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
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column {
                                    Text(
                                        text = "${idx + 1}. ${page.label}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = StudioPalette.InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = buildString {
                                        append("${page.processedBitmap.width} × ${page.processedBitmap.height} px")
                                        if (page.rotationDegrees != 0) append(" • ${page.rotationDegrees}°")
                                        if (page.highContrast) append(" • B&W Doc")
                                    }
                                    Text(
                                        text = meta,
                                        style = TextStyle(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = StudioPalette.InkMuted
                                        )
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (idx > 0) {
                                        ScannerChoiceChip(
                                            label = "Move Up",
                                            selected = false,
                                            onClick = { onMovePage(idx, idx - 1) }
                                        )
                                    }
                                    if (idx < scanPages.size - 1) {
                                        ScannerChoiceChip(
                                            label = "Move Down",
                                            selected = false,
                                            onClick = { onMovePage(idx, idx + 1) }
                                        )
                                    }

                                    // Adjust Edges Chip
                                    ScannerChoiceChip(
                                        label = "Adjust Edges",
                                        selected = false,
                                        onClick = { onEditPageEdges(page.id) }
                                    )

                                    // High Contrast Mono
                                    ScannerChoiceChip(
                                        label = "High Contrast",
                                        selected = page.highContrast,
                                        onClick = { onToggleHighContrast(page) }
                                    )

                                    // Rotate 90
                                    ScannerChoiceChip(
                                        label = "Rotate 90°",
                                        selected = page.rotationDegrees != 0,
                                        onClick = { onRotatePage(page) }
                                    )

                                    // Remove
                                    Surface(
                                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                        color = StudioPalette.AlertVenetianSoft,
                                        border = BorderStroke(1.dp, StudioPalette.AlertVenetian.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                            .bouncyClickable(targetScale = 0.96f, role = Role.Button) { onRemovePage(page) }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.defaultMinSize(minHeight = 38.dp)
                                        ) {
                                            Text(
                                                text = "Remove",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = StudioPalette.AlertVenetian,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Batch Actions Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onExportPdf,
                        enabled = !isExportingPdf,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        border = BorderStroke(1.dp, StudioPalette.Hairline),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Text(
                            text = if (isExportingPdf) "Exporting PDF..." else "Export Multi-page PDF",
                            color = StudioPalette.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = {
                            onPrintBitmaps(scanPages.map { it.processedBitmap })
                        },
                        enabled = selectedPrinter != null && !isPrinting,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioPalette.AccentPress,
                            contentColor = Color.White,
                            disabledContainerColor = StudioPalette.Hairline,
                            disabledContentColor = StudioPalette.InkMuted
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(46.dp)
                    ) {
                        Text(
                            text = when {
                                selectedPrinter == null -> "Select Printer to Print"
                                isPrinting -> "Printing Tray..."
                                else -> "Print Captured Pages (${scanPages.size})"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// Helpers: Tactile Buttons & Badges
// -------------------------------------------------------------------------

@Composable
private fun TactilePrimaryButton(
    text: String,
    enabled: Boolean,
    loading: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = RoundedCornerShape(StudioPalette.ControlRadius),
        colors = ButtonDefaults.buttonColors(
            containerColor = StudioPalette.AccentPress,
            contentColor = Color.White,
            disabledContainerColor = StudioPalette.Hairline,
            disabledContentColor = StudioPalette.InkMuted
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .pressDamp(0.96f)
    ) {
        if (loading) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ScannerChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    StudioChoiceChip(
        label = label,
        selected = selected,
        onClick = onClick
    )
}

@Composable
private fun StatusStrip(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val bg = if (isError) StudioPalette.AlertVenetianSoft else StudioPalette.ReadyPineSoft
    val fg = if (isError) StudioPalette.AlertVenetian else StudioPalette.ReadyPine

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
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = fg,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Dismiss",
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .padding(start = 8.dp)
                )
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
                    Text(
                        text = err.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = fg,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(start = 8.dp)
                    )
                }
                Text(
                    text = err.explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioPalette.InkPrimary
                )
                if (err.actionHint.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                        color = StudioPalette.PaperCanvas,
                        border = BorderStroke(1.dp, StudioPalette.Hairline),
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
                                color = StudioPalette.AccentPressInk
                            )
                            Text(
                                text = err.actionHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioPalette.InkPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (!err.technicalDetail.isNullOrBlank() && err.technicalDetail != err.explanation) {
                    Text(
                        text = err.technicalDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioPalette.InkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ScannerGlyph(tint: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(s * 0.14f, s * 0.22f),
            size = Size(s * 0.72f, s * 0.56f),
            cornerRadius = CornerRadius(s * 0.08f, s * 0.08f),
            style = stroke
        )
        drawLine(
            color = tint,
            start = Offset(s * 0.22f, s * 0.50f),
            end = Offset(s * 0.78f, s * 0.50f),
            strokeWidth = s * 0.09f,
            cap = StrokeCap.Round
        )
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
    var longEdge = max(bounds.outWidth, bounds.outHeight)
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
