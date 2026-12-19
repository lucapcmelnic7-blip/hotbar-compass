"""Purgatory block textures, 16x16, drawn pixel by pixel. Deterministic: same output every run.

Run: python3 tools/textures.py <out_dir>
"""
import sys, os, math, random
import numpy as np
from PIL import Image

OUT = sys.argv[1] if len(sys.argv) > 1 else "out"
os.makedirs(OUT, exist_ok=True)
N = 16


def hexc(h):
    h = h.lstrip('#')
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], dtype=float)


def tnoise(seed, cells):
    """Tileable smooth value noise on a 16x16 grid, 0..1."""
    rng = np.random.default_rng(seed)
    g = rng.random((cells, cells))
    out = np.zeros((N, N))
    for y in range(N):
        for x in range(N):
            fx, fy = x / N * cells, y / N * cells
            x0, y0 = int(fx) % cells, int(fy) % cells
            x1, y1 = (x0 + 1) % cells, (y0 + 1) % cells
            tx, ty = fx - int(fx), fy - int(fy)
            tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
            a = g[y0, x0] * (1 - tx) + g[y0, x1] * tx
            b = g[y1, x0] * (1 - tx) + g[y1, x1] * tx
            out[y, x] = a * (1 - ty) + b * ty
    return out


def fbm(seed, *cells):
    s, w, tot = np.zeros((N, N)), 1.0, 0
    for i, c in enumerate(cells):
        s += tnoise(seed + i * 17, c) * w
        tot += w
        w *= 0.5
    return s / tot


def ramp(v, stops):
    """v 0..1 -> colour through (pos, hex) stops."""
    for (p0, c0), (p1, c1) in zip(stops, stops[1:]):
        if v <= p1:
            t = 0 if p1 == p0 else (v - p0) / (p1 - p0)
            return hexc(c0) * (1 - t) + hexc(c1) * t
    return hexc(stops[-1][1])


def save(name, arr, alpha=None):
    a = np.clip(arr, 0, 255).astype(np.uint8)
    im = Image.fromarray(a, "RGB")
    if alpha is not None:
        im = im.convert("RGBA")
        im.putalpha(Image.fromarray(alpha.astype(np.uint8)))
    im.save(os.path.join(OUT, name + ".png"))


def img():
    return np.zeros((N, N, 3))


# ---------------------------------------------------------------- cloud
def cloud():
    n = fbm(11, 2, 4, 8)
    lump = fbm(12, 3, 6)
    a = img()
    for y in range(N):
        for x in range(N):
            v = n[y, x] * 0.7 + lump[y, x] * 0.3
            c = ramp(v, [(0, '#cfd9e6'), (0.35, '#e2e9f2'), (0.6, '#f0f4f9'), (0.85, '#fbfcfe'), (1, '#ffffff')])
            a[y, x] = c
    # soft puff highlights: tiny bright crescents on the upper-left of lumps
    for y in range(N):
        for x in range(N):
            if lump[y, x] > 0.62 and lump[(y + 1) % N, (x + 1) % N] < lump[y, x] - 0.03:
                a[y, x] = a[y, x] * 0.4 + hexc('#ffffff') * 0.6
    save("cloud", a)


