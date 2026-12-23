package dev.luca.deflink.pvp.train;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

import static dev.luca.deflink.pvp.train.Canvas.*;

/** The five arenas. Everything is drawn by code, the same way every time. */
final class Maps {
	private Maps() {}

	/** radius = how far you can go, time = time of day there. */
	record Info(String name, int radius, int size, int low, int high, int ground, long time) {}
	static final Info[] INFO = {
		new Info("The Colosseum", 22, 64, -8, 44, 0, 11300),
		new Info("The Frost Ring", 23, 72, -9, 62, 0, 600),
		new Info("The Sky Temple", 47, 80, -42, 58, 160, 1200),
		new Info("The Crystal Valley", 50, 80, -14, 62, 0, 2500),
		new Info("The Red Canyon", 50, 80, -14, 54, 0, 10600)};

	static Canvas draw(Style s) {
		Info i = INFO[s.ordinal()];
		Canvas c = new Canvas(i.size, i.low, i.high, 7001 + s.ordinal());
		switch (s) { case SWORD -> colosseum(c); case AXE -> frost(c); case MACE -> temple(c); case CRYSTALS -> valley(c); case CARTS -> canyon(c); }
		// nobody gets out, and nothing falls through
		for (int x = -c.r; x <= c.r; x++) for (int z = -c.r; z <= c.r; z++) {
			double d = Math.hypot(x, z);
			if (d >= i.radius + 0.5 && d < i.radius + 2.7) for (int y = 0; y <= c.high; y++) c.add(x, y, z, Blocks.BARRIER);
			if (d < i.radius + 3 && s != Style.MACE) c.set(x, c.low, z, Blocks.BEDROCK);
		}
		return c;
	}

	private static double angle(double x, double z) { return Math.atan2(z, x); }

	// ------------------------------------------------------------------ pieces

	private static void brazier(Canvas c, int x, int y, int z, Block foot, boolean soul) {
		c.set(x, y, z, foot);
		c.set(x, y + 1, z, foot);
		for (Direction d : Direction.Type.HORIZONTAL) c.stairs(x + d.getOffsetX(), y + 1, z + d.getOffsetZ(), foot == Blocks.POLISHED_DEEPSLATE ? Blocks.POLISHED_DEEPSLATE_STAIRS : Blocks.SMOOTH_SANDSTONE_STAIRS, d.getOpposite(), true);
		c.set(x, y + 2, z, soul ? Blocks.SOUL_CAMPFIRE : Blocks.CAMPFIRE);
	}

	/** A round, full tree with roots and boughs. */
	private static void tree(Canvas c, int x, int y, int z, int tall, double crown, Block log, Block leaf, boolean snow) {
		double lean = (c.rnd.nextDouble() - 0.5) * tall * 0.25, lean2 = (c.rnd.nextDouble() - 0.5) * tall * 0.25;
		double th = tall > 14 ? tall / 11.0 : 0.6;
		c.beam(x, y, z, x + lean, y + tall * 0.75, z + lean2, th, 0.5, (a, b, e, d) -> log);
		if (tall > 14) for (int i = 0; i < 6; i++) { double q = i * Math.PI / 3 + 0.4; c.beam(x, y + 2, z, x + Math.cos(q) * th * 3, y - 2, z + Math.sin(q) * th * 3, th * 0.6, 0.5, (a, b, e, d) -> log); }
		int n = tall > 14 ? 11 : 4 + c.rnd.nextInt(2);
		BlockState lf = leaves(leaf);
		for (int i = 0; i < n; i++) {
			double q = i * 2.4 + c.rnd.nextDouble(), out = i == 0 ? 0 : crown * (0.35 + c.rnd.nextDouble() * 0.45), hi = tall * (0.72 + c.rnd.nextDouble() * 0.28) + (i == 0 ? tall * 0.12 : 0);
			double bx = x + lean + Math.cos(q) * out, bz = z + lean2 + Math.sin(q) * out, by = y + hi, s = crown * (0.42 + c.rnd.nextDouble() * 0.2);
			if (i > 0) c.beam(x + lean * 0.8, y + tall * 0.55, z + lean2 * 0.8, bx, by, bz, th * 0.5, 0.5, (a, b, e, d) -> log);
			for (int yy = (int) -s; yy <= s; yy++) for (int zz = (int) -s - 1; zz <= s + 1; zz++) for (int xx = (int) -s - 1; xx <= s + 1; xx++) {
				double d = sq(xx / s) + sq(yy / (s * 0.68)) + sq(zz / s);
				if (d <= 1 - c.rnd.nextDouble() * 0.28) c.add((int) Math.round(bx + xx), (int) Math.round(by + yy), (int) Math.round(bz + zz), lf);
			}
		}
	}

	/** A slim fir, with snow on it. */
	private static void fir(Canvas c, int x, int y, int z, int tall, boolean snow) {
		for (int i = 0; i < tall; i++) c.set(x, y + i, z, Blocks.SPRUCE_LOG);
		BlockState lf = leaves(Blocks.SPRUCE_LEAVES);
		for (int i = 2; i <= tall + 1; i++) {
			double q = (tall + 1.5 - i) * 0.32 * (i % 3 == 0 ? 1.15 : i % 3 == 1 ? 0.8 : 0.5) + 0.4;
			for (int a = (int) -q - 1; a <= q + 1; a++) for (int b = (int) -q - 1; b <= q + 1; b++) if (Math.hypot(a, b) <= q + 0.2) {
				c.add(x + a, y + i, z + b, lf);
				if (snow && c.rnd.nextInt(3) > 0) c.add(x + a, y + i + 1, z + b, Blocks.SNOW);
			}
		}
	}

	private static void palm(Canvas c, int x, int y, int z, int tall) {
		double q = c.rnd.nextDouble() * 6.28, lx = Math.cos(q) * tall * 0.3, lz = Math.sin(q) * tall * 0.3;
		for (int i = 0; i < tall; i++) { double t = i / (double) tall; c.set((int) Math.round(x + lx * t * t), y + i, (int) Math.round(z + lz * t * t), Blocks.JUNGLE_LOG); }
		int tx = (int) Math.round(x + lx), tz = (int) Math.round(z + lz);
		BlockState lf = leaves(Blocks.JUNGLE_LEAVES);
		for (int k = 0; k < 8; k++) { double a = k * Math.PI / 4 + 0.2; for (int i = 0; i < 6; i++) c.add((int) Math.round(tx + Math.cos(a) * i), y + tall + (i < 2 ? 1 : i < 4 ? 0 : i == 4 ? -1 : -2), (int) Math.round(tz + Math.sin(a) * i), lf); }
	}

	private static void boulder(Canvas c, double x, double y, double z, double s, Block... mix) {
		int seed = c.rnd.nextInt(999);
		c.ball(x, y, z, s * 1.2, s * 0.85, s, (a, b, e, d) -> d + noise(a * 0.7 + b, e * 0.7 - b, seed) * 0.5 > 1.1 ? null : mix[Math.floorMod(a * 7 + b * 13 + e * 5, mix.length)]);
	}

