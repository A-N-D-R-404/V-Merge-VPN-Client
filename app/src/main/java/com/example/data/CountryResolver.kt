package com.example.data

import com.example.model.AppLanguage
import com.example.model.ServerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class CountryResolutionResult(
    val servers: List<ServerConfig>,
    val hostCountryCache: Map<String, String>
)

class CountryResolver(
    private val httpClient: OkHttpClient = defaultClient(),
    private val dnsLookup: suspend (String) -> String? = { host -> resolveHostToIp(host, httpClient) },
    private val geoJsBaseUrl: String = "https://get.geojs.io",
    private val countryIsBaseUrl: String = "https://api.country.is",
    private val ipWhoIsBaseUrl: String = "https://ipwho.is",
    private val ipInfoBaseUrl: String = "https://ipinfo.io"
) {
    companion object {
        private const val BATCH_SIZE = 20
        private const val STREAM_WAVE_SIZE = 12
        private const val DNS_TIMEOUT_MS = 2500L
        private const val MAX_CONCURRENT_DNS = 12
        private const val MAX_CONCURRENT_VERIFY = 8
        const val UNKNOWN_COUNTRY_CODE = "XX"
        const val UNKNOWN_COUNTRY_RU = "Страна не известна"
        const val UNKNOWN_COUNTRY_EN = "Unknown country"
        const val EXIT_CACHE_KEY_PREFIX = "exit:"

        fun exitCountryCacheKey(serverId: String): String =
            "$EXIT_CACHE_KEY_PREFIX${serverId.trim().lowercase(Locale.ROOT)}"

        private val DEFAULT_DOH_URLS = listOf(
            "https://cloudflare-dns.com/dns-query",
            "https://dns.google/resolve"
        )

        private val RUSSIAN_LOCALE = Locale("ru")
        private val ENGLISH_LOCALE = Locale.ENGLISH

        private val INVALID_REGION_CODES = setOf("XX", "ZZ", "T1", "A1", "A2", "EU", "AP", "O1")
        private val VALID_ISO_CODES: Set<String> by lazy {
            Locale.getISOCountries().toSet() + "XK"
        }

        private val SHORT_COUNTRY_NAMES_RU = mapOf(
            "AE" to "ОАЭ",
            "AL" to "Албания",
            "AM" to "Армения",
            "AR" to "Аргентина",
            "AT" to "Австрия",
            "AU" to "Австралия",
            "AZ" to "Азербайджан",
            "BA" to "Босния",
            "BE" to "Бельгия",
            "BG" to "Болгария",
            "BR" to "Бразилия",
            "BY" to "Беларусь",
            "CA" to "Канада",
            "CH" to "Швейцария",
            "CL" to "Чили",
            "CN" to "Китай",
            "CO" to "Колумбия",
            "CY" to "Кипр",
            "CZ" to "Чехия",
            "DE" to "Германия",
            "DK" to "Дания",
            "EE" to "Эстония",
            "EG" to "Египет",
            "ES" to "Испания",
            "FI" to "Финляндия",
            "FR" to "Франция",
            "GB" to "Великобритания",
            "GE" to "Грузия",
            "GR" to "Греция",
            "HK" to "Гонконг",
            "HR" to "Хорватия",
            "HU" to "Венгрия",
            "ID" to "Индонезия",
            "IE" to "Ирландия",
            "IL" to "Израиль",
            "IN" to "Индия",
            "IR" to "Иран",
            "IS" to "Исландия",
            "IT" to "Италия",
            "JP" to "Япония",
            "KG" to "Киргизия",
            "KR" to "Южная Корея",
            "KZ" to "Казахстан",
            "LT" to "Литва",
            "LU" to "Люксембург",
            "LV" to "Латвия",
            "MD" to "Молдова",
            "ME" to "Черногория",
            "MK" to "Северная Македония",
            "MO" to "Макао",
            "MX" to "Мексика",
            "MY" to "Малайзия",
            "NL" to "Нидерланды",
            "NO" to "Норвегия",
            "NZ" to "Новая Зеландия",
            "PA" to "Панама",
            "PH" to "Филиппины",
            "PL" to "Польша",
            "PR" to "Пуэрто-Рико",
            "PT" to "Португалия",
            "RO" to "Румыния",
            "RS" to "Сербия",
            "RU" to "Россия",
            "SE" to "Швеция",
            "SG" to "Сингапур",
            "SI" to "Словения",
            "SK" to "Словакия",
            "TH" to "Таиланд",
            "TJ" to "Таджикистан",
            "TM" to "Туркменистан",
            "TR" to "Турция",
            "TW" to "Тайвань",
            "UA" to "Украина",
            "US" to "США",
            "UZ" to "Узбекистан",
            "VN" to "Вьетнам",
            "XK" to "Косово",
            "ZA" to "ЮАР"
        )

        private val SHORT_COUNTRY_NAMES_EN = mapOf(
            "AE" to "UAE",
            "GB" to "United Kingdom",
            "US" to "United States",
            "KR" to "South Korea",
            "RU" to "Russia",
            "TW" to "Taiwan",
            "CZ" to "Czechia",
            "NL" to "Netherlands",
            "TR" to "Turkey",
            "XK" to "Kosovo"
        )

        private val RU_NAME_TO_CODE: Map<String, String> by lazy {
            buildMap {
                SHORT_COUNTRY_NAMES_RU.forEach { (code, name) ->
                    put(name.lowercase(RUSSIAN_LOCALE), code)
                }
                Locale.getISOCountries().forEach { code ->
                    val ruName = Locale("", code).getDisplayCountry(RUSSIAN_LOCALE).trim()
                    if (ruName.isNotBlank()) {
                        putIfAbsent(ruName.lowercase(RUSSIAN_LOCALE), code)
                    }
                }
            }
        }

        private val EN_NAME_TO_CODE: Map<String, String> by lazy {
            buildMap {
                SHORT_COUNTRY_NAMES_EN.forEach { (code, name) ->
                    put(name.lowercase(ENGLISH_LOCALE), code)
                }
                Locale.getISOCountries().forEach { code ->
                    val enName = Locale("", code).getDisplayCountry(ENGLISH_LOCALE).trim()
                    if (enName.isNotBlank()) {
                        putIfAbsent(enName.lowercase(ENGLISH_LOCALE), code)
                    }
                }
            }
        }

        private val IPV4_REGEX = Regex(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$"
        )

        private fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()

        fun unknownCountryName(language: AppLanguage): String =
            if (language == AppLanguage.RUSSIAN) UNKNOWN_COUNTRY_RU else UNKNOWN_COUNTRY_EN

        fun isUnknownCountryName(name: String): Boolean {
            val clean = name.trim()
            return clean.isBlank() ||
                clean == UNKNOWN_COUNTRY_RU ||
                clean == UNKNOWN_COUNTRY_EN ||
                clean == "Неизвестно"
        }

        internal fun isIpLiteral(host: String): Boolean {
            val clean = host.trim().trimStart('[').trimEnd(']')
            if (IPV4_REGEX.matches(clean)) return true
            return clean.contains(':') && runCatching { InetAddress.getByName(clean) }.isSuccess
        }

        private fun parseIpv4Octets(ip: String): IntArray? {
            if (!IPV4_REGEX.matches(ip)) return null
            val parts = ip.split('.')
            if (parts.size != 4) return null
            return IntArray(4) { i -> parts[i].toIntOrNull() ?: return null }
        }

        private fun isPublicIpv4Octets(a: Int, b: Int, c: Int): Boolean {
            return when {
                a == 0 -> false                                    // 0.0.0.0/8
                a == 10 -> false                                   // 10.0.0.0/8 private
                a == 100 && b in 64..127 -> false                  // 100.64.0.0/10 CGNAT
                a == 127 -> false                                  // 127.0.0.0/8 loopback
                a == 169 && b == 254 -> false                      // 169.254.0.0/16 link-local
                a == 172 && b in 16..31 -> false                   // 172.16.0.0/12 private
                a == 192 && b == 0 && c == 0 -> false              // 192.0.0.0/24 IETF protocol
                a == 192 && b == 0 && c == 2 -> false              // 192.0.2.0/24 TEST-NET-1
                a == 192 && b == 168 -> false                      // 192.168.0.0/16 private
                a == 198 && (b == 18 || b == 19) -> false          // 198.18.0.0/15 FakeDNS / benchmark
                a == 198 && b == 51 && c == 100 -> false           // 198.51.100.0/24 TEST-NET-2
                a == 203 && b == 0 && c == 113 -> false            // 203.0.113.0/24 TEST-NET-3
                a >= 224 -> false                                  // multicast & reserved
                else -> true
            }
        }

        internal fun isPublicIp(rawIp: String): Boolean {
            val clean = rawIp.trim().trimStart('[').trimEnd(']')
            if (clean.isBlank()) return false
            parseIpv4Octets(clean)?.let { octets ->
                return isPublicIpv4Octets(octets[0], octets[1], octets[2])
            }
            if (!clean.contains(':')) return false
            val addr = runCatching { InetAddress.getByName(clean) }.getOrNull() ?: return false
            if (addr.isAnyLocalAddress ||
                addr.isLoopbackAddress ||
                addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress ||
                addr.isMulticastAddress
            ) {
                return false
            }
            val bytes = addr.address ?: return false
            if (bytes.size == 4) {
                return isPublicIpv4Octets(
                    bytes[0].toInt() and 0xFF,
                    bytes[1].toInt() and 0xFF,
                    bytes[2].toInt() and 0xFF
                )
            }
            if (bytes.size != 16) return false
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            // Unique Local Address fc00::/7
            if ((b0 and 0xFE) == 0xFC) return false
            // Documentation 2001:db8::/32
            if (b0 == 0x20 && b1 == 0x01 && b2 == 0x0D && b3 == 0xB8) return false
            // IPv4-mapped ::ffff:a.b.c.d or IPv4-compatible ::a.b.c.d
            val prefixZero = (0..9).all { bytes[it].toInt() == 0 }
            val isV4Mapped = prefixZero && (bytes[10].toInt() and 0xFF) == 0xFF && (bytes[11].toInt() and 0xFF) == 0xFF
            val isV4Compat = prefixZero && bytes[10].toInt() == 0 && bytes[11].toInt() == 0
            if (isV4Mapped || isV4Compat) {
                return isPublicIpv4Octets(
                    bytes[12].toInt() and 0xFF,
                    bytes[13].toInt() and 0xFF,
                    bytes[14].toInt() and 0xFF
                )
            }
            return true
        }

        internal suspend fun resolveHostToIp(
            host: String,
            httpClient: OkHttpClient? = null,
            dohUrls: List<String> = DEFAULT_DOH_URLS
        ): String? = withContext(Dispatchers.IO) {
            val clean = host.trim().trimStart('[').trimEnd(']')
            if (clean.isBlank()) return@withContext null
            if (isIpLiteral(clean)) {
                return@withContext clean.takeIf { isPublicIp(it) }
            }
            val fromSystemDns = withTimeoutOrNull(DNS_TIMEOUT_MS) {
                runCatching {
                    val addresses = InetAddress.getAllByName(clean)
                    addresses.firstOrNull { addr ->
                        addr is Inet4Address && addr.hostAddress?.let(::isPublicIp) == true
                    }?.hostAddress ?: addresses.firstOrNull { addr ->
                        addr is Inet6Address && addr.hostAddress?.let(::isPublicIp) == true
                    }?.hostAddress
                }.getOrNull()
            }
            if (fromSystemDns != null) return@withContext fromSystemDns

            if (httpClient != null) {
                for (recordType in listOf("A", "AAAA")) {
                    val expectedType = if (recordType == "A") 1 else 28
                    for (dohUrl in dohUrls) {
                        val ip = resolveViaDoh(clean, recordType, expectedType, dohUrl, httpClient)
                        if (ip != null) return@withContext ip
                    }
                }
            }
            null
        }

        private suspend fun executeGetString(req: Request, client: OkHttpClient): String? {
            currentCoroutineContext().ensureActive()
            val call = client.newCall(req)
            val completionHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) {
                    runCatching { call.cancel() }
                }
            }
            return try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.body?.string()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                null
            } finally {
                completionHandle?.dispose()
            }
        }

        private suspend fun resolveViaDoh(
            host: String,
            recordType: String,
            expectedType: Int,
            dohUrl: String,
            client: OkHttpClient
        ): String? {
            val encodedHost = URLEncoder.encode(host, "UTF-8")
            val sep = if (dohUrl.contains('?')) "&" else "?"
            val req = Request.Builder()
                .url("$dohUrl${sep}name=$encodedHost&type=$recordType")
                .get()
                .header("Accept", "application/dns-json")
                .header("User-Agent", "VMergeVPN-Android/1.0")
                .build()
            val body = executeGetString(req, client).orEmpty()
            if (body.isBlank()) return null
            return runCatching {
                val obj = JSONObject(body)
                val answers = obj.optJSONArray("Answer") ?: return null
                for (i in 0 until answers.length()) {
                    val entry = answers.optJSONObject(i) ?: continue
                    if (entry.optInt("type", -1) != expectedType) continue
                    val data = entry.optString("data", "").trim().trimStart('[').trimEnd(']')
                    if (isPublicIp(data)) return@runCatching data
                }
                null
            }.getOrNull()
        }

        internal fun normalizeIsoCode(countryCode: String?): String? {
            val raw = countryCode?.trim()?.uppercase(Locale.ROOT).orEmpty()
            if (raw.length != 2 || !raw.all { it in 'A'..'Z' }) return null
            val code = if (raw == "UK") "GB" else raw
            if (code in INVALID_REGION_CODES) return null
            return code.takeIf { it in VALID_ISO_CODES }
        }

        internal fun pickConsensusCountry(
            geoJs: String?,
            countryIs: String?,
            ipWhoIs: String?,
            ipInfo: String? = null
        ): String? {
            val votes = listOfNotNull(
                normalizeIsoCode(geoJs),
                normalizeIsoCode(countryIs),
                normalizeIsoCode(ipWhoIs),
                normalizeIsoCode(ipInfo)
            )
            if (votes.isEmpty()) return null

            val counts = votes.groupingBy { it }.eachCount()
            val maxVotes = counts.values.maxOrNull() ?: 0
            val leaders = counts.filterValues { it == maxVotes }.keys
            if (leaders.size == 1) return leaders.first()

            // Tie-break by provider accuracy/freshness priority
            val priority = listOfNotNull(
                normalizeIsoCode(ipWhoIs),
                normalizeIsoCode(countryIs),
                normalizeIsoCode(ipInfo),
                normalizeIsoCode(geoJs)
            )
            return priority.firstOrNull { it in leaders } ?: leaders.first()
        }

        fun resolveCodeFromCachedValue(cachedValue: String?): String? {
            val clean = cachedValue?.trim().orEmpty()
            if (clean.isBlank() || isUnknownCountryName(clean) || clean == UNKNOWN_COUNTRY_CODE) {
                return null
            }
            normalizeIsoCode(clean)?.let { return it }
            RU_NAME_TO_CODE[clean.lowercase(RUSSIAN_LOCALE)]?.let { return it }
            EN_NAME_TO_CODE[clean.lowercase(ENGLISH_LOCALE)]?.let { return it }
            return null
        }

        fun resolveServerCountryCode(
            server: ServerConfig,
            hostCountryCache: Map<String, String> = emptyMap()
        ): String {
            val fromExit = resolveCodeFromCachedValue(hostCountryCache[exitCountryCacheKey(server.id)])
            if (fromExit != null) return fromExit
            val hostKey = server.host.trim().lowercase(Locale.ROOT)
            val fromHost = resolveCodeFromCachedValue(hostCountryCache[hostKey])
            if (fromHost != null) return fromHost
            return resolveCodeFromCachedValue(server.name) ?: UNKNOWN_COUNTRY_CODE
        }

        internal fun countryCodeToRussianName(countryCode: String?): String? =
            countryCodeToNameOrNull(countryCode, AppLanguage.RUSSIAN)

        fun countryCodeToNameOrNull(countryCode: String?, language: AppLanguage): String? {
            val code = normalizeIsoCode(countryCode) ?: return null
            return if (language == AppLanguage.RUSSIAN) {
                SHORT_COUNTRY_NAMES_RU[code] ?: run {
                    val localized = Locale("", code).getDisplayCountry(RUSSIAN_LOCALE).trim()
                    if (localized.isBlank() || localized.equals(code, ignoreCase = true)) {
                        null
                    } else {
                        localized.replaceFirstChar { ch ->
                            if (ch.isLowerCase()) ch.titlecase(RUSSIAN_LOCALE) else ch.toString()
                        }
                    }
                }
            } else {
                SHORT_COUNTRY_NAMES_EN[code] ?: run {
                    val localized = Locale("", code).getDisplayCountry(ENGLISH_LOCALE).trim()
                    if (localized.isBlank() || localized.equals(code, ignoreCase = true)) {
                        null
                    } else {
                        localized
                    }
                }
            }
        }

        fun formatCachedCountry(cachedValue: String?, language: AppLanguage): String {
            val clean = cachedValue?.trim().orEmpty()
            if (clean.isBlank() || isUnknownCountryName(clean) || clean == UNKNOWN_COUNTRY_CODE) {
                return unknownCountryName(language)
            }
            val isoCode = resolveCodeFromCachedValue(clean)
            if (isoCode != null) {
                countryCodeToNameOrNull(isoCode, language)?.let { return it }
            }
            return clean
        }

        fun applyCachedCountries(
            servers: List<ServerConfig>,
            hostCountryCache: Map<String, String>,
            language: AppLanguage
        ): List<ServerConfig> {
            return servers.map { server ->
                val exitCached = hostCountryCache[exitCountryCacheKey(server.id)]
                    ?.takeIf { !isUnknownCountryName(it) && it != UNKNOWN_COUNTRY_CODE }
                val hostKey = server.host.trim().lowercase(Locale.ROOT)
                val cached = exitCached ?: hostCountryCache[hostKey]
                val formatted = if (!cached.isNullOrBlank()) {
                    formatCachedCountry(cached, language)
                } else {
                    unknownCountryName(language)
                }
                server.copy(name = formatted)
            }
        }

        fun isServerExcluded(
            server: ServerConfig,
            hostCountryCache: Map<String, String> = emptyMap(),
            excludedCountryCodes: Set<String>
        ): Boolean {
            if (excludedCountryCodes.isEmpty()) return false
            val normalizedExcluded = excludedCountryCodes.mapNotNull { raw ->
                val clean = raw.trim().uppercase(Locale.ROOT)
                when {
                    clean == UNKNOWN_COUNTRY_CODE -> UNKNOWN_COUNTRY_CODE
                    clean.length == 2 -> normalizeIsoCode(clean) ?: clean
                    else -> null
                }
            }.toSet()
            if (normalizedExcluded.isEmpty()) return false
            return resolveServerCountryCode(server, hostCountryCache) in normalizedExcluded
        }

        fun filterOutExcludedCountries(
            servers: List<ServerConfig>,
            hostCountryCache: Map<String, String> = emptyMap(),
            excludedCountryCodes: Set<String>
        ): List<ServerConfig> {
            if (excludedCountryCodes.isEmpty() || servers.isEmpty()) return servers
            return servers.filterNot { isServerExcluded(it, hostCountryCache, excludedCountryCodes) }
        }
    }

    suspend fun resolveCountries(
        servers: List<ServerConfig>,
        existingCache: Map<String, String> = emptyMap(),
        language: AppLanguage = AppLanguage.RUSSIAN,
        forceRefresh: Boolean = false,
        onProgress: (resolved: Int, total: Int) -> Unit = { _, _ -> },
        onPartialResult: (CountryResolutionResult) -> Unit = {}
    ): CountryResolutionResult = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) {
            return@withContext CountryResolutionResult(emptyList(), existingCache)
        }

        val updatedCache = ConcurrentHashMap<String, String>()
        existingCache.forEach { (rawHost, rawVal) ->
            val host = rawHost.trim().lowercase(Locale.ROOT)
            if (host.isBlank()) return@forEach
            val code = resolveCodeFromCachedValue(rawVal)
            when {
                code != null -> updatedCache[host] = code
                rawVal.trim() == UNKNOWN_COUNTRY_CODE -> updatedCache[host] = UNKNOWN_COUNTRY_CODE
                !isUnknownCountryName(rawVal) && rawVal.isNotBlank() -> updatedCache[host] = rawVal
            }
        }

        val uniqueHosts = servers.map { it.host.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .distinct()

        // Always retry blank, unknown, or previously failed ("XX") entries instead of
        // permanently locking transient DNS/network errors.
        val hostsToLookup = if (forceRefresh) {
            uniqueHosts
        } else {
            uniqueHosts.filter { host ->
                val cached = updatedCache[host]
                cached.isNullOrBlank() ||
                    cached == UNKNOWN_COUNTRY_CODE ||
                    isUnknownCountryName(cached)
            }
        }

        val totalServers = servers.size

        if (hostsToLookup.isNotEmpty()) {
            val serversByHost = servers.groupBy { it.host.trim().lowercase(Locale.ROOT) }
            val streamedOrdered = ArrayList<ServerConfig>(totalServers)
            val streamedIds = HashSet<String>(totalServers)
            val emitLock = Any()

            fun recordResolvedHostLocked(host: String) {
                val code = updatedCache[host]
                if (code.isNullOrBlank() || code == UNKNOWN_COUNTRY_CODE) return
                val matching = serversByHost[host].orEmpty()
                if (matching.isEmpty()) return
                val localized = applyCachedCountries(matching, updatedCache, language)
                for (srv in localized) {
                    if (streamedIds.add(srv.id)) {
                        streamedOrdered.add(srv)
                    }
                }
            }

            fun emitProgressSnapshot() {
                val snapshotServers: List<ServerConfig>
                synchronized(emitLock) {
                    snapshotServers = streamedOrdered.toList()
                }
                onProgress(snapshotServers.size.coerceAtMost(totalServers), totalServers)
                onPartialResult(
                    CountryResolutionResult(
                        servers = snapshotServers,
                        hostCountryCache = updatedCache.toMap()
                    )
                )
            }

            val lookupSet = hostsToLookup.toHashSet()
            synchronized(emitLock) {
                uniqueHosts.forEach { host ->
                    if (host !in lookupSet) {
                        recordResolvedHostLocked(host)
                    }
                }
            }
            emitProgressSnapshot()

            val dnsSem = Semaphore(MAX_CONCURRENT_DNS)
            val verifySem = Semaphore(MAX_CONCURRENT_VERIFY)

            for (hostWave in hostsToLookup.chunked(STREAM_WAVE_SIZE)) {
                currentCoroutineContext().ensureActive()

                val hostToIp = coroutineScope {
                    hostWave.map { host ->
                        async {
                            dnsSem.withPermit {
                                currentCoroutineContext().ensureActive()
                                val rawIp = dnsLookup(host)?.trim()?.trimStart('[')?.trimEnd(']')
                                host to rawIp?.takeIf { isPublicIp(it) }
                            }
                        }
                    }.awaitAll()
                }.toMap()

                var anyDnsFallbackRecorded = false
                for (host in hostWave) {
                    if (hostToIp[host] == null) {
                        val previousValid = resolveCodeFromCachedValue(updatedCache[host])
                        if (forceRefresh && previousValid != null) {
                            updatedCache[host] = previousValid
                            synchronized(emitLock) { recordResolvedHostLocked(host) }
                            anyDnsFallbackRecorded = true
                        } else {
                            updatedCache[host] = UNKNOWN_COUNTRY_CODE
                        }
                    }
                }
                if (anyDnsFallbackRecorded) {
                    emitProgressSnapshot()
                }

                val hostsByIp = LinkedHashMap<String, MutableList<String>>()
                for (host in hostWave) {
                    val ip = hostToIp[host] ?: continue
                    hostsByIp.getOrPut(ip) { mutableListOf() }.add(host)
                }

                val waveUniqueIps = hostsByIp.keys.toList()
                if (waveUniqueIps.isNotEmpty()) {
                    val geoJsResults = fetchGeoJsBatch(waveUniqueIps)
                    coroutineScope {
                        waveUniqueIps.map { ip ->
                            async {
                                verifySem.withPermit {
                                    currentCoroutineContext().ensureActive()
                                    val consensusCode = resolveIpWithConsensus(ip, geoJsResults[ip])
                                    val mappedHosts = hostsByIp[ip].orEmpty()
                                    synchronized(emitLock) {
                                        for (host in mappedHosts) {
                                            if (!consensusCode.isNullOrBlank()) {
                                                updatedCache[host] = consensusCode
                                                recordResolvedHostLocked(host)
                                            } else {
                                                val previousValid = resolveCodeFromCachedValue(updatedCache[host])
                                                if (forceRefresh && previousValid != null) {
                                                    updatedCache[host] = previousValid
                                                    recordResolvedHostLocked(host)
                                                } else {
                                                    updatedCache[host] = UNKNOWN_COUNTRY_CODE
                                                }
                                            }
                                        }
                                    }
                                    emitProgressSnapshot()
                                }
                            }
                        }.awaitAll()
                    }
                }
            }
        }

        onProgress(totalServers, totalServers)

        val resolvedServers = applyCachedCountries(
            servers = servers,
            hostCountryCache = updatedCache,
            language = language
        )

        CountryResolutionResult(
            servers = resolvedServers,
            hostCountryCache = updatedCache.toMap()
        )
    }

    private suspend fun resolveIpWithConsensus(ip: String, geoJsCode: String?): String? {
        val countryIsCode = fetchCountryIs(ip)
        if (geoJsCode != null && countryIsCode != null && geoJsCode == countryIsCode) {
            return geoJsCode
        }

        val ipWhoIsCode = fetchIpWhoIs(ip)
        val initialVotes = listOfNotNull(geoJsCode, countryIsCode, ipWhoIsCode)
        val initialCounts = initialVotes.groupingBy { it }.eachCount()
        if (initialCounts.values.any { it >= 2 }) {
            return pickConsensusCountry(geoJsCode, countryIsCode, ipWhoIsCode)
        }

        val ipInfoCode = if (initialCounts.size >= 2) fetchIpInfoCountry(ip) else null
        return pickConsensusCountry(geoJsCode, countryIsCode, ipWhoIsCode, ipInfoCode)
    }

    private suspend fun fetchGeoJsBatch(ips: List<String>): Map<String, String> {
        if (ips.isEmpty()) return emptyMap()
        val joined = ips.joinToString(",") { URLEncoder.encode(it, "UTF-8") }
        val req = Request.Builder()
            .url("${geoJsBaseUrl.trimEnd('/')}/v1/ip/country.json?ip=$joined")
            .get()
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .build()
        val body = executeGetString(req, httpClient).orEmpty()
        if (body.isBlank()) return emptyMap()

        return runCatching {
            val result = mutableMapOf<String, String>()
            when (val parsed = JSONTokener(body).nextValue()) {
                is JSONArray -> {
                    for (i in 0 until parsed.length()) {
                        val obj = parsed.optJSONObject(i) ?: continue
                        extractGeoJsEntry(obj, result)
                    }
                }
                is JSONObject -> {
                    extractGeoJsEntry(parsed, result)
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun extractGeoJsEntry(obj: JSONObject, out: MutableMap<String, String>) {
        val ip = obj.optString("ip", "").trim()
        val code = normalizeIsoCode(obj.optString("country", ""))
        if (ip.isNotBlank() && code != null) {
            out[ip] = code
        }
    }

    private suspend fun fetchCountryIs(ip: String): String? {
        val req = Request.Builder()
            .url("${countryIsBaseUrl.trimEnd('/')}/$ip")
            .get()
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .build()
        val body = executeGetString(req, httpClient).orEmpty()
        if (body.isBlank()) return null
        return runCatching {
            val obj = JSONObject(body)
            normalizeIsoCode(obj.optString("country", ""))
        }.getOrNull()
    }

    private suspend fun fetchIpWhoIs(ip: String): String? {
        val req = Request.Builder()
            .url("${ipWhoIsBaseUrl.trimEnd('/')}/$ip?fields=success,country,country_code")
            .get()
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .build()
        val body = executeGetString(req, httpClient).orEmpty()
        if (body.isBlank()) return null
        return runCatching {
            val obj = JSONObject(body)
            if (!obj.optBoolean("success", false)) return null
            normalizeIsoCode(obj.optString("country_code", ""))
                ?: resolveCodeFromCachedValue(obj.optString("country", ""))
        }.getOrNull()
    }

    private suspend fun fetchIpInfoCountry(ip: String): String? {
        val req = Request.Builder()
            .url("${ipInfoBaseUrl.trimEnd('/')}/$ip/country")
            .get()
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .build()
        val body = executeGetString(req, httpClient)?.trim().orEmpty()
        if (body.isBlank() || body.length > 8) return null
        return normalizeIsoCode(body)
    }

    suspend fun resolveExitCountryThroughSocks5(
        socksPort: Int,
        latencyTester: com.example.xray.ServerLatencyTester,
        timeoutMs: Long = com.example.xray.ServerLatencyTester.TIMEOUT_MS,
        fastOnly: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        if (socksPort <= 0) return@withContext null
        val client = latencyTester.buildSocks5Client(socksPort, timeoutMs = timeoutMs)
        fetchExitCountryFromCloudflareTrace(client)
            ?: fetchExitCountryFromCloudflareMeta(client)
            ?: if (fastOnly) {
                null
            } else {
                fetchExitCountryFromJson(client, "${countryIsBaseUrl.trimEnd('/')}/", "country")
                    ?: fetchExitCountryFromJson(
                        client,
                        "${ipWhoIsBaseUrl.trimEnd('/')}/?fields=success,country_code",
                        "country_code"
                    )
            }
    }

    suspend fun resolveExitGeoThroughSocks5(
        socksPort: Int,
        latencyTester: com.example.xray.ServerLatencyTester,
        timeoutMs: Long = com.example.xray.ServerLatencyTester.TIMEOUT_MS
    ): com.example.vpn.GeoPoint? = withContext(Dispatchers.IO) {
        if (socksPort <= 0) return@withContext null
        val client = latencyTester.buildSocks5Client(socksPort, timeoutMs = timeoutMs)
        val cfBody = runCatching {
            val req = Request.Builder()
                .url("https://speed.cloudflare.com/meta")
                .get()
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                )
                .header("Referer", "https://speed.cloudflare.com/")
                .header("Connection", "close")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull().orEmpty()
        com.example.vpn.FakeGpsController.parseExitGeoFromCloudflareMeta(cfBody)?.let { return@withContext it }

        val ipWhoIsBody = runCatching {
            val req = Request.Builder()
                .url("${ipWhoIsBaseUrl.trimEnd('/')}/?fields=success,country_code,city,latitude,longitude")
                .get()
                .header("User-Agent", "VMergeVPN-Android/1.0")
                .header("Connection", "close")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull().orEmpty()
        com.example.vpn.FakeGpsController.parseExitGeoFromIpWhoIs(ipWhoIsBody)
    }

    private fun fetchExitCountryFromCloudflareTrace(client: OkHttpClient): String? = runCatching {
        val req = Request.Builder()
            .url("https://cp.cloudflare.com/cdn-cgi/trace")
            .get()
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            )
            .header("Connection", "close")
            .build()
        val body = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        val locLine = body.lineSequence().firstOrNull { it.startsWith("loc=") } ?: return null
        normalizeIsoCode(locLine.removePrefix("loc=").trim())
    }.getOrNull()

    private fun fetchExitCountryFromCloudflareMeta(client: OkHttpClient): String? = runCatching {
        val req = Request.Builder()
            .url("https://speed.cloudflare.com/meta")
            .get()
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            )
            .header("Referer", "https://speed.cloudflare.com/")
            .header("Connection", "close")
            .build()
        val body = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        if (body.isBlank()) return null
        normalizeIsoCode(JSONObject(body).optString("country", ""))
    }.getOrNull()

    private fun fetchExitCountryFromJson(
        client: OkHttpClient,
        url: String,
        fieldName: String
    ): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .header("Connection", "close")
            .build()
        val body = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        if (body.isBlank()) return null
        val obj = JSONObject(body)
        if (obj.has("success") && !obj.optBoolean("success", true)) return null
        normalizeIsoCode(obj.optString(fieldName, ""))
    }.getOrNull()
}