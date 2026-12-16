"""Head and face cosmetics, Essential-style: boxes and flat pieces with Minecraft-scale pixel textures.
Head space: head box x -4..4, y -8..0, z -4..4 (front is -z). Parts here use pivot (0,-8,0): y 0 = top of the head, up is negative."""
from pix import *

TOP = (0, -8, 0)


def ring(p, y0, y1, half, thick, paint, tint=0, key=None):
    """A square band around the head (4 boxes)."""
    h, t = half, thick
    p.box((-h, y0, -h), (h, y1, -h + t), paint, tint=tint)
    p.box((-h, y0, h - t), (h, y1, h), paint, tint=tint)
    p.box((-h, y0, -h + t), (-h + t, y1, h - t), paint, tint=tint)
    p.box((h - t, y0, -h + t), (h, y1, h - t), paint, tint=tint)


def crown():
    m = model('crown', tints=['#f5c33b', '#d42a3a'])
    p = m.part('crown', TOP)
    gold = gray()
    ring(p, -2, 0.5, 4.5, 0.75, gold, tint=1)
    for cx in (-1, 0, 1):
        for cz in (-1, 0, 1):
            if cx == 0 and cz == 0:
                continue
            corner = cx != 0 and cz != 0
            tall = 3 if corner else 2
            x = cx * 3.75
            z = cz * 3.75
            p.box((x - 0.75 if cx >= 0 else x - 0.75, -2 - tall, z - 0.75), (x + 0.75, -2, z + 0.75), gold, tint=1)
    # gems on each side
    for x, z, w, d in ((-1, -4.75, 2, 0.5), (-1, 4.25, 2, 0.5), (-4.75, -1, 0.5, 2), (4.25, -1, 0.5, 2)):
        p.box((x, -1.5, z), (x + w, -0.0, z + d), gray(rim=False), tint=2)
    p.box((-3.75, -1.25, -3.75), (3.75, -0.5, 3.75), px('#8a1424'))  # velvet inside
    return m


def top_hat():
    m = model('top_hat', tints=['#26262e', '#b0202a'])
    p = m.part('hat', TOP)
    p.box((-5.5, -0.75, -5.5), (5.5, 0, 5.5), gray(), tint=1)
    p.box((-3.75, -7, -3.75), (3.75, -0.75, 3.75), gray(), tint=1)
    ring(p, -2.25, -0.75, 3.85, 0.1, gray(rim=False), tint=2)
    p.box((-4.0, -2.25, -4.0), (-2.5, -0.75, -3.85), gray(rim=False), tint=2)
    return m


def witch_hat():
    m = model('witch_hat', tints=['#3b2457', '#d08a24'])
    p = m.part('hat', TOP)
    p.box((-6, -0.75, -6), (6, 0, 6), gray(), tint=1)
    p.box((-3.75, -3, -3.75), (3.75, -0.75, 3.75), gray(), tint=1)
    ring(p, -2, -0.75, 3.85, 0.1, gray(rim=False), tint=2)
    p.box((-0.75, -2, -3.95), (0.75, -0.75, -3.86), solid('#f0d050'))
    a = p.part('tip1', (0, -3, 0.25), (-6, 0, 0))
    a.box((-2.75, -2.5, -2.75), (2.75, 0, 2.75), gray(), tint=1)
    b = a.part('tip2', (0, -2.5, 0.25), (-12, 0, 0), anim='tassel')
    b.box((-1.75, -2.5, -1.75), (1.75, 0, 1.75), gray(), tint=1)
    c = b.part('tip3', (0, -2.5, 0.25), (-30, 0, 0))
    c.box((-0.75, -2, -0.75), (0.75, 0, 0.75), gray(), tint=1)
    return m


def cowboy_hat():
    m = model('cowboy_hat', tints=['#8a5a32', '#3a2414'])
    p = m.part('hat', TOP)
    p.box((-4.5, -0.75, -6), (4.5, 0, 6), gray(), tint=1)
    for s in (-1, 1):
        side = p.part('', (s * 4.5, 0, 0), (0, 0, -s * 30))
        side.box((0 if s > 0 else -2.5, -0.75, -5), (2.5 if s > 0 else 0, 0, 5), gray(), tint=1)
    p.box((-3.75, -3.5, -3.75), (3.75, -0.75, 3.75), gray(), tint=1)
    p.box((-3.25, -4.25, -3.25), (-0.25, -3.5, 3.25), gray(), tint=1)
    p.box((0.25, -4.25, -3.25), (3.25, -3.5, 3.25), gray(), tint=1)
    ring(p, -1.75, -0.75, 3.85, 0.1, gray(rim=False), tint=2)
    for x in (-2.5, 0, 2.5):
        p.box((x - 0.5, -1.6, -3.95), (x + 0.5, -0.9, -3.86), metal('#c8ccd4'))
    return m


