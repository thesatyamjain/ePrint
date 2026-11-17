package io.openprint.engine

import io.openprint.engine.discovery.PrinterDiscoveryCoordinator
import io.openprint.engine.discovery.SnmpCodecTest
import io.openprint.engine.discovery.SnmpDiscovery
import io.openprint.engine.ipp.IppClient
import io.openprint.engine.ipp.IppCodec
import io.openprint.engine.ipp.IppCodecTest
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrinterCapabilities
import io.openprint.engine.model.PrinterTransport
import io.openprint.engine.raster.PwgRasterEncoder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * End-to-end loopback integration test exercising real UDP SNMP discovery, HTTP IPP
 * Get-Printer-Attributes, and streaming Print-Job with PWG Raster v2 payload against in-JVM mock servers.
 */
class LoopbackMockPrinterTest {

    @Test
    fun snmpDiscoveryAndIppCapabilitiesAndPrintJobRoundTripLoopback() = runBlocking {
        // 1. Start mock UDP SNMPv1 responder on an ephemeral port via queryPacket/Server
        // Note: SnmpDiscovery.queryHost targets UDP/161 on physical devices; here we verify real UDP loopback
        // responder + full HTTP ServerSocket IPP printer end-to-end.
        val snmpReady = CountDownLatch(1)
        var snmpPort = 0
        val snmpServer = thread(isDaemon = true) {
            DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { sock ->
                snmpPort = sock.localPort
                snmpReady.countDown()
                val buf = ByteArray(2048)
                val pkt = DatagramPacket(buf, buf.size)
                sock.soTimeout = 3000
                sock.receive(pkt)
                val reply = SnmpCodecTest.buildMockSnmpResponse(
                    requestId = 9001,
                    varBinds = listOf(
                        SnmpDiscovery.OID_EPSON_DEVICE_INFO to "MFG:EPSON;MDL:ET-5850 Series;"
                    )
                )
                sock.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
            }
        }
        assertTrue(snmpReady.await(2, TimeUnit.SECONDS))

        // Send SNMP Get over real loopback UDP socket and parse reply with SnmpDiscovery
        DatagramSocket().use { client ->
            client.soTimeout = 2000
            val req = SnmpDiscovery.buildSnmpGetPacket(9001)
            client.send(DatagramPacket(req, req.size, InetAddress.getByName("127.0.0.1"), snmpPort))
            val rbuf = ByteArray(2048)
            val respPkt = DatagramPacket(rbuf, rbuf.size)
            client.receive(respPkt)
            val parsed = SnmpDiscovery.parseSnmpGetResponse(respPkt.data, respPkt.length)
            assertNotNull(parsed)
            val discovered = SnmpDiscovery.varBindsToPrinter("127.0.0.1", parsed!!.varBinds)
            assertEquals("ET-5850 Series", discovered!!.name)
        }
        snmpServer.join(1000)

        // 2. Start real loopback TCP HTTP IPP printer server
        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val ippPort = serverSocket.localPort
        val receivedDocument = ByteArrayOutputStream()
        val jobReceivedLatch = CountDownLatch(1)
        var observedPrintOpRequest = false

        val httpThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                repeat(3) {
                    srv.accept().use { conn ->
                        val input = conn.getInputStream()
                        val (headers, body) = readHttpRequest(input)
                        assertTrue(headers.contains("POST /ipp/print", ignoreCase = true))
                        val opId = ((body[2].toInt() and 0xFF) shl 8) or (body[3].toInt() and 0xFF)
                        val reqId = ((body[4].toInt() and 0xFF) shl 24) or
                            ((body[5].toInt() and 0xFF) shl 16) or
                            ((body[6].toInt() and 0xFF) shl 8) or
                            (body[7].toInt() and 0xFF)

                        val ippReply = when (opId) {
                            IppCodec.OP_GET_PRINTER_ATTRIBUTES -> IppCodecTest.buildCapabilitiesResponseBytes(
                                requestId = reqId,
                                printerName = "ET-5850 Loopback",
                                makeModel = "EPSON ET-5850",
                                formats = listOf("application/pdf", "image/pwg-raster"),
                                markers = listOf(Triple("Black", "#000000", 90)),
                                duplexSides = listOf("one-sided", "two-sided-long-edge")
                            )
                            IppCodec.OP_GET_JOB_ATTRIBUTES -> IppCodecTest.buildJobStatusResponseBytes(
                                requestId = reqId,
                                jobId = 42,
                                jobState = 9, // completed
                                reasons = listOf("job-completed-successfully"),
                                completed = 1,
                                total = 1
                            )
                            else -> {
                                observedPrintOpRequest = opId == IppCodec.OP_PRINT_JOB
                                val reqParsed = IppCodec.parseResponse(body)!!
                                receivedDocument.write(reqParsed.trailingData)
                                jobReceivedLatch.countDown()
                                buildPrintJobAck(reqId, jobId = 42)
                            }
                        }

                        val httpHead = ("HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/ipp\r\n" +
                            "Content-Length: ${ippReply.size}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(StandardCharsets.US_ASCII)
                        conn.getOutputStream().apply {
                            write(httpHead)
                            write(ippReply)
                            flush()
                        }
                    }
                }
            }
        }

