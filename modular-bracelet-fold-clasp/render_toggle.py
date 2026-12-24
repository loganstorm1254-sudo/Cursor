#!/usr/bin/env python3
"""Close previews of the slim toggle clasp."""

from __future__ import annotations

import math
from pathlib import Path

import matplotlib.pyplot as plt
import numpy as np
import trimesh
from mpl_toolkits.mplot3d.art3d import Poly3DCollection

import make_clasp as clasp
import make_toggle_clasp as toggle

ROOT = Path(__file__).resolve().parent
STL = ROOT / "stl"
OUT = ROOT / "preview"
OUT.mkdir(exist_ok=True)

RING_RGB = (0.42, 0.46, 0.52)
BAR_RGB = (0.72, 0.58, 0.36)
LINK_RGB = (0.78, 0.78, 0.76)


def load(name: str) -> trimesh.Trimesh:
    mesh = trimesh.load_mesh(STL / name, force="mesh")
    mesh.remove_unreferenced_vertices()
    return mesh


def shade(mesh: trimesh.Trimesh, rgb):
    normals = mesh.face_normals
    light = np.array([0.28, -0.42, 0.86])
    light = light / np.linalg.norm(light)
    intensity = np.clip(normals @ light, 0.28, 1.0)
    colors = np.zeros((len(mesh.faces), 4))
    colors[:, 0] = rgb[0] * intensity
    colors[:, 1] = rgb[1] * intensity
    colors[:, 2] = rgb[2] * intensity
    colors[:, 3] = 1.0
    return colors


def add_mesh(ax, mesh, rgb):
    tris = mesh.vertices[mesh.faces]
    coll = Poly3DCollection(tris, linewidths=0.02, edgecolors=(0, 0, 0, 0.06))
    coll.set_facecolor(shade(mesh, rgb))
    ax.add_collection3d(coll)


def set_tight(ax, meshes, pad=1.4):
    pts = np.vstack([m.vertices for m in meshes])
    mins = pts.min(axis=0)
    maxs = pts.max(axis=0)
    center = (mins + maxs) / 2
    half = (maxs - mins) / 2 + pad
    ax.set_xlim(center[0] - half[0], center[0] + half[0])
    ax.set_ylim(center[1] - half[1], center[1] + half[1])
    ax.set_zlim(center[2] - half[2], center[2] + half[2])
    ax.set_axis_off()
    ax.set_facecolor("#f4f1ea")
    ax.set_box_aspect((half[0] * 2, half[1] * 2, half[2] * 2))


def render(meshes_colors, path, elev=28, azim=-58, title=None):
    fig = plt.figure(figsize=(7.4, 5.2), dpi=150)
    fig.patch.set_facecolor("#f4f1ea")
    ax = fig.add_subplot(111, projection="3d")
    meshes = []
    for mesh, rgb in meshes_colors:
        add_mesh(ax, mesh, rgb)
        meshes.append(mesh)
    set_tight(ax, meshes)
    ax.view_init(elev=elev, azim=azim)
    if title:
        ax.set_title(title, fontsize=12, pad=2, color="#2c2a26")
    fig.tight_layout(pad=0.2)
    fig.savefig(path, bbox_inches="tight", facecolor=fig.get_facecolor(), pad_inches=0.08)
    plt.close(fig)
    print("wrote", path)


def upright(bar: trimesh.Trimesh) -> trimesh.Trimesh:
    posed = bar.copy()
    center = np.array([toggle.BAR_CX, 0.0, toggle.BAR_Z + toggle.BAR_H / 2])
    posed.apply_translation(-center)
    posed.apply_transform(clasp.rotation_matrix(math.pi / 2, [1.0, 0.0, 0.0]))
    posed.apply_translation(center)
    return posed


def place_link(rotate: bool, tx: float) -> trimesh.Trimesh:
    link = clasp.load_link()
    if rotate:
        link.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    link.apply_translation([tx, 0.0, 0.0])
    return link


def main() -> None:
    ring = load("toggle_ring.stl")
    bar = load("toggle_bar.stl")

    printed_ring = ring.copy()
    printed_bar = bar.copy()
    printed_bar.apply_translation([0.0, 22.0, 0.0])
    render(
        [(printed_ring, RING_RGB), (printed_bar, BAR_RGB)],
        OUT / "toggle_sleek_print.png",
        elev=32,
        azim=-52,
        title="Printed parts",
    )

    ready = upright(bar)
    ready.apply_translation([toggle.RING_X - toggle.BAR_CX, 0.0, 12.4])
    render(
        [(ring, RING_RGB), (ready, BAR_RGB)],
        OUT / "toggle_sleek_ready.png",
        elev=24,
        azim=-48,
        title="Bar lined up",
    )

    through = upright(bar)
    through.apply_translation([toggle.RING_X - toggle.BAR_CX, 0.0, 5.4])
    render(
        [(ring, RING_RGB), (through, BAR_RGB)],
        OUT / "toggle_sleek_through.png",
        elev=22,
        azim=-50,
        title="Bar through the ring",
    )

    closed = bar.copy()
    closed.apply_translation([toggle.RING_X - toggle.BAR_CX, 0.0, 0.0])
    render(
        [(ring, RING_RGB), (closed, BAR_RGB)],
        OUT / "toggle_sleek_closed.png",
        elev=34,
        azim=-55,
        title="Closed",
    )
    render(
        [(ring, RING_RGB), (closed, BAR_RGB)],
        OUT / "toggle_sleek_closed_angle.png",
        elev=16,
        azim=28,
        title="Closed, second angle",
    )

    left = place_link(True, -12.5)
    right = place_link(True, 28.6)
    render(
        [(left, LINK_RGB), (ring, RING_RGB), (closed, BAR_RGB), (right, LINK_RGB)],
        OUT / "toggle_sleek_with_links.png",
        elev=30,
        azim=-58,
        title="Closed with links",
    )


if __name__ == "__main__":
    main()
