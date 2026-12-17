package dev.luca.deflink.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.session.Session;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Our connection to the team host. Tries the host first, then backup admins.
 * If we are an admin and nobody answers, we start a backup host ourselves.
 */
public final class TeamClient {
	public enum Status { OFF, CONNECTING, WAITING_APPROVAL, ONLINE, DENIED }

	private static final TeamClient INSTANCE = new TeamClient();
	public static TeamClient get() { return INSTANCE; }

	private final ConcurrentLinkedQueue<JsonObject> inbound = new ConcurrentLinkedQueue<>();
	private volatile Pipe pipe;
	private volatile Outbox outbox;
	private volatile Status status = Status.OFF;
	private volatile String detail = "";
	private volatile String connectedTo = "";
	private volatile boolean wanted = false;
	private Thread worker;
	private long failingSince = 0;
	private long takeoverTime = 0;
	private long lastProbe = 0;

	private TeamClient() {}

	public Status status() { return status; }
	public String detail() { return detail; }
	public String connectedTo() { return connectedTo; }
	public boolean isOnline() { return status == Status.ONLINE; }

	/** Start (or restart) connecting in the background. */
	public synchronized void start() {
		wanted = true;
		if (worker != null && worker.isAlive()) {
			closeSocket();
			retryNow();
			return;
		}
		worker = new Thread(this::loop, "Deflink team");
		worker.setDaemon(true);
		worker.start();
	}

	public synchronized void stop() {
		wanted = false;
		closeSocket();
		status = Status.OFF;
		detail = "";
	}

	/** Leave the team for good: tell the host (so everyone's list drops me), then disconnect. */
	public void leave() {
		boolean wasOnline = status == Status.ONLINE;
		if (wasOnline) send(Wire.msg("leave"));
		Thread t = new Thread(() -> {
			if (wasOnline) try { Thread.sleep(800); } catch (InterruptedException ignored) {}
			stop();
		}, "Deflink leave");
		t.setDaemon(true);
		t.start();
	}

	public void reconnect() {
		closeSocket();
		retryNow();
	}

	private void closeSocket() {
		Pipe p = pipe;
		if (p != null) p.close();
	}

	/** Queue a message for the host. Never blocks the game; dropped when not connected. */
	/** Bytes still waiting to go out. */
	public long queuedBytes() {
		Outbox o = outbox;
		return o == null ? 0 : o.queued();
	}

	public void send(JsonObject m) {
		Outbox o = outbox;
		if (o == null || status != Status.ONLINE) return;
		o.send(m);
	}

	/** Called every client tick on the game thread. */
	public void drain() {
		JsonObject m;
		while ((m = inbound.poll()) != null) {
			try {
				TeamStore.get().handle(m);
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Bad team message", e);
			}
		}
		backupDuty();
	}

	/** One way to reach the host: a direct TCP address, or the team code through the brokers. */
	private record Endpoint(String label, String tcp, String code, boolean backupBox) {}

	private List<Endpoint> endpoints() {
		Config cfg = Config.get();
		List<Endpoint> list = new ArrayList<>();
		HostServer h = HostServer.running();
		if (h != null) list.add(new Endpoint("this PC", "127.0.0.1:" + h.port(), null, false));
		if (!cfg.teamAddress.isBlank()) {
			// advanced: direct connection (playit.gg etc.)
			LinkedHashSet<String> addrs = new LinkedHashSet<>();
			addrs.add(cfg.teamAddress.trim());
			for (String b : cfg.backupAddresses) if (!b.isBlank() && !b.equalsIgnoreCase(cfg.publicAddress)) addrs.add(b.trim());
			for (String a : addrs) list.add(new Endpoint(a, a, null, false));
		} else if (Link.isTeamCode(cfg.inviteCode)) {
			String code = Link.normalize(cfg.inviteCode);
			list.add(new Endpoint("the team", null, code, false));
			if (h == null) list.add(new Endpoint("the backup host", null, code, true));
		}
		return list;
	}

	private boolean linkMode() {
		Config cfg = Config.get();
		return cfg.teamAddress.isBlank() && Link.isTeamCode(cfg.inviteCode);
	}

