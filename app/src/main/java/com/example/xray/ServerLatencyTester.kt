package com.example.xray

import android.content.Context
import android.util.Log
import com.example.model.LatencyResult
import com.example.model.ServerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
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
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlin.coroutines.resume

class ServerLatencyTester(private val context: Context) {

    companion object {
        private const val TAG = "ServerLatencyTester"
        const val DEFAULT_TEST_URL = "https://cp.cloudflare.com/generate_204"
        const val TIMEOUT_MS = 8000L
        const val DEFAULT_CONCURRENT_TESTS = 5
        const val MIN_CONCURRENT_TESTS = 1
        const val RECOMMENDED_MAX_CONCURRENT_TESTS = 10
        const val MAX_CONCURRENT_TESTS = 100
        private const val BATCH_SIZE = MAX_CONCURRENT_TESTS

        private const val DNS_PROBE_HOST = "www.google.com"
        private const val DNS_PROBE_SERVER = "1.1.1.1"
        private const val DNS_PROBE_PORT = 53
        private const val DNS_PROBE_TIMEOUT_MS = 4000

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

        internal fun buildDnsQueryPacket(hostname: String): ByteArray {
            val id = (System.nanoTime() and 0xFFFF).toInt()
            val header = ByteBuffer.allocate(12).apply {
                putShort(id.toShort())
                putShort(0x0100) // standard query, recursion desired
                putShort(1)      // QDCOUNT
                putShort(0)      // ANCOUNT
                putShort(0)      // NSCOUNT
                putShort(0)      // ARCOUNT
            }.array()
            val labels = hostname.trim().trimEnd('.').split('.').filter { it.isNotEmpty() }
            val nameBytes = ByteBuffer.allocate(labels.sumOf { 1 + it.length } + 1).apply {
                for (label in labels) {
                    put(label.length.toByte())
                    put(label.toByteArray(StandardCharsets.US_ASCII))
                }
                put(0)
            }.array()
            val question = ByteBuffer.allocate(4).apply {
                putShort(1) // QTYPE A
                putShort(1) // QCLASS IN
            }.array()
            return header + nameBytes + question
        }
    }

    private sealed interface ProbeAttemptOutcome {
        data class Success(val latencyMs: Long) : ProbeAttemptOutcome
        data class UnexpectedHttpStatus(val code: Int, val elapsedMs: Long) : ProbeAttemptOutcome
        data class NetworkFailure(val elapsedMs: Long, val message: String?) : ProbeAttemptOutcome
    }

    private val coreMutex = Mutex()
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

    suspend fun testServer(
        server: ServerConfig,
        testUrl: String = DEFAULT_TEST_URL
    ): LatencyResult = withContext(Dispatchers.IO) {
        coreMutex.withLock {
            testSingleServerLocked(server, testUrl)
        }
    }

    suspend fun testServers(
        servers: List<ServerConfig>,
        concurrentTests: Int = DEFAULT_CONCURRENT_TESTS,
        testUrl: String = DEFAULT_TEST_URL,
        onServerStarted: (String) -> Unit,
        onServerFinished: (String, LatencyResult) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) return@withContext

        val effectiveConcurrency = concurrentTests.coerceIn(MIN_CONCURRENT_TESTS, MAX_CONCURRENT_TESTS)

