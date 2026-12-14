#!/usr/bin/env python3
"""Build the QuietOS static boot screen and the cropped Windows 7 boot animation."""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
BOOT = ROOT / "boot"
PHOTO = BOOT / "robot.jpg"
GIF = BOOT / "windows7-boot.webp"
FONT = Path("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf")

# Content bounds of the linked Windows 7 boot GIF, with the black bars removed.
WIN_CROP = (58, 89, 235, 352)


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
    photo = Image.open(PHOTO).convert("RGB")
    draw = ImageDraw.Draw(photo)
    # Cover the old boot text so the new screen does not contain a tiny copy of it.
    draw.rectangle((145, 245, 580, 575), fill=(8, 8, 8))
    robot = photo.crop((90, 20, 640, 430))
    canvas = Image.new("RGB", (width, height), (0, 0, 0))
    text_band = max(12, height // 6)
    scale = min((width - 8) / robot.width, (height - text_band - 2) / robot.height)
    size = (max(1, int(robot.width * scale)), max(1, int(robot.height * scale)))
    robot = robot.resize(size, Image.Resampling.LANCZOS)
    canvas.paste(robot, ((width - robot.width) // 2, 1))
    font = ImageFont.truetype(str(FONT), 12 if height >= 96 else 10)
    text = "DVT2 VICTOR"
    box = draw_text_box(text, font)
    tw, th = box[2] - box[0], box[3] - box[1]
    ImageDraw.Draw(canvas).text(((width - tw) / 2, height - th - 2), text, font=font, fill=(210, 224, 176))
    return canvas


def draw_text_box(text, font):
    probe = ImageDraw.Draw(Image.new("RGB", (1, 1)))
    return probe.textbbox((0, 0), text, font=font)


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
