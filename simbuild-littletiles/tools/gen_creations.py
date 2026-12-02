"""Generate animated LittleTiles creations (doors, lids, hatches...) as LittleTiles export text.

The format follows a real LittleTiles 1.6 export: a root group with a "fixed" structure, and
children whose structures animate ("axis" = swing about a hinge, "door" = slide by an offset).
Coordinates are in 1/16 block; the front of each creation faces +z (south), towards the viewer.
Run: python3 tools/gen_creations.py  (writes into src/main/resources/assets/simbuild_lt/creations)
"""
import itertools, os, struct

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "simbuild_lt", "creations")
G = 16

def bits(d):
    return struct.unpack(">q", struct.pack(">d", d))[0]

class Group:
    def __init__(self):
        self.tiles = {}  # block -> list of (color, box)
    def box(self, block, x0, y0, z0, x1, y1, z1, color=-1):
        assert x0 < x1 and y0 < y1 and z0 < z1, (block, x0, y0, z0, x1, y1, z1)
        self.tiles.setdefault(block, []).append((color, (x0, y0, z0, x1, y1, z1)))
        return self
    def boxes(self):
        return [b for v in self.tiles.values() for _, b in v]
    def tiles_snbt(self):
        parts = []
        for block, items in self.tiles.items():
            arr, last = [], None
            for color, b in items:
                if color != last:
                    arr.append("[I;%d]" % color)
                    last = color
                arr.append("[I;%s]" % ",".join(map(str, b)))
            parts.append('"%s":[%s]' % (block, ",".join(arr)))
        return "{" + ",".join(parts) + "}"

def axis_child(g, axis, hinge, angle, duration=12):
    """Swing about `axis` ('x','y','z') through the 1px box at `hinge` (x,y,z), by `angle` degrees."""
    a = {"x": 0, "y": 1, "z": 2}[axis]
    hx, hy, hz = hinge
    center = "[I;%d,%d,%d,%d,%d,%d,%d]" % (hx, hy, hz, hx + 1, hy + 1, hz + 1, G)
    key = {"x": "rX", "y": "rY", "z": "rZ"}[axis]
    s = ('{aS:-1,cS:0,center:%s,du:%d,hand:1b,id:"axis",in:3,locked:{mode:"TOGGLE",state:0b},rotation:{a:%d,c:0b},'
         's:[{b:1b,n:"closed"},{b:1b,n:"opened",%s:%.1fd}],sound:1b,state:{mode:"TOGGLE",state:0b},t:[]}'
         % (center, duration, a, key, angle))
    return "{grid:%d,s:%s,t:%s}" % (G, s, g.tiles_snbt())

def slide_child(g, axis, dist_blocks, hinge, duration=20):
    """Slide along `axis` by `dist_blocks` (same timeline format as a LittleTiles export)."""
    key = {"x": "oX", "y": "oY", "z": "oZ"}[axis]
    chan = {"x": "OFFX", "y": "OFFY", "z": "OFFZ"}[axis]
    hx, hy, hz = hinge
    center = "[I;%d,%d,%d,%d,%d,%d,%d]" % (hx, hy, hz, hx + 1, hy + 1, hz + 1, G)
    d = dist_blocks
    # same nesting as a real export: {a:{CHANNEL:{...},d:..,e:[],eI:0,t:start},f:from,n:name,t:to}
    anim = lambda start: '{%s:{data:[L;%dL],id:"linear",time:[I;%d]},d:%d,e:[],eI:0,t:%d}' % (chan, bits(d), duration - 2, duration, start)
    s = ('{aS:-1,cS:0,center:%s,du:%d,hand:1b,id:"door",in:0,locked:{mode:"TOGGLE",state:0b},'
         's:[{b:1b,n:"closed"},{b:1b,n:"opened",%s:%sd}],sound:1b,'
         'state:{bandwidth:1,before:0b,con:"b0",delay:1,mode:"TOGGLE",result:0b,state:0b},'
         't:[{a:%s,f:0,n:"opening",t:1},{a:%s,f:1,n:"closing",t:0}]}'
         % (center, duration, key, repr(float(d)), anim(0), anim(duration + 1)))
    return "{grid:%d,s:%s,t:%s}" % (G, s, g.tiles_snbt())

