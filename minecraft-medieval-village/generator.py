#!/usr/bin/env python3
"""Generates a Minecraft Java datapack that builds a walled medieval village + castle.

The whole map is first modelled in a numpy voxel grid, then emitted as merged
/fill commands split across many scheduled functions.
"""
import math, os, random, shutil, sys, json
import numpy as np

OUT = sys.argv[1] if len(sys.argv) > 1 else "out"
NS = "medieval"
W, D = 160, 160          # x, z size
Y0, YH = 40, 112         # model covers y in [Y0, Y0+YH)
WATER_LOW = 63           # lower river surface
WATER_HIGH = 68          # upper river surface (above the waterfall)
FALL_Z = 30              # last z row of the upper river

rng = random.Random(1234)

# ----------------------------------------------------------------- world model
class World:
    def __init__(self):
        self.a = np.zeros((W, YH, D), dtype=np.uint16)
        self.pal = ["air"]
        self.idx = {"air": 0}
        self.entities = []     # commands run at the very end
        self.items = []        # container contents
    def id(self, s):
        if s.startswith("minecraft:"):
            s = s[10:]
        if s not in self.idx:
            self.idx[s] = len(self.pal); self.pal.append(s)
        return self.idx[s]
    def inb(self, x, y, z):
        return 0 <= x < W and Y0 <= y < Y0 + YH and 0 <= z < D
    def set(self, x, y, z, s):
        if self.inb(x, y, z):
            self.a[x, y - Y0, z] = self.id(s)
    def get(self, x, y, z):
        if not self.inb(x, y, z): return "air"
        return self.pal[self.a[x, y - Y0, z]]
    def fill(self, x1, y1, z1, x2, y2, z2, s):
        xa, xb = sorted((x1, x2)); ya, yb = sorted((y1, y2)); za, zb = sorted((z1, z2))
        xa, za = max(xa, 0), max(za, 0); xb, zb = min(xb, W - 1), min(zb, D - 1)
        ya, yb = max(ya, Y0), min(yb, Y0 + YH - 1)
        if xa > xb or ya > yb or za > zb: return
        self.a[xa:xb + 1, ya - Y0:yb - Y0 + 1, za:zb + 1] = self.id(s)
    def hollow(self, x1, y1, z1, x2, y2, z2, s):
        self.fill(x1, y1, z1, x2, y2, z1, s); self.fill(x1, y1, z2, x2, y2, z2, s)
        self.fill(x1, y1, z1, x1, y2, z2, s); self.fill(x2, y1, z1, x2, y2, z2, s)
    def is_air(self, x, y, z):
        return self.get(x, y, z) == "air"

w = World()

DIRS = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}
OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}
LEFT = {"north": "west", "west": "south", "south": "east", "east": "north"}

def stairs(mat, facing, half="bottom"):
    return f"{mat}_stairs[facing={facing},half={half}]"

def door(x, y, z, facing, mat="oak", hinge="left"):
    w.set(x, y, z, f"{mat}_door[facing={facing},half=lower,hinge={hinge},open=false]")
    w.set(x, y + 1, z, f"{mat}_door[facing={facing},half=upper,hinge={hinge},open=false]")

def bed(x, y, z, facing, color="red"):
    dx, dz = DIRS[facing]
    w.set(x, y, z, f"{color}_bed[facing={facing},part=foot]")
    w.set(x + dx, y, z + dz, f"{color}_bed[facing={facing},part=head]")

def chest(x, y, z, facing, items=()):
    w.set(x, y, z, f"chest[facing={facing}]")
    for i, (it, n) in enumerate(items):
        w.items.append(f"item replace block {x} {y} {z} container.{i} with minecraft:{it} {n}")

def barrel(x, y, z, items=()):
    w.set(x, y, z, "barrel[facing=up]")
    for i, (it, n) in enumerate(items):
        w.items.append(f"item replace block {x} {y} {z} container.{i} with minecraft:{it} {n}")

def armor_stand(x, y, z, yaw, gear=(), arms=True):
    tag = f"mvs{len(w.entities)}"
    w.entities.append(f"summon armor_stand {x + .5} {y} {z + .5} {{Rotation:[{yaw}f,0f],ShowArms:{'1b' if arms else '0b'},NoBasePlate:1b,Tags:[\"{tag}\",\"medieval\"]}}")
    for slot, it in gear:
        w.entities.append(f"item replace entity @e[type=armor_stand,tag={tag},limit=1] {slot} with minecraft:{it}")

def summon(kind, x, y, z, nbt=""):
    extra = "Tags:[\"medieval\"]" + ("," + nbt if nbt else "")
    w.entities.append(f"summon {kind} {x + .5} {y} {z + .5} {{{extra}}}")

def smooth(t):
    t = max(0.0, min(1.0, t)); return t * t * (3 - 2 * t)

# ----------------------------------------------------------------- terrain
def make_noise(seed, cell):
    r = random.Random(seed)
    g = {}
    def val(ix, iz):
        k = (ix, iz)
        if k not in g: g[k] = r.uniform(-1, 1)
        return g[k]
    def n(x, z):
        fx, fz = x / cell, z / cell
        ix, iz = math.floor(fx), math.floor(fz)
        tx, tz = smooth(fx - ix), smooth(fz - iz)
        a = val(ix, iz) + (val(ix + 1, iz) - val(ix, iz)) * tx
        b = val(ix, iz + 1) + (val(ix + 1, iz + 1) - val(ix, iz + 1)) * tx
        return a + (b - a) * tz
    return n

n1, n2 = make_noise(7, 26), make_noise(11, 9)

def river_cx(z):
    return 42 + 6 * math.sin(z * 0.045 + 0.3)

def river_d(x, z):
    return abs(x - river_cx(z))

def upper(z):
    return z <= FALL_Z

def water_top(z):
    return WATER_HIGH if upper(z) else WATER_LOW

# plots: (x1,z1,x2,z2, level, margin, blend)
PLOTS = []
def plot(x1, z1, x2, z2, level=64, margin=2, blend=6):
    PLOTS.append((x1, z1, x2, z2, level, margin, blend))

CASTLE = (98, 4, 154, 60)
plot(*CASTLE, 72, 2, 14)
plot(64, 16, 84, 52)            # church
plot(64, 56, 82, 74)            # blacksmith
plot(84, 74, 118, 110)          # market
plot(5, 90, 28, 142)            # training grounds

HOUSES_E = [  # x1,z1,x2,z2, door side
    (120, 78, 128, 85, "west"), (120, 92, 128, 99, "west"), (132, 80, 140, 87, "south"),
    (132, 96, 140, 103, "west"), (88, 116, 96, 123, "east"), (88, 130, 96, 137, "east"),
    (106, 116, 114, 123, "west"), (106, 132, 114, 139, "west"), (122, 116, 130, 123, "north"),
    (124, 134, 132, 141, "north"), (68, 84, 76, 91, "east"), (66, 104, 74, 111, "east"),
    (66, 120, 74, 127, "east"),
]
HOUSES_W = [(7, 42, 15, 49, "east"), (7, 62, 15, 69, "east"), (7, 76, 15, 83, "east")]
FARMS = [(8, 52, 20, 59), (28, 62, 32, 76), (28, 40, 37, 52)]
for (x1, z1, x2, z2, _) in HOUSES_E + HOUSES_W:
    plot(x1 - 1, z1 - 1, x2 + 1, z2 + 1)
for (x1, z1, x2, z2) in FARMS:
    plot(x1, z1, x2, z2, 64, 1, 4)

HILLS = [(146, 146, 16, 7), (150, 104, 13, 5), (14, 152, 12, 4), (60, 140, 14, 4)]

def natural_h(x, z):
    h = 64 + 2.2 * n1(x, z) + 1.0 * n2(x, z)
    hl = smooth((40 - z) / 12) * smooth((66 - x) / 12)   # north-west highland
    h += 6 * hl
    for (cx, cz, r, hh) in HILLS:
        d = math.hypot(x - cx, z - cz)
        h += hh * smooth(1 - d / r)
    return h

def rect_dist(x, z, x1, z1, x2, z2):
    dx = max(x1 - x, 0, x - x2); dz = max(z1 - z, 0, z - z2)
    return math.hypot(dx, dz)

H = np.zeros((W, D), dtype=int)
for x in range(W):
    for z in range(D):
        h = natural_h(x, z)
        for (x1, z1, x2, z2, lvl, m, b) in PLOTS:
            d = rect_dist(x, z, x1, z1, x2, z2)
            if d <= m: wgt = 1
            elif d < m + b: wgt = smooth(1 - (d - m) / b)
            else: continue
            h = h + (lvl - h) * wgt
        # river banks
        d = river_d(x, z)
        wt = water_top(z)
        if d < 12:
            h = min(h, wt + 1 + max(0, d - 3.5) * 0.7)
            if d <= 5.5: h = max(h, wt + 1)
        H[x, z] = int(round(h))

# channel columns: bed top for river
CH = {}
for z in range(2, 158):
    for x in range(W):
        d = river_d(x, z)
        if d <= 3.2:
            if upper(z):
                bedy = WATER_HIGH - 2              # flat solid bed (tunnel runs under it)
            else:
                bedy = WATER_LOW - 4 + int(d >= 1.6) + int(d >= 2.6)
            CH[(x, z)] = bedy

# ---- write terrain into model
for x in range(W):
    for z in range(D):
        h = H[x, z]
        if (x, z) in CH:
            bedy = CH[(x, z)]
            w.fill(x, Y0, z, x, bedy - 1, z, "stone")
            w.set(x, bedy, z, "dirt" if upper(z) else rng.choice(["gravel", "gravel", "clay", "dirt"]))
            continue
        w.fill(x, Y0, z, x, h - 4, z, "stone")
        w.fill(x, h - 3, z, x, h - 1, z, "dirt")
        steep = max(abs(h - H[min(x + 1, W - 1), z]), abs(h - H[max(x - 1, 0), z]),
                    abs(h - H[x, min(z + 1, D - 1)]), abs(h - H[x, max(z - 1, 0)]))
        d = river_d(x, z)
        if steep >= 3:
            top = rng.choice(["stone", "andesite", "stone", "cobblestone"])
        elif d < 5 and not upper(z):
            top = "sand"
        elif d < 5:
            top = "coarse_dirt"
        else:
            top = "grass_block[snowy=false]"
        w.set(x, h, z, top)

def surf(x, z):
    """y of the top solid ground block at column."""
    return CH.get((x, z), H[x, z]) if (x, z) in CH else H[x, z]

# ----------------------------------------------------------------- roads
ROAD_CELLS = set()
def road(points, width=3, block="dirt_path"):
    for (ax, az), (bx, bz) in zip(points, points[1:]):
        steps = int(max(abs(bx - ax), abs(bz - az))) + 1
        for i in range(steps + 1):
            t = i / steps
            px, pz = ax + (bx - ax) * t, az + (bz - az) * t
            r = width // 2
            for ox in range(-r, r + 1):
                for oz in range(-r, r + 1):
                    x, z = int(round(px)) + ox, int(round(pz)) + oz
                    if (x, z) in CH or not (4 <= x < 156 and 4 <= z < 156): continue
                    ROAD_CELLS.add((x, z))
                    if w.get(x, H[x, z] + 1, z) == "air":
                        b = block if block != "dirt_path" or rng.random() > .12 else rng.choice(["coarse_dirt", "gravel"])
                        w.set(x, H[x, z], z, b)

road([(100, 158), (100, 108)])                          # south gate -> market
road([(112, 76), (125, 66), (125, 58)])                  # market -> castle gate
road([(86, 90), (84, 90), (84, 54), (74, 54), (74, 51)]) # market -> blacksmith/church
road([(86, 97), (24, 97)])                              # market -> training (bridge 1)
road([(84, 58), (24, 58)])                              # bridge 2
road([(24, 40), (24, 97)])                              # west road

# ----------------------------------------------------------------- bridges
def bridge(z1, z2, xa, xb):
    deck = WATER_LOW + 2
    for x in range(xa, xb + 1):
        for z in range(z1, z2 + 1):
            w.fill(x, deck + 1, z, x, deck + 4, z, "air")
            w.set(x, deck, z, "spruce_planks")
        w.set(x, deck + 1, z1, "spruce_fence"); w.set(x, deck + 1, z2, "spruce_fence")
    # support pillars at the ends of channel
    for x in (xa + 3, xb - 3):
        for z in (z1, z2):
            w.fill(x, WATER_LOW - 4, z, x, deck - 1, z, "stripped_spruce_log[axis=y]")
    for x in (xa, xb):
        w.set(x, deck + 1, z1, "spruce_fence"); w.set(x, deck + 1, z2, "spruce_fence")
        w.set(x, deck + 2, z1, "lantern[hanging=false]"); w.set(x, deck + 2, z2, "lantern[hanging=false]")
    # ramps: stairs from ground to deck at both ends
    for x, f in ((xa - 1, "east"), (xb + 1, "west")):
        for z in range(z1 + 1, z2):
            gh = H[x, z]
            if gh < deck:
                w.fill(x, gh, z, x, deck - 1, z, "spruce_planks")
                w.set(x, deck, z, stairs("spruce", f))
    # keep the deck gaps open for walking (remove railing on the road row)
