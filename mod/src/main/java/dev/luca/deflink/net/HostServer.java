package dev.luca.deflink.net;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.util.SafeFiles;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.BindException;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * The team server that runs inside the host's (or a backup admin's) Minecraft.
 * Teammates reach it with just the team code (through free public brokers, see {@link Link}),
 * or directly over TCP if someone set up playit.gg. Everything it knows is saved in config/deflink/team/.
 *
 * Threading: each connection has a reader thread and a writer ({@link Outbox}). All team state
 * is only touched on one "host" thread, so nothing can be changed by two people at once.
 */
public final class HostServer {
	public enum Role { HOST, ADMIN, MEMBER }

	public static final class Member {
		public String uuid, name;
		public Role role;
		/** Their Deflink key, remembered after Mojang confirmed the account once: lets them reconnect instantly. */
		public String pk;

		public Member(String uuid, String name, Role role) {
			this.uuid = uuid; this.name = name; this.role = role;
		}
	}

	/** Saved team data. Admins keep a copy of this so they can take over. */
	public static final class TeamData {
		/** Random, made once: tells two teams apart even if one host makes them one after the other. */
		public String id = "";
		public String name = "My Team";
		/** Team look: an item id for the icon, a colour, and a short tag shown before names (empty = none). */
		public String icon = "minecraft:white_banner", tag = "";
		public int color = 0xE89868;
		public String code = "";
		public String owner = "";
		public Map<String, Member> members = new LinkedHashMap<>();
		public Map<String, String> backups = new LinkedHashMap<>(); // admin uuid -> public address
		/**
		 * Who stands in for whom: the host first, then everyone in the order they were let in (the host can move people).
		 * When the host is away, the highest one online keeps the team going; when copies disagree, the higher one wins.
		 */
		public List<String> order = new ArrayList<>();
		public JsonArray marks = new JsonArray();
		public JsonObject stats = new JsonObject();
		/** Team waypoints: {id, name, x, y, z, dim, srv, by, color}. */
		public JsonArray waypoints = new JsonArray();
		/** Chests teammates opened: key (srv|dim|x,y,z) -> {x,y,z, dim, srv, block, by, time, items:{id:count}}. */
		public JsonObject stash = new JsonObject();
		/** Everything else a team keeps, by kind and id: projects, polls, voice notes, photos, awards (see {@link TeamDocs}). */
		public JsonObject docs = new JsonObject();
		/** This week's counters: {"since": ms, "who": {uuid: {key: n}}}. */
		public JsonObject week = new JsonObject();
		/** Days in a row with at least two of us here at the same time: the last such day, how many, the most ever. */
		public long togetherDay;
		public int together, togetherBest;
		/** How far everybody has read (see {@link ChatOps}). */
		public JsonObject seen = new JsonObject();
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int HISTORY_MAX = 5000;
	static final int MAX_CHAT_CHARS = 2000;
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
	private static final Pattern UUID32 = Pattern.compile("[0-9a-fA-F]{32}");
	private static final Set<String> CHAT_KINDS = Set.of("text", "image", "request", "wheel", "chunk", "invite", "poll", "project", "award", "game", "voice", "sticker", "board", "luck");
	private static volatile HostServer running;

