package dev.luca.deflink.ui;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.pvp.Fight;
import dev.luca.deflink.pvp.Fights;
import dev.luca.deflink.pvp.Highlights;
import dev.luca.deflink.pvp.PvpFx;
import dev.luca.deflink.pvp.train.Style;
import dev.luca.deflink.pvp.train.Training;
import dev.luca.deflink.sound.CustomSounds;
import dev.luca.deflink.team.Warnings;
import net.minecraft.client.gui.DrawContext;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** The smaller pages of PvP: highlights, progress, training room and effects. They draw into the page they're given. */
final class PvpPages {
	private PvpPages() {}

	private static final int GOOD = 0xFF6FE08A, BAD = 0xFFFF6B5E, GOLD = 0xFFFFD24A;

	// ------------------------------------------------------------------ highlights

	/** The collection. Returns the height. */
	static int highlights(FightsView v, DrawContext ctx, int x, int y, int w, int top) {
		JsonObject got = Fights.trophies();
		int have = 0;
		for (Highlights.Kind k : Highlights.ALL) if (got.has(k.id())) have++;
		ctx.drawText(v.tr, have + " of " + Highlights.ALL.length + " found", x, y + 3, Theme.ACC, true);
		v.right(ctx, "Real fights only, training doesn't count", x + w, y + 3, Theme.DIM);
		int cols = w >= 560 ? 3 : w >= 330 ? 2 : 1, cw = (w - 5 * (cols - 1)) / cols, i = 0, y0 = y + 16;
		for (int tier = 3; tier >= 1; tier--) for (Highlights.Kind k : Highlights.ALL) {
			if (k.tier() != tier) continue;
			int cx = x + i % cols * (cw + 5), cy = y0 + i / cols * 51;
			i++;
			JsonObject o = got.has(k.id()) ? got.getAsJsonObject(k.id()) : null;
			boolean hot = o != null && v.my >= top && v.over(cx, cy, cw, 47);
			Theme.card(ctx, cx, cy, cx + cw, cy + 47, v.hover("hl" + k.id(), hot));
			int c = Highlights.color(tier);
			ctx.fill(cx + 1, cy + 1, cx + 3, cy + 46, o == null ? 0x40FFFFFF : c);
			View.item(ctx, View.item(k.icon()), cx + 8, cy + 8, 20);
			if (o == null) ctx.fill(cx + 7, cy + 7, cx + 29, cy + 29, 0xB0141418);
			v.text(ctx, k.name(), cx + 34, cy + 6, cw - 40, o == null ? Theme.MUT : c);
			if (o == null) v.para(ctx, k.how(), cx + 34, cy + 17, cw - 40, Theme.DIM, 3);
			else {
				v.text(ctx, Wire.str(o, "text", ""), cx + 34, cy + 17, cw - 40, Theme.TXT);
				v.text(ctx, View.ago(Wire.lng(o, "start", 0)) + (Wire.num(o, "n", 1) > 1 ? "  ·  " + Wire.num(o, "n", 1) + " times" : ""), cx + 34, cy + 27, cw - 40, Theme.DIM);
				v.text(ctx, "▶ watch it", cx + 34, cy + 37, cw - 40, hot ? 0xFFFFFFFF : Theme.MUT);
				if (cy + 47 > top) v.area(cx, Math.max(top, cy), cw, cy + 47 - Math.max(top, cy), () -> v.watch(Wire.str(o, "fight", ""), Wire.num(o, "t", 0) - 4000));
			}
		}
		return 16 + (i + cols - 1) / cols * 51;
	}

	// ------------------------------------------------------------------ progress

	private record Metric(String name, String unit, boolean less) {}
	private static final Metric[] METRICS = {new Metric("Win rate", "%", false), new Metric("Accuracy", "%", false), new Metric("Crits", "%", false), new Metric("Swing charge", "%", false), new Metric("Best combo", "", false), new Metric("Damage ratio", "x", false)};
	private static int metric;
	private static boolean withBot = true;

