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

	/** Take a screenshot of the game (without the open menu) and share it. */
	public static void sendScreenshot(String channel) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!TeamClient.get().isOnline()) {
			TeamStore.get().notice("Not connected to your team");
			return;
		}
		ScreenshotRecorder.takeScreenshot(mc.getFramebuffer(), image -> {
			try (NativeImage img = image) {
				int maxW = 640;
				NativeImage small = img;
				if (img.getWidth() > maxW) {
					int h = img.getHeight() * maxW / img.getWidth();
					small = new NativeImage(maxW, h, false);
					img.resizeSubRectTo(0, 0, img.getWidth(), img.getHeight(), small);
				}
				String id = UUID.randomUUID().toString();
				Path file = dir().resolve(id + ".png");
				Files.createDirectories(dir());
				small.writeTo(file);
				if (small != img) small.close();
				byte[] png = Files.readAllBytes(file);
				mc.execute(() -> {
					JsonObject img2 = Wire.msg("image");
					img2.addProperty("to", channel);
					img2.addProperty("id", id);
					img2.addProperty("png", Base64.getEncoder().encodeToString(png));
					TeamClient.get().send(img2);
					JsonObject extra = new JsonObject();
					extra.addProperty("img", id);
					TeamStore.get().sendChat(channel, "image", "sent a screenshot", extra);
				});
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Screenshot failed", e);
			}
		});
	}

	static void receive(JsonObject m) {
		String id = Wire.str(m, "id", "");
		if (!id.matches("[0-9a-f-]{36}")) return;
		try {
			byte[] png = Base64.getDecoder().decode(Wire.str(m, "png", ""));
			// only real PNG pictures, and not huge ones
			if (png.length < 8 || png.length > 8 * 1024 * 1024 || (png[0] & 0xFF) != 0x89 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') return;
			dev.luca.deflink.util.SafeFiles.write(dir().resolve(id + ".png"), png);
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not save screenshot", e);
		}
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
