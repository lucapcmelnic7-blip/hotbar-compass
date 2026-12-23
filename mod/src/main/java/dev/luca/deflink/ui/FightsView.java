package dev.luca.deflink.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.pvp.Enemies;
import dev.luca.deflink.pvp.Fight;
import dev.luca.deflink.pvp.Fights;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.MateState;
import dev.luca.deflink.team.TeamActions;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** PvP: every fight with a full recap and a replay seen from above, and notes on the players you meet. */
public final class FightsView extends View {
	private static final int GOOD = 0xFF6FE08A, BAD = 0xFFFF6B5E, GOLD = 0xFFFFD24A, ALLY = 0xFF6FB8FF;

	/** 0 my fights, 1 the team's, 2 player notes. */
	private static int page;
	private static String fight = "", player = "";
	private static int rival = -1;
	/** The replay: where it is, and whether it runs. */
	private static float at;
	private static boolean playing;
	private static int speed = 1;
	private static long lastFrame;
	private static boolean dragging;

	private TextFieldWidget field;
	/** How many rows the page buttons take. */
	private static int row = 1;
	private int top() { return y + 5 + row * 18; }
	void page(int p) { go(() -> page = p); }

	/** Straight to the 3D replay at a moment (or the recap if that can't be shown). */
	void watch(String id, int from) {
		Fight f = Fights.get(id);
		if (f == null) { ts().notice("Loading the fight, click again"); return; }
		if (f == Fights.BROKEN) { ts().notice("That fight was deleted"); return; }
		if (f.scene != null) mc.setScreen(new ReplayScreen(s, f, from));
		else go(() -> { show(id); page = 3; at = Math.max(0, from); });
	}

	/** Files dropped on the page: fights, or songs on the effects page. */
	void dropped(List<java.nio.file.Path> l) {
		for (java.nio.file.Path p : l) {
			if (p.getFileName().toString().endsWith(Fights.EXT)) Fights.importFile(p, id -> { if (id != null) go(() -> show(id)); });
			else if (page == 6) PvpPages.song(p);
		}
	}

	private void importFight() { dev.luca.deflink.sound.CustomSounds.choose("Open a Deflink fight", "*" + Fights.EXT, p -> { if (p != null) Fights.importFile(p, id -> { if (id != null) go(() -> show(id)); }); }); }


	static void show(String id) { fight = id; page = 0; player = ""; rival = -1; at = 0; playing = false; }
	/** One of the pages, from the search. */
	static void open(int p) { page = p; fight = ""; player = ""; }
	static void showPlayer(String name) { page = 2; player = name; fight = ""; }

	/** The newest fight, from the key or the death screen. */
	public static void openLast() {
		if (Fights.LIST.isEmpty()) dev.luca.deflink.team.TeamStore.get().notice("No fights recorded yet");
		else show(Wire.str(Fights.LIST.get(0), "id", ""));
		page = 0;
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.setScreen(DeflinkScreen.open(true, DeflinkScreen.Tab.PVP));
	}

	/** Screenshot test. share = how far the replay is (0..1). */
	public static void test(int p, String id, String name, float share, int scrolled) {
		page = p; fight = id; player = name; rival = -1; playing = false;
		at = id.isEmpty() ? 0 : share * Fights.get(id).len;
		MinecraftClient.getInstance().setScreen(null);
		DeflinkScreen d = DeflinkScreen.open(true, DeflinkScreen.Tab.PVP);
		MinecraftClient.getInstance().setScreen(d);
		DeflinkScreen.scrollView(scrolled);
	}

	@Override void opened() { scroll = scrollTo = 0; }

	@Override
	void init() {
		field = null;
		if (!fight.isEmpty()) return;
		if (page != 2) return;
		if (player.isEmpty()) {
			field = s.field(x, top() + 1, w - 74, "", "Add a player by name");
			field.setMaxLength(32);
		} else {
			field = s.field(x, y + h - 18, w - 160, "", w > 420 ? "Write a note, e.g.  always runs to the nether roof" : "Write a note");
			field.setMaxLength(140);
		}
	}

	private void go(Runnable r) { r.run(); scroll = scrollTo = 0; s.reopen(); }

	@Override
	boolean key(KeyInput k) {
		if (field != null && field.isFocused()) {
			if (k.key() == GLFW.GLFW_KEY_ENTER || k.key() == GLFW.GLFW_KEY_KP_ENTER) { enter(); return true; }
			return false;
		}
		if (!fight.isEmpty()) {
			Fight f = Fights.get(fight);
			if (f == null || f == Fights.BROKEN) return false;
			if (k.key() == GLFW.GLFW_KEY_SPACE) { toggle(f); return true; }
			if (k.key() == GLFW.GLFW_KEY_LEFT) { at = Math.max(0, at - 1000); return true; }
			if (k.key() == GLFW.GLFW_KEY_RIGHT) { at = Math.min(f.len, at + 1000); return true; }
		}
		return false;
	}

	private void enter() {
		String t = field.getText().strip();
		if (t.isEmpty()) return;
		if (player.isEmpty()) {
			if (!t.matches("[\\w.*]{1,32}")) { ts().notice("That's not a player name"); return; }
			JsonObject o = Enemies.open(t, uuidOf(t));
			Enemies.changed(o);
			go(() -> player = Wire.str(o, "name", t));
		} else { Enemies.note(Enemies.open(player, ""), t); field.setText(""); }
	}

	private String uuidOf(String name) {
		var e = mc.getNetworkHandler() == null ? null : mc.getNetworkHandler().getPlayerListEntry(name);
		if (e != null) return e.getProfile().id().toString().replace("-", "");
		for (JsonObject o : Fights.LIST) for (JsonElement p : o.getAsJsonArray("who")) if (Wire.str(p.getAsJsonObject(), "n", "").equalsIgnoreCase(name)) return Wire.str(p.getAsJsonObject(), "u", "");
		return "";
	}

	@Override
	void draw(DrawContext ctx) {
		if (!fight.isEmpty()) { detail(ctx); return; }
		if (page == 2 && !player.isEmpty()) { sheet(ctx); return; }
		boolean team = TeamActions.inTeam() || DeflinkScreen.previewTeam;
		Object[][] t = {{"Fights", 0}, {"Highlights", 3}, {"Progress", 5}, {"Training", 4}, {"Players", 2}, {"Effects", 6}, {"Team", 1}};
		int n = team ? 7 : 6;
		row = w / n < 52 ? 2 : 1;
		int per = row == 2 ? (n + 1) / 2 : n, bw = (w - 3 * (per - 1)) / per;
		for (int i = 0; i < n; i++) { int q = (Integer) t[i][1]; btn(ctx, x + i % per * (bw + 3), y + i / per * 18, bw, 17, (String) t[i][0], null, page == q ? Theme.ACC : 0, () -> go(() -> page = q)); }
		if (page <= 2) { if (page == 2) notes(ctx); else list(ctx, page == 1); return; }
		int top = top(), view = y + h - top, py = top - Math.round(scroll);
		ctx.enableScissor(x - 2, top, x + w + 2, y + h);
		int used = switch (page) { case 3 -> PvpPages.highlights(this, ctx, x, py, w, top); case 4 -> PvpPages.training(this, ctx, x, py, w, top); case 5 -> PvpPages.progress(this, ctx, x, py, w, top); default -> PvpPages.effects(this, ctx, x, py, w, top); };
		ctx.disableScissor();
		content = used + (h - view) + 4;
	}

