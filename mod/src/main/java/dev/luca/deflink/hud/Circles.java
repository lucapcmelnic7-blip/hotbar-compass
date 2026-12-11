package dev.luca.deflink.hud;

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

/** Smooth white circles and rings (made once at the real pixel size), tinted when drawn. */
public final class Circles {
	private Circles() {}

	private static final Map<String, Identifier> CACHE = new HashMap<>();

	/** A filled disc of gui radius r. */
	public static void disc(DrawContext ctx, float cx, float cy, float r, int argb) {
		draw(ctx, cx, cy, r, argb, 0);
	}

	/** A ring of gui radius r, about thick gui pixels wide. */
	public static void ring(DrawContext ctx, float cx, float cy, float r, float thick, int argb) {
		draw(ctx, cx, cy, r, argb, thick);
	}

	private static void draw(DrawContext ctx, float cx, float cy, float r, int argb, float thick) {
		if (r <= 0.5f || (argb >>> 24) == 0) return;
		double gs = MinecraftClient.getInstance().getWindow().getScaleFactor();
		// textures come in a few sizes; the closest one is scaled a little
		int want = (int) Math.ceil(r * gs);
		int size = 8;
		while (size < want && size < 256) size *= 2;
		int thickPx = thick <= 0 ? 0 : Math.max(1, Math.round(thick * (float) gs * size / Math.max(1f, r * (float) gs)));
		Identifier id = texture(size, thickPx);
		int px = size * 2 + 2;
		Matrix3x2fStack m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(cx, cy);
		float sc = r / size;
		m.scale(sc, sc);
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, -px / 2, -px / 2, 0f, 0f, px, px, px, px, argb);
		m.popMatrix();
	}

	private static Identifier texture(int radius, int thick) {
		String key = radius + "_" + thick;
		Identifier id = CACHE.get(key);
		if (id != null) return id;
		int px = radius * 2 + 2;
		NativeImage img = new NativeImage(px, px, true);
		double c = px / 2.0;
		for (int y = 0; y < px; y++) {
			for (int x = 0; x < px; x++) {
				double d = Math.hypot(x + 0.5 - c, y + 0.5 - c);
				double a = clamp(radius - d + 0.5);
				if (thick > 0) a *= clamp(d - (radius - thick) + 0.5);
				img.setColorArgb(x, y, ((int) Math.round(a * 255) << 24) | 0xFFFFFF);
			}
		}
		id = Identifier.of(DeflinkClient.MOD_ID, "circle/" + key);
		MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "deflink circle", img));
		CACHE.put(key, id);
		return id;
	}

	private static double clamp(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
}
