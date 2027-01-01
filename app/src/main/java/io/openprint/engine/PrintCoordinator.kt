package io.openprint.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.os.ParcelFileDescriptor
import io.openprint.engine.bt.BluetoothEscposTransport
import io.openprint.engine.discovery.PrinterStore
import io.openprint.engine.ipp.IppClient
import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.JobState
import io.openprint.engine.model.MaintenanceAction
import io.openprint.engine.model.MaintenanceResult
import io.openprint.engine.model.PageLayoutMode
import io.openprint.engine.model.PageOrientation
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrinterCapabilities
import io.openprint.engine.model.PrinterTransport
import io.openprint.engine.model.UserFacingErrorFormatter
import io.openprint.engine.raster.EscposEncoder
import io.openprint.engine.raster.EscprEncoder
import io.openprint.engine.raster.PageRenderer
import io.openprint.engine.raster.Pcl5Encoder
import io.openprint.engine.raster.PostScriptEncoder
import io.openprint.engine.raster.PwgRasterEncoder
import io.openprint.engine.raster.UrfEncoder
import io.openprint.engine.usb.UsbPrinterTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Unified print execution coordinator shared between OpenPrintService and the Companion UI.
 * Negotiates the cleanest supported wire format (IPP PDF -> IPP PWG-Raster -> IPP JPEG -> ESC/P-R Raw 9100).
 */
object PrintCoordinator {

    enum class WirePlan(val label: String) {
        IPP_PDF("IPP (application/pdf)"),
        IPP_PWG_RASTER("IPP (image/pwg-raster)"),
        IPP_URF("IPP (image/urf)"),
        IPP_JPEG("IPP (image/jpeg)"),
        RAW_9100_ESCPR("Raw TCP 9100 (ESC/P-R)"),
        RAW_9100_PCL("Raw TCP 9100 (PCL5)"),
        RAW_9100_PS("Raw TCP 9100 (PostScript)"),
        USB_ESCPR("USB OTG (ESC/P-R)"),
        USB_PCL("USB OTG (PCL5)"),
        USB_PS("USB OTG (PostScript)"),
        BT_ESCPOS("Bluetooth (ESC/POS)")
    }

    private class PartialJobException(message: String, cause: Throwable) : IllegalStateException(message, cause)

    private fun allocatePixelBuffer(width: Int, height: Int): IntArray {
        val count = width.toLong() * height.toLong()
        require(count in 1..Int.MAX_VALUE) { "Pixel buffer dimensions overflow: ${width}x$height" }
        return IntArray(count.toInt())
    }

    private data class ResolvedTarget(
        val printer: DiscoveredPrinter,
        val capabilities: PrinterCapabilities?,
        val unreachableError: Throwable? = null
    )

    fun selectWirePlan(
        printer: DiscoveredPrinter,
        isPdfSource: Boolean,
        capabilities: PrinterCapabilities?,
        allowEscprFallback: Boolean,
        preferredTransport: PrinterTransport? = null
    ): WirePlan {
        if (printer.isBluetooth || preferredTransport == PrinterTransport.BT_ESCPOS) {
            return WirePlan.BT_ESCPOS
        }
        val chosenTransport = preferredTransport ?: printer.transport
        if (printer.isUsb || chosenTransport == PrinterTransport.USB_ESCPR ||
            chosenTransport == PrinterTransport.USB_PCL || chosenTransport == PrinterTransport.USB_POSTSCRIPT
        ) {
            return when (chosenTransport) {
                PrinterTransport.USB_PCL, PrinterTransport.RAW_PCL -> WirePlan.USB_PCL
                PrinterTransport.USB_POSTSCRIPT, PrinterTransport.RAW_POSTSCRIPT -> WirePlan.USB_PS
                else -> WirePlan.USB_ESCPR
            }
        }
        when (chosenTransport) {
            PrinterTransport.RAW_ESCPR -> return WirePlan.RAW_9100_ESCPR
            PrinterTransport.RAW_PCL -> return WirePlan.RAW_9100_PCL
            PrinterTransport.RAW_POSTSCRIPT -> return WirePlan.RAW_9100_PS
            else -> {}
        }

        if (capabilities != null) {
            return when {
                isPdfSource && capabilities.supportsPdf -> WirePlan.IPP_PDF
                capabilities.supportsPwgRaster -> WirePlan.IPP_PWG_RASTER
                capabilities.supportsUrf -> WirePlan.IPP_URF
                capabilities.supportsJpeg -> WirePlan.IPP_JPEG
                allowEscprFallback -> WirePlan.RAW_9100_ESCPR
                else -> WirePlan.IPP_PWG_RASTER
            }
        }

        // Default priority when printer capabilities have not been queried yet:
        // modern EcoTank / WorkForce printers reliably accept IPP PWG-Raster and PDF.
        return if (isPdfSource) WirePlan.IPP_PDF else WirePlan.IPP_PWG_RASTER
    }

    suspend fun printDocumentInfo(
        context: Context,
        printer: DiscoveredPrinter,
        docInfo: PageRenderer.DocumentInfo,
        options: PrintJobOptions,
        secondaryIdBackBitmap: Bitmap? = null,
        onState: (JobState) -> Unit
    ) {
        val selectedIndices = PageRenderer.parsePageRange(options.pageRangeSpec, docInfo.pageCount)
        if (options.pageRangeSpec.isNotBlank() && selectedIndices.isEmpty()) {
            onState(JobState.Failed("No valid pages matched range '${options.pageRangeSpec}' (1-${docInfo.pageCount})."))
            return
        }
        val outputCount = PageRenderer.computeOutputPageCount(selectedIndices.size, options.layoutMode)
        if (outputCount <= 0) {
            onState(JobState.Failed("Document contains no printable pages."))
            return
        }

        val hasVisualTransforms = options.pageRangeSpec.isNotBlank() ||
            options.layoutMode != PageLayoutMode.STANDARD ||
            options.orientation != PageOrientation.AUTO ||
            options.rotationDegrees % 360 != 0 ||
            options.brightness != 0 ||
            options.contrast != 0 ||
            options.saturation != 0 ||
            options.borderless ||
            !options.fitToPage ||
            secondaryIdBackBitmap != null

        executeWithResolvedPrinter(
            context = context,
            printer = printer,
            isPdfSource = docInfo.kind == PageRenderer.SourceKind.PDF,
            hasVisualTransforms = hasVisualTransforms,
            options = options,
            onState = onState
        ) { activePrinter, chosenPlan ->
            if (chosenPlan == WirePlan.IPP_PDF) {
                sendRawPdfOverIpp(activePrinter, docInfo, options, onState)
            } else {
                val resolvedOptions = options.copy(
                    orientation = PageRenderer.resolveOrientation(options.orientation, docInfo.contentAspect)
                )
                executeRasterPlan(
                    context = context,
                    printer = activePrinter,
                    options = resolvedOptions,
                    plan = chosenPlan,
                    totalPages = outputCount,
                    onState = onState
                ) { outIdx, opts, targetW, targetH ->
                    val bmp = PageRenderer.renderComposedPageBitmap(
                        info = docInfo,
                        selectedPageIndices = selectedIndices,
                        outputPageIndex = outIdx,
                        options = opts,
                        secondaryIdBackBitmap = secondaryIdBackBitmap
                    ) ?: return@executeRasterPlan null
                    if (bmp.width == targetW && bmp.height == targetH) {
                        bmp
                    } else {
                        val scaled = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
                        if (scaled !== bmp) bmp.recycle()
                        scaled
                    }
                }
            }
        }
    }

    suspend fun printBitmaps(
        context: Context,
        printer: DiscoveredPrinter,
        bitmaps: List<Bitmap>,
        options: PrintJobOptions,
        onState: (JobState) -> Unit
    ) {
        val activeBitmaps = bitmaps.filter { !it.isRecycled }
        if (activeBitmaps.isEmpty()) {
            onState(JobState.Failed("No printable images provided."))
            return
        }

        executeWithResolvedPrinter(
            context = context,
            printer = printer,
            isPdfSource = false,
            hasVisualTransforms = false,
            options = options,
            onState = onState
        ) { activePrinter, chosenPlan ->
            executeRasterPlan(
                context = context,
                printer = activePrinter,
                options = options,
                plan = chosenPlan,
                totalPages = activeBitmaps.size,
                onState = onState
            ) { pageIdx, opts, targetW, targetH ->
                renderBitmapToTargetPage(activeBitmaps[pageIdx], targetW, targetH, opts)
            }
        }
    }

