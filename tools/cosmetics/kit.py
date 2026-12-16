"""Deflink cosmetic model kit: smooth 3D shapes (revolved, swept, flat) with painted HD textures.

Model space is Minecraft model pixels: head space has the head box at x -4..4, y -8..0 (y grows DOWN),
z -4..4 (front is -z); body space has the body at x -4..4, y 0..12, z -2..2 (back is +z).
"""
import json, math, os, random
import numpy as np
from PIL import Image, ImageFilter

D = 4  # texels per model pixel

# ------------------------------------------------------------------ colours / noise

def rgb(h):
    h = h.lstrip('#')
    return np.array([int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)], dtype=np.float32)

def noise(w, h, scale, seed, octaves=3):
    rnd = np.random.RandomState(seed & 0x7fffffff)
    out = np.zeros((h, w), np.float32)
    amp, tot = 1.0, 0.0
    for o in range(octaves):
        gw, gh = max(2, int(w / scale) + 2), max(2, int(h / scale) + 2)
        g = rnd.rand(gh, gw).astype(np.float32)
        a = np.asarray(Image.fromarray(g, 'F').resize((w, h), Image.BICUBIC), np.float32)
        out += a * amp
        tot += amp
        amp *= 0.5
        scale = max(1, scale / 2)
    return np.clip(out / tot, 0, 1)

def grid(w, h):
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    return (x + 0.5) / w, (y + 0.5) / h

def img(w, h, col, a=1.0):
    o = np.zeros((h, w, 4), np.float32)
    o[..., :3] = col
    o[..., 3] = a
    return o

def shade(o, k):
    o[..., :3] *= k[..., None] if np.ndim(k) else k
    return o

def clamp(o):
    return np.clip(o, 0, 1)

# ------------------------------------------------------------------ paints: f(w, h, seed) -> HxWx4

def mat(col, n=0.07, grad=0.18, rim=True, scale=6, spec=0.0):
    """General solid material: soft noise, top-lit gradient, bevel rim."""
    c = rgb(col) if isinstance(col, str) else col
    def p(w, h, seed):
        o = img(w, h, c)
        u, v = grid(w, h)
        k = 1 + (noise(w, h, scale, seed) - 0.5) * 2 * n
        k *= 1 + grad * (0.5 - v)
        if spec:
            k += spec * np.exp(-((v - 0.3) ** 2) / 0.01)
        shade(o, k)
        if rim and h > 3:
            o[0, :, :3] = np.minimum(1, o[0, :, :3] * 1.25)
            o[-1, :, :3] *= 0.7
        return clamp(o)
    return p

def metal(col, n=0.05, band=0.45):
    c = rgb(col)
    def p(w, h, seed):
        o = img(w, h, c)
        u, v = grid(w, h)
        k = 0.78 + 0.5 * np.exp(-((v - band) ** 2) / 0.02) + 0.25 * np.exp(-((v - 0.15) ** 2) / 0.004)
        k *= 1 + (noise(w, h, 3, seed, 2) - 0.5) * n * 2
        k *= 1 + 0.06 * np.sin(u * 40 + v * 3)
        shade(o, k)
        o[0, :, :3] = np.minimum(1, o[0, :, :3] + 0.25)
        o[-1, :, :3] *= 0.55
        return clamp(o)
    return p

def fabric(col, n=0.08, weave=True, grad=0.15):
    c = rgb(col)
    def p(w, h, seed):
        o = img(w, h, c)
        u, v = grid(w, h)
        y, x = np.mgrid[0:h, 0:w]
        k = 1 + (noise(w, h, 8, seed) - 0.5) * 2 * n + grad * (0.5 - v)
        if weave:
            k *= 1 + 0.06 * (((x + y) % 4 < 2) * 2 - 1) * ((x % 2) * 2 - 1)
        shade(o, k)
        return clamp(o)
    return p

