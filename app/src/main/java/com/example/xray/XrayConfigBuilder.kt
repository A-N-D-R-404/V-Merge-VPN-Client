package com.example.xray

import com.example.model.GeoInstalledTags
import com.example.model.GeoRoutingRules
import com.example.model.ServerConfig
import com.example.model.VpnProtocol
import com.example.parser.ShareLinkParser
import org.json.JSONArray
import org.json.JSONObject

object XrayConfigBuilder {

    const val TAG_PROXY = "proxy"
    const val TAG_DIRECT = "direct"
    const val TAG_DNS_OUT = "dns-out"
    const val TAG_DNS_INTERNAL = "dns-internal"
    const val TAG_BLOCK = "block"
    const val TAG_SOCKS_IN = "socks-in"

    fun buildFromShareLink(
        rawShareLink: String,
        socksPort: Int = 10808
    ): String {
        val server = ShareLinkParser.parseLine(rawShareLink)
        return buildFullXrayJson(server = server, socksPort = socksPort)
    }

    fun buildFullXrayJson(
        server: ServerConfig,
        socksPort: Int = 10808,
        geoRoutingRules: GeoRoutingRules = GeoRoutingRules(),
        installedGeoTags: GeoInstalledTags? = null,
        assetDir: String? = null,
        accessLogPath: String? = null,
        bypassDomains: List<String> = emptyList()
    ): String {
        val proxyOutbound = buildOutbound(server).apply {
            put("tag", TAG_PROXY)
        }

        val outbounds = JSONArray().apply {
            put(proxyOutbound)
            put(JSONObject().apply {
                put("tag", TAG_DIRECT)
                put("protocol", "freedom")
            })
            put(JSONObject().apply {
                put("tag", TAG_DNS_OUT)
                put("protocol", "dns")
            })
            put(JSONObject().apply {
                put("tag", TAG_BLOCK)
                put("protocol", "blackhole")
            })
        }

        val proxyHost = server.host.trim()
        val dnsServers = JSONArray().apply {
            if (proxyHost.isNotEmpty() && !isIpAddressLiteral(proxyHost)) {
                put(JSONObject().apply {
                    put("address", "localhost")
                    put("domains", JSONArray().apply {
                        put("full:$proxyHost")
                    })
                    put("skipFallback", true)
                })
            }
            put("tcp://1.1.1.1")
            put("tcp://8.8.8.8")
            put("https://1.1.1.1/dns-query")
            put("https://8.8.8.8/dns-query")
        }

        val geoRules = buildGeoRoutingRules(
            inboundTag = TAG_SOCKS_IN,
            geoRoutingRules = geoRoutingRules,
            installedGeoTags = installedGeoTags
        )
        val hasGeoIpRules = geoRules.any { it.has("ip") }

        val root = JSONObject().apply {
            if (!assetDir.isNullOrBlank()) {
                put("env", JSONObject().apply {
                    put("xray.location.asset", assetDir)
                })
            }
            put("log", JSONObject().apply {
                if (!accessLogPath.isNullOrBlank()) {
                    put("access", accessLogPath)
                    put("loglevel", "info")
                } else {
                    put("loglevel", "warning")
                }
            })
            put("dns", JSONObject().apply {
                put("tag", TAG_DNS_INTERNAL)
                put("queryStrategy", "UseIPv4")
                put("servers", dnsServers)
            })
            put("inbounds", JSONArray().apply {
                put(buildMainSocksInbound(TAG_SOCKS_IN, socksPort, enableSniffing = true))
            })
            put("outbounds", outbounds)
            put("routing", JSONObject().apply {
                put("domainStrategy", if (hasGeoIpRules) "IPIfNonMatch" else "AsIs")
                put("rules", JSONArray().apply {
                    put(JSONObject().apply {
                        put("type", "field")
                        put("inboundTag", JSONArray().apply { put(TAG_SOCKS_IN) })
                        put("port", "53")
                        put("outboundTag", TAG_DNS_OUT)
                    })
                    put(JSONObject().apply {
                        put("type", "field")
                        put("inboundTag", JSONArray().apply { put(TAG_DNS_INTERNAL) })
                        put("outboundTag", TAG_PROXY)
                    })
                    put(privateIpDirectRule(TAG_SOCKS_IN))
                    val normalizedBypass = bypassDomains
                        .mapNotNull(com.example.model.DomainBypassHelper::normalizeDomain)
                        .distinct()
                    if (normalizedBypass.isNotEmpty()) {
                        put(JSONObject().apply {
                            put("type", "field")
                            put("inboundTag", JSONArray().apply { put(TAG_SOCKS_IN) })
                            put("domain", JSONArray(normalizedBypass.map { "domain:$it" }))
                            put("outboundTag", TAG_DIRECT)
                        })
                    }
                    geoRules.forEach { put(it) }
                    put(JSONObject().apply {
                        put("type", "field")
                        put("inboundTag", JSONArray().apply { put(TAG_SOCKS_IN) })
                        put("network", "tcp,udp")
                        put("outboundTag", TAG_PROXY)
                    })
                })
            })
        }

        return root.toString(2)
    }

