package dev.luca.deflink.cosmetics;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.CosmeticNet;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Cape pictures. What travels between players is only the cape's front picture (10:16, several frames
 * stacked for animated ones); here it's turned into a real cape texture (the same layout as Minecraft
 * capes, but sharper) so the game draws it with its usual cape movement.
 */
public final class CapeTextures {
	private CapeTextures() {}

	private record Cape(AssetInfo.TextureAsset[] frames, int ms) {}

	private static final Map<String, Cape> capes = new HashMap<>();
	private static final Map<String, Long> asked = new HashMap<>();
	private static final String[] BUILT_IN = {"copper", "night", "ember", "aurora", "sakura", "ocean", "galaxy", "lava", "storm", "royal", "frost", "digital"};
	private static final int[] BUILT_IN_MS = {110, 150, 90, 120, 130, 120, 140, 110, 120, 130, 140, 70};

	static Path dir() { return Config.dataDir().resolve("capes"); }

	public static AssetInfo.TextureAsset frame(String key, int ms) {
		Cape c = capes.get(key);
		if (c == null) return null;
		if (c.frames.length == 0) return null;
		int i = (int) ((System.currentTimeMillis() / Math.max(30, ms)) % c.frames.length);
		return c.frames[i];
	}

	public static AssetInfo.TextureAsset builtIn(String id) {
		Cape c = capes.get("b_" + id);
		if (c == null) {
			for (int i = 0; i < BUILT_IN.length; i++) {
				if (!BUILT_IN[i].equals(id)) continue;
				try (InputStream in = CapeTextures.class.getResourceAsStream("/assets/deflink/textures/cosmetics/cape_" + id + ".png")) {
					if (in == null) return null;
					byte[] data = in.readAllBytes();
					BufferedImage img = javax.imageio.ImageIO.read(new ByteArrayInputStream(data));
					build("b_" + id, img, img.getHeight() / (img.getWidth() * 16 / 10), BUILT_IN_MS[i]);
				} catch (Exception e) {
					DeflinkClient.LOGGER.warn("Cape " + id + " failed", e);
					capes.put("b_" + id, new Cape(new AssetInfo.TextureAsset[0], 100));
				}
			}
			c = capes.get("b_" + id);
		}
		if (c == null || c.frames.length == 0) return null;
		return c.frames[(int) ((System.currentTimeMillis() / c.ms) % c.frames.length)];
	}

	/** Someone's cape picture we don't have: look on disk, else ask the brokers. */
	static void need(String hash, int frames) {
		if (capes.containsKey(hash)) return;
		Long t = asked.get(hash);
		if (t != null && System.currentTimeMillis() - t < 60_000) return;
		Path f = dir().resolve(hash + ".png");
		if (Files.exists(f)) {
			try {
				received(hash, Files.readAllBytes(f));
				if (capes.containsKey(hash)) return;
				Files.delete(f); // damaged: get it again
			} catch (Exception ignored) {}
		}
		asked.put(hash, System.currentTimeMillis());
		CosmeticNet.wantImage(hash);
	}

	static void received(String hash, byte[] png) {
		if (capes.containsKey(hash)) return;
		try {
			// must really be the picture with this hash
			if (!hash(png).equals(hash)) return;
			if (tooBig(png)) return;
			BufferedImage img = javax.imageio.ImageIO.read(new ByteArrayInputStream(png));
			if (img == null || img.getWidth() < 10 || img.getWidth() > 160) return;
			int fh = img.getWidth() * 16 / 10;
			int frames = Math.max(1, Math.min(32, img.getHeight() / fh));
			Files.createDirectories(dir());
			Path f = dir().resolve(hash + ".png");
			if (!Files.exists(f)) dev.luca.deflink.util.SafeFiles.write(f, png);
			build(hash, img, frames, 100); // speed comes from the owner's profile when drawn
			CosmeticNet.gotImage(hash);
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Bad cape picture", e);
		}
	}

