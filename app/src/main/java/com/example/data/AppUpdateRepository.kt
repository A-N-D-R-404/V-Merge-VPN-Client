package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class AppReleaseUpdate(
    val versionName: String,
    val tagName: String,
    val changelog: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long
)

sealed interface AppUpdateDownloadState {
    data object Idle : AppUpdateDownloadState
    data class Downloading(
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateDownloadState
    data class ReadyToInstall(
        val apkFile: File,
        val release: AppReleaseUpdate
    ) : AppUpdateDownloadState
    data class Error(val message: String) : AppUpdateDownloadState
}

class AppUpdateRepository(
    private val context: Context,
    private val repoSlug: String = DEFAULT_GITHUB_REPO,
    private val httpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        const val DEFAULT_GITHUB_REPO = "A-N-D-R-404/V-Merge-VPN-Client"
        const val MIN_VALID_APK_BYTES = 1_048_576L // 1 MB
        const val UPDATE_CACHE_TTL_MS = 90L * 60L * 1000L // 1.5 hours (avoids GitHub 60/hr rate limit)
        private const val API_TIMEOUT_SEC = 12L
        private const val API_CALL_TIMEOUT_SEC = 15L
        private const val PREFS_NAME = "app_update_cache"
        private const val KEY_CACHED_JSON = "cached_release_json"
        private const val KEY_CACHED_AT_MS = "cached_at_ms"

        // GitHub Release отдаёт APK через 302-редирект на CDN.
        // release-assets.githubusercontent.com нужно явно разрешить.
        private val ALLOWED_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
        )

        private fun defaultOkHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()

        internal fun parseSemverParts(rawVersion: String): List<Int> {
            val cleaned = rawVersion.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            if (cleaned.isEmpty()) return emptyList()
            return cleaned.split('.').mapNotNull { it.trim().toIntOrNull() }
        }

        /**
         * Numeric semver comparison (e.g. "v1.42" > "1.41", "v1.2.10" > "1.2.9").
         */
        internal fun compareSemver(remoteVersion: String, currentVersion: String): Int {
            val a = parseSemverParts(remoteVersion)
            val b = parseSemverParts(currentVersion)
            if (a.isEmpty() || b.isEmpty()) return 0
            val maxLen = maxOf(a.size, b.size, 3)
            for (i in 0 until maxLen) {
                val ai = a.getOrElse(i) { 0 }
                val bi = b.getOrElse(i) { 0 }
                if (ai != bi) return ai.compareTo(bi)
            }
            return 0
        }

        /**
         * Strict HTTPS + host whitelist check for GitHub Release APK URLs.
         */
        internal fun isAllowedApkUrl(rawUrl: String): Boolean {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return false
            val parsed = trimmed.toHttpUrlOrNull() ?: return false
            if (!parsed.scheme.equals("https", ignoreCase = true)) return false
            val host = parsed.host.lowercase(Locale.ROOT)
            if (host !in ALLOWED_HOSTS) return false
            val lastSegment = parsed.encodedPath.substringAfterLast('/').lowercase(Locale.ROOT)
            return lastSegment.endsWith(".apk")
        }

        internal fun isAllowedDownloadHost(rawUrl: String): Boolean {
            val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
            if (!parsed.scheme.equals("https", ignoreCase = true)) return false
            return parsed.host.lowercase(Locale.ROOT) in ALLOWED_HOSTS
        }

        internal fun formatMb(bytes: Long): String =
            String.format(Locale.US, "%.1f", bytes / (1024.0 * 1024.0))

        internal fun buildTargetApkFileName(versionName: String): String {
            val safeVersion = versionName.trim()
                .removePrefix("v")
                .removePrefix("V")
                .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                .ifBlank { "latest" }
            return "app-v$safeVersion.apk"
        }

        private data class ParsedApkAsset(
            val name: String,
            val url: String,
            val size: Long
        )

