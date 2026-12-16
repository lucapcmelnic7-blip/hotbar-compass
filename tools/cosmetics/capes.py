"""Animated HD cape pictures (front side, 10:16), frames stacked vertically."""
import math, os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 80, 128
OUT = os.path.join(os.path.dirname(__file__), '..', '..', 'mod', 'src', 'main', 'resources', 'assets', 'deflink', 'textures', 'cosmetics')


def grid():
    y, x = np.mgrid[0:H, 0:W].astype(np.float32)
    return (x + 0.5) / W, (y + 0.5) / H


def C(h):
    h = h.lstrip('#')
    return np.array([int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)], np.float32)


def vnoise(scale, seed, w=W, h=H, tile_y=False):
    rnd = np.random.RandomState(seed)
    gw, gh = int(w / scale) + 3, int(h / scale) + 3
    g = rnd.rand(gh, gw).astype(np.float32)
    return np.asarray(Image.fromarray(g, 'F').resize((w + int(2 * w / gw), h + int(2 * h / gh)), Image.BICUBIC), np.float32)[:h, :w]


def fbm(seed, scale=24, oct=4, w=W, h=H):
    out, amp, tot = np.zeros((h, w), np.float32), 1.0, 0.0
    for o in range(oct):
        out += vnoise(scale, seed + o * 31, w, h) * amp
        tot += amp
        amp *= 0.5
        scale = max(2, scale / 2)
    return out / tot


def trim(img, col, width=2, inner=None):
    img[:width, :] = col
    img[-width:, :] = col
    img[:, :width] = col
    img[:, -width:] = col
    if inner is not None:
        img[width, width:-width] = inner
        img[-width - 1, width:-width] = inner
        img[width:-width, width] = inner
        img[width:-width, -width - 1] = inner
    return img


def save(name, frames):
    strip = np.concatenate([np.clip(f, 0, 1) for f in frames], 0)
    Image.fromarray((strip * 255).astype(np.uint8), 'RGB').save(os.path.join(OUT, 'cape_' + name + '.png'))


def stars(rnd, n):
    return [(rnd.rand() * W, rnd.rand() * H, rnd.rand(), rnd.rand() * 6.28) for _ in range(n)]


def put_star(img, x, y, b, col=(1, 1, 1), big=False):
    xi, yi = int(x), int(y)
    if 0 <= xi < W and 0 <= yi < H:
        img[yi, xi] = img[yi, xi] * (1 - b) + np.array(col) * b
        if big:
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                if 0 <= xi + dx < W and 0 <= yi + dy < H:
                    img[yi + dy, xi + dx] = img[yi + dy, xi + dx] * (1 - b * 0.5) + np.array(col) * b * 0.5


def copper():
    u, v = grid()
    n0 = fbm(3, 20)
    frames = []
    for f in range(12):
        base = C('#c46a3c') * (0.75 + 0.35 * n0)[..., None]
        patina = np.clip((fbm(9, 14) - 0.55) * 4, 0, 1)[..., None] * (v[..., None] ** 1.5)
        img = base * (1 - patina) + C('#4aa88c') * patina * (0.8 + 0.3 * n0[..., None])
        # rivets and plates
        img[(np.abs((v * 4) % 1 - 0.0) < 0.012)] *= 0.6
        # the Deflink emblem: two linked rings
        for cx, cy in ((0.4, 0.42), (0.6, 0.42)):
            d = np.sqrt(((u - cx) * W / H) ** 2 + (v - cy) ** 2)
            ring = np.abs(d - 0.085) < 0.016
            img[ring] = C('#ffd2a0')
            img[np.abs(d - 0.085) < 0.024] *= np.where(ring[np.abs(d - 0.085) < 0.024], 1, 0.55)[..., None]
        # a shine sweeping across
        t = f / 12
        band = np.exp(-((u + v * 0.6 - (t * 2.6 - 0.5)) ** 2) / 0.006)
        img = img + band[..., None] * 0.5
        img = trim(img, C('#5a2c18'), 2, C('#ffb070'))
        frames.append(img)
    save('copper', frames)


