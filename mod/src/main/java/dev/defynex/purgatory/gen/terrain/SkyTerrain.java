package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;

/** VI. The Inverted Sky (first pass): a floor of cloud, the land hanging upside down above. Exit: a gap you fall up through. */
public final class SkyTerrain implements Terrain {
	public static final int CLOUD = 100, LAND = 160;
	private static final BlockState CLOUD_B = Blocks.WHITE_WOOL.getDefaultState(), STONE = Blocks.STONE.getDefaultState(),
			DIRT = Blocks.DIRT.getDefaultState(), GRASS = Blocks.GRASS_BLOCK.getDefaultState();

	@Override public int top(long seed, int x, int z) { return CLOUD; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		double puff = Noise.fbm2(seed + 1, x, z, 24, 3);
		boolean arrive = Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 6;
		if ((puff > 0.42 || arrive) && de > 4) {
			int t = (int) (Math.max(0, puff - 0.42) * 8);
			c.fill(CLOUD - t, CLOUD, CLOUD_B);
		}
		// the land above, upside down: grass facing down
		int hang = (int) (Noise.fbm2(seed + 2, x, z, 60, 3) * 30);
		if (de > 5) {
			c.set(LAND, GRASS);
			c.fill(LAND + 1, LAND + 3, DIRT);
			c.fill(LAND + 4, LAND + 8 + hang, STONE);
		}
	}
}
