"""Props for effects (not worn): the pot of gold."""
import math
import numpy as np
from kit import *


def pot_of_gold():
    m = Model('pot_of_gold', 'none')
    p = m.part('pot', (0, 0, 0))
    iron = mat('#2a2a30', n=0.12, grad=0.3, spec=0.25, scale=3)
    # y grows down: bottom at 0, rim at -9
    p.revolve([(0.01, 0.0), (3.5, 0.0), (5.6, -1.5), (6.6, -4.0), (6.4, -6.8), (5.4, -8.4), (5.9, -9.0), (6.2, -9.6), (5.7, -9.9), (5.0, -9.3)], iron, seg=28)
    for i in range(3):
        a = i * 2 * math.pi / 3
        p.sweep([(math.cos(a) * 3.8, -1.0, math.sin(a) * 3.8), (math.cos(a) * 4.6, 1.4, math.sin(a) * 4.6)], [0.8, 0.5], iron, seg=6, key='leg')
    def coins(u, v, seed, w, h):
        rnd = np.random.RandomState(seed)
        col = np.ones((h, w, 3)) * np.array([0.85, 0.62, 0.12])
        for _ in range(int(w * h / 18)):
            x, y, r = rnd.randint(w), rnd.randint(h), rnd.randint(2, 5)
            yy, xx = np.ogrid[:h, :w]
            d = (xx - x) ** 2 + (yy - y) ** 2
            col[d < r * r] = np.array([1.0, 0.8, 0.25]) * (0.85 + 0.3 * rnd.rand())
            col[(d < r * r) & (d > (r - 1) ** 2)] = np.array([0.7, 0.48, 0.08])
        return col
    p.revolve([(5.2, -9.2), (4.6, -10.6), (3.2, -11.8), (1.4, -12.4), (0.01, -12.5)], pattern(coins), seg=24)
    gold = metal('#f0c030')
    rnd = np.random.RandomState(2)
    for i in range(6):
        a = rnd.rand() * 6.28
        r = 1.0 + rnd.rand() * 2.8
        c = np.array([math.cos(a) * r, -12.0 + r * 0.35, math.sin(a) * r])
        tilt = rnd.rand() * 1.2 - 0.6
        q = p.part('', tuple(c), (70 + tilt * 30, a * 57.3, 0))
        q.revolve([(0.01, -0.25), (1.3, -0.25), (1.35, 0.0), (1.3, 0.25), (0.01, 0.25)], gold, seg=14, key='coin')
    return m


ALL = [pot_of_gold]
