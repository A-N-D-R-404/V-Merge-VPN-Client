package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppLanguage
import com.example.model.GeoPack
import com.example.model.LatencyResult
import com.example.model.ParseError
import com.example.model.ServerConfig
import com.example.model.VpnConnectionState
import com.example.model.VpnProtocol
import com.example.ui.theme.GhTheme

@Composable
internal fun ServerFilterBar(
    uiState: MainUiState,
    filteredCount: Int,
    onSearchQueryChange: (String) -> Unit,
    onProtocolFilterClick: (VpnProtocol?) -> Unit,
    onCountryFilterClick: (String?) -> Unit,
    onTestAllClick: () -> Unit
) {
    val colors = GhTheme.colors
    val visibleServers = remember(uiState.servers, uiState.excludedCountryCodes) { uiState.visibleServers }
    val protocolCounts = remember(uiState.servers, uiState.excludedCountryCodes) { uiState.protocolCounts }
    val countryCounts = remember(
        uiState.servers,
        uiState.excludedCountryCodes,
        uiState.protocolFilter
    ) { uiState.countryCounts }
    val nonZeroProtocols = remember(protocolCounts) {
        VpnProtocol.entries.filter { (protocolCounts[it] ?: 0) > 0 }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val stackControls = maxWidth < 310.dp || fontScale >= 1.25f

            val searchField: @Composable (Modifier) -> Unit = { fieldModifier ->
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = fieldModifier.testTag("server_search_input"),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search),
                                    tint = colors.textSecondary
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.greenPrimary,
                        unfocusedBorderColor = colors.border,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    )
                )
            }

            val testAllButton: @Composable (Modifier) -> Unit = { btnModifier ->
                Button(
                    onClick = onTestAllClick,
                    enabled = filteredCount > 0 || uiState.isTestingAll,
                    shape = CircleShape,
                    border = BorderStroke(
                        1.dp,
                        if (uiState.isTestingAll) colors.red.copy(alpha = 0.55f) else colors.border
                    ),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uiState.isTestingAll) colors.redSubtle else colors.surface,
                        contentColor = if (uiState.isTestingAll) colors.red else colors.textEmphasis,
                        disabledContainerColor = colors.surface.copy(alpha = 0.6f),
                        disabledContentColor = colors.textSecondary
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = btnModifier
                        .heightIn(min = 52.dp)
                        .testTag("test_all_button")
                ) {
                    if (uiState.isTestingAll) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_stop_test),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = colors.greenText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_test_all),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (stackControls) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    searchField(Modifier.fillMaxWidth())
                    testAllButton(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    searchField(Modifier.weight(1f))
                    testAllButton(Modifier)
                }
            }
        }

        if (visibleServers.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("protocol_filter_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = uiState.protocolFilter == null,
                    onClick = { onProtocolFilterClick(null) },
                    modifier = Modifier.testTag("protocol_chip_all"),
                    label = {
                        Text(
                            text = "${stringResource(R.string.filter_all)} (${visibleServers.size})",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.greenSubtle,
                        selectedLabelColor = colors.greenText,
                        containerColor = colors.surface,
                        labelColor = colors.textSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = uiState.protocolFilter == null,
                        borderColor = colors.border,
                        selectedBorderColor = colors.greenPrimary.copy(alpha = 0.6f)
                    )
                )
                nonZeroProtocols.forEach { protocol ->
                    val count = protocolCounts[protocol] ?: 0
                    val selected = uiState.protocolFilter == protocol
                    val protoColor = protocolAccentColor(protocol)
                    FilterChip(
                        selected = selected,
                        onClick = { onProtocolFilterClick(protocol) },
                        modifier = Modifier.testTag("protocol_chip_${protocol.name}"),
                        label = {
                            Text(
                                text = "${protocol.displayName} ($count)",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            )
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = protoColor.copy(alpha = 0.22f),
                            selectedLabelColor = protoColor,
                            containerColor = colors.surface,
                            labelColor = protoColor.copy(alpha = 0.90f)
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = colors.border,
                            selectedBorderColor = protoColor.copy(alpha = 0.65f)
                        )
                    )
                }
            }
        }

        if (countryCounts.isNotEmpty()) {
            val scopedTotal = countryCounts.values.sum()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("country_filter_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = uiState.countryFilter == null,
                    onClick = { onCountryFilterClick(null) },
                    modifier = Modifier.testTag("country_chip_all"),
                    label = {
                        Text(
                            text = "${stringResource(R.string.filter_all_countries)} ($scopedTotal)",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.blueAccent.copy(alpha = 0.18f),
                        selectedLabelColor = colors.blueAccent,
                        containerColor = colors.surface,
                        labelColor = colors.textSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = uiState.countryFilter == null,
                        borderColor = colors.border,
                        selectedBorderColor = colors.blueAccent.copy(alpha = 0.6f)
                    )
                )
                countryCounts.forEach { (countryName, count) ->
                    if (count > 0) {
                        val selected = uiState.countryFilter == countryName
                        FilterChip(
                            selected = selected,
                            onClick = { onCountryFilterClick(countryName) },
                            modifier = Modifier.testTag("country_chip_$countryName"),
                            label = {
                                Text(
                                    text = "$countryName ($count)",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                )
                            },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.blueAccent.copy(alpha = 0.18f),
                                selectedLabelColor = colors.blueAccent,
                                containerColor = colors.surface,
                                labelColor = colors.textPrimary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = colors.border,
                                selectedBorderColor = colors.blueAccent.copy(alpha = 0.6f)
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TestAllProgressBanner(
    completed: Int,
    total: Int
) {
    val colors = GhTheme.colors
    val progress = if (total > 0) (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.label_testing_progress, completed, total),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.greenText,
                    maxLines = 1,
                    softWrap = false
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = colors.greenActive,
                trackColor = colors.surfaceElevated
            )
        }
    }
}

internal fun shouldShowRepoListHeader(uiState: MainUiState, brokenServerCount: Int): Boolean {
    return uiState.isSortedByLatency || (brokenServerCount > 0 && !uiState.isTestingAll)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepoListHeaderBar(
    isSortedByLatency: Boolean,
    brokenServerCount: Int,
    isTestingAll: Boolean,
    onRemoveBrokenClick: () -> Unit
) {
    val colors = GhTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border)
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isSortedByLatency) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = null,
                        tint = colors.greenText,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.label_sorted_by_ping),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.greenText,
                        maxLines = 2
                    )
                }
            }

            if (brokenServerCount > 0 && !isTestingAll) {
                Surface(
                    shape = CircleShape,
                    color = colors.redSubtle,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(onClick = onRemoveBrokenClick)
                        .testTag("remove_broken_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            tint = colors.red,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(R.string.action_remove_broken, brokenServerCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.red,
                            maxLines = 2
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CountryResolutionBanner(
    uiState: MainUiState,
    onCancelClick: () -> Unit = {}
) {
    val colors = GhTheme.colors
    val isResolving = uiState.isResolvingCountries
    val total = uiState.countryResolutionTotal
    val completed = uiState.countryResolutionProgress.coerceIn(0, total.coerceAtLeast(0))
    val hasProgress = isResolving && total > 0
    val progress = if (hasProgress) (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("country_resolving_banner")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.greenText
                    )
                    Text(
                        text = if (isResolving && total > 0) {
                            stringResource(R.string.label_resolving_countries_progress, completed, total)
                        } else {
                            stringResource(R.string.label_loading_configs)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textEmphasis,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasProgress) {
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.greenText,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasProgress) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape),
                        color = colors.greenActive,
                        trackColor = colors.surfaceElevated
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape),
                        color = colors.greenActive,
                        trackColor = colors.surfaceElevated
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = colors.redSubtle,
                    border = BorderStroke(1.dp, colors.red.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(onClick = onCancelClick)
                        .testTag("cancel_loading_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = colors.red,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.red,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ServerListCollapseHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onToggle)
            .minimumInteractiveComponentSize()
            .testTag("server_list_collapse_header")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.blueAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Dns,
                        contentDescription = null,
                        tint = colors.blueAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.label_servers_list_header),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textEmphasis,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceElevated
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = stringResource(
                    if (expanded) R.string.cd_collapse_section else R.string.cd_expand_section
                ),
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun RepoServerRow(
    server: ServerConfig,
    isSelected: Boolean,
    isActiveTunnel: Boolean,
    isPinned: Boolean,
    isFastest: Boolean,
    latencyResult: LatencyResult,
    onSelectClick: () -> Unit,
    onTestClick: () -> Unit,
    isMultiSelectMode: Boolean = false,
    isCheckedForDeletion: Boolean = false,
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = GhTheme.colors
    val isTimeout = latencyResult is LatencyResult.Timeout
    val rowBg = when {
        isCheckedForDeletion -> colors.redSubtle.copy(alpha = 0.6f)
        isActiveTunnel -> colors.greenSubtle
        isSelected -> colors.surfaceHover
        else -> colors.surface
    }

    val rowBorder = when {
        isCheckedForDeletion -> colors.red.copy(alpha = 0.6f)
        isActiveTunnel -> colors.greenPrimary.copy(alpha = 0.65f)
        isSelected -> colors.greenPrimary.copy(alpha = 0.4f)
        else -> colors.border
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onSelectClick,
                onLongClick = onLongClick
            )
            .testTag("server_card_${server.id}"),
        shape = RoundedCornerShape(20.dp),
        color = rowBg,
        border = BorderStroke(1.dp, rowBorder)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val stackLatencyBelow = maxWidth < 285.dp || fontScale >= 1.3f

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isMultiSelectMode && isCheckedForDeletion -> colors.red
                                isMultiSelectMode -> colors.surfaceElevated
                                isActiveTunnel -> colors.greenActive
                                isSelected -> colors.greenPrimary.copy(alpha = 0.22f)
                                else -> colors.surfaceElevated
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if ((isMultiSelectMode && isCheckedForDeletion) || (!isMultiSelectMode && (isSelected || isActiveTunnel))) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = stringResource(R.string.label_selected_server),
                            tint = when {
                                isMultiSelectMode && isCheckedForDeletion -> colors.onError
                                isActiveTunnel -> colors.onAccent
                                else -> colors.greenText
                            },
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isPinned) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = null,
                                tint = if (isActiveTunnel) colors.greenText else colors.blueAccent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = server.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isSelected || isActiveTunnel) colors.textEmphasis else colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isActiveTunnel) {
                            InfoTagChip(
                                text = stringResource(R.string.badge_connected),
                                fg = colors.greenText,
                                bg = colors.greenPrimary.copy(alpha = 0.16f)
                            )
                        } else if (isPinned) {
                            InfoTagChip(
                                text = stringResource(R.string.badge_last_connected),
                                fg = colors.blueAccent,
                                bg = colors.blueAccent.copy(alpha = 0.14f)
                            )
                        }
                        if (isFastest && !isTimeout) {
                            InfoTagChip(
                                text = stringResource(R.string.badge_fastest),
                                fg = colors.greenText,
                                bg = colors.greenSubtle
                            )
                        }
                        if (isTimeout) {
                            InfoTagChip(
                                text = stringResource(R.string.badge_broken_server),
                                fg = colors.red,
                                bg = colors.redSubtle
                            )
                        }
                        ProtocolBadge(protocol = server.protocol)
                        if (stackLatencyBelow) {
                            LatencyBadge(latencyResult = latencyResult)
                        }
                    }
                }

                if (!stackLatencyBelow) {
                    LatencyBadge(latencyResult = latencyResult)
                }

                IconButton(
                    onClick = onTestClick,
                    enabled = latencyResult !is LatencyResult.Testing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("test_server_button_${server.id}")
                ) {
                    if (latencyResult is LatencyResult.Testing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.greenText
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = stringResource(R.string.cd_test_server, server.name),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun InfoTagChip(
    text: String,
    fg: Color,
    bg: Color
) {
    Surface(
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun protocolAccentColor(protocol: VpnProtocol): Color {
    val colors = GhTheme.colors
    return when (protocol) {
        VpnProtocol.VLESS -> colors.protoVless
        VpnProtocol.VMESS -> colors.protoVmess
        VpnProtocol.TROJAN -> colors.protoTrojan
        VpnProtocol.HYSTERIA2 -> colors.protoHysteria
        VpnProtocol.SHADOWSOCKS -> colors.protoShadowsocks
        VpnProtocol.WIREGUARD -> colors.protoWireGuard
        VpnProtocol.SOCKS -> colors.protoSocks
        VpnProtocol.HTTP -> colors.protoHttp
    }
}

@Composable
internal fun ProtocolBadge(protocol: VpnProtocol) {
    val label = when (protocol) {
        VpnProtocol.VLESS -> "VLESS"
        VpnProtocol.VMESS -> "VMESS"
        VpnProtocol.TROJAN -> "TROJAN"
        VpnProtocol.HYSTERIA2 -> "HY2"
        VpnProtocol.SHADOWSOCKS -> "SS"
        VpnProtocol.WIREGUARD -> "WG"
        VpnProtocol.SOCKS -> "SOCKS5"
        VpnProtocol.HTTP -> "HTTP"
    }
    val accent = protocolAccentColor(protocol)
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun LatencyBadge(latencyResult: LatencyResult) {
    val colors = GhTheme.colors
    when (latencyResult) {
        is LatencyResult.Idle, is LatencyResult.Testing -> Unit
        is LatencyResult.Success -> {
            val ms = latencyResult.latencyMs
            val isFast = com.example.xray.ServerLatencyTester.isFastLatency(ms)
            val isSlow = com.example.xray.ServerLatencyTester.isSlowLatency(ms)
            val fg = when {
                isSlow -> colors.red
                ms < 500L -> colors.greenText
                else -> colors.yellow
            }
            val bg = when {
                isSlow -> colors.redSubtle
                ms < 500L -> colors.greenSubtle
                else -> colors.yellowSubtle
            }
            val badgeText = when {
                isFast -> stringResource(R.string.label_latency_ms_fast, ms)
                isSlow -> stringResource(R.string.label_latency_ms_slow, ms)
                else -> stringResource(R.string.label_latency_ms, ms)
            }
            Surface(
                shape = CircleShape,
                color = bg,
                border = BorderStroke(1.dp, fg.copy(alpha = 0.4f)),
                modifier = Modifier.testTag("latency_badge")
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }
        is LatencyResult.Timeout -> {
            Surface(
                shape = CircleShape,
                color = colors.redSubtle,
                border = BorderStroke(1.dp, colors.red.copy(alpha = 0.45f)),
                modifier = Modifier.testTag("latency_timeout_badge")
            ) {
                Text(
                    text = stringResource(R.string.status_timeout),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.red,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SelectionActionBar(
    selectedCount: Int,
    onCancel: () -> Unit,
    onSelectAll: () -> Unit,
    onDeleteSelected: () -> Unit
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("selection_action_bar")
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val compactLayout = maxWidth < 340.dp || fontScale >= 1.2f

            val cancelButton: @Composable () -> Unit = {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("selection_cancel_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_cancel_selection),
                        tint = colors.textEmphasis
                    )
                }
            }
            val countText: @Composable (Modifier) -> Unit = { textModifier ->
                Text(
                    text = stringResource(R.string.selection_count, selectedCount),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textEmphasis,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = textModifier.testTag("selection_count_text")
                )
            }
            val selectAllButton: @Composable () -> Unit = {
                TextButton(
                    onClick = onSelectAll,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("selection_select_all_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_select_all),
                        color = colors.blueAccent,
                        maxLines = 2,
                        textAlign = TextAlign.Center
                    )
                }
            }
            val deleteButton: @Composable () -> Unit = {
                Button(
                    onClick = onDeleteSelected,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.redButton,
                        contentColor = colors.onError
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("selection_delete_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_selected_configs),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_delete),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (compactLayout) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        cancelButton()
                        countText(Modifier.weight(1f))
                    }
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        selectAllButton()
                        deleteButton()
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    cancelButton()
                    countText(Modifier.weight(1f))
                    selectAllButton()
                    deleteButton()
                }
            }
        }
    }
}

@Composable
internal fun StatusBanners(
    uiState: MainUiState,
    showInvalidDetails: Boolean,
    onToggleInvalidDetails: () -> Unit,
    onRefresh: () -> Unit,
    onDismissFetchError: () -> Unit,
    onClearActionMessage: () -> Unit,
    onUpdateGeoFiles: () -> Unit = {}
) {
    val colors = GhTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (uiState.geoPrefs.hasUpdateAvailable) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.blueAccent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, colors.blueAccent.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("geo_update_banner")
            ) {
                val globalPackLabel = stringResource(R.string.geo_pack_global)
                val ruPackLabel = stringResource(R.string.geo_pack_ru)
                val irPackLabel = stringResource(R.string.geo_pack_ir)
                val localizedOutdatedSummary = uiState.geoPrefs.outdatedPacks.joinToString(", ") { pack ->
                    when (pack) {
                        GeoPack.GLOBAL -> globalPackLabel
                        GeoPack.RU -> ruPackLabel
                        GeoPack.IR -> irPackLabel
                    }
                }
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val fontScale = LocalDensity.current.fontScale
                    val stackButton = maxWidth < 290.dp || fontScale >= 1.25f
                    val updateButton: @Composable () -> Unit = {
                        Button(
                            onClick = onUpdateGeoFiles,
                            enabled = !uiState.isUpdatingGeoFiles,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.blueAccent,
                                contentColor = colors.onAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("geo_update_banner_button")
                        ) {
                            if (uiState.isUpdatingGeoFiles) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.onAccent
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.action_update_geo),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    if (stackButton) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Public,
                                    contentDescription = null,
                                    tint = colors.blueAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(
                                        R.string.banner_geo_update_available,
                                        uiState.geoPrefs.latestRepoUpdatedAtText.orEmpty(),
                                        localizedOutdatedSummary
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textEmphasis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                updateButton()
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                tint = colors.blueAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(
                                    R.string.banner_geo_update_available,
                                    uiState.geoPrefs.latestRepoUpdatedAtText.orEmpty(),
                                    localizedOutdatedSummary
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textEmphasis,
                                modifier = Modifier.weight(1f)
                            )
                            updateButton()
                        }
                    }
                }
            }
        }
        if (uiState.connectionState is VpnConnectionState.KillSwitchActive) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.redSubtle,
                border = BorderStroke(1.dp, colors.red.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("kill_switch_status_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = colors.red,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.warning_kill_switch_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.red,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (uiState.actionMessage != null) {
            val fg = if (uiState.isActionSuccess) colors.greenText else colors.red
            val bg = if (uiState.isActionSuccess) colors.greenSubtle else colors.redSubtle
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = bg,
                border = BorderStroke(1.dp, fg.copy(alpha = 0.42f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.isActionSuccess) {
                            Icons.Default.CheckCircleOutline
                        } else {
                            Icons.Default.ErrorOutline
                        },
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = uiState.actionMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = fg,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onClearActionMessage) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_dismiss),
                            tint = fg
                        )
                    }
                }
            }
        }

        if (uiState.fetchError != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.redSubtle,
                border = BorderStroke(1.dp, colors.red.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fetch_error_banner")
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val fontScale = LocalDensity.current.fontScale
                    val stackActions = maxWidth < 300.dp || fontScale >= 1.25f

                    if (stackActions) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudOff,
                                    contentDescription = null,
                                    tint = colors.red,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = uiState.fetchError,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.red,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = onRefresh,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_retry),
                                        color = colors.textEmphasis,
                                        maxLines = 2
                                    )
                                }
                                IconButton(
                                    onClick = onDismissFetchError,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.action_dismiss),
                                        tint = colors.red
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = colors.red,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = uiState.fetchError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.red,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onRefresh,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = stringResource(R.string.action_retry),
                                    color = colors.textEmphasis,
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = onDismissFetchError,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.action_dismiss),
                                    tint = colors.red
                                )
                            }
                        }
                    }
                }
            }
        }

        if (uiState.parseErrors.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.yellowSubtle,
                border = BorderStroke(1.dp, colors.yellow.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("invalid_configs_banner")
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val fontScale = LocalDensity.current.fontScale
                        val stackToggle = maxWidth < 290.dp || fontScale >= 1.25f

                        val detailsButton: @Composable () -> Unit = {
                            TextButton(
                                onClick = onToggleInvalidDetails,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("toggle_invalid_details_button")
                            ) {
                                Text(
                                    text = stringResource(
                                        if (showInvalidDetails) R.string.label_hide_details
                                        else R.string.label_show_details
                                    ),
                                    color = colors.textEmphasis,
                                    maxLines = 2
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = if (showInvalidDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = colors.textEmphasis,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (stackToggle) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = colors.yellow,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.label_invalid_configs_warning,
                                            uiState.parseErrors.size
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.yellow,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    detailsButton()
                                }
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = colors.yellow,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(
                                        R.string.label_invalid_configs_warning,
                                        uiState.parseErrors.size
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.yellow,
                                    modifier = Modifier.weight(1f)
                                )
                                detailsButton()
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showInvalidDetails,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            uiState.parseErrors.take(15).forEach { error ->
                                ParseErrorRow(error = error, language = uiState.appLanguage)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParseErrorRow(
    error: ParseError,
    language: AppLanguage
) {
    val colors = GhTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = stringResource(R.string.label_line_number, error.lineNumber),
            style = MaterialTheme.typography.labelMedium,
            color = colors.yellow
        )
        Text(
            text = error.localizedReason(language),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary
        )
        Text(
            text = error.rawPreview,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun EmptyServerState(
    hasAnyServers: Boolean,
    onRefresh: () -> Unit
) {
    val colors = GhTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Dns,
                contentDescription = null,
                tint = colors.greenText,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = stringResource(
                    if (hasAnyServers) R.string.empty_filter_title else R.string.empty_state_title
                ),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(
                    if (hasAnyServers) R.string.empty_filter_subtitle else R.string.empty_state_subtitle
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
            )
            if (!hasAnyServers) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onRefresh,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.greenPrimary,
                        contentColor = colors.onAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_refresh),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
internal fun TopHeaderActionsBlock(
    uiState: MainUiState,
    onRefresh: () -> Unit
) {
    val colors = GhTheme.colors
    val isRefreshing = uiState.isLoading || uiState.isResolvingCountries
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = onRefresh,
            enabled = !isRefreshing,
            shape = CircleShape,
            border = BorderStroke(1.dp, colors.border),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.surface,
                contentColor = colors.textEmphasis,
                disabledContainerColor = colors.surface.copy(alpha = 0.82f),
                disabledContentColor = colors.textSecondary
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("refresh_button")
        ) {
            Text(
                text = stringResource(R.string.action_refresh),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.greenText
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.cd_refresh_button),
                    tint = colors.greenText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("repo_update_info_banner")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = colors.greenText,
                    modifier = Modifier.size(16.dp)
                )
                val statusText = if (!uiState.repoUpdatedAtText.isNullOrBlank()) {
                    stringResource(R.string.label_repo_updated_at, uiState.repoUpdatedAtText)
                } else {
                    stringResource(R.string.label_repo_updated_unknown)
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}