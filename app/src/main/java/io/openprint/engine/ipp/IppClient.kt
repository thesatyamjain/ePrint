package io.openprint.engine.ipp

import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrinterCapabilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Clean-room IPP HTTP/HTTPS transport client.
 * Handles self-signed LAN certificates only on the printer socket connection when IPPS is explicitly used.
 */
object IppClient {

    private const val MAX_IPP_RESPONSE_BYTES = 8 * 1024 * 1024

    private val nextRequestId = AtomicInteger(1)

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }

    class IppHttpException(val httpStatus: Int, message: String) : IllegalStateException(message)
    class IppStatusException(val ippStatus: Int, message: String) : IllegalStateException(message)

    data class PrintJobResult(
        val success: Boolean,
        val jobId: Int?,
        val statusCode: Int,
        val statusMessage: String,
        val jobState: Int? = null
    )

    private val lanSslSocketFactory: SSLSocketFactory by lazy {
        val trustAll = arrayOf<TrustManager>(object : X509ExtendedTrustManager() {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {}
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }.socketFactory
    }

    private val lanHostnameVerifier = HostnameVerifier { _, _ -> true }

    suspend fun getCapabilities(printer: DiscoveredPrinter): Result<PrinterCapabilities> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val startMajor = if (printer.capabilities?.prefersIpp2 == false) 1 else 2
                val startMinor = if (startMajor == 2) 0 else 1
                var useMajor = startMajor
                var useMinor = startMinor

                var resp: IppCodec.IppResponse = try {
                    fetchCapabilitiesOnce(printer, versionMajor = useMajor, versionMinor = useMinor)
                } catch (err: IppHttpException) {
                    if (useMajor == 2 && err.httpStatus in setOf(400, 500)) {
                        useMajor = 1
                        useMinor = 1
                        fetchCapabilitiesOnce(printer, versionMajor = 1, versionMinor = 1)
                    } else {
                        throw err
                    }
                }

                if (startMajor == 2 && useMajor == 2 && resp.statusCode in setOf(0x0503, 0x0400)) {
                    useMajor = 1
                    useMinor = 1
                    resp = fetchCapabilitiesOnce(printer, versionMajor = 1, versionMinor = 1)
                }
                if (resp.statusCode == 0x040B) {
                    val safeMajor = resp.versionMajor.coerceIn(1, 2)
                    val safeMinor = if (safeMajor == 1) 1 else 0
                    resp = fetchCapabilitiesOnce(
                        printer = printer,
                        versionMajor = safeMajor,
                        versionMinor = safeMinor,
                        requestedAttributes = listOf("all")
                    )
                }
                if (!resp.isSuccess) {
                    val msg = resp.firstString("status-message") ?: "IPP status 0x${resp.statusCode.toString(16)}"
                    throw IppStatusException(resp.statusCode, msg)
                }
                IppCodec.parseCapabilities(resp)
            }
        }

    private fun fetchCapabilitiesOnce(
        printer: DiscoveredPrinter,
        versionMajor: Int,
        versionMinor: Int,
        requestedAttributes: List<String> = IppCodec.CAPABILITY_ATTRIBUTES
    ): IppCodec.IppResponse {
        val reqId = nextRequestId.getAndIncrement()
        val reqBytes = IppCodec.buildGetPrinterAttributesRequest(
            requestId = reqId,
            printerUri = printer.ippPrinterUri(),
            requestedAttributes = requestedAttributes,
            versionMajor = versionMajor,
            versionMinor = versionMinor
        )
        val respBytes = postIpp(printer, reqBytes.size.toLong(), readTimeoutMs = 10_000) { out -> out.write(reqBytes) }
        return IppCodec.parseResponse(respBytes)
            ?: error("Invalid IPP response from ${printer.host}")
    }

    suspend fun printDocument(
        printer: DiscoveredPrinter,
        documentFormat: String,
        options: PrintJobOptions,
        payloadLength: Long = -1L,
        streamWriter: (java.io.OutputStream) -> Unit
    ): Result<PrintJobResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val caps = printer.capabilities
            val prefers2 = caps?.prefersIpp2 ?: true
            val supportedAttrs = caps?.jobCreationAttributesSupported ?: emptySet()
            val effectiveOptions = clampOptionsToCapabilities(options, caps)
            val maxCopies = caps?.maxCopies ?: 99
            val mediaName = effectiveOptions.paperSize.resolvePwgMediaName(caps?.mediaSupported)

            var useMajor = if (prefers2) 2 else 1
            var useMinor = if (prefers2) 0 else 1
            var triedMinimalIpp11PrintJob = false
            var primaryHttpError: IppHttpException? = null
            var primaryIoError: java.io.IOException? = null
            var result: PrintJobResult? = null

            try {
                result = submitPrintOnce(
                    printer = printer,
                    documentFormat = documentFormat,
                    options = effectiveOptions,
                    payloadLength = payloadLength,
                    versionMajor = useMajor,
                    versionMinor = useMinor,
                    includeMedia = true,
                    includeColorAndSides = true,
                    includeCopies = true,
                    maxCopies = maxCopies,
                    mediaNameOverride = mediaName,
                    supportedJobAttrs = supportedAttrs,
                    includeFidelity = true,
                    streamWriter = streamWriter
                )
            } catch (httpErr: IppHttpException) {
                if (httpErr.httpStatus == 503) {
                    delay(700L)
                    result = submitPrintOnce(
                        printer = printer,
                        documentFormat = documentFormat,
                        options = effectiveOptions,
                        payloadLength = payloadLength,
                        versionMajor = useMajor,
                        versionMinor = useMinor,
                        includeMedia = true,
                        includeColorAndSides = true,
                        includeCopies = true,
                        maxCopies = maxCopies,
                        mediaNameOverride = mediaName,
                        supportedJobAttrs = supportedAttrs,
                        includeFidelity = true,
                        streamWriter = streamWriter
                    )
                } else {
                    if (httpErr.httpStatus !in setOf(400, 500)) throw httpErr
                    primaryHttpError = httpErr
                }
            } catch (ioErr: java.io.IOException) {
                if (ioErr is java.net.ConnectException || ioErr is java.net.UnknownHostException) {
                    throw ioErr
                }
                primaryIoError = ioErr
            }

            // Retry once on transient server-error-busy (0x0501) after brief backoff
            if (result != null && !result.success && result.statusCode == 0x0501) {
                delay(700L)
                result = submitPrintOnce(
                    printer = printer,
                    documentFormat = documentFormat,
                    options = effectiveOptions,
                    payloadLength = payloadLength,
                    versionMajor = useMajor,
                    versionMinor = useMinor,
                    includeMedia = true,
                    includeColorAndSides = true,
                    includeCopies = true,
                    maxCopies = maxCopies,
                    mediaNameOverride = mediaName,
                    supportedJobAttrs = supportedAttrs,
                    includeFidelity = true,
                    streamWriter = streamWriter
                )
            }

            // Retry IPP/1.1 on 0x0503; retry without optional attrs on 0x040B.
            // Never retry 0x040A (document-format-not-supported) so PrintCoordinator moves to the next format.
            if (result != null && !result.success && result.statusCode == 0x0503 && useMajor == 2) {
                useMajor = 1
                useMinor = 1
                try {
                    result = submitPrintOnce(
                        printer = printer,
                        documentFormat = documentFormat,
                        options = effectiveOptions,
                        payloadLength = payloadLength,
                        versionMajor = useMajor,
                        versionMinor = useMinor,
                        includeMedia = true,
                        includeColorAndSides = true,
                        includeCopies = true,
                        maxCopies = maxCopies,
                        mediaNameOverride = mediaName,
                        supportedJobAttrs = supportedAttrs,
                        includeFidelity = true,
                        streamWriter = streamWriter
                    )
                } catch (httpErr: IppHttpException) {
                    if (httpErr.httpStatus !in setOf(400, 500)) throw httpErr
                    primaryHttpError = httpErr
                    result = null
                }
            }

            if (result != null && !result.success && result.statusCode == 0x040B) {
                if (useMajor == 1) triedMinimalIpp11PrintJob = true
                val keepSides = effectiveOptions.duplexMode != DuplexMode.SIMPLEX &&
                    printer.capabilities?.supportsSides(effectiveOptions.duplexMode.ippValue) != false
                try {
                    result = submitPrintOnce(
                        printer = printer,
                        documentFormat = documentFormat,
                        options = effectiveOptions,
                        payloadLength = payloadLength,
                        versionMajor = useMajor,
                        versionMinor = useMinor,
                        includeMedia = false,
                        includeColorAndSides = false,
                        includeSides = keepSides,
                        includeCopies = effectiveOptions.copies > 1,
                        maxCopies = maxCopies,
                        mediaNameOverride = null,
                        supportedJobAttrs = emptySet(),
                        includeFidelity = false,
                        streamWriter = streamWriter
                    )
                } catch (httpErr: IppHttpException) {
                    if (httpErr.httpStatus !in setOf(400, 500)) throw httpErr
                    primaryHttpError = httpErr
                    result = null
                }
            }

            val needsCompatRecovery = primaryHttpError != null ||
                primaryIoError != null ||
                (result != null && !result.success && result.statusCode in setOf(0x0501, 0x0400, 0x040B, 0x040E))

            if (needsCompatRecovery && result?.statusCode != 0x040A) {
                // Epson EcoTank/AirPrint firmware often handles Create-Job + Send-Document (without fidelity)
                // cleanly even when Print-Job with bundled job attributes returns HTTP 500/400 or closes the socket.
                val allowCreateJob = caps == null ||
                    (caps.supportsOperation(IppCodec.OP_CREATE_JOB) && caps.supportsOperation(IppCodec.OP_SEND_DOCUMENT))
                if (allowCreateJob) {
                    val createRes = runCatchingCancellable {
                        submitCreateAndSendDocument(
                            printer = printer,
                            documentFormat = documentFormat,
                            options = effectiveOptions,
                            payloadLength = payloadLength,
                            preferredMajor = if (primaryHttpError != null || primaryIoError != null) 1 else useMajor,
                            preferredMinor = if (primaryHttpError != null || primaryIoError != null) 1 else useMinor,
                            maxCopies = maxCopies,
                            mediaNameOverride = mediaName,
                            supportedJobAttrs = supportedAttrs,
                            streamWriter = streamWriter
                        )
                    }.getOrNull()
                    if (createRes != null) {
                        if (createRes.success || createRes.statusCode == 0x040A) {
                            return@runCatchingCancellable createRes
                        }
                        if (result == null) result = createRes
                    }
                }

                if (!triedMinimalIpp11PrintJob) {
                    try {
                        val keepSides = effectiveOptions.duplexMode != DuplexMode.SIMPLEX &&
                            caps?.supportsSides(effectiveOptions.duplexMode.ippValue) != false
                        val minimalRes = submitPrintOnce(
                            printer = printer,
                            documentFormat = documentFormat,
                            options = effectiveOptions,
                            payloadLength = payloadLength,
                            versionMajor = 1,
                            versionMinor = 1,
                            includeMedia = false,
                            includeColorAndSides = false,
                            includeSides = keepSides,
                            includeCopies = effectiveOptions.copies > 1,
                            maxCopies = maxCopies,
                            mediaNameOverride = null,
                            supportedJobAttrs = emptySet(),
                            includeFidelity = false,
                            streamWriter = streamWriter
                        )
                        if (minimalRes.success || minimalRes.statusCode == 0x040A || result == null) {
                            return@runCatchingCancellable minimalRes
                        }
                    } catch (httpErr: IppHttpException) {
                        if (primaryHttpError == null && primaryIoError == null) throw httpErr
                    } catch (_: java.io.IOException) {
                        // Fall through to rethrow primaryIoError below
                    }
                }
            }

            result ?: throw (primaryHttpError ?: primaryIoError ?: IllegalStateException("IPP Print-Job failed"))
        }
    }

    private fun createJobWithFallback(
        printer: DiscoveredPrinter,
        options: PrintJobOptions,
        preferredMajor: Int,
        preferredMinor: Int,
        maxCopies: Int,
        mediaNameOverride: String?,
        supportedJobAttrs: Set<String>
    ): Triple<IppCodec.IppResponse, Int, Int>? {
        var verMajor = preferredMajor
        var verMinor = preferredMinor

        fun callCreateJob(minimal: Boolean): IppCodec.IppResponse? {
            val reqId = nextRequestId.getAndIncrement()
            val keepSides = options.duplexMode != DuplexMode.SIMPLEX &&
                printer.capabilities?.supportsSides(options.duplexMode.ippValue) != false
            val reqBytes = IppCodec.buildCreateJobRequest(
                requestId = reqId,
                printerUri = printer.ippPrinterUri(),
                options = options,
                includeMedia = !minimal,
                includeColorAndSides = !minimal,
                includeSides = !minimal || keepSides,
                versionMajor = verMajor,
                versionMinor = verMinor,
                supportedJobAttrs = if (minimal) emptySet() else supportedJobAttrs,
                includeCopies = !minimal || options.copies > 1,
                maxCopies = maxCopies,
                mediaNameOverride = if (minimal) null else mediaNameOverride,
                includeFidelity = false
            )
            val respBytes = postIpp(printer, reqBytes.size.toLong(), readTimeoutMs = 15_000) { it.write(reqBytes) }
            return IppCodec.parseResponse(respBytes)
        }

        var createResp: IppCodec.IppResponse = try {
            callCreateJob(minimal = false)
        } catch (err: IppHttpException) {
            if (err.httpStatus !in setOf(400, 500)) throw err
            verMajor = 1
            verMinor = 1
            callCreateJob(minimal = true)
        } ?: return null

        if (!createResp.isSuccess && createResp.statusCode == 0x0503 && verMajor == 2) {
            verMajor = 1
            verMinor = 1
            createResp = callCreateJob(minimal = false) ?: return null
        }
        if (!createResp.isSuccess && createResp.statusCode in setOf(0x040B, 0x040E)) {
            createResp = callCreateJob(minimal = true) ?: return null
        }
        return Triple(createResp, verMajor, verMinor)
    }

    private fun submitCreateAndSendDocument(
        printer: DiscoveredPrinter,
        documentFormat: String,
        options: PrintJobOptions,
        payloadLength: Long,
        preferredMajor: Int,
        preferredMinor: Int,
        maxCopies: Int,
        mediaNameOverride: String?,
        supportedJobAttrs: Set<String>,
        streamWriter: (java.io.OutputStream) -> Unit
    ): PrintJobResult? {
        val (createResp, verMajor, verMinor) = createJobWithFallback(
            printer = printer,
            options = options,
            preferredMajor = preferredMajor,
            preferredMinor = preferredMinor,
            maxCopies = maxCopies,
            mediaNameOverride = mediaNameOverride,
            supportedJobAttrs = supportedJobAttrs
        ) ?: return null
        if (!createResp.isSuccess) {
            return PrintJobResult(
                success = false,
                jobId = null,
                statusCode = createResp.statusCode,
                statusMessage = createResp.firstString("status-message")
                    ?: "IPP error 0x${createResp.statusCode.toString(16)}"
            )
        }

        val jobId = createResp.firstInt("job-id") ?: return null
        val sendReqId = nextRequestId.getAndIncrement()
        val sendHeader = IppCodec.buildSendDocumentHeader(
            requestId = sendReqId,
            printerUri = printer.ippPrinterUri(),
            jobId = jobId,
            documentFormat = documentFormat,
            lastDocument = true,
            versionMajor = verMajor,
            versionMinor = verMinor
        )
        val totalLen = if (payloadLength >= 0L) sendHeader.size.toLong() + payloadLength else -1L
        val sendBytes = try {
            postIpp(printer, totalLen, readTimeoutMs = 60_000) { out ->
                out.write(sendHeader)
                streamWriter(out)
            }
        } catch (t: Throwable) {
            runCatching { cancelJobOnce(printer, jobId, verMajor, verMinor) }
            throw t
        }
        val sendResp = IppCodec.parseResponse(sendBytes) ?: run {
            runCatching { cancelJobOnce(printer, jobId, verMajor, verMinor) }
            error("Invalid IPP Send-Document response")
        }
        if (!sendResp.isSuccess) {
            runCatching { cancelJobOnce(printer, jobId, verMajor, verMinor) }
        }
        val resolvedJobId = sendResp.firstInt("job-id") ?: jobId
        val jobState = sendResp.firstInt("job-state")
        val msg = sendResp.firstString("status-message")
            ?: if (sendResp.isSuccess) "Accepted (job #$resolvedJobId)" else "IPP error 0x${sendResp.statusCode.toString(16)}"
        return PrintJobResult(
            success = sendResp.isSuccess,
            jobId = resolvedJobId,
            statusCode = sendResp.statusCode,
            statusMessage = msg,
            jobState = jobState
        )
    }

    /**
     * Sends a multi-page JPEG print job as a single IPP job (one Create-Job followed by
     * Send-Document per page) so printers can apply duplexing across pages.
     * Returns null if Create-Job / Send-Document is unsupported or rejected before streaming.
     */
    suspend fun printMultiDocumentJpeg(
        printer: DiscoveredPrinter,
        pageCount: Int,
        options: PrintJobOptions,
        renderPageBytes: (pageIndex: Int) -> ByteArray,
        onPageProgress: (pageIndex: Int, sent: Long, total: Long) -> Unit = { _, _, _ -> }
    ): Result<PrintJobResult>? = withContext(Dispatchers.IO) {
        if (pageCount <= 1) return@withContext null
        val caps = printer.capabilities
        if (caps != null && (!caps.supportsOperation(IppCodec.OP_CREATE_JOB) || !caps.supportsOperation(IppCodec.OP_SEND_DOCUMENT))) {
            return@withContext null
        }
        val effectiveOptions = clampOptionsToCapabilities(options, caps)
        val prefers2 = caps?.prefersIpp2 ?: true
        val preferredMajor = if (prefers2) 2 else 1
        val preferredMinor = if (prefers2) 0 else 1
        val supportedAttrs = caps?.jobCreationAttributesSupported ?: emptySet()
        val maxCopies = caps?.maxCopies ?: 99
        val mediaName = effectiveOptions.paperSize.resolvePwgMediaName(caps?.mediaSupported)

        val (createResp, verMajor, verMinor) = runCatchingCancellable {
            createJobWithFallback(
                printer = printer,
                options = effectiveOptions,
                preferredMajor = preferredMajor,
                preferredMinor = preferredMinor,
                maxCopies = maxCopies,
                mediaNameOverride = mediaName,
                supportedJobAttrs = supportedAttrs
            )
        }.getOrNull() ?: return@withContext null

        if (!createResp.isSuccess) return@withContext null
        val jobId = createResp.firstInt("job-id") ?: return@withContext null

        return@withContext runCatchingCancellable {
            var lastRes: PrintJobResult? = null
            for (pageIdx in 0 until pageCount) {
                val jpegBytes = renderPageBytes(pageIdx)
                val totalBytes = jpegBytes.size.toLong()
                val sendHeader = IppCodec.buildSendDocumentHeader(
                    requestId = nextRequestId.getAndIncrement(),
                    printerUri = printer.ippPrinterUri(),
                    jobId = jobId,
                    documentFormat = "image/jpeg",
                    lastDocument = pageIdx == pageCount - 1,
                    versionMajor = verMajor,
                    versionMinor = verMinor
                )
                val sendBytes = try {
                    postIpp(printer, sendHeader.size.toLong() + totalBytes, readTimeoutMs = 60_000) { out ->
                        out.write(sendHeader)
                        var sent = 0L
                        var offset = 0
                        val chunk = 16 * 1024
                        while (offset < jpegBytes.size) {
                            val len = minOf(chunk, jpegBytes.size - offset)
                            out.write(jpegBytes, offset, len)
                            offset += len
                            sent += len
                            onPageProgress(pageIdx, sent, totalBytes)
                        }
                        out.flush()
                    }
                } catch (t: Throwable) {
                    runCatching { cancelJobOnce(printer, jobId, verMajor, verMinor) }
                    throw t
                }
                val sendResp = IppCodec.parseResponse(sendBytes) ?: run {
                    runCatching { cancelJobOnce(printer, jobId, verMajor, verMinor) }
                    error("Invalid IPP Send-Document response")
                }
                val resolvedJobId = sendResp.firstInt("job-id") ?: jobId
                val msg = sendResp.firstString("status-message")
                    ?: if (sendResp.isSuccess) "Accepted (job #$resolvedJobId)" else "IPP error 0x${sendResp.statusCode.toString(16)}"
                lastRes = PrintJobResult(
                    success = sendResp.isSuccess,
                    jobId = resolvedJobId,
                    statusCode = sendResp.statusCode,
                    statusMessage = msg,
                    jobState = sendResp.firstInt("job-state")
                )
                if (!sendResp.isSuccess) {
                    runCatching { cancelJobOnce(printer, jobId, verMajor, verMinor) }
                    break
                }
            }
            lastRes ?: error("No pages sent")
        }
    }

    internal fun clampOptionsToCapabilities(
        options: PrintJobOptions,
        caps: PrinterCapabilities?
    ): PrintJobOptions {
        if (caps == null) return options
        val color = if (!caps.colorSupported && options.colorMode == ColorMode.COLOR) {
            ColorMode.MONOCHROME
        } else {
            options.colorMode
        }
        val duplex = when {
            options.duplexMode == DuplexMode.SIMPLEX -> DuplexMode.SIMPLEX
            caps.supportsSides(options.duplexMode.ippValue) -> options.duplexMode
            caps.duplexSupported && caps.supportsSides(DuplexMode.LONG_EDGE.ippValue) -> DuplexMode.LONG_EDGE
            caps.duplexSupported && caps.supportsSides(DuplexMode.SHORT_EDGE.ippValue) -> DuplexMode.SHORT_EDGE
            else -> DuplexMode.SIMPLEX
        }
        return options.copy(colorMode = color, duplexMode = duplex)
    }

    private fun submitPrintOnce(
        printer: DiscoveredPrinter,
        documentFormat: String,
        options: PrintJobOptions,
        payloadLength: Long,
        versionMajor: Int,
        versionMinor: Int,
        includeMedia: Boolean,
        includeColorAndSides: Boolean,
        includeSides: Boolean = includeColorAndSides,
        includeCopies: Boolean,
        maxCopies: Int,
        mediaNameOverride: String?,
        supportedJobAttrs: Set<String>,
        includeFidelity: Boolean,
        streamWriter: (java.io.OutputStream) -> Unit
    ): PrintJobResult {
        val reqId = nextRequestId.getAndIncrement()
        val header = IppCodec.buildPrintJobHeader(
            requestId = reqId,
            printerUri = printer.ippPrinterUri(),
            documentFormat = documentFormat,
            options = options,
            includeMedia = includeMedia,
            includeColorAndSides = includeColorAndSides,
            includeSides = includeSides,
            versionMajor = versionMajor,
            versionMinor = versionMinor,
            supportedJobAttrs = supportedJobAttrs,
            includeCopies = includeCopies,
            maxCopies = maxCopies,
            mediaNameOverride = mediaNameOverride,
            includeFidelity = includeFidelity
        )
        val totalLen = if (payloadLength >= 0L) header.size.toLong() + payloadLength else -1L
        val respBytes = postIpp(printer, totalLen, readTimeoutMs = 60_000) { out ->
            out.write(header)
            streamWriter(out)
        }
        val resp = IppCodec.parseResponse(respBytes)
            ?: error("Invalid IPP Print-Job response")
        val jobId = resp.firstInt("job-id")
        val jobState = resp.firstInt("job-state")
        val msg = resp.firstString("status-message")
            ?: if (resp.isSuccess) "Accepted (job #$jobId)" else "IPP error 0x${resp.statusCode.toString(16)}"
        return PrintJobResult(
            success = resp.isSuccess,
            jobId = jobId,
            statusCode = resp.statusCode,
            statusMessage = msg,
            jobState = jobState
        )
    }

    suspend fun getJobStatus(printer: DiscoveredPrinter, jobId: Int): Result<IppCodec.IppJobStatus> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val prefers2 = printer.capabilities?.prefersIpp2 ?: true
                var resp = try {
                    fetchJobStatusOnce(printer, jobId, if (prefers2) 2 else 1, if (prefers2) 0 else 1)
                } catch (err: IppHttpException) {
                    if (prefers2 && err.httpStatus in setOf(400, 500)) {
                        fetchJobStatusOnce(printer, jobId, 1, 1)
                    } else {
                        throw err
                    }
                }
                if (prefers2 && resp.statusCode in setOf(0x0503, 0x0400)) {
                    resp = fetchJobStatusOnce(printer, jobId, 1, 1)
                }
                if (!resp.isSuccess) {
                    throw IppStatusException(resp.statusCode, "IPP status 0x${resp.statusCode.toString(16)}")
                }
                IppCodec.parseJobStatus(jobId, resp)
            }
        }

    private fun fetchJobStatusOnce(
        printer: DiscoveredPrinter,
        jobId: Int,
        versionMajor: Int,
        versionMinor: Int
    ): IppCodec.IppResponse {
        val reqId = nextRequestId.getAndIncrement()
        val req = IppCodec.buildGetJobAttributesRequest(
            requestId = reqId,
            printerUri = printer.ippPrinterUri(),
            jobId = jobId,
            versionMajor = versionMajor,
            versionMinor = versionMinor
        )
        val respBytes = postIpp(printer, req.size.toLong(), readTimeoutMs = 10_000) { it.write(req) }
        return IppCodec.parseResponse(respBytes)
            ?: error("Invalid Get-Job-Attributes response")
    }

    suspend fun cancelJob(printer: DiscoveredPrinter, jobId: Int): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val prefers2 = printer.capabilities?.prefersIpp2 ?: true
                var resp = try {
                    cancelJobOnce(printer, jobId, if (prefers2) 2 else 1, if (prefers2) 0 else 1)
                } catch (err: IppHttpException) {
                    if (prefers2 && err.httpStatus in setOf(400, 500)) {
                        cancelJobOnce(printer, jobId, 1, 1)
                    } else {
                        throw err
                    }
                }
                if (prefers2 && resp?.statusCode in setOf(0x0503, 0x0400)) {
                    resp = cancelJobOnce(printer, jobId, 1, 1)
                }
                resp?.isSuccess == true
            }
        }

    suspend fun getPrinterJobs(
        printer: DiscoveredPrinter,
        whichJobs: String = "not-completed"
    ): Result<List<IppCodec.IppQueuedJob>> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val prefers2 = printer.capabilities?.prefersIpp2 ?: true
            val verMajor = if (prefers2) 2 else 1
            val verMinor = if (prefers2) 0 else 1
            var resp = fetchJobsOnce(printer, whichJobs, verMajor, verMinor)
            if (prefers2 && resp.statusCode in setOf(0x0503, 0x0400)) {
                resp = fetchJobsOnce(printer, whichJobs, 1, 1)
            }
            if (!resp.isSuccess) {
                throw IppStatusException(resp.statusCode, "IPP status 0x${resp.statusCode.toString(16)}")
            }
            IppCodec.parseJobList(resp)
        }
    }

    private fun fetchJobsOnce(
        printer: DiscoveredPrinter,
        whichJobs: String,
        versionMajor: Int,
        versionMinor: Int
    ): IppCodec.IppResponse {
        val reqId = nextRequestId.getAndIncrement()
        val req = IppCodec.buildGetJobsRequest(
            requestId = reqId,
            printerUri = printer.ippPrinterUri(),
            whichJobs = whichJobs,
            versionMajor = versionMajor,
            versionMinor = versionMinor
        )
        val respBytes = postIpp(printer, req.size.toLong(), readTimeoutMs = 10_000) { it.write(req) }
        return IppCodec.parseResponse(respBytes)
            ?: error("Invalid Get-Jobs response")
    }

    private fun cancelJobOnce(
        printer: DiscoveredPrinter,
        jobId: Int,
        versionMajor: Int,
        versionMinor: Int
    ): IppCodec.IppResponse? {
        val reqId = nextRequestId.getAndIncrement()
        val req = IppCodec.buildCancelJobRequest(
            requestId = reqId,
            printerUri = printer.ippPrinterUri(),
            jobId = jobId,
            versionMajor = versionMajor,
            versionMinor = versionMinor
        )
        val respBytes = postIpp(printer, req.size.toLong(), readTimeoutMs = 10_000) { it.write(req) }
        return IppCodec.parseResponse(respBytes)
    }

    private fun postIpp(
        printer: DiscoveredPrinter,
        contentLength: Long = -1L,
        readTimeoutMs: Int = 30_000,
        bodyWriter: (java.io.OutputStream) -> Unit
    ): ByteArray {
        val url = URL(printer.ippHttpUrl())
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            doInput = true
            doOutput = true
            connectTimeout = 5000
            readTimeout = readTimeoutMs
            if (contentLength >= 0L) {
                setFixedLengthStreamingMode(contentLength)
            } else {
                setChunkedStreamingMode(8192)
            }
            setRequestProperty("Content-Type", "application/ipp")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("Connection", "close")
            setRequestProperty("User-Agent", "OpenPrint/1.0")
            if (this is HttpsURLConnection && printer.isIpps && isPrivateOrLocalHost(url.host)) {
                configureLanSelfSignedTls(this)
            }
        }

        return try {
            conn.outputStream.use { out ->
                bodyWriter(out)
                out.flush()
            }
            val code = conn.responseCode
            val contentType = conn.contentType.orEmpty()
            val stream: InputStream? = if (code in 200..299) conn.inputStream else conn.errorStream
            if (stream == null) {
                throw IppHttpException(code, formatHttpError(code, printer, ByteArray(0)))
            }
            val bytes = readBounded(stream, MAX_IPP_RESPONSE_BYTES)
            if (code !in 200..299) {
                if (bytes.isEmpty() || (!contentType.contains("ipp", ignoreCase = true) && IppCodec.parseResponse(bytes) == null)) {
                    throw IppHttpException(code, formatHttpError(code, printer, bytes))
                }
            }
            bytes
        } finally {
            conn.disconnect()
        }
    }

    private fun formatHttpError(code: Int, printer: DiscoveredPrinter, body: ByteArray): String {
        val base = "HTTP $code from ${printer.host} (${printer.normalizedPath()})"
        if (body.isEmpty()) return base
        val raw = String(body, 0, minOf(body.size, 512), Charsets.UTF_8)
        val noTags = raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
        val printable = noTags.take(100)
        return if (printable.isNotEmpty() && printable.all { it.code in 0x20..0x7E }) {
            "$base: $printable"
        } else {
            base
        }
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        stream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) error("IPP response exceeded $maxBytes bytes limit")
                baos.write(buf, 0, n)
            }
        }
        return baos.toByteArray()
    }

    internal fun isPrivateOrLocalHost(rawHost: String?): Boolean {
        val host = rawHost?.trim()?.removePrefix("/")?.trim('[', ']')?.substringBefore('%')?.lowercase().orEmpty()
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || !host.contains('.')) {
            if (!host.contains(':')) return true
        }
        if (host.contains(':')) {
            return host == "::1" || host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")
        }
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        return octets[0] == 10 ||
            octets[0] == 127 ||
            (octets[0] == 169 && octets[1] == 254) ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 192 && octets[1] == 168)
    }

    private fun configureLanSelfSignedTls(conn: HttpsURLConnection) {
        // LAN IPPS printers commonly serve device-generated self-signed certs for their local IP.
        conn.sslSocketFactory = lanSslSocketFactory
        conn.hostnameVerifier = lanHostnameVerifier
    }
}
