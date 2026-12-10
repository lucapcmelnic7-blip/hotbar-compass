package dev.luca.deflink.net;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The team server that runs inside the host's (or a backup admin's) Minecraft.
 * Teammates connect over TCP (through a playit.gg tunnel). Everything it knows is
 * saved in config/deflink/team/.
 */
public final class HostServer {
	public enum Role { HOST, ADMIN, MEMBER }

	public static final class Member {
		public String uuid, name;
		public Role role;

		public Member(String uuid, String name, Role role) {
			this.uuid = uuid; this.name = name; this.role = role;
		}
	}

	/** Saved team data. Admins keep a copy of this so they can take over. */
	public static final class TeamData {
		public String name = "My Team";
		public String code = "";
		public String owner = "";
		public Map<String, Member> members = new LinkedHashMap<>();
		public Map<String, String> backups = new LinkedHashMap<>(); // admin uuid -> public address
		public JsonArray marks = new JsonArray();
		public JsonObject stats = new JsonObject();
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int HISTORY_MAX = 5000;
	private static HostServer running;

	private final Path dir;
	private final int port;
	private final boolean backupMode;
	private TeamData data;
	private final List<JsonObject> history = new ArrayList<>();
	private final Map<String, Conn> online = new ConcurrentHashMap<>();
	private final Map<String, Conn> pending = new ConcurrentHashMap<>();
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "Deflink host timer");
		t.setDaemon(true);
		return t;
	});
	private ServerSocket server;
	private volatile boolean stopping;
	private volatile boolean dirty;
	private final SecureRandom rnd = new SecureRandom();

	private HostServer(Path dir, int port, boolean backupMode) {
		this.dir = dir;
		this.port = port;
		this.backupMode = backupMode;
	}

	public static HostServer running() { return running; }
	public static boolean isRunning() { return running != null && !running.stopping; }
	public boolean isBackupMode() { return backupMode; }
	public int port() { return port; }
	public int onlineCount() { return online.size(); }
	public TeamData data() { return data; }

	public static Path teamDir() { return Config.dataDir().resolve("team"); }
	public static Path replicaDir() { return Config.dataDir().resolve("team-backup"); }

	/** Start hosting (or take over as backup). The local player becomes owner of a new team. */
	public static synchronized String start(boolean backup, String ownerUuid, String ownerName) {
		if (isRunning()) return null;
		HostServer h = new HostServer(backup ? replicaDir() : teamDir(), Config.get().hostPort, backup);
		try {
			h.load(ownerUuid, ownerName);
			h.server = new ServerSocket();
			h.server.setReuseAddress(true);
			h.server.bind(new InetSocketAddress(h.port));
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not start team host", e);
			return "Port " + Config.get().hostPort + " is busy or blocked";
		}
		running = h;
		Thread t = new Thread(h::acceptLoop, "Deflink host");
		t.setDaemon(true);
		t.start();
		h.timer.scheduleAtFixedRate(h::flush, 5, 5, TimeUnit.SECONDS);
		DeflinkClient.LOGGER.info("Team host started on port {} (backup={})", h.port, backup);
		return null;
	}

	public static synchronized void stop() {
		HostServer h = running;
		if (h == null) return;
		h.stopping = true;
		h.flush();
		try { h.server.close(); } catch (Exception ignored) {}
		for (Conn c : h.online.values()) c.close();
		for (Conn c : h.pending.values()) c.close();
		h.timer.shutdownNow();
		running = null;
	}

	// ------------------------------------------------------------------ storage

	private void load(String ownerUuid, String ownerName) throws Exception {
		Files.createDirectories(dir);
		Path tf = dir.resolve("team.json");
		if (Files.exists(tf)) data = GSON.fromJson(Files.readString(tf), TeamData.class);
		if (data == null) data = new TeamData();
		if (data.members == null) data.members = new LinkedHashMap<>();
		if (data.backups == null) data.backups = new LinkedHashMap<>();
		if (data.marks == null) data.marks = new JsonArray();
		if (data.stats == null) data.stats = new JsonObject();
		if (!backupMode && (data.owner == null || data.owner.isEmpty())) {
			data.owner = ownerUuid;
			data.name = ownerName + "'s team";
		}
		if (!backupMode) data.members.put(ownerUuid, new Member(ownerUuid, ownerName, Role.HOST));
		if (data.code == null || data.code.isEmpty()) data.code = newCode();
		Path hf = dir.resolve("history.json");
		if (Files.exists(hf)) {
			JsonArray arr = JsonParser.parseString(Files.readString(hf)).getAsJsonArray();
			for (JsonElement e : arr) history.add(e.getAsJsonObject());
		}
		dirty = true;
	}

	private synchronized void flush() {
		if (!dirty) return;
		dirty = false;
		try {
			Files.createDirectories(dir);
			Files.writeString(dir.resolve("team.json"), GSON.toJson(data));
			JsonArray arr = new JsonArray();
			for (JsonObject m : history) arr.add(m);
			Files.writeString(dir.resolve("history.json"), arr.toString());
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not save team data", e);
		}
	}

	/** Write a replica (used by admins' clients when the host sends a sync). */
	public static void saveReplica(JsonObject team, JsonArray hist) {
		try {
			Path d = replicaDir();
			Files.createDirectories(d);
			Files.writeString(d.resolve("team.json"), team.toString());
			Files.writeString(d.resolve("history.json"), hist.toString());
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not save backup copy", e);
		}
	}

	private String newCode() {
		String abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
		StringBuilder sb = new StringBuilder("TEAM-");
		for (int i = 0; i < 4; i++) sb.append(abc.charAt(rnd.nextInt(abc.length())));
		return sb.toString();
	}

	// --------------------------------------------------------------- networking

	private void acceptLoop() {
		while (!stopping) {
			try {
				Socket s = server.accept();
				s.setTcpNoDelay(true);
				s.setSoTimeout(60_000);
				Conn c = new Conn(s);
				Thread t = new Thread(c::run, "Deflink host conn");
				t.setDaemon(true);
				t.start();
			} catch (Exception e) {
				if (!stopping) DeflinkClient.LOGGER.debug("accept failed", e);
			}
		}
	}

	private final class Conn {
		final Socket socket;
		DataOutputStream out;
		String uuid, name, serverId;
		boolean authed;

		Conn(Socket s) { this.socket = s; }

		void send(JsonObject m) {
			try {
				Wire.write(out, m);
			} catch (Exception e) {
				close();
			}
		}

		void close() {
			try { socket.close(); } catch (Exception ignored) {}
		}

		void run() {
			try {
				DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
				out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
				while (!stopping) {
					JsonObject m = Wire.read(in);
					handle(this, m);
				}
			} catch (Exception e) {
				if (!Wire.isEof(e)) DeflinkClient.LOGGER.debug("connection closed", e);
			} finally {
				close();
				if (uuid != null) {
					if (online.get(uuid) == this) {
						online.remove(uuid);
						JsonObject p = Wire.msg("presence");
						p.addProperty("uuid", uuid);
						p.addProperty("online", false);
						broadcast(p, null);
					}
					if (pending.get(uuid) == this) {
						pending.remove(uuid);
						sendPendingToAdmins();
					}
				}
			}
		}
	}

	private void handle(Conn c, JsonObject m) throws Exception {
		String t = Wire.str(m, "t", "");
		if (!c.authed) {
			switch (t) {
				case "hello" -> {
					if (Wire.num(m, "proto", 0) != Wire.PROTOCOL) {
						deny(c, "Different Deflink version. Update the mod.");
						return;
					}
					c.name = Wire.str(m, "name", "");
					c.uuid = Wire.str(m, "uuid", "").replace("-", "");
					m.addProperty("code", Wire.str(m, "code", ""));
					c.serverId = Long.toHexString(rnd.nextLong()) + Long.toHexString(rnd.nextLong());
					JsonObject ch = Wire.msg("challenge");
					ch.addProperty("serverId", c.serverId);
					ch.addProperty("code", Wire.str(m, "code", ""));
					c.send(ch);
					c.socket.setSoTimeout(30_000);
					pendingCode.put(c, Wire.str(m, "code", ""));
				}
				case "auth" -> {
					if (c.uuid == null || !verify(c.name, c.serverId, c.uuid)) {
						deny(c, "Minecraft account check failed");
						return;
					}
					c.socket.setSoTimeout(0);
					String code = pendingCode.remove(c);
					Member mem = data.members.get(c.uuid);
					if (mem != null) {
						mem.name = c.name;
						admit(c, mem);
					} else if (!backupMode && code != null && code.equalsIgnoreCase(data.code)) {
						pending.put(c.uuid, c);
						c.send(Wire.msg("pending"));
						sendPendingToAdmins();
					} else {
						deny(c, code == null || code.isEmpty() ? "You are not on this team" : "Wrong invite code");
					}
				}
				default -> deny(c, "Log in first");
			}
			return;
		}
		Member me = data.members.get(c.uuid);
		if (me == null) { c.close(); return; }
		switch (t) {
			case "ping_keepalive" -> {}
			case "state", "voice", "typing" -> {
				m.addProperty("from", c.uuid);
				String to = Wire.str(m, "to", null);
				if (to != null) sendTo(to, m); else broadcast(m, c.uuid);
			}
			case "chat" -> {
				m.addProperty("from", c.uuid);
				m.addProperty("name", c.name);
				m.addProperty("id", UUID.randomUUID().toString());
				m.addProperty("time", System.currentTimeMillis());
				synchronized (this) {
					history.add(m);
					while (history.size() > HISTORY_MAX) history.remove(0);
					dirty = true;
				}
				String ch = Wire.str(m, "ch", "team");
				if (ch.equals("team")) broadcast(m, null);
				else { sendTo(ch, m); c.send(m); }
			}
			case "image", "chess" -> {
				m.addProperty("from", c.uuid);
				m.addProperty("name", c.name);
				String to = Wire.str(m, "to", "team");
				if (to.equals("team")) broadcast(m, c.uuid); else sendTo(to, m);
			}
			case "event" -> {
				m.addProperty("from", c.uuid);
				m.addProperty("name", c.name);
				applyEvent(c, m);
				broadcast(m, null);
			}
			case "merge" -> { // a backup host hands back messages written while we were away
				if (me.role == Role.MEMBER) return;
				Set<String> ids = ConcurrentHashMap.newKeySet();
				synchronized (this) {
					for (JsonObject h : history) ids.add(Wire.str(h, "id", ""));
					for (JsonElement e : m.getAsJsonArray("history")) {
						JsonObject h = e.getAsJsonObject();
						if (ids.add(Wire.str(h, "id", ""))) history.add(h);
					}
					history.sort((a, b) -> Long.compare(a.get("time").getAsLong(), b.get("time").getAsLong()));
					dirty = true;
				}
			}
			case "admin" -> admin(c, me, m);
			case "history" -> sendHistory(c, Wire.str(m, "ch", "team"), m.has("before") ? m.get("before").getAsLong() : Long.MAX_VALUE);
			default -> {}
		}
	}

	private final Map<Conn, String> pendingCode = new ConcurrentHashMap<>();

	private void deny(Conn c, String why) {
		JsonObject d = Wire.msg("denied");
		d.addProperty("why", why);
		c.send(d);
		c.close();
	}

	private boolean verify(String name, String serverId, String uuid) {
		try {
			String url = "https://sessionserver.mojang.com/session/minecraft/hasJoined?username="
					+ URLEncoder.encode(name, StandardCharsets.UTF_8) + "&serverId=" + URLEncoder.encode(serverId, StandardCharsets.UTF_8);
			HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			if (r.statusCode() != 200 || r.body().isBlank()) return false;
			JsonObject p = JsonParser.parseString(r.body()).getAsJsonObject();
			return uuid.equalsIgnoreCase(Wire.str(p, "id", ""));
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Session check failed", e);
			return false;
		}
	}

	private void admit(Conn c, Member mem) {
		c.authed = true;
		Conn old = online.put(c.uuid, c);
		if (old != null && old != c) old.close();
		pending.remove(c.uuid);
		c.send(welcome(mem));
		JsonObject p = Wire.msg("presence");
		p.addProperty("uuid", c.uuid);
		p.addProperty("name", c.name);
		p.addProperty("online", true);
		broadcast(p, c.uuid);
		if (mem.role != Role.MEMBER) {
			sendPendingToAdmins();
			c.send(syncMsg());
		}
	}

	private JsonObject welcome(Member mem) {
		JsonObject w = Wire.msg("welcome");
		w.addProperty("team", data.name);
		w.addProperty("role", mem.role.name());
		w.addProperty("backup", backupMode);
		if (mem.role != Role.MEMBER) w.addProperty("code", data.code);
		w.add("members", membersJson());
		JsonArray b = new JsonArray();
		for (String a : data.backups.values()) b.add(a);
		w.add("backups", b);
		w.add("marks", data.marks);
		w.add("stats", data.stats);
		w.add("history", historyTail("team", Long.MAX_VALUE, 200, mem.uuid));
		return w;
	}

	private JsonArray membersJson() {
		JsonArray arr = new JsonArray();
		for (Member mm : data.members.values()) {
			JsonObject o = new JsonObject();
			o.addProperty("uuid", mm.uuid);
			o.addProperty("name", mm.name);
			o.addProperty("role", mm.role.name());
			o.addProperty("online", online.containsKey(mm.uuid));
			arr.add(o);
		}
		return arr;
	}

	private JsonObject syncMsg() {
		JsonObject s = Wire.msg("sync");
		s.add("team", GSON.toJsonTree(data));
		JsonArray h = new JsonArray();
		synchronized (this) { for (JsonObject m : history) h.add(m); }
		s.add("history", h);
		return s;
	}

	private synchronized JsonArray historyTail(String ch, long before, int max, String viewer) {
		List<JsonObject> pick = new ArrayList<>();
		for (int i = history.size() - 1; i >= 0 && pick.size() < max; i--) {
			JsonObject m = history.get(i);
			long time = m.get("time").getAsLong();
			if (time >= before) continue;
			String mch = Wire.str(m, "ch", "team");
			boolean visible = mch.equals("team") ? ch.equals("team")
					: (!ch.equals("team") && (viewer.equals(Wire.str(m, "from", "")) || viewer.equals(mch)));
			if (visible) pick.add(0, m);
		}
		JsonArray a = new JsonArray();
		for (JsonObject m : pick) a.add(m);
		return a;
	}

	private void sendHistory(Conn c, String ch, long before) {
		JsonObject r = Wire.msg("history");
		r.addProperty("ch", ch);
		r.add("messages", historyTail(ch, before, 200, c.uuid));
		c.send(r);
	}

	private void sendPendingToAdmins() {
		JsonObject p = Wire.msg("pending_list");
		JsonArray arr = new JsonArray();
		for (Conn c : pending.values()) {
			JsonObject o = new JsonObject();
			o.addProperty("uuid", c.uuid);
			o.addProperty("name", c.name);
			arr.add(o);
		}
		p.add("list", arr);
		for (Conn c : online.values()) {
			Member m = data.members.get(c.uuid);
			if (m != null && m.role != Role.MEMBER) c.send(p);
		}
	}

	private void admin(Conn c, Member me, JsonObject m) {
		if (me.role == Role.MEMBER) return;
		String op = Wire.str(m, "op", "");
		String target = Wire.str(m, "uuid", "");
		switch (op) {
			case "approve" -> {
				Conn p = pending.remove(target);
				if (p != null) {
					Member nm = new Member(p.uuid, p.name, Role.MEMBER);
					data.members.put(p.uuid, nm);
					dirty = true;
					admit(p, nm);
					membersChanged();
				}
			}
			case "deny" -> {
				Conn p = pending.remove(target);
				if (p != null) deny(p, "The host said no");
				sendPendingToAdmins();
			}
			case "role" -> {
				if (me.role != Role.HOST) return;
				Member t = data.members.get(target);
				if (t != null && t.role != Role.HOST) {
					t.role = "ADMIN".equals(Wire.str(m, "role", "")) ? Role.ADMIN : Role.MEMBER;
					if (t.role == Role.MEMBER) data.backups.remove(t.uuid);
					dirty = true;
					membersChanged();
				}
			}
			case "remove" -> {
				Member t = data.members.get(target);
				if (t == null || t.role == Role.HOST || (t.role == Role.ADMIN && me.role != Role.HOST)) return;
				data.members.remove(target);
				data.backups.remove(target);
				dirty = true;
				Conn tc = online.remove(target);
				if (tc != null) deny(tc, "You were removed from the team");
				membersChanged();
			}
			case "newcode" -> {
				data.code = newCode();
				dirty = true;
				membersChanged();
			}
			case "rename" -> {
				String n = Wire.str(m, "name", "").trim();
				if (!n.isEmpty() && n.length() <= 32) { data.name = n; dirty = true; membersChanged(); }
			}
			case "backup" -> { // an admin tells us their public address so others can fall back to them
				String addr = Wire.str(m, "address", "").trim();
				if (addr.isEmpty()) data.backups.remove(c.uuid); else data.backups.put(c.uuid, addr);
				dirty = true;
				membersChanged();
			}
			default -> {}
		}
	}

	private void membersChanged() {
		JsonObject u = Wire.msg("members");
		u.addProperty("team", data.name);
		u.add("members", membersJson());
		JsonArray b = new JsonArray();
		for (String a : data.backups.values()) b.add(a);
		u.add("backups", b);
		for (Conn c : online.values()) {
			Member m = data.members.get(c.uuid);
			JsonObject copy = u.deepCopy();
			if (m != null && m.role != Role.MEMBER) copy.addProperty("code", data.code);
			if (m != null) copy.addProperty("role", m.role.name());
			c.send(copy);
			if (m != null && m.role != Role.MEMBER) c.send(syncMsg());
		}
	}

	private void applyEvent(Conn c, JsonObject m) {
		String kind = Wire.str(m, "kind", "");
		switch (kind) {
			case "mark" -> {
				String name = Wire.str(m, "target", "");
				JsonArray keep = new JsonArray();
				for (JsonElement e : data.marks) if (!Wire.str(e.getAsJsonObject(), "target", "").equalsIgnoreCase(name)) keep.add(e);
				if (!m.has("remove")) {
					JsonObject mk = new JsonObject();
					mk.addProperty("target", name);
					mk.addProperty("style", Wire.str(m, "style", "TARGET"));
					mk.addProperty("by", c.name);
					keep.add(mk);
				}
				data.marks = keep;
				dirty = true;
			}
			case "stat" -> {
				String what = Wire.str(m, "stat", "");
				if (!what.matches("kills|deaths|pops")) return;
				JsonObject s = data.stats.has(c.uuid) ? data.stats.getAsJsonObject(c.uuid) : new JsonObject();
				s.addProperty(what, Wire.num(s, what, 0) + 1);
				data.stats.add(c.uuid, s);
				m.add("stats", s);
				dirty = true;
			}
			default -> {}
		}
	}

	private void broadcast(JsonObject m, String exceptUuid) {
		for (Map.Entry<String, Conn> e : online.entrySet()) {
			if (!e.getKey().equals(exceptUuid)) e.getValue().send(m);
		}
	}

	private void sendTo(String uuid, JsonObject m) {
		Conn c = online.get(uuid);
		if (c != null) c.send(m);
	}
}
