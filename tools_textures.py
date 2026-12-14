# Paints the Ferryman and ferry textures, laid out to match the boxes in FerrymanModel / FerryModel.
import random
from PIL import Image
random.seed(7)
OUT = 'mod/src/main/resources/assets/purgatory/textures/entity/'

def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + (255,)

def noisy(img, x0, y0, w, h, base, var=0.12, streak=False):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            k = 1 + random.uniform(-var, var)
            if streak and (x * 7 + y // 3) % 11 == 0: k *= 0.82
            img.putpixel((x, y), shade(base, k))

def faces(u, v, w, h, d):
    """Regions of a cuboid's UV: name -> (x, y, w, h)."""
    return {
        'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d),
        'east': (u, v + d, d, h), 'north': (u + d, v + d, w, h),
        'west': (u + d + w, v + d, d, h), 'south': (u + 2 * d + w, v + d, w, h),
    }

def box(img, u, v, w, h, d, base, var=0.12, streak=False):
    for (x, y, ww, hh) in faces(u, v, w, h, d).values():
        noisy(img, x, y, ww, hh, base, var, streak)

# ---------------------------------------------------------------- ferryman 128x64
CLOAK = (30, 28, 36); CLOAK2 = (38, 36, 46); DAMP = (31, 38, 35); BONE = (150, 146, 132)
WOOD = (58, 40, 28); IRON = (40, 40, 44); SOUL = (96, 214, 226); SOUL2 = (176, 246, 255)
img = Image.new('RGBA', (128, 64), (0, 0, 0, 0))

# hood 8x10x9 at (0,0): open, black inside, faint pinpoints, a rim of lighter cloth
box(img, 0, 0, 8, 10, 9, CLOAK2, 0.14, True)
fx, fy, fw, fh = faces(0, 0, 8, 10, 9)['north']
for y in range(fy, fy + fh):
    for x in range(fx, fx + fw):
        edge = x in (fx, fx + fw - 1) or y == fy
        img.putpixel((x, y), shade(CLOAK2, 1.25 + random.uniform(-.1, .1)) if edge else (5, 5, 8, 255))
img.putpixel((fx + 2, fy + 5), (52, 62, 74, 255)); img.putpixel((fx + 5, fy + 5), (52, 62, 74, 255))
# hood peak: point at the top back
tx, ty, tw, th = faces(0, 0, 8, 10, 9)['top']
for x in range(tx, tx + tw): img.putpixel((x, ty + th - 1), shade(CLOAK, 0.8))

# body 10x14x6 at (36,0): cloak with a rope belt and a bone clasp
box(img, 36, 0, 10, 14, 6, CLOAK, 0.12, True)
for name in ('north', 'south', 'east', 'west'):
    x, y, w, h = faces(36, 0, 10, 14, 6)[name]
    for xx in range(x, x + w): img.putpixel((xx, y + 10), shade((70, 58, 40), 1 + random.uniform(-.15, .1)))
nx, ny, nw, nh = faces(36, 0, 10, 14, 6)['north']
for (dx, dy) in [(4, 1), (5, 1), (4, 2), (5, 2)]: img.putpixel((nx + dx, ny + dy), shade(BONE, 1))
for y in range(ny + 3, ny + 10): img.putpixel((nx + 4, y), shade(CLOAK, 0.65))  # fold

# skirt 12x13x8 at (70,0), with damp dark patches near the bottom
box(img, 70, 0, 12, 13, 8, CLOAK, 0.12, True)
for name in ('north', 'south', 'east', 'west'):
    x, y, w, h = faces(70, 0, 12, 13, 8)[name]
    for yy in range(y + h - 5, y + h):
        for xx in range(x, x + w):
            if random.random() < 0.5: img.putpixel((xx, yy), shade(DAMP, 1 + random.uniform(-.15, .1)))

# torn hem 13x5x9 at (0,22): ragged, see-through tears at the bottom
box(img, 0, 22, 13, 5, 9, DAMP, 0.15)
for name in ('north', 'south', 'east', 'west'):
    x, y, w, h = faces(0, 22, 13, 5, 9)[name]
    for xx in range(x, x + w):
        tear = random.choice([0, 0, 1, 1, 2, 3])
        for t in range(tear): img.putpixel((xx, y + h - 1 - t), (0, 0, 0, 0))
for name in ('top', 'bottom'):
    x, y, w, h = faces(0, 22, 13, 5, 9)[name]
    for yy in range(y, y + h):
        for xx in range(x, x + w): img.putpixel((xx, yy), (0, 0, 0, 0))

# sleeves 4x15x4 at (46,22) and (64,22), bony hands at the bottom
for u in (46, 64):
    box(img, u, 22, 4, 15, 4, CLOAK2, 0.12, True)
    for name in ('north', 'south', 'east', 'west'):
        x, y, w, h = faces(u, 22, 4, 15, 4)[name]
        for yy in range(y + h - 3, y + h):
            for xx in range(x, x + w): img.putpixel((xx, yy), shade(BONE, 1 + random.uniform(-.12, .08)))
        img.putpixel((x + 1, y + h - 2), shade(BONE, 0.6))
    x, y, w, h = faces(u, 22, 4, 15, 4)['bottom']
    noisy(img, x, y, w, h, BONE, 0.1)

# pole 1x40x1 at (112,0)
box(img, 112, 0, 1, 40, 1, WOOD, 0.18)
# lantern 4x5x4 at (82,22): iron frame, soul-blue glass
box(img, 82, 22, 4, 5, 4, IRON, 0.1)
for name in ('north', 'south', 'east', 'west'):
    x, y, w, h = faces(82, 22, 4, 5, 4)[name]
    for yy in range(y + 1, y + h - 1):
        for xx in range(x + 1, x + w - 1): img.putpixel((xx, yy), SOUL2 + (255,) if yy == y + 2 else SOUL + (255,))
# cap 2x2x2 at (100,22)
box(img, 100, 22, 2, 2, 2, IRON, 0.1)
img.save(OUT + 'ferryman.png')

# ---------------------------------------------------------------- ferry 128x128
PLANK = (44, 33, 26); PLANK2 = (36, 27, 22); RIM = (58, 46, 36)
img = Image.new('RGBA', (128, 128), (0, 0, 0, 0))
def planks(x0, y0, w, h, base, horizontal=True):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            k = 1 + random.uniform(-.08, .08)
            line = (y - y0) % 4 == 3 if horizontal else (x - x0) % 4 == 3
            if line: k *= 0.7
            if random.random() < 0.015: k *= 0.6  # knots, nail holes
            img.putpixel((x, y), shade(base, k))
for name, (x, y, w, h) in faces(0, 0, 16, 2, 48).items():
    planks(x, y, w, h, PLANK2, horizontal=False)
for name, (x, y, w, h) in faces(0, 50, 1, 6, 48).items():
    planks(x, y, w, h, PLANK, horizontal=True)
    if name == 'top':
        noisy(img, x, y, w, h, RIM, 0.1)
for (x, y, w, h) in faces(98, 50, 14, 6, 1).values(): planks(x, y, w, h, PLANK, True)
for (x, y, w, h) in faces(98, 58, 12, 1, 3).values(): noisy(img, x, y, w, h, RIM, 0.1)
for (x, y, w, h) in faces(100, 64, 2, 14, 2).values(): noisy(img, x, y, w, h, (50, 38, 30), 0.15)
for (x, y, w, h) in faces(110, 64, 1, 1, 4).values(): noisy(img, x, y, w, h, IRON, 0.1)
box(img, 100, 82, 4, 5, 4, IRON, 0.1)
for name in ('north', 'south', 'east', 'west'):
    x, y, w, h = faces(100, 82, 4, 5, 4)[name]
    for yy in range(y + 1, y + h - 1):
        for xx in range(x + 1, x + w - 1): img.putpixel((xx, yy), SOUL + (255,))
img.save(OUT + 'ferry.png')
print('ok')
