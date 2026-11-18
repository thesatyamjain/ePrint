package io.openprint.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.openprint.engine.discovery.PrinterStore
import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.PaperSize
import io.openprint.ui.theme.OpenPrintTheme
import io.openprint.ui.theme.StudioHaptics
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.enableStudioEdgeToEdge
import io.openprint.ui.theme.pressDamp

/**
 * Design Read: Warm tactile editorial canvas with inset-grouped cards, geometric badge icons,
 * crisp hairline dividers, and responsive haptic toggles.
 *
 * Linked cleanly from Android PrintService (@xml/printservice) and from the OpenPrint Studio header.
 */
class PrintSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableStudioEdgeToEdge()
        setContent {
            OpenPrintTheme {
                SettingsScreen()
            }
        }
    }

    @Composable
    private fun SettingsScreen() {
        val haptic = LocalHapticFeedback.current
        var snmpEnabled by remember { mutableStateOf(PrinterStore.isSnmpDiscoveryEnabled(this@PrintSettingsActivity)) }
        var escprFallback by remember { mutableStateOf(PrinterStore.isEscprFallbackEnabled(this@PrintSettingsActivity)) }
        var lastPrinterName by remember { mutableStateOf(PrinterStore.getLastSelectedPrinterName(this@PrintSettingsActivity)) }
        var lastPrinterHost by remember { mutableStateOf(PrinterStore.getLastSelectedPrinterHost(this@PrintSettingsActivity)) }
        var defaultOptions by remember { mutableStateOf(PrinterStore.loadDefaultPrintOptions(this@PrintSettingsActivity)) }
        var showResetDialog by remember { mutableStateOf(false) }
        var resetNotification by remember { mutableStateOf<String?>(null) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioPalette.PaperCanvas)
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Navigation Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                    .pressDamp()
                    .clickable(role = Role.Button) {
                        StudioHaptics.tick(haptic)
                        finish()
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
                    text = "Settings",
                    style = MaterialTheme.typography.headlineLarge,
                    color = StudioPalette.InkPrimary
                )
                Text(
                    text = "Printing defaults, discovery protocols, and system integration.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioPalette.InkMuted
                )
            }

            if (resetNotification != null) {
                Surface(
                    shape = RoundedCornerShape(StudioPalette.ControlRadius),
                    color = StudioPalette.ReadyPineSoft,
                    border = BorderStroke(1.dp, StudioPalette.ReadyPine.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StudioIcons.Checkmark(tint = StudioPalette.ReadyPine, size = 16.dp)
                        Text(
                            text = resetNotification.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioPalette.ReadyPine
                        )
                    }
                }
            }

            // Card 1: Default Print Setup (Sides, Color, Paper Size)
            SettingsGroupCard(
                title = "Default Print Setup",
                subtitle = "Pre-configured settings applied automatically when preparing new print jobs."
            ) {
                // Preferred destination status
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioPalette.MatteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingBadgeIcon {
                        StudioIcons.Printer(tint = StudioPalette.AccentPress, size = 18.dp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Preferred Printer",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioPalette.InkMuted
                        )
                        Text(
                            text = lastPrinterName ?: lastPrinterHost ?: "Auto-detect nearest printer",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioPalette.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (lastPrinterName != null && lastPrinterHost != null && lastPrinterName != lastPrinterHost) {
                            Text(
                                text = lastPrinterHost!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioPalette.InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(color = StudioPalette.Hairline)

                // Paper Size Selector Row
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SettingBadgeIcon {
                            StudioIcons.Document(tint = StudioPalette.InkPrimary, size = 16.dp)
                        }
                        Column {
                            Text(
                                text = "Default Paper Size",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioPalette.InkPrimary
                            )
                            Text(
                                text = "Format for standard unconstrained documents",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioPalette.InkMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(PaperSize.A4, PaperSize.LETTER, PaperSize.PHOTO_4X6, PaperSize.A5).forEach { size ->
                            val selected = defaultOptions.paperSize == size
                            PillOption(
                                label = size.label,
                                selected = selected,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (defaultOptions.paperSize != size) {
                                        StudioHaptics.tick(haptic)
                                        val updated = defaultOptions.copy(paperSize = size)
                                        defaultOptions = updated
                                        PrinterStore.saveDefaultPrintOptions(this@PrintSettingsActivity, updated)
                                        resetNotification = null
                                    }
                                }
                            )
                        }
                    }
                }

                HorizontalDivider(color = StudioPalette.Hairline)

                // Color Mode Selector Row
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SettingBadgeIcon {
                            StudioIcons.Sliders(tint = StudioPalette.InkPrimary, size = 16.dp)
                        }
                        Column {
                            Text(
                                text = "Default Color Mode",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioPalette.InkPrimary
                            )
                            Text(
                                text = "Color reproduction or monochrome black ink",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioPalette.InkMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ColorMode.entries.forEach { mode ->
                            val selected = defaultOptions.colorMode == mode
                            PillOption(
                                label = mode.label,
                                selected = selected,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (defaultOptions.colorMode != mode) {
                                        StudioHaptics.tick(haptic)
                                        val updated = defaultOptions.copy(colorMode = mode)
                                        defaultOptions = updated
                                        PrinterStore.saveDefaultPrintOptions(this@PrintSettingsActivity, updated)
                                        resetNotification = null
                                    }
                                }
                            )
                        }
                    }
                }

                HorizontalDivider(color = StudioPalette.Hairline)

                // Duplex Sides Selector Row
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SettingBadgeIcon {
                            StudioIcons.Document(tint = StudioPalette.InkPrimary, size = 16.dp)
                        }
                        Column {
                            Text(
                                text = "Default Two-Sided Printing",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioPalette.InkPrimary
                            )
                            Text(
                                text = "Print on both sides of each sheet",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioPalette.InkMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            DuplexMode.SIMPLEX to "1-Sided",
                            DuplexMode.LONG_EDGE to "2-Sided (Long)",
                            DuplexMode.SHORT_EDGE to "2-Sided (Short)"
                        ).forEach { (mode, label) ->
                            val selected = defaultOptions.duplexMode == mode
                            PillOption(
                                label = label,
                                selected = selected,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (defaultOptions.duplexMode != mode) {
                                        StudioHaptics.tick(haptic)
                                        val updated = defaultOptions.copy(duplexMode = mode)
                                        defaultOptions = updated
                                        PrinterStore.saveDefaultPrintOptions(this@PrintSettingsActivity, updated)
                                        resetNotification = null
                                    }
                                }
                            )
                        }
                    }
                }

                HorizontalDivider(color = StudioPalette.Hairline)

                // Fit to Printable Page Toggle Row
                SettingToggleRow(
                    title = "Fit to Printable Margins",
                    subtitle = "Scales documents inside the printable imageable area to prevent edge clipping.",
                    technicalNote = "Safe margins: 4.2mm",
                    checked = defaultOptions.fitToPage,
                    onCheckedChange = { checked ->
                        StudioHaptics.tick(haptic)
                        val updated = defaultOptions.copy(fitToPage = checked)
                        defaultOptions = updated
                        PrinterStore.saveDefaultPrintOptions(this@PrintSettingsActivity, updated)
                        resetNotification = null
                    }
                )
            }

            // Card 2: Discovery & Hardware Protocols
            SettingsGroupCard(
                title = "Connection & Network",
                subtitle = "How the app finds and connects to printers on your network."
            ) {
                // SNMP Deep Search
                SettingToggleRow(
                    title = "Extended Wi-Fi Search (SNMP)",
                    subtitle = "Finds printers that don't appear in standard Wi-Fi discovery.",
                    technicalNote = "Network broadcast probe (port 161)",
                    badgeIcon = {
                        StudioIcons.RadarScan(tint = StudioPalette.AccentPress, size = 18.dp)
                    },
                    checked = snmpEnabled,
                    onCheckedChange = { checked ->
                        StudioHaptics.tick(haptic)
                        snmpEnabled = checked
                        PrinterStore.setSnmpDiscoveryEnabled(this@PrintSettingsActivity, checked)
                    }
                )

                HorizontalDivider(color = StudioPalette.Hairline)

                // ESC/P-R Direct Fallback
                SettingToggleRow(
                    title = "Direct Print Fallback",
                    subtitle = "Automatically retries using a direct connection if standard printing fails.",
                    technicalNote = "Direct socket fallback",
                    badgeIcon = {
                        StudioIcons.Chip(tint = StudioPalette.AccentPress, size = 18.dp)
                    },
                    checked = escprFallback,
                    onCheckedChange = { checked ->
                        StudioHaptics.tick(haptic)
                        escprFallback = checked
                        PrinterStore.setEscprFallbackEnabled(this@PrintSettingsActivity, checked)
                    }
                )

                HorizontalDivider(color = StudioPalette.Hairline)

                // Manual Setup Navigation Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                        .pressDamp()
                        .clickable(role = Role.Button) {
                            StudioHaptics.tick(haptic)
                            startActivity(Intent(this@PrintSettingsActivity, AddPrintersActivity::class.java))
                        }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingBadgeIcon {
                        StudioIcons.Plus(tint = StudioPalette.InkPrimary, size = 16.dp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Add Printer Manually",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioPalette.InkPrimary
                        )
                        Text(
                            text = "Connect directly using the printer's IP address or hostname",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioPalette.InkMuted
                        )
                    }
                    StudioIcons.Chevron(tint = StudioPalette.InkMuted, pointRight = true, size = 16.dp)
                }
            }

            // Card 3: Android System Print Service Bridge
            SettingsGroupCard(
                title = "Android System Print Service",
                subtitle = "Print directly from Chrome, Google Drive, WhatsApp, Files, and Photos."
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                        .pressDamp()
                        .clickable(role = Role.Button) {
                            StudioHaptics.tick(haptic)
                            runCatching { startActivity(Intent(Settings.ACTION_PRINT_SETTINGS)) }
                                .onFailure { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
                        }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingBadgeIcon {
                        StudioIcons.ExternalLink(tint = StudioPalette.AccentPress, size = 16.dp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "System Print Services",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioPalette.InkPrimary
                        )
                        Text(
                            text = "Ensure OpenPrint PrintService is toggled On in Android system settings.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioPalette.InkMuted
                        )
                    }
                    StudioIcons.Chevron(tint = StudioPalette.InkMuted, pointRight = true, size = 16.dp)
                }
            }

            // Card 4: Reset & Storage (Destructive Action with Confirmation Dialog)
            SettingsGroupCard(
                title = "Reset & Storage",
                subtitle = "Manage cached equipment parameters and restore factory settings.",
                borderColor = StudioPalette.AlertVenetian.copy(alpha = 0.25f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    SettingBadgeIcon(containerColor = StudioPalette.AlertVenetianSoft) {
                        StudioIcons.AlertTriangle(tint = StudioPalette.AlertVenetian, size = 16.dp)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Reset All Print Preferences",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioPalette.AlertVenetian
                        )
                        Text(
                            text = "Restores default paper size (A4), color mode (Color), duplex (1-Sided), and clears your preferred printer memory. Manually saved IP entries are preserved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioPalette.InkMuted
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        StudioHaptics.tick(haptic)
                        showResetDialog = true
                    },
                    shape = RoundedCornerShape(StudioPalette.ControlRadius),
                    border = BorderStroke(1.dp, StudioPalette.AlertVenetian),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = StudioPalette.AlertVenetian
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressDamp()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StudioIcons.Reset(tint = StudioPalette.AlertVenetian, size = 15.dp)
                        Text(
                            text = "Reset to Standard Defaults",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        // Reset Confirmation Dialog
        if (showResetDialog) {
            AlertDialog(
                onDismissRequest = { showResetDialog = false },
                containerColor = StudioPalette.SheetSurface,
                titleContentColor = StudioPalette.InkPrimary,
                textContentColor = StudioPalette.InkMuted,
                shape = RoundedCornerShape(StudioPalette.CardRadius),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StudioIcons.AlertTriangle(tint = StudioPalette.AlertVenetian, size = 20.dp)
                        Text(
                            text = "Reset Preferences?",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                text = {
                    Text(
                        text = "Are you sure you want to reset all print options back to factory defaults (A4, Color, One-sided) and clear your preferred printer? This cannot be undone.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            StudioHaptics.impact(haptic)
                            PrinterStore.resetDefaultPreferences(this@PrintSettingsActivity)
                            lastPrinterName = null
                            lastPrinterHost = null
                            defaultOptions = PrinterStore.loadDefaultPrintOptions(this@PrintSettingsActivity)
                            resetNotification = "Preferences successfully restored to factory defaults."
                            showResetDialog = false
                        }
                    ) {
                        Text(
                            text = "Reset Everything",
                            color = StudioPalette.AlertVenetian,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showResetDialog = false }) {
                        Text(
                            text = "Cancel",
                            color = StudioPalette.InkPrimary
                        )
                    }
                }
            )
        }
    }

    @Composable
    private fun SettingsGroupCard(
        title: String,
        subtitle: String,
        borderColor: Color = StudioPalette.Hairline,
        content: @Composable () -> Unit
    ) {
        Surface(
            shape = RoundedCornerShape(StudioPalette.CardRadius),
            color = StudioPalette.SheetSurface,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = StudioPalette.InkPrimary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioPalette.InkMuted
                    )
                }
                content()
            }
        }
    }

    @Composable
    private fun SettingBadgeIcon(
        containerColor: Color = StudioPalette.MatteWell,
        icon: @Composable () -> Unit
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(containerColor, RoundedCornerShape(StudioPalette.BadgeRadius)),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
    }

    @Composable
    private fun PillOption(
        label: String,
        selected: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Surface(
            shape = RoundedCornerShape(StudioPalette.ControlRadius),
            color = if (selected) StudioPalette.AccentPressSoft else StudioPalette.MatteWell,
            border = BorderStroke(
                1.dp,
                if (selected) StudioPalette.AccentPress else StudioPalette.Hairline
            ),
            modifier = modifier
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .pressDamp()
                .clickable(role = Role.RadioButton, onClick = onClick)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) StudioPalette.AccentPressInk else StudioPalette.InkPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp, horizontal = 4.dp)
            )
        }
    }

    @Composable
    private fun SettingToggleRow(
        title: String,
        subtitle: String,
        technicalNote: String? = null,
        badgeIcon: (@Composable () -> Unit)? = null,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (badgeIcon != null) {
                SettingBadgeIcon {
                    badgeIcon()
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioPalette.InkPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioPalette.InkMuted
                )
                if (technicalNote != null) {
                    Text(
                        text = technicalNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioPalette.InkSubtle
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = StudioPalette.SheetSurface,
                    checkedTrackColor = StudioPalette.AccentPress,
                    uncheckedThumbColor = StudioPalette.InkMuted,
                    uncheckedTrackColor = StudioPalette.MatteWell,
                    uncheckedBorderColor = StudioPalette.Hairline
                )
            )
        }
    }
}
