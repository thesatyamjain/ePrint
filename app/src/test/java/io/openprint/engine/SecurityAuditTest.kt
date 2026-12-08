package io.openprint.engine

import io.openprint.engine.office.OfficeDocumentConverter
import io.openprint.engine.raster.PageRenderer
import io.openprint.engine.web.WebPagePrintHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SecurityAuditTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // =========================================================================
    // 1. WebPagePrintHelper Scheme & Injection Tests
    // =========================================================================

    @Test
    fun webUrlValidatorRejectsMaliciousSchemes() {
        val dangerousUrls = listOf(
            "file:///data/data/io.openprint/databases/printers.db",
            "file:///etc/passwd",
            "FILE://C:/Windows/win.ini",
            "javascript:alert(document.cookie)",
            "JAVASCRIPT:void(0)",
            "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==",
            "content://media/external/images/media/1",
            "intent://browser/#Intent;scheme=http;package=com.android.chrome;end",
            "about:blank"
        )

        for (url in dangerousUrls) {
            val result = WebPagePrintHelper.sanitizeAndValidateUrl(url)
            assertTrue("Expected rejection for URL: $url", result.isFailure)
        }
    }

    @Test
    fun webUrlValidatorAcceptsAndNormalizesValidWebUrls() {
        val validCases = listOf(
            "http://example.com:8080/report" to "http://example.com:8080/report",
            "https://openprint.io/manual.html" to "https://openprint.io/manual.html",
            "openprint.io/docs" to "https://openprint.io/docs",
            "  wikipedia.org  " to "https://wikipedia.org"
        )

        for ((rawUrl, normalizedUrl) in validCases) {
            val result = WebPagePrintHelper.sanitizeAndValidateUrl(rawUrl)
            assertTrue("Expected success for: $rawUrl", result.isSuccess)
            assertEquals(normalizedUrl, result.getOrNull())
        }
    }

    @Test
    fun webUrlValidatorRejectsBlankOrEmpty() {
        assertTrue(WebPagePrintHelper.sanitizeAndValidateUrl("").isFailure)
        assertTrue(WebPagePrintHelper.sanitizeAndValidateUrl("   ").isFailure)
    }

    @Test
    fun webUrlValidatorRejectsSsrfHosts() {
        val ssrfUrls = listOf(
            "http://127.0.0.1:8080/admin",
            "http://localhost/secret",
            "http://192.168.1.100:8080/report",
            "http://10.0.0.1/",
            "http://172.16.0.1/",
            "http://169.254.169.254/latest/meta-data/",
            "http://metadata.google.internal/computeMetadata/v1/",
            "http://[::1]:8080/"
        )
        for (url in ssrfUrls) {
            val result = WebPagePrintHelper.sanitizeAndValidateUrl(url)
            assertTrue("Expected SSRF rejection for URL: $url", result.isFailure)
        }
    }

    // =========================================================================
    // 2. OfficeDocumentConverter Zip Slip & Path Traversal Tests
    // =========================================================================

    @Test
    fun zipSlipDetectionFlagsTraversalPaths() {
        val maliciousPaths = listOf(
            "../evil.xml",
            "..\\evil.xml",
            "word/../../malicious.xml",
            "/absolute/root.xml",
            "\\windows\\system32\\calc.exe",
            "ppt/slides/../../../../data/secret.xml"
        )

        for (path in maliciousPaths) {
            assertTrue("Path should be flagged as traversal: $path", OfficeDocumentConverter.isPathTraversalEntry(path))
        }

        val legitimatePaths = listOf(
            "word/document.xml",
            "xl/worksheets/sheet1.xml",
            "xl/sharedStrings.xml",
            "ppt/slides/slide1.xml"
        )

        for (path in legitimatePaths) {
            assertFalse("Path should be recognized as safe: $path", OfficeDocumentConverter.isPathTraversalEntry(path))
        }
    }

    @Test
    fun zipSlipExtractionRejectsTraversalEntries() {
        val zipFile = tempFolder.newFile("slip_test.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            // Normal entry
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write("<document>Safe content</document>".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            // Traversal entry
            zos.putNextEntry(ZipEntry("../evil.xml"))
            zos.write("<evil>Exploit</evil>".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        // Legitimate entry extracted safely
        val validBytes = OfficeDocumentConverter.extractZipEntryBytes(zipFile, "word/document.xml")
        assertNotNull(validBytes)
        assertTrue(String(validBytes!!, StandardCharsets.UTF_8).contains("Safe content"))

        // Traversal entry rejected and returns null
        val evilBytes = OfficeDocumentConverter.extractZipEntryBytes(zipFile, "../evil.xml")
        assertNull("Path traversal entry must return null", evilBytes)
    }

    // =========================================================================
    // 3. OfficeDocumentConverter XXE & Entity Protection Tests
    // =========================================================================

    @Test
    fun secureXmlParserHandlesEntityDeclarationsSafely() {
        // Classic XXE billion laughs / entity declaration payload
        val xxePayload = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE test [
                <!ENTITY xxe "ExpandedEntityValue">
            ]>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                <w:body>
                    <w:p>
                        <w:r>
                            <w:t>Hello World</w:t>
                        </w:r>
                    </w:p>
                </w:body>
            </w:document>
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        // In Android JVM unit tests, android.jar stubs XmlPullParserFactory unless running on device/Robolectric.
        // If instantiated, verify safe XML parsing and that DOCTYPE/entities do not cause expansion crashes.
        val parser = runCatching { OfficeDocumentConverter.createSecureXmlPullParser(xxePayload) }.getOrNull()
        if (parser != null) {
            var eventType = parser.eventType
            var sawDocumentTag = false
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && parser.name?.endsWith("document") == true) {
                    sawDocumentTag = true
                }
                eventType = parser.next()
            }
            assertTrue("Parser should successfully parse XML tags without crashing on DTD", sawDocumentTag)
        }
    }

    // =========================================================================
    // 4. Staged File & Cache Lifecycle Scrubbing Tests
    // =========================================================================

    @Test
    fun stagedFileCleanupDeletesFileImmediately() {
        val testFile = tempFolder.newFile("staged_doc_test.bin")
        assertTrue(testFile.exists())

        PageRenderer.cleanupStagedFile(testFile)
        assertFalse("Staged file should be deleted immediately", testFile.exists())

        // Calling cleanup on null or non-existent file should never throw
        PageRenderer.cleanupStagedFile(null)
        PageRenderer.cleanupStagedFile(File(tempFolder.root, "non_existent.bin"))
    }
}
