package com.s23debug.menu

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

object Shortcuts {
    fun open(context: Context, id: ActionId): Boolean {
        return intents(context, id).any { start(context, it) }
    }

    private fun intents(context: Context, id: ActionId): List<Intent> = when (id) {
        ActionId.DEV_OPTIONS -> listOf(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        ActionId.RUNNING_SERVICES -> listOf(
            component("com.android.settings", "com.android.settings.Settings\$RunningServicesActivity"),
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        )
        ActionId.ABOUT -> listOf(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
        ActionId.BATTERY -> listOf(
            Intent("android.intent.action.POWER_USAGE_SUMMARY"),
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
        )
        ActionId.APPS -> listOf(Intent(Settings.ACTION_APPLICATION_SETTINGS))
        ActionId.STORAGE -> listOf(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        ActionId.DISPLAY -> listOf(Intent(Settings.ACTION_DISPLAY_SETTINGS))
        ActionId.SOUND -> listOf(Intent(Settings.ACTION_SOUND_SETTINGS))
        ActionId.WIFI -> listOf(Intent(Settings.ACTION_WIFI_SETTINGS))
        ActionId.BLUETOOTH -> listOf(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        ActionId.MOBILE -> listOf(
            Intent("android.settings.NETWORK_OPERATOR_SETTINGS"),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
        )
        ActionId.DATA_USAGE -> listOf(Intent("android.settings.DATA_USAGE_SETTINGS"))
        ActionId.DATE -> listOf(Intent(Settings.ACTION_DATE_SETTINGS))
        ActionId.LOCALE -> listOf(Intent(Settings.ACTION_LOCALE_SETTINGS))
        ActionId.SECURITY -> listOf(Intent(Settings.ACTION_SECURITY_SETTINGS))
        ActionId.NOTIFICATION_SETTINGS -> listOf(
            Intent("android.settings.NOTIFICATION_SETTINGS"),
            Intent("android.settings.ALL_APPS_NOTIFICATION_SETTINGS"),
        )
        ActionId.DEVICE_CARE -> listOf(
            component(
                "com.samsung.android.lool",
                "com.samsung.android.sm.ui.dashboard.SmartManagerDashBoardActivity",
            ),
            component(
                "com.samsung.android.sm.devicesecurity",
                "com.samsung.android.sm.ui.security.SecurityActivity",
            ),
        )
        ActionId.SYSTEM_UPDATE -> listOf(
            component(
                "com.samsung.android.softwareupdate",
                "com.samsung.android.softwareupdate.SoftwareUpdateActivity",
            ),
            component("com.wssyncmldm", "com.samsung.android.fota.SoftwareUpdateActivity"),
            Intent("android.settings.SYSTEM_UPDATE_SETTINGS"),
        )
        ActionId.RESET_PAGE -> listOf(
            component("com.android.settings", "com.android.settings.Settings\$ResetDashboardActivity"),
            Intent("android.settings.BACKUP_AND_RESET_SETTINGS"),
        )
        ActionId.THIS_APP -> listOf(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ),
        )
        else -> emptyList()
    }

    private fun component(pkg: String, cls: String): Intent {
        return Intent().setComponent(ComponentName(pkg, cls))
    }

    private fun start(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
