package dev.defynex.purgatory.gen;

import dev.defynex.purgatory.Sector;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;

/** Sector I: an endless dark lake in fog, with rocks and stretches of shore. */
public class LakeGen extends SectorGen {
	public static final int WATER = 62;

	public static int floor(long seed, int x, int z) {
		return 48 + (int) (Noise.fbm(seed, x, z, 40) * 8);
	}

	/** Height of land above the water here, or -1. */
	public static int land(long seed, int x, int z) {
		double[] e = Sector.STILL_WATER.exit(seed);
		if (dist(x, z, 0, 0) < 26 || dist(x, z, e[0], e[1]) < 22) return -1;
		double big = Noise.fbm(seed + 3, x, z, 160);
		double rock = Noise.fbm(seed + 9, x, z, 14);
		int h = -1;
		if (big > 0.70) h = WATER + 1 + (int) ((big - 0.70) * 70);
		if (rock > 0.82) h = Math.max(h, WATER + (int) ((rock - 0.82) * 90));
		return h;
	}

	@Override
	protected void column(Col c, long seed, int x, int z) {
		BlockState water = Blocks.WATER.getDefaultState();
		int fl = floor(seed, x, z);
		c.set(0, Blocks.BEDROCK.getDefaultState());
		c.fill(1, fl - 1, Blocks.DEEPSLATE.getDefaultState());
		c.set(fl, (Noise.hash(seed, x, z) < 0.5 ? Blocks.MUD : Blocks.GRAVEL).getDefaultState());
		int land = land(seed, x, z);
		if (land > 0) {
			c.fill(fl + 1, land - 1, Blocks.TUFF.getDefaultState());
			BlockState top = land <= WATER + 2 ? Blocks.GRAVEL.getDefaultState()
					: Noise.hash(seed + 1, x, z) < 0.3 ? Blocks.MOSSY_COBBLESTONE.getDefaultState() : Blocks.STONE.getDefaultState();
			c.set(land, top);
			if (land <= WATER) c.fill(land + 1, WATER, water);
			return;
		}
		double[] e = Sector.STILL_WATER.exit(seed);
		if (dist(x, z, e[0], e[1]) <= 3.5) {
			// the whirlpool: magma under a downward bubble column drags boats and swimmers down
			c.set(fl, Blocks.MAGMA_BLOCK.getDefaultState());
			c.fill(fl + 1, WATER, Blocks.BUBBLE_COLUMN.getDefaultState().with(BubbleColumnBlock.DRAG, true));
			return;
		}
		c.fill(fl + 1, WATER, water);
	}
}
