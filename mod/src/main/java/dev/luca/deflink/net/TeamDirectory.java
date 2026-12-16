package dev.luca.deflink.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.TeamActions;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.MinecraftClient;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The list of Deflink teams. Only teams whose host turned "List my team" on are shown.
 *
 *   dfl1c/t/TEAM   the team's listing (signed by the host, kept by the brokers)
 *   dfl1c/r/TEAM   join requests to that team (each proven with the Minecraft account check)
 *   dfl1c/a/UUID   the host's answer; a "yes" carries the team code, encrypted so only that player can read it
 *
 * The team code itself is never in a listing: someone only gets it when the host says yes to them.
 */
public final class TeamDirectory {
	private TeamDirectory() {}

	public static final class Listing {
		public String id, name, host, server, serverHash, desc, xpk;
		public int members, online;
		public long time;
	}

	private static final Map<String, Listing> LISTINGS = new ConcurrentHashMap<>();
	private static volatile boolean browsing;
	/** My open requests: team id -> my one-off key. */
	private static final Map<String, KeyPair> MY_REQUESTS = new ConcurrentHashMap<>();
	private static final Map<String, Long> REQUEST_SENT = new ConcurrentHashMap<>();
	/** As host: this session's key for answering, and who asked recently (flood guard). */
	private static KeyPair hostKey;
	private static final Map<String, Long> ASKED = new ConcurrentHashMap<>();
	private static String listedId = null;
	private static long lastPublish;
	private static final long STALE = 30 * 60_000L;

