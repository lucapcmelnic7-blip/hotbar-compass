package dev.luca.deflink.pvp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.util.SafeFiles;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Notes on players you fight: how dangerous, how they play, where they live. Kept on this PC, and shared with the team
 * unless you turn that off for someone.
 */
public final class Enemies {
	private Enemies() {}

	public static final String[] TAGS = {"Sword", "Axe", "Mace", "Crystals", "Bow", "Carts", "Trapper", "Runs away", "Teams up", "Thief", "Peaceful", "Truce"};

	/** id -> {name, uuid, lvl, tags, notes:[{t,by,time}], places:[{n,x,y,z,dim,srv}], seen:{time,srv}, edit, own}. */
	private static final Map<String, JsonObject> ALL = new LinkedHashMap<>();
	private static boolean loaded, dirty;
	private static long savedAt;

	/** The same for everybody, so notes of teammates on the same player come together. */
	public static String id(String name) {
		try {
			byte[] h = MessageDigest.getInstance("SHA-256").digest(("enemy:" + name.toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
			StringBuilder s = new StringBuilder();
			for (int i = 0; i < 8; i++) s.append(String.format("%02x", h[i]));
			return s.toString();
		} catch (Exception e) { throw new IllegalStateException(e); }
	}

	public static JsonObject get(String name) { load(); return ALL.get(id(name)); }

	public static List<JsonObject> all() {
		load();
		List<JsonObject> l = new ArrayList<>(ALL.values());
		l.sort((a, b) -> { int c = Wire.num(b, "lvl", 0) - Wire.num(a, "lvl", 0); return c != 0 ? c : Wire.str(a, "name", "").compareToIgnoreCase(Wire.str(b, "name", "")); });
		return l;
	}

	/** The notes on someone, made if there are none. */
	public static JsonObject open(String name, String uuid) {
		load();
		JsonObject o = ALL.get(id(name));
		if (o == null) {
			o = new JsonObject();
			o.addProperty("name", name);
			o.addProperty("lvl", 0);
			for (String k : new String[]{"tags", "notes", "places"}) o.add(k, new JsonArray());
			ALL.put(id(name), o);
		}
		if (!uuid.isEmpty()) o.addProperty("uuid", uuid);
		return o;
	}

	/** After every change by me. */
	public static void changed(JsonObject o) {
		o.addProperty("edit", Docs.now());
		dirty = true;
		if (!Wire.bool(o, "own") && TeamClient.get().isOnline()) Docs.put("enemy", id(Wire.str(o, "name", "")), forTeam(o));
	}

	private static JsonObject forTeam(JsonObject o) { JsonObject d = o.deepCopy(); d.remove("own"); d.remove("seen"); d.addProperty("who", Wire.str(o, "name", "")); d.remove("name"); return d; }

	public static void remove(JsonObject o) {
		String id = id(Wire.str(o, "name", ""));
		ALL.remove(id);
		dirty = true;
		if (!Wire.bool(o, "own") && Docs.get("enemy", id) != null) Docs.remove("enemy", id);
	}

	/** Only for me from now on: the team loses it. */
	public static void own(JsonObject o, boolean own) {
		String id = id(Wire.str(o, "name", ""));
		if (own) { o.addProperty("own", true); dirty = true; if (Docs.get("enemy", id) != null) Docs.remove("enemy", id); }
		else { o.remove("own"); changed(o); }
	}

	public static JsonArray list(JsonObject o, String k) { if (!o.has(k) || !o.get(k).isJsonArray()) o.add(k, new JsonArray()); return o.getAsJsonArray(k); }

	public static void note(JsonObject o, String text) {
		text = text.strip();
		if (text.isEmpty()) return;
		JsonObject n = new JsonObject();
		n.addProperty("t", text.length() > 140 ? text.substring(0, 140) : text);
		n.addProperty("by", TeamStore.get().myName());
		n.addProperty("time", Docs.now());
		JsonArray l = list(o, "notes");
		l.add(n);
		while (l.size() > 15) l.remove(0);
		changed(o);
	}

	public static void place(JsonObject o, String what) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null) return;
		JsonObject p = new JsonObject();
		p.addProperty("n", what.isBlank() ? "Base" : what.strip());
		p.addProperty("x", mc.player.getBlockX()); p.addProperty("y", mc.player.getBlockY()); p.addProperty("z", mc.player.getBlockZ());
		p.addProperty("dim", mc.world.getRegistryKey().getValue().toString()); p.addProperty("srv", StateSender.currentServer(mc));
		JsonArray l = list(o, "places");
		l.add(p);
		while (l.size() > 5) l.remove(0);
		changed(o);
	}

