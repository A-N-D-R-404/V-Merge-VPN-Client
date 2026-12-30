package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppLogStore
import com.example.data.CountryResolver
import com.example.data.GeoFilesRepository
import com.example.data.SubscriptionRepository
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.GeoRoutingRules
import com.example.model.LatencyResult
import com.example.model.ServerConfig
import com.example.model.TrafficFormatter
import com.example.model.VpnAppRoutingMode
import com.example.model.VpnConnectionState
import com.example.model.VpnCoreEngine
import com.example.model.VpnCoreMode
import com.example.parser.ShareLinkParser
import com.example.xray.LibXrayBridge
import com.example.xray.ServerLatencyTester
import com.example.xray.SingBoxBridge
import com.example.xray.SingBoxConfigBuilder
import com.example.xray.VpnCoreSelector
import com.example.xray.XrayConfigBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.amnezia.awg.hevtunnel.TProxyService
import java.io.File
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

internal data class TrafficSample(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L
)

internal class DualTrafficTracker(
    private val initialUidRx: Long,
    private val initialUidTx: Long
) {
    private var prevHevRx = 0L
    private var prevHevTx = 0L
    private var prevUidRx = 0L
    private var prevUidTx = 0L

    fun sample(
        hevStats: LongArray?,
        uidRxNow: Long,
        uidTxNow: Long,
        elapsedMs: Long
    ): TrafficSample {
        val safeElapsedMs = elapsedMs.coerceAtLeast(1L)

        val rawHevTx = if (hevStats != null && hevStats.size >= 4) hevStats[1].coerceAtLeast(0L) else 0L
        val rawHevRx = if (hevStats != null && hevStats.size >= 4) hevStats[3].coerceAtLeast(0L) else 0L

        val curUidRx = if (initialUidRx >= 0L && uidRxNow >= initialUidRx) uidRxNow - initialUidRx else 0L
        val curUidTx = if (initialUidTx >= 0L && uidTxNow >= initialUidTx) uidTxNow - initialUidTx else 0L

        val deltaHevRx = (rawHevRx - prevHevRx).coerceAtLeast(0L)
        val deltaHevTx = (rawHevTx - prevHevTx).coerceAtLeast(0L)
        prevHevRx = rawHevRx
        prevHevTx = rawHevTx

        val deltaUidRx = (curUidRx - prevUidRx).coerceAtLeast(0L)
        val deltaUidTx = (curUidTx - prevUidTx).coerceAtLeast(0L)
        prevUidRx = curUidRx
        prevUidTx = curUidTx

        val useHev = rawHevRx > 0L || rawHevTx > 0L
        val totalRx = if (useHev) rawHevRx else curUidRx
        val totalTx = if (useHev) rawHevTx else curUidTx
        val deltaRx = if (useHev) deltaHevRx else deltaUidRx
        val deltaTx = if (useHev) deltaHevTx else deltaUidTx

        return TrafficSample(
            rxBytes = totalRx,
            txBytes = totalTx,
            rxSpeedBps = (deltaRx * 1000L) / safeElapsedMs,
            txSpeedBps = (deltaTx * 1000L) / safeElapsedMs
        )
    }
}

