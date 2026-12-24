
#!/usr/bin/env python3
"""Three-leaf fold-over clasp for the modular snap bracelet.

Replaces the original two-piece clip. The male tongue and female socket are
cut from the original link, so existing links still snap in.

Open chain:
    female socket -- base frame -- middle leaf -- end leaf -- male tongue

Closing folds the end leaf onto the middle leaf, then folds that pair into
the base frame. The hinge axis is the mid-plane of the 4 mm links, so both
snap connectors stay coplanar with the bracelet when the clasp is shut.

Units: millimetres. Printed parts sit on Z=0.
"""

from __future__ import annotations

import math
from pathlib import Path

import numpy as np
import trimesh
from build123d import Align, Box, BuildPart, Cylinder, Locations, Mode, export_stl
from trimesh.transformations import rotation_matrix, translation_matrix

ROOT = Path(__file__).resolve().parent
SRC = ROOT / "source"
STL = ROOT / "stl"
STL.mkdir(exist_ok=True)

LEAF_L = 42.0
LEAF_W = 14.2
PLATE_T = 1.60
CONN_T = 4.0
HINGE_Z = CONN_T / 2
HINGE_R = 2.00
LEAF_HINGE_R = 1.62
PLATE_INSET = 17.40
HINGE_HOLE_R = 1.16
PIN_D = 2.00
PIN_L = 16.2
KNUCKLE_CLEAR = 0.40
WALL_T = 1.70
WALL_H = 4.85
BASE_OUTER_W = 22.4
SNAP_BEAD = 0.32

LINK_Z_SHIFT = 2.0
MALE_CUT_X = -1.90
FEMALE_CUT_X = 1.00

KNUCKLE_W = (LEAF_W - 4 * KNUCKLE_CLEAR) / 5.0


def load_link() -> trimesh.Trimesh:
    mesh = trimesh.load_mesh(SRC / "original_link.stl", force="mesh")
    mesh.apply_translation([0.0, 0.0, LINK_Z_SHIFT])
    return mesh


def cut_connector(link: trimesh.Trimesh, x: float, keep_negative: bool) -> trimesh.Trimesh:
    box = trimesh.creation.box(extents=[24.0, 30.0, 12.0])
    shift = x - 12.0 if keep_negative else x + 12.0
    box.apply_translation([shift, 0.0, LINK_Z_SHIFT])
    cut = link.intersection(box, engine="manifold")
    if cut is None or cut.is_empty or not cut.is_watertight:
        raise RuntimeError(f"connector cut at x={x} failed")
    return cut


def b123_to_trimesh(part) -> trimesh.Trimesh:
    tmp = STL / "_tmp_export.stl"
    export_stl(part, str(tmp))
    mesh = trimesh.load_mesh(tmp, force="mesh")
    tmp.unlink(missing_ok=True)
    mesh.merge_vertices()
    mesh.remove_unreferenced_vertices()
    return mesh


def knuckle_ys(indices: list[int]) -> list[tuple[float, float]]:
    y0 = -LEAF_W / 2
    spans = []
    for i in indices:
        a = y0 + i * (KNUCKLE_W + KNUCKLE_CLEAR)
        spans.append((a, a + KNUCKLE_W))
    return spans


def add_knuckles(x: float, indices: list[int], radius: float = HINGE_R):
    for y0, y1 in knuckle_ys(indices):
        yc = (y0 + y1) / 2.0
        with Locations((x, yc, HINGE_Z)):
            Cylinder(
                radius=radius,
                height=(y1 - y0),
                rotation=(90, 0, 0),
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
            )


def add_knuckle_webs(x: float, indices: list[int], direction: float, reach: float | None = None):
    """Join hinge barrels to the leaf plate without filling the mating knuckle gaps."""
    plate_edge = x + direction * (PLATE_INSET + 0.55 if reach is None else reach)
    web_len = abs(plate_edge - x) + 0.6
    web_x = (x + plate_edge) / 2.0
    for y0, y1 in knuckle_ys(indices):
        yc = (y0 + y1) / 2.0
        with Locations((web_x, yc, PLATE_T / 2.0)):
            Box(
                web_len,
                max(1.2, (y1 - y0) - 0.15),
                PLATE_T,
                align=(Align.CENTER, Align.CENTER, Align.CENTER),
            )


