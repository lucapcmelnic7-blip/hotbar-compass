"""Turns the downloaded builds into vanilla structure files for the mod (data/purgatory/structure/*.nbt),
with cleaned-up blocks and per-sector variants.

  python3 tools/pipeline.py <out_dir>
"""
import sys, os, pickle, glob, random, re
import numpy as np
import nbtlib
from nbtlib import tag

sys.path.insert(0, os.path.dirname(__file__))
import schem as S

GAME_DV = 4671  # 1.21.11
OUT = sys.argv[1] if len(sys.argv) > 1 else '/tmp/structures'
os.makedirs(OUT, exist_ok=True)
W = '/home/claude/schem'

NEVER = {'barrier', 'beacon', 'conduit', 'command_block', 'chain_command_block', 'repeating_command_block', 'structure_block',
         'jigsaw', 'spawner', 'trial_spawner', 'vault', 'end_portal', 'end_portal_frame', 'end_gateway', 'bedrock', 'light',
         'redstone_wire', 'tripwire', 'tripwire_hook', 'observer', 'piston', 'sticky_piston', 'piston_head', 'dispenser', 'dropper',
         'hopper', 'comparator', 'repeater', 'daylight_detector', 'target', 'tnt', 'ender_chest', 'enchanting_table', 'brewing_stand'}
VOID = {'air', 'cave_air', 'void_air', 'structure_void'}
GROUND = {'grass_block', 'dirt', 'coarse_dirt', 'podzol', 'rooted_dirt', 'mycelium', 'dirt_path', 'farmland'}
PLANTS = {'short_grass', 'grass', 'tall_grass', 'fern', 'large_fern', 'dandelion', 'poppy', 'blue_orchid', 'allium', 'azure_bluet',
          'red_tulip', 'orange_tulip', 'white_tulip', 'pink_tulip', 'oxeye_daisy', 'cornflower', 'lily_of_the_valley', 'sweet_berry_bush',
          'rose_bush', 'peony', 'lilac', 'sunflower', 'bush', 'firefly_bush', 'wildflowers', 'leaf_litter', 'pink_petals', 'short_dry_grass',
          'tall_dry_grass', 'torchflower', 'flowering_azalea', 'azalea'}


def base(s):
    return s.split('[')[0].replace('minecraft:', '')


def props(s):
    if '[' not in s:
        return {}
    return dict(kv.split('=') for kv in s[s.index('[') + 1:-1].split(',') if '=' in kv)


def make(name, p):
    return 'minecraft:' + name + ('[' + ','.join(f'{k}={v}' for k, v in sorted(p.items())) + ']' if p else '')


# ---------------------------------------------------------------- transforms on a Build
def remap(b, fn):
    """fn(state) -> new state string or None (= nothing here)."""
    newpal, ids = [], {}
    lut = np.zeros(len(b.palette), dtype=np.int32)
    for i, s in enumerate(b.palette):
        t = fn(s)
        t = 'minecraft:air' if t is None else t
        if t not in ids:
            ids[t] = len(newpal); newpal.append(t)
        lut[i] = ids[t]
    return S.Build(lut[b.blocks], newpal, b.name)


def clean(s):
    n = base(s)
    if ':' in n:  # a block from some other mod
        return None
    if n in NEVER:
        return None
    if n == 'water':  # keep water out of everything (it would flow): sectors add their own
        return None
    return s


def strip_ground_plate(b, extra=()):
    """Remove the flat grass/dirt plate a build was shown on (and plants on it)."""
    kill = GROUND | PLANTS | set(extra)
    return remap(b, lambda s: None if base(s) in kill else s)


