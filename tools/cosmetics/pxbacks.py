"""Back pieces and tails, Essential-style pixel boxes. Body space: back at z = +2, y 0 (neck) .. 12."""
from pix import *


def backpack():
    m = model('backpack', 'body', tints=['#7a4a2a', '#3a5a8a'])
    p = m.part('pack', (0, 0, 2))
    p.box((-3.5, 1.5, 0), (3.5, 10.5, 3.5), gray(), tint=1)
    p.box((-3.5, 0.75, 0), (3.5, 1.5, 3.25), gray(), tint=1)
    p.box((-2.5, 6, 3.5), (2.5, 9.5, 4.5), gray(), tint=1)
    p.box((-3.6, 1, 2.5), (3.6, 4.5, 3.7), gray(), tint=1)  # flap
    for x in (-1.75, 1.25):
        p.box((x, 3.5, 3.7), (x + 0.5, 4.5, 3.8), metal('#d0c080'))
    for s in (-1, 1):
        p.box((s * 2.5 - 0.5, -0.5, -4.25), (s * 2.5 + 0.5, 0, 0), px('#4a2c18'))
        p.box((s * 2.5 - 0.5, 0, -4.4), (s * 2.5 + 0.5, 9, -4.0), px('#4a2c18'))
    roll = p.part('roll', (0, 0, 1.75))
    roll.box((-4.5, -1.5, -1.25), (4.5, 0.5, 1.25), stripes(['#ffffff', '#ffffff', '#c8c8c8'], horizontal=False, width=2), tint=2)
    return m


def jetpack():
    m = model('jetpack', 'body', tints=['#c8282c', '#9aa3ae'])
    p = m.part('jet', (0, 0, 2))
    p.box((-2, 2, 0), (2, 9, 1), metal('#ffffff'), tint=2)
    for s in (-1, 1):
        x0 = 0.25 if s > 0 else -3.75
        p.box((x0, 1, 0.75), (x0 + 3.5, 9.5, 4.25), gray(), tint=1)
        p.box((x0 + 0.5, 0.25, 1.25), (x0 + 3, 1, 3.75), metal('#ffffff'), tint=2)
        p.box((x0 + 0.75, 9.5, 1.5), (x0 + 2.75, 11, 3.5), metal('#ffffff'), tint=2)
        fl = p.part('flame', (x0 + 1.75, 11, 2.5), anim='flame')
        fl.box((-0.75, 0, -0.75), (0.75, 3, 0.75), glowpx('#ffb030', '#ff5010'), glow=True)
        fl.box((-0.35, 0, -0.35), (0.35, 1.5, 0.35), glowpx('#ffffff', '#a0e0ff'), glow=True)
    p.box((-0.5, 4, 1), (0.5, 5, 1.25), solid('#40ff70'), glow=True)
    return m


def guitar():
    m = model('guitar', 'body', tints=['#d8a058', '#6a3214'])
    g = m.part('guitar', (0, 6, 3.6), (0, 180, -35))
    g.box((-3.5, 1, -1), (3.5, 6, 0.5), gray(), tint=1)
    g.box((-2.5, -2, -1), (2.5, 1, 0.5), gray(), tint=1)
    g.box((-1, 1.5, -1.05), (1, 3.5, -1.0), solid('#140c08'))
    g.box((-2.5, 4.5, -1.1), (2.5, 5, -1.0), gray(), tint=2)
    g.box((-0.6, -11, -0.8), (0.6, -2, 0), gray(), tint=2)
    g.box((-0.9, -13.5, -0.9), (0.9, -11, 0.1), gray(), tint=2)
    for i in range(3):
        g.box((-0.3 + i * 0.25, -11, -0.95), (-0.2 + i * 0.25, 4.5, -0.85), solid('#e8e8e8'))
    return m


def sword():
    m = model('sword', 'body', tints=['#cfd8e4', '#e0b440'])
    s = m.part('sword', (0, 5.5, 2.6), (0, 0, -38))
    s.box((-1, -12, -0.25), (1, 2.5, 0.25), metal('#ffffff'), tint=1)
    s.box((-0.5, -13, -0.25), (0.5, -12, 0.25), metal('#ffffff'), tint=1)
    s.box((-0.25, -11, -0.3), (0.25, 1.5, 0.3), solid('#6ad8ff'), glow=True)
    s.box((-3, 2.5, -0.75), (3, 3.5, 0.75), metal('#ffffff'), tint=2)
    s.box((-0.6, 3.5, -0.6), (0.6, 7.5, 0.6), stripes(['#3a2414', '#5a3a22']))
    s.box((-1, 7.5, -1), (1, 9, 1), metal('#ffffff'), tint=2)
    return m


def quiver():
    m = model('quiver', 'body', tints=['#6a3a1e', '#c8a050'])
    q = m.part('quiver', (0, 6, 3.6), (0, 0, 28))
    q.box((-1.75, -5, -1.75), (1.75, 5.5, 1.75), gray(), tint=1)
    q.box((-1.85, -4.5, -1.85), (1.85, -3.75, 1.85), gray(), tint=2)
    q.box((-1.85, 3.5, -1.85), (1.85, 4.25, 1.85), gray(), tint=2)
    for i, (x, z, h) in enumerate(((-0.75, -0.5, 3), (0.75, -0.5, 4), (0, 0.75, 3.5))):
        q.box((x - 0.2, -5 - h, z - 0.2), (x + 0.2, -5, z + 0.2), px('#c8a06a'))
        q.box((x - 0.6, -5 - h - 0.5, z - 0.1), (x + 0.6, -5 - h + 1.5, z + 0.1), art(["RWR", "RWR", "RWR"], {'R': '#d03030', 'W': '#f0f0f0'}))
    return m


def tail(name, tints, n, sizes, seglen, root_rot, curl, tip_from):
    m = model(name, 'body', tints=tints)
    t = m.part('tail', (0, 10.5, 2), (root_rot, 0, 0), anim='tail')
    par = t
    for i in range(n):
        seg = par.part(f't{i}', (0, 0 if i == 0 else seglen, 0), (0 if i == 0 else curl, 0, 0), anim='tailSeg')
        h = sizes[i] / 2
        seg.box((-h, -0.1, -h), (h, seglen + 0.1, h), gray(), tint=2 if i >= tip_from else 1)
        par = seg
    return m


ALL = [backpack, jetpack, guitar, sword, quiver,
       lambda: tail('fox_tail', ['#e07028', '#f6f2ea'], 5, [2.5, 3.5, 4, 3.5, 2], 2.5, 50, 10, 4),
       lambda: tail('cat_tail', ['#3a3a42', '#3a3a42'], 7, [1.2] * 6 + [1.0], 1.8, 50, 12, 99)]
