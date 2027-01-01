package io.openprint.engine.discovery

import android.content.Context
import android.content.SharedPreferences
import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.MediaType
import io.openprint.engine.model.PageLayoutMode
import io.openprint.engine.model.PageOrientation
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PaperSource
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrintQuality
import io.openprint.engine.model.PrinterTransport

/**
 * Persists user-added manual LAN printers, last-used equipment, and user print/scan preferences in SharedPreferences.
 */
object PrinterStore {

    private const val PREFS_NAME = "openprint_prefs"
    private const val KEY_MANUAL_PRINTERS = "manual_printers_v1"
    private const val KEY_SNMP_ENABLED = "snmp_enabled"
    private const val KEY_ESCPR_FALLBACK = "escpr_fallback_enabled"
    private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed_v1"
    private const val KEY_PRINT_HISTORY = "print_history_v1"
    private const val MAX_HISTORY_ENTRIES = 50

    // Last-used equipment
    const val KEY_LAST_PRINTER_ID = "last_selected_printer_id"
    const val KEY_LAST_PRINTER_HOST = "last_selected_printer_host"
    const val KEY_LAST_PRINTER_NAME = "last_selected_printer_name"
    const val KEY_LAST_SCANNER_ID = "last_selected_scanner_id"

    // Print options defaults
    const val KEY_PREF_PAPER_SIZE = "pref_paper_size"
    const val KEY_PREF_COLOR_MODE = "pref_color_mode"
    const val KEY_PREF_DUPLEX_MODE = "pref_duplex_mode"
    const val KEY_PREF_QUALITY = "pref_quality"
    const val KEY_PREF_FIT_TO_PAGE = "pref_fit_to_page"
    const val KEY_PREF_BORDERLESS = "pref_borderless"
    const val KEY_PREF_MEDIA_TYPE = "pref_media_type"
    const val KEY_PREF_PAPER_SOURCE = "pref_paper_source"
    const val KEY_PREF_ORIENTATION = "pref_orientation"
    const val KEY_PREF_LAYOUT_MODE = "pref_layout_mode"

    // Scan settings defaults
    const val KEY_LAST_SCAN_DPI = "last_scan_dpi"
    const val KEY_LAST_SCAN_COLOR = "last_scan_color_mode"
    const val KEY_LAST_SCAN_SOURCE = "last_scan_source"

    fun loadManualPrinters(context: Context): List<DiscoveredPrinter> {
        val raw = prefs(context).getString(KEY_MANUAL_PRINTERS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split('|')
                if (parts.size < 5) return@mapNotNull null
                val host = parts[0].trim()
                val port = parts[1].toIntOrNull()?.takeIf { it in 1..65535 } ?: return@mapNotNull null
                val transport = runCatching { PrinterTransport.valueOf(parts[2]) }.getOrNull()
                    ?: when (port) {
                        9100 -> PrinterTransport.RAW_ESCPR
                        443 -> PrinterTransport.IPPS
                        else -> PrinterTransport.IPP
                    }
                val path = parts[3].trim().ifBlank { "/ipp/print" }
                val name = parts[4].trim().ifBlank { host }
                if (host.isBlank()) return@mapNotNull null
                DiscoveredPrinter(
                    id = "manual:$host:$port:${transport.name}",
                    name = name,
                    host = host,
                    port = port,
                    resourcePath = path,
                    transport = transport,
                    discoverySource = "Saved"
                )
            }
            .toList()
    }

    @Synchronized
    fun saveManualPrinter(context: Context, printer: DiscoveredPrinter) {
        val cleanHost = sanitizeField(printer.host)
        if (cleanHost.isBlank() || printer.port !in 1..65535) return
        val cleanPrinter = printer.copy(host = cleanHost)
        val existing = loadManualPrinters(context)
            .filterNot { it.host == cleanHost && it.port == printer.port && it.transport == printer.transport }
        val updated = listOf(cleanPrinter) + existing
        writeManualList(context, updated)
    }

    @Synchronized
    fun removeManualPrinter(context: Context, printer: DiscoveredPrinter) {
        val cleanHost = sanitizeField(printer.host)
        val updated = loadManualPrinters(context)
            .filterNot { it.host == cleanHost && it.port == printer.port && it.transport == printer.transport }
        writeManualList(context, updated)
    }

