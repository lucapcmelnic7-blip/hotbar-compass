package dev.luca.hotbarcompass.screen;

import net.minecraft.client.gui.DrawContext;

/** A simple flat shield drawing for the menu preview (wood planks + metal rim, tinted). */
final class ShieldPreview {
	private ShieldPreview() {}

	private static final int W = 40, H = 54;

	static void draw(DrawContext ctx, int cx, int cy, int tintRgb, float alpha) {
		int x0 = cx - W / 2, y0 = cy - H / 2;
		layer(ctx, x0, y0, 0, argb(0x28282E, alpha));
		layer(ctx, x0, y0, 1, argb(tint(0x9BA0AA, tintRgb, 0.25f), alpha));
		layer(ctx, x0, y0, 3, argb(0x3C3C42, alpha));
		layer(ctx, x0, y0, 4, argb(tint(0xC8A070, tintRgb, 0.85f), alpha));
		// plank lines
		int lineCol = argb(tint(0x8A6A44, tintRgb, 0.85f), alpha);
		for (int k = 1; k < 4; k++) {
			int lx = x0 + 4 + k * (W - 8) / 4;
			for (int y = y0 + 5; y < y0 + H - 6; y++) {
				int half = halfWidth(y - y0, 4);
				if (Math.abs(lx - cx) < half) ctx.fill(lx, y, lx + 1, y + 1, lineCol);
			}
		}
		// boss (centre metal knob)
		ctx.fill(cx - 3, cy - 6, cx + 3, cy, argb(0x9BA0AA, alpha));
		ctx.fill(cx - 2, cy - 5, cx + 2, cy - 1, argb(0xC8CDD6, alpha));
	}

	private static void layer(DrawContext ctx, int x0, int y0, int inset, int color) {
		for (int y = inset; y < H - inset; y++) {
			int half = halfWidth(y, inset);
			if (half > 0) ctx.fill(x0 + W / 2 - half, y0 + y, x0 + W / 2 + half, y0 + y + 1, color);
		}
	}

	/** Straight sides for the top 60%, then tapering to a point. */
	private static int halfWidth(int y, int inset) {
		int full = W / 2 - inset;
		int straight = (int) (H * 0.6f);
		if (y < straight) return full;
		float t = (y - straight) / (float) (H - inset - straight);
		return Math.max(0, Math.round(full * (1f - t)));
	}

	private static int tint(int base, int tint, float strength) {
		int r = (base >> 16) & 255, g = (base >> 8) & 255, b = base & 255;
		int tr = (tint >> 16) & 255, tg = (tint >> 8) & 255, tb = tint & 255;
		r = (int) (r * (1 - strength) + r * tr / 255f * strength);
		g = (int) (g * (1 - strength) + g * tg / 255f * strength);
		b = (int) (b * (1 - strength) + b * tb / 255f * strength);
		return r << 16 | g << 8 | b;
	}

	private static int argb(int rgb, float alpha) {
		return ((int) (alpha * 255) << 24) | (rgb & 0xFFFFFF);
	}
}
