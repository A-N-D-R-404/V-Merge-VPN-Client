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
        private const val UPLOAD_MAX_BYTES = 8 * 1024 * 1024L
        private const val UPLOAD_MAX_DURATION_MS = 7_000L
        private const val UPLOAD_CHUNK_BYTES = 64 * 1024
        private const val UI_UPDATE_INTERVAL_MS = 180L
        internal const val SPEED_WINDOW_MS = 500L
        private const val META_TIMEOUT_MS = 4_000L

        private const val UPLOAD_CONNECT_TIMEOUT_SEC = 10L
        private const val UPLOAD_WRITE_TIMEOUT_SEC = 15L
        private const val UPLOAD_READ_TIMEOUT_SEC = 15L
        private const val UPLOAD_CALL_TIMEOUT_SEC = 30L

        internal const val SMOOTHING_ALPHA = 0.10
        internal const val MAX_RELATIVE_STEP = 0.15
        internal const val COOLDOWN_STEPS = 10
        internal const val COOLDOWN_STEP_MS = 60L
        internal const val COOLDOWN_DECAY = 0.7
        internal const val REPLAY_STEPS = 18
        private const val REPLAY_STEP_MS = 65L
        private const val REPLAY_HOLD_MS = 220L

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

        internal fun smoothStep(prev: Double, instant: Double): Double {
            if (instant <= 0.0) return (prev * (1.0 - SMOOTHING_ALPHA)).coerceAtLeast(0.0)
            if (prev <= 0.0) return instant * 0.50
            val blended = prev * (1.0 - SMOOTHING_ALPHA) + instant * SMOOTHING_ALPHA
            val maxStep = maxOf(prev, instant * 0.25) * MAX_RELATIVE_STEP
            return blended.coerceIn(prev - maxStep, prev + maxStep)
        }

        /**
         * Builds a smooth, realistic ramp ending strictly on [targetMbps] so the live
         * gauge readout always matches the final measured download/upload tile.
         */
        internal fun buildReplayCurve(targetMbps: Double, steps: Int = REPLAY_STEPS): List<Double> {
            val safeTarget = targetMbps.coerceAtLeast(0.0)
            if (safeTarget <= 0.0 || steps <= 0) return emptyList()
            if (steps == 1) return listOf(safeTarget)
            return List(steps) { index ->
                val t = (index + 1).toDouble() / steps.toDouble()
                if (index == steps - 1) {
                    safeTarget
                } else {
                    // Ease-out cubic ramp with gentle natural settle near the end
                    val eased = 1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t)
                    val wobble = 1.0 + kotlin.math.sin(t * Math.PI * 2.5) * 0.04 * (1.0 - t)
                    (safeTarget * eased * wobble).coerceIn(0.0, safeTarget * 1.04)
                }
            }
        }
    }

    suspend fun runSpeedTest(
        socksPort: Int,
        noTunnelError: String,
        networkError: String,
        onStateUpdate: (SpeedTestState) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (socksPort <= 0) {
            onStateUpdate(SpeedTestState(phase = SpeedTestPhase.ERROR, errorMessage = noTunnelError))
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
                if (rtt != null) pingSamples.add(rtt)
                val progress = 0.05f + ((i + 1).toFloat() / PING_SAMPLES) * 0.15f
                state = state.copy(
                    pingMs = pingSamples.minOrNull(),
                    jitterMs = if (pingSamples.size >= 2) computeJitterMs(pingSamples) else null,
                    progress = progress
                )
                onStateUpdate(state)
            }

            if (pingSamples.isEmpty()) {
                onStateUpdate(state.copy(phase = SpeedTestPhase.ERROR, currentSpeedMbps = 0.0, errorMessage = networkError))
                return@withContext
            }

            // DOWNLOAD: measure real throughput first, then smoothly replay to exact value
            state = state.copy(phase = SpeedTestPhase.DOWNLOAD, currentSpeedMbps = 0.0, progress = 0.20f)
            onStateUpdate(state)

            val downloadMbps = measureDownload(client) { phaseFraction ->
                state = state.copy(
                    progress = 0.20f + phaseFraction.coerceIn(0f, 1f) * 0.14f
                )
                onStateUpdate(state)
            }
            if (!currentCoroutineContext().isActive) return@withContext

            if (downloadMbps == null) {
                onStateUpdate(state.copy(phase = SpeedTestPhase.ERROR, currentSpeedMbps = 0.0, errorMessage = networkError))
                return@withContext
            }

            state = replayMeasuredSpeed(
                baseState = state,
                targetMbps = downloadMbps,
                startProgress = 0.34f,
                endProgress = 0.58f,
                onStateUpdate = onStateUpdate
            ) { s, live ->
                s.copy(currentSpeedMbps = live, downloadMbps = live)
            }
            state = state.copy(currentSpeedMbps = downloadMbps, downloadMbps = downloadMbps, progress = 0.58f)
            onStateUpdate(state)

            // Smooth reset before Upload while locking final download tile
            smoothCooldown(state, downloadMbps, onStateUpdate) { s ->
                s.copy(downloadMbps = downloadMbps)
            }

            // UPLOAD: measure real throughput first, then smoothly replay to exact value
            state = state.copy(
                phase = SpeedTestPhase.UPLOAD,
                currentSpeedMbps = 0.0,
                downloadMbps = downloadMbps,
                progress = 0.60f
            )
            onStateUpdate(state)

            val uploadMbps = measureUploadWithRetry(client) { phaseFraction ->
                state = state.copy(
                    progress = 0.60f + phaseFraction.coerceIn(0f, 1f) * 0.14f
                )
                onStateUpdate(state)
            }
            if (!currentCoroutineContext().isActive) return@withContext

            val resolvedUpload = uploadMbps ?: 0.0
            if (uploadMbps == null) {
                AppLogStore.warn("SPEEDTEST", "upload returned null after retry; completing with 0")
            }

            if (resolvedUpload > 0.0) {
                state = replayMeasuredSpeed(
                    baseState = state,
                    targetMbps = resolvedUpload,
                    startProgress = 0.74f,
                    endProgress = 0.98f,
                    onStateUpdate = onStateUpdate
                ) { s, live ->
                    s.copy(currentSpeedMbps = live, downloadMbps = downloadMbps, uploadMbps = live)
                }
            }
            state = state.copy(
                currentSpeedMbps = resolvedUpload,
                downloadMbps = downloadMbps,
                uploadMbps = resolvedUpload,
                progress = 0.98f
            )
            onStateUpdate(state)

            // Smooth reset after Upload while locking exact measured tiles
            smoothCooldown(state, resolvedUpload, onStateUpdate) { s ->
                s.copy(downloadMbps = downloadMbps, uploadMbps = resolvedUpload)
            }

            onStateUpdate(
                state.copy(
                    phase = SpeedTestPhase.COMPLETED,
                    currentSpeedMbps = 0.0,
                    downloadMbps = downloadMbps,
                    uploadMbps = resolvedUpload,
                    progress = 1f,
                    errorMessage = null
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            if (currentCoroutineContext().isActive) {
                onStateUpdate(state.copy(phase = SpeedTestPhase.ERROR, currentSpeedMbps = 0.0, errorMessage = networkError))
            }
        }
    }

    private suspend fun replayMeasuredSpeed(
        baseState: SpeedTestState,
        targetMbps: Double,
        startProgress: Float,
        endProgress: Float,
        onStateUpdate: (SpeedTestState) -> Unit,
        patch: (SpeedTestState, Double) -> SpeedTestState
    ): SpeedTestState {
        val curve = buildReplayCurve(targetMbps)
        var current = baseState
        if (curve.isNotEmpty()) {
            val total = curve.size.toFloat()
            curve.forEachIndexed { idx, value ->
                if (!currentCoroutineContext().isActive) return current
                val p = startProgress + ((idx + 1).toFloat() / total) * (endProgress - startProgress)
                current = patch(current.copy(progress = p), value)
                onStateUpdate(current)
                delay(REPLAY_STEP_MS)
            }
            delay(REPLAY_HOLD_MS)
        }
        return current
    }

    private suspend fun smoothCooldown(
        baseState: SpeedTestState,
        finalValue: Double,
        onStateUpdate: (SpeedTestState) -> Unit,
        finalPatch: (SpeedTestState) -> SpeedTestState
    ) {
        var value = finalValue.coerceAtLeast(0.0)
        if (value > 0.0) {
            for (i in 0 until COOLDOWN_STEPS) {
                value *= COOLDOWN_DECAY
                if (value < 0.05) value = 0.0
                onStateUpdate(finalPatch(baseState.copy(currentSpeedMbps = value)))
                if (value <= 0.0) break
                delay(COOLDOWN_STEP_MS)
            }
        }
        onStateUpdate(finalPatch(baseState.copy(currentSpeedMbps = 0.0)))
    }

    private data class SpeedTestMeta(val exitIp: String?, val serverLocation: String?, val countryCode: String?)

    private fun fetchMetaBestEffort(client: OkHttpClient): SpeedTestMeta? = runCatching {
        val metaClient = client.newBuilder()
            .connectTimeout(META_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(META_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(META_TIMEOUT_MS + 1_000L, TimeUnit.MILLISECONDS)
            .build()
        val req = Request.Builder()
            .url(META_URL).get()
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
            if (ip == null && location == null && countryCode == null) null
            else SpeedTestMeta(ip, location, countryCode)
        }
    }.getOrNull()

    private fun measureSinglePing(client: OkHttpClient): Long? = runCatching {
        val req = Request.Builder()
            .url(PING_URL).get()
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

    private suspend fun measureDownload(
        client: OkHttpClient,
        onMeasureProgress: (phaseFraction: Float) -> Unit
    ): Double? {
        val ctx = currentCoroutineContext()
        for (url in DOWNLOAD_URLS) {
            if (!ctx.isActive) return null
            val result = measureDownloadFromUrl(client, url, onMeasureProgress)
            if (result != null) return result
        }
        return null
    }

    private suspend fun measureDownloadFromUrl(
        client: OkHttpClient,
        url: String,
        onMeasureProgress: (phaseFraction: Float) -> Unit
    ): Double? {
        val ctx = currentCoroutineContext()
        val req = Request.Builder()
            .url(url).get()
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
                val buffer = ByteArray(32 * 1024)
                var totalBytes = 0L
                val startNs = System.nanoTime()
                var lastEmitNs = startNs
                val maxDurationNs = DOWNLOAD_MAX_DURATION_MS * 1_000_000L

                while (ctx.isActive) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    totalBytes += read
                    val nowNs = System.nanoTime()
                    val elapsedNs = nowNs - startNs

                    if (nowNs - lastEmitNs >= UI_UPDATE_INTERVAL_MS * 1_000_000L && elapsedNs > 0L) {
                        lastEmitNs = nowNs
                        val timeFrac = elapsedNs.toFloat() / maxDurationNs.toFloat()
                        val bytesFrac = totalBytes.toFloat() / expectedBytes.toFloat()
                        onMeasureProgress(maxOf(timeFrac, bytesFrac).coerceIn(0f, 1f))
                    }

                    if (elapsedNs >= maxDurationNs) {
                        call.cancel()
                        break
                    }
                }

                val totalElapsedNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
                if (totalBytes <= 0L) null
                else {
                    onMeasureProgress(1f)
                    computeMbps(totalBytes, totalElapsedNs)
                }
            }
        } catch (ce: CancellationException) {
            call.cancel(); throw ce
        } catch (_: IOException) { null }
    }

    private suspend fun measureUploadWithRetry(
        baseClient: OkHttpClient,
        onMeasureProgress: (phaseFraction: Float) -> Unit
    ): Double? {
        val ctx = currentCoroutineContext()
        onMeasureProgress(0f)
        val first = measureUploadOnce(baseClient, onMeasureProgress)
        if (first != null) return first
        if (!ctx.isActive) return null
        AppLogStore.info("SPEEDTEST", "upload retry #1")
        return measureUploadOnce(baseClient, onMeasureProgress)
    }

    private suspend fun measureUploadOnce(
        baseClient: OkHttpClient,
        onMeasureProgress: (phaseFraction: Float) -> Unit
    ): Double? {
        val ctx = currentCoroutineContext()
        val chunk = ByteArray(UPLOAD_CHUNK_BYTES) { 0x5A }
        var totalSent = 0L
        var writeStartNs = 0L
        var lastEmitNs = 0L
        val maxDurationNs = UPLOAD_MAX_DURATION_MS * 1_000_000L
        var timedOutEarly = false

        val requestBody = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                val transferStart = System.nanoTime()
                writeStartNs = transferStart
                lastEmitNs = transferStart
                var bytesSinceFlush = 0
                while (ctx.isActive && totalSent < UPLOAD_MAX_BYTES) {
                    val toWrite = minOf(chunk.size.toLong(), UPLOAD_MAX_BYTES - totalSent).toInt()
                    sink.write(chunk, 0, toWrite)
                    totalSent += toWrite
                    bytesSinceFlush += toWrite
                    if (bytesSinceFlush >= 256 * 1024) {
                        sink.flush()
                        bytesSinceFlush = 0
                    }

                    val nowNs = System.nanoTime()
                    val elapsedNs = nowNs - transferStart
                    if (nowNs - lastEmitNs >= UI_UPDATE_INTERVAL_MS * 1_000_000L && elapsedNs > 0L) {
                        lastEmitNs = nowNs
                        val timeFrac = elapsedNs.toFloat() / maxDurationNs.toFloat()
                        val bytesFrac = totalSent.toFloat() / UPLOAD_MAX_BYTES.toFloat()
                        onMeasureProgress(maxOf(timeFrac, bytesFrac).coerceIn(0f, 1f))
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
            .url(UPLOAD_URL).post(requestBody)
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

        val callStartNs = System.nanoTime()
        val call = uploadClient.newCall(req)
        AppLogStore.info("SPEEDTEST", "upload start")
        return try {
            call.execute().use { res ->
                val refStart = if (writeStartNs > 0L) writeStartNs else callStartNs
                val elapsedNs = (System.nanoTime() - refStart).coerceAtLeast(1L)
                AppLogStore.info("SPEEDTEST", "upload sent=${totalSent}B elapsed=${elapsedNs / 1_000_000}ms code=${res.code}")
                if (!res.isSuccessful && !timedOutEarly) return null
                if (totalSent <= 0L) return null
                onMeasureProgress(1f)
                computeMbps(totalSent, elapsedNs)
            }
        } catch (ce: CancellationException) {
            call.cancel(); throw ce
        } catch (t: IOException) {
            AppLogStore.error("SPEEDTEST", "upload failed: ${t.message ?: t.javaClass.simpleName}")
            val refStart = if (writeStartNs > 0L) writeStartNs else callStartNs
            val elapsedNs = (System.nanoTime() - refStart).coerceAtLeast(1L)
            if (timedOutEarly && totalSent > 0L) computeMbps(totalSent, elapsedNs) else null
        } catch (t: Throwable) {
            AppLogStore.error("SPEEDTEST", "upload failed: ${t.message ?: t.javaClass.simpleName}")
            null
        }
    }
}
