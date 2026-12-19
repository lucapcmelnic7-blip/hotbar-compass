package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;

/**
 * IV. The Hollow (first pass): one endless cave system between a floor and a ceiling of stone.
 * Exit: a glowing crack in the floor you drop through.
 */
public final class HollowTerrain implements Terrain {
	public static final int FLOOR = 40, CEIL = 110;
	private static final BlockState STONE = Blocks.DEEPSLATE.getDefaultState(), TUFF = Blocks.TUFF.getDefaultState(),
			BEDROCK = Blocks.BEDROCK.getDefaultState(), DRIP = Blocks.DRIPSTONE_BLOCK.getDefaultState(),
			MAGMA = Blocks.MAGMA_BLOCK.getDefaultState();

	/** Is this spot open cave? */
	public static boolean open(long seed, int x, int y, int z) {
		if (y <= FLOOR || y >= CEIL) return false;
		double big = Noise.value3(seed + 1, x / 34.0, y / 18.0, z / 34.0);
		double small = Noise.value3(seed + 2, x / 11.0, y / 9.0, z / 11.0);
		double v = big * 0.75 + small * 0.25;
		// more open near the middle height
		double mid = 1 - Math.abs((y - 70) / 32.0);
		return v + mid * 0.18 > 0.62;
	}

	@Override
	public int top(long seed, int x, int z) { return CEIL + 10; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		c.set(0, BEDROCK);
		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		for (int y = 1; y <= CEIL + 10; y++) {
			boolean air = open(seed, x, y, z);
			// a clear chamber at the arrival and around each exit
			if (y > FLOOR + 1 && y < FLOOR + 14 && (Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 7 || de < 9)) air = true;
			// a solid floor in the chambers, glowing in a ring around the crack
			if (y == FLOOR + 1 && (de < 9 || Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 7)) {
				c.set(y, de < 3.8 ? MAGMA : STONE);
				continue;
			}
			if (air) continue;
			double n = Noise.hash3(seed + 3, x, y, z);
			c.set(y, n < 0.12 ? TUFF : n < 0.16 ? DRIP : STONE);
		}
		// the crack: a slot through the floor, glowing from below
		if (de < 2.2) {
			for (int y = 2; y <= FLOOR + 1; y++) c.set(y, AIR);
			c.set(1, MAGMA);
		} else if (de < 3.2) {
			// the crack's walls glow on the way down
			for (int y = 2; y <= FLOOR; y += 3) c.set(y, MAGMA);
		}
	}
}
