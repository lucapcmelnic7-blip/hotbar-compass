package dev.luca.deflink.team;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Things the whole team shares and the host keeps: projects, polls, voice notes, photos and awards, plus their files
 * (sound, pictures). Game thread only.
 */
public final class Docs {
	private Docs() {}

	/** One shared thing. */
	public record Doc(String id, JsonObject d) {
		public String by() { return Wire.str(d, "by", ""); }
		public String name() { return Wire.str(d, "name", "?"); }
		public long time() { return Wire.lng(d, "time", 0); }
	}

	private static final Map<String, Map<String, JsonObject>> ALL = new HashMap<>();
	private static JsonObject week = new JsonObject();
	/** The host's clock minus mine, so times mean the same for everyone. */
	private static long clock;
	/** Goes up with every change, so screens can tell when to rebuild. */
	public static int version;

	private static Map<String, JsonObject> kind(String k) { return ALL.computeIfAbsent(k, x -> new LinkedHashMap<>()); }

	static void reset() {
		ALL.clear();
		week = new JsonObject();
		clock = 0;
		WAITING.clear();
		Boards.reset();
		dev.luca.deflink.worlds.Windows.reset();
		COUNTS.clear();
		version++;
	}

	static void welcome(JsonObject m) {
		ALL.clear();
		if (m.has("docs") && m.get("docs").isJsonObject()) for (Map.Entry<String, JsonElement> k : m.getAsJsonObject("docs").entrySet())
			if (k.getValue().isJsonObject()) for (Map.Entry<String, JsonElement> e : k.getValue().getAsJsonObject().entrySet())
				if (e.getValue().isJsonObject()) kind(k.getKey()).put(e.getKey(), e.getValue().getAsJsonObject());
		if (m.has("week") && m.get("week").isJsonObject()) week = m.getAsJsonObject("week");
		if (m.has("clock")) clock = Wire.lng(m, "clock", 0) - System.currentTimeMillis();
		dev.luca.deflink.pvp.Enemies.welcome();
		WAITING.clear();
		version++;
	}

	static void received(JsonObject m) {
		String k = Wire.str(m, "kind", ""), id = Wire.str(m, "id", "");
		version++;
		if (k.equals("enemy")) dev.luca.deflink.pvp.Enemies.received(id, m.has("doc") ? m.getAsJsonObject("doc") : null);
		if (!m.has("doc")) { kind(k).remove(id); return; }
		JsonObject d = m.getAsJsonObject("doc");
		kind(k).put(id, d);
		if (!Wire.bool(m, "new")) return;
		if (Quiet.now() && !k.equals("poll") && !k.equals("award")) return;
		Doc doc = new Doc(id, d);
		boolean mine = doc.by().equals(TeamStore.get().myUuid());
		TeamStore ts = TeamStore.get();
		switch (k) {
			case "poll" -> { if (!mine) Polls.arrived(doc); }
			case "note" -> { if (!mine) ts.toast(doc.name() + " left a voice note", VoiceNotes.where(doc), "minecraft:goat_horn", 0xFF7FD4FF, null); }
			case "photo" -> { if (!mine) ts.toast(doc.name() + " added a photo", Wire.str(d, "title", "Photo album"), "minecraft:painting", 0xFFFFD37F, null); }
			case "project" -> { if (!mine) ts.toast("New project: " + Wire.str(d, "title", ""), "by " + doc.name(), "minecraft:beacon", 0xFF8FE388, null); }
			case "fight" -> { if (!mine) ts.toast(doc.name() + " shared a fight", Wire.str(d, "title", ""), "minecraft:iron_sword", 0xFFFFD24A, null); }
			case "award" -> Awards.arrived(doc);
			case "window" -> dev.luca.deflink.worlds.Windows.arrived(doc);
			default -> {}
		}
	}

	/** Newest first. */
	public static List<Doc> of(String kind) {
		List<Doc> l = new ArrayList<>();
		for (Map.Entry<String, JsonObject> e : kind(kind).entrySet()) l.add(new Doc(e.getKey(), e.getValue()));
		l.sort(Collections.reverseOrder(java.util.Comparator.comparingLong(Doc::time)));
		return l;
	}

	public static Doc get(String kind, String id) {
		JsonObject d = kind(kind).get(id);
		return d == null ? null : new Doc(id, d);
	}

	public static boolean mayRemove(String kind, Doc d) {
		return kind.equals("note") || kind.equals("project") || kind.equals("enemy") || d.by().equals(TeamStore.get().myUuid()) || TeamStore.get().isAdmin();
	}

