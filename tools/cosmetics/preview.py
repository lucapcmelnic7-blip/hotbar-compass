"""Tiny software renderer to look at cosmetic models (with a grey player) without starting the game."""
import json, math, os, sys
import numpy as np
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', '..', 'mod', 'src', 'main', 'resources', 'assets', 'deflink')

def rot_zyx(rx, ry, rz):
    rx, ry, rz = map(math.radians, (rx, ry, rz))
    cx, sx, cy, sy, cz, sz = math.cos(rx), math.sin(rx), math.cos(ry), math.sin(ry), math.cos(rz), math.sin(rz)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rz @ Ry @ Rx

def mat4(R, t):
    M = np.eye(4)
    M[:3, :3] = R
    M[:3, 3] = t
    return M

def box_faces(f, t, uv):
    x1, y1, z1 = f
    x2, y2, z2 = t
    return [
        ([[x1, y1, z1], [x2, y1, z1], [x2, y1, z2], [x1, y1, z2]], uv['u']),
        ([[x1, y2, z2], [x2, y2, z2], [x2, y2, z1], [x1, y2, z1]], uv['d']),
        ([[x2, y1, z1], [x1, y1, z1], [x1, y2, z1], [x2, y2, z1]], uv['n']),
        ([[x1, y1, z2], [x2, y1, z2], [x2, y2, z2], [x1, y2, z2]], uv['s']),
        ([[x1, y1, z1], [x1, y1, z2], [x1, y2, z2], [x1, y2, z1]], uv['w']),
        ([[x2, y1, z2], [x2, y1, z1], [x2, y2, z1], [x2, y2, z2]], uv['e']),
    ]

def collect(model, anim=None, tex=None):
    tris = []  # (pts3x3, uv3x2, glow, texture)
    tw, th = model['tw'], model['th']
    def walk(p, M):
        rx, ry, rz = p['rot']
        if anim and p.get('anim'):
            d = anim(p['name'], p['anim'])
            if d:
                rx, ry, rz = rx + d[0], ry + d[1], rz + d[2]
        M2 = M @ mat4(np.eye(3), np.array(p['pivot'], float)) @ mat4(rot_zyx(rx, ry, rz), np.zeros(3))
        def tr(pt):
            return (M2 @ np.array([pt[0], pt[1], pt[2], 1.0]))[:3]
        for b in p['boxes']:
            for pts, uv in box_faces(b['f'], b['t'], b['uv']):
                P = [tr(q) for q in pts]
                u0, v0, u1, v1 = uv[0] / tw, uv[1] / th, uv[2] / tw, uv[3] / th
                U = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
                tris.append((P[0], P[1], P[2], U[0], U[1], U[2], b.get('glow', False), b.get('tint', 0)))
                tris.append((P[0], P[2], P[3], U[0], U[2], U[3], b.get('glow', False), b.get('tint', 0)))
        for q in p['quads']:
            P = [tr(x) for x in q['p']]
            u0, v0, u1, v1 = q['uv'][0] / tw, q['uv'][1] / th, q['uv'][2] / tw, q['uv'][3] / th
            U = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
            tris.append((P[0], P[1], P[2], U[0], U[1], U[2], q.get('glow', False), q.get('tint', 0)))
            tris.append((P[0], P[2], P[3], U[0], U[2], U[3], q.get('glow', False), q.get('tint', 0)))
        for c in p['children']:
            walk(c, M2)
    for p in model['parts']:
        walk(p, np.eye(4))
    return tris

