"""Back pieces and tails (body space: back is at z = +2, y 0 (neck) .. 12)."""
import math
import numpy as np
from kit import *


def backpack():
    m = Model('backpack', 'body')
    p = m.part('pack', (0, 0, 2))
    leather = mat('#7a4a2a', n=0.14, grad=0.25, scale=4)
    dark = mat('#4a2c18', n=0.1)
    p.revolve([(0.01, 1.2), (2.6, 1.25), (3.5, 1.9), (3.7, 3.5), (3.7, 9.4), (3.3, 10.6), (0.01, 10.8)], leather, seg=28, sq=4,
              center=(0, 1.9), squash=(1, 0.5))
    # flap over the top, two straps with buckles
    p.revolve([(3.75, 1.0), (3.8, 1.9), (3.78, 4.6)], dark, seg=14, sq=4, center=(0, 1.9), squash=(1, 0.52), a0=0, a1=180)
    for s in (-1, 1):
        p.box((s * 1.6 - 0.45, 1.6, 3.75), (s * 1.6 + 0.45, 6.4, 4.0), dark)
        p.box((s * 1.6 - 0.6, 5.6, 3.9), (s * 1.6 + 0.6, 6.4, 4.1), metal('#d0c080'))
    # front pocket
    p.revolve([(0.01, 6.8), (2.2, 6.85), (2.5, 7.4), (2.5, 9.6), (2.2, 10.2), (0.01, 10.3)], leather, seg=20, sq=4, center=(0, 3.6), squash=(1, 0.4))
    # shoulder straps (over the shoulders to the front)
    for s in (-1, 1):
        p.sweep([(s * 2.6, 1.2, 0.2), (s * 2.6, -0.6, -0.6), (s * 2.6, -0.8, -2.4), (s * 2.6, 0.5, -4.3), (s * 2.7, 6.0, -4.35), (s * 2.6, 10.5, -4.1), (s * 2.6, 10.6, 0.0)],
                0.55, dark, seg=6, flat=0.35, up=(1, 0, 0))
    # bedroll on top
    roll = p.part('roll', (0, 0.4, 1.8), (0, 0, 90))
    stripes_p = stripes(['#3a5a8a', '#3a5a8a', '#c8b890', '#3a5a8a', '#3a5a8a'], horizontal=False)
    roll.revolve([(0.01, -4.4), (1.25, -4.3), (1.35, -4.0), (1.35, 4.0), (1.25, 4.3), (0.01, 4.4)], stripes_p, seg=16)
    for x in (-2.5, 2.5):
        roll.revolve([(1.4, x - 0.3), (1.45, x + 0.3)], dark, seg=16)
    return m


def jetpack():
    m = Model('jetpack', 'body')
    p = m.part('jet', (0, 0, 2))
    steel = metal('#9aa3ae')
    red = mat('#c8282c', n=0.05, spec=0.4)
    p.box((-2.2, 1.5, 0.0), (2.2, 9.5, 1.2), steel)
    for s in (-1, 1):
        cx = s * 2.1
        p.revolve([(0.01, 0.6), (1.2, 0.8), (1.7, 1.6), (1.8, 2.6), (1.8, 8.6), (1.6, 9.4), (1.2, 9.8)], red, seg=20, center=(cx, 2.6))
        p.revolve([(1.82, 3.4), (1.84, 4.0)], steel, seg=20, center=(cx, 2.6))
        p.revolve([(1.82, 7.0), (1.84, 7.6)], steel, seg=20, center=(cx, 2.6))
        p.revolve([(1.2, 9.8), (1.0, 10.4), (1.3, 11.6), (1.5, 12.0)], steel, seg=16, center=(cx, 2.6))
        fl = p.part('flame', (cx, 12.0, 2.6), anim='flame')
        fl.revolve([(1.2, 0.0), (1.0, 1.0), (0.6, 2.6), (0.01, 4.2)], glow('#ff9a2a', '#fff0b0'), seg=12, glow=True)
        fl.revolve([(0.7, 0.0), (0.5, 1.0), (0.01, 2.4)], glow('#8ad8ff', '#ffffff'), seg=10, glow=True)
        # fin
        p.card((cx + s * 1.6, 6.4, 2.6), (s * 1.3, 2.4, 0), (0, 3.0, 0), red, normal=(0, 0, 1) if s > 0 else (0, 0, -1))
    p.sphere((0, 4.2, 1.3), 0.5, glow('#40ff70'), seg=6, rings=4, glow=True)
    return m


