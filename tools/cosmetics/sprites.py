"""Soft particle sprites: 4 x 4 grid of 64 px cells (fx/soft.png)."""
import math, os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
S = 64
OUT = os.path.join(os.path.dirname(__file__), '..', '..', 'mod', 'src', 'main', 'resources', 'assets', 'deflink', 'textures', 'fx', 'soft.png')
y, x = np.mgrid[0:S, 0:S].astype(np.float32)
u, v = (x + 0.5) / S * 2 - 1, (y + 0.5) / S * 2 - 1
r = np.sqrt(u * u + v * v)
a = np.arctan2(v, u)
def rgba(alpha, col=(1, 1, 1)):
    o = np.zeros((S, S, 4), np.float32)
    o[..., :3] = col
    o[..., 3] = np.clip(alpha, 0, 1)
    return o
cells = []
# 0 soft dot
cells.append(rgba(np.exp(-r ** 2 / 0.18) * (r < 1)))
# 1 four point star
st = np.exp(-np.abs(u) * 14) * np.exp(-np.abs(v) * 2.2) + np.exp(-np.abs(v) * 14) * np.exp(-np.abs(u) * 2.2) + np.exp(-r ** 2 / 0.02)
cells.append(rgba(np.clip(st, 0, 1)))
# 2 ring
cells.append(rgba(np.exp(-((r - 0.7) ** 2) / 0.01)))
# 3 smoke puff
rnd = np.random.RandomState(3)
g = rnd.rand(10, 10).astype(np.float32)
n = np.asarray(Image.fromarray(g, 'F').resize((S, S), Image.BICUBIC), np.float32)
cells.append(rgba(np.clip((1 - r) * 1.6 * (0.6 + 0.6 * n), 0, 1) * 0.85))
# 4 flame tongue (white core, alpha shaped; tinted when drawn)
fl = np.exp(-(u ** 2) / (0.08 * np.clip(1 - (v + 1) / 2, 0.05, 1) ** 1.2 + 0.01)) * np.clip((v + 1) / 2 * 1.4, 0, 1) * np.clip(1 - ((v + 1) / 2) ** 6, 0, 1)
fl = np.flipud(fl) if False else fl
cells.append(rgba(np.clip(fl * 1.3, 0, 1)))
# 5 feather (white)
fe = (np.abs(u) < 0.42 * np.sqrt(np.clip(1 - ((v + 0.1) / 0.9) ** 2, 0, 1))) & (v > -0.95)
col5 = np.ones((S, S, 3)) * (0.85 + 0.15 * np.sin((v * 8 - np.abs(u) * 3) * 6))[..., None]
col5[np.abs(u) < 0.04] = (0.95, 0.92, 0.85)
o = rgba(fe.astype(np.float32))
o[..., :3] = col5
cells.append(o)
# 6 petal
pe = ((u / 0.55) ** 2 + ((v - 0.1) / 0.85) ** 2 < 1) & ~((np.abs(u) < 0.12) & (v < -0.55))
o = rgba(pe.astype(np.float32), (1, 1, 1))
o[..., :3] *= (0.8 + 0.2 * (1 - r))[..., None]
cells.append(o)
# 7 coin face (gold, with rim and a star)
coin = r < 0.92
o = rgba(coin.astype(np.float32))
o[..., 0], o[..., 1], o[..., 2] = 1.0, 0.78, 0.22
o[(r > 0.74) & coin, :3] = (0.85, 0.6, 0.12)
o[(np.abs(np.abs(u) + np.abs(v) - 0.32) < 0.06) & (r < 0.6), :3] = (1, 0.95, 0.6)
o[..., :3] *= (0.85 + 0.3 * np.exp(-((u + v + 0.6) ** 2) / 0.05))[..., None]
cells.append(o)
# 8 heart
hx, hy = u * 1.2, -v * 1.2 + 0.25
heart = (hx ** 2 + hy ** 2 - 0.55) ** 3 - hx ** 2 * hy ** 3 < 0
cells.append(rgba(heart.astype(np.float32) * 1.0))
# 9 snowflake
sf = np.zeros((S, S))
for k in range(6):
    ang = k * math.pi / 3
    d = np.abs(-math.sin(ang) * u + math.cos(ang) * v)
    along = math.cos(ang) * u + math.sin(ang) * v
    sf = np.maximum(sf, (d < 0.06) * (along > 0) * (along < 0.9))
    for b in (0.4, 0.65):
        for s2 in (-1, 1):
            ang2 = ang + s2 * 0.6
            d2 = np.abs(-math.sin(ang2) * (u - math.cos(ang) * b) + math.cos(ang2) * (v - math.sin(ang) * b))
            al2 = math.cos(ang2) * (u - math.cos(ang) * b) + math.sin(ang2) * (v - math.sin(ang) * b)
            sf = np.maximum(sf, (d2 < 0.05) * (al2 > 0) * (al2 < 0.25))
