#!/usr/bin/env python3
"""G512 SE nuclear-launch flip-cover keycap.

Original 1u artisan for Logitech G512 SE GX switches:
MX cross stem, north-facing LED, 19.05 mm pitch.

Open the shield, then press the button.

Units: millimetres. Running this file writes print STLs into ./stl/.
"""

from __future__ import annotations

import math
from pathlib import Path

from build123d import (
    Align,
    Axis,
    Box,
    BuildLine,
    BuildPart,
    BuildSketch,
    Circle,
    Cylinder,
    Line,
    Plane,
    Pos,
    RectangleRounded,
    Rot,
    ThreePointArc,
    export_stl,
    extrude,
    fillet,
    make_face,
)

OUT = Path(__file__).resolve().parent / "stl"

# --- G512 SE / MX fit -------------------------------------------------------
BASE_XY = 18.36
BASE_R = 1.60
WALL = 1.12
INNER_XY = BASE_XY - 2 * WALL  # 16.12, clears a 15.6 mm MX housing
SKIRT_H = 7.20
DECK_T = 2.20
DECK_Z = SKIRT_H
DECK_TOP = DECK_Z + DECK_T  # 9.40

STEM_OD = 5.70
STEM_H = 4.20
MX_SPAN = 4.28
MX_ARM = 1.32
MX_LEAD = 0.32

LED_W = 5.40
LED_H = 2.50
LED_D = WALL + 0.50

# --- launch hardware --------------------------------------------------------
COLLAR_OD = 14.10
COLLAR_ID = 12.00
COLLAR_H = 3.10

BUTTON_D = 11.10
BUTTON_H = 2.55
BUTTON_PEG_D = 4.36
BUTTON_PEG_H = 1.50
BUTTON_HOLE_D = 4.22
BUTTON_HOLE_DEPTH = 1.55

COVER_XY = 17.05
COVER_R = 1.75
COVER_H = 7.05
COVER_WALL = 1.16
COVER_INNER = COVER_XY - 2 * COVER_WALL  # 14.73, clears collar

PIN_D = 1.90
KNUCKLE_OD = 4.30
HINGE_Y = 8.55
HINGE_Z_LOCAL = 2.15
HINGE_Z = DECK_TOP + HINGE_Z_LOCAL

CATCH_W = 4.60

STL_TOL = 0.018
STL_ANG = 0.07


def rounded_prism(xy: float, height: float, radius: float, z: float = 0.0):
    with BuildPart() as part:
        with BuildSketch(Plane.XY.offset(z)):
            RectangleRounded(xy, xy, radius)
        extrude(amount=height)
    return part.part


def mx_cross(span: float, arm: float, depth: float):
    x_slot = Box(span, arm, depth, align=(Align.CENTER, Align.CENTER, Align.MIN))
    y_slot = Box(arm, span, depth, align=(Align.CENTER, Align.CENTER, Align.MIN))
    return x_slot + y_slot


def pin_hole(length: float):
    """Printable horizontal hole: round bore plus a teardrop roof."""
    r = PIN_D / 2
    bore = Cylinder(radius=r, height=length, rotation=(0, 90, 0))
    roof = Pos(0, 0, r * 0.20) * Box(
        length,
        PIN_D * 0.70,
        r * 1.20,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )
    return bore + roof


def annular_sector(r0: float, r1: float, a0_deg: float, a1_deg: float, height: float):
    a0 = math.radians(a0_deg)
    a1 = math.radians(a1_deg)
    mid = (a0 + a1) / 2.0
    p0o = (r1 * math.cos(a0), r1 * math.sin(a0))
    p1o = (r1 * math.cos(a1), r1 * math.sin(a1))
    pmo = (r1 * math.cos(mid), r1 * math.sin(mid))
    p0i = (r0 * math.cos(a0), r0 * math.sin(a0))
    p1i = (r0 * math.cos(a1), r0 * math.sin(a1))
    pmi = (r0 * math.cos(mid), r0 * math.sin(mid))
    with BuildPart() as part:
        with BuildSketch():
            with BuildLine():
                ThreePointArc(p0o, pmo, p1o)
                Line(p1o, p1i)
                ThreePointArc(p1i, pmi, p0i)
                Line(p0i, p0o)
            make_face()
        extrude(amount=height)
    return part.part


def trefoil(radius: float, height: float):
    hub = Cylinder(
        radius=radius * 0.20,
        height=height,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )
    solid = hub
    for i in range(3):
        ang = 90.0 + i * 120.0
        solid += annular_sector(radius * 0.32, radius * 0.78, ang - 29.0, ang + 29.0, height)
        solid += annular_sector(radius * 0.74, radius, ang - 22.0, ang + 22.0, height)
    return solid


