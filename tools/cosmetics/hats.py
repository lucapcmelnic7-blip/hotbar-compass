"""Head cosmetics (hats, face pieces, halo)."""
import math
import numpy as np
from kit import *

TOP = -8.0  # top of the head


def ring_band(p, y0, y1, r, paint, sq=6, seg=28, key=None):
    """A band hugging the (square) head."""
    return p.revolve([(r, y0), (r, y1)], paint, seg=seg, sq=sq, key=key)


def crown():
    m = Model('crown')
    p = m.part('crown', (0, TOP, 0))
    gold = metal('#e8b830')
    # band (rounded square) with a rolled lip at the bottom
    p.revolve([(4.75, 1.0), (4.85, 0.4), (4.6, -0.2), (4.55, -2.2), (4.75, -2.5)], gold, seg=32, sq=5)
    p.revolve([(4.5, -2.5), (4.4, -2.5), (4.4, 0.8)], gold, seg=32, sq=5)
    # ermine trim
    p.revolve([(4.6, 1.1), (5.2, 0.9), (5.4, 0.3), (5.2, -0.3), (4.7, -0.5)], fur('#f4f2ec', '#e4e0d8', length=4), seg=32, sq=5, key='ermine')
    spots = solid('#151515')
    for i in range(8):
        a = math.radians(i * 45 + 22.5)
        k = 1 / ((abs(math.cos(a)) ** 5 + abs(math.sin(a)) ** 5) ** 0.2)
        x, z = math.cos(a) * 5.45 * k, math.sin(a) * 5.45 * k
        p.box((x - 0.25, 0.0, z - 0.25), (x + 0.25, 0.6, z + 0.25), spots)
    # velvet cap inside
    p.revolve([(0.01, -4.2), (1.8, -4.0), (3.4, -3.2), (4.3, -1.6), (4.4, -0.8)], fabric('#9a1424', grad=0.3), seg=24, sq=4)
    p.sphere((0, -4.6, 0), 0.7, gold, seg=10, rings=6)
    # points (each a curved spike) with a pearl
    for i in range(8):
        a = math.radians(i * 45)
        k = 1 / ((abs(math.cos(a)) ** 5 + abs(math.sin(a)) ** 5) ** 0.2)
        c, s = math.cos(a), math.sin(a)
        base = np.array([c * 4.6 * k, -2.3, s * 4.6 * k])
        out = np.array([c, 0, s])
        tan = np.array([-s, 0, c])
        tall = 3.6 if i % 2 == 0 else 2.4
        tip = base + np.array([0, -tall, 0]) + out * 0.35
        w = 1.25
        p.quad([base - tan * w, base + tan * w, tip + tan * 0.15, tip - tan * 0.15], m.atlas.region(gold, 12, 14, key='spike'),
               [out * 0.8 + np.array([0, -0.2, 0])] * 4, (0, 1, 1, 0))
        p.sphere(tuple(tip + np.array([0, -0.35, 0])), 0.45, gem('#f8f4ff') if i % 2 == 0 else gold, seg=8, rings=5)
        # a jewel on the band under each tall point
        if i % 2 == 0:
            col = ['#d0142c', '#1e6ee6', '#16a850', '#a020d8'][i // 2]
            jp = base + out * 0.2 + np.array([0, 1.15, 0])
            p.sphere(tuple(jp), 0.55, gem(col), seg=10, rings=6, squash=(1, 1.2, 1))
    return m


def top_hat():
    m = Model('top_hat')
    p = m.part('hat', (0, TOP, 0))
    silk = mat('#1b1b20', n=0.05, grad=0.25, spec=0.35, scale=3)
    # brim curling up at the sides
    def curl(x, y, z, normal=False):
        if normal:
            return (x, y, z)
        return (x, y - 0.9 * (x / 7.2) ** 2 + 0.15 * (z / 7) ** 2, z)
    p.revolve([(4.4, 0.2), (6.4, 0.25), (7.3, -0.1), (7.4, -0.45), (6.6, -0.2), (4.4, -0.2)], silk, seg=36, tilt=curl, squash=(1, 0.92))
    # crown, flaring a little towards the top
    p.revolve([(4.35, 0.0), (4.2, -2.0), (4.3, -5.0), (4.6, -7.4), (4.65, -7.7)], silk, seg=32, squash=(1, 0.92), key='crownside')
    p.revolve([(4.65, -7.7), (4.4, -7.95), (0.01, -8.0)], silk, seg=32, squash=(1, 0.92))
    # satin band with a bow
    p.revolve([(4.42, -0.15), (4.3, -1.9)], fabric('#7a1020', grad=0.1, n=0.05), seg=32, squash=(1, 0.92))
    bow = fabric('#8a1424')
    p.sphere((-3.7, -1.0, -2.4), 0.6, bow, seg=8, rings=5)
    p.card((-3.4, -1.9, -2.9), (-1.2, 0.2, 1.4), (0.4, 1.8, 0.3), bow, normal=(-0.7, 0, -0.7))
    return m


def witch_hat():
    m = Model('witch_hat')
    p = m.part('hat', (0, TOP, 0))
    felt = fabric('#3a1e58', grad=0.25, n=0.12)
    def droop(x, y, z, normal=False):
        if normal:
            return (x, y, z)
        r = math.hypot(x, z)
        return (x, y + max(0, r - 5) ** 1.6 * 0.18 + 0.4 * math.sin(math.atan2(z, x) * 3) * max(0, r - 5) / 4, z)
    p.revolve([(3.6, 0.1), (6.5, 0.2), (9.0, 0.1), (9.2, -0.2), (6.5, -0.15), (4.6, -0.3)], felt, seg=40, tilt=droop)
    # cone that bends back and flops over
    prof = [(4.6, -0.3), (4.1, -2.5), (3.2, -5.0), (2.3, -7.2), (1.5, -9.2), (0.9, -10.6), (0.4, -11.6), (0.01, -12.2)]
    def bend(x, y, z, normal=False):
        t = max(0.0, -y - 4) / 8
        if normal:
            return (x, y, z)
        return (x, y + t * t * 2.2, z + t * t * 5.0)
    p.revolve(prof, felt, seg=28, tilt=bend, key='cone')
    p.revolve([(4.62, -0.3), (4.25, -2.0)], fabric('#c87a20', grad=0.05), seg=28)
    p.box((-1.2, -2.1, -4.6), (1.2, -0.2, -4.1), metal('#f0d050'))
    p.box((-0.6, -1.6, -4.75), (0.6, -0.7, -4.5), solid('#3a1e58'))
    return m


def cowboy_hat():
    m = Model('cowboy_hat')
    p = m.part('hat', (0, TOP, 0))
    leather = mat('#8a5a30', n=0.12, grad=0.2, scale=4)
    def curl(x, y, z, normal=False):
        if normal:
            return (x, y, z)
        rx = abs(x) / 8
        return (x, y - 2.4 * max(0, rx - 0.45) ** 1.5 + 0.35 * (z / 8) ** 2, z)
    p.revolve([(4.2, 0.1), (6.5, 0.15), (8.3, -0.05), (8.5, -0.4), (6.5, -0.2), (4.4, -0.25)], leather, seg=40, tilt=curl, squash=(1, 0.86))
    def crease(a, y):
        return 1 - 0.08 * max(0, -y - 4) / 3 * (abs(math.cos(a)) ** 4)
    p.revolve([(4.5, -0.2), (4.4, -2.5), (4.1, -4.6), (3.6, -5.6), (2.5, -6.1), (0.8, -5.6), (0.01, -5.3)], leather, seg=32,
              squash=(1, 0.86), rfn=crease, key='crown')
    p.revolve([(4.52, -0.25), (4.44, -1.4)], mat('#3a2414', n=0.05), seg=32, squash=(1, 0.86))
    for i in range(6):
        a = math.radians(i * 60 + 30)
        x, z = math.cos(a) * 4.55, math.sin(a) * 4.55 * 0.86
        p.sphere((x, -0.8, z), 0.35, metal('#d8dce4'), seg=6, rings=4)
    return m


def beanie():
    m = Model('beanie')
    p = m.part('hat', (0, TOP, 0))
    def knit(u, v, seed, w, h):
        base = rgb('#c22a2e')
        col = np.ones((h, w, 3)) * base
        ribs = 0.82 + 0.18 * np.abs(np.sin(u * w / 2.2))
        loops = 0.92 + 0.08 * np.sin(v * h * 1.6 + np.sin(u * w / 2.2) * 2)
        stripe = (v > 0.45) & (v < 0.55)
        col[stripe] = rgb('#f0ece4')
        return col * (ribs * loops)[..., None]
    p.revolve([(4.7, 2.6), (4.75, 0.4), (4.55, -1.5), (4.1, -3.4), (3.0, -4.6), (1.5, -5.2), (0.01, -5.35)], pattern(knit), seg=32, sq=3.2)
    def cuff(u, v, seed, w, h):
        return np.ones((h, w, 3)) * rgb('#a8221f') * (0.8 + 0.2 * np.abs(np.sin(u * w / 1.6)))[..., None]
    p.revolve([(4.75, 2.9), (5.05, 2.6), (5.1, 0.6), (4.8, 0.2)], pattern(cuff), seg=32, sq=3.2)
    p.part('pom', (0, -5.5, 0), anim='bounce').sphere((0, -1.4, 0), 1.6, fur('#f2eee6', '#d8d2c8', length=3), seg=14, rings=8)
    return m


def santa_hat():
    m = Model('santa_hat')
    p = m.part('hat', (0, TOP, 0))
    red = fabric('#c4161c', grad=0.3, n=0.1)
    white = fur('#fbfbf8', '#e6e2da', length=3)
    p.revolve([(4.65, 1.0), (5.35, 0.8), (5.6, -0.1), (5.4, -1.0), (4.7, -1.3)], white, seg=36, sq=3.5)
    prof = [(4.65, -1.0), (4.3, -3.0), (3.6, -5.0), (2.7, -7.0), (1.8, -8.6), (1.0, -9.8), (0.4, -10.6), (0.01, -10.9)]
    def flop(x, y, z, normal=False):
        t = max(0.0, -y - 3.5) / 7.4
        if normal:
            return (x, y, z)
        return (x + t ** 1.5 * 5.6, y + t ** 2.4 * 3.4, z + t * 1.4)
    p.revolve(prof, red, seg=28, tilt=flop, sq=2.6)
    tip = p.part('tip', (5.6, -7.5, 1.4), anim='tassel')
    tip.sphere((0, 0.6, 0), 1.25, white, seg=12, rings=8)
    return m


def party_hat():
    m = Model('party_hat')
    p = m.part('hat', (0, TOP, 0), rot=(-8, 0, 10))
    def paper(u, v, seed, w, h):
        a = (np.floor(u * 8 + v * 3) % 2) == 0
        col = np.where(a[..., None], rgb('#3cc0f0'), rgb('#f04898'))
        dots = ((np.sin(u * 50) * np.sin(v * 22)) > 0.85)
        col = np.where(dots[..., None], rgb('#ffe24a'), col)
        return col * (0.9 + 0.1 * (1 - v))[..., None]
    p.revolve([(3.4, 0.0), (2.4, -2.8), (1.3, -5.6), (0.01, -8.4)], pattern(paper), seg=24)
    p.revolve([(3.45, 0.05), (3.55, -0.3), (3.45, -0.6)], metal('#f4c836'), seg=24)
    top = p.part('pom', (0, -8.3, 0), anim='bounce')
    for i in range(7):
        a = i * 2 * math.pi / 7
        d = np.array([math.cos(a) * 0.8, -1.0, math.sin(a) * 0.8])
        col = ['#ff4a6a', '#ffd23a', '#4ad0ff', '#6aff7a', '#c46aff', '#ff9a3a', '#ffffff'][i]
        top.sweep([(0, 0, 0), d * 1.2, d * 2.2 + np.array([0, 0.5, 0])], [0.22, 0.18, 0.05], mat(col, n=0.02), seg=5)
    return m


def wizard_hat():
    m = Model('wizard_hat')
    p = m.part('hat', (0, TOP, 0))
    def starry(u, v, seed, w, h):
        rnd = np.random.RandomState(seed)
        col = np.ones((h, w, 3)) * (rgb('#1c2c78') * (1 - v[..., None] * 0.4) + rgb('#2a1a68') * v[..., None] * 0.4)
        col *= (0.9 + 0.12 * noise(w, h, 6, seed))[..., None]
        for _ in range(int(w * h / 140)):
            x, y = rnd.randint(w), rnd.randint(h)
            r = rnd.choice([1, 1, 2])
            col[max(0, y - r):y + r + 1, x] = rgb('#ffe680')
            col[y, max(0, x - r):x + r + 1] = rgb('#ffe680')
        return col
    sp = pattern(starry)
    def wob(x, y, z, normal=False):
        if normal:
            return (x, y, z)
        r = math.hypot(x, z)
        return (x, y + max(0, r - 5) ** 1.5 * 0.12, z)
    p.revolve([(3.6, 0.1), (6.2, 0.15), (8.4, 0.0), (8.5, -0.25), (6, -0.15), (4.6, -0.3)], sp, seg=40, tilt=wob, key='brim')
    def bend(x, y, z, normal=False):
        t = max(0.0, -y - 5) / 9
        if normal:
            return (x, y, z)
        return (x - t * t * 3.0, y + t ** 2.2 * 2.0, z + t * t * 2.0)
    p.revolve([(4.6, -0.3), (3.9, -3.0), (3.0, -6.0), (2.0, -9.0), (1.1, -11.5), (0.4, -13.2), (0.01, -14)], sp, seg=28, tilt=bend, key='cone')
    p.revolve([(4.62, -0.3), (4.3, -1.6)], metal('#d8b440'), seg=28)
    # a glowing crescent moon and star on the front
    p.card((-1.0, -5.6, -3.6), (2.0, 0, 0.0), (0, 2.0, 0.5), wingpaint(lambda u, v, s, w, h: (
        np.ones((h, w, 3)) * rgb('#fff2a0'),
        ((((u - 0.5) ** 2 + (v - 0.5) ** 2) < 0.2) & (((u - 0.68) ** 2 + (v - 0.4) ** 2) > 0.13)).astype(float))), glow=True, normal=(0, 0, -1))
    return m


def pirate_hat():
    m = Model('pirate_hat')
    p = m.part('hat', (0, TOP, 0))
    black = mat('#1a1614', n=0.1, grad=0.15, scale=4)
    def tricorn(x, y, z, normal=False):
        if normal:
            return (x, y, z)
        a = math.atan2(z, x)
        r = math.hypot(x, z)
        k = max(0, r - 4.4) / 3.8
        lift = (0.5 + 0.5 * math.cos(3 * (a + math.pi / 2) + math.pi)) * 4.2 * k
        return (x, y - lift - 0.6 * k, z)
    p.revolve([(4.4, 0.1), (6.2, 0.1), (8.2, 0.0), (8.3, -0.35), (6.2, -0.2), (4.4, -0.25)], black, seg=48, tilt=tricorn)
    # gold edge
    p.revolve([(8.15, -0.05), (8.45, -0.2), (8.2, -0.4)], metal('#d8a830'), seg=48, tilt=tricorn)
    p.revolve([(4.5, -0.2), (4.4, -3.0), (3.8, -4.6), (2.2, -5.4), (0.01, -5.5)], black, seg=28)
    def skull(u, v, s, w, h):
        cx, cy = u - 0.5, v - 0.42
        head = (cx ** 2 / 0.12 + cy ** 2 / 0.1) < 1
        eyes = (((u - 0.36) ** 2 + (v - 0.4) ** 2) < 0.006) | (((u - 0.64) ** 2 + (v - 0.4) ** 2) < 0.006)
        jaw = (np.abs(cx) < 0.18) & (v > 0.55) & (v < 0.72)
        bones = (np.abs((u - 0.5) - (v - 0.82) * 1.2) < 0.06) | (np.abs((u - 0.5) + (v - 0.82) * 1.2) < 0.06)
        bones &= v > 0.7
        a = (head | jaw | bones) & ~eyes
        return np.ones((h, w, 3)) * rgb('#f2ecdc'), a.astype(float)
    p.card((-1.5, -4.3, -4.75), (3.0, 0, 0), (0, 3.0, 0.15), wingpaint(skull), normal=(0, -0.05, -1))
    p.sphere((5.8, -3.6, 1.6), 0.0001, black)  # keep atlas stable
    feather_p = feather('#e83a2a', '#ffd24a')
    plume = p.part('plume', (4.4, -2.5, 1.2), anim='sway')
    plume.card((0, 0, 0), (2.0, -6.5, 2.0), (1.2, 0.2, -0.6), feather_p, bend=0.5, normal=(0.9, 0, 0.4))
    return m


def viking_helmet():
    m = Model('viking_helmet')
    p = m.part('helm', (0, TOP, 0))
    steel = metal('#a8adb6')
    p.revolve([(4.75, 3.2), (4.8, 1.0), (4.7, -1.0), (4.1, -3.2), (2.8, -4.6), (1.2, -5.2), (0.01, -5.35)], steel, seg=32, sq=3.0)
    bronze = metal('#c08a3a')
    p.revolve([(4.85, 3.3), (5.0, 3.0), (5.0, 1.8), (4.85, 1.6)], bronze, seg=32, sq=3.0)
    p.revolve([(0.4, -5.5), (0.5, 3.0)], bronze, seg=4, a0=-100, a1=-80)  # unused tiny strip
    # crossing straps
    for a in (0, 90):
        q = p.part('', (0, 0, 0), (0, a, 0))
        q.revolve([(4.83, 1.6), (4.75, -1.0), (4.15, -3.2), (2.85, -4.6), (1.25, -5.25), (0.01, -5.42)], bronze, seg=4, a0=-8, a1=8, sq=3.0)
        q.revolve([(4.83, 1.6), (4.75, -1.0), (4.15, -3.2), (2.85, -4.6), (1.25, -5.25), (0.01, -5.42)], bronze, seg=4, a0=172, a1=188, sq=3.0)
    # nose guard
    p.box((-0.55, 3.0, -5.05), (0.55, 7.0, -4.75), steel)
    # rivets
    for i in range(16):
        a = i * 2 * math.pi / 16
        k = 1 / ((abs(math.cos(a)) ** 3 + abs(math.sin(a)) ** 3) ** (1 / 3))
        p.sphere((math.cos(a) * 5.05 * k, 2.45, math.sin(a) * 5.05 * k), 0.28, metal('#e8d8b0'), seg=6, rings=4)
    # horns
    horn = gradient('#f2e8d0', '#b09a70', n=0.06)
    for s in (-1, 1):
        path = [(s * 4.3, 0.2, 0.0), (s * 6.4, -0.4, -0.3), (s * 8.0, -2.0, -0.6), (s * 8.7, -4.4, -0.8), (s * 8.4, -6.6, -0.6), (s * 7.6, -8.0, -0.3)]
        p.sweep(path, [1.35, 1.1, 0.85, 0.6, 0.32, 0.05], horn, seg=12)
        p.sweep([(s * 4.3, 0.2, 0.0), (s * 5.3, -0.1, -0.15)], [1.55, 1.45], bronze, seg=12, cap1=True)
    return m


def chef_hat():
    m = Model('chef_hat')
    p = m.part('hat', (0, TOP, 0))
    cloth = fabric('#fbfbf8', grad=0.2, n=0.06, weave=False)
    p.revolve([(4.7, 1.8), (4.75, -0.8)], fabric('#f4f4f0', grad=0.05), seg=32, sq=3.5)
    pleat = lambda a, y: 1 + 0.06 * math.sin(a * 10) * min(1, max(0, -y - 1) / 2)
    p.revolve([(4.75, -0.8), (4.6, -2.2), (5.1, -4.0), (6.0, -5.8), (6.2, -7.0), (5.6, -8.0), (4.0, -8.7), (1.6, -9.0), (0.01, -9.0)],
              cloth, seg=40, rfn=pleat)
    return m


def propeller_cap():
    m = Model('propeller_cap')
    p = m.part('cap', (0, TOP, 0))
    def quads(u, v, seed, w, h):
        cols = [rgb('#e83030'), rgb('#f0c020'), rgb('#3070e0'), rgb('#30b050')]
        idx = (u * 4).astype(int) % 4
        col = np.zeros((h, w, 3))
        for i, c in enumerate(cols):
            col[idx == i] = c
        seam = (np.abs((u * 4) % 1 - 0.0) < 0.03) | (np.abs((u * 4) % 1 - 1) < 0.03)
        col[seam] *= 0.6
        return col * (0.85 + 0.2 * (1 - v))[..., None]
    p.revolve([(4.75, 1.2), (4.7, -0.6), (4.1, -2.8), (2.8, -4.1), (1.2, -4.7), (0.01, -4.85)], pattern(quads), seg=32, sq=3.0)
    # visor
    p.revolve([(4.6, 1.0), (6.8, 1.6), (7.2, 1.9)], mat('#e83030', n=0.05), seg=12, a0=225, a1=315, squash=(1, 1), smooth=False)
    p.sphere((0, -4.9, 0), 0.6, metal('#e8e8ee'), seg=8, rings=5)
    prop = p.part('prop', (0, -5.6, 0), anim='spin')
    for i in range(3):
        a = math.radians(i * 120)
        d = np.array([math.cos(a), 0, math.sin(a)])
        t = np.array([-math.sin(a), 0, math.cos(a)])
        col = ['#e83030', '#f0c020', '#3070e0'][i]
        prop.card(-t * 0.6 + np.array([0, 0.15, 0]) * 0, d * 4.2, t * 1.2 + np.array([0, -0.25, 0]), mat(col, n=0.03, rim=False), normal=(0, -1, 0))
    prop.sphere((0, 0, 0), 0.55, metal('#f0f0f4'), seg=8, rings=5)
    return m


def headphones():
    m = Model('headphones')
    p = m.part('hp', (0, -4, 0))
    band = mat('#4a4e5a', n=0.04, spec=0.35)
    path = [(5.0 * math.cos(math.radians(a)), 0.4 - 5.35 * math.sin(math.radians(a)), 0.0) for a in range(180, -1, -12)]
    p.sweep(path, 1.1, band, seg=10, flat=0.42, up=(0, 0, 1))
    path2 = [(x * 1.09, 0.4 + (y - 0.4) * 1.09, z) for x, y, z in path]
    p.sweep(path2[2:-2], 0.5, glow('#38e0ff'), seg=6, flat=0.3, up=(0, 0, 1), glow=True)
    for s in (-1, 1):
        cup = p.part('', (s * 4.4, 0.4, 0), (0, 0, s * 90))
        cup.revolve([(0.01, -0.6), (2.6, -0.6), (2.8, 0.0), (2.6, 1.5), (2.0, 1.8), (0.01, 1.85)], mat('#2a2c34', n=0.04, spec=0.3), seg=24)
        cup.revolve([(2.0, 1.85), (2.3, 1.9)], glow('#38e0ff'), seg=24, glow=True)
        cup.revolve([(2.4, -0.6), (2.8, -0.8), (2.6, -1.4), (1.2, -1.4)], fabric('#3a3a44', weave=False), seg=24)
    return m


def flower_crown():
    m = Model('flower_crown')
    p = m.part('fc', (0, TOP, 0))
    vine = mat('#3c6a28', n=0.15)
    pts = []
    for i in range(41):
        a = 2 * math.pi * i / 40
        k = 1 / ((abs(math.cos(a)) ** 4 + abs(math.sin(a)) ** 4) ** 0.25)
        pts.append((math.cos(a) * 4.9 * k, 0.4 + 0.25 * math.sin(a * 5), math.sin(a) * 4.9 * k))
    p.sweep(pts, 0.4, vine, seg=6)
    flowers = ['#f25c8a', '#ffd24a', '#ffffff', '#b26aff', '#ff8a3a', '#6ac8ff']
    leaf = wingpaint(lambda u, v, s, w, h: (np.ones((h, w, 3)) * rgb('#4c8c32') * (0.8 + 0.3 * (np.abs(v - 0.5) < 0.06))[..., None],
                                           (np.abs(v - 0.5) * 2 < np.sin(np.clip(u, 0, 1) * math.pi) ** 0.8).astype(float)))
    for i in range(12):
        a = 2 * math.pi * i / 12 + 0.1
        k = 1 / ((abs(math.cos(a)) ** 4 + abs(math.sin(a)) ** 4) ** 0.25)
        c = np.array([math.cos(a) * 5.15 * k, -0.1, math.sin(a) * 5.15 * k])
        out = np.array([math.cos(a), 0, math.sin(a)])
        tan = np.array([-math.sin(a), 0, math.cos(a)])
        col = flowers[i % len(flowers)]
        petal = wingpaint(lambda u, v, s, w, h, col=col: (np.ones((h, w, 3)) * rgb(col) * (0.75 + 0.35 * u)[..., None],
                                                         ((u - 0.55) ** 2 / 0.2 + (v - 0.5) ** 2 / 0.25 < 1).astype(float)))
        up = np.array([0, -1, 0])
        nrm = out * 0.8 + up * 0.6
        for j in range(5):
            b = 2 * math.pi * j / 5 + i
            d = tan * math.cos(b) + (up * 0.55 + out * -0.3) * math.sin(b)
            p.card(c - np.cross(d, nrm) * 0.55, d * 1.6, np.cross(d, nrm) * 1.1, petal, key=('petal', col), normal=nrm)
        p.sphere(tuple(c + out * 0.15), 0.38, mat('#ffcc30', n=0.2), seg=6, rings=4, key='centre')
        if i % 2 == 0:
            p.card(c - tan * 1.6 + np.array([0, 0.5, 0]), -tan * 1.8 + np.array([0, 0.4, 0]), np.array([0, -0.9, 0]) + out * 0.2, leaf, key='leaf', normal=out)
    return m


def ears(name, inner, outer, tall=3.6, wide=2.2, twitch='ear', fur_col2=None):
    m = Model(name)
    p = m.part('ears', (0, TOP, 0))
    for s in (-1, 1):
        e = p.part('ear_l' if s > 0 else 'ear_r', (s * 2.4, 0.3, 0.4), (0, 0, -s * 8), anim=twitch)
        base = [np.array([s * -wide / 2 + 0, 0, -0.9]), np.array([s * wide / 2, 0, -0.9]), np.array([s * wide / 2, 0, 0.9]), np.array([-s * wide / 2, 0, 0.9])]
        tip = np.array([s * 0.5, -tall, 0.1])
        f = fur(outer, fur_col2 or outer, length=3)
        for i in range(4):
            a, b = base[i], base[(i + 1) % 4]
            n = norm(np.cross(b - a, tip - a)) * -1
            e.tri(a, b, tip, m.atlas.region(f, 12, 16, key='fur'), [n, n, n])
        # pink inside
        e.tri(base[0] + np.array([s * 0.3, -0.3, -0.12]), base[1] + np.array([-s * 0.3, -0.3, -0.12]), tip + np.array([0, 0.9, -0.5]),
              m.atlas.region(fur(inner, inner, length=2), 10, 14, key='in'), [np.array([0, 0, -1])] * 3)
    return m


def bunny_ears():
    m = Model('bunny_ears')
    p = m.part('ears', (0, TOP, 0))
    white = fur('#f4f0ea', '#e0dad0', length=3)
    pink = mat('#f4a8b8', n=0.05)
    for s in (-1, 1):
        e = p.part('ear_l' if s > 0 else 'ear_r', (s * 1.8, 0.3, 0.6), (-8, 0, s * 10), anim='ear')
        path = [(0, 0, 0), (0, -2.5, 0.1), (0, -5.0, 0.3), (0, -7.0, 0.6), (0, -8.4, 1.0)]
        flop = s < 0
        if flop:
            tip = e.part('tip', (0, -5.0, 0.3), (60, 0, 0), anim='tassel')
            e.sweep(path[:3], [1.0, 1.5, 1.6], white, seg=10, flat=0.45, up=(0, 0, 1))
            tip.sweep([(0, 0, 0), (0, -2.0, 0.3), (0, -3.4, 0.7)], [1.6, 1.4, 0.6], white, seg=10, flat=0.45, up=(0, 0, 1), cap1=True)
            tip.card((-0.8, -0.2, -0.72), (1.6, 0, 0), (0, -2.6, 0.5), pink, normal=(0, 0, -1))
        else:
            e.sweep(path, [1.0, 1.5, 1.65, 1.4, 0.6], white, seg=10, flat=0.45, up=(0, 0, 1), cap1=True)
        e.card((-0.9, -0.6, -0.7), (1.8, 0, 0), (0, -6.4 if not flop else -4.2, 0.3), pink, normal=(0, 0, -1))
    return m


def devil_horns():
    m = Model('devil_horns')
    p = m.part('horns', (0, TOP, 0))
    horn = gradient('#5a0c10', '#ff3a20', n=0.08)
    for s in (-1, 1):
        path = [(s * 2.2, 0.6, -1.2), (s * 2.6, -0.8, -1.4), (s * 3.3, -2.0, -1.0), (s * 3.9, -2.7, -0.2), (s * 4.1, -3.0, 0.7)]
        p.sweep(path, [1.0, 0.8, 0.55, 0.3, 0.05], horn, seg=10)
        p.sweep(path[3:], [0.32, 0.06], glow('#ff6a30', '#ffd080'), seg=8, glow=True)
    return m


# ------------------------------------------------------------------ new hats

def fedora():
    m = Model('fedora')
    p = m.part('hat', (0, TOP, 0), (-6, 0, 0))
    felt = fabric('#4a4038', grad=0.25, n=0.08)
    def snap(x, y, z, normal=False):
        if normal:
            return (x, y, z)
        r = math.hypot(x, z)
        k = max(0, r - 4.6) / 2.4
        down = 0.9 * k * k if z < 0 else -0.8 * k * k
        return (x, y + down, z)
    p.revolve([(4.4, 0.1), (6.0, 0.15), (7.0, 0.05), (7.1, -0.25), (6.0, -0.15), (4.6, -0.2)], felt, seg=36, tilt=snap, squash=(1, 0.88))
    def pinch(a, y):
        t = max(0, -y - 2) / 4
        return 1 - 0.13 * t * max(0, -math.sin(a)) ** 3
    p.revolve([(4.6, -0.2), (4.5, -2.0), (4.2, -4.3), (3.6, -5.4), (2.2, -5.4), (0.6, -4.9), (0.01, -4.8)], felt, seg=32, squash=(1, 0.88), rfn=pinch)
    p.revolve([(4.62, -0.2), (4.55, -1.4)], fabric('#1c1814', weave=False), seg=32, squash=(1, 0.88))
    return m


def grad_cap():
    m = Model('grad_cap')
    p = m.part('cap', (0, TOP, 0))
    black = fabric('#16161a', grad=0.15, n=0.05)
    p.revolve([(4.7, 1.6), (4.6, -0.6), (3.8, -1.4), (0.01, -1.6)], black, seg=28, sq=3)
    board = p.part('board', (0, -1.6, 0), (0, 45, 0))
    board.box((-6, -0.5, -6), (6, 0, 6), black)
    board.sphere((0, -0.6, 0), 0.45, fabric('#e8b828'), seg=8, rings=5)
    t = board.part('tassel', (0, -0.6, 0), (0, 0, 0), anim='tasselSwing')
    gold = fabric('#f0c030', weave=False)
    t.sweep([(0, 0, 0), (3.5, 0, 3.5), (5.6, 0.1, 5.6)], 0.14, gold, seg=4)
    t.sweep([(5.6, 0.1, 5.6), (5.7, 2.2, 5.7), (5.75, 4.2, 5.75)], [0.25, 0.5, 0.55], fur('#f0c030', '#c89a20', length=5), seg=8, cap1=True)
    return m


def frog_hat():
    m = Model('frog_hat')
    p = m.part('hat', (0, TOP, 0))
    green = mat('#5cb848', n=0.08, grad=0.3)
    p.revolve([(4.9, 2.4), (5.6, 2.2), (5.7, 1.9), (4.9, 1.6), (4.8, -0.5), (4.3, -2.8), (3.0, -4.2), (1.2, -4.8), (0.01, -4.9)], green, seg=32, sq=3)
    for s in (-1, 1):
        eye = p.part('eye', (s * 2.4, -4.1, -2.0), anim='bounce')
        eye.sphere((0, -0.9, 0), 1.7, green, seg=12, rings=8, key='eyeball')
        eye.sphere((0, -1.3, -1.15), 0.95, mat('#fbfbf8', n=0.02), seg=10, rings=6, key='white')
        eye.sphere((0, -1.35, -1.85), 0.5, mat('#141416', n=0.02, spec=0.6), seg=8, rings=5, key='pupil')
    # little smile
    p.sweep([(-2.2, 0.6, -5.0), (-1.0, 1.2, -5.2), (1.0, 1.2, -5.2), (2.2, 0.6, -5.0)], 0.18, solid('#2a5c1e'), seg=4)
    for s in (-1, 1):
        p.sphere((s * 3.2, 0.2, -4.7), 0.6, mat('#ff9aa8', n=0.02), seg=8, rings=4, squash=(1, 0.6, 0.4), key='cheek')
    return m


def mushroom_cap():
    m = Model('mushroom_cap')
    p = m.part('cap', (0, TOP, 0))
    def spotted(u, v, seed, w, h):
        rnd = np.random.RandomState(4)
        col = np.ones((h, w, 3)) * rgb('#d8242a') * (0.85 + 0.25 * (1 - v))[..., None]
        for _ in range(14):
            cx, cy, r = rnd.rand(), rnd.rand() * 0.8 + 0.05, 0.04 + rnd.rand() * 0.05
            d = ((u - cx) * 3) ** 2 + (v - cy) ** 2
            col[d < r * r] = rgb('#fbf6ee')
        return col
    p.revolve([(4.4, 0.8), (6.4, 0.6), (7.6, 0.0), (7.4, -1.6), (6.0, -3.6), (3.6, -5.2), (0.01, -5.8)], pattern(spotted), seg=36)
    p.revolve([(4.3, 0.7), (6.2, 0.7), (7.5, 0.1)], pattern(lambda u, v, s, w, h: np.ones((h, w, 3)) * rgb('#f0dcc0') * (0.8 + 0.2 * np.abs(np.sin(u * w))) [..., None]), seg=36)
    return m


def astronaut():
    m = Model('astronaut')
    p = m.part('helm', (0, TOP, 0))
    white = mat('#eceef2', n=0.03, spec=0.3)
    p.revolve([(5.6, 8.6), (5.7, 8.0), (5.5, 7.6)], metal('#c0c4cc'), seg=32)
    p.revolve([(5.45, 7.6), (5.9, 4.0), (6.0, 1.0), (5.6, -2.4), (4.4, -4.6), (2.4, -5.8), (0.01, -6.2)], white, seg=32,
              rfn=lambda a, y: 1.0, a0=-30, a1=210)
    # visor (glass, see-through)
    vis = wingpaint(lambda u, v, s, w, h: (np.ones((h, w, 3)) * (rgb('#ffcf6a') * (1 - v[..., None]) + rgb('#ff7a3a') * v[..., None]) * (0.6 + 0.7 * np.exp(-((u - 0.3) ** 2 + (v - 0.3) ** 2) / 0.02))[..., None],
                                            np.full((h, w), 0.55)))
    p.revolve([(5.75, 6.0), (6.05, 3.0), (6.05, 0.5), (5.6, -2.0), (4.6, -3.6)], vis, seg=16, a0=210, a1=330, glow=True)
    p.revolve([(5.8, 6.3), (6.1, 6.0)], metal('#c0c4cc'), seg=16, a0=210, a1=330)
    p.sphere((5.2, -3.4, 2.4), 0.5, glow('#ff4040'), seg=6, rings=4, glow=True)
    p.sweep([(4.6, -3.0, 2.6), (5.6, -7.0, 3.0)], 0.12, metal('#c0c4cc'), seg=4)
    p.sphere((5.6, -7.2, 3.0), 0.35, glow('#ff4040'), seg=6, rings=4, glow=True)
    return m


# ------------------------------------------------------------------ face

def sunglasses():
    m = Model('sunglasses')
    p = m.part('glasses', (0, -4, -4))
    frame = metal('#c8a858')
    lens = wingpaint(lambda u, v, s, w, h: (np.ones((h, w, 3)) * (rgb('#141a2a') * (1 - v[..., None]) + rgb('#3a2a5a') * v[..., None])
                                            + 0.6 * np.exp(-((u - v * 0.8 - 0.1) ** 2) / 0.003)[..., None],
                                            (((u - 0.5) ** 2 / 0.25 + (v - 0.45) ** 2 / 0.22) < 1).astype(float)))
    for s in (-1, 1):
        c = np.array([s * 2.05, -0.3, -0.55])
        rim = [c + np.array([s * 1.6 * math.cos(a) * (1.05 if math.sin(a) > 0 else 1), 1.25 * math.sin(a) + (0.25 if math.sin(a) > 0 else 0), 0]) for a in np.linspace(0, 2 * math.pi, 22)]
        p.sweep(rim, 0.17, frame, seg=5)
        p.card(c + np.array([-1.65, -1.3, 0.05]), (3.3, 0, 0), (0, 2.9, 0), lens, normal=(0, 0, -1), key='lens')
        p.sweep([(s * 3.65, -0.9, -0.4), (s * 4.25, -0.9, 0.2), (s * 4.3, -0.9, 3.8), (s * 4.2, 0.1, 4.3)], 0.14, frame, seg=4)
    p.sweep([(-0.45, -0.9, -0.55), (0, -1.25, -0.6), (0.45, -0.9, -0.55)], 0.15, frame, seg=4)
    return m


def mask():
    m = Model('mask')
    p = m.part('mask', (0, -4, -4))
    cloth = fabric('#141418', grad=0.1, n=0.08)
    # band around the eyes, hugging the head
    p.revolve([(4.55, -1.9), (4.6, -0.6), (4.55, 0.6)], cloth, seg=32, sq=6, a0=0, a1=360, center=(0, 4))
    def holes(u, v, s, w, h):
        a = ~((((u - 0.3) ** 2 / 0.012 + (v - 0.5) ** 2 / 0.12) < 1) | (((u - 0.7) ** 2 / 0.012 + (v - 0.5) ** 2 / 0.12) < 1))
        return np.ones((h, w, 3)) * rgb('#18181e'), a.astype(float)
    p.card((-4.62, -1.95, -0.66), (9.24, 0, 0), (0, 2.6, 0), wingpaint(holes), normal=(0, 0, -1))
    knot = p.part('knot', (0, -0.6, 8.6))
    knot.sphere((0, 0, 0), 0.6, cloth, seg=8, rings=5)
    for s in (-1, 1):
        tail = knot.part('tail', (s * 0.3, 0, 0.2), (30, s * 12, 0), anim='flutter')
        tail.card((-0.5, 0, 0), (1.0, 0, 0), (s * 0.4, 3.0, 1.8), cloth, bend=0.4, normal=(0, -0.5, 1))
        t2 = tail.part('tail2', (s * 0.4, 3.0, 1.8), (20, 0, 0), anim='flutter')
        t2.card((-0.5, 0, 0), (1.0, 0, 0), (s * 0.3, 2.6, 1.9), cloth, normal=(0, -0.5, 1))
    return m


def monocle():
    m = Model('monocle')
    p = m.part('mono', (0, -4, -4))
    gold = metal('#e0b440')
    c = np.array([-2.0, -0.6, -0.55])
    ring = [c + np.array([1.55 * math.cos(a), 1.55 * math.sin(a), 0]) for a in np.linspace(0, 2 * math.pi, 24)]
    p.sweep(ring, 0.24, gold, seg=6)
    glass = wingpaint(lambda u, v, s, w, h: (np.ones((h, w, 3)) * rgb('#d8f0ff') + 0.4 * np.exp(-((u - 0.3) ** 2 + (v - 0.3) ** 2) / 0.01)[..., None],
                                             np.where(((u - 0.5) ** 2 + (v - 0.5) ** 2) < 0.25, 0.35, 0.0)))
    p.card(c + np.array([-1.55, -1.55, 0.02]), (3.1, 0, 0), (0, 3.1, 0), glass, glow=True, normal=(0, 0, -1))
    chain = [c + np.array([0, 1.6, 0])]
    for i in range(1, 9):
        t = i / 8
        chain.append(np.array([-2.0 + t * -1.6, 1.0 + math.sin(t * math.pi) * 3.2 + t * 2.0, -0.55 + t * 0.5]))
    p.sweep(chain, 0.09, gold, seg=4)
    return m


def glasses3d():
    m = Model('3d_glasses')
    p = m.part('glasses', (0, -4, -4))
    white = mat('#f4f4f2', n=0.02)
    p.box((-4.3, -2.1, -0.75), (4.3, -1.5, -0.3), white)
    p.box((-4.3, 0.9, -0.75), (4.3, 1.5, -0.3), white)
    p.box((-4.3, -2.1, -0.75), (-3.8, 1.5, -0.3), white)
    p.box((3.8, -2.1, -0.75), (4.3, 1.5, -0.3), white)
    p.box((-0.6, -2.1, -0.75), (0.6, 1.5, -0.3), white)
    for s, col in ((-1, '#ff2a3a'), (1, '#20d8ff')):
        x0 = -3.8 if s < 0 else 0.6
        p.card((x0, -1.5, -0.5), (3.2, 0, 0), (0, 2.4, 0), wingpaint(lambda u, v, sd, w, h, col=col: (np.ones((h, w, 3)) * rgb(col) + 0.3 * np.exp(-((u - v) ** 2) / 0.01)[..., None], np.full((h, w), 0.7))),
               glow=True, normal=(0, 0, -1))
    for s in (-1, 1):
        p.box((s * 4.3 - (0.3 if s > 0 else 0), -1.9, -0.6), (s * 4.3 + (0.3 if s < 0 else 0) if s < 0 else s * 4.3 + 0.0001, -1.5, 4.0), white)
    return m


def clown_nose():
    m = Model('clown_nose')
    p = m.part('nose', (0, -2.6, -4))
    p.sphere((0, 0, -1.0), 1.25, mat('#e8141c', n=0.03, grad=0.4, spec=0.6), seg=16, rings=10)
    p.sphere((-0.45, -0.5, -1.95), 0.3, solid('#ffffff'), seg=6, rings=4, glow=True)
    return m


def halo():
    m = Model('halo')
    p = m.part('halo', (0, -11.5, 0), anim='halo')
    ring = [(5.0 * math.cos(a), 0, 5.0 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 41)]
    p.sweep(ring, 0.55, metal('#ffd860', band=0.5), seg=10)
    p.sweep(ring, 0.95, glow('#ffe890', '#fffbe0', falloff=1.0), seg=10, glow=True)
    for i in range(8):
        a = i * 2 * math.pi / 8
        p.sphere((5.0 * math.cos(a), -0.1, 5.0 * math.sin(a)), 0.4, gem('#ffffff'), seg=6, rings=4, key='pearl')
    return m


ALL = [crown, top_hat, witch_hat, cowboy_hat, beanie, santa_hat, party_hat, wizard_hat, pirate_hat, viking_helmet, chef_hat,
       propeller_cap, headphones, flower_crown, lambda: ears('cat_ears', '#f4a8b8', '#3a3a42', tall=4.4, wide=3.2, fur_col2='#55555f'), bunny_ears, devil_horns,
       fedora, grad_cap, frog_hat, mushroom_cap, astronaut,
       sunglasses, mask, monocle, glasses3d, clown_nose, halo]
