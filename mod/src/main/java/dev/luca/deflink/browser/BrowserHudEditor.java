package dev.luca.deflink.browser;

import dev.luca.deflink.config.Config;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

/** Place the HUD browser window: drag to move, drag the corner to size it, drag the top knob (or scroll) to tilt it. */
public class BrowserHudEditor extends Screen {
	private final Screen parent;
	private int mode = 0; // 0 none, 1 move, 2 resize, 3 rotate
	private double grabX, grabY;
	private float startX, startY, startW, startRot;

	public BrowserHudEditor(Screen parent) {
		super(Text.literal("Browser window"));
		this.parent = parent;
	}

	@Override
	public boolean shouldPause() { return false; }

	@Override
	protected void init() {
		Config c = Config.get();
		int y = height - 26;
		addDrawableChild(new SliderWidget(width / 2 - 154, y, 100, 20, Text.literal("Opacity: " + Math.round(c.bhAlpha * 100) + "%"), (c.bhAlpha - 0.15) / 0.85) {
			@Override protected void updateMessage() { setMessage(Text.literal("Opacity: " + Math.round((0.15 + value * 0.85) * 100) + "%")); }
			@Override protected void applyValue() { c.bhAlpha = (float) (0.15 + value * 0.85); }
		});
		addDrawableChild(ButtonWidget.builder(Text.literal("Straighten"), b -> c.bhRot = 0).dimensions(width / 2 - 50, y, 70, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.literal(c.browserVideoOnly ? "Video only: ON" : "Video only: OFF"), b -> {
			c.browserVideoOnly = !c.browserVideoOnly;
			Web.videoOnly(c.browserVideoOnly);
			b.setMessage(Text.literal(c.browserVideoOnly ? "Video only: ON" : "Video only: OFF"));
		}).dimensions(width / 2 + 24, y, 80, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close()).dimensions(width / 2 + 108, y, 46, 20).build());
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0x50000000);
		// thirds guides
		for (int i = 1; i < 3; i++) {
			ctx.fill(width * i / 3, 0, width * i / 3 + 1, height, 0x20FFFFFF);
			ctx.fill(0, height * i / 3, width, height * i / 3 + 1, 0x20FFFFFF);
		}
		BrowserHud.draw(ctx, width, height, true);
		ctx.drawCenteredTextWithShadow(textRenderer, "Drag to move · corner to resize · top knob or scroll to tilt (Shift = snap)", width / 2, 8, 0xFFE8E8EC);
		super.render(ctx, mouseX, mouseY, delta);
	}

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {}

	/** Mouse position in the window's own (unrotated) frame, relative to its centre. */
	private double[] local(double mx, double my) {
		float[] r = BrowserHud.rect(width, height);
		double a = -Math.toRadians(Config.get().bhRot);
		double dx = mx - r[0], dy = my - r[1];
		return new double[]{dx * Math.cos(a) - dy * Math.sin(a), dx * Math.sin(a) + dy * Math.cos(a), r[2], r[3]};
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (super.mouseClicked(click, doubled)) return true;
		double[] l = local(click.x(), click.y());
		double hw = l[2] / 2, hh = l[3] / 2;
		Config c = Config.get();
		grabX = click.x(); grabY = click.y();
		startX = c.bhX; startY = c.bhY; startW = c.bhW; startRot = c.bhRot;
		if (Math.abs(l[0]) < 6 && l[1] > -hh - 20 && l[1] < -hh - 6) mode = 3;
		else if (l[0] > hw - 10 && l[0] < hw + 4 && l[1] > hh - 10 && l[1] < hh + 4) mode = 2;
		else if (Math.abs(l[0]) <= hw && Math.abs(l[1]) <= hh) mode = 1;
		else mode = 0;
		return mode != 0;
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		Config c = Config.get();
		boolean snap = shift();
		switch (mode) {
			case 1 -> {
				c.bhX = (float) Math.max(0, Math.min(1, startX + (click.x() - grabX) / width));
				c.bhY = (float) Math.max(0, Math.min(1, startY + (click.y() - grabY) / height));
				if (snap) { c.bhX = Math.round(c.bhX * 12) / 12f; c.bhY = Math.round(c.bhY * 12) / 12f; }
			}
			case 2 -> {
				double[] l = local(click.x(), click.y());
				c.bhW = (float) Math.max(0.08, Math.min(1, (Math.abs(l[0]) * 2) / width));
			}
			case 3 -> {
				float[] r = BrowserHud.rect(width, height);
				double ang = Math.toDegrees(Math.atan2(click.x() - r[0], -(click.y() - r[1])));
				c.bhRot = (float) (snap ? Math.round(ang / 15) * 15 : ang);
			}
			default -> { return super.mouseDragged(click, dx, dy); }
		}
		return true;
	}

	@Override
	public boolean mouseReleased(Click click) {
		mode = 0;
		return super.mouseReleased(click);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		Config c = Config.get();
		c.bhRot = Math.max(-180, Math.min(180, c.bhRot + (float) v * (shift() ? 15 : 3)));
		return true;
	}

	private boolean shift() {
		long h = client.getWindow().getHandle();
		return org.lwjgl.glfw.GLFW.glfwGetKey(h, org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS
				|| org.lwjgl.glfw.GLFW.glfwGetKey(h, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
	}

	@Override
	public void close() {
		Config.save();
		if (client != null) client.setScreen(parent);
	}
}
