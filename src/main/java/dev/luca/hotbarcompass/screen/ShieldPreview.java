package dev.luca.hotbarcompass.screen;

import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/** Draws the real vanilla shield front (wood + iron rim), tinted like it will look in your hand. */
final class ShieldPreview {
	private ShieldPreview() {}

	private static final Identifier TEXTURE = Identifier.of("minecraft", "textures/entity/shield_base_nopattern.png");
	private static final int SCALE = 4;
	static final int WIDTH = 12 * SCALE;
	static final int HEIGHT = 22 * SCALE;

	/** (cx, cy) = centre of the shield. */
	static void draw(DrawContext ctx, int cx, int cy, int tintRgb, float alpha) {
		int color = ((int) (Math.max(0f, Math.min(1f, alpha)) * 255) << 24) | (tintRgb & 0xFFFFFF);
		// front face of the shield plate lives at (1,1), 12x22, in the 64x64 texture
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEXTURE,
				cx - WIDTH / 2, cy - HEIGHT / 2, 1f, 1f, WIDTH, HEIGHT, 12, 22, 64, 64, color);
	}
}
