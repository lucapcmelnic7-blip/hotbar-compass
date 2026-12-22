package dev.luca.deflink.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shares cosmetics with every Deflink player (not just your team), for free, through the same public
 * message brokers the team codes use. Each player's choice is a "retained" message the broker keeps,
 * so anyone who sees you gets it at once. Cape pictures are kept the same way, by their hash.
 *
 * Topics:
 *   dfl1c/p/UUID   your cosmetics (JSON, retained)
 *   dfl1c/i/HASH   a cape picture (PNG, retained)
 *   dfl1c/e/UUID   an emote you just started (JSON, not kept)
 *
 * Messages go to every broker; ones arriving twice are fine (the newest wins).
 */
public final class CosmeticNet {
	private CosmeticNet() {}

	public interface Listener {
		void profile(String uuid, JsonObject p);
		void image(String hash, byte[] png);
		void emote(String uuid, JsonObject e);
	}

	static final String P = "dfl1c/";
	public static final int MAX_PROFILE = 6144, MAX_IMAGE = 300_000;

	private static final Map<String, Mqtt> conns = new ConcurrentHashMap<>();
	private static final Set<String> topics = ConcurrentHashMap.newKeySet();
	private static volatile Listener listener;
	private static volatile String myTopic;
	private static volatile byte[] myProfile;
	private static final Map<String, byte[]> myImages = new ConcurrentHashMap<>();
	private static volatile boolean started;

	/** One sender per relay: writing to a dead or slow line can take ages, so the game thread never does it itself. */
	private static final Map<String, java.util.concurrent.ThreadPoolExecutor> SENDERS = new ConcurrentHashMap<>();

	private interface Send { void to(Mqtt m) throws Exception; }

	private static void all(Send what) {
		for (Map.Entry<String, Mqtt> e : conns.entrySet()) {
			Mqtt m = e.getValue();
			SENDERS.computeIfAbsent(e.getKey(), b -> new java.util.concurrent.ThreadPoolExecutor(1, 1, 0, java.util.concurrent.TimeUnit.SECONDS,
					new java.util.concurrent.LinkedBlockingQueue<>(500), r -> { Thread t = new Thread(r, "Deflink cosmetics out " + b); t.setDaemon(true); return t; },
					new java.util.concurrent.ThreadPoolExecutor.DiscardPolicy())) // 500 waiting = that relay is stuck; it gets everything again when it reconnects
					.execute(() -> { try { what.to(m); } catch (Exception ignored) {} });
		}
	}

	public static String id(String uuid) {
		return uuid.replace("-", "").toLowerCase(java.util.Locale.ROOT);
	}

	public static synchronized void start(Listener l) {
		listener = l;
		if (started) return;
		started = true;
		for (String b : Mqtt.brokers()) {
			Thread t = new Thread(() -> keep(b), "Deflink cosmetics " + b);
			t.setDaemon(true);
			t.start();
		}
	}

	public static int connected() {
		int n = 0;
		for (Mqtt m : conns.values()) if (!m.isClosed()) n++;
		return n;
	}

	private static void keep(String broker) {
		int wait = 2;
		while (true) {
			try {
				Mqtt m = new Mqtt(broker, CosmeticNet::onMessage, null);
				conns.put(broker, m);
				wait = 2;
				// (re)send what we have and (re)subscribe to everyone we're watching
				if (myTopic != null && myProfile != null) m.publish(myTopic, myProfile, true);
				for (Map.Entry<String, byte[]> e : myImages.entrySet()) m.publish(P + "i/" + e.getKey(), e.getValue(), true);
				for (String t : topics) m.subscribe(t);
				long lastRepublish = System.currentTimeMillis();
				while (!m.isClosed()) {
					Thread.sleep(1000);
					// brokers sometimes forget retained messages: say it again now and then
					if (System.currentTimeMillis() - lastRepublish > 15 * 60_000 && myTopic != null && myProfile != null) {
						lastRepublish = System.currentTimeMillis();
						m.publish(myTopic, myProfile, true);
					}
				}
			} catch (InterruptedException e) {
				return;
			} catch (Exception ignored) {
			}
			conns.remove(broker);
			try { Thread.sleep(wait * 1000L); } catch (InterruptedException e) { return; }
			wait = Math.min(wait * 2, 60);
		}
	}

