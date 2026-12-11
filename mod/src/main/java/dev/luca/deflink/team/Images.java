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
				WORKER.execute(() -> encodeAndSend(channel, px, ow, oh));
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Screenshot failed", e);
			}
		});
	}

	private static void encodeAndSend(String channel, int[] px, int w, int h) {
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
				TeamStore.get().sendChat(channel, "image", "sent a screenshot", extra);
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
