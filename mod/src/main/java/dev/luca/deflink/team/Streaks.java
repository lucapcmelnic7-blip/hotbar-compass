package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.cosmetics.FxRender;
import dev.luca.deflink.cosmetics.Juice;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/**
 * Kill streak announcer (off unless turned on in Wardrobe > Kill FX):
 * multi-kills (Double ... Penta) and streaks without dying (Killing spree ... Legendary), as a big animated banner,
 * a bigger kill effect at milestones, and teammates see a smaller banner.
 */
public final class Streaks {
	private Streaks() {}

	private static int streak = 0, multi = 0;
	private static long lastKill = 0;
	private static boolean wasDead = false;
	private static final long MULTI_WINDOW = 10_000;

	private record Banner(String title, String sub, int color, long start, boolean small) {}

	private static Banner shown;

	private static final String[] MULTI = {"", "", "DOUBLE KILL", "TRIPLE KILL", "QUADRA KILL", "PENTA KILL"};

	private static String streakName(int n) {
		return switch (n) {
			case 3 -> "KILLING SPREE";
			case 5 -> "RAMPAGE";
			case 7 -> "UNSTOPPABLE";
			case 10 -> "GODLIKE";
			case 15 -> "LEGENDARY";
			default -> n >= 20 && n % 5 == 0 ? "BEYOND GODLIKE" : null;
		};
	}

	private static int colorFor(int tier) {
		return switch (tier) {
			case 2 -> 0xFFFFE066;
			case 3 -> 0xFFFFA43A;
			case 4 -> 0xFFFF5A3A;
			case 5 -> 0xFFE040FF;
			default -> 0xFF5AE0FF;
		};
	}

	/** I killed a player (the kill effect code calls this). */
	public static void onKill(Vec3d at) {
		if (!Config.get().killStreaks) return;
		long now = System.currentTimeMillis();
		multi = now - lastKill <= MULTI_WINDOW ? multi + 1 : 1;
		lastKill = now;
		streak++;
		String sName = streakName(streak);
		String mName = multi >= 2 ? MULTI[Math.min(5, multi)] : null;
		if (sName == null && mName == null) return;
		String title = mName != null ? mName : sName;
		String sub = mName != null && sName != null ? sName + "  ·  " + streak + " in a row" : streak + " in a row";
		int tier = mName != null ? Math.min(5, multi) : streak >= 10 ? 5 : streak >= 7 ? 4 : streak >= 5 ? 3 : 2;
		show(title, sub, colorFor(tier), false);
		announceSound(tier);
		milestone(at, tier);
		JsonObject d = new JsonObject();
		d.addProperty("title", title);
		d.addProperty("n", streak);
		d.addProperty("tier", tier);
		TeamStore.get().sendEvent("streak", d);
	}

	/** A teammate's streak. */
	static void fromTeammate(String name, String title, int n, int tier) {
		if (!Config.get().killStreaks) return;
		show(name + ": " + title, n + " in a row", colorFor(Math.max(2, Math.min(5, tier))), true);
		sound("block.note_block.chime", 0.6f, 1.4f);
	}

	public static void show(String title, String sub, int color, boolean small) {
		shown = new Banner(title, sub, color, System.currentTimeMillis(), small);
	}

	public static void tick(MinecraftClient mc) {
		if (mc.player == null) return;
		boolean dead = mc.player.isDead();
		if (dead && !wasDead) {
			if (streak >= 3 && Config.get().killStreaks) show("STREAK ENDED", streak + " kills", 0xFFB0B0B0, true);
			streak = 0;
			multi = 0;
		}
		wasDead = dead;
	}

	private static void milestone(Vec3d at, int tier) {
		if (at == null) return;
		// the bigger the streak, the bigger the boom on top of the kill effect
		FxRender.add(FxRender.Kind.PILLAR, at, 1400, colorFor(tier) & 0xFFFFFF, 0.5f + tier * 0.15f);
		FxRender.add(FxRender.Kind.RING, at, 900, colorFor(tier) & 0xFFFFFF, 3 + tier);
		if (tier >= 3) FxRender.add(FxRender.Kind.BOLT, at, 600, 0xFFE8C0, 22);
		if (tier >= 4) FxRender.add(FxRender.Kind.RING, at.add(0, 0.05, 0), 1400, 0xFFFFFF, 6 + tier);
		Juice.flash(at, colorFor(tier) & 0xFFFFFF, 300, 0.5f);
	}