	// ------------------------------------------------------------------ the list of fights

	private static int color(int res) { return res == Fight.WON ? GOOD : res == Fight.LOST ? BAD : GOLD; }
	private static String word(int res) { return res == Fight.WON ? "WON" : res == Fight.LOST ? "LOST" : res == Fight.TRADED ? "TRADE" : "OPEN"; }

	private void list(DrawContext ctx, boolean team) {
		List<JsonObject> l;
		if (team) { l = new ArrayList<>(); for (Docs.Doc d : Docs.of("fight")) { JsonObject o = d.d().deepCopy(); o.addProperty("id", d.id()); o.addProperty("from", d.name()); l.add(o); } }
		else l = Fights.LIST;
		int top = top();
		if (l.isEmpty()) {
			if (!team) btn(ctx, x + w / 2 - 50, y + h - 24, 100, 18, "Import a fight", null, 0, this::importFight);
			if (team) empty(ctx, "minecraft:iron_sword", "No shared fights", "Open one of your fights and press Share. Everyone in the team can then watch the replay.");
			else empty(ctx, "minecraft:iron_sword", "No fights yet", Config.get().fightRecaps ? "Fight another player and the recap appears here: every hit, totem and pearl, with a replay from above." : "Recording fights is turned off in Settings › HUD layout.");
			return;
		}
		if (!team) {
			int won = 0, lost = 0; double dealt = 0, taken = 0;
			int real = 0;
			for (JsonObject o : l) { if (!Fights.counts(o)) continue; real++; int r = Wire.num(o, "res", 0); if (r == Fight.WON) won++; if (r == Fight.LOST) lost++; dealt += Wire.dbl(o, "dealt", 0); taken += Wire.dbl(o, "taken", 0); }
			String[][] c = {{String.valueOf(real), "fights"}, {won + " / " + lost, "won / lost"}, {won + lost == 0 ? "-" : Math.round(100f * won / (won + lost)) + "%", "win rate"}, {String.valueOf(Math.round(dealt / 2)), "♥ dealt"}, {String.valueOf(Math.round(taken / 2)), "♥ lost"}};
			int cw = (w - 4 * 4) / 5;
			for (int i = 0; i < 5; i++) {
				int cx = x + i * (cw + 4);
				Theme.card(ctx, cx, top, cx + cw, top + 28, 0);
				center(ctx, c[i][0], cx + cw / 2, top + 6, i == 1 ? won >= lost ? GOOD : BAD : TXT);
				center(ctx, tr.trimToWidth(c[i][1], cw - 4), cx + cw / 2, top + 17, DIM);
			}
			top += 33;
			btn(ctx, x, top, 84, 16, "Import a fight", null, 0, this::importFight);
			boolean bots = Config.get().showBotFights;
			btn(ctx, x + w - 110, top, 110, 16, bots ? "With training" : "Without training", null, bots ? Theme.ACC : 0, () -> { Config.get().showBotFights = !bots; Config.save(); });
			if (!bots) l = l.stream().filter(o -> !Wire.bool(o, "bot")).toList();
			top += 20;
		}
		int view = y + h - top, ry = top - Math.round(scroll);
		ctx.enableScissor(x - 2, top, x + w + 2, y + h);
		for (JsonObject o : l) {
			if (ry + 34 > top && ry < y + h) row(ctx, o, ry, top);
			ry += 37;
		}
		ctx.disableScissor();
		content = ry + Math.round(scroll) - top + (h - view);
	}

	private void row(DrawContext ctx, JsonObject o, int ry, int top) {
		String id = Wire.str(o, "id", "");
		boolean hot = my >= top && over(x, ry, w, 34);
		int res = Wire.num(o, "res", 0), col = color(res);
		Theme.card(ctx, x, ry, x + w, ry + 34, hover("f" + id, hot));
		ctx.fill(x + 1, ry + 1, x + 4, ry + 33, col);
		int hx = x + 9, n = 0;
		if (o.has("who")) for (JsonElement e : o.getAsJsonArray("who")) {
			JsonObject p = e.getAsJsonObject();
			if (Wire.num(p, "s", 0) != Fight.ENEMY || n >= 3) continue;
			head(ctx, Wire.str(p, "u", ""), hx, ry + 8, 18);
			if (Wire.bool(p, "d")) ctx.fill(hx, ry + 8, hx + 18, ry + 26, 0x90300000);
			hx += 20; n++;
		}
		hx += 4;
		int bars = Math.min(120, w / 3), bx = x + w - bars - 8;
		int hls = 0;
		if (o.has("hl")) for (JsonElement e : o.getAsJsonArray("hl")) { if (hls > 2) break; item(ctx, item(dev.luca.deflink.pvp.Highlights.kind(Wire.str(e.getAsJsonObject(), "id", "")).icon()), bx - 18 - hls * 13, ry + 4, 12); hls++; }
		text(ctx, Wire.str(o, "title", ""), hx, ry + 6, bx - hx - 8 - hls * 13, TXT);
		String from = Wire.str(o, "from", "");
		if (Wire.bool(o, "bot")) from = "training";
		text(ctx, word(res), hx, ry + 19, 60, col);
		int wx = hx + tr.getWidth(word(res)) + 6;
		if (Wire.bool(o, "imp")) from = "imported";
		text(ctx, (from.isEmpty() ? "" : (from.equals("imported") || from.equals("training") ? from : "by " + from) + "  ·  ") + Fight.clock(Wire.num(o, "len", 0)) + "  ·  " + ago(Wire.lng(o, "start", 0)) + (Wire.str(o, "srv", "").isEmpty() ? "" : "  ·  " + Wire.str(o, "srv", "")), wx, ry + 19, bx - wx - 8, DIM);
		float d = (float) Wire.dbl(o, "dealt", 0), t = (float) Wire.dbl(o, "taken", 0);
		boolean hits = d <= 0 && Wire.num(o, "hits", 0) > 0;
		if (hits) { d = Wire.num(o, "hits", 0); t = Wire.num(o, "hurt", 0); }
		float max = Math.max(1, Math.max(d, t));
		Theme.bar(ctx, bx, ry + 6, bars, 9, d / max, GOOD);
		Theme.bar(ctx, bx, ry + 19, bars, 9, t / max, BAD);
		text(ctx, hits ? Math.round(d) + " hits" : Fight.hearts(d) + " dealt", bx + 4, ry + 7, bars - 6, 0xFFFFFFFF);
		text(ctx, hits ? Math.round(t) + " hits taken" : Fight.hearts(t) + " lost", bx + 4, ry + 20, bars - 6, 0xFFFFFFFF);
		if (ry >= top - 20) area(x, Math.max(top, ry), w, Math.min(34, ry + 34 - top), () -> go(() -> { int was = page; show(id); page = was; }));
	}

