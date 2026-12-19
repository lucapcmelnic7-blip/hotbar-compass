"""Load Minecraft builds from .schem (Sponge v2/v3), .litematic and world region files into one shape:
a numpy array of palette indices [y, z, x] plus a palette of block-state strings. Also renders previews.
"""
import math, os, zlib, struct, io, gzip
import numpy as np
import nbtlib


def _state_str(c):
    name = str(c['Name'])
    props = c.get('Properties')
    if props:
        name += '[' + ','.join(f'{k}={v}' for k, v in sorted(props.items())) + ']'
    return name


class Build:
    def __init__(self, blocks, palette, name=''):
        self.blocks = blocks          # int array [y, z, x]
        self.palette = palette        # list of 'minecraft:x[props]'
        self.name = name

    @property
    def size(self):
        h, l, w = self.blocks.shape
        return w, h, l

    def air_ids(self):
        return {i for i, s in enumerate(self.palette) if s.split('[')[0] in ('minecraft:air', 'minecraft:cave_air', 'minecraft:void_air', 'minecraft:structure_void')}

    def trim(self):
        air = self.air_ids()
        solid = ~np.isin(self.blocks, list(air))
        if not solid.any():
            return self
        ys, zs, xs = np.where(solid)
        self.blocks = self.blocks[ys.min():ys.max() + 1, zs.min():zs.max() + 1, xs.min():xs.max() + 1]
        return self

    def counts(self):
        ids, n = np.unique(self.blocks, return_counts=True)
        return sorted(((self.palette[i], int(c)) for i, c in zip(ids, n)), key=lambda t: -t[1])


# ---------------------------------------------------------------- .schem
def _varints(b):
    out, i, n = [], 0, len(b)
    while i < n:
        v = s = 0
        while True:
            x = b[i] & 0xff; i += 1
            v |= (x & 0x7f) << s; s += 7
            if not x & 0x80:
                break
        out.append(v)
    return out


def load_schem(path):
    n = nbtlib.load(path)
    r = n.get('Schematic', n)
    W, H, L = int(r['Width']), int(r['Height']), int(r['Length'])
    if 'Blocks' in r:
        pal, data = r['Blocks']['Palette'], r['Blocks']['Data']
    else:
        pal, data = r['Palette'], r['BlockData']
    palette = [None] * (max(int(v) for v in pal.values()) + 1)
    for k, v in pal.items():
        palette[int(v)] = str(k)
    palette = [p or 'minecraft:air' for p in palette]
    vals = np.array(_varints(bytes(np.array(data, dtype=np.int8).astype(np.uint8))), dtype=np.int32)
    blocks = vals[:W * H * L].reshape(H, L, W)
    return Build(blocks, palette, os.path.basename(path))


# ---------------------------------------------------------------- .litematic
def load_litematic(path):
    n = nbtlib.load(path)
    regions = n['Regions']
    builds = []
    for rname, reg in regions.items():
        sx, sy, sz = (int(reg['Size'][k]) for k in ('x', 'y', 'z'))
        W, H, L = abs(sx), abs(sy), abs(sz)
        palette = [_state_str(c) for c in reg['BlockStatePalette']]
        bits = max(2, math.ceil(math.log2(len(palette))))
        longs = np.array(reg['BlockStates'], dtype=np.int64).astype(np.uint64)
        total = W * H * L
        idx = np.arange(total, dtype=np.uint64) * np.uint64(bits)
        word = (idx >> np.uint64(6)).astype(np.int64)
        off = (idx & np.uint64(63))
        mask = np.uint64((1 << bits) - 1)
        lo = longs[word] >> off
        nxt = np.where(word + 1 < len(longs), longs[np.minimum(word + 1, len(longs) - 1)], np.uint64(0))
        spill = off + np.uint64(bits) > np.uint64(64)
        hi = np.where(spill, nxt << (np.uint64(64) - off), np.uint64(0))
        vals = ((lo | hi) & mask).astype(np.int32)
        blocks = vals.reshape(H, L, W)
        # negative sizes mean the region extends the other way; the block order is still min-corner based
        builds.append(Build(blocks, palette, f'{os.path.basename(path)}:{rname}'))
    return builds


