package dev.defynex.purgatory.gen;

import dev.defynex.purgatory.Sector;
import net.minecraft.block.Blocks;

/** Sector II: a knife-edge ridge running east forever above a sea of cloud. */
public class RidgeGen extends SectorGen {
	public static final int DEATH_Y = 62;

	public static double centerZ(long seed, double x) {
		return 14 * Math.sin(x / 90.0 + (seed & 7)) + 5 * Math.sin(x / 27.0 + 1);
	}

	public static int top(long seed, double x) {
		return 150 + (int) (Noise.value(seed + 5, x / 60.0, 0.5) * 12);
	}

	/** Surface height across the ridge, or -1 for open air. */
	public static int surface(long seed, int x, int z) {
		double dz = Math.abs(z + 0.5 - centerZ(seed, x + 0.5));
		int h = top(seed, x);
		int y = dz <= 1.3 ? h : (int) (h - Math.pow(dz - 1.3, 1.35) * 3.2);
		return y < 66 ? -1 : y;
	}

	@Override
	protected void column(Col c, long seed, int x, int z) {
		c.set(0, Blocks.BEDROCK.getDefaultState());
		int s = surface(seed, x, z);
		double[] e = Sector.RIDGE.exit(seed);
		int ex = (int) Math.floor(e[0]);
		double cz = centerZ(seed, ex + 0.5);
		int h = top(seed, ex);
		// the slide: an ice chute down the south face at the exit
		int along = (int) Math.floor(z - cz);
		if (Math.abs(x - ex) <= 3 && along >= 2 && along <= 70) {
			int sy = (int) (h - 1 - (along - 2) * 0.85);
			int base = Math.max(66, s > 0 ? Math.min(s, sy) - 2 : sy - 3);
			boolean wall = Math.abs(x - ex) == 3;
			c.fill(base, sy - 1, Blocks.STONE.getDefaultState());
			c.set(sy, wall ? Blocks.STONE.getDefaultState() : Blocks.PACKED_ICE.getDefaultState());
			if (wall) c.fill(sy + 1, sy + 2, Blocks.STONE.getDefaultState());
			for (int y = sy + (wall ? 3 : 1); y <= Math.max(sy + 6, s); y++) c.set(y, Blocks.AIR.getDefaultState());
			return;
		}
		if (s < 0) return;
		int bottom = Math.max(60, s - 60);
		for (int y = bottom; y <= s; y++) {
			double n = Noise.hash(seed, x * 31L + y, z);
			c.set(y, n < 0.15 ? Blocks.ANDESITE.getDefaultState() : n < 0.22 ? Blocks.CALCITE.getDefaultState() : Blocks.STONE.getDefaultState());
		}
		if (s > top(seed, x) - 7) c.set(s, Blocks.SNOW_BLOCK.getDefaultState());
		// the red flag on the crest above the slide
		if (x == ex && Math.abs(z + 0.5 - cz) < 0.6) {
			c.fill(s + 1, s + 4, Blocks.SPRUCE_FENCE.getDefaultState());
		}
		if (x == ex && (int) Math.floor(z - cz) == 1 && s > 0) {
			int fy = top(seed, ex) + 3;
			c.fill(fy, fy + 1, Blocks.RED_WOOL.getDefaultState());
		}
	}
}
