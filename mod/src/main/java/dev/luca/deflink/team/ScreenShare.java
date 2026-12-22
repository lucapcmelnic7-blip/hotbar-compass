package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.stream.Lines;
import dev.luca.deflink.stream.VideoIn;
import dev.luca.deflink.stream.VideoOut;
import net.minecraft.client.MinecraftClient;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Screen share: a teammate asks to watch, you allow it and your game is streamed to them as real video
 * (see {@link dev.luca.deflink.video.Encoder}), straight from PC to PC when that works.
 *
 * Messages ("share", op):
 *   req     viewer -> sharer   may I watch?
 *   ok/no   sharer -> viewer   answer
 *   alive   viewer -> sharer   still watching (every second), with the wanted size / speed and the newest picture seen
 *   stop    either way         stop
 */
public final class ScreenShare {
	private ScreenShare() {}

	// ---- sharing (my screen)
	private static final VideoOut OUT = new VideoOut(Lines.SCREEN, "screen share");

	// ---- watching (their screen)
	public static volatile String watching = null;
	public static volatile String watchState = "";
	private static long lastAlive;
	private static volatile VideoIn in;

	static { Lines.onFrame(Lines.SCREEN, (from, d) -> { VideoIn i = in; if (i != null && i.from.equals(from)) i.frame(d); }); }

	public static boolean isSharing() { return OUT.active(); }
	public static java.util.Set<String> watchers() { return OUT.who(); }
	public static boolean isWatchedBy(String uuid) { return OUT.has(uuid); }
	public static VideoOut out() { return OUT; }

	/** They have a menu open (inventory, chest...): the controller then gets a mouse pointer. */
	public static boolean remoteScreenOpen() { VideoIn i = in; return i != null && (i.flags & 1) != 0; }

	/** When each teammate last asked me (stops popup spam). */
	static final java.util.Map<String, Long> ASKED_ME = new java.util.concurrent.ConcurrentHashMap<>();
	/** When I last asked each teammate (watch or control), for the 10 second cooldown. */
	static final java.util.Map<String, Long> LAST_ASK = new java.util.concurrent.ConcurrentHashMap<>();
	public static final long ASK_COOLDOWN = 10_000;
	private static final Set<String> asked = ConcurrentHashMap.newKeySet();

	/** Seconds left before I can ask this teammate again (0 = now). */
	public static int askWait(String uuid, String what) {
		if (!Config.get().shareAskCooldown) return 0;
		Long t = LAST_ASK.get(what + uuid);
		long left = t == null ? 0 : ASK_COOLDOWN - (System.currentTimeMillis() - t);
		return left <= 0 ? 0 : (int) Math.ceil(left / 1000.0);
	}

	/** Ask a teammate to watch their screen. */
	public static void requestWatch(String uuid) {
		int wait = askWait(uuid, "w");
		if (wait > 0) { watchState = "You asked a moment ago. You can ask again in " + wait + "s"; return; }
		LAST_ASK.put("w" + uuid, System.currentTimeMillis());
		closeIn();
		watching = uuid;
		watchState = "Asking " + TeamStore.get().nameOf(uuid) + " to share...";
		send(uuid, "req");
	}

	private static void closeIn() {
		VideoIn i = in;
		in = null;
		if (i != null) i.close();
	}

	public static void stopWatching() {
		String w = watching;
		if (w != null) send(w, "stop");
		watching = null;
		closeIn();
		RemoteControl.stopControlling();
	}

	public static void stopSharing() {
		for (String u : java.util.List.copyOf(OUT.who())) send(u, "stop");
		OUT.clear();
		RemoteControl.stopAll("Screen share stopped");
	}

	/** Left the team. */
	public static void stopAll() {
		OUT.clear();
		watching = null;
		asked.clear();
		closeIn();
	}

	private static void send(String to, String op) { send(to, op, false); }

