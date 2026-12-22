package dev.luca.deflink.cosmetics;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.util.Safe;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.block.Oxidizable;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.entity.state.*;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Little companions. A pet is a real Minecraft mob model that only exists on your screen: it is never put in the
 * world, so it can't be hit, can't push anybody and the server never hears of it. Everyone with Deflink sees it
 * because they know what you wear and move it themselves.
 */
public final class Pets {
	private Pets() {}

	/** size = blocks tall it should look; fly = floats next to you instead of walking behind you. */
	public record Kind(EntityType<?> type, float size, boolean fly, boolean baby, String sound, String look) {}

	private static final Map<String, Kind> KINDS = new LinkedHashMap<>();

	private static void kind(String id, EntityType<?> t, float size, boolean fly, boolean baby, String sound, String look) {
		KINDS.put(id, new Kind(t, size, fly, baby, sound, look));
	}

	static {
		kind("axolotl", EntityType.AXOLOTL, 0.28f, true, false, "entity.axolotl.idle_air", "");
		kind("axolotl_blue", EntityType.AXOLOTL, 0.28f, true, false, "entity.axolotl.idle_air", "BLUE");
		kind("axolotl_gold", EntityType.AXOLOTL, 0.28f, true, false, "entity.axolotl.idle_air", "GOLD");
		kind("allay", EntityType.ALLAY, 0.55f, true, false, "entity.allay.ambient_without_item", "");
		kind("bee", EntityType.BEE, 0.42f, true, false, "entity.bee.loop", "");
		kind("ghastling", EntityType.HAPPY_GHAST, 0.55f, true, true, "entity.ghastling.ambient", "");
		kind("parrot", EntityType.PARROT, 0.6f, true, false, "entity.parrot.ambient", "");
		kind("parrot_blue", EntityType.PARROT, 0.6f, true, false, "entity.parrot.ambient", "BLUE");
		kind("mini_dragon", EntityType.ENDER_DRAGON, 0.62f, true, false, "entity.ender_dragon.ambient", "");
		kind("mini_wither", EntityType.WITHER, 0.7f, true, false, "entity.wither.ambient", "");
		kind("vex", EntityType.VEX, 0.5f, true, false, "entity.vex.ambient", "");
		kind("bat", EntityType.BAT, 0.4f, true, false, "entity.bat.ambient", "");
		kind("phantom", EntityType.PHANTOM, 0.2f, true, false, "entity.phantom.ambient", "");
		kind("blaze", EntityType.BLAZE, 0.65f, true, false, "entity.blaze.ambient", "");
		kind("glow_squid", EntityType.GLOW_SQUID, 0.28f, true, false, "entity.glow_squid.ambient", "");
		kind("nautilus", EntityType.NAUTILUS, 0.45f, true, false, "entity.nautilus.ambient", "");
		kind("cat", EntityType.CAT, 0.45f, false, false, "entity.cat.purreow", "");
		kind("fox", EntityType.FOX, 0.5f, false, false, "entity.fox.ambient", "");
		kind("puppy", EntityType.WOLF, 0.5f, false, true, "entity.wolf.ambient", "");
		kind("chick", EntityType.CHICKEN, 0.4f, false, true, "entity.chicken.ambient", "");
		kind("bunny", EntityType.RABBIT, 0.45f, false, false, "entity.rabbit.ambient", "WHITE");
		kind("frog", EntityType.FROG, 0.42f, false, false, "entity.frog.ambient", "");
		kind("panda", EntityType.PANDA, 0.55f, false, true, "entity.panda.ambient", "");
		kind("piglet", EntityType.PIG, 0.48f, false, true, "entity.pig.ambient", "");
		kind("snifflet", EntityType.SNIFFER, 0.6f, false, true, "entity.sniffer.idle", "");
		kind("slime", EntityType.SLIME, 0.42f, false, false, "entity.slime.squish_small", "");
		kind("copper_golem", EntityType.COPPER_GOLEM, 0.7f, false, false, "entity.copper_golem.spin", "");
		kind("snow_golem", EntityType.SNOW_GOLEM, 0.8f, false, false, "entity.snow_golem.ambient", "");
		kind("creeper", EntityType.CREEPER, 0.75f, false, false, "entity.creeper.primed", "");
		kind("mini_enderman", EntityType.ENDERMAN, 1.05f, false, false, "entity.enderman.ambient", "");
		kind("mini_warden", EntityType.WARDEN, 0.95f, false, false, "entity.warden.ambient", "");
		kind("turtle", EntityType.TURTLE, 0.3f, false, true, "entity.turtle.ambient_land", "");
	}

