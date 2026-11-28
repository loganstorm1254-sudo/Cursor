package com.s23debug.menu

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

object SecureToggles {
    sealed class WriteResult {
        data object Ok : WriteResult()
        data object NeedsSecureGrant : WriteResult()
        data object NeedsSystemGrant : WriteResult()
        data class Failed(val message: String) : WriteResult()
    }

    fun canWriteSecure(context: Context): Boolean {
        return context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun read(context: Context): ToggleState {
        val resolver = context.contentResolver
        fun sys(key: String) = Settings.System.getInt(resolver, key, 0) == 1
        fun glob(key: String) = Settings.Global.getInt(resolver, key, 0) == 1
        return ToggleState(
            showTouches = sys("show_touches"),
            pointer = sys("pointer_location"),
            stayAwake = Settings.Global.getInt(resolver, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) != 0,
            alwaysFinish = glob(Settings.Global.ALWAYS_FINISH_ACTIVITIES),
            adb = glob(Settings.Global.ADB_ENABLED),
            adbWifi = glob("adb_wifi_enabled"),
            layoutBounds = glob("debug_layout"),
            canWriteSettings = Settings.System.canWrite(context),
            canWriteSecure = canWriteSecure(context),
            a11y = DebugAccessibilityService.enabled(context),
        )
    }

    fun refreshRate(context: Context, min: Int, peak: Int): WriteResult {
        if (!Settings.System.canWrite(context)) return WriteResult.NeedsSystemGrant
        val resolver = context.contentResolver
        return try {
            val minOk = Settings.System.putInt(resolver, "min_refresh_rate", min)
            val peakOk = Settings.System.putInt(resolver, "peak_refresh_rate", peak)
            if (minOk && peakOk) WriteResult.Ok else WriteResult.Failed("This build did not accept the refresh-rate setting.")
        } catch (_: SecurityException) {
            WriteResult.NeedsSystemGrant
        }
    }

    fun putGlobal(context: Context, key: String, value: Int): WriteResult {
        return put(context, secure = true) {
            Settings.Global.putInt(context.contentResolver, key, value)
        }
    }

    fun putGlobalString(context: Context, key: String, value: String): WriteResult {
        return put(context, secure = true) {
            Settings.Global.putString(context.contentResolver, key, value)
        }
    }

    fun putSystem(context: Context, key: String, value: Int): WriteResult {
        return put(context, secure = false) {
            Settings.System.putInt(context.contentResolver, key, value)
        }
    }

    private fun put(context: Context, secure: Boolean, write: () -> Boolean): WriteResult {
        if (secure && !canWriteSecure(context)) return WriteResult.NeedsSecureGrant
        if (!secure && !Settings.System.canWrite(context)) return WriteResult.NeedsSystemGrant
        return try {
            if (write()) WriteResult.Ok else WriteResult.Failed("Settings did not save.")
        } catch (_: SecurityException) {
            if (secure) WriteResult.NeedsSecureGrant else WriteResult.NeedsSystemGrant
        }
    }
}