for args in ((96, 98, 30, 43), (57, 59, 37, 50)):
    bridge(*args)
# open both ends of the bridges (fences only on the sides)
for (z1, z2, xa, xb) in ((96, 98, 30, 43), (57, 59, 37, 50)):
    for x in (xa, xb):
        w.set(x, WATER_LOW + 3, z1 + 1, "air")

# ----------------------------------------------------------------- generic building helpers
def gable_roof(x1, z1, x2, z2, y, mat="spruce", fillmat="spruce_planks", along=None):
    """Roof over footprint (walls) x1..x2,z1..z2 starting with eaves at height y."""
    if along is None:
        along = "x" if (x2 - x1) >= (z2 - z1) else "z"
    if along == "x":
        lo, hi, i = z1 - 1, z2 + 1, 0
        while lo <= hi:
            yy = y + i
            if lo == hi:
                w.fill(x1 - 1, yy, lo, x2 + 1, yy, lo, f"{mat}_slab[type=bottom]")
                w.fill(x1, yy - 1, lo, x2, yy - 1, lo, fillmat)
                break
            w.fill(x1 - 1, yy, lo, x2 + 1, yy, lo, stairs(mat, "south"))
            w.fill(x1 - 1, yy, hi, x2 + 1, yy, hi, stairs(mat, "north"))
            if lo + 1 <= hi - 1:
                w.fill(x1, yy, lo + 1, x1, yy, hi - 1, fillmat)
                w.fill(x2, yy, lo + 1, x2, yy, hi - 1, fillmat)
            lo += 1; hi -= 1; i += 1
        return y + i
    else:
        lo, hi, i = x1 - 1, x2 + 1, 0
        while lo <= hi:
            yy = y + i
            if lo == hi:
                w.fill(lo, yy, z1 - 1, lo, yy, z2 + 1, f"{mat}_slab[type=bottom]")
                w.fill(lo, yy - 1, z1, lo, yy - 1, z2, fillmat)
                break
            w.fill(lo, yy, z1 - 1, lo, yy, z2 + 1, stairs(mat, "east"))
            w.fill(hi, yy, z1 - 1, hi, yy, z2 + 1, stairs(mat, "west"))
            if lo + 1 <= hi - 1:
                w.fill(lo + 1, yy, z1, hi - 1, yy, z1, fillmat)
                w.fill(lo + 1, yy, z2, hi - 1, yy, z2, fillmat)
            lo += 1; hi -= 1; i += 1
        return y + i

def foundation(x1, z1, x2, z2, y0, mat="cobblestone"):
    w.fill(x1, y0 - 4, z1, x2, y0, z2, mat)
    w.fill(x1, y0 + 1, z1, x2, y0 + 12, z2, "air")

def ring_cells(x1, z1, x2, z2):
    """interior cells next to the walls (walls at x1,x2,z1,z2)."""
    cells = []
    for x in range(x1 + 1, x2):
        cells.append((x, z1 + 1, "south")); cells.append((x, z2 - 1, "north"))
    for z in range(z1 + 2, z2 - 1):
        cells.append((x1 + 1, z, "east")); cells.append((x2 - 1, z, "west"))
    return cells

FLOWERS = ["poppy", "dandelion", "cornflower", "azure_bluet", "oxeye_daisy", "allium", "red_tulip", "orange_tulip"]

def house(x1, z1, x2, z2, side, y0=64, seed=0):
    r = random.Random(seed)
    wall = r.choice(["white_terracotta", "smooth_sandstone", "white_terracotta", "mushroom_stem"])
    beam = r.choice(["dark_oak", "spruce", "oak"])
    roof = r.choice(["spruce", "dark_oak", "dark_oak", "brick"])
    roof_fill = {"spruce": "spruce_planks", "dark_oak": "dark_oak_planks", "brick": "bricks"}[roof]
    foundation(x1, z1, x2, z2, y0)
    yt = y0 + 4
    w.hollow(x1, y0 + 1, z1, x2, yt, z2, wall)
    for (cx, cz) in ((x1, z1), (x1, z2), (x2, z1), (x2, z2)):
        w.fill(cx, y0, cz, cx, yt, cz, f"{beam}_log[axis=y]")
    w.fill(x1, yt, z1, x2, yt, z1, f"stripped_{beam}_log[axis=x]"); w.fill(x1, yt, z2, x2, yt, z2, f"stripped_{beam}_log[axis=x]")
    w.fill(x1, yt, z1 + 1, x1, yt, z2 - 1, f"stripped_{beam}_log[axis=z]"); w.fill(x2, yt, z1 + 1, x2, yt, z2 - 1, f"stripped_{beam}_log[axis=z]")
    w.fill(x1 + 1, y0, z1 + 1, x2 - 1, y0, z2 - 1, f"{beam}_planks")
    w.fill(x1 + 1, yt + 1, z1 + 1, x2 - 1, yt + 1, z2 - 1, f"{beam}_planks")   # ceiling
    # windows
    for x in range(x1 + 2, x2 - 1, 3):
        for z in (z1, z2):
            w.fill(x, y0 + 2, z, x, y0 + 3, z, "glass_pane")
    for z in range(z1 + 2, z2 - 1, 3):
        for x in (x1, x2):
            w.fill(x, y0 + 2, z, x, y0 + 3, z, "glass_pane")
    # door
    if side in ("north", "south"):
        dx, dz = (x1 + x2) // 2, (z1 if side == "north" else z2)
    else:
        dx, dz = (x1 if side == "west" else x2), (z1 + z2) // 2
    ox, oz = DIRS[side]
    door(dx, y0 + 1, dz, side, beam)
    # lantern by the door, step
    lx, lz = dx + ox + (oz != 0), dz + oz + (ox != 0)
    w.set(dx + ox, H[dx + ox, dz + oz] if 0 <= dx + ox < W else y0, dz + oz, "cobblestone")
    # roof
    gable_roof(x1, z1, x2, z2, yt + 1, roof, roof_fill)
    # chimney
    cx, cz = x2 - 1, z1 + 1
    top = yt + 1 + (min(x2 - x1, z2 - z1) + 2) // 2 + 1
    w.fill(cx, yt + 1, cz, cx, top, cz, "bricks"); w.set(cx, top + 1, cz, "campfire[lit=true,signal_fire=false,facing=north]")
    # interior
    inner = [c for c in ring_cells(x1, z1, x2, z2)
             if abs(c[0] - (dx - ox)) + abs(c[1] - (dz - oz)) > 1]
    r.shuffle(inner)
    used = set()
    def take(cond=lambda c: True):
        for c in inner:
            if (c[0], c[1]) not in used and cond(c):
                used.add((c[0], c[1])); return c
        return None
    # bed: two cells along the same wall
    for c in inner:
        x, z, f = c
        along = (1, 0) if f in ("north", "south") else (0, 1)
        n2_ = (x + along[0], z + along[1])
        if (x, z) in used or n2_ in used: continue
        if any((n2_[0], n2_[1]) == (cc[0], cc[1]) and cc[2] == f for cc in inner):
            face = "east" if along == (1, 0) else "south"
            bed(x, y0 + 1, z, face, r.choice(["red", "blue", "green", "yellow", "light_blue", "brown"]))
            used.update({(x, z), n2_}); break
    stuff = [("crafting_table", None), ("furnace", "f"), ("chest", "c"), ("barrel", None),
             ("bookshelf", None), ("smoker", "f"), ("composter", None), ("cauldron", None)]
    for blk, kind in stuff[: 4 + r.randint(0, 3)]:
        c = take()
        if not c: break
        x, z, f = c
        if kind == "f": w.set(x, y0 + 1, z, f"{blk}[facing={f},lit=false]")
        elif kind == "c": chest(x, y0 + 1, z, f, [("bread", r.randint(3, 9)), ("apple", r.randint(1, 5)), ("torch", 8)])
        elif blk == "barrel": barrel(x, y0 + 1, z, [("wheat", 12), ("potato", 6)])
        else: w.set(x, y0 + 1, z, blk)
        if blk in ("crafting_table", "barrel", "bookshelf") and r.random() < .7:
            w.set(x, y0 + 2, z, "potted_" + r.choice(["poppy", "dandelion", "fern", "red_tulip", "cornflower"]))
    # table with two chairs in the middle
    mx, mz = (x1 + x2) // 2, (z1 + z2) // 2
    if w.get(mx, y0 + 1, mz) == "air":
        w.set(mx, y0 + 1, mz, f"{beam}_fence"); w.set(mx, y0 + 2, mz, f"{beam}_pressure_plate")
        for (ddx, f) in ((-1, "west"), (1, "east")):
            if w.get(mx + ddx, y0 + 1, mz) == "air":
                w.set(mx + ddx, y0 + 1, mz, stairs(beam, f))
    w.set(mx, yt, mz, "lantern[hanging=true]")
    # carpet rug
    for x in range(mx - 1, mx + 2):
        for z in range(mz + 1, mz + 3):
            if z < z2 and w.get(x, y0 + 1, z) == "air":
                w.set(x, y0 + 1, z, r.choice(["red_carpet", "brown_carpet"]))
    # flower boxes under front windows
    for x in range(x1 + 2, x2 - 1, 3):
        for z, oz2 in ((z1, -1), (z2, 1)):
            if w.get(x, y0 + 1, z + oz2) == "air" and w.get(x, y0 + 2, z) == "glass_pane":
                w.set(x, y0 + 1, z + oz2, f"{beam}_trapdoor[facing={'north' if oz2 < 0 else 'south'},half=top,open=false]")

# ----------------------------------------------------------------- outer wall
def outer_wall():
    perim = set()
    for x in range(2, 158):
        for z in (2, 3, 156, 157): perim.add((x, z))
    for z in range(2, 158):
        for x in (2, 3, 156, 157): perim.add((x, z))
    for (x, z) in perim:
        h = H[x, z]
        outer = x in (2, 157) or z in (2, 157)
        if (x, z) in CH:
            wt = water_top(z)
            w.fill(x, wt + 2, z, x, max(h, wt + 1) + 5, z, "stone_bricks")
            if not outer:
                w.fill(x, CH[(x, z)] + 1, z, x, wt + 1, z, "iron_bars[waterlogged=true]")
                w.set(x, wt + 1, z, "iron_bars[waterlogged=false]")
            top = max(h, wt + 1) + 5
        else:
            w.fill(x, h - 3, z, x, h + 4, z, rng.choice(["stone_bricks"] * 5 + ["mossy_stone_bricks", "cracked_stone_bricks", "cobblestone"]))
            top = h + 4
        if outer and ((x + z) % 2 == 0):
            w.set(x, top + 1, z, "stone_brick_wall")
        if not outer and (x + z) % 12 == 0 and x not in (3, 156) or (not outer and (x + z) % 12 == 0 and z not in (3, 156)):
            pass
    # torches on the inner face every 12 blocks
    for x in range(8, 152, 12):
        for z, f in ((4, "south"), (155, "north")):
            if (x, z) not in CH and w.get(x, H[x, z] + 3, z) == "air":
                w.set(x, H[x, z] + 3, z, f"wall_torch[facing={f}]")
    for z in range(8, 152, 12):
        for x, f in ((4, "east"), (155, "west")):
            if (x, z) not in CH and w.get(x, H[x, z] + 3, z) == "air":
                w.set(x, H[x, z] + 3, z, f"wall_torch[facing={f}]")
    # corner towers
    for (cx, cz) in ((1, 1), (154, 1), (1, 154), (154, 154)):
        base = int(min(H[min(max(x, 0), W - 1), min(max(z, 0), D - 1)] for x in range(cx, cx + 5) for z in range(cz, cz + 5)))
        top = int(max(H[min(max(x, 0), W - 1), min(max(z, 0), D - 1)] for x in range(cx, cx + 5) for z in range(cz, cz + 5))) + 8
        w.fill(cx, base - 3, cz, cx + 4, top, cz + 4, "stone_bricks")
        w.fill(cx + 1, top - 3, cz + 1, cx + 3, top, cz + 3, "air")
        w.fill(cx + 1, top - 4, cz + 1, cx + 3, top - 4, cz + 3, "spruce_planks")
        for (x, z) in ((cx, cz), (cx + 2, cz), (cx + 4, cz), (cx, cz + 2), (cx + 4, cz + 2), (cx, cz + 4), (cx + 2, cz + 4), (cx + 4, cz + 4)):
            w.set(x, top + 1, z, "stone_bricks")
        w.set(cx + 2, top - 3, cz + 2, "lantern[hanging=false]")
    # south gatehouse
    gx1, gx2 = 95, 105
    base = int(min(H[x, z] for x in range(gx1, gx2 + 1) for z in range(152, 159)))
    top = base + 10
    w.fill(gx1, base - 3, 153, gx2, top, 158, "stone_bricks")
    w.fill(98, base + 1, 153, 102, base + 5, 158, "air")       # passage
    for x in range(98, 103):
        w.fill(x, base - 1, 153, x, base, 158, "cobblestone")
        w.set(x, base + 5, 157, "iron_bars")                    # raised portcullis
    w.fill(gx1 + 1, top - 3, 154, gx2 - 1, top, 157, "air")    # upper guard room
    w.fill(gx1 + 1, top - 4, 154, gx2 - 1, top - 4, 157, "spruce_planks")
    for x in range(gx1, gx2 + 1, 2):
        w.set(x, top + 1, 153, "stone_bricks"); w.set(x, top + 1, 158, "stone_bricks")
    for x in (gx1 + 1, gx2 - 1):
        w.fill(x, top - 2, 158, x, top - 1, 158, "glass_pane")
    w.set(100, top - 3, 155, "lantern[hanging=false]")
    for x in (97, 103):
        w.set(x, base + 3, 152, "wall_torch[facing=north]".replace("north", "north"))
        w.set(x, base + 3, 159, "wall_torch[facing=south]")
    # ladder from inside to the wall walk and up to guard room
    for y in range(base + 1, top - 3):
        w.set(94, y, 155, "ladder[facing=west]")
    w.set(95, top - 4, 155, "spruce_planks")
    w.fill(95, top - 3, 155, 95, top - 2, 155, "air")
    # banners on gate
    w.set(97, base + 4, 152, "red_wall_banner[facing=north]"); w.set(103, base + 4, 152, "red_wall_banner[facing=north]")
    # extra ladders up to the wall walk around the perimeter
    for (x, z, f) in ((40, 4, "south"), (130, 155, "north"), (4, 120, "east"), (155, 70, "west")):
        if (x, z) in CH: continue
        h = H[x, z]
        tx, tz = x - DIRS[f][0], z - DIRS[f][1]
        for y in range(h + 1, H[tx, tz] + 5):
            w.set(x, y, z, f"ladder[facing={f}]")

