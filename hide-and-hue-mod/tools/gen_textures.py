#!/usr/bin/env python3
"""Generates Hide & Hue textures (requires Pillow). Run from the mod root."""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/hideandhue"
INK = (43, 43, 43, 255)


def paint_white():
    # Pure white so paint colours show exactly; the figure gets its shading from lighting.
    return Image.new("RGBA", (16, 16), (255, 255, 255, 255))


def brush():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    wood, wood_dark = (176, 122, 72, 255), (120, 80, 44, 255)
    metal, metal_hi = (150, 156, 164, 255), (214, 218, 224, 255)
    # diagonal handle from bottom-left
    for i in range(0, 8):
        img.putpixel((1 + i, 14 - i), wood)
        img.putpixel((2 + i, 14 - i), wood_dark)
    # ferrule
    for (x, y) in ((9, 6), (10, 5), (10, 6), (9, 5)):
        img.putpixel((x, y), metal)
    img.putpixel((10, 4), metal_hi)
    # bristles with rainbow paint tip
    tip = [(232, 64, 64), (245, 194, 58), (63, 191, 74), (63, 169, 245)]
    pts = [(11, 4), (11, 3), (12, 3), (12, 2), (13, 2), (13, 1), (14, 1), (12, 4), (11, 5)]
    for n, (x, y) in enumerate(pts):
        r, g, b = tip[n % len(tip)]
        img.putpixel((x, y), (r, g, b, 255))
    img.putpixel((14, 0), (232, 64, 64, 255))
    return img


def lens():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rim, glass, shine = (60, 60, 66, 255), (170, 220, 240, 200), (255, 255, 255, 230)
    cx, cy, r = 6.5, 6.5, 5.0
    for x in range(16):
        for y in range(16):
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
            if d <= r - 1.2:
                img.putpixel((x, y), glass)
            elif d <= r:
                img.putpixel((x, y), rim)
    for (x, y) in ((4, 4), (5, 4), (4, 5)):
        img.putpixel((x, y), shine)
    for i in range(4):  # handle
        img.putpixel((10 + i, 10 + i), (110, 72, 40, 255))
        img.putpixel((11 + i, 10 + i), (80, 50, 28, 255))
    return img


def icon():
    """Mod icon: a half-painted blocky figure in front of a block grid."""
    s = 16
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    # background: grass-and-dirt block wall
    for x in range(s):
        for y in range(s):
            if y < 5:
                img.putpixel((x, y), (96, 160, 60, 255) if (x + y) % 3 else (80, 140, 48, 255))
            else:
                img.putpixel((x, y), (134, 96, 67, 255) if (x * 3 + y) % 4 else (116, 82, 56, 255))
    def rect(x0, y0, x1, y1, col):
        for x in range(x0, x1):
            for y in range(y0, y1):
                img.putpixel((x, y), col)
    white = (250, 250, 250, 255)
    # figure: head, body, arms, legs (left half painted like the wall)
    rect(6, 2, 10, 6, white)
    rect(5, 6, 11, 11, white)
    rect(3, 6, 5, 10, white)
    rect(11, 6, 13, 10, white)
    rect(5, 11, 7, 15, white)
    rect(9, 11, 11, 15, white)
    for x in range(3, 8):
        for y in range(2, 15):
            if img.getpixel((x, y)) == white:
                img.putpixel((x, y), (96, 160, 60, 255) if y < 5 else (134, 96, 67, 255))
    rect(7, 3, 8, 4, INK)
    rect(9, 3, 10, 4, INK)
    return img.resize((128, 128), Image.NEAREST)


def main():
    (ROOT / "textures/block").mkdir(parents=True, exist_ok=True)
    (ROOT / "textures/item").mkdir(parents=True, exist_ok=True)
    paint_white().save(ROOT / "textures/block/paint_white.png")
    brush().save(ROOT / "textures/item/paint_brush.png")
    lens().save(ROOT / "textures/item/seeker_lens.png")
    icon().save(ROOT / "icon.png")
    print("textures written")


if __name__ == "__main__":
    main()