	// ------------------------------------------------------------------ one fight

	private void toggle(Fight f) { if (at >= f.len) at = 0; playing = !playing; lastFrame = System.currentTimeMillis(); }

	private void detail(DrawContext ctx) {
		btn(ctx, x, y, 44, 18, "‹ Back", null, 0, () -> go(() -> fight = ""));
		Fight f = Fights.get(fight);
		if (f == null) { center(ctx, "Loading...", x + w / 2, y + h / 2, MUT); return; }
		if (f == Fights.BROKEN || f.who.isEmpty()) { empty(ctx, "minecraft:barrier", "This fight isn't here", "Its file is gone, or the teammate's host doesn't have it any more."); return; }
		boolean mine = false;
		for (JsonObject o : Fights.LIST) if (Wire.str(o, "id", "").equals(f.id)) mine = true;
		if (rival < 0 || rival >= f.who.size() || f.who.get(rival).side != Fight.ENEMY) rival = Math.max(0, f.mainEnemy());
		// run the replay
		long now = System.currentTimeMillis();
		if (playing) { at += (now - lastFrame) * speed; if (at >= f.len) { at = f.len; playing = false; } }
		lastFrame = now;
		int bx = x + w;
		if (mine) {
			btn(ctx, bx -= 44, y, 44, 18, "Delete", null, 0, () -> s.confirm("Delete this fight?", f.title(), () -> { Fights.delete(f.id); fight = ""; }));
			if (TeamActions.inTeam()) btn(ctx, bx -= 45, y, 42, 18, Docs.get("fight", f.id) != null ? "Shared" : "Share", null, 0, Docs.get("fight", f.id) != null ? null : () -> Fights.share(f));
		} else if (Docs.get("fight", f.id) != null && Docs.mayRemove("fight", Docs.get("fight", f.id))) btn(ctx, bx -= 54, y, 54, 18, "Unshare", null, 0, () -> { Docs.remove("fight", f.id); go(() -> fight = ""); });
		btn(ctx, bx -= 45, y, 42, 18, "Export", null, 0, () -> Fights.export(f));
		if (f.scene != null) btn(ctx, bx -= 65, y, 62, 18, "Watch 3D", null, Theme.ACC, () -> { playing = false; mc.setScreen(new ReplayScreen(s, f, at >= f.len ? 0 : (int) at)); });
		text(ctx, f.title(), x + 52, y + 1, bx - x - 56, color(f.result));
		text(ctx, (mine ? "" : "Seen by " + f.who.get(0).name + "  ·  ") + Fight.clock(f.len) + " long  ·  " + ago(f.start) + (f.server.isEmpty() ? "" : "  ·  " + f.server), x + 52, y + 11, bx - x - 56, DIM);

		int top = y + 23, view = y + h - top, yy = top - Math.round(scroll);
		ctx.enableScissor(x - 2, top, x + w + 2, y + h);
		boolean wide = w >= 470;
		int gap = 6, lw = wide ? (w - gap) * 56 / 100 : w, rw = wide ? w - gap - lw : w;
		int left = yy, right = yy;
		left += graph(ctx, f, x, left, lw) + gap;
		left += replay(ctx, f, x, left, lw) + gap;
		int rx = wide ? x + lw + gap : x;
		if (!wide) right = left;
		right += insights(ctx, f, rx, right, rw) + gap;
		right += duel(ctx, f, rx, right, rw) + gap;
		if (wide) { left += causes(ctx, f, x, left, lw) + gap; if (f.who.size() > 2) right += everyone(ctx, f, rx, right, rw) + gap; }
		else { right += causes(ctx, f, rx, right, rw) + gap; if (f.who.size() > 2) right += everyone(ctx, f, rx, right, rw) + gap; left = right; }
		ctx.disableScissor();
		content = Math.max(left, right) - yy + (h - view);
	}

	private int col(Fight f, int i) { return i == 0 ? GOOD : f.who.get(i).side == Fight.ALLY ? ALLY : i == rival ? BAD : 0xFFFFA05A; }

	private void title(DrawContext ctx, String icon, String t, int cx, int cy, int cw, int ch) {
		Theme.card(ctx, cx, cy, cx + cw, cy + ch, 0);
		item(ctx, item(icon), cx + 6, cy + 4, 12);
		ctx.drawText(tr, t, cx + 22, cy + 6, Theme.ACC, false);
		ctx.fill(cx + 6, cy + 18, cx + cw - 6, cy + 19, 0x18FFFFFF);
	}

