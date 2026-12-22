package dev.luca.deflink.ui;

import dev.luca.deflink.config.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.util.Identifier;

/**
 * Deflink's looks: block textures and colours for every menu and HUD part. "Auto" follows where you are (nether bricks
 * in the Nether, prismarine at sea...). Colours fade over when the theme changes.
 */
public final class Theme {
	private Theme() {}

	/** How buttons are made in this place. */
	public enum Make { BUBBLE, PLANK, STONE, BETA, GLASS, ICE, BRICK, CUT, GLOW }

	public record Look(String id, String name, Make make, String tex, int accent, int top, int bottom, int btnTop, int btnBottom, String air, java.util.List<Scene.Actor> actors) {}

	public static final Look[] ALL = {
			new Look("axolotl", "Axolotls", Make.BUBBLE, "", 0xFF9ED0, 0x173B40, 0x0C2226, 0x2F7F86, 0x1D5A63, "bubble", java.util.List.of(
					Scene.swim("axolotl_pink", 0.17f, 0.30f, 2.2f, 0.10f), Scene.swim("axolotl_gold", 0.13f, 0.72f, -1.8f, 0.35f), Scene.swim("axolotl_cyan", 0.11f, 0.52f, 1.5f, 0.62f),
					Scene.swim("axolotl_blue", 0.15f, 0.86f, 1.9f, 0.80f), Scene.swim("axolotl_wild", 0.10f, 0.14f, -1.4f, 0.55f))),
			new Look("mountains", "Mountains", Make.GLASS, "", 0xFFD28A, 0x24303F, 0x141C27, 0x5B7087, 0x3D4E62, "", java.util.List.of(
					Scene.swim("happy_ghast", 0.20f, 0.24f, 0.8f, 0.15f), Scene.swim("happy_ghast", 0.10f, 0.13f, -0.5f, 0.62f))),
			new Look("farlands", "Far Lands", Make.BETA, "dirt", 0xFFFF7D, 0x2B2A28, 0x171614, 0x6F6F6F, 0x565656, "", java.util.List.of(
					Scene.fall("chicken", 0.09f, 0.18f, 2.6f, 0.2f), Scene.fall("chicken", 0.07f, 0.83f, 2.1f, 0.6f), Scene.fall("chicken", 0.06f, 0.55f, -1.8f, 0.9f))),
			new Look("cherry", "Cherry", Make.PLANK, "cherry_planks", 0xFFA9CF, 0x3A2430, 0x20141B, 0x8A5A6C, 0x6A4352, "petal", java.util.List.of(
					Scene.swim("bee", 0.09f, 0.35f, 1.7f, 0.2f), Scene.swim("bee", 0.07f, 0.70f, -1.4f, 0.5f), Scene.swim("bee", 0.06f, 0.18f, 1.2f, 0.8f))),
			new Look("jungle", "Jungle", Make.PLANK, "jungle_planks", 0xB9E566, 0x1E2D1A, 0x10190D, 0x5E7A3A, 0x45592B, "leaf", java.util.List.of(
					Scene.swim("parrot", 0.10f, 0.28f, 2.0f, 0.15f), Scene.swim("parrot_blue", 0.09f, 0.62f, -1.7f, 0.55f), Scene.swim("parrot", 0.07f, 0.12f, -1.4f, 0.85f))),
			new Look("meadow", "Forest lake", Make.PLANK, "oak_planks", 0xFFD75E, 0x23301F, 0x141C11, 0x7A6338, 0x5B4A2A, "dust", java.util.List.of(
					Scene.swim("bee", 0.08f, 0.40f, 1.6f, 0.3f), Scene.swim("bee", 0.06f, 0.22f, -1.3f, 0.7f), Scene.swim("chicken", 0.09f, 0.66f, 1.1f, 0.05f))),
			new Look("ocean", "Coral reef", Make.BUBBLE, "", 0x6FE0F2, 0x123244, 0x0A1D29, 0x2A6E92, 0x1B4F6C, "bubble", java.util.List.of(
					Scene.swim("dolphin", 0.16f, 0.26f, 2.4f, 0.1f), Scene.swim("fish_clown", 0.06f, 0.60f, -1.9f, 0.3f), Scene.swim("fish_clown", 0.05f, 0.66f, -1.9f, 0.34f),
					Scene.swim("fish_tang", 0.06f, 0.80f, 2.0f, 0.6f), Scene.swim("fish_tang", 0.05f, 0.44f, 1.7f, 0.8f), Scene.swim("fish_clown", 0.05f, 0.16f, 1.5f, 0.5f))),
			new Look("snow", "Ice spikes", Make.ICE, "ice", 0xA9DCFF, 0x20303F, 0x121C27, 0x5F8FB5, 0x44708F, "snow", java.util.List.of(
					Scene.swim("allay", 0.10f, 0.34f, 1.2f, 0.25f), Scene.swim("allay", 0.07f, 0.66f, -0.9f, 0.7f))),
			new Look("mesa", "Badlands", Make.STONE, "orange_terracotta", 0xFFB566, 0x3B2318, 0x20130D, 0x9A5530, 0x743D22, "dust", java.util.List.of(
					Scene.swim("phantom", 0.10f, 0.18f, 1.6f, 0.2f), Scene.swim("phantom", 0.07f, 0.30f, -1.2f, 0.65f))),
			new Look("nether", "Crimson forest", Make.BRICK, "red_nether_bricks", 0xFF8A55, 0x361517, 0x1C0A0C, 0x6A2226, 0x4A1719, "ember", java.util.List.of(
					Scene.swim("ghast", 0.18f, 0.22f, 0.7f, 0.2f), Scene.swim("ghast", 0.10f, 0.40f, -0.5f, 0.7f))),
			new Look("warped", "Warped forest", Make.PLANK, "warped_planks", 0x5CF0D0, 0x10312F, 0x081C1C, 0x2F7D78, 0x215A58, "spore", java.util.List.of(
					Scene.swim("strider", 0.13f, 0.78f, 0.8f, 0.25f), Scene.swim("ghast", 0.10f, 0.20f, -0.5f, 0.6f))),
			new Look("lava", "Lava sea", Make.BRICK, "nether_bricks", 0xFFC04A, 0x33180E, 0x1B0C07, 0x4A2622, 0x331A18, "ember", java.util.List.of(
					Scene.swim("strider", 0.12f, 0.74f, 0.9f, 0.15f), Scene.swim("strider", 0.09f, 0.62f, -0.7f, 0.6f), Scene.swim("ghast", 0.14f, 0.20f, 0.5f, 0.45f))),
			new Look("end", "The End", Make.CUT, "purpur_block", 0xE3B2FF, 0x261C38, 0x130E1E, 0x6D4B82, 0x503661, "end", java.util.List.of(
					Scene.swim("phantom", 0.15f, 0.22f, 1.3f, 0.1f), Scene.swim("phantom", 0.09f, 0.40f, -1.0f, 0.6f), Scene.swim("phantom", 0.07f, 0.12f, 0.8f, 0.45f))),
			new Look("sculk", "Deep dark", Make.GLOW, "", 0x37E6E2, 0x0B1E26, 0x061116, 0x123541, 0x0C2630, "soul", java.util.List.of(
					Scene.swim("bat", 0.08f, 0.25f, 2.2f, 0.3f), Scene.swim("bat", 0.06f, 0.45f, -1.9f, 0.7f), Scene.swim("allay", 0.08f, 0.72f, 0.9f, 0.1f))),
			new Look("deepslate", "Dripstone cave", Make.STONE, "deepslate_tiles", 0xF0A06A, 0x2A2522, 0x161311, 0x50504F, 0x3B3B3D, "dust", java.util.List.of(
					Scene.swim("bat", 0.09f, 0.22f, 2.0f, 0.2f), Scene.swim("bat", 0.06f, 0.36f, -1.7f, 0.6f), Scene.swim("bat", 0.05f, 0.14f, 1.5f, 0.85f))),
	};

