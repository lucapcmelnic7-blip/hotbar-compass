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
