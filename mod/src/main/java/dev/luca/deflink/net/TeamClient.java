package dev.luca.deflink.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Our connection to the team host.
 *
 * Every start() begins a new "generation" with its own thread. Anything an older one still does or receives is
 * thrown away, so leaving a team and making or joining another can never bring the old one back.
 *
 * Looking for the host asks on every relay at the same time and takes the first answer (usually under a second),
 * and while nobody's there we listen for the host's "I'm here" and connect the moment it comes.
 */
public final class TeamClient {
	public enum Status { OFF, CONNECTING, WAITING_APPROVAL, ONLINE, DENIED }

	/** What the connection needs from the game (tests use their own). */
	public interface Env {
		String uuid();
		String name();
		/** The team code (normalized, "" = none) and the old-style direct address ("" = none). */
		String code();
		String address();
		List<String> backups();
		/** Port of the team server in this Minecraft, or -1. */
		int localPort();
		/** Tell Mojang we're logging in to serverId (slow). */
		void joinServer(String serverId) throws Exception;
		/** The host's key we remember for a team code, or "". */
		String hostKey(String code);
		void rememberHostKey(String code, String pk);
	}

	private static final TeamClient INSTANCE = new TeamClient();
	public static TeamClient get() { return INSTANCE; }

	private static volatile Env defaultEnv;
	public static void init(Env e) { defaultEnv = e; }

	private final Env fixedEnv;
	private Env env() { return fixedEnv != null ? fixedEnv : defaultEnv; }

	private TeamClient() { fixedEnv = null; }
	TeamClient(Env e) { fixedEnv = e; }

	/** Silence longer than this means the line is dead (the host sends something at least every 4 s). */
	private static final int SILENCE_MS = 18_000;
	/** Random per game start: lets the host tell "reconnected" from "second Minecraft with the same account". */
	private static final String INSTANCE_ID = Long.toHexString(new SecureRandom().nextLong());

	private record In(int gen, Object msg) {}

	private final ConcurrentLinkedQueue<In> inbound = new ConcurrentLinkedQueue<>();
	private volatile int gen = 0;
	private volatile boolean wanted = false;
	private volatile Status status = Status.OFF;
	private volatile String detail = "";
	private volatile String connectedTo = "";
	private volatile Session session;
	private Link.Hub hub;
	private volatile long failingSince = 0;
	private volatile boolean hostVerified, onStandIn;
	private volatile String hostVersion = "";
	private volatile long latencyMs = -1;

	public Status status() { return status; }
	public String detail() { return detail; }
	public String connectedTo() { return connectedTo; }
	public boolean isOnline() { return status == Status.ONLINE; }
	/** Since when nobody answers (0 = connected, or just started). */
	public long failingSince() { return failingSince; }
	public void resetFailing() { failingSince = System.currentTimeMillis(); }
	/** The host proved it's the one we know (not someone else who has the code). */
	public boolean hostVerified() { return hostVerified; }
	public boolean onStandIn() { return onStandIn; }
	/** The host runs another Deflink version (set when it turned us away for that). */
	public String hostVersion() { return hostVersion; }
	public long latencyMs() { return latencyMs; }
	public int generation() { return gen; }
	/** How many relays this PC reaches right now. */
	public synchronized int relaysUp() { return hub == null ? 0 : hub.up(); }

	// ------------------------------------------------------------------ on / off

	/** Start connecting to the current team (drops whatever was going on before). */
	public synchronized void start() {
		int g = ++gen;
		wanted = true;
		drop(session);
		session = null;
		failingSince = System.currentTimeMillis();
		hostVersion = "";
		status = Status.CONNECTING;
		detail = "Connecting...";
		Thread t = new Thread(() -> loop(g), "Deflink team");
		t.setDaemon(true);
		t.start();
	}