def creation(name, static, children):
    all_boxes = static.boxes() + [b for c in children for b in c[0].boxes()]
    # no two boxes may overlap
    for b1, b2 in itertools.combinations(all_boxes, 2):
        if all(b1[i] < b2[i + 3] and b2[i] < b1[i + 3] for i in range(3)):
            raise SystemExit("%s: overlap %s %s" % (name, b1, b2))
    mn = [min(b[i] for b in all_boxes) for i in range(3)]
    mx = [max(b[i + 3] for b in all_boxes) for i in range(3)]
    kids = ",".join(c[1] for c in children)
    tiles = static.tiles_snbt() if static.tiles else "{}"
    return ('{boxes:%d,c:[%s],grid:%d,min:[I;%d,%d,%d],s:{id:"fixed",n:"%s"},size:[I;%d,%d,%d],t:%s,tiles:%d,trans:0b}'
            % (len(all_boxes), kids, G, mn[0], mn[1], mn[2], name, mx[0] - mn[0], mx[1] - mn[1], mx[2] - mn[2], tiles,
               sum(len(g.tiles) for g in [static] + [c[0] for c in children])))

def child(g, snbt):
    return (g, snbt)

P = "minecraft:$wood_planks"
S = "minecraft:$stripped"
IRON = "minecraft:iron_block"
GOLD = "minecraft:gold_block"
GLASS = "minecraft:glass"
WHITE = "minecraft:white_concrete"
BLACK = "minecraft:black_concrete"
designs = []

def door(width_px=12, glass=False):
    panel = Group()
    x0, x1 = 2, 2 + width_px
    if glass:
        panel.box(P, x0, 0, 7, x1, 3, 9).box(P, x0, 29, 7, x1, 30, 9).box(P, x0, 3, 7, x0 + 2, 29, 9).box(P, x1 - 2, 3, 7, x1, 29, 9)
        panel.box(GLASS, x0 + 2, 3, 7, x1 - 2, 29, 9)
        panel.box(GOLD, x1 - 3, 14, 9, x1 - 2, 16, 10)
    else:
        panel.box(P, x0, 0, 7, x1, 30, 9).box(S, x0 + 2, 18, 9, x1 - 2, 27, 10).box(S, x0 + 2, 3, 9, x1 - 2, 14, 10)
        panel.box(GOLD, x1 - 2, 15, 9, x1 - 1, 17, 11)
    return panel

# 1. single swinging door in a frame
frame = Group().box(S, 0, 0, 6, 2, 32, 10).box(S, 14, 0, 6, 16, 32, 10).box(S, 2, 30, 6, 14, 32, 10)
designs.append(("lt_door", "Swinging Door", "animated", "oak_door", creation("Swinging Door", frame, [child(door(), axis_child(door(), "y", (2, 0, 7), 90))])))

# 2. glass door
designs.append(("lt_glass_door", "Glass Door", "animated", "glass_pane",
                creation("Glass Door", frame, [child(door(glass=True), axis_child(door(glass=True), "y", (2, 0, 7), 90))])))

# 3. double doors (2 wide), hinged at both outer edges
dframe = Group().box(S, 0, 0, 6, 2, 32, 10).box(S, 30, 0, 6, 32, 32, 10).box(S, 2, 30, 6, 30, 32, 10)
left = Group().box(P, 2, 0, 7, 16, 30, 9).box(S, 4, 4, 9, 14, 26, 10).box(GOLD, 14, 14, 9, 15, 17, 11)
right = Group().box(P, 16, 0, 7, 30, 30, 9).box(S, 18, 4, 9, 28, 26, 10).box(GOLD, 17, 14, 9, 18, 17, 11)
designs.append(("lt_double_door", "Double Doors", "animated", "dark_oak_door",
                creation("Double Doors", dframe, [child(left, axis_child(left, "y", (2, 0, 7), 90)), child(right, axis_child(right, "y", (29, 0, 7), -90))])))