    private fun buildGeoRoutingRules(
        inboundTag: String,
        geoRoutingRules: GeoRoutingRules,
        installedGeoTags: GeoInstalledTags?
    ): List<JSONObject> {
        if (!geoRoutingRules.hasAnyEnabled) return emptyList()

        fun hasTag(tags: Set<String>?, tag: String): Boolean =
            installedGeoTags == null || (tags != null && tag.lowercase() in tags)

        val rules = mutableListOf<JSONObject>()

        if (geoRoutingRules.blockAds && hasTag(installedGeoTags?.globalSiteTags, "category-ads-all")) {
            rules.add(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply { put(inboundTag) })
                put("domain", JSONArray().apply {
                    put("ext:${GeoRoutingRules.FILE_GEOSITE_GLOBAL}:category-ads-all")
                })
                put("outboundTag", TAG_BLOCK)
            })
        }

        if (geoRoutingRules.blockAdsRu) {
            val ruBlockDomains = linkedSetOf<String>()
            if (hasTag(installedGeoTags?.ruSiteTags, "category-ads-all")) {
                ruBlockDomains.add("ext:${GeoRoutingRules.FILE_GEOSITE_RU}:category-ads-all")
            }
            installedGeoTags?.ruAdsDomains?.forEach { domain ->
                val cleaned = domain.trim().lowercase(java.util.Locale.ROOT)
                if (cleaned.isNotEmpty()) {
                    ruBlockDomains.add("domain:$cleaned")
                }
            }
            if (ruBlockDomains.isNotEmpty()) {
                rules.add(JSONObject().apply {
                    put("type", "field")
                    put("inboundTag", JSONArray().apply { put(inboundTag) })
                    put("domain", JSONArray(ruBlockDomains.toList()))
                    put("outboundTag", TAG_BLOCK)
                })
            }
        }

        val directDomains = linkedSetOf<String>()
        val directIps = linkedSetOf<String>()

        if (geoRoutingRules.bypassRu) {
            listOf("category-ru", "ru-available-only-inside").forEach { tag ->
                if (hasTag(installedGeoTags?.ruSiteTags, tag)) {
                    directDomains.add("ext:${GeoRoutingRules.FILE_GEOSITE_RU}:$tag")
                }
            }
            if (hasTag(installedGeoTags?.ruIpTags, "ru")) {
                directIps.add("ext:${GeoRoutingRules.FILE_GEOIP_RU}:ru")
            }
        }
        if (geoRoutingRules.bypassIr) {
            if (hasTag(installedGeoTags?.irSiteTags, "ir")) {
                directDomains.add("ext:${GeoRoutingRules.FILE_GEOSITE_IR}:ir")
            }
            if (hasTag(installedGeoTags?.irIpTags, "ir")) {
                directIps.add("ext:${GeoRoutingRules.FILE_GEOIP_IR}:ir")
            }
        }
        if (geoRoutingRules.bypassCn) {
            if (hasTag(installedGeoTags?.globalSiteTags, "cn")) {
                directDomains.add("ext:${GeoRoutingRules.FILE_GEOSITE_GLOBAL}:cn")
            }
            if (hasTag(installedGeoTags?.cnIpTags, "cn")) {
                directIps.add("ext:${GeoRoutingRules.FILE_GEOIP_CN}:cn")
            }
        }

        // Emit domain and IP rules separately so Xray evaluates them as OR rather than AND.
        if (directDomains.isNotEmpty()) {
            rules.add(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply { put(inboundTag) })
                put("domain", JSONArray(directDomains.toList()))
                put("outboundTag", TAG_DIRECT)
            })
        }
        if (directIps.isNotEmpty()) {
            rules.add(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply { put(inboundTag) })
                put("ip", JSONArray(directIps.toList()))
                put("outboundTag", TAG_DIRECT)
            })
        }

        return rules
    }

    private fun isIpAddressLiteral(host: String): Boolean {
        val cleaned = host.trim().removePrefix("[").removeSuffix("]")
        if (cleaned.contains(':')) return true
        val ipv4Match = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(cleaned)
            ?: return false
        return ipv4Match.groupValues.drop(1).all { part ->
            val num = part.toIntOrNull()
            num != null && num in 0..255
        }
    }

    /**
     * Pure in-memory check (no DNS lookup) for RFC1918, loopback, link-local,
     * IPv6 ULA/loopback/link-local, and IPv4-mapped IPv6 private literals.
     */
    internal fun isPrivateIpAddress(host: String): Boolean {
        val cleaned = host.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .substringBefore('%')
            .lowercase(java.util.Locale.ROOT)
        if (cleaned.isEmpty()) return false

        if (cleaned.contains(':')) {
            if (cleaned == "::1" || cleaned == "0:0:0:0:0:0:0:1") return true
            if (cleaned.startsWith("::ffff:")) {
                val mappedIpv4 = cleaned.removePrefix("::ffff:")
                return if (!mappedIpv4.contains(':')) isPrivateIpAddress(mappedIpv4) else false
            }
            val firstGroup = cleaned.substringBefore(':')
            val firstHextet = firstGroup.toIntOrNull(16) ?: return false
            // fc00::/7 (ULA) and fe80::/10 (link-local)
            return (firstHextet and 0xFE00) == 0xFC00 || (firstHextet and 0xFFC0) == 0xFE80
        }

        val parts = cleaned.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val (a, b) = octets
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            a == 127 ||
            (a == 169 && b == 254)
    }

    /**
     * Xray-core v24.11.30+ rejects VLESS outbounds with security=none and no encryption
     * when the server address is a public IP literal (private IPs and domains are permitted).
     */
    fun isInsecureVlessDisallowed(server: ServerConfig): Boolean {
        if (server.protocol != VpnProtocol.VLESS) return false
        val security = normalizeSecurity(server.security, fallback = "none")
        if (security != "none") return false
        val encryption = server.encryption.trim().lowercase(java.util.Locale.ROOT)
        val hasEncryption = encryption.isNotEmpty() && encryption != "none"
        if (hasEncryption) return false
        val host = server.host.trim()
        return isIpAddressLiteral(host) && !isPrivateIpAddress(host)
    }

    private fun buildMainSocksInbound(
        tag: String,
        socksPort: Int,
        enableSniffing: Boolean
    ): JSONObject {
        return JSONObject().apply {
            put("tag", tag)
            put("listen", "127.0.0.1")
            put("port", socksPort)
            put("protocol", "socks")
            put("settings", JSONObject().apply {
                put("auth", "noauth")
                put("udp", true)
            })
            if (enableSniffing) {
                put("sniffing", JSONObject().apply {
                    put("enabled", true)
                    put("routeOnly", true)
                    put("destOverride", JSONArray().apply {
                        put("http")
                        put("tls")
                        put("quic")
                    })
                })
            }
        }
    }

    private fun privateIpDirectRule(inboundTag: String? = null): JSONObject {
        return JSONObject().apply {
            put("type", "field")
            if (inboundTag != null) {
                put("inboundTag", JSONArray().apply { put(inboundTag) })
            }
            put("ip", JSONArray().apply {
                put("10.0.0.0/8")
                put("172.16.0.0/12")
                put("192.168.0.0/16")
                put("127.0.0.0/8")
                put("169.254.0.0/16")
                put("fc00::/7")
                put("fe80::/10")
            })
            put("outboundTag", TAG_DIRECT)
        }
    }

    fun buildUrlTestXrayJson(
        server: ServerConfig,
        socksPort: Int
    ): String {
        return buildBatchUrlTestXrayJson(listOf(server to socksPort))
    }

    fun buildBatchUrlTestXrayJson(
        entries: List<Pair<ServerConfig, Int>>
    ): String {
        require(entries.isNotEmpty()) { "At least one server entry is required for URL test config" }

        return buildBatchUrlTestFromOutboundsJson(
            outboundJsons = entries.map { (server, _) -> buildOutbound(server).toString() },
            ports = entries.map { (_, port) -> port }
        )
    }

    fun buildBatchUrlTestFromOutboundsJson(
        outboundJsons: List<String>,
        ports: List<Int>
    ): String {
        require(outboundJsons.isNotEmpty() && outboundJsons.size == ports.size) {
            "At least one matching outbound/port pair is required for URL test config"
        }

        val inbounds = JSONArray()
        val outbounds = JSONArray()
        val rules = JSONArray()

        outboundJsons.forEachIndexed { index, outboundJson ->
            val inboundTag = "socks-in-$index"
            val outboundTag = if (outboundJsons.size == 1) TAG_PROXY else "proxy-$index"

            inbounds.put(JSONObject().apply {
                put("tag", inboundTag)
                put("listen", "127.0.0.1")
                put("port", ports[index])
                put("protocol", "socks")
                put("settings", JSONObject().apply {
                    put("auth", "noauth")
                    put("udp", true)
                })
            })

            outbounds.put(JSONObject(outboundJson).apply {
                put("tag", outboundTag)
            })

            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply { put(inboundTag) })
                put("outboundTag", outboundTag)
            })
        }

        outbounds.put(JSONObject().apply {
            put("tag", TAG_BLOCK)
            put("protocol", "blackhole")
        })

        val root = JSONObject().apply {
            put("log", JSONObject().apply {
                put("loglevel", "warning")
            })
            put("dns", JSONObject().apply {
                put("queryStrategy", "UseIPv4")
                put("servers", JSONArray().apply {
                    put("localhost")
                    put("1.1.1.1")
                })
            })
            put("inbounds", inbounds)
            put("outbounds", outbounds)
            put("routing", JSONObject().apply {
                put("domainStrategy", "AsIs")
                put("rules", rules)
            })
        }

        return root.toString(2)
    }

    fun buildOutbound(server: ServerConfig): JSONObject {
        return when (server.protocol) {
            VpnProtocol.VLESS -> buildVlessOutbound(server)
            VpnProtocol.VMESS -> buildVmessOutbound(server)
            VpnProtocol.TROJAN -> buildTrojanOutbound(server)
            VpnProtocol.HYSTERIA2 -> buildHysteria2Outbound(server)
            VpnProtocol.SHADOWSOCKS -> buildShadowsocksOutbound(server)
            VpnProtocol.WIREGUARD -> buildWireGuardOutbound(server)
            VpnProtocol.SOCKS -> buildSocksOutbound(server)
            VpnProtocol.HTTP -> buildHttpOutbound(server)
        }
    }

    private val supportedShadowsocksCiphers = setOf(
        "aes-128-gcm",
        "aes-256-gcm",
        "chacha20-poly1305",
        "2022-blake3-aes-128-gcm",
        "2022-blake3-aes-256-gcm",
        "2022-blake3-chacha20-poly1305",
        "none",
        "plain"
    )

    internal fun normalizeShadowsocksCipher(raw: String): String {
        val cleaned = raw.trim().lowercase(java.util.Locale.ROOT)
        return when (cleaned) {
            "" -> "aes-256-gcm"
            "aead_aes_128_gcm" -> "aes-128-gcm"
            "aead_aes_256_gcm" -> "aes-256-gcm"
            "chacha20-ietf-poly1305", "aead_chacha20_poly1305" -> "chacha20-poly1305"
            else -> cleaned
        }
    }

    fun isSupportedShadowsocksCipher(raw: String): Boolean {
        return normalizeShadowsocksCipher(raw) in supportedShadowsocksCiphers
    }

    private fun buildShadowsocksOutbound(server: ServerConfig): JSONObject {
        val network = normalizeNetwork(server.network)
        val security = normalizeSecurity(server.security, fallback = "none")
        val method = normalizeShadowsocksCipher(server.cipher)
        require(method in supportedShadowsocksCiphers) {
            "Unsupported Shadowsocks cipher method: $method"
        }
        return JSONObject().apply {
            put("tag", TAG_PROXY)
            put("protocol", "shadowsocks")
            put("settings", JSONObject().apply {
                put("address", server.host.trim())
                put("port", server.port)
                put("method", method)
                put("password", server.credential)
            })
            if (network != "tcp" || security != "none") {
                put("streamSettings", buildStreamSettings(server, network, security))
            }
        }
    }

    private fun buildWireGuardOutbound(server: ServerConfig): JSONObject {
        val endpoint = if (server.host.contains(':')) {
            "[${server.host.trim()}]:${server.port}"
        } else {
            "${server.host.trim()}:${server.port}"
        }
        return JSONObject().apply {
            put("tag", TAG_PROXY)
            put("protocol", "wireguard")
            put("settings", JSONObject().apply {
                put("secretKey", server.credential.trim())
                put("address", JSONArray(server.wgLocalAddresses.ifEmpty { listOf("10.0.0.2/32") }))
                put("peers", JSONArray().apply {
                    put(JSONObject().apply {
                        put("publicKey", server.wgPublicKey.trim())
                        put("endpoint", endpoint)
                        if (server.wgPreSharedKey.isNotBlank()) {
                            put("preSharedKey", server.wgPreSharedKey.trim())
                        }
                        put("keepAlive", 25)
                    })
                })
                put("mtu", server.wgMtu.takeIf { it > 0 } ?: 1420)
                if (server.wgReserved.size == 3) {
                    put("reserved", JSONArray(server.wgReserved))
                }
                put("noKernelTun", true)
            })
        }
    }

    private fun buildSocksOutbound(server: ServerConfig): JSONObject {
        val security = normalizeSecurity(server.security, fallback = "none")
        return JSONObject().apply {
            put("tag", TAG_PROXY)
            put("protocol", "socks")
            put("settings", JSONObject().apply {
                put("address", server.host.trim())
                put("port", server.port)
                if (server.username.isNotBlank() || server.credential.isNotBlank()) {
                    put("user", server.username)
                    put("pass", server.credential)
                }
            })
            if (security != "none") {
                put("streamSettings", buildStreamSettings(server, "tcp", security))
            }
        }
    }

    private fun buildHttpOutbound(server: ServerConfig): JSONObject {
        val security = normalizeSecurity(server.security, fallback = "none")
        return JSONObject().apply {
            put("tag", TAG_PROXY)
            put("protocol", "http")
            put("settings", JSONObject().apply {
                put("address", server.host.trim())
                put("port", server.port)
                if (server.username.isNotBlank() || server.credential.isNotBlank()) {
                    put("user", server.username)
                    put("pass", server.credential)
                }
            })
            if (security != "none") {
                put("streamSettings", buildStreamSettings(server, "tcp", security))
            }
        }
    }

    private fun buildVlessOutbound(server: ServerConfig): JSONObject {
        // Do not emit "encryption": "none" for public-IP plaintext VLESS — newer Xray-core rejects it.
        require(!isInsecureVlessDisallowed(server)) {
            "SKIP (vless without encryption): ${server.host.trim()}:${server.port}"
        }
        val network = normalizeNetwork(server.network)
        val security = normalizeSecurity(server.security, fallback = "none")
        val canUseFlow = (network == "tcp") &&
            (security == "tls" || security == "reality") &&
            !server.headerType.equals("http", ignoreCase = true)

        return JSONObject().apply {
            put("tag", TAG_PROXY)
            put("protocol", "vless")
            put("settings", JSONObject().apply {
                put("address", server.host.trim())
                put("port", server.port)
                put("id", server.credential.trim())
                put("encryption", server.encryption.trim().ifBlank { "none" })
                if (canUseFlow && server.flow.isNotBlank()) {
                    put("flow", server.flow.trim())
                }
            })
            put("streamSettings", buildStreamSettings(server, network, security))
        }
    }

    private fun buildVmessOutbound(server: ServerConfig): JSONObject {
        val network = normalizeNetwork(server.network)
        val security = normalizeSecurity(server.security, fallback = "none")

        return JSONObject().apply {
            put("tag", TAG_PROXY)
            put("protocol", "vmess")
            put("settings", JSONObject().apply {
                put("address", server.host.trim())
                put("port", server.port)
                put("id", server.credential.trim())
                put("security", server.cipher.trim().ifBlank { "auto" })
            })
            put("streamSettings", buildStreamSettings(server, network, security))
        }
    }

    private fun buildTrojanOutbound(server: ServerConfig): JSONObject {
        val network = normalizeNetwork(server.network)
        val security = normalizeSecurity(server.security, fallback = "tls")

        return JSONObject().apply {
            put("tag", TAG_PROXY)
            put("protocol", "trojan")
            put("settings", JSONObject().apply {
                put("address", server.host.trim())
                put("port", server.port)
                put("password", server.credential)
            })
            put("streamSettings", buildStreamSettings(server, network, security))
        }
    }

    private fun buildHysteria2Outbound(server: ServerConfig): JSONObject {
        val serverName = ShareLinkParser.sanitizeSni(server.sni, fallback = server.host.trim())
        return JSONObject().apply {
            put("tag", TAG_PROXY)
            put("protocol", "hysteria")
            put("settings", JSONObject().apply {
                put("version", 2)
                put("address", server.host.trim())
                put("port", server.port)
            })
            put("streamSettings", JSONObject().apply {
                put("network", "hysteria")
                put("hysteriaSettings", JSONObject().apply {
                    put("version", 2)
                    put("auth", server.credential)
                })
                put("security", "tls")
                put("tlsSettings", JSONObject().apply {
                    put("serverName", serverName)
                    if (server.alpn.isNotEmpty()) {
                        put("alpn", JSONArray(server.alpn))
                    }
                    if (server.pinSha256.isNotBlank()) {
                        put("pinnedPeerCertSha256", server.pinSha256.trim())
                    }
                })
                if (server.obfsType.equals("salamander", ignoreCase = true) && server.obfsPassword.isNotBlank()) {
                    put("finalmask", JSONObject().apply {
                        put("udp", JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", "salamander")
                                put("settings", JSONObject().apply {
                                    put("password", server.obfsPassword)
                                })
                            })
                        })
                    })
                }
            })
        }
    }

    private fun buildStreamSettings(
        server: ServerConfig,
        network: String,
        security: String
    ): JSONObject {
        val rawSni = server.sni.trim()
            .ifBlank { server.hostHeader.trim() }
            .ifBlank { server.host.trim() }
        val resolvedServerName = ShareLinkParser.sanitizeSni(
            rawSni,
            fallback = server.host.trim()
        )

        return JSONObject().apply {
            put("network", network)
            put("security", security)

            when (security) {
                "reality" -> {
                    val publicKey = normalizeRealityPublicKey(server.realityPublicKey)
                    require(publicKey.isNotBlank()) {
                        "REALITY configuration requires publicKey (pbk)"
                    }
                    put("realitySettings", JSONObject().apply {
                        put("serverName", resolvedServerName)
                        put("fingerprint", normalizeFingerprint(server.fingerprint, defaultValue = "chrome"))
                        put("publicKey", publicKey)
                        put("shortId", normalizeShortId(server.realityShortId))
                        val spiderX = normalizeSpiderX(server.realitySpiderX)
                        if (spiderX.isNotBlank()) {
                            put("spiderX", spiderX)
                        }
                    })
                }
                "tls" -> {
                    put("tlsSettings", JSONObject().apply {
                        put("serverName", resolvedServerName)
                        val fp = normalizeFingerprint(server.fingerprint, defaultValue = "")
                        if (fp.isNotBlank()) {
                            put("fingerprint", fp)
                        }
                        if (server.alpn.isNotEmpty()) {
                            put("alpn", JSONArray(server.alpn))
                        }
                        if (server.pinSha256.isNotBlank()) {
                            put("pinnedPeerCertSha256", server.pinSha256.trim())
                        }
                    })
                }
            }

            when (network) {
                "xhttp" -> {
                    put("xhttpSettings", JSONObject().apply {
                        put("path", normalizePath(server.path))
                        if (server.hostHeader.isNotBlank()) put("host", server.hostHeader.trim())
                        if (server.xhttpMode.isNotBlank()) put("mode", server.xhttpMode.trim())
                        if (server.xhttpExtra.isNotBlank()) {
                            runCatching { put("extra", JSONObject(server.xhttpExtra)) }
                        }
                    })
                }
                "ws" -> {
                    put("wsSettings", JSONObject().apply {
                        put("path", normalizePath(server.path))
                        if (server.hostHeader.isNotBlank()) {
                            put("headers", JSONObject().apply {
                                put("Host", server.hostHeader.trim())
                            })
                        }
                    })
                }
                "grpc" -> {
                    put("grpcSettings", JSONObject().apply {
                        put("serviceName", server.grpcServiceName.trim().ifBlank { server.path.trim() })
                        put("multiMode", server.grpcMultiMode)
                    })
                }
                "httpupgrade" -> {
                    put("httpupgradeSettings", JSONObject().apply {
                        put("path", normalizePath(server.path))
                        if (server.hostHeader.isNotBlank()) put("host", server.hostHeader.trim())
                    })
                }
                "tcp" -> {
                    if (server.headerType.equals("http", ignoreCase = true)) {
                        put("tcpSettings", JSONObject().apply {
                            put("header", JSONObject().apply {
                                put("type", "http")
                                if (server.hostHeader.isNotBlank() || server.path.isNotBlank()) {
                                    put("request", JSONObject().apply {
                                        if (server.path.isNotBlank()) {
                                            put("path", JSONArray().apply { put(normalizePath(server.path)) })
                                        }
                                        if (server.hostHeader.isNotBlank()) {
                                            put("headers", JSONObject().apply {
                                                put("Host", JSONArray().apply { put(server.hostHeader.trim()) })
                                            })
                                        }
                                    })
                                }
                            })
                        })
                    }
                }
            }
        }
    }

    private fun normalizeNetwork(raw: String): String {
        return when (raw.trim().lowercase()) {
            "", "raw", "tcp" -> "tcp"
            "splithttp", "xhttp" -> "xhttp"
            else -> raw.trim().lowercase()
        }
    }

    private fun normalizeSecurity(raw: String, fallback: String): String {
        val cleaned = raw.trim().lowercase()
        return when (cleaned) {
            "reality" -> "reality"
            "tls" -> "tls"
            "none", "" -> if (cleaned.isEmpty()) fallback else "none"
            else -> cleaned
        }
    }

    private val supportedFingerprints = setOf(
        "chrome",
        "firefox",
        "safari",
        "ios",
        "android",
        "edge",
        "360",
        "qq",
        "random",
        "randomized",
        "randomizedalpn",
        "randomizednoalpn",
        "unsafe"
    )

    private val supportedFingerprintPrefixes = listOf(
        "chrome_",
        "firefox_",
        "safari_",
        "ios_",
        "edge_",
        "360_",
        "qq_"
    )

    private fun normalizeFingerprint(raw: String, defaultValue: String): String {
        val cleaned = raw.trim().lowercase()
        if (cleaned.isEmpty() || cleaned == "none" || cleaned == "null" || cleaned == "undefined") {
            return defaultValue
        }
        val isSupported = cleaned in supportedFingerprints ||
            supportedFingerprintPrefixes.any { cleaned.startsWith(it) }
        return if (isSupported) cleaned else defaultValue
    }

    private fun normalizeRealityPublicKey(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.equals("null", ignoreCase = true) || trimmed.equals("undefined", ignoreCase = true)) {
            return ""
        }
        return trimmed
            .replace('+', '-')
            .replace('/', '_')
            .trimEnd('=')
    }

    private fun normalizeShortId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.equals("null", ignoreCase = true) || trimmed.equals("undefined", ignoreCase = true)) {
            return ""
        }
        val cleaned = trimmed.lowercase().removePrefix("0x")
        return cleaned.filter { it in '0'..'9' || it in 'a'..'f' }.take(16)
    }

    private fun normalizeSpiderX(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isEmpty() || cleaned.equals("null", ignoreCase = true) || cleaned.equals("undefined", ignoreCase = true)) {
            return ""
        }
        return if (cleaned.startsWith("/")) cleaned else "/$cleaned"
    }

    private fun normalizePath(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isEmpty() || cleaned.equals("null", ignoreCase = true) || cleaned.equals("undefined", ignoreCase = true)) {
            return "/"
        }
        return if (cleaned.startsWith("/")) cleaned else "/$cleaned"
    }
}