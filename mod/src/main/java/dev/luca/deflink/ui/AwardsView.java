package dev.luca.deflink.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Awards;
import dev.luca.deflink.team.Docs;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Weekly titles: who has them now, and who's ahead for the next ones. */
final class AwardsView extends View {
	private static int week;
	private long askedAt;

	@Override void opened() { week = 0; Docs.refreshWeek(); }

	private static List<Object[]> race(String counter) {
		List<Object[]> l = new ArrayList<>();
		JsonObject wk = Docs.week();
		if (!wk.has("who") || !wk.get("who").isJsonObject()) return l;
		for (Map.Entry<String, JsonElement> e : wk.getAsJsonObject("who").entrySet()) {
			long v = Wire.lng(e.getValue().getAsJsonObject(), counter, 0);
			if (v > 0 && ts().members.containsKey(e.getKey())) l.add(new Object[]{e.getKey(), v});
		}
		l.sort((a, b) -> Long.compare((Long) b[1], (Long) a[1]));
		return l;
	}

	static String num(long v) { return v >= 1_000_000 ? String.format(java.util.Locale.ROOT, "%.1fM", v / 1e6) : v >= 10_000 ? v / 1000 + "k" : String.valueOf(v); }

	/** {title, name, number, icon, uuid} of who leads each race. */
	static List<String[]> leaders() {
		List<String[]> l = new ArrayList<>();
		for (String[] r : Awards.RACES) {
			List<Object[]> x = race(r[1]);
			if (!x.isEmpty()) l.add(new String[]{r[0], ts().nameOf((String) x.get(0)[0]), num((Long) x.get(0)[1]), r[3], (String) x.get(0)[0]});
		}
		return l;
	}

	@Override
	void draw(DrawContext ctx) {
		long now = System.currentTimeMillis();
		if (now - askedAt > 20_000) { askedAt = now; Docs.refreshWeek(); }
		List<Docs.Doc> past = Docs.of("award");
		Config c = Config.get();
		int top = y - Math.round(scroll);
		ctx.enableScissor(x - 2, y, x + w + 2, y + h);
		if (!past.isEmpty()) {
			week = Math.max(0, Math.min(past.size() - 1, week));
			Docs.Doc d = past.get(week);
			ctx.drawText(tr, week == 0 ? "Titles this week" : "Week of " + Polls(d), x, top + 5, Theme.ACC, true);
			btn(ctx, x + w - 40, top, 18, 16, "‹", null, 0, week + 1 < past.size() ? () -> week++ : null);
			btn(ctx, x + w - 20, top, 18, 16, "›", null, 0, week > 0 ? () -> week-- : null);
			btn(ctx, x + w - 174, top, 130, 16, "Above heads: " + (c.showAwards ? "shown" : "hidden"), null, 0, () -> { c.showAwards = !c.showAwards; Config.save(); });
			top += 21;
			int cols = Math.max(2, w / 150), cw = (w - 5 * (cols - 1)) / cols, i = 0;
			for (JsonElement e : Awards.winners(d)) {
				JsonObject o = e.getAsJsonObject();
				int cx = x + i % cols * (cw + 5), cy = top + i / cols * 41, col = Awards.color(Wire.str(o, "group", ""));
				float f = hover("aw" + i, over(cx, cy, cw, 36));
				Theme.card(ctx, cx, cy, cx + cw, cy + 36, f);
				ctx.fill(cx + 1, cy + 1, cx + cw - 1, cy + 3, col);
				head(ctx, Wire.str(o, "uuid", ""), cx + 7, cy + 10, 18);
				text(ctx, Wire.str(o, "title", ""), cx + 31, cy + 7, cw - 36, col);
				text(ctx, Wire.str(o, "name", ""), cx + 31, cy + 17, cw - 36, TXT);
				text(ctx, Wire.str(o, "line", ""), cx + 31, cy + 26, cw - 36, DIM);
				i++;
			}
			top += (i + cols - 1) / cols * 41 + 6;
		}
		ctx.drawText(tr, "The race for next week", x, top, Theme.ACC, true);
		long since = Wire.lng(Docs.week(), "since", 0), left = since == 0 ? 0 : Docs.mine(since) + 7L * 86_400_000 - now;
		if (left > 0) right(ctx, "ends in " + (left > 86_400_000 ? left / 86_400_000 + " days" : left / 3_600_000 + " h"), x + w, top, MUT);
		top += 13;
		int cols = w >= 600 ? 3 : w >= 380 ? 2 : 1, cw = (w - 6 * (cols - 1)) / cols, i = 0;
		for (String[] r : Awards.RACES) {
			List<Object[]> l = race(r[1]);
			int cx = x + i % cols * (cw + 6), cy = top + i / cols * 58;
			Theme.card(ctx, cx, cy, cx + cw, cy + 53, 0);
			item(ctx, item(r[3]), cx + 6, cy + 4, 12);
			text(ctx, r[0], cx + 22, cy + 6, cw - 90, TXT);
			right(ctx, r[2], cx + cw - 7, cy + 6, DIM);
			if (l.isEmpty()) text(ctx, "Nobody yet", cx + 22, cy + 24, cw - 30, DIM);
			long max = l.isEmpty() ? 1 : (Long) l.get(0)[1];
			for (int k = 0; k < Math.min(3, l.size()); k++) {
				int ry = cy + 19 + k * 11;
				String u = (String) l.get(k)[0], v = num((Long) l.get(k)[1]);
				head(ctx, u, cx + 7, ry, 8);
				Theme.bar(ctx, cx + 19, ry, cw - 60, 8, (Long) l.get(k)[1] / (float) max, k == 0 ? Theme.ACC : 0xFF6A6C76);
				text(ctx, ts().nameOf(u), cx + 22, ry, cw - 70, 0xFFFFFFFF);
				right(ctx, v, cx + cw - 7, ry, k == 0 ? Theme.ACC : MUT);
			}
			i++;
		}
		ctx.disableScissor();
		content = top + (i + cols - 1) / cols * 58 + Math.round(scroll) - y;
	}

	private static String Polls(Docs.Doc d) { return new java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(new java.util.Date(Docs.mine(Wire.lng(d.d(), "from", d.time())))); }
}
