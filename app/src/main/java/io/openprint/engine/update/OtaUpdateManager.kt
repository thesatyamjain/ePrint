package io.openprint.engine.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import io.openprint.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Industry-standard GitHub Releases OTA updater with SemVer comparison,
 * HTTPS-only downloads, SHA-256 verification, and APK signing-certificate checks.
 */
object OtaUpdateManager {

    private const val RELEASES_API_URL = "https://api.github.com/repos/thesatyamjain/ePrint/releases/latest"
    private const val PREFS_NAME = "openprint_ota_prefs"
    private const val KEY_AUTO_CHECK = "auto_check_enabled"
    private const val KEY_LAST_CHECK_MS = "last_check_ms"
    private const val KEY_SKIPPED_TAG = "skipped_tag"

    private const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_JSON_BYTES = 1024 * 1024
    private const val MAX_APK_BYTES = 150L * 1024L * 1024L
    private const val MAX_REDIRECTS = 5
    private const val OTA_DIR_NAME = "ota_updates"

    data class OtaRelease(
        val tagName: String,
        val versionName: String,
        val apkName: String,
        val downloadUrl: String,
        val sizeBytes: Long,
        val sha256: String?,
        val releaseNotes: String,
        val htmlUrl: String
    )

    sealed interface OtaCheckResult {
        data class UpdateAvailable(val release: OtaRelease) : OtaCheckResult
        data class UpToDate(val currentVersion: String, val latestTag: String) : OtaCheckResult
    }

