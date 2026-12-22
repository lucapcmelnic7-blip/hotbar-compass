package dev.luca.deflink.ui;

import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.Polls;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** Polls and events, with everybody's votes. */
final class PlansView extends View {
	private static String q = "", opts = "", time = "";
	private static boolean event;
	private TextFieldWidget qf, of;

	@Override
	void init() {
		int fw = w - 124;
		qf = s.field(x + 120, y + 1, fw, q, event ? "What? e.g. Raid the end city" : "What do you want to ask?");
		qf.setMaxLength(120);
		qf.setChangedListener(t -> q = t);
		of = s.field(x, y + 24, w - 78, event ? time : opts, event ? "When? e.g. 20:00, tomorrow 18:30, in 30 min" : "Answers, split by commas (empty = Yes, No)");
		of.setMaxLength(200);
		of.setChangedListener(t -> { if (event) time = t; else opts = t; });
	}

	private void create() {
		if (q.isBlank()) { ts().notice(event ? "What's the event?" : "What's the question?"); return; }
		long at = 0;
		if (event && (at = Polls.parseTime(time)) == 0) { ts().notice("When is it? Write it like 20:00"); return; }
		Polls.create(q.trim(), List.of(opts.split(",")), at);
		q = opts = time = "";
		s.reopen();
	}

	@Override
	boolean key(KeyInput k) {
		if ((qf.isFocused() || of.isFocused()) && (k.key() == GLFW.GLFW_KEY_ENTER || k.key() == GLFW.GLFW_KEY_KP_ENTER)) { create(); return true; }
		return false;
	}

	@Override
	void draw(DrawContext ctx) {
		btn(ctx, x, y, 57, 19, "Poll", null, event ? 0 : Theme.ACC, () -> { event = false; s.reopen(); });
		btn(ctx, x + 60, y, 57, 19, "Event", null, event ? Theme.ACC : 0, () -> { event = true; s.reopen(); });
		btn(ctx, x + w - 74, y + 23, 74, 19, "Send", null, Theme.ACC, this::create);
		if (event && !time.isBlank()) {
			long at = Polls.parseTime(time);
			right(ctx, at == 0 ? "?" : Polls.when(at), x + w - 82, y + 29, at == 0 ? Theme.BAD : Theme.GOOD);
		}
		int top = y + 48;
		List<Docs.Doc> l = Docs.of("poll");
		if (l.isEmpty()) { empty(ctx, "minecraft:clock", "Nothing planned", "Ask the team something, or plan an event. Everyone gets a popup to answer, and a reminder 10 minutes before it starts."); return; }
		long now = System.currentTimeMillis();
		// coming events first (soonest on top), then the newest polls
		l.sort((a, b) -> {
			long ta = Polls.at(a), tb = Polls.at(b);
			boolean ca = ta > now - 1_800_000, cb = tb > now - 1_800_000;
			return ca != cb ? (ca ? -1 : 1) : ca ? Long.compare(ta, tb) : Long.compare(b.time(), a.time());
		});
		int cols = w >= 560 ? 2 : 1, cw = (w - 6 * (cols - 1)) / cols;
		ctx.enableScissor(x - 2, top, x + w + 2, y + h);
		int[] cy = new int[cols];
		java.util.Arrays.fill(cy, top - Math.round(scroll));
		for (Docs.Doc d : l) { int k = cols > 1 && cy[1] < cy[0] ? 1 : 0; cy[k] += card(ctx, d, x + k * (cw + 6), cy[k], cw) + 6; }
		ctx.disableScissor();
		content = Math.max(cy[0], cols > 1 ? cy[1] : 0) + Math.round(scroll) - top + 48;
	}

	private int card(DrawContext ctx, Docs.Doc d, int cx, int cy, int cw) {
		List<String> o = Polls.options(d);
		var v = Polls.votes(d);
		long at = Polls.at(d);
		int ch = 32 + o.size() * 19 + 4;
		if (cy > y + h || cy + ch < y) return ch;
		int total = 0, mine = Polls.myVote(d);
		for (var a : v) total += a.size();
		boolean over = at > 0 && at < System.currentTimeMillis() - 3_600_000;
		Theme.card(ctx, cx, cy, cx + cw, cy + ch, 0);
		String r = at > 0 ? Polls.until(at) : total + " vote" + (total == 1 ? "" : "s");
		text(ctx, Wire.str(d.d(), "q", ""), cx + 8, cy + 7, cw - 36 - tr.getWidth(r), over ? MUT : TXT);
		right(ctx, r, cx + cw - 24, cy + 7, at > 0 && !over ? Theme.ACC : MUT);
		text(ctx, (at > 0 ? Polls.when(at) + "  ·  " : "") + "by " + d.name() + "  ·  " + ago(Docs.mine(d.time())), cx + 8, cy + 18, cw - 40, DIM);
		if (Docs.mayRemove("poll", d)) btn(ctx, cx + cw - 20, cy + 4, 14, 14, "×", null, 0, () -> s.confirm("Delete this?", Wire.str(d.d(), "q", ""), () -> Docs.remove("poll", d.id())));
		for (int i = 0; i < o.size(); i++) {
			int oy = cy + 31 + i * 19, oi = i, n = v.get(i).size();
			boolean hot = over(cx + 8, oy, cw - 16, 17), sel = mine == i;
			float f = hover(d.id() + i, hot), share = hover("s" + d.id() + i + n, true) * (total == 0 ? 0 : n / (float) total);
			ctx.fill(cx + 8, oy, cx + cw - 8, oy + 17, 0xFF08080A);
			ctx.fill(cx + 9, oy + 1, cx + cw - 9, oy + 16, Theme.mix(Theme.BTN2, Theme.BTN, f));
			ctx.fill(cx + 9, oy + 1, cx + 9 + Math.round((cw - 18) * share), oy + 16, sel ? Theme.acc(110) : 0x30FFFFFF);
			if (sel) ctx.fill(cx + 9, oy + 1, cx + 11, oy + 16, Theme.ACC);
			text(ctx, o.get(i), cx + 15, oy + 5, cw / 2, sel ? 0xFFFFFFFF : TXT);
			// who said it
			int hx = cx + cw - 14 - tr.getWidth(String.valueOf(n));
			right(ctx, String.valueOf(n), cx + cw - 13, oy + 5, MUT);
			for (int k = 0; k < Math.min(6, n); k++) { hx -= 11; head(ctx, v.get(i).get(k), hx, oy + 4, 9); }
			area(cx + 8, oy, cw - 16, 17, () -> Docs.vote(d.id(), sel ? -1 : oi));
		}
		return ch;
	}
}
