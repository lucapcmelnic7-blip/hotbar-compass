package dev.luca.deflink.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.hud.Circles;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.team.games.Battleship;
import dev.luca.deflink.team.games.Checkers;
import dev.luca.deflink.team.games.Engine;
import dev.luca.deflink.team.games.Games;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** The games room: open tables, and the board of the game you're playing or watching. */
final class GamesView extends View {
	private static final String[][] GAMES = {
			{"chess", "Chess", "minecraft:chiseled_bookshelf", "Against a teammate or a bot"},
			{"doodle", "Doodle Phone", "minecraft:brush", "Write, draw, guess, laugh. 3-8 players"},
			{"battleship", "Battleship", "minecraft:oak_boat", "Hide your ships, sink theirs"},
			{"checkers", "Checkers", "minecraft:heavy_weighted_pressure_plate", "Jump over everything"},
			{"poker", "Poker", "minecraft:emerald", "Texas Hold'em with play chips, 2-8 players"}};

	// checkers
	private static int picked = -1;
	// battleship
	private static int[] fleet;
	private static int holding = -1;
	private static boolean down;
	private static String fleetOf = "";
	// poker
	private static int raiseTo;
	private static String raiseKey = "";

	private final DoodleGame doodle = new DoodleGame(this);

	@Override void opened() { scroll = scrollTo = 0; }
	@Override void init() { Games.View v = Games.view; if (v != null && v.kind.equals("doodle")) doodle.init(v); }
	@Override boolean key(KeyInput k) { Games.View v = Games.view; if (v != null && v.kind.equals("doodle") && doodle.key(k)) return true; return keys(k); }


	@Override
	void draw(DrawContext ctx) {
		Games.View v = Games.view;
		if (v == null) { lobby(ctx); return; }
		content = 0;
		// who's playing, on top
		ctx.drawText(tr, Games.title(v.kind), x, y + 5, Theme.ACC, true);
		int bx = x + w;
		btn(ctx, bx -= 56, y, 56, 17, v.seat < 0 ? "Stop" : Games.runningIt() ? "Close" : "Leave", null, 0, () -> {
			if (v.on && v.result == null && v.seat >= 0) s.confirm("Leave the game?", "It counts as lost.", Games::quit); else Games.quit();
		});
		if (v.result != null && Games.runningIt()) btn(ctx, bx -= 73, y, 70, 17, "Play again", null, Theme.ACC, Games::again);
		text(ctx, v.seat < 0 && v.on ? "You're watching" : !v.on ? "Waiting for players" : v.result != null ? result(v) : v.turn == v.seat ? "Your turn" : v.turn >= 0 && v.turn < v.seats.size() ? v.seats.get(v.turn) + "'s turn" : "",
				x + tr.getWidth(Games.title(v.kind)) + 10, y + 5, bx - x - tr.getWidth(Games.title(v.kind)) - 14, v.result != null ? Theme.WARN : v.turn == v.seat && v.on && v.seat >= 0 ? Theme.GOOD : MUT);
		int top = y + 22, ah = h - 22;
		if (!v.on) { // a full table is longer than a small page: it scrolls
			ctx.enableScissor(x - 2, top, x + w + 8, y + h);
			waiting(ctx, v, top - Math.round(scroll));
			ctx.disableScissor();
			return;
		}
		switch (v.kind) {
			case "checkers" -> checkers(ctx, v, top, ah);
			case "battleship" -> battleship(ctx, v, top, ah);
			case "poker" -> poker(ctx, v, top, ah);
			case "doodle" -> doodle.draw(ctx, v, top, ah);
			case "chess" -> chess(ctx, v, top, ah);
			default -> {}
		}
	}

	private static String result(Games.View v) {
		if (v.kind.equals("chess")) return v.result;
		if (v.winner >= 0 && v.winner < v.seats.size()) return (v.winner == v.seat ? "You " : v.seats.get(v.winner) + " ") + v.result;
		return v.result;
	}

	// ------------------------------------------------------------------ lobby

