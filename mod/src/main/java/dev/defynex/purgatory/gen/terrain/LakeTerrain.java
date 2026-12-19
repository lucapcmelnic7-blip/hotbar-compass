package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.util.math.Direction;

/**
 * I. The Black Lake: endless still water under thick black fog. A muddy floor full of bones far below,
 * a few drowned stone pillars and dead trunks that loom out of the fog, nothing else.
 * Exit: a whirlpool, a funnel in the lake bed that drags you down.
 */
public final class LakeTerrain implements Terrain {
	public static final int WATER = 62;
	/** Whirlpool: funnel radius, and the radius where the downward pull starts. */
	public static final double FUNNEL = 11, PULL = 2.6;

	private static final BlockState STONE = Blocks.DEEPSLATE.getDefaultState(), MUD = Blocks.MUD.getDefaultState(),
			GRAVEL = Blocks.GRAVEL.getDefaultState(), CLAY = Blocks.CLAY.getDefaultState(), SCULK = Blocks.SCULK.getDefaultState(),
			WATER_S = Blocks.WATER.getDefaultState(), BONE = Blocks.BONE_BLOCK.getDefaultState(),
			BASALT = Blocks.BASALT.getDefaultState(), SMOOTH_BASALT = Blocks.SMOOTH_BASALT.getDefaultState(),
			TUFF = Blocks.TUFF.getDefaultState(), BEDROCK = Blocks.BEDROCK.getDefaultState(),
			MAGMA = Blocks.MAGMA_BLOCK.getDefaultState(), SOUL_SOIL = Blocks.SOUL_SOIL.getDefaultState(),
			PULL_DOWN = Blocks.BUBBLE_COLUMN.getDefaultState().with(BubbleColumnBlock.DRAG, true),
			LOG = Blocks.PALE_OAK_LOG.getDefaultState(), DEAD = Blocks.STRIPPED_PALE_OAK_LOG.getDefaultState();

	@Override public int sea() { return WATER; }

	/** The lake bed. */
	public static int floor(long seed, int x, int z) {
		double broad = Noise.fbm2(seed + 1, x, z, 220, 3);
		double fine = Noise.fbm2(seed + 2, x, z, 28, 2);
		return 30 + (int) (broad * 18 + fine * 5);
	}

	/** Height of a drowned pillar here (0 = none): one chance per 44x44 cell. */
	static int pillar(long seed, int x, int z) {
		int cx = Math.floorDiv(x, 44), cz = Math.floorDiv(z, 44);
		if (Noise.hash(seed + 11, cx, cz) > 0.34) return 0;
		double px = cx * 44 + 8 + Noise.hash(seed + 12, cx, cz) * 28, pz = cz * 44 + 8 + Noise.hash(seed + 13, cx, cz) * 28;
		double r = 1.2 + Noise.hash(seed + 14, cx, cz) * 1.9;
		double d = Terrain.dist(x + 0.5, z + 0.5, px, pz);
		// broken, uneven top: higher in the middle
		if (d > r + 0.4) return 0;
		int h = WATER + 2 + (int) (Noise.hash(seed + 15, cx, cz) * 14);
		h -= (int) (d * 2.2 + Noise.hash(seed + 16, x, z) * 2.5);
		return Math.max(WATER - 3, h);
	}

	/** A dead tree trunk leaning out of the water: one chance per 61x61 cell. Returns the top y, or 0. */
	static int trunk(long seed, int x, int z) {
		int cx = Math.floorDiv(x, 61), cz = Math.floorDiv(z, 61);
		if (Noise.hash(seed + 21, cx, cz) > 0.42) return 0;
		int tx = cx * 61 + 6 + (int) (Noise.hash(seed + 22, cx, cz) * 49), tz = cz * 61 + 6 + (int) (Noise.hash(seed + 23, cx, cz) * 49);
		if (x != tx || z != tz) return 0;
		return WATER + 3 + (int) (Noise.hash(seed + 24, cx, cz) * 7);
	}

	@Override
	public double[] showcase(long seed) {
		for (int gx = 2; gx < 8; gx++) for (int gz = 2; gz < 8; gz++) {
			if (Noise.hash(seed + 80, gx, gz) > 0.4) continue;
			int ox = gx * 90 + 20 + (int) (Noise.hash(seed + 81 + 1, gx, gz) * 50), oz = gz * 90 + 20 + (int) (Noise.hash(seed + 83, gx, gz) * 50);
			return new double[]{ox + 3.5, WATER + 4, oz + 7, 180, 25};
		}
		return null;
	}