cells.append(rgba(np.clip(sf + np.exp(-r ** 2 / 0.02), 0, 1)))
# 10 spark streak (horizontal)
cells.append(rgba(np.exp(-(v ** 2) / 0.006) * np.clip(1 - np.abs(u), 0, 1) ** 0.6 * (u > -0.95)))
# 11 footprint (pointing up)
fp = (((u / 0.36) ** 2 + ((v + 0.25) / 0.55) ** 2) < 1) | (((u / 0.3) ** 2 + ((v - 0.6) / 0.28) ** 2) < 1)
toes = np.zeros_like(u, bool)
for tx, ty, tr in ((-0.25, -0.95, 0.11), (-0.06, -1.0, 0.1), (0.12, -0.97, 0.09), (0.27, -0.88, 0.08)):
    toes |= ((u - tx) ** 2 + (v - ty * 0.85) ** 2) < tr ** 2
fpi = Image.fromarray(((fp | toes) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1.2))
cells.append(rgba(np.asarray(fpi, np.float32) / 255))
# 12 shadow blob (black, soft)
o = rgba(np.clip(1 - r, 0, 1) ** 1.2 * 0.9, (0, 0, 0))
cells.append(o)
# 13 soul flame (blue-white, alpha shape like flame but wavy)
sw = np.exp(-((u + 0.15 * np.sin(v * 4)) ** 2) / (0.06 * np.clip((1 - v) / 2, 0.05, 1) + 0.01)) * np.clip((1 - v) / 2 * 1.5, 0, 1) * np.clip(1 - ((1 - v) / 2) ** 5, 0, 1)
cells.append(rgba(np.clip(sw * 1.4, 0, 1)))
# 14 rainbow ribbon column (vertical colour bands, soft top/bottom)
rb = np.zeros((S, S, 4), np.float32)
cols = [(1, 0.2, 0.2), (1, 0.6, 0.15), (1, 0.95, 0.2), (0.3, 0.95, 0.35), (0.25, 0.7, 1), (0.35, 0.35, 1), (0.7, 0.35, 1)]
t = (y + 0.5) / S
for i, c in enumerate(cols):
    m = (t >= i / 7) & (t < (i + 1) / 7)
    rb[m, :3] = c
rb[..., 3] = np.clip(np.minimum(t, 1 - t) * 10, 0, 1) * 0.85
cells.append(rb)
# 15 crescent / rune glyph ring with ticks
rn = (np.abs(r - 0.75) < 0.05) | ((np.abs(r - 0.55) < 0.03) & (np.sin(a * 8) > 0.2))
cells.append(rgba(rn.astype(np.float32)))
atlas = np.zeros((S * 4, S * 4, 4), np.float32)
for i, c in enumerate(cells):
    atlas[(i // 4) * S:(i // 4 + 1) * S, (i % 4) * S:(i % 4 + 1) * S] = c
Image.fromarray((np.clip(atlas, 0, 1) * 255).astype(np.uint8), 'RGBA').save(OUT)
print(len(cells))
