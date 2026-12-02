"""Check furniture files against vanilla data.

Usage: python3 tools/validate_furniture.py <reports_dir> <furniture.txt>...
<reports_dir> comes from: java -DbundlerMainClass=net.minecraft.data.Main -jar server.jar --reports
"""
import itertools, json, os, sys

reports = sys.argv[1]
blocks = json.load(open(os.path.join(reports, "blocks.json")))
items = set(k.split(":")[1] for k in json.load(open(os.path.join(reports, "registries.json")))["minecraft:item"]["entries"])
WOODS = [("oak", "oak_log"), ("spruce", "spruce_log"), ("birch", "birch_log"), ("jungle", "jungle_log"), ("acacia", "acacia_log"),
         ("dark_oak", "dark_oak_log"), ("mangrove", "mangrove_log"), ("cherry", "cherry_log"), ("crimson", "crimson_stem"), ("warped", "warped_stem")]
COLORS = ["white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime", "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink"]
DIRS = {"north": ("east", "z", "x"), "east": ("south", "x", "z"), "south": ("west", "z", "x"), "west": ("north", "x", "z")}
OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}

def expand(spec, wood, log, color, facing):
    right, fa, ra = DIRS[facing]
    return (spec.replace("$stripped", "stripped_" + log).replace("$log", log).replace("$wood", wood).replace("$color", color)
            .replace("@FA", fa).replace("@RA", ra).replace("@B", facing).replace("@F", OPP[facing])
            .replace("@R", right).replace("@L", OPP[right]))

errors = set()
def check_state(spec, where, full_only=False):
    bid, props = spec, ""
    if "[" in spec:
        bid, props = spec[:spec.index("[")], spec[spec.index("[") + 1:].rstrip("]")
    b = blocks.get("minecraft:" + bid)
    if b is None:
        errors.add(f"{where}: unknown block {bid}"); return
    for kv in filter(None, props.split(",")):
        k, v = kv.split("=")
        if k not in b.get("properties", {}):
            errors.add(f"{where}: {bid} has no property {k}")
        elif v not in b["properties"][k]:
            errors.add(f"{where}: {bid}.{k} can't be {v}")

total = 0
for path in sys.argv[2:]:
    cur, boxes = None, []
    def finish():
        # detailed furniture: overlapping boxes would break placement
        for (a, sa), (b, sb) in itertools.combinations(boxes, 2):
            if all(a[i] < b[i + 3] and b[i] < a[i + 3] for i in range(3)):
                errors.add(f"{cur}: boxes overlap {a} {sa} / {b} {sb}")
    for n, line in enumerate(open(path), 1):
        line = line.strip()
        if not line or line.startswith("#") or line.startswith("@"):
            continue
        if line.startswith(">"):
            if cur: finish()
            h = [x.strip() for x in line[1:].split("|")]
            cur, boxes = h[0], []
            total += 1
            for w, l in WOODS:
                for c in COLORS:
                    icon = expand(h[2], w, l, c, "north").split("[")[0]
                    if icon not in items and "minecraft:" + icon not in blocks:
                        errors.add(f"{cur}: icon {icon} not found")
            continue
        t = line.split()
        nums = [int(x) for x in t[:-1]]
        spec = t[-1]
        if len(nums) == 6:
            boxes.append((nums, spec))
            if not (nums[0] < nums[3] and nums[1] < nums[4] and nums[2] < nums[5]):
                errors.add(f"{cur}: empty box {nums}")
        for (w, l), c, f in itertools.product(WOODS, COLORS, DIRS):
            check_state(expand(spec, w, l, c, f), f"{os.path.basename(path)}:{n} ({cur})")
    if cur: finish()

for e in sorted(errors):
    print(e)
print(f"{total} furniture checked, {len(errors)} problems")
sys.exit(1 if errors else 0)
