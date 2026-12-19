package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.Blocks2;
import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.StairsBlock;
import net.minecraft.util.math.Direction;

/**
 * VI. The Inverted Sky: you walk on a floor of cloud with the world hanging upside down above you:
 * grass facing down, trees growing down toward you. The clouds only hold you while you keep moving.
 * Exit: a round gap in the clouds; drop into it and you fall up.
 */
public final class SkyTerrain implements Terrain {
	public static final int CLOUD = 100, LAND = 168;
	private static final BlockState STONE = Blocks.STONE.getDefaultState(), DIRT = Blocks.DIRT.getDefaultState(),
			GRASS = Blocks.GRASS_BLOCK.getDefaultState(), LOG = Blocks.OAK_LOG.getDefaultState(),
			LEAVES = Blocks.OAK_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT, true),
			ANDESITE = Blocks.ANDESITE.getDefaultState();

	/** The underside of the land overhead (the grass you look up at). */
	public static int under(long seed, int x, int z) { return LAND - (int) (Noise.fbm2(seed + 5, x, z, 40, 2) * 10); }

	/** Cloud thickness here: 0 = a hole. */
	public static int cloud(long seed, int x, int z) {
		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		if (de < 4.5) return 0;
		boolean safe = Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 7 || de < 8;
		double puff = Noise.fbm2(seed + 1, x, z, 26, 3);
		if (puff < 0.4 && !safe) return 0;
		return 1 + (int) (Math.max(0, puff - 0.4) * 9);
	}

	@Override public int top(long seed, int x, int z) { return CLOUD + 3; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		int t = cloud(seed, x, z);
		tower(c, seed, x, z);
		if (t > 0) {
			// puffy: a little higher in the middle of a cloud, a soft underside
			int up = t >= 3 ? 1 + (int) (Noise.fbm2(seed + 3, x, z, 5, 2) * 2.2) - 1 : 0;
			c.fill(CLOUD - t + 1, CLOUD + up, Blocks2.CLOUD.getDefaultState());
		}
		// the land above, upside down
		int hang = (int) (Noise.fbm2(seed + 2, x, z, 70, 3) * 26);
		double rough = Noise.fbm2(seed + 4, x, z, 12, 2);
		int under = LAND - (int) (Noise.fbm2(seed + 5, x, z, 40, 2) * 10);
		c.set(under, GRASS);
		c.fill(under + 1, under + 3, DIRT);
		c.fill(under + 4, Math.min(250, under + 12 + hang), rough > 0.65 ? ANDESITE : STONE);
		double hh = Noise.hash(seed + 6, x, z);
		if (hh < 0.16) c.set(under - 1, Blocks.HANGING_ROOTS.getDefaultState());       // roots dangling from the grass overhead
		else if (hh > 0.996) c.set(under - 1, Blocks.SPORE_BLOSSOM.getDefaultState()); // and now and then a flower, shedding upward
		if (house(c, seed, x, z)) return;
		// trees growing down
		int cx = Math.floorDiv(x, 9), cz = Math.floorDiv(z, 9);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) tree(c, seed, x, z, cx + ax, cz + az);
	}

	@Override
	public double[] showcase(long seed) {
		for (int gx = 2; gx < 8; gx++) for (int gz = 2; gz < 8; gz++) {
			if (Noise.hash(seed + 40, gx, gz) > 0.4) continue;
			int ox = gx * 70 + 15 + (int) (Noise.hash(seed + 41, gx, gz) * 40), oz = gz * 70 + 15 + (int) (Noise.hash(seed + 42, gx, gz) * 40);
			int top = LAND - (int) (Noise.fbm2(seed + 5, ox + 3, oz + 2, 40, 2) * 10);
			return new double[]{ox + 3.5, top - 24, oz + 14, 180, -55};
		}
		return null;
	}

	/** Great heaps of cloud rising out of the floor: landmarks, and something to walk around. */
	private static void tower(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 30), gz = Math.floorDiv(z, 30);
		if (Noise.hash(seed + 30, gx, gz) > 0.4) return;
		double px = gx * 30 + 8 + Noise.hash(seed + 31, gx, gz) * 14, pz = gz * 30 + 8 + Noise.hash(seed + 32, gx, gz) * 14;
		if (Terrain.dist(px, pz, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 14) return;
		double[] e = Exits.near(seed, (int) px, (int) pz);
		if (e != null && Terrain.dist(px, pz, e[0], e[1]) < 16) return;
		double r = 3 + Noise.hash(seed + 33, gx, gz) * 4, d = Terrain.dist(x + 0.5, z + 0.5, px, pz);
		double lump = Noise.fbm2(seed + 34, x, z, 3, 2);
		double edge = r * (0.75 + lump * 0.5);
		if (d > edge) return;
		int h = (int) (Math.sqrt(1 - d / edge) * (4 + Noise.hash(seed + 35, gx, gz) * 9));
		c.fill(CLOUD - 2, CLOUD + h, Blocks2.CLOUD.getDefaultState());
	}

	/**
	 * A cottage hanging upside down from the land: its floor stuck to the grass, its walls hanging, its roof pointing
	 * at the clouds, the chimney lower still. A window, a door that opens onto nothing.
	 */
	private static boolean house(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 70), gz = Math.floorDiv(z, 70);
		if (Noise.hash(seed + 40, gx, gz) > 0.4) return false;
		int ox = gx * 70 + 15 + (int) (Noise.hash(seed + 41, gx, gz) * 40), oz = gz * 70 + 15 + (int) (Noise.hash(seed + 42, gx, gz) * 40);
		int u = x - ox, v = z - oz;
		if (u < -1 || u > 7 || v < -1 || v > 5) return false;
		int top = LAND - (int) (Noise.fbm2(seed + 5, ox + 3, oz + 2, 40, 2) * 10); // where it's stuck to the land
		int here = LAND - (int) (Noise.fbm2(seed + 5, x, z, 40, 2) * 10);
		if (here > top) c.fill(top, here - 1, DIRT); // fill the gap so it's attached
		c.set(top, Blocks.DIRT.getDefaultState());
		boolean wall = u == 0 || u == 6 || v == 0 || v == 4, inside = u >= 0 && u <= 6 && v >= 0 && v <= 4;
		boolean corner = (u == 0 || u == 6) && (v == 0 || v == 4);
		if (inside) {
			c.set(top - 1, Blocks.SPRUCE_PLANKS.getDefaultState());            // the floor (above your head)
			for (int y = top - 5; y <= top - 2; y++) {
				if (corner) c.set(y, Blocks.SPRUCE_LOG.getDefaultState());
				else if (wall) {
					boolean window = (y == top - 3 || y == top - 4) && ((v == 0 || v == 4) && (u == 2 || u == 4));
					boolean door = (u == 0) && v == 2 && (y == top - 2 || y == top - 3);
					c.set(y, window ? Blocks.GLASS.getDefaultState() : door ? AIR : y == top - 2 ? Blocks.STONE_BRICKS.getDefaultState() : Blocks.SPRUCE_PLANKS.getDefaultState());
				} else {
					if (y == top - 2 && u == 3 && v == 2) c.set(y, Blocks.LANTERN.getDefaultState()); // standing on the floor, upside down
					else if (y == top - 2 && u == 5 && v == 1) c.set(y, Blocks.CRAFTING_TABLE.getDefaultState());
					else if (y == top - 2 && u == 1 && v == 3) c.set(y, Blocks.BARREL.getDefaultState());
				}
			}
		}
		// the roof, upside down: layers narrowing toward a ridge that points at the clouds
		for (int k = 0; k <= 3; k++) {
			int lo = -1 + k, hi = 5 - k, y = top - 6 - k;
			if (u < -1 || u > 7 || v < lo || v > hi) continue;
			if (v == lo || v == hi) c.set(y, Blocks.SPRUCE_STAIRS.getDefaultState().with(StairsBlock.FACING, v == lo ? Direction.SOUTH : Direction.NORTH)
					.with(StairsBlock.HALF, net.minecraft.block.enums.BlockHalf.TOP));
			else c.set(y, Blocks.SPRUCE_PLANKS.getDefaultState());
		}
		if (u == 5 && v == 1) c.fill(top - 12, top - 6, Blocks.COBBLESTONE.getDefaultState()); // the chimney
		return true;
	}

	private static void tree(Col c, long seed, int x, int z, int cx, int cz) {
		if (Noise.hash(seed + 20, cx, cz) > 0.35) return;
		int tx = cx * 9 + 2 + (int) (Noise.hash(seed + 21, cx, cz) * 5), tz = cz * 9 + 2 + (int) (Noise.hash(seed + 22, cx, cz) * 5);
		int ox = x - tx, oz = z - tz;
		if (Math.abs(ox) > 2 || Math.abs(oz) > 2) return;
		int under = LAND - (int) (Noise.fbm2(seed + 5, tx, tz, 40, 2) * 10);
		int h = 5 + (int) (Noise.hash(seed + 23, cx, cz) * 4);
		int tip = under - h;
		// leaves: a blob around the bottom of the trunk (which is the top, for this world)
		for (int y = tip - 1; y <= tip + 2; y++) {
			int r = y == tip - 1 ? 1 : 2;
			if (Math.abs(ox) <= r && Math.abs(oz) <= r && !(Math.abs(ox) == 2 && Math.abs(oz) == 2 && Noise.hash3(seed + 24, x, y, z) < 0.5))
				c.set(y, LEAVES);
		}
		if (ox == 0 && oz == 0) c.fill(tip, under - 1, LOG);
	}
}
