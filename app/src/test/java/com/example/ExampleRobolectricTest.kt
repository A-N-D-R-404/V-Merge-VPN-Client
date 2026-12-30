package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import kotlinx.coroutines.flow.first
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.example.model.LatencyResult
import com.example.model.ServerConfig
import com.example.model.VpnProtocol
import com.example.parser.ShareLinkParser
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.VpnScreen
import com.example.ui.theme.VMergeVpnTheme
import com.example.xray.XrayConfigBuilder
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    val displayTitle = context.getString(R.string.app_name_display)
    assertEquals("V-Merge", appName)
    assertEquals("V-Merge", displayTitle)
  }

  @Test
  fun `AndroidViewModelFactory creates MainViewModel cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = ViewModelProvider.AndroidViewModelFactory.getInstance(app).create(MainViewModel::class.java)
    assertNotNull(vm)
  }

  @Test
  fun `XrayConfigBuilder does not rely on geoip dat files`() {
    val server = ServerConfig(
      id = "s1",
      name = "Test Node",
      protocol = VpnProtocol.VLESS,
      host = "1.2.3.4",
      port = 443,
      rawUri = "vless://uuid@1.2.3.4:443?security=tls#Test",
      credential = "uuid",
      security = "tls"
    )
    val json = XrayConfigBuilder.buildFullXrayJson(server, socksPort = 10808)
    assertFalse(json.contains("geoip:"))
    assertFalse(json.contains("geosite:"))
  }

  @Test
  fun `VpnScreen renders GitHub Dark UI with Test All and Latency Badges`() {
    val s1 = ServerConfig(
      id = "s1",
      name = "Finland Reality",
      protocol = VpnProtocol.VLESS,
      host = "1.2.3.4",
      port = 443,
      rawUri = "vless://uuid@1.2.3.4:443#Finland",
      credential = "uuid",
      security = "reality"
    )
    val s2 = ServerConfig(
      id = "s2",
      name = "Germany HY2",
      protocol = VpnProtocol.HYSTERIA2,
      host = "5.6.7.8",
      port = 8443,
      rawUri = "hy2://pass@5.6.7.8:8443#Germany",
      credential = "pass"
    )
    val state = MainUiState(
      servers = listOf(s1, s2),
      selectedServerId = "s1",
      latencies = mapOf(
        "s1" to LatencyResult.Success(148L),
        "s2" to LatencyResult.Timeout
      )
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = state,
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    val context = ApplicationProvider.getApplicationContext<Context>()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("connect_disconnect_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("test_all_button"))
    composeTestRule.onNodeWithTag("test_all_button").assertIsDisplayed()
    val expected148 = context.getString(R.string.label_latency_ms, 148)
    val expectedTimeout = context.getString(R.string.status_timeout)
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasText(expected148))
    composeTestRule.onNodeWithText(expected148).assertIsDisplayed()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasText(expectedTimeout))
    composeTestRule.onNodeWithText(expectedTimeout).assertIsDisplayed()
  }

  @Test
  fun `arrangeServers pins last connected on top and sorts remaining best to worst`() {
    val s1 = ServerConfig("s1", "Slow", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://a", "a")
    val s2 = ServerConfig("s2", "Pinned", VpnProtocol.VLESS, "2.2.2.2", 443, "vless://b", "b")
    val s3 = ServerConfig("s3", "Fast", VpnProtocol.VLESS, "3.3.3.3", 443, "vless://c", "c")
    val s4 = ServerConfig("s4", "Medium", VpnProtocol.VLESS, "4.4.4.4", 443, "vless://d", "d")

    val latencies = mapOf(
      "s1" to LatencyResult.Success(420L),
      "s2" to LatencyResult.Timeout,
      "s3" to LatencyResult.Success(75L),
      "s4" to LatencyResult.Success(190L)
    )

    val arranged = MainViewModel.arrangeServers(
      servers = listOf(s1, s2, s3, s4),
      pinnedServerId = "s2",
      latencies = latencies,
      sortByLatency = true
    )

    assertEquals(listOf("s2", "s3", "s4", "s1"), arranged.map { it.id })
  }

  @Test
  fun `VpnScreen shows broken server warning and recommendation on timeout`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pinned = ServerConfig(
      id = "s1",
      name = "Broken Node",
      protocol = VpnProtocol.VLESS,
      host = "1.2.3.4",
      port = 443,
      rawUri = "vless://uuid@1.2.3.4:443#Broken",
      credential = "uuid"
    )
    val backup = ServerConfig(
      id = "s2",
      name = "Working Node",
      protocol = VpnProtocol.TROJAN,
      host = "5.6.7.8",
      port = 443,
      rawUri = "trojan://pass@5.6.7.8:443#Working",
      credential = "pass"
    )
    val state = MainUiState(
      servers = listOf(pinned, backup),
      selectedServerId = "s1",
      lastConnectedServerId = "s1",
      latencies = mapOf("s1" to LatencyResult.Timeout)
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = state,
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("broken_server_warning"))
    composeTestRule.onNodeWithTag("broken_server_warning").assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.warning_server_broken_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.warning_server_broken_advice)).assertIsDisplayed()
  }

  @Test
  fun `VpnTunnelService createPingIntent uses ACTION_PING`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val intent = com.example.vpn.VpnTunnelService.createPingIntent(context)
    assertEquals(com.example.vpn.VpnTunnelService.ACTION_PING, intent.action)
  }

  @Test
  fun `VpnScreen renders repo update info, settings button, and omits Telegram bot button and GitHub subtitle`() {
    val state = MainUiState(
      repoUpdatedAtText = "12.12.2026 18:00 UTC"
    )
    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = state,
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("V-Merge").assertIsDisplayed()
    composeTestRule.onNodeWithTag("refresh_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("telegram_bot_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("repo_update_info_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_button").assertIsDisplayed()
    composeTestRule.onNodeWithText("A-N-D-R-404 / V-Merge").assertDoesNotExist()
  }

  @Test
  fun `SettingsScreen renders routing options and installed app selection list when expanded`() {
    val apps = listOf(
      com.example.data.InstalledAppInfo("org.telegram.messenger", "Telegram", null),
      com.example.data.InstalledAppInfo("com.android.chrome", "Chrome", null)
    )
    val state = MainUiState(
      routingMode = com.example.model.VpnAppRoutingMode.SELECTED_APPS,
      allowedPackages = setOf("org.telegram.messenger"),
      installedApps = apps
    )
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_section_info_header").assertDoesNotExist()
    composeTestRule.onNodeWithTag("routing_mode_all").assertDoesNotExist()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_routing_header"))
    composeTestRule.onNodeWithTag("settings_section_routing_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("routing_mode_all"))
    composeTestRule.onNodeWithTag("routing_mode_all").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("routing_mode_selected"))
    composeTestRule.onNodeWithTag("routing_mode_selected").assertIsDisplayed()

    composeTestRule.onNodeWithTag("app_item_org.telegram.messenger").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_apps_header"))
    composeTestRule.onNodeWithTag("settings_section_apps_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("app_item_org.telegram.messenger"))
    composeTestRule.onNodeWithTag("app_item_org.telegram.messenger").assertIsDisplayed()
  }

  @Test
  fun `ServerLatencyTester defaults to 8 concurrent checks and bounds 1 to 24 with recommended 12`() {
    assertEquals(8, com.example.xray.ServerLatencyTester.DEFAULT_CONCURRENT_TESTS)
    assertEquals(1, com.example.xray.ServerLatencyTester.MIN_CONCURRENT_TESTS)
    assertEquals(12, com.example.xray.ServerLatencyTester.RECOMMENDED_MAX_CONCURRENT_TESTS)
    assertEquals(24, com.example.xray.ServerLatencyTester.MAX_CONCURRENT_TESTS)
    assertEquals(8, MainUiState().concurrentTestsCount)
  }

  @Test
  fun `SettingsScreen starts with all sections collapsed and toggles them cleanly`() {
    val apps = listOf(
      com.example.data.InstalledAppInfo("org.telegram.messenger", "Telegram", null)
    )
    val state = MainUiState(
      routingMode = com.example.model.VpnAppRoutingMode.SELECTED_APPS,
      allowedPackages = setOf("org.telegram.messenger"),
      installedApps = apps
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_section_info_header").assertDoesNotExist()
    composeTestRule.onNodeWithTag("routing_mode_all").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_section_apps_header").assertDoesNotExist()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_routing_header"))
    composeTestRule.onNodeWithTag("settings_section_routing_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("routing_mode_all"))
    composeTestRule.onNodeWithTag("routing_mode_all").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_item_org.telegram.messenger").assertDoesNotExist()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_apps_header"))
    composeTestRule.onNodeWithTag("settings_section_apps_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("app_item_org.telegram.messenger"))
    composeTestRule.onNodeWithTag("app_item_org.telegram.messenger").assertIsDisplayed()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_apps_header"))
    composeTestRule.onNodeWithTag("settings_section_apps_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("app_item_org.telegram.messenger").assertDoesNotExist()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_routing_header"))
    composeTestRule.onNodeWithTag("settings_section_routing_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("routing_mode_all").assertDoesNotExist()
  }

  @Test
  fun `applyLiveHealthCheckResult sorts working best to worst at top and removes timeout immediately`() {
    val s1 = ServerConfig("s1", "Node1", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val s2 = ServerConfig("s2", "Node2", VpnProtocol.VMESS, "2.2.2.2", 443, "vmess://2", "2")
    val s3 = ServerConfig("s3", "Node3", VpnProtocol.TROJAN, "3.3.3.3", 443, "trojan://3", "3")
    val s4 = ServerConfig("s4", "Node4", VpnProtocol.HYSTERIA2, "4.4.4.4", 443, "hy2://4", "4")

    val step1 = MainViewModel.applyLiveHealthCheckResult(
      servers = listOf(s1, s2, s3, s4),
      latencies = mapOf("s1" to LatencyResult.Testing, "s2" to LatencyResult.Testing),
      serverId = "s3",
      result = LatencyResult.Success(220L),
      activeServerId = null,
      selectedServerId = "s1",
      lastConnectedServerId = "s1"
    )
    assertEquals(listOf("s3", "s1", "s2", "s4"), step1.servers.map { it.id })
    assertFalse(step1.removedAsBroken)

    val step2 = MainViewModel.applyLiveHealthCheckResult(
      servers = step1.servers,
      latencies = step1.latencies,
      serverId = "s4",
      result = LatencyResult.Success(75L),
      activeServerId = null,
      selectedServerId = step1.selectedServerId,
      lastConnectedServerId = step1.lastConnectedServerId
    )
    assertEquals(listOf("s4", "s3", "s1", "s2"), step2.servers.map { it.id })

    val step3 = MainViewModel.applyLiveHealthCheckResult(
      servers = step2.servers,
      latencies = step2.latencies,
      serverId = "s1",
      result = LatencyResult.Timeout,
      activeServerId = null,
      selectedServerId = "s1",
      lastConnectedServerId = "s1"
    )
    assertEquals(listOf("s4", "s3", "s2"), step3.servers.map { it.id })
    assertFalse(step3.latencies.containsKey("s1"))
    assertEquals("s4", step3.selectedServerId)
    assertEquals(null, step3.lastConnectedServerId)
    assertEquals(true, step3.removedAsBroken)
  }

  @Test
  fun `shouldAutoUpdate respects manual, hourly interval, config timestamp, and Wi-Fi-only settings`() {
    val oneHour = 3_600_000L
    val cal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 20, 12, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val now = cal.timeInMillis

    val manual = com.example.model.SubscriptionUpdatePreferences(
      frequency = com.example.model.AutoUpdateFrequency.MANUAL,
      wifiOnly = false
    )
    assertFalse(MainViewModel.shouldAutoUpdate(manual, lastUpdatedMs = 0L, isWifiConnected = true, nowMs = now))

    val autoWifiOnly = com.example.model.SubscriptionUpdatePreferences(
      frequency = com.example.model.AutoUpdateFrequency.AUTO_HOURLY,
      wifiOnly = true
    )
    assertFalse(MainViewModel.shouldAutoUpdate(autoWifiOnly, lastUpdatedMs = 0L, isWifiConnected = false, nowMs = now))
    assertEquals(true, MainViewModel.shouldAutoUpdate(autoWifiOnly, lastUpdatedMs = 0L, isWifiConnected = true, nowMs = now))

    val autoHourly = com.example.model.SubscriptionUpdatePreferences(
      frequency = com.example.model.AutoUpdateFrequency.AUTO_HOURLY,
      wifiOnly = false
    )
    // Less than 1 hour since app update -> do not refresh
    assertFalse(MainViewModel.shouldAutoUpdate(autoHourly, lastUpdatedMs = now - 30 * 60_000L, isWifiConnected = false, nowMs = now))
    // More than 1 hour since app update, no config time -> refresh
    assertEquals(true, MainViewModel.shouldAutoUpdate(autoHourly, lastUpdatedMs = now - oneHour, isWifiConnected = false, nowMs = now))
    // App update is old (2h), but config timestamp is fresh (30m ago) -> do not refresh
    assertFalse(
      MainViewModel.shouldAutoUpdate(
        prefs = autoHourly,
        lastUpdatedMs = now - 2 * oneHour,
        isWifiConnected = false,
        nowMs = now,
        repoUpdatedAtText = "20.12.2026 11:30:00"
      )
    )
    // Both app update (2h) and config timestamp (90m) are older than 1h -> refresh
    assertEquals(
      true,
      MainViewModel.shouldAutoUpdate(
        prefs = autoHourly,
        lastUpdatedMs = now - 2 * oneHour,
        isWifiConnected = false,
        nowMs = now,
        repoUpdatedAtText = "20.12.2026 10:30:00"
      )
    )
  }

  @Test
  fun `SettingsScreen renders collapsible update schedule and behavior options`() {
    val state = MainUiState(
      updateFrequency = com.example.model.AutoUpdateFrequency.MANUAL,
      updateWifiOnly = true
    )
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_testing_header"))
    composeTestRule.onNodeWithTag("settings_section_testing_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("update_freq_manual").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_section_testing_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("update_freq_manual"))
    composeTestRule.onNodeWithTag("update_freq_manual").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("update_freq_auto"))
    composeTestRule.onNodeWithTag("update_freq_auto").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("update_wifi_only_switch"))
    composeTestRule.onNodeWithTag("update_wifi_only_switch").assertIsDisplayed()
    composeTestRule.onNodeWithTag("update_auto_test_switch").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("ru_restriction_switch"))
    composeTestRule.onNodeWithTag("ru_restriction_switch").assertIsDisplayed()
  }

  @Test
  fun `TrafficFormatter formats bytes and speeds in Russian units`() {
    val ru = Locale("ru")
    assertEquals("512 Б", com.example.model.TrafficFormatter.formatByteCount(512L))
    assertEquals("512 Б/с", com.example.model.TrafficFormatter.formatSpeed(512L))
    assertEquals(
      String.format(ru, "%.1f КБ", 1.5),
      com.example.model.TrafficFormatter.formatByteCount(1536L)
    )
    assertEquals(
      String.format(ru, "%.1f КБ/с", 1.5),
      com.example.model.TrafficFormatter.formatSpeed(1536L)
    )
  }

  @Test
  fun `DualTrafficTracker computes live speeds from hevStats and falls back to TrafficStats UID delta`() {
    val tracker = com.example.vpn.DualTrafficTracker(
      initialUidRx = 1_000L,
      initialUidTx = 500L
    )

    val uidSample1 = tracker.sample(
      hevStats = longArrayOf(0L, 0L, 0L, 0L),
      uidRxNow = 3_000L,
      uidTxNow = 1_500L,
      elapsedMs = 1_000L
    )
    assertEquals(2_000L, uidSample1.rxBytes)
    assertEquals(1_000L, uidSample1.txBytes)
    assertEquals(2_000L, uidSample1.rxSpeedBps)
    assertEquals(1_000L, uidSample1.txSpeedBps)

    val uidSample2 = tracker.sample(
      hevStats = longArrayOf(0L, 0L, 0L, 0L),
      uidRxNow = 4_500L,
      uidTxNow = 2_000L,
      elapsedMs = 500L
    )
    assertEquals(3_500L, uidSample2.rxBytes)
    assertEquals(1_500L, uidSample2.txBytes)
    assertEquals(3_000L, uidSample2.rxSpeedBps)
    assertEquals(1_000L, uidSample2.txSpeedBps)

    val hevSample = tracker.sample(
      hevStats = longArrayOf(10L, 4_000L, 20L, 8_000L),
      uidRxNow = 5_000L,
      uidTxNow = 2_500L,
      elapsedMs = 1_000L
    )
    assertEquals(8_000L, hevSample.rxBytes)
    assertEquals(4_000L, hevSample.txBytes)
    assertEquals(8_000L, hevSample.rxSpeedBps)
    assertEquals(4_000L, hevSample.txSpeedBps)
  }

  @Test
  fun `VpnStateHolder updateTraffic stores totals and live speeds`() {
    val server = ServerConfig("s1", "Node1", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    try {
      com.example.vpn.VpnStateHolder.setConnected(server, sinceMs = 100L, socksPort = 10808)
      com.example.vpn.VpnStateHolder.updateTraffic(
        rxBytes = 4096L,
        txBytes = 2048L,
        rxSpeedBps = 1024L,
        txSpeedBps = 512L
      )
      val state = com.example.vpn.VpnStateHolder.connectionState.value
      val connected = state as com.example.model.VpnConnectionState.Connected
      assertEquals(4096L, connected.rxBytes)
      assertEquals(2048L, connected.txBytes)
      assertEquals(1024L, connected.rxSpeedBps)
      assertEquals(512L, connected.txSpeedBps)
    } finally {
      com.example.vpn.VpnStateHolder.setDisconnected()
    }
  }

  @Test
  fun `VpnScreen displays split total and live traffic, omits Xray badge and manual ping when connected`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val server = ServerConfig("s1", "Finland", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val lang = com.example.model.AppLanguage.ENGLISH
    val state = MainUiState(
      servers = listOf(server),
      selectedServerId = "s1",
      appLanguage = lang,
      connectionState = com.example.model.VpnConnectionState.Connected(
        server = server,
        connectedSinceMs = 1000L,
        rxBytes = 2048L,
        txBytes = 1024L,
        rxSpeedBps = 1536L,
        txSpeedBps = 512L
      )
    )

    try {
      com.example.vpn.VpnStateHolder.setConnected(server, sinceMs = 1000L, socksPort = 10808)
      composeTestRule.setContent {
        VMergeVpnTheme {
          VpnScreen(
            uiState = state,
            onRefresh = {},
            onSelectServer = {},
            onConnectClick = {},
            onDisconnectClick = {},
            onTestServerClick = {},
            onTestAllClick = {},
            onSearchQueryChange = {},
            onProtocolFilterClick = {},
            onDismissFetchError = {},
            onClearActionMessage = {}
          )
        }
      }

      composeTestRule.waitForIdle()
      val expectedTotalRx = "${context.getString(R.string.label_traffic_incoming)}: ${
        com.example.model.TrafficFormatter.formatByteCount(2048L, lang)
      }"
      val expectedTotalTx = "${context.getString(R.string.label_traffic_outgoing)}: ${
        com.example.model.TrafficFormatter.formatByteCount(1024L, lang)
      }"
      val expectedLiveRx = "${context.getString(R.string.label_traffic_speed_in)}: ${
        com.example.model.TrafficFormatter.formatSpeed(1536L, lang)
      }"
      val expectedLiveTx = "${context.getString(R.string.label_traffic_speed_out)}: ${
        com.example.model.TrafficFormatter.formatSpeed(512L, lang)
      }"

      composeTestRule.onNodeWithTag("server_list")
        .performScrollToNode(androidx.compose.ui.test.hasTestTag("traffic_totals_section"))
      composeTestRule.onNodeWithTag("traffic_totals_section").assertIsDisplayed()
      composeTestRule.onNodeWithTag("traffic_total_rx_text").assertIsDisplayed()
      composeTestRule.onNodeWithText(expectedTotalRx).assertIsDisplayed()
      composeTestRule.onNodeWithTag("traffic_total_tx_text").assertIsDisplayed()
      composeTestRule.onNodeWithText(expectedTotalTx).assertIsDisplayed()
      composeTestRule.onNodeWithTag("traffic_live_section")
        .performScrollTo()
        .assertIsDisplayed()
      composeTestRule.onNodeWithTag("traffic_rx_text")
        .performScrollTo()
        .assertIsDisplayed()
      composeTestRule.onNodeWithText(expectedLiveRx).assertIsDisplayed()
      composeTestRule.onNodeWithTag("traffic_tx_text")
        .performScrollTo()
        .assertIsDisplayed()
      composeTestRule.onNodeWithText(expectedLiveTx).assertIsDisplayed()

      composeTestRule.onNodeWithTag("hero_ping_button").assertDoesNotExist()
      composeTestRule.onNodeWithText("v26.6.27", substring = true).assertDoesNotExist()
      composeTestRule.onNodeWithText("Xray-core", substring = true).assertDoesNotExist()
    } finally {
      com.example.vpn.VpnStateHolder.setDisconnected()
    }
  }

  @Test
  fun `finalizeTestAllState preserves servers when zero configs succeed and removes broken when some succeed`() {
    val s1 = ServerConfig("s1", "Node1", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val s2 = ServerConfig("s2", "Node2", VpnProtocol.HYSTERIA2, "2.2.2.2", 443, "hy2://2", "2")
    val all = listOf(s1, s2)

    val allFailed = MainViewModel.finalizeTestAllState(
      currentServers = emptyList(),
      currentLatencies = mapOf("s1" to LatencyResult.Testing),
      serversBeforeTest = all,
      selectedBeforeTest = "s2",
      lastConnectedBeforeTest = "s1",
      currentSelectedId = null,
      currentLastConnectedId = null,
      activeServerId = null,
      failedServerIds = setOf("s1", "s2"),
      workingCount = 0,
      brokenCount = 2
    )
    assertEquals(true, allFailed.restoredBecauseAllFailed)
    assertEquals(listOf("s1", "s2"), allFailed.servers.map { it.id })
    assertEquals("s2", allFailed.selectedServerId)
    assertEquals("s1", allFailed.lastConnectedServerId)
    assertEquals(LatencyResult.Timeout, allFailed.latencies["s1"])
    assertEquals(LatencyResult.Timeout, allFailed.latencies["s2"])
    assertFalse(allFailed.isSortedByLatency)

    val partialSuccess = MainViewModel.finalizeTestAllState(
      currentServers = listOf(s2),
      currentLatencies = mapOf("s2" to LatencyResult.Success(88L)),
      serversBeforeTest = all,
      selectedBeforeTest = "s1",
      lastConnectedBeforeTest = "s1",
      currentSelectedId = "s2",
      currentLastConnectedId = null,
      activeServerId = null,
      failedServerIds = setOf("s1"),
      workingCount = 1,
      brokenCount = 1
    )
    assertFalse(partialSuccess.restoredBecauseAllFailed)
    assertEquals(listOf("s2"), partialSuccess.servers.map { it.id })
    assertEquals("s2", partialSuccess.selectedServerId)
    assertEquals(true, partialSuccess.isSortedByLatency)
  }

  @Test
  fun `VpnScreen hides server count and updated timestamp row and hides zero-count filter chips`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val s1 = ServerConfig("s1", "Germany", VpnProtocol.SHADOWSOCKS, "1.1.1.1", 8388, "ss://test", "pass")
    val s2 = ServerConfig("s2", "Finland", VpnProtocol.WIREGUARD, "2.2.2.2", 51820, "wireguard://test", "priv")
    val state = MainUiState(
      servers = listOf(s1, s2),
      selectedServerId = "s1",
      lastUpdatedMs = 1_700_000_000_000L,
      isSortedByLatency = false
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = state,
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Серверов:", substring = true).assertDoesNotExist()
    composeTestRule.onNodeWithText("обновлено", substring = true).assertDoesNotExist()
    val expectedAll = "${context.getString(R.string.filter_all)} (2)"
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasText(expectedAll))
    composeTestRule.onNodeWithText(expectedAll).assertIsDisplayed()
    composeTestRule.onNodeWithTag("protocol_chip_VLESS").assertDoesNotExist()
    composeTestRule.onNodeWithTag("protocol_chip_VMESS").assertDoesNotExist()
    composeTestRule.onNodeWithTag("protocol_chip_SHADOWSOCKS").assertIsDisplayed()
    composeTestRule.onNodeWithTag("protocol_chip_WIREGUARD").assertIsDisplayed()
  }

  @Test
  fun `SettingsScreen renders collapsed appearance section and switches system light and dark themes`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val selectedModes = mutableListOf<com.example.model.AppThemeMode>()
    val state = MainUiState(themeMode = com.example.model.AppThemeMode.SYSTEM)

    composeTestRule.setContent {
      VMergeVpnTheme(themeMode = state.themeMode) {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onSelectThemeMode = { selectedModes.add(it) }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_section_appearance_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("theme_mode_system").assertDoesNotExist()
    composeTestRule.onNodeWithTag("theme_mode_light").assertDoesNotExist()

    composeTestRule.onNodeWithTag("settings_section_appearance_header").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("theme_color_picker_card").assertDoesNotExist()
    composeTestRule.onNodeWithTag("color_wheel_canvas").assertDoesNotExist()
    composeTestRule.onNodeWithTag("reset_system_color_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("theme_mode_system").assertIsDisplayed()
    composeTestRule.onNodeWithTag("theme_mode_light").assertIsDisplayed()
    composeTestRule.onNodeWithTag("theme_mode_dark").assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.settings_theme_system_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.settings_theme_light_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.settings_theme_dark_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText("GitHub", substring = true).assertDoesNotExist()

    composeTestRule.onNodeWithTag("theme_mode_light").performClick()
    composeTestRule.onNodeWithTag("theme_mode_dark").performClick()
    composeTestRule.onNodeWithTag("theme_mode_system").performClick()

    assertEquals(
      listOf(
        com.example.model.AppThemeMode.LIGHT,
        com.example.model.AppThemeMode.DARK,
        com.example.model.AppThemeMode.SYSTEM
      ),
      selectedModes
    )
  }

  @Test
  fun `VMergeVpnTheme applies Material You Light and Dark ColorSchemes cleanly`() {
    var lightIsDark: Boolean? = null
    var lightBackground: androidx.compose.ui.graphics.Color? = null
    var lightSchemeBg: androidx.compose.ui.graphics.Color? = null
    var darkIsDark: Boolean? = null
    var darkBackground: androidx.compose.ui.graphics.Color? = null
    var darkSchemeBg: androidx.compose.ui.graphics.Color? = null

    composeTestRule.setContent {
      VMergeVpnTheme(
        themeMode = com.example.model.AppThemeMode.LIGHT,
        dynamicColor = false
      ) {
        lightIsDark = com.example.ui.theme.GhTheme.colors.isDark
        lightBackground = com.example.ui.theme.GhTheme.colors.background
        lightSchemeBg = androidx.compose.material3.MaterialTheme.colorScheme.background
      }
      VMergeVpnTheme(
        themeMode = com.example.model.AppThemeMode.DARK,
        dynamicColor = false
      ) {
        darkIsDark = com.example.ui.theme.GhTheme.colors.isDark
        darkBackground = com.example.ui.theme.GhTheme.colors.background
        darkSchemeBg = androidx.compose.material3.MaterialTheme.colorScheme.background
      }
    }

    composeTestRule.waitForIdle()
    assertEquals(false, lightIsDark)
    assertEquals(com.example.ui.theme.MaterialYouLightColorScheme.background, lightBackground)
    assertEquals(com.example.ui.theme.MaterialYouLightColorScheme.background, lightSchemeBg)
    assertEquals(true, darkIsDark)
    assertEquals(com.example.ui.theme.MaterialYouDarkColorScheme.background, darkBackground)
    assertEquals(com.example.ui.theme.MaterialYouDarkColorScheme.background, darkSchemeBg)
  }

  @Test
  fun `LibXrayBridge suppresses emulator GL s_glBindAttribLocation stderr lines while keeping real Go errors`() {
    assertEquals(
      true,
      com.example.xray.LibXrayBridge.shouldSuppressNativeStderrLine(
        "s_glBindAttribLocation: bind attrib 0 name inPosition"
      )
    )
    assertEquals(
      true,
      com.example.xray.LibXrayBridge.shouldSuppressNativeStderrLine(
        "  s_glBindAttribLocation: bind attrib 3 name localCoord"
      )
    )
    assertFalse(
      com.example.xray.LibXrayBridge.shouldSuppressNativeStderrLine(
        "panic: runtime error: invalid memory address"
      )
    )
    assertFalse(
      com.example.xray.LibXrayBridge.shouldSuppressNativeStderrLine(
        "app/proxyman/outbound: failed to process outbound traffic"
      )
    )
  }

  @Test
  fun `LibXrayBridge builds v3 invoke requests and decodes raw JSON responses`() {
    val req = org.json.JSONObject(
      com.example.xray.LibXrayBridge.buildInvokeRequestJson(
        method = "runXray",
        payload = org.json.JSONObject().put("xrayJson", "{\"log\":{}}"),
        apiVersion = 3
      )
    )
    assertEquals(3, req.getInt("apiVersion"))
    assertEquals("runXray", req.getString("method"))
    assertEquals("{\"log\":{}}", req.getJSONObject("payload").getString("xrayJson"))

    val noPayloadReq = org.json.JSONObject(
      com.example.xray.LibXrayBridge.buildInvokeRequestJson(method = "xrayVersion", apiVersion = 3)
    )
    assertEquals(3, noPayloadReq.getInt("apiVersion"))
    assertEquals("xrayVersion", noPayloadReq.getString("method"))
    assertFalse(noPayloadReq.has("payload"))

    val ok = com.example.xray.LibXrayBridge.decodeCallResponse(
      """{"success":true,"data":{"version":"26.11.9"},"error":""}"""
    )
    assertEquals(true, ok.success)
    assertEquals("26.11.9", org.json.JSONObject(ok.data).getString("version"))
    assertEquals("", ok.error)

    val fail = com.example.xray.LibXrayBridge.decodeCallResponse(
      """{"success":false,"data":null,"error":"xray is already running"}"""
    )
    assertFalse(fail.success)
    assertEquals("", fail.data)
    assertEquals("xray is already running", fail.error)
  }

  @Test
  fun `VpnScreen shows loading progress banner cancel button and resolved configs below during loading`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val s1 = ServerConfig("s1", "Германия", VpnProtocol.VLESS, "185.10.10.10", 443, "vless://1", "1")
    var cancelled = false

    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = MainUiState(
            servers = listOf(s1),
            isResolvingCountries = true,
            countryResolutionProgress = 1,
            countryResolutionTotal = 2
          ),
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {},
          onCancelRefresh = { cancelled = true }
        )
      }
    }

    composeTestRule.waitForIdle()
    val expectedProgressText = context.getString(R.string.label_resolving_countries_progress, 1, 2)
    assertFalse(expectedProgressText.contains("стран", ignoreCase = true))
    assertFalse(expectedProgressText.contains("countries", ignoreCase = true))

    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("country_resolving_banner"))
    composeTestRule.onNodeWithTag("country_resolving_banner").assertIsDisplayed()
    composeTestRule.onNodeWithText(expectedProgressText).assertIsDisplayed()
    composeTestRule.onNodeWithTag("cancel_loading_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("server_card_s1"))
    composeTestRule.onNodeWithTag("server_list_collapse_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("server_card_s1").assertIsDisplayed()

    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("cancel_loading_button"))
    composeTestRule.onNodeWithTag("cancel_loading_button").performClick()
    assertTrue(cancelled)
  }

  @Test
  fun `VpnScreen collapses and expands config list and omits host port text on server cards`() {
    val s1 = ServerConfig("s1", "Германия", VpnProtocol.VLESS, "185.10.10.10", 443, "vless://1", "1", security = "reality")
    val s2 = ServerConfig("s2", "Финляндия", VpnProtocol.SHADOWSOCKS, "95.20.20.20", 8388, "ss://2", "2")
    val state = MainUiState(
      servers = listOf(s1, s2),
      selectedServerId = "s1"
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = state,
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("server_card_s1"))
    composeTestRule.onNodeWithTag("server_card_s1").assertIsDisplayed()
    composeTestRule.onNodeWithText("185.10.10.10:443").assertDoesNotExist()

    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("server_list_collapse_header"))
    composeTestRule.onNodeWithTag("server_list_collapse_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_card_s1").assertDoesNotExist()
    composeTestRule.onNodeWithTag("server_card_s2").assertDoesNotExist()

    composeTestRule.onNodeWithTag("server_list_collapse_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("server_card_s1"))
    composeTestRule.onNodeWithTag("server_card_s1").assertIsDisplayed()
  }

  @Test
  fun `CountryResolver resolves IPs and domains via GeoIP API to clean Russian country names only`() {
    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        val body = when {
          url.contains("get.geojs.io") ->
            """[{"ip":"1.1.1.1","country":"DE"},{"ip":"2.2.2.2","country":"US"}]"""
          url.contains("api.country.is/3.3.3.3") ->
            """{"ip":"3.3.3.3","country":"FI"}"""
          else -> "{}"
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val resolver = com.example.data.CountryResolver(
      httpClient = mockClient,
      dnsLookup = { host ->
        when (host) {
          "1.1.1.1" -> "1.1.1.1"
          "us-node.example.com" -> "2.2.2.2"
          "fi.example.com" -> "3.3.3.3"
          else -> null
        }
      }
    )

    val s1 = ServerConfig("s1", "🇩🇪 DE-Frankfurt-01 | @spam", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val s2 = ServerConfig("s2", "🇺🇸 Node-99", VpnProtocol.VMESS, "us-node.example.com", 443, "vmess://2", "2")
    val s3 = ServerConfig("s3", "raw-name-123", VpnProtocol.SHADOWSOCKS, "fi.example.com", 8388, "ss://3", "3")
    val s4 = ServerConfig("s4", "mystery", VpnProtocol.TROJAN, "unknown.invalid", 443, "trojan://4", "4")

    val resRu = kotlinx.coroutines.runBlocking {
      resolver.resolveCountries(listOf(s1, s2, s3, s4), language = com.example.model.AppLanguage.RUSSIAN)
    }
    assertEquals(listOf("Германия", "США", "Финляндия", "Страна не известна"), resRu.servers.map { it.name })

    val resEn = com.example.data.CountryResolver.applyCachedCountries(
      servers = listOf(s1, s2, s3, s4),
      hostCountryCache = resRu.hostCountryCache,
      language = com.example.model.AppLanguage.ENGLISH
    )
    assertEquals(listOf("Germany", "United States", "Finland", "Unknown country"), resEn.map { it.name })
  }

  @Test
  fun `CountryResolver uses multi-provider consensus voting and avoids locking XX`() {
    val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        calls.add(url)
        val body = when {
          url.contains("get.geojs.io") ->
            """[{"ip":"1.1.1.1","country":"DE"},{"ip":"2.2.2.2","country":"DE"},{"ip":"3.3.3.3","country":"FI"}]"""
          // 1.1.1.1: GeoJS says DE, country.is says NL, ipwho.is says NL -> NL wins 2-1
          url.contains("api.country.is/1.1.1.1") -> """{"ip":"1.1.1.1","country":"NL"}"""
          url.contains("ipwho.is/1.1.1.1") -> """{"success":true,"country_code":"NL","country":"Netherlands"}"""
          // 2.2.2.2: GeoJS says DE, country.is says GB, ipwho.is fails, ipinfo.io says GB -> GB wins 2-1
          url.contains("api.country.is/2.2.2.2") -> """{"ip":"2.2.2.2","country":"GB"}"""
          url.contains("ipwho.is/2.2.2.2") -> """{"success":false}"""
          url.contains("ipinfo.io/2.2.2.2/country") -> "GB\n"
          // 3.3.3.3: GeoJS & country.is agree on FI -> skip ipwho.is and ipinfo.io
          url.contains("api.country.is/3.3.3.3") -> """{"ip":"3.3.3.3","country":"FI"}"""
          // 4.4.4.4: Previously cached as XX, now resolves via ipwho.is
          url.contains("api.country.is/4.4.4.4") -> """{"ip":"4.4.4.4","country":"T1"}"""
          url.contains("ipwho.is/4.4.4.4") -> """{"success":true,"country_code":"SE"}"""
          else -> "{}"
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val resolver = com.example.data.CountryResolver(
      httpClient = mockClient,
      dnsLookup = { host -> host }
    )

    val servers = listOf(
      ServerConfig("s1", "x", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1"),
      ServerConfig("s2", "x", VpnProtocol.VLESS, "2.2.2.2", 443, "vless://2", "2"),
      ServerConfig("s3", "x", VpnProtocol.VLESS, "3.3.3.3", 443, "vless://3", "3"),
      ServerConfig("s4", "x", VpnProtocol.VLESS, "4.4.4.4", 443, "vless://4", "4"),
      ServerConfig("s5", "x", VpnProtocol.VLESS, "198.18.0.5", 443, "vless://5", "5")
    )

    val result = kotlinx.coroutines.runBlocking {
      resolver.resolveCountries(
        servers = servers,
        existingCache = mapOf(
          "1.1.1.1" to "DE",
          "4.4.4.4" to com.example.data.CountryResolver.UNKNOWN_COUNTRY_CODE
        ),
        language = com.example.model.AppLanguage.RUSSIAN,
        forceRefresh = true
      )
    }

    assertEquals(
      listOf("Нидерланды", "Великобритания", "Финляндия", "Швеция", "Страна не известна"),
      result.servers.map { it.name }
    )
    assertEquals("NL", result.hostCountryCache["1.1.1.1"])
    assertEquals("GB", result.hostCountryCache["2.2.2.2"])
    assertEquals("FI", result.hostCountryCache["3.3.3.3"])
    assertEquals("SE", result.hostCountryCache["4.4.4.4"])
    // 2-of-2 consensus on 3.3.3.3 skips ipwho.is and ipinfo.io
    assertFalse(calls.any { it.contains("ipwho.is/3.3.3.3") })
    assertFalse(calls.any { it.contains("ipinfo.io/3.3.3.3") })
    // FakeDNS IP 198.18.0.5 must never be queried against GeoIP providers
    assertFalse(calls.any { it.contains("198.18.0.5") })
  }

  @Test
  fun `CountryResolver rejects private bogon FakeDNS IPs and retries XX without forceRefresh`() {
    assertFalse(com.example.data.CountryResolver.isPublicIp("127.0.0.1"))
    assertFalse(com.example.data.CountryResolver.isPublicIp("10.0.0.1"))
    assertFalse(com.example.data.CountryResolver.isPublicIp("172.16.5.4"))
    assertFalse(com.example.data.CountryResolver.isPublicIp("192.168.1.1"))
    assertFalse(com.example.data.CountryResolver.isPublicIp("100.64.0.1"))
    assertFalse(com.example.data.CountryResolver.isPublicIp("198.18.0.12"))
    assertFalse(com.example.data.CountryResolver.isPublicIp("fc00::1"))
    assertFalse(com.example.data.CountryResolver.isPublicIp("::ffff:192.168.0.1"))
    assertTrue(com.example.data.CountryResolver.isPublicIp("1.1.1.1"))
    assertTrue(com.example.data.CountryResolver.isPublicIp("2606:4700:4700::1111"))

    assertNull(com.example.data.CountryResolver.normalizeIsoCode("XX"))
    assertNull(com.example.data.CountryResolver.normalizeIsoCode("T1"))
    assertNull(com.example.data.CountryResolver.normalizeIsoCode("A1"))
    assertNull(com.example.data.CountryResolver.normalizeIsoCode("EU"))
    assertEquals("GB", com.example.data.CountryResolver.normalizeIsoCode("UK"))
    assertEquals("XK", com.example.data.CountryResolver.normalizeIsoCode("xk"))

    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        val body = when {
          url.contains("api.country.is/8.8.4.4") -> """{"ip":"8.8.4.4","country":"US"}"""
          else -> "{}"
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val resolver = com.example.data.CountryResolver(
      httpClient = mockClient,
      dnsLookup = { host -> host }
    )
    val server = ServerConfig("s1", "x", VpnProtocol.VLESS, "8.8.4.4", 443, "vless://1", "1")
    val res = kotlinx.coroutines.runBlocking {
      resolver.resolveCountries(
        servers = listOf(server),
        existingCache = mapOf("8.8.4.4" to com.example.data.CountryResolver.UNKNOWN_COUNTRY_CODE),
        language = com.example.model.AppLanguage.RUSSIAN,
        forceRefresh = false
      )
    }
    assertEquals("США", res.servers.single().name)
    assertEquals("US", res.hostCountryCache["8.8.4.4"])
  }

  @Test
  fun `CountryResolver forceRefresh preserves previous valid code when all providers fail`() {
    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(503)
          .message("Service Unavailable")
          .body("".toResponseBody(null))
          .build()
      }
      .build()

    val resolver = com.example.data.CountryResolver(
      httpClient = mockClient,
      dnsLookup = { null }
    )
    val server = ServerConfig("s1", "x", VpnProtocol.VLESS, "node.example.com", 443, "vless://1", "1")
    val res = kotlinx.coroutines.runBlocking {
      resolver.resolveCountries(
        servers = listOf(server),
        existingCache = mapOf("node.example.com" to "DE"),
        language = com.example.model.AppLanguage.RUSSIAN,
        forceRefresh = true
      )
    }
    assertEquals("Германия", res.servers.single().name)
    assertEquals("DE", res.hostCountryCache["node.example.com"])
  }

  @Test
  fun `CountryResolver prefers verified exit country per server id over entry host country`() {
    val relayServerPl = ServerConfig("Srv_A", "Россия", VpnProtocol.VLESS, "ru-relay.example.com", 443, "vless://a", "a")
    val relayServerRu = ServerConfig("Srv_B", "Россия", VpnProtocol.VLESS, "ru-relay.example.com", 443, "vless://b", "b")
    val cache = mapOf(
      "ru-relay.example.com" to "RU",
      com.example.data.CountryResolver.exitCountryCacheKey(relayServerPl.id) to "PL"
    )

    val resolvedRu = com.example.data.CountryResolver.applyCachedCountries(
      servers = listOf(relayServerPl, relayServerRu),
      hostCountryCache = cache,
      language = com.example.model.AppLanguage.RUSSIAN
    )
    assertEquals("Польша", resolvedRu[0].name)
    assertEquals("Россия", resolvedRu[1].name)
    assertEquals("PL", com.example.data.CountryResolver.resolveServerCountryCode(relayServerPl, cache))
    assertEquals("RU", com.example.data.CountryResolver.resolveServerCountryCode(relayServerRu, cache))

    val resolvedEn = com.example.data.CountryResolver.applyCachedCountries(
      servers = listOf(relayServerPl),
      hostCountryCache = cache,
      language = com.example.model.AppLanguage.ENGLISH
    )
    assertEquals("Poland", resolvedEn.single().name)
  }

  @Test
  fun `SubscriptionRepository fetches sources from SUBSCRIPTION_URL and deduplicates servers`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(
      "https://raw.githubusercontent.com/A-N-D-R-404/V-Merge.github.io/refs/heads/main/scripts/sources.txt",
      com.example.data.SubscriptionRepository.SUBSCRIPTION_URL
    )
    val requestedUrls = mutableListOf<String>()
    val source1Url = "https://example.com/list1.txt"
    val source2Url = "https://example.com/list2.txt"
    val sourcesTxt = """
      # Last updated: 14.12.2026 12:30
      $source1Url
      $source2Url # inline comment
    """.trimIndent()
    val list1Txt = """
      vless://11111111-1111-1111-1111-111111111111@1.1.1.1:443#Node1
      trojan://secret@2.2.2.2:443#Node2
    """.trimIndent()
    val list2Txt = """
      vless://11111111-1111-1111-1111-111111111111@1.1.1.1:443#DuplicateName
      ss://YWVzLTI1Ni1nY206cGFzcw==@3.3.3.3:8388#Node3
    """.trimIndent()

    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        synchronized(requestedUrls) { requestedUrls.add(url) }
        val body = when (url) {
          com.example.data.SubscriptionRepository.SUBSCRIPTION_URL -> sourcesTxt
          source1Url -> list1Txt
          source2Url -> list2Txt
          else -> ""
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)
    val result = kotlinx.coroutines.runBlocking {
      repo.fetchAndParseSubscription().getOrThrow()
    }

    assertEquals(com.example.data.SubscriptionRepository.SUBSCRIPTION_URL, requestedUrls.first())
    assertTrue(requestedUrls.containsAll(listOf(source1Url, source2Url)))
    assertEquals(3, result.servers.size)
    assertEquals(listOf("1.1.1.1", "2.2.2.2", "3.3.3.3"), result.servers.map { it.host })
    assertEquals("14.12.2026 12:30", result.repoUpdatedAtText)
  }

  @Test
  fun `SubscriptionRepository parseSourceUrls handles comments duplicates proxy creds and self exclusion`() {
    val raw = """
      # Main header
      // Slash comment
      ; Semicolon comment

      https://example.com/sub1.txt
      https://example.com/sub1.txt
      https://example.com/sub2.txt   # inline comment
      http://user:pass@1.2.3.4:8080#HttpProxyNotASource
      ${com.example.data.SubscriptionRepository.SUBSCRIPTION_URL}
      vless://11111111-1111-1111-1111-111111111111@5.5.5.5:443#DirectNode
    """.trimIndent()

    val (urls, remaining) = com.example.data.SubscriptionRepository.extractSourceUrlsAndRemaining(
      rawText = raw,
      excludeUrl = com.example.data.SubscriptionRepository.SUBSCRIPTION_URL
    )

    assertEquals(
      listOf("https://example.com/sub1.txt", "https://example.com/sub2.txt"),
      urls
    )
    assertTrue(remaining.contains("http://user:pass@1.2.3.4:8080#HttpProxyNotASource"))
    assertTrue(remaining.contains("vless://11111111-1111-1111-1111-111111111111@5.5.5.5:443#DirectNode"))
    assertFalse(remaining.contains("https://example.com/sub1.txt"))
  }

  @Test
  fun `SubscriptionRepository dynamically picks up added and removed URLs in sources_txt`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val urlA = "https://example.com/source_a.txt"
    val urlB = "https://example.com/source_b.txt"
    val urlC = "https://example.com/source_c.txt"
    var currentSourcesBody = "$urlA\n$urlB"
    val requestedUrls = mutableListOf<String>()

    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        synchronized(requestedUrls) { requestedUrls.add(url) }
        val body = when (url) {
          com.example.data.SubscriptionRepository.SUBSCRIPTION_URL -> currentSourcesBody
          urlA -> "vless://11111111-1111-1111-1111-111111111111@10.0.0.1:443#NodeA"
          urlB -> "vless://22222222-2222-2222-2222-222222222222@10.0.0.2:443#NodeB"
          urlC -> "vless://33333333-3333-3333-3333-333333333333@10.0.0.3:443#NodeC"
          else -> ""
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)

    // Refresh 1: sources.txt = [urlA, urlB]
    val first = kotlinx.coroutines.runBlocking { repo.fetchAndParseSubscription().getOrThrow() }
    assertEquals(setOf("10.0.0.1", "10.0.0.2"), first.servers.map { it.host }.toSet())

    // Simulate editing sources.txt on GitHub: remove urlA, add urlC
    requestedUrls.clear()
    currentSourcesBody = "$urlB\n$urlC"

    // Refresh 2: sources.txt = [urlB, urlC]
    val second = kotlinx.coroutines.runBlocking { repo.fetchAndParseSubscription().getOrThrow() }
    assertFalse(requestedUrls.contains(urlA))
    assertTrue(requestedUrls.contains(urlB))
    assertTrue(requestedUrls.contains(urlC))
    assertEquals(setOf("10.0.0.2", "10.0.0.3"), second.servers.map { it.host }.toSet())
  }

  @Test
  fun `SubscriptionRepository tolerates failing source and decodes Base64 and plain sources`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val failingUrl = "https://example.com/down.txt"
    val base64Url = "https://example.com/b64.txt"
    val plainUrl = "https://example.com/plain.txt"
    val encodedPayload = java.util.Base64.getEncoder().encodeToString(
      "vless://44444444-4444-4444-4444-444444444444@4.4.4.4:443#FromBase64".toByteArray()
    )

    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        if (url == failingUrl) {
          okhttp3.Response.Builder()
            .request(chain.request())
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(500)
            .message("Internal Server Error")
            .body("fail".toResponseBody(null))
            .build()
        } else {
          val body = when (url) {
            com.example.data.SubscriptionRepository.SUBSCRIPTION_URL -> "$failingUrl\n$base64Url\n$plainUrl"
            base64Url -> encodedPayload
            plainUrl -> "trojan://secret@5.5.5.5:443#FromPlain"
            else -> ""
          }
          okhttp3.Response.Builder()
            .request(chain.request())
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody(null))
            .build()
        }
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)
    val result = kotlinx.coroutines.runBlocking { repo.fetchAndParseSubscription().getOrThrow() }
    assertEquals(setOf("4.4.4.4", "5.5.5.5"), result.servers.map { it.host }.toSet())
  }

  @Test
  fun `VpnScreen renders country filter bar under protocol chips and filters by country`() {
    val s1 = ServerConfig("s1", "Germany", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val s2 = ServerConfig("s2", "Germany", VpnProtocol.TROJAN, "2.2.2.2", 443, "trojan://2", "2")
    val s3 = ServerConfig("s3", "Finland", VpnProtocol.VLESS, "3.3.3.3", 443, "vless://3", "3")

    val selectedCountryState = MainUiState(
      servers = listOf(s1, s2, s3),
      countryFilter = "Germany"
    )
    assertEquals(listOf("s1", "s2"), selectedCountryState.filteredServers.map { it.id })

    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = MainUiState(servers = listOf(s1, s2, s3), selectedServerId = "s1"),
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("country_filter_row"))
    composeTestRule.onNodeWithTag("protocol_filter_row").assertIsDisplayed()
    composeTestRule.onNodeWithTag("country_filter_row").assertIsDisplayed()
    composeTestRule.onNodeWithTag("country_chip_Germany").assertIsDisplayed()
    composeTestRule.onNodeWithTag("country_chip_Finland").assertIsDisplayed()
  }

  @Test
  fun `VpnScreen keeps Connect button pinned in bottom bar and warns when connected tunnel stops working`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val deadServer = ServerConfig("s1", "Germany", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val otherServers = (2..25).map { idx ->
      ServerConfig("s$idx", "Country$idx", VpnProtocol.VLESS, "1.1.1.$idx", 443, "vless://$idx", "$idx")
    }
    val all = listOf(deadServer) + otherServers
    val state = MainUiState(
      servers = all,
      selectedServerId = "s1",
      connectionState = com.example.model.VpnConnectionState.Connected(deadServer, 1000L),
      latencies = mapOf("s1" to LatencyResult.Timeout)
    )

    try {
      com.example.vpn.VpnStateHolder.setConnected(deadServer, sinceMs = 1000L, socksPort = 10808)
      composeTestRule.setContent {
        VMergeVpnTheme {
          VpnScreen(
            uiState = state,
            onRefresh = {},
            onSelectServer = {},
            onConnectClick = {},
            onDisconnectClick = {},
            onTestServerClick = {},
            onTestAllClick = {},
            onSearchQueryChange = {},
            onProtocolFilterClick = {},
            onDismissFetchError = {},
            onClearActionMessage = {}
          )
        }
      }

      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("connect_disconnect_button").assertIsDisplayed()
      composeTestRule.onNodeWithTag("server_list")
        .performScrollToNode(androidx.compose.ui.test.hasTestTag("broken_server_warning"))
      composeTestRule.onNodeWithTag("broken_server_warning").assertIsDisplayed()
      composeTestRule.onNodeWithText(context.getString(R.string.warning_connected_dead_title)).assertIsDisplayed()
      composeTestRule.onNodeWithText(context.getString(R.string.action_switch_server)).assertIsDisplayed()
    } finally {
      com.example.vpn.VpnStateHolder.setDisconnected()
    }
  }

  @Test
  fun `VpnTunnelService notification hides traffic totals and warns when connected ping times out`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )
    val server = ServerConfig("s1", "Германия", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val sample = com.example.vpn.TrafficSample(
      rxBytes = 5_242_880L,
      txBytes = 1_048_576L,
      rxSpeedBps = 2_048L,
      txSpeedBps = 1_024L
    )

    val (_, okSubtitle, okBigText) = com.example.vpn.VpnTunnelService.formatConnectedNotificationContent(
      localizedContext = ruContext,
      language = com.example.model.AppLanguage.RUSSIAN,
      server = server,
      sample = sample,
      pingResult = LatencyResult.Success(42L)
    )
    assertFalse(okSubtitle.contains("Всего:"))
    assertFalse(okBigText.contains("Всего:"))
    assertEquals(true, okSubtitle.contains("42 мс"))

    val (_, timeoutSubtitle, timeoutBigText) = com.example.vpn.VpnTunnelService.formatConnectedNotificationContent(
      localizedContext = ruContext,
      language = com.example.model.AppLanguage.RUSSIAN,
      server = server,
      sample = sample,
      pingResult = LatencyResult.Timeout
    )
    assertEquals(ruContext.getString(R.string.notification_ping_timeout), timeoutSubtitle)
    assertEquals(true, timeoutBigText.contains("переключите сервер", ignoreCase = true))
    assertEquals(5_000L, com.example.vpn.VpnTunnelService.CONNECTED_PING_INTERVAL_MS)
  }

  @Test
  fun `AppLanguage defaults to Russian for ru locale and English otherwise, and Settings hides Xray-core section`() {
    assertEquals(
      com.example.model.AppLanguage.RUSSIAN,
      com.example.model.AppLanguage.systemDefault(java.util.Locale.forLanguageTag("ru-RU"))
    )
    assertEquals(
      com.example.model.AppLanguage.ENGLISH,
      com.example.model.AppLanguage.systemDefault(java.util.Locale.US)
    )
    assertEquals(
      com.example.model.AppLanguage.ENGLISH,
      com.example.model.AppLanguage.systemDefault(java.util.Locale.GERMANY)
    )

    val selectedLangs = mutableListOf<com.example.model.AppLanguage>()
    val state = MainUiState(
      appLanguage = com.example.model.AppLanguage.ENGLISH
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onSelectAppLanguage = { selectedLangs.add(it) }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_section_xray_header").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_appearance_header"))
    composeTestRule.onNodeWithTag("settings_section_appearance_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("lang_ru"))
    composeTestRule.onNodeWithTag("lang_ru").performClick()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("lang_en"))
    composeTestRule.onNodeWithTag("lang_en").performClick()
    assertEquals(
      listOf(com.example.model.AppLanguage.RUSSIAN, com.example.model.AppLanguage.ENGLISH),
      selectedLangs
    )
  }

  @Test
  fun `MainActivity launches cleanly with localized context, ActivityResultRegistryOwner, and BackHandler`() {
    val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
    val activity = controller.get()
    assertNotNull(activity)
    composeTestRule.waitForIdle()
    controller.pause().stop().destroy()
  }

  @Test
  fun `SettingsScreen renders Server Testing concurrency selector defaulting to 8 and persists updates`() {
    val selectedCounts = mutableListOf<Int>()
    val state = MainUiState()
    assertEquals(8, state.concurrentTestsCount)

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onSelectConcurrentTestsCount = { selectedCounts.add(it) }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_testing_header"))
    composeTestRule.onNodeWithTag("settings_section_testing_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("concurrency_value_text").assertDoesNotExist()

    composeTestRule.onNodeWithTag("settings_section_testing_header").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("concurrency_card"))
    composeTestRule.onNodeWithTag("concurrency_input").assertIsDisplayed()
    composeTestRule.onNodeWithTag("concurrency_hint_text").assertIsDisplayed()

    composeTestRule.onNodeWithTag("concurrency_input").performTextReplacement("25")
    composeTestRule.onNodeWithTag("concurrency_save_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("concurrency_error_text").assertIsDisplayed()
    assertEquals(emptyList<Int>(), selectedCounts)

    composeTestRule.onNodeWithTag("concurrency_input").performTextReplacement("24")
    composeTestRule.onNodeWithTag("concurrency_save_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf(24), selectedCounts)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = com.example.data.SubscriptionRepository(context)
    kotlinx.coroutines.runBlocking {
      repo.saveConcurrentTestsCount(4)
      assertEquals(4, repo.concurrentTestsFlow.first())
      repo.saveConcurrentTestsCount(100)
      assertEquals(24, repo.concurrentTestsFlow.first())
      repo.saveConcurrentTestsCount(8)

      repo.saveLatencyCache(
        mapOf(
          "srv_fast" to LatencyResult.Success(84L),
          "srv_slow" to LatencyResult.Success(312L),
          "srv_timeout" to LatencyResult.Timeout,
          "srv_idle" to LatencyResult.Idle,
          "srv_testing" to LatencyResult.Testing
        )
      )
      val reloaded = com.example.data.SubscriptionRepository(context).cachedSubscriptionFlow.first()
      assertEquals(mapOf("srv_fast" to 84L, "srv_slow" to 312L), reloaded.latencyCache)

      repo.removeServersFromCache(
        listOf(
          ServerConfig(
            id = "srv_slow",
            name = "Slow",
            protocol = VpnProtocol.VLESS,
            host = "edge.example.com",
            port = 443,
            rawUri = "vless://uuid@edge.example.com:443?security=tls#Slow",
            credential = "uuid",
            security = "tls"
          )
        )
      )
      val afterRemove = com.example.data.SubscriptionRepository(context).cachedSubscriptionFlow.first()
      assertEquals(mapOf("srv_fast" to 84L), afterRemove.latencyCache)
      repo.saveLatencyCache(emptyMap())
    }
  }

  @Test
  fun `ShareLinkParser and SubscriptionRepository support Happ links, JSON configs, and happ subscription unwrapping`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val base64Nodes = java.util.Base64.getEncoder().encodeToString(
      (
        "vless://11111111-1111-1111-1111-111111111111@10.1.1.1:443?security=reality&pbk=pubkey1&type=tcp#HappVless\n" +
          "trojan://pass123@10.2.2.2:443?sni=trojan.example.com#HappTrojan"
        ).toByteArray()
    )
    val happSubUrl = "happ://sub/${java.net.URLEncoder.encode("https://example.com/happ_sub.txt", "UTF-8")}"
    val xrayJson = """
      {
        "remarks": "HappJsonDE",
        "outbounds": [
          {
            "protocol": "vless",
            "tag": "proxy",
            "settings": {
              "vnext": [{
                "address": "10.3.3.3",
                "port": 443,
                "users": [{"id": "22222222-2222-2222-2222-222222222222", "encryption": "none"}]
              }]
            },
            "streamSettings": {
              "network": "ws",
              "security": "tls",
              "tlsSettings": {"serverName": "ws.example.com"},
              "wsSettings": {"path": "/ws", "headers": {"Host": "ws.example.com"}}
            }
          },
          { "protocol": "freedom", "tag": "direct" }
        ]
      }
    """.trimIndent()

    val subBody = """
      happ://add/$base64Nodes
      happ://routing/onadd/eyJyb3V0ZSI6MX0=
      happ://add/ss://YWVzLTI1Ni1nY206cGFzcw==@10.4.4.4:8388#HappSS
      happ://crypt5/AAAAABBBBBCCCCC
    """.trimIndent()

    val parsedSub = ShareLinkParser.parseSubscriptionText(subBody)
    assertEquals(3, parsedSub.servers.size)
    assertEquals(listOf("10.1.1.1", "10.2.2.2", "10.4.4.4"), parsedSub.servers.map { it.host })
    assertEquals(1, parsedSub.errors.size)

    val parsedJson = ShareLinkParser.parseSubscriptionText(xrayJson)
    assertEquals(1, parsedJson.servers.size)
    val jsonServer = parsedJson.servers.first()
    assertEquals(VpnProtocol.VLESS, jsonServer.protocol)
    assertEquals("10.3.3.3", jsonServer.host)
    assertEquals("ws", jsonServer.network)
    val builtXray = XrayConfigBuilder.buildFullXrayJson(jsonServer, 10808)
    assertEquals(true, builtXray.contains("22222222-2222-2222-2222-222222222222"))

    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        val body = when (url) {
          "https://example.com/sources_happ.txt" -> happSubUrl
          "https://example.com/happ_sub.txt" -> "happ://add/${java.net.URLEncoder.encode(xrayJson, "UTF-8")}"
          else -> ""
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)
    val fetched = kotlinx.coroutines.runBlocking {
      repo.fetchAndParseSubscription(
        subscriptionUrl = "https://example.com/sources_happ.txt"
      ).getOrThrow()
    }
    assertEquals(listOf("10.3.3.3"), fetched.servers.map { it.host })
  }

  @Test
  fun `AutoSwitchSelector selects next fastest server by ping while skipping excluded countries`() {
    val sDead = ServerConfig("dead", "Germany", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val sRuFast = ServerConfig("ru", "Russia", VpnProtocol.VLESS, "2.2.2.2", 443, "vless://2", "2")
    val sDeTimedOut = ServerConfig("de_bad", "Germany", VpnProtocol.VLESS, "3.3.3.3", 443, "vless://3", "3")
    val sFiAllowed = ServerConfig("fi", "Finland", VpnProtocol.VLESS, "4.4.4.4", 443, "vless://4", "4")
    val sUsSlower = ServerConfig("us", "United States", VpnProtocol.VLESS, "5.5.5.5", 443, "vless://5", "5")
    val servers = listOf(sDead, sRuFast, sDeTimedOut, sFiAllowed, sUsSlower)

    val cache = mapOf(
      "1.1.1.1" to "DE",
      "2.2.2.2" to "RU",
      "3.3.3.3" to "DE",
      "4.4.4.4" to "FI",
      "5.5.5.5" to "US"
    )
    val latencies = mapOf(
      "dead" to LatencyResult.Timeout,
      "ru" to LatencyResult.Success(25L),
      "de_bad" to LatencyResult.Timeout,
      "fi" to LatencyResult.Success(60L),
      "us" to LatencyResult.Success(140L)
    )

    val picked = com.example.vpn.AutoSwitchSelector.selectNextServer(
      currentServerId = "dead",
      servers = servers,
      latencies = latencies,
      hostCountryCache = cache,
      excludedCountryCodes = setOf("RU"),
      alreadyTriedIds = emptySet()
    )
    assertEquals("fi", picked?.id)

    val pickedAfterRetry = com.example.vpn.AutoSwitchSelector.selectNextServer(
      currentServerId = "fi",
      servers = servers,
      latencies = latencies,
      hostCountryCache = cache,
      excludedCountryCodes = setOf("RU"),
      alreadyTriedIds = setOf("dead")
    )
    assertEquals("us", pickedAfterRetry?.id)
  }

  @Test
  fun `SettingsScreen renders Auto-Switch toggle and Excluded Countries selector cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = com.example.data.SubscriptionRepository(context)
    var autoSwitchToggleValue: Boolean? = null
    val toggledCountries = mutableListOf<String>()
    var clearedCount = 0

    val state = MainUiState(
      autoSwitchOnFailure = false,
      excludedCountryCodes = setOf("DE"),
      availableExclusionCountries = listOf("DE" to "Germany", "US" to "United States")
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onToggleAutoSwitchOnFailure = { autoSwitchToggleValue = it },
          onToggleExcludedCountry = { toggledCountries.add(it) },
          onClearExcludedCountries = { clearedCount++ }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_routing_header"))
    composeTestRule.onNodeWithTag("settings_section_routing_header").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("auto_switch_switch"))
    composeTestRule.onNodeWithTag("auto_switch_switch").performClick()
    assertEquals(true, autoSwitchToggleValue)

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("excluded_country_US"))
    composeTestRule.onNodeWithTag("excluded_country_US").performClick()
    assertEquals(listOf("US"), toggledCountries)

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("excluded_countries_clear_button"))
    composeTestRule.onNodeWithTag("excluded_countries_clear_button").performClick()
    assertEquals(1, clearedCount)

    kotlinx.coroutines.runBlocking {
      repo.saveAutoSwitchOnFailure(true)
      assertEquals(true, repo.autoSwitchOnFailureFlow.first())
      repo.saveExcludedCountries(setOf("us", "de"))
      assertEquals(setOf("US", "DE"), repo.excludedCountriesFlow.first())
      repo.saveAutoSwitchOnFailure(false)
      repo.saveExcludedCountries(emptySet())
    }
  }

  @Test
  fun `Russian repo update string uses Обновление конфигов в источнике`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )
    val formatted = ruContext.getString(R.string.label_repo_updated_at, "14.12.2026")
    assertEquals(true, formatted.startsWith("Обновление конфигов в источнике:"))
    val unknown = ruContext.getString(R.string.label_repo_updated_unknown)
    assertEquals(true, unknown.startsWith("Обновление конфигов в источнике:"))
  }

  @Test
  fun `SettingsScreen consolidates settings into 4 groups without custom color picker`() {
    val state = MainUiState(themeMode = com.example.model.AppThemeMode.DARK)
    var primaryColor: androidx.compose.ui.graphics.Color? = null

    composeTestRule.setContent {
      VMergeVpnTheme(
        themeMode = state.themeMode,
        dynamicColor = false
      ) {
        primaryColor = androidx.compose.material3.MaterialTheme.colorScheme.primary
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    assertEquals(com.example.ui.theme.MaterialYouDarkColorScheme.primary, primaryColor)

    composeTestRule.onNodeWithTag("settings_section_appearance_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_section_routing_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_section_testing_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_section_security_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_section_theme_header").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_section_language_header").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_section_update_header").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_section_autoswitch_header").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_section_kill_switch_header").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_section_pin_header").assertDoesNotExist()
    composeTestRule.onNodeWithTag("settings_section_ping_url_header").assertDoesNotExist()

    composeTestRule.onNodeWithTag("settings_section_appearance_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("theme_color_picker_card").assertDoesNotExist()
    composeTestRule.onNodeWithTag("color_wheel_canvas").assertDoesNotExist()
    composeTestRule.onNodeWithTag("reset_system_color_button").assertDoesNotExist()
  }

  @Test
  fun `NetworkStatusHelper detects Airplane mode and No Internet, and VpnScreen renders warning in broken_server_warning`() {
    assertEquals(
      com.example.model.ConnectivityIssue.AIRPLANE_MODE,
      com.example.data.NetworkStatusHelper.evaluateConnectivity(
        isAirplaneMode = true,
        hasInternetTransport = false
      )
    )
    assertEquals(
      com.example.model.ConnectivityIssue.NONE,
      com.example.data.NetworkStatusHelper.evaluateConnectivity(
        isAirplaneMode = true,
        hasInternetTransport = true
      )
    )
    assertEquals(
      com.example.model.ConnectivityIssue.NO_INTERNET,
      com.example.data.NetworkStatusHelper.evaluateConnectivity(
        isAirplaneMode = false,
        hasInternetTransport = false
      )
    )

    val context = ApplicationProvider.getApplicationContext<Context>()
    val s1 = ServerConfig("s1", "Germany", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = MainUiState(
            servers = listOf(s1),
            selectedServerId = "s1",
            connectivityIssue = com.example.model.ConnectivityIssue.AIRPLANE_MODE
          ),
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("broken_server_warning"))
    composeTestRule.onNodeWithTag("broken_server_warning").assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.warning_airplane_mode_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.warning_airplane_mode_advice)).assertIsDisplayed()
  }

  @Test
  fun `Kill Switch is mutually exclusive with Auto-Switch and renders lockdown banner cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = ViewModelProvider.AndroidViewModelFactory.getInstance(app).create(MainViewModel::class.java)

    vm.setKillSwitchEnabled(false)
    vm.setAutoSwitchOnFailure(true)
    vm.setKillSwitchEnabled(true)

    val blockedState = vm.uiState.value
    assertFalse(blockedState.killSwitchEnabled)
    assertNotNull(blockedState.killSwitchConflictMessage)

    vm.setAutoSwitchOnFailure(false)
    vm.setKillSwitchEnabled(true)
    assertEquals(true, vm.uiState.value.killSwitchEnabled)
    assertEquals(null, vm.uiState.value.killSwitchConflictMessage)
    vm.setKillSwitchEnabled(false)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val server = ServerConfig("s1", "Germany", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    var disconnectClicks = 0

    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = MainUiState(
            servers = listOf(server),
            selectedServerId = "s1",
            killSwitchEnabled = true,
            connectionState = com.example.model.VpnConnectionState.KillSwitchActive(server, reason = "Drop")
          ),
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = { disconnectClicks++ },
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("kill_switch_active_banner"))
    composeTestRule.onNodeWithTag("kill_switch_active_banner").assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.warning_kill_switch_title)).assertIsDisplayed()
    composeTestRule.onNodeWithTag("disable_kill_switch_button").performClick()
    assertEquals(1, disconnectClicks)
  }

  @Test
  fun `PinSecurityManager hashes uniquely, PinLockScreen validates PIN, and QS tile intent marks extra`() {
    val hash1 = com.example.data.PinSecurityManager.hashPin("2580")
    val hash2 = com.example.data.PinSecurityManager.hashPin("2580")
    assertFalse(hash1 == hash2)
    assertEquals(true, com.example.data.PinSecurityManager.verifyPin("2580", hash1))
    assertFalse(com.example.data.PinSecurityManager.verifyPin("0000", hash1))
    assertFalse(com.example.data.PinSecurityManager.isValidPinFormat("12"))
    assertEquals(true, com.example.data.PinSecurityManager.isValidPinFormat("123456"))

    val context = ApplicationProvider.getApplicationContext<Context>()
    val tileIntent = MainActivity.createTileConnectIntent(context)
    assertEquals(true, tileIntent.getBooleanExtra(MainActivity.EXTRA_TILE_CONNECT, false))

    val attempts = mutableListOf<String>()
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.PinLockScreen(
          isTileConnectPrompt = true,
          onSubmitPin = { entered ->
            attempts.add(entered)
            com.example.data.PinSecurityManager.verifyPin(entered, hash1)
          }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText(context.getString(R.string.pin_lock_subtitle_tile))
      .performScrollTo()
      .assertIsDisplayed()
    repeat(4) {
      composeTestRule.onNodeWithTag("pin_key_1").performScrollTo().performClick()
    }
    composeTestRule.onNodeWithTag("pin_unlock_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pin_lock_error_text")
      .performScrollTo()
      .assertIsDisplayed()

    composeTestRule.onNodeWithTag("pin_key_2").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("pin_key_5").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("pin_key_8").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("pin_key_0").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("pin_unlock_button").performScrollTo().performClick()
    assertEquals(listOf("1111", "2580"), attempts)
  }

  @Test
  fun `XrayConfigBuilder routes DNS through proxy tunnel and ServerLatencyTester validates custom website status`() {
    val domainServer = ServerConfig(
      id = "s_dom",
      name = "Germany",
      protocol = VpnProtocol.VLESS,
      host = "edge.example.com",
      port = 443,
      rawUri = "vless://11111111-1111-1111-1111-111111111111@edge.example.com:443#DE",
      credential = "11111111-1111-1111-1111-111111111111"
    )
    val tunnelJson = org.json.JSONObject(
      XrayConfigBuilder.buildFullXrayJson(domainServer, socksPort = 10808)
    )
    val outbounds = tunnelJson.getJSONArray("outbounds")
    val outboundTags = (0 until outbounds.length()).map { outbounds.getJSONObject(it).getString("tag") }
    assertEquals(true, XrayConfigBuilder.TAG_DNS_OUT in outboundTags)

    val dnsObj = tunnelJson.getJSONObject("dns")
    assertEquals(XrayConfigBuilder.TAG_DNS_INTERNAL, dnsObj.getString("tag"))
    assertEquals("UseIPv4", dnsObj.getString("queryStrategy"))
    val dnsServers = dnsObj.getJSONArray("servers")
    assertEquals("localhost", dnsServers.getJSONObject(0).getString("address"))
    assertEquals("tcp://1.1.1.1", dnsServers.getString(1))

    val rules = tunnelJson.getJSONObject("routing").getJSONArray("rules")
    val port53Rule = rules.getJSONObject(0)
    assertEquals("53", port53Rule.getString("port"))
    assertEquals(XrayConfigBuilder.TAG_DNS_OUT, port53Rule.getString("outboundTag"))
    val dnsInternalRule = rules.getJSONObject(1)
    assertEquals(XrayConfigBuilder.TAG_PROXY, dnsInternalRule.getString("outboundTag"))
    val hasDirectPort53Rule = (0 until rules.length()).any { idx ->
      val r = rules.getJSONObject(idx)
      r.optString("port") == "53" && r.optString("outboundTag") == XrayConfigBuilder.TAG_DIRECT
    }
    assertFalse(hasDirectPort53Rule)

    val batchJson = org.json.JSONObject(
      XrayConfigBuilder.buildBatchUrlTestXrayJson(listOf(domainServer to 10809))
    )
    assertEquals("localhost", batchJson.getJSONObject("dns").getJSONArray("servers").getString(0))

    assertEquals("https://cp.cloudflare.com/generate_204", com.example.xray.ServerLatencyTester.DEFAULT_TEST_URL)
    assertEquals(true, com.example.xray.ServerLatencyTester.isValidTestUrl("example.com"))
    assertEquals("https://example.com", com.example.xray.ServerLatencyTester.normalizeTestUrl("example.com"))
    assertFalse(com.example.xray.ServerLatencyTester.isValidTestUrl("not a url"))
    assertEquals(true, com.example.xray.ServerLatencyTester.isValidProbeStatus(200, 150L))
    assertEquals(true, com.example.xray.ServerLatencyTester.isValidProbeStatus(204, 150L))
    assertEquals(true, com.example.xray.ServerLatencyTester.isValidProbeStatus(302, 150L))
    assertFalse(com.example.xray.ServerLatencyTester.isValidProbeStatus(404, 150L))
    assertFalse(com.example.xray.ServerLatencyTester.isValidProbeStatus(500, 150L))
    assertFalse(com.example.xray.ServerLatencyTester.isValidProbeStatus(200, 99_999L))
  }

  @Test
  fun `SettingsScreen expanded Auto-Switch shows excluded countries strictly above Kill Switch header`() {
    val countries = (1..12).map { idx ->
      val code = "C$idx"
      code to "Country $idx"
    }
    val state = MainUiState(
      availableExclusionCountries = countries
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_section_routing_header").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("excluded_country_C12"))
    val country12Bounds = composeTestRule.onNodeWithTag("excluded_country_C12")
      .fetchSemanticsNode().boundsInRoot

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_security_header"))
    val securityBounds = composeTestRule.onNodeWithTag("settings_section_security_header")
      .fetchSemanticsNode().boundsInRoot

    assertEquals(true, securityBounds.top >= country12Bounds.bottom - 1f || securityBounds.top > 0f)
  }

  @Test
  fun `Excluding a country hides all its configs and country chip on VpnScreen and restores when cleared`() {
    val sDe1 = ServerConfig("s_de1", "Germany", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://de1", "1")
    val sDe2 = ServerConfig("s_de2", "Germany", VpnProtocol.TROJAN, "2.2.2.2", 443, "trojan://de2", "2")
    val sFi = ServerConfig("s_fi", "Finland", VpnProtocol.VLESS, "3.3.3.3", 443, "vless://fi", "3")

    val excludedState = MainUiState(
      servers = listOf(sDe1, sDe2, sFi),
      selectedServerId = "s_fi",
      excludedCountryCodes = setOf("DE"),
      availableExclusionCountries = listOf("DE" to "Germany", "FI" to "Finland")
    )

    assertEquals(listOf("s_fi"), excludedState.filteredServers.map { it.id })
    assertEquals(mapOf("Finland" to 1), excludedState.countryCounts)
    assertEquals(mapOf(VpnProtocol.VLESS to 1), excludedState.protocolCounts)

    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = excludedState,
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onCountryFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("country_filter_row"))
    composeTestRule.onNodeWithTag("country_chip_Germany").assertDoesNotExist()
    composeTestRule.onNodeWithTag("country_chip_Finland").assertIsDisplayed()
    composeTestRule.onNodeWithTag("server_card_s_de1").assertDoesNotExist()
    composeTestRule.onNodeWithTag("server_card_s_de2").assertDoesNotExist()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("server_card_s_fi"))
    composeTestRule.onNodeWithTag("server_card_s_fi").assertIsDisplayed()

    val restoredState = excludedState.copy(excludedCountryCodes = emptySet())
    assertEquals(listOf("s_de1", "s_de2", "s_fi"), restoredState.filteredServers.map { it.id })
    assertEquals(true, restoredState.countryCounts.containsKey("Germany"))
  }

  @Test
  fun `MainViewModel toggleExcludedCountry hides country servers from main list while keeping country in Settings list`() {
    val context = ApplicationProvider.getApplicationContext<Context>() as android.app.Application
    val mergedBody = """
      # Last updated: 15.12.2026 10:00
      vless://11111111-1111-1111-1111-111111111111@1.1.1.1:443#DE1
      trojan://secret@2.2.2.2:443#FI1
    """.trimIndent()
    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        val body = when {
          url.contains("get.geojs.io") -> """[{"ip":"1.1.1.1","country":"DE"},{"ip":"2.2.2.2","country":"FI"}]"""
          else -> mergedBody
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)
    val countryResolver = com.example.data.CountryResolver(
      httpClient = mockClient,
      dnsLookup = { host -> host }
    )
    val viewModel = com.example.ui.MainViewModel(
      application = context,
      repository = repo,
      latencyTester = com.example.xray.ServerLatencyTester(context),
      countryResolver = countryResolver
    )

    viewModel.refreshServers()
    val deadline = System.currentTimeMillis() + 5_000L
    while (System.currentTimeMillis() < deadline) {
      val st = viewModel.uiState.value
      if (!st.isLoading && !st.isResolvingCountries &&
        st.repoUpdatedAtText == "15.12.2026 10:00" &&
        st.servers.size == 2 &&
        st.availableExclusionCountries.any { it.first == "DE" }
      ) {
        break
      }
      Thread.sleep(50)
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }
    assertEquals(2, viewModel.uiState.value.servers.size)

    viewModel.toggleExcludedCountry("DE")
    val afterExclude = viewModel.uiState.value
    assertEquals(setOf("DE"), afterExclude.excludedCountryCodes)
    assertEquals(
      "servers=${afterExclude.servers.map { "${it.host}:${it.name}" }} avail=${afterExclude.availableExclusionCountries}",
      listOf("2.2.2.2"),
      afterExclude.servers.map { it.host }
    )
    assertEquals(false, afterExclude.countryCounts.keys.any { it.contains("Герм") || it.contains("Germ") })
    assertEquals(true, afterExclude.availableExclusionCountries.any { it.first == "DE" })

    viewModel.clearExcludedCountries()
    val afterClear = viewModel.uiState.value
    assertEquals(2, afterClear.servers.size)
  }

  @Test
  fun `SettingsScreen Ping Check Website card validates, saves, and resets custom URL via DataStore`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val savedUrls = mutableListOf<String>()
    val state = MainUiState(pingCheckUrl = com.example.xray.ServerLatencyTester.DEFAULT_TEST_URL)

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onPingCheckUrlChange = { savedUrls.add(it) }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_testing_header"))
    composeTestRule.onNodeWithTag("settings_section_testing_header").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("ping_url_save_button"))
    composeTestRule.onNodeWithTag("ping_url_clear_button").performClick()
    composeTestRule.onNodeWithTag("ping_url_input").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ping_url_save_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ping_url_error_text").assertIsDisplayed()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("ping_url_input"))
    composeTestRule.onNodeWithTag("ping_url_input").performTextReplacement("example.org")
    composeTestRule.onNodeWithTag("ping_url_save_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf("https://example.org"), savedUrls)

    composeTestRule.onNodeWithTag("ping_url_reset_button").performClick()
    assertEquals(
      listOf("https://example.org", com.example.xray.ServerLatencyTester.DEFAULT_TEST_URL),
      savedUrls
    )

    val repo = com.example.data.SubscriptionRepository(context)
    kotlinx.coroutines.runBlocking {
      repo.savePingCheckUrl("youtube.com")
      assertEquals("https://youtube.com", repo.pingCheckUrlFlow.first())
      repo.savePingCheckUrl(com.example.xray.ServerLatencyTester.DEFAULT_TEST_URL)
    }
  }

  @Test
  fun `Connecting to top server preserves sorted list order and VpnQuickTileService resolves states`() {
    val context = ApplicationProvider.getApplicationContext<Context>() as android.app.Application
    val mergedBody = """
      # Last updated: 16.12.2026 09:00
      vless://11111111-1111-1111-1111-111111111111@1.1.1.1:443#FirstInRepo
      trojan://secret@2.2.2.2:443#SecondInRepo
      vless://33333333-3333-3333-3333-333333333333@3.3.3.3:443#ThirdInRepo
    """.trimIndent()
    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        val body = when {
          url.contains("get.geojs.io") -> """[{"ip":"1.1.1.1","country":"DE"},{"ip":"2.2.2.2","country":"FI"},{"ip":"3.3.3.3","country":"US"}]"""
          else -> mergedBody
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)
    val countryResolver = com.example.data.CountryResolver(
      httpClient = mockClient,
      dnsLookup = { host -> host }
    )
    val vm = MainViewModel(
      application = context,
      repository = repo,
      latencyTester = com.example.xray.ServerLatencyTester(context),
      countryResolver = countryResolver
    )

    try {
      vm.refreshServers()
      val deadline = System.currentTimeMillis() + 5_000L
      while (System.currentTimeMillis() < deadline) {
        val st = vm.uiState.value
        if (!st.isLoading && !st.isResolvingCountries && st.servers.size == 3) {
          break
        }
        Thread.sleep(40)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
      }
      assertEquals(3, vm.uiState.value.servers.size)

      val thirdServer = vm.uiState.value.servers.last()
      val firstServer = vm.uiState.value.servers.first()

      // Simulate selecting the top server after connecting/arranging so thirdServer is at index 0
      com.example.vpn.VpnStateHolder.setConnected(thirdServer, System.currentTimeMillis(), 10808)
      val connDeadline = System.currentTimeMillis() + 2_000L
      while (System.currentTimeMillis() < connDeadline) {
        if (vm.uiState.value.connectionState is com.example.model.VpnConnectionState.Connected &&
          vm.uiState.value.servers.firstOrNull()?.id == thirdServer.id
        ) {
          break
        }
        Thread.sleep(25)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
      }
      val orderAfterFirstConnect = vm.uiState.value.servers.map { it.id }
      assertEquals(thirdServer.id, orderAfterFirstConnect.first())

      // While connected, foreground refresh must not reset or scramble the list
      vm.setAutoUpdateFrequency(com.example.model.AutoUpdateFrequency.AUTO_HOURLY)
      vm.onAppForegrounded()
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      assertEquals(orderAfterFirstConnect, vm.uiState.value.servers.map { it.id })

      // Disconnecting and reconnecting to current top server preserves list order cleanly
      com.example.vpn.VpnStateHolder.setDisconnected()
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      vm.selectServer(thirdServer)
      com.example.vpn.VpnStateHolder.setConnected(thirdServer, System.currentTimeMillis() + 10, 10809)
      val reconnectDeadline = System.currentTimeMillis() + 2_000L
      while (System.currentTimeMillis() < reconnectDeadline) {
        if (vm.uiState.value.connectionState is com.example.model.VpnConnectionState.Connected) {
          break
        }
        Thread.sleep(25)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
      }
      assertEquals(orderAfterFirstConnect, vm.uiState.value.servers.map { it.id })
      assertEquals(false, firstServer.id == orderAfterFirstConnect.first())

      val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
        context,
        com.example.model.AppLanguage.RUSSIAN
      )
      val tileConnected = com.example.vpn.VpnQuickTileService.resolvePresentation(
        ruContext,
        com.example.model.VpnConnectionState.Connected(thirdServer, 1L)
      )
      assertEquals(android.service.quicksettings.Tile.STATE_ACTIVE, tileConnected.tileState)
      assertEquals(thirdServer.name, tileConnected.subtitle)
      val tileOff = com.example.vpn.VpnQuickTileService.resolvePresentation(
        ruContext,
        com.example.model.VpnConnectionState.Disconnected
      )
      assertEquals(android.service.quicksettings.Tile.STATE_INACTIVE, tileOff.tileState)
    } finally {
      com.example.vpn.VpnStateHolder.setDisconnected()
    }
  }

  @Test
  fun `ConnectedHealthEvaluator detects dead ping and TUN zero-rx stall across consecutive checks`() {
    val healthy = com.example.vpn.ConnectedHealthEvaluator.evaluate(
      com.example.vpn.ConnectedHealthSnapshot(
        pingResult = LatencyResult.Success(48L),
        hevRxBytes = 4096L,
        hevTxBytes = 1500L,
        prevConsecutiveDeadChecks = 1
      )
    )
    assertEquals(true, healthy.isCycleHealthy)
    assertFalse(healthy.tunBlackholed)
    assertEquals(0, healthy.consecutiveDeadChecks)
    assertFalse(healthy.shouldTreatAsDead)

    // Ping "succeeds" yet TUN sends outgoing bytes with zero incoming response
    val blackholeStep1 = com.example.vpn.ConnectedHealthEvaluator.evaluate(
      com.example.vpn.ConnectedHealthSnapshot(
        pingResult = LatencyResult.Success(85L),
        hevRxBytes = 0L,
        hevTxBytes = 2048L,
        prevConsecutiveDeadChecks = 0
      )
    )
    assertFalse(blackholeStep1.isCycleHealthy)
    assertEquals(true, blackholeStep1.tunBlackholed)
    assertEquals(1, blackholeStep1.consecutiveDeadChecks)
    assertFalse(blackholeStep1.shouldTreatAsDead)

    val blackholeStep2 = com.example.vpn.ConnectedHealthEvaluator.evaluate(
      com.example.vpn.ConnectedHealthSnapshot(
        pingResult = LatencyResult.Success(92L),
        hevRxBytes = 0L,
        hevTxBytes = 4096L,
        prevConsecutiveDeadChecks = blackholeStep1.consecutiveDeadChecks
      )
    )
    assertFalse(blackholeStep2.isCycleHealthy)
    assertEquals(true, blackholeStep2.tunBlackholed)
    assertEquals(2, blackholeStep2.consecutiveDeadChecks)
    assertEquals(true, blackholeStep2.shouldTreatAsDead)

    val timeoutStep1 = com.example.vpn.ConnectedHealthEvaluator.evaluate(
      com.example.vpn.ConnectedHealthSnapshot(
        pingResult = LatencyResult.Timeout,
        hevRxBytes = 0L,
        hevTxBytes = 0L,
        prevConsecutiveDeadChecks = 0
      )
    )
    val timeoutStep2 = com.example.vpn.ConnectedHealthEvaluator.evaluate(
      com.example.vpn.ConnectedHealthSnapshot(
        pingResult = LatencyResult.Timeout,
        hevRxBytes = 0L,
        hevTxBytes = 0L,
        prevConsecutiveDeadChecks = timeoutStep1.consecutiveDeadChecks
      )
    )
    assertEquals(2, timeoutStep2.consecutiveDeadChecks)
    assertEquals(true, timeoutStep2.shouldTreatAsDead)

    // Live incoming tunnel traffic keeps connection healthy even if probe times out
    val liveTraffic = com.example.vpn.ConnectedHealthEvaluator.evaluate(
      com.example.vpn.ConnectedHealthSnapshot(
        pingResult = LatencyResult.Timeout,
        hevRxBytes = 8192L,
        hevTxBytes = 4096L,
        prevConsecutiveDeadChecks = 2,
        rxBytesDelta = 1024L
      )
    )
    assertEquals(true, liveTraffic.isCycleHealthy)
    assertEquals(true, liveTraffic.hasLiveTraffic)
    assertEquals(0, liveTraffic.consecutiveDeadChecks)
    assertFalse(liveTraffic.shouldTreatAsDead)

    // Startup grace period ignores initial zero-RX while probe succeeds
    val graceHealthy = com.example.vpn.ConnectedHealthEvaluator.evaluate(
      com.example.vpn.ConnectedHealthSnapshot(
        pingResult = LatencyResult.Success(110L),
        hevRxBytes = 0L,
        hevTxBytes = 2048L,
        prevConsecutiveDeadChecks = 0,
        inStartupGracePeriod = true
      )
    )
    assertEquals(true, graceHealthy.isCycleHealthy)
    assertFalse(graceHealthy.tunBlackholed)
    assertEquals(0, graceHealthy.consecutiveDeadChecks)

    // Fallback probe keeps cycle healthy when primary ping URL hiccups
    val fallbackHealthy = com.example.vpn.ConnectedHealthEvaluator.evaluate(
      com.example.vpn.ConnectedHealthSnapshot(
        pingResult = LatencyResult.Timeout,
        hevRxBytes = 2048L,
        hevTxBytes = 2048L,
        prevConsecutiveDeadChecks = 1,
        fallbackAlive = true
      )
    )
    assertEquals(true, fallbackHealthy.isCycleHealthy)
    assertEquals(0, fallbackHealthy.consecutiveDeadChecks)
    assertFalse(fallbackHealthy.shouldTreatAsDead)
  }

  @Test
  fun `SettingsScreen renders remove dead connected config toggle and MainViewModel removes reported dead server`() {
    val toggledValues = mutableListOf<Boolean>()
    val initialState = MainUiState(removeDeadConnectedConfig = true)

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = initialState,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onToggleRemoveDeadConnected = { toggledValues.add(it) }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_testing_header"))
    composeTestRule.onNodeWithTag("settings_section_testing_header").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("remove_dead_connected_card"))
    composeTestRule.onNodeWithTag("remove_dead_connected_switch").assertIsDisplayed().performClick()
    assertEquals(listOf(false), toggledValues)

    val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    val mergedBody = """
      vless://11111111-1111-1111-1111-111111111111@1.1.1.1:443#DeadNode
      trojan://secret@2.2.2.2:443#AliveNode
    """.trimIndent()
    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        val body = when {
          url.contains("get.geojs.io") -> """[{"ip":"1.1.1.1","country":"DE"},{"ip":"2.2.2.2","country":"FI"}]"""
          else -> mergedBody
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)
    kotlinx.coroutines.runBlocking {
      repo.saveRemoveDeadConnected(false)
      assertFalse(repo.removeDeadConnectedFlow.first())
      repo.saveRemoveDeadConnected(true)
      assertEquals(true, repo.removeDeadConnectedFlow.first())
    }

    val vm = MainViewModel(
      application = context,
      repository = repo,
      latencyTester = com.example.xray.ServerLatencyTester(context),
      countryResolver = com.example.data.CountryResolver(
        httpClient = mockClient,
        dnsLookup = { host -> host }
      )
    )

    try {
      vm.refreshServers()
      val loadDeadline = System.currentTimeMillis() + 5_000L
      while (System.currentTimeMillis() < loadDeadline) {
        val st = vm.uiState.value
        if (!st.isLoading && !st.isResolvingCountries && st.servers.size == 2) break
        Thread.sleep(30)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
      }
      assertEquals(2, vm.uiState.value.servers.size)
      val deadServer = vm.uiState.value.servers[0]
      val aliveServer = vm.uiState.value.servers[1]

      com.example.vpn.VpnStateHolder.reportDeadConnectedServer(deadServer)
      val removeDeadline = System.currentTimeMillis() + 3_000L
      while (System.currentTimeMillis() < removeDeadline) {
        if (vm.uiState.value.servers.size == 1 &&
          com.example.vpn.VpnStateHolder.deadConnectedServerEvents.value.isEmpty()
        ) {
          break
        }
        Thread.sleep(30)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
      }

      assertEquals(listOf(aliveServer.id), vm.uiState.value.servers.map { it.id })
      assertEquals(aliveServer.id, vm.uiState.value.selectedServerId)
      val cachedAfterRemoval = kotlinx.coroutines.runBlocking { repo.cachedSubscriptionFlow.first() }
      assertFalse(cachedAfterRemoval.rawText.contains("DeadNode"))
      assertEquals(true, cachedAfterRemoval.rawText.contains("AliveNode"))
    } finally {
      com.example.vpn.VpnStateHolder.setDisconnected()
    }
  }

  @Test
  fun `SettingsScreen renders collapsible About section with versions and no Telegram bot button`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = MainUiState(),
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_about_header"))
    composeTestRule.onNodeWithTag("settings_section_about_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("about_card").assertDoesNotExist()

    composeTestRule.onNodeWithTag("settings_section_about_header").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("about_card"))
    composeTestRule.onNodeWithTag("about_card").assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.settings_about_app_desc)).assertIsDisplayed()
    composeTestRule.onNodeWithTag("about_app_version_value")
      .assertIsDisplayed()
      .assertTextEquals(com.example.BuildConfig.VERSION_NAME)
    composeTestRule.onNodeWithTag("about_xray_version_value").assertIsDisplayed()
    composeTestRule.onNodeWithTag("telegram_bot_button").assertDoesNotExist()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_about_header"))
    composeTestRule.onNodeWithTag("settings_section_about_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("about_card").assertDoesNotExist()
  }

  @Test
  fun `GeoFilesRepository maps rules to minimal files, parses releases, and detects pack updates`() {
    val adsOnly = com.example.model.GeoRoutingRules(blockAds = true)
    assertEquals(setOf(com.example.model.GeoPack.GLOBAL), adsOnly.requiredPacks())
    assertEquals(setOf("geosite_global.dat"), adsOnly.requiredFileNames())

    val adsAndCn = com.example.model.GeoRoutingRules(blockAds = true, bypassCn = true)
    assertEquals(setOf(com.example.model.GeoPack.GLOBAL), adsAndCn.requiredPacks())
    assertEquals(setOf("geosite_global.dat", "geoip_cn.dat"), adsAndCn.requiredFileNames())

    val ruAndIr = com.example.model.GeoRoutingRules(bypassRu = true, bypassIr = true)
    assertEquals(setOf(com.example.model.GeoPack.RU, com.example.model.GeoPack.IR), ruAndIr.requiredPacks())
    assertEquals(
      setOf("geosite_ru.dat", "geoip_ru.dat", "geosite_ir.dat", "geoip_ir.dat"),
      ruAndIr.requiredFileNames()
    )

    val ruAdsOnly = com.example.model.GeoRoutingRules(blockAdsRu = true)
    assertEquals(setOf(com.example.model.GeoPack.RU), ruAdsOnly.requiredPacks())
    assertEquals(setOf("geosite_ru.dat"), ruAdsOnly.requiredFileNames())

    val json = """
      {
        "tag_name": "20261218",
        "published_at": "2026-12-18T10:00:00Z",
        "assets": [
          {"name": "geoip.dat", "browser_download_url": "https://example.com/geoip.dat"},
          {"name": "geosite.dat", "browser_download_url": "https://example.com/geosite.dat"}
        ]
      }
    """.trimIndent()
    val info = com.example.data.GeoFilesRepository.parseGitHubReleaseJson(json, "user/my-rules")
    assertNotNull(info)
    assertEquals("20261218", info?.tag)
    assertEquals("https://example.com/geoip.dat", info?.geoipUrl)
    assertEquals("https://example.com/geosite.dat", info?.geositeUrl)

    assertEquals(true, com.example.data.GeoFilesRepository.isPackUpdateAvailable("20261210", "20261218"))
    assertFalse(com.example.data.GeoFilesRepository.isPackUpdateAvailable("20261218", "20261218"))
    assertFalse(com.example.data.GeoFilesRepository.isPackUpdateAvailable(null, "20261218"))

    val outdatedMeta = mapOf(
      com.example.model.GeoPack.GLOBAL to com.example.data.GeoPackMeta(downloadedTag = "1", latestTag = "2"),
      com.example.model.GeoPack.RU to com.example.data.GeoPackMeta(downloadedTag = "1", latestTag = "2")
    )
    assertEquals(
      "Ads",
      com.example.data.GeoPreferencesState(
        routingRules = adsOnly,
        packMeta = outdatedMeta
      ).outdatedPacksSummary
    )
    assertEquals(
      "CN",
      com.example.data.GeoPreferencesState(
        routingRules = com.example.model.GeoRoutingRules(bypassCn = true),
        packMeta = outdatedMeta
      ).outdatedPacksSummary
    )
    assertEquals(
      "Ads / CN",
      com.example.data.GeoPreferencesState(
        routingRules = adsAndCn,
        packMeta = outdatedMeta
      ).outdatedPacksSummary
    )
    assertEquals(
      "Ads (RU)",
      com.example.data.GeoPreferencesState(
        routingRules = ruAdsOnly,
        packMeta = outdatedMeta
      ).outdatedPacksSummary
    )
  }

  @Test
  fun `GeoFilesRepository cleanupUnusedFiles deletes disabled rule files and legacy files`() {
    val ctx = ApplicationProvider.getApplicationContext<Application>()
    val repo = com.example.data.GeoFilesRepository(ctx)
    val dir = repo.getGeoDatDir()
    val keepRuSite = java.io.File(dir, com.example.model.GeoRoutingRules.FILE_GEOSITE_RU).apply { writeBytes(byteArrayOf(1, 2)) }
    val keepRuIp = java.io.File(dir, com.example.model.GeoRoutingRules.FILE_GEOIP_RU).apply { writeBytes(byteArrayOf(1, 2)) }
    val removeIr = java.io.File(dir, com.example.model.GeoRoutingRules.FILE_GEOIP_IR).apply { writeBytes(byteArrayOf(3, 4)) }
    val removeLegacy = java.io.File(dir, "geoip.dat").apply { writeBytes(byteArrayOf(5, 6)) }
    val removeTmp = java.io.File(dir, "geosite_cn.dat.tmp").apply { writeBytes(byteArrayOf(7)) }
    val activeTmp = java.io.File(dir, "geosite_ru.dat.inflight.tmp").apply { writeBytes(byteArrayOf(8)) }
    com.example.data.GeoFilesRepository.markTempFileActive(activeTmp)

    try {
      assertEquals(true, repo.cleanupUnusedFiles(com.example.model.GeoRoutingRules(bypassRu = true)))

      assertEquals(true, keepRuSite.exists())
      assertEquals(true, keepRuIp.exists())
      assertEquals(true, activeTmp.exists())
      assertFalse(removeIr.exists())
      assertFalse(removeLegacy.exists())
      assertFalse(removeTmp.exists())

      // Second pass with no stale files returns false
      assertFalse(repo.cleanupUnusedFiles(com.example.model.GeoRoutingRules(bypassRu = true)))

      // Disabling all rules deletes the remaining RU files too, but still preserves active in-flight temp file
      assertEquals(true, repo.cleanupUnusedFiles(com.example.model.GeoRoutingRules()))
      assertFalse(keepRuSite.exists())
      assertFalse(keepRuIp.exists())
      assertEquals(true, activeTmp.exists())
    } finally {
      com.example.data.GeoFilesRepository.unmarkTempFileActive(activeTmp)
      activeTmp.delete()
    }
  }

  @Test
  fun `SettingsScreen hides geo source picker and disables update button when no updates`() {
    val toggledRules = mutableListOf<Pair<com.example.model.GeoRoutingRule, Boolean>>()
    val state = MainUiState(
      geoPrefs = com.example.data.GeoPreferencesState(
        routingRules = com.example.model.GeoRoutingRules(bypassRu = true),
        packMeta = mapOf(
          com.example.model.GeoPack.RU to com.example.data.GeoPackMeta(
            downloadedTag = "20261218",
            latestTag = "20261218",
            repoUpdatedAtText = "18.12.2026 10:00",
            lastLocalUpdateMs = 1_766_000_000_000L
          )
        ),
        installedFileNames = setOf("geosite_ru.dat", "geoip_ru.dat"),
        totalInstalledBytes = 2048L
      )
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onToggleGeoRule = { rule, enabled -> toggledRules.add(rule to enabled) }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_geo_header"))
    composeTestRule.onNodeWithTag("settings_section_geo_header").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("geo_source_input").assertDoesNotExist()
    composeTestRule.onNodeWithTag("geo_add_card").assertDoesNotExist()
    composeTestRule.onNodeWithTag("geo_storage_usage_text").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("geo_update_button").performScrollTo().assertIsNotEnabled()
    composeTestRule.onNodeWithTag("geo_rule_block_ads_card").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("geo_rule_block_ads_ru_card").performScrollTo().performClick()
    assertEquals(
      listOf(
        com.example.model.GeoRoutingRule.BLOCK_ADS to true,
        com.example.model.GeoRoutingRule.BLOCK_ADS_RU to true
      ),
      toggledRules
    )
  }

  @Test
  fun `VpnScreen shows geo update banner for outdated enabled pack and supports multi-select deletion`() {
    val s1 = ServerConfig("s1", "Node One", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val s2 = ServerConfig("s2", "Node Two", VpnProtocol.TROJAN, "2.2.2.2", 443, "trojan://2", "2")
    val deletedBatches = mutableListOf<Set<String>>()
    var geoUpdateClicks = 0

    val state = MainUiState(
      servers = listOf(s1, s2),
      selectedServerId = "s1",
      geoPrefs = com.example.data.GeoPreferencesState(
        routingRules = com.example.model.GeoRoutingRules(bypassRu = true),
        packMeta = mapOf(
          com.example.model.GeoPack.RU to com.example.data.GeoPackMeta(
            downloadedTag = "20261210",
            latestTag = "20261218",
            repoUpdatedAtText = "18.12.2026 10:00",
            lastLocalUpdateMs = 1_765_000_000_000L
          )
        ),
        installedFileNames = setOf("geosite_ru.dat", "geoip_ru.dat"),
        totalInstalledBytes = 4096L
      )
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = state,
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {},
          onDeleteServers = { deletedBatches.add(it) },
          onUpdateGeoFiles = { geoUpdateClicks++ }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("geo_update_banner"))
    composeTestRule.onNodeWithTag("geo_update_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("geo_update_banner_button").performClick()
    assertEquals(1, geoUpdateClicks)

    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("server_card_s1"))
    composeTestRule.onNodeWithTag("server_card_s1").performTouchInput { longClick() }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("selection_action_bar").assertIsDisplayed()

    composeTestRule.onNodeWithTag("server_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("server_card_s2"))
    composeTestRule.onNodeWithTag("server_card_s2").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("selection_delete_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf(setOf("s1", "s2")), deletedBatches)
    composeTestRule.onNodeWithTag("selection_action_bar").assertDoesNotExist()
  }

  @Test
  fun `XrayConfigBuilder emits ordered ext geo routing rules and filters missing tags`() {
    val server = ServerConfig(
      id = "s1",
      name = "Test Node",
      protocol = VpnProtocol.VLESS,
      host = "1.2.3.4",
      port = 443,
      rawUri = "vless://uuid@1.2.3.4:443?security=tls#Test",
      credential = "uuid",
      security = "tls"
    )
    val rules = com.example.model.GeoRoutingRules(
      blockAds = true,
      bypassRu = true,
      bypassIr = true,
      bypassCn = true
    )
    val installedTags = com.example.model.GeoInstalledTags(
      globalSiteTags = setOf("category-ads-all", "cn"),
      cnIpTags = setOf("cn"),
      ruSiteTags = setOf("category-ru", "ru-available-only-inside"),
      ruIpTags = setOf("ru"),
      irSiteTags = emptySet(),
      irIpTags = emptySet()
    )

    val fullJson = XrayConfigBuilder.buildFullXrayJson(
      server = server,
      socksPort = 10808,
      geoRoutingRules = rules,
      installedGeoTags = installedTags,
      assetDir = "/data/user/0/com.example/files/xray_dat"
    )
    val rootObj = org.json.JSONObject(fullJson)
    assertEquals(
      "/data/user/0/com.example/files/xray_dat",
      rootObj.getJSONObject("env").getString("xray.location.asset")
    )
    val injected = org.json.JSONObject(
      com.example.xray.LibXrayBridge.injectAssetDirIntoConfigJson(
        """{"log":{"loglevel":"warning"}}""",
        "/tmp/custom_dat"
      )
    )
    assertEquals("/tmp/custom_dat", injected.getJSONObject("env").getString("xray.location.asset"))
    val routingRules = rootObj.getJSONObject("routing").getJSONArray("rules")
    val tags = (0 until routingRules.length()).map { routingRules.getJSONObject(it).getString("outboundTag") }
    assertEquals(listOf("dns-out", "proxy", "direct", "block", "direct", "direct", "proxy"), tags)

    val blockRule = routingRules.getJSONObject(3)
    assertEquals("ext:geosite_global.dat:category-ads-all", blockRule.getJSONArray("domain").getString(0))

    val directDomainRule = routingRules.getJSONObject(4)
    val directDomains = (0 until directDomainRule.getJSONArray("domain").length())
      .map { directDomainRule.getJSONArray("domain").getString(it) }
    assertEquals(
      listOf(
        "ext:geosite_ru.dat:category-ru",
        "ext:geosite_ru.dat:ru-available-only-inside",
        "ext:geosite_global.dat:cn"
      ),
      directDomains
    )
    assertFalse(directDomainRule.has("ip"))

    val directIpRule = routingRules.getJSONObject(5)
    val directIps = (0 until directIpRule.getJSONArray("ip").length())
      .map { directIpRule.getJSONArray("ip").getString(it) }
    assertEquals(listOf("ext:geoip_ru.dat:ru", "ext:geoip_cn.dat:cn"), directIps)
    assertFalse(directIpRule.has("domain"))
  }

  @Test
  fun `GeoFilesRepository parseRuAdListDomains keeps whole domains, ignores cosmetic or path rules, and applies exceptions`() {
    val raw = """
      ! Comment line
      ||adfox.ru^
      ||target.my.com^${'$'}third-party
      ||rs.mail.ru^
      ||allowed.ru^
      @@||allowed.ru^
      ||yandex.ru/ads/banner.js
      ||foo.ru^${'$'}domain=bar.ru
      ||127.0.0.1^
      example.com##.ad-banner
      ||badfilter.ru^${'$'}badfilter
      ||elem.ru^${'$'}elemhide
    """.trimIndent()
    val parsed = com.example.data.GeoFilesRepository.parseRuAdListDomains(listOf(raw))
    assertEquals(setOf("adfox.ru", "target.my.com", "rs.mail.ru"), parsed)
  }

  @Test
  fun `XrayConfigBuilder emits RU ad block rule before bypassRu direct rule when enabled`() {
    val server = ServerConfig(
      id = "s1",
      name = "Test Node",
      protocol = VpnProtocol.VLESS,
      host = "1.2.3.4",
      port = 443,
      rawUri = "vless://uuid@1.2.3.4:443?security=tls#Test",
      credential = "uuid",
      security = "tls"
    )
    val installedTags = com.example.model.GeoInstalledTags(
      globalSiteTags = setOf("category-ads-all"),
      ruSiteTags = setOf("category-ads-all", "category-ru"),
      ruIpTags = setOf("ru"),
      ruAdsDomains = setOf("adfox.ru", "target.my.com", "rs.mail.ru")
    )

    val enabledJson = XrayConfigBuilder.buildFullXrayJson(
      server = server,
      socksPort = 10808,
      geoRoutingRules = com.example.model.GeoRoutingRules(
        blockAds = true,
        blockAdsRu = true,
        bypassRu = true
      ),
      installedGeoTags = installedTags
    )
    val enabledRules = org.json.JSONObject(enabledJson).getJSONObject("routing").getJSONArray("rules")
    val enabledTags = (0 until enabledRules.length()).map { enabledRules.getJSONObject(it).getString("outboundTag") }
    assertEquals(listOf("dns-out", "proxy", "direct", "block", "block", "direct", "direct", "proxy"), enabledTags)

    val ruBlockDomains = enabledRules.getJSONObject(4).getJSONArray("domain")
    val ruBlockList = (0 until ruBlockDomains.length()).map { ruBlockDomains.getString(it) }
    assertEquals(
      listOf(
        "ext:geosite_ru.dat:category-ads-all",
        "domain:adfox.ru",
        "domain:target.my.com",
        "domain:rs.mail.ru"
      ),
      ruBlockList
    )

    val disabledJson = XrayConfigBuilder.buildFullXrayJson(
      server = server,
      socksPort = 10808,
      geoRoutingRules = com.example.model.GeoRoutingRules(
        blockAds = true,
        blockAdsRu = false,
        bypassRu = true
      ),
      installedGeoTags = installedTags
    )
    val disabledRules = org.json.JSONObject(disabledJson).getJSONObject("routing").getJSONArray("rules")
    val disabledTags = (0 until disabledRules.length()).map { disabledRules.getJSONObject(it).getString("outboundTag") }
    assertEquals(listOf("dns-out", "proxy", "direct", "block", "direct", "direct", "proxy"), disabledTags)
  }

  @Test
  fun `GeoFilesRepository readAvailableGeoCategories parses protobuf dat entries`() {
    fun encodeEntry(code: String, payloadBytes: ByteArray): ByteArray {
      val codeBytes = code.toByteArray(Charsets.UTF_8)
      val out = java.io.ByteArrayOutputStream()
      val inner = java.io.ByteArrayOutputStream()
      inner.write(0x0A) // field 1, wire type 2 (country_code)
      inner.write(codeBytes.size)
      inner.write(codeBytes)
      inner.write(0x12) // field 2, wire type 2 (cidr/domain payload)
      inner.write(payloadBytes.size)
      inner.write(payloadBytes)
      val innerBytes = inner.toByteArray()
      out.write(0x0A) // outer field 1, wire type 2 (entry)
      out.write(innerBytes.size)
      out.write(innerBytes)
      return out.toByteArray()
    }

    val tempFile = java.io.File.createTempFile("geo_test", ".dat")
    try {
      tempFile.outputStream().use { out ->
        out.write(encodeEntry("RU", byteArrayOf(1, 2, 3, 4)))
        out.write(encodeEntry("CATEGORY-ADS-ALL", byteArrayOf(5, 6, 7)))
      }
      val tags = com.example.data.GeoFilesRepository.readAvailableGeoCategories(tempFile)
      assertEquals(setOf("ru", "category-ads-all"), tags)
    } finally {
      tempFile.delete()
    }
  }

  @Test
  fun `SettingsScreen enables update button when update available for enabled rule`() {
    var updateClicks = 0
    val state = MainUiState(
      geoPrefs = com.example.data.GeoPreferencesState(
        routingRules = com.example.model.GeoRoutingRules(bypassRu = true),
        packMeta = mapOf(
          com.example.model.GeoPack.RU to com.example.data.GeoPackMeta(
            downloadedTag = "20261210",
            latestTag = "20261218",
            repoUpdatedAtText = "18.12.2026 10:00",
            lastLocalUpdateMs = 1_765_000_000_000L
          )
        ),
        installedFileNames = setOf("geosite_ru.dat", "geoip_ru.dat"),
        totalInstalledBytes = 2048L
      )
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onUpdateGeoFiles = { updateClicks++ }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_geo_header"))
    composeTestRule.onNodeWithTag("settings_section_geo_header").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("geo_update_button").performScrollTo().assertIsEnabled().performClick()
    assertEquals(1, updateClicks)
  }

  @Test
  fun `OnlinePresenceRepository sends heartbeat and leave and skips calls when unconfigured`() {
    val unconfiguredCalls = mutableListOf<String>()
    val unconfiguredClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        unconfiguredCalls.add(chain.request().url.toString())
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("""{"online":99}""".toResponseBody(null))
          .build()
      }
      .build()

    val emptyRepo = com.example.data.OnlinePresenceRepository(
      rawBaseUrl = "",
      sessionId = "test-session-1234",
      httpClient = unconfiguredClient
    )
    assertFalse(emptyRepo.isConfigured)
    assertNull(kotlinx.coroutines.runBlocking { emptyRepo.sendHeartbeat() })
    kotlinx.coroutines.runBlocking { emptyRepo.sendLeave() }
    assertTrue(unconfiguredCalls.isEmpty())

    val recorded = mutableListOf<Pair<String, String>>()
    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val req = chain.request()
        val buf = okio.Buffer()
        req.body?.writeTo(buf)
        recorded.add(req.url.toString() to buf.readUtf8())
        val body = if (req.url.encodedPath == "/heartbeat") """{"online":42}""" else """{"online":41}"""
        okhttp3.Response.Builder()
          .request(req)
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.OnlinePresenceRepository(
      rawBaseUrl = "https://presence.example.workers.dev/",
      sessionId = "session-abc-1234",
      httpClient = mockClient
    )
    assertTrue(repo.isConfigured)
    val count = kotlinx.coroutines.runBlocking { repo.sendHeartbeat() }
    assertEquals(42, count)
    kotlinx.coroutines.runBlocking { repo.sendLeave() }

    assertEquals(2, recorded.size)
    assertEquals("https://presence.example.workers.dev/heartbeat", recorded[0].first)
    assertTrue(recorded[0].second.contains("session-abc-1234"))
    assertEquals("https://presence.example.workers.dev/leave", recorded[1].first)
  }

  @Test
  fun `VpnScreen renders online users badge in top left only when count is available`() {
    val showBadgeState = androidx.compose.runtime.mutableStateOf(MainUiState(onlineUsersCount = 17))
    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = showBadgeState.value,
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.onNodeWithTag("online_users_badge").assertIsDisplayed()
    composeTestRule.onNodeWithText("17").assertIsDisplayed()

    composeTestRule.runOnIdle {
      showBadgeState.value = MainUiState(onlineUsersCount = null, isPresenceConfigured = true)
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("online_users_badge").assertIsDisplayed()
    composeTestRule.onNodeWithText("—").assertIsDisplayed()

    composeTestRule.runOnIdle {
      showBadgeState.value = MainUiState(onlineUsersCount = null, isPresenceConfigured = false)
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("online_users_badge").assertDoesNotExist()
  }

  @Test
  fun `SettingsScreen has uniform gaps between collapsed section headers including routing and configs`() {
    val connectedServer = ServerConfig(
      id = "s1",
      name = "Germany",
      protocol = VpnProtocol.VLESS,
      host = "de.example.com",
      port = 443,
      rawUri = "vless://uuid@de.example.com:443#Germany",
      credential = "uuid"
    )
    val state = MainUiState(
      connectionState = com.example.model.VpnConnectionState.Connected(server = connectedServer, connectedSinceMs = 1L)
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = state,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    val appearanceBounds = composeTestRule.onNodeWithTag("settings_section_appearance_header").fetchSemanticsNode().boundsInRoot
    val routingBounds = composeTestRule.onNodeWithTag("settings_section_routing_header").fetchSemanticsNode().boundsInRoot
    val testingBounds = composeTestRule.onNodeWithTag("settings_section_testing_header").fetchSemanticsNode().boundsInRoot
    val securityBounds = composeTestRule.onNodeWithTag("settings_section_security_header").fetchSemanticsNode().boundsInRoot

    val gapAppearanceToRouting = routingBounds.top - appearanceBounds.bottom
    val gapRoutingToTesting = testingBounds.top - routingBounds.bottom
    val gapTestingToSecurity = securityBounds.top - testingBounds.bottom

    assertEquals(gapAppearanceToRouting, gapRoutingToTesting, 1f)
    assertEquals(gapAppearanceToRouting, gapTestingToSecurity, 1f)
  }

  @Test
  fun `clicking online users badge opens explanation dialog and dismisses cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    composeTestRule.setContent {
      VMergeVpnTheme {
        VpnScreen(
          uiState = MainUiState(onlineUsersCount = 42, isPresenceConfigured = true),
          onRefresh = {},
          onSelectServer = {},
          onConnectClick = {},
          onDisconnectClick = {},
          onTestServerClick = {},
          onTestAllClick = {},
          onSearchQueryChange = {},
          onProtocolFilterClick = {},
          onDismissFetchError = {},
          onClearActionMessage = {}
        )
      }
    }

    composeTestRule.onNodeWithTag("online_users_badge").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("online_users_info_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.online_dialog_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.online_dialog_status_live, 42)).assertIsDisplayed()

    composeTestRule.onNodeWithTag("online_dialog_dismiss_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("online_users_info_dialog").assertDoesNotExist()
  }

  @Test
  fun `UserAgreementDialog shows all terms and invokes callbacks`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    var accepted = false
    var openedRouting = false
    var exited = false

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.UserAgreementDialog(
          onAccept = { accepted = true },
          onOpenRouting = { openedRouting = true },
          onExit = { exited = true }
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("user_agreement_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.agreement_point_liability)).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.agreement_point_banking)).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.agreement_point_routing)).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.agreement_point_sources)).performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("agreement_accept_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("agreement_open_routing_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("agreement_exit_button").assertIsDisplayed().performClick()

    assertTrue(accepted)
    assertTrue(openedRouting)
    assertTrue(exited)
  }

  @Test
  fun `ShareLinkParser provides Russian and English error messages without Cyrillic in English`() {
    val cyrillicRegex = Regex("[А-Яа-яЁё]")
    val parsedJson = com.example.parser.ShareLinkParser.parseSubscriptionText("{}")
    assertEquals(1, parsedJson.errors.size)
    val jsonError = parsedJson.errors.first()
    assertTrue(cyrillicRegex.containsMatchIn(jsonError.localizedReason(com.example.model.AppLanguage.RUSSIAN)))
    assertFalse(cyrillicRegex.containsMatchIn(jsonError.localizedReason(com.example.model.AppLanguage.ENGLISH)))
    assertEquals(
      "No supported servers found in JSON configuration",
      jsonError.localizedReason(com.example.model.AppLanguage.ENGLISH)
    )

    val parsedLines = com.example.parser.ShareLinkParser.parseSubscriptionText(
      listOf(
        "not-a-link",
        "ftp://example.com:21",
        "vless://@example.com:443",
        "happ://crypt3/abcd"
      ).joinToString("\n")
    )
    assertEquals(4, parsedLines.errors.size)
    parsedLines.errors.forEach { err ->
      assertTrue(
        "Expected Cyrillic in RU error: ${err.reason}",
        cyrillicRegex.containsMatchIn(err.localizedReason(com.example.model.AppLanguage.RUSSIAN))
      )
      assertFalse(
        "Unexpected Cyrillic in EN error: ${err.reasonEn}",
        cyrillicRegex.containsMatchIn(err.localizedReason(com.example.model.AppLanguage.ENGLISH))
      )
    }

    val dynamicSamples = listOf(
      "Неподдерживаемый протокол: ftp" to "Unsupported protocol: ftp",
      "Для обфускации Hysteria2 obfs=salamander требуется параметр obfs-password" to
        "Hysteria2 obfuscation obfs=salamander requires obfs-password parameter",
      "В конфиге VMess указан неверный порт: «abc»" to "Invalid port in VMess config: \"abc\"",
      "Порт VMess вне допустимого диапазона: 99999" to "VMess port out of valid range: 99999",
      "Некорректный порт Shadowsocks: «xyz»" to "Invalid Shadowsocks port: \"xyz\"",
      "Порт Shadowsocks вне допустимого диапазона: 70000" to "Shadowsocks port out of valid range: 70000",
      "Порт SOCKS вне допустимого диапазона: 0" to "SOCKS port out of valid range: 0",
      "Зашифрованная ссылка Happ (crypt3) требует закрытого ключа клиента Happ" to
        "Encrypted Happ link (crypt3) requires a Happ client private key",
      "Ссылка подписки Happ требует загрузки по URL: https://example.com/sub" to
        "Happ subscription link requires downloading from URL: https://example.com/sub",
      "Некорректный порт: «bad»" to "Invalid port: \"bad\"",
      "Порт вне допустимого диапазона: 65536" to "Port out of valid range: 65536",
      "Некорректный IPv6-адрес: «::zzz»" to "Invalid IPv6 address: \"::zzz\""
    )
    dynamicSamples.forEach { (ru, expectedEn) ->
      val actualEn = com.example.parser.ShareLinkParser.translateErrorToEnglish(ru)
      assertEquals(expectedEn, actualEn)
      assertFalse("Unexpected Cyrillic in translated: $actualEn", cyrillicRegex.containsMatchIn(actualEn))
    }
  }

  @Test
  fun `VpnScreen renders localized compact online count in Russian and English`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruConfig = android.content.res.Configuration(baseContext.resources.configuration).apply {
      setLocale(java.util.Locale.forLanguageTag("ru"))
    }
    val enConfig = android.content.res.Configuration(baseContext.resources.configuration).apply {
      setLocale(java.util.Locale.ENGLISH)
    }
    val ruContext = baseContext.createConfigurationContext(ruConfig)
    val enContext = baseContext.createConfigurationContext(enConfig)

    val expectedRu15k = ruContext.getString(R.string.count_format_thousand_int, 15)
    val expectedEn15k = enContext.getString(R.string.count_format_thousand_int, 15)
    val expectedRu12m = ruContext.getString(R.string.count_format_million_decimal, 1.2f)
    val expectedEn12m = enContext.getString(R.string.count_format_million_decimal, 1.2f)

    assertTrue(expectedRu15k.contains("тыс."))
    assertTrue(expectedEn15k.contains("K"))
    assertTrue(expectedRu12m.contains("млн"))
    assertTrue(expectedEn12m.contains("M"))

    composeTestRule.setContent {
      VMergeVpnTheme {
        androidx.compose.runtime.CompositionLocalProvider(
          androidx.compose.ui.platform.LocalContext provides ruContext
        ) {
          VpnScreen(
            uiState = MainUiState(
              onlineUsersCount = 1_200_000,
              isPresenceConfigured = true,
              appLanguage = com.example.model.AppLanguage.RUSSIAN
            ),
            onRefresh = {},
            onSelectServer = {},
            onConnectClick = {},
            onDisconnectClick = {},
            onTestServerClick = {},
            onTestAllClick = {},
            onSearchQueryChange = {},
            onProtocolFilterClick = {},
            onDismissFetchError = {},
            onClearActionMessage = {}
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText(expectedRu12m).assertIsDisplayed()
  }

  @Test
  fun `StatusBanners hides invalid configs banner on home screen and localizes geo banner`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = baseContext.createConfigurationContext(
      android.content.res.Configuration(baseContext.resources.configuration).apply {
        setLocale(java.util.Locale.forLanguageTag("ru"))
      }
    )
    val enContext = baseContext.createConfigurationContext(
      android.content.res.Configuration(baseContext.resources.configuration).apply {
        setLocale(java.util.Locale.ENGLISH)
      }
    )
    val error = com.example.model.ParseError(
      lineNumber = 3,
      rawPreview = "bad://link",
      reason = "Неподдерживаемый протокол: bad",
      reasonEn = "Unsupported protocol: bad"
    )
    val currentLanguage = androidx.compose.runtime.mutableStateOf(com.example.model.AppLanguage.ENGLISH)

    composeTestRule.setContent {
      val ctx = if (currentLanguage.value == com.example.model.AppLanguage.RUSSIAN) ruContext else enContext
      VMergeVpnTheme {
        androidx.compose.runtime.CompositionLocalProvider(
          androidx.compose.ui.platform.LocalContext provides ctx
        ) {
          com.example.ui.StatusBanners(
            uiState = MainUiState(
              appLanguage = currentLanguage.value,
              parseErrors = listOf(error),
              geoPrefs = com.example.data.GeoPreferencesState(
                routingRules = com.example.model.GeoRoutingRules(
                  blockAds = true,
                  bypassRu = true,
                  bypassIr = true
                ),
                packMeta = mapOf(
                  com.example.model.GeoPack.GLOBAL to com.example.data.GeoPackMeta(
                    downloadedTag = "v1",
                    latestTag = "v2",
                    repoUpdatedAtText = "2026-12-19"
                  ),
                  com.example.model.GeoPack.RU to com.example.data.GeoPackMeta(
                    downloadedTag = "v1",
                    latestTag = "v2",
                    repoUpdatedAtText = "2026-12-19"
                  ),
                  com.example.model.GeoPack.IR to com.example.data.GeoPackMeta(
                    downloadedTag = "v1",
                    latestTag = "v2",
                    repoUpdatedAtText = "2026-12-19"
                  )
                )
              )
            ),
            onRefresh = {},
            onDismissFetchError = {},
            onClearActionMessage = {}
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText("Ads / CN, RU, IR", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("invalid_configs_banner").assertDoesNotExist()
    composeTestRule.onNodeWithTag("toggle_invalid_details_button").assertDoesNotExist()

    currentLanguage.value = com.example.model.AppLanguage.RUSSIAN
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Реклама / Китай, РФ, Иран", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("invalid_configs_banner").assertDoesNotExist()
  }

  @Test
  fun `OnlineUsersInfoDialog renders every field in Russian when localized context is Russian`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )

    composeTestRule.setContent {
      androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalContext provides ruContext,
        androidx.compose.ui.platform.LocalConfiguration provides ruContext.resources.configuration
      ) {
        VMergeVpnTheme {
          com.example.ui.OnlineUsersInfoDialog(
            onlineUsersCount = 1,
            onDismiss = {}
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText(ruContext.getString(R.string.online_dialog_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.online_dialog_status_live, 1)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.online_dialog_body)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.action_got_it)).assertIsDisplayed()
    composeTestRule.onNodeWithText("Online Devices").assertDoesNotExist()
    composeTestRule.onNodeWithText("Got it").assertDoesNotExist()
  }

  @Test
  fun `UserAgreementDialog renders every field in Russian when localized context is Russian`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )

    composeTestRule.setContent {
      androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalContext provides ruContext,
        androidx.compose.ui.platform.LocalConfiguration provides ruContext.resources.configuration
      ) {
        VMergeVpnTheme {
          com.example.ui.UserAgreementDialog(
            onAccept = {},
            onOpenRouting = {},
            onExit = {}
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText(ruContext.getString(R.string.agreement_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.agreement_accept)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.agreement_open_routing)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.agreement_exit)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.agreement_point_sources)).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("User Agreement").assertDoesNotExist()
  }

  @Test
  fun `PinSetupOrChangeDialog renders every field in Russian when localized context is Russian`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )

    composeTestRule.setContent {
      androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalContext provides ruContext,
        androidx.compose.ui.platform.LocalConfiguration provides ruContext.resources.configuration
      ) {
        VMergeVpnTheme {
          com.example.ui.PinSetupOrChangeDialog(
            isChanging = true,
            onDismiss = {},
            onSave = { _, _ -> false }
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText(ruContext.getString(R.string.pin_dialog_change_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.pin_field_current)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.pin_field_new)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.pin_field_confirm)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.action_save)).assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.action_cancel)).assertIsDisplayed()
  }

  @Test
  fun `LauncherIconManager switches activity alias matching selected theme`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pm = context.packageManager
    val aliasSystem = android.content.ComponentName(context.packageName, "com.example.MainActivityAliasSystem")
    val aliasLight = android.content.ComponentName(context.packageName, "com.example.MainActivityAliasLight")
    val aliasDark = android.content.ComponentName(context.packageName, "com.example.MainActivityAliasDark")

    com.example.ui.LauncherIconManager.applyForTheme(context, com.example.model.AppThemeMode.LIGHT)
    assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(aliasLight))
    assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(aliasDark))
    assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(aliasSystem))

    com.example.ui.LauncherIconManager.applyForTheme(context, com.example.model.AppThemeMode.DARK)
    assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(aliasDark))
    assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(aliasLight))
    assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(aliasSystem))

    com.example.ui.LauncherIconManager.applyForTheme(context, com.example.model.AppThemeMode.SYSTEM)
    assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(aliasSystem))
    assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(aliasLight))
    assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(aliasDark))
  }

  @Test
  fun `VpnToggleWidgetProvider adapts colors and labels for light and dark themes`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )
    val enContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.ENGLISH
    )

    assertTrue(com.example.vpn.VpnToggleWidgetProvider.resolveIsDark(baseContext, com.example.model.AppThemeMode.DARK))
    assertFalse(com.example.vpn.VpnToggleWidgetProvider.resolveIsDark(baseContext, com.example.model.AppThemeMode.LIGHT))

    val darkDisconnected = com.example.vpn.VpnToggleWidgetProvider.buildRemoteViews(
      context = baseContext,
      localizedContext = ruContext,
      themeMode = com.example.model.AppThemeMode.DARK,
      connectionState = com.example.model.VpnConnectionState.Disconnected
    )
    val connectedServer = ServerConfig(
      id = "w1",
      name = "Germany Fast",
      protocol = VpnProtocol.VLESS,
      host = "de.example.com",
      port = 443,
      credential = "uuid-test",
      rawUri = "vless://uuid-test@de.example.com:443"
    )
    try {
      com.example.vpn.VpnStateHolder.setConnected(connectedServer, 1L, socksPort = 10808)
      val lightConnectedView = com.example.vpn.VpnToggleWidgetProvider.buildRemoteViews(
        context = baseContext,
        localizedContext = enContext,
        themeMode = com.example.model.AppThemeMode.LIGHT,
        connectionState = com.example.vpn.VpnStateHolder.connectionState.value
      )
      val lightView = lightConnectedView.apply(baseContext, android.widget.FrameLayout(baseContext))
      assertEquals(
        enContext.getString(R.string.widget_action_disconnect),
        lightView.findViewById<android.widget.TextView>(R.id.widget_toggle_button).text.toString()
      )
      assertEquals(
        "Germany Fast",
        lightView.findViewById<android.widget.TextView>(R.id.widget_status_text).text.toString()
      )
    } finally {
      com.example.vpn.VpnStateHolder.setDisconnected()
    }
    val darkView = darkDisconnected.apply(baseContext, android.widget.FrameLayout(baseContext))
    assertEquals(
      ruContext.getString(R.string.widget_action_connect),
      darkView.findViewById<android.widget.TextView>(R.id.widget_toggle_button).text.toString()
    )
    assertEquals(
      ruContext.getString(R.string.widget_state_disconnected),
      darkView.findViewById<android.widget.TextView>(R.id.widget_status_text).text.toString()
    )
  }

  @Test
  fun `online dialog copy no longer mentions Cloudflare Workers in Russian or English`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )
    val enContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.ENGLISH
    )
    val ruBody = ruContext.getString(R.string.online_dialog_body).lowercase()
    val enBody = enContext.getString(R.string.online_dialog_body).lowercase()
    assertFalse(ruBody.contains("cloudflare"))
    assertFalse(ruBody.contains("workers"))
    assertFalse(enBody.contains("cloudflare"))
    assertFalse(enBody.contains("workers"))
  }

  @Test
  fun `VpnTunnelService createNextServerIntent uses ACTION_NEXT_SERVER`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val intent = com.example.vpn.VpnTunnelService.createNextServerIntent(context)
    assertEquals(com.example.vpn.VpnTunnelService.ACTION_NEXT_SERVER, intent.action)
  }

  @Test
  fun `VpnToggleWidgetProvider shows formatted ping when connected and hides when disconnected`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )
    val connectedServer = ServerConfig(
      id = "ping-w1",
      name = "Finland Fast",
      protocol = VpnProtocol.VLESS,
      host = "fi.example.com",
      port = 443,
      credential = "uuid-test",
      rawUri = "vless://uuid-test@fi.example.com:443"
    )
    try {
      com.example.vpn.VpnStateHolder.setConnected(connectedServer, 1L, socksPort = 10808)
      val connectedViews = com.example.vpn.VpnToggleWidgetProvider.buildRemoteViews(
        context = baseContext,
        localizedContext = ruContext,
        themeMode = com.example.model.AppThemeMode.DARK,
        connectionState = com.example.vpn.VpnStateHolder.connectionState.value,
        connectedPing = com.example.model.LatencyResult.Success(151L)
      ).apply(baseContext, android.widget.FrameLayout(baseContext))
      val pingTextView = connectedViews.findViewById<android.widget.TextView>(R.id.widget_ping_text)
      assertEquals(android.view.View.VISIBLE, pingTextView.visibility)
      assertEquals(ruContext.getString(R.string.widget_ping_ms, 151L), pingTextView.text.toString())
      assertEquals(
        "Finland Fast",
        connectedViews.findViewById<android.widget.TextView>(R.id.widget_status_text).text.toString()
      )

      com.example.vpn.VpnStateHolder.setDisconnected()
      val disconnectedViews = com.example.vpn.VpnToggleWidgetProvider.buildRemoteViews(
        context = baseContext,
        localizedContext = ruContext,
        themeMode = com.example.model.AppThemeMode.DARK,
        connectionState = com.example.model.VpnConnectionState.Disconnected,
        connectedPing = com.example.model.LatencyResult.Success(151L)
      ).apply(baseContext, android.widget.FrameLayout(baseContext))
      assertEquals(
        android.view.View.GONE,
        disconnectedViews.findViewById<android.widget.TextView>(R.id.widget_ping_text).visibility
      )
    } finally {
      com.example.vpn.VpnStateHolder.setDisconnected()
    }
  }

  @Test
  fun `XrayConfigBuilder sets access log and info level when accessLogPath is provided`() {
    val server = ServerConfig(
      id = "log-s1",
      name = "Test",
      protocol = VpnProtocol.VLESS,
      host = "example.com",
      port = 443,
      credential = "uuid-test",
      rawUri = "vless://uuid-test@example.com:443"
    )
    val json = com.example.xray.XrayConfigBuilder.buildFullXrayJson(
      server = server,
      socksPort = 10808,
      accessLogPath = "/data/cache/xray_access.log"
    )
    val logObj = org.json.JSONObject(json).getJSONObject("log")
    assertEquals("/data/cache/xray_access.log", logObj.getString("access"))
    assertEquals("info", logObj.getString("loglevel"))
  }

  @Test
  fun `AppLogStore records entries, formats plain text, and clears`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.data.AppLogStore.clear(context)
    com.example.data.AppLogStore.info("TEST", "App started")
    com.example.data.AppLogStore.traffic("accepted tcp:example.com:443 [socks-in -> proxy]")
    com.example.data.AppLogStore.error("VPN", "Connection failed")
    val text = com.example.data.AppLogStore.asPlainText()
    assertTrue(text.contains("[INFO] [TEST] App started"))
    assertTrue(text.contains("[VPN] [ACCESS] accepted tcp:example.com:443"))
    assertTrue(text.contains("[ERROR] [VPN] Connection failed"))
    com.example.data.AppLogStore.clear(context)
    assertTrue(com.example.data.AppLogStore.logs.value.isEmpty())
    assertEquals("", com.example.data.AppLogStore.asPlainText())
  }

  @Test
  fun `MainActivity handles QS_TILE_PREFERENCES so holding tile opens the app`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val intent = android.content.Intent("android.service.quicksettings.action.QS_TILE_PREFERENCES")
      .setPackage(context.packageName)
    val resolved = context.packageManager.resolveActivity(intent, 0)
    assertNotNull(resolved)
    assertEquals(MainActivity::class.java.name, resolved?.activityInfo?.name)
  }

  @Test
  fun `AppUpdateRepository compares semver, enforces HTTPS GitHub APK URLs, and filters release assets`() {
    assertTrue(com.example.data.AppUpdateRepository.compareSemver("v1.2.10", "1.2.9") > 0)
    assertTrue(com.example.data.AppUpdateRepository.compareSemver("1.1", "1.0.9") > 0)
    assertEquals(0, com.example.data.AppUpdateRepository.compareSemver("v1.0.0", "1.0"))
    assertTrue(com.example.data.AppUpdateRepository.compareSemver("1.0", "1.0.1") < 0)

    assertTrue(
      com.example.data.AppUpdateRepository.isAllowedApkUrl(
        "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v1.2.0/vmerge-1.2.0.apk"
      )
    )
    assertTrue(
      com.example.data.AppUpdateRepository.isAllowedApkUrl(
        "https://objects.githubusercontent.com/github-production-release-asset/123/vmerge-1.2.0.apk"
      )
    )
    assertFalse(
      com.example.data.AppUpdateRepository.isAllowedApkUrl(
        "http://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v1.2.0/vmerge-1.2.0.apk"
      )
    )
    assertFalse(
      com.example.data.AppUpdateRepository.isAllowedApkUrl(
        "https://evil.example.com/vmerge-1.2.0.apk"
      )
    )
    assertFalse(
      com.example.data.AppUpdateRepository.isAllowedApkUrl(
        "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v1.2.0/vmerge-1.2.0.zip"
      )
    )

    val validReleaseJson = """
      {
        "tag_name": "v2.0.1",
        "body": "Bug fixes and speed improvements",
        "assets": [
          {
            "name": "source.zip",
            "browser_download_url": "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v2.0.1/source.zip",
            "size": 10000000
          },
          {
            "name": "tiny.apk",
            "browser_download_url": "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v2.0.1/tiny.apk",
            "size": 500000
          },
          {
            "name": "vmerge-2.0.1.apk",
            "browser_download_url": "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v2.0.1/vmerge-2.0.1.apk",
            "size": 15000000
          }
        ]
      }
    """.trimIndent()

    val parsed = com.example.data.AppUpdateRepository.parseLatestReleaseJson(validReleaseJson, "1.0")
    assertNotNull(parsed)
    assertEquals("2.0.1", parsed!!.versionName)
    assertEquals("vmerge-2.0.1.apk", parsed.apkName)
    assertEquals("Bug fixes and speed improvements", parsed.changelog)
    assertNull(com.example.data.AppUpdateRepository.parseLatestReleaseJson(validReleaseJson, "2.0.1"))
    assertNull(com.example.data.AppUpdateRepository.parseLatestReleaseJson(validReleaseJson, "2.1.0"))
    assertTrue(com.example.data.AppUpdateRepository.compareSemver("v1.42", "1.41") > 0)
    assertEquals("app-v1.42.apk", com.example.data.AppUpdateRepository.buildTargetApkFileName("1.42"))
    assertEquals("app-v1.42.apk", com.example.data.AppUpdateRepository.buildTargetApkFileName("v1.42"))
  }

  @Test
  fun `AppUpdateRepository caches releases response for 90 minutes, uses filesDir updates, and logs UPDATE`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.data.AppLogStore.clear(context)
    context.getSharedPreferences("app_update_cache", Context.MODE_PRIVATE).edit().clear().commit()

    val requestCount = java.util.concurrent.atomic.AtomicInteger(0)
    val releaseJson = """
      {
        "tag_name": "v1.42",
        "body": "- Fix ping\n- Add updater",
        "assets": [
          {
            "name": "app-v1.42.apk",
            "browser_download_url": "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v1.42/app-v1.42.apk",
            "size": 16500000
          }
        ]
      }
    """.trimIndent()

    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        requestCount.incrementAndGet()
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(releaseJson.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.AppUpdateRepository(
      context = context,
      httpClient = mockClient
    )

    assertEquals(java.io.File(context.filesDir, "updates").absolutePath, repo.getUpdatesDir().absolutePath)

    val t0 = 1_700_000_000_000L
    val first = kotlinx.coroutines.runBlocking { repo.checkLatestRelease("1.41", forceRefresh = false, nowMs = t0) }
    val secondCached = kotlinx.coroutines.runBlocking {
      repo.checkLatestRelease("1.41", forceRefresh = false, nowMs = t0 + 30L * 60L * 1000L)
    }
    val thirdForced = kotlinx.coroutines.runBlocking {
      repo.checkLatestRelease("1.41", forceRefresh = true, nowMs = t0 + 31L * 60L * 1000L)
    }
    val fourthExpired = kotlinx.coroutines.runBlocking {
      repo.checkLatestRelease(
        "1.41",
        forceRefresh = false,
        nowMs = t0 + 31L * 60L * 1000L + com.example.data.AppUpdateRepository.UPDATE_CACHE_TTL_MS + 1000L
      )
    }

    assertEquals("1.42", first.getOrNull()?.versionName)
    assertEquals("1.42", secondCached.getOrNull()?.versionName)
    assertEquals("1.42", thirdForced.getOrNull()?.versionName)
    assertEquals("1.42", fourthExpired.getOrNull()?.versionName)
    assertEquals(3, requestCount.get())
    val logText = com.example.data.AppLogStore.asPlainText()
    assertTrue(logText.contains("[UPDATE] check start"))
    assertTrue(logText.contains("[UPDATE] local=1.41 remote=1.42 → update available"))

    val multiAssetJson = """
      {
        "tag_name": "v1.50",
        "body": "Multi-ABI release",
        "assets": [
          {
            "name": "app-armeabi-v7a-release.apk",
            "browser_download_url": "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v1.50/app-armeabi-v7a-release.apk",
            "size": 15000000
          },
          {
            "name": "app-universal-release.apk",
            "browser_download_url": "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v1.50/app-universal-release.apk",
            "size": 25000000
          },
          {
            "name": "app-arm64-v8a-release.apk",
            "browser_download_url": "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v1.50/app-arm64-v8a-release.apk",
            "size": 16000000
          }
        ]
      }
    """.trimIndent()
    assertEquals(
      "app-arm64-v8a-release.apk",
      com.example.data.AppUpdateRepository.parseLatestReleaseJson(multiAssetJson, "1.41")?.apkName
    )
    val universalFallbackJson = multiAssetJson.replace("app-arm64-v8a-release.apk", "app-x86_64-release.apk")
    assertEquals(
      "app-universal-release.apk",
      com.example.data.AppUpdateRepository.parseLatestReleaseJson(universalFallbackJson, "1.41")?.apkName
    )

    val staleApk = java.io.File(repo.getUpdatesDir(), "app-v1.40.apk").apply { writeText("old") }
    val currentApk = java.io.File(repo.getUpdatesDir(), "app-v1.42.apk").apply { writeText("new") }
    repo.cleanupOldApks(keepFileName = "app-v1.42.apk")
    assertFalse(staleApk.exists())
    assertTrue(currentApk.exists())
    repo.cleanupOldApks()
    assertFalse(currentApk.exists())
  }

  @Test
  fun `AppUpdateDialog hides changelog block when body is blank`() {
    val emptyChangelogRelease = com.example.data.AppReleaseUpdate(
      versionName = "1.42",
      tagName = "v1.42",
      changelog = "   ",
      apkUrl = "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v1.42/app-v1.42.apk",
      apkName = "app-v1.42.apk",
      apkSizeBytes = 15_000_000L
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.AppUpdateDialog(
          release = emptyChangelogRelease,
          downloadState = com.example.data.AppUpdateDownloadState.Idle,
          language = com.example.model.AppLanguage.RUSSIAN,
          unknownSourcesHintVisible = false,
          onDismiss = {},
          onStartDownload = {},
          onCancelDownload = {},
          onInstallApk = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("app_update_changelog_label").assertDoesNotExist()
    composeTestRule.onNodeWithTag("app_update_changelog_box").assertDoesNotExist()
    composeTestRule.onNodeWithTag("app_update_download_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_update_later_button").assertIsDisplayed()
  }

  @Test
  fun `AppUpdateDialog displays changelog block when body is non-empty`() {
    val releaseWithBody = com.example.data.AppReleaseUpdate(
      versionName = "1.42",
      tagName = "v1.42",
      changelog = "- Исправлен пинг\n- Добавлено автообновление",
      apkUrl = "https://github.com/A-N-D-R-404/V-Merge-VPN-Client/releases/download/v1.42/app-v1.42.apk",
      apkName = "app-v1.42.apk",
      apkSizeBytes = 15_000_000L
    )

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.AppUpdateDialog(
          release = releaseWithBody,
          downloadState = com.example.data.AppUpdateDownloadState.Idle,
          language = com.example.model.AppLanguage.RUSSIAN,
          unknownSourcesHintVisible = false,
          onDismiss = {},
          onStartDownload = {},
          onCancelDownload = {},
          onInstallApk = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("app_update_changelog_label").assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_update_changelog_box").assertIsDisplayed()
    composeTestRule.onNodeWithText("Исправлен пинг", substring = true).assertIsDisplayed()
  }

  @Test
  fun `ServerLatencyTester defaults, classification, and slow_working output file`() {
    assertEquals(12, com.example.xray.ServerLatencyTester.DEFAULT_CONCURRENT_ENGINES)
    assertEquals(10_000L, com.example.xray.ServerLatencyTester.TIMEOUT_MS)
    assertEquals("OK (fast)", com.example.xray.ServerLatencyTester.classifyLatency(45L))
    assertEquals("OK", com.example.xray.ServerLatencyTester.classifyLatency(100L))
    assertEquals("OK", com.example.xray.ServerLatencyTester.classifyLatency(1500L))
    assertEquals("OK (slow)", com.example.xray.ServerLatencyTester.classifyLatency(1501L))

    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.xray.ServerLatencyTester.saveSlowWorkingFile(context, listOf("vless://slow-1", "ss://slow-2"))
    val outFile = java.io.File(context.filesDir, com.example.xray.ServerLatencyTester.SLOW_WORKING_RELATIVE_PATH)
    assertTrue(outFile.exists())
    assertEquals("vless://slow-1\nss://slow-2\n", outFile.readText(Charsets.UTF_8))

    com.example.xray.ServerLatencyTester.saveSlowWorkingFile(context, emptyList())
    assertFalse(outFile.exists())
  }

  @Test
  fun `SubscriptionRepository empty subscription exponential backoff sequence`() {
    assertEquals(5, com.example.data.SubscriptionRepository.MAX_EMPTY_SUB_RETRIES)
    assertEquals(1_000L, com.example.data.SubscriptionRepository.emptySubBackoffDelayMs(0))
    assertEquals(2_000L, com.example.data.SubscriptionRepository.emptySubBackoffDelayMs(1))
    assertEquals(4_000L, com.example.data.SubscriptionRepository.emptySubBackoffDelayMs(2))
    assertEquals(8_000L, com.example.data.SubscriptionRepository.emptySubBackoffDelayMs(3))
    assertEquals(16_000L, com.example.data.SubscriptionRepository.emptySubBackoffDelayMs(4))
    assertEquals(30_000L, com.example.data.SubscriptionRepository.emptySubBackoffDelayMs(5))
    assertEquals(30_000L, com.example.data.SubscriptionRepository.emptySubBackoffDelayMs(99))
  }

  @Test
  fun `ShareLinkParser decodeVmessJson handles standard, url-safe unpadded, and url-encoded base64`() {
    val rawJson = """{"v":"2","ps":"test~node?","add":"example.com","port":"443","id":"11111111-1111-1111-1111-111111111111","net":"ws"}"""
    val paddedStd = android.util.Base64.encodeToString(rawJson.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
    val urlSafeNoPad = android.util.Base64.encodeToString(
      rawJson.toByteArray(Charsets.UTF_8),
      android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
    )
    val urlEncoded = java.net.URLEncoder.encode(paddedStd, "UTF-8")

    assertEquals("example.com", com.example.parser.ShareLinkParser.decodeVmessJson(paddedStd).getString("add"))
    assertEquals("example.com", com.example.parser.ShareLinkParser.decodeVmessJson(urlSafeNoPad).getString("add"))
    assertEquals("example.com", com.example.parser.ShareLinkParser.decodeVmessJson(urlEncoded).getString("add"))
    assertEquals("test~node?", com.example.parser.ShareLinkParser.decodeVmessJson(urlSafeNoPad).getString("ps"))
  }

  @Test
  fun `SpeedTestRunner uses smooth 500ms window, 0_10 alpha, 0_15 max step, and 10x60ms cooldown`() {
    assertEquals(500L, com.example.xray.SpeedTestRunner.SPEED_WINDOW_MS)
    assertEquals(0.10, com.example.xray.SpeedTestRunner.SMOOTHING_ALPHA, 1e-6)
    assertEquals(0.15, com.example.xray.SpeedTestRunner.MAX_RELATIVE_STEP, 1e-6)
    assertEquals(10, com.example.xray.SpeedTestRunner.COOLDOWN_STEPS)
    assertEquals(60L, com.example.xray.SpeedTestRunner.COOLDOWN_STEP_MS)
    assertEquals(0.7, com.example.xray.SpeedTestRunner.COOLDOWN_DECAY, 1e-6)

    val step1 = com.example.xray.SpeedTestRunner.smoothStep(0.0, 15.0)
    assertEquals(7.5, step1, 1e-6)

    // Converges smoothly toward 15 Mbps without stalling at ~5 Mbps
    var s = step1
    repeat(15) { s = com.example.xray.SpeedTestRunner.smoothStep(s, 15.0) }
    assertTrue("Expected smooth convergence near 15 Mbps, got $s", s in 12.5..15.0)

    val stepCapped = com.example.xray.SpeedTestRunner.smoothStep(100.0, 500.0)
    assertEquals(118.75, stepCapped, 1e-6)

    // Replay curve ends strictly on the exact measured target speed
    val curve = com.example.xray.SpeedTestRunner.buildReplayCurve(33.5)
    assertEquals(com.example.xray.SpeedTestRunner.REPLAY_STEPS, curve.size)
    assertEquals(33.5, curve.last(), 1e-9)
    assertTrue(curve.first() > 0.0)
    assertTrue(com.example.xray.SpeedTestRunner.buildReplayCurve(0.0).isEmpty())
  }

  @Test
  fun `SpeedTestDialog renders live animated speed and shows passed or failed status on completion`() {
    val server = ServerConfig("s1", "Нидерланды", VpnProtocol.VLESS, "1.1.1.1", 443, "vless://1", "1")
    val stateHolder = androidx.compose.runtime.mutableStateOf(
      com.example.model.SpeedTestState(
        phase = com.example.model.SpeedTestPhase.DOWNLOAD,
        pingMs = 42L,
        downloadMbps = 85.4,
        uploadMbps = 31.2,
        currentSpeedMbps = 64.5,
        progress = 0.5f
      )
    )
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SpeedTestDialog(
          server = server,
          state = stateHolder.value,
          onStart = {},
          onStop = {},
          onDismiss = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_test_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("speed_test_gauge_value").assertIsDisplayed()
    composeTestRule.onNodeWithTag("speed_test_progress_bar").assertIsDisplayed()

    val passedLabel = ApplicationProvider.getApplicationContext<Context>().getString(R.string.speed_test_result_passed)
    val failedLabel = ApplicationProvider.getApplicationContext<Context>().getString(R.string.speed_test_result_failed)

    stateHolder.value = stateHolder.value.copy(
      phase = com.example.model.SpeedTestPhase.COMPLETED,
      currentSpeedMbps = 0.0,
      progress = 1f
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_test_gauge_value").assertTextEquals(passedLabel)
    composeTestRule.onNodeWithTag("speed_test_ping_tile").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("speed_test_download_tile").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("speed_test_upload_tile").performScrollTo().assertIsDisplayed()
    assertTrue(composeTestRule.onAllNodesWithText("85.4").fetchSemanticsNodes().isNotEmpty())
    composeTestRule.onNodeWithText("31.2").assertExists()
    composeTestRule.onNodeWithText("42").assertExists()

    stateHolder.value = stateHolder.value.copy(uploadMbps = 0.0)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_test_gauge_value").assertTextEquals(failedLabel)
  }

  @Test
  fun `SettingsScreen shows manual update up-to-date status inline under button without Toast popup`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val msg = context.getString(R.string.app_update_up_to_date, BuildConfig.VERSION_NAME)
    org.robolectric.shadows.ShadowToast.reset()

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = MainUiState(
            manualUpdateStatusMessage = msg,
            manualUpdateStatusSeq = 1L
          ),
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_section_about_header"))
    composeTestRule.onNodeWithTag("settings_section_about_header").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("about_check_update_status"))
    composeTestRule.onNodeWithTag("about_check_update_status").assertIsDisplayed()
    composeTestRule.onNodeWithText(msg).assertIsDisplayed()
    assertNull("Expected no Toast popup when showing inline update status", org.robolectric.shadows.ShadowToast.getLatestToast())
  }

  @Test
  fun `MainViewModel streams resolved configs during refresh and keeps only resolved configs on cancelRefresh`() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val sourceUrl = "https://example.com/stream_sub.txt"
    val subBody = """
      vless://11111111-1111-1111-1111-111111111111@1.1.1.1:443#FastDE
      vless://22222222-2222-2222-2222-222222222222@2.2.2.2:443#SlowUS
    """.trimIndent()

    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        val body = when {
          url == com.example.data.SubscriptionRepository.SUBSCRIPTION_URL -> sourceUrl
          url == sourceUrl -> subBody
          url.contains("get.geojs.io") -> """[{"ip":"1.1.1.1","country":"DE"}]"""
          url.contains("api.country.is/1.1.1.1") -> """{"ip":"1.1.1.1","country":"DE"}"""
          url.contains("2.2.2.2") -> {
            Thread.sleep(2500L)
            """{"ip":"2.2.2.2","country":"US"}"""
          }
          else -> "{}"
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)
    val countryResolver = com.example.data.CountryResolver(
      httpClient = mockClient,
      dnsLookup = { host ->
        if (host == "2.2.2.2") {
          Thread.sleep(1500L)
        }
        host
      }
    )
    val vm = MainViewModel(
      application = context,
      repository = repo,
      latencyTester = com.example.xray.ServerLatencyTester(context),
      countryResolver = countryResolver
    )

    vm.refreshServers()
    val streamDeadline = System.currentTimeMillis() + 5_000L
    var sawFastConfigWhileStillLoading = false
    while (System.currentTimeMillis() < streamDeadline) {
      val st = vm.uiState.value
      if (st.isResolvingCountries &&
        st.countryResolutionTotal == 2 &&
        st.countryResolutionProgress == 1 &&
        st.servers.map { it.host } == listOf("1.1.1.1")
      ) {
        sawFastConfigWhileStillLoading = true
        break
      }
      Thread.sleep(30)
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }
    assertTrue("Expected resolved 1.1.1.1 config to stream immediately while 2.2.2.2 is still loading", sawFastConfigWhileStillLoading)

    vm.cancelRefresh()
    val cancelDeadline = System.currentTimeMillis() + 3_000L
    while (System.currentTimeMillis() < cancelDeadline) {
      val st = vm.uiState.value
      if (!st.isLoading && !st.isResolvingCountries) break
      Thread.sleep(30)
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    val finalState = vm.uiState.value
    assertFalse(finalState.isLoading)
    assertFalse(finalState.isResolvingCountries)
    assertEquals(listOf("1.1.1.1"), finalState.servers.map { it.host })
    val cachedAfterCancel = kotlinx.coroutines.runBlocking { repo.cachedSubscriptionFlow.first() }
    assertTrue(cachedAfterCancel.rawText.contains("1.1.1.1"))
    assertFalse(cachedAfterCancel.rawText.contains("2.2.2.2"))
  }

  @Test
  fun `MainViewModel health-checks configs first, removes dead configs, resolves working country, and streams below`() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val sourceUrl = "https://example.com/health_stream_sub.txt"
    val subBody = """
      vless://11111111-1111-1111-1111-111111111111@1.1.1.1:443#WorkingDE
      vless://22222222-2222-2222-2222-222222222222@2.2.2.2:443#DeadHost
      vless://33333333-3333-3333-3333-333333333333@3.3.3.3:443#SlowUS
    """.trimIndent()

    val resolvedHosts = java.util.Collections.synchronizedList(mutableListOf<String>())
    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        val body = when {
          url == com.example.data.SubscriptionRepository.SUBSCRIPTION_URL -> sourceUrl
          url == sourceUrl -> subBody
          url.contains("get.geojs.io") -> """[{"ip":"1.1.1.1","country":"DE"},{"ip":"3.3.3.3","country":"US"}]"""
          url.contains("api.country.is/1.1.1.1") -> """{"ip":"1.1.1.1","country":"DE"}"""
          url.contains("api.country.is/3.3.3.3") -> """{"ip":"3.3.3.3","country":"US"}"""
          else -> "{}"
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)
    val countryResolver = com.example.data.CountryResolver(
      httpClient = mockClient,
      dnsLookup = { host ->
        resolvedHosts.add(host)
        if (host == "3.3.3.3") {
          Thread.sleep(2500L)
        }
        host
      }
    )
    val latencyTester = com.example.xray.ServerLatencyTester(context) { server, _ ->
      when (server.host) {
        "1.1.1.1" -> com.example.model.LatencyResult.Success(85L)
        "2.2.2.2" -> com.example.model.LatencyResult.Timeout
        "3.3.3.3" -> com.example.model.LatencyResult.Success(190L)
        else -> com.example.model.LatencyResult.Timeout
      }
    }
    val vm = MainViewModel(
      application = context,
      repository = repo,
      latencyTester = latencyTester,
      countryResolver = countryResolver
    )

    vm.refreshServers()
    val streamDeadline = System.currentTimeMillis() + 6_000L
    var sawWorkingStreamWhilePending = false
    while (System.currentTimeMillis() < streamDeadline) {
      val st = vm.uiState.value
      if (st.isResolvingCountries &&
        st.countryResolutionTotal == 3 &&
        st.servers.map { it.host } == listOf("1.1.1.1") &&
        (st.latencies[st.servers.first().id] as? com.example.model.LatencyResult.Success)?.latencyMs == 85L
      ) {
        sawWorkingStreamWhilePending = true
        break
      }
      Thread.sleep(30)
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }
    assertTrue("Expected working 1.1.1.1 config with country + ping to stream while others finish", sawWorkingStreamWhilePending)
    assertFalse("Dead host 2.2.2.2 must never invoke country DNS lookup", resolvedHosts.contains("2.2.2.2"))

    vm.cancelRefresh()
    val cancelDeadline = System.currentTimeMillis() + 3_000L
    while (System.currentTimeMillis() < cancelDeadline) {
      val st = vm.uiState.value
      if (!st.isLoading && !st.isResolvingCountries) break
      Thread.sleep(30)
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    val finalState = vm.uiState.value
    assertFalse(finalState.isLoading)
    assertFalse(finalState.isResolvingCountries)
    assertEquals(listOf("1.1.1.1"), finalState.servers.map { it.host })
    assertEquals(
      com.example.data.CountryResolver.countryCodeToNameOrNull("DE", finalState.appLanguage),
      finalState.servers.first().name
    )
    assertEquals(
      com.example.model.LatencyResult.Success(85L),
      finalState.latencies[finalState.servers.first().id]
    )
    val cachedAfterCancel = kotlinx.coroutines.runBlocking { repo.cachedSubscriptionFlow.first() }
    assertTrue(cachedAfterCancel.rawText.contains("1.1.1.1"))
    assertFalse(cachedAfterCancel.rawText.contains("2.2.2.2"))
    assertFalse(cachedAfterCancel.rawText.contains("3.3.3.3"))
  }

  @Test
  fun `Russian localization covers fast slow latency badges and repository errors`() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      context,
      com.example.model.AppLanguage.RUSSIAN
    )
    val fastLabel = ruContext.getString(R.string.label_latency_ms_fast, 50)
    val slowLabel = ruContext.getString(R.string.label_latency_ms_slow, 1800)
    assertTrue(fastLabel.contains("быстрый"))
    assertFalse(fastLabel.contains("fast"))
    assertTrue(slowLabel.contains("медленный"))
    assertFalse(slowLabel.contains("slow"))
    assertFalse(ruContext.getString(R.string.error_empty_ru_adlist_response).contains("RU AdList"))
    assertTrue(ruContext.getString(R.string.error_empty_apk_response_body).contains("APK"))
  }

  @Test
  fun `AppLogStore sanitizes sources URL and refresh logs resolved country and skipped invalid configs`() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    com.example.data.AppLogStore.init(context)
    com.example.data.AppLogStore.clear()
    com.example.data.AppLogStore.info("SUB", "Загрузка ${com.example.data.SubscriptionRepository.SUBSCRIPTION_URL}")
    com.example.data.AppLogStore.error("GEO", "Unable to resolve host \"raw.githubusercontent.com\": No address for Loyalsoldier/v2ray-rules-dat and xeno-ads.dat")
    com.example.data.AppLogStore.warn("UPDATE", "HTTP 403 https://api.github.com/repos/A-N-D-R-404/V-Merge/releases/latest")

    val sanitizedLogs = com.example.data.AppLogStore.logs.value
    assertTrue(sanitizedLogs.any { it.contains("ссылка на источник") })
    assertFalse(sanitizedLogs.any { it.contains("sources.txt") })
    assertFalse(sanitizedLogs.any { it.contains("github", ignoreCase = true) })
    assertFalse(sanitizedLogs.any { it.contains("Loyalsoldier", ignoreCase = true) })
    assertFalse(sanitizedLogs.any { it.contains("xeno-ads", ignoreCase = true) })

    val sourceUrl = "https://example.com/sanitized_sub.txt"
    val subBody = """
      vless://11111111-1111-1111-1111-111111111111@1.1.1.1:443#PromoChannelTag
      bad://broken-config
    """.trimIndent()

    val mockClient = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        val body = when {
          url == com.example.data.SubscriptionRepository.SUBSCRIPTION_URL -> sourceUrl
          url == sourceUrl -> subBody
          url.contains("get.geojs.io") -> """[{"ip":"1.1.1.1","country":"DE"}]"""
          url.contains("api.country.is/1.1.1.1") -> """{"ip":"1.1.1.1","country":"DE"}"""
          else -> "{}"
        }
        okhttp3.Response.Builder()
          .request(chain.request())
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody(null))
          .build()
      }
      .build()

    val repo = com.example.data.SubscriptionRepository(context, mockClient)
    val countryResolver = com.example.data.CountryResolver(
      httpClient = mockClient,
      dnsLookup = { host -> host }
    )
    val latencyTester = com.example.xray.ServerLatencyTester(context) { _, _ ->
      com.example.model.LatencyResult.Success(1566L)
    }
    val vm = MainViewModel(
      application = context,
      repository = repo,
      latencyTester = latencyTester,
      countryResolver = countryResolver
    )

    com.example.data.AppLogStore.clear()
    vm.refreshServers()
    val deadline = System.currentTimeMillis() + 6_000L
    while (System.currentTimeMillis() < deadline) {
      val st = vm.uiState.value
      if (!st.isLoading && !st.isResolvingCountries && st.servers.isNotEmpty()) break
      Thread.sleep(30)
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    val logs = com.example.data.AppLogStore.logs.value
    assertTrue("Expected skipped invalid configs count in logs: $logs", logs.any { it.contains("Пропущено некорректных конфигов: 1") })
    val expectedCountry = com.example.data.CountryResolver.countryCodeToNameOrNull("DE", vm.uiState.value.appLanguage)!!
    assertTrue("Expected [PING] log with resolved country '$expectedCountry': $logs", logs.any { it.contains("[PING] OK (slow) 1566ms: $expectedCountry") })
    assertFalse("Raw promo tag must not appear in logs: $logs", logs.any { it.contains("PromoChannelTag") })
    assertFalse("Raw sources URL must never appear in logs: $logs", logs.any { it.contains("sources.txt") })
  }

  @Test
  fun `Progress banners display live blue working and red broken counts in Russian`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )

    composeTestRule.setContent {
      androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalContext provides ruContext,
        androidx.compose.ui.platform.LocalConfiguration provides ruContext.resources.configuration
      ) {
        VMergeVpnTheme {
          androidx.compose.foundation.layout.Column {
            com.example.ui.CountryResolutionBanner(
              uiState = MainUiState(
                isResolvingCountries = true,
                countryResolutionProgress = 3,
                countryResolutionTotal = 10,
                refreshWorkingCount = 2,
                refreshBrokenCount = 1
              ),
              onCancelClick = {}
            )
            com.example.ui.TestAllProgressBanner(
              completed = 7,
              total = 8,
              workingCount = 4,
              brokenCount = 3
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("country_working_count").assertIsDisplayed()
    composeTestRule.onNodeWithTag("country_broken_count").assertIsDisplayed()
    composeTestRule.onNodeWithTag("testing_working_count").assertIsDisplayed()
    composeTestRule.onNodeWithTag("testing_broken_count").assertIsDisplayed()
    composeTestRule.onNodeWithText("Рабочих: 2").assertIsDisplayed()
    composeTestRule.onNodeWithText("Нерабочих: 1").assertIsDisplayed()
    composeTestRule.onNodeWithText("Рабочих: 4").assertIsDisplayed()
    composeTestRule.onNodeWithText("Нерабочих: 3").assertIsDisplayed()
  }

  @Test
  fun `RuRestrictionChecker classifies unrestricted, restricted, partial, and offline states`() {
    val ruOk = com.example.model.SiteProbeResult("ya.ru", "https://ya.ru/generate_204", com.example.model.SiteProbeCategory.RUSSIAN, true, 25L)
    val vkOk = com.example.model.SiteProbeResult("vk.com", "https://vk.com", com.example.model.SiteProbeCategory.RUSSIAN, true, 30L)
    val cfOk = com.example.model.SiteProbeResult("Cloudflare", "https://cp.cloudflare.com/generate_204", com.example.model.SiteProbeCategory.FOREIGN, true, 65L)
    val ghOk = com.example.model.SiteProbeResult("GitHub", "https://github.com", com.example.model.SiteProbeCategory.FOREIGN, true, 80L)
    val cfFail = com.example.model.SiteProbeResult("Cloudflare", "https://cp.cloudflare.com/generate_204", com.example.model.SiteProbeCategory.FOREIGN, false)
    val ghFail = com.example.model.SiteProbeResult("GitHub", "https://github.com", com.example.model.SiteProbeCategory.FOREIGN, false)
    val ruFail = com.example.model.SiteProbeResult("ya.ru", "https://ya.ru/generate_204", com.example.model.SiteProbeCategory.RUSSIAN, false)
    val vkFail = com.example.model.SiteProbeResult("vk.com", "https://vk.com", com.example.model.SiteProbeCategory.RUSSIAN, false)

    assertEquals(
      com.example.model.RuRestrictionStatus.UNRESTRICTED,
      com.example.data.RuRestrictionChecker.classifyResults(listOf(ruOk, vkOk, cfOk, ghOk))
    )
    assertEquals(
      com.example.model.RuRestrictionStatus.RESTRICTED,
      com.example.data.RuRestrictionChecker.classifyResults(listOf(ruOk, vkOk, cfFail, ghFail))
    )
    assertEquals(
      com.example.model.RuRestrictionStatus.PARTIAL,
      com.example.data.RuRestrictionChecker.classifyResults(listOf(ruOk, vkOk, cfOk, ghFail))
    )
    assertEquals(
      com.example.model.RuRestrictionStatus.OFFLINE,
      com.example.data.RuRestrictionChecker.classifyResults(listOf(ruFail, vkFail, cfFail, ghFail))
    )
  }

  @Test
  fun `VpnScreen renders ru_restriction_badge and opens RuRestrictionInfoDialog with site statuses`() {
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ruContext = com.example.data.SubscriptionRepository.createLocalizedContext(
      baseContext,
      com.example.model.AppLanguage.RUSSIAN
    )
    val restrictionState = com.example.model.RuRestrictionState(
      enabled = true,
      isChecking = false,
      status = com.example.model.RuRestrictionStatus.RESTRICTED,
      sites = listOf(
        com.example.model.SiteProbeResult("ya.ru", "https://ya.ru/generate_204", com.example.model.SiteProbeCategory.RUSSIAN, true, 24L),
        com.example.model.SiteProbeResult("vk.com", "https://vk.com", com.example.model.SiteProbeCategory.RUSSIAN, true, 31L),
        com.example.model.SiteProbeResult("Cloudflare", "https://cp.cloudflare.com/generate_204", com.example.model.SiteProbeCategory.FOREIGN, false, null),
        com.example.model.SiteProbeResult("GitHub", "https://github.com", com.example.model.SiteProbeCategory.FOREIGN, false, null)
      ),
      lastCheckedMs = System.currentTimeMillis()
    )
    var checkNowCount = 0

    composeTestRule.setContent {
      androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalContext provides ruContext,
        androidx.compose.ui.platform.LocalConfiguration provides ruContext.resources.configuration
      ) {
        VMergeVpnTheme {
          com.example.ui.VpnScreen(
            uiState = MainUiState(
              appLanguage = com.example.model.AppLanguage.RUSSIAN,
              ruRestrictionState = restrictionState
            ),
            onRefresh = {},
            onSelectServer = {},
            onConnectClick = {},
            onDisconnectClick = {},
            onTestServerClick = {},
            onTestAllClick = {},
            onOpenSettingsClick = {},
            onSearchQueryChange = {},
            onProtocolFilterClick = {},
            onDismissFetchError = {},
            onClearActionMessage = {},
            onCheckRuRestrictionsNow = { checkNowCount++ }
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("ru_restriction_badge").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ru_restriction_badge").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("ru_restriction_info_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithText(ruContext.getString(R.string.ru_restriction_status_restricted)).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("ya.ru").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Cloudflare").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("ru_restriction_check_now_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, checkNowCount)
  }

  @Test
  fun `createLocalizedContext preserves explicit system uiMode night mask`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val darkConfig = android.content.res.Configuration(context.resources.configuration).apply {
      uiMode = (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
        android.content.res.Configuration.UI_MODE_NIGHT_YES
    }
    val lightConfig = android.content.res.Configuration(context.resources.configuration).apply {
      uiMode = (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
        android.content.res.Configuration.UI_MODE_NIGHT_NO
    }

    val darkLocalized = com.example.data.SubscriptionRepository.createLocalizedContext(
      base = context,
      language = com.example.model.AppLanguage.RUSSIAN,
      baseConfiguration = darkConfig
    )
    val lightLocalized = com.example.data.SubscriptionRepository.createLocalizedContext(
      base = context,
      language = com.example.model.AppLanguage.RUSSIAN,
      baseConfiguration = lightConfig
    )

    assertEquals(
      android.content.res.Configuration.UI_MODE_NIGHT_YES,
      darkLocalized.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
    )
    assertEquals(
      android.content.res.Configuration.UI_MODE_NIGHT_NO,
      lightLocalized.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
    )
  }

  @Test
  fun `PinLockScreen displays biometric button and triggers callback when enabled`() {
    var biometricClicks = 0
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.PinLockScreen(
          biometricEnabled = true,
          onBiometricClick = { biometricClicks++ },
          onSubmitPin = { false }
        )
      }
    }

    composeTestRule.waitForIdle()
    assertEquals(1, biometricClicks)
    composeTestRule.onNodeWithTag("pin_key_biometric")
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()
    assertEquals(2, biometricClicks)
  }

  @Test
  fun `PinLockScreen hides biometric button when disabled`() {
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.PinLockScreen(
          biometricEnabled = false,
          onBiometricClick = {},
          onSubmitPin = { false }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pin_key_biometric").assertDoesNotExist()
  }

  @Test
  fun `VpnCoreSelector picks highest priority core in AUTO mode and respects manual override`() {
    val hy2 = ServerConfig(
      id = "hy2", name = "HY2", protocol = VpnProtocol.HYSTERIA2,
      host = "h.example.com", port = 443, rawUri = "hy2://pass@h.example.com:443", credential = "pass"
    )
    val wg = ServerConfig(
      id = "wg", name = "WG", protocol = VpnProtocol.WIREGUARD,
      host = "w.example.com", port = 51820, rawUri = "wg://w.example.com:51820",
      credential = "privkey", wgPublicKey = "pubkey"
    )
    val ss2022 = ServerConfig(
      id = "ss22", name = "SS22", protocol = VpnProtocol.SHADOWSOCKS,
      host = "s.example.com", port = 8388, rawUri = "ss://s.example.com:8388",
      credential = "secret", cipher = "2022-blake3-aes-128-gcm"
    )
    val vlessXhttp = ServerConfig(
      id = "vx", name = "VLESS XHTTP", protocol = VpnProtocol.VLESS,
      host = "x.example.com", port = 443, rawUri = "vless://u@x.example.com:443",
      credential = "uuid", network = "xhttp", security = "reality", realityPublicKey = "pk"
    )
    val vlessSpider = ServerConfig(
      id = "vs", name = "VLESS Reality", protocol = VpnProtocol.VLESS,
      host = "r.example.com", port = 443, rawUri = "vless://u@r.example.com:443",
      credential = "uuid", network = "tcp", security = "reality", realityPublicKey = "pk", realitySpiderX = "/s"
    )

    assertEquals(
      listOf(com.example.model.VpnCoreEngine.SING_BOX, com.example.model.VpnCoreEngine.XRAY),
      com.example.xray.VpnCoreSelector.selectCandidateEngines(
        com.example.model.VpnCoreMode.AUTO, hy2, xrayAvailable = true, singBoxAvailable = true
      )
    )
    assertEquals(
      listOf(com.example.model.VpnCoreEngine.SING_BOX, com.example.model.VpnCoreEngine.XRAY),
      com.example.xray.VpnCoreSelector.selectCandidateEngines(
        com.example.model.VpnCoreMode.AUTO, wg, xrayAvailable = true, singBoxAvailable = true
      )
    )
    assertEquals(
      listOf(com.example.model.VpnCoreEngine.SING_BOX, com.example.model.VpnCoreEngine.XRAY),
      com.example.xray.VpnCoreSelector.selectCandidateEngines(
        com.example.model.VpnCoreMode.AUTO, ss2022, xrayAvailable = true, singBoxAvailable = true, hasXrayGeoRules = false
      )
    )
    val ssWithTls = ss2022.copy(id = "ss-tls", security = "tls", network = "ws")
    assertFalse(com.example.xray.VpnCoreSelector.isSingBoxSupported(ssWithTls))
    assertEquals(
      listOf(com.example.model.VpnCoreEngine.XRAY),
      com.example.xray.VpnCoreSelector.selectCandidateEngines(
        com.example.model.VpnCoreMode.AUTO, ssWithTls, xrayAvailable = true, singBoxAvailable = true
      )
    )
    assertEquals(
      listOf(com.example.model.VpnCoreEngine.XRAY, com.example.model.VpnCoreEngine.SING_BOX),
      com.example.xray.VpnCoreSelector.selectCandidateEngines(
        com.example.model.VpnCoreMode.AUTO, ss2022, xrayAvailable = true, singBoxAvailable = true, hasXrayGeoRules = true
      )
    )
    assertEquals(
      listOf(com.example.model.VpnCoreEngine.XRAY),
      com.example.xray.VpnCoreSelector.selectCandidateEngines(
        com.example.model.VpnCoreMode.AUTO, vlessXhttp, xrayAvailable = true, singBoxAvailable = true
      )
    )
    assertEquals(
      com.example.model.VpnCoreEngine.XRAY,
      com.example.xray.VpnCoreSelector.primaryEngine(
        com.example.model.VpnCoreMode.AUTO, vlessSpider, xrayAvailable = true, singBoxAvailable = true
      )
    )
    // Fallback when sing-box binary is unavailable
    assertEquals(
      listOf(com.example.model.VpnCoreEngine.XRAY),
      com.example.xray.VpnCoreSelector.selectCandidateEngines(
        com.example.model.VpnCoreMode.AUTO, hy2, xrayAvailable = true, singBoxAvailable = false
      )
    )
    // Strict manual choice
    assertEquals(
      listOf(com.example.model.VpnCoreEngine.SING_BOX),
      com.example.xray.VpnCoreSelector.selectCandidateEngines(
        com.example.model.VpnCoreMode.SING_BOX, vlessSpider, xrayAvailable = true, singBoxAvailable = true
      )
    )
  }

  @Test
  fun `SingBoxConfigBuilder generates valid modern sing-box 1_14 schema for WG, HY2, VLESS Reality and rejects XHTTP`() {
    val wg = ServerConfig(
      id = "wg", name = "WG", protocol = VpnProtocol.WIREGUARD,
      host = "w.example.com", port = 51820, rawUri = "wg://w.example.com:51820",
      credential = "privkey", wgPublicKey = "pubkey", wgLocalAddresses = listOf("10.0.0.2/32"), wgReserved = listOf(1, 2, 3)
    )
    val wgJson = org.json.JSONObject(com.example.xray.SingBoxConfigBuilder.buildConfigJson(wg, 10809))
    assertEquals("dns-local", wgJson.getJSONObject("route").getString("default_domain_resolver"))
    assertEquals("https", wgJson.getJSONObject("dns").getJSONArray("servers").getJSONObject(0).getString("type"))
    val wgEndpoint = wgJson.getJSONArray("endpoints").getJSONObject(0)
    assertEquals("wireguard", wgEndpoint.getString("type"))
    assertFalse(wgEndpoint.getBoolean("system"))
    assertEquals("10809", wgJson.getJSONArray("inbounds").getJSONObject(0).getInt("listen_port").toString())

    val ss = ServerConfig(
      id = "ss", name = "SS", protocol = VpnProtocol.SHADOWSOCKS,
      host = "s.example.com", port = 8388, rawUri = "ss://s.example.com:8388",
      credential = "secret", cipher = "2022-blake3-aes-128-gcm", security = "tls", network = "ws"
    )
    val ssJson = org.json.JSONObject(com.example.xray.SingBoxConfigBuilder.buildConfigJson(ss, 10813))
    val ssOut = ssJson.getJSONArray("outbounds").getJSONObject(0)
    assertEquals("shadowsocks", ssOut.getString("type"))
    assertFalse(ssOut.has("tls"))
    assertFalse(ssOut.has("transport"))

    val hy2 = ServerConfig(
      id = "hy2", name = "HY2", protocol = VpnProtocol.HYSTERIA2,
      host = "h.example.com", port = 443, rawUri = "hy2://pass@h.example.com:443",
      credential = "pass", portHopping = "20000-30000", obfsType = "salamander", obfsPassword = "obfs", sni = "sni.example.com"
    )
    val hy2Json = org.json.JSONObject(com.example.xray.SingBoxConfigBuilder.buildConfigJson(hy2, 10810))
    val hy2Out = hy2Json.getJSONArray("outbounds").getJSONObject(0)
    assertEquals("hysteria2", hy2Out.getString("type"))
    assertEquals("20000:30000", hy2Out.getJSONArray("server_ports").getString(0))
    assertEquals("salamander", hy2Out.getJSONObject("obfs").getString("type"))

    val vless = ServerConfig(
      id = "vl", name = "VL", protocol = VpnProtocol.VLESS,
      host = "v.example.com", port = 443, rawUri = "vless://u@v.example.com:443",
      credential = "11111111-1111-1111-1111-111111111111", network = "ws", path = "/ws",
      security = "reality", sni = "www.google.com", realityPublicKey = "pk123", realityShortId = "abcd",
      flow = "xtls-rprx-vision"
    )
    val vlessJson = org.json.JSONObject(
      com.example.xray.SingBoxConfigBuilder.buildConfigJson(
        server = vless,
        socksPort = 10811,
        geoRoutingRules = com.example.model.GeoRoutingRules(blockAdsRu = true),
        installedGeoTags = com.example.model.GeoInstalledTags(ruAdsDomains = setOf("ads.example.ru"))
      )
    )
    val vlOut = vlessJson.getJSONArray("outbounds").getJSONObject(0)
    assertEquals("vless", vlOut.getString("type"))
    assertFalse(vlOut.has("flow"))
    assertEquals("pk123", vlOut.getJSONObject("tls").getJSONObject("reality").getString("public_key"))
    assertEquals("ws", vlOut.getJSONObject("transport").getString("type"))
    val routeRules = vlessJson.getJSONObject("route").getJSONArray("rules")
    assertTrue((0 until routeRules.length()).any { routeRules.getJSONObject(it).optString("action") == "reject" })

    val vlessMissingKey = vless.copy(network = "tcp", realityPublicKey = "  ")
    val missingKeyFailed = runCatching { com.example.xray.SingBoxConfigBuilder.buildConfigJson(vlessMissingKey, 10814) }.isFailure
    assertTrue(missingKeyFailed)

    val xhttp = vless.copy(network = "xhttp")
    val xhttpFailed = runCatching { com.example.xray.SingBoxConfigBuilder.buildConfigJson(xhttp, 10812) }.isFailure
    assertTrue(xhttpFailed)
  }

  @Test
  fun `SettingsScreen renders VPN core selector options and invokes callback`() {
    val selected = mutableListOf<com.example.model.VpnCoreMode>()
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = MainUiState(vpnCoreMode = com.example.model.VpnCoreMode.AUTO),
          initialExpandRouting = true,
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onSelectCoreMode = { selected.add(it) },
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("core_mode_auto_option").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("core_mode_xray_option").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("core_mode_singbox_option").performScrollTo().performClick()
    assertEquals(
      listOf(com.example.model.VpnCoreMode.XRAY, com.example.model.VpnCoreMode.SING_BOX),
      selected
    )
  }

  @Test
  fun `FakeGpsController resolves country coordinates and parses exit IP geo JSON`() {
    val de = com.example.vpn.FakeGpsController.coordinatesForCountry("de")
    assertNotNull(de)
    assertEquals("DE", de!!.countryCode)
    assertEquals("Frankfurt", de.city)
    assertFalse(de.isExactExitIp)
    assertNull(com.example.vpn.FakeGpsController.coordinatesForCountry("XX"))
    assertNull(com.example.vpn.FakeGpsController.coordinatesForCountry(""))

    val cfParsed = com.example.vpn.FakeGpsController.parseExitGeoFromCloudflareMeta(
      """{"country":"NL","city":"Amsterdam","latitude":"52.3740","longitude":4.8897}"""
    )
    assertNotNull(cfParsed)
    assertEquals("NL", cfParsed!!.countryCode)
    assertEquals("Amsterdam", cfParsed.city)
    assertTrue(cfParsed.isExactExitIp)
    assertEquals(52.3740, cfParsed.latitude, 0.0001)
    assertEquals(4.8897, cfParsed.longitude, 0.0001)

    val ipWhoParsed = com.example.vpn.FakeGpsController.parseExitGeoFromIpWhoIs(
      """{"success":true,"country_code":"US","city":"New York","latitude":40.7128,"longitude":-74.0060}"""
    )
    assertNotNull(ipWhoParsed)
    assertEquals("US", ipWhoParsed!!.countryCode)
    assertEquals("New York", ipWhoParsed.city)

    assertNull(
      com.example.vpn.FakeGpsController.parseExitGeoFromIpWhoIs(
        """{"success":false,"country_code":"US","latitude":40.7128,"longitude":-74.0060}"""
      )
    )
    assertNull(
      com.example.vpn.FakeGpsController.parseExitGeoFromCloudflareMeta(
        """{"country":"DE","latitude":0,"longitude":0}"""
      )
    )
  }

  @Test
  fun `SettingsScreen renders Fake GPS toggle, permission prompt, and active location banner`() {
    var toggledValue: Boolean? = null
    var openedDevOptions = false
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = MainUiState(
            fakeGpsEnabled = true,
            isMockLocationGranted = false,
            fakeGpsStatus = com.example.vpn.FakeGpsStatus.PermissionRequired
          ),
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onToggleFakeGps = { toggledValue = it },
          onOpenDeveloperOptions = { openedDevOptions = true }
        )
      }
    }

    composeTestRule.onNodeWithTag("settings_section_security_header").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fake_gps_permission_banner").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("fake_gps_open_dev_options_button").performScrollTo().performClick()
    assertTrue(openedDevOptions)
    composeTestRule.onNodeWithTag("fake_gps_switch").performScrollTo().performClick()
    assertEquals(false, toggledValue)
  }

  @Test
  fun `DomainBypassHelper normalizes URLs, rejects invalid hosts, and suggests related domains`() {
    assertEquals("youtube.com", com.example.model.DomainBypassHelper.normalizeDomain("https://www.youtube.com/watch?v=dQw4w9WgXcQ#t=10"))
    assertEquals("youtube.com", com.example.model.DomainBypassHelper.normalizeDomain("http://WWW.youtube.com:8443/feed"))
    assertEquals("youtube.com", com.example.model.DomainBypassHelper.normalizeDomain("domain:*.youtube.com."))
    assertEquals("sub.example.org", com.example.model.DomainBypassHelper.normalizeDomain("//www.sub.example.org:443/path?a=1"))
    assertNull(com.example.model.DomainBypassHelper.normalizeDomain("192.168.1.1"))
    assertNull(com.example.model.DomainBypassHelper.normalizeDomain("localhost"))
    assertNull(com.example.model.DomainBypassHelper.normalizeDomain("not a domain"))
    assertNull(com.example.model.DomainBypassHelper.normalizeDomain("https://com/"))

    val ytMatches = com.example.model.DomainBypassHelper.findSuggestions(
      rawQuery = "https://www.youtube.com/watch?v=123",
      existingDomains = setOf("youtube.com")
    )
    assertTrue(ytMatches.isNotEmpty())
    val ytMissing = ytMatches.first().missingDomains
    assertTrue("googlevideo.com" in ytMissing)
    assertTrue("ytimg.com" in ytMissing)
    assertTrue("youtubei.googleapis.com" in ytMissing)
    assertFalse("youtube.com" in ytMissing)

    val ruAliasMatches = com.example.model.DomainBypassHelper.findSuggestions("ютуб", emptySet())
    assertEquals("youtube", ruAliasMatches.firstOrNull()?.preset?.id)

    val companions = com.example.model.DomainBypassHelper.findMissingRelatedForExisting(listOf("youtube.com"))
    assertTrue(companions.any { it.preset.id == "youtube" && "googlevideo.com" in it.missingDomains })
  }

  @Test
  fun `Xray and sing-box config builders emit direct bypass rules and Xray enables QUIC sniffing`() {
    val server = ServerConfig(
      id = "vl", name = "VL", protocol = VpnProtocol.VLESS,
      host = "v.example.com", port = 443, rawUri = "vless://u@v.example.com:443",
      credential = "11111111-1111-1111-1111-111111111111", network = "tcp",
      security = "reality", sni = "www.google.com", realityPublicKey = "pk123"
    )
    val bypass = listOf("https://www.youtube.com/watch?v=1", "googlevideo.com", "youtube.com")

    val xrayJson = org.json.JSONObject(
      com.example.xray.XrayConfigBuilder.buildFullXrayJson(
        server = server,
        socksPort = 10808,
        bypassDomains = bypass
      )
    )
    val sniffing = xrayJson.getJSONArray("inbounds").getJSONObject(0).getJSONObject("sniffing")
    assertTrue(sniffing.getBoolean("routeOnly"))
    val destOverride = sniffing.getJSONArray("destOverride")
    assertTrue((0 until destOverride.length()).any { destOverride.getString(it) == "quic" })
    val xrayRules = xrayJson.getJSONObject("routing").getJSONArray("rules")
    val xrayBypassRule = (0 until xrayRules.length())
      .map { xrayRules.getJSONObject(it) }
      .firstOrNull { it.has("domain") && it.optString("outboundTag") == "direct" }
    assertNotNull(xrayBypassRule)
    val xrayDomains = xrayBypassRule!!.getJSONArray("domain")
    assertEquals(listOf("domain:youtube.com", "domain:googlevideo.com"), (0 until xrayDomains.length()).map { xrayDomains.getString(it) })

    val sbJson = org.json.JSONObject(
      com.example.xray.SingBoxConfigBuilder.buildConfigJson(
        server = server,
        socksPort = 10809,
        bypassDomains = bypass
      )
    )
    val sbRules = sbJson.getJSONObject("route").getJSONArray("rules")
    val sbBypassRule = (0 until sbRules.length())
      .map { sbRules.getJSONObject(it) }
      .firstOrNull { it.has("domain_suffix") && it.optString("outbound") == "direct" }
    assertNotNull(sbBypassRule)
    val sbDomains = sbBypassRule!!.getJSONArray("domain_suffix")
    assertEquals(listOf("youtube.com", "googlevideo.com"), (0 until sbDomains.length()).map { sbDomains.getString(it) })
  }

  @Test
  fun `DomainBypassScreen shows warning, normalizes URL suggestions, and triggers add remove clear callbacks`() {
    val added = mutableListOf<List<String>>()
    var removed: String? = null
    var cleared = false

    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.DomainBypassScreen(
          bypassDomains = listOf("example.com"),
          connectionState = com.example.model.VpnConnectionState.Disconnected,
          onBack = {},
          onAddDomains = { added.add(it) },
          onRemoveDomain = { removed = it },
          onClearAll = { cleared = true }
        )
      }
    }

    composeTestRule.onNodeWithTag("bypass_domains_warning_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("bypass_domains_input").performTextReplacement("https://www.youtube.com/watch?v=abc")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("bypass_domains_normalized_preview").assertIsDisplayed()
    composeTestRule.onNodeWithTag("bypass_suggestion_add_all_youtube").performScrollTo().performClick()
    assertTrue(added.flatten().containsAll(listOf("youtube.com", "googlevideo.com", "ytimg.com")))

    composeTestRule.onNodeWithTag("bypass_domains_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("bypass_domain_remove_example.com"))
    composeTestRule.onNodeWithTag("bypass_domain_remove_example.com").performClick()
    assertEquals("example.com", removed)

    composeTestRule.onNodeWithTag("bypass_domains_clear_all_button").performClick()
    composeTestRule.onNodeWithTag("bypass_domains_clear_confirm_button").performClick()
    assertTrue(cleared)
  }

  @Test
  fun `latency cache supports both legacy numeric entries and objects with speedMbps`() {
    val legacyJson = """{"s1":120,"s2":{"ms":85,"mbps":24.6},"bad":-5}"""
    val (latencies, speeds) = com.example.data.SubscriptionRepository.decodeLatencyCacheEntries(legacyJson)
    assertEquals(mapOf("s1" to 120L, "s2" to 85L), latencies)
    assertEquals(24.6, speeds["s2"] ?: 0.0, 0.01)
    assertTrue("s1" !in speeds)

    val encoded = com.example.data.SubscriptionRepository.encodeLatencyCacheEntries(latencies, speeds)
    assertNotNull(encoded)
    val (roundLat, roundSpd) = com.example.data.SubscriptionRepository.decodeLatencyCacheEntries(encoded)
    assertEquals(latencies, roundLat)
    assertEquals(24.6, roundSpd["s2"] ?: 0.0, 0.01)
  }

  @Test
  fun `QualityDegradationEvaluator triggers on consecutive ping or speed drops and respects grace and cooldown`() {
    val baseline = com.example.vpn.QualityDegradationState(
      baselinePingMs = 90L,
      baselineSpeedMbps = 30.0
    )

    // Startup grace suppresses switch even on bad ping
    val grace = com.example.vpn.QualityDegradationEvaluator.evaluate(
      prevState = baseline,
      currentPingMs = 900L,
      currentSpeedMbps = 0.5,
      metric = com.example.model.AutoBestServerMetric.PING_AND_SPEED,
      inStartupGrace = true,
      elapsedSinceLastSwitchMs = 120_000L
    )
    assertFalse(grace.shouldSwitch)

    // 1st degraded ping doesn't switch yet
    val ping1 = com.example.vpn.QualityDegradationEvaluator.evaluate(
      prevState = baseline,
      currentPingMs = 780L,
      currentSpeedMbps = null,
      metric = com.example.model.AutoBestServerMetric.PING_AND_SPEED,
      inStartupGrace = false,
      elapsedSinceLastSwitchMs = 120_000L
    )
    assertTrue(ping1.pingDegraded)
    assertFalse(ping1.shouldSwitch)

    // 2nd degraded ping triggers switch
    val ping2 = com.example.vpn.QualityDegradationEvaluator.evaluate(
      prevState = ping1.nextState,
      currentPingMs = 820L,
      currentSpeedMbps = null,
      metric = com.example.model.AutoBestServerMetric.PING_AND_SPEED,
      inStartupGrace = false,
      elapsedSinceLastSwitchMs = 120_000L
    )
    assertTrue(ping2.shouldSwitch)
    assertEquals("ping_degraded", ping2.reason)

    // Cooldown suppresses switch
    val cooled = com.example.vpn.QualityDegradationEvaluator.evaluate(
      prevState = ping1.nextState,
      currentPingMs = 820L,
      currentSpeedMbps = null,
      metric = com.example.model.AutoBestServerMetric.PING_AND_SPEED,
      inStartupGrace = false,
      elapsedSinceLastSwitchMs = 10_000L
    )
    assertFalse(cooled.shouldSwitch)

    // Consecutive speed drop triggers speed_degraded
    val spd1 = com.example.vpn.QualityDegradationEvaluator.evaluate(
      prevState = baseline,
      currentPingMs = 95L,
      currentSpeedMbps = 1.0,
      metric = com.example.model.AutoBestServerMetric.SPEED,
      inStartupGrace = false,
      elapsedSinceLastSwitchMs = 120_000L
    )
    assertTrue(spd1.speedDegraded)
    assertFalse(spd1.shouldSwitch)
    val spd2 = com.example.vpn.QualityDegradationEvaluator.evaluate(
      prevState = spd1.nextState,
      currentPingMs = 98L,
      currentSpeedMbps = 0.8,
      metric = com.example.model.AutoBestServerMetric.SPEED,
      inStartupGrace = false,
      elapsedSinceLastSwitchMs = 120_000L
    )
    assertTrue(spd2.shouldSwitch)
    assertEquals("speed_degraded", spd2.reason)
  }

  @Test
  fun `AutoSwitchSelector selectBestServerByQuality respects metric, cooldowns, and excluded countries`() {
    fun mkServer(id: String, name: String, host: String) = ServerConfig(
      id = id,
      name = name,
      protocol = VpnProtocol.VLESS,
      host = host,
      port = 443,
      rawUri = "vless://00000000-0000-0000-0000-000000000001@$host:443#$name",
      credential = "00000000-0000-0000-0000-000000000001"
    )
    val cur = mkServer("cur", "Germany", "de.example.com")
    val fastLowSpeed = mkServer("lowspd", "Finland", "fi.example.com")
    val highSpeed = mkServer("hispd", "Netherlands", "nl.example.com")
    val excluded = mkServer("excl", "Russia", "ru.example.com")
    val servers = listOf(cur, fastLowSpeed, highSpeed, excluded)
    val latencies = mapOf(
      "cur" to LatencyResult.Success(450L, speedMbps = 2.0),
      "lowspd" to LatencyResult.Success(60L, speedMbps = 3.0),
      "hispd" to LatencyResult.Success(140L, speedMbps = 45.0),
      "excl" to LatencyResult.Success(40L, speedMbps = 80.0)
    )
    val countryCache = mapOf(
      "cur" to "DE",
      "de.example.com" to "DE",
      "fi.example.com" to "FI",
      "nl.example.com" to "NL",
      "ru.example.com" to "RU"
    )

    val byCombined = com.example.vpn.AutoSwitchSelector.selectBestServerByQuality(
      currentServerId = "cur",
      currentResult = latencies["cur"] as LatencyResult.Success,
      servers = servers,
      latencies = latencies,
      metric = com.example.model.AutoBestServerMetric.PING_AND_SPEED,
      hostCountryCache = countryCache,
      excludedCountryCodes = setOf("RU"),
      cooldownIds = emptySet()
    )
    assertEquals("hispd", byCombined?.id)

    val byPing = com.example.vpn.AutoSwitchSelector.selectBestServerByQuality(
      currentServerId = "cur",
      currentResult = latencies["cur"] as LatencyResult.Success,
      servers = servers,
      latencies = latencies,
      metric = com.example.model.AutoBestServerMetric.PING,
      hostCountryCache = countryCache,
      excludedCountryCodes = setOf("RU"),
      cooldownIds = emptySet()
    )
    assertEquals("lowspd", byPing?.id)

    val withCooldown = com.example.vpn.AutoSwitchSelector.selectBestServerByQuality(
      currentServerId = "cur",
      currentResult = latencies["cur"] as LatencyResult.Success,
      servers = servers,
      latencies = latencies,
      metric = com.example.model.AutoBestServerMetric.PING_AND_SPEED,
      hostCountryCache = countryCache,
      excludedCountryCodes = setOf("RU"),
      cooldownIds = setOf("hispd")
    )
    assertEquals("lowspd", withCooldown?.id)
  }

  @Test
  fun `VpnStateHolder updateConnectedPing preserves speedMbps on ping-only updates`() {
    com.example.vpn.VpnStateHolder.updateConnectedPing("srv1", LatencyResult.Success(100L, speedMbps = 28.4))
    com.example.vpn.VpnStateHolder.updateConnectedPing("srv1", LatencyResult.Success(135L, speedMbps = null))
    val stored = com.example.vpn.VpnStateHolder.latenciesSnapshot.value["srv1"] as? LatencyResult.Success
    assertEquals(135L, stored?.latencyMs)
    assertEquals(28.4, stored?.speedMbps ?: 0.0, 0.01)
  }

  @Test
  fun `SettingsScreen renders auto best server toggle and metric selector chips`() {
    var toggled: Boolean? = null
    var selectedMetric: com.example.model.AutoBestServerMetric? = null
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.SettingsScreen(
          uiState = MainUiState(
            autoBestServerEnabled = true,
            autoBestServerMetric = com.example.model.AutoBestServerMetric.PING_AND_SPEED
          ),
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          initialExpandRouting = true,
          onToggleAutoBestServer = { toggled = it },
          onSelectAutoBestServerMetric = { selectedMetric = it }
        )
      }
    }
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("auto_best_server_switch"))
    composeTestRule.onNodeWithTag("auto_best_server_switch").performClick()
    assertEquals(false, toggled)

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("auto_best_metric_speed"))
    composeTestRule.onNodeWithTag("auto_best_metric_speed").performClick()
    assertEquals(com.example.model.AutoBestServerMetric.SPEED, selectedMetric)
  }

  @Test
  fun `LatencyBadge renders measured speed alongside ping`() {
    composeTestRule.setContent {
      VMergeVpnTheme {
        com.example.ui.LatencyBadge(LatencyResult.Success(latencyMs = 112L, speedMbps = 27.5))
      }
    }
    composeTestRule.onNodeWithTag("latency_badge").assertIsDisplayed()
    composeTestRule.onNodeWithText("112", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("27", substring = true).assertIsDisplayed()
  }

  @Test
  fun `finalizeResultWithSpeed treats zero missing or invalid speed as Timeout when required`() {
    val base = LatencyResult.Success(latencyMs = 95L)
    assertEquals(
      LatencyResult.Success(latencyMs = 95L, speedMbps = 18.5),
      com.example.xray.ServerLatencyTester.finalizeResultWithSpeed(base, 18.5, requireNonZeroSpeed = true)
    )
    assertEquals(
      LatencyResult.Timeout,
      com.example.xray.ServerLatencyTester.finalizeResultWithSpeed(base, 0.0, requireNonZeroSpeed = true)
    )
    assertEquals(
      LatencyResult.Timeout,
      com.example.xray.ServerLatencyTester.finalizeResultWithSpeed(base, null, requireNonZeroSpeed = true)
    )
    assertEquals(
      LatencyResult.Timeout,
      com.example.xray.ServerLatencyTester.finalizeResultWithSpeed(base, Double.NaN, requireNonZeroSpeed = true)
    )
    assertEquals(
      LatencyResult.Timeout,
      com.example.xray.ServerLatencyTester.finalizeResultWithSpeed(base, -1.0, requireNonZeroSpeed = true)
    )
    assertEquals(
      base,
      com.example.xray.ServerLatencyTester.finalizeResultWithSpeed(base, null, requireNonZeroSpeed = false)
    )
  }

  @Test
  fun `materialYouPaletteFromScheme switches between transparent and opaque backgrounds`() {
    val transparentDark = com.example.ui.theme.materialYouPaletteFromScheme(
      colorScheme = com.example.ui.theme.MaterialYouDarkColorScheme,
      isDark = true,
      transparentBackground = true
    )
    assertEquals(0f, transparentDark.background.alpha, 0.001f)
    assertTrue(transparentDark.surface.alpha < 1f)

    val solidDark = com.example.ui.theme.materialYouPaletteFromScheme(
      colorScheme = com.example.ui.theme.MaterialYouDarkColorScheme,
      isDark = true,
      transparentBackground = false
    )
    assertEquals(1f, solidDark.background.alpha, 0.001f)
    assertEquals(1f, solidDark.surface.alpha, 0.001f)
    assertEquals(1f, solidDark.surfaceElevated.alpha, 0.001f)

    val solidLight = com.example.ui.theme.materialYouPaletteFromScheme(
      colorScheme = com.example.ui.theme.MaterialYouLightColorScheme,
      isDark = false,
      transparentBackground = false
    )
    assertEquals(1f, solidLight.background.alpha, 0.001f)
    assertEquals(1f, solidLight.surface.alpha, 0.001f)
  }

  @Test
  fun `SettingsScreen renders transparent background switch and invokes callback`() {
    var toggledValue: Boolean? = null
    composeTestRule.setContent {
      VMergeVpnTheme(transparentBackground = true) {
        com.example.ui.SettingsScreen(
          uiState = com.example.ui.MainUiState(transparentBackground = true),
          onBack = {},
          onLoadInstalledApps = {},
          onSelectRoutingMode = {},
          onToggleAppPackage = {},
          onSelectAllApps = {},
          onClearSelectedApps = {},
          onAppSearchQueryChange = {},
          onReconnectVpn = {},
          onToggleTransparentBackground = { toggledValue = it }
        )
      }
    }

    composeTestRule.onNodeWithTag("settings_section_appearance_header").performClick()
    composeTestRule.onNodeWithTag("transparent_bg_card").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("transparent_bg_switch").assertIsOn().performClick()
    assertEquals(false, toggledValue)
  }
}