	public static boolean lite() { return Config.get().lite; }

	public static final int TXT = 0xFFEBECF0, MUT = 0xFFC9CCD4, DIM = 0xFFA3A7B1, GOOD = 0xFF7CE07C, WARN = 0xFFFFD24A, BAD = 0xFFFF7070;

	/** The colours right now (with full alpha), moving towards the theme's. */
	public static int ACC = 0xFFFF9ED0, TOP = 0xFF173B40, BOTTOM = 0xFF0C2226, BTN = 0xFF2F7F86, BTN2 = 0xFF1D5A63;
	private static Look look = ALL[0], before;
	private static long changedAt;
	private static long checkedAt, frameAt;
	private static final float[][] CUR = new float[5][];

	public static Look look() { return look; }

	/** The accent colour with this alpha (0..255). */
	public static int acc(int alpha) { return Math.max(0, Math.min(255, alpha)) << 24 | ACC & 0xFFFFFF; }

	// ------------------------------------------------------------------ animation level

	/** 0 = none, 1 = the important ones, 2 = everything. */
	public static int anim() { Config c = Config.get(); return c.lite ? 0 : c.animations; }
	public static boolean moves() { return anim() > 0; }
	public static boolean fancy() { return anim() > 1; }

	/** 0..1 over ms since t, smoothed; 1 at once without animations. */
	public static float in(long since, int ms) {
		if (anim() == 0) return 1;
		float t = Math.max(0, Math.min(1, (System.currentTimeMillis() - since) / (float) ms));
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	// ------------------------------------------------------------------ which look

	private static Look byId(String id) {
		for (Look l : ALL) if (l.id.equals(id)) return l;
		return null;
	}

	private static Look here() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null) return ALL[0];
		String dim = mc.world.getRegistryKey().getValue().getPath();
		var pos = mc.player.getBlockPos();
		var b = mc.world.getBiome(pos);
		String biome = b.getKey().map(k -> k.getValue().getPath()).orElse("");
		if (dim.contains("nether")) return byId(biome.contains("warped") ? "warped" : biome.contains("crimson") ? "nether" : "lava");
		if (dim.contains("end")) return byId("end");
		if (biome.equals("deep_dark")) return byId("sculk");
		if (biome.contains("lush")) return byId("axolotl");
		if (pos.getY() < 20 || biome.contains("dripstone")) return byId("deepslate");
		if (b.isIn(BiomeTags.IS_OCEAN) || b.isIn(BiomeTags.IS_BEACH) || biome.contains("river")) return byId("ocean");
		if (biome.contains("cherry")) return byId("cherry");
		if (biome.contains("badlands") || biome.contains("desert") || biome.contains("savanna")) return byId("mesa");
		if (biome.contains("snow") || biome.contains("frozen") || biome.contains("ice") || biome.contains("grove")) return byId("snow");
		if (biome.contains("peaks") || biome.contains("windswept") || biome.contains("slopes")) return byId("mountains");
		if (b.isIn(BiomeTags.IS_JUNGLE) || biome.contains("swamp")) return byId("jungle");
		return byId(b.isIn(BiomeTags.IS_FOREST) || b.isIn(BiomeTags.IS_TAIGA) || biome.contains("plains") || biome.contains("meadow") ? "meadow" : "mountains");
	}

	/** Once per frame (cheap to call more often). */
	public static void frame() {
		long now = System.currentTimeMillis();
		if (now == frameAt) return;
		float dt = frameAt == 0 ? 1 : Math.min(0.2f, (now - frameAt) / 1000f);
		frameAt = now;
		if (now - checkedAt > 1500 || !Config.get().theme.equals("auto")) {
			checkedAt = now;
			Look l = byId(Config.get().theme);
			if (l == null) l = here();
			if (l != look) { before = look; look = l; changedAt = now; }
		}
		int acc = look.accent;
		if (Config.get().themeTeamColor && !dev.luca.deflink.team.TeamStore.get().teamName.isEmpty()) acc = readable(dev.luca.deflink.team.TeamStore.get().teamColor);
		float k = anim() == 0 ? 1 : Math.min(1, dt * 5);
		ACC = to(0, acc, k); TOP = to(1, look.top, k); BOTTOM = to(2, look.bottom, k); BTN = to(3, look.btnTop, k); BTN2 = to(4, look.btnBottom, k);
	}

	private static int to(int i, int rgb, float k) {
		float[] c = CUR[i], t = {rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255};
		if (c == null) c = CUR[i] = t.clone();
		for (int j = 0; j < 3; j++) c[j] += (t[j] - c[j]) * k;
		return 0xFF000000 | Math.round(c[0]) << 16 | Math.round(c[1]) << 8 | Math.round(c[2]);
	}

	private static int readable(int rgb) {
		int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, max = Math.max(1, Math.max(r, Math.max(g, b)));
		if (max >= 170) return rgb & 0xFFFFFF;
		float k = 170f / max;
		return Math.min(255, (int) (r * k + 20)) << 16 | Math.min(255, (int) (g * k + 20)) << 8 | Math.min(255, (int) (b * k + 20));
	}

	public static int mix(int a, int b, float t) {
		t = Math.max(0, Math.min(1, t));
		int aa = a >>> 24, ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, ba = b >>> 24, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
		return Math.round(aa + (ba - aa) * t) << 24 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
	}

	// ------------------------------------------------------------------ drawing

	private static Identifier tex(String block) { return Identifier.ofVanilla("textures/block/" + block + ".png"); }

	private static void tiles(DrawContext ctx, String t, int x0, int y0, int x1, int y1, int col) {
		// one draw call: the texture repeats
		if (x1 > x0 && y1 > y0) ctx.drawTexture(RenderPipelines.GUI_TEXTURED, tex(t), x0, y0, 0f, 0f, x1 - x0, y1 - y0, 16, 16, col);
	}

	/** How far row i of a rounded corner with radius r is cut in. */
	private static int cut(int r, int i) { double d = r - i - 0.5; return i >= r ? 0 : (int) Math.round(r - Math.sqrt(r * r - d * d)); }

	/** A box with round corners. */
	public static void round(DrawContext ctx, int x0, int y0, int x1, int y1, int r, int top, int bottom) {
		r = Math.min(r, Math.min((x1 - x0) / 2, (y1 - y0) / 2));
		int h = Math.max(1, y1 - y0);
		for (int i = 0; i < r; i++) {
			int c = cut(r, i);
			ctx.fill(x0 + c, y0 + i, x1 - c, y0 + i + 1, mix(top, bottom, i / (float) h));
			ctx.fill(x0 + c, y1 - i - 1, x1 - c, y1 - i, mix(top, bottom, 1 - i / (float) h));
		}
		ctx.fillGradient(x0, y0 + r, x1, y1 - r, mix(top, bottom, r / (float) h), mix(top, bottom, 1 - r / (float) h));
	}

	private static int alpha(int c, int a) { return Math.max(0, Math.min(255, a)) << 24 | c & 0xFFFFFF; }

	/** The whole screen: the place itself, its creatures and what floats in the air. */
	public static void scene(DrawContext ctx, int w, int h) {
		Scene.photo(ctx, look.id, false, w, h, 0, 0, w, h, 0xFFFFFFFF);
		float k = fading();
		if (k > 0) Scene.photo(ctx, before.id, false, w, h, 0, 0, w, h, alpha(0xFFFFFF, (int) (255 * k)));
		Scene.actors(ctx, Scene.guests(look.actors), w, h, 255);
		// snow over the holidays (not under water or in the Nether, where it would look wrong)
		boolean cold = Scene.season().equals("winter") && !look.air.equals("bubble") && !look.air.equals("ember");
		Scene.air(ctx, cold ? "snow" : look.air, w, h);
	}

	private static float fading() { return before == null || anim() == 0 ? 0 : 1 - in(changedAt, 500); }

	/** Frosted glass: the same place out of focus, tinted so text on it is easy to read. */
	private static void frost(DrawContext ctx, int x0, int y0, int x1, int y1, boolean alive) {
		var win = MinecraftClient.getInstance().getWindow();
		int w = win.getScaledWidth(), h = win.getScaledHeight();
		Scene.photo(ctx, look.id, true, w, h, x0, y0, x1, y1, 0xFFFFFFFF);
		float k = fading();
		if (k > 0) Scene.photo(ctx, before.id, true, w, h, x0, y0, x1, y1, alpha(0xFFFFFF, (int) (255 * k)));
		int a = (int) (255 * Math.max(0.3f, Math.min(0.95f, Config.get().panelDark)));
		ctx.fillGradient(x0, y0, x1, y1, alpha(TOP, a), alpha(BOTTOM, Math.min(255, a + 14)));
		if (alive) {
			// the creatures swim on behind the glass, faintly, under the cards and the text
			ctx.enableScissor(x0, y0, x1, y1);
			Scene.actors(ctx, look.actors, w, h, 96);
			ctx.disableScissor();
		}
	}

	/** A soft shadow around a box. */
	public static void shadow(DrawContext ctx, int x0, int y0, int x1, int y1) {
		for (int i = 1; i <= 6; i++) ctx.fill(x0 - i, y0 - i + 1, x1 + i, y1 + i + 1, (int) (26 * (1 - i / 7f)) << 24);
	}

	/** The window: one sheet of frosted glass with a fine light edge. */
	public static void body(DrawContext ctx, int x0, int y0, int x1, int y1) { body(ctx, x0, y0, x1, y1, false); }

	static void body(DrawContext ctx, int x0, int y0, int x1, int y1, boolean alive) {
		frost(ctx, x0 + 1, y0, x1 - 1, y1, alive);
		int e = alpha(mix(ACC, 0xFFFFFFFF, 0.45f), 0x78);
		ctx.fill(x0 + 1, y0, x1 - 1, y0 + 1, e);
		ctx.fill(x0 + 1, y1 - 1, x1 - 1, y1, alpha(e, 0x40));
		ctx.fill(x0, y0 + 1, x0 + 1, y1 - 1, alpha(e, 0x58));
		ctx.fill(x1 - 1, y0 + 1, x1, y1 - 1, alpha(e, 0x58));
	}

	/** The real, sharp place as a banner. */
	public static void banner(DrawContext ctx, int x0, int y0, int x1, int y1) {
		Scene.banner(ctx, look.id, x0, y0, x1 - x0, y1 - y0, 0.42f);
		ctx.enableScissor(x0, y0, x1, y1);
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x0, y0);
		// the same creatures, closer
		Scene.actors(ctx, look.actors, x1 - x0, (int) ((y1 - y0) * 1.7f), 255);
		m.popMatrix();
		ctx.disableScissor();
		// darker on the left and at the bottom, where the words and buttons are
		ctx.fillGradient(x0, y0, x1, y1, 0x18000000, 0x90000000);
		int half = (x1 - x0) / 2;
		for (int i = 0; i < 30; i++) ctx.fill(x0 + half * i / 30, y0, x0 + half * (i + 1) / 30, y1, (int) (0x90 * (1 - i / 30f)) << 24);
		frame(ctx, x0, y0, x1, y1, 0x50FFFFFF);
	}

	private static void frame(DrawContext ctx, int x0, int y0, int x1, int y1, int c) {
		ctx.fill(x0, y0, x1, y0 + 1, c); ctx.fill(x0, y1 - 1, x1, y1, c);
		ctx.fill(x0, y0 + 1, x0 + 1, y1 - 1, c); ctx.fill(x1 - 1, y0 + 1, x1, y1 - 1, c);
	}

	/** How round boxes are in this place. */
	private static int radius() { return switch (look.make) { case BUBBLE -> 6; case GLASS, ICE -> 3; case GLOW, CUT -> 2; default -> 1; }; }

	/** A sunken box for lists and text. */
	public static void well(DrawContext ctx, int x0, int y0, int x1, int y1) {
		int c = alpha(mix(BOTTOM, 0xFF000000, 0.55f), 0xB0);
		round(ctx, x0, y0, x1, y1, radius(), c, c);
		ctx.fill(x0 + radius(), y1 - 1, x1 - radius(), y1, 0x22FFFFFF);
	}

	/** A raised card, lighter when the mouse is on it (hover 0..1). */
	public static void card(DrawContext ctx, int x0, int y0, int x1, int y1, float hover) {
		int a = alpha(mix(mix(TOP, BTN2, 0.45f), BTN, hover * 0.5f), 0xC8), b = alpha(mix(mix(BOTTOM, BTN2, 0.30f), BTN2, hover * 0.5f), 0xC8), r = radius();
		round(ctx, x0, y0, x1, y1, r, a, b);
		ctx.fill(x0 + r, y0, x1 - r, y0 + 1, 0x30FFFFFF);
		if (hover > 0.02f) ctx.fill(x0 + r, y1 - 1, x1 - r, y1, acc((int) (220 * hover)));
	}

	private static final Identifier OLD = Identifier.ofVanilla("widget/button"), OLD_HOT = Identifier.ofVanilla("widget/button_highlighted"), OLD_OFF = Identifier.ofVanilla("widget/button_disabled");

	/**
	 * A button, made the way this place makes them: bubbles under water, planks in the woods, ice in the snow, the old
	 * grey ones in the Far Lands... tint = a colour of its own (0 = none). Returns the colour for its text.
	 */
	public static int button(DrawContext ctx, int x, int y, int w, int h, float hover, boolean selected, int tint, boolean enabled) {
		int x1 = x + w, y1 = y + h, light = 0xFFFFFFFF;
		int want = tint != 0 ? tint : selected ? ACC : 0;
		int t = mix(BTN, light, hover * 0.16f), b = mix(BTN2, light, hover * 0.08f);
		if (want != 0) { t = mix(t, want, 0.55f); b = mix(b, want, 0.42f); }
		int text = mix(0xFFEDEEF2, light, hover);
		switch (look.make) {
			case BUBBLE -> {
				int r = Math.min(9, h / 2);
				round(ctx, x, y, x1, y1, r, alpha(mix(t, light, 0.35f), 0xE0), alpha(b, 0xE0));
				round(ctx, x + 1, y + 1, x1 - 1, y1 - 1, r - 1, alpha(t, 0xF0), alpha(b, 0xF0));
				if (w > 16) { ctx.fill(x + r - 1, y + 2, x1 - r + 1, y + 3, 0x48FFFFFF); ctx.fill(x + 4, y + 4, x + 6, y + 6, 0x60FFFFFF); }
			}
			case PLANK, STONE, BRICK -> {
				ctx.fill(x, y, x1, y1, mix(b, 0xFF000000, 0.62f));
				int dark = look.make == Make.PLANK ? 0xFFC8C8C8 : look.make == Make.BRICK ? 0xFFFFFFFF : 0xFFD0D0D0;
				tiles(ctx, look.tex, x + 1, y + 1, x1 - 1, y1 - 1, mix(dark, light, hover * 0.8f));
				// a shade behind the words
				ctx.fill(x + 1, y + 1, x1 - 1, y1 - 1, want != 0 ? alpha(want, 0x78) : look.make == Make.PLANK ? 0x48000000 : 0x22000000);
				ctx.fill(x + 1, y + 1, x1 - 1, y + 2, 0x50FFFFFF);
				ctx.fill(x + 1, y1 - (look.make == Make.STONE ? 3 : 2), x1 - 1, y1 - 1, 0x60000000);
				if (look.make == Make.PLANK && w > 22) for (int nx : new int[]{x + 3, x1 - 4}) { ctx.fill(nx, y + 3, nx + 1, y + 4, 0xA0000000); ctx.fill(nx, y1 - 5, nx + 1, y1 - 4, 0xA0000000); }
				if (look.make == Make.BRICK) ctx.fillGradient(x + 1, y1 - 6, x1 - 1, y1 - 1, 0x00000000, alpha(0xFFFF7A20, 0x40 + (int) (hover * 0x60)));
			}
			case BETA -> {
				ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, !enabled ? OLD_OFF : hover > 0.5f ? OLD_HOT : OLD, x, y, w, h);
				if (want != 0) ctx.fill(x + 1, y + 1, x1 - 1, y1 - 1, alpha(want, 0x58));
				text = !enabled ? 0xFFA0A0A0 : hover > 0.5f ? 0xFFFFFFA0 : 0xFFE0E0E0;
			}
			case GLASS -> {
				round(ctx, x, y, x1, y1, 3, alpha(mix(t, light, 0.25f), want != 0 ? 0xD0 : 0x80 + (int) (hover * 0x30)), alpha(t, want != 0 ? 0xC0 : 0x58 + (int) (hover * 0x30)));
				ctx.fill(x + 3, y, x1 - 3, y + 1, 0x90FFFFFF); ctx.fill(x + 3, y1 - 1, x1 - 3, y1, 0x38FFFFFF);
				ctx.fill(x, y + 3, x + 1, y1 - 3, 0x58FFFFFF); ctx.fill(x1 - 1, y + 3, x1, y1 - 3, 0x58FFFFFF);
			}
			case ICE -> {
				ctx.fill(x, y + 1, x1, y1 - 1, alpha(b, 0xF0));
				tiles(ctx, look.tex, x + 1, y + 1, x1 - 1, y1 - 1, mix(0xFF9FB6C8, light, hover * 0.6f));
				ctx.fill(x + 1, y + 1, x1 - 1, y1 - 1, want != 0 ? alpha(want, 0x80) : 0x4A10273A);
				// snow lying on top, a little uneven
				ctx.fill(x + 1, y, x1 - 1, y + 2, 0xFFF4FAFF);
				for (int i = 3; i < w - 5; i += 9 + (i * 7 + w) % 6) ctx.fill(x + i, y + 2, x + i + 3 + i % 3, y + 3, 0xF0E4F1FB);
				ctx.fill(x + 1, y1 - 2, x1 - 1, y1 - 1, 0x40000000);
			}
			case CUT -> {
				int c0 = alpha(mix(t, light, 0.35f), 0xF0);
				for (int i = 0; i < 3; i++) { ctx.fill(x + 3 - i, y + i, x1 - 3 + i, y + i + 1, c0); ctx.fill(x + 3 - i, y1 - 1 - i, x1 - 3 + i, y1 - i, alpha(b, 0xF0)); }
				ctx.fill(x, y + 3, x1, y1 - 3, alpha(b, 0xF0));
				tiles(ctx, look.tex, x + 2, y + 2, x1 - 2, y1 - 2, mix(0xFF9A9A9A, light, hover * 0.7f));
				ctx.fill(x + 2, y + 2, x1 - 2, y1 - 2, want != 0 ? alpha(want, 0x70) : 0x50140A20);
			}
			case GLOW -> {
				int e = want != 0 ? want : mix(mix(ACC, BTN2, 0.45f), ACC, hover);
				ctx.fill(x + 1, y + 1, x1 - 1, y1 - 1, alpha(want != 0 ? mix(BTN2, want, 0.35f) : b, 0xD8));
				frame(ctx, x, y, x1, y1, alpha(e, 0xE0));
				if (hover > 0.02f) frame(ctx, x - 1, y - 1, x1 + 1, y1 + 1, alpha(e, (int) (hover * 0x60)));
				ctx.fillGradient(x + 1, y1 - 7, x1 - 1, y1 - 1, 0, alpha(e, 0x28 + (int) (hover * 0x38)));
			}
		}
		if (!enabled && !selected && look.make != Make.BETA) { ctx.fill(x + 1, y + 1, x1 - 1, y1 - 1, 0x80000000); text = 0xFF9A9CA4; }
		return text;
	}

	/** A progress bar with a light edge. */
	public static void bar(DrawContext ctx, int x, int y, int w, int h, float v, int color) {
		ctx.fill(x, y, x + w, y + h, 0xFF08080A);
		int f = Math.round((w - 2) * Math.max(0, Math.min(1, v)));
		if (f <= 0) return;
		ctx.fillGradient(x + 1, y + 1, x + 1 + f, y + h - 1, mix(color, 0xFFFFFFFF, 0.18f), mix(color, 0xFF000000, 0.18f));
		if (fancy() && v < 1) {
			// a shine runs along it
			int s = (int) (System.currentTimeMillis() / 9 % (w + 40)) - 20;
			int a0 = Math.max(x + 1, x + s), a1 = Math.min(x + 1 + f, x + s + 12);
			if (a1 > a0) ctx.fill(a0, y + 1, a1, y + h - 1, 0x38FFFFFF);
		}
	}
}
