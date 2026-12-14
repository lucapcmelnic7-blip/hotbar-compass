package dev.defynex.purgatory;

import dev.defynex.purgatory.gen.LakeGen;
import dev.defynex.purgatory.gen.RidgeGen;
import dev.defynex.purgatory.gen.SpreadGen;
import dev.defynex.purgatory.gen.WoodGen;
import dev.defynex.purgatory.net.MusicPayload;
import dev.defynex.purgatory.net.Net;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Blocks;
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
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A player's journey through the sectors. */
public final class Run {
	private Run() {}

	private static final class Ridge {
		int windIn = 200, warn = 0, gust = 0, side = 1, qte = 0, cooldown = 0;
	}

	private static final Map<UUID, Ridge> ridge = new HashMap<>();
	private static final Map<UUID, Integer> clue = new HashMap<>();

	public static boolean inside(ServerPlayerEntity p) {
		return Sector.of(p.getEntityWorld().getRegistryKey()) != null;
	}

	// ------------------------------------------------------------------ moving between places

	/** Through the skull's mouth: items taken, Sector I. */
	public static void enter(ServerPlayerEntity p) {
		State.get().hold(p);
		p.changeGameMode(GameMode.ADVENTURE);
		p.clearStatusEffects();
		p.setHealth(p.getMaxHealth());
		p.getHungerManager().setFoodLevel(20);
		p.sendMessage(Text.literal("Nothing comes with you.").formatted(Formatting.DARK_GRAY, Formatting.ITALIC), false);
		goTo(p, Sector.STILL_WATER);
	}

