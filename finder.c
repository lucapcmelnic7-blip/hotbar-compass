// Seed finder core: compiled to WebAssembly, one copy per web worker.
#include "cubiomes/generator.h"
#include "cubiomes/finders.h"
#include "cubiomes/util.h"
#include <stdlib.h>
#include <string.h>
#include <math.h>

#define EXPORT __attribute__((visibility("default")))
#define MC MC_1_21

enum {
	F_SPAWN_BIOME = 1, F_STRUCTURE = 2, F_BIOME_NEAR = 3, F_BIOME_PERCENT = 4,
	F_STRONGHOLD = 5, F_SLIME = 6, F_SPAWN_NEAR = 7, F_END_SHIP = 8, F_BIOME_ABSENT = 9,
};
enum { C_SPAWN = 0, C_ORIGIN = 1, C_CUSTOM = 2 };
#define FW 16
#define MAXF 32
#define MAXD 4096

static Generator gO, gN, gE;
static int filters[MAXF * FW];
static int nf = 0;
static int details[MAXD * 4];
static int nd = 0;
static uint64_t curSeed;
static int haveO, haveN, haveE, haveSpawn;
static Pos spawn;
static unsigned char colors[256][3];

EXPORT int *filter_buf(void) { return filters; }
EXPORT int *detail_buf(void) { return details; }
EXPORT int detail_count(void) { return nd; }
EXPORT void set_filter_count(int n) { nf = n < 0 ? 0 : n > MAXF ? MAXF : n; }

EXPORT void init(void) {
	setupGenerator(&gO, MC, 0);
	setupGenerator(&gN, MC, 0);
	setupGenerator(&gE, MC, 0);
	initBiomeColors(colors);
}

EXPORT const char *biome_name(int id) { const char *s = biome2str(MC, id); return s ? s : ""; }
EXPORT int biome_dim(int id) { return isOverworld(MC, id) ? 0 : getDimension(id) == DIM_NETHER ? -1 : getDimension(id) == DIM_END ? 1 : 9; }
EXPORT int biome_color(int id) { return colors[id & 255][0] << 16 | colors[id & 255][1] << 8 | colors[id & 255][2]; }
EXPORT const char *structure_name(int st) { const char *s = struct2str(st); return s ? s : ""; }

static void begin(uint64_t seed) { curSeed = seed; haveO = haveN = haveE = haveSpawn = 0; nd = 0; }
static Generator *over(void) { if (!haveO) { applySeed(&gO, DIM_OVERWORLD, curSeed); haveO = 1; } return &gO; }
static Generator *nether(void) { if (!haveN) { applySeed(&gN, DIM_NETHER, curSeed); haveN = 1; } return &gN; }
static Generator *end(void) { if (!haveE) { applySeed(&gE, DIM_END, curSeed); haveE = 1; } return &gE; }
static Pos getSpawnPos(void) { if (!haveSpawn) { spawn = getSpawn(over()); haveSpawn = 1; } return spawn; }

static void detail(int f, int kind, int x, int z) {
	if (nd < MAXD) { details[nd * 4] = f; details[nd * 4 + 1] = kind; details[nd * 4 + 2] = x; details[nd * 4 + 3] = z; nd++; }
}

static int dimOf(int st) {
	if (st == Fortress || st == Bastion || st == Ruined_Portal_N) return DIM_NETHER;
	if (st == End_City || st == End_Gateway) return DIM_END;
	return DIM_OVERWORLD;
}

static Generator *genFor(int st) {
	int d = dimOf(st);
	return d == DIM_NETHER ? nether() : d == DIM_END ? end() : over();
}

static void center(const int *f, int *cx, int *cz) {
	if (f[1] == C_SPAWN) { Pos s = getSpawnPos(); *cx = s.x; *cz = s.z; }
	else if (f[1] == C_CUSTOM) { *cx = f[2]; *cz = f[3]; }
	else { *cx = 0; *cz = 0; }
}

