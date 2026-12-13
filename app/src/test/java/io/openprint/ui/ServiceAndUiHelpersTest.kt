package io.openprint.ui

import android.content.SharedPreferences
import io.openprint.engine.PrintCoordinator
import io.openprint.engine.discovery.PrinterStore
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
import io.openprint.engine.model.PrinterCapabilities
import io.openprint.engine.model.PrinterTransport
import io.openprint.engine.raster.PageRenderer
import io.openprint.engine.scan.EsclCapabilities
import io.openprint.engine.usb.UsbPrinterTransport
import io.openprint.service.OpenPrintService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceAndUiHelpersTest {

    @Test
    fun parsePrinterInputHandlesUrlsIpv6AndHostPort() {
        val url = AddPrintersActivity.parsePrinterInput(
            rawHost = "ipps://[2001:db8::42]:8443/ipp/printer",
            currentPort = "631",
            currentPath = "/ipp/print",
            currentTransport = PrinterTransport.IPP
        )
        assertEquals("2001:db8::42", url.host)
        assertEquals("8443", url.portText)
        assertEquals("/ipp/printer", url.resourcePath)
        assertEquals(PrinterTransport.IPPS, url.transport)

        val bracketedIpv6 = AddPrintersActivity.parsePrinterInput(
            rawHost = "[fe80::1]:9100",
            currentPort = "631",
            currentPath = "/ipp/print",
            currentTransport = PrinterTransport.IPP
        )
        assertEquals("fe80::1", bracketedIpv6.host)
        assertEquals("9100", bracketedIpv6.portText)

        val bareIpv6 = AddPrintersActivity.parsePrinterInput(
            rawHost = "fe80::1",
            currentPort = "631",
            currentPath = "/ipp/print",
            currentTransport = PrinterTransport.IPP
        )
        assertEquals("fe80::1", bareIpv6.host)
        assertEquals("631", bareIpv6.portText)

        val ipv4WithPort = AddPrintersActivity.parsePrinterInput(
            rawHost = "192.168.1.55:8631",
            currentPort = "631",
            currentPath = "/ipp/print",
            currentTransport = PrinterTransport.IPP
        )
        assertEquals("192.168.1.55", ipv4WithPort.host)
        assertEquals("8631", ipv4WithPort.portText)
    }

    @Test
    fun hostPortAndPathValidationEnforcesBoundsAndDelimiterSafety() {
        assertNull(AddPrintersActivity.validateHost(""))
        assertNull(AddPrintersActivity.validateHost("192.168.1.1|bad"))
        assertNull(AddPrintersActivity.validateHost("192.168.1.1/ipp"))
        assertNull(AddPrintersActivity.validateHost("host:abc"))
        assertEquals("fe80::1%wlan0", AddPrintersActivity.validateHost("[fe80::1%wlan0]"))
        assertEquals("epson.local", AddPrintersActivity.validateHost(" epson.local "))

        assertEquals(9100, AddPrintersActivity.validatePort("", PrinterTransport.RAW_ESCPR))
        assertEquals(443, AddPrintersActivity.validatePort("", PrinterTransport.IPPS))
        assertNull(AddPrintersActivity.validatePort("0", PrinterTransport.IPP))
        assertNull(AddPrintersActivity.validatePort("65536", PrinterTransport.IPP))
        assertEquals(631, AddPrintersActivity.validatePort("631", PrinterTransport.IPP))

        assertEquals("/ipp/print", AddPrintersActivity.normalizePath(""))
        assertEquals("/ipp/printer", AddPrintersActivity.normalizePath("ipp/printer"))
        assertEquals("[fe80::1]:631", AddPrintersActivity.formatHostPort("fe80::1", 631))
        assertEquals("192.168.1.10:631", AddPrintersActivity.formatHostPort("192.168.1.10", 631))
    }

    @Test
    fun openPrintServiceMediaAliasesAndFallbackIdParsingWork() {
        val photoOnly = OpenPrintService.matchingPaperSizes(listOf("na_4x6_4x6in", "na_index-5x7_5x7in"))
        assertEquals(listOf(PaperSize.PHOTO_4X6, PaperSize.PHOTO_5X7), photoOnly)
        assertEquals(PaperSize.PHOTO_4X6, OpenPrintService.pickDefaultPaperSize(photoOnly, "US"))
        assertEquals(PaperSize.LETTER, OpenPrintService.pickDefaultPaperSize(listOf(PaperSize.A4, PaperSize.LETTER), "US"))
        assertEquals(PaperSize.A4, OpenPrintService.pickDefaultPaperSize(listOf(PaperSize.A4, PaperSize.LETTER), "DE"))

        assertEquals(PrintQuality.HIGH, OpenPrintService.mapDpiToQuality(600))
        assertEquals(PrintQuality.NORMAL, OpenPrintService.mapDpiToQuality(300))
        assertEquals(PrintQuality.DRAFT, OpenPrintService.mapDpiToQuality(150))

        val mdnsIpv6 = OpenPrintService.parsePrinterIdFallback("mdns:fe80::1:IPPS")
        assertNotNull(mdnsIpv6)
        assertEquals("fe80::1", mdnsIpv6!!.host)
        assertEquals(PrinterTransport.IPPS, mdnsIpv6.transport)
        assertEquals(443, mdnsIpv6.port)

        val ippIpv6 = OpenPrintService.parsePrinterIdFallback("ipp:2001:db8::5:631")
        assertNotNull(ippIpv6)
        assertEquals("2001:db8::5", ippIpv6!!.host)
        assertEquals(631, ippIpv6.port)

        assertTrue(OpenPrintService.matchingPaperSizes(emptyList()).contains(PaperSize.A4))
    }

    @Test
    fun mainActivityClampsOptionsToCapabilitiesAndSanitizesNames() {
        val caps = PrinterCapabilities(
            colorSupported = false,
            duplexSupported = false,
            maxCopies = 10
        )
        val initial = PrintJobOptions(
            copies = 25,
            colorMode = ColorMode.COLOR,
            duplexMode = DuplexMode.LONG_EDGE
        )
        val clamped = MainActivity.clampOptionsToCapabilities(initial, caps)
        assertEquals(10, clamped.copies)
        assertEquals(ColorMode.MONOCHROME, clamped.colorMode)
        assertEquals(DuplexMode.SIMPLEX, clamped.duplexMode)

        assertEquals("Selected Document", MainActivity.fallbackNameFromSegment(""))
        assertEquals("doc.pdf", MainActivity.fallbackNameFromSegment("primary:Download/doc.pdf"))
        assertNull(MainActivity.sanitizeDisplayFileName("   "))
        assertEquals("Meeting_Notes", MainActivity.sanitizeDisplayFileName("Meeting:Notes"))
    }

    @Test
    fun validatesBorderlessTransformDiscSizeAndUsbInterfaceSelection() {
        val fitInside = PageRenderer.computeFitTransform(1000f, 500f, 400f, 600f, fitInside = true)
        assertEquals(0.4f, fitInside[0], 0.001f)
        assertEquals(0f, fitInside[1], 0.01f)
        assertTrue("Letterbox top offset should be positive", fitInside[2] > 0f)

        val borderless = PageRenderer.computeFitTransform(1000f, 500f, 400f, 600f, fitInside = false)
        assertEquals(1.2f, borderless[0], 0.001f)
        assertTrue("Borderless crop X offset should be negative", borderless[1] < 0f)
        assertEquals(0f, borderless[2], 0.01f)

        assertEquals(PaperSize.CD_DVD, OpenPrintService.resolvePaperSizeByMediaId("DISC_120MM"))
        val usbPrinter = DiscoveredPrinter(
            id = UsbPrinterTransport.usbPrinterId(0x04B8, 0x08E5, "/dev/bus/usb/001/002"),
            name = "EPSON L3110",
            host = "usb-otg",
            port = 0,
            transport = PrinterTransport.USB_ESCPR,
            usbDeviceName = "/dev/bus/usb/001/002"
        )
        assertEquals(
            PrintCoordinator.WirePlan.USB_ESCPR,
            PrintCoordinator.selectWirePlan(usbPrinter, isPdfSource = true, capabilities = null, allowEscprFallback = true)
        )
        assertTrue(UsbPrinterTransport.isUsbPrinterInterface(7, hasBulkOut = true))
        assertTrue(!UsbPrinterTransport.isUsbPrinterInterface(7, hasBulkOut = false))
        assertTrue(!UsbPrinterTransport.isUsbPrinterInterface(3, hasBulkOut = true))

        val usbParsed = OpenPrintService.parsePrinterIdFallback("usb:04b8:08e5:/dev/bus/usb/001/002")
        assertNotNull(usbParsed)
        assertEquals(PrinterTransport.USB_ESCPR, usbParsed!!.transport)
        assertEquals("/dev/bus/usb/001/002", usbParsed.usbDeviceName)
    }

    @Test
    fun printOptionsSaverRoundTripsAndHandlesLegacySavedState() {
        val full = PrintJobOptions(
            jobName = "Passport Sheet",
            copies = 3,
            paperSize = PaperSize.LETTER,
            colorMode = ColorMode.MONOCHROME,
            duplexMode = DuplexMode.SHORT_EDGE,
            quality = PrintQuality.HIGH,
            preferredTransport = PrinterTransport.RAW_ESCPR,
            fitToPage = false,
            dpi = 600,
            mediaType = MediaType.GLOSSY_PHOTO,
            paperSource = PaperSource.REAR_FEED,
            borderless = true,
            pageRangeSpec = "1-3, 5",
            orientation = PageOrientation.LANDSCAPE,
            layoutMode = PageLayoutMode.ID_CARD_2IN1,
            rotationDegrees = 270,
            brightness = -15,
            contrast = 20,
            saturation = -10
        )

        val saved = MainActivity.saveOptionsToList(full)
        val restored = MainActivity.restoreOptionsFromList(saved)
        assertEquals(full, restored)

        val legacy12 = listOf<Any?>(
            "Legacy Job",
            2,
            "A4",
            "COLOR",
            "LONG_EDGE",
            "NORMAL",
            "",
            true,
            300,
            "PLAIN",
            "AUTO",
            false
        )
        val fromLegacy = MainActivity.restoreOptionsFromList(legacy12)
        assertEquals("Legacy Job", fromLegacy.jobName)
        assertEquals(2, fromLegacy.copies)
        assertEquals("", fromLegacy.pageRangeSpec)
        assertEquals(PageOrientation.AUTO, fromLegacy.orientation)
        assertEquals(PageLayoutMode.STANDARD, fromLegacy.layoutMode)
        assertEquals(0, fromLegacy.rotationDegrees)
        assertEquals(0, fromLegacy.brightness)
        assertEquals(0, fromLegacy.contrast)
        assertEquals(0, fromLegacy.saturation)

        val corrupted = listOf<Any?>("Bad", 1, "UNKNOWN_PAPER", "UNKNOWN_COLOR", "BAD", "BAD", "BAD", true, 300, "BAD", "BAD", false, "1-2", "BAD_ORIENT", "BAD_LAYOUT", 450, 999, -999, 10)
        val safeRestored = MainActivity.restoreOptionsFromList(corrupted)
        assertEquals(PaperSize.A4, safeRestored.paperSize)
        assertEquals(PageOrientation.AUTO, safeRestored.orientation)
        assertEquals(PageLayoutMode.STANDARD, safeRestored.layoutMode)
        assertEquals(90, safeRestored.rotationDegrees)
        assertEquals(50, safeRestored.brightness)
        assertEquals(-50, safeRestored.contrast)
    }

    @Test
    fun uiPreviewAspectRatioSignedFormatAndScanHelpersWork() {
        val portraitRatio = MainActivity.previewAspectRatio(PaperSize.A4, PageOrientation.PORTRAIT)
        val landscapeRatio = MainActivity.previewAspectRatio(PaperSize.A4, PageOrientation.LANDSCAPE)
        assertTrue("Portrait ratio should be < 1", portraitRatio < 1f)
        assertTrue("Landscape ratio should be > 1", landscapeRatio > 1f)
        assertEquals("+15", MainActivity.formatSignedInt(15))
        assertEquals("0", MainActivity.formatSignedInt(0))
        assertEquals("-20", MainActivity.formatSignedInt(-20))

        val caps = EsclCapabilities(
            makeAndModel = "Epson ET-3850",
            colorModes = listOf("RGB24", "Grayscale8"),
            resolutionsDpi = listOf(100, 300, 600, 1200),
            sources = listOf("Platen", "Feeder"),
            formatsSupported = listOf("image/jpeg"),
            maxWidth300ths = 2550,
            maxHeight300ths = 3508
        )
        assertEquals(listOf(300, 600), ScanCaptureHelpers.resolveDpiOptions(caps))
        assertEquals(listOf("RGB24", "Grayscale8"), ScanCaptureHelpers.resolveColorOptions(caps))
        assertEquals(listOf("Platen", "Feeder"), ScanCaptureHelpers.resolveSourceOptions(caps))
        assertEquals("Color", ScanCaptureHelpers.formatColorModeLabel("RGB24"))
        assertEquals("Black & White", ScanCaptureHelpers.formatColorModeLabel("Grayscale8"))
        assertEquals("Flatbed", ScanCaptureHelpers.formatSourceLabel("Platen"))
        assertEquals("Document Feeder", ScanCaptureHelpers.formatSourceLabel("Feeder"))
        assertEquals("Standard (300)", ScanCaptureHelpers.formatDpiLabel(300))

        val manual = ScanCaptureHelpers.buildManualEndpoint("192.168.1.40", "", "eSCL/", useTls = false)
        assertNotNull(manual)
        assertEquals("http://192.168.1.40:80/eSCL", manual!!.baseUrl())
        assertNull(ScanCaptureHelpers.buildManualEndpoint("bad host", "80", "/eSCL", useTls = false))
        assertNull(ScanCaptureHelpers.buildManualEndpoint("192.168.1.40", "70000", "/eSCL", useTls = false))

        val dupHttp443 = io.openprint.engine.scan.EsclScannerEndpoint(
            id = "escl:uuid:http:443",
            name = "EPSON L6170 Series",
            host = "192.168.1.33",
            port = 443,
            rootPath = "/eSCL",
            useTls = false,
            discoverySource = "mDNS"
        )
        val dupHttps443 = dupHttp443.copy(id = "escl:uuid:tls:443", rootPath = "eSCL/", useTls = true)
        val http80 = dupHttp443.copy(id = "escl:uuid:http:80", port = 80, useTls = false)
        val merged = ScanCaptureHelpers.mergeScannerEndpoints(
            discovered = listOf(dupHttp443, dupHttps443, http80),
            manual = emptyList()
        )
        assertEquals(2, merged.size)
        assertTrue(merged[0].useTls)
        assertEquals(443, merged[0].port)
        assertEquals(80, merged[1].port)
    }

    @Test
    fun printerStoreRemembersLastEquipmentAndScanSettings() {
        val fakePrefs = FakeSharedPreferences()

        // Defaults when empty
        assertNull(PrinterStore.getLastSelectedPrinterId(fakePrefs))
        assertNull(PrinterStore.getLastSelectedPrinterHost(fakePrefs))
        assertNull(PrinterStore.getLastSelectedScannerId(fakePrefs))
        assertEquals(300, PrinterStore.getLastScanDpi(fakePrefs))
        assertEquals("RGB24", PrinterStore.getLastScanColorMode(fakePrefs))
        assertEquals("Platen", PrinterStore.getLastScanSource(fakePrefs))

        // Save last printer
        PrinterStore.setLastSelectedPrinter(fakePrefs, "ipp:192.168.1.50:631", "192.168.1.50", "EPSON L6170")
        assertEquals("ipp:192.168.1.50:631", PrinterStore.getLastSelectedPrinterId(fakePrefs))
        assertEquals("192.168.1.50", PrinterStore.getLastSelectedPrinterHost(fakePrefs))
        assertEquals("EPSON L6170", PrinterStore.getLastSelectedPrinterName(fakePrefs))

        // Clear printer
        PrinterStore.setLastSelectedPrinter(fakePrefs, null, null, null)
        assertNull(PrinterStore.getLastSelectedPrinterId(fakePrefs))
        assertNull(PrinterStore.getLastSelectedPrinterHost(fakePrefs))
        assertNull(PrinterStore.getLastSelectedPrinterName(fakePrefs))

        // Save scan options
        PrinterStore.setLastSelectedScannerId(fakePrefs, "escl:uuid:scanner1")
        assertEquals("escl:uuid:scanner1", PrinterStore.getLastSelectedScannerId(fakePrefs))

        PrinterStore.setLastScanDpi(fakePrefs, 600)
        assertEquals(600, PrinterStore.getLastScanDpi(fakePrefs))
        // Out of bounds DPI ignored
        PrinterStore.setLastScanDpi(fakePrefs, 10)
        assertEquals(600, PrinterStore.getLastScanDpi(fakePrefs))

        PrinterStore.setLastScanColorMode(fakePrefs, "Grayscale8")
        assertEquals("Grayscale8", PrinterStore.getLastScanColorMode(fakePrefs))

        PrinterStore.setLastScanSource(fakePrefs, "Feeder")
        assertEquals("Feeder", PrinterStore.getLastScanSource(fakePrefs))
    }

    @Test
    fun printerStoreDefaultPrintOptionsRoundtripAndFallback() {
        val fakePrefs = FakeSharedPreferences()

        // Empty prefs return standard default options
        val initial = PrinterStore.loadDefaultPrintOptions(fakePrefs)
        assertEquals(PaperSize.A4, initial.paperSize)
        assertEquals(ColorMode.COLOR, initial.colorMode)
        assertEquals(DuplexMode.SIMPLEX, initial.duplexMode)
        assertEquals(PrintQuality.NORMAL, initial.quality)
        assertTrue(initial.fitToPage)
        assertTrue(!initial.borderless)
        assertEquals(MediaType.PLAIN, initial.mediaType)
        assertEquals(PaperSource.AUTO, initial.paperSource)
        assertEquals(1, initial.copies)

        // Save custom preferences
        val custom = PrintJobOptions(
            paperSize = PaperSize.PHOTO_4X6,
            colorMode = ColorMode.MONOCHROME,
            duplexMode = DuplexMode.LONG_EDGE,
            quality = PrintQuality.HIGH,
            fitToPage = false,
            borderless = true,
            mediaType = MediaType.GLOSSY_PHOTO,
            paperSource = PaperSource.REAR_FEED,
            orientation = PageOrientation.LANDSCAPE,
            layoutMode = PageLayoutMode.TWO_UP
        )
        PrinterStore.saveDefaultPrintOptions(fakePrefs, custom)

        val restored = PrinterStore.loadDefaultPrintOptions(fakePrefs)
        assertEquals(PaperSize.PHOTO_4X6, restored.paperSize)
        assertEquals(ColorMode.MONOCHROME, restored.colorMode)
        assertEquals(DuplexMode.LONG_EDGE, restored.duplexMode)
        assertEquals(PrintQuality.HIGH, restored.quality)
        assertTrue(!restored.fitToPage)
        assertTrue(restored.borderless)
        assertEquals(MediaType.GLOSSY_PHOTO, restored.mediaType)
        assertEquals(PaperSource.REAR_FEED, restored.paperSource)
        assertEquals(PageOrientation.LANDSCAPE, restored.orientation)
        assertEquals(PageLayoutMode.TWO_UP, restored.layoutMode)
        assertEquals(1, restored.copies) // Copies stays safe default 1

        // Corrupted / unknown enum strings safely fall back without throwing
        fakePrefs.edit()
            .putString(PrinterStore.KEY_PREF_PAPER_SIZE, "NON_EXISTENT_PAPER")
            .putString(PrinterStore.KEY_PREF_COLOR_MODE, "INFRARED")
            .putString(PrinterStore.KEY_PREF_DUPLEX_MODE, "OCTO_DUPLEX")
            .apply()

        val safeFallback = PrinterStore.loadDefaultPrintOptions(fakePrefs)
        assertEquals(PaperSize.A4, safeFallback.paperSize)
        assertEquals(ColorMode.COLOR, safeFallback.colorMode)
        assertEquals(DuplexMode.SIMPLEX, safeFallback.duplexMode)

        // Reset preferences clears stored settings back to default
        PrinterStore.setLastSelectedPrinter(fakePrefs, "ipp:192.168.1.50:631", "192.168.1.50")
        PrinterStore.setLastScanDpi(fakePrefs, 600)
        PrinterStore.resetDefaultPreferences(fakePrefs)
        assertNull(PrinterStore.getLastSelectedPrinterId(fakePrefs))
        assertNull(PrinterStore.getLastSelectedPrinterHost(fakePrefs))
        assertEquals(300, PrinterStore.getLastScanDpi(fakePrefs))
        val resetOptions = PrinterStore.loadDefaultPrintOptions(fakePrefs)
        assertEquals(PaperSize.A4, resetOptions.paperSize)
        assertEquals(ColorMode.COLOR, resetOptions.colorMode)
        assertEquals(DuplexMode.SIMPLEX, resetOptions.duplexMode)
        assertTrue(resetOptions.fitToPage)
    }

    @Test
    fun unifiedJobProgressIsMonotonicAcrossStages() {
        assertNull(MainActivity.computeUnifiedJobProgress(io.openprint.engine.model.JobState.Preparing("Connecting...")))
        val sendStart = MainActivity.computeUnifiedJobProgress(
            io.openprint.engine.model.JobState.Sending(1, 2, 0f, 0L, 100L, "IPP")
        )!!
        val sendEnd = MainActivity.computeUnifiedJobProgress(
            io.openprint.engine.model.JobState.Sending(2, 2, 1f, 100L, 100L, "IPP")
        )!!
        val procStart = MainActivity.computeUnifiedJobProgress(
            io.openprint.engine.model.JobState.PrinterProcessing(1, "Printing", progress = 0f)
        )!!
        val procEnd = MainActivity.computeUnifiedJobProgress(
            io.openprint.engine.model.JobState.PrinterProcessing(1, "Printing", progress = 1f)
        )!!
        val done = MainActivity.computeUnifiedJobProgress(io.openprint.engine.model.JobState.Completed("OK"))!!

        assertTrue(sendStart >= 0.15f)
        assertTrue(sendEnd <= procStart + 0.001f)
        assertTrue(procEnd < done)
        assertEquals(1f, done, 0.0001f)
        assertEquals(0f, MainActivity.computeUnifiedJobProgress(io.openprint.engine.model.JobState.Cancelled)!!, 0.0001f)
    }

    @Test
    fun printerStorePersistsOnboardingAndPrintHistory() {
        val fakePrefs = FakeSharedPreferences()

        assertTrue(!PrinterStore.isOnboardingCompleted(fakePrefs))
        PrinterStore.setOnboardingCompleted(fakePrefs, true)
        assertTrue(PrinterStore.isOnboardingCompleted(fakePrefs))

        assertTrue(PrinterStore.loadPrintHistory(fakePrefs).isEmpty())
        PrinterStore.recordPrintHistory(
            fakePrefs,
            PrinterStore.PrintJobHistoryEntry(
                id = 101L,
                title = "Invoice | May\n2026",
                printerName = "EPSON L6170",
                pageCount = 3,
                copies = 2,
                status = "COMPLETED",
                summary = "3p x2",
                timestampMs = 1_700_000_000_000L
            )
        )
        val loaded = PrinterStore.loadPrintHistory(fakePrefs)
        assertEquals(1, loaded.size)
        assertEquals("Invoice   May 2026", loaded[0].title)
        assertEquals(3, loaded[0].pageCount)
        assertEquals(2, loaded[0].copies)
        assertEquals("COMPLETED", loaded[0].status)

        for (i in 1L..55L) {
            PrinterStore.recordPrintHistory(
                fakePrefs,
                PrinterStore.PrintJobHistoryEntry(
                    id = 200L + i,
                    title = "Doc $i",
                    printerName = "Printer",
                    pageCount = 1,
                    copies = 1,
                    status = "COMPLETED",
                    summary = "1p",
                    timestampMs = 1_700_000_000_000L + i
                )
            )
        }
        val capped = PrinterStore.loadPrintHistory(fakePrefs)
        assertEquals(50, capped.size)
        assertEquals(255L, capped.first().id)

        PrinterStore.clearPrintHistory(fakePrefs)
        assertTrue(PrinterStore.loadPrintHistory(fakePrefs).isEmpty())
    }

    @Test
    fun executeWithPlanFallbacksPrefersUrfOverJpegWhenDuplexEnabled() {
        val caps = PrinterCapabilities(
            documentFormatsSupported = setOf("application/pdf", "image/urf", "image/jpeg"),
            duplexSupported = true,
            sidesSupported = listOf("one-sided", "two-sided-long-edge")
        )
        val duplexAttempts = mutableListOf<PrintCoordinator.WirePlan>()
        kotlinx.coroutines.runBlocking {
            PrintCoordinator.executeWithPlanFallbacks(
                initialPlan = PrintCoordinator.WirePlan.IPP_PDF,
                caps = caps,
                allowFallback = false,
                preferredTransport = null,
                preferMultiPageJob = true,
                onSwitchStatus = {}
            ) { plan ->
                duplexAttempts += plan
                if (plan == PrintCoordinator.WirePlan.IPP_PDF) throw IllegalStateException("PDF rejected")
                "ok"
            }
        }
        assertEquals(
            listOf(PrintCoordinator.WirePlan.IPP_PDF, PrintCoordinator.WirePlan.IPP_URF),
            duplexAttempts
        )

        val simplexAttempts = mutableListOf<PrintCoordinator.WirePlan>()
        kotlinx.coroutines.runBlocking {
            PrintCoordinator.executeWithPlanFallbacks(
                initialPlan = PrintCoordinator.WirePlan.IPP_PDF,
                caps = caps,
                allowFallback = false,
                preferredTransport = null,
                preferMultiPageJob = false,
                onSwitchStatus = {}
            ) { plan ->
                simplexAttempts += plan
                if (plan == PrintCoordinator.WirePlan.IPP_PDF) throw IllegalStateException("PDF rejected")
                "ok"
            }
        }
        assertEquals(
            listOf(PrintCoordinator.WirePlan.IPP_PDF, PrintCoordinator.WirePlan.IPP_JPEG),
            simplexAttempts
        )
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val data = mutableMapOf<String, Any>()

        override fun getAll(): MutableMap<String, *> = HashMap(data)
        override fun getString(key: String, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<*>)?.filterIsInstance<String>()?.toMutableSet() ?: defValues
        override fun getInt(key: String, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = FakeEditor(data)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private class FakeEditor(private val target: MutableMap<String, Any>) : SharedPreferences.Editor {
            private val staging = mutableMapOf<String, Any?>()
            private val toRemove = mutableSetOf<String>()
            private var clearAll = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply {
                if (value == null) toRemove.add(key) else staging[key] = value
            }
            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (values == null) toRemove.add(key) else staging[key] = values
            }
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { staging[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { staging[key] = value }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { staging[key] = value }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { staging[key] = value }
            override fun remove(key: String): SharedPreferences.Editor = apply { toRemove.add(key) }
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) target.clear()
                toRemove.forEach { target.remove(it) }
                staging.forEach { (k, v) -> if (v != null) target[k] = v }
            }
        }
    }
}
