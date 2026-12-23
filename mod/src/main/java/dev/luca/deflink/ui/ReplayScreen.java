package dev.luca.deflink.ui;

import dev.luca.deflink.pvp.Fight;
import dev.luca.deflink.pvp.Highlights;
import dev.luca.deflink.pvp.Stage3D;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** The fight again, in 3D: walk around it, look from above, or see it through anybody's eyes. */
public class ReplayScreen extends Screen {
	private static final int GOOD = 0xFF6FE08A, BAD = 0xFFFF6B5E, GOLD = 0xFFFFD24A;
	private enum Cam { AROUND, ABOVE, EYES }

	private final Screen parent;
	private final Fight f;
	private final Stage3D stage;
	private Cam cam = Cam.AROUND;
	/** Whom the camera follows (AROUND) or is (EYES); -1 = the middle of the fight. */
	private int who = -1;
	private float yaw = 35, pitch = 30, dist = 10, at;
	private double px, pz, tx, ty, tz;
	private boolean playing = true, ui = true, placed;
	private static final float[] SPEEDS = {0.25f, 0.5f, 1, 2, 4};
	private int speed = 2;
	private long last;
	private double near;
	private long frameMs = 16;
	private float heard;
	private int drag; // 1 = turning, 2 = the slider

	private record Btn(int x, int y, int w, int h, String t, boolean on, Runnable r) {}
	private final List<Btn> buttons = new ArrayList<>();

	public ReplayScreen(Screen parent, Fight f, int from) {
		super(Text.literal("Replay"));
		this.parent = parent;
		this.f = f;
		stage = new Stage3D(f);
		at = Math.max(0, Math.min(f.len, from));
	}

	@Override public boolean shouldPause() { return false; }
	@Override public void close() { if (client != null) client.setScreen(parent); }

	/** Screenshot test. */
	public void test(String c, int w, float t) { cam = Cam.valueOf(c); who = w; at = t; playing = false; if (cam == Cam.ABOVE) dist = 24; }

	public void close(float d) { dist = d; }

	private boolean here(int i) { return f.posAt(i, at) != null; }

	@Override
	public void renderBackground(DrawContext ctx, int mx, int my, float d) {
		boolean nether = f.dim.contains("nether"), end = f.dim.contains("end");
		ctx.fillGradient(0, 0, width, height, nether ? 0xFF3A0F10 : end ? 0xFF0C0A14 : 0xFF6FA5E8, nether ? 0xFF140506 : end ? 0xFF1C1828 : 0xFFC8DCF2);
	}

	private void camera() {
		// the middle of everybody who's there
		double x = 0, y = 0, z = 0; int n = 0;
		if (who >= 0 && here(who)) { double[] p = f.posAt(who, at); x = p[0]; y = p[1]; z = p[2]; n = 1; }
		else for (int i = 0; i < f.who.size(); i++) { double[] p = f.posAt(i, at); if (p == null || i > 0 && n > 0 && Math.hypot(p[0] - x / n, p[2] - z / n) > 48) continue; x += p[0]; y += p[1]; z += p[2]; n++; }
		if (n > 0) {
			x /= n; y /= n; z /= n;
			double k = placed ? Math.hypot(x - tx, z - tz) > 30 ? 1 : 1 - Math.exp(-frameMs / 130.0) : 1; // the same at any frame rate
			tx += (x - tx) * k; ty += (y - ty) * k; tz += (z - tz) * k;
			placed = true;
		}
		stage.time = (int) at;
		stage.exact = at;
		stage.eyes = -1;
		if (cam == Cam.EYES && who >= 0 && here(who)) {
			double[] p = f.posAt(who, at);
			float[] q = f.poseAt(who, at);
			stage.eyes = who;
			stage.cx = p[0]; stage.cz = p[2]; stage.cy = p[1] + (q != null && ((int) q[2] & Fight.SNEAK) != 0 ? 1.27 : 1.62);
			stage.yaw = q == null ? 0 : q[0]; stage.pitch = q == null ? 0 : q[1];
			stage.fov = 80;
			return;
		}
		float p = cam == Cam.ABOVE ? 89.9f : pitch, y0 = cam == Cam.ABOVE ? 180 : yaw;
		stage.fov = cam == Cam.ABOVE ? 45 : 65;
		stage.yaw = y0; stage.pitch = p;
		double ry = Math.toRadians(y0), rp = Math.toRadians(p), dd = cam == Cam.ABOVE ? dist * 1.6 : dist;
		if (cam == Cam.AROUND) {
			// never inside or behind a wall
			double free = stage.clear(tx + px, ty + 1, tz + pz, Math.sin(ry) * Math.cos(rp), Math.sin(rp), -Math.cos(ry) * Math.cos(rp), dist);
			near = near == 0 || !playing || free < near ? free : near + (free - near) * (1 - Math.exp(-frameMs / 250.0));
			dd = near;
		}
		stage.cx = tx + px + Math.sin(ry) * Math.cos(rp) * dd;
		stage.cy = ty + 1 + Math.sin(rp) * dd;
		stage.cz = tz + pz - Math.cos(ry) * Math.cos(rp) * dd;
	}

