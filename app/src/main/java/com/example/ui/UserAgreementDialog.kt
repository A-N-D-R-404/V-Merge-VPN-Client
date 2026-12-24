package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.RuRestrictionState
import com.example.model.RuRestrictionStatus
import com.example.model.SiteProbeCategory
import com.example.model.SiteProbeResult
import com.example.ui.theme.GhTheme

@Composable
fun OnlineUsersInfoDialog(
    onlineUsersCount: Int?,
    onDismiss: () -> Unit
) {
    val colors = GhTheme.colors
    val statusColor = if (onlineUsersCount != null) colors.greenPrimary else colors.textSecondary
    val statusText = if (onlineUsersCount != null) {
        stringResource(R.string.online_dialog_status_live, onlineUsersCount)
    } else {
        stringResource(R.string.online_dialog_status_connecting)
    }
    val titleText = stringResource(R.string.online_dialog_title)
    val bodyText = stringResource(R.string.online_dialog_body)
    val confirmText = stringResource(R.string.action_got_it)

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("online_users_info_dialog"),
        shape = RoundedCornerShape(26.dp),
        containerColor = colors.surface,
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.greenSubtle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.People,
                    contentDescription = null,
                    tint = colors.greenPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        title = {
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textEmphasis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textEmphasis
                        )
                    }
                }

                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.greenPrimary,
                    contentColor = colors.onAccent
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("online_dialog_dismiss_button")
            ) {
                Text(text = confirmText)
            }
        }
    )
}

