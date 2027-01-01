package io.openprint.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import io.openprint.ui.theme.StudioBadgeTone
import io.openprint.ui.theme.StudioCard
import io.openprint.ui.theme.StudioHaptics
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.StudioPrimaryButton
import io.openprint.ui.theme.StudioSecondaryButton
import io.openprint.ui.theme.StudioSpacing
import io.openprint.ui.theme.StudioStatusBadge
import io.openprint.ui.theme.bouncyClickable
import io.openprint.ui.theme.tabular

/**
 * Design Read: 3-step atelier welcome & permission primer on warm cotton-paper / darkroom
 * charcoal with a single terracotta press accent, 8/12/24dp corner scale, and one-way exit.
 */
@Composable
fun OnboardingScreen(
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = StudioPalette.current
    val haptic = LocalHapticFeedback.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var permissionsRequested by rememberSaveable { mutableStateOf(false) }

    val permissionsToRequest = rememberOnboardingPermissions()
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionsRequested = true
    }

    BackHandler(enabled = step > 0) {
        step = (step - 1).coerceAtLeast(0)
    }

    Surface(
        color = c.paperCanvas,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = StudioSpacing.lg, vertical = StudioSpacing.md)
        ) {
            // Top bar: step counter + Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioStatusBadge(
                    text = "Step ${step + 1} of 3",
                    tone = StudioBadgeTone.Neutral
                )
                if (step < 2) {
                    Surface(
                        shape = RoundedCornerShape(StudioPalette.BadgeRadius),
                        color = c.sheetSurface,
                        border = BorderStroke(1.dp, c.hairline),
                        modifier = Modifier
                            .defaultMinSize(minWidth = StudioSpacing.MinTouchTarget, minHeight = StudioSpacing.MinTouchTarget)
                            .clip(RoundedCornerShape(StudioPalette.BadgeRadius))
                            .bouncyClickable(targetScale = 0.96f, role = Role.Button) {
                                StudioHaptics.tick(haptic)
                                onComplete()
                            }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                                .padding(horizontal = StudioSpacing.md)
                        ) {
                            Text(
                                text = "Skip",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = c.inkMuted
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(StudioSpacing.MinTouchTarget))
                }
            }

            Spacer(Modifier.height(StudioSpacing.md))

            // Progress dots
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
            ) {
                repeat(3) { index ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(StudioPalette.PillRadius))
                            .background(
                                if (index <= step) c.accentPress else c.hairline
                            )
                    )
                }
            }

            // Main step content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = StudioSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)
            ) {
                AnimatedContent(
                    targetState = step,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "onboarding_step"
                ) { currentStep ->
                    when (currentStep) {
                        0 -> OnboardingStepPrint()
                        1 -> OnboardingStepScan()
                        else -> OnboardingStepPrivacy(permissionsRequested = permissionsRequested)
                    }
                }
            }

            // Bottom CTA bar
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
            ) {
                if (step == 2 && !permissionsRequested && permissionsToRequest.isNotEmpty()) {
                    StudioSecondaryButton(
                        label = "Grant Bluetooth Access",
                        onClick = {
                            StudioHaptics.tick(haptic)
                            permissionLauncher.launch(permissionsToRequest.toTypedArray())
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.sm)
                ) {
                    if (step > 0) {
                        StudioSecondaryButton(
                            label = "Back",
                            onClick = {
                                StudioHaptics.tick(haptic)
                                step = (step - 1).coerceAtLeast(0)
                            },
                            modifier = Modifier.weight(0.38f)
                        )
                    }
                    StudioPrimaryButton(
                        label = if (step < 2) "Continue" else "Get Started",
                        onClick = {
                            StudioHaptics.impact(haptic)
                            if (step < 2) {
                                step += 1
                            } else {
                                onComplete()
                            }
                        },
                        modifier = Modifier.weight(if (step > 0) 0.62f else 1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingStepPrint() {
    val c = StudioPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)) {
        OnboardingHeroBadge(
            icon = { StudioIcons.Printer(tint = c.accentPress, size = 28.dp) }
        )
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)) {
            Text(
                text = "Driverless LAN Printing",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = c.inkPrimary
            )
            Text(
                text = "Print PDFs, photos, Office docs, and web pages directly over Wi-Fi, USB OTG, or Bluetooth — no cloud relays or vendor bloat.",
                style = MaterialTheme.typography.bodyLarge,
                color = c.inkMuted
            )
        }
        StudioCard(containerColor = c.sheetSurface) {
            OnboardingBulletRow(
                title = "Automatic mDNS & SNMP Discovery",
                detail = "Finds AirPrint, Mopria, and ESC/P-R printers on your local network."
            )
            HorizontalDivider(color = c.hairline)
            OnboardingBulletRow(
                title = "Live Proof & Layout Controls",
                detail = "Preview duplex flip, 2-up/4-up, ID-card 2-in-1, and brightness/contrast before ink hits paper."
            )
        }
    }
}

@Composable
private fun OnboardingStepScan() {
    val c = StudioPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)) {
        OnboardingHeroBadge(
            icon = { StudioIcons.Scanner(tint = c.scanAccent, size = 28.dp) },
            containerColor = c.scanAccentSoft
        )
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)) {
            Text(
                text = "AirScan & Camera Capture",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = c.inkPrimary
            )
            Text(
                text = "Pull multi-page scans from eSCL flatbed or ADF scanners, or capture pages with your camera and perspective-crop them cleanly.",
                style = MaterialTheme.typography.bodyLarge,
                color = c.inkMuted
            )
        }
        StudioCard(containerColor = c.sheetSurface) {
            OnboardingBulletRow(
                title = "4-Point Perspective Crop",
                detail = "Deskew receipts, forms, and documents with per-page contrast enhancement."
            )
            HorizontalDivider(color = c.hairline)
            OnboardingBulletRow(
                title = "Export PDF or Print Directly",
                detail = "Reorder pages in a batch and save via Android Files or send straight to your printer."
            )
        }
    }
}

