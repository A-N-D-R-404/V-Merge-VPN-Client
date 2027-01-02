package com.example.ui

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AppLogStore
import com.example.data.AppReleaseUpdate
import com.example.data.AppUpdateDownloadState
import com.example.data.AppUpdateRepository
import com.example.data.CountryResolver
import com.example.data.GeoFilesRepository
import com.example.data.GeoPreferencesState
import com.example.data.InstalledAppInfo
import com.example.data.InstalledAppsRepository
import com.example.data.NetworkStatusHelper
import com.example.data.OnlinePresenceRepository
import com.example.data.PinSecurityManager
import com.example.data.RuRestrictionChecker
import com.example.data.SubscriptionRepository
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.AutoUpdateFrequency
import com.example.model.ConnectivityIssue
import com.example.model.GeoRoutingRule
import com.example.model.LatencyResult
import com.example.model.ParseError
import com.example.model.RuRestrictionState
import com.example.model.RuRestrictionStatus
import com.example.model.ServerConfig
import com.example.model.SubscriptionUpdatePreferences
import com.example.model.VpnAppRoutingMode
import com.example.model.VpnConnectionState
import com.example.model.VpnProtocol
import com.example.model.SpeedTestState
import com.example.model.VpnTrafficSnapshot
import com.example.parser.ShareLinkParser
import com.example.vpn.AutoSwitchSelector
import com.example.vpn.VpnStateHolder
import com.example.xray.ServerLatencyTester
import com.example.xray.SpeedTestRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class MainUiState(
    val isLoading: Boolean = false,
    val servers: List<ServerConfig> = emptyList(),
    val parseErrors: List<ParseError> = emptyList(),
    val ignoredCommentCount: Int = 0,
    val repoUpdatedAtText: String? = null,
    val headerComments: List<String> = emptyList(),
    val selectedServerId: String? = null,
    val lastConnectedServerId: String? = null,
    val searchQuery: String = "",
    val protocolFilter: VpnProtocol? = null,
    val countryFilter: String? = null,
    val fetchError: String? = null,
    val actionMessage: String? = null,
    val isActionSuccess: Boolean = false,
    val lastUpdatedMs: Long = 0L,
    val connectionState: VpnConnectionState = VpnConnectionState.Disconnected,
    val latencies: Map<String, LatencyResult> = emptyMap(),
    val isTestingAll: Boolean = false,
    val testingProgressCount: Int = 0,
    val testingTotalCount: Int = 0,
    val testingWorkingCount: Int = 0,
    val testingBrokenCount: Int = 0,
    val isSortedByLatency: Boolean = false,
    val routingMode: VpnAppRoutingMode = VpnAppRoutingMode.ALL_APPS,
    val vpnCoreMode: com.example.model.VpnCoreMode = com.example.model.VpnCoreMode.AUTO,
    val bypassDomains: List<String> = emptyList(),
    val allowedPackages: Set<String> = emptySet(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
    val appSearchQuery: String = "",
    val updateFrequency: AutoUpdateFrequency = AutoUpdateFrequency.MANUAL,
    val updateWifiOnly: Boolean = false,
    val autoTestAfterUpdate: Boolean = false,
    val concurrentTestsCount: Int = ServerLatencyTester.DEFAULT_CONCURRENT_TESTS,
    val removeDeadConnectedConfig: Boolean = true,
    val pingCheckUrl: String = ServerLatencyTester.DEFAULT_TEST_URL,
    val autoSwitchOnFailure: Boolean = false,
    val autoBestServerEnabled: Boolean = false,
    val autoBestServerMetric: com.example.model.AutoBestServerMetric = com.example.model.AutoBestServerMetric.PING_AND_SPEED,
    val excludedCountryCodes: Set<String> = emptySet(),
    val availableExclusionCountries: List<Pair<String, String>> = emptyList(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val transparentBackground: Boolean = true,
    val appLanguage: AppLanguage = AppLanguage.systemDefault(),
    val killSwitchEnabled: Boolean = false,
    val killSwitchConflictMessage: String? = null,
    val fakeGpsEnabled: Boolean = false,
    val isMockLocationGranted: Boolean = false,
    val fakeGpsStatus: com.example.vpn.FakeGpsStatus = com.example.vpn.FakeGpsStatus.Inactive,
    val connectivityIssue: ConnectivityIssue = ConnectivityIssue.NONE,
    val isPinEnabled: Boolean = false,
    val isBiometricEnabled: Boolean = false,
    val isBiometricAvailable: Boolean = false,
    val isAppUnlocked: Boolean = true,
    val isPinStateResolved: Boolean = true,
    val isUserAgreementAccepted: Boolean = true,
    val isUserAgreementResolved: Boolean = true,
    val isResolvingCountries: Boolean = false,
    val countryResolutionProgress: Int = 0,
    val countryResolutionTotal: Int = 0,
    val refreshWorkingCount: Int = 0,
    val refreshBrokenCount: Int = 0,
    val pendingConnectionServerUri: String? = null,
    val awaitingSystemConsent: Boolean = false,
    val geoPrefs: GeoPreferencesState = GeoPreferencesState(),
    val isUpdatingGeoFiles: Boolean = false,
    val geoStatusMessage: String? = null,
    val isGeoStatusError: Boolean = false,
    val onlineUsersCount: Int? = null,
    val isPresenceConfigured: Boolean = false,
    val availableAppUpdate: AppReleaseUpdate? = null,
    val appUpdateDownloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    val isCheckingAppUpdate: Boolean = false,
    val showAppUpdateDialog: Boolean = false,
    val unknownSourcesHintVisible: Boolean = false,
    val manualUpdateStatusMessage: String? = null,
    val manualUpdateStatusSeq: Long = 0L,
    val ruRestrictionState: RuRestrictionState = RuRestrictionState()
) {
    val visibleServers: List<ServerConfig>
        get() = if (excludedCountryCodes.isEmpty()) {
            servers
        } else {
            CountryResolver.filterOutExcludedCountries(
                servers = servers,
                excludedCountryCodes = excludedCountryCodes
            )
        }

    val selectedServer: ServerConfig?
        get() = visibleServers.firstOrNull { it.id == selectedServerId }

    val pinnedServerId: String?
        get() = when (connectionState) {
            is VpnConnectionState.Connected -> connectionState.server.id
            is VpnConnectionState.Connecting -> connectionState.server.id
            else -> if (isSortedByLatency) {
                null
            } else {
                lastConnectedServerId?.takeIf { id -> visibleServers.any { it.id == id } }
            }
        }

    val targetServerForPanel: ServerConfig?
        get() = when (connectionState) {
            is VpnConnectionState.Connected -> connectionState.server
            is VpnConnectionState.Connecting -> connectionState.server
            is VpnConnectionState.KillSwitchActive -> connectionState.server ?: selectedServer
            else -> selectedServer
        }

    val isTargetServerUnreachable: Boolean
        get() {
            val target = targetServerForPanel ?: return false
            return latencies[target.id] is LatencyResult.Timeout
        }

    val brokenServerCount: Int
        get() = visibleServers.count { latencies[it.id] is LatencyResult.Timeout }

    val filteredServers: List<ServerConfig>
        get() {
            val base = visibleServers
            val query = searchQuery.trim()
            if (protocolFilter == null && countryFilter == null && query.isEmpty()) {
                return base
            }
            return base.filter { server ->
                val matchesProtocol = protocolFilter == null || server.protocol == protocolFilter
                val matchesCountry = countryFilter == null || server.name == countryFilter
                val matchesQuery = query.isEmpty() ||
                    server.name.contains(query, ignoreCase = true) ||
                    server.host.contains(query, ignoreCase = true) ||
                    server.protocol.displayName.contains(query, ignoreCase = true) ||
                    server.tags.any { it.contains(query, ignoreCase = true) }
                matchesProtocol && matchesCountry && matchesQuery
            }
        }

    val filteredInstalledApps: List<InstalledAppInfo>
        get() {
            val query = appSearchQuery.trim()
            if (query.isEmpty()) return installedApps
            return installedApps.filter { app ->
                app.label.contains(query, ignoreCase = true) ||
                    app.packageName.contains(query, ignoreCase = true)
            }
        }

    val protocolCounts: Map<VpnProtocol, Int>
        get() = visibleServers.groupingBy { it.protocol }.eachCount()

    val countryCounts: Map<String, Int>
        get() {
            val base = visibleServers
            val scoped = if (protocolFilter == null) {
                base
            } else {
                base.filter { it.protocol == protocolFilter }
            }
            if (scoped.isEmpty()) return emptyMap()
            val raw = scoped.groupingBy { it.name }.eachCount()
            return raw.entries
                .sortedWith(
                    compareBy<Map.Entry<String, Int>>(
                        { CountryResolver.isUnknownCountryName(it.key) },
                        { -it.value },
                        { it.key.lowercase(Locale.ROOT) }
                    )
                )
                .associate { it.key to it.value }
        }
}

internal data class LiveHealthCheckUpdate(
    val servers: List<ServerConfig>,
    val latencies: Map<String, LatencyResult>,
    val selectedServerId: String?,
    val lastConnectedServerId: String?,
    val removedAsBroken: Boolean
)

internal data class FinalizeTestAllUpdate(
    val servers: List<ServerConfig>,
    val latencies: Map<String, LatencyResult>,
    val selectedServerId: String?,
    val lastConnectedServerId: String?,
    val isSortedByLatency: Boolean,
    val restoredBecauseAllFailed: Boolean
)

class MainViewModel(
    application: Application,
    private val repository: SubscriptionRepository,
    private val latencyTester: ServerLatencyTester,
    private val installedAppsRepository: InstalledAppsRepository =
        InstalledAppsRepository(application.applicationContext),
    private val countryResolver: CountryResolver = CountryResolver(),
    private val geoFilesRepository: GeoFilesRepository =
        GeoFilesRepository(application.applicationContext),
    private val onlinePresenceRepository: OnlinePresenceRepository =
        OnlinePresenceRepository(),
    private val appUpdateRepository: AppUpdateRepository =
        AppUpdateRepository(application.applicationContext),
    private val ruRestrictionChecker: RuRestrictionChecker =
        RuRestrictionChecker()
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = SubscriptionRepository(application.applicationContext),
        latencyTester = ServerLatencyTester(application.applicationContext),
        installedAppsRepository = InstalledAppsRepository(application.applicationContext),
        countryResolver = CountryResolver(),
        geoFilesRepository = GeoFilesRepository(application.applicationContext),
        onlinePresenceRepository = OnlinePresenceRepository(),
        appUpdateRepository = AppUpdateRepository(application.applicationContext),
        ruRestrictionChecker = RuRestrictionChecker()
    )

    private val _uiState = MutableStateFlow(
        MainUiState(
            themeMode = AppThemeMode.SYSTEM,
            isPresenceConfigured = onlinePresenceRepository.isConfigured
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val trafficSnapshot: StateFlow<VpnTrafficSnapshot> = VpnStateHolder.trafficSnapshot

    private val speedTestRunner = SpeedTestRunner(latencyTester)
    private val _speedTestState = MutableStateFlow(SpeedTestState())
    val speedTestState: StateFlow<SpeedTestState> = _speedTestState.asStateFlow()
    private var speedTestJob: Job? = null
    private var exitCountryJob: Job? = null

    private var testAllJob: Job? = null
    private var priorityCheckJob: Job? = null
    private val singleTestJobs = mutableMapOf<String, Job>()
    private var presenceJob: Job? = null
    private var ruRestrictionJob: Job? = null
    private var ruRestrictionSingleCheckJob: Job? = null
    @Volatile
    private var isForegroundForRuMonitor: Boolean = false
    private var autoRefreshJob: Job? = null
    private var appUpdateCheckJob: Job? = null
    private var appUpdateDownloadJob: Job? = null
    private var refreshJob: Job? = null
    @Volatile
    private var refreshCancelledByUser: Boolean = false
    private var lastConnectedRawUri: String? = null
    private var lastRefreshStartedMs: Long = 0L
    private var initialCacheLoaded: Boolean = false
    private var refreshGeneration: Int = 0
    private var hostCountryCache: Map<String, String> = emptyMap()
    private var countryCacheNeedsRevalidation: Boolean = false
    private var allLoadedServers: List<ServerConfig> = emptyList()
    private var currentPinHash: String? = null

    companion object {
        private const val FOREGROUND_REFRESH_COOLDOWN_MS = 3_000L
        private const val AUTO_REFRESH_CHECK_INTERVAL_MIN_MS = 10_000L
        private const val LARGE_LIST_UI_THROTTLE_THRESHOLD = 50
        private const val LARGE_LIST_UI_THROTTLE_MS = 160L
        private const val FUTURE_SKEW_TOLERANCE_MS = 5L * 60L * 1000L

        internal fun parseRepoTimestampMs(
            raw: String?,
            nowMs: Long = System.currentTimeMillis()
        ): Long {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty()) return 0L
            val patterns = listOf(
                "dd.MM.yyyy HH:mm:ss",
                "dd.MM.yyyy HH:mm",
                "dd.MM.yyyy",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd HH:mm",
                "yyyy-MM-dd"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    java.text.SimpleDateFormat(pattern, Locale.US).apply {
                        isLenient = false
                    }.parse(clean)?.time
                }.getOrNull()
                if (parsed != null && parsed > 0L && parsed <= nowMs + FUTURE_SKEW_TOLERANCE_MS) {
                    return parsed.coerceAtMost(nowMs)
                }
            }
            return 0L
        }

        internal fun effectiveLastUpdateMs(
            lastUpdatedMs: Long,
            repoUpdatedAtText: String?,
            nowMs: Long = System.currentTimeMillis()
        ): Long {
            val validAppMs = if (lastUpdatedMs in 1L..(nowMs + FUTURE_SKEW_TOLERANCE_MS)) {
                lastUpdatedMs.coerceAtMost(nowMs)
            } else {
                0L
            }
            val configMs = parseRepoTimestampMs(repoUpdatedAtText, nowMs)
            return maxOf(validAppMs, configMs)
        }

        internal fun shouldAutoUpdate(
            prefs: SubscriptionUpdatePreferences,
            lastUpdatedMs: Long,
            isWifiConnected: Boolean,
            nowMs: Long = System.currentTimeMillis(),
            repoUpdatedAtText: String? = null
        ): Boolean {
            if (prefs.frequency != AutoUpdateFrequency.AUTO_HOURLY) return false
            if (prefs.wifiOnly && !isWifiConnected) return false
            val referenceMs = effectiveLastUpdateMs(
                lastUpdatedMs = lastUpdatedMs,
                repoUpdatedAtText = repoUpdatedAtText,
                nowMs = nowMs
            )
            return referenceMs <= 0L || (nowMs - referenceMs) >= prefs.frequency.intervalMs
        }

        internal fun arrangeServers(
            servers: List<ServerConfig>,
            pinnedServerId: String?,
            latencies: Map<String, LatencyResult>,
            sortByLatency: Boolean,
            metric: com.example.model.AutoBestServerMetric = com.example.model.AutoBestServerMetric.PING_AND_SPEED
        ): List<ServerConfig> {
            if (servers.isEmpty()) return emptyList()
            val pinned = pinnedServerId?.let { id -> servers.firstOrNull { it.id == id } }
            val others = if (pinned != null) servers.filter { it.id != pinned.id } else servers

            val sortedOthers = if (sortByLatency) {
                val successCmp = com.example.model.LatencyQualityScorer.comparator(metric)
                others.sortedWith(Comparator { a, b ->
                    val ra = latencies[a.id]
                    val rb = latencies[b.id]
                    fun rank(r: LatencyResult?): Int = when (r) {
                        is LatencyResult.Success -> 0
                        is LatencyResult.Testing -> 1
                        is LatencyResult.Idle, null -> 2
                        is LatencyResult.Timeout -> 3
                    }
                    val rankCmp = rank(ra).compareTo(rank(rb))
                    if (rankCmp != 0) return@Comparator rankCmp
                    if (ra is LatencyResult.Success && rb is LatencyResult.Success) {
                        successCmp.compare(ra, rb)
                    } else {
                        0
                    }
                })
            } else {
                others
            }

            return if (pinned != null) listOf(pinned) + sortedOthers else sortedOthers
        }

        internal fun applyLiveHealthCheckResult(
            servers: List<ServerConfig>,
            latencies: Map<String, LatencyResult>,
            serverId: String,
            result: LatencyResult,
            activeServerId: String?,
            selectedServerId: String?,
            lastConnectedServerId: String?
        ): LiveHealthCheckUpdate {
            val shouldRemoveBroken = result is LatencyResult.Timeout && serverId != activeServerId
            val updatedServers = if (shouldRemoveBroken) {
                servers.filterNot { it.id == serverId }
            } else {
                servers
            }
            val updatedLatencies = if (shouldRemoveBroken) {
                latencies - serverId
            } else {
                latencies + (serverId to result)
            }

            val sortedServers = arrangeServers(
                servers = updatedServers,
                pinnedServerId = activeServerId,
                latencies = updatedLatencies,
                sortByLatency = true
            )

            val nextSelectedId = selectedServerId
                ?.takeIf { id -> sortedServers.any { it.id == id } }
                ?: sortedServers.firstOrNull()?.id

            val nextLastConnectedId = lastConnectedServerId
                ?.takeIf { id -> sortedServers.any { it.id == id } }

            return LiveHealthCheckUpdate(
                servers = sortedServers,
                latencies = updatedLatencies,
                selectedServerId = nextSelectedId,
                lastConnectedServerId = nextLastConnectedId,
                removedAsBroken = shouldRemoveBroken
            )
        }

        internal fun finalizeTestAllState(
            currentServers: List<ServerConfig>,
            currentLatencies: Map<String, LatencyResult>,
            serversBeforeTest: List<ServerConfig>,
            selectedBeforeTest: String?,
            lastConnectedBeforeTest: String?,
            currentSelectedId: String?,
            currentLastConnectedId: String?,
            activeServerId: String?,
            failedServerIds: Set<String>,
            workingCount: Int,
            brokenCount: Int
        ): FinalizeTestAllUpdate {
            val cleanedLatencies = currentLatencies.mapValues { (_, v) ->
                if (v is LatencyResult.Testing) LatencyResult.Idle else v
            }

            if (workingCount == 0 && brokenCount > 0 && serversBeforeTest.isNotEmpty()) {
                val restoredLatencies = cleanedLatencies.toMutableMap()
                for (failedId in failedServerIds) {
                    restoredLatencies[failedId] = LatencyResult.Timeout
                }
                val pinnedId = activeServerId ?: lastConnectedBeforeTest
                    ?.takeIf { id -> serversBeforeTest.any { it.id == id } }
                val restoredServers = arrangeServers(
                    servers = serversBeforeTest,
                    pinnedServerId = pinnedId,
                    latencies = restoredLatencies,
                    sortByLatency = false
                )
                val restoredSelected = selectedBeforeTest
                    ?.takeIf { id -> restoredServers.any { it.id == id } }
                    ?: restoredServers.firstOrNull()?.id
                val restoredLastConnected = lastConnectedBeforeTest
                    ?.takeIf { id -> restoredServers.any { it.id == id } }
                return FinalizeTestAllUpdate(
                    servers = restoredServers,
                    latencies = restoredLatencies,
                    selectedServerId = restoredSelected,
                    lastConnectedServerId = restoredLastConnected,
                    isSortedByLatency = false,
                    restoredBecauseAllFailed = true
                )
            }

            val sortedServers = arrangeServers(
                servers = currentServers,
                pinnedServerId = activeServerId,
                latencies = cleanedLatencies,
                sortByLatency = true
            )
            val nextSelectedId = currentSelectedId
                ?.takeIf { id -> sortedServers.any { it.id == id } }
                ?: sortedServers.firstOrNull()?.id
            val nextLastConnectedId = currentLastConnectedId
                ?.takeIf { id -> sortedServers.any { it.id == id } }

            return FinalizeTestAllUpdate(
                servers = sortedServers,
                latencies = cleanedLatencies,
                selectedServerId = nextSelectedId,
                lastConnectedServerId = nextLastConnectedId,
                isSortedByLatency = true,
                restoredBecauseAllFailed = false
            )
        }

        internal fun buildAvailableExclusionCountries(
            servers: List<ServerConfig>,
            hostCountryCache: Map<String, String>,
            excludedCountryCodes: Set<String>,
            language: AppLanguage
        ): List<Pair<String, String>> {
            val codes = LinkedHashSet<String>()
            servers.forEach { server ->
                codes.add(CountryResolver.resolveServerCountryCode(server, hostCountryCache))
            }
            excludedCountryCodes.forEach { raw ->
                val clean = raw.trim().uppercase(Locale.ROOT)
                if (clean.length == 2) codes.add(clean)
            }
            return codes
                .map { code ->
                    val label = if (code == CountryResolver.UNKNOWN_COUNTRY_CODE) {
                        CountryResolver.unknownCountryName(language)
                    } else {
                        CountryResolver.countryCodeToNameOrNull(code, language) ?: code
                    }
                    code to label
                }
                .sortedWith(
                    compareBy<Pair<String, String>>(
                        { it.first == CountryResolver.UNKNOWN_COUNTRY_CODE },
                        { it.second.lowercase(Locale.ROOT) }
                    )
                )
        }
    }

    init {
        AppLogStore.init(application)
        _uiState.update {
            it.copy(
                isPinStateResolved = false,
                isUserAgreementResolved = false
            )
        }
        observeVpnState()
        observeLatencySnapshots()
        observeRoutingPrefs()
        observeUpdatePrefs()
        observeConcurrentTests()
        observeAutoSwitchAndExclusions()
        observeSecurityAndAdvancedPrefs()
        observeUserAgreement()
        observeThemeMode()
        observeTransparentBackground()
        observeAppLanguage()
        observePingCheckUrl()
        observeGeoPrefs()
        observeRuRestrictionMonitor()
        loadCachedAndRefreshIfScheduled()
        checkGeoFilesUpdate()
        maybeCheckAppUpdateAfterEntry()
    }

    private fun localizedContext(language: AppLanguage = _uiState.value.appLanguage): Context {
        return SubscriptionRepository.createLocalizedContext(getApplication(), language)
    }

    private fun localizeRepositoryError(err: Throwable, lCtx: Context): String {
        val raw = err.message?.trim().orEmpty()
        if (raw.isEmpty()) return lCtx.getString(R.string.error_unknown)
        val sourceWord = lCtx.getString(R.string.label_external_source)
        val rulesWord = lCtx.getString(R.string.label_ad_rules_source)
        val sanitize: (String) -> String = { text ->
            AppLogStore.sanitizeExternalSources(
                raw = text,
                sourceReplacement = sourceWord,
                rulesReplacement = rulesWord
            )
        }
        val localized = when {
            raw == "Empty response from subscription source" ->
                lCtx.getString(R.string.error_empty_subscription_response)
            raw == "Empty response from RU AdList sources" ->
                lCtx.getString(R.string.error_empty_ru_adlist_response)
            raw == "No valid domain rules parsed from RU AdList" ->
                lCtx.getString(R.string.error_empty_ru_adlist_rules)
            raw == "Empty APK response body" ->
                lCtx.getString(R.string.error_empty_apk_response_body)
            raw == "Downloaded file is not a valid APK" ->
                lCtx.getString(R.string.error_invalid_downloaded_apk)
            raw == "download error" ->
                lCtx.getString(R.string.error_apk_download_generic)
            raw.startsWith("Invalid APK file: ") ->
                lCtx.getString(R.string.error_invalid_apk_file_details, raw.removePrefix("Invalid APK file: "))
            raw.startsWith("Blocked untrusted APK URL: ") ->
                lCtx.getString(R.string.error_blocked_untrusted_apk_url, sanitize(raw.removePrefix("Blocked untrusted APK URL: ")))
            raw.startsWith("Redirected to untrusted host: ") ->
                lCtx.getString(R.string.error_redirected_untrusted_host, sanitize(raw.removePrefix("Redirected to untrusted host: ")))
            raw.startsWith("Downloaded APK is too small (") && raw.endsWith(")") ->
                lCtx.getString(
                    R.string.error_downloaded_apk_too_small,
                    raw.removePrefix("Downloaded APK is too small (").removeSuffix(")")
                )
            raw.startsWith("Invalid release metadata from ") ->
                lCtx.getString(R.string.error_invalid_geo_metadata, sanitize(raw.removePrefix("Invalid release metadata from ")))
            raw.startsWith("Empty response body for ") ->
                lCtx.getString(R.string.error_empty_response_body, sanitize(raw.removePrefix("Empty response body for ")))
            raw.startsWith("Downloaded ") && raw.endsWith(" is empty") ->
                lCtx.getString(
                    R.string.error_downloaded_file_empty,
                    sanitize(raw.removePrefix("Downloaded ").removeSuffix(" is empty"))
                )
            raw.startsWith("Temporary file missing after download: ") ->
                lCtx.getString(
                    R.string.error_temp_file_missing,
                    sanitize(raw.removePrefix("Temporary file missing after download: "))
                )
            else -> raw
        }
        return sanitize(localized)
    }

    private fun observePingCheckUrl() {
        viewModelScope.launch {
            val legacyPrefs = getApplication<Application>()
                .getSharedPreferences("vpn_prefs", Context.MODE_PRIVATE)
            val legacyUrl = legacyPrefs.getString("ping_check_url", null)?.trim()
            if (!legacyUrl.isNullOrBlank() && ServerLatencyTester.isValidTestUrl(legacyUrl)) {
                repository.savePingCheckUrl(legacyUrl)
                legacyPrefs.edit().remove("ping_check_url").apply()
            }
            repository.pingCheckUrlFlow.collect { url ->
                _uiState.update { it.copy(pingCheckUrl = url) }
            }
        }
    }

    fun setPingCheckUrl(url: String) {
        if (!ServerLatencyTester.isValidTestUrl(url)) return
        val normalized = ServerLatencyTester.normalizeTestUrl(url)
        _uiState.update { it.copy(pingCheckUrl = normalized) }
        viewModelScope.launch {
            repository.savePingCheckUrl(normalized)
        }
    }

    private fun observeLatencySnapshots() {
        viewModelScope.launch {
            _uiState
                .map { it.latencies }
                .distinctUntilChanged()
                .collect { latencies ->
                    VpnStateHolder.updateLatenciesSnapshot(latencies)
                }
        }
    }

    private fun observeAutoSwitchAndExclusions() {
        viewModelScope.launch {
            repository.autoSwitchOnFailureFlow.collect { enabled ->
                _uiState.update { it.copy(autoSwitchOnFailure = enabled) }
            }
        }
        viewModelScope.launch {
            repository.autoBestServerEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(autoBestServerEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            repository.autoBestServerMetricFlow.collect { metric ->
                _uiState.update { it.copy(autoBestServerMetric = metric) }
            }
        }
        viewModelScope.launch {
            repository.excludedCountriesFlow.collect { excluded ->
                _uiState.update { state ->
                    applyExclusionFilterToState(state, excluded)
                }
            }
        }
    }

    private fun observeRoutingPrefs() {
        viewModelScope.launch {
            repository.vpnRoutingFlow.collect { routing ->
                _uiState.update {
                    it.copy(
                        routingMode = routing.mode,
                        allowedPackages = routing.allowedPackages
                    )
                }
            }
        }
    }

    private fun observeUpdatePrefs() {
        viewModelScope.launch {
            repository.updatePreferencesFlow.collect { prefs ->
                _uiState.update {
                    it.copy(
                        updateFrequency = prefs.frequency,
                        updateWifiOnly = prefs.wifiOnly,
                        autoTestAfterUpdate = prefs.autoTestAfterUpdate
                    )
                }
            }
        }
    }

    private fun observeConcurrentTests() {
        viewModelScope.launch {
            repository.concurrentTestsFlow.collect { count ->
                _uiState.update { it.copy(concurrentTestsCount = count) }
            }
        }
    }

    @Volatile
    private var isThemeModeLoaded: Boolean = false

    private fun observeThemeMode() {
        viewModelScope.launch {
            repository.themeModeFlow.collect { mode ->
                isThemeModeLoaded = true
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
    }

    private fun observeTransparentBackground() {
        viewModelScope.launch {
            repository.transparentBackgroundFlow.collect { enabled ->
                _uiState.update { it.copy(transparentBackground = enabled) }
            }
        }
    }

    private fun observeUserAgreement() {
        viewModelScope.launch {
            repository.userAgreementAcceptedFlow.collect { accepted ->
                _uiState.update {
                    it.copy(
                        isUserAgreementAccepted = accepted,
                        isUserAgreementResolved = true
                    )
                }
                if (accepted) {
                    maybeCheckAppUpdateAfterEntry()
                }
            }
        }
    }

    fun acceptUserAgreement() {
        _uiState.update {
            it.copy(
                isUserAgreementAccepted = true,
                isUserAgreementResolved = true
            )
        }
        viewModelScope.launch {
            repository.saveUserAgreementAccepted(true)
        }
        maybeCheckAppUpdateAfterEntry()
    }

    private fun observeSecurityAndAdvancedPrefs() {
        viewModelScope.launch {
            repository.vpnCoreModeFlow.collect { mode ->
                _uiState.update { it.copy(vpnCoreMode = mode) }
            }
        }
        viewModelScope.launch {
            repository.bypassDomainsFlow.collect { domains ->
                _uiState.update { it.copy(bypassDomains = domains) }
            }
        }
        viewModelScope.launch {
            repository.killSwitchEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(killSwitchEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            repository.fakeGpsEnabledFlow.collect { enabled ->
                val granted = com.example.vpn.FakeGpsController.isMockLocationAppSelected(getApplication())
                _uiState.update {
                    it.copy(
                        fakeGpsEnabled = enabled,
                        isMockLocationGranted = granted
                    )
                }
            }
        }
        viewModelScope.launch {
            VpnStateHolder.fakeGpsStatus.collect { status ->
                val granted = com.example.vpn.FakeGpsController.isMockLocationAppSelected(getApplication())
                _uiState.update {
                    it.copy(
                        fakeGpsStatus = status,
                        isMockLocationGranted = granted && status !is com.example.vpn.FakeGpsStatus.PermissionRequired
                    )
                }
            }
        }
        viewModelScope.launch {
            repository.removeDeadConnectedFlow.collect { enabled ->
                _uiState.update { it.copy(removeDeadConnectedConfig = enabled) }
            }
        }
        viewModelScope.launch {
            var resolvedOnce = false
            repository.pinHashFlow.collect { hash ->
                currentPinHash = hash
                val configured = PinSecurityManager.isPinConfigured(hash)
                _uiState.update { state ->
                    val nextUnlocked = when {
                        !configured -> true
                        !resolvedOnce -> false
                        else -> state.isAppUnlocked
                    }
                    resolvedOnce = true
                    state.copy(
                        isPinEnabled = configured,
                        isBiometricAvailable = BiometricAuthHelper.canAuthenticateWithBiometric(getApplication()),
                        isAppUnlocked = nextUnlocked,
                        isPinStateResolved = true
                    )
                }
                maybeCheckAppUpdateAfterEntry()
            }
        }
        viewModelScope.launch {
            repository.biometricUnlockEnabledFlow.collect { enabled ->
                _uiState.update { state ->
                    state.copy(
                        isBiometricEnabled = enabled,
                        isBiometricAvailable = BiometricAuthHelper.canAuthenticateWithBiometric(getApplication())
                    )
                }
            }
        }
    }

    private fun observeRuRestrictionMonitor() {
        viewModelScope.launch {
            repository.ruRestrictionMonitorEnabledFlow.collect { enabled ->
                _uiState.update { state ->
                    if (!enabled) {
                        state.copy(
                            ruRestrictionState = RuRestrictionState(enabled = false)
                        )
                    } else {
                        val current = state.ruRestrictionState
                        state.copy(
                            ruRestrictionState = current.copy(
                                enabled = true,
                                status = if (current.status == RuRestrictionStatus.IDLE) {
                                    RuRestrictionStatus.CHECKING
                                } else {
                                    current.status
                                }
                            )
                        )
                    }
                }
                if (enabled && isForegroundForRuMonitor) {
                    ensureRuRestrictionLoopRunning()
                } else if (!enabled) {
                    ruRestrictionJob?.cancel()
                    ruRestrictionJob = null
                    ruRestrictionSingleCheckJob?.cancel()
                    ruRestrictionSingleCheckJob = null
                }
            }
        }
    }

    fun setRuRestrictionMonitorEnabled(enabled: Boolean) {
        if (!enabled) {
            ruRestrictionJob?.cancel()
            ruRestrictionJob = null
            ruRestrictionSingleCheckJob?.cancel()
            ruRestrictionSingleCheckJob = null
            _uiState.update {
                it.copy(ruRestrictionState = RuRestrictionState(enabled = false))
            }
        } else {
            _uiState.update { state ->
                state.copy(
                    ruRestrictionState = state.ruRestrictionState.copy(
                        enabled = true,
                        isChecking = true,
                        status = if (state.ruRestrictionState.sites.isEmpty()) {
                            RuRestrictionStatus.CHECKING
                        } else {
                            state.ruRestrictionState.status
                        }
                    )
                )
            }
            if (isForegroundForRuMonitor) {
                ensureRuRestrictionLoopRunning()
            } else {
                checkRuRestrictionsNow()
            }
        }
        viewModelScope.launch {
            repository.saveRuRestrictionMonitorEnabled(enabled)
        }
    }

    fun startRuRestrictionMonitoring() {
        isForegroundForRuMonitor = true
        if (_uiState.value.ruRestrictionState.enabled) {
            ensureRuRestrictionLoopRunning()
        }
    }

    fun stopRuRestrictionMonitoring() {
        isForegroundForRuMonitor = false
        ruRestrictionJob?.cancel()
        ruRestrictionJob = null
        ruRestrictionSingleCheckJob?.cancel()
        ruRestrictionSingleCheckJob = null
    }

    fun checkRuRestrictionsNow() {
        if (!_uiState.value.ruRestrictionState.enabled) return
        ruRestrictionSingleCheckJob?.cancel()
        ruRestrictionSingleCheckJob = viewModelScope.launch {
            executeSingleRuRestrictionCheck()
        }
    }

    private fun ensureRuRestrictionLoopRunning() {
        if (ruRestrictionJob?.isActive == true) return
        ruRestrictionJob = viewModelScope.launch {
            while (isActive && _uiState.value.ruRestrictionState.enabled) {
                executeSingleRuRestrictionCheck()
                delay(RuRestrictionChecker.CHECK_INTERVAL_MS)
            }
        }
    }

    private suspend fun executeSingleRuRestrictionCheck() {
        if (!_uiState.value.ruRestrictionState.enabled) return
        _uiState.update { state ->
            val current = state.ruRestrictionState
            state.copy(
                ruRestrictionState = current.copy(
                    isChecking = true,
                    status = if (current.sites.isEmpty()) RuRestrictionStatus.CHECKING else current.status
                )
            )
        }
        val (status, sites) = ruRestrictionChecker.checkNow()
        if (!_uiState.value.ruRestrictionState.enabled) return
        _uiState.update { state ->
            state.copy(
                ruRestrictionState = RuRestrictionState(
                    enabled = true,
                    isChecking = false,
                    status = status,
                    sites = sites,
                    lastCheckedMs = System.currentTimeMillis()
                )
            )
        }
    }



    private fun observeAppLanguage() {
        viewModelScope.launch {
            repository.appLanguageFlow.distinctUntilChanged().collect { language ->
                _uiState.update { state ->
                    val retranslatedAll = if (allLoadedServers.isEmpty()) {
                        allLoadedServers
                    } else {
                        CountryResolver.applyCachedCountries(
                            servers = allLoadedServers,
                            hostCountryCache = hostCountryCache,
                            language = language
                        )
                    }
                    allLoadedServers = retranslatedAll

                    val retranslatedVisible = if (state.servers.isNotEmpty()) {
                        CountryResolver.filterOutExcludedCountries(
                            servers = CountryResolver.applyCachedCountries(
                                servers = state.servers,
                                hostCountryCache = hostCountryCache,
                                language = language
                            ),
                            hostCountryCache = hostCountryCache,
                            excludedCountryCodes = state.excludedCountryCodes
                        )
                    } else {
                        CountryResolver.filterOutExcludedCountries(
                            servers = retranslatedAll,
                            hostCountryCache = hostCountryCache,
                            excludedCountryCodes = state.excludedCountryCodes
                        )
                    }
                    val updatedConn = when (val cs = state.connectionState) {
                        is VpnConnectionState.Connected -> {
                            val localizedSrv = CountryResolver.applyCachedCountries(
                                listOf(cs.server),
                                hostCountryCache,
                                language
                            ).first()
                            cs.copy(server = localizedSrv)
                        }
                        is VpnConnectionState.Connecting -> {
                            val localizedSrv = CountryResolver.applyCachedCountries(
                                listOf(cs.server),
                                hostCountryCache,
                                language
                            ).first()
                            cs.copy(server = localizedSrv)
                        }
                        else -> cs
                    }
                    val nextCountryFilter = state.countryFilter?.let { prevFilter ->
                        if (retranslatedVisible.any { it.name == prevFilter }) {
                            prevFilter
                        } else {
                            val oldServer = state.servers.firstOrNull { it.name == prevFilter }
                            oldServer?.let { old ->
                                retranslatedVisible.firstOrNull { it.id == old.id }?.name
                            }
                        }
                    }
                    val languageChanged = state.appLanguage != language
                    sanitizeFilters(
                        state.copy(
                            appLanguage = language,
                            servers = retranslatedVisible,
                            connectionState = updatedConn,
                            countryFilter = nextCountryFilter,
                            actionMessage = if (languageChanged) null else state.actionMessage,
                            fetchError = if (languageChanged) null else state.fetchError,
                            geoStatusMessage = if (languageChanged) null else state.geoStatusMessage,
                            killSwitchConflictMessage = if (languageChanged) null else state.killSwitchConflictMessage,
                            availableExclusionCountries = buildAvailableExclusionCountries(
                                servers = retranslatedAll.ifEmpty { retranslatedVisible },
                                hostCountryCache = hostCountryCache,
                                excludedCountryCodes = state.excludedCountryCodes,
                                language = language
                            )
                        )
                    )
                }
            }
        }
    }

    private fun observeVpnState() {
        viewModelScope.launch {
            VpnStateHolder.connectionState.collect { vpnState ->
                val currentConn = _uiState.value.connectionState
                if (currentConn is VpnConnectionState.Connected &&
                    vpnState is VpnConnectionState.Connected &&
                    currentConn.server.id == vpnState.server.id &&
                    currentConn.connectedSinceMs == vpnState.connectedSinceMs
                ) {
                    return@collect
                }

                if (vpnState is VpnConnectionState.Connected) {
                    val connectedServer = CountryResolver.applyCachedCountries(
                        listOf(vpnState.server),
                        hostCountryCache,
                        _uiState.value.appLanguage
                    ).firstOrNull() ?: vpnState.server
                    lastConnectedRawUri = connectedServer.rawUri
                    viewModelScope.launch {
                        repository.saveLastConnectedServer(connectedServer)
                    }
                    val arranged = withContext(Dispatchers.Default) {
                        val state = _uiState.value
                        if (allLoadedServers.isNotEmpty() && allLoadedServers.none { it.id == connectedServer.id }) {
                            allLoadedServers = listOf(connectedServer) + allLoadedServers
                        }
                        val baseList = state.servers.ifEmpty { allLoadedServers }
                        val withConnected = if (baseList.any { it.id == connectedServer.id }) {
                            baseList
                        } else {
                            listOf(connectedServer) + baseList
                        }
                        val visibleBase = CountryResolver.filterOutExcludedCountries(
                            servers = withConnected,
                            hostCountryCache = hostCountryCache,
                            excludedCountryCodes = state.excludedCountryCodes
                        )
                        if (visibleBase.firstOrNull()?.id == connectedServer.id) {
                            visibleBase
                        } else {
                            val pinnedId = connectedServer.id.takeIf { id -> visibleBase.any { it.id == id } }
                            arrangeServers(
                                servers = visibleBase,
                                pinnedServerId = pinnedId,
                                latencies = state.latencies,
                                sortByLatency = state.isSortedByLatency
                            )
                        }
                    }
                    _uiState.update { state ->
                        val nextSel = connectedServer.id.takeIf { id -> arranged.any { it.id == id } }
                            ?: state.selectedServerId?.takeIf { id -> arranged.any { it.id == id } }
                            ?: arranged.firstOrNull()?.id
                        sanitizeFilters(
                            state.copy(
                                connectionState = vpnState.copy(server = connectedServer),
                                servers = arranged,
                                selectedServerId = nextSel,
                                lastConnectedServerId = connectedServer.id,
                                availableExclusionCountries = buildAvailableExclusionCountries(
                                    servers = allLoadedServers.ifEmpty { arranged },
                                    hostCountryCache = hostCountryCache,
                                    excludedCountryCodes = state.excludedCountryCodes,
                                    language = state.appLanguage
                                )
                            )
                        )
                    }
                    val activeSocks = VpnStateHolder.activeSocksPort.value
                    exitCountryJob?.cancel()
                    if (activeSocks > 0) {
                        val targetSessionMs = vpnState.connectedSinceMs
                        val targetServer = connectedServer
                        exitCountryJob = viewModelScope.launch {
                            val exitCode = countryResolver.resolveExitCountryThroughSocks5(
                                socksPort = activeSocks,
                                latencyTester = latencyTester
                            )
                            val curConn = VpnStateHolder.connectionState.value
                            if (exitCode != null &&
                                curConn is VpnConnectionState.Connected &&
                                curConn.server.id == targetServer.id &&
                                curConn.connectedSinceMs == targetSessionMs
                            ) {
                                applyVerifiedExitCountry(targetServer, exitCode)
                            }
                        }
                    }
                } else {
                    exitCountryJob?.cancel()
                    exitCountryJob = null
                    _uiState.update { it.copy(connectionState = vpnState) }
                }
            }
        }
        viewModelScope.launch {
            VpnStateHolder.connectedPing.collect { pingUpdate ->
                if (pingUpdate != null) {
                    var changed = false
                    _uiState.update { state ->
                        val prev = state.latencies[pingUpdate.serverId]
                        val incoming = if (pingUpdate.result is LatencyResult.Success && pingUpdate.result.speedMbps == null) {
                            val prevSpeed = (prev as? LatencyResult.Success)?.speedMbps
                            if (prevSpeed != null && prevSpeed.isFinite() && prevSpeed > 0.0) {
                                pingUpdate.result.copy(speedMbps = prevSpeed)
                            } else {
                                pingUpdate.result
                            }
                        } else {
                            pingUpdate.result
                        }
                        if (prev == incoming) {
                            state
                        } else {
                            changed = true
                            state.copy(latencies = state.latencies + (pingUpdate.serverId to incoming))
                        }
                    }
                    if (changed && pingUpdate.result is LatencyResult.Success) {
                        persistLatencies(_uiState.value.latencies)
                    }
                }
            }
        }
        viewModelScope.launch {
            VpnStateHolder.deadConnectedServerEvents.collect { deadServers ->
                if (deadServers.isEmpty()) return@collect
                for (deadServer in deadServers) {
                    val lCtx = localizedContext()
                    if (allLoadedServers.isNotEmpty()) {
                        allLoadedServers = allLoadedServers.filterNot { it.id == deadServer.id }
                    }
                    _uiState.update { state ->
                        val remainingServers = state.servers.filterNot { it.id == deadServer.id }
                        val remainingLatencies = state.latencies - deadServer.id
                        val nextLastConnected = state.lastConnectedServerId
                            ?.takeIf { it != deadServer.id && remainingServers.any { s -> s.id == it } }
                        val nextSelected = state.selectedServerId
                            ?.takeIf { it != deadServer.id && remainingServers.any { s -> s.id == it } }
                            ?: nextLastConnected
                            ?: remainingServers.firstOrNull()?.id
                        sanitizeFilters(
                            state.copy(
                                servers = remainingServers,
                                latencies = remainingLatencies,
                                selectedServerId = nextSelected,
                                lastConnectedServerId = nextLastConnected,
                                availableExclusionCountries = buildAvailableExclusionCountries(
                                    servers = allLoadedServers.ifEmpty { remainingServers },
                                    hostCountryCache = hostCountryCache,
                                    excludedCountryCodes = state.excludedCountryCodes,
                                    language = state.appLanguage
                                ),
                                actionMessage = lCtx.getString(
                                    R.string.msg_connected_dead_removed,
                                    deadServer.name
                                ),
                                isActionSuccess = false
                            )
                        )
                    }
                    runCatching { repository.removeServerFromCache(deadServer) }
                    val nextSel = _uiState.value.selectedServerId
                    if (nextSel != null) {
                        runCatching { repository.saveSelectedServerId(nextSel) }
                    }
                    VpnStateHolder.consumeDeadConnectedServer(deadServer.id)
                }
            }
        }
    }

    private fun persistLatencies(latencies: Map<String, LatencyResult>) {
        val snapshot = latencies.toMap()
        viewModelScope.launch {
            runCatching { repository.saveLatencyCache(snapshot) }
        }
    }

    private fun loadCachedAndRefreshIfScheduled() {
        viewModelScope.launch {
            val startGen = refreshGeneration
            val cached = repository.cachedSubscriptionFlow.first()
            val updatePrefs = repository.updatePreferencesFlow.first()
            val language = repository.appLanguageFlow.first()
            val excludedCountries = repository.excludedCountriesFlow.first()
            if (refreshGeneration != startGen) {
                initialCacheLoaded = true
                return@launch
            }
            hostCountryCache = hostCountryCache + cached.countryCache
            countryCacheNeedsRevalidation =
                cached.countryCacheVersion < SubscriptionRepository.COUNTRY_CACHE_VERSION
            lastConnectedRawUri = cached.lastConnectedRawUri
            val savedLastId = cached.lastConnectedServerId

            val restoredFromCache = cached.latencyCache.mapValues { (id, ms) ->
                LatencyResult.Success(ms, speedMbps = cached.speedCache[id])
            }

            if (cached.rawText.isNotBlank()) {
                val (parsed, allArranged, visibleArranged, resolvedLastId, initialSelected) =
                    withContext(Dispatchers.Default) {
                        val parsedSub = ShareLinkParser.parseSubscriptionText(cached.rawText)
                        val namedServers = CountryResolver.applyCachedCountries(
                            servers = parsedSub.servers,
                            hostCountryCache = hostCountryCache,
                            language = language
                        )
                        val validIds = namedServers.map { it.id }.toSet()
                        val mergedLatencies = restoredFromCache.filterKeys { it in validIds } +
                            _uiState.value.latencies.filterKeys { it in validIds }
                        val hasRestoredPings = mergedLatencies.values.any { it is LatencyResult.Success }
                        val matchedLast = resolveMatchingServerId(
                            servers = namedServers,
                            preferredId = savedLastId,
                            preferredUri = cached.lastConnectedRawUri
                        )
                        val activeConnId = activeConnectionServer()?.id
                        val allPinnedId = activeConnId ?: matchedLast
                        val sortedAll = arrangeServers(
                            servers = namedServers,
                            pinnedServerId = allPinnedId,
                            latencies = mergedLatencies,
                            sortByLatency = hasRestoredPings
                        )
                        val visibleFiltered = CountryResolver.filterOutExcludedCountries(
                            servers = sortedAll,
                            hostCountryCache = hostCountryCache,
                            excludedCountryCodes = excludedCountries
                        )
                        val visiblePinnedId = (activeConnId ?: matchedLast)
                            ?.takeIf { id -> visibleFiltered.any { it.id == id } }
                        val sortedVisible = arrangeServers(
                            servers = visibleFiltered,
                            pinnedServerId = visiblePinnedId,
                            latencies = mergedLatencies,
                            sortByLatency = hasRestoredPings
                        )
                        val initSel = visiblePinnedId
                            ?: cached.selectedServerId?.takeIf { id -> sortedVisible.any { it.id == id } }
                            ?: sortedVisible.firstOrNull()?.id
                        Tuple5(parsedSub, sortedAll, sortedVisible, matchedLast, initSel)
                    }

                if (refreshGeneration != startGen) {
                    initialCacheLoaded = true
                    return@launch
                }
                allLoadedServers = allArranged
                val validIds = allArranged.map { it.id }.toSet()
                val restoredLatencies = restoredFromCache.filterKeys { it in validIds }
                val normalizedCachedRepoUpdate = cached.repoUpdatedAtText?.let {
                    ShareLinkParser.extractDateTimeOnly(it)
                }
                _uiState.update {
                    val activeExcluded = it.excludedCountryCodes.ifEmpty { excludedCountries }
                    val finalVisible = if (activeExcluded == excludedCountries) {
                        visibleArranged
                    } else {
                        CountryResolver.filterOutExcludedCountries(
                            servers = allArranged,
                            hostCountryCache = hostCountryCache,
                            excludedCountryCodes = activeExcluded
                        )
                    }
                    val finalSelected = initialSelected?.takeIf { id -> finalVisible.any { s -> s.id == id } }
                        ?: finalVisible.firstOrNull()?.id
                    val finalLatencies = restoredLatencies + it.latencies
                    val hasRestoredPings = finalLatencies.values.any { r -> r is LatencyResult.Success }
                    sanitizeFilters(
                        it.copy(
                            appLanguage = language,
                            servers = finalVisible,
                            latencies = finalLatencies,
                            isSortedByLatency = hasRestoredPings,
                            parseErrors = parsed.errors,
                            ignoredCommentCount = parsed.ignoredCommentCount,
                            repoUpdatedAtText = parsed.repoUpdatedAtText ?: normalizedCachedRepoUpdate,
                            headerComments = parsed.headerComments,
                            selectedServerId = finalSelected,
                            lastConnectedServerId = resolvedLastId ?: savedLastId,
                            lastUpdatedMs = cached.lastUpdatedMs,
                            updateFrequency = updatePrefs.frequency,
                            updateWifiOnly = updatePrefs.wifiOnly,
                            autoTestAfterUpdate = updatePrefs.autoTestAfterUpdate,
                            excludedCountryCodes = activeExcluded,
                            availableExclusionCountries = buildAvailableExclusionCountries(
                                servers = allArranged,
                                hostCountryCache = hostCountryCache,
                                excludedCountryCodes = activeExcluded,
                                language = language
                            )
                        )
                    )
                }
            } else {
                val normalizedCachedRepoUpdate = cached.repoUpdatedAtText?.let {
                    ShareLinkParser.extractDateTimeOnly(it)
                }
                _uiState.update {
                    it.copy(
                        appLanguage = language,
                        lastConnectedServerId = savedLastId,
                        repoUpdatedAtText = normalizedCachedRepoUpdate,
                        updateFrequency = updatePrefs.frequency,
                        updateWifiOnly = updatePrefs.wifiOnly,
                        autoTestAfterUpdate = updatePrefs.autoTestAfterUpdate
                    )
                }
            }

            initialCacheLoaded = true

            if (shouldAutoUpdate(
                    prefs = updatePrefs,
                    lastUpdatedMs = cached.lastUpdatedMs,
                    isWifiConnected = repository.isWifiConnected(),
                    repoUpdatedAtText = cached.repoUpdatedAtText
                )
            ) {
                refreshServers(autoCheckPriority = false)
            }
        }
    }

    private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
    private data class Tuple5<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)

    fun onAppForegrounded() {
        _uiState.update { state ->
            state.copy(
                isBiometricAvailable = BiometricAuthHelper.canAuthenticateWithBiometric(getApplication())
            )
        }
        maybeCheckAppUpdateAfterEntry()
        if (!initialCacheLoaded) return
        val state = _uiState.value
        if (state.connectionState is VpnConnectionState.Connected ||
            state.connectionState is VpnConnectionState.Connecting
        ) {
            return
        }
        val prefs = SubscriptionUpdatePreferences(
            frequency = state.updateFrequency,
            wifiOnly = state.updateWifiOnly,
            autoTestAfterUpdate = state.autoTestAfterUpdate
        )
        if (!shouldAutoUpdate(
                prefs = prefs,
                lastUpdatedMs = state.lastUpdatedMs,
                isWifiConnected = repository.isWifiConnected(),
                repoUpdatedAtText = state.repoUpdatedAtText
            )
        ) {
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastRefreshStartedMs < FOREGROUND_REFRESH_COOLDOWN_MS) return
        refreshServers(autoCheckPriority = false)
    }

    fun startAutoRefreshLoop() {
        if (autoRefreshJob?.isActive == true) return
        autoRefreshJob = viewModelScope.launch {
            while (isActive) {
                val state = _uiState.value
                if (state.updateFrequency != AutoUpdateFrequency.AUTO_HOURLY) {
                    delay(AUTO_REFRESH_CHECK_INTERVAL_MIN_MS)
                    continue
                }
                val now = System.currentTimeMillis()
                val refMs = effectiveLastUpdateMs(
                    lastUpdatedMs = state.lastUpdatedMs,
                    repoUpdatedAtText = state.repoUpdatedAtText,
                    nowMs = now
                )
                val waitMs = if (refMs <= 0L) {
                    AutoUpdateFrequency.AUTO_HOURLY.intervalMs
                } else {
                    (refMs + AutoUpdateFrequency.AUTO_HOURLY.intervalMs - now)
                }
                if (waitMs > 0L) {
                    delay(waitMs.coerceIn(AUTO_REFRESH_CHECK_INTERVAL_MIN_MS, AutoUpdateFrequency.AUTO_HOURLY.intervalMs))
                    continue
                }
                val fresh = _uiState.value
                val prefs = SubscriptionUpdatePreferences(
                    frequency = fresh.updateFrequency,
                    wifiOnly = fresh.updateWifiOnly,
                    autoTestAfterUpdate = fresh.autoTestAfterUpdate
                )
                val canRefresh = initialCacheLoaded &&
                    !fresh.isLoading &&
                    !fresh.isResolvingCountries &&
                    !fresh.isTestingAll &&
                    fresh.connectionState !is VpnConnectionState.Connected &&
                    fresh.connectionState !is VpnConnectionState.Connecting &&
                    shouldAutoUpdate(
                        prefs = prefs,
                        lastUpdatedMs = fresh.lastUpdatedMs,
                        isWifiConnected = repository.isWifiConnected(),
                        nowMs = System.currentTimeMillis(),
                        repoUpdatedAtText = fresh.repoUpdatedAtText
                    ) &&
                    (System.currentTimeMillis() - lastRefreshStartedMs >= FOREGROUND_REFRESH_COOLDOWN_MS)
                if (canRefresh) {
                    refreshServers(autoCheckPriority = false)
                    delay(AutoUpdateFrequency.AUTO_HOURLY.intervalMs)
                } else {
                    delay(AUTO_REFRESH_CHECK_INTERVAL_MIN_MS)
                }
            }
        }
    }

    fun stopAutoRefreshLoop() {
        autoRefreshJob?.cancel()
        autoRefreshJob = null
    }

    fun startPresenceTracking() {
        if (!onlinePresenceRepository.isConfigured) return
        if (presenceJob?.isActive == true) return
        presenceJob = viewModelScope.launch {
            var consecutiveFailures = 0
            while (isActive) {
                val count = onlinePresenceRepository.sendHeartbeat()
                if (count != null) {
                    consecutiveFailures = 0
                    _uiState.update { it.copy(onlineUsersCount = count, isPresenceConfigured = true) }
                    delay(OnlinePresenceRepository.HEARTBEAT_INTERVAL_MS)
                } else {
                    consecutiveFailures++
                    if (consecutiveFailures >= OnlinePresenceRepository.MAX_CONSECUTIVE_FAILURES) {
                        _uiState.update { it.copy(onlineUsersCount = null) }
                    }
                    delay(OnlinePresenceRepository.RETRY_INTERVAL_MS)
                }
            }
        }
    }

    fun stopPresenceTracking(sendLeave: Boolean = true) {
        val wasActive = presenceJob != null
        presenceJob?.cancel()
        presenceJob = null
        if (sendLeave && wasActive && onlinePresenceRepository.isConfigured) {
            CoroutineScope(Dispatchers.IO).launch {
                onlinePresenceRepository.sendLeave()
            }
        }
    }

    fun startSpeedTest() {
        stopSpeedTest(resetState = false)
        val socksPort = VpnStateHolder.activeSocksPort.value
        val connectedAtStart = activeConnectionServer()
        AppLogStore.info("SPEEDTEST", "Speed test started")
        val lCtx = localizedContext()
        val noTunnelMsg = lCtx.getString(R.string.speed_test_error_no_tunnel)
        val networkErrMsg = lCtx.getString(R.string.speed_test_error_network)
        var appliedExitCode: String? = null
        speedTestJob = viewModelScope.launch {
            speedTestRunner.runSpeedTest(
                socksPort = socksPort,
                noTunnelError = noTunnelMsg,
                networkError = networkErrMsg,
                onStateUpdate = { next ->
                    _speedTestState.value = next
                    if (next.phase == com.example.model.SpeedTestPhase.COMPLETED) {
                        AppLogStore.info(
                            "SPEEDTEST",
                            "Completed: down=${String.format(Locale.US, "%.2f", next.downloadMbps)} Mbps, up=${String.format(Locale.US, "%.2f", next.uploadMbps)} Mbps, ping=${next.pingMs ?: -1} ms"
                        )
                    } else if (next.phase == com.example.model.SpeedTestPhase.ERROR && !next.errorMessage.isNullOrBlank()) {
                        AppLogStore.error("SPEEDTEST", next.errorMessage)
                    }
                    val exitCode = next.exitCountryCode
                    val target = connectedAtStart
                    if (!exitCode.isNullOrBlank() && target != null && exitCode != appliedExitCode) {
                        appliedExitCode = exitCode
                        applyVerifiedExitCountry(target, exitCode)
                    }
                }
            )
        }
    }

    internal fun applyVerifiedExitCountry(server: ServerConfig, rawCountryCode: String) {
        val code = CountryResolver.normalizeIsoCode(rawCountryCode) ?: return
        val exitKey = CountryResolver.exitCountryCacheKey(server.id)
        val language = _uiState.value.appLanguage
        val localizedName = CountryResolver.countryCodeToNameOrNull(code, language) ?: return

        val cacheChanged = hostCountryCache[exitKey] != code
        val activeConn = _uiState.value.connectionState
        val nameNeedsUpdate = (activeConn is VpnConnectionState.Connected &&
            activeConn.server.id == server.id &&
            activeConn.server.name != localizedName) ||
            _uiState.value.servers.any { it.id == server.id && it.name != localizedName }

        if (!cacheChanged && !nameNeedsUpdate) return

        val updatedCache = hostCountryCache + (exitKey to code)
        hostCountryCache = updatedCache

        if (allLoadedServers.isNotEmpty()) {
            allLoadedServers = allLoadedServers.map { item ->
                if (item.id == server.id) item.copy(name = localizedName) else item
            }
        }

        val updatedServer = server.copy(name = localizedName)
        AppLogStore.info("COUNTRY", "Exit country verified for ${server.host}: $code ($localizedName)")
        VpnStateHolder.updateConnectedServerName(server.id, localizedName)

        _uiState.update { state ->
            val updatedServers = state.servers.map { item ->
                if (item.id == server.id) item.copy(name = localizedName) else item
            }
            val updatedConn = when (val cs = state.connectionState) {
                is VpnConnectionState.Connected ->
                    if (cs.server.id == server.id) cs.copy(server = cs.server.copy(name = localizedName)) else cs
                is VpnConnectionState.Connecting ->
                    if (cs.server.id == server.id) cs.copy(server = cs.server.copy(name = localizedName)) else cs
                else -> cs
            }
            sanitizeFilters(
                state.copy(
                    connectionState = updatedConn,
                    servers = updatedServers,
                    availableExclusionCountries = buildAvailableExclusionCountries(
                        servers = allLoadedServers.ifEmpty { updatedServers },
                        hostCountryCache = updatedCache,
                        excludedCountryCodes = state.excludedCountryCodes,
                        language = state.appLanguage
                    )
                )
            )
        }

        viewModelScope.launch {
            if (cacheChanged) {
                runCatching { repository.saveCountryCache(updatedCache) }
            }
            if (activeConnectionServer()?.id == server.id) {
                runCatching { repository.saveLastConnectedServer(updatedServer) }
            }
        }
    }

    fun stopSpeedTest(resetState: Boolean = true) {
        speedTestJob?.cancel()
        speedTestJob = null
        if (resetState) {
            _speedTestState.value = SpeedTestState()
        } else if (_speedTestState.value.isRunning) {
            _speedTestState.value = SpeedTestState()
        }
    }

    override fun onCleared() {
        exitCountryJob?.cancel()
        appUpdateCheckJob?.cancel()
        appUpdateDownloadJob?.cancel()
        refreshJob?.cancel()
        stopSpeedTest()
        stopAutoRefreshLoop()
        stopPresenceTracking(sendLeave = true)
        stopRuRestrictionMonitoring()
        super.onCleared()
    }

    fun cancelRefresh() {
        val state = _uiState.value
        if (!state.isLoading && !state.isResolvingCountries) return
        refreshCancelledByUser = true
        AppLogStore.info("SUB", "Subscription loading cancelled by user")
        refreshJob?.cancel()
    }

    fun refreshServers(autoCheckPriority: Boolean = false) {
        if (_uiState.value.isLoading || _uiState.value.isResolvingCountries) return
        refreshGeneration++
        refreshCancelledByUser = false
        cancelAllTests()
        lastRefreshStartedMs = System.currentTimeMillis()
        AppLogStore.info("SUB", "Refreshing subscription...")
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isResolvingCountries = false,
                    countryResolutionProgress = 0,
                    countryResolutionTotal = 0,
                    refreshWorkingCount = 0,
                    refreshBrokenCount = 0,
                    fetchError = null
                )
            }
            var parsedForCancellation: com.example.model.SubscriptionParseResult? = null
            var latestStreamedServers: List<ServerConfig> = emptyList()
            var latestStreamedCache: Map<String, String> = hostCountryCache
            var latestStreamedLatencies: Map<String, LatencyResult>? = null

            try {
                val maxRetries = SubscriptionRepository.MAX_EMPTY_SUB_RETRIES
                var lastParsed: com.example.model.SubscriptionParseResult? = null
                var failedError: Throwable? = null
                for (attempt in 0..maxRetries) {
                    val result = repository.fetchAndParseSubscription()
                    if (result.isFailure) {
                        failedError = result.exceptionOrNull()
                        break
                    }
                    val parsed = result.getOrThrow()
                    lastParsed = parsed
                    AppLogStore.info("SUB", "Loaded ${parsed.servers.size} configs (errors=${parsed.errors.size})")
                    if (parsed.servers.isNotEmpty()) {
                        failedError = null
                        break
                    }
                    if (attempt < maxRetries) {
                        val delayMs = SubscriptionRepository.emptySubBackoffDelayMs(attempt)
                        val lCtx = localizedContext()
                        AppLogStore.warn(
                            "SUB",
                            "Loaded 0 configs (attempt ${attempt + 1}/$maxRetries), backoff retry in ${delayMs}ms"
                        )
                        _uiState.update {
                            it.copy(
                                actionMessage = lCtx.getString(
                                    R.string.sub_empty_retry_message,
                                    (delayMs / 1000L).coerceAtLeast(1L),
                                    attempt + 1,
                                    maxRetries
                                ),
                                isActionSuccess = false
                            )
                        }
                        delay(delayMs)
                    }
                }

                if (failedError != null) {
                    val lCtx = localizedContext()
                    val errMsg = localizeRepositoryError(failedError, lCtx)
                    AppLogStore.error("SUB", "Refresh failed: $errMsg")
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isResolvingCountries = false,
                            countryResolutionProgress = 0,
                            countryResolutionTotal = 0,
                            refreshWorkingCount = 0,
                            refreshBrokenCount = 0,
                            fetchError = lCtx.getString(
                                R.string.error_fetch_failed,
                                errMsg
                            )
                        )
                    }
                    if (autoCheckPriority && _uiState.value.servers.isNotEmpty()) {
                        checkPriorityServerOnEntry()
                    }
                } else if (lastParsed != null) {
                    if (lastParsed.errors.isNotEmpty()) {
                        AppLogStore.warn("SUB", "Пропущено некорректных конфигов: ${lastParsed.errors.size}")
                        lastParsed.errors.take(10).forEach { err ->
                            AppLogStore.warn("SUB", "Строка ${err.lineNumber}: ${err.reason}")
                        }
                    }
                    parsedForCancellation = lastParsed
                    applyLoadedSubscriptionResult(
                        parsed = lastParsed,
                        autoCheckPriority = autoCheckPriority,
                        preserveUpdatedAt = false,
                        successBanner = null,
                        onStreamUpdate = { streamedServers, streamedCache, streamedLatencies ->
                            latestStreamedServers = streamedServers
                            latestStreamedCache = streamedCache
                            latestStreamedLatencies = streamedLatencies
                        }
                    )
                }
            } catch (ce: CancellationException) {
                if (!refreshCancelledByUser) throw ce
                withContext(NonCancellable) {
                    handleUserCancelledRefresh(
                        parsed = parsedForCancellation,
                        streamedServers = latestStreamedServers,
                        streamedCache = latestStreamedCache,
                        streamedLatencies = latestStreamedLatencies
                    )
                }
            }
        }
    }

    private suspend fun handleUserCancelledRefresh(
        parsed: com.example.model.SubscriptionParseResult?,
        streamedServers: List<ServerConfig>,
        streamedCache: Map<String, String>,
        streamedLatencies: Map<String, LatencyResult>?
    ) {
        if (parsed == null) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isResolvingCountries = false,
                    countryResolutionProgress = 0,
                    countryResolutionTotal = 0,
                    refreshWorkingCount = 0,
                    refreshBrokenCount = 0
                )
            }
            return
        }
        hostCountryCache = streamedCache
        countryCacheNeedsRevalidation = false
        repository.saveCountryCache(streamedCache)
        repository.saveCachedServers(streamedServers, parsed.repoUpdatedAtText)
        commitResolvedServersState(
            resolvedServers = streamedServers,
            resolvedCache = streamedCache,
            resolvedLatencies = streamedLatencies,
            parsed = parsed,
            autoCheckPriority = false,
            preserveUpdatedAt = false,
            successBanner = null,
            isSuccessBannerPositive = true,
            triggerPostLoadChecks = false
        )
    }

    private suspend fun applyLoadedSubscriptionResult(
        parsed: com.example.model.SubscriptionParseResult,
        autoCheckPriority: Boolean,
        preserveUpdatedAt: Boolean,
        successBanner: String?,
        onStreamUpdate: (List<ServerConfig>, Map<String, String>, Map<String, LatencyResult>?) -> Unit = { _, _, _ -> }
    ) {
        val totalConfigs = parsed.servers.size
        _uiState.update {
            it.copy(
                isLoading = false,
                isResolvingCountries = true,
                countryResolutionProgress = 0,
                countryResolutionTotal = totalConfigs,
                refreshWorkingCount = 0,
                refreshBrokenCount = 0
            )
        }

        val currentLang = _uiState.value.appLanguage
        val activeServer = activeConnectionServer()
        val shouldHealthCheckFirst = !preserveUpdatedAt &&
            latencyTester.isLiveHealthCheckAvailable() &&
            parsed.servers.isNotEmpty()

        if (shouldHealthCheckFirst) {
            val serverById = parsed.servers.associateBy { it.id }
            val workingChannel = Channel<Pair<ServerConfig, LatencyResult.Success>>(Channel.UNLIMITED)
            val processedCounter = AtomicInteger(0)
            val deadCounter = AtomicInteger(0)
            val streamLock = Any()
            val activeServerInList = activeServer?.let { act ->
                parsed.servers.firstOrNull { it.id == act.id }
            }
            val serversToProbe = if (activeServerInList != null) {
                parsed.servers.filterNot { it.id == activeServerInList.id }
            } else {
                parsed.servers
            }
            val streamedWorking = ArrayList<ServerConfig>(totalConfigs)
            val streamedLatencies = LinkedHashMap<String, LatencyResult>()
            if (activeServerInList != null) {
                val measuredActive = latencyTester.testConnectedTunnel(
                    socksPort = VpnStateHolder.activeSocksPort.value,
                    testUrl = _uiState.value.pingCheckUrl,
                    measureSpeed = true
                )
                VpnStateHolder.updateConnectedPing(activeServerInList.id, measuredActive)
                streamedWorking.add(activeServerInList)
                streamedLatencies[activeServerInList.id] = measuredActive
                processedCounter.incrementAndGet()
            }
            var streamedCache: Map<String, String> = hostCountryCache
            val revalidatedHosts = java.util.Collections.synchronizedSet(HashSet<String>())
            var lastPartialUiEmitMs = 0L
            var lastEmittedSignature: Pair<Int, Int>? = null
            val countryForceRevalidation = countryCacheNeedsRevalidation

            fun emitLiveHealthProgress(force: Boolean = false) {
                val nowMs = System.nanoTime() / 1_000_000L
                val snapshotServers: List<ServerConfig>
                val snapshotCache: Map<String, String>
                val snapshotLatencies: Map<String, LatencyResult>
                val progressNow = processedCounter.get().coerceAtMost(totalConfigs)
                val workingNow: Int
                val deadNow = deadCounter.get()
                val shouldEmit: Boolean
                synchronized(streamLock) {
                    workingNow = streamedWorking.size
                    snapshotServers = arrangeServers(
                        servers = streamedWorking.toList(),
                        pinnedServerId = null,
                        latencies = streamedLatencies,
                        sortByLatency = streamedLatencies.isNotEmpty()
                    )
                    snapshotCache = streamedCache
                    snapshotLatencies = streamedLatencies.toMap()
                    val sig = progressNow to snapshotServers.size
                    val prev = lastEmittedSignature
                    shouldEmit = force ||
                        prev == null ||
                        (prev.second == 0 && snapshotServers.isNotEmpty()) ||
                        progressNow >= totalConfigs ||
                        (sig != prev && nowMs - lastPartialUiEmitMs >= 100L)
                    if (shouldEmit) {
                        lastPartialUiEmitMs = nowMs
                        lastEmittedSignature = sig
                    }
                }
                onStreamUpdate(snapshotServers, snapshotCache, snapshotLatencies)
                if (shouldEmit) {
                    applyStreamingPartialState(
                        partialServers = snapshotServers,
                        partialCache = snapshotCache,
                        partialLatencies = snapshotLatencies,
                        progressCount = progressNow,
                        parsed = parsed,
                        totalConfigs = totalConfigs,
                        workingCount = workingNow,
                        brokenCount = deadNow
                    )
                }
            }

            coroutineScope {
                val countryConsumerJob = launch {
                    val countrySem = kotlinx.coroutines.sync.Semaphore(8)
                    val hostMutexes = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()
                    coroutineScope {
                        while (true) {
                            val (origServer, latency) = workingChannel.receiveCatching().getOrNull() ?: break
                            launch {
                                countrySem.withPermit {
                                    currentCoroutineContext().ensureActive()
                                    val hostKey = origServer.host.trim().lowercase(Locale.ROOT)
                                    val hostMutex = hostMutexes.computeIfAbsent(hostKey) {
                                        kotlinx.coroutines.sync.Mutex()
                                    }
                                    val resolvedPair = hostMutex.withLock {
                                        currentCoroutineContext().ensureActive()
                                        val needsForce = countryForceRevalidation &&
                                            hostKey.isNotBlank() &&
                                            hostKey !in revalidatedHosts
                                        val cacheBefore = synchronized(streamLock) { streamedCache }
                                        val exitKey = CountryResolver.exitCountryCacheKey(origServer.id)
                                        val cachedExit = cacheBefore[exitKey]
                                        val hasValidExit = !cachedExit.isNullOrBlank() &&
                                            !CountryResolver.isUnknownCountryName(cachedExit) &&
                                            cachedExit != CountryResolver.UNKNOWN_COUNTRY_CODE
                                        if (hasValidExit) {
                                            val localizedSrv = CountryResolver.applyCachedCountries(
                                                listOf(origServer),
                                                cacheBefore,
                                                currentLang
                                            ).firstOrNull() ?: origServer
                                            localizedSrv to cacheBefore
                                        } else {
                                            val singleRes = countryResolver.resolveCountries(
                                                servers = listOf(origServer),
                                                existingCache = cacheBefore,
                                                language = currentLang,
                                                forceRefresh = needsForce
                                            )
                                            if (needsForce) {
                                                revalidatedHosts.add(hostKey)
                                            }
                                            val resolvedSrv = singleRes.servers.firstOrNull() ?: origServer
                                            resolvedSrv to singleRes.hostCountryCache
                                        }
                                    }
                                    val (resolvedSrv, resolvedCacheDelta) = resolvedPair
                                    val latencyClass = ServerLatencyTester.classifyLatency(latency.latencyMs)
                                    if (latencyClass != "OK") {
                                        AppLogStore.info("PING", "$latencyClass ${latency.latencyMs}ms: ${resolvedSrv.name}")
                                    }
                                    val hadPreviousWorking: Boolean
                                    synchronized(streamLock) {
                                        hadPreviousWorking = streamedWorking.isNotEmpty()
                                        streamedCache = streamedCache + resolvedCacheDelta
                                        streamedWorking.add(resolvedSrv)
                                        val prevLat = streamedLatencies[resolvedSrv.id] as? LatencyResult.Success
                                        val mergedLat = if (latency.speedMbps == null && prevLat?.speedMbps != null) {
                                            latency.copy(speedMbps = prevLat.speedMbps)
                                        } else {
                                            latency
                                        }
                                        streamedLatencies[resolvedSrv.id] = mergedLat
                                    }
                                    processedCounter.incrementAndGet()
                                    emitLiveHealthProgress(force = !hadPreviousWorking)
                                }
                            }
                        }
                    }
                }

                try {
                    latencyTester.testServers(
                        servers = serversToProbe,
                        concurrentTests = _uiState.value.concurrentTestsCount,
                        testUrl = _uiState.value.pingCheckUrl,
                        maxConcurrentEngines = _uiState.value.concurrentTestsCount,
                        suppressRawNameInLogs = true,
                        needsExitCheck = { srv ->
                            val exitKey = CountryResolver.exitCountryCacheKey(srv.id)
                            val hasCachedExit = synchronized(streamLock) {
                                val cached = streamedCache[exitKey]
                                !cached.isNullOrBlank() &&
                                    !CountryResolver.isUnknownCountryName(cached) &&
                                    cached != CountryResolver.UNKNOWN_COUNTRY_CODE
                            }
                            !hasCachedExit || countryForceRevalidation
                        },
                        onExitTunnelReady = { srv, socksPort ->
                            val exitKey = CountryResolver.exitCountryCacheKey(srv.id)
                            val hasCachedExit = synchronized(streamLock) {
                                val cached = streamedCache[exitKey]
                                !cached.isNullOrBlank() &&
                                    !CountryResolver.isUnknownCountryName(cached) &&
                                    cached != CountryResolver.UNKNOWN_COUNTRY_CODE
                            }
                            if (!hasCachedExit || countryForceRevalidation) {
                                val exitCode = countryResolver.resolveExitCountryThroughSocks5(
                                    socksPort = socksPort,
                                    latencyTester = latencyTester,
                                    timeoutMs = 2_500L,
                                    fastOnly = true
                                )
                                if (exitCode != null) {
                                    synchronized(streamLock) {
                                        streamedCache = streamedCache + (exitKey to exitCode)
                                    }
                                }
                            }
                        },
                        onExitCountryResolved = { srv, exitCode ->
                            val exitKey = CountryResolver.exitCountryCacheKey(srv.id)
                            synchronized(streamLock) {
                                streamedCache = streamedCache + (exitKey to exitCode)
                            }
                        },
                        onServerStarted = {},
                        onServerFinished = { serverId, result ->
                            val srv = serverById[serverId] ?: return@testServers
                            if (result is LatencyResult.Success) {
                                workingChannel.trySend(srv to result)
                            } else {
                                val deadNow = deadCounter.incrementAndGet()
                                val prog = processedCounter.incrementAndGet().coerceAtMost(totalConfigs)
                                val nowMs = System.nanoTime() / 1_000_000L
                                val workingNow: Int
                                val shouldUpdateDeadProgress = synchronized(streamLock) {
                                    workingNow = streamedWorking.size
                                    val prev = lastEmittedSignature
                                    val ok = prev == null || prog >= totalConfigs || nowMs - lastPartialUiEmitMs >= 100L
                                    if (ok) {
                                        lastPartialUiEmitMs = nowMs
                                        lastEmittedSignature = prog to workingNow
                                    }
                                    ok
                                }
                                if (shouldUpdateDeadProgress) {
                                    _uiState.update { st ->
                                        st.copy(
                                            countryResolutionProgress = maxOf(st.countryResolutionProgress, prog),
                                            countryResolutionTotal = totalConfigs,
                                            refreshWorkingCount = workingNow,
                                            refreshBrokenCount = deadNow
                                        )
                                    }
                                }
                            }
                        },
                        onServerSpeedUpdated = { serverId, updatedLat ->
                            synchronized(streamLock) {
                                val existing = streamedLatencies[serverId]
                                if (existing == null || existing is LatencyResult.Success) {
                                    streamedLatencies[serverId] = updatedLat
                                }
                            }
                        }
                    )
                } finally {
                    workingChannel.close()
                }
                countryConsumerJob.join()
            }

            val finalCache = synchronized(streamLock) { streamedCache }
            val workingWithVerifiedExit = CountryResolver.applyCachedCountries(
                servers = synchronized(streamLock) { streamedWorking.toList() },
                hostCountryCache = finalCache,
                language = currentLang
            )
            val finalServers = arrangeServers(
                servers = workingWithVerifiedExit,
                pinnedServerId = activeServerInList?.id,
                latencies = streamedLatencies,
                sortByLatency = streamedLatencies.isNotEmpty(),
                metric = _uiState.value.autoBestServerMetric
            )
            val finalLatencies = streamedLatencies.toMap()
            hostCountryCache = finalCache
            countryCacheNeedsRevalidation = false
            repository.saveCountryCache(finalCache)
            repository.saveCachedServers(finalServers, parsed.repoUpdatedAtText)
            val slowUris = finalServers.mapNotNull { srv ->
                val res = finalLatencies[srv.id]
                if (res is LatencyResult.Success && ServerLatencyTester.isSlowLatency(res.latencyMs)) {
                    srv.rawUri
                } else {
                    null
                }
            }
            ServerLatencyTester.saveSlowWorkingFile(getApplication(), slowUris)

            val deadCount = deadCounter.get()
            val workingCount = finalServers.size
            AppLogStore.info("SUB", "Health-check refresh done: working=$workingCount, deadRemoved=$deadCount")
            val lCtx = localizedContext()
            val summaryBanner = successBanner ?: lCtx.getString(R.string.msg_test_all_summary, workingCount, deadCount)
            commitResolvedServersState(
                resolvedServers = finalServers,
                resolvedCache = finalCache,
                resolvedLatencies = finalLatencies,
                parsed = parsed,
                autoCheckPriority = false,
                preserveUpdatedAt = preserveUpdatedAt,
                successBanner = summaryBanner,
                isSuccessBannerPositive = successBanner != null || workingCount > 0,
                triggerPostLoadChecks = false
            )
            return
        }

        var lastPartialUiEmitMs = 0L
        var lastPartialEmittedCount = -1
        val resolution = countryResolver.resolveCountries(
            servers = parsed.servers,
            existingCache = hostCountryCache,
            language = currentLang,
            forceRefresh = countryCacheNeedsRevalidation,
            onProgress = { resolved, total ->
                _uiState.update {
                    it.copy(
                        countryResolutionProgress = resolved,
                        countryResolutionTotal = total
                    )
                }
            },
            onPartialResult = { partial ->
                onStreamUpdate(partial.servers, partial.hostCountryCache, null)
                val nowMs = System.nanoTime() / 1_000_000L
                val shouldEmitUi = lastPartialEmittedCount < 0 ||
                    (lastPartialEmittedCount == 0 && partial.servers.isNotEmpty()) ||
                    partial.servers.size >= totalConfigs ||
                    (partial.servers.size != lastPartialEmittedCount && nowMs - lastPartialUiEmitMs >= 100L)
                if (shouldEmitUi) {
                    lastPartialUiEmitMs = nowMs
                    lastPartialEmittedCount = partial.servers.size
                    applyStreamingPartialState(
                        partialServers = partial.servers,
                        partialCache = partial.hostCountryCache,
                        partialLatencies = null,
                        progressCount = partial.servers.size,
                        parsed = parsed,
                        totalConfigs = totalConfigs
                    )
                }
            }
        )
        hostCountryCache = resolution.hostCountryCache
        countryCacheNeedsRevalidation = false
        repository.saveCountryCache(hostCountryCache)

        commitResolvedServersState(
            resolvedServers = resolution.servers,
            resolvedCache = resolution.hostCountryCache,
            resolvedLatencies = null,
            parsed = parsed,
            autoCheckPriority = autoCheckPriority,
            preserveUpdatedAt = preserveUpdatedAt,
            successBanner = successBanner,
            isSuccessBannerPositive = true,
            triggerPostLoadChecks = true
        )
    }

    private fun applyStreamingPartialState(
        partialServers: List<ServerConfig>,
        partialCache: Map<String, String>,
        partialLatencies: Map<String, LatencyResult>?,
        progressCount: Int,
        parsed: com.example.model.SubscriptionParseResult,
        totalConfigs: Int,
        workingCount: Int = 0,
        brokenCount: Int = 0
    ) {
        val stateBefore = _uiState.value
        val currentLang = stateBefore.appLanguage
        val activeRaw = activeConnectionServer()
        val activeNamed = activeRaw?.let { active ->
            CountryResolver.applyCachedCountries(
                listOf(active),
                partialCache,
                currentLang
            ).firstOrNull() ?: active
        }
        val mergedStreamed = if (activeNamed != null && partialServers.none { it.id == activeNamed.id }) {
            listOf(activeNamed) + partialServers
        } else {
            partialServers
        }
        allLoadedServers = mergedStreamed
        _uiState.update { state ->
            val visibleStreamed = CountryResolver.filterOutExcludedCountries(
                servers = mergedStreamed,
                hostCountryCache = partialCache,
                excludedCountryCodes = state.excludedCountryCodes
            )
            val nextLatencies = if (partialLatencies != null) {
                val activeLat = activeNamed?.let { state.latencies[it.id] }
                if (activeNamed != null && activeLat != null && activeNamed.id !in partialLatencies) {
                    partialLatencies + (activeNamed.id to activeLat)
                } else {
                    partialLatencies
                }
            } else {
                state.latencies
            }
            val nextSel = activeNamed?.id?.takeIf { id -> visibleStreamed.any { it.id == id } }
                ?: state.selectedServerId?.takeIf { id -> visibleStreamed.any { it.id == id } }
                ?: visibleStreamed.firstOrNull()?.id
            sanitizeFilters(
                state.copy(
                    isLoading = false,
                    isResolvingCountries = true,
                    countryResolutionProgress = maxOf(
                        state.countryResolutionProgress,
                        progressCount.coerceAtMost(totalConfigs)
                    ),
                    countryResolutionTotal = totalConfigs,
                    refreshWorkingCount = maxOf(state.refreshWorkingCount, workingCount),
                    refreshBrokenCount = maxOf(state.refreshBrokenCount, brokenCount),
                    servers = visibleStreamed,
                    latencies = nextLatencies,
                    isSortedByLatency = nextLatencies.values.any { it is LatencyResult.Success },
                    parseErrors = parsed.errors,
                    ignoredCommentCount = parsed.ignoredCommentCount,
                    repoUpdatedAtText = parsed.repoUpdatedAtText ?: state.repoUpdatedAtText,
                    headerComments = parsed.headerComments,
                    selectedServerId = nextSel,
                    availableExclusionCountries = buildAvailableExclusionCountries(
                        servers = mergedStreamed,
                        hostCountryCache = partialCache,
                        excludedCountryCodes = state.excludedCountryCodes,
                        language = state.appLanguage
                    )
                )
            )
        }
    }

    private suspend fun commitResolvedServersState(
        resolvedServers: List<ServerConfig>,
        resolvedCache: Map<String, String>,
        resolvedLatencies: Map<String, LatencyResult>?,
        parsed: com.example.model.SubscriptionParseResult,
        autoCheckPriority: Boolean,
        preserveUpdatedAt: Boolean,
        successBanner: String?,
        isSuccessBannerPositive: Boolean,
        triggerPostLoadChecks: Boolean
    ) {
        val stateBefore = _uiState.value
        val currentLang = stateBefore.appLanguage
        val (allArranged, visibleArranged, activeServer, resolvedLastId, nextSelected) =
            withContext(Dispatchers.Default) {
                val activeServerRaw = activeConnectionServer()
                val activeNamed = activeServerRaw?.let { active ->
                    CountryResolver.applyCachedCountries(
                        listOf(active),
                        resolvedCache,
                        currentLang
                    ).firstOrNull() ?: active
                }
                val matchedLast = resolveMatchingServerId(
                    servers = resolvedServers,
                    preferredId = stateBefore.lastConnectedServerId,
                    preferredUri = lastConnectedRawUri
                )

                val mergedServers = if (activeNamed != null && resolvedServers.none { it.id == activeNamed.id }) {
                    listOf(activeNamed) + resolvedServers
                } else {
                    resolvedServers
                }

                val validIds = mergedServers.map { it.id }.toSet()
                val keptLatencies = if (resolvedLatencies != null) {
                    val base = resolvedLatencies.filterKeys { it in validIds }
                    val activeLat = activeNamed?.let { stateBefore.latencies[it.id] }
                    if (activeNamed != null && activeLat != null && activeNamed.id !in base) {
                        base + (activeNamed.id to activeLat)
                    } else {
                        base
                    }
                } else {
                    stateBefore.latencies.filterKeys { it in validIds }
                }
                val hasKeptPings = keptLatencies.values.any { it is LatencyResult.Success }
                val allPinnedId = activeNamed?.id ?: matchedLast
                val sortedAll = arrangeServers(
                    servers = mergedServers,
                    pinnedServerId = allPinnedId,
                    latencies = keptLatencies,
                    sortByLatency = hasKeptPings
                )

                val visibleFiltered = CountryResolver.filterOutExcludedCountries(
                    servers = sortedAll,
                    hostCountryCache = resolvedCache,
                    excludedCountryCodes = stateBefore.excludedCountryCodes
                )
                val visiblePinnedId = (activeNamed?.id ?: matchedLast)
                    ?.takeIf { id -> visibleFiltered.any { it.id == id } }
                val sortedVisible = arrangeServers(
                    servers = visibleFiltered,
                    pinnedServerId = visiblePinnedId,
                    latencies = keptLatencies,
                    sortByLatency = hasKeptPings
                )

                val nextSel = activeNamed?.id?.takeIf { id -> sortedVisible.any { it.id == id } }
                    ?: stateBefore.selectedServerId?.takeIf { id -> sortedVisible.any { it.id == id } }
                    ?: visiblePinnedId
                    ?: sortedVisible.firstOrNull()?.id

                Tuple5(sortedAll, sortedVisible, activeNamed, matchedLast, nextSel)
            }

        allLoadedServers = allArranged
        val validIdsAfterRefresh = allArranged.map { it.id }.toSet()
        val keptLatenciesAfterRefresh = if (resolvedLatencies != null) {
            val base = resolvedLatencies.filterKeys { it in validIdsAfterRefresh }
            val activeLat = activeServer?.let { stateBefore.latencies[it.id] }
            if (activeServer != null && activeLat != null && activeServer.id !in base) {
                base + (activeServer.id to activeLat)
            } else {
                base
            }
        } else {
            stateBefore.latencies.filterKeys { it in validIdsAfterRefresh }
        }
        if (nextSelected != null) {
            repository.saveSelectedServerId(nextSelected)
        }
        repository.saveLatencyCache(keptLatenciesAfterRefresh)

        _uiState.update {
            val visibleForState = if (it.excludedCountryCodes == stateBefore.excludedCountryCodes) {
                visibleArranged
            } else {
                CountryResolver.filterOutExcludedCountries(
                    servers = allArranged,
                    hostCountryCache = resolvedCache,
                    excludedCountryCodes = it.excludedCountryCodes
                )
            }
            val selForState = nextSelected?.takeIf { id -> visibleForState.any { s -> s.id == id } }
                ?: visibleForState.firstOrNull()?.id
            val mergedRefreshLatencies = if (resolvedLatencies != null) {
                keptLatenciesAfterRefresh
            } else {
                keptLatenciesAfterRefresh + it.latencies.filterKeys { k -> k in validIdsAfterRefresh }
            }
            sanitizeFilters(
                it.copy(
                    isLoading = false,
                    isResolvingCountries = false,
                    countryResolutionProgress = 0,
                    countryResolutionTotal = 0,
                    refreshWorkingCount = 0,
                    refreshBrokenCount = 0,
                    servers = visibleForState,
                    latencies = mergedRefreshLatencies,
                    parseErrors = parsed.errors,
                    ignoredCommentCount = parsed.ignoredCommentCount,
                    repoUpdatedAtText = if (preserveUpdatedAt) {
                        it.repoUpdatedAtText ?: parsed.repoUpdatedAtText
                    } else {
                        parsed.repoUpdatedAtText ?: it.repoUpdatedAtText
                    },
                    headerComments = parsed.headerComments,
                    selectedServerId = selForState,
                    lastConnectedServerId = resolvedLastId ?: it.lastConnectedServerId,
                    fetchError = null,
                    actionMessage = successBanner ?: it.actionMessage,
                    isActionSuccess = if (successBanner != null) isSuccessBannerPositive else it.isActionSuccess,
                    lastUpdatedMs = System.currentTimeMillis(),
                    isSortedByLatency = mergedRefreshLatencies.values.any { r -> r is LatencyResult.Success },
                    availableExclusionCountries = buildAvailableExclusionCountries(
                        servers = allArranged,
                        hostCountryCache = resolvedCache,
                        excludedCountryCodes = it.excludedCountryCodes,
                        language = it.appLanguage
                    )
                )
            )
        }

        if (!triggerPostLoadChecks) return
        if (autoCheckPriority && activeServer == null) {
            checkPriorityServerOnEntry()
        }
    }

    private fun checkPriorityServerOnEntry() {
        val state = _uiState.value
        if (state.isTestingAll) return

        val cs = state.connectionState
        when (cs) {
            is VpnConnectionState.Connecting -> return
            is VpnConnectionState.Connected -> {
                val connected = cs.server
                priorityCheckJob?.cancel()
                priorityCheckJob = viewModelScope.launch {
                    _uiState.update {
                        it.copy(latencies = it.latencies + (connected.id to LatencyResult.Testing))
                    }
                    val result = latencyTester.testConnectedTunnel(
                        socksPort = VpnStateHolder.activeSocksPort.value,
                        testUrl = _uiState.value.pingCheckUrl,
                        measureSpeed = true
                    )
                    VpnStateHolder.updateConnectedPing(connected.id, result)
                    _uiState.update {
                        it.copy(latencies = it.latencies + (connected.id to result))
                    }
                    persistLatencies(_uiState.value.latencies)
                }
            }
            else -> {
                val pinnedId = state.pinnedServerId ?: return
                val target = state.servers.firstOrNull { it.id == pinnedId } ?: return
                priorityCheckJob?.cancel()
                priorityCheckJob = viewModelScope.launch {
                    _uiState.update {
                        it.copy(latencies = it.latencies + (target.id to LatencyResult.Testing))
                    }
                    val result = latencyTester.testServer(
                        server = target,
                        testUrl = _uiState.value.pingCheckUrl,
                        onExitTunnelReady = { srv, socksPort ->
                            val exitCode = countryResolver.resolveExitCountryThroughSocks5(
                                socksPort = socksPort,
                                latencyTester = latencyTester,
                                timeoutMs = 2_500L,
                                fastOnly = true
                            )
                            if (exitCode != null) {
                                applyVerifiedExitCountry(srv, exitCode)
                            }
                        },
                        onExitCountryResolved = { srv, exitCode ->
                            applyVerifiedExitCountry(srv, exitCode)
                        }
                    )
                    _uiState.update {
                        it.copy(latencies = it.latencies + (target.id to result))
                    }
                    persistLatencies(_uiState.value.latencies)
                }
            }
        }
    }

    fun testServer(server: ServerConfig) {
        val cs = _uiState.value.connectionState
        if (cs is VpnConnectionState.Connected && cs.server.id == server.id) {
            singleTestJobs[server.id]?.cancel()
            singleTestJobs[server.id] = viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        latencies = it.latencies + (server.id to LatencyResult.Testing),
                        actionMessage = null
                    )
                }
                val result = latencyTester.testConnectedTunnel(
                    socksPort = VpnStateHolder.activeSocksPort.value,
                    testUrl = _uiState.value.pingCheckUrl,
                    measureSpeed = true
                )
                VpnStateHolder.updateConnectedPing(server.id, result)
                _uiState.update {
                    it.copy(latencies = it.latencies + (server.id to result))
                }
                persistLatencies(_uiState.value.latencies)
            }
            return
        }

        singleTestJobs[server.id]?.cancel()
        singleTestJobs[server.id] = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    latencies = it.latencies + (server.id to LatencyResult.Testing),
                    actionMessage = null
                )
            }
            val result = latencyTester.testServer(
                server = server,
                testUrl = _uiState.value.pingCheckUrl,
                onExitTunnelReady = { srv, socksPort ->
                    val exitCode = countryResolver.resolveExitCountryThroughSocks5(
                        socksPort = socksPort,
                        latencyTester = latencyTester,
                        timeoutMs = 2_500L,
                        fastOnly = true
                    )
                    if (exitCode != null) {
                        applyVerifiedExitCountry(srv, exitCode)
                    }
                },
                onExitCountryResolved = { srv, exitCode ->
                    applyVerifiedExitCountry(srv, exitCode)
                }
            )
            val lCtx = localizedContext()
            _uiState.update { state ->
                val activeId = activeConnectionServer()?.id
                val update = applyLiveHealthCheckResult(
                    servers = state.servers,
                    latencies = state.latencies,
                    serverId = server.id,
                    result = result,
                    activeServerId = activeId,
                    selectedServerId = state.selectedServerId,
                    lastConnectedServerId = state.lastConnectedServerId
                )
                if (update.removedAsBroken && allLoadedServers.isNotEmpty()) {
                    allLoadedServers = allLoadedServers.filterNot { it.id == server.id }
                }
                sanitizeFilters(
                    state.copy(
                        servers = update.servers,
                        latencies = update.latencies,
                        selectedServerId = update.selectedServerId,
                        lastConnectedServerId = update.lastConnectedServerId,
                        isSortedByLatency = true,
                        availableExclusionCountries = buildAvailableExclusionCountries(
                            servers = allLoadedServers.ifEmpty { update.servers },
                            hostCountryCache = hostCountryCache,
                            excludedCountryCodes = state.excludedCountryCodes,
                            language = state.appLanguage
                        ),
                        actionMessage = if (update.removedAsBroken) {
                            lCtx.getString(R.string.msg_single_server_removed, server.name)
                        } else {
                            state.actionMessage
                        },
                        isActionSuccess = if (update.removedAsBroken) false else state.isActionSuccess
                    )
                )
            }
            val finalSelected = _uiState.value.selectedServerId
            if (finalSelected != null) {
                repository.saveSelectedServerId(finalSelected)
            }
            repository.saveLatencyCache(_uiState.value.latencies)
        }
    }

    fun testAllServers() {
        if (_uiState.value.isLoading || _uiState.value.isResolvingCountries) return
        if (_uiState.value.isTestingAll) {
            cancelAllTests()
            return
        }

        val snapshot = _uiState.value
        val targets = snapshot.filteredServers
        if (targets.isEmpty()) return
        val connectedServerId = (snapshot.connectionState as? VpnConnectionState.Connected)?.server?.id
        val connectedTarget = connectedServerId?.let { id -> targets.firstOrNull { it.id == id } }
        val bypassTargets = if (connectedTarget != null) {
            targets.filterNot { it.id == connectedTarget.id }
        } else {
            targets
        }

        val serversBeforeTest = snapshot.servers
        val selectedBeforeTest = snapshot.selectedServerId
        val lastConnectedBeforeTest = snapshot.lastConnectedServerId
        val useThrottle = targets.size > LARGE_LIST_UI_THROTTLE_THRESHOLD

        priorityCheckJob?.cancel()
        testAllJob?.cancel()
        AppLogStore.info("PING", "Testing ${targets.size} servers (concurrency=${snapshot.concurrentTestsCount})")
        testAllJob = viewModelScope.launch {
            val workingCount = AtomicInteger(0)
            val brokenRemovedCount = AtomicInteger(0)
            val failedIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

            val stateLock = Any()
            var mutableServers = serversBeforeTest
            val mutableLatencies = snapshot.latencies.toMutableMap()
            var mutableSelectedId = selectedBeforeTest
            var mutableLastConnectedId = lastConnectedBeforeTest
            var finishedCounter = 0
            var lastUiPushMs = 0L

            _uiState.update {
                it.copy(
                    isTestingAll = true,
                    isSortedByLatency = true,
                    testingProgressCount = 0,
                    testingTotalCount = targets.size,
                    testingWorkingCount = 0,
                    testingBrokenCount = 0,
                    actionMessage = null
                )
            }
            var completedNormally = false
            try {
                val finishHandler: (String, LatencyResult) -> Unit = { serverId, result ->
                        val workingNow = if (result is LatencyResult.Success) {
                            workingCount.incrementAndGet()
                        } else {
                            workingCount.get()
                        }
                        val brokenNow = if (result is LatencyResult.Timeout) {
                            failedIds.add(serverId)
                            brokenRemovedCount.incrementAndGet()
                        } else {
                            brokenRemovedCount.get()
                        }

                        val activeId = activeConnectionServer()?.id
                        var emitUpdate: Triple<LiveHealthCheckUpdate, Int, Boolean>? = null
                        synchronized(stateLock) {
                            finishedCounter = (finishedCounter + 1).coerceAtMost(targets.size)
                            val live = applyLiveHealthCheckResult(
                                servers = mutableServers,
                                latencies = mutableLatencies,
                                serverId = serverId,
                                result = result,
                                activeServerId = activeId,
                                selectedServerId = mutableSelectedId,
                                lastConnectedServerId = mutableLastConnectedId
                            )
                            mutableServers = live.servers
                            mutableLatencies.clear()
                            mutableLatencies.putAll(live.latencies)
                            mutableSelectedId = live.selectedServerId
                            mutableLastConnectedId = live.lastConnectedServerId

                            val now = SystemClock.elapsedRealtime()
                            val shouldEmit = !useThrottle ||
                                (now - lastUiPushMs >= LARGE_LIST_UI_THROTTLE_MS) ||
                                finishedCounter == targets.size
                            if (shouldEmit) {
                                lastUiPushMs = now
                                emitUpdate = Triple(live, finishedCounter, true)
                            }
                        }

                        emitUpdate?.let { (live, progress, _) ->
                            _uiState.update { state ->
                                sanitizeFilters(
                                    state.copy(
                                        servers = live.servers,
                                        latencies = live.latencies,
                                        selectedServerId = live.selectedServerId,
                                        lastConnectedServerId = live.lastConnectedServerId,
                                        isSortedByLatency = true,
                                        testingProgressCount = progress,
                                        testingWorkingCount = workingNow,
                                        testingBrokenCount = brokenNow
                                    )
                                )
                            }
                        }
                }

                if (connectedTarget != null) {
                    val activeResult = latencyTester.testConnectedTunnel(
                        socksPort = VpnStateHolder.activeSocksPort.value,
                        testUrl = _uiState.value.pingCheckUrl,
                        measureSpeed = true
                    )
                    VpnStateHolder.updateConnectedPing(connectedTarget.id, activeResult)
                    finishHandler(connectedTarget.id, activeResult)
                }

                latencyTester.testServers(
                    servers = bypassTargets,
                    concurrentTests = snapshot.concurrentTestsCount,
                    testUrl = _uiState.value.pingCheckUrl,
                    maxConcurrentEngines = snapshot.concurrentTestsCount,
                    needsExitCheck = { srv ->
                        val exitKey = CountryResolver.exitCountryCacheKey(srv.id)
                        val cachedExit = hostCountryCache[exitKey]
                        cachedExit.isNullOrBlank() ||
                            CountryResolver.isUnknownCountryName(cachedExit) ||
                            cachedExit == CountryResolver.UNKNOWN_COUNTRY_CODE
                    },
                    onExitTunnelReady = { srv, socksPort ->
                        val exitKey = CountryResolver.exitCountryCacheKey(srv.id)
                        val cachedExit = hostCountryCache[exitKey]
                        val hasCachedExit = !cachedExit.isNullOrBlank() &&
                            !CountryResolver.isUnknownCountryName(cachedExit) &&
                            cachedExit != CountryResolver.UNKNOWN_COUNTRY_CODE
                        if (!hasCachedExit) {
                            val exitCode = countryResolver.resolveExitCountryThroughSocks5(
                                socksPort = socksPort,
                                latencyTester = latencyTester,
                                timeoutMs = 2_500L,
                                fastOnly = true
                            )
                            if (exitCode != null) {
                                applyVerifiedExitCountry(srv, exitCode)
                            }
                        }
                    },
                    onExitCountryResolved = { srv, exitCode ->
                        applyVerifiedExitCountry(srv, exitCode)
                    },
                    onServerStarted = { serverId ->
                        val shouldEmitNow: Boolean
                        val latenciesCopy: Map<String, LatencyResult>
                        synchronized(stateLock) {
                            mutableLatencies[serverId] = LatencyResult.Testing
                            val now = SystemClock.elapsedRealtime()
                            shouldEmitNow = !useThrottle || (now - lastUiPushMs >= LARGE_LIST_UI_THROTTLE_MS)
                            latenciesCopy = if (shouldEmitNow) {
                                lastUiPushMs = now
                                mutableLatencies.toMap()
                            } else {
                                emptyMap()
                            }
                        }
                        if (shouldEmitNow) {
                            _uiState.update { it.copy(latencies = latenciesCopy) }
                        }
                    },
                    onServerFinished = finishHandler,
                    onServerSpeedUpdated = { serverId, updatedLat ->
                        var updatedMap: Map<String, LatencyResult>? = null
                        var updatedServers: List<ServerConfig>? = null
                        synchronized(stateLock) {
                            val prev = mutableLatencies[serverId]
                            if (prev is LatencyResult.Success && prev != updatedLat) {
                                mutableLatencies[serverId] = updatedLat
                                mutableServers = arrangeServers(
                                    servers = mutableServers,
                                    pinnedServerId = activeConnectionServer()?.id ?: mutableSelectedId,
                                    latencies = mutableLatencies,
                                    sortByLatency = true,
                                    metric = _uiState.value.autoBestServerMetric
                                )
                                updatedMap = mutableLatencies.toMap()
                                updatedServers = mutableServers
                            }
                        }
                        val safeMap = updatedMap
                        val safeServers = updatedServers
                        if (safeMap != null && safeServers != null) {
                            _uiState.update { state ->
                                sanitizeFilters(
                                    state.copy(
                                        servers = safeServers,
                                        latencies = safeMap,
                                        isSortedByLatency = true
                                    )
                                )
                            }
                        }
                    }
                )
                completedNormally = true
            } finally {
                val lCtx = localizedContext()
                _uiState.update { state ->
                    if (!completedNormally) {
                        val cleanedLatencies = synchronized(stateLock) {
                            mutableLatencies.mapValues { (_, v) ->
                                if (v is LatencyResult.Testing) LatencyResult.Idle else v
                            }
                        }
                        val latestServers = synchronized(stateLock) { mutableServers }
                        val removedSet = failedIds.toSet()
                        if (removedSet.isNotEmpty() && allLoadedServers.isNotEmpty()) {
                            allLoadedServers = allLoadedServers.filterNot { it.id in removedSet }
                        }
                        sanitizeFilters(
                            state.copy(
                                isTestingAll = false,
                                testingProgressCount = 0,
                                testingTotalCount = 0,
                                testingWorkingCount = 0,
                                testingBrokenCount = 0,
                                servers = latestServers,
                                latencies = cleanedLatencies
                            )
                        )
                    } else {
                        val activeId = activeConnectionServer()?.id
                        val working = workingCount.get()
                        val broken = brokenRemovedCount.get()
                        val (curSrv, curLat, curSel, curLast) = synchronized(stateLock) {
                            Tuple4(mutableServers, mutableLatencies.toMap(), mutableSelectedId, mutableLastConnectedId)
                        }
                        val finalized = finalizeTestAllState(
                            currentServers = curSrv,
                            currentLatencies = curLat,
                            serversBeforeTest = serversBeforeTest,
                            selectedBeforeTest = selectedBeforeTest,
                            lastConnectedBeforeTest = lastConnectedBeforeTest,
                            currentSelectedId = curSel,
                            currentLastConnectedId = curLast,
                            activeServerId = activeId,
                            failedServerIds = failedIds.toSet(),
                            workingCount = working,
                            brokenCount = broken
                        )

                        if (!finalized.restoredBecauseAllFailed && failedIds.isNotEmpty() && allLoadedServers.isNotEmpty()) {
                            val removedSet = failedIds.toSet()
                            allLoadedServers = allLoadedServers.filterNot { it.id in removedSet }
                        }

                        AppLogStore.info("PING", "Test finished: working=$working, failed=$broken")
                        val summaryMessage = if (finalized.restoredBecauseAllFailed) {
                            lCtx.getString(R.string.msg_test_all_none_working_kept, broken)
                        } else {
                            lCtx.getString(R.string.msg_test_all_summary, working, broken)
                        }

                        sanitizeFilters(
                            state.copy(
                                isTestingAll = false,
                                testingProgressCount = 0,
                                testingTotalCount = 0,
                                testingWorkingCount = 0,
                                testingBrokenCount = 0,
                                servers = finalized.servers,
                                latencies = finalized.latencies,
                                selectedServerId = finalized.selectedServerId,
                                lastConnectedServerId = finalized.lastConnectedServerId,
                                isSortedByLatency = finalized.isSortedByLatency,
                                availableExclusionCountries = buildAvailableExclusionCountries(
                                    servers = allLoadedServers.ifEmpty { finalized.servers },
                                    hostCountryCache = hostCountryCache,
                                    excludedCountryCodes = state.excludedCountryCodes,
                                    language = state.appLanguage
                                ),
                                actionMessage = summaryMessage,
                                isActionSuccess = working > 0
                            )
                        )
                    }
                }
                val finalSelected = _uiState.value.selectedServerId
                if (finalSelected != null) {
                    repository.saveSelectedServerId(finalSelected)
                }
                if (!completedNormally || workingCount.get() > 0) {
                    val currentState = _uiState.value
                    repository.saveLatencyCache(currentState.latencies)
                    val slowUris = currentState.servers.mapNotNull { srv ->
                        val res = currentState.latencies[srv.id]
                        if (res is LatencyResult.Success && ServerLatencyTester.isSlowLatency(res.latencyMs)) {
                            srv.rawUri
                        } else {
                            null
                        }
                    }
                    ServerLatencyTester.saveSlowWorkingFile(getApplication(), slowUris)
                    if (slowUris.isNotEmpty()) {
                        AppLogStore.info("PING", "Saved ${slowUris.size} slow configs (>1500ms) to ${ServerLatencyTester.SLOW_WORKING_RELATIVE_PATH}")
                    }
                }
            }
        }
    }

    fun removeNonWorkingServers() {
        val lCtx = localizedContext()
        _uiState.update { state ->
            val activeId = activeConnectionServer()?.id
            val brokenIds = state.servers
                .filter { it.id != activeId && state.latencies[it.id] is LatencyResult.Timeout }
                .map { it.id }
                .toSet()

            if (brokenIds.isEmpty()) return@update state

            val remainingServers = state.servers.filterNot { it.id in brokenIds }
            val remainingLatencies = state.latencies.filterKeys { it !in brokenIds }
            val nextPinnedId = activeId ?: state.lastConnectedServerId
                ?.takeIf { id -> remainingServers.any { it.id == id } }
            val sortedServers = arrangeServers(
                servers = remainingServers,
                pinnedServerId = if (state.isSortedByLatency) activeId else nextPinnedId,
                latencies = remainingLatencies,
                sortByLatency = state.isSortedByLatency
            )
            val nextSelectedId = state.selectedServerId
                ?.takeIf { id -> sortedServers.any { it.id == id } }
                ?: sortedServers.firstOrNull()?.id

            if (allLoadedServers.isNotEmpty()) {
                allLoadedServers = allLoadedServers.filterNot { it.id in brokenIds }
            }

            sanitizeFilters(
                state.copy(
                    servers = sortedServers,
                    latencies = remainingLatencies,
                    selectedServerId = nextSelectedId,
                    lastConnectedServerId = nextPinnedId,
                    availableExclusionCountries = buildAvailableExclusionCountries(
                        servers = allLoadedServers.ifEmpty { sortedServers },
                        hostCountryCache = hostCountryCache,
                        excludedCountryCodes = state.excludedCountryCodes,
                        language = state.appLanguage
                    ),
                    actionMessage = lCtx.getString(R.string.msg_removed_broken, brokenIds.size),
                    isActionSuccess = true
                )
            )
        }
    }

    fun deleteServers(serverIds: Set<String>) {
        if (serverIds.isEmpty()) return
        val lCtx = localizedContext()
        val toRemove = (allLoadedServers.ifEmpty { _uiState.value.servers })
            .filter { it.id in serverIds }
        if (toRemove.isEmpty()) return
        val removedIds = toRemove.map { it.id }.toSet()
        AppLogStore.info("CONFIG", "Deleted ${removedIds.size} config(s)")

        _uiState.update { state ->
            val remainingServers = state.servers.filterNot { it.id in removedIds }
            val remainingLatencies = state.latencies.filterKeys { it !in removedIds }
            val nextPinnedId = state.lastConnectedServerId
                ?.takeIf { id -> remainingServers.any { it.id == id } }
            val activeId = activeConnectionServer()?.id?.takeIf { it !in removedIds }
            val nextSelectedId = state.selectedServerId
                ?.takeIf { id -> remainingServers.any { it.id == id } }
                ?: remainingServers.firstOrNull()?.id

            if (allLoadedServers.isNotEmpty()) {
                allLoadedServers = allLoadedServers.filterNot { it.id in removedIds }
            }

            sanitizeFilters(
                state.copy(
                    servers = remainingServers,
                    latencies = remainingLatencies,
                    selectedServerId = nextSelectedId,
                    lastConnectedServerId = activeId ?: nextPinnedId,
                    availableExclusionCountries = buildAvailableExclusionCountries(
                        servers = allLoadedServers.ifEmpty { remainingServers },
                        hostCountryCache = hostCountryCache,
                        excludedCountryCodes = state.excludedCountryCodes,
                        language = state.appLanguage
                    ),
                    actionMessage = lCtx.getString(R.string.msg_deleted_configs, removedIds.size),
                    isActionSuccess = true
                )
            )
        }

        viewModelScope.launch {
            repository.removeServersFromCache(toRemove)
        }
    }

    private fun observeGeoPrefs() {
        viewModelScope.launch {
            geoFilesRepository.geoPreferencesFlow.collect { geoPrefs ->
                _uiState.update { it.copy(geoPrefs = geoPrefs) }
            }
        }
    }

    fun setGeoRoutingRule(rule: GeoRoutingRule, enabled: Boolean) {
        val optimisticRules = _uiState.value.geoPrefs.routingRules.withRule(rule, enabled)
        _uiState.update { state ->
            state.copy(
                geoPrefs = state.geoPrefs.copy(routingRules = optimisticRules),
                geoStatusMessage = null,
                isGeoStatusError = false
            )
        }
        viewModelScope.launch {
            val savedRules = geoFilesRepository.setRoutingRule(rule, enabled)
            if (enabled) {
                syncGeoFilesInternal(rulesOverride = savedRules, onlyOutdatedOrMissing = true)
            } else {
                val lCtx = localizedContext()
                _uiState.update {
                    it.copy(
                        geoStatusMessage = lCtx.getString(R.string.msg_geo_rule_removed),
                        isGeoStatusError = false
                    )
                }
            }
        }
    }

    fun checkGeoFilesUpdate() {
        viewModelScope.launch {
            geoFilesRepository.checkUpdatesForActiveRules()
        }
    }

    fun updateGeoFiles() {
        syncGeoFilesInternal(rulesOverride = null, onlyOutdatedOrMissing = true)
    }

    fun consumeManualUpdateStatus() {
        _uiState.update {
            it.copy(
                manualUpdateStatusMessage = null,
                manualUpdateStatusSeq = 0L
            )
        }
    }

    private fun maybeCheckAppUpdateAfterEntry() {
        val state = _uiState.value
        if (!state.isPinStateResolved || !state.isUserAgreementResolved || !state.isUserAgreementAccepted) return
        if (state.isPinEnabled && !state.isAppUnlocked) return
        checkForAppUpdate(silent = true)
    }

    fun checkForAppUpdate(silent: Boolean = false) {
        if (appUpdateCheckJob?.isActive == true) {
            if (silent) return
            appUpdateCheckJob?.cancel()
        }
        if (!silent) {
            _uiState.update {
                it.copy(
                    isCheckingAppUpdate = true,
                    manualUpdateStatusMessage = null,
                    manualUpdateStatusSeq = 0L
                )
            }
        }
        appUpdateCheckJob = viewModelScope.launch {
            val result = appUpdateRepository.checkLatestRelease(forceRefresh = !silent)
            val lCtx = localizedContext()
            result.onSuccess { release ->
                val noUpdateMsg = if (!silent && release == null) {
                    lCtx.getString(R.string.app_update_up_to_date, com.example.BuildConfig.VERSION_NAME)
                } else {
                    null
                }
                _uiState.update { state ->
                    state.copy(
                        isCheckingAppUpdate = if (!silent) false else state.isCheckingAppUpdate,
                        availableAppUpdate = release,
                        showAppUpdateDialog = if (!silent && release != null) true else state.showAppUpdateDialog,
                        manualUpdateStatusMessage = if (!silent) noUpdateMsg else state.manualUpdateStatusMessage,
                        manualUpdateStatusSeq = if (noUpdateMsg != null) state.manualUpdateStatusSeq + 1L else state.manualUpdateStatusSeq
                    )
                }
            }.onFailure { err ->
                val lCtx = localizedContext()
                val reason = localizeRepositoryError(err, lCtx)
                val failMsg = if (!silent) {
                    lCtx.getString(R.string.app_update_check_failed, reason)
                } else {
                    null
                }
                _uiState.update { state ->
                    state.copy(
                        isCheckingAppUpdate = if (!silent) false else state.isCheckingAppUpdate,
                        manualUpdateStatusMessage = if (!silent) failMsg else state.manualUpdateStatusMessage,
                        manualUpdateStatusSeq = if (failMsg != null) state.manualUpdateStatusSeq + 1L else state.manualUpdateStatusSeq
                    )
                }
            }
        }
    }

    fun openAppUpdateDialog() {
        if (_uiState.value.availableAppUpdate != null) {
            _uiState.update { it.copy(showAppUpdateDialog = true, unknownSourcesHintVisible = false) }
        }
    }

    fun dismissAppUpdateDialog() {
        _uiState.update { it.copy(showAppUpdateDialog = false) }
    }

    fun startAppUpdateDownload() {
        val release = _uiState.value.availableAppUpdate ?: return
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    appUpdateDownloadState = AppUpdateDownloadState.Downloading(0, 0L, release.apkSizeBytes),
                    unknownSourcesHintVisible = false
                )
            }
            val result = appUpdateRepository.downloadApk(release) { percent, downloaded, total ->
                _uiState.update { state ->
                    if (state.appUpdateDownloadState is AppUpdateDownloadState.Downloading) {
                        state.copy(
                            appUpdateDownloadState = AppUpdateDownloadState.Downloading(
                                progressPercent = percent,
                                downloadedBytes = downloaded,
                                totalBytes = total
                            )
                        )
                    } else {
                        state
                    }
                }
            }
            result.onSuccess { file ->
                _uiState.update {
                    it.copy(appUpdateDownloadState = AppUpdateDownloadState.ReadyToInstall(file, release))
                }
            }.onFailure { err ->
                val localizedReason = localizeRepositoryError(err, localizedContext())
                _uiState.update {
                    it.copy(appUpdateDownloadState = AppUpdateDownloadState.Error(localizedReason))
                }
            }
        }
    }

    fun cancelAppUpdateDownload() {
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = null
        _uiState.update { it.copy(appUpdateDownloadState = AppUpdateDownloadState.Idle) }
    }

    fun installDownloadedApk(context: Context) {
        val ready = _uiState.value.appUpdateDownloadState as? AppUpdateDownloadState.ReadyToInstall ?: return
        if (!AppUpdateRepository.canInstallPackages(context)) {
            AppLogStore.warn("UPDATE", "install failed: unknown app sources permission not granted")
            _uiState.update { it.copy(unknownSourcesHintVisible = true) }
            runCatching {
                context.startActivity(AppUpdateRepository.createUnknownSourcesSettingsIntent(context))
            }.onFailure { err ->
                AppLogStore.error("UPDATE", "install failed: cannot open settings (${err.message ?: err.javaClass.simpleName})")
            }
            return
        }
        _uiState.update { it.copy(unknownSourcesHintVisible = false) }
        runCatching {
            context.startActivity(AppUpdateRepository.createInstallIntent(context, ready.apkFile))
            AppLogStore.info("UPDATE", "install started: ${ready.apkFile.name}")
        }.onFailure { err ->
            val reason = err.message ?: err.javaClass.simpleName
            AppLogStore.error("UPDATE", "install failed: $reason")
            _uiState.update {
                it.copy(appUpdateDownloadState = AppUpdateDownloadState.Error(reason))
            }
        }
    }

    private fun syncGeoFilesInternal(
        rulesOverride: com.example.model.GeoRoutingRules?,
        onlyOutdatedOrMissing: Boolean
    ) {
        if (_uiState.value.isUpdatingGeoFiles) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUpdatingGeoFiles = true,
                    geoStatusMessage = null,
                    isGeoStatusError = false
                )
            }
            val result = geoFilesRepository.syncAndUpdateActiveGeoFiles(
                rulesOverride = rulesOverride,
                onlyOutdatedOrMissing = onlyOutdatedOrMissing
            )
            val lCtx = localizedContext()
            result.onSuccess { updatedInfos ->
                val latestDisplay = updatedInfos.firstOrNull()?.publishedAtDisplay
                if (updatedInfos.isNotEmpty()) {
                    AppLogStore.info("GEO", "Geo files updated: ${updatedInfos.size} pack(s)")
                }
                val msg = if (latestDisplay != null) {
                    lCtx.getString(R.string.msg_geo_updated, latestDisplay)
                } else {
                    lCtx.getString(R.string.settings_geo_update_button_none)
                }
                _uiState.update {
                    it.copy(
                        isUpdatingGeoFiles = false,
                        geoStatusMessage = if (updatedInfos.isNotEmpty()) msg else null,
                        isGeoStatusError = false,
                        actionMessage = if (updatedInfos.isNotEmpty()) msg else it.actionMessage,
                        isActionSuccess = if (updatedInfos.isNotEmpty()) true else it.isActionSuccess
                    )
                }
            }.onFailure { err ->
                val reason = localizeRepositoryError(err, lCtx)
                AppLogStore.error("GEO", "Geo update failed: $reason")
                val msg = lCtx.getString(R.string.error_geo_update_failed, reason)
                _uiState.update {
                    it.copy(
                        isUpdatingGeoFiles = false,
                        geoStatusMessage = msg,
                        isGeoStatusError = true,
                        actionMessage = msg,
                        isActionSuccess = false
                    )
                }
            }
        }
    }

    fun cancelAllTests() {
        testAllJob?.cancel()
        testAllJob = null
        priorityCheckJob?.cancel()
        priorityCheckJob = null
        singleTestJobs.values.forEach { it.cancel() }
        singleTestJobs.clear()
        _uiState.update { state ->
            val cleaned = state.latencies.mapValues { (_, v) ->
                if (v is LatencyResult.Testing) LatencyResult.Idle else v
            }
            state.copy(
                isTestingAll = false,
                testingProgressCount = 0,
                testingTotalCount = 0,
                testingWorkingCount = 0,
                testingBrokenCount = 0,
                latencies = cleaned
            )
        }
    }

    fun selectServer(server: ServerConfig) {
        _uiState.update {
            it.copy(
                selectedServerId = server.id,
                actionMessage = null,
                connectivityIssue = ConnectivityIssue.NONE
            )
        }
        viewModelScope.launch {
            repository.saveSelectedServerId(server.id)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectProtocolFilter(protocol: VpnProtocol?) {
        _uiState.update { state ->
            val nextProtocol = if (protocol == null || state.protocolFilter == protocol) null else protocol
            sanitizeFilters(state.copy(protocolFilter = nextProtocol))
        }
    }

    fun selectCountryFilter(country: String?) {
        _uiState.update { state ->
            val nextCountry = if (country == null || state.countryFilter == country) null else country
            sanitizeFilters(state.copy(countryFilter = nextCountry))
        }
    }

    fun setAutoUpdateFrequency(frequency: AutoUpdateFrequency) {
        _uiState.update { it.copy(updateFrequency = frequency) }
        viewModelScope.launch {
            repository.saveAutoUpdateFrequency(frequency)
        }
        if (frequency == AutoUpdateFrequency.AUTO_HOURLY) {
            stopAutoRefreshLoop()
            startAutoRefreshLoop()
        } else {
            stopAutoRefreshLoop()
        }
    }

    fun setUpdateWifiOnly(wifiOnly: Boolean) {
        _uiState.update { it.copy(updateWifiOnly = wifiOnly) }
        viewModelScope.launch {
            repository.saveAutoUpdateWifiOnly(wifiOnly)
        }
    }

    fun setAutoTestAfterUpdate(enabled: Boolean) {
        _uiState.update { it.copy(autoTestAfterUpdate = enabled) }
        viewModelScope.launch {
            repository.saveAutoTestAfterUpdate(enabled)
        }
    }

    fun setConcurrentTestsCount(count: Int) {
        val clamped = count.coerceIn(
            ServerLatencyTester.MIN_CONCURRENT_TESTS,
            ServerLatencyTester.MAX_CONCURRENT_TESTS
        )
        _uiState.update { it.copy(concurrentTestsCount = clamped) }
        viewModelScope.launch {
            repository.saveConcurrentTestsCount(clamped)
        }
    }

    fun setRemoveDeadConnectedConfig(enabled: Boolean) {
        _uiState.update { it.copy(removeDeadConnectedConfig = enabled) }
        viewModelScope.launch {
            repository.saveRemoveDeadConnected(enabled)
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        isThemeModeLoaded = true
        AppLogStore.info("THEME", "Theme changed to ${mode.name}")
        _uiState.update { it.copy(themeMode = mode) }
        val appContext = getApplication<Application>()
        viewModelScope.launch {
            repository.saveThemeMode(mode)
            com.example.vpn.VpnToggleWidgetProvider.updateAll(appContext)
        }
    }

    fun setTransparentBackground(enabled: Boolean) {
        AppLogStore.info("THEME", "Transparent background changed to $enabled")
        _uiState.update { it.copy(transparentBackground = enabled) }
        viewModelScope.launch {
            repository.saveTransparentBackground(enabled)
        }
    }

    /**
     * Switches the launcher activity-alias once the app leaves the foreground
     * so changing themes never closes the app mid-session.
     */
    fun applyPendingLauncherIcon() {
        if (!isThemeModeLoaded) return
        val appContext = getApplication<Application>()
        LauncherIconManager.applyForTheme(appContext, _uiState.value.themeMode)
    }

    fun setAppLanguage(language: AppLanguage) {
        AppLogStore.info("LANG", "Language changed to ${language.code}")
        _uiState.update { it.copy(appLanguage = language) }
        val appContext = getApplication<Application>()
        viewModelScope.launch {
            repository.saveAppLanguage(language)
            com.example.vpn.VpnToggleWidgetProvider.updateAll(appContext)
        }
    }

    fun setAutoSwitchOnFailure(enabled: Boolean) {
        val lCtx = localizedContext()
        val hadKillSwitch = enabled && _uiState.value.killSwitchEnabled
        _uiState.update {
            it.copy(
                autoSwitchOnFailure = enabled,
                killSwitchEnabled = if (enabled) false else it.killSwitchEnabled,
                killSwitchConflictMessage = if (!enabled) null else it.killSwitchConflictMessage,
                actionMessage = if (hadKillSwitch) {
                    lCtx.getString(R.string.settings_autoswitch_disabled_for_killswitch)
                } else {
                    it.actionMessage
                },
                isActionSuccess = if (hadKillSwitch) false else it.isActionSuccess
            )
        }
        viewModelScope.launch {
            repository.saveAutoSwitchOnFailure(enabled)
            if (hadKillSwitch) {
                repository.saveKillSwitchEnabled(false)
            }
        }
    }

    fun setAutoBestServerEnabled(enabled: Boolean) {
        _uiState.update { it.copy(autoBestServerEnabled = enabled) }
        viewModelScope.launch {
            repository.saveAutoBestServerEnabled(enabled)
        }
    }

    fun setAutoBestServerMetric(metric: com.example.model.AutoBestServerMetric) {
        _uiState.update { state ->
            val sorted = arrangeServers(
                servers = state.servers,
                pinnedServerId = activeConnectionServer()?.id ?: state.selectedServerId,
                latencies = state.latencies,
                sortByLatency = state.isSortedByLatency,
                metric = metric
            )
            sanitizeFilters(
                state.copy(
                    autoBestServerMetric = metric,
                    servers = sorted
                )
            )
        }
        viewModelScope.launch {
            repository.saveAutoBestServerMetric(metric)
        }
    }

    fun setVpnCoreMode(mode: com.example.model.VpnCoreMode) {
        _uiState.update { it.copy(vpnCoreMode = mode) }
        viewModelScope.launch {
            repository.saveVpnCoreMode(mode)
        }
    }

    private var bypassDomainsReconnectJob: Job? = null

    fun addBypassDomains(domains: List<String>) {
        val cleaned = domains
            .mapNotNull(com.example.model.DomainBypassHelper::normalizeDomain)
            .distinct()
        if (cleaned.isEmpty()) return
        val updated = (_uiState.value.bypassDomains + cleaned).distinct()
        if (updated == _uiState.value.bypassDomains) return
        applyBypassDomainsUpdate(updated)
    }

    fun removeBypassDomain(domain: String) {
        val updated = _uiState.value.bypassDomains.filterNot { it.equals(domain, ignoreCase = true) }
        if (updated == _uiState.value.bypassDomains) return
        applyBypassDomainsUpdate(updated)
    }

    fun clearBypassDomains() {
        if (_uiState.value.bypassDomains.isEmpty()) return
        applyBypassDomainsUpdate(emptyList())
    }

    private fun applyBypassDomainsUpdate(updated: List<String>) {
        _uiState.update { it.copy(bypassDomains = updated) }
        viewModelScope.launch {
            repository.saveBypassDomains(updated)
            scheduleBypassDomainsReconnectIfConnected()
        }
    }

    private fun scheduleBypassDomainsReconnectIfConnected() {
        val connected = _uiState.value.connectionState as? VpnConnectionState.Connected ?: return
        val server = connected.server
        bypassDomainsReconnectJob?.cancel()
        bypassDomainsReconnectJob = viewModelScope.launch {
            delay(600L)
            val stillConnected = _uiState.value.connectionState as? VpnConnectionState.Connected ?: return@launch
            if (stillConnected.server.id != server.id) return@launch
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(
                    getApplication(),
                    com.example.vpn.VpnTunnelService.createConnectIntent(
                        context = getApplication(),
                        server = server
                    )
                )
            }
        }
    }

    fun setKillSwitchEnabled(enabled: Boolean) {
        val state = _uiState.value
        val lCtx = localizedContext()
        if (enabled && state.autoSwitchOnFailure) {
            _uiState.update {
                it.copy(
                    killSwitchEnabled = false,
                    killSwitchConflictMessage = lCtx.getString(R.string.settings_kill_switch_autoswitch_conflict)
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                killSwitchEnabled = enabled,
                killSwitchConflictMessage = null
            )
        }
        viewModelScope.launch {
            repository.saveKillSwitchEnabled(enabled)
        }
    }

    fun clearKillSwitchConflictMessage() {
        _uiState.update { it.copy(killSwitchConflictMessage = null) }
    }

    fun refreshMockLocationStatus() {
        val granted = com.example.vpn.FakeGpsController.isMockLocationAppSelected(getApplication())
        _uiState.update { it.copy(isMockLocationGranted = granted) }
        if (granted && _uiState.value.fakeGpsEnabled && _uiState.value.connectionState is VpnConnectionState.Connected) {
            runCatching {
                getApplication<Application>().startService(
                    com.example.vpn.VpnTunnelService.createSyncFakeGpsIntent(getApplication())
                )
            }
        }
    }

    fun setFakeGpsEnabled(enabled: Boolean) {
        val granted = com.example.vpn.FakeGpsController.isMockLocationAppSelected(getApplication())
        _uiState.update {
            it.copy(
                fakeGpsEnabled = enabled,
                isMockLocationGranted = granted,
                fakeGpsStatus = if (!enabled) com.example.vpn.FakeGpsStatus.Inactive else it.fakeGpsStatus
            )
        }
        viewModelScope.launch {
            repository.saveFakeGpsEnabled(enabled)
            if (_uiState.value.connectionState is VpnConnectionState.Connected) {
                runCatching {
                    getApplication<Application>().startService(
                        com.example.vpn.VpnTunnelService.createSyncFakeGpsIntent(getApplication())
                    )
                }
            } else if (!enabled) {
                com.example.vpn.FakeGpsController.clearMockLocation(getApplication())
            }
        }
    }

    fun setPinCode(newPin: String): Boolean {
        if (!PinSecurityManager.isValidPinFormat(newPin)) return false
        val hash = PinSecurityManager.hashPin(newPin)
        currentPinHash = hash
        _uiState.update {
            it.copy(
                isPinEnabled = true,
                isAppUnlocked = true,
                isPinStateResolved = true
            )
        }
        viewModelScope.launch {
            repository.savePinHash(hash)
        }
        return true
    }

    fun changePinCode(currentPin: String, newPin: String): Boolean {
        if (!PinSecurityManager.verifyPin(currentPin, currentPinHash)) return false
        return setPinCode(newPin)
    }

    fun removePinCode(currentPin: String): Boolean {
        if (!PinSecurityManager.verifyPin(currentPin, currentPinHash)) return false
        currentPinHash = null
        _uiState.update {
            it.copy(
                isPinEnabled = false,
                isBiometricEnabled = false,
                isAppUnlocked = true,
                isPinStateResolved = true
            )
        }
        viewModelScope.launch {
            repository.clearPinHash()
        }
        return true
    }

    fun setBiometricUnlockEnabled(enabled: Boolean) {
        val allowed = enabled && _uiState.value.isPinEnabled &&
            BiometricAuthHelper.canAuthenticateWithBiometric(getApplication())
        _uiState.update {
            it.copy(
                isBiometricEnabled = allowed,
                isBiometricAvailable = BiometricAuthHelper.canAuthenticateWithBiometric(getApplication())
            )
        }
        viewModelScope.launch {
            repository.saveBiometricUnlockEnabled(allowed)
        }
    }

    fun verifyAndUnlockPin(pin: String): Boolean {
        val ok = PinSecurityManager.verifyPin(pin, currentPinHash)
        if (ok) {
            _uiState.update { it.copy(isAppUnlocked = true) }
            maybeCheckAppUpdateAfterEntry()
        }
        return ok
    }

    fun unlockWithBiometric() {
        if (!_uiState.value.isPinEnabled || !_uiState.value.isBiometricEnabled) return
        _uiState.update { it.copy(isAppUnlocked = true) }
        maybeCheckAppUpdateAfterEntry()
    }

    fun lockAppIfPinEnabled() {
        if (_uiState.value.isPinEnabled) {
            _uiState.update { it.copy(isAppUnlocked = false) }
        }
    }

    fun checkConnectivityForConnect(): ConnectivityIssue {
        val issue = NetworkStatusHelper.checkConnectivity(getApplication())
        _uiState.update { it.copy(connectivityIssue = issue) }
        return issue
    }

    fun clearConnectivityIssue() {
        if (_uiState.value.connectivityIssue != ConnectivityIssue.NONE) {
            _uiState.update { it.copy(connectivityIssue = ConnectivityIssue.NONE) }
        }
    }

    fun resolveConnectionPair(explicitServer: ServerConfig? = null): ServerConfig? {
        val state = _uiState.value
        return explicitServer ?: state.selectedServer
    }

    fun setPendingConnectionServer(server: ServerConfig) {
        _uiState.update { it.copy(pendingConnectionServerUri = server.rawUri) }
    }

    fun clearPendingConnectionServer() {
        _uiState.update { it.copy(pendingConnectionServerUri = null) }
    }

    fun setAwaitingSystemConsent(awaiting: Boolean) {
        _uiState.update { it.copy(awaitingSystemConsent = awaiting) }
    }

    fun resolvePendingConnectionServer(): ServerConfig? {
        val uri = _uiState.value.pendingConnectionServerUri ?: return null
        return _uiState.value.servers.firstOrNull { it.rawUri == uri }
            ?: _uiState.value.visibleServers.firstOrNull { it.rawUri == uri }
    }

    fun toggleExcludedCountry(countryCode: String) {
        val code = countryCode.trim().uppercase(Locale.ROOT)
        if (code.length != 2) return
        val updated = _uiState.value.excludedCountryCodes.toMutableSet().apply {
            if (!add(code)) remove(code)
        }.toSet()
        _uiState.update { state ->
            applyExclusionFilterToState(state, updated)
        }
        viewModelScope.launch {
            repository.saveExcludedCountries(updated)
        }
    }

    fun clearExcludedCountries() {
        _uiState.update { state ->
            applyExclusionFilterToState(state, emptySet())
        }
        viewModelScope.launch {
            repository.saveExcludedCountries(emptySet())
        }
    }

    private fun applyExclusionFilterToState(
        state: MainUiState,
        excluded: Set<String>
    ): MainUiState {
        if (allLoadedServers.isEmpty() && state.servers.isNotEmpty()) {
            allLoadedServers = state.servers
        }
        val fullBase = allLoadedServers.ifEmpty { state.servers }
        if (excluded == state.excludedCountryCodes && state.servers.isNotEmpty()) {
            return state
        }
        val currentIds = state.servers.mapTo(HashSet()) { it.id }
        val orderPreservedBase = if (state.servers.isNotEmpty()) {
            state.servers + fullBase.filter { it.id !in currentIds }
        } else {
            fullBase
        }
        val visible = CountryResolver.filterOutExcludedCountries(
            servers = orderPreservedBase,
            hostCountryCache = hostCountryCache,
            excludedCountryCodes = excluded
        )
        val activeId = activeConnectionServer()?.id?.takeIf { id -> visible.any { it.id == id } }
        val pinnedId = activeId
            ?: if (state.isSortedByLatency) {
                null
            } else {
                state.lastConnectedServerId?.takeIf { id -> visible.any { it.id == id } }
            }
        val arrangedVisible = if (pinnedId != null && visible.firstOrNull()?.id == pinnedId && !state.isSortedByLatency) {
            visible
        } else {
            arrangeServers(
                servers = visible,
                pinnedServerId = pinnedId,
                latencies = state.latencies,
                sortByLatency = state.isSortedByLatency
            )
        }
        val nextSelectedId = state.selectedServerId?.takeIf { id -> arrangedVisible.any { it.id == id } }
            ?: pinnedId
            ?: arrangedVisible.firstOrNull()?.id

        return sanitizeFilters(
            state.copy(
                servers = arrangedVisible,
                selectedServerId = nextSelectedId,
                excludedCountryCodes = excluded,
                availableExclusionCountries = buildAvailableExclusionCountries(
                    servers = fullBase,
                    hostCountryCache = hostCountryCache,
                    excludedCountryCodes = excluded,
                    language = state.appLanguage
                )
            )
        )
    }

    fun loadInstalledApps(forceReload: Boolean = false) {
        val current = _uiState.value
        if (current.isLoadingApps) return
        if (!forceReload && current.installedApps.isNotEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val apps = runCatching { installedAppsRepository.loadInstalledApps() }
                .getOrDefault(emptyList())
            _uiState.update { it.copy(installedApps = apps, isLoadingApps = false) }
        }
    }

    fun setVpnRoutingMode(mode: VpnAppRoutingMode) {
        _uiState.update { it.copy(routingMode = mode) }
        viewModelScope.launch {
            repository.saveVpnRoutingMode(mode)
        }
        if (mode == VpnAppRoutingMode.SELECTED_APPS) {
            loadInstalledApps()
        }
    }

    fun toggleAppPackage(packageName: String) {
        val updated = _uiState.value.allowedPackages.toMutableSet().apply {
            if (!add(packageName)) {
                remove(packageName)
            }
        }
        _uiState.update { it.copy(allowedPackages = updated) }
        viewModelScope.launch {
            repository.saveAllowedPackages(updated)
        }
    }

    fun selectAllInstalledApps() {
        val allPackages = _uiState.value.installedApps.map { it.packageName }.toSet()
        _uiState.update { it.copy(allowedPackages = allPackages) }
        viewModelScope.launch {
            repository.saveAllowedPackages(allPackages)
        }
    }

    fun clearSelectedAppPackages() {
        _uiState.update { it.copy(allowedPackages = emptySet()) }
        viewModelScope.launch {
            repository.saveAllowedPackages(emptySet())
        }
    }

    fun updateAppSearchQuery(query: String) {
        _uiState.update { it.copy(appSearchQuery = query) }
    }

    fun onNoAppsSelectedForVpn() {
        val lCtx = localizedContext()
        _uiState.update {
            it.copy(
                actionMessage = lCtx.getString(R.string.error_no_apps_selected),
                isActionSuccess = false
            )
        }
    }

    fun onVpnPermissionDenied() {
        val lCtx = localizedContext()
        _uiState.update {
            it.copy(
                actionMessage = lCtx.getString(R.string.error_vpn_permission_denied),
                isActionSuccess = false
            )
        }
    }

    fun onNoServerSelected() {
        val lCtx = localizedContext()
        _uiState.update {
            it.copy(
                actionMessage = lCtx.getString(R.string.error_no_server_selected),
                isActionSuccess = false
            )
        }
    }

    fun onLinkOpenFailed() {
        val lCtx = localizedContext()
        _uiState.update {
            it.copy(
                actionMessage = lCtx.getString(R.string.error_cannot_open_link),
                isActionSuccess = false
            )
        }
    }

    fun clearActionMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }

    fun dismissFetchError() {
        _uiState.update { it.copy(fetchError = null) }
    }

    private fun sanitizeFilters(state: MainUiState): MainUiState {
        val visible = state.visibleServers
        val validProtocol = state.protocolFilter?.takeIf { proto ->
            visible.any { it.protocol == proto }
        }
        val scopedForCountry = if (validProtocol == null) {
            visible
        } else {
            visible.filter { it.protocol == validProtocol }
        }
        val validCountry = state.countryFilter?.takeIf { country ->
            scopedForCountry.any { it.name == country }
        }
        return if (validProtocol == state.protocolFilter && validCountry == state.countryFilter) {
            state
        } else {
            state.copy(protocolFilter = validProtocol, countryFilter = validCountry)
        }
    }

    private fun activeConnectionServer(): ServerConfig? {
        return when (val cs = _uiState.value.connectionState) {
            is VpnConnectionState.Connected -> cs.server
            is VpnConnectionState.Connecting -> cs.server
            else -> null
        }
    }

    private fun resolveMatchingServerId(
        servers: List<ServerConfig>,
        preferredId: String?,
        preferredUri: String?
    ): String? {
        if (preferredId != null && servers.any { it.id == preferredId }) {
            return preferredId
        }
        if (!preferredUri.isNullOrBlank()) {
            val byUri = servers.firstOrNull { it.rawUri == preferredUri }
            if (byUri != null) return byUri.id
        }
        return null
    }
}
