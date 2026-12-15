#!/usr/bin/env python3
"""High-precision solid of the Anker shell in the reference photos.

Units are millimetres. The photos have no scale bar, so the model is scaled
from the molded screw bosses: the small posts are Ø5.80 mm with a Ø2.20 mm
pilot, which is the usual size for an M2.6 self-tapping screw. Every other
feature is placed from the plan-view and face photos relative to those posts.

The wide thin opening is a USB-C bezel:
    9.00 x 3.20 mm, corner radius 0.50 mm
(USB Type-C receptacle nose envelope).

Wall is a uniform 1.80 mm offset of the outer loft (OpenCascade intersection
offset), with a 2.40 mm deep rim rabbet that leaves a 1.05 mm lip.

Mesh export uses 0.008 mm linear deflection and 0.05 rad angular deflection.
The STEP file is the exact NURBS solid.
"""

from __future__ import annotations

import math
import os
import sys
import time

from build123d import (
    Axis,
    Box,
    BuildPart,
    BuildSketch,
    Cylinder,
    Kind,
    Locations,
    Plane,
    Pos,
    RectangleRounded,
    Rot,
    Superellipse,
    Torus,
    export_step,
    export_stl,
    fillet,
    loft,
    mirror,
)

# --- primary dimensions -------------------------------------------------------
WALL = 1.80
ORDER = 3.25
# (z, full width along X, full height along Y). Crown is +Z, rim at z=0.
SECTIONS = [
    (0.0, 70.00, 64.00),
    (1.6, 69.80, 63.80),
    (4.2, 69.10, 63.15),
    (8.0, 67.20, 61.40),
    (12.2, 63.80, 58.20),
    (16.2, 58.60, 53.50),
    (19.6, 53.40, 48.80),
    (22.2, 49.40, 45.30),
    (23.8, 47.20, 43.40),
    (24.90, 46.40, 42.70),
]
HEIGHT = SECTIONS[-1][0]

# Screw bosses. (x, y, od, id, z_free_end). Free end faces the open rim.
BOSSES = [
    (0.0, 0.0, 9.60, 3.80, 5.6),     # centre tube, through to the face
    (-16.2, 1.2, 5.80, 2.20, 8.4),   # left, cross-recess
    (-13.2, -12.6, 5.50, 2.20, 9.2),
    (14.6, -5.6, 5.60, 2.20, 8.8),
    (17.0, -14.0, 5.20, 2.05, 10.0),
]
# Through openings in the crown. (x, y, w, h, corner radius)
OPENINGS = [
    (-3.6, 16.6, 16.4, 2.15, 0.55),  # long slot under the comb rib
    (5.4, 11.2, 9.00, 3.20, 0.50),   # USB-C
    (14.2, 6.2, 5.20, 5.20, 0.45),   # square window
    (12.2, 0.4, 7.40, 3.30, 0.40),   # lower horizontal window
    (-8.6, -8.8, 4.70, 7.10, 0.40),  # vertical window
]
PINHOLES = [
    (16.4, 13.2, 2.35),  # LED / locating hole
]


def _loft_superellipse(sections, order, points) -> object:
    with BuildPart() as bp:
        for z, w, h in sections:
            with BuildSketch(Plane.XY.offset(z)):
                Superellipse(w, h, order, point_count=points)
        loft()
    return bp.part.solid()


def _rounded_prism(x, y, w, h, radius, z0, z1):
    radius = min(radius, w / 2 - 0.05, h / 2 - 0.05)
    with BuildPart() as bp:
        with BuildSketch(Plane.XY.offset(z0)):
            with Locations((x, y)):
                RectangleRounded(w, h, radius)
        extrude_amount = z1 - z0
        # extrude is available as a function inside the builder via the
        # pending sketch. Use the builder's extrude.
        from build123d import extrude

        extrude(amount=extrude_amount)
    return bp.part


def _rib(x0, y0, x1, y1, thick, z0, z1):
    dx, dy = x1 - x0, y1 - y0
    length = math.hypot(dx, dy)
    angle = math.degrees(math.atan2(dy, dx))
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    cz = (z0 + z1) / 2
    return Pos(cx, cy, cz) * Rot(0, 0, angle) * Box(length, thick, z1 - z0)


