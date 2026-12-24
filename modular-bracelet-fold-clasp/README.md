# Modular bracelet clasps

This folder has fittings that replace the clip on the single-color modular snap bracelet. Each one keeps the bracelet's own male tongue and female socket, so the existing links still snap in.

## Box clasp

Print these two STLs:

- `stl/box_clasp_box.stl` — box with the female snap
- `stl/box_clasp_tongue.stl` — tongue with the male snap and spring catch

`stl/box_clasp_print.stl` lays those two separate parts on one plate. Do not print `stl/box_clasp_closed.stl`; that file is only a picture of the closed clasp, with the tongue lifted into the box.

Print flat. PLA or PETG, 0.2 mm layers. Turn on supports only in the pocket under the spring arm, then pull those supports out so the arm can flex. The box needs no supports.

The tongue slides in with clearance around the plate. If a printed tongue still rubs, sand the sides of the tongue plate. Do not glue the two halves together.

Snap one end of the bracelet into the female socket on the box, and the other end onto the male snap on the tongue. Push the tongue into the box until the catch pops up through the top slot. To open, press the catch down and pull the tongue out. The bracelet links stay snapped on.

If the catch is tight, sand the ramp on the catch. If it will not stay shut, check that the spring slots are open and the arm can move, then scrape the slot edge so the catch can rise fully.

Rebuild with `python3 make_box_clasp.py`.

## Side-release buckle

The housing carries the female snap. The plug carries the male snap.

Push the plug into the housing until both side hooks click into the windows. To open, squeeze the two side pads and pull the plug out. The bracelet links stay snapped on.

Print `stl/side_release_print.stl`. It lays both parts flat on one plate, with a gap between them:

- housing with the female snap
- plug with the male snap and flexing side arms

The separate files are `stl/side_release_housing.stl` and `stl/side_release_plug.stl`.

PLA or PETG, 0.2 mm layers. Print flat, with no supports. The housing top is open, so there is no long roof to sag. Short side lips hold the plug down. The plug arms need to flex, so do not glue the two halves together. If the plug is tight, sand the hook ramps. Rebuild with `python3 make_side_release.py`.

## Fold clasp

The three-leaf fold clasp is the other fitting.

Open the clasp and the bracelet gets longer, enough to pass over the hand. Close it and the leaves fold into the frame. The snap links stay coupled.

### Print

Open `modular_bracelet_fold_clasp.3mf`, or the STLs in `stl/`.

Print flat, with no supports:

- `stl/clasp_base.stl` — frame and female snap
- `stl/clasp_middle.stl` — middle leaf
- `stl/clasp_end.stl` — end leaf and male snap
- `stl/clasp_pin.stl` — two hinge pins, printed on their side
- `source/original_link.stl` — bracelet links from the original model

PLA or PETG, 0.2 mm layers. The hinge holes are 2.32 mm for the 2.0 mm printed pins.

### Assemble

1. Snap the bracelet links together as usual.
2. Snap one end of the chain into the female socket on the base, and the other end onto the male tongue on the end leaf.
3. Line up the hinge barrels and push a pin through each joint. The pin should turn freely and stay put.

### Close

1. Swing the middle leaf and end leaf up together, about a quarter turn, so the end leaf clears the frame.
2. Fold the end leaf onto the middle leaf.
3. Fold that pair down into the frame until the side beads click into the wall grooves.

To open, lift the middle leaf out of the grooves and unfold the leaves. The bracelet links do not need to be unsnapped.

If the click is tight, sand the beads on the middle leaf. If a pin is loose, print it a little slower or replace it with a 2 mm metal pin.

### Rebuild

```bash
python3 make_clasp.py
python3 make_box_clasp.py
python3 render_preview.py
python3 export_3mf.py
python3 verify.py
```

`source/original_modular_bracelet.3mf` is the uploaded bracelet. The clasp uses connectors cut from that link.
