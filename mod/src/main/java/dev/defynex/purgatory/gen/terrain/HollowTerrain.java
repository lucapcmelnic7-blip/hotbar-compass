package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.enums.Thickness;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

/**
 * IV. The Hollow: one endless cave between a floor and a ceiling of stone, pitch black. Vanilla dripstone and deep-dark
 * sculk grow in it. You only see any of it in the light of your own echoes. Exit: a glowing crack in the floor you drop through.
 */
public final class HollowTerrain implements Terrain {
	public static final int FLOOR = 40, CEIL = 110;
	private static final BlockState STONE = Blocks.DEEPSLATE.getDefaultState(), TUFF = Blocks.TUFF.getDefaultState(),
			BEDROCK = Blocks.BEDROCK.getDefaultState(), DRIP = Blocks.DRIPSTONE_BLOCK.getDefaultState(),
			MAGMA = Blocks.MAGMA_BLOCK.getDefaultState(), SCULK = Blocks.SCULK.getDefaultState(),
			BONE = Blocks.BONE_BLOCK.getDefaultState(), COBBLED = Blocks.COBBLED_DEEPSLATE.getDefaultState(),
			SMOOTH = Blocks.SMOOTH_BASALT.getDefaultState();

	/** Is this spot open cave? */
	public static boolean open(long seed, int x, int y, int z) {
		if (y <= FLOOR || y >= CEIL) return false;
		double big = Noise.value3(seed + 1, x / 34.0, y / 18.0, z / 34.0);
		double small = Noise.value3(seed + 2, x / 11.0, y / 9.0, z / 11.0);
		double v = big * 0.75 + small * 0.25;
		double mid = 1 - Math.abs((y - 70) / 32.0);
		return v + mid * 0.18 > 0.62;
	}

	@Override
	public int top(long seed, int x, int z) { return CEIL + 10; }

	private static BlockState drip(Direction dir, Thickness t) {
		return Blocks.POINTED_DRIPSTONE.getDefaultState().with(Properties.VERTICAL_DIRECTION, dir).with(Properties.THICKNESS, t);
	}

	/** Stacks a proper dripstone spike of length n from y, growing in dir (base, middle..., frustum, tip). */
	private static void spike(Col c, int y, int n, Direction dir) {
		int step = dir == Direction.UP ? 1 : -1;
		for (int i = 0; i < n; i++) {
			Thickness t = i == n - 1 ? Thickness.TIP : i == n - 2 ? Thickness.FRUSTUM : i == 0 && n > 3 ? Thickness.BASE : Thickness.MIDDLE;
			c.set(y + i * step, drip(dir, t));
		}
	}

	@Override
	public void column(Col c, long seed, int x, int z) {
		c.set(0, BEDROCK);
		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		boolean chamber = Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 7 || de < 9;
		for (int y = 1; y <= CEIL + 10; y++) {
			boolean air = open(seed, x, y, z);
			if (y > FLOOR + 1 && y < FLOOR + 14 && chamber) air = true;
			if (y == FLOOR + 1 && chamber) { c.set(y, de < 3.8 ? MAGMA : STONE); continue; }
			if (air) continue;
			// deepslate with seams of tuff, cobbled deepslate and dripstone rock (vanilla dripstone grows from it)
			double band = Noise.value3(seed + 3, x / 9.0, y / 5.0, z / 9.0);
			c.set(y, band > 0.78 ? DRIP : band < 0.18 ? TUFF : band > 0.7 ? COBBLED : STONE);
		}
		if (de < 2.2) {
			for (int y = 2; y <= FLOOR + 1; y++) c.set(y, AIR);
			c.set(1, MAGMA);
		} else if (de < 3.2) {
			for (int y = 2; y <= FLOOR; y += 3) c.set(y, MAGMA);
		}
	}
}
