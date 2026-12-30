package com.example.vpn

import com.example.data.CountryResolver
import com.example.model.AutoBestServerMetric
import com.example.model.LatencyQualityScorer
import com.example.model.LatencyResult
import com.example.model.ServerConfig
import com.example.model.VpnConnectionState
import com.example.model.VpnTrafficSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class ConnectedPingUpdate(
    val serverId: String,
    val result: LatencyResult
)

object VpnStateHolder {
    private val _connectionState = MutableStateFlow<VpnConnectionState>(VpnConnectionState.Disconnected)
    val connectionState: StateFlow<VpnConnectionState> = _connectionState.asStateFlow()

    private val _trafficSnapshot = MutableStateFlow(VpnTrafficSnapshot())
    val trafficSnapshot: StateFlow<VpnTrafficSnapshot> = _trafficSnapshot.asStateFlow()

    private val _activeSocksPort = MutableStateFlow(0)
    val activeSocksPort: StateFlow<Int> = _activeSocksPort.asStateFlow()

    private val _connectedPing = MutableStateFlow<ConnectedPingUpdate?>(null)
    val connectedPing: StateFlow<ConnectedPingUpdate?> = _connectedPing.asStateFlow()

    private val _latenciesSnapshot = MutableStateFlow<Map<String, LatencyResult>>(emptyMap())
    val latenciesSnapshot: StateFlow<Map<String, LatencyResult>> = _latenciesSnapshot.asStateFlow()

    private val _deadConnectedServerEvents = MutableStateFlow<List<ServerConfig>>(emptyList())
    val deadConnectedServerEvents: StateFlow<List<ServerConfig>> = _deadConnectedServerEvents.asStateFlow()

    private val _fakeGpsStatus = MutableStateFlow<FakeGpsStatus>(FakeGpsStatus.Inactive)
    val fakeGpsStatus: StateFlow<FakeGpsStatus> = _fakeGpsStatus.asStateFlow()

    fun updateFakeGpsStatus(status: FakeGpsStatus) {
        _fakeGpsStatus.value = status
    }

    fun setConnecting(server: ServerConfig) {
        _activeSocksPort.value = 0
        _connectedPing.value = null
        _trafficSnapshot.value = VpnTrafficSnapshot()
        _connectionState.value = VpnConnectionState.Connecting(server = server)
    }

    fun setConnected(
        server: ServerConfig,
        sinceMs: Long,
        socksPort: Int = 0
    ) {
        _activeSocksPort.value = socksPort
        _trafficSnapshot.value = VpnTrafficSnapshot()
        _connectionState.value = VpnConnectionState.Connected(
            server = server,
            connectedSinceMs = sinceMs,
            rxBytes = 0L,
            txBytes = 0L,
            rxSpeedBps = 0L,
            txSpeedBps = 0L
        )
    }

    fun updateConnectedServerName(serverId: String, name: String) {
        val current = _connectionState.value
        if (current is VpnConnectionState.Connected &&
            current.server.id == serverId &&
            current.server.name != name
        ) {
            _connectionState.value = current.copy(server = current.server.copy(name = name))
        }
    }

    fun setKillSwitchActive(
        server: ServerConfig? = null,
        reason: String = ""
    ) {
        _activeSocksPort.value = 0
        _connectedPing.value = null
        _fakeGpsStatus.value = FakeGpsStatus.Inactive
        _trafficSnapshot.value = VpnTrafficSnapshot()
        _connectionState.value = VpnConnectionState.KillSwitchActive(
            server = server,
            reason = reason
        )
    }

    fun updateConnectedPing(serverId: String, result: LatencyResult) {
        val mergedResult = if (result is LatencyResult.Success && result.speedMbps == null) {
            val prevSpeed = (_latenciesSnapshot.value[serverId] as? LatencyResult.Success)?.speedMbps
            if (prevSpeed != null && prevSpeed.isFinite() && prevSpeed > 0.0) {
                result.copy(speedMbps = prevSpeed)
            } else {
                result
            }
        } else {
            result
        }
        _connectedPing.value = ConnectedPingUpdate(serverId = serverId, result = mergedResult)
        _latenciesSnapshot.value = _latenciesSnapshot.value + (serverId to mergedResult)
    }

    fun updateLatenciesSnapshot(latencies: Map<String, LatencyResult>) {
        _latenciesSnapshot.value = latencies
    }

    fun reportDeadConnectedServer(server: ServerConfig) {
        val current = _deadConnectedServerEvents.value
        if (current.none { it.id == server.id }) {
            _deadConnectedServerEvents.value = current + server
        }
    }

