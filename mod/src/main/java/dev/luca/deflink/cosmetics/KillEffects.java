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

	private static int lastTarget = -1;
	private static long lastHit;
	private static Vec3d lastPos;
	private static final java.util.Set<Integer> done = new java.util.HashSet<>();

	/** I hit something: if it dies soon after, that's my kill (works for mobs, and on servers that hide death messages). */
	public static void onAttack(net.minecraft.entity.Entity e) {
		if (!(e instanceof net.minecraft.entity.LivingEntity)) return;
		lastTarget = e.getId();
		lastHit = System.currentTimeMillis();
		lastPos = e.getEntityPos();
	}

	public static void tick(MinecraftClient mc) {
		if (lastTarget < 0 || mc.world == null) return;
		if (System.currentTimeMillis() - lastHit > 4000) { lastTarget = -1; return; }
		net.minecraft.entity.Entity e = mc.world.getEntityById(lastTarget);
		if (e instanceof net.minecraft.entity.LivingEntity l) {
			lastPos = l.getEntityPos();
			if (l.isDead() || l.deathTime > 0) { kill(lastTarget, lastPos); lastTarget = -1; }
		}
	}

	private static void kill(int id, Vec3d at) {
		if (!done.add(id)) return;
		if (done.size() > 200) done.clear();
		MinecraftClient mc = MinecraftClient.getInstance();
		String fx = Config.get().cosmetics.getOrDefault(Catalog.Slot.KILL.name(), "");
		if (fx.isEmpty() || mc.player == null) return;
		play(fx, at);
		JsonObject e = new JsonObject();
		e.addProperty("k", fx);
		e.addProperty("x", Math.round(at.x * 10) / 10.0);
		e.addProperty("y", Math.round(at.y * 10) / 10.0);
		e.addProperty("z", Math.round(at.z * 10) / 10.0);
		CosmeticNet.emote(mc.player.getUuid().toString(), e);
	}

	/** Called when a death message says I killed someone. */
	public static void onMyKill(String victim) {
		MinecraftClient mc = MinecraftClient.getInstance();
		String fx = Config.get().cosmetics.getOrDefault(Catalog.Slot.KILL.name(), "");
		if (fx.isEmpty() || mc.world == null || mc.player == null) return;
		Vec3d at = null;
		int id = -1;
		for (PlayerEntity p : mc.world.getPlayers()) if (p.getName().getString().equals(victim)) { at = p.getEntityPos(); id = p.getId(); }
		if (at == null) return;
		kill(id, at);
	}

	private static void sound(MinecraftClient mc, Vec3d at, String id, float vol, float pitch) {
		mc.world.playSoundClient(at.x, at.y, at.z, SoundEvent.of(Identifier.ofVanilla(id)), SoundCategory.PLAYERS, vol, pitch, false);
	}

	private static void pt(MinecraftClient mc, ParticleEffect e, double x, double y, double z, double vx, double vy, double vz) {
		mc.particleManager.addParticle(e, x, y, z, vx, vy, vz);
	}

	private static void burst(MinecraftClient mc, ParticleEffect e, Vec3d at, int n, double spread, double up) {
		for (int i = 0; i < n; i++) {
			pt(mc, e, at.x + (R.nextDouble() - 0.5) * 0.6, at.y + 0.2 + R.nextDouble() * 1.6, at.z + (R.nextDouble() - 0.5) * 0.6,
					(R.nextDouble() - 0.5) * spread, R.nextDouble() * up, (R.nextDouble() - 0.5) * spread);
		}
	}

	/** n particles on a flat circle, flying outwards at speed sp. */
	private static void ring(MinecraftClient mc, ParticleEffect e, Vec3d at, double y, double r, int n, double sp, double vy) {
		double off = R.nextDouble();
		for (int i = 0; i < n; i++) {
			double a = (i + off) / n * Math.PI * 2, c = Math.cos(a), s = Math.sin(a);
			pt(mc, e, at.x + c * r, at.y + y, at.z + s * r, c * sp, vy, s * sp);
		}
	}

	private static int rainbow(float h) { return net.minecraft.util.math.MathHelper.hsvToRgb(((h % 1) + 1) % 1, 0.85f, 1f); }

	/** A kill effect that keeps going for a while (about 1-2 seconds). */
	private static final class Run {
		final String fx;
		final Vec3d at;
		int tick;
		Run(String fx, Vec3d at) { this.fx = fx; this.at = at; }
	}

	private static final java.util.List<Run> runs = new java.util.ArrayList<>();

	public static void play(String fx, Vec3d at) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null || mc.player.getEntityPos().squaredDistanceTo(at) > 128 * 128) return;
		if (runs.size() > 12) runs.remove(0);
		Run r = new Run(fx, at);
		runs.add(r);
		start(mc, r);
	}

	/** Advance running effects; called every client tick. */
	public static void tickRuns(MinecraftClient mc) {
		if (mc.world == null || runs.isEmpty()) { runs.clear(); return; }
		java.util.Iterator<Run> it = runs.iterator();
		while (it.hasNext()) {
			Run r = it.next();
			r.tick++;
			if (r.tick > 40 || !step(mc, r)) it.remove();
		}
	}

	/** What happens the moment the kill lands. */
	private static void start(MinecraftClient mc, Run r) {
		Vec3d at = r.at;
		Vec3d mid = at.add(0, 1, 0);
		switch (r.fx) {
			case "lightning" -> {
				FxRender.add(FxRender.Kind.BOLT, at, 700, 0xBFD8FF, 22);
				FxRender.add(FxRender.Kind.GLOW, mid, 500, 0xCFE4FF, 3.5f);
				FxRender.add(FxRender.Kind.RING, at, 900, 0x9FC8FF, 3.5f);
				try {
					LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(mc.world, SpawnReason.TRIGGERED);
					if (bolt != null) {
						bolt.refreshPositionAfterTeleport(at.x, at.y, at.z);
						bolt.setCosmetic(true);
						mc.world.addEntity(bolt);
					}
				} catch (Throwable ignored) {
				}
				burst(mc, ParticleTypes.ELECTRIC_SPARK, at, 40, 0.8, 0.6);
				ring(mc, ParticleTypes.END_ROD, at, 0.1, 0.3, 24, 0.25, 0.02);
				sound(mc, at, "entity.lightning_bolt.thunder", 0.8f, 1.1f);
				sound(mc, at, "entity.lightning_bolt.impact", 1f, 1f);
			}
			case "confetti" -> {
				FxRender.add(FxRender.Kind.GLOW, mid, 350, 0xFFF2B0, 2f);
				for (int i = 0; i < 80; i++) burst(mc, new DustParticleEffect(rainbow(R.nextFloat()), 1.4f), at, 1, 0.7, 0.6);
				burst(mc, ParticleTypes.FIREWORK, at, 30, 0.5, 0.5);
				sound(mc, at, "entity.firework_rocket.blast", 1f, 1.2f);
				sound(mc, at, "entity.firework_rocket.twinkle", 1f, 1f);
			}
			case "blood" -> {
				FxRender.add(FxRender.Kind.SPLAT, at, 6000, 0x7A0505, 1.4f);
				FxRender.add(FxRender.Kind.SPLAT, at.add(R.nextDouble() - 0.5, 0, R.nextDouble() - 0.5), 5500, 0x5E0303, 0.8f);
				burst(mc, new BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.REDSTONE_BLOCK.getDefaultState()), at, 70, 0.6, 0.5);
				burst(mc, new DustParticleEffect(0x8A0808, 2f), at, 40, 0.4, 0.3);
				burst(mc, ParticleTypes.DAMAGE_INDICATOR, at, 12, 0.3, 0.3);
				sound(mc, at, "entity.player.hurt", 1f, 0.6f);
				sound(mc, at, "block.honey_block.break", 1f, 0.6f);
			}
			case "souls" -> {
				FxRender.add(FxRender.Kind.PILLAR, at, 1800, 0x57E6FF, 0.6f);
				FxRender.add(FxRender.Kind.RING, at, 1200, 0x4FD8F0, 2.5f);
				sound(mc, at, "particle.soul_escape", 2f, 0.7f);
				sound(mc, at, "block.respawn_anchor.deplete", 0.7f, 1.4f);
			}
			case "explosion" -> {
				FxRender.add(FxRender.Kind.GLOW, mid, 450, 0xFFB050, 5f);
				FxRender.add(FxRender.Kind.RING, at, 900, 0xFF9030, 5f);
				pt(mc, ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 1, at.z, 0, 0, 0);
				ring(mc, ParticleTypes.LARGE_SMOKE, at, 0.2, 0.4, 28, 0.35, 0.02);
				burst(mc, ParticleTypes.LAVA, at, 14, 0.5, 0.6);
				burst(mc, ParticleTypes.FLAME, at, 30, 0.4, 0.3);
				sound(mc, at, "entity.generic.explode", 1f, 1f);
			}
			case "ender" -> sound(mc, at, "block.portal.trigger", 0.4f, 2f);
			case "tornado" -> {
				FxRender.add(FxRender.Kind.RING, at, 1500, 0xE8F4F4, 2.5f);
				sound(mc, at, "entity.breeze.wind_burst", 1f, 0.8f);
				sound(mc, at, "entity.breeze.whirl", 1f, 1f);
			}
			case "totem" -> {
				FxRender.add(FxRender.Kind.GLOW, mid, 600, 0xFFE070, 3f);
				FxRender.add(FxRender.Kind.RING, at, 1100, 0xFFD040, 3f);
				FxRender.add(FxRender.Kind.PILLAR, at, 1200, 0xA8FF60, 0.45f);
				burst(mc, ParticleTypes.TOTEM_OF_UNDYING, at, 70, 1.0, 1.0);
				sound(mc, at, "item.totem.use", 0.6f, 1.3f);
			}
			case "frost" -> {
				FxRender.add(FxRender.Kind.SPLAT, at, 5000, 0xBFE8FF, 1.6f);
				FxRender.add(FxRender.Kind.RING, at, 900, 0xA8DCFF, 3f);
				burst(mc, new BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.PACKED_ICE.getDefaultState()), at, 60, 0.5, 0.5);
				burst(mc, ParticleTypes.SNOWFLAKE, at, 50, 0.3, 0.2);
				sound(mc, at, "block.glass.break", 1f, 0.7f);
				sound(mc, at, "entity.player.hurt_freeze", 1f, 1f);
			}
			case "hearts" -> {
				FxRender.add(FxRender.Kind.GLOW, mid, 500, 0xFF7ACC, 2.5f);
				// a big heart outline that floats up
				for (int i = 0; i < 40; i++) {
					double t = i / 40.0 * Math.PI * 2;
					double hx = 16 * Math.pow(Math.sin(t), 3) / 16.0, hy = (13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t)) / 16.0;
					pt(mc, ParticleTypes.HEART, at.x + hx * 0.9, at.y + 1.6 + hy * 0.9, at.z, 0, 0.03, 0);
				}
				sound(mc, at, "entity.player.levelup", 0.6f, 1.6f);
				sound(mc, at, "block.amethyst_block.chime", 1f, 1.2f);
			}
			case "sculk" -> {
				FxRender.add(FxRender.Kind.SPLAT, at, 5000, 0x0B3B45, 1.8f);
				FxRender.add(FxRender.Kind.RING, at, 1200, 0x1FB4C8, 4f);
				pt(mc, ParticleTypes.SONIC_BOOM, at.x, at.y + 1, at.z, 0, 0, 0);
				burst(mc, ParticleTypes.SCULK_SOUL, at, 20, 0.15, 0.15);
				sound(mc, at, "entity.warden.sonic_boom", 0.6f, 1.2f);
				sound(mc, at, "block.sculk_shrieker.shriek", 0.6f, 1f);
			}
			case "rainbow" -> sound(mc, at, "block.amethyst_block.resonate", 1f, 1.2f);
			case "meteor" -> sound(mc, at, "entity.blaze.shoot", 1f, 0.5f);
			default -> {}
		}
	}

	/** Following ticks; return false when the effect is done. */
	private static boolean step(MinecraftClient mc, Run r) {
		Vec3d at = r.at;
		int t = r.tick;
		switch (r.fx) {
			case "lightning" -> {
				if (t == 4) FxRender.add(FxRender.Kind.BOLT, at, 400, 0xD8E8FF, 22);
				if (t < 12) burst(mc, ParticleTypes.ELECTRIC_SPARK, at, 4, 0.5, 0.3);
				return t < 12;
			}
			case "confetti" -> {
				// confetti keeps raining down for a moment
				for (int i = 0; i < 6; i++) pt(mc, new DustParticleEffect(rainbow(R.nextFloat()), 1.2f),
						at.x + (R.nextDouble() - 0.5) * 3, at.y + 3 + R.nextDouble(), at.z + (R.nextDouble() - 0.5) * 3, 0, -0.05, 0);
				if (t % 5 == 0) burst(mc, ParticleTypes.FIREWORK, at, 6, 0.3, 0.4);
				return t < 25;
			}
			case "blood" -> {
				if (t < 8) for (int i = 0; i < 6; i++) {
					double a = R.nextDouble() * Math.PI * 2;
					pt(mc, new DustParticleEffect(0x7A0606, 1.6f), at.x, at.y + 1, at.z, Math.cos(a) * 0.25, 0.15, Math.sin(a) * 0.25);
				}
				return t < 8;
			}
			case "souls" -> {
				// two spirals of souls rising out of the body
				for (int k = 0; k < 2; k++) {
					double a = t * 0.45 + k * Math.PI, y = t * 0.12, rr = 0.7 - t * 0.012;
					pt(mc, ParticleTypes.SOUL, at.x + Math.cos(a) * rr, at.y + y, at.z + Math.sin(a) * rr, 0, 0.04, 0);
					pt(mc, ParticleTypes.SOUL_FIRE_FLAME, at.x + Math.cos(a) * rr, at.y + y, at.z + Math.sin(a) * rr, 0, 0.01, 0);
				}
				if (t % 6 == 0) burst(mc, ParticleTypes.SCULK_SOUL, at, 3, 0.05, 0.1);
				return t < 30;
			}
			case "explosion" -> {
				if (t == 3) ring(mc, ParticleTypes.CLOUD, at, 0.2, 0.6, 30, 0.45, 0.03);
				if (t < 10) burst(mc, ParticleTypes.LARGE_SMOKE, at, 3, 0.2, 0.2);
				return t < 10;
			}
			case "ender" -> {
				// portal particles pulled into a ball, then it pops
				if (t < 16) {
					for (int i = 0; i < 12; i++) {
						double th = R.nextDouble() * Math.PI * 2, ph = Math.acos(R.nextDouble() * 2 - 1), rr = 2.2;
						double dx = Math.sin(ph) * Math.cos(th) * rr, dy = Math.cos(ph) * rr, dz = Math.sin(ph) * Math.sin(th) * rr;
						pt(mc, ParticleTypes.REVERSE_PORTAL, at.x + dx, at.y + 1 + dy, at.z + dz, -dx * 0.09, -dy * 0.09, -dz * 0.09);
					}
				}
				if (t == 16) {
					FxRender.add(FxRender.Kind.GLOW, at.add(0, 1, 0), 600, 0xC060FF, 3.5f);
					FxRender.add(FxRender.Kind.RING, at, 1000, 0xA040F0, 3.5f);
					burst(mc, ParticleTypes.PORTAL, at, 90, 2.5, 1.2);
					burst(mc, ParticleTypes.END_ROD, at, 20, 0.4, 0.4);
					sound(mc, at, "entity.enderman.teleport", 1f, 0.6f);
					sound(mc, at, "entity.shulker.shoot", 1f, 0.6f);
				}
				return t < 17;
			}
			case "tornado" -> {
				for (int k = 0; k < 3; k++) {
					double y = ((t * 0.18) + k * 0.9) % 3.2, a = t * 0.7 + k * 2.1, rr = 0.25 + y * 0.45;
					pt(mc, ParticleTypes.CLOUD, at.x + Math.cos(a) * rr, at.y + y, at.z + Math.sin(a) * rr, -Math.sin(a) * 0.12, 0.04, Math.cos(a) * 0.12);
					pt(mc, ParticleTypes.WHITE_ASH, at.x + Math.cos(a + 1) * rr, at.y + y, at.z + Math.sin(a + 1) * rr, 0, 0.05, 0);
				}
				return t < 34;
			}
			case "totem" -> {
				if (t < 15 && t % 3 == 0) ring(mc, ParticleTypes.TOTEM_OF_UNDYING, at, 0.1 + t * 0.15, 0.8, 16, 0.05, 0.12);
				return t < 15;
			}
			case "frost" -> {
				if (t < 20) pt(mc, ParticleTypes.SNOWFLAKE, at.x + (R.nextDouble() - 0.5) * 2, at.y + 2, at.z + (R.nextDouble() - 0.5) * 2, 0, -0.05, 0);
				return t < 20;
			}
			case "hearts" -> {
				if (t < 20 && t % 2 == 0) burst(mc, ParticleTypes.HEART, at, 1, 0.1, 0.1);
				return t < 20;
			}
			case "sculk" -> {
				if (t < 20) ring(mc, ParticleTypes.SCULK_SOUL, at, 0.1, 0.3 + t * 0.18, 6, 0, 0.03);
				return t < 20;
			}
			case "rainbow" -> {
				// rainbow rings that climb up and spread out
				if (t < 24 && t % 2 == 0) {
					int c = rainbow(t / 24f);
					ring(mc, new DustParticleEffect(c, 1.3f), at, 0.1 + t * 0.09, 0.5 + t * 0.03, 22, 0.04, 0.02);
					if (t % 6 == 0) FxRender.add(FxRender.Kind.RING, at, 900, c, 2.5f);
				}
				return t < 24;
			}
			case "meteor" -> {
				// a fireball falls from the sky, then hits
				if (t < 12) {
					double h = 14 * (1 - t / 12.0), side = 6 * (1 - t / 12.0);
					Vec3d p = at.add(side, h, side * 0.5);
					FxRender.add(FxRender.Kind.GLOW, p, 160, 0xFF7020, 1.4f);
					for (int i = 0; i < 6; i++) pt(mc, ParticleTypes.FLAME, p.x, p.y, p.z, (R.nextDouble() - 0.5) * 0.1, 0.05, (R.nextDouble() - 0.5) * 0.1);
					pt(mc, ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 0, 0.02, 0);
				}
				if (t == 12) {
					FxRender.add(FxRender.Kind.GLOW, at.add(0, 0.8, 0), 500, 0xFF8030, 4.5f);
					FxRender.add(FxRender.Kind.RING, at, 1000, 0xFF6010, 4.5f);
					FxRender.add(FxRender.Kind.SPLAT, at, 5000, 0x1A1008, 1.6f);
					pt(mc, ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.5, at.z, 0, 0, 0);
					burst(mc, ParticleTypes.LAVA, at, 20, 0.6, 0.7);
					ring(mc, ParticleTypes.FLAME, at, 0.1, 0.4, 30, 0.3, 0.02);
					sound(mc, at, "entity.generic.explode", 1f, 0.8f);
				}
				return t < 13;
			}
			default -> {}
		}
		return false;
	}
}