def build_shell(points: int = 28):
    t0 = time.time()
    print("lofting outer skin...", flush=True)
    outer = _loft_superellipse(SECTIONS, ORDER, points)

    print("offsetting 1.80 mm wall...", flush=True)
    bottom = outer.faces().sort_by(Axis.Z)[0]
    shell = outer.offset_3d(
        openings=[bottom], thickness=-WALL, kind=Kind.INTERSECTION, tolerance=0.002
    )
    shape = shell

    def fuse(feature, label):
        nonlocal shape
        t = time.time()
        shape = shape + feature
        n = len(shape.solids())
        flag = "" if n == 1 else f"  ** {n} SOLIDS **"
        print(f"  + {label:18s} {time.time() - t:5.2f}s{flag}", flush=True)

    def cut(feature, label):
        nonlocal shape
        t = time.time()
        shape = shape - feature
        n = len(shape.solids())
        flag = "" if n == 1 else f"  ** {n} SOLIDS **"
        print(f"  - {label:18s} {time.time() - t:5.2f}s{flag}", flush=True)

    # Side clip ear. The plan-view photos show one deep shroud on the rim
    # with a slot through it, and a smaller catch opposite.
    print("adding ears, bosses, ribs...", flush=True)
    # Rounded lug on the rim, blended by a fillet on the cylinder edges.
    # It matches the deep shroud on one side of the plan-view photos.
    ear = Pos(-36.8, -0.8, 8.4) * Cylinder(9.2, 13.2)
    ear = fillet(ear.edges(), radius=2.6)
    fuse(ear, "clip ear")

    ear_small = Pos(32.6, 15.2, 6.2) * Cylinder(4.4, 7.2)
    ear_small = fillet(ear_small.edges(), radius=1.5)
    fuse(ear_small, "small catch")

    # Bosses. A 0.8 mm conical foot is included by overlapping a short
    # wider cylinder into the ceiling so the root is thicker than the post.
    for i, (x, y, od, _id, z_free) in enumerate(BOSSES):
        post = Pos(x, y, (z_free + 23.4) / 2) * Cylinder(od / 2, 23.4 - z_free)
        foot = Pos(x, y, 22.2) * Cylinder(od / 2 + 0.70, 2.6)
        fuse(post + foot, f"boss {i}")

    # Rectangular port frames on the inner crown, proud of the ceiling.
    for i, (x, y, w, h, r) in enumerate(OPENINGS):
        outer_w, outer_h = w + 2.6, h + 2.6
        frame = _rounded_prism(x, y, outer_w, outer_h, r + 0.6, 19.2, 23.3)
        hole = _rounded_prism(x, y, w + 0.4, h + 0.4, r, 18.6, 23.6)
        fuse(frame - hole, f"frame {i}")

    # Stiffening ribs from the centre tube out toward the posts.
    for i, (x1, y1) in enumerate([(-16.2, 1.2), (14.6, -5.6), (-13.2, -12.6)]):
        # stop short of the centre hole and the post
        scale = 0.55
        fuse(_rib(x1 * 0.28, y1 * 0.28, x1 * scale, y1 * scale, 1.25, 19.0, 23.2), f"rib {i}")

    # Comb along the inner edge of the long slot. Nine teeth, 1.15 mm thick.
    for i in range(9):
        x = -11.2 + i * 1.85
        fuse(Pos(x, 13.55, 21.2) * Box(1.05, 2.4, 3.6), f"tooth {i}")

    # Two rim snap hooks. The bar runs from well inside the cavity to
    # outside the wall, so the union always bites the shell. A short wider
    # barb sits on the inner end.
    def radial_box(angle_deg, r0, r1, thick, z0, z1):
        a = math.radians(angle_deg)
        rmid = (r0 + r1) / 2
        cx, cy = rmid * math.cos(a), rmid * math.sin(a)
        return Pos(cx, cy, (z0 + z1) / 2) * Rot(0, 0, angle_deg) * Box(r1 - r0, thick, z1 - z0)

    for i, angle_deg in enumerate((128.0, -62.0)):
        fuse(
            radial_box(angle_deg, 18.0, 38.0, 1.30, 2.4, 8.6)
            + radial_box(angle_deg, 16.5, 21.0, 2.15, 1.9, 3.5),
            f"hook {i}",
        )

    # Hooks are deliberately run through the wall. Clip anything that
    # sticks out past the outer skin, but keep the two ears.
    print("clipping to the outer skin...", flush=True)
    t = time.time()
    shape = shape & (outer + ear + ear_small)
    print(f"  & clip {time.time() - t:5.2f}s  solids={len(shape.solids())}", flush=True)

    print("cutting openings...", flush=True)
    # Rim rabbet: 2.40 mm deep, leaving a 1.05 mm lip.
    rabbet = _loft_superellipse(
        [(-0.2, 70.0 - 2.10, 64.0 - 2.10), (2.45, 70.0 - 2.10, 64.0 - 2.10)],
        ORDER,
        points,
    )
    cut(rabbet, "rim rabbet")

    for i, (x, y, w, h, r) in enumerate(OPENINGS):
        cut(_rounded_prism(x, y, w, h, r, 16.0, HEIGHT + 1.2), f"opening {i}")

    for i, (x, y, od, id_, z_free) in enumerate(BOSSES):
        # pilot from the free end. Centre tube is drilled through the crown.
        z_top = HEIGHT + 1.0 if i == 0 else z_free + (od * 1.15)
        cut(Pos(x, y, (z_free - 0.4 + z_top) / 2) * Cylinder(id_ / 2, z_top - z_free + 0.4), f"pilot {i}")

    for i, (x, y, d) in enumerate(PINHOLES):
        cut(Pos(x, y, 18.0) * Cylinder(d / 2, 10.0), f"pinhole {i}")

    # Phillips recess in the free end of the left boss, as in the plan photo.
    bx, by = BOSSES[1][0], BOSSES[1][1]
    zc = BOSSES[1][4] + 0.35
    cut(Pos(bx, by, zc) * Box(2.50, 0.42, 0.9), "phillips a")
    cut(Pos(bx, by, zc) * Box(0.42, 2.50, 0.9), "phillips b")

    # Slot through the clip ear and a shallow channel on its outer end.
    cut(Pos(-40.2, -0.8, 8.6) * Box(14.0, 2.80, 8.8), "ear slot")
    cut(Pos(34.4, 15.2, 6.2) * Box(7.2, 1.70, 5.2), "catch slot")

    # Rim notch opposite the ear.
    cut(Pos(24.5, -22.5, 1.2) * Box(5.5, 4.0, 2.8), "rim notch")

    # Exterior indicator arc, half-round, 0.45 mm deep, only on the crown.
    smile = Pos(0.6, -3.2, HEIGHT + 0.02) * Torus(15.5, 0.46)
    smile = smile & (Pos(0.6, -12.5, HEIGHT) * Box(26.0, 14.0, 3.0))
    cut(smile, "indicator arc")

    # Light lead-in on the USB-C opening, 0.25 mm deep on the outer face.
    ux, uy, uw, uh, ur = OPENINGS[1]
    cut(
        _rounded_prism(ux, uy, uw + 0.50, uh + 0.50, ur + 0.25, HEIGHT - 0.28, HEIGHT + 0.6),
        "usbc lead-in",
    )

    solids = list(shape.solids())
    print(f"{len(solids)} solid(s) after booleans, build {time.time() - t0:.1f}s", flush=True)
    solids.sort(key=lambda s: s.volume, reverse=True)
    for i, s in enumerate(solids):
        b = s.bounding_box()
        print(
            f"  [{i}] vol {s.volume:.2f}  "
            f"X {b.min.X:.1f}..{b.max.X:.1f}  "
            f"Y {b.min.Y:.1f}..{b.max.Y:.1f}  "
            f"Z {b.min.Z:.1f}..{b.max.Z:.1f}  valid={s.is_valid}",
            flush=True,
        )
    if len(solids) != 1:
        raise SystemExit("boolean left extra solids; fix the feature that split the body")
    solid = solids[0]
    print(f"solid volume {solid.volume:.1f} mm^3", flush=True)
    return solid