def night():
    rnd = np.random.RandomState(5)
    u, v = grid()
    st = stars(rnd, 70)
    base = C('#05061a') * (1 - v[..., None]) + C('#1a1450') * v[..., None]
    neb = fbm(4, 26)
    frames = []
    for f in range(16):
        img = base + (np.clip(neb - 0.5, 0, 1) * 0.6)[..., None] * C('#6a3ac8')
        for x, y, b, ph in st:
            tw = 0.5 + 0.5 * math.sin(ph + f * 2 * math.pi / 16 * (1 + b))
            put_star(img, x, y, 0.4 + 0.6 * tw * b, big=b > 0.85)
        # moon
        d = np.sqrt(((u - 0.7) * W / H) ** 2 + (v - 0.2) ** 2)
        d2 = np.sqrt(((u - 0.75) * W / H) ** 2 + (v - 0.18) ** 2)
        moon = (d < 0.075) & (d2 > 0.07)
        img[moon] = C('#fff6d0')
        img += (np.exp(-d ** 2 / 0.01) * 0.25)[..., None] * C('#fff0c0')
        # shooting star over a few frames
        if 5 <= f <= 9:
            k = (f - 5) / 4
            x0, y0 = 70 - k * 50, 10 + k * 30
            for i in range(14):
                put_star(img, x0 + i * 1.6, y0 - i * 1.0, max(0, 1 - i / 14), big=i == 0)
        frames.append(img)
    save('night', frames)


def ember():
    u, v = grid()
    cracks = fbm(11, 18)
    frames = []
    rnd = np.random.RandomState(2)
    sparks = [(rnd.rand() * W, rnd.rand() * H, rnd.rand() * 2 + 1) for _ in range(30)]
    for f in range(12):
        t = f / 12
        img = C('#1a1210') * (0.7 + 0.5 * fbm(12, 10))[..., None]
        line = np.abs(cracks - 0.5) < 0.035
        pulse = 0.6 + 0.4 * math.sin(t * 2 * math.pi)
        heat = (1 - v) * 0.4 + v * 1.0
        glowc = C('#ff6a10') * (1 - v[..., None]) * 0.5 + C('#ffb030') * v[..., None]
        g = np.exp(-((cracks - 0.5) ** 2) / 0.003) * pulse * heat
        img = img + g[..., None] * glowc
        img[line] = img[line] * 0.3 + C('#ffd070') * 0.7 * pulse
        for x, y, s in sparks:
            yy = (y - t * H * s) % H
            put_star(img, x + math.sin(yy * 0.2) * 2, yy, 0.9, col=(1, 0.7, 0.2))
        frames.append(img)
    save('ember', frames)


def aurora():
    u, v = grid()
    rnd = np.random.RandomState(8)
    st = stars(rnd, 40)
    frames = []
    for f in range(16):
        t = f / 16 * 2 * math.pi
        img = C('#03081a') * (1 - v[..., None]) + C('#06203a') * v[..., None]
        for k, (col, off) in enumerate(((C('#30ff9a'), 0.0), (C('#40c0ff'), 1.7), (C('#c060ff'), 3.4))):
            cx = 0.5 + 0.25 * np.sin(v * 6 + t + off) + 0.1 * np.sin(v * 13 - t * 2 + off)
            curtain = np.exp(-((u - cx) ** 2) / (0.006 + 0.004 * k)) * np.clip(1.2 - v, 0, 1) ** 0.6
            rays = 0.7 + 0.3 * np.sin(u * 90 + t * 3 + off)
            img += (curtain * rays * 0.8)[..., None] * col
        for x, y, b, ph in st:
            put_star(img, x, y, 0.3 + 0.5 * b * (0.5 + 0.5 * math.sin(ph + t)))
        # snowy hills at the bottom
        hill = v > 0.88 + 0.04 * np.sin(u * 9)
        img[hill] = C('#d8e6f4') * (0.8 + 0.2 * u[hill])[..., None]
        frames.append(img)
    save('aurora', frames)


def sakura():
    u, v = grid()
    rnd = np.random.RandomState(3)
    petals = [(rnd.rand() * W, rnd.rand() * H, rnd.rand() * 6.28, 0.5 + rnd.rand()) for _ in range(26)]
    base = C('#ffe6ef') * (1 - v[..., None]) + C('#f6a6c4') * v[..., None]
    # branch
    br = Image.new('L', (W, H), 0)
    d = ImageDraw.Draw(br)
    d.line([(0, 18), (22, 26), (40, 22), (62, 34), (80, 30)], fill=255, width=3)
    d.line([(22, 26), (30, 42)], fill=255, width=2)
    d.line([(62, 34), (58, 50)], fill=255, width=2)
    brm = np.asarray(br) > 0
    blossoms = [(rnd.choice([10, 22, 30, 40, 52, 62, 72, 58, 28]) + rnd.randn() * 3, rnd.choice([20, 26, 40, 22, 30, 34, 30, 48]) + rnd.randn() * 3) for _ in range(30)]
    frames = []
    for f in range(12):
        t = f / 12
        img = base.copy()
        # distant mountain
        mt = v > 0.75 - 0.2 * np.exp(-((u - 0.6) ** 2) / 0.05)
        img[mt] = img[mt] * 0.75 + C('#b07aa8') * 0.25
        img[brm] = C('#4a2a2a')
        for bx, by in blossoms:
            for dx in range(-2, 3):
                for dy in range(-2, 3):
                    if dx * dx + dy * dy <= 4:
                        x, y = int(bx + dx), int(by + dy)
                        if 0 <= x < W and 0 <= y < H:
                            img[y, x] = C('#ff8ab4') if dx * dx + dy * dy > 1 else C('#ffe0ec')
        for x, y, ph, s in petals:
            yy = (y + t * H * s) % H
            xx = (x + math.sin(ph + t * 6.28) * 6 - t * 10 * s) % W
            for dx, dy in ((0, 0), (1, 0), (0, 1)):
                put_star(img, xx + dx, yy + dy, 0.95, col=(1, 0.6, 0.75))
        frames.append(img)
    save('sakura', frames)


