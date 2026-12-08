package io.openprint.engine.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.PrinterTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Clean-room Android USB OTG Host transport for USB Printer Class (`bInterfaceClass == 7`)
 * devices accepting ESC/P-R byte streams over bulk-OUT endpoints.
 */
object UsbPrinterTransport {

    internal const val ACTION_USB_PERMISSION = "io.openprint.USB_PERMISSION"
    internal const val EXTRA_DEVICE_ID = "openprint_usb_device_id"
    private const val BULK_CHUNK_BYTES = 16 * 1024
    private const val TRANSFER_TIMEOUT_MS = 15_000
    private val pendingGrants = ConcurrentHashMap<Int, CompletableDeferred<Boolean>>()

    internal fun onPermissionResult(deviceId: Int, granted: Boolean) {
        if (deviceId >= 0) {
            pendingGrants.remove(deviceId)?.complete(granted)
        } else {
            pendingGrants.values.forEach { it.complete(granted) }
            pendingGrants.clear()
        }
    }

    private data class BoundUsbPrinter(
        val device: UsbDevice,
        val usbInterface: UsbInterface,
        val bulkOutEndpoint: UsbEndpoint
    )

    internal fun isUsbPrinterInterface(interfaceClass: Int, hasBulkOut: Boolean): Boolean =
        interfaceClass == UsbConstants.USB_CLASS_PRINTER && hasBulkOut

    internal fun usbPrinterId(vendorId: Int, productId: Int, deviceName: String): String =
        "usb:%04x:%04x:%s".format(vendorId and 0xFFFF, productId and 0xFFFF, deviceName)

    fun discoverPrinters(context: Context): List<DiscoveredPrinter> {
        val manager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return emptyList()
        val deviceMap = runCatching { manager.deviceList }.getOrNull() ?: return emptyList()
        return deviceMap.values.mapNotNull { device ->
            val bound = findPrinterBinding(device) ?: return@mapNotNull null
            val displayName = listOfNotNull(
                bound.device.manufacturerName?.trim()?.takeIf { it.isNotEmpty() },
                bound.device.productName?.trim()?.takeIf { it.isNotEmpty() }
            ).joinToString(" ").ifBlank { "USB Printer (${bound.device.deviceName})" }
            val vidPid = "%04X:%04X".format(
                bound.device.vendorId and 0xFFFF,
                bound.device.productId and 0xFFFF
            )
            // Epson (0x04B8) speaks ESC/P-R; most legacy USB printers (HP, Brother, Canon, etc.) speak PCL5.
            val defaultTransport = if ((bound.device.vendorId and 0xFFFF) == 0x04B8) {
                PrinterTransport.USB_ESCPR
            } else {
                PrinterTransport.USB_PCL
            }
            DiscoveredPrinter(
                id = usbPrinterId(bound.device.vendorId, bound.device.productId, bound.device.deviceName),
                name = displayName,
                host = "usb-otg",
                port = 0,
                resourcePath = "",
                transport = defaultTransport,
                discoverySource = "USB OTG",
                makeAndModel = "USB $vidPid",
                usbDeviceName = bound.device.deviceName
            )
        }
    }

    fun hasPermission(context: Context, printer: DiscoveredPrinter): Boolean {
        val manager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        val device = resolveDevice(manager, printer) ?: return false
        return manager.hasPermission(device)
    }

