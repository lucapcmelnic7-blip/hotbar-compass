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
		dev.luca.deflink.pvp.PvpFx.kill();
		if (!Config.get().killStreaks || dev.luca.deflink.pvp.train.Training.inside()) return;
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

	private static Object lastPlayer, lastWorld;
	private static float lastHp = 20;
	private static net.minecraft.util.math.Vec3d lastPos;

	public static void tick(MinecraftClient mc) {
		if (mc.player == null) { lastPlayer = null; lastWorld = null; return; }
		// a death ends the streak however the server shows it: death screen, a new player after respawning,
		// instant respawn, or a "death" that only resets your health (practice servers)
		boolean dead = mc.player.isDead() || mc.player.getHealth() <= 0 || mc.currentScreen instanceof net.minecraft.client.gui.screen.DeathScreen;
		boolean respawned = lastPlayer != null && lastPlayer != mc.player && lastWorld == mc.world;
		// practice/duel servers: no death at all, you're just healed and teleported back. Low health -> full health + a big jump = died
		float hp = mc.player.getHealth();
		net.minecraft.util.math.Vec3d pos = mc.player.getEntityPos();
		if (lastPos != null && lastPlayer == mc.player && lastHp <= 6 && hp >= mc.player.getMaxHealth() - 0.5f && pos.squaredDistanceTo(lastPos) > 12 * 12) respawned = true;
		lastHp = hp;
		lastPos = pos;
		if ((dead && !wasDead) || respawned) died();
		// a new server or world starts over quietly; walking through a portal keeps the streak
		if (lastWorld != mc.world && !(lastWorld instanceof net.minecraft.world.World o && o.getRegistryKey() != mc.world.getRegistryKey())) { streak = 0; multi = 0; }
		wasDead = dead;
		lastPlayer = mc.player;
		lastWorld = mc.world;
	}

	/** I died (also called from the death event). */
	public static void died() {
		if (streak >= 3 && Config.get().killStreaks) show("STREAK ENDED", streak + " kills", 0xFFB0B0B0, true);
		streak = 0;
		multi = 0;
		lastKill = 0;
		dev.luca.deflink.pvp.Fights.died();
	}

	public static int current() { return streak; }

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
		float life = b.small ? 2400 : 3000;
		if (ms > life) { shown = null; return; }
		int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
		float cx = w / 2f, cy = b.small ? h * 0.18f : h * 0.27f;
		int rgb = b.color & 0xFFFFFF;
		// timing: the plate opens sideways, the title punches in, holds, then everything slides up and fades
		float open = ease(Math.min(1f, ms / 220f));
		float punch = Math.min(1f, Math.max(0f, (ms - 80) / 260f));
		float out = ms > life - 400 ? (ms - (life - 400)) / 400f : 0;
		float alpha = (1 - out) * Math.min(1f, ms / 80f);
		if (alpha <= 0.02f) return;
		cy -= ease(out) * 18;
		float big = b.small ? 1.6f : 3.0f;
		float scale = big * (1 + (1 - Juice.pop(punch)) * 0.9f);
		int tw = tr.getWidth(b.title);
		// the plate: a dark slanted bar sized to the title, a coloured edge on the left and right, and a thin rule under it
		int halfW = (int) ((tw * big / 2f + (b.small ? 14 : 26)) * open);
		int halfH = b.small ? 10 : 19;
		int top = (int) cy - halfH, bot = (int) cy + halfH;
		int slant = b.small ? 4 : 8;
		int plate = (int) (alpha * 200) << 24 | 0x0C0C10;
		for (int y = top; y < bot; y++) {
			int off = (int) (slant * (y - top) / (float) (bot - top));
			ctx.fill((int) cx - halfW + slant - off, y, (int) cx + halfW - off, y + 1, plate);
		}
		int edge = (int) (alpha * 255) << 24 | rgb;
		for (int y = top; y < bot; y++) {
			int off = (int) (slant * (y - top) / (float) (bot - top));
			ctx.fill((int) cx - halfW + slant - off - 3, y, (int) cx - halfW + slant - off, y + 1, edge);
			ctx.fill((int) cx + halfW - off, y, (int) cx + halfW - off + 3, y + 1, edge);
		}
		// a light sweep across the plate once
		float sw = (ms - 120) / 420f;
		if (sw > 0 && sw < 1) {
			int sx = (int) (cx - halfW + sw * halfW * 2);
			ctx.fill(sx - 6, top, sx + 6, bot, (int) (alpha * 50 * (1 - Math.abs(sw * 2 - 1))) << 24 | 0xFFFFFF);
		}
		// the title, with a hard drop shadow in a darker shade of its colour
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(cx, cy + 0.5f);
		m.scale(scale, scale);
		int a = (int) (alpha * 255);
		int shadow = (a << 24) | darker(rgb);
		ctx.drawText(tr, b.title, -tw / 2 + 1, -4 + 1, shadow, false);
		ctx.drawText(tr, b.title, -tw / 2, -4, (a << 24) | lighter(rgb), false);
		m.popMatrix();
		// the line under: streak count in pips (up to 10), then the subtitle
		if (b.sub != null && ms > 200) {
			float sa = Math.min(1f, (ms - 200) / 200f) * (1 - out);
			int sw2 = tr.getWidth(b.sub);
			int ly = bot + 4;
			ctx.fill((int) (cx - sw2 / 2f) - 5, ly - 2, (int) (cx + sw2 / 2f) + 5, ly + 10, (int) (sa * 150) << 24);
			ctx.drawText(tr, b.sub, (int) (cx - sw2 / 2f), ly, ((int) (sa * 235) << 24) | 0xFFFFFF, false);
			if (!b.small && streak > 0) {
				int n = Math.min(10, streak), pw = 6, gap = 3, total = n * pw + (n - 1) * gap;
				int px = (int) (cx - total / 2f), pyy = ly + 14;
				for (int i = 0; i < n; i++) {
					float pa = Math.min(1f, Math.max(0f, (ms - 260 - i * 40) / 120f)) * (1 - out);
					ctx.fill(px + i * (pw + gap), pyy, px + i * (pw + gap) + pw, pyy + 3, ((int) (pa * 255) << 24) | rgb);
				}
			}
		}
	}

	private static float ease(float t) { return 1 - (1 - t) * (1 - t) * (1 - t); }

	private static int darker(int rgb) {
		return ((rgb >> 16 & 0xFF) * 2 / 5) << 16 | ((rgb >> 8 & 0xFF) * 2 / 5) << 8 | (rgb & 0xFF) * 2 / 5;
	}

	private static int lighter(int rgb) {
		int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
		return (r + (255 - r) / 4) << 16 | (g + (255 - g) / 4) << 8 | (b + (255 - b) / 4);
	}
}