	private void loop() {
		int delay = 1;
		while (wanted) {
			boolean any = false;
			for (Endpoint e : endpoints()) {
				if (!wanted) break;
				status = Status.CONNECTING;
				detail = e.tcp != null ? "Connecting to " + e.label + "..." : "Looking for " + e.label + "...";
				try {
					if (e.tcp != null) runTcp(e);
					else runLink(e);
					any = true;
					delay = 1; // we were connected: come back right away
				} catch (DeniedException d) {
					status = Status.DENIED;
					detail = d.getMessage();
					wanted = false;
					TeamStore.get().notice(detail);
					return;
				} catch (Exception ex) {
					DeflinkClient.LOGGER.debug("Team connection to {} failed: {}", e.label, ex.toString());
				} finally {
					Outbox ob = outbox;
					if (ob != null) ob.close();
					closeSocket();
					pipe = null;
					outbox = null;
					connectedTo = "";
					if (status == Status.ONLINE || status == Status.WAITING_APPROVAL) {
						inbound.add(Wire.msg("disconnected"));
					}
				}
				if (any) break;
			}
			if (!wanted) break;
			if (endpoints().isEmpty()) {
				status = Status.OFF;
				detail = "Not in a team yet";
			} else {
				status = Status.CONNECTING;
				detail = linkMode() ? "The host isn't online right now (their Minecraft must be open). Retrying..."
						: "Can't reach the team host, retrying...";
				if (failingSince == 0) failingSince = System.currentTimeMillis();
			}
			sleepUnlessKicked(delay * 1000L);
			delay = Math.min(delay * 2, 15);
		}
		status = Status.OFF;
	}

	private void runTcp(Endpoint e) throws Exception {
		String host = e.tcp;
		int port = 25590;
		int colon = host.lastIndexOf(':');
		if (colon > 0) {
			port = Integer.parseInt(host.substring(colon + 1).trim());
			host = host.substring(0, colon);
		}
		Socket s = new Socket();
		pipe = Pipe.of(s);
		s.connect(new InetSocketAddress(host, port), 8000);
		s.setTcpNoDelay(true);
		session(pipe, e.label, 40_000, null);
	}

	/**
	 * Through the brokers. All of them are dialed at the same time (a dead one can't slow us down);
	 * the one that worked last time is tried first, then the rest in the order they came up.
	 */
	private void runLink(Endpoint e) throws Exception {
		List<String> brokers = java.util.Arrays.asList(Mqtt.brokers());
		java.util.concurrent.LinkedBlockingQueue<Object[]> ready = new java.util.concurrent.LinkedBlockingQueue<>();
		for (String b : brokers) {
			Thread t = new Thread(() -> {
				try {
					ready.add(new Object[]{b, Link.connect(e.code, e.backupBox, b)});
				} catch (Exception ex) {
					ready.add(new Object[]{b, null});
				}
			}, "Deflink dial");
			t.setDaemon(true);
			t.start();
		}
		String last = Config.get().lastBroker;
		java.util.Map<String, Pipe> early = new java.util.LinkedHashMap<>();
		java.util.Set<String> tried = new java.util.HashSet<>();
		int answered = 0;
		boolean reachedAny = false;
		long deadline = System.currentTimeMillis() + 12_000;
		try {
			while (wanted && tried.size() < brokers.size()) {
				// pick the next pipe to try: the last good broker if it's up, else whichever is ready
				String pick = null;
				if (early.containsKey(last) && !tried.contains(last)) pick = last;
				else for (String b : early.keySet()) if (!tried.contains(b)) { pick = b; break; }
				// wait a moment for the last good broker before settling for another one
				if (pick != null && !pick.equals(last) && brokers.contains(last) && !tried.contains(last) && !early.containsKey(last)
						&& answered < brokers.size()) {
					Object[] r = ready.poll(400, java.util.concurrent.TimeUnit.MILLISECONDS);
					if (r != null) { answered++; if (r[1] != null) early.put((String) r[0], (Pipe) r[1]); else tried.add((String) r[0]); }
					else last = ""; // too slow today; take what we have
					continue;
				}
				if (pick == null) {
					if (answered >= brokers.size()) break;
					long left = deadline - System.currentTimeMillis();
					if (left <= 0) break;
					Object[] r = ready.poll(left, java.util.concurrent.TimeUnit.MILLISECONDS);
					if (r == null) break;
					answered++;
					if (r[1] != null) early.put((String) r[0], (Pipe) r[1]);
					else tried.add((String) r[0]);
					continue;
				}
				tried.add(pick);
				Pipe p = early.remove(pick);
				reachedAny = true;
				pipe = p;
				try {
					session(p, e.label, 5_000, pick);
					return;
				} catch (NoAnswer na) {
					p.close();
				}
			}
		} finally {
			// close the spare connections, including ones that finish dialing later
			for (Pipe p : early.values()) p.close();
			int left = brokers.size() - answered;
			if (left > 0) {
				Thread t = new Thread(() -> {
					for (int i = 0; i < left; i++) {
						try {
							Object[] r = ready.poll(20, java.util.concurrent.TimeUnit.SECONDS);
							if (r == null) return;
							if (r[1] != null) ((Pipe) r[1]).close();
						} catch (InterruptedException ignored) { return; }
					}
				}, "Deflink dial cleanup");
				t.setDaemon(true);
				t.start();
			}
		}
		if (!reachedAny) throw new IOException("no broker reachable");
		throw new IOException("no answer");
	}

