# Isaac head (The Orville) — ESP32, under £10

![Concept: DIY Isaac desk head](refs/isaac-head-concept.jpg)

Desk / bust **head build** of Kaylon officer Isaac. Start with the
eyes on screens you already own, then wrap a cheap silver shell around
them.

You already have: **ESP32**, **wires**, **screens**. Spend the remaining
budget on shell materials only.

## Target look

Isaac’s head is:

- Smooth elongated dome, dark metallic grey
- **Two recessed circular blue eyes** above human eye-line
- Semi-transparent silver face so light glows through

For a first prop we fake that with:

1. Two glowing circles on OLED/TFT screens
2. Cardboard / foam egg head + foil or chrome tape
3. Blue gel / sweet wrapper over mono OLEDs if your panels are white

## Bill of materials (extras only, ≈ £3–£8)

| Item | Est. UK price | Notes |
|------|---------------|--------|
| Cardboard / cereal box / foam board | £0–£2 | Head shell |
| Kitchen foil **or** chrome craft tape | £1–£3 | Metallic skin |
| Masking / packing tape + PVA / hot glue | £0–£2 | Structure |
| Blue sweet wrapper / gel filter scrap | £0–£1 | Tint white OLED → Isaac blue |
| USB cable / phone charger | (owned) | Power ESP32 |

**Do not buy** another MCU or new screens unless yours are broken.
If you still need screens: two 0.96″ I2C SSD1306 OLEDs are often ~£7–£8
for a pair on Amazon UK — that eats most of the £10 budget, so only buy
them if you do not already have panels.

## Which screens work

Firmware in `firmware/isaac_eyes/` is written for **two SSD1306 128×64
I2C OLEDs** (most common cheap “screens” with ESP32 kits).

| Your screens | What to do |
|--------------|------------|
| 2× 0.96″ / 1.3″ I2C OLED (SSD1306) | Use this firmware as-is |
| Both stuck on address `0x3C` | Use **dual I2C buses** (default in sketch) |
| One jumpered to `0x3D` | Set `USE_DUAL_BUS` to `false` |
| 1× SPI TFT (ST7735 / ST7789) | See `firmware/isaac_eyes_tft/` later; same eye art |
| Only one screen | Draw both eyes side-by-side on that panel |

## Wiring (dual OLED, two I2C buses — safest)

Both panels keep the factory address `0x3C`. Each gets its own bus.

| OLED pin | Left eye → ESP32 | Right eye → ESP32 |
|----------|------------------|-------------------|
| VCC | **3V3** (not 5V) | **3V3** |
| GND | GND | GND |
| SDA | GPIO **21** | GPIO **25** |
| SCL | GPIO **22** | GPIO **26** |

Check silkscreen: some modules are `GND-VCC-SCL-SDA`, others
`VCC-GND-SCL-SDA`. Wrong power kills the panel.

Single-bus option (only if one OLED is address `0x3D`):

| OLED pin | ESP32 |
|----------|-------|
| VCC | 3V3 |
| GND | GND |
| SDA | GPIO 21 (both) |
| SCL | GPIO 22 (both) |

## Firmware

Arduino IDE / Arduino CLI:

1. Board: **ESP32 Dev Module** (or your exact module).
2. Libraries: **Adafruit SSD1306**, **Adafruit GFX** (install all deps).
3. Open `firmware/isaac_eyes/isaac_eyes.ino`.
4. Flash over USB.

Eyes:

- Soft filled circles (Isaac, not cartoon robot face)
- Slow brightness pulse while idle
- Occasional blink (iris closes to a slit)
- Rare glance (both pupils shift left/right together)

## Build the head shell (afternoon job)

### 1. Eye mounts

1. Cut two cardboard rectangles slightly larger than each screen.
2. Cut a **circle** in each so only the glowing iris shows (~20–28 mm).
3. Tape/glue the OLED behind the circle, display facing out.
4. Optional: stretch blue wrapper over the hole for Kaylon blue.

### 2. Dome

1. Blow up a balloon to ~ adult fist / small melon size **or** crumple
   newspaper into an egg shape and tape it.
2. Cover with 3–4 layers of newspaper + PVA (paper mâché) **or** wrap
   foam board strips into an egg and tape seams.
3. Dry fully. Pop balloon if used. Cut a flat back / neck opening so
   the ESP32 can sit inside or behind.
4. Cut two holes for the eye mounts; recess them slightly (Isaac’s eyes
   sit *in* the face, not flush stickers).

### 3. Skin

1. Smooth with more PVA or thin card patches.
2. Wrap tightly in foil, dull side out, burnish with a soft cloth **or**
   wrap chrome craft tape. Isaac is **grey metal**, not mirror chrome —
   rub graphite (pencil) lightly over foil to dull it if too shiny.
3. Seat the eye mounts; hide wires inside; USB cable out the neck.

### 4. Sit

Stand the head on a mug / jar / cardboard tube “neck”. Power via USB.

## Spend order (stay under £10)

1. **£0** — cardboard + foil from the kitchen → make shell.
2. Flash firmware with what you have.
3. Only then buy chrome tape / blue gel if kitchen foil looks wrong.

## Next upgrades (after head works)

- Wearable: clear plastic face + light silver mist (budget climbs).
- Body panel dots (Kaylon lights) on more LEDs / NeoPixels.
- Servo neck + ESP32 Wi-Fi so eyes track a phone browser.
- Voice: Bluetooth speaker behind the head (not under £10).

## Repo layout

```
IsaacHead/
  README.md
  firmware/isaac_eyes/isaac_eyes.ino          # two OLEDs (Isaac)
  firmware/isaac_eyes_single/…               # one OLED fallback
  firmware/i2c_scanner/…                     # find OLED address
```

## If your screens are not SSD1306 OLEDs

Tell me the chip / size written on the back (ST7735, ST7789, ILI9341,
SH1106, …) and pin count. The eye art stays the same; only the driver
changes.
