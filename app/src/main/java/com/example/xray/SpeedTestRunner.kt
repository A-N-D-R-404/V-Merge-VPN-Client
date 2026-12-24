package com.example.xray

import com.example.data.AppLogStore
import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class SpeedTestRunner(
    private val latencyTester: ServerLatencyTester
) {
    companion object {
        private const val META_URL = "https://speed.cloudflare.com/meta"
        private const val PING_URL = "https://speed.cloudflare.com/__down?bytes=0"
        private val DOWNLOAD_URLS = listOf(
            "https://speed.cloudflare.com/__down?bytes=10000000",
            "https://speed.cloudflare.com/__down?bytes=5000000",
            "https://cachefly.cachefly.net/10mb.test",
            "https://proof.ovh.net/files/10Mb.dat"
        )
        private const val UPLOAD_URL = "https://speed.cloudflare.com/__up"
        private const val REFERER_URL = "https://speed.cloudflare.com/"

        private const val PING_SAMPLES = 4
        private const val DOWNLOAD_MAX_DURATION_MS = 7_000L
        private const val UPLOAD_MAX_BYTES = 4 * 1024 * 1024L // 4 MB
        private const val UPLOAD_MAX_DURATION_MS = 7_000L
        private const val UI_UPDATE_INTERVAL_MS = 200L
        private const val META_TIMEOUT_MS = 4_000L

        private const val UPLOAD_CONNECT_TIMEOUT_SEC = 10L
        private const val UPLOAD_WRITE_TIMEOUT_SEC = 15L
        private const val UPLOAD_READ_TIMEOUT_SEC = 15L
        private const val UPLOAD_CALL_TIMEOUT_SEC = 30L

        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        internal fun computeMbps(bytes: Long, elapsedNs: Long): Double {
            if (bytes <= 0L || elapsedNs <= 0L) return 0.0
            val seconds = elapsedNs / 1_000_000_000.0
            return (bytes * 8.0) / (seconds * 1_000_000.0)
        }

        internal fun computeJitterMs(samples: List<Long>): Long {
            if (samples.size < 2) return 0L
            var totalDiff = 0L
            for (i in 1 until samples.size) {
                totalDiff += abs(samples[i] - samples[i - 1])
            }
            return totalDiff / (samples.size - 1)
        }
    }

    suspend fun runSpeedTest(
        socksPort: Int,
        noTunnelError: String,
        networkError: String,
        onStateUpdate: (SpeedTestState) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (socksPort <= 0) {
            onStateUpdate(
                SpeedTestState(
                    phase = SpeedTestPhase.ERROR,
                    errorMessage = noTunnelError
                )
            )
            return@withContext
        }

        val client = latencyTester.buildSpeedTestSocks5Client(socksPort)
        var state = SpeedTestState(phase = SpeedTestPhase.PING, progress = 0.05f)
        onStateUpdate(state)

        try {
            val meta = fetchMetaBestEffort(client)
            if (meta != null) {
                state = state.copy(
                    exitIp = meta.exitIp,
                    serverLocation = meta.serverLocation,
                    exitCountryCode = meta.countryCode
                )
                onStateUpdate(state)
            }

            val pingSamples = mutableListOf<Long>()
            for (i in 0 until PING_SAMPLES) {
                if (!currentCoroutineContext().isActive) return@withContext
                val rtt = measureSinglePing(client)
                if (rtt != null) {
                    pingSamples.add(rtt)
                }
                val progress = 0.05f + ((i + 1).toFloat() / PING_SAMPLES) * 0.15f
                state = state.copy(
                    pingMs = pingSamples.minOrNull(),
                    jitterMs = if (pingSamples.size >= 2) computeJitterMs(pingSamples) else null,
                    progress = progress
                )
                onStateUpdate(state)
            }

            if (pingSamples.isEmpty()) {
                onStateUpdate(
                    state.copy(
                        phase = SpeedTestPhase.ERROR,
                        currentSpeedMbps = 0.0,
                        errorMessage = networkError
                    )
                )
                return@withContext
            }

            // Download
            state = state.copy(
                phase = SpeedTestPhase.DOWNLOAD,
                currentSpeedMbps = 0.0,
                progress = 0.20f
            )
            onStateUpdate(state)

            val downloadMbps = measureDownload(client) { liveMbps, phaseFraction ->
                state = state.copy(
                    currentSpeedMbps = liveMbps,
                    downloadMbps = liveMbps,
                    progress = 0.20f + phaseFraction.coerceIn(0f, 1f) * 0.40f
                )
                onStateUpdate(state)
            }
            if (!currentCoroutineContext().isActive) return@withContext

            if (downloadMbps == null) {
                onStateUpdate(
                    state.copy(
                        phase = SpeedTestPhase.ERROR,
                        currentSpeedMbps = 0.0,
                        errorMessage = networkError
                    )
                )
                return@withContext
            }

            // Плавный сброс после Download перед Upload
            onStateUpdate(
                state.copy(
                    currentSpeedMbps = 0.0,
                    downloadMbps = downloadMbps
                )
            )
            delay(150)

            state = state.copy(
                downloadMbps = downloadMbps,
                currentSpeedMbps = 0.0,
                phase = SpeedTestPhase.UPLOAD,
                progress = 0.60f
            )
            onStateUpdate(state)

            // Upload
            val uploadMbps = measureUploadWithRetry(client) { liveMbps, phaseFraction ->
                state = state.copy(
                    currentSpeedMbps = liveMbps,
                    uploadMbps = liveMbps,
                    progress = 0.60f + phaseFraction.coerceIn(0f, 1f) * 0.40f
                )
                onStateUpdate(state)
            }
            if (!currentCoroutineContext().isActive) return@withContext

            if (uploadMbps == null) {
                AppLogStore.warn("SPEEDTEST", "upload returned null after retry; completing with 0")
                onStateUpdate(
                    state.copy(
                        phase = SpeedTestPhase.COMPLETED,
                        currentSpeedMbps = 0.0,
                        downloadMbps = downloadMbps,
                        uploadMbps = 0.0,
                        progress = 1f,
                        errorMessage = null
                    )
                )
                return@withContext
            }

            onStateUpdate(
                state.copy(
                    phase = SpeedTestPhase.COMPLETED,
                    currentSpeedMbps = 0.0,
                    downloadMbps = downloadMbps,
                    uploadMbps = uploadMbps,
                    progress = 1f,
                    errorMessage = null
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            if (currentCoroutineContext().isActive) {
                onStateUpdate(
                    state.copy(
                        phase = SpeedTestPhase.ERROR,
                        currentSpeedMbps = 0.0,
                        errorMessage = networkError
                    )
                )
            }
        }
    }

    private data class SpeedTestMeta(
        val exitIp: String?,
        val serverLocation: String?,
        val countryCode: String?
    )

    private fun fetchMetaBestEffort(client: OkHttpClient): SpeedTestMeta? {
        return runCatching {
            val metaClient = client.newBuilder()
                .connectTimeout(META_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(META_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(META_TIMEOUT_MS + 1_000L, TimeUnit.MILLISECONDS)
                .build()
            val req = Request.Builder()
                .url(META_URL)
                .get()
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER_URL)
                .header("Connection", "close")
                .build()
            metaClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val body = res.body?.string().orEmpty()
                if (body.isBlank()) return null
                val json = JSONObject(body)
                val ip = json.optString("clientIp").takeIf { it.isNotBlank() }
                val city = json.optString("city").takeIf { it.isNotBlank() }
                val countryRaw = json.optString("country").takeIf { it.isNotBlank() }
                val countryCode = com.example.data.CountryResolver.normalizeIsoCode(countryRaw)
                val location = listOfNotNull(city, countryRaw).joinToString(", ").ifBlank { null }
                if (ip == null && location == null && countryCode == null) {
                    null
                } else {
                    SpeedTestMeta(ip, location, countryCode)
                }
            }
        }.getOrNull()
    }

    private fun measureSinglePing(client: OkHttpClient): Long? {
        return runCatching {
            val req = Request.Builder()
                .url(PING_URL)
                .get()
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER_URL)
                .header("Cache-Control", "no-store")
                .build()
            val startNs = System.nanoTime()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                res.body?.close()
                ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            }
        }.getOrNull()
    }

    private suspend fun measureDownload(
        client: OkHttpClient,
        onProgress: (liveMbps: Double, phaseFraction: Float) -> Unit
    ): Double? {
        val ctx = currentCoroutineContext()
        for (url in DOWNLOAD_URLS) {
            if (!ctx.isActive) return null
            val result = measureDownloadFromUrl(client, url, onProgress)
            if (result != null) return result
        }
        return null
    }

    private suspend fun measureDownloadFromUrl(
        client: OkHttpClient,
        url: String,
        onProgress: (liveMbps: Double, phaseFraction: Float) -> Unit
    ): Double? {
        val ctx = currentCoroutineContext()
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", USER_AGENT)
            .header("Referer", REFERER_URL)
            .header("Cache-Control", "no-store")
            .header("Accept-Encoding", "identity")
            .build()
        val call = client.newCall(req)
        return try {
            call.execute().use { res ->
                if (!res.isSuccessful) return null
                val body = res.body ?: return null
                val stream = body.byteStream()
                val expectedBytes = body.contentLength().takeIf { it > 0L } ?: 10_000_000L
                val buffer = ByteArray(16 * 1024)
                var totalBytes = 0L
                var smoothedMbps = 0.0
                val startNs = System.nanoTime()
                var lastReadNs = startNs
                var lastReadBytes = 0L
                var lastEmitNs = startNs
                val maxDurationNs = DOWNLOAD_MAX_DURATION_MS * 1_000_000L

                while (ctx.isActive) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    totalBytes += read

                    val nowNs = System.nanoTime()
                    val elapsedNs = nowNs - startNs
                    val deltaBytes = totalBytes - lastReadBytes
                    val deltaNs = nowNs - lastReadNs
                    if (deltaNs > 0L && deltaBytes > 0L) {
                        val instantMbps = computeMbps(deltaBytes, deltaNs)
                        smoothedMbps = if (smoothedMbps <= 0.0) instantMbps
                        else (smoothedMbps * 0.7 + instantMbps * 0.3)
                        lastReadNs = nowNs
                        lastReadBytes = totalBytes
                    }

                    if (nowNs - lastEmitNs >= UI_UPDATE_INTERVAL_MS * 1_000_000L && elapsedNs > 0L) {
                        lastEmitNs = nowNs
                        val timeFrac = elapsedNs.toFloat() / maxDurationNs.toFloat()
                        val bytesFrac = totalBytes.toFloat() / expectedBytes.toFloat()
                        onProgress(smoothedMbps, maxOf(timeFrac, bytesFrac).coerceIn(0f, 1f))
                    }

                    if (elapsedNs >= maxDurationNs) {
                        call.cancel()
                        break
                    }
                }

                val totalElapsedNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
                if (totalBytes <= 0L) {
                    null
                } else {
                    val finalMbps = computeMbps(totalBytes, totalElapsedNs)
                    onProgress(smoothedMbps.coerceAtLeast(finalMbps), 0.99f)
                    delay(150)
                    onProgress(0.0, 1f)
                    finalMbps
                }
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (_: IOException) {
            null
        }
    }

    private suspend fun measureUploadWithRetry(
        baseClient: OkHttpClient,
        onProgress: (liveMbps: Double, phaseFraction: Float) -> Unit
    ): Double? {
        val ctx = currentCoroutineContext()
        onProgress(0.0, 0f)
        val first = measureUploadOnce(baseClient, onProgress)
        if (first != null) return first
        if (!ctx.isActive) return null
        AppLogStore.info("SPEEDTEST", "upload retry #1")
        return measureUploadOnce(baseClient, onProgress)
    }

    private suspend fun measureUploadOnce(
        baseClient: OkHttpClient,
        onProgress: (liveMbps: Double, phaseFraction: Float) -> Unit
    ): Double? {
        val ctx = currentCoroutineContext()
        val chunk = ByteArray(16 * 1024) { 0x5A }
        var totalSent = 0L
        var smoothedMbps = 0.0
        val startNs = System.nanoTime()
        var lastFlushNs = startNs
        var lastFlushBytes = 0L
        var lastEmitNs = startNs
        val maxDurationNs = UPLOAD_MAX_DURATION_MS * 1_000_000L
        var timedOutEarly = false

        val requestBody = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()

            override fun writeTo(sink: BufferedSink) {
                while (ctx.isActive && totalSent < UPLOAD_MAX_BYTES) {
                    val toWrite = minOf(chunk.size.toLong(), UPLOAD_MAX_BYTES - totalSent).toInt()
                    sink.write(chunk, 0, toWrite)
                    totalSent += toWrite
                    sink.flush()

                    val nowNs = System.nanoTime()
                    val elapsedNs = nowNs - startNs
                    val deltaBytes = totalSent - lastFlushBytes
                    val deltaNs = nowNs - lastFlushNs
                    if (deltaNs > 0L && deltaBytes > 0L) {
                        val instantMbps = computeMbps(deltaBytes, deltaNs)
                        smoothedMbps = if (smoothedMbps <= 0.0) instantMbps
                        else (smoothedMbps * 0.7 + instantMbps * 0.3)
                        lastFlushNs = nowNs
                        lastFlushBytes = totalSent
                    }

                    if (nowNs - lastEmitNs >= UI_UPDATE_INTERVAL_MS * 1_000_000L && elapsedNs > 0L) {
                        lastEmitNs = nowNs
                        val timeFrac = elapsedNs.toFloat() / maxDurationNs.toFloat()
                        val bytesFrac = totalSent.toFloat() / UPLOAD_MAX_BYTES.toFloat()
                        onProgress(smoothedMbps, maxOf(timeFrac, bytesFrac).coerceIn(0f, 1f))
                    }
                    if (elapsedNs >= maxDurationNs) {
                        timedOutEarly = true
                        break
                    }
                }
                sink.flush()
            }
        }

        val req = Request.Builder()
            .url(UPLOAD_URL)
            .post(requestBody)
            .header("User-Agent", USER_AGENT)
            .header("Referer", REFERER_URL)
            .header("Cache-Control", "no-store")
            .header("Connection", "close")
            .build()

        val uploadClient = baseClient.newBuilder()
            .connectTimeout(UPLOAD_CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
            .writeTimeout(UPLOAD_WRITE_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(UPLOAD_READ_TIMEOUT_SEC, TimeUnit.SECONDS)
            .callTimeout(UPLOAD_CALL_TIMEOUT_SEC, TimeUnit.SECONDS)
            .build()

        val call = uploadClient.newCall(req)
        AppLogStore.info("SPEEDTEST", "upload start")
        return try {
            call.execute().use { res ->
                val elapsedNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
                AppLogStore.info(
                    "SPEEDTEST",
                    "upload sent=${totalSent}B elapsed=${elapsedNs / 1_000_000}ms code=${res.code}"
                )
                if (!res.isSuccessful && !timedOutEarly) return null
                if (totalSent <= 0L) return null
                val finalMbps = computeMbps(totalSent, elapsedNs)
                onProgress(smoothedMbps.coerceAtLeast(finalMbps), 0.99f)
                delay(150)
                onProgress(0.0, 1f)
                finalMbps
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (t: IOException) {
            AppLogStore.error("SPEEDTEST", "upload failed: ${t.message ?: t.javaClass.simpleName}")
            val elapsedNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
            if (timedOutEarly && totalSent > 0L) {
                computeMbps(totalSent, elapsedNs)
            } else {
                null
            }
        } catch (t: Throwable) {
            AppLogStore.error("SPEEDTEST", "upload failed: ${t.message ?: t.javaClass.simpleName}")
            null
        }
    }
}
