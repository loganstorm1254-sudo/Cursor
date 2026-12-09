# Isaac face on your phone → ESP32 motors

Phone = **face** (cyan eyes on a charcoal dome).  
ESP32 = **body** (pan/tilt servos over Wi‑Fi).

```
┌─────────────┐   Wi‑Fi SoftAP / LAN   ┌─────────────┐
│  Phone      │  ws://IP:81/  JSON     │  ESP32      │
│  face UI    │ ─────────────────────► │  yaw/pitch  │
│  drag/nod   │ ◄───────────────────── │  servos     │
└─────────────┘                        └─────────────┘
```

## Quick start

1. Flash `../firmware/isaac_body/` (libs: **WebSockets**, **ESP32Servo**, **ArduinoJson**).
2. Wire servos: **yaw → GPIO 18**, **pitch → GPIO 19**, **5V external**, common GND.
3. On your phone: join Wi‑Fi **`Isaac-Head`** / password **`kaylon1`**.
4. Open **`http://192.168.4.1/`** — face loads from the ESP32.
5. Drag the face; ESP32 moves. Use Nod / Shake / Center.

Linked when the pill says **ESP32 linked**.

## Dev copy of the face (this folder)

Editable UI (`index.html` + `face.js` + `face.css`). Host it any way you like
(on the phone, GitHub Pages, or `python3 -m http.server`) while the ESP32 is
on the same network, then set **ESP32 host** to the board’s IP (`192.168.4.1`
on SoftAP).

Protocol: [`../PROTOCOL.md`](../PROTOCOL.md).

## Mount tip

Tape/phone-clamp the phone behind a cardboard Isaac head cutout (eyes aligned
to the screen discs), ESP32 + servos in the neck. Face looks “real”; motors
do the rest.
