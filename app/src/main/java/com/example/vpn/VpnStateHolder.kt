package com.example.vpn

import com.example.data.CountryResolver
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
        _connectedPing.value = ConnectedPingUpdate(serverId = serverId, result = result)
        _latenciesSnapshot.value = _latenciesSnapshot.value + (serverId to result)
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