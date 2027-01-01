package io.openprint.engine.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.PrinterTransport
import io.openprint.engine.scan.EsclScannerEndpoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * Clean-room DNS-SD / mDNS printer discovery using Android platform NsdManager.
 * Scans _ipp._tcp., _ipps._tcp., and _pdl-datastream._tcp. concurrently while serializing
 * resolveService calls in a single cancellable coroutine to stay compatible with Android API 26-33.
 */
class MdnsDiscovery(context: Context) {

    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    // Tracks the currently active NSD resolve callback so timed-out resolves do not trigger FAILURE_ALREADY_ACTIVE on API < 34.
    private val inFlightResolve = AtomicReference<CompletableDeferred<Unit>?>(null)

    @Suppress("DEPRECATION")
    fun discoverPrinters(): Flow<DiscoveredPrinter> = discoverServices(
        serviceTypes = listOf(
            "_ipps._tcp." to PrinterTransport.IPPS,
            "_ipp._tcp." to PrinterTransport.IPP,
            "_pdl-datastream._tcp." to PrinterTransport.RAW_ESCPR
        ),
        dedupKey = { "${it.transport.name}:${it.host}:${it.port}:${it.normalizedPath()}" }
    ) { resolved, transport ->
        val host = resolved.host?.hostAddress?.trim()?.takeIf { it.isNotBlank() } ?: return@discoverServices null
        val port = if (resolved.port > 0) resolved.port else when (transport) {
            PrinterTransport.IPPS -> 443
            PrinterTransport.IPP -> 631
            PrinterTransport.RAW_ESCPR,
            PrinterTransport.RAW_PCL,
            PrinterTransport.RAW_POSTSCRIPT -> 9100
            PrinterTransport.USB_ESCPR,
            PrinterTransport.USB_PCL,
            PrinterTransport.USB_POSTSCRIPT,
            PrinterTransport.BT_ESCPOS -> 0
        }
        val txt = readTxtAttributes(resolved)
        val rp = txt["rp"]?.trim()?.takeIf { it.isNotBlank() }?.let {
            if (it.startsWith("/")) it else "/$it"
        } ?: "/ipp/print"
        val model = txt["ty"]?.trim()?.takeIf { it.isNotBlank() }
            ?: txt["usb_mdl"]?.trim().orEmpty()
        val uuid = txt["uuid"]?.trim()?.takeIf { it.isNotBlank() }
        DiscoveredPrinter(
            id = "mdns:$host:${transport.name}",
            name = resolved.serviceName.trim().ifBlank { model.ifBlank { host } },
            host = host,
            port = port,
            resourcePath = rp,
            transport = transport,
            discoverySource = "mDNS",
            makeAndModel = model,
            uuid = uuid
        )
    }

    @Suppress("DEPRECATION")
    fun discoverScanners(): Flow<EsclScannerEndpoint> = discoverServices(
        serviceTypes = listOf(
            "_uscans._tcp." to true,
            "_uscan._tcp." to false
        ),
        dedupKey = { "${it.host.trim().lowercase()}:${it.port}:${it.normalizedRootPath().lowercase()}" }
    ) { resolved, useTls ->
        val host = resolved.host?.hostAddress?.trim()?.takeIf { it.isNotBlank() } ?: return@discoverServices null
        val port = if (resolved.port > 0) resolved.port else if (useTls) 443 else 80
        val effectiveTls = useTls || port == 443
        val txt = readTxtAttributes(resolved)
        val rawRs = txt["rs"]?.trim()
        val rootPath = if (rawRs.isNullOrBlank()) {
            "/eSCL"
        } else {
            val withLeading = if (rawRs.startsWith("/")) rawRs else "/$rawRs"
            withLeading.trimEnd('/').ifEmpty { "/" }
        }
        val model = txt["ty"]?.trim()?.takeIf { it.isNotBlank() }
            ?: txt["usb_mdl"]?.trim().orEmpty()
        val uuid = txt["uuid"]?.trim()?.takeIf { it.isNotBlank() }
        val schemeTag = if (effectiveTls) "tls" else "http"
        EsclScannerEndpoint(
            id = "escl:${uuid ?: host}:$schemeTag:$port",
            name = resolved.serviceName.trim().ifBlank { model.ifBlank { host } },
            host = host,
            port = port,
            rootPath = rootPath,
            useTls = effectiveTls,
            model = model,
            discoverySource = "mDNS"
        )
    }

    private fun <T, R> discoverServices(
        serviceTypes: List<Pair<String, T>>,
        dedupKey: (R) -> String,
        mapper: (NsdServiceInfo, T) -> R?
    ): Flow<R> = callbackFlow {
        val multicastLock = wifiManager?.createMulticastLock("openprint-mdns")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }

        val resolveQueue = Channel<Pair<NsdServiceInfo, T>>(Channel.UNLIMITED)
        val seenKeys = mutableSetOf<String>()
        val activeListeners = ConcurrentHashMap.newKeySet<NsdManager.DiscoveryListener>()

        val resolverJob = launch(Dispatchers.IO) {
            for ((serviceInfo, tag) in resolveQueue) {
                val resolved = resolveNsdService(serviceInfo) ?: continue
                val item = mapper(resolved, tag) ?: continue
                if (seenKeys.add(dedupKey(item))) {
                    trySend(item)
                }
            }
        }

        for ((serviceType, tag) in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {
                    activeListeners.remove(this)
                }
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    activeListeners.remove(this)
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    activeListeners.remove(this)
                }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) {}

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    resolveQueue.trySend(serviceInfo to tag)
                }
            }
            activeListeners.add(listener)
            val started = runCatching {
                nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            }.isSuccess
            if (!started) {
                activeListeners.remove(listener)
            }
        }
        if (activeListeners.isEmpty()) {
            resolveQueue.close()
            resolverJob.cancel()
            if (multicastLock?.isHeld == true) {
                runCatching { multicastLock.release() }
            }
            close()
            return@callbackFlow
        }

        awaitClose {
            resolveQueue.close()
            resolverJob.cancel()
            for (listener in activeListeners.toList()) {
                runCatching { nsdManager.stopServiceDiscovery(listener) }
            }
            activeListeners.clear()
            if (multicastLock?.isHeld == true) {
                runCatching { multicastLock.release() }
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveNsdService(serviceInfo: NsdServiceInfo): NsdServiceInfo? {
        inFlightResolve.get()?.let { pending ->
            withTimeoutOrNull(500L) { pending.await() }
        }
        val done = CompletableDeferred<Unit>()
        if (!inFlightResolve.compareAndSet(null, done)) {
            return null
        }
        return withTimeoutOrNull(2500L) {
            suspendCancellableCoroutine { cont ->
                runCatching {
                    nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                            inFlightResolve.compareAndSet(done, null)
                            done.complete(Unit)
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            inFlightResolve.compareAndSet(done, null)
                            done.complete(Unit)
                            if (cont.isActive) cont.resume(resolved)
                        }
                    })
                }.onFailure {
                    inFlightResolve.compareAndSet(done, null)
                    done.complete(Unit)
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun readTxtAttributes(info: NsdServiceInfo): Map<String, String> {
        val raw = runCatching { info.attributes }.getOrNull() ?: return emptyMap()
        return buildMap {
            for ((k, v) in raw) {
                if (v != null) {
                    put(k.lowercase(Locale.ROOT), String(v, StandardCharsets.UTF_8))
                }
            }
        }
    }
}
