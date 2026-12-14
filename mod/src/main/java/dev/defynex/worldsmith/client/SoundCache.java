package dev.defynex.worldsmith.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.defynex.worldsmith.Worldsmith;
import dev.defynex.worldsmith.net.Net;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

/** Downloads the server's sounds once and keeps them in config/worldsmith/cache, keyed by content hash. */
public final class SoundCache {
	private SoundCache() {}

	private static final Map<String, String> nameToHash = new LinkedHashMap<>();
	private static final Map<String, byte[][]> partial = new HashMap<>();
	private static final Set<String> requested = new HashSet<>();

	static Path dir() { return FabricLoader.getInstance().getConfigDir().resolve("worldsmith").resolve("cache"); }

	public static List<String> names() { return new ArrayList<>(nameToHash.keySet()); }

	public static void list(String json) {
		nameToHash.clear();
		try {
			JsonArray a = JsonParser.parseString(json).getAsJsonArray();
			for (JsonElement e : a) {
				JsonObject o = e.getAsJsonObject();
				String hash = o.get("hash").getAsString();
				if (!hash.matches("[0-9a-f]{40}")) continue;
				nameToHash.put(o.get("name").getAsString(), hash);
			}
		} catch (Exception e) {
			Worldsmith.LOGGER.warn("Bad sound list", e);
		}
	}

	/** The cached file for a sound name, or null if it is not downloaded yet. */
	public static Path file(String name) {
		String h = nameToHash.get(name);
		if (h == null) return null;
		Path f = dir().resolve(h + ".ogg");
		return Files.exists(f) ? f : null;
	}

	public static void want(String name) {
		String h = nameToHash.get(name);
		if (h == null || !requested.add(h)) return;
		if (ClientPlayNetworking.canSend(Net.SoundRequest.ID)) ClientPlayNetworking.send(new Net.SoundRequest(h));
	}

	public static void chunk(Net.SoundChunk c) {
		if (!c.hash().matches("[0-9a-f]{40}") || c.total() <= 0 || c.total() > 2000 || c.index() < 0 || c.index() >= c.total()) return;
		byte[][] parts = partial.computeIfAbsent(c.hash(), k -> new byte[c.total()][]);
		if (parts.length != c.total()) return;
		parts[c.index()] = c.data();
		for (byte[] p : parts) if (p == null) return;
		partial.remove(c.hash());
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			for (byte[] p : parts) out.write(p);
			byte[] all = out.toByteArray();
			StringBuilder sb = new StringBuilder();
			for (byte b : MessageDigest.getInstance("SHA-1").digest(all)) sb.append(String.format("%02x", b));
			if (!sb.toString().equals(c.hash())) { Worldsmith.LOGGER.warn("Sound download corrupted, ignoring"); requested.remove(c.hash()); return; }
			Files.createDirectories(dir());
			Files.write(dir().resolve(c.hash() + ".ogg"), all);
		} catch (Exception e) {
			Worldsmith.LOGGER.warn("Could not store a downloaded sound", e);
		}
	}

	public static void clearSession() {
		partial.clear();
		requested.clear();
	}
}
