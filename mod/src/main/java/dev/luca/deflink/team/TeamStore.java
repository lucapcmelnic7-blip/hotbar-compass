package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.marks.MarkStyle;
import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.session.Session;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Everything the client knows about the team. Only touched on the game thread. */
public final class TeamStore {
	private static final TeamStore INSTANCE = new TeamStore();
	public static TeamStore get() { return INSTANCE; }

	public static final class Member {
		public String uuid, name, role;
		public boolean online;
		/** Place in the stand-in order: 0 host, 1 first stand-in... */
		public int rank = 99;
	}

	public static final class ChatMsg {
		public String id, ch, from, name, kind, text;
		public long time;
		public JsonObject raw;
		/** When it showed up here (0 for history), for the fade-in. */
		public long arrived;
		/** Mentions our name, or answers us. */
		public boolean mentionsMe;
		/** What the chat page worked out about how to show it. */
		public Object view;

		public boolean deleted() { return Wire.bool(raw, "del"); }
		public boolean edited() { return Wire.bool(raw, "edited"); }
		public boolean pinned() { return raw.has("pin"); }
		/** The message this one answers (id, from, name, kind, text), or null. */
		public JsonObject re() { return raw.has("re") && raw.get("re").isJsonObject() ? raw.getAsJsonObject("re") : null; }
		/** Reaction -> who, or null. */
		public JsonObject reacts() { return raw.has("reacts") && raw.get("reacts").isJsonObject() ? raw.getAsJsonObject("reacts") : null; }
	}

	/** Pinned messages by id, from every conversation I'm in. */
	public final Map<String, ChatMsg> pins = new LinkedHashMap<>();
	/** How far everyone has read the team chat, and how far they've read what I wrote them (times on the host's clock). */
	public final Map<String, Long> seenTeam = new LinkedHashMap<>(), seenDm = new LinkedHashMap<>();
	/** How far I've read each conversation. */
	public final Map<String, Long> mySeen = new LinkedHashMap<>();
	/** The Deflink version of whoever hosts the team right now. */
	private String hostVer = "";

	/** Reactions, edits and so on need a host that knows them. Says so if it doesn't. */
	public boolean hostKnows26() {
		if (!TeamClient.get().isOnline()) { notice("Not connected to your team"); return false; }
		if (hostVer.isEmpty() || dev.luca.deflink.net.Version.newer("2.6.0", hostVer)) { notice("The host needs Deflink 2.6 or newer for this"); return false; }
		return true;
	}

	public boolean hostKnows30() {
		if (!TeamClient.get().isOnline()) { notice("Not connected to your team"); return false; }
		if (hostVer.isEmpty() || dev.luca.deflink.net.Version.newer("3.0.0", hostVer)) { notice("The host needs Deflink 3.0 or newer for this"); return false; }
		return true;
	}

	/** Do something with a message: react, edit, del, pin. */
	public void chatOp(String op, String id, String key, String value) {
		if (!hostKnows26()) return;
		JsonObject m = Wire.msg("cop");
		m.addProperty("op", op);
		m.addProperty("id", id);
		if (key != null) m.addProperty(key, value);
		TeamClient.get().send(m);
	}

	/** I've read everything up to here. */
	public void markSeen(String ch, long time) {
		unread.remove(ch);
		if (time <= mySeen.getOrDefault(ch, 0L) || !TeamClient.get().isOnline()) return;
		mySeen.put(ch, time);
		JsonObject m = Wire.msg("seen");
		m.addProperty("ch", ch);
		m.addProperty("time", time);
		if (!Config.get().showSeen) m.addProperty("hidden", true);
		TeamClient.get().send(m);
	}

	private static void times(JsonObject o, String key, Map<String, Long> into) {
		into.clear();
		if (o != null && o.has(key) && o.get(key).isJsonObject()) for (String u : o.getAsJsonObject(key).keySet()) into.put(u, Wire.lng(o.getAsJsonObject(key), u, 0));
	}

	private List<String> withTeam() {
		List<String> l = new ArrayList<>(members.keySet());
		l.remove(myUuid());
		l.add("team");
		return l;
	}

	/** No older messages left to ask for. */
	public boolean allLoaded(String ch) { return historyEnd.contains(ch); }

	public List<ChatMsg> pinsIn(String ch) {
		List<ChatMsg> l = new ArrayList<>();
		for (ChatMsg c : pins.values()) if (channelOf(c).equals(ch)) l.add(c);
		l.sort((a, b) -> Long.compare(b.time, a.time));
		return l;
	}