# ----------------------------------------------------------------- church
def church():
    y0 = 64
    x1, x2, z1, z2 = 68, 80, 22, 44      # nave
    foundation(x1, z1, x2, z2, y0, "stone_bricks")
    yt = y0 + 10
    w.hollow(x1, y0 + 1, z1, x2, yt, z2, "stone_bricks")
    # buttresses
    for z in range(z1, z2 + 1, 4):
        for x, ox in ((x1 - 1, -1), (x2 + 1, 1)):
            w.fill(x, y0 - 2, z, x, y0 + 6, z, "stone_bricks")
            w.set(x, y0 + 7, z, stairs("stone_brick", "east" if ox < 0 else "west"))
    w.fill(x1 + 1, y0, z1 + 1, x2 - 1, y0, z2 - 1, "polished_andesite")
    for x in range(x1 + 1, x2):
        for z in range(z1 + 1, z2):
            if (x + z) % 2 == 0: w.set(x, y0, z, "polished_diorite")
    # tall stained glass windows
    colors = ["blue", "red", "yellow", "purple", "light_blue", "orange"]
    for i, z in enumerate(range(z1 + 3, z2 - 1, 4)):
        c = colors[i % len(colors)]
        for x in (x1, x2):
            w.fill(x, y0 + 3, z, x, y0 + 7, z, f"{c}_stained_glass_pane")
    # rose window on the north wall
    mx = (x1 + x2) // 2
    for dx in range(-3, 4):
        for dy in range(-3, 4):
            if dx * dx + dy * dy <= 10:
                c = "yellow" if dx * dx + dy * dy <= 1 else ("red" if dx * dx + dy * dy <= 5 else "blue")
                w.set(mx + dx, y0 + 6 + dy, z1, f"{c}_stained_glass")
    # roof (ridge along z)
    gable_roof(x1, z1, x2, z2, yt + 1, "dark_oak", "stone_bricks", along="z")
    # apse platform + altar
    w.fill(x1 + 1, y0 + 1, z1 + 1, x2 - 1, y0 + 1, z1 + 4, "polished_andesite")
    w.fill(x1 + 1, y0 + 1, z1 + 5, x2 - 1, y0 + 1, z1 + 5, stairs("polished_andesite", "north"))
    w.fill(mx - 2, y0 + 2, z1 + 2, mx + 2, y0 + 2, z1 + 2, "chiseled_quartz_block")
    w.set(mx - 2, y0 + 3, z1 + 2, "candle[candles=3,lit=true]"); w.set(mx + 2, y0 + 3, z1 + 2, "candle[candles=3,lit=true]")
    w.set(mx, y0 + 3, z1 + 2, "gold_block")
    w.set(mx - 1, y0 + 3, z1 + 2, "white_candle[candles=1,lit=true]"); w.set(mx + 1, y0 + 3, z1 + 2, "white_candle[candles=1,lit=true]")
    w.set(mx, y0 + 2, z1 + 4, "lectern[facing=south,has_book=false]")
    for x in (x1 + 1, x2 - 1):
        w.set(x, y0 + 2, z1 + 1, "potted_lily_of_the_valley")
    # red carpet aisle
    for z in range(z1 + 6, z2):
        w.set(mx, y0 + 1, z, "red_carpet")
    # pews facing the altar (north)
    for z in range(z1 + 8, z2 - 2, 2):
        for x in list(range(x1 + 2, mx - 1)) + list(range(mx + 2, x2 - 1)):
            w.set(x, y0 + 1, z, stairs("spruce", "south"))
    # chandeliers
    for z in (z1 + 9, z1 + 16):
        w.fill(mx, yt - 2, z, mx, yt - 1, z, "dark_oak_fence")
        w.set(mx, yt - 3, z, "lantern[hanging=true]")
    for z in range(z1 + 3, z2 - 1, 4):
        for x, f in ((x1 + 1, "east"), (x2 - 1, "west")):
            w.set(x, y0 + 5, z + 2, f"wall_torch[facing={f}]")
    # bell tower at the south end
    tx1, tx2, tz1, tz2 = 71, 77, 44, 50
    foundation(tx1, tz1, tx2, tz2, y0, "stone_bricks")
    ty = y0 + 22
    w.hollow(tx1, y0 + 1, tz1, tx2, ty, tz2, "stone_bricks")
    w.fill(tx1 + 1, y0, tz1 + 1, tx2 - 1, y0, tz2 - 1, "polished_andesite")
    w.fill(tx1 + 1, y0 + 1, tz1, tx2 - 1, y0 + 10, tz1, "air")   # open into nave
    w.fill(tx1 + 1, y0 + 1, tz1, tx2 - 1, y0 + 1, tz1, "air")
    # double door at the front
    door(73, y0 + 1, tz2, "south", "dark_oak", "left"); door(74, y0 + 1, tz2, "south", "dark_oak", "right")
    door(75, y0 + 1, tz2, "south", "dark_oak", "right")
    w.fill(73, y0 + 3, tz2, 75, y0 + 4, tz2, "air"); w.fill(73, y0 + 3, tz2, 75, y0 + 4, tz2, "orange_stained_glass_pane")
    # belfry floor + openings
    bf = y0 + 16
    w.fill(tx1 + 1, bf, tz1 + 1, tx2 - 1, bf, tz2 - 1, "spruce_planks")
    for (xa, za, xb, zb) in ((73, tz1, 75, tz1), (73, tz2, 75, tz2), (tx1, 46, tx1, 48), (tx2, 46, tx2, 48)):
        w.fill(xa, bf + 1, za, xb, bf + 4, zb, "air")
        w.fill(xa, bf + 1, za, xb, bf + 1, zb, "stone_brick_wall")
    w.set(74, bf + 4, 47, "bell[attachment=ceiling,facing=north]")
    w.fill(74, bf + 5, 47, 74, ty - 1, 47, "dark_oak_fence")
    w.fill(tx1 + 1, ty, tz1 + 1, tx2 - 1, ty, tz2 - 1, "stone_bricks")
    # ladder up the inside west wall to the belfry
    w.fill(tx1 + 1, bf, 49, tx1 + 1, bf, 49, "air")
    for y in range(y0 + 1, bf + 1):
        w.set(tx1 + 1, y, 49, "ladder[facing=east]")
    # spire
    for i in range(4):
        w.hollow(tx1 + i, ty + 1 + i * 2, tz1 + i, tx2 - i, ty + 2 + i * 2, tz2 - i, "dark_oak_planks")
    w.fill(74, ty + 9, 47, 74, ty + 11, 47, "dark_oak_fence"); w.set(74, ty + 12, 47, "gold_block")
    for x in (72, 76):
        w.set(x, y0 + 3, 51, "wall_torch[facing=south]")
    # graveyard / garden east of church
    for z in range(26, 44, 3):
        for x in (83,):
            if H[x, z] == 64:
                w.set(x, 65, z, rng.choice(["cobblestone_wall", "mossy_cobblestone_wall"]))
                w.set(x + 1, 65, z, rng.choice(FLOWERS))

# ----------------------------------------------------------------- blacksmith
def blacksmith():
    y0 = 64
    x1, x2, z1, z2 = 66, 80, 60, 72
    foundation(x1, z1, x2, z2, y0, "cobblestone")
    w.fill(x1, y0, z1, x2, y0, z2, "stone_bricks")
    yt = y0 + 5
    # back half enclosed (storage + living), front half (workshop) open towards road (east)
    w.hollow(x1, y0 + 1, z1, x2, yt, z2, "cobblestone")
    w.fill(x1 + 1, y0 + 1, z1, x2, yt - 1, z1, "air")      # north wall opened
    w.fill(x2, y0 + 1, z1 + 1, x2, yt - 1, 66, "air")      # east wall open on workshop half
    for (x, z) in ((x2, z1), (x2, 63), (x2, 66), (x1 + 4, z1), (x1 + 8, z1), (x1, z1)):
        w.fill(x, y0 + 1, z, x, yt, z, "spruce_log[axis=y]")
    w.fill(x1, yt, z1, x2, yt, z1, "stripped_spruce_log[axis=x]")
    w.fill(x2, yt, z1, x2, yt, z2, "stripped_spruce_log[axis=z]")
    w.fill(x1, yt - 1, z1, x1, yt - 1, z1, "spruce_log[axis=y]")
    # dividing wall between workshop (z<=66) and storage (z>=67)
    w.fill(x1 + 1, y0 + 1, 67, x2 - 1, yt, 67, "spruce_planks")
    door(74, y0 + 1, 67, "south", "spruce")
    door(x2, y0 + 1, 70, "east", "spruce")
    w.fill(x1 + 1, y0, 68, x2 - 1, y0, z2 - 1, "spruce_planks")
    w.fill(x1, yt + 1, z1, x2, yt + 1, z2, "spruce_planks")
    gable_roof(x1, z1, x2, z2, yt + 1, "dark_oak", "dark_oak_planks", along="x")
    # forge in NW corner with chimney
    w.fill(x1 + 1, y0 + 1, z1 + 1, x1 + 3, y0 + 2, z1 + 3, "bricks")
    w.set(x1 + 2, y0 + 2, z1 + 2, "lava_cauldron")
    w.set(x1 + 2, y0 + 2, z1 + 3, "air"); w.set(x1 + 2, y0 + 1, z1 + 3, "blast_furnace[facing=south,lit=true]")
    w.fill(x1 + 1, y0 + 3, z1 + 1, x1 + 3, yt, z1 + 1, "bricks")
    w.fill(x1 + 1, y0 + 3, z1 + 2, x1 + 1, yt, z1 + 3, "bricks"); w.fill(x1 + 3, y0 + 3, z1 + 2, x1 + 3, yt, z1 + 3, "bricks")
    w.fill(x1 + 1, y0 + 4, z1 + 3, x1 + 3, yt, z1 + 3, "bricks")
    chim_top = yt + 9
    w.fill(x1 + 1, yt + 1, z1 + 1, x1 + 3, chim_top, z1 + 3, "bricks")
    w.set(x1 + 2, chim_top + 1, z1 + 2, "campfire[lit=true,signal_fire=true,facing=north]")
    # workshop equipment
    w.set(x1 + 5, y0 + 1, z1 + 2, "anvil[facing=east]"); w.set(x1 + 7, y0 + 1, z1 + 2, "chipped_anvil[facing=east]")
    w.set(x1 + 5, y0 + 1, z1 + 5, "smithing_table"); w.set(x1 + 6, y0 + 1, z1 + 5, "grindstone[face=floor,facing=north]")
    w.set(x1 + 1, y0 + 1, z1 + 5, "blast_furnace[facing=east,lit=false]"); w.set(x1 + 1, y0 + 2, z1 + 5, "furnace[facing=east,lit=true]")
    w.set(x1 + 1, y0 + 1, z1 + 4, "water_cauldron[level=3]")
    w.set(x1 + 9, y0 + 1, z1 + 5, "stonecutter[facing=north]")
    chest(x1 + 1, y0 + 1, z1 + 6 - 0, "east", [("iron_ingot", 32), ("gold_ingot", 8), ("coal", 48), ("iron_sword", 1), ("iron_pickaxe", 1)])
    w.set(x1 + 10, y0 + 1, z1 + 1, "coal_block"); w.set(x1 + 11, y0 + 1, z1 + 1, "coal_block"); w.set(x1 + 10, y0 + 2, z1 + 1, "coal_block")
    w.set(x1 + 12, y0 + 1, z1 + 1, "iron_block")
    w.set(x2 - 1, y0 + 1, z1 + 1, "barrel[facing=up]")
    # tool rack (armor stands) on the open front
    armor_stand(x2 - 1, y0 + 1, 64, 90, [("armor.head", "iron_helmet"), ("armor.chest", "iron_chestplate"), ("armor.legs", "iron_leggings"), ("armor.feet", "iron_boots"), ("weapon.mainhand", "iron_sword")])
    armor_stand(x2 - 1, y0 + 1, 62, 90, [("armor.head", "chainmail_helmet"), ("armor.chest", "chainmail_chestplate"), ("weapon.mainhand", "iron_axe"), ("weapon.offhand", "shield")])
    w.set(x1 + 8, yt, z1 + 3, "lantern[hanging=true]"); w.set(x1 + 5, yt, z1 + 4, "lantern[hanging=true]")
    # storage room
    for x in range(x1 + 1, x2 - 1, 2):
        barrel(x, y0 + 1, z2 - 1, [("iron_ore", 16), ("coal", 16)])
        w.set(x + 1, y0 + 1, z2 - 1, "barrel[facing=up]")
        w.set(x, y0 + 2, z2 - 1, "barrel[facing=up]")
    bed(x1 + 1, y0 + 1, 68, "south", "brown")
    w.set(x1 + 2, y0 + 1, 68, "crafting_table")
    w.set(x1 + 1, y0 + 1, 70, "barrel[facing=up]")
    w.set(76, yt, 70, "lantern[hanging=true]")
    for x in (70, 73, 76):
        w.fill(x, y0 + 2, z2, x, y0 + 3, z2, "glass_pane")
    w.fill(x1, y0 + 2, 69, x1, y0 + 3, 70, "glass_pane")
    # hidden trapdoor? (parkour hint) - a hay pile outside
    w.set(x2 + 1, y0 + 1, 72, "hay_block[axis=y]")
    w.set(x2 + 2, y0 + 1, 71, "hay_block[axis=x]")

