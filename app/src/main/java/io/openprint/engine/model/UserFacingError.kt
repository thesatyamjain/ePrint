package io.openprint.engine.model

import java.util.regex.Pattern

/**
 * Human-readable, structured presentation of errors for user interfaces.
 * Translates low-level HTTP status codes, socket exceptions, and printer errors
 * into clear, actionable explanations so non-technical users understand what happened and what to do.
 */
data class UserFacingError(
    val title: String,
    val explanation: String,
    val actionHint: String,
    val technicalDetail: String? = null
) {
    /** Formatted single-string summary with action advice for toasts, labels, or compact chips. */
    fun formatCompact(): String = if (actionHint.isNotBlank()) "$title: $actionHint" else title
}

object UserFacingErrorFormatter {

    private val IP_REGEX = Pattern.compile("""\b(?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\.){3}(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\b""")
    private val RETRY_AFTER_REGEX = Pattern.compile("""(?:Retry-After\s*[:=]?\s*|\bwait\s+)(\d+)""", Pattern.CASE_INSENSITIVE)

    fun format(throwable: Throwable?, fallbackTitle: String = "Operation Failed"): UserFacingError {
        if (throwable == null) {
            return UserFacingError(
                title = fallbackTitle,
                explanation = "An unexpected error occurred.",
                actionHint = "Check printer power and Wi-Fi connection, then try again."
            )
        }
        val rawMessage = throwable.message?.trim().orEmpty()
        return format(rawMessage = rawMessage, throwable = throwable, fallbackTitle = fallbackTitle)
    }

