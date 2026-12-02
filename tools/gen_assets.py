"""Generates block/item models, blockstates, loot tables, recipes and textures for the Mancala mod.

Run from the project root:  python tools/gen_assets.py
Board geometry is laid out on a 1/8-pixel grid for a board facing NORTH:
local +x = the board's right (east), local +z = player 1's side (south).
The board spans two blocks: "main" covers x 0..16 px, "side" covers x 16..32 px.
"""
import json, os, math
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources")
A = os.path.join(ROOT, "assets", "mancala")
D = os.path.join(ROOT, "data", "mancala")
E = 8  # grid cells per pixel


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, indent=2)


# ---------------------------------------------------------------- geometry
BX0, BX1, BZ0, BZ1 = 8, 248, 22, 106          # board footprint (eighths)
PITS = []
for k in range(6):
    PITS.append((47 + 28 * k, 28, 22, 32, 6))   # row A (player 2, far)
    PITS.append((47 + 28 * k, 68, 22, 32, 6))   # row B (player 1, near)
PITS.append((16, 28, 26, 72, 8))                # left store (player 2)
PITS.append((214, 28, 26, 72, 8))               # right store (player 1)


def in_pit(p, x, z):
    px, pz, w, d, r = p
    dx, dz = x - px, z - pz
    if dx < 0 or dz < 0 or dx >= w or dz >= d:
        return False
    ex, ez = min(dx, w - 1 - dx), min(dz, d - 1 - dz)
    cx, cz = max(0, r - ex - 0.5), max(0, r - ez - 0.5)
    return cx * cx + cz * cz <= r * r


def in_pit_rect(p, x, z):
    px, pz, w, d, r = p
    return px <= x < px + w and pz <= z < pz + d


def solid_top(x, z):
    # The model cuts plain rectangular openings; the rounded corners are drawn by the board renderer
    # as smooth curves (block models can only be built from boxes, which would make the curves stair-stepped).
    if not (BX0 <= x < BX1 and BZ0 <= z < BZ1):
        return False
    return not any(in_pit_rect(p, x, z) for p in PITS)


def greedy(mask_fn, x0, x1, z0, z1):
    used = set()
    rects = []
    for z in range(z0, z1):
        x = x0
        while x < x1:
            if mask_fn(x, z) and (x, z) not in used:
                w = 0
                while x + w < x1 and mask_fn(x + w, z) and (x + w, z) not in used:
                    w += 1
                h = 1
                while z + h < z1 and all(mask_fn(x + i, z + h) and (x + i, z + h) not in used for i in range(w)):
                    h += 1
                for j in range(h):
                    for i in range(w):
                        used.add((x + i, z + j))
                rects.append((x, z, x + w, z + h))
                x += w
            else:
                x += 1
    return rects


def uv(face, x1, y1, z1, x2, y2, z2):
    if face == "up":
        return [x1, z1, x2, z2]
    if face == "down":
        return [x1, 16 - z2, x2, 16 - z1]
    if face == "north":
        return [16 - x2, 16 - y2, 16 - x1, 16 - y1]
    if face == "south":
        return [x1, 16 - y2, x2, 16 - y1]
    if face == "west":
        return [z1, 16 - y2, z2, 16 - y1]
    return [16 - z2, 16 - y2, 16 - z1, 16 - y1]


def r4(v):
    return round(v, 4)


class Box:
    def __init__(self, x1, y1, z1, x2, y2, z2, faces):
        self.c = (x1, y1, z1, x2, y2, z2)
        self.faces = faces  # face -> (texture, rotation)


