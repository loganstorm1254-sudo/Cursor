# G512 SE nuclear launch keycap

Flip-cover 1u artisan for a **Logitech G512 SE**. Open the shield, then press the red button.

This is an original print, sized for the G512 SE rather than a generic MX board. The interaction is the same idea as a guarded launch switch: the cover stays shut until you flip it up.

## Check your switches first

Pull **Esc** and look at the stem:

| Stem | Keyboard | This keycap |
|------|----------|-------------|
| Cross / plus | G512 SE with **GX** Blue, Brown, or Red | Fits |
| Four corner hooks | Older G512 / G513 with **Romer-G** | Needs a Romer-G mount |

GX switches are MX-style and **north-facing** (LED at the top of the switch). The base has a north LED window and enough inner clearance for that housing.

Use a **1u** key. Esc is the usual spot. The bottom row on a G512 SE is non-standard; leave those keys alone.

## Print these

| File | Colour | Notes |
|------|--------|-------|
| `stl/g512_mx_stem_gauge.stl` | any | Print this first. Five sockets, 1–5 dots. |
| `stl/g512_nuke_base.stl` | black | Skirt on the bed, hinge at the back |
| `stl/g512_nuke_button.stl` | red | Peg on the bed |
| `stl/g512_nuke_cover.stl` | yellow or clear | Cavity down, trefoil up |
| `stl/g512_nuke_pin.stl` | any | Or use a 16 mm length of 1.75 mm filament |
| `stl/g512_nuke_print_plate.stl` | mixed | All parts on one plate |

`stl/g512_nuke_assembly_closed.stl` and `stl/g512_nuke_assembly_open.stl` are preview meshes for viewing the closed and open shield.

## Settings

- PLA or PETG
- 0.16–0.20 mm layers
- 3 walls, 20% infill
- No supports if you use the orientations above
- 0.4 mm nozzle is fine; 0.2 mm makes a cleaner MX cross

## Fit the stem

The default socket is **4.28 × 1.32 mm**. FDM printers vary.

1. Print `g512_mx_stem_gauge.stl`.
2. Press each post onto a spare switch or a pulled G512 key. Firm thumb pressure, no forcing.
3. If 3 dots (the default) is tight, loosen `MX_SPAN` / `MX_ARM` in `make_keycap.py` and regenerate. If it is loose, tighten them.

Regenerate with:

```bash
python3 -m pip install build123d
python3 make_keycap.py
```

## Assemble

1. Press the red button peg into the hole in the well. A drop of CA glue is optional.
2. Line the cover knuckle up between the two base knuckles, hinge toward the **top** of the keyboard (north / LED side).
3. Push the pin through. Trim filament flush.
4. Close the cover until the front lip clicks over the catch.
5. Pull Esc, seat the base on the GX stem with the LED window facing the top of the board.

To fire: flip the shield up with the front tab, then press the button. The whole cap travels with the switch.

## Fit numbers

- 1u footprint **18.36 mm** on the G512 SE **19.05 mm** pitch
- Inner skirt **16.12 mm**, clears a typical MX top housing
- Closed height about **17 mm**
- Cover opens about **108°** toward the back of the board
