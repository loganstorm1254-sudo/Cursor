package com.s23debug.menu

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.hardware.Sensor
import android.hardware.SensorManager
import android.telephony.TelephonyManager
import android.view.WindowManager
import androidx.core.content.ContextCompat
import java.io.File
import java.net.Inet6Address
import java.net.NetworkInterface
import java.text.DateFormat
import java.util.Date

data class Snapshot(
    val info: List<Pair<String, String>>,
    val report: String,
    val props: String,
    val root: Boolean,
)

object DeviceInfo {
    fun collect(context: Context): Snapshot {
        val ctx = context.applicationContext
        val propResult = Shell.run("getprop", asRoot = false, timeoutMs = 5000)
        val props = DiagFormat.parseGetprop(propResult.out)
        fun p(vararg keys: String) = DiagFormat.prop(props, *keys)

        val model = Build.MODEL.orEmpty()
        val device = Build.DEVICE.orEmpty()
        val phone = DiagFormat.deviceLabel(model, device)
        val phoneLine = when {
            model.isBlank() -> phone
            phone == model -> model
            else -> "$phone · $model"
        }
        val root = Shell.hasRoot(force = true)
        val rows = mutableListOf<Pair<String, String>>()
        fun add(label: String, value: String) {
            rows += label to value.ifBlank { "—" }
        }
        fun addCatch(label: String, block: () -> String) {
            val value = runCatching(block).getOrElse { "—" }
            add(label, value)
        }

        add("Phone", phoneLine)
        add(
            "Product",
            listOf(Build.PRODUCT, Build.DEVICE, Build.BOARD)
                .filter { !it.isNullOrBlank() }
                .joinToString(" · ")
                .ifBlank { "—" },
        )
        add("Android", "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        add("One UI", DiagFormat.oneUi(p("ro.build.version.oneui")))
        add("Security patch", Build.VERSION.SECURITY_PATCH.orEmpty().ifBlank { "—" })
        add("Build", Build.DISPLAY.orEmpty().ifBlank { "—" })
        add("Built", DateFormat.getDateTimeInstance().format(Date(Build.TIME)))
        add("Fingerprint", Build.FINGERPRINT.orEmpty().ifBlank { "—" })
        add("Bootloader", Build.BOOTLOADER.orEmpty().ifBlank { "—" })
        add("Baseband", runCatching { Build.getRadioVersion() }.getOrNull().orEmpty().ifBlank { "—" })
        add("PDA", p("ro.build.PDA", "ro.build.version.incremental"))
        add("CSC", p("ro.csc.sales_code", "ril.official_cscver"))
        add("Country", p("ro.csc.country_code", "ro.csc.countryiso_code"))
        add("Serial", DiagFormat.serial(p("ro.serialno", "ro.boot.serialno")))
        addCatch("Chipset") {
            val soc = listOf(p("ro.soc.manufacturer"), p("ro.soc.model"))
                .filter { it != "—" }
                .joinToString(" ")
            val platform = p("ro.board.platform", "ro.hardware.chipname", "ro.hardware")
            listOf(soc, platform).filter { it.isNotBlank() && it != "—" }.joinToString(" · ").ifBlank { "—" }
        }
        addCatch("CPU") { cpuLine() }
        add("Kernel", System.getProperty("os.version").orEmpty().ifBlank { "—" })
        add("ABI", Build.SUPPORTED_ABIS.joinToString().ifBlank { "—" })
        add(
            "Knox",
            DiagFormat.warranty(p("ro.boot.warranty_bit", "ro.warranty_bit", "ro.vendor.boot.warranty_bit")),
        )
        add("Boot lock", DiagFormat.lockBit(p("ro.boot.flash.locked")))
        add("Verified boot", p("ro.boot.verifiedbootstate", "ro.boot.vbmeta.device_state"))
        addCatch("SELinux") {
            val live = Shell.run("getenforce", asRoot = false, timeoutMs = 2000).out.trim()
            live.ifBlank { p("ro.boot.selinux") }
        }
        add("Root", if (root) "yes (uid 0)" else "no")
        addCatch("RAM") { ram(ctx) }
        addCatch("Storage") { storage() }
        addCatch("Uptime") { DiagFormat.uptime(SystemClock.elapsedRealtime()) }
        addBattery(ctx, rows)
        addCatch("Panel") { panel(ctx) }
        addCatch("Refresh setting") { refreshSetting(ctx) }
        addCatch("S Pen") { if (hasSpen(ctx)) "yes" else "no" }
        addCatch("Network") { network(ctx) }
        addCatch("Wi-Fi") { wifi(ctx) }
        addCatch("Addresses") { addresses() }
        addCarrier(ctx, rows)
        addCatch("Sensors") {
            val count = ctx.getSystemService(SensorManager::class.java)
                ?.getSensorList(Sensor.TYPE_ALL)
                ?.size
                ?: 0
            if (count == 0) "—" else count.toString()
        }
        add("Play services", packageVersion(ctx, "com.google.android.gms"))
        add("S23 Debug", packageVersion(ctx, ctx.packageName))

        val report = rows.joinToString("\n") { "${it.first}: ${it.second}" }
        return Snapshot(rows, report, propResult.out, root)
    }

    private fun addBattery(ctx: Context, rows: MutableList<Pair<String, String>>) {
        val sticky = try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(null, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                ctx.registerReceiver(null, filter)
            }
        } catch (_: Exception) {
            null
        }
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = when {
            level >= 0 && scale > 0 -> (level * 100) / scale
            else -> bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        }
        val status = battStatus(sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1)
        rows += "Battery" to if (pct >= 0) "$pct% · $status" else status
        val temp = DiagFormat.celsiusFromTenths(
            sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE,
        )
        val volts = DiagFormat.volts(sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1)
        val plug = plugged(sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0)
        rows += "Power" to "$plug · $temp · $volts"
        val current = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        rows += "Current" to DiagFormat.currentMa(current)
        rows += "Health" to health(sticky?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1)
        if (Build.VERSION.SDK_INT >= 34 && sticky != null) {
            val cycles = sticky.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
            if (cycles > 0) rows += "Charge cycles" to cycles.toString()
        }
    }

