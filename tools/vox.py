"""A small voxel kit for drawing Purgatory's own builds in Python, then saving them as structure files.

Coordinates are (x, y, z) with y up. Shapes are numpy masks over the whole grid, so a build is a
handful of boolean expressions: carve with ~, join with |, and paint materials with noise mixes.
"""
import math
import numpy as np
import schem as S


class Vox:
    def __init__(self, w, h, l, name=''):
        self.W, self.H, self.L = w, h, l
        self.name = name
        self.pal = ['minecraft:air']
        self.ids = {'minecraft:air': 0}
        self.a = np.zeros((w, h, l), dtype=np.int32)
        self.x, self.y, self.z = np.meshgrid(np.arange(w) + 0.5, np.arange(h) + 0.5, np.arange(l) + 0.5, indexing='ij')
        self.rng = np.random.default_rng(abs(hash(name)) % (2 ** 32))

    # -------------------------------------------------- palette
    def sid(self, s):
        if not s.startswith('minecraft:'):
            s = 'minecraft:' + s
        if s not in self.ids:
            self.ids[s] = len(self.pal)
            self.pal.append(s)
        return self.ids[s]

    def put(self, mask, state):
        self.a[mask] = self.sid(state)

    def mix(self, mask, choices, scale=None, seed=0):
        """Paint mask with weighted materials: [(state, weight)...]. With scale, use blotchy value noise instead of salt and pepper."""
        w = np.array([c[1] for c in choices], dtype=float)
        w = np.cumsum(w / w.sum())
        if scale:
            r = noise3(self.x, self.y, self.z, scale, seed + abs(hash(self.name)) % 9999)
            r = np.clip((r - r[mask].min()) / max(1e-6, (r[mask].max() - r[mask].min())), 0, 0.9999) if mask.any() else r
            r = 0.6 * r + 0.4 * self.rng.random(self.a.shape)
        else:
            r = self.rng.random(self.a.shape)
        idx = np.searchsorted(w, r)
        for i, (st, _) in enumerate(choices):
            m = mask & (idx == i)
            if m.any():
                self.put(m, st)

    def set(self, x, y, z, state):
        if 0 <= x < self.W and 0 <= y < self.H and 0 <= z < self.L:
            self.a[x, y, z] = self.sid(state)

    def get(self, x, y, z):
        return self.pal[self.a[x, y, z]]

    def solid(self):
        return self.a != 0

    def clear(self, mask):
        self.a[mask] = 0

    # -------------------------------------------------- shapes (all return masks)
    def box(self, x0, y0, z0, x1, y1, z1):
        return (self.x >= x0) & (self.x < x1) & (self.y >= y0) & (self.y < y1) & (self.z >= z0) & (self.z < z1)

    def cyl(self, cx, cz, r, y0, y1, axis='y'):
        if axis == 'y':
            return ((self.x - cx) ** 2 + (self.z - cz) ** 2 <= r * r) & (self.y >= y0) & (self.y < y1)
        if axis == 'x':  # cx, cz mean (y, z)
            return ((self.y - cx) ** 2 + (self.z - cz) ** 2 <= r * r) & (self.x >= y0) & (self.x < y1)
        return ((self.x - cx) ** 2 + (self.y - cz) ** 2 <= r * r) & (self.z >= y0) & (self.z < y1)

    def cone(self, cx, cz, r0, r1, y0, y1):
        t = np.clip((self.y - y0) / max(1e-6, y1 - y0), 0, 1)
        r = r0 + (r1 - r0) * t
        return ((self.x - cx) ** 2 + (self.z - cz) ** 2 <= r * r) & (self.y >= y0) & (self.y < y1)

    def ell(self, cx, cy, cz, rx, ry, rz):
        return ((self.x - cx) / rx) ** 2 + ((self.y - cy) / ry) ** 2 + ((self.z - cz) / rz) ** 2 <= 1

    def capsule(self, p0, p1, r):
        """A rod from p0 to p1 (a limb, a staff, a chain of stone)."""
        p0, p1 = np.array(p0, float), np.array(p1, float)
        d = p1 - p0
        L2 = max(1e-6, d @ d)
        t = np.clip(((self.x - p0[0]) * d[0] + (self.y - p0[1]) * d[1] + (self.z - p0[2]) * d[2]) / L2, 0, 1)
        qx, qy, qz = p0[0] + t * d[0], p0[1] + t * d[1], p0[2] + t * d[2]
        rr = r if np.isscalar(r) else r[0] + (r[1] - r[0]) * t
        return (self.x - qx) ** 2 + (self.y - qy) ** 2 + (self.z - qz) ** 2 <= rr * rr

    def gothic(self, axis, c, w, y0, h, d0, d1):
        """A pointed arch opening: centred at c across `axis`, width w, springing at y0 + h - w, from d0 to d1 along the other axis."""
        u = (self.x if axis == 'z' else self.z) - c      # across the opening
        v = self.z if axis == 'z' else self.x            # through the wall
        spring = y0 + h - w * 0.9
        R = w  # two arcs of radius w, centred at +-w/2: the pointed (equilateral) arch
        inside_rect = (np.abs(u) <= w / 2) & (self.y >= y0) & (self.y < spring)
        inside_arch = (self.y >= spring) & ((u + w / 2) ** 2 + (self.y - spring) ** 2 <= R * R) & ((u - w / 2) ** 2 + (self.y - spring) ** 2 <= R * R)
        return (inside_rect | inside_arch) & (v >= d0) & (v < d1)

    def to_build(self):
        # Build wants blocks[y, z, x]
        return S.Build(np.transpose(self.a, (1, 2, 0)).copy(), list(self.pal), self.name)


def noise3(x, y, z, scale, seed):
    """Cheap smooth value noise from a few sines (good enough for weathering patterns)."""
    rs = np.random.default_rng(seed)
    out = np.zeros_like(x)
    for k in range(4):
        f = (2 ** k) / scale
        a, b, c = rs.normal(size=3)
        n = np.array([a, b, c]) / math.sqrt(a * a + b * b + c * c)
        ph = rs.random() * 6.28
        out += np.sin((x * n[0] + y * n[1] + z * n[2]) * f * 6.28 + ph) / (1.6 ** k)
        ph2 = rs.random() * 6.28
        out += np.sin((x * n[1] - z * n[0] + y * n[2] * 0.5) * f * 5.1 + ph2) / (1.6 ** k) * 0.7
    return out