# 4. garden gate (1 tall, picket)
gpost = Group().box(S, 0, 0, 7, 2, 18, 9).box(S, 14, 0, 7, 16, 18, 9)
gate = Group()
for i, x in enumerate(range(3, 14, 3)):
    gate.box(P, x, 1, 7, x + 2, 15 + (i % 2) * 1, 9)
gate.box(S, 2, 4, 6, 14, 6, 7).box(S, 2, 10, 6, 14, 12, 7)
designs.append(("lt_gate", "Picket Gate", "animated", "oak_fence_gate", creation("Picket Gate", gpost, [child(gate, axis_child(gate, "y", (2, 0, 7), 90))])))

# 5. kitchen cabinet with a swinging door
cab = Group().box(P, 0, 0, 2, 16, 14, 16).box("minecraft:smooth_quartz", 0, 14, 0, 16, 16, 16)
cdoor = Group().box(S, 1, 1, 1, 15, 13, 2).box(IRON, 12, 6, 0, 13, 9, 1)
designs.append(("lt_cabinet", "Kitchen Cabinet", "animated", "barrel", creation("Kitchen Cabinet", cab, [child(cdoor, axis_child(cdoor, "y", (1, 0, 1), -100))])))

# 6. wardrobe with two doors
wbody = Group().box(P, 0, 0, 2, 32, 32, 16)
wl = Group().box(S, 1, 1, 1, 15, 31, 2).box(GOLD, 13, 14, 0, 14, 18, 1)
wr = Group().box(S, 17, 1, 1, 31, 31, 2).box(GOLD, 18, 14, 0, 19, 18, 1)
designs.append(("lt_wardrobe_anim", "Wardrobe (opens)", "animated", "chest",
                creation("Wardrobe", wbody, [child(wl, axis_child(wl, "y", (1, 0, 1), -100)), child(wr, axis_child(wr, "y", (30, 0, 1), 100))])))

# 7. oven with a drop-down door
oven = Group().box(IRON, 0, 0, 2, 16, 14, 16).box(BLACK, 0, 14, 0, 16, 15, 16)
odoor = Group().box(BLACK, 2, 2, 1, 14, 12, 2).box(IRON, 4, 10, 0, 12, 11, 1)
designs.append(("lt_oven", "Oven (opens)", "animated", "smoker", creation("Oven", oven, [child(odoor, axis_child(odoor, "x", (2, 2, 1), 90))])))

# 8. fridge with a swinging door
fr = Group().box(WHITE, 1, 0, 3, 15, 32, 16)
fdoor = Group().box(WHITE, 1, 0, 1, 15, 32, 3).box(IRON, 12, 8, 0, 13, 24, 1)
designs.append(("lt_fridge_anim", "Fridge (opens)", "animated", "white_concrete", creation("Fridge", fr, [child(fdoor, axis_child(fdoor, "y", (1, 0, 1), -110))])))

# 9. treasure chest with a lid
cbody = Group().box(P, 1, 0, 3, 15, 9, 13).box(IRON, 7, 6, 13, 9, 9, 14)
lid = Group().box(P, 1, 9, 3, 15, 13, 13).box(GOLD, 7, 9, 13, 9, 11, 14)
designs.append(("lt_chest", "Treasure Chest (opens)", "animated", "chest", creation("Treasure Chest", cbody, [child(lid, axis_child(lid, "x", (1, 9, 3), -80))])))

