package io.openprint.engine.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.PrinterTransport
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Clean-room Bluetooth Classic SPP (RFCOMM) transport for ESC/POS thermal receipt printers.
 */
object BluetoothEscposTransport {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    internal fun btPrinterId(address: String): String =
        "bt:${address.trim().uppercase(java.util.Locale.US)}"

    fun hasConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun discoverPrinters(context: Context): List<DiscoveredPrinter> {
        if (!hasConnectPermission(context)) return emptyList()
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            ?: return emptyList()
        val adapter = manager.adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()

        val bonded = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
        return bonded.mapNotNull { device ->
            if (!isLikelyPrinterOrSpp(device)) return@mapNotNull null
            val addr = device.address?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = runCatching { device.name }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Bluetooth Printer ($addr)"
            DiscoveredPrinter(
                id = btPrinterId(addr),
                name = name,
                host = addr,
                port = 0,
                resourcePath = "",
                transport = PrinterTransport.BT_ESCPOS,
                discoverySource = "Bluetooth SPP",
                makeAndModel = "ESC/POS Thermal ($addr)",
                bluetoothAddress = addr
            )
        }
    }

    @SuppressLint("MissingPermission")
    internal fun isLikelyPrinterOrSpp(device: BluetoothDevice): Boolean {
        val btClass = runCatching { device.bluetoothClass }.getOrNull() ?: return true
        val major = btClass.majorDeviceClass
        // Imaging (printers = 0x0600) or Uncategorized (many cheap thermal printers report 0x1F00)
        return major == BluetoothClass.Device.Major.IMAGING ||
            major == BluetoothClass.Device.Major.UNCATEGORIZED ||
            major == BluetoothClass.Device.Major.MISC
    }

    @SuppressLint("MissingPermission")
    fun <T> withOutputStream(
        context: Context,
        printer: DiscoveredPrinter,
        block: (OutputStream) -> T
    ): T {
        if (!hasConnectPermission(context)) {
            throw IOException("Bluetooth Connect permission is required for ${printer.name}")
        }
        val address = printer.bluetoothAddress?.takeIf { it.isNotBlank() } ?: printer.host
        if (!BluetoothAdapter.checkBluetoothAddress(address)) {
            throw IOException("Invalid Bluetooth address: $address")
        }
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            ?: throw IOException("Bluetooth service unavailable on this device")
        val adapter = manager.adapter ?: throw IOException("Bluetooth adapter unavailable")
        if (!adapter.isEnabled) throw IOException("Bluetooth is turned off")

        val device = adapter.getRemoteDevice(address)
        runCatching { adapter.cancelDiscovery() }

        val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
        return socket.use { sock ->
            val connectLatch = CountDownLatch(1)
            var connectError: Throwable? = null
            val connectThread = Thread({
                try {
                    sock.connect()
                } catch (t: Throwable) {
                    connectError = t
                } finally {
                    connectLatch.countDown()
                }
            }, "bt-rfcomm-connect").apply { isDaemon = true }
            connectThread.start()
            val deadline = System.currentTimeMillis() + 10_000L
            while (true) {
                if (Thread.currentThread().isInterrupted) {
                    runCatching { sock.close() }
                    throw IOException("Bluetooth connection cancelled for ${printer.name}")
                }
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) {
                    runCatching { sock.close() }
                    throw IOException("Bluetooth connection timed out for ${printer.name}")
                }
                val waitMs = remaining.coerceAtMost(150L)
                val connected = try {
                    connectLatch.await(waitMs, TimeUnit.MILLISECONDS)
                } catch (ie: InterruptedException) {
                    Thread.currentThread().interrupt()
                    runCatching { sock.close() }
                    throw IOException("Bluetooth connection cancelled for ${printer.name}", ie)
                }
                if (connected) break
            }
            connectError?.let { err ->
                throw (err as? IOException ?: IOException(err.message ?: "Bluetooth connect failed", err))
            }
            BufferedOutputStream(sock.outputStream, 4096).use { out ->
                val result = block(out)
                out.flush()
                result
            }
        }
    }
}