def ashen(s):
    n = base(s); p = props(s)
    swap = {'grass_block': 'light_gray_concrete_powder', 'dirt': 'gray_concrete_powder', 'coarse_dirt': 'gravel', 'podzol': 'gravel',
            'moss_block': 'tuff', 'moss_carpet': None, 'mossy_cobblestone': 'cobblestone', 'mossy_stone_bricks': 'cracked_stone_bricks',
            'mossy_cobblestone_wall': 'cobblestone_wall', 'mossy_stone_brick_wall': 'stone_brick_wall', 'sand': 'light_gray_concrete_powder',
            'sandstone': 'smooth_stone', 'vine': None, 'glow_lichen': None,
            # moss painted with coloured blocks becomes ash settled on the bones
            'green_concrete': 'light_gray_concrete_powder', 'lime_concrete': 'light_gray_concrete_powder', 'green_terracotta': 'gray_concrete_powder',
            'lime_terracotta': 'light_gray_concrete_powder', 'exposed_cut_copper': 'tuff', 'weathered_cut_copper': 'tuff', 'green_wool': 'light_gray_wool',
            'lime_wool': 'light_gray_wool', 'moss_block': 'light_gray_concrete_powder', 'verdant_froglight': None, 'ochre_froglight': None,
            'pearlescent_froglight': None, 'azalea_leaves': None, 'flowering_azalea_leaves': None,
            # autumn canopies on the archways: there is nothing living in the Ash
            'hay_block': None, 'raw_gold_block': None, 'honeycomb_block': None, 'yellow_terracotta': None,
            'smooth_red_sandstone': None, 'dead_brain_coral_block': None, 'white_wool': None, 'cyan_wool': None,
            'amethyst_block': 'tuff', 'emerald_block': 'polished_tuff', 'dark_prismarine': 'deepslate_tiles', 'warped_wart_block': None,
            'warped_planks': 'tuff_bricks', 'stripped_warped_hyphae': 'polished_tuff', 'lectern': None, 'barrel': None, 'dark_oak_wall_sign': None,
            'mushroom_stem': 'smooth_stone'}
    if n in PLANTS or 'leaves' in n or n.endswith('_sapling'):
        return None
    if n in swap:
        t = swap[n]
        return None if t is None else make(t, {})
    for a, c in (('mossy_cobblestone', 'cobblestone'), ('mossy_stone_brick', 'stone_brick')):
        if n.startswith(a):
            return make(n.replace(a, c), p)
    return s


def charred(s):
    """For the Spread: wood burnt, plants gone, moss gone."""
    n = base(s); p = props(s)
    if n in PLANTS or 'leaves' in n or n in ('vine', 'moss_carpet', 'glow_lichen', 'chest', 'barrel'):
        return None
    if n.startswith('magenta_stained_glass'):  # the temple's violet glass glows like the lava below it
        return make(n.replace('magenta', 'orange'), p)
    if n in ('grass_block', 'dirt', 'moss_block', 'podzol'):
        return make('netherrack', {})
    for wood in ('oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak', 'mangrove', 'cherry', 'pale_oak'):
        if n.startswith(wood + '_'):
            return make(n.replace(wood + '_', 'dark_oak_', 1), p) if not n.startswith('dark_oak') else s
    return s


def rotten(s):
    """For the Black Lake: wet dark wood, no sails."""
    n = base(s); p = props(s)
    if 'wool' in n or n in ('lantern', 'chest', 'barrel', 'rail', 'ladder') or 'sign' in n:
        return None
    for wood in ('oak', 'spruce', 'birch'):
        if n.startswith(wood + '_'):
            return make(n.replace(wood + '_', 'dark_oak_', 1), p)
    return s


def crumble(b, rate, seed, keep_bottom=2):
    """Knock random blocks out (more near the top), so copies look weathered."""
    rng = np.random.default_rng(seed)
    air = b.air_ids()
    H = b.blocks.shape[0]
    hfac = np.linspace(0.3, 1.6, H)[:, None, None]
    mask = (rng.random(b.blocks.shape) < rate * hfac) & ~np.isin(b.blocks, list(air))
    mask[:keep_bottom] = False
    pal = list(b.palette)
    if 'minecraft:air' not in pal:
        pal.append('minecraft:air')
    out = b.blocks.copy()
    out[mask] = pal.index('minecraft:air')
    return S.Build(out, pal, b.name)