@Composable
private fun OnboardingStepPrivacy(permissionsRequested: Boolean) {
    val c = StudioPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.lg)) {
        OnboardingHeroBadge(
            icon = { StudioIcons.Wifi(tint = c.readyPine, size = 28.dp) },
            containerColor = c.readyPineSoft
        )
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.sm)) {
            Text(
                text = "Local-First Permissions",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = c.inkPrimary
            )
            Text(
                text = "OpenPrint never sends documents off your network and requests no location permission.",
                style = MaterialTheme.typography.bodyLarge,
                color = c.inkMuted
            )
        }
        StudioCard(containerColor = c.sheetSurface) {
            OnboardingBulletRow(
                title = "Camera (Via System App)",
                detail = "Captures pages through your device camera app when you tap Take Photo — no camera permission required."
            )
            HorizontalDivider(color = c.hairline)
            OnboardingBulletRow(
                title = "Bluetooth (Optional)",
                detail = "Discovers and prints to nearby ESC/POS thermal printers with neverForLocation."
            )
            HorizontalDivider(color = c.hairline)
            OnboardingBulletRow(
                title = "Local Network",
                detail = "Discovers IPP/eSCL devices on your LAN; no background tracking."
            )
        }
        if (permissionsRequested) {
            StudioStatusBadge(
                text = "Permissions prompt completed",
                tone = StudioBadgeTone.Ready
            )
        }
    }
}

@Composable
private fun OnboardingHeroBadge(
    icon: @Composable () -> Unit,
    containerColor: androidx.compose.ui.graphics.Color = StudioPalette.current.accentPressSoft
) {
    Surface(
        shape = RoundedCornerShape(StudioPalette.CardRadius),
        color = containerColor,
        border = BorderStroke(1.dp, StudioPalette.current.hairline),
        modifier = Modifier.size(60.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            icon()
        }
    }
}

@Composable
private fun OnboardingBulletRow(
    title: String,
    detail: String
) {
    val c = StudioPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(c.accentPress)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = c.inkPrimary
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = c.inkMuted
            )
        }
    }
}

@Composable
private fun rememberOnboardingPermissions(): List<String> {
    return buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }
}
