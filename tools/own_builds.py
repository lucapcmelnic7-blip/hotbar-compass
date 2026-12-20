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
def ferryman():
    v = Vox(36, 58, 36, 'ferryman')
    cx, cz = 18, 19
    th = angle(v, cx, cz)
    # the robe: a long bell of cloth with deep folds, flaring at the hem
    t = np.clip(v.y / 31, 0, 1)
    r = (6.9 - 3.0 * t + np.where(v.y < 6, (6 - v.y) * 0.4, 0) + np.where(v.y > 17, -0.6, 0)) * (1 + 0.095 * np.sin(9 * th + v.y * 0.07))
    robe = ((v.x - cx) ** 2 + (v.z - cz) ** 2 <= r * r) & (v.y < 31)
    shoulders = v.ell(cx, 31, cz, 6.8, 3.6, 4.6)
    hood = v.ell(cx, 37.5, cz - 0.6, 4.4, 5.8, 4.8) | v.cone(cx, cz + 2.2, 2.4, 0.3, 40, 46)
    face = v.ell(cx, 36.6, cz - 4.3, 2.7, 3.4, 2.9)
    # right arm forward, holding the staff; left arm hanging in its sleeve
    sleeve_r = v.capsule((cx + 5.2, 31, cz), (cx + 6.2, 24.5, cz - 6.4), (2.7, 1.9))
    sleeve_l = v.capsule((cx - 5.4, 31, cz), (cx - 6.6, 19, cz + 0.5), (2.8, 2.2))
    hand = v.ell(cx + 6.2, 24.2, cz - 7.4, 1.4, 1.6, 1.4)
    sx, sz = cx + 6.4, cz - 7.6
    staff = v.capsule((sx, 0, sz), (sx, 51, sz), 0.75)
    crook = v.capsule((sx, 51, sz), (sx, 54, sz - 1.5), 0.75) | v.capsule((sx, 54, sz - 1.5), (sx, 53.5, sz - 4.5), 0.75) | v.capsule((sx, 53.5, sz - 4.5), (sx, 51.5, sz - 5.5), 0.7)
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
    lx, lz = int(sx), int(sz - 5.5)
    for y in range(47, 51):
        v.set(lx, y, lz, 'iron_chain[axis=y,waterlogged=false]')
    v.set(lx, 46, lz, 'soul_lantern[hanging=true,waterlogged=false]')
    v.clear(v.box(0, 0, 0, 36, 0.01, 36))
    # hidden lights, so the figure stands out of the black fog: a cold glow on its front and round the lantern
    glow = 'light[level=15,waterlogged=false]'
    pts = [(lx, 44, lz), (lx, 41, lz - 1), (cx, 37, int(cz - 6)), (cx, 41, int(cz - 5))]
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
def cathedral(small=False):
    W, L = (17, 34) if small else (25, 58)
    H = 46 if small else 74
    v = Vox(W + 10, H, L + 6, 'chapel' if small else 'cathedral')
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
    hole = roof & (noise3(v.x, v.y, v.z, 9, 7) + (v.z - z0) / L * 1.6 > 1.6)
    v.clear(hole)
    rub = v.box(x0 + 2, 1, z0 + 2, x1 - 2, 3, z1 - 2) & (noise3(v.x, v.y * 3, v.z, 4, 9) > 1.2)
    v.mix(rub, [('cobblestone', 2), ('deepslate_tiles', 1), ('cracked_stone_bricks', 1)])
    return v


