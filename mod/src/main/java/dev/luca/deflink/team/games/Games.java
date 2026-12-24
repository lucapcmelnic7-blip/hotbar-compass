package dev.luca.deflink.team.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Chess;
import dev.luca.deflink.team.TeamStore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Game tables for the team: Battleship, Checkers, Poker, and watching chess. Whoever opens a table runs the game
 * (see {@link Engine}); the others send moves and get their view back.
 *
 * Messages ("game", op):
 *   table  owner -> all      {id, kind, seats:[names], uuids:[...], max, on}   open tables (again every 5 s)
 *   gone   owner -> all      {id}
 *   join / leave / watch / unwatch / act {a}   player -> owner
 *   view   owner -> player   {id, kind, seat, seats, turn, res, win, v:{...}}
 */
public final class Games {
	private Games() {}

	public static final String[] KINDS = {"doodle", "battleship", "checkers", "poker"};
	private static final Random RND = new Random();

	public static String title(String kind) {
		return switch (kind) { case "battleship" -> "Battleship"; case "checkers" -> "Checkers"; case "poker" -> "Poker"; case "doodle" -> "Doodle Phone"; case "chess" -> "Chess"; default -> kind; };
	}

	/** A table as the lobby shows it. */
	public static final class Table {
		public String id, kind, owner;
		public List<String> seats = new ArrayList<>(), uuids = new ArrayList<>();
		public int max;
		public boolean on;
		long seen;
	}

	/** What I see of the game I'm at. */
	public static final class View {
		public String id, kind, owner, result;
		public int seat = -1, turn = -1, winner = -1;
		public List<String> seats = new ArrayList<>(), uuids = new ArrayList<>();
		public boolean on;
		public JsonObject v = new JsonObject();
		/** When the last change came, for animations. */
		public long at = System.currentTimeMillis();
		public JsonObject before;
	}

	/** The table I run. */
	private static final class Mine {
		String id, kind;
		Engine e;
		final List<String> uuids = new ArrayList<>(), names = new ArrayList<>();
		final java.util.Set<String> watchers = new java.util.LinkedHashSet<>();
		boolean on;
		long told, botAt;
		int botTurn = -99;
		String botState = "";
	}

	public static final Map<String, Table> tables = new LinkedHashMap<>();
	private static Mine mine;
	public static View view;

	private static String me() { return TeamStore.get().myUuid(); }

	public static void reset() { tables.clear(); mine = null; view = null; }

	// ------------------------------------------------------------------ at the table

	public static void open(String kind) {
		quit();
		mine = new Mine();
		mine.id = Long.toHexString(RND.nextLong() | 0x1000000000000000L);
		mine.kind = kind;
		mine.uuids.add(me());
		mine.names.add(TeamStore.get().myName());
		tell();
		views();
	}

	public static boolean runningIt() { return mine != null && view != null && mine.id.equals(view.id); }
	public static boolean canStart() { return mine != null && !mine.on && mine.uuids.size() >= Engine.of(mine.kind).min(); }
	public static boolean canAddBot() { return mine != null && !mine.on && mine.uuids.size() < Engine.of(mine.kind).max(); }

	private static final String[] BOTS = {"Villager", "Piglin", "Enderman", "Creeper", "Allay", "Witch", "Fox"};

	public static void addBot() {
		if (!canAddBot()) return;
		String n = BOTS[RND.nextInt(BOTS.length)];
		for (int k = 0; mine.names.contains(n) && k < 30; k++) n = BOTS[RND.nextInt(BOTS.length)];
		mine.uuids.add("bot" + mine.uuids.size());
		mine.names.add(n);
		tell();
		views();
	}

	public static void start() {
		if (!canStart()) return;
		mine.e = Engine.of(mine.kind);
		mine.e.start(mine.uuids.size());
		mine.on = true;
		tell();
		views();
	}

