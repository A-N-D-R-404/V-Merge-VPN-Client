package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.AppReleaseUpdate
import com.example.data.AppUpdateDownloadState
import com.example.model.AppLanguage
import com.example.model.TrafficFormatter
import com.example.ui.theme.GhTheme

@Composable
internal fun AppUpdateBanner(
    release: AppReleaseUpdate,
    onOpenDetails: () -> Unit
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.blueAccent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, colors.blueAccent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_update_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = colors.blueAccent,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = stringResource(
                    R.string.app_update_banner_title,
                    release.versionName,
                    BuildConfig.VERSION_NAME
                ),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = colors.textEmphasis,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onOpenDetails,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.blueAccent,
                    contentColor = colors.onAccent
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("app_update_banner_button")
            ) {
                Text(
                    text = stringResource(R.string.app_update_action_details),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
internal fun AppUpdateDialog(
    release: AppReleaseUpdate,
    downloadState: AppUpdateDownloadState,
    language: AppLanguage,
    unknownSourcesHintVisible: Boolean,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: () -> Unit
) {
    val colors = GhTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = colors.blueAccent
            )
        },
        title = {
            Text(
                text = stringResource(R.string.app_update_dialog_title),
                color = colors.textEmphasis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.app_update_dialog_versions,
                        release.versionName,
                        BuildConfig.VERSION_NAME
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary
                )

                if (release.changelog.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.app_update_changelog_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.testTag("app_update_changelog_label")
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceElevated,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_update_changelog_box")
                    ) {
                        Text(
                            text = release.changelog,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                when (downloadState) {
                    is AppUpdateDownloadState.Downloading -> {
                        val downloadedText = TrafficFormatter.formatByteCount(downloadState.downloadedBytes, language)
                        val totalText = if (downloadState.totalBytes > 0L) {
                            TrafficFormatter.formatByteCount(downloadState.totalBytes, language)
                        } else {
                            "—"
                        }
                        LinearProgressIndicator(
                            progress = { (downloadState.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .testTag("app_update_progress_bar"),
                            color = colors.blueAccent,
                            trackColor = colors.surfaceElevated
                        )
                        Text(
                            text = stringResource(
                                R.string.app_update_downloading,
                                downloadState.progressPercent,
                                downloadedText,
                                totalText
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.testTag("app_update_progress_text")
                        )
                    }
                    is AppUpdateDownloadState.ReadyToInstall -> {
                        val sizeText = TrafficFormatter.formatByteCount(downloadState.apkFile.length(), language)
                        Text(
                            text = stringResource(R.string.app_update_ready_to_install, sizeText),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.greenText
                        )
                    }
                    is AppUpdateDownloadState.Error -> {
                        Text(
                            text = stringResource(R.string.app_update_download_failed, downloadState.message),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.red
                        )
                    }
                    AppUpdateDownloadState.Idle -> Unit
                }

                if (unknownSourcesHintVisible) {
                    Text(
                        text = stringResource(R.string.app_update_unknown_sources_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.yellow
                    )
                }
            }
        },
        confirmButton = {
            when (downloadState) {
                is AppUpdateDownloadState.Downloading -> {
                    OutlinedButton(
                        onClick = onCancelDownload,
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("app_update_cancel_button")
                    ) {
                        Text(text = stringResource(R.string.app_update_action_cancel))
                    }
                }
                is AppUpdateDownloadState.ReadyToInstall -> {
                    Button(
                        onClick = onInstallApk,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.greenPrimary,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("app_update_install_button")
                    ) {
                        Text(text = stringResource(R.string.app_update_action_install))
                    }
                }
                else -> {
                    Button(
                        onClick = onStartDownload,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.blueAccent,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("app_update_download_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.app_update_action_download))
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("app_update_later_button")
            ) {
                Text(
                    text = stringResource(R.string.app_update_action_later),
                    color = colors.textSecondary
                )
            }
        }
    )
}