# ----------------------------------------------------------------- market
def market():
    y0 = 64
    x1, x2, z1, z2 = 86, 116, 76, 108
    for x in range(x1, x2 + 1):
        for z in range(z1, z2 + 1):
            w.set(x, y0, z, rng.choice(["stone_bricks", "stone_bricks", "cobblestone", "andesite", "mossy_stone_bricks", "polished_andesite"]))
            w.fill(x, y0 + 1, z, x, y0 + 8, z, "air")
    # fountain
    cx, cz = 101, 92
    w.fill(cx - 3, y0, cz - 3, cx + 3, y0 + 1, cz + 3, "stone_bricks")
    w.fill(cx - 2, y0, cz - 2, cx + 2, y0, cz + 2, "stone_bricks")
    w.fill(cx - 2, y0 + 1, cz - 2, cx + 2, y0 + 1, cz + 2, "water")
    w.fill(cx, y0 + 1, cz, cx, y0 + 4, cz, "chiseled_stone_bricks")
    w.set(cx, y0 + 5, cz, "water")
    for (dx, dz) in ((-3, -3), (3, -3), (-3, 3), (3, 3)):
        w.set(cx + dx, y0 + 2, cz + dz, "lantern[hanging=false]")
    # stalls
    canopy = ["red_wool", "yellow_wool", "blue_wool", "green_wool", "orange_wool", "purple_wool", "white_wool", "lime_wool", "cyan_wool", "magenta_wool"]
    goods = [["hay_block[axis=y]", "pumpkin", "melon"], ["barrel[facing=up]", "composter", "cauldron"],
             ["pumpkin", "carved_pumpkin[facing=south]", "hay_block[axis=x]"], ["bookshelf", "barrel[facing=up]", "chest[facing=south]"],
             ["melon", "melon", "barrel[facing=up]"], ["cake[bites=0]", "barrel[facing=up]", "smoker[facing=south,lit=true]"]]
    stalls = [(89, 79, "south"), (95, 79, "south"), (107, 79, "south"), (113, 79, "south"),
              (89, 105, "north"), (95, 105, "north"), (107, 105, "north"), (113, 105, "north"),
              (89, 86, "east"), (89, 98, "east"), (113, 86, "west"), (113, 98, "west")]
    for i, (sx, sz, f) in enumerate(stalls):
        col = canopy[i % len(canopy)]
        for (dx, dz) in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
            w.fill(sx + dx, y0 + 1, sz + dz, sx + dx, y0 + 3, sz + dz, "spruce_fence")
        w.fill(sx - 1, y0 + 4, sz - 1, sx + 1, y0 + 4, sz + 1, col)
        w.set(sx, y0 + 5, sz, col.replace("_wool", "_carpet"))
        ox, oz = DIRS[f]
        g = goods[i % len(goods)]
        # counter at the front row
        if ox == 0:
            cells = [(sx + k, sz + oz) for k in (-1, 0, 1)]
        else:
            cells = [(sx + ox, sz + k) for k in (-1, 0, 1)]
        for (gx, gz), gb in zip(cells, g):
            if "cake" in gb:
                w.set(gx, y0 + 1, gz, "spruce_planks"); w.set(gx, y0 + 2, gz, gb)
            else:
                w.set(gx, y0 + 1, gz, gb)
        w.set(sx, y0 + 3, sz, "lantern[hanging=true]")
        w.set(sx - ox, y0 + 1, sz - oz, stairs("spruce", f))
    # benches & trees in the square corners
    for (bx, bz) in ((92, 92), (110, 92)):
        w.fill(bx, y0 + 1, bz - 1, bx, y0 + 1, bz + 1, stairs("oak", "east" if bx < 100 else "west"))
    for (tx, tz) in ((88, 108), (114, 108)):
        tree(tx, y0, tz, "oak", 5)
    # notice board / well corner
    for x in (86, 116):
        for z in (76, 108):
            w.fill(x, y0 + 1, z, x, y0 + 3, z, "spruce_fence"); w.set(x, y0 + 4, z, "lantern[hanging=false]")

# ----------------------------------------------------------------- training grounds
def training():
    y0 = 64
    # barracks
    x1, x2, z1, z2 = 6, 18, 92, 102
    foundation(x1, z1, x2, z2, y0, "cobblestone")
    yt = y0 + 4
    w.hollow(x1, y0 + 1, z1, x2, yt, z2, "stone_bricks")
    for (cx, cz) in ((x1, z1), (x1, z2), (x2, z1), (x2, z2)):
        w.fill(cx, y0 + 1, cz, cx, yt, cz, "spruce_log[axis=y]")
    w.fill(x1 + 1, y0, z1 + 1, x2 - 1, y0, z2 - 1, "spruce_planks")
    w.fill(x1 + 1, yt + 1, z1 + 1, x2 - 1, yt + 1, z2 - 1, "spruce_planks")
    gable_roof(x1, z1, x2, z2, yt + 1, "spruce", "spruce_planks")
    door(x2, y0 + 1, 97, "east", "spruce")
    for x in range(x1 + 2, x2 - 1, 3):
        for z in (z1, z2):
            w.fill(x, y0 + 2, z, x, y0 + 3, z, "glass_pane")
    # bunk beds along north wall
    for x in range(x1 + 1, x2 - 1, 3):
        bed(x, y0 + 1, z1 + 1, "south", "red")
        w.set(x + 1, y0 + 1, z1 + 1, "chest[facing=south]")
        w.items.append(f"item replace block {x + 1} {y0 + 1} {z1 + 1} container.0 with minecraft:bread 6")
    for x in range(x1 + 1, x2 - 1, 3):
        bed(x, y0 + 1, z2 - 2, "south", "blue")
    # weapon racks
    armor_stand(x1 + 1, y0 + 1, 97, -90, [("armor.head", "iron_helmet"), ("armor.chest", "iron_chestplate"), ("weapon.mainhand", "iron_sword"), ("weapon.offhand", "shield")])
    armor_stand(x1 + 1, y0 + 1, 99, -90, [("armor.head", "leather_helmet"), ("armor.chest", "leather_chestplate"), ("weapon.mainhand", "bow")])
    chest(x1 + 1, y0 + 1, 95, "east", [("bow", 2), ("arrow", 64), ("wooden_sword", 4), ("iron_sword", 2), ("shield", 2)])
    w.set(x1 + 1, y0 + 1, 96, "fletching_table")
    w.set(12, yt, 97, "lantern[hanging=true]")
    # sparring arena
    ax1, ax2, az1, az2 = 6, 26, 106, 122
    for x in range(ax1, ax2 + 1):
        for z in range(az1, az2 + 1):
            w.set(x, y0, z, rng.choice(["sand", "coarse_dirt", "sand"]))
    w.hollow(ax1, y0 + 1, az1, ax2, y0 + 1, az2, "oak_fence")
    w.set(16, y0 + 1, az1, "oak_fence_gate[facing=north,open=false,in_wall=false]")
    w.set(16, y0 + 1, az2, "oak_fence_gate[facing=south,open=false,in_wall=false]")
    for (x, z) in ((ax1, az1), (ax2, az1), (ax1, az2), (ax2, az2)):
        w.set(x, y0 + 2, z, "torch")
    # combat dummies
    for x in (10, 16, 22):
        for z in (110, 117):
            w.set(x, y0 + 1, z, "oak_fence"); w.set(x, y0 + 2, z, "hay_block[axis=y]"); w.set(x, y0 + 3, z, "carved_pumpkin[facing=south]")
    # archery range
    rz1, rz2 = 126, 140
    w.fill(6, y0 + 1, rz1, 26, y0 + 1, rz1, "spruce_fence")
    for x in (10, 16, 22):
        w.set(x, y0 + 1, rz1, "spruce_fence_gate[facing=south,open=false,in_wall=false]")
        w.set(x, y0 + 1, rz2, "hay_block[axis=y]")
        w.set(x, y0 + 2, rz2, "target[power=0]")
        w.set(x, y0 + 3, rz2, "target[power=0]")
        w.set(x, y0 + 1, rz2 + 1, "hay_block[axis=y]")
    for z in range(rz1 + 3, rz2, 4):
        w.set(6, y0 + 1, z, "spruce_fence"); w.set(6, y0 + 2, z, "torch")
    # balance-beam obstacle (logs over a hay pit)
    for x in range(20, 27):
        w.set(x, y0, 100, "hay_block[axis=y]")
    w.fill(20, y0 + 1, 100, 26, y0 + 1, 100, "stripped_oak_log[axis=x]")

# ----------------------------------------------------------------- farms
def farms():
    for (x1, z1, x2, z2) in FARMS:
        w.hollow(x1, 64, z1, x2, 64, z2, "oak_log[axis=y]")
        w.fill(x1, 65, z1, x2, 65, z2, "air")
        crop = rng.choice(["wheat[age=7]", "carrots[age=7]", "potatoes[age=7]", "beetroots[age=3]"])
        for x in range(x1 + 1, x2):
            for z in range(z1 + 1, z2):
                if (x - x1) % 4 == 0:
                    w.set(x, 64, z, "water")
                else:
                    w.set(x, 64, z, "farmland[moisture=7]")
                    w.set(x, 65, z, crop)
        w.set(x1, 65, z1, "lantern[hanging=false]"); w.set(x2, 65, z2, "lantern[hanging=false]")
    # scarecrow
    w.set(14, 65, 55, "air")
    # well in the west village
    wx, wz = 19, 70
    w.fill(wx - 1, 64, wz - 1, wx + 1, 65, wz + 1, "cobblestone")
    w.fill(wx, 58, wz, wx, 65, wz, "water")
    for (dx, dz) in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        w.fill(wx + dx, 66, wz + dz, wx + dx, 67, wz + dz, "oak_fence")
    w.fill(wx - 1, 68, wz - 1, wx + 1, 68, wz + 1, "spruce_slab[type=bottom]")