# ============================================================ II. a mountain monastery spire
def monastery():
    v = Vox(34, 62, 34, 'monastery')
    c = 17
    # a crag of rock it stands on (the Ridge carries it down to the slope)
    rock = v.ell(c, 6, c, 15, 12, 14) & (v.y < 12) & (noise3(v.x, v.y, v.z, 6, 3) > -0.8)
    v.mix(rock, [('stone', 4), ('andesite', 2), ('cobblestone', 1), ('snow_block', 1)], scale=5)
    v.put(rock & (v.y >= 10.5), 'snow_block')
    # the tower: square, tapering, with a lantern room and a needle roof
    t0 = 11
    tower = np.zeros_like(rock)
    for y in range(t0, 46):
        hw = 4.5 - (y - t0) * 0.03
        tower |= (np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= y) & (v.y < y + 1)
    hollow = (np.abs(v.x - c) <= 2.6) & (np.abs(v.z - c) <= 2.6) & (v.y > t0) & (v.y < 46)
    v.mix(tower & ~hollow, STONE, scale=6)
    v.mix(tower & ~hollow & ((v.y % 9) < 1), CALC)
    # corner quoins of darker stone
    v.mix(tower & ~hollow & (np.abs(np.abs(v.x - c) - 4.3) < 0.7) & (np.abs(np.abs(v.z - c) - 4.3) < 0.7), [('polished_andesite', 1), ('deepslate_bricks', 1)])
    # narrow windows up the shaft
    for y in range(t0 + 4, 40, 8):
        for ax in ('x', 'z'):
            for d in (-1, 1):
                if ax == 'x':
                    v.clear((np.abs(v.z - c) < 0.6) & (v.y >= y) & (v.y < y + 3) & (np.abs(v.x - (c + d * 4)) < 1.2))
                else:
                    v.clear((np.abs(v.x - c) < 0.6) & (v.y >= y) & (v.y < y + 3) & (np.abs(v.z - (c + d * 4)) < 1.2))
    # the bell room: open arches, a wooden balcony round it, and the bell
    br = (np.abs(v.x - c) <= 4.5) & (np.abs(v.z - c) <= 4.5) & (v.y >= 46) & (v.y < 52)
    pillars = br & (np.abs(np.abs(v.x - c) - 3.8) < 0.8) & (np.abs(np.abs(v.z - c) - 3.8) < 0.8)
    v.mix(pillars, [('polished_andesite', 1)])
    v.mix((np.abs(v.x - c) <= 6.5) & (np.abs(v.z - c) <= 6.5) & (v.y >= 45) & (v.y < 46), [('spruce_planks', 1)])
    rail = (np.abs(v.x - c) <= 6.5) & (np.abs(v.z - c) <= 6.5) & ((np.abs(v.x - c) > 5.6) | (np.abs(v.z - c) > 5.6)) & (v.y >= 46) & (v.y < 47)
    v.put(rail, 'spruce_fence')
    v.set(c, 49, c, 'bell[attachment=ceiling,facing=north,powered=false]')
    v.set(c, 46, c, 'soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]')
    # a steep pyramid roof with a long needle
    for y in range(52, 61):
        hw = 6.3 - (y - 52) * 0.75
        v.mix((np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= y) & (v.y < y + 1) & ((np.abs(v.x - c) > hw - 1.3) | (np.abs(v.z - c) > hw - 1.3) | (y > 58)), [('dark_oak_planks', 3), ('spruce_planks', 1)])
    v.put(v.cyl(c, c, 0.5, 60, 62), 'lightning_rod[facing=up,powered=false,waterlogged=false]')
    # a low hall against the tower with a lean roof, snow will cover it
    hall = v.box(c + 4, t0, c - 4, c + 13, t0 + 6, c + 5)
    v.mix(hall & ~v.box(c + 5, t0 + 1, c - 3, c + 12, t0 + 6, c + 4), STONE, scale=5)
    lean = v.box(c + 3, t0 + 6, c - 5, c + 14, t0 + 9, c + 6) & (v.y < t0 + 9 - (v.x - (c + 3)) * 0.27) & (v.y >= t0 + 8 - (v.x - (c + 3)) * 0.27)
    v.mix(lean, [('spruce_planks', 2), ('dark_oak_planks', 1)])
    v.clear(v.box(c + 12, t0 + 1, c - 1, c + 13, t0 + 4, c + 1))
    v.set(c + 12, t0 + 4, c, 'lantern[hanging=false,waterlogged=false]')
    # the door into the tower
    v.clear(v.box(c - 5, t0 + 1, c - 1, c - 3, t0 + 4, c + 1))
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
def obelisk(fallen=False):
    v = Vox(17, 52, 17, 'obelisk_fallen' if fallen else 'obelisk')
    c = 8.5
    steps = np.zeros(v.a.shape, bool)
    for i, hw in enumerate((8, 7, 6)):
        steps |= (np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= i) & (v.y < i + 1)
    v.mix(steps, TUFF, scale=4)
    shaft = np.zeros_like(steps)
    for y in range(3, 44):
        hw = 3.1 - (y - 3) * 0.022
        shaft |= (np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= y) & (v.y < y + 1)
    v.mix(shaft, [('polished_tuff', 3), ('tuff_bricks', 1)], scale=6)
    v.mix(shaft & ((v.y % 7) < 1), [('chiseled_tuff', 1)])
    v.mix(shaft & (np.abs(v.y - 30) < 2.5) & ((np.abs(np.abs(v.x - c) - 2.6) < 0.6) | (np.abs(np.abs(v.z - c) - 2.6) < 0.6)), [('chiseled_tuff_bricks', 1)])
    pyr = np.zeros_like(steps)
    for y in range(44, 49):
        hw = 2.4 - (y - 44) * 0.55
        pyr |= (np.abs(v.x - c) <= hw) & (np.abs(v.z - c) <= hw) & (v.y >= y) & (v.y < y + 1)
    v.put(pyr, 'gold_block')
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
def drowned_tower():
    v = Vox(30, 60, 30, 'drowned_tower')
    c = 12
    hw = 5
    body = np.zeros(v.a.shape, bool)
    lean = 0.16
    sx = c + lean * v.y  # the tower leans toward +x
    body = (np.abs(v.x - sx) <= hw) & (np.abs(v.z - c) <= hw) & (v.y < 50)
    hollow = (np.abs(v.x - sx) <= hw - 2) & (np.abs(v.z - c) <= hw - 2) & (v.y > 0)
    # buttressed corners
    corners = (np.abs(np.abs(v.x - sx) - hw) < 1.3) & (np.abs(np.abs(v.z - c) - hw) < 1.3) & (v.y < 46)
    shell = (body & ~hollow) | corners
    v.mix(shell, DEEP, scale=7)
    v.mix(shell & ((v.y % 10) < 1), [('polished_blackstone_bricks', 1)])
    # tall pointed openings on every face, two storeys
    for y0 in (14, 30):
        for d in (-1, 1):
            u = v.z - c
            m = (np.abs(u) < 1.6) & (v.y >= y0) & (v.y < y0 + 7) & (np.abs(v.x - (sx + d * (hw - 1))) < 1.3)
            m |= (np.abs(u) < 0.9) & (v.y >= y0 + 7) & (v.y < y0 + 9) & (np.abs(v.x - (sx + d * (hw - 1))) < 1.3)
            v.clear(m)
            m2 = (np.abs(v.x - sx) < 1.6) & (v.y >= y0) & (v.y < y0 + 7) & (np.abs(v.z - (c + d * (hw - 1))) < 1.3)
            m2 |= (np.abs(v.x - sx) < 0.9) & (v.y >= y0 + 7) & (v.y < y0 + 9) & (np.abs(v.z - (c + d * (hw - 1))) < 1.3)
            v.clear(m2)
    # the broken top: ragged, the spire long gone
    v.clear(body & (v.y > 44 + noise3(v.x, v.y, v.z, 3, 8) * 3.5))
    v.clear(corners & (v.y > 41 + noise3(v.x, v.y, v.z, 3, 9) * 4))
    # the bell still hangs in the upper storey
    bx = int(c + lean * 36)
    for y in range(37, 44):
        v.set(bx, y, c, 'iron_chain[axis=y,waterlogged=false]')
    v.set(bx, 36, c, 'bell[attachment=ceiling,facing=north,powered=false]')
    v.set(bx, 35, c, 'air')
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
def monolith_ring():
    v = Vox(41, 26, 41, 'monolith_ring')
    c = 20.5
    floor = ((v.x - c) ** 2 + (v.z - c) ** 2 <= 16.5 ** 2) & (v.y < 1)
    v.mix(floor, [('deepslate_tiles', 3), ('cracked_deepslate_tiles', 2), ('polished_deepslate', 1)], scale=4)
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
        v.mix(stone, [('deepslate_bricks', 3), ('polished_deepslate', 2), ('cobbled_deepslate', 1)], scale=5)
        # a groove of glowing lichen-free sculk veins down the inner face
        v.mix(stone & (np.abs(t_) < 0.5) & (r_ < -0.9), [('sculk', 1)])
        # a capstone lintel on every other pair
        v.set(int(px), h, int(pz), 'chiseled_deepslate')
    # the altar and its candles
    v.mix(v.box(c - 2.5, 1, c - 1.5, c + 2.5, 3, c + 1.5), [('polished_blackstone', 2), ('chiseled_polished_blackstone', 1)])
    v.set(int(c), 3, int(c), 'sculk_catalyst')
    for (dx, dz) in ((-2, -1), (2, 1), (-2, 1), (2, -1)):
        v.set(int(c + dx), 3, int(c + dz), 'black_candle[candles=3,lit=true,waterlogged=false]')
    # bones scattered round the floor
    for i in range(14):
        a = v.rng.uniform(0, 6.28); r = v.rng.uniform(4, 15)
        v.set(int(c + math.cos(a) * r), 1, int(c + math.sin(a) * r), 'bone_block[axis=x]' if i % 2 else 'bone_block[axis=z]')
    return v


