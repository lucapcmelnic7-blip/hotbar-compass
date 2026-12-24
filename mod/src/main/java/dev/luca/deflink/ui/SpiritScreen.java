package dev.luca.deflink.ui;

import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.team.Voice;
import dev.luca.deflink.worlds.Spirit;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/** A friend's world, seen from their shoulder. */
public class SpiritScreen extends Screen {
	private final Screen parent;
	private final long since = System.currentTimeMillis();

	public SpiritScreen(Screen parent) { super(Text.literal("Spirit")); this.parent = parent; }

	@Override public boolean shouldPause() { return false; }

	@Override
	protected void init() {
		addDrawableChild(DButton.make(Text.literal("Float home"), b -> close()).dimensions(width - 88, 6, 82, 18).build());
	}

	@Override public void close() { client.setScreen(parent); }
	@Override public void removed() { Spirit.leave(); }

	@Override
	public void tick() { if (Spirit.on() == null) close(); }

	@Override
	public boolean mouseDragged(Click c, double dx, double dy) {
		if (super.mouseDragged(c, dx, dy)) return true;
		Spirit.yaw -= (float) (dx * 0.35);
		Spirit.pitch = Math.max(-88, Math.min(88, Spirit.pitch - (float) (dy * 0.35)));
		moved += Math.abs(dx) + Math.abs(dy);
		return true;
	}
	private double moved;

	@Override
	public boolean mouseClicked(Click c, boolean twice) {
		moved = 0;
		return super.mouseClicked(c, twice);
	}

	@Override
	public boolean mouseReleased(Click c) {
		if (c.button() == 1 && moved < 4) Spirit.point();
		return super.mouseReleased(c);
	}

	@Override
	public boolean keyPressed(KeyInput k) {
		if (k.key() == GLFW.GLFW_KEY_SPACE) { Spirit.boo(); return true; }
		if (k.key() == GLFW.GLFW_KEY_E) { Spirit.point(); return true; }
		return super.keyPressed(k);
	}

	@Override
	public void renderBackground(DrawContext ctx, int mx, int my, float d) { ctx.fill(0, 0, width, height, 0xFF0C0E14); }

	@Override
	public void render(DrawContext ctx, int mx, int my, float d) {
		int fw = client.getWindow().getFramebufferWidth(), fh = client.getWindow().getFramebufferHeight();
		float q = Math.min(1, 1080f / Math.max(1, fh));
		Identifier p = Spirit.picture(Math.round(fw * q), Math.round(fh * q), client.getRenderTickCounter().getTickProgress(false));
		String who = Spirit.on() == null ? "" : TeamStore.get().nameOf(Spirit.on());
		if (p != null) {
			// (pictures from the graphics card stand on their head)
			ctx.drawTexturedQuad(p, 0, 0, width, height, 0, 1, 1, 0);
			// a soft edge, as if seen through something not quite there
			for (int i = 0; i < 14; i++) { int a = (14 - i) * 7 << 24 | 0x9FD8FF; ctx.fill(i, i, width - i, i + 1, a); ctx.fill(i, height - i - 1, width - i, height - i, a); ctx.fill(i, i + 1, i + 1, height - i - 1, a); ctx.fill(width - i - 1, i + 1, width - i, height - i - 1, a); }
			int cx = width / 2, cy = height / 2;
			ctx.fill(cx - 3, cy, cx + 4, cy + 1, 0x90FFFFFF); ctx.fill(cx, cy - 3, cx + 1, cy + 4, 0x90FFFFFF);
			String t = "On " + who + "'s shoulder  ·  " + Spirit.health() + " health" + (Voice.inCall ? "" : "  ·  join the call to talk");
			ctx.fill(6, 6, 18 + textRenderer.getWidth(t), 24, 0x90101218);
			ctx.drawText(textRenderer, t, 12, 11, 0xFFE4F4FF, false);
			if (System.currentTimeMillis() - since < 14_000) {
				String h = "Drag: look around   ·   E: point at something   ·   Space: boo!";
				int w = textRenderer.getWidth(h) + 14;
				ctx.fill((width - w) / 2, height - 34, (width + w) / 2, height - 17, 0x90101218);
				ctx.drawCenteredTextWithShadow(textRenderer, h, width / 2, height - 29, 0xFFE4F4FF);
			}
		} else {
			ctx.fill(0, 0, width, height, 0xFF0C0E14);
			ctx.drawCenteredTextWithShadow(textRenderer, Spirit.state(), width / 2, height / 2 - 4, 0xFFE4F4FF);
		}
		super.render(ctx, mx, my, d);
	}
}