	@Override
	public void render(DrawContext ctx, int mx, int my, float delta) {
		super.render(ctx, mx, my, delta);
		Theme.frame();
		long now = System.currentTimeMillis();
		if (playing && last > 0) { at += (now - last) * SPEEDS[speed]; if (at >= f.len + 600) { at = f.len + 600; playing = false; } }
		frameMs = last == 0 ? 16 : Math.min(200, now - last);
		if (playing && SPEEDS[speed] <= 1) sounds();
		heard = at;
		last = now;
		move();
		camera();
		stage.aim(width, height);
		ctx.state.addSpecialElement(new Stage3D.Element(stage, 0, 0, width, height, null, new ScreenRect(0, 0, width, height)));
		ctx.createNewRootLayer();
		buttons.clear();
		labels(ctx);
		if (ui) bar(ctx, mx, my);
	}

	/** WASD moves the camera. */
	private void move() {
		if (cam == Cam.EYES || client == null) return;
		long w = client.getWindow().getHandle();
		double fw = (down(w, GLFW.GLFW_KEY_W) ? 1 : 0) - (down(w, GLFW.GLFW_KEY_S) ? 1 : 0), si = (down(w, GLFW.GLFW_KEY_D) ? 1 : 0) - (down(w, GLFW.GLFW_KEY_A) ? 1 : 0);
		if (fw == 0 && si == 0) return;
		double r = Math.toRadians(cam == Cam.ABOVE ? 180 : yaw), s = dist * 0.02;
		px += (-Math.sin(r) * fw - Math.cos(r) * si) * s;
		pz += (Math.cos(r) * fw - Math.sin(r) * si) * s;
	}
	private static boolean down(long w, int k) { return GLFW.glfwGetKey(w, k) == GLFW.GLFW_PRESS; }