class VpnTunnelService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"
        const val ACTION_NEXT_SERVER = "com.example.vpn.ACTION_NEXT_SERVER"
        const val ACTION_PING = "com.example.vpn.ACTION_PING"
        const val ACTION_SYNC_FAKE_GPS = "com.example.vpn.ACTION_SYNC_FAKE_GPS"
        const val EXTRA_RAW_URI = "extra_raw_uri"
        const val EXTRA_SERVER_NAME = "extra_server_name"
        const val EXTRA_DISCONNECT_REASON = "extra_disconnect_reason"
        const val CONNECTED_PING_INTERVAL_MS = 5_000L
        private const val FAKE_GPS_REFRESH_INTERVAL_MS = 2_500L

        private const val NOTIFICATION_CHANNEL_ID = "vmerge_vpn_tunnel"
        private const val NOTIFICATION_ID = 4041
        private const val TUN_MTU = 1500
        private const val TUN_IPV4 = "10.0.0.2"
        private const val TUN_IPV6 = "fd00::2"
        private const val HEV_START_TIMEOUT_MS = 2_000L
        private const val SOCKS_WAIT_MAX_ATTEMPTS = 160
        private const val ACCESS_LOG_MAX_BYTES = 256L * 1024L
        private const val ACCESS_LOG_MAX_LINES_PER_TICK = 40
        private const val CONNECTED_HEALTH_PROBE_TIMEOUT_MS = 5_000L
        private const val MAX_AUTO_SWITCH_ATTEMPTS = 10

        fun createConnectIntent(
            context: Context,
            server: ServerConfig
        ): Intent {
            return Intent(context, VpnTunnelService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_RAW_URI, server.rawUri)
                putExtra(EXTRA_SERVER_NAME, server.name)
            }
        }

        fun createDisconnectIntent(
            context: Context,
            reason: String = "user"
        ): Intent {
            return Intent(context, VpnTunnelService::class.java).apply {
                action = ACTION_DISCONNECT
                putExtra(EXTRA_DISCONNECT_REASON, reason)
            }
        }

        fun createNextServerIntent(context: Context): Intent {
            return Intent(context, VpnTunnelService::class.java).apply {
                action = ACTION_NEXT_SERVER
            }
        }

        fun createPingIntent(context: Context): Intent {
            return Intent(context, VpnTunnelService::class.java).apply {
                action = ACTION_PING
            }
        }

        fun createSyncFakeGpsIntent(context: Context): Intent {
            return Intent(context, VpnTunnelService::class.java).apply {
                action = ACTION_SYNC_FAKE_GPS
            }
        }

        internal fun formatConnectedNotificationContent(
            localizedContext: Context,
            language: AppLanguage,
            server: ServerConfig,
            sample: TrafficSample,
            pingResult: LatencyResult?
        ): Triple<String, String, String> {
            val title = localizedContext.getString(R.string.notification_connected_title, server.name)
            val rxSpeed = TrafficFormatter.formatSpeed(sample.rxSpeedBps, language)
            val txSpeed = TrafficFormatter.formatSpeed(sample.txSpeedBps, language)
            val speedLine = localizedContext.getString(R.string.notification_speed_summary, rxSpeed, txSpeed)

            val subtitle = when (pingResult) {
                is LatencyResult.Success -> localizedContext.getString(
                    R.string.notification_speed_with_ping,
                    rxSpeed,
                    txSpeed,
                    pingResult.latencyMs
                )
                is LatencyResult.Testing -> "$speedLine • ${localizedContext.getString(R.string.notification_ping_checking)}"
                is LatencyResult.Timeout -> localizedContext.getString(R.string.notification_ping_timeout)
                else -> speedLine
            }

            val pingLine = when (pingResult) {
                is LatencyResult.Testing -> localizedContext.getString(R.string.notification_ping_checking)
                is LatencyResult.Success -> localizedContext.getString(
                    R.string.notification_ping_ms,
                    pingResult.latencyMs
                )
                is LatencyResult.Timeout -> localizedContext.getString(R.string.notification_ping_timeout)
                else -> server.protocol.displayName
            }

            val bigText = if (pingResult is LatencyResult.Timeout) {
                "$pingLine\n$speedLine"
            } else {
                "$speedLine\n$pingLine"
            }
            return Triple(title, subtitle, bigText)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectJob: Job? = null
    private var tunnelLoopJob: Job? = null
    private var statsJob: Job? = null
    private var pingJob: Job? = null
    private var fakeGpsJob: Job? = null
    private var tunInterface: ParcelFileDescriptor? = null
    private var activeRoutingSignature: String? = null
    private var activeServer: ServerConfig? = null
    private var activeSocksPort: Int = 0
    @Volatile
    private var activeCoreEngine: VpnCoreEngine = VpnCoreEngine.XRAY
    private val isHevRunning = AtomicBoolean(false)
    private val isTunnelActive = AtomicBoolean(false)
    private val userInitiatedStop = AtomicBoolean(false)
    private val wasConnectedInSession = AtomicBoolean(false)
    private val isKillSwitchLockdown = AtomicBoolean(false)

    @Volatile
    private var latestConnectedPing: LatencyResult? = null

    @Volatile
    private var latestTrafficSample = TrafficSample()

    @Volatile
    private var latestRawHevRxBytes: Long = 0L

    @Volatile
    private var latestRawHevTxBytes: Long = 0L

    @Volatile
    private var lastNotificationSignature: String? = null

    @Volatile
    private var currentLanguage: AppLanguage = AppLanguage.systemDefault()

    private val autoSwitchTriedIds = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    private val degradedServerCooldowns = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val lastQualitySwitchAtMs = java.util.concurrent.atomic.AtomicLong(0L)

    private fun localizedCtx(): Context =
        SubscriptionRepository.createLocalizedContext(this, currentLanguage)

    override fun onCreate() {
        super.onCreate()
        AppLogStore.init(applicationContext)
        serviceScope.launch {
            SubscriptionRepository(applicationContext).appLanguageFlow.collect { lang ->
                val changed = currentLanguage != lang
                currentLanguage = lang
                if (changed) {
                    ensureNotificationChannel()
                    refreshConnectedNotification()
                }
            }
        }
        ensureNotificationChannel()
        LibXrayBridge.initContext(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                val reason = intent.getStringExtra(EXTRA_DISCONNECT_REASON)?.trim().orEmpty().ifBlank { "user" }
                AppLogStore.info("VPN", "Disconnect requested (reason=$reason)")
                userInitiatedStop.set(true)
                stopTunnel(preserveError = false, reason = reason)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_NEXT_SERVER -> {
                handleNextServerAction()
                return START_STICKY
            }
            ACTION_PING -> {
                val primary = activeServer
                if (primary != null) {
                    startConnectedPingMonitor(primary, immediateTesting = true)
                }
                return START_STICKY
            }
            ACTION_SYNC_FAKE_GPS -> {
                val primary = activeServer
                val port = activeSocksPort
                if (primary != null && port > 0 && isTunnelActive.get()) {
                    startFakeGpsMonitor(primary, port)
                } else {
                    stopFakeGpsMonitor()
                }
                return START_STICKY
            }
            ACTION_CONNECT -> {
                userInitiatedStop.set(false)
                isKillSwitchLockdown.set(false)
                val rawUri = intent.getStringExtra(EXTRA_RAW_URI).orEmpty()
                val overrideName = intent.getStringExtra(EXTRA_SERVER_NAME)?.trim().orEmpty()
                val parsed = runCatching { ShareLinkParser.parseLine(rawUri) }.getOrNull()
                val server = if (parsed != null && overrideName.isNotEmpty()) {
                    parsed.copy(name = overrideName)
                } else {
                    parsed
                }

                if (server == null) {
                    val invalidMsg = localizedCtx().getString(R.string.error_invalid_selected_config)
                    AppLogStore.error("VPN", "Stage 1/5 parse FAIL: $invalidMsg")
                    AppLogStore.info("VPN", "Disconnect requested (reason=invalid_config)")
                    VpnStateHolder.setError(invalidMsg)
                    VpnQuickTileService.requestSync(applicationContext)
                    VpnToggleWidgetProvider.updateAll(applicationContext)
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (XrayConfigBuilder.isInsecureVlessDisallowed(server)) {
                    val skipMsg = localizedCtx().getString(R.string.error_vless_without_encryption_skip, server.host)
                    AppLogStore.warn("VPN", "SKIP (vless without encryption): ${server.name} (${server.host}:${server.port})")
                    AppLogStore.info("VPN", "Disconnect requested (reason=skip_config_vless_no_encryption)")
                    VpnStateHolder.setError(skipMsg, server)
                    VpnQuickTileService.requestSync(applicationContext)
                    VpnToggleWidgetProvider.updateAll(applicationContext)
                    stopSelf()
                    return START_NOT_STICKY
                }
                AppLogStore.info("VPN", "Connect requested: ${server.name} (${server.protocol.displayName})")
                AppLogStore.info("VPN", "Stage 1/5 parse OK: ${server.host}:${server.port} net=${server.network} sec=${server.security}")
                val isHotSwitch = activeServer != null &&
                    tunInterface != null &&
                    !isKillSwitchLockdown.get()
                if (isHotSwitch) {
                    updateNotification(
                        title = localizedCtx().getString(R.string.notification_switching_title, server.name),
                        subtitle = server.protocol.displayName,
                        bigText = null
                    )
                } else {
                    startForegroundWithStatus(
                        title = localizedCtx().getString(R.string.notification_connecting_title, server.name),
                        subtitle = server.protocol.displayName,
                        bigText = null
                    )
                }
                startTunnel(
                    server = server,
                    resetAutoSwitchHistory = true,
                    preserveExistingTun = isHotSwitch
                )
                return START_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun handleNextServerAction() {
        val current = activeServer ?: return
        serviceScope.launch {
            val repo = SubscriptionRepository(applicationContext)
            val next = selectNextServerForManualSwitch(repo, current.id)
            if (next == null) {
                AppLogStore.warn("VPN", "Next server requested, no alternative config available")
                return@launch
            }
            AppLogStore.info("VPN", "Switching to next config: ${next.name} (${next.protocol.displayName})")
            userInitiatedStop.set(false)
            isKillSwitchLockdown.set(false)
            updateNotification(
                title = localizedCtx().getString(R.string.notification_switching_title, next.name),
                subtitle = next.protocol.displayName,
                bigText = null
            )
            startTunnel(
                server = next,
                resetAutoSwitchHistory = true,
                preserveExistingTun = tunInterface != null && !isKillSwitchLockdown.get()
            )
        }
    }

    private suspend fun selectNextServerForManualSwitch(
        repo: SubscriptionRepository,
        currentServerId: String
    ): ServerConfig? {
        return runCatching {
            val cached = repo.cachedSubscriptionFlow.first()
            if (cached.rawText.isBlank()) return@runCatching null
            val excludedCountries = repo.excludedCountriesFlow.first()
            val parsedServers = ShareLinkParser.parseSubscriptionText(cached.rawText).servers
            if (parsedServers.size <= 1) return@runCatching null
            val namedServers = CountryResolver.applyCachedCountries(
                servers = parsedServers,
                hostCountryCache = cached.countryCache,
                language = currentLanguage
            )
            val visible = CountryResolver.filterOutExcludedCountries(
                servers = namedServers,
                hostCountryCache = cached.countryCache,
                excludedCountryCodes = excludedCountries
            )
            if (visible.size <= 1) return@runCatching null
            val currentIdx = visible.indexOfFirst { it.id == currentServerId }
            val ordered = if (currentIdx >= 0) {
                visible.drop(currentIdx + 1) + visible.take(currentIdx)
            } else {
                visible.filter { it.id != currentServerId }
            }
            val latencies = VpnStateHolder.latenciesSnapshot.value
            // Prefer the next non-timed-out server in list order, wrapping around if all timed out.
            ordered.firstOrNull { latencies[it.id] !is LatencyResult.Timeout } ?: ordered.firstOrNull()
        }.getOrNull()
    }

    private fun startTunnel(
        server: ServerConfig,
        resetAutoSwitchHistory: Boolean = true,
        preserveExistingTun: Boolean = false
    ) {
        if (resetAutoSwitchHistory) {
            autoSwitchTriedIds.clear()
        }
        connectJob?.cancel()
        pingJob?.cancel()
        pingJob = null
        statsJob?.cancel()
        statsJob = null
        tunnelLoopJob?.cancel()
        tunnelLoopJob = null
        connectJob = serviceScope.launch {
            val repo = SubscriptionRepository(applicationContext)
            runCatching { currentLanguage = repo.appLanguageFlow.first() }
            ensureNotificationChannel()

            teardownEnginesOnly(closeTun = !preserveExistingTun)
            activeServer = server
            isKillSwitchLockdown.set(false)
            VpnStateHolder.setConnecting(server)
            VpnQuickTileService.requestSync(applicationContext)
            VpnToggleWidgetProvider.updateAll(applicationContext)

            runCatching {
                repo.saveLastConnectedServer(server)
            }

            LibXrayBridge.registerSocketProtector { fd -> protect(fd) }

            val geoRepo = GeoFilesRepository(applicationContext)
            val datDir = geoRepo.getGeoDatDir().absolutePath
            val requestedGeoRules = runCatching { geoRepo.geoPreferencesFlow.first().routingRules }
                .getOrDefault(GeoRoutingRules())
            val installedGeoTags = if (requestedGeoRules.hasAnyEnabled) {
                if (requestedGeoRules.blockAdsRu && geoRepo.readCachedRuAdListDomains().isEmpty()) {
                    runCatching { geoRepo.syncRuAdListCache() }
                }
                val tags = runCatching { geoRepo.readInstalledTagsForRules(requestedGeoRules) }.getOrNull()
                if (tags == null) {
                    AppLogStore.warn("RULES", "Geo rules enabled, but local rule files could not be read")
                } else {
                    val activeSummary = mutableListOf<String>()
                    val missingSummary = mutableListOf<String>()
                    if (requestedGeoRules.blockAds) {
                        if ("category-ads-all" in tags.globalSiteTags) activeSummary.add("ads")
                        else missingSummary.add("ads(geosite_global)")
                    }
                    if (requestedGeoRules.blockAdsRu) {
                        val hasRuAdsTag = "category-ads-all" in tags.ruSiteTags
                        if (hasRuAdsTag || tags.ruAdsDomains.isNotEmpty()) {
                            activeSummary.add("ads_ru(${tags.ruAdsDomains.size}${if (hasRuAdsTag) "+tag" else ""})")
                        } else {
                            missingSummary.add("ads_ru")
                        }
                    }
                    if (requestedGeoRules.bypassRu) {
                        val hasRuSite = "category-ru" in tags.ruSiteTags || "ru-available-only-inside" in tags.ruSiteTags
                        val hasRuIp = "ru" in tags.ruIpTags
                        if (hasRuSite || hasRuIp) activeSummary.add("bypass_ru(site=$hasRuSite,ip=$hasRuIp)")
                        else missingSummary.add("bypass_ru")
                    }
                    if (requestedGeoRules.bypassIr) {
                        val hasIr = "ir" in tags.irSiteTags || "ir" in tags.irIpTags
                        if (hasIr) activeSummary.add("bypass_ir") else missingSummary.add("bypass_ir")
                    }
                    if (requestedGeoRules.bypassCn) {
                        val hasCn = "cn" in tags.globalSiteTags || "cn" in tags.cnIpTags
                        if (hasCn) activeSummary.add("bypass_cn") else missingSummary.add("bypass_cn")
                    }
                    if (activeSummary.isNotEmpty()) {
                        AppLogStore.info("RULES", "Geo rules active: ${activeSummary.joinToString(", ")}")
                    }
                    if (missingSummary.isNotEmpty()) {
                        AppLogStore.warn("RULES", "Geo rules missing files/tags: ${missingSummary.joinToString(", ")}")
                    }
                }
                tags
            } else {
                null
            }

            val socksPort = LibXrayBridge.allocateFreePort(10808)
            activeSocksPort = socksPort
            val accessLogFile = AppLogStore.getXrayAccessLogFile(applicationContext)
            runCatching { accessLogFile.writeText("", Charsets.UTF_8) }

            val coreMode = runCatching { repo.vpnCoreModeFlow.first() }.getOrDefault(VpnCoreMode.AUTO)
            val bypassDomains = runCatching { repo.bypassDomainsFlow.first() }.getOrDefault(emptyList())
            if (bypassDomains.isNotEmpty()) {
                AppLogStore.info("RULES", "Bypass domains active (${bypassDomains.size}): ${bypassDomains.take(8).joinToString(", ")}")
            }
            val hasXrayGeoRules = requestedGeoRules.blockAds ||
                requestedGeoRules.bypassRu ||
                requestedGeoRules.bypassIr ||
                requestedGeoRules.bypassCn
            val candidateEngines = VpnCoreSelector.selectCandidateEngines(
                mode = coreMode,
                server = server,
                xrayAvailable = LibXrayBridge.isNativeAvailable(),
                singBoxAvailable = SingBoxBridge.isAvailable(applicationContext),
                hasXrayGeoRules = hasXrayGeoRules
            )
            if (candidateEngines.isEmpty()) {
                val unavailableMsg = localizedCtx().getString(
                    if (coreMode == VpnCoreMode.SING_BOX) R.string.error_singbox_unavailable
                    else R.string.error_xray_start_failed
                )
                AppLogStore.error("VPN", "Stage 2/5 no compatible core available (mode=$coreMode)")
                failAndStop(unavailableMsg, server, reason = "core_unavailable")
                return@launch
            }
            AppLogStore.info(
                "VPN",
                "Core selection (mode=${coreMode.storageKey}): ${candidateEngines.joinToString(" -> ") { it.displayName }}"
            )

            var launchedEngine: VpnCoreEngine? = null
            var lastStartError = ""
            var lastStartReason = "config_generation_failed"

            for ((idx, engine) in candidateEngines.withIndex()) {
                if (idx > 0) {
                    AppLogStore.warn("VPN", "Core fallback: trying ${engine.displayName}")
                }
                val startAttemptOk = when (engine) {
                    VpnCoreEngine.XRAY -> {
                        val xrayJson = runCatching {
                            XrayConfigBuilder.buildFullXrayJson(
                                server = server,
                                socksPort = socksPort,
                                geoRoutingRules = if (installedGeoTags != null) requestedGeoRules else GeoRoutingRules(),
                                installedGeoTags = installedGeoTags,
                                assetDir = datDir,
                                accessLogPath = accessLogFile.absolutePath,
                                bypassDomains = bypassDomains
                            )
                        }.getOrElse { e ->
                            val rawErr = e.message.orEmpty()
                            lastStartError = if (rawErr.startsWith("SKIP (vless without encryption)")) {
                                localizedCtx().getString(R.string.error_vless_without_encryption_skip, server.host)
                            } else {
                                rawErr.ifBlank { localizedCtx().getString(R.string.error_xray_start_failed) }
                            }
                            lastStartReason = "config_generation_failed"
                            AppLogStore.error("VPN", "Stage 2/5 Xray JSON FAIL: $rawErr")
                            false
                        }
                        if (xrayJson is String) {
                            AppLogStore.info("VPN", "Stage 2/5 Xray JSON OK: socksPort=$socksPort, geo=${installedGeoTags != null}")
                            val xrayStartAt = SystemClock.elapsedRealtime()
                            val startResult = LibXrayBridge.startXrayFromJson(datDir, xrayJson)
                            val xrayStartMs = SystemClock.elapsedRealtime() - xrayStartAt
                            if (!startResult.success || !LibXrayBridge.isRunning()) {
                                lastStartError = startResult.error.ifBlank {
                                    localizedCtx().getString(R.string.error_xray_start_failed)
                                }
                                lastStartReason = "xray_core_error"
                                AppLogStore.error("VPN", "Stage 3/5 Xray start FAIL (${xrayStartMs}ms): $lastStartError")
                                runCatching { if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait() }
                                false
                            } else {
                                AppLogStore.info("VPN", "Stage 3/5 Xray start OK (${xrayStartMs}ms)")
                                true
                            }
                        } else {
                            false
                        }
                    }
                    VpnCoreEngine.SING_BOX -> {
                        if (hasXrayGeoRules) {
                            AppLogStore.warn("RULES", "sing-box active: .dat geo rules require Xray-core (RU ads domain list still supported)")
                        }
                        val sbJson = runCatching {
                            SingBoxConfigBuilder.buildConfigJson(
                                server = server,
                                socksPort = socksPort,
                                geoRoutingRules = if (installedGeoTags != null) requestedGeoRules else GeoRoutingRules(),
                                installedGeoTags = installedGeoTags,
                                bypassDomains = bypassDomains
                            )
                        }.getOrElse { e ->
                            val rawErr = e.message.orEmpty()
                            lastStartError = when {
                                rawErr.startsWith("Transport '") && rawErr.contains("not supported by sing-box") -> {
                                    val netName = rawErr.substringAfter("Transport '").substringBefore("'")
                                    localizedCtx().getString(R.string.error_singbox_transport_unsupported, netName)
                                }
                                rawErr.startsWith("VLESS encryption '") && rawErr.contains("not supported by sing-box") -> {
                                    localizedCtx().getString(R.string.error_singbox_vless_encryption_unsupported)
                                }
                                rawErr == "sing-box binary is unavailable on this device" -> {
                                    localizedCtx().getString(R.string.error_singbox_unavailable)
                                }
                                else -> rawErr.ifBlank { localizedCtx().getString(R.string.error_singbox_start_failed) }
                            }
                            lastStartReason = "config_generation_failed"
                            AppLogStore.error("VPN", "Stage 2/5 sing-box JSON FAIL: $rawErr")
                            false
                        }
                        if (sbJson is String) {
                            AppLogStore.info("VPN", "Stage 2/5 sing-box JSON OK: socksPort=$socksPort")
                            val sbStartAt = SystemClock.elapsedRealtime()
                            val startResult = SingBoxBridge.startFromJson(applicationContext, sbJson)
                            val sbStartMs = SystemClock.elapsedRealtime() - sbStartAt
                            if (!startResult.success || !SingBoxBridge.isRunning()) {
                                lastStartError = startResult.error.ifBlank {
                                    localizedCtx().getString(R.string.error_singbox_start_failed)
                                }
                                lastStartReason = "singbox_core_error"
                                AppLogStore.error("VPN", "Stage 3/5 sing-box start FAIL (${sbStartMs}ms): $lastStartError")
                                SingBoxBridge.stopAndWait()
                                false
                            } else {
                                AppLogStore.info("VPN", "Stage 3/5 sing-box start OK (${sbStartMs}ms)")
                                true
                            }
                        } else {
                            false
                        }
                    }
                }

                if (!startAttemptOk) continue

                val socksWaitAt = SystemClock.elapsedRealtime()
                if (waitForLocalSocksPort(socksPort)) {
                    AppLogStore.info(
                        "VPN",
                        "Stage 4/5 SOCKS port $socksPort ready (${SystemClock.elapsedRealtime() - socksWaitAt}ms, core=${engine.displayName})"
                    )
                    launchedEngine = engine
                    break
                } else {
                    val waitedMs = SystemClock.elapsedRealtime() - socksWaitAt
                    AppLogStore.error("VPN", "Stage 4/5 SOCKS port $socksPort timeout (${waitedMs}ms, core=${engine.displayName})")
                    lastStartError = localizedCtx().getString(
                        if (engine == VpnCoreEngine.SING_BOX) R.string.error_singbox_start_failed
                        else R.string.error_xray_start_failed
                    )
                    lastStartReason = "connect_timeout_socks"
                    when (engine) {
                        VpnCoreEngine.XRAY -> runCatching { if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait() }
                        VpnCoreEngine.SING_BOX -> SingBoxBridge.stopAndWait()
                    }
                }
            }

            if (launchedEngine == null) {
                failAndStop(
                    lastStartError.ifBlank { localizedCtx().getString(R.string.error_xray_start_failed) },
                    server,
                    reason = lastStartReason
                )
                return@launch
            }
            activeCoreEngine = launchedEngine

            val routingPrefs = runCatching { repo.vpnRoutingFlow.first() }.getOrNull()
            val selectedPackages = if (routingPrefs?.mode == VpnAppRoutingMode.SELECTED_APPS) {
                routingPrefs.allowedPackages.filter { it != packageName }.sorted()
            } else {
                emptyList()
            }
            val routingSignature = "${routingPrefs?.mode?.name.orEmpty()}|${selectedPackages.joinToString(",")}"
            val reusableTun = tunInterface?.takeIf {
                preserveExistingTun &&
                    activeRoutingSignature == routingSignature &&
                    runCatching { it.fileDescriptor.valid() }.getOrDefault(false)
            }
            val pfd = if (reusableTun != null) {
                reusableTun
            } else {
                val previousTun = tunInterface
                val freshTun = runCatching {
                    Builder()
                        .setSession(server.name)
                        .setMtu(TUN_MTU)
                        .addAddress(TUN_IPV4, 30)
                        .addRoute("0.0.0.0", 0)
                        .addAddress(TUN_IPV6, 128)
                        .addRoute("::", 0)
                        .addDnsServer("1.1.1.1")
                        .addDnsServer("8.8.8.8")
                        .apply {
                            if (selectedPackages.isNotEmpty()) {
                                var addedCount = 0
                                for (pkg in selectedPackages) {
                                    val ok = runCatching {
                                        addAllowedApplication(pkg)
                                        true
                                    }.getOrDefault(false)
                                    if (ok) addedCount++
                                }
                                if (addedCount == 0) {
                                    runCatching { addDisallowedApplication(packageName) }
                                }
                            } else {
                                runCatching { addDisallowedApplication(packageName) }
                            }
                        }
                        .establish()
                }.getOrNull()

                if (freshTun != null && previousTun != null && previousTun !== freshTun) {
                    runCatching { previousTun.close() }
                }
                freshTun
            }

            if (pfd == null) {
                AppLogStore.error("VPN", "Stage 5/5 VpnService.establish FAIL (returned null)")
                failAndStop(localizedCtx().getString(R.string.error_tun_establish_failed), server, reason = "vpn_service_establish_failed")
                return@launch
            }
            AppLogStore.info("VPN", "Stage 5/5 VpnService.establish OK (fd=${pfd.fd})")
            tunInterface = pfd
            activeRoutingSignature = routingSignature

            val hevConfigFile = runCatching {
                File(cacheDir, "tproxy.conf").apply {
                    writeText(
                        """
                        misc:
                          task-stack-size: 24576
                          tcp-read-write-timeout: 300000
                          udp-read-write-timeout: 60000
                        tunnel:
                          mtu: $TUN_MTU
                          ipv4: '$TUN_IPV4'
                          ipv6: '$TUN_IPV6'
                        socks5:
                          address: '127.0.0.1'
                          port: $socksPort
                          udp: 'udp'
                        """.trimIndent()
                    )
                }
            }.getOrElse { e ->
                failAndStop(e.message ?: localizedCtx().getString(R.string.error_tunnel_config_failed), server)
                return@launch
            }

            activeSocksPort = socksPort
            latestConnectedPing = null
            latestTrafficSample = TrafficSample()
            latestRawHevRxBytes = 0L
            latestRawHevTxBytes = 0L
            isTunnelActive.set(true)

            // Start hevtunnel first and wait for it to actually come up.
            isHevRunning.set(true)
            var hevStartError: String? = null
            val hevStarted = runCatching {
                TProxyService.TProxyStartService(hevConfigFile.absolutePath, pfd.fd)
                true
            }.getOrElse { e ->
                hevStartError = e.message
                false
            }
            if (!hevStarted) {
                isHevRunning.set(false)
                AppLogStore.error("VPN", "Stage 5/5 hevtunnel start FAIL: ${hevStartError ?: "unknown"}")
                failAndStop(
                    hevStartError ?: localizedCtx().getString(R.string.error_tunnel_config_failed),
                    server,
                    reason = "hevtunnel_start_failed"
                )
                return@launch
            }
            AppLogStore.info("VPN", "Stage 5/5 hevtunnel start OK (waiting ${HEV_START_TIMEOUT_MS}ms)")

            // Give hevtunnel a moment to bind its TUN loop before declaring "Connected".
            delay(HEV_START_TIMEOUT_MS)

            if (!isTunnelActive.get()) {
                isHevRunning.set(false)
                AppLogStore.warn("VPN", "Connect cancelled during hevtunnel warmup (userStopped=${userInitiatedStop.get()})")
                return@launch
            }

            val connectedSince = System.currentTimeMillis()
            wasConnectedInSession.set(true)
            AppLogStore.info("VPN", "Connected: ${server.name} (${server.protocol.displayName}, core=${activeCoreEngine.displayName})")
            VpnStateHolder.setConnected(server, connectedSince, socksPort)
            VpnQuickTileService.requestSync(applicationContext)
            VpnToggleWidgetProvider.updateAll(applicationContext)
            startFakeGpsMonitor(server, socksPort)

            val (initialTitle, initialSubtitle, initialBigText) = formatConnectedNotificationContent(
                localizedContext = localizedCtx(),
                language = currentLanguage,
                server = server,
                sample = latestTrafficSample,
                pingResult = latestConnectedPing
            )
            startForegroundWithStatus(
                title = initialTitle,
                subtitle = initialSubtitle,
                bigText = initialBigText
            )

            tunnelLoopJob = serviceScope.launch {
                // hevtunnel already started above; this job just watches it.
                while (isActive && isTunnelActive.get()) {
                    delay(500L)
                    if (!isActive || !isTunnelActive.get()) break
                    if (!isHevRunning.get()) {
                        if (!userInitiatedStop.get()) {
                            handleUnexpectedTunnelDrop(
                                server = server,
                                reason = localizedCtx().getString(R.string.error_tunnel_config_failed)
                            )
                        }
                        break
                    }
                    if (!isActiveCoreRunning() && !userInitiatedStop.get()) {
                        handleUnexpectedTunnelDrop(
                            server = server,
                            reason = localizedCtx().getString(
                                if (activeCoreEngine == VpnCoreEngine.SING_BOX) R.string.error_singbox_start_failed
                                else R.string.error_xray_start_failed
                            )
                        )
                        break
                    }
                }
            }

            val myUid = Process.myUid()
            val tracker = DualTrafficTracker(
                initialUidRx = runCatching { TrafficStats.getUidRxBytes(myUid) }.getOrDefault(-1L),
                initialUidTx = runCatching { TrafficStats.getUidTxBytes(myUid) }.getOrDefault(-1L)
            )
            statsJob = serviceScope.launch {
                var lastSampleAt = SystemClock.elapsedRealtime()
                var accessLogOffset = 0L
                while (isActive && isTunnelActive.get()) {
                    delay(1000L)
                    if (!isActive || !isTunnelActive.get()) break

                    if (!isActiveCoreRunning() && !userInitiatedStop.get()) {
                        handleUnexpectedTunnelDrop(
                            server = server,
                            reason = localizedCtx().getString(
                                if (activeCoreEngine == VpnCoreEngine.SING_BOX) R.string.error_singbox_start_failed
                                else R.string.error_xray_start_failed
                            )
                        )
                        break
                    }

                    if (activeCoreEngine == VpnCoreEngine.XRAY) {
                        accessLogOffset = drainXrayAccessLog(accessLogFile, accessLogOffset)
                    }

                    val now = SystemClock.elapsedRealtime()
                    val elapsedMs = (now - lastSampleAt).coerceAtLeast(1L)
                    lastSampleAt = now

                    val sample = runCatching {
                        val hevStats = runCatching { TProxyService.TProxyGetStats() }.getOrNull()
                        if (hevStats != null && hevStats.size >= 4) {
                            latestRawHevTxBytes = hevStats[1].coerceAtLeast(0L)
                            latestRawHevRxBytes = hevStats[3].coerceAtLeast(0L)
                        }
                        val uidRxNow = runCatching { TrafficStats.getUidRxBytes(myUid) }.getOrDefault(-1L)
                        val uidTxNow = runCatching { TrafficStats.getUidTxBytes(myUid) }.getOrDefault(-1L)
                        tracker.sample(
                            hevStats = hevStats,
                            uidRxNow = uidRxNow,
                            uidTxNow = uidTxNow,
                            elapsedMs = elapsedMs
                        )
                    }.getOrNull()

                    if (sample != null) {
                        latestTrafficSample = sample
                        VpnStateHolder.updateTraffic(
                            rxBytes = sample.rxBytes,
                            txBytes = sample.txBytes,
                            rxSpeedBps = sample.rxSpeedBps,
                            txSpeedBps = sample.txSpeedBps
                        )
                        refreshConnectedNotification()
                    }
                }
            }

            startConnectedPingMonitor(server, immediateTesting = true)
        }
    }

    private fun drainXrayAccessLog(file: File, prevOffset: Long): Long {
        if (!file.exists()) return 0L
        return runCatching {
            var offset = prevOffset
            val length = file.length()
            if (length < offset) {
                offset = 0L
            }
            if (length > ACCESS_LOG_MAX_BYTES && length - offset > ACCESS_LOG_MAX_BYTES) {
                file.writeText("", Charsets.UTF_8)
                return@runCatching 0L
            }
            if (length == offset) return@runCatching offset
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(offset)
                var count = 0
                while (count < ACCESS_LOG_MAX_LINES_PER_TICK) {
                    val line = raf.readLine() ?: break
                    val decoded = line.trim()
                    if (decoded.isNotEmpty() && decoded.contains("accepted ", ignoreCase = true)) {
                        AppLogStore.traffic(decoded)
                    }
                    count++
                }
                raf.filePointer
            }
        }.getOrDefault(prevOffset)
    }

    private suspend fun handleUnexpectedTunnelDrop(
        server: ServerConfig,
        reason: String
    ) {
        val repo = SubscriptionRepository(applicationContext)
        val killSwitch = runCatching { repo.killSwitchEnabledFlow.first() }.getOrDefault(false)
        val autoSwitch = runCatching { repo.autoSwitchOnFailureFlow.first() }.getOrDefault(false)
        if (autoSwitch && !userInitiatedStop.get()) {
            val switched = tryAutoSwitchToNextServer(
                repo = repo,
                failedServer = server,
                removeFailedFromCache = false,
                reason = "tunnel_dropped"
            )
            if (switched) return
        }
        if (killSwitch && !autoSwitch) {
            activateKillSwitchLockdown(server, reason)
        } else {
            failAndStop(
                message = reason.ifBlank { localizedCtx().getString(R.string.error_xray_start_failed) },
                server = server,
                reason = "auto_switch_exhausted"
            )
        }
    }

    private fun activateKillSwitchLockdown(
        server: ServerConfig?,
        reason: String
    ) {
        if (userInitiatedStop.get()) return
        isTunnelActive.set(false)
        isKillSwitchLockdown.set(true)
        pingJob?.cancel()
        pingJob = null
        statsJob?.cancel()
        statsJob = null

        runCatching {
            if (isHevRunning.getAndSet(false)) {
                TProxyService.TProxyStopService()
            }
        }
        tunnelLoopJob?.cancel()
        tunnelLoopJob = null

        runCatching {
            if (LibXrayBridge.isRunning()) {
                LibXrayBridge.stopXray()
            }
        }
        runCatching { SingBoxBridge.stopAndWait() }

        val previousTun = tunInterface
        val lockdownTun = runCatching {
            Builder()
                .setSession("V-Merge Kill Switch")
                .setMtu(TUN_MTU)
                .addAddress(TUN_IPV4, 30)
                .addRoute("0.0.0.0", 0)
                .addAddress(TUN_IPV6, 128)
                .addRoute("::", 0)
                .addDnsServer("1.1.1.1")
                .establish()
        }.getOrNull()

        if (lockdownTun != null) {
            tunInterface = lockdownTun
            runCatching { previousTun?.close() }
        } else {
            tunInterface = previousTun
        }

        AppLogStore.warn("KILLSWITCH", "Lockdown activated: $reason")
        VpnStateHolder.setKillSwitchActive(
            server = server,
            reason = reason
        )
        VpnQuickTileService.requestSync(applicationContext)
        VpnToggleWidgetProvider.updateAll(applicationContext)
        updateNotification(
            title = localizedCtx().getString(R.string.notification_kill_switch_title),
            subtitle = localizedCtx().getString(R.string.notification_kill_switch_subtitle),
            bigText = null
        )
    }

    private fun startConnectedPingMonitor(server: ServerConfig, immediateTesting: Boolean) {
        val socksPort = activeSocksPort
        if (socksPort <= 0) return

        pingJob?.cancel()
        pingJob = serviceScope.launch {
            val tester = ServerLatencyTester(applicationContext)
            val repo = SubscriptionRepository(applicationContext)
            var showTestingIndicator = immediateTesting && latestConnectedPing == null
            var consecutiveDeadChecks = 0
            var prevHevRxBytes = latestRawHevRxBytes
            val monitorStartedAtMs = SystemClock.elapsedRealtime()
            val prevCachedSuccess = VpnStateHolder.latenciesSnapshot.value[server.id] as? LatencyResult.Success
            var qualityState = QualityDegradationState(
                baselinePingMs = prevCachedSuccess?.latencyMs,
                baselineSpeedMbps = prevCachedSuccess?.speedMbps
            )
            var lastSpeedProbeAtMs = 0L
            val fallbackCheckUrls = listOf(
                "https://www.gstatic.com/generate_204",
                ServerLatencyTester.DEFAULT_TEST_URL
            )
            while (isActive && isTunnelActive.get() && activeServer?.id == server.id) {
                if (showTestingIndicator) {
                    latestConnectedPing = LatencyResult.Testing
                    VpnStateHolder.updateConnectedPing(server.id, LatencyResult.Testing)
                    refreshConnectedNotification()
                    VpnToggleWidgetProvider.updateAll(applicationContext)
                    showTestingIndicator = false
                }

                val checkUrl = runCatching { repo.pingCheckUrlFlow.first() }
                    .getOrDefault(ServerLatencyTester.DEFAULT_TEST_URL)
                val probeResult = tester.testThroughSocks5Port(
                    socksPort = socksPort,
                    serverName = server.name,
                    testUrl = checkUrl,
                    timeoutMs = CONNECTED_HEALTH_PROBE_TIMEOUT_MS
                )
                if (!isActive || !isTunnelActive.get() || activeServer?.id != server.id) break

                val latestStats = runCatching { TProxyService.TProxyGetStats() }.getOrNull()
                if (latestStats != null && latestStats.size >= 4) {
                    latestRawHevTxBytes = latestStats[1].coerceAtLeast(0L)
                    latestRawHevRxBytes = latestStats[3].coerceAtLeast(0L)
                }
                val rxDelta = (latestRawHevRxBytes - prevHevRxBytes).coerceAtLeast(0L)
                prevHevRxBytes = latestRawHevRxBytes

                val removeDeadConnected = runCatching { repo.removeDeadConnectedFlow.first() }
                    .getOrDefault(true)
                val inStartupGrace =
                    (SystemClock.elapsedRealtime() - monitorStartedAtMs) < ConnectedHealthEvaluator.CONNECTED_STARTUP_GRACE_MS

                var fallbackResult: LatencyResult? = null
                if (probeResult !is LatencyResult.Success && rxDelta == 0L && isHevRunning.get()) {
                    val normalizedPrimary = ServerLatencyTester.normalizeTestUrl(checkUrl)
                    val fallbackUrl = fallbackCheckUrls.firstOrNull {
                        !it.equals(normalizedPrimary, ignoreCase = true)
                    }
                    if (fallbackUrl != null) {
                        fallbackResult = tester.testThroughSocks5Port(
                            socksPort = socksPort,
                            serverName = server.name,
                            testUrl = fallbackUrl,
                            timeoutMs = CONNECTED_HEALTH_PROBE_TIMEOUT_MS
                        )
                        if (!isActive || !isTunnelActive.get() || activeServer?.id != server.id) break
                        val statsAfterFallback = runCatching { TProxyService.TProxyGetStats() }.getOrNull()
                        if (statsAfterFallback != null && statsAfterFallback.size >= 4) {
                            latestRawHevTxBytes = statsAfterFallback[1].coerceAtLeast(0L)
                            latestRawHevRxBytes = statsAfterFallback[3].coerceAtLeast(0L)
                        }
                    }
                }
                val effectiveRxDelta = (latestRawHevRxBytes - prevHevRxBytes).coerceAtLeast(rxDelta)
                prevHevRxBytes = latestRawHevRxBytes

                val decision = ConnectedHealthEvaluator.evaluate(
                    ConnectedHealthSnapshot(
                        pingResult = probeResult,
                        hevRxBytes = latestRawHevRxBytes,
                        hevTxBytes = latestRawHevTxBytes,
                        prevConsecutiveDeadChecks = consecutiveDeadChecks,
                        isHevRunning = isHevRunning.get(),
                        rxBytesDelta = effectiveRxDelta,
                        inStartupGracePeriod = inStartupGrace,
                        fallbackAlive = fallbackResult is LatencyResult.Success
                    )
                )
                consecutiveDeadChecks = decision.consecutiveDeadChecks

                val effectiveResult = when {
                    decision.tunBlackholed && !decision.hasLiveTraffic -> LatencyResult.Timeout
                    probeResult is LatencyResult.Success -> probeResult
                    fallbackResult is LatencyResult.Success -> fallbackResult
                    decision.hasLiveTraffic -> latestConnectedPing?.takeIf { it is LatencyResult.Success } ?: LatencyResult.Timeout
                    else -> probeResult
                }

                val pingChanged = latestConnectedPing != effectiveResult
                latestConnectedPing = effectiveResult
                VpnStateHolder.updateConnectedPing(server.id, effectiveResult)
                refreshConnectedNotification()
                if (pingChanged) {
                    VpnToggleWidgetProvider.updateAll(applicationContext)
                }

                if (decision.isCycleHealthy) {
                    autoSwitchTriedIds.clear()
                    val autoBestEnabled = runCatching { repo.autoBestServerEnabledFlow.first() }.getOrDefault(false)
                    if (autoBestEnabled && effectiveResult is LatencyResult.Success) {
                        val metric = runCatching { repo.autoBestServerMetricFlow.first() }
                            .getOrDefault(com.example.model.AutoBestServerMetric.PING_AND_SPEED)
                        val nowElapsed = SystemClock.elapsedRealtime()
                        val shouldProbeSpeed = !inStartupGrace &&
                            (metric == com.example.model.AutoBestServerMetric.SPEED ||
                                metric == com.example.model.AutoBestServerMetric.PING_AND_SPEED) &&
                            (lastSpeedProbeAtMs == 0L ||
                                (nowElapsed - lastSpeedProbeAtMs) >= QualityDegradationEvaluator.SPEED_PROBE_INTERVAL_MS)
                        var measuredSpeedMbps: Double? = null
                        if (shouldProbeSpeed) {
                            lastSpeedProbeAtMs = nowElapsed
                            measuredSpeedMbps = tester.measureQuickDownloadSpeedMbpsThroughSocks5(socksPort)
                            if (!isActive || !isTunnelActive.get() || activeServer?.id != server.id) break
                            if (measuredSpeedMbps != null && measuredSpeedMbps.isFinite() && measuredSpeedMbps > 0.0) {
                                val enriched = effectiveResult.copy(speedMbps = measuredSpeedMbps)
                                latestConnectedPing = enriched
                                VpnStateHolder.updateConnectedPing(server.id, enriched)
                            }
                        }
                        val lastSwitch = lastQualitySwitchAtMs.get()
                        val elapsedSinceSwitch = if (lastSwitch <= 0L) Long.MAX_VALUE else (nowElapsed - lastSwitch)
                        val qualityDecision = QualityDegradationEvaluator.evaluate(
                            prevState = qualityState,
                            currentPingMs = effectiveResult.latencyMs,
                            currentSpeedMbps = measuredSpeedMbps,
                            metric = metric,
                            inStartupGrace = inStartupGrace,
                            elapsedSinceLastSwitchMs = elapsedSinceSwitch
                        )
                        qualityState = qualityDecision.nextState
                        if (qualityDecision.shouldSwitch) {
                            val currentMerged = (latestConnectedPing as? LatencyResult.Success) ?: effectiveResult
                            val switched = tryAutoSwitchToBetterServer(
                                repo = repo,
                                currentServer = server,
                                currentResult = currentMerged,
                                metric = metric,
                                reason = qualityDecision.reason ?: "quality_degraded"
                            )
                            if (switched) return@launch
                        }
                    }
                    delay(CONNECTED_PING_INTERVAL_MS)
                } else {
                    val autoSwitch = runCatching { repo.autoSwitchOnFailureFlow.first() }.getOrDefault(false)
                    val killSwitch = runCatching { repo.killSwitchEnabledFlow.first() }.getOrDefault(false)

                    // Switch immediately once 2 consecutive double-probe checks fail (don't wait 3rd cycle)
                    if (autoSwitch && decision.shouldTreatAsDead) {
                        val switched = tryAutoSwitchToNextServer(
                            repo = repo,
                            failedServer = server,
                            removeFailedFromCache = removeDeadConnected,
                            reason = "health_check_failed"
                        )
                        if (switched) return@launch
                    }

                    if (removeDeadConnected) {
                        val confirmedDeadForRemoval =
                            decision.consecutiveDeadChecks >= ConnectedHealthEvaluator.REMOVE_DEAD_CONSECUTIVE_THRESHOLD
                        if (!confirmedDeadForRemoval) {
                            delay(ConnectedHealthEvaluator.DEAD_CHECK_RETRY_DELAY_MS)
                        } else {
                            autoSwitchTriedIds.add(server.id)
                            AppLogStore.warn("VPN", "Removed dead connected server: ${server.name}")
                            VpnStateHolder.reportDeadConnectedServer(server)
                            runCatching { repo.removeServerFromCache(server) }

                            val deadReason = localizedCtx().getString(R.string.error_connected_dead_removed, server.name)
                            if (killSwitch && !autoSwitch) {
                                activateKillSwitchLockdown(
                                    server = server,
                                    reason = deadReason
                                )
                            } else {
                                failAndStop(deadReason, server, reason = "auto_switch_exhausted")
                            }
                            return@launch
                        }
                    } else if (effectiveResult is LatencyResult.Timeout) {
                        if (killSwitch && !autoSwitch) {
                            activateKillSwitchLockdown(
                                server = server,
                                reason = localizedCtx().getString(R.string.warning_connected_dead_title)
                            )
                            return@launch
                        }
                        delay(ConnectedHealthEvaluator.DEAD_CHECK_RETRY_DELAY_MS)
                    } else {
                        delay(CONNECTED_PING_INTERVAL_MS)
                    }
                }
            }
        }
    }

    private suspend fun tryAutoSwitchToNextServer(
        repo: SubscriptionRepository,
        failedServer: ServerConfig,
        removeFailedFromCache: Boolean,
        reason: String
    ): Boolean {
        if (userInitiatedStop.get()) return false
        if (autoSwitchTriedIds.size >= MAX_AUTO_SWITCH_ATTEMPTS) {
            AppLogStore.warn(
                "VPN",
                "Auto-switch stopped after $MAX_AUTO_SWITCH_ATTEMPTS attempts (reason=$reason)"
            )
            return false
        }
        autoSwitchTriedIds.add(failedServer.id)
        val nextServer = selectNextReplacementServer(
            repo = repo,
            failedServerId = failedServer.id,
            excludeIds = autoSwitchTriedIds.toSet()
        ) ?: return false

        if (userInitiatedStop.get()) return false
        if (reason == "health_check_failed" && activeServer?.id != failedServer.id) {
            return false
        }
        VpnStateHolder.updateConnectedPing(failedServer.id, LatencyResult.Timeout)
        if (removeFailedFromCache) {
            AppLogStore.warn("VPN", "Removed dead connected server: ${failedServer.name}")
            VpnStateHolder.reportDeadConnectedServer(failedServer)
            runCatching { repo.removeServerFromCache(failedServer) }
        }
        AppLogStore.info(
            "VPN",
            "Auto-switching ($reason): ${failedServer.name} -> ${nextServer.name} (${nextServer.protocol.displayName})"
        )
        val preserveTun = tunInterface != null && !isKillSwitchLockdown.get()
        updateNotification(
            title = localizedCtx().getString(R.string.notification_switching_title, nextServer.name),
            subtitle = nextServer.protocol.displayName,
            bigText = null
        )
        startTunnel(
            server = nextServer,
            resetAutoSwitchHistory = false,
            preserveExistingTun = preserveTun
        )
        return true
    }

    private suspend fun tryAutoSwitchToBetterServer(
        repo: SubscriptionRepository,
        currentServer: ServerConfig,
        currentResult: LatencyResult.Success,
        metric: com.example.model.AutoBestServerMetric,
        reason: String
    ): Boolean {
        if (userInitiatedStop.get() || activeServer?.id != currentServer.id) return false
        val nowMs = SystemClock.elapsedRealtime()
        // Prune expired cooldowns
        degradedServerCooldowns.entries.removeIf { (_, untilMs) -> untilMs <= nowMs }
        val activeCooldowns = degradedServerCooldowns.keys.toSet()

        val nextServer = runCatching {
            val cached = repo.cachedSubscriptionFlow.first()
            if (cached.rawText.isBlank()) return@runCatching null
            val excludedCountries = repo.excludedCountriesFlow.first()
            val parsedServers = ShareLinkParser.parseSubscriptionText(cached.rawText).servers
            val namedServers = CountryResolver.applyCachedCountries(
                servers = parsedServers,
                hostCountryCache = cached.countryCache,
                language = currentLanguage
            )
            val latenciesMap = VpnStateHolder.latenciesSnapshot.value
            AutoSwitchSelector.selectBestServerByQuality(
                currentServerId = currentServer.id,
                currentResult = currentResult,
                servers = namedServers,
                latencies = latenciesMap,
                metric = metric,
                hostCountryCache = cached.countryCache,
                excludedCountryCodes = excludedCountries,
                cooldownIds = activeCooldowns,
                requireSignificantlyBetter = false
            )
        }.onFailure { err ->
            AppLogStore.warn("VPN", "Auto-best selector error: ${err.message ?: err.javaClass.simpleName}")
        }.getOrNull() ?: return false

        if (userInitiatedStop.get() || activeServer?.id != currentServer.id) return false
        degradedServerCooldowns[currentServer.id] = nowMs + QualityDegradationEvaluator.DEGRADED_SERVER_COOLDOWN_MS
        lastQualitySwitchAtMs.set(nowMs)
        AppLogStore.info(
            "VPN",
            "Auto-best switch ($reason, metric=${metric.storageKey}): ${currentServer.name} -> ${nextServer.name}"
        )
        val preserveTun = tunInterface != null && !isKillSwitchLockdown.get()
        updateNotification(
            title = localizedCtx().getString(R.string.notification_switching_title, nextServer.name),
            subtitle = nextServer.protocol.displayName,
            bigText = null
        )
        startTunnel(
            server = nextServer,
            resetAutoSwitchHistory = false,
            preserveExistingTun = preserveTun
        )
        return true
    }

    private suspend fun selectNextReplacementServer(
        repo: SubscriptionRepository,
        failedServerId: String,
        excludeIds: Set<String>
    ): ServerConfig? {
        return runCatching {
            val cached = repo.cachedSubscriptionFlow.first()
            if (cached.rawText.isBlank()) {
                AppLogStore.warn("VPN", "Auto-switch skipped: server cache is empty")
                return@runCatching null
            }
            val excludedCountries = repo.excludedCountriesFlow.first()
            val parsedServers = ShareLinkParser.parseSubscriptionText(cached.rawText).servers
            val namedServers = CountryResolver.applyCachedCountries(
                servers = parsedServers,
                hostCountryCache = cached.countryCache,
                language = currentLanguage
            )
            val latenciesMap = VpnStateHolder.latenciesSnapshot.value + (failedServerId to LatencyResult.Timeout)
            val selected = AutoSwitchSelector.selectNextServer(
                currentServerId = failedServerId,
                servers = namedServers,
                latencies = latenciesMap,
                hostCountryCache = cached.countryCache,
                excludedCountryCodes = excludedCountries,
                alreadyTriedIds = excludeIds
            )
            if (selected == null) {
                val timeoutCount = namedServers.count { latenciesMap[it.id] is LatencyResult.Timeout }
                AppLogStore.warn(
                    "VPN",
                    "Auto-switch found no candidate: parsed=${namedServers.size}, tried=${excludeIds.size}, timeouts=$timeoutCount, excluded=${excludedCountries.size}"
                )
            }
            selected
        }.onFailure { err ->
            AppLogStore.warn("VPN", "Auto-switch selector error: ${err.message ?: err.javaClass.simpleName}")
        }.getOrNull()
    }

    private fun refreshConnectedNotification() {
        if (isKillSwitchLockdown.get()) return
        val server = activeServer ?: return
        if (!isTunnelActive.get()) return
        val (title, subtitle, bigText) = formatConnectedNotificationContent(
            localizedContext = localizedCtx(),
            language = currentLanguage,
            server = server,
            sample = latestTrafficSample,
            pingResult = latestConnectedPing
        )
        updateNotification(
            title = title,
            subtitle = subtitle,
            bigText = bigText
        )
    }

    private suspend fun waitForLocalSocksPort(port: Int): Boolean {
        repeat(SOCKS_WAIT_MAX_ATTEMPTS) {
            val open = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 150)
                }
                true
            }.getOrDefault(false)
            if (open) return true
            delay(50L)
        }
        return false
    }

    private suspend fun failAndStop(
        message: String,
        server: ServerConfig,
        reason: String = "tunnel_error"
    ) {
        if (!userInitiatedStop.get()) {
            val repo = SubscriptionRepository(applicationContext)
            val killSwitch = runCatching { repo.killSwitchEnabledFlow.first() }.getOrDefault(false)
            val autoSwitch = runCatching { repo.autoSwitchOnFailureFlow.first() }.getOrDefault(false)
            if (autoSwitch && reason != "vpn_service_establish_failed" && reason != "auto_switch_exhausted") {
                val switched = tryAutoSwitchToNextServer(
                    repo = repo,
                    failedServer = server,
                    removeFailedFromCache = false,
                    reason = reason
                )
                if (switched) return
            }
            if (wasConnectedInSession.get() && killSwitch && !autoSwitch) {
                activateKillSwitchLockdown(server, message)
                return
            }
        }
        AppLogStore.error("VPN", "Tunnel failed (${server.name}, reason=$reason): $message")
        teardownEnginesOnly()
        VpnStateHolder.setError(message, server)
        VpnQuickTileService.requestSync(applicationContext)
        VpnToggleWidgetProvider.updateAll(applicationContext)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopTunnel(preserveError: Boolean, reason: String = "stop") {
        autoSwitchTriedIds.clear()
        degradedServerCooldowns.clear()
        wasConnectedInSession.set(false)
        isKillSwitchLockdown.set(false)
        connectJob?.cancel()
        connectJob = null
        teardownEnginesOnly()
        AppLogStore.info("VPN", "Tunnel stopped (reason=$reason, preserveError=$preserveError)")
        if (!preserveError) {
            VpnStateHolder.setDisconnected()
        }
        VpnQuickTileService.requestSync(applicationContext)
        VpnToggleWidgetProvider.updateAll(applicationContext)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun teardownEnginesOnly(closeTun: Boolean = true) {
        val portToRelease = activeSocksPort
        isTunnelActive.set(false)
        pingJob?.cancel()
        pingJob = null
        stopFakeGpsMonitor()
        statsJob?.cancel()
        statsJob = null

        runCatching {
            if (isHevRunning.getAndSet(false)) {
                TProxyService.TProxyStopService()
            }
        }
        tunnelLoopJob?.cancel()
        tunnelLoopJob = null

        runCatching {
            if (LibXrayBridge.isRunning()) {
                LibXrayBridge.stopXrayAndWait()
            }
        }
        runCatching { SingBoxBridge.stopAndWait() }
        if (portToRelease > 0) {
            LibXrayBridge.releasePorts(listOf(portToRelease))
        }

        if (closeTun) {
            runCatching { tunInterface?.close() }
            tunInterface = null
            activeRoutingSignature = null
        }
        activeServer = null
        activeSocksPort = 0
        latestConnectedPing = null
        latestTrafficSample = TrafficSample()
        latestRawHevRxBytes = 0L
        latestRawHevTxBytes = 0L
        lastNotificationSignature = null
    }

    private fun stopFakeGpsMonitor() {
        fakeGpsJob?.cancel()
        fakeGpsJob = null
        FakeGpsController.clearMockLocation(applicationContext)
        VpnStateHolder.updateFakeGpsStatus(FakeGpsStatus.Inactive)
    }

    private fun startFakeGpsMonitor(server: ServerConfig, socksPort: Int) {
        fakeGpsJob?.cancel()
        fakeGpsJob = serviceScope.launch {
            val repo = SubscriptionRepository(applicationContext)
            val enabled = runCatching { repo.fakeGpsEnabledFlow.first() }.getOrDefault(false)
            if (!enabled) {
                FakeGpsController.clearMockLocation(applicationContext)
                VpnStateHolder.updateFakeGpsStatus(FakeGpsStatus.Inactive)
                return@launch
            }

            val cachedCountries = runCatching { repo.cachedSubscriptionFlow.first().countryCache }.getOrDefault(emptyMap())
            val fallbackCode = CountryResolver.resolveServerCountryCode(server, cachedCountries)
            var currentPoint: GeoPoint? = FakeGpsController.coordinatesForCountry(fallbackCode)

            if (currentPoint != null) {
                val initialStatus = FakeGpsController.applyMockLocation(applicationContext, currentPoint)
                VpnStateHolder.updateFakeGpsStatus(initialStatus)
                if (initialStatus is FakeGpsStatus.Active) {
                    AppLogStore.info(
                        "FAKE_GPS",
                        "Spoofing location (fallback): ${currentPoint.countryCode} ${currentPoint.city} (${"%.4f".format(Locale.US, currentPoint.latitude)}, ${"%.4f".format(Locale.US, currentPoint.longitude)})"
                    )
                } else if (initialStatus is FakeGpsStatus.PermissionRequired) {
                    AppLogStore.warn("FAKE_GPS", "Mock location app is not selected in Developer Options")
                }
            }

            val resolverJob = launch {
                val exact = runCatching {
                    CountryResolver().resolveExitGeoThroughSocks5(
                        socksPort = socksPort,
                        latencyTester = ServerLatencyTester(applicationContext),
                        timeoutMs = CONNECTED_HEALTH_PROBE_TIMEOUT_MS
                    )
                }.getOrNull()
                if (exact != null && isActive && isTunnelActive.get() && activeServer?.id == server.id) {
                    currentPoint = exact
                    val updated = FakeGpsController.applyMockLocation(applicationContext, exact)
                    VpnStateHolder.updateFakeGpsStatus(updated)
                    if (updated is FakeGpsStatus.Active) {
                        AppLogStore.info(
                            "FAKE_GPS",
                            "Spoofing location (exit IP): ${exact.countryCode} ${exact.city} (${"%.4f".format(Locale.US, exact.latitude)}, ${"%.4f".format(Locale.US, exact.longitude)})"
                        )
                    }
                }
            }

            var lastLoggedStatusClass: String? = null
            try {
                while (isActive && isTunnelActive.get() && activeServer?.id == server.id) {
                    val stillEnabled = runCatching { repo.fakeGpsEnabledFlow.first() }.getOrDefault(false)
                    if (!stillEnabled) {
                        FakeGpsController.clearMockLocation(applicationContext)
                        VpnStateHolder.updateFakeGpsStatus(FakeGpsStatus.Inactive)
                        break
                    }
                    val target = currentPoint
                    if (target != null) {
                        val status = FakeGpsController.applyMockLocation(applicationContext, target)
                        VpnStateHolder.updateFakeGpsStatus(status)
                        val key = status.javaClass.simpleName
                        if (status is FakeGpsStatus.PermissionRequired && lastLoggedStatusClass != key) {
                            AppLogStore.warn("FAKE_GPS", "Mock location app is not selected in Developer Options")
                        } else if (status is FakeGpsStatus.Error && lastLoggedStatusClass != key) {
                            AppLogStore.warn("FAKE_GPS", "Mock location error: ${status.message}")
                        }
                        lastLoggedStatusClass = key
                    }
                    delay(FAKE_GPS_REFRESH_INTERVAL_MS)
                }
            } finally {
                resolverJob.cancel()
            }
        }
    }

    private fun isActiveCoreRunning(): Boolean = when (activeCoreEngine) {
        VpnCoreEngine.XRAY -> LibXrayBridge.isRunning()
        VpnCoreEngine.SING_BOX -> SingBoxBridge.isRunning()
    }

    override fun onRevoke() {
        AppLogStore.warn("VPN", "Disconnect requested (reason=system_revoke)")
        userInitiatedStop.set(true)
        stopTunnel(preserveError = false, reason = "system_revoke")
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        val currentState = VpnStateHolder.connectionState.value
        val reason = if (userInitiatedStop.get()) "user_destroy" else "service_destroyed"
        if (activeServer != null || isTunnelActive.get()) {
            AppLogStore.info("VPN", "Disconnect requested (reason=$reason)")
        }
        stopTunnel(preserveError = currentState is VpnConnectionState.Error, reason = reason)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val lCtx = localizedCtx()
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                lCtx.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = lCtx.getString(R.string.notification_channel_desc)
            }
            manager?.createNotificationChannel(channel)
        }
    }

    private fun startForegroundWithStatus(
        title: String,
        subtitle: String,
        bigText: String?
    ) {
        lastNotificationSignature = "$title|$subtitle|${bigText.orEmpty()}"
        val notification = buildNotification(title, subtitle, bigText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(
        title: String,
        subtitle: String,
        bigText: String?
    ) {
        val signature = "$title|$subtitle|${bigText.orEmpty()}"
        if (signature == lastNotificationSignature) return
        lastNotificationSignature = signature
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(title, subtitle, bigText))
    }

    private fun resolveNotificationThemeIsDark(): Boolean {
        val repo = SubscriptionRepository(applicationContext)
        val mode = runCatching {
            kotlinx.coroutines.runBlocking { repo.themeModeFlow.first() }
        }.getOrDefault(AppThemeMode.SYSTEM)
        return when (mode) {
            AppThemeMode.DARK -> true
            AppThemeMode.LIGHT -> false
            AppThemeMode.SYSTEM -> {
                val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMode == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    private fun buildNotification(
        title: String,
        subtitle: String,
        bigText: String?
    ): Notification {
        val lCtx = localizedCtx()
        val isDark = resolveNotificationThemeIsDark()
        val state = VpnStateHolder.connectionState.value
        val (accentColor, statusSubText) = when (state) {
            is VpnConnectionState.KillSwitchActive ->
                Color.parseColor(if (isDark) "#FF7B72" else "#DC4C42") to
                    lCtx.getString(R.string.notification_status_killswitch)
            is VpnConnectionState.Connecting ->
                Color.parseColor(if (isDark) "#F28E82" else "#E36F63") to
                    lCtx.getString(R.string.notification_status_connecting)
            else ->
                Color.parseColor(if (isDark) "#6EA8FF" else "#3B7CEB") to
                    lCtx.getString(R.string.notification_status_connected)
        }
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            createDisconnectIntent(this, reason = "notification"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nextServerIntent = PendingIntent.getService(
            this,
            2,
            createNextServerIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn_notification)
            .setColor(accentColor)
            .setSubText(statusSubText)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .apply {
                if (!bigText.isNullOrBlank()) {
                    setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
                }
                if (activeServer != null) {
                    addAction(0, lCtx.getString(R.string.action_next_server), nextServerIntent)
                }
            }
            .addAction(0, lCtx.getString(R.string.action_disconnect), disconnectIntent)
            .build()
    }
}