	/** Nobody answered at all (host not there). */
	private static final class NoAnswer extends Exception {}

	private void session(Pipe p, String label, int firstReplyMs, String broker) throws Exception {
		p.timeout(firstReplyMs);
		DataInputStream in = new DataInputStream(new BufferedInputStream(p.in()));
		DataOutputStream o = new DataOutputStream(new BufferedOutputStream(p.out()));

		MinecraftClient mc = MinecraftClient.getInstance();
		Session session = mc.getSession();
		UUID uuid = session.getUuidOrNull();
		JsonObject hello = Wire.msg("hello");
		hello.addProperty("proto", Wire.PROTOCOL);
		hello.addProperty("name", session.getUsername());
		hello.addProperty("uuid", uuid == null ? "" : uuid.toString().replace("-", ""));
		hello.addProperty("code", Link.normalize(Config.get().inviteCode));
		Wire.write(o, hello);

		boolean answered = false;
		while (wanted) {
			JsonObject m;
			try {
				m = Wire.read(in);
			} catch (java.net.SocketTimeoutException te) {
				if (!answered) throw new NoAnswer();
				throw te;
			}
			if (!answered) {
				answered = true;
				if (broker != null && !broker.equals(Config.get().lastBroker)) {
					Config.get().lastBroker = broker;
					Config.save();
				}
				p.timeout(40_000); // the host sends a keepalive every 10s; silence means it's gone
			}
			String t = Wire.str(m, "t", "");
			switch (t) {
				case Wire.KEEPALIVE -> {}
				case "challenge" -> {
					try {
						sessionService().joinServer(uuid, session.getAccessToken(), Wire.str(m, "serverId", ""));
					} catch (Exception e) {
						DeflinkClient.LOGGER.info("Session join failed ({})", e.getMessage());
					}
					Wire.write(o, Wire.msg("auth"));
					// from now on all sending goes through the outbox (it also keeps the line alive)
					outbox = new Outbox(o, "Deflink team send", this::closeSocket);
				}
				case "pending" -> {
					status = Status.WAITING_APPROVAL;
					detail = "Waiting for the host to accept you...";
				}
				case "denied" -> throw new DeniedException(Wire.str(m, "why", "Not allowed"));
				case "welcome" -> {
					status = Status.ONLINE;
					detail = "Connected";
					connectedTo = label;
					failingSince = 0;
					inbound.add(m);
					if (takeoverTime > 0 && HostServer.running() == null) {
						// we were the backup host: hand our messages back to the real host
						inbound.add(Wire.msg("merge_back"));
					}
				}
				default -> inbound.add(m);
			}
		}
	}

	private com.mojang.authlib.minecraft.MinecraftSessionService sessionService;

	/** Checks the Minecraft login with Mojang. Returns null if fine, else what's wrong. */
	public String checkSession() {
		MinecraftClient mc = MinecraftClient.getInstance();
		Session session = mc.getSession();
		UUID uuid = session.getUuidOrNull();
		if (uuid == null) return "No Minecraft account (offline mode)";
		try {
			sessionService().joinServer(uuid, session.getAccessToken(), Long.toHexString(new java.util.Random().nextLong()));
			return null;
		} catch (com.mojang.authlib.exceptions.InvalidCredentialsException e) {
			return "login expired";
		} catch (Exception e) {
			return "couldn't check (" + e.getClass().getSimpleName() + ")";
		}
	}

