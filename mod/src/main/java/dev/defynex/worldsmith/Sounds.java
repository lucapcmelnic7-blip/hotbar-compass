package dev.defynex.worldsmith;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.defynex.worldsmith.net.Net;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Stream;

/**
 * The server's sound folder (world/worldsmith/sounds). Every .ogg there is offered to clients, which download
 * it once and cache it. Names are used in the editor's music picker.
 */
public final class Sounds {
	private Sounds() {}

	public record Entry(String name, String hash, long size, Path path) {}

	private static final Map<String, Entry> byHash = new LinkedHashMap<>();
	private static final int CHUNK = 30_000;
	private static final long MAX_FILE = 25L * 1024 * 1024;
	/** Pending uploads to each player: queue of {hash, nextIndex}. */
	private static final Map<UUID, Deque<int[]>> sending = new HashMap<>();
	private static final Map<UUID, Deque<String>> sendingHash = new HashMap<>();
	private static final Map<String, byte[]> loaded = new HashMap<>();

	public static Path dir(MinecraftServer s) {
		return s.getSavePath(WorldSavePath.ROOT).resolve("worldsmith").resolve("sounds");
	}

	public static void scan(MinecraftServer s) {
		byHash.clear();
		loaded.clear();
		Path d = dir(s);
		try {
			Files.createDirectories(d);
			try (Stream<Path> files = Files.list(d)) {
				for (Path f : (Iterable<Path>) files.sorted()::iterator) {
					String n = f.getFileName().toString();
					if (!n.toLowerCase(Locale.ROOT).endsWith(".ogg") || !Files.isRegularFile(f)) continue;
					long size = Files.size(f);
					if (size > MAX_FILE) { Worldsmith.LOGGER.warn("Sound {} is over 25 MB, skipped", n); continue; }
					String hash = sha1(Files.readAllBytes(f));
					byHash.put(hash, new Entry(n.substring(0, n.length() - 4), hash, size, f));
				}
			}
		} catch (Exception e) {
			Worldsmith.LOGGER.error("Could not read the sounds folder", e);
		}
		Worldsmith.LOGGER.info("Worldsmith: {} sounds in {}", byHash.size(), d);
	}

	public static Collection<Entry> all() { return byHash.values(); }

	public static String json() {
		JsonArray a = new JsonArray();
		for (Entry e : byHash.values()) {
			JsonObject o = new JsonObject();
			o.addProperty("name", e.name());
			o.addProperty("hash", e.hash());
			o.addProperty("size", e.size());
			a.add(o);
		}
		return a.toString();
	}

	public static void announce(ServerPlayerEntity p) {
		Net.send(p, new Net.SoundList(json()));
	}

	public static void request(ServerPlayerEntity p, String hash) {
		Entry e = byHash.get(hash);
		if (e == null) return;
		Deque<String> q = sendingHash.computeIfAbsent(p.getUuid(), k -> new ArrayDeque<>());
		if (!q.contains(hash)) {
			q.add(hash);
			sending.computeIfAbsent(p.getUuid(), k -> new ArrayDeque<>()).add(new int[]{0});
		}
	}

	/** Sends a few pieces per tick so big files never stall the connection. */
	public static void tick(MinecraftServer s) {
		for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList()) {
			Deque<String> hq = sendingHash.get(p.getUuid());
			Deque<int[]> iq = sending.get(p.getUuid());
			if (hq == null || hq.isEmpty()) continue;
			Entry e = byHash.get(hq.peek());
			if (e == null) { hq.poll(); iq.poll(); continue; }
			try {
				byte[] all = loaded.computeIfAbsent(e.hash(), h -> { try { return Files.readAllBytes(e.path()); } catch (Exception x) { return new byte[0]; } });
				int total = (all.length + CHUNK - 1) / CHUNK;
				int[] idx = iq.peek();
				for (int n = 0; n < 4 && idx[0] < total; n++, idx[0]++) {
					int from = idx[0] * CHUNK;
					Net.send(p, new Net.SoundChunk(e.hash(), idx[0], total, Arrays.copyOfRange(all, from, Math.min(all.length, from + CHUNK))));
				}
				if (idx[0] >= total) {
					hq.poll();
					iq.poll();
					boolean stillNeeded = sendingHash.values().stream().anyMatch(q -> q.contains(e.hash()));
					if (!stillNeeded) loaded.remove(e.hash());
				}
			} catch (Exception ex) {
				Worldsmith.LOGGER.warn("Could not send sound {}", e.name(), ex);
				hq.poll();
				iq.poll();
			}
		}
	}

	public static void forget(UUID u) {
		sending.remove(u);
		sendingHash.remove(u);
	}

	static String sha1(byte[] b) throws Exception {
		byte[] d = MessageDigest.getInstance("SHA-1").digest(b);
		StringBuilder sb = new StringBuilder();
		for (byte x : d) sb.append(String.format("%02x", x));
		return sb.toString();
	}
}
