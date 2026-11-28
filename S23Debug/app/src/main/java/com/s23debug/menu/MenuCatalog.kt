package com.s23debug.menu

object MenuCatalog {
    fun build(
        info: List<Pair<String, String>>,
        toggles: ToggleState = ToggleState.defaults(),
        root: Boolean = false,
        minHz: Int = -1,
        peakHz: Int = -1,
    ): List<Entry> {
        val out = mutableListOf<Entry>()
        fun section(title: String) {
            out += Entry.Section(title)
        }
        fun action(id: ActionId, title: String, subtitle: String, tone: Tone = Tone.Normal) {
            out += Entry.Action(id, title, subtitle, tone)
        }
        fun rootSub(base: String) = if (root) base else "$base · needs root"
        fun screenSub(base: String) = if (toggles.a11y) base else "$base · turn on screen helper"
        val nowHz = if (minHz >= 0 && peakHz >= 0) " Now $minHz–$peakHz Hz." else ""
        val systemNote = if (toggles.canWriteSettings) {
            "Saved on this phone."
        } else {
            "Allow “Modify system settings” when asked."
        }
        val secureNote = if (toggles.canWriteSecure) {
            "Saved on this phone."
        } else {
            "Needs a one-time adb grant."
        }

        section("Power")
        action(ActionId.REBOOT, "Reboot", rootSub("Restart Android."), Tone.Danger)
        action(ActionId.SOFT_REBOOT, "Soft reboot", rootSub("Restart the system server only."), Tone.Danger)
        action(ActionId.RECOVERY, "Reboot to recovery", rootSub("Recovery mode."), Tone.Danger)
        action(ActionId.DOWNLOAD, "Reboot to download", rootSub("Odin / download mode."), Tone.Danger)
        action(ActionId.BOOTLOADER, "Reboot to bootloader", rootSub("Fastboot, if the bootloader is unlocked."), Tone.Danger)
        action(ActionId.POWER_OFF, "Power off", rootSub("Shut the phone down."), Tone.Danger)
        action(ActionId.SAFE_MODE, "Safe mode", rootSub("Reboot with third-party apps disabled."), Tone.Danger)
        action(ActionId.CLEAR_SAFE, "Leave safe mode", rootSub("Clear the safe-mode flag and reboot."), Tone.Danger)
        action(ActionId.SYSTEMUI, "Restart SystemUI", rootSub("Reload the status bar and navigation bar."))

        section("Screen")
        if (!toggles.a11y) {
            action(
                ActionId.ENABLE_A11Y,
                "Turn on screen helper",
                "Needed for the power menu, screenshot, and lock. It does not read the screen.",
            )
        }
        action(ActionId.POWER_DIALOG, "Power menu", screenSub("System restart and power off, no root."))
        action(ActionId.LOCK, "Lock screen", screenSub("Lock now."))
        action(ActionId.SCREENSHOT, "Screenshot", screenSub("Capture the screen."))
        action(ActionId.NOTIFICATIONS, "Notifications", screenSub("Open the notification shade."))
        action(ActionId.QUICK_SETTINGS, "Quick settings", screenSub("Open quick settings."))
        action(ActionId.RECENTS, "Recents", screenSub("Recent apps."))
        action(ActionId.HOME, "Home", screenSub("Go to the home screen."))
        action(ActionId.HZ_ADAPTIVE, "Adaptive refresh", "Allows 24–120 Hz.$nowHz $systemNote")
        action(ActionId.HZ_120, "Lock 120 Hz", "Holds the panel at 120 Hz.$nowHz $systemNote")
        action(ActionId.HZ_60, "Lock 60 Hz", "Holds the panel at 60 Hz.$nowHz $systemNote")

        section("Developer")
        action(ActionId.REFRESH, "Refresh", "Read the phone again, including root.")
        action(ActionId.ANIM_OFF, "Animations off", "Window, transition, and animator scales to 0. $secureNote")
        action(ActionId.ANIM_ON, "Animations on", "Put those three scales back to 1. $secureNote")
        action(ActionId.COPY_ADB, "Copy adb grant", "Copies the WRITE_SECURE_SETTINGS grant command.")
        action(ActionId.LOGCAT, "Logcat", "Last 250 lines. Root shows the full device log.")
        out += Entry.Toggle(
            ToggleId.SHOW_TOUCHES,
            "Show taps",
            "Draws a dot where you touch. $systemNote",
            toggles.showTouches,
        )
        out += Entry.Toggle(
            ToggleId.POINTER,
            "Pointer location",
            "Draws touch coordinates at the top of the screen. $systemNote",
            toggles.pointer,
        )
        out += Entry.Toggle(
            ToggleId.STAY_AWAKE,
            "Stay awake",
            "Screen stays on while plugged in. $secureNote",
            toggles.stayAwake,
        )
        out += Entry.Toggle(
            ToggleId.ALWAYS_FINISH,
            "Always finish activities",
            "Destroys activities as soon as you leave them. $secureNote",
            toggles.alwaysFinish,
        )
        out += Entry.Toggle(
            ToggleId.ADB,
            "USB debugging",
            "A computer you plug in can run commands. $secureNote",
            toggles.adb,
        )
        out += Entry.Toggle(
            ToggleId.ADB_WIFI,
            "Wireless debugging",
            "Opens a debugging port on Wi-Fi. $secureNote",
            toggles.adbWifi,
        )
        out += Entry.Toggle(
            ToggleId.LAYOUT,
            "Layout bounds",
            "Draws a box around every view. $secureNote",
            toggles.layoutBounds,
        )

        section("Samsung")
        action(ActionId.HW_TEST, "Hardware test", "Screen, sensors, cameras, speakers (*#0*#).")
        action(ActionId.TEST_MENU, "Testing menu", "Phone info, Wi-Fi, and usage (*#*#4636#*#*).")
        action(ActionId.SERVICE_MODE, "Service mode", "Network service mode (*#0011#).")
        action(ActionId.USB, "USB settings", "MTP, MIDI, and modem modes (*#0808#).")
        action(ActionId.VERSION, "Software version", "PDA, CSC, and baseband (*#1234#).")
        action(ActionId.BATTERY_MENU, "Battery status", "Samsung battery info (*#0228#).")
        action(ActionId.SYSDUMP, "SysDump", "Logs and system dump (*#9900#).")
        action(ActionId.TOUCH, "Touch firmware", "TSP version and test (*#2663#).")
        action(ActionId.CAMERA, "Camera firmware", "Camera firmware versions (*#34971539#).")
        action(ActionId.AUDIO, "Audio loopback", "Mic to speaker test (*#0283#).")
        action(ActionId.WIFI_INFO, "Wi-Fi info", "MAC and Wi-Fi status (*#*#232338#*#*).")

        section("Shortcuts")
        action(ActionId.DEV_OPTIONS, "Developer options", "Hidden developer page. Tap Build number 7 times if it is missing.")
        action(ActionId.RUNNING_SERVICES, "Running services", "Opens running services, or Developer options.")
        action(ActionId.ABOUT, "About phone", "Software and model.")
        action(ActionId.BATTERY, "Battery", "Usage and battery health.")
        action(ActionId.APPS, "Apps", "Installed apps.")
        action(ActionId.STORAGE, "Storage", "Internal storage.")
        action(ActionId.DISPLAY, "Display", "Resolution, refresh, and eye comfort.")
        action(ActionId.SOUND, "Sound", "Volume and vibration.")
        action(ActionId.WIFI, "Wi-Fi", "Network list.")
        action(ActionId.BLUETOOTH, "Bluetooth", "Paired devices.")
        action(ActionId.MOBILE, "Mobile network", "SIM and mobile data.")
        action(ActionId.DATA_USAGE, "Data usage", "Mobile and Wi-Fi data.")
        action(ActionId.DATE, "Date and time", "Clock and timezone.")
        action(ActionId.LOCALE, "Languages", "System language.")
        action(ActionId.SECURITY, "Security", "Lock screen and biometrics.")
        action(ActionId.NOTIFICATION_SETTINGS, "Notifications", "App notification settings.")
        action(ActionId.DEVICE_CARE, "Device care", "Samsung Device care.")
        action(ActionId.SYSTEM_UPDATE, "System update", "Samsung software update.")
        action(ActionId.RESET_PAGE, "Reset options", "Opens the system reset page. This app does not erase the phone.")
        action(ActionId.THIS_APP, "This app", "S23 Debug app info.")

        section("Device")
        action(ActionId.COPY_REPORT, "Copy report", "Copy the rows below.")
        action(ActionId.SHARE_REPORT, "Share report", "Send the report to another app.")
        action(ActionId.COPY_PROPS, "Copy getprop", "Copy the raw property dump.")
        action(ActionId.CARRIER, "Carrier details", "Ask for the phone permission, then show carrier, network, and SIM.")
        if (info.isEmpty()) {
            out += Entry.Info("Status", "Reading device…")
        } else {
            for ((label, value) in info) out += Entry.Info(label, value)
        }
        return out
    }
}
