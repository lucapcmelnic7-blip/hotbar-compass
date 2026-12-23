package dev.luca.deflink.pvp.train;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** A map in memory: drawn once, written into the world, and used to heal it after every round. y = 0 is where feet stand. */
final class Canvas {
	final int r, low, high, w, h;
	final short[] cells;
	final List<BlockState> palette = new ArrayList<>();
	private final Map<BlockState, Short> nr = new HashMap<>();
	final Random rnd;
	/** Where the middle is in the world. */
	int ox, oy, oz;

	Canvas(int r, int low, int high, long seed) {
		this.r = r; this.low = low; this.high = high;
		w = 2 * r + 1;
		h = high - low + 1;
		cells = new short[w * w * h];
		rnd = new Random(seed);
		number(Blocks.AIR.getDefaultState());
	}

	private short number(BlockState s) { Short n = nr.get(s); if (n == null) { n = (short) palette.size(); palette.add(s); nr.put(s, n); } return n; }
	private int at(int x, int y, int z) { return Math.abs(x) > r || Math.abs(z) > r || y < low || y > high ? -1 : ((y - low) * w + z + r) * w + x + r; }

	void set(int x, int y, int z, BlockState s) { int i = at(x, y, z); if (i >= 0) cells[i] = number(s); }
	void set(int x, int y, int z, Block b) { set(x, y, z, b.getDefaultState()); }
	BlockState get(int x, int y, int z) { int i = at(x, y, z); return i < 0 ? palette.get(0) : palette.get(cells[i]); }
	boolean air(int x, int y, int z) { int i = at(x, y, z); return i < 0 || cells[i] == 0; }
	/** Only where nothing is yet. */
	void add(int x, int y, int z, Block b) { if (air(x, y, z)) set(x, y, z, b); }
	void add(int x, int y, int z, BlockState b) { if (air(x, y, z)) set(x, y, z, b); }
	void box(int x0, int y0, int z0, int x1, int y1, int z1, Block b) { for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++) for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) set(x, y, z, b); }
	/** The highest solid thing in a column, or low - 1. */
	int top(int x, int z) { for (int y = high; y >= low; y--) if (!air(x, y, z)) return y; return low - 1; }

	/** The highest solid thing below a height. */
	int top2(int x, int z, int from) { for (int y = Math.min(high, from); y >= low; y--) if (!air(x, y, z)) return y; return low - 1; }

	Block pick(Block... b) { return b[rnd.nextInt(b.length)]; }

	// ------------------------------------------------------------------ shapes

	void ball(double cx, double cy, double cz, double a, double b, double c, Paint p) {
		for (int y = (int) Math.floor(cy - b); y <= cy + b; y++) for (int z = (int) Math.floor(cz - c); z <= cz + c; z++) for (int x = (int) Math.floor(cx - a); x <= cx + a; x++) {
			double d = sq((x - cx) / a) + sq((y - cy) / b) + sq((z - cz) / c);
			if (d <= 1) { Block k = p.at(x, y, z, d); if (k != null) set(x, y, z, k); }
		}
	}
	interface Paint { Block at(int x, int y, int z, double d); }
	static double sq(double v) { return v * v; }

	/** A thick line, getting thinner. */
	void beam(double x0, double y0, double z0, double x1, double y1, double z1, double r0, double r1, Paint p) {
		double len = Math.sqrt(sq(x1 - x0) + sq(y1 - y0) + sq(z1 - z0));
		int n = Math.max(1, (int) (len * 2));
		for (int i = 0; i <= n; i++) {
			double t = i / (double) n, q = Math.max(0.5, r0 + (r1 - r0) * t);
			ball(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, z0 + (z1 - z0) * t, q, q, q, p);
		}
	}

	void stairs(int x, int y, int z, Block b, Direction facing, boolean upside) { set(x, y, z, b.getDefaultState().with(StairsBlock.FACING, facing).with(StairsBlock.HALF, upside ? BlockHalf.TOP : BlockHalf.BOTTOM)); }
	/** The side of the four that points away from the middle. */
	static Direction out(double x, double z) { return Math.abs(x) > Math.abs(z) ? x > 0 ? Direction.EAST : Direction.WEST : z > 0 ? Direction.SOUTH : Direction.NORTH; }
	static BlockState leaves(Block b) { return b.getDefaultState().with(LeavesBlock.PERSISTENT, true); }
	static BlockState log(Block b, Direction.Axis a) { return b.getDefaultState().with(Properties.AXIS, a); }

	// ------------------------------------------------------------------ noise

	private static double hash(int x, int z, int s) { long n = x * 374761393L + z * 668265263L + s * 2147483647L; n = (n ^ (n >>> 13)) * 1274126177L; return ((n ^ (n >>> 16)) & 0xFFFFFF) / (double) 0xFFFFFF; }
	private static double smooth(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }
	static double noise(double x, double z, int s) {
		int xi = (int) Math.floor(x), zi = (int) Math.floor(z);
		double fx = smooth(x - xi), fz = smooth(z - zi), a = hash(xi, zi, s), b = hash(xi + 1, zi, s), c = hash(xi, zi + 1, s), d = hash(xi + 1, zi + 1, s);
		return a + (b - a) * fx + (c + (d - c) * fx - a - (b - a) * fx) * fz;
	}
	/** 0..1, several sizes on top of each other. */
	static double fbm(double x, double z, int s, int oct) { double v = 0, a = 0.5, sum = 0; for (int i = 0; i < oct; i++) { v += noise(x, z, s + i * 17) * a; sum += a; a *= 0.5; x *= 2.03; z *= 2.03; } return v / sum; }
	/** Sharp mountain ridges, 0..1. */
	static double ridge(double x, double z, int s, int oct) { double v = 0, a = 0.5, sum = 0; for (int i = 0; i < oct; i++) { double n = 1 - Math.abs(noise(x, z, s + i * 31) * 2 - 1); v += n * n * a; sum += a; a *= 0.5; x *= 2.1; z *= 2.1; } return v / sum; }
	static double step(double a, double b, double v) { double t = Math.max(0, Math.min(1, (v - a) / (b - a))); return t * t * (3 - 2 * t); }

	// ------------------------------------------------------------------ into the world

	private int done;
	/** Writes the next part; true when everything stands. */
	boolean write(ServerWorld wd, int looks) {
		BlockPos.Mutable p = new BlockPos.Mutable();
		int end = Math.min(cells.length, done + looks);
		for (; done < end; done++) {
			int x = done % w, z = done / w % w, y = done / w / w;
			put(wd, p.set(ox + x - r, oy + y + low, oz + z - r), palette.get(cells[done]));
		}
		return done >= cells.length;
	}
	void again() { done = 0; }
	float progress() { return done / (float) cells.length; }

	/** Back to how it was. */
	void heal(ServerWorld wd, BlockPos p) { int i = at(p.getX() - ox, p.getY() - oy, p.getZ() - oz); if (i >= 0) put(wd, p, palette.get(cells[i])); }

	private static void put(ServerWorld wd, BlockPos p, BlockState s) { if (wd.getBlockState(p) != s) wd.setBlockState(p, s, 2 | 816); }
}