	public static JsonObject week() { return week; }
	static void weekArrived(JsonObject m) { if (m.has("week") && m.get("week").isJsonObject()) week = m.getAsJsonObject("week"); }

	/** Send what I counted so far and get the newest standings. */
	public static void refreshWeek() { countsAt = 0; COUNTS.merge("msgs", 0, Integer::sum); tick(); }
	/** The host's time now. */
	public static long now() { return System.currentTimeMillis() + clock; }
	/** A time from the host, on my clock. */
	public static long mine(long hostTime) { return hostTime - clock; }

	public static String newId() { return String.format("%016x", new java.security.SecureRandom().nextLong()); }

	private static void op(String kind, String id, String op, String key, JsonElement v) {
		JsonObject m = Wire.msg("doc");
		m.addProperty("kind", kind);
		m.addProperty("id", id);
		m.addProperty("op", op);
		if (key != null) m.add(key, v);
		TeamClient.get().send(m);
	}

	public static void put(String kind, String id, JsonObject doc) { op(kind, id, "put", "doc", doc); }
	public static void remove(String kind, String id) {
		op(kind, id, "remove", null, null);
		try { Files.deleteIfExists(cache(id)); } catch (Exception ignored) {}
	}
	public static void vote(String id, int opt) { op("poll", id, "vote", "opt", new com.google.gson.JsonPrimitive(opt)); }
	public static void heard(String id) { op("note", id, "heard", null, null); }

	// ------------------------------------------------------------------ files

	private static final Map<String, List<Consumer<byte[]>>> WAITING = new HashMap<>();
	private static final Map<String, Long> ASKED = new HashMap<>();

	private static Path cache(String id) { return Config.dataDir().resolve("files").resolve(id); }

	/** Store a file with the team (and keep it here too). */
	public static void putFile(String id, byte[] data) {
		StandIn.background(() -> {
			try { dev.luca.deflink.util.SafeFiles.write(cache(id), data); } catch (Exception ignored) {}
			JsonObject m = Wire.msg("blob_put");
			m.addProperty("id", id);
			m.addProperty("data", Base64.getEncoder().encodeToString(data));
			TeamClient.get().sendBulk(m);
		});
	}

	/** Get a file: from this PC if it's here, else from the host. then(null) = nobody has it. Called on the game thread. */
	public static void file(String id, Consumer<byte[]> then) {
		if (!id.matches("[0-9a-f]{16}")) return;
		List<Consumer<byte[]>> l = WAITING.get(id);
		long now = System.currentTimeMillis();
		if (l != null) {
			l.add(then);
			if (now - ASKED.getOrDefault(id, 0L) < 20_000) return;
		} else {
			l = new ArrayList<>();
			l.add(then);
			WAITING.put(id, l);
		}
		ASKED.put(id, now);
		StandIn.background(() -> {
			byte[] d = null;
			try { if (Files.exists(cache(id))) d = Files.readAllBytes(cache(id)); } catch (Exception ignored) {}
			if (d != null) { done(id, d); return; }
			JsonObject m = Wire.msg("blob_get");
			m.addProperty("id", id);
			TeamClient.get().send(m);
		});
	}

	static void fileArrived(JsonObject m) {
		String id = Wire.str(m, "id", ""), b64 = Wire.str(m, "data", "");
		StandIn.background(() -> {
			byte[] d = null;
			try {
				if (!b64.isEmpty()) {
					d = Base64.getDecoder().decode(b64);
					dev.luca.deflink.util.SafeFiles.write(cache(id), d);
				}
			} catch (Exception ignored) {}
			done(id, d);
		});
	}

	private static void done(String id, byte[] d) {
		MinecraftClient.getInstance().execute(() -> {
			List<Consumer<byte[]>> l = WAITING.remove(id);
			if (l != null) for (Consumer<byte[]> c : l) c.accept(d);
		});
	}

	// ------------------------------------------------------------------ counting for the weekly awards

	private static final Map<String, Integer> COUNTS = new HashMap<>();
	private static long countsAt;

	public static void count(String what, int n) {
		if (n > 0 && Config.get().shareStats) COUNTS.merge(what, n, Integer::sum);
	}

	static void tick() {
		long now = System.currentTimeMillis();
		if (now - countsAt < 30_000 || COUNTS.isEmpty() || !TeamClient.get().isOnline()) return;
		countsAt = now;
		JsonObject n = new JsonObject();
		COUNTS.forEach(n::addProperty);
		COUNTS.clear();
		JsonObject m = Wire.msg("count");
		m.add("n", n);
		TeamClient.get().send(m);
	}
}