	private void lobby(DrawContext ctx) {
		int cols = w >= 560 ? 4 : 2, gap = 6, cw = (w - gap * (cols - 1)) / cols, ch = 64;
		int top = y - Math.round(scroll);
		ctx.enableScissor(x - 2, y, x + w + 2, y + h);
		for (int i = 0; i < GAMES.length; i++) {
			String[] g = GAMES[i];
			int cx = x + i % cols * (cw + gap), cy = top + i / cols * (ch + gap);
			float f = hover("g" + g[0], over(cx, cy, cw, ch));
			Theme.card(ctx, cx, cy, cx + cw, cy + ch, f);
			item(ctx, item(g[2]), cx + cw / 2f - 12, cy + 7 - f * 2, 24);
			center(ctx, g[1], cx + cw / 2, cy + 36, f > 0.5f ? 0xFFFFFFFF : TXT);
			text(ctx, g[3], cx + Math.max(5, (cw - tr.getWidth(g[3])) / 2), cy + 48, cw - 10, DIM);
			area(cx, cy, cw, ch, () -> { if (g[0].equals("chess")) s.go(DeflinkScreen.Tab.CHESS); else Games.open(g[0]); });
		}
		int ty = top + (GAMES.length + cols - 1) / cols * (ch + gap) + 6;
		ctx.drawText(tr, "Tables", x, ty, Theme.ACC, true);
		ty += 13;
		List<Games.Table> l = new ArrayList<>(Games.tables.values());
		if (l.isEmpty()) { text(ctx, "Nobody is playing right now. Open a table: teammates get a message and can sit down or watch.", x, ty + 2, w, MUT); ty += 14; }
		for (Games.Table t : l) {
			Theme.card(ctx, x, ty, x + w, ty + 26, hover("t" + t.id, over(x, ty, w, 26)) * 0.5f);
			int hx = x + 7;
			for (int k = 0; k < t.uuids.size(); k++) { head(ctx, t.uuids.get(k), hx, ty + 6, 14); hx += 17; }
			text(ctx, Games.title(t.kind) + "  ·  " + String.join(" vs ", t.seats), hx + 4, ty + 5, x + w - hx - 130, TXT);
			text(ctx, t.on ? "playing" : t.seats.size() + " of " + t.max + " seats taken", hx + 4, ty + 15, x + w - hx - 130, DIM);
			boolean full = t.on || t.seats.size() >= t.max;
			if (!full) btn(ctx, x + w - 118, ty + 4, 54, 18, "Sit down", null, Theme.ACC, () -> Games.join(t));
			btn(ctx, x + w - 60, ty + 4, 54, 18, "Watch", null, 0, () -> Games.watch(t));
			ty += 30;
		}
		ctx.disableScissor();
		content = ty + Math.round(scroll) - y;
	}

	private void waiting(DrawContext ctx, Games.View v, int top) {
		int cw = Math.min(260, w), cx = x + (w - cw) / 2, cy = top + 6;
		int max = Engine.of(v.kind) == null ? 2 : Engine.of(v.kind).max();
		for (int i = 0; i < Math.min(max, Math.max(v.seats.size() + 1, 2)); i++) {
			boolean taken = i < v.seats.size();
			Theme.card(ctx, cx, cy, cx + cw, cy + 22, 0);
			if (taken) { head(ctx, v.uuids.get(i), cx + 5, cy + 4, 14); text(ctx, v.seats.get(i), cx + 24, cy + 7, cw - 30, TXT); }
			else text(ctx, "Empty seat" + ".".repeat((int) (System.currentTimeMillis() / 500 % 4)), cx + 24, cy + 7, cw - 30, DIM);
			cy += 25;
		}
		cy += 4;
		if (!Games.runningIt()) { center(ctx, "The game starts when " + ts().nameOf(v.owner) + " presses Start.", x + w / 2, cy, MUT); return; }
		btn(ctx, cx, cy, cw / 2 - 2, 20, "Add a bot", "minecraft:villager_spawn_egg", 0, Games.canAddBot() ? Games::addBot : null);
		btn(ctx, cx + cw / 2 + 2, cy, cw / 2 - 2, 20, "Start", null, Theme.ACC, Games.canStart() ? Games::start : null);
		cy += 28;
		text(ctx, "Invite:", cx, cy, cw, MUT);
		cy += 11;
		int ix = cx;
		for (TeamStore.Member m : ts().members.values()) {
			if (!m.online || m.uuid.equals(ts().myUuid()) || v.uuids.contains(m.uuid)) continue;
			int bw = tr.getWidth(m.name) + 12;
			if (ix + bw > cx + cw) { ix = cx; cy += 19; }
			btn(ctx, ix, cy, bw, 16, m.name, null, 0, () -> Games.invite(m.uuid));
			ix += bw + 3;
		}
		content = cy + 20 + Math.round(scroll) - y;
	}

	private void player(DrawContext ctx, Games.View v, int seat, int px, int py, int pw, String extra, int color) {
		boolean turn = v.turn == seat && v.result == null;
		Theme.card(ctx, px, py, px + pw, py + 24, turn ? 1 : 0);
		if (color != 0) Circles.disc(ctx, px + pw - 12, py + 12, 5, color);
		if (seat < v.seats.size()) { head(ctx, v.uuids.get(seat), px + 5, py + 5, 14); text(ctx, seat == v.seat ? "You" : v.seats.get(seat), px + 23, py + (extra.isEmpty() ? 8 : 4), pw - 44, turn ? 0xFFFFFFFF : TXT); }
		if (!extra.isEmpty()) text(ctx, extra, px + 23, py + 14, pw - 44, MUT);
	}

