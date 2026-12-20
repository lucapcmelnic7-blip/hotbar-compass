package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Purgatory;
import dev.defynex.purgatory.net.Net;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;

/** Everything the sectors look and feel like on your screen: frost bar, wind, snowstorms, souls over the lake. */
public final class Weather {
	private Weather() {}

	private static float frost, frostShown;
	private static float storm, stormShown, stormX = 1, stormZ = 0;
	private static int ambient = 100;
	private static float windX = 0.8f, windZ = 0.6f;
	private static int warn, gust;
	private static final Random R = Random.create();

	public static void frost(Net.Frost f) { frost = f.value(); }
	public static void storm(Net.Storm s) { storm = s.strength(); stormX = s.dx(); stormZ = s.dz(); }
	public static void wind(Net.Wind w) {
		windX = w.dx();
		windZ = w.dz();
		warn = w.warn();
		gust = w.gust();
	}

	private static String sector(MinecraftClient mc) {
		if (mc.world == null) return "";
		var id = mc.world.getRegistryKey().getValue();
		return id.getNamespace().equals(Purgatory.MOD_ID) ? id.getPath() : "";
	}

	public static void reset() { frost = frostShown = storm = stormShown = 0; warn = gust = 0; Echo.clear(); WindLines.clear(); }

	public static void tick(MinecraftClient mc) {
		String s = sector(mc);
		if (s.isEmpty()) { reset(); return; }
		frostShown += (frost - frostShown) * 0.25f;
		stormShown += ((s.equals("forest") || s.equals("ash") ? storm : 0) - stormShown) * 0.08f;
		ClientPlayerEntity p = mc.player;
		ClientWorld w = mc.world;
		if (p == null || mc.isPaused()) return;
		Echo.tick(w);
		ambience(mc, w, p, s);
		switch (s) {
			case "lake" -> {
				// souls drifting low over the black water
				// souls: small pale-blue lights drifting low over the water, the only thing you can see
				for (int i = 0; i < 3; i++) {
					double x = p.getX() + (R.nextDouble() - 0.5) * 40, z = p.getZ() + (R.nextDouble() - 0.5) * 40;
					w.addParticleClient(i == 0 ? ParticleTypes.SOUL : ParticleTypes.SOUL_FIRE_FLAME, x, 63.3 + R.nextDouble() * 2.5, z,
							(R.nextDouble() - 0.5) * 0.01, 0.006, (R.nextDouble() - 0.5) * 0.01);
				}
			}
			case "mountain" -> {
				if (warn > 0) warn--; else if (gust > 0) gust--;
				WindLines.tick(w, p, windX, windZ, gust > 0 ? 0.9 : warn > 0 ? 0.5 : 0.22, R);
				// the wind you can see: streaks of snow and ice running with it, thick before and during a gust
				int n = gust > 0 ? 26 : warn > 0 ? 14 : 5;
				double sp = gust > 0 ? 1.6 : warn > 0 ? 0.9 : 0.45;
				for (int i = 0; i < n; i++) {
					double x = p.getX() - windX * 14 + (R.nextDouble() - 0.5) * 30;
					double z = p.getZ() - windZ * 14 + (R.nextDouble() - 0.5) * 30;
					double y = p.getY() + (R.nextDouble() - 0.3) * 8;
					w.addParticleClient(ParticleTypes.SNOWFLAKE, x, y, z, windX * sp, -0.02, windZ * sp);
				}
				if (gust > 0 && R.nextInt(3) == 0)
					w.addParticleClient(ParticleTypes.CLOUD, p.getX() - windX * 10 + (R.nextDouble() - 0.5) * 16, p.getY() + R.nextDouble() * 3,
							p.getZ() - windZ * 10 + (R.nextDouble() - 0.5) * 16, windX * 0.9, 0, windZ * 0.9);
			}
			case "forest" -> {
				int n = 3 + (int) (stormShown * 60);
				double sp = 0.05 + stormShown * 1.1;
				for (int i = 0; i < n; i++) {
					double x = p.getX() + (R.nextDouble() - 0.5) * 34, z = p.getZ() + (R.nextDouble() - 0.5) * 34;
					w.addParticleClient(ParticleTypes.SNOWFLAKE, x, p.getY() + R.nextDouble() * 12 - 2, z, sp, -0.08 - stormShown * 0.1, sp * 0.4);
				}
			}
			case "ash" -> {
				int n = (int) (stormShown * 70); // the biome itself drifts ash all the time; this is the storm
				double sp = 0.05 + stormShown * 1.2;
				for (int i = 0; i < n; i++) {
					double x = p.getX() - stormX * 10 + (R.nextDouble() - 0.5) * 34, z = p.getZ() - stormZ * 10 + (R.nextDouble() - 0.5) * 34;
					w.addParticleClient(stormShown > 0.2 && i % 3 == 0 ? ParticleTypes.ASH : ParticleTypes.WHITE_ASH, x, p.getY() + R.nextDouble() * 10 - 2, z,
							stormX * sp, -0.01, stormZ * sp);
				}
			}
			case "sky" -> {
				WindLines.tick(w, p, 0.8, 0.3, 0.12, R);
				int still = dev.defynex.purgatory.Clouds.still(p);
				if (still >= dev.defynex.purgatory.Clouds.WARN_AT && p.isOnGround() && R.nextInt(2) == 0)
					w.addParticleClient(ParticleTypes.CLOUD, p.getX() + (R.nextDouble() - 0.5), p.getY() + 0.1, p.getZ() + (R.nextDouble() - 0.5), 0, -0.05, 0);
				if (R.nextInt(4) == 0) w.addParticleClient(ParticleTypes.CLOUD, p.getX() + (R.nextDouble() - 0.5) * 40, p.getY() - 1 + R.nextDouble() * 3,
						p.getZ() + (R.nextDouble() - 0.5) * 40, 0.04, 0, 0.01);
			}
			case "lava" -> {
				for (int i = 0; i < 3; i++) {
					double x = p.getX() + (R.nextDouble() - 0.5) * 40, z = p.getZ() + (R.nextDouble() - 0.5) * 40;
					w.addParticleClient(R.nextBoolean() ? ParticleTypes.LAVA : ParticleTypes.SMOKE, x, 31.2, z, 0, 0.05, 0);
				}
			}
			default -> {}
		}
	}

