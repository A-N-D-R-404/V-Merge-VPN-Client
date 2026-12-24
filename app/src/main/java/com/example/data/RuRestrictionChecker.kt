package com.example.data

import com.example.model.RuRestrictionStatus
import com.example.model.SiteProbeCategory
import com.example.model.SiteProbeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class RuRestrictionChecker(
    private val httpClient: OkHttpClient = defaultOkHttpClient(),
    private val probeOverride: (suspend () -> List<SiteProbeResult>)? = null
) {
    data class ProbeTarget(
        val label: String,
        val url: String,
        val category: SiteProbeCategory
    )

    companion object {
        const val CHECK_INTERVAL_MS = 15_000L
        private const val PROBE_TIMEOUT_MS = 4_000L

        val DEFAULT_TARGETS = listOf(
            ProbeTarget(
                label = "ya.ru",
                url = "https://ya.ru",
                category = SiteProbeCategory.RUSSIAN
            ),
            ProbeTarget(
                label = "vk.com",
                url = "https://vk.com",
                category = SiteProbeCategory.RUSSIAN
            ),
            ProbeTarget(
                label = "Cloudflare",
                url = "https://cp.cloudflare.com/generate_204",
                category = SiteProbeCategory.FOREIGN
            ),
            ProbeTarget(
                label = "GitHub",
                url = "https://github.com",
                category = SiteProbeCategory.FOREIGN
            )
        )

        private fun defaultOkHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .writeTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(PROBE_TIMEOUT_MS + 1_000L, TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .build()

        internal fun classifyResults(sites: List<SiteProbeResult>): RuRestrictionStatus {
            if (sites.isEmpty()) return RuRestrictionStatus.IDLE
            val ruSites = sites.filter { it.category == SiteProbeCategory.RUSSIAN }
            val foreignSites = sites.filter { it.category == SiteProbeCategory.FOREIGN }
            val ruUp = ruSites.count { it.reachable }
            val foreignUp = foreignSites.count { it.reachable }

            return when {
                ruUp == 0 && foreignUp == 0 -> RuRestrictionStatus.OFFLINE
                ruUp > 0 && foreignSites.isNotEmpty() && foreignUp == 0 -> RuRestrictionStatus.RESTRICTED
                foreignSites.isNotEmpty() && foreignUp == foreignSites.size && ruUp > 0 -> RuRestrictionStatus.UNRESTRICTED
                else -> RuRestrictionStatus.PARTIAL
            }
        }
    }

    suspend fun checkNow(): Pair<RuRestrictionStatus, List<SiteProbeResult>> = withContext(Dispatchers.IO) {
        val results = if (probeOverride != null) {
            probeOverride.invoke()
        } else {
            coroutineScope {
                DEFAULT_TARGETS.map { target ->
                    async { probeTarget(target) }
                }.awaitAll()
            }
        }
        classifyResults(results) to results
    }

    private fun probeTarget(target: ProbeTarget): SiteProbeResult {
        val startNs = System.nanoTime()
        return try {
            val request = Request.Builder()
                .url(target.url)
                .get()
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                )
                .header("Connection", "close")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val isHttpsOk = !request.url.isHttps || response.handshake != null
                val ok = isHttpsOk && response.code in 200..399
                SiteProbeResult(
                    label = target.label,
                    url = target.url,
                    category = target.category,
                    reachable = ok,
                    latencyMs = if (ok) elapsedMs else null,
                    httpCode = response.code
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            SiteProbeResult(
                label = target.label,
                url = target.url,
                category = target.category,
                reachable = false,
                latencyMs = null,
                httpCode = null
            )
        }
    }
}
