package io.openprint.engine.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PrinterTransport(val label: String) {
    IPP("IPP (631)"),
    IPPS("IPPS TLS (443)"),
    RAW_ESCPR("Raw TCP 9100 (ESC/P-R)"),
    RAW_PCL("Raw TCP 9100 (PCL5)"),
    RAW_POSTSCRIPT("Raw TCP 9100 (PostScript)"),
    USB_ESCPR("USB OTG (ESC/P-R)"),
    USB_PCL("USB OTG (PCL5)"),
    USB_POSTSCRIPT("USB OTG (PostScript)"),
    BT_ESCPOS("Bluetooth (ESC/POS)")
}

enum class PaperSize(
    val label: String,
    val pwgMediaName: String,
    val widthMm: Int,
    val heightMm: Int,
    val androidMediaId: String
) {
    A4("A4", "iso_a4_210x297mm", 210, 297, "ISO_A4"),
    LETTER("US Letter", "na_letter_8.5x11in", 216, 279, "NA_LETTER"),
    LEGAL("US Legal", "na_legal_8.5x14in", 216, 356, "NA_LEGAL"),
    A5("A5", "iso_a5_148x210mm", 148, 210, "ISO_A5"),
    PHOTO_4X6("4 x 6 Photo", "na_index-4x6_4x6in", 102, 152, "NA_INDEX_4X6"),
    PHOTO_5X7("5 x 7 Photo", "na_5x7_5x7in", 127, 178, "NA_INDEX_5X7"),
    CD_DVD("CD / DVD", "custom_disc_120x120mm", 120, 120, "DISC_120MM");

    fun pixelWidth(dpi: Int): Int = ((widthMm / 25.4) * dpi).roundToInt().coerceAtLeast(1)
    fun pixelHeight(dpi: Int): Int = ((heightMm / 25.4) * dpi).roundToInt().coerceAtLeast(1)

    fun effectiveWidth(dpi: Int, orientation: PageOrientation): Int = when (orientation) {
        PageOrientation.AUTO -> pixelWidth(dpi)
        PageOrientation.PORTRAIT -> min(pixelWidth(dpi), pixelHeight(dpi))
        PageOrientation.LANDSCAPE -> max(pixelWidth(dpi), pixelHeight(dpi))
    }

    fun effectiveHeight(dpi: Int, orientation: PageOrientation): Int = when (orientation) {
        PageOrientation.AUTO -> pixelHeight(dpi)
        PageOrientation.PORTRAIT -> max(pixelWidth(dpi), pixelHeight(dpi))
        PageOrientation.LANDSCAPE -> min(pixelWidth(dpi), pixelHeight(dpi))
    }

    fun milsWidth(): Int = ((widthMm / 25.4) * 1000.0).roundToInt()
    fun milsHeight(): Int = ((heightMm / 25.4) * 1000.0).roundToInt()

    fun resolvePwgMediaName(supportedMedia: List<String>?): String {
        if (supportedMedia.isNullOrEmpty()) return pwgMediaName
        val aliases = aliasesFor(this)
        return supportedMedia.firstOrNull { candidate ->
            aliases.any { it.equals(candidate.trim(), ignoreCase = true) }
        }?.trim() ?: pwgMediaName
    }

    companion object {
        private fun aliasesFor(paper: PaperSize): Set<String> = when (paper) {
            PHOTO_4X6 -> setOf("na_index-4x6_4x6in", "na_4x6_4x6in")
            PHOTO_5X7 -> setOf("na_5x7_5x7in", "na_index-5x7_5x7in")
            CD_DVD -> setOf("custom_disc_120x120mm", "disc_120mm", "na_5x5_5x5in", "oe_disc_5x5in")
            else -> setOf(paper.pwgMediaName)
        }

        fun fromPwgMedia(pwgName: String?): PaperSize? {
            if (pwgName == null) return null
            val trimmed = pwgName.trim()
            return entries.firstOrNull { paper ->
                aliasesFor(paper).any { it.equals(trimmed, ignoreCase = true) }
            }
        }
    }
}

enum class ColorMode(val label: String, val ippValue: String) {
    COLOR("Color", "color"),
    MONOCHROME("Monochrome", "monochrome")
}