# ----------------------------------------------------------------- trees / decoration
def tree(x, y, z, kind="oak", hgt=5):
    for yy in range(y + 1, y + hgt + 1):
        w.set(x, yy, z, f"{kind}_log[axis=y]")
    top = y + hgt
    for dy in range(-2, 2):
        r = 2 if dy < 0 else 1
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if abs(dx) == r and abs(dz) == r and (dy >= 0 or rng.random() < .5): continue
                if w.get(x + dx, top + dy, z + dz) == "air":
                    w.set(x + dx, top + dy, z + dz, f"{kind}_leaves[persistent=true,distance=1,waterlogged=false]")
    w.set(x, top + 2, z, f"{kind}_leaves[persistent=true,distance=1,waterlogged=false]")

def spruce_tree(x, y, z, hgt=8):
    for yy in range(y + 1, y + hgt + 1):
        w.set(x, yy, z, "spruce_log[axis=y]")
    for i, yy in enumerate(range(y + 3, y + hgt + 2)):
        r = 2 if (hgt + 2 - i) % 2 == 0 and i < hgt - 3 else 1
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if abs(dx) + abs(dz) > r + (r > 1): continue
                if w.get(x + dx, yy, z + dz) == "air":
                    w.set(x + dx, yy, z + dz, "spruce_leaves[persistent=true,distance=1,waterlogged=false]")
    w.set(x, y + hgt + 2, z, "spruce_leaves[persistent=true,distance=1,waterlogged=false]")

def free_column(x, z, rad=2):
    for dx in range(-rad, rad + 1):
        for dz in range(-rad, rad + 1):
            xx, zz = x + dx, z + dz
            if not (6 <= xx < 154 and 6 <= zz < 154): return False
            if (xx, zz) in CH or (xx, zz) in ROAD_CELLS or river_d(xx, zz) < 6: return False
            if w.get(xx, H[xx, zz], zz) not in ("grass_block[snowy=false]",): return False
            for yy in range(H[xx, zz] + 1, H[xx, zz] + 9):
                if w.get(xx, yy, zz) != "air": return False
    return True

def decorate():
    placed = 0
    for _ in range(4000):
        if placed > 70: break
        x, z = rng.randrange(6, 154), rng.randrange(6, 154)
        if not free_column(x, z, 3): continue
        # avoid plots (buildings) except the castle hill slopes
        inplot = any(rect_dist(x, z, p[0], p[1], p[2], p[3]) <= 3 for p in PLOTS)
        if inplot: continue
        if (8 <= x <= 32 and 5 <= z <= 28) and rng.random() < .3: pass
        if rng.random() < .35: spruce_tree(x, H[x, z], z, rng.randint(7, 10))
        else: tree(x, H[x, z], z, rng.choice(["oak", "oak", "birch"]), rng.randint(4, 6))
        placed += 1
    # grass and flowers
    for x in range(5, 155):
        for z in range(5, 155):
            h = H[x, z]
            if w.get(x, h, z) == "grass_block[snowy=false]" and w.get(x, h + 1, z) == "air" and (x, z) not in ROAD_CELLS:
                r = rng.random()
                if r < .10: w.set(x, h + 1, z, "short_grass")
                elif r < .112: w.set(x, h + 1, z, rng.choice(FLOWERS))
                elif r < .135: w.set(x, h + 1, z, "fern")
    # lamp posts along roads
    for (x, z) in list(ROAD_CELLS):
        if (x * 7 + z * 13) % 97 == 0:
            for (ox, oz) in ((2, 0), (-2, 0), (0, 2), (0, -2)):
                px, pz = x + ox, z + oz
                if 0 <= px < W and 0 <= pz < D and (px, pz) not in ROAD_CELLS and (px, pz) not in CH and w.get(px, H[px, pz] + 1, pz) in ("air", "short_grass") and w.get(px, H[px, pz] + 2, pz) == "air" and w.get(px, H[px, pz] + 3, pz) == "air":
                    w.fill(px, H[px, pz] + 1, pz, px, H[px, pz] + 2, pz, "spruce_fence")
                    w.set(px, H[px, pz] + 3, pz, "lantern[hanging=false]")
                    break

# ----------------------------------------------------------------- castle
CY = 72   # castle ground block level

def battlements(x1, z1, x2, z2, y, mat="stone_bricks"):
    for x in range(x1, x2 + 1):
        for z in (z1, z2):
            if (x - x1) % 2 == 0: w.set(x, y, z, mat)
    for z in range(z1, z2 + 1):
        for x in (x1, x2):
            if (z - z1) % 2 == 0: w.set(x, y, z, mat)

