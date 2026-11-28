package com.s23debug.menu

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri

object SamsungMenus {
    private data class Target(val pkg: String, val cls: String)
    private data class Spec(val title: String, val dial: String, val components: List<Target>)

    private val specs: Map<ActionId, Spec> = mapOf(
        ActionId.HW_TEST to Spec(
            "Hardware test",
            "*#0*#",
            listOf(
                Target("com.sec.android.app.hwmoduletest", "com.sec.android.app.hwmoduletest.HwModuleTest"),
                Target("com.sec.android.app.hwmoduletest", "com.sec.android.app.hwmoduletest.HwModuleTestActivity"),
            ),
        ),
        ActionId.TEST_MENU to Spec(
            "Testing menu",
            "*#*#4636#*#*",
            listOf(
                Target("com.android.settings", "com.android.settings.RadioInfo"),
                Target("com.android.settings", "com.android.settings.Settings\$TestingSettingsActivity"),
            ),
        ),
        ActionId.SERVICE_MODE to Spec(
            "Service mode",
            "*#0011#",
            listOf(
                Target("com.sec.android.RilServiceModeApp", "com.sec.android.RilServiceModeApp.ServiceModeApp"),
                Target("com.sec.android.app.servicemodeapp", "com.sec.android.app.servicemodeapp.ServiceModeApp"),
            ),
        ),
        ActionId.USB to Spec(
            "USB settings",
            "*#0808#",
            listOf(
                Target("com.sec.usbsettings", "com.sec.usbsettings.UsbSettings"),
                Target("com.sec.usbsettings", "com.sec.usbsettings.USBSettings"),
            ),
        ),
        ActionId.VERSION to Spec(
            "Software version",
            "*#1234#",
            listOf(
                Target("com.sec.android.app.servicemodeapp", "com.sec.android.app.servicemodeapp.VersionInfo"),
            ),
        ),
        ActionId.BATTERY_MENU to Spec(
            "Battery status",
            "*#0228#",
            listOf(
                Target("com.sec.android.app.batterystatus", "com.sec.android.app.batterystatus.BatteryStatus"),
                Target("com.sec.android.app.hwmoduletest", "com.sec.android.app.hwmoduletest.BatteryInfo"),
            ),
        ),
        ActionId.SYSDUMP to Spec(
            "SysDump",
            "*#9900#",
            listOf(
                Target("com.sec.android.app.servicemodeapp", "com.sec.android.app.servicemodeapp.SysDump"),
            ),
        ),
        ActionId.TOUCH to Spec(
            "Touch firmware",
            "*#2663#",
            listOf(
                Target("com.sec.factory", "com.sec.factory.TouchScreenTest"),
                Target("com.sec.android.app.touchtest", "com.sec.android.app.touchtest.TouchTest"),
            ),
        ),
        ActionId.CAMERA to Spec(
            "Camera firmware",
            "*#34971539#",
            listOf(
                Target("com.sec.factory.camera", "com.sec.factory.camera.CameraFirmware"),
                Target("com.sec.android.app.factorycamera", "com.sec.android.app.factorycamera.CameraFirmware"),
            ),
        ),
        ActionId.AUDIO to Spec(
            "Audio loopback",
            "*#0283#",
            listOf(
                Target("com.sec.android.app.audioloopback", "com.sec.android.app.audioloopback.AudioLoopback"),
            ),
        ),
        ActionId.WIFI_INFO to Spec(
            "Wi-Fi info",
            "*#*#232338#*#*",
            listOf(
                Target("com.android.settings", "com.android.settings.wifi.WifiStatusTest"),
            ),
        ),
    )

    fun open(context: Context, id: ActionId): String {
        val spec = specs[id] ?: return "Not a service menu."
        for (target in spec.components) {
            val intent = Intent()
                .setComponent(ComponentName(target.pkg, target.cls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (start(context, intent)) return "Opened ${spec.title}."
        }
        val dial = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", spec.dial, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (start(context, dial)) {
            "Dialer opened with ${spec.dial}. Tap call."
        } else {
            "This menu isn't on this software build."
        }
    }

    private fun start(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