	public static boolean tag(JsonObject o, String t) { for (JsonElement e : list(o, "tags")) if (e.getAsString().equals(t)) return true; return false; }
	public static void flip(JsonObject o, String t) {
		JsonArray l = list(o, "tags"), n = new JsonArray();
		boolean had = false;
		for (JsonElement e : l) if (e.getAsString().equals(t)) had = true; else n.add(e);
		if (!had) n.add(t);
		o.add("tags", n);
		changed(o);
	}

	public static int color(int lvl) { return switch (lvl) { case 0 -> 0xFF8A8C92; case 1 -> 0xFF6FE08A; case 2 -> 0xFFD8E85A; case 3 -> 0xFFFFC24A; case 4 -> 0xFFFF8A3A; default -> 0xFFFF4A4A; }; }
	public static String word(int lvl) { return switch (lvl) { case 0 -> "not rated"; case 1 -> "harmless"; case 2 -> "easy"; case 3 -> "careful"; case 4 -> "dangerous"; default -> "very dangerous"; }; }

	// ------------------------------------------------------------------ with the team

	/** Everything the team has, after connecting; and what I wrote while offline goes to them. */
	public static void welcome() {
		load();
		for (Docs.Doc d : Docs.of("enemy")) received(d.id(), d.d());
		for (Map.Entry<String, JsonObject> e : ALL.entrySet()) {
			JsonObject o = e.getValue();
			// only notes made with a team before go along by themselves
			Docs.Doc d = Docs.get("enemy", e.getKey());
			if (!Wire.bool(o, "own") && d != null && Wire.lng(o, "edit", 0) > Wire.lng(d.d(), "edit", 0) + 2000) Docs.put("enemy", e.getKey(), forTeam(o));
		}
	}

	/** A teammate wrote something (d null = removed). */
	public static void received(String id, JsonObject d) {
		load();
		JsonObject cur = ALL.get(id);
		if (d == null) { if (cur != null && !Wire.bool(cur, "own")) { ALL.remove(id); dirty = true; } return; }
		String name = Wire.str(d, "who", "");
		if (!name.matches("[\\w.*]{1,32}") || !id(name).equals(id)) return;
		if (cur != null && (Wire.bool(cur, "own") || Wire.lng(cur, "edit", 0) >= Wire.lng(d, "edit", 0))) return;
		JsonObject o = new JsonObject();
		o.addProperty("name", name);
		if (Wire.str(d, "uuid", "").matches("[0-9a-f]{32}")) o.addProperty("uuid", Wire.str(d, "uuid", ""));
		o.addProperty("lvl", Math.max(0, Math.min(5, Wire.num(d, "lvl", 0))));
		o.addProperty("edit", Wire.lng(d, "edit", 0));
		JsonArray tags = new JsonArray(), notes = new JsonArray(), places = new JsonArray();
		if (d.has("tags") && d.get("tags").isJsonArray()) for (JsonElement e : d.getAsJsonArray("tags")) if (e.isJsonPrimitive() && List.of(TAGS).contains(e.getAsString())) tags.add(e.getAsString());
		if (d.has("notes") && d.get("notes").isJsonArray()) for (JsonElement e : d.getAsJsonArray("notes")) if (e.isJsonObject() && notes.size() < 15) {
			JsonObject n = new JsonObject();
			n.addProperty("t", clean(Wire.str(e.getAsJsonObject(), "t", ""), 140)); n.addProperty("by", clean(Wire.str(e.getAsJsonObject(), "by", ""), 20)); n.addProperty("time", Wire.lng(e.getAsJsonObject(), "time", 0));
			notes.add(n);
		}
		if (d.has("places") && d.get("places").isJsonArray()) for (JsonElement e : d.getAsJsonArray("places")) if (e.isJsonObject() && places.size() < 5) {
			JsonObject p = e.getAsJsonObject(), n = new JsonObject();
			n.addProperty("n", clean(Wire.str(p, "n", "Base"), 24));
			for (String k : new String[]{"x", "y", "z"}) n.addProperty(k, Wire.num(p, k, 0));
			n.addProperty("dim", clean(Wire.str(p, "dim", ""), 100)); n.addProperty("srv", clean(Wire.str(p, "srv", ""), 100));
			places.add(n);
		}
		o.add("tags", tags); o.add("notes", notes); o.add("places", places);
		if (cur != null && cur.has("seen")) o.add("seen", cur.get("seen"));
		ALL.put(id, o);
		dirty = true;
	}

