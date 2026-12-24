#!/usr/bin/env python3
"""Slim toggle clasp for the modular snap bracelet.

The ring carries the female socket. The bar carries the male snap.
Turn the bar upright, pass it through the ring, then lay it into the
seat across the ring. Turn it upright again to pull it back out.

Units: millimetres. The ring prints flat on Z=0. The bar prints with
the snap pad on the bed; the crossbar is held by the stem.
"""

from __future__ import annotations

import math
from pathlib import Path

import numpy as np
import trimesh
from build123d import Align, Box, BuildPart, Cylinder, Locations, Mode, export_stl

import make_clasp as clasp

ROOT = Path(__file__).resolve().parent
STL = ROOT / "stl"
STL.mkdir(exist_ok=True)

# Ring matches the 16.6 mm link width and the 4 mm link height.
RING_X = 6.8
RING_OUTER_R = 8.15
RING_HOLE_R = 5.05
RING_H = 4.0
SEAT_W = 3.05
SEAT_FLOOR = 1.82

BAR_CX = 1.7
BAR_L = 17.4
BAR_W = 2.25
BAR_H = 2.05
BAR_Z = 1.95
STEM_W = 2.35
PAD_X = 12.9
MALE_TX = 12.5
FEMALE_TX = -1.6
STEM_EXIT = 10.9


def b123(part) -> trimesh.Trimesh:
    tmp = STL / "_toggle_tmp.stl"
    export_stl(part, str(tmp))
    mesh = trimesh.load_mesh(tmp, force="mesh")
    tmp.unlink(missing_ok=True)
    mesh.merge_vertices()
    mesh.remove_unreferenced_vertices()
    return mesh


def fuse(body: trimesh.Trimesh, connector: trimesh.Trimesh, label: str) -> trimesh.Trimesh:
    fused = body.union(connector, engine="manifold")
    if fused is None or fused.is_empty or fused.volume < body.volume + 20:
        raise RuntimeError(f"{label} did not join its snap connector")
    if not fused.is_watertight or len(fused.split(only_watertight=False)) != 1:
        raise RuntimeError(f"{label} is not one solid")
    return fused


def female_connector() -> trimesh.Trimesh:
    female = clasp.cut_connector(clasp.load_link(), clasp.FEMALE_CUT_X, keep_negative=False)
    female.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    female.apply_translation([FEMALE_TX, 0.0, 0.0])
    return female


def male_connector() -> trimesh.Trimesh:
    male = clasp.cut_connector(clasp.load_link(), clasp.MALE_CUT_X, keep_negative=True)
    male.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    male.apply_translation([MALE_TX, 0.0, 0.0])
    return male


def make_ring() -> trimesh.Trimesh:
    with BuildPart() as bp:
        with Locations((RING_X, 0.0, 0.0)):
            Cylinder(
                radius=RING_OUTER_R,
                height=RING_H,
                align=(Align.CENTER, Align.CENTER, Align.MIN),
            )
        with Locations((RING_X, 0.0, -0.2)):
            Cylinder(
                radius=RING_HOLE_R,
                height=RING_H + 0.4,
                align=(Align.CENTER, Align.CENTER, Align.MIN),
                mode=Mode.SUBTRACT,
            )
        # End saddles hold the bar. The ring top stays closed between them.
        seat_h = RING_H - SEAT_FLOOR + 0.4
        for y in (-(RING_OUTER_R - 1.55), RING_OUTER_R - 1.55):
            with Locations((RING_X, y, SEAT_FLOOR + seat_h / 2)):
                Box(
                    SEAT_W,
                    4.4,
                    seat_h,
                    align=(Align.CENTER, Align.CENTER, Align.CENTER),
                    mode=Mode.SUBTRACT,
                )
        # Neck meets the female root and stays out of the snap socket.
        neck_x0 = -2.9
        neck_x1 = RING_X - RING_OUTER_R + 2.0
        neck_len = neck_x1 - neck_x0
        with Locations(((neck_x0 + neck_x1) / 2, 0.0, RING_H / 2)):
            Box(neck_len, 12.0, RING_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        with Locations((RING_X - RING_OUTER_R + 1.7, 0.0, RING_H / 2)):
            Cylinder(radius=3.3, height=RING_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # Channel lets the low stem cross the ring and leave through the rim.
        notch_h = RING_H - SEAT_FLOOR + 0.4
        with Locations((RING_X + RING_HOLE_R / 2 + 1.3, 0.0, SEAT_FLOOR + notch_h / 2)):
            Box(
                RING_HOLE_R + 4.2,
                STEM_W + 0.55,
                notch_h,
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
                mode=Mode.SUBTRACT,
            )
    return fuse(b123(bp.part), female_connector(), "ring")


def make_bar() -> trimesh.Trimesh:
    with BuildPart() as bp:
        with Locations((BAR_CX, 0.0, BAR_Z + BAR_H / 2)):
            Box(BAR_W, BAR_L - BAR_W, BAR_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        for y in (-(BAR_L - BAR_W) / 2, (BAR_L - BAR_W) / 2):
            with Locations((BAR_CX, y, BAR_Z + BAR_H / 2)):
                Cylinder(
                    radius=BAR_W / 2,
                    height=BAR_H,
                    align=(Align.CENTER, Align.CENTER, Align.CENTER),
                )
        # Low stem crosses the ring. The pad rises to link height outside the rim.
        stem_x0 = BAR_CX
        with Locations(((stem_x0 + STEM_EXIT) / 2, 0.0, BAR_Z + BAR_H / 2)):
            Box(
                STEM_EXIT - stem_x0,
                STEM_W,
                BAR_H,
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
            )
        with Locations((STEM_EXIT, 0.0, RING_H / 2)):
            Box(1.6, STEM_W + 0.3, RING_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        with Locations((PAD_X, 0.0, RING_H / 2)):
            Box(2.6, 6.2, RING_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        with Locations(((STEM_EXIT + PAD_X) / 2, 0.0, RING_H / 2)):
            Box(PAD_X - STEM_EXIT, 3.2, RING_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        with Locations((PAD_X + 0.7, 0.0, RING_H / 2)):
            Cylinder(radius=3.1, height=RING_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
    return fuse(b123(bp.part), male_connector(), "bar")


def export_mesh(mesh: trimesh.Trimesh, name: str) -> None:
    path = STL / name
    mesh.export(path)
    print(
        f"wrote {path.name:22s} extents={np.round(mesh.extents, 2).tolist()} "
        f"watertight={mesh.is_watertight} shells={len(mesh.split(only_watertight=False))} "
        f"vol={mesh.volume:.1f}"
    )


def main() -> None:
    ring = make_ring()
    bar = make_bar()
    export_mesh(ring, "toggle_ring.stl")
    export_mesh(bar, "toggle_bar.stl")
    print("ring bounds", np.round(ring.bounds, 2))
    print("bar bounds", np.round(bar.bounds, 2))
    print(
        "hole",
        round(RING_HOLE_R * 2, 2),
        "bar section",
        BAR_W,
        BAR_H,
        "bar length",
        BAR_L,
        "wall",
        round(RING_OUTER_R - RING_HOLE_R, 2),
    )


if __name__ == "__main__":
    main()
