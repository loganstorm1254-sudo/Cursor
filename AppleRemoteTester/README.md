# Remote Tap — classic Apple Remote tester

Browser app for the **old aluminum / white Apple Remote**: Menu, the navigation circle (↑ ↓ ← → + center Select), and Play/Pause. Each press lights the pad and plays a short tone.

## Hardware note

These remotes are **infrared**, not Bluetooth. Your computer needs an IR path:

- Older Macs with a built-in IR window, or
- A USB IR receiver that shows up as an HID device

Then open this app in Chrome/Edge → **Connect receiver** → point the remote and press buttons.

If the OS already maps the remote to keyboard/media keys, leave **Listen for keys** on (Esc = Menu, arrows, Enter = Select, media play = Play/Pause).

## Buttons covered

| Button | On remote |
|--------|-----------|
| Menu | Top |
| Up / Down / Left / Right / Select | Circle |
| Play / Pause | Bottom |

## Run locally

```bash
cd AppleRemoteTester
python3 -m http.server 8765 --bind 127.0.0.1
```

Open `http://127.0.0.1:8765/`.
