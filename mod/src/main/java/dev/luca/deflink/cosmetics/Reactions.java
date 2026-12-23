package dev.luca.deflink.cosmetics;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.Project;
import dev.luca.deflink.net.CosmeticNet;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Map;

/** A big picture that pops up over your head for a moment. Everyone with Deflink who can see you sees it. */
public final class Reactions {
	private Reactions() {}

	/** id, name, sound, pitch. The order is the order in the picture. */
	public static final String[][] ALL = {
			{"laugh", "Haha", "minecraft:entity.villager.yes", "1.5"}, {"skull", "Dead", "minecraft:entity.skeleton.hurt", "1.2"},
			{"heart", "Love", "minecraft:entity.experience_orb.pickup", "1.4"}, {"wow", "Wow", "minecraft:block.note_block.flute", "1.6"},
			{"angry", "Angry", "minecraft:entity.villager.no", "0.8"}, {"cry", "Sad", "minecraft:entity.villager.no", "1.4"},
			{"thumb", "Nice", "minecraft:block.note_block.bell", "1.2"}, {"gg", "GG", "minecraft:block.note_block.pling", "1.4"}};
	private static final Identifier TEX = Identifier.of("deflink", "textures/fx/react.png");
	private static final long LIFE = 3200;

	/** uuid without dashes -> {number, when}. */
	private static final Map<String, long[]> NOW = new HashMap<>();
	private static long lastMine;

	private static int find(String id) { for (int i = 0; i < ALL.length; i++) if (ALL[i][0].equals(id)) return i; return -1; }

	public static void mine(int i) {
		MinecraftClient mc = MinecraftClient.getInstance();
		long now = System.currentTimeMillis();
		if (mc.player == null || now - lastMine < 700) return;
		lastMine = now;
		show(Cosmetics.id(mc.player.getUuid()), ALL[i][0]);
		JsonObject o = new JsonObject();
		// "e" keeps the emote you are doing (Deflink before 2.3 would stop it at a message without one)
		Object[] e = Cosmetics.emoteOf(mc.player.getUuid());
		if (e != null) { o.addProperty("e", (String) e[0]); o.addProperty("s", (Long) e[1]); }
		o.addProperty("r", ALL[i][0]);
		CosmeticNet.emote(mc.player.getUuid().toString(), o);
	}

	/** Someone reacted (at most two a second each). */
	public static void show(String uuid, String id) {
		int i = find(id);
		long now = System.currentTimeMillis();
		long[] old = NOW.get(uuid);
		if (i < 0 || old != null && now - old[1] < 500) return;
		NOW.values().removeIf(v -> now - v[1] > LIFE);
		NOW.put(uuid, new long[]{i, now});
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null) return;
		SoundEvent s = SoundEvent.of(Identifier.of(ALL[i][2]));
		float pitch = Float.parseFloat(ALL[i][3]);
		if (uuid.equals(Cosmetics.id(mc.player.getUuid()))) { mc.getSoundManager().play(PositionedSoundInstance.master(s, pitch, 0.35f)); return; }
		for (PlayerEntity p : mc.world.getPlayers())
			if (Cosmetics.id(p.getUuid()).equals(uuid)) mc.world.playSoundClient(p.getX(), p.getEyeY(), p.getZ(), s, SoundCategory.PLAYERS, 0.45f, pitch, false);
	}

	public static void clear() { NOW.clear(); }

	/** One picture, centred. */
	public static void icon(DrawContext ctx, int i, float x, float y, float size, int alpha) {
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x - size / 2, y - size / 2);
		m.scale(size / 16f, size / 16f);
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEX, 0, 0, i * 16, 0, 16, 16, 128, 16, alpha << 24 | 0xFFFFFF);
		m.popMatrix();
	}

	public static void render(DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (NOW.isEmpty() || mc.player == null || mc.world == null || mc.options.hudHidden || Config.get().panicHidden) return;
		int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
		long now = System.currentTimeMillis();
		float td = mc.getRenderTickCounter().getTickProgress(true);
		for (PlayerEntity p : mc.world.getPlayers()) {
			long[] r = NOW.get(Cosmetics.id(p.getUuid()));
			if (r == null) continue;
			long age = now - r[1];
			if (age > LIFE) continue;
			float in = Math.min(1, age / 220f), pop = in < 1 ? in * (1 + (float) Math.sin(in * Math.PI) * 0.6f) : 1;
			int a = (int) (255 * Math.min(1, (LIFE - age) / 400f));
			if (a < 8) continue;
			if (p == mc.player && mc.options.getPerspective().isFirstPerson()) {
				// you can't see your own head: a small one so you know it worked
				icon(ctx, (int) r[0], w / 2f, h / 2f - 34, 18 * pop, a);
				continue;
			}
			if (p.isInvisible() || p.squaredDistanceTo(mc.player) > 48 * 48 || p != mc.player && !mc.player.canSee(p)) continue;
			double[] s = Project.toScreen(p.getLerpedPos(td).add(0, p.getHeight() + 0.95 + Math.sin(age / 260.0) * 0.05, 0), w, h);
			if (s == null) continue;
			float size = (float) Math.max(12, Math.min(40, 190 / Math.max(3, s[2]))) * pop;
			// a teammate's card sits right there: go above it
			float lift = dev.luca.deflink.team.TeamStore.get().mateByUuid(p.getUuidAsString()) != null && Config.get().cardStyle != Config.CardStyle.OFF ? 62 * (float) Math.max(0.55, Math.min(1, 10 / Math.max(s[2], 1))) : 0;
			icon(ctx, (int) r[0], (float) s[0], (float) s[1] - lift - size / 2, size, a);
		}
	}
}