def knit():
    def p(w, h, seed):
        o = gray(rim=False)(w, h, seed)
        y, x = np.mgrid[0:h, 0:w]
        o[(x % 2 == 0), :3] *= 0.88
        return o
    return p


def beanie():
    m = model('beanie', tints=['#c22a2e', '#f2eee6'])
    p = m.part('hat', TOP)
    p.box((-4.25, -3, -4.25), (4.25, 1.5, 4.25), knit(), tint=1)
    p.box((-3.5, -3.75, -3.5), (3.5, -3, 3.5), knit(), tint=1)
    ring(p, 0, 2, 4.5, 0.5, knit(), tint=1)
    pom = p.part('pom', (0, -3.75, 0), anim='bounce')
    pom.box((-1.25, -2.5, -1.25), (1.25, 0, 1.25), px('#ffffff', shades=(1, 0.95, 0.9, 0.85)), tint=2)
    return m


def santa_hat():
    m = model('santa_hat', tints=['#c4161c', '#fbfbf8'])
    p = m.part('hat', TOP)
    ring(p, -1.25, 1, 4.6, 0.85, px('#ffffff', shades=(1, 0.95, 0.88, 0.8)), tint=2)
    p.box((-3.9, -3, -3.9), (3.9, -1.25, 3.9), gray(), tint=1)
    a = p.part('t1', (0, -3, 0), (0, 0, 8))
    a.box((-3, -2, -3), (3, 0, 3), gray(), tint=1)
    b = a.part('t2', (0.5, -2, 0), (0, 0, 18), anim='tassel')
    b.box((-2, -2, -2), (2, 0, 2), gray(), tint=1)
    c = b.part('t3', (0.5, -2, 0), (0, 0, 40))
    c.box((-1, -2, -1), (1, 0, 1), gray(), tint=1)
    c.box((-1.25, -3.5, -1.25), (1.25, -1.5, 1.25), px('#ffffff', shades=(1, 0.95, 0.88, 0.8)), tint=2)
    return m


def party_hat():
    m = model('party_hat', tints=['#3cc0f0', '#f04898'])
    p = m.part('hat', TOP, (-6, 0, 8))
    pat = stripes(['#ffffff', '#ffffff', '#c8c8c8'], horizontal=False)
    for i, (h, y0) in enumerate(((3, 0), (2.25, -1.75), (1.5, -3.5), (0.75, -5.25))):
        p.box((-h, y0 - 1.75, -h), (h, y0, h), gray() if i % 2 == 0 else gray(), tint=1 if i % 2 == 0 else 2)
    top = p.part('pom', (0, -7, 0), anim='bounce')
    for i, col in enumerate(['#ff4a6a', '#ffd23a', '#4ad0ff', '#6aff7a']):
        a = math.radians(i * 90 + 45)
        top.box((math.cos(a) * 0.6 - 0.25, -1.75, math.sin(a) * 0.6 - 0.25), (math.cos(a) * 0.6 + 0.25, 0, math.sin(a) * 0.6 + 0.25), solid(col))
    return m


