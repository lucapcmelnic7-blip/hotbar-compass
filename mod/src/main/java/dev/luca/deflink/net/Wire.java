package dev.luca.deflink.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Frames on the wire: 4-byte length + body. The first body byte says what it is:
 *   '{'  plain UTF-8 JSON
 *   1    binary (video etc.): kind(1) to(16) from(16) data
 *   2    JSON, deflated (used for anything over ~1.4 KB)
 *   3    one piece of a bigger frame: id(4) index(2) count(2) data
 */
public final class Wire {
	private Wire() {}

	/** Bumped when host and clients must update together (9: binary frames, resumable links, team docs). */
	public static final int PROTOCOL = 9;
	public static final int MAX_FRAME = 12 * 1024 * 1024; // screenshots fit
	/** Before someone has logged in they can't send anything big. */
	public static final int MAX_FRAME_UNAUTHED = 64 * 1024;
	/** Sent every few seconds both ways so a dead connection is noticed. */
	public static final String KEEPALIVE = "ka";

	public static byte[] encode(JsonObject msg) throws IOException {
		byte[] b = msg.toString().getBytes(StandardCharsets.UTF_8);
		if (b.length > MAX_FRAME) throw new IOException("message too big");
		return b.length > 1400 ? deflate(b) : b;
	}

	// ------------------------------------------------------------------ compression

	private static byte[] deflate(byte[] b) {
		java.util.zip.Deflater d = new java.util.zip.Deflater(java.util.zip.Deflater.BEST_SPEED, true);
		try {
			d.setInput(b);
			d.finish();
			java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(b.length / 3 + 64);
			o.write(2);
			byte[] buf = new byte[8192];
			while (!d.finished()) o.write(buf, 0, d.deflate(buf));
			return o.size() < b.length ? o.toByteArray() : b;
		} finally {
			d.end();
		}
	}

	private static byte[] inflate(byte[] b, int max) throws IOException {
		java.util.zip.Inflater i = new java.util.zip.Inflater(true);
		try {
			i.setInput(b, 1, b.length - 1);
			java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(Math.min(max, b.length * 4));
			byte[] buf = new byte[16384];
			while (!i.finished()) {
				int n = i.inflate(buf);
				if (n == 0 && (i.needsInput() || i.needsDictionary())) break;
				o.write(buf, 0, n);
				if (o.size() > max) throw new IOException("inflates too big"); // zip bomb
			}
			return o.toByteArray();
		} catch (java.util.zip.DataFormatException e) {
			throw new IOException("bad data", e);
		} finally {
			i.end();
		}
	}

	// ------------------------------------------------------------------ binary frames

	/** kinds of binary frame */
	public static final int BIN_VIDEO = 1, BIN_BLOB = 2;
	static final int BIN_HEAD = 34;
	public static final String EVERYONE = "0".repeat(32);

	/** A binary frame: who it's for (all zeros = everyone), who it's from (stamped by the host) and the raw data. */
	public static final class Bin {
		public final byte[] frame;
		public Bin(byte[] frame) { this.frame = frame; }
		public int kind() { return frame[1]; }
		public String to() { return java.util.HexFormat.of().formatHex(frame, 2, 18); }
		public String from() { return java.util.HexFormat.of().formatHex(frame, 18, 34); }
		public int size() { return frame.length - BIN_HEAD; }
		public byte[] data() { return java.util.Arrays.copyOfRange(frame, BIN_HEAD, frame.length); }
		/** The host fills in who really sent it. */
		void stamp(String uuid) { System.arraycopy(java.util.HexFormat.of().parseHex(uuid), 0, frame, 18, 16); }
	}

	public static byte[] bin(int kind, String to, byte[] data) { return bin(kind, to, data, data.length); }

	public static byte[] bin(int kind, String to, byte[] data, int len) {
		byte[] f = new byte[BIN_HEAD + len];
		f[0] = 1;
		f[1] = (byte) kind;
		if (to != null && to.length() == 32) System.arraycopy(java.util.HexFormat.of().parseHex(to), 0, f, 2, 16);
		System.arraycopy(data, 0, f, BIN_HEAD, len);
		return f;
	}

	// ------------------------------------------------------------------ pieces

	static final int PIECE = 24_000;