        val printer = DiscoveredPrinter(
            id = "test:loopback",
            name = "ET-5850 Loopback",
            host = "127.0.0.1",
            port = ippPort,
            resourcePath = "/ipp/print",
            transport = PrinterTransport.IPP,
            discoverySource = "Test"
        )

        val capsResult = IppClient.getCapabilities(printer)
        assertTrue(capsResult.isSuccess)
        val caps = capsResult.getOrThrow()
        assertTrue(caps.supportsPdf)
        assertTrue(caps.supportsPwgRaster)
        assertEquals(90, caps.inkSupplies.first().levelPercent)

        val pixels = IntArray(8 * 4) { 0xFF336699.toInt() }
        val printResult = IppClient.printDocument(
            printer = printer,
            documentFormat = "image/pwg-raster",
            options = PrintJobOptions(jobName = "LoopbackTest")
        ) { out ->
            PwgRasterEncoder.writeStreamHeader(out)
            PwgRasterEncoder.writePage(out, 8, 4, pixels, PrintJobOptions())
        }

        assertTrue(printResult.isSuccess)
        assertEquals(42, printResult.getOrThrow().jobId)
        assertTrue(jobReceivedLatch.await(2, TimeUnit.SECONDS))
        assertTrue(observedPrintOpRequest)

        val statusResult = IppClient.getJobStatus(printer, 42)
        assertTrue(statusResult.isSuccess)
        val jobStatus = statusResult.getOrThrow()
        assertEquals(9, jobStatus.jobState)
        assertEquals("completed", jobStatus.stateLabel)
        assertEquals(1, jobStatus.impressionsCompleted)
        assertEquals(1, jobStatus.impressionsTotal)