	/** A tiny file can unpack into a gigantic picture: look at the size in the PNG header first. */
	private static boolean tooBig(byte[] png) {
		if (png.length < 24 || (png[0] & 0xFF) != 0x89 || png[1] != 'P') return true;
		var b = java.nio.ByteBuffer.wrap(png);
		int w = b.getInt(16), h = b.getInt(20);
		return w < 10 || w > 160 || h < 16 || h > 160 * 2 * 40;
	}

	static String hash(byte[] data) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data), 0, 12);
	}

	/** Builds full cape textures (one per frame) from the front picture(s). */
	private static void build(String key, BufferedImage strip, int frames, int ms) {
		MinecraftClient mc = MinecraftClient.getInstance();
		int w = strip.getWidth(), fh = w * 16 / 10;
		int s = Math.max(1, Math.min(4, w / 10)); // at most 256x128 per frame: big GIF capes from others must not eat memory
		List<AssetInfo.TextureAsset> out = new ArrayList<>();
		for (int f = 0; f < frames; f++) {
			NativeImage img = new NativeImage(64 * s, 32 * s, true);
			for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) img.setColorArgb(x, y, 0);
			// edge colour: the picture's average, a bit darker
			long r = 0, g = 0, b = 0;
			int n = 0;
			int[] px = new int[10 * s * 16 * s];
			for (int y = 0; y < 16 * s; y++) {
				for (int x = 0; x < 10 * s; x++) {
					int sx = x * w / (10 * s), sy = f * fh + y * fh / (16 * s);
					int c = strip.getRGB(Math.min(w - 1, sx), Math.min(strip.getHeight() - 1, sy)) | 0xFF000000;
					px[y * 10 * s + x] = c;
					r += (c >> 16) & 0xFF; g += (c >> 8) & 0xFF; b += c & 0xFF; n++;
				}
			}
			int edge = 0xFF000000 | (int) (r / n * 0.6) << 16 | (int) (g / n * 0.6) << 8 | (int) (b / n * 0.6);
			fill(img, 0, s, s, 16 * s, edge);             // side
			fill(img, 11 * s, s, s, 16 * s, edge);        // side
			fill(img, s, 0, 10 * s, s, edge);             // top
			fill(img, 11 * s, 0, 10 * s, s, edge);        // bottom
			for (int y = 0; y < 16 * s; y++) {
				for (int x = 0; x < 10 * s; x++) {
					int c = px[y * 10 * s + x];
					img.setColorArgb(s + x, s + y, c);                                 // outside (seen from behind)
					img.setColorArgb(12 * s + (10 * s - 1 - x), s + y, darker(c));    // inside
				}
			}
			// elytra (uses the cape texture too): stretch the picture over its area
			for (int y = 0; y < 22 * s; y++) {
				for (int x = 0; x < 24 * s; x++) {
					int c = px[Math.min(16 * s - 1, y * 16 / 22) * 10 * s + Math.min(10 * s - 1, x * 10 / 24)];
					img.setColorArgb(22 * s + x, y, c);
				}
			}
			String path = "capes/" + key + "_" + f;
			Identifier tex = Identifier.of(DeflinkClient.MOD_ID, "textures/" + path + ".png");
			mc.getTextureManager().registerTexture(tex, new NativeImageBackedTexture(() -> "deflink cape", img));
			out.add(new AssetInfo.TextureAssetInfo(Identifier.of(DeflinkClient.MOD_ID, path)));
		}
		capes.put(key, new Cape(out.toArray(new AssetInfo.TextureAsset[0]), ms));
	}

	private static void fill(NativeImage img, int x0, int y0, int w, int h, int c) {
		for (int y = y0; y < y0 + h; y++) for (int x = x0; x < x0 + w; x++) img.setColorArgb(x, y, c);
	}

	private static int darker(int c) {
		int r = (int) (((c >> 16) & 0xFF) * 0.8), g = (int) (((c >> 8) & 0xFF) * 0.8), b = (int) ((c & 0xFF) * 0.8);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	// ------------------------------------------------------------------ my own picture

	/**
	 * Turn a PNG or GIF into my cape: cropped to the cape's shape, made small enough to share,
	 * published, and worn. Returns null if fine, or what went wrong.
	 */
	public static String useFile(Path file) {
		try {
			String name = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
			List<BufferedImage> frames = new ArrayList<>();
			int ms = 100;
			if (name.endsWith(".gif")) {
				Object[] g = Gif.read(file, 24);
				@SuppressWarnings("unchecked") List<BufferedImage> fr = (List<BufferedImage>) g[0];
				frames.addAll(fr);
				ms = (Integer) g[1];
			} else {
				BufferedImage img = javax.imageio.ImageIO.read(file.toFile());
				if (img == null) return "That isn't a picture (use PNG, JPG or GIF)";
				frames.add(img);
			}
			if (frames.isEmpty()) return "Couldn't read that picture";
			// pick the size so the shared picture stays small: sharp for still capes, smaller for animated ones
			int w = frames.size() == 1 ? 80 : frames.size() <= 8 ? 40 : 30;
			byte[] png = strip(frames, w);
			while (png.length > CosmeticNet.MAX_IMAGE - 1000 && w > 20) { w -= 10; png = strip(frames, w); }
			if (png.length > CosmeticNet.MAX_IMAGE - 1000) return "That GIF is too big (try fewer frames)";
			String hash = hash(png);
			Files.createDirectories(dir());
			dev.luca.deflink.util.SafeFiles.write(dir().resolve(hash + ".png"), png);
			capes.remove(hash);
			BufferedImage s = javax.imageio.ImageIO.read(new ByteArrayInputStream(png));
			build(hash, s, frames.size(), ms);
			Config c = Config.get();
			c.capeHash = hash;
			c.capeFrames = frames.size();
			c.capeMs = Math.max(30, Math.min(1000, ms));
			c.cosmetics.put(Catalog.Slot.CAPE.name(), "custom");
			Cosmetics.changed();
			CosmeticNet.putImage(hash, png);
			return null;
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Cape picture failed", e);
			return "Couldn't use that picture: " + e.getClass().getSimpleName();
		}
	}

	/** Crops each frame to 10:16 (keeping the middle) and stacks them in one PNG. */
	private static byte[] strip(List<BufferedImage> frames, int w) throws Exception {
		int h = w * 16 / 10;
		BufferedImage out = new BufferedImage(w, h * frames.size(), BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g = out.createGraphics();
		g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
		for (int i = 0; i < frames.size(); i++) {
			BufferedImage f = frames.get(i);
			double want = 10 / 16.0, have = f.getWidth() / (double) f.getHeight();
			int cw = f.getWidth(), ch = f.getHeight(), cx = 0, cy = 0;
			if (have > want) { cw = (int) (ch * want); cx = (f.getWidth() - cw) / 2; }
			else { ch = (int) (cw / want); cy = (f.getHeight() - ch) / 2; }
			g.drawImage(f, 0, i * h, w, i * h + h, cx, cy, cx + cw, cy + ch, null);
		}
		g.dispose();
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		javax.imageio.ImageIO.write(out, "png", bo);
		return bo.toByteArray();
	}

	/** On start: build my own cape and share it again (brokers may have forgotten it). */
	static void loadMine() {
		Config c = Config.get();
		if (c.capeHash.isEmpty()) return;
		Path f = dir().resolve(c.capeHash + ".png");
		if (!Files.exists(f)) return;
		try {
			byte[] png = Files.readAllBytes(f);
			BufferedImage img = javax.imageio.ImageIO.read(new ByteArrayInputStream(png));
			build(c.capeHash, img, c.capeFrames, c.capeMs);
			CosmeticNet.putImage(c.capeHash, png);
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("My cape failed to load", e);
		}
	}

	/** Uses the frame delay from a profile once we know it (pictures arrive before or after profiles). */
	static void setSpeed(String hash, int ms) {
		Cape c = capes.get(hash);
		if (c != null && c.ms != ms) capes.put(hash, new Cape(c.frames, ms));
	}
}