def player_tris():
    """A grey stand-in player in body space and head space (both mapped into one 'world' model space)."""
    out = []
    def b(f, t, col):
        for pts, _ in box_faces(f, t, {k: [0, 0, 1, 1] for k in 'udnswe'}):
            out.append((np.array(pts[0], float), np.array(pts[1], float), np.array(pts[2], float), col))
            out.append((np.array(pts[0], float), np.array(pts[2], float), np.array(pts[3], float), col))
    b((-4, -8, -4), (4, 0, 4), (0.78, 0.62, 0.5))   # head
    b((-4, 0, -2), (4, 12, 2), (0.25, 0.45, 0.65))  # body
    b((-8, 0, -2), (-4, 12, 2), (0.78, 0.62, 0.5))
    b((4, 0, -2), (8, 12, 2), (0.78, 0.62, 0.5))
    b((-4, 12, -2), (0, 24, 2), (0.3, 0.3, 0.55))
    b((0, 12, -2), (4, 24, 2), (0.3, 0.3, 0.55))
    return out

def render(models, size=420, yaw=30, pitch=15, zoom=None, center=(0, 4, 0), anim=None, bg=(40, 42, 48), player=True):
    W = H = size
    img = np.zeros((H, W, 3), np.float32)
    img[:] = np.array(bg) / 255
    zb = np.full((H, W), -1e9)
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
    light = np.array([0.4, -0.8, -0.45])
    light /= np.linalg.norm(light)
    zoom = zoom or size / 40
    def view(p):
        x, y, z = p[0] - center[0], -(p[1] - center[1]), p[2] - center[2]  # world up
        x, z = x * cy - z * sy, x * sy + z * cy
        y, z = y * cp - z * sp, y * sp + z * cp
        return np.array([W / 2 + x * zoom, H / 2 - y * zoom, -z])  # camera looks along +z? front at -z faces camera
    def raster(a, b, c, shade_fn):
        A, B, C = view(a), view(b), view(c)
        xs, ys = [A[0], B[0], C[0]], [A[1], B[1], C[1]]
        x0, x1 = max(0, int(min(xs))), min(W - 1, int(max(xs)) + 1)
        y0, y1 = max(0, int(min(ys))), min(H - 1, int(max(ys)) + 1)
        if x0 > x1 or y0 > y1:
            return
        den = (B[1] - C[1]) * (A[0] - C[0]) + (C[0] - B[0]) * (A[1] - C[1])
        if abs(den) < 1e-9:
            return
        yy, xx = np.mgrid[y0:y1 + 1, x0:x1 + 1] + 0.5
        w0 = ((B[1] - C[1]) * (xx - C[0]) + (C[0] - B[0]) * (yy - C[1])) / den
        w1 = ((C[1] - A[1]) * (xx - C[0]) + (A[0] - C[0]) * (yy - C[1])) / den
        w2 = 1 - w0 - w1
        m = (w0 >= -0.001) & (w1 >= -0.001) & (w2 >= -0.001)
        if not m.any():
            return
        z = w0 * A[2] + w1 * B[2] + w2 * C[2]
        sub = zb[y0:y1 + 1, x0:x1 + 1]
        col, alpha = shade_fn(w0, w1, w2)
        m &= z > sub
        m &= alpha > 0.1
        sub[m] = z[m]
        img[y0:y1 + 1, x0:x1 + 1][m] = col[m]
    if player:
        for a, b, c, col in player_tris():
            n = np.cross(b - a, c - a)
            n = n / (np.linalg.norm(n) or 1)
            nw = np.array([n[0], -n[1], n[2]])
            k = 0.45 + 0.55 * abs(np.dot(nw, light))
            colv = np.array(col) * k
            raster(a, b, c, lambda w0, w1, w2: (np.broadcast_to(colv, w0.shape + (3,)), np.ones_like(w0)))
    for model, off, texfile in models:
        tex = np.asarray(Image.open(texfile).convert('RGBA'), np.float32) / 255
        th, tw = tex.shape[:2]
        tints = [np.ones(3)] + [np.array([((t >> 16) & 255) / 255, ((t >> 8) & 255) / 255, (t & 255) / 255]) for t in model.get('tints', [])]
        for a, b, c, ua, ub, uc, glow, tint in collect(model, anim):
            tc = tints[tint] if tint < len(tints) else np.ones(3)
            a, b, c = a + off, b + off, c + off
            n = np.cross(b - a, c - a)
            ln = np.linalg.norm(n)
            if ln < 1e-9:
                continue
            n /= ln
            nw = np.array([n[0], -n[1], n[2]])
            k = 1.0 if glow else 0.45 + 0.55 * abs(np.dot(nw, light))
            def sh(w0, w1, w2, ua=ua, ub=ub, uc=uc, k=k, tc=tc):
                u = w0 * ua[0] + w1 * ub[0] + w2 * uc[0]
                v = w0 * ua[1] + w1 * ub[1] + w2 * uc[1]
                ix = np.clip((u * tw).astype(int), 0, tw - 1)
                iy = np.clip((v * th).astype(int), 0, th - 1)
                t = tex[iy, ix]
                return t[..., :3] * k * tc, t[..., 3]
            raster(a, b, c, sh)
    return Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8))

