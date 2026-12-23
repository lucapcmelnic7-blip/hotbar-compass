package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryUtil;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The team's photo album: pictures of the game with the place, the date and who was there. */
public final class Photos {
	private Photos() {}

	private static boolean armed, group, hudWas;
	private static int wait;
	private static Runnable after;
	private static String title = "";

	/** Take a picture for the album (menus close first). */
	public static void take(String name) {
		if (!TeamClient.get().isOnline()) { TeamStore.get().notice("Not connected to your team"); return; }
		arm(name == null ? "" : name, false, null);
	}

	/** The picture at the end of a group photo countdown; then runs once it is taken (or couldn't be). */
	static void group(Runnable then) { arm("", true, then); }

	private static void arm(String name, boolean all, Runnable then) {
		if (armed) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		title = name;
		group = all;
		after = then;
		armed = true;
		wait = 2; // the next whole frame is drawn without the HUD, your hand and the names
		hudWas = mc.options.hudHidden;
		mc.options.hudHidden = true;
		mc.setScreen(null);
	}

	private static void disarm() {
		armed = false;
		MinecraftClient.getInstance().options.hudHidden = hudWas;
		Runnable a = after;
		after = null;
		if (a != null) a.run();
	}

	/** End of a frame: the finished picture is there. */
	public static void frameEnd() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!armed) return;
		if (mc.currentScreen != null || mc.player == null || mc.world == null) { disarm(); return; }
		if (--wait > 0) return;
		boolean all = group;
		JsonObject d = new JsonObject();
		if (!title.isBlank()) d.addProperty("title", title.trim());
		d.addProperty("x", (int) Math.floor(mc.player.getX()));
		d.addProperty("y", (int) Math.floor(mc.player.getY()));
		d.addProperty("z", (int) Math.floor(mc.player.getZ()));
		d.addProperty("dim", mc.world.getRegistryKey().getValue().toString());
		d.addProperty("srv", StateSender.currentServer(mc));
		mc.world.getBiome(mc.player.getBlockPos()).getKey().ifPresent(k -> d.addProperty("biome", k.getValue().toString()));
		JsonArray with = new JsonArray();
		TeamStore ts = TeamStore.get();
		for (AbstractClientPlayerEntity p : mc.world.getPlayers())
			if (p != mc.player && ts.isMateName(p.getName().getString()) && p.squaredDistanceTo(mc.player) < (all ? 24 * 24 : 64 * 64)) with.add(p.getName().getString());
		d.add("with", with);
		if (all) d.addProperty("group", true);
		List<String> names = new ArrayList<>();
		names.add(ts.myName());
		for (var n : with) names.add(n.getAsString());
		String caption = all ? String.join(", ", names) : "", team = ts.teamName;
		try { ScreenshotRecorder.takeScreenshot(mc.getFramebuffer(), img -> {
			int w, h;
			int[] px;
			try (NativeImage i = img) { w = i.getWidth(); h = i.getHeight(); px = i.copyPixelsArgb(); }
			StandIn.background(() -> {
				try {
					int oh = Math.min(h, 900), ow = w * oh / h;
					BufferedImage full = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), out = new BufferedImage(ow, oh, BufferedImage.TYPE_INT_RGB);
					full.setRGB(0, 0, w, h, px, 0, w);
					var g = out.createGraphics();
					g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
					g.drawImage(full, 0, 0, ow, oh, null);
					g.dispose();
					if (all) caption(out, team, caption);
					byte[] jpg = jpeg(out, 0.9f);
					if (jpg.length > 1_700_000) jpg = jpeg(out, 0.75f);
					String id = Docs.newId();
					byte[] data = jpg;
					MinecraftClient.getInstance().execute(() -> {
						d.addProperty("w", ow);
						d.addProperty("h", oh);
						Docs.putFile(id, data);
						Docs.put("photo", id, d);
						TeamStore.get().toast("Photo saved to the album", "Deflink > Album", "minecraft:painting", 0xFFFFD37F, null);
						Warnings.playId("minecraft:ui.button.click");
					});
				} catch (Exception e) {
					DeflinkClient.LOGGER.warn("Photo failed", e);
				}
			});
		}); } finally { disarm(); }
	}

	/** Who is on it and when, written along the bottom of a group photo. */
	private static void caption(BufferedImage im, String team, String names) {
		try {
			int w = im.getWidth(), h = im.getHeight(), bar = h / 9;
			var g = im.createGraphics();
			g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setPaint(new java.awt.GradientPaint(0, h - bar * 1.6f, new java.awt.Color(0, 0, 0, 0), 0, h, new java.awt.Color(0, 0, 0, 200)));
			g.fillRect(0, h - bar * 2, w, bar * 2);
			g.setColor(java.awt.Color.WHITE);
			int size = bar * 2 / 5;
			java.awt.Font f;
			do f = new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, size); while (g.getFontMetrics(f).stringWidth(names) > w - bar && --size > 9);
			g.setFont(f);
			g.drawString(names, bar / 2, h - bar * 2 / 5);
			g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, bar / 4));
			g.setColor(new java.awt.Color(255, 255, 255, 190));
			String day = new java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH).format(new java.util.Date());
			g.drawString((team.isEmpty() ? "" : team + "  ·  ") + day, bar / 2, h - bar * 2 / 5 - size - bar / 10);
			g.dispose();
		} catch (Throwable e) { // a PC without fonts: the names are in the album anyway
			DeflinkClient.LOGGER.debug("No caption", e);
		}
	}

	static byte[] jpeg(BufferedImage bi, float q) throws Exception {
		java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
		javax.imageio.ImageWriter w = javax.imageio.ImageIO.getImageWritersByFormatName("jpg").next();
		javax.imageio.ImageWriteParam p = w.getDefaultWriteParam();
		p.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
		p.setCompressionQuality(q);
		try (var ios = javax.imageio.ImageIO.createImageOutputStream(o)) {
			w.setOutput(ios);
			w.write(null, new javax.imageio.IIOImage(bi, null, null), p);
		} finally { w.dispose(); }
		return o.toByteArray();
	}

	// ------------------------------------------------------------------ showing them

	public record Pic(Identifier id, int w, int h) {}
	private static final Pic NONE = new Pic(null, 0, 0);

	/** Pictures on the graphics card, small and big; the ones not looked at longest are dropped. */
	private static final LinkedHashMap<String, Pic> LOADED = new LinkedHashMap<>(32, 0.75f, true);

	/** The picture, or null while it's still on its way (id null = nobody has it any more). small: for the overview. */
	public static Pic get(String id, boolean small) {
		String key = (small ? "s" : "b") + id;
		Pic p = LOADED.get(key);
		if (p != null) return p == LOADING ? null : p;
		LOADED.put(key, LOADING);
		Docs.file(id, data -> {
			if (data == null) { LOADED.put(key, NONE); return; }
			StandIn.background(() -> {
				NativeImage img = null;
				try {
					BufferedImage bi = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(data));
					if (bi != null && bi.getWidth() <= 4096 && bi.getHeight() <= 4096) {
						int w = bi.getWidth(), h = bi.getHeight();
						if (small && w > 480) { h = h * 480 / w; w = 480; }
						BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
						var g = o.createGraphics();
						g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
						g.drawImage(bi, 0, 0, w, h, null);
						g.dispose();
						int[] px = o.getRGB(0, 0, w, h, null, 0, w);
						for (int i = 0; i < px.length; i++) { int c = px[i]; px[i] = 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255; }
						img = new NativeImage(w, h, false);
						MemoryUtil.memIntBuffer(img.imageId(), w * h).put(px);
					}
				} catch (Exception e) { DeflinkClient.LOGGER.debug("Bad photo", e); }
				NativeImage done = img;
				MinecraftClient.getInstance().execute(() -> {
					if (done == null) { LOADED.put(key, NONE); return; }
					Identifier tid = Identifier.of(DeflinkClient.MOD_ID, "photo/" + key);
					MinecraftClient.getInstance().getTextureManager().registerTexture(tid, new NativeImageBackedTexture(() -> "deflink photo", done));
					LOADED.put(key, new Pic(tid, done.getWidth(), done.getHeight()));
					trim();
				});
			});
		});
		return null;
	}

	private static final Pic LOADING = new Pic(null, -1, -1);

	private static void trim() {
		var it = LOADED.entrySet().iterator();
		int over = LOADED.size() - 60;
		while (over > 0 && it.hasNext()) {
			Map.Entry<String, Pic> e = it.next();
			if (e.getValue() == LOADING) continue;
			if (e.getValue().id != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(e.getValue().id);
			it.remove();
			over--;
		}
	}

	public static String place(Docs.Doc d) {
		String b = Wire.str(d.d(), "biome", ""), dim = Wire.str(d.d(), "dim", "");
		String s = b.isEmpty() ? dim : b;
		s = s.substring(s.indexOf(':') + 1).replace('_', ' ');
		return s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}
}
