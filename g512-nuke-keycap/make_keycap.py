#!/usr/bin/env python3
"""G512 SE nuclear-launch flip-cover keycap.

The black housing and yellow shield sit on the plate and switch body, so they
do not move. Only the red button is on the MX stem. Lift the shield, then
press that button.

Units: millimetres. Z=0 is the keyboard plate. Running this file writes STLs
into ./stl/.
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

# --- G512 SE / MX switch, millimetres above the plate -----------------------
HOUSING_XY = 15.60
HOUSING_TOP = 6.60
STEM_TOP = 10.20
TRAVEL = 4.00
CLEAR = 0.40

# --- fixed outer housing ----------------------------------------------------
BASE_XY = 18.30
BASE_R = 1.60
INNER_XY = 15.92  # 0.16 mm clearance per side on a 15.60 mm switch body
WALL = (BASE_XY - INNER_XY) / 2
SKIRT_H = 8.70
RIB_INTERFERENCE = 0.12  # ribs press into the switch so the housing holds
RIB_W = 2.30
RIB_H = 5.30
RIB_Z = 0.80
RIB_OFFSET = 3.55
DECK_T = 1.70
DECK_TOP = SKIRT_H + DECK_T  # 10.40

LED_W = 5.40
LED_H = 2.50
LED_D = WALL + 0.55

COLLAR_OD = 14.00
COLLAR_ID = 12.10
COLLAR_H = 2.80
COLLAR_TOP = DECK_TOP + COLLAR_H  # 13.20

# --- moving button, the only part on the stem -------------------------------
STEM_OD = 5.60
POST_H = 6.50
HEAD_D = 10.70
HEAD_H = 2.70
MX_SPAN = 4.28
MX_ARM = 1.32
MX_LEAD = 0.32
SOCKET_DEPTH = 3.70
BUTTON_Z = STEM_TOP - SOCKET_DEPTH  # 6.50, post bottom at rest
HEAD_BOTTOM = BUTTON_Z + POST_H  # 13.00
HEAD_TOP = HEAD_BOTTOM + HEAD_H  # 15.70, 2.50 mm above the collar

# --- shield -----------------------------------------------------------------
COVER_XY = 17.05
COVER_R = 1.75
COVER_H = 7.20
COVER_WALL = 1.16
COVER_INNER = COVER_XY - 2 * COVER_WALL

PIN_D = 1.90
KNUCKLE_OD = 4.30
HINGE_Y = 8.50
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


def make_housing():
    """Fixed guard. Skirt rests on the plate; nothing touches the stem."""
    body = rounded_prism(BASE_XY, DECK_TOP, BASE_R)
    body -= Pos(0, 0, -0.05) * rounded_prism(
        INNER_XY, SKIRT_H + 0.08, max(BASE_R - WALL, 0.45)
    )
    # Open the deck so the button can travel through it.
    body -= Pos(0, 0, SKIRT_H - 0.05) * Cylinder(
        radius=COLLAR_ID / 2,
        height=DECK_T + 0.20,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )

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

    # Crush ribs clamp the switch body. Two per side so the housing cannot rock.
    # The north pair sits beside the LED window, which would otherwise cut a centre rib away.
    rib_depth = INNER_XY / 2 - (HOUSING_XY / 2 - RIB_INTERFERENCE)
    rib_y = INNER_XY / 2 - rib_depth / 2
    for ang in (0, 90, 180, 270):
        for x in (-RIB_OFFSET, RIB_OFFSET):
            rib = Pos(x, rib_y, RIB_Z) * Box(
                RIB_W, rib_depth, RIB_H, align=(Align.CENTER, Align.CENTER, Align.MIN)
            )
            # Lead-in so the housing can still be pressed down onto the switch.
            rib -= Pos(x, rib_y - rib_depth / 2, RIB_Z - 0.02) * Box(
                RIB_W + 0.2,
                0.70,
                0.85,
                align=(Align.CENTER, Align.CENTER, Align.MIN),
            )
            body += Rot(0, 0, ang) * rib

    body -= Pos(0, BASE_XY / 2 - LED_D / 2 + 0.04, 1.20) * Box(
        LED_W, LED_D, LED_H, align=(Align.CENTER, Align.CENTER, Align.MIN)
    )

    for x in (-5.45, 5.45):
        body += Pos(x, HINGE_Y, HINGE_Z) * Cylinder(
            radius=KNUCKLE_OD / 2, height=3.20, rotation=(0, 90, 0)
        )
        body += Pos(x, HINGE_Y - 1.05, DECK_TOP) * Box(
            3.20, 2.30, HINGE_Z_LOCAL, align=(Align.CENTER, Align.CENTER, Align.MIN)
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
    """Print with the stem post on the bed. This is the only moving keycap."""
    post = Cylinder(
        radius=STEM_OD / 2,
        height=POST_H,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )
    head = Pos(0, 0, POST_H) * Cylinder(
        radius=HEAD_D / 2,
        height=HEAD_H,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )
    button = post + head
    button -= Pos(0, 0, -0.04) * mx_cross(MX_SPAN, MX_ARM, SOCKET_DEPTH)
    button -= Pos(0, 0, -0.02) * mx_cross(MX_SPAN + 2 * MX_LEAD, MX_ARM + MX_LEAD, MX_LEAD)
    button -= Pos(0, 0, POST_H + HEAD_H - 0.48) * Cylinder(
        radius=HEAD_D / 2 - 1.05,
        height=0.60,
        align=(Align.CENTER, Align.CENTER, Align.MIN),
    )
    button += Pos(0, 0, POST_H + HEAD_H - 0.48) * trefoil(3.40, 0.46)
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


def placed_button(button, press: float = 0.0):
    return Pos(0, 0, BUTTON_Z - press) * button


def closed_cover(cover):
    return Pos(0, 0, DECK_TOP) * cover


def open_cover(cover, degrees: float = 108.0):
    placed = closed_cover(cover)
    return (
        Pos(0, HINGE_Y, HINGE_Z)
        * Rot(-degrees, 0, 0)
        * Pos(0, -HINGE_Y, -HINGE_Z)
        * placed
    )


def bbox(part):
    bb = part.bounding_box()
    return tuple(
        round(v, 2) for v in (bb.min.X, bb.min.Y, bb.min.Z, bb.max.X, bb.max.Y, bb.max.Z)
    )


def export(part, name: str):
    path = OUT / name
    export_stl(part, path, tolerance=STL_TOL, angular_tolerance=STL_ANG)
    print(f"wrote {path.name:30s} bbox={bbox(part)} vol={part.volume:.1f}")
    return path


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    print("building parts...")
    housing = make_housing()
    button = make_button()
    cover = make_cover()
    pin = make_pin()

    export(housing, "g512_nuke_base.stl")
    export(button, "g512_nuke_button.stl")
    export(cover, "g512_nuke_cover.stl")
    export(pin, "g512_nuke_pin.stl")

    closed = housing + placed_button(button) + closed_cover(cover)
    opened = housing + placed_button(button) + open_cover(cover)
    pressed = housing + placed_button(button, TRAVEL) + open_cover(cover)
    export(closed, "g512_nuke_assembly_closed.stl")
    export(opened, "g512_nuke_assembly_open.stl")
    export(pressed, "g512_nuke_assembly_pressed.stl")

    plate = (
        Pos(-24, 14, 0) * housing
        + Pos(0, 14, 0) * cover
        + Pos(22, 14, 0) * button
        + Pos(-8, -18, 1.40) * pin
    )
    export(plate, "g512_nuke_print_plate.stl")

    assert BASE_XY <= 18.50, "1u footprint would hit neighbouring G512 keys"
    assert INNER_XY >= HOUSING_XY + 0.24, "housing must drop over the switch body"
    assert INNER_XY - 2 * (INNER_XY / 2 - (HOUSING_XY / 2 - RIB_INTERFERENCE)) < HOUSING_XY, (
        "ribs must grip the switch body"
    )
    assert COVER_INNER > COLLAR_OD + 0.25, "cover must clear the collar"
    assert HEAD_D < COLLAR_ID - 0.50, "button must move freely in the well"
    assert HEAD_BOTTOM - TRAVEL >= HOUSING_TOP + CLEAR, "button head must clear the switch at full travel"
    assert HEAD_TOP >= COLLAR_TOP + 2.00, "button must stand proud of the well so it is easy to press"
    assert HEAD_TOP < DECK_TOP + COVER_H - COVER_WALL - 0.40, "closed shield must clear the button"
    print("fit checks passed")
    print(
        f"button rest z={HEAD_BOTTOM:.2f}..{HEAD_TOP:.2f}, "
        f"pressed head bottom={HEAD_BOTTOM - TRAVEL:.2f}, housing top={HOUSING_TOP:.2f}"
    )


if __name__ == "__main__":
    main()
