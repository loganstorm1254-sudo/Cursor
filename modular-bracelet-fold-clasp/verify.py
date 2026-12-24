#!/usr/bin/env python3
"""Check that the fold clasp prints as solids and still snaps to the bracelet links."""

from __future__ import annotations

import numpy as np
import trimesh

import make_clasp as clasp

STL = clasp.STL


def load(name: str) -> trimesh.Trimesh:
    return trimesh.load_mesh(STL / name, force="mesh")


def seated(link: trimesh.Trimesh, tx: float) -> trimesh.Trimesh:
    mate = link.copy()
    mate.apply_transform(clasp.rotation_matrix(np.pi, [0.0, 0.0, 1.0]))
    mate.apply_translation([tx, 0.0, 0.0])
    return mate


def main() -> None:
    parts = {name: load(f"{name}.stl") for name in ("clasp_base", "clasp_middle", "clasp_end", "clasp_pin")}
    for name, mesh in parts.items():
        shells = mesh.split(only_watertight=False)
        assert mesh.is_watertight, name
        assert len(shells) == 1, f"{name} has {len(shells)} shells"
        assert mesh.bounds[0, 2] >= -0.02, f"{name} sits below the bed"
        print(f"{name}: solid, {mesh.volume:.1f} mm^3")

    base, middle, end = parts["clasp_base"], parts["clasp_middle"], parts["clasp_end"]
    end_o, middle_o, base_o = clasp.assemble(base, middle, end, closed=False)
    end_c, middle_c, base_c = clasp.assemble(base, middle, end, closed=True)
    assert clasp.intersection_volume(base_o, middle_o) < 0.05
    assert clasp.intersection_volume(middle_o, end_o) < 0.05
    assert clasp.intersection_volume(base_c, end_c) < 0.05
    assert clasp.intersection_volume(middle_c, end_c) < 0.05

    snap = base_c.intersection(middle_c, engine="manifold")
    assert snap is not None and not snap.is_empty
    assert snap.volume < 5.0
    assert snap.bounds[0, 2] > 2.4 and snap.bounds[1, 2] < 3.8
    assert abs(snap.bounds[0, 1]) > 8.5
    print(f"closed snap engagement: {snap.volume:.2f} mm^3")

    link = clasp.load_link()
    assert clasp.intersection_volume(base_c, seated(link, -12.5)) < 0.05
    assert clasp.intersection_volume(end_c, seated(link, 67.0)) < 0.05
    pulled = clasp.intersection_volume(base_c, seated(link, -14.5))
    assert pulled > 0.5, "female snap detent missing"
    print(f"female detent while withdrawing: {pulled:.2f} mm^3")
    print("verify ok")


if __name__ == "__main__":
    main()
