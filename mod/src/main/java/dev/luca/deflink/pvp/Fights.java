package dev.luca.deflink.pvp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.Pings;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.MateState;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.util.SafeFiles;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.damage.DamageType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Records fights between players from what the game already tells this client (hits, health, totems, gear, positions) and
 * keeps them for the recap. Nothing is shown during a fight, so it gives nobody an advantage.
 */
public final class Fights {
	private Fights() {}

	private static final int IDLE = 12_000, KEEP = 100, NUMS = 14;

	/** Newest first. The big parts (samples, map) of old ones are loaded when opened. */
	public static final List<JsonObject> LIST = new ArrayList<>();
	private static boolean loaded;
	/** The fight that just ended, for the button on the death screen. */
	public static String lastId = "";
	public static long lastEnded;

	// ------------------------------------------------------------------ the fight going on

	private static final class Live {
		final Fight f = new Fight();
		final Map<String, Integer> idx = new HashMap<>();
		final List<State> st = new ArrayList<>();
		final long t0 = System.currentTimeMillis();
		long lastAt = t0, myDeath, enemiesGone, ending;
		Object world;
		int tick, step = 1, clock;
		int misses, swings, pingSum, pingN;
		float chargeSum; int chargeN;
		long lowSince, lastEat;
		int lowMax, noTotem;
		float noTotemLow = 20;
		/** Blocks that changed: {time, before, after} per place, and what flies around. */
		final List<Object[]> blocks = new ArrayList<>();
		final Map<Integer, Fight.Thing> things = new HashMap<>();
		final Map<String, Integer> held = new HashMap<>();
		int left, leftG, leftP, exchanged;
		int now() { return (int) (System.currentTimeMillis() - t0); }
	}

	private static final class State {
		float total = -1;
		boolean changed, dead;
		int popTicks;
		Fight.Ev pend;
		int useTicks;
		ItemStack using = ItemStack.EMPTY;
		int lastBy = -1;
		boolean swinging, swung;
		long lastByAt;
	}

	private static Live cur;

	public static boolean recording() { return cur != null; }
	/** A real fight, not one stray punch. */
	public static boolean hot() { return cur != null && cur.exchanged >= 3 && cur.myDeath == 0; }

	/** Things that explode or fly are often gone by the time their damage arrives: remember what they were. */
	private static final Map<Integer, String> SEEN = new LinkedHashMap<>() {
		@Override protected boolean removeEldestEntry(Map.Entry<Integer, String> e) { return size() > 600; }
	};

	private static String id(PlayerEntity p) { return p.getUuid().toString().replace("-", ""); }
	private static boolean mate(PlayerEntity p) { return TeamStore.get().members.containsKey(id(p)); }

	private static int fighter(PlayerEntity p, int side) {
		String u = id(p);
		Integer i = cur.idx.get(u);
		if (i != null) return i;
		if (cur.f.who.size() >= 32) return -1;
		Fight.Fighter w = new Fight.Fighter();
		w.uuid = u;
		w.name = p.getName().getString();
		w.side = side;
		w.maxHp = p.getMaxHealth();
		cur.f.who.add(w);
		State s = new State();
		s.total = total(p);
		cur.st.add(s);
		cur.idx.put(u, cur.f.who.size() - 1);
		gear(w, p);
		return cur.f.who.size() - 1;
	}

	private static int held(ItemStack st) {
		if (st.isEmpty()) return 0;
		String k = Registries.ITEM.getId(st.getItem()).toString() + (st.hasGlint() ? "*" : "");
		return cur.held.computeIfAbsent(k, q -> { if (cur.f.held.size() >= 500) return 0; cur.f.held.add(q); return cur.f.held.size(); });
	}

	/** A block changed while we fight. */
	public static void onBlock(net.minecraft.world.World w, BlockPos p, BlockState now) {
		Live l = cur;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (l == null || w != l.world || !mc.isOnThread() || l.blocks.size() >= 12000 || mc.player == null || p.getSquaredDistance(mc.player.getEntityPos()) > 64 * 64) return;
		BlockState old = w.getBlockState(p);
		if (old != now) l.blocks.add(new Object[]{l.now(), p.toImmutable(), old, now});
	}

	private static int known(PlayerEntity p) { return p == null ? -1 : cur.idx.getOrDefault(id(p), -1); }

	private static float total(PlayerEntity p) { return Math.max(0, p.getHealth()) + p.getAbsorptionAmount(); }

	private static Fight.Ev add(char k, int a, int b, String s) {
		Fight.Ev e = new Fight.Ev();
		e.t = cur.now(); e.k = k; e.a = a; e.b = b; e.s = s;
		if (cur.f.ev.size() < 5000) cur.f.ev.add(e);
		return e;
	}

	// ------------------------------------------------------------------ what the game tells us

	private record Swing(int id, float charge, float reach, long at) {}
	private static Swing swing;

