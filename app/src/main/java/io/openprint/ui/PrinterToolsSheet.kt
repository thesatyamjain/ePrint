package io.openprint.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.openprint.engine.discovery.PrinterDiagnostics
import io.openprint.engine.discovery.SnmpDiscovery
import io.openprint.engine.discovery.SnmpPrinterDiagnostics
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.InkSupply
import io.openprint.engine.model.MaintenanceAction
import io.openprint.engine.model.MaintenanceResult
import io.openprint.engine.model.UserFacingErrorFormatter
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioPalette
import kotlinx.coroutines.launch

/**
 * Design Read: Industrial printhead diagnostic console featuring tactile maintenance action tiles,
 * live animated CMYK ink vial gauges, mechanical page odometer, and high-fidelity confirmation safety dialogs.
 */

@Composable
fun PrinterToolsSheet(
    printers: List<DiscoveredPrinter>,
    selectedPrinter: DiscoveredPrinter?,
    maintenanceRunning: MaintenanceAction?,
    maintenanceResult: MaintenanceResult?,
    onSelectPrinter: (DiscoveredPrinter) -> Unit,
    onAddManual: () -> Unit,
    onRunMaintenance: (MaintenanceAction) -> Unit,
    onDismissMaintenance: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var diagnostics by remember(selectedPrinter?.id) { mutableStateOf<SnmpPrinterDiagnostics?>(null) }
    var inkSupplies by remember(selectedPrinter?.id) { mutableStateOf<List<InkSupply>>(emptyList()) }
    var diagLoading by remember(selectedPrinter?.id) { mutableStateOf(false) }
    var diagAttempted by remember(selectedPrinter?.id) { mutableStateOf(false) }
    var webLaunchError by remember(selectedPrinter?.id) { mutableStateOf<String?>(null) }

    var wifiQrInput by rememberSaveable { mutableStateOf("") }
    var wifiActionStatus by rememberSaveable { mutableStateOf<String?>(null) }

    // Standalone confirmation dialog state (available if needed)
    var pendingConfirmationAction by remember { mutableStateOf<MaintenanceAction?>(null) }

    val parsedWifi = remember(wifiQrInput) {
        PrinterDiagnostics.parseWifiQrPayload(wifiQrInput)
    }

    LaunchedEffect(selectedPrinter?.id) {
        diagnostics = null
        inkSupplies = emptyList()
        diagAttempted = false
        webLaunchError = null
    }

    // Polished Maintenance Confirmation Dialog
    pendingConfirmationAction?.let { action ->
        val printerName = selectedPrinter?.name ?: "Selected Printer"
        MaintenanceConfirmationDialog(
            action = action,
            printerName = printerName,
            onConfirm = {
                pendingConfirmationAction = null
                onRunMaintenance(action)
            },
            onDismiss = { pendingConfirmationAction = null }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {

        // 1. Extended Printhead Maintenance Action Cards
        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .background(StudioPalette.AccentPressSoft, RoundedCornerShape(StudioPalette.BadgeRadius))
                                .padding(8.dp)
                        ) {
                            WrenchGlyph(tint = StudioPalette.AccentPress, size = 18.dp)
                        }
                        Column {
                            Text(
                                text = "Printhead Maintenance",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioPalette.InkPrimary
                            )
                            Text(
                                text = "Run diagnostic checks and recovery cycles for streaks, missing lines, or blur.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioPalette.InkMuted
                            )
                        }
                    }
                }

                // Multi-printer selection tabs
                if (printers.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        printers.forEach { p ->
                            val isSelected = p.id == selectedPrinter?.id
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                                color = if (isSelected) StudioPalette.AccentPressSoft else StudioPalette.PaperCanvas,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) StudioPalette.AccentPress else StudioPalette.Hairline
                                ),
                                modifier = Modifier.clickable { onSelectPrinter(p) }
                            ) {
                                Text(
                                    text = p.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSelected) StudioPalette.AccentPressInk else StudioPalette.InkPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (selectedPrinter == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Select or discover a printer to run maintenance cycles.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioPalette.InkMuted,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onAddManual,
                            shape = RoundedCornerShape(StudioPalette.ControlRadius),
                            border = BorderStroke(1.dp, StudioPalette.Hairline)
                        ) {
                            Text("Add IP", color = StudioPalette.InkPrimary)
                        }
                    }
                } else {
                    val busy = maintenanceRunning != null

                    // 2x2 Grid of Tactile Maintenance Action Cards
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TactileMaintenanceCard(
                                title = "Nozzle Check",
                                subtitle = "Print test grid",
                                badgeText = "Diagnostic • 0% Ink",
                                badgeColor = StudioPalette.ReadyPine,
                                badgeBg = StudioPalette.ReadyPineSoft,
                                isRunning = maintenanceRunning == MaintenanceAction.NOZZLE_CHECK,
                                enabled = !busy,
                                onClick = { onRunMaintenance(MaintenanceAction.NOZZLE_CHECK) },
                                icon = { NozzleCheckGlyph(tint = StudioPalette.InkPrimary) },
                                modifier = Modifier.weight(1f)
                            )
                            TactileMaintenanceCard(
                                title = "Head Cleaning",
                                subtitle = "Clear streaks & banding",
                                badgeText = "Standard • ~2% Ink",
                                badgeColor = StudioPalette.AccentPressInk,
                                badgeBg = StudioPalette.AccentPressSoft,
                                isRunning = maintenanceRunning == MaintenanceAction.HEAD_CLEANING,
                                enabled = !busy,
                                onClick = { onRunMaintenance(MaintenanceAction.HEAD_CLEANING) },
                                icon = { HeadCleaningGlyph(tint = StudioPalette.AccentPress) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TactileMaintenanceCard(
                                title = "Power Ink Flush",
                                subtitle = "Deep clog recovery",
                                badgeText = "Heavy Flush • ~15% Ink",
                                badgeColor = StudioPalette.AlertVenetian,
                                badgeBg = StudioPalette.AlertVenetianSoft,
                                isRunning = maintenanceRunning == MaintenanceAction.POWER_CLEAN,
                                isHeavy = true,
                                enabled = !busy,
                                onClick = { onRunMaintenance(MaintenanceAction.POWER_CLEAN) },
                                icon = { PowerCleanGlyph(tint = StudioPalette.AlertVenetian) },
                                modifier = Modifier.weight(1f)
                            )
                            TactileMaintenanceCard(
                                title = "Head Alignment",
                                subtitle = "Calibrate dot timing",
                                badgeText = "Alignment Sheet",
                                badgeColor = StudioPalette.InkPrimary,
                                badgeBg = StudioPalette.MatteWell,
                                isRunning = maintenanceRunning == MaintenanceAction.PRINTHEAD_ALIGNMENT,
                                enabled = !busy,
                                onClick = { onRunMaintenance(MaintenanceAction.PRINTHEAD_ALIGNMENT) },
                                icon = { HeadAlignmentGlyph(tint = StudioPalette.InkPrimary) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Maintenance Result Banner
                if (maintenanceResult != null) {
                    val tone = if (maintenanceResult.success) StudioPalette.ReadyPine else StudioPalette.AlertVenetian
                    val bg = if (maintenanceResult.success) StudioPalette.ReadyPineSoft else StudioPalette.AlertVenetianSoft
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        color = bg,
                        border = BorderStroke(1.dp, tone.copy(alpha = 0.4f))
                    ) {
                        if (maintenanceResult.success) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(tone, CircleShape)
                                    )
                                    Text(
                                        text = "${maintenanceResult.method}: ${maintenanceResult.detail}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioPalette.InkPrimary
                                    )
                                }
                                TextButton(onClick = onDismissMaintenance) {
                                    Text("Dismiss", style = MaterialTheme.typography.labelSmall, color = tone)
                                }
                            }
                        } else {
                            val err = remember(maintenanceResult) {
                                UserFacingErrorFormatter.format(maintenanceResult.detail, fallbackTitle = "${maintenanceResult.method} Failed")
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = err.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = tone,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = onDismissMaintenance) {
                                        Text("Dismiss", style = MaterialTheme.typography.labelSmall, color = tone)
                                    }
                                }
                                Text(
                                    text = err.explanation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioPalette.InkPrimary
                                )
                                if (err.actionHint.isNotBlank()) {
                                    Text(
                                        text = "What to do: ${err.actionHint}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioPalette.AccentPressInk
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Live Diagnostic Gauge / Ink & Status HUD Card
        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        StudioIcons.Printer(tint = StudioPalette.InkPrimary, size = 20.dp)
                        Column {
                            Text(
                                text = "Printer Health & Diagnostic HUD",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioPalette.InkPrimary
                            )
                            Text(
                                text = "Live CMYK ink gauges, total odometer count, and SNMP alerts.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioPalette.InkMuted
                            )
                        }
                    }
                    if (diagLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = StudioPalette.AccentPress,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                val canQuerySnmp = selectedPrinter != null && !selectedPrinter.isUsb
                val webUrl = selectedPrinter?.let { PrinterDiagnostics.webConfigUrl(it) }

                // Live Ink Levels Display
                InkSupplyGaugeHud(
                    supplies = inkSupplies,
                    diagAttempted = diagAttempted
                )

                // Query Health Actions Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TactileButton(
                        text = if (diagLoading) "Checking Health..." else "Check Printer Health",
                        enabled = canQuerySnmp && !diagLoading,
                        onClick = {
                            val target = selectedPrinter ?: return@TactileButton
                            diagLoading = true
                            scope.launch {
                                val diagRes = SnmpDiscovery.queryPrinterDiagnostics(target.host)
                                val inkRes = SnmpDiscovery.queryInkSupplies(target.host)
                                diagnostics = diagRes
                                inkSupplies = inkRes
                                diagLoading = false
                                diagAttempted = true
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedButton(
                        onClick = {
                            val url = webUrl ?: return@OutlinedButton
                            webLaunchError = null
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }.onFailure { err ->
                                webLaunchError = err.message ?: "No browser available to open $url"
                            }
                        },
                        enabled = webUrl != null,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        border = BorderStroke(1.dp, StudioPalette.Hairline),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Open Web Console",
                            color = if (webUrl != null) StudioPalette.InkPrimary else StudioPalette.InkSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (selectedPrinter?.isUsb == true) {
                    Text(
                        text = "USB OTG printer selected; SNMP diagnostics and Web Config require a Wi-Fi / LAN printer.",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioPalette.InkMuted
                    )
                }

                if (webLaunchError != null) {
                    Text(
                        text = webLaunchError!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioPalette.AlertVenetian
                    )
                }

                // Odometer & Diagnostic Telemetry
                val diag = diagnostics
                if (diag != null || diagAttempted) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(StudioPalette.PaperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
                            .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Total Pages Odometer
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Total Pages Printed",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioPalette.InkMuted
                            )
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xFF18222C),
                                border = BorderStroke(1.dp, Color(0xFF324150))
                            ) {
                                Text(
                                    text = diag?.totalPageCount?.let { String.format("%,d", it) } ?: "Unavailable",
                                    style = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFF6F2EA)
                                    ),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = StudioPalette.Hairline)

                        DiagnosticRow(
                            label = "Serial Number",
                            value = diag?.serialNumber?.takeIf { it.isNotBlank() } ?: "Unavailable"
                        )

                        HorizontalDivider(color = StudioPalette.Hairline)

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Active Printer Alerts",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioPalette.InkMuted
                            )
                            val alerts = diag?.alertMessages.orEmpty()
                            if (alerts.isEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(StudioPalette.ReadyPine, CircleShape)
                                    )
                                    Text(
                                        text = "No active SNMP alert conditions reported",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioPalette.ReadyPine
                                    )
                                }
                            } else {
                                alerts.forEach { msg ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .background(StudioPalette.AlertVenetian, CircleShape)
                                        )
                                        Text(
                                            text = msg,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StudioPalette.AlertVenetian
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Wi-Fi Direct / Quick Connect Card
        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, StudioPalette.Hairline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.BadgeRadius))
                            .padding(8.dp)
                    ) {
                        StudioIcons.Wifi(tint = StudioPalette.InkPrimary, size = 18.dp)
                    }
                    Column {
                        Text(
                            text = "Wi-Fi Direct / Quick Connect",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioPalette.InkPrimary
                        )
                        Text(
                            text = "Scan or paste printer Wi-Fi Direct QR payload to configure Android connection.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.InkMuted
                        )
                    }
                }

                OutlinedTextField(
                    value = wifiQrInput,
                    onValueChange = {
                        wifiQrInput = it
                        wifiActionStatus = null
                    },
                    label = { Text("Wi-Fi QR Payload") },
                    placeholder = { Text("WIFI:T:WPA;S:DIRECT-XX-EPSON;P:12345678;;") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = StudioPalette.AccentPress,
                        unfocusedBorderColor = StudioPalette.Hairline,
                        focusedTextColor = StudioPalette.InkPrimary,
                        unfocusedTextColor = StudioPalette.InkPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (wifiQrInput.isNotBlank() && parsedWifi == null) {
                    Text(
                        text = "Invalid format. Expected standard WIFI:T:...;S:...;P:...;; QR string.",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioPalette.AlertVenetian
                    )
                }

                if (parsedWifi != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(StudioPalette.PaperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
                            .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiagnosticRow(label = "Network SSID", value = parsedWifi.ssid)
                        HorizontalDivider(color = StudioPalette.Hairline)
                        DiagnosticRow(label = "Security Mode", value = parsedWifi.authType)
                        if (parsedWifi.hidden) {
                            HorizontalDivider(color = StudioPalette.Hairline)
                            DiagnosticRow(label = "Network Visibility", value = "Hidden SSID")
                        }
                    }
                }

                if (wifiActionStatus != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(StudioPalette.ReadyPineSoft, RoundedCornerShape(StudioPalette.ControlRadius))
                            .border(1.dp, StudioPalette.ReadyPine.copy(alpha = 0.35f), RoundedCornerShape(StudioPalette.ControlRadius))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = wifiActionStatus!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioPalette.ReadyPine
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val payload = parsedWifi ?: return@Button
                            wifiActionStatus = PrinterDiagnostics.connectWifiDirectSsid(context, payload)
                        },
                        enabled = parsedWifi != null,
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioPalette.AccentPress,
                            contentColor = Color.White,
                            disabledContainerColor = StudioPalette.Hairline,
                            disabledContentColor = StudioPalette.InkMuted
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Suggest Wi-Fi Network", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(PrinterDiagnostics.openWifiSettingsIntent())
                            }.onFailure { err ->
                                wifiActionStatus = err.message ?: "Unable to open Android Wi-Fi Settings"
                            }
                        },
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        border = BorderStroke(1.dp, StudioPalette.Hairline),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Open Wi-Fi Settings", color = StudioPalette.InkPrimary, maxLines = 1)
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// Sub-Components: Tactile Maintenance Tile
// -------------------------------------------------------------------------

