package com.example.data

import com.example.model.AppLanguage
import com.example.model.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class CountryResolutionResult(
    val servers: List<ServerConfig>,
    val hostCountryCache: Map<String, String>
)

class CountryResolver(
    private val httpClient: OkHttpClient = defaultClient(),
    private val dnsLookup: suspend (String) -> String? = { host -> resolveHostToIp(host) },
    private val geoJsBaseUrl: String = "https://get.geojs.io",
    private val countryIsBaseUrl: String = "https://api.country.is",
    private val ipWhoIsBaseUrl: String = "https://ipwho.is"
) {
    companion object {
        private const val BATCH_SIZE = 20
        private const val DNS_TIMEOUT_MS = 2500L
        private const val MAX_CONCURRENT_DNS = 12
        private const val MAX_CONCURRENT_FALLBACK = 6
        const val UNKNOWN_COUNTRY_CODE = "XX"
        const val UNKNOWN_COUNTRY_RU = "Страна не известна"
        const val UNKNOWN_COUNTRY_EN = "Unknown country"

        private val RUSSIAN_LOCALE = Locale("ru")
        private val ENGLISH_LOCALE = Locale.ENGLISH

        private val SHORT_COUNTRY_NAMES_RU = mapOf(
            "AE" to "ОАЭ",
            "AM" to "Армения",
            "AT" to "Австрия",
            "AU" to "Австралия",
            "AZ" to "Азербайджан",
            "BE" to "Бельгия",
            "BG" to "Болгария",
            "BR" to "Бразилия",
            "BY" to "Беларусь",
            "CA" to "Канада",
            "CH" to "Швейцария",
            "CY" to "Кипр",
            "CZ" to "Чехия",
            "DE" to "Германия",
            "EE" to "Эстония",
            "ES" to "Испания",
            "FI" to "Финляндия",
            "FR" to "Франция",
            "GB" to "Великобритания",
            "GE" to "Грузия",
            "GR" to "Греция",
            "HK" to "Гонконг",
            "HU" to "Венгрия",
            "IE" to "Ирландия",
            "IL" to "Израиль",
            "IN" to "Индия",
            "IT" to "Италия",
            "JP" to "Япония",
            "KR" to "Южная Корея",
            "KZ" to "Казахстан",
            "LT" to "Литва",
            "LU" to "Люксембург",
            "LV" to "Латвия",
            "MD" to "Молдова",
            "NL" to "Нидерланды",
            "NO" to "Норвегия",
            "PL" to "Польша",
            "PT" to "Португалия",
            "RO" to "Румыния",
            "RS" to "Сербия",
            "RU" to "Россия",
            "SE" to "Швеция",
            "SG" to "Сингапур",
            "SK" to "Словакия",
            "TR" to "Турция",
            "TW" to "Тайвань",
            "UA" to "Украина",
            "US" to "США",
            "UZ" to "Узбекистан"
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
            "TR" to "Turkey"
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

        internal suspend fun resolveHostToIp(host: String): String? = withContext(Dispatchers.IO) {
            val clean = host.trim().trimStart('[').trimEnd(']')
            if (clean.isBlank()) return@withContext null
            if (isIpLiteral(clean)) return@withContext clean
            withTimeoutOrNull(DNS_TIMEOUT_MS) {
                runCatching {
                    val addresses = InetAddress.getAllByName(clean)
                    addresses.firstOrNull { it is Inet4Address }?.hostAddress
                        ?: addresses.firstOrNull { it is Inet6Address }?.hostAddress
                        ?: addresses.firstOrNull()?.hostAddress
                }.getOrNull()
            }
        }

        internal fun normalizeIsoCode(countryCode: String?): String? {
            val code = countryCode?.trim()?.uppercase(Locale.ROOT).orEmpty()
            if (code.length != 2 || !code.all { it in 'A'..'Z' }) return null
            if (code == UNKNOWN_COUNTRY_CODE || code == "ZZ") return null
            return if (code == "UK") "GB" else code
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
                val hostKey = server.host.trim().lowercase(Locale.ROOT)
                val cached = hostCountryCache[hostKey]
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
        onProgress: (resolved: Int, total: Int) -> Unit = { _, _ -> }
    ): CountryResolutionResult = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) {
            return@withContext CountryResolutionResult(emptyList(), existingCache)
        }

        val updatedCache = ConcurrentHashMap<String, String>()
        existingCache.forEach { (host, rawVal) ->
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

        val hostsToLookup = uniqueHosts.filter { host ->
            val cached = updatedCache[host]
            cached.isNullOrBlank() || isUnknownCountryName(cached)
        }

        val totalWork = hostsToLookup.size
        onProgress(0, totalWork)

        if (hostsToLookup.isNotEmpty()) {
            val dnsSem = Semaphore(MAX_CONCURRENT_DNS)
            val hostToIp = coroutineScope {
                hostsToLookup.map { host ->
                    async {
                        dnsSem.withPermit {
                            host to dnsLookup(host)
                        }
                    }
                }.awaitAll()
            }.toMap()

            val uniqueIps = hostToIp.values.filterNotNull().distinct()
            val ipToCode = ConcurrentHashMap<String, String>()

            fun reportProgress() {
                val resolvedHosts = hostsToLookup.count { host ->
                    val ip = hostToIp[host]
                    ip != null && ipToCode.containsKey(ip)
                }
                onProgress(resolvedHosts.coerceAtMost(totalWork), totalWork)
            }

            val batches = uniqueIps.chunked(BATCH_SIZE)
            batches.forEach { batch ->
                val resolvedBatch = fetchGeoJsBatch(batch)
                ipToCode.putAll(resolvedBatch)
                reportProgress()
            }

            val remainingIps = uniqueIps.filter { !ipToCode.containsKey(it) }
            if (remainingIps.isNotEmpty()) {
                val fallbackSem = Semaphore(MAX_CONCURRENT_FALLBACK)
                coroutineScope {
                    remainingIps.map { ip ->
                        async {
                            fallbackSem.withPermit {
                                val countryCode = fetchCountryIs(ip) ?: fetchIpWhoIs(ip)
                                if (!countryCode.isNullOrBlank()) {
                                    ipToCode[ip] = countryCode
                                    reportProgress()
                                }
                            }
                        }
                    }.awaitAll()
                }
            }

            for (host in hostsToLookup) {
                val ip = hostToIp[host]
                val code = ip?.let { ipToCode[it] }
                if (!code.isNullOrBlank()) {
                    updatedCache[host] = code
                } else {
                    // Negative cache: remember that this host could not be resolved,
                    // so we don't hammer DNS/geo APIs on every refresh.
                    updatedCache[host] = UNKNOWN_COUNTRY_CODE
                }
            }
        }

        onProgress(totalWork, totalWork)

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

    private fun fetchGeoJsBatch(ips: List<String>): Map<String, String> {
        if (ips.isEmpty()) return emptyMap()
        return runCatching {
            val joined = ips.joinToString(",")
            val req = Request.Builder()
                .url("${geoJsBaseUrl.trimEnd('/')}/v1/ip/country.json?ip=$joined")
                .get()
                .header("User-Agent", "VMergeVPN-Android/1.0")
                .build()
            val body = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyMap()
                resp.body?.string().orEmpty()
            }
            if (body.isBlank()) return emptyMap()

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

    private fun fetchCountryIs(ip: String): String? = runCatching {
        val req = Request.Builder()
            .url("${countryIsBaseUrl.trimEnd('/')}/$ip")
            .get()
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .build()
        val body = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        if (body.isBlank()) return null
        val obj = JSONObject(body)
        normalizeIsoCode(obj.optString("country", ""))
    }.getOrNull()

    private fun fetchIpWhoIs(ip: String): String? = runCatching {
        val req = Request.Builder()
            .url("${ipWhoIsBaseUrl.trimEnd('/')}/$ip?fields=success,country,country_code")
            .get()
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .build()
        val body = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        if (body.isBlank()) return null
        val obj = JSONObject(body)
        if (!obj.optBoolean("success", false)) return null
        normalizeIsoCode(obj.optString("country_code", ""))
            ?: obj.optString("country", "").trim().takeIf { it.isNotBlank() && it != "null" }
    }.getOrNull()
}