# 10. laptop with an opening screen
base = Group().box("minecraft:gray_concrete", 2, 0, 4, 14, 1, 13).box(BLACK, 3, 1, 5, 13, 2, 12)
screen = Group().box("minecraft:gray_concrete", 2, 1, 12, 14, 11, 13).box("minecraft:light_blue_concrete", 3, 2, 11, 13, 10, 12)
designs.append(("lt_laptop", "Laptop (opens)", "animated", "light_blue_concrete",
                creation("Laptop", base, [child(screen, axis_child(screen, "x", (2, 1, 12), -80))])))

# 11. floor hatch / trapdoor
hframe = Group().box(S, 0, 0, 0, 16, 2, 2).box(S, 0, 0, 14, 16, 2, 16).box(S, 0, 0, 2, 2, 2, 14).box(S, 14, 0, 2, 16, 2, 14)
hatch = Group().box(P, 2, 0, 2, 14, 2, 14).box(IRON, 7, 2, 10, 9, 3, 12)
designs.append(("lt_hatch", "Floor Hatch", "animated", "oak_trapdoor", creation("Floor Hatch", hframe, [child(hatch, axis_child(hatch, "x", (2, 1, 2), -90))])))

# 12. window shutters (hang in front of a wall)
shl = Group().box(P, 0, 0, 14, 7, 24, 15)
for y in range(2, 22, 4):
    shl.box(S, 1, y, 15, 6, y + 2, 16)
shr = Group().box(P, 25, 0, 14, 32, 24, 15)
for y in range(2, 22, 4):
    shr.box(S, 26, y, 15, 31, y + 2, 16)
designs.append(("lt_shutters", "Opening Shutters", "animated", "spruce_trapdoor",
                creation("Shutters", Group(), [child(shl, axis_child(shl, "y", (0, 0, 14), -100)), child(shr, axis_child(shr, "y", (31, 0, 14), 100))])))

# 13. drawbridge (3 wide), lowers outward
towers = Group().box("minecraft:stone_bricks", 0, 0, 0, 6, 48, 6).box("minecraft:stone_bricks", 42, 0, 0, 48, 48, 6).box("minecraft:stone_bricks", 6, 40, 0, 42, 48, 6)
bridge = Group().box(P, 6, 0, 2, 42, 40, 5)
for x in (8, 22, 36):
    bridge.box(IRON, x, 2, 5, x + 2, 38, 6)
designs.append(("lt_drawbridge", "Drawbridge", "animated", "chain", creation("Drawbridge", towers, [child(bridge, axis_child(bridge, "x", (6, 0, 4), 90, 30))])))

# 14. mailbox with a flap
mpost = Group().box(S, 7, 0, 7, 9, 14, 9).box("minecraft:red_concrete", 4, 14, 3, 12, 20, 13)
flap = Group().box("minecraft:red_concrete", 4, 14, 13, 12, 20, 14).box(IRON, 7, 17, 14, 9, 18, 15)
designs.append(("lt_mailbox", "Mailbox (opens)", "street", "red_concrete", creation("Mailbox", mpost, [child(flap, axis_child(flap, "x", (4, 14, 13), 90))])))

# 15. toilet seat with opening lid (simple version; see Toilet Ibrahim for the detailed one)
tbody = Group().box(WHITE, 5, 0, 3, 11, 6, 11).box(WHITE, 4, 6, 2, 12, 9, 12).box(WHITE, 3, 6, 12, 13, 16, 16).box(IRON, 11, 14, 11, 12, 15, 12)
tlid = Group().box("minecraft:smooth_quartz", 4, 9, 2, 12, 10, 12)
designs.append(("lt_toilet_lid", "Toilet (lid opens)", "animated", "quartz_block", creation("Toilet", tbody, [child(tlid, axis_child(tlid, "x", (4, 9, 11), -90))])))

