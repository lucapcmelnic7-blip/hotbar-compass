"""The Demon's Maw at a third of its size: every 3x3x3 cell becomes one block (its commonest solid, if the cell is solid enough)."""
import sys, os, collections
import numpy as np, nbtlib
sys.path.insert(0, os.path.dirname(__file__))
import pipeline as P
from schem import Build

def load_nbt(path):
    f = nbtlib.load(path)
    W, H, L = [int(v) for v in f['size']]
    pal = []
    for c in f['palette']:
        n = str(c['Name'])
        if 'Properties' in c:
            n += '[' + ','.join(f'{k}={v}' for k, v in c['Properties'].items()) + ']'
        pal.append(n)
    air = len(pal); pal.append('minecraft:air')
    b = np.full((H, L, W), air, dtype=np.int32)
    for e in f['blocks']:
        x, y, z = [int(v) for v in e['pos']]
        b[y, z, x] = int(e['state'])
    return Build(b, pal, 'maw'), int(f['DataVersion'])

def full(s):
    """A block that reads well at small size: stairs, slabs and walls become their full block."""
    n = P.base(s)
    for suf, rep in (('_brick_stairs', '_bricks'), ('_brick_slab', '_bricks'), ('_brick_wall', '_bricks'), ('_stairs', ''), ('_slab', ''), ('_wall', '')):
        if n.endswith(suf):
            n = n[:-len(suf)] + rep
            break
    fix = {'polished_blackstone_bricks': 'polished_blackstone_bricks', 'stone_bricks': 'stone_bricks', 'quartz': 'quartz_block',
           'smooth_quartz': 'smooth_quartz', 'oak': 'oak_planks', 'spruce': 'spruce_planks', 'dark_oak': 'dark_oak_planks', 'cobbled_deepslate': 'cobbled_deepslate',
           'blackstone': 'blackstone', 'deepslate_brick': 'deepslate_bricks', 'deepslate_tile': 'deepslate_tiles', 'nether_brick': 'nether_bricks',
           'red_nether_brick': 'red_nether_bricks', 'mud_brick': 'mud_bricks', 'end_stone_brick': 'end_stone_bricks', 'polished_blackstone_brick': 'polished_blackstone_bricks'}
    n = fix.get(n, n)
    if n.endswith('_log') or n.endswith('_wood') or n in ('basalt', 'polished_basalt', 'bone_block', 'quartz_pillar'):
        return 'minecraft:' + n
    return 'minecraft:' + n

b, dv = load_nbt(os.environ["MAW"])
H, L, W = b.blocks.shape
air = b.air_ids()
k = 3
nh, nl, nw = (H + k - 1) // k, (L + k - 1) // k, (W + k - 1) // k
out = np.zeros((nh, nl, nw), dtype=np.int32)
pal = ['minecraft:air']; idx = {'minecraft:air': 0}
light = ('lantern', 'glowstone', 'shroomlight', 'torch', 'soul_lantern', 'sea_lantern', 'candle', 'magma_block', 'lava', 'fire', 'soul_fire', 'jack_o_lantern', 'redstone_lamp')
for y in range(nh):
    for z in range(nl):
        for x in range(nw):
            cell = b.blocks[y*k:(y+1)*k, z*k:(z+1)*k, x*k:(x+1)*k].ravel()
            sol = [int(c) for c in cell if int(c) not in air]
            if len(sol) < 5:
                # keep the eyes' and mouth's glow even when thin
                lit = [s for s in sol if any(t in P.base(b.palette[s]) for t in light)]
                if not lit:
                    continue
                sol = lit
            cnt = collections.Counter(full(b.palette[s]) for s in sol)
            lit = [s for s in cnt if any(t in P.base(s) for t in light)]
            name = lit[0] if lit and cnt[lit[0]] >= 2 else cnt.most_common(1)[0][0]
            if P.base(name) in ('torch', 'wall_torch', 'lantern', 'soul_lantern', 'candle', 'fire', 'soul_fire'):
                name = 'minecraft:shroomlight' if 'soul' not in name else 'minecraft:sea_lantern'
            if name not in idx:
                idx[name] = len(pal); pal.append(name)
            out[y, z, x] = idx[name]
# close pinholes in the thin shell of the face: a cell left empty with solid on both sides along two axes is filled
from scipy import ndimage
solid = out > 0
closed = ndimage.binary_closing(solid, structure=np.ones((2, 2, 2)), iterations=1)
# never fill the big open mouth and passage: only cells that touch at least 14 of 26 solid neighbours
nbr = ndimage.convolve(solid.astype(np.int32), np.ones((3, 3, 3), dtype=np.int32), mode='constant') - solid
fill = closed & ~solid & (nbr >= 14)
for y, z, x in zip(*np.where(fill)):
    win = out[max(0, y-1):y+2, max(0, z-1):z+2, max(0, x-1):x+2].ravel()
    win = win[win > 0]
    out[y, z, x] = collections.Counter(win.tolist()).most_common(1)[0][0]
print('filled', int(fill.sum()))
nb = Build(out, pal, 'maw_small')
print('was', (W, H, L), 'now', nb.size)
print(nb.counts()[:12])
P.write(nb, 'entry/demons_maw', dv)
