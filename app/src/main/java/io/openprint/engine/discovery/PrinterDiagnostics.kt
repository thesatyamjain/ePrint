package io.openprint.engine.discovery

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import io.openprint.engine.model.DiscoveredPrinter

/**
 * Parsed Wi-Fi / Wi-Fi Direct QR code payload (`WIFI:T:...;S:...;P:...;H:...;;`).
 */
data class WifiQrPayload(
    val ssid: String,
    val password: String,
    val authType: String,
    val hidden: Boolean
)

/**
 * Printer web dashboard URL builder, Wi-Fi Direct QR parser, and Android Wi-Fi suggestion helpers.
 */
object PrinterDiagnostics {

    /**
     * Builds the printer's Embedded Web Server (Web Config) URL, or `null` for USB or blank hosts.
     */
    fun webConfigUrl(printer: DiscoveredPrinter): String? {
        if (printer.isUsb) return null
        val cleanHost = printer.host.trim()
        if (cleanHost.isEmpty() || cleanHost.any { it.isWhitespace() || it < ' ' }) return null
        val formattedHost = if (cleanHost.contains(':') && !cleanHost.startsWith("[")) {
            "[$cleanHost]"
        } else {
            cleanHost
        }
        val scheme = if (printer.isIpps) "https" else "http"
        return "$scheme://$formattedHost"
    }

    /**
     * Parses a standard `WIFI:` QR payload (ZXing / Wi-Fi Alliance format), handling escaped
     * `\;`, `\:`, `\\`, `\,`, `\"` sequences and open/`nopass` networks. Returns `null` if invalid.
     */
    fun parseWifiQrPayload(raw: String): WifiQrPayload? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("WIFI:", ignoreCase = true)) return null
        val body = trimmed.substring(5)
        if (body.isBlank()) return null

        val fields = splitUnescapedFields(body)
        if (fields.isEmpty()) return null

        val kv = mutableMapOf<String, String>()
        for (field in fields) {
            val colonIdx = findUnescapedColon(field)
            if (colonIdx <= 0) continue
            val key = field.substring(0, colonIdx).trim().uppercase()
            val value = unescapeWifiQrValue(field.substring(colonIdx + 1))
            kv[key] = value
        }

        val ssid = kv["S"]?.takeIf { it.isNotBlank() } ?: return null
        val password = kv["P"] ?: ""
        val rawAuth = kv["T"]?.trim().orEmpty()
        val authType = when {
            rawAuth.equals("nopass", ignoreCase = true) -> "nopass"
            rawAuth.isBlank() && password.isEmpty() -> "nopass"
            rawAuth.isBlank() -> "WPA"
            else -> rawAuth.uppercase()
        }
        val hidden = kv["H"]?.trim()?.equals("true", ignoreCase = true) ?: false

        return WifiQrPayload(
            ssid = ssid,
            password = password,
            authType = authType,
            hidden = hidden
        )
    }

    /**
     * Registers a [WifiNetworkSuggestion] on Android 10+ (API 29+) and returns a user-facing
     * status/instruction string. Falls back gracefully if API < 29 or permission is denied.
     */
    fun connectWifiDirectSsid(context: Context, payload: WifiQrPayload): String {
        if (payload.ssid.isBlank()) {
            return "Wi-Fi SSID is empty. Open Wi-Fi Settings to connect manually."
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return "Android 9 or older requires manual Wi-Fi selection. Open Wi-Fi Settings and join \"${payload.ssid}\"."
        }
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return "Wi-Fi service unavailable. Open Wi-Fi Settings and join \"${payload.ssid}\"."

        return try {
            val builder = WifiNetworkSuggestion.Builder()
                .setSsid(payload.ssid)
            if (payload.hidden) {
                builder.setIsHiddenSsid(true)
            }
            if (!payload.authType.equals("nopass", ignoreCase = true) && payload.password.isNotEmpty()) {
                when (payload.authType.uppercase()) {
                    "SAE", "WPA3" -> builder.setWpa3Passphrase(payload.password)
                    "WEP" -> return "WEP networks must be joined manually. Open Wi-Fi Settings and connect to \"${payload.ssid}\"."
                    else -> builder.setWpa2Passphrase(payload.password)
                }
            }

            when (val status = wifiManager.addNetworkSuggestions(listOf(builder.build()))) {
                WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS ->
                    "Suggested \"${payload.ssid}\" to Android Wi-Fi. Approve the system prompt or select it in Wi-Fi Settings."
                WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE ->
                    "\"${payload.ssid}\" is already suggested. Open Wi-Fi Settings to switch to it if needed."
                WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_NOT_ALLOWED ->
                    "Wi-Fi suggestion was not permitted by the system. Open Wi-Fi Settings to join \"${payload.ssid}\"."
                else ->
                    "Could not register Wi-Fi suggestion (status $status). Open Wi-Fi Settings to join \"${payload.ssid}\"."
            }
        } catch (_: SecurityException) {
            "App lacks Wi-Fi suggestion permission. Open Wi-Fi Settings to join \"${payload.ssid}\"."
        } catch (_: IllegalArgumentException) {
            "Credentials for \"${payload.ssid}\" could not be suggested automatically. Open Wi-Fi Settings to connect manually."
        }
    }

    /**
     * Returns an [Intent] that opens Android's Wi-Fi Settings screen.
     */
    fun openWifiSettingsIntent(): Intent =
        Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun splitUnescapedFields(body: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < body.length) {
            val ch = body[i]
            if (ch == '\\' && i + 1 < body.length) {
                current.append(ch).append(body[i + 1])
                i += 2
            } else if (ch == ';') {
                if (current.isNotEmpty()) {
                    fields += current.toString()
                    current.setLength(0)
                }
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        if (current.isNotEmpty()) {
            fields += current.toString()
        }
        return fields
    }

    private fun findUnescapedColon(field: String): Int {
        var i = 0
        while (i < field.length) {
            val ch = field[i]
            if (ch == '\\' && i + 1 < field.length) {
                i += 2
            } else if (ch == ':') {
                return i
            } else {
                i++
            }
        }
        return -1
    }

    private fun unescapeWifiQrValue(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                sb.append(raw[i + 1])
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }
}
