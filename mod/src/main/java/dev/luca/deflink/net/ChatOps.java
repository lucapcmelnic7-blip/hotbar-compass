package dev.luca.deflink.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.util.SafeFiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The host's side of everything one can do with a chat message after it was sent (react, edit, delete, pin), who has read
 * how far, and the drawing boards. A changed message carries "up", the time of the change, so copies of the chat can tell
 * which version is newer.
 *
 * Runs only on the host thread.
 */
final class ChatOps {
	static final int MAX_PINS = 25, MAX_REACTS = 14;
	private static final int MAX_STROKES = 5000, MAX_BOARD_CHARS = 2_000_000, MAX_BOARDS = 100;
	/** Only the host writes these. */
	private static final String[] OURS = {"reacts", "pin", "edited", "del", "up"};

	private final HostServer host;

	ChatOps(HostServer host) { this.host = host; }

	private List<JsonObject> history() { return host.history(); }
	private HostServer.TeamData data() { return host.data(); }

	JsonObject find(String id) {
		if (id.isEmpty()) return null;
		List<JsonObject> h = history();
		for (int i = h.size() - 1; i >= 0; i--) if (Wire.str(h.get(i), "id", "").equals(id)) return h.get(i);
		return null;
	}

	static boolean mayRead(JsonObject msg, String uuid) {
		String ch = Wire.str(msg, "ch", "team");
		return ch.equals("team") || ch.equals(uuid) || Wire.str(msg, "from", "").equals(uuid);
	}

	/** A new message: nothing in it may pretend to come from the host. False = refuse it. */
	boolean check(JsonObject m, String kind, String from) {
		for (String k : OURS) m.remove(k);
		switch (kind) {
			case "voice" -> {
				if (!TeamDocs.validId(Wire.str(m, "blob", "")) || !Wire.str(m, "w", "").matches("[0-9]{0,64}")) return false;
				double s = Wire.dbl(m, "s", 0);
				if (!(s > 0 && s <= 600)) return false;
			}
			// the host throws, so nobody can cheat
			case "luck" -> {
				String w = Wire.str(m, "what", "");
				if (!w.matches("coin|dice|who")) return false;
				var r = java.util.concurrent.ThreadLocalRandom.current();
				List<String> here = host.here();
				m.addProperty("text", switch (w) {
					case "coin" -> "flipped a coin: " + (r.nextBoolean() ? "heads" : "tails");
					case "dice" -> "rolled a " + (r.nextInt(6) + 1);
					default -> "picked somebody: " + (here.isEmpty() ? "nobody is here" : host.nameOf(here.get(r.nextInt(here.size()))));
				});
			}
			case "sticker" -> { if (!TeamDocs.validId(Wire.str(m, "st", ""))) return false; }
			case "board" -> { if (!TeamDocs.validId(Wire.str(m, "board", ""))) return false; }
			case "poll" -> { if (m.has("poll") && !TeamDocs.validId(Wire.str(m, "poll", ""))) return false; }
			default -> {}
		}
		if (m.has("re")) {
			// what is being answered is looked up here, so nobody can put words in someone's mouth
			JsonObject to = m.get("re").isJsonObject() ? find(Wire.str(m.getAsJsonObject("re"), "id", "")) : null;
			m.remove("re");
			if (to != null && mayRead(to, from) && sameTalk(to, m, from)) {
				JsonObject re = new JsonObject();
				re.addProperty("id", Wire.str(to, "id", ""));
				re.addProperty("from", Wire.str(to, "from", ""));
				re.addProperty("name", Wire.str(to, "name", ""));
				re.addProperty("kind", Wire.str(to, "kind", "text"));
				String t = Wire.str(to, "text", "").replace('\n', ' ');
				re.addProperty("text", t.length() > 90 ? t.substring(0, 90) + "…" : t);
				m.add("re", re);
			}
		}
		return true;
	}

	/** Both belong to the same conversation. */
	private static boolean sameTalk(JsonObject old, JsonObject neu, String from) {
		String a = Wire.str(old, "ch", "team"), b = Wire.str(neu, "ch", "team");
		if (a.equals("team") || b.equals("team")) return a.equals(b);
		return a.equals(b) && Wire.str(old, "from", "").equals(from) || a.equals(from) && Wire.str(old, "from", "").equals(b);
	}

