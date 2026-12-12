package dev.luca.deflink.cosmetics;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.CosmeticNet;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/** Kill effects: when you kill a player, your effect plays where they died (others with Deflink see it too). */
public final class KillEffects {
	private KillEffects() {}

	private static final Random R = new Random();

	/** Called when a death message says I killed someone. */
	public static void onMyKill(String victim) {
		MinecraftClient mc = MinecraftClient.getInstance();
		String fx = Config.get().cosmetics.getOrDefault(Catalog.Slot.KILL.name(), "");
		if (fx.isEmpty() || mc.world == null || mc.player == null) return;
		Vec3d at = null;
		for (PlayerEntity p : mc.world.getPlayers()) if (p.getName().getString().equals(victim)) at = p.getEntityPos();
		if (at == null) return;
		play(fx, at);
		JsonObject e = new JsonObject();
		e.addProperty("k", fx);
		e.addProperty("x", Math.round(at.x * 10) / 10.0);
		e.addProperty("y", Math.round(at.y * 10) / 10.0);
		e.addProperty("z", Math.round(at.z * 10) / 10.0);
		CosmeticNet.emote(mc.player.getUuid().toString(), e);
	}

	private static void sound(MinecraftClient mc, Vec3d at, String id, float vol, float pitch) {
		mc.world.playSoundClient(at.x, at.y, at.z, SoundEvent.of(Identifier.ofVanilla(id)), SoundCategory.PLAYERS, vol, pitch, false);
	}

	private static void burst(MinecraftClient mc, ParticleEffect e, Vec3d at, int n, double spread, double up) {
		for (int i = 0; i < n; i++) {
			mc.particleManager.addParticle(e, at.x + (R.nextDouble() - 0.5) * 0.6, at.y + 0.2 + R.nextDouble() * 1.6, at.z + (R.nextDouble() - 0.5) * 0.6,
					(R.nextDouble() - 0.5) * spread, R.nextDouble() * up, (R.nextDouble() - 0.5) * spread);
		}
	}

	public static void play(String fx, Vec3d at) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null || mc.player.getEntityPos().squaredDistanceTo(at) > 128 * 128) return;
		switch (fx) {
			case "lightning" -> {
				LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(mc.world, SpawnReason.TRIGGERED);
				if (bolt != null) {
					bolt.refreshPositionAfterTeleport(at.x, at.y, at.z);
					bolt.setCosmetic(true);
					mc.world.addEntity(bolt);
				}
			}
			case "confetti" -> {
				for (int i = 0; i < 70; i++) {
					int c = net.minecraft.util.math.MathHelper.hsvToRgb(R.nextFloat(), 0.8f, 1f);
					burst(mc, new DustParticleEffect(c, 1.3f), at, 1, 0.6, 0.5);
				}
				burst(mc, ParticleTypes.FIREWORK, at, 25, 0.4, 0.4);
				sound(mc, at, "entity.firework_rocket.twinkle", 1f, 1f);
				sound(mc, at, "entity.firework_rocket.blast", 0.8f, 1.2f);
			}
			case "blood" -> {
				burst(mc, new BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.REDSTONE_BLOCK.getDefaultState()), at, 60, 0.5, 0.4);
				burst(mc, new DustParticleEffect(0x6E0606, 1.8f), at, 30, 0.3, 0.2);
				burst(mc, ParticleTypes.DAMAGE_INDICATOR, at, 10, 0.3, 0.3);
				sound(mc, at, "entity.player.hurt", 1f, 0.7f);
			}
			case "souls" -> {
				burst(mc, ParticleTypes.SOUL, at, 30, 0.1, 0.15);
				burst(mc, ParticleTypes.SCULK_SOUL, at, 15, 0.1, 0.15);
				burst(mc, ParticleTypes.SOUL_FIRE_FLAME, at, 20, 0.15, 0.1);
				sound(mc, at, "particle.soul_escape", 1.5f, 0.8f);
			}
			case "explosion" -> {
				mc.particleManager.addParticle(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 1, at.z, 0, 0, 0);
				burst(mc, ParticleTypes.LARGE_SMOKE, at, 20, 0.3, 0.2);
				sound(mc, at, "entity.generic.explode", 1f, 1f);
			}
			case "ender" -> {
				burst(mc, ParticleTypes.PORTAL, at, 80, 2.0, 1.0);
				burst(mc, ParticleTypes.REVERSE_PORTAL, at, 40, 0.3, 0.3);
				sound(mc, at, "entity.enderman.teleport", 1f, 0.6f);
			}
			default -> {}
		}
	}
}
