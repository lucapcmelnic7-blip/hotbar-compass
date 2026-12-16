"""Wings, Essential-style: thin pixel panels and box bones. Same joints as before (shoulder + elbow parts)."""
import math
import numpy as np
from pix import *
from kit import rgb

ARM1, ARM2 = 7.0, 8.0
SH_ANG, EL_ANG = 38.0, -28.0


def rz(deg, v):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    return np.array([v[0] * c - v[1] * s, v[0] * s + v[1] * c, v[2]])


def frames(m, side):
    tag = '_r' if side < 0 else '_l'
    sa, ea = -side * SH_ANG, -side * EL_ANG
    sh = m.part('shoulder' + tag, (side * 1.5, 2.5, 2.6), (0, 0, sa), anim='wingShoulder')
    el = sh.part('elbow' + tag, (side * ARM1, 0, 0), (0, 0, ea), anim='wingElbow')
    return sh, el, sa, sa + ea


def bone(part, a, b, w, paint, tint=0, glow=False):
    """A box from point a to point b (both in part space), w thick."""
    a, b = np.array(a, float), np.array(b, float)
    d = b - a
    L = float(np.linalg.norm(d))
    ang = math.degrees(math.atan2(d[1], d[0]))
    q = part.part('', tuple(a), (0, 0, ang))
    q.box((0, -w / 2, -w / 2), (L, w / 2, w / 2), paint, tint=tint, glow=glow)
    return q


def panel(part, side, start, length, down_ang, frame_ang, width, paint, z, tint=0, glow=False, key=None, density=1):
    """A flat feather panel hanging from `start` along the arm: width along the arm, length downward at down_ang."""
    d = rz(-frame_ang, np.array([side * math.sin(math.radians(down_ang)), math.cos(math.radians(down_ang)), 0]))
    along = np.array([side * 1.0, 0, 0])
    o = np.array(start, float) + np.array([0, 0, z])
    if side < 0:
        o = o + along * width
        along = -along
    part.card(o, along * width, d * length, paint, normal=(0, 0, 1), tint=tint, glow=glow, key=key, density=density)


def feathered(name, tints, glow_tips=None):
    m = model(name, 'body', tints=tints)
    f_main = feathers(0, 0, '#ffffff', '#e6e6e6', '#b4b4b4', tip='#d2d2d2')
    f_light = feathers(0, 0, '#ffffff', '#f2f2f2', '#c8c8c8')
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        bone(sh, (0, 0, 0), (side * ARM1, 0, 0), 1.5, gray(), tint=1)
        bone(el, (0, 0, 0), (side * ARM2, 0, 0), 1.25, gray(), tint=1)
        # secondaries + coverts under the upper arm
        panel(sh, side, (0, 0.5, 0), 8, 8, sa, ARM1, f_main, 0.05, tint=1, key='sec')
        panel(sh, side, (0, 0.5, 0), 3.5, 8, sa, ARM1, f_light, 0.15, tint=1, key='cov')
        # primaries: four fanned panels from the forearm
        for i in range(5):
            t = i / 4
            L = 10 + 3.5 * math.sin(t * math.pi * 0.8)
            ang = 12 + 46 * t
            panel(el, side, (side * (ARM2 * (0.0 + 0.62 * t)), 0.4, 0), L, ang, ea, 4.5, f_main, 0.05 + 0.03 * i, tint=1, key=('pri', i))
            if glow_tips:
                panel(el, side, (side * (ARM2 * (0.0 + 0.62 * t)), 0.4, 0), L, ang, ea, 4.5, glow_tips, 0.07 + 0.03 * i, tint=2, glow=True, key=('gl', i))
        panel(el, side, (0, 0.4, 0), 3.5, 20, ea, ARM2 * 0.8, f_light, 0.2, tint=1, key='cov2')
    return m


def tips_only():
    def p(w, h, seed):
        o = np.zeros((h, w, 4), np.float32)
        for y in range(int(h * 0.65), h):
            for x in range(w):
                if (x % 3) == 1 or y >= h - 2:
                    o[y, x, :3] = 1
                    o[y, x, 3] = 1
        return o
    return p