    private suspend fun executeWithResolvedPrinter(
        context: Context,
        printer: DiscoveredPrinter,
        isPdfSource: Boolean,
        hasVisualTransforms: Boolean,
        options: PrintJobOptions,
        onState: (JobState) -> Unit,
        executeForPlan: suspend (activePrinter: DiscoveredPrinter, chosenPlan: WirePlan) -> Unit
    ) {
        onState(JobState.Preparing("Querying ${printer.name} capabilities..."))
        val resolved = resolveIppPrinterAndCaps(printer, options.preferredTransport)
        val activePrinter = resolved.printer
        val caps = resolved.capabilities
        val allowFallback = PrinterStore.isEscprFallbackEnabled(context)

        if (resolved.unreachableError != null) {
            if (allowFallback && options.preferredTransport == null) {
                onState(JobState.Preparing("IPP port unreachable; trying Raw TCP 9100 (ESC/P-R)..."))
                try {
                    executeForPlan(activePrinter, WirePlan.RAW_9100_ESCPR)
                } catch (ce: CancellationException) {
                    onState(JobState.Cancelled)
                    throw ce
                } catch (fallbackErr: Throwable) {
                    onState(UserFacingErrorFormatter.toFailedJobState(fallbackErr, "Print failed"))
                }
            } else {
                onState(UserFacingErrorFormatter.toFailedJobState(resolved.unreachableError, "Printer unreachable"))
            }
            return
        }

        if (options.duplexMode != DuplexMode.SIMPLEX && caps != null && !caps.duplexSupported) {
            onState(JobState.Preparing("${activePrinter.name} reports single-sided only; printing 1-sided."))
        }

        val selected = selectWirePlan(
            printer = activePrinter,
            isPdfSource = isPdfSource,
            capabilities = caps,
            allowEscprFallback = allowFallback,
            preferredTransport = options.preferredTransport
        )
        val initialPlan = if (selected == WirePlan.IPP_PDF && (!isPdfSource || hasVisualTransforms)) {
            when {
                caps != null && caps.supportsPwgRaster -> WirePlan.IPP_PWG_RASTER
                caps != null && caps.supportsJpeg -> WirePlan.IPP_JPEG
                caps != null && allowFallback -> WirePlan.RAW_9100_ESCPR
                else -> WirePlan.IPP_PWG_RASTER
            }
        } else {
            selected
        }

        try {
            executeWithPlanFallbacks(
                initialPlan = initialPlan,
                caps = caps,
                allowFallback = allowFallback,
                preferredTransport = options.preferredTransport,
                preferMultiPageJob = options.duplexMode != DuplexMode.SIMPLEX,
                onSwitchStatus = { msg -> onState(JobState.Preparing(msg)) }
            ) { chosenPlan ->
                executeForPlan(activePrinter, chosenPlan)
            }
        } catch (ce: CancellationException) {
            onState(JobState.Cancelled)
            throw ce
        } catch (err: Throwable) {
            onState(UserFacingErrorFormatter.toFailedJobState(err, "Print failed"))
        }
    }

    internal suspend fun <T> executeWithPlanFallbacks(
        initialPlan: WirePlan,
        caps: PrinterCapabilities?,
        allowFallback: Boolean,
        preferredTransport: PrinterTransport?,
        preferMultiPageJob: Boolean = false,
        onSwitchStatus: (String) -> Unit,
        executePlan: suspend (WirePlan) -> T
    ): T {
        val tried = mutableSetOf<WirePlan>()
        suspend fun attempt(plan: WirePlan): T {
            tried += plan
            return executePlan(plan)
        }

        var lastErr: Throwable = try {
            return attempt(initialPlan)
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            err
        }

        if (lastErr is PartialJobException) throw lastErr

        if (initialPlan == WirePlan.IPP_PDF) {
            val preferJpegFirst = !preferMultiPageJob && caps != null && !caps.supportsPwgRaster && caps.supportsJpeg
            val preferUrfFirst = preferMultiPageJob && caps != null && !caps.supportsPwgRaster && caps.supportsUrf
            val secondPlan = when {
                preferUrfFirst -> WirePlan.IPP_URF
                preferJpegFirst -> WirePlan.IPP_JPEG
                else -> WirePlan.IPP_PWG_RASTER
            }
            onSwitchStatus(
                when (secondPlan) {
                    WirePlan.IPP_JPEG -> "Printer rejected PDF; retrying via IPP JPEG..."
                    WirePlan.IPP_URF -> "Printer rejected PDF; rasterizing to IPP URF..."
                    else -> "Printer rejected PDF; rasterizing to PWG-Raster..."
                }
            )
            lastErr = try {
                return attempt(secondPlan)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                err
            }
        }

        val canTryUrfAfterPwg = WirePlan.IPP_URF !in tried &&
            !isUnreachableSocketError(lastErr) &&
            caps?.supportsUrf == true
        if (WirePlan.IPP_PWG_RASTER in tried && canTryUrfAfterPwg) {
            onSwitchStatus("PWG-Raster failed; retrying via IPP URF...")
            lastErr = try {
                return attempt(WirePlan.IPP_URF)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                err
            }
        }

        val canTryJpegAfterRaster = WirePlan.IPP_JPEG !in tried &&
            !isUnreachableSocketError(lastErr) &&
            (caps == null || caps.supportsJpeg)
        if ((WirePlan.IPP_PWG_RASTER in tried || WirePlan.IPP_URF in tried) && canTryJpegAfterRaster) {
            onSwitchStatus("Retrying via IPP JPEG...")
            lastErr = try {
                return attempt(WirePlan.IPP_JPEG)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                err
            }
        }

        if (lastErr is PartialJobException) throw lastErr

        val isLocalPlan = initialPlan in setOf(WirePlan.USB_ESCPR, WirePlan.USB_PCL, WirePlan.USB_PS, WirePlan.BT_ESCPOS)
        if (!isLocalPlan && allowFallback && preferredTransport == null && WirePlan.RAW_9100_ESCPR !in tried) {
            val reason = lastErr.message?.take(60)?.ifBlank { "IPP error" } ?: "IPP error"
            onSwitchStatus("IPP failed ($reason); switching to Raw TCP 9100 (ESC/P-R)...")
            try {
                return attempt(WirePlan.RAW_9100_ESCPR)
            } catch (ce: CancellationException) {
                throw ce
            } catch (fallbackErr: Throwable) {
                throw IllegalStateException(
                    "${lastErr.message ?: "IPP failed"} (ESC/P-R 9100 fallback: ${fallbackErr.message ?: "failed"})",
                    lastErr
                )
            }
        }

        throw lastErr
    }

    private suspend fun resolveIppPrinterAndCaps(
        printer: DiscoveredPrinter,
        preferredTransport: PrinterTransport?
    ): ResolvedTarget {
        val chosen = preferredTransport ?: printer.transport
        val isDirectStream = printer.isUsb ||
            printer.isBluetooth ||
            chosen == PrinterTransport.USB_ESCPR ||
            chosen == PrinterTransport.USB_PCL ||
            chosen == PrinterTransport.USB_POSTSCRIPT ||
            chosen == PrinterTransport.RAW_ESCPR ||
            chosen == PrinterTransport.RAW_PCL ||
            chosen == PrinterTransport.RAW_POSTSCRIPT ||
            chosen == PrinterTransport.BT_ESCPOS
        if (isDirectStream) {
            return ResolvedTarget(printer, printer.capabilities)
        }
        printer.capabilities?.let { return ResolvedTarget(printer, it) }

        var directAttemptedPort: Int? = null
        var directAttemptedPath: String? = null
        if (printer.transport != PrinterTransport.RAW_ESCPR) {
            directAttemptedPort = printer.port
            directAttemptedPath = printer.normalizedPath()
            val directRes = IppClient.getCapabilities(printer)
            directRes.getOrNull()?.let { caps ->
                return ResolvedTarget(printer.copy(capabilities = caps), caps)
            }
            val err = directRes.exceptionOrNull()
            if (err is IppClient.IppHttpException && err.httpStatus == 426 && !printer.isIpps) {
                for (ippsPort in listOf(printer.port, 443).distinct()) {
                    val ippsProbe = printer.copy(transport = PrinterTransport.IPPS, port = ippsPort)
                    val ippsCaps = IppClient.getCapabilities(ippsProbe).getOrNull()
                    if (ippsCaps != null) {
                        return ResolvedTarget(ippsProbe.copy(capabilities = ippsCaps), ippsCaps)
                    }
                }
            }
            if (err != null && isUnreachableSocketError(err)) {
                return ResolvedTarget(printer, null, unreachableError = err)
            }
        }

        val targetPort = if (printer.transport == PrinterTransport.RAW_ESCPR) 631 else printer.port
        val targetTransport = if (printer.isIpps) PrinterTransport.IPPS else PrinterTransport.IPP
        for (path in listOf("/ipp/print", "/ipp/printer", "/")) {
            if (targetPort == directAttemptedPort && path == directAttemptedPath) continue
            val probe = printer.copy(
                port = targetPort,
                resourcePath = path,
                transport = targetTransport
            )
            val res = IppClient.getCapabilities(probe)
            res.getOrNull()?.let { caps ->
                return ResolvedTarget(probe.copy(capabilities = caps), caps)
            }
            val err = res.exceptionOrNull()
            if (err != null && isUnreachableSocketError(err)) {
                return ResolvedTarget(printer, null, unreachableError = err)
            }
        }

        if (!printer.isIpps) {
            val paths = listOf(printer.normalizedPath(), "/ipp/print", "/ipp/printer").distinct()
            for (ippsPort in listOf(443, targetPort).distinct()) {
                for (path in paths) {
                    val ippsProbe = printer.copy(
                        port = ippsPort,
                        resourcePath = path,
                        transport = PrinterTransport.IPPS
                    )
                    val res = IppClient.getCapabilities(ippsProbe)
                    res.getOrNull()?.let { ippsCaps ->
                        return ResolvedTarget(ippsProbe.copy(capabilities = ippsCaps), ippsCaps)
                    }
                    val err = res.exceptionOrNull()
                    if (err != null && isUnreachableSocketError(err)) {
                        return ResolvedTarget(printer, null, unreachableError = err)
                    }
                }
            }
        }
        return ResolvedTarget(printer, null)
    }

