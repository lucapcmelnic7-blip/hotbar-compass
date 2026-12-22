package dev.luca.deflink.ui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** A text field that looks like the rest of Deflink: a sunken box, with the accent colour under it while you type. */
class DField extends TextFieldWidget {
	private static final int PX = 5;
	private final int pad;
	private float focus;

	DField(TextRenderer tr, int x, int y, int w, int h, Text label) {
		super(tr, x + PX, y + (h - 8) / 2, w - 2 * PX, 9, label);
		pad = (h - 8) / 2;
		setDrawsBackground(false);
	}

	/** The whole box, not just the text line. */
	int left() { return getX() - PX; }
	int right() { return getX() + getWidth() + PX; }

	@Override
	public boolean isMouseOver(double mx, double my) {
		return visible && mx >= left() && mx < right() && my >= getY() - pad && my < getY() + 8 + pad;
	}

	@Override
	public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
		int x0 = left(), y0 = getY() - pad, x1 = right(), y1 = getY() + 8 + pad;
		focus += ((isFocused() ? 1 : 0) - focus) * (Theme.moves() ? 0.3f : 1);
		Theme.well(ctx, x0, y0, x1, y1);
		if (isMouseOver(mouseX, mouseY) && !isFocused()) ctx.fill(x0 + 1, y1 - 1, x1 - 1, y1, 0x50FFFFFF);
		int half = Math.round((x1 - x0 - 2) / 2f * focus), mid = (x0 + x1) / 2;
		if (half > 0) ctx.fill(mid - half, y1 - 1, mid + half, y1, Theme.ACC);
		super.renderWidget(ctx, mouseX, mouseY, delta);
	}
}
