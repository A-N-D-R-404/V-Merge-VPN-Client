package com.example.xray

import android.content.Context
import android.os.Build
import com.example.data.AppLogStore
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class SingBoxCallResult(
    val success: Boolean,
    val error: String = ""
)

/**
 * Process-isolated bridge for the bundled official sing-box Android PIE executable (`libsingbox.so`).
 * Running sing-box as a child process avoids `libgojni.so` / `go.Seq` collisions with `libXray.aar`,
 * while sharing the app UID so VpnService's per-app exclusion automatically prevents routing loops.
 */
object SingBoxBridge {

    private const val LIB_NAME = "libsingbox.so"
    private const val CONFIG_DIR_NAME = "singbox"
    private const val CONFIG_FILE_NAME = "config.json"
    private const val STARTUP_VERIFY_WAIT_MS = 250L
    private const val STOP_WAIT_MS = 1500L
    private const val MAX_CAPTURED_ERRORS = 8

    private val processLock = Any()
    private val activeProcess = AtomicReference<Process?>(null)
    @Volatile
    private var cachedVersion: String? = null

    fun resolveBinaryFile(context: Context): File? {
        val nativeDir = context.applicationInfo?.nativeLibraryDir ?: return null
        val file = File(nativeDir, LIB_NAME)
        return file.takeIf { it.isFile }
    }

    fun isAvailable(context: Context): Boolean {
        val binary = resolveBinaryFile(context) ?: return false
        return binary.canExecute() || runCatching { binary.setExecutable(true, false) }.getOrDefault(false)
    }

    fun getVersion(context: Context): String? {
        cachedVersion?.let { return it }
        val binary = resolveBinaryFile(context) ?: return null
        if (!isAvailable(context)) return null
        val resolved = runCatching {
            val proc = ProcessBuilder(binary.absolutePath, "version")
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            proc.waitForTimeout(3_000L)
            if (proc.isProcessAlive()) proc.destroyProcessForcibly()
            output.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("sing-box version", ignoreCase = true) }
                ?.substringAfter("version", "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
        }.getOrNull()
        if (!resolved.isNullOrBlank()) {
            cachedVersion = resolved
        }
        return resolved
    }

    fun isRunning(): Boolean {
        val proc = activeProcess.get() ?: return false
        return proc.isProcessAlive()
    }

    fun startFromJson(context: Context, configJson: String): SingBoxCallResult {
        val binary = resolveBinaryFile(context)
        if (binary == null || !isAvailable(context)) {
            return SingBoxCallResult(success = false, error = "sing-box binary is unavailable on this device")
        }

        stopAndWait()

        val configDir = File(context.filesDir, CONFIG_DIR_NAME).apply { mkdirs() }
        val configFile = File(configDir, CONFIG_FILE_NAME)
        runCatching {
            configFile.writeText(configJson, Charsets.UTF_8)
        }.onFailure { err ->
            return SingBoxCallResult(success = false, error = err.message ?: "Failed to write sing-box config")
        }

        val recentErrors = ArrayDeque<String>(MAX_CAPTURED_ERRORS)
        val proc = runCatching {
            ProcessBuilder(binary.absolutePath, "run", "-c", configFile.absolutePath)
                .directory(configDir)
                .redirectErrorStream(true)
                .start()
        }.getOrElse { err ->
            return SingBoxCallResult(success = false, error = err.message ?: "Failed to launch sing-box")
        }

        synchronized(processLock) {
            activeProcess.set(proc)
        }

        Thread(
            {
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream, StandardCharsets.UTF_8)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            val trimmed = line.trim()
                            if (trimmed.isEmpty()) continue
                            synchronized(recentErrors) {
                                if (recentErrors.size >= MAX_CAPTURED_ERRORS) recentErrors.removeFirst()
                                recentErrors.addLast(trimmed)
                            }
                            if (trimmed.contains("ERROR", ignoreCase = true) ||
                                trimmed.contains("FATAL", ignoreCase = true)
                            ) {
                                AppLogStore.error("SING-BOX", trimmed)
                            } else if (trimmed.contains("WARN", ignoreCase = true)) {
                                AppLogStore.warn("SING-BOX", trimmed)
                            } else {
                                AppLogStore.info("SING-BOX", trimmed)
                            }
                        }
                    }
                }
            },
            "singbox-log-reader"
        ).apply {
            isDaemon = true
            start()
        }

        val exitedEarly = proc.waitForTimeout(STARTUP_VERIFY_WAIT_MS)

        if (exitedEarly) {
            synchronized(processLock) {
                if (activeProcess.get() === proc) activeProcess.set(null)
            }
            val exitCode = runCatching { proc.exitValue() }.getOrDefault(-1)
            val errSummary = synchronized(recentErrors) {
                recentErrors.lastOrNull()?.take(220)
            } ?: "sing-box exited (code $exitCode)"
            return SingBoxCallResult(success = false, error = errSummary)
        }

        return SingBoxCallResult(success = true)
    }

    fun stopAndWait(timeoutMs: Long = STOP_WAIT_MS) {
        val proc = synchronized(processLock) { activeProcess.getAndSet(null) } ?: return
        runCatching {
            proc.destroy()
            val finished = proc.waitForTimeout(timeoutMs)
            if (!finished && proc.isProcessAlive()) {
                proc.destroyProcessForcibly()
                proc.waitForTimeout(500L)
            }
        }
    }

    private fun Process.isProcessAlive(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { isAlive }.getOrDefault(false)
        } else {
            try {
                exitValue()
                false
            } catch (_: IllegalThreadStateException) {
                true
            }
        }
    }

    private fun Process.waitForTimeout(timeoutMs: Long): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { waitFor(timeoutMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        } else {
            val deadlineNs = System.nanoTime() + timeoutMs.coerceAtLeast(0L) * 1_000_000L
            while (System.nanoTime() < deadlineNs) {
                if (!isProcessAlive()) return true
                runCatching { Thread.sleep(25L) }.onFailure { return !isProcessAlive() }
            }
            !isProcessAlive()
        }
    }

    private fun Process.destroyProcessForcibly() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { destroyForcibly() }
        } else {
            runCatching { destroy() }
        }
    }
}
