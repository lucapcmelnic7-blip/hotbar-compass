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
		// statues of the ones from earlier drafts, half sunk in the ash. One chance per 37x37 cell; they lean on each other in places.
		int cx = Math.floorDiv(x, 37), cz = Math.floorDiv(z, 37);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) statue(c, seed, x, z, cx + ax, cz + az);
	}

	private static final BlockState BRICK = Blocks.TUFF_BRICKS.getDefaultState(), CRACK = Blocks.CRACKED_STONE_BRICKS.getDefaultState(),
			HEAD = Blocks.CHISELED_TUFF.getDefaultState(), ROBE = Blocks.POLISHED_TUFF.getDefaultState();

	/** The statue: a robed figure 9 high on a plinth, facing one of four ways; some lost their heads or arms. */
	private static void statue(Col c, long seed, int x, int z, int cx, int cz) {
		if (Noise.hash(seed + 9, cx, cz) >= 0.45) return;
		int sx = cx * 37 + 6 + (int) (Noise.hash(seed + 10, cx, cz) * 25), sz = cz * 37 + 6 + (int) (Noise.hash(seed + 11, cx, cz) * 25);
		if (Terrain.dist(sx, sz, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 6) return;
		int ox = x - sx, oz = z - sz;
		if (Math.abs(ox) > 2 || Math.abs(oz) > 2) return;
		boolean alongX = Noise.hash(seed + 12, cx, cz) < 0.5;
		int u = alongX ? ox : oz, v = alongX ? oz : ox; // u: across the shoulders, v: front-back
		int sink = (int) (Noise.hash(seed + 13, cx, cz) * 4);
		int b = ground(seed, sx, sz) - sink;
		boolean noHead = Noise.hash(seed + 14, cx, cz) < 0.25, noArm = Noise.hash(seed + 15, cx, cz) < 0.3;
		int au = Math.abs(u), av = Math.abs(v);
		// plinth
		if (au <= 1 && av <= 1) c.fill(b - 3, b + 1, BRICK);
		if (av != 0) return;
		if (u == -1 || u == 1) c.fill(b + 2, b + 4, ROBE);   // legs under the robe
		if (u == 0) c.fill(b + 2, b + 4, ROBE);
		if (au <= 1) c.fill(b + 5, b + 7, ROBE);              // body
		if (au == 2 && !(noArm && u == 2)) c.fill(b + 5, b + 7, (u == 2) ? CRACK : ROBE); // arms hanging
		if (u == 0 && !noHead) { c.set(b + 8, STATUE); c.set(b + 9, HEAD); }
	}
}
