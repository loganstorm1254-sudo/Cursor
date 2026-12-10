# Isaac Eyes (Android)

Fullscreen Kaylon-style squircle eyes for Android / Fire tablets. Eyes blink and glance on their own.

## Voice (offline Vosk)

**Only command:**

> **whiskey eyes {color}**

Examples: `whiskey eyes blue`, `whiskey eyes red`, `whiskey eyes multi`.

Bare `eyes blue` / normal talk is ignored. Colors: blue, red, green, yellow, purple, orange, white, cyan, pink, teal, lime, magenta, gold, navy, sky, violet, coral, crimson, amber, mint, **multi** (animated).

After a change, the tablet says **“eyes changed to {color}”** in a flat robotic TTS voice.

First launch downloads a ~40MB speech model (needs internet once), then works offline. Dim blue corner-dot = listening; bright = heard.

## Install

APK: `releases/IsaacEyes.apk` (v1.5)

```bash
adb install -r releases/IsaacEyes.apk
```

Allow microphone (+ internet on first run). Wait for **listening — whiskey eyes {color}**.

## Phone remote

Install **Isaac Remote** (`releases/IsaacEyesController.apk`) on your phone (same Wi‑Fi).
Tablet status shows `control 192.168.x.x:8765`. Scan or type that IP, then tap a color.
