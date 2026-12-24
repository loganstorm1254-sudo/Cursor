# Modular bracelet clasps

This folder has two fittings that replace the clip on the single-color modular snap bracelet. Both keep the bracelet's own male tongue and female socket, so the existing links still snap in.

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

## Toggle clasp

The toggle is a slim ring and bar. The ring carries the female snap. The bar carries the male snap.

Turn the bar upright, pass it through the ring, then lay the bar into the saddles across the ring. The bar sits nearly flush with the ring. To open, turn the bar upright again and pull it back out. The bracelet links stay snapped on.

`stl/toggle_ring.stl` and `stl/toggle_bar.stl` are the two parts. Print the ring flat. Print the bar with the snap pad on the bed, and support the crossbar and stem. Rebuild with `python3 make_toggle_clasp.py`.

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
