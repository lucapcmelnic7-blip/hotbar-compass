package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Identifier;

import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Screen share: a teammate asks to watch, you allow it (R) and your game is streamed to them,
 * about 8 frames a second at 480p, as small JPEGs. Frames are skipped when the line is busy.
 *
 * Messages ("share", op):
 *   req     viewer -> sharer   may I watch?
 *   ok/no   sharer -> viewer   answer
 *   f       sharer -> viewer   a frame {img, w, h, n}
 *   alive   viewer -> sharer   still watching (every 2s)
 *   stop    either way         stop
 */
public final class ScreenShare {
	private ScreenShare() {}

	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Deflink screen share");
		t.setDaemon(true);
		return t;
	});

	// ---- sharing (my screen)
	/** Teammates watching me -> last "alive" time. */
	public static final Map<String, Long> watchers = new ConcurrentHashMap<>();
	private static volatile boolean encoding;
	private static long lastFrame;
	private static int frameNo;
	private static volatile int targetLines = 720;
	private static volatile float jpegQuality = 0.7f;

	// ---- watching (their screen)
	public static volatile String watching = null;
	public static volatile String watchState = "";
	private static long lastAlive;
	public static volatile long lastFrameAt;
	public static volatile int fps;
	public static volatile int kbps;
	private static int framesThisSecond, bytesThisSecond;
	private static long secondStart;
	private static volatile NativeImage pending;
	private static NativeImageBackedTexture texture;
	private static int texW, texH;
	public static final Identifier FRAME_ID = Identifier.of(DeflinkClient.MOD_ID, "share/frame");
	private static final Set<String> asked = ConcurrentHashMap.newKeySet();

	public static boolean isSharing() { return !watchers.isEmpty(); }

	/** Sharer has a menu open (inventory, chest...): the controller then gets a mouse pointer. */
	private static volatile boolean myScreenOpen;
	public static volatile boolean remoteScreenOpen;

	/** Ask a teammate to watch their screen. */
	public static void requestWatch(String uuid) {
		watching = uuid;
		watchState = "Asking " + TeamStore.get().nameOf(uuid) + " to share...";
		lastFrameAt = 0;
		send(uuid, "req");
	}

	public static void stopWatching() {
		String w = watching;
		if (w != null) send(w, "stop");
		watching = null;
		RemoteControl.stopControlling();
	}

	public static void stopSharing() {
		for (String u : watchers.keySet()) send(u, "stop");
		watchers.clear();
		RemoteControl.stopAll("Screen share stopped");
	}

	public static void stopAll() {
		watchers.clear();
		watching = null;
	}

	private static void send(String to, String op) {
		JsonObject m = Wire.msg("share");
		m.addProperty("to", to);
		m.addProperty("op", op);
		if (op.equals("req") || op.equals("alive")) {
			// what I'd like to receive (the sharer sends the best any watcher asked for)
			Config c = Config.get();
			m.addProperty("fps", c.shareFps);
			m.addProperty("res", c.shareRes);
			m.addProperty("q", c.shareQuality);
		}
		TeamClient.get().send(m);
	}

	/** The watcher changed quality: tell the sharer now. */
	public static void settingsChanged() {
		if (watching != null) send(watching, "alive");
	}

	/** Per watcher: fps, resolution (lines; 0 = full), JPEG quality x100. */
	private static final Map<String, int[]> wishes = new ConcurrentHashMap<>();

	static void receive(JsonObject m) {
		String from = Wire.str(m, "from", "");
		String op = Wire.str(m, "op", "");
		TeamStore ts = TeamStore.get();
		switch (op) {
			case "req" -> {
				// screens are shared inside the team call, unless this PC lets teammates in without asking (an unattended host)
				boolean open = Config.get().controlNoAsk || Config.get().shareScreenNoAsk;
				if (!open && (!Voice.inCall || !Voice.callers.containsKey(from))) { send(from, "nocall"); return; }
				wish(from, m);
				if (watchers.containsKey(from)) { send(from, "ok"); return; }
				if (open || Config.get().shareScreenNoAsk) { allow(from); return; }
				if (!asked.add(from)) return; // one question at a time
				ts.ask(ts.nameOf(from) + " wants to watch", "They will see your screen until you stop it.", "minecraft:spyglass", "Let them watch", "No",
						() -> { asked.remove(from); allow(from); },
						() -> { asked.remove(from); send(from, "no"); });
			}
			case "ok" -> { if (from.equals(watching)) watchState = "Connected, waiting for picture..."; }
			case "no" -> { if (from.equals(watching)) watchState = ts.nameOf(from) + " said no"; }
			case "nocall" -> { if (from.equals(watching)) watchState = ts.nameOf(from) + " isn't in the call. Ask them to join it."; }
			case "alive" -> {
				if (watchers.containsKey(from)) watchers.put(from, System.currentTimeMillis());
				wish(from, m);
			}
			case "stop" -> {
				if (watchers.remove(from) != null) {
					ts.notice(ts.nameOf(from) + " stopped watching");
					RemoteControl.stopAll(null);
				}
				if (from.equals(watching)) watchState = ts.nameOf(from) + " stopped sharing";
			}
			case "f" -> {
				if (!from.equals(watching)) return;
				String b64 = Wire.str(m, "img", "");
				remoteScreenOpen = Wire.bool(m, "scr");
				WORKER.execute(() -> decode(b64));
			}
			default -> {}
		}
	}

	private static void wish(String from, JsonObject m) {
		if (!m.has("fps")) return;
		int fps = Math.max(1, Math.min(60, Wire.num(m, "fps", 20)));
		int res = Wire.num(m, "res", 720);
		if (res != 0) res = Math.max(240, Math.min(2160, res));
		int q = (int) Math.round(Math.max(0.3, Math.min(0.95, Wire.dbl(m, "q", 0.7))) * 100);
		wishes.put(from, new int[]{fps, res, q});
	}

	private static void allow(String uuid) {
		watchers.put(uuid, System.currentTimeMillis());
		send(uuid, "ok");
		TeamStore.get().notice("Sharing your screen with " + TeamStore.get().nameOf(uuid));
	}

	/** Called every frame (render thread). */
	public static void tick() {
		long now = System.currentTimeMillis();
		// watchers that went quiet are dropped
		watchers.entrySet().removeIf(e -> now - e.getValue() > 8000);
		if (watching != null && now - lastAlive > 2000) {
			lastAlive = now;
			send(watching, "alive");
		}
		NativeImage img = pending;
		if (img != null) {
			pending = null;
			upload(img);
		}
		if (watchers.isEmpty() || encoding) return;
		int fps = 1, res = 240, jq = 30;
		for (String u : watchers.keySet()) {
			int[] w = wishes.getOrDefault(u, new int[]{20, 720, 70});
			fps = Math.max(fps, w[0]);
			res = res == 0 || w[1] == 0 ? 0 : Math.max(res, w[1]);
			jq = Math.max(jq, w[2]);
		}
		if (now - lastFrame < 1000 / fps) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || !TeamClient.get().isOnline()) return;
		// the line can't keep up: skip this frame (never lowers the quality you picked)
		if (TeamClient.get().queuedBytes() > 3_000_000) return;
		lastFrame = now;
		targetLines = res;
		jpegQuality = jq / 100f;
		encoding = true;
		myScreenOpen = mc.currentScreen != null;
		try {
			ScreenshotRecorder.takeScreenshot(mc.getFramebuffer(), image -> {
				try (NativeImage full = image) {
					int w = full.getWidth(), h = full.getHeight();
					int oh = targetLines == 0 ? h : Math.min(h, targetLines), ow = Math.max(1, w * oh / Math.max(1, h));
					int[] px = new int[ow * oh];
					// nearest-neighbour shrink while copying (fast); JPEG smooths it anyway
					for (int y = 0; y < oh; y++) {
						int sy = y * h / oh;
						for (int x = 0; x < ow; x++) px[y * ow + x] = full.getColorArgb(x * w / ow, sy);
					}
					WORKER.execute(() -> encodeAndSend(px, ow, oh));
				} catch (Throwable t) {
					encoding = false;
				}
			});
		} catch (Throwable t) {
			encoding = false;
		}
	}

	private static void encodeAndSend(int[] px, int w, int h) {
		try {
			java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
			bi.setRGB(0, 0, w, h, px, 0, w);
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(64 * 1024);
			javax.imageio.ImageWriter wr = javax.imageio.ImageIO.getImageWritersByFormatName("jpg").next();
			javax.imageio.ImageWriteParam p = wr.getDefaultWriteParam();
			p.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
			p.setCompressionQuality(jpegQuality);
			try (javax.imageio.stream.ImageOutputStream ios = javax.imageio.ImageIO.createImageOutputStream(out)) {
				wr.setOutput(ios);
				wr.write(null, new javax.imageio.IIOImage(bi, null, null), p);
			} finally {
				wr.dispose();
			}
			String b64 = Base64.getEncoder().encodeToString(out.toByteArray());
			frameNo++;
			for (String u : watchers.keySet()) {
				JsonObject m = Wire.msg("share");
				m.addProperty("to", u);
				m.addProperty("op", "f");
				m.addProperty("n", frameNo);
				m.addProperty("scr", myScreenOpen);
				m.addProperty("img", b64);
				TeamClient.get().send(m);
			}
		} catch (Throwable t) {
			DeflinkClient.LOGGER.debug("Screen share frame failed", t);
		} finally {
			encoding = false;
		}
	}

	private static void decode(String b64) {
		try {
			byte[] data = Base64.getDecoder().decode(b64);
			if (data.length < 4 || data.length > 8_000_000) return;
			java.awt.image.BufferedImage bi = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(data));
			if (bi == null || bi.getWidth() > 4096 || bi.getHeight() > 2304) return;
			int w = bi.getWidth(), h = bi.getHeight();
			int[] px = bi.getRGB(0, 0, w, h, null, 0, w);
			NativeImage img = new NativeImage(w, h, false);
			for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setColorArgb(x, y, px[y * w + x] | 0xFF000000);
			NativeImage old = pending;
			pending = img;
			if (old != null) old.close(); // render thread didn't take the last one yet: drop it
			long now = System.currentTimeMillis();
			if (now - secondStart >= 1000) {
				fps = framesThisSecond;
				kbps = bytesThisSecond / 1024;
				framesThisSecond = 0;
				bytesThisSecond = 0;
				secondStart = now;
			}
			framesThisSecond++;
			bytesThisSecond += data.length;
			lastFrameAt = now;
			watchState = "";
		} catch (Throwable t) {
			DeflinkClient.LOGGER.debug("Bad screen share frame", t);
		}
	}

	private static void upload(NativeImage img) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (texture == null || texW != img.getWidth() || texH != img.getHeight()) {
			texW = img.getWidth();
			texH = img.getHeight();
			texture = new NativeImageBackedTexture(() -> "deflink screen share", img);
			mc.getTextureManager().registerTexture(FRAME_ID, texture);
		} else {
			NativeImage old = texture.getImage();
			texture.setImage(img);
			texture.upload();
			// free the previous frame (closing twice is harmless if the game already did)
			if (old != null && old != img) old.close();
		}
	}

	public static int frameW() { return texW; }
	public static int frameH() { return texH; }
	public static boolean hasFrame() { return texture != null && lastFrameAt > 0; }
}
