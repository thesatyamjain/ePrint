package io.openprint.engine.update

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OtaUpdateManagerTest {

    @Test
    fun `isNewerVersion handles semver comparisons accurately`() {
        assertTrue(OtaUpdateManager.isNewerVersion("v0.2.0", "0.1.0"))
        assertTrue(OtaUpdateManager.isNewerVersion("1.0.0", "v0.9.9"))
        assertTrue(OtaUpdateManager.isNewerVersion("0.1.1", "0.1.0"))
        assertTrue(OtaUpdateManager.isNewerVersion("0.2.0", "0.1.9-beta"))

        assertFalse(OtaUpdateManager.isNewerVersion("v0.1.0", "0.1.0"))
        assertFalse(OtaUpdateManager.isNewerVersion("0.1.0", "0.2.0"))
        assertFalse(OtaUpdateManager.isNewerVersion("invalid", "0.1.0"))
    }

    @Test
    fun `isTrustedHttpsUrl enforces https and GitHub hosts`() {
        assertTrue(OtaUpdateManager.isTrustedHttpsUrl("https://api.github.com/repos/thesatyamjain/ePrint/releases/latest"))
        assertTrue(OtaUpdateManager.isTrustedHttpsUrl("https://github.com/thesatyamjain/ePrint/releases/download/v0.2.0/OpenPrint-v0.2.0.apk"))
        assertTrue(OtaUpdateManager.isTrustedHttpsUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))

        assertFalse(OtaUpdateManager.isTrustedHttpsUrl("http://github.com/thesatyamjain/ePrint/releases/download/v0.2.0/OpenPrint-v0.2.0.apk"))
        assertFalse(OtaUpdateManager.isTrustedHttpsUrl("https://evil.example.com/OpenPrint.apk"))
        assertFalse(OtaUpdateManager.isTrustedHttpsUrl("not-a-url"))
    }

    @Test
    fun `parseReleaseJson extracts APK asset and SHA-256 from release notes table`() {
        val fakeHash = "a".repeat(64)
        val json = """
            {
              "tag_name": "v0.2.0",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/thesatyamjain/ePrint/releases/tag/v0.2.0",
              "body": "## OpenPrint v0.2.0\n\n### What's Changed\n* Add OTA updates\n\n---\n### Binary Integrity & Checksums\n| File | Size | SHA-256 Checksum |\n|:---|:---|:---|\n| `OpenPrint-v0.2.0.apk` | 12M | `$fakeHash` |\n",
              "assets": [
                {
                  "name": "OpenPrint-v0.2.0.aab",
                  "size": 10000000,
                  "browser_download_url": "https://github.com/thesatyamjain/ePrint/releases/download/v0.2.0/OpenPrint-v0.2.0.aab"
                },
                {
                  "name": "OpenPrint-v0.2.0.apk",
                  "size": 12345678,
                  "browser_download_url": "https://github.com/thesatyamjain/ePrint/releases/download/v0.2.0/OpenPrint-v0.2.0.apk"
                }
              ]
            }
        """.trimIndent()

        val release = OtaUpdateManager.parseReleaseJson(json)
        assertNotNull(release)
        assertEquals("v0.2.0", release!!.tagName)
        assertEquals("0.2.0", release.versionName)
        assertEquals("OpenPrint-v0.2.0.apk", release.apkName)
        assertEquals(fakeHash, release.sha256)
        assertEquals(12345678L, release.sizeBytes)
        assertTrue(release.releaseNotes.contains("Add OTA updates"))
    }

    @Test
    fun `parseReleaseJson prefers asset digest field and skips drafts or prereleases`() {
        val apiHash = "b".repeat(64)
        val json = """
            {
              "tag_name": "v0.3.0",
              "draft": false,
              "prerelease": false,
              "body": "## OpenPrint v0.3.0\n\nBug fixes",
              "assets": [
                {
                  "name": "OpenPrint-v0.3.0.apk",
                  "size": 9000000,
                  "digest": "sha256:$apiHash",
                  "browser_download_url": "https://github.com/thesatyamjain/ePrint/releases/download/v0.3.0/OpenPrint-v0.3.0.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = OtaUpdateManager.parseReleaseJson(json)
        assertNotNull(parsed)
        assertEquals(apiHash, parsed!!.sha256)

        val prereleaseJson = json.replace("\"prerelease\": false", "\"prerelease\": true")
        assertNull(OtaUpdateManager.parseReleaseJson(prereleaseJson))
    }

    @Test
    fun `requireValidSha256 fails closed when sha256 is null or malformed`() {
        assertThrows(IllegalStateException::class.java) {
            OtaUpdateManager.requireValidSha256(null)
        }
        assertThrows(IllegalStateException::class.java) {
            OtaUpdateManager.requireValidSha256("")
        }
        assertThrows(IllegalStateException::class.java) {
            OtaUpdateManager.requireValidSha256("not-a-valid-sha256")
        }

        val valid = OtaUpdateManager.requireValidSha256("00".repeat(32))
        assertArrayEquals(ByteArray(32), valid)
    }

    @Test
    fun `resolveTrustedRedirect enforces trusted https hosts on every hop`() {
        val trustedRedirect = OtaUpdateManager.resolveTrustedRedirect(
            "https://github.com/thesatyamjain/ePrint/releases/download/v0.2.0/OpenPrint-v0.2.0.apk",
            "https://objects.githubusercontent.com/github-production-release-asset/123"
        )
        assertEquals(
            "https://objects.githubusercontent.com/github-production-release-asset/123",
            trustedRedirect
        )

        val relativeRedirect = OtaUpdateManager.resolveTrustedRedirect(
            "https://github.com/thesatyamjain/ePrint/releases/latest",
            "/thesatyamjain/ePrint/releases/tag/v0.2.0"
        )
        assertEquals("https://github.com/thesatyamjain/ePrint/releases/tag/v0.2.0", relativeRedirect)

        assertThrows(IllegalArgumentException::class.java) {
            OtaUpdateManager.resolveTrustedRedirect(
                "https://github.com/thesatyamjain/ePrint/releases/download/v0.2.0/OpenPrint-v0.2.0.apk",
                "https://evil.example.com/malware.apk"
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            OtaUpdateManager.resolveTrustedRedirect(
                "https://github.com/thesatyamjain/ePrint/releases/download/v0.2.0/OpenPrint-v0.2.0.apk",
                "http://objects.githubusercontent.com/downgrade.apk"
            )
        }
        assertThrows(IllegalStateException::class.java) {
            OtaUpdateManager.resolveTrustedRedirect(
                "https://github.com/thesatyamjain/ePrint/releases/latest",
                null
            )
        }
    }
}
