package io.openprint.service

import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintJobId
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import android.printservice.PrintJob
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import io.openprint.engine.PrintCoordinator
import io.openprint.engine.discovery.PrinterDiscoveryCoordinator
import io.openprint.engine.discovery.PrinterStore
import io.openprint.engine.ipp.IppClient
import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.MediaType
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PaperSource
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrintQuality
import io.openprint.engine.model.PrinterCapabilities
import io.openprint.engine.model.PrinterTransport
import io.openprint.engine.usb.UsbPrinterTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Clean-room Android system PrintService plugin enabling printing from any Android app
 * directly to Wi-Fi LAN or USB OTG printers via IPP/IPPS or ESC/P-R (Raw TCP 9100 / USB).
 */
class OpenPrintService : PrintService() {

    private class ActiveJobEntry(val cancelled: AtomicBoolean = AtomicBoolean(false)) {
        @Volatile var job: Job? = null
    }

    // PrintService, PrinterDiscoverySession, and PrintJob APIs require main-thread invocation.
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val knownPrinters = ConcurrentHashMap<PrinterId, DiscoveredPrinter>()
    private val activeJobs = ConcurrentHashMap<PrintJobId, ActiveJobEntry>()

    @Volatile
    private var serviceDestroyed = false

    override fun onCreatePrinterDiscoverySession(): PrinterDiscoverySession {
        return OpenPrintDiscoverySession()
    }

    override fun onPrintJobQueued(printJob: PrintJob) {
        val printerId = printJob.info.printerId ?: run {
            printJob.fail("Missing target printer ID")
            return
        }
        val knownTarget = knownPrinters[printerId]
        if (knownTarget != null) {
            startPrintJob(printJob, knownTarget)
            return
        }
        serviceScope.launch {
            val savedTarget = withContext(Dispatchers.IO) {
                PrinterStore.loadManualPrinters(this@OpenPrintService)
                    .firstOrNull { it.id == printerId.localId }
            } ?: parsePrinterIdFallback(printerId.localId)
            if (serviceDestroyed || printJob.isCancelled) return@launch
            if (savedTarget == null) {
                printJob.fail("Printer is no longer available on the LAN")
                return@launch
            }
            startPrintJob(printJob, savedTarget)
        }
    }

