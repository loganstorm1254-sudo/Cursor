package com.s23debug.menu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagFormatTest {
    @Test
    fun oneUiDecodesSamsungInteger() {
        assertEquals("—", DiagFormat.oneUi(null))
        assertEquals("—", DiagFormat.oneUi(""))
        assertEquals("—", DiagFormat.oneUi("0"))
        assertEquals("—", DiagFormat.oneUi("nope"))
        assertEquals("6.1", DiagFormat.oneUi("60100"))
        assertEquals("5.1.1", DiagFormat.oneUi("50101"))
        assertEquals("6.0", DiagFormat.oneUi("60000"))
        assertEquals("6.1", DiagFormat.oneUi("6.1"))
    }

    @Test
    fun deviceLabelRecognizesS23Ultra() {
        assertEquals("Galaxy S23 Ultra", DiagFormat.deviceLabel("SM-S918B", "dm3q"))
        assertEquals("Galaxy S23 Ultra", DiagFormat.deviceLabel("sm-s918u", "other"))
        assertEquals("Galaxy S23 Ultra", DiagFormat.deviceLabel("", "dm3qxxx"))
        assertEquals("Pixel 8", DiagFormat.deviceLabel("Pixel 8", "shiba"))
        assertEquals("Android device", DiagFormat.deviceLabel(" ", ""))
    }

    @Test
    fun parseGetpropSkipsJunkAndBlankValues() {
        val text = """
            [ro.build.version.oneui]: [60100]
            [ro.boot.warranty_bit]: [0]
            [ro.serialno]: [unknown]
            junk
            [empty]: []
        """.trimIndent()
        val map = DiagFormat.parseGetprop(text)
        assertEquals("60100", map["ro.build.version.oneui"])
        assertEquals("0", DiagFormat.prop(map, "missing", "ro.boot.warranty_bit"))
        assertEquals("—", DiagFormat.prop(map, "ro.serialno", "empty"))
    }

    @Test
    fun bytesUptimeAndBatteryFormatting() {
        assertEquals("0 B", DiagFormat.bytes(0))
        assertEquals("1.5 KB", DiagFormat.bytes(1536))
        assertEquals("5.0 GB", DiagFormat.bytes(5L * 1024 * 1024 * 1024))
        assertEquals("—", DiagFormat.bytes(-1))
        assertEquals("2d 3h 4m", DiagFormat.uptime((((2 * 24 + 3) * 60 + 4) * 60_000L)))
        assertEquals("45m", DiagFormat.uptime(45 * 60_000L))
        assertEquals("-350 mA", DiagFormat.currentMa(-350_000))
        assertEquals("500 mA", DiagFormat.currentMa(500))
        assertEquals("—", DiagFormat.currentMa(Int.MIN_VALUE))
        assertEquals("4.31 V", DiagFormat.volts(4310))
        assertEquals("37.1 °C", DiagFormat.celsiusFromTenths(371))
    }

    @Test
    fun knoxLockSerialAndSsid() {
        assertEquals("0 (intact)", DiagFormat.warranty("0"))
        assertEquals("1 (tripped)", DiagFormat.warranty("1"))
        assertEquals("1 (locked)", DiagFormat.lockBit("1"))
        assertEquals("0 (unlocked)", DiagFormat.lockBit("0"))
        assertEquals("Hidden by Android", DiagFormat.serial("unknown"))
        assertEquals("R5CT", DiagFormat.serial("R5CT"))
        assertEquals("—", DiagFormat.cleanSsid("<unknown ssid>"))
        assertEquals("Home", DiagFormat.cleanSsid("\"Home\""))
    }

    @Test
    fun downloadModeCommandAndMenuOrder() {
        assertEquals("reboot download", PowerOp.from(ActionId.DOWNLOAD)!!.command)
        assertEquals("reboot recovery", PowerOp.from(ActionId.RECOVERY)!!.command)
        assertEquals("reboot -p", PowerOp.from(ActionId.POWER_OFF)!!.command)
        val entries = MenuCatalog.build(emptyList(), ToggleState.defaults(), root = false)
        assertEquals("Power", (entries.first() as Entry.Section).title)
        assertTrue(entries.filterIsInstance<Entry.Action>().any { it.id == ActionId.DOWNLOAD })
        assertTrue(entries.filterIsInstance<Entry.Action>().any { it.id == ActionId.HW_TEST })
        assertTrue(entries.filterIsInstance<Entry.Action>().any { it.id == ActionId.ENABLE_A11Y })
        val rooted = MenuCatalog.build(emptyList(), ToggleState.defaults().copy(a11y = true), root = true)
        assertFalse(rooted.filterIsInstance<Entry.Action>().any { it.id == ActionId.ENABLE_A11Y })
        val reboot = rooted.filterIsInstance<Entry.Action>().first { it.id == ActionId.REBOOT }
        assertFalse(reboot.subtitle.contains("needs root"))
    }

    @Test
    fun filterKeepsSectionAndMatchesSubtitle() {
        val entries = MenuCatalog.build(listOf("Knox" to "0 (intact)"))
        val download = MenuFilter.apply(entries, "download")
        assertEquals(listOf("Power"), download.filterIsInstance<Entry.Section>().map { it.title })
        assertEquals(listOf(ActionId.DOWNLOAD), download.filterIsInstance<Entry.Action>().map { it.id })
        val samsung = MenuFilter.apply(entries, "samsung")
        assertTrue(samsung.filterIsInstance<Entry.Action>().any { it.id == ActionId.HW_TEST })
        val knox = MenuFilter.apply(entries, "knox")
        assertEquals("Knox", knox.filterIsInstance<Entry.Info>().single().label)
    }
}
