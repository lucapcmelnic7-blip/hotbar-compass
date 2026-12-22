package dev.luca.deflink.net;

import com.mojang.authlib.exceptions.InvalidCredentialsException;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.session.Session;

import java.util.List;
import java.util.UUID;

/** Connects {@link TeamClient} to the game: account, settings, and standing in as host while the real one is away. */
public final class StandIn implements TeamClient.Env {
	private static final StandIn INSTANCE = new StandIn();

	public static void init() { TeamClient.init(INSTANCE); }

	// ------------------------------------------------------------------ what the connection needs

	@Override public String uuid() { return TeamStore.get().myUuid(); }
	@Override public String name() { return TeamStore.get().myName(); }
	@Override public String code() { return Link.normalize(Config.get().inviteCode); }
	@Override public String address() { return Config.get().teamAddress; }
	@Override public List<String> backups() { return List.copyOf(Config.get().backupAddresses); }

	@Override public int localPort() {
		HostServer h = HostServer.running();
		return h == null ? -1 : h.port();
	}

	@Override public void joinServer(String serverId) throws Exception {
		if (DEV) return;
		Session s = MinecraftClient.getInstance().getSession();
		service().joinServer(s.getUuidOrNull(), s.getAccessToken(), serverId);
	}

	@Override public String hostKey(String code) { return Config.get().hostKeys.getOrDefault(code, ""); }

	@Override public void rememberHostKey(String code, String pk) {
		var keys = Config.get().hostKeys;
		keys.put(code, pk);
		while (keys.size() > 20) keys.remove(keys.keySet().iterator().next());
		Config.save();
	}

	/** Running from the source code (automated tests): there's no real account to check. Never true in the game people install. */
	private static final boolean DEV = net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment();
	static { if (DEV) HostServer.testVerifier = (name, uuid) -> true; }

	private static MinecraftSessionService service;

	private static synchronized MinecraftSessionService service() {
		if (service == null) service = new YggdrasilAuthenticationService(java.net.Proxy.NO_PROXY).createMinecraftSessionService();
		return service;
	}

	/** Checks the Minecraft login with Mojang. Returns null if fine, else what's wrong. */
	public static String checkSession() {
		String e = proveAccount(Long.toHexString(new java.util.Random().nextLong()));
		return e == null ? null : e.contains("expired") ? "login expired" : e;
	}

	/** Proves to Mojang that this account is making a request tied to serverId. Returns null if fine. Slow. */
	public static String proveAccount(String serverId) {
		Session s = MinecraftClient.getInstance().getSession();
		UUID uuid = s.getUuidOrNull();
		if (uuid == null) return "No Minecraft account (offline mode)";
		try {
			service().joinServer(uuid, s.getAccessToken(), serverId);
			return null;
		} catch (InvalidCredentialsException e) {
			return "your login expired, restart Minecraft";
		} catch (Exception e) {
			return "Mojang didn't answer (" + e.getClass().getSimpleName() + ")";
		}
	}

	// ------------------------------------------------------------------ standing in

	private static long lastCheck, tookOverAt;
	private static volatile boolean checking;

	/** When we started standing in (0 = we aren't / it's handed back). */
	public static long tookOverAt() { return tookOverAt; }
	public static void handedBack() { tookOverAt = 0; }
	/** New team: nothing to hand back. */
	public static void reset() { tookOverAt = 0; }

	/** Every tick: take over hosting when nobody answers; give it back when the host returns. */
	public static void tick() {
		TeamClient tc = TeamClient.get();
		Config cfg = Config.get();
		TeamStore ts = TeamStore.get();
		long now = System.currentTimeMillis();
		if (checking || now - lastCheck < 1000) return;
		lastCheck = now;
		String code = Link.normalize(cfg.inviteCode);
		boolean link = cfg.teamAddress.isBlank() && Link.isTeamCode(code);
		HostServer h = HostServer.running();
		if (h != null && h.isBackupMode()) {
			if (!link || now - lastProbe < 8_000) return;
			lastProbe = now;
			String mine = h.data().code;
			run(() -> tc.hostAnswers(mine), yes -> {
				if (!yes || HostServer.running() != h) return;
				DeflinkClient.LOGGER.info("Team host is back, handing over");
				background(() -> { HostServer.stop("handover"); tc.reconnect(); });
			});
			return;
		}
		if (h != null || !link || !cfg.backupHost || tc.status() == TeamClient.Status.ONLINE || tc.status() == TeamClient.Status.OFF
				|| tc.status() == TeamClient.Status.DENIED || tc.failingSince() == 0) return;
		int rank = ts.myRank();
		if (rank < 1 || rank >= 99) return;
		// the first pick waits 10 s, the next 17 s, and so on, so the highest-ranked teammate who is online takes over
		if (now - tc.failingSince() < 10_000L + Math.min(20, rank - 1) * 7_000L) return;
		if (!code.equals(HostServer.replicaCode()) || tc.relaysUp() == 0) return; // no copy of THIS team, or no internet here
		run(() -> tc.standInAnswers(code) || tc.hostAnswers(code), someone -> {
			if (someone) { tc.resetFailing(); tc.retryNow(); return; }
			if (HostServer.running() != null || tc.isOnline() || !code.equals(Link.normalize(Config.get().inviteCode))) return;
			String me = ts.myUuid(), name = ts.myName();
			background(() -> {
				if (HostServer.start(true, me, name) != null) return;
				tookOverAt = System.currentTimeMillis();
				MinecraftClient.getInstance().execute(() -> ts.notice("The host is offline. You keep the team going until they're back."));
				tc.retryNow();
			});
		});
	}

	private static long lastProbe;

	private static void run(java.util.function.BooleanSupplier slow, java.util.function.Consumer<Boolean> then) {
		checking = true;
		background(() -> {
			boolean r = false;
			try { r = slow.getAsBoolean(); } finally {
				boolean res = r;
				MinecraftClient.getInstance().execute(() -> { checking = false; then.accept(res); });
			}
		});
	}

	public static void background(Runnable r) {
		Thread t = new Thread(() -> {
			try { r.run(); } catch (Throwable e) { DeflinkClient.LOGGER.warn("Deflink background task failed", e); }
		}, "Deflink background");
		t.setDaemon(true);
		t.start();
	}
}
