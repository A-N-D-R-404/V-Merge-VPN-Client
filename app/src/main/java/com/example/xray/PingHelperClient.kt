package com.example.xray

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * IPC client for [PingHelperService] (`:ping` process). Keeps the helper
 * bound for the duration of a test session and fails pending requests cleanly
 * if the isolated process restarts or disconnects.
 */
class PingHelperClient(private val context: Context) {

    private val appContext = context.applicationContext
    private val bindMutex = Mutex()
    private val requestIdGen = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<Bundle>>()
    private val activeSessions = AtomicInteger(0)

    @Volatile
    private var serviceMessenger: Messenger? = null
    private var bindDeferred: CompletableDeferred<Messenger?>? = null
    private var bound = false

    private val replyMessenger by lazy {
        Messenger(object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                val deferred = pending.remove(msg.arg1) ?: return
                deferred.complete(Bundle(msg.data))
            }
        })
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val m = service?.let { Messenger(it) }
            serviceMessenger = m
            bindDeferred?.complete(m)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            serviceMessenger = null
            bound = false
            bindDeferred?.complete(null)
            bindDeferred = null
            failAllPending()
        }

        override fun onBindingDied(name: ComponentName?) {
            serviceMessenger = null
            bound = false
            bindDeferred?.complete(null)
            bindDeferred = null
            failAllPending()
        }
    }

    private fun failAllPending() {
        val keys = pending.keys.toList()
        keys.forEach { key ->
            pending.remove(key)?.complete(Bundle().apply {
                putBoolean(PingHelperService.KEY_SUCCESS, false)
                putString(PingHelperService.KEY_ERROR, "ping helper disconnected")
            })
        }
    }

    suspend fun beginSession() {
        activeSessions.incrementAndGet()
        ensureConnected()
    }

    suspend fun endSession() {
        if (activeSessions.decrementAndGet() <= 0) {
            activeSessions.set(0)
            unbindIfIdle()
        }
    }

    private suspend fun ensureConnected(timeoutMs: Long = 5_000L): Messenger? = bindMutex.withLock {
        serviceMessenger?.let { return@withLock it }
        val existing = bindDeferred
        val deferred = existing ?: CompletableDeferred<Messenger?>().also { def ->
            bindDeferred = def
            val intent = Intent(appContext, PingHelperService::class.java)
            val ok = runCatching {
                appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
            }.getOrDefault(false)
            bound = ok
            if (!ok) {
                bindDeferred = null
                def.complete(null)
            }
        }
        val result = withTimeoutOrNull(timeoutMs) { deferred.await() }
        if (result == null) {
            bindDeferred = null
            if (bound) {
                runCatching { appContext.unbindService(connection) }
                bound = false
            }
        }
        result
    }

    private suspend fun unbindIfIdle() = bindMutex.withLock {
        if (activeSessions.get() > 0 || pending.isNotEmpty()) return@withLock
        serviceMessenger = null
        bindDeferred = null
        if (bound) {
            runCatching { appContext.unbindService(connection) }
            bound = false
        }
    }

    suspend fun pingBatch(
        datDir: String,
        outboundConfigsJson: List<String>,
        timeoutSec: Int,
        url: String,
        outboundTag: String = XrayConfigBuilder.TAG_PROXY
    ): Pair<LibXrayCallResult, List<PingBatchItemResult>> {
        if (outboundConfigsJson.isEmpty()) {
            return LibXrayCallResult(success = true) to emptyList()
        }
        val messenger = ensureConnected()
            ?: return LibXrayCallResult(success = false, error = "ping helper bind failed") to emptyList()

        val reqId = requestIdGen.getAndIncrement()
        val deferred = CompletableDeferred<Bundle>()
        pending[reqId] = deferred

        val msg = Message.obtain(null, PingHelperService.MSG_PING_BATCH, reqId, 0).apply {
            replyTo = replyMessenger
            data = Bundle().apply {
                putString(PingHelperService.KEY_DAT_DIR, datDir)
                putStringArrayList(PingHelperService.KEY_CONFIGS, ArrayList(outboundConfigsJson))
                putInt(PingHelperService.KEY_TIMEOUT_SEC, timeoutSec)
                putString(PingHelperService.KEY_URL, url)
                putString(PingHelperService.KEY_OUTBOUND_TAG, outboundTag)
            }
        }

        val sent = runCatching { messenger.send(msg) }.isSuccess
        if (!sent) {
            pending.remove(reqId)
            return LibXrayCallResult(success = false, error = "ping helper send failed") to emptyList()
        }

        val waitMs = (timeoutSec.toLong() + 6L) * 1_000L
        val reply = withTimeoutOrNull(waitMs) { deferred.await() }
        pending.remove(reqId)
        if (reply == null) {
            return LibXrayCallResult(success = false, error = "ping helper IPC timeout") to emptyList()
        }

        val ok = reply.getBoolean(PingHelperService.KEY_SUCCESS, false)
        val err = reply.getString(PingHelperService.KEY_ERROR).orEmpty()
        val itemOk = reply.getBooleanArray(PingHelperService.KEY_ITEM_SUCCESS) ?: BooleanArray(0)
        val itemDelay = reply.getLongArray(PingHelperService.KEY_ITEM_DELAY_MS) ?: LongArray(0)
        val itemErr = reply.getStringArrayList(PingHelperService.KEY_ITEM_ERROR) ?: arrayListOf()
        val count = minOf(itemOk.size, itemDelay.size)
        val items = List(count) { i ->
            PingBatchItemResult(
                success = itemOk[i],
                delayMs = itemDelay[i],
                error = itemErr.getOrElse(i) { "" }
            )
        }
        return LibXrayCallResult(success = ok, error = err) to items
    }

    data class ExitAndSpeedBatchResult(
        val exitCountries: Map<String, String> = emptyMap(),
        val speedsMbps: Map<String, Double> = emptyMap()
    )

    suspend fun resolveExitCountries(
        datDir: String,
        serverIds: List<String>,
        outboundJsons: List<String>,
        timeoutMs: Long = 2_500L
    ): Map<String, String> = resolveExitAndSpeeds(
        datDir = datDir,
        serverIds = serverIds,
        outboundJsons = outboundJsons,
        resolveExit = true,
        measureSpeed = false,
        timeoutMs = timeoutMs
    ).exitCountries

    suspend fun resolveExitAndSpeeds(
        datDir: String,
        serverIds: List<String>,
        outboundJsons: List<String>,
        resolveExit: Boolean,
        measureSpeed: Boolean,
        timeoutMs: Long = 2_500L
    ): ExitAndSpeedBatchResult {
        if (serverIds.isEmpty() || serverIds.size != outboundJsons.size) {
            return ExitAndSpeedBatchResult()
        }
        if (!resolveExit && !measureSpeed) {
            return ExitAndSpeedBatchResult()
        }
        val messenger = ensureConnected() ?: return ExitAndSpeedBatchResult()

        val reqId = requestIdGen.getAndIncrement()
        val deferred = CompletableDeferred<Bundle>()
        pending[reqId] = deferred

        val msg = Message.obtain(null, PingHelperService.MSG_RESOLVE_EXIT_BATCH, reqId, 0).apply {
            replyTo = replyMessenger
            data = Bundle().apply {
                putString(PingHelperService.KEY_DAT_DIR, datDir)
                putStringArrayList(PingHelperService.KEY_SERVER_IDS, ArrayList(serverIds))
                putStringArrayList(PingHelperService.KEY_OUTBOUND_JSONS, ArrayList(outboundJsons))
                putLong(PingHelperService.KEY_TIMEOUT_MS, timeoutMs)
                putBoolean(PingHelperService.KEY_RESOLVE_EXIT, resolveExit)
                putBoolean(PingHelperService.KEY_MEASURE_SPEED, measureSpeed)
            }
        }
        if (runCatching { messenger.send(msg) }.isFailure) {
            pending.remove(reqId)
            return ExitAndSpeedBatchResult()
        }

        val waitBudgetMs = timeoutMs + if (measureSpeed) 14_000L else 8_000L
        val reply = withTimeoutOrNull(waitBudgetMs) { deferred.await() }
        pending.remove(reqId)
        reply ?: return ExitAndSpeedBatchResult()
        val ids = reply.getStringArrayList(PingHelperService.KEY_EXIT_IDS) ?: arrayListOf()
        val codes = reply.getStringArrayList(PingHelperService.KEY_EXIT_CODES) ?: arrayListOf()
        val exitOut = LinkedHashMap<String, String>()
        for (i in 0 until minOf(ids.size, codes.size)) {
            exitOut[ids[i]] = codes[i]
        }
        val speedIds = reply.getStringArrayList(PingHelperService.KEY_SPEED_IDS) ?: arrayListOf()
        val speedArr = reply.getDoubleArray(PingHelperService.KEY_SPEED_MBPS) ?: DoubleArray(0)
        val speedOut = LinkedHashMap<String, Double>()
        for (i in 0 until minOf(speedIds.size, speedArr.size)) {
            val v = speedArr[i]
            if (v.isFinite() && v >= 0.0) {
                speedOut[speedIds[i]] = v
            }
        }
        return ExitAndSpeedBatchResult(
            exitCountries = exitOut,
            speedsMbps = speedOut
        )
    }
}
