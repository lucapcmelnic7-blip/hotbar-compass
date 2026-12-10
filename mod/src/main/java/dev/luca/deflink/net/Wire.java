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

	public static final int PROTOCOL = 2;
	public static final int MAX_FRAME = 12 * 1024 * 1024; // screenshots fit

	public static void write(DataOutputStream out, JsonObject msg) throws IOException {
		byte[] b = msg.toString().getBytes(StandardCharsets.UTF_8);
		if (b.length > MAX_FRAME) throw new IOException("message too big");
		synchronized (out) {
			out.writeInt(b.length);
			out.write(b);
			out.flush();
		}
	}

	public static JsonObject read(DataInputStream in) throws IOException {
		int len = in.readInt();
		if (len < 0 || len > MAX_FRAME) throw new IOException("bad frame length " + len);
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
		return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
	}

	public static int num(JsonObject o, String k, int def) {
		try {
			return o.has(k) ? o.get(k).getAsInt() : def;
		} catch (Exception e) {
			return def;
		}
	}

	public static boolean isEof(Throwable t) {
		return t instanceof EOFException || t instanceof java.net.SocketException;
	}
}
