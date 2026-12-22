package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The places behind the menu: photographs of real Minecraft worlds, with Minecraft's own creatures moving through them.
 * The place itself never moves (that makes people dizzy); the creatures are slow.
 */
public final class Scene {
	private Scene() {}

	/** A creature's pictures: frames side by side, how big it is on screen (part of the height) and how long one move takes. */
	record Sprite(int frames, int fw, int fh, float loop) {}

	static final Map<String, Sprite> SPRITES = new HashMap<>();
	static {
		try (var in = Scene.class.getResourceAsStream("/assets/deflink/textures/scene/creatures.txt")) {
			if (in != null) for (String l : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
				String[] p = l.trim().split(" ");
				if (p.length == 5) SPRITES.put(p[0], new Sprite(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), Float.parseFloat(p[4])));
			}
		} catch (Exception e) { DeflinkClient.LOGGER.warn("Menu creatures missing", e); }
	}

	/**
	 * One creature. size = height as a part of the screen; y = where (0 top, 1 bottom); speed = screens per minute
	 * (negative swims left); wave = how far it bobs; start = where along the way it begins.
	 */
	public record Actor(String sprite, float size, float y, float speed, float wave, float start, char way) {}

	static Actor swim(String s, float size, float y, float speed, float start) { return new Actor(s, size, y, speed, 0.035f, start, 'x'); }
	static Actor fall(String s, float size, float x, float speed, float start) { return new Actor(s, size, x, speed, 0.02f, start, 'y'); }

	private static Identifier pic(String n) { return Identifier.of(DeflinkClient.MOD_ID, "textures/scene/" + n + ".png"); }

	/** The photograph over the whole area w x h (cut to fit), but only the part inside x0..x1, y0..y1. */
	static void photo(DrawContext ctx, String scene, boolean soft, int w, int h, int x0, int y0, int x1, int y1, int col) {
		// cover: 16:9 picture, fill the area, middle stays in the middle
		float pw = Math.max(w, h * 16f / 9), ph = pw * 9 / 16;
		float ox = (pw - w) / 2, oy = (ph - h) / 2;
		int tw = Math.round(pw), th = Math.round(ph);
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, pic(soft ? scene + "_soft" : scene), x0, y0, ox + x0, oy + y0, x1 - x0, y1 - y0, tw, th, col);
	}

	/** A strip of the photograph for a banner or a small preview: cut to the shape, not squashed. */
	static void banner(DrawContext ctx, String scene, int x, int y, int w, int h, float mid) {
		float pw = Math.max(w, h * 16f / 9), ph = pw * 9 / 16;
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, pic(scene), x, y, (pw - w) / 2, (ph - h) * mid, w, h, Math.round(pw), Math.round(ph), 0xFFFFFFFF);
	}

	static void actors(DrawContext ctx, List<Actor> list, int w, int h, int alpha) {
		if (Theme.lite()) return;
		double t = Theme.moves() ? System.currentTimeMillis() % 86_400_000L / 1000.0 : 9;
		int i = 0;
		for (Actor a : list) {
			i++;
			Sprite s = SPRITES.get(a.sprite);
			if (s == null) continue;
			float sh = Math.max(14, a.size * h), sw = sh * s.fw / s.fh;
			float x, y;
			if (a.way == 'x') {
				double way = (t * Math.abs(a.speed) / 60 + a.start) % 1;
				x = (float) (way * (w + sw * 2) - sw);
				if (a.speed < 0) x = w - x - sw;
				y = a.y * h + (float) Math.sin(t * 0.55 + i * 2.1) * a.wave * h - sh / 2;
			} else {
				double way = (t * Math.abs(a.speed) / 60 + a.start) % 1;
				y = (float) (way * (h + sh * 2) - sh);
				x = a.y * w + (float) Math.sin(t * 0.7 + i * 1.7) * a.wave * w - sw / 2;
			}
			int f = (int) (t * s.frames / s.loop) % s.frames;
			boolean left = a.speed < 0;
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(x, y);
			m.scale(sh / s.fh, sh / s.fh);
			// pictures look to the right; mirrored when it goes left
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, pic("c_" + a.sprite), 0, 0, left ? (f + 1) * s.fw : f * s.fw, 0, s.fw, s.fh, left ? -s.fw : s.fw, s.fh, s.frames * s.fw, s.fh, alpha << 24 | 0xFFFFFF);
			m.popMatrix();
		}
	}

	private static float rnd(int i, int k) { double v = Math.sin(i * 127.1 + k * 311.7) * 43758.5453; return (float) (v - Math.floor(v)); }

	/** Little things in the air: bubbles, petals, snow, embers, spores, stars. */
	static void air(DrawContext ctx, String kind, int w, int h) {
		if (kind.isEmpty() || !Theme.fancy()) return;
		double t = System.currentTimeMillis() % 86_400_000L / 1000.0;
		int n = kind.equals("snow") ? 46 : kind.equals("star") ? 40 : 26;
		for (int i = 0; i < n; i++) {
			float sp = 0.6f + rnd(i, 1) * 0.8f, bx = rnd(i, 2) * w, big = rnd(i, 3);
			float up = (float) ((t * sp / 26 + rnd(i, 4)) % 1);
			switch (kind) {
				case "bubble" -> {
					int x = Math.round(bx + (float) Math.sin(t * 0.8 + i) * 4), y = Math.round((1 - up) * (h + 10)), s = big > 0.7 ? 5 : 3, c = 0x70D8F4FF;
					ctx.fill(x + 1, y, x + s - 1, y + 1, c); ctx.fill(x + 1, y + s - 1, x + s - 1, y + s, c); ctx.fill(x, y + 1, x + 1, y + s - 1, c); ctx.fill(x + s - 1, y + 1, x + s, y + s - 1, c);
					if (s > 3) ctx.fill(x + 1, y + 1, x + 2, y + 2, 0xB0FFFFFF);
				}
				case "petal" -> { int x = Math.round(bx + up * 60 + (float) Math.sin(t + i) * 8), y = Math.round(up * (h + 8)) - 4; ctx.fill(x, y, x + 3, y + 2, 0xD0FFB7DC); ctx.fill(x + 1, y + 1, x + 4, y + 3, 0xC0FF9CCB); }
				case "leaf" -> { int x = Math.round(bx + up * 40 + (float) Math.sin(t * 0.8 + i) * 10), y = Math.round(up * (h + 8)) - 4; ctx.fill(x, y, x + 3, y + 1, 0xB09CD65A); ctx.fill(x + 1, y + 1, x + 3, y + 2, 0xB077B23C); }
				case "snow" -> { int x = Math.round(bx + (float) Math.sin(t * 0.6 + i) * 9), y = Math.round(up * (h + 6)) - 3, s = big > 0.75 ? 2 : 1; ctx.fill(x, y, x + s, y + s, 0xE0FFFFFF); }
				case "ember" -> { int x = Math.round(bx + (float) Math.sin(t * 0.9 + i) * 7), y = Math.round((1 - up) * (h + 6)), a = (int) (230 * (1 - up)); ctx.fill(x, y, x + (big > 0.6 ? 2 : 1), y + (big > 0.6 ? 2 : 1), a << 24 | (big > 0.4 ? 0xFFA33A : 0xFF5A20)); }
				case "spore", "soul", "end" -> { int x = Math.round(bx + (float) Math.sin(t * 0.5 + i) * 12), y = Math.round((1 - up) * (h + 6)), a = (int) (200 * Math.sin(up * Math.PI)); ctx.fill(x, y, x + 2, y + 2, a << 24 | (kind.equals("spore") ? 0x55E6C1 : kind.equals("soul") ? 0x4FE3E6 : 0xD48CFF)); }
				case "dust" -> { int x = Math.round((bx + (float) (t * 5 * sp)) % (w + 4)) - 2, y = Math.round(rnd(i, 5) * h + (float) Math.sin(t * 0.4 + i) * 6); ctx.fill(x, y, x + 1, y + 1, 0x90FFE2B0); }
				default -> {}
			}
		}
	}
}
