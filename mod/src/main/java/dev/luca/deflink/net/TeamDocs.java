package dev.luca.deflink.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.util.SafeFiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The host's side of everything a team keeps besides chat: projects, polls and events, voice notes left in the world,
 * the photo album and the weekly awards. Each thing is one small JSON "doc" with a kind and an id; the sound of a note
 * or the picture of a photo is a "blob" file with the same id.
 *
 * Runs only on the host thread.
 */
final class TeamDocs {
	/** kind -> most docs kept (oldest go first) */
	private static final Map<String, Integer> KINDS = Map.of("project", 60, "poll", 80, "note", 300, "photo", 600, "award", 104, "fight", 80, "enemy", 200, "sticker", 120, "window", 60);
	private static final Set<String> COUNTERS = Set.of("kills", "deaths", "pops", "lava", "msgs", "deposited", "placed", "mined", "dist", "mins");
	private static final int MAX_DOC = 8_000, MAX_BLOB = 2_500_000;
	private static final long MAX_BLOBS = 600L * 1024 * 1024;

	private final HostServer host;

	TeamDocs(HostServer host) { this.host = host; }

	private JsonObject kind(String k) {
		JsonObject docs = host.data().docs;
		if (!docs.has(k) || !docs.get(k).isJsonObject()) docs.add(k, new JsonObject());
		return docs.getAsJsonObject(k);
	}

	static boolean validId(String id) { return id.matches("[0-9a-f]{16}"); }

	static Path blob(Path teamDir, String id) { return teamDir.resolve("blobs").resolve(id); }

	private Path dir() { return host.isBackupMode() ? HostServer.replicaDir() : HostServer.teamDir(); }

	void handle(String from, HostServer.Member me, JsonObject m, Consumer<JsonObject> reply) {
		switch (Wire.str(m, "t", "")) {
			case "doc" -> doc(from, me, m);
			case "count" -> {
				if (!m.has("n") || !m.get("n").isJsonObject()) return;
				for (Map.Entry<String, JsonElement> e : m.getAsJsonObject("n").entrySet()) {
					// kills, deaths and pops are counted from their own events
					if (e.getKey().matches("kills|deaths|pops")) continue;
					try { count(from, e.getKey(), Math.max(0, Math.min(100_000, e.getValue().getAsInt()))); } catch (Exception ignored) {}
				}
				JsonObject r = Wire.msg("week"); // how the race for this week's titles stands
				r.add("week", host.data().week.deepCopy());
				reply.accept(r);
			}
			case "blob_put" -> {
				String id = Wire.str(m, "id", "");
				if (!validId(id)) return;
				Path f = blob(dir(), id);
				if (Files.exists(f)) return; // never replaced
				try {
					byte[] d = Base64.getDecoder().decode(Wire.str(m, "data", ""));
					if (d.length == 0 || d.length > MAX_BLOB || used() + d.length > MAX_BLOBS) return;
					SafeFiles.write(f, d);
				} catch (Exception e) {
					DeflinkClient.LOGGER.debug("Bad team file", e);
				}
			}
			case "blob_get" -> {
				String id = Wire.str(m, "id", "");
				if (!validId(id)) return;
				JsonObject r = Wire.msg("blob");
				r.addProperty("id", id);
				try {
					Path f = blob(dir(), id);
					if (Files.exists(f)) r.addProperty("data", Base64.getEncoder().encodeToString(Files.readAllBytes(f)));
				} catch (Exception ignored) {}
				reply.accept(r); // without data = the host doesn't have it
			}
			default -> {}
		}
	}

	private long used() {
		Path d = dir().resolve("blobs");
		if (!Files.isDirectory(d)) return 0;
		try (var l = Files.list(d)) {
			return l.mapToLong(p -> { try { return Files.size(p); } catch (Exception e) { return 0; } }).sum();
		} catch (Exception e) {
			return 0;
		}
	}

	// ------------------------------------------------------------------ docs

