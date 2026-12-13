package io.openprint.engine.scan

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class EsclScannerTest {

    private val sampleCapabilitiesXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <scan:ScannerCapabilities xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03"
            xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">
          <pwg:Version>2.63</pwg:Version>
          <pwg:MakeAndModel>EPSON ET-5850 Series</pwg:MakeAndModel>
          <scan:Platen>
            <scan:PlatenInputCaps>
              <scan:MinWidth>16</scan:MinWidth>
              <scan:MaxWidth>2550</scan:MaxWidth>
              <scan:MinHeight>16</scan:MinHeight>
              <scan:MaxHeight>3508</scan:MaxHeight>
              <scan:SettingProfiles>
                <scan:SettingProfile>
                  <scan:ColorModes>
                    <scan:ColorMode>BlackAndWhite1</scan:ColorMode>
                    <scan:ColorMode>Grayscale8</scan:ColorMode>
                    <scan:ColorMode>RGB24</scan:ColorMode>
                  </scan:ColorModes>
                  <scan:DocumentFormats>
                    <pwg:DocumentFormat>application/pdf</pwg:DocumentFormat>
                    <pwg:DocumentFormat>image/jpeg</pwg:DocumentFormat>
                  </scan:DocumentFormats>
                  <scan:SupportedResolutions>
                    <scan:DiscreteResolutions>
                      <scan:DiscreteResolution>
                        <scan:XResolution>300</scan:XResolution>
                        <scan:YResolution>300</scan:YResolution>
                      </scan:DiscreteResolution>
                      <scan:DiscreteResolution>
                        <scan:XResolution>150</scan:XResolution>
                        <scan:YResolution>150</scan:YResolution>
                      </scan:DiscreteResolution>
                      <scan:DiscreteResolution>
                        <scan:XResolution>600</scan:XResolution>
                        <scan:YResolution>600</scan:YResolution>
                      </scan:DiscreteResolution>
                    </scan:DiscreteResolutions>
                  </scan:SupportedResolutions>
                </scan:SettingProfile>
              </scan:SettingProfiles>
            </scan:PlatenInputCaps>
          </scan:Platen>
          <scan:Adf>
            <scan:AdfSimplexInputCaps>
              <scan:MaxWidth>2550</scan:MaxWidth>
              <scan:MaxHeight>4200</scan:MaxHeight>
            </scan:AdfSimplexInputCaps>
          </scan:Adf>
        </scan:ScannerCapabilities>
    """.trimIndent()

    @Test
    fun parseCapabilitiesXmlExtractsFieldsAndRejectsXxe() {
        val caps = EsclScannerClient.parseCapabilitiesXml(sampleCapabilitiesXml)
        assertEquals("EPSON ET-5850 Series", caps.makeAndModel)
        assertEquals(listOf("BlackAndWhite1", "Grayscale8", "RGB24"), caps.colorModes)
        assertEquals(listOf(150, 300, 600), caps.resolutionsDpi)
        assertEquals(listOf("Platen", "Feeder"), caps.sources)
        assertEquals(listOf("application/pdf", "image/jpeg"), caps.formatsSupported)
        assertEquals(2550, caps.maxWidth300ths)
        assertEquals(4200, caps.maxHeight300ths)

        val xxeXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <scan:ScannerCapabilities xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03">
              <pwg:MakeAndModel xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">&xxe;</pwg:MakeAndModel>
            </scan:ScannerCapabilities>
        """.trimIndent()
        val xxeResult = runCatching { EsclScannerClient.parseCapabilitiesXml(xxeXml) }
        assertTrue(xxeResult.isFailure)
    }

    @Test
    fun buildScanSettingsXmlAndEndpointUrlsFormatCorrectly() {
        val xml = EsclScannerClient.buildScanSettingsXml(
            dpi = 300,
            colorMode = "RGB24",
            source = "Platen",
            format = "image/jpeg",
            width300ths = 2480,
            height300ths = 3508
        )
        assertTrue(xml.contains("<scan:ScanSettings"))
        assertTrue(xml.contains("<pwg:Width>2480</pwg:Width>"))
        assertTrue(xml.contains("<pwg:Height>3508</pwg:Height>"))
        assertTrue(xml.contains("<pwg:InputSource>Platen</pwg:InputSource>"))
        assertTrue(xml.contains("<scan:ColorMode>RGB24</scan:ColorMode>"))
        assertTrue(xml.contains("<pwg:DocumentFormat>image/jpeg</pwg:DocumentFormat>"))
        assertTrue(xml.contains("<scan:XResolution>300</scan:XResolution>"))
        assertTrue(xml.contains("<scan:YResolution>300</scan:YResolution>"))

        val ipv6Endpoint = EsclScannerEndpoint(
            id = "escl:v6",
            name = "Lab Scanner",
            host = "fe80::1",
            port = 443,
            rootPath = "eSCL/",
            useTls = true
        )
        assertEquals("https://[fe80::1]:443/eSCL", ipv6Endpoint.baseUrl())

        val httpEndpoint = EsclScannerEndpoint(
            id = "escl:http",
            name = "Desk Scanner",
            host = "192.168.1.33",
            port = 80,
            useTls = false
        )
        assertEquals(
            "http://192.168.1.33:80/eSCL/ScanJobs/j1",
            EsclScannerClient.resolveJobUrl("http://192.168.1.33:80/eSCL/ScanJobs", "/eSCL/ScanJobs/j1", httpEndpoint)
        )
        assertThrows(IllegalArgumentException::class.java) {
            EsclScannerClient.resolveJobUrl("http://192.168.1.33:80/eSCL/ScanJobs", "https://192.168.1.33:443/eSCL/ScanJobs/j1", httpEndpoint)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EsclScannerClient.resolveJobUrl("http://192.168.1.33:80/eSCL/ScanJobs", "http://192.168.1.33:9100/eSCL/ScanJobs/j1", httpEndpoint)
        }
        assertTrue(io.openprint.engine.ipp.IppClient.isPrivateOrLocalHost("192.168.1.33"))
        assertTrue(io.openprint.engine.ipp.IppClient.isPrivateOrLocalHost("epson.local"))
        assertTrue(!io.openprint.engine.ipp.IppClient.isPrivateOrLocalHost("8.8.8.8"))
        assertTrue(!io.openprint.engine.ipp.IppClient.isPrivateOrLocalHost("example.com"))

        val epsonHttpsEndpoint = EsclScannerEndpoint(
            id = "escl:epson:443",
            name = "EPSON L6170 Series",
            host = "192.168.1.33",
            port = 443,
            rootPath = "/eSCL",
            useTls = true
        )
        val epsonLocationResolved = EsclScannerClient.resolveJobUrl(
            "https://192.168.1.33:443/eSCL/ScanJobs",
            "http://192.168.1.33/eSCL/ScanJobs/9ef25038-6b67-4cac-b6cd-93b3dc35bb60",
            epsonHttpsEndpoint
        )
        assertEquals(
            "https://192.168.1.33:443/eSCL/ScanJobs/9ef25038-6b67-4cac-b6cd-93b3dc35bb60",
            epsonLocationResolved
        )
        val fallbacks = epsonHttpsEndpoint.fallbackEndpoints()
        assertTrue(fallbacks.isNotEmpty())
        assertEquals("http://192.168.1.33:80/eSCL", fallbacks[0].baseUrl())
        assertTrue(!fallbacks[0].useTls)
        assertEquals(80, fallbacks[0].port)
    }

    @Test
    fun loopbackGetCapabilitiesAndScanPageWith503RetryRoundTrip() = runBlocking {
        val sampleJpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
            0xFF.toByte(), 0xD9.toByte()
        )
        val nextDocCalls = AtomicInteger(0)
        val observedScanSettings = AtomicBoolean(false)

        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val serverThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                // 1: GET /eSCL/ScannerCapabilities
                // 2: POST /eSCL/ScanJobs
                // 3: GET /eSCL/ScanJobs/job-42/NextDocument -> 503
                // 4: GET /eSCL/ScanJobs/job-42/NextDocument -> 200 JPEG
                repeat(4) {
                    srv.accept().use { conn ->
                        val (headers, body) = readHttpRequest(conn.getInputStream())
                        val requestLine = headers.lineSequence().firstOrNull().orEmpty()
                        val out = conn.getOutputStream()
                        when {
                            requestLine.startsWith("GET /eSCL/ScannerCapabilities ") -> {
                                val xmlBytes = sampleCapabilitiesXml.toByteArray(StandardCharsets.UTF_8)
                                writeHttpResponse(
                                    out,
                                    status = "200 OK",
                                    contentType = "text/xml; charset=utf-8",
                                    body = xmlBytes
                                )
                            }
                            requestLine.startsWith("POST /eSCL/ScanJobs ") -> {
                                val reqXml = String(body, StandardCharsets.UTF_8)
                                observedScanSettings.set(
                                    reqXml.contains("<scan:ColorMode>RGB24</scan:ColorMode>") &&
                                        reqXml.contains("<scan:XResolution>300</scan:XResolution>")
                                )
                                writeHttpResponse(
                                    out,
                                    status = "201 Created",
                                    extraHeaders = mapOf("Location" to "/eSCL/ScanJobs/job-42")
                                )
                            }
                            requestLine.startsWith("GET /eSCL/ScanJobs/job-42/NextDocument ") -> {
                                if (nextDocCalls.incrementAndGet() == 1) {
                                    writeHttpResponse(
                                        out,
                                        status = "503 Service Unavailable",
                                        extraHeaders = mapOf("Retry-After" to "0")
                                    )
                                } else {
                                    writeHttpResponse(
                                        out,
                                        status = "200 OK",
                                        contentType = "image/jpeg",
                                        body = sampleJpeg
                                    )
                                }
                            }
                            else -> writeHttpResponse(out, status = "404 Not Found")
                        }
                    }
                }
            }
        }

        val endpoint = EsclScannerEndpoint(
            id = "test:escl",
            name = "Loopback Scanner",
            host = "127.0.0.1",
            port = port,
            rootPath = "/eSCL",
            useTls = false
        )

        val capsResult = EsclScannerClient.getCapabilities(endpoint)
        assertTrue("Capabilities failed: ${capsResult.exceptionOrNull()}", capsResult.isSuccess)
        val caps = capsResult.getOrThrow()
        assertEquals("EPSON ET-5850 Series", caps.makeAndModel)
        assertTrue(300 in caps.resolutionsDpi)

        val scanResult = EsclScannerClient.scanPage(
            endpoint = endpoint,
            dpi = 300,
            colorMode = "RGB24",
            source = "Platen",
            format = "image/jpeg"
        )
        serverThread.join(2000)

        assertTrue("Scan failed: ${scanResult.exceptionOrNull()}", scanResult.isSuccess)
        assertTrue(observedScanSettings.get())
        assertEquals(2, nextDocCalls.get())
        assertArrayEquals(sampleJpeg, scanResult.getOrThrow())
    }

    @Test
    fun loopbackScanPageDeletesJobOnFailure() = runBlocking {
        val deleteCalled = AtomicBoolean(false)
        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val serverThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                repeat(3) {
                    srv.accept().use { conn ->
                        val (headers, _) = readHttpRequest(conn.getInputStream())
                        val requestLine = headers.lineSequence().firstOrNull().orEmpty()
                        val out = conn.getOutputStream()
                        when {
                            requestLine.startsWith("POST /eSCL/ScanJobs ") -> {
                                writeHttpResponse(
                                    out,
                                    status = "201 Created",
                                    extraHeaders = mapOf("Location" to "http://127.0.0.1:$port/eSCL/ScanJobs/99")
                                )
                            }
                            requestLine.startsWith("GET /eSCL/ScanJobs/99/NextDocument ") -> {
                                writeHttpResponse(out, status = "404 Not Found")
                            }
                            requestLine.startsWith("DELETE /eSCL/ScanJobs/99 ") -> {
                                deleteCalled.set(true)
                                writeHttpResponse(out, status = "200 OK")
                            }
                            else -> writeHttpResponse(out, status = "400 Bad Request")
                        }
                    }
                }
            }
        }

        val endpoint = EsclScannerEndpoint(
            id = "test:escl:fail",
            name = "Loopback Scanner",
            host = "127.0.0.1",
            port = port
        )
        val result = EsclScannerClient.scanPage(endpoint)
        serverThread.join(2000)

        assertTrue(result.isFailure)
        assertTrue("Expected DELETE cleanup on NextDocument failure", deleteCalled.get())
    }

    @Test
    fun loopbackScanJobs503WithRetryAfterProducesDescriptiveStatusMessage() = runBlocking {
        val statusXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <scan:ScannerStatus xmlns:scan="http://schemas.hp.com/imaging/escl/2011/05/03"
                xmlns:pwg="http://www.pwg.org/schemas/2010/12/sm">
              <pwg:Version>2.6</pwg:Version>
              <pwg:State>Processing</pwg:State>
              <pwg:StateReasons><pwg:StateReason>AttentionRequired</pwg:StateReason></pwg:StateReasons>
            </scan:ScannerStatus>
        """.trimIndent()
        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val serverThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                repeat(2) {
                    srv.accept().use { conn ->
                        val (headers, _) = readHttpRequest(conn.getInputStream())
                        val requestLine = headers.lineSequence().firstOrNull().orEmpty()
                        val out = conn.getOutputStream()
                        when {
                            requestLine.startsWith("POST /eSCL/ScanJobs ") -> {
                                writeHttpResponse(
                                    out,
                                    status = "503 Service Unavailable",
                                    extraHeaders = mapOf("Retry-After" to "20")
                                )
                            }
                            requestLine.startsWith("GET /eSCL/ScannerStatus ") -> {
                                writeHttpResponse(
                                    out,
                                    status = "200 OK",
                                    contentType = "text/xml; charset=utf-8",
                                    body = statusXml.toByteArray(StandardCharsets.UTF_8)
                                )
                            }
                            else -> writeHttpResponse(out, status = "404 Not Found")
                        }
                    }
                }
            }
        }

        val endpoint = EsclScannerEndpoint(
            id = "test:escl:503",
            name = "Loopback Busy Scanner",
            host = "127.0.0.1",
            port = port
        )
        val result = EsclScannerClient.scanPage(endpoint)
        serverThread.join(2000)

        assertTrue(result.isFailure)
        val msg = result.exceptionOrNull()?.message.orEmpty()
        assertTrue("Expected HTTP 503 hint, got: $msg", msg.contains("503") && msg.contains("20s") && msg.contains("Processing"))
    }

    @Test
    fun loopbackScanPagesDrainsMultiPageAdfUntil404() = runBlocking {
        val page1 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0xFF.toByte(), 0xD9.toByte())
        val page2 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x02, 0xFF.toByte(), 0xD9.toByte())
        val page3 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x03, 0xFF.toByte(), 0xD9.toByte())
        val nextDocCalls = AtomicInteger(0)
        val observedFeeder = AtomicBoolean(false)

        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val serverThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                // 1: POST /eSCL/ScanJobs
                // 2: GET NextDocument -> 200 page1
                // 3: GET NextDocument -> 503
                // 4: GET NextDocument -> 200 page2
                // 5: GET NextDocument -> 200 page3
                // 6: GET NextDocument -> 404 (ADF drained)
                repeat(6) {
                    srv.accept().use { conn ->
                        val (headers, body) = readHttpRequest(conn.getInputStream())
                        val requestLine = headers.lineSequence().firstOrNull().orEmpty()
                        val out = conn.getOutputStream()
                        when {
                            requestLine.startsWith("POST /eSCL/ScanJobs ") -> {
                                val reqXml = String(body, StandardCharsets.UTF_8)
                                observedFeeder.set(reqXml.contains("<pwg:InputSource>Feeder</pwg:InputSource>"))
                                writeHttpResponse(
                                    out,
                                    status = "201 Created",
                                    extraHeaders = mapOf("Location" to "/eSCL/ScanJobs/adf-7")
                                )
                            }
                            requestLine.startsWith("GET /eSCL/ScanJobs/adf-7/NextDocument ") -> {
                                when (nextDocCalls.incrementAndGet()) {
                                    1 -> writeHttpResponse(out, "200 OK", "image/jpeg", body = page1)
                                    2 -> writeHttpResponse(out, "503 Service Unavailable", extraHeaders = mapOf("Retry-After" to "0"))
                                    3 -> writeHttpResponse(out, "200 OK", "image/jpeg", body = page2)
                                    4 -> writeHttpResponse(out, "200 OK", "image/jpeg", body = page3)
                                    else -> writeHttpResponse(out, "404 Not Found")
                                }
                            }
                            else -> writeHttpResponse(out, status = "400 Bad Request")
                        }
                    }
                }
            }
        }

        val endpoint = EsclScannerEndpoint(
            id = "test:escl:adf",
            name = "Loopback ADF Scanner",
            host = "127.0.0.1",
            port = port
        )
        val result = EsclScannerClient.scanPages(endpoint = endpoint, source = "Feeder")
        serverThread.join(3000)

        assertTrue("ADF scanPages failed: ${result.exceptionOrNull()}", result.isSuccess)
        assertTrue(observedFeeder.get())
        val pages = result.getOrThrow()
        assertEquals(3, pages.size)
        assertArrayEquals(page1, pages[0])
        assertArrayEquals(page2, pages[1])
        assertArrayEquals(page3, pages[2])
    }

    @Test
    fun loopbackScanPagesAdfEmptyFeeder404FailsAndDeletesJob() = runBlocking {
        val deleteCalled = AtomicBoolean(false)
        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val serverThread = thread(isDaemon = true) {
            serverSocket.use { srv ->
                repeat(3) {
                    srv.accept().use { conn ->
                        val (headers, _) = readHttpRequest(conn.getInputStream())
                        val requestLine = headers.lineSequence().firstOrNull().orEmpty()
                        val out = conn.getOutputStream()
                        when {
                            requestLine.startsWith("POST /eSCL/ScanJobs ") -> {
                                writeHttpResponse(
                                    out,
                                    status = "201 Created",
                                    extraHeaders = mapOf("Location" to "/eSCL/ScanJobs/adf-empty")
                                )
                            }
                            requestLine.startsWith("GET /eSCL/ScanJobs/adf-empty/NextDocument ") -> {
                                writeHttpResponse(out, status = "404 Not Found")
                            }
                            requestLine.startsWith("DELETE /eSCL/ScanJobs/adf-empty ") -> {
                                deleteCalled.set(true)
                                writeHttpResponse(out, status = "200 OK")
                            }
                            else -> writeHttpResponse(out, status = "400 Bad Request")
                        }
                    }
                }
            }
        }

        val endpoint = EsclScannerEndpoint(
            id = "test:escl:adf-empty",
            name = "Loopback Empty ADF",
            host = "127.0.0.1",
            port = port
        )
        val result = EsclScannerClient.scanPages(endpoint = endpoint, source = "ADF")
        serverThread.join(2000)

        assertTrue(result.isFailure)
        assertTrue("Expected DELETE cleanup when ADF yields 0 pages", deleteCalled.get())
    }

    private fun writeHttpResponse(
        out: java.io.OutputStream,
        status: String,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        body: ByteArray = ByteArray(0)
    ) {
        val head = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            if (contentType != null) append("Content-Type: ").append(contentType).append("\r\n")
            for ((k, v) in extraHeaders) {
                append(k).append(": ").append(v).append("\r\n")
            }
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        out.write(head)
        if (body.isNotEmpty()) out.write(body)
        out.flush()
    }

    private fun readHttpRequest(input: InputStream): Pair<String, ByteArray> {
        val raw = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var headerEnd = -1
        while (headerEnd < 0) {
            val n = input.read(buf)
            if (n < 0) break
            raw.write(buf, 0, n)
            headerEnd = findCrLfCrLf(raw.toByteArray())
        }
        val arr = raw.toByteArray()
        if (headerEnd < 0) return String(arr, StandardCharsets.US_ASCII) to ByteArray(0)
        val headerStr = String(arr, 0, headerEnd, StandardCharsets.US_ASCII)
        val bodyStart = headerEnd + 4
        val bodyOut = ByteArrayOutputStream()
        if (arr.size > bodyStart) {
            bodyOut.write(arr, bodyStart, arr.size - bodyStart)
        }
        val contentLength = headerStr.lineSequence()
            .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull()
        if (contentLength != null) {
            while (bodyOut.size() < contentLength) {
                val n = input.read(buf, 0, minOf(buf.size, contentLength - bodyOut.size()))
                if (n < 0) break
                bodyOut.write(buf, 0, n)
            }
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
}
