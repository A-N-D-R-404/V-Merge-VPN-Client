package com.example.xray

import com.example.model.ServerConfig
import com.example.model.VpnCoreEngine
import com.example.model.VpnCoreMode
import com.example.model.VpnProtocol
import java.util.Locale

/**
 * Picks the highest-priority VPN core for a given server configuration and user preference.
 *
 * In [VpnCoreMode.AUTO]:
 * - Protocols/transports that require Xray-native features (XHTTP/SplitHTTP, VLESS encryption,
 *   Reality with SpiderX) prioritize [VpnCoreEngine.XRAY].
 * - Protocols where sing-box excels (Hysteria2, WireGuard, Shadowsocks-2022, and standard
 *   VLESS/VMess/Trojan/SOCKS/HTTP when sing-box is available) prioritize [VpnCoreEngine.SING_BOX]
 *   with [VpnCoreEngine.XRAY] as automatic fallback.
 */
object VpnCoreSelector {

    fun isSingBoxSupported(server: ServerConfig): Boolean {
        val network = server.network.trim().lowercase(Locale.ROOT)
        if (network == "xhttp" || network == "splithttp" || network == "kcp" || network == "mkcp" || network == "quic") {
            return false
        }
        val enc = server.encryption.trim().lowercase(Locale.ROOT)
        if (server.protocol == VpnProtocol.VLESS && enc.isNotEmpty() && enc != "none") {
            return false
        }
        if (server.protocol == VpnProtocol.SHADOWSOCKS) {
            val sec = server.security.trim().lowercase(Locale.ROOT)
            val ssNet = network.ifEmpty { "tcp" }
            if ((sec.isNotEmpty() && sec != "none") || ssNet !in setOf("tcp", "raw")) {
                return false
            }
        }
        return when (server.protocol) {
            VpnProtocol.VLESS,
            VpnProtocol.VMESS,
            VpnProtocol.TROJAN,
            VpnProtocol.HYSTERIA2,
            VpnProtocol.SHADOWSOCKS,
            VpnProtocol.WIREGUARD,
            VpnProtocol.SOCKS,
            VpnProtocol.HTTP -> true
        }
    }

    fun selectCandidateEngines(
        mode: VpnCoreMode,
        server: ServerConfig,
        xrayAvailable: Boolean,
        singBoxAvailable: Boolean,
        hasXrayGeoRules: Boolean = false
    ): List<VpnCoreEngine> {
        return when (mode) {
            VpnCoreMode.XRAY -> if (xrayAvailable) listOf(VpnCoreEngine.XRAY) else emptyList()
            VpnCoreMode.SING_BOX -> if (singBoxAvailable) listOf(VpnCoreEngine.SING_BOX) else emptyList()
            VpnCoreMode.AUTO -> {
                val ordered = autoPriorityOrder(server, hasXrayGeoRules)
                ordered.filter { engine ->
                    when (engine) {
                        VpnCoreEngine.XRAY -> xrayAvailable
                        VpnCoreEngine.SING_BOX -> singBoxAvailable
                    }
                }
            }
        }
    }

    fun primaryEngine(
        mode: VpnCoreMode,
        server: ServerConfig,
        xrayAvailable: Boolean = true,
        singBoxAvailable: Boolean = true,
        hasXrayGeoRules: Boolean = false
    ): VpnCoreEngine? = selectCandidateEngines(
        mode = mode,
        server = server,
        xrayAvailable = xrayAvailable,
        singBoxAvailable = singBoxAvailable,
        hasXrayGeoRules = hasXrayGeoRules
    ).firstOrNull()

    internal fun autoPriorityOrder(
        server: ServerConfig,
        hasXrayGeoRules: Boolean = false
    ): List<VpnCoreEngine> {
        if (!isSingBoxSupported(server)) {
            return listOf(VpnCoreEngine.XRAY)
        }
        val network = server.network.trim().lowercase(Locale.ROOT)
        val xrayNativeFeature = (server.protocol == VpnProtocol.VLESS && server.realitySpiderX.isNotBlank()) ||
            network == "xhttp" || network == "splithttp"
        if (xrayNativeFeature) {
            return listOf(VpnCoreEngine.XRAY, VpnCoreEngine.SING_BOX)
        }
        val singBoxPreferredProtocol = server.protocol == VpnProtocol.HYSTERIA2 ||
            server.protocol == VpnProtocol.WIREGUARD ||
            (!hasXrayGeoRules && server.protocol == VpnProtocol.SHADOWSOCKS && server.cipher.trim().startsWith("2022-"))
        return if (singBoxPreferredProtocol) {
            listOf(VpnCoreEngine.SING_BOX, VpnCoreEngine.XRAY)
        } else {
            listOf(VpnCoreEngine.XRAY, VpnCoreEngine.SING_BOX)
        }
    }
}