	public synchronized void stop() {
		gen++;
		wanted = false;
		drop(session);
		session = null;
		status = Status.OFF;
		detail = "";
		connectedTo = "";
		failingSince = 0;
		inbound.clear();
		if (hub != null) { hub.close(); hub = null; }
		wake();
	}

	/** Leave the team for good: we're out at once; the goodbye goes out in the background. */
	public void leave() {
		Session s;
		synchronized (this) {
			s = status == Status.ONLINE ? session : null;
			gen++;
			wanted = false;
			session = null;
			status = Status.OFF;
			detail = "";
			connectedTo = "";
			failingSince = 0;
			inbound.clear();
			wake();
		}
		if (s == null || s.outbox == null) { drop(s); return; }
		s.outbox.send(Wire.msg("leave"));
		s.outbox.finish();
		Thread t = new Thread(() -> {
			try { Thread.sleep(2500); } catch (InterruptedException ignored) {}
			drop(s);
		}, "Deflink leave");
		t.setDaemon(true);
		t.start();
	}

	/** Same team, fresh line. */
	public void reconnect() {
		drop(session);
		retryNow();
	}

	private static void drop(Session s) { if (s != null) s.close(); }

	private boolean live(int g) { return wanted && gen == g; }

	private synchronized void set(int g, Status st, String d) {
		if (gen != g) return;
		status = st;
		detail = d;
	}

	private synchronized Link.Hub hub(int g) {
		if (gen != g) return null;
		if (hub == null) hub = new Link.Hub();
		return hub;
	}

	// ------------------------------------------------------------------ sending and receiving

	/** Bytes still waiting to go out. */
	public long queuedBytes() {
		Session s = session;
		return s == null || s.outbox == null ? 0 : s.outbox.queued();
	}

	/** Video bytes still waiting to go out. */
	public long queuedVideo() {
		Session s = session;
		return s == null || s.outbox == null ? 0 : s.outbox.queuedVideo();
	}

	/** Queue a message for the host. Never blocks the game; dropped when not connected. */
	public void send(JsonObject m) {
		Session s = session;
		if (s == null || s.outbox == null || status != Status.ONLINE) return;
		s.outbox.send(m);
	}

	/** Big things (files, pictures): go out in small pieces between everything else. */
	public void sendBulk(JsonObject m) {
		Session s = session;
		if (s == null || s.outbox == null || status != Status.ONLINE) return;
		try { s.outbox.sendFrame(Wire.encode(m), Outbox.BULK); } catch (Exception e) { DeflinkClient.LOGGER.debug("Too big to send", e); }
	}

	/** One frame of video, through the host. Returns false if the line is too busy (skip it). */
	public boolean sendVideo(String to, byte[] data, int len) {
		Session s = session;
		if (s == null || s.outbox == null || status != Status.ONLINE) return false;
		return s.outbox.sendFrame(Wire.bin(Wire.BIN_VIDEO, to, data, len), Outbox.VIDEO);
	}

	/** Video frames arriving through the host go here at once, on the network thread. */
	public static volatile java.util.function.BiConsumer<String, byte[]> onVideo;

	/** Hands every waiting message to the game (called every tick on the game thread). */
	public void drain(Consumer<JsonObject> handler) {
		In m;
		while ((m = inbound.poll()) != null) {
			if (m.gen != gen) continue; // from a team we already left
			try {
				handler.accept((JsonObject) m.msg);
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Bad team message", e);
			}
		}
	}

	private void in(int g, JsonObject m) { if (gen == g) inbound.add(new In(g, m)); }

	// ------------------------------------------------------------------ the loop

	private static final class Session {
		final Pipe pipe;
		volatile Outbox outbox;
		final String label;
		final boolean backup;
		Session(Pipe p, String label, boolean backup) { this.pipe = p; this.label = label; this.backup = backup; }
		void close() {
			Outbox o = outbox;
			if (o != null) o.close();
			pipe.close();
		}
	}

