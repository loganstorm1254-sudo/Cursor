#!/usr/bin/env python3
"""Previews of the side-release buckle."""

from __future__ import annotations

import math
from pathlib import Path

import matplotlib.pyplot as plt
import numpy as np
import trimesh
from mpl_toolkits.mplot3d.art3d import Poly3DCollection

import make_clasp as clasp

ROOT = Path(__file__).resolve().parent
STL = ROOT / "stl"
OUT = ROOT / "preview"
OUT.mkdir(exist_ok=True)

HOUSE_RGB = (0.42, 0.46, 0.52)
PLUG_RGB = (0.72, 0.58, 0.36)
LINK_RGB = (0.78, 0.78, 0.76)


def load(name: str) -> trimesh.Trimesh:
    mesh = trimesh.load_mesh(STL / name, force="mesh")
    mesh.remove_unreferenced_vertices()
    return mesh


def shade(mesh, rgb):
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
    coll = Poly3DCollection(mesh.vertices[mesh.faces], linewidths=0.02, edgecolors=(0, 0, 0, 0.06))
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


def render(meshes_colors, path, elev=28, azim=-56, title=None):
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


def place_link(tx: float) -> trimesh.Trimesh:
    link = clasp.load_link()
    link.apply_transform(clasp.rotation_matrix(math.pi, [0.0, 0.0, 1.0]))
    link.apply_translation([tx, 0.0, 0.0])
    return link


def main() -> None:
    housing = load("side_release_housing.stl")
    plug = load("side_release_plug.stl")

    printed_plug = plug.copy()
    printed_plug.apply_translation([0.0, 22.0, 0.0])
    render(
        [(housing, HOUSE_RGB), (printed_plug, PLUG_RGB)],
        OUT / "side_release_print.png",
        title="Printed parts",
    )

    open_plug = plug.copy()
    open_plug.apply_translation([16.0, 0.0, 0.0])
    render(
        [(housing, HOUSE_RGB), (open_plug, PLUG_RGB)],
        OUT / "side_release_open.png",
        title="Plug lined up",
    )

    render(
        [(housing, HOUSE_RGB), (plug, PLUG_RGB)],
        OUT / "side_release_closed.png",
        elev=32,
        azim=-52,
        title="Closed",
    )
    render(
        [(housing, HOUSE_RGB), (plug, PLUG_RGB)],
        OUT / "side_release_closed_angle.png",
        elev=14,
        azim=32,
        title="Closed, second angle",
    )

    left = place_link(-12.5)
    right = place_link(29.4)
    render(
        [(left, LINK_RGB), (housing, HOUSE_RGB), (plug, PLUG_RGB), (right, LINK_RGB)],
        OUT / "side_release_with_links.png",
        title="Closed with links",
    )


if __name__ == "__main__":
    main()
