package dev.luca.deflink.ui;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.Images;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** A picture from the chat that stays on the screen while I build: here it's moved and sized. */
public class PinScreen extends Screen {
	private final Screen parent;
	private boolean dragging;

	PinScreen(Screen parent) { super(Text.literal("Picture on my screen")); this.parent = parent; }

	/** {x, y, w, h} on a screen of this size, or null. */
	private static int[] box(int sw, int sh) {
		Config c = Config.get();
		Images.Loaded i = c.pinImg.isEmpty() ? null : Images.get(c.pinImg);
		if (i == null) return null;
		int w = Math.max(24, Math.round(sw * c.pinW)), h = Math.max(8, w * i.h() / Math.max(1, i.w()));
		if (h > sh * 0.9f) { h = Math.round(sh * 0.9f); w = h * i.w() / Math.max(1, i.h()); }
		int x = Math.max(2, Math.min(sw - w - 2, Math.round(sw * c.pinX) - w / 2)), y = Math.max(2, Math.min(sh - h - 2, Math.round(sh * c.pinY) - h / 2));
		return new int[]{x, y, w, h};
	}

	public static void hud(DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (Config.get().pinImg.isEmpty() || mc.options.hudHidden || Config.get().panicHidden || mc.currentScreen instanceof PinScreen || mc.currentScreen instanceof DeflinkScreen) return;
		draw(ctx, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight());
	}

	private static int[] draw(DrawContext ctx, int sw, int sh) {
		int[] b = box(sw, sh);
		if (b == null) return null;
		Images.Loaded i = Images.get(Config.get().pinImg);
		ctx.fill(b[0] - 1, b[1] - 1, b[0] + b[2] + 1, b[1] + b[3] + 1, 0xC0000000);
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, i.id(), b[0], b[1], 0f, 0f, b[2], b[3], i.w(), i.h(), i.w(), i.h());
		return b;
	}

	@Override
	protected void init() {
		addDrawableChild(DButton.make(Text.literal("Take it down"), b -> { Config.get().pinImg = ""; close(); }).dimensions(width / 2 - 104, height - 34, 100, 20).build());
		addDrawableChild(DButton.make(Text.literal("Done"), b -> close()).dimensions(width / 2 + 4, height - 34, 100, 20).build());
	}

	@Override public boolean shouldPause() { return false; }
	@Override public void close() { client.setScreen(parent); }
	@Override public void removed() { Config.save(); }

	@Override
	public boolean mouseClicked(Click c, boolean twice) {
		if (super.mouseClicked(c, twice)) return true;
		int[] b = box(width, height);
		dragging = b != null && c.x() >= b[0] && c.x() < b[0] + b[2] && c.y() >= b[1] && c.y() < b[1] + b[3];
		return dragging;
	}

	@Override
	public boolean mouseDragged(Click c, double dx, double dy) {
		if (!dragging) return super.mouseDragged(c, dx, dy);
		Config g = Config.get();
		g.pinX = (float) Math.max(0, Math.min(1, g.pinX + dx / width));
		g.pinY = (float) Math.max(0, Math.min(1, g.pinY + dy / height));
		return true;
	}

	@Override public boolean mouseReleased(Click c) { dragging = false; return super.mouseReleased(c); }

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		Config g = Config.get();
		g.pinW = (float) Math.max(0.06, Math.min(0.7, g.pinW * (v > 0 ? 1.08 : 0.926)));
		return true;
	}

	@Override
	public void renderBackground(DrawContext ctx, int mx, int my, float d) { ctx.fill(0, 0, width, height, client.world == null ? 0xFF14161C : 0x50000000); }

	@Override
	public void render(DrawContext ctx, int mx, int my, float d) {
		super.render(ctx, mx, my, d);
		int[] b = draw(ctx, width, height);
		if (b != null) { ctx.fill(b[0] - 1, b[1] - 1, b[0] + b[2] + 1, b[1], Theme.ACC); ctx.fill(b[0] - 1, b[1] + b[3], b[0] + b[2] + 1, b[1] + b[3] + 1, Theme.ACC); }
		ctx.drawCenteredTextWithShadow(textRenderer, b == null ? "This picture isn't here any more" : "Drag to move, scroll to size", width / 2, height - 48, 0xFFE8E8EE);
	}
}
