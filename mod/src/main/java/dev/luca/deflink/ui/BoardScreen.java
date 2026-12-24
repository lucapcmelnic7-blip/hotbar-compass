package dev.luca.deflink.ui;

import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.team.Boards;
import dev.luca.deflink.team.Images;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.Arrays;

/** Draw together: one board, everyone's pens. */
class BoardScreen extends PanelScreen {
	private static final int[] COLORS = {0xF2F2F2, 0x9AA0AC, 0xFF5555, 0xFF9A3C, 0xFFE14A, 0x6BDB6B, 0x4FD0E0, 0x5C8DFF, 0xB06BFF, 0xFF8AC8, 0x8A5A3A, 0x0C0D10};
	private static final int[] SIZES = {3, 6, 12, 26};
	private static int color = 0, size = 1;
	private static boolean rubber;

	private final String id;
	private final String ch = TeamStore.get().openChat;
	private Boards.Board b;
	private boolean online;
	private int cx, cy, cw, chh;
	private int[] pts = new int[1200];
	private int n;
	private String strokeId;
	private boolean erasing;
	private Boards.Stroke mine;
	private long liveAt;
	private int liveN;

	BoardScreen(Screen parent, String id) { super("Drawing board", parent, 940, 640); this.id = id; b = Boards.get(id); }

	@Override
	protected void init() {
		super.init();
		int aw = pw - 20, ah = ph - 28 - 8 - 30;
		float k = Math.min(aw / (float) Boards.W, ah / (float) Boards.H);
		cw = Math.round(Boards.W * k); chh = Math.round(Boards.H * k);
		cx = px + (pw - cw) / 2; cy = py + 33 + (ah - chh) / 2;
		int by = py + ph - 26, bw = pw >= 520 ? 58 : 38, x = px + pw - 10 - bw;
		button(x, by, bw, "Close", this::close);
		button(x -= bw + 3, by, bw, pw >= 520 ? "As picture" : "Send", this::sendPicture);
		if (b.by.equals(TeamStore.get().myUuid()) || TeamStore.get().isAdmin()) button(x -= bw + 3, by, bw, "Clear", () -> client.setScreen(new ConfirmScreen(ok -> { if (ok) Boards.send("clear", id, null); client.setScreen(this); }, Text.literal("Wipe the board?"), Text.literal("Everyone's lines go."))));
		button(x - bw - 3, by, bw, "Undo", () -> Boards.send("undo", id, null));
		if (!online && TeamClient.get().isOnline()) { online = true; Boards.open(id); }
	}

	@Override
	public void tick() {
		super.tick();
		boolean on = TeamClient.get().isOnline();
		if (on && !online) Boards.open(id); // back after the line broke: catch up
		online = on;
		b = Boards.get(id);
		if (b.gone) { TeamStore.get().notice("This drawing was deleted"); close(); }
	}

	@Override
	public void removed() {
		finish();
		if (online) Boards.close(id);
		online = false;
	}

	private void sendPicture() {
		if (!TeamClient.get().isOnline()) return;
		Images.sendPixels(ch, b.pixels(), Boards.W, Boards.H, "sent a drawing");
		TeamStore.get().notice("Sent the drawing as a picture");
		close();
	}

	// ------------------------------------------------------------------ drawing

	private boolean onBoard(double x, double y) { return x >= cx && x < cx + cw && y >= cy && y < cy + chh; }

	private void point(double mx, double my) {
		int x = (int) Math.round((mx - cx) / cw * Boards.W * Boards.PER), y = (int) Math.round((my - cy) / chh * Boards.H * Boards.PER);
		x = Math.max(-100, Math.min(Boards.W * Boards.PER + 100, x)); y = Math.max(-100, Math.min(Boards.H * Boards.PER + 100, y));
		if (n > 0 && Math.abs(pts[n - 2] - x) + Math.abs(pts[n - 1] - y) < 5) return;
		pts[n++] = x; pts[n++] = y;
		mine = new Boards.Stroke(strokeId, TeamStore.get().myUuid(), erasing ? -1 : COLORS[color], SIZES[size] * (erasing ? 2 : 1), Arrays.copyOf(pts, n));
		if (n >= 1190) { int a = x, c = y; finish(); begin(); pts[n++] = a; pts[n++] = c; } // a very long line goes in pieces
		long now = System.currentTimeMillis();
		if (mine != null && now - liveAt > 90 && n != liveN) { liveAt = now; liveN = n; Boards.live(b, mine); }
	}

	private void begin() { n = 0; liveN = 0; strokeId = Boards.strokeId(); }

	private void finish() {
		if (mine != null && n >= 2) Boards.draw(b, mine);
		mine = null;
		strokeId = null;
		n = 0;
	}

