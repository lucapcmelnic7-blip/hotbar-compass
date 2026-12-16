"""Wings. Each side: a shoulder part (anim wingShoulder) and an elbow part (anim wingElbow) or one flapping part."""
import math
import numpy as np
from kit import *

ARM1, ARM2 = 8.0, 9.0          # upper arm, forearm length
SH_ANG, EL_ANG = 38.0, -28.0   # resting raise of the arm (degrees), for the right wing these are + / -


def rz(deg, v):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    return np.array([v[0] * c - v[1] * s, v[0] * s + v[1] * c, v[2]])


def frames(m, side):
    """Shoulder and elbow parts for one side (side -1 = right wing on -x)."""
    tag = '_r' if side < 0 else '_l'
    sa, ea = -side * SH_ANG, -side * EL_ANG
    sh = m.part('shoulder' + tag, (side * 1.5, 2.5, 2.6), (0, 0, sa), anim='wingShoulder')
    el = sh.part('elbow' + tag, (side * ARM1, 0, 0), (0, 0, ea), anim='wingElbow')
    return sh, el, sa, sa + ea


def body_dir(angle_down_out, side):
    """A body-space direction: 0 = straight down, 90 = straight out sideways."""
    a = math.radians(angle_down_out)
    return np.array([side * math.sin(a), math.cos(a), 0.0])


def feather_card(part, base, dir_body, frame_ang, length, width, paint, z, key, bend=0.25, glow=False):
    d = rz(-frame_ang, dir_body)
    d = d / np.linalg.norm(d)
    w = np.array([-d[1], d[0], 0.0])
    o = np.array(base, float) - w * width / 2 + np.array([0, 0, z])
    part.card(o, d * length, w * width, paint, key=key, bend=bend, normal=(0, 0, 1), glow=glow)


def feathered(name, bone, sec, prim, cov, glow_over=None, n_prim=10, n_sec=8, prim_len=(10.0, 15.5), spots=None):
    m = Model(name, 'body')
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        sh.sweep([(0, 0, 0), (side * ARM1 * 0.5, -0.2, 0.1), (side * ARM1, 0, 0)], [0.9, 0.75, 0.65], bone, seg=8)
        el.sweep([(0, 0, 0), (side * ARM2 * 0.6, 0.1, 0.05), (side * ARM2, 0, 0)], [0.65, 0.5, 0.35], bone, seg=8)
        # secondaries along the upper arm
        for i in range(n_sec):
            t = 0.08 + 0.92 * i / (n_sec - 1)
            L = 6.6 + 2.0 * t
            feather_card(sh, (side * ARM1 * t, 0.2, 0), body_dir(4 + 14 * t, side), sa, L, 2.5, sec, 0.02 * i, ('sec', i % 3))
            if glow_over:
                feather_card(sh, (side * ARM1 * t, 0.2 + L * 0.45, 0), body_dir(4 + 14 * t, side), sa, L * 0.55, 2.3, glow_over, 0.02 * i + 0.01, ('gs', i % 2), glow=True)
        # primaries fanning from the forearm
        for i in range(n_prim):
            t = 0.05 + 0.95 * i / (n_prim - 1)
            L = prim_len[0] + (prim_len[1] - prim_len[0]) * math.sin(t * math.pi * 0.85)
            feather_card(el, (side * ARM2 * t, 0.2, 0), body_dir(22 + 70 * t ** 1.2, side), ea, L, 2.8, prim, 0.03 + 0.025 * i, ('pri', i % 3), bend=0.4)
            if glow_over:
                feather_card(el, (side * ARM2 * t, 0.2, 0) + rz(-ea, body_dir(22 + 70 * t ** 1.2, side)) * L * 0.45, body_dir(22 + 70 * t ** 1.2, side), ea,
                             L * 0.55, 2.4, glow_over, 0.04 + 0.025 * i, ('gp', i % 2), glow=True, bend=0.3)
        # coverts on top (two short rows), and small marginals right on the bone
        for row, (L0, z0, n) in enumerate(((4.8, 0.35, 9), (2.8, 0.55, 11))):
            for i in range(n):
                t = i / (n - 1)
                part, along, fa = (sh, ARM1, sa) if t < 0.5 else (el, ARM2, ea)
                tt = t * 2 if t < 0.5 else (t - 0.5) * 2
                ang = 8 + 25 * t
                feather_card(part, (side * along * min(0.98, tt + 0.04), 0.1, 0), body_dir(ang, side), fa, L0 * (1 - 0.15 * t), 2.2, cov,
                             z0 + 0.015 * i, ('cov', row, i % 2), bend=0.2)
    return m