// ---------------------------------------------------------------- biome groups
static int inGroup(int id, int g) {
	if (g < 1000) return id == g;
	switch (g) {
		case 1000: return isOceanic(id);
		case 1001: return !isOceanic(id) && id != river && id != frozen_river && getDimension(id) == DIM_OVERWORLD;
		case 1002: return isSnowy(id);
		case 1003: return isMesa(id);
		case 1004: return id == jungle || id == sparse_jungle || id == bamboo_jungle;
		case 1005: return id == jagged_peaks || id == frozen_peaks || id == stony_peaks;
		case 1006: return id == swamp || id == mangrove_swamp;
		case 1007: return id == taiga || id == snowy_taiga || id == old_growth_pine_taiga || id == old_growth_spruce_taiga;
		case 1008: return id == forest || id == flower_forest || id == birch_forest || id == old_growth_birch_forest || id == dark_forest || id == pale_garden;
		case 1009: return id == river || id == frozen_river;
		case 1010: return id == deep_ocean || id == deep_cold_ocean || id == deep_frozen_ocean || id == deep_lukewarm_ocean;
		case 1011: return id == beach || id == snowy_beach || id == stony_shore;
		case 1012: return id == savanna || id == savanna_plateau || id == windswept_savanna;
		case 1013: return id == plains || id == sunflower_plains || id == meadow;
	}
	return 0;
}

// ---------------------------------------------------------------- structures
// Counts viable structures of a type within radius r of (cx,cz). quick = positions only.
static int countStructures(int fi, int st, int cx, int cz, int r, int need, int quick, int biomeReq, int abandoned) {
	StructureConfig sc;
	if (!getStructureConfig(st, MC, &sc)) return 0;
	int reg = sc.regionSize * 16;
	int rx0 = (int) floor((cx - r) / (double) reg), rx1 = (int) floor((cx + r) / (double) reg);
	int rz0 = (int) floor((cz - r) / (double) reg), rz1 = (int) floor((cz + r) / (double) reg);
	long long r2 = (long long) r * r;
	int n = 0;
	for (int rz = rz0; rz <= rz1; rz++)
		for (int rx = rx0; rx <= rx1; rx++) {
			Pos p;
			if (!getStructurePos(st, MC, curSeed, rx, rz, &p)) continue;
			long long dx = p.x - cx, dz = p.z - cz;
			if (dx * dx + dz * dz > r2) continue;
			if (!quick) {
				Generator *g = genFor(st);
				if (!isViableStructurePos(st, g, p.x, p.z, 0)) continue;
				if ((st == End_City || st == Trial_Chambers || st == Ancient_City) && !isViableStructureTerrain(st, g, p.x, p.z)) continue;
				if (biomeReq || abandoned) {
					int b = getBiomeAt(g, 4, p.x >> 2, 320 >> 2, p.z >> 2);
					if (st == Village || st == Ancient_City || st == Trial_Chambers) b = getBiomeAt(g, 4, (p.x >> 2) + 2, 63 >> 2, (p.z >> 2) + 2);
					if (biomeReq && !inGroup(b, biomeReq)) continue;
					if (abandoned) {
						StructureVariant sv;
						memset(&sv, 0, sizeof sv);
						getVariant(&sv, st, MC, curSeed, p.x, p.z, b);
						if (!sv.abandoned) continue;
					}
				}
				if (fi != -1) detail(fi, st, p.x, p.z);
			}
			n++;
			if (quick && n >= need) return n;
		}
	return n;
}

static int endShips(int fi, int cx, int cz, int r) {
	StructureConfig sc;
	getStructureConfig(End_City, MC, &sc);
	int reg = sc.regionSize * 16;
	long long r2 = (long long) r * r;
	static Piece pieces[END_CITY_PIECES_MAX];
	int n = 0;
	for (int rz = (int) floor((cz - r) / (double) reg); rz <= (int) floor((cz + r) / (double) reg); rz++)
		for (int rx = (int) floor((cx - r) / (double) reg); rx <= (int) floor((cx + r) / (double) reg); rx++) {
			Pos p;
			if (!getStructurePos(End_City, MC, curSeed, rx, rz, &p)) continue;
			long long dx = p.x - cx, dz = p.z - cz;
			if (dx * dx + dz * dz > r2) continue;
			Generator *g = end();
			if (!isViableStructurePos(End_City, g, p.x, p.z, 0) || !isViableStructureTerrain(End_City, g, p.x, p.z)) continue;
			int k = getEndCityPieces(pieces, curSeed, p.x >> 4, p.z >> 4), ship = 0;
			for (int i = 0; i < k; i++) if (pieces[i].type == END_SHIP) { ship = 1; break; }
			if (!ship) continue;
			if (fi >= 0) detail(fi, End_City, p.x, p.z);
			n++;
		}
	return n;
}

