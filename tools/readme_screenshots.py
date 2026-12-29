#!/usr/bin/env python3
"""Puts the pages drawn by EnglishScreensTest (app/build/readme) into identical phone frames for the README.

Run the tests first, then this script from the project folder. Needs Pillow.
"""
import re
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

STATUS, BEZEL, RADIUS, WIDTH = 64, 18, 72, 480


root = Path(__file__).resolve().parent.parent
out = root / "docs/screenshots"
names = sorted(set(re.findall(r"docs/screenshots/([\w-]+)\.png", (root / "README.md").read_text())))
for name in names:
    page = Image.open(root / f"app/build/readme/{name}.png").convert("RGB")
    w, h = page.width, page.height + STATUS + 40
    screen = Image.new("RGB", (w, h), page.getpixel((2, 2)))
    screen.paste(page, (0, STATUS))
    d = ImageDraw.Draw(screen)
    d.rectangle((0, STATUS + page.height, w, h), fill=page.getpixel((2, page.height - 3)))
    d.rounded_rectangle((w / 2 - 110, h - 22, w / 2 + 110, h - 14), 4, fill=(150, 156, 166))
    ink = (225, 229, 235)
    d.text((44, 22), "10:30", font=ImageFont.load_default(28), fill=ink)
    d.rounded_rectangle((w - 88, 26, w - 44, 48), 6, outline=ink, width=3)
    d.rectangle((w - 82, 32, w - 58, 42), fill=ink)
    d.rectangle((w - 42, 32, w - 39, 42), fill=ink)
    for i in range(4):
        d.rectangle((w - 138 + i * 10, 44 - i * 6, w - 132 + i * 10, 48), fill=ink)
    big = (w + 2 * BEZEL, h + 2 * BEZEL)
    frame = Image.new("RGBA", big, (0, 0, 0, 0))
    ImageDraw.Draw(frame).rounded_rectangle((0, 0, big[0] - 1, big[1] - 1), RADIUS + BEZEL, fill=(58, 64, 74, 255))
    ImageDraw.Draw(frame).rounded_rectangle((4, 4, big[0] - 5, big[1] - 5), RADIUS + BEZEL - 4, fill=(5, 6, 8, 255))
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w - 1, h - 1), RADIUS, fill=255)
    frame.paste(screen, (BEZEL, BEZEL), mask)
    out.mkdir(parents=True, exist_ok=True)
    frame.resize((WIDTH, round(WIDTH * big[1] / big[0])), Image.LANCZOS).quantize(256, method=Image.Quantize.FASTOCTREE).save(out / f"{name}.png", optimize=True)
print(len(names), "screenshots")