	/** Rotten rowing boats, half sunk, one end under water. */
	private static boolean wreck(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 90), gz = Math.floorDiv(z, 90);
		if (Noise.hash(seed + 80, gx, gz) > 0.4) return false;
		boolean alongX = Noise.hash(seed + 81, gx, gz) < 0.5;
		int ox = gx * 90 + 20 + (int) (Noise.hash(seed + 82, gx, gz) * 50), oz = gz * 90 + 20 + (int) (Noise.hash(seed + 83, gx, gz) * 50);
		int u = alongX ? x - ox : z - oz, v = alongX ? z - oz : x - ox;
		if (u < 0 || u > 6 || Math.abs(v) > 1) return false;
		int sink = u > 3 ? 1 : 0;                               // the stern is going under
		int y = WATER - sink;
		if (Noise.hash3(seed + 84, x, y, z) < 0.15) return true;   // a plank rotted through
		Direction len = alongX ? Direction.EAST : Direction.SOUTH;
		BlockState plank = Blocks.DARK_OAK_PLANKS.getDefaultState(), slab = Blocks.DARK_OAK_SLAB.getDefaultState();
		if (u == 0 || u == 6) {
			if (v == 0) c.set(y, Blocks.DARK_OAK_STAIRS.getDefaultState().with(net.minecraft.block.StairsBlock.FACING, u == 0 ? len.getOpposite() : len));
			return true;
		}
		if (v == 0) { c.set(y - 1, plank); if (u == 3) c.set(y, slab); return true; } // keel, and a seat
		c.set(y - 1, slab);
		c.set(y, u == 1 || u == 5 ? Blocks.DARK_OAK_STAIRS.getDefaultState().with(net.minecraft.block.StairsBlock.FACING, u == 1 ? len.getOpposite() : len) : plank);
		return true;
	}

	@Override
	public int top(long seed, int x, int z) {
		int p = pillar(seed, x, z), t = trunk(seed, x, z);
		return Math.max(WATER, Math.max(p, t));
	}

	@Override
	public void column(Col c, long seed, int x, int z) {
		int fl = floor(seed, x, z);
		double[] ex = Exits.near(seed, x, z);
		double de = ex == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, ex[0], ex[1]);

		// the whirlpool: a funnel sinking from the lake bed to a hole of fire far down
		if (de < FUNNEL) {
			int funnel = (int) Math.max(6, fl - (FUNNEL - de) * (fl - 6) / FUNNEL * 1.15);
			fl = Math.min(fl, funnel);
		}

		c.set(0, BEDROCK);
		c.fill(1, fl - 4, STONE);
		double n = Noise.hash(seed + 3, x, z);
		double patch = Noise.fbm2(seed + 4, x, z, 18, 2);
		c.fill(fl - 3, fl - 1, patch > 0.62 ? CLAY : MUD);
		c.set(fl, patch > 0.7 ? SCULK : patch < 0.28 ? GRAVEL : n < 0.06 ? SOUL_SOIL : MUD);
		if (de < PULL) {
			c.set(fl, MAGMA);
			c.fill(fl + 1, WATER, PULL_DOWN);
			return;
		}
		c.fill(fl + 1, WATER, WATER_S);
		// jagged rocks standing in a ring around the whirlpool: the only warning you get
		if (ex != null && de > FUNNEL && de < FUNNEL + 7) {
			for (int k = 0; k < 9; k++) {
				double a = k * Math.PI * 2 / 9 + Noise.hash(seed + 30 + k, (long) ex[0], (long) ex[1]) * 0.5;
				double rr = FUNNEL + 2.5 + Noise.hash(seed + 40 + k, (long) ex[0], (long) ex[1]) * 3;
				double sx = ex[0] + Math.cos(a) * rr, sz = ex[1] + Math.sin(a) * rr;
				double d = Terrain.dist(x + 0.5, z + 0.5, sx, sz), w = 0.9 + Noise.hash(seed + 50 + k, (long) ex[0], (long) ex[1]) * 0.8;
				if (d < w) {
					int top = WATER + 1 + (int) ((1 - d / w) * (3 + Noise.hash(seed + 60 + k, (long) ex[0], (long) ex[1]) * 7));
					for (int y = fl; y <= top; y++) c.set(y, Noise.hash3(seed + 70, x, y, z) < 0.35 ? SMOOTH_BASALT : BASALT.with(PillarBlock.AXIS, Direction.Axis.Y));
					return;
				}
			}
		}
		if (de > FUNNEL + 10 && wreck(c, seed, x, z)) return;
		// bones sticking out of the mud
		if (n > 0.996) c.fill(fl + 1, fl + 1 + (int) (Noise.hash(seed + 5, x, z) * 3), BONE);
		else if (n > 0.985) c.set(fl + 1, BONE);

		int p = pillar(seed, x, z);
		if (p > 0 && de > FUNNEL + 3) {
			for (int y = fl; y <= p; y++) {
				double s = Noise.hash3(seed + 6, x, y, z);
				c.set(y, y > WATER + 1 && s < 0.3 ? SMOOTH_BASALT : s < 0.12 ? TUFF : BASALT.with(PillarBlock.AXIS, Direction.Axis.Y));
			}
			// on a few of the tallest, someone left candles burning: tiny lights in the black
			int cx = Math.floorDiv(x, 44), cz = Math.floorDiv(z, 44);
			if (p > WATER + 4 && p >= pillar(seed, x + 1, z) && p >= pillar(seed, x - 1, z) && p >= pillar(seed, x, z + 1) && p >= pillar(seed, x, z - 1)
					&& Noise.hash(seed + 17, cx, cz) < 0.4)
				c.set(p + 1, Blocks.CANDLE.getDefaultState().with(net.minecraft.block.CandleBlock.CANDLES, 1 + (int) (Noise.hash(seed + 18, cx, cz) * 4))
						.with(net.minecraft.block.CandleBlock.LIT, true));
			return;
		}
		int t = trunk(seed, x, z);
		if (t > 0 && de > FUNNEL + 3) {
			c.fill(fl + 1, t, LOG);
			c.set(t, DEAD);
		}
	}
}
