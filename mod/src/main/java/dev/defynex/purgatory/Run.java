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
		P st = of(p);
		st.gust = st.warn = 0;
		st.windIn = 200 + p.getRandom().nextInt(200);
		title(p, Text.literal(s.numeral).formatted(Formatting.GRAY), Text.literal(s.title).formatted(Formatting.DARK_GRAY));
		music(p, s.music);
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

	/** Where you arrive in each sector (the middle of the arrival cell). */
	public static Vec3d spawn(Sector s, long seed) {
		int x = Exits.ARRIVE_X, z = Exits.ARRIVE_Z;
		return switch (s) {
			case LAKE -> new Vec3d(x + 0.5, LakeTerrain.WATER + 1.2, z + 0.5);
			case MOUNTAIN -> new Vec3d(x + 0.5, MountainTerrain.surface(seed, x, z) + 2, z + 0.5);
			case FOREST -> new Vec3d(x + 0.5, ForestTerrain.ground(seed, x, z) + 2, z + 0.5);
			case HOLLOW -> new Vec3d(x + 0.5, HollowTerrain.FLOOR + 2, z + 0.5);
			case ASH -> new Vec3d(x + 0.5, AshTerrain.ground(seed, x, z) + 2, z + 0.5);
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
		players.remove(p.getUuid());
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
			if (p.isCreative() || p.isSpectator()) continue;
			if (p.isInLava()) { throwOut(p, "The lava took you."); continue; }
			ServerWorld w = p.getEntityWorld();
			long seed = seed(w);
			P ps = of(p);
			switch (s) {
				case LAKE -> lake(p, seed);
				case MOUNTAIN -> mountain(p, ps, seed);
				case FOREST -> forest(p, seed);
				case HOLLOW -> hollow(p, seed);
				case ASH -> ash(p, seed);
				case SKY -> sky(p, seed);
				case LAVA -> lava(p, seed);
			}
			if (Sector.of(p.getEntityWorld().getRegistryKey()) == s && s.cold) frost(p, ps, s);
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
				}
			}
			if (d < LakeTerrain.PULL + 1 && p.getY() < LakeTerrain.WATER - 10) { advance(p, Sector.LAKE); return; }
		}
		if (p.getY() < 4) throwOut(p, "The lake kept you.");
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
	private static boolean sheltered(ServerPlayerEntity p, double wx, double wz) {
		ServerWorld w = p.getEntityWorld();
		for (int i = 1; i <= 2; i++) {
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

	private static void hollow(ServerPlayerEntity p, long seed) {
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e != null && Math.hypot(p.getX() - e[0], p.getZ() - e[1]) < 3 && p.getY() < HollowTerrain.FLOOR - 6) advance(p, Sector.HOLLOW);
	}

	private static void ash(ServerPlayerEntity p, long seed) {
		// the door: walk through it once it's open
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e == null) return;
		int ex = (int) Math.floor(e[0]), ez = (int) Math.floor(e[1]);
		ServerWorld w = p.getEntityWorld();
		BlockPos door = new BlockPos(ex, AshTerrain.ground(seed, ex, ez) + 1, ez);
		BlockState d = w.getBlockState(door);
		if (p.getBlockPos().equals(door) && d.contains(net.minecraft.block.DoorBlock.OPEN) && d.get(net.minecraft.block.DoorBlock.OPEN)) advance(p, Sector.ASH);
	}

	private static void sky(ServerPlayerEntity p, long seed) {
		double[] e = Exits.near(seed, p.getX(), p.getZ());
		if (e != null && Math.hypot(p.getX() - e[0], p.getZ() - e[1]) < 4 && p.getY() < SkyTerrain.CLOUD - 4) { advance(p, Sector.SKY); return; }
		if (p.getY() < SkyTerrain.CLOUD - 30) throwOut(p, "You fell through the sky.");
	}

	private static void lava(ServerPlayerEntity p, long seed) {
		ServerWorld w = p.getEntityWorld();
		BlockPos bp = p.getBlockPos();
		if (w.getBlockState(bp).isOf(Blocks.NETHER_PORTAL) || w.getBlockState(bp.up()).isOf(Blocks.NETHER_PORTAL)) throwOut(p, "The fire took you.");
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
