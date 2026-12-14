package com.onehome.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

class AppCatalog(private val context: Context) {
    private val pm: PackageManager = context.packageManager

    fun load(): List<LaunchApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNull { info ->
                val activity = info.activityInfo ?: return@mapNotNull null
                if (activity.packageName == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { activity.packageName }
                LaunchApp(activity.packageName, activity.name, label)
            }
            .distinctBy { it.key }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    fun icon(app: LaunchApp): Drawable {
        return try {
            pm.getActivityIcon(android.content.ComponentName(app.packageName, app.className))
        } catch (_: Exception) {
            pm.defaultActivityIcon
        }
    }

    fun resolve(key: String, apps: List<LaunchApp>): LaunchApp? = apps.firstOrNull { it.key == key }
}
