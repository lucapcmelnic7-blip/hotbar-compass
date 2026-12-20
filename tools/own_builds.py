"""Purgatory's own builds, drawn with vox.py. Each function returns a Vox.

  python3 tools/own_builds.py <structure_dir> [name ...]
"""
import sys, os, math, pickle
import numpy as np
sys.path.insert(0, os.path.dirname(__file__))
from vox import Vox, noise3
import schem as S

DEEP = [('deepslate_tiles', 4), ('deepslate_bricks', 3), ('cracked_deepslate_tiles', 2), ('polished_deepslate', 2), ('cobbled_deepslate', 1)]
BLACK = [('blackstone', 3), ('polished_blackstone', 2), ('polished_blackstone_bricks', 2), ('cracked_polished_blackstone_bricks', 1)]
STONE = [('stone_bricks', 5), ('cracked_stone_bricks', 2), ('mossy_stone_bricks', 1), ('andesite', 1), ('cobblestone', 1)]
TUFF = [('tuff_bricks', 4), ('tuff', 2), ('polished_tuff', 2), ('chiseled_tuff_bricks', 0.3)]
CALC = [('calcite', 5), ('polished_diorite', 2), ('diorite', 1), ('smooth_quartz', 0.5)]


def angle(v, cx, cz):
    return np.arctan2(v.z - cz, v.x - cx)


# ============================================================ I. the Ferryman, knee-deep in the Black Lake
def ferryman(k=0):
    v = Vox(36, 62, 36, 'ferryman%d' % k)
    cx, cz = 18, 19
    th = angle(v, cx, cz)
    # the robe: a long bell of cloth with deep folds, flaring at the hem
    t = np.clip(v.y / 31, 0, 1)
    r = (6.9 - 3.0 * t + np.where(v.y < 6, (6 - v.y) * 0.4, 0) + np.where(v.y > 17, -0.6, 0)) * (1 + 0.095 * np.sin(9 * th + v.y * 0.07))
    robe = ((v.x - cx) ** 2 + (v.z - cz) ** 2 <= r * r) & (v.y < 31)
    shoulders = v.ell(cx, 31, cz, 6.8, 3.6, 4.6)
    hood = v.ell(cx, 37.5, cz - 0.6, 4.4, 5.8, 4.8) | v.cone(cx, cz + 2.2, 2.4, 0.3, 40, 46 + (5 if k == 2 else 0))
    face = v.ell(cx, 36.6, cz - 4.3, 2.7, 3.4, 2.9)
    # right arm forward, holding the staff; left arm hanging in its sleeve
    # k=0: holding the staff planted in the water; k=1: the lantern raised high; k=2: no staff, the lantern hanging from one hand
    hy, hz = (24.5, -6.4) if k == 0 else (34.5, -6.0) if k == 1 else (16.5, -2.0)
    sleeve_r = v.capsule((cx + 5.2, 31, cz), (cx + 6.2, hy, cz + hz), (2.7, 1.9))
    sleeve_l = v.capsule((cx - 5.4, 31, cz), (cx - 6.6, 19, cz + 0.5), (2.8, 2.2))
    hand = v.ell(cx + 6.2, hy - 0.3, cz + hz - 1.0, 1.4, 1.6, 1.4)
    sx, sz = cx + 6.4, cz + hz - 1.2
    staff = v.capsule((sx, 0 if k == 0 else 12, sz), (sx, 51 if k == 0 else 58, sz), 0.75) if k != 2 else np.zeros(v.a.shape, bool)
    st = 51 if k == 0 else 58
    crook = (v.capsule((sx, st, sz), (sx, st + 3, sz - 1.5), 0.75) | v.capsule((sx, st + 3, sz - 1.5), (sx, st + 2.5, sz - 4.5), 0.75)
             | v.capsule((sx, st + 2.5, sz - 4.5), (sx, st + 0.5, sz - 5.5), 0.7)) if k != 2 else np.zeros(v.a.shape, bool)
    body = robe | shoulders | hood | sleeve_r | sleeve_l
    v.mix(body, DEEP, scale=9)
    # the hem's band of polished stone, worn where the water has risen and fallen
    hem = robe & (v.y >= 2) & (v.y < 4)
    v.mix(hem, [('polished_blackstone_bricks', 3), ('cracked_polished_blackstone_bricks', 1)])
    v.mix(robe & (v.y < 7) & (v.rng.random(v.a.shape) < 0.25), [('mud_bricks', 1), ('packed_mud', 1)])
    v.mix(hood, BLACK, scale=6)
    # a rope of chain round the waist, its end hanging down the front
    belt = robe & (np.abs(v.y - 17.5) < 0.6) & ((v.x - cx) ** 2 + (v.z - cz) ** 2 > (r - 1.1) ** 2)
    v.put(belt, 'polished_blackstone')
    for y in range(9, 17):
        v.set(cx - 1, y, int(cz - 5.2 + (17 - y) * -0.12), 'iron_chain[axis=y,waterlogged=false]')
    # the hem is torn: ragged gaps at the bottom
    v.clear(robe & (v.y < 3.5) & (noise3(v.x * 3, v.y, v.z * 3, 3, 4) > 0.7))
    v.clear(face & ~(v.ell(cx, 36.6, cz - 4.3, 2.7, 3.4, 2.9) & (v.z > cz - 2.6)))
    v.put(face & (v.z > cz - 2.6) & (v.z <= cz - 1.6), 'black_concrete')
    # the eyes: two cold lights deep in the hood
    v.set(cx - 2, 37, int(cz - 3), 'soul_lantern[hanging=false,waterlogged=false]')
    v.set(cx + 1, 37, int(cz - 3), 'soul_lantern[hanging=false,waterlogged=false]')
    v.mix(hand, [('bone_block[axis=y]', 1)])
    v.put(staff | crook, 'dark_oak_wood[axis=y]')
    # the lantern on the crook
    if k == 2:
        lx, lz, ly = int(sx), int(sz - 1), int(hy - 5)
        for y in range(ly + 1, int(hy) - 1):
            v.set(lx, y, lz, 'iron_chain[axis=y,waterlogged=false]')
    else:
        lx, lz, ly = int(sx), int(sz - 5.5), st - 5
        for y in range(ly + 1, st):
            v.set(lx, y, lz, 'iron_chain[axis=y,waterlogged=false]')
    v.set(lx, ly, lz, 'soul_lantern[hanging=true,waterlogged=false]')
    v.clear(v.box(0, 0, 0, 36, 0.01, 36))
    # hidden lights, so the figure stands out of the black fog: a cold glow on its front and round the lantern
    glow = 'light[level=15,waterlogged=false]'
    pts = [(lx, ly - 2, lz), (lx, ly - 5, lz - 1), (cx, 37, int(cz - 6)), (cx, 41, int(cz - 5))]
    # a curtain of light just in front of and beside the figure, every few blocks up its height
    for y in range(8, 46, 5):
        for (dx, dz) in ((0, -1), (-1, -0.4), (1, -0.4), (-1, 0.6), (1, 0.6)):
            # step out from the middle until we leave the figure, then one more
            for r in range(3, 17):
                gx, gz = int(cx + dx * r), int(cz + dz * r)
                if 0 <= gx < v.W and 0 <= gz < v.L and v.a[gx, y, gz] == 0:
                    pts.append((gx, y, gz)); break
    for (gx, gy, gz) in pts:
        if 0 <= gx < v.W and 0 <= gz < v.L and v.a[gx, gy, gz] == 0:
            v.set(gx, gy, gz, glow)
    # the eyes burn white-blue, bright enough to see from across the water
    v.set(cx - 2, 37, int(cz - 3), 'sea_lantern')
    v.set(cx + 1, 37, int(cz - 3), 'sea_lantern')
    return v