enum class DuplexMode(val label: String, val ippValue: String) {
    SIMPLEX("One-sided", "one-sided"),
    LONG_EDGE("Two-sided (long edge)", "two-sided-long-edge"),
    SHORT_EDGE("Two-sided (short edge)", "two-sided-short-edge")
}

enum class PrintQuality(val label: String, val ippEnum: Int) {
    DRAFT("Draft", 3),
    NORMAL("Standard", 4),
    HIGH("Best / Photo", 5)
}

enum class MediaType(val label: String, val ippValue: String, val escprId: Int) {
    PLAIN("Plain Paper", "stationery", 0),
    GLOSSY_PHOTO("Glossy Photo", "photographic-glossy", 11),
    MATTE_PHOTO("Matte Paper", "photographic-matte", 5),
    CD_DVD("CD / DVD Disc", "disc", 91)
}

enum class PaperSource(
    val label: String,
    val ippValue: String,
    val escprTrayType: Int,
    val escprTrayNum: Int
) {
    AUTO("Auto Select", "auto", 0x01, 0xFF),
    FRONT_CASSETTE("Front Cassette", "main", 0x01, 0x01),
    REAR_FEED("Rear Feed", "alternate", 0x01, 0x00),
    CD_TRAY("CD / DVD Tray", "disc", 0x02, 0x01)
}