        coreMutex.withLock {
            LibXrayBridge.initContext(context)
            val datDir = File(context.filesDir, "xray_dat").apply { mkdirs() }.absolutePath
            val semaphore = Semaphore(effectiveConcurrency)

            for (batch in servers.chunked(BATCH_SIZE)) {
                runBatchWithBisect(
                    batch = batch,
                    datDir = datDir,
                    semaphore = semaphore,
                    testUrl = testUrl,
                    onServerStarted = onServerStarted,
                    onServerFinished = onServerFinished
                )
            }
        }
    }

    private suspend fun runBatchWithBisect(
        batch: List<ServerConfig>,
        datDir: String,
        semaphore: Semaphore,
        testUrl: String,
        onServerStarted: (String) -> Unit,
        onServerFinished: (String, LatencyResult) -> Unit
    ) {
        if (batch.isEmpty()) return

        val validServers = mutableListOf<ServerConfig>()
        for (server in batch) {
            val buildOk = runCatching { XrayConfigBuilder.buildOutbound(server) }.isSuccess
            if (buildOk) {
                validServers.add(server)
            } else {
                onServerStarted(server.id)
                onServerFinished(server.id, LatencyResult.Timeout)
            }
        }
        if (validServers.isEmpty()) return

        if (validServers.size == 1) {
            val server = validServers.first()
            onServerStarted(server.id)
            val res = testSingleServerLocked(server, testUrl)
            onServerFinished(server.id, res)
            return
        }

        val ports = LibXrayBridge.allocateFreePorts(validServers.size)
        if (ports.size < validServers.size) {
            for (server in validServers) {
                onServerStarted(server.id)
                val res = testSingleServerLocked(server, testUrl)
                onServerFinished(server.id, res)
            }
            return
        }

        val batchEntries = validServers.zip(ports)
        val batchJson = runCatching {
            XrayConfigBuilder.buildBatchUrlTestXrayJson(batchEntries)
        }.getOrNull()

        if (batchJson == null) {
            val mid = validServers.size / 2
            runBatchWithBisect(validServers.take(mid), datDir, semaphore, testUrl, onServerStarted, onServerFinished)
            runBatchWithBisect(validServers.drop(mid), datDir, semaphore, testUrl, onServerStarted, onServerFinished)
            return
        }

        if (LibXrayBridge.isRunning()) LibXrayBridge.stopXray()
        LibXrayBridge.clearSocketProtector()

        val startResult = LibXrayBridge.startXrayFromJson(datDir, batchJson)
        if (!startResult.success) {
            runCatching {
                Log.w(TAG, "Batch Xray start failed for ${validServers.size} nodes (${startResult.error}); bisecting")
            }
            val mid = validServers.size / 2
            runBatchWithBisect(validServers.take(mid), datDir, semaphore, testUrl, onServerStarted, onServerFinished)
            runBatchWithBisect(validServers.drop(mid), datDir, semaphore, testUrl, onServerStarted, onServerFinished)
            return
        }

        try {
            waitForLocalPort(ports.first())
            coroutineScope {
                batchEntries.map { (server, port) ->
                    async {
                        semaphore.withPermit {
                            onServerStarted(server.id)
                            val ready = waitForLocalPort(port)
                            val result = if (ready) {
                                measureHttpThroughSocks5(port, server.name, testUrl)
                            } else {
                                LatencyResult.Timeout
                            }
                            onServerFinished(server.id, result)
                        }
                    }
                }.awaitAll()
            }
        } finally {
            withContext(NonCancellable) {
                if (LibXrayBridge.isRunning()) LibXrayBridge.stopXray()
            }
        }
    }

    suspend fun testConnectedTunnel(
        socksPort: Int = 0,
        testUrl: String = DEFAULT_TEST_URL
    ): LatencyResult = withContext(Dispatchers.IO) {
        if (socksPort > 0) {
            return@withContext measureHttpThroughSocks5(socksPort, "connected-tunnel", testUrl)
        }
        probeSingleUrl(baseHttpClient, testUrl, label = "connected-tunnel")
    }

    suspend fun testThroughSocks5Port(
        socksPort: Int,
        serverName: String,
        testUrl: String = DEFAULT_TEST_URL
    ): LatencyResult = withContext(Dispatchers.IO) {
        if (socksPort <= 0) return@withContext LatencyResult.Timeout
        measureHttpThroughSocks5(socksPort, serverName, testUrl)
    }

    private suspend fun testSingleServerLocked(
        server: ServerConfig,
        testUrl: String = DEFAULT_TEST_URL
    ): LatencyResult {
        return try {
            LibXrayBridge.initContext(context)
            val datDir = File(context.filesDir, "xray_dat").apply { mkdirs() }.absolutePath
            val socksPort = LibXrayBridge.allocateFreePort(10808)
            val xrayJson = XrayConfigBuilder.buildUrlTestXrayJson(server = server, socksPort = socksPort)

            if (LibXrayBridge.isRunning()) LibXrayBridge.stopXray()
            LibXrayBridge.clearSocketProtector()

            val startResult = LibXrayBridge.startXrayFromJson(datDir, xrayJson)
            if (!startResult.success) {
                runCatching {
                    Log.w(TAG, "Single test Xray start failed for ${server.name}: ${startResult.error}")
                }
                return LatencyResult.Timeout
            }

            try {
                if (!waitForLocalPort(socksPort)) {
                    runCatching {
                        Log.w(TAG, "Local SOCKS5 port $socksPort did not open in time for ${server.name}")
                    }
                    return LatencyResult.Timeout
                }
                measureHttpThroughSocks5(socksPort, server.name, testUrl)
            } finally {
                withContext(NonCancellable) {
                    if (LibXrayBridge.isRunning()) LibXrayBridge.stopXray()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "Latency test error for ${server.name}: ${e.message}") }
            LatencyResult.Timeout
        }
    }

    private suspend fun waitForLocalPort(port: Int): Boolean {
        repeat(100) {
            val open = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 150)
                }
                true
            }.getOrDefault(false)
            if (open) {
                delay(30L)
                return true
            }
            delay(50L)
        }
        return false
    }

    internal fun buildSocks5Client(socksPort: Int): OkHttpClient {
        val socksDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                return listOf(InetAddress.getByAddress(hostname, byteArrayOf(127, 0, 0, 1)))
            }
        }
        return baseHttpClient.newBuilder()
            .dns(socksDns)
            .socketFactory(Socks5SocketFactory(socksPort, TIMEOUT_MS.toInt()))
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
        testUrl: String = DEFAULT_TEST_URL
    ): LatencyResult {
        val client = buildSocks5Client(socksPort)
        val httpResult = probeSingleUrl(client, testUrl, label = serverName)
        if (httpResult !is LatencyResult.Success) {
            return httpResult
        }

        // HTTP worked. Now verify that DNS-over-proxy also works, because
        // real VPN traffic requires resolving hostnames through the tunnel.
        val dnsOk = probeDnsThroughSocks5(socksPort)
        return if (dnsOk) {
            httpResult
        } else {
            runCatching {
                Log.w(TAG, "DNS-over-SOCKS5 probe failed for $serverName — marking as Timeout")
            }
            LatencyResult.Timeout
        }
    }

    private suspend fun probeDnsThroughSocks5(socksPort: Int): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val query = buildDnsQueryPacket(DNS_PROBE_HOST)
            Socks5Socket(socksPort, DNS_PROBE_TIMEOUT_MS).use { socket ->
                socket.connect(InetSocketAddress(DNS_PROBE_SERVER, DNS_PROBE_PORT), DNS_PROBE_TIMEOUT_MS)
                socket.soTimeout = DNS_PROBE_TIMEOUT_MS
                val out = socket.getOutputStream()
                out.write(ByteArray(2).apply {
                    this[0] = ((query.size ushr 8) and 0xFF).toByte()
                    this[1] = (query.size and 0xFF).toByte()
                })
                out.write(query)
                out.flush()

                val input = DataInputStream(socket.getInputStream())
                val lenBytes = ByteArray(2)
                input.readFully(lenBytes)
                val respLen = ((lenBytes[0].toInt() and 0xFF) shl 8) or (lenBytes[1].toInt() and 0xFF)
                if (respLen <= 0 || respLen > 4096) return@runCatching false

                val resp = ByteArray(respLen)
                input.readFully(resp)
                if (resp.size < 12) return@runCatching false

                val rcode = resp[3].toInt() and 0x0F
                rcode == 0 || rcode == 3 // NOERROR or NXDOMAIN — DNS works
            }
        }.getOrDefault(false)
    }

    private suspend fun probeSingleUrl(
        client: OkHttpClient,
        url: String,
        label: String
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
            is ProbeAttemptOutcome.Success -> LatencyResult.Success(outcome.latencyMs)
            is ProbeAttemptOutcome.UnexpectedHttpStatus,
            is ProbeAttemptOutcome.NetworkFailure -> LatencyResult.Timeout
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
            super.connect(InetSocketAddress("127.0.0.1", socksPort), effectiveTimeout)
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

            val hostBytes = targetHost.toByteArray(StandardCharsets.UTF_8)
            if (hostBytes.size > 255) {
                throw IOException("Target hostname too long for SOCKS5: ${hostBytes.size}")
            }
            val req = ByteArray(7 + hostBytes.size)
            req[0] = 0x05
            req[1] = 0x01
            req[2] = 0x00
            req[3] = 0x03
            req[4] = hostBytes.size.toByte()
            System.arraycopy(hostBytes, 0, req, 5, hostBytes.size)
            req[5 + hostBytes.size] = ((targetPort ushr 8) and 0xFF).toByte()
            req[6 + hostBytes.size] = (targetPort and 0xFF).toByte()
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
    }
}