// ---------------------------------------------------------------- biomes
static int sampleStep(int r) {
	if (r <= 160) return 8;
	if (r <= 600) return 16;
	if (r <= 2000) return 48;
	return 128;
}

// Looks for a biome within r, rings outward from the centre so near matches end early.
static int biomeNear(int fi, int dim, int target, int cx, int cz, int r, int y) {
	Generator *g = dim == DIM_NETHER ? nether() : dim == DIM_END ? end() : over();
	int step = sampleStep(r);
	int rings = r / step;
	long long r2 = (long long) r * r;
	for (int k = 0; k <= rings; k++) {
		for (int i = -k; i <= k; i++)
			for (int j = -k; j <= k; j++) {
				if (i != -k && i != k && j != -k && j != k) continue;
				int x = cx + i * step, z = cz + j * step;
				long long dx = x - cx, dz = z - cz;
				if (dx * dx + dz * dz > r2) continue;
				int b = getBiomeAt(g, 4, x >> 2, y >> 2, z >> 2);
				if (inGroup(b, target)) { if (fi >= 0) detail(fi, 1000 + b, x, z); return 1; }
			}
	}
	return 0;
}

static int biomePercent(int dim, int target, int cx, int cz, int r, int y) {
	Generator *g = dim == DIM_NETHER ? nether() : dim == DIM_END ? end() : over();
	int step = sampleStep(r) * 2;
	if (step < 16) step = 16;
	long long r2 = (long long) r * r;
	int hit = 0, all = 0;
	for (int x = cx - r; x <= cx + r; x += step)
		for (int z = cz - r; z <= cz + r; z += step) {
			long long dx = x - cx, dz = z - cz;
			if (dx * dx + dz * dz > r2) continue;
			all++;
			if (inGroup(getBiomeAt(g, 4, x >> 2, y >> 2, z >> 2), target)) hit++;
		}
	return all ? hit * 100 / all : 0;
}

