package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GeoFilesRepository
import com.example.model.GeoRoutingRule
import com.example.model.TrafficFormatter
import com.example.ui.theme.GhTheme

@Composable
internal fun GeoFilesSettingsCard(
    uiState: MainUiState,
    onToggleGeoRule: (GeoRoutingRule, Boolean) -> Unit,
    onUpdateGeoFiles: () -> Unit
) {
    val colors = GhTheme.colors
    val geoPrefs = uiState.geoPrefs
    val rules = geoPrefs.routingRules
    val localUpdatedText = GeoFilesRepository.formatLocalTimestamp(geoPrefs.lastLocalUpdateMs)
    val repoUpdatedText = geoPrefs.latestRepoUpdatedAtText
    val storageSizeText = TrafficFormatter.formatByteCount(geoPrefs.totalInstalledBytes, uiState.appLanguage)
    val canUpdate = !uiState.isUpdatingGeoFiles && geoPrefs.canUpdateNow

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HyperOsSubSectionLabel(text = stringResource(R.string.settings_geo_rules_section_label))

        SwitchOptionCard(
            title = stringResource(R.string.settings_geo_rule_block_ads_title),
            description = stringResource(R.string.settings_geo_rule_block_ads_desc),
            checked = rules.blockAds,
            onCheckedChange = { onToggleGeoRule(GeoRoutingRule.BLOCK_ADS, it) },
            modifier = Modifier.testTag("geo_rule_block_ads_card"),
            switchTag = "geo_rule_block_ads_switch"
        )
        SwitchOptionCard(
            title = stringResource(R.string.settings_geo_rule_block_ads_ru_title),
            description = stringResource(R.string.settings_geo_rule_block_ads_ru_desc),
            checked = rules.blockAdsRu,
            onCheckedChange = { onToggleGeoRule(GeoRoutingRule.BLOCK_ADS_RU, it) },
            modifier = Modifier.testTag("geo_rule_block_ads_ru_card"),
            switchTag = "geo_rule_block_ads_ru_switch"
        )
        SwitchOptionCard(
            title = stringResource(R.string.settings_geo_rule_bypass_ru_title),
            description = stringResource(R.string.settings_geo_rule_bypass_ru_desc),
            checked = rules.bypassRu,
            onCheckedChange = { onToggleGeoRule(GeoRoutingRule.BYPASS_RU, it) },
            modifier = Modifier.testTag("geo_rule_bypass_ru_card"),
            switchTag = "geo_rule_bypass_ru_switch"
        )
        SwitchOptionCard(
            title = stringResource(R.string.settings_geo_rule_bypass_ir_title),
            description = stringResource(R.string.settings_geo_rule_bypass_ir_desc),
            checked = rules.bypassIr,
            onCheckedChange = { onToggleGeoRule(GeoRoutingRule.BYPASS_IR, it) },
            modifier = Modifier.testTag("geo_rule_bypass_ir_card"),
            switchTag = "geo_rule_bypass_ir_switch"
        )
        SwitchOptionCard(
            title = stringResource(R.string.settings_geo_rule_bypass_cn_title),
            description = stringResource(R.string.settings_geo_rule_bypass_cn_desc),
            checked = rules.bypassCn,
            onCheckedChange = { onToggleGeoRule(GeoRoutingRule.BYPASS_CN, it) },
            modifier = Modifier.testTag("geo_rule_bypass_cn_card"),
            switchTag = "geo_rule_bypass_cn_switch"
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("geo_status_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Storage,
                        contentDescription = null,
                        tint = if (geoPrefs.totalInstalledBytes > 0L) colors.greenText else colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (geoPrefs.totalInstalledBytes > 0L) {
                            stringResource(R.string.settings_geo_storage_used, storageSizeText)
                        } else {
                            stringResource(R.string.settings_geo_storage_empty)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("geo_storage_usage_text")
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = colors.border)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = colors.greenText,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (!localUpdatedText.isNullOrBlank()) {
                            stringResource(R.string.settings_geo_last_local_update, localUpdatedText)
                        } else {
                            stringResource(R.string.settings_geo_last_local_never)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("geo_last_local_update_text")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = if (geoPrefs.hasUpdateAvailable) colors.blueAccent else colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (!repoUpdatedText.isNullOrBlank()) {
                            stringResource(R.string.settings_geo_repo_updated_at, repoUpdatedText)
                        } else {
                            stringResource(R.string.settings_geo_repo_updated_unknown)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (geoPrefs.hasUpdateAvailable) colors.blueAccent else colors.textSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("geo_repo_updated_at_text")
                    )
                }

                if (!uiState.geoStatusMessage.isNullOrBlank()) {
                    Text(
                        text = uiState.geoStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.isGeoStatusError) colors.red else colors.greenText,
                        modifier = Modifier.testTag("geo_status_message")
                    )
                }

                Button(
                    onClick = onUpdateGeoFiles,
                    enabled = canUpdate,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (geoPrefs.hasUpdateAvailable) colors.blueAccent else colors.greenPrimary,
                        contentColor = colors.onAccent,
                        disabledContainerColor = colors.surfaceElevated.copy(alpha = 0.65f),
                        disabledContentColor = colors.textSecondary.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("geo_update_button")
                ) {
                    when {
                        uiState.isUpdatingGeoFiles -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.greenText
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_geo_updating),
                                maxLines = 2,
                                textAlign = TextAlign.Center
                            )
                        }
                        geoPrefs.hasUpdateAvailable -> {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_geo_update_button),
                                maxLines = 2,
                                textAlign = TextAlign.Center
                            )
                        }
                        geoPrefs.hasMissingFiles -> {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_geo_update_button_download),
                                maxLines = 2,
                                textAlign = TextAlign.Center
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_geo_update_button_none),
                                maxLines = 2,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.settings_geo_rules_reconnect_hint),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .testTag("geo_rules_reconnect_hint")
        )
    }
}
