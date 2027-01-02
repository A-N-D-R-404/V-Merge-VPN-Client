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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PublicOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DomainBypassHelper
import com.example.model.DomainSuggestionMatch
import com.example.model.VpnConnectionState
import com.example.ui.theme.GhTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DomainBypassScreen(
    bypassDomains: List<String>,
    connectionState: VpnConnectionState,
    onBack: () -> Unit,
    onAddDomains: (List<String>) -> Unit,
    onRemoveDomain: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val colors = GhTheme.colors
    val keyboardController = LocalSoftwareKeyboardController.current
    var inputText by rememberSaveable { mutableStateOf("") }
    var inputErrorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }

    val existingSet = remember(bypassDomains) { bypassDomains.toSet() }
    val normalizedPreview = remember(inputText) {
        if (inputText.isBlank()) null else DomainBypassHelper.normalizeDomain(inputText)
    }
    val typingSuggestions = remember(inputText, existingSet) {
        DomainBypassHelper.findSuggestions(inputText, existingSet)
    }
    val missingCompanions = remember(bypassDomains) {
        DomainBypassHelper.findMissingRelatedForExisting(bypassDomains)
    }

    val submitInput: () -> Unit = {
        val batch = DomainBypassHelper.normalizeDomainsBatch(inputText)
        if (batch.isEmpty()) {
            inputErrorRes = R.string.bypass_domains_invalid_error
        } else {
            val newOnes = batch.filter { it !in existingSet }
            if (newOnes.isEmpty()) {
                inputErrorRes = R.string.bypass_domains_duplicate_error
            } else {
                onAddDomains(newOnes)
                inputText = ""
                inputErrorRes = null
                keyboardController?.hide()
            }
        }
    }

    val quickPresets = remember(existingSet) {
        listOf("youtube", "telegram", "discord", "vk", "yandex", "gosuslugi", "steam")
            .mapNotNull { id -> DomainBypassHelper.PRESETS.firstOrNull { it.id == id } }
            .filter { preset -> preset.allDomains.any { it !in existingSet } }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("bypass_domains_back_button")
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
                                tint = colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.settings_bypass_domains_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (bypassDomains.isNotEmpty()) {
                        TextButton(
                            onClick = { showClearDialog = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .padding(end = 6.dp)
                                .testTag("bypass_domains_clear_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                tint = colors.red,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.bypass_domains_clear_all),
                                color = colors.red,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = colors.textPrimary
                )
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
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .testTag("bypass_domains_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "warning_banner") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.yellow.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bypass_domains_warning_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = colors.yellow,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.bypass_domains_warning_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = stringResource(R.string.bypass_domains_warning_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                                if (connectionState is VpnConnectionState.Connected) {
                                    Text(
                                        text = stringResource(R.string.bypass_domains_live_apply_note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.greenText
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "input_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { value ->
                                    inputText = value
                                    if (inputErrorRes != null) inputErrorRes = null
                                },
                                label = { Text(stringResource(R.string.bypass_domains_input_label)) },
                                placeholder = { Text(stringResource(R.string.bypass_domains_input_placeholder)) },
                                singleLine = true,
                                isError = inputErrorRes != null,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitInput() }),
                                trailingIcon = {
                                    if (inputText.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                inputText = ""
                                                inputErrorRes = null
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(R.string.cd_clear_search),
                                                tint = colors.textSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.greenPrimary,
                                    unfocusedBorderColor = colors.border,
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary,
                                    cursorColor = colors.greenPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bypass_domains_input")
                            )

                            val preview = normalizedPreview
                            val errRes = inputErrorRes
                            if (errRes != null) {
                                Text(
                                    text = stringResource(errRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.red,
                                    modifier = Modifier.testTag("bypass_domains_input_error")
                                )
                            } else if (preview != null && preview != inputText.trim().lowercase()) {
                                Text(
                                    text = stringResource(R.string.bypass_domains_normalized_preview, preview),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.greenText,
                                    modifier = Modifier.testTag("bypass_domains_normalized_preview")
                                )
                            }

                            Button(
                                onClick = submitInput,
                                enabled = inputText.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.greenPrimary,
                                    contentColor = colors.onAccent
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("bypass_domains_add_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.bypass_domains_add))
                            }
                        }
                    }
                }

                item(key = "typing_suggestions") {
                    AnimatedVisibility(
                        visible = typingSuggestions.isNotEmpty(),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            typingSuggestions.forEach { match ->
                                SuggestionMatchCard(
                                    match = match,
                                    onAddSingle = { domain -> onAddDomains(listOf(domain)) },
                                    onAddAll = {
                                        onAddDomains(match.missingDomains)
                                        inputText = ""
                                        inputErrorRes = null
                                        keyboardController?.hide()
                                    }
                                )
                            }
                        }
                    }
                }

                if (typingSuggestions.isEmpty() && missingCompanions.isNotEmpty()) {
                    item(key = "companion_suggestions") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.bypass_domains_related_header),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            missingCompanions.take(3).forEach { match ->
                                SuggestionMatchCard(
                                    match = match,
                                    onAddSingle = { domain -> onAddDomains(listOf(domain)) },
                                    onAddAll = { onAddDomains(match.missingDomains) }
                                )
                            }
                        }
                    }
                }

                if (typingSuggestions.isEmpty() && inputText.isBlank() && quickPresets.isNotEmpty()) {
                    item(key = "quick_presets") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.bypass_domains_popular_header),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                quickPresets.forEach { preset ->
                                    Surface(
                                        onClick = {
                                            val missing = preset.allDomains.filter { it !in existingSet }
                                            if (missing.isNotEmpty()) onAddDomains(missing)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = colors.surfaceElevated,
                                        border = BorderStroke(1.dp, colors.border),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("bypass_preset_${preset.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = colors.greenPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = preset.displayName,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "list_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.bypass_domains_list_header, bypassDomains.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary
                        )
                    }
                }

                if (bypassDomains.isEmpty()) {
                    item(key = "empty_state") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bypass_domains_empty_state")
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PublicOff,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = stringResource(R.string.bypass_domains_empty_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = stringResource(R.string.bypass_domains_empty_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = bypassDomains,
                        key = { it }
                    ) { domain ->
                        DomainBypassRow(
                            domain = domain,
                            onRemove = { onRemoveDomain(domain) }
                        )
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = colors.surfaceElevated,
            title = { Text(stringResource(R.string.bypass_domains_clear_confirm_title), color = colors.textPrimary) },
            text = { Text(stringResource(R.string.bypass_domains_clear_confirm_desc), color = colors.textSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearAll()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("bypass_domains_clear_confirm_button")
                ) {
                    Text(stringResource(R.string.bypass_domains_clear_all), color = colors.red)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel), color = colors.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionMatchCard(
    match: DomainSuggestionMatch,
    onAddSingle: (String) -> Unit,
    onAddAll: () -> Unit
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.greenSubtle.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, colors.greenPrimary.copy(alpha = 0.30f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bypass_suggestion_${match.preset.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.bypass_domains_suggestion_title, match.preset.displayName),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (match.missingDomains.size > 1) {
                    OutlinedButton(
                        onClick = onAddAll,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bypass_suggestion_add_all_${match.preset.id}")
                    ) {
                        Text(
                            text = stringResource(R.string.bypass_domains_add_all, match.missingDomains.size),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                match.missingDomains.forEach { domain ->
                    Surface(
                        onClick = { onAddSingle(domain) },
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bypass_suggestion_chip_$domain")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = colors.greenPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = domain,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DomainBypassRow(
    domain: String,
    onRemove: () -> Unit
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bypass_domain_row_$domain")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = colors.greenPrimary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = domain,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.bypass_domains_direct_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.greenText
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("bypass_domain_remove_$domain")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_remove_domain, domain),
                    tint = colors.red,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