    private fun startPrintJob(printJob: PrintJob, target: DiscoveredPrinter) {
        val spoolPfd = printJob.document.data ?: run {
            printJob.fail("System print document data was empty")
            return
        }
        if (printJob.isCancelled || !printJob.start()) {
            runCatching { spoolPfd.close() }
            return
        }

        val options = mapPrintAttributes(printJob.info.attributes, printJob.info.label, printJob.info.copies)
        val entry = ActiveJobEntry()
        val latestProgress = AtomicReference<Pair<Float, String>?>(null)
        val progressScheduled = AtomicBoolean(false)
        activeJobs[printJob.id] = entry

        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
            try {
                val res = PrintCoordinator.printSystemSpoolPdf(
                    context = this@OpenPrintService,
                    printer = target,
                    pfd = spoolPfd,
                    options = options,
                    isCancelled = { entry.cancelled.get() },
                    onProgress = { fraction, statusText ->
                        val safeFraction = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
                        latestProgress.set(safeFraction to statusText)
                        if (progressScheduled.compareAndSet(false, true)) {
                            mainHandler.post {
                                progressScheduled.set(false)
                                val latest = latestProgress.get() ?: return@post
                                if (!serviceDestroyed && !entry.cancelled.get() && printJob.isStarted && !printJob.isCancelled) {
                                    runCatching {
                                        printJob.setProgress(latest.first)
                                        if (latest.second.isNotBlank()) {
                                            printJob.setStatus(latest.second)
                                        }
                                    }
                                }
                            }
                        }
                    }
                )
                if (!serviceDestroyed) {
                    if (entry.cancelled.get() || printJob.isCancelled) {
                        if (!printJob.isCancelled && (printJob.isStarted || printJob.isQueued || printJob.isBlocked)) {
                            printJob.cancel()
                        }
                    } else if (res.isSuccess) {
                        if (printJob.isStarted || printJob.isBlocked) {
                            printJob.complete()
                        }
                    } else if (printJob.isStarted || printJob.isQueued || printJob.isBlocked) {
                        printJob.fail(res.exceptionOrNull()?.message ?: "Print job rejected")
                    }
                }
            } catch (ce: CancellationException) {
                if (!serviceDestroyed && (entry.cancelled.get() || printJob.isCancelled)) {
                    if (!printJob.isCancelled && (printJob.isStarted || printJob.isQueued || printJob.isBlocked)) {
                        printJob.cancel()
                    }
                }
                throw ce
            } catch (t: Throwable) {
                if (!serviceDestroyed) {
                    if (entry.cancelled.get() || printJob.isCancelled) {
                        if (!printJob.isCancelled && (printJob.isStarted || printJob.isQueued || printJob.isBlocked)) {
                            printJob.cancel()
                        }
                    } else if (printJob.isStarted || printJob.isQueued || printJob.isBlocked) {
                        printJob.fail(t.message ?: "Print transport error")
                    }
                }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { spoolPfd.close() }
                }
                activeJobs.remove(printJob.id, entry)
            }
        }
        entry.job = job
        job.start()
    }

    override fun onRequestCancelPrintJob(printJob: PrintJob) {
        val entry = activeJobs.remove(printJob.id)
        entry?.cancelled?.set(true)
        entry?.job?.cancel()
        if (!printJob.isCancelled && (printJob.isStarted || printJob.isQueued || printJob.isBlocked)) {
            printJob.cancel()
        }
    }

    override fun onDestroy() {
        serviceDestroyed = true
        activeJobs.values.forEach { entry ->
            entry.cancelled.set(true)
            entry.job?.cancel()
        }
        activeJobs.clear()
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        super.onDestroy()
    }

    private val media5x7 by lazy {
        PrintAttributes.MediaSize("NA_INDEX_5X7", "5 x 7 Photo", 5000, 7000)
    }

    private val mediaDisc120 by lazy {
        PrintAttributes.MediaSize("DISC_120MM", "CD / DVD (12 cm)", 4724, 4724)
    }

    private fun mapPrintAttributes(attrs: PrintAttributes?, label: String?, copies: Int): PrintJobOptions {
        val paperSize = resolvePaperSizeByMediaId(attrs?.mediaSize?.id)
        val colorMode = if (attrs?.colorMode == PrintAttributes.COLOR_MODE_MONOCHROME) {
            ColorMode.MONOCHROME
        } else {
            ColorMode.COLOR
        }
        val duplexMode = when (attrs?.duplexMode) {
            PrintAttributes.DUPLEX_MODE_LONG_EDGE -> DuplexMode.LONG_EDGE
            PrintAttributes.DUPLEX_MODE_SHORT_EDGE -> DuplexMode.SHORT_EDGE
            else -> DuplexMode.SIMPLEX
        }
        val dpi = attrs?.resolution?.horizontalDpi?.coerceIn(150, 600) ?: 300
        return PrintJobOptions(
            jobName = label?.takeIf { it.isNotBlank() } ?: "OpenPrint Job",
            copies = copies.coerceIn(1, 99),
            paperSize = paperSize,
            colorMode = colorMode,
            duplexMode = duplexMode,
            quality = mapDpiToQuality(dpi),
            dpi = dpi,
            mediaType = if (paperSize == PaperSize.CD_DVD) MediaType.CD_DVD else MediaType.PLAIN,
            paperSource = if (paperSize == PaperSize.CD_DVD) PaperSource.CD_TRAY else PaperSource.AUTO
        )
    }

    private inner class OpenPrintDiscoverySession : PrinterDiscoverySession() {
        private var discoveryJob: Job? = null
        private val trackingJobs = ConcurrentHashMap<PrinterId, Job>()
        private val validationJobs = ConcurrentHashMap<PrinterId, Job>()

        override fun onStartPrinterDiscovery(priorityList: MutableList<PrinterId>) {
            discoveryJob?.cancel()
            val prioritySnapshot = priorityList.toList()
            discoveryJob = serviceScope.launch {
                val initialSaved = withContext(Dispatchers.IO) {
                    PrinterStore.loadManualPrinters(this@OpenPrintService)
                }
                val savedIds = initialSaved.mapTo(mutableSetOf()) { it.id }

                // Drop any manually saved printers that were removed via AddPrintersActivity.
                val deletedSaved = printers.mapNotNull { info ->
                    val known = knownPrinters[info.id]
                    if (known?.discoverySource == "Saved" && known.id !in savedIds) {
                        knownPrinters.remove(info.id)
                        info.id
                    } else {
                        null
                    }
                }
                safeRemovePrinters(deletedSaved)

                val immediatePriority = prioritySnapshot.mapNotNull { pid ->
                    knownPrinters[pid]?.let { buildAndroidPrinterInfo(pid, it) }
                }
                safeAddPrinters(immediatePriority)

                PrinterDiscoveryCoordinator.scanAll(this@OpenPrintService).collect { discovered ->
                    if (isDestroyed) return@collect
                    val currentSavedIds = withContext(Dispatchers.IO) {
                        PrinterStore.loadManualPrinters(this@OpenPrintService).mapTo(mutableSetOf()) { it.id }
                    }
                    val superseded = mutableListOf<PrinterId>()
                    for (existing in printers) {
                        val old = knownPrinters[existing.id] ?: continue
                        val replacedByHost = !old.isUsb && discovered.any { !it.isUsb && it.host == old.host && it.id != old.id }
                        val deletedManual = old.discoverySource == "Saved" && old.id !in currentSavedIds
                        if (replacedByHost || deletedManual) {
                            superseded += existing.id
                            knownPrinters.remove(existing.id)
                        }
                    }
                    safeRemovePrinters(superseded)

                    val androidInfos = discovered.map { printer ->
                        val pid = generatePrinterId(printer.id)
                        val existing = knownPrinters[pid]
                        val resolved = if (printer.capabilities == null && existing?.capabilities != null) {
                            printer.copy(capabilities = existing.capabilities)
                        } else {
                            printer
                        }
                        knownPrinters[pid] = resolved
                        buildAndroidPrinterInfo(pid, resolved)
                    }
                    safeAddPrinters(androidInfos)
                }
            }
        }

        override fun onStopPrinterDiscovery() {
            discoveryJob?.cancel()
            discoveryJob = null
        }

        override fun onValidatePrinters(printerIds: MutableList<PrinterId>) {
            for (pid in printerIds) {
                validationJobs[pid]?.cancel()
                validationJobs[pid] = serviceScope.launch {
                    val savedById = withContext(Dispatchers.IO) {
                        PrinterStore.loadManualPrinters(this@OpenPrintService).associateBy { it.id }
                    }
                    val localId = pid.localId
                    if (localId.startsWith("manual:") && localId !in savedById) {
                        knownPrinters.remove(pid)
                        safeRemovePrinters(listOf(pid))
                        return@launch
                    }
                    val candidate = knownPrinters[pid]
                        ?: savedById[localId]
                        ?: parsePrinterIdFallback(localId)
                    if (candidate == null) {
                        safeRemovePrinters(listOf(pid))
                        return@launch
                    }

                    if (candidate.isUsb) {
                        val present = UsbPrinterTransport.discoverPrinters(this@OpenPrintService)
                            .firstOrNull { it.id == candidate.id }
                        if (present != null) {
                            val updated = present.copy(capabilities = present.capabilities ?: defaultRawCapabilities(present))
                            knownPrinters[pid] = updated
                            safeAddPrinters(listOf(buildAndroidPrinterInfo(pid, updated)))
                        } else {
                            knownPrinters.remove(pid)
                            safeRemovePrinters(listOf(pid))
                        }
                    } else if (candidate.transport == PrinterTransport.RAW_ESCPR) {
                        val reachable = withContext(Dispatchers.IO) {
                            isTcpReachable(candidate.host, candidate.port)
                        }
                        if (reachable) {
                            val caps = candidate.capabilities ?: defaultRawCapabilities(candidate)
                            val updated = candidate.copy(capabilities = caps)
                            knownPrinters[pid] = updated
                            safeAddPrinters(listOf(buildAndroidPrinterInfo(pid, updated)))
                        } else if (candidate.discoverySource == "Saved") {
                            knownPrinters[pid] = candidate
                            safeAddPrinters(listOf(buildAndroidPrinterInfo(pid, candidate, forceUnavailable = true)))
                        } else {
                            knownPrinters.remove(pid)
                            safeRemovePrinters(listOf(pid))
                        }
                    } else {
                        val caps = IppClient.getCapabilities(candidate).getOrNull()
                        if (caps != null) {
                            val updated = candidate.copy(
                                name = caps.printerName.ifBlank { candidate.name },
                                makeAndModel = caps.makeAndModel.ifBlank { candidate.makeAndModel },
                                capabilities = caps
                            )
                            knownPrinters[pid] = updated
                            safeAddPrinters(listOf(buildAndroidPrinterInfo(pid, updated)))
                        } else if (candidate.discoverySource == "Saved") {
                            knownPrinters[pid] = candidate
                            safeAddPrinters(listOf(buildAndroidPrinterInfo(pid, candidate, forceUnavailable = true)))
                        } else {
                            knownPrinters.remove(pid)
                            safeRemovePrinters(listOf(pid))
                        }
                    }
                }
            }
        }

        override fun onStartPrinterStateTracking(printerId: PrinterId) {
            trackingJobs[printerId]?.cancel()
            trackingJobs[printerId] = serviceScope.launch {
                val printer = knownPrinters[printerId]
                    ?: withContext(Dispatchers.IO) {
                        PrinterStore.loadManualPrinters(this@OpenPrintService).firstOrNull { it.id == printerId.localId }
                    }
                    ?: return@launch

                if (printer.isUsb) {
                    val present = UsbPrinterTransport.discoverPrinters(this@OpenPrintService)
                        .any { it.id == printer.id }
                    val caps = printer.capabilities ?: defaultRawCapabilities(printer)
                    val updated = printer.copy(capabilities = caps)
                    knownPrinters[printerId] = updated
                    safeAddPrinters(listOf(buildAndroidPrinterInfo(printerId, updated, forceUnavailable = !present)))
                } else if (printer.transport == PrinterTransport.RAW_ESCPR) {
                    val reachable = withContext(Dispatchers.IO) {
                        isTcpReachable(printer.host, printer.port)
                    }
                    val caps = printer.capabilities ?: defaultRawCapabilities(printer)
                    val updated = printer.copy(capabilities = caps)
                    knownPrinters[printerId] = updated
                    safeAddPrinters(listOf(buildAndroidPrinterInfo(printerId, updated, forceUnavailable = !reachable)))
                } else {
                    val caps = IppClient.getCapabilities(printer).getOrNull()
                    if (caps != null) {
                        val updated = printer.copy(
                            name = caps.printerName.ifBlank { printer.name },
                            makeAndModel = caps.makeAndModel.ifBlank { printer.makeAndModel },
                            capabilities = caps
                        )
                        knownPrinters[printerId] = updated
                        safeAddPrinters(listOf(buildAndroidPrinterInfo(printerId, updated)))
                    } else {
                        safeAddPrinters(listOf(buildAndroidPrinterInfo(printerId, printer, forceUnavailable = true)))
                    }
                }
            }
        }

        override fun onStopPrinterStateTracking(printerId: PrinterId) {
            trackingJobs.remove(printerId)?.cancel()
        }

        override fun onDestroy() {
            discoveryJob?.cancel()
            trackingJobs.values.forEach { it.cancel() }
            trackingJobs.clear()
            validationJobs.values.forEach { it.cancel() }
            validationJobs.clear()
        }

        private fun safeAddPrinters(list: List<PrinterInfo>) {
            if (!isDestroyed && list.isNotEmpty()) {
                addPrinters(list)
            }
        }

        private fun safeRemovePrinters(ids: List<PrinterId>) {
            if (!isDestroyed && ids.isNotEmpty()) {
                removePrinters(ids)
            }
        }

        private fun defaultRawCapabilities(printer: DiscoveredPrinter): PrinterCapabilities {
            val canDuplex = !printer.isBluetooth
            return PrinterCapabilities(
                printerName = printer.name,
                makeAndModel = printer.makeAndModel,
                colorSupported = true,
                duplexSupported = canDuplex,
                sidesSupported = if (canDuplex) {
                    listOf("one-sided", "two-sided-long-edge", "two-sided-short-edge")
                } else {
                    listOf("one-sided")
                }
            )
        }

        private fun isTcpReachable(host: String, port: Int, timeoutMs: Int = 1500): Boolean =
            runCatching {
                Socket().use { s -> s.connect(InetSocketAddress(host, port), timeoutMs) }
            }.isSuccess

        private fun buildAndroidPrinterInfo(
            pid: PrinterId,
            printer: DiscoveredPrinter,
            forceUnavailable: Boolean = false
        ): PrinterInfo {
            val caps = printer.capabilities
            val status = if (forceUnavailable) {
                PrinterInfo.STATUS_UNAVAILABLE
            } else {
                when (caps?.state) {
                    "stopped" -> PrinterInfo.STATUS_UNAVAILABLE
                    "printing" -> PrinterInfo.STATUS_BUSY
                    else -> PrinterInfo.STATUS_IDLE
                }
            }
            val descParts = listOfNotNull(
                printer.makeAndModel.takeIf { it.isNotBlank() },
                "${printer.host} (${printer.transport.label})"
            )
            val builder = PrinterInfo.Builder(pid, printer.name, status)
                .setDescription(descParts.joinToString(" • "))

            if (caps != null) {
                val capBuilder = PrinterCapabilitiesInfo.Builder(pid)
                addSupportedMedia(capBuilder, caps)
                capBuilder.addResolution(PrintAttributes.Resolution("std_300", "300 DPI", 300, 300), true)
                capBuilder.addResolution(PrintAttributes.Resolution("high_600", "600 DPI", 600, 600), false)

                val colorMask = if (caps.colorSupported) {
                    PrintAttributes.COLOR_MODE_COLOR or PrintAttributes.COLOR_MODE_MONOCHROME
                } else {
                    PrintAttributes.COLOR_MODE_MONOCHROME
                }
                capBuilder.setColorModes(
                    colorMask,
                    if (caps.colorSupported) PrintAttributes.COLOR_MODE_COLOR else PrintAttributes.COLOR_MODE_MONOCHROME
                )

                val duplexMask = if (caps.duplexSupported) {
                    PrintAttributes.DUPLEX_MODE_NONE or
                        PrintAttributes.DUPLEX_MODE_LONG_EDGE or
                        PrintAttributes.DUPLEX_MODE_SHORT_EDGE
                } else {
                    PrintAttributes.DUPLEX_MODE_NONE
                }
                capBuilder.setDuplexModes(duplexMask, PrintAttributes.DUPLEX_MODE_NONE)
                capBuilder.setMinMargins(PrintAttributes.Margins(0, 0, 0, 0))
                builder.setCapabilities(capBuilder.build())
            }
            return builder.build()
        }

        private fun addSupportedMedia(
            capBuilder: PrinterCapabilitiesInfo.Builder,
            caps: PrinterCapabilities
        ) {
            val matched = matchingPaperSizes(caps.mediaSupported)
            val defaultPaper = pickDefaultPaperSize(matched)
            for (paper in matched) {
                capBuilder.addMediaSize(toAndroidMediaSize(paper), paper == defaultPaper)
            }
        }

        private fun toAndroidMediaSize(paper: PaperSize): PrintAttributes.MediaSize = when (paper) {
            PaperSize.A4 -> PrintAttributes.MediaSize.ISO_A4
            PaperSize.LETTER -> PrintAttributes.MediaSize.NA_LETTER
            PaperSize.LEGAL -> PrintAttributes.MediaSize.NA_LEGAL
            PaperSize.A5 -> PrintAttributes.MediaSize.ISO_A5
            PaperSize.PHOTO_4X6 -> PrintAttributes.MediaSize.NA_INDEX_4X6
            PaperSize.PHOTO_5X7 -> media5x7
            PaperSize.CD_DVD -> mediaDisc120
        }
    }

    companion object {
        internal fun resolvePaperSizeByMediaId(mediaId: String?): PaperSize = when (mediaId) {
            "NA_LETTER" -> PaperSize.LETTER
            "NA_LEGAL" -> PaperSize.LEGAL
            "ISO_A5" -> PaperSize.A5
            "NA_INDEX_4X6" -> PaperSize.PHOTO_4X6
            "NA_INDEX_5X7" -> PaperSize.PHOTO_5X7
            "DISC_120MM" -> PaperSize.CD_DVD
            else -> PaperSize.A4
        }

        internal fun pwgAliasesFor(paper: PaperSize): Set<String> = when (paper) {
            PaperSize.PHOTO_4X6 -> setOf("na_index-4x6_4x6in", "na_4x6_4x6in")
            PaperSize.PHOTO_5X7 -> setOf("na_5x7_5x7in", "na_index-5x7_5x7in")
            PaperSize.CD_DVD -> setOf("custom_disc_120x120mm", "disc_120mm", "na_5x5_5x5in", "oe_disc_5x5in")
            else -> setOf(paper.pwgMediaName.lowercase(Locale.ROOT))
        }

        internal fun matchingPaperSizes(mediaSupported: List<String>): List<PaperSize> {
            val supportedPwg = mediaSupported.mapTo(mutableSetOf()) { it.lowercase(Locale.ROOT) }
            if (supportedPwg.isEmpty()) return PaperSize.entries
            val matched = PaperSize.entries.filter { paper ->
                pwgAliasesFor(paper).any { it in supportedPwg }
            }
            return matched.ifEmpty { listOf(PaperSize.A4) }
        }

        internal fun pickDefaultPaperSize(
            candidates: List<PaperSize>,
            countryCode: String = Locale.getDefault().country
        ): PaperSize {
            val preferLetter = countryCode.uppercase(Locale.ROOT) in setOf("US", "CA", "MX", "PH", "CO", "VE", "CL")
            if (preferLetter && PaperSize.LETTER in candidates) return PaperSize.LETTER
            if (PaperSize.A4 in candidates) return PaperSize.A4
            if (PaperSize.LETTER in candidates) return PaperSize.LETTER
            return candidates.firstOrNull() ?: PaperSize.A4
        }

        internal fun mapDpiToQuality(dpi: Int): PrintQuality = when {
            dpi >= 600 -> PrintQuality.HIGH
            dpi < 300 -> PrintQuality.DRAFT
            else -> PrintQuality.NORMAL
        }

        internal fun parsePrinterIdFallback(localId: String): DiscoveredPrinter? {
            return when {
                localId.startsWith("snmp:") -> {
                    val host = localId.removePrefix("snmp:").trim()
                    if (host.isBlank()) return null
                    DiscoveredPrinter(
                        id = localId,
                        name = host,
                        host = host,
                        port = 631,
                        transport = PrinterTransport.IPP,
                        discoverySource = "SNMP"
                    )
                }
                localId.startsWith("mdns:") -> {
                    val body = localId.removePrefix("mdns:")
                    val sep = body.lastIndexOf(':')
                    if (sep <= 0 || sep >= body.lastIndex) return null
                    val host = body.substring(0, sep)
                    val transport = runCatching {
                        PrinterTransport.valueOf(body.substring(sep + 1))
                    }.getOrNull() ?: return null
                    val port = when (transport) {
                        PrinterTransport.IPP -> 631
                        PrinterTransport.IPPS -> 443
                        PrinterTransport.RAW_ESCPR,
                        PrinterTransport.RAW_PCL,
                        PrinterTransport.RAW_POSTSCRIPT -> 9100
                        PrinterTransport.USB_ESCPR,
                        PrinterTransport.USB_PCL,
                        PrinterTransport.USB_POSTSCRIPT,
                        PrinterTransport.BT_ESCPOS -> 0
                    }
                    DiscoveredPrinter(
                        id = localId,
                        name = host,
                        host = host,
                        port = port,
                        transport = transport,
                        discoverySource = "mDNS"
                    )
                }
                localId.startsWith("ipp:") || localId.startsWith("ipps:") -> {
                    val isIppsPrefix = localId.startsWith("ipps:")
                    val body = if (isIppsPrefix) localId.removePrefix("ipps:") else localId.removePrefix("ipp:")
                    val sep = body.lastIndexOf(':')
                    if (sep <= 0 || sep >= body.lastIndex) return null
                    val host = body.substring(0, sep)
                    val port = body.substring(sep + 1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
                    val transport = if (isIppsPrefix || port == 443) PrinterTransport.IPPS else PrinterTransport.IPP
                    DiscoveredPrinter(
                        id = localId,
                        name = host,
                        host = host,
                        port = port,
                        transport = transport,
                        discoverySource = "mDNS"
                    )
                }
                localId.startsWith("usb:") -> {
                    val parts = localId.split(':', limit = 4)
                    if (parts.size < 4 || parts[3].isBlank()) return null
                    val devName = parts[3]
                    val transport = when {
                        parts[1].equals("ps", ignoreCase = true) ||
                            parts[1].equals("postscript", ignoreCase = true) -> PrinterTransport.USB_POSTSCRIPT
                        parts[1].equals("pcl", ignoreCase = true) -> PrinterTransport.USB_PCL
                        parts[1].equals("escpr", ignoreCase = true) -> PrinterTransport.USB_ESCPR
                        parts[1].toIntOrNull(16) == 0x04B8 -> PrinterTransport.USB_ESCPR
                        parts[1].toIntOrNull(16) != null -> PrinterTransport.USB_PCL
                        else -> PrinterTransport.USB_ESCPR
                    }
                    DiscoveredPrinter(
                        id = localId,
                        name = "USB Printer ($devName)",
                        host = "usb-otg",
                        port = 0,
                        resourcePath = "",
                        transport = transport,
                        discoverySource = "USB OTG",
                        usbDeviceName = devName
                    )
                }
                else -> null
            }
        }
    }
}
