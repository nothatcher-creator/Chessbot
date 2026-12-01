#!/usr/bin/env python3
"""Generates the Mecha Chameleon textures (requires Pillow).

The hull texture is painted in light greys because the renderer multiplies it by the
live camouflage colour. The glow texture holds the emissive parts (eye lenses,
power conduits, exhaust ports and the energy tongue).

Run from the mod root:  python3 tools/gen_textures.py
"""
import random
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/mechachameleon"
random.seed(7)

# name: (u, v, w, h, d) -- must match MechaChameleonModel.getTexturedModelData()
BOXES = {
    "body": (0, 0, 8, 7, 14),
    "crest": (0, 35, 2, 3, 12),
    "exhaust": (0, 50, 2, 2, 3),
    "head": (0, 21, 7, 7, 7),
    "casque": (28, 21, 3, 3, 6),
    "eye": (44, 0, 2, 3, 3),
    "tongue": (28, 45, 1, 1, 8),
    "tail1": (40, 35, 4, 4, 6),
    "tail2": (46, 21, 3, 3, 5),
    "tail3": (44, 6, 2, 2, 4),
    "leg": (28, 35, 3, 7, 3),
}


def faces(u, v, w, h, d):
    """Standard Minecraft box-UV face rectangles as (x, y, width, height)."""
    return {
        "top": (u + d, v, w, d),
        "bottom": (u + d + w, v, w, d),
        "side_a": (u, v + d, d, h),
        "front": (u + d, v + d, w, h),
        "side_b": (u + d + w, v + d, d, h),
        "back": (u + 2 * d + w, v + d, w, h),
    }


def grey(value, jitter=6):
    g = max(0, min(255, value + random.randint(-jitter, jitter)))
    return (g, g, g, 255)


def fill(img, rect, value, jitter=6):
    x, y, w, h = rect
    for i in range(x, x + w):
        for j in range(y, y + h):
            img.putpixel((i, j), grey(value, jitter))


def panel(img, rect, base=226, seam=150, rivet=112, step=4):
    """Fill a face with plating: seams every `step` px plus corner rivets."""
    x, y, w, h = rect
    fill(img, rect, base)
    for i in range(x, x + w):
        for j in range(y, y + h):
            lx, ly = i - x, j - y
            if (w > 3 and lx % step == step - 1) or (h > 3 and ly % step == step - 1):
                img.putpixel((i, j), grey(seam, 4))
    for (cx, cy) in ((x, y), (x + w - 1, y), (x, y + h - 1), (x + w - 1, y + h - 1)):
        if w > 2 and h > 2:
            img.putpixel((cx, cy), grey(rivet, 2))


def hull():
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    for name, box in BOXES.items():
        for face, rect in faces(*box).items():
            if name == "eye":
                fill(img, rect, 120, 8)
            elif name == "tongue":
                fill(img, rect, 200, 10)
            elif name == "exhaust":
                fill(img, rect, 95, 6)
            elif name == "leg":
                panel(img, rect, base=205, step=3)
                x, y, w, h = rect
                if face not in ("top", "bottom"):  # dark claw feet
                    for i in range(x, x + w):
                        img.putpixel((i, y + h - 1), grey(80, 4))
                        img.putpixel((i, y + h - 2), grey(105, 4))
            else:
                panel(img, rect, step=5 if name == "body" else 4)

    # Mouth seam + jaw line on head front and sides
    hx, hy, hw, hh = faces(*BOXES["head"])["front"]
    for i in range(hx, hx + hw):
        img.putpixel((i, hy + 4), grey(70, 3))
    for side in ("side_a", "side_b"):
        sx, sy, sw, sh = faces(*BOXES["head"])[side]
        for i in range(sx, sx + sw):
            img.putpixel((i, sy + 4), grey(90, 3))

    # Eye rims (dark ring around the lens on the outward faces)
    for side in ("side_a", "side_b"):
        ex, ey, ew, eh = faces(*BOXES["eye"])[side]
        for i in range(ex, ex + ew):
            for j in range(ey, ey + eh):
                img.putpixel((i, j), grey(60, 3))
    return img


