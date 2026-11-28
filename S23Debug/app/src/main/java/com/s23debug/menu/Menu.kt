package com.s23debug.menu

enum class ActionId {
    REFRESH,
    COPY_REPORT,
    SHARE_REPORT,
    COPY_PROPS,
    COPY_ADB,
    LOGCAT,
    ANIM_OFF,
    ANIM_ON,
    CARRIER,
    REBOOT,
    SOFT_REBOOT,
    RECOVERY,
    DOWNLOAD,
    BOOTLOADER,
    POWER_OFF,
    SAFE_MODE,
    CLEAR_SAFE,
    SYSTEMUI,
    POWER_DIALOG,
    LOCK,
    SCREENSHOT,
    NOTIFICATIONS,
    QUICK_SETTINGS,
    RECENTS,
    HOME,
    ENABLE_A11Y,
    HZ_ADAPTIVE,
    HZ_120,
    HZ_60,
    HW_TEST,
    TEST_MENU,
    SERVICE_MODE,
    USB,
    VERSION,
    BATTERY_MENU,
    SYSDUMP,
    TOUCH,
    CAMERA,
    AUDIO,
    WIFI_INFO,
    DEV_OPTIONS,
    ABOUT,
    BATTERY,
    APPS,
    STORAGE,
    DISPLAY,
    SOUND,
    WIFI,
    BLUETOOTH,
    MOBILE,
    DATA_USAGE,
    DATE,
    LOCALE,
    SECURITY,
    NOTIFICATION_SETTINGS,
    DEVICE_CARE,
    SYSTEM_UPDATE,
    RUNNING_SERVICES,
    RESET_PAGE,
    THIS_APP,
}

enum class ToggleId {
    SHOW_TOUCHES,
    POINTER,
    STAY_AWAKE,
    ALWAYS_FINISH,
    ADB,
    ADB_WIFI,
    LAYOUT,
}

enum class Tone { Normal, Danger }

data class ToggleState(
    val showTouches: Boolean,
    val pointer: Boolean,
    val stayAwake: Boolean,
    val alwaysFinish: Boolean,
    val adb: Boolean,
    val adbWifi: Boolean,
    val layoutBounds: Boolean,
    val canWriteSettings: Boolean,
    val canWriteSecure: Boolean,
    val a11y: Boolean,
) {
    companion object {
        fun defaults() = ToggleState(
            showTouches = false,
            pointer = false,
            stayAwake = false,
            alwaysFinish = false,
            adb = false,
            adbWifi = false,
            layoutBounds = false,
            canWriteSettings = false,
            canWriteSecure = false,
            a11y = false,
        )
    }
}

sealed class Entry {
    data class Section(val title: String) : Entry()
    data class Info(val label: String, val value: String) : Entry()
    data class Action(
        val id: ActionId,
        val title: String,
        val subtitle: String,
        val tone: Tone = Tone.Normal,
    ) : Entry()

    data class Toggle(
        val id: ToggleId,
        val title: String,
        val subtitle: String,
        val on: Boolean,
    ) : Entry()
}

object MenuFilter {
    fun apply(entries: List<Entry>, query: String): List<Entry> {
        val q = query.trim()
        if (q.isEmpty()) return entries
        val out = mutableListOf<Entry>()
        var index = 0
        while (index < entries.size) {
            val entry = entries[index]
            if (entry is Entry.Section) {
                val children = mutableListOf<Entry>()
                var next = index + 1
                while (next < entries.size && entries[next] !is Entry.Section) {
                    children += entries[next]
                    next++
                }
                val sectionHit = entry.title.contains(q, ignoreCase = true)
                val matched = if (sectionHit) children else children.filter { matches(it, q) }
                if (sectionHit || matched.isNotEmpty()) {
                    out += entry
                    out += matched
                }
                index = next
            } else {
                if (matches(entry, q)) out += entry
                index++
            }
        }
        return out
    }

    private fun matches(entry: Entry, query: String): Boolean = when (entry) {
        is Entry.Section -> entry.title.contains(query, ignoreCase = true)
        is Entry.Info -> entry.label.contains(query, ignoreCase = true) ||
            entry.value.contains(query, ignoreCase = true)
        is Entry.Action -> entry.title.contains(query, ignoreCase = true) ||
            entry.subtitle.contains(query, ignoreCase = true)
        is Entry.Toggle -> entry.title.contains(query, ignoreCase = true) ||
            entry.subtitle.contains(query, ignoreCase = true)
    }
}
