# Phone face ↔ ESP32 body protocol

JSON text frames over **WebSocket** (`ws://<esp32-ip>:81/`).

## Roles

| Piece | Job |
|-------|-----|
| Phone browser / PWA | Isaac **face** (eyes), sends motor intents |
| ESP32 | Wi‑Fi AP or STA, WebSocket server, **servos / motors** |

## Connection

1. ESP32 boots SoftAP **`Isaac-Head`** (pass **`kaylon1`**) → IP `192.168.4.1`
2. Phone joins that Wi‑Fi
3. Open `http://192.168.4.1/` (face served by ESP32) **or** open
   `phone/index.html` and set host to `192.168.4.1`
4. Face opens `ws://192.168.4.1:81/`

Same LAN mode: set `USE_STA 1` and `STA_SSID` / `STA_PASS` in
`firmware/isaac_body/isaac_body.ino`, then use the board’s DHCP IP.

## Messages — phone → ESP32

| `t` | Fields | Effect |
|-----|--------|--------|
| `look` | `yaw` −90…90, `pitch` −45…45 (degrees) | Head pan / tilt |
| `pose` | `yaw`, `pitch` | Same as look (absolute) |
| `nod` | — | Quick pitch nod animation |
| `shake` | — | Quick yaw shake |
| `center` | — | Return to 0,0 |
| `aux` | `id` string, `v` 0…1 | Extra channel (LED / relay later) |
| `ping` | — | Liveness |

Example:

```json
{"t":"look","yaw":-20,"pitch":8}
```

## Messages — ESP32 → phone

```json
{"t":"hello","fw":"isaac_body/1","yaw":0,"pitch":0}
{"t":"ack","t0":"look","yaw":-20,"pitch":8}
{"t":"pong","ms":12345}
{"t":"err","msg":"bad json"}
```

## Servo map (default)

| Function | GPIO | Pulse centre |
|----------|------|--------------|
| Yaw (pan) | 18 | 90° |
| Pitch (tilt) | 19 | 90° |

External **5V** supply for servos; common GND with ESP32. Do not power
servos from the ESP32 3V3 pin.