	/** Same players, once more. */
	public static void again() {
		if (mine == null || mine.e == null || mine.e.result == null) return;
		for (int i = mine.uuids.size() - 1; i >= 0; i--) if (mine.uuids.get(i).startsWith("gone")) { mine.uuids.remove(i); mine.names.remove(i); }
		mine.uuids.add(mine.uuids.remove(0)); // someone else begins
		mine.names.add(mine.names.remove(0));
		mine.on = false;
		mine.e = null;
		if (canStart()) start(); else { tell(); views(); } // someone left: wait for another player
	}

	public static void invite(String uuid) {
		if (mine == null) return;
		JsonObject m = msg("invite", mine.id);
		m.addProperty("to", uuid);
		m.addProperty("kind", mine.kind);
		TeamClient.get().send(m);
		TeamStore.get().notice("Invite sent to " + TeamStore.get().nameOf(uuid));
	}

	public static void join(Table t) { toOwner(t, "join"); }
	public static void watch(Table t) { toOwner(t, "watch"); }

	private static void toOwner(Table t, String op) {
		quit();
		view = new View();
		view.id = t.id; view.kind = t.kind; view.owner = t.owner;
		view.seats = new ArrayList<>(t.seats);
		view.uuids = new ArrayList<>(t.uuids);
		JsonObject m = msg(op, t.id);
		m.addProperty("to", t.owner);
		if (t.kind.equals("chess")) m.addProperty("chess", true);
		TeamClient.get().send(m);
	}

	/** Leave the table (mine: it closes). */
	public static void quit() {
		if (mine != null) {
			TeamClient.get().send(msg("gone", mine.id));
			tables.remove(mine.id);
			mine = null;
		} else if (view != null && view.owner != null) {
			JsonObject m = msg("leave", view.id);
			m.addProperty("to", view.owner);
			TeamClient.get().send(m);
		}
		view = null;
	}

	public static void act(JsonObject a) {
		if (view == null) return;
		if (runningIt()) { did(me(), a); return; }
		JsonObject m = msg("act", view.id);
		m.addProperty("to", view.owner);
		m.add("a", a);
		TeamClient.get().send(m);
	}

	private static JsonObject msg(String op, String id) {
		JsonObject m = Wire.msg("game");
		m.addProperty("op", op);
		m.addProperty("id", id);
		return m;
	}

	// ------------------------------------------------------------------ my table

	private static void did(String uuid, JsonObject a) {
		if (mine == null || mine.e == null) return;
		int seat = mine.uuids.indexOf(uuid);
		if (seat >= 0 && mine.e.act(seat, a)) { views(); if (mine != null && mine.e.result != null) over(); }
	}

	private static void over() {
		tell();
		int w = mine.e.winner;
		if (mine.kind.equals("doodle")) return; // nobody wins that
		if (mine.uuids.stream().filter(u -> !u.startsWith("bot")).count() < 2) return;
		String t = title(mine.kind) + ": " + (w >= 0 ? mine.names.get(w) + " " + mine.e.result : mine.e.result);
		TeamStore.get().sendChat("team", "game", t, null);
	}

	private static JsonArray strs(List<String> l) { JsonArray a = new JsonArray(); for (String s : l) a.add(s); return a; }

	private static void tell() {
		if (mine == null) return;
		mine.told = System.currentTimeMillis();
		JsonObject m = msg("table", mine.id);
		m.addProperty("kind", mine.kind);
		m.add("seats", strs(mine.names));
		m.add("uuids", strs(mine.uuids));
		m.addProperty("max", Engine.of(mine.kind).max());
		m.addProperty("on", mine.on);
		TeamClient.get().send(m);
	}

	private static JsonObject viewFor(int seat) {
		JsonObject m = msg("view", mine.id);
		m.addProperty("kind", mine.kind);
		m.addProperty("seat", seat);
		m.add("seats", strs(mine.names));
		m.add("uuids", strs(mine.uuids));
		m.addProperty("on", mine.on);
		if (mine.e != null) {
			m.addProperty("turn", mine.e.turn);
			m.addProperty("win", mine.e.winner);
			if (mine.e.result != null) m.addProperty("res", mine.e.result);
			m.add("v", mine.e.view(seat));
		}
		return m;
	}

