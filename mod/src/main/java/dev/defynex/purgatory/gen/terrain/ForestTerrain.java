package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.Blocks2;
import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.SnowBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.Thickness;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

/**
 * III. The Frozen Wood: an endless dead forest under a full moon. Frost-crusted trunks, crooked branches with snow
 * on them and pale moss hanging down; the big trees stand on arched roots you can crawl under in a storm.
 * Fallen trunks, frozen ponds, boulders under snow. Exit: a cave mouth in a rounded stone hill.
 */
public final class ForestTerrain implements Terrain {
	public static final int CELL = 7;
	private static final BlockState SNOW = Blocks.SNOW_BLOCK.getDefaultState(), DIRT = Blocks.DIRT.getDefaultState(),
			STONE = Blocks.STONE.getDefaultState(), DEEP = Blocks.DEEPSLATE.getDefaultState(), BEDROCK = Blocks.BEDROCK.getDefaultState(),
			LOG = Blocks2.FROZEN_LOG.getDefaultState(), MOSS = Blocks.PALE_HANGING_MOSS.getDefaultState(),
			COBBLE = Blocks.COBBLED_DEEPSLATE.getDefaultState(), MOSSY = Blocks.MOSSY_COBBLESTONE.getDefaultState(),
			BRICK = Blocks.STONE_BRICKS.getDefaultState(), CRACKED = Blocks.CRACKED_STONE_BRICKS.getDefaultState(),
			MOSSY_BRICK = Blocks.MOSSY_STONE_BRICKS.getDefaultState(), PACKED = Blocks.PACKED_ICE.getDefaultState(),
			ICE = Blocks.ICE.getDefaultState(), WATER = Blocks.WATER.getDefaultState(), GRAVEL = Blocks.GRAVEL.getDefaultState(),
			TWIG = Blocks.PALE_OAK_FENCE.getDefaultState();