	void handle(String from, HostServer.Member me, JsonObject m, Consumer<JsonObject> reply) {
		switch (Wire.str(m, "t", "")) {
			case "cop" -> change(from, me, m);
			case "seen" -> seen(from, m);
			case "board" -> board(from, me, m, reply);
			default -> {}
		}
	}

	// ------------------------------------------------------------------ messages

	private void change(String from, HostServer.Member me, JsonObject m) {
		JsonObject msg = find(Wire.str(m, "id", ""));
		if (msg == null || !mayRead(msg, from) || Wire.bool(msg, "del")) return;
		boolean mine = Wire.str(msg, "from", "").equals(from), admin = me.role != HostServer.Role.MEMBER && Wire.str(msg, "ch", "team").equals("team");
		switch (Wire.str(m, "op", "")) {
			case "react" -> {
				String e = Wire.str(m, "e", "");
				if (!e.matches("r[0-7]|s[0-9a-f]{16}")) return;
				JsonObject all = msg.has("reacts") && msg.get("reacts").isJsonObject() ? msg.getAsJsonObject("reacts") : new JsonObject();
				JsonArray who = all.has(e) ? all.getAsJsonArray(e) : new JsonArray(), left = new JsonArray();
				boolean had = false;
				for (JsonElement w : who) if (w.getAsString().equals(from)) had = true; else left.add(w);
				if (!had) left.add(from);
				if (left.isEmpty()) all.remove(e);
				else if (!all.has(e) && all.size() >= MAX_REACTS) return;
				else all.add(e, left);
				if (all.isEmpty()) msg.remove("reacts"); else msg.add("reacts", all);
			}
			case "edit" -> {
				String text = Wire.str(m, "text", "").trim();
				if (!mine || !Wire.str(msg, "kind", "text").equals("text") || text.isEmpty()) return;
				if (text.length() > HostServer.MAX_CHAT_CHARS) text = text.substring(0, HostServer.MAX_CHAT_CHARS);
				if (text.equals(Wire.str(msg, "text", ""))) return;
				msg.addProperty("text", text);
				msg.addProperty("edited", true);
			}
			case "del" -> {
				if (!mine && !admin) return;
				String poll = Wire.str(msg, "poll", "");
				delete(msg);
				if (!poll.isEmpty()) host.docs().pollGone(poll);
			}
			case "pin" -> {
				if (msg.has("pin")) msg.remove("pin");
				else {
					int n = 0;
					for (JsonObject h : history()) if (h.has("pin") && samePlace(h, msg)) n++;
					if (n >= MAX_PINS) return;
					JsonObject p = new JsonObject();
					p.addProperty("by", from);
					p.addProperty("time", System.currentTimeMillis());
					msg.add("pin", p);
				}
			}
			default -> { return; }
		}
		tell(msg);
	}

	private static boolean samePlace(JsonObject a, JsonObject b) {
		String x = Wire.str(a, "ch", "team"), y = Wire.str(b, "ch", "team"), fx = Wire.str(a, "from", ""), fy = Wire.str(b, "from", "");
		return x.equals("team") ? y.equals("team") : x.equals(y) && fx.equals(fy) || x.equals(fy) && y.equals(fx);
	}

	/** Only who and when stay. */
	private void delete(JsonObject msg) {
		String blob = Wire.str(msg, "blob", ""), board = Wire.str(msg, "board", "");
		for (String k : new ArrayList<>(msg.keySet())) if (!Set.of("t", "id", "ch", "from", "name", "time").contains(k)) msg.remove(k);
		msg.addProperty("kind", "text");
		msg.addProperty("text", "");
		msg.addProperty("del", true);
		host.docs().dropBlob(blob);
		if (!board.isEmpty()) dropBoard(board);
	}

	private void tell(JsonObject msg) {
		msg.addProperty("up", Math.max(System.currentTimeMillis(), Wire.lng(msg, "up", 0) + 1));
		host.chatTouched();
		JsonObject m = Wire.msg("chat_up");
		m.add("msg", msg.deepCopy());
		String ch = Wire.str(msg, "ch", "team");
		if (ch.equals("team")) host.tellAll(m);
		else { host.tellOne(ch, m); host.tellOne(Wire.str(msg, "from", ""), m); }
	}

	/** A poll was deleted from somewhere else: its card in the chat goes too. */
	void pollCardGone(String poll) {
		for (JsonObject h : history()) if (Wire.str(h, "poll", "").equals(poll)) { delete(h); tell(h); return; }
	}

