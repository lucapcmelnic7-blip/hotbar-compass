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

	public static B builder(net.minecraft.text.Text msg, PressAction onPress) { return new B(msg, onPress); }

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

	@Override
	protected void drawIcon(DrawContext ctx, int mouseX, int mouseY, float delta) {
		int x = getX(), y = getY(), w = getWidth(), h = getHeight();
		boolean hover = isHovered() && active;
		boolean selected = !active;
		// body (drawn over Minecraft's own button)
		ctx.fill(x, y, x + w, y + h, 0xFF0B0B0D);
		int body = selected ? 0xFF3A2A20 : hover ? 0xFF3A3A44 : 0xFF2A2A31;
		ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, body);
		ctx.fill(x + 1, y + 1, x + w - 1, y + 2, selected ? 0x40FFC090 : hover ? 0x40FFFFFF : 0x26FFFFFF);
		ctx.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, selected ? 0xFFE89868 : 0x40000000);
		if (hover) ctx.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x80E89868);

		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		String s = getMessage().getString();
		int tx = x + w / 2, ty = y + (h - 8) / 2;
		int col = selected ? 0xFFFFE2CC : hover ? 0xFFFFFFFF : 0xFFDCDDE2;
		int iconW = 0;
		if (!icon.isEmpty()) {
			iconW = 12;
			var m = ctx.getMatrices();
			m.pushMatrix();
			float sc = Math.min(1f, (h - 4) / 16f);
			int textW = tr.getWidth(s);
			int ix = tx - (textW + iconW) / 2;
			m.translate(ix, y + (h - 16 * sc) / 2f);
			m.scale(sc, sc);
			ctx.drawItem(icon, 0, 0);
			m.popMatrix();
			tx += iconW / 2;
		}
		// ON / OFF in colour
		if (s.endsWith(": ON") || s.endsWith(": OFF")) {
			boolean on = s.endsWith(": ON");
			String label = s.substring(0, s.lastIndexOf(':') + 1) + " ";
			String state = on ? "ON" : "OFF";
			int lw = tr.getWidth(label), sw = tr.getWidth(state);
			int sx = tx - (lw + sw) / 2;
			ctx.drawText(tr, label, sx, ty, col, false);
			ctx.drawText(tr, state, sx + lw, ty, on ? 0xFF7CE07C : 0xFF8A8C92, false);
			return;
		}
		String t = tr.getWidth(s) > w - 6 - iconW ? tr.trimToWidth(s, w - 10 - iconW) + "…" : s;
		ctx.drawText(tr, t, tx - tr.getWidth(t) / 2, ty, col, false);
	}
}
