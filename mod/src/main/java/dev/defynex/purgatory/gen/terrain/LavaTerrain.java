package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.NetherPortalBlock;
import net.minecraft.util.math.Direction;

/** VII. The Spread (first pass): a lava sea in a giant cave, stone pillars to jump on, portals that kill. Exit: the altar. */
public final class LavaTerrain implements Terrain {
	public static final int LAVA = 30, TOP = 44, ROOF = 140;
	/** Pillar grid cell size. */
	public static final int PC = 6;
	private static final BlockState BASALT = Blocks.BASALT.getDefaultState(), BLACK = Blocks.BLACKSTONE.getDefaultState(),
			LAVA_S = Blocks.LAVA.getDefaultState(), BEDROCK = Blocks.BEDROCK.getDefaultState(),
			BRICKS = Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState(), POLISHED = Blocks.POLISHED_BLACKSTONE.getDefaultState();

	/** Pillar top in this 5x5 cell, or 0. */
	public static int pillar(long seed, int x, int z) {
		int cx = Math.floorDiv(x, PC), cz = Math.floorDiv(z, PC);
		if (Noise.hash(seed + 1, cx, cz) > 0.45) return 0;
		double px = cx * PC + 1.7 + Noise.hash(seed + 2, cx, cz) * (PC - 3.4), pz = cz * PC + 1.7 + Noise.hash(seed + 3, cx, cz) * (PC - 3.4);
		double r = 0.8 + Noise.hash(seed + 4, cx, cz) * 0.9;
		if (Terrain.dist(x + 0.5, z + 0.5, px, pz) > r) return 0;
		return TOP - 3 + (int) (Noise.hash(seed + 5, cx, cz) * 7);
	}

	/** Every column of the pillar standing at (x, z), as {x, z}; empty if there is none. */
	public static java.util.List<int[]> pillarColumns(long seed, int x, int z) {
		java.util.List<int[]> out = new java.util.ArrayList<>();
		if (pillar(seed, x, z) == 0) return out;
		int cx = Math.floorDiv(x, PC) * PC, cz = Math.floorDiv(z, PC) * PC;
		for (int i = 0; i < PC; i++) for (int j = 0; j < PC; j++) if (pillar(seed, cx + i, cz + j) > 0) out.add(new int[]{cx + i, cz + j});
		return out;
	}

	@Override public int top(long seed, int x, int z) { return ROOF; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		c.set(0, BEDROCK);
		c.fill(1, 14, BASALT);
		c.fill(15, LAVA, LAVA_S);
		// the roof, far above
		c.fill(ROOF, ROOF + 6, BLACK);
		int hang = (int) (Noise.fbm2(seed + 9, x, z, 14, 2) * 30);
		c.fill(ROOF - hang, ROOF, BASALT);
		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		double da = Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X, Exits.ARRIVE_Z);
		if (da < 5) { c.fill(LAVA - 4, TOP, BLACK); c.set(TOP, POLISHED); return; }
		if (de < 11) {
			c.fill(LAVA - 6, TOP + 1, BLACK);
			c.set(TOP + 1, de < 4 ? BRICKS : POLISHED);
			if (de < 1) c.fill(TOP + 2, TOP + 3, Blocks.CHISELED_POLISHED_BLACKSTONE.getDefaultState());
			return;
		}
		int p = pillar(seed, x, z);
		if (p > 0) { c.fill(LAVA - 3, p, BLACK); c.set(p, BASALT); return; }
		// portals hanging over the lava
		int qx = Math.floorDiv(x, 9), qz = Math.floorDiv(z, 9);
		if (Noise.hash(seed + 31, qx, qz) < 0.25 && de > 16 && da > 10) {
			int ox = qx * 9 + 3, oz = qz * 9 + 3;
			if (z == oz && (x == ox || x == ox + 1)) {
				int y = TOP + 2 + (int) (Noise.hash(seed + 35, qx, qz) * 8);
				c.fill(y, y + 2, Blocks.NETHER_PORTAL.getDefaultState().with(NetherPortalBlock.AXIS, Direction.Axis.X));
			}
		}
	}
}
