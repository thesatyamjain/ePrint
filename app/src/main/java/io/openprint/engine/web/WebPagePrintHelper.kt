package io.openprint.engine.web

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.File
import java.io.FileOutputStream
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

    // A4 dimensions in points (72 pt / inch)
    private const val A4_WIDTH = 595
    private const val A4_HEIGHT = 842
    private const val MAX_WEB_PAGES = 50

    /**
     * Validates and normalizes web URLs, enforcing http/https schemes and disallowing
     * dangerous protocols (file:, javascript:, data:, intent:, content:).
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
        mainHandler.post {
            try {
                val formattedUrl = sanitizeAndValidateUrl(url).getOrElse { err ->
                    onComplete(Result.failure(err))
                    return@post
                }

                onStatusUpdate("Connecting to web page...")
                val webView = WebView(context)
                setupWebViewSettings(webView)

                val outputFile = File(outputDir, "web_${System.currentTimeMillis()}.pdf")
                var hasHandledCompletion = false

                webView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val reqScheme = request?.url?.scheme?.lowercase()
                        if (reqScheme != "http" && reqScheme != "https") {
                            return true // Disallow non-web protocol escapes (intent, market, etc.)
                        }
                        return false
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
                                onStatusUpdate = onStatusUpdate
                            ) { result ->
                                if (!hasHandledCompletion) {
                                    hasHandledCompletion = true
                                    runCatching { webView.destroy() }
                                    onComplete(result)
                                }
                            }
                        }, 700)
                    }

                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                        super.onReceivedError(view, request, error)
                        if (request?.isForMainFrame == true && !hasHandledCompletion) {
                            hasHandledCompletion = true
                            val desc = error?.description?.toString() ?: "Connection failed"
                            runCatching { webView.destroy() }
                            onComplete(Result.failure(IllegalStateException("Web error: $desc")))
                        }
                    }
                }

                webView.loadUrl(formattedUrl)
            } catch (t: Throwable) {
                onComplete(Result.failure(t))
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
            try {
                for (pageIdx in 0 until totalPages) {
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
                }

                FileOutputStream(outputFile).use { fos ->
                    pdfDocument.writeTo(fos)
                }

                if (outputFile.exists() && outputFile.length() > 0) {
                    onFinished(Result.success(outputFile))
                } else {
                    onFinished(Result.failure(IllegalStateException("Generated PDF was empty")))
                }
            } finally {
                pdfDocument.close()
            }
        } catch (t: Throwable) {
            onFinished(Result.failure(t))
        }
    }
}