def guitar():
    m = Model('guitar', 'body')
    g = m.part('guitar', (0, 6, 3.7), (0, 180, -35))
    body = g.part('', (0, 2.0, 0), (90, 0, 0))
    def outline(a, y):
        # distance from the centre to the edge of two joined circles, in direction a
        best = 0
        for cz, r in ((1.9, 3.2), (-2.0, 2.4)):
            dx, dz = math.cos(a), math.sin(a)
            b = dz * cz
            c = cz * cz - r * r
            disc = b * b - c
            if disc >= 0:
                best = max(best, b + math.sqrt(disc))
        return best
    wood_top = wood('#d8a058')
    body.revolve([(0.01, -0.1), (0.98, -0.1), (1.0, 0.0)], wood_top, seg=48, rfn=lambda a, y: outline(a, y), smooth=False)
    body.revolve([(1.0, 0.0), (1.0, 1.4)], wood('#7a3c1a'), seg=48, rfn=lambda a, y: outline(a, y))
    body.revolve([(1.0, 1.4), (0.01, 1.4)], wood('#6a3214'), seg=48, rfn=lambda a, y: outline(a, y), smooth=False)
    body.disk(-0.12, 0.01, 1.0, solid('#140c08'), seg=16, center=(0, -0.6))
    body.revolve([(1.0, -0.13), (1.25, -0.13)], solid('#2a1a0e'), seg=16, center=(0, -0.6), smooth=False)
    body.box((-1.4, 2.0, -0.4), (1.4, 2.6, -0.1), wood('#3a2010'))
    # neck and head
    g.box((-0.65, -9.5, -0.35), (0.65, 0.6, 0.45), wood('#8a5a2a'))
    g.box((-0.8, -12.4, -0.4), (0.8, -9.4, 0.4), wood('#4a2a14'))
    for i in range(3):
        for s in (-1, 1):
            g.box((s * 0.8 - (0.4 if s < 0 else 0), -12.0 + i * 0.9, -0.15), (s * 0.8 + (0.4 if s > 0 else 0), -11.6 + i * 0.9, 0.15), metal('#e0e0e0'))
    for i in range(6):
        x = -0.45 + i * 0.18
        g.box((x - 0.03, -9.4, -0.42), (x + 0.03, 4.5, -0.38), metal('#e8e8e8'))
    for i in range(1, 9):
        y = -9.5 + i * 1.15
        g.box((-0.66, y, -0.37), (0.66, y + 0.08, -0.34), metal('#d0d0d0'))
    # strap
    g.sweep([(0, -9.0, 0.5), (-2.0, -7.0, 1.4), (-3.5, -2.0, 1.6), (-3.0, 4.0, 1.6), (0, 5.5, 1.5)], 0.45, fabric('#2a2a30'), seg=6, flat=0.3, up=(0, 0, 1))
    return m