	private static void views() {
		if (mine == null) return;
		for (int i = 0; i < mine.uuids.size(); i++) {
			String u = mine.uuids.get(i);
			if (u.startsWith("bot")) continue;
			JsonObject m = viewFor(i);
			if (u.equals(me())) { m.addProperty("from", me()); show(m); continue; }
			m.addProperty("to", u);
			TeamClient.get().send(m);
		}
		for (String u : mine.watchers) { JsonObject m = viewFor(-1); m.addProperty("to", u); TeamClient.get().send(m); }
	}

	private static void show(JsonObject m) {
		String id = Wire.str(m, "id", "");
		if (view != null && !id.equals(view.id) && !Wire.str(m, "from", "").equals(me())) return; // a table I already left
		View o = view, n = new View();
		n.id = id;
		n.kind = Wire.str(m, "kind", "");
		n.owner = Wire.str(m, "from", "");
		n.seat = Wire.num(m, "seat", -1);
		for (JsonElement e : m.getAsJsonArray("seats")) n.seats.add(e.getAsString());
		for (JsonElement e : m.getAsJsonArray("uuids")) n.uuids.add(e.getAsString());
		n.on = Wire.bool(m, "on");
		n.turn = Wire.num(m, "turn", -1);
		n.winner = Wire.num(m, "win", -1);
		n.result = Wire.str(m, "res", null);
		if (m.has("v")) n.v = m.getAsJsonObject("v");
		if (o != null && id.equals(o.id)) n.before = o.v;
		view = n;
		if (n.seat >= 0 && n.turn == n.seat && (o == null || o.turn != n.turn)
				&& !(net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof dev.luca.deflink.ui.DeflinkScreen))
			TeamStore.get().toast(title(n.kind) + ": your turn", "Open Deflink > Games", "minecraft:clock", 0xFF8FE388, null);
	}

	public static void tick() {
		long now = System.currentTimeMillis();
		tables.values().removeIf(t -> now - t.seen > 16_000);
		Chess.spectatorTick(now);
		if (mine == null) return;
		if (now - mine.told > 5000) { tell(); emptySeats(now); if (mine == null) return; }
		if (mine.e == null || mine.e.result != null) return;
		if (mine.e.tick(now)) { views(); if (mine.e.result != null) { over(); return; } }
		if (mine.kind.equals("doodle")) {
			// everybody works at the same time: the computer players finish one after the other
			if (now < mine.botAt) return;
			mine.botAt = now + 900 + RND.nextInt(2200);
			for (int s = 0; s < mine.uuids.size(); s++) {
				JsonObject a = mine.uuids.get(s).startsWith("bot") ? mine.e.bot(s, RND) : null;
				if (a != null && mine.e.act(s, a)) { views(); return; }
			}
			return;
		}
		// computer players think for a moment, so it feels like a person
		for (int s = 0; s < mine.uuids.size(); s++) {
			if (!mine.uuids.get(s).startsWith("bot")) continue;
			boolean its = mine.e.turn == s || mine.e.turn == -1 && mine.kind.equals("battleship");
			if (!its) continue;
			String st = s + "|" + mine.e.view(s);
			if (!st.equals(mine.botState)) { mine.botState = st; mine.botAt = now + 500 + RND.nextInt(900); return; }
			if (now < mine.botAt) return;
			JsonObject a = mine.e.bot(s, RND);
			mine.botState = "";
			if (a != null && mine.e.act(s, a)) { views(); if (mine.e.result != null) over(); return; }
			if (a != null) mine.botAt = now + 1000;
		}
	}

	// ------------------------------------------------------------------ messages