# ============================================================ a colossal sword driven into the ground
def giant_sword(rusted=False):
    v = Vox(30, 66, 22, 'giant_sword_rust' if rusted else 'giant_sword')
    c, cz = 15, 11
    tilt = 0.2  # leans toward +x as it rises
    X = v.x - (c + tilt * v.y)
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
    return v


ALL = {
    'lake/ferryman': (ferryman, None, 4671),
    'forest/cathedral': (cathedral, 'snow', 4671),
    'forest/chapel': (lambda: cathedral(True), 'snow', 4671),
    'ridge/monastery': (monastery, 'snow', 4671),
    'hollow/chained_head': (chained_head, None, 4671),
    'ash/obelisk': (obelisk, 'ash', 4671),
    'ash/obelisk_broken': (lambda: obelisk(True), 'ash', 4671),
    'ash/ziggurat': (ziggurat, 'ash', 4671),
    'lava/great_gate': (great_gate, None, 4671),
    'sky/chapel_hanging': (lambda: cathedral(True), 'flip', 4671),
    'lake/drowned_tower': (drowned_tower, None, 4671),
    'lava/throne': (throne, None, 4671),
    'hollow/monolith_ring': (monolith_ring, None, 4671),
    'ridge/giant_sword': (giant_sword, 'snow', 4671),
    'ash/giant_sword': (lambda: giant_sword(True), 'ash', 4671),
    'sky/monastery_hanging': (monastery, 'flip', 4671),
}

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
