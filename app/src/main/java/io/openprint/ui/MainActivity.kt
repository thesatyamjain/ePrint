package io.openprint.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.IntentCompat
import io.openprint.engine.PrintCoordinator
import io.openprint.engine.discovery.MdnsDiscovery
import io.openprint.engine.discovery.PrinterDiscoveryCoordinator
import io.openprint.engine.discovery.PrinterStore
import io.openprint.engine.ipp.IppClient
import io.openprint.engine.scan.DocumentScanProcessor
import io.openprint.engine.scan.EsclCapabilities
import io.openprint.engine.scan.EsclScannerClient
import io.openprint.engine.scan.EsclScannerEndpoint
import io.openprint.engine.update.OtaUpdateManager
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
import io.openprint.ui.theme.StudioBadgeTone
import io.openprint.ui.theme.StudioCard
import io.openprint.ui.theme.StudioChoiceChip
import io.openprint.ui.theme.StudioEmptyState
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
import io.openprint.ui.theme.enableStudioEdgeToEdge
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.detectZoomPanGestures
import io.openprint.ui.theme.dialogEntrance
import io.openprint.ui.theme.isReducedMotion
import io.openprint.ui.theme.isReducedMotionEnabled
import io.openprint.ui.theme.pressDamp
import io.openprint.ui.theme.studioTouchTarget
import io.openprint.ui.theme.tabular
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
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

    @Composable
    private fun StudioWorkspace(
        activePick: PickRequest?,
        resumeTrigger: Int,
        onPickUri: (Uri) -> Unit,
        onResetPick: () -> Unit
    ) {
        val scope = rememberCoroutineScope()

        var showToolsSheet by remember { mutableStateOf(false) }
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
        var printQueue by remember { mutableStateOf<List<QueuedPrintJob>>(emptyList()) }
        var activeQueueJobId by remember { mutableStateOf<Long?>(null) }
        var showQueueDialog by rememberSaveable { mutableStateOf(false) }
        var maintenanceRunning by remember { mutableStateOf<MaintenanceAction?>(null) }
        var maintenanceResult by remember { mutableStateOf<MaintenanceResult?>(null) }
        var confirmMaintenanceAction by remember { mutableStateOf<MaintenanceAction?>(null) }
        var availableOtaUpdate by remember { mutableStateOf<OtaUpdateManager.OtaRelease?>(null) }

        LaunchedEffect(Unit) {
            OtaUpdateManager.pruneCachedApks(this@MainActivity)
            if (OtaUpdateManager.shouldRunAutoCheck(this@MainActivity)) {
                OtaUpdateManager.checkForUpdate().onSuccess { check ->
                    OtaUpdateManager.markCheckedNow(this@MainActivity)
                    if (check is OtaUpdateManager.OtaCheckResult.UpdateAvailable &&
                        check.release.tagName != OtaUpdateManager.getSkippedTag(this@MainActivity)
                    ) {
                        availableOtaUpdate = check.release
                    }
                }
            }
        }

        val isPrinting = jobState is JobState.Preparing ||
            jobState is JobState.Sending ||
            jobState is JobState.PrinterProcessing
        val queuedCount = remember(printQueue) {
            printQueue.count { it.status == QueuedJobStatus.QUEUED }
        }
        val pendingQueueCount = remember(printQueue) {
            countPendingQueueJobs(printQueue)
        }
        val activeQueueJob = remember(printQueue, activeQueueJobId) {
            printQueue.firstOrNull { it.id == activeQueueJobId }
        }

        fun updateQueueJob(jobId: Long, transform: (QueuedPrintJob) -> QueuedPrintJob) {
            printQueue = printQueue.map { if (it.id == jobId) transform(it) else it }
        }

        fun enqueueDocumentJob(
            target: DiscoveredPrinter,
            info: PageRenderer.DocumentInfo,
            jobOptions: PrintJobOptions,
            backBitmap: Bitmap?
        ) {
            val selectedCount = PageRenderer.parsePageRange(jobOptions.pageRangeSpec, info.pageCount).size
            val outCount = PageRenderer.computeOutputPageCount(selectedCount, jobOptions.layoutMode)
            val summary = buildString {
                append("$outCount p")
                if (jobOptions.copies > 1) append(" × ${jobOptions.copies}")
                append(" · ${jobOptions.paperSize.name}")
            }
            val newJob = QueuedPrintJob(
                id = nextQueueJobSeq.getAndIncrement(),
                title = jobOptions.jobName.ifBlank { info.displayName },
                printer = target,
                docInfo = info,
                bitmaps = emptyList(),
                options = jobOptions,
                secondaryIdBackBitmap = backBitmap,
                status = QueuedJobStatus.QUEUED,
                jobState = JobState.Idle,
                pageSummary = summary
            )
            printQueue = printQueue + newJob
        }

        fun enqueueBitmapJob(target: DiscoveredPrinter, bitmaps: List<Bitmap>) {
            if (bitmaps.isEmpty()) return
            val clampedOptions = clampOptionsToCapabilities(options, target.capabilities).copy(
                jobName = "OpenPrint Scan (${bitmaps.size}p)"
            )
            val newJob = QueuedPrintJob(
                id = nextQueueJobSeq.getAndIncrement(),
                title = clampedOptions.jobName,
                printer = target,
                docInfo = null,
                bitmaps = bitmaps,
                options = clampedOptions,
                secondaryIdBackBitmap = null,
                status = QueuedJobStatus.QUEUED,
                jobState = JobState.Idle,
                pageSummary = "${bitmaps.size} p · ${clampedOptions.paperSize.name}"
            )
            printQueue = printQueue + newJob
        }

        fun retryQueueJob(item: QueuedPrintJob) {
            val retried = item.copy(
                id = nextQueueJobSeq.getAndIncrement(),
                status = QueuedJobStatus.QUEUED,
                jobState = JobState.Idle
            )
            printQueue = printQueue + retried
        }

        fun cancelActiveJob() {
            val processingJobId = (jobState as? JobState.PrinterProcessing)?.jobId
            val target = activeQueueJob?.printer ?: printers.firstOrNull { it.id == selectedPrinterId }
            val currentId = activeQueueJobId
            activeQueueJobId = null
            activePrintJob?.cancel()
            activePrintJob = null
            jobState = JobState.Cancelled
            if (currentId != null) {
                updateQueueJob(currentId) {
                    it.copy(status = QueuedJobStatus.CANCELLED, jobState = JobState.Cancelled)
                }
            }
            if (processingJobId != null && target != null) {
                scope.launch(Dispatchers.IO) {
                    runCatching { IppClient.cancelJob(target, processingJobId) }
                }
            }
        }

        // Sequential print queue runner: starts the next QUEUED job whenever nothing is active
        LaunchedEffect(printQueue, activeQueueJobId) {
            if (activeQueueJobId != null) return@LaunchedEffect
            val next = printQueue.firstOrNull { it.status == QueuedJobStatus.QUEUED } ?: return@LaunchedEffect
            activeQueueJobId = next.id
            val initialState = JobState.Preparing("Preparing ${next.title}...")
            jobState = initialState
            updateQueueJob(next.id) {
                it.copy(status = QueuedJobStatus.PRINTING, jobState = initialState)
            }
            activePrintJob = scope.launch {
                var terminalState: JobState? = null
                val onStateCallback: (JobState) -> Unit = { state ->
                    runOnUiThread {
                        if (activeQueueJobId == next.id) {
                            if (state is JobState.Completed || state is JobState.Failed || state == JobState.Cancelled) {
                                terminalState = state
                            }
                            jobState = state
                            val nextStatus = when (state) {
                                is JobState.Completed -> QueuedJobStatus.COMPLETED
                                is JobState.Failed -> QueuedJobStatus.FAILED
                                JobState.Cancelled -> QueuedJobStatus.CANCELLED
                                else -> QueuedJobStatus.PRINTING
                            }
                            updateQueueJob(next.id) {
                                it.copy(status = nextStatus, jobState = state)
                            }
                        }
                    }
                }
                try {
                    if (next.docInfo != null) {
                        PrintCoordinator.printDocumentInfo(
                            context = this@MainActivity,
                            printer = next.printer,
                            docInfo = next.docInfo,
                            options = next.options,
                            secondaryIdBackBitmap = next.secondaryIdBackBitmap,
                            onState = onStateCallback
                        )
                    } else {
                        PrintCoordinator.printBitmaps(
                            context = this@MainActivity,
                            printer = next.printer,
                            bitmaps = next.bitmaps,
                            options = next.options,
                            onState = onStateCallback
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Throwable) {
                    val failed = UserFacingErrorFormatter.toFailedJobState(err, "Print failed")
                    terminalState = failed
                    withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) {
                        if (activeQueueJobId == next.id) {
                            jobState = failed
                            updateQueueJob(next.id) {
                                it.copy(status = QueuedJobStatus.FAILED, jobState = failed)
                            }
                        }
                    }
                } finally {
                    withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) {
                        if (activeQueueJobId == next.id) {
                            val existing = printQueue.firstOrNull { it.id == next.id }
                            if (terminalState == null && existing != null && existing.status == QueuedJobStatus.PRINTING) {
                                jobState = JobState.Cancelled
                                updateQueueJob(next.id) {
                                    it.copy(status = QueuedJobStatus.CANCELLED, jobState = JobState.Cancelled)
                                }
                            }
                            activeQueueJobId = null
                        }
                        activePrintJob = null
                    }
                }
            }
        }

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

        val latestPick by rememberUpdatedState(activePick)

        // Load and stage picked or shared URI directly on IO, updating stage state deterministically.
        LaunchedEffect(activePick?.seq) {
            val pick = activePick
            if (pick == null) {
                docLoading = false
                return@LaunchedEffect
            }
            if (pick.seq == lastLoadedPickSeq && docInfo != null) {
                docLoading = false
                return@LaunchedEffect
            }

            fun cleanupUnusedStaged(candidate: File?, keep: File? = null) {
                if (candidate != null && candidate != keep &&
                    printQueue.none {
                        (it.status == QueuedJobStatus.QUEUED || it.status == QueuedJobStatus.PRINTING) &&
                            it.docInfo?.stagedFile == candidate
                    }
                ) {
                    PageRenderer.cleanupStagedFile(candidate)
                }
            }

            val isNewPick = pick.seq != lastLoadedPickSeq
            docLoading = true
            docError = null
            if (isNewPick) {
                previewPageIndex = 0
                secondaryIdBackBitmap = null
                if (!isPrinting) jobState = JobState.Idle
                lastLoadedPickSeq = pick.seq
            }

            try {
                val inspected = withTimeoutOrNull(12_000L) {
                    withContext(Dispatchers.IO) {
                        val name = resolveDisplayName(pick.uri)
                        PageRenderer.inspectDocument(this@MainActivity, pick.uri, name)
                    }
                }
                if (latestPick?.seq != pick.seq) return@LaunchedEffect

                if (inspected == null) {
                    cleanupUnusedStaged(docInfo?.stagedFile)
                    docInfo = null
                    docError = "Timed out opening file. Please try again or pick a local copy."
                } else {
                    inspected.onSuccess { info ->
                        cleanupUnusedStaged(docInfo?.stagedFile, keep = info.stagedFile)
                        docInfo = info
                        if (isNewPick || options.jobName.isBlank()) {
                            options = options.copy(jobName = info.displayName)
                        }
                        val selectedCount = PageRenderer.parsePageRange(options.pageRangeSpec, info.pageCount).size
                        val outCount = PageRenderer.computeOutputPageCount(selectedCount, options.layoutMode)
                        previewPageIndex = clampPageIndex(previewPageIndex, outCount)
                    }.onFailure { err ->
                        cleanupUnusedStaged(docInfo?.stagedFile)
                        docInfo = null
                        docError = err.message ?: "Could not open the selected file."
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (latestPick?.seq == pick.seq) {
                    cleanupUnusedStaged(docInfo?.stagedFile)
                    docInfo = null
                    docError = t.message ?: "Could not open the selected file."
                }
            } finally {
                if (latestPick == null || latestPick?.seq == pick.seq) {
                    docLoading = false
                }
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

        var isSheetCollapsed by rememberSaveable { mutableStateOf(false) }

        val c = StudioPalette.current
        Scaffold(
            containerColor = c.paperCanvas,
            topBar = {
                AnimatedVisibility(
                    visible = !isSheetCollapsed,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
                ) {
                    StudioTopBar(
                        pendingQueueCount = pendingQueueCount,
                        totalQueueCount = printQueue.size,
                        onOpenQueue = { showQueueDialog = true },
                        onOpenTools = { showToolsSheet = true },
                        onOpenSettings = {
                            startActivity(Intent(this@MainActivity, PrintSettingsActivity::class.java))
                        }
                    )
                }
            },
            bottomBar = {
                if (jobState != JobState.Idle) {
                    PressActionBar(
                        printer = selectedPrinter,
                        docInfo = docInfo,
                        jobState = jobState,
                        isPrinting = isPrinting,
                        queuedCount = queuedCount,
                        hasQueueHistory = printQueue.isNotEmpty(),
                        activeJobTitle = activeQueueJob?.title,
                        showPrimaryPrintButton = false,
                        applyNavPadding = true,
                        onPrint = {
                            val target = selectedPrinter ?: return@PressActionBar
                            val info = docInfo ?: return@PressActionBar
                            val clampedOptions = clampOptionsToCapabilities(options, target.capabilities)
                            options = clampedOptions
                            enqueueDocumentJob(target, info, clampedOptions, secondaryIdBackBitmap)
                        },
                        onCancel = { cancelActiveJob() },
                        onRetry = {
                            val jobToRetry = activeQueueJob ?: printQueue.lastOrNull {
                                it.status == QueuedJobStatus.FAILED || it.status == QueuedJobStatus.CANCELLED
                            }
                            if (jobToRetry != null) {
                                retryQueueJob(jobToRetry)
                            }
                        },
                        onOpenQueue = { showQueueDialog = true },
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
                    .then(if (jobState == JobState.Idle) Modifier.navigationBarsPadding() else Modifier)
                    .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
            ) {

                val pendingAction = confirmMaintenanceAction
                if (pendingAction != null && selectedPrinter != null) {
                    val target = selectedPrinter
                    val isPowerClean = pendingAction == MaintenanceAction.POWER_CLEAN
                    AlertDialog(
                        onDismissRequest = { confirmMaintenanceAction = null },
                        containerColor = c.sheetSurface,
                        titleContentColor = c.inkPrimary,
                        textContentColor = c.inkMuted,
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
                                    containerColor = c.accentPress,
                                    contentColor = if (c.isDark) c.paperCanvas else c.sheetSurface
                                )
                            ) {
                                Text(if (isPowerClean) "Run Flush" else "Clean Head")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmMaintenanceAction = null }) {
                                Text("Cancel", color = c.inkPrimary)
                            }
                        }
                    )
                }

                var showFullOptions by rememberSaveable { mutableStateOf(false) }

                BackHandler(enabled = docLoading || showPrinterSheet || showFullOptions || isSheetCollapsed) {
                    when {
                        docLoading -> {
                            docLoading = false
                            docError = null
                            lastLoadedPickSeq = null
                            onResetPick()
                        }
                        showPrinterSheet -> showPrinterSheet = false
                        showFullOptions -> showFullOptions = false
                        isSheetCollapsed -> isSheetCollapsed = false
                    }
                }

                LaunchedEffect(docInfo == null) {
                    if (docInfo == null) {
                        isSheetCollapsed = false
                    }
                }

                PrintStageAndSheet(
                            printers = printers,
                            selectedPrinter = selectedPrinter,
                            isScanning = isScanning,
                            printerListExpanded = showPrinterSheet,
                            docInfo = docInfo,
                            docLoading = docLoading,
                            docError = docError,
                            pageIndex = previewPageIndex,
                            outputPageCount = outputPageCount,
                            selectedPageCount = selectedPageIndices.size,
                            selectedPageIndices = selectedPageIndices,
                            secondaryIdBackBitmap = secondaryIdBackBitmap,
                            options = options,
                            showFullOptions = showFullOptions,
                            isSheetCollapsed = isSheetCollapsed,
                            isPrinting = isPrinting,
                            jobState = jobState,
                            scanPages = scanPages,
                            modifier = Modifier.weight(1f),
                            onOptionsChange = { options = it },
                            onPrint = {
                                val target = selectedPrinter ?: return@PrintStageAndSheet
                                val info = docInfo ?: return@PrintStageAndSheet
                                val clampedOptions = clampOptionsToCapabilities(options, target.capabilities)
                                options = clampedOptions
                                enqueueDocumentJob(target, info, clampedOptions, secondaryIdBackBitmap)
                            },
                            onTogglePrinterList = { showPrinterSheet = !showPrinterSheet },
                            onSelectPrinter = { printer ->
                                selectedPrinterId = printer.id
                                selectedPrinterHost = printer.host
                                showPrinterSheet = false
                            },
                            onAddManualPrinter = {
                                startActivity(Intent(this@MainActivity, AddPrintersActivity::class.java))
                            },
                            onRefreshPrinters = { scanSeed++ },
                            onScanPagesChange = { scanPages = it },
                            onOpenScannedUri = { uri -> onPickUri(uri) },
                            onToggleDuplex = { enabled ->
                                options = options.copy(
                                    duplexMode = if (enabled) DuplexMode.LONG_EDGE else DuplexMode.SIMPLEX
                                )
                            },
                            onPickAnyFile = { pickAnyFileLauncher.launch("*/*") },
                            onPickPhoto = { pickPhotoLauncher.launch("image/*") },
                            onOpenWebDialog = { showWebDialog = true },
                            onToggleFullOptions = {
                                showFullOptions = !showFullOptions
                                if (showFullOptions) isSheetCollapsed = false
                            },
                            onToggleSheetCollapsed = {
                                isSheetCollapsed = !isSheetCollapsed
                                if (isSheetCollapsed) showFullOptions = false
                            },
                            onExpandSheet = {
                                if (isSheetCollapsed) {
                                    isSheetCollapsed = false
                                } else if (docInfo != null && !showFullOptions) {
                                    showFullOptions = true
                                }
                            },
                            onCollapseSheet = {
                                if (showFullOptions) {
                                    showFullOptions = false
                                } else if (!isSheetCollapsed) {
                                    isSheetCollapsed = true
                                }
                            },
                            onRotate = {
                                val nextRot = (options.rotationDegrees + 90) % 360
                                options = options.copy(rotationDegrees = nextRot)
                            },
                            onClearDocument = {
                                val oldStaged = docInfo?.stagedFile
                                if (oldStaged != null && printQueue.none {
                                        (it.status == QueuedJobStatus.QUEUED || it.status == QueuedJobStatus.PRINTING) &&
                                            it.docInfo?.stagedFile == oldStaged
                                    }
                                ) {
                                    PageRenderer.cleanupStagedFile(oldStaged)
                                }
                                docInfo = null
                                docLoading = false
                                docError = null
                                previewPageIndex = 0
                                secondaryIdBackBitmap = null
                                lastLoadedPickSeq = null
                                onResetPick()
                            },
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
                            }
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
            }
            if (showToolsSheet) {
                Dialog(
                    onDismissRequest = { showToolsSheet = false },
                    properties = DialogProperties(
                        usePlatformDefaultWidth = false,
                        decorFitsSystemWindows = false
                    )
                ) {
                    Surface(
                        color = c.paperCanvas,
                        modifier = Modifier
                            .fillMaxSize()
                            .dialogEntrance(initialScale = 0.98f, durationMillis = 220)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Tools & Wi-Fi",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.inkPrimary
                                )
                                StudioIconButton(
                                    onClick = { showToolsSheet = false },
                                    contentDescription = "Close Tools & Wi-Fi"
                                ) {
                                    StudioIcons.Close(tint = c.inkPrimary, size = 18.dp)
                                }
                            }
                            HorizontalDivider(color = c.hairline)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                            ) {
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
                                        showToolsSheet = false
                                        startActivity(Intent(this@MainActivity, AddPrintersActivity::class.java))
                                    },
                                    onRunMaintenance = ::handleMaintenanceRequest,
                                    onDismissMaintenance = { maintenanceResult = null }
                                )
                            }
                        }
                    }
                }
            }

            if (showQueueDialog) {
                PrintQueueDialog(
                    queue = printQueue,
                    onCancelActive = { cancelActiveJob() },
                    onMoveUp = { jobId ->
                        val idx = printQueue.indexOfFirst { it.id == jobId }
                        if (idx > 0 && printQueue[idx].status == QueuedJobStatus.QUEUED &&
                            printQueue[idx - 1].status == QueuedJobStatus.QUEUED
                        ) {
                            val mutable = printQueue.toMutableList()
                            val item = mutable.removeAt(idx)
                            mutable.add(idx - 1, item)
                            printQueue = mutable
                        }
                    },
                    onRemove = { jobId ->
                        printQueue = printQueue.filterNot { it.id == jobId && it.status != QueuedJobStatus.PRINTING }
                    },
                    onRetry = { item -> retryQueueJob(item) },
                    onClearFinished = {
                        printQueue = printQueue.filter {
                            it.status == QueuedJobStatus.QUEUED || it.status == QueuedJobStatus.PRINTING
                        }
                    },
                    onDismiss = { showQueueDialog = false }
                )
            }

            availableOtaUpdate?.let { release ->
                OtaUpdateDialog(
                    release = release,
                    showSkipAction = true,
                    onDismiss = { availableOtaUpdate = null },
                    onSkipVersion = {
                        OtaUpdateManager.setSkippedTag(this@MainActivity, release.tagName)
                        availableOtaUpdate = null
                    }
                )
            }
        }
    }

    @Composable
    private fun StudioTopBar(
        pendingQueueCount: Int,
        totalQueueCount: Int,
        onOpenQueue: () -> Unit,
        onOpenTools: () -> Unit,
        onOpenSettings: () -> Unit
    ) {
        val c = StudioPalette.current
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.sm)
        ) {
            // Left floating circular pill: Tools & Wi-Fi
            Surface(
                shape = CircleShape,
                color = c.sheetSurface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, c.hairline),
                shadowElevation = if (c.isDark) 0.dp else 2.dp,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(44.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "Tools & Wi-Fi" }
                    .bouncyClickable(targetScale = 0.92f, role = Role.Button, onClick = onOpenTools)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    StudioIcons.Wifi(tint = c.inkPrimary, size = 18.dp)
                }
            }

            // Centered bold brand title
            Text(
                text = "OpenPrint",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = c.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 96.dp)
            )

            // Right floating circular pills: Job Queue Manager + Settings
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Job Queue Manager circular pill (always visible for direct access)
                Box {
                    Surface(
                        shape = CircleShape,
                        color = c.sheetSurface.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, c.hairline),
                        shadowElevation = if (c.isDark) 0.dp else 2.dp,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .semantics { contentDescription = "Job Queue Manager" }
                            .bouncyClickable(targetScale = 0.92f, role = Role.Button, onClick = onOpenQueue)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            StudioIcons.Queue(
                                tint = if (pendingQueueCount > 0) c.accentPressInk else c.inkPrimary,
                                size = 18.dp
                            )
                        }
                    }
                    if (totalQueueCount > 0) {
                        val badgeCount = if (pendingQueueCount > 0) pendingQueueCount else totalQueueCount
                        Surface(
                            shape = CircleShape,
                            color = if (pendingQueueCount > 0) c.accentPress else c.inkMuted,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 2.dp, y = (-2).dp)
                        ) {
                            Text(
                                text = badgeCount.toString(),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                fontWeight = FontWeight.SemiBold,
                                color = if (c.isDark) c.paperCanvas else c.sheetSurface,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = c.sheetSurface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, c.hairline),
                    shadowElevation = if (c.isDark) 0.dp else 2.dp,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = "Print settings" }
                        .bouncyClickable(targetScale = 0.92f, role = Role.Button, onClick = onOpenSettings)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        StudioIcons.Sliders(tint = c.inkPrimary, size = 18.dp)
                    }
                }
            }
        }
    }

    @Composable
    private fun PrintStageAndSheet(
        printers: List<DiscoveredPrinter>,
        selectedPrinter: DiscoveredPrinter?,
        isScanning: Boolean,
        printerListExpanded: Boolean,
        docInfo: PageRenderer.DocumentInfo?,
        docLoading: Boolean,
        docError: String?,
        pageIndex: Int,
        outputPageCount: Int,
        selectedPageCount: Int,
        selectedPageIndices: List<Int>,
        secondaryIdBackBitmap: Bitmap?,
        options: PrintJobOptions,
        showFullOptions: Boolean,
        isSheetCollapsed: Boolean,
        isPrinting: Boolean,
        jobState: JobState,
        scanPages: List<CapturedScanPage>,
        modifier: Modifier = Modifier,
        onOptionsChange: (PrintJobOptions) -> Unit,
        onPrint: () -> Unit,
        onTogglePrinterList: () -> Unit,
        onSelectPrinter: (DiscoveredPrinter) -> Unit,
        onAddManualPrinter: () -> Unit,
        onRefreshPrinters: () -> Unit,
        onScanPagesChange: (List<CapturedScanPage>) -> Unit,
        onOpenScannedUri: (Uri) -> Unit,
        onToggleDuplex: (Boolean) -> Unit,
        onPickAnyFile: () -> Unit,
        onPickPhoto: () -> Unit,
        onOpenWebDialog: () -> Unit,
        onToggleFullOptions: () -> Unit,
        onToggleSheetCollapsed: () -> Unit,
        onExpandSheet: () -> Unit,
        onCollapseSheet: () -> Unit,
        onRotate: () -> Unit,
        onClearDocument: () -> Unit,
        onPrevPage: () -> Unit,
        onNextPage: () -> Unit,
        onFlipSide: () -> Unit
    ) {
        val c = StudioPalette.current
        val isReduced = isReducedMotion()
        val haptic = LocalHapticFeedback.current
        val scanAccent = c.scanAccent
        val scanAccentSoft = c.scanAccentSoft
        val scanAccentInk = c.scanAccentInk
        // Print/Scan dynamic stage & sheet state
        val context = LocalContext.current
        val scope = rememberCoroutineScope()

        var isScannerMode by rememberSaveable { mutableStateOf(false) }
        var scanDiscoverySeed by remember { mutableIntStateOf(0) }
        var discoveredScanners by remember { mutableStateOf<List<EsclScannerEndpoint>>(emptyList()) }
        var manualScanners by remember { mutableStateOf<List<EsclScannerEndpoint>>(emptyList()) }
        var isDiscoveringScanners by remember { mutableStateOf(false) }
        var selectedScannerId by rememberSaveable { mutableStateOf<String?>(PrinterStore.getLastSelectedScannerId(context)) }
        var scannerCaps by remember { mutableStateOf<EsclCapabilities?>(null) }
        var selectedDpi by rememberSaveable { mutableIntStateOf(PrinterStore.getLastScanDpi(context)) }
        var selectedScanColorMode by rememberSaveable { mutableStateOf(PrinterStore.getLastScanColorMode(context)) }
        var selectedScanSource by rememberSaveable { mutableStateOf(PrinterStore.getLastScanSource(context)) }
        var isScanningPage by remember { mutableStateOf(false) }
        var scanPhaseText by remember { mutableStateOf("Connecting to scanner...") }
        var scanStatusMessage by remember { mutableStateOf<String?>(null) }
        var scanStatusIsError by remember { mutableStateOf(false) }
        var showManualScannerForm by rememberSaveable { mutableStateOf(false) }
        var manualScannerHost by rememberSaveable { mutableStateOf("") }
        var manualScannerPort by rememberSaveable { mutableStateOf("80") }
        var manualScannerError by remember { mutableStateOf<String?>(null) }

        val allScanners = remember(discoveredScanners, manualScanners) {
            ScanCaptureHelpers.mergeScannerEndpoints(discoveredScanners, manualScanners)
        }
        val selectedScanner = remember(allScanners, selectedScannerId) {
            allScanners.firstOrNull { it.id == selectedScannerId } ?: allScanners.firstOrNull()
        }

        LaunchedEffect(isScannerMode, scanDiscoverySeed) {
            if (!isScannerMode) return@LaunchedEffect
            isDiscoveringScanners = true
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
                    isDiscoveringScanners = false
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                isDiscoveringScanners = false
            }
        }

        LaunchedEffect(isScannerMode, selectedScanner?.id) {
            if (!isScannerMode) return@LaunchedEffect
            val target = selectedScanner ?: run {
                scannerCaps = null
                return@LaunchedEffect
            }
            EsclScannerClient.getCapabilities(target).onSuccess { caps ->
                scannerCaps = caps
                val dpis = ScanCaptureHelpers.resolveDpiOptions(caps)
                if (selectedDpi !in dpis) selectedDpi = dpis.firstOrNull { it == 300 } ?: dpis.first()
                val colors = ScanCaptureHelpers.resolveColorOptions(caps)
                if (colors.none { it.equals(selectedScanColorMode, ignoreCase = true) }) {
                    selectedScanColorMode = colors.first()
                }
                val sources = ScanCaptureHelpers.resolveSourceOptions(caps)
                if (sources.none { it.equals(selectedScanSource, ignoreCase = true) }) {
                    selectedScanSource = sources.first()
                }
            }
        }

        val importScanImageLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            decodeSampledBitmapFromBytes(stream.readBytes(), maxEdgePx = 2200)
                        }
                    }.getOrNull()
                }
                if (bmp != null) {
                    val nextNum = scanPages.size + 1
                    val page = CapturedScanPage(
                        id = ScanCaptureHelpers.nextId(),
                        label = "Imported Page $nextNum",
                        sourceBitmap = bmp,
                        processedBitmap = bmp
                    )
                    onScanPagesChange(scanPages + page)
                    scanStatusMessage = "Added Imported Page $nextNum"
                    scanStatusIsError = false
                } else {
                    scanStatusMessage = "Could not decode selected image"
                    scanStatusIsError = true
                }
            }
        }

        var pendingScanImageIsPng by remember { mutableStateOf(false) }
        fun shareScanPages(format: String) {
            if (scanPages.isEmpty()) return
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val shareDir = File(context.cacheDir, "scan_share").apply {
                            mkdirs()
                            listFiles()?.forEach { it.delete() }
                        }
                        val stamp = System.currentTimeMillis()
                        val authority = "${context.packageName}.fileprovider"
                        if (format == "PDF") {
                            val pdfFile = File(shareDir, "Scan_${stamp}.pdf")
                            DocumentScanProcessor.saveBitmapsAsPdf(
                                context = context,
                                bitmaps = scanPages.map { it.processedBitmap },
                                outFile = pdfFile
                            )
                            val uri = FileProvider.getUriForFile(context, authority, pdfFile)
                            Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        } else {
                            val isPng = format == "PNG"
                            val ext = if (isPng) "png" else "jpg"
                            val mime = if (isPng) "image/png" else "image/jpeg"
                            val compressFormat = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                            val quality = if (isPng) 100 else 92
                            val uris = scanPages.mapIndexed { idx, page ->
                                val imgFile = File(shareDir, "Scan_${stamp}_${idx + 1}.$ext")
                                imgFile.outputStream().use { stream ->
                                    if (!page.processedBitmap.compress(compressFormat, quality, stream)) {
                                        error("Failed to encode $format image ${idx + 1}")
                                    }
                                    stream.flush()
                                }
                                FileProvider.getUriForFile(context, authority, imgFile)
                            }
                            if (uris.size == 1) {
                                Intent(Intent.ACTION_SEND).apply {
                                    type = mime
                                    putExtra(Intent.EXTRA_STREAM, uris.first())
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            } else {
                                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                    type = mime
                                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            }
                        }
                    }
                }
                result.onSuccess { shareIntent ->
                    context.startActivity(Intent.createChooser(shareIntent, "Share Scan"))
                }.onFailure { err ->
                    scanStatusMessage = err.message ?: "Share failed"
                    scanStatusIsError = true
                }
            }
        }
        fun exportSingleScanImage(destUri: Uri?, isPng: Boolean) {
            if (destUri == null || scanPages.isEmpty()) return
            val bitmap = scanPages.first().processedBitmap
            val label = if (isPng) "PNG" else "JPEG"
            val compressFormat = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val quality = if (isPng) 100 else 92
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val outStream = context.contentResolver.openOutputStream(destUri)
                            ?: error("Could not open destination $label file")
                        outStream.use { dst ->
                            if (!bitmap.compress(compressFormat, quality, dst)) {
                                error("Failed to encode $label image")
                            }
                            dst.flush()
                        }
                    }
                }
                result.onSuccess {
                    scanStatusMessage = "Exported page as $label"
                    scanStatusIsError = false
                }.onFailure { err ->
                    scanStatusMessage = err.message ?: "$label export failed"
                    scanStatusIsError = true
                }
            }
        }
        val exportScanJpegLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("image/jpeg")
        ) { destUri -> exportSingleScanImage(destUri, isPng = false) }
        val exportScanPngLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("image/png")
        ) { destUri -> exportSingleScanImage(destUri, isPng = true) }
        val exportScanImagesTreeLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree()
        ) { treeUri ->
            if (treeUri == null || scanPages.isEmpty()) return@rememberLauncherForActivityResult
            val isPng = pendingScanImageIsPng
            val label = if (isPng) "PNG" else "JPEG"
            val ext = if (isPng) "png" else "jpg"
            val mime = if (isPng) "image/png" else "image/jpeg"
            val compressFormat = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val quality = if (isPng) 100 else 92
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
                            treeUri,
                            DocumentsContract.getTreeDocumentId(treeUri)
                        )
                        val stamp = System.currentTimeMillis()
                        scanPages.forEachIndexed { idx, page ->
                            val fileUri = DocumentsContract.createDocument(
                                context.contentResolver,
                                parentDocUri,
                                mime,
                                "Scan_${stamp}_${idx + 1}.$ext"
                            ) ?: error("Could not create $label file ${idx + 1}")
                            val out = context.contentResolver.openOutputStream(fileUri)
                                ?: error("Could not open $label file ${idx + 1}")
                            out.use { stream ->
                                if (!page.processedBitmap.compress(compressFormat, quality, stream)) {
                                    error("Failed to encode $label image ${idx + 1}")
                                }
                                stream.flush()
                            }
                        }
                    }
                }
                result.onSuccess {
                    scanStatusMessage = "Exported ${scanPages.size} page(s) as $label"
                    scanStatusIsError = false
                }.onFailure { err ->
                    scanStatusMessage = err.message ?: "$label export failed"
                    scanStatusIsError = true
                }
            }
        }

        val exportScanPdfLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/pdf")
        ) { destUri ->
            if (destUri == null || scanPages.isEmpty()) return@rememberLauncherForActivityResult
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
                result.onSuccess {
                    scanStatusMessage = "Exported ${scanPages.size} page(s) as PDF"
                    scanStatusIsError = false
                }.onFailure { err ->
                    scanStatusMessage = err.message ?: "PDF export failed"
                    scanStatusIsError = true
                }
            }
        }

        val optionsExpanded = showFullOptions && !isScannerMode && docInfo != null && !isSheetCollapsed
        val density = LocalDensity.current
        var restingSheetHeightPx by remember { mutableIntStateOf(0) }
        val docVerticalListState = key(docInfo?.stagedFile?.absolutePath) { rememberLazyListState() }
        val scanVerticalListState = rememberLazyListState()
        val stageAlpha by animateFloatAsState(
            targetValue = if (optionsExpanded) 0f else 1f,
            animationSpec = if (isReduced) snap() else tween(StudioMotion.QuickDurationMs),
            label = "stage-alpha"
        )
        val stageScale by animateFloatAsState(
            targetValue = if (optionsExpanded) 0.96f else 1f,
            animationSpec = if (isReduced) snap() else tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo),
            label = "stage-scale"
        )

        var containerHeightPx by remember { mutableIntStateOf(0) }
        Box(
            modifier = modifier
                .fillMaxSize()
                .onSizeChanged { containerHeightPx = it.height }
        ) {
            val maxSheetHeight = if (containerHeightPx > 0) with(density) { containerHeightPx.toDp() } else Dp.Unspecified
            val restingSheetHeightDp = with(density) { restingSheetHeightPx.toDp() }

            // 1. Floating Document Stage (stationary size; GPU-only fade & scale when options expand)
            Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = stageAlpha
                        scaleX = stageScale
                        scaleY = stageScale
                    }
            ) {
            val stageHasContent = if (isScannerMode) scanPages.isNotEmpty() else docInfo != null
            var isStageZoomed by remember { mutableStateOf(false) }
            LaunchedEffect(stageHasContent, isScannerMode) {
                if (!stageHasContent) isStageZoomed = false
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = StudioSpacing.md,
                        bottom = if (stageHasContent) 0.dp else StudioSpacing.md
                    )
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = StudioSpacing.lg)
                    ) {
                        val stageTitle = if (isScannerMode) {
                            if (scanPages.isNotEmpty()) {
                                "${scanPages.size} Scanned Page${if (scanPages.size == 1) "" else "s"}"
                            } else {
                                "Ready to Scan"
                            }
                        } else {
                            docInfo?.displayName ?: if (docLoading) "Preparing Document" else "Ready to Print"
                        }
                        Text(
                            text = stageTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = c.inkPrimary,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 64.dp)
                                .basicMarquee()
                        )
                        if (stageHasContent) {
                            Surface(
                                shape = CircleShape,
                                color = c.sheetSurface.copy(alpha = 0.92f),
                                border = BorderStroke(1.dp, c.hairline),
                                shadowElevation = if (c.isDark) 0.dp else 2.dp,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .semantics {
                                        contentDescription = if (isScannerMode) "Clear scanned pages" else "Clear document"
                                    }
                                    .bouncyClickable(
                                        targetScale = 0.92f,
                                        role = Role.Button,
                                        onClick = {
                                            if (isScannerMode) {
                                                onScanPagesChange(emptyList())
                                                scanStatusMessage = null
                                            } else {
                                                onClearDocument()
                                            }
                                        }
                                    )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    StudioIcons.Close(tint = c.inkPrimary, size = 16.dp)
                                }
                            }
                        }
                    }

                    // Floating Paper Preview (expands to vertical all-pages list when sheet is collapsed)
                    var previewStageHeightPx by remember { mutableIntStateOf(0) }
                    val previewStageHeight = with(density) { previewStageHeightPx.toDp() }
                    val stagePreviewModifier = if (!isStageZoomed) {
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.0f to Color.Transparent,
                                        0.025f to Color.Black,
                                        0.85f to Color.Black,
                                        0.93f to Color.Black.copy(alpha = 0.55f),
                                        1.0f to Color.Transparent
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                    } else {
                        Modifier.fillMaxSize()
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .onSizeChanged { previewStageHeightPx = it.height },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isScannerMode) {
                            when {
                                isScanningPage -> {
                                    StageScanBedAnimation(
                                        phaseText = scanPhaseText
                                    )
                                }
                                scanPages.isNotEmpty() -> {
                                    UnifiedStagePreview(
                                        itemCount = scanPages.size,
                                        listState = scanVerticalListState,
                                        isScannerMode = true,
                                        itemKey = { scanPages[it].id },
                                        aspectForItem = { idx ->
                                            val page = scanPages[idx]
                                            (page.processedBitmap.width.toFloat() /
                                                page.processedBitmap.height.coerceAtLeast(1).toFloat())
                                                .coerceIn(0.55f, 1.8f)
                                        },
                                        onTapPage = onToggleSheetCollapsed,
                                        onZoomChanged = { isStageZoomed = it },
                                        modifier = stagePreviewModifier
                                    ) { idx ->
                                        val page = scanPages[idx]
                                        Image(
                                            bitmap = page.processedBitmap.asImageBitmap(),
                                            contentDescription = page.label,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                else -> {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(StudioPalette.CardRadius),
                                            color = c.sheetSurface,
                                            border = BorderStroke(1.dp, scanAccent.copy(alpha = 0.35f)),
                                            shadowElevation = if (c.isDark) 0.dp else 5.dp,
                                            modifier = Modifier
                                                .width(210.dp)
                                                .padding(horizontal = StudioSpacing.sm)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.lg),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = scanAccentSoft,
                                                    border = BorderStroke(1.dp, scanAccent.copy(alpha = 0.4f)),
                                                    modifier = Modifier.size(52.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        StudioIcons.Scanner(tint = scanAccent, size = 24.dp)
                                                    }
                                                }
                                                Text(
                                                    text = if (selectedScanner != null) "Flatbed Ready" else "Waiting for Scanner",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.inkPrimary
                                                )
                                                Text(
                                                    text = if (selectedScanner != null) {
                                                        "Place page on ${selectedScanner.name}"
                                                    } else {
                                                        "Searching eSCL scanners or import a photo"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = c.inkMuted,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = c.sheetSurface,
                                            border = BorderStroke(1.dp, c.hairline),
                                            shadowElevation = if (c.isDark) 0.dp else 2.dp,
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                .clip(CircleShape)
                                                .bouncyClickable(targetScale = 0.95f, role = Role.Button) {
                                                    importScanImageLauncher.launch("image/*")
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                    .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.sm),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                StudioIcons.PhotoFrame(tint = scanAccent, size = 15.dp)
                                                Text(
                                                    text = "Import Photo",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.inkPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                        when {
                            docLoading -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                                ) {
                                    CircularProgressIndicator(
                                        color = c.accentPress,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = "Preparing document...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.inkMuted
                                    )
                                    TextButton(onClick = onClearDocument) {
                                        Text(
                                            text = "Cancel",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = c.accentPress
                                        )
                                    }
                                }
                            }
                            docInfo != null -> {
                                if (isPrinting) {
                                    StageRealtimePrinterPreview(
                                        docInfo = docInfo,
                                        selectedPageIndices = selectedPageIndices,
                                        outputPageCount = outputPageCount,
                                        options = options,
                                        secondaryIdBackBitmap = secondaryIdBackBitmap,
                                        jobState = jobState,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    DocumentAllPagesVerticalPreview(
                                        docInfo = docInfo,
                                        selectedPageIndices = selectedPageIndices,
                                        outputPageCount = outputPageCount,
                                        options = options,
                                        secondaryIdBackBitmap = secondaryIdBackBitmap,
                                        listState = docVerticalListState,
                                        onTapDocument = onToggleSheetCollapsed,
                                        onZoomChanged = { isStageZoomed = it },
                                        modifier = stagePreviewModifier
                                    )
                                }
                            }
                            else -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                                ) {
                                    // Layered tactile paper stack hero card
                                    Box(contentAlignment = Alignment.Center) {
                                        Surface(
                                            shape = RoundedCornerShape(StudioPalette.CardRadius),
                                            color = c.matteWell,
                                            border = BorderStroke(1.dp, c.hairline.copy(alpha = 0.7f)),
                                            modifier = Modifier
                                                .width(172.dp)
                                                .height(176.dp)
                                                .graphicsLayer {
                                                    if (!isReduced) rotationZ = -2.8f
                                                }
                                        ) {}
                                        Surface(
                                            shape = RoundedCornerShape(StudioPalette.CardRadius),
                                            color = c.sheetSurface,
                                            border = BorderStroke(1.dp, c.hairline),
                                            shadowElevation = if (c.isDark) 0.dp else 6.dp,
                                            modifier = Modifier
                                                .width(172.dp)
                                                .height(176.dp)
                                                .clip(RoundedCornerShape(StudioPalette.CardRadius))
                                                .bouncyClickable(targetScale = 0.97f, role = Role.Button, onClick = onPickAnyFile)
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(StudioSpacing.md),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = c.accentPressSoft,
                                                    border = BorderStroke(1.dp, c.accentPress.copy(alpha = 0.3f)),
                                                    modifier = Modifier.size(50.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        StudioIcons.Document(tint = c.accentPress, size = 24.dp)
                                                    }
                                                }
                                                Spacer(Modifier.height(StudioSpacing.md))
                                                Text(
                                                    text = "Open Document",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.inkPrimary
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = "PDF, Office, or Image",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = c.inkMuted,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }

                                    // Balanced quick-source pills
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = c.sheetSurface,
                                            border = BorderStroke(1.dp, c.hairline),
                                            shadowElevation = if (c.isDark) 0.dp else 2.dp,
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                .clip(CircleShape)
                                                .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onPickPhoto)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                    .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                StudioIcons.PhotoFrame(tint = c.accentPress, size = 15.dp)
                                                Text(
                                                    text = "Photos",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.inkPrimary
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = c.sheetSurface,
                                            border = BorderStroke(1.dp, c.hairline),
                                            shadowElevation = if (c.isDark) 0.dp else 2.dp,
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                .clip(CircleShape)
                                                .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onOpenWebDialog)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                    .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                StudioIcons.Globe(tint = c.inkMuted, size = 15.dp)
                                                Text(
                                                    text = "Web URL",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.inkPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }

                        val showPreviewPill = !isSheetCollapsed && previewStageHeight >= 180.dp && (
                            (!isScannerMode && docInfo != null) ||
                                (isScannerMode && scanPages.isNotEmpty())
                            )
                        if (showPreviewPill) {
                            Surface(
                                shape = CircleShape,
                                color = c.sheetSurface.copy(alpha = 0.94f),
                                border = BorderStroke(0.75.dp, c.hairline.copy(alpha = 0.65f)),
                                shadowElevation = if (c.isDark) 0.dp else 4.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 8.dp)
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .clip(CircleShape)
                                    .bouncyClickable(
                                        targetScale = 0.95f,
                                        role = Role.Button,
                                        onClick = onToggleSheetCollapsed
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StudioIcons.Eye(
                                        tint = if (isScannerMode) scanAccent else c.inkMuted,
                                        size = 16.dp
                                    )
                                    val previewPillLabel = if (isScannerMode) {
                                        if (scanPages.size > 1) {
                                            "Preview · ${scanVerticalListState.firstVisibleItemIndex + 1}/${scanPages.size}"
                                        } else "Preview"
                                    } else {
                                        if (outputPageCount > 1) {
                                            "Preview · ${docVerticalListState.firstVisibleItemIndex + 1}/$outputPageCount"
                                        } else "Preview"
                                    }
                                    Text(
                                        text = previewPillLabel,
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.inkPrimary
                                    )
                                }
                            }
                        }
                    }

                    if (isScannerMode && scanStatusMessage != null) {
                        StudioStatusBadge(
                            text = scanStatusMessage!!,
                            tone = if (scanStatusIsError) StudioBadgeTone.Alert else StudioBadgeTone.Ready
                        )
                    } else if (!isScannerMode && docError != null) {
                        StudioStatusBadge(text = docError, tone = StudioBadgeTone.Alert)
                    }
                }
            }
            }
            val animatedStageSpacerHeight by animateDpAsState(
                targetValue = if (restingSheetHeightPx > 0) restingSheetHeightDp + StudioSpacing.md else 0.dp,
                animationSpec = if (isReduced) snap() else tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo),
                label = "stage-spacer-height"
            )
            Spacer(modifier = Modifier.height(animatedStageSpacerHeight))
            }

            // 2. Borderless Elevated Rounded Sheet Card (anchored at bottom; expands smoothly upward)
            var handleDragOffsetY by remember { mutableFloatStateOf(0f) }
            val currentOnCollapseSheet by rememberUpdatedState(onCollapseSheet)
            val currentOnExpandSheet by rememberUpdatedState(onExpandSheet)
            Surface(
                shape = RoundedCornerShape(StudioPalette.PillRadius),
                color = c.sheetSurface,
                border = if (c.isDark) BorderStroke(0.5.dp, c.hairline.copy(alpha = 0.4f)) else null,
                shadowElevation = if (c.isDark) 0.dp else 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .graphicsLayer {
                        translationY = handleDragOffsetY.coerceIn(-48f, 96f)
                    }
                    .onGloballyPositioned { coords ->
                        if (!optionsExpanded && !printerListExpanded) {
                            restingSheetHeightPx = coords.size.height
                        }
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Drag handle pill (44dp touch target flush to top edge; tap or vertical drag)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                            .semantics {
                                contentDescription = if (isSheetCollapsed) "Expand controls sheet" else "Collapse controls sheet"
                            }
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragStart = { handleDragOffsetY = 0f },
                                    onDragEnd = {
                                        if (handleDragOffsetY > 32f) {
                                            currentOnCollapseSheet()
                                        } else if (handleDragOffsetY < -32f) {
                                            currentOnExpandSheet()
                                        }
                                        handleDragOffsetY = 0f
                                    },
                                    onDragCancel = { handleDragOffsetY = 0f },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        handleDragOffsetY += dragAmount
                                    }
                                )
                            }
                            .then(
                                if (isSheetCollapsed) {
                                    Modifier
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.98f, role = Role.Button, onClick = onToggleSheetCollapsed)
                                } else if (!isScannerMode && docInfo != null) {
                                    Modifier
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.98f, role = Role.Button, onClick = onToggleFullOptions)
                                } else if (isScannerMode) {
                                    Modifier
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.98f, role = Role.Button, onClick = onToggleSheetCollapsed)
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(c.hairline)
                        )
                    }

                    // Split Printer / Scanner Header (matches wireframe)
                    val chevronRot by animateFloatAsState(
                        targetValue = if (printerListExpanded) -90f else 90f,
                        animationSpec = if (isReduced) snap() else StudioMotion.settleSpring(),
                        label = "printer-chevron-rot"
                    )
                    val activeHeaderBg by animateColorAsState(
                        targetValue = if (isScannerMode) c.scanAccentSurface else c.paperCanvas,
                        animationSpec = if (isReduced) snap() else tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo),
                        label = "header-bg-color"
                    )
                    val activeHeaderBorderColor by animateColorAsState(
                        targetValue = if (isScannerMode) scanAccent.copy(alpha = 0.45f) else c.hairline,
                        animationSpec = if (isReduced) snap() else tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo),
                        label = "header-border-color"
                    )
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        color = activeHeaderBg,
                        border = BorderStroke(1.dp, activeHeaderBorderColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .defaultMinSize(minHeight = 56.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AnimatedVisibility(
                                visible = isScannerMode,
                                enter = if (isReduced) fadeIn(snap()) else fadeIn(tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo)) + expandHorizontally(StudioMotion.settleSpring(), expandFrom = Alignment.Start),
                                exit = if (isReduced) fadeOut(snap()) else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkHorizontally(StudioMotion.settleSpring(), shrinkTowards = Alignment.Start)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxHeight(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Left inactive Printer mode button (Wireframe Top-Right)
                                    Surface(
                                        shape = RoundedCornerShape(topStart = StudioPalette.ControlRadius, bottomStart = StudioPalette.ControlRadius),
                                        color = if (c.isDark) c.paperCanvas else c.matteWell,
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 58.dp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(topStart = StudioPalette.ControlRadius, bottomStart = StudioPalette.ControlRadius))
                                            .bouncyClickable(targetScale = 0.92f, role = Role.Tab) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                isScannerMode = false
                                                if (scanPages.isNotEmpty() && docInfo == null && !docLoading) {
                                                    val bitmaps = scanPages.map { it.processedBitmap }
                                                    scope.launch {
                                                        val pdfFile = withContext(Dispatchers.IO) {
                                                            runCatching {
                                                                val stageDir = File(context.cacheDir, "openprint_staged").apply { mkdirs() }
                                                                val outFile = File(stageDir, "Scan_${System.currentTimeMillis()}.pdf")
                                                                DocumentScanProcessor.saveBitmapsAsPdf(
                                                                    context = context,
                                                                    bitmaps = bitmaps,
                                                                    outFile = outFile
                                                                )
                                                                outFile
                                                            }.getOrNull()
                                                        }
                                                        if (pdfFile != null) {
                                                            onOpenScannedUri(Uri.fromFile(pdfFile))
                                                        }
                                                    }
                                                }
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            StudioIcons.Printer(tint = c.inkMuted, size = 18.dp)
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "Print",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = c.inkMuted
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .padding(vertical = 4.dp)
                                            .background(scanAccent.copy(alpha = 0.25f))
                                    )
                                }
                            }

                            // Active device name + dropdown chevron + mode icon
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .bouncyClickable(
                                        targetScale = 0.98f,
                                        role = Role.Button,
                                        onClick = if (isSheetCollapsed) onToggleSheetCollapsed else onTogglePrinterList
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val headerTitle = if (isScannerMode) {
                                        selectedScanner?.name ?: "Select Scanner"
                                    } else {
                                        selectedPrinter?.name ?: "Select Printer"
                                    }
                                    Text(
                                        text = headerTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val deviceSub = when {
                                        isSheetCollapsed && isScannerMode -> "Tap to expand controls · ${scanPages.size} scanned"
                                        isSheetCollapsed -> "Tap to expand controls · ${outputPageCount}p"
                                        isScannerMode && isDiscoveringScanners -> "Searching eSCL network scanners…"
                                        isScannerMode && selectedScanner != null -> "${selectedScanner.host}:${selectedScanner.port} · ${selectedDpi} DPI"
                                        isScannerMode -> "No scanner found · tap to add by IP"
                                        isScanning -> "Scanning Wi-Fi, USB & Bluetooth…"
                                        selectedPrinter != null -> "${selectedPrinter.transport.label} · ${selectedPrinter.host}"
                                        else -> "Searching Wi-Fi, USB & Bluetooth"
                                    }
                                    Text(
                                        text = deviceSub,
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = c.inkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val statusPillText = when {
                                        isScannerMode && selectedScanner != null -> "eSCL"
                                        isScannerMode -> "Offline"
                                        selectedPrinter != null -> "Ready"
                                        else -> "Searching"
                                    }
                                    val hasActiveDevice = if (isScannerMode) selectedScanner != null else selectedPrinter != null
                                    Surface(
                                        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                        color = when {
                                            !hasActiveDevice -> c.matteWell
                                            isScannerMode -> scanAccentSoft
                                            else -> c.readyPineSoft
                                        },
                                        border = BorderStroke(
                                            0.5.dp,
                                            when {
                                                !hasActiveDevice -> c.hairline
                                                isScannerMode -> scanAccent.copy(alpha = 0.45f)
                                                else -> c.readyPine.copy(alpha = 0.40f)
                                            }
                                        )
                                    ) {
                                        Text(
                                            text = statusPillText,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = when {
                                                !hasActiveDevice -> c.inkMuted
                                                isScannerMode -> scanAccentInk
                                                else -> c.readyPine
                                            },
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                    Box(modifier = Modifier.graphicsLayer { rotationZ = chevronRot }) {
                                        StudioIcons.Chevron(
                                            tint = if (isScannerMode) scanAccent else c.accentPress,
                                            size = 16.dp
                                        )
                                    }
                                    AnimatedContent(
                                        targetState = isScannerMode,
                                        transitionSpec = {
                                            if (isReduced) {
                                                fadeIn(snap()) togetherWith fadeOut(snap())
                                            } else {
                                                fadeIn(tween(StudioMotion.QuickDurationMs)) togetherWith fadeOut(tween(StudioMotion.QuickDurationMs))
                                            }
                                        },
                                        label = "header-mode-icon"
                                    ) { scannerActive ->
                                        if (scannerActive) {
                                            StudioIcons.Scanner(tint = scanAccent, size = 20.dp)
                                        } else {
                                            StudioIcons.Printer(tint = c.accentPress, size = 20.dp)
                                        }
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = !isScannerMode,
                                enter = if (isReduced) fadeIn(snap()) else fadeIn(tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo)) + expandHorizontally(StudioMotion.settleSpring(), expandFrom = Alignment.End),
                                exit = if (isReduced) fadeOut(snap()) else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkHorizontally(StudioMotion.settleSpring(), shrinkTowards = Alignment.End)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxHeight(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Right inactive Scanner mode button (Wireframe Top-Left)
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .padding(vertical = 4.dp)
                                            .background(c.hairline)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(topEnd = StudioPalette.ControlRadius, bottomEnd = StudioPalette.ControlRadius),
                                        color = if (c.isDark) c.paperCanvas else c.matteWell,
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 58.dp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(topEnd = StudioPalette.ControlRadius, bottomEnd = StudioPalette.ControlRadius))
                                            .bouncyClickable(targetScale = 0.92f, role = Role.Tab) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                isScannerMode = true
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            StudioIcons.Scanner(tint = c.inkMuted, size = 18.dp)
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "Scan",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = c.inkMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = !isSheetCollapsed,
                        modifier = Modifier.then(if (optionsExpanded) Modifier.weight(1f, fill = false) else Modifier),
                        enter = if (isReduced) fadeIn(snap()) else fadeIn(tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo)) + expandVertically(StudioMotion.settleSpring()),
                        exit = if (isReduced) fadeOut(snap()) else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkVertically(StudioMotion.settleSpring())
                    ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {

                    // Expandable inline printer/scanner switcher (with Refresh top-right & Add centered bottom)
                    val activeDiscoveryRunning = if (isScannerMode) isDiscoveringScanners else isScanning
                    AnimatedVisibility(
                        visible = printerListExpanded,
                        enter = if (isReduced) fadeIn(snap()) else fadeIn(tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo)) + expandVertically(StudioMotion.settleSpring()),
                        exit = if (isReduced) fadeOut(snap()) else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkVertically(StudioMotion.settleSpring())
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Header row with section title & refresh button (Wireframe Bottom-Left / Bottom-Right)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isScannerMode) "DISCOVERED SCANNERS (eSCL)" else "DISCOVERED PRINTERS",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isScannerMode) scanAccent else c.accentPress
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = c.matteWell,
                                    border = BorderStroke(1.dp, c.hairline),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .bouncyClickable(
                                            targetScale = 0.95f,
                                            role = Role.Button,
                                            onClick = {
                                                if (isScannerMode) scanDiscoverySeed++ else onRefreshPrinters()
                                            }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.xs)
                                    ) {
                                        val refreshTint = if (isScannerMode) scanAccent else c.accentPressInk
                                        StudioIcons.Reset(
                                            tint = if (activeDiscoveryRunning) refreshTint else c.inkPrimary,
                                            size = 14.dp
                                        )
                                        Text(
                                            text = if (activeDiscoveryRunning) "Scanning…" else "Refresh",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (activeDiscoveryRunning) refreshTint else c.inkPrimary
                                        )
                                    }
                                }
                            }

                            if (isScannerMode) {
                                if (allScanners.isEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                        color = c.paperCanvas,
                                        border = BorderStroke(1.dp, c.hairline),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "No eSCL scanners discovered yet.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.inkMuted,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        allScanners.forEach { scanner ->
                                            val active = scanner.id == selectedScanner?.id
                                            Surface(
                                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                                color = if (active) scanAccentSoft else c.paperCanvas,
                                                border = BorderStroke(1.dp, if (active) scanAccent else c.hairline),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                    .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                                    .bouncyClickable(targetScale = 0.98f, role = Role.Button) {
                                                        selectedScannerId = scanner.id
                                                        if (printerListExpanded) onTogglePrinterList()
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.md),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = scanner.name,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            color = if (active) scanAccentInk else c.inkPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${scanner.host}:${scanner.port}${scanner.rootPath}",
                                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                                            color = c.inkMuted
                                                        )
                                                    }
                                                    if (active) {
                                                        StudioIcons.Checkmark(tint = scanAccentInk, size = 16.dp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                AnimatedVisibility(visible = showManualScannerForm) {
                                    Surface(
                                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                        color = c.paperCanvas,
                                        border = BorderStroke(1.dp, c.hairline),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedTextField(
                                                    value = manualScannerHost,
                                                    onValueChange = { manualScannerHost = it; manualScannerError = null },
                                                    label = { Text("Scanner IP / Host") },
                                                    singleLine = true,
                                                    modifier = Modifier.weight(2f)
                                                )
                                                OutlinedTextField(
                                                    value = manualScannerPort,
                                                    onValueChange = { manualScannerPort = it; manualScannerError = null },
                                                    label = { Text("Port") },
                                                    singleLine = true,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            if (manualScannerError != null) {
                                                Text(
                                                    text = manualScannerError!!,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = c.alertVenetian
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    val ep = ScanCaptureHelpers.buildManualEndpoint(
                                                        rawHost = manualScannerHost,
                                                        portText = manualScannerPort,
                                                        rawPath = "/eSCL",
                                                        useTls = false
                                                    )
                                                    if (ep == null) {
                                                        manualScannerError = "Enter a valid IP/host and port"
                                                    } else {
                                                        manualScannerError = null
                                                        manualScanners = manualScanners.filterNot { it.baseUrl() == ep.baseUrl() } + ep
                                                        selectedScannerId = ep.id
                                                        showManualScannerForm = false
                                                    }
                                                },
                                                shape = CircleShape,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = scanAccent,
                                                    contentColor = c.scanOnAccent
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text("Connect Scanner")
                                            }
                                        }
                                    }
                                }
                            } else if (printers.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                    color = c.paperCanvas,
                                    border = BorderStroke(1.dp, c.hairline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isScannerMode) "No scanners or MFPs discovered yet." else "No printers discovered yet.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.inkMuted,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    printers.forEach { printer ->
                                        val active = printer.id == selectedPrinter?.id
                                        Surface(
                                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                            color = if (active) c.accentPressSoft else c.paperCanvas,
                                            border = BorderStroke(1.dp, if (active) c.accentPress else c.hairline),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                                .bouncyClickable(targetScale = 0.98f, role = Role.Button) {
                                                    onSelectPrinter(printer)
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.md),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = printer.name,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = if (active) c.accentPressInk else c.inkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${printer.transport.label} · ${printer.host}",
                                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                                        color = c.inkMuted
                                                    )
                                                }
                                                if (active) {
                                                    StudioIcons.Checkmark(tint = c.accentPressInk, size = 16.dp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Bottom-centered Add printer/scanner button (Wireframe Bottom-Left / Bottom-Right)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = c.matteWell,
                                    border = BorderStroke(1.dp, c.hairline),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .clip(CircleShape)
                                        .bouncyClickable(
                                            targetScale = 0.95f,
                                            role = Role.Button,
                                            onClick = {
                                                if (isScannerMode) {
                                                    showManualScannerForm = !showManualScannerForm
                                                } else {
                                                    onAddManualPrinter()
                                                }
                                            }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val addAccent = if (isScannerMode) scanAccent else c.accentPress
                                        StudioIcons.Plus(tint = addAccent, size = 15.dp)
                                        Text(
                                            text = if (isScannerMode) "Add Scanner by IP" else "Add Printer",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = addAccent
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = isScannerMode,
                        modifier = Modifier.then(if (optionsExpanded) Modifier.weight(1f, fill = false) else Modifier),
                        transitionSpec = {
                            if (isReduced) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else {
                                val dir = if (targetState) 1 else -1
                                (slideInHorizontally(tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo)) { w -> dir * (w / 8) } +
                                    fadeIn(tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo))) togetherWith
                                    (slideOutHorizontally(tween(StudioMotion.QuickDurationMs)) { w -> -dir * (w / 8) } +
                                        fadeOut(tween(StudioMotion.QuickDurationMs)))
                            }
                        },
                        label = "sheet-mode-ux"
                    ) { scannerActive ->
                    if (scannerActive) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            val dpiOptions = remember(scannerCaps) { ScanCaptureHelpers.resolveDpiOptions(scannerCaps) }
                            val colorOptions = remember(scannerCaps) { ScanCaptureHelpers.resolveColorOptions(scannerCaps) }
                            val sourceOptions = remember(scannerCaps) { ScanCaptureHelpers.resolveSourceOptions(scannerCaps) }

                            // Resolution (DPI) row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Resolution",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.inkPrimary
                                )
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    dpiOptions.forEach { dpi ->
                                        val selected = dpi == selectedDpi
                                        Surface(
                                            shape = CircleShape,
                                            color = if (selected) scanAccentSoft else c.matteWell,
                                            border = BorderStroke(1.dp, if (selected) scanAccent else c.hairline),
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .bouncyClickable(targetScale = 0.95f, role = Role.RadioButton) {
                                                    selectedDpi = dpi
                                                }
                                        ) {
                                            Text(
                                                text = "$dpi",
                                                style = MaterialTheme.typography.labelSmall.tabular(),
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (selected) scanAccentInk else c.inkPrimary,
                                                modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm)
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(thickness = 0.5.dp, color = c.hairline.copy(alpha = 0.55f))

                            // Color Mode & Source cycle row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Format",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.inkPrimary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = scanAccentSoft,
                                        border = BorderStroke(1.dp, scanAccent.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .bouncyClickable(targetScale = 0.95f, role = Role.Button) {
                                                val idx = colorOptions.indexOfFirst { it.equals(selectedScanColorMode, ignoreCase = true) }
                                                selectedScanColorMode = colorOptions[(idx + 1) % colorOptions.size]
                                            }
                                    ) {
                                        Text(
                                            text = ScanCaptureHelpers.formatColorModeLabel(selectedScanColorMode),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = scanAccentInk,
                                            modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm)
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = scanAccentSoft,
                                        border = BorderStroke(1.dp, scanAccent.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .bouncyClickable(targetScale = 0.95f, role = Role.Button) {
                                                val idx = sourceOptions.indexOfFirst { it.equals(selectedScanSource, ignoreCase = true) }
                                                selectedScanSource = sourceOptions[(idx + 1) % sourceOptions.size]
                                            }
                                    ) {
                                        Text(
                                            text = ScanCaptureHelpers.formatSourceLabel(selectedScanSource),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = scanAccentInk,
                                            modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm)
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(thickness = 0.5.dp, color = c.hairline.copy(alpha = 0.55f))

                            // 4-Circle Scanner Actions Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                var showShareFormatMenu by remember { mutableStateOf(false) }
                                Box {
                                    SheetCircleAction(
                                        label = "Share",
                                        active = scanPages.isNotEmpty(),
                                        activeColorSoft = scanAccentSoft,
                                        activeColorInk = scanAccentInk,
                                        activeBorderColor = scanAccent.copy(alpha = 0.45f),
                                        onClick = {
                                            if (scanPages.isNotEmpty()) {
                                                showShareFormatMenu = true
                                            }
                                        }
                                    ) { tint -> StudioIcons.Share(tint = tint, size = 20.dp) }

                                    DropdownMenu(
                                        expanded = showShareFormatMenu,
                                        onDismissRequest = { showShareFormatMenu = false },
                                        containerColor = c.sheetSurface
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Share as PDF", color = c.inkPrimary) },
                                            onClick = {
                                                showShareFormatMenu = false
                                                shareScanPages("PDF")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Share as JPEG", color = c.inkPrimary) },
                                            onClick = {
                                                showShareFormatMenu = false
                                                shareScanPages("JPEG")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Share as PNG", color = c.inkPrimary) },
                                            onClick = {
                                                showShareFormatMenu = false
                                                shareScanPages("PNG")
                                            }
                                        )
                                    }
                                }

                                var showSaveFormatMenu by remember { mutableStateOf(false) }
                                Box {
                                    SheetCircleAction(
                                        label = "Save",
                                        active = scanPages.isNotEmpty(),
                                        activeColorSoft = scanAccentSoft,
                                        activeColorInk = scanAccentInk,
                                        activeBorderColor = scanAccent.copy(alpha = 0.45f),
                                        onClick = {
                                            if (scanPages.isNotEmpty()) {
                                                showSaveFormatMenu = true
                                            }
                                        }
                                    ) { tint -> StudioIcons.Document(tint = tint, size = 20.dp) }

                                    DropdownMenu(
                                        expanded = showSaveFormatMenu,
                                        onDismissRequest = { showSaveFormatMenu = false },
                                        containerColor = c.sheetSurface
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Save as PDF", color = c.inkPrimary) },
                                            onClick = {
                                                showSaveFormatMenu = false
                                                if (scanPages.isNotEmpty()) {
                                                    exportScanPdfLauncher.launch("Scan_${System.currentTimeMillis()}.pdf")
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Save as JPEG", color = c.inkPrimary) },
                                            onClick = {
                                                showSaveFormatMenu = false
                                                if (scanPages.size == 1) {
                                                    exportScanJpegLauncher.launch("Scan_${System.currentTimeMillis()}.jpg")
                                                } else if (scanPages.isNotEmpty()) {
                                                    pendingScanImageIsPng = false
                                                    exportScanImagesTreeLauncher.launch(null)
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Save as PNG", color = c.inkPrimary) },
                                            onClick = {
                                                showSaveFormatMenu = false
                                                if (scanPages.size == 1) {
                                                    exportScanPngLauncher.launch("Scan_${System.currentTimeMillis()}.png")
                                                } else if (scanPages.isNotEmpty()) {
                                                    pendingScanImageIsPng = true
                                                    exportScanImagesTreeLauncher.launch(null)
                                                }
                                            }
                                        )
                                    }
                                }

                                SheetCircleAction(
                                    label = "Clear",
                                    active = scanPages.isNotEmpty(),
                                    activeColorSoft = scanAccentSoft,
                                    activeColorInk = scanAccentInk,
                                    activeBorderColor = scanAccent.copy(alpha = 0.45f),
                                    onClick = {
                                        if (scanPages.isNotEmpty()) {
                                            onScanPagesChange(emptyList())
                                            scanStatusMessage = null
                                        }
                                    }
                                ) { tint -> StudioIcons.Trash(tint = tint, size = 20.dp) }
                            }

                            // Bottom Pill CTA for Scanner Mode
                            val canScan = selectedScanner != null && !isScanningPage
                            val scanCtaLabel = when {
                                isScanningPage -> "Scanning…"
                                selectedScanner == null -> "Waiting for a Scanner"
                                else -> "Scan with ${selectedScanner.name}"
                            }
                            val scanCtaFg = if (canScan) c.scanOnAccent else c.inkMuted
                            Button(
                                onClick = {
                                    val ep = selectedScanner ?: return@Button
                                    if (isScanningPage) return@Button
                                    isScanningPage = true
                                    scanPhaseText = "Submitting scan job to ${ep.name}..."
                                    scanStatusMessage = null
                                    scope.launch {
                                        val caps = scannerCaps
                                        val reqW = caps?.maxWidth300ths?.takeIf { it in 300..2480 } ?: 2480
                                        val reqH = caps?.maxHeight300ths?.takeIf { it in 300..3508 } ?: 3508
                                        val scanRes = EsclScannerClient.scanPage(
                                            endpoint = ep,
                                            dpi = selectedDpi,
                                            colorMode = selectedScanColorMode,
                                            source = selectedScanSource,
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
                                },
                                enabled = canScan,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scanAccent,
                                    contentColor = scanCtaFg,
                                    disabledContainerColor = c.matteWell,
                                    disabledContentColor = c.inkMuted
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .pressDamp(0.96f, enabled = canScan)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    StudioIcons.Scanner(
                                        tint = scanCtaFg,
                                        size = 18.dp
                                    )
                                    Text(
                                        text = scanCtaLabel,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (optionsExpanded) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                    if (docInfo == null) {
                        HorizontalDivider(thickness = 0.5.dp, color = c.hairline.copy(alpha = 0.55f))
                        Text(
                            text = "Select a PDF, photo, or web page above to configure copies, paper, and two-sided printing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.inkMuted
                        )
                    } else {
                        // Two-Tone Hero Metric Line + Inline Copies Stepper
                        val maxCopies = minOf(99, selectedPrinter?.capabilities?.maxCopies ?: 99).coerceAtLeast(1)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val pageWord = if (outputPageCount == 1) "Page" else "Pages"
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(SpanStyle(color = c.inkMuted, fontWeight = FontWeight.Medium)) {
                                            append("${options.paperSize.label} ")
                                        }
                                        withStyle(SpanStyle(color = c.inkPrimary, fontWeight = FontWeight.SemiBold)) {
                                            append("$outputPageCount $pageWord")
                                        }
                                    },
                                    style = MaterialTheme.typography.headlineSmall.tabular()
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = c.matteWell,
                                    modifier = Modifier
                                        .size(StudioSpacing.MinTouchTarget)
                                        .clip(CircleShape)
                                        .bouncyClickable(
                                            targetScale = 0.92f,
                                            enabled = options.copies > 1,
                                            role = Role.Button
                                        ) {
                                            onOptionsChange(options.copy(copies = (options.copies - 1).coerceAtLeast(1)))
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        StudioIcons.Minus(
                                            tint = if (options.copies > 1) c.inkPrimary else c.inkSubtle,
                                            size = 16.dp
                                        )
                                    }
                                }
                                Text(
                                    text = "${options.copies}×",
                                    style = MaterialTheme.typography.titleMedium.tabular(),
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.inkPrimary,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = c.matteWell,
                                    modifier = Modifier
                                        .size(StudioSpacing.MinTouchTarget)
                                        .clip(CircleShape)
                                        .bouncyClickable(
                                            targetScale = 0.92f,
                                            enabled = options.copies < maxCopies,
                                            role = Role.Button
                                        ) {
                                            onOptionsChange(options.copy(copies = (options.copies + 1).coerceAtMost(maxCopies)))
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        StudioIcons.Plus(
                                            tint = if (options.copies < maxCopies) c.inkPrimary else c.inkSubtle,
                                            size = 16.dp
                                        )
                                    }
                                }
                            }
                        }

                        // Scannable 2-row Key-Value Summary (reference mockup rhythm)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Paper:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.inkMuted
                                )
                                Text(
                                    text = "${options.paperSize.label} · ${options.orientation.label}",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = c.inkPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Output:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.inkMuted
                                )
                                Text(
                                    text = "${options.layoutMode.label} · ${options.colorMode.label}",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = c.inkPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        // Quick Two-Sided Toggle
                        HorizontalDivider(thickness = 0.5.dp, color = c.hairline.copy(alpha = 0.55f))

                        val duplexSupported = selectedPrinter?.capabilities?.duplexSupported != false
                        val isDuplexOn = options.duplexMode != DuplexMode.SIMPLEX
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                .bouncyClickable(
                                    targetScale = 0.99f,
                                    enabled = duplexSupported,
                                    role = Role.Switch
                                ) {
                                    onToggleDuplex(!isDuplexOn)
                                }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Two-sided printing",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (duplexSupported) c.inkPrimary else c.inkMuted
                                )
                                val duplexSub = when {
                                    !duplexSupported -> "Single-sided only on this printer"
                                    options.duplexMode == DuplexMode.LONG_EDGE -> "Long-edge flip (book)"
                                    options.duplexMode == DuplexMode.SHORT_EDGE -> "Short-edge flip (pad)"
                                    else -> "One-sided"
                                }
                                Text(
                                    text = duplexSub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.inkSubtle
                                )
                            }
                            Switch(
                                checked = isDuplexOn && duplexSupported,
                                onCheckedChange = onToggleDuplex,
                                enabled = duplexSupported,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = c.sheetSurface,
                                    checkedTrackColor = c.accentPress,
                                    uncheckedThumbColor = c.sheetSurface,
                                    uncheckedTrackColor = c.matteWell,
                                    uncheckedBorderColor = c.hairline
                                )
                            )
                        }

                        AnimatedVisibility(
                            visible = optionsExpanded,
                            enter = if (isReduced) fadeIn(snap()) else fadeIn(tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo)) +
                                expandVertically(tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo), expandFrom = Alignment.Top),
                            exit = if (isReduced) fadeOut(snap()) else fadeOut(tween(StudioMotion.QuickDurationMs)) +
                                shrinkVertically(tween(StudioMotion.StandardDurationMs, easing = StudioMotion.EaseOutExpo), shrinkTowards = Alignment.Top)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                HorizontalDivider(thickness = 0.5.dp, color = c.hairline.copy(alpha = 0.55f))
                                PrintOptionsCard(
                                    options = options,
                                    docInfo = docInfo,
                                    selectedPageCount = selectedPageCount,
                                    currentPageIndex = pageIndex,
                                    printer = selectedPrinter,
                                    embedded = true,
                                    onChange = onOptionsChange
                                )
                            }
                        }
                    }
                    }

                    // Bottom Pill CTA + Options button beside CTA (pinned)
                    val canPrint = selectedPrinter != null && docInfo != null
                    val ctaLabel = when {
                        selectedPrinter == null -> "Waiting for a Printer"
                        docInfo == null -> "Choose a File to Print"
                        isPrinting -> "Add to Queue"
                        else -> "Print with ${selectedPrinter.name}"
                    }
                    val primaryFg = if (c.isDark) c.paperCanvas else c.sheetSurface
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onPrint,
                            enabled = canPrint,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = c.accentPress,
                                contentColor = primaryFg,
                                disabledContainerColor = c.matteWell,
                                disabledContentColor = c.inkMuted
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .pressDamp(0.96f, enabled = canPrint)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StudioIcons.Printer(
                                    tint = if (canPrint) primaryFg else c.inkMuted,
                                    size = 18.dp
                                )
                                Text(
                                    text = ctaLabel,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (docInfo != null) {
                            val optBg by animateColorAsState(
                                targetValue = if (optionsExpanded) c.accentPressSoft else c.matteWell,
                                animationSpec = if (isReduced) snap() else tween(StudioMotion.QuickDurationMs),
                                label = "opt-btn-bg"
                            )
                            val optBorder by animateColorAsState(
                                targetValue = if (optionsExpanded) c.accentPress else c.hairline,
                                animationSpec = if (isReduced) snap() else tween(StudioMotion.QuickDurationMs),
                                label = "opt-btn-border"
                            )
                            val optTint by animateColorAsState(
                                targetValue = if (optionsExpanded) c.accentPressInk else c.inkPrimary,
                                animationSpec = if (isReduced) snap() else tween(StudioMotion.QuickDurationMs),
                                label = "opt-btn-tint"
                            )
                            val optRot by animateFloatAsState(
                                targetValue = if (optionsExpanded) 90f else 0f,
                                animationSpec = if (isReduced) snap() else StudioMotion.settleSpring(),
                                label = "opt-btn-rot"
                            )
                            Surface(
                                shape = CircleShape,
                                color = optBg,
                                border = BorderStroke(1.dp, optBorder),
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .semantics { contentDescription = if (optionsExpanded) "Collapse options" else "Print options" }
                                    .bouncyClickable(targetScale = 0.94f, role = Role.Button) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleFullOptions()
                                    }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.graphicsLayer { rotationZ = optRot }
                                ) {
                                    StudioIcons.Sliders(
                                        tint = optTint,
                                        size = 20.dp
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
            }
        }
    }

    @Composable
    private fun UnifiedStagePreview(
        itemCount: Int,
        listState: LazyListState,
        isScannerMode: Boolean,
        itemKey: (Int) -> Any,
        aspectForItem: (Int) -> Float,
        onTapPage: () -> Unit,
        onZoomChanged: (Boolean) -> Unit = {},
        modifier: Modifier = Modifier,
        pageContent: @Composable BoxScope.(Int) -> Unit
    ) {
        val c = StudioPalette.current
        val density = LocalDensity.current
        val isReduced = isReducedMotion()
        val coroutineScope = rememberCoroutineScope()
        val scaleAnim = remember { Animatable(1f) }
        val offsetXAnim = remember { Animatable(0f) }
        val isZoomed = scaleAnim.value > 1.02f
        LaunchedEffect(isZoomed) {
            onZoomChanged(isZoomed)
        }
        val scanAccent = c.scanAccent
        val scanAccentSoft = c.scanAccentSoft
        val scanAccentInk = c.scanAccentInk

        fun resetZoom() {
            coroutineScope.launch {
                if (isReduced) {
                    scaleAnim.snapTo(1f)
                    offsetXAnim.snapTo(0f)
                } else {
                    val animSpec = spring<Float>(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                    launch { scaleAnim.animateTo(1f, animSpec) }
                    launch { offsetXAnim.animateTo(0f, animSpec) }
                }
            }
        }

        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val viewportWidthDp = maxWidth
            val basePageWidthDp = (viewportWidthDp - StudioSpacing.lg * 2).coerceAtLeast(120.dp)
            val zoomedPageWidthDp = basePageWidthDp * scaleAnim.value

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isReduced, viewportWidthDp) {
                        detectZoomPanGestures(
                            canPanSingleFinger = { scaleAnim.value > 1.02f },
                            onGesture = { _, pan, zoom ->
                                val rawScale = scaleAnim.value * zoom
                                val effectiveScale = PreviewGesturePhysics.calculateElasticScale(rawScale)
                                val newMaxPanX = with(density) {
                                    ((basePageWidthDp * effectiveScale - viewportWidthDp) / 2f)
                                        .coerceAtLeast(0.dp)
                                        .toPx()
                                }
                                val effectiveX = PreviewGesturePhysics.calculateElasticOffset(
                                    offsetXAnim.value + pan.x,
                                    -newMaxPanX,
                                    newMaxPanX
                                )
                                listState.dispatchRawDelta(-pan.y)
                                coroutineScope.launch {
                                    scaleAnim.snapTo(effectiveScale)
                                    offsetXAnim.snapTo(effectiveX)
                                }
                            },
                            onGestureEnd = {
                                coroutineScope.launch {
                                    val targetScale = scaleAnim.value.coerceIn(1f, 5f)
                                    val finalScale = if (targetScale <= 1.02f) 1f else targetScale
                                    val targetMaxPanX = with(density) {
                                        ((basePageWidthDp * finalScale - viewportWidthDp) / 2f)
                                            .coerceAtLeast(0.dp)
                                            .toPx()
                                    }
                                    val targetX = if (finalScale <= 1.02f) 0f else offsetXAnim.value.coerceIn(-targetMaxPanX, targetMaxPanX)
                                    if (isReduced) {
                                        scaleAnim.snapTo(finalScale)
                                        offsetXAnim.snapTo(targetX)
                                    } else {
                                        val settleSpec = spring<Float>(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                        launch { scaleAnim.animateTo(finalScale, settleSpec) }
                                        launch { offsetXAnim.animateTo(targetX, settleSpec) }
                                    }
                                }
                            }
                        )
                    }
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    contentPadding = PaddingValues(
                        start = if (isZoomed) 0.dp else StudioSpacing.lg,
                        end = if (isZoomed) 0.dp else StudioSpacing.lg,
                        top = 16.dp,
                        bottom = 56.dp
                    )
                ) {
                    items(itemCount, key = itemKey) { idx ->
                        val aspect = aspectForItem(idx)
                        Surface(
                            shape = RoundedCornerShape(2.dp),
                            color = Color.White,
                            shadowElevation = 6.dp,
                            border = BorderStroke(1.dp, c.hairline),
                            modifier = Modifier
                                .requiredWidth(zoomedPageWidthDp)
                                .aspectRatio(aspect)
                                .graphicsLayer {
                                    translationX = offsetXAnim.value
                                }
                                .pointerInput(isReduced, viewportWidthDp) {
                                    detectTapGestures(
                                        onTap = {
                                            if (scaleAnim.value > 1.05f) {
                                                resetZoom()
                                            } else {
                                                onTapPage()
                                            }
                                        },
                                        onDoubleTap = { tapCenter ->
                                            coroutineScope.launch {
                                                val targetScale = if (scaleAnim.value > 1.2f) 1f else 2.5f
                                                val targetMaxPanX = with(density) {
                                                    ((basePageWidthDp * targetScale - viewportWidthDp) / 2f)
                                                        .coerceAtLeast(0.dp)
                                                        .toPx()
                                                }
                                                if (isReduced) {
                                                    scaleAnim.snapTo(targetScale)
                                                    offsetXAnim.snapTo(0f)
                                                } else {
                                                    val animSpec = spring<Float>(
                                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                                        stiffness = Spring.StiffnessMediumLow
                                                    )
                                                    launch { scaleAnim.animateTo(targetScale, animSpec) }
                                                    if (targetScale == 1f) {
                                                        launch { offsetXAnim.animateTo(0f, animSpec) }
                                                    } else {
                                                        val targetX = (size.width / 2f - tapCenter.x).coerceIn(-targetMaxPanX, targetMaxPanX)
                                                        launch { offsetXAnim.animateTo(targetX, animSpec) }
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                        ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            pageContent(idx)

                            Surface(
                                shape = CircleShape,
                                color = if (isScannerMode) scanAccentSoft.copy(alpha = 0.94f) else c.sheetSurface.copy(alpha = 0.92f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isScannerMode) scanAccent.copy(alpha = 0.5f) else c.hairline
                                ),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = "${idx + 1} / $itemCount",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    fontWeight = if (isScannerMode) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isScannerMode) scanAccentInk else c.inkPrimary,
                                    modifier = Modifier.padding(horizontal = StudioSpacing.sm, vertical = StudioSpacing.xs)
                                )
                            }
                        }
                    }
                }
            }

            if (scaleAnim.value > 1.05f) {
                Surface(
                    shape = CircleShape,
                    color = c.accentPress,
                    shadowElevation = if (c.isDark) 0.dp else 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = StudioSpacing.lg, end = StudioSpacing.lg)
                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                        .clip(CircleShape)
                        .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = { resetZoom() })
                ) {
                    Text(
                        text = "${String.format(java.util.Locale.US, "%.1f", scaleAnim.value)}× · Reset",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        fontWeight = FontWeight.SemiBold,
                        color = if (c.isDark) c.paperCanvas else Color.White,
                        modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm)
                    )
                }
            }
        }
        }
    }

    @Composable
    private fun DocumentAllPagesVerticalPreview(
        docInfo: PageRenderer.DocumentInfo,
        selectedPageIndices: List<Int>,
        outputPageCount: Int,
        options: PrintJobOptions,
        secondaryIdBackBitmap: Bitmap?,
        listState: LazyListState,
        onTapDocument: () -> Unit,
        onZoomChanged: (Boolean) -> Unit = {},
        modifier: Modifier = Modifier
    ) {
        val c = StudioPalette.current
        val paperAspect = previewAspectRatio(options.paperSize, options.orientation)
        val neutralOptions = remember(options) {
            options.copy(brightness = 0, contrast = 0, saturation = 0)
        }
        val toneFilter = remember(options.colorMode, options.brightness, options.contrast, options.saturation) {
            buildPreviewColorFilter(options)
        }
        val pageBitmaps = remember(docInfo, selectedPageIndices, neutralOptions, secondaryIdBackBitmap) {
            mutableStateMapOf<Int, Bitmap>()
        }

        UnifiedStagePreview(
            itemCount = outputPageCount,
            listState = listState,
            isScannerMode = false,
            itemKey = { it },
            aspectForItem = { paperAspect },
            onTapPage = onTapDocument,
            onZoomChanged = onZoomChanged,
            modifier = modifier
        ) { idx ->
            val cached = pageBitmaps[idx]
            val bitmap by produceState<Bitmap?>(
                initialValue = cached,
                docInfo,
                selectedPageIndices,
                idx,
                neutralOptions,
                secondaryIdBackBitmap
            ) {
                if (pageBitmaps[idx] == null && selectedPageIndices.isNotEmpty()) {
                    val rendered = withContext(Dispatchers.IO) {
                        runCatching {
                            PageRenderer.renderComposedPageBitmap(
                                info = docInfo,
                                selectedPageIndices = selectedPageIndices,
                                outputPageIndex = idx,
                                options = neutralOptions,
                                maxEdgePx = 1400,
                                secondaryIdBackBitmap = secondaryIdBackBitmap
                            )
                        }.getOrNull()
                    }
                    if (rendered != null) {
                        pageBitmaps[idx] = rendered
                        value = rendered
                    }
                }
            }

            val pageBmp = bitmap
            if (pageBmp != null) {
                Image(
                    bitmap = pageBmp.asImageBitmap(),
                    contentDescription = "Page ${idx + 1} of $outputPageCount",
                    contentScale = ContentScale.Fit,
                    colorFilter = toneFilter,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(
                    color = c.accentPress,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }

    @Composable
    private fun StageScanBedAnimation(
        phaseText: String,
        modifier: Modifier = Modifier
    ) {
        val c = StudioPalette.current
        val context = LocalContext.current
        val isReduced = remember(context) { context.isReducedMotionEnabled() }
        val sweepFraction = if (isReduced) {
            0.45f
        } else {
            val transition = rememberInfiniteTransition(label = "scan_bed_sweep")
            transition.animateFloat(
                initialValue = 0.08f,
                targetValue = 0.92f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1600, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "scan_beam_y"
            ).value
        }

        Column(
            modifier = modifier.padding(horizontal = StudioSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
        ) {
            Surface(
                shape = RoundedCornerShape(StudioPalette.CardRadius),
                color = c.sheetSurface,
                border = BorderStroke(1.dp, c.hairline),
                shadowElevation = if (c.isDark) 0.dp else 4.dp,
                modifier = Modifier
                    .heightIn(max = 220.dp)
                    .aspectRatio(0.74f)
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val bedHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
                    val beamHeightDp = 44.dp
                    val beamHeightPx = with(LocalDensity.current) { beamHeightDp.toPx() }
                    val travelPx = (bedHeightPx - beamHeightPx).coerceAtLeast(0f)

                    // Subtle document skeleton lines inside the flatbed preview
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(StudioSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        repeat(6) { idx ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(if (idx == 0) 0.55f else if (idx == 5) 0.7f else 1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(c.hairline.copy(alpha = 0.55f))
                            )
                        }
                    }

                    // Moving flatbed scan beam
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(beamHeightDp)
                            .graphicsLayer {
                                translationY = travelPx * sweepFraction
                            }
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        c.scanAccent.copy(alpha = 0.22f),
                                        c.scanAccent,
                                        c.scanAccent.copy(alpha = 0.22f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
            }

            Text(
                text = phaseText,
                style = MaterialTheme.typography.bodySmall,
                color = c.inkMuted,
                textAlign = TextAlign.Center
            )
        }
    }

    /** Real-time printer carriage & progressive ink-reveal on the selected paper size while printing. */
    @Composable
    private fun StageRealtimePrinterPreview(
        docInfo: PageRenderer.DocumentInfo,
        selectedPageIndices: List<Int>,
        outputPageCount: Int,
        options: PrintJobOptions,
        secondaryIdBackBitmap: Bitmap?,
        jobState: JobState,
        modifier: Modifier = Modifier
    ) {
        val c = StudioPalette.current
        val isReduced = isReducedMotion()
        val density = LocalDensity.current
        val paperAspect = previewAspectRatio(options.paperSize, options.orientation)
        val neutralOptions = remember(options) {
            options.copy(brightness = 0, contrast = 0, saturation = 0)
        }
        val toneFilter = remember(options.colorMode, options.brightness, options.contrast, options.saturation) {
            buildPreviewColorFilter(options)
        }

        val maxPageIdx = (outputPageCount - 1).coerceAtLeast(0)
        val activePageIndex = when (jobState) {
            is JobState.Sending -> (jobState.page - 1).coerceIn(0, maxPageIdx)
            is JobState.PrinterProcessing -> (jobState.pagesCompleted ?: 0).coerceIn(0, maxPageIdx)
            else -> 0
        }

        val pageBitmap by produceState<Bitmap?>(
            initialValue = null,
            docInfo,
            selectedPageIndices,
            activePageIndex,
            neutralOptions,
            secondaryIdBackBitmap
        ) {
            if (selectedPageIndices.isNotEmpty()) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        PageRenderer.renderComposedPageBitmap(
                            info = docInfo,
                            selectedPageIndices = selectedPageIndices,
                            outputPageIndex = activePageIndex,
                            options = neutralOptions,
                            maxEdgePx = 1200,
                            secondaryIdBackBitmap = secondaryIdBackBitmap
                        )
                    }.getOrNull()
                }
            }
        }

        val idlePassFraction = if (isReduced) {
            0.35f
        } else {
            val idleTransition = rememberInfiniteTransition(label = "printer_processing_pass")
            idleTransition.animateFloat(
                initialValue = 0.08f,
                targetValue = 0.92f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 2200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "printer_processing_y"
            ).value
        }

        val targetPassY = when (jobState) {
            is JobState.Preparing -> 0.03f
            is JobState.Sending -> jobState.progress.coerceIn(0.02f, 1f)
            is JobState.PrinterProcessing -> {
                val p = jobState.progress
                val completed = jobState.pagesCompleted
                val total = jobState.totalPages
                when {
                    p != null -> p.coerceIn(0.02f, 1f)
                    completed != null && total != null && total > 0 ->
                        (completed.toFloat() / total.toFloat()).coerceIn(0.05f, 1f)
                    else -> idlePassFraction
                }
            }
            else -> 1f
        }

        val animatedPassY by animateFloatAsState(
            targetValue = targetPassY,
            animationSpec = if (isReduced) snap() else tween(durationMillis = 180, easing = LinearEasing),
            label = "print_head_y"
        )

        val carriageXFraction = if (isReduced || jobState is JobState.Preparing) {
            0.5f
        } else {
            val carriageTransition = rememberInfiniteTransition(label = "print_carriage_sweep")
            carriageTransition.animateFloat(
                initialValue = 0.0f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 620, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "print_carriage_x"
            ).value
        }

        val headColor = if (jobState is JobState.PrinterProcessing) c.readyPine else c.accentPress
        var sheetWidthPx by remember { mutableIntStateOf(0) }
        var sheetHeightPx by remember { mutableIntStateOf(0) }
        val carriageWidthDp = 38.dp
        val carriageHeightDp = 14.dp
        val carriageWidthPx = with(density) { carriageWidthDp.toPx() }
        val carriageHeightPx = with(density) { carriageHeightDp.toPx() }

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Realistic printer chassis / paper-feed lip with status LED
            Surface(
                shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp),
                color = Color(0xFF232528),
                border = BorderStroke(1.dp, Color(0xFF3A3D42)),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(22.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF303338), Color(0xFF1D1F23))
                            )
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(headColor)
                    )
                    // Recessed paper-feed slot with left/right pinch rollers
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(0.78f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                            .background(Color(0xFF0E0F11))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(2) {
                                Box(
                                    modifier = Modifier
                                        .width(12.dp)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF4B5058))
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
            Surface(
                shape = RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp),
                color = Color.White,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, c.hairline),
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(paperAspect, matchHeightConstraintsFirst = true)
                    .graphicsLayer {
                        if (!isReduced) {
                            rotationX = 6f
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                            cameraDistance = 12f * density.density
                        }
                    }
                    .onSizeChanged {
                        sheetWidthPx = it.width
                        sheetHeightPx = it.height
                    }
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val bmp = pageBitmap
                    if (bmp != null) {
                        // Unprinted blueprint preview ahead of the printhead
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            colorFilter = toneFilter,
                            alpha = 0.14f,
                            modifier = Modifier.fillMaxSize()
                        )
                        // Inked portion already printed above the printhead pass line
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Printing page ${activePageIndex + 1} of $outputPageCount",
                            contentScale = ContentScale.Fit,
                            colorFilter = toneFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    clipRect(
                                        left = 0f,
                                        top = 0f,
                                        right = size.width,
                                        bottom = size.height * animatedPassY.coerceIn(0f, 1f)
                                    ) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                        )
                    } else {
                        CircularProgressIndicator(
                            color = headColor,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Top paper-exit shadow where sheet emerges from printer slot
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(10.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.14f), Color.Transparent)
                                )
                            )
                    )

                    // Active metallic carriage guide rail + multi-part printhead + nozzle glow
                    if (sheetHeightPx > 0 && sheetWidthPx > 0) {
                        val yPx = (sheetHeightPx * animatedPassY.coerceIn(0f, 1f))
                            .coerceIn(0f, (sheetHeightPx - carriageHeightPx).coerceAtLeast(0f))
                        val xTravelPx = (sheetWidthPx - carriageWidthPx).coerceAtLeast(0f)

                        // Soft nozzle ink-spray glow along the active print pass
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .height(14.dp)
                                .graphicsLayer {
                                    translationY = (yPx + carriageHeightPx * 0.35f).coerceAtLeast(0f)
                                }
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            headColor.copy(alpha = 0.24f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )

                        // Metallic brushed-steel carriage guide rod
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .height(3.dp)
                                .graphicsLayer {
                                    translationY = yPx + (carriageHeightPx / 2f) - 1.5f
                                }
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color(0xFFD2D6DC).copy(alpha = 0.85f),
                                            Color(0xFF7B818B).copy(alpha = 0.85f)
                                        )
                                    )
                                )
                        )

                        // Multi-part printhead carriage block moving left <-> right across the paper
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = Color(0xFF1F2124),
                            border = BorderStroke(1.dp, Color(0xFF4B5058)),
                            shadowElevation = 3.dp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .width(carriageWidthDp)
                                .height(carriageHeightDp)
                                .graphicsLayer {
                                    translationX = xTravelPx * carriageXFraction
                                    translationY = yPx
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 4.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val inkColors = if (options.colorMode == ColorMode.MONOCHROME) {
                                    listOf(Color(0xFF9AA0A6), Color(0xFF6B7075), Color(0xFF3C4043), headColor)
                                } else {
                                    listOf(Color(0xFF00B4D8), Color(0xFFE63946), Color(0xFFF4A261), Color(0xFF1D1F22))
                                }
                                inkColors.forEach { ink ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(1.dp))
                                            .background(ink)
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = c.sheetSurface.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, c.hairline),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "${options.paperSize.label} · ${activePageIndex + 1}/$outputPageCount",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = c.inkPrimary,
                            modifier = Modifier.padding(horizontal = StudioSpacing.sm, vertical = StudioSpacing.xs)
                        )
                    }
                }
            }
            }
        }
    }

    @Composable
    private fun SheetMetaRow(label: String, value: String) {
        val c = StudioPalette.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = c.inkMuted
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.tabular(),
                fontWeight = FontWeight.Medium,
                color = c.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    @Composable
    private fun SheetCircleAction(
        label: String,
        active: Boolean,
        onClick: () -> Unit,
        activeColorSoft: Color? = null,
        activeColorInk: Color? = null,
        activeBorderColor: Color? = null,
        icon: @Composable (Color) -> Unit
    ) {
        val c = StudioPalette.current
        val isReduced = isReducedMotion()
        val haptic = LocalHapticFeedback.current
        val defaultSoft = activeColorSoft ?: c.accentPressSoft
        val defaultInk = activeColorInk ?: c.accentPressInk
        val defaultBorder = activeBorderColor ?: c.accentPress.copy(alpha = 0.45f)
        val bg by animateColorAsState(
            targetValue = if (active) defaultSoft else c.matteWell,
            animationSpec = if (isReduced) snap() else tween(StudioMotion.QuickDurationMs),
            label = "action-bg"
        )
        val fg by animateColorAsState(
            targetValue = if (active) defaultInk else c.inkPrimary,
            animationSpec = if (isReduced) snap() else tween(StudioMotion.QuickDurationMs),
            label = "action-fg"
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .bouncyClickable(targetScale = 0.94f, role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = bg,
                border = if (active) BorderStroke(1.dp, defaultBorder) else null,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    icon(fg)
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = fg
            )
        }
    }

    @Composable
    private fun HeaderIconButton(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        icon: @Composable () -> Unit
    ) {
        val c = StudioPalette.current
        val shape = RoundedCornerShape(StudioPalette.ControlRadius)
        Surface(
            shape = shape,
            color = c.sheetSurface,
            border = BorderStroke(1.dp, c.hairline),
            modifier = modifier
                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                .clip(shape)
                .bouncyClickable(targetScale = 0.96f, role = Role.Button, onClick = onClick)
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                    .padding(horizontal = StudioSpacing.sm, vertical = StudioSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                icon()
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = c.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun EmptyPrinterState(
        isScanning: Boolean,
        onAddManual: () -> Unit
    ) {
        val c = StudioPalette.current
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
        ) {
            StudioEmptyState(
                title = if (isScanning) "Searching Local Network" else "No Printers Detected",
                message = "Connect phone and printer to the same Wi-Fi network, or add a printer by IP address.",
                icon = { tint ->
                    if (isScanning) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = c.accentPress,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        StudioIcons.Printer(tint = tint, size = 24.dp)
                    }
                },
                actionLabel = "Add Printer Manually",
                onAction = onAddManual
            )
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
        val c = StudioPalette.current
        val isReduced = isReducedMotion()
        val haptic = LocalHapticFeedback.current

        StudioCard {
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
                if (selected == null) {
                    EmptyPrinterState(
                        isScanning = isScanning,
                        onAddManual = onAddManual
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                            .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                            .bouncyClickable(
                                enabled = printers.size > 1,
                                targetScale = 0.985f,
                                onClick = onToggleExpand
                            ),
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
                                    .size(40.dp)
                                    .background(c.accentPressSoft, RoundedCornerShape(StudioPalette.BadgeRadius))
                            ) {
                                StudioIcons.Printer(tint = c.accentPress, size = 20.dp)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = selected.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = c.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${selected.host} · ${selected.transport.label} · ${selected.discoverySource}",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = c.inkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (printers.size > 1) {
                            val chevronRot by animateFloatAsState(
                                targetValue = if (expanded) 180f else 0f,
                                animationSpec = if (isReduced) snap() else StudioMotion.settleSpring(),
                                label = "printer_switcher_chevron"
                            )
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = c.accentPressSoft,
                                border = BorderStroke(1.dp, c.accentPress.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .padding(start = StudioSpacing.sm)
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.xs)
                                ) {
                                    Text(
                                        text = if (expanded) "Hide (${printers.size})" else "Switch (${printers.size})",
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        color = c.accentPressInk
                                    )
                                    Box(modifier = Modifier.graphicsLayer { rotationZ = chevronRot }) {
                                        StudioIcons.Chevron(tint = c.accentPressInk, pointRight = false, size = 11.dp)
                                    }
                                }
                            }
                        }
                    }

                    val caps = selected.capabilities
                    if (caps != null) {
                        val (friendlyStatus, statusTone) = when (caps.state.trim().lowercase()) {
                            "idle" -> "Ready to Print" to StudioBadgeTone.Ready
                            "processing" -> "Printing" to StudioBadgeTone.Accent
                            "stopped" -> "Attention Required" to StudioBadgeTone.Alert
                            else -> caps.state.replaceFirstChar { it.uppercase() } to StudioBadgeTone.Neutral
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StudioStatusBadge(text = friendlyStatus, tone = statusTone)
                            CapabilityTag(if (caps.duplexSupported) "Two-sided Auto" else "Single-sided")
                            CapabilityTag(if (caps.colorSupported) "Color" else "B&W Only")
                            CapabilityTag(if (selected.isUsb) "USB OTG" else "Wi-Fi")
                            if (caps.maxCopies > 1) {
                                CapabilityTag("Max ${caps.maxCopies} copies")
                            }
                        }
                        if (caps.inkSupplies.isNotEmpty()) {
                            InkLevelStrip(caps.inkSupplies)
                        }
                    }

                    AnimatedVisibility(
                        visible = expanded && printers.size > 1,
                        enter = if (isReduced) fadeIn(snap()) else fadeIn(tweenSpec()) + expandVertically(StudioMotion.settleSpring()),
                        exit = if (isReduced) fadeOut(snap()) else fadeOut(tweenSpec()) + shrinkVertically(StudioMotion.settleSpring())
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(color = c.hairline)
                            StudioSectionLabel(text = "Available Printers")
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                printers.forEach { p ->
                                    val isCurrent = p.id == selected.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                            .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                            .background(if (isCurrent) c.matteWell else Color.Transparent)
                                            .bouncyClickable(targetScale = 0.97f) { onSelectPrinter(p) }
                                            .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = p.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = c.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${AddPrintersActivity.formatHostPort(p.host, p.port)} · ${p.transport.label}",
                                                style = MaterialTheme.typography.labelSmall.tabular(),
                                                color = c.inkMuted
                                            )
                                        }
                                        if (isCurrent) {
                                            StudioStatusBadge(text = "Active", tone = StudioBadgeTone.Ready)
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

    private fun <T> tweenSpec() = androidx.compose.animation.core.tween<T>(
        durationMillis = StudioMotion.StandardDurationMs,
        easing = StudioMotion.EaseOutExpo
    )

    @Composable
    private fun CapabilityTag(text: String) {
        val c = StudioPalette.current
        Box(
            modifier = Modifier
                .background(c.paperCanvas, RoundedCornerShape(StudioPalette.BadgeRadius))
                .border(1.dp, c.hairline, RoundedCornerShape(StudioPalette.BadgeRadius))
                .padding(horizontal = StudioSpacing.sm, vertical = StudioSpacing.xs)
        ) {
            Text(text = text, style = MaterialTheme.typography.labelSmall.tabular(), color = c.inkMuted)
        }
    }

    @Composable
    private fun InkLevelStrip(supplies: List<InkSupply>) {
        val c = StudioPalette.current
        val isReduced = isReducedMotion()
        val haptic = LocalHapticFeedback.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.paperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
                .border(1.dp, c.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
        ) {
            supplies.take(6).forEach { ink ->
                val swatch = ink.colorHex?.let { Color(it) } ?: c.inkPrimary
                val level = ink.levelPercent.coerceIn(0, 100)
                val pctLabel = if (ink.levelPercent < 0) "--" else "$level%"
                val isLow = ink.levelPercent in 0..15
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = ink.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLow) c.alertVenetian else c.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val animatedFraction by animateFloatAsState(
                        targetValue = if (ink.levelPercent < 0) 0.5f else (level / 100f),
                        animationSpec = if (isReduced) snap() else StudioMotion.settleSpring(),
                        label = "ink-fill"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(c.sheetSurface)
                            .border(0.5.dp, c.hairline, RoundedCornerShape(2.dp))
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
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = if (isLow) c.alertVenetian else c.inkSubtle,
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
        previewBitmap: Bitmap? = null,
        previewLoading: Boolean = false,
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
        val c = StudioPalette.current
        var showZoomInspect by remember { mutableStateOf(false) }
        var dragAccumulator by remember { mutableFloatStateOf(0f) }

        val isDuplex = options.duplexMode != DuplexMode.SIMPLEX
        val currentSheet = (pageIndex / 2) + 1
        val totalSheets = (outputPageCount + 1) / 2
        val isFrontSide = (pageIndex % 2 == 0)
        val sideTitle = if (isFrontSide) "Front Side" else "Back Side"

        StudioCard {
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
                // Header & Action Bar
                Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)) {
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
                                color = c.inkPrimary,
                                maxLines = 1,
                                modifier = if (docInfo != null) Modifier.basicMarquee() else Modifier
                            )
                            Text(
                                text = when {
                                    docLoading -> "Loading selected file..."
                                    docInfo != null -> {
                                        val pCount = "${docInfo.pageCount} page${if (docInfo.pageCount != 1) "s" else ""}"
                                        val pSize = options.paperSize.label
                                        val pOrient = options.orientation.label
                                        val pLayout = if (options.layoutMode != PageLayoutMode.STANDARD) " · ${options.layoutMode.label}" else ""
                                        "$pCount · $pSize ($pOrient)$pLayout"
                                    }
                                    else -> "Supports PDF, Office (Word, Excel, PPT), Web Pages & Photos"
                                },
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = c.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (docInfo != null) {
                            Spacer(Modifier.width(StudioSpacing.sm))
                            StudioIconButton(
                                onClick = onClearDocument,
                                contentDescription = "Clear selected document",
                                containerColor = c.paperCanvas,
                                borderColor = c.hairline
                            ) {
                                StudioIcons.Close(tint = c.inkMuted, size = 16.dp)
                            }
                        }
                    }

                    if (docInfo != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isImageDoc = docInfo.kind == PageRenderer.SourceKind.IMAGE
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                color = c.paperCanvas,
                                border = BorderStroke(1.dp, c.hairline),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                    .bouncyClickable(
                                        targetScale = 0.96f,
                                        role = Role.Button,
                                        onClick = if (isImageDoc) onPickPhoto else onPickAnyFile
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isImageDoc) {
                                        StudioIcons.PhotoFrame(tint = c.inkPrimary, size = 15.dp)
                                    } else {
                                        StudioIcons.Folder(tint = c.inkPrimary, size = 15.dp)
                                    }
                                    Text(
                                        text = if (isImageDoc) "Change Photo" else "Change File",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = c.inkPrimary
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                color = c.paperCanvas,
                                border = BorderStroke(1.dp, c.hairline),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                    .bouncyClickable(targetScale = 0.96f, role = Role.Button, onClick = onOpenWebDialog)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StudioIcons.Globe(tint = c.inkPrimary, size = 15.dp)
                                    Text(
                                        text = "Web URL",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = c.inkPrimary
                                    )
                                }
                            }

                            val normRot = ((options.rotationDegrees % 360) + 360) % 360
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                color = if (normRot != 0) c.accentPressSoft else c.paperCanvas,
                                border = BorderStroke(1.dp, if (normRot != 0) c.accentPress.copy(alpha = 0.45f) else c.hairline),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                                    .bouncyClickable(targetScale = 0.96f, role = Role.Button, onClick = onRotate)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StudioIcons.Rotate(
                                        tint = if (normRot != 0) c.accentPressInk else c.inkPrimary,
                                        size = 15.dp
                                    )
                                    Text(
                                        text = if (normRot != 0) "Rotate $normRot°" else "Rotate",
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        color = if (normRot != 0) c.accentPressInk else c.inkPrimary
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
                        color = c.alertVenetianSoft,
                        border = BorderStroke(1.dp, c.alertVenetian.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = err.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = c.alertVenetian
                            )
                            Text(
                                text = err.explanation,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.inkPrimary
                            )
                            if (err.actionHint.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = c.paperCanvas,
                                    border = BorderStroke(1.dp, c.hairline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = StudioSpacing.sm, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "What to do:",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.accentPressInk
                                        )
                                        Text(
                                            text = err.actionHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.inkPrimary,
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
                        .background(c.matteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                        .border(1.dp, c.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                        .padding(horizontal = StudioSpacing.sm, vertical = StudioSpacing.md)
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
                            verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                            modifier = Modifier.padding(vertical = StudioSpacing.xl)
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = c.accentPress)
                            Text("Preparing file...", style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
                        }
                    } else if (docInfo == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                            modifier = Modifier.padding(vertical = StudioSpacing.lg, horizontal = StudioSpacing.sm)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(56.dp)
                                    .background(c.paperCanvas, CircleShape)
                                    .border(1.dp, c.hairline, CircleShape)
                            ) {
                                StudioIcons.Document(tint = c.accentPress, size = 28.dp)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(StudioSpacing.xs)
                            ) {
                                Text(
                                    text = "Choose Document or Photo",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.inkPrimary
                                )
                                Text(
                                    text = "Select a PDF, Office doc (Word, Excel, PPT), photo, or web page to preview",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.inkMuted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.widthIn(max = 280.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                            ) {
                                PickerButton(
                                    label = "Files",
                                    onClick = onPickAnyFile,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    StudioIcons.Folder(tint = c.inkPrimary, size = 18.dp)
                                }
                                PickerButton(
                                    label = "Photos",
                                    onClick = onPickPhoto,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    StudioIcons.PhotoFrame(tint = c.inkPrimary, size = 18.dp)
                                }
                                PickerButton(
                                    label = "Web URL",
                                    onClick = onOpenWebDialog,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    StudioIcons.Globe(tint = c.inkPrimary, size = 18.dp)
                                }
                            }
                        }
                    } else if (outputPageCount <= 0) {
                        Text(
                            text = "No pages match page range \"${options.pageRangeSpec}\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.alertVenetian,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = StudioSpacing.xl)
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
                            color = c.matteWell,
                            border = BorderStroke(1.dp, c.hairline),
                            modifier = Modifier
                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                .bouncyClickable(targetScale = 0.96f, role = Role.Button) {
                                    if (previewBitmap != null && !previewBitmap.isRecycled) {
                                        showZoomInspect = true
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StudioIcons.Eye(tint = c.inkMuted, size = 14.dp)
                                Text(
                                    text = "Inspect & Zoom",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.inkPrimary
                                )
                            }
                        }

                        val isMonoPreview = options.colorMode == ColorMode.MONOCHROME
                        val hasBcsPreview = options.brightness != 0 || options.contrast != 0 || options.saturation != 0
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isMonoPreview || hasBcsPreview) {
                                StudioStatusBadge(
                                    text = if (isMonoPreview) "Mono" else "Tuned",
                                    tone = StudioBadgeTone.Accent,
                                    leadingDot = false
                                )
                            }
                            Text(
                                text = when {
                                    options.borderless -> "Full Bleed Borderless"
                                    options.fitToPage -> "Safe Margins (3.5mm)"
                                    else -> "Fill Printable Area"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = c.inkMuted
                            )
                        }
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
                            border = BorderStroke(1.dp, c.hairline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = c.inkPrimary,
                                disabledContentColor = c.inkSubtle
                            ),
                            contentPadding = PaddingValues(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                            modifier = Modifier
                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                .pressDamp(0.96f)
                        ) {
                            StudioIcons.Chevron(
                                tint = if (pageIndex > 0) c.inkPrimary else c.inkSubtle,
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
                                    "Sheet $currentSheet of $totalSheets · $sideTitle"
                                } else {
                                    val unit = if (options.layoutMode == PageLayoutMode.STANDARD) "Page" else "Sheet"
                                    "$unit ${pageIndex + 1} of $outputPageCount"
                                },
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                fontWeight = FontWeight.SemiBold,
                                color = c.inkPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (canFlip) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = c.accentPressSoft,
                                    border = BorderStroke(1.dp, c.accentPress.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .padding(top = StudioSpacing.xs)
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.96f, role = Role.Button, onClick = onFlipSide)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                            .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.xs),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.xs)
                                    ) {
                                        StudioIcons.Rotate(tint = c.accentPressInk, size = 12.dp)
                                        Text(
                                            text = "Flip to ${if (isFrontSide) "Back" else "Front"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.accentPressInk
                                        )
                                    }
                                }
                            } else if (isDuplex) {
                                Text(
                                    text = "Total ${docInfo.pageCount} pages",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = c.inkMuted
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onNextPage,
                            enabled = pageIndex < outputPageCount - 1,
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            border = BorderStroke(1.dp, c.hairline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = c.inkPrimary,
                                disabledContentColor = c.inkSubtle
                            ),
                            contentPadding = PaddingValues(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                            modifier = Modifier
                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                .pressDamp(0.96f)
                        ) {
                            Text("Next")
                            Spacer(Modifier.width(4.dp))
                            StudioIcons.Chevron(
                                tint = if (pageIndex < outputPageCount - 1) c.inkPrimary else c.inkSubtle,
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
                            .background(c.paperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
                            .border(1.dp, c.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                            .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ID Back Side",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.inkPrimary
                            )
                            Text(
                                text = if (secondaryIdBackBitmap != null) {
                                    "Back photo attached (${secondaryIdBackBitmap.width}×${secondaryIdBackBitmap.height})"
                                } else {
                                    "Uses page 2 if present, or pick a separate photo"
                                },
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = c.inkMuted
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StudioSecondaryButton(
                                label = "Back Photo",
                                onClick = onPickIdBackPhoto
                            )
                            if (secondaryIdBackBitmap != null) {
                                TextButton(
                                    onClick = onClearIdBackPhoto,
                                    modifier = Modifier.defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                ) {
                                    Text("Clear", color = c.alertVenetian)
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
        val c = StudioPalette.current
        Surface(
            shape = RoundedCornerShape(StudioPalette.ControlRadius),
            color = c.paperCanvas,
            border = BorderStroke(1.dp, c.hairline),
            modifier = modifier
                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .bouncyClickable(targetScale = 0.96f, role = Role.Button, onClick = onClick)
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                    .padding(vertical = StudioSpacing.sm, horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                icon()
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = c.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    private fun buildPreviewColorFilter(options: PrintJobOptions): ColorFilter? {
        val bcs = PageRenderer.buildColorAdjustmentArray(
            brightness = options.brightness,
            contrast = options.contrast,
            saturation = options.saturation
        )
        val isMono = options.colorMode == ColorMode.MONOCHROME
        if (bcs == null && !isMono) return null
        val matrix = if (isMono) {
            ColorMatrix().apply {
                setToSaturation(0f)
                if (bcs != null) timesAssign(ColorMatrix(bcs))
            }
        } else {
            ColorMatrix(bcs!!)
        }
        return ColorFilter.colorMatrix(matrix)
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
        val c = StudioPalette.current
        val density = LocalDensity.current
        val isReduced = isReducedMotion()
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
                if (isReduced) {
                    curlAnim.snapTo(1f)
                } else {
                    curlAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = 0.82f,
                            stiffness = 280f
                        )
                    )
                }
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
                                                c.inkPrimary.copy(alpha = shadowAlpha),
                                                c.inkPrimary.copy(alpha = shadowAlpha * 0.3f),
                                                Color.Transparent
                                            )
                                        } else {
                                            listOf(
                                                Color.Transparent,
                                                c.inkPrimary.copy(alpha = shadowAlpha * 0.3f),
                                                c.inkPrimary.copy(alpha = shadowAlpha)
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
                                                c.inkPrimary.copy(alpha = 0.32f * lift),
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
                                        drawRect(StudioPalette.Light.sheetSurface.copy(alpha = 0.92f))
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
        val c = StudioPalette.current
        Surface(
            shape = RoundedCornerShape(2.dp),
            color = Color.White,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, c.hairline),
            modifier = modifier
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (bitmap != null && !bitmap.isRecycled) {
                    val liveColorFilter = remember(
                        options.colorMode,
                        options.brightness,
                        options.contrast,
                        options.saturation
                    ) {
                        buildPreviewColorFilter(options)
                    }
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Sheet ${pageIndex + 1} preview",
                        contentScale = ContentScale.Fit,
                        colorFilter = liveColorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        if (previewLoading) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = c.accentPress)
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
                                color = c.accentPress.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(1.dp)
                            )
                    )
                }

                if (previewLoading && bitmap != null) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = c.accentPress,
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

            val c = StudioPalette.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .dialogEntrance(initialScale = 0.96f, durationMillis = 240)
                    .background(c.matteWell.copy(alpha = 0.98f))
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = docInfo.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = c.inkPrimary,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Text(
                            text = if (isDuplex && outputPageCount > 1) {
                                "Sheet $currentSheet of $totalSheets · ${if (isFront) "Front Side" else "Back Side"} (Page ${pageIndex + 1})"
                            } else {
                                "Page ${pageIndex + 1} of $outputPageCount · ${options.paperSize.label} ${options.orientation.label}"
                            },
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = c.inkMuted
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (scaleAnim.value > 1.05f) {
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = c.accentPress,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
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
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.xs)
                                ) {
                                    Text(
                                        text = "${(scaleAnim.value * 100).roundToInt()}% Reset",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = if (c.isDark) c.paperCanvas else c.sheetSurface
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            border = BorderStroke(1.dp, c.hairline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.inkPrimary),
                            modifier = Modifier
                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                .pressDamp(0.96f)
                        ) {
                            StudioIcons.Close(tint = c.inkPrimary, size = 14.dp)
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
                        border = BorderStroke(1.dp, c.hairline),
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
                                val liveColorFilter = remember(
                                    options.colorMode,
                                    options.brightness,
                                    options.contrast,
                                    options.saturation
                                ) {
                                    buildPreviewColorFilter(options)
                                }
                                Image(
                                    bitmap = previewBitmap.asImageBitmap(),
                                    contentDescription = "Page ${pageIndex + 1} zoom preview",
                                    contentScale = ContentScale.Fit,
                                    colorFilter = liveColorFilter,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, color = c.accentPress)
                                }
                            }

                            if (options.fitToPage && !options.borderless) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(8.dp)
                                        .border(
                                            width = 1.dp,
                                            color = c.accentPress.copy(alpha = 0.25f),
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
                        shape = RoundedCornerShape(StudioPalette.PillRadius),
                        color = c.sheetSurface,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, c.hairline),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 28.dp, start = StudioSpacing.lg, end = StudioSpacing.lg)
                            .wrapContentWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = StudioSpacing.sm, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onPrevPage,
                                enabled = pageIndex > 0,
                                shape = RoundedCornerShape(StudioPalette.SheetRadius),
                                border = BorderStroke(
                                    1.dp,
                                    if (pageIndex > 0) c.hairline else c.hairline.copy(alpha = 0.5f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = c.inkPrimary,
                                    disabledContentColor = c.inkSubtle.copy(alpha = 0.6f)
                                ),
                                contentPadding = PaddingValues(horizontal = StudioSpacing.md, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .pressDamp(0.96f)
                            ) {
                                StudioIcons.Chevron(
                                    tint = if (pageIndex > 0) c.inkPrimary else c.inkSubtle.copy(alpha = 0.6f),
                                    pointRight = false,
                                    size = 12.dp
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Prev")
                            }

                            Surface(
                                shape = RoundedCornerShape(StudioPalette.CardRadius),
                                color = c.matteWell,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${pageIndex + 1} / $outputPageCount",
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.inkPrimary
                                    )

                                    if (canFlip) {
                                        Surface(
                                            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                            color = c.accentPressSoft,
                                            border = BorderStroke(1.dp, c.accentPress.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                                .bouncyClickable(targetScale = 0.96f, onClick = onFlipSide)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                StudioIcons.Rotate(tint = c.accentPressInk, size = 11.dp)
                                                Text(
                                                    text = "Flip",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.accentPressInk
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = onNextPage,
                                enabled = pageIndex < outputPageCount - 1,
                                shape = RoundedCornerShape(StudioPalette.SheetRadius),
                                border = BorderStroke(
                                    1.dp,
                                    if (pageIndex < outputPageCount - 1) c.hairline else c.hairline.copy(alpha = 0.5f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = c.inkPrimary,
                                    disabledContentColor = c.inkSubtle.copy(alpha = 0.6f)
                                ),
                                contentPadding = PaddingValues(horizontal = StudioSpacing.md, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .pressDamp(0.96f)
                            ) {
                                Text("Next")
                                Spacer(Modifier.width(4.dp))
                                StudioIcons.Chevron(
                                    tint = if (pageIndex < outputPageCount - 1) c.inkPrimary else c.inkSubtle.copy(alpha = 0.6f),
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
        val c = StudioPalette.current

        Dialog(
            onDismissRequest = { if (!isLoading) onDismiss() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(StudioPalette.SheetRadius),
                color = c.sheetSurface,
                shadowElevation = 16.dp,
                border = BorderStroke(1.dp, c.hairline),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 440.dp)
                    .padding(StudioSpacing.lg)
                    .dialogEntrance(initialScale = 0.95f, durationMillis = 220)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(StudioSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)
                ) {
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
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                color = c.accentPressSoft,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    StudioIcons.Globe(tint = c.accentPressInk, size = 20.dp)
                                }
                            }
                            Column {
                                Text(
                                    text = "Print Web Page",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.inkPrimary
                                )
                                Text(
                                    text = "Convert live URL into printable pages",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.inkMuted
                                )
                            }
                        }

                        if (!isLoading) {
                            StudioIconButton(
                                onClick = onDismiss,
                                contentDescription = "Close web print dialog",
                                containerColor = c.paperCanvas,
                                borderColor = c.hairline
                            ) {
                                StudioIcons.Close(tint = c.inkMuted, size = 15.dp)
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
                            focusedBorderColor = c.accentPress,
                            unfocusedBorderColor = c.hairline,
                            focusedLabelColor = c.accentPress,
                            focusedTextColor = c.inkPrimary,
                            unfocusedTextColor = c.inkPrimary,
                            cursorColor = c.accentPress
                        ),
                        trailingIcon = {
                            if (!isLoading) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = c.paperCanvas,
                                    border = BorderStroke(1.dp, c.hairline),
                                    modifier = Modifier
                                        .padding(end = 4.dp)
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.94f) {
                                            val clipText = clipboardManager.getText()?.text?.trim()
                                            if (!clipText.isNullOrBlank()) {
                                                inputUrl = clipText
                                            }
                                        }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                            .padding(horizontal = 12.dp)
                                    ) {
                                        Text(
                                            text = "Paste",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = c.inkPrimary
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isLoading) {
                        Surface(
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            color = c.accentPressSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = c.accentPressInk,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = statusText.ifBlank { "Rendering web page..." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.accentPressInk
                                )
                            }
                        }
                    }

                    if (errorMessage != null && !isLoading) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.alertVenetian
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                    ) {
                        StudioSecondaryButton(
                            label = "Cancel",
                            onClick = onDismiss,
                            enabled = !isLoading,
                            modifier = Modifier.weight(1f)
                        )
                        StudioPrimaryButton(
                            label = "Preview & Print",
                            onClick = {
                                val url = inputUrl.trim()
                                if (url.isNotBlank()) onConvertUrl(url)
                            },
                            enabled = !isLoading && inputUrl.trim().isNotBlank(),
                            loading = isLoading,
                            modifier = Modifier.weight(1f)
                        )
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
    private fun PrintOptionsCard(
        options: PrintJobOptions,
        docInfo: PageRenderer.DocumentInfo?,
        selectedPageCount: Int,
        currentPageIndex: Int,
        printer: DiscoveredPrinter?,
        embedded: Boolean = false,
        onChange: (PrintJobOptions) -> Unit
    ) {
        val c = StudioPalette.current
        val isReduced = isReducedMotion()
        val haptic = LocalHapticFeedback.current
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

        val content: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)) {
                if (!embedded) {
                    // Copies Stepper (shown only when PrintOptionsCard is standalone)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val maxCopies = minOf(99, printer?.capabilities?.maxCopies ?: 99).coerceAtLeast(1)
                        Text("Print Setup", style = MaterialTheme.typography.titleMedium, color = c.inkPrimary)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                        ) {
                            Text("Copies", style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
                            StepperButton(
                                description = "Decrease copies",
                                enabled = options.copies > 1,
                                onClick = {
                                    if (options.copies > 1) onChange(options.copy(copies = options.copies - 1))
                                }
                            ) {
                                StudioIcons.Minus(
                                    tint = if (options.copies > 1) c.inkPrimary else c.inkSubtle,
                                    size = 15.dp
                                )
                            }
                            Text(
                                text = options.copies.toString(),
                                style = MaterialTheme.typography.titleMedium.tabular(),
                                color = c.inkPrimary,
                                modifier = Modifier.padding(horizontal = StudioSpacing.xs)
                            )
                            StepperButton(
                                description = "Increase copies",
                                enabled = options.copies < maxCopies,
                                onClick = {
                                    if (options.copies < maxCopies) onChange(options.copy(copies = options.copies + 1))
                                }
                            ) {
                                StudioIcons.Plus(
                                    tint = if (options.copies < maxCopies) c.inkPrimary else c.inkSubtle,
                                    size = 15.dp
                                )
                            }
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

                Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)) {
                    OptionStripLabel("Pages")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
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
                                    TextButton(
                                        onClick = {
                                            onChange(options.copy(pageRangeSpec = ""))
                                            showCustomInput = false
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    ) {
                                        Text("Reset", color = c.accentPressInk, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = c.accentPress,
                                unfocusedBorderColor = c.hairline,
                                errorBorderColor = c.alertVenetian,
                                focusedTextColor = c.inkPrimary,
                                unfocusedTextColor = c.inkPrimary
                            ),
                            modifier = Modifier.fillMaxWidth().padding(top = StudioSpacing.xs)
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
                StudioSegmentedControl(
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
                StudioSegmentedControl(
                    items = duplexChoices,
                    selectedItem = options.duplexMode,
                    onSelect = { onChange(options.copy(duplexMode = it)) },
                    labelProvider = { it.label }
                )
                if (printer?.capabilities?.duplexSupported == false) {
                    Text(
                        text = "${printer.name} supports single-sided printing only (no auto-duplex hardware).",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.inkMuted
                    )
                } else if ((docInfo?.pageCount ?: 0) == 1) {
                    Text(
                        text = "Document has 1 page (two-sided printing applies to multi-page documents).",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.inkMuted
                    )
                }

                // 3. Layout
                OptionStripLabel("Layout")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                ) {
                    PageLayoutMode.entries.forEach { mode ->
                        OptionChip(
                            label = mode.label,
                            selected = options.layoutMode == mode,
                            onClick = { onChange(options.copy(layoutMode = mode)) }
                        )
                    }
                }

                HorizontalDivider(color = c.hairline)

                // 4. More Options Collapsible Header (Progressive Disclosure)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                        .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                        .bouncyClickable(targetScale = 0.98f) { moreOptionsExpanded = !moreOptionsExpanded }
                        .padding(vertical = StudioSpacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                        ) {
                            Text(
                                text = "More Options",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = c.inkPrimary
                            )
                            if (hasCustomMoreOptions) {
                                StudioStatusBadge(
                                    text = "Customized",
                                    tone = StudioBadgeTone.Accent,
                                    leadingDot = false
                                )
                            }
                        }
                        val scalingSummary = when {
                            options.borderless -> "Borderless"
                            options.fitToPage -> "Safe Margins"
                            else -> "Fill Sheet"
                        }
                        Text(
                            text = "${options.paperSize.label} · ${options.mediaType.label} · $scalingSummary · ${options.quality.label}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = c.inkMuted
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
                            color = c.accentPressInk
                        )
                        val rotationAngle by animateFloatAsState(
                            targetValue = if (moreOptionsExpanded) 180f else 0f,
                            animationSpec = if (isReduced) snap() else StudioMotion.settleSpring(),
                            label = "more_options_chevron"
                        )
                        Box(modifier = Modifier.graphicsLayer { rotationZ = rotationAngle }) {
                            StudioIcons.Chevron(tint = c.accentPressInk, pointRight = false, size = 12.dp)
                        }
                    }
                }

                AnimatedVisibility(
                    visible = moreOptionsExpanded,
                    enter = if (isReduced) fadeIn(snap()) else fadeIn(tweenSpec()) + expandVertically(StudioMotion.settleSpring()),
                    exit = if (isReduced) fadeOut(snap()) else fadeOut(tweenSpec()) + shrinkVertically(StudioMotion.settleSpring())
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Section 1: Paper & Tray
                        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                            ) {
                                StudioIcons.Document(tint = c.accentPressInk, size = 16.dp)
                                Text(
                                    text = "Paper & Tray",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.inkPrimary
                                )
                            }

                            // Paper Size
                            OptionStripLabel("Paper Size")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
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
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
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
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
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

                        HorizontalDivider(color = c.hairline.copy(alpha = 0.5f))

                        // Section 2: Orientation & Margins
                        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                            ) {
                                StudioIcons.Rotate(tint = c.accentPressInk, size = 16.dp)
                                Text(
                                    text = "Orientation & Margins",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.inkPrimary
                                )
                            }

                            OptionStripLabel("Orientation")
                            StudioSegmentedControl(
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
                            StudioSegmentedControl(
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
                                color = c.inkMuted,
                                modifier = Modifier.padding(horizontal = StudioSpacing.xs, vertical = 2.dp)
                            )
                        }

                        HorizontalDivider(color = c.hairline.copy(alpha = 0.5f))

                        // Section 3: Print Quality & Color Tuning
                        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                                ) {
                                    StudioIcons.Printer(tint = c.accentPressInk, size = 16.dp)
                                    Text(
                                        text = "Print Quality & Color Tuning",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.inkPrimary
                                    )
                                }

                                if (hasAdjustments) {
                                    Surface(
                                        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                        color = c.paperCanvas,
                                        border = BorderStroke(1.dp, c.hairline),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                            .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                            .bouncyClickable(targetScale = 0.94f) {
                                                onChange(options.copy(brightness = 0, contrast = 0, saturation = 0))
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.xs),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            StudioIcons.Reset(tint = c.accentPressInk, size = 12.dp)
                                            Text(
                                                text = "Reset Sliders",
                                                color = c.accentPressInk,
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
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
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

                            // Image Adjustments (live ColorMatrix preview)
                            OptionStripLabel("Image Adjustments")
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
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
        if (embedded) {
            content()
        } else {
            StudioCard { content() }
        }
    }

    @Composable
    private fun AdjustmentSliderRow(
        label: String,
        value: Int,
        onValueChange: (Int) -> Unit
    ) {
        val c = StudioPalette.current
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = c.inkPrimary)
                Text(
                    text = formatSignedInt(value),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = if (value == 0) c.inkMuted else c.accentPressInk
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
                    thumbColor = c.accentPress,
                    activeTrackColor = c.accentPress,
                    inactiveTrackColor = c.hairline
                )
            )
        }
    }

    @Composable
    private fun OptionStripLabel(text: String) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = StudioPalette.current.inkMuted
        )
    }

    @Composable
    private fun StepperButton(
        description: String,
        enabled: Boolean,
        onClick: () -> Unit,
        icon: @Composable () -> Unit
    ) {
        val c = StudioPalette.current
        Surface(
            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
            color = if (enabled) c.paperCanvas else c.matteWell,
            border = BorderStroke(1.dp, c.hairline),
            modifier = Modifier
                .size(StudioSpacing.MinTouchTarget)
                .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                .semantics { contentDescription = description }
                .bouncyClickable(enabled = enabled, targetScale = 0.92f, role = Role.Button, onClick = onClick)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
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
        queuedCount: Int,
        hasQueueHistory: Boolean,
        activeJobTitle: String?,
        showPrimaryPrintButton: Boolean = true,
        applyNavPadding: Boolean = true,
        onPrint: () -> Unit,
        onCancel: () -> Unit,
        onRetry: () -> Unit,
        onOpenQueue: () -> Unit,
        onDismissStatus: () -> Unit
    ) {
        val c = StudioPalette.current
        val isReduced = isReducedMotion()
        val haptic = LocalHapticFeedback.current
        val primaryFg = if (c.isDark) c.paperCanvas else c.sheetSurface

        Surface(
            color = c.sheetSurface,
            border = BorderStroke(1.dp, c.hairline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (applyNavPadding) Modifier.navigationBarsPadding() else Modifier)
                    .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
            ) {
                AnimatedVisibility(
                    visible = jobState != JobState.Idle,
                    enter = if (isReduced) fadeIn(snap()) else fadeIn(tweenSpec()) + expandVertically(StudioMotion.settleSpring()),
                    exit = if (isReduced) fadeOut(snap()) else fadeOut(tweenSpec()) + shrinkVertically(StudioMotion.settleSpring())
                ) {
                    JobProgressConsole(
                        jobState = jobState,
                        activeJobTitle = activeJobTitle,
                        queuedCount = queuedCount,
                        hasQueueHistory = hasQueueHistory,
                        onOpenQueue = onOpenQueue,
                        onRetry = onRetry,
                        onDismiss = onDismissStatus
                    )
                }

                if (isPrinting) {
                    if (showPrimaryPrintButton && printer != null && docInfo != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                        ) {
                            Button(
                                onClick = onPrint,
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = c.accentPress,
                                    contentColor = primaryFg
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .pressDamp(0.96f)
                            ) {
                                Text(
                                    text = "Add to Queue",
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = onCancel,
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                border = BorderStroke(1.dp, c.alertVenetian),
                                modifier = Modifier
                                    .height(48.dp)
                                    .pressDamp(0.96f)
                            ) {
                                Text("Cancel", color = c.alertVenetian, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            border = BorderStroke(1.dp, c.alertVenetian),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .pressDamp(0.96f)
                        ) {
                            Text("Cancel Print Job", color = c.alertVenetian, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if (showPrimaryPrintButton) {
                    Button(
                        onClick = onPrint,
                        enabled = printer != null && docInfo != null,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = c.accentPress,
                            contentColor = primaryFg,
                            disabledContainerColor = c.matteWell,
                            disabledContentColor = c.inkMuted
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
                                if (isReduced) {
                                    fadeIn(snap()) togetherWith fadeOut(snap())
                                } else {
                                    fadeIn(tweenSpec()) togetherWith fadeOut(tweenSpec())
                                }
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
    private fun JobProgressConsole(
        jobState: JobState,
        activeJobTitle: String?,
        queuedCount: Int,
        hasQueueHistory: Boolean,
        onOpenQueue: () -> Unit,
        onRetry: () -> Unit,
        onDismiss: () -> Unit
    ) {
        val c = StudioPalette.current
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
            isError -> c.alertVenetianSoft
            isDone -> c.readyPineSoft
            else -> c.paperCanvas
        }

        val reduceMotion = isReducedMotion()
        val targetProgress = computeUnifiedJobProgress(jobState)
        val animatedProgress by animateFloatAsState(
            targetValue = targetProgress ?: 0f,
            animationSpec = if (reduceMotion) {
                snap()
            } else {
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow)
            },
            label = "unified-job-progress"
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(boxBg, RoundedCornerShape(StudioPalette.ControlRadius))
                .border(1.dp, c.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                .padding(horizontal = StudioSpacing.md, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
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
                is JobState.Preparing,
                is JobState.Sending,
                is JobState.PrinterProcessing -> {
                    val isPrinterPhase = jobState is JobState.PrinterProcessing
                    val accentColor = if (isPrinterPhase) c.readyPine else c.accentPress
                    val accentInk = if (isPrinterPhase) (if (c.isDark) c.inkPrimary else c.readyPine) else c.accentPressInk
                    val softBg = if (isPrinterPhase) c.readyPineSoft else c.accentPressSoft

                    val headline = when (jobState) {
                        is JobState.Preparing -> activeJobTitle?.let { "Preparing $it" } ?: "Preparing document"
                        is JobState.Sending -> "Sending · Page ${jobState.page}/${jobState.totalPages}"
                        is JobState.PrinterProcessing -> {
                            val total = jobState.totalPages
                            if (total != null && total > 0) {
                                val current = ((jobState.pagesCompleted ?: 0) + 1).coerceAtMost(total)
                                "Printing · Page $current/$total"
                            } else {
                                activeJobTitle?.let { "Printing $it" } ?: "Printer is printing"
                            }
                        }
                        else -> ""
                    }

                    val detailLine = when (jobState) {
                        is JobState.Preparing -> jobState.detail.ifBlank { "Rendering raster and verifying printer connection..." }
                        is JobState.Sending -> {
                            val sizeNote = when {
                                jobState.totalBytes > 0L -> "${formatBytes(jobState.bytesSent)} / ${formatBytes(jobState.totalBytes)}"
                                jobState.bytesSent > 0L -> formatBytes(jobState.bytesSent)
                                else -> "Streaming"
                            }
                            "$sizeNote · ${jobState.transportLabel}"
                        }
                        is JobState.PrinterProcessing -> jobState.detail.ifBlank { "Data received. Feeding paper to output tray." }
                        else -> ""
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = accentColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = headline,
                                style = MaterialTheme.typography.titleSmall.tabular(),
                                fontWeight = FontWeight.SemiBold,
                                color = accentInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (queuedCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = c.sheetSurface,
                                    border = BorderStroke(1.dp, c.hairline),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onOpenQueue)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                            .padding(horizontal = 10.dp)
                                    ) {
                                        Text(
                                            text = "+$queuedCount queued",
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.inkPrimary
                                        )
                                    }
                                }
                            }
                            if (targetProgress != null) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = softBg,
                                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = "${(animatedProgress * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = accentInk,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (targetProgress != null) {
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            color = accentColor,
                            trackColor = c.matteWell,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                    } else {
                        LinearProgressIndicator(
                            color = accentColor,
                            trackColor = c.matteWell,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                    }

                    Text(
                        text = detailLine,
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = c.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (jobState is JobState.PrinterProcessing && jobState.printerWarnings.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                            color = c.alertVenetianSoft,
                            border = BorderStroke(1.dp, c.alertVenetian.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Printer notice: ${jobState.printerWarnings.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.alertVenetian,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                is JobState.Completed -> {
                    val readyFg = if (c.isDark) c.inkPrimary else c.readyPine
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            StudioIcons.Checkmark(tint = c.readyPine, size = 16.dp)
                            Text(
                                text = activeJobTitle?.let { "Printed $it" } ?: "Print Job Completed",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = readyFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (hasQueueHistory) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = c.sheetSurface,
                                    border = BorderStroke(1.dp, c.hairline),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onOpenQueue)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                            .padding(horizontal = 12.dp)
                                    ) {
                                        Text(
                                            text = "Queue",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.inkPrimary
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = c.readyPineSoft,
                                border = BorderStroke(1.dp, c.readyPine.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                    .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onDismiss)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = 14.dp)
                                ) {
                                    Text(
                                        text = "Done",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = readyFg
                                    )
                                }
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { 1f },
                        color = c.readyPine,
                        trackColor = c.matteWell,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                    Text(
                        text = jobState.message.ifBlank { "All pages printed successfully." },
                        style = MaterialTheme.typography.labelSmall,
                        color = c.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                                fontWeight = FontWeight.SemiBold,
                                color = c.inkPrimary
                            )
                            Text(
                                text = activeJobTitle ?: "Cancelled before completion.",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = c.accentPressSoft,
                                border = BorderStroke(1.dp, c.accentPress.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                    .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onRetry)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = "Retry",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.accentPressInk
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = c.sheetSurface,
                                border = BorderStroke(1.dp, c.hairline),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                    .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onDismiss)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = "Dismiss",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.inkMuted
                                    )
                                }
                            }
                        }
                    }
                }
                is JobState.Failed -> {
                    val errorInfo = remember(jobState) {
                        UserFacingErrorFormatter.fromJobState(jobState)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            StudioIcons.AlertTriangle(tint = c.alertVenetian, size = 16.dp)
                            Text(
                                text = errorInfo.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = c.alertVenetian,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = c.accentPressSoft,
                                border = BorderStroke(1.dp, c.accentPress.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                    .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onRetry)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = "Retry",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.accentPressInk
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = c.sheetSurface,
                                border = BorderStroke(1.dp, c.alertVenetian.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                    .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onDismiss)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = "Dismiss",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.alertVenetian
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = errorInfo.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.inkPrimary
                    )
                    if (errorInfo.actionHint.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                            color = c.paperCanvas,
                            border = BorderStroke(1.dp, c.hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "What to do:",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.accentPressInk
                                )
                                Text(
                                    text = errorInfo.actionHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.inkPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PrintQueueDialog(
        queue: List<QueuedPrintJob>,
        onCancelActive: () -> Unit,
        onMoveUp: (Long) -> Unit,
        onRemove: (Long) -> Unit,
        onRetry: (QueuedPrintJob) -> Unit,
        onClearFinished: () -> Unit,
        onDismiss: () -> Unit
    ) {
        val c = StudioPalette.current
        val activeJobs = remember(queue) { queue.filter { it.status == QueuedJobStatus.PRINTING } }
        val queuedJobs = remember(queue) { queue.filter { it.status == QueuedJobStatus.QUEUED } }
        val finishedJobs = remember(queue) {
            queue.filter {
                it.status == QueuedJobStatus.COMPLETED ||
                    it.status == QueuedJobStatus.FAILED ||
                    it.status == QueuedJobStatus.CANCELLED
            }.reversed()
        }

        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(StudioPalette.CardRadius),
                color = c.sheetSurface,
                border = BorderStroke(1.dp, c.hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.xl)
                    .widthIn(max = 520.dp)
                    .heightIn(max = 640.dp)
                    .dialogEntrance(initialScale = 0.96f, durationMillis = 220)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Print Queue",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = c.inkPrimary
                            )
                            Text(
                                text = "${activeJobs.size} active · ${queuedJobs.size} queued · ${finishedJobs.size} finished",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = c.inkMuted
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                            if (finishedJobs.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = c.paperCanvas,
                                    border = BorderStroke(1.dp, c.hairline),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onClearFinished)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                            .padding(horizontal = StudioSpacing.md)
                                    ) {
                                        Text(
                                            text = "Clear done",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.inkMuted
                                        )
                                    }
                                }
                            }
                            StudioIconButton(
                                onClick = onDismiss,
                                contentDescription = "Close print queue",
                                containerColor = c.matteWell,
                                borderColor = c.hairline
                            ) {
                                StudioIcons.Close(tint = c.inkPrimary, size = 18.dp)
                            }
                        }
                    }

                    HorizontalDivider(color = c.hairline)

                    if (queue.isEmpty()) {
                        StudioEmptyState(
                            title = "Print queue is empty",
                            message = "Tap Print on any document or scan to start or queue jobs.",
                            icon = { tint -> StudioIcons.Queue(tint = tint, size = 26.dp) }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                        ) {
                            if (activeJobs.isNotEmpty()) {
                                item(key = "header_active") {
                                    StudioSectionLabel(text = "Printing Now")
                                }
                                items(activeJobs, key = { "active_${it.id}" }) { item ->
                                    val prog = computeUnifiedJobProgress(item.jobState)
                                    Surface(
                                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                        color = c.paperCanvas,
                                        border = BorderStroke(1.dp, c.accentPress.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(StudioSpacing.md),
                                            verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = item.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = c.inkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${item.printer.name} · ${item.pageSummary}",
                                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                                        color = c.inkMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (prog != null) {
                                                        Text(
                                                            text = "${(prog * 100).toInt()}%",
                                                            style = MaterialTheme.typography.labelMedium.tabular(),
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = c.accentPressInk
                                                        )
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                                        color = c.alertVenetianSoft,
                                                        border = BorderStroke(1.dp, c.alertVenetian.copy(alpha = 0.4f)),
                                                        modifier = Modifier
                                                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                            .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                                            .bouncyClickable(targetScale = 0.95f, role = Role.Button, onClick = onCancelActive)
                                                    ) {
                                                        Box(
                                                            contentAlignment = Alignment.Center,
                                                            modifier = Modifier
                                                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                                .padding(horizontal = StudioSpacing.md)
                                                        ) {
                                                            Text(
                                                                text = "Cancel",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = c.alertVenetian
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (prog != null) {
                                                LinearProgressIndicator(
                                                    progress = { prog },
                                                    color = c.accentPress,
                                                    trackColor = c.matteWell,
                                                    strokeCap = StrokeCap.Round,
                                                    modifier = Modifier.fillMaxWidth().height(6.dp)
                                                )
                                            } else {
                                                LinearProgressIndicator(
                                                    color = c.accentPress,
                                                    trackColor = c.matteWell,
                                                    strokeCap = StrokeCap.Round,
                                                    modifier = Modifier.fillMaxWidth().height(6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (queuedJobs.isNotEmpty()) {
                                item(key = "header_queued") {
                                    StudioSectionLabel(text = "Up Next (${queuedJobs.size})")
                                }
                                itemsIndexed(queuedJobs, key = { _, it -> "queued_${it.id}" }) { idx, item ->
                                    Surface(
                                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                        color = c.paperCanvas,
                                        border = BorderStroke(1.dp, c.hairline),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(StudioSpacing.md),
                                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                                color = c.matteWell
                                            ) {
                                                Text(
                                                    text = "#${idx + 1}",
                                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.inkMuted,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.inkPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${item.printer.name} · ${item.pageSummary}",
                                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                                    color = c.inkMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (idx > 0) {
                                                StudioIconButton(
                                                    onClick = { onMoveUp(item.id) },
                                                    contentDescription = "Move ${item.title} up in queue",
                                                    containerColor = c.sheetSurface,
                                                    borderColor = c.hairline
                                                ) {
                                                    StudioIcons.ArrowVertical(tint = c.inkPrimary, pointUp = true, size = 16.dp)
                                                }
                                            }
                                            StudioIconButton(
                                                onClick = { onRemove(item.id) },
                                                contentDescription = "Remove ${item.title} from queue",
                                                containerColor = c.sheetSurface,
                                                borderColor = c.hairline
                                            ) {
                                                StudioIcons.Trash(tint = c.alertVenetian, size = 16.dp)
                                            }
                                        }
                                    }
                                }
                            }

                            if (finishedJobs.isNotEmpty()) {
                                item(key = "header_recent") {
                                    StudioSectionLabel(text = "Recent")
                                }
                                items(finishedJobs, key = { "done_${it.id}" }) { item ->
                                    val badgeTone = when (item.status) {
                                        QueuedJobStatus.COMPLETED -> StudioBadgeTone.Ready
                                        QueuedJobStatus.FAILED -> StudioBadgeTone.Alert
                                        else -> StudioBadgeTone.Neutral
                                    }
                                    val statusLabel = when (item.status) {
                                        QueuedJobStatus.COMPLETED -> "Done"
                                        QueuedJobStatus.FAILED -> "Failed"
                                        QueuedJobStatus.CANCELLED -> "Cancelled"
                                        else -> ""
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                        color = c.paperCanvas,
                                        border = BorderStroke(1.dp, c.hairline),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(StudioSpacing.md),
                                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(StudioSpacing.xs)) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    StudioStatusBadge(
                                                        text = statusLabel,
                                                        tone = badgeTone,
                                                        leadingDot = false
                                                    )
                                                    Text(
                                                        text = item.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = c.inkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                val subText = when (val st = item.jobState) {
                                                    is JobState.Failed -> st.message
                                                    else -> "${item.printer.name} · ${item.pageSummary}"
                                                }
                                                Text(
                                                    text = subText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = c.inkMuted,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                                color = c.accentPressSoft,
                                                border = BorderStroke(1.dp, c.accentPress.copy(alpha = 0.45f)),
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                                    .bouncyClickable(targetScale = 0.95f, role = Role.Button) { onRetry(item) }
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                                        .padding(horizontal = StudioSpacing.md)
                                                ) {
                                                    Text(
                                                        text = if (item.status == QueuedJobStatus.COMPLETED) "Reprint" else "Retry",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = c.accentPressInk
                                                    )
                                                }
                                            }
                                            StudioIconButton(
                                                onClick = { onRemove(item.id) },
                                                contentDescription = "Remove ${item.title}",
                                                containerColor = c.sheetSurface,
                                                borderColor = c.hairline
                                            ) {
                                                StudioIcons.Close(tint = c.inkMuted, size = 15.dp)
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
    }

    @Composable
    private fun ProcessStepPill(
        stepNumber: Int,
        label: String,
        stepIndex: Int,
        activeStage: Int,
        modifier: Modifier = Modifier
    ) {
        val c = StudioPalette.current
        val isCompleted = activeStage > stepIndex
        val isActive = activeStage == stepIndex
        val bg = when {
            isCompleted -> c.readyPineSoft
            isActive -> c.accentPressSoft
            else -> c.matteWell
        }
        val fg = when {
            isCompleted -> if (c.isDark) c.inkPrimary else c.readyPine
            isActive -> c.accentPressInk
            else -> c.inkMuted
        }
        val border = if (isActive) {
            BorderStroke(1.dp, c.accentPress.copy(alpha = 0.5f))
        } else {
            null
        }
        Surface(
            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
            color = bg,
            border = border,
            modifier = modifier
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                if (isCompleted) {
                    StudioIcons.Checkmark(tint = c.readyPine, size = 11.dp)
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = if (isCompleted) label else "$stepNumber. $label",
                    style = MaterialTheme.typography.labelSmall.tabular(),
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

    internal enum class QueuedJobStatus {
        QUEUED, PRINTING, COMPLETED, FAILED, CANCELLED
    }

    internal data class QueuedPrintJob(
        val id: Long,
        val title: String,
        val printer: DiscoveredPrinter,
        val docInfo: PageRenderer.DocumentInfo?,
        val bitmaps: List<Bitmap>,
        val options: PrintJobOptions,
        val secondaryIdBackBitmap: Bitmap?,
        val status: QueuedJobStatus = QueuedJobStatus.QUEUED,
        val jobState: JobState = JobState.Idle,
        val pageSummary: String = ""
    )

    companion object {
        private val nextPickSeq = AtomicLong(1L)
        private val nextQueueJobSeq = AtomicLong(1L)
        private const val KEY_PICK_URI = "openprint_pick_uri"
        private const val KEY_PICK_SEQ = "openprint_pick_seq"

        internal fun computeUnifiedJobProgress(jobState: JobState): Float? = when (jobState) {
            JobState.Idle, JobState.Cancelled, is JobState.Failed -> 0f
            is JobState.Preparing -> null
            is JobState.Sending -> {
                val safe = if (jobState.progress.isNaN()) 0f else jobState.progress.coerceIn(0f, 1f)
                0.15f + 0.55f * safe
            }
            is JobState.PrinterProcessing -> {
                val safe = jobState.progress?.takeUnless { it.isNaN() }?.coerceIn(0f, 1f) ?: 0.5f
                0.70f + 0.29f * safe
            }
            is JobState.Completed -> 1f
        }

        internal fun countPendingQueueJobs(queue: List<QueuedPrintJob>): Int =
            queue.count { it.status == QueuedJobStatus.QUEUED || it.status == QueuedJobStatus.PRINTING }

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
