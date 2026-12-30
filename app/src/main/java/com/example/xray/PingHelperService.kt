package com.example.xray

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * Isolated helper service running in `:ping` process so Xray-core's `pingBatch`
 * and exit-country probes can run completely independently of an active VPN
 * tunnel in the main process, bypassing both our own VPN and external VPNs.
 */
class PingHelperService : Service() {

    companion object {
        const val MSG_PING_BATCH = 1
        const val MSG_PING_BATCH_REPLY = 2
        const val MSG_RESOLVE_EXIT_BATCH = 3
        const val MSG_RESOLVE_EXIT_BATCH_REPLY = 4

        const val KEY_DAT_DIR = "dat_dir"
        const val KEY_CONFIGS = "configs"
        const val KEY_TIMEOUT_SEC = "timeout_sec"
        const val KEY_URL = "url"
        const val KEY_OUTBOUND_TAG = "outbound_tag"

        const val KEY_SUCCESS = "success"
        const val KEY_ERROR = "error"
        const val KEY_ITEM_SUCCESS = "item_success"
        const val KEY_ITEM_DELAY_MS = "item_delay_ms"
        const val KEY_ITEM_ERROR = "item_error"

        const val KEY_SERVER_IDS = "server_ids"
        const val KEY_OUTBOUND_JSONS = "outbound_jsons"
        const val KEY_TIMEOUT_MS = "timeout_ms"
        const val KEY_RESOLVE_EXIT = "resolve_exit"
        const val KEY_MEASURE_SPEED = "measure_speed"
        const val KEY_EXIT_IDS = "exit_ids"
        const val KEY_EXIT_CODES = "exit_codes"
        const val KEY_SPEED_IDS = "speed_ids"
        const val KEY_SPEED_MBPS = "speed_mbps"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val coreMutex = Mutex()
    private val messenger by lazy { Messenger(IncomingHandler(Looper.getMainLooper())) }

    private inner class IncomingHandler(looper: Looper) : Handler(looper) {
        override fun handleMessage(msg: Message) {
            val replyTo = msg.replyTo ?: return
            val requestId = msg.arg1
            val data = Bundle(msg.data)
            when (msg.what) {
                MSG_PING_BATCH -> serviceScope.launch {
                    val replyBundle = handlePingBatch(data)
                    sendReply(replyTo, MSG_PING_BATCH_REPLY, requestId, replyBundle)
                }

                MSG_RESOLVE_EXIT_BATCH -> serviceScope.launch {
                    val replyBundle = handleResolveExitBatch(data)
                    sendReply(replyTo, MSG_RESOLVE_EXIT_BATCH_REPLY, requestId, replyBundle)
                }

                else -> super.handleMessage(msg)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        LibXrayBridge.initContext(applicationContext)
        UnderlyingNetworkHelper.ensureCallbackRegistered(applicationContext)
        registerBypassProtector()
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        serviceScope.cancel()
        runCatching {
            if (LibXrayBridge.isRunning()) {
                LibXrayBridge.stopXrayAndWait(500L)
            }
        }
        super.onDestroy()
    }

    private fun registerBypassProtector() {
        LibXrayBridge.registerSocketProtector { fd ->
            UnderlyingNetworkHelper.bindFdToNonVpnNetwork(applicationContext, fd)
        }
    }

    private suspend fun handlePingBatch(data: Bundle): Bundle = coreMutex.withLock {
        val datDir = data.getString(KEY_DAT_DIR).orEmpty()
        val configs = data.getStringArrayList(KEY_CONFIGS) ?: arrayListOf()
        val timeoutSec = data.getInt(KEY_TIMEOUT_SEC, 6).coerceAtLeast(1)
        val url = data.getString(KEY_URL).orEmpty().ifBlank { ServerLatencyTester.DEFAULT_TEST_URL }
        val outboundTag = data.getString(KEY_OUTBOUND_TAG).orEmpty().ifBlank { XrayConfigBuilder.TAG_PROXY }

        if (LibXrayBridge.isRunning()) {
            LibXrayBridge.stopXrayAndWait()
        }
        registerBypassProtector()

        val (callRes, items) = LibXrayBridge.pingBatch(
            datDir = datDir,
            outboundConfigsJson = configs,
            timeoutSec = timeoutSec,
            url = url,
            outboundTag = outboundTag
        )
        Bundle().apply {
            putBoolean(KEY_SUCCESS, callRes.success)
            putString(KEY_ERROR, callRes.error)
            putBooleanArray(KEY_ITEM_SUCCESS, BooleanArray(items.size) { items[it].success })
            putLongArray(KEY_ITEM_DELAY_MS, LongArray(items.size) { items[it].delayMs })
            putStringArrayList(KEY_ITEM_ERROR, ArrayList(items.map { it.error }))
        }
    }

    private suspend fun handleResolveExitBatch(data: Bundle): Bundle = coreMutex.withLock {
        val datDir = data.getString(KEY_DAT_DIR).orEmpty()
        val serverIds = data.getStringArrayList(KEY_SERVER_IDS) ?: arrayListOf()
        val outboundJsons = data.getStringArrayList(KEY_OUTBOUND_JSONS) ?: arrayListOf()
        val timeoutMs = data.getLong(KEY_TIMEOUT_MS, 2_500L).coerceIn(1_000L, 6_000L)
        val resolveExit = data.getBoolean(KEY_RESOLVE_EXIT, true)
        val measureSpeed = data.getBoolean(KEY_MEASURE_SPEED, false)

        if (serverIds.isEmpty() || serverIds.size != outboundJsons.size) {
            return@withLock Bundle()
        }
        if (!resolveExit && !measureSpeed) {
            return@withLock Bundle()
        }

        val ports = LibXrayBridge.allocateFreePorts(serverIds.size)
        if (ports.size < serverIds.size) {
            LibXrayBridge.releasePorts(ports)
            return@withLock Bundle()
        }

        val batchJson = runCatching {
            XrayConfigBuilder.buildBatchUrlTestFromOutboundsJson(outboundJsons, ports)
        }.getOrNull()
        if (batchJson == null) {
            LibXrayBridge.releasePorts(ports)
            return@withLock Bundle()
        }

        val exitIds = ArrayList<String>()
        val exitCodes = ArrayList<String>()
        val speedIds = ArrayList<String>()
        val speedValues = ArrayList<Double>()
        try {
            if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait()
            registerBypassProtector()
            val started = LibXrayBridge.startXrayFromJson(datDir, batchJson).success
            if (started && waitForPort(ports.first(), 2_000L)) {
                val results = coroutineScope {
                    serverIds.indices.map { idx ->
                        async {
                            val port = ports[idx]
                            val ready = idx == 0 || waitForPort(port, 1_000L)
                            if (!ready) return@async null
                            val code = if (resolveExit) fetchExitCountryCode(port, timeoutMs) else null
                            val mbps = if (measureSpeed) {
                                measureQuickSpeedMbps(port, maxOf(timeoutMs, 3_500L)) ?: 0.0
                            } else {
                                null
                            }
                            Triple(serverIds[idx], code, mbps)
                        }
                    }.awaitAll()
                }
                results.filterNotNull().forEach { (id, code, mbps) ->
                    if (code != null) {
                        exitIds.add(id)
                        exitCodes.add(code)
                    }
                    if (mbps != null && mbps.isFinite() && mbps >= 0.0) {
                        speedIds.add(id)
                        speedValues.add(mbps)
                    }
                }
            }
        } finally {
            runCatching {
                if (LibXrayBridge.isRunning()) LibXrayBridge.stopXrayAndWait()
            }
            LibXrayBridge.releasePorts(ports)
        }

        Bundle().apply {
            putStringArrayList(KEY_EXIT_IDS, exitIds)
            putStringArrayList(KEY_EXIT_CODES, exitCodes)
            putStringArrayList(KEY_SPEED_IDS, speedIds)
            putDoubleArray(KEY_SPEED_MBPS, speedValues.toDoubleArray())
        }
    }

    private suspend fun waitForPort(port: Int, maxWaitMs: Long): Boolean {
        val deadlineNs = System.nanoTime() + maxWaitMs * 1_000_000L
        while (System.nanoTime() < deadlineNs) {
            val open = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 120) }
                true
            }.getOrDefault(false)
            if (open) return true
            delay(25L)
        }
        return false
    }

