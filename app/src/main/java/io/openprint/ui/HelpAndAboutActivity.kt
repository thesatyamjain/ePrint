package io.openprint.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.openprint.BuildConfig
import io.openprint.engine.discovery.PrinterStore
import io.openprint.ui.theme.OpenPrintTheme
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
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.enableStudioEdgeToEdge
import io.openprint.ui.theme.tabular

/**
 * Design Read: Inset-grouped atelier Help, Troubleshooting & About screen matching
 * PrintSettingsActivity with >=44dp touch targets and full light/dark StudioPalette support.
 */
class HelpAndAboutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableStudioEdgeToEdge()
        setContent {
            OpenPrintTheme {
                HelpAndAboutScreen()
            }
        }
    }

    @Composable
    private fun HelpAndAboutScreen() {
        val c = StudioPalette.current
        val haptic = LocalHapticFeedback.current
        var showWelcomeReplay by rememberSaveable { mutableStateOf(false) }

        if (showWelcomeReplay) {
            OnboardingScreen(
                onComplete = {
                    PrinterStore.setOnboardingCompleted(this@HelpAndAboutActivity, true)
                    showWelcomeReplay = false
                }
            )
            return
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioIconButton(
                    onClick = { finish() },
                    contentDescription = "Back"
                ) {
                    StudioIcons.Chevron(tint = c.inkPrimary, pointRight = false, size = 18.dp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Help & About",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = c.inkPrimary
                    )
                    Text(
                        text = "Troubleshooting & local-first info",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.inkMuted
                    )
                }
            }

            // App Identity
            StudioCard(containerColor = c.sheetSurface) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "OpenPrint",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = c.inkPrimary
                        )
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} · Apache-2.0",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = c.inkMuted
                        )
                    }
                    StudioStatusBadge(
                        text = "LAN-Only",
                        tone = StudioBadgeTone.Ready
                    )
                }
                HorizontalDivider(color = c.hairline)
                Text(
                    text = "Driverless IPP, eSCL AirScan, USB OTG, and Bluetooth ESC/POS printing directly on-device. No cloud relays, accounts, or vendor binaries.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.inkMuted
                )
            }

            // Troubleshooting Guide
            StudioSectionLabel("Troubleshooting")
            StudioCard(containerColor = c.sheetSurface) {
                TroubleshootingTopicRow(
                    title = "Printer not found over Wi-Fi",
                    body = "Ensure your phone and printer are on the same Wi-Fi subnet without AP/client isolation. If mDNS is blocked on your router, tap Add Printer and enter the printer's IP (port 631 for IPP, or 9100 for Raw ESC/P-R)."
                )
                HorizontalDivider(color = c.hairline)
                TroubleshootingTopicRow(
                    title = "USB OTG printer not detected",
                    body = "Use a data-capable USB OTG adapter/cable, connect the printer while powered on, and accept the Android USB host permission prompt."
                )
                HorizontalDivider(color = c.hairline)
                TroubleshootingTopicRow(
                    title = "Bluetooth thermal printer setup",
                    body = "Pair your ESC/POS thermal printer in Android Bluetooth Settings first, then select it from the printer list in OpenPrint."
                )
                HorizontalDivider(color = c.hairline)
                TroubleshootingTopicRow(
                    title = "Blank, cropped, or misaligned pages",
                    body = "Enable Fit to Page in Print Options, verify the selected Paper Size matches your tray, or run a Nozzle Check / Head Alignment in Tools & Wi-Fi."
                )
            }

            // Quick Actions
            StudioSectionLabel("Actions")
            StudioPrimaryButton(
                label = "Replay Welcome Guide",
                onClick = {
                    StudioHaptics.tick(haptic)
                    showWelcomeReplay = true
                },
                modifier = Modifier.fillMaxWidth()
            )
            StudioSecondaryButton(
                label = "Open Print Settings",
                onClick = {
                    StudioHaptics.tick(haptic)
                    startActivity(Intent(this@HelpAndAboutActivity, PrintSettingsActivity::class.java))
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(StudioSpacing.lg))
        }
    }

    @Composable
    private fun TroubleshootingTopicRow(
        title: String,
        body: String
    ) {
        val c = StudioPalette.current
        var expanded by rememberSaveable(title) { mutableStateOf(false) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(StudioPalette.ControlRadius))
                .bouncyClickable(targetScale = 0.99f, role = Role.Button) {
                    expanded = !expanded
                }
                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                .padding(vertical = StudioSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c.inkPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (expanded) "Hide" else "Show",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c.accentPressInk
                )
            }
            AnimatedVisibility(visible = expanded) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.inkMuted,
                    modifier = Modifier.padding(top = StudioSpacing.xs)
                )
            }
        }
    }
}