def drill_hinge(x: float):
    with Locations((x, 0.0, HINGE_Z)):
        Cylinder(
            radius=HINGE_HOLE_R,
            height=LEAF_W + 4.0,
            rotation=(90, 0, 0),
            align=(Align.CENTER, Align.CENTER, Align.CENTER),
            mode=Mode.SUBTRACT,
        )


def fuse(a: trimesh.Trimesh, b: trimesh.Trimesh, label: str) -> trimesh.Trimesh:
    fused = a.union(b, engine="manifold")
    if fused is None or fused.is_empty:
        raise RuntimeError(f"{label} union failed")
    fused.merge_vertices()
    if fused.volume < a.volume + 8:
        raise RuntimeError(
            f"{label} union did not add connector volume "
            f"(body {a.volume:.1f}, fused {fused.volume:.1f})"
        )
    return fused


def make_base() -> trimesh.Trimesh:
    """Frame with side walls, latch grooves, hinge, and female snap socket."""
    hinge_x = LEAF_L
    inner = 8.85
    with BuildPart() as bp:
        # side rails carry the female socket without blocking the folded hinge
        for ys in (-1.0, 1.0):
            y = ys * 8.55
            with Locations((-0.6, y, CONN_T / 2)):
                Box(13.6, 2.4, CONN_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # hinge-end bridge stops before the folded leaf and knuckle webs
        # side blocks tie the walls to the hinge without crossing the folded leaves
        for ys in (-1.0, 1.0):
            with Locations((LEAF_L, ys * 9.70, CONN_T / 2)):
                Box(3.4, 1.6, CONN_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # side walls
        for ys in (-1.0, 1.0):
            y = ys * (inner + WALL_T / 2)
            with Locations((LEAF_L / 2 + 2.6, y, WALL_H / 2)):
                Box(LEAF_L + 0.4, WALL_T, WALL_H, align=(Align.CENTER, Align.CENTER, Align.CENTER))
            # latch groove on the inner face, at the closed height of the top leaf
            gy = ys * (inner - 0.02)
            with Locations((LEAF_L / 2, gy, 3.20)):
                Box(
                    LEAF_L - 12.0,
                    0.80,
                    1.00,
                    align=(Align.CENTER, Align.CENTER, Align.CENTER),
                    mode=Mode.SUBTRACT,
                )
        add_knuckles(hinge_x, [0, 2, 4], HINGE_R)
        # Stop the webs before the folded end leaf, which lands near x=24.
        add_knuckle_webs(hinge_x, [0, 2, 4], -1.0, reach=16.4)
        # Riser and bar sit above the leaves and tie the center knuckle to the
        # side blocks.
        with Locations((hinge_x, 0.0, 4.20)):
            Box(1.7, 2.0, 1.35, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        with Locations((hinge_x + 1.35, 0.0, 4.42)):
            Box(3.1, BASE_OUTER_W - 1.2, 0.70, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        for ys in (-1.0, 1.0):
            with Locations((hinge_x - 12.4, ys * 9.55, CONN_T / 2)):
                Box(22.8, 1.4, CONN_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
            # Relief where the folded end-leaf crossbar drops into the frame.
            with Locations((23.0, ys * 9.70, 0.95)):
                Box(
                    3.6,
                    2.5,
                    2.20,
                    align=(Align.CENTER, Align.CENTER, Align.CENTER),
                    mode=Mode.SUBTRACT,
                )
        for ys in (-1.0, 1.0):
            with Locations((hinge_x - 1.2, ys * 8.55, CONN_T / 2)):
                Box(3.2, 3.5, CONN_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        drill_hinge(hinge_x)

    mesh = b123_to_trimesh(bp.part)
    # build123d can leave the hinge bosses as a touching shell; fuse them.
    parts = mesh.split(only_watertight=False)
    if len(parts) > 1:
        fused_body = parts[0]
        for part in parts[1:]:
            fused_body = fused_body.union(part, engine="manifold")
        mesh = fused_body
    female = cut_connector(load_link(), FEMALE_CUT_X, keep_negative=False)
    female.apply_transform(rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    # Rotated root ends near x=-1. Shift it into the socket bridge.
    female.apply_translation([-1.55, 0.0, 0.0])
    return fuse(mesh, female, "base")


def make_middle() -> trimesh.Trimesh:
    """Leaf that finishes on top of the closed stack and carries the snap beads."""
    with BuildPart() as bp:
        with Locations((LEAF_L / 2, 0.0, PLATE_T / 2)):
            Box(LEAF_L - 2 * PLATE_INSET, LEAF_W, PLATE_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        for gy in (-3.05, 3.05):
            with Locations((LEAF_L / 2, gy, PLATE_T - 0.18)):
                Box(
                    LEAF_L - 12.0,
                    1.25,
                    0.42,
                    align=(Align.CENTER, Align.CENTER, Align.CENTER),
                    mode=Mode.SUBTRACT,
                )
        for ys in (-1.0, 1.0):
            # Tabs carry the beads out to the base-wall grooves (inner face at y=8.85).
            with Locations((LEAF_L / 2, ys * 7.85, 0.80)):
                Box(LEAF_L - 16.0, 1.7, 1.15, align=(Align.CENTER, Align.CENTER, Align.CENTER))
            with Locations((LEAF_L / 2, ys * 8.72, 0.85)):
                Box(LEAF_L - 14.0, 0.46, 0.95, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        add_knuckles(0.0, [1, 3], LEAF_HINGE_R)
        add_knuckle_webs(0.0, [1, 3], 1.0)
        drill_hinge(0.0)
        add_knuckles(LEAF_L, [0, 2, 4], LEAF_HINGE_R)
        add_knuckle_webs(LEAF_L, [0, 2, 4], -1.0)
        drill_hinge(LEAF_L)

    return b123_to_trimesh(bp.part)


def make_end() -> trimesh.Trimesh:
    """Leaf that finishes at the bottom of the stack and carries the male tongue."""
    with BuildPart() as bp:
        with Locations((LEAF_L / 2, 0.0, PLATE_T / 2)):
            Box(LEAF_L - 2 * PLATE_INSET - 1.6, LEAF_W - 0.25, PLATE_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        # side arms carry the male pad past the hinge without filling the knuckle gaps
        for ys in (-1.0, 1.0):
            with Locations((LEAF_L - 6.4, ys * 11.35, CONN_T / 2)):
                Box(24.0, 1.15, CONN_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        with Locations((LEAF_L - PLATE_INSET - 1.6, 0.0, PLATE_T / 2)):
            Box(1.8, 23.2, PLATE_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        with Locations((LEAF_L + 8.2, 0.0, CONN_T / 2)):
            Box(7.6, 23.4, CONN_T, align=(Align.CENTER, Align.CENTER, Align.CENTER))
        add_knuckles(0.0, [1, 3], LEAF_HINGE_R)
        add_knuckle_webs(0.0, [1, 3], 1.0)
        drill_hinge(0.0)

    mesh = b123_to_trimesh(bp.part)
    male = cut_connector(load_link(), MALE_CUT_X, keep_negative=True)
    male.apply_transform(rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    # Rotated tongue starts near local x=1.9. Overlap the 4 mm pad.
    male.apply_translation([LEAF_L + 9.15, 0.0, 0.0])
    return fuse(mesh, male, "end")


def make_pin() -> trimesh.Trimesh:
    with BuildPart() as bp:
        Cylinder(radius=PIN_D / 2, height=PIN_L, align=(Align.CENTER, Align.CENTER, Align.MIN))
        with Locations((0.0, 0.0, PIN_L)):
            Cylinder(radius=PIN_D / 2 - 0.15, height=0.35, align=(Align.CENTER, Align.CENTER, Align.MIN))
    return b123_to_trimesh(bp.part)


def pose(mesh: trimesh.Trimesh, matrix) -> trimesh.Trimesh:
    out = mesh.copy()
    out.apply_transform(matrix)
    return out


def rot_y(degrees: float, pivot) -> np.ndarray:
    px, py, pz = pivot
    return (
        translation_matrix([px, py, pz])
        @ rotation_matrix(math.radians(degrees), [0.0, 1.0, 0.0])
        @ translation_matrix([-px, -py, -pz])
    )


def assemble(base, middle, end, closed: bool):
    middle_open = pose(middle, translation_matrix([LEAF_L, 0.0, 0.0]))
    end_open = pose(end, translation_matrix([2.0 * LEAF_L, 0.0, 0.0]))
    if not closed:
        return end_open, middle_open, base.copy()

    end_folded = pose(end_open, rot_y(180.0, (2.0 * LEAF_L, 0.0, HINGE_Z)))
    stack = rot_y(180.0, (LEAF_L, 0.0, HINGE_Z))
    return pose(end_folded, stack), pose(middle_open, stack), base.copy()


def export_mesh(mesh: trimesh.Trimesh, name: str):
    path = STL / name
    mesh.export(path)
    print(
        f"wrote {path.name:28s}  extents={np.round(mesh.extents, 2).tolist()}  "
        f"watertight={mesh.is_watertight}  vol={mesh.volume:.1f}"
    )
    return path


def intersection_volume(a: trimesh.Trimesh, b: trimesh.Trimesh) -> float:
    inter = a.intersection(b, engine="manifold")
    if inter is None or inter.is_empty:
        return 0.0
    return float(inter.volume)


def main():
    print("building clasp parts...")
    print(f"knuckle width {KNUCKLE_W:.2f} mm, hinge z {HINGE_Z:.2f} mm")
    base = make_base()
    middle = make_middle()
    end = make_end()
    pin = make_pin()

    export_mesh(base, "clasp_base.stl")
    export_mesh(middle, "clasp_middle.stl")
    export_mesh(end, "clasp_end.stl")
    export_mesh(pin, "clasp_pin.stl")

    end_o, middle_o, base_o = assemble(base, middle, end, closed=False)
    end_c, middle_c, base_c = assemble(base, middle, end, closed=True)
    export_mesh(trimesh.util.concatenate([end_o, middle_o, base_o]), "clasp_assembly_open.stl")
    export_mesh(trimesh.util.concatenate([end_c, middle_c, base_c]), "clasp_assembly_closed.stl")

    print("open base ", np.round(base_o.bounds, 2))
    print("open mid  ", np.round(middle_o.bounds, 2))
    print("open end  ", np.round(end_o.bounds, 2))
    print("closed base", np.round(base_c.bounds, 2))
    print("closed mid ", np.round(middle_c.bounds, 2))
    print("closed end ", np.round(end_c.bounds, 2))
    print("open base-middle", round(intersection_volume(base_o, middle_o), 2))
    print("open middle-end", round(intersection_volume(middle_o, end_o), 2))
    print("closed base-middle", round(intersection_volume(base_c, middle_c), 2))
    print("closed base-end", round(intersection_volume(base_c, end_c), 2))
    print("closed middle-end", round(intersection_volume(middle_c, end_c), 2))

    pin_flat = pose(pin, rotation_matrix(-np.pi / 2.0, [0.0, 1.0, 0.0]))
    pin_flat.apply_translation([0.0, 0.0, -pin_flat.bounds[0, 2]])
    plate = [
        pose(base, translation_matrix([20.0, 24.0, 0.0])),
        pose(middle, translation_matrix([12.0, -12.0, 0.0])),
        pose(end, translation_matrix([72.0, -10.0, 0.0])),
        pose(pin_flat, translation_matrix([84.0, 22.0, 0.0])),
        pose(pin_flat, translation_matrix([84.0, 27.0, 0.0])),
    ]
    export_mesh(trimesh.util.concatenate(plate), "print_plate.stl")
    print("done")


if __name__ == "__main__":
    main()