def board_boxes():
    """All board boxes in px, x 0..32."""
    boxes = []
    # cloth (one per half so each half gets its own texture slice)
    for half, tex in ((0, "#cloth_l"), (16, "#cloth_r")):
        f = {k: (tex, 0) for k in ("up", "north", "south", "west", "east", "down")}
        boxes.append(Box(half, 0, 0, half + 16, 0.5, 16, f))
    bark = ("#bark", 90)
    # bevelled lower layers
    for (y1, y2, ix, iz) in ((0.5, 0.75, 2, 4), (0.75, 1.0, 0, 2)):
        x1, x2, z1, z2 = (BX0 + ix) / E, (BX1 - ix) / E, (BZ0 + iz) / E, (BZ1 - iz) / E
        boxes.append(Box(x1, y1, z1, x2, y2, z2, {
            "up": ("#floor", 0), "down": bark, "north": bark, "south": bark,
            "west": ("#end", 0), "east": ("#end", 0)}))
    # top layer with pits carved out
    for (x1, z1, x2, z2) in greedy(solid_top, BX0, BX1, BZ0, BZ1):
        f = {"up": ("#top", 90), "down": bark}
        f["north"] = bark if z1 == BZ0 else ("#wall", 90)
        f["south"] = bark if z2 == BZ1 else ("#wall", 90)
        f["west"] = ("#end", 0) if x1 == BX0 else ("#wall", 90)
        f["east"] = ("#end", 0) if x2 == BX1 else ("#wall", 90)
        boxes.append(Box(x1 / E, 1.0, z1 / E, x2 / E, 1.75, z2 / E, f))
    # painted store bands on the long sides
    for (bx1, bx2, tex) in ((10, 14, "#paint_red"), (242, 246, "#paint_blue")):
        for (y1, y2, iz) in ((0.5, 0.75, 4), (0.75, 1.0, 2), (1.0, 1.5, 0)):
            z1, z2 = (BZ0 + iz) / E - 0.02, (BZ1 - iz) / E + 0.02
            f = {"north": (tex, 0), "south": (tex, 0)}
            if y1 == 0.5:
                f["down"] = (tex, 0)
            boxes.append(Box(bx1 / E, y1 - (0.02 if y1 == 0.5 else 0), z1, bx2 / E, y2, z2, f))
    # centre hinge: a thin dark line inlaid in the top surface, inside the board's outline
    boxes.append(Box(127 / E, 1.74, BZ0 / E + 0.05, 129 / E, 1.755, BZ1 / E - 0.05, {"up": ("#hinge", 0)}))
    return boxes


def split(boxes, at):
    out_l, out_r = [], []
    for b in boxes:
        x1, y1, z1, x2, y2, z2 = b.c
        if x2 <= at:
            out_l.append(b)
        elif x1 >= at:
            out_r.append(b)
        else:
            fl = {k: v for k, v in b.faces.items() if k != "east"}
            fr = {k: v for k, v in b.faces.items() if k != "west"}
            out_l.append(Box(x1, y1, z1, at, y2, z2, fl))
            out_r.append(Box(at, y1, z1, x2, y2, z2, fr))
    return out_l, out_r


def elements(boxes, dx=0.0, dy=0.0, uv_off=0.0):
    els = []
    for b in boxes:
        x1, y1, z1, x2, y2, z2 = b.c
        faces = {}
        for face, (tex, rot) in b.faces.items():
            u = uv(face, x1 - uv_off, y1, z1, x2 - uv_off, y2, z2)
            if rot in (90, 270):
                # A quarter-turned texture runs across the face the other way, so swap the UV extents too;
                # otherwise a long thin face squeezes a whole texture into a sliver (the streaky look).
                u = [u[1], u[0], u[3], u[2]]
            u = [r4(min(16, max(0, v))) for v in u]
            fo = {"texture": tex, "uv": u}
            if rot:
                fo["rotation"] = rot
            if face == "down" and y1 == 0:
                fo["cullface"] = "down"
            faces[face] = fo
        els.append({"from": [r4(x1 + dx), r4(y1 + dy), r4(z1)], "to": [r4(x2 + dx), r4(y2 + dy), r4(z2)], "faces": faces})
    return els


# Every vanilla wood gets its own board and chair. Spruce keeps the original ids (mancala_board, spruce_chair).
WOODS = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "bamboo", "crimson", "warped"]


def board_id(w):
    return "mancala_board" if w == "spruce" else f"{w}_mancala_board"


def log_name(w):
    return {"bamboo": "bamboo_block", "crimson": "crimson_stem", "warped": "warped_stem"}.get(w, f"{w}_log")


