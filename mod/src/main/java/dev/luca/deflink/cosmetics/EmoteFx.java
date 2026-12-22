package dev.luca.deflink.cosmetics;

import dev.luca.deflink.config.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Particles and little sounds that go with emotes (for everyone emoting nearby). */
public final class EmoteFx {
	private EmoteFx() {}

	private static final Random R = new Random();
	private static final Map<Integer, Integer> lastBeat = new HashMap<>();

	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null || !Config.get().showCosmetics || Config.get().lite || Config.get().panicHidden) return;
		for (PlayerEntity p : mc.world.getPlayers()) {
			if (p.squaredDistanceTo(mc.player) > 48 * 48) continue;
			Object[] em = Cosmetics.emoteOfEntity(p.getId());
			if (em == null) { lastBeat.remove(p.getId()); continue; }
			String id = (String) em[0];
			long ms = (Long) em[1];
			play(mc, p, id, ms);
		}
	}

	private static void add(MinecraftClient mc, ParticleEffect e, double x, double y, double z, double vx, double vy, double vz) {
		mc.particleManager.addParticle(e, x, y, z, vx, vy, vz);
	}

	/** A coloured music note that floats up and sways. */
	private static void note(double x, double y, double z) {
		SoftFx.add(SoftFx.NOTE, x + (R.nextDouble() - 0.5) * 0.9, y, z + (R.nextDouble() - 0.5) * 0.9).vel((R.nextDouble() - 0.5) * 0.02, 0.035, (R.nextDouble() - 0.5) * 0.02)
				.size(0.1f, 0.13f).life(1.5f).col(MathHelper.hsvToRgb(R.nextFloat(), 0.65f, 1f)).lit().drag(1);
	}

	private static void sound(MinecraftClient mc, PlayerEntity p, String id, float vol, float pitch) {
		mc.world.playSoundClient(p.getX(), p.getY(), p.getZ(), SoundEvent.of(Identifier.ofVanilla(id)), SoundCategory.PLAYERS, vol, pitch, false);
	}

	/** True once each time the emote passes a beat of the given length. */
	private static boolean beat(PlayerEntity p, long ms, int every) {
		int b = (int) (ms / every);
		Integer last = lastBeat.get(p.getId());
		if (last != null && last == b) return false;
		lastBeat.put(p.getId(), b);
		return last != null;
	}

	private static void play(MinecraftClient mc, PlayerEntity p, String id, long ms) {
		double yaw = Math.toRadians(p.getBodyYaw());
		double fx = -Math.sin(yaw), fz = Math.cos(yaw); // forward
		double rx = -fz, rz = fx;                         // right
		double x = p.getX(), y = p.getY(), z = p.getZ();
		double head = y + 1.75;
		switch (id) {
			case "wave" -> { if (R.nextInt(5) == 0) SoftFx.add(SoftFx.STAR, x + rx * 0.6, head + 0.45, z + rz * 0.6).vel(0, 0.02, 0).size(0.08f, 0.02f).life(0.6f).col(0xFFF0B0); }
			case "clap" -> { if (beat(p, ms, 250)) { add(mc, ParticleTypes.CRIT, x + fx * 0.5, y + 1.3, z + fz * 0.5, 0, 0.1, 0); sound(mc, p, "entity.player.attack.weak", 0.4f, 1.6f); } }
			case "cheer" -> {
				if (R.nextInt(2) == 0) add(mc, new DustParticleEffect(MathHelper.hsvToRgb(R.nextFloat(), 0.8f, 1f), 1f),
						x + (R.nextDouble() - 0.5), head + 0.8, z + (R.nextDouble() - 0.5), 0, 0.05, 0);
				if (beat(p, ms, 600)) add(mc, ParticleTypes.FIREWORK, x, head + 0.9, z, 0, 0.1, 0);
			}
			case "dance", "disco", "headbang" -> {
				if (beat(p, ms, id.equals("headbang") ? 400 : 400)) {
					note(x, head + 0.35, z);
				}
				if (id.equals("disco") && R.nextInt(2) == 0) {
					double a = ms / 200.0;
					add(mc, new DustParticleEffect(MathHelper.hsvToRgb((float) (a / 6 % 1), 0.9f, 1f), 1f), x + Math.cos(a) * 0.9, y + 0.1, z + Math.sin(a) * 0.9, 0, 0, 0);
				}
			}
			case "spin" -> {
				double a = ms / 70.0;
				for (int i = 0; i < 2; i++) {
					double q = a + i * Math.PI;
					SoftFx.add(SoftFx.DOT, x + Math.cos(q) * 0.85, y + 0.9 + i * 0.35, z + Math.sin(q) * 0.85).size(0.09f, 0.02f).life(0.45f).col(0xCFEFFF);
				}
				if (R.nextInt(3) == 0) SoftFx.add(SoftFx.SMOKE, x + Math.cos(a) * 0.6, y + 0.08, z + Math.sin(a) * 0.6).vel(Math.cos(a) * 0.03, 0.01, Math.sin(a) * 0.03).size(0.1f, 0.22f).life(0.6f).col(0xE8E8E8).lit().a(0.5f);
			}
			case "backflip" -> {
				if (ms < 60) for (int i = 0; i < 10; i++) add(mc, ParticleTypes.CLOUD, x, y + 0.05, z, (R.nextDouble() - 0.5) * 0.3, 0.02, (R.nextDouble() - 0.5) * 0.3);
				if (ms > 950 && ms < 1010) for (int i = 0; i < 10; i++) add(mc, ParticleTypes.CLOUD, x, y + 0.05, z, (R.nextDouble() - 0.5) * 0.3, 0.02, (R.nextDouble() - 0.5) * 0.3);
				if (ms > 250 && ms < 800) add(mc, ParticleTypes.END_ROD, x, y + 1.2, z, 0, 0, 0);
			}
			case "jumpingjacks" -> { if (beat(p, ms, 350)) add(mc, ParticleTypes.SPLASH, x, head, z, 0, 0.1, 0); }
			case "cry" -> {
				// tears from both eyes
				for (int s = -1; s <= 1; s += 2) if (R.nextInt(2) == 0)
					add(mc, ParticleTypes.FALLING_WATER, x + fx * 0.3 + rx * 0.12 * s, head - 0.05, z + fz * 0.3 + rz * 0.12 * s, 0, 0, 0);
			}
			case "laugh" -> { if (beat(p, ms, 450)) add(mc, ParticleTypes.HAPPY_VILLAGER, x + (R.nextDouble() - 0.5) * 0.6, head + 0.4, z + (R.nextDouble() - 0.5) * 0.6, 0, 0, 0); }
			case "hug" -> { if (beat(p, ms, 500)) add(mc, ParticleTypes.HEART, x + fx * 0.6, head + 0.2, z + fz * 0.6, 0, 0.05, 0); }
			case "kneel" -> { if (R.nextInt(5) == 0) add(mc, ParticleTypes.ENCHANT, x + fx * 0.6, y + 1.5, z + fz * 0.6, -fx * 0.5, -0.4, -fz * 0.5); }
			case "victory" -> {
				if (beat(p, ms, 600)) { add(mc, ParticleTypes.TOTEM_OF_UNDYING, x, head + 0.6, z, 0, 0.3, 0); sound(mc, p, "entity.player.levelup", 0.3f, 1.4f); }
				if (R.nextInt(2) == 0) add(mc, ParticleTypes.WAX_ON, x + (R.nextDouble() - 0.5), head + 0.8, z + (R.nextDouble() - 0.5), 0, 0, 0);
			}
			case "sleep" -> {
				// z z z, drifting up from the head and growing (the head is behind the feet when lying down)
				if (beat(p, ms, 900)) SoftFx.add(SoftFx.ZED, x - fx * 0.7 + rx * 0.1, y + 0.55, z - fz * 0.7 + rz * 0.1)
						.vel(rx * 0.008, 0.024, rz * 0.008).size(0.06f, 0.17f).life(2.6f).col(0xD8E8FF).lit().drag(1);
			}
			case "floss", "chicken", "duo_dance", "drums", "airguitar" -> {
				if (beat(p, ms, 380)) note(x, head + 0.35, z);
				if (id.equals("airguitar") && R.nextInt(5) == 0)
					SoftFx.add(SoftFx.BOLT, x + (R.nextDouble() - 0.5), y + 1.1, z + (R.nextDouble() - 0.5)).vel(0, 0.03, 0).size(0.1f, 0.05f).life(0.5f).col(0xFFE060);
			}
			case "robot" -> { if (beat(p, ms, 350)) { SoftFx.add(SoftFx.BOLT, x + (R.nextDouble() - 0.5) * 0.9, y + 1 + R.nextDouble() * 0.8, z + (R.nextDouble() - 0.5) * 0.9).size(0.1f, 0.04f).life(0.35f).col(0x80E8FF); sound(mc, p, "block.copper_bulb.turn_on", 0.25f, 1.7f); } }
			case "blowkiss" -> {
				if (ms > 1150 && ms < 1700 && R.nextInt(3) != 0) SoftFx.add(SoftFx.HEART, x + fx * 0.6, head - 0.15, z + fz * 0.6)
						.vel(fx * 0.11 + (R.nextDouble() - 0.5) * 0.04, 0.02, fz * 0.11 + (R.nextDouble() - 0.5) * 0.04).size(0.05f, 0.14f).life(1.4f).col(0xFF5080).lit().drag(0.95f);
			}
			case "meditate" -> {
				double a = ms / 900.0;
				if (R.nextInt(2) == 0) SoftFx.add(SoftFx.DOT, x + Math.cos(a) * 0.8, y + 0.5 + Math.sin(a * 0.7) * 0.4, z + Math.sin(a) * 0.8).vel(0, 0.01, 0).size(0.07f, 0.02f).life(1.2f).col(0x9080FF).fade(0x60F0E0);
				if (beat(p, ms, 2100)) SoftFx.decal(SoftFx.RUNE, x, y + 0.03, z, (float) a, 0.7f, 1.8f, 0x4838A0, true);
			}
			case "popcorn" -> {
				if (R.nextInt(6) == 0) SoftFx.add(SoftFx.POP, x + fx * 0.55, y + 1.25, z + fz * 0.55).vel((R.nextDouble() - 0.5) * 0.06, 0.1 + R.nextDouble() * 0.05, (R.nextDouble() - 0.5) * 0.06)
						.size(0.06f, 0.06f).grav(0.014f).life(1.3f).lit().spin(0.15f).bounce = true;
				if (beat(p, ms, 900)) sound(mc, p, "entity.generic.eat", 0.25f, 1.2f);
			}
			case "rage" -> {
				if (ms < 1500 && R.nextInt(2) == 0) for (int s = -1; s <= 1; s += 2) SoftFx.add(SoftFx.SMOKE, x + rx * 0.27 * s, head + 0.05, z + rz * 0.27 * s).vel(rx * 0.05 * s, 0.02, rz * 0.05 * s).size(0.05f, 0.16f).life(0.5f).col(0xF0F0F0).lit().a(0.7f);
				if (beat(p, ms, 600)) add(mc, ParticleTypes.ANGRY_VILLAGER, x, head + 0.3, z, 0, 0, 0);
			}
			case "worship" -> { if (R.nextInt(3) == 0) add(mc, ParticleTypes.ENCHANT, x + fx, y + 1.2, z + fz, (R.nextDouble() - 0.5), -0.3, (R.nextDouble() - 0.5)); }
			case "swim" -> { if (R.nextInt(2) == 0) SoftFx.add(SoftFx.RING, x + (R.nextDouble() - 0.5) * 0.9, y + 1 + R.nextDouble() * 0.4, z + (R.nextDouble() - 0.5) * 0.9).vel(0, 0.03, 0).size(0.03f, 0.07f).life(1.1f).col(0x90D8FF); }
			case "pushups", "stretch" -> { if (R.nextInt(14) == 0) SoftFx.add(SoftFx.DROP, x + fx * 0.4 + rx * 0.25, y + (id.equals("pushups") ? 0.7 : 1.8), z + fz * 0.4 + rz * 0.25).vel(rx * 0.03, 0.05, rz * 0.03).grav(0.012f).size(0.05f, 0.04f).life(0.7f).col(0x80C8FF).lit(); }
			case "dab" -> { if (ms > 480 && ms < 540) { for (int i = 0; i < 8; i++) { double a = i * Math.PI / 4; SoftFx.add(SoftFx.STREAK, x, head + 0.2, z).vel(Math.cos(a) * 0.12, Math.sin(a) * 0.12, 0).size(0.05f, 0.01f).life(0.35f).col(0x80F0FF); } sound(mc, p, "entity.player.attack.sweep", 0.25f, 1.6f); } }
			case "cartwheel" -> { if (R.nextInt(2) == 0) SoftFx.add(SoftFx.DOT, x + (R.nextDouble() - 0.5), y + 0.8 + (R.nextDouble() - 0.5), z + (R.nextDouble() - 0.5)).size(0.08f, 0.02f).life(0.5f).col(MathHelper.hsvToRgb(ms / 1300f % 1, 0.6f, 1f)); }
			case "sit" -> { if (R.nextInt(70) == 0) note(x, y + 1.3, z); }
			case "think" -> { if (R.nextInt(3) == 0) add(mc, ParticleTypes.ENCHANT, x, head + 0.9, z, (R.nextDouble() - 0.5) * 0.4, -0.5, (R.nextDouble() - 0.5) * 0.4); }
			case "facepalm" -> { if (beat(p, ms, 900)) add(mc, ParticleTypes.SMOKE, x + fx * 0.3, head, z + fz * 0.3, 0, 0.03, 0); }
			case "flex" -> { if (beat(p, ms, 500)) { add(mc, ParticleTypes.CRIT, x + rx * 0.6, head + 0.3, z + rz * 0.6, 0, 0.1, 0); add(mc, ParticleTypes.CRIT, x - rx * 0.6, head + 0.3, z - rz * 0.6, 0, 0.1, 0); } }
			case "zombie" -> { if (R.nextInt(4) == 0) add(mc, ParticleTypes.SMOKE, x, y + 0.2, z, 0, 0.01, 0); }
			case "salute" -> { if (beat(p, ms, 1000)) add(mc, ParticleTypes.GLOW, x + fx * 0.3, head + 0.3, z + fz * 0.3, 0, 0, 0); }
			case "yes" -> { if (beat(p, ms, 300)) add(mc, ParticleTypes.HAPPY_VILLAGER, x, head + 0.5, z, 0, 0, 0); }
			case "no" -> { if (beat(p, ms, 300)) add(mc, ParticleTypes.ANGRY_VILLAGER, x, head + 0.5, z, 0, 0, 0); }
			case "tpose" -> { if (R.nextInt(2) == 0) add(mc, ParticleTypes.ELECTRIC_SPARK, x + rx * 0.9, y + 1.4, z + rz * 0.9, 0, 0, 0); }
			default -> {}
		}
	}
}
