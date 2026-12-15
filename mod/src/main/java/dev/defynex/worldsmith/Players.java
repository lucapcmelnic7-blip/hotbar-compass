package dev.defynex.worldsmith;

import dev.defynex.worldsmith.net.Net;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

import java.util.Set;

/** Applies a dimension's rules and physics to the players inside it, and undoes them exactly when they leave. */
public final class Players {
	private Players() {}

	private static final Identifier GRAVITY = Identifier.of(Dims.NS, "gravity"), JUMP = Identifier.of(Dims.NS, "jump"),
			SPEED = Identifier.of(Dims.NS, "speed"), FALL = Identifier.of(Dims.NS, "fall");

	public static boolean isBuilder(ServerPlayerEntity p) {
		// operators and singleplayer worlds with cheats: same rule as /gamemode
		return CommandManager.GAMEMASTERS_CHECK.allows(p.getPermissions());
	}

	/** Rules (game mode, inventory, protection...) apply to players, and to builders only while testing. */
	public static boolean rulesApply(ServerPlayerEntity p) {
		return !isBuilder(p) || PlayerData.of(p).testing;
	}

	/** Brings what Worldsmith applied to this player in line with where they are now. */
	public static void refresh(ServerPlayerEntity p) {
		PlayerData pd = PlayerData.of(p);
		DimSettings d = Dims.of(p.getEntityWorld());
		String want = d == null ? "" : d.id;
		boolean rules = d != null && rulesApply(p);
		String key = d == null ? "" : d.mode + "/" + d.separateInventory;
		if (!want.equals(pd.appliedDim) || rules != pd.appliedRules || !key.equals(pd.appliedKey)) {
			undo(p, pd);
			if (d != null) apply(p, pd, d, rules);
			pd.save(p);
		}
		attributes(p, d);
		effects(p, d);
		if (d != null) sendBorder(p, p.getEntityWorld());
		else if (p.getEntityWorld() != null) sendBorder(p, p.getEntityWorld());
		Net.send(p, new Net.Env(d == null ? "" : d.toJson()));
	}

	private static void undo(ServerPlayerEntity p, PlayerData pd) {
		if (pd.invSwapped && !pd.appliedDim.isEmpty()) {
			pd.inventories.put("dim:" + pd.appliedDim, PlayerData.saveInventory(p));
			PlayerData.loadInventory(p, pd.inventories.remove("main"));
			pd.invSwapped = false;
		}
		if (!pd.modeBefore.isEmpty()) {
			try { p.changeGameMode(GameMode.valueOf(pd.modeBefore)); } catch (IllegalArgumentException e) { p.changeGameMode(GameMode.SURVIVAL); }
			pd.modeBefore = "";
		}
		pd.appliedDim = "";
		pd.appliedRules = false;
		pd.appliedKey = "";
	}

	private static void apply(ServerPlayerEntity p, PlayerData pd, DimSettings d, boolean rules) {
		pd.appliedDim = d.id;
		pd.appliedRules = rules;
		pd.appliedKey = d.mode + "/" + d.separateInventory;
		if (!rules) return;
		if (d.mode != DimSettings.Mode.KEEP) {
			GameMode m = GameMode.valueOf(d.mode.name());
			if (p.getGameMode() != m) {
				pd.modeBefore = p.getGameMode().name();
				p.changeGameMode(m);
			}
		}
		if (d.separateInventory) {
			pd.inventories.put("main", PlayerData.saveInventory(p));
			PlayerData.loadInventory(p, pd.inventories.remove("dim:" + d.id));
			pd.invSwapped = true;
		}
	}