    fun format(
        rawMessage: String,
        throwable: Throwable? = null,
        fallbackTitle: String = "Operation Failed"
    ): UserFacingError {
        val msg = rawMessage.trim()
        val combined = "$msg ${throwable?.javaClass?.simpleName.orEmpty()} ${throwable?.cause?.message.orEmpty()}".trim()

        // 1. Connection Refused
        if (combined.contains("Connection refused", ignoreCase = true) ||
            combined.contains("ConnectException", ignoreCase = true)
        ) {
            val hostPart = extractHost(combined)
            val atHost = if (hostPart != null) " at $hostPart" else ""
            return UserFacingError(
                title = "Cannot Connect to Printer",
                explanation = "The device$atHost refused the network connection.",
                actionHint = "Ensure the printer is powered ON, connected to your Wi-Fi, and that IPP/AirPrint is enabled in printer settings.",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }

        // 2. Connection Timed Out
        if (combined.contains("timeout", ignoreCase = true) ||
            combined.contains("timed out", ignoreCase = true) ||
            combined.contains("TimeoutException", ignoreCase = true)
        ) {
            val hostPart = extractHost(combined)
            val atHost = if (hostPart != null) " at $hostPart" else ""
            return UserFacingError(
                title = "Connection Timed Out",
                explanation = "The printer$atHost did not respond within the time limit.",
                actionHint = "Make sure your phone and printer are connected to the exact same Wi-Fi network and the printer is awake (not in sleep mode).",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }

        // 3. Unreachable Host / No route
        if (combined.contains("No route to host", ignoreCase = true) ||
            combined.contains("UnknownHostException", ignoreCase = true) ||
            combined.contains("unreachable", ignoreCase = true) ||
            combined.contains("Network is unreachable", ignoreCase = true)
        ) {
            val hostPart = extractHost(combined)
            val atHost = if (hostPart != null) " at $hostPart" else ""
            return UserFacingError(
                title = "Printer Unreachable",
                explanation = "Cannot find or reach the printer$atHost.",
                actionHint = "Verify your phone's Wi-Fi is connected to the same network as the printer, and check the printer's IP address.",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }

        // 4. Connection Closed / Broken Pipe / Connection Reset
        if (combined.contains("Broken pipe", ignoreCase = true) ||
            combined.contains("Connection reset", ignoreCase = true) ||
            combined.contains("EOFException", ignoreCase = true)
        ) {
            return UserFacingError(
                title = "Connection Interrupted",
                explanation = "The printer closed the connection while receiving data.",
                actionHint = "Restart the printer and verify Wi-Fi signal, or add the printer via Add Printer using Raw 9100.",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }

        // 5. HTTP 500 / Internal server error
        if (hasHttpCode(combined, 500) || combined.contains("Internal Server Error", ignoreCase = true)) {
            val hostPart = extractHost(combined)
            val atHost = if (hostPart != null) " at $hostPart" else ""
            return UserFacingError(
                title = "Printer Error (HTTP 500)",
                explanation = "The printer$atHost rejected the job. Its print queue may be paused or an error occurred on the printer.",
                actionHint = "Check printer screen for alerts (paper jam, out of paper, low ink, or door open). If clear, restart the printer (power off and on) or add it via Add Printer (Raw 9100).",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }

        // 6. HTTP 503 / Device busy / Retry-After
        if (hasHttpCode(combined, 503) ||
            combined.contains("Service Unavailable", ignoreCase = true) ||
            combined.contains("Scanner busy", ignoreCase = true) ||
            combined.contains("Retry-After", ignoreCase = true)
        ) {
            val waitSecs = extractRetryAfterSeconds(combined)
            val waitPhrase = if (waitSecs != null) "Please wait about ${waitSecs}s" else "Wait a few seconds"
            return UserFacingError(
                title = "Device is Busy (HTTP 503)",
                explanation = "The printer or scanner is currently busy with another operation or warming up.",
                actionHint = "$waitPhrase and try again, or check the printer screen to cancel active jobs.",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }

        // 7. HTTP 400 / Bad Request / Unsupported attributes
        if (hasHttpCode(combined, 400) || combined.contains("Bad Request", ignoreCase = true)) {
            return UserFacingError(
                title = "Unsupported Print Settings (HTTP 400)",
                explanation = "The printer did not accept the print settings (e.g. paper size, resolution, or format).",
                actionHint = "In Print Setup, try standard A4 or US Letter with Standard quality, or add the printer via Add Printer using Raw 9100.",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }

        // 8. HTTP 404 / Not Found / eSCL NextDocument
        if (hasHttpCode(combined, 404) || combined.contains("Not Found", ignoreCase = true)) {
            val isNextDoc = combined.contains("NextDocument", ignoreCase = true)
            if (isNextDoc) {
                return UserFacingError(
                    title = "No Scanned Document Received",
                    explanation = "The scanner did not deliver a page image.",
                    actionHint = "Ensure a document is placed flat on the scanner glass or inserted in the ADF feeder, then try Scan Page again.",
                    technicalDetail = msg.ifBlank { throwable?.toString() }
                )
            }
            return UserFacingError(
                title = "Service Not Found (HTTP 404)",
                explanation = "The printer was reached, but the print/scan service path does not exist on this device.",
                actionHint = "Rediscover printers or check the printer IP and path (e.g. /ipp/print or /eSCL).",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }

        // 9. HTTP 401 / 403 / Access Denied
        if (hasHttpCode(combined, 401) ||
            hasHttpCode(combined, 403) ||
            combined.contains("Forbidden", ignoreCase = true) ||
            combined.contains("Unauthorized", ignoreCase = true)
        ) {
            return UserFacingError(
                title = "Access Restricted",
                explanation = "The printer requires an administrator password or restricted network permissions.",
                actionHint = "Check access control or user authentication in the printer's web configuration page.",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }

        // 10. Document / Page Range validation errors
        if (combined.contains("password", ignoreCase = true) ||
            combined.contains("protected", ignoreCase = true) ||
            combined.contains("SecurityException", ignoreCase = true)
        ) {
            return UserFacingError(
                title = "Password-Protected PDF",
                explanation = "This PDF is locked with a password (common with Aadhaar cards, bank statements, and bills).",
                actionHint = "Open the PDF in Google Drive or Chrome, enter the password, tap Print -> 'Save as PDF' to save an unlocked copy, then print that copy.",
                technicalDetail = msg.ifBlank { throwable?.toString() }
            )
        }
        if (combined.contains("page range", ignoreCase = true) || combined.contains("No valid pages", ignoreCase = true)) {
            return UserFacingError(
                title = "Invalid Page Range",
                explanation = msg.ifBlank { "The entered page range does not match pages in this document." },
                actionHint = "Check page numbers (e.g. 1-3, 5) or clear the range box to print all pages.",
                technicalDetail = msg
            )
        }
        if (combined.contains("no printable", ignoreCase = true)) {
            return UserFacingError(
                title = "No Printable Content",
                explanation = msg.ifBlank { "The selected file contains no printable pages." },
                actionHint = "Select a PDF document, photo, or text file to print.",
                technicalDetail = msg
            )
        }

        // 11. Numeric or cryptic short codes (e.g. "20", "28", "errno 20")
        val isNumericOrShort = msg.toIntOrNull() != null ||
            (msg.length in 1..4 && msg.all { it.isDigit() }) ||
            msg.matches(Regex("""^(?:errno\s*)?\d+$""", RegexOption.IGNORE_CASE))

        if (isNumericOrShort) {
            val isScan = fallbackTitle.contains("Scan", ignoreCase = true)
            val dev = if (isScan) "scanner" else "printer"
            return UserFacingError(
                title = if (isScan) "Scanner Hardware Alert ($msg)" else "Device Hardware Alert ($msg)",
                explanation = "The $dev reported status code $msg or closed the network connection unexpectedly.",
                actionHint = if (isScan) {
                    "Check that the scanner lid is closed, check for paper jams in the feeder, and verify the scanner is awake and idle."
                } else {
                    "Check the printer screen for alerts (paper jam, out of paper, door open), power-cycle the printer, and try again."
                },
                technicalDetail = "Device response code: $msg"
            )
        }

        // 12. Fallback for general errors
        return UserFacingError(
            title = fallbackTitle,
            explanation = msg.ifBlank { "An error occurred while communicating with the printer." },
            actionHint = "Check the printer screen for alerts, ensure phone and printer are on the same Wi-Fi, or restart the printer.",
            technicalDetail = if (msg.length > 30) msg else null
        )
    }

    fun toFailedJobState(throwable: Throwable?, fallbackTitle: String = "Print failed"): JobState.Failed {
        val err = format(throwable, fallbackTitle)
        return JobState.Failed(
            message = err.explanation,
            userActionHint = err.actionHint,
            technicalDetail = err.technicalDetail
        )
    }

    fun fromJobState(state: JobState.Failed): UserFacingError {
        if (!state.userActionHint.isNullOrBlank()) {
            val title = when {
                state.message.contains("timeout", ignoreCase = true) || state.technicalDetail?.contains("timeout", ignoreCase = true) == true -> "Connection Timed Out"
                state.message.contains("unreachable", ignoreCase = true) || state.technicalDetail?.contains("unreachable", ignoreCase = true) == true -> "Printer Unreachable"
                hasHttpCode(state.message, 500) || hasHttpCode(state.technicalDetail.orEmpty(), 500) -> "Printer Error (HTTP 500)"
                hasHttpCode(state.message, 503) || hasHttpCode(state.technicalDetail.orEmpty(), 503) -> "Device Busy (HTTP 503)"
                else -> "Print Job Failed"
            }
            return UserFacingError(
                title = title,
                explanation = state.message,
                actionHint = state.userActionHint,
                technicalDetail = state.technicalDetail
            )
        }
        return format(state.message, fallbackTitle = "Print Job Failed")
    }

    private fun hasHttpCode(text: String, code: Int): Boolean =
        Regex("""(?<![.#\d])$code(?![.\d]|ms\b)""", RegexOption.IGNORE_CASE).containsMatchIn(text)

    private fun extractHost(text: String): String? {
        val matcher = IP_REGEX.matcher(text)
        return if (matcher.find()) matcher.group(0) else null
    }

    private fun extractRetryAfterSeconds(text: String): Long? {
        val matcher = RETRY_AFTER_REGEX.matcher(text)
        return if (matcher.find()) matcher.group(1)?.toLongOrNull() else null
    }
}