def make_base():
    body = rounded_prism(BASE_XY, DECK_TOP, BASE_R)
    cavity = Pos(0, 0, -0.05) * rounded_prism(
        INNER_XY, SKIRT_H + 0.08, max(BASE_R - WALL, 0.45)
    )
    body -= cavity

    collar = Pos(0, 0, DECK_TOP) * (
        Cylinder(
            radius=COLLAR_OD / 2,
            height=COLLAR_H,
            align=(Align.CENTER, Align.CENTER, Align.MIN),
        )
        - Pos(0, 0, -0.05)
        * Cylinder(
            radius=COLLAR_ID / 2,
            height=COLLAR_H + 0.10,
            align=(Align.CENTER, Align.CENTER, Align.MIN),
        )
    )
    body += collar

    stem_z = DECK_Z - STEM_H
    body += Pos(0, 0, stem_z) * Cylinder(
        radius=STEM_OD / 2,
        height=STEM_H + 0.20,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )
    # Four ribs so the stem post cannot snap off the deck.
    for ang in (45, 135, 225, 315):
        rib = Rot(0, 0, ang) * Pos(STEM_OD / 2 + 1.55, 0, stem_z + 0.6) * Box(
            3.3, 1.05, STEM_H - 0.7, align=(Align.CENTER, Align.CENTER, Align.MIN)
        )
        body += rib

    body -= Pos(0, 0, stem_z - 0.04) * mx_cross(MX_SPAN, MX_ARM, STEM_H - 0.55)
    body -= Pos(0, 0, stem_z - 0.02) * mx_cross(
        MX_SPAN + 2 * MX_LEAD, MX_ARM + MX_LEAD, MX_LEAD
    )

    body -= Pos(0, 0, DECK_TOP - BUTTON_HOLE_DEPTH) * Cylinder(
        radius=BUTTON_HOLE_D / 2,
        height=BUTTON_HOLE_DEPTH + 0.04,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )

    # North-facing GX LED window.
    body -= Pos(0, BASE_XY / 2 - LED_D / 2 + 0.04, 1.20) * Box(
        LED_W, LED_D, LED_H, align=(Align.CENTER, Align.CENTER, Align.MIN)
    )

    for x in (-5.45, 5.45):
        body += Pos(x, HINGE_Y, HINGE_Z) * Cylinder(
            radius=KNUCKLE_OD / 2, height=3.20, rotation=(0, 90, 0)
        )
        body += Pos(x, HINGE_Y - 1.05, DECK_TOP) * Box(
            3.20,
            2.30,
            HINGE_Z_LOCAL,
            align=(Align.CENTER, Align.CENTER, Align.MIN),
        )
    body -= Pos(0, HINGE_Y, HINGE_Z) * pin_hole(16.6)

    body += Pos(0, -BASE_XY / 2 + 0.20, DECK_TOP) * Box(
        CATCH_W, 1.20, 1.10, align=(Align.CENTER, Align.CENTER, Align.MIN)
    )

    for x in (-5.6, -2.8, 0.0, 2.8, 5.6):
        body += Pos(x, -BASE_XY / 2 + 0.10, 2.15) * Box(
            1.05, 0.42, 2.70, align=(Align.CENTER, Align.CENTER, Align.MIN)
        )
    return body


def make_button():
    peg = Cylinder(
        radius=BUTTON_PEG_D / 2,
        height=BUTTON_PEG_H,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )
    cap = Pos(0, 0, BUTTON_PEG_H) * Cylinder(
        radius=BUTTON_D / 2,
        height=BUTTON_H,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )
    button = peg + cap
    button -= Pos(0, 0, BUTTON_PEG_H + BUTTON_H - 0.48) * Cylinder(
        radius=BUTTON_D / 2 - 1.05,
        height=0.60,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )
    button += Pos(0, 0, BUTTON_PEG_H + BUTTON_H - 0.48) * trefoil(3.45, 0.46)
    try:
        button = fillet(button.edges().group_by(Axis.Z)[-1], 0.28)
    except Exception:
        pass
    return button


