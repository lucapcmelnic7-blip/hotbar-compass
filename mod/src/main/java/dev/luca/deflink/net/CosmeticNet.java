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
	public static final int MAX_PROFILE = 4096, MAX_IMAGE = 300_000;

	private static final Map<String, Mqtt> conns = new ConcurrentHashMap<>();
	private static final Set<String> topics = ConcurrentHashMap.newKeySet();
	private static volatile Listener listener;
	private static volatile String myTopic;
	private static volatile byte[] myProfile;
	private static final Map<String, byte[]> myImages = new ConcurrentHashMap<>();
	private static volatile boolean started;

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
					l.profile(key, JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject());
				}
				case "i/" -> {
					if (payload.length == 0 || payload.length > MAX_IMAGE || !key.matches("[0-9a-f]{24}")) return;
					l.image(key, payload);
				}
				case "e/" -> {
					if (payload.length > 512 || !key.matches("[0-9a-f]{32}")) return;
					l.emote(key, JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject());
				}
				default -> {}
			}
		} catch (Exception ignored) {
		}
	}

	/** Publish my cosmetics (kept by the brokers). */
	public static void setMine(String uuid, JsonObject profile) {
		myTopic = P + "p/" + id(uuid);
		myProfile = profile.toString().getBytes(StandardCharsets.UTF_8);
		for (Mqtt m : conns.values()) {
			try { m.publish(myTopic, myProfile, true); } catch (Exception ignored) {}
		}
	}

	/** Publish a cape picture (kept by the brokers). */
	public static void putImage(String hash, byte[] png) {
		if (png.length > MAX_IMAGE) return;
		myImages.put(hash, png);
		while (myImages.size() > 4) myImages.remove(myImages.keySet().iterator().next());
		for (Mqtt m : conns.values()) {
			try { m.publish(P + "i/" + hash, png, true); } catch (Exception ignored) {}
		}
	}

	public static void emote(String uuid, JsonObject e) {
		byte[] d = e.toString().getBytes(StandardCharsets.UTF_8);
		for (Mqtt m : conns.values()) {
			try { m.publish(P + "e/" + id(uuid), d, false); } catch (Exception ignored) {}
		}
	}

	/** Players we can see: get their cosmetics and emotes; stop listening for ones out of sight. */
	public static void watch(Set<String> uuids) {
		Set<String> want = new java.util.HashSet<>();
		for (String u : uuids) {
			String i = id(u);
			want.add(P + "p/" + i);
			want.add(P + "e/" + i);
		}
		for (String t : topics) if (t.startsWith(P + "i/")) want.add(t);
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

	private static void sub(String t, boolean on) {
		for (Mqtt m : conns.values()) {
			try { if (on) m.subscribe(t); else m.unsubscribe(t); } catch (Exception ignored) {}
		}
	}
}