	public static Kind kindOf(String id) { return KINDS.get(id); }

	private static final class Pet {
		final String id;
		final Kind kind;
		final Entity e;
		Vec3d pos, last, vel = Vec3d.ZERO;
		float yaw, lastYaw, fit;
		int still, hop, love, seen, age;

		Pet(String id, Kind k, Entity e, Vec3d at) {
			this.id = id; this.kind = k; this.e = e; this.pos = this.last = at;
			fit = k.size / Math.max(0.1f, e.getType().getDimensions().height() * (k.baby && e instanceof LivingEntity ? 0.5f : 1));
			if (e instanceof net.minecraft.entity.boss.dragon.EnderDragonEntity) fit = 0.085f;
		}
	}

	private static final Map<UUID, Pet> PETS = new HashMap<>();
	private static World world;
	private static int tick;

	private static Entity make(Kind k, World w) {
		Entity e = k.type.create(w, SpawnReason.COMMAND);
		if (e == null) return null;
		e.noClip = true;
		e.setNoGravity(true);
		e.setSilent(true);
		if (k.baby && e instanceof MobEntity m) m.setBaby(true);
		return e;
	}

	// ------------------------------------------------------------------ every tick

	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null) { PETS.clear(); world = null; return; }
		if (world != mc.world) { PETS.clear(); world = mc.world; }
		if (mc.isPaused()) return;
		tick++;
		Config c = Config.get();
		if (!c.panicHidden && !c.lite) {
			int n = 0;
			for (PlayerEntity p : mc.world.getPlayers()) {
				if (p.isInvisible() || p.isSpectator() || !p.isAlive() || p.squaredDistanceTo(mc.player) > 40 * 40) continue;
				Profile pr = Cosmetics.of(p.getUuid());
				String id = pr == null ? "" : pr.get(Catalog.Slot.PET);
				Kind k = KINDS.get(id);
				if (k == null || (p != mc.player && ++n > 24)) continue;
				Pet pet = PETS.get(p.getUuid());
				if (pet == null || !pet.id.equals(id)) {
					Entity e = make(k, mc.world);
					if (e == null) continue;
					pet = new Pet(id, k, e, target(mc, p, k, 0, false));
					PETS.put(p.getUuid(), pet);
				}
				pet.seen = tick;
				follow(mc, p, pet);
			}
		}
		for (Iterator<Pet> it = PETS.values().iterator(); it.hasNext(); ) if (tick - it.next().seen > 3) it.remove();
	}

	/** Where the pet wants to be. */
	private static Vec3d target(MinecraftClient mc, PlayerEntity p, Kind k, int still, boolean rest) {
		double yaw = Math.toRadians(p.getBodyYaw()), fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
		boolean mine = p == mc.player;
		// when you stand around it comes to the front so you can see each other; in a fight it stays out of the way
		boolean front = still > 60 && !(mine && Cosmetics.fighting());
		double side, fwd, up;
		if (k.fly) {
			side = front ? 1.45 : 0.85;
			fwd = front ? 1.9 : -0.35;
			up = (rest ? 0.45 : front ? 1.25 : 1.5) + Math.sin((tick + p.getId() * 7) * 0.09) * 0.09;
		} else {
			side = front ? 1.4 : 0.7;
			fwd = front ? 1.8 : -1.0;
			up = 0;
		}
		double x = p.getX() + rx * side + fx * fwd, z = p.getZ() + rz * side + fz * fwd, y = p.getY() + up;
		if (!k.fly) y = ground(mc.world, x, p.getY(), z);
		return new Vec3d(x, y, z);
	}

	/** The floor near this spot (a little above to two blocks below), else the owner's own height. */
	private static double ground(World w, double x, double y, double z) {
		BlockPos.Mutable b = new BlockPos.Mutable();
		for (int dy = 1; dy >= -2; dy--) {
			b.set(MathHelper.floor(x), MathHelper.floor(y + 0.01) + dy, MathHelper.floor(z));
			BlockState s = w.getBlockState(b);
			if (s.isAir()) continue;
			VoxelShape sh = s.getCollisionShape(w, b);
			if (sh.isEmpty()) continue;
			double top = b.getY() + sh.getMax(net.minecraft.util.math.Direction.Axis.Y);
			if (top <= y + 1.05) return top;
		}
		return y;
	}

	private static void follow(MinecraftClient mc, PlayerEntity p, Pet t) {
		double moved = Math.hypot(p.getX() - p.lastX, p.getZ() - p.lastZ);
		// digging, fighting or building counts as busy: then it keeps out of your view
		boolean busy = p == mc.player && (mc.options.attackKey.isPressed() || mc.options.useKey.isPressed());
		t.still = moved < 0.01 && !busy ? t.still + 1 : 0;
		t.age++;
		Object[] em = Cosmetics.emoteOf(p.getUuid());
		String emote = em == null ? "" : (String) em[0];
		boolean party = switch (emote) {
			case "dance", "disco", "floss", "robot", "chicken", "headbang", "airguitar", "drums", "spin", "duo_dance", "cheer", "victory", "jumpingjacks", "backflip", "cartwheel" -> true;
			default -> false;
		};
		boolean rest = emote.equals("sleep") || emote.equals("lay") || emote.equals("sit") || emote.equals("meditate") || p.isSleeping();
		Vec3d goal = target(mc, p, t.kind, t.still, rest);
		Vec3d d = goal.subtract(t.pos);
		t.last = t.pos;
		t.lastYaw = t.yaw;
		double dist = d.length();
		if (dist > 9) { t.pos = t.last = goal; t.vel = Vec3d.ZERO; poof(mc, t); }
		else if (t.kind.fly) {
			t.vel = t.vel.multiply(0.72).add(d.multiply(0.075));
			t.pos = t.pos.add(t.vel);
		} else {
			// walks when you get away from it, and stands still again once it is close
			double flat = Math.hypot(d.x, d.z);
			double go = flat < 0.35 ? 0 : Math.min(flat - 0.3, 0.06 + flat * 0.16);
			double nx = flat < 1e-4 ? 0 : d.x / flat * go, nz = flat < 1e-4 ? 0 : d.z / flat * go;
			double gy = ground(mc.world, t.pos.x + nx, p.getY(), t.pos.z + nz);
			double y = t.pos.y;
			y += MathHelper.clamp(gy - y, -0.45, 0.35);
			t.pos = new Vec3d(t.pos.x + nx, y, t.pos.z + nz);
			t.vel = t.pos.subtract(t.last);
		}
		// looks where it goes; standing still it looks at its owner
		double sp = Math.hypot(t.vel.x, t.vel.z);
		float want;
		if (party) want = t.yaw + 24;
		else if (sp > 0.05) want = (float) Math.toDegrees(Math.atan2(-t.vel.x, t.vel.z));
		else if (t.still > 60) want = (float) Math.toDegrees(Math.atan2(-(p.getX() - t.pos.x), p.getZ() - t.pos.z)) + (float) Math.sin(t.age * 0.02) * 25;
		else want = p.getBodyYaw();
		t.yaw = t.yaw + MathHelper.clamp(MathHelper.wrapDegrees(want - t.yaw), -24, 24);
		// happy little hops while you dance, and now and then just because
		if (t.hop > 0) t.hop--;
		else if (party || (!t.kind.fly && t.still > 100 && mc.world.random.nextInt(160) == 0)) t.hop = 8;
		if (t.love > 0) t.love--;

		Entity e = t.e;
		e.noClip = true;
		e.resetPosition();
		e.age++;
		e.setVelocity(Vec3d.ZERO);
		e.setPosition(t.pos.x, t.pos.y, t.pos.z);
		e.setOnGround(!t.kind.fly);
		e.setYaw(t.yaw);
		if (e instanceof LivingEntity l) { l.bodyYaw = l.headYaw = t.yaw; }
		e.setPitch(0);
		own(t.kind, e, sp);
		// whatever its own tick did, it stays where we put it
		e.setPosition(t.pos.x, t.pos.y, t.pos.z);
		e.lastX = t.last.x; e.lastY = t.last.y; e.lastZ = t.last.z;
		e.setYaw(t.yaw); e.lastYaw = t.lastYaw;
		e.setFireTicks(0);
		if (e instanceof LivingEntity l) { l.bodyYaw = l.headYaw = t.yaw; l.lastBodyYaw = l.lastHeadYaw = t.lastYaw; l.deathTime = 0; }

		pat(mc, p, t);
	}

	/** Its own mob movement (wings, tails, blinking). These four would puff full-size smoke and sparks, so they only get their legs moved. */
	private static void own(Kind k, Entity e, double speed) {
		EntityType<?> t = k.type;
		if (t == EntityType.WITHER || t == EntityType.BLAZE || t == EntityType.PHANTOM || t == EntityType.ENDERMAN || t == EntityType.GLOW_SQUID) {
			if (e instanceof LivingEntity l) l.limbAnimator.updateLimbs((float) Math.min(1, speed * 6), 0.4f, 1);
		} else Safe.run("pet", e::tick);
	}

	private static void poof(MinecraftClient mc, Pet t) {
		if (t.age < 20) return;
		for (int i = 0; i < 5; i++) mc.particleManager.addParticle(ParticleTypes.POOF, t.pos.x, t.pos.y + 0.2, t.pos.z, 0, 0.02, 0);
	}

	/** Crouch and look at a pet: it likes that. */
	private static void pat(MinecraftClient mc, PlayerEntity owner, Pet t) {
		if (t.love > 0 || !mc.player.isSneaking() || mc.currentScreen != null || !looking(mc, t, 2.6)) return;
		t.love = 30;
		t.hop = 8;
		for (int i = 0; i < 3; i++) mc.particleManager.addParticle(ParticleTypes.HEART, t.pos.x + (mc.world.random.nextDouble() - 0.5) * 0.5,
				t.pos.y + t.kind.size + 0.15 + i * 0.08, t.pos.z + (mc.world.random.nextDouble() - 0.5) * 0.5, 0, 0.05, 0);
		mc.world.playSoundClient(t.pos.x, t.pos.y, t.pos.z, SoundEvent.of(Identifier.ofVanilla(t.kind.sound)), SoundCategory.PLAYERS, 0.35f,
				t.kind.sound.contains("dragon") || t.kind.sound.contains("wither") || t.kind.sound.contains("warden") || t.kind.sound.contains("enderman") ? 1.9f : 1.3f, false);
	}

	private static boolean looking(MinecraftClient mc, Pet t, double reach) {
		Vec3d to = t.pos.add(0, t.kind.size / 2, 0).subtract(mc.player.getEyePos());
		double len = to.length();
		return len < reach && (len < 0.3 || to.normalize().dotProduct(mc.player.getRotationVec(1)) > 0.93);
	}

	// ------------------------------------------------------------------ drawing

	/** Small looks that Minecraft normally reads from saved mob data. */
	private static void dress(EntityRenderState s, Kind k) {
		s.onFire = false;
		s.invisible = false;
		s.displayName = null;
		s.nameLabelPos = null;
		s.shadowPieces.clear();
		s.outlineColor = 0;
		if (s instanceof LivingEntityRenderState l) { l.hurt = false; l.deathTime = 0; l.shaking = false; l.flipUpsideDown = false; }
		if (s instanceof SquidEntityRenderState q) { q.tentacleAngle = 0.35f + 0.3f * (float) Math.sin(System.currentTimeMillis() / 350.0); q.tiltAngle = 12; q.rollAngle = 0; }
		if (k.look.isEmpty()) {
			if (s instanceof AxolotlEntityRenderState a) a.variant = AxolotlEntity.Variant.LUCY;
			if (s instanceof CopperGolemEntityRenderState g) g.oxidationLevel = Oxidizable.OxidationLevel.UNAFFECTED;
			if (s instanceof ParrotEntityRenderState pa) pa.variant = ParrotEntity.Variant.RED_BLUE;
			return;
		}
		if (s instanceof AxolotlEntityRenderState a) a.variant = AxolotlEntity.Variant.valueOf(k.look);
		if (s instanceof ParrotEntityRenderState pa) pa.variant = ParrotEntity.Variant.valueOf(k.look);
		if (s instanceof RabbitEntityRenderState r) r.type = net.minecraft.entity.passive.RabbitEntity.Variant.valueOf(k.look);
	}

	public static void render(WorldRenderContext ctx) {
		if (PETS.isEmpty()) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		MatrixStack m = ctx.matrices();
		if (mc.world == null || m == null) return;
		CameraRenderState cs = ctx.worldState().cameraRenderState;
		Vec3d cam = cs.pos;
		var man = mc.getEntityRenderDispatcher();
		float td = mc.getRenderTickCounter().getTickProgress(false);
		for (Map.Entry<UUID, Pet> en : PETS.entrySet()) {
			Pet t = en.getValue();
			double x = MathHelper.lerp(td, t.last.x, t.pos.x) - cam.x, y = MathHelper.lerp(td, t.last.y, t.pos.y) - cam.y, z = MathHelper.lerp(td, t.last.z, t.pos.z) - cam.z;
			// never in your face
			if (x * x + (y + 0.2) * (y + 0.2) + z * z < 0.45 * 0.45) continue;
			EntityRenderState s = man.getAndUpdateRenderState(t.e, td);
			dress(s, t.kind);
			PlayerEntity owner = mc.world.getPlayerByUuid(en.getKey());
			if (owner != null) {
				// inside a wall it would turn black: at least as bright as its owner
				int a = s.light, b = WorldRenderer.getLightmapCoordinates(mc.world, owner.getBlockPos());
				s.light = Math.max(a & 0xFFFF, b & 0xFFFF) | Math.max(a >>> 16, b >>> 16) << 16;
			}
			float h = t.hop > 0 ? (float) Math.sin((8 - t.hop + td) / 8f * Math.PI) * 0.28f : 0;
			m.push();
			m.translate(x, y + Math.max(0, h), z);
			m.scale(t.fit, t.fit, t.fit);
			man.render(s, cs, 0, 0, 0, m, ctx.commandQueue());
			m.pop();
		}
	}

	/** The name of the pet you are looking at (yours and your teammates' only), or null. */
	public static String lookedAt(MinecraftClient mc) {
		if (mc.player == null) return null;
		for (Map.Entry<UUID, Pet> en : PETS.entrySet()) {
			if (!looking(mc, en.getValue(), 6)) continue;
			Profile p = Cosmetics.of(en.getKey());
			if (p == null || p.petName.isEmpty()) continue;
			if (!en.getKey().equals(mc.player.getUuid()) && TeamStore.get().mateByUuid(en.getKey().toString()) == null) continue;
			return p.petName;
		}
		return null;
	}

	// ------------------------------------------------------------------ the wardrobe doll

	private static Pet doll;

	/** This pet for a menu picture, moving a little; null when there is no world to make it in. */
	public static EntityRenderState doll(String id, float yaw, float[] sizeOut) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Kind k = KINDS.get(id);
		if (k == null || mc.world == null) return null;
		if (doll == null || !doll.id.equals(id) || doll.e.getEntityWorld() != mc.world) {
			Entity e = make(k, mc.world);
			if (e == null) return null;
			doll = new Pet(id, k, e, mc.player.getEntityPos());
		}
		Entity e = doll.e;
		int now = (int) (System.currentTimeMillis() / 50);
		if (doll.seen != now) {
			doll.seen = now;
			e.noClip = true;
			e.age++;
			e.setPosition(mc.player.getEntityPos());
			e.resetPosition();
			e.setVelocity(Vec3d.ZERO);
			e.setOnGround(!k.fly);
			own(k, e, 0);
			e.setPosition(mc.player.getEntityPos());
			e.resetPosition();
			e.setFireTicks(0);
		}
		e.setYaw(yaw); e.lastYaw = yaw;
		EntityRenderState s = mc.getEntityRenderDispatcher().getAndUpdateRenderState(e, (System.currentTimeMillis() % 50) / 50f);
		dress(s, k);
		s.light = 15728880;
		if (s instanceof LivingEntityRenderState l) { l.bodyYaw = yaw; l.relativeHeadYaw = 0; l.pitch = 0; }
		sizeOut[0] = doll.fit;
		sizeOut[1] = k.size;
		return s;
	}
}