# ============================================================ III. a frozen cathedral, roof fallen in
def cathedral(small=False, k=0):
    # k=0: the roof half fallen in; k=1: longer, narrower, its roof whole and its spire taller; k=2: a ruin, the tower snapped off
    W, L = (17, 34) if small else ((21, 66) if k == 1 else (25, 58))
    H = (46 if small else 74) + (8 if k == 1 else 0)
    v = Vox(W + 10, H, L + 6, ('chapel%d' if small else 'cathedral%d') % k)
    x0, z0 = 5, 3
    x1, z1 = x0 + W, z0 + L
    wall_h = 13 if small else 20
    cxm = (x0 + x1) / 2
    hall = v.box(x0, 0, z0, x1, wall_h, z1)
    inner = v.box(x0 + 2, 1, z0 + 2, x1 - 2, wall_h + 30, z1 - 2)
    # pitched roof: a steep gable over the nave
    pitch = (wall_h + (W / 2) * 1.15) - np.abs(v.x - cxm) * 1.15
    roof = (v.y >= wall_h) & (v.y < pitch) & (v.y >= pitch - 2.2) & (v.z >= z0 - 1) & (v.z < z1 + 1) & (np.abs(v.x - cxm) <= W / 2 + 1)
    gable = (v.y >= wall_h) & (v.y < pitch) & ((v.z < z0 + 2) | (v.z >= z1 - 2)) & (np.abs(v.x - cxm) <= W / 2)
    # buttresses along the long walls, stepping in as they rise
    butt = np.zeros_like(hall)
    step = 7 if small else 8
    for z in range(z0 + 4, z1 - 3, step):
        for side in (-1, 1):
            xb = x0 - 2 if side < 0 else x1
            depth = 2 - (v.y > wall_h * 0.55)
            b = v.box(xb if side < 0 else xb, 0, z, xb + 2 if side < 0 else xb + 2, wall_h + 2, z + 2)
            b &= (np.abs(v.x - (x0 - 1 if side < 0 else x1 + 0.99)) < 0.6 + depth * 0.5) | (v.y < wall_h * 0.55)
            butt |= b
            # a pinnacle on each
            butt |= v.cyl(xb + 1, z + 1, 0.8, wall_h + 2, wall_h + 6)
    tower_w = 11 if small else 13
    tx0 = int(cxm - tower_w / 2)
    th = H - (16 if small else 22)
    tower = v.box(tx0, 0, z0 - 2, tx0 + tower_w, th, z0 - 2 + tower_w)
    tower_in = v.box(tx0 + 2, 1, z0, tx0 + tower_w - 2, th - 2, z0 - 4 + tower_w)
    tcx, tcz = tx0 + tower_w / 2, z0 - 2 + tower_w / 2
    spire = v.cone(tcx, tcz, tower_w / 2 - 0.5, 0.3, th, H - 1)
    corner_spires = np.zeros_like(hall)
    for ox in (tx0 + 1, tx0 + tower_w - 1):
        for oz in (z0 - 1, z0 - 3 + tower_w):
            corner_spires |= v.cone(ox, oz, 1.3, 0.2, th - 2, th + (10 if small else 14))
    shell = (hall & ~inner) | gable | butt | (tower & ~tower_in)
    v.mix(shell, STONE, scale=7)
    # calcite trim: a string course and the parapet line
    v.mix(shell & ((np.abs(v.y - wall_h * 0.5) < 0.6) | (np.abs(v.y - (wall_h - 0.5)) < 0.6)), CALC)
    v.mix(roof, [('deepslate_tiles', 4), ('cracked_deepslate_tiles', 1), ('deepslate_bricks', 1)], scale=5)
    v.mix(spire | corner_spires, [('deepslate_tiles', 3), ('polished_deepslate', 1)], scale=4)
    # tall pointed windows down the nave, rose window over the door, and a great door in the tower
    for z in range(z0 + 6, z1 - 4, step):
        for xs in (x0, x1 - 2):
            win = v.gothic('x', z + 1, 3.0 if small else 4.0, 3, wall_h - 4, xs, xs + 2)
            v.clear(win)
            v.put(win & (np.abs(v.x - (xs + 1)) < 0.5), 'light_blue_stained_glass_pane')
    v.clear(v.gothic('z', tcx, 4 if small else 5, 0.01, 8 if small else 11, z0 - 2.5, z0 + 2.5))
    rose = ((v.x - tcx) ** 2 + (v.y - (th - 8)) ** 2 <= (3.3 if small else 4.3) ** 2) & (v.z >= z0 - 2) & (v.z < z0 - 1)
    v.put(rose, 'cyan_stained_glass')
    v.put(rose & ((np.abs(v.x - tcx) < 0.5) | (np.abs(v.y - (th - 8)) < 0.5)), 'calcite')
    # belfry openings near the top of the tower, all four sides
    for ax in ('x', 'z'):
        for d in (0, 1):
            if ax == 'z':
                v.clear(v.gothic('z', tcx, 2.6, th - 9, 6, (z0 - 2) if d == 0 else (z0 - 4 + tower_w), (z0) if d == 0 else (z0 - 2 + tower_w)))
            else:
                v.clear(v.gothic('x', tcz, 2.6, th - 9, 6, tx0 if d == 0 else tx0 + tower_w - 2, tx0 + 2 if d == 0 else tx0 + tower_w))
    # the floor, rows of columns down the nave, an altar at the far end
    v.mix(v.box(x0 + 2, 0, z0 + 2, x1 - 2, 1, z1 - 2), [('polished_andesite', 3), ('stone_bricks', 2), ('cracked_stone_bricks', 1)])
    for z in range(z0 + 6, z1 - 6, step):
        for xc in (x0 + 5.5, x1 - 5.5):
            v.mix(v.cyl(xc, z + 1, 1.1, 1, wall_h + 4), [('polished_diorite', 2), ('calcite', 1)])
    v.mix(v.box(cxm - 3, 1, z1 - 7, cxm + 3, 3, z1 - 4), [('polished_deepslate', 1)])
    v.set(int(cxm), 3, z1 - 6, 'soul_lantern[hanging=false,waterlogged=false]')
    # ice: packed ice where meltwater froze down the walls, and crystals in the nave
    ice = v.solid() & (noise3(v.x * 2.5, v.y * 0.4, v.z * 2.5, 7, 41) > 2.2)
    v.mix(ice, [('packed_ice', 3), ('blue_ice', 1)])
    for i in range(10 if small else 22):
        px, pz = v.rng.uniform(x0 + 3, x1 - 3), v.rng.uniform(z0 + 4, z1 - 4)
        hgt = v.rng.uniform(3, 8 if small else 12)
        tip = (px + v.rng.uniform(-1.5, 1.5), hgt, pz + v.rng.uniform(-1.5, 1.5))
        v.mix(v.capsule((px, 0.5, pz), tip, (1.4, 0.3)), [('packed_ice', 2), ('blue_ice', 1), ('ice', 1)])
    # the roof has fallen in over half the nave: knock out a ragged hole and leave rubble below
    if k != 1:
        hole = roof & (noise3(v.x, v.y, v.z, 9, 7) + (v.z - z0) / L * 1.6 > (1.6 if k == 0 else 0.6))
        v.clear(hole)
    if k == 2:
        # the tower broke two thirds of the way up; the top lies somewhere in the snow
        v.clear((v.z < z0 - 2 + tower_w + 1) & (v.y > th * 0.62 + noise3(v.x, v.y, v.z, 3, 12) * 2.5))
        v.clear((v.y > wall_h * 0.55 + noise3(v.x * 0.5, v.y, v.z * 0.5, 6, 13) * 6) & (v.z > z0 + L * 0.5))
    rub = v.box(x0 + 2, 1, z0 + 2, x1 - 2, 3, z1 - 2) & (noise3(v.x, v.y * 3, v.z, 4, 9) > 1.2)
    v.mix(rub, [('cobblestone', 2), ('deepslate_tiles', 1), ('cracked_stone_bricks', 1)])
    return v