    private fun ram(ctx: Context): String {
        val info = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
        if (info.totalMem <= 0) return "—"
        return "${DiagFormat.bytes(info.availMem)} free · ${DiagFormat.bytes(info.totalMem)} total"
    }

    private fun storage(): String {
        val stat = StatFs(Environment.getDataDirectory().absolutePath)
        val total = stat.totalBytes
        val free = stat.availableBytes
        if (total <= 0) return "—"
        return "${DiagFormat.bytes(total - free)} used · ${DiagFormat.bytes(free)} free · ${DiagFormat.bytes(total)} total"
    }

    private fun panel(ctx: Context): String {
        val wm = ctx.getSystemService(WindowManager::class.java) ?: return "—"
        val size = if (Build.VERSION.SDK_INT >= 30) {
            val bounds = wm.maximumWindowMetrics.bounds
            "${bounds.width()} × ${bounds.height()}"
        } else {
            @Suppress("DEPRECATION")
            val point = android.graphics.Point()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(point)
            "${point.x} × ${point.y}"
        }
        @Suppress("DEPRECATION")
        val display = wm.defaultDisplay
        val current = display.refreshRate.toInt()
        val modes = display.supportedModes
            .map { it.refreshRate.toInt() }
            .distinct()
            .sorted()
            .joinToString(", ")
        val dpi = ctx.resources.displayMetrics.densityDpi
        val modeText = if (modes.isBlank()) "$current Hz" else "$current Hz · $modes"
        return "$size · $dpi dpi · $modeText"
    }

    private fun refreshSetting(ctx: Context): String {
        val resolver = ctx.contentResolver
        val min = android.provider.Settings.System.getInt(resolver, "min_refresh_rate", -1)
        val peak = android.provider.Settings.System.getInt(resolver, "peak_refresh_rate", -1)
        return if (min >= 0 && peak >= 0) "$min–$peak Hz" else "—"
    }

    private fun hasSpen(ctx: Context): Boolean {
        val pm = ctx.packageManager
        return listOf(
            "com.sec.feature.spen_usp",
            "com.samsung.feature.spen_usp",
            "com.sec.feature.spen",
        ).any { runCatching { pm.hasSystemFeature(it) }.getOrDefault(false) }
    }

