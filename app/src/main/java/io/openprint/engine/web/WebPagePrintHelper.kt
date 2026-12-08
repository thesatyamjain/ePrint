package io.openprint.engine.web

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.max

/**
 * Headless helper that loads any Web Page URL and renders it directly into a multi-page
 * PDF document using Android's native WebView and android.graphics.pdf.PdfDocument.
 *
 * Runs asynchronously and executes without requiring system print dialogs.
 */
object WebPagePrintHelper {

    init {
        // Enable full-height document drawing so webView.draw() renders below the fold
        runCatching {
            WebView.enableSlowWholeDocumentDraw()
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    // A4 dimensions in points (72 pt / inch)
    private const val A4_WIDTH = 595
    private const val A4_HEIGHT = 842
    private const val MAX_WEB_PAGES = 50
    private const val LOAD_TIMEOUT_MS = 30_000L

    private val BLOCKED_HOSTS = setOf(
        "localhost",
        "localhost.localdomain",
        "ip6-localhost",
        "ip6-loopback",
        "metadata.google.internal",
        "metadata"
    )

    internal fun isBlockedHost(rawHost: String?): Boolean {
        val host = rawHost?.trim()?.lowercase()?.removePrefix("[")?.removeSuffix("]") ?: return true
        if (host.isBlank()) return true
        if (host in BLOCKED_HOSTS || host.endsWith(".local") || host.endsWith(".internal")) return true
        // Check numeric IPv4/IPv6 literals without triggering DNS
        val isIpv4Literal = host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))
        val isIpv6Literal = host.contains(':')
        if (isIpv4Literal || isIpv6Literal) {
            return runCatching { isBlockedAddress(InetAddress.getByName(host)) }.getOrDefault(true)
        }
        return false
    }

