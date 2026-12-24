package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;

/** Pings, deaths, marks, requests, stats: sending and receiving. */
public final class Events {
	private Events() {}

	private static final Map<String, Long> lastPop = new HashMap<>();

	// ------------------------------------------------------------------ pings

	/** Ping what we're looking at: an enemy player, or a spot. kind null = automatic, or go/enemy/loot/danger/defend/help. */
	/** Mark a place for the team, as if I had pinged it. */
	public static void pingAt(Vec3d at, String label) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return;
		JsonObject d = new JsonObject();
		d.addProperty("pk", "go");
		d.addProperty("x", at.x); d.addProperty("y", at.y); d.addProperty("z", at.z);
		d.addProperty("dim", mc.world.getRegistryKey().getValue().toString());
		d.addProperty("srv", StateSender.currentServer(mc));
		d.addProperty("target", label);
		ts().sendEvent("ping", d);
	}

	public static void ping(String force) {
		MinecraftClient mc = MinecraftClient.getInstance();
		ClientPlayerEntity p = mc.player;
		if (p == null || mc.world == null) return;
		float tp = mc.getRenderTickCounter().getTickProgress(true);
		Vec3d eye = p.getCameraPosVec(tp);
		Vec3d look = p.getRotationVec(tp);
		// what's under the crosshair: a block first (walls stop mob/item pings)
		HitResult hit = p.raycast(256, tp, false);
		boolean blockHit = hit != null && hit.getType() == HitResult.Type.BLOCK;
		double wall = blockHit ? hit.getPos().distanceTo(eye) : 256;

		String target = null;
		Vec3d at = null;
		String auto = "go";
		double best = 256;
		// enemy players: forgiving aim, even through walls (like before)
		for (AbstractClientPlayerEntity o : mc.world.getPlayers()) {
			if (o == p || isTeammate(o.getName().getString())) continue;
			Vec3d to = o.getBoundingBox().getCenter().subtract(eye);
			double along = to.dotProduct(look);
			if (along < 0 || along > 256) continue;
			double off = to.subtract(look.multiply(along)).length();
			if (off < Math.max(1.2, along * 0.03) && along < best) {
				best = along;
				target = o.getName().getString();
				at = o.getEntityPos().add(0, o.getHeight(), 0);
				auto = "enemy";
			}
		}
		// mobs and dropped items: what the crosshair is on, in front of any wall
		if (target == null) {
			Vec3d end = eye.add(look.multiply(Math.min(wall + 0.5, 128)));
			for (Entity e : mc.world.getEntities()) {
				if (e == p || e instanceof PlayerEntity) continue;
				boolean mob = e instanceof Monster;
				boolean item = e instanceof ItemEntity;
				if (!mob && !item && !(e instanceof LivingEntity)) continue;
				var box = e.getBoundingBox().expand(item ? 0.4 : 0.25);
				var cross = box.raycast(eye, end);
				if (cross.isEmpty()) continue;
				double d = cross.get().distanceTo(eye);
				if (d >= best) continue;
				best = d;
				at = e.getEntityPos().add(0, e.getHeight() + (item ? 0.3 : 0), 0);
				target = item ? ((ItemEntity) e).getStack().getName().getString() : e.getName().getString();
				auto = mob ? "enemy" : item ? "loot" : "go";
			}
		}
		// blocks: chests and valuable ores are loot
		if (target == null) {
			if (!blockHit) at = eye.add(look.multiply(64));
			else {
				at = hit.getPos();
				BlockPos bp = ((BlockHitResult) hit).getBlockPos();
				BlockState st = mc.world.getBlockState(bp);
				String id = Registries.BLOCK.getId(st.getBlock()).getPath();
				if (mc.world.getBlockEntity(bp) instanceof net.minecraft.inventory.Inventory || id.contains("chest") || id.contains("barrel")
						|| id.contains("shulker_box") || id.matches(".*(diamond|emerald|ancient_debris|gold)_?ore.*|ancient_debris|spawner|trial_spawner|vault")) {
					auto = "loot";
					target = st.getBlock().getName().getString();
				}
			}
		}
		String kind = force == null ? auto : force;
		JsonObject d = new JsonObject();
		d.addProperty("pk", kind);
		d.addProperty("x", at.x);
		d.addProperty("y", at.y);
		d.addProperty("z", at.z);
		if (target != null) d.addProperty("target", target);
		d.addProperty("dim", mc.world.getRegistryKey().getValue().toString());
		d.addProperty("srv", StateSender.currentServer(mc));
		// show it right away for me (also when not connected); the copy coming back just replaces it
		TeamStore.Ping lp = new TeamStore.Ping();
		lp.from = ts().myUuid(); lp.name = ts().myName(); lp.kind = kind; lp.target = target;
		lp.pos = at; lp.dim = Wire.str(d, "dim", ""); lp.server = Wire.str(d, "srv", "");
		lp.time = System.currentTimeMillis();
		ts().pings.removeIf(o -> o.from.equals(lp.from));
		ts().pings.add(lp);
		if (Config.get().pingSound) Warnings.playId("minecraft:block.note_block.pling");
		ts().sendEvent("ping", d);
	}

	private static TeamStore ts() { return TeamStore.get(); }

	public static boolean isTeammate(String name) {
		for (TeamStore.Member m : TeamStore.get().members.values()) if (m.name.equalsIgnoreCase(name)) return true;
		return false;
	}

	// ------------------------------------------------------------------ deaths & stats

	static void onOwnDeath(ClientPlayerEntity p, JsonObject drops) {
		Streaks.died();
		MinecraftClient mc = MinecraftClient.getInstance();
		JsonObject d = new JsonObject();
		d.addProperty("x", p.getX());
		d.addProperty("y", p.getY());
		d.addProperty("z", p.getZ());
		d.addProperty("dim", mc.world == null ? "" : mc.world.getRegistryKey().getValue().toString());
		d.addProperty("srv", StateSender.currentServer(mc));
		d.add("drops", drops);
		TeamStore.get().sendEvent("death", d);
		Deaths.mine(p);
		var src = p.getRecentDamageSource();
		if (p.isOnFire() || p.isInLava() || src != null && src.isIn(net.minecraft.registry.tag.DamageTypeTags.IS_FIRE)) Docs.count("lava", 1);
	}

	/** A death marker is done (its owner is back there, or someone removed it): gone for the whole team. */
	public static void clearDeath(String uuid) {
		TeamStore.get().deaths.removeIf(o -> o.from.equals(uuid));
		JsonObject d = new JsonObject();
		d.addProperty("who", uuid);
		TeamStore.get().sendEvent("back", d);
	}

	/** Walked back to where I died: the marker has done its job. */
	public static void tick(MinecraftClient mc) {
		if (mc.player == null || mc.world == null || mc.player.isDead()) return;
		for (TeamStore.Death d : ts().deaths) {
			if (!d.from.equals(ts().myUuid()) || System.currentTimeMillis() - d.time < 3000) continue;
			if (!d.dim.equals(mc.world.getRegistryKey().getValue().toString()) || !d.server.equals(StateSender.currentServer(mc))) continue;
			if (mc.player.getEntityPos().squaredDistanceTo(d.pos) < 6 * 6) { clearDeath(d.from); ts().notice("You're back where you died. Marker removed."); return; }
		}
	}

	/** Save a waypoint for the whole team at a spot. */
	public static void addWaypoint(String name, Vec3d pos, int color) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return;
		JsonObject d = new JsonObject();
		d.addProperty("id", Long.toHexString(new java.util.Random().nextLong() | 0x1000000000000000L));
		d.addProperty("name", name.length() > 32 ? name.substring(0, 32) : name);
		d.addProperty("x", Math.floor(pos.x) + 0.5);
		d.addProperty("y", Math.floor(pos.y));
		d.addProperty("z", Math.floor(pos.z) + 0.5);
		d.addProperty("dim", mc.world.getRegistryKey().getValue().toString());
		d.addProperty("srv", StateSender.currentServer(mc));
		d.addProperty("color", color & 0xFFFFFF);
		TeamStore.get().sendEvent("wp", d);
	}

	public static void removeWaypoint(String id) {
		JsonObject d = new JsonObject();
		d.addProperty("id", id);
		d.addProperty("remove", true);
		TeamStore.get().sendEvent("wp", d);
	}

	/** Tell the team about a kill I saw involving me (they may be on another server). */
	static void kill(String killer, String victim) {
		TeamStore.get().addKill(killer, victim);
		JsonObject d = new JsonObject();
		d.addProperty("killer", killer);
		d.addProperty("victim", victim);
		TeamStore.get().sendEvent("kill", d);
	}

	public static void stat(String what) {
		if (!Config.get().shareStats) return;
		JsonObject d = new JsonObject();
		d.addProperty("stat", what);
		TeamStore.get().sendEvent("stat", d);
	}

	/** Every sound the game plays passes through here (totem pops). */
	public static void onSound(SoundInstance s) {
		Identifier id = s.getId();
		if ("minecraft".equals(id.getNamespace()) && !s.isRelative()) dev.luca.deflink.pvp.Fights.onSound(id.getPath(), s.getX(), s.getY(), s.getZ());
		if (!"minecraft".equals(id.getNamespace()) || !id.getPath().equals("item.totem.use")) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null || s.isRelative()) return;
		Vec3d at = new Vec3d(s.getX(), s.getY(), s.getZ());
		if (mc.player.getEntityPos().squaredDistanceTo(at) < 4) {
			// the sound only plays for a real pop (not for dropping or moving a totem)
			if (debounce("self")) { lastSelfPop = System.currentTimeMillis(); stat("pops"); }
			return;
		}
		PlayerEntity near = null;
		double bestD = 9;
		for (AbstractClientPlayerEntity o : mc.world.getPlayers()) {
			double dd = o.getEntityPos().squaredDistanceTo(at);
			if (dd < bestD) { bestD = dd; near = o; }
		}
		if (near == null) return;
		String name = near.getName().getString();
		Config.Mark m = Config.get().marks.get(Config.key(name));
		if (m != null && debounce(name)) {
			m.pops++;
			JsonObject d = new JsonObject();
			d.addProperty("target", name);
			TeamStore.get().sendEvent("pop", d);
		}
	}

	/** When my own totem last popped (sent to teammates so their alert only plays for real pops). */
	public static volatile long lastSelfPop = 0;

	private static boolean debounce(String key) {
		long now = System.currentTimeMillis();
		Long last = lastPop.get(key);
		if (last != null && now - last < 1500) return false;
		lastPop.put(key, now);
		return true;
	}

	// ------------------------------------------------------------------ marks

	public static void shareMark(String target, String styleId, boolean remove) {
		if (!Config.get().shareMarks) return;
		JsonObject d = new JsonObject();
		d.addProperty("target", target);
		d.addProperty("style", styleId);
		if (remove) d.addProperty("remove", true);
		TeamStore.get().sendEvent("mark", d);
	}

	// ------------------------------------------------------------------ requests

	public static void request(String itemId, int count) {
		Identifier id = Identifier.tryParse(itemId);
		if (id == null || !Registries.ITEM.containsId(id)) return;
		Item item = Registries.ITEM.get(id);
		JsonObject extra = new JsonObject();
		extra.addProperty("item", itemId);
		extra.addProperty("count", count);
		TeamStore.get().sendChat("team", "request", "Need " + count + " " + item.getName().getString(), extra);
	}

	static void requestFromChat(TeamStore.ChatMsg c) {
		TeamStore ts = TeamStore.get();
		TeamStore.Request r = new TeamStore.Request();
		r.id = c.id;
		r.from = c.from;
		r.name = c.name;
		r.item = Wire.str(c.raw, "item", "");
		r.count = Wire.num(c.raw, "count", 1);
		r.time = c.time;
		if (System.currentTimeMillis() - r.time > 120_000) return;
		ts.requests.add(r);
		if (c.from.equals(ts.myUuid())) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		Identifier id = Identifier.tryParse(r.item);
		if (mc.player != null && id != null && Registries.ITEM.containsId(id)) {
			int have = dev.luca.deflink.compass.CompassHud.countItem(mc.player, Registries.ITEM.get(id));
			if (have > 0) {
				ts.toast(r.name + " needs " + r.count, "You have " + have, r.item, dev.luca.deflink.ui.Theme.ACC, r);
				if (!Quiet.now()) Warnings.play(Config.get().alertRequest);
			}
		}
	}

	public static void onMyWay(TeamStore.Request r) {
		JsonObject d = new JsonObject();
		d.addProperty("req", r.id);
		TeamStore.get().sendEvent("onway", d);
		r.dismissed = true;
	}

	// ------------------------------------------------------------------ incoming

	static void handle(JsonObject m) {
		TeamStore ts = TeamStore.get();
		String kind = Wire.str(m, "kind", "");
		String from = Wire.str(m, "from", "");
		String name = Wire.str(m, "name", ts.realName(from));
		boolean mine = from.equals(ts.myUuid());
		Config cfg = Config.get();
		switch (kind) {
			case "ping" -> {
				TeamStore.Ping p = new TeamStore.Ping();
				p.from = from; p.name = name; p.kind = Wire.str(m, "pk", "go");
				p.target = Wire.str(m, "target", null);
				p.pos = new Vec3d(m.get("x").getAsDouble(), m.get("y").getAsDouble(), m.get("z").getAsDouble());
				p.dim = Wire.str(m, "dim", ""); p.server = Wire.str(m, "srv", "");
				p.time = System.currentTimeMillis();
				// my own ping is already showing: keep its start time so it doesn't jump
				for (TeamStore.Ping o : ts.pings) if (mine && o.from.equals(p.from)) p.time = o.time;
				ts.pings.removeIf(o -> o.from.equals(p.from));
				ts.pings.add(p);
				if (cfg.pingSound && !mine) {
					if (p.kind.equals("enemy") || p.kind.equals("danger")) { if (!mine) Warnings.play(cfg.alertEnemyPing); }
					else Warnings.playId("minecraft:block.note_block.pling"); // the little CS2-style "ping"
				}
			}
			case "death" -> {
				TeamStore.Death d = new TeamStore.Death();
				d.from = from; d.name = name;
				d.pos = new Vec3d(m.get("x").getAsDouble(), m.get("y").getAsDouble(), m.get("z").getAsDouble());
				d.dim = Wire.str(m, "dim", ""); d.server = Wire.str(m, "srv", "");
				d.time = System.currentTimeMillis();
				d.drops = new JsonArray();
				if (m.has("drops")) d.drops.add(m.getAsJsonObject("drops"));
				ts.deaths.removeIf(o -> o.from.equals(d.from));
				if (cfg.deathBeacon) ts.deaths.add(d);
				if (!mine) {
					ts.toast(name + " died", ts.stats.containsKey(from) ? "Death number " + (Deaths.count(from) + 1) : "Beacon at their death spot", "minecraft:totem_of_undying", 0xFFFF5555, null);
					Warnings.died(from);
				}
			}
			case "back" -> ts.deaths.removeIf(o -> o.from.equals(Wire.str(m, "who", from)));
			case "wp" -> ts.readWaypoint(m);
			case "stash" -> ts.readStash(Wire.str(m, "key", ""), m);
			case "kill" -> { if (!mine) ts.addKill(Wire.str(m, "killer", "?"), Wire.str(m, "victim", "?")); }
			case "ruler" -> Ruler.received(m, from, name, mine);
			case "gphoto" -> GroupPhoto.received(m, from, name, mine);
			case "duo", "duo_go" -> DuoEmotes.received(m, from, name, mine);
			case "wscreen" -> { if (!mine) dev.luca.deflink.browser.SharedScreens.received(from, name, m); }
			case "streak" -> { if (!mine) Streaks.fromTeammate(name, Wire.str(m, "title", ""), Wire.num(m, "n", 0), Wire.num(m, "tier", 2)); }
			case "mark" -> {
				if (!mine) {
					ts.applyMark(m);
					ts.toast(name + (m.has("remove") ? " unmarked " : " marked ") + Wire.str(m, "target", ""), null, "minecraft:name_tag", 0xFFFF5555, null);
				}
			}
			case "pop" -> {
				if (!mine) {
					String target = Wire.str(m, "target", "");
					Config.Mark mk = cfg.marks.get(Config.key(target));
					if (mk != null && debounce(target)) mk.pops++;
				}
			}
			case "stat" -> {
				if (m.has("stats")) {
					JsonObject now = m.getAsJsonObject("stats"), old = ts.stats.put(from, now);
					if (Wire.str(m, "stat", "").equals("deaths")) Deaths.changed(from, name, old, now, mine);
				}
			}
			case "onway" -> {
				String req = Wire.str(m, "req", "");
				for (TeamStore.Request r : ts.requests) {
					if (r.id.equals(req) && !r.onWay.contains(name)) {
						r.onWay.add(name);
						if (r.from.equals(ts.myUuid())) ts.toast(name + " is on the way", "with " + r.item.replace("minecraft:", "").replace('_', ' '), r.item, 0xFF55FF55, null);
					}
				}
			}
			default -> {}
		}
	}
}