def orient_for_print(solid):
    """Crown on the bed, rim up, bosses growing upward."""
    flipped = mirror(solid, about=Plane.XY)
    zmin = flipped.bounding_box().min.Z
    return Pos(0, 0, -zmin) * flipped


def render_views(solid, out_dir: str):
    """Orthographic z-buffer previews so the mesh can be checked by eye."""
    import numpy as np
    from PIL import Image, ImageDraw

    os.makedirs(out_dir, exist_ok=True)
    verts, tris = solid.tessellate(0.08, 0.25)
    v = np.array([[p.X, p.Y, p.Z] for p in verts], dtype=np.float64)
    f = np.array(tris, dtype=np.int32)
    print(f"preview mesh {len(v)} verts {len(f)} tris", flush=True)

    def rot(az_deg, el_deg, pts):
        """Orbit camera. Screen X/Y, depth is the axis toward the camera."""
        az, el = math.radians(az_deg), math.radians(el_deg)
        ca, sa = math.cos(az), math.sin(az)
        ce, se = math.cos(el), math.sin(el)
        x, y, z = pts[:, 0], pts[:, 1], pts[:, 2]
        # yaw around Z, then pitch around X
        x1 = ca * x + sa * y
        y1 = -sa * x + ca * y
        z1 = z
        y2 = ce * y1 - se * z1
        z2 = se * y1 + ce * z1
        # camera looks along -Z in this frame when el=90 (from +Z)
        return np.stack([x1, -y2, z2], axis=1)

    # (azimuth deg, elevation deg). Elevation 90 looks straight down +Z.
    views = {
        "interior": (0, -90),  # up into the bowl
        "crown": (0, 90),      # down onto the outer face
        "side": (90, 0),
        "iso": (32, 24),
    }
    for name, (az, el) in views.items():
        p = rot(az, el, v)
        # orthographic
        xy = p[:, :2]
        z = p[:, 2]
        minxy = xy.min(axis=0)
        maxxy = xy.max(axis=0)
        span = (maxxy - minxy).max()
        scale = 900 / span
        centre = (minxy + maxxy) / 2
        pix = (xy - centre) * scale
        pix[:, 1] *= -1
        pix += np.array([520, 520])
        W = H = 1040
        im = Image.new("RGB", (W, H), (32, 34, 38))
        draw = ImageDraw.Draw(im)
        tri_pts = pix[f]
        tri_z = z[f].mean(axis=1)
        order = np.argsort(tri_z)  # painter: far first
        light = np.array([0.25, 0.45, 0.86])
        light = light / np.linalg.norm(light)
        for i in order:
            pts = tri_pts[i]
            e1 = pts[1] - pts[0]
            e2 = pts[2] - pts[0]
            area = e1[0] * e2[1] - e1[1] * e2[0]
            if area >= 0:
                continue
            n = np.cross(p[f[i][1]] - p[f[i][0]], p[f[i][2]] - p[f[i][0]])
            nn = np.linalg.norm(n) + 1e-9
            shade = 0.28 + 0.72 * max(0.0, float(np.dot(n / nn, light)))
            col = (int(176 * shade + 28), int(182 * shade + 26), int(188 * shade + 24))
            draw.polygon([tuple(pts[0]), tuple(pts[1]), tuple(pts[2])], fill=col)
        im.save(os.path.join(out_dir, f"{name}.png"))
        print(" wrote", name, flush=True)


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "/tmp/anker"
    os.makedirs(out, exist_ok=True)
    points = int(os.environ.get("SHELL_POINTS", "28"))
    solid = build_shell(points=points)
    bb = solid.bounding_box()
    print(
        f"bbox X {bb.min.X:.2f}..{bb.max.X:.2f}  "
        f"Y {bb.min.Y:.2f}..{bb.max.Y:.2f}  "
        f"Z {bb.min.Z:.2f}..{bb.max.Z:.2f}"
    )

    preview = os.environ.get("SHELL_PREVIEW", "1") == "1"
    if preview:
        render_views(solid, os.path.join(out, "preview"))

    printable = orient_for_print(solid)
    # settle on the XY plane
    pbb = printable.bounding_box()
    print(
        f"print bbox X {pbb.min.X:.2f}..{pbb.max.X:.2f}  "
        f"Y {pbb.min.Y:.2f}..{pbb.max.Y:.2f}  "
        f"Z {pbb.min.Z:.2f}..{pbb.max.Z:.2f}  vol {printable.volume:.1f}"
    )

    stl_path = os.path.join(out, "anker_shell.stl")
    step_path = os.path.join(out, "anker_shell.step")
    tol = float(os.environ.get("SHELL_TOL", "0.008"))
    ang = float(os.environ.get("SHELL_ANG", "0.05"))
    print(f"writing STEP...", flush=True)
    export_step(printable, step_path)
    print(f"writing STL tol={tol} ang={ang}...", flush=True)
    t = time.time()
    export_stl(printable, stl_path, tolerance=tol, angular_tolerance=ang)
    sz = os.path.getsize(stl_path)
    print(f"STL {sz/1e6:.2f} MB in {time.time()-t:.1f}s -> {stl_path}")
    print(f"STEP -> {step_path}")


if __name__ == "__main__":
    main()
