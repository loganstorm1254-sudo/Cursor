# Isaac Eyes (Android)

Fullscreen Kaylon-style squircle eyes for Android / Fire tablets. Eyes blink and glance on their own.

**Offline voice (Vosk)** — works on Fire tablets without Google speech:
say **“hey robot eyes blue”** (or red/green/yellow/…).

- Dim blue dot (top-right) = listening  
- Bright blue dot = command heard  
- Tiny status text top-left shows loading/listening/heard  

Needs mic permission + internet once: first launch downloads the ~40MB voice model,
then works offline. APK itself stays small (~17MB).

## Build

```bash
export ANDROID_HOME=~/Android/Sdk
cd IsaacEyesAndroid
./gradlew assembleRelease
```

APK: `app/build/outputs/apk/release/app-release-unsigned.apk`  
Signed debug build (easy sideload): `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