	/** Said no for good. */
	private static final class Denied extends Exception { Denied(String why) { super(why); } }
	/** Try again, after this long. */
	private static final class Again extends Exception {
		final long ms;
		Again(String why, long ms) { super(why); this.ms = ms; }
	}

	private void loop(int g) {
		int failures = 0;
		while (live(g)) {
			long pause = 0;
			boolean wasOnline = false;
			String say = null;
			Session s = null;
			try {
				if (env().localPort() < 0 && env().address().isBlank() && !Link.isTeamCode(env().code())) {
					set(g, Status.OFF, "Not in a team yet");
					synchronized (this) { if (gen == g) { failingSince = 0; } }
					sleep(g, 3000);
					continue;
				}
				s = find(g);
				if (s != null) {
					synchronized (this) {
						if (gen != g) { drop(s); return; }
						session = s;
					}
					serve(g, s);
				}
			} catch (Denied d) {
				synchronized (this) {
					if (gen != g) return;
					wanted = false;
					status = Status.DENIED;
					detail = d.getMessage();
				}
				in2(g, "refused", d.getMessage());
				return;
			} catch (Again a) {
				pause = a.ms;
				say = a.getMessage();
			} catch (Exception e) {
				DeflinkClient.LOGGER.debug("Team connection ended: {}", e.toString());
			} finally {
				if (s != null) {
					s.close();
					synchronized (this) {
						if (gen == g) {
							wasOnline = status == Status.ONLINE;
							if (session == s) session = null;
							connectedTo = "";
							latencyMs = -1;
							if (status == Status.ONLINE || status == Status.WAITING_APPROVAL) {
								status = Status.CONNECTING;
								detail = "Reconnecting...";
							}
							if (wasOnline) { inbound.add(new In(g, Wire.msg("disconnected"))); failingSince = System.currentTimeMillis(); }
						}
					}
				}
			}
			if (!live(g)) return;
			if (wasOnline) { failures = 0; if (pause == 0) pause = 200; } // we were in: come straight back
			else {
				failures++;
				if (say == null) say = relayMode() && relaysUp() == 0 ? "No internet, or this network blocks the relays. Retrying..."
						: "The host isn't online right now (their Minecraft must be open). You'll join as soon as it is.";
				if (pause == 0) pause = Math.min(700L * failures, 5_000);
			}
			if (say != null) set(g, Status.CONNECTING, say);
			sleep(g, pause);
		}
	}

	private void in2(int g, String t, String why) {
		JsonObject m = Wire.msg(t);
		m.addProperty("why", why);
		in(g, m);
	}

	private boolean relayMode() { return env().localPort() < 0 && env().address().isBlank(); }

	/** Finds a host that answers. Null = nobody there. */
	private Session find(int g) throws Exception {
		int local = env().localPort();
		if (local > 0) return tcp("127.0.0.1:" + local, "this PC");
		String addr = env().address().trim();
		if (!addr.isBlank()) {
			List<String> all = new ArrayList<>(List.of(addr));
			for (String b : env().backups()) if (!b.isBlank() && !all.contains(b.trim())) all.add(b.trim());
			for (String a : all) {
				if (!live(g)) return null;
				try { return tcp(a, a); } catch (Exception e) { DeflinkClient.LOGGER.debug("{}: {}", a, e.toString()); }
			}
			return null;
		}
		String code = Link.normalize(env().code());
		Link.Hub h = hub(g);
		if (h == null) return null;
		h.watch(code, note -> onStatus(g, code, note));
		return ask(g, h, code, true, 5_000);
	}

	private static Session tcp(String addr, String label) throws Exception {
		int colon = addr.lastIndexOf(':');
		String host = colon > 0 ? addr.substring(0, colon) : addr;
		int port = colon > 0 ? Integer.parseInt(addr.substring(colon + 1).trim()) : 25590;
		Socket s = new Socket();
		try {
			s.connect(new InetSocketAddress(host, port), 6000);
			s.setTcpNoDelay(true);
		} catch (Exception e) {
			s.close();
			throw e;
		}
		return new Session(Pipe.of(s), label, false);
	}