def board_tex(w):
    log = log_name(w)
    return {
        "particle": f"minecraft:block/{log}",
        "cloth_l": "mancala:block/cloth_left", "cloth_r": "mancala:block/cloth_right",
        "bark": f"minecraft:block/{log}", "end": f"minecraft:block/{log}_top",
        "top": f"minecraft:block/stripped_{log}", "wall": f"minecraft:block/stripped_{log}",
        # pit floors are a darker wood than the top; dark oak uses its own bark so the pits still read
        "floor": "minecraft:block/dark_oak_log" if w == "dark_oak" else "minecraft:block/dark_oak_planks",
        "hinge": "mancala:block/hinge",
        "paint_red": "minecraft:block/red_concrete", "paint_blue": "minecraft:block/blue_concrete",
    }


def gen_board():
    boxes = board_boxes()
    left, right = split(boxes, 16)
    item_els = elements(left, dx=-8, dy=7) + elements(right, dx=-8, dy=7, uv_off=16)
    for w in WOODS:
        bid, tex = board_id(w), board_tex(w)
        write(os.path.join(A, f"models/block/{bid}_main.json"),
              {"ambientocclusion": False, "textures": tex, "elements": elements(left)})
        write(os.path.join(A, f"models/block/{bid}_side.json"),
              {"ambientocclusion": False, "textures": tex, "elements": elements(right, dx=-16, uv_off=16)})
        # item model: both halves, shifted so the board is centred in the item frame
        write(os.path.join(A, f"models/item/{bid}.json"), {
            "textures": tex, "elements": item_els,
            "display": {
                "gui": {"rotation": [30, 45, 0], "translation": [0, 0, 0], "scale": [0.42, 0.42, 0.42]},
                "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.3, 0.3, 0.3]},
                "fixed": {"rotation": [90, 0, 0], "translation": [0, 0, 0], "scale": [0.45, 0.45, 0.45]},
                "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.3, 0.3, 0.3]},
                "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.35, 0.35, 0.35]},
                "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.35, 0.35, 0.35]},
            }})
        variants = {}
        for facing, rot in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
            for part in ("main", "side"):
                v = {"model": f"mancala:block/{bid}_{part}"}
                if rot:
                    v["y"] = rot
                variants[f"facing={facing},part={part}"] = v
        write(os.path.join(A, f"blockstates/{bid}.json"), {"variants": variants})
    print("board elements:", len(left), "+", len(right))


# ---------------------------------------------------------------- chair
def chair_boxes(cushion):
    P = "#planks"
    allp = lambda: {k: (P, 0) for k in ("up", "down", "north", "south", "west", "east")}
    b = []
    for (x, z) in ((2, 2), (12, 2), (2, 12), (12, 12)):
        b.append(Box(x, 0, z, x + 2, 7, z + 2, allp()))                 # legs
    b.append(Box(2, 7, 2, 14, 9, 14, allp()))                             # seat
    for x in (2, 12):
        b.append(Box(x, 9, 12, x + 2, 20, 14, allp()))                   # back posts
    b.append(Box(4, 12, 12.5, 12, 13, 13.5, allp()))                      # middle rail
    b.append(Box(2, 17, 12, 14, 20, 14, allp()))                          # top rail
    b.append(Box(4, 3, 2.5, 12, 4, 3.5, allp()))                          # front stretcher
    b.append(Box(4, 3, 12.5, 12, 4, 13.5, allp()))                        # back stretcher
    if cushion:
        b.append(Box(3, 9, 2.5, 13, 10, 12, {k: ("#cushion", 0) for k in ("up", "north", "south", "west", "east")}))
    return b


def clip_box(b, axis, lo, hi):
    """Part of a box between lo and hi on one axis (0=x, 1=y), dropping the faces on the cut lines, or None."""
    c = list(b.c)
    a1, a2 = c[axis], c[axis + 3]
    n1, n2 = max(a1, lo), min(a2, hi)
    if n2 <= n1:
        return None
    c[axis], c[axis + 3] = n1, n2
    low_face, high_face = ("west", "east") if axis == 0 else ("down", "up")
    faces = dict(b.faces)
    if n1 > a1:
        faces.pop(low_face, None)
    if n2 < a2:
        faces.pop(high_face, None)
    return Box(*c, faces)