def membrane_pixels():
    def p(w, h, seed):
        o = gray(rim=False)(w, h, seed)
        y, x = np.mgrid[0:h, 0:w]
        veins = ((x * 2 + y) % 7 == 0)
        o[veins, :3] *= 0.6
        # scalloped free edge (u = 1 side)
        o[(x >= w - 1) & (y % 3 != 1), 3] = 0
        return o
    return p


def membrane_wing(name, tints, fingers=4, span=9.0, glow=False):
    m = model(name, 'body', tints=tints)
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        bone(sh, (0, 0, 0), (side * ARM1, 0, 0), 1.5, gray(), tint=1)
        bone(el, (0, 0, 0), (side * ARM2, 0, 0), 1.2, gray(), tint=1)
        W = np.array([side * ARM2, 0, 0])
        bone(el, W, W + rz(-ea, np.array([side * 0.6, -2, 0])), 0.8, px('#e8dcc8'))
        tips = []
        for f in range(fingers):
            ang = 25 + f * (125 / max(1, fingers - 1))
            dl = rz(-ea, np.array([side * math.sin(math.radians(ang)), -math.cos(math.radians(ang)), 0]))
            tip = W + dl * span * (1 - 0.1 * f)
            bone(el, W, tip, 0.75, gray(), tint=1)
            tips.append(tip)
        reg = m.atlas.region(membrane_pixels(), 12, 12, key='mem')
        for f in range(fingers - 1):
            el.quad([W, tips[f], tips[f + 1], tips[f + 1]], reg, [np.array([0, 0, 1.0])] * 4, tint=2, glow=glow)
        el.quad([np.zeros(3), W, tips[-1], rz(-ea, np.array([side * 1.5, 6.5, 0]))], reg, [np.array([0, 0, 1.0])] * 4, tint=2, glow=glow)
        E = np.array([side * ARM1, 0, 0])
        reg2 = m.atlas.region(membrane_pixels(), 8, 8, key='mem2')
        sh.quad([np.zeros(3), E, E + rz(-sa, np.array([side * 2.0, 6, 0])), rz(-sa, np.array([side * 0.6, 7, 0]))], reg2, [np.array([0, 0, 1.0])] * 4, tint=2, glow=glow)
    return m


def insect(name, tints, rows, glow=False):
    """Butterfly-like: a forewing and a hindwing per side, pixel art."""
    m = model(name, 'body', tints=tints)
    fore = art(rows[0], rows[2])
    hind = art(rows[1], rows[2])
    for side in (-1, 1):
        tag = '_r' if side < 0 else '_l'
        w = m.part('wing' + tag, (side * 0.6, 3.2, 2.4), anim='wingButterfly')
        fx = 14 if side > 0 else -14
        w.card((0, -10, 0), (fx, 0, 0), (0, 10, 0), fore, glow=glow, normal=(0, 0, 1), key='fore', tint=0)
        w.card((0, 0, 0.05), (fx * 0.75, 0, 0), (0, 8.5, 0), hind, glow=glow, normal=(0, 0, 1), key='hind', tint=0)
    return m


MORPHO = (
    ["......KK..",
     "....KKBBK.",
     "..KKBBLLBK",
     ".KBBLLLLBK",
     "KBBLLLLBBK",
     "KBBBBBBBK.",
     ".KKKKKKK.."],
    ["KKKKKK.",
     "KBBLLBK",
     "KBLLLBK",
     ".KBBBK.",
     "..KBK..",
     "...K..."],
    {'K': '#0c0c1c', 'B': '#1a5aff', 'L': '#7ae0ff', '.': None})

FAIRY = (
    ["......WW..",
     "....WPPPW.",
     "..WPPCCPPW",
     ".WPCCCCCPW",
     "WPPCCCCPPW",
     "WPPPPPPPW.",
     ".WWWWWWW.."],
    ["WWWWWW.",
     "WPPCCPW",
     "WPCCCPW",
     ".WPPPW.",
     "..WPW..",
     "...W..."],
    {'W': '#ffffff', 'P': '#ff9ae0', 'C': '#9af0ff', '.': None})