@Composable
fun RuRestrictionInfoDialog(
    state: RuRestrictionState,
    onCheckNow: () -> Unit,
    onDismiss: () -> Unit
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
    val accentBg = when {
        isOpen -> colors.blueAccent.copy(alpha = 0.14f)
        isRestricted -> colors.redSubtle
        else -> colors.surfaceElevated
    }
    val statusText = when (state.status) {
        RuRestrictionStatus.UNRESTRICTED -> stringResource(R.string.ru_restriction_status_unrestricted)
        RuRestrictionStatus.RESTRICTED -> stringResource(R.string.ru_restriction_status_restricted)
        RuRestrictionStatus.PARTIAL -> stringResource(R.string.ru_restriction_status_partial)
        RuRestrictionStatus.OFFLINE -> stringResource(R.string.ru_restriction_status_offline)
        RuRestrictionStatus.CHECKING, RuRestrictionStatus.IDLE -> stringResource(R.string.ru_restriction_status_checking)
    }
    val ruSites = state.sites.filter { it.category == SiteProbeCategory.RUSSIAN }
    val foreignSites = state.sites.filter { it.category == SiteProbeCategory.FOREIGN }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("ru_restriction_info_dialog"),
        shape = RoundedCornerShape(26.dp),
        containerColor = colors.surface,
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(accentBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        title = {
            Text(
                text = stringResource(R.string.ru_restriction_dialog_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textEmphasis,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = accentBg,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textEmphasis
                        )
                    }
                }

                if (ruSites.isNotEmpty()) {
                    SiteProbeGroupCard(
                        title = stringResource(R.string.ru_restriction_section_ru),
                        sites = ruSites
                    )
                }

                if (foreignSites.isNotEmpty()) {
                    SiteProbeGroupCard(
                        title = stringResource(R.string.ru_restriction_section_foreign),
                        sites = foreignSites
                    )
                }

                Text(
                    text = stringResource(R.string.ru_restriction_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCheckNow,
                enabled = !state.isChecking,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ru_restriction_check_now_button")
            ) {
                Text(
                    text = if (state.isChecking) {
                        stringResource(R.string.ru_restriction_chip_checking)
                    } else {
                        stringResource(R.string.action_check_now)
                    },
                    color = colors.blueAccent
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.greenPrimary,
                    contentColor = colors.onAccent
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ru_restriction_dialog_dismiss_button")
            ) {
                Text(text = stringResource(R.string.action_got_it))
            }
        }
    )
}

@Composable
private fun SiteProbeGroupCard(
    title: String,
    sites: List<SiteProbeResult>
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceElevated,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary
            )
            sites.forEach { site ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = site.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.textEmphasis,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    val badgeColor = if (site.reachable) colors.blueAccent else colors.red
                    val badgeText = if (site.reachable) {
                        stringResource(R.string.ru_restriction_site_ok, site.latencyMs ?: 1L)
                    } else {
                        stringResource(R.string.ru_restriction_site_fail)
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = badgeColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun RuRestrictionInfoDialog(
    state: RuRestrictionState,
    onCheckNow: () -> Unit,
    onDismiss: () -> Unit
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
    val accentBg = when {
        isOpen -> colors.blueAccent.copy(alpha = 0.14f)
        isRestricted -> colors.redSubtle
        else -> colors.surfaceElevated
    }
    val statusText = when (state.status) {
        RuRestrictionStatus.UNRESTRICTED -> stringResource(R.string.ru_restriction_status_unrestricted)
        RuRestrictionStatus.RESTRICTED -> stringResource(R.string.ru_restriction_status_restricted)
        RuRestrictionStatus.PARTIAL -> stringResource(R.string.ru_restriction_status_partial)
        RuRestrictionStatus.OFFLINE -> stringResource(R.string.ru_restriction_status_offline)
        RuRestrictionStatus.CHECKING, RuRestrictionStatus.IDLE -> stringResource(R.string.ru_restriction_status_checking)
    }
    val ruSites = state.sites.filter { it.category == SiteProbeCategory.RUSSIAN }
    val foreignSites = state.sites.filter { it.category == SiteProbeCategory.FOREIGN }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("ru_restriction_info_dialog"),
        shape = RoundedCornerShape(26.dp),
        containerColor = colors.surface,
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(accentBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        title = {
            Text(
                text = stringResource(R.string.ru_restriction_dialog_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textEmphasis,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = accentBg,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textEmphasis
                        )
                    }
                }

                if (ruSites.isNotEmpty()) {
                    SiteProbeGroupCard(
                        title = stringResource(R.string.ru_restriction_section_ru),
                        sites = ruSites
                    )
                }

                if (foreignSites.isNotEmpty()) {
                    SiteProbeGroupCard(
                        title = stringResource(R.string.ru_restriction_section_foreign),
                        sites = foreignSites
                    )
                }

                Text(
                    text = stringResource(R.string.ru_restriction_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCheckNow,
                enabled = !state.isChecking,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ru_restriction_check_now_button")
            ) {
                Text(
                    text = if (state.isChecking) {
                        stringResource(R.string.ru_restriction_chip_checking)
                    } else {
                        stringResource(R.string.action_check_now)
                    },
                    color = colors.blueAccent
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.greenPrimary,
                    contentColor = colors.onAccent
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ru_restriction_dialog_dismiss_button")
            ) {
                Text(text = stringResource(R.string.action_got_it))
            }
        }
    )
}

@Composable
private fun SiteProbeGroupCard(
    title: String,
    sites: List<SiteProbeResult>
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceElevated,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary
            )
            sites.forEach { site ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = site.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.textEmphasis,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    val badgeColor = if (site.reachable) colors.blueAccent else colors.red
                    val badgeText = if (site.reachable) {
                        stringResource(R.string.ru_restriction_site_ok, site.latencyMs ?: 1L)
                    } else {
                        stringResource(R.string.ru_restriction_site_fail)
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = badgeColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun UserAgreementDialog(
    onAccept: () -> Unit,
    onOpenRouting: () -> Unit,
    onExit: () -> Unit
) {
    val colors = GhTheme.colors
    val localizedContext = LocalContext.current
    val localizedConfiguration = LocalConfiguration.current
    val titleText = stringResource(R.string.agreement_title)
    val appNameText = stringResource(R.string.app_name)
    val introText = stringResource(R.string.agreement_intro)
    val liabilityText = stringResource(R.string.agreement_point_liability)
    val bankingText = stringResource(R.string.agreement_point_banking)
    val routingText = stringResource(R.string.agreement_point_routing)
    val sourcesText = stringResource(R.string.agreement_point_sources)
    val acceptText = stringResource(R.string.agreement_accept)
    val openRoutingText = stringResource(R.string.agreement_open_routing)
    val exitText = stringResource(R.string.agreement_exit)

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        CompositionLocalProvider(
            LocalContext provides localizedContext,
            LocalConfiguration provides localizedConfiguration
        ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .testTag("user_agreement_dialog")
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.yellowSubtle),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colors.yellow,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textEmphasis
                        )
                        Text(
                            text = appNameText,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = introText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary
                    )

                    AgreementPointCard(
                        icon = Icons.Rounded.GppMaybe,
                        iconTint = colors.red,
                        containerColor = colors.surfaceElevated,
                        text = liabilityText
                    )
                    AgreementPointCard(
                        icon = Icons.Rounded.AccountBalance,
                        iconTint = colors.yellow,
                        containerColor = colors.surfaceElevated,
                        text = bankingText
                    )
                    AgreementPointCard(
                        icon = Icons.Rounded.Apps,
                        iconTint = colors.greenPrimary,
                        containerColor = colors.surfaceElevated,
                        text = routingText
                    )
                    AgreementPointCard(
                        icon = Icons.Rounded.Public,
                        iconTint = colors.blueAccent,
                        containerColor = colors.surfaceElevated,
                        text = sourcesText
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAccept,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.greenPrimary,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("agreement_accept_button")
                    ) {
                        Text(
                            text = acceptText,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val fontScale = LocalDensity.current.fontScale
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val stackSecondary = maxWidth < 290.dp || fontScale >= 1.25f
                        if (stackSecondary) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                OutlinedButton(
                                    onClick = onOpenRouting,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    border = BorderStroke(1.dp, colors.border),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = colors.textEmphasis
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("agreement_open_routing_button")
                                ) {
                                    Text(
                                        text = openRoutingText,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                TextButton(
                                    onClick = onExit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("agreement_exit_button")
                                ) {
                                    Text(
                                        text = exitText,
                                        color = colors.textSecondary,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = onOpenRouting,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    border = BorderStroke(1.dp, colors.border),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = colors.textEmphasis
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("agreement_open_routing_button")
                                ) {
                                    Text(
                                        text = openRoutingText,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                TextButton(
                                    onClick = onExit,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("agreement_exit_button")
                                ) {
                                    Text(
                                        text = exitText,
                                        color = colors.textSecondary,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        }
    }
}

@Composable
private fun AgreementPointCard(
    icon: ImageVector,
    iconTint: Color,
    containerColor: Color,
    text: String
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
