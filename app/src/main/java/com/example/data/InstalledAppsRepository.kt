package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?
)

class InstalledAppsRepository(private val context: Context) {

    suspend fun loadInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPackage = context.packageName
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val resolveInfos = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
        }.getOrDefault(emptyList())

        val appsByPackage = LinkedHashMap<String, InstalledAppInfo>()
        for (resolveInfo in resolveInfos) {
            val activityInfo = resolveInfo.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg == selfPackage || appsByPackage.containsKey(pkg)) continue

            val label = runCatching {
                resolveInfo.loadLabel(pm).toString().trim()
            }.getOrDefault(pkg).ifBlank { pkg }

            val icon = runCatching { resolveInfo.loadIcon(pm) }.getOrNull()
            appsByPackage[pkg] = InstalledAppInfo(
                packageName = pkg,
                label = label,
                icon = icon
            )
        }

        appsByPackage.values.sortedBy { it.label.lowercase(Locale.ROOT) }
    }
}