	public static void sendBorder(ServerPlayerEntity p, ServerWorld w) {
		p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.WorldBorderInitializeS2CPacket(w.getWorldBorder()));
	}

	/** Always-on effects: refreshed every 2 seconds, removed when they leave. */
	private static final java.util.Map<java.util.UUID, java.util.Set<String>> givenEffects = new java.util.HashMap<>();

	static void effects(ServerPlayerEntity p, DimSettings d) {
		java.util.Set<String> had = givenEffects.getOrDefault(p.getUuid(), java.util.Set.of());
		java.util.Set<String> now = new java.util.HashSet<>();
		if (d != null && rulesApply(p)) {
			for (DimSettings.Effect e : d.effects) {
				Identifier id = Identifier.tryParse(e.id);
				if (id == null) continue;
				var entry = net.minecraft.registry.Registries.STATUS_EFFECT.getEntry(id);
				if (entry.isEmpty()) continue;
				p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(entry.get(), 100, e.level, true, false, true));
				now.add(e.id);
			}
		}
		for (String old : had) {
			if (now.contains(old)) continue;
			Identifier id = Identifier.tryParse(old);
			if (id != null) net.minecraft.registry.Registries.STATUS_EFFECT.getEntry(id).ifPresent(p::removeStatusEffect);
		}
		if (now.isEmpty()) givenEffects.remove(p.getUuid());
		else givenEffects.put(p.getUuid(), now);
	}

	private static void attributes(ServerPlayerEntity p, DimSettings d) {
		modifier(p, EntityAttributes.GRAVITY, GRAVITY, d == null ? 0 : d.gravity - 1);
		modifier(p, EntityAttributes.JUMP_STRENGTH, JUMP, d == null ? 0 : d.jump - 1);
		modifier(p, EntityAttributes.MOVEMENT_SPEED, SPEED, d == null ? 0 : d.speed - 1);
		modifier(p, EntityAttributes.FALL_DAMAGE_MULTIPLIER, FALL, d == null || d.fallDamage ? 0 : -1);
	}

	private static void modifier(ServerPlayerEntity p, RegistryEntry<EntityAttribute> attr, Identifier id, double value) {
		EntityAttributeInstance inst = p.getAttributeInstance(attr);
		if (inst == null) return;
		EntityAttributeModifier cur = inst.getModifier(id);
		if (Math.abs(value) < 1e-6) {
			if (cur != null) inst.removeModifier(id);
			return;
		}
		if (cur != null && Math.abs(cur.value() - value) < 1e-6) return;
		if (cur != null) inst.removeModifier(id);
		inst.addTemporaryModifier(new EntityAttributeModifier(id, value, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	// ------------------------------------------------------------------ moving players

	/** Remembers where a player is while they are outside Worldsmith dimensions. */
	public static void rememberOutside(ServerPlayerEntity p) {
		if (Dims.of(p.getEntityWorld()) != null) return;
		PlayerData pd = PlayerData.of(p);
		pd.returnDim = p.getEntityWorld().getRegistryKey().getValue().toString();
		pd.rx = p.getX(); pd.ry = p.getY(); pd.rz = p.getZ();
		pd.ryaw = p.getYaw(); pd.rpitch = p.getPitch();
	}

	public static void toSpawn(ServerPlayerEntity p, DimSettings d) {
		ServerWorld w = Dims.world(d.id);
		if (w == null) return;
		rememberOutside(p);
		p.stopRiding();
		Dims.prepare(d.id, d.spawnX, d.spawnZ, 1);
		p.teleport(w, d.spawnX, d.spawnY, d.spawnZ, Set.of(), d.spawnYaw, d.spawnPitch, true);
		p.fallDistance = 0;
		refresh(p);
	}

	/** Back to where they came from (or the overworld spawn). */
	public static void sendBack(ServerPlayerEntity p, String why) {
		MinecraftServer server = p.getEntityWorld().getServer();
		PlayerData pd = PlayerData.of(p);
		ServerWorld target = null;
		Identifier rid = Identifier.tryParse(pd.returnDim);
		if (rid != null) target = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, rid));
		if (target == null || Dims.of(target) != null) {
			target = server.getOverworld();
			BlockPos sp = target.getSpawnPoint().getPos();
			pd.rx = sp.getX() + 0.5; pd.ry = sp.getY(); pd.rz = sp.getZ() + 0.5;
		}
		p.stopRiding();
		p.teleport(target, pd.rx, pd.ry, pd.rz, Set.of(), pd.ryaw, pd.rpitch, true);
		p.fallDistance = 0;
		refresh(p);
		if (why != null) p.sendMessage(Text.literal(why).formatted(Formatting.GRAY), true);
	}

	// ------------------------------------------------------------------ test mode

	public static void toggleTest(ServerPlayerEntity p) {
		if (!isBuilder(p)) return;
		PlayerData pd = PlayerData.of(p);
		if (!pd.testing) {
			DimSettings d = Dims.of(p.getEntityWorld());
			if (d == null) { p.sendMessage(Text.literal("Go into a Worldsmith dimension first.").formatted(Formatting.RED), false); return; }
			pd.testInv = PlayerData.saveInventory(p);
			pd.testMode = p.getGameMode().name();
			pd.testDim = d.id;
			pd.tx = p.getX(); pd.ty = p.getY(); pd.tz = p.getZ(); pd.tyaw = p.getYaw(); pd.tpitch = p.getPitch();
			pd.testing = true;
			p.getInventory().clear();
			pd.save(p);
			if (d.mode == DimSettings.Mode.KEEP) p.changeGameMode(GameMode.SURVIVAL);
			ServerWorld w = Dims.world(d.id);
			Dims.prepare(d.id, d.spawnX, d.spawnZ, 1);
			p.teleport(w, d.spawnX, d.spawnY, d.spawnZ, Set.of(), d.spawnYaw, d.spawnPitch, true);
			p.fallDistance = 0;
			refresh(p);
			Net.send(p, new Net.Toast("TEST MODE", "Playing " + d.name + " as a player. Press Y to go back to building."));
			return;
		}
		pd.testing = false;
		pd.checkpoints.remove(pd.testDim); // a test run starts clean next time
		refresh(p); // undoes rules: game mode, swapped inventory
		PlayerData.loadInventory(p, pd.testInv);
		try { p.changeGameMode(GameMode.valueOf(pd.testMode)); } catch (Exception e) { p.changeGameMode(GameMode.CREATIVE); }
		ServerWorld w = Dims.world(pd.testDim);
		if (w != null) p.teleport(w, pd.tx, pd.ty, pd.tz, Set.of(), pd.tyaw, pd.tpitch, true);
		p.fallDistance = 0;
		p.setHealth(p.getMaxHealth());
		p.clearStatusEffects();
		pd.testInv = null;
		pd.save(p);
		refresh(p);
		Net.send(p, new Net.Toast("BUILD MODE", "Back to building."));
	}

	// ------------------------------------------------------------------ death and ticking

	/** @return false to cancel a death */
	public static boolean allowDeath(ServerPlayerEntity p) {
		DimSettings d = Dims.of(p.getEntityWorld());
		if (d == null || d.deathAction == DimSettings.DeathAction.NORMAL) return true;
		p.setHealth(p.getMaxHealth());
		Worldsmith.later(1, () -> died(p, d));
		return false;
	}

	private static void died(ServerPlayerEntity p, DimSettings d) {
		if (p.isDisconnected()) return;
		p.clearStatusEffects();
		p.extinguish();
		p.setHealth(p.getMaxHealth());
		p.getHungerManager().setFoodLevel(20);
		if (d.deathAction == DimSettings.DeathAction.SEND_BACK) sendBack(p, "You were sent back.");
		else {
			ServerWorld w = Dims.world(d.id);
			if (w == null) return;
			double[] cp = PlayerData.of(p).checkpoints.get(d.id);
			double x = cp != null ? cp[0] : d.spawnX, y = cp != null ? cp[1] : d.spawnY, z = cp != null ? cp[2] : d.spawnZ;
			float yaw = cp != null ? (float) cp[3] : d.spawnYaw;
			Dims.prepare(d.id, x, z, 1);
			p.stopRiding();
			p.teleport(w, x, y, z, Set.of(), yaw, d.spawnPitch, true);
			p.fallDistance = 0;
		}
		Net.send(p, new Net.Fade(1, 10, 25));
	}

	public static void tick(MinecraftServer server) {
		boolean second = server.getTicks() % 20 == 0;
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
			if (second) rememberOutside(p);
			DimSettings d = Dims.of(p.getEntityWorld());
			if (d == null) {
				if (second && givenEffects.containsKey(p.getUuid())) effects(p, null);
				continue;
			}
			if (server.getTicks() % 40 == 0) effects(p, d);
			if (second && !d.hunger && rulesApply(p)) {
				p.getHungerManager().setFoodLevel(20);
				p.getHungerManager().setSaturationLevel(5f);
			}
			if (d.voidAction == DimSettings.VoidAction.LOOP_TO_TOP && d.deathY > -999 && p.getY() < d.deathY && !p.isSpectator()) {
				// fall forever: drop out of the bottom, come back in from the top, keeping your speed
				ServerWorld w = p.getEntityWorld();
				var v = p.getVelocity();
				p.teleport(w, p.getX(), w.getTopYInclusive() - 2, p.getZ(), Set.of(), p.getYaw(), p.getPitch(), false);
				p.setVelocity(v);
				p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket(p));
				p.fallDistance = 0;
				continue;
			}
			if (d.deathY > -999 && p.getY() < d.deathY && !p.isSpectator() && (rulesApply(p) || !p.getAbilities().flying)) {
				if (d.deathAction == DimSettings.DeathAction.NORMAL) p.kill(p.getEntityWorld());
				else died(p, d);
			}
		}
	}
}