    private fun isBlockedAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress || addr.isMulticastAddress
        ) {
            return true
        }
        val bytes = addr.address
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // 100.64.0.0/10 (CGNAT) or 0.0.0.0/8 or 169.254.0.0/16
            if (b0 == 0 || (b0 == 100 && b1 in 64..127) || (b0 == 169 && b1 == 254)) return true
        } else if (bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            // fc00::/7 Unique Local Addresses
            if ((b0 and 0xFE) == 0xFC) return true
        }
        return false
    }

    /**
     * Validates and normalizes web URLs, enforcing http/https schemes and disallowing
     * dangerous protocols (file:, javascript:, data:, intent:, content:) and SSRF hosts.
     */
    internal fun sanitizeAndValidateUrl(url: String): Result<String> {
        val trimmed = url.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("URL cannot be empty."))
        }
        if (trimmed.startsWith("file:", ignoreCase = true) ||
            trimmed.startsWith("javascript:", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true) ||
            trimmed.startsWith("content:", ignoreCase = true) ||
            trimmed.startsWith("intent:", ignoreCase = true) ||
            trimmed.startsWith("about:", ignoreCase = true)
        ) {
            return Result.failure(IllegalArgumentException("Only HTTP and HTTPS web URLs are permitted."))
        }
        val formatted = when {
            trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }
        val parsed = runCatching { URI(formatted) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid web URL."))
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return Result.failure(IllegalArgumentException("Only HTTP and HTTPS web URLs are permitted."))
        }
        val host = parsed.host
        if (isBlockedHost(host)) {
            return Result.failure(IllegalArgumentException("Local or private network URLs are not permitted."))
        }
        return Result.success(formatted)
    }

    /**
     * Loads a web URL in a headless WebView and writes the complete paginated vector PDF to [outputDir].
     */
    fun printUrlToPdf(
        context: Context,
        url: String,
        outputDir: File,
        onStatusUpdate: (String) -> Unit = {},
        onComplete: (Result<File>) -> Unit
    ) {
        val formattedUrl = sanitizeAndValidateUrl(url).getOrElse { err ->
            mainHandler.post { onComplete(Result.failure(err)) }
            return
        }
        val host = runCatching { URI(formattedUrl).host }.getOrNull()
        val appContext = context.applicationContext ?: context

        ioExecutor.execute {
            val resolvedBlocked = host == null || runCatching {
                InetAddress.getAllByName(host).any { isBlockedAddress(it) }
            }.getOrDefault(false)
            if (resolvedBlocked) {
                mainHandler.post {
                    onComplete(Result.failure(IllegalArgumentException("Local or private network URLs are not permitted.")))
                }
                return@execute
            }

            mainHandler.post {
                try {
                    onStatusUpdate("Connecting to web page...")
                    val webView = WebView(appContext)
                    setupWebViewSettings(webView)

                    val outputFile = File(outputDir, "web_${System.currentTimeMillis()}.pdf")
                    var hasHandledCompletion = false
                    lateinit var timeoutRunnable: Runnable

                    fun finishWith(result: Result<File>) {
                        if (hasHandledCompletion) return
                        hasHandledCompletion = true
                        mainHandler.removeCallbacks(timeoutRunnable)
                        runCatching { webView.stopLoading() }
                        runCatching { webView.destroy() }
                        onComplete(result)
                    }

                    timeoutRunnable = Runnable {
                        finishWith(Result.failure(IllegalStateException("Web page load timed out")))
                    }
                    mainHandler.postDelayed(timeoutRunnable, LOAD_TIMEOUT_MS)

                    webView.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val reqUri = request?.url
                            val reqScheme = reqUri?.scheme?.lowercase()
                            if (reqScheme != "http" && reqScheme != "https") {
                                return true // Disallow non-web protocol escapes (intent, market, etc.)
                            }
                            if (isBlockedHost(reqUri.host)) {
                                return true
                            }
                            return false
                        }

                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            val reqHost = request?.url?.host
                            if (reqHost != null && isBlockedHost(reqHost)) {
                                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            if (hasHandledCompletion) return
                            onStatusUpdate("Rendering web layout...")

                            // Give dynamic client-side scripts, styles and images 700ms to paint
                            mainHandler.postDelayed({
                                if (hasHandledCompletion) return@postDelayed
                                renderWebViewToPdf(
                                    webView = webView,
                                    outputFile = outputFile,
                                    isCancelled = { hasHandledCompletion },
                                    onStatusUpdate = onStatusUpdate
                                ) { result ->
                                    finishWith(result)
                                }
                            }, 700)
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            super.onReceivedError(view, request, error)
                            if (request?.isForMainFrame == true && !hasHandledCompletion) {
                                val desc = error?.description?.toString() ?: "Connection failed"
                                finishWith(Result.failure(IllegalStateException("Web error: $desc")))
                            }
                        }
                    }

                    webView.loadUrl(formattedUrl)
                } catch (t: Throwable) {
                    onComplete(Result.failure(t))
                }
            }
        }
    }

    private fun setupWebViewSettings(webView: WebView) {
        val s = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.builtInZoomControls = false
        s.displayZoomControls = false
        s.mediaPlaybackRequiresUserGesture = true

        // Strict security boundaries: disable local file and content scheme access
        s.allowFileAccess = false
        s.allowContentAccess = false
        runCatching {
            @Suppress("DEPRECATION")
            s.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            s.allowUniversalAccessFromFileURLs = false
        }
        s.setGeolocationEnabled(false)
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            s.safeBrowsingEnabled = true
        }
    }

    private fun renderWebViewToPdf(
        webView: WebView,
        outputFile: File,
        isCancelled: () -> Boolean,
        onStatusUpdate: (String) -> Unit,
        onFinished: (Result<File>) -> Unit
    ) {
        try {
            onStatusUpdate("Generating printable PDF...")

            // Standard layout viewport width (800px is ideal for A4 readable web content)
            val renderWidthPx = 800
            val widthSpec = View.MeasureSpec.makeMeasureSpec(renderWidthPx, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            webView.measure(widthSpec, heightSpec)

            val density = webView.resources.displayMetrics.density
            val totalHeightPx = max(webView.measuredHeight, (webView.contentHeight * density).toInt()).coerceAtLeast(600)
            webView.layout(0, 0, renderWidthPx, totalHeightPx)

            // Scale to map 800px onto A4 width (595 pt)
            val scaleFactor = A4_WIDTH.toFloat() / renderWidthPx.toFloat()
            val pageSliceHeightPx = (A4_HEIGHT.toFloat() / scaleFactor).toInt().coerceAtLeast(100)
            val totalPages = ceil(totalHeightPx.toFloat() / pageSliceHeightPx.toFloat()).toInt().coerceIn(1, MAX_WEB_PAGES)

            val pdfDocument = PdfDocument()
            var pageIdx = 0

            fun drawNextPage() {
                if (isCancelled()) {
                    pdfDocument.close()
                    return
                }
                if (pageIdx >= totalPages) {
                    ioExecutor.execute {
                        val result = try {
                            FileOutputStream(outputFile).use { fos ->
                                pdfDocument.writeTo(fos)
                            }
                            if (outputFile.exists() && outputFile.length() > 0) {
                                Result.success(outputFile)
                            } else {
                                Result.failure(IllegalStateException("Generated PDF was empty"))
                            }
                        } catch (t: Throwable) {
                            Result.failure(t)
                        } finally {
                            pdfDocument.close()
                        }
                        mainHandler.post { onFinished(result) }
                    }
                    return
                }
                try {
                    val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, pageIdx + 1).create()
                    val page = pdfDocument.startPage(pageInfo)
                    val canvas = page.canvas

                    canvas.save()
                    canvas.scale(scaleFactor, scaleFactor)
                    canvas.translate(0f, -(pageIdx * pageSliceHeightPx).toFloat())

                    // Clip to current page slice to avoid overflow artifacts
                    canvas.clipRect(0f, (pageIdx * pageSliceHeightPx).toFloat(), renderWidthPx.toFloat(), ((pageIdx + 1) * pageSliceHeightPx).toFloat())
                    webView.draw(canvas)
                    canvas.restore()

                    pdfDocument.finishPage(page)
                    pageIdx++
                    mainHandler.post(::drawNextPage)
                } catch (t: Throwable) {
                    pdfDocument.close()
                    onFinished(Result.failure(t))
                }
            }

            mainHandler.post(::drawNextPage)
        } catch (t: Throwable) {
            onFinished(Result.failure(t))
        }
    }
}
