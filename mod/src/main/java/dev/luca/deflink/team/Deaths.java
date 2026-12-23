package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.network.ClientPlayerEntity;

import java.util.Map;

/** The death counter: how often everyone died, of what, and the funny title that earns. */
public final class Deaths {
	private Deaths() {}

	/** cause -> title, and how to say it. The host keeps the numbers as "c_" + cause next to "deaths". */
	private static final Map<String, String[]> TITLES = Map.ofEntries(
			Map.entry("lava", new String[]{"Lava Expert", "in lava"}),
			Map.entry("fire", new String[]{"Extra Crispy", "in fire"}),
			Map.entry("fall", new String[]{"Gravity Tester", "by falling"}),
			Map.entry("void", new String[]{"Void Explorer", "in the void"}),
			Map.entry("drown", new String[]{"Bad Swimmer", "by drowning"}),
			Map.entry("boom", new String[]{"Creeper Hugger", "in explosions"}),
			Map.entry("mob", new String[]{"Monster Snack", "to mobs"}),
			Map.entry("player", new String[]{"Target Practice", "to players"}),
			Map.entry("starve", new String[]{"Forgot Lunch", "of hunger"}),
			Map.entry("magic", new String[]{"Potion Taster", "by magic"}),
			Map.entry("plant", new String[]{"Cactus Friend", "to plants"}),
			Map.entry("cold", new String[]{"Ice Cube", "by freezing"}),
			Map.entry("wall", new String[]{"Always Stuck", "inside a wall"}),
			Map.entry("squash", new String[]{"Pancake", "under something heavy"}));

	/** What killed someone, from the game's own name for it ("death.attack.lava", "death.fell.accident.ladder"). */
	static String cause(String key, boolean byPlayer) {
		if (key.startsWith("death.fell.")) return "fall";
		String s = key.startsWith("death.attack.") ? key.substring(13) : key;
		int dot = s.indexOf('.');
		if (dot > 0) s = s.substring(0, dot);
		return switch (s) {
			case "lava" -> "lava";
			case "inFire", "onFire", "campfire", "hotFloor", "lightningBolt" -> "fire";
			case "fall", "flyIntoWall", "stalagmite", "enderPearl" -> "fall";
			case "outOfWorld", "outsideBorder" -> "void";
			case "drown", "dryout" -> "drown";
			case "explosion", "badRespawnPoint", "fireworks" -> "boom";
			case "starve" -> "starve";
			case "magic", "indirectMagic", "wither", "dragonBreath" -> "magic";
			case "cactus", "sweetBerryBush" -> "plant";
			case "freeze" -> "cold";
			case "inWall", "cramming" -> "wall";
			case "anvil", "fallingBlock", "fallingStalactite" -> "squash";
			case "player" -> "player";
			case "mob", "sting", "sonic_boom", "witherSkull", "arrow", "trident", "thrown", "fireball", "unattributedFireball", "spit", "mace_smash", "thorns" -> byPlayer ? "player" : "mob";
			default -> byPlayer ? "player" : "";
		};
	}

	private static long pendingAt;
	private static String pending = "";

	/** I died. The death message (the surest word on how) may only come a moment later, so counting waits for it. */
	static void mine(ClientPlayerEntity p) {
		var src = p.getRecentDamageSource();
		String c = src == null ? "" : cause(src.getName(), src.getAttacker() instanceof net.minecraft.entity.player.PlayerEntity a && a != p);
		if (System.currentTimeMillis() - messageAt > 2000) pending = c;
		pendingAt = System.currentTimeMillis();
	}

	private static long messageAt;

	/** The game said how I died. */
	static void message(String key, boolean byPlayer) {
		String c = cause(key, byPlayer);
		if (c.isEmpty()) return;
		pending = c;
		messageAt = System.currentTimeMillis();
	}

	public static void tick() {
		if (pendingAt == 0 || System.currentTimeMillis() - pendingAt < 700) return;
		pendingAt = 0;
		if (Config.get().shareStats) {
			JsonObject d = new JsonObject();
			d.addProperty("stat", "deaths");
			if (!pending.isEmpty()) d.addProperty("cause", pending);
			TeamStore.get().sendEvent("stat", d);
		}
		pending = "";
	}

	public static int count(String uuid) {
		JsonObject s = TeamStore.get().stats.get(uuid);
		return s == null ? 0 : Wire.num(s, "deaths", 0);
	}

	/** The cause this player dies of most and how often, or null: {cause, count}. */
	private static Object[] top(JsonObject s) {
		if (s == null) return null;
		String best = null;
		int n = 0;
		for (String c : TITLES.keySet()) {
			int v = Wire.num(s, "c_" + c, 0);
			if (v > n || v == n && best != null && v > 0 && c.compareTo(best) < 0) { n = v; best = c; }
		}
		return best == null ? null : new Object[]{best, n};
	}

	/** "Lava Expert II", "A Bit Clumsy"... */
	public static String title(JsonObject s) {
		int all = s == null ? 0 : Wire.num(s, "deaths", 0);
		if (all == 0) return "Not a Scratch";
		Object[] t = top(s);
		if (t != null && (Integer) t[1] >= 3) {
			int n = (Integer) t[1];
			return TITLES.get((String) t[0])[0] + (n >= 25 ? " III" : n >= 10 ? " II" : "");
		}
		return all < 5 ? "Still Learning" : all < 20 ? "A Bit Clumsy" : all < 50 ? "Respawn Regular" : "Professional Dier";
	}

	/** "mostly in lava (6)" or "". */
	public static String mostly(JsonObject s) {
		Object[] t = top(s);
		return t == null ? "" : "mostly " + TITLES.get((String) t[0])[1] + " (" + t[1] + ")";
	}

	/** New numbers for someone: say so when a death just got counted. */
	static void changed(String uuid, String name, JsonObject before, JsonObject now, boolean mine) {
		int a = before == null ? 0 : Wire.num(before, "deaths", 0), b = Wire.num(now, "deaths", 0);
		if (b <= a) return;
		String t = title(now);
		boolean fresh = !t.equals(title(before)) && b > 1;
		TeamStore ts = TeamStore.get();
		if (mine) ts.toast("Death number " + b, (fresh ? "New title: " : "") + t, "minecraft:skeleton_skull", 0xFFFFB347, null);
		else if (fresh) ts.toast(name + ": " + t, "Death number " + b + (mostly(now).isEmpty() ? "" : ", " + mostly(now)), "minecraft:skeleton_skull", 0xFFFFB347, null);
	}
}
