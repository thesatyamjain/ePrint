package io.openprint.ui

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import io.openprint.ui.theme.StudioBadgeTone
import io.openprint.ui.theme.StudioCard
import io.openprint.ui.theme.StudioEmptyState
import io.openprint.ui.theme.StudioHaptics
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioMotion
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.StudioPrimaryButton
import io.openprint.ui.theme.StudioSectionLabel
import io.openprint.ui.theme.StudioSpacing
import io.openprint.ui.theme.StudioStatusBadge
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.enableStudioEdgeToEdge
import io.openprint.ui.theme.isReducedMotion
import io.openprint.ui.theme.pressDamp
import io.openprint.ui.theme.tabular
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

/**
 * Design Read: Hardware-atelier network printer provisioning canvas with FlowRow protocol selector,
 * live SNMP/IPP diagnostic telemetry card, >=44dp touch targets, and light/dark WCAG AA contrast.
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

    private enum class ProtocolOption(val title: String, val badge: String) {
        IPP_RECOMMENDED("IPP", "631 • Recommended"),
        IPPS("IPPS", "443 • TLS"),
        RAW_9100("Raw 9100", "ESC/P-R"),
        RAW_PCL("Raw 9100", "PCL5"),
        RAW_PS("Raw 9100", "PostScript"),
        LPR_LPD("LPR / LPD", "515")
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun AddPrinterScreen(onBack: () -> Unit, onSaved: () -> Unit) {
        val scope = rememberCoroutineScope()
        val haptic = LocalHapticFeedback.current
        val focusManager = LocalFocusManager.current
        val palette = StudioPalette.current
        val reducedMotion = isReducedMotion()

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
        var printerPendingRemoval by remember { mutableStateOf<DiscoveredPrinter?>(null) }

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
                ProtocolOption.IPPS -> {
                    transport = PrinterTransport.IPPS
                    portText = "443"
                    resourcePath = "/ipp/print"
                }
                ProtocolOption.RAW_9100 -> {
                    transport = PrinterTransport.RAW_ESCPR
                    portText = "9100"
                    resourcePath = ""
                }
                ProtocolOption.RAW_PCL -> {
                    transport = PrinterTransport.RAW_PCL
                    portText = "9100"
                    resourcePath = ""
                }
                ProtocolOption.RAW_PS -> {
                    transport = PrinterTransport.RAW_POSTSCRIPT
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
                .background(palette.paperCanvas)
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = StudioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)
        ) {
            // Back Navigation (>=44dp touch target)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                    .bouncyClickable(role = Role.Button) { onBack() }
                    .padding(horizontal = StudioSpacing.sm, vertical = StudioSpacing.md)
            ) {
                StudioIcons.Chevron(tint = palette.inkPrimary, pointRight = false, size = 18.dp)
                Text(
                    text = "Back",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.inkPrimary
                )
            }

            // Screen Header
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.xs)) {
                Text(
                    text = "Add Network Printer",
                    style = MaterialTheme.typography.headlineLarge,
                    color = palette.inkPrimary
                )
                Text(
                    text = "Connect manually using a static IP address, hostname, or printer URI",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkMuted
                )
            }

            // Main Setup Card
            StudioCard(contentPadding = PaddingValues(StudioSpacing.lg)) {
                Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)) {
                    // Clean FlowRow Protocol Selector (>=44dp targets, zero truncation)
                    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)) {
                        StudioSectionLabel(text = "Printing Protocol")

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                        ) {
                            ProtocolOption.entries.forEach { option ->
                                ProtocolChip(
                                    title = option.title,
                                    badge = option.badge,
                                    selected = selectedProtocol == option,
                                    onClick = { syncProtocolSelection(option) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = palette.hairline)

                    // Network Endpoint Inputs
                    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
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
                                        PrinterTransport.IPPS -> ProtocolOption.IPPS
                                        PrinterTransport.RAW_ESCPR -> if (parsed.portText == "515") ProtocolOption.LPR_LPD else ProtocolOption.RAW_9100
                                        PrinterTransport.RAW_PCL -> ProtocolOption.RAW_PCL
                                        PrinterTransport.RAW_POSTSCRIPT -> ProtocolOption.RAW_PS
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
                                focusedBorderColor = palette.accentPress,
                                unfocusedBorderColor = palette.hairline,
                                focusedTextColor = palette.inkPrimary,
                                unfocusedTextColor = palette.inkPrimary,
                                focusedLabelColor = palette.accentPress,
                                unfocusedLabelColor = palette.inkMuted
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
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
                                    { Text("1-65535") }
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
                                    focusedBorderColor = palette.accentPress,
                                    unfocusedBorderColor = palette.hairline,
                                    focusedTextColor = palette.inkPrimary,
                                    unfocusedTextColor = palette.inkPrimary,
                                    focusedLabelColor = palette.accentPress,
                                    unfocusedLabelColor = palette.inkMuted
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
                                        else "Printer Path"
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
                                    focusedBorderColor = palette.accentPress,
                                    unfocusedBorderColor = palette.hairline,
                                    focusedTextColor = palette.inkPrimary,
                                    unfocusedTextColor = palette.inkPrimary,
                                    focusedLabelColor = palette.accentPress,
                                    unfocusedLabelColor = palette.inkMuted
                                ),
                                modifier = Modifier.weight(0.65f)
                            )
                        }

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
                                focusedBorderColor = palette.accentPress,
                                unfocusedBorderColor = palette.hairline,
                                focusedTextColor = palette.inkPrimary,
                                unfocusedTextColor = palette.inkPrimary,
                                focusedLabelColor = palette.accentPress,
                                unfocusedLabelColor = palette.inkMuted
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Live Diagnostic Telemetry Card
                    AnimatedVisibility(
                        visible = diagnosticResult != null,
                        enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(StudioMotion.StandardDurationMs)) + expandVertically(),
                        exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkVertically()
                    ) {
                        diagnosticResult?.let { result ->
                            DiagnosticResultCard(result = result)
                        }
                    }

                    // Primary Actions (>=44dp touch targets)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                    ) {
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

                                        if (activeTransport != PrinterTransport.IPP && activeTransport != PrinterTransport.IPPS) {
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
                                                    summaryTitle = "Printer Port $port Reachable",
                                                    attemptedHost = cleanHost,
                                                    attemptedPort = port,
                                                    makeAndModel = model,
                                                    protocolDetails = "${activeTransport.label} (Port $port)",
                                                    hardwareFeatures = if (snmp != null) "Verified • Direct socket printing" else "Port open and accepting print jobs"
                                                )
                                            } else {
                                                diagnosticResult = ProbeDiagnosticResult(
                                                    success = false,
                                                    summaryTitle = "Printer Unreachable",
                                                    attemptedHost = cleanHost,
                                                    attemptedPort = port,
                                                    errorMessage = "Could not connect to $cleanHost on port $port. Make sure the printer is powered on and on the same Wi-Fi network."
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
                                                    summaryTitle = "Verified Network Printer (IPP)",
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
                                                    summaryTitle = "Printer Didn't Respond",
                                                    attemptedHost = cleanHost,
                                                    attemptedPort = port,
                                                    errorMessage = "No printing response from ${candidate.ippHttpUrl()}. Check that the IP address is correct and network printing (IPP) is enabled on the printer."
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
                                            errorMessage = t.message ?: "Could not reach the printer. Check the address and your Wi-Fi connection."
                                        )
                                    } finally {
                                        probing = false
                                    }
                                }
                            }
                        )

                        StudioPrimaryButton(
                            label = "Save Printer",
                            enabled = host.isNotBlank() && !portInvalid,
                            onClick = {
                                val validated = resolveValidatedInputs() ?: return@StudioPrimaryButton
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
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Saved LAN Printers List
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
                StudioSectionLabel(
                    text = "Saved LAN Printers",
                    trailing = if (savedList.isNotEmpty()) {
                        {
                            StudioStatusBadge(
                                text = "${savedList.size} Saved",
                                tone = StudioBadgeTone.Neutral,
                                leadingDot = false
                            )
                        }
                    } else null
                )

                if (savedList.isEmpty()) {
                    StudioCard(contentPadding = PaddingValues(0.dp)) {
                        StudioEmptyState(
                            title = "No Manually Added Printers",
                            message = "Printers discovered automatically on your Wi-Fi network appear directly on the main studio screen.",
                            icon = { tint -> StudioIcons.Printer(tint = tint, size = 20.dp) }
                        )
                    }
                } else {
                    savedList.forEach { saved ->
                        StudioCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = StudioSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .background(palette.matteWell, RoundedCornerShape(StudioPalette.BadgeRadius)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        StudioIcons.Printer(tint = palette.inkPrimary, size = 18.dp)
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = saved.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = palette.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatHostPort(saved.host, saved.port)} • ${saved.transport.label}",
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = palette.inkMuted
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                    color = palette.alertVenetianSoft,
                                    border = BorderStroke(1.dp, palette.alertVenetian.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                                        .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                                        .bouncyClickable(role = Role.Button) {
                                            printerPendingRemoval = saved
                                        }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.md)
                                    ) {
                                        Text(
                                            text = "Remove",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = palette.alertVenetian
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(StudioSpacing.lg))
        }

        printerPendingRemoval?.let { target ->
            AlertDialog(
                onDismissRequest = { printerPendingRemoval = null },
                title = {
                    Text(
                        text = "Remove saved printer?",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.inkPrimary
                    )
                },
                text = {
                    Text(
                        text = "Remove ${target.name} (${formatHostPort(target.host, target.port)}) from your saved printers?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.inkMuted
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            PrinterStore.removeManualPrinter(this@AddPrintersActivity, target)
                            savedList = PrinterStore.loadManualPrinters(this@AddPrintersActivity)
                            printerPendingRemoval = null
                        }
                    ) {
                        Text("Remove", color = palette.alertVenetian, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { printerPendingRemoval = null }) {
                        Text("Cancel", color = palette.inkPrimary)
                    }
                }
            )
        }
    }

    @Composable
    private fun ProtocolChip(
        title: String,
        badge: String,
        selected: Boolean,
        onClick: () -> Unit
    ) {
        val palette = StudioPalette.current
        val reducedMotion = isReducedMotion()
        val bgColor by animateColorAsState(
            targetValue = if (selected) palette.accentPressSoft else palette.matteWell,
            animationSpec = if (reducedMotion) snap() else tween(StudioMotion.QuickDurationMs),
            label = "protocolBg"
        )
        val borderColor by animateColorAsState(
            targetValue = if (selected) palette.accentPress else palette.hairline,
            animationSpec = if (reducedMotion) snap() else tween(StudioMotion.QuickDurationMs),
            label = "protocolBorder"
        )

        Surface(
            shape = RoundedCornerShape(StudioPalette.ControlRadius),
            color = bgColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .bouncyClickable(role = Role.Tab, onClick = onClick)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.SemiBold,
                    color = if (selected) palette.accentPressInk else palette.inkPrimary
                )
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = if (selected) palette.accentPressInk else palette.inkMuted
                )
            }
        }
    }

    @Composable
    private fun ProbeButton(
        probing: Boolean,
        enabled: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        val palette = StudioPalette.current
        val reducedMotion = isReducedMotion()
        val sweepAlpha = if (probing && !reducedMotion) {
            val infiniteTransition = rememberInfiniteTransition(label = "probeSweep")
            val animated by infiniteTransition.animateFloat(
                initialValue = 0.4f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(650, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "sweepAlpha"
            )
            animated
        } else {
            1.0f
        }

        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(StudioPalette.ControlRadius),
            border = BorderStroke(
                1.dp,
                if (probing) palette.accentPress.copy(alpha = sweepAlpha) else palette.hairline
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = palette.inkPrimary,
                disabledContentColor = palette.inkSubtle
            ),
            contentPadding = PaddingValues(horizontal = StudioSpacing.md, vertical = StudioSpacing.md),
            modifier = modifier
                .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = 48.dp)
                .pressDamp()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
            ) {
                if (probing) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(palette.accentPress.copy(alpha = sweepAlpha), CircleShape)
                    )
                    Text(
                        text = "Probing...",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                } else {
                    StudioIcons.RadarScan(
                        tint = if (enabled) palette.inkPrimary else palette.inkSubtle,
                        size = 16.dp
                    )
                    Text(
                        text = "Test Connection",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    @Composable
    private fun DiagnosticResultCard(result: ProbeDiagnosticResult) {
        val palette = StudioPalette.current
        val containerColor = if (result.success) palette.readyPineSoft else palette.alertVenetianSoft
        val primaryAccent = if (result.success) palette.readyPine else palette.alertVenetian
        val outlineColor = primaryAccent.copy(alpha = 0.4f)

        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = containerColor,
            border = BorderStroke(1.dp, outlineColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(StudioSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .background(primaryAccent.copy(alpha = 0.15f), RoundedCornerShape(StudioPalette.BadgeRadius)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (result.success) {
                            StudioIcons.Checkmark(tint = primaryAccent, size = 16.dp)
                        } else {
                            StudioIcons.AlertTriangle(tint = primaryAccent, size = 16.dp)
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = result.summaryTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = primaryAccent
                        )
                        Text(
                            text = "${result.attemptedHost}:${result.attemptedPort}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = palette.inkMuted
                        )
                    }

                    StudioStatusBadge(
                        text = if (result.success) "Verified" else "Unreachable",
                        tone = if (result.success) StudioBadgeTone.Ready else StudioBadgeTone.Alert,
                        leadingDot = false
                    )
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
                    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)) {
                        if (!result.errorMessage.isNullOrBlank()) {
                            Text(
                                text = result.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.inkPrimary
                            )
                        }

                        Text(
                            text = "Troubleshooting Checklist",
                            style = MaterialTheme.typography.labelMedium,
                            color = primaryAccent
                        )

                        DiagnosticHintItem("Verify the printer is powered on and joined to this Wi-Fi network.")
                        DiagnosticHintItem("Make sure your phone and printer are on the same Wi-Fi network (not a guest network).")
                        DiagnosticHintItem("Check that port ${result.attemptedPort} isn't blocked by your router or firewall.")
                        DiagnosticHintItem("If using a .local name, try typing the printer's IP address (e.g. 192.168.1.50) instead.")
                    }
                }
            }
        }
    }

    @Composable
    private fun DiagnosticMetricRow(label: String, value: String) {
        val palette = StudioPalette.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = palette.inkMuted,
                modifier = Modifier.weight(0.38f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = palette.inkPrimary,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.62f)
            )
        }
    }

    @Composable
    private fun DiagnosticHintItem(hint: String) {
        val palette = StudioPalette.current
        Row(
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(5.dp)
                    .background(palette.alertVenetian, CircleShape)
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = palette.inkMuted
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
            PrinterTransport.RAW_ESCPR,
            PrinterTransport.RAW_PCL,
            PrinterTransport.RAW_POSTSCRIPT -> 9100
            PrinterTransport.USB_ESCPR,
            PrinterTransport.USB_PCL,
            PrinterTransport.USB_POSTSCRIPT,
            PrinterTransport.BT_ESCPOS -> 0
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
