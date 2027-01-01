#!/usr/bin/env python3
"""Write the engineering Vector boot screen.

Developer and DVT units show this rampost screen while they boot:
PROPERTY OF ANKI, NOT FOR SALE, CONFIDENTIAL TEST UNIT,
IF FOUND, CONTACT security@anki.com.

vic-bootAnim loops the RGB565 frames until the eyes start. The red DVT1
square is not part of boot. Boot is silent.
"""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
BOOT = ROOT / "boot"
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
LINES = (
    "PROPERTY OF ANKI",
    "NOT FOR SALE",
    "CONFIDENTIAL TEST",
    "UNIT",
    "IF FOUND, CONTACT",
    "security@anki.com",
)
FRAMES = 2


def render(width, height):
    image = Image.new("RGB", (width, height), (0, 0, 0))
    draw = ImageDraw.Draw(image)
    size = 11 if width >= 184 else 9
    font = ImageFont.truetype(FONT, size)
    heights = []
    widths = []
    for line in LINES:
        box = draw.textbbox((0, 0), line, font=font)
        widths.append(box[2] - box[0])
        heights.append(box[3] - box[1])
    gap = 2
    total = sum(heights) + gap * (len(LINES) - 1)
    y = max(2, (height - total) // 2)
    for line, line_w, line_h in zip(LINES, widths, heights):
        x = max(0, (width - line_w) // 2)
        draw.text((x, y), line, font=font, fill=(220, 235, 230))
        y += line_h + gap
    return image


def write_raw(image, dest):
    width, height = image.size
    pixels = image.load()
    frame = bytearray(width * height * 2)
    for y in range(height):
        for x in range(width):
            r, g, b = pixels[x, y]
            value = ((r >> 3) << 11) | ((g >> 2) << 5) | (b >> 3)
            offset = (y * width + x) * 2
            frame[offset] = value & 0xFF
            frame[offset + 1] = value >> 8
    dest.write_bytes(bytes(frame) * FRAMES)
    image.resize((width * 3, height * 3), Image.NEAREST).save(f"/tmp/dvt1/{dest.stem}.png")
    print(f"wrote {dest.name}: {FRAMES} frames, {dest.stat().st_size} bytes")


def main():
    BOOT.mkdir(parents=True, exist_ok=True)
    write_raw(render(184, 96), BOOT / "boot_anim.raw")
    write_raw(render(160, 80), BOOT / "boot_anim_20.raw")


if __name__ == "__main__":
    main()
