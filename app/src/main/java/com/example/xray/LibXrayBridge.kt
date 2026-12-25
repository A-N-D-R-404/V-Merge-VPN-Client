package com.example.xray

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.util.Log
import com.example.data.AppLogStore
import go.Seq
import libXray.DialerController
import libXray.LibXray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

data class LibXrayCallResult(
    val success: Boolean,
    val data: String = "",
    val error: String = ""
)

data class PingBatchItemResult(
    val success: Boolean,
    val delayMs: Long,
    val error: String = ""
)

object LibXrayBridge {

    private const val TAG_XRAY_CONFIG = "XrayConfig"
    private const val TAG_GO_LOG = "GoLog"
    private const val METHOD_GET_FREE_PORTS = "getFreePorts"
    private const val METHOD_RUN_XRAY = "runXray"
    private const val METHOD_STOP_XRAY = "stopXray"
    private const val METHOD_PING_BATCH = "pingBatch"
    private const val METHOD_XRAY_VERSION = "xrayVersion"
    private const val METHOD_GET_XRAY_STATE = "getXrayState"
    private const val ENV_XRAY_ASSET_DIR = "xray.location.asset"
    private const val ENV_XRAY_ASSET_DIR_ALT = "XRAY_LOCATION_ASSET"
    const val PING_BATCH_MAX_SIZE = 5
    const val PING_BATCH_ERROR_DELAY_MS = 10_000L
    private val stderrFilterInstalled = AtomicBoolean(false)
    private val portLock = Any()
    private val inUsePorts = mutableSetOf<Int>()

    fun isNativeAvailable(): Boolean = runCatching {
        LibXray.touch()
        true
    }.getOrDefault(false)

    fun initContext(context: Context) {
        AppLogStore.init(context)
        val initialized = runCatching {
            Seq.setContext(context.applicationContext)
        }.isSuccess
        if (initialized) {
            installStderrFilterOnce()
        }
    }

    internal fun shouldSuppressNativeStderrLine(line: String): Boolean {
        val trimmed = line.trimStart()
        return trimmed.startsWith("s_gl") || trimmed.contains("s_glBindAttribLocation")
    }

