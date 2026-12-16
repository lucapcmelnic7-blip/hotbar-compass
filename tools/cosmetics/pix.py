"""Pixel-art paints for Essential-style cosmetics: Minecraft-scale texels, small palettes, crisp edges."""
import math
import numpy as np
from kit import Model, rgb

P = 1  # texels per model pixel (Minecraft scale)


def ramp(base, shades=(1.14, 1.0, 0.9, 0.79)):
    c = rgb(base) if isinstance(base, str) else np.array(base, np.float32)
    return [np.clip(c * s, 0, 1) for s in shades]


def _img(w, h):
    o = np.zeros((h, w, 4), np.float32)
    o[..., 3] = 1
    return o


def px(base, weights=(0.14, 0.52, 0.24, 0.10), rim=True, shades=(1.14, 1.0, 0.9, 0.79)):
    """Noisy pixel material like Minecraft's wool, leather, planks..."""
    pal = ramp(base, shades)
    def p(w, h, seed):
        rnd = np.random.RandomState(seed & 0x7fffffff)
        o = _img(w, h)
        idx = rnd.choice(len(pal), size=(h, w), p=np.array(weights) / sum(weights))
        for i, c in enumerate(pal):
            o[idx == i, :3] = c
        if rim and h >= 3:
            o[0, :, :3] = np.clip(o[0, :, :3] * 1.12, 0, 1)
            o[-1, :, :3] *= 0.82
        return o
    return p


def gray(rim=True):
    """For tinted parts: light greys that take the player's colour."""
    return px('#ffffff', shades=(1.0, 0.9, 0.82, 0.72), rim=rim)


def metal(base):
    pal = ramp(base, (1.35, 1.1, 0.9, 0.7))
    def p(w, h, seed):
        o = _img(w, h)
        y, x = np.mgrid[0:h, 0:w]
        band = ((x + y) % 5 == 0)
        o[..., :3] = pal[2]
        o[y < max(1, h // 3), :3] = pal[1]
        o[band, :3] = pal[0]
        if h >= 2:
            o[-1, :, :3] = pal[3]
        return o
    return p


def solid(col, a=1.0):
    c = rgb(col)
    def p(w, h, seed):
        o = _img(w, h)
        o[..., :3] = c
        o[..., 3] = a
        return o
    return p


def stripes(cols, horizontal=True, width=1):
    cs = [rgb(c) for c in cols]
    def p(w, h, seed):
        o = _img(w, h)
        y, x = np.mgrid[0:h, 0:w]
        t = (y if horizontal else x) // width
        for i, c in enumerate(cs):
            o[t % len(cs) == i, :3] = c
        return o
    return p


def checker(a, b):
    ca, cb = rgb(a), rgb(b)
    def p(w, h, seed):
        o = _img(w, h)
        y, x = np.mgrid[0:h, 0:w]
        o[..., :3] = ca
        o[(x + y) % 2 == 1, :3] = cb
        return o
    return p


def art(rows, palette):
    """Hand pixel art: rows of characters, palette maps char -> colour (or None = see-through)."""
    def p(w, h, seed):
        o = np.zeros((h, w, 4), np.float32)
        H, W = len(rows), len(rows[0])
        for yy in range(h):
            for xx in range(w):
                ch = rows[min(H - 1, yy * H // h)][min(W - 1, xx * W // w)]
                c = palette.get(ch)
                if c is None:
                    continue
                o[yy, xx, :3] = rgb(c)
                o[yy, xx, 3] = 1
        return o
    return p


def glowpx(col, edge=None):
    c = rgb(col)
    e = rgb(edge) if edge else np.clip(c * 0.7, 0, 1)
    def p(w, h, seed):
        o = _img(w, h)
        o[..., :3] = c
        if h > 2 and w > 2:
            o[0, :, :3] = e; o[-1, :, :3] = e; o[:, 0, :3] = e; o[:, -1, :3] = e
        return o
    return p


def feathers(w, h, light, mid, dark, tip=None, rows=1, alpha_tip=True, glowtips=None):
    """A wing panel of pixel feathers pointing down (+v). Columns of feathers with dark edges and pointed ends."""
    L, M, Dk = rgb(light), rgb(mid), rgb(dark)
    T = rgb(tip) if tip else M
    def p(W, H, seed):
        rnd = np.random.RandomState(seed)
        o = np.zeros((H, W, 4), np.float32)
        fw = 2 if W < 14 else 3
        for c0 in range(0, W, fw):
            # each feather is a bit longer than the one before (wing edge slopes)
            length = H - (rnd.randint(0, 2))
            for y in range(length):
                for dx in range(fw):
                    x = c0 + dx
                    if x >= W:
                        continue
                    t = y / max(1, H - 1)
                    col = L if t < 0.3 else M if t < 0.75 else T
                    if dx == fw - 1:
                        col = Dk
                    # pointed tip
                    if alpha_tip and y >= length - 1 and dx != fw // 2:
                        continue
                    o[y, x, :3] = col
                    o[y, x, 3] = 1
        if glowtips is not None:
            pass
        return o
    return p


def model(name, attach='head', tints=None):
    return Model(name, attach, density=P, tints=tints)