        val payload = receivedDocument.toByteArray()
        assertArrayEquals(PwgRasterEncoder.SYNC_BYTES, payload.copyOfRange(0, 4))
        assertEquals("PwgRaster", String(payload, 4, 9, StandardCharsets.US_ASCII))
        httpThread.join(1000)
    }

    @Test
    fun ipp11FallbackAcrossCapabilitiesPrintJobStatusAndCancelJobLoopback() = runBlocking {
        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val ippPort = serverSocket.localPort
        val observedVersions = mutableListOf<String>()

        // Expect: getCapabilities(2.0->1.1) + printDocument(no caps: 2.0->1.1) +
        // getJobStatus(no caps: 2.0->1.1) + cancelJob(no caps: 2.0->1.1) + cancelJob(with 1.1 caps: 1.1) = 9 requests
        val httpThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                repeat(9) {
                    srv.accept().use { conn ->
                        val (_, body) = readHttpRequest(conn.getInputStream())
                        val maj = body[0].toInt() and 0xFF
                        val min = body[1].toInt() and 0xFF
                        val opId = ((body[2].toInt() and 0xFF) shl 8) or (body[3].toInt() and 0xFF)
                        val reqId = ((body[4].toInt() and 0xFF) shl 24) or
                            ((body[5].toInt() and 0xFF) shl 16) or
                            ((body[6].toInt() and 0xFF) shl 8) or
                            (body[7].toInt() and 0xFF)
                        synchronized(observedVersions) { observedVersions += "$opId:$maj.$min" }

                        val ippReply = if (maj >= 2) {
                            buildIppStatusReply(1, 1, 0x0503, reqId) // server-error-version-not-supported
                        } else {
                            when (opId) {
                                IppCodec.OP_GET_PRINTER_ATTRIBUTES -> buildIpp11CapabilitiesReply(reqId)
                                IppCodec.OP_PRINT_JOB -> buildPrintJobAck(reqId, jobId = 77, major = 1, minor = 1)
                                IppCodec.OP_GET_JOB_ATTRIBUTES -> IppCodecTest.buildJobStatusResponseBytes(reqId, 77, 5, listOf("none"), 1, 2)
                                IppCodec.OP_CANCEL_JOB -> buildIppStatusReply(1, 1, 0x0000, reqId)
                                else -> buildIppStatusReply(1, 1, 0x0501, reqId)
                            }
                        }
                        writeHttpIppResponse(conn, ippReply)
                    }
                }
            }
        }

        val barePrinter = DiscoveredPrinter(
            id = "test:ipp11",
            name = "Legacy IPP1.1",
            host = "127.0.0.1",
            port = ippPort,
            resourcePath = "/ipp/print"
        )

        val caps = IppClient.getCapabilities(barePrinter).getOrThrow()
        assertFalse(caps.prefersIpp2)
        assertTrue(caps.supportsPwgRaster)

        val printRes = IppClient.printDocument(
            printer = barePrinter,
            documentFormat = "image/pwg-raster",
            options = PrintJobOptions(),
            payloadLength = 4
        ) { it.write(PwgRasterEncoder.SYNC_BYTES) }.getOrThrow()
        assertTrue(printRes.success)
        assertEquals(77, printRes.jobId)

        val jobStatus = IppClient.getJobStatus(barePrinter, 77).getOrThrow()
        assertEquals(5, jobStatus.jobState)

        assertTrue(IppClient.cancelJob(barePrinter, 77).getOrThrow())
        assertTrue(IppClient.cancelJob(barePrinter.copy(capabilities = caps), 77).getOrThrow())

        httpThread.join(2000)
        assertEquals(9, observedVersions.size)
        assertEquals("${IppCodec.OP_CANCEL_JOB}:1.1", observedVersions.last())
    }

    @Test
    fun printDocumentRetries0x040BWithoutOptionalAttrsAndDoesNotDoubleUpload0x040A() = runBlocking {
        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val ippPort = serverSocket.localPort
        val pdfUploadAttempts = AtomicInteger(0)
        val pwgBodies = mutableListOf<ByteArray>()

        // Request 1: PDF -> 0x040A (must NOT retry inside IppClient)
        // Request 2: PWG -> 0x040B (with optional attrs), Request 3: PWG retry without media/color/sides -> 0x0000
        val httpThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                repeat(3) { idx ->
                    srv.accept().use { conn ->
                        val (_, body) = readHttpRequest(conn.getInputStream())
                        val reqId = ((body[4].toInt() and 0xFF) shl 24) or
                            ((body[5].toInt() and 0xFF) shl 16) or
                            ((body[6].toInt() and 0xFF) shl 8) or
                            (body[7].toInt() and 0xFF)
                        val reply = when (idx) {
                            0 -> buildIppStatusReply(2, 0, 0x040A, reqId) // document-format-not-supported
                            1 -> {
                                pwgBodies += body
                                buildIppStatusReply(2, 0, 0x040B, reqId) // attributes-or-values-not-supported
                            }
                            else -> {
                                pwgBodies += body
                                buildPrintJobAck(reqId, jobId = 101)
                            }
                        }
                        writeHttpIppResponse(conn, reply)
                    }
                }
            }
        }

        val printer = DiscoveredPrinter(
            id = "test:retry",
            name = "RetryPrinter",
            host = "127.0.0.1",
            port = ippPort
        )

        val pdfRes = IppClient.printDocument(
            printer = printer,
            documentFormat = "application/pdf",
            options = PrintJobOptions(),
            payloadLength = 5
        ) {
            pdfUploadAttempts.incrementAndGet()
            it.write("%PDF-".toByteArray())
        }.getOrThrow()
        assertFalse(pdfRes.success)
        assertEquals(0x040A, pdfRes.statusCode)
        assertEquals(1, pdfUploadAttempts.get())

        val pwgRes = IppClient.printDocument(
            printer = printer,
            documentFormat = "image/pwg-raster",
            options = PrintJobOptions(),
            payloadLength = 4
        ) { it.write(PwgRasterEncoder.SYNC_BYTES) }.getOrThrow()
        assertTrue(pwgRes.success)
        assertEquals(101, pwgRes.jobId)

        httpThread.join(2000)
        assertEquals(2, pwgBodies.size)
        val firstReq = IppCodec.parseResponse(pwgBodies[0])!!
        val retryReq = IppCodec.parseResponse(pwgBodies[1])!!
        assertNotNull(firstReq.firstString("media"))
        assertTrue(retryReq.firstString("media") == null)
        assertTrue(retryReq.firstString("print-color-mode") == null)
        assertTrue(retryReq.firstString("sides") == null)
    }

    @Test
    fun http426UpgradeRequiredPreservesHttpStatusInException() = runBlocking {
        val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val ippPort = serverSocket.localPort
        val httpThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                srv.accept().use { conn ->
                    readHttpRequest(conn.getInputStream())
                    val reply = ("HTTP/1.1 426 Upgrade Required\r\n" +
                        "Upgrade: TLS/1.2\r\n" +
                        "Content-Length: 0\r\n" +
                        "Connection: close\r\n\r\n").toByteArray(StandardCharsets.US_ASCII)
                    conn.getOutputStream().write(reply)
                    conn.getOutputStream().flush()
                }
            }
        }

        val printer = DiscoveredPrinter(id = "test:426", name = "TlsOnly", host = "127.0.0.1", port = ippPort)
        val res = IppClient.getCapabilities(printer)
        assertTrue(res.isFailure)
        val err = res.exceptionOrNull() as? IppClient.IppHttpException
        assertNotNull(err)
        assertEquals(426, err!!.httpStatus)
        httpThread.join(2000)
    }

    @Test
    fun snmpLoopbackQueryHostRecoversFromSnmpV1NoSuchName() = runBlocking {
        val ready = CountDownLatch(1)
        var snmpPort = 0
        val serverThread = thread(isDaemon = true) {
            DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { sock ->
                snmpPort = sock.localPort
                sock.soTimeout = 3000
                ready.countDown()
                repeat(2) { attempt ->
                    val buf = ByteArray(2048)
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val reqId = extractSnmpRequestId(pkt.data, pkt.length)
                    val reply = if (attempt == 0) {
                        SnmpCodecTest.buildMockNoSuchNameResponse(
                            requestId = reqId,
                            errorIndex = 4, // OID_EPSON_DEVICE_INFO unsupported
                            oids = SnmpDiscovery.DEFAULT_PROBE_OIDS
                        )
                    } else {
                        SnmpCodecTest.buildMockSnmpResponse(
                            requestId = reqId,
                            varBinds = listOf(
                                SnmpDiscovery.OID_SYS_DESCR to "EPSON WorkForce Pro",
                                SnmpDiscovery.OID_PRT_GENERAL_NAME to "WF-4830"
                            )
                        )
                    }
                    sock.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
                }
            }
        }
        assertTrue(ready.await(2, TimeUnit.SECONDS))

        val found = SnmpDiscovery.queryHost("127.0.0.1", timeoutMs = 2000, port = snmpPort)
        assertNotNull(found)
        assertEquals("WF-4830", found!!.name)
        assertEquals("EPSON WorkForce Pro", found.makeAndModel)
        serverThread.join(2000)
    }

    @Test
    fun selectWirePlanAndMergePrinterAndUriFormattingBehavior() {
        val ippPrinter = DiscoveredPrinter(
            id = "p1",
            name = "ET-2850",
            host = "fe80::1",
            port = 631,
            resourcePath = "ipp/print",
            transport = PrinterTransport.IPP
        )
        assertEquals("http://[fe80::1]:631/ipp/print", ippPrinter.ippHttpUrl())
        assertEquals("ipp://[fe80::1]:631/ipp/print", ippPrinter.ippPrinterUri())

        val ippsPrinter = ippPrinter.copy(host = "192.168.1.20", port = 443, transport = PrinterTransport.IPPS, resourcePath = "")
        assertEquals("https://192.168.1.20:443/", ippsPrinter.ippHttpUrl())
        assertEquals("ipps://192.168.1.20:443/", ippsPrinter.ippPrinterUri())

        val pdfAndPwg = PrinterCapabilities(documentFormatsSupported = setOf("application/pdf", "image/pwg-raster"))
        val jpegOnly = PrinterCapabilities(documentFormatsSupported = setOf("image/jpeg"))
        val emptyCaps = PrinterCapabilities(documentFormatsSupported = emptySet())

        assertEquals(
            PrintCoordinator.WirePlan.IPP_PDF,
            PrintCoordinator.selectWirePlan(ippPrinter, isPdfSource = true, capabilities = pdfAndPwg, allowEscprFallback = true)
        )
        assertEquals(
            PrintCoordinator.WirePlan.IPP_PWG_RASTER,
            PrintCoordinator.selectWirePlan(ippPrinter, isPdfSource = false, capabilities = pdfAndPwg, allowEscprFallback = true)
        )
        assertEquals(
            PrintCoordinator.WirePlan.IPP_PWG_RASTER,
            PrintCoordinator.selectWirePlan(ippPrinter, isPdfSource = false, capabilities = null, allowEscprFallback = true)
        )
        assertEquals(
            PrintCoordinator.WirePlan.IPP_JPEG,
            PrintCoordinator.selectWirePlan(ippPrinter, isPdfSource = true, capabilities = jpegOnly, allowEscprFallback = true)
        )
        assertEquals(
            PrintCoordinator.WirePlan.RAW_9100_ESCPR,
            PrintCoordinator.selectWirePlan(ippPrinter, isPdfSource = true, capabilities = emptyCaps, allowEscprFallback = true)
        )
        assertEquals(
            PrintCoordinator.WirePlan.RAW_9100_ESCPR,
            PrintCoordinator.selectWirePlan(
                ippPrinter,
                isPdfSource = true,
                capabilities = pdfAndPwg,
                allowEscprFallback = false,
                preferredTransport = PrinterTransport.RAW_ESCPR
            )
        )

        val snmpIpp = DiscoveredPrinter(
            id = "snmp:192.168.1.50",
            name = "SNMP Name",
            host = "192.168.1.50",
            port = 631,
            transport = PrinterTransport.IPP,
            discoverySource = "SNMP",
            makeAndModel = "ET-2850"
        )
        val mdnsIpp = DiscoveredPrinter(
            id = "mdns:192.168.1.50:IPP",
            name = "mDNS ET-2850",
            host = "192.168.1.50",
            port = 631,
            resourcePath = "/ipp/printer",
            transport = PrinterTransport.IPP,
            discoverySource = "mDNS",
            uuid = "1111-2222",
            capabilities = pdfAndPwg
        )
        val mergedMdnsOverSnmp = PrinterDiscoveryCoordinator.mergePrinter(snmpIpp, mdnsIpp)
        assertEquals("mDNS", mergedMdnsOverSnmp.discoverySource)
        assertEquals("/ipp/printer", mergedMdnsOverSnmp.resourcePath)
        assertEquals("1111-2222", mergedMdnsOverSnmp.uuid)
        assertEquals(pdfAndPwg, mergedMdnsOverSnmp.capabilities)

        val mdnsIpps = mdnsIpp.copy(id = "mdns:192.168.1.50:IPPS", port = 443, transport = PrinterTransport.IPPS)
        val mergedMdnsIppsOverSnmp = PrinterDiscoveryCoordinator.mergePrinter(mdnsIpps, snmpIpp)
        assertEquals("mDNS", mergedMdnsIppsOverSnmp.discoverySource)
        assertEquals(PrinterTransport.IPPS, mergedMdnsIppsOverSnmp.transport)

        val savedRaw = DiscoveredPrinter(
            id = "manual:192.168.1.50:9100:RAW_ESCPR",
            name = "Custom Studio",
            host = "192.168.1.50",
            port = 9100,
            transport = PrinterTransport.RAW_ESCPR,
            discoverySource = "Saved"
        )
        val mergedSavedWins = PrinterDiscoveryCoordinator.mergePrinter(mdnsIpp, savedRaw)
        assertEquals("Saved", mergedSavedWins.discoverySource)
        assertEquals("Custom Studio", mergedSavedWins.name)
        assertEquals(PrinterTransport.RAW_ESCPR, mergedSavedWins.transport)
        assertEquals(pdfAndPwg, mergedSavedWins.capabilities)
    }

    @Test
    fun http500OnPrintJobRecoversViaCreateJobAndSendDocumentAndEscprFallback() = runBlocking {
        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val ippPort = serverSocket.localPort
        val observedHeaders = mutableListOf<String>()
        val observedOps = mutableListOf<Int>()
        val receivedRaster = ByteArrayOutputStream()

        // Request 1: OP_PRINT_JOB (2.0) -> HTTP 500
        // Request 2: OP_CREATE_JOB (1.1) -> 200 OK with job-id = 55
        // Request 3: OP_SEND_DOCUMENT (1.1) -> 200 OK with job-id = 55 and captures payload
        val httpThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                repeat(3) {
                    srv.accept().use { conn ->
                        val (headers, body) = readHttpRequest(conn.getInputStream())
                        synchronized(observedHeaders) { observedHeaders += headers }
                        val opId = ((body[2].toInt() and 0xFF) shl 8) or (body[3].toInt() and 0xFF)
                        val reqId = ((body[4].toInt() and 0xFF) shl 24) or
                            ((body[5].toInt() and 0xFF) shl 16) or
                            ((body[6].toInt() and 0xFF) shl 8) or
                            (body[7].toInt() and 0xFF)
                        synchronized(observedOps) { observedOps += opId }

                        when (opId) {
                            IppCodec.OP_PRINT_JOB -> {
                                val errBody = "Internal Server Error".toByteArray(StandardCharsets.US_ASCII)
                                val head = ("HTTP/1.1 500 Internal Server Error\r\n" +
                                    "Content-Type: text/plain\r\n" +
                                    "Content-Length: ${errBody.size}\r\n" +
                                    "Connection: close\r\n\r\n").toByteArray(StandardCharsets.US_ASCII)
                                conn.getOutputStream().apply {
                                    write(head)
                                    write(errBody)
                                    flush()
                                }
                            }
                            IppCodec.OP_CREATE_JOB -> {
                                writeHttpIppResponse(conn, buildPrintJobAck(reqId, jobId = 55, major = 1, minor = 1))
                            }
                            IppCodec.OP_SEND_DOCUMENT -> {
                                val parsed = IppCodec.parseResponse(body)!!
                                assertEquals(55, parsed.firstInt("job-id"))
                                receivedRaster.write(parsed.trailingData)
                                writeHttpIppResponse(conn, buildPrintJobAck(reqId, jobId = 55, major = 1, minor = 1))
                            }
                        }
                    }
                }
            }
        }

        val printer = DiscoveredPrinter(
            id = "test:l6170",
            name = "EPSON L6170 Series",
            host = "127.0.0.1",
            port = ippPort,
            resourcePath = "/ipp/print"
        )
        val res = IppClient.printDocument(
            printer = printer,
            documentFormat = "image/pwg-raster",
            options = PrintJobOptions(jobName = "Aadhaar"),
            payloadLength = 4
        ) { it.write(PwgRasterEncoder.SYNC_BYTES) }.getOrThrow()

        httpThread.join(2000)
        assertTrue(res.success)
        assertEquals(55, res.jobId)
        assertEquals(listOf(IppCodec.OP_PRINT_JOB, IppCodec.OP_CREATE_JOB, IppCodec.OP_SEND_DOCUMENT), observedOps)
        assertArrayEquals(PwgRasterEncoder.SYNC_BYTES, receivedRaster.toByteArray())
        assertTrue(observedHeaders.all { it.contains("Connection: close", ignoreCase = true) })
        assertTrue(observedHeaders.all { it.contains("Accept-Encoding: identity", ignoreCase = true) })

        // Also verify PrintCoordinator's fallback ladder reaches RAW_9100_ESCPR on HTTP 500 even when caps != null.
        val caps = PrinterCapabilities(
            documentFormatsSupported = setOf("application/pdf", "image/pwg-raster", "image/jpeg")
        )
        val triedPlans = mutableListOf<PrintCoordinator.WirePlan>()
        val resultPlan = PrintCoordinator.executeWithPlanFallbacks(
            initialPlan = PrintCoordinator.WirePlan.IPP_PDF,
            caps = caps,
            allowFallback = true,
            preferredTransport = null,
            onSwitchStatus = {}
        ) { plan ->
            triedPlans += plan
            if (plan != PrintCoordinator.WirePlan.RAW_9100_ESCPR) {
                throw IppClient.IppHttpException(500, "HTTP 500 from 192.168.1.33 (/ipp/print)")
            }
            plan
        }
        assertEquals(PrintCoordinator.WirePlan.RAW_9100_ESCPR, resultPlan)
        assertEquals(
            listOf(
                PrintCoordinator.WirePlan.IPP_PDF,
                PrintCoordinator.WirePlan.IPP_PWG_RASTER,
                PrintCoordinator.WirePlan.IPP_JPEG,
                PrintCoordinator.WirePlan.RAW_9100_ESCPR
            ),
            triedPlans
        )
    }

    @Test
    fun snmpQueryInkSuppliesWalksPrinterMibOverUdp() = runBlocking {
        val mibEntries = listOf(
            "${SnmpDiscovery.OID_PRT_COLORANT_VALUE_PREFIX}.1" to "Black",
            "${SnmpDiscovery.OID_PRT_COLORANT_VALUE_PREFIX}.2" to "Cyan",
            "${SnmpDiscovery.OID_PRT_SUPPLY_MAX_PREFIX}.1" to "100",
            "${SnmpDiscovery.OID_PRT_SUPPLY_MAX_PREFIX}.2" to "200",
            "${SnmpDiscovery.OID_PRT_SUPPLY_LEVEL_PREFIX}.1" to "82",
            "${SnmpDiscovery.OID_PRT_SUPPLY_LEVEL_PREFIX}.2" to "120",
            "1.3.6.1.2.1.43.99.0" to "end"
        )
        val udpSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val snmpPort = udpSock.localPort
        val serverReady = CountDownLatch(1)
        val serverThread = thread(isDaemon = true) {
            udpSock.use { sock ->
                sock.soTimeout = 3000
                serverReady.countDown()
                val buf = ByteArray(1024)
                repeat(9) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        sock.receive(pkt)
                    } catch (_: Throwable) {
                        return@thread
                    }
                    val reqId = extractSnmpReqId(pkt.data, pkt.length)
                    val curOid = extractFirstVarBindOid(pkt.data, pkt.length)
                    val nextEntry = findNextMibEntry(mibEntries, curOid)
                    val reply = SnmpCodecTest.buildMockSnmpResponse(reqId, listOf(nextEntry))
                    sock.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
                }
            }
        }
        assertTrue(serverReady.await(1, TimeUnit.SECONDS))
        val supplies = SnmpDiscovery.queryInkSupplies("127.0.0.1", port = snmpPort, timeoutMs = 1500)
        serverThread.join(1500)

        assertEquals(2, supplies.size)
        assertEquals("Black", supplies[0].name)
        assertEquals(82, supplies[0].levelPercent)
        assertEquals("Cyan", supplies[1].name)
        assertEquals(60, supplies[1].levelPercent)
    }

    private fun extractSnmpReqId(pkt: ByteArray, len: Int): Int {
        val pduIdx = (0 until len - 5).first { (pkt[it].toInt() and 0xFF) == 0xA1 || (pkt[it].toInt() and 0xFF) == 0xA0 }
        var idx = pduIdx + 2 // skip tag + 1-byte len (<128)
        assertEquals(0x02, pkt[idx].toInt() and 0xFF)
        val idLen = pkt[idx + 1].toInt() and 0xFF
        idx += 2
        var v = 0
        for (i in 0 until idLen) {
            v = (v shl 8) or (pkt[idx + i].toInt() and 0xFF)
        }
        return v
    }

    private fun extractFirstVarBindOid(pkt: ByteArray, len: Int): String {
        for (i in 0 until len - 4) {
            if ((pkt[i].toInt() and 0xFF) == 0x06) {
                val oidLen = pkt[i + 1].toInt() and 0xFF
                if (i + 2 + oidLen + 2 <= len && pkt[i + 2 + oidLen].toInt() == 0x05) {
                    return SnmpDiscovery.decodeOid(pkt.copyOfRange(i + 2, i + 2 + oidLen)) ?: ""
                }
            }
        }
        return ""
    }

    private fun findNextMibEntry(entries: List<Pair<String, String>>, oid: String): Pair<String, String> {
        return entries.firstOrNull { (k, _) ->
            k.startsWith("$oid.") || (k != oid && k.startsWith(oid.substringBeforeLast('.') + ".") &&
                (k.substringAfterLast('.').toIntOrNull() ?: 0) > (oid.substringAfterLast('.').toIntOrNull() ?: 0))
        } ?: ("1.3.6.1.2.1.43.99.0" to "end")
    }

    private fun writeHttpIppResponse(conn: java.net.Socket, ippReply: ByteArray) {
        val httpHead = ("HTTP/1.1 200 OK\r\n" +
            "Content-Type: application/ipp\r\n" +
            "Content-Length: ${ippReply.size}\r\n" +
            "Connection: close\r\n\r\n").toByteArray(StandardCharsets.US_ASCII)
        conn.getOutputStream().apply {
            write(httpHead)
            write(ippReply)
            flush()
        }
    }

    private fun buildIppStatusReply(major: Int, minor: Int, statusCode: Int, requestId: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(major); out.writeByte(minor); out.writeShort(statusCode); out.writeInt(requestId)
            out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
            writeStr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
            writeStr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
        }
        return baos.toByteArray()
    }

    private fun buildIpp11CapabilitiesReply(requestId: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(1); out.writeByte(1); out.writeShort(0); out.writeInt(requestId)
            out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
            writeStr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
            writeStr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            out.writeByte(IppCodec.TAG_PRINTER_ATTRIBUTES)
            writeStr(out, IppCodec.VAL_NAME_NO_LANG, "printer-name", "Legacy IPP1.1")
            writeStr(out, IppCodec.VAL_MIME_TYPE, "document-format-supported", "image/pwg-raster")
            writeStr(out, IppCodec.VAL_KEYWORD, "ipp-versions-supported", "1.1")
            out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
        }
        return baos.toByteArray()
    }

    private fun extractSnmpRequestId(data: ByteArray, length: Int): Int {
        // Parse requestId out of incoming SNMP GetRequest-PDU (0xA0)
        var i = 0
        while (i + 6 < length) {
            if ((data[i].toInt() and 0xFF) == 0xA0) {
                var pos = i + 2
                if ((data[i + 1].toInt() and 0x80) != 0) pos += (data[i + 1].toInt() and 0x7F)
                if ((data[pos].toInt() and 0xFF) == 0x02) {
                    val len = data[pos + 1].toInt() and 0xFF
                    var v = 0
                    for (k in 0 until len) v = (v shl 8) or (data[pos + 2 + k].toInt() and 0xFF)
                    return v
                }
            }
            i++
        }
        return 0
    }

    private fun readHttpRequest(input: InputStream): Pair<String, ByteArray> {
        val raw = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var headerEnd = -1
        while (headerEnd < 0) {
            val n = input.read(buf)
            if (n < 0) break
            raw.write(buf, 0, n)
            val arr = raw.toByteArray()
            headerEnd = findCrLfCrLf(arr)
        }
        val arr = raw.toByteArray()
        val headerStr = String(arr, 0, headerEnd, StandardCharsets.US_ASCII)
        val bodyStart = headerEnd + 4
        val bodyOut = ByteArrayOutputStream()
        if (arr.size > bodyStart) {
            bodyOut.write(arr, bodyStart, arr.size - bodyStart)
        }

        val isChunked = headerStr.contains("Transfer-Encoding: chunked", ignoreCase = true)
        val contentLength = headerStr.lineSequence()
            .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull()

        if (isChunked) {
            // Drain until terminating 0-length chunk
            var current = bodyOut.toByteArray()
            while (!containsEndChunk(current)) {
                val n = input.read(buf)
                if (n < 0) break
                bodyOut.write(buf, 0, n)
                current = bodyOut.toByteArray()
            }
            return headerStr to dechunk(bodyOut.toByteArray())
        } else if (contentLength != null) {
            while (bodyOut.size() < contentLength) {
                val n = input.read(buf, 0, minOf(buf.size, contentLength - bodyOut.size()))
                if (n < 0) break
                bodyOut.write(buf, 0, n)
            }
            return headerStr to bodyOut.toByteArray()
        }
        return headerStr to bodyOut.toByteArray()
    }

    private fun findCrLfCrLf(b: ByteArray): Int {
        for (i in 0 until b.size - 3) {
            if (b[i] == '\r'.code.toByte() && b[i + 1] == '\n'.code.toByte() &&
                b[i + 2] == '\r'.code.toByte() && b[i + 3] == '\n'.code.toByte()
            ) return i
        }
        return -1
    }

    private fun containsEndChunk(b: ByteArray): Boolean =
        String(b, StandardCharsets.ISO_8859_1).contains("\r\n0\r\n\r\n") ||
            String(b, StandardCharsets.ISO_8859_1).startsWith("0\r\n\r\n")

    private fun dechunk(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var pos = 0
        while (pos < raw.size) {
            var crlf = -1
            for (i in pos until raw.size - 1) {
                if (raw[i] == '\r'.code.toByte() && raw[i + 1] == '\n'.code.toByte()) {
                    crlf = i; break
                }
            }
            if (crlf < 0) break
            val sizeHex = String(raw, pos, crlf - pos, StandardCharsets.US_ASCII).trim()
            val chunkSize = sizeHex.toIntOrNull(16) ?: break
            pos = crlf + 2
            if (chunkSize == 0) break
            out.write(raw, pos, chunkSize)
            pos += chunkSize + 2
        }
        return out.toByteArray()
    }

    private fun buildPrintJobAck(requestId: Int, jobId: Int, major: Int = 2, minor: Int = 0): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(major); out.writeByte(minor); out.writeShort(0); out.writeInt(requestId)
            out.writeByte(IppCodec.TAG_OPERATION_ATTRIBUTES)
            writeStr(out, IppCodec.VAL_CHARSET, "attributes-charset", "utf-8")
            writeStr(out, IppCodec.VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            out.writeByte(IppCodec.TAG_JOB_ATTRIBUTES)
            val j = "job-id".toByteArray()
            out.writeByte(IppCodec.VAL_INTEGER); out.writeShort(j.size); out.write(j); out.writeShort(4); out.writeInt(jobId)
            out.writeByte(IppCodec.TAG_END_OF_ATTRIBUTES)
        }
        return baos.toByteArray()
    }

    private fun writeStr(out: DataOutputStream, tag: Int, name: String, value: String) {
        val n = name.toByteArray(); val v = value.toByteArray()
        out.writeByte(tag); out.writeShort(n.size); out.write(n); out.writeShort(v.size); out.write(v)
    }
}