def snow_cover(b):
    """Put a snow layer on every top surface, like the cold sectors' own snowfall."""
    air = b.air_ids()
    solid = ~np.isin(b.blocks, list(air))
    full = np.array([not any(k in base(s) for k in ('slab', 'stairs', 'wall', 'fence', 'pane', 'bars', 'lantern', 'chain', 'rod', 'torch', 'button', 'carpet', 'door', 'trapdoor', 'snow', 'sign', 'banner', 'leaves', 'candle', 'flower', 'pot', 'head', 'skull'))
                     and base(s) not in VOID | PLANTS for s in b.palette])
    pal = list(b.palette)
    if 'minecraft:snow[layers=1]' not in pal:
        pal.append('minecraft:snow[layers=1]')
    sid = pal.index('minecraft:snow[layers=1]')
    H, L, Wd = b.blocks.shape
    blocks = np.concatenate([b.blocks, np.full((1, L, Wd), pal.index('minecraft:air') if 'minecraft:air' in pal else len(pal), dtype=np.int32)])
    if 'minecraft:air' not in pal:
        pal.append('minecraft:air')
    isfull = full[np.minimum(b.blocks, len(full) - 1)]
    for y in range(H):
        top = isfull[y] & solid[y] & ~(solid[y + 1] if y + 1 < H else np.zeros_like(solid[y]))
        blocks[y + 1][top] = sid
    return S.Build(blocks, pal, b.name)


FLIP = {'half': {'top': 'bottom', 'bottom': 'top', 'upper': 'lower', 'lower': 'upper'},
        'type': {'top': 'bottom', 'bottom': 'top'},
        'face': {'floor': 'ceiling', 'ceiling': 'floor'},
        'attachment': {'floor': 'ceiling', 'ceiling': 'floor'},
        'hanging': {'true': 'false', 'false': 'true'},
        'facing': {'up': 'down', 'down': 'up'},
        'vertical_direction': {'up': 'down', 'down': 'up'}}


def upside_down(b):
    """Flip a build vertically, with stairs, slabs, lanterns and the like turned over too."""
    def flip(s):
        n = base(s); p = props(s)
        if n in ('torch', 'soul_torch', 'redstone_torch', 'candle') or n.endswith('_candle') or n in PLANTS or n.endswith('_sapling') or n in ('snow',):
            return None
        for k, m in FLIP.items():
            if k in p and p[k] in m:
                if k == 'type' and 'slab' not in n:
                    continue
                p[k] = m[p[k]]
        return make(n, p)
    out = remap(b, flip)
    out.blocks = out.blocks[::-1].copy()
    return out


RAMP = [('deepslate_tiles', 45), ('tuff', 95), ('polished_andesite', 125), ('andesite', 135), ('smooth_stone', 160), ('polished_diorite', 185), ('calcite', 215), ('bone_block[axis=y]', 230)]
SHAPED = ('stairs', 'slab', 'wall', 'fence', 'pane', 'door', 'trapdoor', 'button', 'pressure', 'carpet', 'sign', 'lantern', 'torch', 'chain', 'bars', 'rod', 'candle', 'pot', 'head', 'skull', 'banner', 'bed', 'leaves', 'vine')
WOODS = ('oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak', 'mangrove', 'cherry', 'pale_oak', 'crimson', 'warped', 'bamboo', 'mud_brick', 'brick', 'red_sandstone', 'sandstone', 'cut_copper', 'exposed_cut_copper', 'weathered_cut_copper', 'oxidized_cut_copper', 'granite', 'polished_granite')


