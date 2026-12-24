package com.example.parser

import com.example.model.ParseError
import com.example.model.ServerConfig
import com.example.model.SubscriptionParseResult
import com.example.model.VpnProtocol
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

object ShareLinkParser {

    fun parseSubscriptionText(rawText: String): SubscriptionParseResult {
        val normalizedText = prepareTextPayload(rawText)
        val trimmedPayload = normalizedText.trim()
        if (trimmedPayload.startsWith("{") || trimmedPayload.startsWith("[")) {
            val servers = mutableListOf<ServerConfig>()
            val errors = mutableListOf<ParseError>()
            try {
                servers.addAll(parseJsonConfigs(trimmedPayload))
                if (servers.isEmpty()) {
                    val ruMsg = "В JSON-конфигурации не найдено поддерживаемых серверов"
                    errors.add(
                        ParseError(
                            lineNumber = 1,
                            rawPreview = trimmedPayload.take(64),
                            reason = ruMsg,
                            reasonEn = translateErrorToEnglish(ruMsg)
                        )
                    )
                }
            } catch (e: Exception) {
                val ruMsg = e.message ?: "Некорректный JSON конфигурации"
                errors.add(
                    ParseError(
                        lineNumber = 1,
                        rawPreview = trimmedPayload.take(64),
                        reason = ruMsg,
                        reasonEn = translateErrorToEnglish(ruMsg)
                    )
                )
            }
            return SubscriptionParseResult(
                servers = servers,
                errors = errors,
                ignoredCommentCount = 0,
                repoUpdatedAtText = null,
                headerComments = emptyList()
            )
        }

        val lines = normalizedText.lines()
        val servers = mutableListOf<ServerConfig>()
        val errors = mutableListOf<ParseError>()
        val leadingHeaderComments = mutableListOf<String>()
        var commentCount = 0
        var seenServerOrErrorLine = false

        lines.forEachIndexed { index, rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEachIndexed
            if (line.startsWith("#")) {
                commentCount++
                if (!seenServerOrErrorLine && leadingHeaderComments.size < 12) {
                    val cleaned = cleanHeaderComment(line)
                    if (cleaned.isNotBlank()) {
                        leadingHeaderComments.add(cleaned)
                    }
                }
                return@forEachIndexed
            }

            seenServerOrErrorLine = true
            try {
                servers.addAll(parseLineMulti(line))
            } catch (e: Exception) {
                val preview = if (line.length > 64) line.take(61) + "..." else line
                val ruMsg = e.message ?: "Некорректная ссылка конфигурации"
                errors.add(
                    ParseError(
                        lineNumber = index + 1,
                        rawPreview = preview,
                        reason = ruMsg,
                        reasonEn = translateErrorToEnglish(ruMsg)
                    )
                )
            }
        }

        val repoUpdatedAtText = extractRepoUpdatedText(leadingHeaderComments)

        return SubscriptionParseResult(
            servers = servers,
            errors = errors,
            ignoredCommentCount = commentCount,
            repoUpdatedAtText = repoUpdatedAtText,
            headerComments = leadingHeaderComments
        )
    }

    internal fun extractRepoUpdatedText(headerComments: List<String>): String? {
        if (headerComments.isEmpty()) return null
        val updateKeywords = listOf(
            "обнов", "update", "updated", "last", "date", "time", "timestamp",
            "generated", "актуаль", "дата", "время", "sync", "синхр"
        )

        val prioritized = headerComments.sortedByDescending { comment ->
            val lower = comment.lowercase()
            if (updateKeywords.any { lower.contains(it) }) 1 else 0
        }

        for (comment in prioritized) {
            val extracted = extractDateTimeOnly(comment)
            if (extracted != null) return extracted
        }
        return null
    }

    internal fun extractDateTimeOnly(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null

        val isoRegex = Regex(
            """\b(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})(?:[T,\s]+(?:at\s+|в\s+)?(\d{1,2}:\d{2}(?::\d{2})?))?"""
        )
        isoRegex.find(trimmed)?.let { match ->
            val year = match.groupValues[1]
            val month = match.groupValues[2].padStart(2, '0')
            val day = match.groupValues[3].padStart(2, '0')
            val time = match.groupValues[4].takeIf { it.isNotBlank() }?.let { normalizeTime(it) }
            return if (time != null) "$day.$month.$year $time" else "$day.$month.$year"
        }

        val dmyRegex = Regex(
            """\b(\d{1,2})[./-](\d{1,2})[./-](\d{2,4})(?:[,\s]+(?:at\s+|в\s+)?(\d{1,2}:\d{2}(?::\d{2})?))?"""
        )
        dmyRegex.find(trimmed)?.let { match ->
            val day = match.groupValues[1].padStart(2, '0')
            val month = match.groupValues[2].padStart(2, '0')
            val rawYear = match.groupValues[3]
            val year = if (rawYear.length == 2) "20$rawYear" else rawYear
            val time = match.groupValues[4].takeIf { it.isNotBlank() }?.let { normalizeTime(it) }
            return if (time != null) "$day.$month.$year $time" else "$day.$month.$year"
        }

        val timeOnlyRegex = Regex("""\b(\d{1,2}:\d{2}(?::\d{2})?)\b""")
        timeOnlyRegex.find(trimmed)?.let { match ->
            return normalizeTime(match.groupValues[1])
        }

        return null
    }

    private fun normalizeTime(rawTime: String): String {
        val parts = rawTime.split(':')
        if (parts.size < 2) return rawTime
        val hh = parts[0].padStart(2, '0')
        val mm = parts[1].padStart(2, '0')
        return if (parts.size >= 3) {
            val ss = parts[2].padStart(2, '0')
            "$hh:$mm:$ss"
        } else {
            "$hh:$mm"
        }
    }

    private fun cleanHeaderComment(rawLine: String): String {
        val stripped = rawLine.trimStart('#', '/', ' ').trim()
        if (stripped.isEmpty()) return ""
        if (stripped.startsWith("profile-title:", ignoreCase = true)) {
            val value = stripped.substringAfter(':').trim()
            if (value.startsWith("base64:", ignoreCase = true)) {
                val b64 = value.substringAfter(':').trim()
                val decoded = runCatching { decodeBase64Flexible(b64) }.getOrNull()?.trim()
                if (!decoded.isNullOrBlank()) return decoded
            }
            return value
        }
        return stripped
    }

