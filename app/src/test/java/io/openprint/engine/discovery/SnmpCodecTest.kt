package io.openprint.engine.discovery

import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.PrinterTransport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class SnmpCodecTest {

    @Test
    fun oidRoundTripIncludesMultiByteEpsonArc() {
        val encoded = SnmpDiscovery.encodeOid(SnmpDiscovery.OID_EPSON_DEVICE_INFO)
        // 1.3 -> 0x2b, .6 -> 0x06, .1, .4, .1, .1248 (0x89 0x60), ...
        assertEquals(0x2B, encoded[0].toInt() and 0xFF)
        assertEquals(SnmpDiscovery.OID_EPSON_DEVICE_INFO, SnmpDiscovery.decodeOid(encoded))
    }

    @Test
    fun buildAndParseGetResponseRoundTrip() {
        val requestPacket = SnmpDiscovery.buildSnmpGetPacket(
            requestId = 0x123456,
            community = "public",
            oids = listOf(SnmpDiscovery.OID_SYS_DESCR, SnmpDiscovery.OID_EPSON_DEVICE_INFO)
        )
        assertEquals(0x30, requestPacket[0].toInt() and 0xFF)

        val responseBytes = buildMockSnmpResponse(
            requestId = 0x123456,
            varBinds = listOf(
                SnmpDiscovery.OID_SYS_DESCR to "EPSON Built-in Print Server",
                SnmpDiscovery.OID_EPSON_DEVICE_INFO to "MFG:EPSON;CMD:ESCPR1,ESCPR7;MDL:ET-2850 Series;"
            )
        )

        val parsed = SnmpDiscovery.parseSnmpGetResponse(responseBytes)
        assertNotNull(parsed)
        assertEquals(0x123456, parsed!!.requestId)
        assertEquals(0, parsed.errorStatus)
        assertEquals(2, parsed.varBinds.size)

        val printer = SnmpDiscovery.varBindsToPrinter("192.168.1.44", parsed.varBinds)
        assertNotNull(printer)
        assertEquals("ET-2850 Series", printer!!.name)
        assertEquals("ET-2850 Series", printer.makeAndModel)
        assertEquals("192.168.1.44", printer.host)
    }

    @Test
    fun malformedPacketReturnsNullSafely() {
        assertNull(SnmpDiscovery.parseSnmpGetResponse(byteArrayOf(0x30, 0x7F, 0x01)))
        assertNull(SnmpDiscovery.parseSnmpGetResponse(ByteArray(0)))
        assertArrayEquals(byteArrayOf(0x2B, 0x06), SnmpDiscovery.encodeOid("1.3.6"))
    }

    @Test
    fun parseEpsonModelTagFallsBackToDesAndTrimsCleanly() {
        assertEquals(
            "ET-4850 Series",
            SnmpDiscovery.parseEpsonModelTag("MFG:EPSON;CMD:ESCPR1;MDL:ET-4850 Series;CLS:PRINTER;")
        )
        assertEquals(
            "EPSON WorkForce Pro",
            SnmpDiscovery.parseEpsonModelTag("MFG:EPSON;DES:EPSON WorkForce Pro;")
        )
        assertEquals("Generic Printer", SnmpDiscovery.parseEpsonModelTag("Generic Printer\nExtra"))
    }

    @Test
    fun snmpV2cPacketUsesVersion1AndIgnoresNoSuchObjectVarBinds() {
        val reqV2 = SnmpDiscovery.buildSnmpGetPacket(requestId = 77, version = 1)
        val reqParsedHeader = reqV2.copyOfRange(0, 8)
        // SEQUENCE -> INTEGER 0x02 0x01 0x01 (SNMPv2c version = 1)
        assertEquals(0x02, reqParsedHeader[2].toInt() and 0xFF)
        assertEquals(0x01, reqParsedHeader[3].toInt() and 0xFF)
        assertEquals(0x01, reqParsedHeader[4].toInt() and 0xFF)

        val vbList = ByteArrayOutputStream().apply {
            write(tlv(0x30, tlv(0x06, SnmpDiscovery.encodeOid(SnmpDiscovery.OID_SYS_DESCR)) + tlv(0x04, "EPSON Built-in".toByteArray())))
            write(tlv(0x30, tlv(0x06, SnmpDiscovery.encodeOid(SnmpDiscovery.OID_PRT_GENERAL_NAME)) + byteArrayOf(0x80.toByte(), 0x00))) // noSuchObject
            write(tlv(0x30, tlv(0x06, SnmpDiscovery.encodeOid(SnmpDiscovery.OID_EPSON_DEVICE_INFO)) + byteArrayOf(0x81.toByte(), 0x00))) // noSuchInstance
        }.toByteArray()
        val resp = wrapResponse(version = 1, requestId = 77, errorStatus = 0, errorIndex = 0, vbList = vbList)

        val parsed = SnmpDiscovery.parseSnmpGetResponse(resp)!!
        assertEquals(1, parsed.varBinds.size)
        assertEquals(SnmpDiscovery.OID_SYS_DESCR, parsed.varBinds[0].oid)
        val printer = SnmpDiscovery.varBindsToPrinter("192.168.1.88", parsed.varBinds)
        assertNotNull(printer)
        assertEquals("EPSON Built-in", printer!!.makeAndModel)
    }

    @Test
    fun decodesSignedIntegersOidValuesTimeTicksAndRootArc2() {
        val oid = "2.16.840.1.113883"
        assertEquals(oid, SnmpDiscovery.decodeOid(SnmpDiscovery.encodeOid(oid)))
        assertEquals("2.47.1", SnmpDiscovery.decodeOid(SnmpDiscovery.encodeOid("2.47.1")))

        val vbList = ByteArrayOutputStream().apply {
            // Negative integer (-1 = 0xFF)
            write(tlv(0x30, tlv(0x06, SnmpDiscovery.encodeOid("1.3.6.1.2.1.1.0")) + tlv(0x02, byteArrayOf(0xFF.toByte()))))
            // TimeTicks (0x43): 0x0100 = 256
            write(tlv(0x30, tlv(0x06, SnmpDiscovery.encodeOid("1.3.6.1.2.1.1.3.0")) + tlv(0x43, byteArrayOf(0x01, 0x00))))
            // OBJECT IDENTIFIER value (0x06)
            write(tlv(0x30, tlv(0x06, SnmpDiscovery.encodeOid("1.3.6.1.2.1.1.2.0")) + tlv(0x06, SnmpDiscovery.encodeOid("1.3.6.1.4.1.1248"))))
        }.toByteArray()
        val parsed = SnmpDiscovery.parseSnmpGetResponse(wrapResponse(0, 12, 0, 0, vbList))!!
        assertEquals("-1", parsed.varBinds[0].value)
        assertEquals("256", parsed.varBinds[1].value)
        assertEquals("1.3.6.1.4.1.1248", parsed.varBinds[2].value)
    }

    @Test
    fun capturesErrorStatusAndErrorIndexOnNoSuchName() {
        val resp = buildMockNoSuchNameResponse(
            requestId = 55,
            errorIndex = 4,
            oids = SnmpDiscovery.DEFAULT_PROBE_OIDS
        )
        val parsed = SnmpDiscovery.parseSnmpGetResponse(resp)!!
        assertEquals(2, parsed.errorStatus)
        assertEquals(4, parsed.errorIndex)
        assertEquals(0, parsed.varBinds.size)
    }

    @Test
    fun buildsGetNextPacketAndComputesInkPercentagesFromMibTables() {
        val nextPkt = SnmpDiscovery.buildSnmpGetNextPacket(
            requestId = 99,
            oids = listOf(SnmpDiscovery.OID_PRT_COLORANT_VALUE_PREFIX)
        )
        assertTrue(nextPkt.any { (it.toInt() and 0xFF) == 0xA1 })

        val supplies = SnmpDiscovery.parseInkSuppliesFromMib(
            names = mapOf(1 to "Black", 2 to "Cyan", 3 to "Magenta", 4 to "Yellow"),
            maxCapacities = mapOf(1 to 100, 2 to 200, 3 to 100, 4 to 100),
            levels = mapOf(1 to 75, 2 to 100, 3 to -3, 4 to 15)
        )
        assertEquals(4, supplies.size)
        assertEquals(75, supplies[0].levelPercent)
        assertEquals(0xFF1F1D1BL, supplies[0].colorHex)
        assertEquals(50, supplies[1].levelPercent)
        assertEquals(0xFF0096C7L, supplies[1].colorHex)
        assertEquals(50, supplies[2].levelPercent) // RFC 3805 -3 someRemaining -> 50%
        assertEquals(15, supplies[3].levelPercent)
        assertEquals(0xFFEAB308L, supplies[3].colorHex)
    }

    @Test
    fun parseDiagnosticsExtractsPageCountSerialAndSortedAlerts() {
        val varBinds = listOf(
            SnmpDiscovery.SnmpVarBind(SnmpDiscovery.OID_PRT_LIFE_COUNT, "4281"),
            SnmpDiscovery.SnmpVarBind(SnmpDiscovery.OID_PRT_SERIAL_NUMBER, " X8K2049182 \u0000")
        )
        val alerts = mapOf(
            3 to "Low Cyan Ink",
            1 to "Paper jam in rear tray",
            2 to "  ",
            4 to "Low Cyan Ink"
        )

        val diag = SnmpDiscovery.parseDiagnostics(varBinds, alerts)
        assertEquals(4281, diag.totalPageCount)
        assertEquals("X8K2049182", diag.serialNumber)
        assertEquals(listOf("Paper jam in rear tray", "Low Cyan Ink"), diag.alertMessages)

        val emptyDiag = SnmpDiscovery.parseDiagnostics(
            varBinds = listOf(
                SnmpDiscovery.SnmpVarBind(SnmpDiscovery.OID_PRT_LIFE_COUNT, "-1"),
                SnmpDiscovery.SnmpVarBind(SnmpDiscovery.OID_PRT_SERIAL_NUMBER, "   ")
            ),
            alerts = emptyMap()
        )
        assertNull(emptyDiag.totalPageCount)
        assertNull(emptyDiag.serialNumber)
        assertTrue(emptyDiag.alertMessages.isEmpty())
    }

    @Test
    fun parseWifiQrPayloadHandlesEscapesWpaNopassAndInvalid() {
        val wpa = PrinterDiagnostics.parseWifiQrPayload(
            "WIFI:T:WPA;S:DIRECT-XX-EPSON;P:12345678;H:false;;"
        )
        assertNotNull(wpa)
        assertEquals("DIRECT-XX-EPSON", wpa!!.ssid)
        assertEquals("12345678", wpa.password)
        assertEquals("WPA", wpa.authType)
        assertFalse(wpa.hidden)

        val escaped = PrinterDiagnostics.parseWifiQrPayload(
            "WIFI:T:WPA;S:DIRECT\\:Epson\\;Lab;P:pass\\\\word\\:1\\;2;H:true;;"
        )
        assertNotNull(escaped)
        assertEquals("DIRECT:Epson;Lab", escaped!!.ssid)
        assertEquals("pass\\word:1;2", escaped.password)
        assertEquals("WPA", escaped.authType)
        assertTrue(escaped.hidden)

        val nopass = PrinterDiagnostics.parseWifiQrPayload("WIFI:T:nopass;S:GuestPrinter;P:;;")
        assertNotNull(nopass)
        assertEquals("GuestPrinter", nopass!!.ssid)
        assertEquals("", nopass.password)
        assertEquals("nopass", nopass.authType)
        assertFalse(nopass.hidden)

        val implicitOpen = PrinterDiagnostics.parseWifiQrPayload("WIFI:S:OpenPrinter;;")
        assertNotNull(implicitOpen)
        assertEquals("OpenPrinter", implicitOpen!!.ssid)
        assertEquals("nopass", implicitOpen.authType)

        assertNull(PrinterDiagnostics.parseWifiQrPayload(""))
        assertNull(PrinterDiagnostics.parseWifiQrPayload("https://epson.com"))
        assertNull(PrinterDiagnostics.parseWifiQrPayload("WIFI:;;"))
        assertNull(PrinterDiagnostics.parseWifiQrPayload("WIFI:T:WPA;P:12345678;;"))
        assertNull(PrinterDiagnostics.parseWifiQrPayload("WIFI:T:WPA;S:   ;P:12345678;;"))
    }

    @Test
    fun webConfigUrlFormatsIpv4Ipv6IppsAndRejectsUsbOrBlank() {
        val ipv4 = DiscoveredPrinter(
            id = "p1",
            name = "ET-2850",
            host = "192.168.1.44",
            port = 631,
            transport = PrinterTransport.IPP
        )
        assertEquals("http://192.168.1.44", PrinterDiagnostics.webConfigUrl(ipv4))

        val ipv6 = ipv4.copy(host = "fe80::1a2b")
        assertEquals("http://[fe80::1a2b]", PrinterDiagnostics.webConfigUrl(ipv6))

        val ipv6Bracketed = ipv4.copy(host = "[2001:db8::1]")
        assertEquals("http://[2001:db8::1]", PrinterDiagnostics.webConfigUrl(ipv6Bracketed))

        val ipps = ipv4.copy(port = 443, transport = PrinterTransport.IPPS)
        assertEquals("https://192.168.1.44", PrinterDiagnostics.webConfigUrl(ipps))

        val ipv6Ipps = ipps.copy(host = "fe80::1a2b")
        assertEquals("https://[fe80::1a2b]", PrinterDiagnostics.webConfigUrl(ipv6Ipps))

        val usb = ipv4.copy(transport = PrinterTransport.USB_ESCPR, usbDeviceName = "/dev/bus/usb/001/002")
        assertNull(PrinterDiagnostics.webConfigUrl(usb))

        val blank = ipv4.copy(host = "   ")
        assertNull(PrinterDiagnostics.webConfigUrl(blank))
    }

    companion object {
        fun buildMockSnmpResponse(requestId: Int, varBinds: List<Pair<String, String>>): ByteArray {
            val vbList = ByteArrayOutputStream()
            for ((oid, value) in varBinds) {
                val oidTlv = tlv(0x06, SnmpDiscovery.encodeOid(oid))
                val valTlv = tlv(0x04, value.toByteArray(StandardCharsets.UTF_8))
                vbList.write(tlv(0x30, oidTlv + valTlv))
            }
            return wrapResponse(version = 0, requestId = requestId, errorStatus = 0, errorIndex = 0, vbList = vbList.toByteArray())
        }

        fun buildMockNoSuchNameResponse(requestId: Int, errorIndex: Int, oids: List<String>): ByteArray {
            val vbList = ByteArrayOutputStream()
            for (oid in oids) {
                vbList.write(tlv(0x30, tlv(0x06, SnmpDiscovery.encodeOid(oid)) + byteArrayOf(0x05, 0x00)))
            }
            return wrapResponse(version = 0, requestId = requestId, errorStatus = 2, errorIndex = errorIndex, vbList = vbList.toByteArray())
        }

        private fun wrapResponse(
            version: Int,
            requestId: Int,
            errorStatus: Int,
            errorIndex: Int,
            vbList: ByteArray
        ): ByteArray {
            val pdu = ByteArrayOutputStream().apply {
                write(tlv(0x02, byteArrayOf((requestId ushr 24).toByte(), (requestId ushr 16).toByte(), (requestId ushr 8).toByte(), requestId.toByte())))
                write(tlv(0x02, byteArrayOf(errorStatus.toByte())))
                write(tlv(0x02, byteArrayOf(errorIndex.toByte())))
                write(tlv(0x30, vbList))
            }.toByteArray()
            val msg = ByteArrayOutputStream().apply {
                write(tlv(0x02, byteArrayOf(version.toByte())))
                write(tlv(0x04, "public".toByteArray(StandardCharsets.US_ASCII)))
                write(tlv(0xA2, pdu))
            }.toByteArray()
            return tlv(0x30, msg)
        }

        private fun tlv(tag: Int, value: ByteArray): ByteArray {
            val len = value.size
            val hdr = if (len < 128) byteArrayOf(tag.toByte(), len.toByte())
            else byteArrayOf(tag.toByte(), 0x81.toByte(), len.toByte())
            return hdr + value
        }
    }
}