	/** The value of a metric over some fights, or NaN. */
	private static float value(int m, List<JsonObject> l) {
		double a = 0, b = 0;
		for (JsonObject o : l) switch (m) {
			case 0 -> { int r = Wire.num(o, "res", 0); if (r == Fight.WON) { a += 100; b++; } else if (r == Fight.LOST) b++; }
			case 1 -> { if (o.has("melee")) { a += 100.0 * Wire.num(o, "melee", 0); b += Wire.num(o, "melee", 0) + Wire.num(o, "miss", 0); } }
			case 2 -> { if (o.has("melee")) { a += 100.0 * Wire.num(o, "crits", 0); b += Wire.num(o, "melee", 0); } }
			case 3 -> { int c = Wire.num(o, "charge", 0); if (c > 0) { a += c; b++; } }
			case 4 -> { if (o.has("combo")) { a += Wire.num(o, "combo", 0); b++; } }
			default -> { a += Wire.dbl(o, "dealt", 0); b += Wire.dbl(o, "taken", 0); }
		}
		return b <= 0 ? Float.NaN : (float) (a / b);
	}

	private static String show(int m, float v) { return Float.isNaN(v) ? "-" : m >= 4 ? String.format(Locale.ROOT, "%.1f", v) + METRICS[m].unit : Math.round(v) + METRICS[m].unit; }

