package com.s23debug.menu

enum class PowerOp(
    val title: String,
    val command: String,
    val warning: String,
    val tryPowerManager: Boolean,
    val rebootReason: String?,
) {
    REBOOT(
        title = "Reboot",
        command = "reboot",
        warning = "The phone will restart now.",
        tryPowerManager = true,
        rebootReason = null,
    ),
    SOFT(
        title = "Soft reboot",
        command = "kill -9 \$(pidof zygote64) \$(pidof zygote)",
        warning = "Android will restart the system server. The screen goes black for a bit.",
        tryPowerManager = false,
        rebootReason = null,
    ),
    RECOVERY(
        title = "Reboot to recovery",
        command = "reboot recovery",
        warning = "The phone will boot into recovery.",
        tryPowerManager = true,
        rebootReason = "recovery",
    ),
    DOWNLOAD(
        title = "Reboot to download",
        command = "reboot download",
        warning = "The phone will boot into download mode (Odin).",
        tryPowerManager = true,
        rebootReason = "download",
    ),
    BOOTLOADER(
        title = "Reboot to bootloader",
        command = "reboot bootloader",
        warning = "The phone will boot into the bootloader.",
        tryPowerManager = true,
        rebootReason = "bootloader",
    ),
    POWER_OFF(
        title = "Power off",
        command = "reboot -p",
        warning = "The phone will shut down.",
        tryPowerManager = false,
        rebootReason = null,
    ),
    SAFE(
        title = "Safe mode",
        command = "setprop persist.sys.safemode 1; reboot",
        warning = "The phone will reboot with third-party apps disabled.",
        tryPowerManager = false,
        rebootReason = null,
    ),
    CLEAR_SAFE(
        title = "Leave safe mode",
        command = "setprop persist.sys.safemode 0; reboot",
        warning = "Clears the safe-mode flag and reboots.",
        tryPowerManager = false,
        rebootReason = null,
    ),
    SYSTEMUI(
        title = "Restart SystemUI",
        command = "killall com.android.systemui",
        warning = "The status bar and navigation bar will reload.",
        tryPowerManager = false,
        rebootReason = null,
    ),
    ;

    companion object {
        fun from(id: ActionId): PowerOp? = when (id) {
            ActionId.REBOOT -> REBOOT
            ActionId.SOFT_REBOOT -> SOFT
            ActionId.RECOVERY -> RECOVERY
            ActionId.DOWNLOAD -> DOWNLOAD
            ActionId.BOOTLOADER -> BOOTLOADER
            ActionId.POWER_OFF -> POWER_OFF
            ActionId.SAFE_MODE -> SAFE
            ActionId.CLEAR_SAFE -> CLEAR_SAFE
            ActionId.SYSTEMUI -> SYSTEMUI
            else -> null
        }
    }
}