    private fun fetchExitCountryCode(socksPort: Int, timeoutMs: Long): String? = runCatching {
        val client = OkHttpClient.Builder()
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    listOf(InetAddress.getByAddress(hostname, byteArrayOf(127, 0, 0, 1)))
            })
            .socketFactory(LocalSocks5SocketFactory(socksPort, timeoutMs.toInt()))
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 1_000L, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
        val req = Request.Builder()
            .url("https://cp.cloudflare.com/cdn-cgi/trace")
            .get()
            .header("Connection", "close")
            .build()
        val body = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.string().orEmpty()
        }
        val loc = body.lineSequence().firstOrNull { it.startsWith("loc=") }
            ?.removePrefix("loc=")?.trim()?.uppercase(java.util.Locale.ROOT)
        loc?.takeIf { it.length == 2 && it != "XX" && it != "T1" }
    }.getOrNull()

    private fun measureQuickSpeedMbps(socksPort: Int, timeoutMs: Long): Double? {
        val client = OkHttpClient.Builder()
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    listOf(InetAddress.getByAddress(hostname, byteArrayOf(127, 0, 0, 1)))
            })
            .socketFactory(LocalSocks5SocketFactory(socksPort, timeoutMs.toInt()))
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 1_500L, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
        for (url in ServerLatencyTester.QUICK_SPEED_PROBE_URLS) {
            val mbps = ServerLatencyTester.executeQuickSpeedProbe(client, url, timeoutMs)
            if (mbps != null && mbps.isFinite() && mbps > 0.0) return mbps
        }
        return null
    }

    private fun sendReply(replyTo: Messenger, what: Int, requestId: Int, bundle: Bundle) {
        runCatching {
            val reply = Message.obtain(null, what, requestId, 0).apply {
                data = bundle
            }
            replyTo.send(reply)
        }
    }

    private class LocalSocks5SocketFactory(
        private val socksPort: Int,
        private val connectTimeoutMs: Int
    ) : SocketFactory() {
        override fun createSocket(): Socket = Socks5ClientSocket(socksPort, connectTimeoutMs)
        override fun createSocket(host: String?, port: Int): Socket = createSocket()
        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket = createSocket()
        override fun createSocket(host: InetAddress?, port: Int): Socket = createSocket()
        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket = createSocket()
    }

    private class Socks5ClientSocket(
        private val socksPort: Int,
        private val connectTimeoutMs: Int
    ) : Socket() {
        override fun connect(endpoint: java.net.SocketAddress?, timeout: Int) {
            val inet = endpoint as? InetSocketAddress ?: throw java.io.IOException("Invalid SOCKS5 target")
            val host = inet.hostString?.takeIf { it.isNotBlank() } ?: throw java.io.IOException("Empty SOCKS5 host")
            val targetPort = inet.port
            val effTimeout = if (timeout > 0) timeout else connectTimeoutMs
            super.connect(InetSocketAddress("127.0.0.1", socksPort), effTimeout.coerceAtLeast(1_000))
            soTimeout = effTimeout.coerceAtLeast(1_000)

            val out = getOutputStream()
            val input = java.io.DataInputStream(getInputStream())
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()
            val authReply = ByteArray(2)
            input.readFully(authReply)
            if (authReply[0] != 0x05.toByte() || authReply[1] != 0x00.toByte()) {
                throw java.io.IOException("SOCKS5 auth rejected")
            }
            val hostBytes = host.toByteArray(Charsets.UTF_8)
            val req = ByteArray(4 + 1 + hostBytes.size + 2)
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
            if (header[0] != 0x05.toByte() || header[1] != 0x00.toByte()) {
                throw java.io.IOException("SOCKS5 connect error: ${header[1]}")
            }
            when (header[3].toInt() and 0xFF) {
                0x01 -> input.readFully(ByteArray(4 + 2))
                0x04 -> input.readFully(ByteArray(16 + 2))
                0x03 -> {
                    val len = input.readUnsignedByte()
                    input.readFully(ByteArray(len + 2))
                }
            }
        }
    }
}