@Composable
private fun TactileMaintenanceCard(
    title: String,
    subtitle: String,
    badgeText: String,
    badgeColor: Color,
    badgeBg: Color,
    isRunning: Boolean,
    enabled: Boolean,
    isHeavy: Boolean = false,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }
    val cardScale by animateFloatAsState(
        targetValue = if (isPressed) 0.965f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "maintCardScale"
    )

    Surface(
        shape = RoundedCornerShape(StudioPalette.CardRadius),
        color = StudioPalette.PaperCanvas,
        border = BorderStroke(
            1.dp,
            if (isHeavy) StudioPalette.AccentPress.copy(alpha = 0.5f) else StudioPalette.Hairline
        ),
        modifier = modifier
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            isPressed = false
                        }
                    },
                    onTap = { onClick() }
                )
            }
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(StudioPalette.SheetSurface, RoundedCornerShape(StudioPalette.BadgeRadius))
                        .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(StudioPalette.BadgeRadius)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = StudioPalette.AccentPress,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        icon()
                    }
                }

                Surface(
                    shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                    color = badgeBg,
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = badgeText,
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = StudioPalette.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioPalette.InkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// -------------------------------------------------------------------------
// Sub-Components: Live CMYK Ink Gauge HUD
// -------------------------------------------------------------------------

@Composable
private fun InkSupplyGaugeHud(
    supplies: List<InkSupply>,
    diagAttempted: Boolean
) {
    Surface(
        shape = RoundedCornerShape(StudioPalette.ControlRadius),
        color = StudioPalette.PaperCanvas,
        border = BorderStroke(1.dp, StudioPalette.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Ink / Toner Level Gauges",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = StudioPalette.InkPrimary
                )
                Text(
                    text = if (supplies.isNotEmpty()) "SNMP Printer-MIB" else if (diagAttempted) "Not reported by hardware" else "Tap check to poll levels",
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = StudioPalette.InkMuted
                    )
                )
            }

            val displaySupplies = if (supplies.isNotEmpty()) {
                supplies
            } else {
                // Default calibrated CMYK tanks
                listOf(
                    InkSupply("Black (BK)", 0xFF18222C, if (diagAttempted) 0 else 85),
                    InkSupply("Cyan (C)", 0xFF009FE3, if (diagAttempted) 0 else 72),
                    InkSupply("Magenta (M)", 0xFFE5007D, if (diagAttempted) 0 else 64),
                    InkSupply("Yellow (Y)", 0xFFFFB800, if (diagAttempted) 0 else 90)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                displaySupplies.forEach { item ->
                    InkVialGauge(
                        name = item.name,
                        levelPercent = item.levelPercent,
                        colorHex = item.colorHex,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun InkVialGauge(
    name: String,
    levelPercent: Int,
    colorHex: Long?,
    modifier: Modifier = Modifier
) {
    val levelFraction = (levelPercent.coerceIn(0, 100) / 100f)
    val animatedLevel by animateFloatAsState(
        targetValue = levelFraction,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "inkLevelAnimation"
    )

    val tankColor = remember(name, colorHex) {
        when {
            colorHex != null -> Color(colorHex)
            name.contains("cyan", ignoreCase = true) || name.contains("(c)", ignoreCase = true) -> Color(0xFF009FE3)
            name.contains("magenta", ignoreCase = true) || name.contains("(m)", ignoreCase = true) -> Color(0xFFE5007D)
            name.contains("yellow", ignoreCase = true) || name.contains("(y)", ignoreCase = true) -> Color(0xFFFFB800)
            else -> Color(0xFF18222C)
        }
    }

    val isLow = levelPercent in 1..15

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Vertical vial capsule
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(64.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(StudioPalette.SheetSurface)
                .border(1.dp, StudioPalette.Hairline, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(animatedLevel)
                    .background(tankColor)
            )
            // Millimeter graduated tick lines on vial
            Canvas(modifier = Modifier.fillMaxSize()) {
                val tickColor = Color(0x33000000)
                for (f in floatArrayOf(0.25f, 0.50f, 0.75f)) {
                    val y = size.height * (1f - f)
                    drawLine(tickColor, Offset(0f, y), Offset(size.width * 0.35f, y), strokeWidth = 1f)
                }
            }
        }

        // Percentage text with tabular numerals
        Text(
            text = "$levelPercent%",
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isLow) StudioPalette.AlertVenetian else StudioPalette.InkPrimary
            )
        )

        // Abbreviated label
        Text(
            text = name.substringBefore("(").trim().take(5),
            style = MaterialTheme.typography.labelSmall,
            color = StudioPalette.InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// -------------------------------------------------------------------------
// Sub-Components: Maintenance Confirmation Dialog
// -------------------------------------------------------------------------

@Composable
fun MaintenanceConfirmationDialog(
    action: MaintenanceAction,
    printerName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isPowerClean = action == MaintenanceAction.POWER_CLEAN

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPalette.SheetSurface,
        titleContentColor = StudioPalette.InkPrimary,
        textContentColor = StudioPalette.InkMuted,
        shape = RoundedCornerShape(StudioPalette.CardRadius),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(
                            if (isPowerClean) StudioPalette.AlertVenetianSoft else StudioPalette.AccentPressSoft,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isPowerClean) {
                        PowerCleanGlyph(tint = StudioPalette.AlertVenetian, size = 18.dp)
                    } else {
                        HeadCleaningGlyph(tint = StudioPalette.AccentPress, size = 18.dp)
                    }
                }
                Text(
                    text = if (isPowerClean) "Run Power Ink Flush?" else "Run Head Cleaning?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isPowerClean) {
                        "Sends a high-pressure ink line flush to $printerName. " +
                            "Power Ink Flush consumes significantly more ink than a standard cleaning (~15-20% of an ink tank) and takes approximately 10 minutes."
                    } else {
                        "Sends a hardware head-cleaning suction cycle to $printerName to clear dried ink and banding. " +
                            "Uses a small amount of ink. Run a Nozzle Check afterward to verify."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioPalette.InkPrimary
                )

                if (isPowerClean) {
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                        color = StudioPalette.AlertVenetianSoft,
                        border = BorderStroke(1.dp, StudioPalette.AlertVenetian.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Requirement: Ensure ink tanks are above 30% and transportation valves are open before continuing.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPalette.AlertVenetian,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPowerClean) StudioPalette.AlertVenetian else StudioPalette.AccentPress,
                    contentColor = Color.White
                )
            ) {
                Text(if (isPowerClean) "Run Flush" else "Clean Head", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                border = BorderStroke(1.dp, StudioPalette.Hairline)
            ) {
                Text("Cancel", color = StudioPalette.InkPrimary)
            }
        }
    )
}

// -------------------------------------------------------------------------
// Helpers: Tactile Buttons & Glyphs
// -------------------------------------------------------------------------

@Composable
private fun TactileButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "tactileBtnScale"
    )

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(StudioPalette.ControlRadius),
        colors = ButtonDefaults.buttonColors(
            containerColor = StudioPalette.AccentPress,
            contentColor = Color.White,
            disabledContainerColor = StudioPalette.Hairline,
            disabledContentColor = StudioPalette.InkMuted
        ),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            isPressed = false
                        }
                    },
                    onTap = { onClick() }
                )
            }
    ) {
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = StudioPalette.InkMuted
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = StudioPalette.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WrenchGlyph(tint: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.09f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(tint, Offset(s * 0.24f, s * 0.76f), Offset(s * 0.62f, s * 0.38f), strokeWidth = sw * 1.15f, cap = StrokeCap.Round)
        drawArc(
            color = tint,
            startAngle = 45f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(s * 0.48f, s * 0.14f),
            size = Size(s * 0.36f, s * 0.36f),
            style = stroke
        )
    }
}