	/** Stable id of a team in the list, made from its code (the code can't be worked back out of it). */
	public static String teamId(String code) {
		try {
			byte[] h = MessageDigest.getInstance("SHA-256").digest(("deflink-dir|" + Link.normalize(code)).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(h, 0, 12);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	/** The server I'm playing on, made unreadable (so "same server" works without publishing addresses). */
	public static String serverHash() {
		MinecraftClient mc = MinecraftClient.getInstance();
		var e = mc.getCurrentServerEntry();
		if (e == null || e.address == null || e.address.isBlank()) return "";
		try {
			String a = e.address.trim().toLowerCase(Locale.ROOT);
			if (a.endsWith(":25565")) a = a.substring(0, a.length() - 6);
			byte[] h = MessageDigest.getInstance("SHA-256").digest(("deflink-srv|" + a).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(h, 0, 10);
		} catch (Exception ex) {
			return "";
		}
	}

	public static String serverName() {
		var e = MinecraftClient.getInstance().getCurrentServerEntry();
		return e == null ? "" : e.address;
	}

	// ------------------------------------------------------------------ browsing

	public static void browse(boolean on) {
		if (browsing == on) return;
		browsing = on;
		CosmeticNet.listen(CosmeticNet.P + "t/+", on);
	}

	/** Teams in the list, newest first. sameServer: only teams playing where I am. */
	public static List<Listing> list(boolean sameServer) {
		long now = System.currentTimeMillis();
		String mine = serverHash();
		List<Listing> out = new ArrayList<>();
		for (Listing l : LISTINGS.values()) {
			if (now - l.time > STALE) continue;
			if (sameServer && (mine.isEmpty() || !mine.equals(l.serverHash))) continue;
			out.add(l);
		}
		out.sort((a, b) -> Long.compare(b.online * 1_000_000L + b.members, a.online * 1_000_000L + a.members));
		return out;
	}

	public static int count() { return LISTINGS.size(); }

	// ------------------------------------------------------------------ asking to join

	public static boolean requested(String teamId) {
		Long t = REQUEST_SENT.get(teamId);
		return t != null && System.currentTimeMillis() - t < 10 * 60_000L;
	}

	/** Ask a listed team's host to let me in. Runs the account proof off the game thread. */
	public static void request(Listing l) {
		TeamStore ts = TeamStore.get();
		if (l.xpk == null || l.xpk.isEmpty()) { ts.notice("That team can't take requests right now"); return; }
		KeyPair k = Ident.newExchangeKey();
		String epk = Ident.pub(k);
		MY_REQUESTS.put(l.id, k);
		REQUEST_SENT.put(l.id, System.currentTimeMillis());
		CosmeticNet.listen(CosmeticNet.P + "a/" + ts.myUuid(), true);
		Thread t = new Thread(() -> {
			String err = TeamClient.get().proveAccount(Ident.proofId(l.id, epk));
			MinecraftClient.getInstance().execute(() -> {
				if (err != null) { REQUEST_SENT.remove(l.id); ts.notice("Couldn't send the request: " + err); return; }
				JsonObject r = new JsonObject();
				r.addProperty("name", ts.myName());
				r.addProperty("uuid", ts.myUuid());
				r.addProperty("epk", epk);
				r.addProperty("time", System.currentTimeMillis());
				CosmeticNet.publish(CosmeticNet.P + "r/" + l.id, r.toString().getBytes(StandardCharsets.UTF_8), false);
				ts.notice("Request sent to " + l.name + ". You'll join as soon as the host says yes.");
			});
		}, "Deflink join request");
		t.setDaemon(true);
		t.start();
	}

	// ------------------------------------------------------------------ as host

	/** Keep my listing up to date (called every tick; publishes every few minutes or when something changed). */
	public static void tick() {
		Config c = Config.get();
		HostServer h = HostServer.running();
		boolean shouldList = c.teamListed && h != null && !h.isBackupMode() && Link.isTeamCode(h.data().code);
		String id = shouldList ? teamId(h.data().code) : null;
		long now = System.currentTimeMillis();
		if (listedId != null && !listedId.equals(id)) {
			// unlist (an empty kept message removes it from the brokers)
			CosmeticNet.publish(CosmeticNet.P + "t/" + listedId, new byte[0], true);
			CosmeticNet.listen(CosmeticNet.P + "r/" + listedId, false);
			listedId = null;
		}
		if (id == null) return;
		if (listedId == null) {
			listedId = id;
			lastPublish = 0;
			CosmeticNet.listen(CosmeticNet.P + "r/" + id, true);
		}
		if (now - lastPublish < (listingDirty ? 5_000 : 5 * 60_000L)) return;
		lastPublish = now;
		listingDirty = false;
		if (hostKey == null) hostKey = Ident.newExchangeKey();
		JsonObject o = new JsonObject();
		o.addProperty("name", h.data().name);
		o.addProperty("host", TeamStore.get().myName());
		o.addProperty("members", h.data().members.size());
		o.addProperty("online", h.onlineCount());
		o.addProperty("sh", serverHash());
		if (c.listShowServer) o.addProperty("srv", serverName());
		o.addProperty("desc", c.listDesc);
		o.addProperty("xpk", Ident.pub(hostKey));
		o.addProperty("time", now);
		CosmeticNet.publish(CosmeticNet.P + "t/" + id, Ident.seal(o.toString()), true);
	}

	private static volatile boolean listingDirty;

	/** Something in the listing changed (name, server, settings): publish again soon. */
	public static void changed() { listingDirty = true; }

	// ------------------------------------------------------------------ incoming

	static void received(String kind, String key, byte[] payload) {
		try {
			switch (kind) {
				case "t/" -> {
					if (!key.matches("[0-9a-f]{24}") || payload.length > 4096) return;
					if (payload.length == 0) { LISTINGS.remove(key); return; }
					String d = Ident.open("t" + key, payload);
					if (d == null) return;
					JsonObject o = JsonParser.parseString(d).getAsJsonObject();
					Listing l = new Listing();
					l.id = key;
					l.name = clip(Wire.str(o, "name", "?"), 32);
					l.host = clip(Wire.str(o, "host", "?"), 16);
					l.members = Math.max(0, Math.min(999, Wire.num(o, "members", 0)));
					l.online = Math.max(0, Math.min(l.members, Wire.num(o, "online", 0)));
					l.server = clip(Wire.str(o, "srv", ""), 64);
					l.serverHash = clip(Wire.str(o, "sh", ""), 20);
					l.desc = clip(Wire.str(o, "desc", ""), 80);
					l.xpk = clip(Wire.str(o, "xpk", ""), 120);
					l.time = Math.min(System.currentTimeMillis(), Wire.lng(o, "time", 0));
					LISTINGS.put(key, l);
					while (LISTINGS.size() > 2000) LISTINGS.remove(LISTINGS.keySet().iterator().next());
				}
				case "r/" -> onRequest(key, payload);
				case "a/" -> onAnswer(key, payload);
				default -> {}
			}
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Bad team list message", e);
		}
	}

	private static String clip(String s, int n) {
		s = s.replaceAll("[\\p{Cntrl}§]", "");
		return s.length() > n ? s.substring(0, n) : s;
	}

	private static void onRequest(String teamId, byte[] payload) throws Exception {
		if (!teamId.equals(listedId) || payload.length > 1024 || hostKey == null) return;
		JsonObject r = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
		String name = Wire.str(r, "name", ""), uuid = Wire.str(r, "uuid", "").replace("-", "").toLowerCase(Locale.ROOT), epk = Wire.str(r, "epk", "");
		if (!name.matches("[A-Za-z0-9_]{1,16}") || !uuid.matches("[0-9a-f]{32}") || epk.isEmpty() || epk.length() > 120) return;
		if (Math.abs(System.currentTimeMillis() - Wire.lng(r, "time", 0)) > 5 * 60_000L) return; // old or replayed
		long now = System.currentTimeMillis();
		Long last = ASKED.get(uuid);
		if (last != null && now - last < 60_000) return;
		ASKED.put(uuid, now);
		ASKED.values().removeIf(t -> now - t > 10 * 60_000L);
		if (ASKED.size() > 50) return; // flood
		HostServer h = HostServer.running();
		if (h == null || h.data().members.containsKey(uuid)) return;
		Thread t = new Thread(() -> {
			// prove it's really that account asking (same check as joining a server)
			if (!Ident.hasJoined(name, uuid, Ident.proofId(teamId, epk))) return;
			MinecraftClient.getInstance().execute(() -> TeamStore.get().ask(name + " wants to join your team", "They found it in the team list.",
					"minecraft:name_tag", "Let them in", "No", () -> answer(uuid, teamId, epk, true), () -> answer(uuid, teamId, epk, false)));
		}, "Deflink request check");
		t.setDaemon(true);
		t.start();
	}

	private static void answer(String uuid, String teamId, String epk, boolean yes) {
		HostServer h = HostServer.running();
		if (h == null || hostKey == null) return;
		try {
			JsonObject a = new JsonObject();
			a.addProperty("team", teamId);
			a.addProperty("xpk", Ident.pub(hostKey));
			a.addProperty("box", Ident.encryptFor(hostKey, epk, yes ? "yes|" + h.data().code : "no|"));
			if (yes) HostServer.preApprove(uuid);
			CosmeticNet.publish(CosmeticNet.P + "a/" + uuid, a.toString().getBytes(StandardCharsets.UTF_8), false);
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Couldn't answer a join request", e);
		}
	}

	private static void onAnswer(String uuid, byte[] payload) throws Exception {
		TeamStore ts = TeamStore.get();
		if (!uuid.matches("[0-9a-f]{32}") || !uuid.equals(ts.myUuid()) || payload.length > 2048) return;
		JsonObject a = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
		String team = Wire.str(a, "team", "");
		KeyPair k = MY_REQUESTS.get(team);
		Listing l = LISTINGS.get(team);
		if (k == null || l == null || !Wire.str(a, "xpk", "").equals(l.xpk)) return; // must come from that team's host
		String msg = Ident.decryptFrom(k, l.xpk, Wire.str(a, "box", ""));
		MY_REQUESTS.remove(team);
		MinecraftClient.getInstance().execute(() -> {
			if (msg.startsWith("yes|")) {
				String err = TeamActions.join(msg.substring(4));
				ts.notice(err == null ? "You're in! Joining " + l.name + "..." : err);
			} else {
				REQUEST_SENT.remove(team);
				ts.notice(l.name + " said no this time.");
			}
		});
	}
}
