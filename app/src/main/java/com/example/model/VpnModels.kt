package com.example.model

import java.util.Locale

enum class VpnProtocol(val displayName: String) {
    VLESS("VLESS"),
    VMESS("VMess"),
    TROJAN("Trojan"),
    HYSTERIA2("Hysteria2"),
    SHADOWSOCKS("SS"),
    WIREGUARD("WireGuard"),
    SOCKS("SOCKS5"),
    HTTP("HTTP")
}

data class ServerConfig(
    val id: String,
    val name: String,
    val protocol: VpnProtocol,
    val host: String,
    val port: Int,
    val rawUri: String,
    val credential: String,
    val network: String = "tcp",
    val security: String = "none",
    val sni: String = "",
    val alpn: List<String> = emptyList(),
    val fingerprint: String = "",
    val encryption: String = "none",
    val flow: String = "",
    // Reality parameters
    val realityPublicKey: String = "",
    val realityShortId: String = "",
    val realitySpiderX: String = "",
    // Transport parameters (xhttp, ws, grpc, httpupgrade)
    val path: String = "",
    val hostHeader: String = "",
    val xhttpMode: String = "",
    val xhttpExtra: String = "",
    val grpcServiceName: String = "",
    val grpcMultiMode: Boolean = false,
    // VMess / Shadowsocks specific
    val alterId: Int = 0,
    val cipher: String = "auto",
    val headerType: String = "none",
    // Hysteria2 specific
    val obfsType: String = "",
    val obfsPassword: String = "",
    val portHopping: String = "",
    val upMbps: Int = 0,
    val downMbps: Int = 0,
    val pinSha256: String = "",
    // WireGuard / SOCKS / HTTP specific
    val wgPublicKey: String = "",
    val wgPreSharedKey: String = "",
    val wgLocalAddresses: List<String> = emptyList(),
    val wgReserved: List<Int> = emptyList(),
    val wgMtu: Int = 1420,
    val username: String = ""
) {
    val tags: List<String>
        get() = buildList {
            if (security.equals("reality", ignoreCase = true)) {
                add("REALITY")
            } else if (security.equals("tls", ignoreCase = true)) {
                add("TLS")
            }
            val normalizedNet = network.lowercase(Locale.ROOT)
            if (normalizedNet.isNotBlank() &&
                normalizedNet != "tcp" &&
                normalizedNet != "hysteria" &&
                normalizedNet != "wireguard"
            ) {
                add(normalizedNet.uppercase(Locale.ROOT))
            }
            if (flow.isNotBlank()) {
                add("VISION")
            }
            if (obfsType.isNotBlank()) {
                add("OBFS")
            }
            if (protocol == VpnProtocol.SHADOWSOCKS && cipher.startsWith("2022-")) {
                add("SS2022")
            }
        }
}

data class ParseError(
    val lineNumber: Int,
    val rawPreview: String,
    val reason: String
)

data class SubscriptionParseResult(
    val servers: List<ServerConfig>,
    val errors: List<ParseError>,
    val ignoredCommentCount: Int,
    val repoUpdatedAtText: String? = null,
    val headerComments: List<String> = emptyList()
)

enum class VpnAppRoutingMode {
    ALL_APPS,
    SELECTED_APPS
}

enum class AppThemeMode {
    LIGHT,
    DARK;

    companion object {
        fun systemDefault(isDarkSystem: Boolean): AppThemeMode {
            return if (isDarkSystem) DARK else LIGHT
        }
    }
}

enum class ConnectivityIssue {
    NONE,
    AIRPLANE_MODE,
    NO_INTERNET
}

enum class AppLanguage(val code: String) {
    RUSSIAN("ru"),
    ENGLISH("en");

    companion object {
        fun systemDefault(locale: Locale = Locale.getDefault()): AppLanguage {
            return if (locale.language.equals("ru", ignoreCase = true)) {
                RUSSIAN
            } else {
                ENGLISH
            }
        }
    }
}

enum class AutoUpdateFrequency(val intervalMs: Long) {
    MANUAL(0L),
    ON_APP_START(0L),
    EVERY_6_HOURS(6L * 60L * 60L * 1000L),
    EVERY_12_HOURS(12L * 60L * 60L * 1000L),
    EVERY_24_HOURS(24L * 60L * 60L * 1000L)
}

data class SubscriptionUpdatePreferences(
    val frequency: AutoUpdateFrequency = AutoUpdateFrequency.MANUAL,
    val wifiOnly: Boolean = false,
    val autoTestAfterUpdate: Boolean = false
)

sealed interface LatencyResult {
    data object Idle : LatencyResult
    data object Testing : LatencyResult
    data class Success(val latencyMs: Long) : LatencyResult
    data object Timeout : LatencyResult
}

data class VpnTrafficSnapshot(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L
)

sealed interface VpnConnectionState {
    data object Disconnected : VpnConnectionState
    data class Connecting(
        val server: ServerConfig
    ) : VpnConnectionState
    data class Connected(
        val server: ServerConfig,
        val connectedSinceMs: Long,
        val rxBytes: Long = 0L,
        val txBytes: Long = 0L,
        val rxSpeedBps: Long = 0L,
        val txSpeedBps: Long = 0L
    ) : VpnConnectionState
    data class KillSwitchActive(
        val server: ServerConfig? = null,
        val reason: String = ""
    ) : VpnConnectionState
    data class Error(val message: String, val server: ServerConfig? = null) : VpnConnectionState
}

object TrafficFormatter {
    private val RUSSIAN_LOCALE = Locale("ru")
    private val ENGLISH_LOCALE = Locale.US

    private fun localeFor(language: AppLanguage): Locale =
        if (language == AppLanguage.RUSSIAN) RUSSIAN_LOCALE else ENGLISH_LOCALE

    fun formatByteCount(bytes: Long, language: AppLanguage = AppLanguage.RUSSIAN): String {
        val safe = bytes.coerceAtLeast(0L)
        val locale = localeFor(language)
        val units = if (language == AppLanguage.RUSSIAN) {
            arrayOf("Б", "КБ", "МБ", "ГБ")
        } else {
            arrayOf("B", "KB", "MB", "GB")
        }
        if (safe < 1024L) return "$safe ${units[0]}"
        val kb = safe / 1024.0
        if (kb < 1024.0) return String.format(locale, "%.1f %s", kb, units[1])
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(locale, "%.2f %s", mb, units[2])
        val gb = mb / 1024.0
        return String.format(locale, "%.2f %s", gb, units[3])
    }

    fun formatSpeed(bytesPerSec: Long, language: AppLanguage = AppLanguage.RUSSIAN): String {
        val safe = bytesPerSec.coerceAtLeast(0L)
        val locale = localeFor(language)
        val units = if (language == AppLanguage.RUSSIAN) {
            arrayOf("Б/с", "КБ/с", "МБ/с", "ГБ/с")
        } else {
            arrayOf("B/s", "KB/s", "MB/s", "GB/s")
        }
        if (safe < 1024L) return "$safe ${units[0]}"
        val kb = safe / 1024.0
        if (kb < 1024.0) return String.format(locale, "%.1f %s", kb, units[1])
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(locale, "%.2f %s", mb, units[2])
        val gb = mb / 1024.0
        return String.format(locale, "%.2f %s", gb, units[3])
    }
}