package dev.luca.deflink.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** A small Deflink-styled window (deepslate header, copper trim, solid dark body). */
abstract class PanelScreen extends Screen {
	static int ACC = dev.luca.deflink.ui.Theme.acc(0xFF);
	static final int TXT = 0xFFEBECF0, MUT = Theme.MUT, DIM = Theme.DIM;
	static final int GOOD = 0xFF55FF55, WARN = 0xFFFFD24A, BAD = 0xFFFF5555;

	protected final Screen parent;
	protected int px, py, pw, ph;
	private final int wantW, wantH;
	private final long openedAt = System.currentTimeMillis();

	PanelScreen(String title, Screen parent, int w, int h) {
		super(Text.literal(title));
		this.parent = parent;
		this.wantW = w;
		this.wantH = h;
	}

	@Override
	public boolean shouldPause() { return false; }

	@Override
	protected void init() {
		pw = Math.min(width - 16, wantW);
		ph = Math.min(height - 16, wantH);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
	}

	@Override
	public void close() {
		if (client != null) client.setScreen(parent);
	}

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		Theme.frame();
		ACC = Theme.ACC;
		if (parent instanceof DeflinkScreen && dev.luca.deflink.config.Config.get().liveScene) Theme.scene(ctx, width, height);
		else ctx.fill(0, 0, width, height, 0x80000000);
		Theme.shadow(ctx, px, py, px + pw, py + ph);
		Theme.body(ctx, px, py, px + pw, py + ph);
		ctx.fill(px + 1, py + 1, px + pw - 1, py + 27, 0x50000000);
		ctx.fill(px + 1, py + 27, px + pw - 1, py + 28, 0x40FFFFFF);
		ctx.drawText(textRenderer, "Deflink", px + 10, py + 10, ACC, true);
		ctx.drawText(textRenderer, getTitle().getString(), px + 56, py + 10, MUT, false);
		float open = Theme.in(openedAt, 110);
		if (open < 1f) ctx.fill(px, py, px + pw, py + ph, ((int) ((1 - open) * 160) << 24) | 0x101012);
	}

	protected ButtonWidget button(int x, int y, int w, String label, Runnable action) {
		return addDrawableChild(DButton.make(Text.literal(label), b -> action.run()).dimensions(x, y, w, 20).build());
	}

	/** Wrapped text; returns the y below it. */
	protected int para(DrawContext ctx, String text, int x, int y, int w, int color) {
		for (var line : textRenderer.wrapLines(Text.literal(text), w)) {
			ctx.drawText(textRenderer, line, x, y, color, false);
			y += 10;
		}
		return y;
	}
}
