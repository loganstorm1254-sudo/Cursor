# Isaac Eyes (Android)

Fullscreen Kaylon-style squircle eyes for Android / Fire tablets. Eyes blink and glance on their own; tap to nudge.

## Build

```bash
export ANDROID_HOME=~/Android/Sdk
cd IsaacEyesAndroid
./gradlew assembleRelease
```

APK: `app/build/outputs/apk/release/app-release-unsigned.apk`  
Signed debug build (easy sideload): `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
