package com.example.data

import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.AutoUpdateFrequency
import com.example.model.LatencyResult
import com.example.model.ServerConfig
import com.example.model.SubscriptionParseResult
import com.example.model.SubscriptionUpdatePreferences
import com.example.model.VpnAppRoutingMode
import com.example.parser.ShareLinkParser
import com.example.xray.ServerLatencyTester
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private val Context.vpnPrefsDataStore by preferencesDataStore(name = "vmerge_vpn_prefs")

data class CachedSubscription(
    val rawText: String,
    val lastUpdatedMs: Long,
    val selectedServerId: String?,
    val lastConnectedServerId: String? = null,
    val lastConnectedRawUri: String? = null,
    val repoUpdatedAtText: String? = null,
    val countryCache: Map<String, String> = emptyMap(),
    val countryCacheVersion: Int = SubscriptionRepository.COUNTRY_CACHE_VERSION,
    val latencyCache: Map<String, Long> = emptyMap(),
    val speedCache: Map<String, Double> = emptyMap()
)

data class VpnRoutingPreferences(
    val mode: VpnAppRoutingMode = VpnAppRoutingMode.ALL_APPS,
    val allowedPackages: Set<String> = emptySet()
)

class SubscriptionRepository(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        const val SUBSCRIPTION_URL =
            "https://raw.githubusercontent.com/A-N-D-R-404/V-Merge.github.io/refs/heads/main/scripts/sources.txt"
        const val COUNTRY_CACHE_VERSION = 2
        const val MAX_EMPTY_SUB_RETRIES = 5
        private const val MAX_CONCURRENT_SOURCE_FETCHES = 6
        val EMPTY_SUB_BACKOFF_DELAYS_MS = longArrayOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L)

        internal fun emptySubBackoffDelayMs(attemptIndex: Int): Long {
            val safeIdx = attemptIndex.coerceAtLeast(0)
            return EMPTY_SUB_BACKOFF_DELAYS_MS.getOrElse(safeIdx) { EMPTY_SUB_BACKOFF_DELAYS_MS.last() }
        }

        internal fun parseSourceUrls(
            rawText: String,
            excludeUrl: String? = null
        ): List<String> = extractSourceUrlsAndRemaining(rawText, excludeUrl).first

        internal fun extractSourceUrlsAndRemaining(
            rawText: String,
            excludeUrl: String? = null
        ): Pair<List<String>, String> {
            val normalizedExclude = excludeUrl?.trim()?.toHttpUrlOrNull()
                ?.newBuilder()?.fragment(null)?.build()?.toString()
                ?: excludeUrl?.trim()
            val urls = linkedSetOf<String>()
            val remaining = mutableListOf<String>()

            rawText.trimStart('\uFEFF').lines().forEach { rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty() ||
                    trimmed.startsWith("//") ||
                    trimmed.startsWith(";")
                ) {
                    return@forEach
                }
                if (trimmed.startsWith("#")) {
                    remaining.add(rawLine)
                    return@forEach
                }

                val candidate = trimmed
                    .replace(Regex("""\s+(#|//|;).*$"""), "")
                    .trim()
                val isHttpScheme = candidate.startsWith("https://", ignoreCase = true) ||
                    candidate.startsWith("http://", ignoreCase = true)
                val authority = if (isHttpScheme) {
                    candidate.substringAfter("://").substringBefore('/').substringBefore('?')
                } else {
                    ""
                }
                val parsedUrl = if (isHttpScheme && !authority.contains('@')) {
                    candidate.toHttpUrlOrNull()
                } else {
                    null
                }

                if (parsedUrl != null) {
                    val normalizedUrl = parsedUrl.newBuilder().fragment(null).build().toString()
                    if (normalizedExclude == null || normalizedUrl != normalizedExclude) {
                        urls.add(normalizedUrl)
                    }
                } else {
                    remaining.add(rawLine)
                }
            }

            return urls.toList() to remaining.joinToString("\n")
        }

        private val KEY_CACHED_RAW_TEXT = stringPreferencesKey("cached_raw_text")
        private val KEY_LAST_UPDATED_MS = longPreferencesKey("last_updated_ms")
        private val KEY_SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
        private val KEY_LAST_CONNECTED_SERVER_ID = stringPreferencesKey("last_connected_server_id")
        private val KEY_LAST_CONNECTED_RAW_URI = stringPreferencesKey("last_connected_raw_uri")
        private val KEY_REPO_UPDATED_AT = stringPreferencesKey("repo_updated_at")
        private val KEY_ROUTING_MODE = stringPreferencesKey("vpn_routing_mode")
        private val KEY_ALLOWED_PACKAGES = stringSetPreferencesKey("vpn_allowed_packages")
        private val KEY_UPDATE_FREQUENCY = stringPreferencesKey("auto_update_frequency")
        private val KEY_UPDATE_WIFI_ONLY = booleanPreferencesKey("auto_update_wifi_only")
        private val KEY_AUTO_TEST_AFTER_UPDATE = booleanPreferencesKey("auto_test_after_update")
        private val KEY_THEME_MODE = stringPreferencesKey("app_theme_mode")
        private val KEY_TRANSPARENT_BACKGROUND = booleanPreferencesKey("transparent_background")
        private val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
        private val KEY_COUNTRY_CACHE_JSON = stringPreferencesKey("host_country_cache_json")
        private val KEY_COUNTRY_CACHE_VERSION = intPreferencesKey("host_country_cache_version")
        private val KEY_CONCURRENT_TESTS_COUNT = intPreferencesKey("concurrent_tests_count")
        private val KEY_EXCLUDED_COUNTRIES = stringSetPreferencesKey("excluded_country_codes")
        private val KEY_AUTO_SWITCH_ON_FAILURE = booleanPreferencesKey("auto_switch_on_failure")
        private val KEY_AUTO_BEST_SERVER_ENABLED = booleanPreferencesKey("auto_best_server_enabled")
        private val KEY_AUTO_BEST_SERVER_METRIC = stringPreferencesKey("auto_best_server_metric")
        private val KEY_KILL_SWITCH_ENABLED = booleanPreferencesKey("kill_switch_enabled")
        private val KEY_PIN_SALT_HASH = stringPreferencesKey("app_pin_salt_hash")
        private val KEY_BIOMETRIC_UNLOCK_ENABLED = booleanPreferencesKey("biometric_unlock_enabled")
        private val KEY_PING_CHECK_URL = stringPreferencesKey("ping_check_url")
        private val KEY_REMOVE_DEAD_CONNECTED = booleanPreferencesKey("remove_dead_connected_config")
        private val KEY_USER_AGREEMENT_ACCEPTED = booleanPreferencesKey("user_agreement_accepted")
        private val KEY_LATENCY_CACHE_JSON = stringPreferencesKey("server_latency_cache_json")
        private val KEY_RU_RESTRICTION_MONITOR_ENABLED = booleanPreferencesKey("ru_restriction_monitor_enabled")
        private val KEY_VPN_CORE_MODE = stringPreferencesKey("vpn_core_mode")
        private val KEY_FAKE_GPS_ENABLED = booleanPreferencesKey("fake_gps_enabled")
        private val KEY_BYPASS_DOMAINS_JSON = stringPreferencesKey("vpn_bypass_domains_json")

        private fun defaultOkHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(25, TimeUnit.SECONDS)
                .build()

        fun createLocalizedContext(
            base: Context,
            language: AppLanguage,
            baseConfiguration: Configuration = base.resources.configuration
        ): Context {
            val locale = Locale(language.code)
            val config = Configuration(baseConfiguration)
            config.setLocale(locale)
            return base.createConfigurationContext(config)
        }

        private fun decodeCountryCache(rawJson: String?): Map<String, String> {
            if (rawJson.isNullOrBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(rawJson)
                buildMap {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val value = obj.optString(key, "").trim()
                        if (key.isNotBlank() && value.isNotBlank()) {
                            put(key, value)
                        }
                    }
                }
            }.getOrDefault(emptyMap())
        }

        internal fun decodeLatencyCacheEntries(rawJson: String?): Pair<Map<String, Long>, Map<String, Double>> {
            if (rawJson.isNullOrBlank()) return emptyMap<String, Long>() to emptyMap()
            return runCatching {
                val obj = JSONObject(rawJson)
                val latencies = LinkedHashMap<String, Long>()
                val speeds = LinkedHashMap<String, Double>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key.isBlank()) continue
                    val nested = obj.optJSONObject(key)
                    if (nested != null) {
                        val ms = nested.optLong("ms", -1L)
                        if (ms > 0L) {
                            latencies[key] = ms
                            val mbps = nested.optDouble("mbps", Double.NaN)
                            if (mbps.isFinite() && mbps > 0.0) {
                                speeds[key] = mbps
                            }
                        }
                    } else {
                        val value = obj.optLong(key, -1L)
                        if (value > 0L) {
                            latencies[key] = value
                        }
                    }
                }
                latencies to speeds
            }.getOrDefault(emptyMap<String, Long>() to emptyMap())
        }

        private fun decodeLatencyCache(rawJson: String?): Map<String, Long> =
            decodeLatencyCacheEntries(rawJson).first

        internal fun encodeLatencyCacheEntries(
            latencies: Map<String, Long>,
            speeds: Map<String, Double>
        ): String? {
            val obj = JSONObject()
            latencies.forEach { (id, ms) ->
                if (id.isNotBlank() && ms > 0L) {
                    val speed = speeds[id]?.takeIf { it.isFinite() && it > 0.0 }
                    if (speed != null) {
                        obj.put(id, JSONObject().apply {
                            put("ms", ms)
                            put("mbps", kotlin.math.round(speed * 10.0) / 10.0)
                        })
                    } else {
                        obj.put(id, ms)
                    }
                }
            }
            return if (obj.length() == 0) null else obj.toString()
        }
    }

    val cachedSubscriptionFlow: Flow<CachedSubscription> =
        context.vpnPrefsDataStore.data.map { prefs ->
            val (latCache, spdCache) = decodeLatencyCacheEntries(prefs[KEY_LATENCY_CACHE_JSON])
            CachedSubscription(
                rawText = prefs[KEY_CACHED_RAW_TEXT].orEmpty(),
                lastUpdatedMs = prefs[KEY_LAST_UPDATED_MS] ?: 0L,
                selectedServerId = prefs[KEY_SELECTED_SERVER_ID],
                lastConnectedServerId = prefs[KEY_LAST_CONNECTED_SERVER_ID],
                lastConnectedRawUri = prefs[KEY_LAST_CONNECTED_RAW_URI],
                repoUpdatedAtText = prefs[KEY_REPO_UPDATED_AT],
                countryCache = decodeCountryCache(prefs[KEY_COUNTRY_CACHE_JSON]),
                countryCacheVersion = prefs[KEY_COUNTRY_CACHE_VERSION] ?: 1,
                latencyCache = latCache,
                speedCache = spdCache
            )
        }

    val vpnRoutingFlow: Flow<VpnRoutingPreferences> =
        context.vpnPrefsDataStore.data.map { prefs ->
            val mode = when (prefs[KEY_ROUTING_MODE]) {
                VpnAppRoutingMode.SELECTED_APPS.name -> VpnAppRoutingMode.SELECTED_APPS
                else -> VpnAppRoutingMode.ALL_APPS
            }
            VpnRoutingPreferences(
                mode = mode,
                allowedPackages = prefs[KEY_ALLOWED_PACKAGES] ?: emptySet()
            )
        }.distinctUntilChanged()

    val updatePreferencesFlow: Flow<SubscriptionUpdatePreferences> =
        context.vpnPrefsDataStore.data.map { prefs ->
            val freq = when (prefs[KEY_UPDATE_FREQUENCY]) {
                AutoUpdateFrequency.AUTO_HOURLY.name,
                "ON_APP_START",
                "EVERY_6_HOURS",
                "EVERY_12_HOURS",
                "EVERY_24_HOURS" -> AutoUpdateFrequency.AUTO_HOURLY
                else -> AutoUpdateFrequency.MANUAL
            }
            SubscriptionUpdatePreferences(
                frequency = freq,
                wifiOnly = prefs[KEY_UPDATE_WIFI_ONLY] ?: false,
                autoTestAfterUpdate = prefs[KEY_AUTO_TEST_AFTER_UPDATE] ?: false
            )
        }.distinctUntilChanged()

    val themeModeFlow: Flow<AppThemeMode> =
        context.vpnPrefsDataStore.data.map { prefs ->
            when (prefs[KEY_THEME_MODE]) {
                AppThemeMode.LIGHT.name -> AppThemeMode.LIGHT
                AppThemeMode.DARK.name -> AppThemeMode.DARK
                else -> AppThemeMode.SYSTEM
            }
        }.distinctUntilChanged()

    val transparentBackgroundFlow: Flow<Boolean> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_TRANSPARENT_BACKGROUND] ?: true
        }.distinctUntilChanged()

    val appLanguageFlow: Flow<AppLanguage> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_APP_LANGUAGE]?.let { raw ->
                runCatching { AppLanguage.valueOf(raw) }.getOrNull()
            } ?: AppLanguage.systemDefault()
        }.distinctUntilChanged()

    val vpnCoreModeFlow: Flow<com.example.model.VpnCoreMode> =
        context.vpnPrefsDataStore.data.map { prefs ->
            com.example.model.VpnCoreMode.fromStorageKey(prefs[KEY_VPN_CORE_MODE])
        }.distinctUntilChanged()

    val concurrentTestsFlow: Flow<Int> =
        context.vpnPrefsDataStore.data.map { prefs ->
            (prefs[KEY_CONCURRENT_TESTS_COUNT] ?: ServerLatencyTester.DEFAULT_CONCURRENT_TESTS)
                .coerceIn(ServerLatencyTester.MIN_CONCURRENT_TESTS, ServerLatencyTester.MAX_CONCURRENT_TESTS)
        }.distinctUntilChanged()

    val excludedCountriesFlow: Flow<Set<String>> =
        context.vpnPrefsDataStore.data.map { prefs ->
            (prefs[KEY_EXCLUDED_COUNTRIES] ?: emptySet())
                .map { it.trim().uppercase(Locale.ROOT) }
                .filter { it.length == 2 }
                .toSet()
        }.distinctUntilChanged()

    val autoSwitchOnFailureFlow: Flow<Boolean> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_AUTO_SWITCH_ON_FAILURE] ?: false
        }.distinctUntilChanged()

    val autoBestServerEnabledFlow: Flow<Boolean> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_AUTO_BEST_SERVER_ENABLED] ?: false
        }.distinctUntilChanged()

    val autoBestServerMetricFlow: Flow<com.example.model.AutoBestServerMetric> =
        context.vpnPrefsDataStore.data.map { prefs ->
            com.example.model.AutoBestServerMetric.fromStorageKey(prefs[KEY_AUTO_BEST_SERVER_METRIC])
        }.distinctUntilChanged()

    val killSwitchEnabledFlow: Flow<Boolean> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_KILL_SWITCH_ENABLED] ?: false
        }.distinctUntilChanged()

    val pinHashFlow: Flow<String?> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_PIN_SALT_HASH]?.takeIf { PinSecurityManager.isPinConfigured(it) }
        }.distinctUntilChanged()

    val biometricUnlockEnabledFlow: Flow<Boolean> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_BIOMETRIC_UNLOCK_ENABLED] ?: false
        }.distinctUntilChanged()

    val fakeGpsEnabledFlow: Flow<Boolean> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_FAKE_GPS_ENABLED] ?: false
        }.distinctUntilChanged()

    val bypassDomainsFlow: Flow<List<String>> =
        context.vpnPrefsDataStore.data.map { prefs ->
            val raw = prefs[KEY_BYPASS_DOMAINS_JSON].orEmpty()
            if (raw.isBlank()) {
                emptyList()
            } else {
                runCatching {
                    val arr = org.json.JSONArray(raw)
                    buildList(arr.length()) {
                        for (i in 0 until arr.length()) {
                            val normalized = com.example.model.DomainBypassHelper.normalizeDomain(arr.optString(i, ""))
                            if (normalized != null && normalized !in this) {
                                add(normalized)
                            }
                        }
                    }
                }.getOrDefault(emptyList())
            }
        }.distinctUntilChanged()

    val pingCheckUrlFlow: Flow<String> =
        context.vpnPrefsDataStore.data.map { prefs ->
            val raw = prefs[KEY_PING_CHECK_URL]
            if (raw != null && ServerLatencyTester.isValidTestUrl(raw)) {
                ServerLatencyTester.normalizeTestUrl(raw)
            } else {
                ServerLatencyTester.DEFAULT_TEST_URL
            }
        }.distinctUntilChanged()

    val removeDeadConnectedFlow: Flow<Boolean> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_REMOVE_DEAD_CONNECTED] ?: true
        }.distinctUntilChanged()

    val userAgreementAcceptedFlow: Flow<Boolean> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_USER_AGREEMENT_ACCEPTED] ?: false
        }.distinctUntilChanged()

    val ruRestrictionMonitorEnabledFlow: Flow<Boolean> =
        context.vpnPrefsDataStore.data.map { prefs ->
            prefs[KEY_RU_RESTRICTION_MONITOR_ENABLED] ?: false
        }.distinctUntilChanged()

    private data class HttpBodyResult(
        val body: String,
        val lastModifiedHeader: String?
    )

    private fun fetchUrlBody(url: String, client: OkHttpClient = httpClient): HttpBodyResult {
        val request = Request.Builder()
            .url(url)
            .get()
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .build()

        val logTarget = AppLogStore.sanitizeExternalSources(url)
        return client.newCall(request).execute().use { response ->
            AppLogStore.info("SUB", "HTTP ${response.code} ${response.message.orEmpty().trim()} ($logTarget)".trim())
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val headerTime = response.header("Last-Modified") ?: response.header("Date")
            val body = response.body?.string().orEmpty()
            HttpBodyResult(body = body, lastModifiedHeader = headerTime)
        }
    }

    private data class SourceFetchOutcome(
        val url: String,
        val parsed: SubscriptionParseResult?,
        val lastModifiedHeader: String?,
        val error: Throwable?
    )

    suspend fun fetchAndParseSubscription(
        subscriptionUrl: String = SUBSCRIPTION_URL
    ): Result<SubscriptionParseResult> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceClient = httpClient.newBuilder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .callTimeout(18, TimeUnit.SECONDS)
                .build()

            val response = fetchUrlBody(subscriptionUrl, sourceClient)
            if (response.body.isBlank()) {
                throw IOException("Empty response from subscription source")
            }

            val visitedUrls = java.util.Collections.synchronizedSet(linkedSetOf(subscriptionUrl))
            val preparedTop = ShareLinkParser.prepareTextPayload(response.body)
            val isJsonPayload = preparedTop.trim().let { it.startsWith("{") || it.startsWith("[") }
            val (sourceUrls, remainingBody) = if (isJsonPayload) {
                emptyList<String>() to preparedTop
            } else {
                extractSourceUrlsAndRemaining(preparedTop, excludeUrl = subscriptionUrl)
            }

            val baseParsed = if (remainingBody.lines().any { line ->
                    val t = line.trim()
                    t.isNotEmpty() && !t.startsWith("#") && !t.startsWith("//") && !t.startsWith(";")
                } || sourceUrls.isEmpty()
            ) {
                parseBodyResolvingHappUrls(remainingBody, sourceClient, visitedUrls)
            } else {
                val commentRes = ShareLinkParser.parseSubscriptionText(remainingBody)
                SubscriptionParseResult(
                    servers = emptyList(),
                    errors = emptyList(),
                    ignoredCommentCount = commentRes.ignoredCommentCount,
                    repoUpdatedAtText = commentRes.repoUpdatedAtText,
                    headerComments = commentRes.headerComments
                )
            }

            val allServers = baseParsed.servers.toMutableList()
            val allErrors = baseParsed.errors.toMutableList()
            val allHeaders = baseParsed.headerComments.toMutableList()
            var totalComments = baseParsed.ignoredCommentCount
            var resolvedRepoUpdate = baseParsed.repoUpdatedAtText
            var latestSourceLastModified: String? = null

            if (sourceUrls.isNotEmpty()) {
                AppLogStore.info("SUB", "Loaded ${sourceUrls.size} source URLs from index")
                val semaphore = Semaphore(MAX_CONCURRENT_SOURCE_FETCHES)
                val outcomes = coroutineScope {
                    sourceUrls.map { srcUrl ->
                        async {
                            if (!visitedUrls.add(srcUrl)) {
                                return@async null
                            }
                            semaphore.withPermit {
                                runCatching {
                                    val srcResponse = fetchUrlBody(srcUrl, sourceClient)
                                    val parsedSource = if (srcResponse.body.isBlank()) {
                                        AppLogStore.warn("SUB", "Empty body from source (${AppLogStore.sanitizeExternalSources(srcUrl)})")
                                        SubscriptionParseResult(
                                            servers = emptyList(),
                                            errors = emptyList(),
                                            ignoredCommentCount = 0,
                                            repoUpdatedAtText = null,
                                            headerComments = emptyList()
                                        )
                                    } else {
                                        parseBodyResolvingHappUrls(srcResponse.body, sourceClient, visitedUrls)
                                    }
                                    SourceFetchOutcome(
                                        url = srcUrl,
                                        parsed = parsedSource,
                                        lastModifiedHeader = srcResponse.lastModifiedHeader,
                                        error = null
                                    )
                                }.getOrElse { err ->
                                    AppLogStore.warn("SUB", "Source failed (${AppLogStore.sanitizeExternalSources(srcUrl)}): ${err.message}")
                                    SourceFetchOutcome(
                                        url = srcUrl,
                                        parsed = null,
                                        lastModifiedHeader = null,
                                        error = err
                                    )
                                }
                            }
                        }
                    }.awaitAll().filterNotNull()
                }

                val succeededCount = outcomes.count { it.error == null }
                val firstFailure = outcomes.firstOrNull { it.error != null }?.error
                if (succeededCount == 0 && allServers.isEmpty() && firstFailure != null) {
                    throw firstFailure
                }

                for (outcome in outcomes) {
                    val parsedSrc = outcome.parsed ?: continue
                    allServers.addAll(parsedSrc.servers)
                    totalComments += parsedSrc.ignoredCommentCount
                    if (resolvedRepoUpdate.isNullOrBlank()) {
                        resolvedRepoUpdate = parsedSrc.repoUpdatedAtText
                    }
                    if (latestSourceLastModified.isNullOrBlank()) {
                        latestSourceLastModified = outcome.lastModifiedHeader
                    }
                    if (allHeaders.size < 12) {
                        allHeaders.addAll(parsedSrc.headerComments.take(12 - allHeaders.size))
                    }
                    if (allErrors.size < 25) {
                        allErrors.addAll(parsedSrc.errors.take(25 - allErrors.size))
                    }
                }
            }

            val finalServers = deduplicateServers(allServers)
            val finalRepoUpdate = resolvedRepoUpdate
                ?: formatHttpTimestamp(response.lastModifiedHeader)
                ?: formatHttpTimestamp(latestSourceLastModified)
            val now = System.currentTimeMillis()

            context.vpnPrefsDataStore.edit { prefs ->
                prefs[KEY_CACHED_RAW_TEXT] = finalServers.joinToString("\n") { it.rawUri }
                prefs[KEY_LAST_UPDATED_MS] = now
                if (!finalRepoUpdate.isNullOrBlank()) {
                    prefs[KEY_REPO_UPDATED_AT] = finalRepoUpdate
                }
            }

            SubscriptionParseResult(
                servers = finalServers,
                errors = allErrors.take(25),
                ignoredCommentCount = totalComments,
                repoUpdatedAtText = finalRepoUpdate,
                headerComments = allHeaders.take(12)
            )
        }
    }

    private fun dedupeKeyOf(server: ServerConfig): String =
        server.rawUri.substringBefore('#').trim()

    private fun deduplicateServers(servers: List<ServerConfig>): List<ServerConfig> {
        val deduplicatedMap = LinkedHashMap<String, ServerConfig>()
        servers.forEach { server ->
            val dedupeKey = dedupeKeyOf(server)
            if (dedupeKey.isNotEmpty() && !deduplicatedMap.containsKey(dedupeKey)) {
                deduplicatedMap[dedupeKey] = server
            }
        }
        return deduplicatedMap.values.toList()
    }

    private fun parseBodyResolvingHappUrls(
        rawBody: String,
        sourceClient: OkHttpClient,
        visitedUrls: MutableSet<String>
    ): SubscriptionParseResult {
        val prepared = ShareLinkParser.prepareTextPayload(rawBody)
        val trimmed = prepared.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return ShareLinkParser.parseSubscriptionText(prepared)
        }
        val nestedHappUrls = linkedSetOf<String>()
        val remainingLines = mutableListOf<String>()
        prepared.lines().forEach { line ->
            val unwrapped = ShareLinkParser.unwrapHappSubscriptionUrl(line)
            if (unwrapped != null) {
                nestedHappUrls.add(unwrapped)
            } else {
                remainingLines.add(line)
            }
        }
        val baseResult = if (remainingLines.any { it.isNotBlank() }) {
            ShareLinkParser.parseSubscriptionText(remainingLines.joinToString("\n"))
        } else {
            SubscriptionParseResult(
                servers = emptyList(),
                errors = emptyList(),
                ignoredCommentCount = 0,
                repoUpdatedAtText = null,
                headerComments = emptyList()
            )
        }
        if (nestedHappUrls.isEmpty()) return baseResult

        val allServers = baseResult.servers.toMutableList()
        val allErrors = baseResult.errors.toMutableList()
        val allHeaders = baseResult.headerComments.toMutableList()
        var totalComments = baseResult.ignoredCommentCount
        var repoUpdated = baseResult.repoUpdatedAtText

        for (nestedUrl in nestedHappUrls) {
            if (!visitedUrls.add(nestedUrl)) continue
            val nestedBody = runCatching { fetchUrlBody(nestedUrl, sourceClient).body }.getOrNull()
            if (!nestedBody.isNullOrBlank()) {
                val nestedParsed = parseBodyResolvingHappUrls(nestedBody, sourceClient, visitedUrls)
                allServers.addAll(nestedParsed.servers)
                totalComments += nestedParsed.ignoredCommentCount
                if (repoUpdated == null) repoUpdated = nestedParsed.repoUpdatedAtText
                if (allHeaders.size < 12) {
                    allHeaders.addAll(nestedParsed.headerComments.take(12 - allHeaders.size))
                }
                if (allErrors.size < 25) {
                    allErrors.addAll(nestedParsed.errors.take(25 - allErrors.size))
                }
            }
        }

        return SubscriptionParseResult(
            servers = allServers,
            errors = allErrors,
            ignoredCommentCount = totalComments,
            repoUpdatedAtText = repoUpdated,
            headerComments = allHeaders
        )
    }

    suspend fun saveCachedServers(
        servers: List<ServerConfig>,
        repoUpdatedAtText: String? = null
    ) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_CACHED_RAW_TEXT] = servers.joinToString("\n") { it.rawUri }
            prefs[KEY_LAST_UPDATED_MS] = System.currentTimeMillis()
            if (!repoUpdatedAtText.isNullOrBlank()) {
                prefs[KEY_REPO_UPDATED_AT] = repoUpdatedAtText
            }
        }
    }

    suspend fun saveSelectedServerId(serverId: String) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_SELECTED_SERVER_ID] = serverId
        }
    }

    suspend fun saveLastConnectedServer(server: ServerConfig) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_LAST_CONNECTED_SERVER_ID] = server.id
            prefs[KEY_LAST_CONNECTED_RAW_URI] = server.rawUri
            prefs[KEY_SELECTED_SERVER_ID] = server.id
        }
    }

    suspend fun saveVpnRoutingMode(mode: VpnAppRoutingMode) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_ROUTING_MODE] = mode.name
        }
    }

    suspend fun saveAllowedPackages(packages: Set<String>) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_ALLOWED_PACKAGES] = packages
        }
    }

    suspend fun saveAutoUpdateFrequency(frequency: AutoUpdateFrequency) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_UPDATE_FREQUENCY] = frequency.name
        }
    }

    suspend fun saveAutoUpdateWifiOnly(wifiOnly: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_UPDATE_WIFI_ONLY] = wifiOnly
        }
    }

    suspend fun saveAutoTestAfterUpdate(enabled: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_AUTO_TEST_AFTER_UPDATE] = enabled
        }
    }

    suspend fun saveThemeMode(mode: AppThemeMode) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun saveTransparentBackground(enabled: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_TRANSPARENT_BACKGROUND] = enabled
        }
    }

    suspend fun saveAppLanguage(language: AppLanguage) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_APP_LANGUAGE] = language.name
        }
    }

    suspend fun saveVpnCoreMode(mode: com.example.model.VpnCoreMode) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_VPN_CORE_MODE] = mode.storageKey
        }
    }

    suspend fun saveCountryCache(cache: Map<String, String>) {
        runCatching {
            val json = JSONObject(cache as Map<*, *>).toString()
            context.vpnPrefsDataStore.edit { prefs ->
                prefs[KEY_COUNTRY_CACHE_JSON] = json
                prefs[KEY_COUNTRY_CACHE_VERSION] = COUNTRY_CACHE_VERSION
            }
        }
    }

    suspend fun saveLatencyCache(latencies: Map<String, LatencyResult>) {
        runCatching {
            val numericEntries = LinkedHashMap<String, Long>()
            val speedEntries = LinkedHashMap<String, Double>()
            latencies.forEach { (serverId, result) ->
                if (serverId.isNotBlank() && result is LatencyResult.Success && result.latencyMs > 0L) {
                    numericEntries[serverId] = result.latencyMs
                    result.speedMbps?.takeIf { it.isFinite() && it > 0.0 }?.let {
                        speedEntries[serverId] = it
                    }
                }
            }
            val encoded = encodeLatencyCacheEntries(numericEntries, speedEntries)
            context.vpnPrefsDataStore.edit { prefs ->
                if (encoded == null) {
                    prefs.remove(KEY_LATENCY_CACHE_JSON)
                } else {
                    prefs[KEY_LATENCY_CACHE_JSON] = encoded
                }
            }
        }
    }

    suspend fun saveConcurrentTestsCount(count: Int) {
        val clamped = count.coerceIn(
            ServerLatencyTester.MIN_CONCURRENT_TESTS,
            ServerLatencyTester.MAX_CONCURRENT_TESTS
        )
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_CONCURRENT_TESTS_COUNT] = clamped
        }
    }

    suspend fun saveExcludedCountries(countryCodes: Set<String>) {
        val normalized = countryCodes
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.length == 2 }
            .toSet()
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_EXCLUDED_COUNTRIES] = normalized
        }
    }

    suspend fun saveAutoSwitchOnFailure(enabled: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_AUTO_SWITCH_ON_FAILURE] = enabled
        }
    }

    suspend fun saveAutoBestServerEnabled(enabled: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_AUTO_BEST_SERVER_ENABLED] = enabled
        }
    }

    suspend fun saveAutoBestServerMetric(metric: com.example.model.AutoBestServerMetric) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_AUTO_BEST_SERVER_METRIC] = metric.storageKey
        }
    }

    suspend fun saveKillSwitchEnabled(enabled: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_KILL_SWITCH_ENABLED] = enabled
        }
    }

    suspend fun savePinHash(pinSaltHash: String) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_PIN_SALT_HASH] = pinSaltHash
        }
    }

    suspend fun saveBiometricUnlockEnabled(enabled: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_BIOMETRIC_UNLOCK_ENABLED] = enabled
        }
    }

    suspend fun saveFakeGpsEnabled(enabled: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_FAKE_GPS_ENABLED] = enabled
        }
    }

    suspend fun saveBypassDomains(domains: List<String>) {
        val cleaned = domains
            .mapNotNull(com.example.model.DomainBypassHelper::normalizeDomain)
            .distinct()
        context.vpnPrefsDataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(KEY_BYPASS_DOMAINS_JSON)
            } else {
                prefs[KEY_BYPASS_DOMAINS_JSON] = org.json.JSONArray(cleaned).toString()
            }
        }
    }

    suspend fun clearPinHash() {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs.remove(KEY_PIN_SALT_HASH)
            prefs.remove(KEY_BIOMETRIC_UNLOCK_ENABLED)
        }
    }

    suspend fun savePingCheckUrl(url: String) {
        val normalized = ServerLatencyTester.normalizeTestUrl(url)
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_PING_CHECK_URL] = normalized
        }
    }

    suspend fun saveRemoveDeadConnected(enabled: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_REMOVE_DEAD_CONNECTED] = enabled
        }
    }

    suspend fun saveUserAgreementAccepted(accepted: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_USER_AGREEMENT_ACCEPTED] = accepted
        }
    }

    suspend fun saveRuRestrictionMonitorEnabled(enabled: Boolean) {
        context.vpnPrefsDataStore.edit { prefs ->
            prefs[KEY_RU_RESTRICTION_MONITOR_ENABLED] = enabled
        }
    }

    suspend fun removeServerFromCache(server: ServerConfig) {
        removeServersFromCache(listOf(server))
    }

    suspend fun removeServersFromCache(servers: List<ServerConfig>) {
        if (servers.isEmpty()) return
        val targetIds = servers.map { it.id }.toSet()
        val targetRawUris = servers.map { it.rawUri.trim() }.filter { it.isNotEmpty() }.toSet()
        val targetBaseUris = servers.map { it.rawUri.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toSet()
        context.vpnPrefsDataStore.edit { prefs ->
            val currentRaw = prefs[KEY_CACHED_RAW_TEXT].orEmpty()
            if (currentRaw.isNotBlank()) {
                prefs[KEY_CACHED_RAW_TEXT] = filterOutServers(currentRaw, targetIds, targetRawUris, targetBaseUris)
            }
            if (prefs[KEY_SELECTED_SERVER_ID] in targetIds) {
                prefs.remove(KEY_SELECTED_SERVER_ID)
            }
            if (prefs[KEY_LAST_CONNECTED_SERVER_ID] in targetIds ||
                prefs[KEY_LAST_CONNECTED_RAW_URI]?.trim() in targetRawUris
            ) {
                prefs.remove(KEY_LAST_CONNECTED_SERVER_ID)
                prefs.remove(KEY_LAST_CONNECTED_RAW_URI)
            }
            val currentLatencyJson = prefs[KEY_LATENCY_CACHE_JSON]
            if (!currentLatencyJson.isNullOrBlank()) {
                val (latEntries, spdEntries) = decodeLatencyCacheEntries(currentLatencyJson)
                val keptLat = latEntries.filterKeys { it !in targetIds }
                val keptSpd = spdEntries.filterKeys { it !in targetIds }
                val encoded = encodeLatencyCacheEntries(keptLat, keptSpd)
                if (encoded == null) {
                    prefs.remove(KEY_LATENCY_CACHE_JSON)
                } else {
                    prefs[KEY_LATENCY_CACHE_JSON] = encoded
                }
            }
        }
    }

    private fun filterOutServers(
        rawText: String,
        targetIds: Set<String>,
        targetRawUris: Set<String>,
        targetBaseUris: Set<String>
    ): String {
        val keptLines = rawText.lines().filter { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@filter false
            val matchesUri = trimmed in targetRawUris ||
                trimmed.substringBefore('#').trim() in targetBaseUris
            if (matchesUri) return@filter false
            val parsedId = runCatching { ShareLinkParser.parseLine(trimmed)?.id }.getOrNull()
            parsedId !in targetIds
        }
        return keptLines.joinToString("\n")
    }

    fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun formatHttpTimestamp(rawHeader: String?): String? {
        if (rawHeader.isNullOrBlank()) return null
        return runCatching {
            val parser = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.ENGLISH).apply {
                timeZone = TimeZone.getTimeZone("GMT")
            }
            val date = parser.parse(rawHeader.trim()) ?: return null
            SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(date)
        }.getOrNull()
    }
}