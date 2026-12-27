package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Thread-safe bounded ring-buffer log store persisted to filesDir/app_vmerge.log.
 * Captures app actions, errors, VPN lifecycle events, and Xray access/traffic destinations.
 */
object AppLogStore {
    private const val LOG_FILE_NAME = "app_vmerge.log"
    private const val MAX_LINES = 600
    private val lock = Any()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "vmerge-log-writer").apply { isDaemon = true }
    }
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val buffer = ArrayDeque<String>(MAX_LINES)
    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    @Volatile
    private var logFile: File? = null

    @Volatile
    private var initialized: Boolean = false

    @Volatile
    private var xrayAccessLogFile: File? = null

    fun init(context: Context) {
        if (initialized) return
        val appCtx = context.applicationContext
        val file = File(appCtx.filesDir, LOG_FILE_NAME)
        val accessFile = File(appCtx.cacheDir, "xray_access.log")
        synchronized(lock) {
            if (initialized) return
            logFile = file
            xrayAccessLogFile = accessFile
            initialized = true
            val existing = runCatching {
                if (file.exists()) {
                    file.readLines(Charsets.UTF_8)
                        .filter { it.isNotBlank() }
                        .takeLast(MAX_LINES)
                } else {
                    emptyList()
                }
            }.getOrDefault(emptyList())
            buffer.clear()
            existing.forEach { buffer.addLast(it) }
            _logs.value = buffer.toList()
        }
    }

    fun getXrayAccessLogFile(context: Context): File {
        init(context)
        return xrayAccessLogFile ?: File(context.applicationContext.cacheDir, "xray_access.log").also {
            xrayAccessLogFile = it
        }
    }

    fun info(tag: String, message: String) {
        append(level = "INFO", tag = tag, message = message)
    }

    fun warn(tag: String, message: String) {
        append(level = "WARN", tag = tag, message = message)
    }

    fun error(tag: String, message: String) {
        append(level = "ERROR", tag = tag, message = message)
    }

    fun traffic(message: String) {
        val cleaned = message.trim()
        if (cleaned.isEmpty()) return
        append(level = "VPN", tag = "ACCESS", message = cleaned)
    }

    fun appendXrayCoreLine(rawLine: String) {
        val cleaned = rawLine.trim()
        if (cleaned.isEmpty()) return
        val lower = cleaned.lowercase(Locale.ROOT)
        val level = when {
            "error" in lower || "failed" in lower || "panic" in lower -> "ERROR"
            "warning" in lower || "warn" in lower -> "WARN"
            else -> "INFO"
        }
        append(level = level, tag = "XRAY", message = cleaned)
    }

    private val GITHUB_URL_REGEX = Regex(
        pattern = """https?://(?:[a-zA-Z0-9-]+\.)*github(?:usercontent)?\.com(?:/[^\s"'<>)\],;]*)?""",
        option = RegexOption.IGNORE_CASE
    )
    private val GITHUB_HOST_REGEX = Regex(
        pattern = """(?:[a-zA-Z0-9-]+\.)*github(?:usercontent)?\.com""",
        option = RegexOption.IGNORE_CASE
    )
    private val KNOWN_REPO_REGEX = Regex(
        pattern = """(?:A-N-D-R-404/V-Merge(?:\.github\.io)?|Loyalsoldier/v2ray-rules-dat|runetfreedom/russia-v2ray-rules-dat|Chocolate4U/Iran-v2ray-rules|easylist/ruadlist|xenolix/xeno-ads)""",
        option = RegexOption.IGNORE_CASE
    )
    private val XENO_ADS_REGEX = Regex("""xeno-ads(?:-ruadlist)?\.(?:dat|txt)""", RegexOption.IGNORE_CASE)
    private val RU_ADLIST_REGEX = Regex("""RU\s*AdList""", RegexOption.IGNORE_CASE)
    private val SOURCES_FILE_REGEX = Regex("""sources\.txt""", RegexOption.IGNORE_CASE)

    fun sanitizeExternalSources(
        raw: String,
        sourceReplacement: String = "ссылка на источник",
        rulesReplacement: String = "список правил"
    ): String {
        return raw
            .replace(SubscriptionRepository.SUBSCRIPTION_URL, sourceReplacement)
            .replace(GITHUB_URL_REGEX, sourceReplacement)
            .replace(KNOWN_REPO_REGEX, sourceReplacement)
            .replace(GITHUB_HOST_REGEX, sourceReplacement)
            .replace(XENO_ADS_REGEX, rulesReplacement)
            .replace(RU_ADLIST_REGEX, rulesReplacement)
            .replace(SOURCES_FILE_REGEX, sourceReplacement)
    }

    private fun sanitizeMessage(raw: String): String {
        return sanitizeExternalSources(raw)
            .replace('\r', ' ')
            .replace('\n', ' ')
            .trim()
    }

    private fun append(level: String, tag: String, message: String) {
        val cleaned = sanitizeMessage(message)
        if (cleaned.isEmpty()) return
        val stamp = synchronized(timeFormat) { timeFormat.format(Date()) }
        val formatted = "[$stamp] [$level] [$tag] $cleaned"
        val snapshot: List<String>
        synchronized(lock) {
            if (buffer.size >= MAX_LINES) {
                buffer.removeFirst()
            }
            buffer.addLast(formatted)
            snapshot = buffer.toList()
            _logs.value = snapshot
        }
        persistAsync(snapshot)
    }

    fun asPlainText(): String {
        return _logs.value.joinToString("\n")
    }

    fun clear(context: Context? = null) {
        if (context != null) init(context)
        val targetFile: File?
        val accessFile: File?
        synchronized(lock) {
            buffer.clear()
            _logs.value = emptyList()
            targetFile = logFile
            accessFile = xrayAccessLogFile
        }
        ioExecutor.execute {
            runCatching { targetFile?.writeText("", Charsets.UTF_8) }
            runCatching { accessFile?.writeText("", Charsets.UTF_8) }
        }
    }

    private fun persistAsync(lines: List<String>) {
        val target = logFile ?: return
        ioExecutor.execute {
            runCatching {
                target.writeText(lines.joinToString("\n"), Charsets.UTF_8)
            }
        }
    }
}
