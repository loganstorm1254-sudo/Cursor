# S23 Debug

Debug menu for a **Galaxy S23 Ultra**. It also runs on other Samsung phones.

Install [`releases/S23Debug.apk`](../releases/S23Debug.apk).

## What it does

- **Power:** reboot, soft reboot, recovery, download mode (Odin), bootloader, power off, safe mode, restart SystemUI
- **Without root:** system power menu, lock, screenshot, notification shade, quick settings. Turn on **S23 Debug** under Accessibility once. It does not read the screen.
- **Refresh rate:** adaptive 24–120, lock 120 Hz, lock 60 Hz
- **Samsung codes:** hardware test `*#0*#`, testing `*#*#4636#*#*`, service mode, USB mode, version, battery, SysDump, touch, camera, audio, Wi-Fi
- **Developer toggles:** animations, show taps, pointer location, stay awake, USB debugging, wireless debugging, layout bounds
- **Device report:** One UI, Knox warranty bit, bootloader, battery, storage, RAM, network. Copy or share it.

Reboot, recovery, and download mode need **root** (Magisk or KernelSU). If the phone is not rooted, use **Power menu**.

Developer toggles that write secure settings need a one-time grant:

```bash
adb shell pm grant com.s23debug.menu android.permission.WRITE_SECURE_SETTINGS
```

Show taps, pointer location, and the refresh-rate buttons use **Modify system settings**. The app opens that page when it needs it.

## Build

```bash
cd S23Debug
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`
