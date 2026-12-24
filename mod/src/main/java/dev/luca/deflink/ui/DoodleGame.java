package dev.luca.deflink.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Boards;
import dev.luca.deflink.team.Images;
import dev.luca.deflink.team.games.Games;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Doodle Phone on the games page: writing, drawing, guessing, and watching it all go wrong. */
final class DoodleGame {
	private final View o;
	private TextFieldWidget field;
	private String key = "";
	private long since;
	private final List<Boards.Stroke> lines = new ArrayList<>();
	private int color = 0, size = 1;
	private boolean rubber, erasing;
	private int[] pts = new int[1200];
	private int n;
	private boolean drawing, was;
	private int shownItems;
	private float off, offTo;

	DoodleGame(View o) { this.o = o; }

	private static String phase(Games.View v) { return v.on && v.v.has("ph") ? Wire.str(v.v, "ph", "") : ""; }
	private static String key(Games.View v) { return v.id + "/" + Wire.num(v.v, "step", 0) + "/" + phase(v) + "/" + Wire.num(v.v, "chain", 0); }

	/** Text fields belong to the page and are made when it opens. */
	void init(Games.View v) {
		field = null;
		String ph = phase(v);
		if (!ph.equals("write") && !ph.equals("guess")) return;
		int fw = Math.min(360, o.w - 70);
		field = o.s.field(o.x + (o.w - fw - 64) / 2, o.y + o.h - 24, fw, "", ph.equals("write") ? "Something to draw..." : "What is it?");
		field.setMaxLength(90);
		o.s.focusOn(field);
	}

	private void act(String k, com.google.gson.JsonElement e) { JsonObject a = new JsonObject(); a.add(k, e); Games.act(a); }

	private void sendText() {
		if (field == null || field.getText().isBlank()) return;
		act("t", new com.google.gson.JsonPrimitive(field.getText().trim()));
	}

	boolean key(net.minecraft.client.input.KeyInput k) {
		if (field == null || k.key() != GLFW.GLFW_KEY_ENTER && k.key() != GLFW.GLFW_KEY_KP_ENTER) return false;
		sendText();
		return true;
	}

	void draw(DrawContext ctx, Games.View v, int top, int ah) {
		String k = key(v), ph = phase(v);
		if (!k.equals(key)) {
			// a new task
			String step = k.substring(0, k.indexOf('/', k.indexOf('/') + 1));
			if (!key.startsWith(step + "/")) { since = System.currentTimeMillis(); lines.clear(); drawing = false; n = 0; }
			key = k;
			shownItems = 0;
			off = offTo = 0;
			o.mc.execute(() -> o.s.reopen());
			return;
		}
		int x = o.x, w = o.w, mid = x + w / 2;
		if (ph.equals("show")) { show(ctx, v, top, ah); return; }
		// how much time is left, and who is done
		int secs = Wire.num(v.v, "secs", 60);
		float left = Math.max(0, secs - (System.currentTimeMillis() - since) / 1000f);
		ctx.fill(x, top, x + w, top + 2, 0x30FFFFFF);
		ctx.fill(x, top, x + Math.round(w * left / secs), top + 2, left < 10 ? Theme.BAD : Theme.ACC);
		JsonArray done = v.v.getAsJsonArray("done");
		int hx = x;
		for (int i = 0; done != null && i < v.uuids.size() && i < done.size(); i++) {
			boolean d = done.get(i).getAsBoolean();
			View.head(ctx, v.uuids.get(i), hx, top + 6, 12);
			if (!d) ctx.fill(hx, top + 6, hx + 12, top + 18, 0xA0101218); else ctx.fill(hx, top + 19, hx + 12, top + 20, Theme.GOOD);
			hx += 15;
		}
		o.right(ctx, (int) Math.ceil(left) + "s", x + w, top + 8, left < 10 ? Theme.BAD : View.MUT);
		int y = top + 24, h = ah - 24;
		switch (ph) {
			case "write" -> {
				o.center(ctx, "Write something for your friends to draw", mid, y + h / 2 - 30, View.TXT);
				o.center(ctx, "Strange is good.", mid, y + h / 2 - 17, View.DIM);
				ok(ctx);
			}
			case "guess" -> {
				o.center(ctx, "What is this?", mid, y, View.TXT);
				int ph2 = h - 42, pw = Math.min(w, ph2 * Boards.W / Boards.H);
				picture(ctx, v.v.getAsJsonObject("last"), "guess" + k, mid - pw / 2, y + 12, pw, pw * Boards.H / Boards.W);
				ok(ctx);
			}
			case "draw" -> canvas(ctx, v, y, h);
			default -> {
				o.center(ctx, v.seat < 0 ? "They're busy. You'll see everything at the end." : "Done! Waiting for the others" + ".".repeat((int) (System.currentTimeMillis() / 500 % 4)), mid, y + h / 2 - 12, View.TXT);
				if (v.seat >= 0) o.btn(ctx, mid - 50, y + h / 2 + 6, 100, 18, "Change it", null, 0, () -> act("undo", new com.google.gson.JsonPrimitive(true)));
			}
		}
	}

