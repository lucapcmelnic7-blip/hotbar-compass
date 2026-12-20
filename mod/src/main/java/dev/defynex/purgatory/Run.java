package dev.defynex.purgatory;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.SectorGenerator;
import dev.defynex.purgatory.gen.terrain.AshTerrain;
import dev.defynex.purgatory.gen.terrain.ForestTerrain;
import dev.defynex.purgatory.gen.terrain.HollowTerrain;
import dev.defynex.purgatory.gen.terrain.LakeTerrain;
import dev.defynex.purgatory.gen.terrain.LavaTerrain;
import dev.defynex.purgatory.gen.terrain.MountainTerrain;
import dev.defynex.purgatory.gen.terrain.SkyTerrain;
import dev.defynex.purgatory.net.MusicPayload;
import dev.defynex.purgatory.net.Net;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CampfireBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A player's journey through the sectors, and everything that happens to them on the way. */
public final class Run {
	private Run() {}

	/** Per-player state inside Purgatory. */
	private static final class P {
		float frost;
		int windIn = 220, warn, gust;
		double windX, windZ;
		int lastFrostSent = -1;
		boolean warm;
		/** Hollow: the thing that hears you. */
		net.minecraft.entity.Entity listener;
		double lx, ly, lz;
		int heard;
		/** Lava: the pillar under you and how long you've stood on it. */
		long pillar = LavaTerrain.NONE;
		int stood;
		boolean fallingUp, sinkSent;
		int safe;
		final Set<Sector> notes = new HashSet<>();
	}

	private static final Map<UUID, P> players = new HashMap<>();
	private static final Set<UUID> moving = new HashSet<>();

	private static P of(ServerPlayerEntity p) { return players.computeIfAbsent(p.getUuid(), k -> new P()); }

	public static boolean inside(ServerPlayerEntity p) {
		return Sector.of(p.getEntityWorld().getRegistryKey()) != null;
	}

	/** The seed a sector's terrain was made with (from its generator, not the world). */
	public static long seed(ServerWorld w) {
		return w.getChunkManager().getChunkGenerator() instanceof SectorGenerator g ? g.seed : w.getSeed();
	}

	// ------------------------------------------------------------------ in and out

	/** Into the skull's mouth: items taken into safekeeping, a little food and a torch, then the Lake. */
	public static void enter(ServerPlayerEntity p) {
		State st = State.get();
		st.hold(p);
		p.changeGameMode(GameMode.ADVENTURE);
		p.clearStatusEffects();
		p.setHealth(p.getMaxHealth());
		p.getHungerManager().setFoodLevel(20);
		p.getInventory().insertStack(new ItemStack(Items.BREAD, 4));
		p.getInventory().insertStack(new ItemStack(Items.TORCH, 1));
		p.sendMessage(Text.literal("Nothing comes with you.").formatted(Formatting.DARK_GRAY, Formatting.ITALIC), false);
		goTo(p, Sector.LAKE);
	}

	public static void goTo(ServerPlayerEntity p, Sector s) {
		if (!moving.add(p.getUuid())) return;
		Net.send(p, new Net.Fade(12, 30, 30));
		Purgatory.later(13, () -> {
			moving.remove(p.getUuid());
			if (!p.isDisconnected()) teleportTo(p, s);
		});
	}

