package dev.luca.deflink.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Frames on the wire: 4-byte length + UTF-8 JSON. */
public final class Wire {
	private Wire() {}

	/** Bumped when host and clients must update together (5: screen share, remote control, chess fix). */
	public static final int PROTOCOL = 5;
	public static final int MAX_FRAME = 12 * 1024 * 1024; // screenshots fit
	/** Before someone has logged in they can't send anything big. */
	public static final int MAX_FRAME_UNAUTHED = 64 * 1024;
	/** Sent every few seconds both ways so a dead connection is noticed. */
	public static final String KEEPALIVE = "ka";

	public static byte[] encode(JsonObject msg) throws IOException {
		byte[] b = msg.toString().getBytes(StandardCharsets.UTF_8);
		if (b.length > MAX_FRAME) throw new IOException("message too big");
		return b;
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

	public static JsonObject read(DataInputStream in, int max) throws IOException {
		int len = in.readInt();
		if (len < 0 || len > max) throw new IOException("bad frame length " + len);
		byte[] b = new byte[len];
		in.readFully(b);
		try {
			return JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (Exception e) {
			throw new IOException("bad json", e);
		}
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