	/** Health of both over time, with what happened, and the slider of the replay. */
	private int graph(DrawContext ctx, Fight f, int cx, int cy, int cw) {
		int gh = 62, ch = 22 + 12 + gh + 12 + 24;
		title(ctx, "minecraft:clock", "Health over time", cx, cy, cw, ch);
		int gx = cx + 24, gw = cw - 32, gy = cy + 34;
		Fight.Fighter en = f.who.get(rival);
		// legend
		String rn = en.name + (en.hp ? "" : " (health hidden)");
		int lx = cx + cw - 8 - tr.getWidth(rn);
		ctx.drawText(tr, rn, lx, cy + 6, BAD, false);
		lx -= tr.getWidth(f.who.get(0).name) + 10;
		if (lx > cx + 110) ctx.drawText(tr, f.who.get(0).name, lx, cy + 6, GOOD, false);
		float max = 20;
		for (int[] a : f.frames) for (int i : new int[]{0, rival}) if (1 + f.stride * i < a.length) max = Math.max(max, a[1 + f.stride * i] / 4f);
		max = Math.min(max, 60);
		ctx.fill(gx, gy, gx + gw, gy + gh, 0x60000000);
		for (int q = 0; q <= max; q += max > 30 ? 20 : 10) {
			int ly = gy + gh - Math.round(gh * q / max);
			ctx.fill(gx, ly, gx + gw, ly + 1, 0x18FFFFFF);
			right(ctx, String.valueOf(q / 2), gx - 4, Math.min(gy + gh - 7, Math.max(gy, ly - 3)), DIM);
		}
		int len = Math.max(1, f.len);
		for (int i : new int[]{rival, 0}) {
			int c = col(f, i), prev = -1;
			for (int px = 0; px < gw; px++) {
				float v = f.hpAt(i, (int) ((long) px * len / gw));
				if (v < 0) { prev = -1; continue; }
				int ly = gy + gh - 1 - Math.round((gh - 2) * Math.min(1, v / max)), a = prev < 0 ? ly : Math.min(prev, ly), b = prev < 0 ? ly : Math.max(prev, ly);
				ctx.fill(gx + px, ly + 1, gx + px + 1, gy + gh, c & 0xFFFFFF | (i == 0 ? 0x30 : 0x1C) << 24);
				ctx.fill(gx + px, a, gx + px + 1, b + 1, c);
				prev = ly;
			}
		}
		// mine above, theirs below
		int[] last = {-99, -99};
		for (Fight.Ev e : f.ev) {
			String ic = switch (e.k) { case 'p' -> "minecraft:totem_of_undying"; case 'e' -> e.s; case 'r' -> "minecraft:ender_pearl"; case 'd' -> "minecraft:skeleton_skull"; case 's' -> "minecraft:shield"; case 'o' -> "minecraft:splash_potion"; default -> null; };
			if (ic == null || e.a != 0 && e.a != rival) continue;
			int px = gx + (int) ((long) e.t * gw / len), r = e.a == 0 ? 0 : 1;
			if (e.k == 'p' || e.k == 'd') ctx.fill(px, gy, px + 1, gy + gh, (e.a == 0 ? 0x60FF6B5E : 0x606FE08A));
			if (px - last[r] < 7 && e.k != 'p' && e.k != 'd') continue;
			last[r] = px;
			int ix = Math.min(gx + gw - 5, px) - 5, iy = r == 0 ? gy - 12 : gy + gh + 1;
			item(ctx, item(ic), ix, iy, 10);
			if (over(ix, iy, 10, 10)) tip(ctx, f.who.get(e.a).name + ": " + words(f, e) + "  ·  " + Fight.clock(e.t));
		}
		// the slider
		int px = gx + Math.round(at / len * (gw - 1));
		ctx.fill(px, gy - 2, px + 1, gy + gh + 2, 0xFFFFFFFF);
		ctx.fill(px - 2, gy - 4, px + 3, gy - 1, 0xFFFFFFFF);
		boolean down = GLFW.glfwGetMouseButton(mc.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
		if (down && (dragging || over(gx - 3, gy, gw + 6, gh))) { dragging = true; playing = false; at = Math.max(0, Math.min(1, (mx - gx) / (float) gw)) * len; }
		if (!down) dragging = false;
		area(gx, gy, gw, gh, () -> {}); // the click belongs to the slider
		int by = gy + gh + 13;
		btn(ctx, gx, by, 44, 16, playing ? "Pause" : "Play", null, Theme.ACC, () -> toggle(f));
		btn(ctx, gx + 47, by, 26, 16, speed + "x", null, 0, () -> speed = speed == 1 ? 2 : speed == 2 ? 4 : 1);
		btn(ctx, gx + 76, by, 60, 16, "Next hit ›", null, 0, () -> { playing = false; for (Fight.Ev e : f.ev) if (e.k != 'm' && e.t > at + 20) { at = e.t; break; } });
		String t = Fight.clock((int) at) + " / " + Fight.clock(f.len);
		right(ctx, t, gx + gw, by + 4, MUT);
		return ch;
	}

	private void tip(DrawContext ctx, String t) { ctx.drawTooltip(tr, net.minecraft.text.Text.literal(t), mx, my); }

	/** One moment in words. */
	private static String words(Fight f, Fight.Ev e) {
		String it = Fight.label(e.s);
		return switch (e.k) {
			case 'p' -> "totem popped";
			case 'd' -> e.b >= 0 ? "killed by " + f.who.get(e.b).name : "died";
			case 'e' -> (e.s.contains("potion") ? "drank " : "ate ") + (it.matches("^[aeiou].*") ? "an " : "a ") + it;
			case 'r' -> "threw a pearl";
			case 'o' -> "threw a potion";
			case 'c' -> "used a wind charge";
			case 's' -> "shield knocked out";
			case 'm' -> "missed";
			default -> it;
		};
	}

	private static Identifier mapTex;
	private static String mapOf = "";

	/** The fight from above, moving, next to a list of what happens. */
	private int replay(DrawContext ctx, Fight f, int cx, int cy, int cw) {
		boolean log = cw >= 300;
		int side = Math.min(log ? Math.min(190, cw * 55 / 100) : Math.min(200, cw - 16), 190), ch = 24 + side + 8;
		title(ctx, "minecraft:filled_map", "Replay from above", cx, cy, cw, ch);
		int bx = log ? cx + 8 : cx + (cw - side) / 2, by = cy + 24, t = (int) at;
		ctx.fill(bx - 1, by - 1, bx + side + 1, by + side + 1, 0xFF000000);
		ctx.fill(bx, by, bx + side, by + side, 0xFF1C1E24);
		if (f.map != null) {
			if (!mapOf.equals(f.id)) {
				mapOf = f.id;
				NativeImage im = new NativeImage(f.mapN, f.mapN, false);
				for (int j = 0; j < f.mapN; j++) for (int i = 0; i < f.mapN; i++) { int c = f.map[j * f.mapN + i] & 255; im.setColorArgb(i, j, c < 4 ? 0xFF24262C : 0xFF000000 | MapColor.getRenderColor(c)); }
				mapTex = Identifier.of("deflink", "fight_map");
				mc.getTextureManager().registerTexture(mapTex, new NativeImageBackedTexture(() -> "deflink fight map", im));
			}
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, mapTex, bx, by, 0, 0, side, side, f.mapN, f.mapN, f.mapN, f.mapN, 0xFFB8B8C0);
		}
		double span = f.map != null ? f.mapN * f.mapScale : 48, ox = f.map != null ? f.mapX : 0, oz = f.map != null ? f.mapZ : 0;
		if (f.map == null) { double[] p = f.posAt(0, 0); if (p != null) { ox = p[0] - 24; oz = p[2] - 24; } }
		double k = side / span;
		ctx.enableScissor(bx, by, bx + side, by + side);
		double fox = ox, foz = oz;
		java.util.function.Function<double[], int[]> to = p -> new int[]{bx + (int) Math.round((p[0] - fox) * k), by + (int) Math.round((p[2] - foz) * k)};
		// where they came from
		for (int i = f.who.size() - 1; i >= 0; i--) for (int b = 14; b > 0; b--) {
			int tt = t - b * 200;
			double[] p = tt < 0 ? null : f.posAt(i, tt);
			if (p == null) continue;
			int[] q = to.apply(p);
			ctx.fill(q[0] - 1, q[1] - 1, q[0] + 1, q[1] + 1, col(f, i) & 0xFFFFFF | (150 - b * 10) << 24);
		}
		// hits of this moment
		for (Fight.Ev e : f.ev) {
			int age = t - e.t;
			if (e.k != 'h' || age < 0 || age > 450 || e.b < 0) continue;
			double[] pb = f.posAt(e.b, t), pa = e.a < 0 ? null : f.posAt(e.a, t);
			if (pb == null) continue;
			int[] q = to.apply(pb);
			int al = 255 - age * 255 / 450;
			if (pa != null && e.a != e.b) line(ctx, to.apply(pa), q, col(f, e.a) & 0xFFFFFF | al << 24);
		}
		for (int i = f.who.size() - 1; i >= 0; i--) {
			double[] p = f.posAt(i, t);
			if (p == null) continue;
			int[] q = to.apply(p);
			float hp = f.hpAt(i, t);
			boolean dead = hp == 0;
			int sz = i == 0 || i == rival ? 12 : 10;
			ctx.fill(q[0] - sz / 2 - 1, q[1] - sz / 2 - 1, q[0] + sz / 2 + 1, q[1] + sz / 2 + 1, col(f, i));
			head(ctx, f.who.get(i).uuid, q[0] - sz / 2, q[1] - sz / 2, sz);
			if (dead) { ctx.fill(q[0] - sz / 2, q[1] - sz / 2, q[0] + sz / 2, q[1] + sz / 2, 0xB0400000); item(ctx, item("minecraft:skeleton_skull"), q[0] - 5, q[1] - 5, 10); }
			else if (hp > 0) Theme.bar(ctx, q[0] - 9, q[1] - sz / 2 - 5, 18, 3, Math.min(1, hp / f.who.get(i).maxHp), hp > 12 ? GOOD : hp > 6 ? GOLD : BAD);
		}
		for (Fight.Ev e : f.ev) {
			int age = t - e.t;
			if (age < 0 || age > 900) continue;
			int who = e.k == 'h' ? e.b : e.a;
			double[] p = who < 0 ? null : f.posAt(who, t);
			if (p == null) continue;
			int[] q = to.apply(p);
			if (e.k == 'h' && e.v >= 1) { String d = "-" + (Math.round(e.v / 2 * 10) / 10f); d = d.endsWith(".0") ? d.substring(0, d.length() - 2) : d; ctx.drawText(tr, d, q[0] + 8, q[1] - 6 - age / 90, (e.flags & Fight.CRIT) != 0 ? GOLD : 0xFFFFFFFF, true); }
			else if (e.k == 'p') item(ctx, item("minecraft:totem_of_undying"), q[0] - 8, q[1] - 22 - age / 80f, 16);
			else if (e.k == 'e' || e.k == 'r') item(ctx, item(e.s), q[0] - 18, q[1] - 8 - age / 120f, 10);
		}
		ctx.disableScissor();
		text(ctx, Math.round(span) + " blocks", bx + 3, by + side - 10, side, 0xA0FFFFFF);
		if (!log) return ch;
		// moments, the one now in the middle
		int lx = bx + side + 8, lw = cx + cw - 8 - lx, rows = side / 11, cur = -1;
		List<Fight.Ev> l = new ArrayList<>();
		for (Fight.Ev e : f.ev) if (e.k != 'm' && !(e.k == 'h' && e.a < 0 && e.v >= 0 && e.v < 1)) { l.add(e); if (e.t <= t) cur = l.size() - 1; }
		int from = Math.max(0, Math.min(l.size() - rows, cur - rows / 2));
		for (int r = 0; r < rows && from + r < l.size(); r++) {
			Fight.Ev e = l.get(from + r);
			int ry = by + r * 11, i = e.k == 'h' ? e.a < 0 ? e.b : e.a : e.a;
			boolean on = from + r == cur;
			if (on) ctx.fill(lx - 2, ry, lx + lw, ry + 11, Theme.acc(0x40));
			else if (over(lx - 2, ry, lw, 11)) ctx.fill(lx - 2, ry, lx + lw, ry + 11, 0x18FFFFFF);
			String c = Fight.clock(e.t);
			ctx.drawText(tr, c, lx, ry + 2, DIM, false);
			int nx = lx + tr.getWidth("0:00") + 5;
			head(ctx, f.who.get(Math.max(0, i)).uuid, nx, ry + 1, 8);
			nx += 11;
			item(ctx, item(e.k == 'h' ? Fight.icon(e.s) : e.k == 'd' ? "minecraft:skeleton_skull" : e.s.isEmpty() ? "minecraft:barrier" : e.s), nx, ry, 10);
			nx += 13;
			String what = e.k == 'h' ? (e.a < 0 || e.a == e.b ? "hurt by " + Fight.label(e.s) : "hit " + f.who.get(e.b).name) : words(f, e), dmg = e.k == 'h' && e.v > 0 ? "-" + one(e.v / 2) : "";
			text(ctx, what, nx, ry + 2, lx + lw - nx - tr.getWidth(dmg) - 4, on ? 0xFFFFFFFF : e.a < 0 ? MUT : col(f, e.a));
			if (!dmg.isEmpty()) right(ctx, dmg, lx + lw - 1, ry + 2, (e.flags & Fight.CRIT) != 0 ? GOLD : TXT);
			area(lx - 2, ry, lw, 11, () -> { at = e.t; playing = false; });
		}
		return ch;
	}

