package io.openprint.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import io.openprint.ui.theme.StudioBadgeTone
import io.openprint.ui.theme.StudioCard
import io.openprint.ui.theme.StudioChoiceChip
import io.openprint.ui.theme.StudioEmptyState
import io.openprint.ui.theme.StudioHaptics
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioMotion
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.StudioPrimaryButton
import io.openprint.ui.theme.StudioSecondaryButton
import io.openprint.ui.theme.StudioSectionLabel
import io.openprint.ui.theme.StudioSpacing
import io.openprint.ui.theme.StudioStatusBadge
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.dialogEntrance
import io.openprint.ui.theme.isReducedMotion
import io.openprint.ui.theme.tabular
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Design Read: Hardware-atelier diagnostic console with grayscale-accessible CMYK+K ink vial gauges,
 * composed empty state when no printer is selected, tactile >=44dp maintenance tiles, and Wi-Fi Direct provisioning.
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
    val haptic = LocalHapticFeedback.current
    val palette = StudioPalette.current
    val reducedMotion = isReducedMotion()

    var diagnostics by remember(selectedPrinter?.id) { mutableStateOf<SnmpPrinterDiagnostics?>(null) }
    var inkSupplies by remember(selectedPrinter?.id) { mutableStateOf<List<InkSupply>>(emptyList()) }
    var diagLoading by remember(selectedPrinter?.id) { mutableStateOf(false) }
    var diagAttempted by remember(selectedPrinter?.id) { mutableStateOf(false) }
    var webLaunchError by remember(selectedPrinter?.id) { mutableStateOf<String?>(null) }
    var diagJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(selectedPrinter?.id) {
        onDispose { diagJob?.cancel() }
    }

    var wifiQrInput by rememberSaveable { mutableStateOf("") }
    var wifiActionStatus by rememberSaveable { mutableStateOf<String?>(null) }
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

    pendingConfirmationAction?.let { action ->
        MaintenanceConfirmationDialog(
            action = action,
            printerName = selectedPrinter?.name ?: "Selected Printer",
            onConfirm = {
                pendingConfirmationAction = null
                onRunMaintenance(action)
            },
            onDismiss = { pendingConfirmationAction = null }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)) {
        // 1. Printhead Maintenance Console
        StudioCard(contentPadding = PaddingValues(StudioSpacing.lg)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(palette.accentPressSoft, RoundedCornerShape(StudioPalette.BadgeRadius))
                            .border(1.dp, palette.accentPress.copy(alpha = 0.25f), RoundedCornerShape(StudioPalette.BadgeRadius)),
                        contentAlignment = Alignment.Center
                    ) {
                        WrenchGlyph(tint = palette.accentPress, size = 18.dp)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Printhead Maintenance",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "Run diagnostic checks and recovery cycles for streaks, missing lines, or blur.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkMuted
                        )
                    }
                }

                // Multi-printer selector strip (>=44dp touch targets)
                if (printers.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.xs)) {
                        StudioSectionLabel(text = "Target Printer")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                        ) {
                            printers.forEach { printer ->
                                StudioChoiceChip(
                                    label = printer.name,
                                    selected = printer.id == selectedPrinter?.id,
                                    onClick = { onSelectPrinter(printer) }
                                )
                            }
                        }
                    }
                }

                if (selectedPrinter == null) {
                    NoPrinterSelectedEmptyState(onAddManual = onAddManual)
                } else {
                    val busy = maintenanceRunning != null

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TactileMaintenanceCard(
                                title = "Nozzle Check",
                                subtitle = "Print test grid",
                                badgeText = "0% Ink",
                                badgeTone = StudioBadgeTone.Ready,
                                isRunning = maintenanceRunning == MaintenanceAction.NOZZLE_CHECK,
                                enabled = !busy,
                                onClick = { onRunMaintenance(MaintenanceAction.NOZZLE_CHECK) },
                                icon = { NozzleCheckGlyph(tint = palette.inkPrimary) },
                                modifier = Modifier.weight(1f)
                            )
                            TactileMaintenanceCard(
                                title = "Head Cleaning",
                                subtitle = "Clear streaks",
                                badgeText = "~2% Ink",
                                badgeTone = StudioBadgeTone.Accent,
                                isRunning = maintenanceRunning == MaintenanceAction.HEAD_CLEANING,
                                enabled = !busy,
                                onClick = { onRunMaintenance(MaintenanceAction.HEAD_CLEANING) },
                                icon = { HeadCleaningGlyph(tint = palette.accentPress) },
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
                                badgeText = "~15% Ink",
                                badgeTone = StudioBadgeTone.Alert,
                                isRunning = maintenanceRunning == MaintenanceAction.POWER_CLEAN,
                                isHeavy = true,
                                enabled = !busy,
                                onClick = { pendingConfirmationAction = MaintenanceAction.POWER_CLEAN },
                                icon = { PowerCleanGlyph(tint = palette.alertVenetian) },
                                modifier = Modifier.weight(1f)
                            )
                            TactileMaintenanceCard(
                                title = "Head Alignment",
                                subtitle = "Fix blurry text",
                                badgeText = "Test Sheet",
                                badgeTone = StudioBadgeTone.Neutral,
                                isRunning = maintenanceRunning == MaintenanceAction.PRINTHEAD_ALIGNMENT,
                                enabled = !busy,
                                onClick = { onRunMaintenance(MaintenanceAction.PRINTHEAD_ALIGNMENT) },
                                icon = { HeadAlignmentGlyph(tint = palette.inkPrimary) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = maintenanceResult != null,
                    enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(StudioMotion.QuickDurationMs)) + expandVertically(),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkVertically()
                ) {
                    maintenanceResult?.let { result ->
                        MaintenanceResultBanner(
                            result = result,
                            onDismiss = onDismissMaintenance
                        )
                    }
                }
            }
        }

        // 2. Printer Health & Diagnostic HUD (CMYK+K Ink Vials + Odometer + SNMP Alerts)
        StudioCard(contentPadding = PaddingValues(StudioSpacing.lg)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(palette.matteWell, RoundedCornerShape(StudioPalette.BadgeRadius))
                                .border(1.dp, palette.hairline, RoundedCornerShape(StudioPalette.BadgeRadius)),
                            contentAlignment = Alignment.Center
                        ) {
                            StudioIcons.Printer(tint = palette.inkPrimary, size = 18.dp)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Printer Health & Ink Gauges",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "Ink/toner levels, page count, and hardware alerts (via network SNMP).",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkMuted
                            )
                        }
                    }
                    if (diagLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = palette.accentPress,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                val canQuerySnmp = selectedPrinter != null && !selectedPrinter.isUsb
                val webUrl = selectedPrinter?.let { PrinterDiagnostics.webConfigUrl(it) }

                InkSupplyGaugeHud(
                    supplies = inkSupplies,
                    diagAttempted = diagAttempted,
                    hasSelectedPrinter = selectedPrinter != null
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StudioPrimaryButton(
                        label = if (diagLoading) "Checking..." else "Check Health",
                        enabled = canQuerySnmp && !diagLoading,
                        loading = diagLoading,
                        onClick = {
                            val target = selectedPrinter ?: return@StudioPrimaryButton
                            StudioHaptics.tick(haptic)
                            diagJob?.cancel()
                            diagLoading = true
                            val requestPrinterId = target.id
                            diagJob = scope.launch {
                                try {
                                    val diagRes = SnmpDiscovery.queryPrinterDiagnostics(target.host)
                                    val inkRes = SnmpDiscovery.queryInkSupplies(target.host)
                                    if (selectedPrinter?.id == requestPrinterId) {
                                        diagnostics = diagRes
                                        inkSupplies = inkRes
                                        diagAttempted = true
                                    }
                                } finally {
                                    if (selectedPrinter?.id == requestPrinterId) {
                                        diagLoading = false
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )

                    StudioSecondaryButton(
                        label = "Web Console",
                        enabled = webUrl != null,
                        icon = { tint -> StudioIcons.ExternalLink(tint = tint, size = 15.dp) },
                        onClick = {
                            val url = webUrl ?: return@StudioSecondaryButton
                            StudioHaptics.tick(haptic)
                            webLaunchError = null
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }.onFailure { err ->
                                webLaunchError = err.message ?: "No browser available to open $url"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (selectedPrinter?.isUsb == true) {
                    Text(
                        text = "USB printer selected; network health checks and Web Console require a Wi-Fi or LAN printer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkMuted
                    )
                }

                webLaunchError?.let { errorMsg ->
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.alertVenetian
                    )
                }

                val diag = diagnostics
                AnimatedVisibility(
                    visible = diag != null || diagAttempted,
                    enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(StudioMotion.StandardDurationMs)) + expandVertically(),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.paperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
                            .border(1.dp, palette.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                            .padding(StudioSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Total Pages Printed",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.inkMuted
                            )
                            Surface(
                                shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                                color = palette.matteWell,
                                border = BorderStroke(1.dp, palette.hairline)
                            ) {
                                Text(
                                    text = diag?.totalPageCount?.let { String.format("%,d", it) } ?: "Unavailable",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = palette.inkPrimary
                                    ).tabular(),
                                    modifier = Modifier.padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.xs)
                                )
                            }
                        }

                        HorizontalDivider(color = palette.hairline)

                        DiagnosticRow(
                            label = "Serial Number",
                            value = diag?.serialNumber?.takeIf { it.isNotBlank() } ?: "Unavailable"
                        )

                        HorizontalDivider(color = palette.hairline)

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioSectionLabel(text = "Active Printer Alerts")
                            val alerts = diag?.alertMessages.orEmpty()
                            if (alerts.isEmpty()) {
                                StudioStatusBadge(
                                    text = "All systems normal • No active alerts",
                                    tone = StudioBadgeTone.Ready
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    alerts.forEach { msg ->
                                        StudioStatusBadge(
                                            text = msg,
                                            tone = StudioBadgeTone.Alert
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Wi-Fi Direct Provisioning Card
        StudioCard(contentPadding = PaddingValues(StudioSpacing.lg)) {
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(palette.matteWell, RoundedCornerShape(StudioPalette.BadgeRadius))
                            .border(1.dp, palette.hairline, RoundedCornerShape(StudioPalette.BadgeRadius)),
                        contentAlignment = Alignment.Center
                    ) {
                        StudioIcons.Wifi(tint = palette.inkPrimary, size = 18.dp)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Wi-Fi Direct Provisioning",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "Paste the printer's Wi-Fi QR payload (WIFI:T:...) to join its direct network.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkMuted
                        )
                    }
                }

                OutlinedTextField(
                    value = wifiQrInput,
                    onValueChange = {
                        wifiQrInput = it
                        wifiActionStatus = null
                    },
                    label = { Text("Wi-Fi QR Code Payload") },
                    placeholder = { Text("WIFI:T:WPA;S:DIRECT-XX-EPSON;P:12345678;;") },
                    singleLine = true,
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

                if (wifiQrInput.isNotBlank() && parsedWifi == null) {
                    Text(
                        text = "Invalid format. Expected WIFI:T:...;S:...;P:...;; payload.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.alertVenetian
                    )
                }

                AnimatedVisibility(
                    visible = parsedWifi != null,
                    enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(StudioMotion.QuickDurationMs)) + expandVertically(),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkVertically()
                ) {
                    parsedWifi?.let { wifi ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.paperCanvas, RoundedCornerShape(StudioPalette.ControlRadius))
                                .border(1.dp, palette.hairline, RoundedCornerShape(StudioPalette.ControlRadius))
                                .padding(StudioSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                        ) {
                            DiagnosticRow(label = "Wi-Fi Name (SSID)", value = wifi.ssid)
                            HorizontalDivider(color = palette.hairline)
                            DiagnosticRow(label = "Security Mode", value = wifi.authType)
                            if (wifi.hidden) {
                                HorizontalDivider(color = palette.hairline)
                                DiagnosticRow(label = "Network Visibility", value = "Hidden SSID")
                            }
                        }
                    }
                }

                wifiActionStatus?.let { status ->
                    StudioStatusBadge(
                        text = status,
                        tone = StudioBadgeTone.Ready
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StudioPrimaryButton(
                        label = "Connect Wi-Fi",
                        enabled = parsedWifi != null,
                        icon = { tint -> StudioIcons.Wifi(tint = tint, size = 16.dp) },
                        onClick = {
                            val payload = parsedWifi ?: return@StudioPrimaryButton
                            StudioHaptics.impact(haptic)
                            wifiActionStatus = PrinterDiagnostics.connectWifiDirectSsid(context, payload)
                        },
                        modifier = Modifier.weight(1f)
                    )

                    StudioSecondaryButton(
                        label = "Wi-Fi Settings",
                        icon = { tint -> StudioIcons.ExternalLink(tint = tint, size = 15.dp) },
                        onClick = {
                            StudioHaptics.tick(haptic)
                            runCatching {
                                context.startActivity(PrinterDiagnostics.openWifiSettingsIntent())
                            }.onFailure { err ->
                                wifiActionStatus = err.message ?: "Unable to open Android Wi-Fi Settings"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun NoPrinterSelectedEmptyState(onAddManual: () -> Unit) {
    val palette = StudioPalette.current
    Surface(
        shape = RoundedCornerShape(StudioPalette.ControlRadius),
        color = palette.paperCanvas,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        StudioEmptyState(
            title = "No Printer Selected",
            message = "Discover a Wi-Fi or USB printer on the main screen, or add one by IP address to run maintenance.",
            icon = { tint -> StudioIcons.Printer(tint = tint, size = 22.dp) },
            actionLabel = "Add Printer by IP",
            onAction = onAddManual
        )
    }
}

@Composable
private fun MaintenanceResultBanner(
    result: MaintenanceResult,
    onDismiss: () -> Unit
) {
    val palette = StudioPalette.current
    val tone = if (result.success) palette.readyPine else palette.alertVenetian
    val bg = if (result.success) palette.readyPineSoft else palette.alertVenetianSoft

    Surface(
        shape = RoundedCornerShape(StudioPalette.ControlRadius),
        color = bg,
        border = BorderStroke(1.dp, tone.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (result.success) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                    modifier = Modifier.weight(1f)
                ) {
                    StudioIcons.Checkmark(tint = tone, size = 15.dp)
                    Text(
                        text = "${result.method}: ${result.detail}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkPrimary
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                ) {
                    Text("Dismiss", style = MaterialTheme.typography.labelMedium, color = tone)
                }
            }
        } else {
            val err = remember(result) {
                UserFacingErrorFormatter.format(result.detail, fallbackTitle = "${result.method} Failed")
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = StudioSpacing.md, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                        modifier = Modifier.weight(1f)
                    ) {
                        StudioIcons.AlertTriangle(tint = tone, size = 16.dp)
                        Text(
                            text = err.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = tone
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                    ) {
                        Text("Dismiss", style = MaterialTheme.typography.labelMedium, color = tone)
                    }
                }
                Text(
                    text = err.explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkPrimary
                )
                if (err.actionHint.isNotBlank()) {
                    Text(
                        text = "What to do: ${err.actionHint}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accentPressInk
                    )
                }
            }
        }
    }
}

@Composable
private fun TactileMaintenanceCard(
    title: String,
    subtitle: String,
    badgeText: String,
    badgeTone: StudioBadgeTone,
    isRunning: Boolean,
    enabled: Boolean,
    isHeavy: Boolean = false,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = StudioPalette.current

    Surface(
        shape = RoundedCornerShape(StudioPalette.CardRadius),
        color = palette.paperCanvas,
        border = BorderStroke(
            1.dp,
            if (isHeavy) palette.alertVenetian.copy(alpha = 0.45f) else palette.hairline
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 108.dp)
            .clip(RoundedCornerShape(StudioPalette.CardRadius))
            .bouncyClickable(enabled = enabled, role = Role.Button, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(StudioSpacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(palette.sheetSurface, RoundedCornerShape(StudioPalette.BadgeRadius))
                        .border(1.dp, palette.hairline, RoundedCornerShape(StudioPalette.BadgeRadius)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = palette.accentPress,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        icon()
                    }
                }

                StudioStatusBadge(
                    text = badgeText,
                    tone = badgeTone,
                    leadingDot = false
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) palette.inkPrimary else palette.inkSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun InkSupplyGaugeHud(
    supplies: List<InkSupply>,
    diagAttempted: Boolean,
    hasSelectedPrinter: Boolean
) {
    val palette = StudioPalette.current
    val hasLowInk = supplies.any { it.levelPercent in 0..15 }

    Surface(
        shape = RoundedCornerShape(StudioPalette.ControlRadius),
        color = palette.paperCanvas,
        border = BorderStroke(1.dp, if (hasLowInk) palette.alertVenetian.copy(alpha = 0.45f) else palette.hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(StudioSpacing.md),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Ink / Toner Vials",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.inkPrimary
                )
                val (statusLabel, statusTone) = when {
                    hasLowInk -> "Low Ink" to StudioBadgeTone.Alert
                    supplies.isNotEmpty() -> "Live Levels" to StudioBadgeTone.Ready
                    diagAttempted -> "Not Reported" to StudioBadgeTone.Neutral
                    hasSelectedPrinter -> "Tap Check Health" to StudioBadgeTone.Neutral
                    else -> "Standby" to StudioBadgeTone.Neutral
                }
                StudioStatusBadge(
                    text = statusLabel,
                    tone = statusTone,
                    leadingDot = supplies.isNotEmpty()
                )
            }

            val displaySupplies = if (supplies.isNotEmpty()) {
                supplies
            } else {
                listOf(
                    InkSupply("Black (K)", 0xFF18222C, -1),
                    InkSupply("Cyan (C)", 0xFF009FE3, -1),
                    InkSupply("Magenta (M)", 0xFFE5007D, -1),
                    InkSupply("Yellow (Y)", 0xFFFFB800, -1)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
            ) {
                displaySupplies.forEach { item ->
                    InkVialGauge(
                        name = item.name,
                        levelPercent = item.levelPercent,
                        colorHex = item.colorHex,
                        isPlaceholder = supplies.isEmpty(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Grayscale-accessible CMYK+K vial gauge: combines color fill with explicit channel code badge
 * (C/M/Y/K), graduated tick marks, tabular percentage, and low-ink alert indicator.
 */
@Composable
private fun InkVialGauge(
    name: String,
    levelPercent: Int,
    colorHex: Long?,
    isPlaceholder: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = StudioPalette.current
    val reducedMotion = isReducedMotion()
    val isKnown = !isPlaceholder && levelPercent >= 0
    val clampedPercent = if (isKnown) levelPercent.coerceIn(0, 100) else 0
    val levelFraction = if (isKnown) clampedPercent / 100f else 0f
    val animatedLevel by animateFloatAsState(
        targetValue = levelFraction,
        animationSpec = if (reducedMotion) snap() else tween(700, easing = StudioMotion.EaseOutExpo),
        label = "inkLevelAnimation"
    )

    val channelMeta = remember(name, colorHex, palette.isDark) {
        resolveInkChannelMeta(name, colorHex, palette.isDark)
    }

    val isLow = isKnown && clampedPercent in 0..15
    val badgeBg by animateColorAsState(
        targetValue = if (isLow) palette.alertVenetianSoft else palette.matteWell,
        animationSpec = if (reducedMotion) snap() else tween(StudioMotion.QuickDurationMs),
        label = "vialBadgeBg"
    )

    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                contentDescription = if (isKnown) {
                    "${channelMeta.fullName} ink $clampedPercent percent" +
                        if (isLow) ", low ink alert" else ""
                } else {
                    "${channelMeta.fullName} ink level unknown"
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Channel letter badge (accessible in grayscale / color-blindness)
        Surface(
            shape = RoundedCornerShape(StudioPalette.BadgeRadius),
            color = badgeBg,
            border = BorderStroke(1.dp, if (isLow) palette.alertVenetian else palette.hairline)
        ) {
            Text(
                text = channelMeta.code,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isLow) palette.alertVenetian else palette.inkPrimary
                ),
                modifier = Modifier.padding(horizontal = StudioSpacing.sm, vertical = 2.dp)
            )
        }

        // Graduated glass vial
        Box(
            modifier = Modifier
                .width(32.dp)
                .height(72.dp)
                .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                .background(palette.matteWell)
                .border(
                    width = if (isLow) 1.5.dp else 1.dp,
                    color = if (isLow) palette.alertVenetian else palette.hairline,
                    shape = RoundedCornerShape(StudioPalette.BadgeRadius)
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(animatedLevel)
                    .background(channelMeta.fillColor.copy(alpha = if (isPlaceholder) 0.42f else 1f))
            )

            // High-contrast graduated tick marks visible across light/dark and grayscale
            val tickColor = if (palette.isDark) Color(0x66FFFFFF) else Color(0x44000000)
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (f in floatArrayOf(0.25f, 0.50f, 0.75f)) {
                    val y = size.height * (1f - f)
                    val tickWidth = if (f == 0.50f) size.width * 0.48f else size.width * 0.30f
                    drawLine(tickColor, Offset(0f, y), Offset(tickWidth, y), strokeWidth = 1.5f)
                }
            }
        }

        // Tabular percentage + accessible low-ink label
        Text(
            text = when {
                !isKnown -> "--"
                isLow -> "$clampedPercent% LOW"
                else -> "$clampedPercent%"
            },
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = if (isLow) palette.alertVenetian else palette.inkPrimary
            ).tabular(),
            maxLines = 1
        )

        Text(
            text = channelMeta.shortLabel,
            style = MaterialTheme.typography.labelSmall,
            color = palette.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class InkChannelMeta(
    val code: String,
    val shortLabel: String,
    val fullName: String,
    val fillColor: Color
)

private fun resolveInkChannelMeta(name: String, colorHex: Long?, isDark: Boolean): InkChannelMeta {
    val lower = name.lowercase()
    return when {
        lower.contains("cyan") || lower.contains("(c)") -> InkChannelMeta(
            code = "C",
            shortLabel = "Cyan",
            fullName = "Cyan",
            fillColor = colorHex?.let(::Color) ?: Color(0xFF009FE3)
        )
        lower.contains("magenta") || lower.contains("(m)") -> InkChannelMeta(
            code = "M",
            shortLabel = "Mag",
            fullName = "Magenta",
            fillColor = colorHex?.let(::Color) ?: Color(0xFFE5007D)
        )
        lower.contains("yellow") || lower.contains("(y)") -> InkChannelMeta(
            code = "Y",
            shortLabel = "Yel",
            fullName = "Yellow",
            fillColor = colorHex?.let(::Color) ?: Color(0xFFE8A600)
        )
        else -> InkChannelMeta(
            code = "K",
            shortLabel = "Black",
            fullName = "Black",
            fillColor = colorHex?.let(::Color) ?: if (isDark) Color(0xFF6B7785) else Color(0xFF18222C)
        )
    }
}

@Composable
fun MaintenanceConfirmationDialog(
    action: MaintenanceAction,
    printerName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = StudioPalette.current
    val isPowerClean = action == MaintenanceAction.POWER_CLEAN

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.sheetSurface,
        titleContentColor = palette.inkPrimary,
        textContentColor = palette.inkMuted,
        shape = RoundedCornerShape(StudioPalette.CardRadius),
        modifier = Modifier.dialogEntrance(),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(
                            if (isPowerClean) palette.alertVenetianSoft else palette.accentPressSoft,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isPowerClean) {
                        PowerCleanGlyph(tint = palette.alertVenetian, size = 18.dp)
                    } else {
                        HeadCleaningGlyph(tint = palette.accentPress, size = 18.dp)
                    }
                }
                Text(
                    text = if (isPowerClean) "Run Power Ink Flush?" else "Run Head Cleaning?",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.inkPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isPowerClean) {
                        "Sends a high-pressure ink line flush to $printerName. " +
                            "Power Ink Flush consumes ~15-20% of an ink tank and takes approximately 10 minutes."
                    } else {
                        "Sends a hardware head-cleaning cycle to $printerName to clear dried ink and banding. " +
                            "Run a Nozzle Check afterward to verify."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkPrimary
                )

                if (isPowerClean) {
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                        color = palette.alertVenetianSoft,
                        border = BorderStroke(1.dp, palette.alertVenetian.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Requirement: Ensure ink tanks are above 30% and transport valves are open.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.alertVenetian,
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
                    containerColor = if (isPowerClean) palette.alertVenetian else palette.accentPress,
                    contentColor = Color.White
                ),
                modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
            ) {
                Text(if (isPowerClean) "Run Flush" else "Clean Head", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                border = BorderStroke(1.dp, palette.hairline),
                modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
            ) {
                Text("Cancel", color = palette.inkPrimary)
            }
        }
    )
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    val palette = StudioPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = palette.inkMuted
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkPrimary,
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
        drawLine(tint, Offset(s * 0.18f, s * 0.25f), Offset(s * 0.82f, s * 0.25f), strokeWidth = sw * 1.2f, cap = StrokeCap.Round)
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
        drawCircle(tint, radius = s * 0.32f, center = Offset(s * 0.50f, s * 0.50f), style = stroke)
        drawLine(tint, Offset(s * 0.12f, s * 0.50f), Offset(s * 0.88f, s * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.50f, s * 0.12f), Offset(s * 0.50f, s * 0.88f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}