    fun consumeDeadConnectedServer(serverId: String) {
        val current = _deadConnectedServerEvents.value
        if (current.any { it.id == serverId }) {
            _deadConnectedServerEvents.value = current.filterNot { it.id == serverId }
        }
    }

    fun updateTraffic(
        rxBytes: Long,
        txBytes: Long,
        rxSpeedBps: Long = 0L,
        txSpeedBps: Long = 0L
    ) {
        _trafficSnapshot.value = VpnTrafficSnapshot(
            rxBytes = rxBytes,
            txBytes = txBytes,
            rxSpeedBps = rxSpeedBps,
            txSpeedBps = txSpeedBps
        )
        val current = _connectionState.value
        if (current is VpnConnectionState.Connected) {
            _connectionState.value = current.copy(
                rxBytes = rxBytes,
                txBytes = txBytes,
                rxSpeedBps = rxSpeedBps,
                txSpeedBps = txSpeedBps
            )
        }
    }

    fun setDisconnected() {
        _activeSocksPort.value = 0
        _connectedPing.value = null
        _fakeGpsStatus.value = FakeGpsStatus.Inactive
        _trafficSnapshot.value = VpnTrafficSnapshot()
        _connectionState.value = VpnConnectionState.Disconnected
    }

    fun setError(message: String, server: ServerConfig? = null) {
        _activeSocksPort.value = 0
        _connectedPing.value = null
        _fakeGpsStatus.value = FakeGpsStatus.Inactive
        _trafficSnapshot.value = VpnTrafficSnapshot()
        _connectionState.value = VpnConnectionState.Error(message = message, server = server)
    }
}

object AutoSwitchSelector {
    fun selectNextServer(
        currentServerId: String,
        servers: List<ServerConfig>,
        latencies: Map<String, LatencyResult>,
        hostCountryCache: Map<String, String> = emptyMap(),
        excludedCountryCodes: Set<String> = emptySet(),
        alreadyTriedIds: Set<String> = emptySet()
    ): ServerConfig? {
        if (servers.isEmpty()) return null
        val normalizedExcluded = excludedCountryCodes
            .mapNotNull { raw ->
                val clean = raw.trim().uppercase(Locale.ROOT)
                when {
                    clean == CountryResolver.UNKNOWN_COUNTRY_CODE -> CountryResolver.UNKNOWN_COUNTRY_CODE
                    clean.length == 2 -> CountryResolver.normalizeIsoCode(clean) ?: clean
                    else -> null
                }
            }
            .toSet()

        val candidates = servers.filter { server ->
            if (server.id == currentServerId || server.id in alreadyTriedIds) return@filter false
            if (latencies[server.id] is LatencyResult.Timeout) return@filter false
            val code = CountryResolver.resolveServerCountryCode(server, hostCountryCache)
            code !in normalizedExcluded
        }
        if (candidates.isEmpty()) return null

        return sortByLatency(candidates, latencies).firstOrNull()
    }

    fun selectBestServerByQuality(
        currentServerId: String,
        currentResult: LatencyResult.Success?,
        servers: List<ServerConfig>,
        latencies: Map<String, LatencyResult>,
        metric: AutoBestServerMetric = AutoBestServerMetric.PING_AND_SPEED,
        hostCountryCache: Map<String, String> = emptyMap(),
        excludedCountryCodes: Set<String> = emptySet(),
        cooldownIds: Set<String> = emptySet(),
        requireSignificantlyBetter: Boolean = true
    ): ServerConfig? {
        if (servers.isEmpty()) return null
        val normalizedExcluded = excludedCountryCodes
            .mapNotNull { raw ->
                val clean = raw.trim().uppercase(Locale.ROOT)
                when {
                    clean == CountryResolver.UNKNOWN_COUNTRY_CODE -> CountryResolver.UNKNOWN_COUNTRY_CODE
                    clean.length == 2 -> CountryResolver.normalizeIsoCode(clean) ?: clean
                    else -> null
                }
            }
            .toSet()

        val scoreCmp = LatencyQualityScorer.comparator(metric)
        val candidates = servers.mapNotNull { server ->
            if (server.id == currentServerId || server.id in cooldownIds) return@mapNotNull null
            val lat = latencies[server.id] as? LatencyResult.Success ?: return@mapNotNull null
            val code = CountryResolver.resolveServerCountryCode(server, hostCountryCache)
            if (code in normalizedExcluded) return@mapNotNull null
            server to lat
        }.sortedWith { a, b -> scoreCmp.compare(a.second, b.second) }

        val best = candidates.firstOrNull() ?: return null
        return if (!requireSignificantlyBetter) {
            val curScore = currentResult?.let { LatencyQualityScorer.score(it, metric) } ?: Double.NEGATIVE_INFINITY
            if (LatencyQualityScorer.score(best.second, metric) > curScore + 2.0) best.first else null
        } else if (LatencyQualityScorer.isSignificantlyBetter(best.second, currentResult, metric)) {
            best.first
        } else {
            null
        }
    }