// ---------------------------------------------------------------- one filter
static int check(int fi, int full) {
	const int *f = filters + fi * FW;
	int type = f[0], r = f[4], min = f[5], a = f[6], b = f[7], max = f[8], y = f[9], dim = f[10], flag = f[11];
	int cx, cz;
	switch (type) {
		case F_SPAWN_BIOME: {
			Pos s = getSpawnPos();
			int bio = getBiomeAt(over(), 4, s.x >> 2, (y ? y : 256) >> 2, s.z >> 2);
			if (!inGroup(bio, a)) return 0;
			detail(fi, 1000 + bio, s.x, s.z);
			return 1;
		}
		case F_SPAWN_NEAR: {
			Pos s = getSpawnPos();
			long long dx = s.x - (f[1] == C_CUSTOM ? f[2] : 0), dz = s.z - (f[1] == C_CUSTOM ? f[3] : 0);
			if (dx * dx + dz * dz > (long long) r * r) return 0;
			detail(fi, -1, s.x, s.z);
			return 1;
		}
		case F_STRUCTURE: {
			center(f, &cx, &cz);
			if (f[1] == C_SPAWN && dimOf(a) == DIM_NETHER) { cx /= 8; cz /= 8; }
			if (countStructures(-1, a, cx, cz, r, min, 1, 0, 0) < min) return 0;
			int n = countStructures(fi, a, cx, cz, r, min, 0, b, flag);
			return n >= min && (max < 0 || n <= max);
		}
		case F_END_SHIP: {
			center(f, &cx, &cz);
			if (f[1] == C_SPAWN) { cx = 0; cz = 0; }
			if (countStructures(-1, End_City, cx, cz, r, min, 1, 0, 0) < min) return 0;
			return endShips(fi, cx, cz, r) >= min;
		}
		case F_BIOME_NEAR: case F_BIOME_ABSENT: {
			center(f, &cx, &cz);
			int d = dim == -1 ? DIM_NETHER : dim == 1 ? DIM_END : DIM_OVERWORLD;
			if (d == DIM_NETHER && f[1] == C_SPAWN) { cx /= 8; cz /= 8; }
			if (d == DIM_END && f[1] == C_SPAWN) { cx = 0; cz = 0; }
			int found = biomeNear(type == F_BIOME_NEAR ? fi : -1, d, a, cx, cz, r, y);
			return type == F_BIOME_NEAR ? found : !found;
		}
		case F_BIOME_PERCENT: {
			center(f, &cx, &cz);
			int p = biomePercent(DIM_OVERWORLD, a, cx, cz, r, y);
			if (p < min || (max >= 0 && p > max)) return 0;
			detail(fi, -2, p, 0);
			return 1;
		}
		case F_STRONGHOLD: {
			center(f, &cx, &cz);
			StrongholdIter sh;
			initFirstStronghold(&sh, MC, curSeed);
			double dc = sqrt((double) cx * cx + (double) cz * cz);
			long long r2 = (long long) r * r;
			int n = 0;
			for (int i = 0; i < 128; i++) {
				// later strongholds are only ever farther out; stop once they can't be in range
				if (sqrt((double) sh.nextapprox.x * sh.nextapprox.x + (double) sh.nextapprox.z * sh.nextapprox.z) - 200 > dc + r) break;
				int more = nextStronghold(&sh, over());
				long long dx = sh.pos.x - cx, dz = sh.pos.z - cz;
				if (dx * dx + dz * dz <= r2) { n++; detail(fi, -3, sh.pos.x, sh.pos.z); }
				if (more <= 0) break;
			}
			return n >= min;
		}
		case F_SLIME: {
			center(f, &cx, &cz);
			int ccx = cx >> 4, ccz = cz >> 4, rc = r >> 4, n = 0;
			for (int i = -rc; i <= rc; i++)
				for (int j = -rc; j <= rc; j++) {
					if (i * i + j * j > rc * rc) continue;
					if (isSlimeChunk(curSeed, ccx + i, ccz + j)) n++;
				}
			if (n < min) return 0;
			detail(fi, -4, n, 0);
			return 1;
		}
	}
	(void) full;
	return 0;
}

static int cost(int type) {
	switch (type) {
		case F_SLIME: return 0;
		case F_STRUCTURE: case F_END_SHIP: return 1;
		case F_SPAWN_BIOME: case F_SPAWN_NEAR: return 2;
		case F_STRONGHOLD: return 3;
		default: return 4;
	}
}

static int order[MAXF];

static int checkAll(void) {
	// cheap position-only rejection before anything needs biome generation
	for (int i = 0; i < nf; i++) {
		const int *f = filters + i * FW;
		if ((f[0] == F_STRUCTURE || f[0] == F_END_SHIP) && f[1] != C_SPAWN) {
			int st = f[0] == F_END_SHIP ? End_City : f[6];
			int cx = f[1] == C_CUSTOM ? f[2] : 0, cz = f[1] == C_CUSTOM ? f[3] : 0;
			if (countStructures(-1, st, cx, cz, f[4], f[5], 1, 0, 0) < f[5]) return 0;
		}
		if (f[0] == F_SLIME && f[1] != C_SPAWN && !check(i, 0)) return 0;
	}
	for (int k = 0; k < nf; k++) if (!check(order[k], 1)) return 0;
	return 1;
}

static void sortFilters(void) {
	for (int i = 0; i < nf; i++) order[i] = i;
	for (int i = 1; i < nf; i++) {
		int v = order[i], j = i - 1;
		while (j >= 0 && cost(filters[order[j] * FW]) > cost(filters[v * FW])) { order[j + 1] = order[j]; j--; }
		order[j + 1] = v;
	}
}

// ---------------------------------------------------------------- search
static uint64_t rng;
static uint64_t next64(void) {
	uint64_t z = (rng += 0x9E3779B97F4A7C15ULL);
	z = (z ^ (z >> 30)) * 0xBF58476D1CE4E5B9ULL;
	z = (z ^ (z >> 27)) * 0x94D049BB133111EBULL;
	return z ^ (z >> 31);
}