def chair_part_elements(boxes, dx, part):
    """Elements of one block cell of a chair shifted by dx pixels: part 'main' is the chair's own cell,
    'side' the neighbouring cell it hangs into. Parts above 16 px get their own UV band so every face
    shows real texture (the top rail used to get a zero-height UV and rendered broken)."""
    els = []
    cell_lo = 0 if part == "main" else (16 if dx > 0 else -16)
    for b in boxes:
        moved = Box(b.c[0] + dx, b.c[1], b.c[2], b.c[3] + dx, b.c[4], b.c[5], b.faces)
        cut = clip_box(moved, 0, cell_lo, cell_lo + 16)
        if cut is None:
            continue
        for ylo, yhi in ((0, 16), (16, 32)):
            piece = clip_box(cut, 1, ylo, yhi)
            if piece is None:
                continue
            x1, y1, z1, x2, y2, z2 = piece.c
            lx1, lx2 = x1 - cell_lo, x2 - cell_lo        # cell-local x for both geometry and UV
            faces = {}
            for face, (tex, rot) in piece.faces.items():
                u = uv(face, lx1, y1 - ylo, z1, lx2, y2 - ylo, z2)
                faces[face] = {"texture": tex, "uv": [r4(max(0, min(16, v))) for v in u]}
            els.append({"from": [r4(lx1), y1, z1], "to": [r4(lx2), y2, z2], "faces": faces})
    return els


def gen_chair():
    for w in WOODS:
        variants = {}
        for cushion in ("none", "red", "blue"):
            tex = {"particle": f"minecraft:block/{w}_planks", "planks": f"minecraft:block/{w}_planks"}
            if cushion != "none":
                tex["cushion"] = f"minecraft:block/{cushion}_wool"
            for shift, dx in (("none", 0), ("left", -8), ("right", 8)):
                for part in (("main",) if shift == "none" else ("main", "side")):
                    name = f"{w}_chair_{shift}_{cushion}_{part}"
                    write(os.path.join(A, f"models/block/{name}.json"),
                          {"parent": "minecraft:block/block", "textures": tex,
                           "elements": chair_part_elements(chair_boxes(cushion != "none"), dx, part)})
                    for facing, rot in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
                        v = {"model": f"mancala:block/{name}"}
                        if rot:
                            v["y"] = rot
                        variants[f"cushion={cushion},facing={facing},part={part},shift={shift}"] = v
            # an unshifted chair never has a side part; give it the main model anyway so every state has one
            for facing, rot in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
                v = {"model": f"mancala:block/{w}_chair_none_{cushion}_main"}
                if rot:
                    v["y"] = rot
                variants[f"cushion={cushion},facing={facing},part=side,shift=none"] = v
        write(os.path.join(A, f"blockstates/{w}_chair.json"), {"variants": variants})