def glow():
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    white = (255, 255, 255, 255)
    dim = (150, 150, 150, 255)

    # Eye lenses: bright centre, dimmer cross
    for side in ("side_a", "side_b"):
        ex, ey, ew, eh = faces(*BOXES["eye"])[side]
        cx, cy = ex + ew // 2, ey + eh // 2
        img.putpixel((cx, cy), white)
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            img.putpixel((cx + dx, cy + dy), dim)

    # Power conduits along both body flanks
    for side in ("side_a", "side_b"):
        bx, by, bw, bh = faces(*BOXES["body"])[side]
        for i in range(bx + 1, bx + bw - 1):
            img.putpixel((i, by + 3), white if i % 3 else dim)

    # Crest running lights
    tx, ty, tw, td = faces(*BOXES["crest"])["top"]
    for j in range(ty, ty + td, 2):
        for i in range(tx, tx + tw):
            img.putpixel((i, j), white)

    # Exhaust ports
    xx, xy, xw, xh = faces(*BOXES["exhaust"])["back"]
    for i in range(xx, xx + xw):
        for j in range(xy, xy + xh):
            img.putpixel((i, j), dim)

    # Energy tongue: entirely emissive
    for rect in faces(*BOXES["tongue"]).values():
        x, y, w, h = rect
        for i in range(x, x + w):
            for j in range(y, y + h):
                img.putpixel((i, j), white)
    return img


def camo_core():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    frame, frame_hi = (70, 78, 86, 255), (150, 160, 170, 255)
    for x in range(16):
        for y in range(16):
            dx, dy = abs(x - 7.5), abs(y - 7.5)
            # hexagon-ish: |dx| + |dy|/2 boundary
            r = dx + dy * 0.55
            if r <= 4.2:
                t = r / 4.2
                img.putpixel((x, y), (int(40 + 60 * t), int(255 - 90 * t), int(200 - 60 * t), 255))
            elif r <= 5.6:
                img.putpixel((x, y), frame_hi if y < 8 else frame)
            elif r <= 6.4 and (x + y) % 2 == 0:
                img.putpixel((x, y), frame)
    img.putpixel((6, 6), (230, 255, 250, 255))
    img.putpixel((7, 6), (200, 255, 240, 255))
    return img


def chassis():
    """Item icon: a folded chameleon chassis plate with twin eye lenses."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    dark, mid, light = (52, 60, 66, 255), (120, 132, 140, 255), (196, 206, 212, 255)
    hull = (63, 191, 106, 255)
    # body plate (rounded rectangle)
    for x in range(2, 14):
        for y in range(4, 13):
            if (x in (2, 13)) and (y in (4, 12)):
                continue
            edge = x in (2, 13) or y in (4, 12)
            img.putpixel((x, y), dark if edge else (hull if y < 9 else mid))
    for x in range(3, 13):  # highlight
        img.putpixel((x, 5), light)
    # curled tail on the right
    for (x, y) in ((14, 9), (15, 10), (15, 11), (14, 12), (13, 13), (12, 13), (12, 12)):
        img.putpixel((x, y), dark)
    # crest spikes
    for x in (4, 7, 10):
        img.putpixel((x, 3), dark)
        img.putpixel((x + 1, 2), mid)
    # eye turrets
    for (x, y) in ((3, 7), (6, 7)):
        img.putpixel((x, y), (20, 30, 34, 255))
        img.putpixel((x + 1, y), (48, 255, 224, 255))
    # feet
    for x in (4, 5, 10, 11):
        img.putpixel((x, 13), dark)
    return img


def main():
    (ROOT / "textures/entity").mkdir(parents=True, exist_ok=True)
    (ROOT / "textures/item").mkdir(parents=True, exist_ok=True)
    hull().save(ROOT / "textures/entity/mecha_chameleon.png")
    glow().save(ROOT / "textures/entity/mecha_chameleon_glow.png")
    chassis().save(ROOT / "textures/item/chameleon_chassis.png")
    core = camo_core()
    core.save(ROOT / "textures/item/camo_core.png")
    core.resize((128, 128), Image.NEAREST).save(ROOT / "icon.png")
    print("textures written to", ROOT)


if __name__ == "__main__":
    main()