def crystal_wings():
    m = model('crystal_wings', 'body', tints=['#7ae8ff', '#e8f6ff'])
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        bone(sh, (0, 0, 0), (side * ARM1, 0, 0), 1.2, metal('#ffffff'), tint=2)
        bone(el, (0, 0, 0), (side * ARM2, 0, 0), 1.0, metal('#ffffff'), tint=2)
        for part, along, fa, n, a0, a1, L0, L1 in ((sh, ARM1, sa, 3, 6, 18, 6, 7.5), (el, ARM2, ea, 4, 22, 80, 8, 11)):
            for i in range(n):
                t = (i + 0.5) / n
                d = rz(-fa, np.array([side * math.sin(math.radians(a0 + (a1 - a0) * t)), math.cos(math.radians(a0 + (a1 - a0) * t)), 0]))
                b = np.array([side * along * t, 0.3, 0.1])
                bone(part, b, b + d * (L0 + (L1 - L0) * t), 1.25, glowpx('#ffffff', '#b8d8e8'), tint=1, glow=True)
    return m


def mech_wings():
    m = model('mech_wings', 'body', tints=['#8a929e', '#3ab0ff'])
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        bone(sh, (0, 0, 0), (side * ARM1, 0, 0), 1.75, metal('#ffffff'), tint=1)
        bone(el, (0, 0, 0), (side * ARM2, 0, 0), 1.5, metal('#ffffff'), tint=1)
        for part, along, fa, n, a0, a1, L0, L1 in ((sh, ARM1, sa, 3, 8, 18, 6, 7), (el, ARM2, ea, 4, 22, 75, 8, 11)):
            for i in range(n):
                t = (i + 0.5) / n
                d = rz(-fa, np.array([side * math.sin(math.radians(a0 + (a1 - a0) * t)), math.cos(math.radians(a0 + (a1 - a0) * t)), 0]))
                b = np.array([side * along * t, 0.3, 0.05 * i])
                q = bone(part, b, b + d * (L0 + (L1 - L0) * t), 1.6, metal('#ffffff'), tint=1)
                bone(part, b + np.array([0, 0, 0.85]), b + d * (L0 + (L1 - L0) * t) * 0.85 + np.array([0, 0, 0.85]), 0.4, glowpx('#ffffff'), tint=2, glow=True)
    return m


ALL = [
    lambda: feathered('angel_wings', ['#fbf8f0', '#ffe9a0']),
    lambda: membrane_wing('demon_wings', ['#2a0c10', '#6a0a18']),
    lambda: membrane_wing('dragon_wings', ['#2c5a3a', '#3a8a6a'], fingers=5, span=10),
    lambda: insect('butterfly_wings', None, MORPHO),
    lambda: feathered('phoenix_wings', ['#ff6a1a', '#ffe060'], glow_tips=tips_only()),
    lambda: insect('fairy_wings', None, FAIRY, glow=True),
    mech_wings,
    crystal_wings,
    lambda: feathered('shadow_wings', ['#2a2034', '#b060ff'], glow_tips=tips_only()),
    lambda: membrane_wing('ender_wings', ['#120c18', '#3a1a5a'], glow=False),
]


# ---------------------------------------------------------------------------------------------
# Essential-style feather wings: ONE hand-laid pixel sprite per wing (coverts, secondaries, primaries),
# cut in two at the elbow so the wing can still bend and flap. Flat and crisp, like a Minecraft item.

SW, SH = 28, 32   # sprite size: u = along the arm (0 = at the back), v = down
CUT = 12          # inner part (shoulder) is columns 0..11, outer (forearm) 12..27
ARCH = 20         # where the wing's top edge peaks


def wing_top(x):
    """Top edge: rises from the shoulder to a peak, then rolls down to the leading tip."""
    if x <= ARCH:
        return int(round(6 * (1 - x / ARCH) ** 1.6))
    return int(round((x - ARCH) * 0.9))