	private void doc(String from, HostServer.Member me, JsonObject m) {
		String kind = Wire.str(m, "kind", ""), id = Wire.str(m, "id", ""), op = Wire.str(m, "op", "put");
		if (!KINDS.containsKey(kind) || !validId(id) || kind.equals("award")) return;
		JsonObject all = kind(kind);
		JsonObject cur = all.has(id) && all.get(id).isJsonObject() ? all.getAsJsonObject(id) : null;
		boolean mayManage = cur == null || from.equals(Wire.str(cur, "by", "")) || me.role != HostServer.Role.MEMBER;
		switch (op) {
			case "put" -> {
				if (!m.has("doc") || !m.get("doc").isJsonObject()) return;
				JsonObject d = m.getAsJsonObject("doc").deepCopy();
				if (d.toString().length() > MAX_DOC) return;
				// projects and notes on enemies are everyone's; the rest can only be changed by who made it (or an admin)
				if (cur != null && !kind.equals("project") && !kind.equals("enemy") && !mayManage) return;
				// who made it, when, the votes and who heard it aren't up to the sender
				d.addProperty("by", cur == null ? from : Wire.str(cur, "by", from));
				d.addProperty("name", cur == null ? me.name : Wire.str(cur, "name", me.name));
				d.addProperty("time", cur == null ? System.currentTimeMillis() : Wire.lng(cur, "time", 0));
				for (String k : new String[]{"votes", "heard"}) {
					d.remove(k);
					if (cur != null && cur.has(k)) d.add(k, cur.get(k));
				}
				if (kind.equals("window") && cur != null && !Wire.str(cur, "snap", "").equals(Wire.str(d, "snap", ""))) drop(Wire.str(cur, "snap", ""));
				all.add(id, d);
				while (all.size() > KINDS.get(kind)) {
					String oldest = null;
					long t = Long.MAX_VALUE;
					for (Map.Entry<String, JsonElement> e : all.entrySet()) {
						long tt = Wire.lng(e.getValue().getAsJsonObject(), "time", 0);
						if (tt < t) { t = tt; oldest = e.getKey(); }
					}
					remove(kind, all, oldest);
				}
				tell(kind, id, all.getAsJsonObject(id), cur == null);
			}
			case "remove" -> {
				// notes stay "until someone deletes them", so anyone can; projects too
				if (cur == null || !(mayManage || kind.equals("note") || kind.equals("project") || kind.equals("enemy"))) return;
				remove(kind, all, id);
			}
			case "vote" -> {
				if (cur == null || !kind.equals("poll") || Wire.bool(cur, "closed")) return;
				int opt = Wire.num(m, "opt", -1);
				int n = cur.has("opts") && cur.get("opts").isJsonArray() ? cur.getAsJsonArray("opts").size() : 0;
				if (opt < -1 || opt >= n) return;
				JsonObject v = cur.has("votes") ? cur.getAsJsonObject("votes") : new JsonObject();
				if (opt < 0) v.remove(from); else v.addProperty(from, opt);
				cur.add("votes", v);
				tell(kind, id, cur, false);
			}
			case "heard" -> {
				if (cur == null || !kind.equals("note")) return;
				JsonObject h = cur.has("heard") ? cur.getAsJsonObject("heard") : new JsonObject();
				if (h.has(from)) return;
				h.addProperty(from, true);
				cur.add("heard", h);
				tell(kind, id, cur, false);
			}
			default -> {}
		}
	}

	private void remove(String kind, JsonObject all, String id) {
		JsonElement was = id == null ? null : all.remove(id);
		if (was == null) return;
		dropBlob(id);
		if (kind.equals("window")) drop(Wire.str(was.getAsJsonObject(), "snap", "")); // the picture of the place goes with it
		tell(kind, id, null, false);
		if (kind.equals("poll")) host.ops().pollCardGone(id);
	}

	/** The poll's card in the chat was deleted. */
	void pollGone(String id) {
		JsonObject all = kind("poll");
		if (validId(id) && all.remove(id) != null) tell("poll", id, null, false);
	}

	private void drop(String blob) {
		// a moment later: somebody may be fetching it right now, and the old one is worthless anyway
		if (validId(blob)) try { Files.deleteIfExists(blob(dir(), blob)); } catch (Exception ignored) {}
	}

	/** Deletes a file nothing uses any more. */
	void dropBlob(String id) {
		if (!validId(id) || host.ops().usesBlob(id)) return;
		for (Map.Entry<String, JsonElement> k : host.data().docs.entrySet()) if (k.getValue().isJsonObject() && k.getValue().getAsJsonObject().has(id)) return;
		try { Files.deleteIfExists(blob(dir(), id)); } catch (Exception ignored) {}
	}

	private void tell(String kind, String id, JsonObject doc, boolean fresh) {
		host.touched();
		JsonObject m = Wire.msg("doc");
		m.addProperty("kind", kind);
		m.addProperty("id", id);
		if (doc != null) m.add("doc", doc.deepCopy());
		if (fresh) m.addProperty("new", true);
		host.tellAll(m);
	}

