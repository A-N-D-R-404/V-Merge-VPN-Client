package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.GeoInstalledTags
import com.example.model.GeoPack
import com.example.model.GeoReleaseInfo
import com.example.model.GeoRoutingRule
import com.example.model.GeoRoutingRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private val Context.geoPrefsDataStore by preferencesDataStore(name = "vmerge_geo_prefs")

data class GeoPackMeta(
    val downloadedTag: String? = null,
    val latestTag: String? = null,
    val repoUpdatedAtText: String? = null,
    val lastLocalUpdateMs: Long = 0L
)

data class GeoPreferencesState(
    val routingRules: GeoRoutingRules = GeoRoutingRules(),
    val packMeta: Map<GeoPack, GeoPackMeta> = emptyMap(),
    val installedFileNames: Set<String> = emptySet(),
    val totalInstalledBytes: Long = 0L
) {
    val activePacks: Set<GeoPack>
        get() = routingRules.requiredPacks()

    val requiredFileNames: Set<String>
        get() = routingRules.requiredFileNames()

    val missingFileNames: Set<String>
        get() = requiredFileNames - installedFileNames

    val hasMissingFiles: Boolean
        get() = missingFileNames.isNotEmpty()

    val outdatedPacks: Set<GeoPack>
        get() = activePacks.filterTo(linkedSetOf()) { pack ->
            val meta = packMeta[pack] ?: return@filterTo false
            GeoFilesRepository.isPackUpdateAvailable(meta.downloadedTag, meta.latestTag)
        }

    /** True when a newer release exists on GitHub for any currently enabled rule pack. */
    val hasUpdateAvailable: Boolean
        get() = outdatedPacks.isNotEmpty()

    /** True when the Update button should be bright and clickable. */
    val canUpdateNow: Boolean
        get() = hasUpdateAvailable || hasMissingFiles

    val lastLocalUpdateMs: Long
        get() = activePacks
            .mapNotNull { packMeta[it]?.lastLocalUpdateMs?.takeIf { ms -> ms > 0L } }
            .maxOrNull() ?: 0L

    val latestRepoUpdatedAtText: String?
        get() = outdatedPacks.ifEmpty { activePacks }
            .mapNotNull { packMeta[it]?.repoUpdatedAtText?.takeIf { txt -> txt.isNotBlank() } }
            .firstOrNull()

    val outdatedPacksSummary: String
        get() = outdatedPacks.joinToString(", ") { pack ->
            when (pack) {
                GeoPack.GLOBAL -> when {
                    routingRules.blockAds && routingRules.bypassCn -> "Ads / CN"
                    routingRules.bypassCn -> "CN"
                    else -> "Ads"
                }
                GeoPack.RU -> if (routingRules.blockAdsRu && !routingRules.bypassRu) "Ads (RU)" else "RU"
                GeoPack.IR -> pack.shortLabel
            }
        }
}

