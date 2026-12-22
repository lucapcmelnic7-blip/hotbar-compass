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
			case "wave" -> { if (R.nextInt(4) == 0) add(mc, ParticleTypes.END_ROD, x - rx * 0.45, head + 0.5, z - rz * 0.45, 0, 0.02, 0); }
			case "clap" -> { if (beat(p, ms, 250)) { add(mc, ParticleTypes.CRIT, x + fx * 0.5, y + 1.3, z + fz * 0.5, 0, 0.1, 0); sound(mc, p, "entity.player.attack.weak", 0.4f, 1.6f); } }
			case "cheer" -> {
				if (R.nextInt(2) == 0) add(mc, new DustParticleEffect(MathHelper.hsvToRgb(R.nextFloat(), 0.8f, 1f), 1f),
						x + (R.nextDouble() - 0.5), head + 0.8, z + (R.nextDouble() - 0.5), 0, 0.05, 0);
				if (beat(p, ms, 600)) add(mc, ParticleTypes.FIREWORK, x, head + 0.9, z, 0, 0.1, 0);
			}
			case "dance", "disco", "headbang" -> {
				if (beat(p, ms, id.equals("headbang") ? 400 : 400)) {
					add(mc, ParticleTypes.NOTE, x + (R.nextDouble() - 0.5) * 0.8, head + 0.6, z + (R.nextDouble() - 0.5) * 0.8, R.nextDouble(), 0, 0);
				}
				if (id.equals("disco") && R.nextInt(2) == 0) {
					double a = ms / 200.0;
					add(mc, new DustParticleEffect(MathHelper.hsvToRgb((float) (a / 6 % 1), 0.9f, 1f), 1f), x + Math.cos(a) * 0.9, y + 0.1, z + Math.sin(a) * 0.9, 0, 0, 0);
				}
			}
			case "spin" -> {
				double a = ms / 70.0;
				add(mc, ParticleTypes.CLOUD, x + Math.cos(a) * 0.9, y + 0.1, z + Math.sin(a) * 0.9, 0, 0.01, 0);
				add(mc, ParticleTypes.SWEEP_ATTACK, x + Math.cos(a) * 0.8, y + 1.3, z + Math.sin(a) * 0.8, 0, 0, 0);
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
			case "sleep", "lay" -> {
				if (id.equals("sleep") && beat(p, ms, 1200)) {
					// rising "z"s: three little puffs, each bigger
					for (int i = 0; i < 3; i++) add(mc, ParticleTypes.WHITE_SMOKE, x + rx * 0.2 * i, y + 0.6 + i * 0.25, z + rz * 0.2 * i, 0, 0.02, 0);
				}
			}
			case "sit" -> { if (R.nextInt(40) == 0) add(mc, ParticleTypes.NOTE, x, head, z, R.nextDouble(), 0, 0); }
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
