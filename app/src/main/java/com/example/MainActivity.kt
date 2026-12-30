package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.SubscriptionRepository
import com.example.model.ConnectivityIssue
import com.example.model.ServerConfig
import com.example.model.VpnAppRoutingMode
import com.example.model.VpnConnectionState
import com.example.ui.AppUpdateDialog
import com.example.ui.BiometricAuthHelper
import com.example.ui.MainViewModel
import com.example.ui.PinLockScreen
import com.example.ui.SettingsScreen
import com.example.ui.UserAgreementDialog
import com.example.ui.VpnScreen
import com.example.ui.theme.GhTheme
import com.example.ui.theme.VMergeVpnTheme
import com.example.ui.theme.resolveIsDarkTheme
import com.example.vpn.VpnToggleWidgetProvider
import com.example.vpn.VpnTunnelService

class MainActivity : FragmentActivity() {

    companion object {
        const val EXTRA_TILE_CONNECT = "extra_tile_connect"

        fun createTileConnectIntent(context: Context): Intent {
            return Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_TILE_CONNECT, true)
            }
        }
    }

    private var tileConnectPending by mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_TILE_CONNECT, false)) {
            tileConnectPending = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_TILE_CONNECT, false) == true) {
            tileConnectPending = true
        }
        enableEdgeToEdge()
        setContent {
            val baseContext = LocalContext.current
            val systemConfiguration = LocalConfiguration.current
            val systemNightMode = systemConfiguration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val viewModel: MainViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val isDark = resolveIsDarkTheme(uiState.themeMode)
            val localizedContext = remember(baseContext, uiState.appLanguage, systemNightMode) {
                SubscriptionRepository.createLocalizedContext(
                    base = baseContext,
                    language = uiState.appLanguage,
                    baseConfiguration = systemConfiguration
                )
            }

            SideEffect {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    )
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
            }

            LaunchedEffect(uiState.themeMode, uiState.appLanguage, systemNightMode) {
                VpnToggleWidgetProvider.updateAll(baseContext)
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity
            ) {
                VMergeVpnTheme(
                    themeMode = uiState.themeMode,
                    transparentBackground = uiState.transparentBackground
                ) {
                    val windowBgColor = GhTheme.colors.background
                    SideEffect {
                        if (uiState.transparentBackground) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
                            window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
                            window.setBackgroundDrawable(ColorDrawable(windowBgColor.toArgb()))
                        }
                    }
                    var showSettings by rememberSaveable { mutableStateOf(false) }
                    var showBypassDomains by rememberSaveable { mutableStateOf(false) }
                    var openSettingsWithRoutingExpanded by rememberSaveable { mutableStateOf(false) }

                    LifecycleEventEffect(Lifecycle.Event.ON_START) {
                        viewModel.startPresenceTracking()
                        viewModel.startAutoRefreshLoop()
                        viewModel.startRuRestrictionMonitoring()
                        if (!uiState.awaitingSystemConsent) {
                            viewModel.onAppForegrounded()
                        }
                    }

                    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
                        if (!isChangingConfigurations) {
                            viewModel.stopPresenceTracking()
                            viewModel.stopAutoRefreshLoop()
                            viewModel.stopRuRestrictionMonitoring()
                            if (!uiState.awaitingSystemConsent) {
                                viewModel.lockAppIfPinEnabled()
                                viewModel.applyPendingLauncherIcon()
                            }
                        }
                    }

                    val vpnPermissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.StartActivityForResult()
                    ) { result ->
                        viewModel.setAwaitingSystemConsent(false)
                        val serverToConnect = viewModel.resolvePendingConnectionServer()
                        viewModel.clearPendingConnectionServer()
                        if (result.resultCode == Activity.RESULT_OK && serverToConnect != null) {
                            viewModel.cancelAllTests()
                            ContextCompat.startForegroundService(
                                baseContext,
                                VpnTunnelService.createConnectIntent(
                                    context = baseContext,
                                    server = serverToConnect
                                )
                            )
                        } else if (result.resultCode != Activity.RESULT_OK) {
                            viewModel.onVpnPermissionDenied()
                        }
                    }

                    val notificationPermissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { _ ->
                        val serverToConnect = viewModel.resolvePendingConnectionServer()
                        if (serverToConnect == null) {
                            viewModel.setAwaitingSystemConsent(false)
                            viewModel.clearPendingConnectionServer()
                            return@rememberLauncherForActivityResult
                        }
                        val prepareIntent = VpnService.prepare(baseContext)
                        if (prepareIntent != null) {
                            viewModel.setAwaitingSystemConsent(true)
                            vpnPermissionLauncher.launch(prepareIntent)
                        } else {
                            viewModel.setAwaitingSystemConsent(false)
                            viewModel.clearPendingConnectionServer()
                            viewModel.cancelAllTests()
                            ContextCompat.startForegroundService(
                                baseContext,
                                VpnTunnelService.createConnectIntent(
                                    context = baseContext,
                                    server = serverToConnect
                                )
                            )
                        }
                    }

                    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                                viewModel.refreshMockLocationStatus()
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose {
                            lifecycleOwner.lifecycle.removeObserver(observer)
                        }
                    }

                    val startConnection: (ServerConfig?) -> Unit = { server ->
                        val targetServer = viewModel.resolveConnectionPair(server)
                        if (targetServer == null) {
                            viewModel.onNoServerSelected()
                        } else if (
                            uiState.routingMode == VpnAppRoutingMode.SELECTED_APPS &&
                            uiState.allowedPackages.isEmpty()
                        ) {
                            viewModel.onNoAppsSelectedForVpn()
                        } else if (viewModel.checkConnectivityForConnect() != ConnectivityIssue.NONE) {
                            // Offline / Airplane warning rendered inside status panel
                        } else {
                            viewModel.stopSpeedTest(resetState = true)
                            viewModel.cancelAllTests()
                            viewModel.setPendingConnectionServer(targetServer)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    baseContext,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                viewModel.setAwaitingSystemConsent(true)
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                val prepareIntent = VpnService.prepare(baseContext)
                                if (prepareIntent != null) {
                                    viewModel.setAwaitingSystemConsent(true)
                                    vpnPermissionLauncher.launch(prepareIntent)
                                } else {
                                    viewModel.setAwaitingSystemConsent(false)
                                    viewModel.clearPendingConnectionServer()
                                    ContextCompat.startForegroundService(
                                        baseContext,
                                        VpnTunnelService.createConnectIntent(
                                            context = baseContext,
                                            server = targetServer
                                        )
                                    )
                                }
                            }
                        }
                    }

                    LaunchedEffect(uiState.isPinStateResolved, uiState.isAppUnlocked, tileConnectPending) {
                        if (uiState.isPinStateResolved && tileConnectPending && uiState.isAppUnlocked) {
                            tileConnectPending = false
                            val currentState = uiState.connectionState
                            if (currentState !is VpnConnectionState.Connected &&
                                currentState !is VpnConnectionState.Connecting &&
                                currentState !is VpnConnectionState.KillSwitchActive
                            ) {
                                startConnection(null)
                            }
                        }
                    }

                    val backdropColor = if (uiState.transparentBackground) {
                        if (isDark) Color.Black.copy(alpha = 0.61f)
                        else Color.White.copy(alpha = 0.58f)
                    } else {
                        windowBgColor
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(backdropColor)
                    ) {
                    if (!uiState.isPinStateResolved || !uiState.isUserAgreementResolved) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = GhTheme.colors.background
                        ) {}
                    } else if (uiState.isPinEnabled && !uiState.isAppUnlocked) {
                        val canUseBiometric = uiState.isBiometricEnabled && uiState.isBiometricAvailable
                        PinLockScreen(
                            isTileConnectPrompt = tileConnectPending,
                            biometricEnabled = canUseBiometric,
                            onBiometricClick = {
                                if (canUseBiometric) {
                                    BiometricAuthHelper.showBiometricPrompt(
                                        activity = this@MainActivity,
                                        title = localizedContext.getString(R.string.biometric_prompt_title),
                                        subtitle = localizedContext.getString(R.string.biometric_prompt_subtitle),
                                        negativeButtonText = localizedContext.getString(R.string.biometric_prompt_use_pin),
                                        onSuccess = { viewModel.unlockWithBiometric() }
                                    )
                                }
                            },
                            onSubmitPin = viewModel::verifyAndUnlockPin
                        )
                    } else if (showBypassDomains) {
                        com.example.ui.DomainBypassScreen(
                            bypassDomains = uiState.bypassDomains,
                            connectionState = uiState.connectionState,
                            onBack = { showBypassDomains = false },
                            onAddDomains = viewModel::addBypassDomains,
                            onRemoveDomain = viewModel::removeBypassDomain,
                            onClearAll = viewModel::clearBypassDomains
                        )
                    } else if (showSettings) {
                        SettingsScreen(
                            uiState = uiState,
                            onBack = {
                                showSettings = false
                                openSettingsWithRoutingExpanded = false
                            },
                            onOpenBypassDomains = { showBypassDomains = true },
                            initialExpandRouting = openSettingsWithRoutingExpanded,
                            onLoadInstalledApps = { viewModel.loadInstalledApps() },
                            onSelectRoutingMode = viewModel::setVpnRoutingMode,
                            onSelectCoreMode = viewModel::setVpnCoreMode,
                            onToggleAppPackage = viewModel::toggleAppPackage,
                            onSelectAllApps = viewModel::selectAllInstalledApps,
                            onClearSelectedApps = viewModel::clearSelectedAppPackages,
                            onAppSearchQueryChange = viewModel::updateAppSearchQuery,
                            onReconnectVpn = {
                                val active = (uiState.connectionState as? VpnConnectionState.Connected)?.server
                                    ?: uiState.selectedServer
                                startConnection(active)
                            },
                            onSelectUpdateFrequency = viewModel::setAutoUpdateFrequency,
                            onToggleUpdateWifiOnly = viewModel::setUpdateWifiOnly,
                            onToggleRuRestrictionMonitor = viewModel::setRuRestrictionMonitorEnabled,
                            onSelectConcurrentTestsCount = viewModel::setConcurrentTestsCount,
                            onToggleRemoveDeadConnected = viewModel::setRemoveDeadConnectedConfig,
                            onSelectThemeMode = viewModel::setThemeMode,
                            onToggleTransparentBackground = viewModel::setTransparentBackground,
                            onSelectAppLanguage = viewModel::setAppLanguage,
                            onToggleAutoSwitchOnFailure = viewModel::setAutoSwitchOnFailure,
                            onToggleAutoBestServer = viewModel::setAutoBestServerEnabled,
                            onSelectAutoBestServerMetric = viewModel::setAutoBestServerMetric,
                            onToggleExcludedCountry = viewModel::toggleExcludedCountry,
                            onClearExcludedCountries = viewModel::clearExcludedCountries,
                            onToggleKillSwitch = viewModel::setKillSwitchEnabled,
                            onToggleFakeGps = viewModel::setFakeGpsEnabled,
                            onOpenDeveloperOptions = {
                                com.example.vpn.FakeGpsController.openDeveloperOptions(baseContext)
                            },
                            onSetPin = viewModel::setPinCode,
                            onChangePin = viewModel::changePinCode,
                            onRemovePin = viewModel::removePinCode,
                            onToggleBiometricUnlock = viewModel::setBiometricUnlockEnabled,
                            onPingCheckUrlChange = viewModel::setPingCheckUrl,
                            onToggleGeoRule = viewModel::setGeoRoutingRule,
                            onUpdateGeoFiles = viewModel::updateGeoFiles,
                            onCheckAppUpdate = { viewModel.checkForAppUpdate(silent = false) },
                            onConsumeUpdateStatus = viewModel::consumeManualUpdateStatus
                        )
                    } else {
                        VpnScreen(
                            uiState = uiState,
                            trafficFlow = viewModel.trafficSnapshot,
                            speedTestFlow = viewModel.speedTestState,
                            onStartSpeedTest = viewModel::startSpeedTest,
                            onStopSpeedTest = { viewModel.stopSpeedTest(resetState = false) },
                            onRefresh = { viewModel.refreshServers(autoCheckPriority = false) },
                            onCancelRefresh = viewModel::cancelRefresh,
                            onSelectServer = viewModel::selectServer,
                            onConnectClick = startConnection,
                            onDisconnectClick = {
                                baseContext.startService(
                                    VpnTunnelService.createDisconnectIntent(
                                        context = baseContext,
                                        reason = "user_button"
                                    )
                                )
                            },
                            onTestServerClick = viewModel::testServer,
                            onTestAllClick = viewModel::testAllServers,
                            onRemoveBrokenClick = viewModel::removeNonWorkingServers,
                            onOpenSettingsClick = {
                                viewModel.loadInstalledApps()
                                showSettings = true
                            },
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onProtocolFilterClick = viewModel::selectProtocolFilter,
                            onCountryFilterClick = viewModel::selectCountryFilter,
                            onDismissFetchError = viewModel::dismissFetchError,
                            onClearActionMessage = viewModel::clearActionMessage,
                            onDeleteServers = { deletedIds ->
                                val activeId = (uiState.connectionState as? VpnConnectionState.Connected)?.server?.id
                                    ?: (uiState.connectionState as? VpnConnectionState.Connecting)?.server?.id
                                if (activeId != null && activeId in deletedIds) {
                                    baseContext.startService(
                                        VpnTunnelService.createDisconnectIntent(
                                            context = baseContext,
                                            reason = "deleted_active_config"
                                        )
                                    )
                                }
                                viewModel.deleteServers(deletedIds)
                            },
                            onUpdateGeoFiles = viewModel::updateGeoFiles,
                            onOpenAppUpdate = viewModel::openAppUpdateDialog,
                            onCheckRuRestrictionsNow = viewModel::checkRuRestrictionsNow
                        )
                    }

                    if (uiState.isPinStateResolved &&
                        uiState.isUserAgreementResolved &&
                        (!uiState.isPinEnabled || uiState.isAppUnlocked) &&
                        !uiState.isUserAgreementAccepted
                    ) {
                        UserAgreementDialog(
                            onAccept = { viewModel.acceptUserAgreement() },
                            onOpenRouting = {
                                viewModel.acceptUserAgreement()
                                viewModel.loadInstalledApps()
                                openSettingsWithRoutingExpanded = true
                                showSettings = true
                            },
                            onExit = { finish() }
                        )
                    }

                    val pendingUpdate = uiState.availableAppUpdate
                    if (uiState.showAppUpdateDialog && pendingUpdate != null) {
                        AppUpdateDialog(
                            release = pendingUpdate,
                            downloadState = uiState.appUpdateDownloadState,
                            language = uiState.appLanguage,
                            unknownSourcesHintVisible = uiState.unknownSourcesHintVisible,
                            onDismiss = viewModel::dismissAppUpdateDialog,
                            onStartDownload = viewModel::startAppUpdateDownload,
                            onCancelDownload = viewModel::cancelAppUpdateDownload,
                            onInstallApk = { viewModel.installDownloadedApk(baseContext) }
                        )
                    }
                    }
                }
            }
        }
    }
}