	private static String one(float v) { v = Math.round(v * 10) / 10f; return v == (int) v ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v); }

	private static void line(DrawContext ctx, int[] a, int[] b, int c) {
		int n = Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1]));
		for (int i = 0; i <= n; i++) { int px = a[0] + (n == 0 ? 0 : (b[0] - a[0]) * i / n), py = a[1] + (n == 0 ? 0 : (b[1] - a[1]) * i / n); ctx.fill(px, py, px + 1, py + 1, c); }
	}

	/** What decided it. */
	private String insOf = "";
	private List<Fight.Insight> ins = List.of();

	private int insights(DrawContext ctx, Fight f, int cx, int cy, int cw) {
		if (!insOf.equals(f.id)) { insOf = f.id; ins = f.insights(); }
		int ch = 24 + f.best.size() * 14, tw = cw - 32;
		int[] hs = new int[ins.size()];
		for (int i = 0; i < hs.length; i++) { hs[i] = Math.max(14, tr.wrapLines(net.minecraft.text.Text.literal(ins.get(i).text()), tw).size() * 10 + 4); ch += hs[i]; }
		if (ins.isEmpty()) ch += 14;
		title(ctx, "minecraft:writable_book", "What decided it", cx, cy, cw, ch + 4);
		int yy = cy + 24;
		for (var q : f.best) { int c = dev.luca.deflink.pvp.Highlights.color(q.kind().tier()); item(ctx, item(q.kind().icon()), cx + 8, yy - 1, 12); text(ctx, q.kind().name() + ": " + q.text(), cx + 25, yy + 1, tw, c); area(cx, yy, cw, 13, () -> watch(f.id, q.t() - 4000)); yy += 14; }
		if (ins.isEmpty()) text(ctx, "A short one: nothing stood out.", cx + 8, yy + 1, cw - 16, MUT);
		for (int i = 0; i < hs.length; i++) {
			Fight.Insight q = ins.get(i);
			item(ctx, item(q.icon()), cx + 8, yy - 1, 12);
			ctx.fill(cx + 1, yy, cx + 3, yy + hs[i] - 4, q.good() > 0 ? GOOD : q.good() < 0 ? BAD : GOLD);
			para(ctx, q.text(), cx + 25, yy, tw, TXT, 4);
			yy += hs[i];
		}
		return ch + 4;
	}

	/** Side by side. */
	private int duel(DrawContext ctx, Fight f, int cx, int cy, int cw) {
		List<Integer> foes = f.side(Fight.ENEMY);
		List<Object[]> r = new ArrayList<>();
		int e = rival;
		Fight.Fighter me = f.who.get(0), en = f.who.get(e);
		boolean hp = en.hp;
		if (hp) r.add(new Object[]{"Damage dealt", f.damage(0, e) / 2, f.damage(e, 0) / 2, 1});
		r.add(new Object[]{"Hits", (float) f.hits(0, e), (float) f.hits(e, 0), 0});
		r.add(new Object[]{"Crits", (float) f.crits(0), (float) f.crits(e), 0});
		r.add(new Object[]{"Best combo", (float) f.combo(0), (float) f.combo(e), 0});
		r.add(new Object[]{"Totems popped", (float) f.count('p', 0), (float) f.count('p', e), 0});
		r.add(new Object[]{"Golden apples", (float) f.count('e', 0, "golden_apple"), (float) f.count('e', e, "golden_apple"), 0});
		r.add(new Object[]{"Pearls", (float) f.count('r', 0), (float) f.count('r', e), 0});
		if (hp) r.add(new Object[]{"Hearts healed", me.healed / 2, en.healed / 2, 1});
		float[] ra = f.reach(0), rb = f.reach(e);
		if (ra != null && rb != null) r.add(new Object[]{"Hit distance", ra[0], rb[0], 1});
		r.removeIf(o -> (Float) o[1] == 0 && (Float) o[2] == 0);
		int tabs = foes.size() > 1 ? 20 : 0, ch = 24 + tabs + 44 + r.size() * 14 + 6;
		title(ctx, "minecraft:diamond_sword", "Side by side", cx, cy, cw, ch);
		int yy = cy + 23;
		if (tabs > 0) {
			int n = Math.min(foes.size(), Math.max(1, (cw - 14) / 62)), bw = (cw - 14 - 3 * (n - 1)) / n;
			for (int i = 0; i < n; i++) { int q = foes.get(i); btn(ctx, cx + 7 + i * (bw + 3), yy, bw, 15, f.who.get(q).name, null, q == e ? Theme.ACC : 0, () -> rival = q); }
			yy += tabs;
		}
		for (int k = 0; k < 2; k++) {
			Fight.Fighter w = k == 0 ? me : en;
			boolean l = k == 0;
			int hx = l ? cx + 8 : cx + cw - 28;
			head(ctx, w.uuid, hx, yy + 1, 20);
			int half = cw / 2 - 40;
			String nm = tr.trimToWidth(w.name, half), end = w.died ? "died" : w.hp && w.end >= 0 ? one(w.end / 2) + " ♥ left" : "alive";
			ctx.drawText(tr, nm, l ? hx + 24 : hx - 4 - tr.getWidth(nm), yy + 2, l ? GOOD : BAD, false);
			ctx.drawText(tr, end, l ? hx + 24 : hx - 4 - tr.getWidth(end), yy + 12, w.died ? BAD : MUT, false);
			int g = 0, gs = Math.min(16, (cw / 2 - 10) / 6);
			for (JsonElement q : w.gear) {
				ItemStack st = MateState.stack(q);
				int gx = l ? cx + 8 + g * gs : cx + cw - 8 - (6 - g) * gs;
				g++;
				if (st.isEmpty() || g > 6) continue;
				item(ctx, st, gx, yy + 25, gs - 1);
				if (st.isDamaged()) { int d = Math.round((gs - 3) * (1 - st.getDamage() / (float) st.getMaxDamage())); ctx.fill(gx + 1, yy + 25 + gs - 2, gx + gs - 2, yy + 25 + gs - 1, 0xFF000000); ctx.fill(gx + 1, yy + 25 + gs - 2, gx + 1 + d, yy + 25 + gs - 1, d > gs / 2 ? GOOD : d > gs / 4 ? GOLD : BAD); }
				if (over(gx, yy + 25, gs, gs)) tip(ctx, st.getName().getString());
			}
		}
		btn(ctx, cx + cw / 2 - 20, yy + 4, 40, 14, "Notes", null, Enemies.get(en.name) != null ? Theme.ACC : 0, () -> go(() -> { Enemies.open(en.name, en.uuid); showPlayer(en.name); }));
		yy += 45;
		int lab = 78, bw = (cw - 16 - lab) / 2;
		for (Object[] o : r) {
			float a = (Float) o[1], b = (Float) o[2], max = Math.max(0.01f, Math.max(a, b));
			int fa = Math.round((bw - 2) * a / max), fb = Math.round((bw - 2) * b / max), mid = cx + cw / 2;
			ctx.fill(mid - lab / 2 - bw, yy, mid - lab / 2, yy + 10, 0x40000000);
			ctx.fill(mid + lab / 2, yy, mid + lab / 2 + bw, yy + 10, 0x40000000);
			ctx.fill(mid - lab / 2 - fa, yy, mid - lab / 2, yy + 10, a >= b ? 0xD06FE08A : 0x606FE08A);
			ctx.fill(mid + lab / 2, yy, mid + lab / 2 + fb, yy + 10, b >= a ? 0xD0FF6B5E : 0x60FF6B5E);
			center(ctx, tr.trimToWidth((String) o[0], lab - 4), mid, yy + 1, MUT);
			String sa = one(a), sb = one(b);
			ctx.drawText(tr, sa, mid - lab / 2 - bw + 3, yy + 1, 0xFFFFFFFF, true);
			ctx.drawText(tr, sb, mid + lab / 2 + bw - 3 - tr.getWidth(sb), yy + 1, 0xFFFFFFFF, true);
			yy += 14;
		}
		return ch;
	}

	/** What did the damage, both ways. */
	private int causes(DrawContext ctx, Fight f, int cx, int cy, int cw) {
		List<Map.Entry<String, float[]>> out = f.causes(0, -2), in = f.causes(-1, 0);
		int n = Math.max(1, Math.min(6, Math.max(out.size(), in.size()))), ch = 24 + 12 + n * 15 + 4, half = (cw - 24) / 2;
		title(ctx, "minecraft:redstone", "Where the damage came from", cx, cy, cw, ch);
		for (int k = 0; k < 2; k++) {
			var l = k == 0 ? out : in;
			int bx = cx + 8 + k * (half + 8), yy = cy + 23;
			float all = 0, hits = 0;
			for (var q : l) { all += q.getValue()[0]; hits += q.getValue()[1]; }
			text(ctx, k == 0 ? "You dealt " + (all > 0 ? Fight.hearts(all) : Math.round(hits) + " hits") : "You lost " + Fight.hearts(all), bx, yy, half, k == 0 ? GOOD : BAD);
			yy += 12;
			if (l.isEmpty()) text(ctx, "nothing", bx, yy + 2, half, DIM);
			for (int i = 0; i < Math.min(n, l.size()); i++) {
				var q = l.get(i);
				float v = q.getValue()[0], share = all > 0 ? v / all : q.getValue()[1] / Math.max(1, hits);
				item(ctx, item(Fight.icon(q.getKey())), bx, yy, 12);
				Theme.bar(ctx, bx + 15, yy, half - 15, 12, share, k == 0 ? 0xFF3F9A58 : 0xFFA8443C);
				String num = all > 0 ? one(v / 2) : Math.round(q.getValue()[1]) + "×";
				text(ctx, Fight.label(q.getKey()), bx + 19, yy + 2, half - 26 - tr.getWidth(num), 0xFFFFFFFF);
				right(ctx, num, bx + half - 3, yy + 2, 0xFFFFFFFF);
				if (over(bx, yy, half, 12)) tip(ctx, Math.round(q.getValue()[1]) + " hits" + (v > 0 ? ", " + one(v / 2 / Math.max(1, q.getValue()[1])) + " hearts each" : ""));
				yy += 15;
			}
		}
		return ch;
	}

	/** A table when more than two fought. */
	private int everyone(DrawContext ctx, Fight f, int cx, int cy, int cw) {
		int ch = 24 + 11 + f.who.size() * 14 + 4;
		title(ctx, "minecraft:player_head", "Everyone in it", cx, cy, cw, ch);
		int c1 = cx + cw - 96, c2 = cx + cw - 52, c3 = cx + cw - 8, yy = cy + 22;
		right(ctx, "dealt", c1, yy, DIM); right(ctx, "taken", c2, yy, DIM); right(ctx, "totems", c3, yy, DIM);
		yy += 11;
		for (int i = 0; i < f.who.size(); i++) {
			Fight.Fighter w = f.who.get(i);
			ctx.fill(cx + 6, yy, cx + 8, yy + 12, i == 0 ? GOOD : w.side == Fight.ALLY ? ALLY : BAD);
			head(ctx, w.uuid, cx + 11, yy + 1, 10);
			text(ctx, w.name + (w.died ? " ☠" : ""), cx + 25, yy + 2, c1 - 34 - cx - 25, w.died ? MUT : TXT);
			float d = 0;
			for (Fight.Ev e : f.ev) if (e.k == 'h' && e.a == i && e.b != i && e.v > 0) d += e.v;
			right(ctx, one(d / 2), c1, yy + 2, TXT); right(ctx, one(f.damage(-1, i) / 2), c2, yy + 2, TXT); right(ctx, String.valueOf(f.count('p', i)), c3, yy + 2, TXT);
			yy += 14;
		}
		return ch;
	}

	// ------------------------------------------------------------------ player notes

	private void notes(DrawContext ctx) {
		btn(ctx, x + w - 70, top(), 70, 19, "Add", null, Theme.ACC, this::enter);
		List<JsonObject> l = Enemies.all();
		int top = top() + 24;
		if (l.isEmpty()) { empty(ctx, "minecraft:writable_book", "No player notes yet", "Write down who is dangerous, how they fight and where they live. Teammates see the notes too, and you get a hint when someone from here shows up in front of you."); return; }
		int view = y + h - top, cols = w >= 520 ? 2 : 1, cw = (w - 6 * (cols - 1)) / cols, i = 0;
		ctx.enableScissor(x - 2, top, x + w + 2, y + h);
		for (JsonObject o : l) {
			int cx = x + i % cols * (cw + 6), cy = top + i / cols * 45 - Math.round(scroll);
			i++;
			if (cy + 42 < top || cy > y + h) continue;
			String name = Wire.str(o, "name", "?"), uuid = Wire.str(o, "uuid", "");
			int lvl = Wire.num(o, "lvl", 0);
			boolean hot = my >= top && over(cx, cy, cw, 42);
			Theme.card(ctx, cx, cy, cx + cw, cy + 42, hover("en" + name, hot));
			ctx.fill(cx + 1, cy + 1, cx + 4, cy + 41, Enemies.color(lvl));
			if (uuid.isEmpty()) item(ctx, item("minecraft:player_head"), cx + 9, cy + 9, 24); else head(ctx, uuid, cx + 9, cy + 9, 24);
			text(ctx, name, cx + 39, cy + 6, cw - 130, TXT);
			int[] r = Fights.record(uuid, name);
			if (r[0] + r[1] + r[2] > 0) right(ctx, "you " + r[0] + " : " + r[1] + " them", cx + cw - 8, cy + 6, r[0] >= r[1] ? GOOD : BAD);
			danger(ctx, cx + 39, cy + 17, lvl, null);
			StringBuilder t = new StringBuilder();
			for (JsonElement e : Enemies.list(o, "tags")) t.append(t.isEmpty() ? "" : ", ").append(e.getAsString());
			text(ctx, t.toString(), cx + 39 + 58, cy + 18, cw - 104, MUT);
			JsonArray n = Enemies.list(o, "notes");
			text(ctx, n.isEmpty() ? "no notes" : Wire.str(n.get(n.size() - 1).getAsJsonObject(), "t", ""), cx + 39, cy + 30, cw - 46, DIM);
			if (cy >= top - 30) area(cx, Math.max(top, cy), cw, Math.min(42, cy + 42 - top), () -> go(() -> player = name));
		}
		ctx.disableScissor();
		content = (i + cols - 1) / cols * 45 + (h - view);
	}

	/** Five skulls, lit up to the level. o = clickable. */
	private void danger(DrawContext ctx, int dx, int dy, int lvl, JsonObject o) {
		for (int i = 1; i <= 5; i++) {
			int px = dx + (i - 1) * 11, l = i;
			boolean hv = o != null && over(px, dy, 11, 11);
			item(ctx, item("minecraft:skeleton_skull"), px, dy, 10);
			if (i > lvl) ctx.fill(px, dy, px + 10, dy + 10, hv ? 0x40101014 : 0xA0141418);
			if (o != null) area(px, dy, 11, 11, () -> { o.addProperty("lvl", Wire.num(o, "lvl", 0) == l ? 0 : l); Enemies.changed(o); });
		}
	}

	private void sheet(DrawContext ctx) {
		JsonObject o = Enemies.get(player);
		btn(ctx, x, y, 44, 18, "‹ Back", null, 0, () -> go(() -> player = ""));
		if (o == null) { empty(ctx, "minecraft:barrier", "These notes are gone", "Someone deleted them."); return; }
		String uuid = Wire.str(o, "uuid", "");
		btn(ctx, x + w - 46, y, 46, 18, "Delete", null, 0, () -> s.confirm("Delete the notes on " + player + "?", TeamActions.inTeam() && !Wire.bool(o, "own") ? "They go away for the whole team." : "", () -> { Enemies.remove(o); player = ""; }));
		boolean own = Wire.bool(o, "own");
		btn(ctx, x + w - 146, y, 97, 18, own ? "Only I see this" : "Team sees this", null, own ? 0 : Theme.ACC, () -> Enemies.own(o, !own));
		text(ctx, player, x + 52, y + 5, w - 205, TXT);
		int top = y + 23, bottom = y + h - 23, yy = top - Math.round(scroll);
		btn(ctx, x + w - 156, y + h - 19, 60, 19, "Add note", null, Theme.ACC, this::enter);
		btn(ctx, x + w - 93, y + h - 19, 93, 19, "They live here", null, 0, mc.player == null ? null : () -> { Enemies.place(o, field == null ? "" : field.getText()); if (field != null) field.setText(""); });
		ctx.enableScissor(x - 2, top, x + w + 2, bottom);
		int start = yy;
		// who
		Theme.card(ctx, x, yy, x + w, yy + 58, 0);
		int lvl = Wire.num(o, "lvl", 0);
		ctx.fill(x + 1, yy + 1, x + 4, yy + 57, Enemies.color(lvl));
		if (uuid.isEmpty()) item(ctx, item("minecraft:player_head"), x + 11, yy + 9, 40); else head(ctx, uuid, x + 11, yy + 9, 40);
		big(ctx, player, x + 60, yy + 8, 1.4f, 0xFFFFFFFF);
		danger(ctx, x + 60, yy + 23, lvl, o);
		ctx.drawText(tr, Enemies.word(lvl), x + 120, yy + 25, Enemies.color(lvl), false);
		int[] r = Fights.record(uuid, player);
		JsonObject seen = o.has("seen") ? o.getAsJsonObject("seen") : null;
		text(ctx, (r[0] + r[1] + r[2] == 0 ? "You haven't fought yet" : "Against them you won " + r[0] + " and lost " + r[1]) + (seen == null ? "" : "  ·  last seen " + ago(Wire.lng(seen, "time", 0)) + (Wire.str(seen, "srv", "").isEmpty() ? "" : " on " + Wire.str(seen, "srv", ""))), x + 60, yy + 40, w - 68, MUT);
		yy += 63;
		// how they play
		ctx.drawText(tr, "How they play", x, yy, Theme.ACC, true);
		yy += 12;
		int tx = x;
		for (String t : Enemies.TAGS) {
			int tw = tr.getWidth(t) + 14;
			if (tx + tw > x + w) { tx = x; yy += 19; }
			btn(ctx, tx, yy, tw, 16, t, null, Enemies.tag(o, t) ? Theme.ACC : 0, () -> Enemies.flip(o, t));
			tx += tw + 3;
		}
		yy += 23;
		// their gear, from the last fight
		JsonObject lastFight = null;
		for (JsonObject q : Fights.LIST) if (Fights.has(q, uuid, player)) { lastFight = q; break; }
		if (lastFight != null) {
			Fight f = Fights.get(Wire.str(lastFight, "id", ""));
			if (f != null && f != Fights.BROKEN) for (Fight.Fighter q : f.who) if (q.name.equalsIgnoreCase(player)) {
				ctx.drawText(tr, "Gear in your last fight", x, yy, Theme.ACC, true);
				int gx = x;
				for (JsonElement g : q.gear) { ItemStack st = MateState.stack(g); if (st.isEmpty()) continue; ctx.drawItem(st, gx, yy + 11); ctx.drawStackOverlay(tr, st, gx, yy + 11); if (over(gx, yy + 11, 16, 16)) tip(ctx, st.getName().getString()); gx += 20; }
				yy += 32;
				break;
			}
		}
		JsonArray n = Enemies.list(o, "notes"), p = Enemies.list(o, "places");
		ctx.drawText(tr, "Notes", x, yy, Theme.ACC, true);
		yy += 12;
		if (n.isEmpty()) { text(ctx, "Nothing written yet. Type below.", x, yy, w, DIM); yy += 14; }
		for (int i = n.size() - 1; i >= 0; i--) {
			JsonObject q = n.get(i).getAsJsonObject();
			int k = i, hh = tr.wrapLines(net.minecraft.text.Text.literal(Wire.str(q, "t", "")), w - 34).size() * 10 + 17;
			Theme.card(ctx, x, yy, x + w, yy + hh, 0);
			para(ctx, Wire.str(q, "t", ""), x + 8, yy + 5, w - 34, TXT, 6);
			text(ctx, Wire.str(q, "by", "") + "  ·  " + ago(Docs.mine(Wire.lng(q, "time", 0))), x + 8, yy + hh - 11, w - 34, DIM);
			btn(ctx, x + w - 20, yy + 4, 14, 14, "×", null, 0, () -> { n.remove(k); Enemies.changed(o); });
			yy += hh + 3;
		}
		if (!p.isEmpty()) {
			yy += 3;
			ctx.drawText(tr, "Places", x, yy, Theme.ACC, true);
			yy += 12;
			for (int i = 0; i < p.size(); i++) {
				JsonObject q = p.get(i).getAsJsonObject();
				int k = i, px = Wire.num(q, "x", 0), py = Wire.num(q, "y", 0), pz = Wire.num(q, "z", 0);
				Theme.card(ctx, x, yy, x + w, yy + 22, 0);
				String nm = Wire.str(q, "n", "Base"), dim = Wire.str(q, "dim", "");
				text(ctx, nm + "   " + px + " " + py + " " + pz + (dim.contains("overworld") || dim.isEmpty() ? "" : "  ·  " + dim.substring(dim.indexOf(':') + 1).replace('_', ' ')) + "  ·  " + Wire.str(q, "srv", ""), x + 8, yy + 7, w - 110, TXT);
				btn(ctx, x + w - 96, yy + 3, 72, 16, "Copy", null, 0, () -> { mc.keyboard.setClipboard(px + " " + py + " " + pz); ts().notice("Coordinates copied"); });
				btn(ctx, x + w - 20, yy + 4, 14, 14, "×", null, 0, () -> { p.remove(k); Enemies.changed(o); });
				yy += 25;
			}
		}
		// fights with them
		boolean head = false;
		int shown = 0;
		for (JsonObject q : Fights.LIST) {
			if (!Fights.has(q, uuid, player) || shown >= 12) continue;
			if (!head) { head = true; yy += 3; ctx.drawText(tr, "Your fights", x, yy, Theme.ACC, true); yy += 12; }
			row(ctx, q, yy, top);
			yy += 37;
			shown++;
		}
		ctx.disableScissor();
		content = yy - start + (h - (bottom - top));
	}
}