# ---------------------------------------------------------------- region files
def _chunks(mca):
    data = open(mca, 'rb').read()
    if len(data) < 8192:
        return
    for i in range(1024):
        loc = struct.unpack('>I', data[i * 4:i * 4 + 4])[0]
        off, cnt = loc >> 8, loc & 0xff
        if off == 0:
            continue
        p = off * 4096
        if p + 5 > len(data):
            continue
        length, comp = struct.unpack('>IB', data[p:p + 5])
        raw = data[p + 5:p + 4 + length]
        try:
            body = zlib.decompress(raw) if comp == 2 else gzip.decompress(raw) if comp == 1 else raw
            yield nbtlib.File.parse(io.BytesIO(body))
        except Exception:
            continue


def load_world_box(region_dir, box=None):
    """Read every chunk in the region files; returns (palette, dict (cx,cz,sy) -> 16^3 array). box filters chunks."""
    sections = {}
    palette, index = [], {}
    for f in sorted(os.listdir(region_dir)):
        if not f.endswith('.mca'):
            continue
        for ch in _chunks(os.path.join(region_dir, f)):
            root = ch.get('Level', ch)
            cx, cz = int(root['xPos']), int(root['zPos'])
            if box and not (box[0] <= cx <= box[1] and box[2] <= cz <= box[3]):
                continue
            for s in root.get('sections', root.get('Sections', [])):
                bs = s.get('block_states')
                if bs is None:
                    continue
                pal = [_state_str(c) for c in bs['palette']]
                if len(pal) == 1 and pal[0] in ('minecraft:air',):
                    continue
                ids = []
                for p_ in pal:
                    if p_ not in index:
                        index[p_] = len(palette); palette.append(p_)
                    ids.append(index[p_])
                ids = np.array(ids, dtype=np.int32)
                if 'data' not in bs:
                    arr = np.full(4096, ids[0], dtype=np.int32)
                else:
                    bits = max(4, math.ceil(math.log2(len(pal))))
                    per = 64 // bits
                    longs = np.array(bs['data'], dtype=np.int64).astype(np.uint64)
                    k = np.arange(4096)
                    w = longs[k // per] >> (np.uint64(bits) * (k % per).astype(np.uint64))
                    arr = ids[(w & np.uint64((1 << bits) - 1)).astype(np.int64)]
                sections[(cx, cz, int(s['Y']))] = arr.reshape(16, 16, 16)
    return palette, sections


def world_to_build(palette, sections, name, ignore=('minecraft:air', 'minecraft:grass_block', 'minecraft:dirt', 'minecraft:bedrock', 'minecraft:stone', 'minecraft:water', 'minecraft:deepslate')):
    """Turn the loaded world into one build: the bounding box of every block that isn't ground or air."""
    if not sections:
        return None
    keys = list(sections)
    xs = [k[0] for k in keys]; zs = [k[1] for k in keys]; ys = [k[2] for k in keys]
    x0, z0, y0 = min(xs) * 16, min(zs) * 16, min(ys) * 16
    W, L, H = (max(xs) + 1) * 16 - x0, (max(zs) + 1) * 16 - z0, (max(ys) + 1) * 16 - y0
    air = palette.index('minecraft:air') if 'minecraft:air' in palette else len(palette)
    if air == len(palette):
        palette = palette + ['minecraft:air']
    blocks = np.full((H, L, W), air, dtype=np.int32)
    for (cx, cz, sy), a in sections.items():
        blocks[sy * 16 - y0:sy * 16 - y0 + 16, cz * 16 - z0:cz * 16 - z0 + 16, cx * 16 - x0:cx * 16 - x0 + 16] = a
    return Build(blocks, palette, name)


# ---------------------------------------------------------------- preview
TEX = '/home/claude/misode/mcmeta/assets/minecraft/textures/block'
_color = {}


def _tex_color(name):
    base = name.split('[')[0].replace('minecraft:', '')
    if base in _color:
        return _color[base]
    from PIL import Image
    cands = [base, base + '_top', base + '_side', base + '_front']
    stem = base
    for suf in ('_stairs', '_slab', '_wall', '_fence_gate', '_fence', '_button', '_pressure_plate', '_trapdoor', '_door', '_pane', '_carpet', '_wall_sign', '_sign', '_hanging_sign', '_wall_banner', '_banner'):
        if stem.endswith(suf):
            stem = stem[: -len(suf)]
    for s in (stem, stem + 's', stem + '_planks', stem.replace('brick', 'bricks'), stem.replace('_block', ''), stem + '_block', stem.replace('waxed_', ''), stem.replace('smooth_', '') + '_top'):
        cands += [s, s + '_top', s + '_side']
    if base.endswith('_wood') or base.endswith('_hyphae'):
        cands.insert(0, base.replace('_wood', '_log').replace('_hyphae', '_stem'))
    if base.endswith('carpet'):
        cands.insert(0, base.replace('_carpet', '_wool'))
    if base == 'snow':
        cands.insert(0, 'snow')
    col = None
    for c in cands:
        p = os.path.join(TEX, c + '.png')
        if os.path.exists(p):
            im = np.asarray(Image.open(p).convert('RGBA'), dtype=float)[:16, :16]
            a = im[..., 3:] / 255
            if a.sum() < 1:
                continue
            col = (im[..., :3] * a).sum((0, 1)) / a.sum()
            if base in ('grass_block',):
                col = np.array([110, 150, 70.])
            if 'leaves' in base:
                col = col * np.array([0.6, 1.0, 0.5])
            break
    if col is None:
        col = np.array([200, 0, 200.])
    _color[base] = col
    return col


def render(build, path, scale=4, title=None):
    """Front, side and top views plus an isometric view, coloured from vanilla textures."""
    from PIL import Image, ImageDraw
    b = build.blocks
    H, L, W = b.shape
    air = build.air_ids()
    pal = np.array([_tex_color(s) for s in build.palette])
    solid = ~np.isin(b, list(air))
    # light: slightly darker deeper in, brighter at top
    def ortho(axis, flip):
        s = solid if not flip else np.flip(solid, axis)
        bb = b if not flip else np.flip(b, axis)
        first = np.argmax(s, axis=axis)
        has = s.any(axis=axis)
        depth = s.shape[axis]
        if axis == 1:   # look along z: image [y, x]
            ids = np.take_along_axis(bb, first[:, None, :], 1)[:, 0, :]
        elif axis == 2:  # look along x: image [y, z]
            ids = np.take_along_axis(bb, first[:, :, None], 2)[:, :, 0]
        else:            # from top: image [z, x]
            ids = np.take_along_axis(bb, first[None, :, :], 0)[0]
        img = pal[ids] * (1 - 0.5 * (first / max(1, depth)))[..., None]
        img[~has] = [24, 24, 28]
        return img
    front = ortho(1, False)[::-1]
    side = ortho(2, False)[::-1]
    top = ortho(0, True)
    # isometric
    iso_w, iso_h = (W + L) * 2 + 4, (W + L) + H * 2 + 4
    iso = np.full((iso_h, iso_w, 3), 24.0)
    zbuf = np.full((iso_h, iso_w), -1e9)
    ys, zs, xs = np.where(solid)
    cols = pal[b[ys, zs, xs]]
    px = (xs - zs) * 2 + L * 2 + 2
    py = (xs + zs) - ys * 2 + H * 2 + 2
    d = xs + zs + ys * 2
    for dx in range(2):
        for dy in range(3):
            shade = 1.0 if dy == 0 else (0.82 if dx == 0 else 0.68)
            qx, qy = px + dx, py + dy
            ok = (qx >= 0) & (qx < iso_w) & (qy >= 0) & (qy < iso_h)
            for X, Y, D, C in zip(qx[ok], qy[ok], d[ok], cols[ok]):
                if D > zbuf[Y, X]:
                    zbuf[Y, X] = D; iso[Y, X] = C * shade
    panels = [front, side, top, iso]
    ims = [Image.fromarray(np.clip(p, 0, 255).astype(np.uint8)).resize((p.shape[1] * scale, p.shape[0] * scale), Image.NEAREST) for p in panels]
    Wt = sum(i.width for i in ims) + 10 * (len(ims) + 1)
    Ht = max(i.height for i in ims) + 34
    sheet = Image.new('RGB', (Wt, Ht), (40, 40, 44))
    x = 10
    for im in ims:
        sheet.paste(im, (x, 28)); x += im.width + 10
    ImageDraw.Draw(sheet).text((10, 8), title or f'{build.name}  {W}x{H}x{L}', fill=(255, 255, 255))
    sheet.save(path)
    return path
