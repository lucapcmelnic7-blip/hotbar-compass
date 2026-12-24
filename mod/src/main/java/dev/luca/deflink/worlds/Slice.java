package dev.luca.deflink.worlds;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.registry.Registries;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** A box out of some world: its blocks, how bright it is there, and the colours of the sky. Small enough to send. */
public final class Slice {
	public static final int MAX_CELLS = 160_000, MAX_NAMES = 3000;

	/** Corner in its world, and size. */
	public int x, y, z, w, h, d;
	/** Block of every cell: index into states. 0 = air. */
	public short[] cells;
	/** sky << 4 | block. */
	public byte[] light;
	public final List<String> names = new ArrayList<>();
	public final List<BlockState> states = new ArrayList<>();
	public int sky = 0x78A7FF, fog = 0xC0D8FF, grass = 0x79C05A, leaf = 0x59AE30, water = 0x3F76E4;
	/** How much the sky lights right now, and how bright pitch dark is (Nether, End). 0..1 */
	public float day = 1, dim = 0;

	public Slice(int x, int y, int z, int w, int h, int d) {
		this.x = x; this.y = y; this.z = z; this.w = w; this.h = h; this.d = d;
		cells = new short[w * h * d];
		light = new byte[w * h * d];
		java.util.Arrays.fill(light, (byte) 0xF0);
		names.add("minecraft:air");
		states.add(Blocks.AIR.getDefaultState());
	}

	public int index(int bx, int by, int bz) {
		int i = bx - x, j = by - y, k = bz - z;
		return i < 0 || j < 0 || k < 0 || i >= w || j >= h || k >= d ? -1 : (j * d + k) * w + i;
	}

	/** Index of a block, added if it's new. */
	public int id(String name) {
		int i = names.indexOf(name);
		if (i >= 0) return i;
		if (names.size() >= MAX_NAMES) return 0;
		names.add(name);
		states.add(read(name));
		return names.size() - 1;
	}

	public Slice copy() {
		Slice s = new Slice(x, y, z, w, h, d);
		s.cells = cells.clone(); s.light = light.clone();
		s.names.clear(); s.names.addAll(names); s.states.clear(); s.states.addAll(states);
		s.sky = sky; s.fog = fog; s.grass = grass; s.leaf = leaf; s.water = water; s.day = day; s.dim = dim;
		return s;
	}

	public byte[] pack() {
		try {
			ByteArrayOutputStream b = new ByteArrayOutputStream();
			try (DataOutputStream o = new DataOutputStream(new DeflaterOutputStream(b, new Deflater(7), 16384))) {
				o.writeByte(1);
				for (int v : new int[]{x, y, z, w, h, d, sky, fog, grass, leaf, water}) o.writeInt(v);
				o.writeFloat(day); o.writeFloat(dim);
				o.writeShort(names.size());
				for (String n : names) o.writeUTF(n);
				// (high and low bytes apart: packs better)
				byte[] p = new byte[cells.length];
				for (int i = 0; i < p.length; i++) p[i] = (byte) (cells[i] >> 8);
				o.write(p);
				for (int i = 0; i < p.length; i++) p[i] = (byte) cells[i];
				o.write(p);
				o.write(light);
			}
			return b.toByteArray();
		} catch (Exception e) { throw new IllegalStateException(e); }
	}

	/** Null if it's broken. It comes from somebody else, so nothing in it is trusted. */
	public static Slice unpack(byte[] data) {
		try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(data)))) {
			if (in.readByte() != 1) return null;
			int[] v = new int[11];
			for (int i = 0; i < 11; i++) v[i] = in.readInt();
			if (v[3] < 1 || v[4] < 1 || v[5] < 1 || v[3] > 128 || v[4] > 128 || v[5] > 128 || v[3] * v[4] * v[5] > MAX_CELLS) return null;
			if (Math.abs(v[0]) > 30_000_000 || Math.abs(v[2]) > 30_000_000 || Math.abs(v[1]) > 5000) return null;
			Slice s = new Slice(v[0], v[1], v[2], v[3], v[4], v[5]);
			s.sky = v[6] & 0xFFFFFF; s.fog = v[7] & 0xFFFFFF; s.grass = v[8] & 0xFFFFFF; s.leaf = v[9] & 0xFFFFFF; s.water = v[10] & 0xFFFFFF;
			s.day = unit(in.readFloat()); s.dim = unit(in.readFloat());
			int n = in.readShort();
			if (n < 1 || n > MAX_NAMES) return null;
			for (int i = 0; i < n; i++) { String t = in.readUTF(); if (i > 0) { s.names.add(t); s.states.add(read(t)); } }
			byte[] a = new byte[s.cells.length], b = new byte[s.cells.length];
			in.readFully(a);
			in.readFully(b);
			for (int i = 0; i < a.length; i++) { int c = (a[i] & 255) << 8 | b[i] & 255; s.cells[i] = (short) (c < n ? c : 0); }
			in.readFully(s.light);
			return s;
		} catch (Exception e) {
			return null;
		}
	}

	/** "minecraft:chest[facing=north]" -> the block; something unknown (a mod I don't have) becomes stone. */
	static BlockState read(String t) {
		try { return BlockArgumentParser.block(Registries.BLOCK, t, false).blockState(); } catch (Exception e) { return Blocks.STONE.getDefaultState(); }
	}

	static float unit(float f) { return f >= 0 && f <= 1 ? f : 1; }
}