def castle():
    y = CY
    stone = lambda: rng.choice(["stone_bricks"] * 6 + ["mossy_stone_bricks", "cracked_stone_bricks", "andesite"])
    # courtyard ground
    for x in range(100, 151):
        for z in range(8, 57):
            w.set(x, y, z, rng.choice(["grass_block[snowy=false]"] * 3 + ["coarse_dirt", "gravel"]))
            w.fill(x, y + 1, z, x, y + 22, z, "air")
    # curtain walls (3 thick), top walkway at y+11
    wt = y + 11
    def wall_box(x1, z1, x2, z2):
        for x in range(x1, x2 + 1):
            for z in range(z1, z2 + 1):
                w.fill(x, y - 5, z, x, wt, z, stone())
    wall_box(100, 8, 150, 10); wall_box(100, 54, 150, 56); wall_box(100, 8, 102, 56); wall_box(148, 8, 150, 56)
    # outer crenels
    for x in range(100, 151, 2):
        w.set(x, wt + 1, 8, "stone_bricks"); w.set(x, wt + 1, 56, "stone_bricks")
    for z in range(8, 57, 2):
        w.set(100, wt + 1, z, "stone_bricks"); w.set(150, wt + 1, z, "stone_bricks")
    # arrow slits
    for x in range(104, 147, 5):
        for z in (8, 56):
            w.fill(x, y + 4, z, x, y + 5, z, "air"); w.fill(x, y + 4, z + (1 if z == 8 else -1), x, y + 5, z + (1 if z == 8 else -1), "air")
    # inner wall-walk torches
    for x in range(106, 146, 6):
        w.set(x, wt + 1, 10, "torch"); w.set(x, wt + 1, 54, "torch")
    # gatehouse (south)
    gx1, gx2 = 119, 131
    for x in range(gx1, gx2 + 1):
        for z in range(52, 59):
            w.fill(x, y - 5, z, x, wt + 3, z, stone())
    w.fill(123, y + 1, 52, 127, y + 6, 58, "air")
    w.fill(123, y, 52, 127, y, 58, "cobblestone")
    w.fill(123, y + 6, 58, 127, y + 6, 58, "iron_bars")      # raised portcullis
    w.fill(123, y + 6, 52, 127, y + 6, 52, "iron_bars")
    w.fill(gx1 + 1, wt + 1, 53, gx2 - 1, wt + 3, 57, "air")
    w.fill(gx1 + 1, wt, 53, gx2 - 1, wt, 57, "spruce_planks")
    for x in range(gx1, gx2 + 1, 2):
        w.set(x, wt + 4, 52, "stone_bricks"); w.set(x, wt + 4, 58, "stone_bricks")
    for z in range(52, 59, 2):
        w.set(gx1, wt + 4, z, "stone_bricks"); w.set(gx2, wt + 4, z, "stone_bricks")
    w.fill(gx1 + 1, wt + 1, 52, gx2 - 1, wt + 3, 52, "stone_bricks")
    w.fill(gx1 + 1, wt + 1, 58, gx2 - 1, wt + 3, 58, "stone_bricks")
    w.fill(gx1 + 1, wt + 1, 53, gx2 - 1, wt + 3, 57, "air")
    w.fill(gx1 + 2, wt + 1, 52, gx1 + 3, wt + 2, 52, "air")      # door to west walk
    w.fill(gx2 - 3, wt + 1, 52, gx2 - 2, wt + 2, 52, "air")
    w.fill(124, wt + 2, 58, 126, wt + 2, 58, "glass_pane")
    w.set(125, wt + 1, 55, "lantern[hanging=false]")
    for x in (122, 128):
        w.set(x, y + 4, 59, "wall_torch[facing=south]"); w.set(x, y + 4, 51, "wall_torch[facing=north]")
        w.set(x, y + 6, 59, "red_wall_banner[facing=south]")
    # stairs up to the walls (inside the west wall)
    for i in range(11):
        zz = 46 - i
        w.fill(103, y + 1, zz, 104, y + i, zz, "stone_bricks")
        w.fill(103, y + 1 + i, zz, 104, y + 1 + i, zz, stairs("stone_brick", "north"))
    # and inside the east wall
    for i in range(11):
        zz = 46 - i
        w.fill(146, y + 1, zz, 147, y + i, zz, "stone_bricks")
        w.fill(146, y + 1 + i, zz, 147, y + 1 + i, zz, stairs("stone_brick", "north"))
    # towers
    TOW = {"NW": (100, 8), "NE": (142, 8), "SW": (100, 48), "SE": (142, 48)}
    ttop = y + 20
    for name, (tx, tz) in TOW.items():
        for x in range(tx, tx + 9):
            for z in range(tz, tz + 9):
                w.fill(x, y - 6, z, x, ttop, z, stone())
        w.fill(tx + 1, y + 1, tz + 1, tx + 7, ttop - 1, tz + 7, "air")
        battlements(tx, tz, tx + 8, tz + 8, ttop + 1)
        for (sx, sz) in ((tx + 4, tz), (tx + 4, tz + 8), (tx, tz + 4), (tx + 8, tz + 4)):
            w.fill(sx, y + 4, sz, sx, y + 6, sz, "air"); w.fill(sx, y + 15, sz, sx, y + 17, sz, "air")
            w.fill(sx, y + 4, sz, sx, y + 6, sz, "glass_pane" if name != "NE" else "air")
            w.fill(sx, y + 15, sz, sx, y + 17, sz, "glass_pane" if name != "NE" else "air")
        # flag pole
        w.fill(tx + 4, ttop + 1, tz + 4, tx + 4, ttop + 5, tz + 4, "spruce_fence")
        w.set(tx + 5, ttop + 5, tz + 4, "red_wool"); w.set(tx + 6, ttop + 5, tz + 4, "red_wool"); w.set(tx + 5, ttop + 4, tz + 4, "yellow_wool"); w.set(tx + 6, ttop + 4, tz + 4, "red_wool")
        if name == "NE":
            # sealed - restore solid windows so the secret shaft looks normal from outside
            for (sx, sz) in ((tx + 4, tz), (tx + 4, tz + 8), (tx, tz + 4), (tx + 8, tz + 4)):
                w.fill(sx, y + 4, sz, sx, y + 6, sz, "stone_bricks"); w.fill(sx, y + 15, sz, sx, y + 17, sz, "stone_bricks")
                w.set(sx, y + 16, sz, "glass_pane")
            continue
        # floors at walk level and top
        w.fill(tx + 1, y, tz + 1, tx + 7, y, tz + 7, "spruce_planks")
        w.fill(tx + 1, wt, tz + 1, tx + 7, wt, tz + 7, "spruce_planks")
        w.fill(tx + 1, ttop, tz + 1, tx + 7, ttop, tz + 7, "stone_bricks")
        # ladder in inner corner
        lx, lz = tx + 1, tz + 1
        for yy in range(y + 1, ttop + 1):
            w.set(lx, yy, lz, "ladder[facing=south]")
        # doors at wall-walk level to adjacent walls
        if name in ("NW", "SW"):
            w.fill(tx + 8, wt + 1, tz + 4, tx + 8, wt + 2, tz + 4, "air")
        else:
            w.fill(tx, wt + 1, tz + 4, tx, wt + 2, tz + 4, "air")
        if name in ("NW", "NE"):
            w.fill(tx + 4, wt + 1, tz + 8, tx + 4, wt + 2, tz + 8, "air")
        else:
            w.fill(tx + 4, wt + 1, tz, tx + 4, wt + 2, tz, "air")
        # ground door towards courtyard
        if name == "NW": door(tx + 8, y + 1, tz + 6, "east", "spruce")
        if name == "SW": door(tx + 8, y + 1, tz + 2, "east", "spruce")
        if name == "SE": door(tx, y + 1, tz + 2, "west", "spruce")
        w.set(tx + 4, y + 5, tz + 4, "lantern[hanging=false]") if False else None
        w.set(tx + 4, wt - 1, tz + 4, "lantern[hanging=true]")
        w.set(tx + 4, ttop - 1, tz + 4, "lantern[hanging=true]")
        # tower rooms
        if name == "NW":   # armoury
            armor_stand(tx + 3, y + 1, tz + 7, 180, [("armor.head", "iron_helmet"), ("armor.chest", "iron_chestplate"), ("armor.legs", "iron_leggings"), ("armor.feet", "iron_boots"), ("weapon.mainhand", "iron_sword")])
            armor_stand(tx + 5, y + 1, tz + 7, 180, [("armor.head", "golden_helmet"), ("armor.chest", "iron_chestplate"), ("weapon.mainhand", "crossbow")])
            chest(tx + 7, y + 1, tz + 1, "west", [("iron_sword", 3), ("crossbow", 2), ("arrow", 64), ("shield", 2)])
            w.set(tx + 6, y + 1, tz + 1, "anvil[facing=north]")
        if name == "SW":   # prison
            w.fill(tx + 1, y + 1, tz + 4, tx + 5, y + 4, tz + 4, "iron_bars")
            w.fill(tx + 5, y + 1, tz + 1, tx + 5, y + 4, tz + 3, "iron_bars")
            w.set(tx + 3, y + 1, tz + 4, "iron_door[facing=south,half=lower,hinge=left,open=false,powered=false]")
            w.set(tx + 3, y + 2, tz + 4, "iron_door[facing=south,half=upper,hinge=left,open=false,powered=false]")
            w.set(tx + 3, y + 1, tz + 2, "white_carpet"); w.set(tx + 2, y + 1, tz + 1, "cauldron")
            w.set(tx + 1, y + 1, tz + 1, "air")  # keep ladder cell
        if name == "SE":   # storeroom
            for i in range(1, 7):
                barrel(tx + 7, y + 1, tz + i, [("wheat", 20)] if i % 2 else [("apple", 10)])
                w.set(tx + 7, y + 2, tz + i, "barrel[facing=up]")
            w.set(tx + 3, y + 1, tz + 7, "hay_block[axis=y]"); w.set(tx + 4, y + 1, tz + 7, "hay_block[axis=y]")
    # ---------------- keep
    kx1, kx2, kz1, kz2 = 114, 136, 14, 34
    for x in range(kx1, kx2 + 1):
        for z in range(kz1, kz2 + 1):
            w.fill(x, y - 8, z, x, y + 17, z, stone())
    w.fill(kx1 + 1, y + 1, kz1 + 1, kx2 - 1, y + 16, kz2 - 1, "air")
    kf2 = y + 9                                    # second floor block
    kr = y + 17                                    # roof block level
    w.fill(kx1 + 1, y, kz1 + 1, kx2 - 1, y, kz2 - 1, "dark_oak_planks")
    w.fill(kx1 + 1, kf2, kz1 + 1, kx2 - 1, kf2, kz2 - 1, "spruce_planks")
    w.fill(kx1, kr, kz1, kx2, kr, kz2, "stone_bricks")
    battlements(kx1, kz1, kx2, kz2, kr + 1)
    # corner turrets on the keep
    for (cx, cz) in ((kx1, kz1), (kx2 - 2, kz1), (kx1, kz2 - 2), (kx2 - 2, kz2 - 2)):
        w.fill(cx, kr + 1, cz, cx + 2, kr + 5, cz + 2, "stone_bricks")
        w.fill(cx, kr + 6, cz, cx + 2, kr + 6, cz + 2, "stone_brick_slab[type=bottom]")
        w.set(cx + 1, kr + 7, cz + 1, "spruce_fence"); w.set(cx + 1, kr + 8, cz + 1, "lantern[hanging=false]")
    # windows
    for x in range(kx1 + 3, kx2 - 2, 4):
        for z in (kz1, kz2):
            w.fill(x, y + 3, z, x, y + 6, z, "glass_pane"); w.fill(x, kf2 + 2, z, x, kf2 + 5, z, "glass_pane")
    for z in range(kz1 + 3, kz2 - 2, 4):
        for x in (kx1, kx2):
            w.fill(x, y + 3, z, x, y + 6, z, "glass_pane"); w.fill(x, kf2 + 2, z, x, kf2 + 5, z, "glass_pane")
    # entrance
    door(124, y + 1, kz2, "south", "dark_oak", "left"); door(125, y + 1, kz2, "south", "dark_oak", "right"); door(126, y + 1, kz2, "south", "dark_oak", "right")
    w.fill(124, y + 3, kz2, 126, y + 4, kz2, "air")
    w.fill(123, y + 1, kz2 + 1, 127, y + 1, kz2 + 1, "air")
    w.fill(123, y, kz2 + 1, 127, y, kz2 + 3, "stone_bricks")
    for x in (122, 128):
        w.set(x, y + 4, kz2 + 1, "wall_torch[facing=south]")
        w.set(x, y + 6, kz2 + 1, "blue_wall_banner[facing=south]")
    # ---- great hall
    mx = 125
    for z in range(kz1 + 4, kz2):
        w.set(mx, y + 1, z, "red_carpet")
    # dais + throne
    w.fill(kx1 + 6, y + 1, kz1 + 1, kx2 - 6, y + 1, kz1 + 3, "polished_andesite")
    w.fill(kx1 + 6, y + 1, kz1 + 4, kx2 - 6, y + 1, kz1 + 4, stairs("polished_andesite", "north"))
    w.fill(kx1 + 6, y + 2, kz1 + 1, kx2 - 6, y + 2, kz1 + 3, "red_carpet")
    w.set(mx, y + 2, kz1 + 2, stairs("quartz", "south"))
    w.set(mx, y + 2, kz1 + 1, "gold_block"); w.set(mx, y + 3, kz1 + 1, "gold_block")
    w.set(mx - 1, y + 2, kz1 + 2, "quartz_slab[type=bottom]".replace("bottom", "top") if False else "spruce_trapdoor[facing=west,half=bottom,open=true]")
    w.set(mx + 1, y + 2, kz1 + 2, "spruce_trapdoor[facing=east,half=bottom,open=true]")
    w.set(mx - 3, y + 2, kz1 + 2, stairs("spruce", "south")); w.set(mx + 3, y + 2, kz1 + 2, stairs("spruce", "south"))
    for x in (mx - 2, mx + 2):
        w.set(x, y + 2, kz1 + 1, "candle[candles=4,lit=true]")
    for x in range(kx1 + 2, kx2 - 1, 3):
        w.set(x, y + 6, kz1 + 1, "red_wall_banner[facing=south]")
    # long feast tables
    for tx in (119, 131):
        for z in range(kz1 + 7, kz2 - 3):
            w.set(tx, y + 1, z, "dark_oak_slab[type=top,waterlogged=false]")
            w.set(tx - 1, y + 1, z, stairs("spruce", "west")); w.set(tx + 1, y + 1, z, stairs("spruce", "east"))
        for z in range(kz1 + 8, kz2 - 3, 3):
            w.set(tx, y + 2, z, "candle[candles=2,lit=true]")
        w.set(tx, y + 2, kz1 + 9, "cake[bites=0]")
    # chandeliers
    for (cx, cz) in ((119, 22), (131, 22), (125, 27), (125, 19)):
        w.fill(cx, y + 6, cz, cx, kf2 - 1, cz, "dark_oak_fence")
        for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            w.set(cx + dx, y + 6, cz + dz, "dark_oak_fence")
            w.set(cx + dx, y + 5, cz + dz, "lantern[hanging=true]")
    # fireplace on west wall
    w.fill(kx1 + 1, y + 1, 17, kx1 + 1, y + 4, 21, "bricks")
    w.fill(kx1 + 1, y + 1, 18, kx1 + 1, y + 2, 20, "air")
    w.set(kx1 + 1, y + 1, 19, "campfire[lit=true,signal_fire=false,facing=east]")
    w.fill(kx1 + 1, y + 5, 18, kx1 + 1, kf2 - 1, 20, "bricks")
    # pillars
    for x in (118, 132):
        for z in (19, 25, 30):
            if w.get(x, y + 1, z) == "air":
                w.fill(x, y + 1, z, x, kf2 - 1, z, "stripped_dark_oak_log[axis=y]")
    # ---- stairs: great hall -> cellar (west side), going north and down
    for i in range(7):
        zz = 31 - i
        sy = y - 1 - i
        w.fill(116, sy + 1, zz, 117, y + 4, zz, "air")
        w.fill(116, sy, zz, 117, sy, zz, stairs("stone_brick", "south"))
    w.fill(118, y + 1, 25, 118, y + 1, 31, "dark_oak_fence")
    w.fill(116, y + 1, 24, 117, y + 1, 24, "dark_oak_fence")
    # ---- stairs: great hall -> second floor (east side) going north and up
    for i in range(9):
        zz = 24 - i
        sy = y + 1 + i
        w.fill(133, sy, zz, 134, sy, zz, stairs("spruce", "north"))
        w.fill(133, sy + 1, zz, 134, sy + 4, zz, "air")
        w.fill(133, y + 1, zz, 134, sy - 1, zz, "spruce_planks")
    w.fill(133, kf2, 17, 134, kf2, 24, "air")
    w.fill(132, kf2 + 1, 17, 132, kf2 + 1, 24, "spruce_fence")
    w.fill(133, kf2 + 1, 25, 134, kf2 + 1, 25, "spruce_fence")
    # ---- second floor: bedroom (west) + library (east)
    f = kf2 + 1
    w.fill(125, f, kz1 + 1, 125, kr - 1, kz2 - 1, "spruce_planks")
    door(125, f, 30, "east", "spruce")
    # royal bedroom
    bed(118, f, 17, "south", "red"); bed(119, f, 17, "south", "red")
    w.set(117, f, 17, "chest[facing=south]"); w.items.append(f"item replace block 117 {f} 17 container.13 with minecraft:golden_apple 1")
    w.set(120, f, 17, "bookshelf"); w.set(120, f + 1, 17, "potted_red_tulip")
    for x in range(116, 124):
        for z in range(20, 27):
            w.set(x, f, z, "purple_carpet" if (x in (116, 123) or z in (20, 26)) else "red_carpet")
    w.fill(kx1 + 1, f, 28, kx1 + 1, f + 1, 32, "barrel[facing=east]")
    w.set(122, f, 31, "crafting_table"); w.set(123, f, 31, "loom[facing=north]")
    w.set(120, f + 5, 22, "lantern[hanging=true]".replace("true", "true"))
    w.fill(120, f + 6, 22, 120, kr - 1, 22, "dark_oak_fence")
    armor_stand(123, f, 18, 180, [("armor.head", "golden_helmet"), ("armor.chest", "golden_chestplate"), ("armor.legs", "golden_leggings"), ("armor.feet", "golden_boots"), ("weapon.mainhand", "golden_sword")])
    # library
    for z in range(kz1 + 1, kz2):
        for yy in range(f, f + 4):
            if w.get(kx2 - 1, yy, z) == "air": w.set(kx2 - 1, yy, z, "bookshelf")
    for x in range(127, 132):
        for yy in range(f, f + 4):
            w.set(x, yy, kz2 - 1, "bookshelf")
    w.set(129, f, 27, "enchanting_table")
    for x in range(127, 132):
        for z in (25, 29):
            if (x, z) not in ((129, 25), (129, 29)): w.set(x, f, z, "bookshelf")
    for z in range(26, 29):
        w.set(127, f, z, "bookshelf"); w.set(131, f, z, "bookshelf")
    w.set(129, f, 25, "air")
    w.set(128, f, 20, "lectern[facing=west,has_book=false]"); w.set(130, f, 20, "lectern[facing=east,has_book=false]")
    w.set(129, f, 19, "dark_oak_fence"); w.set(129, f + 1, 19, "candle[candles=3,lit=true]")
    w.set(129, f + 5, 23, "lantern[hanging=true]"); w.fill(129, f + 6, 23, 129, kr - 1, 23, "dark_oak_fence")
    chest(kx2 - 2, f, 30, "west", [("book", 16), ("paper", 32), ("feather", 4), ("ink_sac", 4), ("map", 1)])
    # ladder to roof
    for yy in range(f, kr + 1):
        w.set(kx1 + 1, yy, kz2 - 1, "ladder[facing=north]")
    # ---- cellar (storage + dungeon) with the SECRET trapdoor
    cy = y - 7          # cellar floor block
    w.fill(116, cy + 1, 16, 134, cy + 5, 32, "air")
    w.fill(116, cy, 16, 134, cy, 32, "spruce_planks")
    for x in range(118, 134, 4):
        for z in (18, 24, 30):
            w.set(x, cy + 5, z, "lantern[hanging=true]") if (x, z) != (134, 18) else None
    for z in range(17, 31, 2):
        barrel(116, cy + 1, z, [("potion", 1)] if False else [("wheat", 10)])
        w.set(116, cy + 2, z, "barrel[facing=up]")
    for x in range(120, 132, 2):
        w.set(x, cy + 1, 32, "chest[facing=north]")
        w.items.append(f"item replace block {x} {cy + 1} 32 container.4 with minecraft:cooked_beef 8")
    # dungeon cell
    w.fill(121, cy + 1, 22, 127, cy + 4, 22, "iron_bars")
    w.fill(121, cy + 1, 16, 121, cy + 4, 21, "iron_bars")
    w.set(124, cy + 1, 22, "iron_door[facing=south,half=lower,hinge=left,open=false,powered=false]")
    w.set(124, cy + 2, 22, "iron_door[facing=south,half=upper,hinge=left,open=false,powered=false]")
    w.set(124, cy + 1, 23, "stone_button[face=floor,facing=south,powered=false]")
    w.set(123, cy + 1, 17, "cobweb"); w.set(126, cy + 1, 18, "white_carpet")
    # barrels hiding the trapdoor in the NE corner
    for (x, z) in ((131, 16), (132, 16), (133, 16), (132, 17), (131, 18), (133, 18), (134, 18), (131, 17)):
        w.set(x, cy + 1, z, "barrel[facing=up]")
    w.set(133, cy + 2, 16, "barrel[facing=up]")
    w.set(134, cy, 16, "spruce_trapdoor[facing=south,half=top,open=false]")
    for yy in range(cy - 3, cy):
        w.set(134, yy, 16, "ladder[facing=south]")
    # tunnel at y cy-3..cy-2 towards NE tower shaft (143,15)
    ty = cy - 3
    w.fill(134, ty, 16, 142, ty + 1, 16, "air")
    w.fill(142, ty, 15, 142, ty + 1, 15, "air")
    w.fill(134, ty - 1, 16, 142, ty - 1, 16, "stone_bricks")
    for x in range(136, 142, 3):
        w.set(x, ty + 1, 17, "air"); w.set(x, ty + 1, 17, "stone_bricks")
        w.set(x, ty + 1, 16, "air")
    w.set(138, ty + 2, 16, "glowstone")
    w.set(134, ty, 16, "ladder[facing=south]")
    # ---- NE tower: secret parkour shaft
    tx, tz = TOW["NE"]
    ix1, iz1, ix2, iz2 = tx + 1, tz + 1, tx + 7, tz + 7     # 143..149, 9..15
    w.fill(ix1, y, iz1, ix2, y, iz2, "water")
    w.fill(ix1, y - 1, iz1, ix2, y - 1, iz2, "stone_bricks")
    w.set(ix1 + 1, y, iz2, "stone_bricks"); w.set(ix1, y, iz2 - 1, "stone_bricks")
    for yy in range(ty, y + 1):
        w.set(ix1, yy, iz2, "ladder[facing=north]")
    w.fill(ix1, ttop, iz1, ix2, ttop, iz2, "stone_bricks")
    # interior ring for the spiral jumps
    ring = [(x, iz2) for x in range(ix1, ix2 + 1)] + [(ix2, z) for z in range(iz2 - 1, iz1 - 1, -1)] + \
           [(x, iz1) for x in range(ix2 - 1, ix1 - 1, -1)] + [(ix1, z) for z in range(iz1 + 1, iz2)]
    mats = ["mossy_cobblestone", "polished_andesite", "spruce_planks", "mossy_stone_bricks", "cobblestone", "chiseled_stone_bricks"]
    pos = 3; yy = y + 1; k = 0
    path = []
    while yy <= ttop - 6:
        x, z = ring[pos % len(ring)]
        path.append((x, yy, z))
        w.set(x, yy, z, mats[k % len(mats)])
        pos += 3 if k % 3 != 2 else 2
        yy += 1; k += 1
    for (x, py, z) in path[::4]:
        # light the shaft
        for (wx, wz) in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
            if not (ix1 <= wx <= ix2 and iz1 <= wz <= iz2):
                w.set(wx, py + 2, wz, "glowstone"); break
    lx, ly, lz = path[-1]
    # treasure platform: 3x3 in the corner opposite
    nx, nz = ring[(pos) % len(ring)]
    ex1 = ix1 if nx <= (ix1 + ix2) // 2 else ix2 - 2
    ez1 = iz1 if nz <= (iz1 + iz2) // 2 else iz2 - 2
    w.fill(ex1, ly + 1, ez1, ex1 + 2, ly + 1, ez1 + 2, "gold_block")
    # make sure the final jump lands: bridge block between last path block and platform
    cxp, czp = ex1 + 1, ez1 + 1
    chest(cxp, ly + 2, czp, "south", [("diamond", 8), ("emerald", 16), ("golden_apple", 3), ("enchanted_golden_apple", 1),
                                      ("diamond_sword", 1), ("netherite_ingot", 1)])
    w.set(ex1, ly + 2, ez1, "lantern[hanging=false]")
    TOWER_PATH.extend(path + [(ex1, ly + 1, ez1)])