# ============================================================ II. a mountain monastery spire
def monastery(k=0):
    # k=0: spruce roof; k=1: taller, dark slate roof, no hall; k=2: short and squat, a second smaller tower beside it
    v = Vox(34, 70, 34, 'monastery%d' % k)
    c = 17
    # a crag of rock it stands on (the Ridge carries it down to the slope)
    rock = v.ell(c, 6, c, 15, 12, 14) & (v.y < 12) & (noise3(v.x, v.y, v.z, 6, 3) > -0.8)
    v.mix(rock, [('stone', 4), ('andesite', 2), ('cobblestone', 1), ('snow_block', 1)], scale=5)
    v.put(rock & (v.y >= 10.5), 'snow_block')
    # the tower: square, tapering, with a lantern room and a needle roof
    t0 = 11
    T = 46 + (8 if k == 1 else -10 if k == 2 else 0)
    tower = np.zeros_like(rock)
    for y in range(t0, T):
        hw = 4.5 - (y - t0) * 0.03
        tower |= (np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= y) & (v.y < y + 1)
    hollow = (np.abs(v.x - c) <= 2.6) & (np.abs(v.z - c) <= 2.6) & (v.y > t0) & (v.y < T)
    v.mix(tower & ~hollow, STONE, scale=6)
    v.mix(tower & ~hollow & ((v.y % 9) < 1), CALC)
    # corner quoins of darker stone
    v.mix(tower & ~hollow & (np.abs(np.abs(v.x - c) - 4.3) < 0.7) & (np.abs(np.abs(v.z - c) - 4.3) < 0.7), [('polished_andesite', 1), ('deepslate_bricks', 1)])
    # narrow windows up the shaft
    for y in range(t0 + 4, T - 6, 8):
        for ax in ('x', 'z'):
            for d in (-1, 1):
                if ax == 'x':
                    v.clear((np.abs(v.z - c) < 0.6) & (v.y >= y) & (v.y < y + 3) & (np.abs(v.x - (c + d * 4)) < 1.2))
                else:
                    v.clear((np.abs(v.x - c) < 0.6) & (v.y >= y) & (v.y < y + 3) & (np.abs(v.z - (c + d * 4)) < 1.2))
    # the bell room: open arches, a wooden balcony round it, and the bell
    br = (np.abs(v.x - c) <= 4.5) & (np.abs(v.z - c) <= 4.5) & (v.y >= T) & (v.y < T + 6)
    pillars = br & (np.abs(np.abs(v.x - c) - 3.8) < 0.8) & (np.abs(np.abs(v.z - c) - 3.8) < 0.8)
    v.mix(pillars, [('polished_andesite', 1)])
    v.mix((np.abs(v.x - c) <= 6.5) & (np.abs(v.z - c) <= 6.5) & (v.y >= T - 1) & (v.y < T), [('spruce_planks', 1)])
    rail = (np.abs(v.x - c) <= 6.5) & (np.abs(v.z - c) <= 6.5) & ((np.abs(v.x - c) > 5.6) | (np.abs(v.z - c) > 5.6)) & (v.y >= T) & (v.y < T + 1)
    v.put(rail, 'spruce_fence')
    v.set(c, T + 3, c, 'bell[attachment=ceiling,facing=north,powered=false]')
    v.set(c, T, c, 'soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]')
    # a steep pyramid roof with a long needle
    roofmat = [('dark_oak_planks', 3), ('spruce_planks', 1)] if k != 1 else [('deepslate_tiles', 3), ('polished_deepslate', 1)]
    for y in range(T + 6, T + 15):
        hw = 6.3 - (y - T - 6) * 0.75
        v.mix((np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= y) & (v.y < y + 1) & ((np.abs(v.x - c) > hw - 1.3) | (np.abs(v.z - c) > hw - 1.3) | (y > T + 12)), roofmat)
    v.put(v.cyl(c, c, 0.5, T + 14, T + 16), 'lightning_rod[facing=up,powered=false,waterlogged=false]')
    # a low hall against the tower with a lean roof, snow will cover it
    if k == 1:
        v.clear(v.box(c - 5, t0 + 1, c - 1, c - 3, t0 + 4, c + 1))
        return v
    hall = v.box(c + 4, t0, c - 4, c + 13, t0 + 6, c + 5)
    v.mix(hall & ~v.box(c + 5, t0 + 1, c - 3, c + 12, t0 + 6, c + 4), STONE, scale=5)
    lean = v.box(c + 3, t0 + 6, c - 5, c + 14, t0 + 9, c + 6) & (v.y < t0 + 9 - (v.x - (c + 3)) * 0.27) & (v.y >= t0 + 8 - (v.x - (c + 3)) * 0.27)
    v.mix(lean, [('spruce_planks', 2), ('dark_oak_planks', 1)])
    v.clear(v.box(c + 12, t0 + 1, c - 1, c + 13, t0 + 4, c + 1))
    v.set(c + 12, t0 + 4, c, 'lantern[hanging=false,waterlogged=false]')
    # the door into the tower
    v.clear(v.box(c - 5, t0 + 1, c - 1, c - 3, t0 + 4, c + 1))
    if k == 2:
        # a little round watch-tower beside the big one, with a pointed cap
        wx, wz = c - 9, c + 8
        wt = v.cyl(wx, wz, 2.6, 8, 30) & ~v.cyl(wx, wz, 1.4, 9, 30)
        v.mix(wt, STONE, scale=4)
        v.mix(v.cone(wx, wz, 3.4, 0.3, 30, 38), roofmat)
        v.clear((np.abs(v.x - wx) < 0.6) & (v.y >= 22) & (v.y < 25) & (v.z < wz))
    return v


