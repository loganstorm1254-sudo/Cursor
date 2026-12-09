# Remote Tap — Apple TV remote tester

Browser app that connects to a **legacy Apple TV / Siri Remote** and plays a short tone whenever you press a button. Use it to verify the remote is talking to your computer.

## How it works

1. **WebHID (Chrome / Edge)** — click **Connect remote**, pick the Apple device, press buttons. Raw HID reports are decoded into Menu / arrows / Select / Play / Volume / TV / Siri when possible.
2. **Keyboard fallback** — if the OS already owns the remote as a Bluetooth keyboard/media device, leave **Listen for keys** on. Arrow keys, Enter, Esc, and media/volume keys light the matching pad and play a tone.
3. **Click the on-screen remote** — preview each button’s sound without hardware.

## Pairing the remote

- **Siri Remote / Apple TV Remote (Bluetooth):** put the remote in pairing mode (often **Menu + Volume Up** for a few seconds), pair it in your computer’s Bluetooth settings, then open this app.
- **Older IR Apple Remote:** needs an IR receiver (built-in on some Macs, or a USB IR dongle). Once the OS exposes it as an HID device, Connect remote / key listening can see the presses.

## Run locally

```bash
cd AppleRemoteTester
python3 -m http.server 8765 --bind 127.0.0.1
```

Open `http://127.0.0.1:8765/`. WebHID requires a secure context (HTTPS or localhost).
