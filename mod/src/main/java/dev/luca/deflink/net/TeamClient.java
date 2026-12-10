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
	private volatile Socket socket;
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

	public void reconnect() {
		closeSocket();
	}

	private void closeSocket() {
		Socket s = socket;
		if (s != null) try { s.close(); } catch (Exception ignored) {}
	}

	/** Queue a message for the host. Never blocks the game; dropped when not connected. */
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

	private List<String> addresses() {
		Config cfg = Config.get();
		LinkedHashSet<String> list = new LinkedHashSet<>();
		HostServer h = HostServer.running();
		if (h != null) list.add("127.0.0.1:" + h.port());
		if (!cfg.teamAddress.isBlank()) list.add(cfg.teamAddress.trim());
		for (String b : cfg.backupAddresses) if (!b.isBlank() && !b.equalsIgnoreCase(cfg.publicAddress)) list.add(b.trim());
		return new ArrayList<>(list);
	}

	private void loop() {
		int delay = 2;
		while (wanted) {
			boolean any = false;
			for (String addr : addresses()) {
				if (!wanted) break;
				status = Status.CONNECTING;
				detail = "Connecting to " + addr;
				try {
					runSession(addr);
					any = true;
					delay = 2;
				} catch (DeniedException d) {
					status = Status.DENIED;
					detail = d.getMessage();
					wanted = false;
					TeamStore.get().notice(detail);
					return;
				} catch (Exception e) {
					DeflinkClient.LOGGER.debug("Team connection to {} failed: {}", addr, e.toString());
				} finally {
					Outbox ob = outbox;
					if (ob != null) ob.close();
					closeSocket();
					socket = null;
					outbox = null;
					connectedTo = "";
					if (status == Status.ONLINE || status == Status.WAITING_APPROVAL) {
						inbound.add(Wire.msg("disconnected"));
					}
				}
				if (any) break;
			}
			if (!wanted) break;
			if (addresses().isEmpty()) {
				status = Status.OFF;
				detail = "No team address set";
			} else {
				status = Status.CONNECTING;
				detail = "Can't reach the team host, retrying...";
				if (failingSince == 0) failingSince = System.currentTimeMillis();
			}
			sleep(delay * 1000L);
			delay = Math.min(delay * 2, 30);
		}
		status = Status.OFF;
	}

	private void runSession(String addr) throws Exception {
		String host = addr;
		int port = 25590;
		int colon = addr.lastIndexOf(':');
		if (colon > 0) {
			host = addr.substring(0, colon);
			port = Integer.parseInt(addr.substring(colon + 1).trim());
		}
		Socket s = new Socket();
		socket = s;
		s.connect(new InetSocketAddress(host, port), 8000);
		s.setTcpNoDelay(true);
		s.setSoTimeout(40_000); // the host sends a keepalive every 10s; silence means it's gone
		DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
		DataOutputStream o = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));

		MinecraftClient mc = MinecraftClient.getInstance();
		Session session = mc.getSession();
		UUID uuid = session.getUuidOrNull();
		JsonObject hello = Wire.msg("hello");
		hello.addProperty("proto", Wire.PROTOCOL);
		hello.addProperty("name", session.getUsername());
		hello.addProperty("uuid", uuid == null ? "" : uuid.toString().replace("-", ""));
		hello.addProperty("code", Config.get().inviteCode.trim());
		Wire.write(o, hello);

		while (wanted) {
			JsonObject m = Wire.read(in);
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
					connectedTo = addr;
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
				String primary = cfg.teamAddress.trim();
				new Thread(() -> {
					if (reachable(primary)) {
						MinecraftClient.getInstance().execute(() -> {
							DeflinkClient.LOGGER.info("Team host is back, handing over");
							HostServer.stop();
							reconnect();
						});
					}
				}, "Deflink probe").start();
			}
			return;
		}
		if (h == null && ts.isAdmin() && cfg.backupHost && !cfg.publicAddress.isBlank()
				&& failingSince > 0 && now - failingSince > 20_000 && status != Status.ONLINE) {
			failingSince = 0;
			String err = HostServer.start(true, ts.myUuid(), ts.myName());
			if (err == null) {
				takeoverTime = now;
				TeamStore.get().notice("The host is offline. You are now the backup host.");
				reconnect();
			}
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