	private void ok(DrawContext ctx) {
		if (field != null) o.btn(ctx, field.getX() + field.getWidth() + 4, o.y + o.h - 24, 60, 19, "Done", null, field.getText().isBlank() ? 0 : Theme.ACC, this::sendText);
	}

	// ------------------------------------------------------------------ drawing

	private void canvas(DrawContext ctx, Games.View v, int y, int h) {
		int x = o.x, w = o.w, mid = x + w / 2;
		String task = Wire.str(v.v.getAsJsonObject("last"), "t", "?");
		ctx.drawCenteredTextWithShadow(o.tr, o.tr.trimToWidth("Draw: " + task, w), mid, y, Theme.ACC);
		int ch = h - 34, cw = Math.min(w, ch * Boards.W / Boards.H);
		ch = cw * Boards.H / Boards.W;
		int cx = mid - cw / 2, cy = y + 11;
		Boards.Board b = Boards.paper("mine");
		if (b.strokes.size() != lines.size()) b.show(lines);
		boolean on = o.mx >= cx && o.mx < cx + cw && o.my >= cy && o.my < cy + ch;
		long win = o.mc.getWindow().getHandle();
		boolean l = GLFW.glfwGetMouseButton(win, 0) == GLFW.GLFW_PRESS, r = GLFW.glfwGetMouseButton(win, 1) == GLFW.GLFW_PRESS, down = l || r;
		if (down && !was && on && ints() < 15_000) { drawing = true; n = 0; erasing = rubber || r; }
		if (drawing && down) {
			double k = o.mc.getWindow().getScaleFactor();
			double px = o.mc.mouse.getX() / k, py = o.mc.mouse.getY() / k;
			int bx = (int) ((px - cx) / cw * Boards.W * Boards.PER), by = (int) ((py - cy) / ch * Boards.H * Boards.PER);
			if ((n == 0 || Math.abs(pts[n - 2] - bx) + Math.abs(pts[n - 1] - by) > 9) && n < 1198) { pts[n++] = Math.max(-100, Math.min(2660, bx)); pts[n++] = Math.max(-100, Math.min(1700, by)); }
		}
		Boards.Stroke now = drawing && n > 0 ? new Boards.Stroke("", "", erasing ? -1 : BoardScreen.COLORS[color], BoardScreen.SIZES[size] * (erasing ? 2 : 1), Arrays.copyOf(pts, n)) : null;
		if (drawing && (!down || n >= 1198)) { if (now != null) { lines.add(now); b.add(now); } drawing = false; now = null; }
		was = down;
		ctx.fill(cx - 1, cy - 1, cx + cw + 1, cy + ch + 1, 0xFF000000);
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, b.picture(now), cx, cy, 0f, 0f, cw, ch, Boards.W, Boards.H, Boards.W, Boards.H);
		// colours, pens
		int ty = o.y + o.h - 18, step = w >= 430 ? 15 : 11, tx = x;
		for (int i = 0; i < BoardScreen.COLORS.length; i++) {
			int q = i, sx = tx + i * step;
			ctx.fill(sx, ty, sx + step - 2, ty + 16, i == color && !rubber ? 0xFFFFFFFF : 0xFF000000);
			ctx.fill(sx + 1, ty + 1, sx + step - 3, ty + 15, 0xFF000000 | BoardScreen.COLORS[i]);
			o.area(sx, ty, step, 16, () -> { color = q; rubber = false; });
		}
		tx += BoardScreen.COLORS.length * step + 4;
		for (int i = 0; i < 5; i++) {
			int q = i, sx = tx + i * 16;
			ctx.fill(sx, ty, sx + 15, ty + 16, (i == 4 ? rubber : i == size) ? Theme.acc(120) : 0x50000000);
			if (i < 4) dev.luca.deflink.hud.Circles.disc(ctx, sx + 7.5f, ty + 8, 1.2f + i * 1.5f, 0xFFFFFFFF);
			else { ctx.fill(sx + 3, ty + 5, sx + 12, ty + 11, 0xFFFF9AB0); ctx.fill(sx + 9, ty + 5, sx + 12, ty + 11, 0xFFE8E8EE); }
			o.area(sx, ty, 15, 16, () -> { if (q == 4) rubber = !rubber; else size = q; });
		}
		int bw = Math.min(58, (x + w - tx - 90) / 2);
		o.btn(ctx, x + w - bw, ty - 1, bw, 18, "Done", null, lines.isEmpty() ? 0 : Theme.ACC, lines.isEmpty() ? null : () -> { JsonArray a = new JsonArray(); for (Boards.Stroke s : lines) a.add(s.json()); act("s", a); });
		o.btn(ctx, x + w - bw * 2 - 4, ty - 1, bw, 18, "Undo", null, 0, lines.isEmpty() ? null : () -> { lines.remove(lines.size() - 1); b.show(lines); });
	}

	private int ints() { int k = 0; for (Boards.Stroke s : lines) k += s.p().length; return k; }

	private static Boards.Board board(JsonObject it, String id) {
		Boards.Board b = Boards.paper(id);
		if (!it.has("s")) return b;
		JsonArray a = it.getAsJsonArray("s");
		if (b.strokes.size() != a.size()) { List<Boards.Stroke> l = new ArrayList<>(); for (JsonElement e : a) l.add(Boards.Stroke.read(e.getAsJsonObject())); b.show(l); }
		return b;
	}

	private void picture(DrawContext ctx, JsonObject it, String id, int px, int py, int pw, int ph) {
		if (it == null) return;
		ctx.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF000000);
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, board(it, id).picture(null), px, py, 0f, 0f, pw, ph, Boards.W, Boards.H, Boards.W, Boards.H);
	}

	// ------------------------------------------------------------------ what became of it

	private void show(DrawContext ctx, Games.View v, int top, int ah) {
		int x = o.x, w = o.w, c = Wire.num(v.v, "chain", 0);
		JsonArray items = v.v.getAsJsonArray("items");
		String owner = c < v.seats.size() ? v.seats.get(c) : "?";
		o.center(ctx, owner + "'s sentence", x + w / 2, top + 2, Theme.ACC);
		o.right(ctx, c + 1 + " of " + Wire.num(v.v, "n", 0), x + w, top + 2, View.DIM);
		int y0 = top + 14, vh = ah - 14 - 24, pw = Math.min(260, Math.min(w - 40, (vh - 16) * Boards.W / Boards.H)), ph = pw * Boards.H / Boards.W;
		int total = 0;
		for (JsonElement e : items) total += e.getAsJsonObject().has("s") ? ph + 20 : 32;
		if (items.size() != shownItems) { shownItems = items.size(); offTo = Math.max(0, total - vh); }
		off += (offTo - off) * (Theme.moves() ? 0.2f : 1);
		ctx.enableScissor(x, y0, x + w, y0 + vh);
		int y = y0 - Math.round(off) + Math.max(0, (vh - total) / 2), i = 0;
		for (JsonElement e : items) {
			JsonObject it = e.getAsJsonObject();
			int who = Wire.num(it, "who", 0);
			boolean pic = it.has("s"), rightSide = i % 2 == 1;
			String name = who < v.seats.size() ? v.seats.get(who) : "?", text = Wire.str(it, "t", "");
			int bw = pic ? pw : Math.min(w - 40, o.tr.getWidth(text) + 16), bx = rightSide ? x + w - 24 - bw : x + 24;
			View.head(ctx, who < v.uuids.size() ? v.uuids.get(who) : "gone0", rightSide ? x + w - 18 : x + 2, y + 11, 16);
			if (rightSide) o.right(ctx, name + (pic ? " drew" : i == 0 ? " wrote" : " saw"), x + w - 24, y, View.DIM); else o.text(ctx, name + (pic ? " drew" : i == 0 ? " wrote" : " saw"), bx, y, 200, View.DIM);
			if (pic) {
				String id = "show" + c + "_" + i;
				picture(ctx, it, id, bx, y + 10, pw, ph);
				if (o.over(bx, y + 10, pw, ph) && y + 10 > y0) o.btn(ctx, bx + pw - 74, y + ph - 10, 70, 16, "To the chat", null, 0, () -> { Images.sendPixels("team", board(it, id).pixels(), Boards.W, Boards.H, "Doodle Phone, by " + name); o.ts().notice("Sent to the team chat"); });
				y += ph + 20;
			} else {
				Theme.round(ctx, bx, y + 10, bx + bw, y + 28, 5, i == 0 ? Theme.acc(110) : 0x50000000, i == 0 ? Theme.acc(110) : 0x50000000);
				o.text(ctx, text, bx + 8, y + 15, bw - 12, 0xFFFFFFFF);
				y += 32;
			}
			i++;
		}
		ctx.disableScissor();
		if (v.result == null && v.seat >= 0) o.btn(ctx, x + w / 2 - 45, o.y + o.h - 19, 90, 18, "Go on", null, Theme.ACC, () -> act("next", new com.google.gson.JsonPrimitive(true)));
	}
}
