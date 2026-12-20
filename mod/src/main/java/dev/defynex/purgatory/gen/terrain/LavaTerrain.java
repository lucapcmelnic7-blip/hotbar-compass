package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CandleBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.NetherPortalBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.Thickness;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.List;

/**
 * VII. The Spread: a sea of lava in a cave so big you never see its walls. Huge rock islands stand out of it,
 * joined by trails of small stepping stones; every rock sinks if you stay on it too long. Stalactites hang from
 * the far roof, lava pours down in falls, and broken Nether portals hang on chains over the lava: touch one and you burn.
 * At the end, a stepped shrine with the altar under a ray of light.
 */
public final class LavaTerrain implements Terrain {
	public static final int LAVA = 30, TOP = 44, ROOF = 150;
	/** Island grid and stepping-stone spacing. */
	public static final int BC = 22;
	private static final double STEP = 4.6;
	/** Shrine and arrival platform sizes. */
	public static final double SHRINE = 31, LANDING = 6;

	private static final BlockState ROCK = Blocks.BLACKSTONE.getDefaultState(), VEIN = Blocks.MAGMA_BLOCK.getDefaultState(),
			BLACK = Blocks.NETHERRACK.getDefaultState(), BASALT = Blocks.BASALT.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.Y),
			SMOOTH = Blocks.SMOOTH_BASALT.getDefaultState(), MAGMA = Blocks.MAGMA_BLOCK.getDefaultState(),
			LAVA_S = Blocks.LAVA.getDefaultState(), LAVA_FALL = Blocks.LAVA.getDefaultState().with(FluidBlock.LEVEL, 8),
			BEDROCK = Blocks.BEDROCK.getDefaultState(),
			BRICKS = Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState(), CRACKED = Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.getDefaultState(),
			POLISHED = Blocks.POLISHED_BLACKSTONE.getDefaultState(), CHISELED = Blocks.CHISELED_POLISHED_BLACKSTONE.getDefaultState(),
			GILDED = Blocks.GILDED_BLACKSTONE.getDefaultState(), P_BASALT = Blocks.POLISHED_BASALT.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.Y),
			OBSIDIAN = Blocks.OBSIDIAN.getDefaultState(), CRYING = Blocks.CRYING_OBSIDIAN.getDefaultState(),
			CHAIN = Blocks.IRON_CHAIN.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.Y);

	// ------------------------------------------------------------------ the rocks

	private static double cx0(long seed, int cx, int cz) { return cx * BC + 7 + Noise.hash(seed + 2, cx, cz) * 8; }
	private static double cz0(long seed, int cx, int cz) { return cz * BC + 7 + Noise.hash(seed + 3, cx, cz) * 8; }
	private static double radius(long seed, int cx, int cz) { return 4.5 + Noise.hash(seed + 4, cx, cz) * 5.0; }

	/** How far inside island (cx, cz) this point is: 1 at the middle, 0 at the edge, negative outside. */
	private static double inside(long seed, int cx, int cz, double x, double z) {
		double ang = Noise.hash(seed + 5, cx, cz) * Math.PI, st = 1 + Noise.hash(seed + 6, cx, cz) * 0.7;
		double dx = x - cx0(seed, cx, cz), dz = z - cz0(seed, cx, cz);
		double u = (dx * Math.cos(ang) + dz * Math.sin(ang)) / st, v = (-dx * Math.sin(ang) + dz * Math.cos(ang)) * Math.sqrt(st);
		double edge = radius(seed, cx, cz) * (0.62 + 0.6 * Noise.fbm2(seed + 7, x, z, 9, 3));
		return 1 - Math.hypot(u, v) / edge;
	}

	/** A stepping stone of the trail from island (cx, cz) towards its neighbour (k = 0: +x, 1: +z): {x, z, radius, top} or null. */
	private static double[] stone(long seed, int cx, int cz, int k, int i) {
		double x1 = cx0(seed, cx, cz), z1 = cz0(seed, cx, cz);
		double x2 = k == 0 ? cx0(seed, cx + 1, cz) : cx0(seed, cx, cz + 1), z2 = k == 0 ? cz0(seed, cx + 1, cz) : cz0(seed, cx, cz + 1);
		int steps = Math.max(1, (int) Math.floor(Math.hypot(x2 - x1, z2 - z1) / STEP));
		if (i > steps) return null;
		double t = i / (steps + 1.0);
		double jx = (Noise.hash(seed + 20 + i + k * 10, cx, cz) - 0.5) * 2.4, jz = (Noise.hash(seed + 40 + i + k * 10, cx, cz) - 0.5) * 2.4;
		double r = 1.05 + Noise.hash(seed + 60 + i + k * 10, cx, cz) * 0.6;
		int top = TOP + (Noise.hash(seed + 80 + i + k * 10, cx, cz) < 0.5 ? 0 : 1);
		return new double[]{x1 + (x2 - x1) * t + jx, z1 + (z2 - z1) * t + jz, r, top};
	}

	private static long id(int kind, int cx, int cz, int k, int i) {
		return ((long) (cx + (1 << 19)) << 40) | ((long) (cz + (1 << 19)) << 16) | ((long) kind << 8) | ((long) k << 4) | i;
	}

	public static final long NONE = Long.MIN_VALUE;

	/** Which rock this column belongs to (island or stepping stone), or NONE. Platforms aren't rocks: they never sink. */
	public static long rockAt(long seed, int x, int z) {
		if (platform(seed, x, z)) return NONE;
		double px = x + 0.5, pz = z + 0.5;
		int gx = Math.floorDiv(x, BC), gz = Math.floorDiv(z, BC);
		long best = NONE;
		double bestIn = 0;
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) {
			double in = inside(seed, gx + ax, gz + az, px, pz);
			if (in > bestIn) { bestIn = in; best = id(0, gx + ax, gz + az, 0, 0); }
		}
		if (best != NONE) return best;
		for (int ax = -1; ax <= 0; ax++) for (int az = -1; az <= 0; az++) for (int k = 0; k < 2; k++) for (int i = 1; i <= 6; i++) {
			double[] s = stone(seed, gx + ax, gz + az, k, i);
			if (s != null && Terrain.dist(px, pz, s[0], s[1]) < s[2]) return id(1, gx + ax, gz + az, k, i);
		}
		return NONE;
	}

	/** The top of the rock in this column (0 if none). Islands rise in a rough dome from a rim at TOP. */
	public static int rockTop(long seed, int x, int z, long id) {
		if (id == NONE) return 0;
		int kind = (int) (id >> 8) & 0xff, cx = (int) (id >> 40) - (1 << 19), cz = (int) ((id >> 16) & 0xffffff) - (1 << 19);
		if (kind == 1) {
			double[] s = stone(seed, cx, cz, (int) (id >> 4) & 0xf, (int) id & 0xf);
			return s == null ? 0 : (int) s[3];
		}
		double in = Math.max(0, inside(seed, cx, cz, x + 0.5, z + 0.5));
		double dome = 3 + radius(seed, cx, cz) * 0.9;
		double rough = (Noise.fbm2(seed + 8, x, z, 3.5, 2) - 0.5) * 3;
		return TOP + (int) Math.round(Math.min(1, in * 1.6) * (dome * Math.sqrt(in) + rough * in));
	}

	/** Every column of this rock, as {x, z}. */
	public static List<int[]> rockColumns(long seed, long id) {
		List<int[]> out = new ArrayList<>();
		if (id == NONE) return out;
		int kind = (int) (id >> 8) & 0xff, cx = (int) (id >> 40) - (1 << 19), cz = (int) ((id >> 16) & 0xffffff) - (1 << 19);
		double mx, mz, reach;
		if (kind == 1) {
			double[] s = stone(seed, cx, cz, (int) (id >> 4) & 0xf, (int) id & 0xf);
			if (s == null) return out;
			mx = s[0]; mz = s[1]; reach = 3;
		} else {
			mx = cx0(seed, cx, cz); mz = cz0(seed, cx, cz); reach = radius(seed, cx, cz) * 1.25 * 1.7 + 1;
		}
		for (int x = (int) Math.floor(mx - reach); x <= mx + reach; x++)
			for (int z = (int) Math.floor(mz - reach); z <= mz + reach; z++)
				if (rockAt(seed, x, z) == id) out.add(new int[]{x, z});
		return out;
	}

	public double[] showcase(long seed) {
		int cx = 13, cz = 13;
		return new double[]{cx0(seed, cx, cz) - 18, TOP + 8, cz0(seed, cx, cz) + 18, 225, 15};
	}

	// ------------------------------------------------------------------ fixed places

	/** Inside the temple's platform round an exit. */
	public static boolean inShrine(long seed, int x, int z) {
		double[] e = Exits.near(seed, x, z);
		return e != null && Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]) < SHRINE + 3;
	}

	/** The great gate stands in open lava in sight of the landing: no rocks there. */
	public static final int GATE_X = Exits.ARRIVE_X, GATE_Z = Exits.ARRIVE_Z - 54;

	/** Open pools of lava, one in some of every 150x150 block cells, kept free of rock so a great build can rise out of them. */
	public static final int POOL_CELL = 240, POOL_R = 24;

	public static double[] pool(long seed, int cx, int cz) {
		if (Noise.hash(seed + 77, cx, cz) > 0.55) return null;
		double x = cx * POOL_CELL + 35 + Noise.hash(seed + 78, cx, cz) * (POOL_CELL - 70);
		double z = cz * POOL_CELL + 35 + Noise.hash(seed + 79, cx, cz) * (POOL_CELL - 70);
		if (Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 70) return null;
		double[] e = Exits.nearest(seed, x, z);
		if (e != null && Terrain.dist(x, z, e[0], e[1]) < SHRINE + 40) return null;
		return new double[]{Math.floor(x), Math.floor(z)};
	}

	private static boolean inPool(long seed, int x, int z) {
		int cx = Math.floorDiv(x, POOL_CELL), cz = Math.floorDiv(z, POOL_CELL);
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
			double[] p = pool(seed, cx + dx, cz + dz);
			if (p != null && Math.abs(x - p[0]) < POOL_R && Math.abs(z - p[1]) < POOL_R) return true;
		}
		return false;
	}

	private static boolean platform(long seed, int x, int z) {
		if (inPool(seed, x, z)) return true;
		if (Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X, Exits.ARRIVE_Z) < LANDING + 0.5) return true;
		if (Math.abs(x - GATE_X) < 26 && Math.abs(z - GATE_Z) < 11) return true;
		double[] e = Exits.near(seed, x, z);
		return e != null && Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]) < SHRINE;
	}

	/** Where the altar stone is (the top of the shrine). */
	public static final int ALTAR_Y = TOP + 4;

	@Override public int top(long seed, int x, int z) { return ROOF; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		c.set(0, BEDROCK);
		c.fill(1, 14, ROCK);
		c.fill(15, LAVA, LAVA_S);
		roof(c, seed, x, z);
		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		double da = Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X, Exits.ARRIVE_Z);
		if (de < SHRINE) { shrine(c, seed, x, z, e, de); return; }
		if (da < LANDING + 0.5) { landing(c, seed, x, z, da); return; }
		long id = rockAt(seed, x, z);
		if (id != NONE) { rock(c, seed, x, z, id); return; }
		if (de > SHRINE + 8 && da > LANDING + 8) {
			lavafall(c, seed, x, z);
			portal(c, seed, x, z);
			Region reg = region(seed, x, z);
			if (reg != Region.SEA && !inPool(seed, x, z)) { crust(c, seed, x, z, reg); return; }
		}
		// glowing crust drifting on the lava
		if (Noise.fbm2(seed + 90, x, z, 6, 2) > 0.78) c.set(LAVA, MAGMA);
	}

	/** The lands of the Spread: the plain lava sea, fields of obsidian and black glass, and the soul sand valleys. */
	public enum Region { SEA, GLASS, SOUL }

	public static Region region(long seed, int x, int z) {
		double r = Noise.fbm2(seed + 400, x, z, 340, 2);
		if (Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 60) return Region.SEA;
		return r > 0.62 ? Region.GLASS : r < 0.36 ? Region.SOUL : Region.SEA;
	}

	/** A lava river winding through the crust: true where it runs. */
	private static boolean river(long seed, int x, int z) {
		double wx = x + (Noise.fbm2(seed + 402, x, z, 50, 2) - 0.5) * 40;
		return Noise.ridge2(seed + 401, wx, z, 120, 2) > 0.9;
	}

	/** In the obsidian fields and the soul valleys the lava has cooled to a crust you can walk on, cut by rivers. */
	private static void crust(Col c, long seed, int x, int z, Region reg) {
		double n = Noise.fbm2(seed + 403, x, z, 40, 2);
		if (n < 0.42 || river(seed, x, z)) return;
		double h = Noise.hash(seed + 404, x, z);
		if (reg == Region.GLASS) {
			c.fill(LAVA - 2, LAVA, Blocks.OBSIDIAN.getDefaultState());
			if (h < 0.06) c.set(LAVA, Blocks.CRYING_OBSIDIAN.getDefaultState());
			// shards of black glass standing up out of the field
			if (h > 0.975) {
				int t = 1 + (int) (Noise.hash(seed + 405, x, z) * 6);
				for (int y = LAVA + 1; y <= LAVA + t; y++) c.set(y, Noise.hash3(seed + 406, x, y, z) < 0.5 ? Blocks.TINTED_GLASS.getDefaultState()
						: Noise.hash3(seed + 407, x, y, z) < 0.6 ? Blocks.BLACK_STAINED_GLASS.getDefaultState() : Blocks.OBSIDIAN.getDefaultState());
			}
		} else {
			c.fill(LAVA - 2, LAVA - 1, Blocks.BASALT.getDefaultState());
			c.set(LAVA, n > 0.6 ? Blocks.SOUL_SAND.getDefaultState() : Blocks.SOUL_SOIL.getDefaultState());
			if (h > 0.985) c.fill(LAVA + 1, LAVA + 2 + (int) (Noise.hash(seed + 408, x, z) * 3), Blocks.BONE_BLOCK.getDefaultState());
			else if (h > 0.965 && n <= 0.6) c.set(LAVA + 1, Blocks.SOUL_FIRE.getDefaultState());
			else if (h > 0.955) c.fill(LAVA + 1, LAVA + 1 + (int) (Noise.hash(seed + 409, x, z) * 5), Blocks.BASALT.getDefaultState());
		}
	}

	private void rock(Col c, long seed, int x, int z, long id) {
		int top = rockTop(seed, x, z, id);
		int kind = (int) (id >> 8) & 0xff;
		boolean edge = kind == 0 && top <= TOP + 1;
		double streak = Noise.fbm2(seed + 30, x * 0.6, z * 0.6, 5, 2);
		for (int y = LAVA - 6; y <= top; y++) {
			double h = Noise.hash3(seed + 31, x, y, z);
			BlockState b;
			if (y >= LAVA && y <= LAVA + 1 && h < 0.45) b = MAGMA;                // glowing where it meets the lava
			else if (h < 0.025) b = VEIN;
			else if (edge && (y + (int) (streak * 6)) % 7 < 4) b = BASALT;        // column faces on the cliffs
			else if (streak < 0.33) b = Blocks.POLISHED_BLACKSTONE.getDefaultState();
			else b = ROCK;
			c.set(y, b);
		}
		// the surface
		double s = Noise.fbm2(seed + 32, x, z, 4, 2), h = Noise.hash(seed + 33, x, z);
		// the surface: blackstone and basalt, netherrack patches (vanilla fire burns on them), soul soil hollows
		Region reg = region(seed, x, z);
		if (reg == Region.GLASS) c.set(top, h < 0.05 ? Blocks.CRYING_OBSIDIAN.getDefaultState() : s < 0.6 ? Blocks.OBSIDIAN.getDefaultState() : ROCK);
		else if (reg == Region.SOUL) c.set(top, s < 0.45 ? Blocks.SOUL_SOIL.getDefaultState() : s < 0.75 ? Blocks.SOUL_SAND.getDefaultState() : BASALT);
		else c.set(top, s < 0.25 ? SMOOTH : s > 0.8 ? BLACK : s > 0.74 ? Blocks.SOUL_SOIL.getDefaultState() : h < 0.03 ? Blocks.GILDED_BLACKSTONE.getDefaultState() : h < 0.3 ? BASALT : ROCK);
		if (kind == 0) {
			// small spires and rubble on the islands
			if (h > 0.985) c.fill(top + 1, top + 2 + (int) (Noise.hash(seed + 34, x, z) * 4), BASALT);
			else if (h > 0.96) c.set(top + 1, Blocks.BLACKSTONE_SLAB.getDefaultState());
			else if (h > 0.945) c.set(top + 1, Blocks.POLISHED_BLACKSTONE_BUTTON.getDefaultState().with(Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.FLOOR));
		}
	}

	private void landing(Col c, long seed, int x, int z, double da) {
		c.fill(LAVA - 6, TOP - 1, ROCK);
		c.set(TOP, da > LANDING - 0.8 ? CRACKED : Noise.hash(seed + 50, x, z) < 0.2 ? CRACKED : BRICKS);
	}

	// ------------------------------------------------------------------ the roof

	private void roof(Col c, long seed, int x, int z) {
		int hang = (int) (Noise.fbm2(seed + 9, x, z, 22, 3) * 26);
		c.fill(ROOF - hang, ROOF + 6, ROCK);
		c.fill(ROOF + 7, ROOF + 10, ROCK);
		// stalactites: tapering spikes, the long ones reach far down
		int gx = Math.floorDiv(x, 9), gz = Math.floorDiv(z, 9);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) {
			int sx = gx + ax, sz = gz + az;
			if (Noise.hash(seed + 60, sx, sz) > 0.55) continue;
			double px = sx * 9 + 1.5 + Noise.hash(seed + 61, sx, sz) * 6, pz = sz * 9 + 1.5 + Noise.hash(seed + 62, sx, sz) * 6;
			double base = 1.3 + Noise.hash(seed + 63, sx, sz) * 2.6;
			double len = 6 + Math.pow(Noise.hash(seed + 64, sx, sz), 2) * 40;
			double d = Terrain.dist(x + 0.5, z + 0.5, px, pz);
			if (d >= base) continue;
			int from = ROOF - (int) (Noise.fbm2(seed + 9, px, pz, 22, 3) * 26);
			int bottom = from - (int) (len * Math.pow(1 - d / base, 1.4));
			for (int y = bottom; y <= from; y++) c.set(y, Noise.hash3(seed + 65, x, y, z) < 0.3 ? BASALT : Noise.hash3(seed + 66, x, y, z) < 0.03 ? VEIN : ROCK);
			if (d < 0.75) c.set(bottom - 1, Blocks.POINTED_DRIPSTONE.getDefaultState()
					.with(Properties.VERTICAL_DIRECTION, Direction.DOWN).with(Properties.THICKNESS, Thickness.TIP));
		}
	}

	private void lavafall(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 44), gz = Math.floorDiv(z, 44);
		if (Noise.hash(seed + 70, gx, gz) > 0.5) return;
		int fx = gx * 44 + 8 + (int) (Noise.hash(seed + 71, gx, gz) * 28), fz = gz * 44 + 8 + (int) (Noise.hash(seed + 72, gx, gz) * 28);
		boolean wide = Noise.hash(seed + 73, gx, gz) < 0.5;
		if (!(x == fx && z == fz) && !(wide && x == fx + 1 && z == fz)) return;
		int from = ROOF - (int) (Noise.fbm2(seed + 9, x, z, 22, 3) * 26) - 1;
		c.fill(LAVA + 1, from - 1, LAVA_FALL);
		c.set(from, LAVA_S);
	}

	/** A broken portal frame hanging on chains over the lava. Step through it and you burn. */
	private void portal(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 17), gz = Math.floorDiv(z, 17);
		if (Noise.hash(seed + 80, gx, gz) > 0.3) return;
		boolean alongX = Noise.hash(seed + 81, gx, gz) < 0.5;
		int ox = gx * 17 + 5 + (int) (Noise.hash(seed + 82, gx, gz) * 7), oz = gz * 17 + 5 + (int) (Noise.hash(seed + 83, gx, gz) * 7);
		int u = alongX ? x - ox : z - oz, v = alongX ? z - oz : x - ox;
		if (v != 0 || u < 0 || u > 3) return;
		int y0 = TOP + 3 + (int) (Noise.hash(seed + 84, gx, gz) * 7);
		boolean side = u == 0 || u == 3;
		int missing = (int) (Noise.hash(seed + 85, gx, gz) * 6); // one corner may have fallen off
		for (int dy = 0; dy <= 4; dy++) {
			boolean frame = side || dy == 0 || dy == 4;
			if (frame) {
				if (missing == 1 && u == 0 && dy == 4 || missing == 2 && u == 3 && dy == 0) continue;
				c.set(y0 + dy, Noise.hash3(seed + 86, x, y0 + dy, z) < 0.3 ? CRYING : OBSIDIAN);
			} else {
				c.set(y0 + dy, Blocks.NETHER_PORTAL.getDefaultState().with(NetherPortalBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z));
			}
		}
		// chains up into the dark from the two top corners
		if (side) {
			int roof = ROOF - (int) (Noise.fbm2(seed + 9, x, z, 22, 3) * 26) - 1;
			c.fill(y0 + 5, Math.min(roof, y0 + 60), CHAIN);
		}
	}

	// ------------------------------------------------------------------ the shrine

	private static final Direction[] DIRS = {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH};

	/** Stairs on a tier's edge face the middle, so you walk up toward the altar. */
	private static BlockState stairTo(double dx, double dz) {
		Direction d = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.WEST : Direction.EAST) : (dz > 0 ? Direction.NORTH : Direction.SOUTH);
		return Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.getDefaultState().with(StairsBlock.FACING, d);
	}

	/**
	 * The platform the temple stands on (the temple itself is a build placed over it): a broad shelf of
	 * blackstone with a ragged rim, worn brick paving, a gilded ring, and a few broken pillars round the edge.
	 */
	private void shrine(Col c, long seed, int x, int z, double[] e, double de) {
		double rim = SHRINE - 2.5 + Noise.fbm2(seed + 47, x, z, 7, 3) * 3.5;
		if (de > rim) {
			// the rim breaks up into lava-washed rubble
			if (Noise.hash(seed + 48, x, z) < 0.35) c.fill(LAVA - 3, LAVA + (Noise.hash(seed + 49, x, z) < 0.4 ? 1 : 0), ROCK);
			return;
		}
		int ex = (int) Math.floor(e[0]), ez = (int) Math.floor(e[1]);
		c.fill(LAVA - 6, TOP, ROCK);
		c.set(LAVA, MAGMA);
		if (de > rim - 1.5) { c.set(TOP, Noise.hash(seed + 46, x, z) < 0.5 ? SMOOTH : ROCK); return; }
		double crack = Noise.hash(seed + 40, x, z);
		BlockState floor = de > 26.5 && de < 27.6 ? GILDED : crack < 0.22 ? CRACKED : crack < 0.3 ? POLISHED : BRICKS;
		c.set(TOP + 1, floor);
		// the old ring of pillars outside the temple, most of them broken off
		for (int k = 0; k < 8; k++) {
			double a = k * Math.PI / 4 + 0.39;
			int px = ex + (int) Math.round(Math.cos(a) * 24.5), pz = ez + (int) Math.round(Math.sin(a) * 24.5);
			if (x != px || z != pz) continue;
			boolean broken = Noise.hash(seed + 43, ex + k, ez) < 0.6;
			int h = broken ? 2 + (int) (Noise.hash(seed + 44, ex + k, ez) * 5) : 11;
			c.fill(TOP + 2, TOP + 1 + h, P_BASALT);
			c.set(TOP + 2 + h, broken ? Blocks.POLISHED_BLACKSTONE_SLAB.getDefaultState() : CHISELED);
			if (!broken) c.set(TOP + 3 + h, Blocks.SOUL_LANTERN.getDefaultState());
		}
		// the altar is set again by the temple build; it is kept here too so every check finds it
		if (x == ex && z == ez) c.set(ALTAR_Y, CHISELED);
	}
}
