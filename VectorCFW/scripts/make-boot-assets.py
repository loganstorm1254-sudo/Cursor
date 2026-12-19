#!/usr/bin/env python3
"""Build the boot animation from media/boot-photo.png and media/boot-track.mp3.

The photo slowly zooms in while the start of the track plays. vic-bootAnim
plays the raw RGB565 frames at 24 fps. Both face sizes are written.
The clip is capped so the boot files fit on the robot with room to spare.
"""

import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BOOT = ROOT / "boot"
PHOTO = ROOT / "media" / "boot-photo.png"
AUDIO = ROOT / "media" / "boot-track.mp3"
# First minute of the track. The full song is longer than a boot should be.
MAX_SECONDS = 60


def duration_seconds():
    out = subprocess.check_output(
        [
            "ffprobe",
            "-v",
            "error",
            "-show_entries",
            "format=duration",
            "-of",
            "csv=p=0",
            str(AUDIO),
        ],
        text=True,
    )
    return float(out.strip())


def encode(width, height, frames, dest):
    # Pre-scale so zoompan is not chewing a 1500px image for every frame.
    zoom = f"1+0.22*on/{max(frames - 1, 1)}"
    subprocess.check_call(
        [
            "ffmpeg",
            "-y",
            "-i",
            str(PHOTO),
            "-vf",
            (
                "scale=640:640:force_original_aspect_ratio=increase,crop=640:640,"
                f"zoompan=z='{zoom}':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':"
                f"d={frames}:s={width}x{height}:fps=24,format=rgb565le"
            ),
            "-frames:v",
            str(frames),
            "-f",
            "rawvideo",
            str(dest),
        ]
    )
    frame = width * height * 2
    size = dest.stat().st_size
    if size != frames * frame:
        raise SystemExit(f"{dest.name} is {size} bytes, expected {frames * frame}")
    print(f"wrote {dest.name}: {frames} frames, {size} bytes")


def main():
    if not PHOTO.exists() or not AUDIO.exists():
        raise SystemExit(f"Need {PHOTO} and {AUDIO}")
    BOOT.mkdir(parents=True, exist_ok=True)
    seconds = min(duration_seconds(), MAX_SECONDS)
    frames = max(1, int(seconds * 24))
    encode(184, 96, frames, BOOT / "boot_anim.raw")
    encode(160, 80, frames, BOOT / "boot_anim_20.raw")
    subprocess.check_call(
        [
            "ffmpeg",
            "-y",
            "-t",
            f"{frames / 24:.3f}",
            "-i",
            str(AUDIO),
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
