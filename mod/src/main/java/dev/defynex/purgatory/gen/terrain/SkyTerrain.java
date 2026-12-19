package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.Blocks2;
import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;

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
		if (Noise.hash(seed + 6, x, z) < 0.12) c.set(under - 1, Blocks.SHORT_GRASS.getDefaultState()); // can't hang, but looks like it does from below
		// trees growing down
		int cx = Math.floorDiv(x, 9), cz = Math.floorDiv(z, 9);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) tree(c, seed, x, z, cx + ax, cz + az);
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