def wing_sprite(pal, glow=False):
    """The left wing as RGBA (SH x SW). pal: outline, white, light, mid, dark. glow=True: only the glowing primary tips."""
    O, Wt, Lt, Md, Dk = (np.array(rgb(pal[k]), np.float32) for k in ('O', 'W', 'L', 'M', 'D'))
    col = np.zeros((SH, SW, 3), np.float32)
    a = np.zeros((SH, SW), bool)
    g = np.zeros((SH, SW), bool)

    def put(x, y, c, glowy=False):
        if 0 <= x < SW and 0 <= y < SH:
            col[y, x] = c
            a[y, x] = True
            if glowy:
                g[y, x] = True

    def feather(x0, y0, length, face, edge, slant=0.0, tipglow=0):
        """3 wide, pointed tip; slant = sideways shift per row (primaries sweep outward)."""
        for y in range(length):
            sx = x0 + int(y * slant)
            for dx in range(3):
                if y == length - 1 and dx != 1:
                    continue
                c = edge if dx == 2 or y >= length - 2 else face
                put(sx + dx, y0 + y, c, y >= length - tipglow)

    # back layer: flight feathers. Secondaries near the body, primaries longer and swept toward the tip.
    for x0 in range(0, SW - 2, 3):
        t = x0 / (SW - 3)
        if x0 < CUT:
            length, slant = int(round(10 + 5 * t)), 0.0
        else:
            length, slant = int(round(13 + 9 * t ** 1.3)), 0.0
        feather(x0, wing_top(x0) + 3, length, Md, Dk, slant, tipglow=5)
    # middle layer: greater coverts, offset so the rows interlock
    for x0 in range(1, SW - 3, 3):
        t = x0 / (SW - 3)
        feather(x0, wing_top(x0) + 2, int(round(7 + 2 * t)), Lt, Md)
    # front layer: small coverts along the arm, white
    for x in range(SW):
        ty = wing_top(x)
        for y in range(4):
            if y == 3 and x % 3 != 1:
                continue
            put(x, ty + y, Wt if y < 2 else Lt)
    # the arm edge
    for x in range(SW):
        put(x, wing_top(x), Wt)
    out = np.zeros((SH, SW, 4), np.float32)
    if glow:
        m = g & a
        out[m, :3] = 1
        out[m, 3] = 1
        return out
    # outline all round
    e = np.zeros_like(a)
    e[1:, :] |= a[:-1, :]
    e[:-1, :] |= a[1:, :]
    e[:, 1:] |= a[:, :-1]
    e[:, :-1] |= a[:, 1:]
    e &= ~a
    out[a, :3] = col[a]
    out[a, 3] = 1
    out[e, :3] = O
    out[e, 3] = 1
    return out


