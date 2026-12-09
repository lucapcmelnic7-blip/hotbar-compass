package dev.luca.deflink.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.DeflinkConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.session.Session;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The link to the relay. Runs on background threads; incoming messages are queued
 * and handled on the game thread by {@link #drain}.
 */
public final class RelayConnection {
	public static final int PROTOCOL = 1;

	public enum Status { OFFLINE, CONNECTING, LOGGING_IN, ONLINE, STOPPED }

	private static final RelayConnection INSTANCE = new RelayConnection();
	public static RelayConnection get() { return INSTANCE; }

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "Deflink relay");
		t.setDaemon(true);
		return t;
	});
	private final ConcurrentLinkedQueue<JsonObject> inbound = new ConcurrentLinkedQueue<>();

	private volatile WebSocket socket;
	private volatile Status status = Status.OFFLINE;
	private volatile String statusDetail = "";
	private CompletableFuture<?> sendChain = CompletableFuture.completedFuture(null);
	private int retryDelay = 2;
	private int generation = 0;
	private int nextRef = 1;

	private RelayConnection() {}

	public Status status() { return status; }
	public String statusDetail() { return statusDetail; }
	public boolean isOnline() { return status == Status.ONLINE; }

	public synchronized void connect() {
		if (status == Status.CONNECTING || status == Status.LOGGING_IN || status == Status.ONLINE) return;
		int gen = ++generation;
		status = Status.CONNECTING;
		statusDetail = "Connecting...";
		URI uri;
		try {
			uri = URI.create(DeflinkConfig.get().relayUrl);
		} catch (IllegalArgumentException e) {
			stop("Bad relay address in config/deflink.json");
			return;
		}
		http.newWebSocketBuilder()
				.connectTimeout(Duration.ofSeconds(10))
				.buildAsync(uri, new Listener(gen))
				.whenComplete((ws, ex) -> {
					if (ex != null) onDisconnected(gen, "Can't reach the relay");
				});
	}

	/** Drop the connection and connect again right away (used after changing the relay address). */
	public synchronized void reconnect() {
		generation++;
		WebSocket ws = socket;
		socket = null;
		if (ws != null) ws.abort();
		status = Status.OFFLINE;
		retryDelay = 2;
		connect();
	}

	/** Sends a message and returns its ref, so replies and errors can be matched to it. */
	public int send(JsonObject msg) {
		int ref;
		synchronized (this) { ref = nextRef++; }
		msg.addProperty("ref", ref);
		sendRaw(msg);
		return ref;
	}

	private synchronized void sendRaw(JsonObject msg) {
		WebSocket ws = socket;
		if (ws == null) return;
		String text = msg.toString();
		// java.net.http allows only one send at a time, so sends are chained.
		sendChain = sendChain.handle((a, b) -> null).thenCompose(v -> ws.sendText(text, true));
	}

	/** Called every client tick on the game thread. */
	public void drain(java.util.function.Consumer<JsonObject> handler) {
		JsonObject m;
		while ((m = inbound.poll()) != null) {
			try {
				handler.accept(m);
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Error handling relay message {}", m, e);
			}
		}
	}

	private void stop(String why) {
		status = Status.STOPPED;
		statusDetail = why;
		inbound.add(statusEvent());
	}

	private synchronized void onDisconnected(int gen, String why) {
		if (gen != generation) return;
		socket = null;
		if (status == Status.STOPPED) return;
		status = Status.OFFLINE;
		statusDetail = why + " - retrying in " + retryDelay + "s";
		inbound.add(statusEvent());
		int delay = retryDelay;
		retryDelay = Math.min(60, retryDelay * 2);
		worker.schedule(() -> {
			if (gen == generation) connect();
		}, delay, TimeUnit.SECONDS);
	}

	private JsonObject statusEvent() {
		JsonObject o = new JsonObject();
		o.addProperty("t", "_status");
		return o;
	}

	private com.mojang.authlib.minecraft.MinecraftSessionService sessionService;

	/** Mojang's session service, the same one the game uses when joining a server. */
	private synchronized com.mojang.authlib.minecraft.MinecraftSessionService sessionService() {
		if (sessionService == null) {
			sessionService = new com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService(java.net.Proxy.NO_PROXY)
					.createMinecraftSessionService();
		}
		return sessionService;
	}

	private void login(WebSocket ws, int gen, String serverId) {
		// Prove we own this Minecraft account: the same handshake a real server uses.
		worker.execute(() -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			Session session = mc.getSession();
			try {
				sessionService().joinServer(session.getUuidOrNull(), session.getAccessToken(), serverId);
			} catch (Exception e) {
				// Offline/dev accounts can't do this. A real relay will refuse us; a test relay won't care.
				DeflinkClient.LOGGER.info("Session check failed ({}), trying anyway", e.getMessage());
			}
			if (gen != generation) return;
			JsonObject auth = new JsonObject();
			auth.addProperty("t", "auth");
			sendRaw(auth);
		});
	}

	private final class Listener implements WebSocket.Listener {
		private final int gen;
		private final StringBuilder buffer = new StringBuilder();

		Listener(int gen) { this.gen = gen; }

		@Override
		public void onOpen(WebSocket ws) {
			synchronized (RelayConnection.this) {
				if (gen != generation) { ws.abort(); return; }
				socket = ws;
				sendChain = CompletableFuture.completedFuture(null);
				status = Status.LOGGING_IN;
				statusDetail = "Logging in...";
			}
			Session session = MinecraftClient.getInstance().getSession();
			UUID uuid = session.getUuidOrNull();
			JsonObject hello = new JsonObject();
			hello.addProperty("t", "hello");
			hello.addProperty("v", PROTOCOL);
			hello.addProperty("name", session.getUsername());
			hello.addProperty("uuid", uuid == null ? "" : uuid.toString().replace("-", ""));
			sendRaw(hello);
			ws.request(1);
		}

		@Override
		public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
			buffer.append(data);
			if (last) {
				String text = buffer.toString();
				buffer.setLength(0);
				try {
					JsonObject m = JsonParser.parseString(text).getAsJsonObject();
					String t = m.has("t") ? m.get("t").getAsString() : "";
					if (t.equals("challenge")) {
						login(ws, gen, m.get("serverId").getAsString());
					} else {
						if (t.equals("ready")) {
							status = Status.ONLINE;
							statusDetail = "Connected";
							retryDelay = 2;
						}
						inbound.add(m);
					}
				} catch (Exception e) {
					DeflinkClient.LOGGER.warn("Bad message from relay: {}", text);
				}
			}
			ws.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
			switch (code) {
				case 4001 -> stop("Couldn't verify your Minecraft account");
				case 4003 -> stop("This account is banned from Deflink");
				case 4004 -> stop("Deflink is outdated - please update the mod");
				case 4000 -> stop("You logged in to Deflink from another game");
				default -> onDisconnected(gen, "Disconnected");
			}
			return null;
		}

		@Override
		public void onError(WebSocket ws, Throwable error) {
			onDisconnected(gen, "Connection lost");
		}
	}
}
