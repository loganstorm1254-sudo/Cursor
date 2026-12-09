# Isaac (The Orville) — phone face + ESP32 body

![Show reference](refs/isaac-reference.png)

![Eyes only](refs/isaac-eyes-only.jpg)

![Full head target](refs/isaac-exact-concept.jpg)

## Just the phone app (start here)

Install **[`releases/Isaac.apk`](../releases/Isaac.apk)** — fullscreen Isaac face,
drag to look. Source: [`../IsaacFace/`](../IsaacFace/).

## Later — motors on ESP32

Phone face can drive neck servos over Wi‑Fi when you want that:

1. Flash [`firmware/isaac_body/`](firmware/isaac_body/)
2. Phone joins Wi‑Fi **`Isaac-Head`** / **`kaylon1`**
3. Open **`http://192.168.4.1/`** (or keep using the APK later with a bridge)

Details: [`phone/README.md`](phone/README.md) · wire map: [`PROTOCOL.md`](PROTOCOL.md)

## Also — Echo Show (no ESP32)

Custom Alexa skill puts the cyan eyes on every Echo Show:

```text
Alexa, open Isaac
```

[`alexa/README.md`](alexa/README.md) · preview [`alexa/preview/eyes.html`](alexa/preview/eyes.html)

## Optional — OLED eyes on the ESP32 itself

When you want the physical build:

1. Wire the panels (table below).
2. Flash `firmware/isaac_eyes/` (or `_single` for one screen).
3. Black card with two circular holes over the rectangles.
4. Baking parchment (frost) + blue sweet wrapper over each hole.

Head shell stays optional after that.

## Exact visual checklist (from the still)

| Feature | Show | How we hit it under £10 |
|---------|------|-------------------------|
| Head shape | Seamless egg / oval dome | Balloon paper-mâché or foam, sand smooth |
| Finish | Matte / satin charcoal metal | Primer + **matte charcoal / gunmetal** spray (~£3–£4) — **not shiny foil** |
| Centre seam | Thin vertical face line | Masking tape line before paint, or pencil scribe |
| Eyes | Solid glowing cyan discs | OLED filled circles + circular mask + blue gel + frost diffuser |
| Eye placement | Human eye-line, recessed glow | Screens behind face; light blooms through cutouts |
| Neck | Stacked bellows rings | Cut foam/card rings, stack, paint same charcoal |

Shiny kitchen foil looks wrong. Isaac is **dull dark metal**.

## Bill of materials (extras ≈ £4–£9)

| Item | Est. UK | Why |
|------|---------|-----|
| Newspaper + PVA / flour paste | £0–£1 | Smooth dome skin |
| Matte charcoal / gunmetal spray | £3–£4 | Exact colour (Wilko / Poundland / Amazon) |
| Tracing paper / baking parchment | £0–£1 | Frost diffuser over each eye |
| Blue sweet wrapper / lighting gel scrap | £0–£1 | Turn white OLED → Isaac cyan |
| Corrugated cardboard or foam scraps | £0 | Bellows neck rings |
| Masking tape | (owned) | Centre seam + paint edges |

Stay under £10: skip chrome tape. One cheap matte spray can is the spend that
makes it look like Isaac instead of a foil craft.

## Screens → Isaac eyes

Firmware draws **solid white discs** (show-accurate geometry). Colour comes
from the physical stack in front of each panel:

```
[ OLED showing solid circle ]
        ↓
[ circular cardboard mask — hides rectangular bezel ]
        ↓
[ tracing paper frost — soft bloom ]
        ↓
[ blue gel / wrapper — Kaylon cyan ]
        ↓
[ face shell cutout ]
```

| Your screens | Use |
|--------------|-----|
| 2× I2C SSD1306 OLED | `firmware/isaac_eyes/` (default) |
| 1× OLED | `firmware/isaac_eyes_single/` |
| Colour TFT | Same disc art in cyan `#00B4FF`-ish — say the driver chip |

### Wiring (dual OLED, two I2C buses)

| OLED pin | Left → ESP32 | Right → ESP32 |
|----------|--------------|---------------|
| VCC | **3V3** | **3V3** |
| GND | GND | GND |
| SDA | GPIO **21** | GPIO **25** |
| SCL | GPIO **22** | GPIO **26** |

Flash with Adafruit SSD1306 + GFX. Run `firmware/i2c_scanner/` if a panel
stays black.

## Phase 2 — head shell (after eyes look right)

## Build steps (head only)

### 1. Dome plug

1. Inflate a balloon to head size (slightly taller than wide).
2. 4–6 layers newspaper + PVA. Dry fully. Pop balloon.
3. Sand until **no ridges**. Fill dips with more paste + paper dust / PVA putty.
4. Cut a rear / neck opening for the ESP32 and USB cable.

### 2. Eyes

1. Mark eye centres on the face (same height as a human’s eyes).
2. Cut two **perfect circles** (~22–28 mm).
3. Behind each hole: circular mask → frost → blue gel → OLED.
4. Screens must sit back a few mm so the glow reads “inside the head”.

### 3. Paint (this is the “exact Isaac” step)

1. Primer if you have it.
2. 2–3 light coats **matte charcoal / gunmetal**.
3. Optional: rub a tiny bit of graphite on high spots for metal, keep it dull.
4. Mask a hairline vertical centre seam before the last coat, or scribe lightly after.

### 4. Bellows neck

1. Cut 5–7 identical rings from corrugated card / foam.
2. Stack with small spacers so rings read as ribs.
3. Paint same charcoal. Mount head on top; USB out the bottom.

## Honest limit of £10

Under £10 you can get a **camera-recognisable Isaac head** (shape + colour +
solid blue discs + ribbed neck). Hero TV helmets use vacuum-formed clear face
+ internal LEDs + fans — that is a later upgrade when budget grows.

## Repo layout

```
IsaacHead/
  README.md
  refs/isaac-reference.png          # show still
  refs/isaac-eyes-only.jpg          # phase 1 target
  refs/isaac-exact-concept.jpg      # full head target
  firmware/isaac_eyes/              # dual solid-disc eyes
  firmware/isaac_eyes_single/
  firmware/i2c_scanner/
```
