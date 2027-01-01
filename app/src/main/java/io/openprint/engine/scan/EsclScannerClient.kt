package io.openprint.engine.scan

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource
import kotlin.math.max

data class EsclScannerEndpoint(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val rootPath: String = "/eSCL",
    val useTls: Boolean = false,
    val model: String = "",
    val discoverySource: String = "mDNS"
) {
    fun normalizedRootPath(): String {
        val trimmed = rootPath.trim()
        if (trimmed.isEmpty()) return "/eSCL"
        val withLeading = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return withLeading.trimEnd('/').ifEmpty { "/" }
    }

    fun baseUrl(): String {
        val scheme = if (useTls) "https" else "http"
        val cleanHost = host.trim()
        val formattedHost = if (cleanHost.contains(':') && !cleanHost.startsWith("[")) {
            "[$cleanHost]"
        } else {
            cleanHost
        }
        val root = normalizedRootPath()
        val pathPrefix = if (root == "/") "" else root
        return "$scheme://$formattedHost:$port$pathPrefix"
    }

    /**
     * Resilient LAN candidate endpoints:
     * Many MFP devices (e.g. Epson L6170, HP, Brother) advertise _uscans on port 443 with self-signed certificates
     * or deprecated TLS ciphers that Android rejects, while standard HTTP on port 80 operates cleanly.
     */
    fun fallbackEndpoints(): List<EsclScannerEndpoint> {
        val list = mutableListOf<EsclScannerEndpoint>()
        val isLan = io.openprint.engine.ipp.IppClient.isPrivateOrLocalHost(host)
        if (isLan) {
            if (useTls) {
                val httpPort = if (port == 443) 80 else port
                list.add(copy(useTls = false, port = httpPort))
            }
            if (normalizedRootPath() != "/") {
                list.add(copy(rootPath = "/"))
                if (useTls) {
                    val httpPort = if (port == 443) 80 else port
                    list.add(copy(useTls = false, port = httpPort, rootPath = "/"))
                }
            }
        }
        return list
    }
}

data class EsclCapabilities(
    val makeAndModel: String,
    val colorModes: List<String>,
    val resolutionsDpi: List<Int>,
    val sources: List<String>,
    val formatsSupported: List<String>,
    val maxWidth300ths: Int,
    val maxHeight300ths: Int
)

/**
 * Clean-room Mopria / PWG eSCL (AirScan) HTTP/HTTPS scanner client.
 * Uses only platform java.net.HttpURLConnection, javax.net.ssl, and XXE-hardened XML DOM parsing.
 */
object EsclScannerClient {

    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_XML_BYTES = 2 * 1024 * 1024
    private const val MAX_SCAN_BYTES = 64 * 1024 * 1024
    private const val MAX_ADF_PAGES = 100
    private const val MAX_TOTAL_SCAN_BYTES = 128L * 1024L * 1024L
    private const val NEXT_DOCUMENT_MAX_ATTEMPTS = 30

    class EsclHttpException(
        val httpStatus: Int,
        message: String,
        val retryAfterHeader: String? = null
    ) : IllegalStateException(message)

    // Per-host TOFU SHA-256 certificate pin store for LAN MFP self-signed certificates.
    private val tofuCertPins = ConcurrentHashMap<String, ByteArray>()