	/** Hits sound the way they did. */
	private void sounds() {
		for (Fight.Ev e : f.ev) {
			if (e.t <= heard || e.t > at || at - heard > 400) continue;
			var s = e.k == 'p' ? net.minecraft.sound.SoundEvents.ITEM_TOTEM_USE : e.k == 's' ? net.minecraft.sound.SoundEvents.ITEM_SHIELD_BREAK.value()
				: e.k != 'h' ? null : e.s.contains("crystal") || e.s.contains("anchor") || e.s.contains("cart") || e.s.equals("boom") ? net.minecraft.sound.SoundEvents.ENTITY_GENERIC_EXPLODE.value()
				: e.s.contains("mace") && e.v > 6 ? net.minecraft.sound.SoundEvents.ITEM_MACE_SMASH_GROUND
				: (e.flags & Fight.CRIT) != 0 ? net.minecraft.sound.SoundEvents.ENTITY_PLAYER_ATTACK_CRIT : (e.flags & Fight.MELEE) != 0 ? net.minecraft.sound.SoundEvents.ENTITY_PLAYER_ATTACK_STRONG : e.s.contains("arrow") ? net.minecraft.sound.SoundEvents.ENTITY_ARROW_HIT_PLAYER : null;
			if (s != null) client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(s, 1, 0.35f));
		}
	}

	/** Where a blow landed: a star that opens and fades, golden for crits. */
	private void impact(DrawContext ctx, Fight.Ev e, double[] p, int age) {
		double[] s = stage.project(p[0], p[1] + 1.15, p[2], width, height);
		if (s == null || age > 260) return;
		boolean crit = (e.flags & Fight.CRIT) != 0;
		float k = age / 260f, size = (float) Math.min(70, (crit ? 330 : 230) / Math.max(1.5, s[2]));
		int a = (int) (255 * (1 - k)), c = a << 24 | (crit ? 0xFFC21A : 0xFFF6D8);
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate((float) s[0], (float) s[1]);
		m.rotate(e.t % 7 * 0.45f);
		int rays = crit ? 8 : 5;
		for (int i = 0; i < rays; i++) {
			m.pushMatrix();
			m.rotate((float) (i * 2 * Math.PI / rays));
			int from = Math.round(size * (0.25f + k * 0.75f)), to = Math.round(size * (0.55f + k * 0.8f));
			ctx.fill(from - 1, -2, Math.max(from + 1, to) + 1, 2, a / 2 << 24);
			ctx.fill(from, -1, Math.max(from + 1, to), 1, c);
			m.popMatrix();
		}
		m.popMatrix();
	}

	private int color(int i) { return i == 0 ? GOOD : f.who.get(i).side == Fight.ALLY ? 0xFF6FB8FF : BAD; }

	/** Names, hearts and damage numbers over the people. */
	private void labels(DrawContext ctx) {
		int t = (int) at;
		for (int i = 0; i < f.who.size(); i++) {
			if (i == stage.eyes) continue;
			double[] p = f.posAt(i, t);
			if (p == null) continue;
			double[] s = stage.project(p[0], p[1] + 2.25, p[2], width, height);
			if (s == null || s[2] > 90) continue;
			String n = f.who.get(i).name;
			float hp = f.hpAt(i, t);
			if (hp == 0) continue;
			int w = Math.max(40, textRenderer.getWidth(n) + 6), x = (int) s[0] - w / 2, y = (int) s[1] - 16;
			int hurt = 1000;
			for (Fight.Ev e : f.ev) if (e.k == 'h' && e.b == i && t >= e.t) hurt = Math.min(hurt, t - e.t);
			ctx.fill(x, y, x + w, y + (hp >= 0 ? 16 : 11), Theme.mix(0x90101014, 0xE0D83030, Math.max(0, 1 - hurt / 350f)));
			ctx.drawText(textRenderer, n, x + (w - textRenderer.getWidth(n)) / 2, y + 2, color(i), true);
			if (hp >= 0) Theme.bar(ctx, x + 2, y + 11, w - 4, 4, Math.min(1, hp / f.who.get(i).maxHp), hp > 12 ? GOOD : hp > 6 ? GOLD : BAD);
		}
		for (Fight.Ev e : f.ev) {
			int age = t - e.t;
			if (age < 0 || age > 900 || e.k != 'h' && e.k != 'p') continue;
			int i = e.k == 'h' ? e.b : e.a;
			double[] p = i < 0 || i == stage.eyes ? null : f.posAt(i, t);
			double[] s = p == null ? null : stage.project(p[0], p[1] + 1.5 + age / 900.0, p[2], width, height);
			if (s == null) continue;
			if (e.k == 'h' && (e.flags & Fight.MELEE) != 0) impact(ctx, e, p, age);
			if (e.k == 'p') View.item(ctx, View.item("minecraft:totem_of_undying"), (float) s[0] - 12, (float) s[1] - 12, 24);
			else if (e.v >= 0.5f) {
				String d = "-" + Math.round(e.v / 2 * 10) / 10f;
				if (d.endsWith(".0")) d = d.substring(0, d.length() - 2);
				boolean c = (e.flags & Fight.CRIT) != 0;
				ctx.drawText(textRenderer, c ? d + " crit" : d, (int) s[0] + 12, (int) s[1], (255 - age * 200 / 900) << 24 | (c ? 0xFFD24A : 0xFFFFFF), true);
			}
		}
		// through somebody's eyes: a crosshair and their health
		if (stage.eyes >= 0) {
			ctx.fill(width / 2 - 4, height / 2, width / 2 + 5, height / 2 + 1, 0xC0FFFFFF);
			ctx.fill(width / 2, height / 2 - 4, width / 2 + 1, height / 2 + 5, 0xC0FFFFFF);
			float hp = f.hpAt(stage.eyes, t);
			float[] q = f.poseAt(stage.eyes, t);
			if (hp >= 0) { Theme.bar(ctx, width / 2 - 45, height - 62, 90, 6, Math.min(1, hp / f.who.get(stage.eyes).maxHp), hp > 12 ? GOOD : hp > 6 ? GOLD : BAD); }
			if (q != null) { ItemStack st = heldOf((int) q[3] & 1023); View.item(ctx, st, width / 2f + 50, height - 68, 16); View.item(ctx, heldOf((int) q[3] >> 10 & 1023), width / 2f - 66, height - 68, 16); }
		}
	}

	private ItemStack heldOf(int n) { if (n <= 0 || n > f.held.size()) return ItemStack.EMPTY; String s = f.held.get(n - 1); return View.item(s.endsWith("*") ? s.substring(0, s.length() - 1) : s); }

	private int btn(DrawContext ctx, int mx, int my, int x, int y, int w, String t, boolean on, Runnable r) {
		boolean hv = mx >= x && mx < x + w && my >= y && my < y + 16;
		int c = Theme.button(ctx, x, y, w, 16, hv ? 1 : 0, false, on ? Theme.ACC : 0, true);
		String q = textRenderer.trimToWidth(t, w - 4);
		ctx.drawText(textRenderer, q, x + (w - textRenderer.getWidth(q)) / 2, y + 4, c, true);
		buttons.add(new Btn(x, y, w, 16, t, on, r));
		return x + w + 3;
	}

	private int sx() { return 12; }
	private int sw() { return width - 24; }

	private void bar(DrawContext ctx, int mx, int my) {
		int by = height - 40;
		ctx.fillGradient(0, by - 14, width, height, 0, 0xC0000000);
		ctx.fillGradient(0, 0, width, 30, 0xA0000000, 0);
		btn(ctx, mx, my, 6, 6, 44, "‹ Back", false, this::close);
		// cameras on the right
		int n = 2 + Math.min(4, f.who.size()), x = width - 6;
		for (int i = Math.min(4, f.who.size()) - 1; i >= 0; i--) {
			int k = i, w = Math.min(74, textRenderer.getWidth(f.who.get(i).name) + 10);
			x -= w;
			btn(ctx, mx, my, x, 6, w, f.who.get(i).name, cam == Cam.EYES && who == i, () -> { cam = Cam.EYES; who = k; });
			x -= 3;
		}
		String eyes = "Eyes of";
		x -= textRenderer.getWidth(eyes) + 3;
		if (width > 420) ctx.drawText(textRenderer, eyes, x, 10, 0xFFB4B6BE, true); else x += textRenderer.getWidth(eyes);
		x -= 56;
		btn(ctx, mx, my, x, 6, 52, "Above", cam == Cam.ABOVE, () -> { cam = Cam.ABOVE; who = -1; dist = Math.max(dist, 20); });
		x -= 55;
		btn(ctx, mx, my, x, 6, 52, "Around", cam == Cam.AROUND, () -> { cam = Cam.AROUND; who = -1; px = pz = 0; });
		ctx.drawText(textRenderer, textRenderer.trimToWidth(f.title(), Math.max(0, x - 64)), 56, 10, 0xFFFFFFFF, true);
		// the slider with what happened
		int y = by - 2, w = sw(), len = f.len + 600;
		ctx.fill(sx(), y, sx() + w, y + 5, 0xA0000000);
		ctx.fill(sx(), y, sx() + (int) (w * at / len), y + 5, Theme.ACC | 0xFF000000);
		for (Fight.Ev e : f.ev) if (e.k == 'p' || e.k == 'd') { int ex = sx() + (int) ((long) w * e.t / len); View.item(ctx, View.item(e.k == 'p' ? "minecraft:totem_of_undying" : "minecraft:skeleton_skull"), ex - 5, y - 11, 10); ctx.fill(ex, y, ex + 1, y + 5, color(Math.max(0, e.a))); }
		for (Highlights.Hit h : f.best) { int ex = sx() + (int) ((long) w * h.t() / len); ctx.fill(ex - 1, y - 2, ex + 2, y + 7, Highlights.color(h.kind().tier())); }
		int kx = sx() + (int) (w * at / len);
		ctx.fill(kx - 2, y - 2, kx + 2, y + 7, 0xFFFFFFFF);
		int bx = sx();
		bx = btn(ctx, mx, my, bx, by + 12, 44, playing ? "Pause" : "Play", true, this::toggle);
		bx = btn(ctx, mx, my, bx, by + 12, 18, "-", false, () -> speed = Math.max(0, speed - 1));
		String sp = SPEEDS[speed] < 1 ? SPEEDS[speed] + "x" : (int) SPEEDS[speed] + "x";
		ctx.drawText(textRenderer, sp, bx + (30 - textRenderer.getWidth(sp)) / 2, by + 16, 0xFFFFFFFF, true);
		bx = btn(ctx, mx, my, bx + 32, by + 12, 18, "+", false, () -> speed = Math.min(SPEEDS.length - 1, speed + 1));
		if (!f.best.isEmpty()) bx = btn(ctx, mx, my, bx, by + 12, 60, "Highlight", false, () -> { for (Highlights.Hit h : f.best) if (h.t() - 3000 > at + 100) { at = h.t() - 3000; playing = true; return; } at = Math.max(0, f.best.get(0).t() - 3000); playing = true; });
		ctx.drawText(textRenderer, Fight.clock((int) at) + " / " + Fight.clock(f.len), bx + 4, by + 16, 0xFFFFFFFF, true);
		String help = width > 620 ? "Drag to turn  ·  wheel to zoom  ·  WASD to move  ·  Space  ·  H hides this" : "";
		ctx.drawText(textRenderer, help, width - 12 - textRenderer.getWidth(help), by + 16, 0xFFB4B6BE, true);
	}

	private void toggle() { if (at >= f.len + 600) at = 0; playing = !playing; }

	@Override
	public boolean mouseClicked(Click c, boolean doubled) {
		for (Btn b : new ArrayList<>(buttons)) if (c.x() >= b.x && c.x() < b.x + b.w && c.y() >= b.y && c.y() < b.y + b.h) { b.r.run(); return true; }
		int y = height - 42;
		if (ui && c.y() >= y - 12 && c.y() < y + 10) { drag = 2; slide(c.x()); return true; }
		drag = 1;
		return true;
	}
	private void slide(double x) { at = (float) Math.max(0, Math.min(1, (x - sx()) / sw())) * (f.len + 600); }
	@Override public boolean mouseReleased(Click c) { drag = 0; return true; }
	@Override
	public boolean mouseDragged(Click c, double dx, double dy) {
		if (drag == 2) slide(c.x());
		else if (drag == 1) {
			if (cam == Cam.EYES) { cam = Cam.AROUND; yaw = stage.yaw; dist = 6; }
			if (cam == Cam.ABOVE) { px += dx * dist * 0.004; pz += dy * dist * 0.004; }
			else { yaw += (float) dx * 0.6f; pitch = Math.max(-10, Math.min(89, pitch + (float) dy * 0.6f)); }
		}
		return true;
	}
	@Override public boolean mouseScrolled(double mx, double my, double h, double v) { dist = (float) Math.max(2.5, Math.min(70, dist * (v > 0 ? 0.88 : 1.14))); return true; }

	@Override
	public boolean keyPressed(KeyInput k) {
		switch (k.key()) {
			case GLFW.GLFW_KEY_SPACE -> toggle();
			case GLFW.GLFW_KEY_LEFT -> at = Math.max(0, at - 2000);
			case GLFW.GLFW_KEY_RIGHT -> at = Math.min(f.len, at + 2000);
			case GLFW.GLFW_KEY_H -> ui = !ui;
			default -> { return super.keyPressed(k); }
		}
		return true;
	}
}