def wizard_hat():
    m = model('wizard_hat', tints=['#24348a', '#e8c040'])
    p = m.part('hat', TOP)
    def starry(w, h, seed):
        o = gray()(w, h, seed)
        rnd = np.random.RandomState(seed)
        for _ in range(max(1, w * h // 10)):
            o[rnd.randint(h), rnd.randint(w), :3] = 2.0  # becomes accent-bright after tint (clamped)
        return np.clip(o, 0, 1)
    p.box((-5.5, -0.75, -5.5), (5.5, 0, 5.5), gray(), tint=1)
    p.box((-3.75, -3, -3.75), (3.75, -0.75, 3.75), starry, tint=1)
    ring(p, -1.75, -0.75, 3.85, 0.1, gray(rim=False), tint=2)
    a = p.part('c1', (0, -3, 0), (-10, 0, 0))
    a.box((-2.75, -3, -2.75), (2.75, 0, 2.75), starry, tint=1)
    b = a.part('c2', (0, -3, 0.25), (-20, 0, 0))
    b.box((-1.75, -3, -1.75), (1.75, 0, 1.75), starry, tint=1)
    c = b.part('c3', (0, -3, 0.25), (-30, 0, 0), anim='tassel')
    c.box((-0.75, -2.5, -0.75), (0.75, 0, 0.75), starry, tint=1)
    c.box((-0.5, -3.25, -0.5), (0.5, -2.5, 0.5), solid('#ffe680'), glow=True)
    return m


SKULL = [" WWWW ", "WBWWBW", "WWWWWW", " WWWW ", " W WW "]


def pirate_hat():
    m = model('pirate_hat', tints=['#1e1a18', '#d8a830'])
    p = m.part('hat', TOP)
    p.box((-3.9, -3, -3.9), (3.9, 0, 3.9), gray(), tint=1)
    for ang in (0, 120, 240):
        f = p.part('', (0, 0, 0), (0, ang, 0))
        flap = f.part('', (0, 0, -4.4), (55, 0, 0))
        flap.box((-5, -3.5, -0.5), (5, 0, 0), gray(), tint=1)
        flap.box((-5, -3.75, -0.55), (5, -3.5, 0.05), gray(rim=False), tint=2)
        if ang == 0:
            flap.card((-1.5, -3.2, -0.6), (3, 0, 0), (0, 2.5, 0), art(SKULL, {'W': '#f2ecdc', 'B': '#141210'}), normal=(0, 0, -1), density=2)
    return m


def viking_helmet():
    m = model('viking_helmet', tints=['#9aa0aa', '#c08a3a'])
    p = m.part('helm', TOP)
    ring(p, -1, 3, 4.5, 0.6, metal('#ffffff'), tint=1)
    p.box((-4.5, -1.75, -4.5), (4.5, -1, 4.5), metal('#ffffff'), tint=1)
    p.box((-3.5, -2.75, -3.5), (3.5, -1.75, 3.5), metal('#ffffff'), tint=1)
    p.box((-2, -3.25, -2), (2, -2.75, 2), metal('#ffffff'), tint=1)
    ring(p, 2, 3.25, 4.65, 0.6, metal('#ffffff'), tint=2)
    p.box((-0.75, -2.9, -0.5 - 4.6), (0.75, 0, -4.2), metal('#ffffff'), tint=2)
    p.box((-0.6, 3, -4.75), (0.6, 7, -4.4), metal('#ffffff'), tint=1)
    horn = px('#efe4c8', shades=(1.08, 1.0, 0.9, 0.82))
    for s in (-1, 1):
        h1 = p.part('', (s * 4.5, 0.5, 0), (0, 0, -s * 15))
        h1.box((0 if s > 0 else -2.5, -1.25, -1.25), (2.5 if s > 0 else 0, 1.25, 1.25), horn)
        h2 = h1.part('', (s * 2.5, 0, 0), (0, 0, -s * 45))
        h2.box((0 if s > 0 else -2, -1, -1), (2 if s > 0 else 0, 1, 1), horn)
        h3 = h2.part('', (s * 2, 0, 0), (0, 0, -s * 35))
        h3.box((0 if s > 0 else -2, -0.75, -0.75), (2 if s > 0 else 0, 0.75, 0.75), horn)
        h4 = h3.part('', (s * 2, 0, 0), (0, 0, -s * 25))
        h4.box((0 if s > 0 else -1.5, -0.4, -0.4), (1.5 if s > 0 else 0, 0.4, 0.4), px('#fff6e0'))
    return m


def chef_hat():
    m = model('chef_hat', tints=['#fbfbf8', '#e6e6e0'])
    p = m.part('hat', TOP)
    ring(p, -2, 1.5, 4.4, 0.5, gray(), tint=2)
    p.box((-4.6, -6, -4.6), (4.6, -2, 4.6), gray(), tint=1)
    p.box((-5.25, -5.5, -5.25), (5.25, -3, 5.25), gray(), tint=1)
    p.box((-4, -6.75, -4), (4, -6, 4), gray(), tint=1)
    return m


def propeller_cap():
    m = model('propeller_cap')
    p = m.part('cap', TOP)
    cols = ['#e83030', '#f0c020', '#3070e0', '#30b050']
    for i, (x0, z0) in enumerate(((-4.4, -4.4), (0, -4.4), (0, 0), (-4.4, 0))):
        p.box((x0, -2, z0), (x0 + 4.4, 1, z0 + 4.4), px(cols[i]))
    p.box((-3, -2.75, -3), (3, -2, 3), px('#e83030'))
    p.box((-3.5, 0.25, -7), (3.5, 1, -4.4), px('#e83030'))
    p.box((-0.5, -4, -0.5), (0.5, -2.75, 0.5), metal('#d0d0d8'))
    prop = p.part('prop', (0, -4, 0), anim='spin')
    for i, col in enumerate(['#e83030', '#f0c020', '#3070e0']):
        a = prop.part('', (0, 0, 0), (0, i * 120, 8))
        a.box((0.5, -0.25, -0.75), (4.5, 0, 0.75), px(col))
    return m


def headphones():
    m = model('headphones', tints=['#5a5f70', '#38e0ff'])
    p = m.part('hp', (0, -4, 0))
    band = gray()
    p.box((-4.25, -4.75, -0.75), (4.25, -4.25, 0.75), band, tint=1)
    for s in (-1, 1):
        a = p.part('', (s * 4.25, -4.5, 0), (0, 0, s * 35))
        a.box((0 if s > 0 else -0.5, 0, -0.75), (0.5 if s > 0 else 0, 3, 0.75), band, tint=1)
        cup = p.part('', (s * 4.5, 0.5, 0))
        cup.box((0 if s > 0 else -1.5, -2, -2), (1.5 if s > 0 else 0, 2, 2), band, tint=1)
        cup.box((1.5 if s > 0 else -1.75, -1.25, -1.25), (1.75 if s > 0 else -1.5, 1.25, 1.25), glowpx('#ffffff'), tint=2, glow=True)
    return m


def flower_crown():
    m = model('flower_crown')
    p = m.part('fc', TOP)
    ring(p, -0.5, 0.75, 4.5, 0.5, px('#3c7a28'))
    cols = ['#f25c8a', '#ffd24a', '#ffffff', '#b26aff', '#ff8a3a', '#6ac8ff']
    i = 0
    for x in (-3, -1, 1, 3):
        for z in (-4.75, 4.25):
            c = cols[i % len(cols)]; i += 1
            p.box((x - 0.75, -1.5, z), (x + 0.75, 0, z + 0.5), art(["P P", " Y ", "P P"], {'P': c, 'Y': '#ffd030'}))
    for z in (-3, -1, 1, 3):
        for x in (-4.75, 4.25):
            c = cols[i % len(cols)]; i += 1
            p.box((x, -1.5, z - 0.75), (x + 0.5, 0, z + 0.75), art(["P P", " Y ", "P P"], {'P': c, 'Y': '#ffd030'}))
    return m


def cat_ears():
    m = model('cat_ears', tints=['#3a3a42', '#f4a8b8'])
    p = m.part('ears', TOP)
    for s in (-1, 1):
        e = p.part('ear_l' if s > 0 else 'ear_r', (s * 2.5, 0, 0.5), (0, 0, -s * 10), anim='ear')
        e.box((-2, -1, -0.5), (2, 0, 0.5), gray(), tint=1)
        e.box((-1.5, -2, -0.5), (1.5, -1, 0.5), gray(), tint=1)
        e.box((-1, -3, -0.5), (1, -2, 0.5), gray(), tint=1)
        e.box((-0.5, -4, -0.5), (0.5, -3, 0.5), gray(), tint=1)
        e.box((-1, -2.75, -0.6), (1, -0.25, -0.5), gray(rim=False), tint=2)
    return m


def bunny_ears():
    m = model('bunny_ears', tints=['#f4f0ea', '#f4a8b8'])
    p = m.part('ears', TOP)
    for s in (-1, 1):
        e = p.part('ear_l' if s > 0 else 'ear_r', (s * 1.75, 0, 0.5), (-8, 0, s * 8), anim='ear')
        e.box((-1, -4, -0.5), (1, 0, 0.5), gray(), tint=1)
        e.box((-0.5, -3.5, -0.6), (0.5, -0.5, -0.5), gray(rim=False), tint=2)
        tip = e.part('tip', (0, -4, 0), (50 if s < 0 else 0, 0, 0), anim='tassel')
        tip.box((-1, -3, -0.5), (1, 0, 0.5), gray(), tint=1)
        tip.box((-0.5, -2.5, -0.6), (0.5, -0.5, -0.5), gray(rim=False), tint=2)
    return m


def devil_horns():
    m = model('devil_horns', tints=['#b01818', '#ff7030'])
    p = m.part('horns', TOP)
    for s in (-1, 1):
        a = p.part('', (s * 2.5, 0, -1.5), (0, 0, s * 15))
        a.box((-1, -1.5, -1), (1, 0, 1), gray(), tint=1)
        b = a.part('', (0, -1.5, 0), (0, 0, s * 25))
        b.box((-0.75, -1.5, -0.75), (0.75, 0, 0.75), gray(), tint=1)
        c = b.part('', (0, -1.5, 0), (0, 0, s * 30))
        c.box((-0.5, -1.25, -0.5), (0.5, 0, 0.5), gray(), tint=2, glow=True)
    return m


def fedora():
    m = model('fedora', tints=['#4a4038', '#1c1814'])
    p = m.part('hat', TOP)
    p.box((-5.5, -0.75, -5.75), (5.5, 0, 5.25), gray(), tint=1)
    p.box((-3.75, -3, -3.75), (3.75, -0.75, 3.75), gray(), tint=1)
    p.box((-3, -3.75, -3), (-0.5, -3, 3), gray(), tint=1)
    p.box((0.5, -3.75, -3), (3, -3, 3), gray(), tint=1)
    ring(p, -1.75, -0.75, 3.85, 0.1, gray(rim=False), tint=2)
    return m


def grad_cap():
    m = model('grad_cap', tints=['#18181c', '#f0c030'])
    p = m.part('cap', TOP)
    p.box((-4.25, -1.5, -4.25), (4.25, 1.5, 4.25), gray(), tint=1)
    b = p.part('board', (0, -1.5, 0), (0, 45, 0))
    b.box((-5.5, -0.5, -5.5), (5.5, 0, 5.5), gray(), tint=1)
    b.box((-0.5, -0.75, -0.5), (0.5, -0.5, 0.5), gray(), tint=2)
    t = b.part('tassel', (0, -0.6, 0), anim='tasselSwing')
    t.box((0, -0.2, -0.2), (5.5, 0, 0.2), gray(rim=False), tint=2)
    t.box((5.25, 0, -0.5), (6.25, 3, 0.5), gray(), tint=2)
    return m


def frog_hat():
    m = model('frog_hat', tints=['#5cb848', '#ff9aa8'])
    p = m.part('hat', TOP)
    p.box((-4.5, -3, -4.5), (4.5, 2, 4.5), gray(), tint=1)
    eye = art(["WWWW", "WWBB", "WWBB", "WWWW"], {'W': '#fbfbf8', 'B': '#141416'})
    for s in (-1, 1):
        e = p.part('eye', (s * 2.25, -3, -2), anim='bounce')
        e.box((-1.5, -2.5, -1.5), (1.5, 0, 1.5), gray(), tint=1)
        e.box((-1.25, -2.25, -1.6), (1.25, -0.25, -1.5), eye)
        p.box((s * 3.5 - 0.75, 0, -4.6), (s * 3.5 + 0.75, 0.75, -4.5), gray(rim=False), tint=2)
    p.box((-2, 0.5, -4.6), (2, 1, -4.5), solid('#2a5c1e'))
    return m


def mushroom_cap():
    m = model('mushroom_cap', tints=['#d8242a', '#fbf6ee'])
    p = m.part('cap', TOP)
    def dots(w, h, seed):
        o = gray()(w, h, seed)
        rnd = np.random.RandomState(seed + 3)
        for _ in range(max(1, w * h // 14)):
            y, x = rnd.randint(h), rnd.randint(w)
            o[y, x, :3] = 9  # clamps to white-ish after tint; drawn as accent below
        return np.clip(o, 0, 1)
    p.box((-6, -2, -6), (6, 0.5, 6), gray(), tint=1)
    p.box((-5, -3.5, -5), (5, -2, 5), gray(), tint=1)
    p.box((-3.5, -4.5, -3.5), (3.5, -3.5, 3.5), gray(), tint=1)
    for x, y, z in ((-3, -2.6, -5.05), (2, -2.8, -5.05), (-5.05, -2.6, 1), (4.55, -2.8, -2), (0, -4.6, 1), (-2, -3.6, 3), (3, -2.6, 4.55)):
        sx = 0.5 if abs(x) > 4.5 else 1.5
        sz = 0.5 if abs(z) > 4.5 else 1.5
        p.box((x, y, z), (x + sx, y + 1, z + sz), gray(rim=False), tint=2)
    p.box((-6, 0.5, -6), (6, 0.75, 6), px('#e6d2b4'))
    return m


def astronaut():
    m = model('astronaut', tints=['#eceef2', '#ff9a3a'])
    p = m.part('helm', TOP)
    shell = px('#ffffff', shades=(1.0, 0.97, 0.93, 0.88))
    # shell with a window in front (from -4 to 4 wide, 1 to 6 down)
    p.box((-5, -1, -5), (5, 1, -4.5), shell, tint=1)
    p.box((-5, 6, -5), (5, 9, -4.5), shell, tint=1)
    p.box((-5, 1, -5), (-4, 6, -4.5), shell, tint=1)
    p.box((4, 1, -5), (5, 6, -4.5), shell, tint=1)
    p.box((-5, -1, 4.5), (5, 9, 5), shell, tint=1)
    p.box((-5, -1, -4.5), (-4.5, 9, 4.5), shell, tint=1)
    p.box((4.5, -1, -4.5), (5, 9, 4.5), shell, tint=1)
    p.box((-5, -1.5, -5), (5, -1, 5), shell, tint=1)
    p.box((-5.25, 8, -5.25), (5.25, 9.25, 5.25), metal('#b8bcc4'))
    visor = art(["LLLLLLLL", "LMMMMMMM", "MMMMMMMM", "MMMMMDDD", "DDDDDDDD"], {'L': '#ffffff', 'M': '#e0e0e0', 'D': '#bdbdbd'})
    p.box((-4, 1, -4.85), (4, 6, -4.6), visor, tint=2)
    p.box((4.6, -3.5, 2), (5.1, -1.5, 2.5), metal('#c0c4cc'))
    p.box((4.5, -4.25, 1.9), (5.2, -3.5, 2.6), solid('#ff4040'), glow=True)
    return m


# ------------------------------------------------------------------ face (pivot at the front of the eyes)

FACE = (0, -4, -4)


def sunglasses():
    m = model('sunglasses', tints=['#1a1a20', '#c8a858'])
    p = m.part('glasses', FACE)
    lens = art(["DDDD", "DLDD", "DDDD"], {'D': '#ffffff', 'L': '#ffffff'})
    for s in (-1, 1):
        x0 = 0.5 if s > 0 else -3.75
        p.box((x0, -1, -0.6), (x0 + 3.25, 1, -0.35), gray(rim=False), tint=1)
        p.box((x0, -1.4, -0.65), (x0 + 3.25, -1, -0.3), gray(rim=False), tint=2)
        p.box((x0 + 0.5, -0.6, -0.66), (x0 + 1, -0.1, -0.64), solid('#ffffff'))
        p.box((s * 4.0 - (0.4 if s > 0 else 0), -1.3, -0.5), (s * 4.0 + (0 if s > 0 else 0.4), -0.9, 4), gray(rim=False), tint=2)
    p.box((-0.5, -1.2, -0.6), (0.5, -0.7, -0.35), gray(rim=False), tint=2)
    return m


def mask():
    m = model('mask', tints=['#18181e', '#18181e'])
    p = m.part('mask', FACE)
    front = art(["CCCCCCCC", "CEECCEEC", "CCCCCCCC"], {'C': '#ffffff', 'E': None})
    p.card((-4.3, -2, -0.35), (8.6, 0, 0), (0, 2.5, 0), front, tint=1, normal=(0, 0, -1))
    for s in (-1, 1):
        p.box((s * 4.3 - (0.3 if s > 0 else 0), -2, -0.35), (s * 4.3 + (0 if s > 0 else 0.3), 0.5, 8.35), gray(rim=False), tint=1)
    p.box((-4.3, -2, 8.0), (4.3, 0.5, 8.35), gray(rim=False), tint=1)
    knot = p.part('knot', (0, -0.75, 8.35))
    knot.box((-0.75, -0.75, 0), (0.75, 0.75, 0.75), gray(), tint=2)
    for s in (-1, 1):
        t = knot.part('tail', (s * 0.5, 0, 0.5), (25, s * 12, 0), anim='flutter')
        t.box((-0.5, 0, 0), (0.5, 4, 0.25), gray(rim=False), tint=2)
    return m


def monocle():
    m = model('monocle', tints=['#e0b440', '#d8f0ff'])
    p = m.part('mono', FACE)
    x0, y0 = -3.5, -1.5
    p.box((x0, y0, -0.6), (x0 + 3, y0 + 0.5, -0.35), metal('#ffffff'), tint=1)
    p.box((x0, y0 + 2.5, -0.6), (x0 + 3, y0 + 3, -0.35), metal('#ffffff'), tint=1)
    p.box((x0, y0 + 0.5, -0.6), (x0 + 0.5, y0 + 2.5, -0.35), metal('#ffffff'), tint=1)
    p.box((x0 + 2.5, y0 + 0.5, -0.6), (x0 + 3, y0 + 2.5, -0.35), metal('#ffffff'), tint=1)
    p.card((x0 + 0.5, y0 + 0.5, -0.5), (2, 0, 0), (0, 2, 0), solid('#ffffff', 0.4), glow=True, tint=2, normal=(0, 0, -1))
    for i in range(5):
        p.box((x0 + 0.25 - i * 0.2, y0 + 3 + i, -0.5 + i * 0.1), (x0 + 0.5 - i * 0.2, y0 + 4 + i, -0.3 + i * 0.1), metal('#ffffff'), tint=1)
    return m


def glasses3d():
    m = model('3d_glasses')
    p = m.part('glasses', FACE)
    w = px('#f4f4f2', shades=(1, 0.97, 0.94, 0.9))
    p.box((-4.3, -1.75, -0.6), (4.3, -1.25, -0.3), w)
    p.box((-4.3, 1, -0.6), (4.3, 1.5, -0.3), w)
    p.box((-4.3, -1.25, -0.6), (-3.8, 1, -0.3), w)
    p.box((3.8, -1.25, -0.6), (4.3, 1, -0.3), w)
    p.box((-0.5, -1.25, -0.6), (0.5, 1, -0.3), w)
    p.card((-3.8, -1.25, -0.45), (3.3, 0, 0), (0, 2.25, 0), solid('#ff2a3a', 0.75), glow=True, normal=(0, 0, -1))
    p.card((0.5, -1.25, -0.45), (3.3, 0, 0), (0, 2.25, 0), solid('#20d8ff', 0.75), glow=True, normal=(0, 0, -1))
    for s in (-1, 1):
        p.box((s * 4.3 - (0.3 if s > 0 else 0), -1.6, -0.3), (s * 4.3 + (0 if s > 0 else 0.3), -1.2, 4), w)
    return m


def clown_nose():
    m = model('clown_nose', tints=['#e8141c', '#ffffff'])
    p = m.part('nose', (0, -2.5, -4))
    p.box((-1, -1, -1.75), (1, 1, 0), gray(), tint=1)
    p.box((-0.75, -0.75, -1.8), (-0.25, -0.25, -1.75), solid('#ffffff'))
    return m


def halo():
    m = model('halo', tints=['#ffd860', '#fff2b0'])
    p = m.part('halo', (0, -11.5, 0), anim='halo')
    g = glowpx('#ffffff')
    p.box((-3, -0.5, -4), (3, 0.5, -3), g, glow=True, tint=1)
    p.box((-3, -0.5, 3), (3, 0.5, 4), g, glow=True, tint=1)
    p.box((-4, -0.5, -3), (-3, 0.5, 3), g, glow=True, tint=1)
    p.box((3, -0.5, -3), (4, 0.5, 3), g, glow=True, tint=1)
    for x, z in ((-3, -3), (2, -3), (-3, 2), (2, 2)):
        p.box((x, -0.5, z), (x + 1, 0.5, z + 1), g, glow=True, tint=2)
    return m


ALL = [crown, top_hat, witch_hat, cowboy_hat, beanie, santa_hat, party_hat, wizard_hat, pirate_hat, viking_helmet, chef_hat,
       propeller_cap, headphones, flower_crown, cat_ears, bunny_ears, devil_horns, fedora, grad_cap, frog_hat, mushroom_cap,
       astronaut, sunglasses, mask, monocle, glasses3d, clown_nose, halo]