# ============================================================ IV. a fallen giant's great helm, chained in the dark
def chained_head():
    v = Vox(54, 58, 54, 'chained_head')
    c = 27
    R = 10.5
    th = angle(v, c, c)
    shell = (((v.x - c) ** 2 + (v.z - c) ** 2 <= R * R) & (v.y < 22)) | v.ell(c, 22, c, R, 6, R)
    inner = (((v.x - c) ** 2 + (v.z - c) ** 2 <= (R - 2) ** 2) & (v.y < 22)) | v.ell(c, 22, c, R - 2, 4, R - 2)
    helm = shell & ~inner
    v.mix(helm, [('polished_deepslate', 4), ('deepslate_tiles', 3), ('cracked_deepslate_tiles', 1)], scale=7)
    # rust: old copper bleeding green down the plates
    rust = helm & (noise3(v.x, v.y * 0.5, v.z, 6, 17) > 1.2)
    v.mix(rust, [('weathered_copper', 2), ('oxidized_copper', 2), ('exposed_copper', 1)])
    # bands: a brow band, a crown ring, and a ridge down the front
    v.mix(helm & ((np.abs(v.y - 16.5) < 1) | (np.abs(v.y - 4.5) < 0.6)), [('polished_blackstone_bricks', 3), ('polished_blackstone', 1)])
    v.mix(helm & (np.abs(v.x - c) < 1.1) & (v.z < c) & (v.y > 4), [('polished_blackstone', 1)])
    # rivets along the bands
    rv = helm & (np.abs(np.sin(th * 14)) > 0.93) & ((np.abs(v.y - 18.2) < 0.5) | (np.abs(v.y - 6) < 0.5))
    v.put(rv, 'chiseled_polished_blackstone')
    # the visor: a cross-shaped slit, black inside, with a cold light far back
    front = v.z < c
    slit = front & (((np.abs(v.y - 12.5) < 1.1) & (np.abs(v.x - c) < 7.5)) | ((np.abs(v.x - c) < 0.9) & (v.y > 5) & (v.y < 12)))
    v.clear(slit & helm)
    v.put(inner & ~v.ell(c, 10, c + 1, R - 3.5, 9, R - 3.5) & (v.y < 21), 'black_concrete')
    v.set(c - 4, 12, c + 4, 'sculk_catalyst'); v.set(c + 4, 12, c + 4, 'sculk_catalyst')
    v.set(c - 4, 12, c + 3, 'soul_lantern[hanging=false,waterlogged=false]'); v.set(c + 4, 12, c + 3, 'soul_lantern[hanging=false,waterlogged=false]')
    # breathing holes on one cheek
    for row in range(3):
        for k in range(4):
            a = -2.2 + k * 0.17
            v.clear(v.cyl(c + math.cos(a) * R, c + math.sin(a) * R, 0.6, 6 + row * 2, 7 + row * 2) & helm & False | (helm & (np.abs(v.y - (7 + row * 2)) < 0.5) & (np.abs(th - a) < 0.05) & ((v.x - c) ** 2 + (v.z - c) ** 2 > (R - 1.2) ** 2)))
    # horns curving out and up
    for side in (-1, 1):
        pts = [(c + side * (R - 1), 17, c), (c + side * (R + 6), 18, c - 1.5), (c + side * (R + 11), 23, c - 3), (c + side * (R + 13), 31, c - 3.5), (c + side * (R + 12), 39, c - 2.5), (c + side * (R + 9.5), 44, c - 1)]
        rads = [3.0, 2.6, 2.1, 1.6, 1.0, 0.5]
        for i in range(len(pts) - 1):
            v.mix(v.capsule(pts[i], pts[i + 1], (rads[i], rads[i + 1])), [('bone_block[axis=y]', 3), ('calcite', 1)])
    # sculk creeping up from the ground
    creep = helm & (v.y < 9 + noise3(v.x, v.y, v.z, 4, 23) * 4)
    v.mix(creep & (v.rng.random(v.a.shape) < 0.7), [('sculk', 4), ('sculk_vein[down=false,east=false,north=false,south=false,up=false,west=false,waterlogged=false]', 0)])
    # the chains it was dragged down with, rising into the dark
    for k in range(6):
        a = k * math.pi / 3 + 0.4
        px, pz = int(c + math.cos(a) * (R - 1.5)), int(c + math.sin(a) * (R - 1.5))
        top_y = int(22 + 6 * math.sqrt(max(0, 1 - ((R - 1.5) / R) ** 2)))
        for y in range(top_y, 58):
            v.set(px, y, pz, 'iron_chain[axis=y,waterlogged=false]')
    return v


# ============================================================ V. the Ash: an obelisk, and a buried step pyramid
def obelisk(fallen=False, k=0):
    # k=0: gold cap; k=1: taller, slimmer, a black cap; k=2: short and broad with rings of carving
    v = Vox(17, 64, 17, ('obelisk_fallen%d' if fallen else 'obelisk%d') % k)
    TOP = (44, 54, 34)[k]
    W0 = (3.1, 2.6, 3.6)[k]
    c = 8.5
    steps = np.zeros(v.a.shape, bool)
    for i, hw in enumerate((8, 7, 6)):
        steps |= (np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= i) & (v.y < i + 1)
    v.mix(steps, TUFF, scale=4)
    shaft = np.zeros_like(steps)
    for y in range(3, TOP):
        hw = W0 - (y - 3) * 0.022
        shaft |= (np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= y) & (v.y < y + 1)
    v.mix(shaft, [('polished_tuff', 3), ('tuff_bricks', 1)], scale=6)
    v.mix(shaft & ((v.y % 7) < 1), [('chiseled_tuff', 1)])
    if k == 2:
        v.mix(shaft & (((v.y - 3) % 6) < 1.5), [('chiseled_tuff_bricks', 1), ('chiseled_tuff', 1)])
    v.mix(shaft & (np.abs(v.y - TOP * 0.68) < 2.5) & ((np.abs(np.abs(v.x - c) - 2.6) < 0.6) | (np.abs(np.abs(v.z - c) - 2.6) < 0.6)), [('chiseled_tuff_bricks', 1)])
    pyr = np.zeros_like(steps)
    for y in range(TOP, TOP + 5):
        hw = W0 - 0.7 - (y - TOP) * 0.55
        pyr |= (np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= y) & (v.y < y + 1)
    v.put(pyr, 'gold_block' if k != 1 else 'polished_blackstone')
    v.mix(pyr & (v.rng.random(v.a.shape) < 0.15), [('gilded_blackstone', 1)])
    if fallen:
        # broken off a third of the way up; the top lies in the ash nearby (as its own blocks)
        v.clear(v.y > 17 + noise3(v.x, v.y, v.z, 3, 5) * 1.5)
    return v