def ocean():
    u, v = grid()
    frames = []
    rnd = np.random.RandomState(4)
    bubbles = [(rnd.rand() * W, rnd.rand() * H, 0.6 + rnd.rand()) for _ in range(18)]
    for f in range(12):
        t = f / 12 * 2 * math.pi
        img = C('#3ab0e0') * (1 - v[..., None]) ** 1.5 + C('#062a5a') * (1 - (1 - v[..., None]) ** 1.5)
        for k in range(5):
            y0 = 0.12 + k * 0.08
            wave = y0 + 0.02 * np.sin(u * 12 + t + k * 1.3) + 0.01 * np.sin(u * 27 - t * 2)
            band = np.abs(v - wave) < 0.006
            img[band] = img[band] * 0.4 + 0.6
        caust = np.abs(np.sin(u * 20 + np.sin(v * 15 + t) * 2) * np.sin(v * 18 + np.sin(u * 10 - t))) > 0.9
        img[caust & (v > 0.4)] += 0.12
        for x, y, s in bubbles:
            yy = (y - f / 12 * H * s) % H
            if yy > H * 0.45:
                put_star(img, x + math.sin(yy * 0.3) * 1.5, yy, 0.8, col=(0.8, 0.95, 1), big=s > 1.3)
        # sun
        d = np.sqrt(((u - 0.3) * W / H) ** 2 + (v - 0.05) ** 2)
        img += np.exp(-d ** 2 / 0.004)[..., None] * C('#fff2c0') * 0.6
        frames.append(img)
    save('ocean', frames)


def galaxy():
    u, v = grid()
    rnd = np.random.RandomState(12)
    st = stars(rnd, 60)
    x, y = (u - 0.5) * W / H, v - 0.48
    r = np.sqrt(x * x + y * y)
    a = np.arctan2(y, x)
    frames = []
    for f in range(16):
        t = f / 16 * 2 * math.pi
        arm = np.cos(2 * (a - t * 0.25) - r * 22) * 0.5 + 0.5
        disc = np.exp(-r / 0.13) * (0.5 + 0.5 * arm ** 2)
        img = C('#05030c') * np.ones((H, W, 1))
        img += (fbm(20, 30) * 0.25)[..., None] * C('#3a1a6a')
        img += disc[..., None] * (C('#ff7ad8') * (r[..., None] * 4) + C('#7ab0ff') * (1 - r[..., None] * 4).clip(0, 1))
        img += np.exp(-r ** 2 / 0.002)[..., None] * C('#fff6e0') * 1.2
        for sx, sy, b, ph in st:
            put_star(img, sx, sy, 0.3 + 0.6 * b * (0.5 + 0.5 * math.sin(ph + t * 2)), big=b > 0.9)
        frames.append(img)
    save('galaxy', frames)


def lava():
    u, v = grid()
    frames = []
    for f in range(12):
        t = f / 12
        flow = fbm(30, 22, w=W, h=H)
        flow = np.concatenate([flow, flow[::-1]], 0)
        off = int(t * H * 2)
        n = np.roll(flow, off, axis=0)[:H]
        crust = n < 0.48
        img = (C('#ff5a10') * (1 - n[..., None]) + C('#ffd040') * n[..., None]) * 1.1
        img[crust] = (C('#2a1410') * (0.6 + 0.6 * fbm(31, 6))[..., None])[crust]
        edge = np.abs(n - 0.48) < 0.02
        img[edge] = C('#ff8a20')
        frames.append(img)
    save('lava', frames)


