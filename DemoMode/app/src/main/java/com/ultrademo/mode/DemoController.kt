package com.ultrademo.mode

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Forces Android System UI Demo Mode on any device, including Galaxy S23 Ultra.
 * Other “demo mode” apps often refuse Samsung / One UI — this one does not.
 */
object DemoController {
    const val PACKAGE_ID = "com.ultrademo.mode"
    const val ADB_GRANT =
        "adb shell pm grant $PACKAGE_ID android.permission.WRITE_SECURE_SETTINGS"

    fun deviceLabel(): String {
        val manu = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        return "$manu $model · Android ${Build.VERSION.RELEASE}"
    }

    fun isSamsungS23Family(): Boolean {
        val m = Build.MODEL.uppercase()
        return m.contains("S23") || m.contains("SM-S918") || m.contains("SM-S916") ||
            m.contains("SM-S911") || m.contains("SM-S91")
    }

    fun hasSecureWrite(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun enableAllowedFlag(context: Context) {
        Settings.Global.putInt(context.contentResolver, "sysui_demo_allowed", 1)
    }

    fun isAllowed(context: Context): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, "sysui_demo_allowed", 0) == 1
        } catch (_: Exception) {
            false
        }
    }

    private fun broadcast(context: Context, command: String, extras: Map<String, String> = emptyMap()) {
        val intent = Intent("com.android.systemui.demo").apply {
            putExtra("command", command)
            extras.forEach { (k, v) -> putExtra(k, v) }
        }
        context.sendBroadcast(intent)
    }

    fun enter(
        context: Context,
        clockHhmm: String = "1000",
        batteryPercent: Int = 100,
        hideNotifications: Boolean = true,
    ) {
        enableAllowedFlag(context)
        broadcast(context, "enter")
        applyLook(context, clockHhmm, batteryPercent, hideNotifications)
    }

    fun applyLook(
        context: Context,
        clockHhmm: String,
        batteryPercent: Int,
        hideNotifications: Boolean,
    ) {
        val clock = clockHhmm.filter { it.isDigit() }.padStart(4, '0').take(4)
        val level = batteryPercent.coerceIn(0, 100).toString()

        broadcast(context, "clock", mapOf("hhmm" to clock))
        broadcast(
            context,
            "network",
            mapOf(
                "wifi" to "show",
                "level" to "4",
                "fully" to "true",
                "mobile" to "show",
                "datatype" to "lte",
                "sims" to "1",
            ),
        )
        broadcast(
            context,
            "battery",
            mapOf(
                "level" to level,
                "plugged" to "false",
            ),
        )
        broadcast(
            context,
            "notifications",
            mapOf("visible" to if (hideNotifications) "false" else "true"),
        )
        broadcast(context, "bars", mapOf("mode" to "opaque"))
    }

    fun exit(context: Context) {
        broadcast(context, "exit")
    }
}