	// ------------------------------------------------------------------ sword: the Colosseum

	private static void colosseum(Canvas c) {
		int r = c.r;
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			double d = Math.hypot(x, z), a = angle(x, z);
			int g = d < 47 ? -1 : (int) Math.round(-1 + step(47, 60, d) * (fbm(x / 14.0, z / 14.0, 3, 3) * 9 - 2));
			for (int y = c.low; y <= g; y++) c.set(x, y, z, y < g - 1 ? Blocks.SANDSTONE : Blocks.SAND);
			if (d > 47) continue;
			if (d <= 22.6) {
				// the floor: raked sand, two rings and a sun in the middle
				Block b = noise(x / 3.0, z / 3.0, 9) > 0.62 ? Blocks.SMOOTH_SANDSTONE : noise(x / 5.0, z / 5.0, 21) > 0.7 ? Blocks.RED_SAND : Blocks.SAND;
				double ray = Math.abs(Math.IEEEremainder(a, Math.PI / 4)), ray2 = Math.abs(Math.IEEEremainder(a + Math.PI / 8, Math.PI / 4));
				if (Math.abs(d - 21.6) < 0.9) b = Blocks.CUT_SANDSTONE;
				else if (Math.abs(d - 13) < 0.55) b = Blocks.CHISELED_SANDSTONE;
				else if (d < 2.3) b = Blocks.GOLD_BLOCK;
				else if (d < 3.4) b = Blocks.CUT_RED_SANDSTONE;
				else if (d < 9 && ray * d < 1.7 * (1 - d / 9)) b = Blocks.CUT_RED_SANDSTONE;
				else if (d < 7 && ray2 * d < 1.4 * (1 - d / 7)) b = Blocks.SMOOTH_RED_SANDSTONE;
				else if (Math.abs(d - 9.6) < 0.5) b = Blocks.SMOOTH_RED_SANDSTONE;
				c.set(x, -1, z, b);
				c.set(x, -2, z, Blocks.SANDSTONE);
				continue;
			}
			boolean gate = Math.min(Math.abs(x), Math.abs(z)) <= 2;
			if (d < 24.6) {
				// the wall around the sand
				for (int y = 0; y <= 4; y++) c.set(x, y, z, y == 0 ? Blocks.POLISHED_GRANITE : y == 4 ? Blocks.CUT_SANDSTONE : (int) Math.floor(a * 24 / Math.PI) % 4 == 0 ? Blocks.CHISELED_SANDSTONE : Blocks.SMOOTH_SANDSTONE);
				if (d < 23.6) c.set(x, 5, z, Blocks.SANDSTONE_WALL);
			} else if (d < 41) {
				// the seats
				int seat = 4 + (int) ((d - 24.6) * 0.78), before = 4 + (int) ((d - 25.6) * 0.78);
				double aisle = Math.abs(Math.IEEEremainder(a + Math.PI / 16, Math.PI / 8)) * d;
				for (int y = 0; y <= seat; y++) c.set(x, y, z, y > seat - 2 ? Blocks.SMOOTH_SANDSTONE : Blocks.SANDSTONE);
				if (seat > before || aisle < 1) c.stairs(x, seat, z, aisle < 1 ? Blocks.QUARTZ_STAIRS : Blocks.SANDSTONE_STAIRS, out(x, z), false);
				if (Math.abs(d - 33) < 0.6) { c.set(x, seat, z, Blocks.CUT_SANDSTONE); c.set(x, seat + 1, z, aisle < 1.6 ? Blocks.AIR : Blocks.SANDSTONE_WALL); }
			} else if (d < 46.4) {
				// the outer wall: three storeys of arches, a piece of it fallen long ago
				double broken = step(0.5, 1.5, Math.cos(a - 0.7) + 0.75);
				int top = (int) (33 - broken * (15 + noise(a * 9, 0, 5) * 9 - 3));
				double bay = Math.IEEEremainder(a, 2 * Math.PI / 28) * 44;
				for (int y = 0; y <= top; y++) {
					int fl = Math.min(3, y / 10), yy = y - fl * 10;
					boolean hole = fl < 3 && Math.abs(bay) < 2.9 && yy > 0 && yy < 4 + Math.sqrt(Math.max(0, 8.6 - bay * bay));
					boolean pier = Math.abs(bay) > 3.9;
					Block b = noise(x * 0.9 + y, z * 0.9 - y, 31) > 0.72 ? Blocks.SANDSTONE : Blocks.SMOOTH_SANDSTONE;
					if (yy == 9) b = Blocks.CUT_SANDSTONE;
					if (d > 45.2) { if (yy != 9 && !pier) continue; if (pier) b = yy == 0 || yy == 8 ? Blocks.CHISELED_SANDSTONE : Blocks.QUARTZ_PILLAR; }
					if (hole && d > 42) continue;
					if (hole) b = Blocks.CUT_SANDSTONE;
					if (fl == 3 && Math.abs(bay) < 0.9 && y == 31) continue;
					// a gallery above the seats
					double small = Math.IEEEremainder(a, 2 * Math.PI / 56) * 42;
					if (d < 42.4 && y > 18 && y < 29) {
						if (Math.abs(small) < 1.5 && y > 20 && y < 25 + Math.sqrt(Math.max(0, 2.4 - small * small))) continue;
						b = y == 19 || y == 28 ? Blocks.CUT_SANDSTONE : Math.abs(small) > 1.9 ? Blocks.QUARTZ_PILLAR : b;
					} else if (d < 43.4 && y > 20 && y < 26 && Math.abs(small) < 1.5) b = Blocks.CUT_RED_SANDSTONE;
					c.set(x, y, z, b);
				}
				if (d > 43 && d < 45 && top > 30) c.set(x, top + 1, z, Math.abs(bay) % 2 < 1 ? Blocks.SMOOTH_SANDSTONE : Blocks.SMOOTH_SANDSTONE_SLAB);
				if (top < 30) for (int k = 0; k < 2; k++) if (noise(x * 0.8, z * 0.8, 77 + k) > 0.66) c.set(x, top + 1 + k, z, Blocks.SANDSTONE_WALL);
			}
			if (gate && d >= 22.6 && d < 46.4) {
				int hi = 4 + (Math.min(Math.abs(x), Math.abs(z)) < 2 ? 1 : 0);
				if (d < 30 || d > 41) hi = Math.min(hi, 3 + (Math.min(Math.abs(x), Math.abs(z)) < 2 ? 1 : 0));
				boolean ew = Math.abs(z) > Math.abs(x);
				BlockState bars = Blocks.IRON_BARS.getDefaultState().with(Properties.EAST, ew).with(Properties.WEST, ew).with(Properties.NORTH, !ew).with(Properties.SOUTH, !ew);
				for (int y = 0; y <= hi; y++) { if (d < 23.4) c.set(x, y, z, bars); else c.set(x, y, z, Blocks.AIR); }
				c.set(x, -1, z, Blocks.SMOOTH_SANDSTONE);
			}
		}
		// sails against the sun, red and white, where the wall still stands
		for (int k = 0; k < 28; k++) {
			double a = (k + 0.5) * 2 * Math.PI / 28;
			if (Math.cos(a - 0.7) > -0.35) continue;
			for (double d = 43; d > 27; d -= 0.4) for (double s = -0.105; s <= 0.105; s += 0.01) {
				double t = (43 - d) / 16;
				c.add((int) Math.round(Math.cos(a + s) * d), (int) Math.round(33 - t * 3 - Math.sin(t * Math.PI) * 2.4), (int) Math.round(Math.sin(a + s) * d), k % 2 == 0 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL);
			}
		}
		// long banners down the podium, fires on it
		for (int k = 0; k < 16; k++) {
			double a = (k + 0.5) * Math.PI / 8;
			int x = (int) Math.round(Math.cos(a) * 24.2), z = (int) Math.round(Math.sin(a) * 24.2);
			if (k % 2 == 0) { brazier(c, x, 5, z, Blocks.CHISELED_SANDSTONE, false); }
			double q = Math.cos(a - 0.7);
			if (q < 0.2) for (int f = 0; f < 1; f++) for (double s = -1.4; s <= 1.4; s += 0.5) for (int y = 0; y < 11 - (int) Math.abs(s * 1.5); y++)
				c.set((int) Math.round(Math.cos(a) * 40.6 - Math.sin(a) * s), 30 - f * 10 - y + (f == 1 ? -1 : 0), (int) Math.round(Math.sin(a) * 40.6 + Math.cos(a) * s), Math.abs(s) < 0.6 && y > 2 && y < 5 ? Blocks.GOLD_BLOCK : Blocks.RED_WOOL);
		}
		// four obelisks and some palms outside
		for (int k = 0; k < 4; k++) {
			double a = Math.PI / 4 + k * Math.PI / 2;
			int x = (int) (Math.cos(a) * 55), z = (int) (Math.sin(a) * 55), g = c.top(x, z);
			c.box(x - 3, g - 1, z - 3, x + 3, g + 1, z + 3, Blocks.CUT_SANDSTONE);
			for (int y = 0; y < 26; y++) { int s = y < 14 ? 1 : y < 24 ? 1 : 0; c.box(x - s, g + 2 + y, z - s, x + s, g + 2 + y, z + s, y % 7 == 3 ? Blocks.CHISELED_SANDSTONE : Blocks.SMOOTH_SANDSTONE); }
			c.set(x, g + 28, z, Blocks.GOLD_BLOCK);
			c.set(x, g + 29, z, Blocks.LIGHTNING_ROD);
		}
		for (int k = 0; k < 26; k++) { double a = c.rnd.nextDouble() * 6.28, d = 50 + c.rnd.nextDouble() * 12; int x = (int) (Math.cos(a) * d), z = (int) (Math.sin(a) * d); if (Math.abs(Math.abs(x) - Math.abs(z)) > 9) palm(c, x, c.top(x, z) + 1, z, 7 + c.rnd.nextInt(5)); }
	}

	// ------------------------------------------------------------------ axe: the Frost Ring

	private static void frost(Canvas c) {
		int r = c.r;
		int hallZ = -45;
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			double d = Math.hypot(x, z), a = angle(x, z);
			double up = step(27, 66, d), hall = step(24, 14, Math.hypot(x * 0.9, z - hallZ));
			double m = up * (ridge(x / 38.0, z / 38.0, 11, 4) * 52 + fbm(x / 9.0, z / 9.0, 5, 3) * 9) + step(25, 32, d) * fbm(x / 8.0, z / 8.0, 6, 2) * 2.4;
			m = m * (1 - hall) + 2 * hall;
			int g = (int) Math.round(m) - 1;
			double steep = Math.abs(ridge((x + 1) / 38.0, z / 38.0, 11, 4) - ridge((x - 1) / 38.0, z / 38.0, 11, 4)) + Math.abs(ridge(x / 38.0, (z + 1) / 38.0, 11, 4) - ridge(x / 38.0, (z - 1) / 38.0, 11, 4));
			for (int y = c.low; y <= g; y++) {
				Block b = y > g - 2 ? steep * up > 0.052 ? noise(x * 0.4 + y, z * 0.4, 8) > 0.5 ? Blocks.STONE : Blocks.ANDESITE : Blocks.SNOW_BLOCK : (y & 7) < 2 ? Blocks.ANDESITE : Blocks.STONE;
				if (steep * up > 0.085 && y > g - 3) b = noise(x * 0.3, y * 0.3 + z * 0.3, 14) > 0.6 ? Blocks.PACKED_ICE : Blocks.DEEPSLATE;
				c.set(x, y, z, b);
			}
			if (d < 25) {
				// the ring: old paving with a knot of dark stone, snow blown over it
				Block b = noise(x * 0.8, z * 0.8, 2) > 0.6 ? Blocks.COBBLESTONE : noise(x * 0.5, z * 0.5, 4) > 0.55 ? Blocks.STONE_BRICKS : Blocks.STONE;
				double wave = Math.sin(a * 6) * 2.2;
				boolean one = Math.abs(d - 15 - wave) < 0.75, two = Math.abs(d - 15 + wave) < 0.75;
				if (Math.abs(d - 22) < 0.8) b = Blocks.DEEPSLATE_TILES;
				else if (Math.abs(d - 23.4) < 0.8) b = Blocks.POLISHED_DEEPSLATE;
				else if (one || two) b = Blocks.POLISHED_DEEPSLATE;
				else if (d < 5.4) {
					// two axes crossed
					double u = (x + z) * 0.7071, v = (x - z) * 0.7071;
					boolean ax = Math.abs(u) < 0.75 || Math.abs(v) < 0.75 || z < 0 && (Math.abs(u) < 2.4 && v > 2.6 || Math.abs(v) < 2.4 && u < -2.6);
					b = d > 4.5 ? Blocks.CHISELED_DEEPSLATE : ax ? Blocks.IRON_BLOCK : Blocks.DARK_OAK_PLANKS;
				} else if (d < 6.4) b = Blocks.POLISHED_DEEPSLATE;
				else if (noise(x / 4.0, z / 4.0, 66) > 0.68 && d > 8) b = Blocks.SNOW_BLOCK;
				c.set(x, -1, z, b);
				c.set(x, -2, z, Blocks.STONE);
				for (int y = 0; y < 4; y++) c.set(x, y, z, Blocks.AIR);
			}
		}
		// standing stones with glowing runes
		for (int k = 0; k < 12; k++) {
			double a = (k + 0.5) * Math.PI / 6;
			double x = Math.cos(a) * 27, z = Math.sin(a) * 27;
			int hi = 8 + c.rnd.nextInt(5);
			double lx = (c.rnd.nextDouble() - 0.5) * 2, lz = (c.rnd.nextDouble() - 0.5) * 2;
			for (int y = -2; y < hi; y++) {
				double t = y / (double) hi, wd = 2.1 * (1 - t * t * 0.45);
				for (double s = -wd; s <= wd; s += 0.5) for (double e = -0.8; e <= 0.8; e += 0.5) {
					int bx = (int) Math.round(x + lx * t - Math.sin(a) * s + Math.cos(a) * e), bz = (int) Math.round(z + lz * t + Math.cos(a) * s + Math.sin(a) * e);
					c.set(bx, y, bz, c.pick(Blocks.DEEPSLATE, Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE, Blocks.POLISHED_DEEPSLATE));
				}
				if (y > 1 && y < hi - 2 && (y * 5 + k * 3) % 4 != 0) c.set((int) Math.round(x + lx * t - Math.cos(a) * 1.1), y, (int) Math.round(z + lz * t - Math.sin(a) * 1.1), (y + k) % 3 == 0 ? Blocks.SEA_LANTERN : Blocks.POLISHED_DEEPSLATE);
			}
			double b = k * Math.PI / 6;
			if (k != 9) brazier(c, (int) Math.round(Math.cos(b) * 25.6), 0, (int) Math.round(Math.sin(b) * 25.6), Blocks.POLISHED_DEEPSLATE, true);
		}
		// the hall on the north side
		for (int x = -11; x <= 11; x++) for (int z = hallZ - 9; z <= hallZ + 9; z++) for (int y = 1; y < 26; y++) {
			double roof = 21 - Math.abs(x) * 1.35;
			boolean wall = Math.abs(x) == 9 || Math.abs(z - hallZ) == 8 && Math.abs(x) < 10;
			Block b = null;
			if (y <= 2 && Math.abs(x) <= 10) b = Blocks.STONE_BRICKS;
			else if (Math.abs(x) <= 9 && Math.abs(z - hallZ) <= 8 && y < roof - 1) b = wall ? (Math.abs(x) % 4 == 1 || Math.abs(z - hallZ) == 8 && Math.abs(x) == 9 ? Blocks.STRIPPED_DARK_OAK_LOG : y == 8 ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS) : Blocks.AIR;
			if (y >= roof - 1 && y < roof + 1.2 && y > 3) b = (z - hallZ + 9) % 6 == 0 || Math.abs(z - hallZ) == 9 ? Blocks.DARK_OAK_PLANKS : Blocks.DEEPSLATE_TILES;
			if (b != null) c.set(x, y, z, b);
			if (b != null && y >= roof + 0.1 && y > 3) c.add(x, y + 1, z, Blocks.SNOW);
		}
		for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 9; i++) { c.set(s * i / 2, 20 + i / 2, hallZ + 9 + i / 2, Blocks.DARK_OAK_LOG); c.set(s * (3 + i / 2), 20 + i, hallZ + 9, Blocks.STRIPPED_DARK_OAK_LOG); }
		c.box(-2, 3, hallZ + 8, 2, 8, hallZ + 8, Blocks.AIR);
		c.box(-1, 9, hallZ + 8, 1, 9, hallZ + 8, Blocks.AIR);
		for (int x : new int[]{-6, 6}) { c.box(x - 1, 6, hallZ + 8, x + 1, 9, hallZ + 8, Blocks.ORANGE_STAINED_GLASS); c.set(x, 7, hallZ + 6, Blocks.GLOWSTONE); c.set(x, 6, hallZ + 6, Blocks.GLOWSTONE); }
		for (int x : new int[]{-4, 4}) for (int y = 11; y > 5; y--) c.set(x, y, hallZ + 9, y == 8 ? Blocks.WHITE_WOOL : Blocks.BLUE_WOOL);
		for (int x : new int[]{-3, 3}) c.set(x, 9, hallZ + 9, Blocks.LANTERN.getDefaultState().with(Properties.HANGING, false));
		c.box(-3, 3, hallZ, 3, 3, hallZ, Blocks.GLOWSTONE);
		for (int i = 0; i < 14; i++) c.box(-2, Math.max(-1, 2 - i / 3), hallZ + 9 + i, 2, Math.max(-1, 2 - i / 3), hallZ + 9 + i, Blocks.STONE_BRICKS);
		for (int i = 0; i < 14; i++) c.box(-2, Math.max(-1, 2 - i / 3) + 1, hallZ + 9 + i, 2, 8, hallZ + 9 + i, Blocks.AIR);
		// a giant's axe, left in the mountain
		axeOfTheGiant(c);
		for (int k = 0; k < 420; k++) {
			double a = c.rnd.nextDouble() * 6.28, d = 30 + c.rnd.nextDouble() * 40;
			int x = (int) (Math.cos(a) * d), z = (int) (Math.sin(a) * d), g = c.top(x, z);
			if (Math.hypot(x * 0.9, z - hallZ) < 21 || Math.abs(x) < 5 && z < 0 && z > -40 || !c.get(x, g, z).isOf(Blocks.SNOW_BLOCK) || g > 30 || Math.hypot(x - 41, z - 13) < 8) continue;
			fir(c, x, g + 1, z, 7 + c.rnd.nextInt(8), true);
		}
	}

	private static void axeOfTheGiant(Canvas c) {
		double x = 43, z = 14;
		int g = Math.min(12, c.top((int) x, (int) z));
		// planted in the slope, leaning over the ring, the head up in the sky
		double tx = x - 9, ty = g + 40, tz = z - 3;
		c.beam(x, g - 4, z, tx, ty, tz, 1.7, 1.4, (a, b, e, d) -> Math.floorMod(b, 11) < 2 ? Blocks.GOLD_BLOCK : Blocks.DARK_OAK_LOG);
		c.ball(tx - 0.6, ty + 1.5, tz, 2, 3, 2, (a, b, e, d) -> Blocks.GOLD_BLOCK);
		double hx = tx + 1.6, hy = ty - 7;
		for (int side = -1; side <= 1; side += 2) for (double u = 0; u < 13; u += 0.35) {
			double half = 2.6 + u * u * 0.062;
			for (double v = -half; v <= half; v += 0.35) {
				double edge = 12.4 - v * v * 0.035;
				if (u > edge) continue;
				double thick = u > edge - 1.2 ? 0 : 0.9;
				for (double e = -thick; e <= thick; e += 0.45)
					c.set((int) Math.round(hx - v * 0.22 + e), (int) Math.round(hy + v * 0.97), (int) Math.round(tz + side * (1 + u)), u > edge - 1.2 ? Blocks.QUARTZ_BLOCK : u > 3 && u < 5 && Math.abs(v) < 1.6 ? Blocks.LIGHT_BLUE_TERRACOTTA : u > edge - 2.6 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.IRON_BLOCK);
			}
		}
		c.ball(hx, hy, tz, 2.4, 4, 2.4, (a, b, e, d) -> Blocks.POLISHED_DEEPSLATE);
	}

	// ------------------------------------------------------------------ mace: the Sky Temple

	private static void island(Canvas c, double cx, double cy, double cz, double s, int seed) {
		for (int x = (int) (cx - s - 1); x <= cx + s + 1; x++) for (int z = (int) (cz - s - 1); z <= cz + s + 1; z++) {
			double d = Math.hypot(x - cx, z - cz) / (s * (0.8 + noise(x / 4.0, z / 4.0, seed) * 0.45));
			if (d >= 1) continue;
			int top = (int) Math.round(cy + (1 - d) * 1.6), deep = (int) ((1 - Math.pow(d, 1.5)) * s * 1.5 + noise(x / 2.0, z / 2.0, seed + 5) * 3);
			for (int y = top - deep; y <= top; y++) c.set(x, y, z, y == top ? Blocks.GRASS_BLOCK : y > top - 3 ? Blocks.DIRT : noise(x * 0.5 + y, z * 0.5, seed) > 0.5 ? Blocks.STONE : Blocks.ANDESITE);
		}
	}

	private static void column(Canvas c, double x, double z, int tall, boolean whole) {
		for (int y = 0; y < tall; y++) for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
			double d = Math.hypot(a, b);
			boolean end = y < 1 || whole && y > tall - 2;
			if (d <= (end ? 2.3 : 1.5)) c.set((int) Math.round(x) + a, y, (int) Math.round(z) + b, end ? Blocks.CHISELED_QUARTZ_BLOCK : !whole && y > tall - 3 && c.rnd.nextInt(3) == 0 ? Blocks.AIR : y % 6 == 5 ? Blocks.SMOOTH_QUARTZ : Blocks.QUARTZ_PILLAR);
		}
	}

	private static void temple(Canvas c) {
		int r = c.r;
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			double d = Math.hypot(x, z), a = angle(x, z), edge = 54 + noise(Math.cos(a) * 4, Math.sin(a) * 4, 3) * 10 + noise(x / 3.0, z / 3.0, 4) * 2;
			if (d >= edge) continue;
			double q = d / edge;
			int deep = (int) ((1 - Math.pow(q, 1.9)) * 30 + noise(x / 7.0, z / 7.0, 5) * 9 + noise(x / 2.5, z / 2.5, 6) * 3) + 2;
			for (int y = Math.max(c.low, -1 - deep); y < 0; y++) c.set(x, y, z, y > -4 && d > 49 ? Blocks.DIRT : noise(x * 0.3 + y * 0.6, z * 0.3 - y * 0.2, 7) > 0.55 ? Blocks.STONE : noise(x * 0.4, z * 0.4 + y, 8) > 0.7 ? Blocks.CALCITE : Blocks.ANDESITE);
			if (d > 49.4) { c.set(x, -1, z, noise(x / 3.0, z / 3.0, 12) > 0.6 ? Blocks.MOSS_BLOCK : Blocks.GRASS_BLOCK); if (c.rnd.nextInt(5) == 0) c.add(x, 0, z, c.pick(Blocks.SHORT_GRASS, Blocks.SHORT_GRASS, Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY)); continue; }
			// marble floor: big tiles, rings of sea stone, a star
			boolean line = Math.floorMod(x, 7) == 0 || Math.floorMod(z, 7) == 0, dark = (Math.floorDiv(x, 7) + Math.floorDiv(z, 7) & 1) == 0;
			Block b = line ? Blocks.QUARTZ_BRICKS : dark ? Blocks.CALCITE : Blocks.SMOOTH_QUARTZ;
			double ray = Math.abs(Math.IEEEremainder(a, Math.PI / 4)) * d, ray2 = Math.abs(Math.IEEEremainder(a + Math.PI / 8, Math.PI / 4)) * d;
			if (d < 14) b = d < 1.6 ? Blocks.GOLD_BLOCK : ray < 2.6 * (1 - d / 13) ? Blocks.DARK_PRISMARINE : ray2 < 2 * (1 - d / 10) ? Blocks.GOLD_BLOCK : Blocks.SMOOTH_QUARTZ;
			for (double[] k : new double[][]{{14.5, 1.1}, {30, 1.4}, {47.6, 1.6}}) if (Math.abs(d - k[0]) < k[1]) b = Math.abs(Math.abs(d - k[0]) - k[1] + 0.4) < 0.4 ? Blocks.DARK_PRISMARINE : Blocks.PRISMARINE_BRICKS;
			if (Math.abs(d - 30) < 0.5 && Math.floorMod((int) (a * 24 / Math.PI), 4) == 0) b = Blocks.SEA_LANTERN;
			if (d > 16 && d < 28.4 && ray2 < 0.8) b = Blocks.GOLD_BLOCK;
			double old = noise(x / 6.0, z / 6.0, 40) + noise(x / 2.0, z / 2.0, 41) * 0.35;
			if (d > 20 && old > 1.02) b = old > 1.1 ? Blocks.MOSS_BLOCK : Blocks.DIORITE;
			c.set(x, -1, z, b);
		}
		// columns around it, some fallen, beams where two still stand
		int n = 20;
		boolean[] whole = new boolean[n];
		for (int k = 0; k < n; k++) {
			double a = (k + 0.5) * 2 * Math.PI / n;
			whole[k] = noise(k * 0.9, 3, 55) > 0.34;
			column(c, Math.cos(a) * 51, Math.sin(a) * 51, whole[k] ? 18 : 4 + c.rnd.nextInt(8), whole[k]);
		}
		for (int k = 0; k < n; k++) if (whole[k] && whole[(k + 1) % n]) {
			double a0 = (k + 0.5) * 2 * Math.PI / n;
			for (double t = -0.1; t <= 1.1; t += 0.03) for (double d = 49.4; d < 52.8; d += 0.5) for (int y = 18; y < 22; y++) {
				double a = a0 + t * 2 * Math.PI / n;
				if (y == 21 && (d < 50 || d > 52.2) == false) continue;
				c.set((int) Math.round(Math.cos(a) * d), y, (int) Math.round(Math.sin(a) * d), y == 19 ? Blocks.PRISMARINE_BRICKS : y == 18 ? Blocks.SMOOTH_QUARTZ : Blocks.CHISELED_QUARTZ_BLOCK);
			}
		}
		// the great ring behind the temple
		for (double a = 0; a < 6.283; a += 0.012) for (double e = -2.4; e <= 2.4; e += 0.5) for (double f = -2.4; f <= 2.4; f += 0.5) {
			if (Math.hypot(e, f) > 2.5 || a > 0.35 && a < 0.62 || a > 2.0 && a < 2.12) continue;
			double q = 21 + e;
			c.set((int) Math.round(Math.cos(a) * q), (int) Math.round(27 - Math.sin(a) * q), (int) Math.round(-66 + f), Math.abs(e) < 0.6 && Math.abs(f) > 1.8 ? ((int) (a * 20) % 5 == 0 ? Blocks.SEA_LANTERN : Blocks.GOLD_BLOCK) : e > 1.7 ? Blocks.DARK_PRISMARINE : Blocks.QUARTZ_BLOCK);
		}
		// islands in the air, with trees, water falling off some
		double[][] is = {{-62, 12, -34, 9}, {60, 20, -36, 10}, {-66, -8, 18, 10}, {64, 2, 22, 9}, {-34, 30, 64, 8}, {30, -6, 66, 11}, {68, 34, -4, 6}, {-70, 34, -6, 6}, {2, 14, 70, 7}, {-50, 40, 46, 5}, {48, 42, 50, 6}, {-44, 26, -62, 6}, {46, 4, -62, 7}};
		int s = 100;
		for (double[] q : is) {
			island(c, q[0], q[1], q[2], q[3], s++);
			int g = c.top((int) q[0], (int) q[2]);
			if (q[3] >= 7) tree(c, (int) q[0], g + 1, (int) q[2], q[3] > 9 ? 12 : 9, q[3] * 0.75, Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES, false);
			else c.set((int) q[0], g + 1, (int) q[2], Blocks.PINK_PETALS);
			if (s % 2 == 0) {
				double l = Math.hypot(q[0], q[2]);
				int wx = (int) Math.round(q[0] - q[0] / l * q[3] * 0.72), wz = (int) Math.round(q[2] - q[2] / l * q[3] * 0.72);
				for (int y = c.top(wx, wz); y >= Math.max(c.low, q[1] - 34); y--) for (int k = 0; k < 2; k++) if (y > q[1] - 2 && k == 0 || y <= q[1] + 1) c.set(wx + (Math.abs(q[2]) > Math.abs(q[0]) ? k : 0), y, wz + (Math.abs(q[2]) > Math.abs(q[0]) ? 0 : k), Blocks.WATER);
			}
		}
		for (int k = 0; k < 9; k++) { double a = k * 0.7 + 0.35; int x = (int) (Math.cos(a) * 55.5), z = (int) (Math.sin(a) * 55.5); if (c.get(x, -1, z).isOf(Blocks.GRASS_BLOCK) || c.get(x, -1, z).isOf(Blocks.MOSS_BLOCK)) tree(c, x, 0, z, 8 + c.rnd.nextInt(3), 4.6, Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES, false); }
	}

	// ------------------------------------------------------------------ crystals: the valley

	private static double hills(double x, double z) {
		double d = Math.hypot(x, z);
		return step(7, 20, d) * ((fbm(x / 21, z / 21, 61, 3) - 0.42) * 9);
	}

	private static void valley(Canvas c) {
		int r = c.r;
		double la = -0.75; // where the lake is
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			double d = Math.hypot(x, z), a = angle(x, z);
			double lake = step(0.5, 0.3, Math.abs(Math.IEEEremainder(a - la, 2 * Math.PI)));
			double m = step(50, 76, d) * (ridge(x / 34.0, z / 34.0, 71, 4) * 58 + 8) + step(50, 58, d) * fbm(x / 6.0, z / 6.0, 72, 3) * 5;
			double hl = Math.max(-0.4, Math.min(4.4, hills(x, z)));
			double h = hl * step(56, 47, d) + m;
			if (lake > 0) { double jag = noise(x / 5.0, z / 5.0, 79) * 7, basin = d < 52 ? hl * step(52, 44, d) : d < 64 + jag * 0.9 ? -4 * step(52, 55, d) : 24 + ridge(x / 20.0, z / 20.0, 73, 3) * 30 + noise(x / 3.0, z / 3.0, 74) * 7; h = h * (1 - lake) + basin * lake; }
			int g = (int) Math.round(h) - 1;
			double gx = ridge((x + 1) / 34.0, z / 34.0, 71, 4) - ridge((x - 1) / 34.0, z / 34.0, 71, 4), gz = ridge(x / 34.0, (z + 1) / 34.0, 71, 4) - ridge(x / 34.0, (z - 1) / 34.0, 71, 4);
			boolean cliff = d > 53 && (Math.hypot(gx, gz) > 0.045 || lake > 0.1 && d > 65);
			for (int y = c.low; y <= g; y++) {
				Block b = y == g ? Blocks.GRASS_BLOCK : y > g - 4 ? Blocks.DIRT : Blocks.STONE;
				if (cliff && y > g - 5 || d > 56 && y > 26 + noise(x / 3.0, z / 3.0, 7) * 6 && y > g - 2) b = noise(x * 0.35 + y * 0.5, z * 0.35, 75) > 0.62 ? Blocks.MOSSY_COBBLESTONE : noise(x * 0.3, z * 0.3 + y * 0.6, 76) > 0.5 ? Blocks.ANDESITE : Blocks.STONE;
				if (!cliff && d > 56 && y > 36 + noise(x / 4.0, z / 4.0, 8) * 8 && y == g) b = Blocks.SNOW_BLOCK;
				c.set(x, y, z, b);
			}
			if (lake > 0.3 && d > 50 && d < 68 && g < -1) { c.set(x, g, z, Blocks.SAND); for (int y = g + 1; y <= -2; y++) c.set(x, y, z, Blocks.WATER); }
			if (d > 5 && d < 60 && c.get(x, g, z).isOf(Blocks.GRASS_BLOCK)) {
				double f = noise(x / 7.0, z / 7.0, 80);
				if (c.rnd.nextInt(100) < (d < 48 ? 9 : 26)) c.add(x, g + 1, z, Blocks.SHORT_GRASS);
				else if (f > 0.6 && c.rnd.nextInt(5) == 0) c.add(x, g + 1, z, f > 0.8 ? c.pick(Blocks.ALLIUM, Blocks.PINK_TULIP) : f > 0.7 ? c.pick(Blocks.CORNFLOWER, Blocks.OXEYE_DAISY) : c.pick(Blocks.POPPY, Blocks.DANDELION));
			}
		}
		// a waterfall down the cliff, into the lake
		int brim = 27;
		for (double w = -5; w <= 5; w += 0.5) {
			double face = 56;
			while (face < 76 && c.top((int) Math.round(Math.cos(la) * face - Math.sin(la) * w), (int) Math.round(Math.sin(la) * face + Math.cos(la) * w)) < 17) face += 0.5;
			for (double k = -1.5; k < 7; k += 0.5) {
				int x = (int) Math.round(Math.cos(la) * (face + k) - Math.sin(la) * w), z = (int) Math.round(Math.sin(la) * (face + k) + Math.cos(la) * w);
				if (k < 0.5) { for (int y = -2; y <= brim; y++) c.set(x, y, z, Blocks.WATER); for (int y = brim + 1; y <= c.high; y++) c.set(x, y, z, Blocks.AIR); }
				else { for (int y = 0; y < brim; y++) c.add(x, y, z, Blocks.STONE); c.set(x, brim, z, Blocks.WATER); for (int y = brim + 1; y <= c.high; y++) c.set(x, y, z, Blocks.AIR); }
			}
		}
		for (int i = 0; i < 26; i++) { double q = la + (c.rnd.nextDouble() - 0.5) * 0.55, d = 53 + c.rnd.nextDouble() * 12; int x = (int) (Math.cos(q) * d), z = (int) (Math.sin(q) * d); if (c.get(x, -2, z).isOf(Blocks.WATER)) c.add(x, -1, z, Blocks.LILY_PAD); }
		// the oldest tree
		int ox = -46, oz = 45, og = c.top(ox, oz);
		tree(c, ox, Math.min(og, 9) + 1, oz, 38, 17, Blocks.OAK_LOG, Blocks.OAK_LEAVES, false);
		// oaks: a few on the field, a forest on the slopes
		for (int[] q : new int[][]{{30, 14}, {-28, 20}, {18, -30}, {-34, -14}, {8, 36}, {-14, -38}, {40, -8}, {-41, 6}, {30, 32}}) tree(c, q[0], c.top(q[0], q[1]) + 1, q[1], 7 + c.rnd.nextInt(4), 3.6, Blocks.OAK_LOG, Blocks.OAK_LEAVES, false);
		for (int i = 0; i < 230; i++) {
			double q = c.rnd.nextDouble() * 6.28, d = 54 + c.rnd.nextDouble() * 24;
			int x = (int) (Math.cos(q) * d), z = (int) (Math.sin(q) * d), g = c.top(x, z);
			if (g > 32 || !c.get(x, g, z).isOf(Blocks.GRASS_BLOCK) || Math.hypot(x - ox, z - oz) < 13) continue;
			if (g > 14) fir(c, x, g + 1, z, 7 + c.rnd.nextInt(7), g > 26); else tree(c, x, g + 1, z, 7 + c.rnd.nextInt(6), 4, c.rnd.nextInt(4) == 0 ? Blocks.BIRCH_LOG : Blocks.OAK_LOG, c.rnd.nextInt(4) == 0 ? Blocks.BIRCH_LEAVES : Blocks.OAK_LEAVES, false);
		}
		// crystals as tall as towers, growing out of the mountain
		double[][] sh = {{-44, -46, -22, -26, 34, 3.6}, {-50, -40, -44, -20, 26, 2.8}, {-38, -52, -14, -44, 22, 2.6}, {-53, -48, -58, -44, 44, 3.2}, {-45, -53, -34, -60, 38, 2.8}, {-41, -44, -30, -36, 14, 2}, {-55, -38, -60, -26, 18, 2}};
		for (double[] q : sh) {
			int g = Math.max(-2, Math.min(10, c.top((int) q[0], (int) q[1])));
			c.beam(q[0], g - 5, q[1], q[0] + (q[2] - q[0]) * 0.8, g + q[4], q[1] + (q[3] - q[1]) * 0.8, q[5] * 1.25, 0.9, (x, y, z, d) -> d > 0.62 && (x + y + z & 3) != 0 ? noise(x * 0.4 + y * 0.3, z * 0.4, 90) > 0.55 ? Blocks.PURPLE_STAINED_GLASS : Blocks.AMETHYST_BLOCK : noise(x * 0.5, y * 0.5 + z, 91) > 0.86 ? Blocks.SEA_LANTERN : Blocks.AMETHYST_BLOCK);
		}
		for (int i = 0; i < 40; i++) { int x = -46 + c.rnd.nextInt(26) - 13, z = -46 + c.rnd.nextInt(26) - 13; if (Math.hypot(x, z) < 52) continue; int g = c.top(x, z); if (g < 16) { c.set(x, g + 1, z, Blocks.AMETHYST_CLUSTER); c.set(x, g, z, Blocks.AMETHYST_BLOCK); } }
		// an old gate
		ruin(c, 46, 42);
		for (int i = 0; i < 16; i++) { double q = c.rnd.nextDouble() * 6.28, d = 24 + c.rnd.nextDouble() * 23; int x = (int) (Math.cos(q) * d), z = (int) (Math.sin(q) * d); boulder(c, x, c.top(x, z) + 0.6, z, 1.1 + c.rnd.nextDouble() * 1.1, Blocks.STONE, Blocks.ANDESITE, Blocks.MOSSY_COBBLESTONE); }
	}

	/** Three broken arches of stone brick, in a row towards the middle. */
	private static void ruin(Canvas c, int cx, int cz) {
		double a = Math.atan2(cz, cx);
		for (int k = 0; k < 3; k++) {
			double mx = cx - Math.cos(a) * (k * 9 - 6), mz = cz - Math.sin(a) * (k * 9 - 6);
			if (Math.hypot(mx, mz) < 53) { mx = Math.cos(a) * (53.5 + k); mz = Math.sin(a) * (53.5 + k); if (k == 2) break; }
			int g = Math.min(4, c.top((int) mx, (int) mz));
			for (double s = -9; s <= 9; s += 0.5) for (int y = -2; y < 19; y++) {
				double q = Math.hypot(s, Math.max(0, y - 9));
				boolean on = q > 5.6 && Math.abs(s) < 8.6 && y < 17 - noise(s * 0.6, k * 3, 8) * 5 - k * 2;
				if (!on) continue;
				for (double e = -1; e <= 1; e += 0.5) c.set((int) Math.round(mx - Math.sin(a) * s + Math.cos(a) * e), g + y, (int) Math.round(mz + Math.cos(a) * s + Math.sin(a) * e), noise(s + y, y * 0.7, 17 + k) > 0.6 ? Blocks.MOSSY_STONE_BRICKS : noise(s, y + 0.4, 27) > 0.7 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS);
			}
		}
	}

	// ------------------------------------------------------------------ carts: the canyon

	private static final Block[] BANDS = {Blocks.ORANGE_TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.TERRACOTTA, Blocks.TERRACOTTA, Blocks.RED_TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.YELLOW_TERRACOTTA, Blocks.TERRACOTTA, Blocks.TERRACOTTA, Blocks.WHITE_TERRACOTTA, Blocks.LIGHT_GRAY_TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.BROWN_TERRACOTTA, Blocks.TERRACOTTA, Blocks.RED_TERRACOTTA};
	private static Block band(int x, int y, int z) { return BANDS[Math.floorMod(y + (int) (fbm(x / 26.0, z / 26.0, 44, 2) * 6), BANDS.length)]; }

	private static double rim(double a) { return 52 + noise(Math.cos(a) * 3 + 9, Math.sin(a) * 3, 81) * 9; }

	private static void canyon(Canvas c) {
		int r = c.r;
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			double d = Math.hypot(x, z), a = angle(x, z), e = rim(a) + noise(x / 4.0, z / 4.0, 82) * 3;
			double h = d < 50 ? step(10, 22, d) * Math.max(0, (fbm(x / 17.0, z / 17.0, 83, 3) - 0.46) * 8) : 0;
			h = Math.min(2.4, h);
			if (d > e) {
				double v = (d - e) / 17;
				double raw = Math.min(1, v) * (26 + fbm(x / 15.0, z / 15.0, 84, 3) * 26);
				// steps of rock with steep faces
				double t = raw / 9, f = t - Math.floor(t);
				h = (Math.floor(t) + step(0, 0.35, f)) * 9 + fbm(x / 4.0, z / 4.0, 85, 2) * 2 + 3 * Math.min(1, v * 6);
			}
			int g = (int) Math.round(h) - 1;
			for (int y = c.low; y <= g; y++) {
				Block b = d > e - 1 ? band(x, y, z) : y > g - 3 ? Blocks.RED_SAND : y > g - 5 ? Blocks.RED_SANDSTONE : band(x, y, z);
				if (d <= e - 1 && y == g) { double q = noise(x / 5.0, z / 5.0, 86); b = q > 0.72 ? Blocks.ORANGE_TERRACOTTA : q < 0.2 ? Blocks.TERRACOTTA : Blocks.RED_SAND; }
				if (d <= e - 1 && y == g - 1) b = Blocks.RED_SANDSTONE;
				if (d > e && y == g && f2(x, z) > 0.62 && d > e + 5) b = Blocks.RED_SAND;
				c.set(x, y, z, b);
			}
			if (d > 16 && d < e - 2 && c.rnd.nextInt(170) == 0 && c.get(x, g, z).isOf(Blocks.RED_SAND)) c.add(x, g + 1, z, Blocks.DEAD_BUSH);
		}
		// a natural arch, big enough for a ship
		for (double t = 0; t <= 1; t += 0.006) {
			double x = -58 + 116 * t, y = Math.sin(t * Math.PI) * 37 - 4, z = -39 - Math.sin(t * Math.PI) * 5;
			double k = 5 + Math.abs(t - 0.5) * 9;
			if (Math.hypot(x, z) < 51 && y - k * 0.8 < 9 && y > 8) k *= 0.8;
			c.ball(x, y, z, k, k * 0.8, k, (p, q, s, dd) -> Math.hypot(p, s) < 51 && q < 0 ? null : dd + noise(p * 0.3 + q * 0.2, s * 0.3, 88) * 0.4 > 1.12 ? null : band(p, q, s));
		}
		// a railway bridge across the south
		int by = 17;
		for (int x = -r; x <= r; x++) {
			if (!c.air(x, by, 34) && Math.abs(x) > 52) { c.box(x, by, 32, x, by + 4, 36, Blocks.AIR); }
			c.box(x, by - 1, 32, x, by - 1, 36, x % 3 == 0 ? Blocks.STRIPPED_DARK_OAK_LOG : Blocks.SPRUCE_PLANKS);
			c.set(x, by - 2, 32, Blocks.DARK_OAK_LOG.getDefaultState().with(Properties.AXIS, Direction.Axis.X));
			c.set(x, by - 2, 36, Blocks.DARK_OAK_LOG.getDefaultState().with(Properties.AXIS, Direction.Axis.X));
			c.set(x, by, 34, Blocks.RAIL.getDefaultState().with(Properties.RAIL_SHAPE, net.minecraft.block.enums.RailShape.EAST_WEST));
			c.set(x, by, 32, Blocks.SPRUCE_FENCE);
			c.set(x, by, 36, Blocks.SPRUCE_FENCE);
			if (Math.floorMod(x, 12) == 0 && Math.abs(x) < 56) {
				c.set(x, by + 1, 32, Blocks.LANTERN);
				int g = c.top2(x, 34, by - 3);
				for (int y = g; y < by - 1; y++) {
					int s = (by - 2 - y) / 5;
					c.set(x, y, 32 - s, Blocks.DARK_OAK_LOG); c.set(x, y, 36 + s, Blocks.DARK_OAK_LOG);
					if (y % 6 == 0) for (int z = 32 - s; z <= 36 + s; z++) c.set(x, y, z, Blocks.STRIPPED_DARK_OAK_LOG.getDefaultState().with(Properties.AXIS, Direction.Axis.Z));
				}
			}
		}
		// mine mouths in the rock, with lights and track
		for (double a : new double[]{0.15, 2.75, 4.35, 5.6}) {
			double e = rim(a), ux = Math.cos(a), uz = Math.sin(a);
			for (double d = 45; d < e + 12; d += 0.5) for (double s = -3; s <= 3; s += 0.5) {
				int x = (int) Math.round(ux * d - uz * s), z = (int) Math.round(uz * d + ux * s);
				boolean frame = d > e - 2 && ((int) d % 4) == 0;
				for (int y = 0; y < 6; y++) if (d > e - 3) c.set(x, y, z, Math.abs(s) > 2.4 ? frame ? Blocks.DARK_OAK_LOG : c.get(x, y, z).isAir() ? Blocks.AIR : Blocks.STONE : y == 5 ? frame ? Blocks.STRIPPED_DARK_OAK_LOG : c.get(x, y, z).isAir() ? Blocks.AIR : Blocks.STONE : Blocks.AIR);
				if (d > e - 3 && Math.abs(s) <= 2.4) c.set(x, -1, z, (int) d % 2 == 0 ? Blocks.SPRUCE_PLANKS : Blocks.GRAVEL);
				if (d > e + 11) for (int y = 0; y < 5; y++) c.set(x, y, z, c.pick(Blocks.STONE, Blocks.GOLD_ORE, Blocks.COAL_ORE, Blocks.IRON_ORE));
				if (frame && Math.abs(s) < 0.3) c.set(x, 4, z, Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true));
			}
		}
		// what the miners left
		for (int[] q : new int[][]{{36, 25}, {-38, 22}, {-24, -36}, {38, -20}}) {
			int g = c.top(q[0], q[1]);
			c.box(q[0], g + 1, q[1], q[0] + 1, g + 1, q[1] + 1, Blocks.BARREL); c.set(q[0], g + 2, q[1], Blocks.BARREL);
			c.set(q[0] + 3, c.top(q[0] + 3, q[1]) + 1, q[1], Blocks.COAL_BLOCK); c.set(q[0] + 3, c.top(q[0] + 3, q[1] + 1) + 1, q[1] + 1, Blocks.RAW_IRON_BLOCK);
		}
		for (int i = 0; i < 15; i++) { double q = c.rnd.nextDouble() * 6.28, d = 21 + c.rnd.nextDouble() * 27; int x = (int) (Math.cos(q) * d), z = (int) (Math.sin(q) * d); if (Math.abs(z - 34) < 5) continue; boulder(c, x, c.top2(x, z, 12) + 0.7, z, 1.3 + c.rnd.nextDouble() * 1.6, Blocks.ORANGE_TERRACOTTA, Blocks.TERRACOTTA, Blocks.RED_SANDSTONE); }
		for (int i = 0; i < 60; i++) { double q = c.rnd.nextDouble() * 6.28, d = 30 + c.rnd.nextDouble() * 48; int x = (int) (Math.cos(q) * d), z = (int) (Math.sin(q) * d), g = c.top(x, z); if (!c.get(x, g, z).isOf(Blocks.RED_SAND)) continue; if (d < 47) continue; for (int y = 1; y <= 2 + c.rnd.nextInt(3); y++) c.set(x, g + y, z, Blocks.CACTUS); }
		// a lone column of rock with a tree on it
		c.beam(-62, 0, 50, -60, 42, 48, 7, 5, (x, y, z, d) -> band(x, y, z));
		int g = c.top(-60, 48);
		tree(c, -60, g + 1, 48, 9, 5, Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES, false);
	}
	private static double f2(int x, int z) { return noise(x / 6.0, z / 6.0, 87); }
}
