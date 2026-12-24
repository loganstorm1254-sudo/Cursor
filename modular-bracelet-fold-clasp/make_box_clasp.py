#!/usr/bin/env python3
"""Printable box clasp for the modular snap bracelet.

The box carries the female socket. The tongue carries the male snap and a
spring catch. Slide the tongue in until the catch pops up through the top
slot. Press the catch down to pull the tongue out.

Units: millimetres. Both parts print flat on Z=0.
"""

from __future__ import annotations

import math
from pathlib import Path

import numpy as np
import trimesh
from build123d import Align, Box, BuildPart, Locations, Mode, Wedge, export_stl

import make_clasp as clasp

ROOT = Path(__file__).resolve().parent
STL = ROOT / "stl"
STL.mkdir(exist_ok=True)

# Closed pose: tongue plate sits in the box channel.
# Snap connectors stay where the bracelet links already seat.
CLOSED_X = 1.8
TONGUE_Z = 1.45
PLATE_T = 2.8
PLATE_W = 12.0
CATCH_TOP = 4.75
CHANNEL_FLOOR = 1.10
CHANNEL_CEILING = 4.70
CHANNEL_W = 13.1
BOX_TOP = 5.8
FEMALE_SEAT_X = -11.4
MALE_SEAT_X = 35.6


def b123(part) -> trimesh.Trimesh:
    tmp = STL / "_box_tmp.stl"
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
    return fused


def female_connector() -> trimesh.Trimesh:
    female = clasp.cut_connector(clasp.load_link(), clasp.FEMALE_CUT_X, keep_negative=False)
    female.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    female.apply_translation([-0.4, 0.0, 0.0])
    return female


def male_connector() -> trimesh.Trimesh:
    male = clasp.cut_connector(clasp.load_link(), clasp.MALE_CUT_X, keep_negative=True)
    male.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    male.apply_translation([18.6, 0.0, 0.0])
    return male


def make_box() -> trimesh.Trimesh:
    with BuildPart() as bp:
        with Locations((9.0, 0.0, BOX_TOP / 2)):
            Box(23.2, 18.4, BOX_TOP, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # Channel opens at the mouth. Side, floor, and roof gaps are print clearance.
        channel_h = CHANNEL_CEILING - CHANNEL_FLOOR
        with Locations((13.3, 0.0, CHANNEL_FLOOR + channel_h / 2)):
            Box(
                16.2,
                CHANNEL_W,
                channel_h,
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
                mode=Mode.SUBTRACT,
            )
        # Top slot lets the catch rise and gives a finger a place to press it.
        with Locations((15.15, 0.0, (CHANNEL_CEILING + BOX_TOP) / 2 + 0.4)):
            Box(
                4.0,
                6.0,
                BOX_TOP - CHANNEL_CEILING + 1.2,
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
                mode=Mode.SUBTRACT,
            )
        # Short mouth lead-in. The roof between this and the slot presses the catch down.
        with Locations((19.8, 0.0, CHANNEL_CEILING + 0.35)):
            Box(
                2.2,
                6.0,
                1.3,
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
                mode=Mode.SUBTRACT,
            )
    return fuse(b123(bp.part), female_connector(), "box")


def make_tongue() -> trimesh.Trimesh:
    with BuildPart() as bp:
        with Locations((11.6, 0.0, PLATE_T / 2)):
            Box(15.6, PLATE_W, PLATE_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # Shoulder stops the tongue at the box mouth.
        with Locations((20.6, 0.0, 2.2)):
            Box(3.0, 16.2, 4.4, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # Free the spring arm. Slots are wide enough to stay open after printing.
        arm_half = 2.2
        slot = 1.15
        slot_y = arm_half + slot / 2
        for y in (-slot_y, slot_y):
            with Locations((10.7, y, PLATE_T / 2)):
                Box(
                    8.0,
                    slot,
                    PLATE_T + 0.6,
                    align=(Align.CENTER, Align.CENTER, Align.CENTER),
                    mode=Mode.SUBTRACT,
                )
        with Locations((14.9, 0.0, PLATE_T / 2)):
            Box(
                1.15,
                arm_half * 2 + slot * 2,
                PLATE_T + 0.6,
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
                mode=Mode.SUBTRACT,
            )
        # Relief under the free arm so the catch can flex down. The root stays on the bed.
        with Locations((10.4, 0.0, 0.7)):
            Box(
                7.6,
                arm_half * 2 - 0.2,
                1.9,
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
                mode=Mode.SUBTRACT,
            )
        # Catch rides up through the box slot and stands above the top.
        catch_h = CATCH_TOP - (PLATE_T - 0.3)
        with Locations((12.6, 0.0, PLATE_T - 0.3 + catch_h / 2)):
            Box(2.4, 4.0, catch_h, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # Ramp on the insertion face so the catch cams down under the roof.
        with Locations((14.2, 0.0, PLATE_T)):
            Wedge(
                xsize=1.8,
                ysize=4.0,
                zsize=CATCH_TOP - PLATE_T,
                xmin=0.0,
                zmin=0.0,
                xmax=0.05,
                zmax=0.05,
                align=(Align.CENTER, Align.CENTER, Align.MIN),
            )
    tongue = fuse(b123(bp.part), male_connector(), "tongue")
    return tongue


def export_mesh(mesh: trimesh.Trimesh, name: str) -> None:
    path = STL / name
    mesh.export(path)
    print(
        f"wrote {path.name:24s} extents={np.round(mesh.extents, 2).tolist()} "
        f"watertight={mesh.is_watertight} shells={len(mesh.split(only_watertight=False))} "
        f"vol={mesh.volume:.1f}"
    )


def main() -> None:
    box = make_box()
    tongue = make_tongue()
    export_mesh(box, "box_clasp_box.stl")
    export_mesh(tongue, "box_clasp_tongue.stl")

    closed = tongue.copy()
    closed.apply_translation([CLOSED_X, 0.0, TONGUE_Z])
    print("closed overlap", round(clasp.intersection_volume(box, closed), 3))
    print("box bounds", np.round(box.bounds, 2))
    print("tongue closed", np.round(closed.bounds, 2))

    link = clasp.load_link()
    female_mate = link.copy()
    female_mate.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    female_mate.apply_translation([FEMALE_SEAT_X, 0.0, 0.0])
    male_mate = link.copy()
    male_mate.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    male_mate.apply_translation([MALE_SEAT_X, 0.0, 0.0])
    print("female seat", round(clasp.intersection_volume(box, female_mate), 3))
    print("male seat", round(clasp.intersection_volume(closed, male_mate), 3))

    # Preview only. The tongue is lifted into the channel, so this file is not for printing.
    assembly = trimesh.util.concatenate([box, closed])
    export_mesh(assembly, "box_clasp_closed.stl")

    plate_tongue = tongue.copy()
    plate_tongue.apply_translation([0.0, 28.0, 0.0])
    export_mesh(trimesh.util.concatenate([box, plate_tongue]), "box_clasp_print.stl")


if __name__ == "__main__":
    main()
