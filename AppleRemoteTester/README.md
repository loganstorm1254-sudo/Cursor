# Remote Tap — classic Apple Remote tester

Browser app for the **old aluminum / white Apple Remote**: Menu, the navigation circle (↑ ↓ ← → + center Select), and Play/Pause. Each press lights the pad and plays a short tone.

## Important: PCs need a USB IR receiver

That remote only **sends** infrared. A normal PC has no IR sensor. Phone IR
features (Huawei Mate / AI Life “IR blaster”) also only **send** — they can
control a TV, but they cannot receive the Apple Remote.

**Recommended setup:** plug a **Flirc USB** (or any learnable USB IR receiver)
into the PC. Flirc turns each remote button into a keyboard key. Leave
**Listen for keys** on in this app.

| Remote button | Map Flirc to |
|---------------|--------------|
| Menu | `Esc` |
| Up / Down / Left / Right | Arrow keys |
| Select (center) | `Enter` |
| Play / Pause | Media Play/Pause |

Then open this page and press the remote — tones + checklist update without WebHID.

**Optional:** some USB IR receivers show up as raw HID. Use **Connect raw HID** in Chrome/Edge for those. Older Macs with a built-in IR window can use that path too.

## Run locally

```bash
cd AppleRemoteTester
python3 -m http.server 8765 --bind 127.0.0.1
```

Open `http://127.0.0.1:8765/`.