def mono(s):
    """Any colourful build turned to ash-grey stone, keeping its light and shade (block by block, by texture brightness)."""
    n = base(s); p = props(s)
    if n in VOID:
        return s
    if 'leaves' in n or 'vine' in n or 'moss_carpet' in n:
        return None
    for kind, rep in (('_stairs', 'andesite_stairs'), ('_slab', 'andesite_slab')):
        if n.endswith(kind) and any(n == w + kind or n == w + 's' + kind or n.startswith(w + '_') for w in WOODS):
            return make(rep, p)
    if any(k in n for k in SHAPED):
        return s
    c = S._tex_color(n)
    if c is None:
        return s
    L = 0.3 * c[0] + 0.59 * c[1] + 0.11 * c[2]
    return 'minecraft:' + min(RAMP, key=lambda r: abs(r[1] - L))[0]


# ---------------------------------------------------------------- legacy (1.12) schematics
LEG_STAIRS = {53: 'oak', 67: 'cobblestone', 108: 'brick', 109: 'stone_brick', 134: 'spruce', 156: 'quartz', 114: 'nether_brick', 128: 'sandstone', 180: 'red_sandstone', 135: 'birch', 136: 'jungle', 163: 'acacia', 164: 'dark_oak', 203: 'purpur'}
STAIR_FACING = ['east', 'west', 'south', 'north']
WOOL = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black']
FLOWERS = ['poppy', 'blue_orchid', 'allium', 'azure_bluet', 'red_tulip', 'orange_tulip', 'white_tulip', 'pink_tulip', 'oxeye_daisy']
SLAB = {0: 'smooth_stone', 1: 'sandstone', 2: 'oak', 3: 'cobblestone', 4: 'brick', 5: 'stone_brick', 6: 'nether_brick', 7: 'quartz'}


def legacy_state(i, d):
    if i == 0: return 'minecraft:air'
    if i == 1: return make(['stone', 'granite', 'polished_granite', 'diorite', 'polished_diorite', 'andesite', 'polished_andesite'][min(d, 6)], {})
    simple = {2: 'grass_block', 4: 'cobblestone', 12: 'sand', 13: 'gravel', 14: 'stone', 15: 'stone', 16: 'stone', 21: 'stone', 41: 'gold_block', 47: 'bookshelf', 48: 'mossy_cobblestone',
              49: 'obsidian', 58: 'crafting_table', 87: 'netherrack', 89: 'glowstone', 101: 'iron_bars', 113: 'nether_brick_fence', 118: 'cauldron', 129: 'stone',
              133: 'emerald_block', 169: 'sea_lantern', 173: 'coal_block', 213: 'magma_block', 30: 'cobweb', 39: 'brown_mushroom', 111: 'lily_pad', 85: 'oak_fence',
              188: 'spruce_fence', 191: 'dark_oak_fence', 70: 'stone_pressure_plate', 147: 'light_weighted_pressure_plate', 148: 'heavy_weighted_pressure_plate', 140: 'flower_pot',
              145: 'anvil', 208: 'dirt_path', 37: 'dandelion', 19: 'sponge', 106: 'vine', 54: 'chest', 61: 'furnace'}
    if i in simple: return make(simple[i], {})
    if i == 3: return make(['dirt', 'coarse_dirt', 'podzol'][min(d, 2)], {})
    if i == 5: return make(['oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak'][min(d, 5)] + '_planks', {})
    if i == 17: return make(['oak', 'spruce', 'birch', 'jungle'][d & 3] + '_log', {'axis': ['y', 'x', 'z', 'y'][d >> 2]})
    if i == 18: return make(['oak', 'spruce', 'birch', 'jungle'][d & 3] + '_leaves', {'persistent': 'true'})
    if i == 31: return make('short_grass', {}) if d == 1 else make('fern', {})
    if i == 35: return make(WOOL[d] + '_wool', {})
    if i == 171: return make(WOOL[d] + '_carpet', {})
    if i == 159: return make(WOOL[d] + '_terracotta', {})
    if i == 251: return make(WOOL[d] + '_concrete', {})
    if i == 38: return make(FLOWERS[min(d, 8)], {})
    if i == 43: return make({3: 'cobblestone', 5: 'stone_bricks', 0: 'smooth_stone', 7: 'quartz_block', 4: 'bricks'}.get(d & 7, 'stone_bricks'), {})
    if i == 44: return make(SLAB[d & 7] + '_slab', {'type': 'top' if d & 8 else 'bottom'})
    if i == 126: return make(['oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak'][min(d & 7, 5)] + '_slab', {'type': 'top' if d & 8 else 'bottom'})
    if i in LEG_STAIRS: return make(LEG_STAIRS[i] + '_stairs', {'facing': STAIR_FACING[d & 3], 'half': 'top' if d & 4 else 'bottom'})
    if i == 98: return make(['stone_bricks', 'mossy_stone_bricks', 'cracked_stone_bricks', 'chiseled_stone_bricks'][d & 3], {})
    if i == 97: return make(['stone', 'cobblestone', 'stone_bricks', 'mossy_stone_bricks', 'cracked_stone_bricks', 'chiseled_stone_bricks'][min(d, 5)], {})
    if i == 139: return make('mossy_cobblestone_wall' if d == 1 else 'cobblestone_wall', {})
    if i == 155: return make(['quartz_block', 'chiseled_quartz_block', 'quartz_pillar', 'quartz_pillar', 'quartz_pillar'][min(d, 4)], {'axis': ['y', 'y', 'y', 'x', 'z'][min(d, 4)]} if d >= 2 else {})
    if i == 50: return make('torch', {}) if d in (0, 5) else make('wall_torch', {'facing': {1: 'east', 2: 'west', 3: 'south', 4: 'north'}[d]})
    if i == 144: return make('skeleton_skull', {})
    if i == 96: return make('oak_trapdoor', {'half': 'top' if d & 8 else 'bottom', 'open': 'true' if d & 4 else 'false', 'facing': ['north', 'south', 'west', 'east'][d & 3]})
    if i == 167: return make('iron_trapdoor', {'half': 'top' if d & 8 else 'bottom', 'open': 'true' if d & 4 else 'false', 'facing': ['north', 'south', 'west', 'east'][d & 3]})
    if i == 198: return make('end_rod', {'facing': ['down', 'up', 'north', 'south', 'west', 'east'][min(d, 5)]})
    if i == 175: return 'minecraft:air'
    return 'minecraft:air'