TOWER_PATH = []

# ----------------------------------------------------------------- waterfall cave parkour
def cave():
    cx30 = int(round(river_cx(FALL_Z)))
    # entrance tunnel behind the waterfall (y 64..65), floor y=63
    w.fill(cx30 - 1, 64, 26, cx30 + 1, 65, FALL_Z, "air")
    w.fill(cx30 - 1, 63, 26, cx30 + 1, 63, FALL_Z, "mossy_cobblestone")
    w.fill(31, 64, 26, cx30 - 1, 65, 27, "air")
    w.fill(31, 63, 26, cx30 - 1, 63, 27, "cobblestone")
    for x in range(34, cx30, 5):
        w.set(x, 66, 26, "glowstone")
    # chamber
    X1, X2, Z1, Z2 = 8, 30, 6, 26
    w.fill(X1, 46, Z1, X2, 66, Z2, "air")
    w.fill(X1, 45, Z1, X2, 45, Z2, "stone")
    w.fill(X1, 47, Z1, X2, 48, Z2, "water")
    w.fill(X1, 46, Z1, X2, 46, Z2, "water")
    # ceiling lights
    for x in range(X1 + 2, X2, 5):
        for z in range(Z1 + 2, Z2, 5):
            w.set(x, 67, z, "glowstone")
    # start ledge
    w.fill(27, 49, 24, 30, 63, 27, "cobblestone")
    w.fill(27, 63, 24, 30, 63, 27, "mossy_cobblestone")
    w.set(30, 64, 24, "lantern[hanging=false]")
    # return ladder (fall into the pool -> climb back)
    w.fill(30, 46, 23, 30, 63, 23, "air")
    for yy in range(46, 64):
        w.set(30, yy, 23, "ladder[facing=west]")
    w.set(31, 63, 23, "stone")
    # the course
    path = [(24, 62, 25), (21, 61, 25), (18, 61, 25), (15, 60, 25), (12, 60, 25),
            (12, 59, 22), (12, 59, 19), (14, 59, 17), (17, 60, 17), (20, 60, 17),
            (20, 61, 14), (18, 61, 12), (15, 60, 12), (12, 60, 12), (10, 61, 10), (10, 62, 7)]
    mats = ["mossy_cobblestone", "amethyst_block", "polished_andesite", "mossy_stone_bricks", "glowstone", "cobblestone"]
    for i, (x, y, z) in enumerate(path):
        w.fill(x, y + 1, z, x, y + 3, z, "air")
        if i in (5, 12):
            w.set(x, y, z, "oak_fence")            # tricky single-post jumps
            w.set(x, y - 1, z, "oak_fence")
        else:
            w.set(x, y, z, mats[i % len(mats)])
        if i % 2 == 0: w.fill(x, 49, z, x, y - (2 if i in (5, 12) else 1), z, "cobblestone")
    # treasure alcove
    w.fill(4, 63, 5, 7, 65, 9, "air")
    w.fill(4, 62, 5, 7, 62, 9, "gold_block")
    chest(5, 63, 7, "east", [("diamond", 5), ("emerald", 10), ("golden_apple", 2), ("trident", 1), ("experience_bottle", 16)])
    w.set(5, 63, 5, "lantern[hanging=false]"); w.set(5, 63, 9, "lantern[hanging=false]")
    CAVE_PATH.extend(path + [(7, 62, 7)])
    # moss patches & pillars for atmosphere
    for _ in range(14):
        x, z = rng.randint(X1 + 1, X2 - 1), rng.randint(Z1 + 1, Z2 - 3)
        h = rng.randint(50, 66)
        if all(abs(x - p[0]) + abs(z - p[2]) > 3 for p in path) and not (26 <= x <= 31 and z >= 22):
            w.fill(x, 49, z, x, h, z, rng.choice(["stone", "andesite", "mossy_cobblestone"]))
            if h < 66: w.set(x, h + 1, z, "glow_lichen[down=true,up=false,north=false,south=false,east=false,west=false,waterlogged=false]")

CAVE_PATH = []

# ----------------------------------------------------------------- river water (placed into model)
def river():
    for (x, z), bed in CH.items():
        wt = water_top(z)
        w.fill(x, bed + 1, z, x, wt, z, "water")
        for yy in range(wt + 1, wt + 6):
            if w.get(x, yy, z) not in ("air",) and not w.get(x, yy, z).startswith(("iron_bars", "stone_bricks", "spruce", "stripped", "lantern", "cobble", "mossy")):
                w.set(x, yy, z, "air")
    # lily pads in the slow lower river
    for (x, z), bed in CH.items():
        if not upper(z) and rng.random() < .03 and river_d(x, z) > 1.5 and not (95 <= z <= 99 or 56 <= z <= 60):
            w.set(x, WATER_LOW + 1, z, "lily_pad")

# ----------------------------------------------------------------- villagers etc
def creatures():
    for (x, z) in ((100, 88), (95, 96), (107, 84), (104, 100), (74, 64), (12, 97), (20, 70), (125, 40), (74, 30)):
        summon("villager", x, H[x, z] + 1 if (x, z) not in ((125, 40), (74, 30)) else (CY + 1 if x == 125 else 65), z, "PersistenceRequired:1b")
    summon("iron_golem", 100, 65, 112, "PlayerCreated:1b")
    summon("iron_golem", 125, CY + 1, 46, "PlayerCreated:1b")
    for (x, z) in ((143, 38), (145, 42)):
        summon("horse", x, CY + 1, z, "Tame:1b")
    for (x, z) in ((110, 30), (138, 44)):
        summon("cat", x, CY + 1, z, "")
    for (x, z) in ((30, 82), (32, 66)):
        summon("sheep", x, 65, z, "")
    summon("cow", 18, 64 + 1, 86)
    summon("chicken", 16, 65, 74)

def stables():
    y = CY
    x1, x2, z1, z2 = 138, 147, 30, 46
    w.fill(x1, y + 1, z1, x1, y + 1, z2, "spruce_fence")
    w.fill(x1, y + 1, z1, x2, y + 1, z1, "spruce_fence")
    w.fill(x1, y + 1, z2, x2, y + 1, z2, "spruce_fence")
    w.set(x1, y + 1, 38, "spruce_fence_gate[facing=west,open=false,in_wall=false]")
    for x in range(x1, x2 + 1):
        w.set(x, y + 5, z1, "spruce_slab[type=bottom]")
    for z in range(z1, z2 + 1):
        w.set(x1, y + 4, z, stairs("spruce", "east"))
        for x in range(x1 + 1, x2 + 1):
            w.set(x, y + 4, z, "spruce_planks") if x == x2 else w.set(x, y + 4, z, "spruce_slab[type=bottom]")
    for z in range(z1, z2 + 1, 4):
        w.fill(x1, y + 1, z, x1, y + 3, z, "spruce_log[axis=y]")
        w.set(x1 + 1, y + 3, z, "lantern[hanging=true]") if False else None
    for z in range(z1 + 1, z2, 3):
        w.set(x2, y + 1, z, "hay_block[axis=y]"); w.set(x2 - 1, y + 1, z, "composter")
    w.set(x2, y + 1, 38, "water_cauldron[level=3]")
    # courtyard well + garden
    wx, wz = 112, 46
    w.fill(wx - 1, y, wz - 1, wx + 1, y + 1, wz + 1, "cobblestone")
    w.fill(wx, y - 6, wz, wx, y + 1, wz, "water")
    for (dx, dz) in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        w.fill(wx + dx, y + 2, wz + dz, wx + dx, y + 3, wz + dz, "oak_fence")
    w.fill(wx - 1, y + 4, wz - 1, wx + 1, y + 4, wz + 1, "spruce_slab[type=bottom]")
    for x in range(106, 112):
        for z in (38, 39, 40):
            w.set(x, y + 1, z, rng.choice(FLOWERS + ["rose_bush"[:0] or "poppy"]))
    for x in (106, 111):
        tree(x, y, 36, "oak", 4)
    # training dummies in castle yard
    for x in (132, 135):
        w.set(x, y + 1, 48, "oak_fence"); w.set(x, y + 2, 48, "hay_block[axis=y]"); w.set(x, y + 3, 48, "carved_pumpkin[facing=north]")

# ================================================================== BUILD ORDER
outer_wall()
church()
blacksmith()
market()
training()
farms()
for i, (x1, z1, x2, z2, side) in enumerate(HOUSES_E + HOUSES_W):
    house(x1, z1, x2, z2, side, 64, seed=i * 31 + 5)
