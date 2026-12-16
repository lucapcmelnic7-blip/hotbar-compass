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

	/** The dying body near a spot (so others' screens can move it too), or null. */
	public static net.minecraft.entity.LivingEntity findBody(Vec3d at) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return null;
		net.minecraft.entity.LivingEntity best = null;
		double bd = 2.5 * 2.5;
		for (net.minecraft.entity.Entity e : mc.world.getEntities()) {
			if (!(e instanceof net.minecraft.entity.LivingEntity l) || e == mc.player) continue;
			if (!l.isDead() && l.deathTime <= 0) continue;
			double d = e.getEntityPos().squaredDistanceTo(at);
			if (d < bd) { bd = d; best = l; }
		}
		return best;
	}

	private static void kill(int id, Vec3d at) {
		if (!done.add(id)) return;
		if (done.size() > 200) done.clear();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null) return;
		net.minecraft.entity.Entity victim = mc.world.getEntityById(id);
		boolean mob = !(victim instanceof PlayerEntity);
		if (!mob) dev.luca.deflink.team.Streaks.onKill(at);
		String fx = Config.get().cosmetics.getOrDefault(Catalog.Slot.KILL.name(), "");
		if (fx.isEmpty()) return;
		if (mob && !Config.get().killFxMobs) return;
		play(fx, at, victim instanceof net.minecraft.entity.LivingEntity l ? l : findBody(at));
		JsonObject e = new JsonObject();
		e.addProperty("k", fx);
		if (mob) e.addProperty("m", true);
		e.addProperty("x", Math.round(at.x * 10) / 10.0);
		e.addProperty("y", Math.round(at.y * 10) / 10.0);
		e.addProperty("z", Math.round(at.z * 10) / 10.0);
		CosmeticNet.emote(mc.player.getUuid().toString(), e);
	}

	/** Called when a death message says I killed someone. */
	public static void onMyKill(String victim) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null) return;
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
		final long start = System.currentTimeMillis();
		final net.minecraft.entity.LivingEntity body;
		final Vec3d bodyStart;
		final net.minecraft.block.BlockState ground;
		final long seed = R.nextLong();
		boolean hit;
		int tick;
		float yaw;

		Run(String fx, Vec3d at, net.minecraft.entity.LivingEntity body, net.minecraft.block.BlockState ground) {
			this.fx = fx; this.at = at; this.body = body; this.ground = ground;
			this.bodyStart = body == null ? at : body.getEntityPos();
		}

		float ms() { return System.currentTimeMillis() - start; }
	}

	private static final java.util.List<Run> runs = new java.util.ArrayList<>();

	public static void play(String fx, Vec3d at) { play(fx, at, findBody(at)); }

	public static void play(String fx, Vec3d at, net.minecraft.entity.LivingEntity body) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null || mc.player.getEntityPos().squaredDistanceTo(at) > 128 * 128) return;
		if (runs.size() > 12) runs.remove(0);
		net.minecraft.block.BlockState ground = mc.world.getBlockState(net.minecraft.util.math.BlockPos.ofFloored(at.x, at.y - 0.5, at.z));
		if (ground.isAir() || !ground.getFluidState().isEmpty()) ground = net.minecraft.block.Blocks.DIRT.getDefaultState();
		Run r = new Run(fx, at, body, ground);
		synchronized (runs) { runs.add(r); }
		start(mc, r);
	}

	private static final float RB_R = 2.6f, RB_W = 0.75f;

	/** A point on the rainbow arc: g 0..1 from the pot end to the far end, across 0..1 from inner to outer edge. */
	private static Vec3d rainbowPoint(Run r, float g, float across) {
		double ang = Math.PI * g, rad = RB_R - RB_W / 2 + RB_W * across;
		double rx = Math.cos(r.yaw), rz = Math.sin(r.yaw);
		return r.at.add(rx * Math.cos(ang) * rad, Math.sin(ang) * rad, rz * Math.cos(ang) * rad);
	}

	private static Vec3d rainbowEnd(Run r, int end) {
		Vec3d p = rainbowPoint(r, end, 0.5f);
		return new Vec3d(p.x, r.at.y, p.z);
	}

		/** Move the victim's body (it lies there for a moment after dying) without the game pulling it back. */
	private static void moveBody(Run r, Vec3d to, float yaw) {
		net.minecraft.entity.LivingEntity b = r.body;
		if (b == null || b.isRemoved()) return;
		b.updateTrackedPositionAndAngles(to, yaw, b.getPitch());
		b.setPosition(to);
		b.setYaw(yaw);
		b.setBodyYaw(yaw);
	}

	/** Advance running effects; called every client tick. */
	public static void tickRuns(MinecraftClient mc) {
		synchronized (runs) {
			if (mc.world == null || runs.isEmpty()) { runs.clear(); return; }
			java.util.Iterator<Run> it = runs.iterator();
			while (it.hasNext()) {
				Run r = it.next();
				r.tick++;
				if (r.tick > 100 || !step(mc, r)) it.remove();
			}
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
				FxRender.add(FxRender.Kind.SPLAT, at, 5000, 0x0D0D0D, 1.3f);
				Juice.flash(at, 0xDDEBFF, 250, 1f);
				Juice.debris(r.ground, at, 6, 3.5, 6, 0.3f, false);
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
				Juice.flash(at, 0xFFB050, 300, 1f);
				Juice.debris(r.ground, at, 12, 5, 8, 0.35f, false);
				Juice.debris(net.minecraft.block.Blocks.TNT.getDefaultState(), at, 3, 4, 9, 0.25f, false);
				FxRender.add(FxRender.Kind.SPLAT, at, 6000, 0x161008, 2f);
				burst(mc, ParticleTypes.LAVA, at, 14, 0.5, 0.6);
				burst(mc, ParticleTypes.FLAME, at, 30, 0.4, 0.3);
				sound(mc, at, "entity.generic.explode", 1f, 1f);
			}
			case "ender" -> {
				// the ground cracks open into the void
				Juice.flash(at, 0x5A1AA0, 250, 0.8f);
				Juice.debris(r.ground, at, 8, 3, 6, 0.3f, false);
				FxRender.add(FxRender.Kind.RING, at, 500, 0xB060FF, 3f);
				burst(mc, ParticleTypes.REVERSE_PORTAL, at, 50, 1.2, 0.6);
				sound(mc, at, "block.end_portal.spawn", 0.6f, 1.6f);
				sound(mc, at, "entity.enderman.scream", 0.5f, 0.6f);
			}
			case "tornado" -> {
				FxRender.add(FxRender.Kind.RING, at, 1500, 0xE8F4F4, 3.5f);
				sound(mc, at, "entity.breeze.wind_burst", 1f, 0.6f);
				sound(mc, at, "entity.breeze.whirl", 1f, 0.8f);
				sound(mc, at, "item.elytra.flying", 0.7f, 1.4f);
			}
			case "totem" -> {
				// instant pop: the totem bursts out of the body, light rays, rings, particles everywhere
				Juice.flash(at, 0xFFE070, 350, 0.9f);
				FxRender.add(FxRender.Kind.GLOW, at.add(0, 1.4, 0), 500, 0xFFF0A0, 5f);
				FxRender.add(FxRender.Kind.RING, at, 700, 0xFFD040, 4.5f);
				FxRender.add(FxRender.Kind.RING, at.add(0, 0.05, 0), 1000, 0x9CFF5A, 3f);
				FxRender.add(FxRender.Kind.PILLAR, at, 900, 0xCFFF80, 0.7f);
				for (int i = 0; i < 140; i++) {
					double a = R.nextDouble() * Math.PI * 2, sp = 0.4 + R.nextDouble() * 0.9;
					pt(mc, ParticleTypes.TOTEM_OF_UNDYING, at.x, at.y + 1.3, at.z, Math.cos(a) * sp, 0.25 + R.nextDouble() * 0.9, Math.sin(a) * sp);
				}
				sound(mc, at, "item.totem.use", 1f, 1f);
				sound(mc, at, "entity.firework_rocket.large_blast", 0.8f, 1.3f);
			}
			case "frost" -> {
				// ice spikes burst out of the ground and freeze the body solid
				Juice.flash(at, 0xBFE8FF, 300, 0.8f);
				FxRender.add(FxRender.Kind.SPLAT, at, 5000, 0xBFE8FF, 2f);
				FxRender.add(FxRender.Kind.RING, at, 600, 0xA8DCFF, 3.5f);
				burst(mc, ParticleTypes.SNOWFLAKE, at, 60, 0.6, 0.4);
				burst(mc, new BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.PACKED_ICE.getDefaultState()), at, 30, 0.6, 0.5);
				sound(mc, at, "block.glass.place", 1f, 0.6f);
				sound(mc, at, "entity.player.hurt_freeze", 1f, 0.8f);
				sound(mc, at, "block.amethyst_block.place", 1f, 0.6f);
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
			case "rainbow" -> {
				sound(mc, at, "block.amethyst_block.resonate", 1f, 1.2f);
				sound(mc, at, "block.note_block.chime", 0.8f, 1.6f);
				// the arc faces whoever is watching
				r.yaw = (float) Math.toRadians(mc.gameRenderer.getCamera().getYaw());
				// a soft cloud where the rainbow lands (the pot of gold is at the other end)
				Vec3d end = rainbowEnd(r, 1);
				for (int k = 0; k < 6; k++)
					SoftFx.add(SoftFx.SMOKE, end.x + (R.nextDouble() - 0.5) * 0.6, end.y + R.nextDouble() * 0.4, end.z + (R.nextDouble() - 0.5) * 0.6)
							.vel(0, 0.005, 0).size(0.3f, 0.6f).life(2.2f).col(0xFFFFFF).lit().a(0.9f).spin(0.01f);
			}
			case "meteor" -> {
				sound(mc, at.add(6, 14, 3), "entity.blaze.shoot", 1f, 0.4f);
				sound(mc, at.add(6, 14, 3), "entity.ghast.shoot", 0.8f, 0.5f);
			}
			default -> {}
		}
	}

	/** Following ticks; return false when the effect is done. */
	private static boolean step(MinecraftClient mc, Run r) {
		Vec3d at = r.at;
		int t = r.tick;
		switch (r.fx) {
			case "lightning" -> {
				// two more strikes right after the first, around the body, and sparks running over the ground
				if (t == 3 || t == 6) {
					double a = R.nextDouble() * Math.PI * 2;
					Vec3d p = at.add(Math.cos(a) * 1.4, 0, Math.sin(a) * 1.4);
					FxRender.add(FxRender.Kind.BOLT, p, 450, 0xD8E8FF, 20);
					FxRender.add(FxRender.Kind.GLOW, p.add(0, 0.5, 0), 300, 0xCFE4FF, 2.5f);
					FxRender.add(FxRender.Kind.SPLAT, p, 4000, 0x111111, 0.8f);
					burst(mc, ParticleTypes.ELECTRIC_SPARK, p, 20, 0.7, 0.5);
					sound(mc, p, "entity.lightning_bolt.impact", 1f, 1.3f);
					Juice.flash(at, 0xDDEBFF, 150, 0.6f);
				}
				if (t < 16) for (int i = 0; i < 3; i++) {
					double a = R.nextDouble() * Math.PI * 2, rr = 0.3 + t * 0.15;
					pt(mc, ParticleTypes.ELECTRIC_SPARK, at.x + Math.cos(a) * rr, at.y + 0.1, at.z + Math.sin(a) * rr, 0, 0.02, 0);
				}
				return t < 16;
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
				float ms = r.ms();
				// yanked down: slow for a blink, then gone
				float sink = Math.max(0, (ms - 120) / 650f);
				if (sink <= 1.2f) moveBody(r, r.bodyStart.add(0, -3 * sink * sink * sink, 0), r.body == null ? 0 : r.body.getYaw() + 18);
				for (int i = 0; i < 14; i++) {
					double a = R.nextDouble() * Math.PI * 2, rr = 2 + R.nextDouble() * 1.5;
					pt(mc, ParticleTypes.REVERSE_PORTAL, at.x + Math.cos(a) * rr, at.y + 0.1 + R.nextDouble() * 1.5, at.z + Math.sin(a) * rr,
							-Math.cos(a) * 0.18 - Math.sin(a) * 0.08, -0.05, -Math.sin(a) * 0.18 + Math.cos(a) * 0.08);
				}
				if (t % 2 == 0) pt(mc, ParticleTypes.SQUID_INK, at.x, at.y + 0.05, at.z, 0, -0.08, 0);
				if (!r.hit && ms >= 1250) {
					// the hole slams shut
					r.hit = true;
					FxRender.add(FxRender.Kind.GLOW, at.add(0, 0.3, 0), 450, 0xA040FF, 4f);
					FxRender.add(FxRender.Kind.RING, at, 800, 0xC080FF, 4f);
					burst(mc, ParticleTypes.PORTAL, at, 80, 2.5, 1);
					burst(mc, ParticleTypes.WITCH, at, 30, 0.4, 0.3);
					Juice.flash(at, 0x9040FF, 300, 0.8f);
					sound(mc, at, "entity.enderman.teleport", 1f, 0.5f);
					sound(mc, at, "block.end_portal_frame.fill", 1f, 0.5f);
				}
				return ms < 1600;
			}
			case "tornado" -> {
				// spins up at once, sucks up the ground, then throws the body out
				float ms = r.ms();
				for (int k = 0; k < 6; k++) {
					double y = R.nextDouble() * 6, a = R.nextDouble() * Math.PI * 2, rr = funnel(y) * 1.05;
					double sp = 0.35 + y * 0.05;
					pt(mc, new DustParticleEffect(0xA9AFB4, 1.1f), at.x + Math.cos(a) * rr, at.y + y, at.z + Math.sin(a) * rr, -Math.sin(a) * sp, 0.06, Math.cos(a) * sp);
				}
				if (t % 2 == 0 && ms < 1700) {
					// ground pieces sucked in from around the funnel
					double a = R.nextDouble() * Math.PI * 2;
					Vec3d from = at.add(Math.cos(a) * 3, 0.2, Math.sin(a) * 3);
					Juice.piece(r.ground, from, new Vec3d(-Math.cos(a) * 3 - Math.sin(a) * 4, 9, -Math.sin(a) * 3 + Math.cos(a) * 4), 0.25f, at.y, 1200);
				}
				if (t % 10 == 0) sound(mc, at, "entity.breeze.idle_ground", 0.9f, 0.6f);
				if (ms < 1800) {
					float up = Math.min(1f, ms / 900f);
					up = 1 - (1 - up) * (1 - up);
					double ang = ms / 110.0;
					moveBody(r, r.bodyStart.add(Math.cos(ang) * 1.1 * up, 4 * up, Math.sin(ang) * 1.1 * up), (float) Math.toDegrees(ang) * 3);
				} else {
					// thrown away from the funnel
					float k = Math.min(1f, (ms - 1800) / 450f);
					double ang = 1800 / 110.0;
					moveBody(r, r.bodyStart.add(Math.cos(ang) * (1.1 + 6 * k), 4 + 2.5 * k - 7 * k * k, Math.sin(ang) * (1.1 + 6 * k)), (float) Math.toDegrees(ang) * 3 + k * 720);
				}
				if (!r.hit && ms >= 1800) {
					r.hit = true;
					burst(mc, ParticleTypes.GUST_EMITTER_LARGE, at.add(0, 3, 0), 1, 0.1, 0.1);
					Juice.debris(r.ground, at.add(0, 2.5, 0), 10, 7, 4, 0.3f, false);
					sound(mc, at, "entity.breeze.wind_burst", 1.2f, 0.7f);
					Juice.flash(at, 0xE0E6EA, 200, 0.5f);
				}
				return ms < 2400;
			}
			case "totem" -> {
				float ms = r.ms();
				// it spirals up leaving a trail, then bursts into sparkles
				if (ms < 1100) {
					Vec3d p = totemPos(r, ms);
					pt(mc, ParticleTypes.TOTEM_OF_UNDYING, p.x, p.y, p.z, (R.nextDouble() - 0.5) * 0.1, -0.05, (R.nextDouble() - 0.5) * 0.1);
					pt(mc, ParticleTypes.END_ROD, p.x, p.y, p.z, 0, 0, 0);
				}
				if (!r.hit && ms >= 1100) {
					r.hit = true;
					Vec3d p = totemPos(r, 1100);
					FxRender.add(FxRender.Kind.GLOW, p, 450, 0xFFF4B0, 3.5f);
					for (int i = 0; i < 60; i++) pt(mc, ParticleTypes.FIREWORK, p.x, p.y, p.z, (R.nextDouble() - 0.5) * 0.6, (R.nextDouble() - 0.3) * 0.6, (R.nextDouble() - 0.5) * 0.6);
					for (int i = 0; i < 40; i++) pt(mc, ParticleTypes.TOTEM_OF_UNDYING, p.x, p.y, p.z, (R.nextDouble() - 0.5) * 0.8, (R.nextDouble() - 0.2) * 0.8, (R.nextDouble() - 0.5) * 0.8);
					sound(mc, p, "entity.firework_rocket.twinkle", 1f, 1.4f);
				}
				return ms < 1500;
			}
			case "frost" -> {
				float ms = r.ms();
				if (ms < 1150) moveBody(r, r.bodyStart, r.body == null ? 0 : r.body.getYaw());
				if (t % 2 == 0 && ms < 1150) pt(mc, ParticleTypes.SNOWFLAKE, at.x + (R.nextDouble() - 0.5) * 2, at.y + 2.5, at.z + (R.nextDouble() - 0.5) * 2, 0, -0.05, 0);
				if (!r.hit && ms >= 1150) {
					// shatter: real ice pieces fly everywhere
					r.hit = true;
					FxRender.add(FxRender.Kind.RING, at, 700, 0xE0F4FF, 4f);
					FxRender.add(FxRender.Kind.GLOW, at.add(0, 1, 0), 300, 0xE6F6FF, 3.5f);
					Juice.debris(net.minecraft.block.Blocks.ICE.getDefaultState(), at.add(0, 0.8, 0), 14, 6, 7, 0.32f, false);
					Juice.debris(net.minecraft.block.Blocks.PACKED_ICE.getDefaultState(), at.add(0, 0.4, 0), 10, 5, 6, 0.26f, false);
					burst(mc, new BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.PACKED_ICE.getDefaultState()), at, 80, 0.7, 0.6);
					Juice.flash(at, 0xE0F4FF, 220, 0.6f);
					sound(mc, at, "block.glass.break", 1.2f, 0.6f);
					sound(mc, at, "block.amethyst_cluster.break", 1f, 0.7f);
				}
				return ms < 1300;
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
				Vec3d pot = rainbowEnd(r, 0);
				// sparkles running along the arc while it grows
				if (t < 14) {
					float g = Math.min(1f, t / 12f);
					Vec3d p = rainbowPoint(r, g, 0.5f);
					SoftFx.add(SoftFx.STAR, p.x, p.y, p.z).vel(0, -0.01, 0).size(0.25f, 0).life(0.8f).col(rainbow(g)).tw(0.5f).spin(0.1f);
				}
				if (t == 12) {
					sound(mc, pot, "entity.player.levelup", 0.7f, 1.4f);
					sound(mc, pot, "block.amethyst_block.chime", 1f, 1.5f);
					// the pot bursts with gold coins
					for (int i = 0; i < 34; i++) {
						double a = R.nextDouble() * Math.PI * 2, sp = 0.05 + R.nextDouble() * 0.12;
						SoftFx.P c = SoftFx.add(SoftFx.COIN, pot.x, pot.y + 0.75, pot.z).vel(Math.cos(a) * sp, 0.25 + R.nextDouble() * 0.2, Math.sin(a) * sp)
								.grav(0.03f).drag(0.985f).size(0.13f, 0.12f).life(2.2f + R.nextFloat()).spin(0.35f + R.nextFloat() * 0.3f);
						c.bounce = true;
					}
					for (int i = 0; i < 16; i++)
						SoftFx.add(SoftFx.STAR, pot.x + (R.nextDouble() - 0.5), pot.y + 0.8 + R.nextDouble(), pot.z + (R.nextDouble() - 0.5))
								.size(0.3f, 0).life(0.7f + R.nextFloat() * 0.4f).col(0xFFE070).tw(0.5f).spin(0.1f);
					FxRender.add(FxRender.Kind.RING, pot, 900, 0xFFD040, 2.2f);
				}
				if (t > 12 && t < 40 && t % 4 == 0) sound(mc, pot, "entity.experience_orb.pickup", 0.4f, 0.8f + R.nextFloat() * 0.8f);
				if (t > 12 && t < 50 && t % 3 == 0)
					SoftFx.add(SoftFx.STAR, pot.x + (R.nextDouble() - 0.5) * 0.7, pot.y + 0.7 + R.nextDouble() * 0.3, pot.z + (R.nextDouble() - 0.5) * 0.7)
							.vel(0, 0.01, 0).size(0.18f, 0).life(0.6f).col(0xFFF0A0).tw(0.6f);
				return t < 56;
			}
			case "meteor" -> {
				// a real burning rock falls from the sky (drawn in render), trails fire, hits and stays smoking for a moment
				float ms = r.ms();
				if (ms < FALL_MS) {
					Vec3d p = meteorPos(r, ms / FALL_MS);
					FxRender.add(FxRender.Kind.GLOW, p, 220, 0xFF7020, 1.6f);
					for (int i = 0; i < 8; i++) pt(mc, ParticleTypes.FLAME, p.x + (R.nextDouble() - 0.5) * 0.6, p.y + (R.nextDouble() - 0.5) * 0.6, p.z + (R.nextDouble() - 0.5) * 0.6, 0, 0.02, 0);
					pt(mc, ParticleTypes.LARGE_SMOKE, p.x, p.y + 0.3, p.z, 0, 0.03, 0);
					pt(mc, ParticleTypes.LAVA, p.x, p.y, p.z, 0, 0, 0);
				}
				if (!r.hit && ms >= FALL_MS) {
					r.hit = true;
					FxRender.add(FxRender.Kind.GLOW, at.add(0, 0.8, 0), 500, 0xFF8030, 6f);
					FxRender.add(FxRender.Kind.RING, at, 700, 0xFF6010, 6f);
					FxRender.add(FxRender.Kind.RING, at.add(0, 0.05, 0), 1100, 0xFFC060, 3.5f);
					FxRender.add(FxRender.Kind.SPLAT, at, 6000, 0x1A1008, 2.4f);
					Juice.flash(at, 0xFF9040, 400, 1f);
					Juice.debris(r.ground, at, 14, 6, 9, 0.38f, false);
					Juice.debris(net.minecraft.block.Blocks.MAGMA_BLOCK.getDefaultState(), at, 6, 5, 10, 0.28f, true);
					pt(mc, ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.5, at.z, 0, 0, 0);
					burst(mc, ParticleTypes.LAVA, at, 24, 0.7, 0.8);
					burst(mc, new BlockStateParticleEffect(ParticleTypes.BLOCK, r.ground), at, 60, 0.8, 0.7);
					ring(mc, ParticleTypes.FLAME, at, 0.1, 0.4, 30, 0.3, 0.02);
					sound(mc, at, "entity.generic.explode", 1.2f, 0.7f);
					sound(mc, at, "block.basalt.break", 1f, 0.5f);
				}
				if (r.hit && t % 3 == 0) pt(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x + (R.nextDouble() - 0.5) * 0.5, at.y + 0.4, at.z + (R.nextDouble() - 0.5) * 0.5, 0, 0.04, 0);
				return ms < FALL_MS + 3200;
			}
			default -> {}
		}
		return false;
	}

	private static final float FALL_MS = 450;

	/** Where the totem is: bursts out at chest height, then spirals upwards. */
	private static Vec3d totemPos(Run r, float ms) {
		float up = Math.max(0, (ms - 260) / 840f);
		double a = up * Math.PI * 3;
		return r.at.add(Math.cos(a) * 0.6 * up, 1.4 + up * up * 3.5, Math.sin(a) * 0.6 * up);
	}

	/** Tornado radius at height y. */
	private static double funnel(double y) { return 0.3 + y * 0.12 + y * y * 0.05; }

	private static Vec3d meteorPos(Run r, float k) {
		k = Math.max(0, Math.min(1, k));
		float e = k * k; // speeds up as it falls
		return r.at.add(7 * (1 - e), 0.4 + 18 * (1 - e), 3.5 * (1 - e));
	}

	private static final Identifier TOTEM = Identifier.ofVanilla("textures/item/totem_of_undying.png");
	private static final Identifier HOLE = Identifier.of("deflink", "textures/fx/splat.png");
	private static final Identifier RING_TEX = Identifier.of("deflink", "textures/fx/ring.png");

	private static void renderRainbow(net.minecraft.client.util.math.MatrixStack m, net.minecraft.client.render.VertexConsumerProvider vcp, Vec3d cam, Run r, float ms) {
		int full = net.minecraft.client.render.LightmapTextureManager.MAX_LIGHT_COORDINATE;
		// the arc grows across the sky, glows, then fades
		float grow = Math.min(1f, ms / 600f);
		grow = 1 - (1 - grow) * (1 - grow) * (1 - grow);
		float alpha = ms < 2200 ? 1 : Math.max(0, 1 - (ms - 2200) / 600f);
		if (alpha > 0) {
			net.minecraft.client.render.VertexConsumer vc = vcp.getBuffer(net.minecraft.client.render.RenderLayers.eyes(SoftFx.TEX));
			net.minecraft.client.util.math.MatrixStack.Entry e = m.peek();
			int segs = 40;
			int n = Math.max(1, Math.round(segs * grow));
			for (int i = 0; i < n; i++) {
				float g0 = i / (float) segs, g1 = Math.min(grow, (i + 1) / (float) segs);
				float shimmer = 0.75f + 0.25f * (float) Math.sin(ms / 140f - i * 0.4f);
				int k = (int) (235 * alpha * shimmer);
				int c = 0xFF000000 | (k << 16) | (k << 8) | k;
				Vec3d a0 = rainbowPoint(r, g0, 0).subtract(cam), a1 = rainbowPoint(r, g0, 1).subtract(cam);
				Vec3d b0 = rainbowPoint(r, g1, 0).subtract(cam), b1 = rainbowPoint(r, g1, 1).subtract(cam);
				float u0 = 0.5f + 0.25f * g0, u1 = 0.5f + 0.25f * g1;
				// v 0.75 = red (outer), 1.0 = violet (inner)
				for (int side = 0; side < 2; side++) {
					Vec3d[] q = side == 0 ? new Vec3d[]{a0, b0, b1, a1} : new Vec3d[]{a1, b1, b0, a0};
					float[] vv = side == 0 ? new float[]{1f, 1f, 0.75f, 0.75f} : new float[]{0.75f, 0.75f, 1f, 1f};
					float[] uu = {u0, u1, u1, u0};
					for (int j = 0; j < 4; j++) SoftFx.vert(vc, e, (float) q[j].x, (float) q[j].y, (float) q[j].z, uu[j], vv[j], c, full);
				}
			}
		}
		// the pot of gold pops up at the end of the rainbow
		if (ms > 350 && ms < 3000) {
			CosmeticModel pot = CosmeticModel.get("pot_of_gold");
			if (pot != null) {
				Vec3d p = rainbowEnd(r, 0).subtract(cam);
				float s = Juice.pop(Math.min(1f, (ms - 350) / 320f)) * (ms > 2600 ? 1 - (ms - 2600) / 400f : 1);
				float shake = ms > 600 && ms < 760 ? (float) Math.sin(ms / 12f) * 0.08f : 0;
				m.push();
				m.translate(p.x, p.y, p.z);
				m.multiply(new org.joml.Quaternionf().rotationY(-r.yaw + (float) Math.PI / 2 + shake));
				m.scale(s * 1.4f / 16f, -s * 1.4f / 16f, s * 1.4f / 16f);
				MinecraftClient mc = MinecraftClient.getInstance();
				int light = mc.world == null ? full : net.minecraft.client.render.WorldRenderer.getLightmapCoordinates(mc.world, net.minecraft.util.math.BlockPos.ofFloored(r.at.x, r.at.y + 0.5, r.at.z));
				pot.renderDirect(m, vcp, light);
				m.pop();
			}
		}
	}

	/** Draws the solid parts of running kill effects (called from FxRender while drawing the world). */
	static void render(net.minecraft.client.util.math.MatrixStack m, net.minecraft.client.render.VertexConsumerProvider vcp, Vec3d cam) {
		MinecraftClient mc = MinecraftClient.getInstance();
		java.util.List<Run> list;
		synchronized (runs) { list = new java.util.ArrayList<>(runs); }
		Juice.renderDebris(m, vcp, cam);
		int full = net.minecraft.client.render.LightmapTextureManager.MAX_LIGHT_COORDINATE;
		int overlay = net.minecraft.client.render.OverlayTexture.DEFAULT_UV;
		for (Run r : list) {
			float ms = r.ms();
			Vec3d at = r.at;
			m.push();
			m.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			switch (r.fx) {
					case "totem" -> {
					// light rays behind it
					if (ms < 900) {
						m.push();
						m.translate(0, 1.4, 0);
						m.multiply(mc.gameRenderer.getCamera().getRotation());
						float k = ms / 900f;
						Juice.rays(m, Juice.rayBuffer(vcp), 14, 1.5f + 3.5f * (1 - (1 - k) * (1 - k)), 0.28f, 0xFFE070, 0.85f * (1 - k), ms / 700f, r.seed);
						m.pop();
					}
					if (ms < 1100) {
						// pops to full size at once (overshooting), tumbling like the real totem animation, then flies up spinning
						Vec3d p = totemPos(r, ms).subtract(at);
						float size = 1.7f * Juice.pop(Math.min(1f, ms / 260f)) * (ms > 900 ? 1 - (ms - 900) / 200f : 1);
						m.translate(p.x, p.y, p.z);
						float spin = (float) (ms < 260 ? ms / 260.0 * Math.PI * 4 : Math.PI * 4 + (ms - 260) / 1000.0 * Math.PI * 6);
						m.multiply(new org.joml.Quaternionf().rotationY(spin));
						m.multiply(new org.joml.Quaternionf().rotationX((float) Math.sin(ms / 120.0) * 0.35f * Math.max(0, 1 - ms / 700f)));
						itemSprite(m, vcp.getBuffer(net.minecraft.client.render.RenderLayers.entityCutoutNoCull(TOTEM)), size, full, overlay);
					}
				}
				case "rainbow" -> {
					m.pop();
					m.push();
					renderRainbow(m, vcp, cam, r, ms);
				}
				case "meteor" -> {
					if (ms < FALL_MS) {
						Vec3d p = meteorPos(r, ms / FALL_MS).subtract(at);
						m.translate(p.x, p.y, p.z);
						m.multiply(new org.joml.Quaternionf().rotationXYZ(ms / 90f, ms / 130f, ms / 70f));
						block(mc, m, vcp, net.minecraft.block.Blocks.MAGMA_BLOCK.getDefaultState(), 1.3f, full, overlay);
					} else if (ms < FALL_MS + 3200) {
						// the meteorite stuck in the ground, cooling down, then sinking away
						float left = FALL_MS + 3200 - ms;
						float sinkAway = left < 600 ? (600 - left) / 600f : 0;
						m.translate(0, -0.45 - sinkAway * 1.2, 0);
						m.multiply(new org.joml.Quaternionf().rotationXYZ(0.5f, (r.seed & 255) / 40f, 0.35f));
						boolean hot = ms < FALL_MS + 1600;
						block(mc, m, vcp, (hot ? net.minecraft.block.Blocks.MAGMA_BLOCK : net.minecraft.block.Blocks.BLACKSTONE).getDefaultState(), 1.1f,
								hot ? full : net.minecraft.client.render.WorldRenderer.getLightmapCoordinates(mc.world, net.minecraft.util.math.BlockPos.ofFloored(at.add(0, 1, 0))), overlay);
					}
				}
					case "frost" -> {
					if (ms < 1170) {
						int light = net.minecraft.client.render.WorldRenderer.getLightmapCoordinates(mc.world, net.minecraft.util.math.BlockPos.ofFloored(at.add(0, 1, 0)));
						// the ice block around the body, popping in
						float g = Juice.pop(Math.min(1f, ms / 200f));
						m.push();
						m.scale(1.3f * g, 2.1f * g, 1.3f * g);
						m.translate(-0.5, 0, -0.5);
						mc.getBlockRenderManager().renderBlockAsEntity(net.minecraft.block.Blocks.ICE.getDefaultState(), m, vcp, light, overlay);
						m.pop();
						// spikes shooting out of the ground around it, leaning outwards
						for (int i = 0; i < 7; i++) {
							double a = i * Math.PI * 2 / 7 + (r.seed & 7);
							float rise = Juice.pop(Math.min(1f, Math.max(0, ms - i * 25) / 180f));
							float h = (1.3f + ((r.seed >> i) & 3) * 0.35f) * rise;
							if (h <= 0.02f) continue;
							m.push();
							m.translate(Math.cos(a) * 1.5, 0, Math.sin(a) * 1.5);
							m.multiply(new org.joml.Quaternionf().rotationY((float) -a).rotateZ(-0.45f));
							m.scale(0.32f, h, 0.32f);
							m.translate(-0.5, 0, -0.5);
							mc.getBlockRenderManager().renderBlockAsEntity(net.minecraft.block.Blocks.PACKED_ICE.getDefaultState(), m, vcp, light, overlay);
							m.pop();
						}
					}
				}
				case "ender" -> {
					// a black hole in the ground with a purple swirling rim: snaps open, slams shut
					float open = Juice.pop(Math.min(1f, ms / 220f)), close = ms > 1100 ? Math.max(0, 1 - (ms - 1100) / 150f) : 1;
					float rad = 1.7f * open * close;
					if (rad > 0.02f) {
						m.translate(0, 0.04, 0);
						m.multiply(new org.joml.Quaternionf().rotationY(ms / 120f));
						flat(m, vcp.getBuffer(net.minecraft.client.render.RenderLayers.text(HOLE)), rad, 0xF5050008, full);
						m.translate(0, 0.01, 0);
						m.multiply(new org.joml.Quaternionf().rotationY(-ms / 60f));
						flat(m, vcp.getBuffer(net.minecraft.client.render.RenderLayers.text(RING_TEX)), rad * 1.15f, 0xE09A40FF, full);
						flat(m, vcp.getBuffer(net.minecraft.client.render.RenderLayers.text(RING_TEX)), rad * 0.75f, 0xB0602090, full);
					}
				}
				case "tornado" -> {
					// the funnel: stacked spinning rings of wind; it whips up from the ground in a blink
					float life = Math.min(1f, Math.min(ms / 120f, (2400 - ms) / 400f));
					if (life > 0) {
						int grown = (int) Math.min(26, 3 + ms / 12f);
						for (int i = 0; i < grown; i++) {
							double y = i * 0.25;
							float rad = (float) funnel(y);
							int alpha = (int) (life * (225 - Math.abs(i - 13) * 7));
							m.push();
							m.translate(0, y, 0);
							m.translate(Math.sin(ms / 160.0 + i * 0.25) * y * 0.06, 0, Math.cos(ms / 200.0 + i * 0.2) * y * 0.06); // the funnel sways
							m.multiply(new org.joml.Quaternionf().rotationY(ms / (45f + i * 3) + i));
							flat(m, vcp.getBuffer(net.minecraft.client.render.RenderLayers.text(RING_TEX)), rad, (alpha << 24) | (i % 2 == 0 ? 0x9AA2A8 : 0x6F777D), full);
							m.pop();
						}
					}
					// a few blocks of the ground caught in the wind
					for (int i = 0; i < 6; i++) {
						double a = ms / (260.0 + i * 25) + i * 1.05, y = 0.6 + ((ms / 900.0 + i * 0.37) % 1) * 4.5, rr = 0.6 + y * 0.35;
						m.push();
						m.translate(Math.cos(a) * rr, y, Math.sin(a) * rr);
						m.multiply(new org.joml.Quaternionf().rotationXYZ(ms / 200f + i, ms / 170f, i));
						float fade = Math.min(1f, Math.min(ms / 300f, (2500 - ms) / 300f));
						if (fade > 0) block(mc, m, vcp, r.ground, 0.32f * fade,
								net.minecraft.client.render.WorldRenderer.getLightmapCoordinates(mc.world, net.minecraft.util.math.BlockPos.ofFloored(at.add(0, 2, 0))), overlay);
						m.pop();
					}
				}
				default -> {}
			}
			m.pop();
		}
	}

	/** A block of the given size centred on the current point. */
	private static void block(MinecraftClient mc, net.minecraft.client.util.math.MatrixStack m, net.minecraft.client.render.VertexConsumerProvider vcp,
			net.minecraft.block.BlockState st, float size, int light, int overlay) {
		m.push();
		m.scale(size, size, size);
		m.translate(-0.5, -0.5, -0.5);
		mc.getBlockRenderManager().renderBlockAsEntity(st, m, vcp, light, overlay);
		m.pop();
	}

	/** An item picture with real thickness (layers, like a held item), centred, size blocks tall. */
	private static void itemSprite(net.minecraft.client.util.math.MatrixStack m, net.minecraft.client.render.VertexConsumer vc, float size, int light, int overlay) {
		float h = size / 2, depth = size / 16f;
		for (int i = 0; i < 6; i++) {
			float z = -depth / 2 + depth * i / 5f;
			net.minecraft.client.util.math.MatrixStack.Entry e = m.peek();
			// both sides, so it shows while spinning
			sv(vc, e, -h, -h, z, 0, 1, light, overlay); sv(vc, e, h, -h, z, 1, 1, light, overlay);
			sv(vc, e, h, h, z, 1, 0, light, overlay); sv(vc, e, -h, h, z, 0, 0, light, overlay);
			sv(vc, e, -h, h, z, 0, 0, light, overlay); sv(vc, e, h, h, z, 1, 0, light, overlay);
			sv(vc, e, h, -h, z, 1, 1, light, overlay); sv(vc, e, -h, -h, z, 0, 1, light, overlay);
		}
	}

	private static void sv(net.minecraft.client.render.VertexConsumer vc, net.minecraft.client.util.math.MatrixStack.Entry e, float x, float y, float z, float u, float v, int light, int overlay) {
		vc.vertex(e, x, y, z).color(0xFFFFFFFF).texture(u, v).overlay(overlay).light(light).normal(e, 0, 0, 1);
	}

	private static void flat(net.minecraft.client.util.math.MatrixStack m, net.minecraft.client.render.VertexConsumer vc, float r, int argb, int light) {
		net.minecraft.client.util.math.MatrixStack.Entry e = m.peek();
		vc.vertex(e, -r, 0, -r).color(argb).texture(0, 0).light(light);
		vc.vertex(e, -r, 0, r).color(argb).texture(0, 1).light(light);
		vc.vertex(e, r, 0, r).color(argb).texture(1, 1).light(light);
		vc.vertex(e, r, 0, -r).color(argb).texture(1, 0).light(light);
		vc.vertex(e, r, 0, -r).color(argb).texture(1, 0).light(light);
		vc.vertex(e, r, 0, r).color(argb).texture(1, 1).light(light);
		vc.vertex(e, -r, 0, r).color(argb).texture(0, 1).light(light);
		vc.vertex(e, -r, 0, -r).color(argb).texture(0, 0).light(light);
	}
}
