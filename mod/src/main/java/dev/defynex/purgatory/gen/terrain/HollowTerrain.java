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
 * IV. The Hollow: one endless cave between a floor and a ceiling of stone, pitch black. Stalactites and stalagmites,
 * sculk spreading over the floor where the Listener has been, old bones in the rock. You only see any of it in the
 * light of your own echoes. Exit: a glowing crack in the floor you drop through.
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
		double sculkPatch = Noise.fbm2(seed + 4, x, z, 14, 2);
		boolean prevOpen = false;
		int lastFloor = -1;
		for (int y = 1; y <= CEIL + 10; y++) {
			boolean air = open(seed, x, y, z);
			if (y > FLOOR + 1 && y < FLOOR + 14 && chamber) air = true;
			if (y == FLOOR + 1 && chamber) {
				c.set(y, de < 3.8 ? MAGMA : STONE);
				prevOpen = false;
				continue;
			}
			if (air) {
				if (!prevOpen) lastFloor = y - 1;
				prevOpen = true;
				continue;
			}
			// solid: a ceiling if the block below was open
			double n = Noise.hash3(seed + 3, x, y, z);
			BlockState b = n < 0.1 ? TUFF : n < 0.14 ? DRIP : n < 0.17 ? COBBLED : n < 0.185 ? SMOOTH : STONE;
			// old bones set in the rock, here and there
			if (Noise.value3(seed + 9, x / 4.0, y / 4.0, z / 4.0) > 0.93) b = BONE.with(PillarBlock.AXIS, Noise.hash3(seed + 10, x, y, z) < 0.5 ? Direction.Axis.X : Direction.Axis.Z);
			c.set(y, b);
			if (prevOpen && y > FLOOR + 3 && !chamber) {
				double h = Noise.hash(seed + 5, x * 31 + y, z);
				if (h < 0.09) spike(c, y - 1, 1 + (int) (Noise.hash(seed + 6, x, z + y) * 5), Direction.DOWN);
			}
			prevOpen = false;
		}
		// floor details: stalagmites, sculk where something has been listening
		if (lastFloor > FLOOR - 1 && !chamber) {
			double h = Noise.hash(seed + 7, x, z);
			if (sculkPatch > 0.66) {
				c.set(lastFloor, SCULK);
				if (h < 0.08) c.set(lastFloor + 1, Blocks.SCULK_VEIN.getDefaultState().with(Properties.DOWN, true));
			} else if (h < 0.05) {
				spike(c, lastFloor + 1, 1 + (int) (Noise.hash(seed + 8, x, z) * 4), Direction.UP);
			}
		}
		// the crack: a slot through the floor, glowing all the way down
		if (de < 2.2) {
			for (int y = 2; y <= FLOOR + 1; y++) c.set(y, AIR);
			c.set(1, MAGMA);
		} else if (de < 3.2) {
			for (int y = 2; y <= FLOOR; y += 3) c.set(y, MAGMA);
		}
	}
}
