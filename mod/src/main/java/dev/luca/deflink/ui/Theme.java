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

	public record Look(String id, String name, String wall, String trim, int accent, int top, int bottom, int btnTop, int btnBottom, String icon) {}

	public static final Look[] ALL = {
			new Look("deepslate", "Deepslate", "deepslate_tiles", "cut_copper", 0xE89868, 0x26262C, 0x17171A, 0x383841, 0x25252B, "minecraft:deepslate_tiles"),
			new Look("nether", "Nether", "red_nether_bricks", "gilded_blackstone", 0xFF7A45, 0x2C1B1C, 0x170E10, 0x46292A, 0x2B191B, "minecraft:red_nether_bricks"),
			new Look("end", "The End", "end_stone_bricks", "purpur_block", 0xD9A6F2, 0x272233, 0x14121C, 0x3B334B, 0x262133, "minecraft:end_stone_bricks"),
			new Look("sculk", "Sculk", "polished_deepslate", "oxidized_cut_copper", 0x37D6D2, 0x12222A, 0x0A1318, 0x1C3640, 0x122229, "minecraft:sculk_catalyst"),
			new Look("ocean", "Ocean", "dark_prismarine", "prismarine_bricks", 0x6FD3E8, 0x152A33, 0x0D181E, 0x22424F, 0x162C35, "minecraft:dark_prismarine"),
			new Look("forest", "Forest", "mossy_stone_bricks", "stripped_oak_log", 0xA6D65C, 0x1E271B, 0x121710, 0x313F2B, 0x20291C, "minecraft:mossy_stone_bricks"),
			new Look("cherry", "Cherry", "stripped_cherry_log", "cherry_planks", 0xFF9CC2, 0x2C1F27, 0x191217, 0x46323D, 0x2C2027, "minecraft:cherry_sapling"),
			new Look("snow", "Snow", "packed_ice", "diorite", 0x9CD0FF, 0x212A35, 0x131920, 0x35424F, 0x232C36, "minecraft:packed_ice"),
			new Look("amethyst", "Amethyst", "amethyst_block", "smooth_basalt", 0xC79BFF, 0x251D33, 0x15111D, 0x3A2F4E, 0x251E33, "minecraft:amethyst_block"),
	};

	public static final int TXT = 0xFFEBECF0, MUT = 0xFFA2A4AC, DIM = 0xFF6E7079, GOOD = 0xFF7CE07C, WARN = 0xFFFFD24A, BAD = 0xFFFF7070;

	/** The colours right now (with full alpha), moving towards the theme's. */
	public static int ACC = 0xFFE89868, TOP = 0xFF26262C, BOTTOM = 0xFF17171A, BTN = 0xFF383841, BTN2 = 0xFF25252B;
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
		if (dim.contains("nether")) return byId("nether");
		if (dim.contains("end")) return byId("end");
		var pos = mc.player.getBlockPos();
		var b = mc.world.getBiome(pos);
		String biome = b.getKey().map(k -> k.getValue().getPath()).orElse("");
		if (biome.equals("deep_dark")) return byId("sculk");
		if (pos.getY() < 0) return ALL[0];
		if (b.isIn(BiomeTags.IS_OCEAN) || b.isIn(BiomeTags.IS_BEACH) || biome.contains("river")) return byId("ocean");
		if (biome.contains("cherry")) return byId("cherry");
		if (biome.contains("snow") || biome.contains("frozen") || biome.contains("ice") || biome.contains("grove") || biome.contains("peaks")) return byId("snow");
		if (b.isIn(BiomeTags.IS_FOREST) || b.isIn(BiomeTags.IS_JUNGLE) || b.isIn(BiomeTags.IS_TAIGA) || biome.contains("swamp") || biome.contains("lush")) return byId("forest");
		return ALL[0];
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

	/** Block texture over an area, darkened so text on it reads well. dark: 0..255 */
	public static void wall(DrawContext ctx, int x0, int y0, int x1, int y1, int dark) {
		tiles(ctx, tex(look.wall), x0, y0, x1, y1, 0xFFFFFFFF);
		if (before != null && System.currentTimeMillis() - changedAt < 600 && anim() > 0)
			tiles(ctx, tex(before.wall), x0, y0, x1, y1, (int) (255 * (1 - in(changedAt, 600))) << 24 | 0xFFFFFF);
		ctx.fill(x0, y0, x1, y1, dark << 24 | BOTTOM & 0xFFFFFF);
	}

	private static void tiles(DrawContext ctx, Identifier t, int x0, int y0, int x1, int y1, int col) {
		// one draw call: the texture repeats
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, t, x0, y0, 0f, 0f, x1 - x0, y1 - y0, 16, 16, col);
	}

	/** A strip of the trim block, 2 pixels high, with a soft line under it. */
	public static void trimH(DrawContext ctx, int x0, int x1, int y) {
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, tex(look.trim), x0, y, 0f, 6f, x1 - x0, 2, 16, 16, 0xFFFFFFFF);
		ctx.fill(x0, y, x1, y + 1, 0x30FFFFFF);
		ctx.fill(x0, y + 2, x1, y + 3, 0x70000000);
	}

	public static void trimV(DrawContext ctx, int x, int y0, int y1) {
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, tex(look.trim), x, y0, 6f, 0f, 2, y1 - y0, 16, 16, 0xFFFFFFFF);
		ctx.fill(x, y0, x + 1, y1, 0x30FFFFFF);
		ctx.fill(x + 2, y0, x + 3, y1, 0x70000000);
	}

	/** A soft shadow around a box. */
	public static void shadow(DrawContext ctx, int x0, int y0, int x1, int y1) {
		for (int i = 1; i <= 6; i++) ctx.fill(x0 - i, y0 - i + 1, x1 + i, y1 + i + 1, (int) (34 * (1 - i / 7f)) << 24);
	}

	/** The window body. */
	public static void body(DrawContext ctx, int x0, int y0, int x1, int y1) {
		ctx.fill(x0, y0, x1, y1, 0xFF000000);
		ctx.fillGradient(x0 + 1, y0 + 1, x1 - 1, y1 - 1, TOP, BOTTOM);
	}

	/** A sunken box for lists and text. */
	public static void well(DrawContext ctx, int x0, int y0, int x1, int y1) {
		ctx.fill(x0 + 1, y0, x1 - 1, y1, mix(BOTTOM, 0xFF000000, 0.35f));
		ctx.fill(x0, y0 + 1, x1, y1 - 1, mix(BOTTOM, 0xFF000000, 0.35f));
		ctx.fill(x0 + 1, y0, x1 - 1, y0 + 1, 0x60000000);
		ctx.fill(x0 + 1, y1 - 1, x1 - 1, y1, 0x18FFFFFF);
	}

	/** A raised card, lighter when the mouse is on it (hover 0..1). */
	public static void card(DrawContext ctx, int x0, int y0, int x1, int y1, float hover) {
		int a = mix(mix(TOP, BTN2, 0.45f), BTN, hover * 0.6f), b = mix(mix(BOTTOM, BTN2, 0.45f), BTN2, hover * 0.6f);
		ctx.fill(x0 + 1, y0 + 2, x1 + 1, y1 + 1, 0x40000000);
		ctx.fill(x0 + 1, y0, x1 - 1, y1, 0xFF08080A);
		ctx.fill(x0, y0 + 1, x1, y1 - 1, 0xFF08080A);
		ctx.fillGradient(x0 + 1, y0 + 1, x1 - 1, y1 - 1, a, b);
		ctx.fill(x0 + 2, y0 + 1, x1 - 2, y0 + 2, 0x1CFFFFFF);
		if (hover > 0.02f) ctx.fill(x0 + 1, y1 - 2, x0 + 1 + Math.round((x1 - x0 - 2) * hover), y1 - 1, acc(200));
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
