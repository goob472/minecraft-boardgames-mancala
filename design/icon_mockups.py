"""Three 16x16 pixel-art icon options for the Oak Mancala Board item.

Writes design/icon-options.png: each option enlarged, plus at real size in an inventory slot.
Run:  python design/icon_mockups.py
"""
import math
import os
from PIL import Image, ImageDraw, ImageFont

OUT = os.path.join(os.path.dirname(__file__), "icon-options.png")

def c(h, a=255):
    return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5)) + (a,)

OAK_L, OAK, OAK_M, OAK_D, OUTLINE = c("#c7a46a"), c("#b08a56"), c("#9a7646"), c("#7a5c34"), c("#3e2c16")
PIT, PIT_D = c("#4a3420"), c("#2e1f12")
RED, RED_D, MAROON = c("#b02a2a"), c("#8e1f1f"), c("#4e0b12")
GOLD, GOLD_D = c("#f2c94c"), c("#b8862a")
MARBLES = [c(h) for h in ("#6ccf3c", "#d24fd0", "#5fb6e8", "#f2d13a", "#f08a2c", "#f28ab0", "#34b5b0", "#9a54d6")]


def outline(im):
    """Vanilla-style dark outline around the opaque shape."""
    px = im.load()
    w, h = im.size
    edge = []
    for x in range(w):
        for y in range(h):
            if px[x, y][3] == 0 and any(0 <= x + dx < w and 0 <= y + dy < h and px[x + dx, y + dy][3] > 0 and px[x + dx, y + dy] != OUTLINE
                                        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                edge.append((x, y))
    for p in edge:
        px[p] = OUTLINE
    return im


def option_a():
    """Flat, top-down: the board on its red cloth, like a map or painting item."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    for x in range(1, 15):
        for y in range(3, 13):
            px[x, y] = MAROON if y in (3, 12) else (RED_D if (x + y) % 4 == 0 else RED)
    for y in range(4, 12, 2):           # woven fringe on the short ends
        px[1, y] = MAROON
        px[14, y] = MAROON
    for x in range(2, 14):
        for y in range(5, 11):
            px[x, y] = OAK_L if y == 5 else (OAK_D if y == 10 else (OAK_M if (x * 3 + y) % 5 == 0 else OAK))
    for y in range(6, 10):              # stores
        px[3, y] = PIT
        px[12, y] = PIT
    px[3, 8] = MARBLES[2]
    px[12, 7] = MARBLES[1]
    k = 0
    for x in (5, 7, 8, 10):             # pits, two rows, hinge between 7 and 8
        for y in (6, 8):
            px[x, y] = MARBLES[k % 8]
            px[x, y + 1] = PIT_D
            k += 3
    for y in range(5, 11):
        if px[7, y] in (OAK, OAK_M, OAK_L, OAK_D):
            pass
    return outline(im)


def option_b():
    """Diagonal, like a vanilla tool or boat: the board tilted from bottom-left to top-right."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    ang = math.radians(-45)
    ca, sa = math.cos(ang), math.sin(ang)
    for x in range(16):
        for y in range(16):
            dx, dy = x + 0.5 - 8, y + 0.5 - 8
            u = dx * ca - dy * sa           # along the board
            v = dx * sa + dy * ca           # across it
            if abs(u) <= 8.6 and abs(v) <= 3.1:
                if abs(v) > 2.3:
                    px[x, y] = RED if v > 0 else RED_D          # cloth peeking out along both long edges
                elif abs(u) > 7.4:
                    px[x, y] = OAK_D
                else:
                    px[x, y] = OAK_L if v < -1.6 else OAK
    # stores at both ends, pits in two rows along the board
    def at(u, v):
        x = 8 + u * ca + v * sa
        y = 8 - u * sa + v * ca
        return int(math.floor(x)), int(math.floor(y))
    for u in (-6.1, 6.1):
        for v in (-0.6, 0.6):
            px[at(u, v)] = PIT
    k = 0
    for u in (-3.6, -1.4, 1.4, 3.6):
        for v in (-1.1, 1.1):
            p = at(u, v)
            px[p] = MARBLES[k % 8]
            k += 3
    return outline(im.transpose(Image.FLIP_LEFT_RIGHT))   # bottom-left to top-right, like vanilla tools


def option_c():
    """Three-quarter view with thickness: the board's top and front edge, marbles spilling beside it."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    for x in range(0, 16):              # cloth under the board, a little wider
        for y in range(5, 13):
            if y >= 11 or x in (0, 15):
                px[x, y] = MAROON if (x + y) % 3 == 0 else RED
    for x in range(1, 15):              # board top face
        for y in range(4, 10):
            px[x, y] = OAK_L if y == 4 else (OAK_M if (x * 5 + y) % 7 == 0 else OAK)
    for x in range(1, 15):              # front edge (thickness)
        px[x, 10] = OAK_D
        px[x, 11] = OAK_M if x % 3 else OAK_D
    for y in range(5, 9):               # stores
        px[2, y] = PIT
        px[13, y] = PIT
    px[2, 7] = MARBLES[6]
    px[13, 6] = MARBLES[3]
    k = 0
    for x in (4, 6, 9, 11):             # pits: 2 wide holes with a marble showing
        for y in (5, 7):
            px[x, y] = PIT_D
            px[x + 1, y] = MARBLES[k % 8]
            k += 3
    for y in range(4, 10):              # brass hinge line in the middle
        px[8, y] = GOLD_D if y % 2 else GOLD
    px[3, 13], px[5, 14], px[12, 14] = MARBLES[1], MARBLES[2], MARBLES[4]   # a few loose marbles
    return outline(im)


def slot(icon, scale=2):
    """The icon at real size (2x GUI scale) in a vanilla-style inventory slot."""
    s = 18 * scale
    im = Image.new("RGBA", (s, s), c("#8b8b8b"))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, s - 1, scale - 1], fill=c("#373737"))
    d.rectangle([0, 0, scale - 1, s - 1], fill=c("#373737"))
    d.rectangle([0, s - scale, s - 1, s - 1], fill=c("#ffffff"))
    d.rectangle([s - scale, 0, s - 1, s - 1], fill=c("#ffffff"))
    big = icon.resize((16 * scale, 16 * scale), Image.NEAREST)
    im.alpha_composite(big, (scale, scale))
    return im


def main():
    opts = [("A  Flat, top-down", option_a()), ("B  Diagonal", option_b()), ("C  Three-quarter", option_c())]
    big = 16 * 14
    W, H = len(opts) * (big + 60) + 40, big + 170
    sheet = Image.new("RGBA", (W, H), c("#c6c6c6"))
    d = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype("arialbd.ttf", 22)
        small = ImageFont.truetype("arial.ttf", 16)
    except OSError:
        font = small = ImageFont.load_default()
    for i, (name, icon) in enumerate(opts):
        x0 = 40 + i * (big + 60)
        checker = Image.new("RGBA", (big, big), c("#b4b4b4"))
        cd = ImageDraw.Draw(checker)
        for gx in range(16):
            for gy in range(16):
                if (gx + gy) % 2:
                    cd.rectangle([gx * 14, gy * 14, gx * 14 + 13, gy * 14 + 13], fill=c("#a8a8a8"))
        checker.alpha_composite(icon.resize((big, big), Image.NEAREST))
        sheet.alpha_composite(checker, (x0, 50))
        d.text((x0, 14), name, fill=c("#1e1e1e"), font=font)
        s = slot(icon, 3)
        sheet.alpha_composite(s, (x0, 50 + big + 20))
        sheet.alpha_composite(slot(icon, 2), (x0 + 70, 50 + big + 29))
        d.text((x0 + 120, 50 + big + 34), "in-game size", fill=c("#3a3a3a"), font=small)
    sheet.save(OUT)
    for name, icon in opts:
        icon.save(os.path.join(os.path.dirname(__file__), f"icon-{name[0].lower()}.png"))
    print(OUT)


if __name__ == "__main__":
    main()