    suspend fun ensurePermission(context: Context, printer: DiscoveredPrinter): Boolean {
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        val device = resolveDevice(manager, printer) ?: return false
        if (manager.hasPermission(device)) return true

        val deferred = CompletableDeferred<Boolean>()
        val existing = pendingGrants.putIfAbsent(device.deviceId, deferred)
        if (existing != null) {
            val granted = withTimeoutOrNull(30_000L) { existing.await() }
            return granted == true || manager.hasPermission(device)
        }
        val granted = try {
            val explicitIntent = Intent(appContext, UsbPermissionReceiver::class.java).apply {
                action = ACTION_USB_PERMISSION
                putExtra(EXTRA_DEVICE_ID, device.deviceId)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(appContext, device.deviceId, explicitIntent, flags)
            manager.requestPermission(device, pi)
            withTimeoutOrNull(30_000L) { deferred.await() }
        } finally {
            pendingGrants.remove(device.deviceId, deferred)
        }
        return granted == true || manager.hasPermission(device)
    }

    /**
     * Opens a claimed USB printer bulk-OUT stream and invokes [block].
     * Caller should obtain permission beforehand via [ensurePermission].
     */
    fun <T> withOutputStream(
        context: Context,
        printer: DiscoveredPrinter,
        block: (OutputStream) -> T
    ): T {
        val manager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: throw IOException("USB host service unavailable on this device.")
        val device = resolveDevice(manager, printer)
            ?: throw IOException("USB printer disconnected: ${printer.name}")
        if (!manager.hasPermission(device)) {
            throw IOException("USB permission required for ${printer.name}. Please allow access and retry.")
        }
        val bound = findPrinterBinding(device)
            ?: throw IOException("No USB Printer Class bulk-OUT endpoint on ${printer.name}")

        val connection = manager.openDevice(device)
            ?: throw IOException("Failed to open USB device connection to ${printer.name}")
        if (!connection.claimInterface(bound.usbInterface, true)) {
            connection.close()
            throw IOException("Unable to claim USB printer interface for ${printer.name}")
        }
        return try {
            UsbBulkOutputStream(connection, bound.bulkOutEndpoint).use { stream ->
                val res = block(stream)
                stream.flush()
                res
            }
        } finally {
            runCatching { connection.releaseInterface(bound.usbInterface) }
            runCatching { connection.close() }
        }
    }

    private fun resolveDevice(manager: UsbManager, printer: DiscoveredPrinter): UsbDevice? {
        val map = runCatching { manager.deviceList }.getOrNull().orEmpty()
        printer.usbDeviceName?.let { key ->
            map[key]?.let { return it }
            map.values.firstOrNull { it.deviceName == key }?.let { return it }
        }
        return map.values.firstOrNull { device ->
            usbPrinterId(device.vendorId, device.productId, device.deviceName) == printer.id
        }
    }

    private fun findPrinterBinding(device: UsbDevice): BoundUsbPrinter? {
        // Prefer protocol 1/2 (raw ESC/P-R uni/bi-dir) over 4 (IPP-over-USB) if multiple interfaces exist
        var fallback: BoundUsbPrinter? = null
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            val bulkOut = findBulkOutEndpoint(iface)
            if (isUsbPrinterInterface(iface.interfaceClass, bulkOut != null) && bulkOut != null) {
                val candidate = BoundUsbPrinter(device, iface, bulkOut)
                if (iface.interfaceProtocol == 1 || iface.interfaceProtocol == 2) {
                    return candidate
                }
                if (fallback == null) fallback = candidate
            }
        }
        return fallback
    }

    private fun findBulkOutEndpoint(iface: UsbInterface): UsbEndpoint? {
        for (i in 0 until iface.endpointCount) {
            val ep = iface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                ep.direction == UsbConstants.USB_DIR_OUT
            ) {
                return ep
            }
        }
        return null
    }

    private class UsbBulkOutputStream(
        private val connection: UsbDeviceConnection,
        private val endpoint: UsbEndpoint
    ) : OutputStream() {
        private val buf = ByteArray(BULK_CHUNK_BYTES)
        private var pos = 0
        private val single = ByteArray(1)

        override fun write(b: Int) {
            single[0] = b.toByte()
            write(single, 0, 1)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len < 0 || off < 0 || off + len > b.size) {
                throw IndexOutOfBoundsException("off=$off len=$len size=${b.size}")
            }
            var cursor = off
            var remaining = len
            while (remaining > 0) {
                val space = buf.size - pos
                val copyLen = minOf(space, remaining)
                System.arraycopy(b, cursor, buf, pos, copyLen)
                pos += copyLen
                cursor += copyLen
                remaining -= copyLen
                if (pos == buf.size) {
                    flushBuffer()
                }
            }
        }

        override fun flush() {
            flushBuffer()
        }

        override fun close() {
            // Do not force flush() on unwind; normal callers flush explicitly before closing.
            pos = 0
        }

        private fun flushBuffer() {
            var sentTotal = 0
            while (sentTotal < pos) {
                val chunk = if (sentTotal == 0) buf else buf.copyOfRange(sentTotal, pos)
                val len = pos - sentTotal
                val written = connection.bulkTransfer(endpoint, chunk, len, TRANSFER_TIMEOUT_MS)
                if (written <= 0) {
                    throw IOException("USB bulk transfer failed ($written) after $sentTotal/$pos bytes")
                }
                sentTotal += written
            }
            pos = 0
        }
    }
}

class UsbPermissionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != UsbPrinterTransport.ACTION_USB_PERMISSION) return
        val deviceId = intent.getIntExtra(UsbPrinterTransport.EXTRA_DEVICE_ID, -1)
        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
        UsbPrinterTransport.onPermissionResult(deviceId, granted)
    }
}
