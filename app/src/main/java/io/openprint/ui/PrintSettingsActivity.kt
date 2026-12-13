package io.openprint.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.openprint.BuildConfig
import io.openprint.engine.discovery.PrinterStore
import io.openprint.engine.model.ColorMode
import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.PaperSize
import io.openprint.engine.update.OtaUpdateManager
import kotlinx.coroutines.launch
import io.openprint.ui.theme.OpenPrintTheme
import io.openprint.ui.theme.StudioBadgeTone
import io.openprint.ui.theme.StudioCard
import io.openprint.ui.theme.StudioChoiceChip
import io.openprint.ui.theme.StudioHaptics
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioMotion
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.StudioSectionLabel
import io.openprint.ui.theme.StudioSegmentedControl
import io.openprint.ui.theme.StudioSpacing
import io.openprint.ui.theme.StudioStatusBadge
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.dialogEntrance
import io.openprint.ui.theme.enableStudioEdgeToEdge
import io.openprint.ui.theme.isReducedMotion
import io.openprint.ui.theme.pressDamp

/**
 * Design Read: Apple HIG inset-grouped settings canvas with >=44dp touch targets,
 * crisp hairline dividers, and full light/dark WCAG AA contrast via StudioPalette.current.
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
        val palette = StudioPalette.current
        val reducedMotion = isReducedMotion()
        val scope = rememberCoroutineScope()

        var snmpEnabled by remember { mutableStateOf(PrinterStore.isSnmpDiscoveryEnabled(this@PrintSettingsActivity)) }
        var escprFallback by remember { mutableStateOf(PrinterStore.isEscprFallbackEnabled(this@PrintSettingsActivity)) }
        var lastPrinterName by remember { mutableStateOf(PrinterStore.getLastSelectedPrinterName(this@PrintSettingsActivity)) }
        var lastPrinterHost by remember { mutableStateOf(PrinterStore.getLastSelectedPrinterHost(this@PrintSettingsActivity)) }
        var showPreferredPrinterDialog by remember { mutableStateOf(false) }
        val savedPrinters = remember(showPreferredPrinterDialog) {
            PrinterStore.loadManualPrinters(this@PrintSettingsActivity)
        }
        var defaultOptions by remember { mutableStateOf(PrinterStore.loadDefaultPrintOptions(this@PrintSettingsActivity)) }
        var autoCheckUpdates by remember { mutableStateOf(OtaUpdateManager.isAutoCheckEnabled(this@PrintSettingsActivity)) }
        var checkingUpdates by remember { mutableStateOf(false) }
        var updateStatusText by remember { mutableStateOf<String?>(null) }
        var updateIsError by remember { mutableStateOf(false) }
        var availableUpdate by remember { mutableStateOf<OtaUpdateManager.OtaRelease?>(null) }
        var showResetDialog by remember { mutableStateOf(false) }
        var resetNotification by remember { mutableStateOf<String?>(null) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.paperCanvas)
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = StudioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)
        ) {
            // Top Navigation Bar (>=44dp touch target)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                    .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                    .bouncyClickable(role = Role.Button) { finish() }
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
                    text = "Settings",
                    style = MaterialTheme.typography.headlineLarge,
                    color = palette.inkPrimary
                )
                Text(
                    text = "Printing defaults, discovery protocols, and system integration",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkMuted
                )
            }

            AnimatedVisibility(
                visible = resetNotification != null,
                enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(StudioMotion.QuickDurationMs)) + expandVertically(),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(StudioMotion.QuickDurationMs)) + shrinkVertically()
            ) {
                resetNotification?.let { notice ->
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        color = palette.readyPineSoft,
                        border = BorderStroke(1.dp, palette.readyPine.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                        ) {
                            StudioIcons.Checkmark(tint = palette.readyPine, size = 16.dp)
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (palette.isDark) palette.inkPrimary else palette.readyPine
                            )
                        }
                    }
                }
            }

            // Group 1: Default Print Setup
            SettingsGroupCard(
                sectionLabel = "Default Print Setup",
                subtitle = "Applied automatically when preparing new print jobs."
            ) {
                // Preferred Printer Row (actionable: clear/unpin or pick a saved printer)
                val hasPinnedPrinter = lastPrinterName != null || lastPrinterHost != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                        .background(palette.matteWell, RoundedCornerShape(StudioPalette.ControlRadius))
                        .bouncyClickable(role = Role.Button) {
                            StudioHaptics.tick(haptic)
                            showPreferredPrinterDialog = true
                        }
                        .padding(horizontal = StudioSpacing.md, vertical = StudioSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                ) {
                    SettingBadgeIcon {
                        StudioIcons.Printer(tint = palette.accentPress, size = 18.dp)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Preferred Printer",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.inkMuted
                        )
                        Text(
                            text = lastPrinterName ?: lastPrinterHost ?: "Auto-detect nearest printer",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (lastPrinterName != null && lastPrinterHost != null && lastPrinterName != lastPrinterHost) {
                            Text(
                                text = lastPrinterHost.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (hasPinnedPrinter) {
                        TextButton(
                            onClick = {
                                StudioHaptics.tick(haptic)
                                PrinterStore.setLastSelectedPrinter(this@PrintSettingsActivity, null, null, null)
                                lastPrinterName = null
                                lastPrinterHost = null
                            }
                        ) {
                            Text(
                                text = "Unpin",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accentPress,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        StudioStatusBadge(
                            text = "Choose",
                            tone = StudioBadgeTone.Neutral,
                            leadingDot = false
                        )
                    }
                }

                HorizontalDivider(color = palette.hairline)

                // Paper Size Selector Row (>=44dp StudioChoiceChips)
                SettingSelectorGroup(
                    icon = { StudioIcons.Document(tint = palette.inkPrimary, size = 16.dp) },
                    title = "Default Paper Size",
                    subtitle = "Format for standard documents"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                    ) {
                        listOf(PaperSize.A4, PaperSize.LETTER, PaperSize.PHOTO_4X6, PaperSize.A5).forEach { size ->
                            StudioChoiceChip(
                                label = size.label,
                                selected = defaultOptions.paperSize == size,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (defaultOptions.paperSize != size) {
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

                HorizontalDivider(color = palette.hairline)

                // Color Mode Selector Row (StudioSegmentedControl >=44dp)
                SettingSelectorGroup(
                    icon = { StudioIcons.Sliders(tint = palette.inkPrimary, size = 16.dp) },
                    title = "Default Color Mode",
                    subtitle = "Full color or monochrome black ink"
                ) {
                    StudioSegmentedControl(
                        items = ColorMode.entries,
                        selectedItem = defaultOptions.colorMode,
                        labelProvider = { it.label },
                        onSelect = { mode ->
                            if (defaultOptions.colorMode != mode) {
                                val updated = defaultOptions.copy(colorMode = mode)
                                defaultOptions = updated
                                PrinterStore.saveDefaultPrintOptions(this@PrintSettingsActivity, updated)
                                resetNotification = null
                            }
                        }
                    )
                }

                HorizontalDivider(color = palette.hairline)

                // Duplex Sides Selector Row (>=44dp StudioChoiceChips)
                SettingSelectorGroup(
                    icon = { StudioIcons.Document(tint = palette.inkPrimary, size = 16.dp) },
                    title = "Default Two-Sided Printing",
                    subtitle = "Print on both sides of each sheet"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                    ) {
                        listOf(
                            DuplexMode.SIMPLEX to "1-Sided",
                            DuplexMode.LONG_EDGE to "2-Sided Long",
                            DuplexMode.SHORT_EDGE to "2-Sided Short"
                        ).forEach { (mode, label) ->
                            StudioChoiceChip(
                                label = label,
                                selected = defaultOptions.duplexMode == mode,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (defaultOptions.duplexMode != mode) {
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

                HorizontalDivider(color = palette.hairline)

                SettingToggleRow(
                    title = "Fit to Printable Margins",
                    subtitle = "Scales documents inside the imageable area to prevent edge clipping.",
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

            // Group 2: Connection & Network
            SettingsGroupCard(
                sectionLabel = "Connection & Network",
                subtitle = "How OpenPrint discovers and communicates with network printers."
            ) {
                SettingToggleRow(
                    title = "Extended Wi-Fi Search (SNMP)",
                    subtitle = "Finds printers that do not advertise via standard mDNS.",
                    technicalNote = "Network broadcast probe (port 161)",
                    badgeIcon = {
                        StudioIcons.RadarScan(tint = palette.accentPress, size = 18.dp)
                    },
                    checked = snmpEnabled,
                    onCheckedChange = { checked ->
                        StudioHaptics.tick(haptic)
                        snmpEnabled = checked
                        PrinterStore.setSnmpDiscoveryEnabled(this@PrintSettingsActivity, checked)
                    }
                )

                HorizontalDivider(color = palette.hairline)

                SettingToggleRow(
                    title = "Direct Print Fallback",
                    subtitle = "Retries via direct socket stream if standard IPP printing fails.",
                    technicalNote = "Direct socket fallback",
                    badgeIcon = {
                        StudioIcons.Chip(tint = palette.accentPress, size = 18.dp)
                    },
                    checked = escprFallback,
                    onCheckedChange = { checked ->
                        StudioHaptics.tick(haptic)
                        escprFallback = checked
                        PrinterStore.setEscprFallbackEnabled(this@PrintSettingsActivity, checked)
                    }
                )

                HorizontalDivider(color = palette.hairline)

                SettingsNavigationRow(
                    title = "Add Printer Manually",
                    subtitle = "Connect directly using an IP address or hostname",
                    badgeIcon = { StudioIcons.Plus(tint = palette.inkPrimary, size = 16.dp) },
                    onClick = {
                        startActivity(Intent(this@PrintSettingsActivity, AddPrintersActivity::class.java))
                    }
                )
            }

            // Group 3: Android System Print Service
            SettingsGroupCard(
                sectionLabel = "Android System Print Service",
                subtitle = "Print directly from Chrome, Drive, Files, and Photos."
            ) {
                SettingsNavigationRow(
                    title = "System Print Services",
                    subtitle = "Ensure OpenPrint LAN Service is toggled On in Android settings.",
                    badgeIcon = { StudioIcons.ExternalLink(tint = palette.accentPress, size = 16.dp) },
                    onClick = {
                        runCatching { startActivity(Intent(Settings.ACTION_PRINT_SETTINGS)) }
                            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
                    }
                )
            }

            // Group 4: App Updates (OTA)
            SettingsGroupCard(
                sectionLabel = "App Updates",
                subtitle = "Signed over-the-air updates from GitHub Releases (v${BuildConfig.VERSION_NAME})."
            ) {
                SettingToggleRow(
                    title = "Auto-check for updates",
                    subtitle = "Checks daily in the background on startup.",
                    technicalNote = "SHA-256 & signing certificate verified",
                    badgeIcon = {
                        StudioIcons.Checkmark(tint = palette.accentPress, size = 18.dp)
                    },
                    checked = autoCheckUpdates,
                    onCheckedChange = { checked ->
                        StudioHaptics.tick(haptic)
                        autoCheckUpdates = checked
                        OtaUpdateManager.setAutoCheckEnabled(this@PrintSettingsActivity, checked)
                    }
                )

                HorizontalDivider(color = palette.hairline)

                OutlinedButton(
                    enabled = !checkingUpdates,
                    onClick = {
                        StudioHaptics.tick(haptic)
                        checkingUpdates = true
                        updateStatusText = null
                        updateIsError = false
                        scope.launch {
                            val result = OtaUpdateManager.checkForUpdate()
                            OtaUpdateManager.markCheckedNow(this@PrintSettingsActivity)
                            checkingUpdates = false
                            result.onSuccess { check ->
                                when (check) {
                                    is OtaUpdateManager.OtaCheckResult.UpdateAvailable -> {
                                        OtaUpdateManager.setSkippedTag(this@PrintSettingsActivity, null)
                                        availableUpdate = check.release
                                        updateStatusText = "Update available: ${check.release.tagName}"
                                    }
                                    is OtaUpdateManager.OtaCheckResult.UpToDate -> {
                                        updateStatusText = "You are on the latest version (${check.latestTag})."
                                    }
                                }
                            }.onFailure { err ->
                                updateIsError = true
                                updateStatusText = err.message ?: "Could not check for updates."
                            }
                        }
                    },
                    shape = RoundedCornerShape(StudioPalette.ControlRadius),
                    border = BorderStroke(1.dp, palette.accentPress.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = palette.accentPressInk
                    ),
                    contentPadding = PaddingValues(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = 48.dp)
                        .pressDamp(enabled = !checkingUpdates)
                ) {
                    Text(
                        text = if (checkingUpdates) "Checking GitHub Releases…" else "Check for Updates",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (updateStatusText != null) {
                    Text(
                        text = updateStatusText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (updateIsError) palette.alertVenetian else palette.readyPine
                    )
                }
            }

            // Group 5: Help & About
            SettingsGroupCard(
                sectionLabel = "Help & About",
                subtitle = "Troubleshooting guides, local-first privacy details, and welcome walkthrough."
            ) {
                OutlinedButton(
                    onClick = {
                        StudioHaptics.tick(haptic)
                        startActivity(Intent(this@PrintSettingsActivity, HelpAndAboutActivity::class.java))
                    },
                    shape = RoundedCornerShape(StudioPalette.ControlRadius),
                    border = BorderStroke(1.dp, palette.hairline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = palette.inkPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = 48.dp)
                        .pressDamp()
                ) {
                    Text(
                        text = "Open Help, Troubleshooting & About",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Group 6: Reset & Storage
            SettingsGroupCard(
                sectionLabel = "Reset & Storage",
                subtitle = "Manage cached preferences and restore factory defaults.",
                borderColor = palette.alertVenetian.copy(alpha = 0.3f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                    verticalAlignment = Alignment.Top
                ) {
                    SettingBadgeIcon(containerColor = palette.alertVenetianSoft) {
                        StudioIcons.AlertTriangle(tint = palette.alertVenetian, size = 16.dp)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(StudioSpacing.xs)) {
                        Text(
                            text = "Reset All Print Preferences",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.alertVenetian
                        )
                        Text(
                            text = "Restores default paper size (A4), color mode (Color), duplex (1-Sided), and clears your preferred printer. Manually saved IP printers are preserved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkMuted
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        StudioHaptics.tick(haptic)
                        showResetDialog = true
                    },
                    shape = RoundedCornerShape(StudioPalette.ControlRadius),
                    border = BorderStroke(1.dp, palette.alertVenetian),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = palette.alertVenetian
                    ),
                    contentPadding = PaddingValues(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = 48.dp)
                        .pressDamp()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StudioIcons.Reset(tint = palette.alertVenetian, size = 15.dp)
                        Text(
                            text = "Reset to Standard Defaults",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(Modifier.height(StudioSpacing.lg))
        }

        if (availableUpdate != null) {
            OtaUpdateDialog(
                release = availableUpdate!!,
                showSkipAction = false,
                onDismiss = { availableUpdate = null }
            )
        }

        if (showPreferredPrinterDialog) {
            AlertDialog(
                onDismissRequest = { showPreferredPrinterDialog = false },
                containerColor = palette.sheetSurface,
                titleContentColor = palette.inkPrimary,
                textContentColor = palette.inkMuted,
                shape = RoundedCornerShape(StudioPalette.CardRadius),
                modifier = Modifier.dialogEntrance(),
                title = {
                    Text(
                        text = "Preferred Printer",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.inkPrimary
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                StudioHaptics.tick(haptic)
                                PrinterStore.setLastSelectedPrinter(this@PrintSettingsActivity, null, null, null)
                                lastPrinterName = null
                                lastPrinterHost = null
                                showPreferredPrinterDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Auto-detect nearest printer",
                                color = palette.inkPrimary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (savedPrinters.isEmpty()) {
                            Text(
                                text = "No saved printers yet. Add one by IP or select a discovered printer on the main screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkMuted
                            )
                        } else {
                            savedPrinters.forEach { saved ->
                                TextButton(
                                    onClick = {
                                        StudioHaptics.tick(haptic)
                                        PrinterStore.setLastSelectedPrinter(
                                            this@PrintSettingsActivity,
                                            saved.id,
                                            saved.host,
                                            saved.name
                                        )
                                        lastPrinterName = saved.name
                                        lastPrinterHost = saved.host
                                        showPreferredPrinterDialog = false
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${saved.name} (${saved.host})",
                                        color = palette.inkPrimary,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showPreferredPrinterDialog = false
                            startActivity(Intent(this@PrintSettingsActivity, AddPrintersActivity::class.java))
                        }
                    ) {
                        Text("Add Printer", color = palette.accentPress, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showPreferredPrinterDialog = false }) {
                        Text("Close", color = palette.inkMuted)
                    }
                }
            )
        }

        if (showResetDialog) {
            AlertDialog(
                onDismissRequest = { showResetDialog = false },
                containerColor = palette.sheetSurface,
                titleContentColor = palette.inkPrimary,
                textContentColor = palette.inkMuted,
                shape = RoundedCornerShape(StudioPalette.CardRadius),
                modifier = Modifier.dialogEntrance(),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
                    ) {
                        StudioIcons.AlertTriangle(tint = palette.alertVenetian, size = 20.dp)
                        Text(
                            text = "Reset Preferences?",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.inkPrimary
                        )
                    }
                },
                text = {
                    Text(
                        text = "Are you sure you want to reset all print options back to factory defaults (A4, Color, 1-Sided) and clear your preferred printer?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.inkMuted
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            StudioHaptics.impact(haptic)
                            PrinterStore.resetDefaultPreferences(this@PrintSettingsActivity)
                            lastPrinterName = null
                            lastPrinterHost = null
                            defaultOptions = PrinterStore.loadDefaultPrintOptions(this@PrintSettingsActivity)
                            resetNotification = "Preferences restored to factory defaults."
                            showResetDialog = false
                        },
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.alertVenetian,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                    ) {
                        Text("Reset Everything", fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = { showResetDialog = false },
                        shape = RoundedCornerShape(StudioPalette.ControlRadius),
                        border = BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier.defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                    ) {
                        Text("Cancel", color = palette.inkPrimary)
                    }
                }
            )
        }
    }

    @Composable
    private fun SettingsGroupCard(
        sectionLabel: String,
        subtitle: String,
        borderColor: Color? = null,
        content: @Composable () -> Unit
    ) {
        val palette = StudioPalette.current
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)) {
            Column(
                modifier = Modifier.padding(horizontal = StudioSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                StudioSectionLabel(text = sectionLabel)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkMuted
                )
            }
            StudioCard(
                borderColor = borderColor ?: palette.hairline,
                contentPadding = PaddingValues(StudioSpacing.lg)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)) {
                    content()
                }
            }
        }
    }

    @Composable
    private fun SettingSelectorGroup(
        icon: @Composable () -> Unit,
        title: String,
        subtitle: String,
        selector: @Composable () -> Unit
    ) {
        val palette = StudioPalette.current
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
            ) {
                SettingBadgeIcon(icon = icon)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.inkPrimary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkMuted
                    )
                }
            }
            selector()
        }
    }

    @Composable
    private fun SettingsNavigationRow(
        title: String,
        subtitle: String,
        badgeIcon: @Composable () -> Unit,
        onClick: () -> Unit
    ) {
        val palette = StudioPalette.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = 52.dp)
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .bouncyClickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingBadgeIcon(icon = badgeIcon)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkMuted
                )
            }
            StudioIcons.Chevron(tint = palette.inkMuted, pointRight = true, size = 16.dp)
        }
    }

    @Composable
    private fun SettingBadgeIcon(
        containerColor: Color? = null,
        icon: @Composable () -> Unit
    ) {
        val palette = StudioPalette.current
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(containerColor ?: palette.matteWell, RoundedCornerShape(StudioPalette.BadgeRadius)),
            contentAlignment = Alignment.Center
        ) {
            icon()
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
        val palette = StudioPalette.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = 52.dp)
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (badgeIcon != null) {
                SettingBadgeIcon(icon = badgeIcon)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkMuted
                )
                if (technicalNote != null) {
                    Text(
                        text = technicalNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.inkSubtle
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.sheetSurface,
                    checkedTrackColor = palette.accentPress,
                    uncheckedThumbColor = palette.inkMuted,
                    uncheckedTrackColor = palette.matteWell,
                    uncheckedBorderColor = palette.hairline
                )
            )
        }
    }
}
