# Isaac Eyes (Android)

Fullscreen Kaylon-style squircle eyes for Android / Fire tablets.

## Voice (offline Vosk)

Wake: **`whiskey eyes …`**

| Command | Effect |
|---|---|
| `whiskey eyes blue` | solid color (many colors + `multi`) |
| `whiskey eyes blue red` | split left/right |
| `whiskey eyes angry` / `happy` / `sleepy` | mood |
| `whiskey eyes alert` / `idle` / `scan` | scene |
| `whiskey eyes pulse` | heartbeat throb |
| `whiskey eyes stop` | stop multi + pulse |

Also: boot lids + “online”, night dim after ~45s idle, phone remote for colors/pulse/split.

## Phone remote

Install **Isaac Remote** (`releases/IsaacEyesController.apk`) on the same Wi‑Fi.
Tablet status shows `control 192.168.x.x:8765`.

## Install

```bash
adb install -r releases/IsaacEyes.apk
adb install -r releases/IsaacEyesController.apk
```
