package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.util.math.Direction;

/** V. The Ash (first pass): grey dunes forever, half-buried statues. Exit: a lone standing door. */
public final class AshTerrain implements Terrain {
	private static final BlockState ASH = Blocks.LIGHT_GRAY_CONCRETE_POWDER.getDefaultState(), GRAVEL = Blocks.GRAVEL.getDefaultState(),
			TUFF = Blocks.TUFF.getDefaultState(), BEDROCK = Blocks.BEDROCK.getDefaultState(), STONE = Blocks.STONE.getDefaultState(),
			STATUE = Blocks.POLISHED_ANDESITE.getDefaultState(), FRAME = Blocks.DEEPSLATE_BRICKS.getDefaultState();

	public static int ground(long seed, int x, int z) {
		double d = Noise.ridge2(seed + 5, x + Noise.fbm2(seed + 6, x, z, 90, 2) * 60, z, 70, 3);
		return 64 + (int) (d * 16 + Noise.fbm2(seed + 7, x, z, 200, 2) * 10);
	}

	@Override public int top(long seed, int x, int z) { return ground(seed, x, z) + 6; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		int g = ground(seed, x, z);
		c.set(0, BEDROCK);
		c.fill(1, g - 6, STONE);
		c.fill(g - 5, g - 1, TUFF);
		c.fill(g - 1, g, Noise.hash(seed + 8, x, z) < 0.1 ? GRAVEL : ASH);
		double[] e = Exits.near(seed, x, z);
		if (e != null) {
			int ex = (int) Math.floor(e[0]), ez = (int) Math.floor(e[1]);
			int eg = ground(seed, ex, ez);
			if (z == ez && Math.abs(x - ex) <= 1) {
				c.fill(eg - 2, eg, FRAME);
				if (x == ex) {
					c.set(eg + 1, Blocks.DARK_OAK_DOOR.getDefaultState().with(DoorBlock.FACING, Direction.SOUTH).with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
					c.set(eg + 2, Blocks.DARK_OAK_DOOR.getDefaultState().with(DoorBlock.FACING, Direction.SOUTH).with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
					c.set(eg + 3, FRAME);
				} else c.fill(eg + 1, eg + 3, FRAME);
				return;
			}
		}
		// statues: a stone figure half sunk in the ash, one chance per 37x37 cell
		int cx = Math.floorDiv(x, 37), cz = Math.floorDiv(z, 37);
		if (Noise.hash(seed + 9, cx, cz) < 0.4) {
			int sx = cx * 37 + 5 + (int) (Noise.hash(seed + 10, cx, cz) * 27), sz = cz * 37 + 5 + (int) (Noise.hash(seed + 11, cx, cz) * 27);
			int sg = ground(seed, sx, sz);
			int ox = x - sx, oz = z - sz;
			if (ox == 0 && oz == 0) c.fill(sg - 1, sg + 3, STATUE);
			else if (Math.abs(ox) == 1 && oz == 0) c.set(sg + 2, STATUE);
		}
	}
}
