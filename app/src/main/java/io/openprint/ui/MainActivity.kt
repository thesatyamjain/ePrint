package io.openprint.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.IntentCompat
import io.openprint.engine.PrintCoordinator
import io.openprint.engine.discovery.PrinterDiscoveryCoordinator
import io.openprint.engine.discovery.PrinterStore
import io.openprint.engine.ipp.IppClient
import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.InkSupply
import io.openprint.engine.model.JobState
import io.openprint.engine.model.MaintenanceAction
import io.openprint.engine.model.MaintenanceResult
import io.openprint.engine.model.MediaType
import io.openprint.engine.model.PageLayoutMode
import io.openprint.engine.model.PageOrientation
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PaperSource
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrintQuality
import io.openprint.engine.model.PrinterCapabilities
import io.openprint.engine.model.PrinterTransport
import io.openprint.engine.model.UserFacingErrorFormatter
import io.openprint.engine.raster.PageRenderer
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import io.openprint.ui.theme.OpenPrintTheme
import io.openprint.ui.theme.PreviewGesturePhysics
import io.openprint.ui.theme.StudioChoiceChip
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.StudioSegmentedControl
import io.openprint.ui.theme.enableStudioEdgeToEdge
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.detectZoomPanGestures
import io.openprint.ui.theme.dialogEntrance
import io.openprint.ui.theme.isReducedMotionEnabled
import io.openprint.ui.theme.pressDamp
import io.openprint.ui.theme.tabular
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

/**
 * OpenPrint Studio Companion App: live LAN printer discovery (mDNS + SNMP), ink status,
 * PDF/Photo SAF picker & share target, live paper preview, and IPP / ESC/P-R job press.
 */
class MainActivity : ComponentActivity() {

    private data class PickRequest(val uri: Uri, val seq: Long = nextPickSeq.getAndIncrement())

    private var pickRequest by mutableStateOf<PickRequest?>(null)
    private var pendingSharedWebUrl by mutableStateOf<String?>(null)
    private var resumeTrigger by mutableIntStateOf(0)
    private var pausedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableStudioEdgeToEdge()
        if (savedInstanceState != null) {
            val savedUri = savedInstanceState.getString(KEY_PICK_URI)
            val savedSeq = savedInstanceState.getLong(KEY_PICK_SEQ, 0L)
            if (!savedUri.isNullOrBlank()) {
                pickRequest = PickRequest(Uri.parse(savedUri), if (savedSeq != 0L) savedSeq else System.nanoTime())
            }
        } else {
            extractIncomingUri(intent)?.let { pickRequest = PickRequest(it) }
        }

