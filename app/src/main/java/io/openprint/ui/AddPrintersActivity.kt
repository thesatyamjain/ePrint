package io.openprint.ui

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.openprint.engine.discovery.PrinterStore
import io.openprint.engine.discovery.SnmpDiscovery
import io.openprint.engine.ipp.IppClient
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.PrinterTransport
import io.openprint.ui.theme.OpenPrintTheme
import io.openprint.ui.theme.StudioHaptics
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.enableStudioEdgeToEdge
import io.openprint.ui.theme.pressDamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

/**
 * Design Read: Architectural studio diagnostic canvas with segmented pill controls,
 * responsive telemetry sweep animation, and structured capability telemetry cards.
 *
 * Allows manual IP/hostname entry and live SNMP/IPP probe verification from both
 * the System Print dialog (addPrintersActivity) and OpenPrint Studio.
 */
class AddPrintersActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableStudioEdgeToEdge()
        setContent {
            OpenPrintTheme {
                AddPrinterScreen(
                    onBack = { finish() },
                    onSaved = {
                        setResult(Activity.RESULT_OK)
                        finish()
                    }
                )
            }
        }
    }

    private data class ProbeDiagnosticResult(
        val success: Boolean,
        val summaryTitle: String,
        val attemptedHost: String,
        val attemptedPort: Int,
        val makeAndModel: String? = null,
        val protocolDetails: String? = null,
        val formats: List<String> = emptyList(),
        val hardwareFeatures: String? = null,
        val errorMessage: String? = null
    )

    private enum class ProtocolOption(val title: String) {
        IPP_RECOMMENDED("IPP (Recommended)"),
        RAW_9100("Raw 9100 / JetDirect"),
        LPR_LPD("LPR / LPD")
    }

    @Composable
    private fun AddPrinterScreen(onBack: () -> Unit, onSaved: () -> Unit) {
        val scope = rememberCoroutineScope()
        val haptic = LocalHapticFeedback.current
        val focusManager = LocalFocusManager.current

        var selectedProtocol by rememberSaveable { mutableStateOf(ProtocolOption.IPP_RECOMMENDED) }
        var host by rememberSaveable { mutableStateOf("") }
        var transport by rememberSaveable { mutableStateOf(PrinterTransport.IPP) }
        var portText by rememberSaveable { mutableStateOf("631") }
        var resourcePath by rememberSaveable { mutableStateOf("/ipp/print") }
        var customName by rememberSaveable { mutableStateOf("") }

        var probing by remember { mutableStateOf(false) }
        var probeJob by remember { mutableStateOf<Job?>(null) }
        var diagnosticResult by remember { mutableStateOf<ProbeDiagnosticResult?>(null) }
        var hostError by rememberSaveable { mutableStateOf<String?>(null) }
        var savedList by remember { mutableStateOf(PrinterStore.loadManualPrinters(this@AddPrintersActivity)) }

        val portInvalid = portText.isNotEmpty() && validatePort(portText, transport) == null

        fun syncProtocolSelection(newOption: ProtocolOption) {
            StudioHaptics.tick(haptic)
            selectedProtocol = newOption
            when (newOption) {
                ProtocolOption.IPP_RECOMMENDED -> {
                    transport = PrinterTransport.IPP
                    portText = "631"
                    resourcePath = "/ipp/print"
                }
                ProtocolOption.RAW_9100 -> {
                    transport = PrinterTransport.RAW_ESCPR
                    portText = "9100"
                    resourcePath = ""
                }
                ProtocolOption.LPR_LPD -> {
                    transport = PrinterTransport.RAW_ESCPR
                    portText = "515"
                    resourcePath = "raw"
                }
            }
            diagnosticResult = null
        }

        fun resolveValidatedInputs(): Triple<String, Int, String>? {
            val parsed = parsePrinterInput(host, portText, resourcePath, transport)
            host = parsed.host
            portText = parsed.portText
            resourcePath = parsed.resourcePath
            transport = parsed.transport

            val cleanHost = validateHost(parsed.host)
            if (cleanHost == null) {
                hostError = "Enter a valid IPv4, IPv6, or hostname"
                return null
            }
            hostError = null
            val validPort = validatePort(parsed.portText, parsed.transport) ?: return null
            val cleanPath = normalizePath(parsed.resourcePath)
            return Triple(cleanHost, validPort, cleanPath)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioPalette.PaperCanvas)
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Back Button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                    .pressDamp()
                    .clickable(role = Role.Button) {
                        StudioHaptics.tick(haptic)
                        onBack()
                    }
                    .padding(horizontal = 4.dp, vertical = 8.dp)
            ) {
                StudioIcons.Chevron(tint = StudioPalette.InkPrimary, pointRight = false, size = 18.dp)
                Text(
                    text = "Back",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioPalette.InkPrimary
                )
            }

            // Screen Header
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Add Network Printer",
                    style = MaterialTheme.typography.headlineLarge,
                    color = StudioPalette.InkPrimary
                )
                Text(
                    text = "Connect to a printer manually using its IP address or local network name.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioPalette.InkMuted
                )
            }

            // Main Setup Card
            Surface(
                shape = RoundedCornerShape(StudioPalette.CardRadius),
                color = StudioPalette.SheetSurface,
                border = BorderStroke(1.dp, StudioPalette.Hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Protocol Segmented Pill Selector
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Printing Protocol",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioPalette.InkPrimary
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ProtocolOption.entries.forEach { option ->
                                val selected = selectedProtocol == option
                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.ControlRadius - 2.dp),
                                    color = if (selected) StudioPalette.SheetSurface else Color.Transparent,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) StudioPalette.AccentPress.copy(alpha = 0.5f) else Color.Transparent
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(StudioPalette.ControlRadius - 2.dp))
                                        .pressDamp()
                                        .clickable(role = Role.Tab) {
                                            syncProtocolSelection(option)
                                        }
                                ) {
                                    Text(
                                        text = option.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) StudioPalette.AccentPressInk else StudioPalette.InkMuted,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp, horizontal = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = StudioPalette.Hairline)

                    // Grouped Inputs Section
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // IP Address or Hostname Input
                        OutlinedTextField(
                            value = host,
                            onValueChange = { raw ->
                                val clean = raw.replace("\n", "").replace("\r", "")
                                if (clean.contains("://")) {
                                    val parsed = parsePrinterInput(clean, portText, resourcePath, transport)
                                    host = parsed.host
                                    portText = parsed.portText
                                    resourcePath = parsed.resourcePath
                                    transport = parsed.transport
                                    selectedProtocol = when (parsed.transport) {
                                        PrinterTransport.RAW_ESCPR -> if (parsed.portText == "515") ProtocolOption.LPR_LPD else ProtocolOption.RAW_9100
                                        else -> ProtocolOption.IPP_RECOMMENDED
                                    }
                                } else {
                                    host = clean
                                }
                                hostError = null
                                diagnosticResult = null
                            },
                            label = { Text("IP Address or Hostname") },
                            placeholder = { Text("192.168.1.50 or printer.local") },
                            isError = hostError != null,
                            supportingText = hostError?.let { msg -> { Text(msg) } },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next
                            ),
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = StudioPalette.AccentPress,
                                unfocusedBorderColor = StudioPalette.Hairline,
                                focusedLabelColor = StudioPalette.AccentPress,
                                unfocusedLabelColor = StudioPalette.InkMuted
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Port & Queue/Resource Path Input Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = portText,
                                onValueChange = {
                                    portText = it.filter(Char::isDigit).take(5)
                                    diagnosticResult = null
                                },
                                label = { Text("Port") },
                                isError = portInvalid,
                                supportingText = if (portInvalid) {
                                    { Text("1–65535") }
                                } else {
                                    null
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = StudioPalette.AccentPress,
                                    unfocusedBorderColor = StudioPalette.Hairline,
                                    focusedLabelColor = StudioPalette.AccentPress,
                                    unfocusedLabelColor = StudioPalette.InkMuted
                                ),
                                modifier = Modifier.weight(0.35f)
                            )

                            OutlinedTextField(
                                value = resourcePath,
                                onValueChange = {
                                    resourcePath = it.replace("\n", "").replace("\r", "")
                                    diagnosticResult = null
                                },
                                label = {
                                    Text(
                                        if (selectedProtocol == ProtocolOption.LPR_LPD) "Queue / Service"
                                        else "Printer Path (e.g. /ipp/print)"
                                    )
                                },
                                placeholder = {
                                    Text(
                                        if (selectedProtocol == ProtocolOption.LPR_LPD) "raw or lp"
                                        else "/ipp/print"
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = StudioPalette.AccentPress,
                                    unfocusedBorderColor = StudioPalette.Hairline,
                                    focusedLabelColor = StudioPalette.AccentPress,
                                    unfocusedLabelColor = StudioPalette.InkMuted
                                ),
                                modifier = Modifier.weight(0.65f)
                            )
                        }

                        // Display Name Input
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it.replace("\n", "").replace("\r", "") },
                            label = { Text("Display Name (optional)") },
                            placeholder = { Text("Studio EcoTank 3850") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = StudioPalette.AccentPress,
                                unfocusedBorderColor = StudioPalette.Hairline,
                                focusedLabelColor = StudioPalette.AccentPress,
                                unfocusedLabelColor = StudioPalette.InkMuted
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Live Diagnostic Result Card
                    if (diagnosticResult != null) {
                        DiagnosticResultCard(result = diagnosticResult!!)
                    }

                    // Action Buttons (Live Probe & Save)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Live Probe Button with Sweep/Pulse Animation
                        ProbeButton(
                            probing = probing,
                            enabled = host.isNotBlank() && !portInvalid && !probing,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (probing) return@ProbeButton
                                val validated = resolveValidatedInputs() ?: return@ProbeButton
                                val (cleanHost, port, cleanPath) = validated
                                val activeTransport = transport
                                focusManager.clearFocus()
                                StudioHaptics.tick(haptic)
                                probing = true
                                diagnosticResult = null
                                probeJob?.cancel()
                                probeJob = scope.launch {
                                    try {
                                        val candidate = DiscoveredPrinter(
                                            id = "manual:$cleanHost:$port:${activeTransport.name}",
                                            name = customName.trim().ifBlank { cleanHost },
                                            host = cleanHost,
                                            port = port,
                                            resourcePath = cleanPath,
                                            transport = activeTransport,
                                            discoverySource = "Saved"
                                        )

                                        if (activeTransport == PrinterTransport.RAW_ESCPR) {
                                            val reachable = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    Socket().use { s -> s.connect(InetSocketAddress(cleanHost, port), 2500) }
                                                }.isSuccess
                                            }
                                            val snmp = runCatching { SnmpDiscovery.queryHost(cleanHost) }.getOrNull()
                                            if (snmp != null && customName.isBlank()) {
                                                customName = snmp.name
                                            }
                                            if (reachable) {
                                                StudioHaptics.impact(haptic)
                                                val model = snmp?.makeAndModel?.takeIf { it.isNotBlank() } ?: "Direct Socket Target"
                                                diagnosticResult = ProbeDiagnosticResult(
                                                    success = true,
                                                    summaryTitle = "TCP Port $port Reachable",
                                                    attemptedHost = cleanHost,
                                                    attemptedPort = port,
                                                    makeAndModel = model,
                                                    protocolDetails = "Raw TCP Byte Stream (Port $port)",
                                                    hardwareFeatures = if (snmp != null) "SNMP verified • Direct hardware stream" else "Port open and accepting stream"
                                                )
                                            } else {
                                                diagnosticResult = ProbeDiagnosticResult(
                                                    success = false,
                                                    summaryTitle = "Port Unreachable",
                                                    attemptedHost = cleanHost,
                                                    attemptedPort = port,
                                                    errorMessage = "Could not establish TCP socket connection to $cleanHost:$port within 2500ms."
                                                )
                                            }
                                        } else {
                                            val caps = IppClient.getCapabilities(candidate).getOrNull()
                                            if (caps != null) {
                                                StudioHaptics.impact(haptic)
                                                if (customName.isBlank()) {
                                                    customName = caps.printerName.ifBlank { caps.makeAndModel }.ifBlank { cleanHost }
                                                }
                                                val ippVer = caps.ippVersionsSupported.firstOrNull()?.let { "IPP $it" } ?: "IPP 2.0"
                                                val features = buildList {
                                                    if (caps.colorSupported) add("Color")
                                                    if (caps.duplexSupported) add("Auto-Duplex")
                                                    add("${caps.maxCopies} max copies")
                                                }.joinToString(" • ")

                                                diagnosticResult = ProbeDiagnosticResult(
                                                    success = true,
                                                    summaryTitle = "Verified Driverless IPP Endpoint",
                                                    attemptedHost = cleanHost,
                                                    attemptedPort = port,
                                                    makeAndModel = caps.makeAndModel.ifBlank { caps.printerName }.ifBlank { cleanHost },
                                                    protocolDetails = "$ippVer • ${candidate.ippHttpUrl()}",
                                                    formats = caps.documentFormatsSupported.take(4),
                                                    hardwareFeatures = features
                                                )
                                            } else {
                                                diagnosticResult = ProbeDiagnosticResult(
                                                    success = false,
                                                    summaryTitle = "IPP Probe Failed",
                                                    attemptedHost = cleanHost,
                                                    attemptedPort = port,
                                                    errorMessage = "No valid IPP response received at ${candidate.ippHttpUrl()}. Verify that IPP printing is enabled in the printer's network settings."
                                                )
                                            }
                                        }
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (t: Throwable) {
                                        diagnosticResult = ProbeDiagnosticResult(
                                            success = false,
                                            summaryTitle = "Connection Error",
                                            attemptedHost = cleanHost,
                                            attemptedPort = port,
                                            errorMessage = t.message ?: "Network probe encountered an unexpected error."
                                        )
                                    } finally {
                                        probing = false
                                    }
                                }
                            }
                        )

                        // Save Printer Button
                        Button(
                            onClick = {
                                val validated = resolveValidatedInputs() ?: return@Button
                                val (cleanHost, port, cleanPath) = validated
                                val displayName = customName.trim().ifBlank { "Printer ($cleanHost)" }
                                val printer = DiscoveredPrinter(
                                    id = "manual:$cleanHost:$port:${transport.name}",
                                    name = displayName,
                                    host = cleanHost,
                                    port = port,
                                    resourcePath = cleanPath,
                                    transport = transport,
                                    discoverySource = "Saved"
                                )
                                StudioHaptics.impact(haptic)
                                PrinterStore.saveManualPrinter(this@AddPrintersActivity, printer)
                                savedList = PrinterStore.loadManualPrinters(this@AddPrintersActivity)
                                onSaved()
                            },
                            enabled = host.isNotBlank() && !portInvalid,
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioPalette.AccentPress,
                                disabledContainerColor = StudioPalette.Hairline,
                                disabledContentColor = StudioPalette.InkMuted
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .pressDamp()
                        ) {
                            Text(
                                text = "Save Printer",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Saved LAN Printers Inset List
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Saved LAN Printers",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = StudioPalette.InkPrimary
                )

                if (savedList.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.CardRadius),
                        color = StudioPalette.SheetSurface,
                        border = BorderStroke(1.dp, StudioPalette.Hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                StudioIcons.Printer(tint = StudioPalette.InkMuted, size = 24.dp)
                            }
                            Text(
                                text = "No Manually Added Printers",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioPalette.InkPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Printers discovered automatically on your Wi-Fi network appear directly on the main studio screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioPalette.InkMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    savedList.forEach { saved ->
                        Surface(
                            shape = RoundedCornerShape(StudioPalette.CardRadius),
                            color = StudioPalette.SheetSurface,
                            border = BorderStroke(1.dp, StudioPalette.Hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.BadgeRadius)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        StudioIcons.Printer(tint = StudioPalette.InkPrimary, size = 18.dp)
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = saved.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = StudioPalette.InkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatHostPort(saved.host, saved.port)} • ${saved.transport.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StudioPalette.InkMuted
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = StudioPalette.AlertVenetianSoft,
                                    border = BorderStroke(1.dp, StudioPalette.AlertVenetian.copy(alpha = 0.3f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .pressDamp()
                                        .clickable(role = Role.Button) {
                                            StudioHaptics.tick(haptic)
                                            PrinterStore.removeManualPrinter(this@AddPrintersActivity, saved)
                                            savedList = PrinterStore.loadManualPrinters(this@AddPrintersActivity)
                                        }
                                ) {
                                    Text(
                                        text = "Remove",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = StudioPalette.AlertVenetian,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    @Composable
    private fun ProbeButton(
        probing: Boolean,
        enabled: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "probeSweep")
        val sweepAlpha by infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(650, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sweepAlpha"
        )

        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(StudioPalette.ControlRadius),
            border = BorderStroke(
                1.dp,
                if (probing) StudioPalette.AccentPress.copy(alpha = sweepAlpha) else StudioPalette.Hairline
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = StudioPalette.InkPrimary,
                disabledContentColor = StudioPalette.InkSubtle
            ),
            modifier = modifier.pressDamp()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (probing) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(StudioPalette.AccentPress.copy(alpha = sweepAlpha), CircleShape)
                    )
                    Text(
                        text = "Probing...",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                } else {
                    StudioIcons.RadarScan(tint = StudioPalette.InkPrimary, size = 16.dp)
                    Text(
                        text = "Test Connection",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }

    @Composable
    private fun DiagnosticResultCard(result: ProbeDiagnosticResult) {
        val containerColor = if (result.success) StudioPalette.ReadyPineSoft else StudioPalette.AlertVenetianSoft
        val outlineColor = if (result.success) StudioPalette.ReadyPine.copy(alpha = 0.4f) else StudioPalette.AlertVenetian.copy(alpha = 0.4f)
        val primaryAccent = if (result.success) StudioPalette.ReadyPine else StudioPalette.AlertVenetian

        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = containerColor,
            border = BorderStroke(1.dp, outlineColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(primaryAccent.copy(alpha = 0.15f), RoundedCornerShape(StudioPalette.BadgeRadius)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (result.success) {
                            StudioIcons.Checkmark(tint = primaryAccent, size = 16.dp)
                        } else {
                            StudioIcons.AlertTriangle(tint = primaryAccent, size = 16.dp)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = result.summaryTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = primaryAccent
                        )
                        Text(
                            text = "${result.attemptedHost}:${result.attemptedPort}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                    }
                }

                HorizontalDivider(color = outlineColor)

                if (result.success) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!result.makeAndModel.isNullOrBlank()) {
                            DiagnosticMetricRow(label = "Hardware Model", value = result.makeAndModel)
                        }
                        if (!result.protocolDetails.isNullOrBlank()) {
                            DiagnosticMetricRow(label = "Protocol Details", value = result.protocolDetails)
                        }
                        if (result.formats.isNotEmpty()) {
                            DiagnosticMetricRow(label = "Supported Formats", value = result.formats.joinToString(", "))
                        }
                        if (!result.hardwareFeatures.isNullOrBlank()) {
                            DiagnosticMetricRow(label = "Capabilities", value = result.hardwareFeatures)
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!result.errorMessage.isNullOrBlank()) {
                            Text(
                                text = result.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioPalette.InkPrimary
                            )
                        }

                        Text(
                            text = "Troubleshooting Checklist:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = primaryAccent
                        )

                        DiagnosticHintItem("Verify the printer is powered on and joined to this Wi-Fi network.")
                        DiagnosticHintItem("Check that your Android device is on the same local subnet (no AP isolation).")
                        DiagnosticHintItem("Ensure port ${result.attemptedPort} is open and not blocked by local router rules.")
                        DiagnosticHintItem("If using a .local name, try the numeric IPv4 address directly.")
                    }
                }
            }
        }
    }

    @Composable
    private fun DiagnosticMetricRow(label: String, value: String) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = StudioPalette.InkMuted,
                modifier = Modifier.weight(0.38f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = StudioPalette.InkPrimary,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.62f)
            )
        }
    }

    @Composable
    private fun DiagnosticHintItem(hint: String) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(5.dp)
                    .background(StudioPalette.AlertVenetian, CircleShape)
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = StudioPalette.InkMuted
            )
        }
    }

    companion object {
        internal data class ParsedPrinterInput(
            val host: String,
            val portText: String,
            val resourcePath: String,
            val transport: PrinterTransport
        )

        internal fun defaultPortFor(transport: PrinterTransport): Int = when (transport) {
            PrinterTransport.IPP -> 631
            PrinterTransport.IPPS -> 443
            PrinterTransport.RAW_ESCPR -> 9100
            PrinterTransport.USB_ESCPR -> 0
        }

        internal fun parsePrinterInput(
            rawHost: String,
            currentPort: String,
            currentPath: String,
            currentTransport: PrinterTransport
        ): ParsedPrinterInput {
            val trimmed = rawHost.trim()
            if (trimmed.contains("://")) {
                val uri = runCatching { URI(trimmed) }.getOrNull()
                val uriHost = uri?.host?.removePrefix("[")?.removeSuffix("]")
                if (!uriHost.isNullOrBlank()) {
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    val newTransport = when (scheme) {
                        "ipps", "https" -> PrinterTransport.IPPS
                        "ipp", "http" -> PrinterTransport.IPP
                        else -> currentTransport
                    }
                    val newPort = if (uri.port in 1..65535) {
                        uri.port.toString()
                    } else {
                        defaultPortFor(newTransport).toString()
                    }
                    val rawPath = uri.rawPath.orEmpty()
                    val newPath = if (rawPath.isNotBlank() && (rawPath != "/" || currentPath.isBlank())) {
                        rawPath
                    } else {
                        currentPath.ifBlank { "/ipp/print" }
                    }
                    return ParsedPrinterInput(uriHost, newPort, newPath, newTransport)
                }
            }

            // Bracketed IPv6 literal, optionally with :port (e.g. "[fe80::1]:631" or "[2001:db8::1]")
            if (trimmed.startsWith("[")) {
                val closeIdx = trimmed.indexOf(']')
                if (closeIdx > 1) {
                    val innerHost = trimmed.substring(1, closeIdx)
                    val suffix = trimmed.substring(closeIdx + 1)
                    if (suffix.isEmpty()) {
                        return ParsedPrinterInput(innerHost, currentPort, currentPath, currentTransport)
                    }
                    if (suffix.startsWith(":") && suffix.length > 1 && suffix.substring(1).all(Char::isDigit)) {
                        return ParsedPrinterInput(innerHost, suffix.substring(1), currentPath, currentTransport)
                    }
                }
            }

            // Single-colon host:port (do not split bare IPv6 which has >= 2 colons)
            if (trimmed.count { it == ':' } == 1) {
                val sep = trimmed.indexOf(':')
                val hostPart = trimmed.substring(0, sep)
                val portPart = trimmed.substring(sep + 1)
                if (hostPart.isNotBlank() && portPart.isNotEmpty() && portPart.all(Char::isDigit)) {
                    return ParsedPrinterInput(hostPart, portPart, currentPath, currentTransport)
                }
            }

            return ParsedPrinterInput(trimmed, currentPort, currentPath, currentTransport)
        }

        internal fun validateHost(rawHost: String): String? {
            var h = rawHost.trim()
            if (h.startsWith("[") && h.endsWith("]") && h.length > 2) {
                h = h.substring(1, h.length - 1).trim()
            }
            if (h.isEmpty() || h.length > 253) return null
            if (h.any { it.isWhitespace() || it.code < 0x20 || it in charArrayOf('|', '/', '\\', '?', '#', '@', '[', ']') }) {
                return null
            }
            if (h.count { it == ':' } == 1) return null
            return h
        }

        internal fun validatePort(portText: String, transport: PrinterTransport): Int? {
            val trimmed = portText.trim()
            if (trimmed.isEmpty()) return defaultPortFor(transport)
            val parsed = trimmed.toIntOrNull() ?: return null
            return parsed.takeIf { it in 1..65535 }
        }

        internal fun normalizePath(rawPath: String): String {
            val cleaned = rawPath.trim().replace('|', '/')
            if (cleaned.isEmpty()) return "/ipp/print"
            return if (cleaned.startsWith("/")) cleaned else "/$cleaned"
        }

        internal fun formatHostPort(host: String, port: Int): String {
            if (port <= 0) return host
            val hostPart = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
            return "$hostPart:$port"
        }
    }
}
