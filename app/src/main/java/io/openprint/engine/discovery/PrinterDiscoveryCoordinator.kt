package io.openprint.engine.discovery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Build
import io.openprint.engine.bt.BluetoothEscposTransport
import io.openprint.engine.ipp.IppClient
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.PrinterCapabilities
import io.openprint.engine.model.PrinterTransport
import io.openprint.engine.usb.UsbPrinterTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared discovery orchestrator combining saved printers, mDNS (NsdManager), and SNMPv1/v2c
 * probes, preferring IPP/IPPS over Raw TCP 9100 when a host advertises multiple endpoints.
 */
object PrinterDiscoveryCoordinator {

    const val DISCOVERY_WINDOW_MS = 8_000L
    private const val PROBE_RETRY_COOLDOWN_MS = 15_000L

    fun scanAll(context: Context): Flow<List<DiscoveredPrinter>> = channelFlow {
        val byHost = linkedMapOf<String, DiscoveredPrinter>()
        val probedEndpoints = ConcurrentHashMap<String, Long>()

        fun emitMerged(candidate: DiscoveredPrinter) {
            val mergeKey = if (candidate.isUsb || candidate.isBluetooth) candidate.id else "${candidate.host}:${candidate.port}"
            val snapshot = synchronized(byHost) {
                val existing = byHost[mergeKey]
                val resolved = mergePrinter(existing, candidate)
                byHost[mergeKey] = resolved
                byHost.values.toList()
            }
            trySend(snapshot)
        }

        fun removeUsbDevicesNotIn(activeIds: Set<String>) {
            val snapshot = synchronized(byHost) {
                val beforeSize = byHost.size
                byHost.entries.removeAll { (key, printer) -> printer.isUsb && key !in activeIds }
                if (byHost.size != beforeSize) byHost.values.toList() else null
            }
            if (snapshot != null) trySend(snapshot)
        }

        val savedPrinters = PrinterStore.loadManualPrinters(context)
        for (saved in savedPrinters) {
            emitMerged(saved)
        }

        val initialUsb = UsbPrinterTransport.discoverPrinters(context)
        for (usb in initialUsb) {
            emitMerged(usb)
        }

        val initialBt = BluetoothEscposTransport.discoverPrinters(context)
        for (bt in initialBt) {
            emitMerged(bt)
        }

        val appCtx = context.applicationContext
        val usbReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val currentUsb = UsbPrinterTransport.discoverPrinters(appCtx)
                removeUsbDevicesNotIn(currentUsb.map { it.id }.toSet())
                for (usb in currentUsb) {
                    emitMerged(usb)
                }
            }
        }
        val usbFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appCtx.registerReceiver(usbReceiver, usbFilter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appCtx.registerReceiver(usbReceiver, usbFilter)
        }

        val snmpEnabled = PrinterStore.isSnmpDiscoveryEnabled(context)

        // Launch mDNS continuous listener
        val mdnsJob = launch {
            MdnsDiscovery(context).discoverPrinters().collect { printer ->
                emitMerged(printer)
                enrichInBackground(printer, snmpEnabled, probedEndpoints) { enriched -> emitMerged(enriched) }
            }
        }

        // Launch SNMP broadcast probe if enabled
        if (snmpEnabled) {
            launch(Dispatchers.IO) {
                val snmpList = try {
                    SnmpDiscovery.discover()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    emptyList()
                }
                for (printer in snmpList) {
                    emitMerged(printer)
                    enrichInBackground(printer, snmpEnabled, probedEndpoints) { enriched -> emitMerged(enriched) }
                }
            }
        }

        // Refresh capabilities on saved manual printers right away
        for (saved in savedPrinters) {
            enrichInBackground(saved, snmpEnabled, probedEndpoints) { enriched -> emitMerged(enriched) }
        }

        awaitClose {
            mdnsJob.cancel()
            runCatching { appCtx.unregisterReceiver(usbReceiver) }
        }
    }

    private fun CoroutineScope.enrichInBackground(
        printer: DiscoveredPrinter,
        snmpEnabled: Boolean,
        probedEndpoints: ConcurrentHashMap<String, Long>,
        onUpdated: (DiscoveredPrinter) -> Unit
    ) {
        if (printer.isUsb || printer.isBluetooth) return
        val endpointKey = "${printer.host}:${printer.port}:${printer.transport.name}:${printer.normalizedPath()}"
        val now = System.currentTimeMillis()
        val prev = probedEndpoints[endpointKey]
        if (prev != null && now - prev < PROBE_RETRY_COOLDOWN_MS) return
        probedEndpoints[endpointKey] = now

        launch(Dispatchers.IO) {
            suspend fun withSnmpInkFallback(
                target: DiscoveredPrinter,
                caps: PrinterCapabilities?
            ): PrinterCapabilities? {
                if (!snmpEnabled || target.host.isBlank()) return caps
                if (caps != null && caps.inkSupplies.isNotEmpty()) return caps
                val snmpInk = SnmpDiscovery.queryInkSupplies(target.host)
                if (snmpInk.isEmpty()) return caps
                return caps?.copy(inkSupplies = snmpInk) ?: PrinterCapabilities(
                    printerName = target.name,
                    makeAndModel = target.makeAndModel,
                    duplexSupported = !target.isBluetooth,
                    sidesSupported = if (target.isBluetooth) {
                        listOf("one-sided")
                    } else {
                        listOf("one-sided", "two-sided-long-edge", "two-sided-short-edge")
                    },
                    inkSupplies = snmpInk
                )
            }

            if (printer.transport == PrinterTransport.RAW_ESCPR ||
                printer.transport == PrinterTransport.RAW_PCL ||
                printer.transport == PrinterTransport.RAW_POSTSCRIPT
            ) {
                // Never send HTTP/IPP probes to raw TCP 9100 PCL/PostScript printers or Saved RAW_ESCPR printers.
                if (printer.discoverySource == "Saved" || printer.transport != PrinterTransport.RAW_ESCPR) {
                    val rawCaps = withSnmpInkFallback(printer, printer.capabilities)
                    if (rawCaps != null) {
                        onUpdated(printer.copy(capabilities = rawCaps))
                    }
                    return@launch
                }

                for (path in listOf("/ipp/print", "/ipp/printer", "/")) {
                    val ippCandidate = printer.copy(
                        id = "ipp:${printer.host}:631",
                        port = 631,
                        resourcePath = path,
                        transport = PrinterTransport.IPP
                    )
                    val res = IppClient.getCapabilities(ippCandidate)
                    val caps = res.getOrNull()
                    if (caps != null) {
                        val enrichedCaps = withSnmpInkFallback(ippCandidate, caps) ?: caps
                        onUpdated(
                            ippCandidate.copy(
                                name = enrichedCaps.printerName.ifBlank { printer.name },
                                makeAndModel = enrichedCaps.makeAndModel.ifBlank { printer.makeAndModel },
                                capabilities = enrichedCaps
                            )
                        )
                        return@launch
                    }
                    if (res.exceptionOrNull()?.let(::isUnreachableError) == true) return@launch
                }
                val rawCaps = withSnmpInkFallback(printer, printer.capabilities)
                if (rawCaps != null) {
                    onUpdated(printer.copy(capabilities = rawCaps))
                }
                return@launch
            }

            val directRes = IppClient.getCapabilities(printer)
            val caps = directRes.getOrNull()
            if (caps != null) {
                val enrichedCaps = withSnmpInkFallback(printer, caps) ?: caps
                onUpdated(
                    printer.copy(
                        name = chooseDisplayName(printer, enrichedCaps.printerName),
                        makeAndModel = enrichedCaps.makeAndModel.ifBlank { printer.makeAndModel },
                        capabilities = enrichedCaps
                    )
                )
            } else if (printer.discoverySource == "SNMP" &&
                directRes.exceptionOrNull()?.let(::isUnreachableError) != true
            ) {
                // Retry common alternative IPP resource paths for SNMP-discovered hosts
                for (altPath in listOf("/ipp/printer", "/")) {
                    if (altPath == printer.normalizedPath()) continue
                    val alt = printer.copy(resourcePath = altPath)
                    val altRes = IppClient.getCapabilities(alt)
                    val altCaps = altRes.getOrNull()
                    if (altCaps != null) {
                        val enrichedCaps = withSnmpInkFallback(alt, altCaps) ?: altCaps
                        onUpdated(
                            alt.copy(
                                name = enrichedCaps.printerName.ifBlank { printer.name },
                                makeAndModel = enrichedCaps.makeAndModel.ifBlank { printer.makeAndModel },
                                capabilities = enrichedCaps
                            )
                        )
                        return@launch
                    }
                    if (altRes.exceptionOrNull()?.let(::isUnreachableError) == true) return@launch
                }
            } else {
                val snmpCaps = withSnmpInkFallback(printer, printer.capabilities)
                if (snmpCaps != null) {
                    onUpdated(printer.copy(capabilities = snmpCaps))
                }
            }
        }
    }

    private fun chooseDisplayName(printer: DiscoveredPrinter, capsName: String): String {
        if (printer.discoverySource == "Saved" &&
            printer.name.isNotBlank() &&
            printer.name != printer.host &&
            !printer.name.startsWith("Printer (")
        ) {
            return printer.name
        }
        return capsName.ifBlank { printer.name }
    }

    private fun isUnreachableError(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is ConnectException || cur is SocketTimeoutException || cur is UnknownHostException) return true
            cur = cur.cause
        }
        return false
    }

    internal fun mergePrinter(existing: DiscoveredPrinter?, incoming: DiscoveredPrinter): DiscoveredPrinter {
        if (existing == null) return incoming
        // Prefer Saved > mDNS (IPP > IPPS) > SNMP > Raw9100, while keeping already-fetched capabilities.
        val existingIppCapable = existing.transport != PrinterTransport.RAW_ESCPR
        val incomingIppCapable = incoming.transport != PrinterTransport.RAW_ESCPR
        val winner = when {
            existing.discoverySource == "Saved" && incoming.discoverySource != "Saved" -> existing
            incoming.discoverySource == "Saved" && existing.discoverySource != "Saved" -> incoming
            existing.discoverySource == "Saved" && incoming.discoverySource == "Saved" -> {
                if (existing.capabilities == null && incoming.capabilities != null) incoming else existing
            }
            incomingIppCapable != existingIppCapable -> {
                if (incomingIppCapable) incoming else existing
            }
            sourceRank(incoming.discoverySource) != sourceRank(existing.discoverySource) -> {
                if (sourceRank(incoming.discoverySource) < sourceRank(existing.discoverySource)) incoming else existing
            }
            transportRank(incoming.transport) != transportRank(existing.transport) -> {
                if (transportRank(incoming.transport) < transportRank(existing.transport)) incoming else existing
            }
            incoming.capabilities != null && existing.capabilities == null -> incoming
            else -> existing
        }
        val mergedCaps = winner.capabilities ?: incoming.capabilities ?: existing.capabilities
        val mergedModel = winner.makeAndModel.ifBlank { incoming.makeAndModel.ifBlank { existing.makeAndModel } }
        val mergedUuid = winner.uuid ?: incoming.uuid ?: existing.uuid
        val mergedName = winner.name.ifBlank { incoming.name.ifBlank { existing.name } }
        return winner.copy(
            name = mergedName,
            capabilities = mergedCaps,
            makeAndModel = mergedModel,
            uuid = mergedUuid
        )
    }

    private fun transportRank(t: PrinterTransport): Int = when (t) {
        PrinterTransport.IPP -> 0
        PrinterTransport.IPPS -> 1
        PrinterTransport.RAW_ESCPR -> 2
        PrinterTransport.RAW_PCL,
        PrinterTransport.RAW_POSTSCRIPT -> 3
        PrinterTransport.USB_ESCPR,
        PrinterTransport.USB_PCL,
        PrinterTransport.USB_POSTSCRIPT -> 4
        PrinterTransport.BT_ESCPOS -> 5
    }

    private fun sourceRank(source: String): Int = when (source) {
        "Saved" -> 0
        "mDNS" -> 1
        "SNMP" -> 2
        else -> 3
    }
}
