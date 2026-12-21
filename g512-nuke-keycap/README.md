# G512 SE nuclear launch keycap

Flip-cover 1u guard for a **Logitech G512 SE**. Lift the shield, then press the red button. Only that inner button clicks.

The black housing and yellow shield sit on the keyboard plate and the fixed switch body. They do not ride on the stem, so pushing the outside does nothing. The red button is the only part on the MX stem.

## Check your switches first

Pull **Esc** and look at the stem:

| Stem | Keyboard | This keycap |
|------|----------|-------------|
| Cross / plus | G512 SE with **GX** Blue, Brown, or Red | Fits |
| Four corner hooks | Older G512 / G513 with **Romer-G** | Needs a Romer-G mount |

GX switches are MX-style and **north-facing**. The housing has a north LED window.

Use a **1u** key. Esc is the usual spot. Leave the non-standard bottom row alone.

## Download

All printable parts and this README: [`g512_nuke_keycap.zip`](g512_nuke_keycap.zip)

Direct link on this branch:
https://github.com/loganstorm1254-sudo/Cursor/raw/cursor/g512-nuke-keycap-e833/g512-nuke-keycap/g512_nuke_keycap.zip

## Print these

| File | Colour | Notes |
|------|--------|-------|
| `stl/g512_mx_stem_gauge.stl` | any | Print this first. Five sockets, 1–5 dots. |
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

The default socket is **4.28 × 1.32 mm**.

1. Print `g512_mx_stem_gauge.stl`.
2. Press each post onto the pulled Esc switch.
3. Use the socket that seats with firm thumb pressure.

Regenerate with:

```bash
python3 -m pip install build123d
python3 make_keycap.py
```

## Assemble

1. Pull Esc.
2. Press the red button onto the GX stem.
3. Drop the black housing over the switch until the skirt sits on the aluminium plate. The inner ribs should grip the switch body lightly.
4. Pin the yellow cover to the housing, hinge toward the **top** of the keyboard.
5. Close the cover until the front lip clicks.

To fire: flip the shield up, then press the red button. The housing and shield stay still. Only the button travels with the switch.

If the housing is too tight on the switch, sand the inner ribs. If it rattles, add a tiny dab of tape on one inner wall.

## Fit numbers

- 1u footprint **18.30 mm** on the G512 SE **19.05 mm** pitch
- Housing inner **16.20 mm**, clears a 15.6 mm MX switch body
- Button head **10.70 mm**, moves in a **12.10 mm** well
- Button stands **2.50 mm** above the collar so a finger can catch it
- Button travel **4.00 mm**, head still clears the switch at bottom-out
- Cover opens about **108°** toward the back of the board
