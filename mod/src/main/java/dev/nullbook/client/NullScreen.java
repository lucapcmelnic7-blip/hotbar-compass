package dev.nullbook.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The book of Null, opened: a slow vortex of the void behind everything, stars drawn into it, the living as cards
 * hanging over it, and a page of coordinates. Choosing someone (or somewhere) and opening the way sends the same
 * commands the server already understands.
 */
public class NullScreen extends Screen {
	private static final int PLAYER_COST = 30, COORDS_COST = 20;

	// the palette of Null
	private static final int INK = 0xFF07020D, VIOLET = 0xFF8A3FFC, LILAC = 0xFFD9B8FF, DEEP = 0xFF2A0B4A, GOLD = 0xFFFFD27A;

	private final long born = System.nanoTime();
	private final Random rnd = Random.create();
	private final List<float[]> stars = new ArrayList<>();   // angle, radius, speed, size, twinkle phase
	private final List<float[]> sparks = new ArrayList<>();  // x, y, vx, vy, life, max
	private long lastFrame = System.nanoTime();

	private int tab = 0; // 0 = the living, 1 = a place
	private String chosen = null;
	private float scroll = 0, scrollTo = 0;
	private float pulse = 0;   // flares when you choose
	private float closing = -1;

	private TextFieldWidget fx, fy, fz;
	private int dim = 0; // 0 here, 1 overworld, 2 nether

	private final List<Hit> hits = new ArrayList<>();

	private record Hit(int x0, int y0, int x1, int y1, Runnable run) {
		boolean in(double x, double y) { return x >= x0 && x < x1 && y >= y0 && y < y1; }
	}

	public NullScreen() {
		super(Text.literal("Null"));
		for (int i = 0; i < 220; i++) stars.add(newStar(true));
	}

	private float[] newStar(boolean anywhere) {
		return new float[]{rnd.nextFloat() * 6.2832f, anywhere ? 30 + rnd.nextFloat() * 420 : 380 + rnd.nextFloat() * 80,
				0.25f + rnd.nextFloat() * 0.9f, rnd.nextFloat() < 0.15f ? 2 : 1, rnd.nextFloat() * 6.28f};
	}

	@Override public boolean shouldPause() { return false; }