class GeoFilesRepository(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        private val KEY_RULE_BLOCK_ADS = booleanPreferencesKey("geo_rule_block_ads")
        private val KEY_RULE_BLOCK_ADS_RU = booleanPreferencesKey("geo_rule_block_ads_ru")
        private val KEY_RULE_BYPASS_RU = booleanPreferencesKey("geo_rule_bypass_ru")
        private val KEY_RULE_BYPASS_IR = booleanPreferencesKey("geo_rule_bypass_ir")
        private val KEY_RULE_BYPASS_CN = booleanPreferencesKey("geo_rule_bypass_cn")
        private val KEY_STORAGE_REVISION = longPreferencesKey("geo_storage_revision")

        // Live RU AdList sources (xenolix/xeno-ads does not exist on GitHub).
        val RU_ADLIST_URLS: List<String> = listOf(
            "https://raw.githubusercontent.com/easylist/ruadlist/master/advblock.txt",
            "https://raw.githubusercontent.com/easylist/ruadlist/master/cntblock.txt"
        )
        const val RU_ADLIST_CACHE_FILE_NAME = "xeno-ads-ruadlist.txt"
        const val RU_ADLIST_MAX_AGE_MS = 24L * 60L * 60L * 1000L
        const val MAX_RU_AD_DOMAINS = 5000
        private val EASYLIST_DOMAIN_REGEX =
            Regex("""^\|\|([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+)\^(?:\$([a-z0-9,~=_-]+))?$""")
        private val EASYLIST_EXCEPTION_REGEX =
            Regex("""^@@\|\|([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+)\^""")
        private val IPV4_LITERAL_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")

        private val LEGACY_FILES = setOf("geoip.dat", "geosite.dat")
        private val activeTempPaths: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private val fileCommitLock = Any()

        private data class FileStamp(val path: String, val length: Long, val lastModified: Long)
        private val geoCategoriesCache = ConcurrentHashMap<String, Pair<FileStamp, Set<String>>>()
        @Volatile
        private var ruAdListCache: Pair<FileStamp, Set<String>>? = null

        internal fun invalidateFileCaches(path: String) {
            geoCategoriesCache.remove(path)
            if (ruAdListCache?.first?.path == path) {
                ruAdListCache = null
            }
        }

        internal fun markTempFileActive(file: File) {
            activeTempPaths.add(file.absolutePath)
        }

        internal fun unmarkTempFileActive(file: File) {
            activeTempPaths.remove(file.absolutePath)
        }

        val ALL_MANAGED_FILES: Set<String> = setOf(
            GeoRoutingRules.FILE_GEOSITE_GLOBAL,
            GeoRoutingRules.FILE_GEOIP_CN,
            GeoRoutingRules.FILE_GEOSITE_RU,
            GeoRoutingRules.FILE_GEOIP_RU,
            GeoRoutingRules.FILE_GEOSITE_IR,
            GeoRoutingRules.FILE_GEOIP_IR
        ) + LEGACY_FILES

        private fun packDownloadedTagKey(pack: GeoPack) =
            stringPreferencesKey("geo_pack_${pack.name.lowercase(Locale.ROOT)}_downloaded_tag")

        private fun packLatestTagKey(pack: GeoPack) =
            stringPreferencesKey("geo_pack_${pack.name.lowercase(Locale.ROOT)}_latest_tag")

        private fun packRepoUpdatedAtKey(pack: GeoPack) =
            stringPreferencesKey("geo_pack_${pack.name.lowercase(Locale.ROOT)}_repo_updated_at")

        private fun packLocalUpdateMsKey(pack: GeoPack) =
            longPreferencesKey("geo_pack_${pack.name.lowercase(Locale.ROOT)}_local_update_ms")

        private fun defaultOkHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .callTimeout(120, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()

        internal fun isPackUpdateAvailable(downloadedTag: String?, latestTag: String?): Boolean {
            if (downloadedTag.isNullOrBlank() || latestTag.isNullOrBlank()) return false
            return !downloadedTag.equals(latestTag, ignoreCase = true)
        }

        internal fun parseGitHubReleaseJson(jsonBody: String, repo: String): GeoReleaseInfo? {
            return runCatching {
                val obj = JSONObject(jsonBody)
                val tag = obj.optString("tag_name", "").trim()
                val publishedAt = obj.optString("published_at", "").trim()
                val assets = obj.optJSONArray("assets")
                var geoipUrl: String? = null
                var geositeUrl: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "").trim().lowercase(Locale.ROOT)
                        val url = asset.optString("browser_download_url", "").trim()
                        if (url.isBlank()) continue
                        when (name) {
                            "geoip.dat" -> geoipUrl = url
                            "geosite.dat" -> geositeUrl = url
                        }
                    }
                }
                val resolvedGeoip = geoipUrl
                    ?: "https://github.com/$repo/releases/latest/download/geoip.dat"
                val resolvedGeosite = geositeUrl
                    ?: "https://github.com/$repo/releases/latest/download/geosite.dat"
                val displayTime = formatIsoTimestamp(publishedAt)
                    ?: tag.ifBlank { return@runCatching null }
                GeoReleaseInfo(
                    tag = tag.ifBlank { publishedAt },
                    publishedAtRaw = publishedAt,
                    publishedAtDisplay = displayTime,
                    geoipUrl = resolvedGeoip,
                    geositeUrl = resolvedGeosite
                )
            }.getOrNull()
        }

        fun formatIsoTimestamp(rawIso: String?): String? {
            if (rawIso.isNullOrBlank()) return null
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    val fmt = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    fmt.parse(rawIso.trim())
                }.getOrNull()
                if (parsed != null) {
                    return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(parsed)
                }
            }
            return null
        }

        fun formatLocalTimestamp(timeMs: Long): String? {
            if (timeMs <= 0L) return null
            return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(timeMs))
        }

        /**
         * Extracts safe whole-domain rules from EasyList/RU AdList filter texts.
         * Skips cosmetic selectors, path-scoped rules (e.g. ||yandex.ru/ads/),
         * initiator-scoped modifiers ($domain=), and applies @@||domain^ exceptions.
         */
        internal fun parseRuAdListDomains(
            rawLists: List<String>,
            maxDomains: Int = MAX_RU_AD_DOMAINS
        ): Set<String> {
            val blocked = LinkedHashSet<String>()
            val whitelisted = HashSet<String>()
            rawLists.forEach { rawText ->
                rawText.lineSequence().forEach { rawLine ->
                    val line = rawLine.trim().lowercase(Locale.ROOT)
                    if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) return@forEach
                    if ("##" in line || "#@#" in line || "#?#" in line) return@forEach

                    val exMatch = EASYLIST_EXCEPTION_REGEX.find(line)
                    if (exMatch != null) {
                        whitelisted.add(exMatch.groupValues[1])
                        return@forEach
                    }

                    val match = EASYLIST_DOMAIN_REGEX.matchEntire(line) ?: return@forEach
                    val domain = match.groupValues[1]
                    val modifiers = match.groupValues.getOrNull(2).orEmpty()
                    if (IPV4_LITERAL_REGEX.matches(domain)) return@forEach
                    if ("domain=" in modifiers || "badfilter" in modifiers || "elemhide" in modifiers) {
                        return@forEach
                    }
                    blocked.add(domain)
                }
            }
            blocked.removeAll(whitelisted)
            return if (blocked.size <= maxDomains) {
                blocked
            } else {
                blocked.take(maxDomains).toCollection(LinkedHashSet())
            }
        }

        internal fun requiredFilesForPack(pack: GeoPack, rules: GeoRoutingRules): List<Pair<String, Boolean>> {
            // Pair(targetFileName, isGeoIp)
            return when (pack) {
                GeoPack.GLOBAL -> buildList {
                    if (rules.blockAds || rules.bypassCn) {
                        add(GeoRoutingRules.FILE_GEOSITE_GLOBAL to false)
                    }
                    if (rules.bypassCn) {
                        add(GeoRoutingRules.FILE_GEOIP_CN to true)
                    }
                }
                GeoPack.RU -> buildList {
                    if (rules.bypassRu || rules.blockAdsRu) {
                        add(GeoRoutingRules.FILE_GEOSITE_RU to false)
                    }
                    if (rules.bypassRu) {
                        add(GeoRoutingRules.FILE_GEOIP_RU to true)
                    }
                }
                GeoPack.IR -> if (rules.bypassIr) {
                    listOf(
                        GeoRoutingRules.FILE_GEOSITE_IR to false,
                        GeoRoutingRules.FILE_GEOIP_IR to true
                    )
                } else emptyList()
            }
        }

        /**
         * Reads normalized category tags from Xray GeoIPList / GeoSiteList .dat files.
         * Both protobuf schemas store repeated entries under field 1 (wire type 2), and each entry
         * stores its country_code/category string under field 1 (wire type 2).
         * Payload bytes for CIDRs/domains are skipped without loading them into memory.
         */
        fun readAvailableGeoCategories(file: File): Set<String> {
            if (!file.isFile) {
                geoCategoriesCache.remove(file.absolutePath)
                return emptySet()
            }
            val fileLen = file.length()
            if (fileLen <= 0L) {
                geoCategoriesCache.remove(file.absolutePath)
                return emptySet()
            }
            val stamp = FileStamp(file.absolutePath, fileLen, file.lastModified())
            geoCategoriesCache[file.absolutePath]?.let { (cachedStamp, cachedTags) ->
                if (cachedStamp == stamp) return cachedTags
            }
            return runCatching {
                val tags = HashSet<String>()
                var pos = 0L
                BufferedInputStream(FileInputStream(file), 65_536).use { input ->
                    while (pos < fileLen) {
                        val headerRead = readVarint(input) ?: break
                        val header = headerRead.first
                        pos += headerRead.second
                        val fieldNumber = header ushr 3
                        val wireType = (header and 0x07L).toInt()
                        if (fieldNumber == 1L && wireType == 2) {
                            val lenRead = readVarint(input) ?: break
                            val entryLen = lenRead.first
                            pos += lenRead.second
                            if (entryLen < 0L || entryLen > fileLen - pos) break
                            val entryEnd = pos + entryLen
                            while (pos < entryEnd) {
                                val innerRead = readVarint(input) ?: break
                                val innerHeader = innerRead.first
                                pos += innerRead.second
                                val innerField = innerHeader ushr 3
                                val innerWire = (innerHeader and 0x07L).toInt()
                                if (innerField == 1L && innerWire == 2) {
                                    val strLenRead = readVarint(input) ?: break
                                    val strLen = strLenRead.first
                                    pos += strLenRead.second
                                    if (strLen < 0L || strLen > entryEnd - pos || strLen > 256L) {
                                        break
                                    }
                                    val bytes = ByteArray(strLen.toInt())
                                    if (!readFully(input, bytes)) break
                                    pos += strLen
                                    val code = String(bytes, Charsets.UTF_8).trim().lowercase(Locale.ROOT)
                                    if (code.isNotEmpty()) {
                                        tags.add(code)
                                    }
                                    break
                                } else {
                                    val skipped = skipField(input, innerWire, entryEnd - pos) ?: break
                                    pos += skipped
                                }
                            }
                            val remaining = entryEnd - pos
                            if (remaining > 0L) {
                                if (!skipFully(input, remaining)) break
                                pos += remaining
                            }
                        } else {
                            val skipped = skipField(input, wireType, fileLen - pos) ?: break
                            pos += skipped
                        }
                    }
                }
                val result = tags.toSet()
                geoCategoriesCache[file.absolutePath] = stamp to result
                result
            }.getOrDefault(emptySet())
        }

        private fun readVarint(input: InputStream): Pair<Long, Long>? {
            var result = 0L
            var shift = 0
            var bytesRead = 0L
            while (shift < 64) {
                val b = input.read()
                if (b < 0) return null
                bytesRead++
                result = result or ((b.toLong() and 0x7FL) shl shift)
                if ((b and 0x80) == 0) return result to bytesRead
                shift += 7
            }
            return null
        }

        private fun readFully(input: InputStream, target: ByteArray): Boolean {
            var offset = 0
            while (offset < target.size) {
                val n = input.read(target, offset, target.size - offset)
                if (n < 0) return false
                offset += n
            }
            return true
        }

        private fun skipFully(input: InputStream, count: Long): Boolean {
            var remaining = count
            while (remaining > 0L) {
                val skipped = input.skip(remaining)
                if (skipped > 0L) {
                    remaining -= skipped
                } else {
                    if (input.read() < 0) return false
                    remaining--
                }
            }
            return true
        }

        private fun skipField(input: InputStream, wireType: Int, limit: Long): Long? {
            return when (wireType) {
                0 -> readVarint(input)?.second
                1 -> if (8L > limit || !skipFully(input, 8L)) null else 8L
                2 -> {
                    val lenRead = readVarint(input) ?: return null
                    val len = lenRead.first
                    val consumed = lenRead.second
                    if (len < 0L || len > limit - consumed || !skipFully(input, len)) null else consumed + len
                }
                5 -> if (4L > limit || !skipFully(input, 4L)) null else 4L
                else -> null
            }
        }
    }

    val geoPreferencesFlow: Flow<GeoPreferencesState> =
        context.geoPrefsDataStore.data.map { prefs ->
            buildStateFromPrefs(prefs)
        }.flowOn(Dispatchers.IO).distinctUntilChanged()

    private fun buildStateFromPrefs(prefs: Preferences): GeoPreferencesState {
        val rules = GeoRoutingRules(
            blockAds = prefs[KEY_RULE_BLOCK_ADS] ?: false,
            blockAdsRu = prefs[KEY_RULE_BLOCK_ADS_RU] ?: false,
            bypassRu = prefs[KEY_RULE_BYPASS_RU] ?: false,
            bypassIr = prefs[KEY_RULE_BYPASS_IR] ?: false,
            bypassCn = prefs[KEY_RULE_BYPASS_CN] ?: false
        )
        val metaMap = GeoPack.entries.associateWith { pack ->
            GeoPackMeta(
                downloadedTag = prefs[packDownloadedTagKey(pack)],
                latestTag = prefs[packLatestTagKey(pack)],
                repoUpdatedAtText = prefs[packRepoUpdatedAtKey(pack)],
                lastLocalUpdateMs = prefs[packLocalUpdateMsKey(pack)] ?: 0L
            )
        }
        val (installedNames, totalBytes) = scanInstalledManagedFiles()
        return GeoPreferencesState(
            routingRules = rules,
            packMeta = metaMap,
            installedFileNames = installedNames,
            totalInstalledBytes = totalBytes
        )
    }

    fun getGeoDatDir(): File = File(context.filesDir, "xray_dat").apply { mkdirs() }

    fun getRulesDir(): File = File(context.filesDir, "rules").apply { mkdirs() }

    fun getRuAdListCacheFile(): File = File(getRulesDir(), RU_ADLIST_CACHE_FILE_NAME)

    fun readCachedRuAdListDomains(): Set<String> {
        val file = getRuAdListCacheFile()
        if (!file.isFile) {
            ruAdListCache = null
            return emptySet()
        }
        val fileLen = file.length()
        if (fileLen <= 0L) {
            ruAdListCache = null
            return emptySet()
        }
        val stamp = FileStamp(file.absolutePath, fileLen, file.lastModified())
        ruAdListCache?.let { (cachedStamp, cachedDomains) ->
            if (cachedStamp == stamp) return cachedDomains
        }
        return runCatching {
            val loaded = file.bufferedReader(Charsets.UTF_8).useLines { seq ->
                seq.map { it.trim().lowercase(Locale.ROOT) }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                    .toCollection(LinkedHashSet())
            }
            ruAdListCache = stamp to loaded
            loaded
        }.getOrDefault(emptySet())
    }

    suspend fun syncRuAdListCache(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val fetchedResults = coroutineScope {
                RU_ADLIST_URLS.map { url ->
                    async {
                        runCatching {
                            val request = Request.Builder()
                                .url(url)
                                .get()
                                .cacheControl(CacheControl.FORCE_NETWORK)
                                .header("User-Agent", "VMergeVPN-Android/1.0")
                                .build()
                            httpClient.newCall(request).execute().use { response ->
                                if (!response.isSuccessful) {
                                    throw IOException("HTTP ${response.code}: ${response.message}")
                                }
                                response.body?.string().orEmpty()
                            }
                        }
                    }
                }.awaitAll()
            }
            val rawLists = mutableListOf<String>()
            var lastError: Throwable? = null
            fetchedResults.forEach { res ->
                res.onSuccess { body ->
                    if (body.isNotBlank()) rawLists.add(body)
                }.onFailure { err ->
                    lastError = err
                }
            }
            if (rawLists.isEmpty()) {
                throw (lastError ?: IOException("Empty response from RU AdList sources"))
            }
            val domains = parseRuAdListDomains(rawLists)
            if (domains.isEmpty()) {
                throw IOException("No valid domain rules parsed from RU AdList")
            }
            val target = getRuAdListCacheFile()
            val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
            synchronized(fileCommitLock) {
                try {
                    temp.writeText(domains.joinToString("\n"), Charsets.UTF_8)
                    if (target.exists()) target.delete()
                    if (!temp.renameTo(target)) {
                        temp.copyTo(target, overwrite = true)
                        temp.delete()
                    }
                    invalidateFileCaches(target.absolutePath)
                } finally {
                    if (temp.exists()) runCatching { temp.delete() }
                }
            }
            AppLogStore.info("RULES", "RU ads rules loaded: ${domains.size} domains")
            domains.size
        }.onFailure { err ->
            val reason = err.message ?: err.javaClass.simpleName
            val cachedCount = readCachedRuAdListDomains().size
            if (cachedCount > 0) {
                AppLogStore.warn("RULES", "RU ads rules load failed: $reason (fallback cache: $cachedCount domains)")
            } else {
                AppLogStore.error("RULES", "RU ads rules load failed: $reason")
            }
        }
    }

    private fun scanInstalledManagedFiles(): Pair<Set<String>, Long> {
        val dir = getGeoDatDir()
        val names = linkedSetOf<String>()
        var total = 0L
        ALL_MANAGED_FILES.forEach { fileName ->
            val file = File(dir, fileName)
            if (file.isFile && file.length() > 0L) {
                names.add(fileName)
                total += file.length()
            }
        }
        val ruAdListFile = File(File(context.filesDir, "rules"), RU_ADLIST_CACHE_FILE_NAME)
        if (ruAdListFile.isFile && ruAdListFile.length() > 0L) {
            total += ruAdListFile.length()
        }
        return names to total
    }

    fun cleanupUnusedFiles(rules: GeoRoutingRules): Boolean {
        var deletedAny = false
        synchronized(fileCommitLock) {
            val dir = getGeoDatDir()
            val keep = rules.requiredFileNames()
            dir.listFiles()?.forEach { file ->
                if (!file.isFile) return@forEach
                val name = file.name
                val isActiveTemp = file.absolutePath in activeTempPaths
                if (isActiveTemp) return@forEach
                if (name.endsWith(".tmp") || (name in ALL_MANAGED_FILES && name !in keep)) {
                    if (runCatching { file.delete() }.getOrDefault(false)) {
                        invalidateFileCaches(file.absolutePath)
                        deletedAny = true
                    }
                }
            }
            if (!rules.blockAdsRu) {
                val ruAdListFile = File(File(context.filesDir, "rules"), RU_ADLIST_CACHE_FILE_NAME)
                if (ruAdListFile.isFile && runCatching { ruAdListFile.delete() }.getOrDefault(false)) {
                    invalidateFileCaches(ruAdListFile.absolutePath)
                    deletedAny = true
                }
            }
        }
        return deletedAny
    }

    private fun clearPackMetadata(prefs: MutablePreferences, pack: GeoPack) {
        prefs.remove(packDownloadedTagKey(pack))
        prefs.remove(packLatestTagKey(pack))
        prefs.remove(packRepoUpdatedAtKey(pack))
        prefs.remove(packLocalUpdateMsKey(pack))
    }

    suspend fun setRoutingRule(rule: GeoRoutingRule, enabled: Boolean): GeoRoutingRules {
        val key = when (rule) {
            GeoRoutingRule.BLOCK_ADS -> KEY_RULE_BLOCK_ADS
            GeoRoutingRule.BLOCK_ADS_RU -> KEY_RULE_BLOCK_ADS_RU
            GeoRoutingRule.BYPASS_RU -> KEY_RULE_BYPASS_RU
            GeoRoutingRule.BYPASS_IR -> KEY_RULE_BYPASS_IR
            GeoRoutingRule.BYPASS_CN -> KEY_RULE_BYPASS_CN
        }
        var updatedRules = GeoRoutingRules()
        context.geoPrefsDataStore.edit { prefs ->
            prefs[key] = enabled
            updatedRules = GeoRoutingRules(
                blockAds = prefs[KEY_RULE_BLOCK_ADS] ?: false,
                blockAdsRu = prefs[KEY_RULE_BLOCK_ADS_RU] ?: false,
                bypassRu = prefs[KEY_RULE_BYPASS_RU] ?: false,
                bypassIr = prefs[KEY_RULE_BYPASS_IR] ?: false,
                bypassCn = prefs[KEY_RULE_BYPASS_CN] ?: false
            )
            // Remove metadata for any pack that is no longer enabled.
            val activePacks = updatedRules.requiredPacks()
            GeoPack.entries.forEach { pack ->
                if (pack !in activePacks) {
                    clearPackMetadata(prefs, pack)
                }
            }
            prefs[KEY_STORAGE_REVISION] = System.currentTimeMillis()
        }
        val deletedAny = withContext(Dispatchers.IO) {
            cleanupUnusedFiles(updatedRules)
        }
        // Only bump revision a second time when disk cleanup actually removed files.
        if (deletedAny) {
            context.geoPrefsDataStore.edit { prefs ->
                prefs[KEY_STORAGE_REVISION] = System.nanoTime()
            }
        }
        return updatedRules
    }

    suspend fun checkUpdatesForActiveRules(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val state = geoPreferencesFlow.first()
            cleanupUnusedFiles(state.routingRules)
            val activePacks = state.activePacks
            if (activePacks.isEmpty()) return@runCatching 0

            val packResults = coroutineScope {
                activePacks.map { pack ->
                    async { pack to runCatching { fetchReleaseInfo(pack.repo) } }
                }.awaitAll()
            }
            var outdatedCount = 0
            val fetched = mutableMapOf<GeoPack, GeoReleaseInfo>()
            var firstError: Throwable? = null
            packResults.forEach { (pack, res) ->
                res.onSuccess { fetched[pack] = it }
                    .onFailure { if (firstError == null) firstError = it }
            }

            val errorToThrow = firstError
            if (fetched.isEmpty() && errorToThrow != null) {
                throw errorToThrow
            }

            context.geoPrefsDataStore.edit { prefs ->
                fetched.forEach { (pack, info) ->
                    prefs[packLatestTagKey(pack)] = info.tag
                    prefs[packRepoUpdatedAtKey(pack)] = info.publishedAtDisplay
                    val downloadedTag = prefs[packDownloadedTagKey(pack)]
                    if (isPackUpdateAvailable(downloadedTag, info.tag)) {
                        outdatedCount++
                    }
                }
                prefs[KEY_STORAGE_REVISION] = System.nanoTime()
            }
            outdatedCount
        }
    }

    suspend fun syncAndUpdateActiveGeoFiles(
        rulesOverride: GeoRoutingRules? = null,
        onlyOutdatedOrMissing: Boolean = true
    ): Result<List<GeoReleaseInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val currentState = geoPreferencesFlow.first()
            val rules = rulesOverride ?: currentState.routingRules
            cleanupUnusedFiles(rules)

            val activePacks = rules.requiredPacks()
            if (activePacks.isEmpty()) {
                context.geoPrefsDataStore.edit { prefs ->
                    GeoPack.entries.forEach { clearPackMetadata(prefs, it) }
                    prefs[KEY_STORAGE_REVISION] = System.nanoTime()
                }
                return@runCatching emptyList()
            }

            val datDir = getGeoDatDir()
            val updatedPairs = coroutineScope {
                val packDeferreds = activePacks.map { pack ->
                    async<Pair<GeoPack, GeoReleaseInfo>?> {
                        val filesForPack = requiredFilesForPack(pack, rules)
                        val missingFiles = filesForPack.filter { (fileName, _) ->
                            val f = File(datDir, fileName)
                            !f.isFile || f.length() <= 0L
                        }
                        val meta = currentState.packMeta[pack] ?: GeoPackMeta()
                        val isOutdated = isPackUpdateAvailable(meta.downloadedTag, meta.latestTag)

                        if (onlyOutdatedOrMissing && missingFiles.isEmpty() && !isOutdated) {
                            return@async null
                        }

                        val info = fetchReleaseInfo(pack.repo)
                        val isNewerThanDownloaded = !meta.downloadedTag.equals(info.tag, ignoreCase = true)
                        val targetsToDownload = if (!onlyOutdatedOrMissing || isNewerThanDownloaded) {
                            filesForPack
                        } else {
                            missingFiles
                        }

                        val committedFlags = coroutineScope {
                            targetsToDownload.map { (fileName, isGeoIp) ->
                                async {
                                    val url = if (isGeoIp) info.geoipUrl else info.geositeUrl
                                    downloadFileAtomically(
                                        url = url,
                                        destination = File(datDir, fileName),
                                        shouldCommit = {
                                            fileName in geoPreferencesFlow.first().routingRules.requiredFileNames()
                                        }
                                    )
                                }
                            }.awaitAll()
                        }

                        val allCommitted = committedFlags.all { it }
                        val allRequiredPresent = filesForPack.all { (fileName, _) ->
                            val file = File(datDir, fileName)
                            file.isFile && file.length() > 0L
                        }
                        if (targetsToDownload.isNotEmpty() && (!allCommitted || !allRequiredPresent)) {
                            AppLogStore.warn(
                                "RULES",
                                "Geo pack update incomplete (${pack.shortLabel}): committed=${committedFlags.count { it }}/${targetsToDownload.size}"
                            )
                            return@async null
                        }
                        pack to info
                    }
                }

                val ruAdListDeferred = if (rules.blockAdsRu) {
                    val cacheFile = getRuAdListCacheFile()
                    val isMissing = !cacheFile.isFile || cacheFile.length() <= 0L
                    val isStale = !isMissing &&
                        (System.currentTimeMillis() - cacheFile.lastModified()) > RU_ADLIST_MAX_AGE_MS
                    if (!onlyOutdatedOrMissing || isMissing || isStale) {
                        async { syncRuAdListCache() }
                    } else null
                } else null

                val results = packDeferreds.awaitAll().filterNotNull()
                ruAdListDeferred?.await()
                results
            }

            val now = System.currentTimeMillis()
            context.geoPrefsDataStore.edit { prefs ->
                updatedPairs.forEach { (pack, info) ->
                    prefs[packDownloadedTagKey(pack)] = info.tag
                    prefs[packLatestTagKey(pack)] = info.tag
                    prefs[packRepoUpdatedAtKey(pack)] = info.publishedAtDisplay
                    prefs[packLocalUpdateMsKey(pack)] = now
                }
                prefs[KEY_STORAGE_REVISION] = System.nanoTime()
            }
            updatedPairs.map { it.second }
        }
    }

    fun readInstalledTagsForRules(rules: GeoRoutingRules): GeoInstalledTags {
        if (!rules.hasAnyEnabled) return GeoInstalledTags()
        val dir = getGeoDatDir()
        return GeoInstalledTags(
            globalSiteTags = if (rules.blockAds || rules.bypassCn) {
                readAvailableGeoCategories(File(dir, GeoRoutingRules.FILE_GEOSITE_GLOBAL))
            } else emptySet(),
            cnIpTags = if (rules.bypassCn) {
                readAvailableGeoCategories(File(dir, GeoRoutingRules.FILE_GEOIP_CN))
            } else emptySet(),
            ruSiteTags = if (rules.bypassRu || rules.blockAdsRu) {
                readAvailableGeoCategories(File(dir, GeoRoutingRules.FILE_GEOSITE_RU))
            } else emptySet(),
            ruIpTags = if (rules.bypassRu) {
                readAvailableGeoCategories(File(dir, GeoRoutingRules.FILE_GEOIP_RU))
            } else emptySet(),
            irSiteTags = if (rules.bypassIr) {
                readAvailableGeoCategories(File(dir, GeoRoutingRules.FILE_GEOSITE_IR))
            } else emptySet(),
            irIpTags = if (rules.bypassIr) {
                readAvailableGeoCategories(File(dir, GeoRoutingRules.FILE_GEOIP_IR))
            } else emptySet(),
            ruAdsDomains = if (rules.blockAdsRu) {
                readCachedRuAdListDomains()
            } else emptySet()
        )
    }

    private fun fetchReleaseInfo(repo: String): GeoReleaseInfo {
        val apiUrl = "https://api.github.com/repos/$repo/releases/latest"
        val request = Request.Builder()
            .url(apiUrl)
            .get()
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .build()

        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val body = response.body?.string().orEmpty()
            parseGitHubReleaseJson(body, repo)
                ?: throw IOException("Invalid release metadata from source")
        }
    }

    private suspend fun downloadFileAtomically(
        url: String,
        destination: File,
        shouldCommit: suspend () -> Boolean = { true }
    ): Boolean {
        val parentDir = destination.parentFile ?: getGeoDatDir()
        parentDir.mkdirs()
        val tempFile = File(parentDir, "${destination.name}.${UUID.randomUUID()}.tmp")
        markTempFileActive(tempFile)
        val request = Request.Builder()
            .url(url)
            .get()
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", "VMergeVPN-Android/1.0")
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}: ${response.message}")
                }
                val body = response.body ?: throw IOException("Empty response body for ${destination.name}")
                parentDir.mkdirs()
                tempFile.outputStream().use { output ->
                    body.byteStream().use { input ->
                        val copied = input.copyTo(output)
                        if (copied <= 0L) {
                            throw IOException("Downloaded ${destination.name} is empty")
                        }
                    }
                }
            }
            if (!shouldCommit()) {
                runCatching { tempFile.delete() }
                return false
            }
            synchronized(fileCommitLock) {
                parentDir.mkdirs()
                if (!tempFile.isFile) {
                    throw IOException("Temporary file missing after download: ${destination.name}")
                }
                if (destination.exists()) {
                    destination.delete()
                }
                if (!tempFile.renameTo(destination)) {
                    tempFile.copyTo(destination, overwrite = true)
                    tempFile.delete()
                }
                invalidateFileCaches(destination.absolutePath)
            }
            return true
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        } finally {
            unmarkTempFileActive(tempFile)
            if (tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
        }
    }
}
