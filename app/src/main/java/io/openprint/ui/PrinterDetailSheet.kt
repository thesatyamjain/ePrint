package io.openprint.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.openprint.engine.discovery.PrinterStore
import io.openprint.engine.discovery.SnmpDiscovery
import io.openprint.engine.discovery.SnmpPrinterDiagnostics
import io.openprint.engine.model.DiscoveredPrinter
import io.openprint.engine.model.InkSupply
import io.openprint.ui.theme.StudioBadgeTone
import io.openprint.ui.theme.StudioCard
import io.openprint.ui.theme.StudioHaptics
import io.openprint.ui.theme.StudioIconButton
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.StudioPrimaryButton
import io.openprint.ui.theme.StudioSecondaryButton
import io.openprint.ui.theme.StudioSectionLabel
import io.openprint.ui.theme.StudioSpacing
import io.openprint.ui.theme.StudioStatusBadge
import io.openprint.ui.theme.dialogEntrance
import io.openprint.ui.theme.tabular

/**
 * Design Read: Full-screen atelier inspector for a selected printer's live ink/toner
 * telemetry, SNMP Printer-MIB diagnostics, capabilities, and quick management actions.
 */
@Composable
fun PrinterDetailDialog(
    printer: DiscoveredPrinter,
    onOpenTools: () -> Unit,
    onPrinterRemoved: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = StudioPalette.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var refreshSeed by remember { mutableIntStateOf(0) }
    var isLoadingTelemetry by remember { mutableStateOf(false) }
    var snmpSupplies by remember(printer.id) { mutableStateOf<List<InkSupply>>(emptyList()) }
    var diagnostics by remember(printer.id) { mutableStateOf<SnmpPrinterDiagnostics?>(null) }
    var telemetryError by remember(printer.id) { mutableStateOf<String?>(null) }

    val isNetworkPrinter = !printer.isUsb && !printer.isBluetooth && printer.host.isNotBlank()

    LaunchedEffect(printer.id, refreshSeed) {
        if (!isNetworkPrinter || !PrinterStore.isSnmpDiscoveryEnabled(context)) {
            isLoadingTelemetry = false
            return@LaunchedEffect
        }
        isLoadingTelemetry = true
        telemetryError = null
        runCatching {
            val supplies = SnmpDiscovery.queryInkSupplies(printer.host)
            val diag = SnmpDiscovery.queryPrinterDiagnostics(printer.host)
            supplies to diag
        }.onSuccess { (supplies, diag) ->
            snmpSupplies = supplies
            diagnostics = diag
        }.onFailure { err ->
            telemetryError = err.message ?: "Unable to reach printer over SNMP"
        }
        isLoadingTelemetry = false
    }

    val effectiveSupplies = remember(printer.capabilities?.inkSupplies, snmpSupplies) {
        val ippSupplies = printer.capabilities?.inkSupplies.orEmpty()
        if (ippSupplies.isNotEmpty()) ippSupplies else snmpSupplies
    }
    val caps = printer.capabilities
    val stateTone = when {
        caps?.state?.equals("stopped", ignoreCase = true) == true -> StudioBadgeTone.Alert
        caps?.state?.equals("processing", ignoreCase = true) == true -> StudioBadgeTone.Accent
        else -> StudioBadgeTone.Ready
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = c.paperCanvas,
            modifier = Modifier
                .fillMaxSize()
                .dialogEntrance(initialScale = 0.98f, durationMillis = 220)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Printer Details",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = c.inkPrimary
                        )
                        Text(
                            text = printer.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isNetworkPrinter) {
                            StudioIconButton(
                                onClick = {
                                    StudioHaptics.tick(haptic)
                                    refreshSeed++
                                },
                                contentDescription = "Refresh printer telemetry"
                            ) {
                                StudioIcons.Reset(tint = c.inkPrimary, size = 18.dp)
                            }
                        }
                        StudioIconButton(
                            onClick = onDismiss,
                            contentDescription = "Close printer details"
                        ) {
                            StudioIcons.Close(tint = c.inkPrimary, size = 18.dp)
                        }
                    }
                }
                HorizontalDivider(color = c.hairline)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                ) {
                    // Identity & connection
                    StudioCard(containerColor = c.sheetSurface) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = printer.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.inkPrimary
                                )
                                if (printer.makeAndModel.isNotBlank()) {
                                    Text(
                                        text = printer.makeAndModel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.inkMuted
                                    )
                                }
                            }
                            StudioStatusBadge(
                                text = caps?.state?.replaceFirstChar { it.uppercase() } ?: "Ready",
                                tone = stateTone
                            )
                        }
                        HorizontalDivider(color = c.hairline)
                        DetailKeyValueRow("Transport", printer.transport.label)
                        DetailKeyValueRow(
                            "Address",
                            when {
                                printer.isUsb -> printer.usbDeviceName ?: "USB OTG"
                                printer.isBluetooth -> printer.bluetoothAddress ?: "Bluetooth SPP"
                                else -> printer.ippPrinterUri()
                            }
                        )
                        DetailKeyValueRow("Discovery", printer.discoverySource)
                    }

                    // Ink & toner levels
                    StudioSectionLabel("Ink & Toner Supplies")
                    StudioCard(containerColor = c.sheetSurface) {
                        when {
                            isLoadingTelemetry && effectiveSupplies.isEmpty() -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = c.accentPress
                                    )
                                    Text(
                                        text = "Querying ink & toner levels…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.inkMuted
                                    )
                                }
                            }
                            effectiveSupplies.isNotEmpty() -> {
                                effectiveSupplies.forEachIndexed { idx, supply ->
                                    if (idx > 0) HorizontalDivider(color = c.hairline)
                                    SupplyLevelRow(supply = supply)
                                }
                            }
                            else -> {
                                Text(
                                    text = telemetryError
                                        ?: "No ink or toner telemetry reported by this printer.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.inkMuted
                                )
                            }
                        }
                    }

                    // SNMP Diagnostics
                    if (diagnostics != null) {
                        val diag = diagnostics!!
                        StudioSectionLabel("Hardware Telemetry")
                        StudioCard(containerColor = c.sheetSurface) {
                            diag.totalPageCount?.let { count ->
                                DetailKeyValueRow("Total Pages Printed", count.toString(), tabular = true)
                            }
                            diag.serialNumber?.takeIf { it.isNotBlank() }?.let { serial ->
                                DetailKeyValueRow("Serial Number", serial)
                            }
                            if (diag.alertMessages.isNotEmpty()) {
                                HorizontalDivider(color = c.hairline)
                                diag.alertMessages.forEach { alert ->
                                    Text(
                                        text = alert,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.alertVenetian
                                    )
                                }
                            } else if (diag.totalPageCount == null && diag.serialNumber.isNullOrBlank()) {
                                Text(
                                    text = "Printer responded with no active hardware alerts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.inkMuted
                                )
                            }
                        }
                    }

                    // Capabilities
                    StudioSectionLabel("Capabilities")
                    StudioCard(containerColor = c.sheetSurface) {
                        if (caps == null) {
                            Text(
                                text = "Capabilities are queried over IPP when selected for printing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.inkMuted
                            )
                        } else {
                            DetailKeyValueRow("Color Output", if (caps.colorSupported) "Supported" else "Monochrome only")
                            DetailKeyValueRow("Duplex (2-Sided)", if (caps.duplexSupported) "Supported" else "One-sided only")
                            DetailKeyValueRow("Max Copies", caps.maxCopies.toString(), tabular = true)
                            val formats = buildList {
                                if (caps.supportsPdf) add("PDF")
                                if (caps.supportsPwgRaster) add("PWG Raster")
                                if (caps.supportsUrf) add("URF")
                                if (caps.supportsJpeg) add("JPEG")
                            }.ifEmpty { listOf("Standard Raster") }
                            DetailKeyValueRow("Formats", formats.joinToString(" · "))
                            if (caps.pwgRasterResolutionsSupported.isNotEmpty()) {
                                DetailKeyValueRow(
                                    "Resolutions",
                                    caps.pwgRasterResolutionsSupported.distinct().sorted().joinToString(", ") { "${it} DPI" },
                                    tabular = true
                                )
                            }
                        }
                    }

                    // Actions
                    StudioPrimaryButton(
                        label = "Open Tools & Maintenance",
                        onClick = {
                            StudioHaptics.tick(haptic)
                            onDismiss()
                            onOpenTools()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isNetworkPrinter) {
                        StudioSecondaryButton(
                            label = "Open Printer Web Console",
                            onClick = {
                                StudioHaptics.tick(haptic)
                                val url = "http://${printer.host}"
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (printer.discoverySource == "Saved") {
                        StudioSecondaryButton(
                            label = "Remove Saved Printer",
                            onClick = {
                                StudioHaptics.impact(haptic)
                                PrinterStore.removeManualPrinter(context, printer)
                                onPrinterRemoved()
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(StudioSpacing.lg))
                }
            }
        }
    }
}

@Composable
private fun DetailKeyValueRow(
    label: String,
    value: String,
    tabular: Boolean = false
) {
    val c = StudioPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = c.inkMuted
        )
        Spacer(Modifier.size(StudioSpacing.md))
        Text(
            text = value,
            style = if (tabular) MaterialTheme.typography.bodySmall.tabular() else MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = c.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SupplyLevelRow(supply: InkSupply) {
    val c = StudioPalette.current
    val pct = supply.levelPercent.coerceIn(0, 100)
    val swatchColor = supply.colorHex?.let { Color(it) } ?: c.inkPrimary
    val barColor = if (pct <= 15) c.alertVenetian else swatchColor

    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                )
                Text(
                    text = supply.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = c.inkPrimary
                )
            }
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.labelMedium.tabular(),
                fontWeight = FontWeight.SemiBold,
                color = if (pct <= 15) c.alertVenetian else c.inkMuted
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(StudioPalette.PillRadius))
                .background(c.matteWell)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = (pct / 100f).coerceAtLeast(0.02f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(StudioPalette.PillRadius))
                    .background(barColor)
            )
        }
    }
}
