package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.AutoUpdateFrequency
import com.example.model.VpnAppRoutingMode
import com.example.model.VpnConnectionState
import com.example.ui.theme.GhTheme
import com.example.xray.ServerLatencyTester

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
    onLoadInstalledApps: () -> Unit,
    onSelectRoutingMode: (VpnAppRoutingMode) -> Unit,
    onToggleAppPackage: (String) -> Unit,
    onSelectAllApps: () -> Unit,
    onClearSelectedApps: () -> Unit,
    onAppSearchQueryChange: (String) -> Unit,
    onReconnectVpn: () -> Unit,
    onSelectUpdateFrequency: (AutoUpdateFrequency) -> Unit = {},
    onToggleUpdateWifiOnly: (Boolean) -> Unit = {},
    onToggleAutoTestAfterUpdate: (Boolean) -> Unit = {},
    onSelectConcurrentTestsCount: (Int) -> Unit = {},
    onToggleRemoveDeadConnected: (Boolean) -> Unit = {},
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    onSelectCustomColor: (Int) -> Unit = {},
    onResetToSystemColor: () -> Unit = {},
    onSelectAppLanguage: (AppLanguage) -> Unit = {},
    onToggleAutoSwitchOnFailure: (Boolean) -> Unit = {},
    onToggleExcludedCountry: (String) -> Unit = {},
    onClearExcludedCountries: () -> Unit = {},
    onToggleKillSwitch: (Boolean) -> Unit = {},
    onSetPin: (String) -> Boolean = { true },
    onChangePin: (String, String) -> Boolean = { _, _ -> true },
    onRemovePin: (String) -> Boolean = { true },
    onPingCheckUrlChange: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var isThemeExpanded by rememberSaveable { mutableStateOf(false) }
    var isLanguageExpanded by rememberSaveable { mutableStateOf(false) }
    var isPinExpanded by rememberSaveable { mutableStateOf(false) }
    var isKillSwitchExpanded by rememberSaveable { mutableStateOf(false) }
    var isAutoSwitchExpanded by rememberSaveable { mutableStateOf(false) }
    var isUpdateExpanded by rememberSaveable { mutableStateOf(false) }
    var isTestingExpanded by rememberSaveable { mutableStateOf(false) }
    var isRoutingExpanded by rememberSaveable { mutableStateOf(false) }
    var isAppsListExpanded by rememberSaveable { mutableStateOf(false) }
    var isPingUrlExpanded by rememberSaveable { mutableStateOf(false) }

    var showSetPinDialog by rememberSaveable { mutableStateOf(false) }
    var showChangePinDialog by rememberSaveable { mutableStateOf(false) }
    var showRemovePinDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.routingMode) {
        if (uiState.routingMode == VpnAppRoutingMode.SELECTED_APPS) {
            onLoadInstalledApps()
        }
    }

    val updateFreqTitle = when (uiState.updateFrequency) {
        AutoUpdateFrequency.MANUAL -> stringResource(R.string.settings_update_freq_manual_title)
        AutoUpdateFrequency.ON_APP_START -> stringResource(R.string.settings_update_freq_on_start_title)
        AutoUpdateFrequency.EVERY_6_HOURS -> stringResource(R.string.settings_update_freq_6h_title)
        AutoUpdateFrequency.EVERY_12_HOURS -> stringResource(R.string.settings_update_freq_12h_title)
        AutoUpdateFrequency.EVERY_24_HOURS -> stringResource(R.string.settings_update_freq_24h_title)
    }
    val wifiTag = stringResource(R.string.settings_update_subtitle_wifi)
    val autoTestTag = stringResource(R.string.settings_update_subtitle_autotest)
    val updateSubtitle = buildList {
        add(updateFreqTitle)
        if (uiState.updateFrequency != AutoUpdateFrequency.MANUAL && uiState.updateWifiOnly) {
            add(wifiTag)
        }
        if (uiState.autoTestAfterUpdate) {
            add(autoTestTag)
        }
    }.joinToString(" • ")

    val routingSubtitle = if (uiState.routingMode == VpnAppRoutingMode.ALL_APPS) {
        stringResource(R.string.settings_routing_all_title)
    } else {
        "${stringResource(R.string.settings_routing_selected_title)} (${uiState.allowedPackages.size})"
    }

    val themeModeName = when (uiState.themeMode) {
        AppThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system_title)
        AppThemeMode.LIGHT -> stringResource(R.string.settings_theme_light_title)
        AppThemeMode.DARK -> stringResource(R.string.settings_theme_dark_title)
    }
    val themeColorStatus = if (uiState.customMaterialYouColorInt != null) {
        stringResource(R.string.theme_status_custom)
    } else {
        stringResource(R.string.theme_status_system)
    }
    val themeSubtitle = "$themeModeName • $themeColorStatus"

    val languageSubtitle = when (uiState.appLanguage) {
        AppLanguage.RUSSIAN -> stringResource(R.string.settings_lang_russian_title)
        AppLanguage.ENGLISH -> stringResource(R.string.settings_lang_english_title)
    }

    val pinSubtitle = stringResource(
        if (uiState.isPinEnabled) R.string.settings_pin_set_short
        else R.string.settings_pin_unset_short
    )

    val killSwitchSubtitle = stringResource(
        if (uiState.killSwitchEnabled) R.string.settings_kill_switch_on_short
        else R.string.settings_kill_switch_off_short
    )

    val autoSwitchStatus = if (uiState.autoSwitchOnFailure) {
        stringResource(R.string.settings_autoswitch_on_short)
    } else {
        stringResource(R.string.settings_autoswitch_off_short)
    }
    val autoSwitchSubtitle = if (uiState.excludedCountryCodes.isNotEmpty()) {
        "$autoSwitchStatus • ${
            stringResource(R.string.settings_autoswitch_excluded_short, uiState.excludedCountryCodes.size)
        }"
    } else {
        autoSwitchStatus
    }

    val concurrencySubtitle = stringResource(
        R.string.settings_testing_concurrency_subtitle,
        uiState.concurrentTestsCount
    )
    val deadCheckSubtitle = stringResource(
        if (uiState.removeDeadConnectedConfig) {
            R.string.settings_testing_dead_connected_on_short
        } else {
            R.string.settings_testing_dead_connected_off_short
        }
    )
    val testingSubtitle = "$concurrencySubtitle • $deadCheckSubtitle"

    val pingUrlSubtitle = uiState.pingCheckUrl.ifBlank { ServerLatencyTester.DEFAULT_TEST_URL }

    val colors = GhTheme.colors

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = colors.background,
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = colors.textEmphasis
                            )
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textEmphasis
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface)
                )
                HorizontalDivider(thickness = 1.dp, color = colors.border)
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("settings_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "theme_header") {
                SectionHeaderRow(
                    icon = Icons.Default.Palette,
                    title = stringResource(R.string.settings_section_theme),
                    subtitle = themeSubtitle,
                    expanded = isThemeExpanded,
                    onToggle = { isThemeExpanded = !isThemeExpanded },
                    modifier = Modifier.testTag("settings_section_theme_header")
                )
            }

            item(key = "theme_cards") {
                AnimatedVisibility(
                    visible = isThemeExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                    }
                }
            }

            item(key = "theme_color_wheel") {
                AnimatedVisibility(
                    visible = isThemeExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    MaterialYouColorWheelCard(
                        customColorInt = uiState.customMaterialYouColorInt,
                        onSelectColor = onSelectCustomColor,
                        onResetToSystem = onResetToSystemColor
                    )
                }
            }

            item(key = "language_header") {
                SectionHeaderRow(
                    icon = Icons.Default.Language,
                    title = stringResource(R.string.settings_section_language),
                    subtitle = languageSubtitle,
                    expanded = isLanguageExpanded,
                    onToggle = { isLanguageExpanded = !isLanguageExpanded },
                    modifier = Modifier.testTag("settings_section_language_header")
                )
            }

            item(key = "language_cards") {
                AnimatedVisibility(
                    visible = isLanguageExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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

            item(key = "autoswitch_header") {
                SectionHeaderRow(
                    icon = Icons.Default.SwapHoriz,
                    title = stringResource(R.string.settings_section_autoswitch),
                    subtitle = autoSwitchSubtitle,
                    expanded = isAutoSwitchExpanded,
                    onToggle = { isAutoSwitchExpanded = !isAutoSwitchExpanded },
                    modifier = Modifier.testTag("settings_section_autoswitch_header")
                )
            }

            item(key = "autoswitch_controls") {
                AnimatedVisibility(
                    visible = isAutoSwitchExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SwitchOptionCard(
                            title = stringResource(R.string.settings_autoswitch_toggle_title),
                            description = stringResource(R.string.settings_autoswitch_toggle_desc),
                            checked = uiState.autoSwitchOnFailure,
                            onCheckedChange = onToggleAutoSwitchOnFailure,
                            modifier = Modifier.testTag("auto_switch_card"),
                            switchTag = "auto_switch_switch"
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.settings_excluded_countries_label),
                                style = MaterialTheme.typography.labelLarge,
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
                                        colors.blueAccent
                                    } else {
                                        colors.textSecondary
                                    }
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.settings_excluded_countries_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        if (uiState.availableExclusionCountries.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("excluded_countries_empty_state")
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_excluded_countries_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isAutoSwitchExpanded && uiState.availableExclusionCountries.isNotEmpty()) {
                items(
                    items = uiState.availableExclusionCountries,
                    key = { "excluded_country_${it.first}" }
                ) { (code, label) ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border),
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

            item(key = "kill_switch_header") {
                SectionHeaderRow(
                    icon = Icons.Default.Shield,
                    title = stringResource(R.string.settings_section_kill_switch),
                    subtitle = killSwitchSubtitle,
                    expanded = isKillSwitchExpanded,
                    onToggle = { isKillSwitchExpanded = !isKillSwitchExpanded },
                    modifier = Modifier.testTag("settings_section_kill_switch_header")
                )
            }

            item(key = "kill_switch_controls") {
                AnimatedVisibility(
                    visible = isKillSwitchExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                                shape = RoundedCornerShape(10.dp),
                                color = colors.redSubtle,
                                border = BorderStroke(1.dp, colors.red.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("kill_switch_conflict_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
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
                                        color = colors.red
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "pin_header") {
                SectionHeaderRow(
                    icon = Icons.Default.Lock,
                    title = stringResource(R.string.settings_section_pin),
                    subtitle = pinSubtitle,
                    expanded = isPinExpanded,
                    onToggle = { isPinExpanded = !isPinExpanded },
                    modifier = Modifier.testTag("settings_section_pin_header")
                )
            }

            item(key = "pin_controls") {
                AnimatedVisibility(
                    visible = isPinExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (uiState.isPinEnabled) colors.greenSubtle else colors.surface,
                        border = BorderStroke(
                            1.dp,
                            if (uiState.isPinEnabled) colors.greenPrimary else colors.border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                            .testTag("pin_status_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                    shape = RoundedCornerShape(8.dp),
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { showChangePinDialog = true },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, colors.border),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = colors.surface,
                                            contentColor = colors.textEmphasis
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("pin_change_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_change_pin),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { showRemovePinDialog = true },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, colors.red.copy(alpha = 0.6f)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = colors.surface,
                                            contentColor = colors.red
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("pin_remove_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_remove_pin),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "update_header") {
                SectionHeaderRow(
                    icon = Icons.Default.Sync,
                    title = stringResource(R.string.settings_section_update),
                    subtitle = updateSubtitle,
                    expanded = isUpdateExpanded,
                    onToggle = { isUpdateExpanded = !isUpdateExpanded },
                    modifier = Modifier.testTag("settings_section_update_header")
                )
            }

            item(key = "update_when_cards") {
                AnimatedVisibility(
                    visible = isUpdateExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_update_when_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                        RadioOptionCard(
                            title = stringResource(R.string.settings_update_freq_manual_title),
                            description = stringResource(R.string.settings_update_freq_manual_desc),
                            selected = uiState.updateFrequency == AutoUpdateFrequency.MANUAL,
                            onClick = { onSelectUpdateFrequency(AutoUpdateFrequency.MANUAL) },
                            modifier = Modifier.testTag("update_freq_manual")
                        )
                        RadioOptionCard(
                            title = stringResource(R.string.settings_update_freq_on_start_title),
                            description = stringResource(R.string.settings_update_freq_on_start_desc),
                            selected = uiState.updateFrequency == AutoUpdateFrequency.ON_APP_START,
                            onClick = { onSelectUpdateFrequency(AutoUpdateFrequency.ON_APP_START) },
                            modifier = Modifier.testTag("update_freq_on_start")
                        )
                        RadioOptionCard(
                            title = stringResource(R.string.settings_update_freq_6h_title),
                            description = stringResource(R.string.settings_update_freq_6h_desc),
                            selected = uiState.updateFrequency == AutoUpdateFrequency.EVERY_6_HOURS,
                            onClick = { onSelectUpdateFrequency(AutoUpdateFrequency.EVERY_6_HOURS) },
                            modifier = Modifier.testTag("update_freq_6h")
                        )
                        RadioOptionCard(
                            title = stringResource(R.string.settings_update_freq_12h_title),
                            description = stringResource(R.string.settings_update_freq_12h_desc),
                            selected = uiState.updateFrequency == AutoUpdateFrequency.EVERY_12_HOURS,
                            onClick = { onSelectUpdateFrequency(AutoUpdateFrequency.EVERY_12_HOURS) },
                            modifier = Modifier.testTag("update_freq_12h")
                        )
                        RadioOptionCard(
                            title = stringResource(R.string.settings_update_freq_24h_title),
                            description = stringResource(R.string.settings_update_freq_24h_desc),
                            selected = uiState.updateFrequency == AutoUpdateFrequency.EVERY_24_HOURS,
                            onClick = { onSelectUpdateFrequency(AutoUpdateFrequency.EVERY_24_HOURS) },
                            modifier = Modifier.testTag("update_freq_24h")
                        )

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.settings_update_how_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                        SwitchOptionCard(
                            title = stringResource(R.string.settings_update_wifi_only_title),
                            description = stringResource(R.string.settings_update_wifi_only_desc),
                            checked = uiState.updateWifiOnly,
                            onCheckedChange = onToggleUpdateWifiOnly,
                            modifier = Modifier.testTag("update_wifi_only_card"),
                            switchTag = "update_wifi_only_switch"
                        )
                        SwitchOptionCard(
                            title = stringResource(R.string.settings_update_auto_test_title),
                            description = stringResource(R.string.settings_update_auto_test_desc),
                            checked = uiState.autoTestAfterUpdate,
                            onCheckedChange = onToggleAutoTestAfterUpdate,
                            modifier = Modifier.testTag("update_auto_test_card"),
                            switchTag = "update_auto_test_switch"
                        )
                    }
                }
            }

            item(key = "testing_header") {
                SectionHeaderRow(
                    icon = Icons.Default.Speed,
                    title = stringResource(R.string.settings_section_testing),
                    subtitle = testingSubtitle,
                    expanded = isTestingExpanded,
                    onToggle = { isTestingExpanded = !isTestingExpanded },
                    modifier = Modifier.testTag("settings_section_testing_header")
                )
            }

            item(key = "testing_card") {
                AnimatedVisibility(
                    visible = isTestingExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                    }
                }
            }

            item(key = "ping_url_header") {
                SectionHeaderRow(
                    icon = Icons.Default.Speed,
                    title = stringResource(R.string.settings_section_ping_url),
                    subtitle = pingUrlSubtitle,
                    expanded = isPingUrlExpanded,
                    onToggle = { isPingUrlExpanded = !isPingUrlExpanded },
                    modifier = Modifier.testTag("settings_section_ping_url_header")
                )
            }

            item(key = "ping_url_input") {
                AnimatedVisibility(
                    visible = isPingUrlExpanded,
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

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                            .testTag("ping_url_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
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
                                shape = RoundedCornerShape(8.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.blueAccent,
                                    unfocusedBorderColor = colors.border,
                                    errorBorderColor = colors.red,
                                    focusedContainerColor = colors.surfaceElevated,
                                    unfocusedContainerColor = colors.surfaceElevated,
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary,
                                    focusedLabelColor = colors.blueAccent,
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
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = applyPingUrlDraft,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.greenPrimary,
                                        contentColor = colors.onAccent
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("ping_url_save_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_save),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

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
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, colors.border),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = colors.surfaceElevated,
                                        contentColor = colors.textPrimary,
                                        disabledContentColor = colors.textSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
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
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "routing_header") {
                SectionHeaderRow(
                    icon = Icons.Default.Tune,
                    title = stringResource(R.string.settings_section_routing),
                    subtitle = routingSubtitle,
                    expanded = isRoutingExpanded,
                    onToggle = { isRoutingExpanded = !isRoutingExpanded },
                    modifier = Modifier.testTag("settings_section_routing_header")
                )
            }

            if (uiState.connectionState is VpnConnectionState.Connected) {
                item(key = "reconnect_hint") {
                    AnimatedVisibility(
                        visible = isRoutingExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.yellowSubtle,
                            border = BorderStroke(1.dp, colors.yellow.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_reconnect_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.yellow,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onReconnectVpn) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = colors.textEmphasis,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.action_reconnect),
                                        color = colors.textEmphasis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "routing_mode_cards") {
                AnimatedVisibility(
                    visible = isRoutingExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

            if (isRoutingExpanded &&
                uiState.routingMode == VpnAppRoutingMode.SELECTED_APPS &&
                uiState.allowedPackages.isEmpty()
            ) {
                item(key = "routing_no_apps_warning") {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.yellowSubtle,
                        border = BorderStroke(1.dp, colors.yellow.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("routing_no_apps_warning")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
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
                                color = colors.yellow
                            )
                        }
                    }
                }
            }

            if (isRoutingExpanded && uiState.routingMode == VpnAppRoutingMode.SELECTED_APPS) {
                item(key = "apps_list_header") {
                    SectionHeaderRow(
                        icon = Icons.Default.Apps,
                        title = stringResource(R.string.settings_section_apps_list),
                        subtitle = stringResource(
                            R.string.settings_apps_selected_count,
                            uiState.allowedPackages.size
                        ),
                        expanded = isAppsListExpanded,
                        onToggle = { isAppsListExpanded = !isAppsListExpanded },
                        modifier = Modifier.testTag("settings_section_apps_header")
                    )
                }

                item(key = "apps_controls") {
                    AnimatedVisibility(
                        visible = isAppsListExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.End
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = onSelectAllApps,
                                        enabled = uiState.installedApps.isNotEmpty(),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, colors.border),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_apps_select_all),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textPrimary
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onClearSelectedApps,
                                        enabled = uiState.allowedPackages.isNotEmpty(),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, colors.border),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_apps_clear_all),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textSecondary
                                        )
                                    }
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
                                shape = RoundedCornerShape(8.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.blueAccent,
                                    unfocusedBorderColor = colors.border,
                                    focusedContainerColor = colors.surface,
                                    unfocusedContainerColor = colors.surface,
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary
                                )
                            )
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
                                shape = RoundedCornerShape(10.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.border),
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

            item(key = "settings_bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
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