	/** A message was changed: put the new version in place of the old one. */
	private void changed(JsonObject o) {
		ChatMsg n = parse(o);
		List<ChatMsg> l = chats.get(channelOf(n));
		if (l != null) for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id.equals(n.id)) { n.arrived = l.get(i).arrived; l.set(i, n); break; }
		if (n.pinned()) pins.put(n.id, n); else pins.remove(n.id);
		if (n.deleted()) {
			requests.removeIf(q -> q.id.equals(n.id));
			toasts.removeIf(t -> t.request != null && t.request.id.equals(n.id));
		}
	}

	/** Who is typing where: uuid -> {channel as we see it, time}. */
	public final Map<String, Object[]> typing = new LinkedHashMap<>();
	private long lastTypingSent;

	/** Tell the others we're typing (at most every 2.5s). */
	public void sendTyping(String ch) {
		long now = System.currentTimeMillis();
		if (now - lastTypingSent < 2500 || !TeamClient.get().isOnline()) return;
		lastTypingSent = now;
		JsonObject m = Wire.msg("typing");
		if (ch.equals("team")) m.addProperty("ch", "team");
		else { m.addProperty("ch", "dm"); m.addProperty("to", ch); }
		TeamClient.get().send(m);
	}

	/** Names typing in a conversation right now. */
	public List<String> typingIn(String ch) {
		List<String> out = new ArrayList<>();
		long now = System.currentTimeMillis();
		for (Map.Entry<String, Object[]> e : typing.entrySet()) {
			if (ch.equals(e.getValue()[0]) && now - (Long) e.getValue()[1] < 4000) out.add(nameOf(e.getKey()));
		}
		return out;
	}

	public static final class Ping {
		public String from, name, kind, target, server, dim;
		public Vec3d pos;
		public long time;
	}

	public static final class Death {
		public String from, name, server, dim;
		public Vec3d pos;
		public long time;
		public JsonArray drops;
	}

	public static final class Request {
		public String id, from, name, item;
		public int count;
		public long time;
		public final List<String> onWay = new ArrayList<>();
		public boolean dismissed;
	}

	public static final class Toast {
		public String text, sub, item;
		public int color;
		public long time;
		public Request request;
		/** A yes/no question answered with buttons in a popup, e.g. "Luca wants to watch your screen". */
		public Runnable yes, no;
		public String yesLabel = "Allow", noLabel = "No";
		public boolean answered, shown;

		/** Shown as a popup window with buttons (questions and item requests) instead of a corner toast. */
		public boolean isPopup() { return yes != null || request != null; }
	}

	/** Invite the team to the server I'm on. */
	public void inviteToServer() {
		MinecraftClient mc = MinecraftClient.getInstance();
		var info = mc.getCurrentServerEntry();
		if (info == null || mc.isInSingleplayer()) { notice("Join a server first (worlds on your PC can't be joined this way)"); return; }
		JsonObject extra = new JsonObject();
		extra.addProperty("srv", info.address);
		sendChat("team", "invite", "invites everyone to " + info.address, extra);
		notice("Invite sent: teammates get a popup to join you");
	}

	/** Ask something with two buttons in a popup (opens as soon as no other screen is open). */
	public void ask(String text, String sub, String item, Runnable yes, Runnable no) {
		ask(text, sub, item, "Allow", "No", yes, no);
	}

	public void ask(String text, String sub, String item, String yesLabel, String noLabel, Runnable yes, Runnable no) {
		Toast t = new Toast();
		t.text = text; t.sub = sub; t.item = item; t.color = dev.luca.deflink.ui.Theme.ACC; t.time = System.currentTimeMillis();
		t.yes = yes; t.no = no; t.yesLabel = yesLabel; t.noLabel = noLabel;
		toasts.add(t);
		while (toasts.size() > 4) toasts.remove(0);
	}

	public String teamName = "";
	/** Team look, set by admins: icon item id, colour, short tag before names. */
	public String teamIcon = "", teamTag = "";
	public int teamColor = 0xE89868;

	private void readStyle(JsonObject m) {
		if (m.has("ticon")) teamIcon = Wire.str(m, "ticon", teamIcon);
		if (m.has("tcolor")) teamColor = Wire.num(m, "tcolor", teamColor) & 0xFFFFFF;
		if (m.has("ttag")) teamTag = Wire.str(m, "ttag", teamTag);
	}

	/** "[TAG] " or "". */
	public String tagPrefix() { return teamTag.isEmpty() ? "" : "[" + teamTag + "] "; }

	/** The team icon as an item (a banner if none / unknown). */
	public net.minecraft.item.ItemStack teamIconStack() {
		try {
			var id = net.minecraft.util.Identifier.tryParse(teamIcon);
			if (id != null) {
				var item = net.minecraft.registry.Registries.ITEM.get(id);
				if (item != net.minecraft.item.Items.AIR) return new net.minecraft.item.ItemStack(item);
			}
		} catch (Exception ignored) {}
		return new net.minecraft.item.ItemStack(net.minecraft.item.Items.WHITE_BANNER);
	}
	public String role = "";
	public String code = "";
	public boolean hostIsBackup;
	public final Map<String, Member> members = new LinkedHashMap<>();
	public final Map<String, MateState> mates = new LinkedHashMap<>();
	public final Map<String, List<ChatMsg>> chats = new LinkedHashMap<>();
	public final Map<String, Integer> unread = new LinkedHashMap<>();
	public final List<JsonObject> pendingList = new ArrayList<>();
	public final List<Ping> pings = new ArrayList<>();

	/** A team waypoint (saved by the host, shown in the world and on the compass). */
	public static final class Waypoint {
		public String id, name, dim, server, by;
		public Vec3d pos;
		public int color;
	}

	/** One line in the kill feed. */
	public static final class Kill {
		public String killer, victim;
		public boolean teamKill, teamDeath;
		public long time;
	}

	/** A chest a teammate looked in. */
	public static final class Stash {
		public String key, dim, server, block, by;
		public int x, y, z;
		public long time;
		public final Map<String, Integer> items = new LinkedHashMap<>();
	}

	public final List<Waypoint> waypoints = new ArrayList<>();
	public final List<Kill> kills = new ArrayList<>();
	public final Map<String, Stash> stash = new LinkedHashMap<>();

	public void readWaypoint(JsonObject o) {
		String id = Wire.str(o, "id", "");
		waypoints.removeIf(w -> w.id.equals(id));
		if (o.has("remove")) return;
		Waypoint w = new Waypoint();
		w.id = id;
		w.name = Wire.str(o, "name", "?");
		w.pos = new Vec3d(Wire.dbl(o, "x", 0), Wire.dbl(o, "y", 0), Wire.dbl(o, "z", 0));
		w.dim = Wire.str(o, "dim", "");
		w.server = Wire.str(o, "srv", "");
		w.by = Wire.str(o, "by", "");
		w.color = Wire.num(o, "color", 0x55FFFF);
		waypoints.add(w);
	}

	public void readStash(String key, JsonObject o) {
		if (o == null || o.has("remove") || !o.has("items")) { stash.remove(key); return; }
		Stash st = new Stash();
		st.key = key;
		st.x = Wire.num(o, "x", 0); st.y = Wire.num(o, "y", 0); st.z = Wire.num(o, "z", 0);
		st.dim = Wire.str(o, "dim", ""); st.server = Wire.str(o, "srv", "");
		st.block = Wire.str(o, "block", "Chest"); st.by = Wire.str(o, "by", "");
		st.time = Wire.lng(o, "time", System.currentTimeMillis());
		for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("items").entrySet()) {
			try { st.items.put(e.getKey(), e.getValue().getAsInt()); } catch (Exception ignored) {}
		}
		stash.put(key, st);
	}

	public void addKill(String killer, String victim) {
		Kill k = new Kill();
		k.killer = killer; k.victim = victim; k.time = System.currentTimeMillis();
		k.teamKill = isMateName(killer);
		k.teamDeath = isMateName(victim);
		// same kill reported by several teammates on the same server: show it once
		for (Kill o : kills) if (o.killer.equals(killer) && o.victim.equals(victim) && k.time - o.time < 3000) return;
		kills.add(k);
		while (kills.size() > 6) kills.remove(0);
	}

	public boolean isMateName(String n) {
		if (n.equalsIgnoreCase(myName())) return true;
		for (Member m : members.values()) if (m.name.equalsIgnoreCase(n)) return true;
		return false;
	}
	public final List<Death> deaths = new ArrayList<>();
	public final List<Request> requests = new ArrayList<>();
	public final List<Toast> toasts = new ArrayList<>();
	public final Map<String, JsonObject> stats = new LinkedHashMap<>();
	public String notice = "";
	public long noticeTime = 0;
	public String openChat = "team";
	public final Map<String, JsonObject> chessInbox = new LinkedHashMap<>();
	/** Channels we asked the host for older messages (so we ask once at a time). */
	private final java.util.Set<String> historyLoading = new java.util.HashSet<>();
	/** Channels where the host has nothing older. */
	private final java.util.Set<String> historyEnd = new java.util.HashSet<>();

	/** Ask the host for messages older than what we have, once at a time. */
	public void loadOlder(String ch) {
		if (historyLoading.contains(ch) || historyEnd.contains(ch) || !TeamClient.get().isOnline()) return;
		List<ChatMsg> list = chats.get(ch);
		JsonObject m = Wire.msg("history");
		m.addProperty("ch", ch);
		if (list != null && !list.isEmpty()) m.addProperty("before", list.get(0).time);
		historyLoading.add(ch);
		TeamClient.get().send(m);
	}

	private TeamStore() {}

	public String myUuid() {
		Session s = MinecraftClient.getInstance().getSession();
		UUID u = s.getUuidOrNull();
		return u == null ? "" : u.toString().replace("-", "");
	}

	public String myName() {
		return MinecraftClient.getInstance().getSession().getUsername();
	}

	/** My place in the stand-in order (0 = host). */
	public int myRank() {
		Member me = members.get(myUuid());
		return me == null ? 99 : me.rank;
	}

	/** Members sorted by stand-in order. */
	public List<Member> byRank() {
		List<Member> l = new ArrayList<>(members.values());
		l.sort(java.util.Comparator.comparingInt(x -> x.rank));
		return l;
	}

	public boolean isAdmin() { return "ADMIN".equals(role) || "HOST".equals(role); }
	public boolean isHost() { return "HOST".equals(role); }

	public void notice(String text) {
		notice = text;
		noticeTime = System.currentTimeMillis();
	}

	public String nameOf(String uuid) {
		Member m = members.get(uuid);
		return shown(uuid, m != null ? m.name : uuid);
	}

	/** Their own name: for anything that is compared or sent, never a nickname of mine. */
	public String realName(String uuid) { Member m = members.get(uuid); return m != null ? m.name : uuid; }

	/** The name I gave somebody, or their own. */
	public static String shown(String uuid, String name) { return Config.get().nicks.getOrDefault(uuid, name); }

	/** How many days in a row at least two of us were here at the same time, and the most ever. */
	public int streak, streakBest;

	public Collection<MateState> mates() { return mates.values(); }

	/** A team member by UUID (with dashes), or null if they aren't in my team. */
	/** With or without dashes. */
	public Member mateByUuid(String uuid) {
		if (uuid == null) return null;
		Member m = members.get(uuid);
		if (m != null) return m;
		return members.get(uuid.indexOf('-') >= 0 ? uuid.replace("-", "") : uuid.length() == 32
				? uuid.substring(0, 8) + "-" + uuid.substring(8, 12) + "-" + uuid.substring(12, 16) + "-" + uuid.substring(16, 20) + "-" + uuid.substring(20) : uuid);
	}

	public void toast(String text, String sub, String item, int color, Request req) {
		if ((Status.quiet() || Quiet.hours()) && req == null) return; // don't disturb
		Toast t = new Toast();
		t.text = text; t.sub = sub; t.item = item; t.color = color; t.time = System.currentTimeMillis(); t.request = req;
		toasts.add(t);
		while (toasts.size() > 4) toasts.remove(0);
	}

	private long reconnectAt;
	/** When the line to the team broke (0 = fine). */
	private long lostAt;
	/** Which team this is (stays the same when its code or name changes). */
	public String teamId = "";

	/** Forget everything about the team. */
	public void reset() {
		teamId = teamName = teamIcon = teamTag = role = code = "";
		teamColor = 0xE89868;
		hostIsBackup = false;
		lostAt = reconnectAt = 0;
		openChat = "team";
		members.clear(); mates.clear(); chats.clear(); unread.clear(); pendingList.clear(); pings.clear();
		waypoints.clear(); kills.clear(); stash.clear(); deaths.clear(); requests.clear(); toasts.clear(); stats.clear();
		typing.clear(); pins.clear(); seenTeam.clear(); seenDm.clear(); mySeen.clear(); hostVer = ""; chessInbox.clear(); historyLoading.clear(); historyEnd.clear();
		ScreenShare.stopAll();
		RemoteControl.stopAll(null);
		LitematicaShare.clear();
		dev.luca.deflink.browser.SharedScreens.clear();
		StashTracker.reset();
		Docs.reset();
		dev.luca.deflink.team.games.Games.reset();
	}

	/** Everyone looks offline until we're back. */
	private void allOffline() {
		for (Member mem : members.values()) mem.online = false;
		for (MateState ms : mates.values()) ms.offline = true;
		LitematicaShare.clear();
		ScreenShare.stopAll();
	}

	/** Keep the code we join with in sync with the team's current code. Returns true if it changed. */
	private boolean rememberCode(Config cfg) {
		if (dev.luca.deflink.net.Link.isTeamCode(code) && !code.equals(cfg.inviteCode) && cfg.teamAddress.isBlank()) {
			cfg.inviteCode = code;
			return true;
		}
		return false;
	}

	/** One message from the host (game thread). */
	public void handle(JsonObject m) {
		String t = Wire.str(m, "t", "");
		switch (t) {
			case "welcome" -> {
				String id = Wire.str(m, "id", "");
				if (!id.equals(teamId)) reset(); // another team than last time: nothing of the old one stays
				teamId = id;
				teamName = Wire.str(m, "team", "");
				readStyle(m);
				role = Wire.str(m, "role", "MEMBER");
				code = Wire.str(m, "code", "");
				hostIsBackup = m.has("backup") && m.get("backup").getAsBoolean();
				readMembers(m);
				chats.clear();
				unread.clear();
				historyLoading.clear();
				historyEnd.clear();
				stats.clear();
				Docs.welcome(m);
				for (JsonElement e : m.getAsJsonArray("history")) addChat(e.getAsJsonObject(), false);
				hostVer = Wire.str(m, "ver", "");
				streak = Wire.num(m, "streak", 0);
				streakBest = Wire.num(m, "streakBest", 0);
				pins.clear();
				if (m.has("pins")) for (JsonElement e : m.getAsJsonArray("pins")) { ChatMsg c = parse(e.getAsJsonObject()); pins.put(c.id, c); }
				JsonObject seen = m.has("seen") && m.get("seen").isJsonObject() ? m.getAsJsonObject("seen") : null;
				times(seen, "team", seenTeam);
				times(seen, "dm", seenDm);
				times(seen, "me", mySeen);
				// what came in while I was away
				if (mySeen.containsKey("team")) {
					int n = 0;
					for (ChatMsg c : chats.getOrDefault("team", List.of())) if (c.time > mySeen.get("team") && !c.from.equals(myUuid()) && !c.deleted()) n++;
					if (n > 0) unread.put("team", n);
				}
				if (seen != null && seen.has("new")) for (String u : seen.getAsJsonObject("new").keySet()) if (members.containsKey(u)) unread.put(u, Wire.num(seen.getAsJsonObject("new"), u, 1));
				// from here on the host counts what I haven't read, also in conversations I never opened
				if (!dev.luca.deflink.net.Version.newer("2.6.0", hostVer)) for (String u : withTeam()) if (!mySeen.containsKey(u)) {
					mySeen.put(u, Docs.now());
					JsonObject q = Wire.msg("seen");
					q.addProperty("ch", u); q.addProperty("time", Docs.now()); q.addProperty("hidden", true);
					TeamClient.get().send(q);
				}
				if (m.has("marks")) for (JsonElement e : m.getAsJsonArray("marks")) applyMark(e.getAsJsonObject());
				if (m.has("stats")) for (Map.Entry<String, JsonElement> e : m.getAsJsonObject("stats").entrySet()) stats.put(e.getKey(), e.getValue().getAsJsonObject());
				waypoints.clear();
				if (m.has("waypoints")) for (JsonElement e : m.getAsJsonArray("waypoints")) readWaypoint(e.getAsJsonObject());
				stash.clear();
				if (m.has("stash")) for (Map.Entry<String, JsonElement> e : m.getAsJsonObject("stash").entrySet()) readStash(e.getKey(), e.getValue().getAsJsonObject());
				Config cfg = Config.get();
				cfg.teamName = teamName;
				rememberCode(cfg);
				Config.save();
				if (isAdmin() && cfg.backupHost && !cfg.publicAddress.isBlank() && !isHost()) {
					JsonObject b = Wire.msg("admin");
					b.addProperty("op", "backup");
					b.addProperty("address", cfg.publicAddress);
					TeamClient.get().send(b);
				}
				notice(hostIsBackup ? "Connected (a teammate stands in for the host)" : "Connected to " + teamName);
				if (!Updates.available().isEmpty()) Updates.offer(); // works together, but the host has something newer
				long tookOver = dev.luca.deflink.net.StandIn.tookOverAt();
				if (!HostServer.isRunning()) dev.luca.deflink.net.StandIn.background(() -> {
					if (tookOver > 0 && !Wire.bool(m, "backup")) {
						// we stood in as host: hand everything from that time back (the host keeps the higher-ranked version of conflicts)
						JsonObject mine = HostServer.replicaSince(tookOver);
						JsonObject mm = TeamClient.mergeMessage(mine.getAsJsonArray("history"));
						if (mine.has("team")) mm.add("team", mine.get("team"));
						TeamClient.get().sendBulk(mm);
						dev.luca.deflink.net.StandIn.handedBack();
						MinecraftClient.getInstance().execute(() -> notice("The host is back. Everything from while you stood in was handed over."));
					}
					// my copy of the team (to stand in with): ask for what it's missing
					JsonObject q = Wire.msg("sync_req");
					q.addProperty("since", HostServer.replicaNewest(id));
					TeamClient.get().send(q);
				});
			}
			case "members" -> {
				teamName = Wire.str(m, "team", teamName);
				readStyle(m);
				role = Wire.str(m, "role", role);
				code = Wire.str(m, "code", code);
				readMembers(m);
				if (rememberCode(Config.get())) Config.save();
			}
			case "code_changed" -> {
				code = Wire.str(m, "code", code);
				if (rememberCode(Config.get())) Config.save();
				notice("The team code changed. You're moved over automatically.");
				reconnectAt = System.currentTimeMillis() + 700;
			}
			case "presence" -> {
				String u = Wire.str(m, "uuid", "");
				Member mem = members.get(u);
				boolean on = Wire.bool(m, "online");
				if (mem != null) mem.online = on;
				if (!on) {
					LitematicaShare.forget(u);
					MateState ms = mates.get(u);
					if (ms != null) ms.offline = true;
				}
			}
			case "roster" -> {
				// who's really there, every few seconds: puts right anything that got lost on the way
				java.util.Set<String> on = new java.util.HashSet<>();
				for (JsonElement e : m.getAsJsonArray("on")) on.add(e.getAsString());
				for (Member mem : members.values()) mem.online = on.contains(mem.uuid);
				for (MateState ms : mates.values()) ms.offline = !on.contains(ms.uuid);
			}
			case "disconnected" -> {
				// usually back within a second: keep showing everyone, tick() cleans up if it takes longer
				lostAt = System.currentTimeMillis();
				RemoteControl.stopAll("Disconnected");
				pendingList.clear();
				historyLoading.clear();
			}
			case "refused" -> {
				String why = Wire.str(m, "why", "The host said no");
				if (why.startsWith("You were removed")) TeamActions.thrownOut(why, false);
				else if (why.startsWith("Different Deflink version")) Updates.offer();
				else toast("Can't join the team", why, "minecraft:barrier", 0xFFFF7A6B, null);
			}
			case "team_gone" -> TeamActions.thrownOut(Wire.str(m, "why", "The host closed this team."), true);
			case "doc" -> Docs.received(m);
			case "blob" -> Docs.fileArrived(m);
			case "week" -> Docs.weekArrived(m);
			case "p2p" -> dev.luca.deflink.stream.Lines.signalled(m);
			case "bshare" -> dev.luca.deflink.browser.SharedScreens.receive(m);
			case "game" -> dev.luca.deflink.team.games.Games.receive(m);
			case "pending_list" -> {
				pendingList.clear();
				for (JsonElement e : m.getAsJsonArray("list")) pendingList.add(e.getAsJsonObject());
				if (!pendingList.isEmpty()) toast(pendingList.size() + " join request(s)", "Open Deflink > Host", "minecraft:name_tag", dev.luca.deflink.ui.Theme.ACC, null);
			}
			case "sync" -> dev.luca.deflink.net.StandIn.background(() -> HostServer.saveReplica(m.getAsJsonObject("team"),
					m.has("history") && m.get("history").isJsonArray() ? m.getAsJsonArray("history") : null));
			case "state" -> {
				String from = Wire.str(m, "from", "");
				MateState ms = mates.computeIfAbsent(from, MateState::new);
				ms.name = realName(from);
				Member who = members.get(from);
				if (who != null) who.online = true;
				Warnings.before(ms);
				ms.update(m);
				Warnings.after(ms);
			}
			case "chat" -> {
				addChat(m, true);
				HostServer.replicaAdd(m);
				// "come play with me": answer with R right away
				if ("invite".equals(Wire.str(m, "kind", "")) && !Wire.str(m, "from", "").equals(myUuid())) {
					String srv = Wire.str(m, "srv", ""), who = Wire.str(m, "name", nameOf(Wire.str(m, "from", "")));
					if (!srv.isEmpty()) ask(who + " invites you to their server", srv, "minecraft:ender_pearl", "Join", "Not now",
							() -> dev.luca.deflink.ui.Join.now(srv, who), null);
				}
				typing.remove(Wire.str(m, "from", "")); // they sent it, so they stopped typing
			}
			case "chat_up" -> {
				if (!m.has("msg") || !m.get("msg").isJsonObject()) return;
				changed(m.getAsJsonObject("msg"));
				HostServer.replicaAdd(m.getAsJsonObject("msg"));
			}
			case "seen" -> {
				String from = Wire.str(m, "from", "");
				if (!from.equals(myUuid())) ("team".equals(Wire.str(m, "ch", "team")) ? seenTeam : seenDm).merge(from, Wire.lng(m, "time", 0), Math::max);
			}
			case "board" -> Boards.receive(m);
			case "streak" -> { streak = Wire.num(m, "n", 0); streakBest = Wire.num(m, "best", 0); }
			case "win" -> dev.luca.deflink.worlds.Windows.receive(m);
			case "typing" -> {
				String from = Wire.str(m, "from", "");
				if (!from.isEmpty() && !from.equals(myUuid())) {
					String ch = "team".equals(Wire.str(m, "ch", "team")) ? "team" : from;
					typing.put(from, new Object[]{ch, System.currentTimeMillis()});
				}
			}
			case "history" -> {
				String ch = Wire.str(m, "ch", "team");
				historyLoading.remove(ch);
				List<ChatMsg> list = chats.computeIfAbsent(ch, k -> new ArrayList<>());
				java.util.Set<String> have = new java.util.HashSet<>();
				for (ChatMsg c : list) have.add(c.id);
				int added = 0;
				for (JsonElement e : m.getAsJsonArray("messages")) {
					ChatMsg c = parse(e.getAsJsonObject());
					if (have.add(c.id)) { list.add(c); added++; }
				}
				list.sort(java.util.Comparator.comparingLong(c -> c.time));
				if (added == 0) historyEnd.add(ch); // nothing older on the host
			}
			case "event" -> Events.handle(m);
			case "chess" -> Chess.receive(m);
			case "voice" -> Voice.receive(m);
			case "call" -> Voice.receiveCall(m);
			case "image" -> Images.receive(m);
			case "share" -> ScreenShare.receive(m);
			case "ctl" -> RemoteControl.receive(m);
			case "schem" -> LitematicaShare.receive(m);
			default -> {}
		}
	}

	private void readMembers(JsonObject m) {
		members.clear();
		for (JsonElement e : m.getAsJsonArray("members")) {
			JsonObject o = e.getAsJsonObject();
			Member mem = new Member();
			mem.uuid = Wire.str(o, "uuid", "");
			mem.name = Wire.str(o, "name", "");
			mem.role = Wire.str(o, "role", "MEMBER");
			mem.online = o.has("online") && o.get("online").getAsBoolean();
			mem.rank = Wire.num(o, "rank", 99);
			members.put(mem.uuid, mem);
		}
		mates.keySet().removeIf(u -> !members.containsKey(u));
		if (m.has("backups")) {
			Config cfg = Config.get();
			cfg.backupAddresses.clear();
			for (JsonElement e : m.getAsJsonArray("backups")) cfg.backupAddresses.add(e.getAsString());
			Config.save();
		}
	}

	private ChatMsg parse(JsonObject o) {
		ChatMsg c = new ChatMsg();
		c.id = Wire.str(o, "id", "");
		c.ch = Wire.str(o, "ch", "team");
		c.from = Wire.str(o, "from", "");
		c.name = Wire.str(o, "name", "");
		c.kind = Wire.str(o, "kind", "text");
		c.text = Wire.str(o, "text", "");
		c.time = Wire.lng(o, "time", System.currentTimeMillis());
		c.raw = o;
		String me = myName();
		c.mentionsMe = me != null && !me.isEmpty() && !c.from.equals(myUuid()) && (c.re() != null && Wire.str(c.re(), "from", "").equals(myUuid()) || c.kind.equals("text")
				&& java.util.regex.Pattern.compile("(?i)(^|[^A-Za-z0-9_])@?" + java.util.regex.Pattern.quote(me) + "($|[^A-Za-z0-9_])").matcher(c.text).find());
		return c;
	}

	/** Which conversation a message belongs to, from our point of view. */
	private String channelOf(ChatMsg c) {
		if (c.ch.equals("team")) return "team";
		return c.from.equals(myUuid()) ? c.ch : c.from;
	}

	private void addChat(JsonObject o, boolean live) {
		ChatMsg c = parse(o);
		String ch = channelOf(c);
		List<ChatMsg> list = chats.computeIfAbsent(ch, k -> new ArrayList<>());
		for (ChatMsg x : list) if (x.id.equals(c.id)) return;
		if (live) c.arrived = System.currentTimeMillis();
		list.add(c);
		if (c.kind.equals("request")) Events.requestFromChat(c);
		if (live && !c.from.equals(myUuid())) {
			if (!dev.luca.deflink.ui.DeflinkScreen.chatShown(ch)) {
				unread.merge(ch, 1, Integer::sum);
				boolean said = c.kind.equals("text") || c.kind.equals("voice") || c.kind.equals("sticker") || c.kind.equals("board") || c.kind.equals("image");
				if (Quiet.now()) { if (said) Quiet.missed(); return; }
				if (said) {
					boolean answer = c.mentionsMe && c.re() != null && Wire.str(c.re(), "from", "").equals(myUuid());
					toast(answer ? c.name + " answered you" : c.mentionsMe ? c.name + " mentioned you" : c.name, preview(c.kind, c.text), null, c.mentionsMe ? dev.luca.deflink.ui.Theme.ACC : 0xFFFFFFFF, null);
					if (c.mentionsMe) Warnings.playId("minecraft:block.note_block.bell");
					else Warnings.play(Config.get().alertMessage);
				} else if (c.kind.equals("wheel")) {
					toast(c.name + ": " + c.text, null, null, dev.luca.deflink.ui.Theme.ACC, null);
					Warnings.playId("minecraft:block.note_block.pling");
				}
			}
		}
	}

	/** One line about a message, for lists, quotes and toasts. */
	public static String preview(String kind, String text) {
		return switch (kind) {
			case "voice" -> "Voice message";
			case "sticker" -> text.isEmpty() ? "Sticker" : "Sticker: " + text;
			case "image" -> "Picture";
			case "chunk" -> "3D view";
			case "board" -> text.isEmpty() ? "Drawing board" : "Drawing board: " + text;
			case "invite" -> "Invite to a server";
			default -> text.isEmpty() ? "Message deleted" : text;
		};
	}

	public void applyMark(JsonObject mk) {
		Config cfg = Config.get();
		String target = Wire.str(mk, "target", "");
		if (target.isEmpty()) return;
		if (mk.has("remove")) {
			cfg.marks.remove(Config.key(target));
		} else {
			MarkStyle st = MarkStyle.byId(Wire.str(mk, "style", "target"));
			Config.Mark mark = cfg.marks.computeIfAbsent(Config.key(target), k -> new Config.Mark(target, MarkStyle.TARGET));
			mark.name = target;
			if (st != null) mark.style = st;
			mark.enemy = true;
		}
		Config.save();
	}

	public void sendChat(String ch, String kind, String text, JsonObject extra) {
		JsonObject m = Wire.msg("chat");
		m.addProperty("ch", ch);
		m.addProperty("kind", kind);
		m.addProperty("text", text);
		if (extra != null) for (Map.Entry<String, JsonElement> e : extra.entrySet()) m.add(e.getKey(), e.getValue());
		if (kind.equals("text")) Docs.count("msgs", 1);
		TeamClient.get().send(m);
	}

	public void sendEvent(String kind, JsonObject data) {
		JsonObject m = Wire.msg("event");
		m.addProperty("kind", kind);
		if (data != null) for (Map.Entry<String, JsonElement> e : data.entrySet()) m.add(e.getKey(), e.getValue());
		TeamClient.get().send(m);
	}

	public void admin(String op, String uuid, String extraKey, String extraVal) {
		JsonObject m = Wire.msg("admin");
		m.addProperty("op", op);
		if (uuid != null) m.addProperty("uuid", uuid);
		if (extraKey != null) m.addProperty(extraKey, extraVal);
		TeamClient.get().send(m);
	}

	private static int slowFor;
	private static boolean liteAsked;

	/** The game has been slow for a while: offer Lite mode, once. */
	private static void lowFps(long now, Config cfg) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (liteAsked || cfg.lite || cfg.liteOffered || mc.world == null || mc.currentScreen != null || !mc.isWindowFocused()) return;
		int fps = mc.getCurrentFps();
		slowFor = fps > 3 && fps < 35 ? slowFor + 1 : Math.max(0, slowFor - 4);
		if (slowFor < 20 * 60) return;
		liteAsked = cfg.liteOffered = true;
		Config.save();
		get().ask("Turn on Lite mode?", "Your game runs at " + fps + " fps. Lite mode turns off Deflink's cosmetics, animations and heavy effects. You can change it in Settings.",
				"minecraft:feather", "Turn on", "No thanks", () -> { Config.get().lite = true; Config.save(); }, null);
	}

	/** Drop old pings, deaths, toasts. */
	public void tick() {
		long now = System.currentTimeMillis();
		HostServer.replicaFlush();
		Config cfg = Config.get();
		pings.removeIf(p -> now - p.time > cfg.pingSeconds * 1000L);
		deaths.removeIf(d -> now - d.time > cfg.deathBeaconSeconds * 1000L);
		toasts.removeIf(t -> now - t.time > (t.yes != null ? 45_000 : t.request != null ? 15_000 : 6_000)); // questions wait until you can answer them
		requests.removeIf(r -> now - r.time > 120_000);
		mates.values().removeIf(ms -> ms.offline && now - ms.receivedAt > cfg.deadKeepSeconds * 1000L);
		typing.values().removeIf(v -> now - (Long) v[1] > 5000);
		lowFps(now, cfg);
		if (TeamClient.get().isOnline()) lostAt = 0;
		else if (lostAt > 0 && now - lostAt > 12_000) { lostAt = 0; allOffline(); }
		// a teammate who hasn't said anything for a long time while marked online is only "quiet": the roster decides
		Docs.tick();
		Projects.tick();
		Polls.tick();
		Quiet.tick();
		dev.luca.deflink.ui.DeflinkScreen.tickChat();
		dev.luca.deflink.team.games.Games.tick();
		if (reconnectAt > 0 && now > reconnectAt) {
			reconnectAt = 0;
			TeamClient.get().reconnect();
		}
	}
}
