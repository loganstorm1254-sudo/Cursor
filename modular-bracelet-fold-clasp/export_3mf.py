#!/usr/bin/env python3
"""Write a printable 3MF of the fold clasp, pins, and original snap links."""

from __future__ import annotations

import zipfile
from pathlib import Path
from xml.sax.saxutils import escape

import numpy as np
import trimesh

ROOT = Path(__file__).resolve().parent
STL = ROOT / "stl"
OUT = ROOT / "modular_bracelet_fold_clasp.3mf"


def mesh_xml(mesh: trimesh.Trimesh, object_id: int, name: str) -> str:
    verts = "\n".join(
        f'     <vertex x="{v[0]:.5f}" y="{v[1]:.5f}" z="{v[2]:.5f}" />' for v in mesh.vertices
    )
    tris = "\n".join(
        f'     <triangle v1="{int(f[0])}" v2="{int(f[1])}" v3="{int(f[2])}" />' for f in mesh.faces
    )
    return (
        f'  <object id="{object_id}" name="{escape(name)}" type="model">\n'
        f"   <mesh>\n    <vertices>\n{verts}\n    </vertices>\n"
        f"    <triangles>\n{tris}\n    </triangles>\n   </mesh>\n  </object>"
    )


def main() -> None:
    link = trimesh.load_mesh(ROOT / "source" / "original_link.stl", force="mesh")
    parts = [
        ("clasp_base", trimesh.load_mesh(STL / "clasp_base.stl", force="mesh"), (8.0, 96.0)),
        ("clasp_middle", trimesh.load_mesh(STL / "clasp_middle.stl", force="mesh"), (8.0, 70.0)),
        ("clasp_end", trimesh.load_mesh(STL / "clasp_end.stl", force="mesh"), (70.0, 70.0)),
    ]
    pin = trimesh.load_mesh(STL / "clasp_pin.stl", force="mesh")
    pin.apply_transform(trimesh.transformations.rotation_matrix(-np.pi / 2.0, [0.0, 1.0, 0.0]))
    pin.apply_translation([-pin.bounds[0, 0], -pin.bounds[0, 1], -pin.bounds[0, 2]])

    objects = []
    items = []
    oid = 1
    for name, mesh, (x, y) in parts:
        mesh = mesh.copy()
        mesh.apply_translation([x - mesh.bounds[0, 0], y - mesh.bounds[0, 1], -mesh.bounds[0, 2]])
        objects.append(mesh_xml(mesh, oid, name))
        items.append(f'  <item objectid="{oid}" />')
        oid += 1

    for i, y in enumerate((124.0, 130.0)):
        placed = pin.copy()
        placed.apply_translation([78.0, y, 0.0])
        objects.append(mesh_xml(placed, oid, f"clasp_pin_{i + 1}"))
        items.append(f'  <item objectid="{oid}" />')
        oid += 1

    for row in range(3):
        for col in range(4):
            placed = link.copy()
            placed.apply_translation(
                [
                    8.0 + col * 20.0 - placed.bounds[0, 0],
                    8.0 + row * 20.0 - placed.bounds[0, 1],
                    -placed.bounds[0, 2],
                ]
            )
            objects.append(mesh_xml(placed, oid, f"bracelet_link_{row * 4 + col + 1}"))
            items.append(f'  <item objectid="{oid}" />')
            oid += 1

    model = (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<model unit="millimeter" xml:lang="en-US" '
        'xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02">\n'
        ' <metadata name="Title">Modular bracelet fold clasp</metadata>\n'
        " <resources>\n"
        + "\n".join(objects)
        + "\n </resources>\n <build>\n"
        + "\n".join(items)
        + "\n </build>\n</model>\n"
    )
    content_types = """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
 <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
 <Default Extension="model" ContentType="application/vnd.ms-package.3dmanufacturing-3dmodel+xml"/>
</Types>
"""
    rels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
 <Relationship Target="/3D/3dmodel.model" Id="rel0" Type="http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel"/>
</Relationships>
"""
    with zipfile.ZipFile(OUT, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("[Content_Types].xml", content_types)
        zf.writestr("_rels/.rels", rels)
        zf.writestr("3D/3dmodel.model", model)
    print("wrote", OUT, "objects", oid - 1)


if __name__ == "__main__":
    main()
