#!/usr/bin/env python3
"""Build the static Property of Anki boot screen and the cropped Windows 7 boot animation."""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
BOOT = ROOT / "boot"
GIF = BOOT / "windows7-boot.webp"
FONT = Path("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf")
FONT_SMALL = Path("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")

# Content bounds of the linked Windows 7 boot GIF, with the black bars removed.
WIN_CROP = (58, 89, 235, 352)

# Documented developer boot screen, with the unit line set for this DVT2.
STATIC_LINES = (
    ("PROPERTY OF ANKI", True),
    ("NOT FOR SALE", False),
    ("DVT2 TEST UNIT", True),
    ("IF FOUND, CONTACT", False),
    ("security@anki.com", False),
)
TEXT = (186, 206, 176)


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


def static_screen(width, height):
    canvas = Image.new("RGB", (width, height), (0, 0, 0))
    draw = ImageDraw.Draw(canvas)
    title = 11 if height >= 96 else 9
    body = 9 if height >= 96 else 8
    fonts = {
        True: ImageFont.truetype(str(FONT), title),
        False: ImageFont.truetype(str(FONT_SMALL), body),
    }
    gap = 3 if height >= 96 else 2
    sizes = []
    for text, bold in STATIC_LINES:
        box = draw.textbbox((0, 0), text, font=fonts[bold])
        sizes.append((text, bold, box[2] - box[0], box[3] - box[1]))
    total = sum(item[3] for item in sizes) + gap * (len(sizes) - 1)
    y = max(1, (height - total) // 2)
    for text, bold, tw, th in sizes:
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

    frames = windows_frames(184, 96)
    frames[len(frames) // 2].save(BOOT / "boot-anim-preview.png")
    write_raw(BOOT / "boot_anim.raw", frames)
    write_raw(BOOT / "boot_anim_20.raw", windows_frames(160, 80))


if __name__ == "__main__":
    main()