	/** A quiet bed of sound under each sector. */
	private static void ambience(MinecraftClient mc, ClientWorld w, ClientPlayerEntity p, String s) {
		if (--ambient > 0) return;
		ambient = 80 + R.nextInt(160);
		net.minecraft.sound.SoundEvent ev;
		float vol = 0.6f, pitch = 0.8f + R.nextFloat() * 0.3f;
		switch (s) {
			case "lake" -> { ev = net.minecraft.sound.SoundEvents.AMBIENT_SOUL_SAND_VALLEY_MOOD.value(); vol = 0.8f; }
			case "mountain", "sky" -> { ev = net.minecraft.sound.SoundEvents.ITEM_ELYTRA_FLYING; vol = 0.25f; pitch = 0.5f; ambient = 200; }
			case "forest" -> { ev = net.minecraft.sound.SoundEvents.AMBIENT_SOUL_SAND_VALLEY_ADDITIONS.value(); vol = 0.4f; }
			case "hollow" -> { ev = net.minecraft.sound.SoundEvents.AMBIENT_CAVE.value(); vol = 0.7f; }
			case "ash" -> { ev = net.minecraft.sound.SoundEvents.AMBIENT_BASALT_DELTAS_MOOD.value(); vol = 0.7f; }
			default -> { ev = net.minecraft.sound.SoundEvents.AMBIENT_NETHER_WASTES_MOOD.value(); vol = 0.8f; }
		}
		w.playSoundClient(p.getX(), p.getY(), p.getZ(), ev, net.minecraft.sound.SoundCategory.AMBIENT, vol, pitch, false);
	}

	public static void render(DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		String s = sector(mc);
		if (s.isEmpty() || mc.options.hudHidden) return;
		int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
		if (stormShown > 0.01f) {
			int a = (int) (stormShown * (s.equals("ash") ? 170 : 150));
			ctx.fill(0, 0, sw, sh, (a << 24) | (s.equals("ash") ? 0x8A847C : 0xE4EAF0));
		}
		boolean cold = s.equals("mountain") || s.equals("forest");
		if (!cold || mc.player == null || mc.player.isCreative() || mc.player.isSpectator()) return;
		// the frost bar: a thin ice-blue line over the hunger bar, with a crystal mark; it shakes when full
		float f = MathHelper.clamp(frostShown / 100f, 0, 1);
		int x = sw / 2 + 10, y = sh - 52, wd = 81;
		if (f >= 0.99f) { x += R.nextInt(3) - 1; y += R.nextInt(3) - 1; }
		ctx.fill(x - 1, y - 1, x + wd + 1, y + 4, 0xC0101820);
		ctx.fill(x, y, x + wd, y + 3, 0xFF26323C);
		int fill = Math.round(wd * f);
		int col = f < 0.5f ? 0xFF9FD6F2 : f < 0.85f ? 0xFFCDEBFA : 0xFFFFFFFF;
		ctx.fill(x + wd - fill, y, x + wd, y + 3, col);
		ctx.fill(x + wd - fill, y, x + wd, y + 1, 0x60FFFFFF);
		// crystal
		int cx = x - 6, cy = y + 1;
		ctx.fill(cx, cy - 3, cx + 1, cy + 4, 0xFFBFE6FF);
		ctx.fill(cx - 3, cy, cx + 4, cy + 1, 0xFFBFE6FF);
		ctx.fill(cx - 2, cy - 2, cx - 1, cy - 1, 0xFF8CC7EA);
		ctx.fill(cx + 2, cy - 2, cx + 3, cy - 1, 0xFF8CC7EA);
		ctx.fill(cx - 2, cy + 2, cx - 1, cy + 3, 0xFF8CC7EA);
		ctx.fill(cx + 2, cy + 2, cx + 3, cy + 3, 0xFF8CC7EA);
	}
}