	@Override
	protected void init() {
		int cx = width / 2, y = height / 2 + 2;
		fx = field(cx - 120, y, "X");
		fy = field(cx - 36, y, "Y");
		fz = field(cx + 48, y, "Z");
		var p = MinecraftClient.getInstance().player;
		if (p != null && fx.getText().isEmpty()) here();
		showFields();
		MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.55f, 0.8f));
		MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_END_PORTAL_FRAME_FILL, 0.6f, 0.35f));
	}

	private TextFieldWidget field(int x, int y, String hint) {
		TextFieldWidget f = new TextFieldWidget(textRenderer, x, y, 72, 18, Text.literal(hint));
		f.setMaxLength(9);
		f.setTextPredicate(s -> s.matches("-?\\d{0,8}"));
		f.setPlaceholder(Text.literal(hint).withColor(0xFF6E5A8A));
		addDrawableChild(f);
		return f;
	}

	private void here() {
		var p = MinecraftClient.getInstance().player;
		if (p == null) return;
		fx.setText(String.valueOf(p.getBlockX()));
		fy.setText(String.valueOf(p.getBlockY()));
		fz.setText(String.valueOf(p.getBlockZ()));
	}

	private void showFields() {
		for (TextFieldWidget f : new TextFieldWidget[]{fx, fy, fz}) { f.setVisible(tab == 1); f.active = tab == 1; }
	}

	private float age() { return (System.nanoTime() - born) / 1e9f; }

	private static int argb(float a, int rgb) { return (MathHelper.clamp((int) (a * 255), 0, 255) << 24) | (rgb & 0xFFFFFF); }

	private static int mix(int a, int b, float t) {
		t = MathHelper.clamp(t, 0, 1);
		int r = (int) MathHelper.lerp(t, (a >> 16) & 255, (b >> 16) & 255), g = (int) MathHelper.lerp(t, (a >> 8) & 255, (b >> 8) & 255),
				bl = (int) MathHelper.lerp(t, a & 255, b & 255);
		return (r << 16) | (g << 8) | bl;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		// drawn in render(): the void is the background
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		long nowNs = System.nanoTime();
		float dt = Math.min(0.05f, (nowNs - lastFrame) / 1e9f);
		lastFrame = nowNs;
		float t = age();
		float in = MathHelper.clamp(t / 0.45f, 0, 1);
		in = 1 - (1 - in) * (1 - in) * (1 - in);
		if (closing >= 0) {
			closing += dt;
			in *= Math.max(0, 1 - closing / 0.35f);
			if (closing > 0.35f) { close(); return; }
		}
		pulse = Math.max(0, pulse - dt * 1.6f);
		scroll += (scrollTo - scroll) * Math.min(1, dt * 12);
		hits.clear();

		int cx = width / 2, cy = height / 2;
		voidBackground(ctx, cx, cy, t, dt, in);
		vortex(ctx, cx, cy + 6, t, in);
		title(ctx, cx, t, in);
		tabs(ctx, cx, mouseX, mouseY, in);
		if (tab == 0) players(ctx, cx, cy, mouseX, mouseY, t, in);
		else place(ctx, cx, cy, mouseX, mouseY, in);
		sparks(ctx, dt, in);
		levels(ctx, cx, in);
		super.render(ctx, mouseX, mouseY, delta);
	}

	private void voidBackground(DrawContext ctx, int cx, int cy, float t, float dt, float in) {
		ctx.fillGradient(0, 0, width, height, argb(0.95f * in, 0x05000A), argb(0.985f * in, 0x12002A));
		// stars, drawn slowly inward on a spiral, brighter as they near the heart
		float reach = (float) Math.hypot(width, height) / 2;
		for (int i = 0; i < stars.size(); i++) {
			float[] s = stars.get(i);
			s[1] -= dt * s[2] * (14 + 2200 / (s[1] + 20));
			s[0] += dt * s[2] * (0.08f + 18f / (s[1] + 30));
			if (s[1] < 8) { stars.set(i, newStar(false)); continue; }
			float r = s[1] * reach / 420;
			int x = (int) (cx + Math.cos(s[0]) * r), y = (int) (cy + Math.sin(s[0]) * r * 0.82f);
			float tw = 0.55f + 0.45f * (float) Math.sin(t * 3 + s[4]);
			float near = 1 - MathHelper.clamp(s[1] / 420, 0, 1);
			int col = mix(0x8A6BB0, 0xFFFFFF, near);
			ctx.fill(x, y, x + (int) s[3], y + (int) s[3], argb(in * tw * (0.35f + near * 0.65f), col));
		}
	}

	/** The heart of the book: three rings of motes turning against each other around a dark eye that breathes. */
	private void vortex(DrawContext ctx, int cx, int cy, float t, float in) {
		float grow = (0.6f + 0.4f * in + pulse * 0.35f) * MathHelper.clamp(Math.min(width, height) / 260f, 1f, 2.2f);
		int[] count = {48, 36, 24};
		float[] radius = {92, 66, 42}, speed = {0.25f, -0.4f, 0.7f};
		for (int ring = 0; ring < 3; ring++) {
			float r = radius[ring] * grow;
			for (int k = 0; k < count[ring]; k++) {
				double a = k * Math.PI * 2 / count[ring] + t * speed[ring];
				float wob = (float) Math.sin(t * 2 + k * 0.7 + ring) * 2.5f;
				int x = (int) (cx + Math.cos(a) * (r + wob)), y = (int) (cy + Math.sin(a) * (r + wob) * 0.55f);
				float bright = 0.4f + 0.6f * (float) Math.max(0, Math.sin(a * 3 - t * 2.4f));
				int sz = ring == 2 ? 2 : 1 + (k % 3 == 0 ? 1 : 0);
				ctx.fill(x, y, x + sz, y + sz, argb(in * (0.25f + bright * 0.6f), mix(0x5A1E9E, 0xE4CCFF, bright)));
			}
		}
		// the eye: an ellipse of dark with a violet rim, breathing
		float er = (16 + 2.5f * (float) Math.sin(t * 1.7f)) * grow;
		for (int dy = (int) -er; dy <= er; dy++) {
			float w = (float) Math.sqrt(Math.max(0, er * er - dy * dy * 3.2f));
			if (w <= 0) continue;
			ctx.fill((int) (cx - w), cy + dy, (int) (cx + w), cy + dy + 1, argb(in * 0.95f, 0x020004));
			ctx.fill((int) (cx - w) - 1, cy + dy, (int) (cx - w) + 1, cy + dy + 1, argb(in * 0.9f, 0xA45CFF));
			ctx.fill((int) (cx + w) - 1, cy + dy, (int) (cx + w) + 1, cy + dy + 1, argb(in * 0.9f, 0xA45CFF));
		}
		// the pupil, a slit that turns to look at you
		var mc = MinecraftClient.getInstance();
		double mx = mc.mouse.getX() * width / Math.max(1, mc.getWindow().getWidth()), my = mc.mouse.getY() * height / Math.max(1, mc.getWindow().getHeight());
		float lx = (float) MathHelper.clamp((mx - cx) / 40, -1, 1) * er * 0.4f, ly = (float) MathHelper.clamp((my - cy) / 40, -1, 1) * er * 0.12f;
		ctx.fill((int) (cx + lx) - 1, (int) (cy + ly - er * 0.4f), (int) (cx + lx) + 2, (int) (cy + ly + er * 0.4f), argb(in, 0xC98BFF));
		// glow
		for (int g = 0; g < 6; g++) {
			float gr = er + 4 + g * 5 * grow;
			int a = (int) (in * (24 - g * 4) * (1 + pulse));
			if (a <= 0) continue;
			ctx.fill((int) (cx - gr), (int) (cy - 1), (int) (cx + gr), (int) (cy + 1), (MathHelper.clamp(a, 0, 255) << 24) | 0x8A3FFC);
		}
	}

	private void title(DrawContext ctx, int cx, float t, float in) {
		String s = "N  U  L  L";
		var m = ctx.getMatrices();
		m.pushMatrix();
		float sc = 2.6f;
		m.translate(cx, 16);
		m.scale(sc, sc);
		int w = textRenderer.getWidth(s);
		// now and then the name glitches: split into red and cyan, shaken
		boolean glitch = (int) (t * 7) % 23 == 0 || pulse > 0.6f;
		if (glitch) {
			ctx.drawText(textRenderer, s, -w / 2 - 1, 0, argb(in * 0.7f, 0xFF2266), false);
			ctx.drawText(textRenderer, s, -w / 2 + 1, 1, argb(in * 0.7f, 0x22FFEE), false);
		}
		float shimmer = 0.5f + 0.5f * (float) Math.sin(t * 2.2f);
		ctx.drawText(textRenderer, s, -w / 2, 0, argb(in, mix(0xB98CFF, 0xFFFFFF, shimmer * 0.6f)), true);
		m.popMatrix();
		Text sub = Text.literal("the book of Null").formatted(net.minecraft.util.Formatting.ITALIC);
		ctx.drawCenteredTextWithShadow(textRenderer, sub, cx, 42, argb(in * 0.75f, 0x9C86B8));
	}

	private void tabs(DrawContext ctx, int cx, int mx, int my, float in) {
		String[] names = {"The living", "A place"};
		for (int i = 0; i < 2; i++) {
			int w = 96, x0 = cx - w - 4 + i * (w + 8), y0 = 56, x1 = x0 + w, y1 = y0 + 16;
			boolean hover = mx >= x0 && mx < x1 && my >= y0 && my < y1, on = tab == i;
			panel(ctx, x0, y0, x1, y1, in, on ? 1 : hover ? 0.6f : 0.25f);
			ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(names[i]), (x0 + x1) / 2, y0 + 4, argb(in, on ? 0xFFFFFF : hover ? 0xE0D0F5 : 0x9C86B8));
			if (on) ctx.fill(x0 + 10, y1 - 1, x1 - 10, y1, argb(in, 0xC98BFF));
			final int idx = i;
			hits.add(new Hit(x0, y0, x1, y1, () -> { if (tab != idx) { tab = idx; chosen = null; showFields(); click(1.2f); } }));
		}
	}

	/** A dark glass panel with a violet edge; {@code glow} 0..1 brightens the edge. */
	private void panel(DrawContext ctx, int x0, int y0, int x1, int y1, float in, float glow) {
		ctx.fillGradient(x0, y0, x1, y1, argb(in * 0.78f, 0x140726), argb(in * 0.86f, 0x07020D));
		int edge = argb(in * (0.35f + glow * 0.65f), mix(0x4B2A78, 0xC98BFF, glow));
		ctx.fill(x0, y0, x1, y0 + 1, edge);
		ctx.fill(x0, y1 - 1, x1, y1, edge);
		ctx.fill(x0, y0, x0 + 1, y1, edge);
		ctx.fill(x1 - 1, y0, x1, y1, edge);
		if (glow > 0.5f) {
			int halo = argb(in * (glow - 0.5f) * 0.4f, 0x8A3FFC);
			ctx.fill(x0 - 1, y0 - 1, x1 + 1, y0, halo);
			ctx.fill(x0 - 1, y1, x1 + 1, y1 + 1, halo);
		}
	}

	private List<PlayerListEntry> others() {
		var mc = MinecraftClient.getInstance();
		List<PlayerListEntry> l = new ArrayList<>();
		if (mc.getNetworkHandler() == null || mc.player == null) return l;
		for (PlayerListEntry e : mc.getNetworkHandler().getPlayerList())
			if (!e.getProfile().id().equals(mc.player.getUuid())) l.add(e);
		l.sort(Comparator.comparing(e -> e.getProfile().name().toLowerCase()));
		return l;
	}

	private void players(DrawContext ctx, int cx, int cy, int mx, int my, float t, float in) {
		List<PlayerListEntry> list = others();
		int top = 82, bottom = height - 64;
		if (list.isEmpty()) {
			ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("No one else is here.").formatted(net.minecraft.util.Formatting.ITALIC), cx, cy + 66, argb(in * 0.8f, 0x9C86B8));
			ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("The void is quiet."), cx, cy + 78, argb(in * 0.5f, 0x6E5A8A));
			return;
		}
		int cols = Math.max(1, Math.min(4, (width - 40) / 124));
		int cw = 116, ch = 30, gap = 8;
		int gridW = cols * cw + (cols - 1) * gap, x0 = cx - gridW / 2;
		int rows = (list.size() + cols - 1) / cols;
		int contentH = rows * (ch + gap);
		float maxScroll = Math.max(0, contentH - (bottom - top));
		scrollTo = MathHelper.clamp(scrollTo, 0, maxScroll);
		ctx.enableScissor(0, top - 2, width, bottom);
		boolean afford = level() >= PLAYER_COST;
		for (int i = 0; i < list.size(); i++) {
			PlayerListEntry e = list.get(i);
			int col = i % cols, row = i / cols;
			// cards drift in one after another as the book opens
			float delay = MathHelper.clamp((age() - 0.15f - i * 0.04f) / 0.35f, 0, 1);
			float ease = 1 - (1 - delay) * (1 - delay);
			int bx = x0 + col * (cw + gap), by = (int) (top + row * (ch + gap) - scroll + (1 - ease) * 14);
			if (by + ch < top - 2 || by > bottom) continue;
			String name = e.getProfile().name();
			boolean hover = mx >= bx && mx < bx + cw && my >= by && my < by + ch && my >= top && my < bottom;
			boolean sel = name.equals(chosen);
			float a = in * ease;
			float bob = sel ? (float) Math.sin(t * 4) * 1.2f : 0;
			panel(ctx, bx, by + (int) bob, bx + cw, by + ch + (int) bob, a, sel ? 1 : hover ? 0.75f : 0.2f);
			PlayerSkinDrawer.draw(ctx, e.getSkinTextures(), bx + 6, by + 5 + (int) bob, 20, argb(a, 0xFFFFFF));
			ctx.drawText(textRenderer, Text.literal(name), bx + 32, by + 6 + (int) bob, argb(a, sel ? 0xFFFFFF : 0xE4CCFF), true);
			ctx.drawText(textRenderer, Text.literal(PLAYER_COST + " levels"), bx + 32, by + 17 + (int) bob, argb(a * 0.9f, afford ? 0x7CFF9A : 0xFF6A7A), false);
			if (hover && rnd.nextFloat() < 0.25f) spark(bx + rnd.nextInt(cw), by + ch, cx, cy);
			if (my >= top && my < bottom) hits.add(new Hit(bx, by, bx + cw, by + ch, () -> { chosen = name; pulse = 1; click(0.8f); burst(bx + cw / 2, by + ch / 2, 18); }));
		}
		ctx.disableScissor();
		if (chosen != null) confirm(ctx, cx, mx, my, in, "Open a wormhole to " + chosen, PLAYER_COST, () -> send("nullwormhole player " + chosen));
	}

	private void place(DrawContext ctx, int cx, int cy, int mx, int my, float in) {
		int y = cy + 2;
		panel(ctx, cx - 132, y - 30, cx + 132, y + 50, in, 0.3f);
		ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("Where should the way open?"), cx, y - 22, argb(in, 0xE4CCFF));
		// beside the fields: where you are now, and which world
		button(ctx, cx - 120, y + 26, cx - 40, y + 42, mx, my, in, "Here", () -> { here(); click(1.4f); });
		String[] dims = {"This world", "Overworld", "Nether"};
		button(ctx, cx - 30, y + 26, cx + 120, y + 42, mx, my, in, "World: " + dims[dim], () -> { dim = (dim + 1) % 3; click(1.0f + dim * 0.15f); });
		boolean ok = !fx.getText().isEmpty() && !fy.getText().isEmpty() && !fz.getText().isEmpty() && !fx.getText().equals("-")
				&& !fy.getText().equals("-") && !fz.getText().equals("-");
		if (ok) {
			String d = dim == 1 ? " overworld" : dim == 2 ? " the_nether" : "";
			String cmd = "nullwormhole coords " + fx.getText() + " " + fy.getText() + " " + fz.getText() + d;
			confirm(ctx, cx, mx, my, in, "Open a wormhole to " + fx.getText() + " " + fy.getText() + " " + fz.getText(), COORDS_COST, () -> send(cmd));
		}
	}

	private void button(DrawContext ctx, int x0, int y0, int x1, int y1, int mx, int my, float in, String label, Runnable run) {
		boolean hover = mx >= x0 && mx < x1 && my >= y0 && my < y1;
		panel(ctx, x0, y0, x1, y1, in, hover ? 0.85f : 0.3f);
		ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(label), (x0 + x1) / 2, y0 + 4, argb(in, hover ? 0xFFFFFF : 0xD9C6F0));
		hits.add(new Hit(x0, y0, x1, y1, run));
	}

	/** The bar at the bottom: what will happen, what it costs, and the button that does it. */
	private void confirm(DrawContext ctx, int cx, int mx, int my, float in, String what, int cost, Runnable go) {
		int y0 = height - 52, y1 = height - 22, w = Math.min(width - 30, 360);
		int x0 = cx - w / 2, x1 = cx + w / 2;
		panel(ctx, x0, y0, x1, y1, in, 0.6f + pulse * 0.4f);
		ctx.drawText(textRenderer, Text.literal(what), x0 + 10, y0 + 6, argb(in, 0xFFFFFF), true);
		boolean afford = level() >= cost;
		ctx.drawText(textRenderer, Text.literal("Costs " + cost + " levels" + (afford ? "" : " - you have " + level())), x0 + 10, y0 + 17, argb(in, afford ? 0x7CFF9A : 0xFF6A7A), false);
		int bx0 = x1 - 84, by0 = y0 + 6, bx1 = x1 - 8, by1 = y1 - 6;
		boolean hover = mx >= bx0 && mx < bx1 && my >= by0 && my < by1;
		float t = age();
		int fill = afford ? mix(0x5B1FB0, 0xA45CFF, hover ? 1 : 0.4f + 0.3f * (float) Math.sin(t * 3)) : 0x3A2A48;
		ctx.fillGradient(bx0, by0, bx1, by1, argb(in, fill), argb(in, mix(fill, 0x14001F, 0.5f)));
		ctx.fill(bx0, by0, bx1, by0 + 1, argb(in * 0.9f, afford ? 0xE4CCFF : 0x6E5A8A));
		ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(afford ? "Open the way" : "Too weak"), (bx0 + bx1) / 2, by0 + 5, argb(in, afford ? 0xFFFFFF : 0x9C86B8));
		if (afford) hits.add(new Hit(bx0, by0, bx1, by1, () -> {
			burst((bx0 + bx1) / 2, (by0 + by1) / 2, 60);
			pulse = 1;
			MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_PORTAL_TRIGGER, 1.6f, 0.35f));
			go.run();
			closing = 0;
		}));
	}

	private void levels(DrawContext ctx, int cx, float in) {
		String s = "Your levels: " + level();
		ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(s), cx, height - 14, argb(in * 0.7f, 0x9CFFB0));
	}

	private static int level() {
		var p = MinecraftClient.getInstance().player;
		return p == null ? 0 : p.experienceLevel;
	}

	// ------------------------------------------------------------------ sparks

	private void spark(float x, float y, float tx, float ty) {
		float dx = tx - x, dy = ty - y, d = (float) Math.max(1, Math.hypot(dx, dy));
		sparks.add(new float[]{x, y, dx / d * 40 + (rnd.nextFloat() - 0.5f) * 30, dy / d * 40 - 20, 0, 0.8f + rnd.nextFloat() * 0.7f});
	}

	private void burst(float x, float y, int n) {
		for (int i = 0; i < n; i++) {
			float a = rnd.nextFloat() * 6.283f, s = 30 + rnd.nextFloat() * 110;
			sparks.add(new float[]{x, y, (float) Math.cos(a) * s, (float) Math.sin(a) * s, 0, 0.5f + rnd.nextFloat() * 0.8f});
		}
	}

	private void sparks(DrawContext ctx, float dt, float in) {
		for (int i = sparks.size() - 1; i >= 0; i--) {
			float[] s = sparks.get(i);
			s[4] += dt;
			if (s[4] > s[5]) { sparks.remove(i); continue; }
			s[0] += s[2] * dt; s[1] += s[3] * dt;
			s[2] *= 1 - dt * 1.8f; s[3] *= 1 - dt * 1.8f;
			float life = 1 - s[4] / s[5];
			int sz = life > 0.6f ? 2 : 1;
			ctx.fill((int) s[0], (int) s[1], (int) s[0] + sz, (int) s[1] + sz, argb(in * life, mix(0x8A3FFC, 0xFFFFFF, life)));
		}
	}

	// ------------------------------------------------------------------ input

	private void click(float pitch) {
		MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_AMETHYST_BLOCK_HIT, pitch, 0.6f));
	}

	private void send(String cmd) {
		var mc = MinecraftClient.getInstance();
		if (mc.getNetworkHandler() != null) mc.getNetworkHandler().sendChatCommand(cmd);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (closing >= 0) return true;
		if (super.mouseClicked(click, doubled)) return true;
		if (click.button() != 0) return false;
		for (int i = hits.size() - 1; i >= 0; i--) {
			if (hits.get(i).in(click.x(), click.y())) { hits.get(i).run().run(); return true; }
		}
		// clicking the void lets go of a choice
		if (chosen != null) { chosen = null; click(0.6f); }
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
		scrollTo -= (float) v * 24;
		return true;
	}

	@Override
	public boolean keyPressed(KeyInput input) {
		if (input.key() == GLFW.GLFW_KEY_TAB && closing < 0) { tab = 1 - tab; chosen = null; showFields(); click(1.2f); return true; }
		return super.keyPressed(input);
	}
}