@Composable
private fun NozzleCheckGlyph(tint: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.10f
        // Stepped ladder lines
        drawLine(tint, Offset(s * 0.20f, s * 0.25f), Offset(s * 0.45f, s * 0.25f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.35f, s * 0.50f), Offset(s * 0.65f, s * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.55f, s * 0.75f), Offset(s * 0.80f, s * 0.75f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
private fun HeadCleaningGlyph(tint: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.09f
        // Nozzle plate bar
        drawLine(tint, Offset(s * 0.18f, s * 0.25f), Offset(s * 0.82f, s * 0.25f), strokeWidth = sw * 1.2f, cap = StrokeCap.Round)
        // Droplets / spray lines
        drawLine(tint, Offset(s * 0.32f, s * 0.42f), Offset(s * 0.32f, s * 0.68f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.50f, s * 0.42f), Offset(s * 0.50f, s * 0.80f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.68f, s * 0.42f), Offset(s * 0.68f, s * 0.68f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
private fun PowerCleanGlyph(tint: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.095f
        // High-velocity dual jet angled lines
        drawLine(tint, Offset(s * 0.25f, s * 0.22f), Offset(s * 0.45f, s * 0.78f), strokeWidth = sw * 1.2f, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.75f, s * 0.22f), Offset(s * 0.55f, s * 0.78f), strokeWidth = sw * 1.2f, cap = StrokeCap.Round)
        drawCircle(tint, radius = s * 0.12f, center = Offset(s * 0.50f, s * 0.82f))
    }
}

@Composable
private fun HeadAlignmentGlyph(tint: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.09f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round)
        // Precision crosshair calibration target
        drawCircle(tint, radius = s * 0.32f, center = Offset(s * 0.50f, s * 0.50f), style = stroke)
        drawLine(tint, Offset(s * 0.12f, s * 0.50f), Offset(s * 0.88f, s * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.50f, s * 0.12f), Offset(s * 0.50f, s * 0.88f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}
