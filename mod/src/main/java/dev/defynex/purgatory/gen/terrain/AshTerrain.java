package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.Blocks2;
import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.util.math.Direction;

/**
 * V. The Ash: grey dunes forever, smooth as snow. Statues of the people from earlier drafts stand half sunk in it,
 * faces left blank. Broken colonnades poke out of the dunes. Exit: a lone door in a ruined gate, standing on its own.
 */
public final class AshTerrain implements Terrain {
	private static final BlockState ASH = Blocks.LIGHT_GRAY_CONCRETE_POWDER.getDefaultState(), TUFF = Blocks.TUFF.getDefaultState(),
			BEDROCK = Blocks.BEDROCK.getDefaultState(), STONE = Blocks.STONE.getDefaultState(),
			STATUE = Blocks.CALCITE.getDefaultState(), BRICK = Blocks.TUFF_BRICKS.getDefaultState(),
			P_TUFF = Blocks.POLISHED_TUFF.getDefaultState(), C_TUFF = Blocks.CHISELED_TUFF_BRICKS.getDefaultState(),
			GRAVEL = Blocks.GRAVEL.getDefaultState();

	/** The dune surface, in blocks, with a fraction (the fraction becomes ash layers). */
	public static double height(long seed, double x, double z) {
		double d = Noise.ridge2(seed + 5, x + Noise.fbm2(seed + 6, x, z, 90, 2) * 60, z, 70, 3);
		return 64 + d * 16 + Noise.fbm2(seed + 7, x, z, 200, 2) * 10;
	}

	/** The top full block of the dune here (what you stand on is a layer above it). */
	public static int ground(long seed, int x, int z) { return (int) Math.floor(height(seed, x + 0.5, z + 0.5)); }

	private static BlockState layer(int n) { return Blocks2.ASH_LAYER.getDefaultState().with(Blocks2.AshLayerBlock.LAYERS, n); }