def fur(col, col2=None, n=0.25, length=6, dark_roots=0.35):
    c = rgb(col)
    c2 = rgb(col2) if col2 else c
    def p(w, h, seed):
        rnd = np.random.RandomState(seed)
        u, v = grid(w, h)
        o = img(w, h, c)
        mixv = np.clip(v * 1.2 - 0.1, 0, 1)[..., None]
        o[..., :3] = c * (1 - mixv) + c2 * mixv
        k = np.ones((h, w), np.float32)
        for _ in range(int(w * h / 3)):
            x, y = rnd.randint(w), rnd.randint(h)
            L = rnd.randint(2, length + 1)
            s = 1 + (rnd.rand() - 0.5) * n * 2
            for i in range(L):
                yy = (y + i) % h
                k[yy, x] = s * (1 - dark_roots * (1 - i / L) * 0.4)
        shade(o, k)
        return clamp(o)
    return p

def stripes(cols, horizontal=True, n=0.05, soft=0.0):
    cs = [rgb(c) for c in cols]
    def p(w, h, seed):
        u, v = grid(w, h)
        t = v if horizontal else u
        idx = np.minimum((t * len(cs)).astype(int), len(cs) - 1)
        o = np.zeros((h, w, 4), np.float32)
        o[..., 3] = 1
        for i, c in enumerate(cs):
            o[idx == i, :3] = c
        shade(o, 1 + (noise(w, h, 6, seed) - 0.5) * 2 * n)
        return clamp(o)
    return p

def gradient(top, bot, n=0.05, mid=None):
    a, b = rgb(top), rgb(bot)
    m = rgb(mid) if mid else None
    def p(w, h, seed):
        u, v = grid(w, h)
        if m is None:
            col = a * (1 - v[..., None]) + b * v[..., None]
        else:
            t = v[..., None]
            col = np.where(t < 0.5, a * (1 - t * 2) + m * t * 2, m * (2 - t * 2) + b * (t * 2 - 1))
        o = np.ones((h, w, 4), np.float32)
        o[..., :3] = col
        shade(o, 1 + (noise(w, h, 6, seed) - 0.5) * 2 * n)
        return clamp(o)
    return p

def glow(col, core='#ffffff', falloff=2.0):
    """Emissive strip: bright core across the middle."""
    c, k = rgb(col), rgb(core)
    def p(w, h, seed):
        u, v = grid(w, h)
        t = np.exp(-((v - 0.5) ** 2) / 0.05 * falloff)[..., None]
        o = np.ones((h, w, 4), np.float32)
        o[..., :3] = c * (1 - t * 0.7) + k * t * 0.7
        o[..., 3] = 0.55 + 0.45 * t[..., 0]
        return clamp(o)
    return p

def gem(col):
    c = rgb(col)
    def p(w, h, seed):
        u, v = grid(w, h)
        o = img(w, h, c)
        k = 0.7 + 0.6 * ((u + v) % 0.5 < 0.25) + 0.9 * np.exp(-(((u - 0.3) ** 2 + (v - 0.25) ** 2) / 0.01))
        shade(o, k)
        return clamp(o)
    return p

def feather(base, tip=None, shaft='#f6f2ea', edge_dark=0.35, alpha=True, spots=None, glow_tip=False):
    """One feather (pointing along +u, root at u=0): vane with barbs, a shaft, rounded tip."""
    cb = rgb(base)
    ct = rgb(tip) if tip else cb
    cs = rgb(shaft)
    def p(w, h, seed):
        rnd = np.random.RandomState(seed)
        u, v = grid(w, h)
        half = np.abs(v - 0.5) * 2  # 0 at shaft, 1 at edge
        # outline: narrow at root, full width, rounded tip
        width = np.clip(np.minimum(u * 6, 1) * np.sqrt(np.clip(1 - ((u - 0.55) / 0.47) ** 8, 0, 1)), 0, 1)
        inside = half < width * 0.98
        t = np.clip(u, 0, 1)[..., None]
        col = cb * (1 - t ** 1.6) + ct * t ** 1.6
        barbs = 0.88 + 0.12 * np.sin((u * 3 - half * 0.9) * 70 + rnd.rand() * 6)
        k = barbs * (1 - edge_dark * half ** 2) * (0.85 + 0.25 * (1 - u))
        o = np.zeros((h, w, 4), np.float32)
        o[..., :3] = col * k[..., None]
        if spots:
            sc = rgb(spots)
            m = (np.sin(u * 22) > 0.7) & (half > 0.3) & (half < 0.8)
            o[m, :3] = sc
        shaft_m = half < 0.07
        o[shaft_m, :3] = cs[None, :] * (0.85 + 0.15 * (1 - u[shaft_m]))[:, None]
        # little gaps in the vane
        gaps = (np.sin(u * 37 + rnd.rand() * 9) > 0.96) & (half > 0.5)
        o[..., 3] = (inside & ~gaps) if alpha else 1
        return clamp(o)
    return p