	private static void teleportTo(ServerPlayerEntity p, Sector s) {
		MinecraftServer server = p.getEntityWorld().getServer();
		ServerWorld w = server.getWorld(s.key);
		if (w == null) {
			Purgatory.LOGGER.error("Dimension {} is missing; is the mod's data pack enabled?", s.key.getValue());
			throwOut(p, "Purgatory is not ready.");
			return;
		}
		long seed = seed(w);
		p.stopRiding();
		Vec3d at = spawn(s, seed);
		p.teleport(w, at.x, at.y, at.z, Set.of(), 0f, 0f, true);
		p.fallDistance = 0;
		// arriving never hurts: a moment of slow falling, and no fall counted until you have landed
		p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 100, 0, false, false));
		P st = of(p);
		st.safe = 100;
		st.gust = st.warn = 0;
		if (s != Sector.HOLLOW) removeListener(st);
		st.pillar = LavaTerrain.NONE;
		st.windIn = 200 + p.getRandom().nextInt(200);
		title(p, Text.literal(s.numeral).formatted(Formatting.GRAY), Text.literal(s.title).formatted(Formatting.DARK_GRAY));
		music(p, s.music);
		Purgatory.later(70, () -> {
			if (!p.isDisconnected() && Sector.of(p.getEntityWorld().getRegistryKey()) == s)
				p.sendMessage(Text.literal(hint(s)).formatted(Formatting.GRAY, Formatting.ITALIC), true);
		});
		if (s == Sector.LAKE) {
			Purgatory.later(3, () -> {
				if (p.isDisconnected() || Sector.of(p.getEntityWorld().getRegistryKey()) != Sector.LAKE) return;
				BoatEntity boat = EntityType.DARK_OAK_BOAT.create(w, SpawnReason.EVENT);
				if (boat == null) return;
				boat.refreshPositionAndAngles(p.getX(), LakeTerrain.WATER + 1.0, p.getZ(), p.getYaw(), 0);
				w.spawnEntity(boat);
				p.startRiding(boat);
			});
		}
	}

	/** One line, shown a few seconds after you arrive, so nobody is left wondering what the way out looks like. */
	public static String hint(Sector s) {
		return switch (s) {
			case LAKE -> "Somewhere the water turns. Let it take you down.";
			case MOUNTAIN -> "Find the lone peak with the rope. Climb down it.";
			case FOREST -> "A stone arch sinks into a hill. Go down into the dark under it.";
			case HOLLOW -> "Make no sound. A crack in the floor glows red. Drop through it.";
			case CAVES -> "A light comes down a chimney somewhere. Climb its ladder to the top.";
			case ASH -> "A lone door stands in the ash. Open it and walk through.";
			case SKY -> "Keep moving. Find the round gap in the clouds and fall into it.";
			case LAVA -> "The altar waits under the ray of light. Touch it.";
		};
	}

	/** Where you arrive in each sector (the middle of the arrival cell). */
	public static Vec3d spawn(Sector s, long seed) {
		int x = Exits.ARRIVE_X, z = Exits.ARRIVE_Z;
		return switch (s) {
			case LAKE -> new Vec3d(x + 0.5, LakeTerrain.WATER + 1.2, z + 0.5);
			case MOUNTAIN -> new Vec3d(x + 0.5, MountainTerrain.surface(seed, x, z) + 1, z + 0.5);
			case FOREST -> new Vec3d(x + 0.5, ForestTerrain.ground(seed, x, z) + 1, z + 0.5);
			case HOLLOW -> new Vec3d(x + 0.5, HollowTerrain.FLOOR + 2, z + 0.5);
			case CAVES -> new Vec3d(x + 0.5, dev.defynex.purgatory.gen.terrain.CaveTerrain.Y0 + 1, z + 0.5);
			case ASH -> new Vec3d(x + 0.5, AshTerrain.ground(seed, x, z) + 1, z + 0.5);
			case SKY -> new Vec3d(x + 0.5, SkyTerrain.CLOUD + 1.2, z + 0.5);
			case LAVA -> new Vec3d(x + 0.5, LavaTerrain.TOP + 1.2, z + 0.5);
		};
	}

	public static void advance(ServerPlayerEntity p, Sector from) {
		p.getEntityWorld().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLOCK_PORTAL_TRAVEL, SoundCategory.PLAYERS, 0.3f, 1.7f);
		Sector next = from.next();
		if (next != null) goTo(p, next);
	}

	/** Out of Purgatory, back at spawn: everything you brought is given back, anything found inside is lost. */
	public static void throwOut(ServerPlayerEntity p, String why) {
		Net.send(p, new Net.Fade(1, 25, 40));
		Net.send(p, new Net.Frost(0));
		MinecraftServer server = p.getEntityWorld().getServer();
		State st = State.get();
		p.stopRiding();
		ServerWorld ow = server.getOverworld();
		BlockPos sp = ow.getSpawnPoint().getPos();
		p.clearStatusEffects();
		p.extinguish();
		p.setFrozenTicks(0);
		p.setHealth(p.getMaxHealth());
		p.teleport(ow, sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5, Set.of(), p.getYaw(), 0f, true);
		p.fallDistance = 0;
		st.giveBack(p);
		music(p, "");
		P gone = players.remove(p.getUuid());
		if (gone != null) removeListener(gone);
		Clouds.forget(p);
		if (p.getUuidAsString().equals(st.winner) && !st.weaponGiven) {
			ItemStack weapon = weapon(server);
			if (!p.getInventory().insertStack(weapon)) p.dropItem(weapon, false);
			st.weaponGiven = true;
			State.save(server);
			title(p, Text.literal("WORTHY").formatted(Formatting.DARK_RED), Text.literal("Carry it well.").formatted(Formatting.GRAY));
			return;
		}
		if (why != null) title(p, Text.empty(), Text.literal(why).formatted(Formatting.DARK_GRAY, Formatting.ITALIC));
	}

	public static ItemStack weapon(MinecraftServer server) {
		State st = State.get();
		ItemStack w = st.weapon == null ? ItemStack.EMPTY : State.decode(server, st.weapon);
		if (!w.isEmpty()) return w.copy();
		ItemStack def = new ItemStack(Items.WRITABLE_BOOK);
		def.set(DataComponentTypes.CUSTOM_NAME, Text.literal("The First Page").formatted(Formatting.DARK_RED));
		return def;
	}

	// ------------------------------------------------------------------ the win

	/** Hands on the altar. The first one gets the weapon (on the way out); the others leave with nothing, but may finish. */
	public static void altar(ServerPlayerEntity p) {
		State st = State.get();
		MinecraftServer server = p.getEntityWorld().getServer();
		if (!st.winner.isEmpty()) {
			p.sendMessage(Text.literal("The altar is empty. Someone was here before you.").formatted(Formatting.DARK_GRAY, Formatting.ITALIC), true);
			Purgatory.later(40, () -> { if (inside(p)) throwOut(p, "You left with nothing."); });
			return;
		}
		st.winner = p.getUuidAsString();
		st.winnerName = p.getGameProfile().name();
		State.save(server);
		title(p, Text.literal("WORTHY").formatted(Formatting.DARK_RED), Text.literal("It is yours.").formatted(Formatting.GRAY));
		// the quiet sign: thunder rolls over the whole world, no name given
		ServerWorld ow = server.getOverworld();
		ow.setWeather(0, 20 * 25, true, true);
		for (ServerPlayerEntity o : server.getPlayerManager().getPlayerList()) {
			o.getEntityWorld().playSound(null, o.getX(), o.getY() + 30, o.getZ(), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.WEATHER, 2.5f, 0.5f);
		}
		Purgatory.later(60, () -> { if (inside(p)) throwOut(p, null); });
	}

	// ------------------------------------------------------------------ every tick

	public static void tick(MinecraftServer server) {
		State st = State.get();
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
			Sector s = Sector.of(p.getEntityWorld().getRegistryKey());
			if (s == null) {
				if (st.isOpen() && st.inEntrance(p) && !p.isSpectator()) enter(p);
				continue;
			}
			if (moving.contains(p.getUuid())) continue;
			if (!st.held.containsKey(p.getUuid())) st.hold(p);
			if (s == Sector.LAVA) altar(p, seed(p.getEntityWorld()));
			if (p.isCreative() || p.isSpectator()) continue;
			if (p.isInLava()) { throwOut(p, "The lava took you."); continue; }
			ServerWorld w = p.getEntityWorld();
			long seed = seed(w);
			P ps = of(p);
			if (ps.safe > 0) { ps.safe--; p.fallDistance = 0; }
			switch (s) {
				case LAKE -> lake(p, seed);
				case MOUNTAIN -> mountain(p, ps, seed);
				case FOREST -> forest(p, seed);
				case HOLLOW -> hollow(p, ps, seed);
				case CAVES -> caves(p, seed);
				case ASH -> ash(p, seed);
				case SKY -> sky(p, ps, seed);
				case LAVA -> lava(p, ps, seed);
			}
			if (Sector.of(p.getEntityWorld().getRegistryKey()) == s && s.cold) frost(p, ps, s);
			if (p.age % 10 == 0 && Sector.of(p.getEntityWorld().getRegistryKey()) == s) exitBeam(p, s, seed);
		}
	}

	private static void lake(ServerPlayerEntity p, long seed) {
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		ServerWorld w = p.getEntityWorld();
		if (e != null) {
			double d = Math.hypot(p.getX() - e[0], p.getZ() - e[1]);
			if (d < 40 && p.age % 2 == 0) {
				// the whirlpool's surface: foam turning in rings
				double t = p.age * 0.12;
				for (int i = 0; i < 10; i++) {
					double a = t + i * Math.PI / 5, r = 1.2 + (i % 5) * 1.6;
					w.spawnParticles(ParticleTypes.SPLASH, e[0] + Math.cos(a) * r, LakeTerrain.WATER + 1.05, e[1] + Math.sin(a) * r, 2, 0.1, 0, 0.1, 0.0);
					// pale soul-light turning with the water, so it can be seen in the dark
					if (i % 2 == 0) w.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, e[0] + Math.cos(a + 0.4) * r * 1.3, LakeTerrain.WATER + 1.1,
							e[1] + Math.sin(a + 0.4) * r * 1.3, 1, 0.05, 0.0, 0.05, 0.0);
				}
				if (p.age % 30 == 0) w.playSound(null, e[0], LakeTerrain.WATER + 1, e[1], SoundEvents.BLOCK_WATER_AMBIENT, SoundCategory.AMBIENT, 2.0f, 0.5f);
			}
			if (d < LakeTerrain.PULL + 1 && p.getY() < LakeTerrain.WATER - 10) { advance(p, Sector.LAKE); return; }
		}
		if (p.getY() < 4) throwOut(p, "The lake kept you.");
	}

	/** The Deep Stone: climb the lit chimney to its top. */
	private static void caves(ServerPlayerEntity p, long seed) {
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e != null && Math.hypot(p.getX() - e[0], p.getZ() - e[1]) < 4.5 && p.getY() > dev.defynex.purgatory.gen.terrain.CaveTerrain.TOP - 4) {
			advance(p, Sector.CAVES);
			return;
		}
		if (e != null && p.age % 10 == 0) beam(p.getEntityWorld(), e[0], dev.defynex.purgatory.gen.terrain.CaveTerrain.poi(seed, e[0], e[1])[2] + 2, e[1], p, 60);
	}

	/** The light over each sector's way out (the Hollow keeps its dark; the Spread has its own ray). */
	private static void exitBeam(ServerPlayerEntity p, Sector s, long seed) {
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e == null) return;
		ServerWorld w = p.getEntityWorld();
		switch (s) {
			case LAKE -> beam(w, e[0], LakeTerrain.WATER + 1, e[1], p, 50);
			case MOUNTAIN -> beam(w, e[0], MountainTerrain.rope(seed, e)[2] + 2, e[1], p, 70);
			case FOREST -> beam(w, e[0], ForestTerrain.ground(seed, (int) e[0], (int) e[1]) + 2, e[1], p, 70);
			case ASH -> beam(w, e[0], AshTerrain.ground(seed, (int) e[0], (int) e[1]) + 2, e[1], p, 80);
			case SKY -> beam(w, e[0], SkyTerrain.CLOUD - 8, e[1], p, 70);
			default -> {}
		}
	}

	/**
	 * The way out shows itself from afar: a faint column of light rising over it, seen by whoever is near enough.
	 * Only the player it is sent to sees it, so it costs nothing for anyone else.
	 */
	public static void beam(ServerWorld w, double x, double y0, double z, ServerPlayerEntity p, int height) {
		double d = Math.hypot(p.getX() - x, p.getZ() - z);
		if (d > 220) return;
		var dust = new net.minecraft.particle.DustParticleEffect(0xF4F1E0, 2.2f);
		for (int i = 0; i < 10; i++) {
			double y = y0 + p.getRandom().nextDouble() * height;
			w.spawnParticles(p, dust, true, true, x + (p.getRandom().nextDouble() - 0.5) * 1.2, y, z + (p.getRandom().nextDouble() - 0.5) * 1.2, 1, 0, 0, 0, 0);
		}
		if (d < 120) w.spawnParticles(p, ParticleTypes.END_ROD, true, true, x, y0 + p.getRandom().nextDouble() * height * 0.6, z, 1, 0.3, 0.5, 0.3, 0.01);
	}

	private static void mountain(ServerPlayerEntity p, P ps, long seed) {
		if (p.getY() < MountainTerrain.DEATH_Y) { throwOut(p, "You fell."); return; }
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e != null) {
			int[] r = MountainTerrain.rope(seed, e);
			if (Math.hypot(p.getX() - r[0] - 0.5, p.getZ() - r[1] - 0.5) < 2.2 && p.getY() < r[2] - MountainTerrain.ROPE_LEN + 4) {
				advance(p, Sector.MOUNTAIN);
				return;
			}
		}
		wind(p, ps);
	}

	/** Gusts: a warning (sound + the wind thickens), then a hard push. Crouch, or stand behind rock. */
	private static void wind(ServerPlayerEntity p, P ps) {
		if (ps.gust > 0) {
			ps.gust--;
			boolean sheltered = sheltered(p, ps.windX, ps.windZ);
			double k = sheltered ? 0 : p.isSneaking() ? 0.22 : 1;
			if (k > 0) {
				double f = 0.075 * k;
				p.setVelocity(p.getVelocity().add(ps.windX * f, p.isOnGround() ? 0.015 * k : 0, ps.windZ * f));
				p.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(p));
			}
			return;
		}
		if (ps.warn > 0) {
			if (--ps.warn == 0) ps.gust = 22 + p.getRandom().nextInt(18);
			return;
		}
		if (--ps.windIn <= 0) {
			ps.windIn = 180 + p.getRandom().nextInt(260);
			ps.warn = 36;
			double a = p.getRandom().nextDouble() * Math.PI * 2;
			ps.windX = Math.cos(a);
			ps.windZ = Math.sin(a);
			Net.send(p, new Net.Wind((float) ps.windX, (float) ps.windZ, ps.warn, 40));
			p.getEntityWorld().playSound(null, p.getX() - ps.windX * 8, p.getY(), p.getZ() - ps.windZ * 8, SoundEvents.ITEM_ELYTRA_FLYING, SoundCategory.AMBIENT, 1.0f, 0.55f);
		}
	}

	/** Rock (or anything solid) between you and the wind, at body height. */
	private static boolean sheltered(ServerPlayerEntity p, double wx, double wz) { return sheltered(p, wx, wz, 2); }

	private static boolean sheltered(ServerPlayerEntity p, double wx, double wz, int reach) {
		ServerWorld w = p.getEntityWorld();
		for (int i = 1; i <= reach; i++) {
			BlockPos b = BlockPos.ofFloored(p.getX() - wx * i, p.getY() + 0.6, p.getZ() - wz * i);
			if (w.getBlockState(b).isSolidBlock(w, b)) return true;
		}
		return false;
	}

	private static void forest(ServerPlayerEntity p, long seed) {
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e == null) return;
		int g = ForestTerrain.ground(seed, (int) Math.floor(e[0]), (int) Math.floor(e[1]));
		if (Math.hypot(p.getX() - e[0], p.getZ() - e[1]) < 2.5 && p.getY() < g - 5) advance(p, Sector.FOREST);
	}

	private static void hollow(ServerPlayerEntity p, P ps, long seed) {
		ServerWorld w = p.getEntityWorld();
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e != null) {
			double d = Math.hypot(p.getX() - e[0], p.getZ() - e[1]);
			if (d < 40 && p.age % 3 == 0)
				w.spawnParticles(ParticleTypes.LAVA, e[0], HollowTerrain.FLOOR + 1, e[1], 1, 0.8, 0, 0.8, 0.0);
			if (d < 3 && p.getY() < HollowTerrain.FLOOR - 6) { removeListener(ps); advance(p, Sector.HOLLOW); return; }
		}
		listen(p, ps, w);
	}

	/**
	 * The Listener: it only moves while you make noise. Walking moves it a little, sprinting and jumping a lot,
	 * crouching not at all. It goes through stone. If it reaches you, you're out.
	 */
	private static void listen(ServerPlayerEntity p, P ps, ServerWorld w) {
		double dx = p.getX() - ps.lx, dy = p.getY() - ps.ly, dz = p.getZ() - ps.lz;
		ps.lx = p.getX(); ps.ly = p.getY(); ps.lz = p.getZ();
		double moved = Math.hypot(dx, dz);
		if (moved > 3) return; // teleported in
		double noise = 0;
		if (!p.isSneaking() && moved > 0.04) noise = p.isSprinting() ? 0.34 : 0.13;
		if (dy > 0.25 && !p.isSneaking()) noise = Math.max(noise, 0.5);
		if (p.handSwinging) noise = Math.max(noise, 0.2);
		if (ps.listener == null || ps.listener.isRemoved() || ps.listener.getEntityWorld() != w) {
			var l = EntityType.WARDEN.create(w, SpawnReason.EVENT);
			if (l == null) return;
			double a = p.getRandom().nextDouble() * Math.PI * 2;
			l.refreshPositionAndAngles(p.getX() + Math.cos(a) * 38, p.getY(), p.getZ() + Math.sin(a) * 38, 0, 0);
			l.setAiDisabled(true);
			l.setSilent(true);
			l.setInvulnerable(true);
			l.setNoGravity(true);
			l.noClip = true;
			l.addCommandTag("purgatory_listener");
			w.spawnEntity(l);
			ps.listener = l;
		}
		var l = ps.listener;
		double tx = p.getX() - l.getX(), ty = p.getY() - l.getY(), tz = p.getZ() - l.getZ();
		double dist = Math.sqrt(tx * tx + ty * ty + tz * tz);
		if (noise > 0 && dist > 0.1) {
			double step = Math.min(dist, noise);
			float yaw = (float) (Math.toDegrees(Math.atan2(tz, tx)) - 90);
			l.refreshPositionAndAngles(l.getX() + tx / dist * step, l.getY() + ty / dist * step, l.getZ() + tz / dist * step, yaw, 0);
			l.setHeadYaw(yaw);
			l.setBodyYaw(yaw);
			ps.heard++;
		}
		if (dist < 14 && p.age % Math.max(8, (int) dist * 3) == 0)
			hear(p, SoundEvents.ENTITY_WARDEN_HEARTBEAT, SoundCategory.HOSTILE, (float) (1.4 - dist / 14), 1f);
		if (noise > 0 && p.age % 40 == 0 && dist < 30)
			hear(p, SoundEvents.ENTITY_WARDEN_LISTENING, SoundCategory.HOSTILE, 0.6f, 0.6f);
		if (dist < 2.0) {
			hear(p, SoundEvents.ENTITY_WARDEN_ROAR, SoundCategory.HOSTILE, 1f, 0.8f);
			removeListener(ps);
			throwOut(p, "It heard you.");
		}
	}

	/** A sound only this player hears. */
	private static void hear(ServerPlayerEntity p, net.minecraft.sound.SoundEvent sound, SoundCategory cat, float vol, float pitch) {
		p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket(
				net.minecraft.registry.Registries.SOUND_EVENT.getEntry(sound), cat, p.getX(), p.getY(), p.getZ(), vol, pitch, p.getRandom().nextLong()));
	}

	private static void removeListener(P ps) {
		if (ps.listener != null) ps.listener.discard();
		ps.listener = null;
	}

	private static void ash(ServerPlayerEntity p, long seed) {
		ServerWorld w = p.getEntityWorld();
		// loneliness: in the Ash nobody can see anybody
		if (p.age % 20 == 0) p.addStatusEffect(new StatusEffectInstance(StatusEffects.INVISIBILITY, 60, 0, false, false, false));
		if (Storms.active(w) && p.age % 30 == 0) {
			Storms st = Storms.ASH;
			if (!sheltered(p, st.dx, st.dz, 3)) {
				p.damage(w, w.getDamageSources().dryOut(), 1.5f);
				p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 1, false, false));
				p.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 30, 0, false, false));
			}
		}
		// the door: walk through it once it's open
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e == null) return;
		int ex = (int) Math.floor(e[0]), ez = (int) Math.floor(e[1]);
		BlockPos door = new BlockPos(ex, AshTerrain.ground(seed, ex, ez) + 1, ez);
		BlockState d = w.getBlockState(door);
		if (p.getBlockPos().equals(door) && d.contains(net.minecraft.block.DoorBlock.OPEN) && d.get(net.minecraft.block.DoorBlock.OPEN)) advance(p, Sector.ASH);
	}

	private static void sky(ServerPlayerEntity p, P ps, long seed) {
		ServerWorld w = p.getEntityWorld();
		int still = Clouds.track(p);
		boolean sinking = Clouds.sinking(p);
		if (sinking != ps.sinkSent || p.age % 5 == 0) { ps.sinkSent = sinking; Net.send(p, new Net.Sink(sinking, still)); }
		if (still >= Clouds.WARN_AT && still < Clouds.SINK_AT && p.isOnGround()) {
			if (still == Clouds.WARN_AT) p.sendMessage(Text.literal("The cloud is giving way.").formatted(Formatting.GRAY, Formatting.ITALIC), true);
			w.spawnParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 2, 0.4, 0.05, 0.4, 0.01);
		}
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e != null && !ps.fallingUp && Math.hypot(p.getX() - e[0], p.getZ() - e[1]) < 4.5 && p.getY() < SkyTerrain.CLOUD - 0.5) {
			// you fall up
			ps.fallingUp = true;
			p.addStatusEffect(new StatusEffectInstance(StatusEffects.LEVITATION, 40, 40, false, false));
			w.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENTITY_PHANTOM_SWOOP, SoundCategory.PLAYERS, 1f, 0.6f);
			Purgatory.later(26, () -> {
				ps.fallingUp = false;
				if (Sector.of(p.getEntityWorld().getRegistryKey()) == Sector.SKY) { p.removeStatusEffect(StatusEffects.LEVITATION); advance(p, Sector.SKY); }
			});
			return;
		}
		if (!ps.fallingUp && p.getY() < SkyTerrain.CLOUD - 30) throwOut(p, "You fell through the sky.");
	}

	/** Pillars that are sinking, and when somebody last stood on them: restored a while after everyone's gone. */
	private static final Map<Long, Long> sunk = new HashMap<>();

	private static void lava(ServerPlayerEntity p, P ps, long seed) {
		ServerWorld w = p.getEntityWorld();
		BlockPos bp = p.getBlockPos();
		if (w.getBlockState(bp).isOf(Blocks.NETHER_PORTAL) || w.getBlockState(bp.up()).isOf(Blocks.NETHER_PORTAL)) { throwOut(p, "The fire took you."); return; }
		// standing on a rock sinks it: the stepping stones quickly, the big islands slowly
		BlockPos under = BlockPos.ofFloored(p.getX(), p.getY() - 0.2, p.getZ());
		long key = LavaTerrain.NONE;
		if (p.isOnGround() && !w.getBlockState(under).isAir()) key = LavaTerrain.rockAt(seed, under.getX(), under.getZ());
		if (key != ps.pillar) { ps.pillar = key; ps.stood = 0; }
		if (key != LavaTerrain.NONE) {
			boolean island = ((key >> 8) & 0xff) == 0;
			int start = island ? 70 : 40, every = island ? 10 : 6;
			ps.stood++;
			sunk.put(key, w.getTime());
			if (ps.stood > start - 15 && ps.stood % 4 == 0) w.spawnParticles(ParticleTypes.LARGE_SMOKE, p.getX(), p.getY(), p.getZ(), 3, 0.8, 0.1, 0.8, 0.01);
			if (ps.stood == start - 14) w.playSound(null, under, SoundEvents.BLOCK_BASALT_BREAK, SoundCategory.BLOCKS, 1.2f, 0.4f);
			if (ps.stood >= start && ps.stood % every == 0) {
				for (int[] col : LavaTerrain.rockColumns(seed, key)) {
					int top = LavaTerrain.TOP + 16;
					while (top > LavaTerrain.LAVA - 3 && w.getBlockState(new BlockPos(col[0], top, col[1])).isAir()) top--;
					if (top <= LavaTerrain.LAVA - 2) continue;
					BlockPos t = new BlockPos(col[0], top, col[1]);
					BlockState was = w.getBlockState(t);
					w.setBlockState(t, Blocks.AIR.getDefaultState(), 2);
					if (!w.getBlockState(t.down()).isAir()) w.setBlockState(t.down(), was.isIn(net.minecraft.registry.tag.BlockTags.SLABS) ? Blocks.BLACKSTONE.getDefaultState() : was, 2);
				}
				w.playSound(null, under, SoundEvents.BLOCK_LAVA_POP, SoundCategory.BLOCKS, 1.2f, 0.5f);
				w.playSound(null, under, SoundEvents.BLOCK_GRINDSTONE_USE, SoundCategory.BLOCKS, 0.4f, 0.3f);
			}
		}
		if (p.age % 40 == 0) restorePillars(w, seed);
	}

	/** The altar: a ray of light, and the weapon floating over it until someone takes it. */
	private static void altar(ServerPlayerEntity p, long seed) {
		ServerWorld w = p.getEntityWorld();
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e == null) return;
		double d = Math.hypot(p.getX() - e[0], p.getZ() - e[1]);
		if (d < 110 && p.age % 2 == 0) {
			for (int i = 0; i < 4; i++) {
				double y = LavaTerrain.ALTAR_Y + 2 + p.getRandom().nextDouble() * (LavaTerrain.ROOF - LavaTerrain.ALTAR_Y - 40);
				w.spawnParticles(ParticleTypes.END_ROD, true, true, e[0] + (p.getRandom().nextDouble() - 0.5) * 1.2, y,
						e[1] + (p.getRandom().nextDouble() - 0.5) * 1.2, 1, 0, -0.08, 0, 0.02);
			}
		}
		if (d < 64 && p.age % 20 == 0) floatingWeapon(w, e);
	}

	private static void floatingWeapon(ServerWorld w, double[] e) {
		double y = LavaTerrain.ALTAR_Y + 2.2;
		net.minecraft.util.math.Box box = new net.minecraft.util.math.Box(e[0] - 2, y - 3, e[1] - 2, e[0] + 2, y + 3, e[1] + 2);
		var found = w.getEntitiesByType(EntityType.ITEM, box, it -> it.getCommandTags().contains("purgatory_weapon"));
		boolean taken = !State.get().winner.isEmpty();
		if (taken) { found.forEach(net.minecraft.entity.Entity::discard); return; }
		if (!found.isEmpty()) return;
		net.minecraft.entity.ItemEntity it = new net.minecraft.entity.ItemEntity(w, e[0], y, e[1], weapon(w.getServer()), 0, 0, 0);
		it.setNoGravity(true);
		it.setPickupDelayInfinite();
		it.setNeverDespawn();
		it.setInvulnerable(true);
		it.setGlowing(true);
		it.addCommandTag("purgatory_weapon");
		w.spawnEntity(it);
	}

	private static void restorePillars(ServerWorld w, long seed) {
		long now = w.getTime();
		sunk.entrySet().removeIf(en -> {
			if (now - en.getValue() < 20 * 40) return false;
			for (int[] col : LavaTerrain.rockColumns(seed, en.getKey())) {
				BlockState[] fresh = new BlockState[256];
				Sector.LAVA.terrain().column(new dev.defynex.purgatory.gen.Terrain.Col(fresh), seed, col[0], col[1]);
				for (int y = LavaTerrain.LAVA - 6; y <= LavaTerrain.TOP + 16; y++) {
					BlockState want = fresh[y] == null ? Blocks.AIR.getDefaultState() : fresh[y];
					BlockPos bp = new BlockPos(col[0], y, col[1]);
					if (w.getBlockState(bp) != want) w.setBlockState(bp, want, 2);
				}
			}
			return true;
		});
	}

	// ------------------------------------------------------------------ the Author's notes

	public static boolean readNote(ServerPlayerEntity p, BlockPos pos) {
		Sector s = Sector.of(p.getEntityWorld().getRegistryKey());
		if (s == null) return false;
		int[] n = Notes.pos(s, seed(p.getEntityWorld()));
		if (pos.getX() != n[0] || pos.getZ() != n[1]) return false;
		P ps = of(p);
		if (!ps.notes.add(s)) {
			p.sendMessage(Text.literal("Nothing more is written here.").formatted(Formatting.DARK_GRAY, Formatting.ITALIC), true);
			return true;
		}
		java.util.List<net.minecraft.text.RawFilteredPair<Text>> pages = new java.util.ArrayList<>();
		for (String page : Notes.pages(s)) pages.add(net.minecraft.text.RawFilteredPair.of(Text.literal(page)));
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponentTypes.WRITTEN_BOOK_CONTENT, new net.minecraft.component.type.WrittenBookContentComponent(
				net.minecraft.text.RawFilteredPair.of("Draft " + s.numeral), Notes.AUTHOR, 3, pages, true));
		if (!p.getInventory().insertStack(book)) p.dropItem(book, false);
		p.getEntityWorld().playSound(null, pos, SoundEvents.ITEM_BOOK_PAGE_TURN, SoundCategory.BLOCKS, 1f, 0.7f);
		p.sendMessage(Text.literal("Someone left a note.").formatted(Formatting.GRAY, Formatting.ITALIC), true);
		return true;
	}

	// ------------------------------------------------------------------ the cold

	/** The frost bar: fills in the open, slower under cover, empties by a campfire. Full = it hurts. */
	private static void frost(ServerPlayerEntity p, P ps, Sector s) {
		ServerWorld w = p.getEntityWorld();
		if (p.age % 10 == 0) ps.warm = nearFire(w, p.getBlockPos());
		float before = ps.frost;
		if (ps.warm) ps.frost = Math.max(0, ps.frost - 0.6f); // about 8 seconds by a fire to thaw completely
		else {
			boolean covered = !w.isSkyVisible(p.getBlockPos().up());
			float rate = 100f / (20 * 150); // 2.5 minutes from warm to frozen in the open
			if (covered) rate *= 0.35f;
			if (Storms.active(w) && !covered) rate *= 2.6f;
			ps.frost = Math.min(100, ps.frost + rate);
		}
		if (ps.frost >= 100 && p.age % 40 == 0) {
			p.damage(w, w.getDamageSources().freeze(), 2f);
			p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 50, 1, false, false));
		}
		// vanilla's frozen screen edge, scaled to the bar (never far enough to do vanilla damage)
		p.setFrozenTicks((int) (ps.frost / 100f * 139));
		int shown = Math.round(ps.frost);
		if (shown != ps.lastFrostSent && (p.age % 5 == 0 || Math.abs(shown - ps.lastFrostSent) > 3 || before > ps.frost)) {
			ps.lastFrostSent = shown;
			Net.send(p, new Net.Frost(shown));
		}
	}

	private static boolean nearFire(ServerWorld w, BlockPos at) {
		for (BlockPos b : BlockPos.iterate(at.add(-4, -2, -4), at.add(4, 2, 4))) {
			BlockState s = w.getBlockState(b);
			if (s.isOf(Blocks.CAMPFIRE) && s.get(CampfireBlock.LIT)) return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ helpers

	public static void title(ServerPlayerEntity p, Text title, Text sub) {
		p.networkHandler.sendPacket(new TitleFadeS2CPacket(10, 60, 25));
		p.networkHandler.sendPacket(new SubtitleS2CPacket(sub));
		p.networkHandler.sendPacket(new TitleS2CPacket(title));
	}

	public static void music(ServerPlayerEntity p, String track) {
		Net.send(p, new MusicPayload(track));
	}
}
