package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2fStack;

import java.util.HashMap;
import java.util.Map;

/**
 * Smooth, round radial-wheel pieces (like the CS2 wheel), drawn once into textures at the screen's real
 * pixel size, with soft anti-aliased edges and gaps between slices.
 */
final class Ring {
	private Ring() {}

	private static final Map<String, Identifier> CACHE = new HashMap<>();

	/**
	 * Draws a donut of n slices centered on (cx, cy) with gui radii r1..r2.
	 * hover = highlighted slice (or -1); colors = accent color per slice.
	 */
	static void draw(DrawContext ctx, int cx, int cy, int r1, int r2, int n, int hover, int[] colors, float pointerDeg) {
		double gs = MinecraftClient.getInstance().getWindow().getScaleFactor();
		int px = (int) Math.ceil(r2 * 2 * gs) + 4;
		Identifier base = texture("base", n, px, r1 / (double) r2, -1, 0);
		blit(ctx, base, cx, cy, r2, px);
		if (hover >= 0) {
			// one slice, turned to where the mouse is and coloured while drawing (nothing new to paint per slice)
			float turn = (float) Math.toRadians(hover * 360.0 / n);
			blit(ctx, texture("hl", n, px, r1 / (double) r2, 0, 0), cx, cy, r2, px, turn, 0xFFFFFFFF);
			blit(ctx, texture("edge", n, px, r1 / (double) r2, 0, 0), cx, cy, r2, px, turn, colors[hover] | 0xFF000000);
		}
		if (!Float.isNaN(pointerDeg)) {
			// a small marker on the inner edge that follows the mouse
			double a = Math.toRadians(pointerDeg);
			int ix = (int) Math.round(cx + Math.sin(a) * (r1 - 5)), iy = (int) Math.round(cy - Math.cos(a) * (r1 - 5));
			ctx.fill(ix - 2, iy - 2, ix + 2, iy + 2, 0xFFFFFFFF);
			ctx.fill(ix - 1, iy - 3, ix + 1, iy + 3, 0xFFFFFFFF);
			ctx.fill(ix - 3, iy - 1, ix + 3, iy + 1, 0xFFFFFFFF);
		}
	}

	private static void blit(DrawContext ctx, Identifier id, int cx, int cy, int r2, int px) { blit(ctx, id, cx, cy, r2, px, 0, 0xFFFFFFFF); }

	private static void blit(DrawContext ctx, Identifier id, int cx, int cy, int r2, int px, float turn, int color) {
		double gs = MinecraftClient.getInstance().getWindow().getScaleFactor();
		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(cx, cy);
		if (turn != 0) m.rotate(turn);
		m.scale((float) (1 / gs), (float) (1 / gs));
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, -px / 2, -px / 2, 0f, 0f, px, px, px, px, color);
		m.popMatrix();
	}

	private static Identifier texture(String kind, int n, int px, double inner, int seg, int color) {
		String key = kind + n + "_" + px + "_" + seg + "_" + Integer.toHexString(color) + "_" + Math.round(inner * 100);
		Identifier id = CACHE.get(key);
		if (id != null) return id;
		NativeImage img = new NativeImage(px, px, true);
		double c = px / 2.0, R = px / 2.0 - 2, r = R * inner;
		double gapPx = Math.max(1.5, px / 160.0); // gap between slices, in pixels
		double sliceDeg = 360.0 / n;
		for (int y = 0; y < px; y++) {
			for (int x = 0; x < px; x++) {
				double dx = x + 0.5 - c, dy = y + 0.5 - c;
				double d = Math.sqrt(dx * dx + dy * dy);
				// soft edges: 1 px fade in and out
				double cover = clamp(d - r + 0.5) * clamp(R - d + 0.5);
				if (cover <= 0) { img.setColorArgb(x, y, 0); continue; }
				double deg = (Math.toDegrees(Math.atan2(dx, -dy)) + 360 + sliceDeg / 2) % 360;
				int s = (int) (deg / sliceDeg);
				double within = deg - s * sliceDeg;
				double edgeDist = Math.min(within, sliceDeg - within) * Math.PI / 180 * d; // distance to the divider in px
				cover *= clamp(edgeDist - gapPx / 2 + 0.5);
				if (cover <= 0) { img.setColorArgb(x, y, 0); continue; }
				double t = (d - r) / (R - r); // 0 inner .. 1 outer
				int a, rr, gg, bb;
				if (kind.equals("base")) {
					// dark glassy slice, a touch lighter toward the outside, with a faint outer rim
					int v = (int) (14 + 16 * t);
					rr = v; gg = v; bb = v + 3;
					a = (int) (0xC8 * cover);
					if (R - d < 2.2) { rr += 40; gg += 40; bb += 42; }
				} else {
					if (s != seg) { img.setColorArgb(x, y, 0); continue; }
					// highlighted: light glass with the slice's color on the outer edge
					double edge = R - d;
					if (edge < Math.max(3, px / 60.0)) { rr = gg = bb = 255; a = kind.equals("edge") ? (int) (255 * cover) : 0; }
					else if (kind.equals("edge")) { img.setColorArgb(x, y, 0); continue; }
					else { rr = 230; gg = 232; bb = 238; a = (int) ((0x34 + 0x30 * t) * cover); }
				}
				img.setColorArgb(x, y, (Math.min(255, a) << 24) | (Math.min(255, rr) << 16) | (Math.min(255, gg) << 8) | Math.min(255, bb));
			}
		}
		id = Identifier.of(DeflinkClient.MOD_ID, "ring/" + key.toLowerCase(java.util.Locale.ROOT));
		MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "deflink ring", img));
		CACHE.put(key, id);
		if (CACHE.size() > 64) { // window resized many times: start over
			for (Identifier old : CACHE.values()) if (!old.equals(id)) MinecraftClient.getInstance().getTextureManager().destroyTexture(old);
			CACHE.clear();
			CACHE.put(key, id);
		}
		return id;
	}

	private static double clamp(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
}
