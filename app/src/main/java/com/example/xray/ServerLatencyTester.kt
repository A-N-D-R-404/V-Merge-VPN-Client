package com.example.xray

import android.content.Context
import android.util.Log
import com.example.data.AppLogStore
import com.example.model.LatencyResult
import com.example.model.ServerConfig
import com.example.model.VpnProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlin.coroutines.resume

class ServerLatencyTester(
    private val context: Context,
    private val probeOverride: (suspend (ServerConfig, String) -> LatencyResult)? = null
) {

    companion object {
        private const val TAG = "ServerLatencyTester"
        const val DEFAULT_TEST_URL = "https://cp.cloudflare.com/generate_204"
        const val TIMEOUT_MS = 10_000L
        const val DEFAULT_CONCURRENT_TESTS = 8
        const val MIN_CONCURRENT_TESTS = 1
        const val RECOMMENDED_MAX_CONCURRENT_TESTS = 12
        // Balanced cap for single-process libXray batch testing (default 8, recommended <=12, max 24, backoff -> 12 -> 8 -> 4).
        const val MAX_CONCURRENT_TESTS = 24
        const val DEFAULT_CONCURRENT_ENGINES = 12
        const val MAX_CONCURRENT_ENGINES = 24
        const val MID_HIGH_CONCURRENT_ENGINES = 12
        const val MID_CONCURRENT_ENGINES = 8
        const val MIN_CONCURRENT_ENGINES = 4
        const val FAST_PING_THRESHOLD_MS = 100L
        private const val STRICT_FAST_REJECT_THRESHOLD_MS = 40L
        const val FAST_RECHECK_DELAY_MS = 500L
        const val SLOW_PING_THRESHOLD_MS = 1_500L
        const val SLOW_WORKING_RELATIVE_PATH = "output/slow_working.txt"
        private const val BACKOFF_FAILURE_THRESHOLD = 3
        const val PORT_READY_TIMEOUT_MS = 3_500L
        const val LOCAL_CONNECT_TIMEOUT_MS = 3_000
        const val PING_BATCH_TIMEOUT_SEC = 6
        private const val TCP_PRECHECK_TIMEOUT_MS = 2_200L
        private const val TCP_PRECHECK_CONCURRENCY = 32
        private const val STREAM_FLUSH_WAIT_MS = 180L
        private const val EXIT_CHECK_CHUNK_SIZE = 12
        const val QUICK_SPEED_PROBE_TIMEOUT_MS = 3_500L
        val QUICK_SPEED_PROBE_URLS = listOf(
            "https://speed.cloudflare.com/__down?bytes=262144",
            "https://cachefly.cachefly.net/100kb.test"
        )
        private val UDP_TRANSPORTS = setOf("kcp", "mkcp", "quic")

        internal fun finalizeResultWithSpeed(
            latency: LatencyResult.Success,
            measuredSpeedMbps: Double?,
            requireNonZeroSpeed: Boolean
        ): LatencyResult {
            val validSpeed = measuredSpeedMbps?.takeIf { it.isFinite() && it > 0.0 }
            return when {
                validSpeed != null -> latency.copy(speedMbps = validSpeed)
                requireNonZeroSpeed -> LatencyResult.Timeout
                else -> latency
            }
        }

        internal fun executeQuickSpeedProbe(
            client: OkHttpClient,
            url: String,
            timeoutMs: Long = QUICK_SPEED_PROBE_TIMEOUT_MS
        ): Double? = runCatching {
            val req = Request.Builder()
                .url(url)
                .get()
                .header("Accept-Encoding", "identity")
                .header("Cache-Control", "no-store")
                .header("Connection", "close")
                .build()
            val callStartNs = System.nanoTime()
            val deadlineNs = callStartNs + (timeoutMs + 1_000L) * 1_000_000L
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body ?: return@runCatching null
                val bodyStartNs = System.nanoTime()
                val buf = ByteArray(16 * 1024)
                var totalBytes = 0L
                val stream = body.byteStream()
                while (System.nanoTime() < deadlineNs) {
                    val read = stream.read(buf)
                    if (read == -1) break
                    totalBytes += read
                }
                if (totalBytes < 8_192L) return@runCatching null
                val endNs = System.nanoTime()
                val bodyElapsedMs = (endNs - bodyStartNs) / 1_000_000.0
                val totalElapsedMs = (endNs - callStartNs) / 1_000_000.0
                val effectiveMs = when {
                    bodyElapsedMs >= 15.0 && totalBytes >= 32_768L -> bodyElapsedMs
                    totalElapsedMs > 0.0 -> totalElapsedMs
                    else -> return@runCatching null
                }.coerceAtLeast(20.0)
                val mbps = (totalBytes * 8.0) / ((effectiveMs / 1000.0) * 1_000_000.0)
                if (mbps.isFinite() && mbps > 0.0) {
                    (kotlin.math.round(mbps.coerceAtMost(1_000.0) * 10.0) / 10.0)
                } else {
                    null
                }
            }
        }.getOrNull()

        internal fun isTcpPrecheckEligible(server: ServerConfig): Boolean {
            if (server.host.isBlank() || server.port !in 1..65535) return false
            if (server.protocol == VpnProtocol.HYSTERIA2 || server.protocol == VpnProtocol.WIREGUARD) return false
            if (server.network.lowercase(java.util.Locale.ROOT) in UDP_TRANSPORTS) return false
            return true
        }

        internal fun classifyLatency(latencyMs: Long): String = when {
            latencyMs < FAST_PING_THRESHOLD_MS -> "OK (fast)"
            latencyMs > SLOW_PING_THRESHOLD_MS -> "OK (slow)"
            else -> "OK"
        }

        internal fun isSlowLatency(latencyMs: Long): Boolean = latencyMs > SLOW_PING_THRESHOLD_MS

        internal fun isFastLatency(latencyMs: Long): Boolean = latencyMs in 1L until FAST_PING_THRESHOLD_MS

        internal fun saveSlowWorkingFile(context: Context, slowUris: List<String>) {
            runCatching {
                val outFile = File(context.filesDir, SLOW_WORKING_RELATIVE_PATH)
                outFile.parentFile?.mkdirs()
                if (slowUris.isEmpty()) {
                    if (outFile.exists()) outFile.delete()
                } else {
                    outFile.writeText(slowUris.joinToString("\n") + "\n", Charsets.UTF_8)
                }
            }
        }

        internal fun isInfraFailureMessage(message: String?): Boolean {
            if (message.isNullOrBlank()) return false
            val lower = message.lowercase(java.util.Locale.ROOT)
            return "address already in use" in lower ||
                "out of memory" in lower ||
                "oom" in lower ||
                "too many open files" in lower ||
                "resource temporarily unavailable" in lower ||
                "cannot assign requested address" in lower
        }

        internal fun nextBackoffEngines(current: Int): Int = when {
            current > MID_HIGH_CONCURRENT_ENGINES -> MID_HIGH_CONCURRENT_ENGINES
            current > MID_CONCURRENT_ENGINES -> MID_CONCURRENT_ENGINES
            current > MIN_CONCURRENT_ENGINES -> MIN_CONCURRENT_ENGINES
            else -> current
        }

        fun isValidTestUrl(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return false
            val withScheme = if (
                trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
            val parsed = withScheme.toHttpUrlOrNull() ?: return false
            val host = parsed.host
            return (parsed.scheme == "http" || parsed.scheme == "https") &&
                host.isNotBlank() &&
                (host.contains('.') || host.contains(':'))
        }

        fun normalizeTestUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return DEFAULT_TEST_URL
            val withScheme = if (
                trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
            val parsed = withScheme.toHttpUrlOrNull() ?: return withScheme
            val base = parsed.toString()
            return if (parsed.encodedPath == "/" && parsed.encodedQuery == null && !withScheme.endsWith("/")) {
                base.removeSuffix("/")
            } else {
                base
            }
        }

        internal fun isValidProbeStatus(httpCode: Int, elapsedMs: Long): Boolean {
            return httpCode in 200..399 && elapsedMs in 1L..TIMEOUT_MS
        }
    }

    private sealed interface ProbeAttemptOutcome {
        data class Success(val latencyMs: Long) : ProbeAttemptOutcome
        data class UnexpectedHttpStatus(val code: Int, val elapsedMs: Long) : ProbeAttemptOutcome
        data class NetworkFailure(val elapsedMs: Long, val message: String?) : ProbeAttemptOutcome
    }

    private val coreMutex = Mutex()
    private val isolatedPingMutex = Mutex()
    private val pingHelperClient by lazy { PingHelperClient(context) }
    private val baseHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 128
            maxRequestsPerHost = 128
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .writeTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(TIMEOUT_MS + 1000L, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(false)
            .build()
    }

    fun isLiveHealthCheckAvailable(): Boolean = probeOverride != null || LibXrayBridge.isNativeAvailable()

    suspend fun testServer(
        server: ServerConfig,
        testUrl: String = DEFAULT_TEST_URL,
        measureSpeed: Boolean = true,
        onExitTunnelReady: (suspend (ServerConfig, Int) -> Unit)? = null,
        onExitCountryResolved: (suspend (ServerConfig, String) -> Unit)? = null
    ): LatencyResult = withContext(Dispatchers.IO) {
        if (probeOverride != null) {
            currentCoroutineContext().ensureActive()
            return@withContext probeOverride.invoke(server, testUrl)
        }
        if (UnderlyingNetworkHelper.isAnyVpnActive(context)) {
            return@withContext isolatedPingMutex.withLock {
                testSingleServerIsolatedLocked(
                    server = server,
                    testUrl = testUrl,
                    measureSpeed = measureSpeed,
                    onExitCountryResolved = onExitCountryResolved
                )
            }
        }
        coreMutex.withLock {
            testSingleServerLocked(
                server = server,
                testUrl = testUrl,
                measureSpeed = measureSpeed,
                onExitTunnelReady = onExitTunnelReady
            )
        }
    }

    private suspend fun testSingleServerIsolatedLocked(
        server: ServerConfig,
        testUrl: String,
        measureSpeed: Boolean,
        onExitCountryResolved: (suspend (ServerConfig, String) -> Unit)?
    ): LatencyResult {
        if (XrayConfigBuilder.isInsecureVlessDisallowed(server)) {
            return LatencyResult.Timeout
        }
        val outboundRaw = runCatching {
            XrayConfigBuilder.buildOutbound(server).apply { put("tag", XrayConfigBuilder.TAG_PROXY) }
        }.getOrNull() ?: return LatencyResult.Timeout
        val singleConfigJson = org.json.JSONObject().apply {
            put("outbounds", org.json.JSONArray().apply { put(outboundRaw) })
        }.toString()
        val datDir = File(context.filesDir, "xray_dat").apply { mkdirs() }.absolutePath
        val normalizedUrl = normalizeTestUrl(testUrl)
        val timeoutSec = (TIMEOUT_MS / 1_000L).toInt().coerceAtLeast(1)
        pingHelperClient.beginSession()
        return try {
            val (callRes, items) = pingHelperClient.pingBatch(
                datDir = datDir,
                outboundConfigsJson = listOf(singleConfigJson),
                timeoutSec = timeoutSec,
                url = normalizedUrl,
                outboundTag = XrayConfigBuilder.TAG_PROXY
            )
            val item = items.firstOrNull()
            if (callRes.success && item?.success == true) {
                var measuredSpeed: Double? = null
                if (onExitCountryResolved != null || measureSpeed) {
                    val extras = runCatching {
                        pingHelperClient.resolveExitAndSpeeds(
                            datDir = datDir,
                            serverIds = listOf(server.id),
                            outboundJsons = listOf(outboundRaw.toString()),
                            resolveExit = onExitCountryResolved != null,
                            measureSpeed = measureSpeed,
                            timeoutMs = 2_500L
                        )
                    }.getOrNull()
                    extras?.exitCountries?.get(server.id)?.let { code ->
                        runCatching { onExitCountryResolved?.invoke(server, code) }
                    }
                    measuredSpeed = extras?.speedsMbps?.get(server.id)
                }
                val finalRes = finalizeResultWithSpeed(
                    latency = LatencyResult.Success(item.delayMs.coerceAtLeast(1L)),
                    measuredSpeedMbps = measuredSpeed,
                    requireNonZeroSpeed = measureSpeed
                )
                if (finalRes is LatencyResult.Timeout) {
                    AppLogStore.info("PING", "FAIL (speed=0): ${safeServerLogLabel(server, false)}")
                }
                finalRes
            } else {
                LatencyResult.Timeout
            }
        } finally {
            withContext(NonCancellable) {
                pingHelperClient.endSession()
            }
        }
    }

    private class AdaptiveEngineBudget(initialEngines: Int) {
        private val lock = Any()
        private var currentEngines: Int = initialEngines.coerceAtLeast(MIN_CONCURRENT_TESTS)
        private var consecutiveInfraFailures: Int = 0

        fun currentLimit(): Int = synchronized(lock) { currentEngines }

        fun recordSuccess() {
            synchronized(lock) {
                consecutiveInfraFailures = 0
            }
        }

        fun recordInfraFailure(reason: String?) {
            val transition: Pair<Int, Int>? = synchronized(lock) {
                consecutiveInfraFailures++
                if (consecutiveInfraFailures < BACKOFF_FAILURE_THRESHOLD) return@synchronized null
                consecutiveInfraFailures = 0
                val next = nextBackoffEngines(currentEngines)
                if (next < currentEngines) {
                    val prev = currentEngines
                    currentEngines = next
                    prev to next
                } else {
                    null
                }
            }
            if (transition != null) {
                val (prev, next) = transition
                AppLogStore.warn(
                    "PING",
                    "Adaptive backoff: maxConcurrentEngines $prev -> $next (${reason.orEmpty().ifBlank { "infra failure" }})"
                )
            }
        }
    }

    suspend fun testServers(
        servers: List<ServerConfig>,
        concurrentTests: Int = DEFAULT_CONCURRENT_TESTS,
        testUrl: String = DEFAULT_TEST_URL,
        maxConcurrentEngines: Int = DEFAULT_CONCURRENT_ENGINES,
        suppressRawNameInLogs: Boolean = false,
        measureSpeed: Boolean = true,
        needsExitCheck: ((ServerConfig) -> Boolean)? = null,
        onExitTunnelReady: (suspend (ServerConfig, Int) -> Unit)? = null,
        onExitCountryResolved: (suspend (ServerConfig, String) -> Unit)? = null,
        onServerStarted: (String) -> Unit,
        onServerFinished: (String, LatencyResult) -> Unit,
        onServerSpeedUpdated: ((String, LatencyResult.Success) -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) return@withContext

        val maxConcurrentChecks = concurrentTests.coerceIn(MIN_CONCURRENT_TESTS, MAX_CONCURRENT_TESTS)
        val engineCap = maxConcurrentEngines.coerceIn(MIN_CONCURRENT_TESTS, MAX_CONCURRENT_ENGINES)
        val initialEngines = maxConcurrentChecks.coerceAtMost(engineCap)
        val budget = AdaptiveEngineBudget(initialEngines)
        val useIsolatedHelper = UnderlyingNetworkHelper.isAnyVpnActive(context)
        AppLogStore.info(
            "PING",
            "Effective limits: maxConcurrentChecks=$maxConcurrentChecks, maxConcurrentEngines=$initialEngines (cap=$engineCap, vpnBypass=$useIsolatedHelper, timeout=${PING_BATCH_TIMEOUT_SEC}s, speedProbe=$measureSpeed)"
        )

        if (probeOverride != null) {
            val sem = Semaphore(maxConcurrentChecks)
            coroutineScope {
                servers.map { server ->
                    async {
                        sem.withPermit {
                            currentCoroutineContext().ensureActive()
                            onServerStarted(server.id)
                            val result = probeOverride.invoke(server, testUrl)
                            currentCoroutineContext().ensureActive()
                            onServerFinished(server.id, result)
                        }
                    }
                }.awaitAll()
            }
            return@withContext
        }

        val activeMutex = if (useIsolatedHelper) isolatedPingMutex else coreMutex
        activeMutex.withLock {
            LibXrayBridge.initContext(context)
            val datDir = File(context.filesDir, "xray_dat").apply { mkdirs() }.absolutePath
            val normalizedUrl = normalizeTestUrl(testUrl)
            val timeoutSec = PING_BATCH_TIMEOUT_SEC

            val pingBatchSize = maxConcurrentChecks.coerceIn(1, LibXrayBridge.PING_BATCH_MAX_SIZE)
            val useTcpPrecheck = servers.size > pingBatchSize
            AppLogStore.info(
                "PING",
                "Engine: libXray pingBatch (isolated=$useIsolatedHelper, tcpPrecheck=$useTcpPrecheck, chunk=$pingBatchSize, timeout=${timeoutSec}s)"
            )
            val failReasons = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
            val deferredExitChecks = java.util.Collections.synchronizedList(
                mutableListOf<Triple<ServerConfig, String, LatencyResult.Success>>()
            )
            val deferredNeedsExit = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
            var totalOk = 0
            var totalFailed = 0
            val tcpRejectedCount = java.util.concurrent.atomic.AtomicInteger(0)
            val fallbackServers = mutableListOf<ServerConfig>()
            var pingBatchFailed = false

            if (useIsolatedHelper) {
                pingHelperClient.beginSession()
            }

            try {
                val candidateChannel = Channel<Triple<ServerConfig, String, String>>(Channel.UNLIMITED)

                coroutineScope {
                    val producerJob = launch {
                        try {
                            val sem = Semaphore(TCP_PRECHECK_CONCURRENCY)
                            coroutineScope {
                                servers.forEach { server ->
                                    launch {
                                        val safeLabel = safeServerLogLabel(server, suppressRawNameInLogs)
                                        if (XrayConfigBuilder.isInsecureVlessDisallowed(server)) {
                                            AppLogStore.info("PING", "SKIP (vless without encryption): $safeLabel")
                                            onServerStarted(server.id)
                                            onServerFinished(server.id, LatencyResult.Timeout)
                                            return@launch
                                        }
                                        val outboundBuild = runCatching {
                                            val outbound = XrayConfigBuilder.buildOutbound(server).apply {
                                                put("tag", XrayConfigBuilder.TAG_PROXY)
                                            }
                                            val rawOutbound = outbound.toString()
                                            val wrapped = org.json.JSONObject().apply {
                                                put("outbounds", org.json.JSONArray().apply { put(outbound) })
                                            }.toString()
                                            rawOutbound to wrapped
                                        }
                                        if (outboundBuild.isFailure) {
                                            AppLogStore.warn(
                                                "PING",
                                                "SKIP (invalid outbound): $safeLabel (${outboundBuild.exceptionOrNull()?.message ?: "build error"})"
                                            )
                                            onServerStarted(server.id)
                                            onServerFinished(server.id, LatencyResult.Timeout)
                                            return@launch
                                        }
                                        val (rawOutbound, wrappedJson) = outboundBuild.getOrThrow()
                                        if (useTcpPrecheck && isTcpPrecheckEligible(server)) {
                                            val reachable = sem.withPermit {
                                                currentCoroutineContext().ensureActive()
                                                checkTcpReachable(server, bypassVpn = useIsolatedHelper)
                                            }
                                            if (!reachable) {
                                                tcpRejectedCount.incrementAndGet()
                                                onServerStarted(server.id)
                                                onServerFinished(server.id, LatencyResult.Timeout)
                                                return@launch
                                            }
                                        }
                                        candidateChannel.send(Triple(server, rawOutbound, wrappedJson))
                                    }
                                }
                            }
                        } finally {
                            candidateChannel.close()
                        }
                    }

                    var channelClosed = false
                    while (!channelClosed) {
                        currentCoroutineContext().ensureActive()
                        val validEntries = mutableListOf<Triple<ServerConfig, String, String>>()
                        val first = candidateChannel.receiveCatching().getOrNull()
                        if (first == null) {
                            channelClosed = true
                            break
                        }
                        validEntries.add(first)
                        while (validEntries.size < pingBatchSize) {
                            val next = withTimeoutOrNull(STREAM_FLUSH_WAIT_MS) {
                                candidateChannel.receiveCatching()
                            }
                            if (next == null) {
                                // Flush partial batch immediately so the first working servers show up fast.
                                break
                            }
                            val item = next.getOrNull()
                            if (item == null) {
                                channelClosed = true
                                break
                            }
                            validEntries.add(item)
                        }

                        if (pingBatchFailed) {
                            validEntries.forEach { fallbackServers.add(it.first) }
                            continue
                        }

                        if (!useIsolatedHelper) {
                            if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait()
                            LibXrayBridge.clearSocketProtector()
                        }
                        validEntries.forEach { (srv, _, _) -> onServerStarted(srv.id) }

                        val (callRes, itemResults) = if (useIsolatedHelper) {
                            pingHelperClient.pingBatch(
                                datDir = datDir,
                                outboundConfigsJson = validEntries.map { it.third },
                                timeoutSec = timeoutSec,
                                url = normalizedUrl,
                                outboundTag = XrayConfigBuilder.TAG_PROXY
                            )
                        } else {
                            LibXrayBridge.pingBatch(
                                datDir = datDir,
                                outboundConfigsJson = validEntries.map { it.third },
                                timeoutSec = timeoutSec,
                                url = normalizedUrl,
                                outboundTag = XrayConfigBuilder.TAG_PROXY
                            )
                        }

                        if (!callRes.success || itemResults.size != validEntries.size) {
                            val reason = callRes.error.ifBlank {
                                "result count mismatch ${itemResults.size}/${validEntries.size}"
                            }.take(120)
                            if (useIsolatedHelper) {
                                AppLogStore.warn("PING", "Isolated pingBatch failed ($reason)")
                                validEntries.forEach { (srv, _, _) ->
                                    totalFailed++
                                    onServerFinished(srv.id, LatencyResult.Timeout)
                                }
                                continue
                            } else {
                                AppLogStore.warn(
                                    "PING",
                                    "pingBatch unavailable/failed ($reason); falling back to SOCKS5 batch"
                                )
                                pingBatchFailed = true
                                validEntries.forEach { fallbackServers.add(it.first) }
                                continue
                            }
                        }

                        validEntries.forEachIndexed { idx, (srv, rawOutbound, _) ->
                            val item = itemResults[idx]
                            val safeLabel = safeServerLogLabel(srv, suppressRawNameInLogs)
                            if (item.success) {
                                val lat = LatencyResult.Success(item.delayMs.coerceAtLeast(1L))
                                val labelClass = classifyLatency(lat.latencyMs)
                                if (labelClass != "OK" && !suppressRawNameInLogs) {
                                    AppLogStore.info("PING", "$labelClass ${lat.latencyMs}ms: $safeLabel")
                                }
                                val wantsExit = (onExitCountryResolved != null || onExitTunnelReady != null) &&
                                    (needsExitCheck?.invoke(srv) != false)
                                if (wantsExit || measureSpeed) {
                                    deferredNeedsExit[srv.id] = wantsExit
                                    deferredExitChecks.add(Triple(srv, rawOutbound, lat))
                                }
                                // When speed verification is required, wait until speed probe completes
                                // before emitting onServerFinished so speed=0 is counted as non-working.
                                if (!measureSpeed) {
                                    totalOk++
                                    onServerFinished(srv.id, lat)
                                }
                            } else {
                                totalFailed++
                                val reason = summarizeFailureReason(
                                    item.error.ifBlank { if (item.delayMs >= 11_000L) "timeout" else "error" }
                                )
                                failReasons.computeIfAbsent(reason) {
                                    java.util.concurrent.atomic.AtomicInteger(0)
                                }.incrementAndGet()
                                onServerFinished(srv.id, LatencyResult.Timeout)
                            }
                        }
                    }
                    producerJob.join()
                }

                // Deferred exit-country & quick speed probes in chunks after all pingBatch probes complete.
                if (deferredExitChecks.isNotEmpty()) {
                    val chunks = deferredExitChecks.chunked(EXIT_CHECK_CHUNK_SIZE)
                    for (chunk in chunks) {
                        currentCoroutineContext().ensureActive()
                        if (useIsolatedHelper && (onExitCountryResolved != null || measureSpeed)) {
                            val wantsExitInChunk = onExitCountryResolved != null &&
                                chunk.any { deferredNeedsExit[it.first.id] == true }
                            val extras = runCatching {
                                pingHelperClient.resolveExitAndSpeeds(
                                    datDir = datDir,
                                    serverIds = chunk.map { it.first.id },
                                    outboundJsons = chunk.map { it.second },
                                    resolveExit = wantsExitInChunk,
                                    measureSpeed = measureSpeed,
                                    timeoutMs = 2_500L
                                )
                            }.getOrNull()
                            chunk.forEach { (srv, _, lat) ->
                                if (extras != null && wantsExitInChunk) {
                                    extras.exitCountries[srv.id]?.let { code ->
                                        runCatching { onExitCountryResolved?.invoke(srv, code) }
                                    }
                                }
                                val measuredSpeed = extras?.speedsMbps?.get(srv.id)
                                if (measureSpeed) {
                                    val finalRes = if (extras != null && !extras.speedsMbps.containsKey(srv.id)) {
                                        // Helper responded but server's local port wasn't ready -> treat as failed
                                        LatencyResult.Timeout
                                    } else if (extras == null) {
                                        // Entire IPC timed out/failed -> don't leave progress stuck
                                        LatencyResult.Timeout
                                    } else {
                                        finalizeResultWithSpeed(
                                            latency = lat,
                                            measuredSpeedMbps = measuredSpeed,
                                            requireNonZeroSpeed = true
                                        )
                                    }
                                    if (finalRes is LatencyResult.Success) {
                                        totalOk++
                                        onServerFinished(srv.id, finalRes)
                                        onServerSpeedUpdated?.invoke(srv.id, finalRes)
                                    } else {
                                        totalFailed++
                                        failReasons.computeIfAbsent("speed_zero") {
                                            java.util.concurrent.atomic.AtomicInteger(0)
                                        }.incrementAndGet()
                                        if (!suppressRawNameInLogs) {
                                            AppLogStore.info("PING", "FAIL (speed=0): ${safeServerLogLabel(srv, false)}")
                                        }
                                        onServerFinished(srv.id, LatencyResult.Timeout)
                                    }
                                } else if (measuredSpeed != null && measuredSpeed.isFinite() && measuredSpeed > 0.0) {
                                    onServerSpeedUpdated?.invoke(srv.id, lat.copy(speedMbps = measuredSpeed))
                                }
                            }
                        } else if (!useIsolatedHelper && (onExitTunnelReady != null || measureSpeed)) {
                            resolveExitCountriesForWorkingChunk(
                                working = chunk.map { it.first to it.third },
                                datDir = datDir,
                                measureSpeed = measureSpeed,
                                onExitTunnelReady = { srv, port ->
                                    if (onExitTunnelReady != null && deferredNeedsExit[srv.id] == true) {
                                        onExitTunnelReady(srv, port)
                                    }
                                },
                                onServerFinished = { id, updated ->
                                    if (measureSpeed) {
                                        if (updated is LatencyResult.Success) {
                                            totalOk++
                                            onServerFinished(id, updated)
                                            onServerSpeedUpdated?.invoke(id, updated)
                                        } else {
                                            totalFailed++
                                            failReasons.computeIfAbsent("speed_zero") {
                                                java.util.concurrent.atomic.AtomicInteger(0)
                                            }.incrementAndGet()
                                            onServerFinished(id, LatencyResult.Timeout)
                                        }
                                    } else if (updated is LatencyResult.Success && updated.speedMbps != null) {
                                        onServerSpeedUpdated?.invoke(id, updated)
                                    }
                                }
                            )
                        } else if (measureSpeed) {
                            chunk.forEach { (srv, _, _) ->
                                totalFailed++
                                onServerFinished(srv.id, LatencyResult.Timeout)
                            }
                        }
                    }
                }

                val tcpDropped = tcpRejectedCount.get()
                if (!pingBatchFailed) {
                    if (totalOk == 0 && (totalFailed + tcpDropped) > 0 && failReasons.isNotEmpty()) {
                        val summary = failReasons.entries
                            .sortedByDescending { it.value.get() }
                            .take(3)
                            .joinToString(", ") { "${it.key} x${it.value.get()}" }
                        AppLogStore.warn("PING", "pingBatch 0/${totalFailed + tcpDropped} OK (tcpSkip=$tcpDropped, $summary)")
                    } else {
                        AppLogStore.info("PING", "pingBatch done: $totalOk OK, $totalFailed failed, $tcpDropped tcpSkip")
                    }
                    return@withLock
                }

                // Fallback path: local SOCKS5 batch probing only when not connected to VPN.
                var fbOffset = 0
                while (fbOffset < fallbackServers.size) {
                    currentCoroutineContext().ensureActive()
                    val batchSize = budget.currentLimit()
                    val end = (fbOffset + batchSize).coerceAtMost(fallbackServers.size)
                    val batch = fallbackServers.subList(fbOffset, end)
                    fbOffset = end
                    runBatchWithBisect(
                        batch = batch,
                        datDir = datDir,
                        semaphore = Semaphore(batchSize),
                        budget = budget,
                        testUrl = testUrl,
                        suppressRawNameInLogs = suppressRawNameInLogs,
                        measureSpeed = measureSpeed,
                        onExitTunnelReady = onExitTunnelReady,
                        onServerStarted = onServerStarted,
                        onServerFinished = onServerFinished
                    )
                }
            } finally {
                if (useIsolatedHelper) {
                    withContext(NonCancellable) {
                        pingHelperClient.endSession()
                    }
                }
            }
        }
    }

    private suspend fun checkTcpReachable(server: ServerConfig, bypassVpn: Boolean): Boolean {
        val socketRef = java.util.concurrent.atomic.AtomicReference<java.net.Socket?>(null)
        return try {
            withTimeoutOrNull(TCP_PRECHECK_TIMEOUT_MS) {
                val sock = UnderlyingNetworkHelper.createBypassSocket(context, bypassVpn)
                socketRef.set(sock)
                val cleanHost = server.host.trim().removePrefix("[").removeSuffix("]")
                sock.connect(InetSocketAddress(cleanHost, server.port), TCP_PRECHECK_TIMEOUT_MS.toInt())
                true
            } ?: false
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            false
        } finally {
            runCatching { socketRef.get()?.close() }
        }
    }

    private suspend fun resolveExitCountriesForWorkingChunk(
        working: List<Pair<ServerConfig, LatencyResult.Success>>,
        datDir: String,
        measureSpeed: Boolean,
        onExitTunnelReady: suspend (ServerConfig, Int) -> Unit,
        onServerFinished: (String, LatencyResult) -> Unit
    ) {
        val servers = working.map { it.first }
        val ports = LibXrayBridge.allocateFreePorts(servers.size)
        if (ports.size < servers.size) {
            LibXrayBridge.releasePorts(ports)
            if (measureSpeed) {
                AppLogStore.warn("PING", "Exit/speed check skipped: unable to allocate ${servers.size} ports (marking Timeout)")
            }
            working.forEach { (srv, lat) ->
                onServerFinished(srv.id, if (measureSpeed) LatencyResult.Timeout else lat)
            }
            return
        }
        val entries = servers.zip(ports)
        val batchJson = runCatching { XrayConfigBuilder.buildBatchUrlTestXrayJson(entries) }.getOrNull()
        if (batchJson == null) {
            LibXrayBridge.releasePorts(ports)
            if (measureSpeed) {
                AppLogStore.warn("PING", "Exit/speed check skipped: batch config build failed (marking Timeout)")
            }
            working.forEach { (srv, lat) ->
                onServerFinished(srv.id, if (measureSpeed) LatencyResult.Timeout else lat)
            }
            return
        }
        try {
            if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait()
            LibXrayBridge.clearSocketProtector()
            val started = LibXrayBridge.startXrayFromJson(datDir, batchJson).success
            if (started && waitForLocalPort(ports.first(), maxWaitMs = 2_000L)) {
                coroutineScope {
                    entries.zip(working).map { (entry, pair) ->
                        val (srv, port) = entry
                        val (_, lat) = pair
                        async {
                            var updatedLat: LatencyResult = if (measureSpeed) LatencyResult.Timeout else lat
                            try {
                                val ready = port == ports.first() || waitForLocalPort(port, maxWaitMs = 1_000L)
                                if (ready) {
                                    onExitTunnelReady(srv, port)
                                    if (measureSpeed) {
                                        val speed = measureQuickDownloadSpeedMbpsThroughSocks5(port)
                                        updatedLat = finalizeResultWithSpeed(
                                            latency = lat,
                                            measuredSpeedMbps = speed,
                                            requireNonZeroSpeed = true
                                        )
                                    } else {
                                        updatedLat = lat
                                    }
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Exception) {
                            }
                            onServerFinished(srv.id, updatedLat)
                        }
                    }.awaitAll()
                }
            } else {
                if (measureSpeed) {
                    AppLogStore.warn("PING", "Exit/speed check skipped: Xray failed to start or port not ready (marking Timeout)")
                }
                working.forEach { (srv, lat) ->
                    onServerFinished(srv.id, if (measureSpeed) LatencyResult.Timeout else lat)
                }
            }
        } finally {
            withContext(NonCancellable) {
                if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait()
                LibXrayBridge.releasePorts(ports)
            }
        }
    }

    private fun safeServerLogLabel(server: ServerConfig, suppressRawNameInLogs: Boolean): String {
        return if (suppressRawNameInLogs) {
            "${server.protocol.displayName} (${server.host}:${server.port})"
        } else {
            server.name
        }
    }

    private suspend fun runBatchWithBisect(
        batch: List<ServerConfig>,
        datDir: String,
        semaphore: Semaphore,
        budget: AdaptiveEngineBudget,
        testUrl: String,
        suppressRawNameInLogs: Boolean,
        measureSpeed: Boolean,
        onExitTunnelReady: (suspend (ServerConfig, Int) -> Unit)?,
        onServerStarted: (String) -> Unit,
        onServerFinished: (String, LatencyResult) -> Unit
    ) {
        if (batch.isEmpty()) return

        val validServers = mutableListOf<ServerConfig>()
        for (server in batch) {
            val safeLabel = safeServerLogLabel(server, suppressRawNameInLogs)
            if (XrayConfigBuilder.isInsecureVlessDisallowed(server)) {
                AppLogStore.info(
                    "PING",
                    "SKIP (vless without encryption): $safeLabel"
                )
                runCatching {
                    Log.i(TAG, "SKIP (vless without encryption): $safeLabel")
                }
                onServerStarted(server.id)
                onServerFinished(server.id, LatencyResult.Timeout)
                continue
            }
            val buildResult = runCatching { XrayConfigBuilder.buildOutbound(server) }
            if (buildResult.isSuccess) {
                validServers.add(server)
            } else {
                AppLogStore.warn(
                    "PING",
                    "SKIP (invalid outbound): $safeLabel (${buildResult.exceptionOrNull()?.message ?: "build error"})"
                )
                onServerStarted(server.id)
                onServerFinished(server.id, LatencyResult.Timeout)
            }
        }
        if (validServers.isEmpty()) return

        if (validServers.size == 1) {
            val server = validServers.first()
            onServerStarted(server.id)
            val res = testSingleServerLocked(
                server = server,
                testUrl = testUrl,
                budget = budget,
                suppressRawNameInLogs = suppressRawNameInLogs,
                measureSpeed = measureSpeed,
                onExitTunnelReady = onExitTunnelReady
            )
            onServerFinished(server.id, res)
            return
        }

        val ports = LibXrayBridge.allocateFreePorts(validServers.size)
        if (ports.size < validServers.size) {
            LibXrayBridge.releasePorts(ports)
            budget.recordInfraFailure("unable to allocate ${validServers.size} free ports")
            if (validServers.size > 2) {
                val mid = validServers.size / 2
                runBatchWithBisect(validServers.take(mid), datDir, semaphore, budget, testUrl, suppressRawNameInLogs, measureSpeed, onExitTunnelReady, onServerStarted, onServerFinished)
                runBatchWithBisect(validServers.drop(mid), datDir, semaphore, budget, testUrl, suppressRawNameInLogs, measureSpeed, onExitTunnelReady, onServerStarted, onServerFinished)
            } else {
                for (server in validServers) {
                    onServerStarted(server.id)
                    val res = testSingleServerLocked(
                        server = server,
                        testUrl = testUrl,
                        budget = budget,
                        suppressRawNameInLogs = suppressRawNameInLogs,
                        measureSpeed = measureSpeed,
                        onExitTunnelReady = onExitTunnelReady
                    )
                    onServerFinished(server.id, res)
                }
            }
            return
        }

        val batchEntries = validServers.zip(ports)
        val batchJson = runCatching {
            XrayConfigBuilder.buildBatchUrlTestXrayJson(batchEntries)
        }.getOrNull()

        if (batchJson == null) {
            LibXrayBridge.releasePorts(ports)
            val mid = validServers.size / 2
            runBatchWithBisect(validServers.take(mid), datDir, semaphore, budget, testUrl, suppressRawNameInLogs, measureSpeed, onExitTunnelReady, onServerStarted, onServerFinished)
            runBatchWithBisect(validServers.drop(mid), datDir, semaphore, budget, testUrl, suppressRawNameInLogs, measureSpeed, onExitTunnelReady, onServerStarted, onServerFinished)
            return
        }

        var shouldBisect = false
        try {
            if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait()
            LibXrayBridge.clearSocketProtector()

            val startResult = LibXrayBridge.startXrayFromJson(datDir, batchJson)
            if (!startResult.success) {
                runCatching {
                    Log.w(TAG, "Batch Xray start failed for ${validServers.size} nodes (${startResult.error}); bisecting")
                }
                AppLogStore.warn("PING", "Batch start failed (${validServers.size} nodes): ${startResult.error.take(120)}")
                if (isInfraFailureMessage(startResult.error)) {
                    budget.recordInfraFailure(startResult.error)
                }
                shouldBisect = true
            } else {
                val firstReady = waitForLocalPort(ports.first(), maxWaitMs = PORT_READY_TIMEOUT_MS)
                if (!firstReady) {
                    AppLogStore.warn(
                        "PING",
                        "Batch port not ready (${validServers.size} nodes, port=${ports.first()}); bisecting"
                    )
                    if (validServers.size > 1) {
                        shouldBisect = true
                    } else {
                        val srv = validServers.first()
                        onServerStarted(srv.id)
                        onServerFinished(srv.id, LatencyResult.Timeout)
                    }
                } else {
                    val failReasons = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
                    val okCounter = java.util.concurrent.atomic.AtomicInteger(0)
                    coroutineScope {
                        batchEntries.map { (server, port) ->
                            async {
                                semaphore.withPermit {
                                    onServerStarted(server.id)
                                    val portReady = if (port == ports.first()) {
                                        true
                                    } else {
                                        waitForLocalPort(port, maxWaitMs = 2_000L)
                                    }
                                    val result = if (portReady) {
                                        measureHttpThroughSocks5(
                                            socksPort = port,
                                            serverName = safeServerLogLabel(server, suppressRawNameInLogs),
                                            testUrl = testUrl,
                                            budget = budget,
                                            suppressPingSuccessLog = suppressRawNameInLogs,
                                            failureReasons = failReasons
                                        )
                                    } else {
                                        failReasons.computeIfAbsent("port_not_ready") {
                                            java.util.concurrent.atomic.AtomicInteger(0)
                                        }.incrementAndGet()
                                        LatencyResult.Timeout
                                    }
                                    var finalResult = result
                                    if (result is LatencyResult.Success) {
                                        if (onExitTunnelReady != null) {
                                            try {
                                                onExitTunnelReady(server, port)
                                            } catch (ce: CancellationException) {
                                                throw ce
                                            } catch (_: Exception) {
                                            }
                                        }
                                        if (measureSpeed) {
                                            val speed = measureQuickDownloadSpeedMbpsThroughSocks5(port)
                                            finalResult = finalizeResultWithSpeed(
                                                latency = result,
                                                measuredSpeedMbps = speed,
                                                requireNonZeroSpeed = true
                                            )
                                        }
                                        if (finalResult is LatencyResult.Success) {
                                            okCounter.incrementAndGet()
                                        } else {
                                            failReasons.computeIfAbsent("speed_zero") {
                                                java.util.concurrent.atomic.AtomicInteger(0)
                                            }.incrementAndGet()
                                        }
                                    }
                                    onServerFinished(server.id, finalResult)
                                }
                            }
                        }.awaitAll()
                    }
                    val okCount = okCounter.get()
                    val failCount = batchEntries.size - okCount
                    if (failCount > 0 && okCount == 0 && failReasons.isNotEmpty()) {
                        val topReason = failReasons.entries.maxByOrNull { it.value.get() }
                            ?.let { "${it.key} x${it.value.get()}" }
                        if (topReason != null) {
                            AppLogStore.warn("PING", "Batch 0/${batchEntries.size} OK (top: $topReason)")
                        }
                    }
                }
            }
        } finally {
            // Always stop Xray and wait before recycling the reserved local SOCKS ports.
            withContext(NonCancellable) {
                if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait()
                LibXrayBridge.releasePorts(ports)
            }
        }

        if (shouldBisect) {
            val mid = validServers.size / 2
            runBatchWithBisect(validServers.take(mid), datDir, semaphore, budget, testUrl, suppressRawNameInLogs, measureSpeed, onExitTunnelReady, onServerStarted, onServerFinished)
            runBatchWithBisect(validServers.drop(mid), datDir, semaphore, budget, testUrl, suppressRawNameInLogs, measureSpeed, onExitTunnelReady, onServerStarted, onServerFinished)
        }
    }

    suspend fun testConnectedTunnel(
        socksPort: Int = 0,
        testUrl: String = DEFAULT_TEST_URL,
        measureSpeed: Boolean = false
    ): LatencyResult = withContext(Dispatchers.IO) {
        val pingResult = if (socksPort > 0) {
            measureHttpThroughSocks5(
                socksPort = socksPort,
                serverName = "connected-tunnel",
                testUrl = testUrl,
                recheckFast = false
            )
        } else {
            probeSingleUrl(baseHttpClient, testUrl, label = "connected-tunnel", recheckFast = false)
        }
        if (pingResult is LatencyResult.Success && measureSpeed) {
            val speed = if (socksPort > 0) {
                measureQuickDownloadSpeedMbpsThroughSocks5(socksPort)
            } else {
                var measured: Double? = null
                for (url in QUICK_SPEED_PROBE_URLS) {
                    currentCoroutineContext().ensureActive()
                    val mbps = executeQuickSpeedProbe(baseHttpClient, url, QUICK_SPEED_PROBE_TIMEOUT_MS)
                    if (mbps != null && mbps.isFinite() && mbps > 0.0) {
                        measured = mbps
                        break
                    }
                }
                measured
            }
            return@withContext finalizeResultWithSpeed(
                latency = pingResult,
                measuredSpeedMbps = speed,
                requireNonZeroSpeed = true
            )
        }
        pingResult
    }

    suspend fun testThroughSocks5Port(
        socksPort: Int,
        serverName: String,
        testUrl: String = DEFAULT_TEST_URL,
        timeoutMs: Long = TIMEOUT_MS
    ): LatencyResult = withContext(Dispatchers.IO) {
        if (socksPort <= 0) return@withContext LatencyResult.Timeout
        measureHttpThroughSocks5(
            socksPort = socksPort,
            serverName = serverName,
            testUrl = testUrl,
            recheckFast = false,
            timeoutMs = timeoutMs
        )
    }

    suspend fun measureQuickDownloadSpeedMbpsThroughSocks5(
        socksPort: Int,
        timeoutMs: Long = QUICK_SPEED_PROBE_TIMEOUT_MS
    ): Double? = withContext(Dispatchers.IO) {
        if (socksPort <= 0) return@withContext null
        val client = buildSpeedTestSocks5Client(socksPort, timeoutMs = timeoutMs)
        for (url in QUICK_SPEED_PROBE_URLS) {
            currentCoroutineContext().ensureActive()
            val mbps = executeQuickSpeedProbe(client, url, timeoutMs)
            if (mbps != null && mbps.isFinite() && mbps > 0.0) {
                return@withContext mbps
            }
        }
        null
    }

    private suspend fun testSingleServerLocked(
        server: ServerConfig,
        testUrl: String = DEFAULT_TEST_URL,
        budget: AdaptiveEngineBudget? = null,
        suppressRawNameInLogs: Boolean = false,
        measureSpeed: Boolean = true,
        onExitTunnelReady: (suspend (ServerConfig, Int) -> Unit)? = null
    ): LatencyResult {
        val safeLabel = safeServerLogLabel(server, suppressRawNameInLogs)
        if (XrayConfigBuilder.isInsecureVlessDisallowed(server)) {
            AppLogStore.info(
                "PING",
                "SKIP (vless without encryption): $safeLabel"
            )
            runCatching {
                Log.i(TAG, "SKIP (vless without encryption): $safeLabel")
            }
            return LatencyResult.Timeout
        }
        var allocatedPort: Int? = null
        return try {
            LibXrayBridge.initContext(context)
            val datDir = File(context.filesDir, "xray_dat").apply { mkdirs() }.absolutePath
            val socksPort = LibXrayBridge.allocateFreePort(10808)
            allocatedPort = socksPort
            val xrayJson = XrayConfigBuilder.buildUrlTestXrayJson(server = server, socksPort = socksPort)

            if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait()
            LibXrayBridge.clearSocketProtector()

            val startResult = LibXrayBridge.startXrayFromJson(datDir, xrayJson)
            if (!startResult.success) {
                runCatching {
                    Log.w(TAG, "Single test Xray start failed for $safeLabel: ${startResult.error}")
                }
                if (isInfraFailureMessage(startResult.error)) {
                    budget?.recordInfraFailure(startResult.error)
                }
                return LatencyResult.Timeout
            }

            if (!waitForLocalPort(socksPort)) {
                runCatching {
                    Log.w(TAG, "Local SOCKS5 port $socksPort did not open in time for $safeLabel")
                }
                return LatencyResult.Timeout
            }
            var result = measureHttpThroughSocks5(
                socksPort = socksPort,
                serverName = safeLabel,
                testUrl = testUrl,
                budget = budget,
                suppressPingSuccessLog = suppressRawNameInLogs
            )
            if (result is LatencyResult.Success) {
                if (onExitTunnelReady != null) {
                    try {
                        onExitTunnelReady(server, socksPort)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                    }
                }
                if (measureSpeed) {
                    val speed = measureQuickDownloadSpeedMbpsThroughSocks5(socksPort)
                    val finalized = finalizeResultWithSpeed(
                        latency = result,
                        measuredSpeedMbps = speed,
                        requireNonZeroSpeed = true
                    )
                    if (finalized is LatencyResult.Timeout && !suppressRawNameInLogs) {
                        AppLogStore.info("PING", "FAIL (speed=0): $safeLabel")
                    }
                    result = finalized
                }
            }
            result
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "Latency test error for $safeLabel: ${e.message}") }
            if (isInfraFailureMessage(e.message)) {
                budget?.recordInfraFailure(e.message)
            }
            LatencyResult.Timeout
        } finally {
            withContext(NonCancellable) {
                if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait()
                allocatedPort?.let { LibXrayBridge.releasePorts(listOf(it)) }
            }
        }
    }

    private suspend fun waitForLocalPort(port: Int, maxWaitMs: Long = PORT_READY_TIMEOUT_MS): Boolean {
        val deadlineNs = System.nanoTime() + maxWaitMs * 1_000_000L
        var attempt = 0
        while (System.nanoTime() < deadlineNs) {
            currentCoroutineContext().ensureActive()
            val open = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 120)
                }
                true
            }.getOrDefault(false)
            if (open) return true
            val stepMs = when {
                attempt < 5 -> 20L
                attempt < 15 -> 30L
                else -> 50L
            }
            attempt++
            delay(stepMs)
        }
        return false
    }

    internal fun buildSocks5Client(socksPort: Int, timeoutMs: Long = TIMEOUT_MS): OkHttpClient {
        val socksDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                return listOf(InetAddress.getByAddress(hostname, byteArrayOf(127, 0, 0, 1)))
            }
        }
        return baseHttpClient.newBuilder()
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
            .dns(socksDns)
            .socketFactory(Socks5SocketFactory(socksPort, timeoutMs.toInt()))
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 1_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    internal fun buildSpeedTestSocks5Client(socksPort: Int, timeoutMs: Long = 12_000L): OkHttpClient {
        val socksDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                return listOf(InetAddress.getByAddress(hostname, byteArrayOf(127, 0, 0, 1)))
            }
        }
        return baseHttpClient.newBuilder()
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
            .dns(socksDns)
            .socketFactory(Socks5SocketFactory(socksPort, timeoutMs.toInt()))
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 15_000L, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    private suspend fun measureHttpThroughSocks5(
        socksPort: Int,
        serverName: String,
        testUrl: String = DEFAULT_TEST_URL,
        budget: AdaptiveEngineBudget? = null,
        recheckFast: Boolean = true,
        suppressPingSuccessLog: Boolean = false,
        failureReasons: java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>? = null,
        timeoutMs: Long = TIMEOUT_MS
    ): LatencyResult {
        // Real-delay check: full TLS/Reality handshake + HTTP GET through the SOCKS5 outbound.
        val client = buildSocks5Client(socksPort, timeoutMs = timeoutMs)
        return probeSingleUrl(
            client = client,
            url = testUrl,
            label = serverName,
            budget = budget,
            recheckFast = recheckFast,
            suppressPingSuccessLog = suppressPingSuccessLog,
            failureReasons = failureReasons
        )
    }

    private fun summarizeFailureReason(message: String?): String {
        val lower = message.orEmpty().lowercase(java.util.Locale.ROOT)
        return when {
            lower.isBlank() -> "unknown"
            "connection refused" in lower -> "conn_refused"
            "timeout" in lower || "timed out" in lower -> "timeout"
            "eof" in lower || "connection reset" in lower || "broken pipe" in lower || "closed" in lower -> "conn_closed"
            "ssl" in lower || "tls" in lower || "handshake" in lower || "certificate" in lower -> "tls_error"
            "socks5" in lower -> "socks5_error"
            "http_" in lower -> lower.take(24)
            else -> lower.take(40)
        }
    }

    private suspend fun probeSingleUrl(
        client: OkHttpClient,
        url: String,
        label: String,
        budget: AdaptiveEngineBudget? = null,
        recheckFast: Boolean = true,
        suppressPingSuccessLog: Boolean = false,
        failureReasons: java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>? = null
    ): LatencyResult {
        val trimmed = url.trim()
        val targetUrl = if (trimmed.isEmpty()) DEFAULT_TEST_URL else normalizeTestUrl(trimmed)
        val parsedHttpUrl = targetUrl.toHttpUrlOrNull() ?: return LatencyResult.Timeout
        val request = Request.Builder()
            .url(parsedHttpUrl)
            .get()
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
            .header("Connection", "close")
            .build()
        return when (val outcome = executeTimedRequest(client, request, label = label)) {
            is ProbeAttemptOutcome.Success -> {
                val finalLatency = if (recheckFast && outcome.latencyMs < FAST_PING_THRESHOLD_MS) {
                    delay(FAST_RECHECK_DELAY_MS)
                    when (val recheck = executeTimedRequest(client, request, label = "$label#recheck")) {
                        is ProbeAttemptOutcome.Success -> recheck.latencyMs
                        else -> {
                            if (outcome.latencyMs < STRICT_FAST_REJECT_THRESHOLD_MS) {
                                AppLogStore.warn(
                                    "PING",
                                    "False fast OK rejected (<${STRICT_FAST_REJECT_THRESHOLD_MS}ms): $label (first=${outcome.latencyMs}ms)"
                                )
                                return LatencyResult.Timeout
                            } else {
                                outcome.latencyMs
                            }
                        }
                    }
                } else {
                    outcome.latencyMs
                }
                budget?.recordSuccess()
                val labelClass = classifyLatency(finalLatency)
                if (recheckFast && labelClass != "OK" && !suppressPingSuccessLog) {
                    AppLogStore.info("PING", "$labelClass ${finalLatency}ms: $label")
                }
                LatencyResult.Success(finalLatency)
            }
            is ProbeAttemptOutcome.UnexpectedHttpStatus -> {
                failureReasons?.computeIfAbsent("http_${outcome.code}") {
                    java.util.concurrent.atomic.AtomicInteger(0)
                }?.incrementAndGet()
                LatencyResult.Timeout
            }
            is ProbeAttemptOutcome.NetworkFailure -> {
                failureReasons?.computeIfAbsent(summarizeFailureReason(outcome.message)) {
                    java.util.concurrent.atomic.AtomicInteger(0)
                }?.incrementAndGet()
                if (isInfraFailureMessage(outcome.message)) {
                    budget?.recordInfraFailure(outcome.message)
                }
                LatencyResult.Timeout
            }
        }
    }

    private suspend fun executeTimedRequest(
        client: OkHttpClient,
        request: Request,
        label: String
    ): ProbeAttemptOutcome {
        val startNs = System.nanoTime()
        return try {
            var failureMessage: String? = null
            val code = suspendCancellableCoroutine<Int> { cont ->
                val call = client.newCall(request)
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        failureMessage = e.message
                        if (cont.isActive) {
                            runCatching { Log.d(TAG, "URL test failed ($label): ${e.message}") }
                            cont.resume(-1)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            response.use { res ->
                                // Require a real TLS handshake for HTTPS probe URLs (reject fake/plaintext hits).
                                if (request.url.isHttps && res.handshake == null) {
                                    failureMessage = "missing TLS handshake"
                                    if (cont.isActive) {
                                        cont.resume(-1)
                                    }
                                    return
                                }
                                val body = res.body
                                if (body != null) {
                                    val buf = ByteArray(4096)
                                    val stream = body.byteStream()
                                    var totalRead = 0
                                    while (totalRead < 8192) {
                                        val n = stream.read(buf)
                                        if (n <= 0) break
                                        totalRead += n
                                    }
                                }
                                if (cont.isActive) {
                                    cont.resume(res.code)
                                }
                            }
                        } catch (e: IOException) {
                            failureMessage = e.message
                            if (cont.isActive) {
                                runCatching { Log.d(TAG, "URL body read failed ($label): ${e.message}") }
                                cont.resume(-1)
                            }
                        } catch (e: Exception) {
                            failureMessage = e.message
                            if (cont.isActive) {
                                runCatching { Log.d(TAG, "URL body exception ($label): ${e.message}") }
                                cont.resume(-1)
                            }
                        }
                    }
                })
            }

            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            when {
                isValidProbeStatus(code, elapsedMs) ->
                    ProbeAttemptOutcome.Success(elapsedMs)
                code > 0 ->
                    ProbeAttemptOutcome.UnexpectedHttpStatus(code, elapsedMs)
                else ->
                    ProbeAttemptOutcome.NetworkFailure(elapsedMs, failureMessage)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            runCatching { Log.d(TAG, "URL test exception ($label): ${e.message}") }
            ProbeAttemptOutcome.NetworkFailure(elapsedMs, e.message)
        }
    }

    private class Socks5SocketFactory(
        private val socksPort: Int,
        private val handshakeTimeoutMs: Int
    ) : SocketFactory() {

        override fun createSocket(): Socket = Socks5Socket(socksPort, handshakeTimeoutMs)

        override fun createSocket(host: String, port: Int): Socket {
            return Socks5Socket(socksPort, handshakeTimeoutMs).apply {
                connect(InetSocketAddress.createUnresolved(host, port), handshakeTimeoutMs)
            }
        }

        override fun createSocket(host: String, port: Int, localHost: InetAddress?, localPort: Int): Socket {
            return createSocket(host, port)
        }

        override fun createSocket(host: InetAddress, port: Int): Socket {
            return Socks5Socket(socksPort, handshakeTimeoutMs).apply {
                connect(InetSocketAddress(host, port), handshakeTimeoutMs)
            }
        }

        override fun createSocket(
            address: InetAddress,
            port: Int,
            localAddress: InetAddress?,
            localPort: Int
        ): Socket = createSocket(address, port)
    }

    private class Socks5Socket(
        private val socksPort: Int,
        private val handshakeTimeoutMs: Int
    ) : Socket() {

        override fun connect(endpoint: SocketAddress) {
            connect(endpoint, handshakeTimeoutMs)
        }

        override fun connect(endpoint: SocketAddress, timeout: Int) {
            val inetEndpoint = endpoint as? InetSocketAddress
                ?: throw IOException("Unsupported endpoint address: $endpoint")
            val targetHost = inetEndpoint.hostString
            val targetPort = inetEndpoint.port
            if (targetHost.isNullOrBlank() || targetPort !in 1..65535) {
                throw IOException("Invalid SOCKS5 target: $targetHost:$targetPort")
            }

            val effectiveTimeout = if (timeout > 0) timeout else handshakeTimeoutMs
            val localConnectTimeout = minOf(effectiveTimeout, LOCAL_CONNECT_TIMEOUT_MS)
            super.connect(InetSocketAddress("127.0.0.1", socksPort), localConnectTimeout)
            super.setSoTimeout(effectiveTimeout)
            runCatching { super.setTcpNoDelay(true) }

            val out = super.getOutputStream()
            val input = DataInputStream(super.getInputStream())

            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()

            val methodReply = ByteArray(2)
            input.readFully(methodReply)
            if (methodReply[0] != 0x05.toByte() || methodReply[1] != 0x00.toByte()) {
                throw IOException("SOCKS5 auth negotiation failed: method=${methodReply[1].toInt() and 0xFF}")
            }

            val ipv4Bytes = parseIpv4Literal(targetHost)
            val req = if (ipv4Bytes != null) {
                byteArrayOf(
                    0x05, 0x01, 0x00, 0x01,
                    ipv4Bytes[0], ipv4Bytes[1], ipv4Bytes[2], ipv4Bytes[3],
                    ((targetPort ushr 8) and 0xFF).toByte(),
                    (targetPort and 0xFF).toByte()
                )
            } else {
                val hostBytes = targetHost.toByteArray(StandardCharsets.UTF_8)
                if (hostBytes.size > 255) {
                    throw IOException("Target hostname too long for SOCKS5: ${hostBytes.size}")
                }
                ByteArray(7 + hostBytes.size).apply {
                    this[0] = 0x05
                    this[1] = 0x01
                    this[2] = 0x00
                    this[3] = 0x03
                    this[4] = hostBytes.size.toByte()
                    System.arraycopy(hostBytes, 0, this, 5, hostBytes.size)
                    this[5 + hostBytes.size] = ((targetPort ushr 8) and 0xFF).toByte()
                    this[6 + hostBytes.size] = (targetPort and 0xFF).toByte()
                }
            }
            out.write(req)
            out.flush()

            val header = ByteArray(4)
            input.readFully(header)
            if (header[0] != 0x05.toByte()) {
                throw IOException("Invalid SOCKS5 reply version: ${header[0].toInt() and 0xFF}")
            }
            val status = header[1].toInt() and 0xFF
            if (status != 0x00) {
                throw IOException("SOCKS5 CONNECT failed with status $status")
            }

            when (header[3].toInt() and 0xFF) {
                0x01 -> input.readFully(ByteArray(4 + 2))
                0x04 -> input.readFully(ByteArray(16 + 2))
                0x03 -> {
                    val len = input.readUnsignedByte()
                    input.readFully(ByteArray(len + 2))
                }
                else -> throw IOException("Unsupported SOCKS5 reply ATYP: ${header[3].toInt() and 0xFF}")
            }
        }

        private fun parseIpv4Literal(host: String): ByteArray? {
            val parts = host.split('.')
            if (parts.size != 4) return null
            val out = ByteArray(4)
            for (i in 0 until 4) {
                val n = parts[i].toIntOrNull() ?: return null
                if (n !in 0..255) return null
                out[i] = n.toByte()
            }
            return out
        }
    }
}