def membrane(col, vein='#2a0a0a', edge=None):
    c, vc = rgb(col), rgb(vein)
    ec = rgb(edge) if edge else c * 0.6
    def p(w, h, seed):
        u, v = grid(w, h)
        n0 = noise(w, h, 10, seed)
        o = img(w, h, c)
        shade(o, 0.85 + 0.3 * n0 + 0.15 * (1 - v))
        veins = np.abs(np.sin((u * 7 + n0 * 2.5) * math.pi)) < 0.07
        veins |= np.abs(np.sin((v * 5 + n0 * 1.5) * math.pi)) < 0.04
        o[veins, :3] = vc
        o[v > 0.94, :3] = ec
        return clamp(o)
    return p

def wingpaint(fn):
    """Custom painted wing: fn(u, v, seed) -> (rgb HxWx3, alpha HxW)."""
    def p(w, h, seed):
        u, v = grid(w, h)
        col, a = fn(u, v, seed, w, h)
        o = np.zeros((h, w, 4), np.float32)
        o[..., :3] = col
        o[..., 3] = a
        return clamp(o)
    return p

def solid(col, a=1.0):
    c = rgb(col)
    return lambda w, h, seed: img(w, h, c, a)

def wood(col, n=0.1):
    c = rgb(col)
    def p(w, h, seed):
        u, v = grid(w, h)
        n0 = noise(w, h, 5, seed)
        o = img(w, h, c)
        shade(o, 0.85 + 0.2 * np.sin((v * 30 + n0 * 6)) * 0.5 + 0.15 * n0)
        return clamp(o)
    return p

def pattern(fn):
    """fn(u, v, seed, w, h) -> rgb HxWx3 (opaque)."""
    def p(w, h, seed):
        u, v = grid(w, h)
        o = np.ones((h, w, 4), np.float32)
        o[..., :3] = fn(u, v, seed, w, h)
        return clamp(o)
    return p

# ------------------------------------------------------------------ atlas

class Atlas:
    def __init__(self):
        self.items = []  # (key, w, h, paint, seed)
        self.keys = {}

    def region(self, paint, w, h, key=None, seed=None):
        w, h = max(1, int(round(w))), max(1, int(round(h)))
        k = key if key is not None else (id(paint), w, h)
        if k in self.keys:
            return self.keys[k]
        ref = [None]
        self.items.append((k, w, h, paint, seed if seed is not None else len(self.items) * 7919 + 13, ref))
        self.keys[k] = ref
        return ref

    def pack(self):
        items = sorted(self.items, key=lambda t: -t[2])
        for size in (64, 128, 256, 512, 1024, 2048):
            x = y = row = 0
            placed = []
            ok = True
            for it in items:
                k, w, h = it[0], it[1] + 2, it[2] + 2
                if w > size:
                    ok = False
                    break
                if x + w > size:
                    x, y, row = 0, y + row, 0
                if y + h > size:
                    ok = False
                    break
                placed.append((it, x + 1, y + 1))
                x += w
                row = max(row, h)
            if ok:
                break
        canvas = np.zeros((size, size, 4), np.float32)
        for (k, w, h, paint, seed, ref), x, y in placed:
            a = paint(w, h, seed).astype(np.float32)
            canvas[y:y + h, x:x + w] = a
            # 1 texel bleed so edges don't sample neighbours
            canvas[y - 1, x:x + w] = a[0]
            canvas[y + h, x:x + w] = a[-1]
            canvas[y - 1:y + h + 1, x - 1] = canvas[y - 1:y + h + 1, x]
            canvas[y - 1:y + h + 1, x + w] = canvas[y - 1:y + h + 1, x + w - 1]
            ref[0] = (x, y, x + w, y + h)
        self.size = size
        return canvas

# ------------------------------------------------------------------ geometry

def v3(a): return np.array(a, np.float64)
def norm(a):
    l = np.linalg.norm(a)
    return a / l if l > 1e-9 else a