    private fun writeManualList(context: Context, list: List<DiscoveredPrinter>) {
        val serialized = list.joinToString("\n") { p ->
            val safeHost = sanitizeField(p.host)
            val safeName = sanitizeField(p.name)
            val safePath = p.resourcePath.replace('|', '/').replace('\n', ' ').replace('\r', ' ').trim()
            "$safeHost|${p.port}|${p.transport.name}|$safePath|$safeName"
        }
        prefs(context).edit().putString(KEY_MANUAL_PRINTERS, serialized).apply()
    }

    private fun sanitizeField(value: String): String =
        value.replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    fun isSnmpDiscoveryEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SNMP_ENABLED, true)

    fun setSnmpDiscoveryEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SNMP_ENABLED, enabled).apply()
    }

    fun isEscprFallbackEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ESCPR_FALLBACK, true)

    fun setEscprFallbackEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ESCPR_FALLBACK, enabled).apply()
    }

    // Last-used printer persistence
    fun getLastSelectedPrinterId(context: Context): String? =
        getLastSelectedPrinterId(prefs(context))

    fun getLastSelectedPrinterId(p: SharedPreferences): String? =
        p.getString(KEY_LAST_PRINTER_ID, null)?.takeIf { it.isNotBlank() }

    fun getLastSelectedPrinterHost(context: Context): String? =
        getLastSelectedPrinterHost(prefs(context))

    fun getLastSelectedPrinterHost(p: SharedPreferences): String? =
        p.getString(KEY_LAST_PRINTER_HOST, null)?.takeIf { it.isNotBlank() }

    fun getLastSelectedPrinterName(context: Context): String? =
        getLastSelectedPrinterName(prefs(context))

    fun getLastSelectedPrinterName(p: SharedPreferences): String? =
        p.getString(KEY_LAST_PRINTER_NAME, null)?.takeIf { it.isNotBlank() }

    @Synchronized
    fun setLastSelectedPrinter(context: Context, id: String?, host: String?, name: String? = null) {
        setLastSelectedPrinter(prefs(context), id, host, name)
    }

    @Synchronized
    fun setLastSelectedPrinter(p: SharedPreferences, id: String?, host: String?, name: String? = null) {
        val editor = p.edit()
        if (id.isNullOrBlank()) editor.remove(KEY_LAST_PRINTER_ID) else editor.putString(KEY_LAST_PRINTER_ID, id.trim())
        if (host.isNullOrBlank()) editor.remove(KEY_LAST_PRINTER_HOST) else editor.putString(KEY_LAST_PRINTER_HOST, host.trim())
        if (name.isNullOrBlank()) editor.remove(KEY_LAST_PRINTER_NAME) else editor.putString(KEY_LAST_PRINTER_NAME, name.trim())
        editor.apply()
    }

    // Last-used scanner persistence
    fun getLastSelectedScannerId(context: Context): String? =
        getLastSelectedScannerId(prefs(context))

    fun getLastSelectedScannerId(p: SharedPreferences): String? =
        p.getString(KEY_LAST_SCANNER_ID, null)?.takeIf { it.isNotBlank() }

    @Synchronized
    fun setLastSelectedScannerId(context: Context, id: String?) {
        setLastSelectedScannerId(prefs(context), id)
    }

    @Synchronized
    fun setLastSelectedScannerId(p: SharedPreferences, id: String?) {
        val editor = p.edit()
        if (id.isNullOrBlank()) editor.remove(KEY_LAST_SCANNER_ID) else editor.putString(KEY_LAST_SCANNER_ID, id.trim())
        editor.apply()
    }

    fun getLastScanDpi(context: Context): Int =
        getLastScanDpi(prefs(context))

    fun getLastScanDpi(p: SharedPreferences): Int =
        p.getInt(KEY_LAST_SCAN_DPI, 300).takeIf { it in 75..2400 } ?: 300

    @Synchronized
    fun setLastScanDpi(context: Context, dpi: Int) {
        setLastScanDpi(prefs(context), dpi)
    }

    @Synchronized
    fun setLastScanDpi(p: SharedPreferences, dpi: Int) {
        if (dpi in 75..2400) {
            p.edit().putInt(KEY_LAST_SCAN_DPI, dpi).apply()
        }
    }

    fun getLastScanColorMode(context: Context): String =
        getLastScanColorMode(prefs(context))

    fun getLastScanColorMode(p: SharedPreferences): String =
        p.getString(KEY_LAST_SCAN_COLOR, "RGB24")?.takeIf { it.isNotBlank() } ?: "RGB24"

    @Synchronized
    fun setLastScanColorMode(context: Context, mode: String) {
        setLastScanColorMode(prefs(context), mode)
    }

    @Synchronized
    fun setLastScanColorMode(p: SharedPreferences, mode: String) {
        if (mode.isNotBlank()) {
            p.edit().putString(KEY_LAST_SCAN_COLOR, mode.trim()).apply()
        }
    }

    fun getLastScanSource(context: Context): String =
        getLastScanSource(prefs(context))

    fun getLastScanSource(p: SharedPreferences): String =
        p.getString(KEY_LAST_SCAN_SOURCE, "Platen")?.takeIf { it.isNotBlank() } ?: "Platen"

    @Synchronized
    fun setLastScanSource(context: Context, source: String) {
        setLastScanSource(prefs(context), source)
    }

    @Synchronized
    fun setLastScanSource(p: SharedPreferences, source: String) {
        if (source.isNotBlank()) {
            p.edit().putString(KEY_LAST_SCAN_SOURCE, source.trim()).apply()
        }
    }

    // Print setup preferences persistence
    fun loadDefaultPrintOptions(context: Context): PrintJobOptions =
        loadDefaultPrintOptions(prefs(context))

    fun loadDefaultPrintOptions(p: SharedPreferences): PrintJobOptions {
        val paperSize = p.getString(KEY_PREF_PAPER_SIZE, null)?.let {
            runCatching { PaperSize.valueOf(it) }.getOrNull()
        } ?: PaperSize.A4
        val colorMode = p.getString(KEY_PREF_COLOR_MODE, null)?.let {
            runCatching { ColorMode.valueOf(it) }.getOrNull()
        } ?: ColorMode.COLOR
        val duplexMode = p.getString(KEY_PREF_DUPLEX_MODE, null)?.let {
            runCatching { DuplexMode.valueOf(it) }.getOrNull()
        } ?: DuplexMode.SIMPLEX
        val quality = p.getString(KEY_PREF_QUALITY, null)?.let {
            runCatching { PrintQuality.valueOf(it) }.getOrNull()
        } ?: PrintQuality.NORMAL
        val fitToPage = p.getBoolean(KEY_PREF_FIT_TO_PAGE, true)
        val borderless = p.getBoolean(KEY_PREF_BORDERLESS, false)
        val mediaType = p.getString(KEY_PREF_MEDIA_TYPE, null)?.let {
            runCatching { MediaType.valueOf(it) }.getOrNull()
        } ?: MediaType.PLAIN
        val paperSource = p.getString(KEY_PREF_PAPER_SOURCE, null)?.let {
            runCatching { PaperSource.valueOf(it) }.getOrNull()
        } ?: PaperSource.AUTO
        val orientation = p.getString(KEY_PREF_ORIENTATION, null)?.let {
            runCatching { PageOrientation.valueOf(it) }.getOrNull()
        } ?: PageOrientation.AUTO
        val layoutMode = p.getString(KEY_PREF_LAYOUT_MODE, null)?.let {
            runCatching { PageLayoutMode.valueOf(it) }.getOrNull()
        } ?: PageLayoutMode.STANDARD

        return PrintJobOptions(
            copies = 1,
            paperSize = paperSize,
            colorMode = colorMode,
            duplexMode = duplexMode,
            quality = quality,
            fitToPage = fitToPage,
            borderless = borderless,
            mediaType = mediaType,
            paperSource = paperSource,
            orientation = orientation,
            layoutMode = layoutMode
        )
    }

    @Synchronized
    fun saveDefaultPrintOptions(context: Context, options: PrintJobOptions) {
        saveDefaultPrintOptions(prefs(context), options)
    }

    @Synchronized
    fun saveDefaultPrintOptions(p: SharedPreferences, options: PrintJobOptions) {
        p.edit()
            .putString(KEY_PREF_PAPER_SIZE, options.paperSize.name)
            .putString(KEY_PREF_COLOR_MODE, options.colorMode.name)
            .putString(KEY_PREF_DUPLEX_MODE, options.duplexMode.name)
            .putString(KEY_PREF_QUALITY, options.quality.name)
            .putBoolean(KEY_PREF_FIT_TO_PAGE, options.fitToPage)
            .putBoolean(KEY_PREF_BORDERLESS, options.borderless)
            .putString(KEY_PREF_MEDIA_TYPE, options.mediaType.name)
            .putString(KEY_PREF_PAPER_SOURCE, options.paperSource.name)
            .putString(KEY_PREF_ORIENTATION, options.orientation.name)
            .putString(KEY_PREF_LAYOUT_MODE, options.layoutMode.name)
            .apply()
    }

    @Synchronized
    fun resetDefaultPreferences(context: Context) {
        resetDefaultPreferences(prefs(context))
    }

    @Synchronized
    fun resetDefaultPreferences(p: SharedPreferences) {
        p.edit()
            .remove(KEY_LAST_PRINTER_ID)
            .remove(KEY_LAST_PRINTER_HOST)
            .remove(KEY_LAST_PRINTER_NAME)
            .remove(KEY_LAST_SCANNER_ID)
            .remove(KEY_PREF_PAPER_SIZE)
            .remove(KEY_PREF_COLOR_MODE)
            .remove(KEY_PREF_DUPLEX_MODE)
            .remove(KEY_PREF_QUALITY)
            .remove(KEY_PREF_FIT_TO_PAGE)
            .remove(KEY_PREF_BORDERLESS)
            .remove(KEY_PREF_MEDIA_TYPE)
            .remove(KEY_PREF_PAPER_SOURCE)
            .remove(KEY_PREF_ORIENTATION)
            .remove(KEY_PREF_LAYOUT_MODE)
            .remove(KEY_LAST_SCAN_DPI)
            .remove(KEY_LAST_SCAN_COLOR)
            .remove(KEY_LAST_SCAN_SOURCE)
            .apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Onboarding one-way gate
    fun isOnboardingCompleted(context: Context): Boolean =
        isOnboardingCompleted(prefs(context))

    fun isOnboardingCompleted(p: SharedPreferences): Boolean =
        p.getBoolean(KEY_ONBOARDING_COMPLETED, false)

    fun setOnboardingCompleted(context: Context, completed: Boolean) {
        setOnboardingCompleted(prefs(context), completed)
    }

    fun setOnboardingCompleted(p: SharedPreferences, completed: Boolean) {
        p.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
    }

    // Completed print job history
    data class PrintJobHistoryEntry(
        val id: Long,
        val title: String,
        val printerName: String,
        val pageCount: Int,
        val copies: Int,
        val status: String,
        val summary: String,
        val timestampMs: Long
    )

    fun loadPrintHistory(context: Context): List<PrintJobHistoryEntry> =
        loadPrintHistory(prefs(context))

    fun loadPrintHistory(p: SharedPreferences): List<PrintJobHistoryEntry> {
        val raw = p.getString(KEY_PRINT_HISTORY, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split('|')
                if (parts.size < 8) return@mapNotNull null
                val id = parts[0].toLongOrNull() ?: return@mapNotNull null
                val title = parts[1].trim().ifBlank { "Untitled Document" }
                val printerName = parts[2].trim().ifBlank { "Unknown Printer" }
                val pageCount = parts[3].toIntOrNull()?.coerceAtLeast(0) ?: 0
                val copies = parts[4].toIntOrNull()?.coerceAtLeast(1) ?: 1
                val status = parts[5].trim().ifBlank { "COMPLETED" }
                val summary = parts[6].trim()
                val timestampMs = parts[7].toLongOrNull() ?: 0L
                PrintJobHistoryEntry(
                    id = id,
                    title = title,
                    printerName = printerName,
                    pageCount = pageCount,
                    copies = copies,
                    status = status,
                    summary = summary,
                    timestampMs = timestampMs
                )
            }
            .toList()
    }

    @Synchronized
    fun recordPrintHistory(context: Context, entry: PrintJobHistoryEntry) {
        recordPrintHistory(prefs(context), entry)
    }

    @Synchronized
    fun recordPrintHistory(p: SharedPreferences, entry: PrintJobHistoryEntry) {
        val existing = loadPrintHistory(p).filterNot { it.id == entry.id }
        val updated = (listOf(entry) + existing).take(MAX_HISTORY_ENTRIES)
        val serialized = updated.joinToString("\n") { item ->
            listOf(
                item.id.toString(),
                sanitizeField(item.title),
                sanitizeField(item.printerName),
                item.pageCount.coerceAtLeast(0).toString(),
                item.copies.coerceAtLeast(1).toString(),
                sanitizeField(item.status),
                sanitizeField(item.summary),
                item.timestampMs.toString()
            ).joinToString("|")
        }
        p.edit().putString(KEY_PRINT_HISTORY, serialized).apply()
    }

    @Synchronized
    fun clearPrintHistory(context: Context) {
        clearPrintHistory(prefs(context))
    }

    @Synchronized
    fun clearPrintHistory(p: SharedPreferences) {
        p.edit().remove(KEY_PRINT_HISTORY).apply()
    }
}