    private fun network(ctx: Context): String {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return "—"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Offline"
        val parts = mutableListOf<String>()
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) parts += "Wi-Fi"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) parts += "Cellular"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) parts += "Ethernet"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) parts += "VPN"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) parts += "Bluetooth"
        val down = caps.linkDownstreamBandwidthKbps
        val up = caps.linkUpstreamBandwidthKbps
        if (down > 0 || up > 0) parts += "${down / 1000}↓/${up / 1000}↑ Mbps"
        return parts.joinToString(" · ").ifBlank { "Connected" }
    }

    @Suppress("DEPRECATION")
    private fun wifi(ctx: Context): String {
        val wifi = ctx.getSystemService(WifiManager::class.java) ?: return "—"
        return DiagFormat.cleanSsid(wifi.connectionInfo?.ssid)
    }

    private fun addresses(): String {
        return try {
            val lines = mutableListOf<String>()
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return "—"
            for (ni in ifaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (addr in ni.inetAddresses) {
                    if (addr.isLoopbackAddress || addr is Inet6Address && addr.isLinkLocalAddress) continue
                    val host = addr.hostAddress?.substringBefore('%') ?: continue
                    if (host.startsWith("fe80")) continue
                    lines += "${ni.displayName}: $host"
                    if (lines.size >= 6) return lines.joinToString("\n")
                }
            }
            lines.joinToString("\n").ifBlank { "—" }
        } catch (_: Exception) {
            "—"
        }
    }

    private fun addCarrier(ctx: Context, rows: MutableList<Pair<String, String>>) {
        val granted = ContextCompat.checkSelfPermission(
            ctx,
            android.Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            rows += "Carrier" to "Hidden — use Carrier details"
            return
        }
        val tm = ctx.getSystemService(TelephonyManager::class.java)
        if (tm == null) {
            rows += "Carrier" to "—"
            return
        }
        val name = runCatching { tm.networkOperatorName }.getOrNull().orEmpty().ifBlank { "—" }
        val type = runCatching { networkType(tm.dataNetworkType) }.getOrDefault("—")
        val sim = runCatching { simState(tm.simState) }.getOrDefault("—")
        rows += "Carrier" to name
        rows += "Mobile network" to type
        rows += "SIM" to sim
    }

    private fun networkType(type: Int): String {
        if (Build.VERSION.SDK_INT >= 29 && type == TelephonyManager.NETWORK_TYPE_NR) return "5G"
        return when (type) {
            TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
            TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_UMTS,
            -> "3G"
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_GPRS,
            -> "2G"
            TelephonyManager.NETWORK_TYPE_UNKNOWN -> "Unknown"
            else -> "Other ($type)"
        }
    }

    private fun simState(state: Int): String = when (state) {
        TelephonyManager.SIM_STATE_READY -> "Ready"
        TelephonyManager.SIM_STATE_ABSENT -> "Absent"
        TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN required"
        TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PUK required"
        TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "Network locked"
        else -> "Unknown"
    }

    private fun packageVersion(ctx: Context, pkg: String): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= 33) {
                ctx.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(pkg, 0)
            }
            info.versionName ?: "—"
        } catch (_: Exception) {
            "—"
        }
    }

    private fun cpuLine(): String {
        val text = try {
            File("/proc/cpuinfo").readText()
        } catch (_: Exception) {
            return "—"
        }
        val hardware = text.lineSequence()
            .firstOrNull { it.startsWith("Hardware") }
            ?.substringAfter(':')
            ?.trim()
            .orEmpty()
        val cores = text.lineSequence().count { it.startsWith("processor") }
        return listOfNotNull(
            if (cores > 0) "$cores cores" else null,
            hardware.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { "—" }
    }

    private fun battStatus(code: Int): String = when (code) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
        BatteryManager.BATTERY_STATUS_FULL -> "Full"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
        else -> "Unknown"
    }

    private fun health(code: Int): String = when (code) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failed"
        BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
        else -> "Unknown"
    }

    private fun plugged(code: Int): String = when (code) {
        BatteryManager.BATTERY_PLUGGED_AC -> "AC"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
        0 -> "Unplugged"
        else -> "Other"
    }
}
