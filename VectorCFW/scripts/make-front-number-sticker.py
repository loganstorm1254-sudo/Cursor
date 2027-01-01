#!/usr/bin/env python3
"""Write a print-at-actual-size front number sticker for the 42.111 Vector."""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "print"
NUMBER = "01"
DPI = 300


def mm(value):
    return int(round(value * DPI / 25.4))


def font(size):
    return ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", size)


def sticker(width_mm, height_mm):
    width = mm(width_mm)
    height = mm(height_mm)
    image = Image.new("RGB", (width, height), (18, 18, 18))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle(
        (1, 1, width - 2, height - 2),
        radius=mm(1.2),
        outline=(210, 210, 210),
        width=max(2, mm(0.25)),
    )
    text_font = font(mm(5.2))
    box = draw.textbbox((0, 0), NUMBER, font=text_font)
    text_w = box[2] - box[0]
    text_h = box[3] - box[1]
    draw.text(
        ((width - text_w) / 2 - box[0], (height - text_h) / 2 - box[1]),
        NUMBER,
        font=text_font,
        fill=(245, 245, 245),
    )
    return image


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    one = sticker(12, 8)
    one.save(OUT / "front-number-sticker.png")

    page = Image.new("RGB", (mm(210), mm(297)), (255, 255, 255))
    draw = ImageDraw.Draw(page)
    title = font(mm(5))
    body = font(mm(3.4))
    draw.text((mm(14), mm(12)), "Vector front number", font=title, fill=(0, 0, 0))
    draw.text(
        (mm(14), mm(20)),
        "Print at 100% / actual size. Cut on the outline. Stick on the front, below the screen.",
        font=body,
        fill=(0, 0, 0),
    )
    draw.text(
        (mm(14), mm(26)),
        "Keep the camera and the gold sensor uncovered. This label is 01. It is not his programmed serial.",
        font=body,
        fill=(0, 0, 0),
    )

    x0 = mm(14)
    y0 = mm(38)
    gap_x = mm(6)
    gap_y = mm(8)
    for row in range(4):
        for col in range(6):
            x = x0 + col * (one.width + gap_x)
            y = y0 + row * (one.height + gap_y)
            page.paste(one, (x, y))

    page.save(OUT / "front-number-sticker-sheet.png", dpi=(DPI, DPI))
    page.save(OUT / "front-number-sticker-sheet.pdf", resolution=DPI)
    print(OUT / "front-number-sticker-sheet.pdf")


if __name__ == "__main__":
    main()