class Part:
    def __init__(self, model, name='', pivot=(0, 0, 0), rot=(0, 0, 0), anim=None):
        self.m, self.name, self.pivot, self.rot, self.anim = model, name, list(pivot), list(rot), anim
        self.boxes, self.quads, self.children = [], [], []

    def part(self, name='', pivot=(0, 0, 0), rot=(0, 0, 0), anim=None):
        p = Part(self.m, name, pivot, rot, anim)
        self.children.append(p)
        return p

    # a box: every face painted with the same paint (sized to the face)
    def box(self, f, t, paint, glow=False, key=None, faces=None, tint=0):
        f, t = list(map(float, f)), list(map(float, t))
        dx, dy, dz = t[0] - f[0], t[1] - f[1], t[2] - f[2]
        sizes = {'u': (dx, dz), 'd': (dx, dz), 'n': (dx, dy), 's': (dx, dy), 'w': (dz, dy), 'e': (dz, dy)}
        uv = {}
        for fc, (a, b) in sizes.items():
            pp = (faces or {}).get(fc, paint)
            uv[fc] = self.m.atlas.region(pp, max(1, round(a * self.m.density)), max(1, round(b * self.m.density)), key=None if key is None else (key, fc))
        self.boxes.append({'f': f, 't': t, 'uv': uv, 'glow': glow, 'tint': tint})

    def quad(self, pts, region, normals=None, uv=(0, 0, 1, 1), glow=False, tint=0):
        self.quads.append({'p': [list(map(float, p)) for p in pts], 'r': region, 'uvf': uv,
                           'n': None if normals is None else [list(map(float, n)) for n in normals], 'glow': glow, 'tint': tint})

    def tri(self, a, b, c, region, normals=None, uv=(0, 0, 1, 1), glow=False):
        self.quad([a, b, c, c], region, None if normals is None else [normals[0], normals[1], normals[2], normals[2]], uv, glow)

    # surface of revolution around a vertical axis (y down). profile: [(r, y), ...]
    def revolve(self, profile, paint, seg=20, center=(0, 0), a0=0, a1=360, glow=False, density=D, wrap=None,
                key=None, tilt=None, squash=(1, 1), smooth=True, sq=None, rfn=None):
        cx, cz = center
        # slant lengths for v
        L = [0.0]
        for i in range(1, len(profile)):
            L.append(L[-1] + math.hypot(profile[i][0] - profile[i - 1][0], profile[i][1] - profile[i - 1][1]))
        total = max(L[-1], 1e-6)
        rmax = max(r for r, _ in profile)
        circ = 2 * math.pi * rmax * (a1 - a0) / 360
        tw = min(256, max(4, circ * density)) if wrap is None else wrap
        reg = self.m.atlas.region(paint, tw, min(256, max(4, total * density)), key=key)
        # profile normals (in r-y plane), averaged at shared points
        bandn = []
        for i in range(len(profile) - 1):
            dr, dy = profile[i + 1][0] - profile[i][0], profile[i + 1][1] - profile[i][1]
            nr, ny = dy, -dr  # outward when walking down the outside
            l = math.hypot(nr, ny) or 1
            bandn.append((nr / l, ny / l))
        ptn = []
        for i in range(len(profile)):
            if not smooth:
                ptn.append(None)
                continue
            ns = [bandn[j] for j in (i - 1, i) if 0 <= j < len(bandn)]
            nr, ny = sum(n[0] for n in ns), sum(n[1] for n in ns)
            l = math.hypot(nr, ny) or 1
            ptn.append((nr / l, ny / l))
        sx, sz = squash
        def F(a, y):
            k = 1.0
            if sq:
                k /= (abs(math.cos(a)) ** sq + abs(math.sin(a)) ** sq) ** (1 / sq)
            if rfn:
                k *= rfn(a, y)
            return k
        def P(r, y, a):
            r = r * F(a, y)
            x, z = r * math.cos(a) * sx, r * math.sin(a) * sz
            if tilt:
                x, y, z = tilt(x, y, z)
            return (cx + x, y, cz + z)
        def N(nr, ny, a, y):
            n = (nr * math.cos(a) / sx, ny, nr * math.sin(a) / sz)
            if tilt:
                n = tuple(np.array(tilt(*n, normal=True)))
            return tuple(norm(v3(n)))
        for j in range(seg):
            aa = math.radians(a0 + (a1 - a0) * j / seg)
            ab = math.radians(a0 + (a1 - a0) * (j + 1) / seg)
            for i in range(len(profile) - 1):
                (r0, y0), (r1, y1) = profile[i], profile[i + 1]
                if r0 < 1e-6 and r1 < 1e-6:
                    continue
                n0 = ptn[i] if smooth else bandn[i]
                n1 = ptn[i + 1] if smooth else bandn[i]
                pts = [P(r0, y0, aa), P(r0, y0, ab), P(r1, y1, ab), P(r1, y1, aa)]
                nn = [N(*n0, aa, y0), N(*n0, ab, y0), N(*n1, ab, y1), N(*n1, aa, y1)]
                uvf = (j / seg, L[i] / total, (j + 1) / seg, L[i + 1] / total)
                self.quad(pts, reg, nn, uvf, glow)
        return reg

    # a tube along a path of points with radii; ring of `seg` sides
    def sweep(self, path, radii, paint, seg=10, glow=False, density=D, cap0=False, cap1=False, key=None, flat=1.0, up=(0, -1, 0)):
        path = [v3(p) for p in path]
        if np.isscalar(radii):
            radii = [radii] * len(path)
        L = [0.0]
        for i in range(1, len(path)):
            L.append(L[-1] + np.linalg.norm(path[i] - path[i - 1]))
        total = max(L[-1], 1e-6)
        reg = self.m.atlas.region(paint, min(256, max(4, 2 * math.pi * max(radii) * density)), min(256, max(4, total * density)), key=key)
        # frames by parallel transport
        T = []
        for i in range(len(path)):
            a = path[max(0, i - 1)]
            b = path[min(len(path) - 1, i + 1)]
            T.append(norm(b - a))
        n = norm(np.cross(T[0], v3(up)))
        if np.linalg.norm(n) < 1e-6:
            n = norm(np.cross(T[0], v3((1, 0, 0))))
        frames = []
        for i in range(len(path)):
            if i > 0:
                n = n - T[i] * np.dot(n, T[i])
                n = norm(n)
            b = np.cross(T[i], n)
            frames.append((n, b))
        rings, rnorm = [], []
        for i, p in enumerate(path):
            n, b = frames[i]
            ring, rn = [], []
            for j in range(seg + 1):
                a = 2 * math.pi * j / seg
                d = n * math.cos(a) * flat + b * math.sin(a)
                ring.append(p + d * radii[i])
                rn.append(norm(n * math.cos(a) / flat + b * math.sin(a)))
            rings.append(ring)
            rnorm.append(rn)
        for i in range(len(path) - 1):
            for j in range(seg):
                pts = [rings[i][j], rings[i][j + 1], rings[i + 1][j + 1], rings[i + 1][j]]
                nn = [rnorm[i][j], rnorm[i][j + 1], rnorm[i + 1][j + 1], rnorm[i + 1][j]]
                self.quad(pts, reg, nn, (j / seg, L[i] / total, (j + 1) / seg, L[i + 1] / total), glow)
        for cap, i, sgn in ((cap0, 0, -1), (cap1, len(path) - 1, 1)):
            if cap and radii[i] > 0:
                c = path[i]
                for j in range(seg):
                    self.tri(c, rings[i][j], rings[i][j + 1], reg, [T[i] * sgn] * 3, (j / seg, 0.0, (j + 1) / seg, 0.05), glow)
        return reg

    # a flat painted card (wing piece, feather...): origin + two edge vectors
    def card(self, o, eu, ev, paint, glow=False, density=None, key=None, bend=0.0, normal=None, tint=0):
        density = density or self.m.density
        o, eu, ev = v3(o), v3(eu), v3(ev)
        reg = self.m.atlas.region(paint, min(256, np.linalg.norm(eu) * density), min(256, np.linalg.norm(ev) * density), key=key)
        n = norm(np.cross(eu, ev)) if normal is None else v3(normal)
        if bend:
            # curve the card along u a little (3 strips)
            k = 3
            for i in range(k):
                t0, t1 = i / k, (i + 1) / k
                off0, off1 = n * bend * math.sin(t0 * math.pi), n * bend * math.sin(t1 * math.pi)
                pts = [o + eu * t0 + off0, o + eu * t1 + off1, o + eu * t1 + ev + off1, o + eu * t0 + ev + off0]
                self.quad(pts, reg, [n] * 4, (t0, 0, t1, 1), glow, tint)
        else:
            self.quad([o, o + eu, o + eu + ev, o + ev], reg, [n] * 4, (0, 0, 1, 1), glow, tint)
        return reg

    def sphere(self, c, r, paint, seg=12, rings=8, glow=False, key=None, squash=(1, 1, 1)):
        prof = [(r * math.sin(math.pi * i / rings) * squash[0], -r * math.cos(math.pi * i / rings) * squash[1]) for i in range(rings + 1)]
        part = self
        reg = None
        prof2 = [(pr, py + c[1]) for pr, py in prof]
        reg = part.revolve(prof2, paint, seg=seg, center=(c[0], c[2]), glow=glow, key=key, squash=(1, squash[2] / squash[0] if squash[0] else 1))
        return reg

    def disk(self, y, r0, r1, paint, seg=20, center=(0, 0), up=True, glow=False, key=None):
        return self.revolve([(r0, y), (r1, y)] if up else [(r1, y), (r0, y)], paint, seg=seg, center=center, glow=glow, key=key, smooth=False)

    def to_json(self, atlas):
        out = {'name': self.name, 'pivot': self.pivot, 'rot': self.rot, 'boxes': [], 'quads': [], 'children': []}
        if self.anim:
            out['anim'] = self.anim
        for b in self.boxes:
            uv = {}
            for fc, ref in b['uv'].items():
                x0, y0, x1, y1 = ref[0]
                uv[fc] = [x0, y0, x1, y1]
            o = {'f': b['f'], 't': b['t'], 'uv': uv}
            if b['glow']:
                o['glow'] = True
            if b.get('tint'):
                o['tint'] = b['tint']
            out['boxes'].append(o)
        for q in self.quads:
            x0, y0, x1, y1 = q['r'][0]
            a, b, c, d = q['uvf']
            # inset by a fraction of a texel so neighbours never bleed in
            uu0, vv0 = x0 + (x1 - x0) * a, y0 + (y1 - y0) * b
            uu1, vv1 = x0 + (x1 - x0) * c, y0 + (y1 - y0) * d
            o = {'p': [[round(v, 4) for v in p] for p in q['p']], 'uv': [round(uu0, 3), round(vv0, 3), round(uu1, 3), round(vv1, 3)]}
            if q['n'] is not None:
                o['n'] = [[round(v, 3) for v in n] for n in q['n']]
            if q['glow']:
                o['glow'] = True
            if q.get('tint'):
                o['tint'] = q['tint']
            out['quads'].append(o)
        out['children'] = [c.to_json(atlas) for c in self.children]
        return out


