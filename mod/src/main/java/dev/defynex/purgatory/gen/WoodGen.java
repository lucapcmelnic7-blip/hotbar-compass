package dev.defynex.purgatory.gen;

import dev.defynex.purgatory.Sector;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;

/** Sector III: an endless dead pale forest. The exit is a cave under a stone mound. */
public class WoodGen extends SectorGen {
	public static int ground(long seed, int x, int z) {
		return 64 + (int) (Noise.fbm(seed + 2, x, z, 50) * 5);
	}

	@Override
	protected void column(Col c, long seed, int x, int z) {
		int g = ground(seed, x, z);
		c.set(0, Blocks.BEDROCK.getDefaultState());
		c.fill(1, g - 4, Blocks.DEEPSLATE.getDefaultState());
		c.fill(g - 3, g - 1, Blocks.DIRT.getDefaultState());
		double n = Noise.fbm(seed + 4, x, z, 9);
		BlockState top = n < 0.4 ? Blocks.PODZOL.getDefaultState() : n < 0.7 ? Blocks.COARSE_DIRT.getDefaultState() : Blocks.PALE_MOSS_BLOCK.getDefaultState();
		c.set(g, top);

		double[] e = Sector.HOLLOW_WOOD.exit(seed);
		double de = dist(x + 0.5, z + 0.5, e[0], e[1]);
		if (de < 9) { mound(c, seed, x, z, e, de); return; }
		if (dist(x, z, 0, 0) < 5) return;

		// trees: one trunk per 6x6 cell, at a random spot inside it
		int cx = Math.floorDiv(x, 6), cz = Math.floorDiv(z, 6);
		if (Noise.hash(seed + 7, cx, cz) < 0.72) {
			int tx = cx * 6 + (int) (Noise.hash(seed + 8, cx, cz) * 5);
			int tz = cz * 6 + (int) (Noise.hash(seed + 9, cx, cz) * 5);
			int h = 9 + (int) (Noise.hash(seed + 10, cx, cz) * 12);
			if (x == tx && z == tz) {
				c.fill(g + 1, g + h, Blocks.PALE_OAK_LOG.getDefaultState());
				return;
			}
			// a few bare branches sticking out near the top
			int bx = (int) (Noise.hash(seed + 11, cx, cz) * 3) - 1, bz = (int) (Noise.hash(seed + 12, cx, cz) * 3) - 1;
			if ((bx != 0 || bz != 0) && x == tx + bx && z == tz + bz) {
				c.set(g + h - 2, Blocks.PALE_OAK_WOOD.getDefaultState());
				c.set(g + h - 3, Blocks.PALE_HANGING_MOSS.getDefaultState());
				return;
			}
		}
		if (top == Blocks.PALE_MOSS_BLOCK.getDefaultState() && Noise.hash(seed + 13, x, z) < 0.25) c.set(g + 1, Blocks.PALE_MOSS_CARPET.getDefaultState());
	}

	/** A low stone mound with a tunnel facing the start, sinking into a pit at its centre. */
	private void mound(Col c, long seed, int x, int z, double[] e, double de) {
		int g = ground(seed, (int) e[0], (int) e[1]);
		int h = (int) Math.round(7 - de * 0.85);
		for (int y = g - 8; y <= g + h; y++) {
			double n = Noise.hash(seed, x * 7L + y, z);
			c.set(y, n < 0.5 ? Blocks.DEEPSLATE.getDefaultState() : n < 0.8 ? Blocks.COBBLED_DEEPSLATE.getDefaultState() : Blocks.MOSSY_COBBLESTONE.getDefaultState());
		}
		double len = Math.hypot(e[0], e[1]);
		double ux = -e[0] / len, uz = -e[1] / len; // points back toward the start
		double px = x + 0.5 - e[0], pz = z + 0.5 - e[1];
		double t = px * ux + pz * uz, w = Math.abs(-px * uz + pz * ux);
		if (t > -1 && t < 10 && w <= 1.6) {
			int floor = t < 1.8 ? g - 7 : g;
			for (int y = floor; y <= g + 3; y++) c.set(y, Blocks.AIR.getDefaultState());
		}
	}
}