	public static void receive(JsonObject m) {
		String from = Wire.str(m, "from", ""), id = Wire.str(m, "id", ""), op = Wire.str(m, "op", "");
		if (from.isEmpty() || from.equals(me())) return;
		TeamStore ts = TeamStore.get();
		switch (op) {
			case "table" -> {
				Table t = tables.computeIfAbsent(id, k -> new Table());
				boolean fresh = t.id == null;
				t.id = id; t.kind = Wire.str(m, "kind", ""); t.owner = from;
				t.seats.clear(); t.uuids.clear();
				for (JsonElement e : m.getAsJsonArray("seats")) t.seats.add(e.getAsString());
				for (JsonElement e : m.getAsJsonArray("uuids")) t.uuids.add(e.getAsString());
				t.max = Wire.num(m, "max", 2);
				t.on = Wire.bool(m, "on");
				t.seen = System.currentTimeMillis();
				if (fresh && !t.on && !t.kind.equals("chess"))
					ts.toast(ts.nameOf(from) + " opened a " + title(t.kind) + " table", "Deflink > Games to join", "minecraft:clock", dev.luca.deflink.ui.Theme.ACC, null);
			}
			case "gone" -> {
				tables.remove(id);
				if (view != null && view.id.equals(id) && from.equals(view.owner)) {
					if (view.result == null) { view.result = "The table was closed"; view.winner = -2; view.turn = -1; }
				}
			}
			case "invite" -> {
				Table t = new Table();
				t.id = id; t.kind = Wire.str(m, "kind", ""); t.owner = from;
				ts.ask(ts.nameOf(from) + " invites you to " + title(t.kind), "You can also join later in Deflink > Games.", "minecraft:clock", "Play", "Not now", () -> {
					join(tables.getOrDefault(id, t));
					net.minecraft.client.MinecraftClient.getInstance().setScreen(dev.luca.deflink.ui.DeflinkScreen.open(false, dev.luca.deflink.ui.DeflinkScreen.Tab.GAMES));
				}, null);
			}
			case "view" -> { if (view != null && view.id.equals(id) && from.equals(view.owner)) show(m); }
			case "join", "watch", "leave", "act" -> {
				if (Wire.bool(m, "chess") || Chess.watchId().equals(id)) { Chess.spectate(from, op); return; }
				if (mine == null || !mine.id.equals(id)) { JsonObject g = msg("gone", id); g.addProperty("to", from); TeamClient.get().send(g); return; }
				switch (op) {
					case "join" -> {
						if (mine.uuids.contains(from)) { views(); return; }
						// a full or running table: they can watch
						if (mine.on || mine.uuids.size() >= Engine.of(mine.kind).max()) { mine.watchers.add(from); views(); return; }
						mine.uuids.add(from);
						mine.names.add(ts.realName(from));
						ts.toast(ts.nameOf(from) + " sat down", title(mine.kind), "minecraft:clock", 0xFF8FE388, null);
						tell();
						views();
					}
					case "watch" -> { mine.watchers.add(from); views(); }
					case "leave" -> leave(from);
					default -> { if (m.has("a") && m.get("a").isJsonObject()) did(from, m.getAsJsonObject("a")); }
				}
			}
			default -> {}
		}
	}

	private static final Map<String, Long> away = new java.util.HashMap<>();

	/** Someone who has been offline for half a minute gives up their seat, so the others can finish. */
	private static void emptySeats(long now) {
		List<String> all = new ArrayList<>(mine.uuids);
		all.addAll(mine.watchers);
		for (String u : all) {
			if (u.startsWith("bot") || u.startsWith("gone") || u.equals(me())) continue;
			var m = TeamStore.get().members.get(u);
			if (m != null && m.online) { away.remove(u); continue; }
			if (now - away.computeIfAbsent(u, k -> now) < 30_000) continue;
			away.remove(u);
			leave(u);
			if (mine == null) return;
		}
	}

	private static void leave(String from) {
		mine.watchers.remove(from);
		int s = mine.uuids.indexOf(from);
		if (s < 0) return;
		if (mine.on) {
			if (mine.e.result == null) { mine.e.left(s); if (mine.e.result != null) over(); }
			mine.names.set(s, mine.names.get(s) + " (left)");
			mine.uuids.set(s, "gone" + s);
		} else { mine.uuids.remove(s); mine.names.remove(s); }
		tell();
		views();
	}
}
