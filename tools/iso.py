"""A shaded isometric render of a Build, with block colours from the vanilla textures: good enough to judge shape and mood."""
import sys, os
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.dirname(__file__))
import schem as S

SKIP = ('air', 'cave_air', 'void_air', 'structure_void', 'light', 'barrier')


def colour(state):
    n = state.split('[')[0].replace('minecraft:', '')
    try:
        c = S._tex_color(n)
    except Exception:
        c = None
    if c is None:
        c = (150, 150, 150)
    return np.array(c[:3], float)


def render(b, path, s=6, view=0, bg=(28, 30, 36)):
    blk = b.blocks  # [y, z, x]
    for _ in range(view % 4):
        blk = np.rot90(blk, 1, axes=(1, 2))
    H, L, W = blk.shape
    names = [p.split('[')[0].replace('minecraft:', '') for p in b.palette]
    solid_ids = np.array([n not in SKIP for n in names])
    small = np.array([any(k in n for k in ('lantern', 'chain', 'torch', 'rod', 'fence', 'pane', 'bars', 'candle', 'flower', 'grass', 'fire', 'carpet', 'snow', 'bell', 'campfire')) for n in names])
    sol = solid_ids[blk]
    cols = [colour(p) for p in b.palette]
    img_w = int((W + L) * s * 0.87) + 4 * s
    img_h = int((W + L) * s * 0.5 + H * s) + 4 * s
    im = Image.new('RGB', (img_w, img_h), bg)
    d = ImageDraw.Draw(im)
    ox = L * s * 0.87 + 2 * s
    oy = 2 * s + H * s

    def P(x, y, z):
        return (ox + (x - z) * s * 0.87, oy + (x + z) * s * 0.5 - y * s)

    # visible faces: top (y+1 empty), left (z+1 empty -> front-left), right (x+1 empty -> front-right)
    pad = np.pad(sol, 1)
    up = ~pad[2:, 1:-1, 1:-1]
    fz = ~pad[1:-1, 2:, 1:-1]
    fx = ~pad[1:-1, 1:-1, 2:]
    ys, zs, xs = np.where(sol & (up | fz | fx))
    order = np.argsort(xs + zs + ys * 0.001, kind='stable')
    # ambient occlusion-ish: darker low down and when covered above
    for i in order:
        x, y, z = xs[i], ys[i], zs[i]
        st = blk[y, z, x]
        c = cols[st]
        h = 0.78 + 0.22 * (y / max(1, H - 1))
        if small[st]:
            c = c * 1.1
        if up[y, z, x]:
            d.polygon([P(x, y + 1, z), P(x + 1, y + 1, z), P(x + 1, y + 1, z + 1), P(x, y + 1, z + 1)], fill=tuple(np.clip(c * 1.05 * h, 0, 255).astype(int)))
        if fz[y, z, x]:
            d.polygon([P(x, y + 1, z + 1), P(x + 1, y + 1, z + 1), P(x + 1, y, z + 1), P(x, y, z + 1)], fill=tuple(np.clip(c * 0.80 * h, 0, 255).astype(int)))
        if fx[y, z, x]:
            d.polygon([P(x + 1, y + 1, z), P(x + 1, y + 1, z + 1), P(x + 1, y, z + 1), P(x + 1, y, z)], fill=tuple(np.clip(c * 0.62 * h, 0, 255).astype(int)))
    im.save(path)
    return im


def sheet(builds, path, s=5, views=(0, 2), maxw=1800):
    ims = []
    for name, b in builds:
        row = [render(b, '/tmp/_iso.png', s=s, view=v) for v in views]
        w = sum(i.width for i in row); h = max(i.height for i in row)
        r = Image.new('RGB', (w, h + 18), (20, 20, 24))
        x = 0
        for i in row:
            r.paste(i, (x, 18)); x += i.width
        ImageDraw.Draw(r).text((6, 3), name, fill=(255, 230, 120))
        ims.append(r)
    W = max(i.width for i in ims); H = sum(i.height for i in ims)
    out = Image.new('RGB', (W, H), (20, 20, 24))
    y = 0
    for i in ims:
        out.paste(i, (0, y)); y += i.height
    if out.width > maxw:
        out = out.resize((maxw, int(out.height * maxw / out.width)))
    out.save(path)
