package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.Blocks2;
import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CampfireBlock;
import net.minecraft.block.SnowBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.util.math.Direction;
import net.minecraft.state.property.Properties;

/**
 * II. The Ridge: an endless range of snowy crests that slope down into a sea of cloud, and end in it.
 * Campfires burn here and there in the snow. Exit: a rope hanging down a shaft in a lone peak.
 */
public final class MountainTerrain implements Terrain {
	/** Below this you have fallen. */
	public static final int DEATH_Y = 40;
	/** Ground lower than this is open air (the abyss). */
	static final int EDGE = 162;
	/** The exit shaft: radius, and how deep the rope hangs. */
	public static final double SHAFT = 2.6;
	public static final int ROPE_LEN = 46;

	private static final BlockState STONE = Blocks.STONE.getDefaultState(), ANDESITE = Blocks.ANDESITE.getDefaultState(),
			TUFF = Blocks.TUFF.getDefaultState(), CALCITE = Blocks.CALCITE.getDefaultState(), SNOW = Blocks.SNOW_BLOCK.getDefaultState(),
			POWDER = Blocks.POWDER_SNOW.getDefaultState(), PACKED = Blocks.PACKED_ICE.getDefaultState(),
			GRAVEL = Blocks.GRAVEL.getDefaultState(), DEEP = Blocks.DEEPSLATE.getDefaultState(),
			LOG = Blocks.SPRUCE_LOG.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.X),
			LOG_Z = Blocks.SPRUCE_LOG.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.Z),
			FIRE = Blocks.CAMPFIRE.getDefaultState().with(CampfireBlock.LIT, true),
			PLANK = Blocks.SPRUCE_PLANKS.getDefaultState(), FENCE = Blocks.SPRUCE_FENCE.getDefaultState();

	static double raw(long seed, double x, double z) {
		double wx = x + (Noise.fbm2(seed + 7, x, z, 180, 2) - 0.5) * 120;
		double wz = z + (Noise.fbm2(seed + 8, x, z, 180, 2) - 0.5) * 120;
		double r = Noise.ridge2(seed + 40, wx, wz, 300, 5);
		return 60 + r * 190;
	}

	// ------------------------------------------------------------------ the slopes

	/** Grid spacing of the smoothed heights (interpolated in between). */
	private static final int CELL = 4;
	private static final ThreadLocal<java.util.HashMap<Long, Double>> CACHE = ThreadLocal.withInitial(java.util.HashMap::new);
	private static final double[][] RING;
	static {
		java.util.List<double[]> l = new java.util.ArrayList<>();
		for (int r : new int[]{6, 12, 18, 26, 34, 44, 56}) {
			int n = r < 20 ? 8 : 12;
			for (int k = 0; k < n; k++) { double a = (k + (r % 2) * 0.5) * Math.PI * 2 / n; l.add(new double[]{Math.cos(a) * r, Math.sin(a) * r, r}); }
		}
		RING = l.toArray(new double[0][]);
	}

	/**
	 * The ground with every cliff given an apron: no slope anywhere falls faster than one block down per block out,
	 * so the range spreads out at its feet instead of breaking off.
	 */
	private static double apron(long seed, int gx, int gz) {
		var cache = CACHE.get();
		long key = ((long) gx << 32) ^ (gz & 0xffffffffL) ^ (seed * 31);
		Double v = cache.get(key);
		if (v != null) return v;
		double x = gx * CELL, z = gz * CELL;
		double h = raw(seed, x, z);
		for (double[] d : RING) h = Math.max(h, raw(seed, x + d[0], z + d[1]) - d[2] * 1.05);
		if (cache.size() > 200_000) cache.clear();
		cache.put(key, h);
		return h;
	}

	static double smoothRaw(long seed, double x, double z) {
		double fx = x / CELL, fz = z / CELL;
		int gx = (int) Math.floor(fx), gz = (int) Math.floor(fz);
		double tx = fx - gx, tz = fz - gz;
		double a = apron(seed, gx, gz), b = apron(seed, gx + 1, gz), c = apron(seed, gx, gz + 1), d = apron(seed, gx + 1, gz + 1);
		double interp = (a * (1 - tx) + b * tx) * (1 - tz) + (c * (1 - tx) + d * tx) * tz;
		// keep the crests sharp: the real height wins where it is higher
		return Math.max(interp, raw(seed, x, z));
	}

	/** Surface height, or -1 for the abyss. */
	public static int surface(long seed, int x, int z) {
		double h = smoothRaw(seed, x + 0.5, z + 0.5);
		// the arrival: a broad flat-topped shoulder so nobody starts on a knife edge
		double da = Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X, Exits.ARRIVE_Z);
		h = Math.max(h, 196 - Math.max(0, da - 14) * 1.1); // and it falls away gently on every side
		// a lone peak around each exit, with the rope shaft in its top
		double[] e = Exits.near(seed, x, z);
		if (e != null) {
			double de = Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
			h = Math.max(h, 205 - Math.min(de * de * 0.06, 18 + de * 1.1));
		}
		// below the knee the range doesn't break off: it eases down in long slopes into the cloud sea, and ends under it
		if (h < EDGE) h = EDGE - (EDGE - h) * 0.28;
		return h < SEA - 3 ? -1 : (int) h;
	}

	@Override
	public int top(long seed, int x, int z) {
		int s = surface(seed, x, z);
		return s < 0 ? 0 : s + 1;
	}

	/** Where the rope hangs (one block beside the shaft centre) and its top y: {x, z, topY}. */
	public static int[] rope(long seed, double[] exit) {
		int x = (int) Math.floor(exit[0]), z = (int) Math.floor(exit[1]);
		return new int[]{x, z, surface(seed, x, z) + 3};
	}

	/** A campfire spot in this 40x40 cell, if any: {x, z}. */
	public static int[] campfire(long seed, int x, int z) {
		int cx = Math.floorDiv(x, 40), cz = Math.floorDiv(z, 40);
		if (Noise.hash(seed + 51, cx, cz) > 0.38) return null;
		int fx = cx * 40 + 6 + (int) (Noise.hash(seed + 52, cx, cz) * 28), fz = cz * 40 + 6 + (int) (Noise.hash(seed + 53, cx, cz) * 28);
		int s = surface(seed, fx, fz);
		if (s < 0) return null;
		// only on flat-ish ground
		for (int[] o : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) {
			int t = surface(seed, fx + o[0], fz + o[1]);
			if (t < 0 || Math.abs(t - s) > 1) return null;
		}
		return new int[]{fx, fz, s};
	}

	@Override
	public double[] showcase(long seed) {
		for (int r = 0; r < 8; r++) for (int cx = 6 - r; cx <= 6 + r; cx++) for (int cz = 6 - r; cz <= 6 + r; cz++) {
			int[] f = campfire(seed, cx * 40 + 20, cz * 40 + 20);
			if (f != null) return new double[]{f[0] + 0.5, f[2] + 4, f[1] - 6.5, 0, 25};
		}
		return null;
	}

	/** Little stacks of stones that someone built on the crests, to say they were here. */
	private static boolean cairn(Col c, long seed, int x, int z, int s) {
		int gx = Math.floorDiv(x, 27), gz = Math.floorDiv(z, 27);
		if (Noise.hash(seed + 70, gx, gz) > 0.3) return false;
		int px = gx * 27 + 4 + (int) (Noise.hash(seed + 71, gx, gz) * 19), pz = gz * 27 + 4 + (int) (Noise.hash(seed + 72, gx, gz) * 19);
		if (x != px || z != pz) return false;
		int h = 1 + (int) (Noise.hash(seed + 73, gx, gz) * 3);
		c.set(s, Blocks.COBBLESTONE.getDefaultState());
		c.fill(s + 1, s + h, Blocks.COBBLESTONE_WALL.getDefaultState());
		c.set(s + h + 1, Noise.hash(seed + 74, gx, gz) < 0.5 ? Blocks.STONE_BUTTON.getDefaultState().with(Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.FLOOR)
				: Blocks.SNOW.getDefaultState());
		return true;
	}

	/** The sea of cloud the range rises out of: it looks like a floor and holds nothing. */
	public static final int SEA = 150;

	static int seaTop(long seed, int x, int z) {
		double hill = Noise.fbm2(seed + 14, x, z, 16, 2) * 3.5 + Noise.fbm2(seed + 15, x, z, 60, 2) * 4 - 3;
		return SEA + (int) Math.round(hill);
	}

	private static void sea(Col c, long seed, int x, int z, int below) {
		int top = seaTop(seed, x, z), bot = SEA - 7 - (int) (Noise.fbm2(seed + 16, x, z, 9, 2) * 4);
		for (int y = bot; y <= Math.min(top, below - 1); y++) c.set(y, Blocks2.MIST.getDefaultState());
	}

	@Override
	public void column(Col c, long seed, int x, int z) {
		int s = surface(seed, x, z);
		if (s < 0) { sea(c, seed, x, z, 256); return; } // the abyss, and the cloud below it
		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);

		// rock down to a ragged underside, so cliffs look like they go down forever
		int bottom = Math.max(DEATH_Y + 8, s - 90 - (int) (Noise.fbm2(seed + 9, x, z, 30, 2) * 50));
		// where the slope runs into the cloud it is only a thin skin: under the cloud there is nothing to stand on
		if (s < SEA + 8) bottom = Math.max(bottom, s - 2 - (s - (SEA - 3)) / 2);
		if (bottom > SEA - 12) sea(c, seed, x, z, bottom);
		for (int y = bottom; y <= s; y++) {
			double band = Noise.fbm2(seed + 10, x * 0.2 + y * 1.7, z * 0.2, 9, 1);
			BlockState b = band < 0.3 ? ANDESITE : band < 0.38 ? TUFF : band > 0.78 ? CALCITE : y < s - 40 ? DEEP : STONE;
			c.set(y, b);
		}
		// snow on top, ice on the flats, powder drifts in hollows, gravel on steep bits
		int dx = Math.abs(surface(seed, x + 1, z) - surface(seed, x - 1, z)), dz = Math.abs(surface(seed, x, z + 1) - surface(seed, x, z - 1));
		boolean steep = dx > 4 || dz > 4;
		double ice = Noise.fbm2(seed + 11, x, z, 22, 2);
		if (steep) {
			if (Noise.hash(seed + 12, x, z) < 0.3) c.set(s, GRAVEL);
		} else if (ice > 0.72) {
			c.set(s, PACKED);
		} else {
			c.set(s, SNOW);
			c.set(s - 1, SNOW);
			int layers = 1 + (int) (Noise.fbm2(seed + 13, x, z, 7, 2) * 5);
			if (ice < 0.22 && dx + dz <= 1) c.set(s, POWDER); // a soft drift you sink into
			else if (layers > 1) c.set(s + 1, Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, Math.min(4, layers - 1)));
		}

		// the cloud washes up over the lowest slopes
		int st = seaTop(seed, x, z);
		if (s < st) { c.fill(s + 1, st, Blocks2.MIST.getDefaultState()); return; }

		// the exit shaft: a round hole straight down through the peak, with a beam and a rope over it
		if (de < SHAFT + 3) {
			int[] r = rope(seed, e);
			if (de < SHAFT) {
				for (int y = s - ROPE_LEN - 6; y <= s + 2; y++) c.set(y, AIR);
				c.fill(s - ROPE_LEN - 9, s - ROPE_LEN - 7, GRAVEL);
			} else {
				c.fill(s - ROPE_LEN - 9, s, STONE); // a solid rim so the shaft has walls
			}
			if (x == r[0] && z == r[1]) c.fill(s - ROPE_LEN - 5, r[2] - 1, Blocks2.ROPE.getDefaultState());
			// the beam across the shaft, on two posts
			if (z == r[1] && Math.abs(x - r[0]) <= 3) c.set(r[2], LOG);
			if (z == r[1] && Math.abs(x - r[0]) == 3) c.fill(s + 1, r[2] - 1, FENCE);
			// a lantern hanging from the beam, and the rope's spare length coiled on the rim
			if (z == r[1] && x == r[0] + 2) c.set(r[2] - 1, Blocks.LANTERN.getDefaultState().with(net.minecraft.block.LanternBlock.HANGING, true));
			if (z == r[1] + 3 && x == r[0] - 1) { c.set(s + 1, Blocks.BROWN_CARPET.getDefaultState()); }
			if (z == r[1] - 3 && x == r[0] + 1) c.fill(s + 1, s + 2, Blocks.COBBLESTONE_WALL.getDefaultState());
			return;
		}
		if (cairn(c, seed, x, z, s)) return;

		// campfires: a ring of logs to sit on and a fire that keeps the cold away
		int[] f = campfire(seed, x, z);
		if (f != null) {
			int fx = f[0], fz = f[1], fs = f[2];
			int ox = x - fx, oz = z - fz;
			if (Math.abs(ox) <= 3 && Math.abs(oz) <= 3) {
				c.set(fs + 1, AIR);
				c.set(fs, Math.abs(ox) <= 1 && Math.abs(oz) <= 1 ? GRAVEL : SNOW);
				if (ox == 0 && oz == 0) c.set(fs + 1, FIRE);
				else if (oz == -2 && Math.abs(ox) <= 1) c.set(fs + 1, LOG);
				else if (ox == 2 && Math.abs(oz) <= 1) c.set(fs + 1, LOG_Z);
				else if (ox == -2 && oz == 2) { c.set(fs + 1, PLANK); c.set(fs + 2, Blocks.LANTERN.getDefaultState()); }
				// firewood stacked by the fire, and a pot hung to boil
				else if (ox == -3 && (oz == -1 || oz == 0)) { c.set(fs + 1, LOG_Z); if (oz == 0) c.set(fs + 2, LOG_Z); }
				else if (ox == 2 && oz == -2) { c.set(fs + 1, Blocks.CAULDRON.getDefaultState()); }
				else if (ox == 3 && oz == -3) { c.fill(fs + 1, fs + 2, FENCE); c.set(fs + 3, Blocks.LANTERN.getDefaultState()); }
			}
			// a lean-to behind the fire: a plank wall, a sloped roof, a bedroll, a pack
			if (oz >= 3 && oz <= 4 && Math.abs(ox) <= 2) {
				for (int y = s + 1; y < fs + 1; y++) c.set(y, STONE);
				c.set(fs, SNOW);
				if (oz == 4) { c.fill(fs + 1, fs + 2, PLANK); c.set(fs + 3, Blocks.SPRUCE_SLAB.getDefaultState()); c.set(fs + 4, Blocks.SNOW.getDefaultState()); }
				else {
					c.set(fs + 1, AIR);
					c.set(fs + 2, AIR);
					c.set(fs + 3, Blocks.SPRUCE_STAIRS.getDefaultState().with(net.minecraft.block.StairsBlock.FACING, Direction.SOUTH));
					c.set(fs + 4, Blocks.SNOW.getDefaultState());
					if (ox == 0 || ox == 1) c.set(fs + 1, Blocks.LIGHT_GRAY_CARPET.getDefaultState());
					if (ox == -2) { c.set(fs + 1, Blocks.BARREL.getDefaultState()); c.set(fs + 2, Blocks.LANTERN.getDefaultState()); }
					if (ox == 2) c.fill(fs + 1, fs + 2, FENCE);
				}
			}
		}
	}
}
