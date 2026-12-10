# Isaac Eyes (Android)

Fullscreen Kaylon-style squircle eyes for Android / Fire tablets. Eyes blink and glance on their own.

## Voice (offline Vosk)

**Only command:**

> **whiskey eyes {color}**

Examples: `whiskey eyes blue`, `whiskey eyes red`, `whiskey eyes rainbow`.

Normal speech is ignored. Colors: blue, red, green, yellow, purple, orange, white, cyan, pink, teal, lime, magenta, gold, navy, sky, violet, coral, crimson, amber, mint, **rainbow**.

First launch downloads a ~40MB speech model (needs internet once), then works offline. Dim blue corner-dot = listening; bright = heard.

## Install

APK: `releases/IsaacEyes.apk` (~17MB)

```bash
adb install -r releases/IsaacEyes.apk
```

Allow microphone (+ internet on first run). Wait for **listening — whiskey eyes {color}**.