def ziggurat():
    v = Vox(45, 22, 45, 'ziggurat')
    c = 22.5
    body = np.zeros(v.a.shape, bool)
    for i in range(6):
        hw = 22 - i * 3.6
        body |= (np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= i * 3) & (v.y < i * 3 + 3)
    v.mix(body, TUFF + [('smooth_stone', 1)], scale=8)
    # the dark band on every tier's lip
    lip = body & ((v.y % 3) >= 2) & ~np.roll(body, -1, axis=1)
    v.mix(lip, [('polished_blackstone_bricks', 1)])
    # a great stair up the front
    stair = (np.abs(v.x - c) <= 3) & (v.z < c) & (v.y < (c - v.z) * -0.85 + 21)
    v.mix(stair & ~body | stair & (np.abs(v.x - c) <= 3) & (v.z < c - 2), [('polished_tuff', 1)])
    # the shrine at the top, its door black
    top = (np.abs(v.x - c) <= 3.5) & (np.abs(v.z - c) <= 3.5) & (v.y >= 18) & (v.y < 22)
    v.mix(top, [('chiseled_tuff_bricks', 1), ('tuff_bricks', 2)])
    v.clear((np.abs(v.x - c) <= 1) & (v.z < c - 1) & (v.y >= 18) & (v.y < 21))
    v.put((np.abs(v.x - c) <= 2.5) & (np.abs(v.z - c) <= 2.5) & (v.y >= 18) & (v.y < 21) & (v.z < c), 0) if False else None
    # braziers at the tier corners
    for hw, y in ((22 - 3.6, 6), (22 - 7.2, 9), (22 - 10.8, 12)):
        for sx in (-1, 1):
            for sz in (-1, 1):
                v.set(int(c + sx * hw), y, int(c + sz * hw), 'campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]')
    return v


# ============================================================ VII. the great gate standing in the lava
def great_gate():
    v = Vox(46, 64, 16, 'great_gate')
    c = 23
    pil = np.zeros(v.a.shape, bool)
    for px in (c - 15, c + 15):
        pil |= v.box(px - 4.5, 0, 3, px + 4.5, 46, 13)
        pil |= v.box(px - 5.5, 0, 2, px + 5.5, 6, 14)  # plinth
        pil |= v.box(px - 5, 44, 2.5, px + 5, 48, 13.5)  # capital
    v.mix(pil, BLACK, scale=7)
    # the arch: a thick pointed band between the pillars
    outer = v.gothic('z', c, 39, 0, 64, 4, 12)
    inner = v.gothic('z', c, 21, 0, 50, 0, 16)
    arch = outer & ~inner & (v.y > 30)
    v.mix(arch, BLACK + [('basalt[axis=y]', 1)], scale=5)
    v.mix(arch & (noise3(v.x, v.y, v.z, 3, 2) > 1.3), [('crying_obsidian', 1)])
    # the keystone: a heart of crying obsidian with magma veins
    v.mix(v.ell(c, 51, 8, 3, 4, 3.5), [('crying_obsidian', 3), ('obsidian', 1)])
    # magma veins up the pillars, as if the lava climbs them
    veins = (pil | arch) & (noise3(v.x * 2, v.y * 0.4, v.z * 2, 4, 21) > 2.3)
    v.put(veins, 'magma_block')
    # chains slung across the opening
    for k in range(-3, 4):
        x = c + k * 3
        y = int(34 + abs(k) * 1.7)
        v.set(x, y, 8, 'iron_chain[axis=x,waterlogged=false]')
    for y in range(26, 38):
        v.set(c, y, 8, 'iron_chain[axis=y,waterlogged=false]')
    v.set(c, 25, 8, 'soul_lantern[hanging=true,waterlogged=false]')
    # soul fire on the capitals
    for px in (c - 15, c + 15):
        for dz in (5, 10):
            v.set(px, 48, dz, 'soul_soil')
            v.set(px, 49, dz, 'soul_fire')
    return v


# ============================================================ more: a drowned bell tower leaning in the lake
def drowned_tower(k=0):
    # k=0: leaning, broken; k=1: upright and taller, its spire still on; k=2: squat, leaning hard, nearly gone
    v = Vox(34, 70, 34, 'drowned_tower%d' % k)
    c = 12
    hw = (5, 4, 6)[k]
    body = np.zeros(v.a.shape, bool)
    lean = (0.16, 0.03, 0.27)[k]
    sx = c + lean * v.y  # the tower leans toward +x
    TOPY = (50, 56, 34)[k]
    body = (np.abs(v.x - sx) <= hw) & (np.abs(v.z - c) <= hw) & (v.y < TOPY)
    hollow = (np.abs(v.x - sx) <= hw - 2) & (np.abs(v.z - c) <= hw - 2) & (v.y > 0)
    # buttressed corners
    corners = (np.abs(np.abs(v.x - sx) - hw) < 1.3) & (np.abs(np.abs(v.z - c) - hw) < 1.3) & (v.y < TOPY - 4)
    shell = (body & ~hollow) | corners
    v.mix(shell, DEEP, scale=7)
    v.mix(shell & ((v.y % 10) < 1), [('polished_blackstone_bricks', 1)])
    # tall pointed openings on every face, two storeys
    for y0 in ((14, 30), (14, 30, 44), (14,))[k]:
        for d in (-1, 1):
            u = v.z - c
            m = (np.abs(u) < 1.6) & (v.y >= y0) & (v.y < y0 + 7) & (np.abs(v.x - (sx + d * (hw - 1))) < 1.3)
            m |= (np.abs(u) < 0.9) & (v.y >= y0 + 7) & (v.y < y0 + 9) & (np.abs(v.x - (sx + d * (hw - 1))) < 1.3)
            v.clear(m)
            m2 = (np.abs(v.x - sx) < 1.6) & (v.y >= y0) & (v.y < y0 + 7) & (np.abs(v.z - (c + d * (hw - 1))) < 1.3)
            m2 |= (np.abs(v.x - sx) < 0.9) & (v.y >= y0 + 7) & (v.y < y0 + 9) & (np.abs(v.z - (c + d * (hw - 1))) < 1.3)
            v.clear(m2)
    # the broken top: ragged, the spire long gone
    if k != 1:
        v.clear(body & (v.y > TOPY - 6 + noise3(v.x, v.y, v.z, 3, 8) * 3.5))
        v.clear(corners & (v.y > TOPY - 9 + noise3(v.x, v.y, v.z, 3, 9) * 4))
    else:
        # the spire: a slate cone, and a little iron cross on top
        v.mix(v.cone(c + lean * TOPY, c, hw + 1.2, 0.3, TOPY, TOPY + 12), [('deepslate_tiles', 3), ('cracked_deepslate_tiles', 1)])
        v.set(int(c + lean * TOPY), TOPY + 12, c, 'iron_bars[east=false,north=false,south=false,waterlogged=false,west=false]')
    # the bell still hangs in the upper storey
    if k != 2:
        bx = int(c + lean * 36)
        for y in range(37, 44):
            v.set(bx, y, c, 'iron_chain[axis=y,waterlogged=false]')
        v.set(bx, 36, c, 'bell[attachment=ceiling,facing=north,powered=false]')
    # drowned rubble round the foot
    rub = (v.y < 3) & ((v.x - c) ** 2 + (v.z - c) ** 2 < 13 ** 2) & (noise3(v.x, v.y * 3, v.z, 3, 10) > 1.0) & ~body
    v.mix(rub, [('cobbled_deepslate', 2), ('deepslate_tiles', 1), ('mossy_cobblestone', 1)])
    return v


