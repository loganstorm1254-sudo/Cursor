package com.s23debug.menu

import java.util.Locale

object DiagFormat {
    private val propLine = Regex("""\[(.*?)]: \[(.*?)]""")

    /** ro.build.version.oneui is major*10000 + minor*100 + patch (60100 = 6.1). */
    fun oneUi(raw: String?): String {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty() || v == "—") return "—"
        val n = v.toIntOrNull()
        if (n == null) return if (v.any { it.isDigit() }) v else "—"
        if (n <= 0) return "—"
        val major = n / 10000
        val minor = (n / 100) % 100
        val patch = n % 100
        return if (patch == 0) "$major.$minor" else "$major.$minor.$patch"
    }

    fun deviceLabel(model: String, device: String): String {
        val m = model.trim().uppercase(Locale.US)
        val d = device.trim().lowercase(Locale.US)
        return when {
            m.startsWith("SM-S918") || d.startsWith("dm3q") -> "Galaxy S23 Ultra"
            model.isNotBlank() -> model.trim()
            device.isNotBlank() -> device.trim()
            else -> "Android device"
        }
    }

    fun parseGetprop(text: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (line in text.lineSequence()) {
            val match = propLine.matchEntire(line.trim()) ?: continue
            map[match.groupValues[1]] = match.groupValues[2]
        }
        return map
    }

    fun prop(map: Map<String, String>, vararg keys: String): String {
        for (key in keys) {
            val value = map[key]?.trim().orEmpty()
            if (value.isNotEmpty() && !value.equals("unknown", ignoreCase = true)) return value
        }
        return "—"
    }

    fun bytes(n: Long): String {
        if (n < 0) return "—"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = n.toDouble()
        var index = 0
        while (value >= 1024 && index < units.lastIndex) {
            value /= 1024.0
            index++
        }
        return if (index == 0) {
            "$n B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[index])
        }
    }

    fun uptime(ms: Long): String {
        if (ms < 0) return "—"
        val totalMinutes = ms / 60000
        val days = totalMinutes / (60 * 24)
        val hours = (totalMinutes / 60) % 24
        val minutes = totalMinutes % 60
        return when {
            days > 0 -> "${days}d ${hours}h ${minutes}m"
            hours > 0 -> "${hours}h ${minutes}m"
            else -> "${minutes}m"
        }
    }

    fun warranty(raw: String): String = when (raw.trim()) {
        "0" -> "0 (intact)"
        "1" -> "1 (tripped)"
        "", "—" -> "—"
        else -> raw.trim()
    }

    fun lockBit(raw: String): String = when (raw.trim()) {
        "0" -> "0 (unlocked)"
        "1" -> "1 (locked)"
        "", "—" -> "—"
        else -> raw.trim()
    }

    fun serial(raw: String): String {
        val value = raw.trim()
        return if (value.isEmpty() || value == "—" || value.equals("unknown", ignoreCase = true)) {
            "Hidden by Android"
        } else {
            value
        }
    }

    fun cleanSsid(raw: String?): String {
        val value = raw?.trim()?.trim('"').orEmpty()
        return if (value.isBlank() || value.equals("<unknown ssid>", ignoreCase = true) || value == "0x") {
            "—"
        } else {
            value
        }
    }

    /** BatteryManager reports microamps on Samsung and milliamps on some other builds. */
    fun currentMa(raw: Int): String {
        if (raw == Int.MIN_VALUE) return "—"
        val ma = if (kotlin.math.abs(raw) > 20_000) raw / 1000.0 else raw.toDouble()
        return String.format(Locale.US, "%.0f mA", ma)
    }

    fun volts(millivolts: Int): String {
        if (millivolts <= 0) return "—"
        return String.format(Locale.US, "%.2f V", millivolts / 1000.0)
    }

    fun celsiusFromTenths(tenths: Int): String {
        if (tenths == Int.MIN_VALUE) return "—"
        return String.format(Locale.US, "%.1f °C", tenths / 10.0)
    }
}