def membrane_wing(name, bone, skin, claw, glow_veins=None, fingers=4, span=10.0):
    m = Model(name, 'body')
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        sh.sweep([(0, 0, 0), (side * ARM1 * 0.5, -0.4, 0.2), (side * ARM1, 0, 0)], [1.0, 0.8, 0.75], bone, seg=8)
        el.sweep([(0, 0, 0), (side * ARM2 * 0.5, 0.2, 0.1), (side * ARM2, 0, 0)], [0.75, 0.55, 0.5], bone, seg=8)
        W = np.array([side * ARM2, 0, 0])
        # thumb claw
        el.sweep([tuple(W), tuple(W + rz(-ea, np.array([side * 0.6, -1.4, 0.2])))], [0.45, 0.02], claw, seg=6)
        tips = []
        for f in range(fingers):
            ang = 25 + f * (125 / max(1, fingers - 1))  # from out-up round to down
            d = rz(-ea, np.array([side * math.sin(math.radians(ang)) * 0, 0, 0]))
            body = np.array([side * math.cos(math.radians(ang - 45)) * 1.0, math.sin(math.radians(ang - 45)) * 1.0, 0])
            body = np.array([side * math.sin(math.radians(ang)), -math.cos(math.radians(ang)), 0])
            L = span * (1.0 - 0.1 * f)
            dl = rz(-ea, body)
            mid = W + dl * L * 0.55 + rz(-ea, np.array([0, 0.6, 0]))
            tip = W + dl * L
            el.sweep([tuple(W), tuple(mid), tuple(tip)], [0.4, 0.3, 0.06], bone, seg=6, key='finger')
            tips.append(tip)
        # membrane between the fingers
        def scallop(u, v, seed, w, h, skin=skin):
            base = skin(w, h, seed)
            base[..., 3] = (u < 1 - 0.13 * np.sin(v * math.pi) ** 0.7).astype(float)
            return base
        def glowv(u, v, seed, w, h):
            n0 = noise(w, h, 10, 3)
            veins = (np.abs(np.sin((u * 6 + n0 * 2) * math.pi)) < 0.06) | (np.abs(np.sin((v * 4 + n0) * math.pi)) < 0.035)
            o = np.zeros((h, w, 4))
            o[..., :3] = rgb(glow_veins)
            o[..., 3] = (veins & (u < 1 - 0.13 * np.sin(v * math.pi) ** 0.7)).astype(float)
            return o
        mem = scallop
        reg = m.atlas.region(lambda w, h, s: mem(*grid(w, h), s, w, h), 48, 48, key='mem')
        greg = m.atlas.region(lambda w, h, s: glowv(*grid(w, h), s, w, h), 48, 48, key='gmem') if glow_veins else None
        for f in range(fingers - 1):
            el.quad([W + np.array([0, 0, 0.05]), tips[f] + np.array([0, 0, 0.05]), tips[f + 1] + np.array([0, 0, 0.05]), tips[f + 1] + np.array([0, 0, 0.05])],
                    reg, [np.array([0, 0, 1.0])] * 4)
            if greg:
                el.quad([W + np.array([0, 0, 0.12]), tips[f] + np.array([0, 0, 0.12]), tips[f + 1] + np.array([0, 0, 0.12]), tips[f + 1] + np.array([0, 0, 0.12])],
                        greg, [np.array([0, 0, 1.0])] * 4, glow=True)
        # membrane from the last finger back to the elbow
        el.quad([np.array([0, 0, 0.05]), W + np.array([0, 0, 0.05]), tips[-1] + np.array([0, 0, 0.05]), rz(-ea, np.array([side * 1.5, 7.0, 0])) + np.array([0, 0, 0.05])],
                m.atlas.region(lambda w, h, s: scallop(*grid(w, h), s, w, h), 48, 48, key='mem2'), [np.array([0, 0, 1.0])] * 4)
        if greg:
            el.quad([np.array([0, 0, 0.12]), W + np.array([0, 0, 0.12]), tips[-1] + np.array([0, 0, 0.12]), rz(-ea, np.array([side * 1.5, 7.0, 0])) + np.array([0, 0, 0.12])],
                    greg, [np.array([0, 0, 1.0])] * 4, glow=True)
        # inner membrane: shoulder to elbow, down to the back
        down_s = rz(-sa, np.array([side * 0.6, 7.5, 0]))
        down_e = rz(-sa, np.array([side * 1.5, 0, 0])) + rz(-sa, np.array([side * 1.0, 6.5, 0]))
        E = np.array([side * ARM1, 0, 0])
        sh.quad([np.array([0, 0, 0.05]), E + np.array([0, 0, 0.05]), E + down_e + np.array([0, 0, 0.05]), down_s + np.array([0, 0, 0.05])],
                m.atlas.region(lambda w, h, s: skin(w, h, s), 48, 40, key='inner'), [np.array([0, 0, 1.0])] * 4)
        # spikes along the arm
        for i in range(3):
            pt = np.array([side * ARM1 * (0.25 + 0.3 * i), -0.6, 0])
            sh.sweep([tuple(pt), tuple(pt + np.array([side * 0.4, -1.1, 0.1]))], [0.32, 0.02], claw, seg=5, key='spike')
    return m