	@Override public int top(long seed, int x, int z) { return ground(seed, x, z) + 6; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		double h = height(seed, x + 0.5, z + 0.5);
		int g = (int) Math.floor(h);
		c.set(0, BEDROCK);
		c.fill(1, g - 7, STONE);
		c.fill(g - 6, g - 3, TUFF);
		double pt = Noise.fbm2(seed + 18, x, z, 11, 2);
		c.fill(g - 2, g, pt > 0.74 ? GRAVEL : pt < 0.2 ? Blocks.GRAY_CONCRETE_POWDER.getDefaultState() : ASH);
		if (pt > 0.82) c.set(g, Blocks.TUFF.getDefaultState()); // rock showing through
		int frac = (int) Math.round((h - g) * 8);
		if (frac > 0) c.set(g + 1, frac >= 8 ? ASH : layer(frac));

		double[] e = Exits.near(seed, x, z);
		if (e != null && Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]) < 7) { gate(c, seed, x, z, e); return; }
		if (Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 4) return;
		int cx = Math.floorDiv(x, 37), cz = Math.floorDiv(z, 37);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) statue(c, seed, x, z, cx + ax, cz + az);
		colonnade(c, seed, x, z);
	}

	@Override
	public double[] showcase(long seed) {
		for (int cx = 5; cx < 12; cx++) for (int cz = 5; cz < 12; cz++) {
			if (Noise.hash(seed + 9, cx, cz) >= 0.5 || Noise.hash(seed + 14, cx, cz) < 0.2) continue;
			int sx = cx * 37 + 7 + (int) (Noise.hash(seed + 10, cx, cz) * 23), sz = cz * 37 + 7 + (int) (Noise.hash(seed + 11, cx, cz) * 23);
			Direction face = Direction.fromHorizontalQuarterTurns((int) (Noise.hash(seed + 12, cx, cz) * 4));
			double camX = sx + 0.5 + face.getOffsetX() * 13, camZ = sz + 0.5 + face.getOffsetZ() * 13;
			return new double[]{camX, ground(seed, sx, sz) + 9, camZ, face.getOpposite().getPositiveHorizontalDegrees(), 5};
		}
		return null;
	}

	// ------------------------------------------------------------------ statues

	private static BlockState stair(Direction facing, boolean top) {
		return Blocks.TUFF_BRICK_STAIRS.getDefaultState().with(StairsBlock.FACING, facing).with(StairsBlock.HALF, top ? BlockHalf.TOP : BlockHalf.BOTTOM);
	}

	private static boolean ell(int u, int v, double w, double d) { return (u / w) * (u / w) + (v / d) * (v / d) <= 1.0; }

	/**
	 * The statue's shape: a robed, hooded figure about 16 high. u runs across the shoulders, v toward the face,
	 * y up from the feet. 0 = nothing, 1 = stone, 2 = the face, 3 = a slab.
	 */
	static int figure(int u, int v, int y, boolean prayer, boolean noHead, boolean noArm) {
		int au = Math.abs(u);
		if (y <= 1 && ell(u, v, 2.9, 2.0)) return 1;                      // the hem, spread on the plinth
		if (y >= 2 && y <= 4 && ell(u, v, 2.4, 1.6)) return 1;
		if (y >= 5 && y <= 7 && ell(u, v, 2.05, 1.3)) return 1;           // the waist
		if (y >= 8 && y <= 9 && ell(u, v, 2.3, 1.3)) return 1;            // the chest
		if (y == 10 && au <= 2 && Math.abs(v) <= 1) return 1;
		boolean arm = !(noArm && u == 3) && !(noArm && u == 2 && prayer);
		if (y == 10 && au == 3 && v == 0 && arm) return 1;                 // shoulders
		if (!prayer && au == 3 && v == 0 && y >= 5 && y <= 9 && arm) return 1; // arms hanging
		if (prayer && v == 2 && au <= 1 && y >= 6 && y <= 8) return 1;    // hands folded in front
		if (prayer && au == 2 && v == 1 && y >= 7 && y <= 9 && arm) return 1;
		if (noHead) return y == 11 && au <= 1 && Math.abs(v) <= 1 ? 3 : 0;
		if (y == 11 && au <= 1 && Math.abs(v) <= 1) return 1;              // the hood's collar
		if (y >= 12 && y <= 14) {
			if (u == 0 && v == 1 && y == 13) return 2;                    // the face, deep in the hood
			if (au <= 1 && v >= -1 && v <= 0) return 1;
			if (au == 2 && v >= -1 && v <= 1) return 1;                   // hood sides
			if (au <= 1 && v == -2) return 1;                             // hood back
			if (u == 0 && v == 1 && y == 12) return 1;                    // chin
			if (y == 14 && au == 1 && v == 1) return 1;                   // the brim
		}
		if (y == 15 && au <= 1 && Math.abs(v) <= 1) return 1;
		if (y == 15 && ((au == 2 && v == 0) || (u == 0 && v == 2))) return 3;
		return 0;
	}

	/**
	 * A statue of one of the people from earlier drafts: a hooded figure on a stepped plinth, sunk a little.
	 * Some have their hands folded; some have lost an arm or their head, which lies in the ash at their feet.
	 */
	private static void statue(Col c, long seed, int x, int z, int cx, int cz) {
		if (Noise.hash(seed + 9, cx, cz) >= 0.5) return;
		int sx = cx * 37 + 7 + (int) (Noise.hash(seed + 10, cx, cz) * 23), sz = cz * 37 + 7 + (int) (Noise.hash(seed + 11, cx, cz) * 23);
		if (Terrain.dist(sx, sz, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 8) return;
		int ox = x - sx, oz = z - sz;
		if (Math.abs(ox) > 4 || Math.abs(oz) > 4) return;
		Direction face = Direction.fromHorizontalQuarterTurns((int) (Noise.hash(seed + 12, cx, cz) * 4));
		int u = face.getAxis() == Direction.Axis.Z ? ox * -face.getOffsetZ() : oz * face.getOffsetX();
		int v = ox * face.getOffsetX() + oz * face.getOffsetZ();
		int sink = (int) (Noise.hash(seed + 13, cx, cz) * 5);
		int b = ground(seed, sx, sz) - sink;
		boolean noHead = Noise.hash(seed + 14, cx, cz) < 0.2, noArm = Noise.hash(seed + 15, cx, cz) < 0.3, prayer = Noise.hash(seed + 16, cx, cz) < 0.45;
		int au = Math.abs(u), av = Math.abs(v);
		// the plinth: a broad step, then a narrower one
		if (au <= 4 && av <= 4) {
			c.fill(b - 5, b, (au == 4 || av == 4) ? BRICK : P_TUFF);
			if ((au == 4 || av == 4) && Noise.hash(seed + 17, x, z) < 0.25) c.set(b, C_TUFF);
		}
		if (au <= 3 && av <= 3) c.set(b + 1, (au == 3 || av == 3) ? Blocks.TUFF_BRICK_SLAB.getDefaultState() : BRICK);
		int f = b + 2;
		for (int y = 0; y <= 15; y++) {
			int m = figure(u, v, y, prayer, noHead, noArm);
			if (m == 1) c.set(f + y, STATUE);
			else if (m == 2) c.set(f + y, Blocks.POLISHED_DIORITE.getDefaultState()); // the face: smooth, unfinished
			else if (m == 3) c.set(f + y, Blocks.TUFF_BRICK_SLAB.getDefaultState());
		}
		// the head that fell, lying in the ash in front
		if (noHead && u == 2 && v == 4) {
			int g = ground(seed, x, z);
			c.set(g + 1, Blocks.CALCITE.getDefaultState());
		}
	}

	// ------------------------------------------------------------------ ruins

	/** Rows of broken columns, mostly buried. */
	private static void colonnade(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 71), gz = Math.floorDiv(z, 71);
		if (Noise.hash(seed + 50, gx, gz) > 0.4) return;
		boolean alongX = Noise.hash(seed + 51, gx, gz) < 0.5;
		int ox = gx * 71 + 15 + (int) (Noise.hash(seed + 52, gx, gz) * 25), oz = gz * 71 + 15 + (int) (Noise.hash(seed + 53, gx, gz) * 25);
		int u = alongX ? x - ox : z - oz, v = alongX ? z - oz : x - ox;
		if (u < 0 || u > 24 || (v != 0 && v != 6)) return;
		if (u % 4 != 0) {
			// a fallen drum lying between the columns
			if (u % 4 == 2 && Noise.hash(seed + 54, x, z) < 0.3) c.set(ground(seed, x, z) + 1, Blocks.TUFF_BRICK_WALL.getDefaultState());
			return;
		}
		int g = ground(seed, x, z);
		int h = 2 + (int) (Noise.hash(seed + 55, x, z) * 8);
		c.fill(g - 2, g + h, Noise.hash(seed + 56, x, z) < 0.5 ? P_TUFF : BRICK);
		if (h >= 8) c.set(g + h + 1, C_TUFF);                  // the odd one still has its capital
		else c.set(g + h + 1, Blocks.TUFF_BRICK_SLAB.getDefaultState());
	}

	/**
	 * The exit: a lone gate standing in the ash. Two thick piers, a stepped lintel, rubble around it,
	 * and a dark door in the middle that doesn't open onto anything you can see.
	 */
	private void gate(Col c, long seed, int x, int z, double[] e) {
		int ex = (int) Math.floor(e[0]), ez = (int) Math.floor(e[1]);
		int g = ground(seed, ex, ez);
		int u = x - ex, v = z - ez;
		int au = Math.abs(u), av = Math.abs(v);
		double d = Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		// a paved threshold, half buried
		if (d < 4.5 && Noise.hash(seed + 60, x, z) < 0.7) { c.set(g, Noise.hash(seed + 61, x, z) < 0.3 ? C_TUFF : P_TUFF); c.set(g + 1, AIR); }
		if (av == 0) {
			if (au == 0) {
				c.set(g + 1, Blocks.DARK_OAK_DOOR.getDefaultState().with(DoorBlock.FACING, Direction.SOUTH).with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
				c.set(g + 2, Blocks.DARK_OAK_DOOR.getDefaultState().with(DoorBlock.FACING, Direction.SOUTH).with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
				c.set(g + 3, C_TUFF);
				c.set(g + 4, BRICK);
				c.set(g + 5, Blocks.TUFF_BRICK_SLAB.getDefaultState());
			} else if (au <= 2) {
				c.fill(g - 1, g + 4, au == 1 ? STATUE : BRICK);       // piers
				if (au == 2) c.set(g + 5, stair(u > 0 ? Direction.WEST : Direction.EAST, false));
				else c.set(g + 5, BRICK);
			} else if (au == 3) {
				c.fill(g - 1, g + 1 + (int) (Noise.hash(seed + 62, x, z) * 2), BRICK); // a broken wing wall
			}
		} else if (av == 1 && au == 2) {
			c.set(g + 1, stair(v > 0 ? Direction.NORTH : Direction.SOUTH, false)); // buttresses
		} else if (d < 6.5 && Noise.hash(seed + 63, x, z) < 0.1) {
			c.set(ground(seed, x, z) + 1, Noise.hash(seed + 64, x, z) < 0.5 ? Blocks.TUFF_BRICK_SLAB.getDefaultState() : Blocks.TUFF_BRICK_WALL.getDefaultState());
		}
	}
}