    private fun lanSslSocketFactoryFor(host: String): SSLSocketFactory {
        val pinKey = host.trim().trim('[', ']').lowercase(Locale.ROOT)
        val tofuManager = arrayOf<TrustManager>(object : X509ExtendedTrustManager() {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                verifyOrPin(pinKey, chain)
            }
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {}
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {
                verifyOrPin(pinKey, chain)
            }
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {
                verifyOrPin(pinKey, chain)
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        return SSLContext.getInstance("TLS").apply {
            init(null, tofuManager, SecureRandom())
        }.socketFactory
    }

    private fun verifyOrPin(pinKey: String, chain: Array<out X509Certificate>?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("Empty server certificate chain")
        val digest = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
        val existing = tofuCertPins.putIfAbsent(pinKey, digest)
        if (existing != null && !MessageDigest.isEqual(existing, digest)) {
            throw CertificateException("TLS certificate changed for $pinKey (TOFU pin mismatch)")
        }
    }

    private val lanHostnameVerifier = HostnameVerifier { _, _ -> true }

    private fun newSecureDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
        isXIncludeAware = false
        runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
    }.newDocumentBuilder()

    fun parseCapabilitiesXml(xml: String): EsclCapabilities {
        val trimmed = xml.trim()
        require(trimmed.isNotEmpty()) { "Empty eSCL ScannerCapabilities XML" }
        // Reject DTD/entity declarations before parsing across all Android API levels and JVM runtimes.
        require(!trimmed.contains("<!DOCTYPE", ignoreCase = true) && !trimmed.contains("<!ENTITY", ignoreCase = true)) {
            "DOCTYPE/ENTITY declarations are forbidden in eSCL XML"
        }

        val doc = newSecureDocumentBuilder().parse(InputSource(StringReader(trimmed)))

        var makeAndModel = ""
        val colorModes = linkedSetOf<String>()
        val resolutions = linkedSetOf<Int>()
        val sources = linkedSetOf<String>()
        val formats = linkedSetOf<String>()
        var maxWidth = 0
        var maxHeight = 0

        fun visit(node: Node) {
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                val local = (el.localName ?: el.nodeName.substringAfter(':')).trim()
                when (local) {
                    "MakeAndModel" -> {
                        val text = el.textContent?.trim().orEmpty()
                        if (makeAndModel.isEmpty() && text.isNotEmpty()) makeAndModel = text
                    }
                    "Platen", "PlatenInputCaps" -> sources.add("Platen")
                    "Adf", "AdfSimplexInputCaps", "AdfDuplexInputCaps" -> sources.add("Feeder")
                    "Camera", "CameraInputCaps" -> sources.add("Camera")
                    "InputSource" -> {
                        val text = el.textContent?.trim().orEmpty()
                        if (text.isNotEmpty()) sources.add(text)
                    }
                    "ColorMode" -> {
                        val text = el.textContent?.trim().orEmpty()
                        if (text.isNotEmpty()) colorModes.add(text)
                    }
                    "XResolution" -> {
                        el.textContent?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.let { resolutions.add(it) }
                    }
                    "DocumentFormat", "DocumentFormatExt" -> {
                        val text = el.textContent?.trim().orEmpty()
                        if (text.isNotEmpty()) formats.add(text)
                    }
                    "MaxWidth" -> {
                        el.textContent?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.let {
                            maxWidth = max(maxWidth, it)
                        }
                    }
                    "MaxHeight" -> {
                        el.textContent?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.let {
                            maxHeight = max(maxHeight, it)
                        }
                    }
                }
            }
            val children = node.childNodes
            for (i in 0 until children.length) {
                visit(children.item(i))
            }
        }

        doc.documentElement?.let { visit(it) }

        return EsclCapabilities(
            makeAndModel = makeAndModel,
            colorModes = colorModes.toList(),
            resolutionsDpi = resolutions.toList().sorted(),
            sources = sources.toList(),
            formatsSupported = formats.toList(),
            maxWidth300ths = maxWidth,
            maxHeight300ths = maxHeight
        )
    }

