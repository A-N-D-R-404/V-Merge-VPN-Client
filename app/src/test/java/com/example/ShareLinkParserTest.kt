package com.example

import com.example.model.VpnProtocol
import com.example.parser.ShareLinkParser
import com.example.xray.XrayConfigBuilder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShareLinkParserTest {

    @Test
    fun `parses mixed subscription ignoring comments and collecting invalid link errors`() {
        val vmessJson = """
            {"v":"2","ps":"Germany VMess Node","add":"de.example.com","port":"443","id":"11111111-2222-3333-4444-555555555555","aid":"0","net":"ws","type":"none","host":"cdn.example.com","path":"/ws","tls":"tls","sni":"cdn.example.com"}
        """.trimIndent()
        val vmessB64 = Base64.getEncoder().encodeToString(vmessJson.toByteArray(StandardCharsets.UTF_8))

        val raw = """
            #profile-title: V-Merge
            #subscription-userinfo: upload=0; download=0; total=107374182400

            vless://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee@1.2.3.4:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome&pbk=AbCdEfGhIjKlMnOpQrStUvWxYz0123456789&sid=a1b2&spx=%2F&type=tcp#Finland%20Reality
            vless://bbbbbbbb-cccc-dddd-eeee-ffffffffffff@5.6.7.8:443?type=xhttp&flow=xtls-rprx-vision&path=%2Fxhttp-path&host=xhttp.example.com&mode=auto&security=tls&sni=xhttp.example.com#Netherlands%20XHTTP
            hy2://supersecret@9.10.11.12:8443?sni=hy2.example.com&insecure=1&obfs=salamander&obfs-password=obfspass#Finland%20HY2
            hysteria2://pass2@13.14.15.16:443?sni=hy2b.example.com#Poland%20Hysteria2
            vmess://$vmessB64
            trojan://trpass@17.18.19.20:443?security=tls&sni=trojan.example.com&type=grpc&serviceName=grpcSvc#Tokyo%20Trojan
            # trailing comment
            broken://invalid-scheme-link
            vmess://not-valid-base64!!!
            vless://missing-pbk@1.1.1.1:443?security=reality#BrokenReality
        """.trimIndent()

        val result = ShareLinkParser.parseSubscriptionText(raw)

        assertEquals(3, result.ignoredCommentCount)
        assertEquals(6, result.servers.size)
        assertEquals(3, result.errors.size)

        val reality = result.servers[0]
        assertEquals(VpnProtocol.VLESS, reality.protocol)
        assertEquals("Finland Reality", reality.name)
        assertEquals("reality", reality.security)
        assertEquals("xtls-rprx-vision", reality.flow)

        val xhttp = result.servers[1]
        assertEquals(VpnProtocol.VLESS, xhttp.protocol)
        assertEquals("Netherlands XHTTP", xhttp.name)
        assertEquals("xhttp", xhttp.network)
        assertEquals("/xhttp-path", xhttp.path)
        assertEquals("xhttp.example.com", xhttp.hostHeader)

        val hy2 = result.servers[2]
        assertEquals(VpnProtocol.HYSTERIA2, hy2.protocol)
        assertEquals("Finland HY2", hy2.name)
        assertEquals("salamander", hy2.obfsType)

        val hy2b = result.servers[3]
        assertEquals(VpnProtocol.HYSTERIA2, hy2b.protocol)
        assertEquals("Poland Hysteria2", hy2b.name)

        val vmess = result.servers[4]
        assertEquals(VpnProtocol.VMESS, vmess.protocol)
        assertEquals("Germany VMess Node", vmess.name)
        assertEquals("ws", vmess.network)

        val trojan = result.servers[5]
        assertEquals(VpnProtocol.TROJAN, trojan.protocol)
        assertEquals("Tokyo Trojan", trojan.name)
        assertEquals("grpc", trojan.network)
        assertEquals("grpcSvc", trojan.grpcServiceName)

        result.servers.forEach { server ->
            val fullJson = XrayConfigBuilder.buildFullXrayJson(server, socksPort = 10808)
            assertFalse("Config must never contain allowInsecure", fullJson.contains("allowInsecure"))

            val root = JSONObject(fullJson)
            assertEquals(10808, root.getJSONArray("inbounds").getJSONObject(0).getInt("port"))

            val outbounds = root.getJSONArray("outbounds")
            assertEquals(4, outbounds.length())
            val tags = (0 until outbounds.length()).map { outbounds.getJSONObject(it).getString("tag") }
            assertEquals(listOf("proxy", "direct", "dns-out", "block"), tags)

            val rules = root.getJSONObject("routing").getJSONArray("rules")
            assertEquals("proxy", rules.getJSONObject(rules.length() - 1).getString("outboundTag"))
        }
    }

    @Test
    fun `builds VLESS REALITY JSON with accurate realitySettings and strips flow on xhttp`() {
        val realityLink =
            "vless://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee@1.2.3.4:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome&pbk=AbCdEfGhIjKlMnOpQrStUvWxYz0123456789&sid=a1b2&spx=%2Fsearch&type=tcp#Reality"
        val realityRoot = JSONObject(XrayConfigBuilder.buildFromShareLink(realityLink, socksPort = 10808))
        val realityProxy = realityRoot.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("proxy", realityProxy.getString("tag"))
        assertEquals("vless", realityProxy.getString("protocol"))
        val realitySettingsObj = realityProxy.getJSONObject("settings")
        assertFalse(realitySettingsObj.has("vnext"))
        assertFalse(realitySettingsObj.has("users"))
        assertEquals("1.2.3.4", realitySettingsObj.getString("address"))
        assertEquals(443, realitySettingsObj.getInt("port"))
        assertEquals("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", realitySettingsObj.getString("id"))
        assertEquals("xtls-rprx-vision", realitySettingsObj.getString("flow"))

        val stream = realityProxy.getJSONObject("streamSettings")
        assertEquals("tcp", stream.getString("network"))
        assertEquals("reality", stream.getString("security"))
        val realitySettings = stream.getJSONObject("realitySettings")
        assertEquals("www.microsoft.com", realitySettings.getString("serverName"))
        assertEquals("chrome", realitySettings.getString("fingerprint"))
        assertEquals("AbCdEfGhIjKlMnOpQrStUvWxYz0123456789", realitySettings.getString("publicKey"))
        assertEquals("a1b2", realitySettings.getString("shortId"))
        assertEquals("/search", realitySettings.getString("spiderX"))

        val xhttpLink =
            "vless://bbbbbbbb-cccc-dddd-eeee-ffffffffffff@5.6.7.8:443?type=xhttp&flow=xtls-rprx-vision&path=%2Fxhttp&host=cdn.test&mode=auto&security=tls&sni=cdn.test#XHTTP"
        val xhttpJson = XrayConfigBuilder.buildFromShareLink(xhttpLink, socksPort = 10808)
        assertFalse(xhttpJson.contains("allowInsecure"))
        val xhttpRoot = JSONObject(xhttpJson)
        val xhttpProxy = xhttpRoot.getJSONArray("outbounds").getJSONObject(0)
        val xhttpSettings = xhttpProxy.getJSONObject("settings")
        assertFalse(xhttpSettings.has("vnext"))
        assertFalse("flow must not be emitted for xhttp transport", xhttpSettings.has("flow"))
        assertEquals("xhttp", xhttpProxy.getJSONObject("streamSettings").getString("network"))
        assertEquals("cdn.test", xhttpProxy.getJSONObject("streamSettings").getJSONObject("tlsSettings").getString("serverName"))

        val hy2Link =
            "hy2://supersecret@9.10.11.12:8443?sni=hy2.example.com&insecure=1&obfs=salamander&obfs-password=obfspass#HY2"
        val hy2Json = XrayConfigBuilder.buildFromShareLink(hy2Link, socksPort = 10808)
        assertFalse(hy2Json.contains("allowInsecure"))
        val hy2Root = JSONObject(hy2Json)
        val hy2Proxy = hy2Root.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("hysteria", hy2Proxy.getString("protocol"))
        val hy2Settings = hy2Proxy.getJSONObject("settings")
        assertEquals(2, hy2Settings.getInt("version"))
        assertEquals("9.10.11.12", hy2Settings.getString("address"))
        assertEquals(8443, hy2Settings.getInt("port"))
        assertFalse(hy2Settings.has("servers"))
        val hy2Stream = hy2Proxy.getJSONObject("streamSettings")
        assertEquals("hysteria", hy2Stream.getString("network"))
        val hy2StreamSettings = hy2Stream.getJSONObject("hysteriaSettings")
        assertEquals(2, hy2StreamSettings.getInt("version"))
        assertEquals("supersecret", hy2StreamSettings.getString("auth"))
        assertFalse(hy2StreamSettings.has("up"))
        assertFalse(hy2StreamSettings.has("down"))
        assertFalse(hy2StreamSettings.has("udphop"))
    }

    @Test
    fun `builds multi-inbound SOCKS5 proxy config with AsIs routing for concurrent URL tests`() {
        val s1 = ShareLinkParser.parseLine(
            "vless://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee@1.2.3.4:443?security=reality&sni=www.microsoft.com&fp=chrome&pbk=AbCdEfGhIjKlMnOpQrStUvWxYz0123456789&sid=a1b2&type=tcp#One"
        )
        val s2 = ShareLinkParser.parseLine(
            "hy2://pass2@5.6.7.8:8443?sni=hy2.example.com#Two"
        )
        val batchJson = XrayConfigBuilder.buildBatchUrlTestXrayJson(
            listOf(s1 to 20001, s2 to 20002)
        )
        assertFalse(batchJson.contains("allowInsecure"))
        val root = JSONObject(batchJson)

        val inbounds = root.getJSONArray("inbounds")
        assertEquals(2, inbounds.length())
        assertEquals("socks", inbounds.getJSONObject(0).getString("protocol"))
        assertEquals(20001, inbounds.getJSONObject(0).getInt("port"))
        assertEquals("socks-in-0", inbounds.getJSONObject(0).getString("tag"))
        assertEquals(20002, inbounds.getJSONObject(1).getInt("port"))
        assertEquals("socks-in-1", inbounds.getJSONObject(1).getString("tag"))

        val outbounds = root.getJSONArray("outbounds")
        assertEquals(3, outbounds.length())
        assertEquals("proxy-0", outbounds.getJSONObject(0).getString("tag"))
        assertEquals("proxy-1", outbounds.getJSONObject(1).getString("tag"))
        assertEquals("block", outbounds.getJSONObject(2).getString("tag"))

        val routing = root.getJSONObject("routing")
        assertEquals("AsIs", routing.getString("domainStrategy"))
        val rules = routing.getJSONArray("rules")
        assertEquals(2, rules.length())
        assertEquals("socks-in-0", rules.getJSONObject(0).getJSONArray("inboundTag").getString(0))
        assertEquals("proxy-0", rules.getJSONObject(0).getString("outboundTag"))
        assertEquals("socks-in-1", rules.getJSONObject(1).getJSONArray("inboundTag").getString(0))
        assertEquals("proxy-1", rules.getJSONObject(1).getString("outboundTag"))
    }

    @Test
    fun `ignores literal null fields in VMess JSON and VLESS query params`() {
        val vmessJsonWithNulls = """
            {"v":"2","ps":"Null Fields VMess","add":"vm.example.com","port":443,"id":"11111111-2222-3333-4444-555555555555","aid":0,"net":"ws","type":null,"host":"cdn.vm.example.com","path":null,"tls":"tls","sni":null,"fp":null,"alpn":null}
        """.trimIndent()
        val vmessB64 = Base64.getEncoder().encodeToString(vmessJsonWithNulls.toByteArray(StandardCharsets.UTF_8))
        val vmessServer = ShareLinkParser.parseLine("vmess://$vmessB64")
        assertEquals("", vmessServer.fingerprint)
        val vmessOutJson = XrayConfigBuilder.buildUrlTestXrayJson(vmessServer, socksPort = 20010)
        val vmessTls = JSONObject(vmessOutJson)
            .getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse("tlsSettings must not contain fingerprint=null", vmessTls.has("fingerprint"))
        assertEquals("cdn.vm.example.com", vmessTls.getString("serverName"))

        val vlessNullFp = ShareLinkParser.parseLine(
            "vless://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee@1.2.3.4:443?security=reality&sni=www.microsoft.com&fp=null&pbk=AbCdEfGhIjKlMnOpQrStUvWxYz0123456789&type=tcp#NullFp"
        )
        val vlessOutJson = XrayConfigBuilder.buildUrlTestXrayJson(vlessNullFp, socksPort = 20011)
        val realityFp = JSONObject(vlessOutJson)
            .getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("realitySettings")
            .getString("fingerprint")
        assertEquals("chrome", realityFp)
    }

    @Test
    fun `Socks5SocketFactory performs SOCKS5 ATYP domain handshake and receives HTTP 204`() {
        val serverSocket = java.net.ServerSocket(0)
        val port = serverSocket.localPort
        var capturedHost = ""
        var capturedPort = -1
        var capturedHttpLine = ""

        val worker = Thread {
            serverSocket.use { srv ->
                srv.accept().use { client ->
                    val input = java.io.DataInputStream(client.getInputStream())
                    val out = client.getOutputStream()

                    val greeting = ByteArray(3)
                    input.readFully(greeting)
                    out.write(byteArrayOf(0x05, 0x00))
                    out.flush()

                    val hdr = ByteArray(4)
                    input.readFully(hdr)
                    assertEquals(3, hdr[3].toInt())
                    val hostLen = input.readUnsignedByte()
                    val hostBytes = ByteArray(hostLen)
                    input.readFully(hostBytes)
                    capturedHost = String(hostBytes, StandardCharsets.UTF_8)
                    capturedPort = input.readUnsignedShort()

                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0))
                    out.flush()

                    val reader = java.io.BufferedReader(java.io.InputStreamReader(input))
                    capturedHttpLine = reader.readLine().orEmpty()
                    while (!reader.readLine().isNullOrEmpty()) {
                    }
                    out.write("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                }
            }
        }
        worker.start()

        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val tester = com.example.xray.ServerLatencyTester(context)
        val client = tester.buildSocks5Client(port)
        val req = okhttp3.Request.Builder()
            .url("http://cp.cloudflare.com/generate_204")
            .get()
            .header("Connection", "close")
            .build()
        val code = client.newCall(req).execute().use { it.code }
        worker.join(3000)

        assertEquals(204, code)
        assertEquals("cp.cloudflare.com", capturedHost)
        assertEquals(80, capturedPort)
        assertTrue(capturedHttpLine.startsWith("GET /generate_204 HTTP/1.1"))
    }

    @Test
    fun `extracts only date and time from leading merged txt comments`() {
        val raw = """
            #profile-title: V-Merge
            # Updated: 2026-12-12 18:30:00 UTC • 120 configs
            vless://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee@1.2.3.4:443?security=reality&sni=www.microsoft.com&fp=chrome&pbk=AbCdEfGhIjKlMnOpQrStUvWxYz0123456789&type=tcp#Node1
        """.trimIndent()

        val result = ShareLinkParser.parseSubscriptionText(raw)
        assertEquals("12.12.2026 18:30:00", result.repoUpdatedAtText)
        assertEquals(2, result.headerComments.size)

        val ruHeader = ShareLinkParser.parseSubscriptionText(
            "# Последнее обновление репозитория: 13.12.2026 в 06:45 (MSK)\n"
        )
        assertEquals("13.12.2026 06:45", ruHeader.repoUpdatedAtText)

        val noDateHeader = ShareLinkParser.parseSubscriptionText("#profile-title: V-Merge\n")
        assertEquals(null, noDateHeader.repoUpdatedAtText)
    }

    @Test
    fun `sanitizes malformed SNI values and UTF-8 BOM in share links`() {
        val raw = "\uFEFF" + """
            hy2://pass@172.87.24.53:443?sni=172.87.24.53%2Cus#CommaSni
            hy2://pass@47.89.232.46:443?sni=off#OffSni
            hy2://pass@8.8.4.4:443?sni=https://t.me/wangcai2#UrlSni
        """.trimIndent()

        val parsed = ShareLinkParser.parseSubscriptionText(raw)
        assertEquals(3, parsed.servers.size)
        assertEquals("172.87.24.53", parsed.servers[0].sni)
        assertEquals("47.89.232.46", parsed.servers[1].sni)
        assertEquals("8.8.4.4", parsed.servers[2].sni)

        assertEquals("fallback.host", ShareLinkParser.sanitizeSni("none", "fallback.host"))
        assertEquals("fallback.host", ShareLinkParser.sanitizeSni("null", "fallback.host"))

        val batchJson = XrayConfigBuilder.buildBatchUrlTestXrayJson(
            listOf(parsed.servers[0] to 20101, parsed.servers[1] to 20102)
        )
        assertFalse(batchJson.contains("allowInsecure"))
        val root = JSONObject(batchJson)
        val dnsServers = root.getJSONObject("dns").getJSONArray("servers")
        assertTrue(dnsServers.length() >= 2)
    }

    @Test
    fun `ServerLatencyTester connects to configured site accepting 200 and rejects 403 without fallback`() {
        val serverSocket = java.net.ServerSocket(0)
        val port = serverSocket.localPort
        val requestedHosts = java.util.Collections.synchronizedList(mutableListOf<String>())

        val worker = Thread {
            serverSocket.use { srv ->
                val responses = listOf(
                    "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
                    "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                )
                for (statusLine in responses) {
                    srv.accept().use { client ->
                        val input = java.io.DataInputStream(client.getInputStream())
                        val out = client.getOutputStream()

                        val greeting = ByteArray(3)
                        input.readFully(greeting)
                        out.write(byteArrayOf(0x05, 0x00))
                        out.flush()

                        val hdr = ByteArray(4)
                        input.readFully(hdr)
                        val hostLen = input.readUnsignedByte()
                        val hostBytes = ByteArray(hostLen)
                        input.readFully(hostBytes)
                        requestedHosts.add(String(hostBytes, StandardCharsets.UTF_8))
                        input.readUnsignedShort()

                        out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0))
                        out.flush()

                        val reader = java.io.BufferedReader(java.io.InputStreamReader(input))
                        reader.readLine()
                        while (!reader.readLine().isNullOrEmpty()) {
                        }
                        out.write(statusLine.toByteArray())
                        out.flush()
                    }
                }
            }
        }
        worker.start()

        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val tester = com.example.xray.ServerLatencyTester(context)
        val okResult = kotlinx.coroutines.runBlocking {
            tester.testThroughSocks5Port(port, "CustomSiteNode", "http://example.com")
        }
        val errResult = kotlinx.coroutines.runBlocking {
            tester.testThroughSocks5Port(port, "CustomSiteNode", "http://blocked.example.org")
        }
        worker.join(3000)

        assertTrue("Expected Success for HTTP 200 on configured site, got $okResult", okResult is com.example.model.LatencyResult.Success)
        assertTrue("Expected Timeout for HTTP 403 without fallback, got $errResult", errResult is com.example.model.LatencyResult.Timeout)
        assertEquals(listOf("example.com", "blocked.example.org"), requestedHosts)
        assertTrue(com.example.xray.ServerLatencyTester.isValidTestUrl("example.com"))
        assertEquals("https://example.com", com.example.xray.ServerLatencyTester.normalizeTestUrl("example.com"))
    }

    @Test
    fun `ServerLatencyTester rejects truncated response body stream`() {
        val serverSocket = java.net.ServerSocket(0)
        val port = serverSocket.localPort

        val worker = Thread {
            serverSocket.use { srv ->
                srv.accept().use { client ->
                    val input = java.io.DataInputStream(client.getInputStream())
                    val out = client.getOutputStream()

                    input.readFully(ByteArray(3))
                    out.write(byteArrayOf(0x05, 0x00))
                    out.flush()

                    input.readFully(ByteArray(4))
                    val hostLen = input.readUnsignedByte()
                    input.readFully(ByteArray(hostLen))
                    input.readUnsignedShort()

                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0))
                    out.flush()

                    val reader = java.io.BufferedReader(java.io.InputStreamReader(input))
                    reader.readLine()
                    while (!reader.readLine().isNullOrEmpty()) {
                    }
                    // Header claims 200 bytes of body, then socket closes immediately with 0 payload
                    out.write("HTTP/1.1 200 OK\r\nContent-Length: 200\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                }
            }
        }
        worker.start()

        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val tester = com.example.xray.ServerLatencyTester(context)
        val res = kotlinx.coroutines.runBlocking {
            tester.testThroughSocks5Port(port, "HollowBodyNode", "http://hollow.example.com")
        }
        worker.join(3000)

        assertTrue("Expected Timeout for truncated/hollow HTTP 200 body, got $res", res is com.example.model.LatencyResult.Timeout)
    }

    @Test
    fun `parses Shadowsocks SS2022 WireGuard SOCKS5 and HTTP links and builds Xray outbounds`() {
        val ssSip002User = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-gcm:secret-pass".toByteArray(StandardCharsets.UTF_8))
        val ssLegacyPayload = Base64.getEncoder()
            .encodeToString("chacha20-ietf-poly1305:legacy-pass@10.0.0.2:8388".toByteArray(StandardCharsets.UTF_8))
        val socksUserPass = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("socksuser:sockspass".toByteArray(StandardCharsets.UTF_8))

        val raw = """
            ss://$ssSip002User@ss1.example.com:8388#SS%20SIP002
            ss://2022-blake3-aes-128-gcm:kQ1sT9vX2yZ4bN6mP8qR0tW2yA4cE6gI%3D@ss2022.example.com:9443#SS%202022
            ss://$ssLegacyPayload#SS%20Legacy
            wireguard://AbCdEfGhIjKlMnOpQrStUvWxYz0123456789AbCdEfE%3D@wg.example.com:51820?address=10.0.0.2%2F32%2Cfd00::2%2F128&publickey=ZxCvBnMaSdFgHjKlQwErTyUiOp1234567890ZxCvBnM%3D&presharedkey=1111222233334444555566667777888899990000AAA%3D&mtu=1280&reserved=1,2,3#WG%20Node
            socks://$socksUserPass@socks.example.com:1080#SOCKS5%20Node
            https://httpuser:httppass@http.example.com:8443?sni=edge.example.com#HTTPS%20Proxy
        """.trimIndent()

        val result = ShareLinkParser.parseSubscriptionText(raw)
        assertEquals(0, result.errors.size)
        assertEquals(6, result.servers.size)

        val ss1 = result.servers[0]
        assertEquals(VpnProtocol.SHADOWSOCKS, ss1.protocol)
        assertEquals("SS SIP002", ss1.name)
        assertEquals("aes-256-gcm", ss1.cipher)
        assertEquals("secret-pass", ss1.credential)

        val ss2022 = result.servers[1]
        assertEquals(VpnProtocol.SHADOWSOCKS, ss2022.protocol)
        assertEquals("2022-blake3-aes-128-gcm", ss2022.cipher)
        assertTrue(ss2022.tags.contains("SS2022"))

        val ssLegacy = result.servers[2]
        assertEquals(VpnProtocol.SHADOWSOCKS, ssLegacy.protocol)
        assertEquals("10.0.0.2", ssLegacy.host)
        assertEquals(8388, ssLegacy.port)
        assertEquals("chacha20-ietf-poly1305", ssLegacy.cipher)

        val wg = result.servers[3]
        assertEquals(VpnProtocol.WIREGUARD, wg.protocol)
        assertEquals(51820, wg.port)
        assertEquals(listOf("10.0.0.2/32", "fd00::2/128"), wg.wgLocalAddresses)
        assertEquals(1280, wg.wgMtu)
        assertEquals(listOf(1, 2, 3), wg.wgReserved)

        val socks = result.servers[4]
        assertEquals(VpnProtocol.SOCKS, socks.protocol)
        assertEquals("socksuser", socks.username)
        assertEquals("sockspass", socks.credential)

        val https = result.servers[5]
        assertEquals(VpnProtocol.HTTP, https.protocol)
        assertEquals("tls", https.security)
        assertEquals("edge.example.com", https.sni)
        assertEquals("httpuser", https.username)
        assertEquals("httppass", https.credential)

        val ssJson = XrayConfigBuilder.buildFullXrayJson(ss1, socksPort = 10808)
        assertFalse(ssJson.contains("allowInsecure"))
        val ssOut = JSONObject(ssJson).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("shadowsocks", ssOut.getString("protocol"))
        val ssSettings = ssOut.getJSONObject("settings")
        assertFalse(ssSettings.has("servers"))
        assertEquals("aes-256-gcm", ssSettings.getString("method"))

        val wgJson = XrayConfigBuilder.buildFullXrayJson(wg, socksPort = 10808)
        assertFalse(wgJson.contains("allowInsecure"))
        val wgOut = JSONObject(wgJson).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("wireguard", wgOut.getString("protocol"))
        val wgSettings = wgOut.getJSONObject("settings")
        assertTrue(wgSettings.getBoolean("noKernelTun"))
        assertEquals(1280, wgSettings.getInt("mtu"))
        assertEquals(2, wgSettings.getJSONArray("address").length())
        assertEquals("wg.example.com:51820", wgSettings.getJSONArray("peers").getJSONObject(0).getString("endpoint"))

        val socksJson = XrayConfigBuilder.buildFullXrayJson(socks, socksPort = 10808)
        assertFalse(socksJson.contains("allowInsecure"))
        val socksOut = JSONObject(socksJson).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("socks", socksOut.getString("protocol"))
        val socksSettings = socksOut.getJSONObject("settings")
        assertFalse(socksSettings.has("servers"))
        assertFalse(socksSettings.has("users"))
        assertEquals("socksuser", socksSettings.getString("user"))
        assertEquals("sockspass", socksSettings.getString("pass"))

        val httpsJson = XrayConfigBuilder.buildFullXrayJson(https, socksPort = 10808)
        assertFalse(httpsJson.contains("allowInsecure"))
        val httpsOut = JSONObject(httpsJson).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("http", httpsOut.getString("protocol"))
        val httpsSettings = httpsOut.getJSONObject("settings")
        assertFalse(httpsSettings.has("servers"))
        assertFalse(httpsSettings.has("users"))
        assertEquals("httpuser", httpsSettings.getString("user"))
        assertEquals("httppass", httpsSettings.getString("pass"))
        assertEquals("tls", httpsOut.getJSONObject("streamSettings").getString("security"))
        assertEquals(
            "edge.example.com",
            httpsOut.getJSONObject("streamSettings").getJSONObject("tlsSettings").getString("serverName")
        )

        val batchJson = XrayConfigBuilder.buildBatchUrlTestXrayJson(
            result.servers.mapIndexed { idx, s -> s to (20100 + idx) }
        )
        assertFalse(batchJson.contains("allowInsecure"))
        val batchRoot = JSONObject(batchJson)
        assertEquals(6, batchRoot.getJSONArray("inbounds").length())
        assertEquals(7, batchRoot.getJSONArray("outbounds").length())
    }

    @Test
    fun `rejects unsupported Shadowsocks legacy ciphers and normalizes chacha20-ietf-poly1305`() {
        val rc4 = Base64.getEncoder()
            .encodeToString("rc4-md5:pass@1.2.3.4:8388".toByteArray(StandardCharsets.UTF_8))
        val cfb = Base64.getEncoder()
            .encodeToString("aes-256-cfb:pass@1.2.3.4:8388".toByteArray(StandardCharsets.UTF_8))
        val chachaIetf = Base64.getEncoder()
            .encodeToString("chacha20-ietf-poly1305:pass@1.2.3.4:8388".toByteArray(StandardCharsets.UTF_8))

        val parsed = ShareLinkParser.parseSubscriptionText(
            """
            ss://$rc4#LegacyRC4
            ss://$cfb#LegacyCFB
            ss://$chachaIetf#ModernChaCha
            """.trimIndent()
        )
        assertEquals(1, parsed.servers.size)
        assertEquals(2, parsed.errors.size)

        val out = XrayConfigBuilder.buildOutbound(parsed.servers.single())
        val outSettings = out.getJSONObject("settings")
        assertFalse(outSettings.has("servers"))
        assertEquals("chacha20-poly1305", outSettings.getString("method"))

        val cachedLegacy = parsed.servers.single().copy(cipher = "rc4-md5")
        val failedRc4 = runCatching { XrayConfigBuilder.buildOutbound(cachedLegacy) }
        assertTrue(failedRc4.isFailure)

        val cachedCfb = parsed.servers.single().copy(cipher = "aes-256-cfb")
        val failedCfb = runCatching { XrayConfigBuilder.buildOutbound(cachedCfb) }
        assertTrue(failedCfb.isFailure)
    }

    @Test
    fun `parses VLESS Reality firefox vision link and includes DoH fallback servers`() {
        val uri = "vless://fe07a615-e73a-4543-bbe4-fc515bcbfe41@104.143.192.113:443" +
            "?security=reality&encryption=none&pbk=Zqg1MicchommJE9akSpQCxGgRvDRLExZBODRZHHkRAs" +
            "&headerType=&fp=firefox&type=tcp&flow=xtls-rprx-vision" +
            "&sni=cli3223.pl1-gkvut.vpvr4ib84nuv6hdkt.ru&sid=81fe0887e987b7db" +
            "#%D0%91%D0%B5%D1%81%D0%BF%D0%BB%D0%B0%D1%82%D0%BD%D1%8B%D0%B9%20VPN"
        val server = ShareLinkParser.parseLine(uri)
        assertEquals(VpnProtocol.VLESS, server.protocol)
        assertEquals("104.143.192.113", server.host)
        assertEquals(443, server.port)
        assertEquals("firefox", server.fingerprint)
        assertEquals("xtls-rprx-vision", server.flow)
        assertEquals("none", server.headerType)

        val full = JSONObject(XrayConfigBuilder.buildFullXrayJson(server, socksPort = 10808))
        val proxy = full.getJSONArray("outbounds").getJSONObject(0)
        val settings = proxy.getJSONObject("settings")
        assertFalse(settings.has("vnext"))
        assertFalse(settings.has("users"))
        assertEquals("xtls-rprx-vision", settings.getString("flow"))

        val reality = proxy.getJSONObject("streamSettings").getJSONObject("realitySettings")
        assertEquals("firefox", reality.getString("fingerprint"))
        assertEquals("cli3223.pl1-gkvut.vpvr4ib84nuv6hdkt.ru", reality.getString("serverName"))
        assertEquals("81fe0887e987b7db", reality.getString("shortId"))

        val dnsServers = full.getJSONObject("dns").getJSONArray("servers")
        val serverStrings = (0 until dnsServers.length()).map { dnsServers.getString(it) }
        assertTrue("tcp://1.1.1.1" in serverStrings)
        assertTrue("tcp://8.8.8.8" in serverStrings)
        assertTrue("https://1.1.1.1/dns-query" in serverStrings)
        assertTrue("https://8.8.8.8/dns-query" in serverStrings)
    }

    @Test
    fun `emits and parses flat settings for vmess, trojan, vless, socks, and http outbounds`() {
        val vmessRaw = Base64.getEncoder().encodeToString(
            """{"v":"2","ps":"FlatVMess","add":"vm.example.com","port":"443","id":"11111111-2222-3333-4444-555555555555","aid":"0","scy":"aes-128-gcm","net":"ws","type":"none","host":"vm.example.com","path":"/vm","tls":"tls","sni":"vm.example.com"}"""
                .toByteArray(StandardCharsets.UTF_8)
        )
        val vmessServer = ShareLinkParser.parseLine("vmess://$vmessRaw")
        val vmessOut = XrayConfigBuilder.buildOutbound(vmessServer)
        val vmessSettings = vmessOut.getJSONObject("settings")
        assertFalse(vmessSettings.has("vnext"))
        assertFalse(vmessSettings.has("users"))
        assertFalse(vmessSettings.has("alterId"))
        assertEquals("vm.example.com", vmessSettings.getString("address"))
        assertEquals(443, vmessSettings.getInt("port"))
        assertEquals("11111111-2222-3333-4444-555555555555", vmessSettings.getString("id"))
        assertEquals("aes-128-gcm", vmessSettings.getString("security"))

        val trojanServer = ShareLinkParser.parseLine("trojan://secretpass@tr.example.com:443?sni=tr.example.com#FlatTrojan")
        val trojanOut = XrayConfigBuilder.buildOutbound(trojanServer)
        val trojanSettings = trojanOut.getJSONObject("settings")
        assertFalse(trojanSettings.has("servers"))
        assertEquals("tr.example.com", trojanSettings.getString("address"))
        assertEquals(443, trojanSettings.getInt("port"))
        assertEquals("secretpass", trojanSettings.getString("password"))

        val vlessServer = ShareLinkParser.parseLine(
            "vless://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee@vl.example.com:443?encryption=none&security=tls&sni=vl.example.com#FlatVless"
        )
        val vlessOut = XrayConfigBuilder.buildOutbound(vlessServer)
        val socksOut = XrayConfigBuilder.buildOutbound(
            ShareLinkParser.parseLine("socks5://suser:spass@sk.example.com:1080#FlatSocks")
        )
        val httpOut = XrayConfigBuilder.buildOutbound(
            ShareLinkParser.parseLine("https://huser:hpass@ht.example.com:8443?sni=ht.example.com#FlatHttp")
        )

        val parsedServers = listOf(vmessOut, trojanOut, vlessOut, socksOut, httpOut).map { out ->
            val res = ShareLinkParser.parseSubscriptionText(
                JSONObject().put("outbounds", org.json.JSONArray().put(out)).toString()
            )
            assertEquals("Unexpected parse errors for ${out.getString("protocol")}: ${res.errors}", 0, res.errors.size)
            assertEquals("Expected 1 server for ${out.getString("protocol")}", 1, res.servers.size)
            res.servers.single()
        }
        assertEquals(VpnProtocol.VMESS, parsedServers[0].protocol)
        assertEquals(VpnProtocol.TROJAN, parsedServers[1].protocol)
        assertEquals(VpnProtocol.VLESS, parsedServers[2].protocol)
        assertEquals(VpnProtocol.SOCKS, parsedServers[3].protocol)
        assertEquals("suser", parsedServers[3].username)
        assertEquals("spass", parsedServers[3].credential)
        assertEquals(VpnProtocol.HTTP, parsedServers[4].protocol)
        assertEquals("huser", parsedServers[4].username)
        assertEquals("hpass", parsedServers[4].credential)
    }

    @Test
    fun `rejects plaintext VLESS on public IP while allowing private IPs, domains, TLS, and Reality`() {
        val publicPlain = com.example.model.ServerConfig(
            id = "v_pub",
            name = "PublicPlain",
            protocol = VpnProtocol.VLESS,
            host = "185.100.87.10",
            port = 443,
            rawUri = "vless://11111111-1111-1111-1111-111111111111@185.100.87.10:443?security=none#PublicPlain",
            credential = "11111111-1111-1111-1111-111111111111",
            security = "none",
            encryption = "none"
        )
        assertTrue(XrayConfigBuilder.isInsecureVlessDisallowed(publicPlain))
        val err = runCatching { XrayConfigBuilder.buildOutbound(publicPlain) }.exceptionOrNull()
        assertTrue(err is IllegalArgumentException)
        assertTrue(err!!.message.orEmpty().contains("SKIP (vless without encryption)"))

        val publicIpv6Plain = publicPlain.copy(host = "2001:db8::1")
        assertTrue(XrayConfigBuilder.isInsecureVlessDisallowed(publicIpv6Plain))

        listOf("10.0.0.1", "172.16.5.4", "172.31.255.254", "192.168.1.10", "127.0.0.1", "::1", "fd00::1", "fe80::1").forEach { priv ->
            assertTrue("Expected private IP: $priv", XrayConfigBuilder.isPrivateIpAddress(priv))
            assertFalse(XrayConfigBuilder.isInsecureVlessDisallowed(publicPlain.copy(host = priv)))
        }
        assertFalse(XrayConfigBuilder.isPrivateIpAddress("172.32.0.1"))
        assertFalse(XrayConfigBuilder.isPrivateIpAddress("8.8.8.8"))

        // Domains, TLS, Reality, and non-none encryption remain allowed.
        assertFalse(XrayConfigBuilder.isInsecureVlessDisallowed(publicPlain.copy(host = "edge.example.com")))
        assertFalse(XrayConfigBuilder.isInsecureVlessDisallowed(publicPlain.copy(security = "tls")))
        assertFalse(XrayConfigBuilder.isInsecureVlessDisallowed(publicPlain.copy(security = "reality")))
        assertFalse(XrayConfigBuilder.isInsecureVlessDisallowed(publicPlain.copy(encryption = "mlkem768x25519plus.native.0rtt.abc")))
    }

    @Test
    fun `validates engine concurrency caps, adaptive backoff sequence, and port allocator reservations`() {
        assertEquals(24, com.example.xray.ServerLatencyTester.MAX_CONCURRENT_ENGINES)
        assertEquals(12, com.example.xray.ServerLatencyTester.nextBackoffEngines(24))
        assertEquals(8, com.example.xray.ServerLatencyTester.nextBackoffEngines(12))
        assertEquals(4, com.example.xray.ServerLatencyTester.nextBackoffEngines(8))
        assertEquals(4, com.example.xray.ServerLatencyTester.nextBackoffEngines(4))

        assertTrue(com.example.xray.ServerLatencyTester.isInfraFailureMessage("bind: address already in use"))
        assertFalse(com.example.xray.ServerLatencyTester.isInfraFailureMessage("EOF: connection closed"))
        assertTrue(com.example.xray.ServerLatencyTester.isInfraFailureMessage("Out of memory (OOM)"))
        assertFalse(com.example.xray.ServerLatencyTester.isInfraFailureMessage("404 Not Found"))

        val firstBatch = com.example.xray.LibXrayBridge.allocateFreePorts(3)
        val secondBatch = com.example.xray.LibXrayBridge.allocateFreePorts(3)
        try {
            assertEquals(3, firstBatch.size)
            assertEquals(3, secondBatch.size)
            assertTrue("Reserved ports must not overlap", (firstBatch.toSet() intersect secondBatch.toSet()).isEmpty())
            assertTrue(com.example.xray.LibXrayBridge.reservedPortCount() >= 6)
        } finally {
            com.example.xray.LibXrayBridge.releasePorts(firstBatch)
            com.example.xray.LibXrayBridge.releasePorts(secondBatch)
        }
        assertEquals(0, com.example.xray.LibXrayBridge.reservedPortCount())
    }

    @Test
    fun `builds and decodes libXray pingBatch payload and results`() {
        val configs = listOf(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
            """{"outbounds":[{"tag":"proxy","protocol":"trojan"}]}"""
        )
        val payload = com.example.xray.LibXrayBridge.buildPingBatchPayloadJson(
            outboundConfigsJson = configs,
            timeoutSec = 10,
            url = "https://cp.cloudflare.com/generate_204",
            outboundTag = "proxy"
        )
        assertEquals(10, payload.getInt("timeout"))
        assertEquals("https://cp.cloudflare.com/generate_204", payload.getString("url"))
        val cfgArray = payload.getJSONArray("configs")
        assertEquals(2, cfgArray.length())
        assertEquals(configs[0], cfgArray.getJSONObject(0).getString("xrayJson"))
        assertEquals("proxy", cfgArray.getJSONObject(0).getString("outboundTag"))

        val clampedPayload = com.example.xray.LibXrayBridge.buildPingBatchPayloadJson(
            outboundConfigsJson = configs,
            timeoutSec = 0,
            url = "https://cp.cloudflare.com/generate_204"
        )
        assertEquals(1, clampedPayload.getInt("timeout"))

        val rawResponse = """
            {
              "results": [
                {"success": true, "delay": 83, "error": ""},
                {"success": true, "delay": 0, "error": ""},
                {"success": true, "delay": 10000, "error": ""},
                {"success": false, "delay": 11000, "error": "context deadline exceeded"},
                {"success": true, "delay": 120, "error": "unexpected EOF"}
              ]
            }
        """.trimIndent()
        val decoded = com.example.xray.LibXrayBridge.decodePingBatchResults(rawResponse)
        assertEquals(5, decoded.size)

        assertTrue(decoded[0].success)
        assertEquals(83L, decoded[0].delayMs)
        assertEquals("", decoded[0].error)

        assertTrue(decoded[1].success)
        assertEquals(1L, decoded[1].delayMs)

        assertFalse(decoded[2].success)
        assertEquals(10_000L, decoded[2].delayMs)

        assertFalse(decoded[3].success)
        assertEquals(11_000L, decoded[3].delayMs)
        assertEquals("context deadline exceeded", decoded[3].error)

        assertFalse(decoded[4].success)
        assertEquals("unexpected EOF", decoded[4].error)

        assertTrue(com.example.xray.LibXrayBridge.decodePingBatchResults("").isEmpty())
    }

    @Test
    fun `filters TCP precheck eligibility accurately and builds batch JSON from raw outbounds`() {
        assertEquals(6, com.example.xray.ServerLatencyTester.PING_BATCH_TIMEOUT_SEC)

        val vlessTcp = com.example.model.ServerConfig(
            id = "v1", name = "VLESS TCP", protocol = VpnProtocol.VLESS,
            host = "1.2.3.4", port = 443, network = "tcp",
            rawUri = "vless://a@1.2.3.4:443", credential = "11111111-1111-1111-1111-111111111111"
        )
        val vlessGrpc = vlessTcp.copy(id = "v2", network = "grpc")
        val vlessKcp = vlessTcp.copy(id = "v3", network = "kcp")
        val vlessQuic = vlessTcp.copy(id = "v4", network = "quic")
        val vlessMkcp = vlessTcp.copy(id = "v5", network = "mkcp")
        val hy2 = vlessTcp.copy(id = "h1", protocol = VpnProtocol.HYSTERIA2, network = "hysteria")
        val wg = vlessTcp.copy(id = "w1", protocol = VpnProtocol.WIREGUARD, network = "wireguard")
        val badPort = vlessTcp.copy(id = "b1", port = 0)

        assertTrue(com.example.xray.ServerLatencyTester.isTcpPrecheckEligible(vlessTcp))
        assertTrue(com.example.xray.ServerLatencyTester.isTcpPrecheckEligible(vlessGrpc))
        assertFalse(com.example.xray.ServerLatencyTester.isTcpPrecheckEligible(vlessKcp))
        assertFalse(com.example.xray.ServerLatencyTester.isTcpPrecheckEligible(vlessQuic))
        assertFalse(com.example.xray.ServerLatencyTester.isTcpPrecheckEligible(vlessMkcp))
        assertFalse(com.example.xray.ServerLatencyTester.isTcpPrecheckEligible(hy2))
        assertFalse(com.example.xray.ServerLatencyTester.isTcpPrecheckEligible(wg))
        assertFalse(com.example.xray.ServerLatencyTester.isTcpPrecheckEligible(badPort))

        val out1 = JSONObject().put("protocol", "vless").put("settings", JSONObject()).toString()
        val out2 = JSONObject().put("protocol", "trojan").put("settings", JSONObject()).toString()
        val batchJson = XrayConfigBuilder.buildBatchUrlTestFromOutboundsJson(
            outboundJsons = listOf(out1, out2),
            ports = listOf(22001, 22002)
        )
        val root = JSONObject(batchJson)
        assertEquals(2, root.getJSONArray("inbounds").length())
        assertEquals(3, root.getJSONArray("outbounds").length())
        assertEquals("proxy-0", root.getJSONArray("outbounds").getJSONObject(0).getString("tag"))
        assertEquals("proxy-1", root.getJSONArray("outbounds").getJSONObject(1).getString("tag"))
        assertEquals("block", root.getJSONArray("outbounds").getJSONObject(2).getString("tag"))
    }
}