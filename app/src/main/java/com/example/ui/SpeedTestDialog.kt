package com.example.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.ServerConfig
import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestState
import com.example.ui.theme.GhTheme
import java.util.Locale

internal fun formatSpeedMbps(mbps: Double?): String {
    if (mbps == null || mbps < 0.0) return "—"
    return if (mbps >= 100.0) {
        String.format(Locale.US, "%.0f", mbps)
    } else if (mbps >= 10.0) {
        String.format(Locale.US, "%.1f", mbps)
    } else {
        String.format(Locale.US, "%.2f", mbps)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeedTestDialog(
    server: ServerConfig,
    state: SpeedTestState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = GhTheme.colors
    val targetSpeedMbps = when (state.phase) {
        SpeedTestPhase.DOWNLOAD,
        SpeedTestPhase.UPLOAD -> state.currentSpeedMbps.toFloat().coerceAtLeast(0f)
        else -> 0f
    }
    val animatedSpeed by animateFloatAsState(
        targetValue = targetSpeedMbps,
        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
        label = "animatedSpeed"
    )
    val targetProgress = when (state.phase) {
        SpeedTestPhase.IDLE -> 0f
        SpeedTestPhase.COMPLETED -> 1f
        SpeedTestPhase.ERROR -> state.progress.coerceIn(0f, 1f)
        else -> state.progress.coerceIn(0.03f, 1f)
    }
    val animatedProgressState = animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "speedTestProgress"
    )

    val isTestPassed = (state.downloadMbps ?: 0.0) > 0.0 && (state.uploadMbps ?: 0.0) > 0.0

    val activeArcColor = when (state.phase) {
        SpeedTestPhase.UPLOAD -> colors.blueAccent
        SpeedTestPhase.PING -> colors.yellow
        SpeedTestPhase.COMPLETED -> if (isTestPassed) colors.greenPrimary else colors.red
        SpeedTestPhase.ERROR -> colors.red
        else -> colors.greenPrimary
    }

    val phaseText = when (state.phase) {
        SpeedTestPhase.IDLE -> stringResource(R.string.speed_test_phase_idle)
        SpeedTestPhase.PING -> stringResource(R.string.speed_test_phase_ping)
        SpeedTestPhase.DOWNLOAD -> stringResource(R.string.speed_test_phase_download)
        SpeedTestPhase.UPLOAD -> stringResource(R.string.speed_test_phase_upload)
        SpeedTestPhase.COMPLETED -> stringResource(R.string.speed_test_phase_done)
        SpeedTestPhase.ERROR -> stringResource(R.string.speed_test_phase_error)
    }

    val unitMbps = stringResource(R.string.speed_test_unit_mbps)
    val unitMs = stringResource(R.string.speed_test_unit_ms)
    val resultPassedText = stringResource(R.string.speed_test_result_passed)
    val resultFailedText = stringResource(R.string.speed_test_result_failed)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = colors.surface,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxWidth()
                    .testTag("speed_test_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.speed_test_title),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textEmphasis,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = server.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        ProtocolBadge(protocol = server.protocol)
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("speed_test_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.cd_speed_test_close),
                                tint = colors.textSecondary
                            )
                        }
                    }

                    // Live numeric readout + progress bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val displayValue = when (state.phase) {
                            SpeedTestPhase.PING -> state.pingMs?.toString() ?: "…"
                            SpeedTestPhase.ERROR -> "—"
                            SpeedTestPhase.IDLE -> "0"
                            SpeedTestPhase.DOWNLOAD,
                            SpeedTestPhase.UPLOAD -> formatSpeedMbps(animatedSpeed.toDouble())
                            SpeedTestPhase.COMPLETED -> if (isTestPassed) resultPassedText else resultFailedText
                        }
                        val displayUnit = when (state.phase) {
                            SpeedTestPhase.PING -> unitMs
                            SpeedTestPhase.COMPLETED,
                            SpeedTestPhase.ERROR -> ""
                            else -> unitMbps
                        }
                        val displayColor = when (state.phase) {
                            SpeedTestPhase.COMPLETED -> if (isTestPassed) colors.greenText else colors.red
                            SpeedTestPhase.ERROR -> colors.red
                            else -> colors.textEmphasis
                        }
                        val displayStyle = if (state.phase == SpeedTestPhase.COMPLETED) {
                            MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
                        } else {
                            MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold)
                        }
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = displayValue,
                                style = displayStyle,
                                color = displayColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .alignByBaseline()
                                    .testTag("speed_test_gauge_value")
                            )
                            if (displayUnit.isNotEmpty()) {
                                Text(
                                    text = displayUnit,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                    color = activeArcColor,
                                    maxLines = 1,
                                    modifier = Modifier.alignByBaseline()
                                )
                            }
                        }
                        Text(
                            text = phaseText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.phase == SpeedTestPhase.ERROR) colors.red else colors.textSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            modifier = Modifier.testTag("speed_test_phase_text")
                        )
                        LinearProgressIndicator(
                            progress = { animatedProgressState.value },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .testTag("speed_test_progress_bar"),
                            color = activeArcColor,
                            trackColor = colors.surfaceElevated
                        )
                    }

                    // 3 primary metric tiles: Ping, Download, Upload
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val fontScale = LocalDensity.current.fontScale
                        val stackCards = maxWidth < 300.dp || fontScale >= 1.25f

                        val pingTile: @Composable (Modifier) -> Unit = { m ->
                            SpeedMetricTile(
                                icon = Icons.Default.Timeline,
                                iconTint = colors.yellow,
                                label = stringResource(R.string.speed_test_label_ping),
                                value = state.pingMs?.toString() ?: "—",
                                unit = unitMs,
                                modifier = m.testTag("speed_test_ping_tile")
                            )
                        }
                        val downTile: @Composable (Modifier) -> Unit = { m ->
                            SpeedMetricTile(
                                icon = Icons.Default.ArrowDownward,
                                iconTint = colors.greenText,
                                label = stringResource(R.string.speed_test_label_download),
                                value = formatSpeedMbps(state.downloadMbps),
                                unit = unitMbps,
                                modifier = m.testTag("speed_test_download_tile")
                            )
                        }
                        val upTile: @Composable (Modifier) -> Unit = { m ->
                            SpeedMetricTile(
                                icon = Icons.Default.ArrowUpward,
                                iconTint = colors.blueAccent,
                                label = stringResource(R.string.speed_test_label_upload),
                                value = formatSpeedMbps(state.uploadMbps),
                                unit = unitMbps,
                                modifier = m.testTag("speed_test_upload_tile")
                            )
                        }

                        if (stackCards) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pingTile(Modifier.fillMaxWidth())
                                downTile(Modifier.fillMaxWidth())
                                upTile(Modifier.fillMaxWidth())
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pingTile(Modifier.weight(1f))
                                downTile(Modifier.weight(1f))
                                upTile(Modifier.weight(1f))
                            }
                        }
                    }

                    // Optional details: Jitter + Exit IP / Location
                    if (state.jitterMs != null || !state.exitIp.isNullOrBlank() || !state.serverLocation.isNullOrBlank()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (state.jitterMs != null) {
                                InfoTagChip(
                                    text = "${stringResource(R.string.speed_test_label_jitter)}: ${state.jitterMs} $unitMs",
                                    fg = colors.textPrimary,
                                    bg = colors.surfaceElevated
                                )
                            }
                            if (!state.exitIp.isNullOrBlank()) {
                                InfoTagChip(
                                    text = stringResource(R.string.speed_test_exit_ip, state.exitIp),
                                    fg = colors.textPrimary,
                                    bg = colors.surfaceElevated
                                )
                            }
                            if (!state.serverLocation.isNullOrBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = colors.surfaceElevated
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Public,
                                            contentDescription = null,
                                            tint = colors.blueAccent,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = state.serverLocation,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.phase == SpeedTestPhase.ERROR && !state.errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.redSubtle,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.red,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    // Primary Start / Stop / Retest button
                    Button(
                        onClick = { if (state.isRunning) onStop() else onStart() },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isRunning) colors.redButton else colors.greenPrimary,
                            contentColor = if (state.isRunning) colors.onError else colors.onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("speed_test_action_button")
                    ) {
                        Icon(
                            imageVector = when {
                                state.isRunning -> Icons.Default.Stop
                                state.phase == SpeedTestPhase.COMPLETED || state.phase == SpeedTestPhase.ERROR -> Icons.Default.Refresh
                                else -> Icons.Default.Speed
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                state.isRunning -> stringResource(R.string.speed_test_stop)
                                state.phase == SpeedTestPhase.COMPLETED || state.phase == SpeedTestPhase.ERROR ->
                                    stringResource(R.string.speed_test_retest)
                                else -> stringResource(R.string.speed_test_start)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 2,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedMetricTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    val colors = GhTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceElevated)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textEmphasis,
            maxLines = 1
        )
        Text(
            text = unit,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            maxLines = 1
        )
    }
}