    internal fun prepareTextPayload(rawText: String): String {
        val trimmed = rawText.trimStart('\uFEFF').trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("{") ||
            trimmed.startsWith("[") ||
            trimmed.contains("://") ||
            trimmed.lines().any { it.trim().startsWith("#") }
        ) {
            return trimmed
        }
        return runCatching {
            val decoded = decodeBase64Flexible(trimmed).trimStart('\uFEFF').trim()
            if (decoded.contains("://") || decoded.startsWith("{") || decoded.startsWith("[")) {
                decoded
            } else {
                trimmed
            }
        }.getOrDefault(trimmed)
    }

    fun parseLine(rawLine: String): ServerConfig {
        val results = parseLineMulti(rawLine)
        return results.firstOrNull()
            ?: throw IllegalArgumentException("В ссылке Happ отсутствуют конфигурации серверов")
    }

    fun parseLineMulti(rawLine: String): List<ServerConfig> {
        val line = rawLine.trim()
        if (line.startsWith("{") || line.startsWith("[")) {
            return parseJsonConfigs(line)
        }
        val schemeIdx = line.indexOf("://")
        if (schemeIdx <= 0) {
            throw IllegalArgumentException("Отсутствует схема протокола (ожидается vless://, vmess://, trojan://, hy2://, ss://, happ:// и др.)")
        }
        val scheme = line.substring(0, schemeIdx).lowercase()
        return when (scheme) {
            "vless" -> listOf(parseVless(line))
            "hy2", "hysteria2" -> listOf(parseHysteria2(line))
            "vmess" -> listOf(parseVmess(line))
            "trojan" -> listOf(parseTrojan(line))
            "ss" -> listOf(parseShadowsocks(line))
            "wg", "wireguard" -> listOf(parseWireGuard(line))
            "socks", "socks5", "socks4" -> listOf(parseSocks(line))
            "http", "https" -> listOf(parseHttp(line, isHttps = scheme == "https"))
            "happ" -> parseHappUri(line)
            else -> throw IllegalArgumentException("Неподдерживаемый протокол: $scheme")
        }
    }

    private fun parseVless(rawUri: String): ServerConfig {
        val parsed = splitStandardUri(rawUri, defaultPort = 443)
        if (parsed.userInfo.isBlank()) {
            throw IllegalArgumentException("В ссылке VLESS отсутствует UUID")
        }
        val params = parsed.queryParams
        val security = params["security"]?.trim()?.lowercase()?.ifBlank { "none" } ?: "none"
        val rawNetwork = (params["type"] ?: params["net"])?.trim()?.lowercase()?.ifBlank { "tcp" } ?: "tcp"
        val network = when (rawNetwork) {
            "splithttp" -> "xhttp"
            "raw" -> "tcp"
            else -> rawNetwork
        }
        val pbk = params["pbk"].orEmpty().trim()
        if (security == "reality" && pbk.isBlank()) {
            throw IllegalArgumentException("В ссылке VLESS Reality отсутствует публичный ключ (pbk)")
        }

        val name = parsed.fragment.ifBlank { "${parsed.host}:${parsed.port}" }
        val sni = sanitizeSni(params["sni"] ?: params["serverName"] ?: "", fallback = "")
        val hostHeader = params["host"].orEmpty().trim()
        val grpcMode = params["mode"].orEmpty().trim()
        return ServerConfig(
            id = stableId(rawUri),
            name = name,
            protocol = VpnProtocol.VLESS,
            host = parsed.host,
            port = parsed.port,
            rawUri = rawUri,
            credential = parsed.userInfo.trim(),
            network = network,
            security = security,
            sni = sni,
            alpn = parseCommaList(params["alpn"]),
            fingerprint = params["fp"].orEmpty().trim(),
            encryption = params["encryption"]?.trim()?.ifBlank { "none" } ?: "none",
            flow = params["flow"].orEmpty().trim(),
            realityPublicKey = pbk,
            realityShortId = params["sid"].orEmpty().trim(),
            realitySpiderX = params["spx"].orEmpty().trim(),
            path = params["path"].orEmpty().trim(),
            hostHeader = hostHeader,
            xhttpMode = if (network == "xhttp") grpcMode else "",
            xhttpExtra = params["extra"].orEmpty().trim(),
            grpcServiceName = params["serviceName"].orEmpty().trim(),
            grpcMultiMode = network == "grpc" && grpcMode.equals("multi", ignoreCase = true),
            headerType = params["headerType"]?.trim()?.lowercase()?.ifBlank { "none" } ?: "none"
        )
    }

    private fun parseTrojan(rawUri: String): ServerConfig {
        val parsed = splitStandardUri(rawUri, defaultPort = 443)
        if (parsed.userInfo.isBlank()) {
            throw IllegalArgumentException("В ссылке Trojan отсутствует пароль")
        }
        val params = parsed.queryParams
        val security = params["security"]?.trim()?.lowercase()?.ifBlank { "tls" } ?: "tls"
        val rawNetwork = (params["type"] ?: params["net"])?.trim()?.lowercase()?.ifBlank { "tcp" } ?: "tcp"
        val network = when (rawNetwork) {
            "splithttp" -> "xhttp"
            "raw" -> "tcp"
            else -> rawNetwork
        }
        val name = parsed.fragment.ifBlank { "${parsed.host}:${parsed.port}" }
        val grpcMode = params["mode"].orEmpty().trim()

        return ServerConfig(
            id = stableId(rawUri),
            name = name,
            protocol = VpnProtocol.TROJAN,
            host = parsed.host,
            port = parsed.port,
            rawUri = rawUri,
            credential = parsed.userInfo,
            network = network,
            security = security,
            sni = sanitizeSni(params["sni"] ?: params["peer"] ?: parsed.host, fallback = parsed.host),
            alpn = parseCommaList(params["alpn"]),
            fingerprint = params["fp"].orEmpty().trim(),
            flow = params["flow"].orEmpty().trim(),
            realityPublicKey = params["pbk"].orEmpty().trim(),
            realityShortId = params["sid"].orEmpty().trim(),
            realitySpiderX = params["spx"].orEmpty().trim(),
            path = params["path"].orEmpty().trim(),
            hostHeader = params["host"].orEmpty().trim(),
            xhttpMode = if (network == "xhttp") grpcMode else "",
            xhttpExtra = params["extra"].orEmpty().trim(),
            grpcServiceName = params["serviceName"].orEmpty().trim(),
            grpcMultiMode = network == "grpc" && grpcMode.equals("multi", ignoreCase = true),
            headerType = params["headerType"]?.trim()?.lowercase()?.ifBlank { "none" } ?: "none"
        )
    }

    private fun parseHysteria2(rawUri: String): ServerConfig {
        val parsed = splitStandardUri(rawUri, defaultPort = 443)
        if (parsed.userInfo.isBlank()) {
            throw IllegalArgumentException("В ссылке Hysteria2 отсутствует пароль аутентификации")
        }
        val params = parsed.queryParams
        val name = parsed.fragment.ifBlank { "${parsed.host}:${parsed.port}" }
        val obfs = params["obfs"].orEmpty().trim()
        val obfsPassword = params["obfs-password"].orEmpty()
        if (obfs.isNotBlank() && !obfs.equals("none", ignoreCase = true) && obfsPassword.isBlank()) {
            throw IllegalArgumentException("Для обфускации Hysteria2 obfs=$obfs требуется параметр obfs-password")
        }

        return ServerConfig(
            id = stableId(rawUri),
            name = name,
            protocol = VpnProtocol.HYSTERIA2,
            host = parsed.host,
            port = parsed.port,
            rawUri = rawUri,
            credential = parsed.userInfo,
            network = "hysteria",
            security = "tls",
            sni = sanitizeSni(params["sni"].orEmpty(), fallback = parsed.host),
            alpn = parseCommaList(params["alpn"]).ifEmpty { listOf("h3") },
            obfsType = if (obfs.equals("none", ignoreCase = true)) "" else obfs,
            obfsPassword = obfsPassword,
            portHopping = params["mport"].orEmpty().trim(),
            upMbps = params["upmbps"]?.filter { it.isDigit() }?.toIntOrNull() ?: 0,
            downMbps = params["downmbps"]?.filter { it.isDigit() }?.toIntOrNull() ?: 0,
            pinSha256 = params["pinSHA256"].orEmpty().trim()
        )
    }

    private fun parseVmess(rawUri: String): ServerConfig {
        val afterScheme = rawUri.substring("vmess://".length)
        val hashIndex = afterScheme.indexOf('#')
        val encodedPart = if (hashIndex >= 0) afterScheme.substring(0, hashIndex) else afterScheme
        val fragmentName = if (hashIndex >= 0) decodeUrlComponent(afterScheme.substring(hashIndex + 1)) else ""

        if (encodedPart.isBlank()) {
            throw IllegalArgumentException("Пустое содержимое ссылки VMess")
        }

        val json = decodeVmessJson(encodedPart.trim())

        val host = json.optCleanString("add")
        if (host.isEmpty()) {
            throw IllegalArgumentException("В конфиге VMess отсутствует адрес сервера (add)")
        }

        val portRaw = json.optCleanString("port")
        val port = portRaw.toIntOrNull()
            ?: throw IllegalArgumentException("В конфиге VMess указан неверный порт: «$portRaw»")
        if (port !in 1..65535) {
            throw IllegalArgumentException("Порт VMess вне допустимого диапазона: $port")
        }

        val uuid = json.optCleanString("id")
        if (uuid.isEmpty()) {
            throw IllegalArgumentException("В конфиге VMess отсутствует UUID (id)")
        }

        val psName = json.optCleanString("ps")
        val name = fragmentName.ifBlank { psName.ifBlank { "$host:$port" } }
        val rawNetwork = json.optCleanString("net", "tcp").lowercase().ifBlank { "tcp" }
        val network = when (rawNetwork) {
            "splithttp" -> "xhttp"
            "raw" -> "tcp"
            else -> rawNetwork
        }
        val tls = json.optCleanString("tls").lowercase()
        val security = if (tls == "tls" || tls == "reality") tls else "none"
        val hostField = json.optCleanString("host")
        val rawSni = json.optCleanString("sni").ifBlank {
            if (security == "tls") hostField else ""
        }
        val sni = sanitizeSni(rawSni, fallback = if (security == "tls") host else "")
        val alpn = parseCommaList(json.optCleanString("alpn"))
        val aid = json.optCleanString("aid").toIntOrNull() ?: 0
        val cipher = json.optCleanString("scy", "auto").ifBlank { "auto" }
        val typeField = json.optCleanString("type", "none").lowercase().ifBlank { "none" }
        val pathField = json.optCleanString("path")

        return ServerConfig(
            id = stableId(rawUri),
            name = name,
            protocol = VpnProtocol.VMESS,
            host = host,
            port = port,
            rawUri = rawUri,
            credential = uuid,
            network = network,
            security = security,
            sni = sni,
            alpn = alpn,
            fingerprint = json.optCleanString("fp"),
            path = pathField,
            hostHeader = hostField,
            grpcServiceName = if (network == "grpc") pathField else "",
            grpcMultiMode = network == "grpc" && typeField == "multi",
            alterId = aid,
            cipher = cipher,
            headerType = typeField
        )
    }

    private fun parseShadowsocks(rawUri: String): ServerConfig {
        val remainder = rawUri.substring("ss://".length)
        val hashIdx = remainder.indexOf('#')
        val withoutFragment = if (hashIdx >= 0) remainder.substring(0, hashIdx) else remainder
        val fragment = if (hashIdx >= 0) decodeUrlComponent(remainder.substring(hashIdx + 1)).trim() else ""

        val queryIdx = withoutFragment.indexOf('?')
        val authorityAndPath = if (queryIdx >= 0) withoutFragment.substring(0, queryIdx) else withoutFragment
        val queryString = if (queryIdx >= 0) withoutFragment.substring(queryIdx + 1) else ""
        val slashIdx = authorityAndPath.indexOf('/')
        val authorityPart = if (slashIdx >= 0) authorityAndPath.substring(0, slashIdx) else authorityAndPath
        val params = parseQueryParams(queryString)

        val methodAndPassword: String
        val hostPortStr: String

        val atIdx = authorityPart.lastIndexOf('@')
        if (atIdx >= 0) {
            val rawUserInfo = decodeUrlComponent(authorityPart.substring(0, atIdx)).trim()
            hostPortStr = authorityPart.substring(atIdx + 1)
            methodAndPassword = resolveSsUserInfo(rawUserInfo)
        } else {
            val decodedLegacy = runCatching { decodeBase64Flexible(authorityPart.trim()) }
                .getOrElse { throw IllegalArgumentException("Некорректная ссылка Shadowsocks") }
            val legacyAt = decodedLegacy.lastIndexOf('@')
            if (legacyAt <= 0) {
                throw IllegalArgumentException("В ссылке Shadowsocks отсутствует метод шифрования или адрес сервера")
            }
            methodAndPassword = decodedLegacy.substring(0, legacyAt)
            hostPortStr = decodedLegacy.substring(legacyAt + 1)
        }

        val colonIdx = methodAndPassword.indexOf(':')
        if (colonIdx <= 0) {
            throw IllegalArgumentException("В ссылке Shadowsocks отсутствует метод шифрования или пароль")
        }
        val method = methodAndPassword.substring(0, colonIdx).trim()
        val password = methodAndPassword.substring(colonIdx + 1)
        if (method.isEmpty() || password.isEmpty()) {
            throw IllegalArgumentException("Пустой метод шифрования или пароль Shadowsocks")
        }
        if (!com.example.xray.XrayConfigBuilder.isSupportedShadowsocksCipher(method)) {
            throw IllegalArgumentException("Неподдерживаемый метод шифрования Shadowsocks: $method")
        }

        val (host, portStr) = parseHostPort(hostPortStr)
        if (host.isBlank()) {
            throw IllegalArgumentException("Отсутствует адрес сервера Shadowsocks")
        }
        val port = portStr?.toIntOrNull()
            ?: throw IllegalArgumentException("Некорректный порт Shadowsocks: «$portStr»")
        if (port !in 1..65535) {
            throw IllegalArgumentException("Порт Shadowsocks вне допустимого диапазона: $port")
        }

        var network = (params["type"] ?: params["net"])?.trim()?.lowercase()?.ifBlank { "tcp" } ?: "tcp"
        var security = params["security"]?.trim()?.lowercase()?.ifBlank { "none" } ?: "none"
        var path = params["path"].orEmpty().trim()
        var hostHeader = params["host"].orEmpty().trim()
        var sni = sanitizeSni(params["sni"].orEmpty(), fallback = "")

        val pluginRaw = params["plugin"].orEmpty()
        if (pluginRaw.contains("v2ray-plugin", ignoreCase = true) ||
            pluginRaw.contains("xray-plugin", ignoreCase = true)
        ) {
            val pluginOpts = pluginRaw.split(';').drop(1)
            for (opt in pluginOpts) {
                val eq = opt.indexOf('=')
                if (eq > 0) {
                    val k = opt.substring(0, eq).trim().lowercase()
                    val v = opt.substring(eq + 1).trim()
                    when (k) {
                        "mode" -> if (v.equals("websocket", ignoreCase = true)) network = "ws" else if (v.equals("grpc", ignoreCase = true)) network = "grpc"
                        "host" -> if (hostHeader.isBlank()) hostHeader = v
                        "path" -> if (path.isBlank()) path = v
                        "sni" -> if (sni.isBlank()) sni = sanitizeSni(v, fallback = "")
                    }
                } else if (opt.trim().equals("tls", ignoreCase = true)) {
                    security = "tls"
                }
            }
            if (network == "tcp") network = "ws"
        }

        val name = fragment.ifBlank { "$host:$port" }
        return ServerConfig(
            id = stableId(rawUri),
            name = name,
            protocol = VpnProtocol.SHADOWSOCKS,
            host = host,
            port = port,
            rawUri = rawUri,
            credential = password,
            network = network,
            security = security,
            sni = sni,
            path = path,
            hostHeader = hostHeader,
            cipher = method
        )
    }

    private fun resolveSsUserInfo(rawUserInfo: String): String {
        if (rawUserInfo.contains(':')) {
            val maybeMethod = rawUserInfo.substringBefore(':').trim().lowercase()
            if (maybeMethod.matches(Regex("[a-z0-9-]+")) &&
                (maybeMethod.startsWith("2022-") || maybeMethod.startsWith("aes-") ||
                    maybeMethod.startsWith("chacha20") || maybeMethod.startsWith("rc4") ||
                    maybeMethod == "none" || maybeMethod == "plain")
            ) {
                return rawUserInfo
            }
        }
        val decoded = runCatching { decodeBase64Flexible(rawUserInfo) }.getOrNull()
        if (!decoded.isNullOrBlank() && decoded.contains(':')) {
            val decodedMethod = decoded.substringBefore(':').trim()
            if (decodedMethod.matches(Regex("[a-zA-Z0-9-]+"))) {
                return decoded
            }
        }
        return rawUserInfo
    }

    private fun parseWireGuard(rawUri: String): ServerConfig {
        val parsed = splitStandardUri(rawUri, defaultPort = 51820)
        val privateKey = parsed.userInfo.trim()
        if (privateKey.isBlank()) {
            throw IllegalArgumentException("В ссылке WireGuard отсутствует приватный ключ")
        }
        val params = parsed.queryParams.mapKeys { it.key.lowercase() }
        val publicKey = (params["publickey"] ?: params["pbk"] ?: "").trim()
        if (publicKey.isBlank()) {
            throw IllegalArgumentException("В ссылке WireGuard отсутствует публичный ключ сервера (publickey)")
        }
        val psk = (params["presharedkey"] ?: params["psk"] ?: "").trim()
        val addresses = parseCommaList(params["address"] ?: params["ip"])
            .ifEmpty { listOf("10.0.0.2/32") }
        val reserved = parseCommaList(params["reserved"])
            .mapNotNull { it.toIntOrNull()?.coerceIn(0, 255) }
            .take(3)
        val mtu = params["mtu"]?.toIntOrNull()?.takeIf { it in 576..65535 } ?: 1420
        val name = parsed.fragment.ifBlank { "${parsed.host}:${parsed.port}" }

        return ServerConfig(
            id = stableId(rawUri),
            name = name,
            protocol = VpnProtocol.WIREGUARD,
            host = parsed.host,
            port = parsed.port,
            rawUri = rawUri,
            credential = privateKey,
            network = "wireguard",
            security = "none",
            wgPublicKey = publicKey,
            wgPreSharedKey = psk,
            wgLocalAddresses = addresses,
            wgReserved = reserved,
            wgMtu = mtu
        )
    }

    private fun parseSocks(rawUri: String): ServerConfig {
        val schemeEnd = rawUri.indexOf("://")
        val remainder = rawUri.substring(schemeEnd + 3)
        val hashIdx = remainder.indexOf('#')
        val withoutFragment = if (hashIdx >= 0) remainder.substring(0, hashIdx) else remainder
        val fragment = if (hashIdx >= 0) decodeUrlComponent(remainder.substring(hashIdx + 1)).trim() else ""
        val queryIdx = withoutFragment.indexOf('?')
        val authorityAndPath = if (queryIdx >= 0) withoutFragment.substring(0, queryIdx) else withoutFragment
        val queryString = if (queryIdx >= 0) withoutFragment.substring(queryIdx + 1) else ""
        val authority = authorityAndPath.substringBefore('/')

        val normalizedAuthority = if (!authority.contains('@') && !authority.contains(':')) {
            val decoded = runCatching { decodeBase64Flexible(authority.trim()) }.getOrNull()
            if (!decoded.isNullOrBlank() && decoded.contains(':')) decoded else authority
        } else {
            authority
        }

        val atIdx = normalizedAuthority.lastIndexOf('@')
        val userInfo = if (atIdx >= 0) decodeUrlComponent(normalizedAuthority.substring(0, atIdx)) else ""
        val hostPort = if (atIdx >= 0) normalizedAuthority.substring(atIdx + 1) else normalizedAuthority
        val (host, portStr) = parseHostPort(hostPort)
        if (host.isBlank()) {
            throw IllegalArgumentException("Отсутствует адрес SOCKS-сервера")
        }
        val port = portStr?.toIntOrNull() ?: 1080
        if (port !in 1..65535) {
            throw IllegalArgumentException("Порт SOCKS вне допустимого диапазона: $port")
        }

        val decodedUserInfo = if (userInfo.isNotBlank() && !userInfo.contains(':')) {
            runCatching { decodeBase64Flexible(userInfo) }.getOrNull()?.takeIf { it.contains(':') } ?: userInfo
        } else {
            userInfo
        }
        val username = if (decodedUserInfo.contains(':')) decodedUserInfo.substringBefore(':') else decodedUserInfo
        val password = if (decodedUserInfo.contains(':')) decodedUserInfo.substringAfter(':') else ""
        val params = parseQueryParams(queryString)
        val security = params["security"]?.trim()?.lowercase()?.ifBlank { "none" } ?: "none"
        val sni = sanitizeSni(params["sni"].orEmpty(), fallback = if (security == "tls") host else "")
        val name = fragment.ifBlank { "$host:$port" }

        return ServerConfig(
            id = stableId(rawUri),
            name = name,
            protocol = VpnProtocol.SOCKS,
            host = host,
            port = port,
            rawUri = rawUri,
            credential = password,
            network = "tcp",
            security = security,
            sni = sni,
            username = username
        )
    }

    private fun parseHttp(rawUri: String, isHttps: Boolean): ServerConfig {
        val parsed = splitStandardUri(rawUri, defaultPort = if (isHttps) 443 else 8080)
        val params = parsed.queryParams
        val userInfo = parsed.userInfo
        val username = if (userInfo.contains(':')) userInfo.substringBefore(':') else userInfo
        val password = if (userInfo.contains(':')) userInfo.substringAfter(':') else ""
        val security = if (isHttps) "tls" else (params["security"]?.trim()?.lowercase()?.ifBlank { "none" } ?: "none")
        val sni = sanitizeSni(params["sni"].orEmpty(), fallback = if (security == "tls") parsed.host else "")
        val name = parsed.fragment.ifBlank { "${parsed.host}:${parsed.port}" }

        return ServerConfig(
            id = stableId(rawUri),
            name = name,
            protocol = VpnProtocol.HTTP,
            host = parsed.host,
            port = parsed.port,
            rawUri = rawUri,
            credential = password,
            network = "tcp",
            security = security,
            sni = sni,
            username = username
        )
    }

    internal fun unwrapHappSubscriptionUrl(rawLine: String): String? {
        val trimmed = rawLine.trim()
        if (!trimmed.startsWith("happ://", ignoreCase = true)) return null
        val afterScheme = trimmed.substring("happ://".length).trim()
        val lower = afterScheme.lowercase()
        if (lower.startsWith("crypt") || lower.startsWith("routing")) return null

        val strippedAction = stripHappActionPrefix(afterScheme)
        val candidates = buildHappPayloadCandidates(strippedAction)
        for (candidate in candidates) {
            val clean = candidate.trim()
            if ((clean.startsWith("https://", ignoreCase = true) ||
                    clean.startsWith("http://", ignoreCase = true)) &&
                !clean.substringAfter("://").substringBefore('/').contains('@')
            ) {
                return clean.substringBefore('#').trim()
            }
        }
        return null
    }

    private fun stripHappActionPrefix(afterScheme: String): String {
        val prefixes = listOf("add/", "sub/", "import/", "onadd/")
        for (prefix in prefixes) {
            if (afterScheme.startsWith(prefix, ignoreCase = true)) {
                return afterScheme.substring(prefix.length).trim()
            }
        }
        return afterScheme.trim()
    }

    private fun buildHappPayloadCandidates(rawPayload: String): List<String> {
        val list = linkedSetOf<String>()
        val direct = rawPayload.trim()
        if (direct.isNotEmpty()) list.add(direct)

        val urlDecoded = decodeUrlComponent(direct).trim()
        if (urlDecoded.isNotEmpty()) list.add(urlDecoded)

        if (direct.contains('%')) {
            runCatching { URLDecoder.decode(direct, StandardCharsets.UTF_8.name()).trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?.let { list.add(it) }
        }

        val withoutTrailingFragment = direct.substringBefore('#').trim()
        if (withoutTrailingFragment.isNotEmpty() && withoutTrailingFragment != direct) {
            list.add(withoutTrailingFragment)
            val fragDecoded = decodeUrlComponent(withoutTrailingFragment).trim()
            if (fragDecoded.isNotEmpty()) list.add(fragDecoded)
            if (withoutTrailingFragment.contains('%')) {
                runCatching {
                    URLDecoder.decode(withoutTrailingFragment, StandardCharsets.UTF_8.name()).trim()
                }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { list.add(it) }
            }
        }

        val currentSnapshot = list.toList()
        for (item in currentSnapshot) {
            if (!item.contains("://") && !item.startsWith("{") && !item.startsWith("[")) {
                runCatching { decodeBase64Flexible(item).trimStart('\uFEFF').trim() }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { list.add(it) }
            }
        }
        return list.toList()
    }

    private fun parseHappUri(rawUri: String): List<ServerConfig> {
        val afterScheme = rawUri.substring("happ://".length).trim()
        if (afterScheme.isEmpty()) {
            throw IllegalArgumentException("Пустая ссылка Happ")
        }
        val lower = afterScheme.lowercase()
        if (lower.startsWith("routing/") || lower == "routing") {
            return emptyList()
        }
        if (lower.startsWith("crypt")) {
            val variant = afterScheme.substringBefore('/').take(12)
            throw IllegalArgumentException("Зашифрованная ссылка Happ ($variant) требует закрытого ключа клиента Happ")
        }

        val isSubAction = lower.startsWith("sub/")
        val actionPayload = stripHappActionPrefix(afterScheme)
        val fallbackRemark = if (!actionPayload.contains("://")) {
            val hashIdx = actionPayload.indexOf('#')
            if (hashIdx >= 0) decodeUrlComponent(actionPayload.substring(hashIdx + 1)).trim() else ""
        } else {
            ""
        }

        val candidates = buildHappPayloadCandidates(actionPayload)
        for (candidate in candidates) {
            val trimmed = candidate.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                val parsed = runCatching { parseJsonConfigs(trimmed, fallbackRemark) }.getOrNull()
                if (!parsed.isNullOrEmpty()) return parsed
            }
            val candidateLower = trimmed.lowercase()
            if ((candidateLower.startsWith("https://") || candidateLower.startsWith("http://")) &&
                (isSubAction || !trimmed.substringAfter("://").substringBefore('/').contains('@'))
            ) {
                throw IllegalArgumentException("Ссылка подписки Happ требует загрузки по URL: $trimmed")
            }
            if (trimmed.contains("://") && !candidateLower.startsWith("happ://")) {
                val multiLines = trimmed.lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                if (multiLines.isNotEmpty()) {
                    val parsedList = mutableListOf<ServerConfig>()
                    for (subLine in multiLines) {
                        val subLower = subLine.lowercase()
                        if (subLower.startsWith("happ://")) continue
                        if ((subLower.startsWith("https://") || subLower.startsWith("http://")) &&
                            !subLine.substringAfter("://").substringBefore('/').contains('@')
                        ) {
                            continue
                        }
                        runCatching { parseLineMulti(subLine) }.getOrNull()?.forEach { cfg ->
                            val named = if (fallbackRemark.isNotBlank() && cfg.name == "${cfg.host}:${cfg.port}") {
                                cfg.copy(name = fallbackRemark)
                            } else {
                                cfg
                            }
                            parsedList.add(named)
                        }
                    }
                    if (parsedList.isNotEmpty()) return parsedList
                }
            }
        }

        throw IllegalArgumentException("Не удалось распознать конфигурацию Happ")
    }

    internal fun parseJsonConfigs(rawJson: String, fallbackRemark: String = ""): List<ServerConfig> {
        val parsed = runCatching { JSONTokener(rawJson.trim()).nextValue() }
            .getOrElse { throw IllegalArgumentException("Некорректный JSON конфигурации") }

        val servers = mutableListOf<ServerConfig>()
        when (parsed) {
            is JSONArray -> {
                for (i in 0 until parsed.length()) {
                    val item = parsed.optJSONObject(i) ?: continue
                    servers.addAll(parseJsonObjectConfig(item, fallbackRemark))
                }
            }
            is JSONObject -> {
                servers.addAll(parseJsonObjectConfig(parsed, fallbackRemark))
            }
            else -> throw IllegalArgumentException("Неподдерживаемый формат JSON конфигурации")
        }
        return servers
    }

    private fun parseJsonObjectConfig(obj: JSONObject, fallbackRemark: String): List<ServerConfig> {
        val topRemark = obj.optCleanString("remarks")
            .ifBlank { obj.optCleanString("ps") }
            .ifBlank { obj.optCleanString("name") }
            .ifBlank { obj.optCleanString("tag") }
            .ifBlank { fallbackRemark }

        val outbounds = obj.optJSONArray("outbounds")
        if (outbounds != null) {
            val result = mutableListOf<ServerConfig>()
            for (i in 0 until outbounds.length()) {
                val outbound = outbounds.optJSONObject(i) ?: continue
                parseXrayOutboundObject(outbound, topRemark)?.let { result.add(it) }
            }
            return result
        }

        parseXrayOutboundObject(obj, topRemark)?.let { return listOf(it) }
        return listOfNotNull(parseFlatJsonServer(obj, topRemark))
    }

    private fun parseXrayOutboundObject(outbound: JSONObject, fallbackRemark: String): ServerConfig? {
        val protocol = outbound.optCleanString("protocol").lowercase()
        if (protocol.isEmpty() || protocol in setOf("freedom", "blackhole", "dns", "loopback", "direct", "block")) {
            return null
        }

        val remark = outbound.optCleanString("remarks")
            .ifBlank { outbound.optCleanString("name") }
            .ifBlank {
                val tag = outbound.optCleanString("tag")
                if (tag.equals("proxy", ignoreCase = true) || tag.equals("out", ignoreCase = true)) {
                    ""
                } else {
                    tag
                }
            }
            .ifBlank { fallbackRemark }

        val settings = outbound.optJSONObject("settings") ?: return null
        val stream = outbound.optJSONObject("streamSettings")

        return when (protocol) {
            "vless" -> {
                val vnext = settings.optJSONArray("vnext")?.optJSONObject(0) ?: settings
                val user = vnext.optJSONArray("users")?.optJSONObject(0) ?: vnext
                val host = vnext.optCleanString("address")
                val port = vnext.optInt("port", 443)
                val uuid = user.optCleanString("id")
                if (host.isEmpty() || uuid.isEmpty() || port !in 1..65535) return null
                val params = extractStreamQueryParams(stream)
                user.optCleanString("flow").takeIf { it.isNotEmpty() }?.let { params["flow"] = it }
                user.optCleanString("encryption").takeIf { it.isNotEmpty() }?.let { params["encryption"] = it }
                val uri = buildStandardSchemeUri(
                    scheme = "vless",
                    userInfo = uuid,
                    host = host,
                    port = port,
                    params = params,
                    fragment = remark.ifBlank { "$host:$port" }
                )
                parseVless(uri)
            }
            "vmess" -> {
                val vnext = settings.optJSONArray("vnext")?.optJSONObject(0) ?: settings
                val user = vnext.optJSONArray("users")?.optJSONObject(0) ?: vnext
                val host = vnext.optCleanString("address")
                val port = vnext.optInt("port", 443)
                val uuid = user.optCleanString("id")
                if (host.isEmpty() || uuid.isEmpty() || port !in 1..65535) return null
                val streamParams = extractStreamQueryParams(stream)
                val vmessJson = JSONObject().apply {
                    put("v", "2")
                    put("ps", remark.ifBlank { "$host:$port" })
                    put("add", host)
                    put("port", port.toString())
                    put("id", uuid)
                    put("aid", user.optInt("alterId", 0).toString())
                    put("scy", user.optCleanString("security", "auto"))
                    put("net", streamParams["type"] ?: "tcp")
                    put("type", streamParams["headerType"] ?: if (streamParams["mode"] == "multi") "multi" else "none")
                    put("host", streamParams["host"].orEmpty())
                    put("path", streamParams["path"] ?: streamParams["serviceName"].orEmpty())
                    put("tls", if ((streamParams["security"] ?: "none") != "none") "tls" else "")
                    put("sni", streamParams["sni"].orEmpty())
                    put("alpn", streamParams["alpn"].orEmpty())
                    put("fp", streamParams["fp"].orEmpty())
                }
                val b64 = encodeBase64(vmessJson.toString().toByteArray(StandardCharsets.UTF_8), urlSafe = false, padding = true)
                parseVmess("vmess://$b64")
            }
            "trojan" -> {
                val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: settings
                val host = srv.optCleanString("address")
                val port = srv.optInt("port", 443)
                val password = srv.optCleanString("password")
                if (host.isEmpty() || password.isEmpty() || port !in 1..65535) return null
                val params = extractStreamQueryParams(stream)
                if (!params.containsKey("security")) params["security"] = "tls"
                val uri = buildStandardSchemeUri(
                    scheme = "trojan",
                    userInfo = password,
                    host = host,
                    port = port,
                    params = params,
                    fragment = remark.ifBlank { "$host:$port" }
                )
                parseTrojan(uri)
            }
            "shadowsocks", "ss" -> {
                val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: settings
                val host = srv.optCleanString("address")
                val port = srv.optInt("port", 8388)
                val method = srv.optCleanString("method")
                val password = srv.optCleanString("password")
                if (host.isEmpty() || method.isEmpty() || password.isEmpty() || port !in 1..65535) return null
                val credsB64 = encodeBase64("$method:$password".toByteArray(StandardCharsets.UTF_8), urlSafe = true, padding = false)
                val params = extractStreamQueryParams(stream)
                val uri = buildStandardSchemeUri(
                    scheme = "ss",
                    userInfo = credsB64,
                    host = host,
                    port = port,
                    params = params,
                    fragment = remark.ifBlank { "$host:$port" },
                    encodeUserInfo = false
                )
                parseShadowsocks(uri)
            }
            "hysteria", "hysteria2", "hy2" -> {
                val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: settings
                val host = srv.optCleanString("address").ifBlank { srv.optCleanString("server") }
                val port = srv.optInt("port", 443)
                val password = srv.optCleanString("password").ifBlank { srv.optCleanString("auth") }
                if (host.isEmpty() || password.isEmpty() || port !in 1..65535) return null
                val params = extractStreamQueryParams(stream)
                val uri = buildStandardSchemeUri(
                    scheme = "hy2",
                    userInfo = password,
                    host = host,
                    port = port,
                    params = params,
                    fragment = remark.ifBlank { "$host:$port" }
                )
                parseHysteria2(uri)
            }
            "wireguard", "wg" -> {
                val secretKey = settings.optCleanString("secretKey").ifBlank { settings.optCleanString("privateKey") }
                val peer = settings.optJSONArray("peers")?.optJSONObject(0)
                val endpoint = peer?.optCleanString("endpoint").orEmpty()
                val publicKey = peer?.optCleanString("publicKey").orEmpty()
                if (secretKey.isEmpty() || endpoint.isEmpty() || publicKey.isEmpty()) return null
                val (host, portStr) = parseHostPort(endpoint)
                val port = portStr?.toIntOrNull()?.takeIf { it in 1..65535 } ?: 51820
                val params = LinkedHashMap<String, String>()
                params["publickey"] = publicKey
                peer?.optCleanString("preSharedKey")?.takeIf { it.isNotEmpty() }?.let { params["psk"] = it }
                val addrsArr = settings.optJSONArray("address")
                if (addrsArr != null && addrsArr.length() > 0) {
                    val addrs = (0 until addrsArr.length()).mapNotNull { i ->
                        addrsArr.optString(i).trim().takeIf { it.isNotEmpty() }
                    }
                    if (addrs.isNotEmpty()) params["address"] = addrs.joinToString(",")
                }
                val mtu = settings.optInt("mtu", 0)
                if (mtu in 576..65535) params["mtu"] = mtu.toString()
                val uri = buildStandardSchemeUri(
                    scheme = "wireguard",
                    userInfo = secretKey,
                    host = host,
                    port = port,
                    params = params,
                    fragment = remark.ifBlank { "$host:$port" }
                )
                parseWireGuard(uri)
            }
            "socks", "socks5" -> {
                val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: settings
                val host = srv.optCleanString("address")
                val port = srv.optInt("port", 1080)
                if (host.isEmpty() || port !in 1..65535) return null
                val user = srv.optJSONArray("users")?.optJSONObject(0) ?: srv
                val username = user.optCleanString("user")
                val password = user.optCleanString("pass")
                val userInfo = if (username.isNotEmpty() || password.isNotEmpty()) "$username:$password" else ""
                val params = extractStreamQueryParams(stream)
                val uri = buildStandardSchemeUri(
                    scheme = "socks",
                    userInfo = userInfo,
                    host = host,
                    port = port,
                    params = params,
                    fragment = remark.ifBlank { "$host:$port" }
                )
                parseSocks(uri)
            }
            "http" -> {
                val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: settings
                val host = srv.optCleanString("address")
                val port = srv.optInt("port", 8080)
                if (host.isEmpty() || port !in 1..65535) return null
                val user = srv.optJSONArray("users")?.optJSONObject(0) ?: srv
                val username = user.optCleanString("user")
                val password = user.optCleanString("pass")
                val userInfo = if (username.isNotEmpty() || password.isNotEmpty()) "$username:$password" else ""
                val params = extractStreamQueryParams(stream)
                val isTls = params["security"] == "tls"
                val uri = buildStandardSchemeUri(
                    scheme = if (isTls) "https" else "http",
                    userInfo = userInfo,
                    host = host,
                    port = port,
                    params = params,
                    fragment = remark.ifBlank { "$host:$port" }
                )
                parseHttp(uri, isHttps = isTls)
            }
            else -> null
        }
    }

    private fun parseFlatJsonServer(obj: JSONObject, fallbackRemark: String): ServerConfig? {
        if (obj.has("add") && obj.has("id") && obj.has("port")) {
            val raw = obj.toString()
            val b64 = encodeBase64(raw.toByteArray(StandardCharsets.UTF_8), urlSafe = false, padding = true)
            return runCatching { parseVmess("vmess://$b64") }.getOrNull()
        }
        val rawLink = obj.optCleanString("uri").ifBlank { obj.optCleanString("link") }
        if (rawLink.contains("://") && !rawLink.startsWith("happ://", ignoreCase = true)) {
            return runCatching { parseLine(rawLink) }.getOrNull()
        }
        val host = obj.optCleanString("address")
            .ifBlank { obj.optCleanString("server") }
            .ifBlank { obj.optCleanString("host") }
        val port = obj.optCleanString("port").toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        val proto = obj.optCleanString("protocol").ifBlank { obj.optCleanString("type") }.lowercase()
        val remark = obj.optCleanString("remarks")
            .ifBlank { obj.optCleanString("name") }
            .ifBlank { fallbackRemark }
            .ifBlank { "$host:$port" }
        val params = LinkedHashMap<String, String>()
        obj.optCleanString("network").ifBlank { obj.optCleanString("net") }
            .takeIf { it.isNotEmpty() }?.let { params["type"] = it }
        obj.optCleanString("security").ifBlank { obj.optCleanString("tls") }
            .takeIf { it.isNotEmpty() }?.let { params["security"] = it }
        obj.optCleanString("sni").takeIf { it.isNotEmpty() }?.let { params["sni"] = it }
        obj.optCleanString("fp").ifBlank { obj.optCleanString("fingerprint") }
            .takeIf { it.isNotEmpty() }?.let { params["fp"] = it }
        obj.optCleanString("pbk").ifBlank { obj.optCleanString("publicKey") }
            .takeIf { it.isNotEmpty() }?.let { params["pbk"] = it }
        obj.optCleanString("sid").ifBlank { obj.optCleanString("shortId") }
            .takeIf { it.isNotEmpty() }?.let { params["sid"] = it }
        obj.optCleanString("flow").takeIf { it.isNotEmpty() }?.let { params["flow"] = it }
        obj.optCleanString("path").takeIf { it.isNotEmpty() }?.let { params["path"] = it }
        obj.optCleanString("hostHeader").takeIf { it.isNotEmpty() }?.let { params["host"] = it }

        return when (proto) {
            "vless" -> {
                val uuid = obj.optCleanString("id").ifBlank { obj.optCleanString("uuid") }
                if (uuid.isEmpty()) return null
                parseVless(buildStandardSchemeUri("vless", uuid, host, port, params, remark))
            }
            "trojan" -> {
                val pass = obj.optCleanString("password")
                if (pass.isEmpty()) return null
                parseTrojan(buildStandardSchemeUri("trojan", pass, host, port, params, remark))
            }
            "hysteria2", "hy2" -> {
                val pass = obj.optCleanString("password").ifBlank { obj.optCleanString("auth") }
                if (pass.isEmpty()) return null
                parseHysteria2(buildStandardSchemeUri("hy2", pass, host, port, params, remark))
            }
            "shadowsocks", "ss" -> {
                val method = obj.optCleanString("method").ifBlank { obj.optCleanString("cipher") }
                val pass = obj.optCleanString("password")
                if (method.isEmpty() || pass.isEmpty()) return null
                val creds = encodeBase64("$method:$pass".toByteArray(StandardCharsets.UTF_8), urlSafe = true, padding = false)
                parseShadowsocks(buildStandardSchemeUri("ss", creds, host, port, params, remark, encodeUserInfo = false))
            }
            else -> null
        }
    }

    private fun extractStreamQueryParams(stream: JSONObject?): LinkedHashMap<String, String> {
        val params = LinkedHashMap<String, String>()
        if (stream == null) return params

        val network = stream.optCleanString("network", "tcp").lowercase()
        params["type"] = when (network) {
            "splithttp" -> "xhttp"
            "raw" -> "tcp"
            else -> network
        }
        val security = stream.optCleanString("security", "none").lowercase()
        params["security"] = security

        val secObj = when (security) {
            "reality" -> stream.optJSONObject("realitySettings")
            "tls" -> stream.optJSONObject("tlsSettings")
            else -> null
        }
        if (secObj != null) {
            secObj.optCleanString("serverName").takeIf { it.isNotEmpty() }?.let { params["sni"] = it }
            secObj.optCleanString("fingerprint").takeIf { it.isNotEmpty() }?.let { params["fp"] = it }
            secObj.optCleanString("publicKey").takeIf { it.isNotEmpty() }?.let { params["pbk"] = it }
            secObj.optCleanString("shortId").takeIf { it.isNotEmpty() }?.let { params["sid"] = it }
            secObj.optCleanString("spiderX").takeIf { it.isNotEmpty() }?.let { params["spx"] = it }
            val alpnArr = secObj.optJSONArray("alpn")
            if (alpnArr != null && alpnArr.length() > 0) {
                val alpn = (0 until alpnArr.length()).mapNotNull { i ->
                    alpnArr.optString(i).trim().takeIf { it.isNotEmpty() }
                }
                if (alpn.isNotEmpty()) params["alpn"] = alpn.joinToString(",")
            }
        }

        val wsObj = stream.optJSONObject("wsSettings")
        if (wsObj != null) {
            wsObj.optCleanString("path").takeIf { it.isNotEmpty() }?.let { params["path"] = it }
            val wsHost = wsObj.optCleanString("host").ifBlank {
                wsObj.optJSONObject("headers")?.optCleanString("Host").orEmpty()
            }
            if (wsHost.isNotEmpty()) params["host"] = wsHost
        }

        val xhttpObj = stream.optJSONObject("xhttpSettings") ?: stream.optJSONObject("splithttpSettings")
        if (xhttpObj != null) {
            xhttpObj.optCleanString("path").takeIf { it.isNotEmpty() }?.let { params["path"] = it }
            xhttpObj.optCleanString("host").takeIf { it.isNotEmpty() }?.let { params["host"] = it }
            xhttpObj.optCleanString("mode").takeIf { it.isNotEmpty() }?.let { params["mode"] = it }
        }

        val upgradeObj = stream.optJSONObject("httpupgradeSettings")
        if (upgradeObj != null) {
            upgradeObj.optCleanString("path").takeIf { it.isNotEmpty() }?.let { params["path"] = it }
            upgradeObj.optCleanString("host").takeIf { it.isNotEmpty() }?.let { params["host"] = it }
        }

        val grpcObj = stream.optJSONObject("grpcSettings")
        if (grpcObj != null) {
            grpcObj.optCleanString("serviceName").takeIf { it.isNotEmpty() }?.let { params["serviceName"] = it }
            if (grpcObj.optBoolean("multiMode", false)) {
                params["mode"] = "multi"
            }
        }

        val tcpHeader = stream.optJSONObject("tcpSettings")?.optJSONObject("header")
            ?: stream.optJSONObject("rawSettings")?.optJSONObject("header")
        if (tcpHeader != null) {
            tcpHeader.optCleanString("type").takeIf { it.isNotEmpty() }?.let { params["headerType"] = it }
        }

        return params
    }

    private fun buildStandardSchemeUri(
        scheme: String,
        userInfo: String,
        host: String,
        port: Int,
        params: Map<String, String>,
        fragment: String,
        encodeUserInfo: Boolean = true
    ): String {
        val formattedHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        val authPart = if (userInfo.isNotEmpty()) {
            val encodedUser = if (encodeUserInfo) encodeUrlComponent(userInfo) else userInfo
            "$encodedUser@"
        } else {
            ""
        }
        val query = params.entries
            .filter { it.value.isNotEmpty() }
            .joinToString("&") { (k, v) -> "${encodeUrlComponent(k)}=${encodeUrlComponent(v)}" }
        val querySuffix = if (query.isNotEmpty()) "?$query" else ""
        val fragSuffix = if (fragment.isNotBlank()) "#${encodeUrlComponent(fragment)}" else ""
        return "$scheme://$authPart$formattedHost:$port$querySuffix$fragSuffix"
    }

    private fun encodeUrlComponent(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private data class ParsedUriParts(
        val userInfo: String,
        val host: String,
        val port: Int,
        val queryParams: Map<String, String>,
        val fragment: String
    )

    private fun splitStandardUri(rawUri: String, defaultPort: Int): ParsedUriParts {
        val schemeEnd = rawUri.indexOf("://")
        val remainder = rawUri.substring(schemeEnd + 3)

        val hashIdx = remainder.indexOf('#')
        val withoutFragment = if (hashIdx >= 0) remainder.substring(0, hashIdx) else remainder
        val fragment = if (hashIdx >= 0) decodeUrlComponent(remainder.substring(hashIdx + 1)) else ""

        val queryIdx = withoutFragment.indexOf('?')
        val authorityAndPath = if (queryIdx >= 0) withoutFragment.substring(0, queryIdx) else withoutFragment
        val queryString = if (queryIdx >= 0) withoutFragment.substring(queryIdx + 1) else ""

        val slashIdx = authorityAndPath.indexOf('/')
        val authority = if (slashIdx >= 0) authorityAndPath.substring(0, slashIdx) else authorityAndPath

        val atIdx = authority.lastIndexOf('@')
        val userInfo = if (atIdx >= 0) decodeUrlComponent(authority.substring(0, atIdx)) else ""
        val hostPort = if (atIdx >= 0) authority.substring(atIdx + 1) else authority

        if (hostPort.isBlank()) {
            throw IllegalArgumentException("Отсутствует адрес сервера")
        }

        val (host, portStr) = parseHostPort(hostPort)
        if (host.isBlank()) {
            throw IllegalArgumentException("Отсутствует адрес сервера")
        }

        val port = if (portStr.isNullOrBlank()) {
            defaultPort
        } else {
            val firstPortToken = portStr.split(',', '-').first().trim()
            firstPortToken.toIntOrNull()
                ?: throw IllegalArgumentException("Некорректный порт: «$portStr»")
        }
        if (port !in 1..65535) {
            throw IllegalArgumentException("Порт вне допустимого диапазона: $port")
        }

        val queryParams = parseQueryParams(queryString)
        return ParsedUriParts(
            userInfo = userInfo,
            host = host,
            port = port,
            queryParams = queryParams,
            fragment = fragment.trim()
        )
    }

    private fun parseHostPort(hostPort: String): Pair<String, String?> {
        val trimmed = hostPort.trim()
        if (trimmed.startsWith("[")) {
            val closeBracket = trimmed.indexOf(']')
            if (closeBracket <= 1) {
                throw IllegalArgumentException("Некорректный IPv6-адрес: «$trimmed»")
            }
            val ipv6 = trimmed.substring(1, closeBracket)
            val rest = trimmed.substring(closeBracket + 1)
            val portPart = if (rest.startsWith(":")) rest.substring(1) else null
            return ipv6 to portPart
        }
        val colonIdx = trimmed.lastIndexOf(':')
        return if (colonIdx > 0) {
            val host = trimmed.substring(0, colonIdx)
            val port = trimmed.substring(colonIdx + 1)
            host to port
        } else {
            trimmed to null
        }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isBlank()) continue
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val key = decodeUrlComponent(pair.substring(0, eqIdx)).trim()
                val rawValue = decodeUrlComponent(pair.substring(eqIdx + 1)).trim()
                val cleaned = if (rawValue.equals("null", ignoreCase = true) ||
                    rawValue.equals("undefined", ignoreCase = true)
                ) {
                    ""
                } else {
                    rawValue.replace("\u0000", "")
                }
                result[key] = cleaned
            } else {
                result[decodeUrlComponent(pair).trim()] = ""
            }
        }
        return result
    }

    private fun JSONObject.optCleanString(key: String, fallback: String = ""): String {
        if (isNull(key)) return fallback
        val raw = opt(key)?.toString()?.trim().orEmpty()
        return if (raw.isEmpty() || raw.equals("null", ignoreCase = true) ||
            raw.equals("undefined", ignoreCase = true)
        ) {
            fallback
        } else {
            raw
        }
    }

    private fun decodeUrlComponent(value: String): String {
        if (value.isEmpty()) return ""
        return runCatching {
            val safe = value.replace("+", "%2B")
            URLDecoder.decode(safe, StandardCharsets.UTF_8.name())
        }.getOrDefault(value)
    }

    private const val BASE64_STD_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val BASE64_URL_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val BASE64_DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in BASE64_STD_ALPHABET.indices) this[BASE64_STD_ALPHABET[i].code] = i
        this['-'.code] = 62
        this['_'.code] = 63
    }

    private fun encodeBase64(bytes: ByteArray, urlSafe: Boolean, padding: Boolean): String {
        val alphabet = if (urlSafe) BASE64_URL_ALPHABET else BASE64_STD_ALPHABET
        val out = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i++].toInt() and 0xFF
            val hasB1 = i < bytes.size
            val b1 = if (hasB1) bytes[i++].toInt() and 0xFF else 0
            val hasB2 = i < bytes.size
            val b2 = if (hasB2) bytes[i++].toInt() and 0xFF else 0

            val triplet = (b0 shl 16) or (b1 shl 8) or b2
            out.append(alphabet[(triplet ushr 18) and 0x3F])
            out.append(alphabet[(triplet ushr 12) and 0x3F])
            if (hasB1) {
                out.append(alphabet[(triplet ushr 6) and 0x3F])
            } else if (padding) {
                out.append('=')
            }
            if (hasB2) {
                out.append(alphabet[triplet and 0x3F])
            } else if (padding) {
                out.append('=')
            }
        }
        return out.toString()
    }

    internal fun decodeVmessJson(encodedPayload: String): JSONObject {
        val rawCandidates = linkedSetOf(encodedPayload.trim())
        runCatching { decodeUrlComponent(encodedPayload.trim()) }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { rawCandidates.add(it) }

        val expandedCandidates = linkedSetOf<String>()
        for (item in rawCandidates) {
            val noWs = item.filterNot { it.isWhitespace() }
            if (noWs.isEmpty()) continue
            val noPad = noWs.trimEnd('=')
            val paddedLen = if (noPad.length % 4 == 0) noPad.length else noPad.length + (4 - noPad.length % 4)
            val padded = noPad.padEnd(paddedLen, '=')
            expandedCandidates.add(noWs)
            expandedCandidates.add(noPad)
            expandedCandidates.add(padded)
            // Explicitly try both standard (+/) and URL-safe (-_) alphabets with and without padding.
            val std = noPad.replace('-', '+').replace('_', '/')
            val url = noPad.replace('+', '-').replace('/', '_')
            expandedCandidates.add(std)
            expandedCandidates.add(std.padEnd(paddedLen, '='))
            expandedCandidates.add(url)
            expandedCandidates.add(url.padEnd(paddedLen, '='))
        }

        var anyBase64Decoded = false
        for (candidate in expandedCandidates) {
            val decoded = runCatching { decodeBase64Flexible(candidate) }.getOrNull() ?: continue
            anyBase64Decoded = true
            val cleaned = decoded
                .trimStart('\uFEFF')
                .replace("\u0000", "")
                .trim()
            val json = runCatching { JSONObject(cleaned) }.getOrNull()
            if (json != null) return json
        }

        if (!anyBase64Decoded) {
            throw IllegalArgumentException("Некорректная Base64-строка в ссылке VMess")
        }
        throw IllegalArgumentException("Содержимое VMess не является корректным JSON")
    }

    private fun decodeBase64Flexible(input: String): String {
        val cleaned = buildString(input.length) {
            for (ch in input) {
                if (!ch.isWhitespace()) append(ch)
            }
        }
        if (cleaned.isEmpty()) return ""
        val unpaddedLen = cleaned.trimEnd('=').length
        val out = ByteArray((unpaddedLen * 3) / 4)
        var outIdx = 0
        var buffer = 0
        var bits = 0
        for (i in 0 until unpaddedLen) {
            val ch = cleaned[i]
            val value = if (ch.code in 0..127) BASE64_DECODE_TABLE[ch.code] else -1
            if (value < 0) {
                throw IllegalArgumentException("Некорректный символ Base64: $ch")
            }
            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                if (outIdx < out.size) {
                    out[outIdx++] = ((buffer ushr bits) and 0xFF).toByte()
                }
            }
        }
        return String(out, 0, outIdx, StandardCharsets.UTF_8)
    }

    internal fun sanitizeSni(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fallback
        val lower = trimmed.lowercase()
        if (lower == "off" || lower == "none" || lower == "null" || lower == "undefined" ||
            lower.startsWith("http://") || lower.startsWith("https://")
        ) {
            return fallback
        }
        val candidate = trimmed.substringBefore(',').substringBefore(' ').trim()
        if (candidate.isEmpty() || candidate.any { it.code > 127 || it == '/' || it == '?' }) {
            return fallback
        }
        return candidate
    }

    private fun parseCommaList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun stableId(rawUri: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawUri.toByteArray(StandardCharsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    internal fun translateErrorToEnglish(ruMessage: String): String {
        return when (ruMessage) {
            "В JSON-конфигурации не найдено поддерживаемых серверов" ->
                "No supported servers found in JSON configuration"
            "Некорректный JSON конфигурации" ->
                "Invalid JSON configuration"
            "Некорректная ссылка конфигурации" ->
                "Invalid configuration link"
            "В ссылке Happ отсутствуют конфигурации серверов" ->
                "Happ link contains no server configurations"
            "Отсутствует схема протокола (ожидается vless://, vmess://, trojan://, hy2://, ss://, happ:// и др.)" ->
                "Missing protocol scheme (expected vless://, vmess://, trojan://, hy2://, ss://, happ://, etc.)"
            "В ссылке VLESS отсутствует UUID" ->
                "VLESS link is missing UUID"
            "В ссылке VLESS Reality отсутствует публичный ключ (pbk)" ->
                "VLESS Reality link is missing public key (pbk)"
            "В ссылке Trojan отсутствует пароль" ->
                "Trojan link is missing password"
            "В ссылке Hysteria2 отсутствует пароль аутентификации" ->
                "Hysteria2 link is missing authentication password"
            "Пустое содержимое ссылки VMess" ->
                "Empty VMess link payload"
            "Некорректная Base64-строка в ссылке VMess" ->
                "Invalid Base64 string in VMess link"
            "Содержимое VMess не является корректным JSON" ->
                "VMess payload is not valid JSON"
            "В конфиге VMess отсутствует адрес сервера (add)" ->
                "VMess config is missing server address (add)"
            "В конфиге VMess отсутствует UUID (id)" ->
                "VMess config is missing UUID (id)"
            "Некорректная ссылка Shadowsocks" ->
                "Invalid Shadowsocks link"
            "В ссылке Shadowsocks отсутствует метод шифрования или адрес сервера" ->
                "Shadowsocks link is missing cipher method or server address"
            "В ссылке Shadowsocks отсутствует метод шифрования или пароль" ->
                "Shadowsocks link is missing cipher method or password"
            "Пустой метод шифрования или пароль Shadowsocks" ->
                "Empty Shadowsocks cipher method or password"
            "Отсутствует адрес сервера Shadowsocks" ->
                "Missing Shadowsocks server address"
            "В ссылке WireGuard отсутствует приватный ключ" ->
                "WireGuard link is missing private key"
            "В ссылке WireGuard отсутствует публичный ключ сервера (publickey)" ->
                "WireGuard link is missing server public key (publickey)"
            "Отсутствует адрес SOCKS-сервера" ->
                "Missing SOCKS server address"
            "Пустая ссылка Happ" ->
                "Empty Happ link"
            "Не удалось распознать конфигурацию Happ" ->
                "Unable to recognize Happ configuration"
            "Неподдерживаемый формат JSON конфигурации" ->
                "Unsupported JSON configuration format"
            "Отсутствует адрес сервера" ->
                "Missing server address"
            else -> when {
                ruMessage.startsWith("Неподдерживаемый протокол: ") ->
                    "Unsupported protocol: ${ruMessage.removePrefix("Неподдерживаемый протокол: ")}"
                ruMessage.startsWith("Для обфускации Hysteria2 obfs=") &&
                    ruMessage.endsWith(" требуется параметр obfs-password") -> {
                    val obfs = ruMessage
                        .removePrefix("Для обфускации Hysteria2 obfs=")
                        .removeSuffix(" требуется параметр obfs-password")
                    "Hysteria2 obfuscation obfs=$obfs requires obfs-password parameter"
                }
                ruMessage.startsWith("В конфиге VMess указан неверный порт: «") &&
                    ruMessage.endsWith("»") -> {
                    val portRaw = ruMessage
                        .removePrefix("В конфиге VMess указан неверный порт: «")
                        .removeSuffix("»")
                    "Invalid port in VMess config: \"$portRaw\""
                }
                ruMessage.startsWith("Порт VMess вне допустимого диапазона: ") ->
                    "VMess port out of valid range: ${ruMessage.removePrefix("Порт VMess вне допустимого диапазона: ")}"
                ruMessage.startsWith("Некорректный порт Shadowsocks: «") &&
                    ruMessage.endsWith("»") -> {
                    val portStr = ruMessage
                        .removePrefix("Некорректный порт Shadowsocks: «")
                        .removeSuffix("»")
                    "Invalid Shadowsocks port: \"$portStr\""
                }
                ruMessage.startsWith("Порт Shadowsocks вне допустимого диапазона: ") ->
                    "Shadowsocks port out of valid range: ${ruMessage.removePrefix("Порт Shadowsocks вне допустимого диапазона: ")}"
                ruMessage.startsWith("Порт SOCKS вне допустимого диапазона: ") ->
                    "SOCKS port out of valid range: ${ruMessage.removePrefix("Порт SOCKS вне допустимого диапазона: ")}"
                ruMessage.startsWith("Зашифрованная ссылка Happ (") &&
                    ruMessage.endsWith(") требует закрытого ключа клиента Happ") -> {
                    val variant = ruMessage
                        .removePrefix("Зашифрованная ссылка Happ (")
                        .removeSuffix(") требует закрытого ключа клиента Happ")
                    "Encrypted Happ link ($variant) requires a Happ client private key"
                }
                ruMessage.startsWith("Ссылка подписки Happ требует загрузки по URL: ") ->
                    "Happ subscription link requires downloading from URL: ${ruMessage.removePrefix("Ссылка подписки Happ требует загрузки по URL: ")}"
                ruMessage.startsWith("Некорректный порт: «") &&
                    ruMessage.endsWith("»") -> {
                    val portStr = ruMessage
                        .removePrefix("Некорректный порт: «")
                        .removeSuffix("»")
                    "Invalid port: \"$portStr\""
                }
                ruMessage.startsWith("Порт вне допустимого диапазона: ") ->
                    "Port out of valid range: ${ruMessage.removePrefix("Порт вне допустимого диапазона: ")}"
                ruMessage.startsWith("Некорректный IPv6-адрес: «") &&
                    ruMessage.endsWith("»") -> {
                    val addr = ruMessage
                        .removePrefix("Некорректный IPv6-адрес: «")
                        .removeSuffix("»")
                    "Invalid IPv6 address: \"$addr\""
                }
                else -> ruMessage
            }
        }
    }
}