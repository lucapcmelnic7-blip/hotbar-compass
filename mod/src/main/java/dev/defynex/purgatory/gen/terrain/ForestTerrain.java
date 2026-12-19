package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SnowBlock;

/**
 * III. The Frozen Wood (first pass): endless dead pale forest in snow. Big trees stand on arched roots
 * you can crawl under in a storm. Exit: a cave mouth under a stone mound.
 */
public final class ForestTerrain implements Terrain {
	public static final int CELL = 7;
	private static final BlockState SNOW = Blocks.SNOW_BLOCK.getDefaultState(), DIRT = Blocks.DIRT.getDefaultState(),
			STONE = Blocks.STONE.getDefaultState(), DEEP = Blocks.DEEPSLATE.getDefaultState(), BEDROCK = Blocks.BEDROCK.getDefaultState(),
			LOG = Blocks.PALE_OAK_LOG.getDefaultState(), WOOD = Blocks.PALE_OAK_WOOD.getDefaultState(),
			MOSS = Blocks.PALE_HANGING_MOSS.getDefaultState(), COBBLE = Blocks.COBBLED_DEEPSLATE.getDefaultState(),
			MOSSY = Blocks.MOSSY_COBBLESTONE.getDefaultState(), PACKED = Blocks.PACKED_ICE.getDefaultState();

	public static int ground(long seed, int x, int z) {
		return 64 + (int) (Noise.fbm2(seed + 2, x, z, 70, 3) * 9);
	}

	/** The tree whose cell this is: {x, z, height, big(0/1)} or null. */
	static int[] tree(long seed, int x, int z) {
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
		if (Noise.hash(seed + 7, cx, cz) > 0.7) return null;
		int tx = cx * CELL + 1 + (int) (Noise.hash(seed + 8, cx, cz) * (CELL - 2));
		int tz = cz * CELL + 1 + (int) (Noise.hash(seed + 9, cx, cz) * (CELL - 2));
		boolean big = Noise.hash(seed + 10, cx, cz) < 0.18;
		int h = (big ? 18 : 10) + (int) (Noise.hash(seed + 11, cx, cz) * 10);
		return new int[]{tx, tz, h, big ? 1 : 0};
	}

	@Override
	public int top(long seed, int x, int z) {
		int[] t = tree(seed, x, z);
		int g = ground(seed, x, z);
		if (t != null && t[0] == x && t[1] == z) return g + t[2];
		return g;
	}

	@Override
	public void column(Col c, long seed, int x, int z) {
		int g = ground(seed, x, z);
		c.set(0, BEDROCK);
		c.fill(1, g - 5, DEEP);
		c.fill(g - 4, g - 2, STONE);
		c.fill(g - 1, g - 1, DIRT);
		c.set(g, SNOW);
		int layers = 1 + (int) (Noise.fbm2(seed + 3, x, z, 6, 2) * 4);
		boolean ice = Noise.fbm2(seed + 4, x, z, 30, 2) > 0.8;
		if (ice) c.set(g, PACKED);

		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		if (de < 10) { mound(c, seed, x, z, e, de); return; }
		if (Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 4) { c.set(g + 1, Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, layers)); return; }

		boolean snowTop = !ice;
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) {
			int[] t = tree(seed, (cx + ax) * CELL, (cz + az) * CELL);
			if (t == null) continue;
			int tg = ground(seed, t[0], t[1]);
			int ox = x - t[0], oz = z - t[1];
			boolean big = t[3] == 1;
			{
				if (ox == 0 && oz == 0) {
					// big trees stand on stilt roots: the trunk starts 4 up, a hollow underneath to hide in
					int start = big ? tg + 4 : tg + 1;
					c.fill(start, tg + t[2], LOG);
					if (big) for (int y = tg + 1; y < start; y++) c.set(y, AIR);
					snowTop = false;
				} else if (big && Math.abs(ox) <= 2 && Math.abs(oz) <= 2) {
					// arched roots: corners reach the ground, sides arch, the middle is open
					boolean corner = Math.abs(ox) == 2 && Math.abs(oz) == 2;
					boolean edge = Math.abs(ox) == 2 || Math.abs(oz) == 2;
					if (corner) c.fill(tg + 1, tg + 3, WOOD);
					else if (edge) c.set(tg + 3, WOOD);
					else c.set(tg + 4, WOOD);
					if (corner) snowTop = false;
				}
			}
			branches(c, seed, t, tg, ox, oz);
		}
		if (snowTop) c.set(g + 1, Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, layers));
	}

	private static final int[][] DIRS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};

	/** Bare branches reaching out and up, crooked, with pale moss hanging off the ends. */
	private static void branches(Col c, long seed, int[] t, int tg, int ox, int oz) {
		if (Math.abs(ox) > 4 || Math.abs(oz) > 4) return;
		boolean big = t[3] == 1;
		int n = big ? 6 : 3 + (int) (Noise.hash(seed + 40, t[0], t[1]) * 2);
		int bottom = big ? 9 : 4;
		for (int i = 0; i < n; i++) {
			double hi = Noise.hash(seed + 41 + i, t[0], t[1]);
			int[] d = DIRS[(int) (Noise.hash(seed + 51 + i, t[0], t[1]) * 8)];
			int len = (big ? 3 : 2) + (int) (Noise.hash(seed + 61 + i, t[0], t[1]) * (big ? 2 : 2));
			int y0 = tg + bottom + (int) (hi * (t[2] - bottom - 1));
			for (int k = 1; k <= len; k++) {
				if (d[0] * k != ox || d[1] * k != oz) continue;
				int y = y0 + k / 2;
				c.set(y, WOOD);
				if (k == len) {
					c.set(y + 1, Blocks.PALE_OAK_FENCE.getDefaultState());
					int moss = 1 + (int) (Noise.hash(seed + 71 + i, t[0], t[1]) * 3);
					for (int m = 1; m <= moss; m++) c.set(y - m, MOSS);
				}
			}
		}
		// a forked crown
		if (Math.abs(ox) == 1 && oz == 0) {
			c.set(tg + t[2] + 1, WOOD);
			c.set(tg + t[2] + 2, Blocks.PALE_OAK_FENCE.getDefaultState());
		}
	}

	/** A low stone mound; its tunnel sinks into a pit at the centre. */
	private void mound(Col c, long seed, int x, int z, double[] e, double de) {
		int g = ground(seed, (int) e[0], (int) e[1]);
		int h = (int) Math.round(8 - de * 0.85);
		for (int y = g - 10; y <= g + h; y++) {
			double n = Noise.hash3(seed, x, y, z);
			c.set(y, n < 0.5 ? DEEP : n < 0.8 ? COBBLE : MOSSY);
		}
		if (h >= 0) c.set(g + h + 1, Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, 2));
		double px = x + 0.5 - e[0], pz = z + 0.5 - e[1];
		// tunnel facing south, sinking into the pit
		if (pz > -1.5 && pz < 11 && Math.abs(px) <= 1.6) {
			int floor = pz < 1.8 ? g - 9 : g;
			for (int y = floor; y <= g + 3; y++) c.set(y, AIR);
		}
	}
}