castle()
stables()
cave()
decorate()
river()
creatures()

# ================================================================== POST: connections
def base(s):
    return s.split("[")[0]

ATTACH_KW = ["torch", "lantern", "ladder", "carpet", "pressure_plate", "button", "candle", "banner", "bell",
             "potted_", "flower_pot", "cake", "lever", "sign", "rail", "vine", "lichen", "poppy", "dandelion",
             "cornflower", "allium", "azure_bluet", "oxeye_daisy", "tulip", "lily_of_the_valley", "short_grass",
             "fern", "dead_bush", "wheat", "carrots", "potatoes", "beetroots", "sapling", "cobweb"]
PARTIAL_KW = ["stairs", "slab", "fence", "pane", "iron_bars", "_wall", "trapdoor", "chest", "anvil", "cauldron",
              "lectern", "enchanting_table", "grindstone", "composter", "stonecutter", "campfire", "farmland",
              "dirt_path", "bed", "door"]

def category(s):
    b = base(s)
    if b == "air": return None
    if b in ("water", "lava"): return "fluid"
    if b in ("lily_pad",): return "after"
    if b.endswith("_door") or b.endswith("_bed"): return "pair"
    if any(k in b for k in ATTACH_KW): return "attach"
    if any(k in b for k in PARTIAL_KW): return "partial"
    return "full"

FULL = np.zeros(len(w.pal) + 1, dtype=bool)
def recompute_full():
    global FULL
    FULL = np.array([category(s) == "full" and "leaves" not in s and "glass" not in base(s) for s in w.pal] + [False])
recompute_full()

def connects(kind, nb):
    b = base(nb)
    if kind == "fence":
        return (b.endswith("_fence") and b != "nether_brick_fence") or b.endswith("fence_gate") or (category(nb) == "full" and "leaves" not in b)
    if kind == "pane":
        return b.endswith("glass_pane") or b == "iron_bars" or b.endswith("_wall") and "banner" not in b and "torch" not in b or (category(nb) == "full" and "leaves" not in b) or b.endswith("stained_glass") or b == "glass"
    if kind == "wall":
        return (b.endswith("_wall") and "banner" not in b and "torch" not in b) or b.endswith("glass_pane") or b == "iron_bars" or b.endswith("fence_gate") or (category(nb) == "full" and "leaves" not in b)
    return False

def kind_of(b):
    if b.endswith("_fence") and not b.endswith("gate"): return "fence"
    if b.endswith("glass_pane") or b == "iron_bars": return "pane"
    if b.endswith("_wall") and "banner" not in b and "torch" not in b and "sign" not in b: return "wall"
    return None

conn_ids = [i for i, s in enumerate(w.pal) if kind_of(base(s))]
mask = np.isin(w.a, conn_ids)
xs, ys, zs = np.nonzero(mask)
for x, yi, z in zip(xs, ys, zs):
    y = yi + Y0
    s = w.pal[w.a[x, yi, z]]
    b = base(s); k = kind_of(b)
    wl = "true" if "waterlogged=true" in s else "false"
    props = {}
    for d, (dx, dz) in DIRS.items():
        props[d] = connects(k, w.get(x + dx, y, z + dz))
    if k == "fence":
        st = f"{b}[" + ",".join(f"{d}={'true' if props[d] else 'false'}" for d in DIRS) + f",waterlogged={wl}]"
    elif k == "pane":
        st = f"{b}[" + ",".join(f"{d}={'true' if props[d] else 'false'}" for d in DIRS) + f",waterlogged={wl}]"
    else:
        straight = (props["north"] and props["south"] and not props["east"] and not props["west"]) or \
                   (props["east"] and props["west"] and not props["north"] and not props["south"])
        above = w.get(x, y + 1, z)
        up = not straight or (above != "air" and category(above) is not None)
        st = f"{b}[" + ",".join(f"{d}={'low' if props[d] else 'none'}" for d in DIRS) + f",up={'true' if up else 'false'},waterlogged={wl}]"
    w.a[x, yi, z] = w.id(st)

# ================================================================== EMIT
MAXV = 32768
def greedy_boxes(ids, yrange_sorted=True):
    """Return list of (state, x1,y1,z1,x2,y2,z2) boxes for palette ids."""
    boxes = []
    for pid in ids:
        m3 = (w.a == pid)
        if not m3.any(): continue
        active = {}
        ylayers = np.nonzero(m3.any(axis=(0, 2)))[0]
        prev_y = None
        for yi in range(ylayers.min(), ylayers.max() + 2):
            rects = []
            if yi < YH and yi <= ylayers.max():
                m = m3[:, yi, :].copy()
                xs_, zs_ = np.nonzero(m)
                for x0, z0 in zip(xs_, zs_):
                    if not m[x0, z0]: continue
                    z1 = z0
                    while z1 + 1 < D and m[x0, z1 + 1]: z1 += 1
                    x1 = x0
                    while x1 + 1 < W and m[x1 + 1, z0:z1 + 1].all(): x1 += 1
                    m[x0:x1 + 1, z0:z1 + 1] = False
                    rects.append((x0, z0, x1, z1))
            new_active = {}
            for r in rects:
                if r in active:
                    y1, y2 = active.pop(r)
                    vol = (r[2] - r[0] + 1) * (r[3] - r[1] + 1) * (y2 - y1 + 2)
                    if vol <= MAXV:
                        new_active[r] = (y1, yi); continue
                    boxes.append((pid, r[0], y1, r[1], r[2], y2, r[3]))
                new_active[r] = (yi, yi)
            for r, (y1, y2) in active.items():
                boxes.append((pid, r[0], y1, r[1], r[2], y2, r[3]))
            active = new_active
    return boxes

def cmd(pid, x1, y1, z1, x2, y2, z2):
    s = w.pal[pid]
    Y1, Y2 = y1 + Y0, y2 + Y0
    if (x1, y1, z1) == (x2, y2, z2):
        return f"setblock {x1} {Y1} {z1} minecraft:{s}"
    return f"fill {x1} {Y1} {z1} {x2} {Y2} {z2} minecraft:{s}"

cats = {}
for i, s in enumerate(w.pal):
    c = category(s)
    if c: cats.setdefault(c, []).append(i)

stages = []   # list of lists of commands, executed in order
# A: clear area
clear = []
for yb in range(Y0, Y0 + YH, 1):
    pass
# clear in slabs not exceeding the block limit: 160 x 160 = 25600 per layer
for y in range(Y0, Y0 + YH):
    for (xa, xb) in ((0, 79), (80, 159)):
        clear.append(f"fill {xa} {y} 0 {xb} {y} 159 minecraft:air")
for i in range(0, len(clear), 40):
    stages.append((f"clear{i // 40:02d}", clear[i:i + 40]))

full_boxes = sorted(greedy_boxes(cats.get("full", [])), key=lambda b: (b[2], b[0]))
stages.append(("solid", [cmd(*b) for b in full_boxes]))
part_boxes = sorted(greedy_boxes(cats.get("partial", [])), key=lambda b: (b[2], b[0]))
stages.append(("partial", [cmd(*b) for b in part_boxes]))
att_boxes = sorted(greedy_boxes(cats.get("attach", [])), key=lambda b: (b[2], b[0]))
stages.append(("attach", [cmd(*b) for b in att_boxes]))
# pairs
pair_cmds = []
pids = set(cats.get("pair", []))
mask = np.isin(w.a, list(pids)) if pids else np.zeros_like(w.a, dtype=bool)
for x, yi, z in zip(*np.nonzero(mask)):
    s = w.pal[w.a[x, yi, z]]; y = yi + Y0
    if "half=upper" in s or "part=head" in s: continue
    pair_cmds.append(f"setblock {x} {y} {z} minecraft:{s}")
    if "_door" in s:
        up = w.get(x, y + 1, z)
        if "half=upper" in up: pair_cmds.append(f"setblock {x} {y + 1} {z} minecraft:{up}")
    else:
        f = s.split("facing=")[1].split(",")[0].split("]")[0]
        dx, dz = DIRS[f]
        hd = w.get(x + dx, y, z + dz)
        if "part=head" in hd: pair_cmds.append(f"setblock {x + dx} {y} {z + dz} minecraft:{hd}")
stages.append(("pairs", pair_cmds))
fl_boxes = sorted(greedy_boxes(cats.get("fluid", [])), key=lambda b: (b[2], b[0]))
stages.append(("water", [cmd(*b) for b in fl_boxes]))
af_boxes = greedy_boxes(cats.get("after", []))
stages.append(("after", [cmd(*b) for b in af_boxes] + w.items))
stages.append(("entities", ["kill @e[type=!player,tag=medieval]", "kill @e[type=item]"] + w.entities + ["kill @e[type=item]"]))

# ================================================================== WRITE DATAPACK
root = OUT
if os.path.exists(root): shutil.rmtree(root)
fdir = os.path.join(root, "data", NS, "function")
os.makedirs(os.path.join(fdir, "gen"))
with open(os.path.join(root, "pack.mcmeta"), "w") as f:
    json.dump({"pack": {"description": "Medieval Village & Castle - run /function medieval:build",
                        "pack_format": 48, "supported_formats": {"min_inclusive": 48, "max_inclusive": 999},
                        "min_format": 48, "max_format": 999}}, f, indent=2)

CHUNK = 3000
parts = []
for name, cmds in stages:
    for i in range(0, max(len(cmds), 1), CHUNK):
        parts.append((f"{name}_{i // CHUNK:02d}", cmds[i:i + CHUNK]))
total = sum(len(c) for _, c in parts)

def write(name, lines):
    with open(os.path.join(fdir, name + ".mcfunction"), "w") as f:
        f.write("\n".join(lines) + "\n")

build = [
    "# Builds the medieval village + castle in the area x=0..159, z=0..159, y=40..151",
    'tellraw @a [{"text":"[Medieval] ","color":"gold"},{"text":"Loading the area... the build starts in 5 seconds. Expect some lag!","color":"yellow"}]',
    "forceload add 0 0 159 159",
    "effect give @a minecraft:slow_falling 120 0 true",
    "tp @a 100 125 175 180 30",
]
t = 100
for i, (name, cmds) in enumerate(parts):
    build.append(f"schedule function {NS}:gen/{name} {t}t append")
    t += 3 if not name.startswith("clear") else 2
build.append(f"schedule function {NS}:done {t + 20}t append")
write("build", build)
for i, (name, cmds) in enumerate(parts):
    pct = int(100 * (i + 1) / len(parts))
    write(f"gen/{name}", [f'title @a actionbar {{"text":"Building medieval village... {pct}%","color":"gold"}}'] + cmds)
write("done", [
    "forceload remove 0 0 159 159",
    f"tp @a 100 {H[100, 148] + 1} 148 180 0",
    'tellraw @a [{"text":"[Medieval] ","color":"gold"},{"text":"Done! Welcome to the village. Hidden parkour awaits... run /function medieval:hints if you get stuck.","color":"green"}]',
    "playsound minecraft:block.bell.use master @a ~ ~ ~ 1 1",
])
write("tp_gate", [f"tp @s 100 {H[100, 148] + 1} 148 180 0"])
write("tp_castle", [f"tp @s 125 {CY + 1} 62 180 0"])
cx30 = int(round(river_cx(FALL_Z)))
write("hints", [
    'tellraw @s {"text":"=== Hidden parkour hints ===","color":"gold","bold":true}',
    'tellraw @s {"text":"1) The Waterfall Cave: where the river tumbles down in the north-west, look BEHIND the falling water.","color":"aqua"}',
    'tellraw @s {"text":"2) The Sealed Tower: one castle tower has no doors... the castle cellar barrels hide a secret.","color":"aqua"}',
    'tellraw @s {"text":"Run /function medieval:hints_more for exact locations.","color":"gray"}',
])
write("hints_more", [
    f'tellraw @s {{"text":"Waterfall cave entrance: x={cx30} y=64 z={FALL_Z} (swim to the waterfall face).","color":"yellow"}}',
    f'tellraw @s {{"text":"Sealed tower: trapdoor under the barrels at x=134 y={CY - 7} z=16 in the keep cellar.","color":"yellow"}}',
])
print("palette", len(w.pal), "commands", total, "parts", len(parts))
for name, c in stages:
    print(" ", name, len(c))
# dump paths for checking
json.dump({"cave": CAVE_PATH, "tower": [list(map(int, p)) for p in TOWER_PATH]}, open(os.path.join(os.path.dirname(os.path.abspath(root)), "paths.json"), "w"))
np.save(os.path.join(os.path.dirname(os.path.abspath(root)), "model.npy"), w.a)
json.dump(w.pal, open(os.path.join(os.path.dirname(os.path.abspath(root)), "palette.json"), "w"))