	private static long week(long t) { Calendar c = Calendar.getInstance(Locale.GERMANY); c.setTimeInMillis(t); c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY); c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0); return c.getTimeInMillis(); }

	static int progress(FightsView v, DrawContext ctx, int x, int y, int w, int top) {
		List<JsonObject> all = new ArrayList<>();
		for (JsonObject o : Fights.LIST) if (Fights.counts(o) || withBot && Wire.bool(o, "bot") && !Wire.bool(o, "imp")) all.add(o);
		v.btn(ctx, x + w - 112, y, 112, 15, withBot ? "Training counts" : "Real fights only", null, withBot ? Theme.ACC : 0, () -> withBot = !withBot);
		ctx.drawText(v.tr, all.size() + (all.size() == 1 ? " fight" : " fights"), x, y + 4, Theme.MUT, false);
		y += 20;
		if (all.size() < 2) { v.empty(ctx, "minecraft:spyglass", "Not enough fights yet", "After two fights your numbers appear here, week by week, with the one thing worth working on."); return 100; }
		// the last ten against the ten before
		List<JsonObject> now = all.subList(0, Math.min(10, all.size())), before = all.size() > 10 ? all.subList(10, Math.min(20, all.size())) : List.of();
		int n = METRICS.length, cols = w >= 420 ? 6 : 3, cw = (w - 4 * (cols - 1)) / cols;
		for (int i = 0; i < n; i++) {
			int cx = x + i % cols * (cw + 4), cy = y + i / cols * 40, k = i;
			float a = value(i, now), b = value(i, before);
			boolean hot = v.my >= top && v.over(cx, cy, cw, 36);
			Theme.card(ctx, cx, cy, cx + cw, cy + 36, metric == i ? 1 : v.hover("pm" + i, hot));
			if (metric == i) ctx.fill(cx + 2, cy + 34, cx + cw - 2, cy + 35, Theme.ACC | 0xFF000000);
			v.center(ctx, v.tr.trimToWidth(METRICS[i].name, cw - 4), cx + cw / 2, cy + 5, Theme.MUT);
			v.center(ctx, show(i, a), cx + cw / 2, cy + 15, 0xFFFFFFFF);
			if (!Float.isNaN(a) && !Float.isNaN(b)) { float d = a - b; String t = (d >= 0 ? "▲ " : "▼ ") + show(i, Math.abs(d)); v.center(ctx, t, cx + cw / 2, cy + 25, Math.abs(d) < 0.05f ? Theme.DIM : d > 0 ? GOOD : BAD); }
			v.area(cx, cy, cw, 36, () -> metric = k);
		}
		y += (n + cols - 1) / cols * 40 + 4;
		// week by week
		int gh = 84;
		Theme.card(ctx, x, y, x + w, y + gh + 30, 0);
		ctx.drawText(v.tr, METRICS[metric].name + ", week by week", x + 8, y + 6, Theme.ACC, false);
		long w0 = week(System.currentTimeMillis());
		int weeks = 8, bw = (w - 24) / weeks;
		float[] val = new float[weeks];
		float max = metric < 4 ? 100 : 1;
		int[] cnt = new int[weeks];
		for (int i = 0; i < weeks; i++) {
			Calendar c = Calendar.getInstance();
			c.setTimeInMillis(w0);
			c.add(Calendar.DAY_OF_MONTH, -7 * (weeks - 1 - i));
			long from = c.getTimeInMillis();
			c.add(Calendar.DAY_OF_MONTH, 7);
			List<JsonObject> l = new ArrayList<>();
			for (JsonObject o : all) { long s = Wire.lng(o, "start", 0); if (s >= from && s < c.getTimeInMillis()) l.add(o); }
			cnt[i] = l.size();
			val[i] = value(metric, l);
			if (!Float.isNaN(val[i])) max = Math.max(max, val[i]);
		}
		for (int i = 0; i < weeks; i++) {
			int bx = x + 12 + i * bw, base = y + 22 + gh - 14;
			String label = i == weeks - 1 ? "now" : new java.text.SimpleDateFormat("d MMM", Locale.ENGLISH).format(new java.util.Date(w0 - 7L * 86_400_000 * (weeks - 1 - i) + 7_200_000));
			v.center(ctx, v.tr.trimToWidth(label, bw), bx + bw / 2, base + 5, Theme.DIM);
			ctx.fill(bx + 3, base, bx + bw - 3, base + 1, 0x30FFFFFF);
			if (Float.isNaN(val[i])) continue;
			int h = Math.max(1, Math.round((gh - 28) * val[i] / max));
			ctx.fillGradient(bx + 5, base - h, bx + bw - 5, base, Theme.ACC | 0xFF000000, Theme.acc(0x70));
			v.center(ctx, show(metric, val[i]), bx + bw / 2, base - h - 10, 0xFFFFFFFF);
			if (v.over(bx, y + 18, bw, gh)) ctx.drawTooltip(v.tr, net.minecraft.text.Text.literal(cnt[i] + (cnt[i] == 1 ? " fight" : " fights")), v.mx, v.my);
		}
		y += gh + 35;
		// one thing
		String[] tip = advice(now);
		int th = Math.max(34, v.tr.wrapLines(net.minecraft.text.Text.literal(tip[1]), w - 130).size() * 10 + 24);
		Theme.card(ctx, x, y, x + w, y + th, 0);
		ctx.fill(x + 1, y + 1, x + 4, y + th - 1, GOLD);
		View.item(ctx, View.item(tip[2]), x + 10, y + 8, 18);
		ctx.drawText(v.tr, "Work on this next: " + tip[0], x + 34, y + 7, 0xFFFFFFFF, false);
		v.para(ctx, tip[1], x + 34, y + 19, w - 130, Theme.MUT, 4);
		int st = Integer.parseInt(tip[3]);
		v.btn(ctx, x + w - 86, y + th / 2 - 9, 80, 18, "Practise it", null, Theme.ACC, () -> { Config.get().trainStyle = st; Config.save(); v.page(4); });
		y += th;
		return y - top + Math.round(v.scroll);
	}

	/** {what, why, icon, training style}: whatever costs the most right now. */
	private static String[] advice(List<JsonObject> l) {
		int lost = 0, totems = 0, apples = 0, low = 0;
		for (JsonObject o : l) { if (Wire.num(o, "res", 0) == Fight.LOST) { lost++; if (Wire.num(o, "wt", 0) > 0) totems++; if (Wire.num(o, "wg", 0) >= 3) apples++; } if (Wire.num(o, "low", 0) > 4000) low++; }
		float acc = value(1, l), crit = value(2, l), charge = value(3, l), combo = value(4, l);
		if (totems >= 2) return new String[]{"totems", "In " + totems + " of your last " + l.size() + " fights you died with a totem still in your inventory. Practise putting a new one in your off hand right after a pop.", "minecraft:totem_of_undying", "3"};
		if (charge > 0 && charge < 82) return new String[]{"timing", "Your hits are " + Math.round(charge) + "% charged on average. A full swing does much more damage than two quick ones.", "minecraft:clock", "0"};
		if (acc > 0 && acc < 50) return new String[]{"aim", "Only " + Math.round(acc) + "% of your swings hit. Keep the crosshair on the chest and swing when they're in reach.", "minecraft:target", "0"};
		if (!Float.isNaN(crit) && crit < 25) return new String[]{"crits", Math.round(crit) + "% of your hits are crits. Jump just before you hit and land the blow while falling: half more damage.", "minecraft:rabbit_foot", "0"};
		if (low >= 3 || apples >= 2) return new String[]{"eating in time", "You often stay low for long or die with apples left. Back off and eat at 5 hearts, not at 2.", "minecraft:golden_apple", "1"};
		if (combo > 0 && combo < 4) return new String[]{"combos", "Your best combo is " + String.format(Locale.ROOT, "%.1f", combo) + " hits on average. Let go of W for a moment after each hit, then sprint in again.", "minecraft:blaze_powder", "0"};
		return new String[]{"stronger opponents", "Nothing stands out as weak. Turn the bot up one level.", "minecraft:nether_star", "2"};
	}

	// ------------------------------------------------------------------ training

	static int training(FightsView v, DrawContext ctx, int x, int y, int w, int top) {
		Config c = Config.get();
		int y0 = y;
		boolean in = Training.inside();
		int cols = Style.values().length, cw = (w - 4 * (cols - 1)) / cols;
		for (Style s : Style.values()) {
			int cx = x + s.ordinal() * (cw + 4);
			boolean on = c.trainStyle == s.ordinal(), hot = v.my >= top && v.over(cx, y, cw, 46);
			Theme.card(ctx, cx, y, cx + cw, y + 46, on ? 1 : v.hover("tr" + s, hot));
			if (on) ctx.fill(cx + 2, y + 44, cx + cw - 2, y + 45, Theme.ACC | 0xFF000000);
			View.item(ctx, View.item(s.icon), cx + cw / 2f - 12, y + 5, 24);
			v.center(ctx, v.tr.trimToWidth(s.name, cw - 2), cx + cw / 2, y + 33, on ? 0xFFFFFFFF : Theme.MUT);
			v.area(cx, y, cw, 46, () -> { c.trainStyle = s.ordinal(); Config.save(); });
		}
		y += 51;
		Style st = Training.style();
		y += v.para(ctx, st.about, x, y, w, Theme.TXT, 3) + 6;
		boolean away = v.mc.world != null && !in;
		v.btn(ctx, x, y, Math.min(190, w / 2), 22, in ? "Start again" : "Enter the training room", "minecraft:iron_sword", Theme.ACC, () -> {
			if (in) { Training.again(); v.mc.setScreen(null); }
			else if (away) v.s.confirm("Leave this world?", "The training room is its own world. You'll be disconnected from here.", () -> Training.open(null));
			else Training.open(null);
		});
		int[] r = c.trainScore.getOrDefault(c.trainStyle + "|" + (c.trainLevel == 0 ? "auto" : c.trainLevel), new int[2]);
		v.text(ctx, r[0] + " won, " + r[1] + " lost at this level", x + Math.min(190, w / 2) + 10, y + 7, w - Math.min(190, w / 2) - 10, Theme.MUT);
		y += 30;
		// how good
		String[] lv = new String[Training.LEVELS.length + 1];
		lv[0] = "Auto";
		System.arraycopy(Training.LEVELS, 0, lv, 1, lv.length - 1);
		y = choice(v, ctx, "Level", x, y, w, lv, c.trainLevel, k -> c.trainLevel = k);
		y += v.para(ctx, switch (c.trainLevel) { case 0 -> "Gets harder when you win and easier when you lose."; case 1 -> "First day with a sword: slow, misses most swings, forgets things."; case 2 -> "Knows a trick or two, but reacts late and hits only up close."; case 3 -> "A solid player: strafes, times its swings, uses most techs now and then."; case 4 -> "Few mistakes, quick hands, all techs."; default -> "Hardly human. For fun."; }, x + 64, y, w - 64, Theme.DIM, 2) + 5;
		// who
		ctx.drawText(v.tr, "Opponent", x, y + 8, Theme.ACC, true);
		int fx = x + 64, fs = 25, per = Math.max(1, (w - 64) / (fs + 3)), n = dev.luca.deflink.pvp.train.Cast.values().length + 1;
		for (int i = 0; i < n; i++) {
			int k = i, cx = fx + i % per * (fs + 3), cy = y + i / per * (fs + 3);
			boolean on = c.trainBot == i, hot = v.my >= top && v.over(cx, cy, fs, fs);
			Theme.card(ctx, cx, cy, cx + fs, cy + fs, on ? 1 : v.hover("tb" + i, hot));
			if (i == 0) v.center(ctx, "?", cx + fs / 2 + 1, cy + 9, 0xFFFFFFFF);
			else face(ctx, dev.luca.deflink.pvp.train.Cast.values()[i - 1], cx + 4, cy + 4, fs - 8);
			if (on) ctx.fill(cx + 2, cy + fs - 2, cx + fs - 2, cy + fs - 1, Theme.ACC | 0xFF000000);
			v.area(cx, cy, fs, fs, () -> { c.trainBot = k; Config.save(); });
		}
		y += (n + per - 1) / per * (fs + 3) + 2;
		var who = c.trainBot == 0 ? null : dev.luca.deflink.pvp.train.Cast.values()[Math.min(n - 1, c.trainBot) - 1];
		y += v.para(ctx, who == null ? "Somebody else every round." : who.name + ", " + who.play.name.toLowerCase(Locale.ROOT) + ". " + who.about, fx, y, w - 64, who == null ? Theme.DIM : Theme.TXT, 2) + 5;
		String[] pl = new String[dev.luca.deflink.pvp.train.Play.values().length + 1];
		pl[0] = "Its own";
		for (var p : dev.luca.deflink.pvp.train.Play.values()) pl[p.ordinal() + 1] = p.name;
		y = choice(v, ctx, "Playstyle", x, y, w, pl, c.trainPlay, k -> c.trainPlay = k);
		if (c.trainPlay > 0) y += v.para(ctx, dev.luca.deflink.pvp.train.Play.values()[Math.min(5, c.trainPlay) - 1].about, fx, y, w - 64, Theme.DIM, 2) + 5;
		// one trick only
		ctx.drawText(v.tr, "Practise", x, y + 4, Theme.ACC, true);
		var techs = dev.luca.deflink.pvp.train.Tech.of(st);
		var only = dev.luca.deflink.pvp.train.Tech.named(c.trainTech);
		if (only != null && only.style != st) only = null;
		int tx = fx, ty = y;
		for (int i = 0; i <= techs.size(); i++) {
			var t = i == 0 ? null : techs.get(i - 1);
			String name = t == null ? "Everything" : t.name;
			int bw = v.tr.getWidth(name) + 14;
			if (tx + bw > x + w && tx > fx) { tx = fx; ty += 19; }
			v.btn(ctx, tx, ty, bw, 16, name, null, only == t ? Theme.ACC : 0, () -> { c.trainTech = t == null ? "" : t.name(); Config.save(); });
			tx += bw + 3;
		}
		y = ty + 20;
		if (only != null) {
			y += v.para(ctx, "The bot does only this: " + only.does, fx, y, w - 64, Theme.TXT, 3) + 2;
			y += v.para(ctx, "Against it: " + only.beat, fx, y, w - 64, GOOD, 3) + 5;
		} else y += 2;
		y = choice(v, ctx, "Speed", x, y, w, new String[]{"Normal", "75%", "50%"}, c.trainSpeed == 100 ? 0 : c.trainSpeed == 75 ? 1 : 2, k -> c.trainSpeed = k == 0 ? 100 : k == 1 ? 75 : 50);
		y = choice(v, ctx, "Bot's ping", x, y, w, new String[]{"None", "50 ms", "100 ms", "150 ms"}, Math.max(0, Math.min(3, c.trainPing / 50)), k -> c.trainPing = k * 50);
		y = choice(v, ctx, "Armour", x, y, w, Training.GEAR, c.trainGear, k -> c.trainGear = k);
		y = choice(v, ctx, "Bot fights", x, y, w, new String[]{"Yes", "No, a moving dummy"}, c.trainDummy ? 1 : 0, k -> c.trainDummy = k == 1);
		y = choice(v, ctx, "After it", x, y, w, new String[]{"Show the result", "Next round by itself"}, c.trainAuto ? 1 : 0, k -> c.trainAuto = k == 1);
		y += 4;
		y += v.para(ctx, "Changes count from the next round; a new style or arena from \"Start again\". It is a separate world called \"" + Training.WORLD + "\", so nothing you own is at risk. Your hotbar order is kept between rounds.", x, y, w, Theme.DIM, 4);
		return y - y0;
	}

	/** A line of choices with its name in front. Returns where the next line goes. */
	private static int choice(FightsView v, DrawContext ctx, String name, int x, int y, int w, String[] what, int now, java.util.function.IntConsumer set) {
		ctx.drawText(v.tr, name, x, y + 4, Theme.ACC, true);
		int tx = x + 64;
		for (int i = 0; i < what.length; i++) {
			int k = i, bw = Math.max(44, v.tr.getWidth(what[i]) + 14);
			if (tx + bw > x + w && tx > x + 64) { tx = x + 64; y += 19; }
			v.btn(ctx, tx, y, bw, 16, what[i], null, now == i ? Theme.ACC : 0, () -> { set.accept(k); Config.save(); });
			tx += bw + 3;
		}
		return y + 20;
	}

	/** The face of a bot. */
	static void face(DrawContext ctx, dev.luca.deflink.pvp.train.Cast c, int x, int y, int size) {
		net.minecraft.client.gui.PlayerSkinDrawer.draw(ctx, dev.luca.deflink.pvp.BotSkins.of(c), x, y, size);
	}

	// ------------------------------------------------------------------ sounds, combo, music

	static int effects(FightsView v, DrawContext ctx, int x, int y, int w, int top) {
		Config c = Config.get();
		int y0 = y;
		ctx.drawText(v.tr, "Combo counter", x, y + 4, Theme.ACC, true);
		v.btn(ctx, x + w - 60, y, 60, 16, c.comboCounter ? "On" : "Off", null, c.comboCounter ? Theme.ACC : 0, () -> { c.comboCounter = !c.comboCounter; Config.save(); });
		v.text(ctx, "Hits in a row next to your crosshair. The sound climbs with it.", x, y + 15, w - 70, Theme.DIM);
		y += 32;
		ctx.drawText(v.tr, "Hit sounds", x, y + 4, Theme.ACC, true);
		y += 15;
		int n = PvpFx.PACKS.length, bw = (w - 3 * (n - 1)) / n;
		String pack = PvpFx.pack();
		for (int i = 0; i < n; i++) { Object[] p = PvpFx.PACKS[i]; v.btn(ctx, x + i * (bw + 3), y, bw, 16, (String) p[0], null, pack.equals(p[0]) ? Theme.ACC : 0, () -> { PvpFx.usePack(p); PvpFx.play("hit", 1); }); }
		y += 21;
		for (String[] e : PvpFx.EVENTS) {
			String s = c.hitSounds.getOrDefault(e[0], "");
			Theme.card(ctx, x, y, x + w, y + 20, 0);
			View.item(ctx, View.item(e[2]), x + 4, y + 3, 14);
			v.text(ctx, e[1], x + 22, y + 6, 100, Theme.TXT);
			String now = s.isEmpty() ? "nothing" : s.startsWith("file:") ? s.substring(5 + e[0].length() + 1) : Warnings.soundName(s);
			v.text(ctx, now, x + 124, y + 6, w - 124 - 152, s.isEmpty() ? Theme.DIM : GOOD);
			int bx = x + w - 148;
			v.btn(ctx, bx, y + 2, 18, 16, "▶", null, 0, s.isEmpty() ? null : () -> PvpFx.play(e[0], 1));
			v.btn(ctx, bx + 21, y + 2, 50, 16, "Pick", null, 0, () -> v.mc.setScreen(new SoundPickerScreen(v.s, s, id -> { c.hitSounds.put(e[0], id); Config.save(); })));
			v.btn(ctx, bx + 74, y + 2, 40, 16, "File", null, 0, () -> CustomSounds.choose("Pick a sound", "*.ogg *.wav", p -> { if (p != null) sound(e[0], p); }));
			v.btn(ctx, bx + 117, y + 2, 28, 16, "Off", null, 0, s.isEmpty() ? null : () -> { c.hitSounds.put(e[0], ""); Config.save(); });
			y += 22;
		}
		y = volume(v, ctx, x, y, w, "Volume", c.hitVolume, q -> c.hitVolume = q) + 8;
		ctx.drawText(v.tr, "Fight music", x, y + 4, Theme.ACC, true);
		v.btn(ctx, x + w - 60, y, 60, 16, c.fightMusic ? "On" : "Off", null, c.fightMusic ? Theme.ACC : 0, () -> { c.fightMusic = !c.fightMusic; Config.save(); });
		v.btn(ctx, x + w - 123, y, 60, 16, "Add song", null, 0, () -> CustomSounds.choose("Pick a song", "*.mp3 *.ogg *.wav", p -> { if (p != null) song(p); }));
		v.btn(ctx, x + w - 186, y, 60, 16, PvpFx.testing() ? "Stop" : "Test", null, 0, c.fightSongs.isEmpty() ? null : PvpFx::test);
		v.text(ctx, "Starts when a fight does and fades out after it. Only you hear it.", x, y + 18, w, Theme.DIM);
		y += 31;
		if (c.fightSongs.isEmpty()) { v.text(ctx, "No songs yet. Add an MP3, or drop files on this page. With several it picks one each time.", x, y, w, Theme.MUT); y += 14; }
		for (int i = 0; i < c.fightSongs.size(); i++) {
			String s = c.fightSongs.get(i);
			Theme.card(ctx, x, y, x + w, y + 18, 0);
			v.text(ctx, (s.equals(PvpFx.playing()) ? "♪ " : "") + s, x + 8, y + 5, w - 36, s.equals(PvpFx.playing()) ? GOOD : Theme.TXT);
			v.btn(ctx, x + w - 19, y + 2, 14, 14, "×", null, 0, () -> { c.fightSongs.remove(s); Config.save(); try { Files.deleteIfExists(CustomSounds.songsDir().resolve(s)); } catch (Exception ignored) {} });
			y += 20;
		}
		y = volume(v, ctx, x, y + 2, w, "Music volume", c.fightMusicVolume, q -> c.fightMusicVolume = q);
		return y - y0;
	}

	private static int volume(FightsView v, DrawContext ctx, int x, int y, int w, String label, float now, java.util.function.Consumer<Float> set) {
		ctx.drawText(v.tr, label, x, y + 4, Theme.MUT, false);
		String t = Math.round(now * 100) + "%";
		v.btn(ctx, x + 84, y, 18, 15, "-", null, 0, now <= 0.01f ? null : () -> { set.accept(Math.max(0, Math.round(now * 10 - 1) / 10f)); Config.save(); });
		Theme.bar(ctx, x + 106, y + 4, 90, 7, now, Theme.ACC | 0xFF000000);
		v.btn(ctx, x + 200, y, 18, 15, "+", null, 0, now >= 1 ? null : () -> { set.accept(Math.min(1, Math.round(now * 10 + 1) / 10f)); Config.save(); });
		ctx.drawText(v.tr, t, x + 224, y + 4, Theme.TXT, false);
		return y + 18;
	}

	private static String clean(Path p) { return p.getFileName().toString().replaceAll("[^\\p{L}\\p{N}._ ()-]", ""); }

	private static void sound(String event, Path p) {
		String n = event + "_" + clean(p);
		try {
			if (Files.size(p) > 8_000_000) throw new IllegalArgumentException();
			Files.createDirectories(CustomSounds.soundsDir());
			Files.copy(p, CustomSounds.soundsDir().resolve(n), StandardCopyOption.REPLACE_EXISTING);
			String before = Config.get().hitSounds.getOrDefault(event, "");
			Config.get().hitSounds.put(event, "file:" + n);
			if (!CustomSounds.playFile(n, 0.5f, 1)) { Config.get().hitSounds.put(event, before); View.ts().notice("That file can't be played. Use .ogg or 16-bit .wav"); }
			Config.save();
		} catch (Exception e) { View.ts().notice("That file couldn't be copied"); }
	}

	static void song(Path p) {
		String n = clean(p);
		if (!n.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|ogg|wav)")) { View.ts().notice("Songs can be MP3, OGG or WAV"); return; }
		try {
			if (Files.size(p) > 60_000_000) { View.ts().notice("That file is too big"); return; }
			Files.createDirectories(CustomSounds.songsDir());
			Files.copy(p, CustomSounds.songsDir().resolve(n), StandardCopyOption.REPLACE_EXISTING);
			if (!Config.get().fightSongs.contains(n)) Config.get().fightSongs.add(n);
			Config.save();
			View.ts().notice("Added " + n);
		} catch (Exception e) { View.ts().notice("That file couldn't be copied"); }
	}
}