enum class PageOrientation(val label: String) {
    AUTO("Auto"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class PageLayoutMode(val label: String) {
    STANDARD("1-up Normal"),
    TWO_UP("2-up Sheet"),
    FOUR_UP("4-up Sheet"),
    ID_CARD_2IN1("ID Card 2-in-1"),
    PASSPORT_GRID("Passport Grid")
}

enum class MaintenanceAction(val label: String) {
    NOZZLE_CHECK("Nozzle Check"),
    HEAD_CLEANING("Head Cleaning"),
    POWER_CLEAN("Power Ink Flush"),
    PRINTHEAD_ALIGNMENT("Head Alignment")
}

data class MaintenanceResult(
    val success: Boolean,
    val method: String,
    val detail: String
)

data class InkSupply(
    val name: String,
    val colorHex: Long?,
    val levelPercent: Int
)

data class PrinterCapabilities(
    val printerName: String = "",
    val makeAndModel: String = "",
    val state: String = "idle",
    val stateReasons: List<String> = emptyList(),
    val documentFormatsSupported: Set<String> = emptySet(),
    val mediaSupported: List<String> = emptyList(),
    val colorSupported: Boolean = true,
    val duplexSupported: Boolean = false,
    val sidesSupported: List<String> = listOf("one-sided"),
    val maxCopies: Int = 99,
    val inkSupplies: List<InkSupply> = emptyList(),
    val ippVersionsSupported: Set<String> = emptySet(),
    val jobCreationAttributesSupported: Set<String> = emptySet(),
    val operationsSupported: Set<Int> = emptySet(),
    val pwgRasterResolutionsSupported: List<Int> = emptyList(),
    val mediaTypesSupported: List<String> = emptyList(),
    val mediaSourcesSupported: List<String> = emptyList()
) {
    val supportsPdf: Boolean
        get() = matchesFormat("application/pdf")

    val supportsPwgRaster: Boolean
        get() = matchesFormat("image/pwg-raster")

    val supportsUrf: Boolean
        get() = matchesFormat("image/urf")

    val supportsJpeg: Boolean
        get() = matchesFormat("image/jpeg")

    val prefersIpp2: Boolean
        get() = ippVersionsSupported.isEmpty() || ippVersionsSupported.any { it.trim().startsWith("2.") }

    fun supportsOperation(opId: Int): Boolean =
        operationsSupported.isEmpty() || opId in operationsSupported

    fun resolvePwgDpi(preferredDpi: Int): Int {
        if (pwgRasterResolutionsSupported.isEmpty()) return preferredDpi
        // Epson inkjets use a 360 DPI nozzle grid; prefer 360 over default 300 to avoid firmware resampling.
        val isEpson = makeAndModel.contains("epson", ignoreCase = true) ||
            printerName.contains("epson", ignoreCase = true)
        if (isEpson && preferredDpi == 300 && 360 in pwgRasterResolutionsSupported) {
            return 360
        }
        if (preferredDpi in pwgRasterResolutionsSupported) return preferredDpi
        // Pick closest supported DPI, breaking ties in favor of higher sharpness.
        return pwgRasterResolutionsSupported.minWithOrNull(
            compareBy<Int> { abs(it - preferredDpi) }.thenByDescending { it }
        ) ?: preferredDpi
    }

    fun supportsSides(sidesIppValue: String): Boolean =
        sidesSupported.isEmpty() || sidesSupported.any { it.equals(sidesIppValue, ignoreCase = true) }

    private fun matchesFormat(mime: String): Boolean =
        documentFormatsSupported.any {
            val trimmed = it.trim()
            trimmed.equals(mime, ignoreCase = true) || trimmed.startsWith("$mime;", ignoreCase = true)
        }
}

data class DiscoveredPrinter(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val resourcePath: String = "/ipp/print",
    val transport: PrinterTransport = PrinterTransport.IPP,
    val discoverySource: String = "mDNS",
    val makeAndModel: String = "",
    val uuid: String? = null,
    val capabilities: PrinterCapabilities? = null,
    val usbDeviceName: String? = null,
    val bluetoothAddress: String? = null
) {
    val isIpps: Boolean
        get() = transport == PrinterTransport.IPPS || port == 443

    val isUsb: Boolean
        get() = transport == PrinterTransport.USB_ESCPR ||
            transport == PrinterTransport.USB_PCL ||
            transport == PrinterTransport.USB_POSTSCRIPT ||
            !usbDeviceName.isNullOrBlank()

    val isBluetooth: Boolean
        get() = transport == PrinterTransport.BT_ESCPOS || !bluetoothAddress.isNullOrBlank()

    fun normalizedPath(): String {
        val trimmed = resourcePath.trim()
        if (trimmed.isEmpty()) return "/"
        return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }

    private fun bracketedHost(): String {
        val clean = host.trim()
        return if (clean.contains(':') && !clean.startsWith("[")) "[$clean]" else clean
    }

    fun ippHttpUrl(): String {
        val scheme = if (isIpps) "https" else "http"
        return "$scheme://${bracketedHost()}:$port${normalizedPath()}"
    }

    fun ippPrinterUri(): String {
        val scheme = if (isIpps) "ipps" else "ipp"
        return "$scheme://${bracketedHost()}:$port${normalizedPath()}"
    }
}

data class PrintJobOptions(
    val jobName: String = "OpenPrint Document",
    val copies: Int = 1,
    val paperSize: PaperSize = PaperSize.A4,
    val colorMode: ColorMode = ColorMode.COLOR,
    val duplexMode: DuplexMode = DuplexMode.SIMPLEX,
    val quality: PrintQuality = PrintQuality.NORMAL,
    val preferredTransport: PrinterTransport? = null,
    val fitToPage: Boolean = true,
    val dpi: Int = 300,
    val mediaType: MediaType = MediaType.PLAIN,
    val paperSource: PaperSource = PaperSource.AUTO,
    val borderless: Boolean = false,
    val pageRangeSpec: String = "",
    val orientation: PageOrientation = PageOrientation.AUTO,
    val layoutMode: PageLayoutMode = PageLayoutMode.STANDARD,
    val rotationDegrees: Int = 0,
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0
)

sealed interface JobState {
    data object Idle : JobState
    data class Preparing(val detail: String) : JobState
    data class Sending(
        val page: Int,
        val totalPages: Int,
        val progress: Float,
        val bytesSent: Long = 0L,
        val totalBytes: Long = 0L,
        val transportLabel: String
    ) : JobState
    data class PrinterProcessing(
        val jobId: Int,
        val detail: String,
        val progress: Float? = null,
        val pagesCompleted: Int? = null,
        val totalPages: Int? = null,
        val printerWarnings: List<String> = emptyList()
    ) : JobState
    data class Completed(val message: String) : JobState
    data object Cancelled : JobState
    data class Failed(
        val message: String,
        val userActionHint: String? = null,
        val technicalDetail: String? = null
    ) : JobState
}