# ---------------------------------------------------------------- data
def gen_data():
    for w in WOODS:
        bid = board_id(w)
        write(os.path.join(D, f"loot_table/blocks/{bid}.json"), {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "bonus_rolls": 0,
                       "entries": [{"type": "minecraft:item", "name": f"mancala:{bid}",
                                    "conditions": [{"condition": "minecraft:block_state_property", "block": f"mancala:{bid}",
                                                    "properties": {"part": "main"}}]}],
                       "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
        # rows 2-3 of the grid (a two-row recipe also fits in the top two rows); the planks and slab pick the wood
        write(os.path.join(D, f"recipe/{bid}.json"), {
            "type": "minecraft:crafting_shaped", "category": "misc", "group": "mancala_board",
            "pattern": ["PRB", "OSO"],
            "key": {"P": {"item": "minecraft:paper"}, "R": {"item": "minecraft:red_dye"}, "B": {"item": "minecraft:blue_dye"},
                    "O": {"item": f"minecraft:{w}_planks"}, "S": {"item": f"minecraft:{w}_slab"}},
            "result": {"id": f"mancala:{bid}", "count": 1}})
    # boards and chairs break by hand only (no tool speeds them up)


# ---------------------------------------------------------------- textures
def hexc(s):
    return tuple(int(s[i:i + 2], 16) for i in (1, 3, 5)) + (255,)


MAROON = "#4e0b12"


def cloth_color(px, pz):
    """32 x 16 cloth, mirror-symmetric both ways so each player sees the same pattern from their seat."""
    px = min(px, 31 - px)          # 0..15, mirrored at the board's centre line
    pz = min(pz, 15 - pz)          # 0..7, mirrored between the two players' sides
    if px == 0:
        return MAROON if pz % 2 else "#b02a2a"   # woven fringe on the short ends
    if pz == 0 or px == 1:
        return "#6a1616"
    zz = (pz + abs(px % 4 - 2)) % 5
    return MAROON if zz == 0 else ("#8e1f1f" if zz == 3 else "#b02a2a")


def gen_textures():
    tdir = os.path.join(A, "textures/block")
    os.makedirs(tdir, exist_ok=True)
    for name, off in (("cloth_left", 0), ("cloth_right", 16)):
        im = Image.new("RGBA", (16, 16))
        for x in range(16):
            for z in range(16):
                im.putpixel((x, z), hexc(cloth_color(x + off, z)))
        im.save(os.path.join(tdir, name + ".png"))
    im = Image.new("RGBA", (16, 16))
    for x in range(16):
        for y in range(16):
            c = "#2b2b2f" if (x + y) % 5 else "#45454b"
            if y % 4 == 0:
                c = "#55555c"
            im.putpixel((x, y), hexc(c))
    im.save(os.path.join(tdir, "hinge.png"))
    # marble: white glass bead with a highlight; tinted per marble in the renderer
    edir = os.path.join(A, "textures/entity")
    os.makedirs(edir, exist_ok=True)
    im = Image.new("RGBA", (4, 4))
    shade = [[255, 235, 220, 200], [235, 220, 205, 190], [220, 205, 190, 175], [200, 190, 175, 165]]
    for x in range(4):
        for y in range(4):
            v = shade[y][x]
            im.putpixel((x, y), (v, v, v, 255))
    im.putpixel((0, 0), (255, 255, 255, 255))
    im.save(os.path.join(edir, "marble.png"))
    # white texture for highlight quads
    Image.new("RGBA", (4, 4), (255, 255, 255, 255)).save(os.path.join(edir, "white.png"))


def gen_icon():
    """128x128 mod icon for the Mods list: the board seen from above on its cloth (drawn at 64x64, scaled 2x)."""
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = im.load()
    for x in range(64):                         # cloth, same pattern as the block texture, 2 icon px per texel
        for y in range(16, 48):
            px[x, y] = hexc(cloth_color(x // 2, (y - 16) // 2))
    wood, dark, edge, floor = hexc("#9c7a4c"), hexc("#7a5a36"), hexc("#3c2a1a"), hexc("#4a3420")
    for x in range(2, 62):
        for y in range(21, 43):
            px[x, y] = edge if y in (21, 42) or x in (2, 61) else (dark if (x + y * 3) % 7 == 0 else wood)
    colors = [hexc(c) for c in ("#6ccf3c", "#d24fd0", "#5fb6e8", "#f2d13a", "#f08a2c", "#f28ab0", "#34b5b0", "#9a54d6")]

    def hollow(x0, y0, w, h, n, seed):
        for x in range(x0, x0 + w):
            for y in range(y0, y0 + h):
                corner = (x in (x0, x0 + w - 1)) and (y in (y0, y0 + h - 1))
                if not corner:
                    px[x, y] = floor
        spots = [(x0 + 1 + (i % 2) * 2, y0 + 1 + (i // 2) * 2) for i in range(n)]
        for i, (sx, sy) in enumerate(spots):
            px[sx, sy] = colors[(seed + i * 3) % len(colors)]
            px[sx + 1, sy] = colors[(seed + i * 3) % len(colors)]

    hollow(4, 23, 7, 18, 0, 0)                  # stores
    hollow(53, 23, 7, 18, 0, 0)
    for k in range(6):
        hollow(12 + k * 7, 23, 5, 8, 4, k * 2)
        hollow(12 + k * 7, 33, 5, 8, 4, k * 2 + 1)
    for y in range(22, 42):                     # hinge line
        px[32, y] = hexc("#2b2b2f")
    im.resize((128, 128), Image.NEAREST).save(os.path.join(ROOT, "mancala_logo.png"))


if __name__ == "__main__":
    gen_icon()
    gen_board()
    gen_chair()
    gen_data()
    gen_textures()
    print("done")