def storm():
    u, v = grid()
    frames = []
    for f in range(12):
        t = f / 12
        cl = fbm(41, 24, w=W, h=H)
        cl = np.concatenate([cl, cl[:, ::-1]], 1)
        off = int(t * W * 2)
        c = np.roll(cl, -off, axis=1)[:, :W]
        img = (C('#1a1e2a') * (1 - c[..., None]) + C('#5a6274') * c[..., None])
        rain = (np.sin(u * 160 + v * 40 - t * 60) > 0.97) & (v > 0.3)
        img[rain] += 0.18
        if f in (3, 4, 9):
            flash = 0.5 if f == 4 else 1.0
            img = img + 0.25 * flash
            bolt = Image.new('L', (W, H), 0)
            d = ImageDraw.Draw(bolt)
            rnd = np.random.RandomState(f)
            x, y = 30 + rnd.rand() * 20, 0
            pts = [(x, y)]
            while y < H * 0.9:
                x += rnd.randn() * 5
                y += 6 + rnd.rand() * 6
                pts.append((x, y))
            d.line(pts, fill=255, width=2)
            b = np.asarray(bolt.filter(ImageFilter.GaussianBlur(1.5)), np.float32) / 255
            img = img + b[..., None] * C('#c0d8ff') * 1.6 * flash
            img[np.asarray(bolt) > 0] = 1
        frames.append(img)
    save('storm', frames)


def royal():
    u, v = grid()
    frames = []
    crest = Image.new('L', (W, H), 0)
    d = ImageDraw.Draw(crest)
    # a crown over a shield
    d.polygon([(28, 34), (34, 26), (40, 34), (46, 26), (52, 34), (52, 42), (28, 42)], fill=255)
    d.polygon([(26, 48), (54, 48), (54, 70), (40, 84), (26, 70)], outline=255, fill=120)
    d.line([(40, 50), (40, 80)], fill=255, width=2)
    d.line([(28, 62), (52, 62)], fill=255, width=2)
    cm = np.asarray(crest, np.float32) / 255
    for f in range(12):
        t = f / 12
        velvet = C('#7a0a1a') * (0.75 + 0.35 * fbm(50, 4) + 0.15 * np.sin(u * 3.14))[..., None]
        img = velvet.copy()
        gold = C('#e8b840') * (0.8 + 0.4 * np.exp(-((u - v * 0.5 - (t * 2 - 0.3)) ** 2) / 0.008))[..., None]
        img = np.where((cm > 0.9)[..., None], gold, img)
        img = np.where(((cm > 0.3) & (cm < 0.9))[..., None], C('#1a2a6a') * 1.0, img)
        img = trim(img, C('#e8b840'), 3, C('#8a6018'))
        # ermine hem
        hem = v > 0.9
        img[hem] = C('#f4f0e8')
        img[hem & (np.sin(u * 40) > 0.85) & (np.sin(v * 80) > 0)] = C('#101010')
        frames.append(img)
    save('royal', frames)


def frost():
    u, v = grid()
    frames = []
    x, y = (u - 0.5) * W / H, v - 0.45
    r = np.sqrt(x * x + y * y)
    a = np.arctan2(y, x)
    rnd = np.random.RandomState(6)
    sp = stars(rnd, 30)
    for f in range(12):
        t = f / 12
        img = C('#bfe8ff') * (1 - v[..., None]) + C('#2a6ab0') * v[..., None]
        img *= (0.85 + 0.25 * fbm(60, 10))[..., None]
        grow = 0.08 + 0.17 * min(1, t * 1.6)
        arms = (np.abs(np.sin(a * 3)) < 0.06 + 0.02 * np.cos(r * 60)) & (r < grow)
        branches = (np.abs(np.sin((a + 0.5) * 3)) < 0.04) & (np.abs(r - grow * 0.6) < grow * 0.3) & (r < grow)
        img[arms | branches] = C('#ffffff')
        img += np.exp(-r ** 2 / 0.002)[..., None] * 0.5
        for sx, sy, b, ph in sp:
            put_star(img, sx, sy, b * (0.5 + 0.5 * math.sin(ph + t * 6.28)), big=b > 0.8)
        frames.append(img)
    save('frost', frames)


def digital():
    rnd = np.random.RandomState(9)
    cols = [(i * 4 + 1, rnd.rand() * H, 0.6 + rnd.rand() * 0.9) for i in range(20)]
    glyphs = rnd.rand(H // 4 + 1, 20) > 0.5
    frames = []
    for f in range(12):
        img = np.zeros((H, W, 3), np.float32) + C('#020a04')
        for ci, (x, y0, s) in enumerate(cols):
            head = (y0 + f / 12 * H * s) % H
            for k in range(28):
                yy = int(head - k * 4)
                if yy < 0:
                    yy += H
                b = max(0, 1 - k / 28)
                g = glyphs[(yy // 4 + f * (ci % 3)) % glyphs.shape[0], ci]
                for dy in range(3):
                    for dx in range(3):
                        if (dx + dy + g) % 2 == 0 and 0 <= yy + dy < H and x + dx < W:
                            img[yy + dy, x + dx] = (C('#c8ffd8') if k == 0 else C('#20e060') * b)
        frames.append(img)
    save('digital', frames)


if __name__ == '__main__':
    for fn in (copper, night, ember, aurora, sakura, ocean, galaxy, lava, storm, royal, frost, digital):
        fn()
        print(fn.__name__)
