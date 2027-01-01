package io.openprint.engine.discovery

import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.InkSupply
import io.openprint.engine.model.PrinterTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets

/**
 * Extended Printer-MIB diagnostics (total page count, active alert strings, serial number).
 */
data class SnmpPrinterDiagnostics(
    val totalPageCount: Int?,
    val alertMessages: List<String>,
    val serialNumber: String?
)

/**
 * Clean-room SNMPv1 / SNMPv2c UDP/161 LAN discovery and printer query helper.
 * Queries standard Printer-MIB + Epson Enterprise MIB OID 1.3.6.1.4.1.1248.1.1.3.1.1.44.0.
 */
object SnmpDiscovery {

    const val SNMP_PORT = 161
    const val OID_SYS_DESCR = "1.3.6.1.2.1.1.1.0"
    const val OID_SYS_NAME = "1.3.6.1.2.1.1.5.0"
    const val OID_PRT_GENERAL_NAME = "1.3.6.1.2.1.43.5.1.1.16.1"
    const val OID_PRT_SERIAL_NUMBER = "1.3.6.1.2.1.43.5.1.1.17.1"
    const val OID_PRT_LIFE_COUNT = "1.3.6.1.2.1.43.10.2.1.4.1.1"
    const val OID_PRT_ALERT_DESC_PREFIX = "1.3.6.1.2.1.43.18.1.1.8.1"
    const val OID_EPSON_DEVICE_INFO = "1.3.6.1.4.1.1248.1.1.3.1.1.44.0"
    const val OID_PRT_COLORANT_VALUE_PREFIX = "1.3.6.1.2.1.43.12.1.1.4.1"
    const val OID_PRT_SUPPLY_DESC_PREFIX = "1.3.6.1.2.1.43.11.1.1.6.1"
    const val OID_PRT_SUPPLY_MAX_PREFIX = "1.3.6.1.2.1.43.11.1.1.8.1"
    const val OID_PRT_SUPPLY_LEVEL_PREFIX = "1.3.6.1.2.1.43.11.1.1.9.1"

    val DEFAULT_PROBE_OIDS = listOf(
        OID_SYS_DESCR,
        OID_SYS_NAME,
        OID_PRT_GENERAL_NAME,
        OID_EPSON_DEVICE_INFO
    )

    data class SnmpVarBind(val oid: String, val value: String)
    data class SnmpResponse(
        val requestId: Int,
        val errorStatus: Int,
        val varBinds: List<SnmpVarBind>,
        val errorIndex: Int = 0
    )

