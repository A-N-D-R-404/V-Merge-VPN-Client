package com.example.vpn

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CountryResolver
import com.example.data.NetworkStatusHelper
import com.example.data.PinSecurityManager
import com.example.data.SubscriptionRepository
import com.example.model.AppLanguage
import com.example.model.ConnectivityIssue
import com.example.model.ServerConfig
import com.example.model.VpnAppRoutingMode
import com.example.model.VpnConnectionState
import com.example.parser.ShareLinkParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VpnQuickTileService : TileService() {

    companion object {
        private const val CONNECT_WAIT_TIMEOUT_MS = 8_000L
        private const val CONNECT_POLL_INTERVAL_MS = 200L

        fun requestSync(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, VpnQuickTileService::class.java)
                )
            }
        }

        internal data class TilePresentation(
            val tileState: Int,
            val label: String,
            val subtitle: String
        )

        internal fun resolvePresentation(
            localizedContext: Context,
            connectionState: VpnConnectionState
        ): TilePresentation {
            val label = localizedContext.getString(R.string.tile_vpn_label)
            return when (connectionState) {
                is VpnConnectionState.Connected -> {
                    // Guard against a half-dead tunnel: Connected but no SOCKS port
                    // means Xray started but hevtunnel never came up.
                    if (VpnStateHolder.activeSocksPort.value <= 0) {
                        TilePresentation(
                            tileState = Tile.STATE_INACTIVE,
                            label = label,
                            subtitle = localizedContext.getString(R.string.tile_state_error)
                        )
                    } else {
                        TilePresentation(
                            tileState = Tile.STATE_ACTIVE,
                            label = label,
                            subtitle = connectionState.server.name
                        )
                    }
                }
                is VpnConnectionState.Connecting -> TilePresentation(
                    tileState = Tile.STATE_ACTIVE,
                    label = label,
                    subtitle = localizedContext.getString(R.string.tile_state_connecting)
                )
                is VpnConnectionState.KillSwitchActive -> TilePresentation(
                    tileState = Tile.STATE_ACTIVE,
                    label = label,
                    subtitle = localizedContext.getString(R.string.tile_state_killswitch)
                )
                is VpnConnectionState.Error -> TilePresentation(
                    tileState = Tile.STATE_INACTIVE,
                    label = label,
                    subtitle = localizedContext.getString(R.string.tile_state_error)
                )
                is VpnConnectionState.Disconnected -> TilePresentation(
                    tileState = Tile.STATE_INACTIVE,
                    label = label,
                    subtitle = localizedContext.getString(R.string.tile_state_disconnected)
                )
            }
        }
    }

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        tileScope.launch {
            val repo = SubscriptionRepository(applicationContext)
            val lang = runCatching { repo.appLanguageFlow.first() }.getOrDefault(AppLanguage.systemDefault())
            val lCtx = SubscriptionRepository.createLocalizedContext(applicationContext, lang)
            val presentation = resolvePresentation(lCtx, VpnStateHolder.connectionState.value)
            withContext(Dispatchers.Main) {
                applyPresentation(presentation)
            }
        }
    }

    override fun onClick() {
        super.onClick()
        val currentState = VpnStateHolder.connectionState.value
        if (currentState is VpnConnectionState.Connected ||
            currentState is VpnConnectionState.Connecting ||
            currentState is VpnConnectionState.KillSwitchActive
        ) {
            runCatching {
                startService(VpnTunnelService.createDisconnectIntent(applicationContext, reason = "quick_tile"))
            }
            tileScope.launch {
                val repo = SubscriptionRepository(applicationContext)
                val lang = runCatching { repo.appLanguageFlow.first() }.getOrDefault(AppLanguage.systemDefault())
                val lCtx = SubscriptionRepository.createLocalizedContext(applicationContext, lang)
                val presentation = resolvePresentation(lCtx, VpnConnectionState.Disconnected)
                withContext(Dispatchers.Main) {
                    applyPresentation(presentation)
                }
            }
            return
        }

        tileScope.launch {
            val repo = SubscriptionRepository(applicationContext)
            val lang = runCatching { repo.appLanguageFlow.first() }.getOrDefault(AppLanguage.systemDefault())
            val lCtx = SubscriptionRepository.createLocalizedContext(applicationContext, lang)

            val pinHash = runCatching { repo.pinHashFlow.first() }.getOrNull()
            val needsPin = PinSecurityManager.isPinConfigured(pinHash)
            val connectivityIssue = NetworkStatusHelper.checkConnectivity(applicationContext)
            val needsVpnConsent = VpnService.prepare(applicationContext) != null

            if (needsPin || connectivityIssue != ConnectivityIssue.NONE || needsVpnConsent) {
                withContext(Dispatchers.Main) {
                    launchMainForTileConnect()
                }
                return@launch
            }

            val targetServer = resolveQuickConnectServer(repo, lang)
            val routingPrefs = runCatching { repo.vpnRoutingFlow.first() }.getOrNull()
            val missingSelectedApps = routingPrefs?.mode == VpnAppRoutingMode.SELECTED_APPS &&
                routingPrefs.allowedPackages.isEmpty()

            if (targetServer == null || missingSelectedApps) {
                withContext(Dispatchers.Main) {
                    launchMainForTileConnect()
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                applyPresentation(
                    resolvePresentation(lCtx, VpnConnectionState.Connecting(targetServer))
                )
                ContextCompat.startForegroundService(
                    applicationContext,
                    VpnTunnelService.createConnectIntent(
                        context = applicationContext,
                        server = targetServer
                    )
                )
            }

            // Wait for the service to actually reach Connected (or Error).
            // If it doesn't, flip the tile to an error state instead of leaving
            // it stuck on "Connecting…".
            val deadline = System.currentTimeMillis() + CONNECT_WAIT_TIMEOUT_MS
            var sawConnected = false
            while (System.currentTimeMillis() < deadline) {
                val state = VpnStateHolder.connectionState.value
                when (state) {
                    is VpnConnectionState.Connected -> {
                        sawConnected = true
                        break
                    }
                    is VpnConnectionState.Error,
                    is VpnConnectionState.Disconnected -> break
                    else -> delay(CONNECT_POLL_INTERVAL_MS)
                }
            }

            if (sawConnected) {
                val presentation = resolvePresentation(lCtx, VpnStateHolder.connectionState.value)
                withContext(Dispatchers.Main) {
                    applyPresentation(presentation)
                }
            } else {
                val finalState = VpnStateHolder.connectionState.value
                val presentation = if (finalState is VpnConnectionState.Connected) {
                    resolvePresentation(lCtx, finalState)
                } else {
                    TilePresentation(
                        tileState = Tile.STATE_INACTIVE,
                        label = lCtx.getString(R.string.tile_vpn_label),
                        subtitle = lCtx.getString(R.string.tile_state_error)
                    )
                }
                withContext(Dispatchers.Main) {
                    applyPresentation(presentation)
                }
            }
        }
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }

    private suspend fun resolveQuickConnectServer(
        repo: SubscriptionRepository,
        language: AppLanguage
    ): ServerConfig? {
        val cached = runCatching { repo.cachedSubscriptionFlow.first() }.getOrNull() ?: return null
        if (cached.rawText.isBlank()) return null

        val excluded = runCatching { repo.excludedCountriesFlow.first() }.getOrDefault(emptySet())
        val parsed = ShareLinkParser.parseSubscriptionText(cached.rawText).servers
        if (parsed.isEmpty()) return null

        val named = CountryResolver.applyCachedCountries(
            servers = parsed,
            hostCountryCache = cached.countryCache,
            language = language
        )
        val visible = CountryResolver.filterOutExcludedCountries(
            servers = named,
            hostCountryCache = cached.countryCache,
            excludedCountryCodes = excluded
        )
        if (visible.isEmpty()) return null

        val preferredId = cached.lastConnectedServerId ?: cached.selectedServerId
        val byId = preferredId?.let { id -> visible.firstOrNull { it.id == id } }
        if (byId != null) return byId

        val byUri = cached.lastConnectedRawUri?.let { uri ->
            visible.firstOrNull { it.rawUri == uri }
        }
        return byUri ?: visible.firstOrNull()
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchMainForTileConnect() {
        val intent = MainActivity.createTileConnectIntent(applicationContext).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    4042,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }.onFailure {
            runCatching { startActivity(intent) }
        }
    }

    private fun applyPresentation(presentation: TilePresentation) {
        val tile = qsTile ?: return
        tile.state = presentation.tileState
        tile.label = presentation.label
        tile.icon = Icon.createWithResource(this, R.drawable.ic_vpn_notification)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = presentation.subtitle
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.stateDescription = presentation.subtitle
        }
        tile.contentDescription = "${presentation.label}: ${presentation.subtitle}"
        tile.updateTile()
    }
}