	/** I hit something (before the server says whether it counted). */
	public static void onAttack(Entity e) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!(e instanceof PlayerEntity) || mc.player == null) return;
		swing = new Swing(e.getId(), mc.player.getAttackCooldownProgress(0.5f), (float) Math.sqrt(e.getBoundingBox().squaredMagnitude(mc.player.getEyePos())), System.currentTimeMillis());
	}

	/** The attack button was pressed. */
	public static void onSwing() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (cur != null && mc.crosshairTarget != null && mc.crosshairTarget.getType() == HitResult.Type.MISS) { cur.misses++; add('m', 0, -1, ""); }
	}

	private static String cause(RegistryEntry<DamageType> type, PlayerEntity by, int direct) {
		String t = type.getKey().map(k -> k.getValue().getPath()).orElse("other");
		return switch (t) {
			case "player_attack", "mace_smash", "spear" -> by == null || by.getMainHandStack().isEmpty() ? "fist" : Registries.ITEM.getId(by.getMainHandStack().getItem()).toString();
			case "arrow", "mob_projectile" -> "minecraft:arrow";
			case "trident" -> "minecraft:trident";
			case "explosion", "player_explosion" -> SEEN.getOrDefault(direct, "boom");
			case "bad_respawn_point" -> "minecraft:respawn_anchor";
			case "fireworks" -> "minecraft:firework_rocket";
			case "wind_charge" -> "minecraft:wind_charge";
			case "ender_pearl" -> "minecraft:ender_pearl";
			case "fall", "fly_into_wall", "stalagmite" -> "fall";
			case "in_fire", "on_fire", "campfire", "hot_floor", "lightning_bolt", "fireball", "unattributed_fireball" -> "fire";
			case "lava" -> "lava";
			case "magic", "indirect_magic", "dragon_breath" -> "magic";
			case "wither", "wither_skull" -> "wither";
			case "thorns" -> "thorns";
			case "out_of_world", "outside_border" -> "void";
			case "drown" -> "drown";
			case "mob_attack", "mob_attack_no_aggro", "sting", "sonic_boom" -> "mob";
			default -> "other";
		};
	}

	/** Somebody got hurt. */
	public static void onDamage(int victimId, RegistryEntry<DamageType> type, int causeId, int directId) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null) return;
		if (!(mc.world.getEntityById(victimId) instanceof PlayerEntity v)) return;
		PlayerEntity by = mc.world.getEntityById(causeId) instanceof PlayerEntity p ? p : null;
		boolean guess = false;
		long now = System.currentTimeMillis();
		if (by == null && causeId < 0) {
			// servers for older versions don't say who did it: it was me if I just swung at them, or the one swinging next to me
			String t = type.getKey().map(k -> k.getValue().getPath()).orElse("");
			if (t.equals("generic")) {
				if (v != mc.player && swing != null && swing.id == v.getId() && now - swing.at < 600) { by = mc.player; guess = true; }
				else if (v == mc.player && cur != null) {
					double best = 5 * 5;
					for (PlayerEntity p : mc.world.getPlayers()) if (p != v && p.handSwinging && p.squaredDistanceTo(v) < best) { best = p.squaredDistanceTo(v); by = p; guess = true; }
				}
			}
		}
		boolean mine = by != null && by != v && (by == mc.player || v == mc.player);
		if (mine) { if (by == mc.player) PvpFx.mine(victimId); else PvpFx.hurt(); }
		if (!Config.get().fightRecaps) return;
		if (cur == null) {
			if (!mine) return;
			cur = new Live();
			cur.world = mc.world;
			cur.f.server = StateSender.currentServer(mc);
			fighter(mc.player, Fight.ME);
		}
		int a = known(by), b = known(v);
		if (mine) {
			PlayerEntity o = by == mc.player ? v : by;
			// one stray hit on a teammate doesn't make them the enemy, unless there's nobody else to fight
			if (known(o) < 0) fighter(o, mate(o) && !cur.f.side(Fight.ENEMY).isEmpty() ? Fight.ALLY : Fight.ENEMY);
		} else if (by != null && by != v) {
			// others joining in: who fights my enemies is with me, who fights my friends is against me
			if (a < 0 && b >= 0) fighter(by, mate(by) || cur.f.who.get(b).side == Fight.ENEMY ? Fight.ALLY : Fight.ENEMY);
			else if (b < 0 && a >= 0) fighter(v, mate(v) || cur.f.who.get(a).side == Fight.ENEMY ? Fight.ALLY : Fight.ENEMY);
		}
		a = known(by);
		b = known(v);
		if (b < 0) return;
		if (by != null && by != v && a >= 0 && (a == 0 || b == 0 || cur.f.who.get(a).side != cur.f.who.get(b).side)) { cur.lastAt = now; cur.exchanged++; }
		String t = type.getKey().map(k -> k.getValue().getPath()).orElse("");
		boolean melee = t.equals("player_attack") || t.equals("mace_smash") || t.equals("spear") || guess;
		Fight.Ev e = add('h', a, b, guess && by != null ? by.getMainHandStack().isEmpty() ? "fist" : Registries.ITEM.getId(by.getMainHandStack().getItem()).toString() : cause(type, by, directId));
		if (melee) e.flags |= Fight.MELEE;
		if (guess) e.flags |= Fight.GUESS;
		if (melee && by != null && by != v) {
			float reach = (float) Math.sqrt(v.getBoundingBox().squaredMagnitude(by.getEyePos()));
			if (a == 0 && swing != null && swing.id == v.getId() && now - swing.at < 1200) {
				reach = swing.reach;
				cur.chargeSum += Math.min(1, swing.charge);
				cur.chargeN++;
				swing = null;
			}
			e.reach = Math.min(2000, Math.round(reach * 100));
		}
		State s = cur.st.get(b);
		settle(v, b, s);
		s.pend = e;
		if (a >= 0 && a != b) { s.lastBy = a; s.lastByAt = now; }
	}

	/** Little stars around somebody: the hit just now was a crit. */
	public static void onCrit(int entityId) {
		PvpFx.crit(entityId);
		MinecraftClient mc = MinecraftClient.getInstance();
		if (cur == null || mc.world == null || !(mc.world.getEntityById(entityId) instanceof PlayerEntity p)) return;
		int i = known(p);
		for (int k = cur.f.ev.size() - 1; k >= 0 && k > cur.f.ev.size() - 8; k--) {
			Fight.Ev e = cur.f.ev.get(k);
			if (e.k == 'h' && e.b == i && (e.flags & Fight.MELEE) != 0 && cur.now() - e.t < 400) { e.flags |= Fight.CRIT; return; }
		}
	}

	/** A totem saved somebody. */
	public static void onPop(int entityId) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (cur == null || mc.world == null || !(mc.world.getEntityById(entityId) instanceof PlayerEntity p)) return;
		int i = known(p);
		if (i < 0) return;
		State s = cur.st.get(i);
		// the hit that would have killed took at least everything that was left
		if (s.pend != null && s.total > 0) { s.pend.v = Math.max(s.pend.v, s.total); s.pend.flags |= Fight.LETHAL; }
		s.pend = null;
		s.popTicks = 6;
		PvpFx.pop(i != 0 && s.lastBy == 0 && System.currentTimeMillis() - s.lastByAt < 2500);
		add('p', i, s.lastBy, "minecraft:totem_of_undying");
	}

	public static void onSound(String path, double x, double y, double z) {
		if (cur == null || !path.equals("item.shield.break")) return;
		PlayerEntity p = near(x, y, z, 2.5);
		int i = known(p);
		if (i >= 0) add('s', i, -1, "minecraft:shield");
	}

	private static PlayerEntity near(double x, double y, double z, double r) {
		MinecraftClient mc = MinecraftClient.getInstance();
		PlayerEntity best = null;
		double d = r * r;
		if (mc.world != null) for (PlayerEntity p : mc.world.getPlayers()) { double q = p.squaredDistanceTo(x, y, z); if (q < d) { d = q; best = p; } }
		return best;
	}

	/** Something appeared in the world. */
	public static void onSpawn(Entity e) {
		String item = switch (Registries.ENTITY_TYPE.getId(e.getType()).getPath()) {
			case "end_crystal" -> "minecraft:end_crystal";
			case "tnt" -> "minecraft:tnt";
			case "tnt_minecart" -> "minecraft:tnt_minecart";
			case "wind_charge" -> "minecraft:wind_charge";
			case "fireball" -> "minecraft:fire_charge";
			case "creeper" -> "mob";
			case "ender_pearl" -> "minecraft:ender_pearl";
			case "splash_potion", "lingering_potion", "potion" -> "minecraft:splash_potion";
			default -> null;
		};
		String t = Registries.ENTITY_TYPE.getId(e.getType()).getPath();
		if (cur != null && cur.f.things.size() < 1200 && (item != null || t.equals("arrow") || t.equals("spectral_arrow") || t.equals("trident") || t.equals("firework_rocket") || t.equals("snowball")) && !t.equals("creeper")) {
			Fight.Thing th = new Fight.Thing();
			th.type = t;
			cur.f.things.add(th);
			cur.things.put(e.getId(), th);
		}
		if (cur != null && t.equals("arrow") && e instanceof net.minecraft.entity.projectile.ProjectileEntity pr && pr.getOwner() instanceof PlayerEntity o && known(o) >= 0)
			add('a', known(o), -1, o.getMainHandStack().isOf(Items.CROSSBOW) || o.getOffHandStack().isOf(Items.CROSSBOW) ? "minecraft:crossbow" : "minecraft:bow");
		if (item == null) return;
		SEEN.put(e.getId(), item);
		if (cur == null || !(e instanceof net.minecraft.entity.projectile.ProjectileEntity pr) || !(pr.getOwner() instanceof PlayerEntity o)) return;
		int i = known(o);
		if (i >= 0) switch (item) {
			case "minecraft:ender_pearl" -> add('r', i, -1, item);
			case "minecraft:splash_potion" -> add('o', i, -1, item);
			case "minecraft:wind_charge" -> add('c', i, -1, item);
			default -> {}
		}
	}

	/** Practice servers end a round without a real death. */
	public static void died() { if (cur != null && cur.myDeath == 0) meDead(); }

	/** A training round starts: recorded from the first second, not from the first hit. */
	public static void begin(PlayerEntity enemy) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.get().fightRecaps || mc.player == null || mc.world == null) return;
		if (cur != null) finish(false);
		cur = new Live();
		cur.world = mc.world;
		cur.f.server = StateSender.currentServer(mc);
		fighter(mc.player, Fight.ME);
		fighter(enemy, Fight.ENEMY);
	}

	/** The training round is over: no need to wait for more. */
	public static void end() { if (cur != null && cur.ending == 0) cur.ending = System.currentTimeMillis(); }

	/** I killed somebody (death messages and dying bodies both report it). */
	public static void killed(String name) {
		if (cur == null) return;
		for (int i = 1; i < cur.f.who.size(); i++) if (cur.f.who.get(i).name.equals(name)) dead(i);
	}

	private static void meDead() {
		cur.myDeath = System.currentTimeMillis();
		dead(0);
	}

	private static void dead(int i) {
		State s = cur.st.get(i);
		if (s.dead) return;
		s.dead = true;
		cur.f.who.get(i).died = true;
		cur.f.who.get(i).end = 0;
		if (s.pend != null) { if (s.pend.v < 0 && s.total > 0) s.pend.v = s.total; s.pend.flags |= Fight.LETHAL; s.pend = null; }
		add('d', i, System.currentTimeMillis() - s.lastByAt < 10_000 ? s.lastBy : -1, "");
	}

	// ------------------------------------------------------------------ every tick

	/** Compares health with before and gives the loss to the hit that caused it. */
	private static void settle(PlayerEntity p, int i, State s) {
		float t = total(p);
		Fight.Fighter w = cur.f.who.get(i);
		if (s.popTicks > 0 || s.dead) { s.total = t; return; }
		float d = s.total - t;
		if (Math.abs(d) > 0.01f) s.changed = true;
		if (d > 0.01f) {
			Fight.Ev e = s.pend;
			// a hit only waits a moment for its damage; what comes later has another reason
			if (e != null && cur.now() - e.t < 700) e.v = Math.max(0, e.v) + d;
			else { e = add('h', -1, i, "other"); e.v = d; s.pend = e; }
		} else if (d < -0.01f) w.healed -= d;
		s.total = t;
	}

	public static void tick(MinecraftClient mc) {
		if (!loaded) load();
		if (cur == null) return;
		if (mc.world != cur.world || mc.player == null) { finish(true); return; }
		long now = System.currentTimeMillis();
		cur.tick++;
		int[] frame = cur.tick % cur.step == 0 ? new int[1 + NUMS * cur.f.who.size()] : null;
		if (frame != null) {
			// an even clock: ticks come in bursts when the game stutters, but the movement in them was even
			int real = cur.now(), next = cur.clock + Math.round(mc.world.getTickManager().getMillisPerTick()) * cur.step;
			cur.clock = cur.f.frames.isEmpty() || Math.abs(real - next) > 250 ? Math.max(cur.clock + 1, real) : next + (real - next) / 12;
			frame[0] = cur.clock;
			for (int i = 0; i < cur.f.who.size(); i++) { frame[1 + NUMS * i] = -1; for (int j = 2; j < 5; j++) frame[NUMS * i + j] = Integer.MIN_VALUE; }
		}
		boolean enemyLeft = false;
		for (PlayerEntity p : mc.world.getPlayers()) {
			int i = known(p);
			if (i < 0) continue;
			Fight.Fighter w = cur.f.who.get(i);
			State s = cur.st.get(i);
			boolean dead = p.isDead() || p.getHealth() <= 0;
			if (dead && !s.dead) { if (i == 0) meDead(); else dead(i); }
			// back again after respawning
			if (!dead && s.dead && i != 0 && p.getHealth() >= p.getMaxHealth() * 0.9f && p.deathTime == 0) { s.dead = false; s.total = total(p); }
			if (s.popTicks > 0) s.popTicks--;
			settle(p, i, s);
			if (w.side == Fight.ENEMY && !dead && !w.died && p.squaredDistanceTo(mc.player) < 96 * 96) enemyLeft = true;
			if (!dead) {
				if (!w.died) { w.end = s.total; w.low = w.low < 0 ? s.total : Math.min(w.low, s.total); }
				eating(p, i, s);
				if (cur.tick % 10 == 0 && !w.died) gear(w, p); // not what they wear after respawning
			}
			// someone invisible isn't followed on the map
			if (p.handSwinging && !s.swinging) s.swung = true;
			s.swinging = p.handSwinging && p.handSwingTicks < 3;
			if (frame != null && NUMS * (i + 1) < frame.length) {
				int o = 1 + NUMS * i;
				frame[o] = s.dead ? 0 : Math.round(s.total * 4);
				if (!p.isInvisible() || p == mc.player) {
					frame[o + 1] = (int) Math.round(p.getX() * 100); frame[o + 2] = (int) Math.round(p.getY() * 100); frame[o + 3] = (int) Math.round(p.getZ() * 100);
					frame[o + Fight.YAW] = Math.floorMod(Math.round(p.getHeadYaw() * 10), 3600); frame[o + Fight.PITCH] = Math.round(p.getPitch() * 10);
					frame[o + Fight.FLAGS] = (p.isInSneakingPose() ? Fight.SNEAK : 0) | (s.swung ? Fight.SWING : 0) | (p.isUsingItem() ? Fight.USING : 0) | (p.isOnGround() ? Fight.GROUND : 0) | (p.isGliding() ? Fight.GLIDE : 0) | (p.isSwimming() ? Fight.SWIM : 0) | (p.isBlocking() ? Fight.BLOCK : 0) | (p.isUsingItem() && p.getActiveHand() == net.minecraft.util.Hand.OFF_HAND ? Fight.OFFHAND : 0);
					frame[o + Fight.HELD] = held(p.getMainHandStack()) | held(p.getOffHandStack()) << 10;
					frame[o + Fight.BODY] = Math.floorMod(Math.round(p.bodyYaw * 10), 3600);
					frame[o + Fight.SWUNG] = Math.round(p.getHandSwingProgress(1) * 100) % 100;
					frame[o + Fight.LEGS] = Math.round(p.limbAnimator.getAmplitude(1) * 100);
					frame[o + Fight.WALK] = Math.round(p.limbAnimator.getAnimationProgress(1) * 50);
					frame[o + Fight.HURT] = p.hurtTime;
					frame[o + Fight.USE] = p.isUsingItem() ? Math.min(200, p.getItemUseTime()) : 0;
					s.swung = false;
				}
			}
		}
		for (var q = cur.things.entrySet().iterator(); q.hasNext(); ) {
			var x = q.next();
			Entity e = mc.world.getEntityById(x.getKey());
			Fight.Thing th = x.getValue();
			th.end = cur.now();
			if (e == null || e.isRemoved()) { q.remove(); continue; }
			int[] a = {frame == null ? cur.now() : frame[0], (int) Math.round(e.getX() * 100), (int) Math.round(e.getY() * 100), (int) Math.round(e.getZ() * 100)}, b = th.path.isEmpty() ? null : th.path.get(th.path.size() - 1);
			if ((b == null || a[1] != b[1] || a[2] != b[2] || a[3] != b[3]) && th.path.size() < 600) th.path.add(a);
		}
		if (frame != null) {
			cur.f.frames.add(frame);
			if (cur.f.frames.size() > 12000 || cur.f.frames.size() * cur.f.who.size() > 60000) { cur.f.thin(); cur.step *= 2; }
		}
		if (cur.myDeath == 0) mySelf(mc.player, now);
		if (!enemyLeft) { if (cur.enemiesGone == 0) cur.enemiesGone = now; } else cur.enemiesGone = 0;
		boolean over = cur.ending > 0 && now - cur.ending > 450 || cur.myDeath > 0 && now - cur.myDeath > 500 || now - cur.lastAt > IDLE && !dev.luca.deflink.pvp.train.Training.fighting() || cur.enemiesGone > 0 && now - cur.enemiesGone > 2500 && now - cur.lastAt > 2500 && !dev.luca.deflink.pvp.train.Training.fighting();
		if (over) finish(false);
	}

	private static void mySelf(PlayerEntity me, long now) {
		int tot = 0, gap = 0, pearl = 0;
		for (int i = 0; i < me.getInventory().size(); i++) {
			ItemStack s = me.getInventory().getStack(i);
			if (s.isOf(Items.TOTEM_OF_UNDYING)) tot += s.getCount();
			else if (s.isOf(Items.GOLDEN_APPLE) || s.isOf(Items.ENCHANTED_GOLDEN_APPLE)) gap += s.getCount();
			else if (s.isOf(Items.ENDER_PEARL)) pearl += s.getCount();
		}
		cur.left = tot; cur.leftG = gap; cur.leftP = pearl;
		float hp = total(me);
		boolean held = me.getMainHandStack().isOf(Items.TOTEM_OF_UNDYING) || me.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING);
		if (tot > 0 && !held && hp < 14) { cur.noTotem += 50; cur.noTotemLow = Math.min(cur.noTotemLow, hp); }
		if (hp < 8 && !me.isUsingItem() && gap > 0) { if (cur.lowSince == 0) cur.lowSince = now; cur.lowMax = Math.max(cur.lowMax, (int) (now - cur.lowSince)); } else cur.lowSince = 0;
		if (cur.tick % 20 == 0) { int ms = Pings.mine(); if (ms > 0) { cur.pingSum += ms; cur.pingN++; } }
	}

	/** Eating and drinking: seen as someone holding an item to their mouth long enough. */
	private static void eating(PlayerEntity p, int i, State s) {
		ItemStack u = p.isUsingItem() ? p.getActiveItem() : ItemStack.EMPTY;
		if (!u.isEmpty() && (s.using.isEmpty() || s.using.getItem() == u.getItem() && s.useTicks < u.getMaxUseTime(p) + 2)) { s.using = u.copy(); s.useTicks++; return; }
		if (!s.using.isEmpty() && s.using.contains(DataComponentTypes.CONSUMABLE)) {
			int need = s.using.getMaxUseTime(p);
			if (need > 0 && s.useTicks >= need - 3) add('e', i, -1, Registries.ITEM.getId(s.using.getItem()).toString());
		}
		s.using = u.isEmpty() ? ItemStack.EMPTY : u.copy();
		s.useTicks = u.isEmpty() ? 0 : 1;
	}

	private static void gear(Fight.Fighter w, PlayerEntity p) {
		JsonArray a = new JsonArray();
		for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) a.add(MateState.json(p.getEquippedStack(s)));
		a.add(MateState.json(p.getOffHandStack()));
		// the weapon: the last thing held that can hurt
		ItemStack h = p.getMainHandStack();
		boolean weapon = h.contains(DataComponentTypes.WEAPON) || h.isOf(Items.END_CRYSTAL) || h.isOf(Items.BOW) || h.isOf(Items.CROSSBOW) || h.isOf(Items.TRIDENT);
		a.add(weapon || w.gear.size() < 6 ? MateState.json(h) : w.gear.get(5));
		w.gear = a;
	}

	// ------------------------------------------------------------------ the end

	private static void finish(boolean leftWorld) {
		Live l = cur;
		cur = null;
		Fight f = l.f;
		f.len = (int) Math.max(1000, (l.myDeath > 0 ? l.myDeath : leftWorld ? System.currentTimeMillis() : Math.max(l.lastAt, lastDeath(l))) - l.t0 + 400);
		f.ev.removeIf(e -> e.t > f.len + 1500);
		f.frames.removeIf(x -> x[0] > f.len + 1500);
		int between = 0;
		boolean pops = false;
		for (Fight.Ev e : f.ev) { if (e.k == 'h' && e.a >= 0 && e.a != e.b) between++; if (e.k == 'p') pops = true; }
		boolean meDead = l.myDeath > 0;
		int enemies = 0, down = 0;
		for (Fight.Fighter w : f.who) if (w.side == Fight.ENEMY) { enemies++; if (w.died) down++; }
		if (enemies == 0 || between < 3 && !pops && !meDead && down == 0) return; // a stray punch isn't a fight
		f.result = meDead ? down == enemies ? Fight.TRADED : Fight.LOST : down > 0 && down * 2 >= enemies ? Fight.WON : Fight.OPEN;
		for (int i = 0; i < f.who.size(); i++) {
			Fight.Fighter w = f.who.get(i);
			w.hp = i == 0 || l.st.get(i).changed;
			if (!w.hp) { w.end = -1; w.low = -1; for (Fight.Ev e : f.ev) if (e.k == 'h' && e.b == i) e.v = -1; for (int[] x : f.frames) if (1 + NUMS * i < x.length) x[1 + NUMS * i] = -1; }
		}
		MinecraftClient mc = MinecraftClient.getInstance();
		f.id = Docs.newId();
		f.start = l.t0;
		f.by = TeamStore.get().myUuid();
		if (l.world instanceof net.minecraft.world.World w) {
			f.dim = w.getRegistryKey().getValue().toString();
			if (!leftWorld) { ground(f, w); long n0 = System.nanoTime(); f.scene = Scenes.capture(f, w, l.blocks); DeflinkClient.LOGGER.debug("Scene took {} ms", (System.nanoTime() - n0) / 1000000); }
		}
		f.self.put("misses", l.misses);
		if (l.chargeN > 0) f.self.put("charge", Math.round(100 * l.chargeSum / l.chargeN));
		if (l.pingN > 0) f.self.put("ping", l.pingSum / l.pingN);
		f.self.put("totems", l.left); f.self.put("gapples", l.leftG); f.self.put("pearls", l.leftP);
		f.self.put("noTotem", l.noTotem); f.self.put("noTotemHp", Math.round(l.noTotemLow * 10)); f.self.put("lowNoHeal", l.lowMax);
		f.things.removeIf(x -> x.path.isEmpty());
		boolean bot = f.who.stream().anyMatch(w -> dev.luca.deflink.pvp.train.Cast.is(w.uuid));
		if (bot) f.self.put("bot", 1);
		else f.best.addAll(Highlights.find(f));
		keep(f);
		for (Highlights.Hit h : f.best) collect(h, f);
		if (!f.best.isEmpty()) {
			Highlights.Hit top = f.best.stream().max(Comparator.comparingInt(h -> h.kind().tier())).get();
			dev.luca.deflink.team.Streaks.show(top.kind().name().toUpperCase(java.util.Locale.ROOT), Highlights.tier(top.kind().tier()) + " highlight  ·  " + top.text(), Highlights.color(top.kind().tier()), false);
			dev.luca.deflink.team.Warnings.playId("minecraft:ui.toast.challenge_complete");
		}
		lastId = f.id;
		lastEnded = System.currentTimeMillis();
		if (Config.get().fightToast && !bot && !leftWorld && mc.player != null) {
			float dealt = f.damage(0, -2), taken = f.damage(-1, 0);
			TeamStore.get().toast(f.title(), (dealt > 0 ? Fight.hearts(dealt) + " dealt, " : f.hits(0, -2) + " hits, ") + Fight.hearts(taken) + " lost  ·  recap: " + key(), f.result == Fight.WON ? "minecraft:diamond_sword" : f.result == Fight.LOST ? "minecraft:skeleton_skull" : "minecraft:iron_sword",
					f.result == Fight.WON ? 0xFF6FE08A : f.result == Fight.LOST ? 0xFFFF6B5E : 0xFFFFD24A, null);
		}
	}

	private static String key() {
		return DeflinkClient.fightKey.isUnbound() ? DeflinkClient.openKey.getBoundKeyLocalizedText().getString() + " › PvP" : DeflinkClient.fightKey.getBoundKeyLocalizedText().getString();
	}

	private static long lastDeath(Live l) { long t = 0; for (Fight.Ev e : l.f.ev) if (e.k == 'd') t = Math.max(t, l.t0 + e.t); return t; }

	/** Draws the ground around the fight like a map. Columns that start inside rock stay dark, so it shows nothing hidden. */
	private static void ground(Fight f, net.minecraft.world.World w) {
		int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = x0, z1 = x1, top = x1;
		for (int[] a : f.frames) for (int i = 0; NUMS * (i + 1) < a.length; i++) {
			if (a[NUMS * i + 3] == Integer.MIN_VALUE) continue;
			int x = Math.floorDiv(a[NUMS * i + 2], 100), y = Math.floorDiv(a[NUMS * i + 3], 100), z = Math.floorDiv(a[NUMS * i + 4], 100);
			if (i > 0 && a[3] != Integer.MIN_VALUE && Math.abs(x - Math.floorDiv(a[2], 100)) > 200) continue;
			x0 = Math.min(x0, x); x1 = Math.max(x1, x); z0 = Math.min(z0, z); z1 = Math.max(z1, z); top = Math.max(top, y);
		}
		if (x0 > x1) return;
		int span = Math.max(24, Math.max(x1 - x0, z1 - z0) + 14), sc = Math.min(8, (span + 95) / 96), n = Math.min(96, (span + sc - 1) / sc);
		f.mapN = n; f.mapScale = sc;
		f.mapX = (x0 + x1) / 2 - n * sc / 2; f.mapZ = (z0 + z1) / 2 - n * sc / 2;
		f.map = new byte[n * n];
		int start = Math.min(w.getTopYInclusive(), top + 5), low = Math.max(w.getBottomY(), top - 40);
		BlockPos.Mutable p = new BlockPos.Mutable();
		for (int i = 0; i < n; i++) {
			int before = Integer.MIN_VALUE;
			for (int j = 0; j < n; j++) {
				int x = f.mapX + i * sc, z = f.mapZ + j * sc;
				if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
				p.set(x, start, z);
				if (w.getBlockState(p).isOpaqueFullCube()) { before = start; continue; }
				int y = start;
				MapColor c = MapColor.CLEAR;
				for (; y >= low; y--) {
					BlockState s = w.getBlockState(p.set(x, y, z));
					if (s.isAir()) continue;
					c = s.getMapColor(w, p);
					if (c != MapColor.CLEAR) break;
				}
				if (c == MapColor.CLEAR) continue;
				MapColor.Brightness b = before == Integer.MIN_VALUE || y == before ? MapColor.Brightness.NORMAL : y > before ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW;
				before = y;
				f.map[j * n + i] = c.getRenderColorByte(b);
			}
		}
	}

	// ------------------------------------------------------------------ keeping them

	private static Path dir() { return Config.dataDir().resolve("fights"); }

	private static void keep(Fight f) {
		LIST.add(0, f.summary());
		OPEN.put(f.id, f);
		List<String> gone = new ArrayList<>();
		// the oldest go; fights with a highlight, imported ones and pinned ones stay
		for (int i = LIST.size() - 1; i > 0 && LIST.size() > KEEP; i--) { JsonObject o = LIST.get(i); if (!o.has("hl") && !o.has("imp")) { gone.add(Wire.str(o, "id", "")); LIST.remove(i); } }
		byte[] d = f.save();
		saveList(gone, f.id, d);
	}

	private static void saveList(List<String> gone, String id, byte[] d) {
		JsonArray a = new JsonArray();
		for (JsonObject o : LIST) a.add(o.deepCopy());
		String s = a.toString();
		StandIn.background(() -> {
			try {
				if (d != null) SafeFiles.write(dir().resolve(id), d);
				for (String g : gone) if (g.matches("[0-9a-f]{16}")) Files.deleteIfExists(dir().resolve(g));
				SafeFiles.writeString(dir().resolve("list.json"), s);
			} catch (Exception e) { DeflinkClient.LOGGER.warn("Couldn't save a fight", e); }
		});
	}

	private static void load() {
		loaded = true;
		Path p = dir().resolve("list.json");
		if (!Files.exists(p)) return;
		try {
			for (var e : JsonParser.parseString(Files.readString(p)).getAsJsonArray()) if (Wire.str(e.getAsJsonObject(), "id", "").matches("[0-9a-f]{16}")) LIST.add(e.getAsJsonObject());
			LIST.sort(Comparator.comparingLong(o -> -Wire.lng(o, "start", 0)));
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("The list of fights couldn't be read", e);
			SafeFiles.quarantine(p);
			LIST.clear();
		}
	}

	private static final Map<String, Fight> OPEN = new LinkedHashMap<>(8, 0.75f, true) {
		@Override protected boolean removeEldestEntry(Map.Entry<String, Fight> e) { return size() > 6; }
	};
	private static final Map<String, Long> ASKED = new HashMap<>();
	public static final Fight BROKEN = new Fight();

	/** The whole fight, or null while it's loading, or {@link #BROKEN}. */
	public static Fight get(String id) {
		Fight f = OPEN.get(id);
		if (f != null || !id.matches("[0-9a-f]{16}")) return f == null ? BROKEN : f;
		long now = System.currentTimeMillis();
		if (now - ASKED.getOrDefault(id, 0L) < 15_000) return null;
		ASKED.put(id, now);
		boolean own = false;
		for (JsonObject o : LIST) if (Wire.str(o, "id", "").equals(id)) { own = true; break; }
		if (own) StandIn.background(() -> {
			byte[] d = null;
			try { d = Files.readAllBytes(dir().resolve(id)); } catch (Exception ignored) {}
			opened(id, d);
		});
		else Docs.file(id, d -> StandIn.background(() -> opened(id, d)));
		return null;
	}

	private static void opened(String id, byte[] d) {
		Fight f = d == null ? null : Fight.load(d);
		MinecraftClient.getInstance().execute(() -> OPEN.put(id, f == null ? BROKEN : f));
	}

	public static void put(Fight f) { OPEN.put(f.id, f); }

	public static void delete(String id) {
		LIST.removeIf(o -> Wire.str(o, "id", "").equals(id));
		OPEN.remove(id);
		saveList(List.of(id), id, null);
	}

	/** Let the team see it. */
	public static void share(Fight f) {
		Docs.putFile(f.id, f.save());
		JsonObject d = f.summary();
		Docs.put("fight", f.id, d);
		TeamStore.get().notice("Shared. Your team finds it under PvP › Team fights.");
	}

	// ------------------------------------------------------------------ highlights I've earned

	/** kind -> {id, t, text, fight, title, start, n = how often}; the newest of each. */
	private static JsonObject trophies;
	private static Path trophyFile() { return dir().resolve("highlights.json"); }
	public static JsonObject trophies() {
		if (trophies == null) {
			trophies = new JsonObject();
			try { if (Files.exists(trophyFile())) trophies = JsonParser.parseString(Files.readString(trophyFile())).getAsJsonObject(); } catch (Exception e) { SafeFiles.quarantine(trophyFile()); }
		}
		return trophies;
	}
	private static void collect(Highlights.Hit h, Fight f) {
		JsonObject o = h.json(), old = trophies().has(h.id()) ? trophies().getAsJsonObject(h.id()) : null;
		o.addProperty("fight", f.id); o.addProperty("title", f.title()); o.addProperty("start", f.start); o.addProperty("n", old == null ? 1 : Wire.num(old, "n", 1) + 1);
		trophies().add(h.id(), o);
		String s = trophies.toString();
		StandIn.background(() -> { try { SafeFiles.writeString(trophyFile(), s); } catch (Exception ignored) {} });
	}

	// ------------------------------------------------------------------ files to give away

	public static final String EXT = ".deflinkfight";
	public static Path exportDir() { return Config.dataDir().resolve("exported fights"); }

	/** Writes the fight as a file anyone with Deflink can open. */
	public static void export(Fight f) {
		byte[] d = f.save();
		String day = new java.text.SimpleDateFormat("yyyy-MM-dd HH-mm", java.util.Locale.ROOT).format(new java.util.Date(f.start)), name = (f.title().replaceAll("[^\\w +-]", "") + " " + day).trim() + EXT;
		StandIn.background(() -> {
			try {
				SafeFiles.write(exportDir().resolve(name), d);
				MinecraftClient.getInstance().execute(() -> { TeamStore.get().notice("Saved: " + name); net.minecraft.util.Util.getOperatingSystem().open(exportDir()); });
			} catch (Exception e) { DeflinkClient.LOGGER.warn("Export", e); MinecraftClient.getInstance().execute(() -> TeamStore.get().notice("The file couldn't be written")); }
		});
	}

	/** Opens a file someone gave me. then gets its id, or null. */
	public static void importFile(Path p, java.util.function.Consumer<String> then) {
		StandIn.background(() -> {
			Fight f = null;
			try { if (Files.size(p) < 12_000_000) f = Fight.load(Files.readAllBytes(p)); } catch (Exception ignored) {}
			Fight g = f;
			MinecraftClient.getInstance().execute(() -> {
				if (g == null) { TeamStore.get().notice("That's not a Deflink fight"); then.accept(null); return; }
				if (!g.id.matches("[0-9a-f]{16}")) g.id = Docs.newId();
				for (JsonObject o : LIST) if (Wire.str(o, "id", "").equals(g.id)) { then.accept(g.id); return; } // already here
				JsonObject s = g.summary();
				s.addProperty("imp", true);
				LIST.add(s);
				LIST.sort(Comparator.comparingLong(o -> -Wire.lng(o, "start", 0)));
				OPEN.put(g.id, g);
				saveList(List.of(), g.id, g.save());
				then.accept(g.id);
			});
		});
	}

	/** Counts for my record: not training, not someone else's. */
	public static boolean counts(JsonObject o) { return !Wire.bool(o, "bot") && !Wire.bool(o, "imp"); }

	/** {won, lost, other} against someone. */
	public static int[] record(String uuid, String name) {
		int[] r = new int[3];
		for (JsonObject o : LIST) {
			if (!has(o, uuid, name) || !counts(o)) continue;
			int x = Wire.num(o, "res", 0);
			r[x == Fight.WON ? 0 : x == Fight.LOST ? 1 : 2]++;
		}
		return r;
	}

	public static boolean has(JsonObject o, String uuid, String name) {
		if (!o.has("who") || !o.get("who").isJsonArray()) return false;
		for (var e : o.getAsJsonArray("who")) {
			JsonObject p = e.getAsJsonObject();
			if (Wire.num(p, "s", 0) == Fight.ENEMY && (!uuid.isEmpty() && Wire.str(p, "u", "").equals(uuid) || Wire.str(p, "n", "").equalsIgnoreCase(name))) return true;
		}
		return false;
	}

}
