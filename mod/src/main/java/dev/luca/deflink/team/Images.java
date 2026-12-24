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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Screenshots shared to team chat. Saved in config/deflink/images. */
public final class Images {
	private Images() {}

	public record Loaded(Identifier id, int w, int h) {}

	private static final Map<String, Loaded> textures = new ConcurrentHashMap<>();

	static Path dir() { return Config.dataDir().resolve("images"); }

	private static String pendingChannel;
	private static int pendingDelay;

	/** Close menus first, then take the shot a couple of frames later. */
	public static void requestShot(String channel) {
		pendingChannel = channel;
		pendingDelay = 3;
	}

	public static void tick() {
		if (pendingChannel == null) return;
		if (MinecraftClient.getInstance().currentScreen != null) return;
		if (--pendingDelay > 0) return;
		String ch = pendingChannel;
		pendingChannel = null;
		sendScreenshot(ch);
	}

	/** Picture work happens here, never on the game thread (no stutter). */
	private static final java.util.concurrent.ExecutorService WORKER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Deflink pictures");
		t.setDaemon(true);
		return t;
	});

	private static final int MAX_W = 1280;
	private static final float QUALITY = 0.82f;

	/** Take a screenshot of the game (without the open menu) and share it. */
	public static void sendScreenshot(String channel) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!TeamClient.get().isOnline()) {
			TeamStore.get().notice("Not connected to your team");
			return;
		}
		ScreenshotRecorder.takeScreenshot(mc.getFramebuffer(), image -> {
			try (NativeImage img = image) {
				// copy the pixels quickly, then shrink + compress in the background
				int w = img.getWidth(), h = img.getHeight();
				int step = Math.max(1, (w + MAX_W - 1) / MAX_W);
				int ow = w / step, oh = h / step;
				int[] px = new int[ow * oh];
				for (int y = 0; y < oh; y++)
					for (int x = 0; x < ow; x++) px[y * ow + x] = img.getColorArgb(x * step, y * step);
				WORKER.execute(() -> encodeAndSend(channel, px, ow, oh, "sent a screenshot"));
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Screenshot failed", e);
			}
		});
	}

	/** A picture from my PC. */
	public static void sendFile(String channel, Path file) {
		TeamStore ts = TeamStore.get();
		if (!TeamClient.get().isOnline()) { ts.notice("Not connected to your team"); return; }
		read(file, bi -> {
			if (bi == null) { ts.notice("That's not a picture I can read (PNG, JPG or GIF)"); return; }
			WORKER.execute(() -> {
				double k = Math.min(1, Math.min(MAX_W / (double) bi.getWidth(), 1280.0 / bi.getHeight()));
				int w = Math.max(1, (int) Math.round(bi.getWidth() * k)), h = Math.max(1, (int) Math.round(bi.getHeight() * k));
				encodeAndSend(channel, shrink(bi, w, h, 0x1A1C22), w, h, "sent a picture");
			});
		});
	}

	/** Pixels of a picture I made here. */
	public static void sendPixels(String channel, int[] px, int w, int h, String text) { WORKER.execute(() -> encodeAndSend(channel, px, w, h, text)); }

	/** Reads a picture file away from the game thread; then() is called on it, with null if it can't be read. */
	public static void read(Path file, java.util.function.Consumer<java.awt.image.BufferedImage> then) {
		WORKER.execute(() -> {
			java.awt.image.BufferedImage r = null;
			try (var in = javax.imageio.ImageIO.createImageInputStream(file.toFile())) {
				var it = in == null ? null : javax.imageio.ImageIO.getImageReaders(in);
				if (it != null && it.hasNext()) {
					var rd = it.next();
					try {
						rd.setInput(in);
						if ((long) rd.getWidth(0) * rd.getHeight(0) <= 64_000_000L) {
							var p = rd.getDefaultReadParam();
							int s = Math.max(1, Math.max(rd.getWidth(0), rd.getHeight(0)) / 2600); // huge photos: read fewer pixels
							p.setSourceSubsampling(s, s, 0, 0);
							r = rd.read(0, p);
						}
					} finally { rd.dispose(); }
				}
			} catch (Throwable e) {
				DeflinkClient.LOGGER.debug("Can't read picture", e);
			}
			java.awt.image.BufferedImage f = r;
			MinecraftClient.getInstance().execute(() -> then.accept(f));
		});
	}

	/** Averaged down, see-through parts filled with a colour. */
	private static int[] shrink(java.awt.image.BufferedImage bi, int w, int h, int back) {
		int W = bi.getWidth(), H = bi.getHeight();
		int[] out = new int[w * h], src = bi.getRGB(0, 0, W, H, null, 0, W);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			int x0 = (int) ((long) x * W / w), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * W / w)), y0 = (int) ((long) y * H / h), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * H / h));
			long r = 0, g = 0, b = 0, n = 0;
			for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) {
				int c = src[j * W + i], a = c >>> 24, q = 255 - a;
				r += ((c >> 16 & 255) * a + (back >> 16 & 255) * q) / 255; g += ((c >> 8 & 255) * a + (back >> 8 & 255) * q) / 255; b += ((c & 255) * a + (back & 255) * q) / 255;
				n++;
			}
			out[y * w + x] = 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
		}
		return out;
	}

	/** Where a picture from the chat is on this PC, or null. */
	public static Path file(String id) {
		if (id == null || !id.matches("[0-9a-f-]{36}")) return null;
		Path f = dir().resolve(id + ".png");
		return Files.exists(f) ? f : null;
	}

	private static void encodeAndSend(String channel, int[] px, int w, int h, String text) {
		try {
			java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
			bi.setRGB(0, 0, w, h, px, 0, w);
			// JPEG is ~10x smaller than PNG for game pictures and looks the same
			java.io.ByteArrayOutputStream jpg = new java.io.ByteArrayOutputStream();
			javax.imageio.ImageWriter writer = javax.imageio.ImageIO.getImageWritersByFormatName("jpg").next();
			javax.imageio.ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(QUALITY);
			try (javax.imageio.stream.ImageOutputStream ios = javax.imageio.ImageIO.createImageOutputStream(jpg)) {
				writer.setOutput(ios);
				writer.write(null, new javax.imageio.IIOImage(bi, null, null), param);
			} finally {
				writer.dispose();
			}
			byte[] data = jpg.toByteArray();
			String id = UUID.randomUUID().toString();
			savePng(id, bi); // our own copy, in the format the game can show
			MinecraftClient.getInstance().execute(() -> {
				JsonObject img2 = Wire.msg("image");
				img2.addProperty("to", channel);
				img2.addProperty("id", id);
				img2.addProperty("png", Base64.getEncoder().encodeToString(data)); // (JPEG data; the name stayed)
				TeamClient.get().send(img2);
				JsonObject extra = new JsonObject();
				extra.addProperty("img", id);
				TeamStore.get().sendChat(channel, "image", text, extra);
			});
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Screenshot failed", e);
		}
	}

	private static void savePng(String id, java.awt.image.BufferedImage bi) throws Exception {
		java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
		javax.imageio.ImageIO.write(bi, "png", png);
		dev.luca.deflink.util.SafeFiles.write(dir().resolve(id + ".png"), png.toByteArray());
	}

	static void receive(JsonObject m) {
		String id = Wire.str(m, "id", "");
		if (!id.matches("[0-9a-f-]{36}")) return;
		String b64 = Wire.str(m, "png", "");
		WORKER.execute(() -> {
			try {
				byte[] data = Base64.getDecoder().decode(b64);
				if (data.length < 8 || data.length > 8 * 1024 * 1024) return;
				boolean png = (data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G';
				boolean jpg = (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF;
				if (png) {
					dev.luca.deflink.util.SafeFiles.write(dir().resolve(id + ".png"), data);
				} else if (jpg) {
					java.awt.image.BufferedImage bi = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(data));
					if (bi != null && bi.getWidth() <= 4096 && bi.getHeight() <= 4096) savePng(id, bi);
				}
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Could not save screenshot", e);
			}
		});
	}

	/** Texture for a shared screenshot, or null if we don't have it. */
	public static Loaded get(String id) {
		if (id == null || !id.matches("[0-9a-f-]{36}")) return null;
		Loaded l = textures.get(id);
		if (l != null) return l;
		if (broken.contains(id)) return null;
		Path f = dir().resolve(id + ".png");
		if (!Files.exists(f)) return null;
		try (var in = Files.newInputStream(f)) {
			NativeImage img = NativeImage.read(in);
			Identifier tid = Identifier.of(DeflinkClient.MOD_ID, "shot/" + id);
			MinecraftClient.getInstance().getTextureManager().registerTexture(tid, new NativeImageBackedTexture(() -> "deflink shot", img));
			l = new Loaded(tid, img.getWidth(), img.getHeight());
			textures.put(id, l);
			return l;
		} catch (Exception e) {
			broken.add(id); // don't retry a bad file every frame
			return null;
		}
	}

	private static final java.util.Set<String> broken = ConcurrentHashMap.newKeySet();
}