	private static BlockState log(Direction.Axis a) { return LOG.with(PillarBlock.AXIS, a); }
	/** Bark on every side: for roots and branches, so no cut ends show. */
	private static BlockState wood(Direction.Axis a) { return Blocks2.FROZEN_WOOD.getDefaultState().with(PillarBlock.AXIS, a); }
	private static BlockState snow(int n) { return Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, Math.max(1, Math.min(8, n))); }

	public static int ground(long seed, int x, int z) {
		return 64 + (int) (Noise.fbm2(seed + 2, x, z, 70, 3) * 9);
	}

	/** The tree whose cell this is: {x, z, height, big(0/1)} or null. Big trees have a 2x2 trunk. */
	static int[] tree(long seed, int x, int z) {
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
		if (Noise.hash(seed + 7, cx, cz) > 0.7) return null;
		int tx = cx * CELL + 1 + (int) (Noise.hash(seed + 8, cx, cz) * (CELL - 3));
		int tz = cz * CELL + 1 + (int) (Noise.hash(seed + 9, cx, cz) * (CELL - 3));
		boolean big = Noise.hash(seed + 10, cx, cz) < 0.16;
		int h = (big ? 20 : 10) + (int) (Noise.hash(seed + 11, cx, cz) * 10);
		return new int[]{tx, tz, h, big ? 1 : 0};
	}

	@Override
	public int top(long seed, int x, int z) {
		int[] t = tree(seed, x, z);
		int g = ground(seed, x, z);
		if (t != null && x - t[0] >= 0 && x - t[0] <= t[3] && z - t[1] >= 0 && z - t[1] <= t[3]) return g + t[2];
		return g;
	}

	private static boolean pond(long seed, int x, int z) { return Noise.fbm2(seed + 4, x, z, 30, 2) > 0.79; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		int g = ground(seed, x, z);
		c.set(0, BEDROCK);
		c.fill(1, g - 5, DEEP);
		c.fill(g - 4, g - 2, STONE);
		c.set(g - 1, DIRT);
		c.set(g, SNOW);
		int layers = 1 + (int) (Noise.fbm2(seed + 3, x, z, 6, 2) * 4);

		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		if (de < 13) { mound(c, seed, x, z, e, de); return; }
		if (Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 4) { c.set(g + 1, snow(layers)); return; }

		// frozen ponds: clear ice over black water, a rim of drifted snow
		if (pond(seed, x, z)) {
			c.set(g - 1, WATER);
			c.set(g, Noise.hash(seed + 5, x, z) < 0.15 ? PACKED : ICE);
			return;
		}
		boolean rim = pond(seed, x + 1, z) || pond(seed, x - 1, z) || pond(seed, x, z + 1) || pond(seed, x, z - 1);

		boolean snowTop = true;
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) {
			int[] t = tree(seed, (cx + ax) * CELL, (cz + az) * CELL);
			if (t == null) continue;
			int tg = ground(seed, t[0], t[1]);
			if (pond(seed, t[0], t[1])) continue;
			int ox = x - t[0], oz = z - t[1];
			if (t[3] == 1) snowTop &= bigTree(c, seed, t, tg, ox, oz);
			else if (ox == 0 && oz == 0) { c.fill(tg + 1, tg + t[2], log(Direction.Axis.Y)); snowTop = false; }
			branches(c, seed, t, tg, ox, oz);
		}
		if (snowTop && fallen(c, seed, x, z, g)) snowTop = false;
		if (snowTop && boulder(c, seed, x, z, g)) snowTop = false;
		if (snowTop) c.set(g + 1, snow(rim ? layers + 2 : layers));
	}

	/** A big tree: 2x2 trunk standing on arched roots, a hollow underneath. Returns false where the snow shouldn't go. */
	private static boolean bigTree(Col c, long seed, int[] t, int tg, int ox, int oz) {
		boolean trunk = ox >= 0 && ox <= 1 && oz >= 0 && oz <= 1;
		if (trunk) {
			c.fill(tg + 5, tg + t[2], log(Direction.Axis.Y));
			c.set(tg + 4, wood(ox == oz ? Direction.Axis.X : Direction.Axis.Z));
			for (int y = tg + 1; y < tg + 4; y++) c.set(y, AIR);
			return false;
		}
		// distance out from the trunk's edge (0 = touching it)
		int rx = ox < 0 ? -ox : ox > 1 ? ox - 1 : 0, rz = oz < 0 ? -oz : oz > 1 ? oz - 1 : 0;
		int r = Math.max(rx, rz);
		if (r > 2) return true;
		boolean corner = rx == r && rz == r;
		if (r == 2 && corner) { c.fill(tg + 1, tg + 2, wood(Direction.Axis.Y)); c.set(tg + 3, wood(rx > 0 ? Direction.Axis.X : Direction.Axis.Z)); return false; }
		if (r == 2 && (rx == 0 || rz == 0) && Noise.hash(seed + 12, ox + t[0], oz + t[1]) < 0.5) {
			c.set(tg + 1, wood(Direction.Axis.Y)); // a root reaching down between the arches
			c.set(tg + 2, wood(rx > 0 ? Direction.Axis.X : Direction.Axis.Z));
			return false;
		}
		if (r == 2) { c.set(tg + 3, wood(rx > rz ? Direction.Axis.X : Direction.Axis.Z)); c.set(tg + 4, snow(1)); return true; }
		c.set(tg + 4, wood(rx > rz ? Direction.Axis.X : Direction.Axis.Z));
		if (corner) c.set(tg + 5, snow(2));
		return true;
	}

	private static final int[][] DIRS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};

	/** Bare branches reaching out and up, crooked, snow lying on them, pale moss hanging off the ends. */
	private static void branches(Col c, long seed, int[] t, int tg, int ox, int oz) {
		boolean big = t[3] == 1;
		if (Math.abs(ox) > 7 || Math.abs(oz) > 7) return;
		int n = big ? 7 : 3 + (int) (Noise.hash(seed + 40, t[0], t[1]) * 2);
		int bottom = big ? 11 : 4;
		for (int i = 0; i < n; i++) {
			double hi = Noise.hash(seed + 41 + i, t[0], t[1]);
			int[] d = DIRS[(int) (Noise.hash(seed + 51 + i, t[0], t[1]) * 8)];
			int len = (big ? 4 : 2) + (int) (Noise.hash(seed + 61 + i, t[0], t[1]) * (big ? 3 : 2));
			int y0 = tg + bottom + (int) (hi * (t[2] - bottom - 1));
			// big trunks are 2 wide: branches leave from the side they point at
			int sx = big && d[0] > 0 ? 1 : 0, sz = big && d[1] > 0 ? 1 : 0;
			for (int k = 1; k <= len; k++) {
				if (sx + d[0] * k != ox || sz + d[1] * k != oz) continue;
				int y = y0 + k / 2;
				c.set(y, wood(d[0] != 0 ? Direction.Axis.X : Direction.Axis.Z));
				if (k == len) {
					c.set(y + 1, TWIG);
					int moss = 1 + (int) (Noise.hash(seed + 71 + i, t[0], t[1]) * 4);
					for (int m = 1; m <= moss; m++) c.set(y - m, MOSS);
				} else if (k % 2 == 1) {
					c.set(y + 1, snow(1 + (int) (Noise.hash(seed + 81 + i, t[0], t[1]) * 2)));
				}
			}
		}
		// a forked crown
		int top = tg + t[2];
		if (ox == (big ? 2 : 1) && oz == 0) { c.set(top - 1, wood(Direction.Axis.X)); c.set(top, wood(Direction.Axis.Y)); c.set(top + 1, TWIG); }
		if (ox == -1 && oz == (big ? 1 : 0)) { c.set(top + 1, wood(Direction.Axis.Y)); c.set(top + 2, TWIG); }
	}

	@Override
	public double[] showcase(long seed) {
		for (int cx = 30; cx < 60; cx++) for (int cz = 30; cz < 60; cz++) {
			int[] t = tree(seed, cx * CELL, cz * CELL);
			if (t != null && t[3] == 1 && !pond(seed, t[0], t[1])) return new double[]{t[0] + 1, ground(seed, t[0], t[1]) + 3, t[1] + 9, 180, -10};
		}
		return null;
	}

	/** Fallen trunks lying in the snow, with the broken stump they came from. */
	private static boolean fallen(Col c, long seed, int x, int z, int g) {
		int gx = Math.floorDiv(x, 19), gz = Math.floorDiv(z, 19);
		if (Noise.hash(seed + 20, gx, gz) > 0.4) return false;
		boolean alongX = Noise.hash(seed + 21, gx, gz) < 0.5;
		int sx = gx * 19 + 4 + (int) (Noise.hash(seed + 22, gx, gz) * 8), sz = gz * 19 + 4 + (int) (Noise.hash(seed + 23, gx, gz) * 8);
		int len = 4 + (int) (Noise.hash(seed + 24, gx, gz) * 5);
		int u = alongX ? x - sx : z - sz, v = alongX ? z - sz : x - sx;
		if (v != 0 || u < 0 || u > len + 1) return false;
		int sg = ground(seed, sx, sz);
		if (u == 0) {
			c.fill(g + 1, g + 2, log(Direction.Axis.Y));
			c.set(g + 3, Blocks.PALE_OAK_FENCE.getDefaultState());
			c.set(g + 4, snow(1));
			return true;
		}
		if (u == 1) return true; // the gap where it snapped
		int y = Math.max(g + 1, sg + 1);
		c.set(y, log(alongX ? Direction.Axis.X : Direction.Axis.Z));
		c.set(y + 1, snow(1 + (int) (Noise.hash(seed + 25, x, z) * 3)));
		if (Noise.hash(seed + 26, x, z) < 0.2) c.set(y - 1 > g ? y - 1 : y + 2, y - 1 > g ? MOSS : Blocks.AIR.getDefaultState());
		return true;
	}

	/** Boulders half under the snow. */
	private static boolean boulder(Col c, long seed, int x, int z, int g) {
		int gx = Math.floorDiv(x, 13), gz = Math.floorDiv(z, 13);
		if (Noise.hash(seed + 30, gx, gz) > 0.28) return false;
		double bx = gx * 13 + 3 + Noise.hash(seed + 31, gx, gz) * 7, bz = gz * 13 + 3 + Noise.hash(seed + 32, gx, gz) * 7;
		double r = 1.4 + Noise.hash(seed + 33, gx, gz) * 1.6;
		double d = Terrain.dist(x + 0.5, z + 0.5, bx, bz);
		if (d > r) return false;
		int h = (int) Math.round(Math.sqrt(1 - (d / r) * (d / r)) * r * 1.1);
		for (int y = g; y <= g + h; y++) {
			double n = Noise.hash3(seed + 34, x, y, z);
			c.set(y, n < 0.45 ? STONE : n < 0.75 ? COBBLE : MOSSY);
		}
		c.set(g + h + 1, snow(1 + (int) ((1 - d / r) * 3)));
		return true;
	}

	/**
	 * The exit: a rounded hill of stone and ice with a cave mouth on its south side, framed by an old stone arch
	 * with icicles hanging from it. The tunnel runs in and drops into a pit in the middle of the hill.
	 */
	private void mound(Col c, long seed, int x, int z, double[] e, double de) {
		int g = ground(seed, (int) e[0], (int) e[1]);
		double lump = Noise.fbm2(seed + 90, x, z, 4, 3), big = Noise.fbm2(seed + 95, x, z, 9, 2);
		double edge = 12.5 * (0.75 + big * 0.5);
		int h = (int) Math.round(Math.pow(Math.max(0, 1 - de / edge), 0.6) * (9 + big * 5) + (lump - 0.5) * 6);
		int gx = ground(seed, x, z);
		if (h > 0) {
			for (int y = Math.min(g, gx) - 10; y <= g + h; y++) {
				double n = Noise.hash3(seed + 91, x, y, z);
				c.set(y, n < 0.4 ? DEEP : n < 0.7 ? STONE : n < 0.88 ? COBBLE : MOSSY);
			}
			// ice crust and snow on top
			if (lump > 0.62) c.set(g + h, PACKED);
			c.set(g + h + 1, snow(1 + (int) (lump * 4)));
		} else {
			c.set(gx + 1, snow(2));
		}
		double px = x + 0.5 - e[0], pz = z + 0.5 - e[1];
		int ax = (int) Math.floor(px), az = (int) Math.floor(pz);
		// the tunnel, facing south, and the pit in the middle
		if (pz > -1.5 && pz < 12.5 && Math.abs(px) <= 1.6) {
			int floor = pz < 1.8 ? g - 9 : g + 1;
			for (int y = floor; y <= g + 3; y++) c.set(y, AIR);
			if (pz >= 1.8) c.set(g, GRAVEL);
			if (pz >= 1.8 && Math.abs(px) > 1 && Noise.hash(seed + 92, x, z) < 0.4) c.set(g + 1, snow(1));
		}
		// the arch at the mouth: two piers and a lintel of old stone brick, icicles under it
		if (az == 9 || az == 10) {
			BlockState b = Noise.hash(seed + 93, x, z) < 0.35 ? CRACKED : Noise.hash(seed + 94, x, z) < 0.3 ? MOSSY_BRICK : BRICK;
			if (ax == -2 || ax == 1) c.fill(g + 1, g + 4, b);
			if (ax >= -2 && ax <= 1) c.set(g + 5, b);
			if (az == 10 && (ax == -2 || ax == 1)) c.set(g + 6, Blocks.STONE_BRICK_STAIRS.getDefaultState().with(StairsBlock.FACING, ax < 0 ? Direction.EAST : Direction.WEST));
			if (az == 10 && ax >= -1 && ax <= 0) c.set(g + 6, Blocks.STONE_BRICK_SLAB.getDefaultState());
			if (az == 9 && ax >= -1 && ax <= 0) {
				c.set(g + 4, Blocks.POINTED_DRIPSTONE.getDefaultState().with(Properties.VERTICAL_DIRECTION, Direction.DOWN)
						.with(Properties.THICKNESS, ax == 0 ? Thickness.TIP : Thickness.FRUSTUM));
				if (ax == -1) c.set(g + 3, Blocks.POINTED_DRIPSTONE.getDefaultState().with(Properties.VERTICAL_DIRECTION, Direction.DOWN)
						.with(Properties.THICKNESS, Thickness.TIP));
			}
			if (az == 10 && ax > -2 && ax < 1) c.set(g + 1, snow(1));
		}
		// something was left at the mouth
		if (az == 11 && ax == 2) {
			c.set(g + 1, Blocks.SKELETON_SKULL.getDefaultState().with(Properties.ROTATION, 6));
		}
		if (az == 11 && ax == -3) c.set(g + 1, Blocks.BONE_BLOCK.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.X));
	}
}