def make_cover():
    cover = rounded_prism(COVER_XY, COVER_H, COVER_R)
    cover -= Pos(0, 0, -0.04) * rounded_prism(
        COVER_INNER, COVER_H - COVER_WALL + 0.04, max(COVER_R - COVER_WALL, 0.40)
    )

    cover += Pos(0, HINGE_Y, HINGE_Z_LOCAL) * Cylinder(
        radius=KNUCKLE_OD / 2, height=5.40, rotation=(0, 90, 0)
    )
    cover += Pos(0, HINGE_Y - 1.05, 0) * Box(
        5.40, 2.20, HINGE_Z_LOCAL, align=(Align.CENTER, Align.CENTER, Align.MIN)
    )
    cover -= Pos(0, HINGE_Y, HINGE_Z_LOCAL) * pin_hole(6.3)

    # Front snap lip and fingernail tab.
    cover += Pos(0, -COVER_XY / 2 + 0.55, 0) * Box(
        CATCH_W + 0.8, 1.40, 1.20, align=(Align.CENTER, Align.CENTER, Align.MIN)
    )
    cover -= Pos(0, -COVER_XY / 2 + 0.05, 0.58) * Box(
        CATCH_W - 0.2, 1.15, 0.72, align=(Align.CENTER, Align.CENTER, Align.MIN)
    )
    cover += Pos(0, -COVER_XY / 2 - 0.95, 0) * Box(
        6.4, 2.15, 1.25, align=(Align.CENTER, Align.CENTER, Align.MIN)
    )

    cover += Pos(0, 0, COVER_H) * trefoil(5.05, 0.58)
    return cover


def make_pin():
    shaft = Cylinder(radius=0.86, height=15.8, rotation=(0, 90, 0))
    head = Pos(-8.15, 0, 0) * Cylinder(radius=1.40, height=0.75, rotation=(0, 90, 0))
    return shaft + head


def make_stem_gauge():
    plate = Box(62.0, 14.0, 2.2, align=(Align.CENTER, Align.CENTER, Align.MIN))
    extras = [0.00, 0.05, 0.10, 0.15, 0.20]
    for i, extra in enumerate(extras):
        x = -24.0 + i * 12.0
        plate += Pos(x, 0.4, 2.2) * Cylinder(
            radius=STEM_OD / 2,
            height=4.4,
            align=(Align.CENTER, Align.CENTER, Align.MIN),
        )
        plate -= Pos(x, 0.4, 2.0) * mx_cross(MX_SPAN + extra, MX_ARM + extra, 4.8)
        for d in range(i + 1):
            plate += Pos(x - 1.6 + d * 0.8, -5.5, 2.2) * Cylinder(
                radius=0.28,
                height=0.45,
                align=(Align.CENTER, Align.CENTER, Align.MIN),
            )
    return plate


def closed_cover(cover):
    return Pos(0, 0, DECK_TOP) * cover


def open_cover(cover, degrees: float = 108.0):
    placed = closed_cover(cover)
    # Negative X rotation lifts the front of the shield up and back.
    return (
        Pos(0, HINGE_Y, HINGE_Z)
        * Rot(-degrees, 0, 0)
        * Pos(0, -HINGE_Y, -HINGE_Z)
        * placed
    )


def placed_button(button):
    return Pos(0, 0, DECK_TOP - BUTTON_PEG_H) * button


def bbox(part):
    bb = part.bounding_box()
    return tuple(round(v, 2) for v in (bb.min.X, bb.min.Y, bb.min.Z, bb.max.X, bb.max.Y, bb.max.Z))


def export(part, name: str):
    path = OUT / name
    export_stl(part, path, tolerance=STL_TOL, angular_tolerance=STL_ANG)
    print(f"wrote {path.name:30s} bbox={bbox(part)} vol={part.volume:.1f}")
    return path


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    print("building parts...")
    base = make_base()
    button = make_button()
    cover = make_cover()
    pin = make_pin()
    gauge = make_stem_gauge()

    export(base, "g512_nuke_base.stl")
    export(button, "g512_nuke_button.stl")
    export(cover, "g512_nuke_cover.stl")
    export(pin, "g512_nuke_pin.stl")
    export(gauge, "g512_mx_stem_gauge.stl")

    closed = base + placed_button(button) + closed_cover(cover)
    opened = base + placed_button(button) + open_cover(cover)
    export(closed, "g512_nuke_assembly_closed.stl")
    export(opened, "g512_nuke_assembly_open.stl")

    # Print plate: each part already sits on Z=0 except the pin.
    plate = (
        Pos(-24, 14, 0) * base
        + Pos(0, 14, 0) * cover
        + Pos(22, 14, 0) * button
        + Pos(-22, -18, 1.40) * pin
        + Pos(12, -18, 0) * gauge
    )
    export(plate, "g512_nuke_print_plate.stl")

    # Fit checks used while designing.
    assert BASE_XY <= 18.50, "1u footprint would hit neighbouring G512 keys"
    assert INNER_XY >= 15.90, "skirt must clear the MX top housing"
    assert COVER_INNER > COLLAR_OD + 0.25, "cover must clear the collar"
    assert BUTTON_D < COLLAR_ID - 0.40, "button must drop into the well"
    print("fit checks passed")


if __name__ == "__main__":
    main()
