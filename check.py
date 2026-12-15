import json, urllib.request, subprocess, threading, queue, time, os, re, gzip, struct, sys

VERSION = "1.21.11"
SEEDS = ["12345", "0", "-4172144997902289642"]
man = json.load(urllib.request.urlopen("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"))
url = next(v["url"] for v in man["versions"] if v["id"] == VERSION)
srv = json.load(urllib.request.urlopen(url))["downloads"]["server"]["url"]
urllib.request.urlretrieve(srv, "server.jar")

STRUCTS = [
    ("village", "#minecraft:village", ""), ("ancient_city", "minecraft:ancient_city", ""),
    ("trial_chambers", "minecraft:trial_chambers", ""), ("ruined_portal", "#minecraft:ruined_portal", ""),
    ("monument", "minecraft:monument", ""), ("pillager_outpost", "minecraft:pillager_outpost", ""),
    ("desert_pyramid", "minecraft:desert_pyramid", ""), ("jungle_pyramid", "minecraft:jungle_pyramid", ""),
    ("swamp_hut", "minecraft:swamp_hut", ""), ("igloo", "minecraft:igloo", ""), ("shipwreck", "#minecraft:shipwreck", ""),
    ("trail_ruins", "minecraft:trail_ruins", ""), ("stronghold", "minecraft:stronghold", ""),
    ("fortress", "minecraft:fortress", "minecraft:the_nether"), ("bastion_remnant", "minecraft:bastion_remnant", "minecraft:the_nether"),
    ("end_city", "minecraft:end_city", "minecraft:the_end"),
]

def nbt_find(data):
    """Tiny NBT reader: returns flat dict of every named int/int-array with its path."""
    out = {}
    def rd(i, n): return data[i:i + n], i + n
    def name(i):
        l = struct.unpack(">H", data[i:i + 2])[0]; i += 2
        return data[i:i + l].decode("utf-8", "replace"), i + l
    def payload(t, i, path):
        if t == 1: return i + 1
        if t == 2: return i + 2
        if t == 3: out[path] = struct.unpack(">i", data[i:i + 4])[0]; return i + 4
        if t == 4: return i + 8
        if t == 5: return i + 4
        if t == 6: return i + 8
        if t == 7: n = struct.unpack(">i", data[i:i + 4])[0]; return i + 4 + n
        if t == 8: l = struct.unpack(">H", data[i:i + 2])[0]; return i + 2 + l
        if t == 9:
            et = data[i]; n = struct.unpack(">i", data[i + 1:i + 5])[0]; i += 5
            for k in range(n): i = payload(et, i, path + "[%d]" % k)
            return i
        if t == 10:
            while True:
                tt = data[i]; i += 1
                if tt == 0: return i
                nm, i = name(i)
                i = payload(tt, i, path + "/" + nm)
        if t == 11:
            n = struct.unpack(">i", data[i:i + 4])[0]
            out[path] = list(struct.unpack(">%di" % n, data[i + 4:i + 4 + 4 * n])); return i + 4 + 4 * n
        if t == 12: n = struct.unpack(">i", data[i:i + 4])[0]; return i + 4 + 8 * n
        raise ValueError(t)
    t = data[0]; nm, i = name(1); payload(t, i, "")
    return out

total_bad = 0
for seed in SEEDS:
    d = "w_" + seed.replace("-", "m"); os.makedirs(d, exist_ok=True)
    open(d + "/eula.txt", "w").write("eula=true\n")
    open(d + "/server.properties", "w").write("level-seed=%s\nonline-mode=false\nview-distance=3\nsimulation-distance=3\nspawn-protection=0\nsync-chunk-writes=false\n" % seed)
    p = subprocess.Popen(["java", "-Xmx3G", "-jar", "../server.jar", "nogui"], cwd=d, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, bufsize=1)
    q = queue.Queue()
    threading.Thread(target=lambda: [q.put(l) for l in p.stdout], daemon=True).start()
    def wait(pattern, timeout):
        end = time.time() + timeout
        while time.time() < end:
            try: l = q.get(timeout=1)
            except queue.Empty: continue
            m = re.search(pattern, l)
            if m: return m, l
        return None, None
    m, _ = wait(r"Done \(", 400)
    if not m: print("server did not start"); sys.exit(1)
    def cmd(c):
        p.stdin.write(c + "\n"); p.stdin.flush()
    server = {}
    for key, target, dim in STRUCTS:
        c = "locate structure " + target
        if dim: c = "execute in %s run %s" % (dim, c)
        cmd(c)
        m, line = wait(r"(The nearest .* is at \[(-?\d+), [^,]+, (-?\d+)\]|Could not find|couldn't find|There is no structure)", 300)
        server[key] = (int(m.group(2)), int(m.group(3))) if m and m.group(2) else None
    pred_out = subprocess.run(["./predict", seed], capture_output=True, text=True).stdout
    pred = {}
    for l in pred_out.splitlines():
        parts = l.split()
        pred[parts[0]] = [tuple(map(int, x.split(","))) for x in parts[1:]] if parts[0] != "spawnbiome" and not parts[0].startswith("biome_") else parts[1:]
    biomes = {}
    for b in [pred["spawnbiome"][0], "cherry_grove", "mushroom_fields", "badlands", "jungle"]:
        cmd("locate biome minecraft:" + b)
        m, line = wait(r"(\((\d+) blocks away\)|Could not find)", 120)
        biomes[b] = int(m.group(2)) if m and m.group(2) else None
    biome_ok = "server says %s blocks away" % biomes[pred["spawnbiome"][0]]
    cmd("stop")
    p.wait(timeout=120)
    lvl = nbt_find(gzip.open(d + "/world/level.dat").read())
    sx = next((v for k, v in lvl.items() if k.endswith("SpawnX")), None)
    sz = next((v for k, v in lvl.items() if k.endswith("SpawnZ")), None)
    if sx is None:
        pos = next((v for k, v in lvl.items() if k.endswith("spawn/pos")), None)
        if pos: sx, sz = pos[0], pos[2]
    ps = pred["spawn"][0]
    print("=" * 70)
    print("seed %s" % seed)
    print("  spawn   server %s,%s   finder %d,%d   %s" % (sx, sz, ps[0], ps[1], "OK" if sx is not None and abs(sx - ps[0]) <= 32 and abs(sz - ps[1]) <= 32 else "DIFF"))
    print("  spawn biome %s at the server's spawn: %s" % (pred["spawnbiome"][0], biome_ok))
    for b in ["cherry_grove", "mushroom_fields", "badlands", "jungle"]:
        mine = int(pred["biome_" + b][0])
        sv = biomes[b]
        ok = (sv is None and mine < 0) or (sv is not None and mine >= 0 and abs(sv - mine) <= 48)
        if not ok: total_bad += 1
        print("  nearest %-16s server %s   finder %s   %s" % (b, sv, mine, "OK" if ok else "DIFF"))
    for key, _, _ in STRUCTS:
        s = server.get(key)
        mine = pred.get(key, [])
        if s is None:
            print("  %-17s server: none        finder: %d candidates" % (key, len(mine)))
            continue
        hit = min(mine, key=lambda q: (q[0] - s[0]) ** 2 + (q[1] - s[1]) ** 2) if mine else None
        ok = hit is not None and abs(hit[0] - s[0]) <= 24 and abs(hit[1] - s[1]) <= 24
        if not ok: total_bad += 1
        print("  %-17s server %6d,%6d   finder closest match %s   %s" % (key, s[0], s[1], hit, "OK" if ok else "MISSING"))
print("=" * 70)
print("MISMATCHES:", total_bad)
