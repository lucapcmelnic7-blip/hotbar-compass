package dev.luca.deflink.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;


/**
 * Deflink's own button look: dark slate with a soft top light, warm copper when it's the one selected
 * (Deflink uses "not clickable" for "this is the current one"), ON/OFF shown in colour, optional icon.
 */
public class DButton extends ButtonWidget {
	private ItemStack icon = ItemStack.EMPTY;

	protected DButton(int x, int y, int w, int h, net.minecraft.text.Text msg, PressAction onPress) {
		super(x, y, w, h, msg, onPress, DEFAULT_NARRATION_SUPPLIER);
	}

	public static B make(net.minecraft.text.Text msg, PressAction onPress) { return new B(msg, onPress); }

	public static final class B {
		private final net.minecraft.text.Text msg;
		private final PressAction onPress;
		private int x, y, w = 150, h = 20;
		private Tooltip tooltip;
		private ItemStack icon = ItemStack.EMPTY;

		B(net.minecraft.text.Text msg, PressAction onPress) { this.msg = msg; this.onPress = onPress; }
		public B dimensions(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; return this; }
		public B tooltip(Tooltip t) { this.tooltip = t; return this; }
		public B icon(ItemStack s) { this.icon = s; return this; }

		public DButton build() {
			DButton b = new DButton(x, y, w, h, msg, onPress);
			b.icon = icon;
			if (tooltip != null) b.setTooltip(tooltip);
			return b;
		}
	}

	private float hoverAnim, pressAnim;
	private long lastFrame;

	@Override
	public void onPress(net.minecraft.client.input.AbstractInput input) {
		pressAnim = 1f;
		super.onPress(input);
	}

	private static int mix(int a, int b, float t) {
		t = Math.max(0, Math.min(1, t));
		int aa = (a >>> 24), ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int ba = (b >>> 24), br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		return (Math.round(aa + (ba - aa) * t) << 24) | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
	}

	@Override
	protected void drawIcon(DrawContext ctx, int mouseX, int mouseY, float delta) {
		int x = getX(), y = getY(), w = getWidth(), h = getHeight();
		boolean hover = isHovered() && active;
		boolean selected = !active;
		// smooth hover / press animation
		long now = System.currentTimeMillis();
		float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
		lastFrame = now;
		hoverAnim += ((hover ? 1 : 0) - hoverAnim) * (Theme.moves() ? Math.min(1, dt * 14) : 1);
		pressAnim = Math.max(0, pressAnim - dt * 5);
		float hv = hoverAnim;
		// body with rounded corners and a soft vertical gradient
		int top = selected ? Theme.mix(Theme.BTN, Theme.ACC, 0.30f) : mix(Theme.BTN, Theme.mix(Theme.BTN, 0xFFFFFFFF, 0.12f), hv);
		int bot = selected ? Theme.mix(Theme.BTN2, Theme.ACC, 0.16f) : mix(Theme.BTN2, Theme.mix(Theme.BTN2, 0xFFFFFFFF, 0.08f), hv);
		ctx.fill(x + 1, y, x + w - 1, y + h, 0xFF09090B);
		ctx.fill(x, y + 1, x + w, y + h - 1, 0xFF09090B);
		ctx.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, top, bot);
		// top light and bottom accent
		ctx.fill(x + 2, y + 1, x + w - 2, y + 2, selected ? Theme.acc(0x60) : mix(0x22FFFFFF, 0x48FFFFFF, hv));
		if (selected) ctx.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, dev.luca.deflink.ui.Theme.ACC);
		else if (hv > 0.02f) {
			// the copper line grows out from the middle on hover
			int half = Math.round((w - 4) / 2f * hv);
			ctx.fill(x + w / 2 - half, y + h - 2, x + w / 2 + half, y + h - 1, dev.luca.deflink.ui.Theme.acc(0xE0));
		}
		if (pressAnim > 0) ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, ((int) (pressAnim * 70) << 24) | 0xFFFFFF & Theme.mix(Theme.ACC, 0xFFFFFFFF, 0.4f));
		if (!active && !selected) ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x60000000);

		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		String s = getMessage().getString();
		int tx = x + w / 2, ty = y + (h - 8) / 2;
		int col = selected ? 0xFFFFE2CC : mix(0xFFDCDDE2, 0xFFFFFFFF, hv);
		int iconW = 0;
		if (!icon.isEmpty()) {
			var m = ctx.getMatrices();
			float sc = Math.min(1f, (h - 4) / 16f);
			iconW = s.isEmpty() ? 0 : Math.round(16 * sc) + 3;
			int textW = s.isEmpty() ? 0 : tr.getWidth(s);
			int iw = Math.round(16 * sc);
			int ix = s.isEmpty() ? x + (w - iw) / 2 : tx - (textW + iconW) / 2;
			float bob = hv * -1f;
			m.pushMatrix();
			m.translate(ix, y + (h - 16 * sc) / 2f + bob);
			m.scale(sc, sc);
			ctx.drawItem(icon, 0, 0);
			m.popMatrix();
			if (s.isEmpty()) return;
			tx += iconW / 2;
		}
		// ON / OFF in colour
		if (s.endsWith(": ON") || s.endsWith(": OFF")) {
			boolean on = s.endsWith(": ON");
			String label = s.substring(0, s.lastIndexOf(':') + 1) + " ";
			String state = on ? "ON" : "OFF";
			int sw = tr.getWidth(state);
			if (tr.getWidth(label) + sw > w - 6 - iconW) label = tr.trimToWidth(label.substring(0, label.length() - 2), w - 14 - iconW - sw) + "… ";
			int lw = tr.getWidth(label);
			int sx = tx - (lw + sw) / 2;
			ctx.drawText(tr, label, sx, ty, col, false);
			// a little pill behind the state
			ctx.fill(sx + lw - 2, ty - 2, sx + lw + sw + 2, ty + 9, on ? 0x5040C060 : 0x40000000);
			ctx.drawText(tr, state, sx + lw, ty, on ? 0xFF8CF08C : 0xFF8A8C92, false);
			return;
		}
		String t = tr.getWidth(s) > w - 6 - iconW ? tr.trimToWidth(s, w - 10 - iconW) + "…" : s;
		ctx.drawText(tr, t, tx - tr.getWidth(t) / 2, ty, col, false);
	}
}