# ============================================================ more: a colossal head toppled into the ash
def toppled_head():
    W = 44
    v = Vox(W, 26, 40, 'toppled_head')
    # a calm face, eyes closed; it lies on its right cheek, so the "up" of the face is +x
    cx, cy, cz = 20, 10, 20
    # local face coords: f (forward = -z), u (up = +x), s (side = y)
    u = v.x - cx; sd = v.y - cy; f = -(v.z - cz)
    head = (u / 14) ** 2 + (sd / 11) ** 2 + (f / 12) ** 2 <= 1
    jaw = ((u + 9) / 8) ** 2 + (sd / 9) ** 2 + ((f - 2) / 10) ** 2 <= 1
    nose = ((u - 0.5) / 4.5) ** 2 + (sd / 2.2) ** 2 + ((f - 12.2) / 2.2) ** 2 <= 1
    brow = ((u - 5) / 2.2) ** 2 + (sd / 9.5) ** 2 + ((f - 10) / 2.8) ** 2 <= 1
    lips = ((u + 6) / 1.2) ** 2 + (sd / 4.2) ** 2 + ((f - 11.2) / 1.6) ** 2 <= 1
    cheeks = ((u + 1) / 4) ** 2 + ((np.abs(sd) - 5.5) / 3.5) ** 2 + ((f - 8.5) / 3) ** 2 <= 1
    face = head | jaw | nose | brow | lips | cheeks
    v.mix(face, CALC + [('bone_block[axis=y]', 0.5)], scale=9)
    # closed eyes: two shallow grooves under the brow
    eyes = (np.abs(u - 2.6) < 0.6) & (np.abs(np.abs(sd) - 4.5) < 2.2) & (f > 9.2) & (f < 11.5)
    v.put(eyes & face, 'polished_tuff')
    v.put(((np.abs(u + 6) < 0.5) & (np.abs(sd) < 3.5) & (f > 11.5)) & face, 'polished_tuff')
    # a crown of rays behind the head, some snapped off
    for k in range(9):
        a = -1.2 + k * 0.3
        L = 8 if k % 2 else 11
        if k in (2, 6):
            L = 4
        p0 = (cx + math.cos(a) * 12, cy, cz + 4 + math.sin(a) * 6)
        p1 = (cx + math.cos(a) * (12 + L), cy, cz + 6 + math.sin(a) * (6 + L * 0.5))
        v.mix(v.capsule(p0, p1, (2.2, 0.6)), [('gold_block', 2), ('gilded_blackstone', 1), ('raw_gold_block', 1)])
    # cracks running through, and a broken neck
    cr = face & (np.abs(noise3(v.x, v.y, v.z, 6, 31)) < 0.06)
    v.clear(cr & (v.y > 6))
    v.mix(face & ((u + 15) < 2), [('cracked_stone_bricks', 1), ('tuff', 1)])
    return v


# ============================================================ more: the empty throne in the lava
def throne():
    v = Vox(36, 66, 30, 'throne')
    c = 18
    # three broad steps rising out of the lava
    steps = np.zeros(v.a.shape, bool)
    for i in range(4):
        steps |= v.box(2 + i * 2, 0, 1 + i * 1.5, 34 - i * 2, 6 + i * 2, 29 - i * 1.5)
    v.mix(steps, BLACK, scale=5)
    seat = v.box(c - 7, 14, 8, c + 7, 18, 22)
    back = v.box(c - 8, 14, 19, c + 8, 48, 24)
    v.clear(v.box(c - 5, 18, 8, c + 5, 40, 19))
    arms = (v.box(c - 9, 14, 7, c - 6, 24, 22) | v.box(c + 6, 14, 7, c + 9, 24, 22))
    # the back narrows into a pointed crest with spikes
    crest = v.gothic('z', c, 16, 40, 16, 19, 24)
    spikes = np.zeros_like(steps)
    for k in range(-3, 4):
        x = c + k * 2.6
        top = 64 - abs(k) * 2.8
        spikes |= v.capsule((x, 46 - abs(k) * 1.5, 21.5), (x + (k * 0.6), top, 21.5), (1.5, 0.3))
    body = seat | back | arms | crest | spikes
    v.mix(body, [('polished_blackstone', 4), ('polished_blackstone_bricks', 2), ('chiseled_polished_blackstone', 1)], scale=6)
    v.mix(spikes, [('blackstone', 2), ('gilded_blackstone', 1)])
    # a sunken panel of crying obsidian in the back, and magma where the throne meets the steps
    v.mix(v.box(c - 4, 24, 18.5, c + 4, 40, 19.5), [('crying_obsidian', 2), ('obsidian', 1)])
    v.put(v.box(c - 9, 13, 6, c + 9, 14, 23) & (noise3(v.x, v.y, v.z, 3, 2) > 0.3), 'magma_block')
    # lavafalls pouring from the armrests' lions' mouths are left out (they would flood); soul fire burns there instead
    for x in (c - 7.5, c + 7.5):
        v.set(int(x), 24, 8, 'soul_soil'); v.set(int(x), 25, 8, 'soul_fire')
    # a long carpet of red up the steps to the empty seat
    v.put(v.box(c - 2, 6, 1, c + 2, 15, 9) & ~np.roll(v.solid(), -1, axis=1) & v.solid(), 'red_wool')
    return v


# ============================================================ IV. a ring of monoliths round a black altar, deep in the Hollow
def monolith_ring(k=0):
    # k=0: deepslate and sculk (the Hollow); k=1: mossy stone and lanterns (the Deep Stone)
    v = Vox(41, 26, 41, 'monolith_ring%d' % k)
    if k == 1:
        pass
    mat_floor = [('deepslate_tiles', 3), ('cracked_deepslate_tiles', 2), ('polished_deepslate', 1)] if k == 0 else [('stone_bricks', 3), ('mossy_stone_bricks', 2), ('cracked_stone_bricks', 1)]
    mat_stone = [('deepslate_bricks', 3), ('polished_deepslate', 2), ('cobbled_deepslate', 1)] if k == 0 else [('stone', 3), ('mossy_cobblestone', 2), ('andesite', 1)]
    c = 20.5
    floor = ((v.x - c) ** 2 + (v.z - c) ** 2 <= 16.5 ** 2) & (v.y < 1)
    v.mix(floor, mat_floor, scale=4)
    v.mix(floor & (np.abs(np.hypot(v.x - c, v.z - c) - 8) < 0.7), [('chiseled_deepslate', 1)])
    for k in range(8):
        a = k * math.pi / 4 + 0.2
        px, pz = c + math.cos(a) * 13.5, c + math.sin(a) * 13.5
        h = 15 + (k * 7 % 5) * 2 - (6 if k == 3 else 0)
        # each stone leans a little inward, like it is listening to the middle
        lean = 0.07
        u = v.x - (px - math.cos(a) * lean * v.y)
        w = v.z - (pz - math.sin(a) * lean * v.y)
        ca, sa = math.cos(a), math.sin(a)
        r_ = u * ca + w * sa
        t_ = -u * sa + w * ca
        stone = (np.abs(r_) <= 1.4) & (np.abs(t_) <= 2.6 - v.y * 0.03) & (v.y >= 0) & (v.y < h)
        v.mix(stone, mat_stone, scale=5)
        # a groove down the inner face: sculk in the Hollow, moss in the Deep Stone
        v.mix(stone & (np.abs(t_) < 0.5) & (r_ < -0.9), [('sculk', 1)] if k == 0 else [('moss_block', 1)])
        v.set(int(px), h, int(pz), 'chiseled_deepslate' if k == 0 else 'lantern[hanging=false,waterlogged=false]')
    # the altar and its candles
    v.mix(v.box(c - 2.5, 1, c - 1.5, c + 2.5, 3, c + 1.5), [('polished_blackstone', 2), ('chiseled_polished_blackstone', 1)])
    v.set(int(c), 3, int(c), 'sculk_catalyst' if k == 0 else 'lodestone')
    for (dx, dz) in ((-2, -1), (2, 1), (-2, 1), (2, -1)):
        v.set(int(c + dx), 3, int(c + dz), 'black_candle[candles=3,lit=true,waterlogged=false]')
    # bones scattered round the floor
    for i in range(14):
        a = v.rng.uniform(0, 6.28); r = v.rng.uniform(4, 15)
        v.set(int(c + math.cos(a) * r), 1, int(c + math.sin(a) * r), 'bone_block[axis=x]' if i % 2 else 'bone_block[axis=z]')
    return v


