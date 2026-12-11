package dev.luca.deflink.ui;

import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** A small Deflink-styled window (deepslate header, copper trim, solid dark body). */
abstract class PanelScreen extends Screen {
	static final int ACC = 0xFFE89868, TXT = 0xFFEBECF0, MUT = 0xFF96989F, DIM = 0xFF64666E;
	static final int GOOD = 0xFF55FF55, WARN = 0xFFFFD24A, BAD = 0xFFFF5555;
	private static final Identifier DEEPSLATE = Identifier.ofVanilla("textures/block/deepslate_tiles.png");
	private static final Identifier COPPER = Identifier.ofVanilla("textures/block/cut_copper.png");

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
		ctx.fill(0, 0, width, height, 0x90000000);
		float open = Math.min(1f, (System.currentTimeMillis() - openedAt) / 70f);
		ctx.fill(px, py, px + pw, py + ph, 0xFF000000);
		ctx.fill(px + 1, py + 1, px + pw - 1, py + ph - 1, 0xFF1C1C1F);
		ctx.enableScissor(px + 1, py + 1, px + pw - 1, py + 29);
		for (int tx = px + 1; tx < px + pw - 1; tx += 16) {
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, DEEPSLATE, tx, py + 1, 0f, 0f, 16, 16, 16, 16);
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, DEEPSLATE, tx, py + 17, 0f, 0f, 16, 16, 16, 16);
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, COPPER, tx, py + 27, 0f, 6f, 16, 2, 16, 16);
		}
		ctx.disableScissor();
		ctx.fill(px + 1, py + 1, px + pw - 1, py + 27, 0xB4101012);
		ctx.fill(px + 1, py + 29, px + pw - 1, py + 30, 0xFF0E0E10);
		ctx.fill(px + 1, py + 1, px + pw - 1, py + 2, 0x30FFFFFF);
		ctx.drawText(textRenderer, "Deflink", px + 10, py + 10, ACC, true);
		ctx.drawText(textRenderer, getTitle().getString(), px + 56, py + 10, MUT, false);
		if (open < 1f) ctx.fill(px, py, px + pw, py + ph, ((int) ((1 - open) * 160) << 24) | 0x101012);
	}

	protected ButtonWidget button(int x, int y, int w, String label, Runnable action) {
		return addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run()).dimensions(x, y, w, 20).build());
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