	private static void onMessage(String topic, byte[] payload) {
		Listener l = listener;
		if (l == null || !topic.startsWith(P)) return;
		String rest = topic.substring(P.length());
		if (rest.length() < 3) return;
		String kind = rest.substring(0, 2), key = rest.substring(2);
		try {
			switch (kind) {
				case "p/" -> {
					if (payload.length == 0 || payload.length > MAX_PROFILE || !key.matches("[0-9a-f]{32}")) return;
					// signed by the player's own key, so nobody can dress someone else up
					String d = Ident.open(key, payload);
					if (d != null) l.profile(key, JsonParser.parseString(d).getAsJsonObject());
				}
				case "i/" -> {
					if (payload.length == 0 || payload.length > MAX_IMAGE || !key.matches("[0-9a-f]{24}")) return;
					l.image(key, payload);
				}
				case "e/" -> {
					if (payload.length > 1024 || !key.matches("[0-9a-f]{32}")) return;
					String d = Ident.open(key, payload);
					if (d != null) l.emote(key, JsonParser.parseString(d).getAsJsonObject());
				}
				case "t/", "r/", "a/", "l/" -> TeamDirectory.received(kind, key, payload);
				default -> {}
			}
		} catch (Exception ignored) {
		}
	}

	/** Publish my cosmetics (kept by the brokers). */
	public static void setMine(String uuid, JsonObject profile) {
		String topic = P + "p/" + id(uuid);
		byte[] sealed = Ident.seal(profile.toString());
		myTopic = topic;
		myProfile = sealed;
		all(m -> { m.publish(topic, sealed, true); });
	}

	/** Publish a cape picture (kept by the brokers). */
	public static void putImage(String hash, byte[] png) {
		if (png.length > MAX_IMAGE) return;
		myImages.put(hash, png);
		while (myImages.size() > 4) myImages.remove(myImages.keySet().iterator().next());
		all(m -> { m.publish(P + "i/" + hash, png, true); });
	}

	public static void emote(String uuid, JsonObject e) {
		byte[] d = Ident.seal(e.toString());
		all(m -> { m.publish(P + "e/" + id(uuid), d, false); });
	}

	/** Players we can see: get their cosmetics and emotes; stop listening for ones out of sight. */
	public static void watch(Set<String> uuids) {
		Set<String> want = new java.util.HashSet<>();
		for (String u : uuids) {
			String i = id(u);
			want.add(P + "p/" + i);
			want.add(P + "e/" + i);
		}
		for (String t : topics) if (t.startsWith(P + "i/") || t.startsWith(P + "t/") || t.startsWith(P + "r/") || t.startsWith(P + "a/") || t.startsWith(P + "l/")) want.add(t);
		for (String t : want) if (topics.add(t)) sub(t, true);
		for (String t : new java.util.ArrayList<>(topics)) if (!want.contains(t)) { topics.remove(t); sub(t, false); }
	}

	/** Fetch a cape picture once. */
	public static void wantImage(String hash) {
		String t = P + "i/" + hash;
		if (topics.add(t)) sub(t, true);
	}

	public static void gotImage(String hash) {
		String t = P + "i/" + hash;
		if (topics.remove(t)) sub(t, false);
	}

	// ---- used by the team list

	static void publish(String topic, byte[] data, boolean retain) {
		all(m -> { m.publish(topic, data, retain); });
	}

	/** Keep listening on a topic (also after reconnects). */
	static void listen(String topic, boolean on) {
		if (on ? topics.add(topic) : topics.remove(topic)) sub(topic, on);
	}

	private static void sub(String t, boolean on) {
		all(m -> { if (on) m.subscribe(t); else m.unsubscribe(t); });
	}
}