	/** Messages over the limit go, oldest first; pinned ones stay. */
	void trim(int max) {
		List<JsonObject> h = history();
		while (h.size() > max) {
			int i = 0;
			while (i < h.size() && h.get(i).has("pin")) i++;
			JsonObject old = h.remove(i < h.size() ? i : 0);
			host.docs().dropBlob(Wire.str(old, "blob", ""));
			String b = Wire.str(old, "board", "");
			if (!b.isEmpty()) dropBoard(b);
		}
	}

	/** Some message still plays or shows this file. */
	boolean usesBlob(String id) {
		for (JsonObject h : history()) if (Wire.str(h, "blob", "").equals(id) || Wire.str(h, "st", "").equals(id)) return true;
		return false;
	}

	/** Messages from another copy of the chat. Newer versions of the same message win. True if anything changed. */
	static boolean merge(List<JsonObject> into, JsonArray from) {
		Map<String, Integer> at = new HashMap<>();
		for (int i = 0; i < into.size(); i++) at.put(Wire.str(into.get(i), "id", ""), i);
		boolean changed = false, added = false;
		for (JsonElement e : from) {
			if (!e.isJsonObject()) continue;
			JsonObject h = e.getAsJsonObject();
			String id = Wire.str(h, "id", "");
			if (id.isEmpty() || Wire.lng(h, "time", -1) <= 0) continue;
			Integer i = at.get(id);
			if (i == null) { at.put(id, into.size()); into.add(h); changed = added = true; continue; }
			JsonObject cur = into.get(i);
			if (Wire.lng(h, "up", 0) > Wire.lng(cur, "up", 0) && Wire.str(h, "from", "").equals(Wire.str(cur, "from", "")) && Wire.str(h, "ch", "").equals(Wire.str(cur, "ch", ""))) { into.set(i, h); changed = true; }
		}
		if (added) into.sort((a, b) -> Long.compare(Wire.lng(a, "time", 0), Wire.lng(b, "time", 0)));
		return changed;
	}

	JsonArray pins(String viewer) {
		JsonArray a = new JsonArray();
		for (JsonObject h : history()) if (h.has("pin") && mayRead(h, viewer)) a.add(h);
		return a;
	}

	// ------------------------------------------------------------------ who has read how far

	/** data.seen: reader -> {conversation as they see it: time}; below zero = they don't want others to know. */
	private JsonObject reader(String u) {
		JsonObject s = data().seen;
		if (!s.has(u) || !s.get(u).isJsonObject()) s.add(u, new JsonObject());
		return s.getAsJsonObject(u);
	}

	private void seen(String from, JsonObject m) {
		String ch = Wire.str(m, "ch", "team");
		if (!ch.equals("team") && !data().members.containsKey(ch)) return;
		long t = Math.min(System.currentTimeMillis(), Wire.lng(m, "time", 0));
		boolean hidden = Wire.bool(m, "hidden");
		JsonObject r = reader(from);
		if (t <= Math.abs(Wire.lng(r, ch, 0))) return;
		r.addProperty(ch, hidden ? -t : t);
		host.chatTouched();
		if (hidden) return;
		JsonObject o = Wire.msg("seen");
		o.addProperty("from", from);
		o.addProperty("ch", ch.equals("team") ? "team" : from);
		o.addProperty("time", t);
		if (ch.equals("team")) host.tellAll(o); else host.tellOne(ch, o);
	}

	/** {"team": {uuid: time}, "dm": {uuid: how far they read me}, "me": {conversation: time}, "new": {uuid: private messages I haven't read}}. */
	JsonObject seenFor(String viewer) {
		JsonObject o = new JsonObject(), team = new JsonObject(), dm = new JsonObject(), mine = new JsonObject(), fresh = new JsonObject();
		for (Map.Entry<String, JsonElement> e : data().seen.entrySet()) {
			if (!e.getValue().isJsonObject() || !data().members.containsKey(e.getKey())) continue;
			JsonObject r = e.getValue().getAsJsonObject();
			if (e.getKey().equals(viewer)) { for (String k : r.keySet()) mine.addProperty(k, Math.abs(Wire.lng(r, k, 0))); continue; }
			long t = Wire.lng(r, "team", 0), d = Wire.lng(r, viewer, 0);
			if (t > 0) team.addProperty(e.getKey(), t);
			if (d > 0) dm.addProperty(e.getKey(), d);
		}
		for (JsonObject h : history()) {
			if (!Wire.str(h, "ch", "team").equals(viewer) || Wire.bool(h, "del")) continue;
			String f = Wire.str(h, "from", "");
			// (nothing counts as new for someone who comes from a version that didn't keep track)
			if (mine.has(f) && Wire.lng(h, "time", 0) > Wire.lng(mine, f, 0)) fresh.addProperty(f, Wire.num(fresh, f, 0) + 1);
		}
		o.add("team", team); o.add("dm", dm); o.add("me", mine); o.add("new", fresh);
		return o;
	}

