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
			c.set(y, band > 0.78 ? SMOOTH : band < 0.18 ? TUFF : band > 0.7 ? COBBLED : STONE);
		}
		boolean keep = Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 16 || de < 16;
		if (!keep) {
			int floor = floor(c);
			if (!chasm(c, seed, x, z, floor)) {
				sculk(c, seed, x, z, floor);
				ribcage(c, seed, x, z);
			}
		}
		if (de < 2.2) {
			for (int y = 2; y <= FLOOR + 1; y++) c.set(y, AIR);
			c.set(1, MAGMA);
		} else if (de < 3.2) {
			for (int y = 2; y <= FLOOR; y += 3) c.set(y, MAGMA);
		}
	}

	private static double smooth(double a, double b, double v) { double t = Math.max(0, Math.min(1, (v - a) / (b - a))); return t * t * (3 - 2 * t); }

	/** The lowest floor in this column: the first solid block with open cave above it. */
	private static int floor(Col c) {
		for (int y = FLOOR; y < CEIL; y++) if (!c.get(y).isAir() && c.get(y + 1).isAir()) return y;
		return -1;
	}

	/**
	 * Chasms: long cracks that drop away to fire far below. Bridges of old planks cross them every so often.
	 * Returns true if this column is part of one.
	 */
	private static boolean chasm(Col c, long seed, int x, int z, int floor) {
		double wx = x + (Noise.fbm2(seed + 201, x, z, 80, 2) - 0.5) * 50;
		double r = Noise.ridge2(seed + 200, wx, z, 260, 2);
		double mask = smooth(0.45, 0.55, Noise.fbm2(seed + 202, x, z, 500, 2));
		double w = (r - 0.93) / 0.07 * mask;
		if (w <= 0 || floor < 0) return false;
		// the walls drop sheer; the bottom glows
		for (int y = 3; y <= floor; y++) c.set(y, AIR);
		c.fill(1, 2, Blocks.LAVA.getDefaultState());
		// a bridge where the crack crosses one of the old paths (every 40 blocks, either way)
		int bx = Math.floorMod(x, 40), bz = Math.floorMod(z, 40);
		boolean onX = bz <= 2, onZ = bx <= 2;
		if (onX || onZ) {
			int deck = FLOOR + 6 + (int) (Noise.fbm2(seed + 203, (x / 40) * 40, (z / 40) * 40, 30, 1) * 0) ;
			deck = Math.max(deck, floor);
			boolean edge = onX ? (bz == 0 || bz == 2) : (bx == 0 || bx == 2);
			boolean broken = Noise.hash(seed + 204, x, z) < 0.07;
			if (!broken) c.set(deck, Noise.hash(seed + 205, x, z) < 0.5 ? Blocks.DARK_OAK_PLANKS.getDefaultState() : Blocks.SPRUCE_PLANKS.getDefaultState());
			if (edge) {
				c.set(deck + 1, Blocks.DARK_OAK_FENCE.getDefaultState());
				if (Math.floorMod(onX ? x : z, 5) == 0) { c.set(deck + 2, Blocks.DARK_OAK_FENCE.getDefaultState()); c.fill(deck - 6, deck - 1, Blocks.IRON_CHAIN.getDefaultState()); }
			}
		}
		return true;
	}

	/** Sculk woods: the floor goes to sculk, and stalks of it rise with dark crowns, sensors listening among them. */
	private static void sculk(Col c, long seed, int x, int z, int floor) {
		double m = smooth(0.58, 0.68, Noise.fbm2(seed + 210, x, z, 160, 2));
		if (m <= 0 || floor < 0) return;
		if (Noise.hash(seed + 211, x, z) < m) c.set(floor, SCULK);
		double h = Noise.hash(seed + 212, x, z);
		if (h < 0.015 * m) c.set(floor + 1, Blocks.SCULK_SENSOR.getDefaultState());
		else if (h < 0.02 * m) c.set(floor + 1, Blocks.SCULK_SHRIEKER.getDefaultState());
		int gx = Math.floorDiv(x, 9), gz = Math.floorDiv(z, 9);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) {
			int hx = gx + ax, hz = gz + az;
			if (Noise.hash(seed + 213, hx, hz) > 0.55 * m) continue;
			double px = hx * 9 + 2 + Noise.hash(seed + 214, hx, hz) * 5, pz = hz * 9 + 2 + Noise.hash(seed + 215, hx, hz) * 5;
			double d = Terrain.dist(x + 0.5, z + 0.5, px, pz);
			int stalk = 7 + (int) (Noise.hash(seed + 216, hx, hz) * 12);
			if (d < 0.75) {
				for (int y = floor + 1; y <= floor + stalk && c.get(y).isAir(); y++) c.set(y, y > floor + stalk - 2 ? Blocks.SCULK_CATALYST.getDefaultState() : SCULK);
			} else if (d < 3.6) {
				// the crown: a flat, ragged cap
				int cy = floor + stalk - (int) (d * 0.6);
				if (Noise.hash3(seed + 217, x, cy, z) < 0.85 - d * 0.12 && c.get(cy).isAir()) {
					c.set(cy, SCULK);
					if (Noise.hash(seed + 218, x, z) < 0.25 && c.get(cy - 1).isAir()) c.set(cy - 1, Blocks.SCULK_VEIN.getDefaultState()
							.with(net.minecraft.block.MultifaceBlock.getProperty(Direction.UP), true));
				}
			}
		}
	}

	/** The ribcages of something enormous, lying on the cave floor: a spine and arched ribs of bone. */
	private static void ribcage(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 110), gz = Math.floorDiv(z, 110);
		if (Noise.hash(seed + 220, gx, gz) > 0.45) return;
		boolean alongX = Noise.hash(seed + 221, gx, gz) < 0.5;
		int len = 30 + (int) (Noise.hash(seed + 222, gx, gz) * 24);
		int ox = gx * 110 + 20 + (int) (Noise.hash(seed + 223, gx, gz) * 40), oz = gz * 110 + 20 + (int) (Noise.hash(seed + 224, gx, gz) * 40);
		int u = alongX ? x - ox : z - oz, v = alongX ? z - oz : x - ox;
		if (u < -2 || u > len + 2) return;
		double t = Math.max(0, Math.min(1, u / (double) len));
		double R = 6 + Math.sin(t * Math.PI) * 6; // widest in the middle
		if (Math.abs(v) > R + 1.5) return;
		// the cage sits on the floor under its middle
		int base = FLOOR + 1;
		int cxp = alongX ? ox + len / 2 : ox, czp = alongX ? oz : oz + len / 2;
		for (int y = FLOOR + 1; y < CEIL; y++) if (open(seed, cxp, y, czp)) { base = y; break; }
		BlockState bone = BONE;
		// the spine along the top, and vertebrae along the ground
		if (Math.abs(v) <= 1 && u >= 0 && u <= len) {
			int top = base + (int) Math.round(R * 1.05);
			c.set(top, bone);
			if (v == 0) { c.set(top + 1, bone); if (u % 3 == 0) c.set(top + 2, bone); }
		}
		// ribs every four blocks, arching from one side over to the other
		if (u >= 1 && u <= len - 1 && Math.floorMod(u, 4) <= (R > 9 ? 1 : 0)) {
			for (int y = base - 2; y <= base + (int) (R * 1.05) + 1; y++) {
				double dy = (y - base) / 1.05;
				double rr = Math.sqrt(v * v + dy * dy);
				if (Math.abs(rr - R) < 0.85 && dy > -1.5) {
					// a few ribs are broken off
					if (Noise.hash(seed + 225 + u, gx, gz) < 0.18 && dy > R * 0.5) continue;
					c.set(y, bone);
				}
			}
		}
	}
}