def insect(name, fore, hind, glow=False, extra=None):
    m = Model(name, 'body')
    for side in (-1, 1):
        tag = '_r' if side < 0 else '_l'
        w = m.part('wing' + tag, (side * 0.6, 3.2, 2.4), (0, 0, 0), anim='wingButterfly')
        # forewing: up and out; hindwing: down and out
        w.card((0, 0, 0), (side * 14.0, -10.0, 0), (side * 3.4, 5.2, 0), fore, glow=glow, normal=(0, 0, 1), key='fore')
        w.card((0, 0.6, 0.05), (side * 9.5, 8.8, 0), (side * 3.6, -3.6, 0), hind, glow=glow, normal=(0, 0, 1), key='hind')
        if extra:
            extra(m, w, side)
    return m


def butterfly_paint(kind):
    def fn(u, v, seed, w, h):
        # wing shape: rounded leaf over the card (u along the long edge)
        shape = ((u - 0.5) ** 2 / 0.25 + (v - 0.5) ** 2 / 0.25) < 1
        shape |= (u < 0.5) & (np.abs(v - 0.5) < 0.5 - 0.0 * u)
        shape = (((u - 0.55) / 0.55) ** 2 + ((v - 0.5) / 0.52) ** 2) < 1
        n0 = noise(w, h, 8, seed)
        if kind == 'monarch':
            col = np.ones((h, w, 3)) * (rgb('#f08a1a') * (0.8 + 0.3 * v)[..., None])
            veins = (np.abs(np.sin((u * 5 + v * 0.8) * math.pi)) < 0.08) | (np.abs(np.sin(v * 3 * math.pi + u)) < 0.05)
            border = (((u - 0.55) / 0.55) ** 2 + ((v - 0.5) / 0.52) ** 2) > 0.62
            col[veins | border] = rgb('#151012')
            dots = border & (np.sin(u * 46) * np.sin(v * 46) > 0.7)
            col[dots] = rgb('#f6f2ea')
        else:  # morpho blue
            col = np.ones((h, w, 3)) * (rgb('#1a6aff') * (1 - u[..., None] * 0.6) + rgb('#7ae0ff') * u[..., None] * 0.6)
            col *= (0.85 + 0.3 * n0)[..., None]
            border = (((u - 0.55) / 0.55) ** 2 + ((v - 0.5) / 0.52) ** 2) > 0.7
            col[border] = rgb('#0a0a18')
            col[border & (np.sin(u * 40) > 0.85)] = rgb('#ffffff')
        return col, shape.astype(float)
    return wingpaint(fn)


def fairy_paint(u, v, seed, w, h):
    shape = (((u - 0.55) / 0.55) ** 2 + ((v - 0.5) / 0.45) ** 2) < 1
    hue = u * 0.6 + v * 0.3
    col = np.stack([0.75 + 0.25 * np.sin(hue * 6.28), 0.75 + 0.25 * np.sin(hue * 6.28 + 2.1), 0.9 + 0.1 * np.sin(hue * 6.28 + 4.2)], -1)
    veins = np.abs(np.sin((u * 4 + v * 0.5) * math.pi)) < 0.05
    edge = (((u - 0.55) / 0.55) ** 2 + ((v - 0.5) / 0.45) ** 2) > 0.85
    a = np.where(shape, 0.42, 0)
    a = np.where(shape & (veins | edge), 0.95, a)
    rnd = np.random.RandomState(seed)
    for _ in range(int(w * h / 120)):
        x, y = rnd.randint(w), rnd.randint(h)
        if shape[y, x]:
            a[y, x] = 1
            col[y, x] = 1
    return col, a


def crystal_wings():
    m = Model('crystal_wings', 'body')
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        core = gem('#7ae8ff')
        haze = glow('#9af0ff', '#ffffff', falloff=0.6)
        sh.sweep([(0, 0, 0), (side * ARM1, 0, 0)], [0.6, 0.45], metal('#e8f6ff'), seg=6)
        el.sweep([(0, 0, 0), (side * ARM2, 0, 0)], [0.45, 0.3], metal('#e8f6ff'), seg=6)
        for part, along, fa, n, a0, a1, L0, L1 in ((sh, ARM1, sa, 6, 6, 20, 5.5, 7.5), (el, ARM2, ea, 8, 25, 80, 8, 12)):
            for i in range(n):
                t = 0.1 + 0.9 * i / (n - 1)
                d = rz(-fa, body_dir(a0 + (a1 - a0) * t, side))
                L = L0 + (L1 - L0) * math.sin(t * math.pi * 0.8)
                b = np.array([side * along * t, 0.2, 0.0])
                path = [b, b + d * L * 0.35, b + d * L]
                part.sweep(path, [0.25, 0.9, 0.02], core, seg=4, key='shard')
                part.sweep(path, [0.4, 1.35, 0.05], haze, seg=4, glow=True, key='haze')
    return m