def load(name):
    j = json.load(open(os.path.join(ROOT, 'models', 'cosmetics', name + '.json')))
    off = np.zeros(3) if j['attach'] == 'head' else np.zeros(3)
    return j, off, os.path.join(ROOT, 'textures', 'cosmetics', 'm', name + '.png')

def sheet(names, out, views=((30, 15), (200, 15)), size=260, center=None):
    tiles = []
    for n in names:
        j, off, tf = load(n)
        c = center or ((0, -9, 0) if j['attach'] == 'head' else (0, 6, 0))
        z = size / (26 if j['attach'] == 'head' else 34)
        row = [render([(j, off, tf)], size=size, yaw=y, pitch=p, center=c, zoom=z) for y, p in views]
        tiles.append(row)
    W = size * len(views)
    im = Image.new('RGB', (W * min(3, len(tiles)), size * ((len(tiles) + 2) // 3)), (20, 20, 24))
    for i, row in enumerate(tiles):
        for k, t in enumerate(row):
            im.paste(t, ((i % 3) * W + k * size, (i // 3) * size))
    im.save(out)

if __name__ == '__main__':
    sheet(sys.argv[2:], sys.argv[1])

def java_anim(flying=False, t=0.0, speed=0.0):
    import math
    def a(part, anim):
        side = -1 if part.endswith('_r') else 1
        if anim == 'wingShoulder':
            fold = 6 if flying else 36 - speed * 6
            flap = math.sin(t * (0.45 if flying else 0.12)) * (22 if flying else 5)
            lift = math.sin(t * (0.45 if flying else 0.12) + 0.6) * (10 if flying else 2)
            return [0, fold + flap if side < 0 else -(fold + flap), lift if side < 0 else -lift]
        if anim == 'wingElbow':
            bend = math.sin(t * 0.45 - 0.8) * 12 if flying else 26
            return [0, bend if side < 0 else -bend, 0]
        if anim == 'wingButterfly':
            fl = math.sin(t * (1.2 if flying else 0.35)) * (40 if flying else 14) + (10 if flying else 28)
            return [0, fl if side < 0 else -fl, 0]
        return None
    return a

def wings_sheet(names, out, size=300):
    tiles = []
    for n in names:
        j, off, tf = load(n)
        row = [render([(j, off, tf)], size=size, yaw=180, pitch=10, center=(0, 5, 0), zoom=size / 56, anim=java_anim(True)),
               render([(j, off, tf)], size=size, yaw=135, pitch=20, center=(0, 5, 0), zoom=size / 56, anim=java_anim(False))]
        tiles.append(row)
    W = size * 2
    im = Image.new('RGB', (W * min(3, len(tiles)), size * ((len(tiles) + 2) // 3)), (20, 20, 24))
    for i, row in enumerate(tiles):
        for k, t in enumerate(row):
            im.paste(t, ((i % 3) * W + k * size, (i // 3) * size))
    im.save(out)