def load_legacy(path):
    n = nbtlib.load(path)
    W_, H_, L_ = int(n['Width']), int(n['Height']), int(n['Length'])
    blk = np.array(n['Blocks'], dtype=np.int16).astype(np.int32) & 0xff
    if 'AddBlocks' in n:
        pass
    dat = np.array(n['Data'], dtype=np.int16).astype(np.int32) & 0xf
    key = blk * 16 + dat
    uniq, inv = np.unique(key, return_inverse=True)
    pal = [legacy_state(int(k) // 16, int(k) % 16) for k in uniq]
    return S.Build(inv.reshape(H_, L_, W_).astype(np.int32), pal, os.path.basename(path))


# ---------------------------------------------------------------- write structure files
def unfloat(b, hang=False, small=80):
    """Drop little bits of a build that float in the air with nothing holding them (crumbled roofs, stray rubble)."""
    from scipy import ndimage
    air = list(b.air_ids()) + [i for i, s in enumerate(b.palette) if base(s) == 'light']
    solid = ~np.isin(b.blocks, air)
    lab, n = ndimage.label(solid, structure=np.ones((3, 3, 3)))
    if n == 0:
        return b
    sizes = np.bincount(lab.ravel())
    anchor = set(np.unique(lab[-1] if hang else lab[0])) | set(np.unique(lab[-2] if hang else lab[1]))
    drop = [i for i in range(1, n + 1) if i not in anchor and sizes[i] < small]
    if not drop:
        return b
    pal = list(b.palette)
    if 'minecraft:air' not in pal:
        pal.append('minecraft:air')
    out = b.blocks.copy()
    out[np.isin(lab, drop)] = pal.index('minecraft:air')
    return S.Build(out, pal, b.name)


def write(b, name, dv, keep_inner_air=True, lights=False, hang=False):
    b = remap(b, (lambda s: s if base(s) == 'light' else clean(s)) if lights else clean).trim()
    b = unfloat(b, hang=hang or name.startswith('sky/')).trim()
    air = b.air_ids()
    H, L, Wd = b.blocks.shape
    solid = ~np.isin(b.blocks, list(air))
    # air is only written where it is enclosed (between solid blocks above and below, and inside the footprint)
    above = np.flip(np.maximum.accumulate(np.flip(solid, 0), 0), 0)
    below = np.maximum.accumulate(solid, 0)
    inner = above & below & ~solid if keep_inner_air else np.zeros_like(solid)
    pal = []
    index = {}
    def sid(s):
        if s not in index:
            index[s] = len(pal)
            n = base(s); p = props(s)
            c = {'Name': tag.String('minecraft:' + n)}
            if p:
                c['Properties'] = tag.Compound({k: tag.String(v) for k, v in p.items()})
            pal.append(tag.Compound(c))
        return index[s]
    air_id = sid('minecraft:air') if inner.any() else None
    blocks = []
    ys, zs, xs = np.where(solid | inner)
    states = b.blocks[ys, zs, xs]
    cache = {}
    for y, z, x, st in zip(ys, zs, xs, states):
        st = int(st)
        if st not in cache:
            cache[st] = sid(b.palette[st]) if st not in air else air_id
        blocks.append(tag.Compound({'pos': tag.List[tag.Int]([int(x), int(y), int(z)]), 'state': tag.Int(cache[st])}))
    f = nbtlib.File({'DataVersion': tag.Int(min(dv, GAME_DV)), 'size': tag.List[tag.Int]([Wd, H, L]),
                     'palette': tag.List[tag.Compound](pal), 'blocks': tag.List[tag.Compound](blocks), 'entities': tag.List[tag.Compound]([])})
    path = os.path.join(OUT, name + '.nbt')
    f.save(path, gzipped=True)
    print(f'{name:32s} {Wd}x{H}x{L}  {len(blocks):7d} blocks  {os.path.getsize(path)//1024} KB')
    return b


# ---------------------------------------------------------------- the builds
if __name__ == '__main__':
    B = pickle.load(open(W + '/builds.pkl', 'rb'))
    WB = pickle.load(open(W + '/worldbuilds.pkl', 'rb'))
    B2 = pickle.load(open(W + '/builds2.pkl', 'rb'))
    previews = {}
    def go(b, name, dv):
        out = write(b, name, dv)
        previews[name] = out

    # entry: the skull in the overworld
    go(B['the-demon-s-maw.schem'], 'entry/demons_maw', 3105)

    # I. Black Lake: the fishing boat, rotten and stripped, and a few broken copies
    boat = remap(B['jpfishingboat.schem'], rotten)
    go(boat, 'lake/wreck_0', 2730)
    go(crumble(boat, 0.12, 1), 'lake/wreck_1', 2730)
    go(crumble(boat, 0.22, 2), 'lake/wreck_2', 2730)

    # II. Ridge: the mountain outpost on its crag, the twin magic towers, both snowed over
    go(snow_cover(B['mountain-outpost']), 'ridge/outpost', 3218)
    go(snow_cover(crumble(B['mountain-outpost'], 0.06, 3)), 'ridge/outpost_ruin', 3218)
    go(snow_cover(WB['magic-tower']), 'forest/magic_towers', 4189)

    # III. Frozen Wood: the frozen fountain, the ice portal, the Iceologer's spire, the dark house, all with snow
    go(snow_cover(B['frozen-fontain.schem']), 'forest/frozen_fountain', 5023)
    go(snow_cover(crumble(B['frozen-fontain.schem'], 0.08, 4)), 'forest/frozen_fountain_ruin', 5023)
    go(snow_cover(B['portale-ice.schem']), 'forest/ice_portal', 5023)
    go(snow_cover(B['iceologer-slair.schem']), 'forest/iceologer_spire', 5023)
    go(snow_cover(strip_ground_plate(B['gray.schem'])), 'forest/dark_house', 4671)
    go(snow_cover(crumble(strip_ground_plate(B['gray.schem']), 0.1, 5)), 'forest/dark_house_ruin', 4671)

    # IV. Hollow: bones in the dark
    bam = {b.name.split(':')[1]: b.trim() for b in S.load_litematic(W + '/raw2/x/BAM Bones - Free Demo.litematic')}
    for k, v in bam.items():
        print('  bam region', k, v.size)
    go(strip_ground_plate(bam['Rib Gate - Mossy']), 'hollow/rib_gate', 5023)
    go(strip_ground_plate(bam["Giant's Hand from the Ground - Mossy"]), 'hollow/giant_hand', 5023)

    # V. Ash: everything grey and dusted with ash
    go(remap(remap(B2['dragon-skeleton-ruins'], ashen), mono), 'ash/dragon_skeleton', 4671)
    go(remap(strip_ground_plate(WB['bone-colossus']), mono), 'ash/bone_colossus', 3955)
    go(remap(strip_ground_plate(B2['holy-nun']), ashen), 'ash/veiled_watcher', 3105)
    go(remap(bam['Triceratops Skull - Buried'], ashen), 'ash/buried_skull', 5023)
    go(remap(bam["Giant's Hand from the Ground - Mossy"], ashen), 'ash/giant_hand', 5023)
    go(remap(bam['Rib Gate - Mossy'], ashen), 'ash/rib_gate', 5023)
    for f in sorted(glob.glob(W + '/raw/x_arch/*.litematic')):
        size = re.search(r'_(Small|Medium|Large)_', f).group(1).lower()
        for b in S.load_litematic(f):
            a = remap(b.trim(), ashen)
            go(a, f'ash/archway_{size}', 3465)
            go(crumble(a, 0.1, hash(size) & 0xffff), f'ash/archway_{size}_ruin', 3465)
    # the statue collection: one statue per chunk, each its own piece
    st = load_legacy(W + '/raw2/9133f247-my-stone-statues-collection.schematic')
    st = remap(st, lambda s: None if base(s) in ('gray_wool', 'light_gray_wool', 'grass_block', 'dirt', 'sand', 'gravel', 'water', 'lava') else s)
    H_, L_, W_ = st.blocks.shape
    n = 0
    for cz in range(0, L_, 16):
        for cx in range(0, W_, 16):
            sub = S.Build(st.blocks[:, cz:cz + 16, cx:cx + 16], st.palette, 'statue')
            if (~np.isin(sub.blocks, list(sub.air_ids()))).sum() < 40:
                continue
            go(remap(sub, ashen), f'ash/statue_{n:02d}', GAME_DV)
            n += 1
    print('statues:', n)

    # VI. Inverted Sky: the dark house hanging upside down from the land
    go(upside_down(strip_ground_plate(B['gray.schem'])), 'sky/house_hanging', 4671)
    go(upside_down(strip_ground_plate(B2['grimspire-gate'])), 'sky/gate_hanging', 4790)

    # VII. Spread: the temple around the altar, the gate, bones burnt black
    temple = strip_ground_plate(WB['dark-fantasy-temple'])
    go(remap(temple, charred), 'lava/temple', 3955)
    go(snow_cover(B2['grimspire-gate']), 'forest/grimspire_gate', 4790)
    go(remap(bam['Perched Bone Dragon - Clean'], charred), 'lava/bone_dragon', 5023)
    go(remap(bam['Rib Gate - Mossy'], charred), 'lava/rib_gate', 5023)

    pickle.dump(previews, open(W + '/final_builds.pkl', 'wb'))
