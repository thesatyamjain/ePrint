package io.openprint.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.openprint.BuildConfig
import io.openprint.engine.update.OtaUpdateManager
import io.openprint.ui.theme.StudioIcons
import io.openprint.ui.theme.StudioPalette
import io.openprint.ui.theme.StudioSpacing
import io.openprint.ui.theme.dialogEntrance
import io.openprint.ui.theme.pressDamp
import io.openprint.ui.theme.tabular
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun OtaUpdateDialog(
    release: OtaUpdateManager.OtaRelease,
    showSkipAction: Boolean,
    onDismiss: () -> Unit,
    onSkipVersion: () -> Unit = {}
) {
    val c = StudioPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isDownloading by remember(release.tagName) { mutableStateOf(false) }
    var downloadProgress by remember(release.tagName) { mutableStateOf<Float?>(null) }
    var downloadedApk by remember(release.tagName) { mutableStateOf<File?>(null) }
    var needsInstallPermission by remember(release.tagName) { mutableStateOf(false) }
    var errorMessage by remember(release.tagName) { mutableStateOf<String?>(null) }

    fun triggerInstall(apk: File) {
        if (!OtaUpdateManager.canInstallPackages(context)) {
            needsInstallPermission = true
            OtaUpdateManager.openUnknownSourcesSettings(context)
            return
        }
        needsInstallPermission = false
        OtaUpdateManager.installApk(context, apk)
            .onSuccess { onDismiss() }
            .onFailure { err -> errorMessage = err.message ?: "Could not open installer." }
    }

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        containerColor = c.sheetSurface,
        titleContentColor = c.inkPrimary,
        textContentColor = c.inkMuted,
        shape = RoundedCornerShape(StudioPalette.CardRadius),
        modifier = Modifier.dialogEntrance(),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.md)
            ) {
                StudioIcons.Printer(tint = c.accentPress, size = 20.dp)
                Column {
                    Text(
                        text = "Update Available · ${release.tagName}",
                        style = MaterialTheme.typography.titleLarge,
                        color = c.inkPrimary
                    )
                    val sizeLabel = if (release.sizeBytes > 0L) {
                        " · ${Formatter.formatShortFileSize(context, release.sizeBytes)}"
                    } else ""
                    Text(
                        text = "Current: v${BuildConfig.VERSION_NAME}$sizeLabel",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = c.inkMuted
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.md)
            ) {
                if (release.releaseNotes.isNotBlank()) {
                    Text(
                        text = release.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.inkPrimary
                    )
                } else {
                    Text(
                        text = "A newer signed release of OpenPrint is ready to download and verify.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.inkMuted
                    )
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val pct = downloadProgress?.let { "${(it * 100).toInt()}%" } ?: "Downloading…"
                        Text(
                            text = "Downloading & verifying SHA-256 · $pct",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = c.accentPressInk
                        )
                        val progress = downloadProgress
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                color = c.accentPress,
                                trackColor = c.hairline,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            LinearProgressIndicator(
                                color = c.accentPress,
                                trackColor = c.hairline,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                }

                if (needsInstallPermission) {
                    Text(
                        text = "Allow \"Install unknown apps\" for OpenPrint in Android Settings, then tap Install Update.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.accentPressInk
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.alertVenetian
                    )
                }
            }
        },
        confirmButton = {
            val primaryFg = if (c.isDark) c.paperCanvas else c.sheetSurface
            Button(
                enabled = !isDownloading,
                onClick = {
                    val readyApk = downloadedApk
                    if (readyApk != null && readyApk.exists()) {
                        triggerInstall(readyApk)
                    } else {
                        isDownloading = true
                        downloadProgress = null
                        errorMessage = null
                        scope.launch {
                            val result = OtaUpdateManager.downloadAndVerifyApk(
                                context = context,
                                release = release,
                                onProgress = { downloadProgress = it }
                            )
                            isDownloading = false
                            result.onSuccess { file ->
                                downloadedApk = file
                                triggerInstall(file)
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Update download failed."
                            }
                        }
                    }
                },
                shape = RoundedCornerShape(StudioPalette.ControlRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.accentPress,
                    contentColor = primaryFg
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                    .pressDamp(enabled = !isDownloading)
            ) {
                Text(
                    text = when {
                        isDownloading -> "Downloading…"
                        downloadedApk != null -> "Install Update"
                        else -> "Download & Install"
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showSkipAction && !isDownloading && downloadedApk == null) {
                    TextButton(
                        onClick = onSkipVersion,
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                    ) {
                        Text("Skip", color = c.inkMuted)
                    }
                }
                TextButton(
                    enabled = !isDownloading,
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = StudioSpacing.MinTouchTarget)
                ) {
                    Text("Later", color = c.inkPrimary)
                }
            }
        }
    )
}