# ---------------------------------------------------------------- rope
def rope():
    a = img()
    alpha = np.zeros((N, N))
    rng = random.Random(3)
    for y in range(N):
        for x in range(5, 11):
            # three strands twisting: diagonal bands, period 5 along y
            u = (x * 1.0 + y * 1.25) % 5.0
            strand = int(((x + y * 1.25) // 5)) % 3
            base = ['#b8925c', '#a8834e', '#c4a06a'][strand]
            c = hexc(base)
            if u < 0.9:
                c = hexc('#5e452a')          # the groove between strands
            elif u < 1.8:
                c = c * 0.82
            elif 3.0 < u < 3.9:
                c = c * 1.12 + 6             # the round of the strand catching light
            if x in (5, 10):
                c = c * 0.72                 # edges in shadow
            if rng.random() < 0.08 and u > 1:
                c = c * 1.15 + 8             # loose fibre glints
            a[y, x] = c
            alpha[y, x] = 255
    save("rope", a, alpha)


# ---------------------------------------------------------------- ash
def ash():
    n = fbm(21, 4, 8, 16)
    rng = random.Random(21)
    a = img()
    for y in range(N):
        for x in range(N):
            a[y, x] = ramp(n[y, x], [(0, '#6e6a66'), (0.4, '#86817b'), (0.7, '#98928b'), (1, '#aba49c')])
            r = rng.random()
            if r < 0.06:
                a[y, x] = hexc('#5a5653')            # cinder
            elif r < 0.10:
                a[y, x] = a[y, x] * 1.08 + 4         # pale flake
            elif r < 0.115:
                a[y, x] = hexc('#3b3735')            # charcoal grain
    a[11, 4] = hexc('#8f4a2c')                       # one dying ember
    a[11, 5] = hexc('#6d4a3a')
    save("ash", a)


# ---------------------------------------------------------------- frozen bark
def frozen_log():
    rng = random.Random(31)
    n = fbm(31, 2, 4, 8)
    frost = fbm(33, 4, 8)
    a = img()
    # five grooves that wander a little as they run down the trunk (tileable: offsets repeat every 16)
    groove_x = [1, 4, 7, 11, 14]
    for y in range(N):
        for x in range(N):
            c = ramp(n[y, x], [(0, '#463e38'), (0.5, '#5a5149'), (1, '#6c6259')])
            for gi, gx in enumerate(groove_x):
                off = round(math.sin((y / N) * 2 * math.pi * (1 + gi % 2) + gi) * 0.9)
                dx = (x - gx - off) % N
                if dx == 0:
                    c = c * 0.58
                elif dx == 1:
                    c = c * 1.12 + 3
            # rime: frost caught on the ridges in small patches
            f = frost[y, x]
            if f > 0.66:
                c = ramp(min(1, (f - 0.66) * 4), [(0, '#a7b8c6'), (0.5, '#d6e3ed'), (1, '#f4f8fb')])
            elif f > 0.6:
                c = c * 0.55 + hexc('#b3c4d1') * 0.45
            if rng.random() < 0.025 and f > 0.55:
                c = hexc('#ffffff')
            a[y, x] = c
    save("frozen_log", a)
    t = img()
    for y in range(N):
        for x in range(N):
            d = math.hypot(x - 7.5, y - 7.5)
            if d > 7.2:
                c = hexc('#4a423c')
            elif d > 6.3:
                c = hexc('#5e554d')
            else:
                ring = (d + n[y, x] * 1.2) % 2.2
                c = hexc('#cbbfae') if ring > 0.7 else hexc('#ad9f8c')
                if d < 1.2:
                    c = hexc('#8f826f')
            if d > 6.0 and frost[y, x] > 0.55:
                c = c * 0.4 + hexc('#e3edf5') * 0.6
            t[y, x] = c
    save("frozen_log_top", t)


# ---------------------------------------------------------------- statue stone
def cracks(seed, count, length):
    rng = random.Random(seed)
    pts = set()
    for _ in range(count):
        x, y = rng.randrange(N), rng.randrange(N)
        dx, dy = rng.choice([(1, 0), (0, 1), (1, 1), (-1, 1)])
        for _ in range(length):
            pts.add((x % N, y % N))
            if rng.random() < 0.4:
                dx, dy = rng.choice([(1, 0), (0, 1), (1, 1), (-1, 1), (1, -1)])
            x += dx
            y += dy
    return pts


def statue_stone():
    n = fbm(41, 2, 4, 8)
    cr = {(2, 3), (3, 3), (4, 4), (5, 4), (5, 5), (6, 6), (7, 6), (8, 7), (8, 8), (9, 9),
          (12, 10), (12, 11), (13, 12), (13, 13)}
    rng = random.Random(41)
    a = img()
    for y in range(N):
        for x in range(N):
            c = ramp(n[y, x], [(0, '#7f7c77'), (0.45, '#96938d'), (0.8, '#a8a59f'), (1, '#b5b2ac')])
            if (x, y) in cr:
                c = hexc('#55524e')
            elif ((x - 1) % N, y) in cr or (x, (y - 1) % N) in cr:
                c = c * 1.07                          # lit lip of the crack
            if rng.random() < 0.05:
                c = c * 0.9
            a[y, x] = c
    # ash settled in the low parts
    for y in range(N):
        for x in range(N):
            if n[y, x] < 0.3:
                a[y, x] = a[y, x] * 0.7 + hexc('#8a857f') * 0.3
    save("statue_stone", a)
    return a


def statue_face(stone):
    a = stone.copy()
    # a smooth, blank oval: no eyes, no mouth. "I never finished the faces."
    for y in range(N):
        for x in range(N):
            dx, dy = (x - 7.5) / 5.6, (y - 8.0) / 6.8
            d = dx * dx + dy * dy
            if d < 1:
                c = hexc('#b9b6b0') * (1 - d * 0.25) + hexc('#9b9892') * d * 0.25
                if 4 <= y <= 5 and 3 <= x <= 12:
                    c = c * 0.93                      # a faint brow, as if started
                if 6 <= y <= 9 and x in (7, 8):
                    c = c * (1.04 if x == 7 else 0.95)  # the ghost of a nose
                a[y, x] = c
            elif d < 1.22:
                a[y, x] = a[y, x] * 0.8               # the rim where the face was cut in
    save("statue_face", a)


# ---------------------------------------------------------------- spread rock
def spread_rock():
    n = fbm(51, 2, 4, 8, 16)
    rng = random.Random(51)
    a = img()
    for y in range(N):
        for x in range(N):
            c = ramp(n[y, x], [(0, '#1d1716'), (0.4, '#2c2422'), (0.7, '#3a2f2b'), (1, '#4b3a33')])
            r = rng.random()
            if r < 0.09:
                c = hexc('#120e0d')                   # pores
            elif r < 0.12:
                c = c * 1.25 + 5                      # glassy specks
            a[y, x] = c
    save("spread_rock", a)
    # veined: cracks of molten light through the same rock
    v = a.copy()
    # hand-drawn: one crack across (wraps left-right), one down (wraps top-bottom), so they run on into the next block
    across = [6, 6, 5, 5, 6, 7, 8, 8, 9, 9, 10, 9, 8, 7, 7, 6]
    cr = {(x, across[x]) for x in range(N)} | {(9, 10), (8, 11), (8, 12), (7, 13), (11, 9), (12, 8), (12, 7), (13, 6)}
    for (x, y) in cr:
        v[y, x] = hexc('#d9621f')
    for (x, y) in cr:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            p = ((x + dx) % N, (y + dy) % N)
            if p not in cr:
                v[p[1], p[0]] = v[p[1], p[0]] * 0.7 + hexc('#6e2412') * 0.3
    for (x, y) in [(3, 5), (8, 8), (10, 10), (12, 7)]:
        v[y, x] = hexc('#ffc062')                     # a few hot points
    save("spread_rock_veined", v)


cloud()
rope()
ash()
frozen_log()
s = statue_stone()
statue_face(s)
spread_rock()
print("ok")