	// ------------------------------------------------------------------ checkers

	private static final Identifier LIGHT = Identifier.ofVanilla("textures/block/birch_planks.png"), DARK = Identifier.ofVanilla("textures/block/dark_oak_planks.png");

	private void board(DrawContext ctx, int bx, int by, int sq) {
		ctx.fill(bx - 4, by - 4, bx + sq * 8 + 4, by + sq * 8 + 4, 0xFF000000);
		ctx.fill(bx - 3, by - 3, bx + sq * 8 + 3, by + sq * 8 + 3, 0xFF5A4028);
		for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++)
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, (r + c) % 2 == 0 ? LIGHT : DARK, bx + c * sq, by + r * sq, 0f, 0f, sq, sq, sq, sq);
	}

	private void checkers(DrawContext ctx, Games.View v, int top, int ah) {
		int[] b = Engine.ints(v.v, "b");
		if (b.length != 64) return;
		boolean side = w > 330;
		int sq = Math.min(side ? (w - 130) / 8 : w / 8, (ah - (side ? 8 : 60)) / 8), bx = x + 4, by = top + 4 + (side ? 0 : 28);
		boolean flip = v.seat == 1;
		board(ctx, bx, by, sq);
		int lf = Wire.num(v.v, "lf", -1), lt = Wire.num(v.v, "lt", -1), ch = Wire.num(v.v, "ch", -1);
		boolean mine = v.seat >= 0 && v.turn == v.seat && v.result == null;
		List<int[]> legal = mine ? Checkers.legal(v.v, v.seat) : List.of();
		if (!mine) picked = -1;
		else if (ch >= 0) picked = ch;
		java.util.Set<Integer> can = new java.util.HashSet<>();
		for (int[] m : legal) can.add(m[0]);
		float glide = Theme.in(v.at, 170);
		for (int k = 0; k < 64; k++) {
			int i = flip ? 63 - k : k, px = bx + k % 8 * sq, py = by + k / 8 * sq;
			if (i == lf || i == lt) ctx.fill(px, py, px + sq, py + sq, Theme.acc(0x50));
			if (i == picked) ctx.fill(px, py, px + sq, py + sq, 0x7055FFFF);
			boolean to = false;
			for (int[] m : legal) if (m[0] == picked && m[1] == i) to = true;
			if (to) Circles.disc(ctx, px + sq / 2f, py + sq / 2f, sq * 0.16f, 0xB0101014);
			if (mine) {
				int fi = i;
				if (to) area(px, py, sq, sq, () -> { JsonObject a = new JsonObject(); a.addProperty("f", picked); a.addProperty("t", fi); Games.act(a); picked = -1; });
				else if (can.contains(i)) area(px, py, sq, sq, () -> picked = fi);
			}
		}
		for (int k = 0; k < 64; k++) {
			int i = flip ? 63 - k : k;
			if (b[i] == 0) continue;
			float px = bx + (k % 8 + 0.5f) * sq, py = by + (k / 8 + 0.5f) * sq;
			if (i == lt && lf >= 0 && glide < 1) { int o = flip ? 63 - lf : lf; px += (o % 8 - k % 8) * sq * (1 - glide); py += (o / 8 - k / 8) * sq * (1 - glide); }
			piece(ctx, px, py, sq * 0.4f, b[i] > 0, Math.abs(b[i]) == 2, mine && can.contains(i));
		}
		int n0 = 0, n1 = 0;
		for (int p : b) if (p > 0) n0++; else if (p < 0) n1++;
		int me = Math.max(0, v.seat), foe = 1 - me;
		if (side) {
			int sx = bx + sq * 8 + 12, sw = x + w - sx;
			player(ctx, v, foe, sx, by, sw, 12 - (me == 0 ? n0 : n1) + " taken", foe == 0 ? 0xFFF0E6D6 : 0xFF8A2B2B);
			player(ctx, v, me, sx, by + sq * 8 - 24, sw, 12 - (me == 0 ? n1 : n0) + " taken", me == 0 ? 0xFFF0E6D6 : 0xFF8A2B2B);
			if (mine) para(ctx, legal.isEmpty() || Math.abs(legal.get(0)[0] / 8 - legal.get(0)[1] / 8) != 2 ? "Pick a piece, then where it goes." : "You have to capture.", sx, by + 34, sw, MUT, 4);
		} else {
			player(ctx, v, foe, bx, top, sq * 8, "", foe == 0 ? 0xFFF0E6D6 : 0xFF8A2B2B);
			player(ctx, v, me, bx, by + sq * 8 + 5, sq * 8, "", me == 0 ? 0xFFF0E6D6 : 0xFF8A2B2B);
		}
	}

	private static void piece(DrawContext ctx, float px, float py, float r, boolean light, boolean king, boolean glow) {
		int c = light ? 0xFFF0E6D6 : 0xFF9A3030, d = light ? 0xFFB9A98F : 0xFF5E1A1A;
		Circles.disc(ctx, px + 0.6f, py + 1.4f, r, 0x80000000);
		if (glow && Theme.moves()) Circles.ring(ctx, px, py, r + 1.4f, 1.2f, Theme.acc(120 + (int) (80 * Math.sin(System.currentTimeMillis() / 250.0))));
		Circles.disc(ctx, px, py, r, d);
		Circles.disc(ctx, px, py - 0.6f, r * 0.94f, c);
		Circles.ring(ctx, px, py - 0.6f, r * 0.68f, 0.9f, d);
		if (king) item(ctx, item("minecraft:golden_helmet"), px - r * 0.6f, py - r * 0.65f, r * 1.2f);
	}

	// ------------------------------------------------------------------ battleship

	private void battleship(DrawContext ctx, Games.View v, int top, int ah) {
		boolean ready = v.seat < 0 || Wire.bool(v.v, "r" + v.seat);
		if (!v.id.equals(fleetOf)) { fleetOf = v.id; fleet = Battleship.random(new java.util.Random()); holding = -1; }
		if (v.v.has("last") && Wire.num(v.v, "last", -1) < 0 && ready && v.before != null && !Wire.bool(v.before, "r" + Math.max(0, v.seat))) fleetOf = v.id;
		if (!ready) { placing(ctx, v, top, ah); return; }
		boolean stacked = w < 330;
		int cell = Math.max(8, Math.min(stacked ? (w - 10) / 10 : (w - 30) / 20, (ah - 40) / (stacked ? 20 : 10))), size = cell * 10;
		int left = v.seat < 0 ? 0 : 1 - v.seat, rightSea = 1 - left;
		int gx = stacked ? x + 4 : x + (w - size * 2 - 20) / 2;
		sea(ctx, v, left, gx, top + 28, cell, v.seat >= 0 && v.turn == v.seat && v.result == null);
		sea(ctx, v, rightSea, stacked ? gx : gx + size + 20, stacked ? top + 34 + size + 28 : top + 28, cell, false);
	}

	private static final int[] SHIP = {0, 0xFF8C93A0, 0xFF7F8794, 0xFF9AA1AE, 0xFF727A88, 0xFFA7ADB8};

	private void sea(DrawContext ctx, Games.View v, int seat, int gx, int gy, int cell, boolean shoot) {
		int size = cell * 10;
		player(ctx, v, seat, gx, gy - 27, size, shoot ? "Fire at their sea!" : "", 0);
		JsonArray seas = v.v.getAsJsonArray("sea");
		if (seas == null || seas.size() < 2) return;
		int[] g = new int[100];
		int i = 0;
		for (JsonElement e : seas.get(seat).getAsJsonArray()) if (i < 100) g[i++] = e.getAsInt();
		water(ctx, gx, gy, cell);
		int last = Wire.num(v.v, "ls", -1) == seat ? Wire.num(v.v, "last", -1) : -1;
		for (i = 0; i < 100; i++) {
			int px = gx + i % 10 * cell, py = gy + i / 10 * cell, ship = g[i] % 10, shot = g[i] / 10;
			if (ship > 0) { ctx.fill(px + 1, py + 1, px + cell - 1, py + cell - 1, SHIP[ship]); ctx.fill(px + 1, py + 1, px + cell - 1, py + 2, 0x50FFFFFF); }
			float cx = px + cell / 2f, cy = py + cell / 2f;
			if (shot == 1) Circles.ring(ctx, cx, cy, cell * 0.24f, 1.2f, 0xC0DDF2FF);
			if (shot >= 2) {
				if (shot == 3) ctx.fill(px + 1, py + 1, px + cell - 1, py + cell - 1, 0x90600808);
				float fl = Theme.fancy() ? (float) Math.sin(System.currentTimeMillis() / 130.0 + i) * 0.04f : 0;
				Circles.disc(ctx, cx, cy, cell * (0.34f + fl), 0xFFFF6A2A);
				Circles.disc(ctx, cx, cy, cell * (0.18f + fl), 0xFFFFE07A);
			}
			if (i == last) { float in = Theme.in(v.at, 500); if (in < 1) Circles.ring(ctx, cx, cy, cell * (0.3f + in * 1.2f), 1.5f, (int) (255 * (1 - in)) << 24 | (shot == 1 ? 0xDDF2FF : 0xFF8A3A)); else ctx.fill(px, py + cell - 1, px + cell, py + cell, Theme.ACC); }
			if (shoot && shot == 0) {
				int at = i;
				if (over(px, py, cell, cell)) { ctx.fill(px, py, px + cell, py + cell, 0x40FFFFFF); Circles.ring(ctx, cx, cy, cell * 0.38f, 1f, 0xFFFF5050); }
				area(px, py, cell, cell, () -> { JsonObject a = new JsonObject(); a.addProperty("at", at); Games.act(a); });
			}
		}
	}

	private static void water(DrawContext ctx, int gx, int gy, int cell) {
		int size = cell * 10;
		ctx.fill(gx - 2, gy - 2, gx + size + 2, gy + size + 2, 0xFF08080A);
		ctx.fillGradient(gx, gy, gx + size, gy + size, 0xFF1F5C86, 0xFF123B5C);
		if (Theme.fancy()) for (int k = 0; k < 6; k++) {
			// slow waves
			int wy = gy + (int) ((System.currentTimeMillis() / 45 + k * size / 6) % size), wx = gx + (k * 37) % Math.max(1, size - 24);
			ctx.fill(wx, wy, wx + 18, wy + 1, 0x24FFFFFF);
		}
		for (int k = 1; k < 10; k++) { ctx.fill(gx + k * cell, gy, gx + k * cell + 1, gy + size, 0x28FFFFFF); ctx.fill(gx, gy + k * cell, gx + size, gy + k * cell + 1, 0x28FFFFFF); }
	}

	/** Setting up the fleet: click a ship to pick it up, click to put it down, right-click or R turns it. */
	private void placing(DrawContext ctx, Games.View v, int top, int ah) {
		int cell = Math.max(9, Math.min((w - 130) / 10, (ah - 6) / 10)), gx = x + 4, gy = top + 3, sx = gx + cell * 10 + 12, sw = x + w - sx;
		water(ctx, gx, gy, cell);
		int cx = (mx - gx) / cell, cy = (my - gy) / cell;
		boolean in = mx >= gx && my >= gy && cx < 10 && cy < 10;
		for (int k = 0; k < 5; k++) {
			if (k == holding) continue;
			ship(ctx, gx, gy, cell, fleet[k * 3], fleet[k * 3 + 1], fleet[k * 3 + 2] == 1, k, SHIP[k + 1]);
		}
		if (holding >= 0 && in) {
			int[] t = with(cx, cy);
			boolean ok = Battleship.fits(t);
			ship(ctx, gx, gy, cell, t[holding * 3], t[holding * 3 + 1], down, holding, ok ? 0xFF7CE07C : 0xFFFF6060);
		}
		area(gx, gy, cell * 10, cell * 10, () -> {
			int ax = (mx - gx) / cell, ay = (my - gy) / cell;
			if (holding >= 0) { int[] t = with(ax, ay); if (Battleship.fits(t)) { fleet = t; holding = -1; } return; }
			for (int k = 0; k < 5; k++) for (int i = 0; i < Battleship.SHIPS[k]; i++) {
				boolean d = fleet[k * 3 + 2] == 1;
				if (fleet[k * 3] + (d ? 0 : i) == ax && fleet[k * 3 + 1] + (d ? i : 0) == ay) { holding = k; down = d; return; }
			}
		});
		ctx.drawText(tr, "Your fleet", sx, gy, TXT, true);
		int py = gy + 12 + para(ctx, "Click a ship to move it. Right-click or R turns it.", sx, gy + 12, sw, MUT, 5) + 6;
		btn(ctx, sx, py, Math.min(sw, 110), 18, "Shuffle", null, 0, () -> { fleet = Battleship.random(new java.util.Random()); holding = -1; });
		btn(ctx, sx, py + 22, Math.min(sw, 110), 20, "Ready", null, Theme.ACC, holding >= 0 ? null : () -> { JsonObject a = new JsonObject(); JsonArray l = new JsonArray(); for (int f : fleet) l.add(f); a.add("ships", l); Games.act(a); });
		if (Wire.bool(v.v, "r" + (1 - v.seat))) text(ctx, v.seats.get(1 - v.seat) + " is ready", sx, py + 48, sw, Theme.GOOD);
	}

	private static int[] with(int cx, int cy) {
		int[] t = fleet.clone();
		int len = Battleship.SHIPS[holding];
		t[holding * 3] = down ? cx : Math.max(0, Math.min(10 - len, cx));
		t[holding * 3 + 1] = down ? Math.max(0, Math.min(10 - len, cy)) : cy;
		t[holding * 3 + 2] = down ? 1 : 0;
		return t;
	}

	private static void ship(DrawContext ctx, int gx, int gy, int cell, int sx, int sy, boolean d, int k, int col) {
		int len = Battleship.SHIPS[k], px = gx + sx * cell + 1, py = gy + sy * cell + 1, ex = px + (d ? cell : cell * len) - 2, ey = py + (d ? cell * len : cell) - 2;
		ctx.fill(px + 1, py + 2, ex + 1, ey + 2, 0x60000000);
		ctx.fill(px + 1, py, ex - 1, ey, col);
		ctx.fill(px, py + 1, ex, ey - 1, col);
		ctx.fill(px + 1, py, ex - 1, py + 1, 0x60FFFFFF);
		for (int i = 0; i < len; i++) Circles.disc(ctx, px + (d ? cell / 2f - 1 : i * cell + cell / 2f - 1), py + (d ? i * cell + cell / 2f - 1 : cell / 2f - 1), cell * 0.16f, 0x70000000);
	}

	@Override
	boolean click(double cx, double cy, int button) {
		if (button == 1 && holding >= 0) { down = !down; return true; }
		return false;
	}

	boolean keys(KeyInput k) {
		if (k.key() == GLFW.GLFW_KEY_R && holding >= 0) { down = !down; return true; }
		return false;
	}

	// ------------------------------------------------------------------ poker

	private static final String[] RANK = {"2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K", "A"}, SUIT = {"♣", "♦", "♥", "♠"};

	private void card(DrawContext ctx, float cx, float cy, int c, float sc) {
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(cx, cy);
		m.scale(sc, sc);
		ctx.fill(1, 2, 21, 30, 0x60000000);
		ctx.fill(1, 0, 19, 28, 0xFF101014);
		ctx.fill(0, 1, 20, 27, 0xFF101014);
		if (c < 0) {
			ctx.fill(1, 1, 19, 27, Theme.mix(Theme.ACC, 0xFF000000, 0.35f));
			for (int i = 0; i < 4; i++) for (int j = 0; j < 6; j++) if ((i + j) % 2 == 0) ctx.fill(2 + i * 4, 2 + j * 4, 6 + i * 4, 6 + j * 4, 0x30FFFFFF);
		} else {
			ctx.fillGradient(1, 1, 19, 27, 0xFFFFFFFF, 0xFFE4E2DC);
			int col = (c & 3) == 1 || (c & 3) == 2 ? 0xFFC82F2F : 0xFF1C1C22;
			ctx.drawText(tr, RANK[c >> 2], 3, 3, col, false);
			ctx.drawText(tr, SUIT[c & 3], 10, 16, col, false);
		}
		m.popMatrix();
	}

	private void poker(DrawContext ctx, Games.View v, int top, int ah) {
		JsonArray ps = v.v.getAsJsonArray("p");
		if (ps == null) return;
		int bar = v.seat >= 0 && v.result == null ? 26 : 0, th = ah - bar, tx = x + 6, tw = w - 12, cx = x + w / 2, cy = top + th / 2;
		// the table: green felt with a wooden rim
		int rx = Math.min(tw / 2 - 46, 230), ry = th / 2 - 34;
		oval(ctx, cx, cy, rx + 7, ry + 7, 0xFF2A1A10);
		oval(ctx, cx, cy, rx + 5, ry + 5, 0xFF6B4426);
		oval(ctx, cx, cy, rx, ry, 0xFF14532D);
		oval(ctx, cx, cy, rx - 5, ry - 4, 0xFF1A6B3A);
		boolean tight = ry < 95; // a small window: your cards reach far up the table
		int[] bd = Engine.ints(v.v, "bd");
		float in = Theme.in(v.at, 260);
		int old = v.before == null ? 0 : Engine.ints(v.before, "bd").length;
		for (int i = 0; i < 5; i++) {
			float px = cx - 58 + i * 24, py = cy - (tight ? 26 : 18);
			if (i < bd.length) card(ctx, px, py - (i >= old && old < bd.length ? (1 - in) * 22 : 0), bd[i], 1);
			else ctx.fill((int) px + 1, (int) py + 1, (int) px + 19, (int) py + 27, 0x20000000);
		}
		int pot = Wire.num(v.v, "pot", 0);
		if (tight) center(ctx, "Pot " + pot + "  ·  " + Wire.num(v.v, "bl", 0) / 2 + "/" + Wire.num(v.v, "bl", 0), cx, cy + 5, 0xFFFFE08A);
		else center(ctx, "Pot " + pot, cx, cy + 15, 0xFFFFE08A);
		if (!tight) center(ctx, "Blinds " + Wire.num(v.v, "bl", 0) / 2 + "/" + Wire.num(v.v, "bl", 0), cx, cy + 25, 0xA0FFFFFF);
		int n = ps.size(), me = Math.max(0, v.seat), dealer = Wire.num(v.v, "d", -1);
		for (int i = 0; i < n; i++) {
			double a = Math.PI / 2 + (i - me) * 2 * Math.PI / n;
			int sx = cx + (int) (Math.cos(a) * (rx + 4)), sy = cy + (int) (Math.sin(a) * (ry + 8));
			seat(ctx, v, ps.get(i).getAsJsonObject(), i, sx, sy, dealer == i);
			int bet = Wire.num(ps.get(i).getAsJsonObject(), "b", 0);
			if (bet > 0 && i == me) chips(ctx, cx + 38, cy + (int) (ry * 0.6), bet);
			else if (bet > 0) chips(ctx, cx + (int) (Math.cos(a) * rx * 0.66), cy + (int) (Math.sin(a) * ry * 0.6), bet);
		}
		if (bar == 0) return;
		JsonObject mine = ps.get(v.seat).getAsJsonObject();
		int by = top + ah - 20;
		if (v.turn != v.seat) { center(ctx, Wire.num(v.v, "st", 0) == 4 ? "Next hand in a moment..." : Wire.bool(mine, "o") ? "You're out of chips" : Wire.bool(mine, "f") ? "You folded" : "", cx, by + 5, MUT); return; }
		int hi = Wire.num(v.v, "hi", 0), bet = Wire.num(mine, "b", 0), chips = Wire.num(mine, "c", 0), owe = Math.min(chips, hi - bet), all = bet + chips, low = Math.min(all, hi + Wire.num(v.v, "mr", 20));
		String k = Wire.num(v.v, "hn", 0) + "/" + Wire.num(v.v, "st", 0) + "/" + hi;
		if (!k.equals(raiseKey)) { raiseKey = k; raiseTo = low; }
		raiseTo = Math.max(low, Math.min(all, raiseTo));
		int bw = Math.min(74, (w - 20) / 6), px = cx - (bw * 3 + 8 + 100) / 2;
		btn(ctx, px, by, bw, 20, "Fold", null, 0xFFB04040, () -> move("fold", 0));
		btn(ctx, px + bw + 4, by, bw, 20, owe <= 0 ? "Check" : "Call " + owe, null, 0xFF3F9A55, () -> move("call", 0));
		if (chips > owe) {
			btn(ctx, px + 2 * (bw + 4), by, bw, 20, raiseTo >= all ? "All in" : (hi == 0 ? "Bet " : "Raise ") + raiseTo, null, Theme.ACC, () -> move("raise", raiseTo));
			int qx = px + 3 * (bw + 4);
			int step = Math.max(10, Wire.num(v.v, "bl", 20));
			btn(ctx, qx, by, 18, 20, "−", null, 0, () -> raiseTo -= step);
			btn(ctx, qx + 20, by, 18, 20, "+", null, 0, () -> raiseTo += step);
			btn(ctx, qx + 40, by, 28, 20, "Pot", null, 0, () -> raiseTo = hi + pot);
			btn(ctx, qx + 70, by, 28, 20, "All", null, 0, () -> raiseTo = all);
		}
	}

	private static void move(String m, int to) {
		JsonObject a = new JsonObject();
		a.addProperty("m", m);
		if (to > 0) a.addProperty("to", to);
		Games.act(a);
	}

	private void chips(DrawContext ctx, int cx, int cy, int v) {
		int[] col = {0xFFD84B4B, 0xFF4B7DD8, 0xFF3FA05A, 0xFF22222A};
		int n = Math.min(4, 1 + (int) Math.log10(Math.max(1, v / 10.0)));
		for (int i = 0; i < n; i++) { Circles.disc(ctx, cx, cy - i * 2, 5, 0xFF0E0E10); Circles.disc(ctx, cx, cy - i * 2, 4.4f, col[i]); Circles.ring(ctx, cx, cy - i * 2, 2.8f, 0.8f, 0xC0FFFFFF); }
		ctx.drawText(tr, String.valueOf(v), cx + 8, cy - 5, 0xFFFFFFFF, true);
	}

	private void seat(DrawContext ctx, Games.View v, JsonObject p, int i, int sx, int sy, boolean dealer) {
		boolean out = Wire.bool(p, "o"), fold = Wire.bool(p, "f"), turn = v.turn == i, won = Wire.num(p, "w", 0) > 0;
		int sw = 84, x0 = Math.max(x, Math.min(x + w - sw, sx - sw / 2)), y0 = sy - 12;
		int[] h2 = Engine.ints(p, "h");
		if (!out && !fold) {
			float cy2 = sy > y + h / 2 ? y0 - 24 : y0 + 23;
			float sc = i == v.seat ? 1 : 0.8f;
			card(ctx, x0 + sw / 2f - 21 * sc, cy2, h2.length == 2 ? h2[0] : -1, sc);
			card(ctx, x0 + sw / 2f + 1, cy2, h2.length == 2 ? h2[1] : -1, sc);
		}
		if (won) ctx.fill(x0 - 2, y0 - 2, x0 + sw + 2, y0 + 26, Theme.acc(150));
		if (turn && Theme.moves()) ctx.fill(x0 - 1, y0 - 1, x0 + sw + 1, y0 + 25, Theme.acc(120 + (int) (90 * Math.sin(System.currentTimeMillis() / 220.0))));
		Theme.card(ctx, x0, y0, x0 + sw, y0 + 24, turn ? 1 : 0);
		if (i < v.uuids.size()) head(ctx, v.uuids.get(i), x0 + 4, y0 + 5, 14);
		text(ctx, i == v.seat ? "You" : i < v.seats.size() ? v.seats.get(i) : "?", x0 + 21, y0 + 4, sw - 25 - (dealer ? 10 : 0), out || fold ? DIM : TXT);
		String s2 = won ? "+" + Wire.num(p, "w", 0) + (p.has("s") ? " " + Wire.str(p, "s", "") : "") : out ? "out" : p.has("s") ? Wire.str(p, "s", "") : String.valueOf(Wire.num(p, "c", 0)) + (fold ? "  folded" : "");
		text(ctx, s2, x0 + 21, y0 + 14, sw - 24, won ? Theme.GOOD : 0xFFFFE08A);
		if (dealer) { Circles.disc(ctx, x0 + sw - 8, y0 + 8, 5, 0xFFF4F4F4); ctx.drawText(tr, "D", x0 + sw - 10, y0 + 5, 0xFF202024, false); }
	}

	private static void oval(DrawContext ctx, int cx, int cy, int rx, int ry, int col) {
		// a rounded table: a box with two round ends
		int r = Math.min(rx, ry);
		var m = ctx.getMatrices();
		Circles.disc(ctx, cx - rx + r, cy, r, col);
		Circles.disc(ctx, cx + rx - r, cy, r, col);
		ctx.fill(cx - rx + r, cy - r, cx + rx - r, cy + r, col);
	}

	// ------------------------------------------------------------------ watching chess

	private void chess(DrawContext ctx, Games.View v, int top, int ah) {
		int[] b = Engine.ints(v.v, "b");
		if (b.length != 64) { center(ctx, "Waiting for the board...", x + w / 2, top + ah / 2, MUT); return; }
		int sq = Math.min((w - 130) / 8, (ah - 8) / 8), bx = x + 4, by = top + 4;
		board(ctx, bx, by, sq);
		int lf = Wire.num(v.v, "lf", -1), lt = Wire.num(v.v, "lt", -1);
		float glide = Theme.in(v.at, 180);
		for (int i = 0; i < 64; i++) {
			int px = bx + i % 8 * sq, py = by + i / 8 * sq;
			if (i == lf || i == lt) ctx.fill(px, py, px + sq, py + sq, Theme.acc(0x50));
		}
		for (int i = 0; i < 64; i++) {
			if (b[i] == 0) continue;
			int px = bx + i % 8 * sq, py = by + i / 8 * sq;
			if (i == lt && lf >= 0) { px += Math.round((lf % 8 - i % 8) * sq * (1 - glide)); py += Math.round((lf / 8 - i / 8) * sq * (1 - glide)); }
			s.piece(ctx, Math.abs(b[i]), b[i] > 0, px, py, sq);
		}
		int sx = bx + sq * 8 + 12, sw = x + w - sx;
		long run = v.result == null ? System.currentTimeMillis() - v.at : 0;
		player(ctx, v, 1, sx, by, sw, time(Wire.lng(v.v, "bl", 0) - (v.turn == 1 ? run : 0)), 0xFF22222A);
		player(ctx, v, 0, sx, by + sq * 8 - 24, sw, time(Wire.lng(v.v, "w", 0) - (v.turn == 0 ? run : 0)), 0xFFF0E6D6);
		if (v.result != null) para(ctx, v.result, sx, by + 34, sw, Theme.WARN, 3);
	}

	private static String time(long ms) { long t = Math.max(0, ms / 1000); return t / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", t % 60); }
}
