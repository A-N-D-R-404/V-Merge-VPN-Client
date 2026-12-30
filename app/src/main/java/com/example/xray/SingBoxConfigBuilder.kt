package com.example.xray

import com.example.model.GeoInstalledTags
import com.example.model.GeoRoutingRules
import com.example.model.ServerConfig
import com.example.model.VpnProtocol
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Generates sing-box 1.12–1.14 compatible JSON configurations.
 *
 * Uses modern typed DNS servers, rule actions (sniff / hijack-dns / reject),
 * top-level WireGuard endpoints, and a local SOCKS5 inbound bridged by hevtunnel.
 */
object SingBoxConfigBuilder {

    const val TAG_SOCKS_IN = "socks-in"
    const val TAG_PROXY = "proxy"
    const val TAG_DIRECT = "direct"
    const val TAG_DNS_REMOTE = "dns-remote"
    const val TAG_DNS_LOCAL = "dns-local"

    fun buildConfigJson(
        server: ServerConfig,
        socksPort: Int,
        geoRoutingRules: GeoRoutingRules = GeoRoutingRules(),
        installedGeoTags: GeoInstalledTags? = null,
        logLevel: String = "warn",
        bypassDomains: List<String> = emptyList()
    ): String {
        val network = server.network.trim().lowercase(Locale.ROOT).ifEmpty { "tcp" }
        require(network !in setOf("xhttp", "splithttp", "kcp", "mkcp", "quic")) {
            "Transport '$network' is not supported by sing-box core"
        }
        val enc = server.encryption.trim().lowercase(Locale.ROOT)
        require(!(server.protocol == VpnProtocol.VLESS && enc.isNotEmpty() && enc != "none")) {
            "VLESS encryption '$enc' is not supported by sing-box core"
        }

        val endpoints = JSONArray()
        val outbounds = JSONArray()
        if (server.protocol == VpnProtocol.WIREGUARD) {
            endpoints.put(buildWireGuardEndpoint(server))
        } else {
            outbounds.put(buildProxyOutbound(server))
        }
        outbounds.put(JSONObject().apply {
            put("type", "direct")
            put("tag", TAG_DIRECT)
        })

        val routeRules = JSONArray().apply {
            put(JSONObject().apply { put("action", "sniff") })
            put(JSONObject().apply {
                put("protocol", "dns")
                put("action", "hijack-dns")
            })
            put(JSONObject().apply {
                put("ip_is_private", true)
                put("outbound", TAG_DIRECT)
            })
            val normalizedBypass = bypassDomains
                .mapNotNull(com.example.model.DomainBypassHelper::normalizeDomain)
                .distinct()
            if (normalizedBypass.isNotEmpty()) {
                put(JSONObject().apply {
                    put("domain_suffix", JSONArray(normalizedBypass))
                    put("outbound", TAG_DIRECT)
                })
            }
            if (geoRoutingRules.blockAdsRu && installedGeoTags != null && installedGeoTags.ruAdsDomains.isNotEmpty()) {
                val cleaned = installedGeoTags.ruAdsDomains
                    .map { it.trim().lowercase(Locale.ROOT) }
                    .filter { it.isNotEmpty() }
                if (cleaned.isNotEmpty()) {
                    put(JSONObject().apply {
                        put("domain_suffix", JSONArray(cleaned))
                        put("action", "reject")
                    })
                }
            }
        }

        val root = JSONObject().apply {
            put("log", JSONObject().apply {
                put("level", logLevel)
                put("timestamp", true)
            })
            put("dns", JSONObject().apply {
                put("servers", JSONArray().apply {
                    put(JSONObject().apply {
                        put("type", "https")
                        put("tag", TAG_DNS_REMOTE)
                        put("server", "1.1.1.1")
                        put("server_port", 443)
                        put("path", "/dns-query")
                        put("detour", TAG_PROXY)
                    })
                    put(JSONObject().apply {
                        put("type", "local")
                        put("tag", TAG_DNS_LOCAL)
                    })
                })
                put("strategy", "ipv4_only")
                put("final", TAG_DNS_REMOTE)
            })
            put("inbounds", JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "socks")
                    put("tag", TAG_SOCKS_IN)
                    put("listen", "127.0.0.1")
                    put("listen_port", socksPort)
                })
            })
            if (endpoints.length() > 0) {
                put("endpoints", endpoints)
            }
            put("outbounds", outbounds)
            put("route", JSONObject().apply {
                put("rules", routeRules)
                put("final", TAG_PROXY)
                put("default_domain_resolver", TAG_DNS_LOCAL)
                put("auto_detect_interface", false)
            })
        }

        return root.toString(2)
    }

    private fun buildProxyOutbound(server: ServerConfig): JSONObject {
        return when (server.protocol) {
            VpnProtocol.VLESS -> buildVlessOutbound(server)
            VpnProtocol.VMESS -> buildVmessOutbound(server)
            VpnProtocol.TROJAN -> buildTrojanOutbound(server)
            VpnProtocol.HYSTERIA2 -> buildHysteria2Outbound(server)
            VpnProtocol.SHADOWSOCKS -> buildShadowsocksOutbound(server)
            VpnProtocol.SOCKS -> buildSocksOutbound(server)
            VpnProtocol.HTTP -> buildHttpOutbound(server)
            VpnProtocol.WIREGUARD -> error("WireGuard must use endpoints")
        }
    }

    private fun buildVlessOutbound(server: ServerConfig): JSONObject {
        val network = server.network.trim().lowercase(Locale.ROOT).ifEmpty { "tcp" }
        val security = server.security.trim().lowercase(Locale.ROOT).ifEmpty { "none" }
        val flowAllowed = (network == "tcp" || network == "raw") &&
            (security == "tls" || security == "reality")
        return JSONObject().apply {
            put("type", "vless")
            put("tag", TAG_PROXY)
            put("server", server.host.trim())
            put("server_port", server.port)
            put("uuid", server.credential.trim())
            if (flowAllowed && server.flow.isNotBlank()) {
                put("flow", server.flow.trim())
            }
            put("packet_encoding", "xudp")
            applyTlsAndTransport(this, server, defaultSecurity = "none")
        }
    }

    private fun buildVmessOutbound(server: ServerConfig): JSONObject {
        return JSONObject().apply {
            put("type", "vmess")
            put("tag", TAG_PROXY)
            put("server", server.host.trim())
            put("server_port", server.port)
            put("uuid", server.credential.trim())
            put("security", server.cipher.trim().ifEmpty { "auto" })
            put("alter_id", server.alterId.coerceAtLeast(0))
            applyTlsAndTransport(this, server, defaultSecurity = "none")
        }
    }

    private fun buildTrojanOutbound(server: ServerConfig): JSONObject {
        return JSONObject().apply {
            put("type", "trojan")
            put("tag", TAG_PROXY)
            put("server", server.host.trim())
            put("server_port", server.port)
            put("password", server.credential)
            applyTlsAndTransport(this, server, defaultSecurity = "tls")
        }
    }

    private fun buildHysteria2Outbound(server: ServerConfig): JSONObject {
        return JSONObject().apply {
            put("type", "hysteria2")
            put("tag", TAG_PROXY)
            put("server", server.host.trim())
            val hopPorts = parsePortHoppingRanges(server.portHopping)
            if (hopPorts.isNotEmpty()) {
                put("server_ports", JSONArray(hopPorts))
            } else {
                put("server_port", server.port)
            }
            put("password", server.credential)
            if (server.upMbps > 0) put("up_mbps", server.upMbps)
            if (server.downMbps > 0) put("down_mbps", server.downMbps)
            val obfsType = server.obfsType.trim().lowercase(Locale.ROOT)
            if (obfsType == "salamander" && server.obfsPassword.isNotBlank()) {
                put("obfs", JSONObject().apply {
                    put("type", obfsType)
                    put("password", server.obfsPassword)
                })
            }
            put("tls", buildTlsObject(server, isReality = false))
        }
    }

    private fun buildShadowsocksOutbound(server: ServerConfig): JSONObject {
        val method = XrayConfigBuilder.normalizeShadowsocksCipher(server.cipher)
        return JSONObject().apply {
            put("type", "shadowsocks")
            put("tag", TAG_PROXY)
            put("server", server.host.trim())
            put("server_port", server.port)
            put("method", method)
            put("password", server.credential)
        }
    }

    private fun buildWireGuardEndpoint(server: ServerConfig): JSONObject {
        val addresses = server.wgLocalAddresses.ifEmpty { listOf("10.0.0.2/32") }
        return JSONObject().apply {
            put("type", "wireguard")
            put("tag", TAG_PROXY)
            put("system", false)
            put("address", JSONArray(addresses))
            put("private_key", server.credential.trim())
            put("mtu", server.wgMtu.takeIf { it > 0 } ?: 1420)
            put("peers", JSONArray().apply {
                put(JSONObject().apply {
                    put("address", server.host.trim())
                    put("port", server.port)
                    put("public_key", server.wgPublicKey.trim())
                    if (server.wgPreSharedKey.isNotBlank()) {
                        put("pre_shared_key", server.wgPreSharedKey.trim())
                    }
                    put("allowed_ips", JSONArray(listOf("0.0.0.0/0", "::/0")))
                    if (server.wgReserved.size == 3) {
                        put("reserved", JSONArray(server.wgReserved))
                    }
                })
            })
        }
    }

    private fun buildSocksOutbound(server: ServerConfig): JSONObject {
        return JSONObject().apply {
            put("type", "socks")
            put("tag", TAG_PROXY)
            put("server", server.host.trim())
            put("server_port", server.port)
            put("version", "5")
            if (server.username.isNotBlank()) {
                put("username", server.username)
                put("password", server.credential)
            }
        }
    }

    private fun buildHttpOutbound(server: ServerConfig): JSONObject {
        return JSONObject().apply {
            put("type", "http")
            put("tag", TAG_PROXY)
            put("server", server.host.trim())
            put("server_port", server.port)
            if (server.username.isNotBlank()) {
                put("username", server.username)
                put("password", server.credential)
            }
            val security = server.security.trim().lowercase(Locale.ROOT)
            if (security == "tls") {
                put("tls", buildTlsObject(server, isReality = false))
            }
        }
    }

    private fun applyTlsAndTransport(target: JSONObject, server: ServerConfig, defaultSecurity: String) {
        val security = server.security.trim().lowercase(Locale.ROOT).ifEmpty { defaultSecurity }
        if (security == "tls" || security == "reality") {
            target.put("tls", buildTlsObject(server, isReality = security == "reality"))
        }
        buildTransportObject(server)?.let { target.put("transport", it) }
    }

    private fun buildTlsObject(server: ServerConfig, isReality: Boolean): JSONObject {
        val serverName = server.sni.trim()
            .ifEmpty { server.hostHeader.trim() }
            .ifEmpty { server.host.trim() }
        return JSONObject().apply {
            put("enabled", true)
            if (serverName.isNotEmpty()) {
                put("server_name", serverName)
            }
            if (server.alpn.isNotEmpty()) {
                put("alpn", JSONArray(server.alpn))
            }
            val fp = server.fingerprint.trim().ifEmpty { if (isReality) "chrome" else "" }
            if (fp.isNotEmpty()) {
                put("utls", JSONObject().apply {
                    put("enabled", true)
                    put("fingerprint", fp)
                })
            }
            if (isReality) {
                val publicKey = server.realityPublicKey.trim()
                require(publicKey.isNotEmpty()) {
                    "Reality public key is missing"
                }
                put("reality", JSONObject().apply {
                    put("enabled", true)
                    put("public_key", publicKey)
                    if (server.realityShortId.isNotBlank()) {
                        put("short_id", server.realityShortId.trim())
                    }
                })
            }
        }
    }

    private fun buildTransportObject(server: ServerConfig): JSONObject? {
        val network = server.network.trim().lowercase(Locale.ROOT).ifEmpty { "tcp" }
        return when (network) {
            "ws", "websocket" -> JSONObject().apply {
                put("type", "ws")
                put("path", server.path.trim().ifEmpty { "/" })
                if (server.hostHeader.isNotBlank()) {
                    put("headers", JSONObject().apply {
                        put("Host", server.hostHeader.trim())
                    })
                }
            }
            "grpc" -> JSONObject().apply {
                put("type", "grpc")
                if (server.grpcServiceName.isNotBlank()) {
                    put("service_name", server.grpcServiceName.trim())
                }
            }
            "httpupgrade" -> JSONObject().apply {
                put("type", "httpupgrade")
                if (server.hostHeader.isNotBlank()) {
                    put("host", server.hostHeader.trim())
                }
                put("path", server.path.trim().ifEmpty { "/" })
            }
            "http", "h2" -> JSONObject().apply {
                put("type", "http")
                if (server.hostHeader.isNotBlank()) {
                    put("host", JSONArray(listOf(server.hostHeader.trim())))
                }
                put("path", server.path.trim().ifEmpty { "/" })
            }
            else -> null
        }
    }

    internal fun parsePortHoppingRanges(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { token ->
                val range = token.replace('-', ':')
                val parts = range.split(":")
                when (parts.size) {
                    1 -> {
                        val p = parts[0].toIntOrNull() ?: return@mapNotNull null
                        if (p in 1..65535) "$p:$p" else null
                    }
                    2 -> {
                        val start = parts[0].toIntOrNull() ?: return@mapNotNull null
                        val end = parts[1].toIntOrNull() ?: return@mapNotNull null
                        if (start in 1..65535 && end in start..65535) "$start:$end" else null
                    }
                    else -> null
                }
            }
    }
}