	/** What a stand-in host collected while we were away. */
	void merge(JsonObject theirs) {
		for (String kind : KINDS.keySet()) {
			if (!theirs.has(kind) || !theirs.get(kind).isJsonObject()) continue;
			JsonObject all = kind(kind);
			for (Map.Entry<String, JsonElement> e : theirs.getAsJsonObject(kind).entrySet()) {
				if (!validId(e.getKey()) || !e.getValue().isJsonObject() || e.getValue().toString().length() > MAX_DOC * 2) continue;
				JsonObject in = e.getValue().getAsJsonObject();
				if (!all.has(e.getKey())) {
					if (all.size() < KINDS.get(kind)) { all.add(e.getKey(), in); tell(kind, e.getKey(), in, false); }
				} else {
					// same thing on both sides: keep ours, add their votes and "heard"
					JsonObject cur = all.getAsJsonObject(e.getKey());
					boolean changed = false;
					for (String k : new String[]{"votes", "heard"}) {
						if (!in.has(k) || !in.get(k).isJsonObject()) continue;
						JsonObject mine = cur.has(k) ? cur.getAsJsonObject(k) : new JsonObject();
						for (Map.Entry<String, JsonElement> v : in.getAsJsonObject(k).entrySet()) if (!mine.has(v.getKey())) { mine.add(v.getKey(), v.getValue()); changed = true; }
						cur.add(k, mine);
					}
					if (changed) tell(kind, e.getKey(), cur, false);
				}
			}
		}
	}

	// ------------------------------------------------------------------ weekly awards

	void count(String uuid, String what, int n) {
		if (!COUNTERS.contains(what) || n <= 0) return;
		JsonObject w = week(System.currentTimeMillis());
		JsonObject who = w.getAsJsonObject("who");
		JsonObject c = who.has(uuid) ? who.getAsJsonObject(uuid) : new JsonObject();
		c.addProperty(what, Math.min(1_000_000_000L, Wire.lng(c, what, 0) + n));
		who.add(uuid, c);
		host.touched();
	}

	private static long monday(long now) {
		return LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.systemDefault())
				.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
	}

	private JsonObject week(long now) {
		JsonObject w = host.data().week;
		if (!w.has("since")) w.addProperty("since", monday(now));
		if (!w.has("who") || !w.get("who").isJsonObject()) w.add("who", new JsonObject());
		return w;
	}

	/** {title, counter, line under it, group}. The highest number wins ("survivor": fewest deaths per hour played). */
	static final String[][] TITLES = {
			{"Most Deaths", "deaths", "died %d times", "funny"},
			{"Lava Magnet", "lava", "died in fire or lava %d times", "funny"},
			{"Chatterbox", "msgs", "sent %d messages", "funny"},
			{"Top Killer", "kills", "%d kills", "skill"},
			{"Totem Master", "pops", "popped %d totems", "skill"},
			{"Survivor", "survivor", "%d minutes per death", "skill"},
			{"Top Collector", "deposited", "put %d items in chests", "work"},
			{"Builder", "placed", "placed %d blocks", "work"},
			{"Miner", "mined", "mined %d blocks", "work"},
			{"Explorer", "dist", "travelled %d blocks", "work"},
	};

	static JsonArray winners(JsonObject who, Map<String, String> names) {
		JsonArray out = new JsonArray();
		for (String[] t : TITLES) {
			String best = null;
			long top = 0;
			for (Map.Entry<String, JsonElement> e : who.entrySet()) {
				if (!names.containsKey(e.getKey()) || !e.getValue().isJsonObject()) continue;
				JsonObject c = e.getValue().getAsJsonObject();
				long v;
				if (t[1].equals("survivor")) {
					long mins = Wire.lng(c, "mins", 0);
					v = mins < 60 ? 0 : mins / Math.max(1, Wire.lng(c, "deaths", 0));
				} else v = Wire.lng(c, t[1], 0);
				if (v > top) { top = v; best = e.getKey(); }
			}
			if (best == null) continue;
			JsonObject o = new JsonObject();
			o.addProperty("title", t[0]);
			o.addProperty("uuid", best);
			o.addProperty("name", names.get(best));
			o.addProperty("line", String.format(t[2], top));
			o.addProperty("group", t[3]);
			out.add(o);
		}
		return out;
	}

	/** A new week has started: hand out last week's titles. */
	void weekly(long now) {
		JsonObject w = week(now);
		long since = Wire.lng(w, "since", now), thisWeek = monday(now);
		if (since >= thisWeek) return;
		Map<String, String> names = new LinkedHashMap<>();
		for (HostServer.Member m : host.data().members.values()) names.put(m.uuid, m.name);
		JsonArray win = winners(w.getAsJsonObject("who"), names);
		w.addProperty("since", thisWeek);
		w.add("who", new JsonObject());
		host.touched();
		if (win.isEmpty()) return;
		JsonObject d = new JsonObject();
		d.addProperty("from", since);
		d.addProperty("time", now);
		d.add("winners", win);
		String id = String.format("%016x", since);
		JsonObject all = kind("award");
		all.add(id, d);
		List<String> old = new ArrayList<>(all.keySet());
		while (all.size() > KINDS.get("award")) all.remove(old.remove(0));
		tell("award", id, d, true);
	}
}