	// ------------------------------------------------------------------ drawing boards

	private static final class Board {
		String id, ch, by, name;
		long time;
		final List<JsonObject> strokes = new ArrayList<>();
		int chars;
		boolean dirty, told = true;
		final Set<String> watching = new HashSet<>();
	}

	private final Map<String, Board> boards = new LinkedHashMap<>();

	private Path boardFile(String id) { return host.dataDir().resolve("boards").resolve(id + ".json"); }

	private Board load(String id) {
		if (!TeamDocs.validId(id)) return null;
		Board b = boards.get(id);
		if (b != null) return b;
		try {
			Path f = boardFile(id);
			if (!Files.exists(f)) return null;
			JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
			b = new Board();
			b.id = id;
			b.ch = Wire.str(o, "ch", "team"); b.by = Wire.str(o, "by", ""); b.name = Wire.str(o, "name", ""); b.time = Wire.lng(o, "time", 0);
			for (JsonElement e : o.getAsJsonArray("strokes")) { b.strokes.add(e.getAsJsonObject()); b.chars += e.toString().length(); }
			boards.put(id, b);
			return b;
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Bad drawing board", e);
			return null;
		}
	}

	private JsonObject json(Board b) {
		JsonObject o = new JsonObject();
		o.addProperty("ch", b.ch); o.addProperty("by", b.by); o.addProperty("name", b.name); o.addProperty("time", b.time);
		JsonArray a = new JsonArray();
		for (JsonObject s : b.strokes) a.add(s);
		o.add("strokes", a);
		return o;
	}

	/** Every few seconds: save what was drawn, forget boards nobody looks at. */
	void tick() {
		for (var it = boards.values().iterator(); it.hasNext(); ) {
			Board b = it.next();
			b.watching.removeIf(u -> !host.isOnline(u));
			if (b.dirty) {
				b.dirty = false;
				try { SafeFiles.writeString(boardFile(b.id), json(b).toString()); } catch (Exception e) { b.dirty = true; DeflinkClient.LOGGER.debug("Could not save a board", e); }
			}
			if (!b.told) {
				// the small pictures in the chat catch up
				b.told = true;
				JsonObject o = say(b, "rev");
				o.addProperty("n", b.strokes.size());
				toReaders(b, o, null);
			}
			if (b.watching.isEmpty() && !b.dirty) it.remove();
		}
	}

	void saveAll() { tick(); }

	private void dropBoard(String id) {
		if (!TeamDocs.validId(id)) return;
		Board b = boards.remove(id);
		if (b != null) { JsonObject o = say(b, "gone"); for (String u : b.watching) host.tellOne(u, o); }
		try { Files.deleteIfExists(boardFile(id)); } catch (Exception ignored) {}
	}

	private static JsonObject say(Board b, String op) {
		JsonObject o = Wire.msg("board");
		o.addProperty("op", op);
		o.addProperty("id", b.id);
		return o;
	}

	private static boolean reads(Board b, String u) { return b.ch.equals("team") || b.ch.equals(u) || b.by.equals(u); }

	private void toReaders(Board b, JsonObject o, String but) {
		if (b.ch.equals("team")) { host.tellAll(o); return; }
		for (String u : new String[]{b.ch, b.by}) if (!u.equals(but)) host.tellOne(u, o);
	}
	private void toWatchers(Board b, JsonObject o, String but) { for (String u : b.watching) if (!u.equals(but)) host.tellOne(u, o); }