def sword():
    m = Model('sword', 'body')
    s = m.part('sword', (0, 5.5, 2.6), (0, 0, -38))
    steel = metal('#c8d0dc', band=0.5)
    blade = [(0, 2.5 - i * 1.6, 0) for i in range(10)] + [(0, -14.6, 0)]
    s.sweep(blade, [1.2] * 9 + [0.9, 0.02], steel, seg=4, flat=0.18, up=(0, 0, 1))
    s.sweep(blade[:-2], [0.25] * 9, glow('#6ad8ff', '#e0ffff'), seg=4, flat=0.15, up=(0, 0, 1), glow=True)
    gold = metal('#e0b440')
    s.sweep([(-3.0, 3.6, 0), (-1.6, 3.0, 0), (0, 2.8, 0), (1.6, 3.0, 0), (3.0, 3.6, 0)], [0.25, 0.5, 0.6, 0.5, 0.25], gold, seg=8)
    s.sphere((-3.1, 3.7, 0), 0.4, gem('#4af0ff'), seg=6, rings=4, key='g')
    s.sphere((3.1, 3.7, 0), 0.4, gem('#4af0ff'), seg=6, rings=4, key='g')
    def wrap(u, v, sd, w, h):
        return np.ones((h, w, 3)) * rgb('#3a2414') * (0.7 + 0.4 * (np.sin((v * 14 + u * 2) * math.pi) > 0))[..., None]
    s.sweep([(0, 3.0, 0), (0, 7.4, 0)], 0.55, pattern(wrap), seg=8)
    s.sphere((0, 8.0, 0), 0.8, gold, seg=10, rings=6)
    s.sphere((0, 8.0, -0.55), 0.38, gem('#ff3040'), seg=6, rings=4)
    return m


def quiver():
    m = Model('quiver', 'body')
    q = m.part('quiver', (0, 6, 3.6), (0, 0, 28))
    leather = mat('#6a3a1e', n=0.14, grad=0.25, scale=4)
    q.revolve([(0.01, 6.0), (1.8, 5.9), (2.0, 5.4), (2.0, -4.2), (2.15, -4.6), (2.2, -5.0), (1.9, -5.0)], leather, seg=20)
    q.revolve([(2.03, 4.6), (2.06, 4.0)], metal('#c8a050'), seg=20)
    q.revolve([(2.03, -3.6), (2.06, -3.0)], metal('#c8a050'), seg=20)
    fl = feather('#f0f0f0', '#d03030', alpha=True)
    for i, (x, z, h) in enumerate([(-0.8, -0.6, 3.4), (0.7, -0.5, 4.2), (0.0, 0.8, 3.8), (-0.9, 0.7, 2.8), (0.9, 0.6, 3.0)]):
        top = np.array([x, -5.0 - h, z])
        q.sweep([(x, 2.0, z), tuple(top)], 0.13, wood('#c8a06a'), seg=4, key='shaft')
        for k in range(3):
            a = k * 2 * math.pi / 3 + i
            d = np.array([math.cos(a), 0, math.sin(a)])
            q.card(top + np.array([0, 3.0, 0]), np.array([0, -3.0, 0]), d * 0.9, fl, key='fletch', normal=np.cross(d, (0, 1, 0)))
    return m


def tail(name, colors, tip_col, n=6, base=1.5, grow=(1.08, 1.08, 1.08, 0.8, 0.7), seglen=2.3, root_rot=50, fur_len=6, curl=9):
    m = Model(name, 'body')
    t = m.part('tail', (0, 10.5, 2), (root_rot, 0, 0), anim='tail')
    par = t
    r = base
    for i in range(n):
        seg = par.part(f't{i}', (0, 0 if i == 0 else seglen, 0), (0 if i == 0 else curl, 0, 0), anim='tailSeg')
        r2 = r * (grow[i] if i < len(grow) else 0.7)
        last = i == n - 1
        col = colors if i < n - 2 else tip_col
        f = fur(col[0], col[1], length=fur_len)
        prof = [(r, -0.15), ((r + r2) / 2, seglen * 0.5), (r2, seglen + 0.15)]
        if last:
            prof = [(r, 0.0), (r * 0.95, seglen * 0.5), (r * 0.6, seglen * 0.95), (0.01, seglen * 1.2)]
        seg.revolve(prof, f, seg=12, key=('fur', col[0]))
        par = seg
        r = r2
    return m


ALL = [backpack, jetpack, guitar, sword, quiver,
       lambda: tail('fox_tail', ('#e07028', '#c85a1c'), ('#f6f2ea', '#e8e0d4'), n=6, base=1.4, grow=(1.18, 1.14, 1.05, 0.9, 0.75)),
       lambda: tail('cat_tail', ('#3a3a42', '#2e2e34'), ('#3a3a42', '#2e2e34'), n=8, base=0.55, grow=(1, 1, 1, 0.98, 0.96, 0.95, 0.9), seglen=1.7, fur_len=3, curl=12)]