def mech_wings():
    m = Model('mech_wings', 'body')
    steel = metal('#8a929e')
    dark = metal('#4a505a')
    blue = glow('#3ab0ff', '#e0f6ff')
    for side in (-1, 1):
        sh, el, sa, ea = frames(m, side)
        sh.sweep([(0, 0, 0), (side * ARM1, 0, 0)], [1.0, 0.8], dark, seg=6)
        el.sweep([(0, 0, 0), (side * ARM2, 0, 0)], [0.8, 0.6], dark, seg=6)
        for part, along, fa, n, a0, a1, L0, L1 in ((sh, ARM1, sa, 5, 8, 20, 6.0, 7.5), (el, ARM2, ea, 7, 25, 75, 8, 12)):
            for i in range(n):
                t = 0.12 + 0.88 * i / (n - 1)
                d = rz(-fa, body_dir(a0 + (a1 - a0) * t, side))
                L = L0 + (L1 - L0) * math.sin(t * math.pi * 0.8)
                w = np.array([-d[1], d[0], 0])
                b = np.array([side * along * t, 0.3, 0.05 * i])
                # a plate (thin box along d) as a flat sweep, with a glowing line down its middle
                part.sweep([b, b + d * L * 0.9, b + d * L], [1.15, 1.0, 0.25], steel, seg=4, flat=0.12, up=(0, 0, 1), key='plate')
                part.sweep([b + np.array([0, 0, 0.25]), b + d * L * 0.85 + np.array([0, 0, 0.25])], 0.22, blue, seg=4, flat=0.4, up=(0, 0, 1), glow=True, key='line')
        # piston joint
        sh.sphere((0, 0, 0), 1.2, dark, seg=8, rings=5)
        el.sphere((0, 0, 0), 0.95, steel, seg=8, rings=5)
        el.sphere((0, 0, 0.9), 0.4, blue, seg=6, rings=4, glow=True)
    return m


def fire_tip(base):
    return feather(base, '#ffe066', shaft='#ffd080')


ALL = [
    lambda: feathered('angel_wings', mat('#f4f0e6', n=0.05), feather('#ffffff', '#f2ead6', shaft='#e8dcc0'),
                      feather('#fbf8f0', '#e8d8b0', shaft='#e0d0b0'), feather('#ffffff', '#f6f0e4', shaft='#efe6d4', edge_dark=0.2)),
    lambda: membrane_wing('demon_wings', mat('#2a0c10', n=0.1), membrane('#5a0a14', vein='#1a0206', edge='#2a0408'), gradient('#3a1a1a', '#e8d8c8'), glow_veins='#ff3a2a'),
    lambda: membrane_wing('dragon_wings', fur('#2c5a3a', '#1e4028', length=3), membrane('#3a8a6a', vein='#1a3a2a', edge='#244c38'), gradient('#2a2a22', '#f0e6c8'), fingers=5, span=11),
    lambda: insect('butterfly_wings', butterfly_paint('morpho'), butterfly_paint('morpho')),
    lambda: feathered('phoenix_wings', mat('#8a1a0a', n=0.1), feather('#c81e0a', '#ff9a1a', shaft='#ffcf6a'), feather('#d82a0a', '#ffd23a', shaft='#ffe08a'),
                      feather('#b0180a', '#ff7a1a', shaft='#ffb050'), glow_over=feather('#ff8a1a', '#fff0a0', shaft='#fff0c0', edge_dark=0.0)),
    lambda: insect('fairy_wings', wingpaint(fairy_paint), wingpaint(fairy_paint), glow=True),
    mech_wings,
    crystal_wings,
    lambda: feathered('shadow_wings', mat('#141018', n=0.08), feather('#1a1420', '#3a2050', shaft='#2a2034'), feather('#141018', '#4a2070', shaft='#2a2034'),
                      feather('#1e1826', '#2e2238', shaft='#2a2034'), glow_over=feather('#6a2aff', '#d8a0ff', shaft='#e0c0ff', edge_dark=0.0)),
    lambda: membrane_wing('ender_wings', mat('#0c0a10', n=0.1), membrane('#1a0e26', vein='#0a0610', edge='#120a1c'), gradient('#1a1420', '#c040ff'), glow_veins='#d040ff'),
]