	/** A line somebody answered on. */
	private record Answer(Pipe pipe, boolean backup, long ms) {}

	/**
	 * Asks "anyone there?" on every relay, to the host and (if wanted) a stand-in, all at once. The first answer from the
	 * host wins; a stand-in only if the host stays quiet for a moment.
	 */
	private Session ask(int g, Link.Hub h, String code, boolean alsoStandIn, long waitMs) throws InterruptedException {
		LinkedBlockingQueue<Answer> answers = new LinkedBlockingQueue<>();
		List<Pipe> open = java.util.Collections.synchronizedList(new ArrayList<>());
		List<Relay> asked = new ArrayList<>();
		long began = System.currentTimeMillis(), end = began + waitMs, standInAt = 0;
		Answer best = null;
		try {
			while (g < 0 || live(g)) {
				for (Relay r : h.relays) {
					if (asked.contains(r) || !r.up()) continue;
					asked.add(r);
					for (boolean box : alsoStandIn ? new boolean[]{false, true} : new boolean[]{false}) {
						Pipe p = Link.connect(code, box, r);
						open.add(p);
						Thread.startVirtualThread(() -> {
							long t0 = System.currentTimeMillis();
							try {
								p.timeout((int) waitMs);
								Wire.write(new DataOutputStream(new BufferedOutputStream(p.out())), Wire.msg("probe"));
								if ("here".equals(Wire.str(Wire.read(new DataInputStream(p.in())), "t", ""))) answers.add(new Answer(p, box, System.currentTimeMillis() - t0));
							} catch (Exception ignored) {
							}
						});
					}
				}
				Answer a = answers.poll(40, TimeUnit.MILLISECONDS);
				long now = System.currentTimeMillis();
				if (a != null && !a.backup) { best = a; break; }
				if (a != null && best == null) { best = a; standInAt = now + 900; }
				if (best != null && now >= standInAt) break;
				if (now >= end) break;
			}
			if (best == null) return null;
			latencyMs = best.ms;
			return new Session(best.pipe, best.backup ? "a stand-in host" : "the team", best.backup);
		} finally {
			for (Pipe p : new ArrayList<>(open)) if (best == null || p != best.pipe) p.close();
		}
	}

	/** Is the real host answering on this code? (Used by a stand-in to know when to hand back, and by Fix-it.) */
	public boolean hostAnswers(String code) { return answers(code, false); }

	/** Is a teammate already standing in? */
	public boolean standInAnswers(String code) {
		return answers(code, true);
	}

	private boolean answers(String code, boolean standIn) {
		Link.Hub h;
		boolean mine = false;
		synchronized (this) { h = hub; }
		if (h == null) { h = new Link.Hub(); mine = true; }
		try {
			Session s = ask(-1, h, Link.normalize(code), standIn, 5000);
			if (s == null) return false;
			s.close();
			return standIn || !s.backup;
		} catch (InterruptedException e) {
			return false;
		} finally {
			if (mine) h.close();
		}
	}

	/** A note on the team's status topic. */
	private void onStatus(int g, String code, byte[] note) {
		if (!live(g)) return;
		String t = new String(note, StandardCharsets.UTF_8);
		if (t.equals("up")) {
			if (status == Status.CONNECTING) retryNow();
			return;
		}
		// "this team is gone": only believed when the host we know signed it
		String pk = env().hostKey(code);
		if (!pk.isEmpty() && ("gone|" + code).equals(Ident.openFrom(pk, note))) {
			synchronized (this) {
				if (gen != g) return;
				in2(g, "team_gone", "The host closed this team.");
				wanted = false;
				status = Status.OFF;
				detail = "";
				drop(session);
			}
			wake();
		}
	}