	/** Proves to Mojang that I (this account) am making a request tied to serverId. Returns null if fine. Slow: not on the game thread. */
	public String proveAccount(String serverId) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Session session = mc.getSession();
		UUID uuid = session.getUuidOrNull();
		if (uuid == null) return "no Minecraft account (offline mode)";
		try {
			sessionService().joinServer(uuid, session.getAccessToken(), serverId);
			return null;
		} catch (com.mojang.authlib.exceptions.InvalidCredentialsException e) {
			return "your login expired, restart Minecraft";
		} catch (Exception e) {
			return "Mojang didn't answer (" + e.getClass().getSimpleName() + ")";
		}
	}

	private synchronized com.mojang.authlib.minecraft.MinecraftSessionService sessionService() {
		if (sessionService == null) {
			sessionService = new com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService(java.net.Proxy.NO_PROXY)
					.createMinecraftSessionService();
		}
		return sessionService;
	}

	/** Admins: take over hosting when nobody answers; give it back when the host returns. */
	private void backupDuty() {
		Config cfg = Config.get();
		TeamStore ts = TeamStore.get();
		long now = System.currentTimeMillis();
		HostServer h = HostServer.running();
		if (h != null && h.isBackupMode()) {
			if (now - lastProbe > 30_000) {
				lastProbe = now;
				boolean link = linkMode();
				String primary = cfg.teamAddress.trim(), code = cfg.inviteCode;
				Thread t = new Thread(() -> {
					if (link ? probeLink(code) : reachable(primary)) {
						MinecraftClient.getInstance().execute(() -> {
							DeflinkClient.LOGGER.info("Team host is back, handing over");
							HostServer.stop();
							reconnect();
						});
					}
				}, "Deflink probe");
				t.setDaemon(true);
				t.start();
			}
			return;
		}
		// Stand-in order: the host's first pick waits 20 s, the next 32 s, and so on, so the highest-ranked
		// teammate who is online takes over. Before starting we check nobody else already did.
		boolean link = linkMode();
		boolean canBackup = link ? ts.myRank() >= 1 && ts.myRank() < 99 : ts.isAdmin() && !cfg.publicAddress.isBlank();
		long wait = 20_000L + Math.max(0, Math.min(20, ts.myRank() - 1)) * 12_000L;
		if (h == null && cfg.backupHost && canBackup && !standInCheck
				&& failingSince > 0 && now - failingSince > wait && status != Status.ONLINE) {
			standInCheck = true;
			String code = cfg.inviteCode;
			Thread t = new Thread(() -> {
				boolean someone = link && probeStandIn(code);
				MinecraftClient.getInstance().execute(() -> {
					standInCheck = false;
					if (someone) { failingSince = System.currentTimeMillis(); return; } // connect to them instead
					if (HostServer.running() != null || status == Status.ONLINE) return;
					failingSince = 0;
					String err = HostServer.start(true, ts.myUuid(), ts.myName());
					if (err == null) {
						takeoverTime = System.currentTimeMillis();
						TeamStore.get().notice("The host is offline. You keep the team going until they're back.");
						reconnect();
					}
				});
			}, "Deflink stand-in check");
			t.setDaemon(true);
			t.start();
		}
	}

	private volatile boolean standInCheck;

	/** Is a teammate already standing in as host? */
	private static boolean probeStandIn(String code) {
		for (String broker : Mqtt.brokers()) {
			Pipe p = null;
			try {
				p = Link.connect(code, true, broker);
				p.timeout(5000);
				DataOutputStream o = new DataOutputStream(new BufferedOutputStream(p.out()));
				Wire.write(o, Wire.msg("probe"));
				JsonObject r = Wire.read(new DataInputStream(new BufferedInputStream(p.in())));
				if ("here".equals(Wire.str(r, "t", ""))) return true;
			} catch (Exception ignored) {
			} finally {
				if (p != null) p.close();
			}
		}
		return false;
	}

	/** Is the real host answering on the team code? */
	private static boolean probeLink(String code) {
		for (String broker : Mqtt.brokers()) if (probe(code, broker)) return true;
		return false;
	}

	/** Is the team's host answering through this broker? (Doesn't join, just asks "are you there?") */
	public static boolean probe(String code, String broker) {
		Pipe p = null;
		try {
			p = Link.connect(code, false, broker);
			p.timeout(6000);
			DataOutputStream o = new DataOutputStream(new BufferedOutputStream(p.out()));
			Wire.write(o, Wire.msg("probe"));
			JsonObject r = Wire.read(new DataInputStream(new BufferedInputStream(p.in())));
			return "here".equals(Wire.str(r, "t", ""));
		} catch (Exception ignored) {
			return false;
		} finally {
			if (p != null) p.close();
		}
	}

	public long takeoverTime() { return takeoverTime; }
	public void clearTakeover() { takeoverTime = 0; }

	private static boolean reachable(String addr) {
		if (addr == null || addr.isBlank()) return false;
		try (Socket s = new Socket()) {
			int colon = addr.lastIndexOf(':');
			String host = colon > 0 ? addr.substring(0, colon) : addr;
			int port = colon > 0 ? Integer.parseInt(addr.substring(colon + 1).trim()) : 25590;
			s.connect(new InetSocketAddress(host, port), 5000);
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	private final Object kick = new Object();

	/** Wait before retrying, but wake up at once when something changes (network back, Fix-it, new code). */
	private void sleepUnlessKicked(long ms) {
		synchronized (kick) {
			try { kick.wait(ms); } catch (InterruptedException ignored) {}
		}
	}

	/** Retry right now instead of waiting. */
	public void retryNow() {
		synchronized (kick) { kick.notifyAll(); }
	}

	private static void sleep(long ms) {
		try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
	}

	private static final class DeniedException extends Exception {
		DeniedException(String why) { super(why); }
	}

	/** Messages written while we were the backup host, to merge back. */
	public static JsonObject mergeMessage(JsonArray history) {
		JsonObject m = Wire.msg("merge");
		m.add("history", history);
		return m;
	}
}