    suspend fun discover(timeoutMs: Int = 1800): List<DiscoveredPrinter> = withContext(Dispatchers.IO) {
        val results = linkedMapOf<String, DiscoveredPrinter>()
        val baseReqId = (System.nanoTime() and 0x1FFFFFFF).toInt().coerceAtLeast(1)
        val reqIdV1 = baseReqId
        val reqIdV2 = baseReqId + 1
        var nextRetryReqId = baseReqId + 2
        val queryV1 = buildSnmpGetPacket(requestId = reqIdV1, oids = DEFAULT_PROBE_OIDS, version = 0)
        val queryV2 = buildSnmpGetPacket(requestId = reqIdV2, oids = DEFAULT_PROBE_OIDS, version = 1)
        val pendingOids = mutableMapOf(
            reqIdV1 to DEFAULT_PROBE_OIDS,
            reqIdV2 to DEFAULT_PROBE_OIDS
        )
        val retriedHosts = mutableSetOf<String>()
        val targets = collectBroadcastAddresses()

        DatagramSocket().use { socket ->
            socket.broadcast = true

            for (addr in targets) {
                runCatching { socket.send(DatagramPacket(queryV1, queryV1.size, addr, SNMP_PORT)) }
                runCatching { socket.send(DatagramPacket(queryV2, queryV2.size, addr, SNMP_PORT)) }
            }

            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(4096)
            while (true) {
                currentCoroutineContext().ensureActive()
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) break
                socket.soTimeout = remaining.coerceAtMost(350L).toInt()

                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val ip = packet.address?.hostAddress ?: continue
                if (results.containsKey(ip)) continue

                val parsed = parseSnmpGetResponse(packet.data, packet.length) ?: continue
                val queriedOids = pendingOids[parsed.requestId] ?: continue

                // SNMPv1 agents fail the entire multi-OID GetRequest with noSuchName (2) if any single OID is absent.
                if (parsed.errorStatus == 2 && ip !in retriedHosts) {
                    val reduced = stripErroredOid(queriedOids, parsed.errorIndex)
                    if (reduced.isNotEmpty()) {
                        retriedHosts += ip
                        val retryId = nextRetryReqId++
                        pendingOids[retryId] = reduced
                        val retryPkt = buildSnmpGetPacket(requestId = retryId, oids = reduced, version = 0)
                        runCatching { socket.send(DatagramPacket(retryPkt, retryPkt.size, packet.address, SNMP_PORT)) }
                        continue
                    }
                }

                val printer = varBindsToPrinter(ip, parsed.varBinds) ?: continue
                results[ip] = printer
            }
        }
        results.values.toList()
    }

    suspend fun queryHost(
        host: String,
        timeoutMs: Int = 1200,
        port: Int = SNMP_PORT
    ): DiscoveredPrinter? = withContext(Dispatchers.IO) {
        val target = InetAddress.getByName(host)
        var currentOids = DEFAULT_PROBE_OIDS
        var requestId = (System.nanoTime() and 0x3FFFFFFF).toInt().coerceAtLeast(1)
        val deadline = System.currentTimeMillis() + timeoutMs

        DatagramSocket().use { socket ->
            var sendNext = true
            var attempts = 0
            val buf = ByteArray(4096)

            while (attempts < 4) {
                currentCoroutineContext().ensureActive()
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) return@withContext null

                if (sendNext) {
                    val query = buildSnmpGetPacket(requestId = requestId, oids = currentOids, version = 0)
                    socket.send(DatagramPacket(query, query.size, target, port))
                    sendNext = false
                    attempts++
                }

                socket.soTimeout = remaining.toInt().coerceAtLeast(1)
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    return@withContext null
                }
                val parsed = parseSnmpGetResponse(packet.data, packet.length) ?: continue
                if (parsed.requestId != requestId) continue

                if (parsed.errorStatus == 2) {
                    val reduced = stripErroredOid(currentOids, parsed.errorIndex)
                    if (reduced.isNotEmpty() && reduced != currentOids) {
                        currentOids = reduced
                        requestId++
                        sendNext = true
                        continue
                    }
                }

                val resolvedHost = packet.address?.hostAddress ?: host
                return@withContext varBindsToPrinter(resolvedHost, parsed.varBinds)
            }
            null
        }
    }

    private fun stripErroredOid(oids: List<String>, errorIndex: Int): List<String> = when {
        errorIndex in 1..oids.size -> oids.filterIndexed { idx, _ -> idx != errorIndex - 1 }
        oids.size > 2 -> listOf(OID_SYS_DESCR, OID_SYS_NAME)
        else -> emptyList()
    }

    internal fun varBindsToPrinter(host: String, varBinds: List<SnmpVarBind>): DiscoveredPrinter? {
        val byOid = varBinds.associate { it.oid to it.value }
        val epsonInfo = byOid[OID_EPSON_DEVICE_INFO].orEmpty()
        val sysDescr = byOid[OID_SYS_DESCR].orEmpty()
        val prtName = byOid[OID_PRT_GENERAL_NAME].orEmpty()
        val sysName = byOid[OID_SYS_NAME].orEmpty()

        val looksLikePrinter = epsonInfo.isNotBlank() ||
            prtName.isNotBlank() ||
            sysDescr.contains("EPSON", ignoreCase = true) ||
            sysDescr.contains("Print", ignoreCase = true)

        if (!looksLikePrinter) return null

        val epsonModel = parseEpsonModelTag(epsonInfo)
        val displayName = listOf(prtName, epsonModel, sysName, "Network Printer ($host)")
            .first { it.isNotBlank() }
        val model = listOf(epsonModel, sysDescr, prtName).firstOrNull { it.isNotBlank() }.orEmpty()

        return DiscoveredPrinter(
            id = "snmp:$host",
            name = displayName,
            host = host,
            port = 631,
            resourcePath = "/ipp/print",
            transport = PrinterTransport.IPP,
            discoverySource = "SNMP",
            makeAndModel = model
        )
    }

    internal fun parseEpsonModelTag(raw: String): String {
        if (raw.isBlank()) return ""
        val parts = raw.split(';')
        var desFallback = ""
        for (segment in parts) {
            val trimmed = segment.trim()
            if (trimmed.startsWith("MDL:", ignoreCase = true)) {
                return trimmed.substringAfter(':').trim()
            }
            if (desFallback.isEmpty() && trimmed.startsWith("DES:", ignoreCase = true)) {
                desFallback = trimmed.substringAfter(':').trim()
            }
        }
        return desFallback.ifBlank { raw.lineSequence().firstOrNull()?.trim().orEmpty() }
    }

    /**
     * Queries RFC 3805 Printer-MIB v2 supply tables (`43.12.1.1.4` / `43.11.1.1.6/8/9`) over UDP 161
     * when IPP markers are absent or when the printer only speaks raw ESC/P-R + SNMP.
     */
    suspend fun queryInkSupplies(
        host: String,
        port: Int = SNMP_PORT,
        community: String = "public",
        timeoutMs: Int = 1200
    ): List<InkSupply> = withContext(Dispatchers.IO) {
        if (host.isBlank()) return@withContext emptyList()
        return@withContext try {
            val addr = InetAddress.getByName(host)
            var nextReqId = (System.nanoTime() and 0x1FFFFFFF).toInt().coerceAtLeast(1)
            DatagramSocket().use { socket ->
                val clampedTimeout = timeoutMs.coerceIn(250, 2000)
                socket.soTimeout = clampedTimeout
                var timedOut = false
                val colorants = walkIntIndexedSubtree(
                    socket, addr, port, community, OID_PRT_COLORANT_VALUE_PREFIX,
                    onTimeout = { timedOut = true }
                ) { nextReqId++ }.mapValues { it.value.trim() }
                if (timedOut) return@withContext emptyList()
                val descs = if (colorants.isEmpty()) {
                    walkIntIndexedSubtree(
                        socket, addr, port, community, OID_PRT_SUPPLY_DESC_PREFIX,
                        onTimeout = { timedOut = true }
                    ) { nextReqId++ }.mapValues { it.value.trim() }
                } else {
                    emptyMap()
                }
                if (timedOut) return@withContext emptyList()
                val names = if (colorants.isNotEmpty()) colorants else descs
                val maxCaps = walkIntIndexedSubtree(
                    socket, addr, port, community, OID_PRT_SUPPLY_MAX_PREFIX,
                    onTimeout = { timedOut = true }
                ) { nextReqId++ }.mapNotNull { (idx, v) -> v.toIntOrNull()?.let { idx to it } }.toMap()
                if (timedOut) return@withContext emptyList()
                val levels = walkIntIndexedSubtree(
                    socket, addr, port, community, OID_PRT_SUPPLY_LEVEL_PREFIX,
                    onTimeout = { timedOut = true }
                ) { nextReqId++ }.mapNotNull { (idx, v) -> v.toIntOrNull()?.let { idx to it } }.toMap()

                parseInkSuppliesFromMib(names, maxCaps, levels)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private suspend fun walkIntIndexedSubtree(
        socket: DatagramSocket,
        addr: InetAddress,
        port: Int,
        community: String,
        prefixOid: String,
        onTimeout: (() -> Unit)? = null,
        nextId: () -> Int
    ): Map<Int, String> {
        val result = linkedMapOf<Int, String>()
        var currentOid = prefixOid
        val prefixDot = "$prefixOid."
        val buf = ByteArray(2048)
        for (step in 0 until 24) {
            currentCoroutineContext().ensureActive()
            val reqId = nextId()
            val pkt = buildSnmpGetNextPacket(requestId = reqId, oids = listOf(currentOid), community = community, version = 0)
            socket.send(DatagramPacket(pkt, pkt.size, addr, port))
            val deadline = System.currentTimeMillis() + socket.soTimeout.coerceAtLeast(1)
            val parsed = run {
                var matched: SnmpResponse? = null
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0L) {
                        onTimeout?.invoke()
                        break
                    }
                    socket.soTimeout = remaining.toInt().coerceAtLeast(1)
                    val respPkt = DatagramPacket(buf, buf.size)
                    val candidate = try {
                        socket.receive(respPkt)
                        if (respPkt.address != addr) continue
                        parseSnmpGetResponse(respPkt.data, respPkt.length)
                    } catch (_: SocketTimeoutException) {
                        onTimeout?.invoke()
                        break
                    } ?: continue
                    if (candidate.requestId == reqId) {
                        matched = candidate
                        break
                    }
                }
                matched
            } ?: break
            if (parsed.errorStatus != 0) break
            val vb = parsed.varBinds.firstOrNull() ?: break
            if (!vb.oid.startsWith(prefixDot) || vb.oid == currentOid) break
            val idx = vb.oid.removePrefix(prefixDot).substringAfterLast('.').toIntOrNull()
                ?: vb.oid.removePrefix(prefixDot).toIntOrNull()
            if (idx != null) {
                result[idx] = vb.value
            }
            currentOid = vb.oid
        }
        return result
    }

    internal fun parseInkSuppliesFromMib(
        names: Map<Int, String>,
        maxCapacities: Map<Int, Int>,
        levels: Map<Int, Int>
    ): List<InkSupply> {
        val indices = (names.keys + levels.keys + maxCapacities.keys).toSortedSet()
        return indices.mapNotNull { idx ->
            val rawName = names[idx]?.trim().orEmpty()
            val cur = levels[idx] ?: return@mapNotNull null
            val maxCap = maxCapacities[idx] ?: 100
            val pct = when {
                maxCap > 0 && cur >= 0 -> ((cur * 100.0) / maxCap).toInt().coerceIn(0, 100)
                cur == -3 -> 50 // RFC 3805: other/someRemaining
                else -> -1
            }
            val label = rawName.ifBlank { "Ink #$idx" }
            InkSupply(name = label, colorHex = inferInkColorHex(label), levelPercent = pct)
        }
    }

    /**
     * Queries RFC 3805 Printer-MIB diagnostics (`prtMarkerLifeCount`, `prtGeneralSerialNumber`,
     * and `prtAlertDescription` table) over UDP 161.
     */
    suspend fun queryPrinterDiagnostics(
        host: String,
        port: Int = SNMP_PORT,
        community: String = "public",
        timeoutMs: Int = 1000
    ): SnmpPrinterDiagnostics = withContext(Dispatchers.IO) {
        if (host.isBlank()) return@withContext SnmpPrinterDiagnostics(null, emptyList(), null)
        try {
            val addr = InetAddress.getByName(host)
            val clampedTimeout = timeoutMs.coerceIn(250, 2000)
            var nextReqId = (System.nanoTime() and 0x1FFFFFFF).toInt().coerceAtLeast(1)
            val diagOids = listOf(OID_PRT_LIFE_COUNT, OID_PRT_SERIAL_NUMBER)
            DatagramSocket().use { socket ->
                socket.soTimeout = clampedTimeout
                val varBinds = queryScalarOidsWithFallback(
                    socket = socket,
                    addr = addr,
                    port = port,
                    community = community,
                    oids = diagOids,
                    timeoutMs = clampedTimeout,
                    nextId = { nextReqId++ }
                )
                currentCoroutineContext().ensureActive()
                socket.soTimeout = clampedTimeout
                val alerts = walkIntIndexedSubtree(
                    socket = socket,
                    addr = addr,
                    port = port,
                    community = community,
                    prefixOid = OID_PRT_ALERT_DESC_PREFIX,
                    nextId = { nextReqId++ }
                )
                parseDiagnostics(varBinds, alerts)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            SnmpPrinterDiagnostics(null, emptyList(), null)
        }
    }

    private suspend fun queryScalarOidsWithFallback(
        socket: DatagramSocket,
        addr: InetAddress,
        port: Int,
        community: String,
        oids: List<String>,
        timeoutMs: Int,
        nextId: () -> Int
    ): List<SnmpVarBind> {
        var currentOids = oids
        val deadline = System.currentTimeMillis() + timeoutMs
        val buf = ByteArray(2048)
        var sendNext = true
        var reqId = 0
        var attempts = 0

        while (attempts <= oids.size && currentOids.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0L) break

            if (sendNext) {
                reqId = nextId()
                val pkt = buildSnmpGetPacket(
                    requestId = reqId,
                    community = community,
                    oids = currentOids,
                    version = 0
                )
                socket.send(DatagramPacket(pkt, pkt.size, addr, port))
                sendNext = false
                attempts++
            }

            socket.soTimeout = remaining.toInt().coerceAtLeast(1)
            val respPkt = DatagramPacket(buf, buf.size)
            val parsed = try {
                socket.receive(respPkt)
                parseSnmpGetResponse(respPkt.data, respPkt.length)
            } catch (_: SocketTimeoutException) {
                return emptyList()
            } ?: continue

            if (parsed.requestId != reqId) continue

            if (parsed.errorStatus == 2) {
                val reduced = if (parsed.errorIndex in 1..currentOids.size) {
                    currentOids.filterIndexed { idx, _ -> idx != parsed.errorIndex - 1 }
                } else {
                    emptyList()
                }
                if (reduced.isEmpty()) return emptyList()
                currentOids = reduced
                sendNext = true
                continue
            }

            return if (parsed.errorStatus == 0) parsed.varBinds else emptyList()
        }
        return emptyList()
    }

    internal fun parseDiagnostics(
        varBinds: List<SnmpVarBind>,
        alerts: Map<Int, String>
    ): SnmpPrinterDiagnostics {
        val byOid = varBinds.associate { it.oid to it.value }
        val totalPageCount = byOid[OID_PRT_LIFE_COUNT]
            ?.trim()
            ?.toIntOrNull()
            ?.takeIf { it >= 0 }
        val serialNumber = byOid[OID_PRT_SERIAL_NUMBER]
            ?.trim { it <= ' ' || it == '\u0000' }
            ?.takeIf { it.isNotBlank() }
        val alertMessages = alerts.toSortedMap()
            .values
            .map { it.trim { ch -> ch <= ' ' || ch == '\u0000' } }
            .filter { it.isNotBlank() }
            .distinct()
        return SnmpPrinterDiagnostics(
            totalPageCount = totalPageCount,
            alertMessages = alertMessages,
            serialNumber = serialNumber
        )
    }

    private fun inferInkColorHex(name: String): Long? {
        val lower = name.lowercase()
        return when {
            "light cyan" in lower || "lc" == lower -> 0xFF56CFE1L
            "light magenta" in lower || "lm" == lower -> 0xFFF472B6L
            "cyan" in lower || lower == "c" -> 0xFF0096C7L
            "magenta" in lower || lower == "m" -> 0xFFC9186BL
            "yellow" in lower || lower == "y" -> 0xFFEAB308L
            "black" in lower || "bk" in lower || lower == "k" -> 0xFF1F1D1BL
            "gray" in lower || "grey" in lower -> 0xFF71717AL
            else -> null
        }
    }

    private fun collectBroadcastAddresses(): List<InetAddress> {
        val addrs = linkedSetOf<InetAddress>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (ifaceAddr in iface.interfaceAddresses) {
                    if (ifaceAddr.address is Inet4Address) {
                        ifaceAddr.broadcast?.let { addrs.add(it) }
                    }
                }
            }
        }
        addrs.add(InetAddress.getByName("255.255.255.255"))
        return addrs.toList()
    }

    fun buildSnmpGetPacket(
        requestId: Int,
        community: String = "public",
        oids: List<String> = DEFAULT_PROBE_OIDS,
        version: Int = 0,
        pduTag: Int = 0xA0
    ): ByteArray {
        val varBindListContent = ByteArrayOutputStream()
        for (oid in oids) {
            val oidTlv = encodeTlv(0x06, encodeOid(oid))
            val nullTlv = byteArrayOf(0x05, 0x00)
            val varBind = encodeTlv(0x30, oidTlv + nullTlv)
            varBindListContent.write(varBind)
        }
        val varBindList = encodeTlv(0x30, varBindListContent.toByteArray())

        val pduBody = ByteArrayOutputStream().apply {
            write(encodeTlv(0x02, encodeIntegerBytes(requestId)))
            write(encodeTlv(0x02, byteArrayOf(0x00))) // error-status = 0
            write(encodeTlv(0x02, byteArrayOf(0x00))) // error-index = 0
            write(varBindList)
        }.toByteArray()
        val requestPdu = encodeTlv(pduTag, pduBody)

        val messageBody = ByteArrayOutputStream().apply {
            write(encodeTlv(0x02, encodeIntegerBytes(version)))
            write(encodeTlv(0x04, community.toByteArray(StandardCharsets.US_ASCII)))
            write(requestPdu)
        }.toByteArray()

        return encodeTlv(0x30, messageBody)
    }

    fun buildSnmpGetNextPacket(
        requestId: Int,
        community: String = "public",
        oids: List<String>,
        version: Int = 0
    ): ByteArray = buildSnmpGetPacket(
        requestId = requestId,
        community = community,
        oids = oids,
        version = version,
        pduTag = 0xA1
    )

    fun parseSnmpGetResponse(data: ByteArray, length: Int = data.size): SnmpResponse? {
        if (length <= 0 || length > data.size) return null
        val reader = BerReader(data, 0, length)
        val msg = reader.readTlv(0x30) ?: return null
        val version = msg.readInt() ?: return null
        if (version != 0 && version != 1) return null
        msg.readTlv(0x04) ?: return null // community

        val pdu = msg.readTlv(0xA2) ?: return null // GetResponse-PDU
        val requestId = pdu.readInt() ?: return null
        val errorStatus = pdu.readInt() ?: return null
        val errorIndex = pdu.readInt() ?: return null

        val varBindList = pdu.readTlv(0x30) ?: return null
        val binds = mutableListOf<SnmpVarBind>()
        while (varBindList.hasRemaining()) {
            val vb = varBindList.readTlv(0x30) ?: break
            val oidBytes = vb.readRawValue(0x06) ?: break
            val oid = decodeOid(oidBytes) ?: continue
            val valueStr = vb.readAnyValueAsString()
            if (valueStr != null) {
                binds += SnmpVarBind(oid, valueStr)
            }
        }
        return SnmpResponse(requestId, errorStatus, binds, errorIndex)
    }

    internal fun encodeOid(oid: String): ByteArray {
        val parts = oid.split('.').map { it.toInt() }
        require(parts.size >= 2) { "Invalid OID: $oid" }
        require(parts[0] in 0..2 && parts[1] >= 0 && (parts[0] == 2 || parts[1] < 40)) { "Invalid OID root arcs: $oid" }
        require(parts.all { it >= 0 }) { "Negative OID arc: $oid" }
        val out = ByteArrayOutputStream()
        out.write(parts[0] * 40 + parts[1])
        for (i in 2 until parts.size) {
            writeBase128(out, parts[i])
        }
        return out.toByteArray()
    }

    private fun writeBase128(out: ByteArrayOutputStream, value: Int) {
        if (value == 0) {
            out.write(0)
            return
        }
        val stack = IntArray(6)
        var n = 0
        var v = value
        while (v > 0) {
            stack[n++] = v and 0x7F
            v = v ushr 7
        }
        for (i in n - 1 downTo 0) {
            val b = if (i > 0) stack[i] or 0x80 else stack[i]
            out.write(b)
        }
    }

    internal fun decodeOid(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        val first = bytes[0].toInt() and 0xFF
        val sb = StringBuilder()
        if (first >= 80) {
            sb.append(2).append('.').append(first - 80)
        } else {
            sb.append(first / 40).append('.').append(first % 40)
        }
        var current = 0L
        var inArc = false
        for (i in 1 until bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            current = (current shl 7) or (b and 0x7F).toLong()
            inArc = true
            if ((b and 0x80) == 0) {
                sb.append('.').append(current)
                current = 0L
                inArc = false
            }
        }
        return if (inArc) null else sb.toString()
    }

    private fun encodeIntegerBytes(value: Int): ByteArray {
        val raw = byteArrayOf(
            ((value ushr 24) and 0xFF).toByte(),
            ((value ushr 16) and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte(),
            (value and 0xFF).toByte()
        )
        var start = 0
        while (start < 3) {
            val b0 = raw[start].toInt() and 0xFF
            val b1 = raw[start + 1].toInt() and 0xFF
            if ((b0 == 0x00 && (b1 and 0x80) == 0) || (b0 == 0xFF && (b1 and 0x80) != 0)) {
                start++
            } else {
                break
            }
        }
        return raw.copyOfRange(start, 4)
    }

    private fun encodeTlv(tag: Int, value: ByteArray): ByteArray {
        val len = value.size
        val header = when {
            len < 128 -> byteArrayOf(tag.toByte(), len.toByte())
            len <= 0xFF -> byteArrayOf(tag.toByte(), 0x81.toByte(), len.toByte())
            else -> byteArrayOf(tag.toByte(), 0x82.toByte(), ((len ushr 8) and 0xFF).toByte(), (len and 0xFF).toByte())
        }
        return header + value
    }

    private class BerReader(private val buf: ByteArray, private var pos: Int, private val end: Int) {
        fun hasRemaining(): Boolean = pos < end

        fun readTlv(expectedTag: Int): BerReader? {
            if (pos >= end) return null
            val tag = buf[pos++].toInt() and 0xFF
            if (tag != expectedTag) return null
            val len = readLength() ?: return null
            if (len < 0 || pos + len > end) return null
            val slice = BerReader(buf, pos, pos + len)
            pos += len
            return slice
        }

        fun readRawValue(expectedTag: Int): ByteArray? {
            if (pos >= end) return null
            val tag = buf[pos++].toInt() and 0xFF
            if (tag != expectedTag) return null
            val len = readLength() ?: return null
            if (len < 0 || pos + len > end) return null
            val out = buf.copyOfRange(pos, pos + len)
            pos += len
            return out
        }

        fun readInt(): Int? {
            val bytes = readRawValue(0x02) ?: return null
            if (bytes.isEmpty() || bytes.size > 4) return null
            var result = if ((bytes[0].toInt() and 0x80) != 0) -1 else 0
            for (b in bytes) {
                result = (result shl 8) or (b.toInt() and 0xFF)
            }
            return result
        }

        fun readAnyValueAsString(): String? {
            if (pos >= end) return null
            val tag = buf[pos++].toInt() and 0xFF
            val len = readLength() ?: return null
            if (len < 0 || pos + len > end) return null
            val slice = buf.copyOfRange(pos, pos + len)
            pos += len
            return when (tag) {
                0x04 -> String(slice, StandardCharsets.UTF_8).trimEnd('\u0000')
                0x02 -> {
                    if (slice.isEmpty()) return null
                    var v = if ((slice[0].toInt() and 0x80) != 0) -1L else 0L
                    for (b in slice) v = (v shl 8) or (b.toInt() and 0xFF).toLong()
                    v.toString()
                }
                0x41, 0x42, 0x43 -> {
                    var v = 0L
                    for (b in slice) v = (v shl 8) or (b.toInt() and 0xFF).toLong()
                    v.toString()
                }
                0x06 -> decodeOid(slice)
                0x05, 0x80, 0x81, 0x82 -> null // NULL / noSuchObject / noSuchInstance / endOfMibView
                else -> String(slice, StandardCharsets.UTF_8).trimEnd('\u0000')
            }
        }

        private fun readLength(): Int? {
            if (pos >= end) return null
            val first = buf[pos++].toInt() and 0xFF
            if ((first and 0x80) == 0) return first
            val count = first and 0x7F
            if (count == 0 || count > 3 || pos + count > end) return null
            var len = 0
            repeat(count) {
                len = (len shl 8) or (buf[pos++].toInt() and 0xFF)
            }
            return len
        }
    }
}
