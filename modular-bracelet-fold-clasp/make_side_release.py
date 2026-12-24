#!/usr/bin/env python3
"""Low side-release buckle for the modular snap bracelet.

The housing carries the female socket. The plug carries the male snap.
Push the plug in until both side hooks click into the windows. Squeeze
the two side pads to pull the plug back out.

The housing top is open, with short side lips that hold the plug down.
That avoids the long roof bridge that sags without supports.

Units: millimetres. Both parts print flat on Z=0, with no supports.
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

# Housing. Mouth opens toward +X.
HOUSE_X0 = -1.4
HOUSE_X1 = 15.2
HOUSE_W = 16.4
HOUSE_H = 5.0
WALL = 1.55
FLOOR = 1.0
CAVITY_H = 3.0
WINDOW_X = 11.4
WINDOW_L = 4.2
WINDOW_H = 2.6

# Plug, drawn in its closed pose.
PLUG_X0 = 3.4
PLUG_X1 = 16.6
PLUG_W = 12.6
ARM_T = 1.15
ARM_GAP = 1.25
HOOK_OUT = 1.15
HOOK_L = 3.2
CLEAR = 0.45
LIP = 1.2

FEMALE_TX = -1.6
MALE_TX = 18.4


def b123(part) -> trimesh.Trimesh:
    tmp = STL / "_side_tmp.stl"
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


def make_housing() -> trimesh.Trimesh:
    length = HOUSE_X1 - HOUSE_X0
    mid_x = (HOUSE_X0 + HOUSE_X1) / 2
    cavity_w = HOUSE_W - 2 * WALL
    with BuildPart() as bp:
        with Locations((mid_x, 0.0, HOUSE_H / 2)):
            Box(length, HOUSE_W, HOUSE_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # Open mouth and open top. A closed roof bridges the cavity and sags.
        cavity_x0 = HOUSE_X0 + 2.2
        cavity_len = HOUSE_X1 - cavity_x0 + 0.4
        cavity_cut_h = HOUSE_H - FLOOR + 0.4
        with Locations((cavity_x0 + cavity_len / 2, 0.0, FLOOR + cavity_cut_h / 2)):
            Box(
                cavity_len,
                cavity_w,
                cavity_cut_h,
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
                mode=Mode.SUBTRACT,
            )
        # Short lips hold the plug down. Each lip overhangs only 1.2 mm.
        lip_x0 = cavity_x0 + 3.2
        lip_len = HOUSE_X1 - lip_x0
        lip_z = HOUSE_H - 0.5
        for side in (-1.0, 1.0):
            with Locations((lip_x0 + lip_len / 2, side * (cavity_w / 2 - LIP / 2 + 0.2), lip_z)):
                Box(lip_len, LIP + 0.4, 1.0, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        for side in (-1.0, 1.0):
            with Locations((WINDOW_X, side * (HOUSE_W / 2 - WALL / 2), FLOOR + CAVITY_H / 2)):
                Box(
                    WINDOW_L,
                    WALL + 0.8,
                    WINDOW_H,
                    align=(Align.CENTER, Align.CENTER, Align.CENTER),
                    mode=Mode.SUBTRACT,
                )
        # Neck meets the female root and stays out of the snap socket.
        with Locations((-2.0, 0.0, 2.0)):
            Box(2.4, 12.0, 4.0, align=(Align.CENTER, Align.CENTER, Align.CENTER))
    return fuse(b123(bp.part), female_connector(), "housing")


def make_plug() -> trimesh.Trimesh:
    spine_w = PLUG_W - 2 * (ARM_T + ARM_GAP)
    plug_h = CAVITY_H - 2 * CLEAR
    plug_z = FLOOR + CLEAR + plug_h / 2
    arm_y = PLUG_W / 2 - ARM_T / 2
    with BuildPart() as bp:
        with Locations(((PLUG_X0 + PLUG_X1) / 2, 0.0, plug_z)):
            Box(PLUG_X1 - PLUG_X0, spine_w, plug_h, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # Rear yoke joins both arms to the spine. The arms stay free toward the tip.
        with Locations((PLUG_X1 - 1.1, 0.0, plug_z)):
            Box(2.4, PLUG_W, plug_h, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        for side in (-1.0, 1.0):
            with Locations(((PLUG_X0 + 1.2 + PLUG_X1) / 2, side * arm_y, plug_z)):
                Box(
                    PLUG_X1 - PLUG_X0 - 1.2,
                    ARM_T,
                    plug_h,
                    align=(Align.CENTER, Align.CENTER, Align.CENTER),
                )
            # Hook sits in the housing window when the plug is home.
            with Locations((WINDOW_X, side * (PLUG_W / 2 + HOOK_OUT / 2 - 0.15), plug_z)):
                Box(HOOK_L, HOOK_OUT, plug_h - 0.2, align=(Align.CENTER, Align.CENTER, Align.CENTER))
            # Lead-in stays inside the cavity so the plug can enter the mouth.
            with Locations((PLUG_X0 + 0.7, side * (PLUG_W / 2 - 0.15), plug_z)):
                Box(1.6, 0.55, plug_h - 0.4, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # Bridge from the arms back to the male snap, outside the housing.
        with Locations((PLUG_X1 + 1.5, 0.0, 2.0)):
            Box(4.2, 8.0, 4.0, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        with Locations((MALE_TX + 1.2, 0.0, 2.0)):
            Cylinder(radius=3.4, height=4.0, align=(Align.CENTER, Align.CENTER, Align.CENTER))
    return fuse(b123(bp.part), male_connector(), "plug")


def print_plate(housing: trimesh.Trimesh, plug: trimesh.Trimesh) -> trimesh.Trimesh:
    left = housing.copy()
    right = plug.copy()
    left.apply_translation([-left.bounds[0, 0], -left.bounds[0, 1], -left.bounds[0, 2]])
    right.apply_translation([-right.bounds[0, 0], -right.bounds[0, 1], -right.bounds[0, 2]])
    right.apply_translation([0.0, left.extents[1] + 8.0, 0.0])
    return trimesh.util.concatenate([left, right])


def export_mesh(mesh: trimesh.Trimesh, name: str) -> None:
    path = STL / name
    mesh.export(path)
    print(
        f"wrote {path.name:24s} extents={np.round(mesh.extents, 2).tolist()} "
        f"watertight={mesh.is_watertight} shells={len(mesh.split(only_watertight=False))} "
        f"vol={mesh.volume:.1f}"
    )


def main() -> None:
    housing = make_housing()
    plug = make_plug()
    export_mesh(housing, "side_release_housing.stl")
    export_mesh(plug, "side_release_plug.stl")
    export_mesh(print_plate(housing, plug), "side_release_print.stl")
    overlap = housing.intersection(plug, engine="manifold")
    vol = 0.0 if overlap is None or overlap.is_empty else float(overlap.volume)
    print("closed overlap", round(vol, 3))
    if vol:
        print("overlap bounds", np.round(overlap.bounds, 2))
    print("housing", np.round(housing.bounds, 2))
    print("plug", np.round(plug.bounds, 2))


if __name__ == "__main__":
    main()