	/** Cuts a big frame into pieces, so small messages can slip in between and the line never looks dead. */
	static java.util.List<byte[]> split(byte[] frame, int id) {
		int n = (frame.length + PIECE - 1) / PIECE;
		java.util.List<byte[]> out = new java.util.ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			int from = i * PIECE, len = Math.min(PIECE, frame.length - from);
			java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(9 + len);
			b.put((byte) 3).putInt(id).putShort((short) i).putShort((short) n).put(frame, from, len);
			out.add(b.array());
		}
		return out;
	}

	/** Reads frames of one connection: puts pieces back together and unpacks. Returns a JsonObject or a {@link Bin}. */
	public static final class Reader {
		private final DataInputStream in;
		private final java.util.LinkedHashMap<Integer, byte[][]> parts = new java.util.LinkedHashMap<>();
		private long held;

		public Reader(DataInputStream in) { this.in = in; }

		public Object next(int max) throws IOException {
			while (true) {
				int len = in.readInt();
				if (len < 1 || len > max) throw new IOException("bad frame length " + len);
				byte[] b = new byte[len];
				in.readFully(b);
				Object o = open(b, max);
				if (o != null) return o;
			}
		}

		public JsonObject json(int max) throws IOException {
			while (true) if (next(max) instanceof JsonObject o) return o;
		}

		private Object open(byte[] b, int max) throws IOException {
			switch (b[0]) {
				case 1 -> { return b.length >= BIN_HEAD ? new Bin(b) : null; }
				case 3 -> {
					if (b.length < 10 || max < MAX_FRAME) return null; // nobody sends pieces before logging in
					java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(b, 1, 8);
					int id = bb.getInt(), i = bb.getShort() & 0xFFFF, n = bb.getShort() & 0xFFFF;
					if (n == 0 || i >= n || n > MAX_FRAME / PIECE + 1) return null;
					byte[][] p = parts.get(id);
					if (p == null) {
						// something that lost a piece on the way never completes: only keep the newest few
						while (parts.size() >= 8 || held > 3L * MAX_FRAME) drop(parts.keySet().iterator().next());
						parts.put(id, p = new byte[n][]);
					}
					if (p.length != n || p[i] != null) return null;
					p[i] = b;
					held += b.length;
					int total = 0;
					for (byte[] x : p) { if (x == null) return null; total += x.length - 9; }
					drop(id);
					if (total > max) throw new IOException("too big");
					byte[] all = new byte[total];
					int at = 0;
					for (byte[] x : p) { System.arraycopy(x, 9, all, at, x.length - 9); at += x.length - 9; }
					return all.length == 0 || all[0] == 3 ? null : open(all, max);
				}
				default -> { return parse(b, max); }
			}
		}

		private void drop(int id) {
			byte[][] p = parts.remove(id);
			if (p != null) for (byte[] x : p) if (x != null) held -= x.length;
		}
	}

	private static JsonObject parse(byte[] b, int max) throws IOException {
		if (b[0] == 2) b = inflate(b, max);
		try {
			return JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (Exception e) {
			throw new IOException("bad json", e);
		}
	}

	public static void write(DataOutputStream out, JsonObject msg) throws IOException {
		writeFrame(out, encode(msg));
	}

	public static void writeFrame(DataOutputStream out, byte[] b) throws IOException {
		synchronized (out) {
			out.writeInt(b.length);
			out.write(b);
			out.flush();
		}
	}

	public static JsonObject read(DataInputStream in) throws IOException {
		return read(in, MAX_FRAME);
	}

	/** One JSON frame (for short exchanges; a real session uses {@link Reader}). */
	public static JsonObject read(DataInputStream in, int max) throws IOException {
		return new Reader(in).json(max);
	}

	public static JsonObject msg(String type) {
		JsonObject o = new JsonObject();
		o.addProperty("t", type);
		return o;
	}

	public static String str(JsonObject o, String k, String def) {
		try {
			return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
		} catch (Exception e) {
			return def;
		}
	}

	public static int num(JsonObject o, String k, int def) {
		try {
			return o != null && o.has(k) ? o.get(k).getAsInt() : def;
		} catch (Exception e) {
			return def;
		}
	}

	public static long lng(JsonObject o, String k, long def) {
		try {
			return o != null && o.has(k) ? o.get(k).getAsLong() : def;
		} catch (Exception e) {
			return def;
		}
	}

	public static double dbl(JsonObject o, String k, double def) {
		try {
			return o != null && o.has(k) ? o.get(k).getAsDouble() : def;
		} catch (Exception e) {
			return def;
		}
	}

	public static boolean bool(JsonObject o, String k) {
		try {
			return o != null && o.has(k) && o.get(k).getAsBoolean();
		} catch (Exception e) {
			return false;
		}
	}

	public static boolean isEof(Throwable t) {
		return t instanceof EOFException || t instanceof java.net.SocketException || t instanceof java.net.SocketTimeoutException;
	}
}
