package io.openprint.engine.raster

import io.openprint.engine.PrintCoordinator
import io.openprint.engine.ipp.IppCodec
import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.PaperSize
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrinterCapabilities
import io.openprint.engine.model.PrinterTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class LegacyAndThermalEncodersTest {

    @Test
    fun escposEncoderRejectsHeightExceeding16Bit() {
        val out = ByteArrayOutputStream()
        val threw = try {
            EscposEncoder.writeRasterImage(out, 8, 65536, IntArray(1))
            false
        } catch (_: IllegalArgumentException) {
            true
        }
        assertTrue(threw)
    }

    @Test
    fun escposEncoderEmitsInitRasterAndCut() {
        val out = ByteArrayOutputStream()
        val pixels = IntArray(16 * 4) { idx -> if (idx % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        EscposEncoder.writeInit(out)
        EscposEncoder.writeRasterImage(out, 16, 4, pixels)
        EscposEncoder.writeFeedAndCut(out, feedLines = 3)
        val bytes = out.toByteArray()

        assertEquals(0x1B.toByte(), bytes[0])
        assertEquals('@'.code.toByte(), bytes[1])
        assertEquals(0x1D.toByte(), bytes[2])
        assertEquals('v'.code.toByte(), bytes[3])
        assertEquals('0'.code.toByte(), bytes[4])
        assertEquals(0x00.toByte(), bytes[5])
        assertEquals(2.toByte(), bytes[6])
        assertEquals(0.toByte(), bytes[7])
        assertEquals(4.toByte(), bytes[8])
        assertEquals(0.toByte(), bytes[9])
        assertEquals(25, bytes.size)
    }

    @Test
    fun pcl5EncoderUsesMode2PackBitsCompression() {
        val out = ByteArrayOutputStream()
        val options = PrintJobOptions(paperSize = PaperSize.A4, copies = 1, duplexMode = io.openprint.engine.model.DuplexMode.LONG_EDGE)
        val pixels = IntArray(64 * 4) { 0xFFFFFFFF.toInt() }
        Pcl5Encoder.writeJobHeader(out, options)
        Pcl5Encoder.writePageRaster(out, 64, 4, pixels)
        Pcl5Encoder.writeJobEnd(out)

        val text = String(out.toByteArray(), StandardCharsets.US_ASCII)
        assertTrue(text.startsWith("\u001BE"))
        assertTrue(text.contains("\u001B&l26A"))
        assertTrue(text.contains("\u001B&l1S"))
        assertTrue(text.contains("\u001B*t300R"))
        assertTrue(text.contains("\u001B*r1A\u001B*b2M"))
        assertTrue(text.contains("\u001B*rB\u000C"))
        assertTrue(text.endsWith("\u001BE"))
    }

    @Test
    fun postScriptEncoderUsesAscii85AndRunLengthDecode() {
        val out = ByteArrayOutputStream()
        val options = PrintJobOptions(
            paperSize = PaperSize.LETTER,
            colorMode = ColorMode.COLOR,
            duplexMode = io.openprint.engine.model.DuplexMode.SHORT_EDGE
        )
        val pixels = IntArray(4 * 2) { 0xFFFF0000.toInt() }
        PostScriptEncoder.writeJobHeader(out, options, totalPages = 1)
        PostScriptEncoder.writePageRaster(out, 1, 4, 2, pixels, options)
        PostScriptEncoder.writeJobEnd(out)

        val text = String(out.toByteArray(), StandardCharsets.US_ASCII)
        assertTrue(text.startsWith("%!PS-Adobe-3.0\n"))
        assertTrue(text.contains("%%LanguageLevel: 2"))
        assertTrue(text.contains("/Duplex true /Tumble true"))
        assertTrue(text.contains("/ASCII85Decode filter /RunLengthDecode filter"))
        assertTrue(text.contains("colorimage"))
        assertTrue(text.contains("~>"))
        assertTrue(text.contains("showpage"))
        assertTrue(text.endsWith("%%EOF\n"))
    }

    @Test
    fun urfEncoderEmitsUnirastMagicAndPageHeader() {
        val out = ByteArrayOutputStream()
        val options = PrintJobOptions(paperSize = PaperSize.A4, dpi = 300, colorMode = ColorMode.COLOR)
        val pixels = IntArray(4 * 2) { 0xFF112233.toInt() }
        UrfEncoder.writeStreamHeader(out, pageCount = 1)
        UrfEncoder.writePage(out, 4, 2, pixels, options)
        val bytes = out.toByteArray()

        val magic = String(bytes, 0, 8, StandardCharsets.US_ASCII)
        assertEquals("UNIRAST\u0000", magic)
        // Page count big-endian = 1
        assertEquals(1, bytes[11].toInt())
        // bpp = 24, colorspace = 1 (sRGB)
        assertEquals(24, bytes[12].toInt())
        assertEquals(1, bytes[13].toInt())
    }

    @Test
    fun selectWirePlanRoutesUrfBtPclAndPostScript() {
        val bt = DiscoveredPrinter("bt:00:11:22:33:44:55", "Thermal", "00:11:22:33:44:55", 0, transport = PrinterTransport.BT_ESCPOS, bluetoothAddress = "00:11:22:33:44:55")
        val pcl = DiscoveredPrinter("manual:192.168.1.50:9100:RAW_PCL", "HP LaserJet", "192.168.1.50", 9100, transport = PrinterTransport.RAW_PCL)
        val ps = DiscoveredPrinter("manual:192.168.1.51:9100:RAW_POSTSCRIPT", "PS Laser", "192.168.1.51", 9100, transport = PrinterTransport.RAW_POSTSCRIPT)
        val usbPcl = DiscoveredPrinter("usb:03f0:1234:/dev/bus/usb/001/002", "HP USB", "usb-otg", 0, transport = PrinterTransport.USB_PCL, usbDeviceName = "/dev/bus/usb/001/002")
        val urfOnlyCaps = PrinterCapabilities(documentFormatsSupported = setOf("image/urf", "image/jpeg"))
        val airprintOnly = DiscoveredPrinter("ipp:192.168.1.60:631", "AirPrint", "192.168.1.60", 631, capabilities = urfOnlyCaps)

        assertEquals(PrintCoordinator.WirePlan.BT_ESCPOS, PrintCoordinator.selectWirePlan(bt, isPdfSource = true, capabilities = null, allowEscprFallback = false))
        assertEquals(PrintCoordinator.WirePlan.RAW_9100_PCL, PrintCoordinator.selectWirePlan(pcl, isPdfSource = true, capabilities = null, allowEscprFallback = false))
        assertEquals(PrintCoordinator.WirePlan.RAW_9100_PS, PrintCoordinator.selectWirePlan(ps, isPdfSource = true, capabilities = null, allowEscprFallback = false))
        assertEquals(PrintCoordinator.WirePlan.USB_PCL, PrintCoordinator.selectWirePlan(usbPcl, isPdfSource = true, capabilities = null, allowEscprFallback = false))
        assertEquals(PrintCoordinator.WirePlan.IPP_URF, PrintCoordinator.selectWirePlan(airprintOnly, isPdfSource = true, capabilities = urfOnlyCaps, allowEscprFallback = false))
    }

    @Test
    fun ippCodecBuildsGetJobsRequest() {
        val req = IppCodec.buildGetJobsRequest(1, "ipp://192.168.1.10:631/ipp/print")
        assertEquals(0x02.toByte(), req[0])
        assertEquals(0x00.toByte(), req[1])
        assertEquals(0x00.toByte(), req[2])
        assertEquals(0x0A.toByte(), req[3]) // OP_GET_JOBS
        val ascii = String(req, StandardCharsets.US_ASCII)
        assertTrue(ascii.contains("not-completed"))
        assertTrue(ascii.contains("job-id"))
    }
}
