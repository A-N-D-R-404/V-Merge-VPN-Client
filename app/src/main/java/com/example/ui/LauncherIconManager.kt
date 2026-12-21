package com.example.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.model.AppThemeMode

/**
 * Switches the active launcher activity-alias so the home screen icon follows
 * the user's selected theme (Light, Dark, or System day/night qualifiers).
 */
object LauncherIconManager {

    private const val ALIAS_SYSTEM = "com.example.MainActivityAliasSystem"
    private const val ALIAS_LIGHT = "com.example.MainActivityAliasLight"
    private const val ALIAS_DARK = "com.example.MainActivityAliasDark"

    fun applyForTheme(context: Context, mode: AppThemeMode) {
        val targetAlias = when (mode) {
            AppThemeMode.SYSTEM -> ALIAS_SYSTEM
            AppThemeMode.LIGHT -> ALIAS_LIGHT
            AppThemeMode.DARK -> ALIAS_DARK
        }
        val pm = context.packageManager
        val allAliases = listOf(ALIAS_SYSTEM, ALIAS_LIGHT, ALIAS_DARK)

        runCatching {
            val targetComponent = ComponentName(context.packageName, targetAlias)
            val alreadyTargetEnabled = isEffectivelyEnabled(
                pm = pm,
                component = targetComponent,
                defaultEnabled = targetAlias == ALIAS_SYSTEM
            )
            val othersDisabled = allAliases.filter { it != targetAlias }.all { alias ->
                !isEffectivelyEnabled(
                    pm = pm,
                    component = ComponentName(context.packageName, alias),
                    defaultEnabled = alias == ALIAS_SYSTEM
                )
            }
            if (alreadyTargetEnabled && othersDisabled) return

            // Enable the target first so the launcher never sees zero active entries.
            pm.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            allAliases.filter { it != targetAlias }.forEach { alias ->
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, alias),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }

    private fun isEffectivelyEnabled(
        pm: PackageManager,
        component: ComponentName,
        defaultEnabled: Boolean
    ): Boolean {
        return when (pm.getComponentEnabledSetting(component)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> defaultEnabled
        }
    }
}
