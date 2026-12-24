#!/usr/bin/env python3
"""Toggle clasp for the modular snap bracelet.

The ring carries the female socket. The bar carries the male snap.
Turn the bar upright, pass it through the ring, then lay it across the ring.
Turn it upright again to pull it back out.

Units: millimetres. Both parts print flat on Z=0.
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

RING_X = 8.0
RING_OUTER_R = 9.2
RING_HOLE_R = 4.6
RING_H = 4.0
BAR_L = 16.4
BAR_W = 3.4
BAR_H = 3.2
STEM_L = 8.0
STEM_W = 3.2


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
    return fused


def female_connector() -> trimesh.Trimesh:
    female = clasp.cut_connector(clasp.load_link(), clasp.FEMALE_CUT_X, keep_negative=False)
    female.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    female.apply_translation([-1.2, 0.0, 0.0])
    return female


def male_connector() -> trimesh.Trimesh:
    male = clasp.cut_connector(clasp.load_link(), clasp.MALE_CUT_X, keep_negative=True)
    male.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    male.apply_translation([10.6, 0.0, 0.0])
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
        # Neck joins the ring to the female socket.
        with Locations((0.4, 0.0, RING_H / 2)):
            Box(7.2, 6.4, RING_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
    return fuse(b123(bp.part), female_connector(), "ring")


def make_bar() -> trimesh.Trimesh:
    with BuildPart() as bp:
        # Crossbar passes through the ring when stood on edge, then lies across it.
        with Locations((2.2, 0.0, BAR_H / 2)):
            Box(BAR_W, BAR_L, BAR_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # Stem stays in the hole and reaches the male snap.
        with Locations((2.2 + STEM_L / 2, 0.0, BAR_H / 2)):
            Box(STEM_L, STEM_W, BAR_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        with Locations((2.2 + STEM_L + 1.2, 0.0, 2.0)):
            Box(4.0, 8.4, 4.0, align=(Align.CENTER, Align.CENTER, Align.CENTER))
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
    print("hole", RING_HOLE_R * 2, "bar section", BAR_W, BAR_H, "bar length", BAR_L)


if __name__ == "__main__":
    main()