    private fun isUnreachableSocketError(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is ConnectException || cur is SocketTimeoutException || cur is UnknownHostException) return true
            cur = cur.cause
        }
        return false
    }

    private suspend fun sendRawPdfOverIpp(
        printer: DiscoveredPrinter,
        info: PageRenderer.DocumentInfo,
        options: PrintJobOptions,
        onState: (JobState) -> Unit
    ) {
        val outerJob = currentCoroutineContext()[Job]
        val isJobCancelled: () -> Boolean = { outerJob?.isActive == false }
        val plan = WirePlan.IPP_PDF
        val totalBytes = info.stagedFile.length()
        onState(
            JobState.Sending(
                page = 1,
                totalPages = info.pageCount,
                progress = 0f,
                bytesSent = 0L,
                totalBytes = totalBytes,
                transportLabel = plan.label
            )
        )
        val res = IppClient.printDocument(
            printer = printer,
            documentFormat = "application/pdf",
            options = options,
            payloadLength = totalBytes
        ) { out ->
            streamFileWithProgress(out, info.stagedFile, isJobCancelled) { sent ->
                val frac = if (totalBytes > 0L) sent.toFloat() / totalBytes else 1f
                onState(
                    JobState.Sending(
                        page = 1,
                        totalPages = info.pageCount,
                        progress = frac.coerceIn(0f, 1f),
                        bytesSent = sent,
                        totalBytes = totalBytes,
                        transportLabel = plan.label
                    )
                )
            }
        }.getOrThrow()
        if (!res.success) error(res.statusMessage)
        awaitIppJobCompletion(printer, res, knownTotalPages = info.pageCount, onState = onState)
    }

    private suspend fun executeRasterPlan(
        context: Context,
        printer: DiscoveredPrinter,
        options: PrintJobOptions,
        plan: WirePlan,
        totalPages: Int,
        onState: (JobState) -> Unit,
        renderPage: (pageIndex: Int, effectiveOptions: PrintJobOptions, targetW: Int, targetH: Int) -> Bitmap?
    ) {
        val outerJob = currentCoroutineContext()[Job]
        val isJobCancelled: () -> Boolean = { outerJob?.isActive == false }

        when (plan) {
            WirePlan.IPP_PDF -> error("IPP_PDF is not a raster plan")

            WirePlan.IPP_PWG_RASTER -> {
                val pwgDpi = printer.capabilities?.resolvePwgDpi(options.dpi) ?: options.dpi
                val clamped = IppClient.clampOptionsToCapabilities(options, printer.capabilities)
                val basePwgOptions = if (pwgDpi != clamped.dpi) clamped.copy(dpi = pwgDpi) else clamped
                val mediaOverride = printer.capabilities?.mediaSupported?.let {
                    basePwgOptions.paperSize.resolvePwgMediaName(it)
                }
                val pwgFile = File.createTempFile("openprint_pwg_", ".bin", context.cacheDir)
                try {
                    val effectiveOptions = try {
                        writeStagedPwgFile(pwgFile, basePwgOptions, totalPages, plan, mediaOverride, onState, renderPage)
                    } catch (oom: OutOfMemoryError) {
                        if (basePwgOptions.dpi <= 300) throw oom
                        writeStagedPwgFile(pwgFile, basePwgOptions.copy(dpi = 300), totalPages, plan, mediaOverride, onState, renderPage)
                    }
                    val totalBytes = pwgFile.length()
                    val res = IppClient.printDocument(
                        printer = printer,
                        documentFormat = "image/pwg-raster",
                        options = effectiveOptions,
                        payloadLength = totalBytes
                    ) { out ->
                        streamFileWithProgress(out, pwgFile, isJobCancelled) { sent ->
                            val txFrac = if (totalBytes > 0L) sent.toFloat() / totalBytes else 1f
                            onState(
                                JobState.Sending(
                                    page = totalPages,
                                    totalPages = totalPages,
                                    progress = (0.45f + txFrac * 0.55f).coerceIn(0f, 1f),
                                    bytesSent = sent,
                                    totalBytes = totalBytes,
                                    transportLabel = plan.label
                                )
                            )
                        }
                    }.getOrThrow()
                    if (!res.success) error(res.statusMessage)
                    awaitIppJobCompletion(printer, res, knownTotalPages = totalPages, onState = onState)
                } finally {
                    pwgFile.delete()
                }
            }

            WirePlan.IPP_URF -> {
                val clamped = IppClient.clampOptionsToCapabilities(options, printer.capabilities)
                val baseUrfOptions = clamped.copy(dpi = clamped.dpi.coerceAtMost(300))
                val urfFile = File.createTempFile("openprint_urf_", ".bin", context.cacheDir)
                try {
                    val urfOptions = try {
                        writeStagedUrfFile(urfFile, baseUrfOptions, totalPages, plan, onState, renderPage)
                    } catch (oom: OutOfMemoryError) {
                        if (baseUrfOptions.dpi <= 150) throw oom
                        writeStagedUrfFile(urfFile, baseUrfOptions.copy(dpi = 150), totalPages, plan, onState, renderPage)
                    }
                    val totalBytes = urfFile.length()
                    val res = IppClient.printDocument(
                        printer = printer,
                        documentFormat = "image/urf",
                        options = urfOptions,
                        payloadLength = totalBytes
                    ) { out ->
                        streamFileWithProgress(out, urfFile, isJobCancelled) { sent ->
                            val txFrac = if (totalBytes > 0L) sent.toFloat() / totalBytes else 1f
                            onState(
                                JobState.Sending(
                                    page = totalPages,
                                    totalPages = totalPages,
                                    progress = (0.45f + txFrac * 0.55f).coerceIn(0f, 1f),
                                    bytesSent = sent,
                                    totalBytes = totalBytes,
                                    transportLabel = plan.label
                                )
                            )
                        }
                    }.getOrThrow()
                    if (!res.success) error(res.statusMessage)
                    awaitIppJobCompletion(printer, res, knownTotalPages = totalPages, onState = onState)
                } finally {
                    urfFile.delete()
                }
            }

            WirePlan.IPP_JPEG -> {
                val targetW = options.paperSize.effectiveWidth(options.dpi, options.orientation)
                val targetH = options.paperSize.effectiveHeight(options.dpi, options.orientation)
                var lastRes: IppClient.PrintJobResult? = null
                if (totalPages > 1 && options.duplexMode != DuplexMode.SIMPLEX) {
                    val multiRes = IppClient.printMultiDocumentJpeg(
                        printer = printer,
                        pageCount = totalPages,
                        options = options,
                        renderPageBytes = { pageIdx ->
                            onState(
                                JobState.Sending(
                                    page = pageIdx + 1,
                                    totalPages = totalPages,
                                    progress = pageIdx.toFloat() / totalPages.coerceAtLeast(1),
                                    transportLabel = plan.label
                                )
                            )
                            val bmp = renderPage(pageIdx, options, targetW, targetH)
                                ?: error("Failed to render page ${pageIdx + 1}")
                            try {
                                PageRenderer.encodeBitmapToJpegBytes(bmp)
                            } finally {
                                bmp.recycle()
                            }
                        },
                        onPageProgress = { pageIdx, sent, totalBytes ->
                            val pageFrac = if (totalBytes > 0L) sent.toFloat() / totalBytes else 1f
                            val overallFrac = (pageIdx + pageFrac) / totalPages.coerceAtLeast(1)
                            onState(
                                JobState.Sending(
                                    page = pageIdx + 1,
                                    totalPages = totalPages,
                                    progress = overallFrac.coerceIn(0f, 1f),
                                    bytesSent = sent,
                                    totalBytes = totalBytes,
                                    transportLabel = plan.label
                                )
                            )
                        }
                    )
                    if (multiRes != null) {
                        val res = multiRes.getOrThrow()
                        if (!res.success) error(res.statusMessage)
                        awaitIppJobCompletion(printer, res, knownTotalPages = totalPages, onState = onState)
                        return
                    }
                }
                for (pageIdx in 0 until totalPages) {
                    currentCoroutineContext().ensureActive()
                    onState(
                        JobState.Sending(
                            page = pageIdx + 1,
                            totalPages = totalPages,
                            progress = pageIdx.toFloat() / totalPages.coerceAtLeast(1),
                            transportLabel = plan.label
                        )
                    )
                    val bmp = renderPage(pageIdx, options, targetW, targetH)
                        ?: error("Failed to render page ${pageIdx + 1}")
                    val jpegBytes = try {
                        PageRenderer.encodeBitmapToJpegBytes(bmp)
                    } finally {
                        bmp.recycle()
                    }
                    val totalBytes = jpegBytes.size.toLong()
                    val pageName = if (totalPages > 1) "${options.jobName} (p${pageIdx + 1}/$totalPages)" else options.jobName
                    val pageOpts = options.copy(jobName = pageName)
                    val res = try {
                        IppClient.printDocument(
                            printer = printer,
                            documentFormat = "image/jpeg",
                            options = pageOpts,
                            payloadLength = totalBytes
                        ) { out ->
                            streamBytesWithProgress(out, jpegBytes, isJobCancelled) { sent ->
                                val pageFrac = if (totalBytes > 0L) sent.toFloat() / totalBytes else 1f
                                val overallFrac = (pageIdx + pageFrac) / totalPages.coerceAtLeast(1)
                                onState(
                                    JobState.Sending(
                                        page = pageIdx + 1,
                                        totalPages = totalPages,
                                        progress = overallFrac.coerceIn(0f, 1f),
                                        bytesSent = sent,
                                        totalBytes = totalBytes,
                                        transportLabel = plan.label
                                    )
                                )
                            }
                        }.getOrThrow()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (err: Throwable) {
                        if (pageIdx > 0) throw PartialJobException(err.message ?: "Page ${pageIdx + 1} failed", err)
                        throw err
                    }
                    if (!res.success) {
                        if (pageIdx > 0) {
                            throw PartialJobException(res.statusMessage, IllegalStateException(res.statusMessage))
                        }
                        error(res.statusMessage)
                    }
                    lastRes = res
                }
                if (lastRes != null) {
                    awaitIppJobCompletion(printer, lastRes, knownTotalPages = totalPages, onState = onState)
                } else {
                    onState(JobState.Completed("Printed $totalPages page(s) via JPEG"))
                }
            }

            WirePlan.RAW_9100_ESCPR, WirePlan.USB_ESCPR -> {
                if (plan == WirePlan.USB_ESCPR && !UsbPrinterTransport.hasPermission(context, printer)) {
                    onState(JobState.Preparing("Waiting for USB printer permission..."))
                    if (!UsbPrinterTransport.ensurePermission(context, printer)) {
                        error("USB permission denied for ${printer.name}")
                    }
                }
                val clamped = IppClient.clampOptionsToCapabilities(options, printer.capabilities)
                var escprOptions = clamped.copy(dpi = EscprEncoder.ESCPR_BASE_DPI)
                var targetW = escprOptions.paperSize.effectiveWidth(escprOptions.dpi, escprOptions.orientation)
                var targetH = escprOptions.paperSize.effectiveHeight(escprOptions.dpi, escprOptions.orientation)
                val pixels = try {
                    allocatePixelBuffer(targetW, targetH)
                } catch (_: OutOfMemoryError) {
                    escprOptions = clamped.copy(dpi = 180)
                    targetW = escprOptions.paperSize.effectiveWidth(escprOptions.dpi, escprOptions.orientation)
                    targetH = escprOptions.paperSize.effectiveHeight(escprOptions.dpi, escprOptions.orientation)
                    allocatePixelBuffer(targetW, targetH)
                }
                val isColor = escprOptions.colorMode == ColorMode.COLOR

                withContext(Dispatchers.IO) {
                    val outerContext = currentCoroutineContext()
                    withEscprOutputStream(context, printer, plan) { baseOut ->
                        val countingOut = CountingOutputStream(baseOut)
                        EscprEncoder.writeJobHeader(countingOut, targetW, targetH, escprOptions)
                        for (pageIdx in 0 until totalPages) {
                            outerContext.ensureActive()
                            onState(
                                JobState.Sending(
                                    page = pageIdx + 1,
                                    totalPages = totalPages,
                                    progress = pageIdx.toFloat() / totalPages.coerceAtLeast(1),
                                    bytesSent = countingOut.bytesWritten,
                                    transportLabel = plan.label
                                )
                            )
                            val bmp = renderPage(pageIdx, escprOptions, targetW, targetH)
                                ?: error("Failed to render page ${pageIdx + 1}")
                            try {
                                bmp.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                            } finally {
                                bmp.recycle()
                            }
                            EscprEncoder.writePageStart(countingOut)
                            EscprEncoder.writePageRasterData(countingOut, targetW, targetH, pixels, isColor)
                            EscprEncoder.writePageEnd(countingOut, hasMorePages = pageIdx < totalPages - 1)
                            onState(
                                JobState.Sending(
                                    page = pageIdx + 1,
                                    totalPages = totalPages,
                                    progress = (pageIdx + 1).toFloat() / totalPages.coerceAtLeast(1),
                                    bytesSent = countingOut.bytesWritten,
                                    transportLabel = plan.label
                                )
                            )
                        }
                        EscprEncoder.writeJobEnd(countingOut, duplexEnabled = escprOptions.duplexMode != DuplexMode.SIMPLEX)
                        countingOut.flush()
                    }
                }
                onState(JobState.Completed("Sent $totalPages page(s) via ${plan.label}"))
            }

            WirePlan.RAW_9100_PCL, WirePlan.USB_PCL,
            WirePlan.RAW_9100_PS, WirePlan.USB_PS,
            WirePlan.BT_ESCPOS -> {
                if ((plan == WirePlan.USB_PCL || plan == WirePlan.USB_PS) &&
                    !UsbPrinterTransport.hasPermission(context, printer)
                ) {
                    onState(JobState.Preparing("Waiting for USB printer permission..."))
                    if (!UsbPrinterTransport.ensurePermission(context, printer)) {
                        error("USB permission denied for ${printer.name}")
                    }
                }
                val clamped = IppClient.clampOptionsToCapabilities(options, printer.capabilities)
                var targetDpi = when (plan) {
                    WirePlan.BT_ESCPOS -> EscposEncoder.THERMAL_DPI
                    WirePlan.RAW_9100_PCL, WirePlan.USB_PCL -> Pcl5Encoder.PCL_DEFAULT_DPI
                    else -> PostScriptEncoder.PS_DEFAULT_DPI
                }
                var effectiveOptions = clamped.copy(dpi = targetDpi)
                var targetW: Int
                var targetH: Int
                if (plan == WirePlan.BT_ESCPOS) {
                    targetW = if (effectiveOptions.paperSize == PaperSize.A5) {
                        EscposEncoder.WIDTH_58MM_PX
                    } else {
                        EscposEncoder.WIDTH_80MM_PX
                    }
                    val aspectH = (targetW * (effectiveOptions.paperSize.heightMm.toFloat() /
                        effectiveOptions.paperSize.widthMm.coerceAtLeast(1))).toInt()
                    targetH = aspectH.coerceIn(128, 2400)
                } else {
                    targetW = effectiveOptions.paperSize.effectiveWidth(targetDpi, effectiveOptions.orientation)
                    targetH = effectiveOptions.paperSize.effectiveHeight(targetDpi, effectiveOptions.orientation)
                }
                val pixels = try {
                    allocatePixelBuffer(targetW, targetH)
                } catch (oom: OutOfMemoryError) {
                    if (plan == WirePlan.BT_ESCPOS || targetDpi <= 150) throw oom
                    targetDpi = 150
                    effectiveOptions = clamped.copy(dpi = targetDpi)
                    targetW = effectiveOptions.paperSize.effectiveWidth(targetDpi, effectiveOptions.orientation)
                    targetH = effectiveOptions.paperSize.effectiveHeight(targetDpi, effectiveOptions.orientation)
                    allocatePixelBuffer(targetW, targetH)
                }

                withContext(Dispatchers.IO) {
                    val outerContext = currentCoroutineContext()
                    withEscprOutputStream(context, printer, plan) { baseOut ->
                        val countingOut = CountingOutputStream(baseOut)
                        val copyCount = if (plan == WirePlan.BT_ESCPOS) effectiveOptions.copies.coerceIn(1, 99) else 1
                        when (plan) {
                            WirePlan.BT_ESCPOS -> EscposEncoder.writeInit(countingOut)
                            WirePlan.RAW_9100_PCL, WirePlan.USB_PCL -> Pcl5Encoder.writeJobHeader(countingOut, effectiveOptions)
                            else -> PostScriptEncoder.writeJobHeader(countingOut, effectiveOptions, totalPages)
                        }
                        for (copyIdx in 0 until copyCount) {
                            for (pageIdx in 0 until totalPages) {
                                outerContext.ensureActive()
                                onState(
                                    JobState.Sending(
                                        page = pageIdx + 1,
                                        totalPages = totalPages,
                                        progress = pageIdx.toFloat() / totalPages.coerceAtLeast(1),
                                        bytesSent = countingOut.bytesWritten,
                                        transportLabel = plan.label
                                    )
                                )
                                val bmp = renderPage(pageIdx, effectiveOptions, targetW, targetH)
                                    ?: error("Failed to render page ${pageIdx + 1}")
                                try {
                                    bmp.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                                } finally {
                                    bmp.recycle()
                                }
                                when (plan) {
                                    WirePlan.BT_ESCPOS -> EscposEncoder.writeRasterImage(countingOut, targetW, targetH, pixels)
                                    WirePlan.RAW_9100_PCL, WirePlan.USB_PCL -> Pcl5Encoder.writePageRaster(countingOut, targetW, targetH, pixels)
                                    else -> PostScriptEncoder.writePageRaster(countingOut, pageIdx + 1, targetW, targetH, pixels, effectiveOptions)
                                }
                                onState(
                                    JobState.Sending(
                                        page = pageIdx + 1,
                                        totalPages = totalPages,
                                        progress = (pageIdx + 1).toFloat() / totalPages.coerceAtLeast(1),
                                        bytesSent = countingOut.bytesWritten,
                                        transportLabel = plan.label
                                    )
                                )
                            }
                            if (plan == WirePlan.BT_ESCPOS && copyIdx < copyCount - 1) {
                                EscposEncoder.writeFeedAndCut(countingOut)
                            }
                        }
                        when (plan) {
                            WirePlan.BT_ESCPOS -> EscposEncoder.writeFeedAndCut(countingOut)
                            WirePlan.RAW_9100_PCL, WirePlan.USB_PCL -> Pcl5Encoder.writeJobEnd(countingOut)
                            else -> PostScriptEncoder.writeJobEnd(countingOut)
                        }
                        countingOut.flush()
                    }
                }
                onState(JobState.Completed("Sent $totalPages page(s) via ${plan.label}"))
            }
        }
    }

    private suspend fun writeStagedUrfFile(
        urfFile: File,
        options: PrintJobOptions,
        totalPages: Int,
        plan: WirePlan,
        onState: (JobState) -> Unit,
        renderPage: (pageIndex: Int, effectiveOptions: PrintJobOptions, targetW: Int, targetH: Int) -> Bitmap?
    ): PrintJobOptions {
        val targetW = options.paperSize.effectiveWidth(options.dpi, options.orientation)
        val targetH = options.paperSize.effectiveHeight(options.dpi, options.orientation)
        val pixels = allocatePixelBuffer(targetW, targetH)
        BufferedOutputStream(FileOutputStream(urfFile), 32768).use { fOut ->
            UrfEncoder.writeStreamHeader(fOut, totalPages)
            for (pageIdx in 0 until totalPages) {
                currentCoroutineContext().ensureActive()
                onState(
                    JobState.Sending(
                        page = pageIdx + 1,
                        totalPages = totalPages,
                        progress = (pageIdx.toFloat() / totalPages.coerceAtLeast(1)) * 0.45f,
                        transportLabel = "Rasterizing ${plan.label}"
                    )
                )
                val bmp = renderPage(pageIdx, options, targetW, targetH)
                    ?: error("Failed to render page ${pageIdx + 1}")
                try {
                    bmp.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                } finally {
                    bmp.recycle()
                }
                UrfEncoder.writePage(fOut, targetW, targetH, pixels, options)
            }
            fOut.flush()
        }
        return options
    }

    private suspend fun writeStagedPwgFile(
        pwgFile: File,
        options: PrintJobOptions,
        total: Int,
        plan: WirePlan,
        mediaNameOverride: String?,
        onState: (JobState) -> Unit,
        renderPage: (pageIndex: Int, effectiveOptions: PrintJobOptions, targetW: Int, targetH: Int) -> Bitmap?
    ): PrintJobOptions {
        val targetW = options.paperSize.effectiveWidth(options.dpi, options.orientation)
        val targetH = options.paperSize.effectiveHeight(options.dpi, options.orientation)
        val pixels = IntArray(targetW * targetH)
        BufferedOutputStream(FileOutputStream(pwgFile), 32768).use { fOut ->
            PwgRasterEncoder.writeStreamHeader(fOut)
            for (pageIdx in 0 until total) {
                currentCoroutineContext().ensureActive()
                onState(
                    JobState.Sending(
                        page = pageIdx + 1,
                        totalPages = total,
                        progress = (pageIdx.toFloat() / total.coerceAtLeast(1)) * 0.45f,
                        transportLabel = "Rasterizing ${plan.label}"
                    )
                )
                val bmp = renderPage(pageIdx, options, targetW, targetH)
                    ?: error("Failed to render page ${pageIdx + 1}")
                try {
                    bmp.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                } finally {
                    bmp.recycle()
                }
                PwgRasterEncoder.writePage(
                    out = fOut,
                    width = targetW,
                    height = targetH,
                    argbPixels = pixels,
                    options = options,
                    totalPages = total,
                    mediaNameOverride = mediaNameOverride
                )
            }
            fOut.flush()
        }
        return options
    }

    private fun renderBitmapToTargetPage(
        src: Bitmap,
        targetW: Int,
        targetH: Int,
        options: PrintJobOptions
    ): Bitmap {
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            val normDeg = ((options.rotationDegrees % 360) + 360) % 360
            val srcW = src.width.toFloat().coerceAtLeast(1f)
            val srcH = src.height.toFloat().coerceAtLeast(1f)
            val quarterTurn = normDeg == 90 || normDeg == 270
            val effW = if (quarterTurn) srcH else srcW
            val effH = if (quarterTurn) srcW else srcH
            val fitInside = !options.borderless && options.fitToPage
            val scale = if (fitInside) minOf(targetW / effW, targetH / effH) else maxOf(targetW / effW, targetH / effH)
            val matrix = Matrix().apply {
                postTranslate(-srcW / 2f, -srcH / 2f)
                if (normDeg != 0) postRotate(normDeg.toFloat())
                postScale(scale, scale)
                postTranslate(targetW / 2f, targetH / 2f)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            PageRenderer.buildColorAdjustmentArray(
                options.brightness,
                options.contrast,
                options.saturation
            )?.let { arr ->
                paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(arr))
            }
            canvas.drawBitmap(src, matrix, paint)
            return out
        } catch (t: Throwable) {
            out.recycle()
            throw t
        }
    }

    private suspend fun awaitIppJobCompletion(
        printer: DiscoveredPrinter,
        submitResult: IppClient.PrintJobResult,
        knownTotalPages: Int? = null,
        onState: (JobState) -> Unit
    ) {
        val jobId = submitResult.jobId
        if (jobId == null || submitResult.jobState == 9) {
            onState(JobState.Completed(submitResult.statusMessage))
            return
        }

        val initialDetail = if (knownTotalPages != null && knownTotalPages > 0) {
            "Printer feeding page 1 of $knownTotalPages..."
        } else {
            "Printer processing job #$jobId..."
        }

        onState(
            JobState.PrinterProcessing(
                jobId = jobId,
                detail = initialDetail,
                progress = if (knownTotalPages != null && knownTotalPages > 0) 0f else null,
                pagesCompleted = 0,
                totalPages = knownTotalPages
            )
        )

        repeat(15) { attempt ->
            currentCoroutineContext().ensureActive()
            delay(1000)
            val statusRes = IppClient.getJobStatus(printer, jobId)
            val status = statusRes.getOrNull()
            if (status == null) {
                val err = statusRes.exceptionOrNull()
                if (err is IppClient.IppStatusException && err.ippStatus in setOf(0x0406, 0x0407)) {
                    // Printer lacks Get-Job-Attributes or already purged the finished job.
                    onState(JobState.Completed(submitResult.statusMessage))
                    return
                }
                return@repeat
            }

            val total = status.impressionsTotal ?: knownTotalPages
            val completed = status.impressionsCompleted ?: 0
            val pageFraction = if (total != null && total > 0) {
                (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }
            val alerts = status.reasons.filter { r ->
                r.contains("empty") || r.contains("jam") || r.contains("open") || r.contains("needed") || r.contains("error")
            }

            when (status.jobState) {
                9 -> {
                    onState(JobState.Completed("Printed cleanly (job #$jobId)"))
                    return
                }
                7 -> {
                    onState(JobState.Cancelled)
                    return
                }
                8 -> {
                    val reasonText = status.reasons.joinToString(", ").ifBlank { "aborted by printer" }
                    onState(JobState.Failed("Job #$jobId aborted: $reasonText"))
                    return
                }
                else -> {
                    val pageText = if (total != null && total > 0) {
                        val curr = (completed + 1).coerceAtMost(total)
                        if (completed >= total) "All $total pages printed (ejecting to tray)" else "Printing page $curr of $total"
                    } else {
                        "Printer ${status.stateLabel} job #$jobId"
                    }
                    onState(
                        JobState.PrinterProcessing(
                            jobId = jobId,
                            detail = pageText,
                            progress = pageFraction,
                            pagesCompleted = status.impressionsCompleted,
                            totalPages = total,
                            printerWarnings = alerts
                        )
                    )
                }
            }
        }
        onState(JobState.Completed("Submitted to ${printer.name} (job #$jobId)"))
    }

    private fun streamBytesWithProgress(
        out: OutputStream,
        data: ByteArray,
        isCancelled: () -> Boolean = { false },
        onSent: (Long) -> Unit
    ) {
        val chunk = 16 * 1024
        var off = 0
        while (off < data.size) {
            if (isCancelled()) throw CancellationException("Cancelled")
            val n = minOf(chunk, data.size - off)
            out.write(data, off, n)
            off += n
            onSent(off.toLong())
        }
    }

    private fun streamFileWithProgress(
        out: OutputStream,
        file: File,
        isCancelled: () -> Boolean = { false },
        onSent: (Long) -> Unit
    ) {
        val buf = ByteArray(16 * 1024)
        var totalSent = 0L
        FileInputStream(file).use { input ->
            while (true) {
                if (isCancelled()) throw CancellationException("Cancelled")
                val n = input.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                totalSent += n
                onSent(totalSent)
            }
        }
    }

    private class CountingOutputStream(private val delegate: OutputStream) : OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len
        }

        override fun flush() {
            delegate.flush()
        }
    }

    /**
     * Executes an Android System PrintService ParcelFileDescriptor (always PDF from Android PrintSpooler).
     */
    suspend fun printSystemSpoolPdf(
        context: Context,
        printer: DiscoveredPrinter,
        pfd: ParcelFileDescriptor,
        options: PrintJobOptions,
        isCancelled: () -> Boolean,
        onProgress: (fraction: Float, statusText: String) -> Unit = { _, _ -> }
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            onProgress(0.05f, "Inspecting ${printer.name} capabilities")
            val resolved = resolveIppPrinterAndCaps(printer, options.preferredTransport)
            val activePrinter = resolved.printer
            val caps = resolved.capabilities
            val allowFallback = PrinterStore.isEscprFallbackEnabled(context)

            if (resolved.unreachableError != null) {
                if (allowFallback && options.preferredTransport == null) {
                    onProgress(0.15f, "Switching to ESC/P-R 9100 fallback")
                    return@withContext Result.success(
                        executeSystemPlan(context, activePrinter, pfd, options, WirePlan.RAW_9100_ESCPR, isCancelled, onProgress)
                    )
                }
                throw resolved.unreachableError
            }

            val plan = selectWirePlan(
                printer = activePrinter,
                isPdfSource = true,
                capabilities = caps,
                allowEscprFallback = allowFallback,
                preferredTransport = options.preferredTransport
            )

            val resultMsg = executeWithPlanFallbacks(
                initialPlan = plan,
                caps = caps,
                allowFallback = allowFallback,
                preferredTransport = options.preferredTransport,
                preferMultiPageJob = options.duplexMode != DuplexMode.SIMPLEX,
                onSwitchStatus = { msg -> onProgress(0.10f, msg) }
            ) { chosenPlan ->
                executeSystemPlan(context, activePrinter, pfd, options, chosenPlan, isCancelled, onProgress)
            }
            Result.success(resultMsg)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun executeSystemPlan(
        context: Context,
        printer: DiscoveredPrinter,
        pfd: ParcelFileDescriptor,
        options: PrintJobOptions,
        plan: WirePlan,
        isCancelled: () -> Boolean,
        onProgress: (fraction: Float, statusText: String) -> Unit
    ): String {
        val outerJob = currentCoroutineContext()[Job]
        val isCombinedCancelled: () -> Boolean = { isCancelled() || outerJob?.isActive == false }
        runCatching { android.system.Os.lseek(pfd.fileDescriptor, 0L, android.system.OsConstants.SEEK_SET) }

        return when (plan) {
            WirePlan.IPP_PDF -> {
                val pdfTemp = File.createTempFile("openprint_sys_pdf_", ".pdf", context.cacheDir)
                try {
                    ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.dup(pfd.fileDescriptor)).use { src ->
                        FileOutputStream(pdfTemp).use { dst -> src.copyTo(dst) }
                    }
                    if (isCombinedCancelled()) throw CancellationException("Cancelled")
                    val totalBytes = pdfTemp.length()
                    val res = IppClient.printDocument(
                        printer = printer,
                        documentFormat = "application/pdf",
                        options = options,
                        payloadLength = totalBytes
                    ) { out ->
                        streamFileWithProgress(out, pdfTemp, isCombinedCancelled) { sent ->
                            val f = if (totalBytes > 0L) sent.toFloat() / totalBytes else 1f
                            onProgress(0.1f + f * 0.85f, "Sending PDF (${(f * 100).toInt()}%)")
                        }
                    }.getOrThrow()
                    if (!res.success) error(res.statusMessage)
                    onProgress(1f, res.statusMessage)
                    res.statusMessage
                } finally {
                    pdfTemp.delete()
                }
            }

            WirePlan.IPP_PWG_RASTER -> {
                val pwgDpi = printer.capabilities?.resolvePwgDpi(options.dpi) ?: options.dpi
                val clamped = IppClient.clampOptionsToCapabilities(options, printer.capabilities)
                val basePwgOptions = if (pwgDpi != clamped.dpi) clamped.copy(dpi = pwgDpi) else clamped
                val mediaOverride = printer.capabilities?.mediaSupported?.let {
                    basePwgOptions.paperSize.resolvePwgMediaName(it)
                }
                val pwgFile = File.createTempFile("openprint_sys_pwg_", ".bin", context.cacheDir)
                try {
                    val effectiveOptions = try {
                        writeSystemPwgFile(pwgFile, pfd, basePwgOptions, mediaOverride, isCombinedCancelled, onProgress)
                    } catch (oom: OutOfMemoryError) {
                        if (basePwgOptions.dpi <= 300) throw oom
                        runCatching { android.system.Os.lseek(pfd.fileDescriptor, 0L, android.system.OsConstants.SEEK_SET) }
                        writeSystemPwgFile(pwgFile, pfd, basePwgOptions.copy(dpi = 300), mediaOverride, isCombinedCancelled, onProgress)
                    }
                    if (isCombinedCancelled()) throw CancellationException("Cancelled")
                    val totalBytes = pwgFile.length()
                    val res = IppClient.printDocument(
                        printer = printer,
                        documentFormat = "image/pwg-raster",
                        options = effectiveOptions,
                        payloadLength = totalBytes
                    ) { out ->
                        streamFileWithProgress(out, pwgFile, isCombinedCancelled) { sent ->
                            val f = if (totalBytes > 0L) sent.toFloat() / totalBytes else 1f
                            onProgress(0.5f + f * 0.45f, "Sending raster (${(f * 100).toInt()}%)")
                        }
                    }.getOrThrow()
                    if (!res.success) error(res.statusMessage)
                    onProgress(1f, res.statusMessage)
                    res.statusMessage
                } finally {
                    pwgFile.delete()
                }
            }

            WirePlan.IPP_URF -> {
                val clamped = IppClient.clampOptionsToCapabilities(options, printer.capabilities)
                val urfOptions = clamped.copy(dpi = clamped.dpi.coerceAtMost(300))
                val targetW = urfOptions.paperSize.pixelWidth(urfOptions.dpi)
                val targetH = urfOptions.paperSize.pixelHeight(urfOptions.dpi)
                val pixels = IntArray(targetW * targetH)
                val urfFile = File.createTempFile("openprint_sys_urf_", ".bin", context.cacheDir)
                try {
                    var renderedPages = 0
                    BufferedOutputStream(FileOutputStream(urfFile), 32768).use { fOut ->
                        PageRenderer.renderPfdPagesToBitmaps(
                            pfd = pfd,
                            targetWidth = targetW,
                            targetHeight = targetH,
                            fitInside = !urfOptions.borderless && urfOptions.fitToPage
                        ) { idx, total, bmp ->
                            if (isCombinedCancelled()) return@renderPfdPagesToBitmaps false
                            if (renderedPages == 0) {
                                UrfEncoder.writeStreamHeader(fOut, total)
                            }
                            onProgress(idx.toFloat() / total.coerceAtLeast(1) * 0.45f, "Rasterizing URF ${idx + 1}/$total")
                            bmp.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                            UrfEncoder.writePage(fOut, targetW, targetH, pixels, urfOptions)
                            renderedPages++
                            true
                        }
                    }
                    if (isCombinedCancelled()) throw CancellationException("Cancelled")
                    if (renderedPages == 0) error("Document contains no printable pages")
                    val totalBytes = urfFile.length()
                    val res = IppClient.printDocument(
                        printer = printer,
                        documentFormat = "image/urf",
                        options = urfOptions,
                        payloadLength = totalBytes
                    ) { out ->
                        streamFileWithProgress(out, urfFile, isCombinedCancelled) { sent ->
                            val f = if (totalBytes > 0L) sent.toFloat() / totalBytes else 1f
                            onProgress(0.5f + f * 0.45f, "Sending URF (${(f * 100).toInt()}%)")
                        }
                    }.getOrThrow()
                    if (!res.success) error(res.statusMessage)
                    onProgress(1f, res.statusMessage)
                    res.statusMessage
                } finally {
                    urfFile.delete()
                }
            }

            WirePlan.IPP_JPEG -> {
                val stagedJpegs = mutableListOf<File>()
                var sentPages = 0
                try {
                    PageRenderer.renderPfdPagesToBitmaps(
                        pfd = pfd,
                        targetWidth = options.paperSize.pixelWidth(options.dpi),
                        targetHeight = options.paperSize.pixelHeight(options.dpi),
                        fitInside = !options.borderless && options.fitToPage
                    ) { idx, total, bmp ->
                        if (isCombinedCancelled()) return@renderPfdPagesToBitmaps false
                        val jpegBytes = PageRenderer.encodeBitmapToJpegBytes(bmp)
                        val tmp = File.createTempFile("openprint_sys_jpg_${idx}_", ".jpg", context.cacheDir)
                        tmp.writeBytes(jpegBytes)
                        stagedJpegs += tmp
                        onProgress((idx + 1).toFloat() / total.coerceAtLeast(1) * 0.45f, "Preparing page ${idx + 1} of $total")
                        true
                    }
                    if (isCombinedCancelled()) throw CancellationException("Cancelled")
                    if (stagedJpegs.isEmpty()) error("Document contains no printable pages")
                    val total = stagedJpegs.size
                    if (options.duplexMode != DuplexMode.SIMPLEX && total > 1) {
                        val multiRes = IppClient.printMultiDocumentJpeg(
                            printer = printer,
                            pageCount = total,
                            options = options,
                            renderPageBytes = { pageIdx -> stagedJpegs[pageIdx].readBytes() },
                            onPageProgress = { pageIdx, sent, totalBytes ->
                                val pageFrac = if (totalBytes > 0L) sent.toFloat() / totalBytes else 1f
                                val overall = (pageIdx + pageFrac) / total.coerceAtLeast(1)
                                onProgress(0.45f + overall * 0.55f, "Sending page ${pageIdx + 1} of $total")
                            }
                        )
                        if (multiRes != null) {
                            val res = multiRes.getOrThrow()
                            if (!res.success) error(res.statusMessage)
                            onProgress(1f, res.statusMessage)
                            return res.statusMessage
                        }
                    }
                    for ((idx, file) in stagedJpegs.withIndex()) {
                        if (isCombinedCancelled()) throw CancellationException("Cancelled")
                        val jpegBytes = file.readBytes()
                        val pageName = if (total > 1) "${options.jobName} (p${idx + 1}/$total)" else options.jobName
                        val res = try {
                            IppClient.printDocument(
                                printer = printer,
                                documentFormat = "image/jpeg",
                                options = options.copy(jobName = pageName),
                                payloadLength = jpegBytes.size.toLong()
                            ) { out ->
                                streamBytesWithProgress(out, jpegBytes, isCombinedCancelled) {}
                            }.getOrThrow()
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (err: Throwable) {
                            if (idx > 0) throw PartialJobException(err.message ?: "Page ${idx + 1} failed", err)
                            throw err
                        }
                        if (!res.success) {
                            if (idx > 0) {
                                throw PartialJobException(res.statusMessage, IllegalStateException(res.statusMessage))
                            }
                            error(res.statusMessage)
                        }
                        sentPages++
                        onProgress(0.45f + sentPages.toFloat() / total.coerceAtLeast(1) * 0.55f, "Sent page $sentPages of $total")
                    }
                    "Printed $sentPages page(s) via JPEG"
                } finally {
                    stagedJpegs.forEach { it.delete() }
                }
            }

            WirePlan.RAW_9100_ESCPR, WirePlan.USB_ESCPR -> {
                if (plan == WirePlan.USB_ESCPR && !UsbPrinterTransport.hasPermission(context, printer)) {
                    if (!UsbPrinterTransport.ensurePermission(context, printer)) {
                        error("USB permission denied for ${printer.name}")
                    }
                }
                val clamped = IppClient.clampOptionsToCapabilities(options, printer.capabilities)
                var escprOptions = clamped.copy(dpi = EscprEncoder.ESCPR_BASE_DPI)
                var targetW = escprOptions.paperSize.pixelWidth(escprOptions.dpi)
                var targetH = escprOptions.paperSize.pixelHeight(escprOptions.dpi)
                val pixels = try {
                    allocatePixelBuffer(targetW, targetH)
                } catch (_: OutOfMemoryError) {
                    escprOptions = clamped.copy(dpi = 180)
                    targetW = escprOptions.paperSize.pixelWidth(escprOptions.dpi)
                    targetH = escprOptions.paperSize.pixelHeight(escprOptions.dpi)
                    allocatePixelBuffer(targetW, targetH)
                }
                val isColor = escprOptions.colorMode == ColorMode.COLOR
                var sentPages = 0
                withEscprOutputStream(context, printer, plan) { out ->
                    EscprEncoder.writeJobHeader(out, targetW, targetH, escprOptions)
                    PageRenderer.renderPfdPagesToBitmaps(
                        pfd = pfd,
                        targetWidth = targetW,
                        targetHeight = targetH,
                        fitInside = !escprOptions.borderless && escprOptions.fitToPage
                    ) { idx, total, bmp ->
                        if (isCombinedCancelled()) return@renderPfdPagesToBitmaps false
                        onProgress(idx.toFloat() / total.coerceAtLeast(1), "Sending ESC/P-R page ${idx + 1} of $total")
                        bmp.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                        EscprEncoder.writePageStart(out)
                        EscprEncoder.writePageRasterData(out, targetW, targetH, pixels, isColor)
                        EscprEncoder.writePageEnd(out, hasMorePages = idx < total - 1)
                        sentPages++
                        onProgress(sentPages.toFloat() / total.coerceAtLeast(1), "Sent page $sentPages of $total")
                        true
                    }
                    if (isCombinedCancelled()) throw CancellationException("Cancelled")
                    if (sentPages == 0) error("Document contains no printable pages")
                    EscprEncoder.writeJobEnd(out, duplexEnabled = escprOptions.duplexMode != DuplexMode.SIMPLEX)
                    out.flush()
                }
                onProgress(1f, "Printed $sentPages page(s) via ${plan.label}")
                "Printed $sentPages page(s) via ${plan.label}"
            }

            WirePlan.RAW_9100_PCL, WirePlan.USB_PCL,
            WirePlan.RAW_9100_PS, WirePlan.USB_PS,
            WirePlan.BT_ESCPOS -> {
                if ((plan == WirePlan.USB_PCL || plan == WirePlan.USB_PS) &&
                    !UsbPrinterTransport.hasPermission(context, printer)
                ) {
                    if (!UsbPrinterTransport.ensurePermission(context, printer)) {
                        error("USB permission denied for ${printer.name}")
                    }
                }
                val clamped = IppClient.clampOptionsToCapabilities(options, printer.capabilities)
                val targetDpi = when (plan) {
                    WirePlan.BT_ESCPOS -> EscposEncoder.THERMAL_DPI
                    WirePlan.RAW_9100_PCL, WirePlan.USB_PCL -> Pcl5Encoder.PCL_DEFAULT_DPI
                    else -> PostScriptEncoder.PS_DEFAULT_DPI
                }
                val effectiveOptions = clamped.copy(dpi = targetDpi)
                val targetW = if (plan == WirePlan.BT_ESCPOS) {
                    EscposEncoder.WIDTH_80MM_PX
                } else {
                    effectiveOptions.paperSize.pixelWidth(targetDpi)
                }
                val targetH = if (plan == WirePlan.BT_ESCPOS) {
                    (targetW * (effectiveOptions.paperSize.heightMm.toFloat() /
                        effectiveOptions.paperSize.widthMm.coerceAtLeast(1))).toInt().coerceIn(128, 2400)
                } else {
                    effectiveOptions.paperSize.pixelHeight(targetDpi)
                }
                val pixels = IntArray(targetW * targetH)
                var sentPages = 0
                withEscprOutputStream(context, printer, plan) { out ->
                    PageRenderer.renderPfdPagesToBitmaps(
                        pfd = pfd,
                        targetWidth = targetW,
                        targetHeight = targetH,
                        fitInside = !effectiveOptions.borderless && escprFitToPage(effectiveOptions)
                    ) { idx, total, bmp ->
                        if (isCombinedCancelled()) return@renderPfdPagesToBitmaps false
                        if (sentPages == 0) {
                            when (plan) {
                                WirePlan.BT_ESCPOS -> EscposEncoder.writeInit(out)
                                WirePlan.RAW_9100_PCL, WirePlan.USB_PCL -> Pcl5Encoder.writeJobHeader(out, effectiveOptions)
                                else -> PostScriptEncoder.writeJobHeader(out, effectiveOptions, total)
                            }
                        }
                        onProgress(idx.toFloat() / total.coerceAtLeast(1), "Sending ${plan.label} page ${idx + 1} of $total")
                        bmp.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                        when (plan) {
                            WirePlan.BT_ESCPOS -> EscposEncoder.writeRasterImage(out, targetW, targetH, pixels)
                            WirePlan.RAW_9100_PCL, WirePlan.USB_PCL -> Pcl5Encoder.writePageRaster(out, targetW, targetH, pixels)
                            else -> PostScriptEncoder.writePageRaster(out, idx + 1, targetW, targetH, pixels, effectiveOptions)
                        }
                        sentPages++
                        onProgress(sentPages.toFloat() / total.coerceAtLeast(1), "Sent page $sentPages of $total")
                        true
                    }
                    if (isCombinedCancelled()) throw CancellationException("Cancelled")
                    if (sentPages == 0) error("Document contains no printable pages")
                    when (plan) {
                        WirePlan.BT_ESCPOS -> EscposEncoder.writeFeedAndCut(out)
                        WirePlan.RAW_9100_PCL, WirePlan.USB_PCL -> Pcl5Encoder.writeJobEnd(out)
                        else -> PostScriptEncoder.writeJobEnd(out)
                    }
                    out.flush()
                }
                onProgress(1f, "Printed $sentPages page(s) via ${plan.label}")
                "Printed $sentPages page(s) via ${plan.label}"
            }
        }
    }

    private fun escprFitToPage(options: PrintJobOptions): Boolean = options.fitToPage

    /**
     * Executes printer maintenance (`Nozzle Check`, `Head Cleaning`, `Power Ink Flush`, or
     * `Head Alignment`) via REMOTE1 over USB OTG / TCP 9100 or printable calibration sheets over
     * the printer's active transport.
     */
    suspend fun runMaintenance(
        context: Context,
        printer: DiscoveredPrinter,
        action: MaintenanceAction
    ): MaintenanceResult = withContext(Dispatchers.IO) {
        if (action == MaintenanceAction.PRINTHEAD_ALIGNMENT) {
            return@withContext runAlignmentPrint(context, printer)
        }

        val commandBytes = when (action) {
            MaintenanceAction.NOZZLE_CHECK -> EscprEncoder.buildHardwareNozzleCheckCommand()
            MaintenanceAction.HEAD_CLEANING -> EscprEncoder.buildHardwareHeadCleanCommand()
            MaintenanceAction.POWER_CLEAN -> EscprEncoder.buildHardwarePowerCleanCommand()
            MaintenanceAction.PRINTHEAD_ALIGNMENT -> error("Handled above")
        }

        if (printer.isUsb) {
            if (!UsbPrinterTransport.hasPermission(context, printer) &&
                !UsbPrinterTransport.ensurePermission(context, printer)
            ) {
                return@withContext MaintenanceResult(
                    success = false,
                    method = "USB OTG",
                    detail = "USB permission denied for ${printer.name}."
                )
            }
            return@withContext runCatching {
                UsbPrinterTransport.withOutputStream(context, printer) { out ->
                    out.write(commandBytes)
                    out.flush()
                }
                MaintenanceResult(
                    success = true,
                    method = "USB OTG REMOTE1",
                    detail = "${action.label} command sent to ${printer.name} via USB."
                )
            }.getOrElse { err ->
                MaintenanceResult(false, "USB OTG", err.message ?: "USB maintenance transfer failed.")
            }
        }

        if (printer.isBluetooth) {
            return@withContext MaintenanceResult(
                success = false,
                method = "Bluetooth ESC/POS",
                detail = "${action.label} is not supported on Bluetooth ESC/POS printers."
            )
        }

        val tcpResult = runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(printer.host, EscprEncoder.RAW_PORT), 3000)
                socket.soTimeout = 10_000
                socket.getOutputStream().use { out ->
                    out.write(commandBytes)
                    out.flush()
                }
            }
        }.onFailure { if (it is CancellationException) throw it }
        if (tcpResult.isSuccess) {
            return@withContext MaintenanceResult(
                success = true,
                method = "REMOTE1 TCP 9100",
                detail = "${action.label} command sent directly to ${printer.name} (port 9100)."
            )
        }

        if (action == MaintenanceAction.HEAD_CLEANING || action == MaintenanceAction.POWER_CLEAN) {
            return@withContext MaintenanceResult(
                success = false,
                method = "TCP 9100",
                detail = "${action.label} requires TCP 9100 (REMOTE1) or USB OTG; port 9100 did not respond on ${printer.host}."
            )
        }

        // Nozzle Check fallback for IPP-only printers: print a high-contrast CMYK+K verification pattern
        return@withContext runCatching {
            val resolved = resolveIppPrinterAndCaps(printer, null)
            val targetPrinter = resolved.printer
            val caps = resolved.capabilities
            val pwgDpi = caps?.resolvePwgDpi(300) ?: 300
            val options = PrintJobOptions(
                jobName = "OpenPrint Nozzle Check",
                dpi = pwgDpi
            )
            val widthPx = options.paperSize.pixelWidth(pwgDpi)
            val heightPx = options.paperSize.pixelHeight(pwgDpi)
            val bmp = PageRenderer.renderNozzleCheckBitmap(widthPx, heightPx)
            try {
                val useJpeg = caps != null && !caps.supportsPwgRaster && caps.supportsJpeg
                val payload = if (useJpeg) {
                    PageRenderer.encodeBitmapToJpegBytes(bmp)
                } else {
                    val pixels = IntArray(widthPx * heightPx)
                    bmp.getPixels(pixels, 0, widthPx, 0, 0, widthPx, heightPx)
                    java.io.ByteArrayOutputStream().use { baos ->
                        PwgRasterEncoder.writeStreamHeader(baos)
                        PwgRasterEncoder.writePage(
                            out = baos,
                            width = widthPx,
                            height = heightPx,
                            argbPixels = pixels,
                            options = options,
                            totalPages = 1,
                            mediaNameOverride = caps?.mediaSupported?.let { options.paperSize.resolvePwgMediaName(it) }
                        )
                        baos.toByteArray()
                    }
                }
                val fmt = if (useJpeg) "image/jpeg" else "image/pwg-raster"
                val res = IppClient.printDocument(
                    printer = targetPrinter,
                    documentFormat = fmt,
                    options = options,
                    payloadLength = payload.size.toLong()
                ) { out -> out.write(payload) }.getOrThrow()
                if (!res.success) error(res.statusMessage)
                MaintenanceResult(
                    success = true,
                    method = "IPP Test Pattern",
                    detail = "TCP 9100 unavailable; sent CMYK+K Nozzle Check verification sheet via IPP."
                )
            } finally {
                bmp.recycle()
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            MaintenanceResult(
                success = false,
                method = "IPP Test Pattern",
                detail = err.message ?: "Nozzle Check failed on ${printer.name}."
            )
        }
    }

    private suspend fun runAlignmentPrint(
        context: Context,
        printer: DiscoveredPrinter
    ): MaintenanceResult {
        val alignmentOptions = PrintJobOptions(
            jobName = "OpenPrint Head Alignment",
            dpi = if (printer.isUsb || printer.transport == PrinterTransport.RAW_ESCPR) {
                EscprEncoder.ESCPR_BASE_DPI
            } else {
                300
            }
        )
        val widthPx = alignmentOptions.paperSize.pixelWidth(alignmentOptions.dpi)
        val heightPx = alignmentOptions.paperSize.pixelHeight(alignmentOptions.dpi)
        val bmp = PageRenderer.renderAlignmentPatternBitmap(widthPx, heightPx)
        var finalState: JobState = JobState.Idle
        var lastTransport = printer.transport.label
        return try {
            printBitmaps(
                context = context,
                printer = printer,
                bitmaps = listOf(bmp),
                options = alignmentOptions
            ) { state ->
                finalState = state
                if (state is JobState.Sending && state.transportLabel.isNotBlank()) {
                    lastTransport = state.transportLabel.removePrefix("Rasterizing ")
                }
            }
            when (val endState = finalState) {
                is JobState.Completed -> MaintenanceResult(
                    success = true,
                    method = lastTransport,
                    detail = endState.message
                )
                is JobState.Failed -> MaintenanceResult(
                    success = false,
                    method = lastTransport,
                    detail = endState.message
                )
                JobState.Cancelled -> MaintenanceResult(
                    success = false,
                    method = lastTransport,
                    detail = "Head alignment print cancelled."
                )
                else -> MaintenanceResult(
                    success = true,
                    method = lastTransport,
                    detail = "Sent Head Alignment sheet via $lastTransport."
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            MaintenanceResult(
                success = false,
                method = lastTransport,
                detail = err.message ?: "Head alignment print failed on ${printer.name}."
            )
        } finally {
            bmp.recycle()
        }
    }

    internal fun resolveRawPort(printer: DiscoveredPrinter): Int =
        if (printer.port in 1..65535 && printer.port !in setOf(80, 443, 631)) {
            printer.port
        } else {
            EscprEncoder.RAW_PORT
        }

    private fun <T> withEscprOutputStream(
        context: Context,
        printer: DiscoveredPrinter,
        plan: WirePlan,
        block: (OutputStream) -> T
    ): T {
        if (plan == WirePlan.BT_ESCPOS || printer.isBluetooth) {
            return BluetoothEscposTransport.withOutputStream(context, printer, block)
        }
        if (plan == WirePlan.USB_ESCPR || plan == WirePlan.USB_PCL || plan == WirePlan.USB_PS || printer.isUsb) {
            return UsbPrinterTransport.withOutputStream(context, printer, block)
        }
        val targetPort = resolveRawPort(printer)
        return Socket().use { socket ->
            socket.connect(InetSocketAddress(printer.host, targetPort), 5000)
            socket.soTimeout = 30000
            BufferedOutputStream(socket.getOutputStream(), 16384).use { out ->
                val result = block(out)
                out.flush()
                result
            }
        }
    }

    private fun writeSystemPwgFile(
        pwgFile: File,
        pfd: ParcelFileDescriptor,
        options: PrintJobOptions,
        mediaNameOverride: String?,
        isCancelled: () -> Boolean,
        onProgress: (fraction: Float, statusText: String) -> Unit
    ): PrintJobOptions {
        val targetW = options.paperSize.pixelWidth(options.dpi)
        val targetH = options.paperSize.pixelHeight(options.dpi)
        val pixels = IntArray(targetW * targetH)
        var renderedPages = 0
        BufferedOutputStream(FileOutputStream(pwgFile), 32768).use { fOut ->
            PwgRasterEncoder.writeStreamHeader(fOut)
            PageRenderer.renderPfdPagesToBitmaps(
                pfd = pfd,
                targetWidth = targetW,
                targetHeight = targetH,
                fitInside = !options.borderless && options.fitToPage
            ) { idx, total, bmp ->
                if (isCancelled()) return@renderPfdPagesToBitmaps false
                onProgress((idx + 0.5f) / total.coerceAtLeast(1) * 0.5f, "Rasterizing page ${idx + 1} of $total")
                bmp.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                PwgRasterEncoder.writePage(
                    out = fOut,
                    width = targetW,
                    height = targetH,
                    argbPixels = pixels,
                    options = options,
                    totalPages = total,
                    mediaNameOverride = mediaNameOverride
                )
                renderedPages++
                true
            }
            fOut.flush()
        }
        if (isCancelled()) throw CancellationException("Cancelled")
        if (renderedPages == 0) error("Document contains no printable pages")
        return options
    }
}
