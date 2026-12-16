import os, sys, time, importlib
sys.path.insert(0, os.path.dirname(__file__))
from kit import *
R = os.path.join(os.path.dirname(__file__), '..', '..', 'mod', 'src', 'main', 'resources', 'assets', 'deflink')
MD, TD = os.path.join(R, 'models', 'cosmetics'), os.path.join(R, 'textures', 'cosmetics', 'm')
mods = sys.argv[1].split(',') if len(sys.argv) > 1 else ['pxhats', 'pxbacks', 'pxwings', 'pxprops']
only = set(sys.argv[2].split(',')) if len(sys.argv) > 2 else None
for mn in mods:
    mod = importlib.import_module(mn)
    for fn in mod.ALL:
        t = time.time()
        m = fn()
        if only and m.name not in only:
            continue
        size, n = m.save(MD, TD)
        print(f'{m.name:16s} atlas {size:5d}  pieces {n:5d}  {time.time()-t:.1f}s')