    private fun sortByLatency(
        servers: List<ServerConfig>,
        latencies: Map<String, LatencyResult>
    ): List<ServerConfig> {
        return servers.sortedWith(
            compareBy<ServerConfig>(
                { server ->
                    when (latencies[server.id]) {
                        is LatencyResult.Success -> 0
                        is LatencyResult.Idle, is LatencyResult.Testing, null -> 1
                        is LatencyResult.Timeout -> 2
                    }
                },
                { server ->
                    (latencies[server.id] as? LatencyResult.Success)?.latencyMs ?: Long.MAX_VALUE
                }
            )
        )
    }
}

data class QualityDegradationState(
    val baselinePingMs: Long? = null,
    val baselineSpeedMbps: Double? = null,
    val consecutiveDegradedPingChecks: Int = 0,
    val consecutiveDegradedSpeedChecks: Int = 0
)

data class QualityDegradationDecision(
    val nextState: QualityDegradationState,
    val pingDegraded: Boolean,
    val speedDegraded: Boolean,
    val shouldSwitch: Boolean,
    val reason: String? = null
)

object QualityDegradationEvaluator {
    const val DEGRADED_PING_ABSOLUTE_MS = 650L
    const val DEGRADED_PING_RATIO = 2.2
    const val DEGRADED_PING_MIN_DELTA_MS = 150L
    const val DEGRADED_SPEED_ABSOLUTE_MBPS = 1.5
    const val DEGRADED_SPEED_BASELINE_MIN_MBPS = 3.0
    const val DEGRADED_SPEED_RATIO = 0.40
    const val DEGRADED_SPEED_MIN_DROP_MBPS = 2.0
    const val CONSECUTIVE_PING_THRESHOLD = 2
    const val CONSECUTIVE_SPEED_THRESHOLD = 2
    const val QUALITY_SWITCH_COOLDOWN_MS = 60_000L
    const val DEGRADED_SERVER_COOLDOWN_MS = 5L * 60_000L
    const val SPEED_PROBE_INTERVAL_MS = 45_000L

    fun evaluate(
        prevState: QualityDegradationState,
        currentPingMs: Long?,
        currentSpeedMbps: Double?,
        metric: AutoBestServerMetric,
        inStartupGrace: Boolean,
        elapsedSinceLastSwitchMs: Long
    ): QualityDegradationDecision {
        val checkPing = metric == AutoBestServerMetric.PING || metric == AutoBestServerMetric.PING_AND_SPEED
        val checkSpeed = metric == AutoBestServerMetric.SPEED || metric == AutoBestServerMetric.PING_AND_SPEED

        var basePing = prevState.baselinePingMs
        var nextPingCount = prevState.consecutiveDegradedPingChecks
        var pingDegradedNow = false

        if (currentPingMs != null && currentPingMs > 0L) {
            val isBadPing = currentPingMs >= DEGRADED_PING_ABSOLUTE_MS || (
                basePing != null &&
                    basePing > 0L &&
                    currentPingMs >= (basePing * DEGRADED_PING_RATIO).toLong() &&
                    (currentPingMs - basePing) >= DEGRADED_PING_MIN_DELTA_MS
                )
            if (isBadPing && !inStartupGrace) {
                nextPingCount = prevState.consecutiveDegradedPingChecks + 1
                pingDegradedNow = true
            } else {
                nextPingCount = 0
                if (!inStartupGrace && currentPingMs < DEGRADED_PING_ABSOLUTE_MS) {
                    basePing = if (basePing == null) {
                        currentPingMs
                    } else if (currentPingMs < basePing) {
                        currentPingMs
                    } else {
                        ((basePing * 0.85) + (currentPingMs * 0.15)).toLong()
                    }
                }
            }
        }

        var baseSpeed = prevState.baselineSpeedMbps
        var nextSpeedCount = prevState.consecutiveDegradedSpeedChecks
        var speedDegradedNow = false

        if (currentSpeedMbps != null && currentSpeedMbps.isFinite() && currentSpeedMbps > 0.0) {
            val isBadSpeed = currentSpeedMbps < DEGRADED_SPEED_ABSOLUTE_MBPS || (
                baseSpeed != null &&
                    baseSpeed >= DEGRADED_SPEED_BASELINE_MIN_MBPS &&
                    currentSpeedMbps < baseSpeed * DEGRADED_SPEED_RATIO &&
                    (baseSpeed - currentSpeedMbps) >= DEGRADED_SPEED_MIN_DROP_MBPS
                )
            if (isBadSpeed && !inStartupGrace) {
                nextSpeedCount = prevState.consecutiveDegradedSpeedChecks + 1
                speedDegradedNow = true
            } else {
                nextSpeedCount = 0
                if (!inStartupGrace && currentSpeedMbps >= DEGRADED_SPEED_ABSOLUTE_MBPS) {
                    baseSpeed = if (baseSpeed == null) {
                        currentSpeedMbps
                    } else if (currentSpeedMbps > baseSpeed) {
                        currentSpeedMbps
                    } else {
                        baseSpeed * 0.85 + currentSpeedMbps * 0.15
                    }
                }
            }
        }

        val pingTriggered = checkPing && nextPingCount >= CONSECUTIVE_PING_THRESHOLD
        val speedTriggered = checkSpeed && nextSpeedCount >= CONSECUTIVE_SPEED_THRESHOLD
        val cooldownReady = elapsedSinceLastSwitchMs >= QUALITY_SWITCH_COOLDOWN_MS
        val shouldSwitch = !inStartupGrace && cooldownReady && (pingTriggered || speedTriggered)
        val reason = when {
            !shouldSwitch -> null
            pingTriggered && speedTriggered -> "ping_and_speed_degraded"
            speedTriggered -> "speed_degraded"
            else -> "ping_degraded"
        }

        return QualityDegradationDecision(
            nextState = QualityDegradationState(
                baselinePingMs = basePing,
                baselineSpeedMbps = baseSpeed,
                consecutiveDegradedPingChecks = nextPingCount,
                consecutiveDegradedSpeedChecks = nextSpeedCount
            ),
            pingDegraded = pingDegradedNow,
            speedDegraded = speedDegradedNow,
            shouldSwitch = shouldSwitch,
            reason = reason
        )
    }
}