def crop_paint(sprite, x0, x1, flip):
    part = sprite[:, x0:x1]
    if flip:
        part = part[:, ::-1]

    def p(w, h, seed):
        H, W = part.shape[:2]
        ys = np.minimum(H - 1, (np.arange(h) * H) // h)
        xs = np.minimum(W - 1, (np.arange(w) * W) // w)
        return part[ys][:, xs].copy()
    return p


def sprite_wing(name, tints, pal, glow_tips=False, glow_all=False):
    m = model(name, 'body', tints=tints)
    spr = wing_sprite(pal)
    tips = wing_sprite(pal, glow=True) if glow_tips else None
    hu = SH / (CUT / ARM1)  # sprite height in model units (same pixel size as along the arm)
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        for part, ang, x0, x1, L in ((sh, sa, 0, CUT, ARM1), (el, ea, CUT, SW, ARM2)):
            down = rz(-ang, np.array([0, 1.0, 0]))
            along = np.array([side * 1.0, 0, 0])
            o = np.array([0.0, -2 * hu / SH, 0.0])  # the arch sits a little above the joint line
            o = rz(-ang, o)
            if side < 0:
                o = o + along * L
                eu = -along * L
            else:
                eu = along * L
            flip = side < 0
            for z, nz in ((0.0, 1.0), (-0.01, -1.0)):
                part.card(o + np.array([0, 0, z]), eu, down * hu, crop_paint(spr, x0, x1, flip), normal=(0, 0, nz), tint=1,
                          key=('w', x0, flip, nz), density=(x1 - x0) / L, glow=glow_all)
            if tips is not None:
                part.card(o + np.array([0, 0, 0.03]), eu, down * hu, crop_paint(tips, x0, x1, flip), normal=(0, 0, 1), tint=2,
                          key=('t', x0, flip), density=(x1 - x0) / L, glow=True)
    return m


ANGEL = {'O': '#4e5163', 'W': '#ffffff', 'L': '#e4e7ef', 'M': '#c2c6d4', 'D': '#8e93a8'}
DARK = {'O': '#0c0a10', 'W': '#ffffff', 'L': '#d8d0e6', 'M': '#b0a4c4', 'D': '#7c7090'}

ALL[0] = lambda: sprite_wing('angel_wings', ['#fbf8f0', '#ffe9a0'], ANGEL)
ALL[4] = lambda: sprite_wing('phoenix_wings', ['#ff6a1a', '#ffe060'], ANGEL, glow_tips=True)
ALL[8] = lambda: sprite_wing('shadow_wings', ['#3a2c48', '#b060ff'], DARK, glow_tips=True)


# ---------------------------------------------------------------------------------------------
# Essential-style v2: big wings that sweep up and out, built from separate chunky voxel feathers
# with noisy pixel shading (each feather is a thin box, not a flat picture).

def feather_px(dark=False, tipglow=False):
    """Noisy greys for a feather: lighter near the root, darker at the edges and the tip."""
    def p(w, h, seed):
        rnd = np.random.RandomState(seed)
        o = np.zeros((h, w, 4), np.float32)
        for y in range(h):
            for x in range(w):
                t = x / max(1, w - 1)  # along the feather (root -> tip)
                v = 1.0 - 0.18 * t + rnd.uniform(-0.09, 0.05)
                if y == 0 or y == h - 1:
                    v -= 0.16
                if t > 0.85:
                    v -= 0.1
                if tipglow:
                    v = 1.0 if t > 0.72 else 0.0
                o[y, x, :3] = max(0.0, min(1.0, v))
                o[y, x, 3] = 1.0 if (not tipglow or t > 0.72) else 0.0
        return o
    return p


def flat_feather(part, a, d, length, width, thick, paint, tint=1, glow=False, key=None):
    """A thin box from point a, pointing along unit vector d (in the part's x/y plane)."""
    ang = math.degrees(math.atan2(d[1], d[0]))
    q = part.part('', tuple(a), (0, 0, ang))
    q.box((0, -width / 2, -thick / 2), (length, width / 2, thick / 2), paint, tint=tint, glow=glow, key=key)
    return q


def voxel_wing(name, tints, glow_tips=False, dark=False):
    m = model(name, 'body', tints=tints)
    fp = feather_px(dark)
    gp = feather_px(tipglow=True) if glow_tips else None
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        flat_feather(sh, (0, 0, 0), (side, 0, 0), ARM1, 1.4, 1.2, fp, key='arm1')
        flat_feather(el, (0, 0, 0), (side, 0, 0), ARM2, 1.2, 1.0, fp, key='arm2')
        # (segment, segment length, frame angle, feathers, start angle, end angle, short, long)
        # angle 0 = straight down, 90 = straight out, 150 = up and out
        rows = ((sh, ARM1, sa, 7, 8, 55, 8, 11), (el, ARM2, ea, 10, 60, 150, 12, 19))
        k = 0
        for part, along, fa, n, a0, a1, L0, L1 in rows:
            for i in range(n):
                t = i / (n - 1)
                th = math.radians(a0 + (a1 - a0) * t)
                d = rz(-fa, np.array([side * math.sin(th), math.cos(th), 0]))
                L = L0 + (L1 - L0) * math.sin(t * math.pi * 0.5)
                base = np.array([side * along * (0.08 + 0.9 * t), 0.2, 0.15 + 0.06 * (k % 2)])
                flat_feather(part, base, d, L, 2.6, 0.5, fp, key=('f', k % 3))
                if gp is not None:
                    flat_feather(part, base + np.array([0, 0, 0.02]), d, L * 1.002, 2.65, 0.55, gp, tint=2, glow=True, key=('g', k % 3))
                # short covert on top, the same way
                flat_feather(part, base + np.array([0, -0.2, -0.35]), d, L * 0.5, 2.8, 0.6, fp, key=('c', k % 3))
                k += 1
    return m


ALL[0] = lambda: voxel_wing('angel_wings', ['#f4f4f6', '#ffe9a0'])
ALL[4] = lambda: voxel_wing('phoenix_wings', ['#ff6a1a', '#ffe060'], glow_tips=True)
ALL[8] = lambda: voxel_wing('shadow_wings', ['#3a2c48', '#b060ff'], glow_tips=True)
