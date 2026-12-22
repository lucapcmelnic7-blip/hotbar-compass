package dev.luca.deflink.ui;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.TeamHud;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Drag the team frames and the alert toasts anywhere; scroll on them to resize. */
public class LayoutEditorScreen extends Screen {
	private final Screen parent;
	private Box dragging;
	private double grabX, grabY;
	private boolean snap = true;

	private final class Box {
		final String name;
		final Config.HudPos pos;
		final int w, h;
		final boolean scalable;

		Box(String name, Config.HudPos pos, int w, int h, boolean scalable) {
			this.name = name; this.pos = pos; this.w = w; this.h = h; this.scalable = scalable;
		}

		float sc() { return scalable ? pos.scale : 1f; }
		int x() { return Math.round(pos.ax * width + pos.dx - pos.ax * w * sc()); }
		int y() { return Math.round(pos.ay * height + pos.dy - (scalable ? pos.ay * h * sc() : 0)); }
		boolean hit(double mx, double my) { return mx >= x() && mx < x() + w * sc() && my >= y() && my < y() + h * sc(); }
	}

	private Box frames, toasts;

	public LayoutEditorScreen(Screen parent) {
		super(Text.literal("Deflink layout"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		Config c = Config.get();
		int[] fs = TeamHud.framesSize(c, Math.max(1, Math.min(3, c.framesMax)));
		frames = new Box("Team frames", c.framesPos, fs[0], fs[1], true);
		toasts = new Box("Alerts", c.toastPos, 184, 28, false);
		int bx = width / 2 - 154;
		addDrawableChild(DButton.make(Text.literal("Vertical: " + (c.framesVertical ? "ON" : "OFF")), b -> {
			c.framesVertical = !c.framesVertical;
			clearAndInit();
		}).dimensions(bx, height - 28, 100, 20).build());
		addDrawableChild(DButton.make(Text.literal("Snap: " + (snap ? "ON" : "OFF")), b -> {
			snap = !snap;
			b.setMessage(Text.literal("Snap: " + (snap ? "ON" : "OFF")));
		}).dimensions(bx + 104, height - 28, 60, 20).build());
		addDrawableChild(DButton.make(Text.literal("Reset"), b -> {
			Config d = new Config();
			copy(d.framesPos, c.framesPos);
			copy(d.toastPos, c.toastPos);
		}).dimensions(bx + 168, height - 28, 60, 20).build());
		addDrawableChild(DButton.make(Text.literal("Done"), b -> close()).dimensions(bx + 232, height - 28, 76, 20).build());
	}

	private static void copy(Config.HudPos from, Config.HudPos to) {
		to.ax = from.ax; to.ay = from.ay; to.dx = from.dx; to.dy = from.dy; to.scale = from.scale;
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0x60000000);
		int cx = width / 2, cy = height / 2;
		for (int x = width / 3; x < width; x += width / 3) ctx.fill(x, 0, x + 1, height, 0x20FFFFFF);
		for (int y = height / 3; y < height; y += height / 3) ctx.fill(0, y, width, y + 1, 0x20FFFFFF);
		ctx.fill(cx, cy - 4, cx + 1, cy + 5, 0x60FFFFFF);
		ctx.fill(cx - 4, cy, cx + 5, cy + 1, 0x60FFFFFF);
		drawBox(ctx, frames, mouseX, mouseY);
		drawBox(ctx, toasts, mouseX, mouseY);
		ctx.drawCenteredTextWithShadow(textRenderer, "Drag to move · scroll on team frames to resize", cx, 10, dev.luca.deflink.ui.Theme.ACC);
		super.render(ctx, mouseX, mouseY, delta);
	}

	private void drawBox(DrawContext ctx, Box b, int mx, int my) {
		int x = b.x(), y = b.y(), w = Math.round(b.w * b.sc()), h = Math.round(b.h * b.sc());
		boolean hot = b == dragging || b.hit(mx, my);
		ctx.fill(x, y, x + w, y + h, hot ? dev.luca.deflink.ui.Theme.acc(0x70) : 0x50000000);
		int edge = hot ? dev.luca.deflink.ui.Theme.ACC : 0xFFAAAAAA;
		ctx.fill(x, y, x + w, y + 1, edge);
		ctx.fill(x, y + h - 1, x + w, y + h, edge);
		ctx.fill(x, y, x + 1, y + h, edge);
		ctx.fill(x + w - 1, y, x + w, y + h, edge);
		String label = b.name + (b.scalable ? "  " + Math.round(b.pos.scale * 100) + "%" : "");
		ctx.drawText(textRenderer, label, x + 4, y + (h - 8) / 2, 0xFFFFFFFF, true);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (super.mouseClicked(click, doubled)) return true;
		if (click.button() != 0) return false;
		for (Box b : new Box[]{toasts, frames}) {
			if (b.hit(click.x(), click.y())) {
				dragging = b;
				grabX = click.x() - b.x();
				grabY = click.y() - b.y();
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		if (dragging == null) return super.mouseDragged(click, dx, dy);
		Box b = dragging;
		float sc = b.sc();
		int bw = Math.round(b.w * sc), bh = Math.round(b.h * sc);
		int nx = (int) Math.round(click.x() - grabX), ny = (int) Math.round(click.y() - grabY);
		nx = Math.max(0, Math.min(width - bw, nx));
		ny = Math.max(0, Math.min(height - bh, ny));
		if (snap) {
			if (nx < 6) nx = 2;
			if (nx + bw > width - 6) nx = width - bw - 2;
			if (ny < 6) ny = 2;
			if (ny + bh > height - 6) ny = height - bh - 2;
			if (Math.abs(nx + bw / 2 - width / 2) < 6) nx = width / 2 - bw / 2;
		}
		// anchor to whichever third of the screen the box centre is in
		float ax = (nx + bw / 2f) < width / 3f ? 0f : (nx + bw / 2f) > width * 2 / 3f ? 1f : 0.5f;
		float ay = (ny + bh / 2f) < height / 3f ? 0f : (ny + bh / 2f) > height * 2 / 3f ? 1f : 0.5f;
		b.pos.ax = ax;
		b.pos.ay = ay;
		b.pos.dx = Math.round(nx - ax * width + ax * bw);
		b.pos.dy = Math.round(ny - ay * height + (b.scalable ? ay * bh : 0));
		return true;
	}

	@Override
	public boolean mouseReleased(Click click) {
		dragging = null;
		return super.mouseReleased(click);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (frames.hit(mx, my)) {
			frames.pos.scale = Math.max(0.5f, Math.min(2f, Math.round((frames.pos.scale + (float) v * 0.1f) * 10) / 10f));
			return true;
		}
		return super.mouseScrolled(mx, my, h, v);
	}

	@Override
	public boolean shouldPause() { return false; }

	@Override
	public void close() {
		Config.save();
		client.setScreen(parent);
	}
}