# 16. sliding glass door (2 wide)
sframe = Group().box(IRON, 0, 0, 6, 2, 32, 10).box(IRON, 30, 0, 6, 32, 32, 10).box(IRON, 2, 30, 6, 30, 32, 10).box(GLASS, 16, 0, 6, 30, 30, 7)
spanel = Group().box(IRON, 2, 0, 8, 3, 30, 9).box(IRON, 15, 0, 8, 16, 30, 9).box(GLASS, 3, 0, 8, 15, 30, 9)
designs.append(("lt_sliding_door", "Sliding Glass Door", "animated", "glass", creation("Sliding Door", sframe, [child(spanel, slide_child(spanel, "x", 0.8125, (2, 0, 8)))])))

# 17. roll-up garage door (3 wide)
garage_frame = Group().box("minecraft:stone_bricks", 0, 0, 0, 2, 40, 8).box("minecraft:stone_bricks", 46, 0, 0, 48, 40, 8).box("minecraft:stone_bricks", 2, 34, 0, 46, 40, 8)
garage = Group()
for y in range(0, 32, 4):
    garage.box(WHITE, 2, y, 3, 46, y + 3, 5).box("minecraft:light_gray_concrete", 2, y + 3, 3, 46, y + 4, 5)
designs.append(("lt_garage", "Garage Door", "animated", "white_concrete", creation("Garage Door", garage_frame, [child(garage, slide_child(garage, "y", 2.0, (2, 0, 3), 30))])))

# 18. lift platform (2x2) that rises 3 blocks
lift_frame = Group().box(IRON, 0, 0, 0, 2, 64, 2).box(IRON, 30, 0, 0, 32, 64, 2).box(IRON, 0, 0, 30, 2, 64, 32).box(IRON, 30, 0, 30, 32, 64, 32)
platform = Group().box("minecraft:smooth_stone", 2, 0, 2, 30, 2, 30).box(IRON, 2, 2, 2, 30, 3, 3)
designs.append(("lt_lift", "Lift Platform", "animated", "smooth_stone_slab", creation("Lift", lift_frame, [child(platform, slide_child(platform, "y", 3.0, (2, 0, 2), 40))])))

# 19. piano with an opening lid
pbody = Group().box(BLACK, 0, 0, 10, 32, 24, 16).box(BLACK, 0, 8, 2, 32, 12, 10).box(WHITE, 1, 12, 3, 31, 13, 9)
plid = Group().box(BLACK, 0, 12, 9, 32, 14, 10).box(BLACK, 0, 24, 10, 32, 26, 16)
designs.append(("lt_piano", "Grand Piano Lid", "animated", "black_concrete", creation("Piano", pbody, [child(plid, axis_child(plid, "x", (0, 24, 15), -60))])))

# 20. cuckoo clock door (wall)
clock = Group().box(P, 2, 0, 12, 14, 16, 16).box(P, 1, 16, 11, 15, 18, 16).box(WHITE, 4, 8, 11, 12, 14, 12)
cdoor2 = Group().box(S, 6, 2, 11, 10, 7, 12)
designs.append(("lt_clock", "Cuckoo Clock", "animated", "clock", creation("Cuckoo Clock", clock, [child(cdoor2, axis_child(cdoor2, "y", (6, 2, 11), -100))])))

os.makedirs(OUT, exist_ok=True)
with open(os.path.join(OUT, "index.txt"), "w") as idx:
    idx.write("# id | name | room | icon | file   (generated by tools/gen_creations.py, plus hand-made exports)\n")
    idx.write("lt_toilet_ibrahim | Toilet Ibrahim | bathroom | quartz_block | toilet_ibrahim.snbt\n")
    for cid, name, room, icon, snbt in designs:
        with open(os.path.join(OUT, cid + ".snbt"), "w") as f:
            f.write(snbt)
        idx.write("%s | %s | %s | %s | %s.snbt\n" % (cid, name, room, icon, cid))
print("wrote %d creations" % len(designs))