    private fun installStderrFilterOnce() {
        if (!stderrFilterInstalled.compareAndSet(false, true)) return
        // Trigger libgojni initialization before redirecting STDERR_FILENO so
        // gomobile's GoLog redirect does not overwrite our filter pipe.
        runCatching { LibXray.touch() }
        runCatching {
            val pipeFds = Os.pipe()
            val readFd = pipeFds[0]
            val writeFd = pipeFds[1]
            try {
                Os.dup2(writeFd, OsConstants.STDERR_FILENO)
            } finally {
                runCatching { Os.close(writeFd) }
            }
            Thread(
                {
                    runCatching {
                        BufferedReader(
                            InputStreamReader(FileInputStream(readFd), StandardCharsets.UTF_8)
                        ).use { reader ->
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (!shouldSuppressNativeStderrLine(line)) {
                                    runCatching { Log.e(TAG_GO_LOG, line) }
                                    AppLogStore.appendXrayCoreLine(line)
                                }
                            }
                        }
                    }
                    runCatching { Os.close(readFd) }
                },
                "xray-stderr-filter"
            ).apply {
                isDaemon = true
                start()
            }
        }.onFailure {
            stderrFilterInstalled.set(false)
        }
    }

    fun getVersion(): String = runCatching {
        val res = invokeMethod(METHOD_XRAY_VERSION)
        if (res.success && res.data.isNotBlank()) {
            val version = JSONObject(res.data).optString("version", "").trim()
            if (version.isNotBlank()) version else "Xray-core"
        } else {
            "Xray-core"
        }
    }.getOrDefault("Xray-core")

    fun registerSocketProtector(protectSocket: (Int) -> Boolean) {
        runCatching {
            LibXray.registerDialerController(object : DialerController {
                override fun protectFd(fd: Long): Boolean {
                    return protectSocket(fd.toInt())
                }
            })
        }
        installStderrFilterOnce()
    }

    fun clearSocketProtector() {
        runCatching {
            LibXray.registerDialerController(object : DialerController {
                override fun protectFd(fd: Long): Boolean = true
            })
            installStderrFilterOnce()
        }
    }

    fun allocateFreePort(defaultPort: Int = 10808): Int {
        return allocateFreePorts(1).firstOrNull() ?: defaultPort
    }

    /**
     * Thread-safe port allocator backed by an in-use reservation set.
     * Callers MUST invoke [releasePorts] only after the Xray engine stops.
     */
    fun allocateFreePorts(count: Int): List<Int> {
        if (count <= 0) return emptyList()
        synchronized(portLock) {
            val allocated = linkedSetOf<Int>()
            runCatching {
                val payload = JSONObject().put("count", count)
                val decoded = invokeMethod(METHOD_GET_FREE_PORTS, payload)
                if (decoded.success && decoded.data.isNotBlank()) {
                    val obj = JSONObject(decoded.data)
                    val ports = obj.optJSONArray("ports")
                    if (ports != null) {
                        for (i in 0 until ports.length()) {
                            val p = ports.optInt(i, -1)
                            if (p in 1..65535 && p !in inUsePorts) {
                                allocated.add(p)
                            }
                        }
                    }
                }
            }
            var attempts = 0
            val maxAttempts = count * 8 + 16
            while (allocated.size < count && attempts < maxAttempts) {
                attempts++
                val fallbackPort = runCatching {
                    java.net.ServerSocket(0).use { it.localPort }
                }.getOrNull() ?: continue
                if (fallbackPort in 1..65535 && fallbackPort !in inUsePorts) {
                    allocated.add(fallbackPort)
                }
            }
            inUsePorts.addAll(allocated)
            return allocated.toList()
        }
    }

    fun releasePorts(ports: Collection<Int>) {
        if (ports.isEmpty()) return
        synchronized(portLock) {
            inUsePorts.removeAll(ports.toSet())
        }
    }

    internal fun reservedPortCount(): Int = synchronized(portLock) { inUsePorts.size }

    internal fun injectAssetDirIntoConfigJson(configJson: String, datDir: String): String {
        if (datDir.isBlank()) return configJson
        return runCatching {
            val root = JSONObject(configJson)
            val env = root.optJSONObject("env") ?: JSONObject().also { root.put("env", it) }
            env.put(ENV_XRAY_ASSET_DIR, datDir)
            root.toString(2)
        }.getOrDefault(configJson)
    }

    fun startXrayFromJson(datDir: String, configJson: String): LibXrayCallResult {
        val resolvedJson = injectAssetDirIntoConfigJson(configJson, datDir)
        logRawConfig(resolvedJson)
        return runCatching {
            if (datDir.isNotBlank()) {
                runCatching { Os.setenv(ENV_XRAY_ASSET_DIR, datDir, true) }
                runCatching { Os.setenv(ENV_XRAY_ASSET_DIR_ALT, datDir, true) }
            }
            val payload = JSONObject().put("xrayJson", resolvedJson)
            val result = invokeMethod(METHOD_RUN_XRAY, payload)
            if (!result.success) {
                runCatching { Log.e(TAG_XRAY_CONFIG, "Xray start failed: ${result.error}") }
                AppLogStore.error(TAG_XRAY_CONFIG, "Xray start failed: ${result.error}")
            }
            result
        }.getOrElse { e ->
            runCatching { Log.e(TAG_XRAY_CONFIG, "Xray start exception: ${e.message}", e) }
            AppLogStore.error(TAG_XRAY_CONFIG, "Xray start exception: ${e.message ?: "unknown"}")
            LibXrayCallResult(success = false, error = e.message ?: "Failed to start Xray core")
        }
    }

    private fun logRawConfig(configJson: String) {
        runCatching {
            val maxChunk = 3500
            if (configJson.length <= maxChunk) {
                Log.d(TAG_XRAY_CONFIG, "Raw Xray JSON:\n$configJson")
            } else {
                Log.d(TAG_XRAY_CONFIG, "Raw Xray JSON (${configJson.length} chars):")
                var offset = 0
                var part = 1
                while (offset < configJson.length) {
                    val end = (offset + maxChunk).coerceAtMost(configJson.length)
                    Log.d(TAG_XRAY_CONFIG, "[part $part]\n${configJson.substring(offset, end)}")
                    offset = end
                    part++
                }
            }
        }
    }

    fun stopXray(): LibXrayCallResult {
        return runCatching {
            invokeMethod(METHOD_STOP_XRAY)
        }.getOrElse { e ->
            LibXrayCallResult(success = false, error = e.message ?: "Failed to stop Xray core")
        }
    }

    /**
     * Stops Xray-core and waits briefly for the runtime state to report stopped
     * before callers recycle local SOCKS ports.
     */
    fun stopXrayAndWait(timeoutMs: Long = 1500L) {
        stopXray()
        val deadlineNs = System.nanoTime() + timeoutMs * 1_000_000L
        while (isRunning() && System.nanoTime() < deadlineNs) {
            runCatching { Thread.sleep(25L) }
        }
    }

    fun isRunning(): Boolean = runCatching {
        val result = invokeMethod(METHOD_GET_XRAY_STATE)
        result.success && result.data.isNotBlank() && JSONObject(result.data).optBoolean("running", false)
    }.getOrDefault(false)

    internal fun buildPingBatchPayloadJson(
        outboundConfigsJson: List<String>,
        timeoutSec: Int,
        url: String,
        outboundTag: String = "proxy"
    ): JSONObject {
        val configsArray = org.json.JSONArray()
        outboundConfigsJson.forEach { xrayJson ->
            configsArray.put(JSONObject().apply {
                put("xrayJson", xrayJson)
                if (outboundTag.isNotBlank()) {
                    put("outboundTag", outboundTag)
                }
            })
        }
        return JSONObject().apply {
            put("configs", configsArray)
            put("timeout", timeoutSec.coerceAtLeast(1))
            put("url", url)
        }
    }

    internal fun decodePingBatchResults(rawData: String): List<PingBatchItemResult> {
        if (rawData.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(rawData.trim())
            val results = root.optJSONArray("results") ?: return emptyList()
            buildList(results.length()) {
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i)
                    if (item == null) {
                        add(PingBatchItemResult(success = false, delayMs = PING_BATCH_ERROR_DELAY_MS, error = "empty result"))
                        continue
                    }
                    val ok = item.optBoolean("success", false)
                    val delay = item.optLong("delay", PING_BATCH_ERROR_DELAY_MS)
                    val err = item.optString("error", "").trim()
                    val isValidSuccess = ok && delay in 0L until PING_BATCH_ERROR_DELAY_MS && err.isEmpty()
                    add(
                        PingBatchItemResult(
                            success = isValidSuccess,
                            delayMs = if (isValidSuccess) delay.coerceAtLeast(1L) else delay,
                            error = err
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun pingBatch(
        datDir: String,
        outboundConfigsJson: List<String>,
        timeoutSec: Int,
        url: String,
        outboundTag: String = "proxy"
    ): Pair<LibXrayCallResult, List<PingBatchItemResult>> {
        if (outboundConfigsJson.isEmpty()) {
            return LibXrayCallResult(success = true) to emptyList()
        }
        val safeConfigs = outboundConfigsJson.take(PING_BATCH_MAX_SIZE)
        return runCatching {
            if (datDir.isNotBlank()) {
                runCatching { Os.setenv(ENV_XRAY_ASSET_DIR, datDir, true) }
                runCatching { Os.setenv(ENV_XRAY_ASSET_DIR_ALT, datDir, true) }
            }
            val payload = buildPingBatchPayloadJson(
                outboundConfigsJson = safeConfigs,
                timeoutSec = timeoutSec,
                url = url,
                outboundTag = outboundTag
            )
            val result = invokeMethod(METHOD_PING_BATCH, payload)
            val decoded = if (result.success) decodePingBatchResults(result.data) else emptyList()
            result to decoded
        }.getOrElse { e ->
            LibXrayCallResult(success = false, error = e.message ?: "pingBatch exception") to emptyList()
        }
    }

    internal fun buildInvokeRequestJson(method: String, payload: JSONObject? = null, apiVersion: Int = 3): String {
        return JSONObject().apply {
            put("apiVersion", apiVersion)
            put("method", method)
            if (payload != null) {
                put("payload", payload)
            }
        }.toString()
    }

    private fun invokeMethod(method: String, payload: JSONObject? = null): LibXrayCallResult {
        val requestJson = buildInvokeRequestJson(
            method = method,
            payload = payload,
            apiVersion = LibXray.LibXrayAPIVersion.toInt()
        )
        val responseJson = LibXray.invoke(requestJson)
        installStderrFilterOnce()
        return decodeCallResponse(responseJson)
    }

    internal fun decodeCallResponse(rawJson: String?): LibXrayCallResult {
        if (rawJson.isNullOrBlank()) {
            return LibXrayCallResult(success = false, error = "Empty response from LibXray")
        }
        return runCatching {
            val obj = JSONObject(rawJson.trim())
            val success = obj.optBoolean("success", false)
            val rawData = obj.opt("data")?.takeIf { it != JSONObject.NULL }?.toString().orEmpty()
            val error = obj.optString("error", "")
            LibXrayCallResult(success = success, data = rawData, error = error)
        }.getOrElse { e ->
            LibXrayCallResult(success = false, error = e.message ?: "Invalid response from LibXray")
        }
    }
}