static uint64_t found;
EXPORT void set_random(uint32_t hi, uint32_t lo) { rng = (uint64_t) hi << 32 | lo; }
EXPORT uint32_t found_hi(void) { return (uint32_t) (found >> 32); }
EXPORT uint32_t found_lo(void) { return (uint32_t) found; }

/* Tests up to n seeds. mode 0: random; mode 1: sequential from (hi,lo) with stride.
   Returns how many were tested before a match (n if none); the match is in found_*. */
EXPORT int scan(int mode, uint32_t hi, uint32_t lo, int stride, int n, int *matched) {
	sortFilters();
	uint64_t s = (uint64_t) hi << 32 | lo;
	*matched = 0;
	for (int i = 0; i < n; i++) {
		uint64_t seed = mode == 0 ? next64() : s + (uint64_t) i * (uint64_t) stride;
		begin(seed);
		if (checkAll()) { found = seed; *matched = 1; return i + 1; }
	}
	return n;
}

static int matchedSlot;
EXPORT int *matched_ptr(void) { return &matchedSlot; }

/* Re-checks one seed and fills in the details (coordinates of everything that matched). */
EXPORT int test_seed(uint32_t hi, uint32_t lo) {
	sortFilters();
	begin((uint64_t) hi << 32 | lo);
	int ok = checkAll();
	Pos s = getSpawnPos();
	detail(-1, -1, s.x, s.z);
	return ok;
}

// ---------------------------------------------------------------- map
static unsigned char *pixels = 0;
static int *cache = 0;
static size_t cacheSize = 0;

/* Draws the biome map into RGBA pixels: w x h cells of `scale` blocks around (x0,z0) = top-left. */
EXPORT unsigned char *render_map(uint32_t hi, uint32_t lo, int dim, int x0, int z0, int w, int h, int scale, int y) {
	begin((uint64_t) hi << 32 | lo);
	Generator *g = dim == -1 ? nether() : dim == 1 ? end() : over();
	Range r = {scale, x0 / scale, z0 / scale, w, h, scale == 1 ? y : y / 4, 1};
	if (scale >= 4) r.y = y >> 2;
	size_t need = getMinCacheSize(g, scale, w, 1, h);
	if (need > cacheSize) { free(cache); cache = (int *) malloc(need * sizeof(int)); cacheSize = need; }
	free(pixels);
	pixels = (unsigned char *) malloc((size_t) w * h * 4);
	genBiomes(g, cache, r);
	for (int i = 0; i < w * h; i++) {
		int id = cache[i] & 255;
		pixels[i * 4] = colors[id][0]; pixels[i * 4 + 1] = colors[id][1]; pixels[i * 4 + 2] = colors[id][2]; pixels[i * 4 + 3] = 255;
	}
	return pixels;
}

EXPORT int biome_at(uint32_t hi, uint32_t lo, int dim, int x, int y, int z) {
	if (curSeed != ((uint64_t) hi << 32 | lo)) begin((uint64_t) hi << 32 | lo);
	Generator *g = dim == -1 ? nether() : dim == 1 ? end() : over();
	return getBiomeAt(g, 4, x >> 2, y >> 2, z >> 2);
}

/* Lists viable structures of a type in a block rectangle into details (kind = type). */
EXPORT int list_structures(uint32_t hi, uint32_t lo, int st, int x0, int z0, int x1, int z1) {
	begin((uint64_t) hi << 32 | lo);
	nd = 0;
	if (st == -3) {
		StrongholdIter sh;
		initFirstStronghold(&sh, MC, curSeed);
		for (int i = 0; i < 128; i++) {
			int more = nextStronghold(&sh, over());
			if (sh.pos.x >= x0 && sh.pos.x <= x1 && sh.pos.z >= z0 && sh.pos.z <= z1) detail(-1, -3, sh.pos.x, sh.pos.z);
			if (more <= 0) break;
		}
		return nd;
	}
	if (st == -1) { Pos s = getSpawnPos(); detail(-1, -1, s.x, s.z); return nd; }
	int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2, r = (int) (sqrt((double) (x1 - x0) * (x1 - x0) + (double) (z1 - z0) * (z1 - z0)) / 2) + 16;
	countStructures(-2, st, cx, cz, r, 0, 0, 0, 0);
	return nd;
}
