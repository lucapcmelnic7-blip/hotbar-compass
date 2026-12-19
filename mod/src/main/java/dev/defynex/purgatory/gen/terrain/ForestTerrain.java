package dev.defynex.purgatory.gen.terrain;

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
 * III. The Frozen Wood: an endless pale forest under a full moon, snow on every branch. The trees are vanilla pale oaks
 * and spruces; their canopy is your shelter in a storm. Exit: a cave mouth in a rounded stone hill.
 */
public final class ForestTerrain implements Terrain {
	public static final int CELL = 7;
	private static final BlockState SNOW = Blocks.SNOW_BLOCK.getDefaultState(), DIRT = Blocks.DIRT.getDefaultState(),
			STONE = Blocks.STONE.getDefaultState(), DEEP = Blocks.DEEPSLATE.getDefaultState(), BEDROCK = Blocks.BEDROCK.getDefaultState(),
			MOSS = Blocks.PALE_HANGING_MOSS.getDefaultState(),
			COBBLE = Blocks.COBBLED_DEEPSLATE.getDefaultState(), MOSSY = Blocks.MOSSY_COBBLESTONE.getDefaultState(),
			BRICK = Blocks.STONE_BRICKS.getDefaultState(), CRACKED = Blocks.CRACKED_STONE_BRICKS.getDefaultState(),
			MOSSY_BRICK = Blocks.MOSSY_STONE_BRICKS.getDefaultState(), PACKED = Blocks.PACKED_ICE.getDefaultState(),
			ICE = Blocks.ICE.getDefaultState(), WATER = Blocks.WATER.getDefaultState(), GRAVEL = Blocks.GRAVEL.getDefaultState(),
			TWIG = Blocks.PALE_OAK_FENCE.getDefaultState();

	private static BlockState snow(int n) { return Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, Math.max(1, Math.min(8, n))); }

	public static int ground(long seed, int x, int z) {
		return 64 + (int) (Noise.fbm2(seed + 2, x, z, 70, 3) * 9);
	}

	@Override
	public int top(long seed, int x, int z) { return ground(seed, x, z) + 1; }

	private static boolean pond(long seed, int x, int z) { return Noise.fbm2(seed + 4, x, z, 30, 2) > 0.79; }

	@Override
	public double[] showcase(long seed) { return new double[]{Exits.ARRIVE_X + 0.5, ground(seed, Exits.ARRIVE_X, Exits.ARRIVE_Z) + 3, Exits.ARRIVE_Z + 20.5, 180, 0}; }

	/**
	 * Just the ground: snowy grass and dirt over stone, frozen ponds, open patches of deep snow.
	 * The trees, boulders, moss, flowers and the snow on everything are vanilla's own features (see the biome).
	 */
	@Override
	public void column(Col c, long seed, int x, int z) {
		int g = ground(seed, x, z);
		c.set(0, BEDROCK);
		c.fill(1, g - 5, DEEP);
		c.fill(g - 4, g - 2, STONE);
		c.set(g - 1, DIRT);
		double patch = Noise.fbm2(seed + 3, x, z, 18, 2);
		c.set(g, patch > 0.72 ? SNOW : patch < 0.2 ? Blocks.PODZOL.getDefaultState().with(Properties.SNOWY, true)
				: patch < 0.26 ? Blocks.COARSE_DIRT.getDefaultState() : Blocks.GRASS_BLOCK.getDefaultState().with(Properties.SNOWY, true));
		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		if (de < 13) { mound(c, seed, x, z, e, de); return; }
		if (pond(seed, x, z)) {
			c.set(g - 1, WATER);
			c.set(g, Noise.hash(seed + 5, x, z) < 0.15 ? PACKED : ICE);
		}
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