	private void serve(int g, Session s) throws Exception {
		Env env = env();
		Pipe p = s.pipe;
		p.timeout(12_000);
		Wire.Reader in = new Wire.Reader(new DataInputStream(new BufferedInputStream(p.in(), 32768)));
		DataOutputStream o = new DataOutputStream(new BufferedOutputStream(p.out(), 32768));
		String code = Link.normalize(env.code());
		byte[] nb = new byte[16];
		new SecureRandom().nextBytes(nb);
		String nonce = HexFormat.of().formatHex(nb);
		JsonObject hello = Wire.msg("hello");
		hello.addProperty("proto", Wire.PROTOCOL);
		hello.addProperty("name", env.name());
		hello.addProperty("uuid", env.uuid());
		hello.addProperty("code", code);
		hello.addProperty("pk", Ident.myPub());
		hello.addProperty("inst", INSTANCE_ID);
		hello.addProperty("nonce", nonce);
		Wire.write(o, hello);

		List<JsonObject> early = new ArrayList<>(); // small messages can overtake the (big) welcome: they wait for it
		boolean welcomed = false;
		String hostPk = "";
		while (live(g)) {
			Object got = in.next(Wire.MAX_FRAME);
			if (got instanceof Wire.Bin b) {
				var v = onVideo;
				if (welcomed && b.kind() == Wire.BIN_VIDEO && v != null) v.accept(b.from(), b.data());
				continue;
			}
			JsonObject m = (JsonObject) got;
			switch (Wire.str(m, "t", "")) {
				case Wire.KEEPALIVE, "here" -> {}
				case "challenge" -> {
					String serverId = Wire.str(m, "serverId", "");
					if (m.has("proof") && m.get("proof").isJsonObject()) {
						JsonObject pr = m.getAsJsonObject("proof");
						String pk = Wire.str(pr, "pk", "");
						if (Ident.check(pk, "deflink-host|" + nonce + "|" + serverId, Wire.str(pr, "s", ""))) hostPk = pk;
					}
					if (!Wire.bool(m, "quick")) {
						set(g, Status.CONNECTING, "Checking your account...");
						try {
							env.joinServer(serverId);
						} catch (Exception e) {
							DeflinkClient.LOGGER.info("Session join failed ({})", e.getMessage());
						}
					}
					JsonObject auth = Wire.msg("auth");
					auth.addProperty("sig", Wire.str(Ident.sign("deflink-login|" + serverId), "s", ""));
					Wire.write(o, auth);
					p.timeout(35_000); // Mojang can take a while
					// from now on all sending goes through the outbox (it also keeps the line alive)
					s.outbox = new Outbox(o, "Deflink team send", p::close);
				}
				case "pending" -> {
					p.timeout(SILENCE_MS);
					set(g, Status.WAITING_APPROVAL, "Waiting for the host to accept you...");
				}
				case "denied" -> {
					String why = Wire.str(m, "why", "Not allowed");
					if (Wire.bool(m, "retry")) throw new Again(why, 8_000);
					hostVersion = Wire.str(m, "ver", "");
					throw new Denied(why);
				}
				case "expired" -> throw new Again("Reconnecting...", 200);
				case "elsewhere" -> throw new Denied("Deflink is running in another Minecraft with your account. Press Reconnect to use this one.");
				case "closing" -> {
					String why = Wire.str(m, "why", "bye");
					if (why.equals("disbanded")) {
						in2(g, "team_gone", "The host closed this team.");
						synchronized (this) { if (gen == g) { wanted = false; status = Status.OFF; detail = ""; } }
						return;
					}
					throw new Again(why.equals("handover") ? "The host is back, switching over..." : "The host went offline.", why.equals("handover") ? 400 : 1200);
				}
				case "welcome" -> {
					p.timeout(SILENCE_MS);
					String known = env.hostKey(code);
					boolean real = !s.backup && !Wire.bool(m, "backup");
					synchronized (this) {
						if (gen != g) return;
						onStandIn = !real;
						hostVersion = real ? Wire.str(m, "ver", "") : "";
						if (real && known.isEmpty() && !hostPk.isEmpty()) { env.rememberHostKey(code, hostPk); known = hostPk; }
						hostVerified = real && !hostPk.isEmpty() && hostPk.equals(known);
						connectedTo = s.label;
						detail = "Connected";
						failingSince = 0;
						inbound.add(new In(g, m));
						for (JsonObject e : early) inbound.add(new In(g, e));
						early.clear();
						status = Status.ONLINE;
					}
					welcomed = true;
				}
				default -> {
					if (welcomed) in(g, m);
					else if (early.size() < 200) early.add(m);
				}
			}
		}
	}

