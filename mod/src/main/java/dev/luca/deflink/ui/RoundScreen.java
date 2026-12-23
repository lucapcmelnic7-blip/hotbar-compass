package dev.luca.deflink.ui;

import dev.luca.deflink.pvp.Fight;
import dev.luca.deflink.pvp.Fights;
import dev.luca.deflink.pvp.train.Training;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** After a training round: who won, how it went, and what next. */
public class RoundScreen extends Screen {
	private static final int GOOD = 0xFF6FE08A, BAD = 0xFFFF6B5E;
	private final Training.Result r = Training.result;
	private final long opened = System.currentTimeMillis();
	private record Btn(int x, int y, int w, int h, Runnable r) {}
	private final List<Btn> btns = new ArrayList<>();
	private final float[] hover = new float[4];

	public RoundScreen() { super(Text.literal("Round")); }

	@Override public boolean shouldPause() { return false; }
	@Override public void renderBackground(DrawContext ctx, int mx, int my, float d) { ctx.fill(0, 0, width, height, 0x66000000); }

	private Fight fight() { return Fights.LIST.isEmpty() || Fights.lastEnded < opened - 4000 ? null : Fights.get(Fights.lastId); }

	private void next() { close(); Training.nextRound(); }
	private void replay() { Fight f = fight(); if (f != null && f.scene != null && client != null) client.setScreen(new ReplayScreen(this, f, 0)); }

	@Override
	public void render(DrawContext ctx, int mx, int my, float delta) {
		super.render(ctx, mx, my, delta);
		if (r == null || !Training.over()) { close(); return; }
		Theme.frame();
		btns.clear();
		int w = Math.min(300, width - 20), h = 172, x = (width - w) / 2, y = Math.max(34, (height - h) / 2);
		Theme.body(ctx, x, y, x + w, y + h);
		var tr = textRenderer;
		PvpPages.face(ctx, Training.cast, x + 12, y + 12, 32);
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x + 54, y + 12);
		m.scale(1.6f, 1.6f);
		ctx.drawText(tr, r.won() ? "You won" : Training.cast.name + " won", 0, 0, r.won() ? GOOD : BAD, true);
		m.popMatrix();
		ctx.drawText(tr, "You " + Training.won + "  :  " + Training.lost + "  ·  " + Training.play.name + "  ·  " + Fight.clock(r.ticks() * 50), x + 54, y + 32, Theme.MUT, false);
		// side by side
		Fight f = fight();
		int e = f == null ? -1 : f.mainEnemy(), ry = y + 54, mid = x + w / 2;
		ctx.fill(x + 10, ry - 3, x + w - 10, ry - 2, 0x30FFFFFF);
		String[][] rows = {{"", "You", Training.cast.name}, {"Hits", "-", String.valueOf(r.botHits())}, {"Accuracy", "-", Math.round(100f * r.botHits() / Math.max(1, r.botSwings())) + "%"}, {"Crits", "-", String.valueOf(r.botCrits())}, {"Damage", "-", "-"}, {"Best combo", "-", "-"}};
		if (f != null && e > 0) {
			int hits = f.hits(0, -2), miss = f.self("misses");
			rows[1][1] = String.valueOf(hits);
			rows[2][1] = Math.round(100f * hits / Math.max(1, hits + miss)) + "%";
			rows[3][1] = String.valueOf(f.crits(0));
			rows[4][1] = Fight.hearts(f.damage(0, -2)); rows[4][2] = Fight.hearts(f.damage(e, 0));
			rows[5][1] = String.valueOf(f.combo(0)); rows[5][2] = String.valueOf(f.combo(e));
		}
		for (int i = 0; i < rows.length; i++) {
			int yy = ry + i * 12 + (i > 0 ? 2 : 0);
			ctx.drawText(tr, rows[i][0], x + 14, yy, Theme.MUT, false);
			ctx.drawText(tr, rows[i][1], mid + 20 - tr.getWidth(rows[i][1]) / 2, yy, i == 0 ? GOOD : 0xFFFFFFFF, false);
			ctx.drawText(tr, rows[i][2], x + w - 48 - tr.getWidth(rows[i][2]) / 2, yy, i == 0 ? Training.cast.color : 0xFFFFFFFF, false);
		}
		int by = y + h - 32, bw = (w - 32) / 3;
		btn(ctx, 0, x + 12, by, bw, "Next round", Theme.ACC, mx, my, this::next);
		btn(ctx, 1, x + 16 + bw, by, bw, "Watch replay", 0, mx, my, f != null && f.scene != null ? this::replay : null);
		btn(ctx, 2, x + 20 + 2 * bw, by, bw, "Settings", 0, mx, my, () -> { FightsView.open(4); client.setScreen(DeflinkScreen.open(true, DeflinkScreen.Tab.PVP)); });
		String t = "or Space";
		ctx.drawText(tr, t, x + 12 + (bw - tr.getWidth(t)) / 2, by - 11, Theme.DIM, false);
	}

	private void btn(DrawContext ctx, int i, int x, int y, int w, String t, int tint, int mx, int my, Runnable r) {
		boolean hot = r != null && mx >= x && mx < x + w && my >= y && my < y + 20;
		hover[i] += ((hot ? 1 : 0) - hover[i]) * 0.3f;
		int col = Theme.button(ctx, x, y, w, 20, hover[i], false, tint, r != null);
		ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + 6, col, true);
		if (r != null) btns.add(new Btn(x, y, w, 20, r));
	}

	@Override
	public boolean mouseClicked(Click c, boolean twice) {
		if (System.currentTimeMillis() - opened < 250) return true; // still swinging from the fight
		for (Btn b : btns) if (c.x() >= b.x && c.x() < b.x + b.w && c.y() >= b.y && c.y() < b.y + b.h) { b.r.run(); return true; }
		return super.mouseClicked(c, twice);
	}

	@Override
	public boolean keyPressed(KeyInput k) {
		if ((k.key() == GLFW.GLFW_KEY_SPACE || k.key() == GLFW.GLFW_KEY_ENTER) && System.currentTimeMillis() - opened > 400) { next(); return true; }
		return super.keyPressed(k);
	}

	/** Escape goes on too: there is nothing else to do in the arena. */
	@Override public void close() { if (client != null) client.setScreen(null); }
}
