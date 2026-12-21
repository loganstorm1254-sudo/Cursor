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
    "g512_mx_stem_gauge.stl",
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
    cover = trimesh.load_mesh(STL / "g512_nuke_cover.stl", force="mesh")
    assert cover.extents[0] < 19.05, "cover would hit neighbouring keys when closed"
    button = trimesh.load_mesh(STL / "g512_nuke_button.stl", force="mesh")
    assert button.extents[0] < 12.10, "button must move inside the well"
    assert button.extents[2] >= 9.00, "button post must be tall enough to stand proud of the well"
    print("fit checks passed")


if __name__ == "__main__":
    main()