	// ------------------------------------------------------------------ the host's Deflink version

	/** Fetches the host's jar. Checks it was signed by the host we know. Slow: not on the game thread. */
	public byte[] fetchUpdate(String[] versionOut) throws Exception {
		String code = Link.normalize(env().code());
		String pk = env().hostKey(code);
		if (pk.isEmpty()) throw new Exception("Your host isn't known yet. Connect to the team once first.");
		Link.Hub h;
		boolean mine = false;
		synchronized (this) { h = hub; }
		if (h == null) { h = new Link.Hub(); mine = true; }
		Session s = null;
		try {
			String addr = env().address();
			s = addr.isBlank() ? ask(-1, h, code, false, 6000) : tcp(addr.trim(), addr);
			if (s == null) throw new Exception("The host isn't online right now");
			byte[] nb = new byte[16];
			new SecureRandom().nextBytes(nb);
			String nonce = HexFormat.of().formatHex(nb);
			JsonObject q = Wire.msg("update_get");
			q.addProperty("nonce", nonce);
			Wire.write(new DataOutputStream(new BufferedOutputStream(s.pipe.out())), q);
			s.pipe.timeout(20_000);
			Wire.Reader in = new Wire.Reader(new DataInputStream(new BufferedInputStream(s.pipe.in())));
			JsonObject u;
			do u = in.json(Wire.MAX_FRAME); while (!"update".equals(Wire.str(u, "t", "")));
			if (u.has("error")) throw new Exception(Wire.str(u, "error", "?"));
			byte[] jar = java.util.Base64.getDecoder().decode(Wire.str(u, "data", ""));
			String ver = Wire.str(u, "ver", "");
			JsonObject proof = u.getAsJsonObject("proof");
			if (!pk.equals(Wire.str(proof, "pk", "")) || !Ident.check(pk, HostServer.updateText(nonce, ver, jar), Wire.str(proof, "s", "")))
				throw new Exception("This update isn't signed by your host. Not installed.");
			versionOut[0] = ver;
			return jar;
		} finally {
			if (s != null) s.close();
			if (mine) h.close();
		}
	}

	// ------------------------------------------------------------------ waiting

	private final Object kick = new Object();
	private int kicks = 0;

	/** Wait before retrying, but wake up at once when something changes (the host appeared, network back, Fix-it, new code). */
	private void sleep(int g, long ms) {
		long end = System.currentTimeMillis() + ms;
		synchronized (kick) {
			while (live(g) && kicks == 0) {
				long left = end - System.currentTimeMillis();
				if (left <= 0) break;
				try { kick.wait(left); } catch (InterruptedException e) { return; }
			}
			kicks = 0;
		}
	}

	private void wake() { synchronized (kick) { kick.notifyAll(); } }

	/** Retry right now instead of waiting. */
	public void retryNow() {
		if (status == Status.ONLINE || status == Status.WAITING_APPROVAL) return;
		synchronized (kick) { kicks = 1; kick.notifyAll(); }
	}

	/** Messages written while we were the stand-in host, to merge back. */
	public static JsonObject mergeMessage(JsonArray history) {
		JsonObject m = Wire.msg("merge");
		m.add("history", history);
		return m;
	}
}
