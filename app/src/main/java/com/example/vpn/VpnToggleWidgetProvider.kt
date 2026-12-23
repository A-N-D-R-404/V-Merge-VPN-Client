package com.example.vpn

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.VpnService
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CountryResolver
import com.example.data.NetworkStatusHelper
import com.example.data.PinSecurityManager
import com.example.data.SubscriptionRepository
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.ConnectivityIssue
import com.example.model.LatencyResult
import com.example.model.ServerConfig
import com.example.model.VpnAppRoutingMode
import com.example.model.VpnConnectionState
import com.example.parser.ShareLinkParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class VpnToggleWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_TOGGLE_VPN = "com.example.vpn.action.WIDGET_TOGGLE_VPN"
        private const val REQUEST_CODE_OPEN = 5101
        private const val REQUEST_CODE_TOGGLE = 5102

        fun updateAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val component = ComponentName(appContext, VpnToggleWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope.launch {
                renderWidgets(appContext, manager, ids)
            }
        }

        internal fun resolveIsDark(context: Context, themeMode: AppThemeMode): Boolean {
            return when (themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> {
                    val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    nightMode == Configuration.UI_MODE_NIGHT_YES
                }
            }
        }

        private fun resolveConnectedPing(connectionState: VpnConnectionState): LatencyResult? {
            if (connectionState !is VpnConnectionState.Connected) return null
            val update = VpnStateHolder.connectedPing.value ?: return null
            return if (update.serverId == connectionState.server.id) update.result else null
        }

        internal fun buildRemoteViews(
            context: Context,
            localizedContext: Context,
            themeMode: AppThemeMode,
            connectionState: VpnConnectionState,
            connectedPing: LatencyResult? = resolveConnectedPing(connectionState)
        ): RemoteViews {
            val isDark = resolveIsDark(context, themeMode)
            val views = RemoteViews(context.packageName, R.layout.widget_vpn_toggle)

            val isDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val titleColor = if (isDynamic) {
                ContextCompat.getColor(
                    context,
                    if (isDark) android.R.color.system_neutral1_100 else android.R.color.system_neutral1_900
                )
            } else {
                if (isDark) Color.parseColor("#E3E3E3") else Color.parseColor("#1F1F1F")
            }
            val subtitleColor = if (isDynamic) {
                ContextCompat.getColor(
                    context,
                    if (isDark) android.R.color.system_neutral2_200 else android.R.color.system_neutral2_700
                )
            } else {
                if (isDark) Color.parseColor("#C4C7C5") else Color.parseColor("#444746")
            }
            val accentPrimary = if (isDynamic) {
                ContextCompat.getColor(
                    context,
                    if (isDark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600
                )
            } else {
                if (isDark) Color.parseColor("#A8C7FA") else Color.parseColor("#0B57D0")
            }
            val onAccentPrimary = if (isDynamic) {
                ContextCompat.getColor(
                    context,
                    if (isDark) android.R.color.system_accent1_900 else android.R.color.system_neutral1_50
                )
            } else {
                if (isDark) Color.parseColor("#062E6F") else Color.parseColor("#FFFFFF")
            }
            val activeBtnText = if (isDynamic) {
                ContextCompat.getColor(
                    context,
                    if (isDark) android.R.color.system_accent2_100 else android.R.color.system_accent2_900
                )
            } else {
                if (isDark) Color.parseColor("#C2E7FF") else Color.parseColor("#001D35")
            }
            val accentTertiary = if (isDynamic) {
                ContextCompat.getColor(
                    context,
                    if (isDark) android.R.color.system_accent3_200 else android.R.color.system_accent3_600
                )
            } else {
                if (isDark) Color.parseColor("#C4EED0") else Color.parseColor("#146C2E")
            }
            val mutedDot = if (isDynamic) {
                ContextCompat.getColor(
                    context,
                    if (isDark) android.R.color.system_neutral2_400 else android.R.color.system_neutral2_600
                )
            } else {
                if (isDark) Color.parseColor("#8E918F") else Color.parseColor("#747775")
            }
            val errorColor = if (isDark) Color.parseColor("#F2B8B5") else Color.parseColor("#B3261E")

            // Match card surface, logo, and typography to the active theme
            views.setInt(
                R.id.widget_root,
                "setBackgroundResource",
                if (isDark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light
            )
            views.setImageViewResource(
                R.id.widget_logo,
                if (isDark) R.drawable.vmerge_logo_dark else R.drawable.vmerge_logo_light
            )
            views.setTextColor(R.id.widget_title, titleColor)
            views.setTextColor(R.id.widget_status_text, subtitleColor)

            val isTunnelActive = when (connectionState) {
                is VpnConnectionState.Connected -> VpnStateHolder.activeSocksPort.value > 0
                is VpnConnectionState.Connecting,
                is VpnConnectionState.KillSwitchActive -> true
                is VpnConnectionState.Error,
                is VpnConnectionState.Disconnected -> false
            }

            val statusText = when (connectionState) {
                is VpnConnectionState.Connected -> {
                    if (VpnStateHolder.activeSocksPort.value > 0) {
                        connectionState.server.name
                    } else {
                        localizedContext.getString(R.string.widget_state_error)
                    }
                }
                is VpnConnectionState.Connecting ->
                    localizedContext.getString(R.string.widget_state_connecting)
                is VpnConnectionState.KillSwitchActive ->
                    localizedContext.getString(R.string.widget_state_killswitch)
                is VpnConnectionState.Error ->
                    localizedContext.getString(R.string.widget_state_error)
                is VpnConnectionState.Disconnected ->
                    localizedContext.getString(R.string.widget_state_disconnected)
            }

            val dotColor = when (connectionState) {
                is VpnConnectionState.Connected -> {
                    if (VpnStateHolder.activeSocksPort.value > 0) accentPrimary else errorColor
                }
                is VpnConnectionState.Connecting -> accentTertiary
                is VpnConnectionState.KillSwitchActive,
                is VpnConnectionState.Error -> errorColor
                is VpnConnectionState.Disconnected -> mutedDot
            }

            views.setTextViewText(R.id.widget_title, localizedContext.getString(R.string.app_name))
            views.setTextViewText(R.id.widget_status_text, statusText)
            views.setInt(R.id.widget_status_dot, "setColorFilter", dotColor)

            val showPing = connectionState is VpnConnectionState.Connected &&
                VpnStateHolder.activeSocksPort.value > 0 &&
                connectedPing != null
            if (showPing && connectedPing != null) {
                val (pingText, pingColor) = when (connectedPing) {
                    is LatencyResult.Success -> {
                        val color = when {
                            connectedPing.latencyMs < 250L -> accentPrimary
                            connectedPing.latencyMs <= 600L -> accentTertiary
                            else -> errorColor
                        }
                        localizedContext.getString(R.string.widget_ping_ms, connectedPing.latencyMs) to color
                    }
                    is LatencyResult.Testing ->
                        localizedContext.getString(R.string.widget_ping_checking) to subtitleColor
                    is LatencyResult.Timeout ->
                        localizedContext.getString(R.string.widget_ping_timeout) to errorColor
                    is LatencyResult.Idle -> "" to Color.TRANSPARENT
                }
                if (pingText.isNotEmpty()) {
                    views.setViewVisibility(R.id.widget_ping_text, View.VISIBLE)
                    views.setTextViewText(R.id.widget_ping_text, pingText)
                    views.setTextColor(R.id.widget_ping_text, pingColor)
                } else {
                    views.setViewVisibility(R.id.widget_ping_text, View.GONE)
                }
            } else {
                views.setViewVisibility(R.id.widget_ping_text, View.GONE)
            }

            if (isTunnelActive) {
                views.setTextViewText(
                    R.id.widget_toggle_button,
                    localizedContext.getString(R.string.widget_action_disconnect)
                )
                views.setInt(
                    R.id.widget_toggle_button,
                    "setBackgroundResource",
                    if (isDark) R.drawable.widget_btn_active_dark else R.drawable.widget_btn_active_light
                )
                views.setTextColor(R.id.widget_toggle_button, activeBtnText)
            } else {
                views.setTextViewText(
                    R.id.widget_toggle_button,
                    localizedContext.getString(R.string.widget_action_connect)
                )
                views.setInt(
                    R.id.widget_toggle_button,
                    "setBackgroundResource",
                    if (isDark) R.drawable.widget_btn_on_dark else R.drawable.widget_btn_on_light
                )
                views.setTextColor(R.id.widget_toggle_button, onAccentPrimary)
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                REQUEST_CODE_OPEN,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_logo, openPending)
            views.setOnClickPendingIntent(R.id.widget_info_container, openPending)

            val toggleIntent = Intent(context, VpnToggleWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_VPN
            }
            val togglePending = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE_TOGGLE,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_toggle_button, togglePending)

            return views
        }

        private suspend fun renderWidgets(
            context: Context,
            manager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val repo = SubscriptionRepository(context)
            val themeMode = runCatching { repo.themeModeFlow.first() }.getOrDefault(AppThemeMode.SYSTEM)
            val language = runCatching { repo.appLanguageFlow.first() }.getOrDefault(AppLanguage.systemDefault())
            val localizedContext = SubscriptionRepository.createLocalizedContext(context, language)
            val connectionState = VpnStateHolder.connectionState.value
            val views = buildRemoteViews(
                context = context,
                localizedContext = localizedContext,
                themeMode = themeMode,
                connectionState = connectionState,
                connectedPing = resolveConnectedPing(connectionState)
            )
            appWidgetIds.forEach { id ->
                manager.updateAppWidget(id, views)
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                renderWidgets(appContext, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE_VPN -> handleToggleClick(context.applicationContext)
            Intent.ACTION_CONFIGURATION_CHANGED -> updateAll(context.applicationContext)
        }
    }

    private fun handleToggleClick(context: Context) {
        val currentState = VpnStateHolder.connectionState.value
        if (currentState is VpnConnectionState.Connected ||
            currentState is VpnConnectionState.Connecting ||
            currentState is VpnConnectionState.KillSwitchActive
        ) {
            runCatching {
                context.startService(VpnTunnelService.createDisconnectIntent(context, reason = "widget"))
            }
            updateAll(context)
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = SubscriptionRepository(context)
                val lang = runCatching { repo.appLanguageFlow.first() }.getOrDefault(AppLanguage.systemDefault())
                val pinHash = runCatching { repo.pinHashFlow.first() }.getOrNull()
                val needsPin = PinSecurityManager.isPinConfigured(pinHash)
                val connectivityIssue = NetworkStatusHelper.checkConnectivity(context)
                val needsVpnConsent = VpnService.prepare(context) != null
                val targetServer = resolveQuickConnectServer(repo, lang)
                val routingPrefs = runCatching { repo.vpnRoutingFlow.first() }.getOrNull()
                val missingSelectedApps = routingPrefs?.mode == VpnAppRoutingMode.SELECTED_APPS &&
                    routingPrefs.allowedPackages.isEmpty()

                if (needsPin || connectivityIssue != ConnectivityIssue.NONE || needsVpnConsent ||
                    targetServer == null || missingSelectedApps
                ) {
                    val launchIntent = MainActivity.createTileConnectIntent(context).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    runCatching { context.startActivity(launchIntent) }
                } else {
                    ContextCompat.startForegroundService(
                        context,
                        VpnTunnelService.createConnectIntent(
                            context = context,
                            server = targetServer
                        )
                    )
                }
                updateAll(context)
            } finally {
                pendingResult.finish()
            }
        }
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
}