# ============================================================ a colossal sword driven into the ground
def giant_sword(rusted=False, k=0):
    # k=0: a straight blade; k=1: a curved, single-edged blade, leaning hard; k=2: snapped, only the stump of the blade left
    v = Vox(34, 66, 22, ('giant_sword_rust%d' if rusted else 'giant_sword%d') % k)
    c, cz = 15, 11
    tilt = (0.2, 0.34, 0.1)[k]  # leans toward +x as it rises
    X = v.x - (c + tilt * v.y + (np.sin(v.y / 44 * math.pi) * 3.2 if k == 1 else 0))
    Z = v.z - cz
    tip = 0
    guard_y = 44
    # the blade: diamond section, narrowing to a point at the bottom, with a dark fuller
    half_w = np.clip(3.3 - np.maximum(0, 10 - v.y) * 0.3, 0, None)
    blade = (np.abs(X) <= half_w) & (np.abs(Z) <= 2.1 - np.abs(X) / max(1e-6, 3.3) * 1.3) & (v.y < guard_y)
    edge = blade & (np.abs(X) > half_w - 1.0)
    fuller = blade & (np.abs(X) < 0.7) & (v.y > 10) & (v.y < guard_y - 3)
    if rusted:
        v.mix(blade, [('weathered_copper', 2), ('oxidized_copper', 1), ('exposed_copper', 1), ('tuff', 1)], scale=5)
        v.mix(edge, [('weathered_copper', 1), ('tuff', 1)])
    else:
        v.mix(blade, [('iron_block', 4), ('smooth_stone', 1)], scale=6)
        v.mix(edge, [('smooth_quartz', 2), ('calcite', 1)])
    v.mix(fuller, [('polished_andesite', 1)] if not rusted else [('polished_tuff', 1)])
    # the crossguard, swept down at the ends
    guard = (np.abs(X) <= 11) & (np.abs(Z) <= 1.6) & (v.y >= guard_y - (np.abs(X) > 7) * (np.abs(X) - 7) * 0.6) & (v.y < guard_y + 2.4 - (np.abs(X) > 7) * (np.abs(X) - 7) * 0.6)
    v.mix(guard, [('polished_blackstone', 3), ('polished_blackstone_bricks', 1)])
    v.put(guard & (np.abs(X) > 10.2), 'gold_block')
    v.put((np.abs(X) <= 1.6) & (np.abs(Z) <= 1.8) & (v.y >= guard_y) & (v.y < guard_y + 3), 'gilded_blackstone')
    # the grip wrapped in dark leather, and a heavy pommel
    grip = (np.abs(X) <= 1.2) & (np.abs(Z) <= 1.2) & (v.y >= guard_y + 2) & (v.y < guard_y + 15)
    v.mix(grip, [('dark_oak_wood[axis=y]', 3), ('stripped_dark_oak_wood[axis=y]', 1)])
    v.put(grip & ((v.y.astype(int) % 3) == 0), 'black_wool')
    pom = ((X) ** 2 / 6.0 + (v.y - (guard_y + 17)) ** 2 / 5.5 + Z ** 2 / 3.2) <= 1
    v.put(pom, 'gold_block' if not rusted else 'raw_gold_block')
    v.set(int(c + tilt * (guard_y + 17)), guard_y + 17, cz - 2, 'redstone_block' if not rusted else 'crying_obsidian')
    if k == 2:
        # the blade snapped: the hilt half is gone, only the jagged stump stands in the ground
        v.clear(v.y > 20 + noise3(v.x * 2, v.y, v.z * 2, 2, 31) * 2.5)
    return v


# ============================================================ I. a rotten pier running out into the black water, lanterns on its posts
def pier(k=0):
    L = (34, 24)[k]
    v = Vox(11, 18, L + 2, 'pier%d' % k)
    c = 5
    for z in range(0, L, 4):
        for side in (-1, 1):
            if v.rng.random() < (0.15 if k == 0 else 0.35):
                continue
            hgt = 12 + v.rng.integers(-2, 3)
            v.mix(v.cyl(c + side * 3, z + 0.5, 0.6, 0, hgt), [('dark_oak_log[axis=y]', 3), ('stripped_dark_oak_log[axis=y]', 1)])
            if z % 8 == 0:
                v.set(c + side * 3, hgt, z, 'iron_chain[axis=y,waterlogged=false]')
                v.set(c + side * 3, hgt - 1, z, 'soul_lantern[hanging=true,waterlogged=false]')
    deck = v.box(c - 3.5, 9, 0, c + 3.5, 10, L)
    deck &= noise3(v.x * 2, v.y, v.z, 3, 7 + k) < (1.0 if k == 0 else 0.3)  # planks fallen through
    v.mix(deck, [('dark_oak_planks', 3), ('spruce_planks', 1), ('dark_oak_slab[type=top,waterlogged=false]', 1)])
    # a rail on one side, a moored skeleton of a boat at the end
    v.put(v.box(c + 3, 10, 0, c + 4, 11, L) & (noise3(v.x, v.y, v.z * 2, 3, 3) < 0.6), 'dark_oak_fence[east=false,north=false,south=false,waterlogged=false,west=false]')
    v.set(c, 10, L - 2, 'barrel[facing=up,open=false]')
    v.set(c - 1, 10, L - 2, 'barrel[facing=up,open=false]')
    return v