    fun buildScanSettingsXml(
        dpi: Int,
        colorMode: String,
        source: String,
        format: String,
        width300ths: Int,
        height300ths: Int
    ): String {
        val safeDpi = dpi.coerceAtLeast(75)
        val safeWidth = width300ths.coerceAtLeast(16)
        val safeHeight = height300ths.coerceAtLeast(16)
        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""")
            append("\n")
            append("""<scan:ScanSettings xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03" xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">""")
            append("\n  <pwg:Version>2.6</pwg:Version>")
            append("\n  <pwg:ScanRegions>")
            append("\n    <pwg:ScanRegion>")
            append("\n      <pwg:ContentRegionUnits>escl:ThreeHundredthsOfInches</pwg:ContentRegionUnits>")
            append("\n      <pwg:XOffset>0</pwg:XOffset>")
            append("\n      <pwg:YOffset>0</pwg:YOffset>")
            append("\n      <pwg:Width>").append(safeWidth).append("</pwg:Width>")
            append("\n      <pwg:Height>").append(safeHeight).append("</pwg:Height>")
            append("\n    </pwg:ScanRegion>")
            append("\n  </pwg:ScanRegions>")
            append("\n  <pwg:InputSource>").append(escapeXml(source)).append("</pwg:InputSource>")
            append("\n  <scan:ColorMode>").append(escapeXml(colorMode)).append("</scan:ColorMode>")
            append("\n  <pwg:DocumentFormat>").append(escapeXml(format)).append("</pwg:DocumentFormat>")
            append("\n  <scan:XResolution>").append(safeDpi).append("</scan:XResolution>")
            append("\n  <scan:YResolution>").append(safeDpi).append("</scan:YResolution>")
            append("\n</scan:ScanSettings>")
        }
    }

    internal fun parseScannerStatusSummary(xml: String): String? {
        val trimmed = xml.trim()
        if (trimmed.isEmpty() ||
            trimmed.contains("<!DOCTYPE", ignoreCase = true) ||
            trimmed.contains("<!ENTITY", ignoreCase = true)
        ) {
            return null
        }
        val doc = runCatching { newSecureDocumentBuilder().parse(InputSource(StringReader(trimmed))) }.getOrNull()
            ?: return null
        var scannerState = ""
        val reasons = linkedSetOf<String>()

        fun visit(node: Node, insideJobs: Boolean) {
            var nowInsideJobs = insideJobs
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                val local = (el.localName ?: el.nodeName.substringAfter(':')).trim()
                if (local == "Jobs" || local == "JobInfo") {
                    nowInsideJobs = true
                } else if (!nowInsideJobs) {
                    val text = el.textContent?.trim().orEmpty()
                    when (local) {
                        "State" -> if (scannerState.isEmpty() && text.isNotEmpty()) scannerState = text
                        "StateReason" -> if (text.isNotEmpty() && !text.equals("None", ignoreCase = true)) {
                            reasons.add(text)
                        }
                    }
                }
            }
            val children = node.childNodes
            for (i in 0 until children.length) {
                visit(children.item(i), nowInsideJobs)
            }
        }

        doc.documentElement?.let { visit(it, false) }
        if (scannerState.isEmpty()) return null
        return if (reasons.isNotEmpty()) "$scannerState (${reasons.joinToString(", ")})" else scannerState
    }

    private fun fetchScannerStatusSummary(endpoint: EsclScannerEndpoint): String? = runCatching {
        val (_, body) = executeHttp(
            urlString = "${endpoint.baseUrl()}/ScannerStatus",
            method = "GET",
            useTls = endpoint.useTls,
            readTimeoutMs = 4_000,
            maxBytes = MAX_XML_BYTES
        )
        parseScannerStatusSummary(String(body, StandardCharsets.UTF_8))
    }.getOrNull()

    private suspend fun <T> withShort503Retry(
        maxAttempts: Int,
        maxRetryAfterSeconds: Long = 3L,
        block: () -> T
    ): T {
        var lastError: EsclHttpException? = null
        for (attempt in 1..maxAttempts) {
            try {
                return block()
            } catch (httpErr: EsclHttpException) {
                lastError = httpErr
                val headerSeconds = httpErr.retryAfterHeader?.trim()?.toLongOrNull()
                val withinBudget = headerSeconds == null || headerSeconds <= maxRetryAfterSeconds
                if (httpErr.httpStatus == 503 && withinBudget && attempt < maxAttempts) {
                    delay(parseRetryAfterMs(httpErr.retryAfterHeader))
                    continue
                }
                throw httpErr
            }
        }
        throw (lastError ?: IllegalStateException("eSCL request failed"))
    }

    suspend fun getCapabilities(endpoint: EsclScannerEndpoint): Result<EsclCapabilities> =
        withContext(Dispatchers.IO) {
            val candidates = listOf(endpoint) + endpoint.fallbackEndpoints()
            var lastError: Throwable? = null
            for (target in candidates) {
                val candidateResult = runCatching {
                    val url = "${target.baseUrl()}/ScannerCapabilities"
                    val (_, body) = withShort503Retry(maxAttempts = 2) {
                        executeHttp(
                            urlString = url,
                            method = "GET",
                            useTls = target.useTls,
                            maxBytes = MAX_XML_BYTES
                        )
                    }
                    parseCapabilitiesXml(String(body, StandardCharsets.UTF_8))
                }
                if (candidateResult.isSuccess) {
                    return@withContext candidateResult
                }
                val failure = candidateResult.exceptionOrNull()
                if (failure is CancellationException) throw failure
                lastError = failure
            }
            Result.failure(lastError ?: IllegalStateException("Could not query scanner capabilities"))
        }

    internal fun isFeederSource(source: String): Boolean =
        source.equals("Feeder", ignoreCase = true) || source.equals("ADF", ignoreCase = true)

    suspend fun scanPage(
        endpoint: EsclScannerEndpoint,
        dpi: Int = 300,
        colorMode: String = "RGB24",
        source: String = "Platen",
        format: String = "image/jpeg",
        width300ths: Int = 2480,
        height300ths: Int = 3508,
        onStatus: ((String) -> Unit)? = null
    ): Result<ByteArray> = scanPages(
        endpoint = endpoint,
        dpi = dpi,
        colorMode = colorMode,
        source = source,
        format = format,
        width300ths = width300ths,
        height300ths = height300ths,
        singlePageOnly = true,
        onStatus = onStatus
    ).map { it.first() }

    private class PostJobAcceptedException(cause: Throwable) :
        IllegalStateException(cause.message ?: "Scan job failed after submission", cause)

    suspend fun scanPages(
        endpoint: EsclScannerEndpoint,
        dpi: Int = 300,
        colorMode: String = "RGB24",
        source: String = "Platen",
        format: String = "image/jpeg",
        width300ths: Int = 2480,
        height300ths: Int = 3508,
        singlePageOnly: Boolean = !isFeederSource(source),
        onStatus: ((String) -> Unit)? = null
    ): Result<List<ByteArray>> = withContext(Dispatchers.IO) {
        val candidates = listOf(endpoint) + endpoint.fallbackEndpoints()
        var lastFailure: Throwable? = null
        for (target in candidates) {
            val res = scanPagesSingle(
                endpoint = target,
                dpi = dpi,
                colorMode = colorMode,
                source = source,
                format = format,
                width300ths = width300ths,
                height300ths = height300ths,
                singlePageOnly = singlePageOnly,
                onStatus = onStatus
            )
            if (res.isSuccess) return@withContext res
            val ex = res.exceptionOrNull()
            if (ex is CancellationException) throw ex
            // Do not submit a duplicate physical scan job on a fallback endpoint once POST /ScanJobs succeeded.
            if (ex is PostJobAcceptedException) {
                return@withContext Result.failure(ex.cause ?: ex)
            }
            if (lastFailure == null || ex !is EsclHttpException || ex.httpStatus != 404) {
                lastFailure = ex
            }
            if (ex is EsclHttpException && ex.httpStatus == 503) {
                break
            }
        }
        Result.failure(lastFailure ?: IllegalStateException("Failed to scan page"))
    }

    private suspend fun scanPagesSingle(
        endpoint: EsclScannerEndpoint,
        dpi: Int,
        colorMode: String,
        source: String,
        format: String,
        width300ths: Int,
        height300ths: Int,
        singlePageOnly: Boolean,
        onStatus: ((String) -> Unit)?
    ): Result<List<ByteArray>> {
        var jobUrl: String? = null
        try {
            onStatus?.invoke("Connecting to scanner and submitting job...")
            val scanJobsUrl = "${endpoint.baseUrl()}/ScanJobs"
            val settingsXml = buildScanSettingsXml(
                dpi = dpi,
                colorMode = colorMode,
                source = source,
                format = format,
                width300ths = width300ths,
                height300ths = height300ths
            ).toByteArray(StandardCharsets.UTF_8)

            val postResult = withShort503Retry(maxAttempts = 2) {
                executeHttp(
                    urlString = scanJobsUrl,
                    method = "POST",
                    useTls = endpoint.useTls,
                    contentType = "text/xml; charset=utf-8",
                    requestBody = settingsXml,
                    maxBytes = MAX_XML_BYTES
                )
            }
            val location = postResult.location
                ?: error("Scanner did not return Location header for ScanJobs")
            val resolvedJobUrl = resolveJobUrl(scanJobsUrl, location, endpoint)
            jobUrl = resolvedJobUrl

            onStatus?.invoke(
                if (singlePageOnly) {
                    "Job accepted. Optical scan head is moving across the glass..."
                } else {
                    "Job accepted. Feeding pages from document feeder..."
                }
            )
            val nextDocUrl = "${resolvedJobUrl.trimEnd('/')}/NextDocument"
            val pages = mutableListOf<ByteArray>()
            var totalBytes = 0L
            while (true) {
                if (pages.size >= MAX_ADF_PAGES) {
                    error("ADF scan exceeded maximum of $MAX_ADF_PAGES pages.")
                }
                var fetchedPage: ByteArray? = null
                var lastError: Throwable? = null
                var noMorePages = false
                for (attempt in 1..NEXT_DOCUMENT_MAX_ATTEMPTS) {
                    try {
                        if (attempt > 1) {
                            onStatus?.invoke("Waiting for scanner optical pass (attempt $attempt of $NEXT_DOCUMENT_MAX_ATTEMPTS)...")
                        }
                        val docResult = executeHttp(
                            urlString = nextDocUrl,
                            method = "GET",
                            useTls = endpoint.useTls,
                            readTimeoutMs = 45_000,
                            maxBytes = MAX_SCAN_BYTES
                        )
                        fetchedPage = docResult.body
                        break
                    } catch (httpErr: EsclHttpException) {
                        lastError = httpErr
                        if (httpErr.httpStatus == 503 && attempt < NEXT_DOCUMENT_MAX_ATTEMPTS) {
                            onStatus?.invoke("Scanner busy / warming up (HTTP 503). Retrying in a moment...")
                            delay(parseRetryAfterMs(httpErr.retryAfterHeader))
                            continue
                        }
                        if ((httpErr.httpStatus == 404 || httpErr.httpStatus == 410) && pages.isNotEmpty()) {
                            noMorePages = true
                            break
                        }
                        throw httpErr
                    }
                }
                if (noMorePages) break
                val pageBytes = fetchedPage ?: throw (lastError ?: IllegalStateException("Failed to fetch scanned document"))
                if (pageBytes.isEmpty()) {
                    if (pages.isNotEmpty()) break
                    error("Scanner returned empty document")
                }
                totalBytes += pageBytes.size
                if (totalBytes > MAX_TOTAL_SCAN_BYTES) {
                    error("Scan batch exceeded ${MAX_TOTAL_SCAN_BYTES / (1024 * 1024)} MB memory limit.")
                }
                pages.add(pageBytes)
                if (singlePageOnly) {
                    onStatus?.invoke("Received scanned image data (${pageBytes.size} bytes). Processing...")
                    break
                }
                onStatus?.invoke("Received page ${pages.size} (${pageBytes.size} bytes). Checking for next sheet...")
            }
            return Result.success(pages)
        } catch (ce: CancellationException) {
            jobUrl?.let { cleanupScanJob(it, endpoint.useTls) }
            throw ce
        } catch (httpErr: EsclHttpException) {
            jobUrl?.let { cleanupScanJob(it, endpoint.useTls) }
            if (httpErr.httpStatus == 503) {
                val stateSummary = fetchScannerStatusSummary(endpoint)
                val waitSecs = httpErr.retryAfterHeader?.trim()?.toLongOrNull()
                val hint = when {
                    stateSummary != null && waitSecs != null ->
                        "Scanner busy (HTTP 503, Retry-After ${waitSecs}s, state: $stateSummary). Wait ${waitSecs}s or clear active job on printer."
                    stateSummary != null ->
                        "Scanner busy (HTTP 503, state: $stateSummary). Check printer panel or wait and retry."
                    waitSecs != null ->
                        "Scanner busy (HTTP 503, Retry-After ${waitSecs}s). Wait ${waitSecs}s or check if another scan/print job is active."
                    else -> httpErr.message ?: "Scanner busy (HTTP 503)"
                }
                val err = EsclHttpException(503, hint, retryAfterHeader = httpErr.retryAfterHeader)
                return Result.failure(if (jobUrl != null) PostJobAcceptedException(err) else err)
            }
            return Result.failure(if (jobUrl != null) PostJobAcceptedException(httpErr) else httpErr)
        } catch (t: Throwable) {
            jobUrl?.let { cleanupScanJob(it, endpoint.useTls) }
            return Result.failure(if (jobUrl != null) PostJobAcceptedException(t) else t)
        }
    }

    private data class HttpResult(
        val status: Int,
        val body: ByteArray,
        val location: String? = null
    )

    private fun executeHttp(
        urlString: String,
        method: String,
        useTls: Boolean,
        contentType: String? = null,
        requestBody: ByteArray? = null,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
        maxBytes: Int = MAX_SCAN_BYTES
    ): HttpResult {
        val targetUrl = URL(urlString)
        val conn = (targetUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            doInput = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = readTimeoutMs
            setRequestProperty("Accept", if (method == "GET") "*/*" else "application/xml, text/xml, */*")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("Connection", "close")
            setRequestProperty("User-Agent", "OpenPrint/1.0")
            if (contentType != null) {
                setRequestProperty("Content-Type", contentType)
            }
            if (this is HttpsURLConnection &&
                (useTls || urlString.startsWith("https://", ignoreCase = true)) &&
                io.openprint.engine.ipp.IppClient.isPrivateOrLocalHost(targetUrl.host)
            ) {
                sslSocketFactory = lanSslSocketFactoryFor(targetUrl.host)
                hostnameVerifier = lanHostnameVerifier
            }
            if (requestBody != null) {
                doOutput = true
                setFixedLengthStreamingMode(requestBody.size)
            }
        }

        return try {
            if (requestBody != null) {
                conn.outputStream.use { out ->
                    out.write(requestBody)
                    out.flush()
                }
            }
            val code = conn.responseCode
            val location = conn.getHeaderField("Location")?.trim()?.takeIf { it.isNotEmpty() }
            val retryAfter = if (code == 503) {
                conn.getHeaderField("Retry-After")?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val stream: InputStream? = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = if (stream != null) {
                readBounded(stream, if (code in 200..299) maxBytes else minOf(maxBytes, 16 * 1024))
            } else {
                ByteArray(0)
            }
            if (code == 503) {
                val secs = retryAfter?.toLongOrNull()
                val retryLabel = when {
                    secs != null -> "Retry-After ${secs}s"
                    retryAfter != null -> "Retry-After $retryAfter"
                    else -> null
                }
                val msg = if (retryLabel != null) {
                    "Scanner busy (HTTP 503, $retryLabel) for $method $urlString"
                } else {
                    "Scanner busy (HTTP 503) for $method $urlString"
                }
                throw EsclHttpException(503, msg, retryAfterHeader = retryAfter)
            }
            if (code !in 200..299) {
                throw EsclHttpException(code, "eSCL HTTP $code for $method $urlString")
            }
            HttpResult(code, bytes, location)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun cleanupScanJob(jobUrl: String, useTls: Boolean) {
        withContext(NonCancellable) {
            runCatching {
                executeHttp(
                    urlString = jobUrl,
                    method = "DELETE",
                    useTls = useTls,
                    readTimeoutMs = 5_000,
                    maxBytes = MAX_XML_BYTES
                )
            }
        }
    }

    internal fun resolveJobUrl(
        scanJobsUrl: String,
        locationHeader: String,
        endpoint: EsclScannerEndpoint
    ): String {
        val raw = locationHeader.trim()
        val parsedUri = if (!raw.contains('/') && !raw.startsWith("http", ignoreCase = true)) {
            URI("${scanJobsUrl.trimEnd('/')}/$raw")
        } else {
            URI(scanJobsUrl).resolve(raw)
        }
        val resolvedHost = parsedUri.host?.trim()?.trim('[', ']').orEmpty()
        val expectedHost = endpoint.host.trim().trim('[', ']')
        if (resolvedHost.isNotEmpty()) {
            require(resolvedHost.equals(expectedHost, ignoreCase = true)) {
                "Location host mismatch: expected $expectedHost, got $resolvedHost"
            }
        }
        val uriPort = parsedUri.port.takeIf { it > 0 }
        if (uriPort != null && uriPort != endpoint.port) {
            val isStandardSchemePortSwitch = (endpoint.port == 443 && uriPort == 80)
            require(isStandardSchemePortSwitch) {
                "Location port mismatch: expected ${endpoint.port}, got $uriPort"
            }
        }
        // Normalize scheme and port to match the active endpoint connection:
        // Many MFPs (e.g. Epson L6170) return Location: http://<host>/eSCL/ScanJobs/<uuid> even when connected via HTTPS:443.
        val scheme = if (endpoint.useTls) "https" else "http"
        val port = endpoint.port
        val path = parsedUri.rawPath ?: ""
        val query = parsedUri.rawQuery?.let { "?$it" } ?: ""
        val formattedHost = if (expectedHost.contains(':') && !expectedHost.startsWith("[")) {
            "[$expectedHost]"
        } else {
            expectedHost
        }
        return "$scheme://$formattedHost:$port$path$query"
    }

    private fun parseRetryAfterMs(headerValue: String?): Long {
        val seconds = headerValue?.trim()?.toLongOrNull() ?: return 1_000L
        return (seconds * 1000L).coerceIn(500L, 5_000L)
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        stream.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    error("eSCL response exceeded $maxBytes bytes limit")
                }
                out.write(buf, 0, read)
            }
        }
        return out.toByteArray()
    }

    private fun escapeXml(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }
}
