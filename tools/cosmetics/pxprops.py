from pix import *


def pot_of_gold():
    m = model('pot_of_gold', 'none')
    p = m.part('pot', (0, 0, 0))
    iron = px('#2a2a30')
    p.box((-4, -7, -4), (4, -1, 4), iron)
    p.box((-3, -1, -3), (3, 0, 3), iron)
    p.box((-4.5, -8, -4.5), (4.5, -7, 4.5), iron)
    for x, z in ((-3, -3), (2, -3), (-3, 2), (2, 2)):
        p.box((x, 0, z), (x + 1, 1.5, z + 1), iron)
    gold = px('#f0c030', shades=(1.25, 1.0, 0.85, 0.7))
    p.box((-3.5, -9, -3.5), (3.5, -8, 3.5), gold)
    p.box((-2.5, -10, -2.5), (2.5, -9, 2.5), gold)
    p.box((-1, -11, -1), (1, -10, 1), gold)
    for x, y, z in ((2, -11.5, -1), (-2.5, -10.5, 1), (0.5, -12, 1.5)):
        p.box((x, y, z), (x + 1.5, y + 1.5, z + 0.4), gold)
    return m


ALL = [pot_of_gold]