	private static String clean(String s, int max) { s = s.replaceAll("[\\p{Cntrl}§]", ""); return s.length() > max ? s.substring(0, max) : s; }

	// ------------------------------------------------------------------ seeing them

	private static final Map<String, Long> WARNED = new HashMap<>();

	public static void tick(MinecraftClient mc) {
		load();
		long now = System.currentTimeMillis();
		if (dirty && now - savedAt > 2000) { savedAt = now; dirty = false; save(); }
		if (ALL.isEmpty() || mc.world == null || mc.player == null || mc.world.getTime() % 20 != 0) return;
		for (PlayerEntity p : mc.world.getPlayers()) {
			// only someone you can really see
			if (p == mc.player || p.isInvisible() || p.isSneaking() || p.squaredDistanceTo(mc.player) > 48 * 48 || !mc.player.canSee(p)) continue;
			String name = p.getName().getString();
			JsonObject o = ALL.get(id(name));
			if (o == null) continue;
			long before = o.has("seen") ? Wire.lng(o.getAsJsonObject("seen"), "time", 0) : 0;
			if (now - before > 60_000) {
				JsonObject s = new JsonObject();
				s.addProperty("time", now); s.addProperty("srv", StateSender.currentServer(mc));
				o.add("seen", s);
				dirty = true;
			}
			if (!Config.get().enemyWarn || Fights.recording() || now - WARNED.getOrDefault(name, 0L) < 600_000) continue;
			int lvl = Wire.num(o, "lvl", 0);
			JsonArray t = list(o, "tags"), n = list(o, "notes");
			if (lvl < 3 && t.isEmpty() && n.isEmpty()) continue;
			WARNED.put(name, now);
			StringBuilder sub = new StringBuilder();
			for (JsonElement e : t) sub.append(sub.isEmpty() ? "" : ", ").append(e.getAsString());
			if (sub.isEmpty() && !n.isEmpty()) sub.append(Wire.str(n.get(n.size() - 1).getAsJsonObject(), "t", ""));
			TeamStore.get().toast(name + (lvl > 0 ? ": " + word(lvl) : ""), sub.length() > 60 ? sub.substring(0, 58) + "…" : sub.toString(), "minecraft:writable_book", color(lvl), null);
		}
	}

	// ------------------------------------------------------------------ on this PC

	private static Path file() { return Config.dataDir().resolve("enemies.json"); }

	private static void load() {
		if (loaded) return;
		loaded = true;
		try {
			if (Files.exists(file())) for (var e : JsonParser.parseString(Files.readString(file())).getAsJsonObject().entrySet()) if (e.getValue().isJsonObject()) ALL.put(e.getKey(), e.getValue().getAsJsonObject());
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Player notes couldn't be read", e);
			SafeFiles.quarantine(file());
		}
	}

	private static void save() {
		JsonObject o = new JsonObject();
		ALL.forEach((k, v) -> o.add(k, v.deepCopy()));
		StandIn.background(() -> { try { SafeFiles.writeString(file(), o.toString()); } catch (Exception e) { DeflinkClient.LOGGER.warn("Player notes couldn't be saved", e); } });
	}

	/** The game closes. */
	public static void flush() { if (loaded && dirty) { dirty = false; JsonObject o = new JsonObject(); ALL.forEach(o::add); try { SafeFiles.writeString(file(), o.toString()); } catch (Exception ignored) {} } }
}
