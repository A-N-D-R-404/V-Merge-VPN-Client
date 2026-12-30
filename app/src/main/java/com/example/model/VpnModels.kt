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
    val reason: String,
    val reasonEn: String = reason
) {
    fun localizedReason(language: AppLanguage): String =
        if (language == AppLanguage.RUSSIAN) reason else reasonEn
}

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

enum class VpnCoreMode(val storageKey: String) {
    AUTO("auto"),
    XRAY("xray"),
    SING_BOX("sing_box");

    companion object {
        fun fromStorageKey(raw: String?): VpnCoreMode =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

enum class VpnCoreEngine(val displayName: String) {
    XRAY("Xray-core"),
    SING_BOX("sing-box")
}

enum class AppThemeMode {
    SYSTEM,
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
    AUTO_HOURLY(60L * 60L * 1000L)
}

data class SubscriptionUpdatePreferences(
    val frequency: AutoUpdateFrequency = AutoUpdateFrequency.MANUAL,
    val wifiOnly: Boolean = false,
    val autoTestAfterUpdate: Boolean = false
)

data class GeoSource(
    val repo: String,
    val isBuiltIn: Boolean = false,
    val customUrl: String? = null
) {
    val id: String
        get() = customUrl?.trim()?.takeIf { it.isNotEmpty() } ?: repo.trim().lowercase(Locale.ROOT)

    val displayName: String
        get() = repo.ifBlank { customUrl.orEmpty() }
}

data class GeoReleaseInfo(
    val tag: String,
    val publishedAtRaw: String,
    val publishedAtDisplay: String,
    val geoipUrl: String,
    val geositeUrl: String
)

enum class GeoPack(
    val repo: String,
    val shortLabel: String
) {
    GLOBAL(repo = "Loyalsoldier/v2ray-rules-dat", shortLabel = "Ads / CN"),
    RU(repo = "runetfreedom/russia-v2ray-rules-dat", shortLabel = "RU"),
    IR(repo = "Chocolate4U/Iran-v2ray-rules", shortLabel = "IR")
}

enum class GeoRoutingRule {
    BLOCK_ADS,
    BLOCK_ADS_RU,
    BYPASS_RU,
    BYPASS_IR,
    BYPASS_CN
}

data class GeoRoutingRules(
    val blockAds: Boolean = false,
    val blockAdsRu: Boolean = false,
    val bypassRu: Boolean = false,
    val bypassIr: Boolean = false,
    val bypassCn: Boolean = false
) {
    val hasAnyEnabled: Boolean
        get() = blockAds || blockAdsRu || bypassRu || bypassIr || bypassCn

    val enabledCount: Int
        get() = listOf(blockAds, blockAdsRu, bypassRu, bypassIr, bypassCn).count { it }

    fun requiredPacks(): Set<GeoPack> = buildSet {
        if (blockAds || bypassCn) add(GeoPack.GLOBAL)
        if (bypassRu || blockAdsRu) add(GeoPack.RU)
        if (bypassIr) add(GeoPack.IR)
    }

    fun requiredFileNames(): Set<String> = buildSet {
        if (blockAds || bypassCn) add(FILE_GEOSITE_GLOBAL)
        if (bypassCn) add(FILE_GEOIP_CN)
        if (bypassRu || blockAdsRu) {
            add(FILE_GEOSITE_RU)
        }
        if (bypassRu) {
            add(FILE_GEOIP_RU)
        }
        if (bypassIr) {
            add(FILE_GEOSITE_IR)
            add(FILE_GEOIP_IR)
        }
    }

    fun withRule(rule: GeoRoutingRule, enabled: Boolean): GeoRoutingRules = when (rule) {
        GeoRoutingRule.BLOCK_ADS -> copy(blockAds = enabled)
        GeoRoutingRule.BLOCK_ADS_RU -> copy(blockAdsRu = enabled)
        GeoRoutingRule.BYPASS_RU -> copy(bypassRu = enabled)
        GeoRoutingRule.BYPASS_IR -> copy(bypassIr = enabled)
        GeoRoutingRule.BYPASS_CN -> copy(bypassCn = enabled)
    }

    companion object {
        const val FILE_GEOSITE_GLOBAL = "geosite_global.dat"
        const val FILE_GEOIP_CN = "geoip_cn.dat"
        const val FILE_GEOSITE_RU = "geosite_ru.dat"
        const val FILE_GEOIP_RU = "geoip_ru.dat"
        const val FILE_GEOSITE_IR = "geosite_ir.dat"
        const val FILE_GEOIP_IR = "geoip_ir.dat"
    }
}

data class GeoInstalledTags(
    val globalSiteTags: Set<String> = emptySet(),
    val cnIpTags: Set<String> = emptySet(),
    val ruSiteTags: Set<String> = emptySet(),
    val ruIpTags: Set<String> = emptySet(),
    val irSiteTags: Set<String> = emptySet(),
    val irIpTags: Set<String> = emptySet(),
    val ruAdsDomains: Set<String> = emptySet()
)

enum class AutoBestServerMetric(val storageKey: String) {
    PING_AND_SPEED("ping_and_speed"),
    SPEED("speed"),
    PING("ping");

    companion object {
        fun fromStorageKey(raw: String?): AutoBestServerMetric =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: PING_AND_SPEED
    }
}

sealed interface LatencyResult {
    data object Idle : LatencyResult
    data object Testing : LatencyResult
    data class Success(
        val latencyMs: Long,
        val speedMbps: Double? = null
    ) : LatencyResult
    data object Timeout : LatencyResult
}

object LatencyQualityScorer {
    private val RUSSIAN_LOCALE = Locale("ru")
    private val ENGLISH_LOCALE = Locale.US

    /**
     * Returns a normalized higher-is-better quality score in `[0.0, 100.0]`.
     */
    fun score(
        result: LatencyResult.Success,
        metric: AutoBestServerMetric = AutoBestServerMetric.PING_AND_SPEED
    ): Double {
        val ping = result.latencyMs.coerceAtLeast(1L).toDouble()
        // 50ms -> ~94, 200ms -> ~79, 500ms -> ~58, 1000ms -> ~36, 2000ms -> ~15
        val pingScore = (100.0 * kotlin.math.exp(-ping / 900.0)).coerceIn(0.0, 100.0)
        val speed = result.speedMbps?.takeIf { it.isFinite() && it > 0.0 }
        // Saturating speed curve: 2 Mbps -> ~22, 10 Mbps -> ~60, 25 Mbps -> ~82, 50+ Mbps -> ~95+
        val speedScore = speed?.let {
            (100.0 * (1.0 - kotlin.math.exp(-it / 12.0))).coerceIn(0.0, 100.0)
        }
        return when (metric) {
            AutoBestServerMetric.PING -> pingScore
            AutoBestServerMetric.SPEED -> speedScore ?: (pingScore * 0.45)
            AutoBestServerMetric.PING_AND_SPEED -> {
                if (speedScore != null) {
                    speedScore * 0.6 + pingScore * 0.4
                } else {
                    pingScore * 0.72
                }
            }
        }
    }

    fun comparator(metric: AutoBestServerMetric = AutoBestServerMetric.PING_AND_SPEED): Comparator<LatencyResult.Success> =
        Comparator { a, b ->
            val scoreCmp = score(b, metric).compareTo(score(a, metric))
            if (scoreCmp != 0) scoreCmp else a.latencyMs.compareTo(b.latencyMs)
        }

    fun isSignificantlyBetter(
        candidate: LatencyResult.Success,
        current: LatencyResult.Success?,
        metric: AutoBestServerMetric = AutoBestServerMetric.PING_AND_SPEED
    ): Boolean {
        if (current == null) return true
        val candScore = score(candidate, metric)
        val curScore = score(current, metric)
        return when (metric) {
            AutoBestServerMetric.PING -> {
                candidate.latencyMs + 80L <= current.latencyMs ||
                    (current.latencyMs > 0L && candidate.latencyMs <= current.latencyMs * 0.72)
            }
            AutoBestServerMetric.SPEED -> {
                val candSpeed = candidate.speedMbps ?: return false
                val curSpeed = current.speedMbps ?: return candSpeed >= 2.0
                candSpeed >= curSpeed + 2.0 && candSpeed >= curSpeed * 1.25
            }
            AutoBestServerMetric.PING_AND_SPEED -> {
                (candScore - curScore) >= 12.0
            }
        }
    }

    fun formatSpeedMbps(speedMbps: Double, language: AppLanguage = AppLanguage.RUSSIAN): String {
        val safe = speedMbps.coerceAtLeast(0.0)
        val locale = if (language == AppLanguage.RUSSIAN) RUSSIAN_LOCALE else ENGLISH_LOCALE
        val formatted = if (safe >= 100.0) {
            String.format(locale, "%.0f", safe)
        } else {
            String.format(locale, "%.1f", safe)
        }
        val unit = if (language == AppLanguage.RUSSIAN) "Мбит/с" else "Mbps"
        return "$formatted $unit"
    }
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

enum class RuRestrictionStatus {
    IDLE,
    CHECKING,
    UNRESTRICTED,
    RESTRICTED,
    PARTIAL,
    OFFLINE
}

enum class SiteProbeCategory {
    RUSSIAN,
    FOREIGN
}

data class SiteProbeResult(
    val label: String,
    val url: String,
    val category: SiteProbeCategory,
    val reachable: Boolean,
    val latencyMs: Long? = null,
    val httpCode: Int? = null
)

data class RuRestrictionState(
    val enabled: Boolean = false,
    val isChecking: Boolean = false,
    val status: RuRestrictionStatus = RuRestrictionStatus.IDLE,
    val sites: List<SiteProbeResult> = emptyList(),
    val lastCheckedMs: Long = 0L
)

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