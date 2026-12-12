package dev.luca.deflink.net;

import dev.luca.deflink.config.Config;
import net.fabricmc.loader.api.FabricLoader;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The Fix-it button: checks everything that can stop Deflink from connecting, in plain words. */
public final class Doctor {
	public enum State { CHECKING, OK, WARN, FAIL, SKIP }

	public static final class Check {
		public final String name;
		public volatile State state = State.CHECKING;
		public volatile String result = "Checking...";
		public volatile String advice = "";

		Check(String name) { this.name = name; }

		void set(State s, String result, String advice) {
			this.result = result;
			this.advice = advice == null ? "" : advice;
			this.state = s;
		}
	}

	public final List<Check> checks = new CopyOnWriteArrayList<>();
	public volatile boolean done;
	public volatile String summary = "Checking...";

	public static String version() {
		return FabricLoader.getInstance().getModContainer("deflink").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	public void start() {
		Check net = add("Internet");
		Check relays = add("Free relays");
		Check login = add("Minecraft login");
		Check team = add("Your team");
		Check cos = add("Cosmetics");
		Thread t = new Thread(() -> { run(net, relays, login, team); cosmetics(cos); }, "Deflink fix-it");
		t.setDaemon(true);
		t.start();
	}

	private Check add(String n) {
		Check c = new Check(n);
		checks.add(c);
		return c;
	}

	private void run(Check net, Check relays, Check login, Check team) {
		Config cfg = Config.get();
		try {
			// 1. internet
			boolean online = tcp("sessionserver.mojang.com", 443) || tcp("1.1.1.1", 443);
			if (online) net.set(State.OK, "Connected", null);
			else net.set(State.FAIL, "No internet", "Check your Wi-Fi or cable, then press Check again.");

			// 2. relays (all at once)
			String[] brokers = Mqtt.brokers();
			boolean[] up = new boolean[brokers.length];
			Thread[] ts = new Thread[brokers.length];
			for (int i = 0; i < brokers.length; i++) {
				int k = i;
				ts[i] = new Thread(() -> {
					String b = brokers[k];
					int colon = b.lastIndexOf(':');
					up[k] = tcp(b.substring(0, colon), Integer.parseInt(b.substring(colon + 1)));
				});
				ts[i].setDaemon(true);
				ts[i].start();
			}
			for (Thread th : ts) th.join(7000);
			int n = 0;
			for (boolean b : up) if (b) n++;
			boolean advanced = !cfg.teamAddress.isBlank();
			if (n == 0) relays.set(advanced ? State.WARN : State.FAIL, "None reachable",
					advanced ? "You use a direct address, so this is OK." :
							"This network blocks them (school/work Wi-Fi, firewall or antivirus). Allow Java in your firewall or try another network.");
			else relays.set(State.OK, n + " of " + brokers.length + " reachable", n < brokers.length ? "That's enough." : null);

			// 3. login
			if (!online) login.set(State.SKIP, "Skipped (no internet)", null);
			else {
				String err = TeamClient.get().checkSession();
				if (err == null) login.set(State.OK, "Valid", null);
				else if (err.equals("login expired")) login.set(State.FAIL, "Expired", "Close Minecraft and open it again from the launcher (log in again if asked).");
				else login.set(State.WARN, err, "If teammates can't see you, restart Minecraft from the launcher.");
			}

			// 4. team
			TeamClient tc = TeamClient.get();
			HostServer h = HostServer.running();
			String code = Link.normalize(cfg.inviteCode);
			if (h != null) {
				if (!h.usesTeamCode()) team.set(State.OK, "You're hosting (direct address)", null);
				else if (h.brokersUp() > 0) team.set(State.OK, "You're hosting, reachable", "Teammates join with your code. Keep Minecraft open.");
				else team.set(State.FAIL, "You're hosting, but nobody can reach you", "See \"Free relays\" above.");
			} else if (tc.status() == TeamClient.Status.DENIED) {
				String why = tc.detail();
				boolean ver = why.toLowerCase().contains("version") || why.toLowerCase().contains("update");
				team.set(State.FAIL, why, ver ? "Everyone needs the same Deflink version (yours: " + version() + ")." : "Ask your host or an admin.");
			} else if (tc.isOnline()) {
				team.set(State.OK, "Connected", null);
			} else if (advanced) {
				team.set(State.WARN, "Direct address: " + cfg.teamAddress, "Make sure the host's playit.gg tunnel is running.");
			} else if (code.isEmpty()) {
				team.set(State.WARN, "Not in a team yet", "Paste a team code and press Join, or create a team.");
			} else if (!Link.isTeamCode(code)) {
				team.set(State.FAIL, "Bad team code", "Ask a teammate to send the code again (DFL-XXXX-XXXX-XXXX).");
			} else if (n == 0) {
				team.set(State.SKIP, "Can't check (relays blocked)", null);
			} else {
				boolean here = false;
				for (int i = 0; i < brokers.length && !here; i++) if (up[i]) here = TeamClient.probe(code, brokers[i]);
				if (here) team.set(State.WARN, "Host is online", "Reconnecting now...");
				else team.set(State.FAIL, "Host isn't answering", "The host's Minecraft must be open. If it is, ask them to press Fix-it too. (An admin can stand in.)");
			}

			// fixes we can do ourselves: forget the remembered relay and reconnect right away
			cfg.lastBroker = "";
			Config.save();
			if (tc.status() != TeamClient.Status.OFF || h != null || Link.isTeamCode(code) || advanced) {
				if (!tc.isOnline()) tc.start();
			}
			int fails = 0, warns = 0;
			for (Check c : checks) {
				if (c.state == State.FAIL) fails++;
				if (c.state == State.WARN) warns++;
			}
			summary = fails == 0 ? (tc.isOnline() || h != null ? "All good!" : "Looks fine. Reconnecting...") : fails == 1 ? "Found 1 problem" : "Found " + fails + " problems";
		} catch (Exception e) {
			summary = "Fix-it hit an error: " + e.getClass().getSimpleName();
		} finally {
			for (Check c : checks) if (c.state == State.CHECKING) c.set(State.SKIP, "Skipped", null);
			done = true;
		}
	}

	private void cosmetics(Check c) {
		int n = CosmeticNet.connected();
		if (n > 0) c.set(State.OK, "Sharing (" + n + " relays)", null);
		else c.set(State.WARN, "Not connected", "Others can't see your cosmetics right now. It retries by itself.");
	}

	private static boolean tcp(String host, int port) {
		try (Socket s = new Socket()) {
			s.connect(new InetSocketAddress(host, port), 5000);
			return true;
		} catch (Exception e) {
			return false;
		}
	}
}