    fun isAutoCheckEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_CHECK, true)

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_CHECK, enabled)
            .apply()
    }

    fun getSkippedTag(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SKIPPED_TAG, null)

    fun setSkippedTag(context: Context, tag: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SKIPPED_TAG, tag)
            .apply()
    }

    fun shouldRunAutoCheck(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isAutoCheckEnabled(context)) return false
        val last = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CHECK_MS, 0L)
        return nowMs - last >= AUTO_CHECK_INTERVAL_MS
    }

    fun markCheckedNow(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_CHECK_MS, nowMs)
            .apply()
    }

    fun pruneCachedApks(context: Context, keepFile: File? = null) {
        runCatching {
            val dir = File(context.cacheDir, OTA_DIR_NAME)
            dir.listFiles()?.forEach { file ->
                if (file != keepFile) file.delete()
            }
        }
    }

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): Result<OtaCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val jsonText = fetchHttpsText(RELEASES_API_URL)
            val release = parseReleaseJson(jsonText)
                ?: error("No published APK found in the latest GitHub release.")
            if (isNewerVersion(release.versionName, currentVersion)) {
                OtaCheckResult.UpdateAvailable(release)
            } else {
                OtaCheckResult.UpToDate(currentVersion = currentVersion, latestTag = release.tagName)
            }
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        release: OtaRelease,
        onProgress: (Float?) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(isTrustedHttpsUrl(release.downloadUrl)) {
                "Untrusted download URL."
            }
            val expectedBytes = requireValidSha256(release.sha256)
            val dir = File(context.cacheDir, OTA_DIR_NAME).apply { mkdirs() }
            val safeName = release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "OpenPrint-${release.tagName}.apk" }
            val tempFile = File(dir, "$safeName.tmp")
            val finalFile = File(dir, safeName)
            pruneCachedApks(context, keepFile = finalFile)

            if (finalFile.exists() && isValidExistingApk(context, finalFile, release.sha256)) {
                onProgress(1f)
                return@runCatching finalFile
            }
            finalFile.delete()
            tempFile.delete()

            val digest = MessageDigest.getInstance("SHA-256")
            var conn: HttpURLConnection? = null
            try {
                conn = openHttpsWithRedirects(release.downloadUrl, accept = "application/octet-stream")
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Download failed (HTTP $code).")
                }
                val contentLength = conn.contentLengthLong
                if (contentLength > MAX_APK_BYTES) {
                    error("Update APK exceeds maximum allowed size.")
                }

                var totalRead = 0L
                val buf = ByteArray(16 * 1024)
                conn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buf)
                            if (read < 0) break
                            totalRead += read
                            if (totalRead > MAX_APK_BYTES) {
                                error("Update APK exceeded size limit.")
                            }
                            output.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            if (contentLength > 0L) {
                                onProgress((totalRead.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f))
                            } else {
                                onProgress(null)
                            }
                        }
                        output.flush()
                    }
                }
            } catch (t: Throwable) {
                tempFile.delete()
                throw t
            } finally {
                conn?.disconnect()
            }

            val actualShaBytes = digest.digest()
            if (!MessageDigest.isEqual(actualShaBytes, expectedBytes)) {
                tempFile.delete()
                error("Integrity check failed (SHA-256 mismatch).")
            }

            if (!verifyApkSignatureMatchesInstalled(context, tempFile)) {
                tempFile.delete()
                error(
                    "Signing key mismatch: this release was signed with a different keystore than the installed app. " +
                        "Reinstall once from GitHub Releases (or match RELEASE_KEYSTORE_BASE64)."
                )
            }

            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(1f)
            finalFile
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openUnknownSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun installApk(context: Context, apkFile: File): Result<Unit> = runCatching {
        require(apkFile.exists()) { "Downloaded APK file is missing." }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    internal fun parseReleaseJson(jsonText: String): OtaRelease? {
        val root = JSONObject(jsonText)
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) {
            return null
        }
        val tagName = root.optString("tag_name").trim()
        if (tagName.isBlank()) return null
        val versionName = tagName.removePrefix("v").removePrefix("V")
        val body = root.optString("body", "")
        val htmlUrl = root.optString("html_url", "")

        val assets = root.optJSONArray("assets") ?: return null
        var chosenAsset: JSONObject? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            val url = asset.optString("browser_download_url")
            if (name.endsWith(".apk", ignoreCase = true) && isTrustedHttpsUrl(url)) {
                if (name.startsWith("OpenPrint-", ignoreCase = true) || chosenAsset == null) {
                    chosenAsset = asset
                    if (name.startsWith("OpenPrint-", ignoreCase = true)) break
                }
            }
        }
        val apkAsset = chosenAsset ?: return null
        val apkName = apkAsset.optString("name")
        val downloadUrl = apkAsset.optString("browser_download_url")
        val sizeBytes = apkAsset.optLong("size", 0L)

        val apiDigest = apkAsset.optString("digest", "")
            .takeIf { it.startsWith("sha256:", ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
            ?.lowercase()
            ?.takeIf { isValidSha256Hex(it) }
        val sha256 = apiDigest ?: extractSha256FromBody(body, apkName)

        return OtaRelease(
            tagName = tagName,
            versionName = versionName,
            apkName = apkName,
            downloadUrl = downloadUrl,
            sizeBytes = sizeBytes,
            sha256 = sha256,
            releaseNotes = extractSummaryNotes(body),
            htmlUrl = htmlUrl
        )
    }

    internal fun extractSha256FromBody(body: String, apkName: String): String? {
        if (body.isBlank() || apkName.isBlank()) return null
        val escaped = Regex.escape(apkName)
        val rowRegex = Regex("""\|\s*`$escaped`\s*\|[^|]*\|\s*`([0-9a-fA-F]{64})`\s*\|""")
        return rowRegex.find(body)?.groupValues?.getOrNull(1)?.lowercase()
    }

    internal fun extractSummaryNotes(body: String): String {
        if (body.isBlank()) return ""
        val beforeChecksum = body.substringBefore("\n---").trim()
        return beforeChecksum
            .lineSequence()
            .filterNot { it.trimStart().startsWith("## OpenPrint ") }
            .map { raw ->
                val trimmed = raw.trim()
                when {
                    trimmed.startsWith("### ") -> trimmed.removePrefix("### ").trim()
                    trimmed.startsWith("## ") -> trimmed.removePrefix("## ").trim()
                    trimmed.startsWith("* ") -> "• ${trimmed.removePrefix("* ").trim()}"
                    trimmed.startsWith("- ") -> "• ${trimmed.removePrefix("- ").trim()}"
                    else -> trimmed
                }.replace("**", "")
            }
            .joinToString("\n")
            .trim()
            .take(800)
    }

    internal fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remote = parseSemVer(remoteVersion) ?: return false
        val current = parseSemVer(currentVersion) ?: return false
        for (i in 0..3) {
            if (remote[i] != current[i]) return remote[i] > current[i]
        }
        return false
    }

    internal fun parseSemVer(version: String): IntArray? {
        val clean = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (clean.isBlank()) return null
        val parts = clean.split('.')
        if (parts.isEmpty() || parts.size > 4) return null
        val parsed = IntArray(4)
        for (i in parts.indices) {
            val seg = parts[i].toIntOrNull() ?: return null
            if (seg < 0) return null
            parsed[i] = seg
        }
        return parsed
    }

    internal fun isTrustedHttpsUrl(rawUrl: String): Boolean {
        val uri = runCatching { URL(rawUrl) }.getOrNull() ?: return false
        if (!uri.protocol.equals("https", ignoreCase = true)) return false
        val host = uri.host.lowercase()
        return host == "github.com" ||
            host == "api.github.com" ||
            host.endsWith(".githubusercontent.com") ||
            host.endsWith(".github.com")
    }

    internal fun requireValidSha256(sha256: String?): ByteArray =
        sha256?.let(::hexToBytes)
            ?: error("Release metadata is missing a valid SHA-256 checksum.")

    internal fun resolveTrustedRedirect(currentUrl: String, location: String?): String {
        if (location.isNullOrBlank()) error("Redirect without Location header.")
        val nextUrl = URL(URL(currentUrl), location).toString()
        require(isTrustedHttpsUrl(nextUrl)) {
            "Untrusted redirect URL."
        }
        return nextUrl
    }

    private fun isValidSha256Hex(hex: String): Boolean =
        hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    private fun hexToBytes(hex: String): ByteArray? {
        if (!isValidSha256Hex(hex)) return null
        return ByteArray(32) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun isValidExistingApk(context: Context, file: File, expectedSha256: String?): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        val expected = expectedSha256?.let(::hexToBytes) ?: return false
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                md.update(buf, 0, read)
            }
        }
        if (!MessageDigest.isEqual(md.digest(), expected)) return false
        return verifyApkSignatureMatchesInstalled(context, file)
    }

    @Suppress("DEPRECATION")
    private fun verifyApkSignatureMatchesInstalled(context: Context, apkFile: File): Boolean {
        val pm = context.packageManager
        val installedInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        val installedVersionCode = packageVersionCode(installedInfo)
        val installedSigners = extractSigningDigests(installedInfo)
        if (installedSigners.isEmpty()) return false

        val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.GET_SIGNING_CERTIFICATES
            ) ?: return false
        } else {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.GET_SIGNATURES
            ) ?: return false
        }
        if (archiveInfo.packageName != context.packageName) return false
        if (packageVersionCode(archiveInfo) < installedVersionCode) return false
        val archiveSigners = extractSigningDigests(archiveInfo)

        return archiveSigners.isNotEmpty() && archiveSigners.any { it in installedSigners }
    }

    @Suppress("DEPRECATION")
    private fun packageVersionCode(pkgInfo: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            pkgInfo.versionCode.toLong()
        }

    @Suppress("DEPRECATION")
    private fun extractSigningDigests(pkgInfo: PackageInfo): Set<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return emptySet()
            val certs = signingInfo.apkContentsSigners ?: signingInfo.signingCertificateHistory
            certs?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
        } else {
            pkgInfo.signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun fetchHttpsText(rawUrl: String): String {
        val conn = openHttpsWithRedirects(rawUrl, accept = "application/vnd.github+json")
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Update check failed (HTTP $code).")
            }
            val len = conn.contentLengthLong
            if (len > MAX_JSON_BYTES) error("Release metadata too large.")
            return conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > MAX_JSON_BYTES) error("Release metadata exceeded size limit.")
                    out.write(buf, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openHttpsWithRedirects(initialUrl: String, accept: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS) {
            require(isTrustedHttpsUrl(currentUrl)) {
                "Untrusted redirect or update URL."
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "OpenPrint-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = try {
                conn.responseCode
            } catch (t: Throwable) {
                conn.disconnect()
                throw t
            }
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                currentUrl = resolveTrustedRedirect(currentUrl, location)
            } else {
                return conn
            }
        }
        error("Too many redirects while fetching update.")
    }
}