	private final Path dir;
	private final int port;
	private final boolean backupMode;
	private TeamData data;
	private final List<JsonObject> history = new ArrayList<>();
	private final Map<String, Conn> online = new ConcurrentHashMap<>();
	private final Map<String, Conn> pending = new ConcurrentHashMap<>();
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	/** The one thread that owns all team state. */
	private final ScheduledExecutorService host = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "Deflink host");
		t.setDaemon(true);
		return t;
	});
	private ServerSocket server;
	private int boundPort;
	private Link.HostListener link;
	private volatile boolean stopping;
	private boolean dirty;
	/** Something in the team data (not chat) changed: everyone's copy gets refreshed a few seconds later. */
	private boolean copiesStale;
	private long copiesSentAt;
	private final SecureRandom rnd = new SecureRandom();

	private HostServer(Path dir, int port, boolean backupMode) {
		this.dir = dir;
		this.port = port;
		this.backupMode = backupMode;
	}

	public static HostServer running() { return running; }
	public static boolean isRunning() { return running != null && !running.stopping; }
	public boolean isBackupMode() { return backupMode; }
	public int port() { return boundPort; }
	/** Team-code mode: on how many public brokers teammates can reach us (0 = only direct). */
	public int brokersUp() { Link.HostListener l = link; return l == null ? 0 : l.brokersUp(); }
	public boolean usesTeamCode() { return link != null; }
	public int onlineCount() { return online.size(); }
	public TeamData data() { return data; }

	public static Path teamDir() { return Config.dataDir().resolve("team"); }
	public static Path replicaDir() { return Config.dataDir().resolve("team-backup"); }

	/** Throw away my saved team (the one this PC hosts) for good: members, chat, waypoints, everything. */
	public static synchronized void deleteSaved() {
		if (isRunning() && !running.backupMode) stop();
		wipe(teamDir());
	}

	private static void wipe(Path root) {
		if (!Files.isDirectory(root)) return;
		try (var all = Files.walk(root)) {
			for (Path f : all.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not delete the old team", e);
		}
	}

	/** Is there a team saved on this PC that it was hosting? */
	public static boolean hasSaved() { return Files.exists(teamDir().resolve("team.json")); }

	/** Start hosting the saved team (or take over as backup). Without a saved team, the local player gets a new one. */
	public static synchronized String start(boolean backup, String ownerUuid, String ownerName) {
		if (isRunning()) return running.backupMode == backup ? null : "Already hosting";
		int port = Config.get().hostPort;
		if (port < 1 || port > 65535) return "Port must be between 1 and 65535";
		HostServer h = new HostServer(backup ? replicaDir() : teamDir(), port, backup);
		try {
			h.load(ownerUuid, ownerName);
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not load team data", e);
			return "Could not read the saved team data (see log)";
		}
		boolean teamCode = Link.isTeamCode(h.data.code);
		try {
			h.server = new ServerSocket();
			h.server.setReuseAddress(true);
			h.server.bind(new InetSocketAddress(h.port));
		} catch (Exception e) {
			// With a team code the port only matters for direct connections; any free one works for us.
			try { h.server.close(); } catch (Exception ignored) {}
			if (!teamCode) {
				if (e instanceof BindException) return "Port " + port + " is already used by another program";
				DeflinkClient.LOGGER.warn("Could not start team host", e);
				return "Could not open port " + port + ": " + e.getMessage();
			}
			try {
				h.server = new ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress());
			} catch (Exception e2) {
				return "Could not start: " + e2.getMessage();
			}
		}
		h.boundPort = h.server.getLocalPort();
		running = h;
		Thread t = new Thread(h::acceptLoop, "Deflink host accept");
		t.setDaemon(true);
		t.start();
		if (teamCode) h.link = new Link.HostListener(h.data.code, backup, h::startConn);
		h.host.scheduleWithFixedDelay(h::flush, 5, 5, TimeUnit.SECONDS);
		h.host.scheduleWithFixedDelay(h::upkeep, 3, 3, TimeUnit.SECONDS);
		DeflinkClient.LOGGER.info("Team host started on port {} (backup={}, team code={})", h.boundPort, backup, teamCode);
		return null;
	}

	public static void stop() { stop("bye"); }

	/** Close the team for good: everyone is told it's over, and the saved copy is deleted. */
	public static synchronized void disband() {
		stop("disbanded");
		wipe(teamDir());
	}

	/**
	 * @param why "bye" (going offline, a teammate can stand in), "handover" (the real host is back, reconnect at once)
	 *            or "disbanded" (this team is over)
	 */
	public static synchronized void stop(String why) {
		HostServer h = running;
		if (h == null) return;
		h.stopping = true;
		running = null;
		try { h.server.close(); } catch (Exception ignored) {}
		try {
			// save and say goodbye on the host thread, but don't wait forever
			h.host.submit(() -> {
				h.dirty = true;
				h.ops.saveAll();
				h.flush();
				JsonObject bye = Wire.msg("closing");
				bye.addProperty("why", why);
				for (Conn c : h.online.values()) { c.send(bye); if (c.outbox != null) c.outbox.finish(); }
				for (Conn c : h.pending.values()) { c.send(bye); if (c.outbox != null) c.outbox.finish(); }
				if (h.link != null && why.equals("disbanded")) h.link.gone(Ident.seal("gone|" + h.data.code));
			}).get(2, TimeUnit.SECONDS);
			if (!h.online.isEmpty() || why.equals("disbanded")) Thread.sleep(350); // let the goodbyes out
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Team host didn't stop cleanly", e);
		}
		for (Conn c : h.online.values()) c.close();
		for (Conn c : h.pending.values()) c.close();
		if (h.link != null) h.link.stop();
		h.host.shutdownNow();
	}

	/** Every 3 s: who's really here (so nobody shows as offline by mistake), fresh copies, the weekly awards. */
	private void upkeep() {
		try {
			if (!online.isEmpty() && ++upkeepRuns % 4 == 0) {
				JsonObject r = Wire.msg("roster");
				JsonArray on = new JsonArray();
				for (String u : online.keySet()) on.add(u);
				r.add("on", on);
				broadcast(r, null);
			}
			long now = System.currentTimeMillis();
			if (copiesStale && now - copiesSentAt > 20_000 && !online.isEmpty()) {
				copiesStale = false;
				copiesSentAt = now;
				JsonObject sy = Wire.msg("sync");
				sy.add("team", GSON.toJsonTree(data));
				byte[] f = Wire.encode(sy);
				for (Conn c : online.values()) if (!c.uuid.equals(data.owner)) c.sendFrame(f, Outbox.BULK);
			}
			if (!backupMode) docs.weekly(now);
			together(java.time.LocalDate.now().toEpochDay());
			ops.tick();
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Team upkeep", e);
		}
	}

	private int upkeepRuns;
	private final TeamDocs docs = new TeamDocs(this);
	private final ChatOps ops = new ChatOps(this);

	/** For {@link TeamDocs}: something changed that must be saved and copied. */
	void touched() { dirty = true; copiesStale = true; }

	/** Only the chat changed: saved, but the copies don't need the whole team data again. */
	void chatTouched() { dirty = true; }
	List<JsonObject> history() { return history; }
	TeamDocs docs() { return docs; }
	ChatOps ops() { return ops; }
	Path dataDir() { return dir; }
	boolean isOnline(String uuid) { return online.containsKey(uuid); }
	void tellOne(String uuid, JsonObject m) { sendTo(uuid, m); }
	void tellAll(JsonObject m) { broadcast(m, null); }

	int rankOf(String uuid) { return rank(uuid); }

	JsonArray teamOrder() { JsonArray a = new JsonArray(); for (String u : data.order) a.add(u); return a; }

	/** Run on the host thread; a bad message can never take the host down. */
	private void exec(Runnable r) {
		if (host.isShutdown()) return;
		try {
			host.execute(() -> {
				try {
					r.run();
				} catch (Exception e) {
					DeflinkClient.LOGGER.warn("Team host error", e);
				}
			});
		} catch (Exception ignored) {
			// shutting down
		}
	}

	// ------------------------------------------------------------------ storage

	private void load(String ownerUuid, String ownerName) throws Exception {
		Files.createDirectories(dir);
		Path tf = dir.resolve("team.json");
		if (Files.exists(tf)) {
			try {
				data = GSON.fromJson(Files.readString(tf), TeamData.class);
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("team.json is damaged, keeping a copy and starting fresh", e);
				SafeFiles.quarantine(tf);
				data = null;
			}
		}
		if (data == null) data = new TeamData();
		if (data.members == null) data.members = new LinkedHashMap<>();
		data.members.values().removeIf(m -> m == null || m.uuid == null || m.role == null);
		if (data.backups == null) data.backups = new LinkedHashMap<>();
		if (data.marks == null) data.marks = new JsonArray();
		if (data.stats == null) data.stats = new JsonObject();
		if (data.waypoints == null) data.waypoints = new JsonArray();
		if (data.stash == null) data.stash = new JsonObject();
		if (data.docs == null) data.docs = new JsonObject();
		if (data.week == null) data.week = new JsonObject();
		if (data.seen == null) data.seen = new JsonObject();
		if (data.id == null || !data.id.matches("[0-9a-f]{16}")) data.id = String.format("%016x", rnd.nextLong());
		if (!backupMode && (data.owner == null || data.owner.isEmpty())) {
			data.owner = ownerUuid;
			data.name = ownerName + "'s team";
		}
		if (!backupMode) data.members.put(ownerUuid, new Member(ownerUuid, ownerName, Role.HOST));
		if (!backupMode && !Link.isTeamCode(data.code)) data.code = Link.newCode();
		if (data.code == null) data.code = "";
		fixOrder();
		Path hf = dir.resolve("history.json");
		if (Files.exists(hf)) {
			try {
				JsonArray arr = JsonParser.parseString(Files.readString(hf)).getAsJsonArray();
				for (JsonElement e : arr) if (e.isJsonObject() && validHistory(e.getAsJsonObject())) history.add(e.getAsJsonObject());
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("history.json is damaged, keeping a copy and starting fresh", e);
				SafeFiles.quarantine(hf);
				history.clear();
			}
		}
		dirty = true;
	}

	/** One copy of the team per day (the last 7 days are kept), in case something goes really wrong. */
	private void dailyBackup() {
		try {
			String day = java.time.LocalDate.now().toString();
			Path root = dir.resolve("backups"), d = root.resolve(day);
			if (Files.exists(d)) return;
			Files.createDirectories(d);
			Files.copy(dir.resolve("team.json"), d.resolve("team.json"));
			Files.copy(dir.resolve("history.json"), d.resolve("history.json"));
			try (var list = Files.list(root)) {
				List<Path> days = new ArrayList<>(list.filter(Files::isDirectory).sorted().toList());
				while (days.size() > 7) {
					Path old = days.remove(0);
					try (var fs = Files.list(old)) { for (Path f : fs.toList()) Files.deleteIfExists(f); }
					Files.deleteIfExists(old);
				}
			}
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Daily backup failed", e);
		}
	}

	/** Keeps the stand-in order complete and sane: owner first, every member once, nobody who left. */
	private void fixOrder() {
		if (data.order == null) data.order = new ArrayList<>();
		List<String> o = new ArrayList<>();
		if (data.owner != null && data.members.containsKey(data.owner)) o.add(data.owner);
		for (String u : data.order) if (u != null && data.members.containsKey(u) && !o.contains(u)) o.add(u);
		for (String u : data.members.keySet()) if (!o.contains(u)) o.add(u);
		data.order = o;
	}

	/** 0 = the host, 1 = first stand-in... (members not found go last). */
	private int rank(String uuid) {
		int i = data.order.indexOf(uuid);
		return i < 0 ? Integer.MAX_VALUE : i;
	}

	private int rankByName(String name) {
		for (Member m : data.members.values()) if (m.name.equalsIgnoreCase(name)) return rank(m.uuid);
		return Integer.MAX_VALUE;
	}

	private static boolean validHistory(JsonObject h) {
		return !Wire.str(h, "id", "").isEmpty() && Wire.lng(h, "time", -1) > 0;
	}

	private void flush() {
		if (!dirty) return;
		dirty = false;
		try {
			SafeFiles.writeString(dir.resolve("team.json"), GSON.toJson(data));
			JsonArray arr = new JsonArray();
			for (JsonObject m : history) arr.add(m);
			SafeFiles.writeString(dir.resolve("history.json"), arr.toString());
			dailyBackup();
		} catch (Exception e) {
			dirty = true;
			DeflinkClient.LOGGER.warn("Could not save team data", e);
		}
	}

	// ------------------------------------------------------------ my own copy

	/** The copy every teammate keeps (so they can stand in as host). Kept up to date as messages arrive. */
	private static final List<JsonObject> REPLICA = new ArrayList<>();
	private static volatile boolean replicaDirty;
	private static long replicaSavedAt;

	private static String replicaId;

	private static void loadReplica() {
		if (replicaId != null) return;
		replicaId = "";
		REPLICA.clear();
		try {
			Path tf = replicaDir().resolve("team.json"), hf = replicaDir().resolve("history.json");
			if (Files.exists(tf)) replicaId = Wire.str(JsonParser.parseString(Files.readString(tf)).getAsJsonObject(), "id", "");
			if (!replicaId.isEmpty() && Files.exists(hf))
				for (JsonElement e : JsonParser.parseString(Files.readString(hf)).getAsJsonArray()) if (e.isJsonObject()) REPLICA.add(e.getAsJsonObject());
		} catch (Exception e) {
			replicaId = "";
			REPLICA.clear();
		}
	}

	/** The code of the team I have a copy of ("" = none). */
	public static synchronized String replicaCode() {
		try {
			Path tf = replicaDir().resolve("team.json");
			return Files.exists(tf) ? Wire.str(JsonParser.parseString(Files.readString(tf)).getAsJsonObject(), "code", "") : "";
		} catch (Exception e) {
			return "";
		}
	}

	/** Time of the newest message in my copy of this team (0 = I have no copy): the host only sends what came after. */
	public static synchronized long replicaNewest(String teamId) {
		loadReplica();
		return teamId.isEmpty() || !teamId.equals(replicaId) || REPLICA.isEmpty() ? 0 : Wire.lng(REPLICA.get(REPLICA.size() - 1), "time", 0);
	}

	/** The host sent team data, and maybe messages I didn't have yet: save them. */
	public static synchronized void saveReplica(JsonObject team, JsonArray hist) {
		if (isRunning() || team == null) return; // while standing in, the running host owns these files
		loadReplica();
		try {
			String id = Wire.str(team, "id", "");
			if (!id.equals(replicaId)) { REPLICA.clear(); wipe(replicaDir()); } // a different team: nothing of the old one stays
			replicaId = id;
			SafeFiles.writeString(replicaDir().resolve("team.json"), team.toString());
			if (hist != null) {
				ChatOps.merge(REPLICA, hist);
				while (REPLICA.size() > HISTORY_MAX) REPLICA.remove(0);
				replicaDirty = true;
			}
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not save the team copy", e);
		}
	}

	/** Left the team: my copy of it goes too. */
	public static synchronized void deleteReplica() {
		if (isRunning() && running.backupMode) stop("bye");
		REPLICA.clear();
		replicaId = "";
		replicaDirty = false;
		wipe(replicaDir());
	}

	/** A new message, or a new version of one, arrived: add it to my copy (saved a few seconds later). */
	public static void replicaAdd(JsonObject msg) { COPIER.execute(() -> addToCopy(msg)); }

	/** Called every tick: writes the copy now and then, never on the game's thread. */
	public static void replicaFlush() {
		if (!replicaDirty || copying) return;
		copying = true;
		COPIER.execute(() -> { try { flushCopy(); } finally { copying = false; } });
	}

	private static volatile boolean copying;
	private static final java.util.concurrent.ExecutorService COPIER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Deflink team copy");
		t.setDaemon(true);
		return t;
	});

	private static synchronized void addToCopy(JsonObject msg) {
		if (isRunning() || Wire.str(msg, "id", "").isEmpty()) return;
		loadReplica();
		if (replicaId.isEmpty()) return; // the first copy hasn't arrived yet and will include this
		String id = Wire.str(msg, "id", "");
		int at = -1;
		if (msg.has("up")) for (int i = REPLICA.size() - 1; i >= 0 && at < 0; i--) if (Wire.str(REPLICA.get(i), "id", "").equals(id)) at = i;
		if (at >= 0) REPLICA.set(at, msg);
		else if (!msg.has("up")) REPLICA.add(msg);
		while (REPLICA.size() > HISTORY_MAX) REPLICA.remove(0);
		replicaDirty = true;
	}

	private static synchronized void flushCopy() {
		long now = System.currentTimeMillis();
		if (!replicaDirty || isRunning() || now - replicaSavedAt < 10_000) return;
		replicaSavedAt = now;
		try {
			JsonArray arr = new JsonArray();
			for (JsonObject m : REPLICA) arr.add(m);
			SafeFiles.writeString(replicaDir().resolve("history.json"), arr.toString());
			replicaDirty = false;
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not save the team copy", e);
		}
	}

	/** What happened while I stood in as host: messages since then, plus waypoints, marks and chests. */
	public static JsonObject replicaSince(long since) {
		JsonObject out = new JsonObject();
		JsonArray hist = new JsonArray();
		try {
			Path hf = replicaDir().resolve("history.json");
			if (Files.exists(hf)) for (JsonElement e : JsonParser.parseString(Files.readString(hf)).getAsJsonArray())
				if (e.isJsonObject() && Math.max(Wire.lng(e.getAsJsonObject(), "time", 0), Wire.lng(e.getAsJsonObject(), "up", 0)) >= since) hist.add(e);
			Path tf = replicaDir().resolve("team.json");
			if (Files.exists(tf)) {
				JsonObject t = JsonParser.parseString(Files.readString(tf)).getAsJsonObject();
				JsonObject team = new JsonObject();
				for (String k : new String[]{"id", "waypoints", "marks", "stash", "docs"}) if (t.has(k)) team.add(k, t.get(k));
				out.add("team", team);
			}
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not read the team copy", e);
		}
		out.add("history", hist);
		return out;
	}

	// --------------------------------------------------------------- networking

	private void acceptLoop() {
		while (!stopping) {
			try {
				Socket s = server.accept();
				if (online.size() + pending.size() > 64) { s.close(); continue; }
				s.setKeepAlive(true);
				s.setTcpNoDelay(true);
				startConn(Pipe.of(s));
			} catch (Exception e) {
				if (!stopping) DeflinkClient.LOGGER.debug("accept failed", e);
			}
		}
	}

	/** A new teammate connection (TCP or through a broker). */
	private void startConn(Pipe p) {
		if (stopping || online.size() + pending.size() > 64) { p.close(); return; }
		try { p.timeout(30_000); } catch (Exception ignored) {}
		Conn c = new Conn(p);
		Thread t = new Thread(c::run, "Deflink host conn");
		t.setDaemon(true);
		t.start();
	}

	private final class Conn {
		final Pipe socket;
		Outbox outbox;
		String uuid, name, serverId, code, pk, inst;
		/** They proved with their remembered key that they're the same player as last time. */
		boolean quick, verifying, versionMismatch;
		volatile boolean authed;
		volatile boolean closed;
		/** Told why they can't join; the line is hung up a moment later so the reason arrives. */
		volatile boolean denied;
		// flood protection: 600 burst, 300 per second (video doesn't count, its lane limits itself)
		double tokens = 600;
		long lastRefill = System.nanoTime();

		Conn(Pipe p) { this.socket = p; }

		void send(JsonObject m) {
			Outbox o = outbox;
			if (o != null) o.send(m);
		}

		void sendFrame(byte[] f) { sendFrame(f, Outbox.NORMAL); }

		void sendFrame(byte[] f, int lane) {
			Outbox o = outbox;
			if (o != null) o.sendFrame(f, lane);
		}

		void close() {
			closed = true;
			Outbox o = outbox;
			if (o != null) o.close();
			socket.close();
		}

		long syncedAt;

		void sendFrameJson(JsonObject m, int lane) {
			try { sendFrame(Wire.encode(m), lane); } catch (Exception ignored) {}
		}

		boolean allow() {
			long now = System.nanoTime();
			tokens = Math.min(600, tokens + (now - lastRefill) / 1e9 * 300);
			lastRefill = now;
			if (tokens < 1) return false;
			tokens -= 1;
			return true;
		}

		void run() {
			try {
				Wire.Reader in = new Wire.Reader(new DataInputStream(new BufferedInputStream(socket.in(), 32768)));
				outbox = new Outbox(new DataOutputStream(new BufferedOutputStream(socket.out(), 32768)), "Deflink host send", this::close);
				while (!stopping && !closed) {
					Object got = in.next(authed ? Wire.MAX_FRAME : Wire.MAX_FRAME_UNAUTHED);
					if (got instanceof Wire.Bin b) {
						if (authed) relay(this, b);
						continue;
					}
					JsonObject m = (JsonObject) got;
					String t = Wire.str(m, "t", "");
					if (t.equals(Wire.KEEPALIVE)) continue;
					if (!authed) {
						if (!preAuth(this, t, m)) break;
					} else if (allow()) {
						exec(() -> handle(this, m));
					}
				}
			} catch (Exception e) {
				if (!Wire.isEof(e)) DeflinkClient.LOGGER.debug("connection closed", e);
			} finally {
				if (!denied) close();
				exec(() -> onClosed(this));
			}
		}
	}

	/** Pass a binary frame on without unpacking it (runs on the sender's thread, so video never waits for anything else). */
	private void relay(Conn c, Wire.Bin b) {
		if (c.closed || online.get(c.uuid) != c || b.kind() != Wire.BIN_VIDEO) return;
		b.stamp(c.uuid);
		String to = b.to();
		if (to.equals(Wire.EVERYONE)) {
			for (Map.Entry<String, Conn> e : online.entrySet()) if (!e.getKey().equals(c.uuid)) e.getValue().sendFrame(b.frame, Outbox.VIDEO);
		} else {
			Conn t = online.get(to);
			if (t != null) t.sendFrame(b.frame, Outbox.VIDEO);
		}
	}

	/** Login steps; runs on the connection's own thread (the account check can be slow). Returns false to hang up. */
	private boolean preAuth(Conn c, String t, JsonObject m) throws Exception {
		switch (t) {
			case "hello" -> {
				if (Wire.num(m, "proto", 0) != Wire.PROTOCOL) {
					c.versionMismatch = true;
					deny(c, "Different Deflink version than the host. Everyone needs the same version (host: " + Version.value + ").");
					return false;
				}
				String name = Wire.str(m, "name", "");
				String uuid = Wire.str(m, "uuid", "").replace("-", "").toLowerCase();
				if (!NAME.matcher(name).matches() || !UUID32.matcher(uuid).matches()) {
					deny(c, "Bad login");
					return false;
				}
				c.name = name;
				c.uuid = uuid;
				c.code = Wire.str(m, "code", "").trim();
				c.pk = Wire.str(m, "pk", "");
				c.inst = Wire.str(m, "inst", "");
				if (c.pk.length() > 120) c.pk = "";
				c.serverId = Long.toHexString(rnd.nextLong()) + Long.toHexString(rnd.nextLong());
				Member known = data.members.get(uuid);
				JsonObject ch = Wire.msg("challenge");
				ch.addProperty("serverId", c.serverId);
				// someone we checked before only has to sign: no waiting for Mojang
				c.quick = known != null && known.pk != null && !c.pk.isEmpty() && known.pk.equals(c.pk);
				ch.addProperty("quick", c.quick);
				// and we prove who we are, so a copycat with the team code can't pose as the host
				ch.add("proof", Ident.sign("deflink-host|" + Wire.str(m, "nonce", "") + "|" + c.serverId));
				c.send(ch);
				return true;
			}
			case "probe" -> { // "is the host there?" from a backup host
				c.send(Wire.msg("here")); // the asker may log in on this same line, or just hang up
				return true;
			}
			case "update_get" -> { // a teammate with the code wants our Deflink version (works even when versions don't match)
				sendUpdate(c, Wire.str(m, "nonce", ""));
				return false;
			}
			case "auth" -> {
				if (c.uuid == null) { deny(c, "Log in first"); return false; }
				if (c.verifying) return true;
				c.verifying = true;
				boolean signed = !c.pk.isEmpty() && Ident.check(c.pk, "deflink-login|" + c.serverId, Wire.str(m, "sig", ""));
				if (!signed) c.pk = "";
				Boolean ok = c.quick && signed ? Boolean.TRUE : verify(c.name, c.serverId, c.uuid);
				c.socket.timeout(HOST_SILENCE_MS); // the other side sends a keepalive every 4 s
				exec(() -> finishAuth(c, ok));
				return true;
			}
			default -> {
				if (c.verifying) return true; // sent a moment too early: ignore
				// a line we already gave up on: ask them to connect again (not a "no")
				c.send(Wire.msg("expired"));
				c.denied = true;
				host.schedule(c::close, 500, TimeUnit.MILLISECONDS);
				return false;
			}
		}
	}

	/** Our own jar, signed, so they can check it really comes from their host. */
	private void sendUpdate(Conn c, String nonce) throws Exception {
		JsonObject u = Wire.msg("update");
		Path jar = Version.jar;
		if (jar == null || !Files.isRegularFile(jar) || Files.size(jar) > 8_800_000 || backupMode || !Version.hostUpdates) u.addProperty("error", "The host can't share its version");
		else {
			byte[] d = Files.readAllBytes(jar);
			u.addProperty("ver", Version.value);
			u.add("proof", Ident.sign(updateText(nonce, Version.value, d)));
			u.addProperty("data", java.util.Base64.getEncoder().encodeToString(d));
		}
		c.denied = true; // the line stays up until it's sent
		c.sendFrameJson(u, Outbox.BULK);
		host.schedule(c::close, 120, TimeUnit.SECONDS);
	}

	static String updateText(String nonce, String ver, byte[] jar) throws Exception {
		return "deflink-update|" + nonce + "|" + ver + "|" + java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(jar));
	}

	/** Silence longer than this means they're gone. */
	private static final int HOST_SILENCE_MS = 22_000;

	private void finishAuth(Conn c, Boolean verified) {
		if (c.closed) return;
		if (verified == null) {
			// Mojang is down or blocked on this PC: people already in the team still get in (they have the team key);
			// new people have to try again later
			Member known = data.members.get(c.uuid);
			if (known == null || known.pk != null && !known.pk.equals(c.pk)) { denyForNow(c, "Mojang's account check isn't reachable right now. Trying again..."); return; }
			DeflinkClient.LOGGER.info("Let {} in without the Mojang check (already a member, Mojang unreachable)", c.name);
		} else if (!verified) { denyForNow(c, "Mojang couldn't confirm your account. Trying again... (if it keeps failing, restart Minecraft)"); return; }
		Member mem = data.members.get(c.uuid);
		if (mem != null) {
			mem.name = c.name;
			if (Boolean.TRUE.equals(verified) && !c.pk.isEmpty() && !c.pk.equals(mem.pk)) { mem.pk = c.pk; dirty = true; }
			admit(c, mem);
		} else if (!backupMode && !c.code.isEmpty() && c.code.equalsIgnoreCase(data.code)
				&& PRE_APPROVED.containsKey(c.uuid) && System.currentTimeMillis() - PRE_APPROVED.get(c.uuid) < 15 * 60_000L) {
			// the host already let them in from the team list
			PRE_APPROVED.remove(c.uuid);
			Member nm = new Member(c.uuid, c.name, Role.MEMBER);
			nm.pk = c.pk.isEmpty() ? null : c.pk;
			data.members.put(c.uuid, nm);
			fixOrder();
			dirty = true;
			admit(c, nm);
			membersChanged();
		} else if (!backupMode && !c.code.isEmpty() && c.code.equalsIgnoreCase(data.code)) {
			Conn old = pending.put(c.uuid, c);
			if (old != null && old != c) old.close();
			c.send(Wire.msg("pending"));
			sendPendingToAdmins();
		} else {
			deny(c, c.code.isEmpty() ? "You are not on this team. Ask for the invite code." : "Wrong invite code");
		}
	}

	/** Players the host already said yes to from the team list (valid 15 minutes). */
	private static final Map<String, Long> PRE_APPROVED = new ConcurrentHashMap<>();

	public static void preApprove(String uuid) { PRE_APPROVED.put(uuid, System.currentTimeMillis()); }

	/** Counts days on which we were here together. */
	void together(long day) {
		if (online.size() < 2 || data.togetherDay == day) return;
		data.together = data.togetherDay == day - 1 ? data.together + 1 : 1;
		data.togetherDay = day;
		data.togetherBest = Math.max(data.togetherBest, data.together);
		dirty = true;
		JsonObject m = Wire.msg("streak");
		m.addProperty("n", data.together);
		m.addProperty("best", data.togetherBest);
		tellAll(m);
	}

	/** A missed day ends it. */
	private int streak() { return data.togetherDay >= java.time.LocalDate.now().toEpochDay() - 1 ? data.together : 0; }

	String nameOf(String uuid) { Member m = data.members.get(uuid); return m == null ? "?" : m.name; }
	List<String> here() { return new ArrayList<>(online.keySet()); }

	private void onClosed(Conn c) {
		if (c.uuid == null) return;
		if (online.get(c.uuid) == c) {
			online.remove(c.uuid);
			JsonObject p = Wire.msg("presence");
			p.addProperty("uuid", c.uuid);
			p.addProperty("online", false);
			broadcast(p, null);
		}
		if (pending.get(c.uuid) == c) {
			pending.remove(c.uuid);
			sendPendingToAdmins();
		}
	}

	private void handle(Conn c, JsonObject m) {
		if (c.closed || online.get(c.uuid) != c) return;
		Member me = data.members.get(c.uuid);
		if (me == null) { c.close(); return; }
		String t = Wire.str(m, "t", "");
		switch (t) {
			case "state", "voice", "typing", "share", "ctl", "schem", "call", "p2p", "bshare", "game", "win" -> {
				m.addProperty("from", c.uuid);
				String to = Wire.str(m, "to", null);
				if (to != null) sendTo(to, m); else broadcast(m, c.uuid);
			}
			case "chat" -> {
				String text = Wire.str(m, "text", "").trim();
				String kind = Wire.str(m, "kind", "text");
				if (!CHAT_KINDS.contains(kind)) return;
				if (text.isEmpty() && kind.equals("text")) return;
				if (text.length() > MAX_CHAT_CHARS) text = text.substring(0, MAX_CHAT_CHARS);
				// chat lines are small (pictures go separately); a shared 3D chunk is packed but bigger
				if (m.toString().length() > (kind.equals("chunk") ? 96_000 : 16_000)) return;
				String ch = Wire.str(m, "ch", "team");
				if (!ch.equals("team") && !data.members.containsKey(ch)) return;
				m.addProperty("text", text);
				m.addProperty("from", c.uuid);
				m.addProperty("name", c.name);
				m.addProperty("id", UUID.randomUUID().toString());
				m.addProperty("time", System.currentTimeMillis());
				if (!ops.check(m, kind, c.uuid)) return;
				history.add(m);
				ops.trim(HISTORY_MAX);
				dirty = true;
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
				if (!applyEvent(c, m)) return;
				broadcast(m, null);
			}
			case "merge" -> { // a stand-in host hands back what happened while we were away
				if (!m.has("history") || !m.get("history").isJsonArray()) return;
				// only what belongs to this team (a stand-in may still hold an older one)
				if (!m.has("team") || !data.id.equals(Wire.str(m.getAsJsonObject("team"), "id", ""))) return;
				if (m.has("team") && m.get("team").isJsonObject()) mergeTeam(m.getAsJsonObject("team"));
				if (ChatOps.merge(history, m.getAsJsonArray("history"))) {
					ops.trim(HISTORY_MAX);
					dirty = true;
				}
			}
			case "cop", "seen", "board" -> ops.handle(c.uuid, me, m, o -> c.sendFrameJson(o, Outbox.NORMAL));
			case "leave" -> {
				// they left on purpose: take them off the list for everyone (the host can't leave its own team)
				if (me.role == Role.HOST) return;
				data.members.remove(me.uuid);
				data.backups.remove(me.uuid);
				fixOrder();
				dirty = true;
				online.remove(me.uuid);
				JsonObject p = Wire.msg("presence");
				p.addProperty("uuid", me.uuid);
				p.addProperty("online", false);
				broadcast(p, null);
				membersChanged();
				c.close();
			}
			case "admin" -> admin(c, me, m);
			case "sync_req" -> {
				// everyone keeps a copy, so anyone in the stand-in order can keep the team going: send what theirs is missing
				if (c.uuid.equals(data.owner)) return;
				long now = System.currentTimeMillis();
				if (now - c.syncedAt < 30_000) return;
				c.syncedAt = now;
				c.sendFrameJson(syncMsg(c.uuid, Wire.lng(m, "since", 0)), Outbox.BULK);
			}
			case "doc", "count", "blob_put", "blob_get" -> docs.handle(c.uuid, me, m, o -> c.sendFrameJson(o, Outbox.NORMAL));
			case "history" -> sendHistory(c, Wire.str(m, "ch", "team"), Wire.lng(m, "before", Long.MAX_VALUE));
			default -> {}
		}
	}

	/**
	 * Waypoints, marks and chest records written while someone else was hosting. New ones are added; when both
	 * copies have the same one, the version by the higher-ranked teammate wins (same rank: the newer one).
	 */
	private void mergeTeam(JsonObject t) {
		data.waypoints = mergeList(data.waypoints, t.get("waypoints"), "id");
		data.marks = mergeList(data.marks, t.get("marks"), "target");
		if (t.has("docs") && t.get("docs").isJsonObject()) docs.merge(t.getAsJsonObject("docs"));
		if (t.has("stash") && t.get("stash").isJsonObject()) {
			for (Map.Entry<String, JsonElement> e : t.getAsJsonObject("stash").entrySet()) {
				if (!e.getValue().isJsonObject() || e.getKey().length() > 200) continue;
				JsonObject in = e.getValue().getAsJsonObject();
				JsonElement cur = data.stash.get(e.getKey());
				if (cur == null || !cur.isJsonObject() || wins(in, cur.getAsJsonObject())) data.stash.add(e.getKey(), in);
			}
			while (data.stash.size() > 2000) data.stash.remove(data.stash.keySet().iterator().next());
		}
		dirty = true;
	}

	private JsonArray mergeList(JsonArray mine, JsonElement theirs, String key) {
		if (theirs == null || !theirs.isJsonArray()) return mine;
		Map<String, JsonObject> byKey = new LinkedHashMap<>();
		for (JsonElement e : mine) if (e.isJsonObject()) byKey.put(Wire.str(e.getAsJsonObject(), key, ""), e.getAsJsonObject());
		for (JsonElement e : theirs.getAsJsonArray()) {
			if (!e.isJsonObject()) continue;
			JsonObject in = e.getAsJsonObject();
			String k = Wire.str(in, key, "");
			if (k.isEmpty() || k.length() > 64 || in.toString().length() > 2000) continue;
			JsonObject cur = byKey.get(k);
			if (cur == null || wins(in, cur)) byKey.put(k, in);
		}
		JsonArray out = new JsonArray();
		for (JsonObject o : byKey.values()) out.add(o);
		while (out.size() > 500) out.remove(0);
		return out;
	}

	/** Does the incoming copy beat ours? Higher-ranked author first, then newer. */
	private boolean wins(JsonObject in, JsonObject cur) {
		int ri = rankByName(Wire.str(in, "by", "")), rc = rankByName(Wire.str(cur, "by", ""));
		if (ri != rc) return ri < rc;
		return Wire.lng(in, "time", 0) > Wire.lng(cur, "time", 0);
	}

	private void deny(Conn c, String why) { deny(c, why, false); }

	/** Not a "no": their Deflink tries again by itself. */
	private void denyForNow(Conn c, String why) { deny(c, why, true); }

	private void deny(Conn c, String why, boolean retry) {
		JsonObject d = Wire.msg("denied");
		d.addProperty("why", why);
		if (retry) d.addProperty("retry", true);
		if (c.versionMismatch) d.addProperty("ver", Version.value);
		c.denied = true;
		c.closed = true;
		Outbox o = c.outbox;
		if (o != null) o.send(d);
		// give the writer a moment to deliver the reason before hanging up
		try {
			host.schedule(c::close, 500, TimeUnit.MILLISECONDS);
		} catch (Exception e) {
			c.close();
		}
	}

	/** Only for automated tests: replaces the Mojang account check. Never set in the game. */
	static java.util.function.BiPredicate<String, String> testVerifier;

	/** null = Mojang couldn't be reached (not a "no"). */
	private Boolean verify(String name, String serverId, String uuid) {
		if (testVerifier != null) return testVerifier.test(name, uuid);
		String url = "https://sessionserver.mojang.com/session/minecraft/hasJoined?username="
				+ URLEncoder.encode(name, StandardCharsets.UTF_8) + "&serverId=" + URLEncoder.encode(serverId, StandardCharsets.UTF_8);
		Exception last = null;
		for (int attempt = 0; attempt < 3; attempt++) {
			try {
				if (attempt > 0) Thread.sleep(700L * attempt);
				HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8)).GET().build(),
						HttpResponse.BodyHandlers.ofString());
				if (r.statusCode() == 200 && !r.body().isBlank()) {
					JsonObject p = JsonParser.parseString(r.body()).getAsJsonObject();
					return uuid.equalsIgnoreCase(Wire.str(p, "id", ""));
				}
				if (r.statusCode() == 204 || r.statusCode() == 200) return false; // Mojang says: not this account
				last = new IllegalStateException("HTTP " + r.statusCode()); // 429 / 5xx: try again
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return null;
			} catch (Exception e) {
				last = e;
			}
		}
		DeflinkClient.LOGGER.warn("Session check failed (Mojang unreachable): {}", String.valueOf(last));
		return null;
	}

	private void admit(Conn c, Member mem) {
		c.authed = true;
		Conn old = online.put(c.uuid, c);
		if (old != null && old != c) {
			// the same account in a second Minecraft: tell the first one to stay out, or they'd kick each other forever
			if (old.inst != null && !old.inst.isEmpty() && !old.inst.equals(c.inst)) {
				old.send(Wire.msg("elsewhere"));
				old.closed = true;
				host.schedule(old::close, 500, TimeUnit.MILLISECONDS);
			} else old.close();
		}
		pending.remove(c.uuid, c);
		c.send(welcome(mem));
		JsonObject p = Wire.msg("presence");
		p.addProperty("uuid", c.uuid);
		p.addProperty("name", c.name);
		p.addProperty("online", true);
		broadcast(p, c.uuid);
		if (mem.role != Role.MEMBER) sendPendingToAdmins();
		// (their Deflink now asks for whatever its copy of the team is missing, see "sync_req")
	}

	private JsonObject welcome(Member mem) {
		JsonObject w = Wire.msg("welcome");
		w.addProperty("team", data.name);
		styleInto(w);
		w.addProperty("role", mem.role.name());
		w.addProperty("backup", backupMode);
		w.addProperty("streak", streak());
		w.addProperty("streakBest", data.togetherBest);
		w.addProperty("code", data.code);
		w.addProperty("id", data.id);
		w.addProperty("ver", Version.value);
		w.addProperty("clock", System.currentTimeMillis());
		w.add("docs", data.docs.deepCopy());
		w.add("week", data.week.deepCopy());
		w.add("members", membersJson());
		JsonArray b = new JsonArray();
		for (String a : data.backups.values()) b.add(a);
		w.add("backups", b);
		w.add("marks", data.marks.deepCopy());
		w.add("stats", data.stats.deepCopy());
		w.add("waypoints", data.waypoints.deepCopy());
		w.add("stash", data.stash.deepCopy());
		w.add("history", historyTail("team", Long.MAX_VALUE, 200, mem.uuid));
		w.add("pins", ops.pins(mem.uuid));
		w.add("seen", ops.seenFor(mem.uuid));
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
			o.addProperty("rank", rank(mm.uuid));
			arr.add(o);
		}
		return arr;
	}

	/** Everything a teammate needs to stand in as host: team data and every message they're allowed to read. */
	private JsonObject syncMsg(String viewer, long since) {
		JsonObject s = Wire.msg("sync");
		s.add("team", GSON.toJsonTree(data));
		JsonArray h = new JsonArray();
		for (JsonObject m : history) {
			if (Wire.lng(m, "time", 0) <= since && Wire.lng(m, "up", 0) <= since) continue;
			String ch = Wire.str(m, "ch", "team");
			if (ch.equals("team") || ch.equals(viewer) || Wire.str(m, "from", "").equals(viewer)) h.add(m);
		}
		s.add("history", h);
		return s;
	}

	private JsonArray historyTail(String ch, long before, int max, String viewer) {
		List<JsonObject> pick = new ArrayList<>();
		for (int i = history.size() - 1; i >= 0 && pick.size() < max; i--) {
			JsonObject m = history.get(i);
			long time = Wire.lng(m, "time", 0);
			if (time >= before) continue;
			String mch = Wire.str(m, "ch", "team");
			String from = Wire.str(m, "from", "");
			boolean visible;
			if (mch.equals("team")) visible = ch.equals("team");
			else visible = !ch.equals("team")
					&& ((viewer.equals(from) && ch.equals(mch)) || (viewer.equals(mch) && ch.equals(from)));
			if (visible) pick.add(0, m);
		}
		JsonArray a = new JsonArray();
		for (JsonObject m : pick) a.add(m);
		return a;
	}

	private void sendHistory(Conn c, String ch, long before) {
		JsonObject r = Wire.msg("history");
		r.addProperty("ch", ch);
		r.add("messages", historyTail(ch, before, 100, c.uuid));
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
				if (p != null && !p.closed) {
					Member nm = new Member(p.uuid, p.name, Role.MEMBER);
					nm.pk = p.pk.isEmpty() ? null : p.pk;
					data.members.put(p.uuid, nm);
					fixOrder();
					dirty = true;
					admit(p, nm);
					membersChanged();
				} else {
					sendPendingToAdmins();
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
				fixOrder();
				dirty = true;
				Conn tc = online.remove(target);
				if (tc != null) {
					deny(tc, "You were removed from the team");
					JsonObject p = Wire.msg("presence");
					p.addProperty("uuid", target);
					p.addProperty("online", false);
					broadcast(p, null);
				}
				membersChanged();
			}
			case "newcode" -> {
				if (backupMode) return;
				String next = Link.newCode();
				data.code = next;
				dirty = true;
				flush();
				// everyone online gets the new code and reconnects with it; anyone removed can't
				JsonObject cc = Wire.msg("code_changed");
				cc.addProperty("code", next);
				broadcast(cc, null);
				if (link != null) {
					Link.HostListener old = link;
					link = new Link.HostListener(next, false, this::startConn);
					host.schedule(old::stop, 3, TimeUnit.SECONDS);
				}
				membersChanged();
			}
			case "order" -> { // only the real host moves people up or down the stand-in order
				if (me.role != Role.HOST || backupMode) return;
				int i = data.order.indexOf(target);
				if (i <= 0) return;
				int j = "up".equals(Wire.str(m, "dir", "")) ? i - 1 : i + 1;
				if (j <= 0 || j >= data.order.size()) return;
				data.order.set(i, data.order.get(j));
				data.order.set(j, target);
				dirty = true;
				membersChanged();
			}
			case "style" -> { // team icon / colour / tag (admins)
				String icon = Wire.str(m, "icon", data.icon).trim();
				if (icon.matches("[a-z0-9_.-]{1,32}:[a-z0-9_/.-]{1,64}")) data.icon = icon;
				if (m.has("color")) data.color = Wire.num(m, "color", data.color) & 0xFFFFFF;
				String tag = Wire.str(m, "tag", data.tag).trim();
				if (tag.length() <= 5 && tag.matches("[\\p{L}\\p{N}]*")) data.tag = tag;
				dirty = true;
				membersChanged();
			}
			case "rename" -> {
				String n = Wire.str(m, "name", "").trim();
				if (!n.isEmpty() && n.length() <= 32) { data.name = n; dirty = true; membersChanged(); }
			}
			case "backup" -> { // an admin tells us their public address so others can fall back to them
				String addr = Wire.str(m, "address", "").trim();
				if (addr.length() > 120) return;
				if (addr.isEmpty()) data.backups.remove(c.uuid); else data.backups.put(c.uuid, addr);
				dirty = true;
				membersChanged();
			}
			default -> {}
		}
	}

	private void styleInto(JsonObject o) {
		o.addProperty("ticon", data.icon == null ? "" : data.icon);
		o.addProperty("tcolor", data.color);
		o.addProperty("ttag", data.tag == null ? "" : data.tag);
	}

	private void membersChanged() {
		copiesStale = true;
		TeamDirectory.changed();
		JsonObject u = Wire.msg("members");
		u.addProperty("team", data.name);
		styleInto(u);
		u.add("members", membersJson());
		JsonArray b = new JsonArray();
		for (String a : data.backups.values()) b.add(a);
		u.add("backups", b);
		for (Conn c : online.values()) {
			Member m = data.members.get(c.uuid);
			JsonObject copy = u.deepCopy();
			copy.addProperty("code", data.code);
			if (m != null) copy.addProperty("role", m.role.name());
			c.send(copy);
		}
	}

	/** Updates saved marks/stats. Returns false for events that shouldn't be passed on. */
	private boolean applyEvent(Conn c, JsonObject m) {
		String kind = Wire.str(m, "kind", "");
		switch (kind) {
			case "mark" -> {
				String name = Wire.str(m, "target", "");
				if (!NAME.matcher(name).matches()) return false;
				JsonArray keep = new JsonArray();
				for (JsonElement e : data.marks) if (!Wire.str(e.getAsJsonObject(), "target", "").equalsIgnoreCase(name)) keep.add(e);
				if (!m.has("remove")) {
					JsonObject mk = new JsonObject();
					mk.addProperty("target", name);
					mk.addProperty("style", Wire.str(m, "style", "TARGET"));
					mk.addProperty("by", c.name);
					mk.addProperty("time", System.currentTimeMillis());
					keep.add(mk);
				}
				while (keep.size() > 200) keep.remove(0);
				data.marks = keep;
				touched();
			}
			case "stat" -> {
				String what = Wire.str(m, "stat", "");
				if (!what.matches("kills|deaths|pops")) return false;
				docs.count(c.uuid, what, 1);
				JsonObject s = data.stats.has(c.uuid) ? data.stats.getAsJsonObject(c.uuid) : new JsonObject();
				s.addProperty(what, Wire.num(s, what, 0) + 1);
				String cause = Wire.str(m, "cause", "");
				if (what.equals("deaths") && cause.matches("lava|fire|fall|void|drown|boom|mob|player|starve|magic|plant|cold|wall|squash"))
					s.addProperty("c_" + cause, Wire.num(s, "c_" + cause, 0) + 1);
				data.stats.add(c.uuid, s);
				m.add("stats", s.deepCopy());
				dirty = true;
			}
			case "wp" -> {
				String id = Wire.str(m, "id", "");
				if (!id.matches("[0-9a-f]{8,32}")) return false;
				JsonArray keep = new JsonArray();
				for (JsonElement e : data.waypoints) if (!Wire.str(e.getAsJsonObject(), "id", "").equals(id)) keep.add(e);
				if (!m.has("remove")) {
					String name = Wire.str(m, "name", "").trim();
					if (name.isEmpty() || name.length() > 32) return false;
					JsonObject wp = new JsonObject();
					wp.addProperty("id", id);
					wp.addProperty("name", name);
					wp.addProperty("x", Wire.dbl(m, "x", 0));
					wp.addProperty("y", Wire.dbl(m, "y", 0));
					wp.addProperty("z", Wire.dbl(m, "z", 0));
					wp.addProperty("dim", Wire.str(m, "dim", ""));
					wp.addProperty("srv", Wire.str(m, "srv", ""));
					wp.addProperty("color", Wire.num(m, "color", 0x55FFFF));
					wp.addProperty("by", c.name);
					wp.addProperty("time", System.currentTimeMillis());
					keep.add(wp);
				}
				while (keep.size() > 200) keep.remove(0);
				data.waypoints = keep;
				touched();
			}
			case "stash" -> {
				String key = Wire.str(m, "srv", "") + "|" + Wire.str(m, "dim", "") + "|" + Wire.num(m, "x", 0) + "," + Wire.num(m, "y", 0) + "," + Wire.num(m, "z", 0);
				if (key.length() > 200) return false;
				if (m.has("remove") || !m.has("items") || !m.get("items").isJsonObject()) {
					data.stash.remove(key);
				} else {
					JsonObject items = m.getAsJsonObject("items");
					if (items.size() > 64) return false;
					JsonObject st = new JsonObject();
					for (String k : new String[]{"x", "y", "z"}) st.addProperty(k, Wire.num(m, k, 0));
					st.addProperty("dim", Wire.str(m, "dim", ""));
					st.addProperty("srv", Wire.str(m, "srv", ""));
					st.addProperty("block", Wire.str(m, "block", "Chest"));
					st.addProperty("by", c.name);
					st.addProperty("time", System.currentTimeMillis());
					st.add("items", items.deepCopy());
					data.stash.add(key, st);
					// keep it from growing forever: drop the oldest
					while (data.stash.size() > 1000) {
						String oldest = null; long t = Long.MAX_VALUE;
						for (var e : data.stash.entrySet()) {
							long tt = Wire.lng(e.getValue().getAsJsonObject(), "time", 0);
							if (tt < t) { t = tt; oldest = e.getKey(); }
						}
						data.stash.remove(oldest);
					}
				}
				m.addProperty("key", key);
				touched();
			}
			case "ping", "death", "pop", "onway", "kill", "back", "layer" -> {}
			case "wscreen" -> { // a teammate's pinned browser screen (where it is and which page)
				if (Wire.str(m, "url", "").length() > 600 || Wire.str(m, "dim", "").length() > 100 || Wire.str(m, "srv", "").length() > 100) return false;
			}
			case "gphoto" -> { if (Wire.str(m, "dim", "").length() > 100 || Wire.str(m, "srv", "").length() > 100 || m.toString().length() > 600) return false; }
			case "ruler" -> {
				if (Wire.str(m, "dim", "").length() > 100 || Wire.str(m, "srv", "").length() > 100 || m.toString().length() > 600) return false;
			}
			case "duo", "duo_go" -> {
				if (!Wire.str(m, "id", "").matches("duo_[a-z]{2,12}")) return false;
				for (String k : new String[]{"to", "a", "b"}) if (m.has(k) && !Wire.str(m, k, "").matches("[0-9a-f]{32}")) return false;
				if (m.toString().length() > 400) return false;
			}
			case "streak" -> {
				String title = Wire.str(m, "title", "");
				if (title.length() > 24 || !title.matches("[A-Z ]+")) return false;
			}
			default -> { return false; }
		}
		return true;
	}

	private void broadcast(JsonObject m, String exceptUuid) {
		byte[] frame;
		try {
			frame = Wire.encode(m);
		} catch (Exception e) {
			return;
		}
		for (Map.Entry<String, Conn> e : online.entrySet()) {
			if (!e.getKey().equals(exceptUuid)) e.getValue().sendFrame(frame);
		}
	}

	private void sendTo(String uuid, JsonObject m) {
		Conn c = online.get(uuid);
		if (c != null) c.send(m);
	}
}
