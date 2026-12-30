package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.AppLogStore
import com.example.data.GeoFilesRepository
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.AutoUpdateFrequency
import com.example.model.GeoRoutingRule
import com.example.model.TrafficFormatter
import com.example.model.VpnAppRoutingMode
import com.example.model.VpnConnectionState
import com.example.ui.theme.GhTheme
import com.example.xray.LibXrayBridge
import com.example.xray.ServerLatencyTester
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
    onLoadInstalledApps: () -> Unit,
    onSelectRoutingMode: (VpnAppRoutingMode) -> Unit,
    onSelectCoreMode: (com.example.model.VpnCoreMode) -> Unit = {},
    onOpenBypassDomains: () -> Unit = {},
    onToggleAppPackage: (String) -> Unit,
    onSelectAllApps: () -> Unit,
    onClearSelectedApps: () -> Unit,
    onAppSearchQueryChange: (String) -> Unit,
    onReconnectVpn: () -> Unit,
    onSelectUpdateFrequency: (AutoUpdateFrequency) -> Unit = {},
    onToggleUpdateWifiOnly: (Boolean) -> Unit = {},
    onToggleRuRestrictionMonitor: (Boolean) -> Unit = {},
    onSelectConcurrentTestsCount: (Int) -> Unit = {},
    onToggleRemoveDeadConnected: (Boolean) -> Unit = {},
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    onToggleTransparentBackground: (Boolean) -> Unit = {},
    onSelectAppLanguage: (AppLanguage) -> Unit = {},
    onToggleAutoSwitchOnFailure: (Boolean) -> Unit = {},
    onToggleAutoBestServer: (Boolean) -> Unit = {},
    onSelectAutoBestServerMetric: (com.example.model.AutoBestServerMetric) -> Unit = {},
    onToggleExcludedCountry: (String) -> Unit = {},
    onClearExcludedCountries: () -> Unit = {},
    onToggleKillSwitch: (Boolean) -> Unit = {},
    onToggleFakeGps: (Boolean) -> Unit = {},
    onOpenDeveloperOptions: () -> Unit = {},
    onSetPin: (String) -> Boolean = { true },
    onChangePin: (String, String) -> Boolean = { _, _ -> true },
    onRemovePin: (String) -> Boolean = { true },
    onToggleBiometricUnlock: (Boolean) -> Unit = {},
    onPingCheckUrlChange: (String) -> Unit = {},
    onToggleGeoRule: (GeoRoutingRule, Boolean) -> Unit = { _, _ -> },
    onUpdateGeoFiles: () -> Unit = {},
    onCheckAppUpdate: () -> Unit = {},
    onConsumeUpdateStatus: () -> Unit = {},
    initialExpandRouting: Boolean = false,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onConsumeUpdateStatus()
        onBack()
    }

    var isAppearanceExpanded by rememberSaveable { mutableStateOf(false) }
    var isRoutingExpanded by rememberSaveable(initialExpandRouting) { mutableStateOf(initialExpandRouting) }
    var isTestingExpanded by rememberSaveable { mutableStateOf(false) }
    var isSecurityExpanded by rememberSaveable { mutableStateOf(false) }
    var isGeoExpanded by rememberSaveable { mutableStateOf(false) }
    var isLogsExpanded by rememberSaveable { mutableStateOf(false) }
    var isAboutExpanded by rememberSaveable { mutableStateOf(false) }
    var isAppsListExpanded by rememberSaveable { mutableStateOf(false) }

    var showSetPinDialog by rememberSaveable { mutableStateOf(false) }
    var showChangePinDialog by rememberSaveable { mutableStateOf(false) }
    var showRemovePinDialog by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val appLogs by AppLogStore.logs.collectAsStateWithLifecycle()
    var xrayVersion by rememberSaveable { mutableStateOf<String?>(null) }
    var singBoxVersion by rememberSaveable { mutableStateOf<String?>(null) }
    var singBoxAvailable by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val (resolvedXray, resolvedSingBox, sbAvail) = withContext(Dispatchers.IO) {
            LibXrayBridge.initContext(context.applicationContext)
            val xray = runCatching { LibXrayBridge.getVersion() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
            val available = com.example.xray.SingBoxBridge.isAvailable(context.applicationContext)
            val sb = if (available) {
                runCatching { com.example.xray.SingBoxBridge.getVersion(context.applicationContext) }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            } else null
            Triple(xray, sb, available)
        }
        if (!resolvedXray.isNullOrBlank()) {
            xrayVersion = resolvedXray
        }
        singBoxAvailable = sbAvail
        if (!resolvedSingBox.isNullOrBlank()) {
            singBoxVersion = resolvedSingBox
        }
    }

    LaunchedEffect(uiState.routingMode) {
        if (uiState.routingMode == VpnAppRoutingMode.SELECTED_APPS) {
            onLoadInstalledApps()
        }
    }

    val themeModeName = when (uiState.themeMode) {
        AppThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system_title)
        AppThemeMode.LIGHT -> stringResource(R.string.settings_theme_light_title)
        AppThemeMode.DARK -> stringResource(R.string.settings_theme_dark_title)
    }
    val languageSubtitle = when (uiState.appLanguage) {
        AppLanguage.RUSSIAN -> stringResource(R.string.settings_lang_russian_title)
        AppLanguage.ENGLISH -> stringResource(R.string.settings_lang_english_title)
    }
    val backgroundShort = stringResource(
        if (uiState.transparentBackground) R.string.settings_transparent_bg_on_short
        else R.string.settings_transparent_bg_off_short
    )
    val appearanceSubtitle = "$themeModeName • $backgroundShort • $languageSubtitle"

    val routingSubtitle = if (uiState.routingMode == VpnAppRoutingMode.ALL_APPS) {
        stringResource(R.string.settings_routing_all_title)
    } else {
        "${stringResource(R.string.settings_routing_selected_title)} (${uiState.allowedPackages.size})"
    }
    val autoSwitchStatus = if (uiState.autoSwitchOnFailure) {
        stringResource(R.string.settings_autoswitch_on_short)
    } else {
        stringResource(R.string.settings_autoswitch_off_short)
    }
    val coreModeShort = when (uiState.vpnCoreMode) {
        com.example.model.VpnCoreMode.AUTO -> stringResource(R.string.settings_core_auto_short)
        com.example.model.VpnCoreMode.XRAY -> "Xray-core"
        com.example.model.VpnCoreMode.SING_BOX -> "sing-box"
    }
    val routingGroupSubtitle = buildString {
        append(coreModeShort)
        append(" • ")
        append(routingSubtitle)
        append(" • ")
        append(autoSwitchStatus)
        if (uiState.autoBestServerEnabled) {
            append(" • ")
            append(stringResource(R.string.settings_auto_best_on_short))
        }
        if (uiState.excludedCountryCodes.isNotEmpty()) {
            append(" • ")
            append(stringResource(R.string.settings_autoswitch_excluded_short, uiState.excludedCountryCodes.size))
        }
    }

    val updateFreqTitle = when (uiState.updateFrequency) {
        AutoUpdateFrequency.MANUAL -> stringResource(R.string.settings_update_freq_manual_title)
        AutoUpdateFrequency.AUTO_HOURLY -> stringResource(R.string.settings_update_freq_auto_title)
    }
    val concurrencySubtitle = stringResource(
        R.string.settings_testing_concurrency_subtitle,
        uiState.concurrentTestsCount
    )
    val pingHost = uiState.pingCheckUrl.ifBlank { ServerLatencyTester.DEFAULT_TEST_URL }
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore("/")
    val configsAndTestingSubtitle = "$updateFreqTitle • $concurrencySubtitle • $pingHost"

    val killSwitchSubtitle = stringResource(
        if (uiState.killSwitchEnabled) R.string.settings_kill_switch_on_short
        else R.string.settings_kill_switch_off_short
    )
    val pinSubtitle = stringResource(
        if (uiState.isPinEnabled) R.string.settings_pin_set_short
        else R.string.settings_pin_unset_short
    )
    val fakeGpsShort = if (uiState.fakeGpsEnabled) {
        " • " + stringResource(R.string.settings_fake_gps_on_short)
    } else {
        ""
    }
    val securitySubtitle = "$killSwitchSubtitle$fakeGpsShort • PIN: $pinSubtitle"

    val colors = GhTheme.colors

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = {
                            onConsumeUpdateStatus()
                            onBack()
                        },
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("settings_back_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(1.dp, colors.border, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = colors.textEmphasis,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textEmphasis,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .testTag("settings_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            item(key = "appearance_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionHeaderRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.settings_section_appearance),
                        subtitle = appearanceSubtitle,
                        expanded = isAppearanceExpanded,
                        onToggle = { isAppearanceExpanded = !isAppearanceExpanded },
                        iconTint = colors.greenPrimary,
                        modifier = Modifier.testTag("settings_section_appearance_header")
                    )

                    AnimatedVisibility(
                        visible = isAppearanceExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HyperOsSubSectionLabel(text = stringResource(R.string.settings_theme_label))

                            RadioOptionCard(
                                title = stringResource(R.string.settings_theme_system_title),
                                description = stringResource(R.string.settings_theme_system_desc),
                                selected = uiState.themeMode == AppThemeMode.SYSTEM,
                                onClick = { onSelectThemeMode(AppThemeMode.SYSTEM) },
                                modifier = Modifier.testTag("theme_mode_system")
                            )
                            RadioOptionCard(
                                title = stringResource(R.string.settings_theme_light_title),
                                description = stringResource(R.string.settings_theme_light_desc),
                                selected = uiState.themeMode == AppThemeMode.LIGHT,
                                onClick = { onSelectThemeMode(AppThemeMode.LIGHT) },
                                modifier = Modifier.testTag("theme_mode_light")
                            )
                            RadioOptionCard(
                                title = stringResource(R.string.settings_theme_dark_title),
                                description = stringResource(R.string.settings_theme_dark_desc),
                                selected = uiState.themeMode == AppThemeMode.DARK,
                                onClick = { onSelectThemeMode(AppThemeMode.DARK) },
                                modifier = Modifier.testTag("theme_mode_dark")
                            )

                            Text(
                                text = stringResource(R.string.settings_theme_system_colors_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )

                            SwitchOptionCard(
                                title = stringResource(R.string.settings_transparent_bg_title),
                                description = stringResource(R.string.settings_transparent_bg_desc),
                                checked = uiState.transparentBackground,
                                onCheckedChange = onToggleTransparentBackground,
                                switchTag = "transparent_bg_switch",
                                modifier = Modifier.testTag("transparent_bg_card")
                            )

                            HyperOsSubSectionLabel(text = stringResource(R.string.settings_section_language))

                            RadioOptionCard(
                                title = stringResource(R.string.settings_lang_russian_title),
                                description = stringResource(R.string.settings_lang_russian_desc),
                                selected = uiState.appLanguage == AppLanguage.RUSSIAN,
                                onClick = { onSelectAppLanguage(AppLanguage.RUSSIAN) },
                                modifier = Modifier.testTag("lang_ru")
                            )
                            RadioOptionCard(
                                title = stringResource(R.string.settings_lang_english_title),
                                description = stringResource(R.string.settings_lang_english_desc),
                                selected = uiState.appLanguage == AppLanguage.ENGLISH,
                                onClick = { onSelectAppLanguage(AppLanguage.ENGLISH) },
                                modifier = Modifier.testTag("lang_en")
                            )
                        }
                    }
                }
            }

            item(key = "routing_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionHeaderRow(
                        icon = Icons.Default.Tune,
                        title = stringResource(R.string.settings_section_routing_and_autoswitch),
                        subtitle = routingGroupSubtitle,
                        expanded = isRoutingExpanded,
                        onToggle = { isRoutingExpanded = !isRoutingExpanded },
                        iconTint = colors.blueAccent,
                        modifier = Modifier.testTag("settings_section_routing_header")
                    )

                    AnimatedVisibility(
                        visible = isRoutingExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (uiState.connectionState is VpnConnectionState.Connected) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colors.yellowSubtle,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                        val fontScale = LocalDensity.current.fontScale
                                        val stackReconnect = maxWidth < 290.dp || fontScale >= 1.25f

                                        val reconnectButton: @Composable () -> Unit = {
                                            TextButton(
                                                onClick = onReconnectVpn,
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Refresh,
                                                    contentDescription = null,
                                                    tint = colors.textEmphasis,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = stringResource(R.string.action_reconnect),
                                                    color = colors.textEmphasis,
                                                    maxLines = 2,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }

                                        if (stackReconnect) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.settings_reconnect_hint),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = colors.yellow
                                                )
                                                Box(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    contentAlignment = Alignment.CenterEnd
                                                ) {
                                                    reconnectButton()
                                                }
                                            }
                                        } else {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.settings_reconnect_hint),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = colors.yellow,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                reconnectButton()
                                            }
                                        }
                                    }
                                }
                            }

                            HyperOsSubSectionLabel(text = stringResource(R.string.settings_section_core))

                            RadioOptionCard(
                                title = stringResource(R.string.settings_core_auto_title),
                                description = stringResource(R.string.settings_core_auto_desc),
                                selected = uiState.vpnCoreMode == com.example.model.VpnCoreMode.AUTO,
                                onClick = { onSelectCoreMode(com.example.model.VpnCoreMode.AUTO) },
                                modifier = Modifier.testTag("core_mode_auto_option")
                            )

                            RadioOptionCard(
                                title = stringResource(R.string.settings_core_xray_title),
                                description = stringResource(R.string.settings_core_xray_desc),
                                selected = uiState.vpnCoreMode == com.example.model.VpnCoreMode.XRAY,
                                onClick = { onSelectCoreMode(com.example.model.VpnCoreMode.XRAY) },
                                modifier = Modifier.testTag("core_mode_xray_option")
                            )

                            RadioOptionCard(
                                title = stringResource(R.string.settings_core_singbox_title),
                                description = stringResource(
                                    if (singBoxAvailable) R.string.settings_core_singbox_desc
                                    else R.string.settings_core_singbox_unavailable
                                ),
                                selected = uiState.vpnCoreMode == com.example.model.VpnCoreMode.SING_BOX,
                                onClick = { onSelectCoreMode(com.example.model.VpnCoreMode.SING_BOX) },
                                modifier = Modifier.testTag("core_mode_singbox_option")
                            )

                            HyperOsSubSectionLabel(text = stringResource(R.string.settings_section_routing))
                            RadioOptionCard(
                                title = stringResource(R.string.settings_routing_all_title),
                                description = stringResource(R.string.settings_routing_all_desc),
                                selected = uiState.routingMode == VpnAppRoutingMode.ALL_APPS,
                                onClick = { onSelectRoutingMode(VpnAppRoutingMode.ALL_APPS) },
                                modifier = Modifier.testTag("routing_mode_all")
                            )
                            RadioOptionCard(
                                title = stringResource(R.string.settings_routing_selected_title),
                                description = stringResource(R.string.settings_routing_selected_desc),
                                selected = uiState.routingMode == VpnAppRoutingMode.SELECTED_APPS,
                                onClick = { onSelectRoutingMode(VpnAppRoutingMode.SELECTED_APPS) },
                                modifier = Modifier.testTag("routing_mode_selected")
                            )
                        }
                    }
                }
            }

            if (isRoutingExpanded &&
                uiState.routingMode == VpnAppRoutingMode.SELECTED_APPS &&
                uiState.allowedPackages.isEmpty()
            ) {
                item(key = "routing_no_apps_warning") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.yellowSubtle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("routing_no_apps_warning")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = colors.yellow,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.settings_routing_no_apps_warning),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.yellow,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (isRoutingExpanded && uiState.routingMode == VpnAppRoutingMode.SELECTED_APPS) {
                item(key = "apps_list_header") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SectionHeaderRow(
                            icon = Icons.Default.Apps,
                            title = stringResource(R.string.settings_section_apps_list),
                            subtitle = stringResource(
                                R.string.settings_apps_selected_count,
                                uiState.allowedPackages.size
                            ),
                            expanded = isAppsListExpanded,
                            onToggle = { isAppsListExpanded = !isAppsListExpanded },
                            iconTint = colors.greenPrimary,
                            modifier = Modifier.testTag("settings_section_apps_header")
                        )

                        AnimatedVisibility(
                            visible = isAppsListExpanded,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onSelectAllApps,
                                        enabled = uiState.installedApps.isNotEmpty(),
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, colors.border),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_apps_select_all),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textPrimary,
                                            maxLines = 2,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onClearSelectedApps,
                                        enabled = uiState.allowedPackages.isNotEmpty(),
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, colors.border),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_apps_clear_all),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textSecondary,
                                            maxLines = 2,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = uiState.appSearchQuery,
                                    onValueChange = onAppSearchQueryChange,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("apps_search_input"),
                                    singleLine = true,
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.settings_apps_search_placeholder),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textSecondary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = null,
                                            tint = colors.textSecondary
                                        )
                                    },
                                    trailingIcon = {
                                        if (uiState.appSearchQuery.isNotEmpty()) {
                                            IconButton(onClick = { onAppSearchQueryChange("") }) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = stringResource(R.string.cd_clear_search),
                                                    tint = colors.textSecondary
                                                )
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = colors.greenPrimary,
                                        unfocusedBorderColor = Color.Transparent,
                                        focusedContainerColor = colors.surface,
                                        unfocusedContainerColor = colors.surface,
                                        focusedTextColor = colors.textPrimary,
                                        unfocusedTextColor = colors.textPrimary
                                    )
                                )
                            }
                        }
                    }
                }

                if (isAppsListExpanded) {
                    if (uiState.isLoadingApps) {
                        item(key = "apps_loading") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.greenText
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.settings_apps_loading),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    } else if (uiState.filteredInstalledApps.isEmpty()) {
                        item(key = "apps_empty") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_apps_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(
                            items = uiState.filteredInstalledApps,
                            key = { it.packageName }
                        ) { app ->
                            val checked = app.packageName in uiState.allowedPackages
                            InstalledAppRow(
                                app = app,
                                checked = checked,
                                onToggle = { onToggleAppPackage(app.packageName) }
                            )
                        }
                    }
                }
            }

            if (isRoutingExpanded) {
                item(key = "autoswitch_controls") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HyperOsSubSectionLabel(text = stringResource(R.string.settings_section_autoswitch))

                        SwitchOptionCard(
                            title = stringResource(R.string.settings_autoswitch_toggle_title),
                            description = stringResource(R.string.settings_autoswitch_toggle_desc),
                            checked = uiState.autoSwitchOnFailure,
                            onCheckedChange = onToggleAutoSwitchOnFailure,
                            modifier = Modifier.testTag("auto_switch_card"),
                            switchTag = "auto_switch_switch"
                        )

                        SwitchOptionCard(
                            title = stringResource(R.string.settings_auto_best_title),
                            description = stringResource(R.string.settings_auto_best_desc),
                            checked = uiState.autoBestServerEnabled,
                            onCheckedChange = onToggleAutoBestServer,
                            modifier = Modifier.testTag("auto_best_server_card"),
                            switchTag = "auto_best_server_switch"
                        )

                        if (uiState.autoBestServerEnabled) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auto_best_metric_card")
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_auto_best_metric_label),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textEmphasis
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        val metricOptions = listOf(
                                            com.example.model.AutoBestServerMetric.PING_AND_SPEED to R.string.settings_auto_best_metric_both,
                                            com.example.model.AutoBestServerMetric.SPEED to R.string.settings_auto_best_metric_speed,
                                            com.example.model.AutoBestServerMetric.PING to R.string.settings_auto_best_metric_ping
                                        )
                                        metricOptions.forEach { (metric, labelRes) ->
                                            val selected = uiState.autoBestServerMetric == metric
                                            androidx.compose.material3.FilterChip(
                                                selected = selected,
                                                onClick = { onSelectAutoBestServerMetric(metric) },
                                                label = { Text(text = stringResource(labelRes), maxLines = 1) },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("auto_best_metric_${metric.storageKey}")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.settings_excluded_countries_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textEmphasis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onClearExcludedCountries,
                                enabled = uiState.excludedCountryCodes.isNotEmpty(),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("excluded_countries_clear_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_excluded_countries_clear),
                                    color = if (uiState.excludedCountryCodes.isNotEmpty()) {
                                        colors.greenPrimary
                                    } else {
                                        colors.textSecondary
                                    },
                                    maxLines = 2,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.settings_excluded_countries_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )

                        if (uiState.availableExclusionCountries.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("excluded_countries_empty_state")
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_excluded_countries_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isRoutingExpanded && uiState.availableExclusionCountries.isNotEmpty()) {
                items(
                    items = uiState.availableExclusionCountries,
                    key = { "excluded_country_${it.first}" }
                ) { (code, label) ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ExcludedCountryRow(
                            countryCode = code,
                            countryName = label,
                            checked = code in uiState.excludedCountryCodes,
                            onToggle = { onToggleExcludedCountry(code) }
                        )
                    }
                }
            }

            item(key = "bypass_domains_entry") {
                val bypassCount = uiState.bypassDomains.size
                val bypassSubtitle = if (bypassCount == 0) {
                    stringResource(R.string.settings_bypass_domains_empty_short)
                } else {
                    stringResource(R.string.settings_bypass_domains_count_short, bypassCount)
                }
                val cardShape = RoundedCornerShape(22.dp)
                Surface(
                    onClick = onOpenBypassDomains,
                    shape = cardShape,
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.border),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("settings_bypass_domains_entry")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (bypassCount > 0) colors.greenPrimary.copy(alpha = 0.18f)
                                    else colors.surfaceElevated
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AltRoute,
                                contentDescription = null,
                                tint = if (bypassCount > 0) colors.greenPrimary else colors.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_bypass_domains_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textEmphasis,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = bypassSubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            item(key = "testing_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionHeaderRow(
                        icon = Icons.Default.Speed,
                        title = stringResource(R.string.settings_section_configs_and_testing),
                        subtitle = configsAndTestingSubtitle,
                        expanded = isTestingExpanded,
                        onToggle = { isTestingExpanded = !isTestingExpanded },
                        iconTint = colors.greenPrimary,
                        modifier = Modifier.testTag("settings_section_testing_header")
                    )

                    AnimatedVisibility(
                        visible = isTestingExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        val keyboardController = LocalSoftwareKeyboardController.current
                        var pingUrlDraft by rememberSaveable(uiState.pingCheckUrl) {
                            mutableStateOf(uiState.pingCheckUrl)
                        }
                        var showPingUrlError by rememberSaveable { mutableStateOf(false) }

                        val applyPingUrlDraft: () -> Unit = {
                            if (ServerLatencyTester.isValidTestUrl(pingUrlDraft)) {
                                val normalized = ServerLatencyTester.normalizeTestUrl(pingUrlDraft)
                                pingUrlDraft = normalized
                                showPingUrlError = false
                                onPingCheckUrlChange(normalized)
                                keyboardController?.hide()
                            } else {
                                showPingUrlError = true
                            }
                        }

                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                        HyperOsSubSectionLabel(text = stringResource(R.string.settings_update_when_label))

                        RadioOptionCard(
                            title = stringResource(R.string.settings_update_freq_manual_title),
                            description = stringResource(R.string.settings_update_freq_manual_desc),
                            selected = uiState.updateFrequency == AutoUpdateFrequency.MANUAL,
                            onClick = { onSelectUpdateFrequency(AutoUpdateFrequency.MANUAL) },
                            modifier = Modifier.testTag("update_freq_manual")
                        )
                        RadioOptionCard(
                            title = stringResource(R.string.settings_update_freq_auto_title),
                            description = stringResource(R.string.settings_update_freq_auto_desc),
                            selected = uiState.updateFrequency == AutoUpdateFrequency.AUTO_HOURLY,
                            onClick = { onSelectUpdateFrequency(AutoUpdateFrequency.AUTO_HOURLY) },
                            modifier = Modifier.testTag("update_freq_auto")
                        )

                        HyperOsSubSectionLabel(text = stringResource(R.string.settings_update_how_label))

                        SwitchOptionCard(
                            title = stringResource(R.string.settings_update_wifi_only_title),
                            description = stringResource(R.string.settings_update_wifi_only_desc),
                            checked = uiState.updateWifiOnly,
                            onCheckedChange = onToggleUpdateWifiOnly,
                            modifier = Modifier.testTag("update_wifi_only_card"),
                            switchTag = "update_wifi_only_switch"
                        )

                        HyperOsSubSectionLabel(text = stringResource(R.string.settings_section_testing))

                        ConcurrentTestingCard(
                            currentCount = uiState.concurrentTestsCount,
                            onSelectCount = onSelectConcurrentTestsCount
                        )

                        SwitchOptionCard(
                            title = stringResource(R.string.settings_testing_dead_connected_title),
                            description = stringResource(R.string.settings_testing_dead_connected_desc),
                            checked = uiState.removeDeadConnectedConfig,
                            onCheckedChange = onToggleRemoveDeadConnected,
                            modifier = Modifier.testTag("remove_dead_connected_card"),
                            switchTag = "remove_dead_connected_switch"
                        )

                        SwitchOptionCard(
                            title = stringResource(R.string.settings_ru_restriction_title),
                            description = stringResource(R.string.settings_ru_restriction_desc),
                            checked = uiState.ruRestrictionState.enabled,
                            onCheckedChange = onToggleRuRestrictionMonitor,
                            modifier = Modifier.testTag("ru_restriction_card"),
                            switchTag = "ru_restriction_switch"
                        )

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = colors.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ping_url_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_section_ping_url),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textEmphasis
                                )
                                Text(
                                    text = stringResource(R.string.settings_ping_url_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )

                                OutlinedTextField(
                                    value = pingUrlDraft,
                                    onValueChange = { value ->
                                        pingUrlDraft = value
                                        showPingUrlError = false
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.settings_ping_url_placeholder),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    isError = showPingUrlError,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = { applyPingUrlDraft() }
                                    ),
                                    trailingIcon = {
                                        if (pingUrlDraft.isNotEmpty()) {
                                            IconButton(
                                                onClick = {
                                                    pingUrlDraft = ""
                                                    showPingUrlError = false
                                                },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("ping_url_clear_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = stringResource(R.string.cd_clear_search),
                                                    tint = colors.textSecondary
                                                )
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = colors.greenPrimary,
                                        unfocusedBorderColor = Color.Transparent,
                                        errorBorderColor = colors.red,
                                        focusedContainerColor = colors.surfaceElevated,
                                        unfocusedContainerColor = colors.surfaceElevated,
                                        focusedTextColor = colors.textPrimary,
                                        unfocusedTextColor = colors.textPrimary,
                                        focusedLabelColor = colors.greenPrimary,
                                        unfocusedLabelColor = colors.textSecondary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ping_url_input")
                                )

                                if (showPingUrlError) {
                                    Text(
                                        text = stringResource(R.string.settings_ping_url_invalid),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.red,
                                        modifier = Modifier.testTag("ping_url_error_text")
                                    )
                                } else {
                                    Text(
                                        text = stringResource(
                                            R.string.settings_ping_url_saved,
                                            uiState.pingCheckUrl.ifBlank { ServerLatencyTester.DEFAULT_TEST_URL }
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.greenText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                    val fontScale = LocalDensity.current.fontScale
                                    val stackButtons = maxWidth < 280.dp || fontScale >= 1.25f

                                    val saveButton: @Composable (Modifier) -> Unit = { btnModifier ->
                                        Button(
                                            onClick = applyPingUrlDraft,
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colors.greenPrimary,
                                                contentColor = colors.onAccent
                                            ),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                            modifier = btnModifier
                                                .heightIn(min = 48.dp)
                                                .testTag("ping_url_save_button")
                                        ) {
                                            Text(
                                                text = stringResource(R.string.action_save),
                                                maxLines = 2,
                                                textAlign = TextAlign.Center,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    val resetButton: @Composable (Modifier) -> Unit = { btnModifier ->
                                        OutlinedButton(
                                            onClick = {
                                                val defaultUrl = ServerLatencyTester.DEFAULT_TEST_URL
                                                pingUrlDraft = defaultUrl
                                                showPingUrlError = false
                                                onPingCheckUrlChange(defaultUrl)
                                                keyboardController?.hide()
                                            },
                                            enabled = uiState.pingCheckUrl != ServerLatencyTester.DEFAULT_TEST_URL ||
                                                pingUrlDraft != ServerLatencyTester.DEFAULT_TEST_URL,
                                            shape = CircleShape,
                                            border = BorderStroke(1.dp, colors.border),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = colors.surfaceElevated,
                                                contentColor = colors.textPrimary,
                                                disabledContentColor = colors.textSecondary
                                            ),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                            modifier = btnModifier
                                                .heightIn(min = 48.dp)
                                                .testTag("ping_url_reset_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.action_reset_default),
                                                maxLines = 2,
                                                textAlign = TextAlign.Center,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (stackButtons) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            saveButton(Modifier.fillMaxWidth())
                                            resetButton(Modifier.fillMaxWidth())
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            saveButton(Modifier.weight(1f))
                                            resetButton(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }

            item(key = "security_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionHeaderRow(
                        icon = Icons.Default.Shield,
                        title = stringResource(R.string.settings_section_security),
                        subtitle = securitySubtitle,
                        expanded = isSecurityExpanded,
                        onToggle = { isSecurityExpanded = !isSecurityExpanded },
                        iconTint = colors.red,
                        modifier = Modifier.testTag("settings_section_security_header")
                    )

                    AnimatedVisibility(
                        visible = isSecurityExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                        HyperOsSubSectionLabel(text = stringResource(R.string.settings_section_kill_switch))

                        SwitchOptionCard(
                            title = stringResource(R.string.settings_kill_switch_toggle_title),
                            description = stringResource(R.string.settings_kill_switch_toggle_desc),
                            checked = uiState.killSwitchEnabled,
                            onCheckedChange = onToggleKillSwitch,
                            modifier = Modifier.testTag("kill_switch_card"),
                            switchTag = "kill_switch_switch"
                        )

                        if (!uiState.killSwitchConflictMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.redSubtle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("kill_switch_conflict_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = colors.red,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = uiState.killSwitchConflictMessage,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.red,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        HyperOsSubSectionLabel(text = stringResource(R.string.settings_section_fake_gps))

                        SwitchOptionCard(
                            title = stringResource(R.string.settings_fake_gps_title),
                            description = stringResource(R.string.settings_fake_gps_desc),
                            checked = uiState.fakeGpsEnabled,
                            onCheckedChange = onToggleFakeGps,
                            modifier = Modifier.testTag("fake_gps_card"),
                            switchTag = "fake_gps_switch"
                        )

                        if (uiState.fakeGpsEnabled) {
                            val gpsStatus = uiState.fakeGpsStatus
                            val needsMockApp = !uiState.isMockLocationGranted ||
                                gpsStatus is com.example.vpn.FakeGpsStatus.PermissionRequired
                            if (needsMockApp) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colors.yellowSubtle,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("fake_gps_permission_banner")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.WarningAmber,
                                                contentDescription = null,
                                                tint = colors.yellow,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.settings_fake_gps_setup_hint),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.textPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = onOpenDeveloperOptions,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("fake_gps_open_dev_options_button")
                                        ) {
                                            Text(stringResource(R.string.settings_fake_gps_open_dev_options))
                                        }
                                    }
                                }
                            } else if (gpsStatus is com.example.vpn.FakeGpsStatus.Active) {
                                val pt = gpsStatus.point
                                val locationLabel = listOf(pt.countryCode, pt.city)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • ")
                                val coords = "${"%.4f".format(java.util.Locale.US, pt.latitude)}, ${"%.4f".format(java.util.Locale.US, pt.longitude)}"
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colors.greenSubtle.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("fake_gps_active_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MyLocation,
                                            contentDescription = null,
                                            tint = colors.greenPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = stringResource(
                                                if (pt.isExactExitIp) R.string.settings_fake_gps_active_exact
                                                else R.string.settings_fake_gps_active_country,
                                                locationLabel,
                                                coords
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            } else if (gpsStatus is com.example.vpn.FakeGpsStatus.Error) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colors.redSubtle,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("fake_gps_error_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.WarningAmber,
                                            contentDescription = null,
                                            tint = colors.red,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_fake_gps_error, gpsStatus.message),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.red,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colors.surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("fake_gps_waiting_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MyLocation,
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_fake_gps_waiting_vpn),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        HyperOsSubSectionLabel(text = stringResource(R.string.settings_section_pin))

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (uiState.isPinEnabled) colors.greenSubtle.copy(alpha = 0.65f) else colors.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pin_status_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        if (uiState.isPinEnabled) R.string.settings_pin_status_enabled
                                        else R.string.settings_pin_status_disabled
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (uiState.isPinEnabled) colors.textEmphasis else colors.textSecondary
                                )
                                if (!uiState.isPinEnabled) {
                                    Button(
                                        onClick = { showSetPinDialog = true },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.greenPrimary,
                                            contentColor = colors.onAccent
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("pin_set_button")
                                    ) {
                                        Text(text = stringResource(R.string.action_set_pin))
                                    }
                                } else {
                                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                        val fontScale = LocalDensity.current.fontScale
                                        val stackPinButtons = maxWidth < 280.dp || fontScale >= 1.25f

                                        val changeBtn: @Composable (Modifier) -> Unit = { btnModifier ->
                                            OutlinedButton(
                                                onClick = { showChangePinDialog = true },
                                                shape = CircleShape,
                                                border = BorderStroke(1.dp, colors.border),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    containerColor = colors.surface,
                                                    contentColor = colors.textEmphasis
                                                ),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                                modifier = btnModifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("pin_change_button")
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.action_change_pin),
                                                    maxLines = 2,
                                                    textAlign = TextAlign.Center,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        val removeBtn: @Composable (Modifier) -> Unit = { btnModifier ->
                                            OutlinedButton(
                                                onClick = { showRemovePinDialog = true },
                                                shape = CircleShape,
                                                border = BorderStroke(1.dp, colors.red.copy(alpha = 0.55f)),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    containerColor = colors.surface,
                                                    contentColor = colors.red
                                                ),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                                modifier = btnModifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("pin_remove_button")
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.action_remove_pin),
                                                    maxLines = 2,
                                                    textAlign = TextAlign.Center,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        if (stackPinButtons) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                changeBtn(Modifier.fillMaxWidth())
                                                removeBtn(Modifier.fillMaxWidth())
                                            }
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                changeBtn(Modifier.weight(1f))
                                                removeBtn(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                    HorizontalDivider(color = colors.border.copy(alpha = 0.55f))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("pin_biometric_row"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Fingerprint,
                                            contentDescription = null,
                                            tint = if (uiState.isBiometricAvailable) colors.blueAccent else colors.textSecondary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.settings_biometric_title),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = if (uiState.isBiometricAvailable) colors.textEmphasis else colors.textSecondary
                                            )
                                            Text(
                                                text = stringResource(
                                                    if (uiState.isBiometricAvailable) R.string.settings_biometric_desc
                                                    else R.string.settings_biometric_unavailable
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.textSecondary
                                            )
                                        }
                                        Switch(
                                            checked = uiState.isBiometricEnabled && uiState.isBiometricAvailable,
                                            onCheckedChange = onToggleBiometricUnlock,
                                            enabled = uiState.isBiometricAvailable,
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = colors.onAccent,
                                                checkedTrackColor = colors.blueAccent,
                                                uncheckedThumbColor = colors.textSecondary,
                                                uncheckedTrackColor = colors.surfaceElevated,
                                                uncheckedBorderColor = colors.border
                                            ),
                                            modifier = Modifier.testTag("pin_biometric_switch")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }

            item(key = "geo_section") {
                val activeRulesCount = uiState.geoPrefs.routingRules.enabledCount
                val storageText = TrafficFormatter.formatByteCount(
                    uiState.geoPrefs.totalInstalledBytes,
                    uiState.appLanguage
                )
                val geoSubtitle = buildString {
                    if (activeRulesCount > 0) {
                        append(stringResource(R.string.settings_geo_subtitle_rules_active, activeRulesCount))
                    } else {
                        append(stringResource(R.string.settings_geo_subtitle_off))
                    }
                    append(" • ")
                    append(storageText)
                    if (uiState.geoPrefs.hasUpdateAvailable) {
                        append(" • ")
                        append(stringResource(R.string.settings_geo_subtitle_update_ready))
                    }
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionHeaderRow(
                        icon = Icons.Default.Public,
                        title = stringResource(R.string.settings_section_geo_files),
                        subtitle = geoSubtitle,
                        expanded = isGeoExpanded,
                        onToggle = { isGeoExpanded = !isGeoExpanded },
                        iconTint = if (uiState.geoPrefs.hasUpdateAvailable) colors.blueAccent else colors.greenPrimary,
                        modifier = Modifier.testTag("settings_section_geo_header")
                    )

                    AnimatedVisibility(
                        visible = isGeoExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Box(modifier = Modifier.padding(top = 10.dp)) {
                            GeoFilesSettingsCard(
                                uiState = uiState,
                                onToggleGeoRule = onToggleGeoRule,
                                onUpdateGeoFiles = onUpdateGeoFiles
                            )
                        }
                    }
                }
            }

            item(key = "logs_section") {
                val logsSubtitle = if (appLogs.isEmpty()) {
                    stringResource(R.string.settings_logs_subtitle_empty)
                } else {
                    stringResource(R.string.settings_logs_subtitle_count, appLogs.size)
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionHeaderRow(
                        icon = Icons.Default.Article,
                        title = stringResource(R.string.settings_section_logs),
                        subtitle = logsSubtitle,
                        expanded = isLogsExpanded,
                        onToggle = { isLogsExpanded = !isLogsExpanded },
                        iconTint = colors.greenPrimary,
                        modifier = Modifier.testTag("settings_section_logs_header")
                    )

                    AnimatedVisibility(
                        visible = isLogsExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Box(modifier = Modifier.padding(top = 10.dp)) {
                            LogsSettingsCard()
                        }
                    }
                }
            }

            item(key = "about_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionHeaderRow(
                        icon = Icons.Default.Info,
                        title = stringResource(R.string.settings_section_about),
                        subtitle = stringResource(R.string.settings_about_app_name),
                        expanded = isAboutExpanded,
                        onToggle = { isAboutExpanded = !isAboutExpanded },
                        iconTint = colors.blueAccent,
                        modifier = Modifier.testTag("settings_section_about_header")
                    )

                    AnimatedVisibility(
                        visible = isAboutExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .testTag("about_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_about_app_name),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textEmphasis
                                )
                                Text(
                                    text = stringResource(R.string.settings_about_app_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                                HorizontalDivider(thickness = 1.dp, color = colors.border)
                                AboutInfoRow(
                                    label = stringResource(R.string.settings_about_version_label),
                                    value = BuildConfig.VERSION_NAME,
                                    tag = "about_app_version_value"
                                )
                                AboutInfoRow(
                                    label = stringResource(R.string.settings_about_xray_version_label),
                                    value = xrayVersion ?: stringResource(R.string.settings_about_xray_version_unknown),
                                    tag = "about_xray_version_value"
                                )
                                AboutInfoRow(
                                    label = stringResource(R.string.settings_about_singbox_version_label),
                                    value = singBoxVersion ?: stringResource(R.string.settings_about_xray_version_unknown),
                                    tag = "about_singbox_version_value"
                                )
                                OutlinedButton(
                                    onClick = onCheckAppUpdate,
                                    enabled = !uiState.isCheckingAppUpdate,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, colors.border),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("about_check_update_button")
                                ) {
                                    if (uiState.isCheckingAppUpdate) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = colors.blueAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.app_update_checking),
                                            color = colors.textSecondary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = null,
                                            tint = colors.blueAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.app_update_action_check),
                                            color = colors.textEmphasis
                                        )
                                    }
                                }
                                uiState.manualUpdateStatusMessage?.takeIf { it.isNotBlank() }?.let { statusText ->
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                        modifier = Modifier.testTag("about_check_update_status")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "settings_bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
        }
    }

    if (showSetPinDialog) {
        PinSetupOrChangeDialog(
            isChanging = false,
            onDismiss = { showSetPinDialog = false },
            onSave = { _, newPin -> onSetPin(newPin) }
        )
    }

    if (showChangePinDialog) {
        PinSetupOrChangeDialog(
            isChanging = true,
            onDismiss = { showChangePinDialog = false },
            onSave = { currentPin, newPin -> onChangePin(currentPin, newPin) }
        )
    }

    if (showRemovePinDialog) {
        PinRemoveDialog(
            onDismiss = { showRemovePinDialog = false },
            onConfirmRemove = onRemovePin
        )
    }
}

@Composable
private fun AboutInfoRow(
    label: String,
    value: String,
    tag: String
) {
    val colors = GhTheme.colors
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val stack = maxWidth < 260.dp || fontScale >= 1.25f

        if (stack) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textEmphasis,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(tag)
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textEmphasis,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .testTag(tag)
                )
            }
        }
    }
}