        internal fun parseLatestReleaseJson(
            rawJson: String,
            currentVersion: String
        ): AppReleaseUpdate? {
            val obj = JSONObject(rawJson)
            val tagName = obj.optString("tag_name", "").trim()
            if (tagName.isEmpty()) return null
            if (compareSemver(tagName, currentVersion) <= 0) return null

            val assets = obj.optJSONArray("assets") ?: return null
            val candidates = mutableListOf<ParsedApkAsset>()
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "").trim()
                val url = asset.optString("browser_download_url", "").trim()
                val size = asset.optLong("size", 0L)
                if (!name.lowercase(Locale.ROOT).endsWith(".apk")) continue
                if (!isAllowedApkUrl(url)) continue
                if (size in 1L until MIN_VALID_APK_BYTES) continue
                candidates += ParsedApkAsset(name = name, url = url, size = size)
            }
            // Prefer arm64 -> universal -> first valid .apk asset
            val chosen = candidates.firstOrNull { it.name.contains("arm64", ignoreCase = true) }
                ?: candidates.firstOrNull { it.name.contains("universal", ignoreCase = true) }
                ?: candidates.firstOrNull()
                ?: return null

            val normalizedVersion = tagName.removePrefix("v").removePrefix("V").trim()
            val body = obj.optString("body", "").trim()
            return AppReleaseUpdate(
                versionName = normalizedVersion,
                tagName = tagName,
                changelog = body,
                apkUrl = chosen.url,
                apkName = chosen.name,
                apkSizeBytes = chosen.size
            )
        }

        fun isValidApkFile(file: File): Boolean {
            return file.isFile &&
                file.name.lowercase(Locale.ROOT).endsWith(".apk") &&
                file.length() >= MIN_VALID_APK_BYTES
        }

        fun canInstallPackages(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.packageManager.canRequestPackageInstalls()
            } else {
                true
            }
        }

        fun createUnknownSourcesSettingsIntent(context: Context): Intent {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }

        fun createInstallIntent(context: Context, apkFile: File): Intent {
            require(isValidApkFile(apkFile)) {
                "Invalid APK file: ${apkFile.name} (${apkFile.length()} bytes)"
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    private val cachePrefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val apiHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(API_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(API_TIMEOUT_SEC, TimeUnit.SECONDS)
            .callTimeout(API_CALL_TIMEOUT_SEC, TimeUnit.SECONDS)
            .build()
    }

    fun getUpdatesDir(): File = File(context.filesDir, "updates").apply { mkdirs() }

    /**
     * Removes stale APK and temporary .part files from filesDir/updates/.
     */
    fun cleanupOldApks(keepFileName: String? = null) {
        runCatching {
            val dir = File(context.filesDir, "updates")
            if (!dir.exists()) return
            dir.listFiles()?.forEach { file ->
                if (keepFileName != null && file.name == keepFileName) return@forEach
                if (file.name.endsWith(".apk", ignoreCase = true) || file.name.endsWith(".part", ignoreCase = true)) {
                    file.delete()
                }
            }
        }
    }

    suspend fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
        forceRefresh: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): Result<AppReleaseUpdate?> = withContext(Dispatchers.IO) {
        val localClean = currentVersion.trim().removePrefix("v").removePrefix("V")
        AppLogStore.info("UPDATE", "check start")
        runCatching {
            val cachedJson = cachePrefs.getString(KEY_CACHED_JSON, null)
            val cachedAtMs = cachePrefs.getLong(KEY_CACHED_AT_MS, 0L)
            val isCacheFresh = !forceRefresh &&
                !cachedJson.isNullOrBlank() &&
                cachedAtMs > 0L &&
                (nowMs - cachedAtMs) in 0L until UPDATE_CACHE_TTL_MS

            val rawJson = if (isCacheFresh && cachedJson != null) {
                cachedJson
            } else {
                val apiUrl = "https://api.github.com/repos/$repoSlug/releases/latest"
                val request = Request.Builder()
                    .url(apiUrl)
                    .get()
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "VMergeVPN-Android/$localClean")
                    .build()

                apiHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code}: ${response.message}")
                    }
                    val body = response.body?.string().orEmpty()
                    cachePrefs.edit()
                        .putString(KEY_CACHED_JSON, body)
                        .putLong(KEY_CACHED_AT_MS, nowMs)
                        .apply()
                    body
                }
            }

            val remoteTag = runCatching {
                JSONObject(rawJson).optString("tag_name", "").trim()
            }.getOrDefault("")
            val remoteClean = remoteTag.removePrefix("v").removePrefix("V").ifBlank { "?" }
            val release = parseLatestReleaseJson(rawJson, localClean)
            if (release != null) {
                AppLogStore.info("UPDATE", "local=$localClean remote=${release.versionName} → update available")
            } else {
                AppLogStore.info("UPDATE", "local=$localClean remote=$remoteClean → up to date")
                // Remove obsolete downloaded APKs once app is already up to date.
                cleanupOldApks()
            }
            release
        }.onFailure { err ->
            val reason = err.message ?: err.javaClass.simpleName
            AppLogStore.warn("UPDATE", "check failed: $reason")
        }
    }

    suspend fun downloadApk(
        release: AppReleaseUpdate,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!isAllowedApkUrl(release.apkUrl)) {
            val err = SecurityException("Blocked untrusted APK URL: ${release.apkUrl}")
            AppLogStore.error("UPDATE", "download failed: ${err.message}")
            return@withContext Result.failure(err)
        }
        val updatesDir = getUpdatesDir()
        // Delete previous downloaded APKs before starting a new download.
        cleanupOldApks()
        val targetFileName = buildTargetApkFileName(release.versionName)
        val targetFile = File(updatesDir, targetFileName)
        val partFile = File(updatesDir, "$targetFileName.part")

        var callCancelHandle: okhttp3.Call? = null
        val cancellationRegistration = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                callCancelHandle?.cancel()
            }
        }

        try {
            val request = Request.Builder()
                .url(release.apkUrl)
                .get()
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", "VMergeVPN-Android/${BuildConfig.VERSION_NAME}")
                .build()

            val call = httpClient.newCall(request)
            callCancelHandle = call
            call.execute().use { response ->
                val finalUrl = response.request.url.toString()
                if (!isAllowedDownloadHost(finalUrl)) {
                    throw SecurityException("Redirected to untrusted host: ${response.request.url.host}")
                }
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}: ${response.message}")
                }
                val body = response.body ?: throw IOException("Empty APK response body")
                val reportedLength = body.contentLength()
                val totalBytes = when {
                    reportedLength > 0L -> reportedLength
                    release.apkSizeBytes > 0L -> release.apkSizeBytes
                    else -> -1L
                }

                if (partFile.exists()) partFile.delete()
                partFile.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastUiPercent = -1
                        var lastLoggedBucket = -1
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            val percent = if (totalBytes > 0L) {
                                ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            if (percent != lastUiPercent) {
                                lastUiPercent = percent
                                onProgress(percent, downloaded, totalBytes)
                            }
                            val logBucket = percent / 10
                            if (totalBytes > 0L && logBucket > lastLoggedBucket && percent in 1..99) {
                                lastLoggedBucket = logBucket
                                AppLogStore.info(
                                    "UPDATE",
                                    "downloading ${formatMb(downloaded)}/${formatMb(totalBytes)} MB ($percent%)"
                                )
                            }
                        }
                        out.flush()
                        if (downloaded < MIN_VALID_APK_BYTES) {
                            throw IOException("Downloaded APK is too small ($downloaded bytes)")
                        }
                        val resolvedTotal = if (totalBytes > 0L) totalBytes else downloaded
                        onProgress(100, downloaded, resolvedTotal)
                        AppLogStore.info(
                            "UPDATE",
                            "downloading ${formatMb(downloaded)}/${formatMb(resolvedTotal)} MB (100%)"
                        )
                    }
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            if (!isValidApkFile(targetFile)) {
                targetFile.delete()
                throw IOException("Downloaded file is not a valid APK")
            }
            cleanupOldApks(keepFileName = targetFile.name)
            AppLogStore.info("UPDATE", "download complete: ${targetFile.absolutePath}")
            Result.success(targetFile)
        } catch (ce: CancellationException) {
            runCatching { partFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            AppLogStore.error("UPDATE", "download failed: ${t.message ?: t.javaClass.simpleName}")
            Result.failure(t)
        } finally {
            cancellationRegistration?.dispose()
        }
    }
}
