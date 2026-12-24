package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LatencyResult
import com.example.model.RuRestrictionState
import com.example.model.RuRestrictionStatus
import com.example.model.ServerConfig
import com.example.model.SpeedTestState
import com.example.model.VpnConnectionState
import com.example.model.VpnProtocol
import com.example.model.VpnTrafficSnapshot
import com.example.ui.theme.GhTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnScreen(
    uiState: MainUiState,
    onRefresh: () -> Unit,
    onSelectServer: (ServerConfig) -> Unit,
    onConnectClick: (ServerConfig?) -> Unit,
    onDisconnectClick: () -> Unit,
    onTestServerClick: (ServerConfig) -> Unit,
    onTestAllClick: () -> Unit,
    onRemoveBrokenClick: () -> Unit = {},
    onOpenSettingsClick: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onProtocolFilterClick: (VpnProtocol?) -> Unit,
    onCountryFilterClick: (String?) -> Unit = {},
    onDismissFetchError: () -> Unit,
    onClearActionMessage: () -> Unit,
    onDeleteServers: (Set<String>) -> Unit = {},
    onUpdateGeoFiles: () -> Unit = {},
    trafficFlow: StateFlow<VpnTrafficSnapshot>? = null,
    speedTestFlow: StateFlow<SpeedTestState>? = null,
    onStartSpeedTest: () -> Unit = {},
    onStopSpeedTest: () -> Unit = {},
    onOpenAppUpdate: () -> Unit = {},
    onCancelRefresh: () -> Unit = {},
    onCheckRuRestrictionsNow: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isServerListExpanded by rememberSaveable { mutableStateOf(true) }
    var showOnlineInfoDialog by rememberSaveable { mutableStateOf(false) }
    var showRuRestrictionDialog by rememberSaveable { mutableStateOf(false) }
    var showSpeedTestDialog by rememberSaveable { mutableStateOf(false) }
    var selectedIdsForDelete by remember { mutableStateOf(emptySet<String>()) }
    val isSelectionMode = selectedIdsForDelete.isNotEmpty()
    val colors = GhTheme.colors
    val coroutineScope = rememberCoroutineScope()
    val narrowListState = rememberLazyListState()

    val filteredServers = remember(
        uiState.servers,
        uiState.excludedCountryCodes,
        uiState.searchQuery,
        uiState.protocolFilter,
        uiState.countryFilter
    ) {
        uiState.filteredServers
    }
    val brokenServerCount = remember(uiState.servers, uiState.excludedCountryCodes, uiState.latencies) {
        uiState.brokenServerCount
    }
    val fastestServerId = remember(filteredServers, uiState.latencies, uiState.isSortedByLatency) {
        if (!uiState.isSortedByLatency) {
            null
        } else {
            filteredServers
                .mapNotNull { srv ->
                    (uiState.latencies[srv.id] as? LatencyResult.Success)?.let { srv.id to it.latencyMs }
                }
                .minByOrNull { it.second }
                ?.first
        }
    }
    val animateRows = filteredServers.size <= 60

    val toggleSelection: (ServerConfig) -> Unit = { server ->
        selectedIdsForDelete = if (server.id in selectedIdsForDelete) {
            selectedIdsForDelete - server.id
        } else {
            selectedIdsForDelete + server.id
        }
    }

    val handleServerTap: (ServerConfig) -> Unit = { server ->
        if (isSelectionMode) {
            toggleSelection(server)
        } else {
            val activeServerId = when (val cs = uiState.connectionState) {
                is VpnConnectionState.Connected -> cs.server.id
                is VpnConnectionState.Connecting -> cs.server.id
                else -> null
            }
            onSelectServer(server)
            if (activeServerId != null && activeServerId != server.id) {
                onConnectClick(server)
            }
        }
    }

    BackHandler(enabled = isSelectionMode) {
        selectedIdsForDelete = emptySet()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = colors.background,
        topBar = {
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.background)
                        .statusBarsPadding()
                        .padding(top = 4.dp)
                ) {
                    SelectionActionBar(
                        selectedCount = selectedIdsForDelete.size,
                        onCancel = { selectedIdsForDelete = emptySet() },
                        onSelectAll = {
                            selectedIdsForDelete = filteredServers.map { it.id }.toSet()
                        },
                        onDeleteSelected = {
                            val toDelete = selectedIdsForDelete
                            selectedIdsForDelete = emptySet()
                            onDeleteServers(toDelete)
                        }
                    )
                }
            } else {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        val count = uiState.onlineUsersCount
                        val showPresenceBadge = count != null || uiState.isPresenceConfigured
                        AnimatedVisibility(
                            visible = showPresenceBadge,
                            enter = fadeIn(animationSpec = tween(220)),
                            exit = fadeOut(animationSpec = tween(180))
                        ) {
                            val cdText = if (count != null) {
                                stringResource(R.string.cd_online_users, count)
                            } else {
                                stringResource(R.string.cd_online_users_loading)
                            }
                            val dotColor = if (count != null) {
                                colors.greenPrimary
                            } else {
                                colors.textSecondary.copy(alpha = 0.6f)
                            }
                            Box(
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable(
                                        role = Role.Button,
                                        onClick = { showOnlineInfoDialog = true }
                                    )
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = cdText
                                    }
                                    .testTag("online_users_badge"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(colors.surface)
                                        .border(1.dp, colors.border, RoundedCornerShape(50))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.People,
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (count != null) {
                                            formatCompactCount(count)
                                        } else {
                                            "—"
                                        },
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = if (count != null) colors.textEmphasis else colors.textSecondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.app_name_display),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textEmphasis,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    },
                    actions = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            AnimatedVisibility(
                                visible = uiState.ruRestrictionState.enabled,
                                enter = fadeIn(animationSpec = tween(220)),
                                exit = fadeOut(animationSpec = tween(180))
                            ) {
                                RuRestrictionChip(
                                    state = uiState.ruRestrictionState,
                                    onClick = { showRuRestrictionDialog = true }
                                )
                            }
                            IconButton(
                                onClick = onOpenSettingsClick,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_button")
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
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = stringResource(R.string.cd_settings),
                                        tint = colors.textEmphasis,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = colors.background
                    )
                )
            }
        },
        bottomBar = {
            BottomConnectBar(
                uiState = uiState,
                onConnectClick = { onConnectClick(uiState.selectedServer) },
                onDisconnectClick = onDisconnectClick
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 720.dp
            val isCompactHeight = maxHeight < 540.dp
            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TopHeaderActionsBlock(
                            uiState = uiState,
                            onRefresh = onRefresh
                        )
                        GitHubConnectionPanel(
                            uiState = uiState,
                            trafficFlow = trafficFlow,
                            onTestServerClick = onTestServerClick,
                            onTestAllClick = onTestAllClick,
                            onSwitchServerClick = { isServerListExpanded = true },
                            onDisconnectClick = onDisconnectClick,
                            onSpeedTestClick = {
                                showSpeedTestDialog = true
                                onStartSpeedTest()
                            }
                        )
                        uiState.availableAppUpdate?.let { update ->
                            AppUpdateBanner(
                                release = update,
                                onOpenDetails = onOpenAppUpdate
                            )
                        }
                        StatusBanners(
                            uiState = uiState,
                            onRefresh = onRefresh,
                            onDismissFetchError = onDismissFetchError,
                            onClearActionMessage = onClearActionMessage,
                            onUpdateGeoFiles = onUpdateGeoFiles
                        )
                    }
                    if (isCompactHeight) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight()
                                .testTag("server_list"),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (uiState.isLoading || uiState.isResolvingCountries) {
                                item(key = "wide_country_resolving") {
                                    CountryResolutionBanner(
                                        uiState = uiState,
                                        onCancelClick = onCancelRefresh
                                    )
                                }
                            }
                            item(key = "wide_filter_bar") {
                                ServerFilterBar(
                                    uiState = uiState,
                                    filteredCount = filteredServers.size,
                                    onSearchQueryChange = onSearchQueryChange,
                                    onProtocolFilterClick = onProtocolFilterClick,
                                    onCountryFilterClick = onCountryFilterClick,
                                    onTestAllClick = onTestAllClick
                                )
                            }
                            if (uiState.isTestingAll && uiState.testingTotalCount > 0) {
                                item(key = "wide_test_progress") {
                                    TestAllProgressBanner(
                                        completed = uiState.testingProgressCount,
                                        total = uiState.testingTotalCount,
                                        workingCount = uiState.testingWorkingCount,
                                        brokenCount = uiState.testingBrokenCount
                                    )
                                }
                            }
                            item(key = "wide_collapse_header") {
                                ServerListCollapseHeader(
                                    count = filteredServers.size,
                                    expanded = isServerListExpanded,
                                    onToggle = { isServerListExpanded = !isServerListExpanded }
                                )
                            }
                            if (isServerListExpanded) {
                                if (filteredServers.isEmpty()) {
                                    if (!uiState.isLoading && !uiState.isResolvingCountries) {
                                        item(key = "wide_empty_state") {
                                            EmptyServerState(
                                                hasAnyServers = uiState.visibleServers.isNotEmpty(),
                                                onRefresh = onRefresh
                                            )
                                        }
                                    }
                                } else {
                                    if (shouldShowRepoListHeader(uiState, brokenServerCount)) {
                                        item(key = "wide_repo_list_header") {
                                            RepoListHeaderBar(
                                                isSortedByLatency = uiState.isSortedByLatency,
                                                brokenServerCount = brokenServerCount,
                                                isTestingAll = uiState.isTestingAll,
                                                onRemoveBrokenClick = onRemoveBrokenClick
                                            )
                                        }
                                    }
                                    itemsIndexed(
                                        items = filteredServers,
                                        key = { _, item -> item.id },
                                        contentType = { _, _ -> "server_row" }
                                    ) { _, server ->
                                        val isActiveServer = when (val cs = uiState.connectionState) {
                                            is VpnConnectionState.Connected -> cs.server.id == server.id
                                            is VpnConnectionState.Connecting -> cs.server.id == server.id
                                            else -> false
                                        }
                                        RepoServerRow(
                                            server = server,
                                            isSelected = server.id == uiState.selectedServerId,
                                            isActiveTunnel = isActiveServer,
                                            isPinned = server.id == uiState.pinnedServerId,
                                            isFastest = server.id == fastestServerId,
                                            latencyResult = uiState.latencies[server.id] ?: LatencyResult.Idle,
                                            isMultiSelectMode = isSelectionMode,
                                            isCheckedForDeletion = server.id in selectedIdsForDelete,
                                            onSelectClick = { handleServerTap(server) },
                                            onLongClick = {
                                                selectedIdsForDelete = selectedIdsForDelete + server.id
                                            },
                                            onTestClick = { onTestServerClick(server) }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (uiState.isLoading || uiState.isResolvingCountries) {
                                CountryResolutionBanner(
                                    uiState = uiState,
                                    onCancelClick = onCancelRefresh
                                )
                            }
                            ServerFilterBar(
                                uiState = uiState,
                                filteredCount = filteredServers.size,
                                onSearchQueryChange = onSearchQueryChange,
                                onProtocolFilterClick = onProtocolFilterClick,
                                onCountryFilterClick = onCountryFilterClick,
                                onTestAllClick = onTestAllClick
                            )
                            if (uiState.isTestingAll && uiState.testingTotalCount > 0) {
                                TestAllProgressBanner(
                                    completed = uiState.testingProgressCount,
                                    total = uiState.testingTotalCount,
                                    workingCount = uiState.testingWorkingCount,
                                    brokenCount = uiState.testingBrokenCount
                                )
                            }
                            WideServerListContainer(
                                uiState = uiState,
                                filteredServers = filteredServers,
                                fastestServerId = fastestServerId,
                                brokenServerCount = brokenServerCount,
                                animateRows = animateRows,
                                isExpanded = isServerListExpanded,
                                isMultiSelectMode = isSelectionMode,
                                selectedIdsForDelete = selectedIdsForDelete,
                                onToggleExpanded = { isServerListExpanded = !isServerListExpanded },
                                onSelectServer = handleServerTap,
                                onLongClickServer = { srv ->
                                    selectedIdsForDelete = selectedIdsForDelete + srv.id
                                },
                                onTestServerClick = onTestServerClick,
                                onRemoveBrokenClick = onRemoveBrokenClick,
                                onRefresh = onRefresh,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                LazyColumn(
                    state = narrowListState,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxSize()
                        .testTag("server_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "top_actions") {
                        TopHeaderActionsBlock(
                            uiState = uiState,
                            onRefresh = onRefresh
                        )
                    }

                    if (uiState.isLoading) {
                        item(key = "loading_bar") {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = colors.greenActive,
                                trackColor = colors.surfaceElevated
                            )
                        }
                    }

                    item(key = "connection_panel") {
                        GitHubConnectionPanel(
                            uiState = uiState,
                            trafficFlow = trafficFlow,
                            onTestServerClick = onTestServerClick,
                            onTestAllClick = onTestAllClick,
                            onSwitchServerClick = {
                                isServerListExpanded = true
                                coroutineScope.launch {
                                    val targetIndex = narrowListState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.key == "filter_bar" }
                                        ?.index
                                        ?: 3
                                    narrowListState.animateScrollToItem(targetIndex)
                                }
                            },
                            onDisconnectClick = onDisconnectClick,
                            onSpeedTestClick = {
                                showSpeedTestDialog = true
                                onStartSpeedTest()
                            }
                        )
                    }

                    uiState.availableAppUpdate?.let { update ->
                        item(key = "app_update_banner") {
                            AppUpdateBanner(
                                release = update,
                                onOpenDetails = onOpenAppUpdate
                            )
                        }
                    }

                    item(key = "banners") {
                        StatusBanners(
                            uiState = uiState,
                            onRefresh = onRefresh,
                            onDismissFetchError = onDismissFetchError,
                            onClearActionMessage = onClearActionMessage,
                            onUpdateGeoFiles = onUpdateGeoFiles
                        )
                    }

                    if (uiState.isLoading || uiState.isResolvingCountries) {
                        item(key = "country_resolving") {
                            CountryResolutionBanner(
                                uiState = uiState,
                                onCancelClick = onCancelRefresh
                            )
                        }
                    }

                    item(key = "filter_bar") {
                        ServerFilterBar(
                            uiState = uiState,
                            filteredCount = filteredServers.size,
                            onSearchQueryChange = onSearchQueryChange,
                            onProtocolFilterClick = onProtocolFilterClick,
                            onCountryFilterClick = onCountryFilterClick,
                            onTestAllClick = onTestAllClick
                        )
                    }

                    if (uiState.isTestingAll && uiState.testingTotalCount > 0) {
                        item(key = "test_progress_banner") {
                            TestAllProgressBanner(
                                completed = uiState.testingProgressCount,
                                total = uiState.testingTotalCount,
                                workingCount = uiState.testingWorkingCount,
                                brokenCount = uiState.testingBrokenCount
                            )
                        }
                    }

                    item(key = "server_list_collapse") {
                        ServerListCollapseHeader(
                            count = filteredServers.size,
                            expanded = isServerListExpanded,
                            onToggle = { isServerListExpanded = !isServerListExpanded }
                        )
                    }

                    if (isServerListExpanded) {
                        if (filteredServers.isEmpty()) {
                            if (!uiState.isLoading && !uiState.isResolvingCountries) {
                                item(key = "empty_state") {
                                    EmptyServerState(
                                        hasAnyServers = uiState.visibleServers.isNotEmpty(),
                                        onRefresh = onRefresh
                                    )
                                }
                            }
                        } else {
                            if (shouldShowRepoListHeader(uiState, brokenServerCount)) {
                                item(key = "repo_list_header") {
                                    RepoListHeaderBar(
                                        isSortedByLatency = uiState.isSortedByLatency,
                                        brokenServerCount = brokenServerCount,
                                        isTestingAll = uiState.isTestingAll,
                                        onRemoveBrokenClick = onRemoveBrokenClick
                                    )
                                }
                            }

                            itemsIndexed(
                                items = filteredServers,
                                key = { _, item -> item.id },
                                contentType = { _, _ -> "server_row" }
                            ) { _, server ->
                                val isActiveServer = when (val cs = uiState.connectionState) {
                                    is VpnConnectionState.Connected -> cs.server.id == server.id
                                    is VpnConnectionState.Connecting -> cs.server.id == server.id
                                    else -> false
                                }
                                val isPinned = server.id == uiState.pinnedServerId
                                val latencyResult = uiState.latencies[server.id] ?: LatencyResult.Idle
                                val isFastestBadge = server.id == fastestServerId
                                RepoServerRow(
                                    server = server,
                                    isSelected = server.id == uiState.selectedServerId,
                                    isActiveTunnel = isActiveServer,
                                    isPinned = isPinned,
                                    isFastest = isFastestBadge,
                                    latencyResult = latencyResult,
                                    isMultiSelectMode = isSelectionMode,
                                    isCheckedForDeletion = server.id in selectedIdsForDelete,
                                    onSelectClick = { handleServerTap(server) },
                                    onLongClick = {
                                        selectedIdsForDelete = selectedIdsForDelete + server.id
                                    },
                                    onTestClick = { onTestServerClick(server) },
                                    modifier = if (animateRows) {
                                        Modifier.animateItem(
                                            fadeInSpec = tween(180),
                                            fadeOutSpec = tween(180),
                                            placementSpec = spring(stiffness = 380f)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                            }
                        }
                    }

                    item(key = "bottom_spacer") {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
                }
            }
        }
    }

    if (showOnlineInfoDialog) {
        OnlineUsersInfoDialog(
            onlineUsersCount = uiState.onlineUsersCount,
            onDismiss = { showOnlineInfoDialog = false }
        )
    }

    if (showRuRestrictionDialog) {
        RuRestrictionInfoDialog(
            state = uiState.ruRestrictionState,
            onCheckNow = onCheckRuRestrictionsNow,
            onDismiss = { showRuRestrictionDialog = false }
        )
    }

    if (showRuRestrictionDialog) {
        RuRestrictionInfoDialog(
            state = uiState.ruRestrictionState,
            onCheckNow = onCheckRuRestrictionsNow,
            onDismiss = { showRuRestrictionDialog = false }
        )
    }

    val connectedServer = (uiState.connectionState as? VpnConnectionState.Connected)?.server
    LaunchedEffect(connectedServer, showSpeedTestDialog) {
        if (showSpeedTestDialog && connectedServer == null) {
            showSpeedTestDialog = false
            onStopSpeedTest()
        }
    }
    if (showSpeedTestDialog && connectedServer != null) {
        val currentSpeedState = speedTestFlow?.collectAsStateWithLifecycle()?.value ?: SpeedTestState()
        SpeedTestDialog(
            server = connectedServer,
            state = currentSpeedState,
            onStart = onStartSpeedTest,
            onStop = { onStopSpeedTest() },
            onDismiss = {
                showSpeedTestDialog = false
                onStopSpeedTest()
            }
        )
    }
}

@Composable
private fun WideServerListContainer(
    uiState: MainUiState,
    filteredServers: List<ServerConfig>,
    fastestServerId: String?,
    brokenServerCount: Int,
    animateRows: Boolean,
    isExpanded: Boolean,
    isMultiSelectMode: Boolean,
    selectedIdsForDelete: Set<String>,
    onToggleExpanded: () -> Unit,
    onSelectServer: (ServerConfig) -> Unit,
    onLongClickServer: (ServerConfig) -> Unit,
    onTestServerClick: (ServerConfig) -> Unit,
    onRemoveBrokenClick: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ServerListCollapseHeader(
            count = filteredServers.size,
            expanded = isExpanded,
            onToggle = onToggleExpanded
        )

        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            if (filteredServers.isEmpty()) {
                if (!uiState.isLoading && !uiState.isResolvingCountries) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        EmptyServerState(
                            hasAnyServers = uiState.visibleServers.isNotEmpty(),
                            onRefresh = onRefresh
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (shouldShowRepoListHeader(uiState, brokenServerCount)) {
                        RepoListHeaderBar(
                            isSortedByLatency = uiState.isSortedByLatency,
                            brokenServerCount = brokenServerCount,
                            isTestingAll = uiState.isTestingAll,
                            onRemoveBrokenClick = onRemoveBrokenClick
                        )
                    }
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("server_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        itemsIndexed(
                            items = filteredServers,
                            key = { _, item -> item.id },
                            contentType = { _, _ -> "server_row" }
                        ) { _, server ->
                            val isActiveServer = when (val cs = uiState.connectionState) {
                                is VpnConnectionState.Connected -> cs.server.id == server.id
                                is VpnConnectionState.Connecting -> cs.server.id == server.id
                                else -> false
                            }
                            val isPinned = server.id == uiState.pinnedServerId
                            val latencyResult = uiState.latencies[server.id] ?: LatencyResult.Idle
                            val isFastestBadge = server.id == fastestServerId
                            RepoServerRow(
                                server = server,
                                isSelected = server.id == uiState.selectedServerId,
                                isActiveTunnel = isActiveServer,
                                isPinned = isPinned,
                                isFastest = isFastestBadge,
                                latencyResult = latencyResult,
                                isMultiSelectMode = isMultiSelectMode,
                                isCheckedForDeletion = server.id in selectedIdsForDelete,
                                onSelectClick = { onSelectServer(server) },
                                onLongClick = { onLongClickServer(server) },
                                onTestClick = { onTestServerClick(server) },
                                modifier = if (animateRows) {
                                    Modifier.animateItem(
                                        fadeInSpec = tween(180),
                                        fadeOutSpec = tween(180),
                                        placementSpec = spring(stiffness = 380f)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatCompactCount(count: Int): String {
    return when {
        count >= 1_000_000 -> stringResource(
            R.string.count_format_million_decimal,
            count / 1_000_000f
        )
        count >= 10_000 -> stringResource(R.string.count_format_thousand_int, count / 1_000)
        count >= 1_000 -> stringResource(
            R.string.count_format_thousand_decimal,
            count / 1_000f
        )
        else -> count.toString()
    }
}

@Composable
private fun RuRestrictionChip(
    state: RuRestrictionState,
    onClick: () -> Unit
) {
    val colors = GhTheme.colors
    val isRestricted = state.status == RuRestrictionStatus.RESTRICTED ||
        state.status == RuRestrictionStatus.PARTIAL ||
        state.status == RuRestrictionStatus.OFFLINE
    val isOpen = state.status == RuRestrictionStatus.UNRESTRICTED

    val accentColor = when {
        isOpen -> colors.blueAccent
        isRestricted -> colors.red
        else -> colors.textSecondary
    }
    val containerColor = when {
        isOpen -> colors.blueAccent.copy(alpha = 0.14f)
        isRestricted -> colors.redSubtle
        else -> colors.surface
    }
    val borderColor = when {
        isOpen -> colors.blueAccent.copy(alpha = 0.55f)
        isRestricted -> colors.red.copy(alpha = 0.55f)
        else -> colors.border
    }
    val label = when (state.status) {
        RuRestrictionStatus.UNRESTRICTED -> stringResource(R.string.ru_restriction_chip_open)
        RuRestrictionStatus.RESTRICTED, RuRestrictionStatus.PARTIAL -> stringResource(R.string.ru_restriction_chip_restricted)
        RuRestrictionStatus.OFFLINE -> stringResource(R.string.ru_restriction_chip_offline)
        RuRestrictionStatus.CHECKING, RuRestrictionStatus.IDLE -> stringResource(R.string.ru_restriction_chip_checking)
    }
    val cdText = stringResource(R.string.cd_ru_restriction_badge, label)

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = cdText
            }
            .testTag("ru_restriction_badge"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(50))
                .background(containerColor)
                .border(1.dp, borderColor, RoundedCornerShape(50))
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Icon(
                imageVector = Icons.Rounded.Public,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun RuRestrictionChip(
    state: RuRestrictionState,
    onClick: () -> Unit
) {
    val colors = GhTheme.colors
    val isRestricted = state.status == RuRestrictionStatus.RESTRICTED ||
        state.status == RuRestrictionStatus.PARTIAL ||
        state.status == RuRestrictionStatus.OFFLINE
    val isOpen = state.status == RuRestrictionStatus.UNRESTRICTED

    val accentColor = when {
        isOpen -> colors.blueAccent
        isRestricted -> colors.red
        else -> colors.textSecondary
    }
    val containerColor = when {
        isOpen -> colors.blueAccent.copy(alpha = 0.14f)
        isRestricted -> colors.redSubtle
        else -> colors.surface
    }
    val borderColor = when {
        isOpen -> colors.blueAccent.copy(alpha = 0.55f)
        isRestricted -> colors.red.copy(alpha = 0.55f)
        else -> colors.border
    }
    val label = when (state.status) {
        RuRestrictionStatus.UNRESTRICTED -> stringResource(R.string.ru_restriction_chip_open)
        RuRestrictionStatus.RESTRICTED, RuRestrictionStatus.PARTIAL -> stringResource(R.string.ru_restriction_chip_restricted)
        RuRestrictionStatus.OFFLINE -> stringResource(R.string.ru_restriction_chip_offline)
        RuRestrictionStatus.CHECKING, RuRestrictionStatus.IDLE -> stringResource(R.string.ru_restriction_chip_checking)
    }
    val cdText = stringResource(R.string.cd_ru_restriction_badge, label)

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = cdText
            }
            .testTag("ru_restriction_badge"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(50))
                .background(containerColor)
                .border(1.dp, borderColor, RoundedCornerShape(50))
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Icon(
                imageVector = Icons.Rounded.Public,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}