	private static void send(String to, String op, boolean key) {
		JsonObject m = Wire.msg("share");
		m.addProperty("to", to);
		m.addProperty("op", op);
		if (op.equals("req") || op.equals("alive")) {
			// what I'd like to receive (the sharer sends the best any watcher asked for)
			Config c = Config.get();
			m.addProperty("fps", c.shareFps);
			m.addProperty("res", c.shareRes);
			m.addProperty("q", c.shareQuality);
			VideoIn i = in;
			if (i != null) m.addProperty("n", i.lastNo);
			if (key) m.addProperty("key", true);
		}
		TeamClient.get().send(m);
	}

	/** The watcher changed quality: tell the sharer now. */
	public static void settingsChanged() {
		if (watching != null) send(watching, "alive");
	}

	static void receive(JsonObject m) {
		String from = Wire.str(m, "from", "");
		String op = Wire.str(m, "op", "");
		TeamStore ts = TeamStore.get();
		switch (op) {
			case "req" -> {
				// screens are shared inside the team call, unless this PC lets teammates in without asking (an unattended host)
				boolean open = Config.get().controlNoAsk || Config.get().shareScreenNoAsk;
				if (!open && (!Voice.inCall || !Voice.callers.containsKey(from))) { send(from, "nocall"); return; }
				if (OUT.has(from) || open) { allow(from, m); return; }
				if (!asked.add(from)) return; // one question at a time
				Long prev = ASKED_ME.put("w" + from, System.currentTimeMillis());
				if (prev != null && System.currentTimeMillis() - prev < ASK_COOLDOWN) { asked.remove(from); send(from, "no"); return; }
				ts.ask(ts.nameOf(from) + " wants to watch", "They will see your screen until you stop it.", "minecraft:spyglass", "Let them watch", "No",
						() -> { asked.remove(from); allow(from, m); },
						() -> { asked.remove(from); send(from, "no"); });
			}
			case "ok" -> {
				if (!from.equals(watching)) return;
				if (in == null || !in.from.equals(from)) {
					closeIn();
					in = new VideoIn(from, () -> { if (from.equals(watching)) send(from, "alive", true); });
				}
				watchState = "Connected, waiting for picture...";
				lastAlive = 0;
			}
			case "no" -> { if (from.equals(watching)) watchState = ts.nameOf(from) + " said no"; }
			case "nocall" -> { if (from.equals(watching)) watchState = ts.nameOf(from) + " isn't in the call. Ask them to join it."; }
			case "alive" -> OUT.alive(from, m);
			case "stop" -> {
				if (OUT.remove(from)) {
					ts.notice(ts.nameOf(from) + " stopped watching");
					if (from.equals(RemoteControl.controlledBy)) RemoteControl.stopAll(null);
				}
				if (from.equals(watching)) { watchState = ts.nameOf(from) + " stopped sharing"; closeIn(); RemoteControl.stopControlling(); }
			}
			default -> {}
		}
	}

	private static void allow(String uuid, JsonObject wish) {
		OUT.add(uuid);
		OUT.alive(uuid, wish);
		send(uuid, "ok");
		TeamStore.get().notice("Sharing your screen with " + TeamStore.get().nameOf(uuid));
	}

	/** Called every frame (render thread). */
	public static void tick() {
		long now = System.currentTimeMillis();
		VideoIn i = in;
		if (watching != null && i != null && now - lastAlive > 1000) {
			lastAlive = now;
			send(watching, "alive");
		}
		if (i != null) {
			i.upload();
			if (i.hasFrame()) watchState = "";
		}
		if (!OUT.active()) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		var fb = mc.getFramebuffer();
		OUT.frame(fb.getColorAttachmentView(), fb.textureWidth, fb.textureHeight, true, mc.currentScreen != null ? 1 : 0);
	}

	public static net.minecraft.util.Identifier picture() { VideoIn i = in; return i == null ? null : i.id; }
	public static int frameW() { VideoIn i = in; return i == null ? 0 : i.width(); }
	public static int frameH() { VideoIn i = in; return i == null ? 0 : i.height(); }
	public static boolean hasFrame() { VideoIn i = in; return i != null && i.hasFrame(); }
	public static long lastFrameAt() { VideoIn i = in; return i == null ? 0 : i.lastAt; }
	public static int fps() { VideoIn i = in; return i == null ? 0 : i.fps; }
	public static int kbps() { VideoIn i = in; return i == null ? 0 : i.kbps; }
}
