#!/usr/bin/env python3
"""Turn media/funky-town-fish.mp4 into the Vector boot animation.

vic-bootAnim plays raw RGB565 frames at 24 fps. Both face sizes are written:
184x96 (Santek) and 160x80 (Midas). The whole clip is used, from the start.
"""

import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BOOT = ROOT / "boot"
SRC = ROOT / "media" / "funky-town-fish.mp4"


def encode(width, height, dest):
    subprocess.check_call(
        [
            "ffmpeg",
            "-y",
            "-i",
            str(SRC),
            "-vf",
            (
                f"fps=24,scale={width}:{height}:force_original_aspect_ratio=decrease,"
                f"pad={width}:{height}:(ow-iw)/2:(oh-ih)/2:black,format=rgb565le"
            ),
            "-f",
            "rawvideo",
            str(dest),
        ]
    )
    frame = width * height * 2
    size = dest.stat().st_size
    if size % frame != 0 or size == 0:
        raise SystemExit(f"{dest.name} is {size} bytes, not a whole number of frames")
    print(f"wrote {dest.name}: {size // frame} frames, {size} bytes")


def main():
    if not SRC.exists():
        raise SystemExit(f"Missing {SRC}")
    BOOT.mkdir(parents=True, exist_ok=True)
    encode(184, 96, BOOT / "boot_anim.raw")
    encode(160, 80, BOOT / "boot_anim_20.raw")
    subprocess.check_call(
        [
            "ffmpeg",
            "-y",
            "-i",
            str(SRC),
            "-ac",
            "1",
            "-ar",
            "22050",
            "-sample_fmt",
            "s16",
            str(BOOT / "boot_sound.wav"),
        ]
    )
    print(f"wrote boot_sound.wav: {(BOOT / 'boot_sound.wav').stat().st_size} bytes")


if __name__ == "__main__":
    sys.exit(main() or 0)
