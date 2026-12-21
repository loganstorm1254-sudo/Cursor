# G512 nuclear launch keycap

Flip-cover 1u guard for the **Logitech G512 Carbon** with GX switches, including the G512 SE. Lift the shield, then press the red button. Only that inner button clicks.

The black housing and yellow shield sit on the keyboard plate and the fixed switch body. They do not ride on the stem, so pushing the outside does nothing. The red button is the only part on the MX stem.

## Check your switches first

Pull **Esc** and look at the stem:

| Stem | Keyboard | This keycap |
|------|----------|-------------|
| Cross / plus | G512 Carbon / G512 SE with **GX** Blue, Brown, or Red | Fits |
| Four corner hooks | Older G512 / G513 with **Romer-G** | Needs a Romer-G mount |

GX switches are Kailh MX-style switches and **north-facing**. The housing has a north LED window. The switch body is 15.60 mm at the plate and tapers as it rises, so the clamp ribs follow that taper.

Use a **1u** key. Esc is the usual spot. Leave the non-standard bottom row alone.

## Download

All printable parts and this README: [`g512_nuke_keycap.zip`](g512_nuke_keycap.zip)

Direct link on this branch:
https://github.com/loganstorm1254-sudo/Cursor/raw/cursor/g512-nuke-keycap-e833/g512-nuke-keycap/g512_nuke_keycap.zip

## Print these

| File | Colour | Notes |
|------|--------|-------|
| `stl/g512_nuke_base.stl` | black | Skirt on the bed. This is the fixed housing. |
| `stl/g512_nuke_button.stl` | red | Stem post on the bed. Only this part has the MX cross. |
| `stl/g512_nuke_cover.stl` | yellow or clear | Cavity down, trefoil up |
| `stl/g512_nuke_pin.stl` | any | Or use a 16 mm length of 1.75 mm filament |
| `stl/g512_nuke_print_plate.stl` | mixed | All parts on one plate |

Preview meshes: `assembly_closed`, `assembly_open`, and `assembly_pressed`.

## Settings

- PLA or PETG
- 0.16–0.20 mm layers
- 3 walls, 20% infill
- No supports in the orientations above
- 0.4 mm nozzle is fine; 0.2 mm makes a cleaner MX cross

## Fit the stem

The button socket is **4.28 × 1.32 mm**. Press the red button onto the pulled Esc switch. It should seat with firm thumb pressure.

Regenerate with:

```bash
python3 -m pip install build123d
python3 make_keycap.py
```

## Assemble

1. Pull Esc.
2. Press the red button onto the GX stem.
3. Press the black housing straight down over the switch until the skirt sits on the aluminium plate. The tapered ribs should clamp the GX housing so the base does not wobble.
4. Pin the yellow cover to the housing, hinge toward the **top** of the keyboard.
5. Close the cover until the front lip clicks.

To fire: flip the shield up, then press the red button. The housing and shield stay still. Only the button travels with the switch.

If the housing will not press on, sand the inner ribs lightly. It should take a firm push and then stay put.

## Fit numbers

- 1u footprint **18.30 mm** on the G512 **19.05 mm** pitch
- Sized for the G512 Carbon GX switch: **15.60 mm** flange, housing taper about **0.48 mm** per side per mm of height
- Mouth clears the flange; eight tapered ribs then clamp the switch with about **0.26 mm** interference per side
- Button head **10.70 mm**, moves in a **12.10 mm** well
- Button stands **2.50 mm** above the collar so a finger can catch it
- Button travel **4.00 mm**, head still clears the switch at bottom-out
- Cover opens about **108°** toward the back of the board
