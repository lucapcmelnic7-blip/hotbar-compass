package dev.luca.deflink.ui;

import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One page of the menu, drawn fresh every frame from what's going on right now (so it's always live). Buttons made here
 * are drawn and clickable in one call. Text fields are real widgets, made in {@link #init}.
 */
abstract class View {
	static final int TXT = Theme.TXT, MUT = Theme.MUT, DIM = Theme.DIM;

	final MinecraftClient mc = MinecraftClient.getInstance();
	final TextRenderer tr = mc.textRenderer;
	DeflinkScreen s;
	int x, y, w, h;
	int mx, my;
	/** Scrolled by this much; glides. */
	float scroll, scrollTo;
	int content;
	private long last;
	/** How much each thing is hovered (0..1), so highlights fade. */
	private static final Map<String, Float> HOVER = new HashMap<>();
	private float dt;

	final void place(DeflinkScreen s, int x, int y, int w, int h) {
		this.s = s; this.x = x; this.y = y; this.w = w; this.h = h;
		init();
	}

	void init() {}
	abstract void draw(DrawContext ctx);
	boolean click(double mx, double my, int button) { return false; }
	boolean key(KeyInput k) { return false; }
	/** Right after the page is opened. */
	void opened() {}

	final void render(DrawContext ctx, int mx, int my) {
		this.mx = mx; this.my = my;
		long now = System.currentTimeMillis();
		dt = last == 0 ? 0 : Math.min(0.1f, (now - last) / 1000f);
		last = now;
		float max = Math.max(0, content - h);
		scrollTo = Math.max(0, Math.min(max, scrollTo));
		scroll += (scrollTo - scroll) * (Theme.moves() ? Math.min(1, dt * 16) : 1);
		draw(ctx);
		if (max > 0) {
			int knob = Math.max(14, h * h / content), ky = y + Math.round((h - knob) * scroll / max);
			ctx.fill(x + w + 2, y, x + w + 4, y + h, 0x28FFFFFF);
			ctx.fill(x + w + 2, ky, x + w + 4, ky + knob, Theme.acc(200));
		}
	}

	boolean scrolled(double mx, double my, double v) {
		if (content <= h) return false;
		scrollTo -= (float) v * 28;
		return true;
	}

	static TeamStore ts() { return TeamStore.get(); }

	boolean over(int x, int y, int w, int h) { return s.hot(mx, my) && mx >= x && mx < x + w && my >= y && my < y + h; }

	float hover(String id, boolean on) {
		float v = HOVER.getOrDefault(id, 0f);
		v += ((on ? 1 : 0) - v) * (Theme.moves() ? Math.min(1, dt * 13) : 1);
		if (v < 0.01f && !on) HOVER.remove(id); else HOVER.put(id, v);
		return v;
	}

	/** Clickable place (inside the visible part only). */
	void area(int ax, int ay, int aw, int ah, Runnable r) {
		int y0 = Math.max(ay, y - 40), y1 = Math.min(ay + ah, y + h + 40);
		if (y1 > y0) s.area(ax, y0, aw, y1 - y0, r);
	}

	/** A button; returns its width. color 0 = normal, else tinted. */
	int btn(DrawContext ctx, int bx, int by, int bw, int bh, String label, String icon, int color, Runnable r) {
		boolean on = r != null, hv = on && over(bx, by, bw, bh);
		float f = hover(label + bx + "," + (by + Math.round(scroll)), hv);
		int t = Theme.mix(Theme.BTN, 0xFFFFFFFF, f * 0.10f), b = Theme.BTN2;
		if (color != 0) { t = Theme.mix(t, color, 0.42f + f * 0.12f); b = Theme.mix(b, color, 0.30f); }
		ctx.fill(bx + 1, by, bx + bw - 1, by + bh, 0xFF08080A);
		ctx.fill(bx, by + 1, bx + bw, by + bh - 1, 0xFF08080A);
		ctx.fillGradient(bx + 1, by + 1, bx + bw - 1, by + bh - 1, t, b);
		ctx.fill(bx + 2, by + 1, bx + bw - 2, by + 2, 0x28FFFFFF);
		int half = Math.round((bw - 4) / 2f * f);
		if (half > 0) ctx.fill(bx + bw / 2 - half, by + bh - 2, bx + bw / 2 + half, by + bh - 1, Theme.ACC);
		ItemStack st = icon == null ? ItemStack.EMPTY : item(icon);
		int iw = st.isEmpty() ? 0 : Math.min(16, bh - 4), gap = iw > 0 && !label.isEmpty() ? 3 : 0;
		String l = tr.getWidth(label) > bw - 6 - iw - gap ? tr.trimToWidth(label, Math.max(4, bw - 9 - iw - gap)) + "…" : label;
		int tw = label.isEmpty() ? 0 : tr.getWidth(l), sx = bx + (bw - iw - gap - tw) / 2;
		if (iw > 0) item(ctx, st, sx, by + (bh - iw) / 2, iw);
		if (tw > 0) ctx.drawText(tr, l, sx + iw + gap, by + (bh - 8) / 2, on ? Theme.mix(0xFFDFE0E5, 0xFFFFFFFF, f) : DIM, false);
		if (!on) ctx.fill(bx + 1, by + 1, bx + bw - 1, by + bh - 1, 0x50000000);
		else area(bx, by, bw, bh, r);
		return bw;
	}

	int btn(DrawContext ctx, int bx, int by, int bw, String label, Runnable r) { return btn(ctx, bx, by, bw, 18, label, null, 0, r); }

	static ItemStack item(String id) {
		Identifier i = Identifier.tryParse(id);
		return i == null || !Registries.ITEM.containsId(i) ? ItemStack.EMPTY : new ItemStack(Registries.ITEM.get(i));
	}

	/** An item icon at any size. */
	static void item(DrawContext ctx, ItemStack st, float ix, float iy, float size) {
		if (st.isEmpty()) return;
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(ix, iy);
		m.scale(size / 16f, size / 16f);
		ctx.drawItem(st, 0, 0);
		m.popMatrix();
	}

	void text(DrawContext ctx, String t, int tx, int ty, int max, int color) {
		if (tr.getWidth(t) > max) t = tr.trimToWidth(t, Math.max(0, max - 5)) + "…";
		ctx.drawText(tr, t, tx, ty, color, false);
	}

	/** Text at a scale. */
	void big(DrawContext ctx, String t, float tx, float ty, float sc, int color) {
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(tx, ty);
		m.scale(sc, sc);
		ctx.drawText(tr, t, 0, 0, color, true);
		m.popMatrix();
	}

	void right(DrawContext ctx, String t, int rx, int ty, int color) { ctx.drawText(tr, t, rx - tr.getWidth(t), ty, color, false); }
	void center(DrawContext ctx, String t, int cx, int ty, int color) { ctx.drawText(tr, t, cx - tr.getWidth(t) / 2, ty, color, false); }

	/** Wrapped text, returns the height. */
	int para(DrawContext ctx, String t, int tx, int ty, int max, int color, int lines) {
		List<OrderedText> l = tr.wrapLines(Text.literal(t), Math.max(20, max));
		int n = 0;
		for (OrderedText o : l) { if (n >= lines) break; ctx.drawText(tr, o, tx, ty + n * 10, color, false); n++; }
		return n * 10;
	}

	static void head(DrawContext ctx, String uuid, int hx, int hy, int size) {
		if (uuid.startsWith("bot") || uuid.startsWith("gone")) { item(ctx, item(uuid.startsWith("bot") ? "minecraft:villager_spawn_egg" : "minecraft:barrier"), hx, hy, size); return; }
		TeamHud.head(ctx, uuid, hx, hy, size);
	}

	static String ago(long t) {
		long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
		return s < 60 ? "just now" : s < 3600 ? s / 60 + " min ago" : s < 86400 ? s / 3600 + " h ago" : s < 172800 ? "yesterday" : s / 86400 + " days ago";
	}

	/** "Nothing here yet" with a hint. */
	void empty(DrawContext ctx, String icon, String title, String hint) {
		int cx = x + w / 2, cy = y + h / 2 - 20;
		float bob = Theme.fancy() ? (float) Math.sin(System.currentTimeMillis() / 700.0) * 2 : 0;
		item(ctx, item(icon), cx - 16, cy - 22 + bob, 32);
		ctx.drawCenteredTextWithShadow(tr, title, cx, cy + 18, TXT);
		int ly = cy + 32;
		for (OrderedText o : tr.wrapLines(Text.literal(hint), Math.min(w - 20, 300))) { ctx.drawText(tr, o, cx - tr.getWidth(o) / 2, ly, MUT, false); ly += 10; }
	}
}