data class ConnectedHealthSnapshot(
    val pingResult: LatencyResult,
    val hevRxBytes: Long,
    val hevTxBytes: Long,
    val prevConsecutiveDeadChecks: Int,
    val isHevRunning: Boolean = true,
    val rxBytesDelta: Long = 0L,
    val inStartupGracePeriod: Boolean = false,
    val fallbackAlive: Boolean = false
)

data class ConnectedHealthDecision(
    val isCycleHealthy: Boolean,
    val tunBlackholed: Boolean,
    val consecutiveDeadChecks: Int,
    val shouldTreatAsDead: Boolean,
    val hasLiveTraffic: Boolean = false
)

object ConnectedHealthEvaluator {
    const val DEAD_CHECK_RETRY_DELAY_MS = 2_000L
    const val DEAD_REMOVE_RETRY_DELAY_MS = 4_000L
    const val DEAD_CONSECUTIVE_THRESHOLD = 2
    const val REMOVE_DEAD_CONSECUTIVE_THRESHOLD = 3
    const val CONNECTED_STARTUP_GRACE_MS = 15_000L
    const val TUN_BLACKHOLE_MIN_TX_BYTES = 1024L

    fun evaluate(snapshot: ConnectedHealthSnapshot): ConnectedHealthDecision {
        val hasLiveTraffic = snapshot.isHevRunning && snapshot.rxBytesDelta > 0L
        val isPingAlive = snapshot.pingResult is LatencyResult.Success || snapshot.fallbackAlive
        val rawTunBlackholed = !snapshot.isHevRunning ||
            (snapshot.hevTxBytes >= TUN_BLACKHOLE_MIN_TX_BYTES && snapshot.hevRxBytes == 0L)
        val tunBlackholed = if (snapshot.inStartupGracePeriod && isPingAlive && snapshot.isHevRunning) {
            false
        } else {
            rawTunBlackholed
        }
        val isCycleHealthy = (isPingAlive && !tunBlackholed) || hasLiveTraffic
        val nextDeadCount = if (isCycleHealthy) 0 else snapshot.prevConsecutiveDeadChecks + 1
        val shouldTreatAsDead = nextDeadCount >= DEAD_CONSECUTIVE_THRESHOLD
        return ConnectedHealthDecision(
            isCycleHealthy = isCycleHealthy,
            tunBlackholed = tunBlackholed,
            consecutiveDeadChecks = nextDeadCount,
            shouldTreatAsDead = shouldTreatAsDead,
            hasLiveTraffic = hasLiveTraffic
        )
    }
}