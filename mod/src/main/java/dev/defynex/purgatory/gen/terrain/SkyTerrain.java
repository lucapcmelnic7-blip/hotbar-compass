package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.Blocks2;
import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.StairsBlock;
import net.minecraft.util.math.Direction;

/**
 * VI. The Inverted Sky: you walk on a floor of cloud with the world hanging upside down above you:
 * grass facing down, trees growing down toward you. The clouds only hold you while you keep moving.
 * Exit: a round gap in the clouds; drop into it and you fall up.
 */
public final class SkyTerrain implements Terrain {
	public static final int CLOUD = 100, LAND = 168;
	private static final BlockState STONE = Blocks.STONE.getDefaultState(), DIRT = Blocks.DIRT.getDefaultState(),
			GRASS = Blocks.GRASS_BLOCK.getDefaultState(), LOG = Blocks.OAK_LOG.getDefaultState(),
			LEAVES = Blocks.OAK_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT, true),
			ANDESITE = Blocks.ANDESITE.getDefaultState();

	private static final BlockState C = Blocks2.CLOUD.getDefaultState(), SHADE = Blocks2.CLOUD_SHADE.getDefaultState(),
			SNOWB = Blocks.SNOW_BLOCK.getDefaultState(), CALC = Blocks.CALCITE.getDefaultState(), QUARTZ = Blocks.SMOOTH_QUARTZ.getDefaultState(),
			CHQ = Blocks.CHISELED_QUARTZ_BLOCK.getDefaultState();

	private static double smooth(double a, double b, double v) { double t = Math.max(0, Math.min(1, (v - a) / (b - a))); return t * t * (3 - 2 * t); }

	/** How far an upside-down mountain hangs down here (0 on the plains overhead). */
	public static int spike(long seed, int x, int z) {
		double r = smooth(0.6, 0.72, Noise.fbm2(seed + 50, x, z, 260, 2));
		if (r <= 0) return 0;
		double k = Noise.ridge2(seed + 51, x, z, 75, 3);
		return (int) (Math.pow(k, 2.3) * 58 * r);
	}

	/** Holes in the land overhead, where you look up past it into empty sky. */
	public static boolean hole(long seed, int x, int z) {
		double r = smooth(0.33, 0.25, Noise.fbm2(seed + 52, x, z, 260, 2));
		return r > 0 && Noise.fbm2(seed + 60, x, z, 46, 2) > 0.74 - r * 0.08;
	}

	/** The underside of the land overhead (the grass you look up at); far up where there is a hole. */
	public static int under(long seed, int x, int z) {
		return LAND - (int) (Noise.fbm2(seed + 5, x, z, 40, 2) * 10) - spike(seed, x, z);
	}

	/** Cloud thickness here: 0 = a hole. */
	public static int cloud(long seed, int x, int z) {
		double[] e = Exits.near(seed, x, z);
		double de = e == null ? 1e9 : Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]);
		if (de < 4.5) return 0;
		boolean safe = Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 12 || de < 8;
		double puff = Noise.fbm2(seed + 1, x, z, 26, 3);
		// whole regions where the cloud is broken up into islands, others where it is one thick field
		double broken = Noise.fbm2(seed + 7, x, z, 180, 2);
		double cut = 0.33 + Math.max(0, broken - 0.5) * 0.35;
		if (puff < cut && !safe) return 0;
		return 2 + (int) (Math.max(0, puff - cut) * 12);
	}

	@Override public int top(long seed, int x, int z) { return CLOUD + 3; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		double da = Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X + 0.5, Exits.ARRIVE_Z + 0.5);
		int t = cloud(seed, x, z);
		tower(c, seed, x, z);
		puffs(c, seed, x, z);
		if (da < 6.5) {
			// where you arrive: a round floor of white stone that never gives way, with candles round its rim
			c.fill(CLOUD - 4, CLOUD - 1, C);
			int ring = (int) da;
			c.set(CLOUD, ring == 0 ? CHQ : ring % 2 == 0 ? QUARTZ : CALC);
			if (da > 5.6 && Noise.hash(seed + 90, x, z) < 0.35)
				c.set(CLOUD + 1, Blocks.WHITE_CANDLE.getDefaultState().with(net.minecraft.block.CandleBlock.CANDLES, 1 + (int) (Noise.hash(seed + 91, x, z) * 3))
						.with(net.minecraft.block.CandleBlock.LIT, true));
		} else if (t > 0) {
			// a fluffy cloud: soft hills on top that thin out toward the edges, a billowing grey underside
			double edge = Math.min(1, (t - 1) / 4.0) * Math.min(1, Math.max(0, (da - 7) / 18.0)); // flat round the arrival
			// heaped like cumulus: small billows on bigger mounds, the tops bright, the sides and underside in shade
			double hill = (Noise.fbm2(seed + 3, x, z, 9, 2) * 3.0 + Noise.fbm2(seed + 8, x, z, 26, 2) * 5.5 - 4.2) * edge;
			int top = CLOUD + Math.max(0, (int) Math.round(hill));
			int bottom = CLOUD - t - (int) Math.round(Noise.fbm2(seed + 9, x, z, 7, 2) * 3 * edge);
			for (int y = bottom; y <= top; y++) c.set(y, y >= top - 1 ? C : SHADE);
		}
		land(c, seed, x, z);
	}

	/** The land above, upside down: plains of grass, mountains hanging down with snow on their tips, and holes. */
	private static void land(Col c, long seed, int x, int z) {
		if (hole(seed, x, z)) return;
		int sp = spike(seed, x, z);
		int hang = (int) (Noise.fbm2(seed + 2, x, z, 70, 3) * 26);
		double rough = Noise.fbm2(seed + 4, x, z, 12, 2);
		int under = under(seed, x, z);
		boolean cap = sp > 30, bare = sp > 16;
		c.set(under, cap ? SNOWB : bare ? (rough > 0.5 ? ANDESITE : STONE) : GRASS);
		if (cap) c.set(under + 1, SNOWB);
		c.fill(under + (cap ? 2 : 1), under + 3, bare ? STONE : DIRT);
		c.fill(under + 4, Math.min(250, under + 12 + hang + sp), rough > 0.65 ? ANDESITE : STONE);
		if (bare) return;
		double hh = Noise.hash(seed + 6, x, z);
		if (hh < 0.16) c.set(under - 1, Blocks.HANGING_ROOTS.getDefaultState());       // roots dangling from the grass overhead
		else if (hh > 0.996) c.set(under - 1, Blocks.SPORE_BLOSSOM.getDefaultState()); // and now and then a flower, shedding upward
		if (house(c, seed, x, z)) return;
		// trees growing down
		int cx = Math.floorDiv(x, 9), cz = Math.floorDiv(z, 9);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) tree(c, seed, x, z, cx + ax, cz + az);
	}

	/** Puffs of cloud drifting above the floor: some low enough to jump onto. */
	private static void puffs(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 44), gz = Math.floorDiv(z, 44);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) {
			int hx = gx + ax, hz = gz + az;
			if (Noise.hash(seed + 80, hx, hz) > 0.5) continue;
			double px = hx * 44 + 10 + Noise.hash(seed + 81, hx, hz) * 24, pz = hz * 44 + 10 + Noise.hash(seed + 82, hx, hz) * 24;
			if (Terrain.dist(px, pz, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 16) continue;
			double py = CLOUD + 6 + Noise.hash(seed + 83, hx, hz) * 22;
			double rx = 3 + Noise.hash(seed + 84, hx, hz) * 6, rz = rx * (0.7 + Noise.hash(seed + 85, hx, hz) * 0.6);
			double dx = (x + 0.5 - px) / rx, dz = (z + 0.5 - pz) / rz;
			double d = dx * dx + dz * dz;
			double lump = 0.75 + Noise.fbm2(seed + 86, x, z, 4, 2) * 0.5;
			if (d > lump) continue;
			double hgt = Math.sqrt(1 - d / lump) * (2 + rx * 0.45);
			int y0 = (int) Math.round(py - hgt * 0.45), y1 = (int) Math.round(py + hgt);
			for (int y = y0; y <= y1; y++) c.set(y, y >= y1 - 1 ? C : SHADE);
		}
	}

	@Override
	public double[] showcase(long seed) {
		for (int gx = 2; gx < 8; gx++) for (int gz = 2; gz < 8; gz++) {
			if (Noise.hash(seed + 40, gx, gz) > 0.4) continue;
			int ox = gx * 70 + 15 + (int) (Noise.hash(seed + 41, gx, gz) * 40), oz = gz * 70 + 15 + (int) (Noise.hash(seed + 42, gx, gz) * 40);
			int top = under(seed, ox + 3, oz + 2);
			return new double[]{ox + 3.5, top - 24, oz + 14, 180, -55};
		}
		return null;
	}

	/** Great heaps of cloud rising out of the floor: landmarks, and something to walk around. */
	private static void tower(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 30), gz = Math.floorDiv(z, 30);
		if (Noise.hash(seed + 30, gx, gz) > 0.4) return;
		double px = gx * 30 + 8 + Noise.hash(seed + 31, gx, gz) * 14, pz = gz * 30 + 8 + Noise.hash(seed + 32, gx, gz) * 14;
		if (Terrain.dist(px, pz, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 14) return;
		double[] e = Exits.near(seed, (int) px, (int) pz);
		if (e != null && Terrain.dist(px, pz, e[0], e[1]) < 16) return;
		double r = 3 + Noise.hash(seed + 33, gx, gz) * 4, d = Terrain.dist(x + 0.5, z + 0.5, px, pz);
		double lump = Noise.fbm2(seed + 34, x, z, 3, 2);
		double edge = r * (0.75 + lump * 0.5);
		if (d > edge) return;
		int h = (int) (Math.sqrt(1 - d / edge) * (4 + Noise.hash(seed + 35, gx, gz) * 9));
		c.fill(CLOUD - 3, CLOUD + h - 2, SHADE);
		c.fill(CLOUD + h - 1, CLOUD + h, C);
	}

	/**
	 * A cottage hanging upside down from the land: its floor stuck to the grass, its walls hanging, its roof pointing
	 * at the clouds, the chimney lower still. A window, a door that opens onto nothing.
	 */
	private static boolean house(Col c, long seed, int x, int z) {
		int gx = Math.floorDiv(x, 70), gz = Math.floorDiv(z, 70);
		if (Noise.hash(seed + 40, gx, gz) > 0.4) return false;
		int ox = gx * 70 + 15 + (int) (Noise.hash(seed + 41, gx, gz) * 40), oz = gz * 70 + 15 + (int) (Noise.hash(seed + 42, gx, gz) * 40);
		int u = x - ox, v = z - oz;
		if (u < -1 || u > 7 || v < -1 || v > 5) return false;
		int top = under(seed, ox + 3, oz + 2); // where it's stuck to the land
		int here = under(seed, x, z);
		if (here > top) c.fill(top, here - 1, DIRT); // fill the gap so it's attached
		c.set(top, Blocks.DIRT.getDefaultState());
		boolean wall = u == 0 || u == 6 || v == 0 || v == 4, inside = u >= 0 && u <= 6 && v >= 0 && v <= 4;
		boolean corner = (u == 0 || u == 6) && (v == 0 || v == 4);
		if (inside) {
			c.set(top - 1, Blocks.SPRUCE_PLANKS.getDefaultState());            // the floor (above your head)
			for (int y = top - 5; y <= top - 2; y++) {
				if (corner) c.set(y, Blocks.SPRUCE_LOG.getDefaultState());
				else if (wall) {
					boolean window = (y == top - 3 || y == top - 4) && ((v == 0 || v == 4) && (u == 2 || u == 4));
					boolean door = (u == 0) && v == 2 && (y == top - 2 || y == top - 3);
					c.set(y, window ? Blocks.GLASS.getDefaultState() : door ? AIR : y == top - 2 ? Blocks.STONE_BRICKS.getDefaultState() : Blocks.SPRUCE_PLANKS.getDefaultState());
				} else {
					if (y == top - 2 && u == 3 && v == 2) c.set(y, Blocks.LANTERN.getDefaultState()); // standing on the floor, upside down
					else if (y == top - 2 && u == 5 && v == 1) c.set(y, Blocks.CRAFTING_TABLE.getDefaultState());
					else if (y == top - 2 && u == 1 && v == 3) c.set(y, Blocks.BARREL.getDefaultState());
				}
			}
		}
		// the roof, upside down: layers narrowing toward a ridge that points at the clouds
		for (int k = 0; k <= 3; k++) {
			int lo = -1 + k, hi = 5 - k, y = top - 6 - k;
			if (u < -1 || u > 7 || v < lo || v > hi) continue;
			if (v == lo || v == hi) c.set(y, Blocks.SPRUCE_STAIRS.getDefaultState().with(StairsBlock.FACING, v == lo ? Direction.SOUTH : Direction.NORTH)
					.with(StairsBlock.HALF, net.minecraft.block.enums.BlockHalf.TOP));
			else c.set(y, Blocks.SPRUCE_PLANKS.getDefaultState());
		}
		if (u == 5 && v == 1) c.fill(top - 12, top - 6, Blocks.COBBLESTONE.getDefaultState()); // the chimney
		return true;
	}

	private static void tree(Col c, long seed, int x, int z, int cx, int cz) {
		if (Noise.hash(seed + 20, cx, cz) > 0.35) return;
		int tx = cx * 9 + 2 + (int) (Noise.hash(seed + 21, cx, cz) * 5), tz = cz * 9 + 2 + (int) (Noise.hash(seed + 22, cx, cz) * 5);
		int ox = x - tx, oz = z - tz;
		if (Math.abs(ox) > 2 || Math.abs(oz) > 2) return;
		int under = under(seed, tx, tz);
		// the woods change as you go: oak, birch, dark oak, now and then a grove of cherry
		double kind = Noise.fbm2(seed + 25, tx, tz, 150, 2);
		BlockState LOG, LEAVES;
		if (kind > 0.66) { LOG = Blocks.BIRCH_LOG.getDefaultState(); LEAVES = Blocks.BIRCH_LEAVES.getDefaultState(); }
		else if (kind < 0.3) { LOG = Blocks.DARK_OAK_LOG.getDefaultState(); LEAVES = Blocks.DARK_OAK_LEAVES.getDefaultState(); }
		else if (kind > 0.58 && kind < 0.62) { LOG = Blocks.CHERRY_LOG.getDefaultState(); LEAVES = Blocks.CHERRY_LEAVES.getDefaultState(); }
		else { LOG = SkyTerrain.LOG; LEAVES = SkyTerrain.LEAVES; }
		LEAVES = LEAVES.with(net.minecraft.block.LeavesBlock.PERSISTENT, true);
		int h = 5 + (int) (Noise.hash(seed + 23, cx, cz) * (kind < 0.3 ? 7 : 4));
		int tip = under - h;
		// leaves: a blob around the bottom of the trunk (which is the top, for this world)
		for (int y = tip - 1; y <= tip + 2; y++) {
			int r = y == tip - 1 ? 1 : 2;
			if (Math.abs(ox) <= r && Math.abs(oz) <= r && !(Math.abs(ox) == 2 && Math.abs(oz) == 2 && Noise.hash3(seed + 24, x, y, z) < 0.5))
				c.set(y, LEAVES);
		}
		if (ox == 0 && oz == 0) c.fill(tip, under - 1, LOG);
	}
}