class Model:
    def __init__(self, name, attach='head', translucent_glow=True, density=4, tints=None):
        self.name, self.attach, self.tg, self.density = name, attach, translucent_glow, density
        self.tints = tints
        self.atlas = Atlas()
        self.parts = []

    def part(self, name='', pivot=(0, 0, 0), rot=(0, 0, 0), anim=None):
        p = Part(self, name, pivot, rot, anim)
        self.parts.append(p)
        return p

    def save(self, models_dir, tex_dir):
        canvas = self.atlas.pack()
        a = (np.clip(canvas, 0, 1) * 255).astype(np.uint8)
        Image.fromarray(a, 'RGBA').save(os.path.join(tex_dir, self.name + '.png'))
        j = {'texture': 'deflink:textures/cosmetics/m/' + self.name + '.png', 'tw': self.atlas.size, 'th': self.atlas.size,
             'attach': self.attach, 'translucentGlow': self.tg, 'parts': [p.to_json(self.atlas) for p in self.parts]}
        if self.tints:
            j['tints'] = [int(c.lstrip('#'), 16) for c in self.tints]
        with open(os.path.join(models_dir, self.name + '.json'), 'w') as f:
            json.dump(j, f, separators=(',', ':'))
        nq = sum(1 for _ in self._walk())
        return self.atlas.size, nq

    def _walk(self):
        st = list(self.parts)
        while st:
            p = st.pop()
            for q in p.quads:
                yield q
            for b in p.boxes:
                yield b
            st.extend(p.children)
