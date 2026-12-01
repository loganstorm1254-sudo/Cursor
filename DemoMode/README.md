# Ultra Demo Mode (Galaxy S23 Ultra)

Android app that **forces System UI Demo Mode** on Galaxy S23 Ultra and any other phone. No “device not compatible” blocklist.

## Install

1. Download [`releases/UltraDemoMode.apk`](../releases/UltraDemoMode.apk)
2. Install on the phone (allow unknown apps if asked)
3. One-time permission from a PC:

```bash
adb shell pm grant com.ultrademo.mode android.permission.WRITE_SECURE_SETTINGS
```

4. Open **Ultra Demo Mode** → **Enter Demo Mode**

## What it does

- Clean status bar (fixed clock, full signal/wifi, set battery %)
- Optional hide notification icons
- Works on Samsung One UI / S23 Ultra — compatibility is forced in-app

## Build

```bash
cd DemoMode
echo 'sdk.dir=/opt/android-sdk' > local.properties   # your SDK path
./gradlew :app:assembleRelease
```
