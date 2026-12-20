package dev.defynex.purgatory.gen.terrain;

import dev.defynex.purgatory.Notes;
import dev.defynex.purgatory.Sector;
import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.Terrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LadderBlock;
import net.minecraft.util.math.Direction;

/**
 * V. The Deep Stone: rock without end, bored through by winding galleries that cross and climb, opening into great
 * caverns with lava glowing at the bottom. Ore shows in the walls, lichen glows, dripstone hangs. Exit: a ladder up a
 * chimney lit by shroomlight, into a little room at the very top.
 */
public final class CaveTerrain implements Terrain {
	/** The arrival chamber's floor, the top of the rock, the line spacing of the galleries. */
	public static final int Y0 = 56, TOP = 140, G = 96, OFF = Math.floorMod(Exits.ARRIVE_X, 96), LAVA_Y = 13;

	private static final BlockState STONE = Blocks.STONE.getDefaultState(), DEEP = Blocks.DEEPSLATE.getDefaultState(),
			ANDESITE = Blocks.ANDESITE.getDefaultState(), DIORITE = Blocks.DIORITE.getDefaultState(), GRANITE = Blocks.GRANITE.getDefaultState(),
			TUFF = Blocks.TUFF.getDefaultState(), GRAVEL = Blocks.GRAVEL.getDefaultState(), DRIP = Blocks.DRIPSTONE_BLOCK.getDefaultState(),
			BEDROCK = Blocks.BEDROCK.getDefaultState(), LAVA = Blocks.LAVA.getDefaultState(), SHROOM = Blocks.SHROOMLIGHT.getDefaultState(),
			GLOW = Blocks.GLOWSTONE.getDefaultState(), COBBLE = Blocks.COBBLESTONE.getDefaultState(), MOSSY = Blocks.MOSSY_COBBLESTONE.getDefaultState(),
			PLANKS = Blocks.SPRUCE_PLANKS.getDefaultState(), LADDER = Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.NORTH);

	/** How far from the arrival the galleries are kept straight and level (so the first chamber always joins them). */
	private static double calm(int x, int z) {
		return Math.min(1, Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) / 60.0);
	}

	/** A gallery running along x (line k): its z at this x, and its height. */
	private static double lineZ(long seed, int k, int x) {
		return k * G + OFF + (Noise.fbm2(seed + 11 + k * 7L, x, k * 13, 70, 2) - 0.5) * 36 * calm(x, k * G + OFF);
	}

	private static double lineYx(long seed, int k, int x) {
		return Y0 + 4 + (Noise.fbm2(seed + 12 + k * 7L, x, k * 17, 90, 2) - 0.5) * 50 * calm(x, k * G + OFF);
	}

	/** A gallery running along z (line j): its x at this z, and its height. */
	private static double lineX(long seed, int j, int z) {
		return j * G + OFF + (Noise.fbm2(seed + 13 + j * 7L, j * 13, z, 70, 2) - 0.5) * 36 * calm(j * G + OFF, z);
	}

	private static double lineYz(long seed, int j, int z) {
		return Y0 + 4 + (Noise.fbm2(seed + 14 + j * 7L, j * 17, z, 90, 2) - 0.5) * 50 * calm(j * G + OFF, z);
	}

	/** A place a gallery must lead to (an exit, the note): {x, z, y of its floor}. */
	public static int[] poi(long seed, double px, double pz) {
		int k = (int) Math.round((pz - OFF) / G);
		int x = (int) Math.floor(px), z = (int) Math.floor(pz);
		return new int[]{x, z, (int) Math.round(lineYx(seed, k, x)) - 3};
	}

	public static int noteFloor(long seed) {
		int[] n = Notes.pos(Sector.CAVES, seed);
		return poi(seed, n[0] + 0.5, n[1] + 0.5)[2];
	}

	@Override public int top(long seed, int x, int z) { return TOP + 10; }

	@Override
	public void column(Col c, long seed, int x, int z) {
		c.fill(0, 2, BEDROCK);
		// the two nearest galleries of each kind, worked out once for the whole column
		int k0 = (int) Math.floor((z - OFF) / (double) G), j0 = (int) Math.floor((x - OFF) / (double) G);
		double[] az = new double[2], ay = new double[2], bx = new double[2], by = new double[2];
		for (int i = 0; i < 2; i++) {
			az[i] = lineZ(seed, k0 + i, x); ay[i] = lineYx(seed, k0 + i, x);
			bx[i] = lineX(seed, j0 + i, z); by[i] = lineYz(seed, j0 + i, z);
		}
		double ra = 3.2 + Noise.fbm2(seed + 15, x, z, 9, 2) * 1.8;
		// where two galleries cross, a tall shaft joins their heights
		double crossLo = 999, crossHi = -999;
		for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
			double cxp = bx[j], czp = az[i];
			if (Terrain.dist(x + 0.5, z + 0.5, cxp, czp) < 5.5) {
				crossLo = Math.min(crossLo, Math.min(ay[i], by[j]) - 3.5);
				crossHi = Math.max(crossHi, Math.max(ay[i], by[j]) + 3.5);
			}
		}
		// the arrival chamber, the exits and the note, each with a spur to the nearest gallery
		boolean arrive = Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X + 0.5, Exits.ARRIVE_Z + 0.5) < 9.5;
		double[] e = Exits.near(seed, x, z);
		int[] ep = e == null ? null : poi(seed, e[0], e[1]);
		int[] n = Notes.pos(Sector.CAVES, seed);
		int[] np = Terrain.dist(x, z, n[0], n[1]) < 120 ? poi(seed, n[0] + 0.5, n[1] + 0.5) : null;
		double[] er = ep == null ? null : room(seed, x, z, ep, 8.5), nr = np == null ? null : room(seed, x, z, np, 5.5);

		for (int y = 3; y <= TOP + 10; y++) {
			boolean air = false;
			for (int i = 0; i < 2 && !air; i++) {
				double dz = z + 0.5 - az[i], dy = y + 0.5 - ay[i];
				if (dz * dz + dy * dy * 1.4 < ra * ra) air = true;
				double dx = x + 0.5 - bx[i], dy2 = y + 0.5 - by[i];
				if (!air && dx * dx + dy2 * dy2 * 1.4 < ra * ra) air = true;
			}
			if (!air && y >= crossLo && y <= crossHi) air = true;
			if (!air && y > 6 && y < TOP - 12) air = cavern(seed, x, y, z);
			if (!air && arrive && y > Y0 && y < Y0 + 10 && Terrain.dist(x + 0.5, z + 0.5, Exits.ARRIVE_X + 0.5, Exits.ARRIVE_Z + 0.5) < 9.5 - Math.max(0, y - Y0 - 6) * 1.6) air = true;
			if (!air && er != null) air = inRoom(er, y);
			if (!air && nr != null) air = inRoom(nr, y);
			if (air) {
				if (y <= LAVA_Y) c.set(y, LAVA);
				continue;
			}
			c.set(y, rock(seed, x, y, z));
		}
		if (arrive) c.set(Y0, Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 2 ? MOSSY : COBBLE);
		boolean keep = arrive || (er != null && er[1] > -6) || (nr != null && nr[1] > -6) || (e != null && Terrain.dist(x + 0.5, z + 0.5, e[0], e[1]) < 18);
		if (!keep) {
			crystals(c, seed, x, z);
			lakes(c, seed, x, z);
		}
		if (ep != null) shaft(c, seed, x, z, ep);
	}

	private static double smooth(double a, double b, double v) { double t = Math.max(0, Math.min(1, (v - a) / (b - a))); return t * t * (3 - 2 * t); }

	/** Halls of crystal: the rock goes to amethyst and calcite, clusters grow from floor and roof, and great crystals stand up. */
	private static void crystals(Col c, long seed, int x, int z) {
		double m = smooth(0.6, 0.7, Noise.fbm2(seed + 300, x, z, 220, 2));
		if (m <= 0) return;
		BlockState am = Blocks.AMETHYST_BLOCK.getDefaultState(), calc = Blocks.CALCITE.getDefaultState(), basalt = Blocks.SMOOTH_BASALT.getDefaultState();
		int floor = -1;
		for (int y = LAVA_Y + 2; y < TOP - 12; y++) {
			BlockState s = c.get(y);
			if (s.isAir() || !s.getFluidState().isEmpty() || !s.isOpaque()) continue;
			boolean airUp = c.get(y + 1).isAir(), airDown = c.get(y - 1).isAir();
			if (!airUp && !airDown) {
				// a shell under the surface, like the inside of a geode
				if ((c.get(y + 2).isAir() || c.get(y - 2).isAir()) && Noise.hash3(seed + 301, x, y, z) < m) c.set(y, calc);
				else if ((c.get(y + 3).isAir() || c.get(y - 3).isAir()) && Noise.hash3(seed + 302, x, y, z) < m * 0.8) c.set(y, basalt);
				continue;
			}
			if (Noise.hash3(seed + 303, x, y, z) < m) c.set(y, am);
			double h = Noise.hash3(seed + 304, x, y, z);
			if (airUp) {
				if (floor < 0) floor = y;
				if (h < 0.14 * m) { c.set(y + 1, cluster(Direction.UP, h)); y++; }
			} else if (h < 0.12 * m) c.set(y - 1, cluster(Direction.DOWN, h));
		}
		if (floor < 0) return;
		// great crystals standing on the lowest floor
		int gx = Math.floorDiv(x, 15), gz = Math.floorDiv(z, 15);
		for (int ax = -1; ax <= 1; ax++) for (int az = -1; az <= 1; az++) {
			int hx = gx + ax, hz = gz + az;
			if (Noise.hash(seed + 305, hx, hz) > 0.5 * m) continue;
			double px = hx * 15 + 3 + Noise.hash(seed + 306, hx, hz) * 9, pz = hz * 15 + 3 + Noise.hash(seed + 307, hx, hz) * 9;
			double r = 1.2 + Noise.hash(seed + 308, hx, hz) * 1.4, d = Terrain.dist(x + 0.5, z + 0.5, px, pz);
			if (d > r) continue;
			int hgt = (int) ((5 + Noise.hash(seed + 309, hx, hz) * 13) * (1 - d / (r + 0.6)));
			for (int y = floor + 1; y <= floor + hgt; y++) {
				if (!c.get(y).isAir()) break;
				c.set(y, d < r * 0.45 ? am : Blocks.PURPLE_STAINED_GLASS.getDefaultState());
			}
			if (hgt > 0 && c.get(floor + hgt + 1).isAir()) c.set(floor + hgt + 1, cluster(Direction.UP, 0.01));
		}
	}

	private static BlockState cluster(Direction dir, double h) {
		var b = h < 0.03 ? Blocks.AMETHYST_CLUSTER : h < 0.07 ? Blocks.LARGE_AMETHYST_BUD : Blocks.MEDIUM_AMETHYST_BUD;
		return b.getDefaultState().with(net.minecraft.block.AmethystClusterBlock.FACING, dir);
	}

	/** Still black lakes in the bottoms of the caverns (the waterfalls that feed them come from the biome's springs). */
	private static void lakes(Col c, long seed, int x, int z) {
		double m = smooth(0.6, 0.7, Noise.fbm2(seed + 310, x, z, 170, 2));
		if (m <= 0) return;
		int level = 24 + (int) (Noise.fbm2(seed + 311, x, z, 500, 2) * 30) - (int) ((1 - m) * 30);
		BlockState water = Blocks.WATER.getDefaultState();
		for (int y = LAVA_Y + 1; y <= level; y++) {
			BlockState s = c.get(y);
			if (s.isAir()) c.set(y, water);
			else if (s.isOf(Blocks.LAVA)) c.set(y, Blocks.OBSIDIAN.getDefaultState());
		}
	}

	/** Great open caverns, and thin winding passages between. */
	private static boolean cavern(long seed, int x, int y, int z) {
		double big = Noise.value3(seed + 1, x / 46.0, y / 24.0, z / 46.0);
		double mid = 1 - Math.abs((y - 50) / 45.0);
		if (big + mid * 0.12 > 0.71) return true;
		double thin = Noise.value3(seed + 2, x / 22.0, y / 14.0, z / 22.0);
		return Math.abs(thin - 0.5) < 0.028 && y > 18;
	}

	/** A chamber at a place the galleries must reach, and a level spur from it out to the gallery: {floor, radius here, spur 0/1}. */
	private static double[] room(long seed, int x, int z, int[] p, double radius) {
		double d = Terrain.dist(x + 0.5, z + 0.5, p[0] + 0.5, p[1] + 0.5);
		boolean spur = false;
		if (Math.abs(x - p[0]) <= 1) {
			int k = (int) Math.round((p[1] + 0.5 - OFF) / G);
			double gz = lineZ(seed, k, p[0]);
			spur = z >= Math.min(p[1], gz) - 1 && z <= Math.max(p[1], gz) + 1;
		}
		return new double[]{p[2], radius - d, spur ? 1 : 0};
	}

	private static boolean inRoom(double[] r, int y) {
		double f = r[0];
		if (y > f && y < f + 8 && r[1] > Math.max(0, y - f - 5) * 1.5) return true;
		return r[2] > 0 && y > f && y < f + 5;
	}

	/** After the vanilla decorations have grown: clear the chimney again, so no dripstone ever blocks the way out. */
	public static void reshaft(Col c, long seed, int x, int z) {
		double[] e = Exits.near(seed, x, z);
		if (e == null) return;
		int[] ep = poi(seed, e[0], e[1]);
		int dx = x - ep[0], dz = z - ep[1];
		if (dx * dx + dz * dz <= 14) shaft(c, seed, x, z, ep);
	}

	/** The way out: a chimney straight up from the exit room, a ladder on its south wall, shroomlight set in the rock. */
	private static void shaft(Col c, long seed, int x, int z, int[] ep) {
		int dx = x - ep[0], dz = z - ep[1], d2 = dx * dx + dz * dz;
		if (d2 > 14) return;
		int from = ep[2] + 1;
		for (int y = from; y < TOP - 1; y++) {
			if (d2 <= 6) c.set(y, AIR);
			else if (d2 <= 10 && (y - from) % 6 == 3) c.set(y, SHROOM);
		}
		if (dx == 0 && dz == 2) for (int y = from; y < TOP - 1; y++) c.set(y, LADDER);
		// the room at the top: a ring of planks round the hole, the light of glowstone overhead
		for (int y = TOP - 1; y <= TOP + 4; y++) c.set(y, d2 <= 12 ? AIR : c.get(y));
		if (d2 <= 12) {
			c.set(TOP - 2, d2 <= 6 ? (dx == 0 && dz == 2 ? LADDER : AIR) : PLANKS);
			c.set(TOP + 5, GLOW);
		}
		if (dx == 0 && dz == 2) c.set(TOP - 1, LADDER);
	}

	/** The rock: stone above, deepslate below, with blotches of andesite, diorite, granite, tuff and gravel. */
	private static BlockState rock(long seed, int x, int y, int z) {
		double deep = y + (Noise.value3(seed + 3, x / 8.0, y / 8.0, z / 8.0) - 0.5) * 10;
		double b = Noise.value3(seed + 4, x / 13.0, y / 9.0, z / 13.0);
		double b2 = Noise.value3(seed + 5, x / 7.0, y / 6.0, z / 7.0);
		if (b > 0.83) return b2 > 0.5 ? GRANITE : DIORITE;
		if (b < 0.16) return deep < 40 ? TUFF : ANDESITE;
		if (b2 > 0.9) return GRAVEL;
		if (b2 < 0.08) return DRIP;
		return deep < 40 ? DEEP : STONE;
	}

	@Override
	public double[] showcase(long seed) {
		// down the first gallery from the arrival, looking along it
		return new double[]{Exits.ARRIVE_X + 26.5, lineYx(seed, Math.round((Exits.ARRIVE_Z - OFF) / (float) G), Exits.ARRIVE_X + 26), Exits.ARRIVE_Z + 0.5, 90, 10};
	}
}
