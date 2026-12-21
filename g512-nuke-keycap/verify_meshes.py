#!/usr/bin/env python3
"""Sanity-check the printable G512 nuke keycap STLs."""

from pathlib import Path

import trimesh

STL = Path(__file__).resolve().parent / "stl"
PRINT_FILES = [
    "g512_nuke_base.stl",
    "g512_nuke_button.stl",
    "g512_nuke_cover.stl",
    "g512_nuke_pin.stl",
    "g512_nuke_print_plate.stl",
]


def main():
    for name in PRINT_FILES:
        mesh = trimesh.load_mesh(STL / name, force="mesh")
        assert mesh.is_watertight, f"{name} is not watertight"
        assert mesh.is_winding_consistent, f"{name} has inconsistent winding"
        assert mesh.volume > 10, f"{name} volume too small"
        print(f"ok  {name:28s}  {mesh.extents.round(2).tolist()} mm")

    base = trimesh.load_mesh(STL / "g512_nuke_base.stl", force="mesh")
    assert base.extents[0] <= 18.50, "base is too wide for G512 SE 1u pitch"
    # GX housing tapers. At 2 mm above the plate the clamp ribs must sit inside
    # the local housing width, and the mouth must still clear the 15.60 mm flange.
    def opening(z, x=4.05):
        section = base.section(plane_origin=[0, 0, z], plane_normal=[0, 0, 1])
        best = None
        for entity in section.entities:
            pts = section.vertices[entity.points]
            for a, b in zip(pts[:-1], pts[1:]):
                if a[1] < 3 and b[1] < 3:
                    continue
                if (a[0] - x) * (b[0] - x) > 0:
                    continue
                if abs(b[0] - a[0]) < 1e-9:
                    y = min(a[1], b[1])
                else:
                    t = (x - a[0]) / (b[0] - a[0])
                    y = a[1] + t * (b[1] - a[1])
                if y > 3:
                    best = y if best is None else min(best, y)
        assert best is not None, f"no inner wall at z={z}"
        return best

    mouth = opening(0.12)
    grip = opening(2.00)
    housing_at_2 = 15.60 / 2 - 0.481 * 2.00
    assert mouth >= 15.60 / 2 + 0.10, "mouth must clear the GX flange"
    assert housing_at_2 - grip >= 0.18, "ribs must clamp the tapered GX housing"
    cover = trimesh.load_mesh(STL / "g512_nuke_cover.stl", force="mesh")
    assert cover.extents[0] < 19.05, "cover would hit neighbouring keys when closed"
    button = trimesh.load_mesh(STL / "g512_nuke_button.stl", force="mesh")
    assert button.extents[0] < 12.10, "button must move inside the well"
    assert button.extents[2] >= 9.00, "button post must be tall enough to stand proud of the well"
    print("fit checks passed")


if __name__ == "__main__":
    main()