	@Override
	public boolean mouseClicked(Click c, boolean twice) {
		if (super.mouseClicked(c, twice)) return true;
		double x = c.x(), y = c.y();
		if (onBoard(x, y) && c.button() <= 1) {
			if (!TeamClient.get().isOnline() || !b.loaded) return true;
			finish();
			erasing = rubber || c.button() == 1;
			begin();
			point(x, y);
			return true;
		}
		int ty = py + ph - 24;
		if (y >= ty && y < ty + 16) {
			for (int i = 0; i < COLORS.length; i++) if (x >= swatch(i) && x < swatch(i) + step()) { color = i; rubber = false; return true; }
			for (int i = 0; i <= SIZES.length; i++) if (x >= pen(i) && x < pen(i) + 15) { if (i == SIZES.length) rubber = !rubber; else size = i; return true; }
		}
		return false;
	}

	@Override
	public boolean mouseDragged(Click c, double dx, double dy) {
		if (strokeId == null) return super.mouseDragged(c, dx, dy);
		point(c.x(), c.y());
		return true;
	}

	@Override
	public boolean mouseReleased(Click c) {
		if (strokeId != null) { finish(); return true; }
		return super.mouseReleased(c);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		size = Math.max(0, Math.min(SIZES.length - 1, size + (int) Math.signum(v)));
		return true;
	}

	// ------------------------------------------------------------------ picture

	private int step() { return pw >= 520 ? 15 : 10; }
	private int swatch(int i) { return px + 10 + i * step(); }
	private int pen(int i) { return swatch(COLORS.length) + 5 + i * 16; }

	@Override
	public void render(DrawContext ctx, int mx, int my, float d) {
		super.render(ctx, mx, my, d);
		String who = b.name.isEmpty() ? "" : b.name;
		ctx.drawText(textRenderer, textRenderer.trimToWidth(who, pw - 160), px + pw - 10 - Math.min(pw - 160, textRenderer.getWidth(who)), py + 10, DIM, false);
		ctx.fill(cx - 1, cy - 1, cx + cw + 1, cy + chh + 1, 0xFF000000);
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, b.picture(mine), cx, cy, 0f, 0f, cw, chh, Boards.W, Boards.H, Boards.W, Boards.H);
		if (!b.loaded) ctx.drawCenteredTextWithShadow(textRenderer, TeamClient.get().isOnline() ? "Loading..." : "Not connected", cx + cw / 2, cy + chh / 2, MUT);
		else if (b.strokes.isEmpty() && mine == null && b.live.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, "Draw with the left button, rub out with the right. Everyone in this chat can join in.", cx + cw / 2, cy + chh / 2, DIM);
		ctx.enableScissor(cx, cy, cx + cw, cy + chh);
		for (var e : b.live.entrySet()) {
			int[] p = e.getValue().p();
			int x = cx + p[p.length - 2] * cw / (Boards.W * Boards.PER), y = cy + p[p.length - 1] * chh / (Boards.H * Boards.PER);
			String t = TeamStore.get().nameOf(e.getKey());
			ctx.fill(x + 6, y - 12, x + 12 + textRenderer.getWidth(t), y, 0xB0000000);
			ctx.drawText(textRenderer, t, x + 9, y - 10, DeflinkScreen.nameColor(e.getKey()), false);
		}
		// how big the pen is
		if (onBoard(mx, my)) {
			boolean er = strokeId != null ? erasing : rubber;
			float r = SIZES[size] * (er ? 2 : 1) / 2f * cw / Boards.W;
			dev.luca.deflink.hud.Circles.ring(ctx, mx, my, Math.max(1.5f, r + 1), 1, er ? 0xC0FFFFFF : 0xC0000000 | COLORS[color]);
		}
		ctx.disableScissor();
		int ty = py + ph - 24;
		for (int i = 0; i < COLORS.length; i++) {
			boolean on = i == color && !rubber;
			int x = swatch(i), w = step() - 2;
			ctx.fill(x, ty, x + w, ty + 16, on ? 0xFFFFFFFF : 0xFF000000);
			ctx.fill(x + 1, ty + 1, x + w - 1, ty + 15, 0xFF000000 | COLORS[i]);
		}
		for (int i = 0; i <= SIZES.length; i++) {
			int x = pen(i);
			boolean on = i == SIZES.length ? rubber : i == size;
			ctx.fill(x, ty, x + 15, ty + 16, on ? Theme.acc(120) : 0x50000000);
			if (i < SIZES.length) dev.luca.deflink.hud.Circles.disc(ctx, x + 7.5f, ty + 8, 1.2f + i * 1.5f, 0xFFFFFFFF);
			else { ctx.fill(x + 3, ty + 5, x + 12, ty + 11, 0xFFFF9AB0); ctx.fill(x + 9, ty + 5, x + 12, ty + 11, 0xFFE8E8EE); }
		}
	}
}