        setContent {
            OpenPrintTheme {
                StudioWorkspace(
                    activePick = pickRequest,
                    resumeTrigger = resumeTrigger,
                    onPickUri = { uri -> pickRequest = PickRequest(uri) },
                    onResetPick = { pickRequest = null }
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pickRequest?.let {
            outState.putString(KEY_PICK_URI, it.uri.toString())
            outState.putLong(KEY_PICK_SEQ, it.seq)
        }
    }

    override fun onPause() {
        super.onPause()
        pausedOnce = true
    }

    override fun onResume() {
        super.onResume()
        if (pausedOnce) {
            pausedOnce = false
            resumeTrigger++
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            PageRenderer.pruneStagedFiles(this, maxAgeMs = 0L)
            runCatching {
                File(cacheDir, "openprint_shared").listFiles()?.forEach { it.delete() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingUri(intent)?.let { pickRequest = PickRequest(it) }
    }

    private fun extractIncomingUri(intent: Intent?): Uri? {
        if (intent == null) return null
        val direct = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.firstOrNull()
            else -> intent.data
        }
        if (direct != null) return direct
        val clip = intent.clipData
        if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.uri?.let { return it }
        }
        if (intent.action == Intent.ACTION_SEND) {
            val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                ?: clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            if (!sharedText.isNullOrBlank()) {
                val urlMatch = findWebUrl(sharedText)
                if (urlMatch != null) {
                    pendingSharedWebUrl = urlMatch
                    return null
                }
                return stageSharedTextToUri(sharedText, intent.getStringExtra(Intent.EXTRA_SUBJECT))
            }
        }
        return null
    }

    private fun findWebUrl(text: String): String? {
        val trimmed = text.trim()
        val match = Regex("https?://[^\\s]+").find(trimmed)
        if (match != null) return match.value
        if (trimmed.startsWith("www.", ignoreCase = true) && !trimmed.contains(' ')) {
            return "https://$trimmed"
        }
        return null
    }

    private fun stageSharedTextToUri(text: String, subject: String?): Uri? = runCatching {
        val dir = File(cacheDir, "openprint_shared").apply { mkdirs() }
        dir.listFiles()?.forEach { old ->
            if (System.currentTimeMillis() - old.lastModified() > 15 * 60_000L) old.delete()
        }
        val base = sanitizeDisplayFileName(subject) ?: "Shared Note"
        val file = File(dir, "$base.txt")
        file.writeText(text, StandardCharsets.UTF_8)
        Uri.fromFile(file)
    }.getOrNull()

    private fun resolveDisplayName(uri: Uri): String {
        val cursor = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        }.getOrNull()
        cursor?.use {
            if (it.moveToFirst()) {
                val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = it.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return fallbackNameFromSegment(uri.lastPathSegment)
    }

    private enum class StudioTab(val label: String) {
        PRINT("Print"),
        SCANNER("Scanner"),
        TOOLS_WIFI("Tools & Wi-Fi")
    }

    @Composable
    private fun StudioWorkspace(
        activePick: PickRequest?,
        resumeTrigger: Int,
        onPickUri: (Uri) -> Unit,
        onResetPick: () -> Unit
    ) {
        val scope = rememberCoroutineScope()

        var activeTab by rememberSaveable { mutableStateOf(StudioTab.PRINT) }
        var scanSeed by remember { mutableIntStateOf(0) }
        var isScanning by remember { mutableStateOf(true) }
        var printers by remember { mutableStateOf<List<DiscoveredPrinter>>(emptyList()) }
        var selectedPrinterId by rememberSaveable {
            mutableStateOf<String?>(PrinterStore.getLastSelectedPrinterId(this@MainActivity))
        }
        var selectedPrinterHost by rememberSaveable {
            mutableStateOf<String?>(PrinterStore.getLastSelectedPrinterHost(this@MainActivity))
        }
        var showPrinterSheet by rememberSaveable { mutableStateOf(false) }

        var docInfo by remember { mutableStateOf<PageRenderer.DocumentInfo?>(null) }
        var docLoading by remember { mutableStateOf(false) }
        var docError by remember { mutableStateOf<String?>(null) }
        var lastLoadedPickSeq by rememberSaveable { mutableStateOf<Long?>(null) }
        var previewPageIndex by rememberSaveable { mutableIntStateOf(0) }
        var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
        var previewLoading by remember { mutableStateOf(false) }
        var secondaryIdBackBitmap by remember { mutableStateOf<Bitmap?>(null) }

        var scanPages by remember { mutableStateOf<List<CapturedScanPage>>(emptyList()) }

        var showWebDialog by rememberSaveable { mutableStateOf(false) }
        var webLoading by remember { mutableStateOf(false) }
        var webStatusText by remember { mutableStateOf("") }
        var webErrorText by remember { mutableStateOf<String?>(null) }

        fun convertWebUrl(url: String) {
            webLoading = true
            webStatusText = "Connecting to web page..."
            webErrorText = null
            showWebDialog = true
            io.openprint.engine.web.WebPagePrintHelper.printUrlToPdf(
                context = this@MainActivity,
                url = url,
                outputDir = cacheDir.resolve("openprint_staged").apply { mkdirs() },
                onStatusUpdate = { status -> webStatusText = status }
            ) { result ->
                webLoading = false
                result.onSuccess { pdfFile ->
                    showWebDialog = false
                    onPickUri(Uri.fromFile(pdfFile))
                }.onFailure { err ->
                    webErrorText = err.message ?: "Failed to render web page."
                }
            }
        }

        LaunchedEffect(pendingSharedWebUrl) {
            val url = pendingSharedWebUrl
            if (url != null) {
                pendingSharedWebUrl = null
                convertWebUrl(url)
            }
        }

        var options by rememberSaveable(stateSaver = PrintOptionsSaver) {
            mutableStateOf(PrinterStore.loadDefaultPrintOptions(this@MainActivity))
        }
        var jobState by remember { mutableStateOf<JobState>(JobState.Idle) }
        var activePrintJob by remember { mutableStateOf<Job?>(null) }
        var maintenanceRunning by remember { mutableStateOf<MaintenanceAction?>(null) }
        var maintenanceResult by remember { mutableStateOf<MaintenanceResult?>(null) }
        var confirmMaintenanceAction by remember { mutableStateOf<MaintenanceAction?>(null) }

        // Persist print setup defaults whenever user modifies print options
        LaunchedEffect(
            options.paperSize,
            options.colorMode,
            options.duplexMode,
            options.quality,
            options.fitToPage,
            options.borderless,
            options.mediaType,
            options.paperSource,
            options.orientation,
            options.layoutMode
        ) {
            withContext(Dispatchers.IO) {
                PrinterStore.saveDefaultPrintOptions(this@MainActivity, options)
            }
        }

        // Continuous LAN discovery stream (restarts on Refresh or return from AddPrinters/Settings)
        LaunchedEffect(scanSeed, resumeTrigger) {
            isScanning = true
            val currentSavedIds = withContext(Dispatchers.IO) {
                PrinterStore.loadManualPrinters(this@MainActivity).mapTo(mutableSetOf()) { it.id }
            }
            val pruned = printers.filterNot { it.discoverySource == "Saved" && it.id !in currentSavedIds }
            if (pruned.size != printers.size) {
                printers = pruned
                if (selectedPrinterId != null && pruned.none { it.id == selectedPrinterId }) {
                    val match = selectedPrinterHost?.let { h -> pruned.firstOrNull { it.host == h } }
                        ?: pruned.firstOrNull()
                    selectedPrinterId = match?.id
                    selectedPrinterHost = match?.host
                }
            }
            PrinterDiscoveryCoordinator.scanAll(this@MainActivity).collect { list ->
                printers = list
                isScanning = false
                val current = list.firstOrNull { it.id == selectedPrinterId }
                    ?: selectedPrinterHost?.let { h -> list.firstOrNull { it.host == h } }
                    ?: list.firstOrNull()
                selectedPrinterId = current?.id
                selectedPrinterHost = current?.host
            }
        }

        // Load and stage picked or shared PDF / Image / Text URI without cancelling on key change
        LaunchedEffect(activePick) {
            val pick = activePick ?: return@LaunchedEffect
            val uri = pick.uri
            val isNewPick = pick.seq != lastLoadedPickSeq
            docLoading = true
            docError = null
            if (isNewPick) {
                previewPageIndex = 0
                secondaryIdBackBitmap = null
                jobState = JobState.Idle
                lastLoadedPickSeq = pick.seq
            }
            try {
                val name = withContext(Dispatchers.IO) { resolveDisplayName(uri) }
                val inspected = withContext(Dispatchers.IO) {
                    PageRenderer.inspectDocument(this@MainActivity, uri, name)
                }
                inspected.onSuccess { info ->
                    val oldStaged = docInfo?.stagedFile
                    if (oldStaged != null && oldStaged != info.stagedFile) {
                        PageRenderer.cleanupStagedFile(oldStaged)
                    }
                    docInfo = info
                    if (isNewPick || options.jobName.isBlank()) {
                        options = options.copy(jobName = info.displayName)
                    }
                    val selectedCount = PageRenderer.parsePageRange(options.pageRangeSpec, info.pageCount).size
                    val outCount = PageRenderer.computeOutputPageCount(selectedCount, options.layoutMode)
                    previewPageIndex = clampPageIndex(previewPageIndex, outCount)
                }.onFailure { err ->
                    val oldStaged = docInfo?.stagedFile
                    if (oldStaged != null) PageRenderer.cleanupStagedFile(oldStaged)
                    docInfo = null
                    previewBitmap = null
                    previewLoading = false
                    docError = err.message ?: "Could not open the selected file."
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val oldStaged = docInfo?.stagedFile
                if (oldStaged != null) PageRenderer.cleanupStagedFile(oldStaged)
                docInfo = null
                previewBitmap = null
                previewLoading = false
                docError = t.message ?: "Could not open the selected file."
            } finally {
                docLoading = false
            }
        }

        val selectedPageIndices = remember(docInfo, options.pageRangeSpec) {
            val info = docInfo ?: return@remember emptyList()
            PageRenderer.parsePageRange(options.pageRangeSpec, info.pageCount)
        }
        val outputPageCount = remember(selectedPageIndices, options.layoutMode) {
            PageRenderer.computeOutputPageCount(selectedPageIndices.size, options.layoutMode)
        }

        LaunchedEffect(outputPageCount) {
            previewPageIndex = clampPageIndex(previewPageIndex, outputPageCount)
        }

        // Async page preview rendering from staged seekable file
        LaunchedEffect(
            docInfo,
            previewPageIndex,
            options.paperSize,
            options.fitToPage,
            options.borderless,
            options.pageRangeSpec,
            options.orientation,
            options.layoutMode,
            options.rotationDegrees,
            options.brightness,
            options.contrast,
            options.saturation,
            secondaryIdBackBitmap,
            activePick?.seq
        ) {
            val info = docInfo
            if (info == null || selectedPageIndices.isEmpty() || outputPageCount <= 0) {
                previewBitmap = null
                previewLoading = false
                return@LaunchedEffect
            }
            val safeOutputIdx = clampPageIndex(previewPageIndex, outputPageCount)
            previewLoading = true
            val rendered = withContext(Dispatchers.IO) {
                runCatching {
                    PageRenderer.renderComposedPageBitmap(
                        info = info,
                        selectedPageIndices = selectedPageIndices,
                        outputPageIndex = safeOutputIdx,
                        options = options,
                        maxEdgePx = 2500,
                        secondaryIdBackBitmap = secondaryIdBackBitmap
                    )
                }.getOrNull()
            }
            previewBitmap = rendered
            previewLoading = false
        }

        val pickAnyFileLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri != null) onPickUri(uri)
        }

        val pickPhotoLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri != null) onPickUri(uri)
        }

        val pickIdBackPhotoLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    decodeSampledOrientedUri(this@MainActivity, uri, maxEdgePx = 2500)
                }
                if (decoded != null) {
                    secondaryIdBackBitmap = decoded
                }
            }
        }

        val selectedPrinter = printers.firstOrNull { it.id == selectedPrinterId } ?: printers.firstOrNull()
        LaunchedEffect(selectedPrinter?.id, selectedPrinter?.host, selectedPrinter?.name) {
            val p = selectedPrinter
            if (p != null) {
                withContext(Dispatchers.IO) {
                    PrinterStore.setLastSelectedPrinter(this@MainActivity, p.id, p.host, p.name)
                }
            }
        }
        LaunchedEffect(selectedPrinter?.id, selectedPrinter?.capabilities) {
            val clamped = clampOptionsToCapabilities(options, selectedPrinter?.capabilities)
            if (clamped != options) options = clamped
        }
        val isPrinting = jobState is JobState.Preparing ||
            jobState is JobState.Sending ||
            jobState is JobState.PrinterProcessing

        fun startMaintenanceAction(target: DiscoveredPrinter, action: MaintenanceAction) {
            maintenanceRunning = action
            maintenanceResult = null
            scope.launch {
                val res = PrintCoordinator.runMaintenance(this@MainActivity, target, action)
                maintenanceRunning = null
                maintenanceResult = res
            }
        }

        fun handleMaintenanceRequest(action: MaintenanceAction) {
            val target = selectedPrinter ?: return
            if (action == MaintenanceAction.HEAD_CLEANING || action == MaintenanceAction.POWER_CLEAN) {
                confirmMaintenanceAction = action
            } else {
                startMaintenanceAction(target, action)
            }
        }

        Scaffold(
            containerColor = StudioPalette.PaperCanvas,
            bottomBar = {
                if (activeTab == StudioTab.PRINT || jobState != JobState.Idle) {
                    PressActionBar(
                        printer = selectedPrinter,
                        docInfo = docInfo,
                        jobState = jobState,
                        isPrinting = isPrinting,
                        showPrimaryPrintButton = activeTab == StudioTab.PRINT,
                        onPrint = {
                            val target = selectedPrinter ?: return@PressActionBar
                            val info = docInfo ?: return@PressActionBar
                            val clampedOptions = clampOptionsToCapabilities(options, target.capabilities)
                            options = clampedOptions
                            activePrintJob?.cancel()
                            val launchedJob = scope.launch(start = CoroutineStart.LAZY) {
                                val currentJob = coroutineContext[Job]
                                PrintCoordinator.printDocumentInfo(
                                    context = this@MainActivity,
                                    printer = target,
                                    docInfo = info,
                                    options = clampedOptions,
                                    secondaryIdBackBitmap = secondaryIdBackBitmap,
                                    onState = { state ->
                                        runOnUiThread {
                                            if (activePrintJob === currentJob &&
                                                (currentJob?.isActive == true || state == JobState.Cancelled)
                                            ) {
                                                jobState = state
                                            }
                                        }
                                    }
                                )
                            }
                            activePrintJob = launchedJob
                            launchedJob.start()
                        },
                        onCancel = {
                            val processingJobId = (jobState as? JobState.PrinterProcessing)?.jobId
                            val target = selectedPrinter
                            activePrintJob?.cancel()
                            jobState = JobState.Cancelled
                            if (processingJobId != null && target != null) {
                                scope.launch(Dispatchers.IO) {
                                    runCatching { IppClient.cancelJob(target, processingJobId) }
                                }
                            }
                        },
                        onDismissStatus = {
                            jobState = JobState.Idle
                        }
                    )
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                StudioMasthead(
                    printerCount = printers.size,
                    isScanning = isScanning,
                    onRefresh = { scanSeed++ },
                    onAddManual = {
                        startActivity(Intent(this@MainActivity, AddPrintersActivity::class.java))
                    },
                    onOpenSettings = {
                        startActivity(Intent(this@MainActivity, PrintSettingsActivity::class.java))
                    }
                )

                StudioTabBar(
                    activeTab = activeTab,
                    scanBadgeCount = scanPages.size,
                    onSelect = { activeTab = it }
                )

                val pendingAction = confirmMaintenanceAction
                if (pendingAction != null && selectedPrinter != null) {
                    val target = selectedPrinter
                    val isPowerClean = pendingAction == MaintenanceAction.POWER_CLEAN
                    AlertDialog(
                        onDismissRequest = { confirmMaintenanceAction = null },
                        containerColor = StudioPalette.SheetSurface,
                        titleContentColor = StudioPalette.InkPrimary,
                        textContentColor = StudioPalette.InkMuted,
                        title = {
                            Text(
                                if (isPowerClean) "Run Power Ink Flush?" else "Run Printhead Cleaning?"
                            )
                        },
                        text = {
                            Text(
                                if (isPowerClean) {
                                    "Sends a high-pressure ink flush to ${target.name}. " +
                                        "Power Ink Flush consumes significantly more ink than standard cleaning—use only for stubborn clogs."
                                } else {
                                    "Sends a hardware head-cleaning cycle to ${target.name}. " +
                                        "Cleaning uses a small amount of ink—run a Nozzle Check afterward to verify."
                                }
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    confirmMaintenanceAction = null
                                    startMaintenanceAction(target, pendingAction)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudioPalette.AccentPress,
                                    contentColor = Color.White
                                )
                            ) {
                                Text(if (isPowerClean) "Run Flush" else "Clean Head")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmMaintenanceAction = null }) {
                                Text("Cancel", color = StudioPalette.InkPrimary)
                            }
                        }
                    )
                }

                when (activeTab) {
                    StudioTab.PRINT -> {
                        PrinterWorkbenchCard(
                            printers = printers,
                            selected = selectedPrinter,
                            isScanning = isScanning,
                            expanded = showPrinterSheet,
                            onToggleExpand = { showPrinterSheet = !showPrinterSheet },
                            onSelectPrinter = { printer ->
                                selectedPrinterId = printer.id
                                selectedPrinterHost = printer.host
                                showPrinterSheet = false
                            },
                            onAddManual = {
                                startActivity(Intent(this@MainActivity, AddPrintersActivity::class.java))
                            }
                        )

                        DocumentWorkbenchCard(
                            docInfo = docInfo,
                            docLoading = docLoading,
                            docError = docError,
                            previewBitmap = previewBitmap,
                            previewLoading = previewLoading,
                            pageIndex = previewPageIndex,
                            outputPageCount = outputPageCount,
                            options = options,
                            secondaryIdBackBitmap = secondaryIdBackBitmap,
                            onPickAnyFile = { pickAnyFileLauncher.launch("*/*") },
                            onPickPhoto = { pickPhotoLauncher.launch("image/*") },
                            onPickIdBackPhoto = { pickIdBackPhotoLauncher.launch("image/*") },
                            onClearIdBackPhoto = { secondaryIdBackBitmap = null },
                            onPrevPage = {
                                if (previewPageIndex > 0) {
                                    previewPageIndex = clampPageIndex(previewPageIndex - 1, outputPageCount)
                                }
                            },
                            onNextPage = {
                                if (previewPageIndex < outputPageCount - 1) {
                                    previewPageIndex = clampPageIndex(previewPageIndex + 1, outputPageCount)
                                }
                            },
                            onFlipSide = {
                                if (canFlipDuplexSheet(previewPageIndex, outputPageCount, options.duplexMode != DuplexMode.SIMPLEX)) {
                                    val maxIdx = (outputPageCount - 1).coerceAtLeast(0)
                                    val target = if (previewPageIndex % 2 == 0) {
                                        (previewPageIndex + 1).coerceAtMost(maxIdx)
                                    } else {
                                        (previewPageIndex - 1).coerceAtLeast(0)
                                    }
                                    previewPageIndex = clampPageIndex(target, outputPageCount)
                                }
                            },
                            onRotate = {
                                val nextRot = (options.rotationDegrees + 90) % 360
                                options = options.copy(rotationDegrees = nextRot)
                            },
                            onClearDocument = {
                                val oldStaged = docInfo?.stagedFile
                                if (oldStaged != null) PageRenderer.cleanupStagedFile(oldStaged)
                                docInfo = null
                                previewBitmap = null
                                previewLoading = false
                                docError = null
                                previewPageIndex = 0
                                secondaryIdBackBitmap = null
                                lastLoadedPickSeq = null
                                onResetPick()
                            },
                            onOpenWebDialog = { showWebDialog = true }
                        )

                        if (showWebDialog) {
                            WebPagePrintDialog(
                                isLoading = webLoading,
                                statusText = webStatusText,
                                errorMessage = webErrorText,
                                onDismiss = {
                                    showWebDialog = false
                                    webErrorText = null
                                },
                                onConvertUrl = { url -> convertWebUrl(url) }
                            )
                        }

                        PrintOptionsCard(
                            options = options,
                            docInfo = docInfo,
                            selectedPageCount = selectedPageIndices.size,
                            currentPageIndex = previewPageIndex,
                            printer = selectedPrinter,
                            onChange = { options = it }
                        )
                    }

                    StudioTab.SCANNER -> {
                        ScanAndCaptureSheet(
                            selectedPrinter = selectedPrinter,
                            scanPages = scanPages,
                            isPrinting = isPrinting,
                            onScanPagesChange = { scanPages = it },
                            onPrintBitmaps = { bitmaps ->
                                val target = selectedPrinter ?: return@ScanAndCaptureSheet
                                val clampedOptions = clampOptionsToCapabilities(options, target.capabilities).copy(
                                    jobName = "OpenPrint Scan (${bitmaps.size}p)"
                                )
                                activePrintJob?.cancel()
                                val launchedJob = scope.launch(start = CoroutineStart.LAZY) {
                                    val currentJob = coroutineContext[Job]
                                    PrintCoordinator.printBitmaps(
                                        context = this@MainActivity,
                                        printer = target,
                                        bitmaps = bitmaps,
                                        options = clampedOptions,
                                        onState = { state ->
                                            runOnUiThread {
                                                if (activePrintJob === currentJob &&
                                                    (currentJob?.isActive == true || state == JobState.Cancelled)
                                                ) {
                                                    jobState = state
                                                }
                                            }
                                        }
                                    )
                                }
                                activePrintJob = launchedJob
                                launchedJob.start()
                            }
                        )
                    }

                    StudioTab.TOOLS_WIFI -> {
                        PrinterToolsSheet(
                            printers = printers,
                            selectedPrinter = selectedPrinter,
                            maintenanceRunning = maintenanceRunning,
                            maintenanceResult = maintenanceResult,
                            onSelectPrinter = { printer ->
                                selectedPrinterId = printer.id
                                selectedPrinterHost = printer.host
                                maintenanceResult = null
                            },
                            onAddManual = {
                                startActivity(Intent(this@MainActivity, AddPrintersActivity::class.java))
                            },
                            onRunMaintenance = ::handleMaintenanceRequest,
                            onDismissMaintenance = { maintenanceResult = null }
                        )
                    }
                }

                Spacer(Modifier.navigationBarsPadding())
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    @Composable
    private fun StudioTabBar(
        activeTab: StudioTab,
        scanBadgeCount: Int,
        onSelect: (StudioTab) -> Unit
    ) {
        val tabs = StudioTab.entries
        val selectedIndex = tabs.indexOf(activeTab).coerceAtLeast(0)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                .padding(3.dp)
        ) {
            val totalWidth = maxWidth
            val count = tabs.size
            val tabWidth = totalWidth / count

            val animatedIndex by animateFloatAsState(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "tab-pill-slide"
            )

            // Gliding active pill
            Surface(
                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                color = StudioPalette.SheetSurface,
                border = BorderStroke(1.dp, StudioPalette.Hairline),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .offset(x = tabWidth * animatedIndex)
                    .width(tabWidth)
                    .height(36.dp)
            ) {}

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = index == selectedIndex
                    val label = if (tab == StudioTab.SCANNER && scanBadgeCount > 0) {
                        "${tab.label} ($scanBadgeCount)"
                    } else {
                        tab.label
                    }
                    val tabColor = if (isSelected) StudioPalette.AccentPressInk else StudioPalette.InkMuted
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                            .bouncyClickable(targetScale = 0.96f, role = Role.Tab) { onSelect(tab) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            when (tab) {
                                StudioTab.PRINT -> StudioIcons.Printer(tint = tabColor, size = 14.dp)
                                StudioTab.SCANNER -> StudioIcons.Scanner(tint = tabColor, size = 14.dp)
                                StudioTab.TOOLS_WIFI -> StudioIcons.Wifi(tint = tabColor, size = 14.dp)
                            }
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = tabColor,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun StudioMasthead(
        printerCount: Int,
        isScanning: Boolean,
        onRefresh: () -> Unit,
        onAddManual: () -> Unit,
        onOpenSettings: () -> Unit
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "OpenPrint Studio",
                    style = MaterialTheme.typography.headlineLarge,
                    color = StudioPalette.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isScanning && printerCount == 0) {
                        "Looking for printers on Wi-Fi..."
                    } else if (printerCount == 0) {
                        "No printers found yet"
                    } else if (printerCount == 1) {
                        "1 printer ready"
                    } else {
                        "$printerCount printers ready"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (printerCount > 0) StudioPalette.ReadyPine else StudioPalette.InkMuted
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeaderIconButton(label = "Refresh", onClick = onRefresh, modifier = Modifier.weight(1f)) {
                    StudioIcons.RadarScan(tint = StudioPalette.InkPrimary, size = 18.dp)
                }
                HeaderIconButton(label = "Add Printer", onClick = onAddManual, modifier = Modifier.weight(1f)) {
                    StudioIcons.Plus(tint = StudioPalette.InkPrimary, size = 18.dp)
                }
                HeaderIconButton(label = "Settings", onClick = onOpenSettings, modifier = Modifier.weight(1f)) {
                    StudioIcons.Sliders(tint = StudioPalette.InkPrimary, size = 18.dp)
                }
            }
            HorizontalDivider(color = StudioPalette.Hairline)
        }
    }

    @Composable
    private fun HeaderIconButton(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        icon: @Composable () -> Unit
    ) {
        Surface(
            shape = RoundedCornerShape(StudioPalette.ControlRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline),
            modifier = modifier
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .bouncyClickable(targetScale = 0.96f, role = Role.Button, onClick = onClick)
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 42.dp)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                icon()
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioPalette.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun PrinterWorkbenchCard(
        printers: List<DiscoveredPrinter>,
        selected: DiscoveredPrinter?,
        isScanning: Boolean,
        expanded: Boolean,
        onToggleExpand: () -> Unit,
        onSelectPrinter: (DiscoveredPrinter) -> Unit,
        onAddManual: () -> Unit
    ) {
        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (selected == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            StudioIcons.Printer(tint = StudioPalette.InkMuted, size = 24.dp)
                            Column {
                                Text(
                                    text = if (isScanning) "Searching local network..." else "No printers detected",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudioPalette.InkPrimary
                                )
                                Text(
                                    text = "Connect phone and printer to the same Wi-Fi, or add by IP.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioPalette.InkMuted
                                )
                            }
                        }
                        if (isScanning) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = StudioPalette.AccentPress,
                                modifier = Modifier.padding(4.dp).width(20.dp).height(20.dp)
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onAddManual,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        border = BorderStroke(1.dp, StudioPalette.Hairline)
                    ) {
                        Text("Add Printer Manually", color = StudioPalette.InkPrimary)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                            .bouncyClickable(targetScale = 0.98f, onClick = onToggleExpand),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(StudioPalette.AccentPressSoft, RoundedCornerShape(StudioPalette.BadgeRadius))
                                    .padding(9.dp)
                            ) {
                                StudioIcons.Printer(tint = StudioPalette.AccentPress, size = 20.dp)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = selected.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = StudioPalette.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${selected.host} • ${selected.transport.label} • ${selected.discoverySource}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioPalette.InkMuted
                                )
                            }
                        }
                        if (printers.size > 1) {
                            Text(
                                text = if (expanded) "Hide (${printers.size})" else "Switch (${printers.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioPalette.AccentPressInk
                            )
                        }
                    }

                    val caps = selected.capabilities
                    if (caps != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val friendlyStatus = when (caps.state.trim().lowercase()) {
                                "idle" -> "Ready to Print"
                                "processing" -> "Printing in Progress"
                                "stopped" -> "Attention Required"
                                else -> "Status: ${caps.state}"
                            }
                            CapabilityTag(friendlyStatus)
                            CapabilityTag(if (caps.duplexSupported) "Two-sided Auto" else "Single-sided")
                            if (caps.colorSupported) CapabilityTag("Color Supported") else CapabilityTag("B&W Only")
                            CapabilityTag(if (selected.isUsb) "USB Connected" else "Wi-Fi Connected")
                        }
                        if (caps.inkSupplies.isNotEmpty()) {
                            InkLevelStrip(caps.inkSupplies)
                        }
                    }

                    AnimatedVisibility(
                        visible = expanded && printers.size > 1,
                        enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
                        exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                               shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(color = StudioPalette.Hairline)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                printers.forEach { p ->
                                    val isCurrent = p.id == selected.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                            .background(if (isCurrent) StudioPalette.MatteWell else Color.Transparent)
                                            .bouncyClickable(targetScale = 0.97f) { onSelectPrinter(p) }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(p.name, style = MaterialTheme.typography.titleMedium, color = StudioPalette.InkPrimary)
                                            Text(
                                                "${AddPrintersActivity.formatHostPort(p.host, p.port)} • ${p.transport.label}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StudioPalette.InkMuted
                                            )
                                        }
                                        if (isCurrent) {
                                            Box(
                                                modifier = Modifier
                                                    .width(8.dp)
                                                    .height(8.dp)
                                                    .background(StudioPalette.ReadyPine, CircleShape)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun CapabilityTag(text: String) {
        Box(
            modifier = Modifier
                .background(StudioPalette.PaperCanvas, RoundedCornerShape(StudioPalette.BadgeRadius))
                .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(StudioPalette.BadgeRadius))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(text = text, style = MaterialTheme.typography.labelSmall, color = StudioPalette.InkMuted)
        }
    }

    @Composable
    private fun InkLevelStrip(supplies: List<InkSupply>) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioPalette.PaperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            supplies.take(6).forEach { ink ->
                val swatch = ink.colorHex?.let { Color(it) } ?: StudioPalette.InkPrimary
                val level = ink.levelPercent.coerceIn(0, 100)
                val pctLabel = if (ink.levelPercent < 0) "--" else "$level%"
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = ink.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioPalette.InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val animatedFraction by animateFloatAsState(
                        targetValue = if (ink.levelPercent < 0) 0.5f else (level / 100f),
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "ink-fill"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(StudioPalette.SheetSurface)
                            .border(0.5.dp, StudioPalette.Hairline, RoundedCornerShape(3.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedFraction)
                                .height(6.dp)
                                .background(swatch)
                        )
                    }
                    Text(
                        text = pctLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = StudioPalette.InkSubtle,
                        maxLines = 1
                    )
                }
            }
        }
    }

    @Composable
    private fun DocumentWorkbenchCard(
        docInfo: PageRenderer.DocumentInfo?,
        docLoading: Boolean,
        docError: String?,
        previewBitmap: Bitmap?,
        previewLoading: Boolean,
        pageIndex: Int,
        outputPageCount: Int,
        options: PrintJobOptions,
        secondaryIdBackBitmap: Bitmap?,
        onPickAnyFile: () -> Unit,
        onPickPhoto: () -> Unit,
        onPickIdBackPhoto: () -> Unit,
        onClearIdBackPhoto: () -> Unit,
        onPrevPage: () -> Unit,
        onNextPage: () -> Unit,
        onFlipSide: () -> Unit,
        onRotate: () -> Unit,
        onClearDocument: () -> Unit,
        onOpenWebDialog: () -> Unit
    ) {
        var showZoomInspect by remember { mutableStateOf(false) }
        var dragAccumulator by remember { mutableFloatStateOf(0f) }

        val isDuplex = options.duplexMode != DuplexMode.SIMPLEX
        val currentSheet = (pageIndex / 2) + 1
        val totalSheets = (outputPageCount + 1) / 2
        val isFrontSide = (pageIndex % 2 == 0)
        val sideTitle = if (isFrontSide) "Front Side" else "Back Side"

        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header & Action Bar
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = docInfo?.displayName ?: "Document & Preview",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioPalette.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    docLoading -> "Loading selected file..."
                                    docInfo != null -> {
                                        val pCount = "${docInfo.pageCount} page${if (docInfo.pageCount != 1) "s" else ""}"
                                        val pSize = options.paperSize.label
                                        val pOrient = options.orientation.label
                                        val pLayout = if (options.layoutMode != PageLayoutMode.STANDARD) " • ${options.layoutMode.label}" else ""
                                        "$pCount • $pSize ($pOrient)$pLayout"
                                    }
                                    else -> "Supports PDF, Office (Word, Excel, PPT), Web Pages & Photos"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioPalette.InkMuted
                            )
                        }

                        if (docInfo != null) {
                            Surface(
                                shape = CircleShape,
                                color = StudioPalette.PaperCanvas,
                                border = BorderStroke(1.dp, StudioPalette.Hairline),
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .bouncyClickable(targetScale = 0.92f, role = Role.Button, onClick = onClearDocument)
                                    .semantics { contentDescription = "Clear selected document" }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    StudioIcons.Close(tint = StudioPalette.InkMuted, size = 14.dp)
                                }
                            }
                        }
                    }

                    if (docInfo != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isImageDoc = docInfo.kind == PageRenderer.SourceKind.IMAGE
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                color = StudioPalette.PaperCanvas,
                                border = BorderStroke(1.dp, StudioPalette.Hairline),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                    .bouncyClickable(
                                        targetScale = 0.96f,
                                        role = Role.Button,
                                        onClick = if (isImageDoc) onPickPhoto else onPickAnyFile
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isImageDoc) {
                                        StudioIcons.PhotoFrame(tint = StudioPalette.InkPrimary, size = 14.dp)
                                    } else {
                                        StudioIcons.Document(tint = StudioPalette.InkPrimary, size = 14.dp)
                                    }
                                    Text(
                                        text = if (isImageDoc) "Change Photo" else "Change File",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioPalette.InkPrimary
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                color = StudioPalette.PaperCanvas,
                                border = BorderStroke(1.dp, StudioPalette.Hairline),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                    .bouncyClickable(targetScale = 0.96f, role = Role.Button, onClick = onOpenWebDialog)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StudioIcons.Globe(tint = StudioPalette.InkPrimary, size = 14.dp)
                                    Text(
                                        text = "Web URL",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioPalette.InkPrimary
                                    )
                                }
                            }

                            val normRot = ((options.rotationDegrees % 360) + 360) % 360
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                color = if (normRot != 0) StudioPalette.AccentPressSoft else StudioPalette.PaperCanvas,
                                border = BorderStroke(1.dp, if (normRot != 0) StudioPalette.AccentPress.copy(alpha = 0.4f) else StudioPalette.Hairline),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                    .bouncyClickable(targetScale = 0.96f, role = Role.Button, onClick = onRotate)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StudioIcons.Rotate(
                                        tint = if (normRot != 0) StudioPalette.AccentPressInk else StudioPalette.InkPrimary,
                                        size = 14.dp
                                    )
                                    Text(
                                        text = if (normRot != 0) "Rotate $normRot°" else "Rotate",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = if (normRot != 0) StudioPalette.AccentPressInk else StudioPalette.InkPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                if (docError != null) {
                    val err = remember(docError) {
                        UserFacingErrorFormatter.format(docError, fallbackTitle = "Cannot Open File")
                    }
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        color = StudioPalette.AlertVenetianSoft,
                        border = BorderStroke(1.dp, StudioPalette.AlertVenetian.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = err.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = StudioPalette.AlertVenetian
                            )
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
                        }
                    }
                }

                // Archival Preview Well
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                        .padding(horizontal = 8.dp, vertical = 14.dp)
                        .pointerInput(pageIndex, outputPageCount) {
                            if (outputPageCount > 1) {
                                detectHorizontalDragGestures(
                                    onDragStart = { dragAccumulator = 0f },
                                    onDragEnd = {
                                        if (dragAccumulator > 50f && pageIndex > 0) {
                                            onPrevPage()
                                        } else if (dragAccumulator < -50f && pageIndex < outputPageCount - 1) {
                                            onNextPage()
                                        }
                                        dragAccumulator = 0f
                                    },
                                    onDragCancel = { dragAccumulator = 0f },
                                    onHorizontalDrag = { _, dragAmount ->
                                        dragAccumulator += dragAmount
                                    }
                                )
                            }
                        }
                ) {
                    if (docLoading) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 26.dp)
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = StudioPalette.AccentPress)
                            Text("Preparing file...", style = MaterialTheme.typography.labelMedium, color = StudioPalette.InkMuted)
                        }
                    } else if (docInfo == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(vertical = 24.dp, horizontal = 12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(StudioPalette.PaperCanvas, CircleShape)
                                    .border(1.dp, StudioPalette.Hairline, CircleShape)
                                    .padding(14.dp)
                            ) {
                                StudioIcons.Document(tint = StudioPalette.AccentPress, size = 30.dp)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Choose Document or Photo",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StudioPalette.InkPrimary
                                )
                                Text(
                                    text = "Select a PDF, Office doc (Word, Excel, PPT), photo, or web page to preview",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioPalette.InkMuted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.widthIn(max = 280.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PickerButton(
                                    label = "Files",
                                    onClick = onPickAnyFile,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    StudioIcons.Document(tint = StudioPalette.InkPrimary, size = 18.dp)
                                }
                                PickerButton(
                                    label = "Photos",
                                    onClick = onPickPhoto,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    StudioIcons.PhotoFrame(tint = StudioPalette.InkPrimary, size = 18.dp)
                                }
                                PickerButton(
                                    label = "Web URL",
                                    onClick = onOpenWebDialog,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    StudioIcons.Globe(tint = StudioPalette.InkPrimary, size = 18.dp)
                                }
                            }
                        }
                    } else if (outputPageCount <= 0) {
                        Text(
                            text = "No pages match page range \"${options.pageRangeSpec}\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioPalette.AlertVenetian,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 22.dp)
                        )
                    } else {
                        val paperAspect = previewAspectRatio(options.paperSize, options.orientation)
                        RealisticPageCurlPreview(
                            pageIndex = pageIndex,
                            outputPageCount = outputPageCount,
                            previewBitmap = previewBitmap,
                            previewLoading = previewLoading,
                            options = options,
                            paperAspect = paperAspect,
                            dragAccumulator = dragAccumulator,
                            isDuplex = isDuplex,
                            onInspectZoom = {
                                if (previewBitmap != null && !previewBitmap.isRecycled) {
                                    showZoomInspect = true
                                }
                            }
                        )
                    }
                }

                if (docInfo != null && outputPageCount > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                            color = StudioPalette.MatteWell,
                            border = BorderStroke(1.dp, StudioPalette.Hairline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                .bouncyClickable(targetScale = 0.96f) {
                                    if (previewBitmap != null && !previewBitmap.isRecycled) {
                                        showZoomInspect = true
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                StudioIcons.Document(tint = StudioPalette.InkMuted, size = 12.dp)
                                Text(
                                    text = "Tap to Inspect & Zoom",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioPalette.InkPrimary
                                )
                            }
                        }

                        Text(
                            text = when {
                                options.borderless -> "Full Bleed Borderless"
                                options.fitToPage -> "Safe Margins Active (3.5mm)"
                                else -> "Fill Printable Area"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                    }
                }

                if (docInfo != null && outputPageCount > 1) {
                    val canFlip = canFlipDuplexSheet(pageIndex, outputPageCount, isDuplex)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onPrevPage,
                            enabled = pageIndex > 0,
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            border = BorderStroke(1.dp, StudioPalette.Hairline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = StudioPalette.InkPrimary,
                                disabledContentColor = StudioPalette.InkSubtle
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.pressDamp(0.96f)
                        ) {
                            StudioIcons.Chevron(
                                tint = if (pageIndex > 0) StudioPalette.InkPrimary else StudioPalette.InkSubtle,
                                pointRight = false,
                                size = 13.dp
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Prev")
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                        ) {
                            Text(
                                text = if (isDuplex) {
                                    "Sheet $currentSheet of $totalSheets • $sideTitle"
                                } else {
                                    val unit = if (options.layoutMode == PageLayoutMode.STANDARD) "Page" else "Sheet"
                                    "$unit ${pageIndex + 1} of $outputPageCount"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold,
                                color = StudioPalette.InkPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (canFlip) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = StudioPalette.AccentPressSoft,
                                    border = BorderStroke(1.dp, StudioPalette.AccentPress.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .padding(top = 3.dp)
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.96f, onClick = onFlipSide)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        StudioIcons.Rotate(tint = StudioPalette.AccentPressInk, size = 10.dp)
                                        Text(
                                            text = "Flip to ${if (isFrontSide) "Back" else "Front"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = StudioPalette.AccentPressInk
                                        )
                                    }
                                }
                            } else if (isDuplex) {
                                Text(
                                    text = "Total ${docInfo.pageCount} pages",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioPalette.InkMuted
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onNextPage,
                            enabled = pageIndex < outputPageCount - 1,
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            border = BorderStroke(1.dp, StudioPalette.Hairline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = StudioPalette.InkPrimary,
                                disabledContentColor = StudioPalette.InkSubtle
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.pressDamp(0.96f)
                        ) {
                            Text("Next")
                            Spacer(Modifier.width(4.dp))
                            StudioIcons.Chevron(
                                tint = if (pageIndex < outputPageCount - 1) StudioPalette.InkPrimary else StudioPalette.InkSubtle,
                                pointRight = true,
                                size = 13.dp
                            )
                        }
                    }
                }

                if (showZoomInspect && docInfo != null) {
                    FullscreenPreviewDialog(
                        docInfo = docInfo,
                        previewBitmap = previewBitmap,
                        pageIndex = pageIndex,
                        outputPageCount = outputPageCount,
                        options = options,
                        onPrevPage = onPrevPage,
                        onNextPage = onNextPage,
                        onFlipSide = onFlipSide,
                        onDismiss = { showZoomInspect = false }
                    )
                }

                if (options.layoutMode == PageLayoutMode.ID_CARD_2IN1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(StudioPalette.PaperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
                            .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ID Back Side",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioPalette.InkPrimary
                            )
                            Text(
                                text = if (secondaryIdBackBitmap != null) {
                                    "Back photo attached (${secondaryIdBackBitmap.width}x${secondaryIdBackBitmap.height})"
                                } else {
                                    "Uses page 2 if present, or pick a separate photo"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioPalette.InkMuted
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = onPickIdBackPhoto,
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                border = BorderStroke(1.dp, StudioPalette.Hairline)
                            ) {
                                Text("Pick Back Side Photo", color = StudioPalette.InkPrimary)
                            }
                            if (secondaryIdBackBitmap != null) {
                                TextButton(onClick = onClearIdBackPhoto) {
                                    Text("Clear", color = StudioPalette.AlertVenetian)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PickerButton(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        icon: @Composable () -> Unit
    ) {
        Surface(
            shape = RoundedCornerShape(StudioPalette.ControlRadius),
            color = StudioPalette.PaperCanvas,
            border = BorderStroke(1.dp, StudioPalette.Hairline),
            modifier = modifier
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .bouncyClickable(targetScale = 0.96f, role = Role.Button, onClick = onClick)
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                icon()
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = StudioPalette.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun RealisticPageCurlPreview(
        pageIndex: Int,
        outputPageCount: Int,
        previewBitmap: Bitmap?,
        previewLoading: Boolean,
        options: PrintJobOptions,
        paperAspect: Float,
        dragAccumulator: Float,
        isDuplex: Boolean,
        onInspectZoom: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val density = LocalDensity.current
        var displayedPageIndex by remember { mutableIntStateOf(pageIndex) }
        var previousBitmap by remember { mutableStateOf<Bitmap?>(null) }
        var currentBitmap by remember { mutableStateOf<Bitmap?>(previewBitmap) }
        var curlType by remember { mutableIntStateOf(1) } // 1 = forward, -1 = backward, 2 = duplex flip
        val curlAnim = remember { Animatable(0f) }

        LaunchedEffect(previewBitmap) {
            if (previewBitmap != null && !previewBitmap.isRecycled) {
                currentBitmap = previewBitmap
            }
        }

        LaunchedEffect(pageIndex) {
            if (pageIndex != displayedPageIndex) {
                val oldIdx = displayedPageIndex
                val newIdx = pageIndex
                val isDuplexFlip = isDuplex && (oldIdx / 2 == newIdx / 2)

                curlType = when {
                    isDuplexFlip -> 2
                    newIdx > oldIdx -> 1
                    else -> -1
                }

                previousBitmap = currentBitmap ?: previewBitmap
                displayedPageIndex = newIdx

                curlAnim.snapTo(0f)
                curlAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.82f,
                        stiffness = 280f
                    )
                )
                previousBitmap = null
            }
        }

        val isAnimating = curlAnim.isRunning
        val isDragging = !isAnimating && abs(dragAccumulator) > 1f
        val effectiveP = when {
            isAnimating -> curlAnim.value
            isDragging -> {
                if (dragAccumulator < 0f && pageIndex < outputPageCount - 1) {
                    (-dragAccumulator / 220f).coerceIn(0f, 0.75f)
                } else if (dragAccumulator > 0f && pageIndex > 0) {
                    (dragAccumulator / 220f).coerceIn(0f, 0.75f)
                } else 0f
            }
            else -> 0f
        }
        val effectiveCurlType = when {
            isAnimating -> curlType
            isDragging -> if (dragAccumulator < 0f) 1 else -1
            else -> 1
        }

        val sheetWidthFraction = if (paperAspect > 1f) 0.92f else 0.72f
        val sheetModifier = Modifier
            .fillMaxWidth(sheetWidthFraction)
            .heightIn(min = 180.dp, max = 340.dp)
            .aspectRatio(paperAspect)

        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.fillMaxWidth()
        ) {
            if (effectiveP <= 0.001f || (effectiveCurlType != 2 && previousBitmap == null && !isDragging)) {
                // Static Single Sheet View
                PaperSheetSurface(
                    bitmap = currentBitmap ?: previewBitmap,
                    pageIndex = pageIndex,
                    previewLoading = previewLoading,
                    options = options,
                    modifier = sheetModifier
                        .clip(RoundedCornerShape(2.dp))
                        .bouncyClickable(
                            targetScale = 0.98f,
                            onClick = onInspectZoom
                        )
                )
            } else if (effectiveCurlType == 2) {
                // Duplex 3D Center-Axis Flip View
                val rotationYVal = 180f * effectiveP
                val elevationVal = (6.dp + (8.dp * sin(effectiveP * Math.PI.toFloat()))).coerceAtLeast(0.dp)
                val isShowingFront = rotationYVal <= 90f
                val activeBmp = if (isShowingFront) (previousBitmap ?: currentBitmap) else (currentBitmap ?: previewBitmap)

                Box(
                    modifier = sheetModifier
                        .graphicsLayer {
                            cameraDistance = 16f * density.density
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                            rotationY = rotationYVal
                            shadowElevation = elevationVal.toPx()
                        }
                        .clip(RoundedCornerShape(2.dp))
                        .bouncyClickable(targetScale = 0.98f, onClick = onInspectZoom)
                ) {
                    PaperSheetSurface(
                        bitmap = activeBmp,
                        pageIndex = if (isShowingFront) displayedPageIndex else pageIndex,
                        previewLoading = previewLoading,
                        options = options,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (!isShowingFront) Modifier.graphicsLayer { scaleX = -1f } else Modifier
                            )
                    )

                    // Specular light sheen passing over the rotating paper
                    val sheenIntensity = (sin(effectiveP * Math.PI.toFloat()) * 0.45f).coerceIn(0f, 0.5f)
                    if (sheenIntensity > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.White.copy(alpha = sheenIntensity),
                                            Color.Transparent
                                        ),
                                        startX = 0f,
                                        endX = Float.POSITIVE_INFINITY
                                    )
                                )
                        )
                    }
                }
            } else {
                // 3D Realistic Page Curl (Forward or Backward)
                val isForward = effectiveCurlType == 1

                // 1. Bottom Revealed Sheet (Lands on platen)
                Box(
                    modifier = sheetModifier
                        .clip(RoundedCornerShape(2.dp))
                ) {
                    PaperSheetSurface(
                        bitmap = currentBitmap ?: previewBitmap,
                        pageIndex = pageIndex,
                        previewLoading = previewLoading,
                        options = options,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Cast shadow from the curling top sheet
                    val shadowAlpha = (sin(effectiveP * Math.PI.toFloat()) * 0.4f).coerceIn(0f, 0.45f)
                    if (shadowAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = if (isForward) {
                                            listOf(
                                                Color.Black.copy(alpha = shadowAlpha),
                                                Color.Black.copy(alpha = shadowAlpha * 0.3f),
                                                Color.Transparent
                                            )
                                        } else {
                                            listOf(
                                                Color.Transparent,
                                                Color.Black.copy(alpha = shadowAlpha * 0.3f),
                                                Color.Black.copy(alpha = shadowAlpha)
                                            )
                                        }
                                    )
                                )
                        )
                    }
                }

                // 2. Curling Top Sheet (Peeling off the stack)
                if (effectiveP < 0.98f) {
                    val rotY = if (isForward) -115f * effectiveP else -115f * (1f - effectiveP)
                    val lift = sin(effectiveP * Math.PI.toFloat())
                    val liftElevation = (6.dp + (10.dp * lift)).coerceAtLeast(0.dp)
                    val transXOffset = if (isForward) -0.05f * effectiveP else 0.05f * (1f - effectiveP)

                    Box(
                        modifier = sheetModifier
                            .graphicsLayer {
                                cameraDistance = 16f * density.density
                                transformOrigin = if (isForward) TransformOrigin(0f, 0.5f) else TransformOrigin(1f, 0.5f)
                                rotationY = rotY
                                translationX = size.width * transXOffset
                                shadowElevation = liftElevation.toPx()
                            }
                            .clip(RoundedCornerShape(2.dp))
                            .drawWithContent {
                                drawContent()

                                // Cylinder ridge shadow and specular apex highlight
                                if (effectiveP > 0.02f && effectiveP < 0.98f) {
                                    val ridgeX = if (isForward) size.width * (1f - effectiveP * 0.85f) else size.width * (effectiveP * 0.85f)
                                    val ridgeWidth = size.width * 0.22f

                                    // Dynamic crease inner shadow
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                Color.Black.copy(alpha = 0.32f * lift),
                                                Color.Transparent
                                            ),
                                            startX = (ridgeX - ridgeWidth).coerceAtLeast(0f),
                                            endX = (ridgeX + ridgeWidth).coerceAtMost(size.width)
                                        )
                                    )

                                    // Specular paper highlight along cylinder peak
                                    drawLine(
                                        color = Color.White.copy(alpha = 0.52f * lift),
                                        start = Offset(ridgeX, 0f),
                                        end = Offset(ridgeX, size.height),
                                        strokeWidth = 2.dp.toPx()
                                    )

                                    // Physical paper backside when turned past 90 degrees
                                    if (rotY < -90f) {
                                        drawRect(Color(0xFFFCF9F4).copy(alpha = 0.92f))
                                    }
                                }
                            }
                    ) {
                        PaperSheetSurface(
                            bitmap = previousBitmap ?: currentBitmap ?: previewBitmap,
                            pageIndex = displayedPageIndex,
                            previewLoading = false,
                            options = options,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun PaperSheetSurface(
        bitmap: Bitmap?,
        pageIndex: Int,
        previewLoading: Boolean,
        options: PrintJobOptions,
        modifier: Modifier = Modifier
    ) {
        Surface(
            shape = RoundedCornerShape(2.dp),
            color = Color.White,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, StudioPalette.Hairline),
            modifier = modifier
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (bitmap != null && !bitmap.isRecycled) {
                    val monoFilter = if (options.colorMode == ColorMode.MONOCHROME) {
                        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                    } else {
                        null
                    }
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Sheet ${pageIndex + 1} preview",
                        contentScale = ContentScale.Fit,
                        colorFilter = monoFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        if (previewLoading) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = StudioPalette.AccentPress)
                        }
                    }
                }

                // Subtle safe margin boundary overlay
                if (options.fitToPage && !options.borderless) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(5.dp)
                            .border(
                                width = 1.dp,
                                color = StudioPalette.AccentPress.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(1.dp)
                            )
                    )
                }

                if (previewLoading && bitmap != null) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = StudioPalette.AccentPress,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(18.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun FullscreenPreviewDialog(
        docInfo: PageRenderer.DocumentInfo,
        previewBitmap: Bitmap?,
        pageIndex: Int,
        outputPageCount: Int,
        options: PrintJobOptions,
        onPrevPage: () -> Unit,
        onNextPage: () -> Unit,
        onFlipSide: () -> Unit,
        onDismiss: () -> Unit
    ) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            val coroutineScope = rememberCoroutineScope()
            val scaleAnim = remember { Animatable(1f) }
            val offsetXAnim = remember { Animatable(0f) }
            val offsetYAnim = remember { Animatable(0f) }

            val context = LocalContext.current
            val isReduced = remember(context) { context.isReducedMotionEnabled() }

            LaunchedEffect(pageIndex) {
                if (isReduced) {
                    scaleAnim.snapTo(1f)
                    offsetXAnim.snapTo(0f)
                    offsetYAnim.snapTo(0f)
                } else {
                    scaleAnim.animateTo(
                        1f,
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                    )
                    offsetXAnim.animateTo(
                        0f,
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                    )
                    offsetYAnim.animateTo(
                        0f,
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                    )
                }
            }

            val paperAspect = previewAspectRatio(options.paperSize, options.orientation)
            val isDuplex = options.duplexMode != DuplexMode.SIMPLEX
            val currentSheet = (pageIndex / 2) + 1
            val totalSheets = (outputPageCount + 1) / 2
            val isFront = (pageIndex % 2 == 0)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .dialogEntrance(initialScale = 0.96f, durationMillis = 240)
                    .background(StudioPalette.MatteWell.copy(alpha = 0.98f))
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = docInfo.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioPalette.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isDuplex && outputPageCount > 1) {
                                "Sheet $currentSheet of $totalSheets • ${if (isFront) "Front Side" else "Back Side"} (Page ${pageIndex + 1})"
                            } else {
                                "Page ${pageIndex + 1} of $outputPageCount • ${options.paperSize.label} ${options.orientation.label}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (scaleAnim.value > 1.05f) {
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = StudioPalette.AccentPress,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                    .bouncyClickable(targetScale = 0.95f) {
                                        coroutineScope.launch {
                                            if (isReduced) {
                                                scaleAnim.snapTo(1f)
                                                offsetXAnim.snapTo(0f)
                                                offsetYAnim.snapTo(0f)
                                            } else {
                                                launch {
                                                    scaleAnim.animateTo(
                                                        1f,
                                                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                                                    )
                                                }
                                                launch {
                                                    offsetXAnim.animateTo(
                                                        0f,
                                                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                                                    )
                                                }
                                                launch {
                                                    offsetYAnim.animateTo(
                                                        0f,
                                                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                                                    )
                                                }
                                            }
                                        }
                                    }
                            ) {
                                Text(
                                    text = "${(scaleAnim.value * 100).roundToInt()}% Reset",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = StudioPalette.SheetSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            border = BorderStroke(1.dp, StudioPalette.Hairline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StudioPalette.InkPrimary),
                            modifier = Modifier.pressDamp(0.96f)
                        ) {
                            StudioIcons.Close(tint = StudioPalette.InkPrimary, size = 14.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Close")
                        }
                    }
                }

                // Interactive Zoom Canvas
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 56.dp, bottom = 88.dp, start = 16.dp, end = 16.dp)
                        .pointerInput(pageIndex, isReduced) {
                            detectTapGestures(
                                onDoubleTap = { tapCenter ->
                                    coroutineScope.launch {
                                        val currentScale = scaleAnim.value
                                        val targetScale = if (currentScale > 1.2f) 1f else 2.5f
                                        if (isReduced) {
                                            scaleAnim.snapTo(targetScale)
                                            offsetXAnim.snapTo(0f)
                                            offsetYAnim.snapTo(0f)
                                        } else {
                                            val animSpec = spring<Float>(
                                                dampingRatio = Spring.DampingRatioLowBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                            launch { scaleAnim.animateTo(targetScale, animSpec) }
                                            if (targetScale == 1f) {
                                                launch { offsetXAnim.animateTo(0f, animSpec) }
                                                launch { offsetYAnim.animateTo(0f, animSpec) }
                                            } else {
                                                val (maxX, maxY) = PreviewGesturePhysics.maxPanOffset(targetScale)
                                                val targetX = (size.width / 2f - tapCenter.x).coerceIn(-maxX, maxX)
                                                val targetY = (size.height / 2f - tapCenter.y).coerceIn(-maxY, maxY)
                                                launch { offsetXAnim.animateTo(targetX, animSpec) }
                                                launch { offsetYAnim.animateTo(targetY, animSpec) }
                                            }
                                        }
                                    }
                                }
                            )
                        }
                        .pointerInput(pageIndex, isReduced) {
                            detectZoomPanGestures(
                                onGesture = { _, pan, zoom ->
                                    val rawScale = scaleAnim.value * zoom
                                    val effectiveScale = PreviewGesturePhysics.calculateElasticScale(rawScale)

                                    val (maxX, maxY) = PreviewGesturePhysics.maxPanOffset(effectiveScale)
                                    val rawX = offsetXAnim.value + pan.x
                                    val rawY = offsetYAnim.value + pan.y
                                    val effectiveX = PreviewGesturePhysics.calculateElasticOffset(rawX, -maxX, maxX)
                                    val effectiveY = PreviewGesturePhysics.calculateElasticOffset(rawY, -maxY, maxY)

                                    coroutineScope.launch {
                                        scaleAnim.snapTo(effectiveScale)
                                        offsetXAnim.snapTo(effectiveX)
                                        offsetYAnim.snapTo(effectiveY)
                                    }
                                },
                                onGestureEnd = {
                                    val clampedScale = scaleAnim.value.coerceIn(1f, 5f)
                                    val (boundedMaxX, boundedMaxY) = PreviewGesturePhysics.maxPanOffset(clampedScale)
                                    val clampedX = if (clampedScale <= 1.05f) 0f else offsetXAnim.value.coerceIn(-boundedMaxX, boundedMaxX)
                                    val clampedY = if (clampedScale <= 1.05f) 0f else offsetYAnim.value.coerceIn(-boundedMaxY, boundedMaxY)

                                    coroutineScope.launch {
                                        if (isReduced) {
                                            scaleAnim.snapTo(clampedScale)
                                            offsetXAnim.snapTo(clampedX)
                                            offsetYAnim.snapTo(clampedY)
                                        } else {
                                            val springSpec = spring<Float>(
                                                dampingRatio = Spring.DampingRatioLowBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                            if (scaleAnim.value != clampedScale) {
                                                launch { scaleAnim.animateTo(clampedScale, springSpec) }
                                            }
                                            if (offsetXAnim.value != clampedX) {
                                                launch { offsetXAnim.animateTo(clampedX, springSpec) }
                                            }
                                            if (offsetYAnim.value != clampedY) {
                                                launch { offsetYAnim.animateTo(clampedY, springSpec) }
                                            }
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = Color.White,
                        shadowElevation = 14.dp,
                        border = BorderStroke(1.dp, StudioPalette.Hairline),
                        modifier = Modifier
                            .fillMaxHeight(0.85f)
                            .aspectRatio(paperAspect)
                            .graphicsLayer {
                                scaleX = scaleAnim.value
                                scaleY = scaleAnim.value
                                translationX = offsetXAnim.value
                                translationY = offsetYAnim.value
                            }
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (previewBitmap != null && !previewBitmap.isRecycled) {
                                val monoFilter = if (options.colorMode == ColorMode.MONOCHROME) {
                                    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                                } else {
                                    null
                                }
                                Image(
                                    bitmap = previewBitmap.asImageBitmap(),
                                    contentDescription = "Page ${pageIndex + 1} zoom preview",
                                    contentScale = ContentScale.Fit,
                                    colorFilter = monoFilter,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, color = StudioPalette.AccentPress)
                                }
                            }

                            if (options.fitToPage && !options.borderless) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(8.dp)
                                        .border(
                                            width = 1.dp,
                                            color = StudioPalette.AccentPress.copy(alpha = 0.25f),
                                            shape = RoundedCornerShape(1.dp)
                                        )
                                )
                            }
                        }
                    }
                }

                // Bottom Navigation Strip
                if (outputPageCount > 1) {
                    val canFlip = canFlipDuplexSheet(pageIndex, outputPageCount, isDuplex)
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = StudioPalette.SheetSurface,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, StudioPalette.Hairline),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 28.dp, start = 16.dp, end = 16.dp)
                            .wrapContentWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onPrevPage,
                                enabled = pageIndex > 0,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (pageIndex > 0) StudioPalette.Hairline else StudioPalette.Hairline.copy(alpha = 0.5f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = StudioPalette.InkPrimary,
                                    disabledContentColor = StudioPalette.InkSubtle.copy(alpha = 0.6f)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.pressDamp(0.96f)
                            ) {
                                StudioIcons.Chevron(
                                    tint = if (pageIndex > 0) StudioPalette.InkPrimary else StudioPalette.InkSubtle.copy(alpha = 0.6f),
                                    pointRight = false,
                                    size = 12.dp
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Prev")
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = StudioPalette.MatteWell,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${pageIndex + 1} / $outputPageCount",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = StudioPalette.InkPrimary
                                    )

                                    if (canFlip) {
                                        Surface(
                                            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                            color = StudioPalette.AccentPressSoft,
                                            border = BorderStroke(1.dp, StudioPalette.AccentPress.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                                .bouncyClickable(targetScale = 0.96f, onClick = onFlipSide)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                StudioIcons.Rotate(tint = StudioPalette.AccentPressInk, size = 10.dp)
                                                Text(
                                                    text = "Flip",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = StudioPalette.AccentPressInk
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = onNextPage,
                                enabled = pageIndex < outputPageCount - 1,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (pageIndex < outputPageCount - 1) StudioPalette.Hairline else StudioPalette.Hairline.copy(alpha = 0.5f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = StudioPalette.InkPrimary,
                                    disabledContentColor = StudioPalette.InkSubtle.copy(alpha = 0.6f)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.pressDamp(0.96f)
                            ) {
                                Text("Next")
                                Spacer(Modifier.width(4.dp))
                                StudioIcons.Chevron(
                                    tint = if (pageIndex < outputPageCount - 1) StudioPalette.InkPrimary else StudioPalette.InkSubtle.copy(alpha = 0.6f),
                                    pointRight = true,
                                    size = 12.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun WebPagePrintDialog(
        isLoading: Boolean,
        statusText: String,
        errorMessage: String?,
        onDismiss: () -> Unit,
        onConvertUrl: (String) -> Unit
    ) {
        var inputUrl by rememberSaveable { mutableStateOf("") }
        val clipboardManager = LocalClipboardManager.current

        Dialog(
            onDismissRequest = { if (!isLoading) onDismiss() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = StudioPalette.SheetSurface,
                shadowElevation = 16.dp,
                border = BorderStroke(1.dp, StudioPalette.Hairline),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 440.dp)
                    .padding(16.dp)
                    .dialogEntrance(initialScale = 0.95f, durationMillis = 220)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = StudioPalette.AccentPressSoft,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    StudioIcons.Globe(tint = StudioPalette.AccentPressInk, size = 20.dp)
                                }
                            }
                            Column {
                                Text(
                                    text = "Print Web Page",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = StudioPalette.InkPrimary
                                )
                                Text(
                                    text = "Convert live URL into printable pages",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioPalette.InkMuted
                                )
                            }
                        }

                        if (!isLoading) {
                            Surface(
                                shape = CircleShape,
                                color = StudioPalette.PaperCanvas,
                                border = BorderStroke(1.dp, StudioPalette.Hairline),
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .bouncyClickable(targetScale = 0.92f, role = Role.Button, onClick = onDismiss)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    StudioIcons.Close(tint = StudioPalette.InkMuted, size = 14.dp)
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = inputUrl,
                        onValueChange = { inputUrl = it },
                        label = { Text("Web Page URL") },
                        placeholder = { Text("https://example.com/article") },
                        singleLine = true,
                        enabled = !isLoading,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = StudioPalette.AccentPress,
                            unfocusedBorderColor = StudioPalette.Hairline,
                            focusedLabelColor = StudioPalette.AccentPress,
                            cursorColor = StudioPalette.AccentPress
                        ),
                        trailingIcon = {
                            if (!isLoading) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = StudioPalette.PaperCanvas,
                                    border = BorderStroke(1.dp, StudioPalette.Hairline),
                                    modifier = Modifier
                                        .padding(end = 4.dp)
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.94f) {
                                            val clipText = clipboardManager.getText()?.text?.trim()
                                            if (!clipText.isNullOrBlank()) {
                                                inputUrl = clipText
                                            }
                                        }
                                ) {
                                    Text(
                                        text = "Paste",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = StudioPalette.InkPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isLoading) {
                        Surface(
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            color = StudioPalette.AccentPressSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = StudioPalette.AccentPressInk,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = statusText.ifBlank { "Rendering web page..." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioPalette.AccentPressInk
                                )
                            }
                        }
                    }

                    if (errorMessage != null && !isLoading) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioPalette.AlertVenetian
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !isLoading,
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            border = BorderStroke(1.dp, StudioPalette.Hairline),
                            modifier = Modifier
                                .weight(1f)
                                .pressDamp(0.96f)
                        ) {
                            Text("Cancel", color = StudioPalette.InkMuted)
                        }

                        Button(
                            onClick = {
                                val url = inputUrl.trim()
                                if (url.isNotBlank()) onConvertUrl(url)
                            },
                            enabled = !isLoading && inputUrl.trim().isNotBlank(),
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioPalette.AccentPress,
                                contentColor = StudioPalette.AccentPressInk,
                                disabledContainerColor = StudioPalette.MatteWell,
                                disabledContentColor = StudioPalette.InkSubtle
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .pressDamp(0.96f)
                        ) {
                            Text("Preview & Print")
                        }
                    }
                }
            }
        }
    }

        private enum class ScalingMode(val label: String) {
        FIT("Fit Margins"),
        FILL("Fill Page"),
        BORDERLESS("Borderless")
    }

    @Composable
    private fun <T> MobbinSegmentedControl(
        items: List<T>,
        selectedItem: T,
        onSelect: (T) -> Unit,
        modifier: Modifier = Modifier,
        labelProvider: (T) -> String = { it.toString() }
    ) {
        StudioSegmentedControl(
            items = items,
            selectedItem = selectedItem,
            onSelect = onSelect,
            modifier = modifier,
            labelProvider = labelProvider
        )
    }

    @Composable
    private fun PrintOptionsCard(
        options: PrintJobOptions,
        docInfo: PageRenderer.DocumentInfo?,
        selectedPageCount: Int,
        currentPageIndex: Int,
        printer: DiscoveredPrinter?,
        onChange: (PrintJobOptions) -> Unit
    ) {
        val hasAdjustments = options.brightness != 0 || options.contrast != 0 || options.saturation != 0
        val hasCustomMoreOptions = (options.paperSize != PaperSize.LETTER && options.paperSize != PaperSize.A4) ||
            options.borderless ||
            !options.fitToPage ||
            options.quality != PrintQuality.NORMAL ||
            options.mediaType != MediaType.PLAIN ||
            options.orientation != PageOrientation.AUTO ||
            options.paperSource != PaperSource.AUTO ||
            hasAdjustments
        var moreOptionsExpanded by rememberSaveable { mutableStateOf(hasCustomMoreOptions) }

        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Copies Stepper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val maxCopies = minOf(99, printer?.capabilities?.maxCopies ?: 99).coerceAtLeast(1)
                    Text("Print Setup", style = MaterialTheme.typography.titleMedium, color = StudioPalette.InkPrimary)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Copies", style = MaterialTheme.typography.labelMedium, color = StudioPalette.InkMuted)
                        StepperButton(
                            description = "Decrease copies",
                            enabled = options.copies > 1,
                            onClick = {
                                if (options.copies > 1) onChange(options.copy(copies = options.copies - 1))
                            }
                        ) {
                            StudioIcons.Minus(
                                tint = if (options.copies > 1) StudioPalette.InkPrimary else StudioPalette.InkSubtle,
                                size = 14.dp
                            )
                        }
                        Text(
                            text = options.copies.toString(),
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            color = StudioPalette.InkPrimary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        StepperButton(
                            description = "Increase copies",
                            enabled = options.copies < maxCopies,
                            onClick = {
                                if (options.copies < maxCopies) onChange(options.copy(copies = options.copies + 1))
                            }
                        ) {
                            StudioIcons.Plus(
                                tint = if (options.copies < maxCopies) StudioPalette.InkPrimary else StudioPalette.InkSubtle,
                                size = 14.dp
                            )
                        }
                    }
                }

                // Pages / Page Range (Always visible in Print Setup)
                val hasDoc = docInfo != null
                val totalPages = docInfo?.pageCount ?: 1
                val currentPageNum = (currentPageIndex + 1).coerceIn(1, totalPages)
                val isAll = options.pageRangeSpec.isBlank()
                val isCurrentOnly = hasDoc && totalPages > 1 && options.pageRangeSpec.trim() == "$currentPageNum"
                val isCustom = !isAll && !isCurrentOnly
                var showCustomInput by rememberSaveable(docInfo) { mutableStateOf(isCustom) }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OptionStripLabel("Pages")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val allLabel = when {
                            !hasDoc -> "All Pages"
                            totalPages == 1 -> "All (1 Page)"
                            else -> "All ($totalPages)"
                        }
                        OptionChip(
                            label = allLabel,
                            selected = isAll && !showCustomInput,
                            onClick = {
                                showCustomInput = false
                                onChange(options.copy(pageRangeSpec = ""))
                            }
                        )
                        if (hasDoc && totalPages > 1) {
                            OptionChip(
                                label = "Current ($currentPageNum)",
                                selected = isCurrentOnly && !showCustomInput,
                                onClick = {
                                    showCustomInput = false
                                    onChange(options.copy(pageRangeSpec = "$currentPageNum"))
                                }
                            )
                        }
                        OptionChip(
                            label = if (isCustom && options.pageRangeSpec.isNotBlank()) {
                                if (options.pageRangeSpec.length > 8) "Range: ${options.pageRangeSpec.take(7)}…" else "Range: ${options.pageRangeSpec}"
                            } else {
                                "Custom..."
                            },
                            selected = showCustomInput || isCustom,
                            onClick = {
                                showCustomInput = true
                            }
                        )
                    }

                    if (showCustomInput || isCustom) {
                        val rangeValid = if (hasDoc) {
                            PageRenderer.isValidPageRangeSpec(options.pageRangeSpec, totalPages)
                        } else {
                            PageRenderer.isValidPageRangeSpec(options.pageRangeSpec, 9999)
                        }
                        OutlinedTextField(
                            value = options.pageRangeSpec,
                            onValueChange = { onChange(options.copy(pageRangeSpec = it)) },
                            placeholder = { Text("e.g. 1-3, 5") },
                            singleLine = true,
                            isError = options.pageRangeSpec.isNotBlank() && !rangeValid,
                            supportingText = {
                                val msg = when {
                                    options.pageRangeSpec.isBlank() -> "Enter page numbers or ranges (e.g. 1-3, 5)"
                                    !rangeValid && hasDoc -> "Invalid range: enter 1..$totalPages"
                                    !rangeValid && !hasDoc -> "Invalid range format: e.g. 1-3, 5"
                                    hasDoc -> "Selected $selectedPageCount of $totalPages page(s)"
                                    else -> "Range set to: ${options.pageRangeSpec}"
                                }
                                Text(msg)
                            },
                            trailingIcon = {
                                if (options.pageRangeSpec.isNotBlank()) {
                                    TextButton(onClick = {
                                        onChange(options.copy(pageRangeSpec = ""))
                                        showCustomInput = false
                                    }) {
                                        Text("Reset", color = StudioPalette.AccentPressInk, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = StudioPalette.AccentPress,
                                unfocusedBorderColor = StudioPalette.Hairline,
                                errorBorderColor = StudioPalette.AlertVenetian,
                                focusedTextColor = StudioPalette.InkPrimary,
                                unfocusedTextColor = StudioPalette.InkPrimary
                            ),
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        )
                    }
                }

                // 1. Color Mode
                OptionStripLabel("Color")
                val colorChoices = if (printer?.capabilities?.colorSupported == false) {
                    listOf(ColorMode.MONOCHROME)
                } else {
                    ColorMode.entries
                }
                MobbinSegmentedControl(
                    items = colorChoices,
                    selectedItem = options.colorMode,
                    onSelect = { onChange(options.copy(colorMode = it)) },
                    labelProvider = { it.label }
                )

                // 2. Sides (Two-Sided / Duplex)
                OptionStripLabel("Sides")
                val duplexChoices = if (printer?.capabilities?.duplexSupported == false) {
                    listOf(DuplexMode.SIMPLEX)
                } else {
                    DuplexMode.entries
                }
                MobbinSegmentedControl(
                    items = duplexChoices,
                    selectedItem = options.duplexMode,
                    onSelect = { onChange(options.copy(duplexMode = it)) },
                    labelProvider = { it.label }
                )
                if (printer?.capabilities?.duplexSupported == false) {
                    Text(
                        text = "${printer.name} supports single-sided printing only (no auto-duplex hardware).",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioPalette.InkMuted
                    )
                } else if ((docInfo?.pageCount ?: 0) == 1) {
                    Text(
                        text = "Document has 1 page (two-sided printing applies to multi-page documents).",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioPalette.InkMuted
                    )
                }

                // 3. Layout
                OptionStripLabel("Layout")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PageLayoutMode.entries.forEach { mode ->
                        OptionChip(
                            label = mode.label,
                            selected = options.layoutMode == mode,
                            onClick = { onChange(options.copy(layoutMode = mode)) }
                        )
                    }
                }

                HorizontalDivider(color = StudioPalette.Hairline)

                // 4. More Options Collapsible Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                        .bouncyClickable(targetScale = 0.98f) { moreOptionsExpanded = !moreOptionsExpanded }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "More Options",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioPalette.InkPrimary
                            )
                            if (hasCustomMoreOptions) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = StudioPalette.AccentPressSoft
                                ) {
                                    Text(
                                        text = "Customized",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioPalette.AccentPressInk,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        val scalingSummary = when {
                            options.borderless -> "Borderless"
                            options.fitToPage -> "Safe Margins"
                            else -> "Fill Sheet"
                        }
                        Text(
                            text = "${options.paperSize.label} • ${options.mediaType.label} • $scalingSummary • ${options.quality.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (moreOptionsExpanded) "Hide" else "Show",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = StudioPalette.AccentPressInk
                        )
                        val rotationAngle by animateFloatAsState(
                            targetValue = if (moreOptionsExpanded) 180f else 0f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "more_options_chevron"
                        )
                        Box(modifier = Modifier.graphicsLayer { rotationZ = rotationAngle }) {
                            StudioIcons.Chevron(tint = StudioPalette.AccentPressInk, pointRight = false, size = 12.dp)
                        }
                    }
                }

                AnimatedVisibility(
                    visible = moreOptionsExpanded,
                    enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                            expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
                    exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                           shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Section 1: Paper & Tray
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StudioIcons.Document(tint = StudioPalette.AccentPressInk, size = 16.dp)
                                Text(
                                    text = "Paper & Tray",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StudioPalette.InkPrimary
                                )
                            }

                            // Paper Size
                            OptionStripLabel("Paper Size")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PaperSize.entries.forEach { size ->
                                    OptionChip(
                                        label = size.label,
                                        selected = options.paperSize == size,
                                        onClick = {
                                            if (size == PaperSize.CD_DVD) {
                                                onChange(
                                                    options.copy(
                                                        paperSize = size,
                                                        mediaType = MediaType.CD_DVD,
                                                        paperSource = PaperSource.CD_TRAY,
                                                        duplexMode = DuplexMode.SIMPLEX
                                                    )
                                                )
                                            } else if (options.paperSize == PaperSize.CD_DVD) {
                                                onChange(
                                                    options.copy(
                                                        paperSize = size,
                                                        mediaType = if (options.mediaType == MediaType.CD_DVD) MediaType.PLAIN else options.mediaType,
                                                        paperSource = if (options.paperSource == PaperSource.CD_TRAY) PaperSource.AUTO else options.paperSource
                                                    )
                                                )
                                            } else {
                                                onChange(options.copy(paperSize = size))
                                            }
                                        }
                                    )
                                }
                            }

                            // Paper Type
                            OptionStripLabel("Paper Type (Media)")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MediaType.entries.forEach { media ->
                                    OptionChip(
                                        label = media.label,
                                        selected = options.mediaType == media,
                                        onClick = {
                                            val nextQuality = if (media == MediaType.GLOSSY_PHOTO || media == MediaType.MATTE_PHOTO) {
                                                PrintQuality.HIGH
                                            } else {
                                                options.quality
                                            }
                                            onChange(
                                                options.copy(
                                                    mediaType = media,
                                                    quality = nextQuality,
                                                    paperSource = if (media == MediaType.CD_DVD) PaperSource.CD_TRAY else options.paperSource
                                                )
                                            )
                                        }
                                    )
                                }
                            }

                            // Paper Source
                            OptionStripLabel("Paper Source (Tray)")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PaperSource.entries.forEach { tray ->
                                    OptionChip(
                                        label = tray.label,
                                        selected = options.paperSource == tray,
                                        onClick = { onChange(options.copy(paperSource = tray)) }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = StudioPalette.Hairline.copy(alpha = 0.5f))

                        // Section 2: Orientation & Margins
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StudioIcons.Rotate(tint = StudioPalette.AccentPressInk, size = 16.dp)
                                Text(
                                    text = "Orientation & Margins",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StudioPalette.InkPrimary
                                )
                            }

                            OptionStripLabel("Orientation")
                            MobbinSegmentedControl(
                                items = PageOrientation.entries,
                                selectedItem = options.orientation,
                                onSelect = { onChange(options.copy(orientation = it)) },
                                labelProvider = { it.label }
                            )

                            OptionStripLabel("Margins & Scaling")
                            val currentScaling = when {
                                options.borderless -> ScalingMode.BORDERLESS
                                options.fitToPage -> ScalingMode.FIT
                                else -> ScalingMode.FILL
                            }
                            MobbinSegmentedControl(
                                items = ScalingMode.entries,
                                selectedItem = currentScaling,
                                onSelect = { mode ->
                                    when (mode) {
                                        ScalingMode.FIT -> onChange(options.copy(fitToPage = true, borderless = false))
                                        ScalingMode.FILL -> onChange(options.copy(fitToPage = false, borderless = false))
                                        ScalingMode.BORDERLESS -> onChange(options.copy(fitToPage = false, borderless = true))
                                    }
                                },
                                labelProvider = { it.label }
                            )

                            Text(
                                text = when {
                                    options.borderless -> "Borderless active: 0mm margins edge-to-edge across the entire sheet (ideal for photo paper)."
                                    options.fitToPage -> "Safe margins active: Fits inside printer's 3.5mm printable area to guarantee text and borders are never clipped."
                                    else -> "Fill sheet active: Stretches to fill page boundaries (outer 3mm margin may be cropped on standard paper)."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioPalette.InkMuted,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }

                        HorizontalDivider(color = StudioPalette.Hairline.copy(alpha = 0.5f))

                        // Section 3: Print Quality & Color Tuning
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    StudioIcons.Printer(tint = StudioPalette.AccentPressInk, size = 16.dp)
                                    Text(
                                        text = "Print Quality & Color Tuning",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = StudioPalette.InkPrimary
                                    )
                                }

                                if (hasAdjustments) {
                                    Surface(
                                        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                        color = StudioPalette.PaperCanvas,
                                        border = BorderStroke(1.dp, StudioPalette.Hairline),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                            .bouncyClickable(targetScale = 0.94f) {
                                                onChange(options.copy(brightness = 0, contrast = 0, saturation = 0))
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            StudioIcons.Reset(tint = StudioPalette.AccentPressInk, size = 10.dp)
                                            Text(
                                                text = "Reset Sliders",
                                                color = StudioPalette.AccentPressInk,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }

                            OptionStripLabel("Quality")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PrintQuality.entries.forEach { q ->
                                    OptionChip(
                                        label = q.label,
                                        selected = options.quality == q,
                                        onClick = { onChange(options.copy(quality = q)) }
                                    )
                                }
                                if (printer?.isUsb == true) {
                                    OptionChip(
                                        label = "Route: USB OTG",
                                        selected = true,
                                        onClick = { onChange(options.copy(preferredTransport = null)) }
                                    )
                                }
                            }

                            // Image Adjustments
                            OptionStripLabel("Image Adjustments")
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AdjustmentSliderRow(
                                    label = "Brightness",
                                    value = options.brightness,
                                    onValueChange = { onChange(options.copy(brightness = it)) }
                                )
                                AdjustmentSliderRow(
                                    label = "Contrast",
                                    value = options.contrast,
                                    onValueChange = { onChange(options.copy(contrast = it)) }
                                )
                                AdjustmentSliderRow(
                                    label = "Saturation",
                                    value = options.saturation,
                                    onValueChange = { onChange(options.copy(saturation = it)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun AdjustmentSliderRow(
        label: String,
        value: Int,
        onValueChange: (Int) -> Unit
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = StudioPalette.InkPrimary)
                Text(
                    text = formatSignedInt(value),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (value == 0) StudioPalette.InkMuted else StudioPalette.AccentPressInk
                )
            }
            Slider(
                value = value.toFloat(),
                onValueChange = { raw ->
                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(-50, 50)
                    onValueChange(snapped)
                },
                valueRange = -50f..50f,
                steps = 19,
                colors = SliderDefaults.colors(
                    thumbColor = StudioPalette.AccentPress,
                    activeTrackColor = StudioPalette.AccentPress,
                    inactiveTrackColor = StudioPalette.Hairline
                )
            )
        }
    }

    @Composable
    private fun OptionStripLabel(text: String) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = StudioPalette.InkMuted
        )
    }

    @Composable
    private fun StepperButton(
        description: String,
        enabled: Boolean,
        onClick: () -> Unit,
        icon: @Composable () -> Unit
    ) {
        Surface(
            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
            color = if (enabled) StudioPalette.PaperCanvas else StudioPalette.MatteWell,
            border = BorderStroke(1.dp, StudioPalette.Hairline),
            modifier = Modifier
                .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                .semantics { contentDescription = description }
                .bouncyClickable(enabled = enabled, targetScale = 0.92f, role = Role.Button, onClick = onClick)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 40.dp, height = 38.dp)
            ) {
                icon()
            }
        }
    }

    @Composable
    private fun OptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
        StudioChoiceChip(label = label, selected = selected, onClick = onClick)
    }

    @Composable
    private fun PressActionBar(
        printer: DiscoveredPrinter?,
        docInfo: PageRenderer.DocumentInfo?,
        jobState: JobState,
        isPrinting: Boolean,
        showPrimaryPrintButton: Boolean = true,
        onPrint: () -> Unit,
        onCancel: () -> Unit,
        onDismissStatus: () -> Unit
    ) {
        Surface(
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedVisibility(
                    visible = jobState != JobState.Idle,
                    enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                            expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
                    exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                           shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                ) {
                    JobProgressConsole(jobState = jobState, onDismiss = onDismissStatus)
                }

                if (isPrinting) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        border = BorderStroke(1.dp, StudioPalette.AlertVenetian),
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressDamp(0.96f)
                    ) {
                        Text("Cancel Print Job", color = StudioPalette.AlertVenetian)
                    }
                } else if (showPrimaryPrintButton) {
                    Button(
                        onClick = onPrint,
                        enabled = printer != null && docInfo != null,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioPalette.AccentPress,
                            disabledContainerColor = StudioPalette.Hairline,
                            disabledContentColor = StudioPalette.InkMuted
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .pressDamp(0.96f)
                    ) {
                        AnimatedContent(
                            targetState = when {
                                printer == null -> "Waiting for a Printer"
                                docInfo == null -> "Choose a File to Print"
                                else -> "Print with ${printer.name}"
                            },
                            transitionSpec = {
                                fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) togetherWith
                                fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                            },
                            label = "cta-label"
                        ) { text ->
                            Text(
                                text = text,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun JobProgressConsole(jobState: JobState, onDismiss: () -> Unit) {
        val activeStage = when (jobState) {
            JobState.Idle -> 0
            is JobState.Preparing -> 1
            is JobState.Sending -> 2
            is JobState.PrinterProcessing -> 3
            is JobState.Completed -> 4
            JobState.Cancelled, is JobState.Failed -> 0
        }
        val isError = jobState is JobState.Failed
        val isDone = jobState is JobState.Completed
        val boxBg = when {
            isError -> StudioPalette.AlertVenetianSoft
            isDone -> StudioPalette.ReadyPineSoft
            else -> StudioPalette.PaperCanvas
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(boxBg, RoundedCornerShape(StudioPalette.ControlRadius))
                .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeStage in 1..4) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProcessStepPill(stepNumber = 1, label = "Prepare", stepIndex = 1, activeStage = activeStage, modifier = Modifier.weight(1f))
                    ProcessStepPill(stepNumber = 2, label = "Send", stepIndex = 2, activeStage = activeStage, modifier = Modifier.weight(1f))
                    ProcessStepPill(stepNumber = 3, label = "Print", stepIndex = 3, activeStage = activeStage, modifier = Modifier.weight(1f))
                }
            }

            when (jobState) {
                JobState.Idle -> {}
                is JobState.Preparing -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = StudioPalette.AccentPress,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Step 1 of 3: Preparing & Connecting",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StudioPalette.AccentPressInk
                                )
                            }
                            Text(
                                text = "Preparing",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioPalette.InkMuted
                            )
                        }
                        Text(
                            text = jobState.detail.ifBlank { "Rendering document into print raster and verifying connection..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioPalette.InkPrimary
                        )
                        LinearProgressIndicator(
                            color = StudioPalette.AccentPress,
                            trackColor = StudioPalette.MatteWell,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.fillMaxWidth().height(7.dp)
                        )
                        Text(
                            text = "Converting PDF pages into printer bitmap data. Keep app open.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                    }
                }
                is JobState.Sending -> {
                    val safeProgress = if (jobState.progress.isNaN()) 0f else jobState.progress.coerceIn(0f, 1f)
                    val animatedProgress by animateFloatAsState(
                        targetValue = safeProgress,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
                        label = "sending-progress"
                    )
                    val pct = (animatedProgress * 100).toInt()
                    val sizeNote = when {
                        jobState.totalBytes > 0L -> "${formatBytes(jobState.bytesSent)} of ${formatBytes(jobState.totalBytes)}"
                        jobState.bytesSent > 0L -> formatBytes(jobState.bytesSent)
                        else -> "Streaming"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = StudioPalette.AccentPress,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Step 2 of 3: Sending to Printer",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StudioPalette.AccentPressInk
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = StudioPalette.AccentPressSoft,
                                border = BorderStroke(1.dp, StudioPalette.AccentPress.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = StudioPalette.AccentPressInk,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Page ${jobState.page} of ${jobState.totalPages} • ${jobState.transportLabel}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Medium,
                                color = StudioPalette.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = sizeNote,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = StudioPalette.InkMuted
                            )
                        }
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            color = StudioPalette.AccentPress,
                            trackColor = StudioPalette.MatteWell,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.fillMaxWidth().height(7.dp)
                        )
                        Text(
                            text = "Streaming raster data directly to printer buffer over Wi-Fi...",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                    }
                }
                is JobState.PrinterProcessing -> {
                    val safeJobProgress = jobState.progress?.let {
                        if (it.isNaN()) null else it.coerceIn(0f, 1f)
                    }
                    val animatedJobProgress by animateFloatAsState(
                        targetValue = safeJobProgress ?: 0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
                        label = "processing-progress"
                    )
                    val pct = if (safeJobProgress != null) (animatedJobProgress * 100).toInt() else null
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = StudioPalette.ReadyPine,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Step 3 of 3: Printer is Printing",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StudioPalette.ReadyPine
                                )
                            }
                            if (pct != null) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = StudioPalette.ReadyPineSoft,
                                    border = BorderStroke(1.dp, StudioPalette.ReadyPine.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = StudioPalette.ReadyPine,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            } else {
                                Text(
                                    text = "Hardware active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioPalette.InkMuted
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = jobState.detail.ifBlank { "Printer has received data and is feeding paper to print." },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = StudioPalette.InkPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (jobState.totalPages != null && jobState.totalPages > 0) {
                                val current = ((jobState.pagesCompleted ?: 0) + 1).coerceAtMost(jobState.totalPages)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Page $current of ${jobState.totalPages}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = StudioPalette.ReadyPine
                                )
                            }
                        }
                        if (safeJobProgress != null) {
                            LinearProgressIndicator(
                                progress = { animatedJobProgress },
                                color = StudioPalette.ReadyPine,
                                trackColor = StudioPalette.MatteWell,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.fillMaxWidth().height(7.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                color = StudioPalette.ReadyPine,
                                trackColor = StudioPalette.MatteWell,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.fillMaxWidth().height(7.dp)
                            )
                        }
                        Text(
                            text = "Data transfer complete. Collect pages from printer output tray.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                        if (jobState.printerWarnings.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = StudioPalette.AlertVenetianSoft,
                                border = BorderStroke(1.dp, StudioPalette.AlertVenetian.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Printer notice: ${jobState.printerWarnings.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioPalette.AlertVenetian,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                is JobState.Completed -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Print Job Completed Successfully",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = StudioPalette.ReadyPine,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Done",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = StudioPalette.ReadyPine,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                    .bouncyClickable(targetScale = 0.95f, onClick = onDismiss)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = jobState.message.ifBlank { "All pages have been transmitted and printed successfully." },
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioPalette.InkPrimary
                        )
                        LinearProgressIndicator(
                            progress = { 1f },
                            color = StudioPalette.ReadyPine,
                            trackColor = StudioPalette.MatteWell,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.fillMaxWidth().height(7.dp)
                        )
                        Text(
                            text = "Your printed document is ready at the printer.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.ReadyPine
                        )
                    }
                }
                JobState.Cancelled -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Print Job Cancelled",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = StudioPalette.InkMuted
                            )
                            Text(
                                text = "The job was cancelled before printing finished.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioPalette.InkMuted
                            )
                        }
                        Text(
                            text = "Dismiss",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = StudioPalette.InkMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                .bouncyClickable(targetScale = 0.95f, onClick = onDismiss)
                                .padding(start = 8.dp)
                        )
                    }
                }
                is JobState.Failed -> {
                    val errorInfo = remember(jobState) {
                        UserFacingErrorFormatter.fromJobState(jobState)
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = errorInfo.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = StudioPalette.AlertVenetian,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Dismiss",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = StudioPalette.AlertVenetian,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                    .bouncyClickable(targetScale = 0.95f, onClick = onDismiss)
                                    .padding(start = 8.dp, top = 2.dp, bottom = 2.dp)
                            )
                        }
                        Text(
                            text = errorInfo.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioPalette.InkPrimary
                        )
                        if (errorInfo.actionHint.isNotBlank()) {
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
                                        text = errorInfo.actionHint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioPalette.InkPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        if (!errorInfo.technicalDetail.isNullOrBlank() && errorInfo.technicalDetail != errorInfo.explanation) {
                            Text(
                                text = errorInfo.technicalDetail,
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
    }

    @Composable
    private fun ProcessStepPill(
        stepNumber: Int,
        label: String,
        stepIndex: Int,
        activeStage: Int,
        modifier: Modifier = Modifier
    ) {
        val isCompleted = activeStage > stepIndex
        val isActive = activeStage == stepIndex
        val bg = when {
            isCompleted -> StudioPalette.ReadyPineSoft
            isActive -> StudioPalette.AccentPressSoft
            else -> StudioPalette.MatteWell
        }
        val fg = when {
            isCompleted -> StudioPalette.ReadyPine
            isActive -> StudioPalette.AccentPressInk
            else -> StudioPalette.InkMuted
        }
        val border = if (isActive) {
            BorderStroke(1.dp, StudioPalette.AccentPress.copy(alpha = 0.5f))
        } else {
            null
        }
        val text = when {
            isCompleted -> "Done • $label"
            isActive -> "$stepNumber • $label"
            else -> "$stepNumber. $label"
        }
        Surface(
            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
            color = bg,
            border = border,
            modifier = modifier
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = if (isActive || isCompleted) FontWeight.SemiBold else FontWeight.Normal,
                    color = fg,
                    maxLines = 1
                )
            }
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    companion object {
        private val nextPickSeq = AtomicLong(1L)
        private const val KEY_PICK_URI = "openprint_pick_uri"
        private const val KEY_PICK_SEQ = "openprint_pick_seq"

        private val PrintOptionsSaver: Saver<PrintJobOptions, Any> = listSaver<PrintJobOptions, Any>(
            save = { o -> saveOptionsToList(o) },
            restore = { list -> restoreOptionsFromList(list) }
        )

        internal fun saveOptionsToList(o: PrintJobOptions): List<Any> = listOf(
            o.jobName,
            o.copies,
            o.paperSize.name,
            o.colorMode.name,
            o.duplexMode.name,
            o.quality.name,
            o.preferredTransport?.name ?: "",
            o.fitToPage,
            o.dpi,
            o.mediaType.name,
            o.paperSource.name,
            o.borderless,
            o.pageRangeSpec,
            o.orientation.name,
            o.layoutMode.name,
            o.rotationDegrees,
            o.brightness,
            o.contrast,
            o.saturation
        )

        internal fun restoreOptionsFromList(list: List<Any?>): PrintJobOptions {
            return PrintJobOptions(
                jobName = (list.getOrNull(0) as? String) ?: "OpenPrint Document",
                copies = (list.getOrNull(1) as? Int)?.coerceIn(1, 99) ?: 1,
                paperSize = (list.getOrNull(2) as? String)?.let {
                    runCatching { PaperSize.valueOf(it) }.getOrNull()
                } ?: PaperSize.A4,
                colorMode = (list.getOrNull(3) as? String)?.let {
                    runCatching { ColorMode.valueOf(it) }.getOrNull()
                } ?: ColorMode.COLOR,
                duplexMode = (list.getOrNull(4) as? String)?.let {
                    runCatching { DuplexMode.valueOf(it) }.getOrNull()
                } ?: DuplexMode.SIMPLEX,
                quality = (list.getOrNull(5) as? String)?.let {
                    runCatching { PrintQuality.valueOf(it) }.getOrNull()
                } ?: PrintQuality.NORMAL,
                preferredTransport = (list.getOrNull(6) as? String)?.takeIf { it.isNotEmpty() }?.let {
                    runCatching { PrinterTransport.valueOf(it) }.getOrNull()
                },
                fitToPage = (list.getOrNull(7) as? Boolean) ?: true,
                dpi = (list.getOrNull(8) as? Int) ?: 300,
                mediaType = (list.getOrNull(9) as? String)?.let {
                    runCatching { MediaType.valueOf(it) }.getOrNull()
                } ?: MediaType.PLAIN,
                paperSource = (list.getOrNull(10) as? String)?.let {
                    runCatching { PaperSource.valueOf(it) }.getOrNull()
                } ?: PaperSource.AUTO,
                borderless = (list.getOrNull(11) as? Boolean) ?: false,
                pageRangeSpec = (list.getOrNull(12) as? String) ?: "",
                orientation = (list.getOrNull(13) as? String)?.let {
                    runCatching { PageOrientation.valueOf(it) }.getOrNull()
                } ?: PageOrientation.AUTO,
                layoutMode = (list.getOrNull(14) as? String)?.let {
                    runCatching { PageLayoutMode.valueOf(it) }.getOrNull()
                } ?: PageLayoutMode.STANDARD,
                rotationDegrees = (((list.getOrNull(15) as? Int) ?: 0) % 360 + 360) % 360,
                brightness = ((list.getOrNull(16) as? Int) ?: 0).coerceIn(-50, 50),
                contrast = ((list.getOrNull(17) as? Int) ?: 0).coerceIn(-50, 50),
                saturation = ((list.getOrNull(18) as? Int) ?: 0).coerceIn(-50, 50)
            )
        }

        internal fun clampPageIndex(pageIndex: Int, pageCount: Int): Int {
            if (pageCount <= 0) return 0
            return pageIndex.coerceIn(0, pageCount - 1)
        }

        internal fun canFlipDuplexSheet(pageIndex: Int, pageCount: Int, isDuplex: Boolean): Boolean {
            if (!isDuplex || pageCount <= 1) return false
            return if (pageIndex % 2 == 0) pageIndex + 1 < pageCount else true
        }

        internal fun previewAspectRatio(paperSize: PaperSize, orientation: PageOrientation): Float {
            val effW = paperSize.effectiveWidth(300, orientation).toFloat()
            val effH = paperSize.effectiveHeight(300, orientation).toFloat().coerceAtLeast(1f)
            return (effW / effH).coerceIn(0.4f, 2.5f)
        }

        internal fun formatSignedInt(value: Int): String = if (value > 0) "+$value" else value.toString()

        internal fun clampOptionsToCapabilities(
            options: PrintJobOptions,
            caps: PrinterCapabilities?
        ): PrintJobOptions {
            if (caps == null) return options
            val color = if (!caps.colorSupported) ColorMode.MONOCHROME else options.colorMode
            val duplex = if (!caps.duplexSupported) DuplexMode.SIMPLEX else options.duplexMode
            val maxCopies = minOf(99, caps.maxCopies).coerceAtLeast(1)
            val copies = options.copies.coerceIn(1, maxCopies)
            return options.copy(colorMode = color, duplexMode = duplex, copies = copies)
        }

        internal fun fallbackNameFromSegment(lastPathSegment: String?): String {
            return lastPathSegment
                ?.substringAfterLast('/')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "Selected Document"
        }

        internal fun sanitizeDisplayFileName(raw: String?): String? {
            val cleaned = raw
                ?.trim()
                ?.replace(Regex("\\s+"), "_")
                ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
                ?.take(60)
            return cleaned?.takeIf { it.isNotBlank() }
        }
    }
}
