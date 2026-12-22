package dev.luca.deflink.hud;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.ui.SkinHeads;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Map;

/** Skin faces as little textures: one draw per head instead of 64. */
public final class Heads {
	private Heads() {}

	private record Tex(int[] of, Identifier id) {}
	private static final Map<String, Tex> CACHE = new HashMap<>();
	private static int no;

	public static void draw(DrawContext ctx, String uuid, float x, float y, float size, int color) {
		int[] f = SkinHeads.face(uuid);
		String key = uuid == null ? "" : uuid;
		Tex t = CACHE.get(key);
		if (t == null || t.of != f) {
			var tm = MinecraftClient.getInstance().getTextureManager();
			if (t != null) tm.destroyTexture(t.id);
			NativeImage img = new NativeImage(8, 8, false);
			for (int i = 0; i < 64; i++) img.setColorArgb(i % 8, i / 8, f[i] | 0xFF000000);
			Identifier id = Identifier.of(DeflinkClient.MOD_ID, "head/" + no++);
			tm.registerTexture(id, new NativeImageBackedTexture(() -> "deflink head", img));
			CACHE.put(key, t = new Tex(f, id));
		}
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x, y);
		m.scale(size / 8f, size / 8f);
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, t.id, 0, 0, 0f, 0f, 8, 8, 8, 8, color);
		m.popMatrix();
	}
}