# ============================================================ V. a miners' camp in a cavern: a tent, a cart, lamps, a barrel of food
def miner_camp(k=0):
    v = Vox(23, 10, 23, 'miner_camp%d' % k)
    c = 11
    v.mix(v.box(1, 0, 1, 22, 1, 22) & (noise3(v.x, v.y, v.z, 4, 2 + k) < 1.3), [('gravel', 2), ('cobblestone', 2), ('dirt_path', 1), ('stone', 2)])
    # the tent: a wool ridge tent on a frame of fence posts
    tx, tz = c - 3, c - 4
    tent = (v.z >= tz) & (v.z < tz + 8) & (v.y >= 1) & (v.y < 5.5 - np.abs(v.x - tx) * 1.1) & (np.abs(v.x - tx) <= 4)
    shell = tent & ~((v.z >= tz + 1) & (v.y < 4.5 - np.abs(v.x - tx) * 1.1) & (np.abs(v.x - tx) <= 3))
    v.mix(shell, [('white_wool', 2), ('light_gray_wool', 2), ('brown_wool', 1)] if k != 1 else [('brown_wool', 2), ('green_wool', 1), ('light_gray_wool', 1)])
    v.clear((np.abs(v.x - tx) <= 1) & (v.z < tz + 1) & (v.y < 4))
    v.set(tx, 1, tz + 5, 'light_gray_carpet')
    v.set(tx + 1, 1, tz + 6, 'barrel[facing=up,open=false]')
    # the fire, logs round it, a cooking pot
    fx, fz = c + 3, c + 2
    v.set(fx, 1, fz, 'campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]')
    for (dx, dz, ax) in ((0, -2, 'x'), (2, 0, 'z'), (0, 2, 'x')):
        v.set(fx + dx, 1, fz + dz, 'stripped_spruce_log[axis=%s]' % ax)
    v.set(fx - 2, 1, fz, 'cauldron')
    # a rail line with a cart-full of ore, a pile of rubble, pickaxe racks
    for z in range(2, 21):
        v.set(c + 7, 1, z, 'rail[shape=north_south,waterlogged=false]')
    v.set(c + 7, 1, 8, 'air')
    v.mix(v.box(c + 6, 1, 7, c + 9, 3, 10), [('coal_ore', 2), ('iron_ore', 2), ('stone', 2), ('copper_ore', 1)])
    for (px, pz) in ((2, 2), (20, 3), (3, 19), (19, 19)):
        v.put(v.cyl(px, pz, 0.6, 1, 5), 'spruce_fence[east=false,north=false,south=false,waterlogged=false,west=false]')
        v.set(px, 5, pz, 'lantern[hanging=false,waterlogged=false]')
    v.set(c - 7, 1, c + 6, 'barrel[facing=up,open=false]')
    v.set(c - 7, 2, c + 6, 'lantern[hanging=false,waterlogged=false]')
    v.set(c - 6, 1, c + 6, 'chest[facing=north,type=single,waterlogged=false]')
    if k == 2:
        # a second, collapsed tent and a crate stack
        v.mix(v.box(c + 1, 1, c - 9, c + 6, 2, c - 5), [('white_wool', 1), ('light_gray_wool', 1)])
        v.mix(v.box(c - 9, 1, c - 9, c - 6, 3, c - 7), [('barrel[facing=up,open=false]', 1), ('spruce_planks', 2)])
    return v


# ============================================================ V. a stretch of old mine gallery: timber frames, rails, lanterns, a cave-in
def mine_gallery(k=0):
    L = 30
    v = Vox(9, 9, L, 'mine_gallery%d' % k)
    c = 4
    for z in range(0, L, 5):
        if k == 1 and z > 18:
            break
        v.put(v.box(c - 3, 0, z, c - 2, 6, z + 1), 'dark_oak_log[axis=y]')
        v.put(v.box(c + 2, 0, z, c + 3, 6, z + 1), 'dark_oak_log[axis=y]')
        v.put(v.box(c - 3, 6, z, c + 3, 7, z + 1), 'dark_oak_log[axis=x]')
        v.set(c, 5, z, 'iron_chain[axis=y,waterlogged=false]') if z % 10 == 0 else None
        if z % 10 == 0:
            v.set(c, 4, z, 'lantern[hanging=true,waterlogged=false]')
    for z in range(L if k == 0 else 20):
        v.set(c, 0, z, 'rail[shape=north_south,waterlogged=false]' if (z * 7) % 11 else 'air')
    if k == 1:
        # the cave-in: the roof came down and filled the far end
        heap = v.box(0, 0, 19, 9, 8, L) & (v.y < 8 - (v.z - 19) * -0.2 - np.abs(v.x - c) * 0.6 + noise3(v.x, v.y, v.z, 2, 4) * 1.5)
        v.mix(heap, [('cobblestone', 3), ('gravel', 2), ('stone', 2), ('dark_oak_planks', 1)])
    v.set(c - 1, 0, 3, 'barrel[facing=up,open=false]')
    return v


ALL = {}
for k in range(3):
    ALL['lake/ferryman%d' % k] = (lambda k=k: ferryman(k), None, 4671)
    ALL['lake/drowned_tower%d' % k] = (lambda k=k: drowned_tower(k), None, 4671)
    ALL['forest/cathedral%d' % k] = (lambda k=k: cathedral(False, k), 'snow', 4671)
    ALL['ridge/monastery%d' % k] = (lambda k=k: monastery(k), 'snow', 4671)
    ALL['ash/obelisk%d' % k] = (lambda k=k: obelisk(False, k), 'ash', 4671)
    ALL['ridge/giant_sword%d' % k] = (lambda k=k: giant_sword(False, k), 'snow', 4671)
    ALL['ash/giant_sword%d' % k] = (lambda k=k: giant_sword(True, k), 'ash', 4671)
    ALL['caves/miner_camp%d' % k] = (lambda k=k: miner_camp(k), None, 4671)
for k in range(2):
    ALL['forest/chapel%d' % k] = (lambda k=k: cathedral(True, k * 2), 'snow', 4671)
    ALL['sky/chapel_hanging%d' % k] = (lambda k=k: cathedral(True, k), 'flip', 4671)
    ALL['sky/monastery_hanging%d' % k] = (lambda k=k: monastery(k), 'flip', 4671)
    ALL['ash/obelisk_broken%d' % k] = (lambda k=k: obelisk(True, k), 'ash', 4671)
    ALL['lake/pier%d' % k] = (lambda k=k: pier(k), None, 4671)
    ALL['caves/mine_gallery%d' % k] = (lambda k=k: mine_gallery(k), None, 4671)
ALL['hollow/monolith_ring'] = (lambda: monolith_ring(0), None, 4671)
ALL['caves/monolith_ring'] = (lambda: monolith_ring(1), None, 4671)
ALL['hollow/chained_head'] = (chained_head, None, 4671)
ALL['caves/chained_head'] = (chained_head, None, 4671)
ALL['ash/ziggurat'] = (ziggurat, 'ash', 4671)
ALL['lava/great_gate'] = (great_gate, None, 4671)
ALL['lava/throne'] = (throne, None, 4671)

if __name__ == '__main__':
    import pipeline as pl
    out = sys.argv[1]
    pl.OUT = out
    names = sys.argv[2:] or list(ALL)
    keep = {}
    for n in names:
        fn, variant, dv = ALL[n]
        b = fn().to_build()
        if variant == 'snow':
            b = pl.snow_cover(b)
        elif variant == 'ash':
            b = pl.remap(b, pl.ashen)
        elif variant == 'flip':
            b = pl.upside_down(b)
        os.makedirs(os.path.join(out, n.split('/')[0]), exist_ok=True)
        keep[n] = pl.write(b, n, dv, lights=True)
    pickle.dump(keep, open('/home/claude/schem/own_builds.pkl', 'wb'))