	private static void announceSound(int tier) {
		switch (tier) {
			case 2 -> { sound("entity.player.levelup", 0.8f, 1.5f); sound("block.note_block.bell", 1f, 1.2f); }
			case 3 -> { sound("ui.toast.challenge_complete", 0.7f, 1.2f); sound("entity.firework_rocket.blast", 1f, 0.9f); }
			case 4 -> { sound("event.raid.horn", 0.35f, 1.3f); sound("entity.firework_rocket.large_blast", 1f, 0.8f); }
			default -> { sound("entity.ender_dragon.growl", 0.45f, 1.2f); sound("entity.firework_rocket.large_blast", 1f, 0.6f); sound("item.totem.use", 0.4f, 1.4f); }
		}
	}

	private static void sound(String id, float vol, float pitch) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null) return;
		mc.world.playSoundClient(mc.player.getX(), mc.player.getY(), mc.player.getZ(), SoundEvent.of(Identifier.ofVanilla(id)), SoundCategory.MASTER, vol, pitch, false);
	}

	// ------------------------------------------------------------------ the banner

	public static void render(DrawContext ctx) {
		Juice.renderFlash(ctx);
		Banner b = shown;
		if (b == null) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		TextRenderer tr = mc.textRenderer;
		float ms = System.currentTimeMillis() - b.start;
		float life = b.small ? 2200 : 2600;
		if (ms > life) { shown = null; return; }
		int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
		float cx = w / 2f, cy = b.small ? h * 0.2f : h * 0.3f;
		// slam in (huge -> overshoot -> settle), shake for a moment, then fly up and fade
		float in = Math.min(1f, ms / 280f);
		float scale = (b.small ? 2f : 4.4f) * (1 + (1 - Juice.pop(in)) * 1.6f);
		float out = ms > life - 350 ? (ms - (life - 350)) / 350f : 0;
		float alpha = Math.min(1f, ms / 90f) * (1 - out);
		float shake = ms < 450 ? (1 - ms / 450f) * (b.small ? 2 : 5) : 0;
		float sx = (float) Math.sin(ms * 0.11) * shake, sy = (float) Math.cos(ms * 0.13) * shake;
		cy -= out * 30;
		int a = (int) (alpha * 255);
		if (a <= 4) return;
		int col = (a << 24) | (b.color & 0xFFFFFF);
		// light streak behind the text, sweeping out from the middle
		float sweep = Math.min(1f, ms / 400f);
		int bw = (int) ((b.small ? 150 : 260) * sweep), bh = b.small ? 16 : 34;
		// a dark band that fades out to both sides, with a thin coloured line under it that also fades
		int steps = 40;
		for (int i = 0; i < steps; i++) {
			float f = 1 - i / (float) steps;
			int x0 = (int) (cx + bw * i / (float) steps), x1 = (int) (cx + bw * (i + 1) / (float) steps);
			int band = ((int) (alpha * 150 * f * f) << 24), line = ((int) (alpha * 230 * f) << 24) | (b.color & 0xFFFFFF);
			int top = (int) (cy - bh / 2f), bot = (int) (cy + bh / 2f);
			ctx.fill(x0, top, x1, bot, band);
			ctx.fill((int) (2 * cx) - x1, top, (int) (2 * cx) - x0, bot, band);
			ctx.fill(x0, bot, x1, bot + 1, line);
			ctx.fill((int) (2 * cx) - x1, bot, (int) (2 * cx) - x0, bot + 1, line);
			ctx.fill(x0, top - 1, x1, top, line);
			ctx.fill((int) (2 * cx) - x1, top - 1, (int) (2 * cx) - x0, top, line);
		}
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(cx + sx, cy + sy);
		float tilt = (1 - Juice.pop(in)) * -0.25f;
		m.rotate(tilt);
		m.scale(scale / 2f, scale / 2f);
		int tw = tr.getWidth(b.title);
		// glow: the text a few times, slightly bigger and see-through, then sharp on top
		// dark outline so it reads on bright sky, a soft coloured glow, then the title
		int outline = ((int) (alpha * 220) << 24);
		for (int[] o : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {1, 1}, {-1, 1}, {1, -1}})
			ctx.drawText(tr, b.title, -tw / 2 + o[0], -4 + o[1], outline, false);
		int glow = ((int) (alpha * 60) << 24) | (b.color & 0xFFFFFF);
		for (int[] o : new int[][]{{-2, 0}, {2, 0}, {0, -2}, {0, 2}})
			ctx.drawText(tr, b.title, -tw / 2 + o[0], -4 + o[1], glow, false);
		ctx.drawText(tr, b.title, -tw / 2, -4, col, false);
		m.popMatrix();
		if (b.sub != null && ms > 180) {
			float sa = Math.min(1f, (ms - 180) / 200f) * (1 - out);
			int sw = tr.getWidth(b.sub);
			ctx.drawText(tr, b.sub, (int) (cx - sw / 2f), (int) (cy + (b.small ? 12 : 24)), ((int) (sa * 230) << 24) | 0xFFFFFF, true);
		}
	}
}
