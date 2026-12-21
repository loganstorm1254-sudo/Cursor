#!/usr/bin/env python3
"""Orthographic and isometric STL previews for the G512 nuke keycap."""

from __future__ import annotations

from pathlib import Path

import matplotlib.pyplot as plt
import numpy as np
import trimesh
from mpl_toolkits.mplot3d.art3d import Poly3DCollection

ROOT = Path(__file__).resolve().parent
STL = ROOT / "stl"
OUT = ROOT / "preview"
ART = Path("/opt/cursor/artifacts")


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


def add_mesh(ax, mesh, rgb, offset=(0, 0, 0)):
    verts = mesh.vertices + np.array(offset)
    tris = verts[mesh.faces]
    coll = Poly3DCollection(tris, linewidths=0.04, edgecolors=(0, 0, 0, 0.08))
    coll.set_facecolor(shade(mesh, rgb))
    ax.add_collection3d(coll)


def set_equal(ax, meshes, offsets=None):
    pts = []
    offsets = offsets or [(0, 0, 0)] * len(meshes)
    for mesh, off in zip(meshes, offsets):
        pts.append(mesh.vertices + np.array(off))
    all_pts = np.vstack(pts)
    mins = all_pts.min(axis=0)
    maxs = all_pts.max(axis=0)
    center = (mins + maxs) / 2
    span = (maxs - mins).max() / 2 + 1.5
    ax.set_xlim(center[0] - span, center[0] + span)
    ax.set_ylim(center[1] - span, center[1] + span)
    ax.set_zlim(center[2] - span, center[2] + span)
    ax.set_axis_off()
    ax.set_box_aspect((1, 1, 1))


def render_scene(path: Path, items, elev=22, azim=-55, title=None):
    fig = plt.figure(figsize=(8.2, 8.2), dpi=140)
    ax = fig.add_subplot(111, projection="3d")
    meshes = []
    offsets = []
    for mesh, rgb, offset in items:
        add_mesh(ax, mesh, rgb, offset)
        meshes.append(mesh)
        offsets.append(offset)
    set_equal(ax, meshes, offsets)
    ax.view_init(elev=elev, azim=azim)
    if title:
        ax.set_title(title, pad=8, fontsize=12)
    fig.tight_layout()
    path.parent.mkdir(parents=True, exist_ok=True)
    fig.savefig(path, bbox_inches="tight", facecolor="white")
    plt.close(fig)
    print("wrote", path)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    ART.mkdir(parents=True, exist_ok=True)

    base = load("g512_nuke_base.stl")
    button = load("g512_nuke_button.stl")
    cover = load("g512_nuke_cover.stl")
    closed = load("g512_nuke_assembly_closed.stl")
    opened = load("g512_nuke_assembly_open.stl")
    plate = load("g512_nuke_print_plate.stl")
    gauge = load("g512_mx_stem_gauge.stl")

    black = (0.12, 0.12, 0.13)
    red = (0.78, 0.12, 0.10)
    yellow = (0.92, 0.74, 0.12)
    steel = (0.55, 0.56, 0.58)

    render_scene(
        OUT / "parts.png",
        [
            (base, black, (-22, 0, 0)),
            (button, red, (0, 0, 0)),
            (cover, yellow, (22, 0, 0)),
        ],
        title="Base / button / cover",
    )
    render_scene(
        OUT / "closed.png",
        [
            (base, black, (0, 0, 0)),
            (button, red, (0, 0, 6.50)),
            (cover, yellow, (0, 0, 10.40)),
        ],
        title="Cover closed",
    )
    render_scene(
        OUT / "closed_front.png",
        [
            (base, black, (0, 0, 0)),
            (cover, yellow, (0, 0, 10.40)),
        ],
        elev=12,
        azim=-90,
        title="Cover closed, front",
    )
    render_scene(OUT / "open.png", [(opened, yellow, (0, 0, 0))], elev=24, azim=-55, title="Cover open")
    render_scene(
        OUT / "open_iso.png",
        [(opened, (0.85, 0.55, 0.12), (0, 0, 0))],
        elev=32,
        azim=-40,
        title="Open shield, button exposed",
    )
    render_scene(OUT / "base_underside.png", [(base, black, (0, 0, 0))], elev=-35, azim=-50, title="Housing sits on the plate")
    render_scene(OUT / "button_underside.png", [(button, red, (0, 0, 0))], elev=-40, azim=-50, title="Only the button has the MX stem")
    pressed = load("g512_nuke_assembly_pressed.stl")
    render_scene(
        OUT / "pressed.png",
        [(pressed, (0.85, 0.55, 0.12), (0, 0, 0))],
        elev=28,
        azim=-45,
        title="Inner button pressed, housing stays put",
    )
    render_scene(OUT / "print_plate.png", [(plate, steel, (0, 0, 0))], elev=55, azim=-60, title="Print plate")
    render_scene(OUT / "stem_gauge.png", [(gauge, steel, (0, 0, 0))], elev=40, azim=-70, title="MX stem gauge")

    # Copy key views into artifacts for the walkthrough.
    for name in (
        "closed.png",
        "open.png",
        "open_iso.png",
        "pressed.png",
        "parts.png",
        "base_underside.png",
        "button_underside.png",
        "print_plate.png",
    ):
        data = (OUT / name).read_bytes()
        (ART / f"g512_nuke_v2_{name}").write_bytes(data)


if __name__ == "__main__":
    main()
