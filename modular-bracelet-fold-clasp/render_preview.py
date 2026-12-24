
#!/usr/bin/env python3
"""Orthographic and isometric previews of the fold-over clasp."""

from __future__ import annotations

from pathlib import Path

import matplotlib.pyplot as plt
import numpy as np
import trimesh
from matplotlib.collections import PolyCollection
from mpl_toolkits.mplot3d.art3d import Poly3DCollection

import make_clasp as clasp

ROOT = Path(__file__).resolve().parent
STL = ROOT / "stl"
OUT = ROOT / "preview"
OUT.mkdir(exist_ok=True)


def load(name: str) -> trimesh.Trimesh:
    mesh = trimesh.load_mesh(STL / name, force="mesh")
    mesh.remove_unreferenced_vertices()
    return mesh


def shade(mesh: trimesh.Trimesh, rgb):
    normals = mesh.face_normals
    light = np.array([0.35, -0.55, 0.76])
    light = light / np.linalg.norm(light)
    intensity = np.clip(normals @ light, 0.18, 1.0)
    colors = np.zeros((len(mesh.faces), 4))
    colors[:, 0] = rgb[0] * intensity
    colors[:, 1] = rgb[1] * intensity
    colors[:, 2] = rgb[2] * intensity
    colors[:, 3] = 1.0
    return colors


def add_mesh(ax, mesh, rgb):
    tris = mesh.vertices[mesh.faces]
    coll = Poly3DCollection(tris, linewidths=0.03, edgecolors=(0, 0, 0, 0.10))
    coll.set_facecolor(shade(mesh, rgb))
    ax.add_collection3d(coll)


def set_equal(ax, meshes):
    pts = np.vstack([m.vertices for m in meshes])
    mins = pts.min(axis=0)
    maxs = pts.max(axis=0)
    center = (mins + maxs) / 2
    span = (maxs - mins).max() / 2 + 2.0
    ax.set_xlim(center[0] - span, center[0] + span)
    ax.set_ylim(center[1] - span, center[1] + span)
    ax.set_zlim(center[2] - span, center[2] + span)
    ax.set_axis_off()
    ax.set_facecolor("white")


def render(meshes_colors, path, elev=22, azim=-60, title=None):
    fig = plt.figure(figsize=(8.2, 6.2), dpi=140)
    ax = fig.add_subplot(111, projection="3d")
    meshes = []
    for mesh, rgb in meshes_colors:
        add_mesh(ax, mesh, rgb)
        meshes.append(mesh)
    set_equal(ax, meshes)
    ax.view_init(elev=elev, azim=azim)
    if title:
        ax.set_title(title, fontsize=12, pad=0)
    fig.tight_layout()
    fig.savefig(path, bbox_inches="tight", facecolor="white")
    plt.close(fig)
    print("wrote", path)


def render_top(mesh, path, title=None):
    fig, ax = plt.subplots(figsize=(7.2, 5.4), dpi=140)
    tris = mesh.vertices[mesh.faces][:, :, :2]
    order = np.argsort(mesh.triangles_center[:, 2])
    coll = PolyCollection(
        tris[order],
        facecolors=shade(mesh, (0.25, 0.45, 0.72))[order],
        edgecolors=(0, 0, 0, 0.08),
        linewidths=0.05,
    )
    ax.add_collection(coll)
    mn = mesh.vertices[:, :2].min(0) - 2
    mx = mesh.vertices[:, :2].max(0) + 2
    ax.set_xlim(mn[0], mx[0])
    ax.set_ylim(mn[1], mx[1])
    ax.set_aspect("equal")
    ax.axis("off")
    if title:
        ax.set_title(title)
    fig.tight_layout()
    fig.savefig(path, bbox_inches="tight", facecolor="white")
    plt.close(fig)
    print("wrote", path)


def main():
    steel = (0.55, 0.60, 0.66)
    blue = (0.22, 0.42, 0.70)
    teal = (0.18, 0.55, 0.52)
    gold = (0.78, 0.62, 0.28)
    link_rgb = (0.72, 0.74, 0.76)

    base = load("clasp_base.stl")
    middle = load("clasp_middle.stl")
    end = load("clasp_end.stl")
    pin = load("clasp_pin.stl")
    plate = load("print_plate.stl")

    end_o, middle_o, base_o = clasp.assemble(base, middle, end, closed=False)
    end_c, middle_c, base_c = clasp.assemble(base, middle, end, closed=True)

    render([(base, blue)], OUT / "base_iso.png", title="Base frame + female snap")
    render([(middle, teal)], OUT / "middle_iso.png", title="Middle leaf")
    render([(end, gold)], OUT / "end_iso.png", title="End leaf + male snap")
    render(
        [(base_o, blue), (middle_o, teal), (end_o, gold)],
        OUT / "open_iso.png",
        elev=28,
        azim=-55,
        title="Clasp open",
    )
    render(
        [(base_c, blue), (middle_c, teal), (end_c, gold)],
        OUT / "closed_iso.png",
        elev=24,
        azim=-50,
        title="Clasp closed",
    )
    render(
        [(base_c, blue), (middle_c, teal), (end_c, gold)],
        OUT / "closed_side.png",
        elev=6,
        azim=-90,
        title="Clasp closed side",
    )
    render(
        [(base_c, blue), (middle_c, teal), (end_c, gold)],
        OUT / "closed_end.png",
        elev=8,
        azim=0,
        title="Clasp closed end",
    )
    render([(plate, steel)], OUT / "print_plate.png", elev=55, azim=-60, title="Print plate")
    render_top(base, OUT / "base_top.png", "Base top")
    render_top(middle, OUT / "middle_top.png", "Middle top")
    render_top(end, OUT / "end_top.png", "End top")
    render_top(load("clasp_assembly_open.stl"), OUT / "open_top.png", "Open top")
    render_top(load("clasp_assembly_closed.stl"), OUT / "closed_top.png", "Closed top")
    render([(pin, steel)], OUT / "pin_iso.png", title="Hinge pin")

    link = clasp.load_link()
    left = link.copy()
    left.apply_transform(clasp.rotation_matrix(np.pi, [0, 0, 1]))
    left.apply_translation([-12.5, 0, 0])
    right = link.copy()
    right.apply_transform(clasp.rotation_matrix(np.pi, [0, 0, 1]))
    right.apply_translation([67.0, 0, 0])
    render(
        [(base_c, blue), (middle_c, teal), (end_c, gold), (left, link_rgb), (right, link_rgb)],
        OUT / "closed_with_links.png",
        elev=26,
        azim=-48,
        title="Closed clasp with links",
    )


if __name__ == "__main__":
    main()
