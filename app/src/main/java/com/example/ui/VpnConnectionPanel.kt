package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AppLanguage
import com.example.model.ConnectivityIssue
import com.example.model.LatencyResult
import com.example.model.ServerConfig
import com.example.model.TrafficFormatter
import com.example.model.VpnConnectionState
import com.example.model.VpnTrafficSnapshot
import com.example.ui.theme.GhTheme
import com.example.vpn.VpnStateHolder
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GitHubConnectionPanel(
    uiState: MainUiState,
    trafficFlow: StateFlow<VpnTrafficSnapshot>?,
    onTestServerClick: (ServerConfig) -> Unit,
    onTestAllClick: () -> Unit,
    onSwitchServerClick: () -> Unit,
    onDisconnectClick: () -> Unit = {},
    onSpeedTestClick: () -> Unit = {}
) {
    val colors = GhTheme.colors
    val connectionState = uiState.connectionState
    val activeSocksPort by VpnStateHolder.activeSocksPort.collectAsStateWithLifecycle()
    val isConnectedRaw = connectionState is VpnConnectionState.Connected
    // A "Connected" state with no SOCKS port means Xray started but hevtunnel
    // never came up — traffic is not flowing. Treat it as an error.
    val tunnelNotReady = isConnectedRaw && activeSocksPort <= 0
    val isConnected = isConnectedRaw && !tunnelNotReady
    val isConnecting = connectionState is VpnConnectionState.Connecting
    val isKillSwitch = connectionState is VpnConnectionState.KillSwitchActive
    val isError = connectionState is VpnConnectionState.Error || tunnelNotReady
    val targetServer = uiState.targetServerForPanel
    val targetLatency = targetServer?.let { uiState.latencies[it.id] } ?: LatencyResult.Idle
    val isUnreachable = targetLatency is LatencyResult.Timeout
    val hasConnectivityIssue = uiState.connectivityIssue != ConnectivityIssue.NONE
    val showWarningBanner = hasConnectivityIssue || (isUnreachable && targetServer != null)

    val dotColor = when {
        isKillSwitch -> colors.red
        isConnected && isUnreachable -> colors.red
        isConnected -> colors.greenText
        isConnecting -> colors.yellow
        isError || isUnreachable || hasConnectivityIssue -> colors.red
        else -> colors.textSecondary
    }

    val borderColor by animateColorAsState(
        targetValue = when {
            isKillSwitch -> colors.red.copy(alpha = 0.85f)
            isConnected && isUnreachable -> colors.red.copy(alpha = 0.7f)
            isConnected -> colors.greenPrimary
            isConnecting -> colors.yellow.copy(alpha = 0.7f)
            isError || isUnreachable || hasConnectivityIssue -> colors.red.copy(alpha = 0.6f)
            else -> colors.border
        },
        animationSpec = tween(250),
        label = "heroBorderColor"
    )

    val glowColor = when {
        isKillSwitch -> colors.redSubtle
        isConnected && isUnreachable -> colors.redSubtle
        isConnected -> colors.greenSubtle
        isConnecting -> colors.yellowSubtle
        isError || isUnreachable || hasConnectivityIssue -> colors.redSubtle.copy(alpha = 0.75f)
        else -> colors.surfaceElevated.copy(alpha = 0.45f)
    }

    val pulseAlpha = if (isConnected || isConnecting || isKillSwitch) {
        val transition = rememberInfiniteTransition(label = "statusPulse")
        val anim by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotPulse"
        )
        anim
    } else {
        1f
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("connection_hero_card"),
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isConnected || isConnecting || isKillSwitch || isError) {
                borderColor.copy(alpha = 0.65f)
            } else {
                colors.border
            }
        )
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            glowColor.copy(alpha = 0.45f),
                            colors.surface.copy(alpha = if (colors.isDark) 0.12f else 0.18f)
                        )
                    )
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, borderColor.copy(alpha = if (isConnected || isConnecting || isKillSwitch || isError) 0.45f else 0.7f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .alpha(pulseAlpha)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = when {
                                tunnelNotReady -> stringResource(R.string.status_error)
                                connectionState is VpnConnectionState.Disconnected -> stringResource(R.string.status_disconnected)
                                connectionState is VpnConnectionState.Connecting -> stringResource(R.string.status_connecting)
                                connectionState is VpnConnectionState.Connected -> stringResource(R.string.status_connected)
                                connectionState is VpnConnectionState.KillSwitchActive -> stringResource(R.string.status_kill_switch_active)
                                connectionState is VpnConnectionState.Error -> stringResource(R.string.status_error)
                                else -> stringResource(R.string.status_disconnected)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = when {
                                isKillSwitch -> colors.red
                                isConnected && isUnreachable -> colors.red
                                isConnected -> colors.greenText
                                isConnecting -> colors.yellow
                                isError -> colors.red
                                else -> colors.textPrimary
                            },
                            maxLines = 2
                        )
                    }
                }
            }

            if (targetServer != null) {
                val fontScale = LocalDensity.current.fontScale
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val stackControls = maxWidth < 245.dp || fontScale >= 1.25f
                    val serverActions: @Composable () -> Unit = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LatencyBadge(latencyResult = targetLatency)
                            if (!isConnected && !isConnecting && !isKillSwitch) {
                                Surface(
                                    shape = CircleShape,
                                    color = colors.surfaceElevated,
                                    border = BorderStroke(1.dp, colors.border)
                                ) {
                                    IconButton(
                                        onClick = { onTestServerClick(targetServer) },
                                        enabled = targetLatency !is LatencyResult.Testing && !uiState.isTestingAll,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("hero_ping_button")
                                    ) {
                                        if (targetLatency is LatencyResult.Testing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = colors.greenText
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Speed,
                                                contentDescription = stringResource(R.string.cd_ping_hero),
                                                tint = colors.greenText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (stackControls) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = targetServer.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textEmphasis,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ProtocolBadge(protocol = targetServer.protocol)
                                if (targetServer.id == uiState.pinnedServerId && !isConnected && !isConnecting && !isKillSwitch) {
                                    InfoTagChip(
                                        text = stringResource(R.string.badge_last_connected),
                                        fg = colors.blueAccent,
                                        bg = colors.blueAccent.copy(alpha = 0.14f)
                                    )
                                }
                                serverActions()
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = targetServer.name,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.textEmphasis,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    ProtocolBadge(protocol = targetServer.protocol)
                                    if (targetServer.id == uiState.pinnedServerId && !isConnected && !isConnecting && !isKillSwitch) {
                                        InfoTagChip(
                                            text = stringResource(R.string.badge_last_connected),
                                            fg = colors.blueAccent,
                                            bg = colors.blueAccent.copy(alpha = 0.14f)
                                        )
                                    }
                                }
                            }
                            serverActions()
                        }
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.label_select_server),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }

            if (tunnelNotReady) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.redSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tunnel_not_ready_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = colors.red,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.warning_tunnel_not_ready_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.red,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = stringResource(R.string.warning_tunnel_not_ready_advice),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                    }
                }
            }

            if (isKillSwitch) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.redSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("kill_switch_active_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = colors.red,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.warning_kill_switch_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.red,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = stringResource(R.string.warning_kill_switch_advice),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                        Button(
                            onClick = onDisconnectClick,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.surface,
                                contentColor = colors.red
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("disable_kill_switch_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_disable_kill_switch),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 2,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showWarningBanner,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val warningTitle = when (uiState.connectivityIssue) {
                    ConnectivityIssue.AIRPLANE_MODE -> stringResource(R.string.warning_airplane_mode_title)
                    ConnectivityIssue.NO_INTERNET -> stringResource(R.string.warning_no_internet_title)
                    ConnectivityIssue.NONE -> if (isConnected) {
                        stringResource(R.string.warning_connected_dead_title)
                    } else {
                        stringResource(R.string.warning_server_broken_title)
                    }
                }
                val warningAdvice = when (uiState.connectivityIssue) {
                    ConnectivityIssue.AIRPLANE_MODE -> stringResource(R.string.warning_airplane_mode_advice)
                    ConnectivityIssue.NO_INTERNET -> stringResource(R.string.warning_no_internet_advice)
                    ConnectivityIssue.NONE -> if (isConnected) {
                        stringResource(R.string.warning_connected_dead_advice)
                    } else {
                        stringResource(R.string.warning_server_broken_advice)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.redSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("broken_server_warning")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = colors.red,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = warningTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.red,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = warningAdvice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                        if (!hasConnectivityIssue && isConnected && uiState.visibleServers.size > 1) {
                            Button(
                                onClick = onSwitchServerClick,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.surface,
                                    contentColor = colors.textEmphasis
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapHoriz,
                                    contentDescription = null,
                                    tint = colors.red,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_switch_server),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else if (!hasConnectivityIssue && !isConnected && !isConnecting && uiState.visibleServers.size > 1) {
                            Button(
                                onClick = onTestAllClick,
                                enabled = !uiState.isTestingAll,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.surface,
                                    contentColor = colors.textEmphasis
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = null,
                                    tint = colors.greenText,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_find_working_server),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            if (connectionState is VpnConnectionState.Error) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.redSubtle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = connectionState.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.red,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (connectionState is VpnConnectionState.Connected) {
                ConnectedTrafficSection(
                    fallbackConnection = connectionState,
                    trafficFlow = trafficFlow,
                    language = uiState.appLanguage,
                    speedTestEnabled = !tunnelNotReady,
                    onSpeedTestClick = onSpeedTestClick
                )
            }
        }
    }
}

@Composable
private fun ConnectedTrafficSection(
    fallbackConnection: VpnConnectionState.Connected,
    trafficFlow: StateFlow<VpnTrafficSnapshot>?,
    language: AppLanguage,
    speedTestEnabled: Boolean,
    onSpeedTestClick: () -> Unit
) {
    val liveSnapshot = trafficFlow?.collectAsStateWithLifecycle()?.value
    val snapshot = liveSnapshot?.takeIf {
        it.rxBytes > 0L || it.txBytes > 0L || it.rxSpeedBps > 0L || it.txSpeedBps > 0L ||
            (fallbackConnection.rxBytes == 0L && fallbackConnection.txBytes == 0L &&
                fallbackConnection.rxSpeedBps == 0L && fallbackConnection.txSpeedBps == 0L)
    } ?: VpnTrafficSnapshot(
        rxBytes = fallbackConnection.rxBytes,
        txBytes = fallbackConnection.txBytes,
        rxSpeedBps = fallbackConnection.rxSpeedBps,
        txSpeedBps = fallbackConnection.txSpeedBps
    )

    val colors = GhTheme.colors
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stackMetrics = maxWidth < 245.dp || fontScale >= 1.25f
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("traffic_totals_section"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_traffic_total_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                val rxTotalMetric: @Composable (Modifier) -> Unit = { m ->
                    Row(
                        modifier = m,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowDownward,
                            contentDescription = null,
                            tint = colors.greenText,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${stringResource(R.string.label_traffic_incoming)}: ${
                                TrafficFormatter.formatByteCount(snapshot.rxBytes, language)
                            }",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("traffic_total_rx_text")
                        )
                    }
                }
                val txTotalMetric: @Composable (Modifier) -> Unit = { m ->
                    Row(
                        modifier = m,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowUpward,
                            contentDescription = null,
                            tint = colors.blueAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${stringResource(R.string.label_traffic_outgoing)}: ${
                                TrafficFormatter.formatByteCount(snapshot.txBytes, language)
                            }",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("traffic_total_tx_text")
                        )
                    }
                }
                if (stackMetrics) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        rxTotalMetric(Modifier.fillMaxWidth())
                        txTotalMetric(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        rxTotalMetric(Modifier.weight(1f))
                        txTotalMetric(Modifier.weight(1f))
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("traffic_live_section"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_traffic_live_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                val rxSpeedMetric: @Composable (Modifier) -> Unit = { m ->
                    Row(
                        modifier = m,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowDownward,
                            contentDescription = null,
                            tint = colors.greenText,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${stringResource(R.string.label_traffic_speed_in)}: ${
                                TrafficFormatter.formatSpeed(snapshot.rxSpeedBps, language)
                            }",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("traffic_rx_text")
                        )
                    }
                }
                val txSpeedMetric: @Composable (Modifier) -> Unit = { m ->
                    Row(
                        modifier = m,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowUpward,
                            contentDescription = null,
                            tint = colors.blueAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${stringResource(R.string.label_traffic_speed_out)}: ${
                                TrafficFormatter.formatSpeed(snapshot.txSpeedBps, language)
                            }",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("traffic_tx_text")
                        )
                    }
                }
                if (stackMetrics) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        rxSpeedMetric(Modifier.fillMaxWidth())
                        txSpeedMetric(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        rxSpeedMetric(Modifier.weight(1f))
                        txSpeedMetric(Modifier.weight(1f))
                    }
                }
            }

            Button(
                onClick = onSpeedTestClick,
                enabled = speedTestEnabled,
                shape = CircleShape,
                border = BorderStroke(1.dp, if (speedTestEnabled) colors.greenPrimary.copy(alpha = 0.45f) else colors.border),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.surfaceElevated,
                    contentColor = colors.textEmphasis,
                    disabledContainerColor = colors.surfaceElevated.copy(alpha = 0.55f),
                    disabledContentColor = colors.textSecondary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("speed_test_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Speed,
                    contentDescription = null,
                    tint = if (speedTestEnabled) colors.greenText else colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_speed_test),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun BottomConnectBar(
    uiState: MainUiState,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit
) {
    val colors = GhTheme.colors
    val connectionState = uiState.connectionState
    val activeSocksPort by VpnStateHolder.activeSocksPort.collectAsStateWithLifecycle()
    val isConnectedRaw = connectionState is VpnConnectionState.Connected
    val tunnelNotReady = isConnectedRaw && activeSocksPort <= 0
    val isConnected = isConnectedRaw && !tunnelNotReady
    val isConnecting = connectionState is VpnConnectionState.Connecting
    val isKillSwitch = connectionState is VpnConnectionState.KillSwitchActive
    val isTunnelActive = isConnected || isConnecting || tunnelNotReady
    val isStoppable = isTunnelActive || isKillSwitch
    val targetServer = uiState.targetServerForPanel

    val buttonContainerColor by animateColorAsState(
        targetValue = if (isStoppable) colors.redButton else colors.greenPrimary,
        animationSpec = tween(220),
        label = "connectButtonColor"
    )

    Surface(
        color = colors.surface.copy(alpha = if (colors.isDark) 0.89f else 0.92f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = BorderStroke(1.dp, colors.border),
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        isKillSwitch -> stringResource(R.string.status_kill_switch_active)
                        tunnelNotReady -> stringResource(R.string.status_error)
                        targetServer != null -> targetServer.name
                        else -> stringResource(R.string.label_select_server)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        isKillSwitch -> colors.red
                        tunnelNotReady -> colors.red
                        targetServer != null -> colors.textEmphasis
                        else -> colors.textSecondary
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (targetServer != null && !isKillSwitch && !tunnelNotReady) {
                    Spacer(modifier = Modifier.width(8.dp))
                    ProtocolBadge(protocol = targetServer.protocol)
                }
            }

            Button(
                onClick = {
                    if (isStoppable) onDisconnectClick() else onConnectClick()
                },
                enabled = isStoppable || uiState.selectedServer != null,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("connect_disconnect_button"),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = buttonContainerColor,
                    contentColor = if (isStoppable) colors.onError else colors.onAccent,
                    disabledContainerColor = colors.surfaceElevated,
                    disabledContentColor = colors.textSecondary
                )
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.onAccent
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${stringResource(R.string.action_connecting)} (${stringResource(R.string.action_disconnect)})",
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Icon(
                        imageVector = if (isKillSwitch) Icons.Default.Shield else Icons.Default.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isKillSwitch -> stringResource(R.string.action_disable_kill_switch)
                            tunnelNotReady -> stringResource(R.string.action_disconnect)
                            isConnected -> stringResource(R.string.action_disconnect)
                            else -> stringResource(R.string.action_connect)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        }
    }
}