	private void board(String from, HostServer.Member me, JsonObject m, Consumer<JsonObject> reply) {
		String id = Wire.str(m, "id", ""), op = Wire.str(m, "op", "");
		if (!TeamDocs.validId(id)) return;
		if (op.equals("new")) {
			String ch = Wire.str(m, "ch", "team"), name = Wire.str(m, "name", "").trim();
			if (load(id) != null || !ch.equals("team") && !data().members.containsKey(ch)) return;
			room();
			Board b = new Board();
			b.id = id; b.ch = ch; b.by = from; b.time = System.currentTimeMillis();
			b.name = name.length() > 40 ? name.substring(0, 40) : name;
			b.dirty = true;
			b.watching.add(from);
			boards.put(id, b);
			return;
		}
		Board b = load(id);
		if (b == null) { if (op.equals("open") || op.equals("peek")) { JsonObject o = Wire.msg("board"); o.addProperty("op", "none"); o.addProperty("id", id); reply.accept(o); } return; }
		if (!reads(b, from)) return;
		switch (op) {
			case "open", "peek" -> {
				if (op.equals("open")) b.watching.add(from);
				JsonObject o = say(b, "all");
				JsonObject j = json(b);
				for (String k : new String[]{"by", "name", "strokes"}) o.add(k, j.get(k).deepCopy());
				reply.accept(o);
			}
			case "close" -> b.watching.remove(from);
			case "add" -> {
				JsonObject s = m.has("s") && m.get("s").isJsonObject() ? stroke(m.getAsJsonObject("s"), from) : null;
				if (s == null) return;
				int len = s.toString().length();
				if (b.strokes.size() >= MAX_STROKES || b.chars + len > MAX_BOARD_CHARS) { reply.accept(say(b, "full")); return; }
				for (int i = b.strokes.size() - 1, k = 0; i >= 0 && k < 50; i--, k++) if (b.strokes.get(i).get("i").equals(s.get("i"))) return;
				b.strokes.add(s);
				b.chars += len;
				changed(b);
				JsonObject o = say(b, "add");
				o.add("s", s.deepCopy());
				toWatchers(b, o, from);
			}
			case "live" -> {
				// somebody's pen on its way: only passed on
				if (m.toString().length() > 4_000) return;
				m.addProperty("from", from);
				toWatchers(b, m, from);
			}
			case "undo" -> {
				for (int i = b.strokes.size() - 1; i >= 0; i--) if (Wire.str(b.strokes.get(i), "u", "").equals(from)) {
					JsonObject s = b.strokes.remove(i);
					b.chars -= s.toString().length();
					changed(b);
					JsonObject o = say(b, "del");
					o.add("i", s.get("i"));
					toWatchers(b, o, null);
					return;
				}
			}
			case "clear" -> {
				if (!b.by.equals(from) && me.role == HostServer.Role.MEMBER) return;
				b.strokes.clear();
				b.chars = 0;
				changed(b);
				toWatchers(b, say(b, "clear"), null);
			}
			default -> {}
		}
	}

	private void changed(Board b) { b.dirty = true; b.told = false; }

	/** The oldest boards make room for new ones. */
	private void room() {
		Path d = host.dataDir().resolve("boards");
		if (!Files.isDirectory(d)) return;
		try (var l = Files.list(d)) {
			List<Path> all = new ArrayList<>(l.filter(p -> p.toString().endsWith(".json")).toList());
			if (all.size() < MAX_BOARDS) return;
			all.sort(java.util.Comparator.comparingLong(p -> { try { return Files.getLastModifiedTime(p).toMillis(); } catch (Exception e) { return 0; } }));
			for (int i = 0; i <= all.size() - MAX_BOARDS; i++) dropBoard(all.get(i).getFileName().toString().replace(".json", ""));
		} catch (Exception ignored) {}
	}

	/** One line on a board, rebuilt from only what belongs in it: i = its id, c = colour (-1 = rubber), w = width, p = x, y, x, y... */
	static JsonObject stroke(JsonObject in, String from) {
		String i = Wire.str(in, "i", "");
		if (!i.matches("[0-9a-f]{8}") || !in.has("p") || !in.get("p").isJsonArray()) return null;
		JsonArray p = in.getAsJsonArray("p"), out = new JsonArray();
		if (p.size() < 2 || p.size() > 1200 || p.size() % 2 != 0) return null;
		try { for (JsonElement e : p) { int v = e.getAsInt(); if (v < -200 || v > 6000) return null; out.add(v); } } catch (Exception e) { return null; }
		JsonObject s = new JsonObject();
		s.addProperty("i", i);
		s.addProperty("u", from);
		int c = Wire.num(in, "c", 0);
		s.addProperty("c", c < 0 ? -1 : c & 0xFFFFFF);
		s.addProperty("w", Math.max(1, Math.min(60, Wire.num(in, "w", 4))));
		s.add("p", out);
		return s;
	}
}
