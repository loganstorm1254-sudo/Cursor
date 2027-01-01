#!/usr/bin/env python3
"""Write the DVT1 boot screen: a black face with the red square from VicDVT1.

vic-bootAnim loops RGB565 frames until the eyes start. Two identical frames
are enough for that loop. rampost shows the first frame before vic-bootAnim.
The boot track is left in boot_sound.wav. Eyes after boot stay the normal
Vector eyes.
"""

from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BOOT = ROOT / "boot"

# Measured on VicDVT1.PNG: the square sits upper-left, just left of the eyes.
# Vector's face is 184x96. The smaller panel is 160x80.
SQUARE = {
    (184, 96): (14, 12, 16),
    (160, 80): (12, 10, 14),
}
RED565 = 0xF800
FRAMES = 2


def write_screen(width, height, dest):
    x0, y0, size = SQUARE[(width, height)]
    frame = bytearray(width * height * 2)
    for y in range(y0, y0 + size):
        for x in range(x0, x0 + size):
            offset = (y * width + x) * 2
            frame[offset] = RED565 & 0xFF
            frame[offset + 1] = RED565 >> 8
    dest.write_bytes(bytes(frame) * FRAMES)
    print(f"wrote {dest.name}: {FRAMES} frames, {dest.stat().st_size} bytes")


def main():
    BOOT.mkdir(parents=True, exist_ok=True)
    write_screen(184, 96, BOOT / "boot_anim.raw")
    write_screen(160, 80, BOOT / "boot_anim_20.raw")
    sound = BOOT / "boot_sound.wav"
    if not sound.is_file() or sound.stat().st_size < 1000:
        raise SystemExit(f"Need the existing boot track at {sound}")
    print(f"kept {sound.name}: {sound.stat().st_size} bytes")


if __name__ == "__main__":
    main()