	private static final java.util.Set<UUID> moving = new java.util.HashSet<>();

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
		long seed = w.getSeed();
		p.stopRiding();
		Vec3d at = spawn(s, seed);
		dev.defynex.purgatory.gen.Builder.around(w, at.x, at.z, 2);
		p.teleport(w, at.x, at.y, at.z, Set.of(), yawToward(s, seed), 0f, true);
		p.fallDistance = 0;
		title(p, Text.literal(s.numeral).formatted(Formatting.GRAY), Text.literal(s.title).formatted(Formatting.DARK_GRAY));
		music(p, s.music);
		ridge.remove(p.getUuid());
		clue.put(p.getUuid(), 400);
		if (s == Sector.STILL_WATER) {
			Purgatory.later(3, () -> {
				if (p.isDisconnected() || Sector.of(p.getEntityWorld().getRegistryKey()) != Sector.STILL_WATER) return;
				BoatEntity boat = EntityType.DARK_OAK_BOAT.create(w, SpawnReason.EVENT);
				if (boat == null) return;
				boat.refreshPositionAndAngles(p.getX(), LakeGen.WATER + 1.0, p.getZ(), p.getYaw(), 0);
				w.spawnEntity(boat);
				p.startRiding(boat);
			});
		}
	}

	public static Vec3d spawn(Sector s, long seed) {
		return switch (s) {
			case STILL_WATER -> new Vec3d(0.5, LakeGen.WATER + 1.2, 0.5);
			case RIDGE -> new Vec3d(0.5, RidgeGen.top(seed, 0) + 1, Math.floor(RidgeGen.centerZ(seed, 0.5)) + 0.5);
			case HOLLOW_WOOD -> new Vec3d(0.5, WoodGen.ground(seed, 0, 0) + 1, 0.5);
			case SPREAD -> new Vec3d(0.5, SpreadGen.BASE + 1, 0.5);
		};
	}

	private static float yawToward(Sector s, long seed) {
		if (s == Sector.RIDGE) return -90f; // facing east along the crest
		return 0f;
	}

	public static void advance(ServerPlayerEntity p, Sector from) {
		Sector next = from.next();
		p.getEntityWorld().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLOCK_PORTAL_TRAVEL, SoundCategory.PLAYERS, 0.4f, 1.6f);
		if (next == null) return;
		goTo(p, next);
	}

	/** Out of Purgatory, back at spawn with everything returned. */
	public static void throwOut(ServerPlayerEntity p, String why) {
		Net.send(p, new Net.Fade(1, 25, 40));
		MinecraftServer server = p.getEntityWorld().getServer();
		State st = State.get();
		p.stopRiding();
		ServerWorld ow = server.getOverworld();
		BlockPos sp = spawnPos(ow);
		p.clearStatusEffects();
		p.extinguish();
		p.setHealth(p.getMaxHealth());
		p.teleport(ow, sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5, Set.of(), p.getYaw(), 0f, true);
		p.fallDistance = 0;
		st.giveBack(p);
		music(p, "");
		ridge.remove(p.getUuid());
		clue.remove(p.getUuid());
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

	public static BlockPos spawnPos(ServerWorld ow) {
		return ow.getSpawnPoint().getPos();
	}

	public static ItemStack weapon(MinecraftServer server) {
		State st = State.get();
		ItemStack w = st.weapon == null ? ItemStack.EMPTY : State.decode(server, st.weapon);
		if (!w.isEmpty()) return w.copy();
		ItemStack def = new ItemStack(Items.NETHERITE_SWORD);
		def.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Ferryman's Oar").formatted(Formatting.DARK_RED));
		return def;
	}

	// ------------------------------------------------------------------ the win

	public static void win(ServerPlayerEntity p) {
		State st = State.get();
		MinecraftServer server = p.getEntityWorld().getServer();
		if (st.closed || !st.winner.isEmpty()) {
			p.sendMessage(Text.literal("The barrel is empty.").formatted(Formatting.DARK_GRAY, Formatting.ITALIC), true);
			return;
		}
		st.winner = p.getUuidAsString();
		st.winnerName = p.getGameProfile().name();
		st.closed = true;
		State.save(server);
		title(p, Text.literal("WORTHY").formatted(Formatting.DARK_RED), Text.literal("Jump into the dark.").formatted(Formatting.GRAY));
		for (ServerPlayerEntity o : server.getPlayerManager().getPlayerList()) {
			if (o != p && inside(o)) title(o, Text.literal("Too late").formatted(Formatting.DARK_RED), Text.literal("Someone else was worthy.").formatted(Formatting.GRAY));
		}
		server.getPlayerManager().broadcast(Text.literal("Something below has closed its eyes.").formatted(Formatting.DARK_GRAY, Formatting.ITALIC), false);
		Purgatory.later(200, () -> closeAll(server, "Purgatory closes."));
	}

	public static void closeAll(MinecraftServer server, String why) {
		for (ServerPlayerEntity o : server.getPlayerManager().getPlayerList()) if (inside(o)) throwOut(o, why);
	}

	// ------------------------------------------------------------------ every tick

	public static void tick(MinecraftServer server) {
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
			Sector s = Sector.of(p.getEntityWorld().getRegistryKey());
			if (s == null) continue;
			if (moving.contains(p.getUuid())) continue;
			if (State.get().closed && !p.getUuidAsString().equals(State.get().winner)) { throwOut(p, "Purgatory is closed."); continue; }
			if (!State.get().held.containsKey(p.getUuid())) State.get().hold(p);
			if (p.isCreative() || p.isSpectator()) continue;
			if (p.isInLava()) { throwOut(p, "The lava took you."); continue; }
			long seed = p.getEntityWorld().getSeed();
			switch (s) {
				case STILL_WATER -> lake(p, seed);
				case RIDGE -> ridge(p, seed);
				case HOLLOW_WOOD -> wood(p, seed);
				case SPREAD -> spread(p, seed);
			}
			if (Sector.of(p.getEntityWorld().getRegistryKey()) == s) clue(p, s, seed);
		}
	}

	private static void clue(ServerPlayerEntity p, Sector s, long seed) {
		int left = clue.getOrDefault(p.getUuid(), 300) - 1;
		clue.put(p.getUuid(), left);
		if (left > 0) return;
		clue.put(p.getUuid(), 260 + p.getRandom().nextInt(200));
		double[] e = s.exit(seed);
		double dx = e[0] - p.getX(), dz = e[1] - p.getZ(), len = Math.hypot(dx, dz);
		if (len < 1) return;
		double r = Math.min(24, len);
		double x = p.getX() + dx / len * r, z = p.getZ() + dz / len * r;
		SoundEvent snd;
		float pitch = 0.5f, vol = 1.6f;
		switch (s) {
			case STILL_WATER -> snd = SoundEvents.BLOCK_BELL_USE;
			case RIDGE -> { snd = SoundEvents.BLOCK_WOOL_BREAK; pitch = 0.6f; }
			case HOLLOW_WOOD -> { snd = SoundEvents.BLOCK_GRAVEL_STEP; pitch = 0.8f; vol = 1.2f; }
			default -> { return; }
		}
		ServerWorld w = p.getEntityWorld();
		w.playSound(null, x, p.getY(), z, snd, SoundCategory.AMBIENT, vol, pitch);
		if (s == Sector.HOLLOW_WOOD) {
			// footsteps: two more, walking away from you
			for (int i = 1; i <= 2; i++) {
				double fx = x + dx / len * i * 1.5, fz = z + dz / len * i * 1.5;
				SoundEvent fs = snd;
				float fp = pitch, fv = vol;
				Purgatory.later(i * 7, () -> w.playSound(null, fx, p.getY(), fz, fs, SoundCategory.AMBIENT, fv, fp));
			}
		}
	}

	private static void lake(ServerPlayerEntity p, long seed) {
		double[] e = Sector.STILL_WATER.exit(seed);
		double d = Math.hypot(p.getX() - e[0], p.getZ() - e[1]);
		ServerWorld w = p.getEntityWorld();
		if (d < 64 && p.age % 2 == 0) {
			double t = p.age * 0.15;
			for (int i = 0; i < 6; i++) {
				double a = t + i * Math.PI / 3, r = 1 + (i % 3) * 1.1;
				w.spawnParticles(ParticleTypes.SPLASH, e[0] + Math.cos(a) * r, LakeGen.WATER + 1.05, e[1] + Math.sin(a) * r, 3, 0.1, 0, 0.1, 0.0);
			}
			w.spawnParticles(ParticleTypes.BUBBLE_POP, e[0], LakeGen.WATER + 1.0, e[1], 4, 1.5, 0, 1.5, 0.0);
		}
		if (d < 4.5 && p.getY() < LakeGen.WATER - 3) advance(p, Sector.STILL_WATER);
		else if (p.getY() < 8) throwOut(p, "The lake kept you.");
	}

	private static void ridge(ServerPlayerEntity p, long seed) {
		Ridge r = ridge.computeIfAbsent(p.getUuid(), k -> new Ridge());
		double cz = RidgeGen.centerZ(seed, p.getX());
		int top = RidgeGen.top(seed, p.getX());
		if (r.cooldown > 0) r.cooldown--;

		// exit: the ice slide under the red flag
		double[] e = Sector.RIDGE.exit(seed);
		double ecz = RidgeGen.centerZ(seed, Math.floor(e[0]) + 0.5);
		if (Math.abs(p.getX() - Math.floor(e[0]) - 0.5) < 3.5 && p.getZ() - ecz > 40) { advance(p, Sector.RIDGE); return; }

		if (p.getY() < RidgeGen.DEATH_Y) { throwOut(p, "You fell."); return; }

		// one chance to catch yourself
		if (r.qte > 0) {
			r.qte--;
			if (p.getPlayerInput().jump()) {
				r.qte = 0;
				r.cooldown = 600;
				p.removeStatusEffect(StatusEffects.SLOW_FALLING);
				p.teleport(p.getEntityWorld(), p.getX(), top + 1, Math.floor(cz) + 0.5, Set.of(), p.getYaw(), p.getPitch(), false);
				p.fallDistance = 0;
				p.getEntityWorld().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLOCK_STONE_HIT, SoundCategory.PLAYERS, 1f, 0.7f);
				title(p, Text.empty(), Text.empty());
			}
			return;
		}
		if (r.cooldown == 0 && p.getY() < top - 4 && p.getVelocity().y < -0.25 && p.getY() > RidgeGen.DEATH_Y + 20) {
			r.qte = 22;
			p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 24, 0, false, false));
			p.networkHandler.sendPacket(new TitleFadeS2CPacket(0, 22, 4));
			p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal("JUMP!").formatted(Formatting.RED, Formatting.BOLD)));
			p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal("grab the edge").formatted(Formatting.GRAY)));
			return;
		}

		// wind
		if (r.gust > 0) {
			r.gust--;
			if (!p.isSneaking() && p.isOnGround()) {
				p.setVelocity(p.getVelocity().add(0, 0.02, 0.085 * r.side));
				p.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(p));
			}
			return;
		}
		if (r.warn > 0) {
			r.warn--;
			if (r.warn == 0) r.gust = 18 + p.getRandom().nextInt(14);
			return;
		}
		if (--r.windIn <= 0) {
			r.windIn = 160 + p.getRandom().nextInt(240);
			r.warn = 30;
			r.side = p.getRandom().nextBoolean() ? 1 : -1;
			p.getEntityWorld().playSound(null, p.getX(), p.getY(), p.getZ() - 6 * r.side, SoundEvents.ITEM_ELYTRA_FLYING, SoundCategory.AMBIENT, 0.9f, 0.6f);
			p.sendMessage(Text.literal(r.side > 0 ? "≈ wind from the north ≈  hold Shift" : "≈ wind from the south ≈  hold Shift").formatted(Formatting.GRAY), true);
		}
	}

	private static void wood(ServerPlayerEntity p, long seed) {
		double[] e = Sector.HOLLOW_WOOD.exit(seed);
		int g = WoodGen.ground(seed, (int) e[0], (int) e[1]);
		if (Math.hypot(p.getX() - e[0], p.getZ() - e[1]) < 2.5 && p.getY() < g - 2) advance(p, Sector.HOLLOW_WOOD);
	}

	private static void spread(ServerPlayerEntity p, long seed) {
		ServerWorld w = p.getEntityWorld();
		BlockPos bp = p.getBlockPos();
		if (w.getBlockState(bp).isOf(Blocks.NETHER_PORTAL) || w.getBlockState(bp.up()).isOf(Blocks.NETHER_PORTAL)) {
			throwOut(p, "The fire took you.");
			return;
		}
		double[] h = SpreadGen.hole(seed);
		if (Math.hypot(p.getX() - h[0], p.getZ() - h[1]) < 2.2 && p.getY() < SpreadGen.BASE - 1) {
			throwOut(p, State.get().winner.isEmpty() ? "You left with nothing." : null);
		}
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
