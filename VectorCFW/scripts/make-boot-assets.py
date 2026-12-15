#!/usr/bin/env python3
"""Build the static Property of Anki boot screen and the Windows 7 boot animation.

The static screen is both:
1. written as boot_static.raw for rampost / early boot
2. held as the first frames of boot_anim.raw so the boot animation itself
   starts with a clear static DVT2 screen before Windows plays
"""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
BOOT = ROOT / "boot"
GIF = BOOT / "windows7-boot.webp"
FONT = Path("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf")
FONT_SMALL = Path("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")

# Content bounds of the linked Windows 7 boot GIF, with the black bars removed.
WIN_CROP = (58, 89, 235, 352)

# Hold the static screen for ~3 seconds before Windows (bootAnim is 24 fps).
STATIC_HOLD_FRAMES = 72

# Documented developer boot screen, with the unit line set for this DVT2.
STATIC_LINES = (
    ("PROPERTY OF ANKI", True),
    ("NOT FOR SALE", False),
    ("DVT2 TEST UNIT", True),
    ("IF FOUND, CONTACT", False),
    ("security@anki.com", False),
)
TEXT = (210, 230, 190)


def pack_rgb565(image):
    image = image.convert("RGB")
    width, height = image.size
    out = bytearray()
    pixels = image.load()
    for y in range(height):
        for x in range(width):
            r, g, b = pixels[x, y]
            word = ((r >> 3) << 11) | ((g >> 2) << 5) | (b >> 3)
            out.append(word & 0xFF)
            out.append((word >> 8) & 0xFF)
    return bytes(out)


def fit_on_face(image, width, height):
    image = image.convert("RGB")
    scale = min(width / image.width, height / image.height)
    size = (max(1, round(image.width * scale)), max(1, round(image.height * scale)))
    fitted = Image.new("RGB", (width, height), (0, 0, 0))
    fitted.paste(image.resize(size, Image.Resampling.LANCZOS), ((width - size[0]) // 2, (height - size[1]) // 2))
    return fitted


def largest_fonts(width, height, pad=4, gap=2):
    """Pick the biggest fonts that still fit all lines on the face."""
    probe = ImageDraw.Draw(Image.new("RGB", (1, 1)))
    title = max(10, height // 5)
    while title >= 8:
        body = max(8, title - 4)
        fonts = {
            True: ImageFont.truetype(str(FONT), title),
            False: ImageFont.truetype(str(FONT_SMALL), body),
        }
        sizes = []
        for text, bold in STATIC_LINES:
            box = probe.textbbox((0, 0), text, font=fonts[bold])
            sizes.append((box[2] - box[0], box[3] - box[1]))
        total_h = sum(h for _, h in sizes) + gap * (len(sizes) - 1)
        max_w = max(w for w, _ in sizes)
        if max_w <= width - pad * 2 and total_h <= height - pad * 2:
            return fonts, sizes, gap
        title -= 1
    fonts = {
        True: ImageFont.truetype(str(FONT), 10),
        False: ImageFont.truetype(str(FONT_SMALL), 8),
    }
    sizes = []
    for text, bold in STATIC_LINES:
        box = probe.textbbox((0, 0), text, font=fonts[bold])
        sizes.append((box[2] - box[0], box[3] - box[1]))
    return fonts, sizes, gap


def static_screen(width, height):
    canvas = Image.new("RGB", (width, height), (0, 0, 0))
    draw = ImageDraw.Draw(canvas)
    fonts, sizes, gap = largest_fonts(width, height)
    total = sum(h for _, h in sizes) + gap * (len(sizes) - 1)
    y = max(1, (height - total) // 2)
    for (text, bold), (tw, th) in zip(STATIC_LINES, sizes):
        draw.text(((width - tw) / 2, y), text, font=fonts[bold], fill=TEXT)
        y += th + gap
    return canvas


def windows_frames(width, height):
    anim = Image.open(GIF)
    frames = []
    for index in range(anim.n_frames):
        anim.seek(index)
        crop = anim.convert("RGB").crop(WIN_CROP)
        frames.append(fit_on_face(crop, width, height))
    return frames


def write_raw(path, frames):
    path.write_bytes(b"".join(pack_rgb565(frame) for frame in frames))
    print(f"wrote {path.name}: {len(frames)} frame(s), {path.stat().st_size} bytes")


def main():
    static = static_screen(184, 96)
    static.save(BOOT / "boot-static.png")
    write_raw(BOOT / "boot_static.raw", [static])
    write_raw(BOOT / "boot_static_20.raw", [static_screen(160, 80)])

    # Boot animation: hold the static DVT2 screen, then play Windows.
    win = windows_frames(184, 96)
    held = [static] * STATIC_HOLD_FRAMES + win
    held[STATIC_HOLD_FRAMES // 2].save(BOOT / "boot-anim-preview.png")
    write_raw(BOOT / "boot_anim.raw", held)
    write_raw(
        BOOT / "boot_anim_20.raw",
        [static_screen(160, 80)] * STATIC_HOLD_FRAMES + windows_frames(160, 80),
    )


if __name__ == "__main__":
    main()
