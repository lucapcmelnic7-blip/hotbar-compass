package dev.luca.deflink.pvp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * One recorded fight: who was in it, every hit, pop, meal and pearl, where everyone stood, and what can be learned
 * from it. Knows nothing about Minecraft, so it can be tested alone. Health is in half hearts, times in ms from the start.
 */
public final class Fight {
	public static final int ME = 0, ALLY = 1, ENEMY = 2;
	/** How it ended, from the recorder's side. */
	public static final int WON = 1, LOST = 2, TRADED = 3, OPEN = 0;

	public static final class Fighter {
		public String uuid = "", name = "?";
		public int side = ENEMY;
		/** Their health was visible (some servers hide it: then only hits are counted, no damage). */
		public boolean hp;
		public float maxHp = 20, end = -1, low = -1, healed;
		public boolean died;
		/** Head, chest, legs, feet, off hand, main weapon, as the game's item notes. */
		public JsonArray gear = new JsonArray();
	}

	/** h hit, p totem popped, e ate/drank, r pearl, o potion thrown, c wind charge, s shield knocked out, d died, m missed swing. a = who did it (-1 nobody), b = who it happened to. */
	public static final class Ev {
		public int t, a = -1, b = -1, flags, reach = -1;
		public char k;
		/** Damage, or -1 when it couldn't be seen. */
		public float v = -1;
		public String s = "";
	}
	public static final int CRIT = 1, GUESS = 2, LETHAL = 4, MELEE = 8;

	public String id = "", server = "", dim = "", by = "";
	public long start;
	public int len, result, version = 2;
	public final List<Fighter> who = new ArrayList<>();
	public final List<Ev> ev = new ArrayList<>();
	/** {time, then for every fighter: health x4 (-1 unknown/gone), x, y, z in tenths, and since 2.4 yaw, pitch, flags, held item}. */
	public List<int[]> frames = new ArrayList<>();
	/** The ground from above: side length, blocks per dot, where it starts, and Minecraft's map colours. */
	/** 14 since 2.5: every tick, positions in hundredths, angles in tenths, and the game's own swing, legs, body and hurt. 8 in 2.4 (tenths, whole degrees), 4 before. */
	public int stride = 14;
	/** Where things are inside a fighter's numbers. */
	public static final int YAW = 4, PITCH = 5, FLAGS = 6, HELD = 7, BODY = 8, SWUNG = 9, LEGS = 10, WALK = 11, HURT = 12, USE = 13;
	/** Position numbers per block. */
	public int unit() { return stride >= 14 ? 100 : 10; }
	/** Bits of the flags. */
	public static final int SNEAK = 1, SWING = 2, USING = 4, GROUND = 8, GLIDE = 16, SWIM = 32, BLOCK = 64, OFFHAND = 128;
	/** Items that were held; frames say which one by number. */
	public final List<String> held = new ArrayList<>();
	/** The blocks around, for the 3D replay (null = recorded before 2.4, or too far away). */
	public Scene scene;
	/** Crystals, carts, arrows, pearls: what flew and stood around. */
	public final List<Thing> things = new ArrayList<>();
	/** Rare moments, see {@link Highlights}. */
	public final List<Highlights.Hit> best = new ArrayList<>();

	public static final class Thing { public String type = ""; public int end; /** {time, x, y, z} in the same units as the positions */ public final List<int[]> path = new ArrayList<>(); }

	/** A box of blocks. cells: 0 = inside rock, never seen; 1 = air; n = palette n-2. In x, then z, then y. */
	public static final class Scene {
		public int x, y, z, w, h, d;
		public final List<String> palette = new ArrayList<>();
		public short[] cells;
		/** {time, cell, before, after} */
		public final List<int[]> changes = new ArrayList<>();
		public int index(int px, int py, int pz) { int a = px - x, b = py - y, c = pz - z; return a < 0 || b < 0 || c < 0 || a >= w || b >= h || c >= d ? -1 : (b * d + c) * w + a; }
	}
	public int mapN, mapScale = 1, mapX, mapZ;
	public byte[] map;
	/** Things only the recorder knows about themselves: swings, misses, charge, ping, what was left in the inventory... */
	public final Map<String, Integer> self = new LinkedHashMap<>();

	public int self(String k) { return self.getOrDefault(k, 0); }

	// ------------------------------------------------------------------ numbers

	public int hits(int a, int b) { int n = 0; for (Ev e : ev) if (e.k == 'h' && hit(e, a, b)) n++; return n; }
	public float damage(int a, int b) { float n = 0; for (Ev e : ev) if (e.k == 'h' && hit(e, a, b) && e.v > 0) n += e.v; return n; }
	/** -1 = anyone, -2 = any enemy, -3 = me or an ally. A hit on yourself never counts as dealt. */
	private boolean hit(Ev e, int a, int b) { return is(e.a, a) && is(e.b, b) && !(a != -1 && e.a == e.b); }
	private boolean is(int i, int want) {
		return want == -1 || (want >= 0 ? i == want : i >= 0 && i < who.size() && (want == -2) == (who.get(i).side == ENEMY));
	}

	public int count(char k, int a) { int n = 0; for (Ev e : ev) if (e.k == k && e.a == a) n++; return n; }
	public int count(char k, int a, String part) { int n = 0; for (Ev e : ev) if (e.k == k && e.a == a && e.s.contains(part)) n++; return n; }
	public int crits(int a) { int n = 0; for (Ev e : ev) if (e.k == 'h' && e.a == a && e.b != a && (e.flags & CRIT) != 0) n++; return n; }

	/** Average and longest melee distance in blocks, or null. */
	public float[] reach(int a) {
		float sum = 0, max = 0; int n = 0;
		for (Ev e : ev) if (e.k == 'h' && e.a == a && e.reach >= 0 && (e.flags & MELEE) != 0) { sum += e.reach / 100f; max = Math.max(max, e.reach / 100f); n++; }
		return n == 0 ? null : new float[]{sum / n, max};
	}

	/** Most melee hits in a row without being hit back by a player. */
	public int combo(int a) {
		int best = 0, n = 0;
		for (Ev e : ev) {
			if (e.k != 'h') continue;
			if (e.a == a && e.b != a && (e.flags & MELEE) != 0) best = Math.max(best, ++n);
			else if (e.b == a && e.a >= 0 && e.a != a) n = 0;
		}
		return best;
	}

	/** cause -> {damage, hits}, most damage first. */
	public List<Map.Entry<String, float[]>> causes(int a, int b) {
		Map<String, float[]> m = new LinkedHashMap<>();
		for (Ev e : ev) if (e.k == 'h' && hit(e, a, b)) { float[] f = m.computeIfAbsent(e.s, k -> new float[2]); f[0] += Math.max(0, e.v); f[1]++; }
		List<Map.Entry<String, float[]>> l = new ArrayList<>(m.entrySet());
		l.sort((x, y) -> y.getValue()[0] != x.getValue()[0] ? Float.compare(y.getValue()[0], x.getValue()[0]) : Float.compare(y.getValue()[1], x.getValue()[1]));
		return l;
	}

	public List<Integer> side(int side) { List<Integer> l = new ArrayList<>(); for (int i = 0; i < who.size(); i++) if (who.get(i).side == side) l.add(i); return l; }

	/** The enemy that mattered most: most damage both ways. */
	public int mainEnemy() {
		int best = -1; float bv = -1;
		for (int i : side(ENEMY)) { float v = damage(i, 0) + damage(0, i) + hits(i, 0) + hits(0, i) + (who.get(i).died ? 0.5f : 0); if (v > bv) { bv = v; best = i; } }
		return best;
	}

	/** "Rival", "Rival and Kyro", "Rival +2". */
	public String against() {
		List<Integer> l = side(ENEMY);
		int m = mainEnemy();
		if (m < 0) return "nobody";
		if (l.size() == 1) return who.get(m).name;
		if (l.size() == 2) return who.get(m).name + " and " + who.get(l.get(0) == m ? l.get(1) : l.get(0)).name;
		return who.get(m).name + " +" + (l.size() - 1);
	}

	public String title() {
		return switch (result) { case WON -> "Won against "; case LOST -> "Lost to "; case TRADED -> "Traded with "; default -> "Fought "; } + against();
	}

	/** Health of a fighter at a time (half hearts, -1 = unknown). */
	public float hpAt(int f, int t) {
		int i = frame(t);
		if (i < 0) return -1;
		int[] a = frames.get(i);
		int o = 1 + f * stride;
		return o >= a.length || a[o] < 0 ? -1 : a[o] / 4f;
	}

	/** Position {x, y, z} at a time, gliding between two samples, or null. */
	public double[] posAt(int f, float t) {
		int i = frame((int) t);
		if (i < 0) return null;
		int[] a = frames.get(i);
		int o = 1 + f * stride;
		if (o >= a.length || a[o + 2] == Integer.MIN_VALUE) return null;
		double u = unit();
		double[] p = {a[o + 1] / u, a[o + 2] / u, a[o + 3] / u};
		int[] b = after(i, o, a);
		if (b != null) {
			double k = part(a, b, t);
			// a pearl or a respawn jumps, it doesn't glide
			double d = Math.hypot(b[o + 1] - a[o + 1], b[o + 3] - a[o + 3]) / u;
			if (d < (stride >= 14 ? 3.5 : 6)) for (int j = 0; j < 3; j++) p[j] += (b[o + 1 + j] / u - p[j]) * k;
		}
		return p;
	}
	private int[] after(int i, int o, int[] a) { if (i + 1 >= frames.size()) return null; int[] b = frames.get(i + 1); return o < b.length && b[o + 2] != Integer.MIN_VALUE && b[0] > a[0] ? b : null; }
	private static float part(int[] a, int[] b, float t) { return Math.max(0, Math.min(1, (t - a[0]) / (float) (b[0] - a[0]))); }
	private static float turn(float a, float b) { return ((b - a) % 360 + 540) % 360 - 180; }

	/** {yaw, pitch, flags, held item} at a time, turned smoothly; null when unknown or from an old recording. */
	public float[] poseAt(int f, float t) {
		int i = frame((int) t);
		if (i < 0 || stride < 8) return null;
		int[] a = frames.get(i);
		int o = 1 + f * stride;
		if (o >= a.length || a[o + 2] == Integer.MIN_VALUE) return null;
		float u = stride >= 14 ? 10 : 1, yaw = a[o + YAW] / u, pitch = a[o + PITCH] / u;
		int[] b = after(i, o, a);
		if (b != null) { float k = part(a, b, t); yaw += turn(yaw, b[o + YAW] / u) * k; pitch += (b[o + PITCH] / u - pitch) * k; }
		return new float[]{yaw, pitch, a[o + FLAGS], a[o + HELD]};
	}

	/** The body as the game drew it: {body yaw, swing 0..1, leg swing, leg position, hurt, ticks using an item}; null in older recordings. */
	public float[] bodyAt(int f, float t) {
		int i = frame((int) t);
		if (i < 0 || stride < 14) return null;
		int[] a = frames.get(i);
		int o = 1 + f * stride;
		if (o >= a.length || a[o + 2] == Integer.MIN_VALUE) return null;
		float[] r = {a[o + BODY] / 10f, a[o + SWUNG] / 100f, a[o + LEGS] / 100f, a[o + WALK] / 50f, a[o + HURT], a[o + USE]};
		int[] b = after(i, o, a);
		if (b != null) {
			float k = part(a, b, t), sw = b[o + SWUNG] / 100f - r[1];
			r[0] += turn(r[0], b[o + BODY] / 10f) * k;
			if (sw < 0) sw += 1; // on to the end of the swing, or into the next one
			r[1] = (r[1] + sw * k) % 1f;
			r[2] += (b[o + LEGS] / 100f - r[2]) * k;
			float w = b[o + WALK] / 50f - r[3];
			if (w > 0 && w < 4) r[3] += w * k;
			if (b[o + USE] > r[5]) r[5] += k;
		}
		return r;
	}

	/** How far through a swing (0..1), 0 = not swinging. */
	public float swingAt(int f, float t) {
		float[] g = bodyAt(f, t);
		if (g != null) return g[1];
		if (stride < 8) return 0;
		int o = 1 + f * stride;
		for (int i = frame((int) t), n = 0; i >= 0 && n < 6; i--, n++) {
			int[] a = frames.get(i);
			if (t - a[0] > 300) break;
			if (o < a.length && (a[o + FLAGS] & SWING) != 0) return Math.max(0.01f, (t - a[0]) / 300f);
		}
		return 0;
	}

	public int frame(int t) {
		if (frames == null || frames.isEmpty()) return -1;
		int lo = 0, hi = frames.size() - 1;
		while (lo < hi) { int m = (lo + hi + 1) >>> 1; if (frames.get(m)[0] <= t) lo = m; else hi = m - 1; }
		return lo;
	}

	/** Too long a fight: keep every second sample. */
	void thin() {
		List<int[]> l = new ArrayList<>();
		for (int i = 0; i < frames.size(); i += 2) l.add(frames.get(i));
		frames = l;
	}

	// ------------------------------------------------------------------ what can be learned from it

	/** good: 1 = well done, -1 = could be better, 0 = just interesting. */
	public record Insight(String icon, String text, int good, int weight) {}

	public static String hearts(float hp) {
		float h = Math.round(hp / 2 * 10) / 10f;
		return (h == (int) h ? String.valueOf((int) h) : String.format(Locale.ROOT, "%.1f", h)) + (h == 1 ? " heart" : " hearts");
	}

	public static String clock(int ms) { int s = Math.max(0, ms / 1000); return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60; }

	public List<Insight> insights() {
		List<Insight> l = new ArrayList<>();
		if (who.isEmpty()) return l;
		boolean lost = result == LOST || result == TRADED, won = result == WON;
		Fighter me = who.get(0);
		int m = mainEnemy();
		Fighter en = m < 0 ? null : who.get(m);
		float dealt = damage(0, -2), taken = damage(-1, 0);
		List<Integer> foes = side(ENEMY);
		// what was left unused
		if (lost && self("totems") > 0) l.add(new Insight("minecraft:totem_of_undying", "You died with " + n(self("totems"), "totem") + " still in your inventory, not in your hand.", -1, 100));
		else if (self("noTotem") > 3000 && self("noTotemHp") > 0) l.add(new Insight("minecraft:totem_of_undying", "You had totems but held none for " + sec(self("noTotem")) + ", down to " + hearts(self("noTotemHp") / 10f) + ".", -1, 70));
		if (lost && self("gapples") > 0) l.add(new Insight("minecraft:golden_apple", n(self("gapples"), "golden apple") + " left uneaten when you died.", -1, 80));
		if (lost && self("pearls") > 0 && count('r', 0) == 0) l.add(new Insight("minecraft:ender_pearl", "You had " + n(self("pearls"), "pearl") + " and never used one to get away.", -1, 55));
		if (self("lowNoHeal") > 4000) l.add(new Insight("minecraft:golden_apple", "You stayed under 4 hearts for " + sec(self("lowNoHeal")) + " without eating.", -1, 60));
		// how close it was
		if (lost && en != null && en.hp && en.end > 0) l.add(new Insight("minecraft:clock", en.name + " was left with " + hearts(en.end) + (en.end <= 6 ? ". That was close!" : "."), 0, en.end <= 6 ? 90 : 40));
		if (won && me.end > 0) l.add(new Insight("minecraft:clock", "You finished with " + hearts(me.end) + (me.low >= 0 && me.low <= 4 ? ", after dropping to " + hearts(me.low) + "." : "."), me.end >= 14 ? 1 : 0, me.low >= 0 && me.low <= 4 ? 75 : 45));
		// the end came fast
		if (lost) {
			int dead = -1;
			for (Ev e : ev) if (e.k == 'd' && e.a == 0) dead = e.t;
			if (dead >= 0) {
				float burst = 0; int first = dead;
				for (Ev e : ev) if (e.k == 'h' && e.b == 0 && e.v > 0 && e.t <= dead + 300 && e.t > dead - 4000) { burst += e.v; first = Math.min(first, e.t); }
				if (burst >= 14) l.add(new Insight("minecraft:redstone", "You lost " + hearts(burst) + " in the last " + sec(Math.max(300, dead - first)) + ".", 0, 65));
			}
		}
		// where the damage came from
		var in = causes(-1, 0);
		if (!in.isEmpty() && taken >= 8 && in.get(0).getValue()[0] / taken >= 0.45f) {
			String c = in.get(0).getKey();
			l.add(new Insight(icon(c), Math.round(100 * in.get(0).getValue()[0] / taken) + "% of the damage you took came from " + label(c) + "." + advice(c), -1, 62));
		}
		// how you hit
		int melee = 0;
		for (Ev e : ev) if (e.k == 'h' && e.a == 0 && e.b != 0 && (e.flags & MELEE) != 0) melee++;
		int swings = melee + self("misses");
		if (self("charge") > 0 && melee >= 5) {
			if (self("charge") < 80) l.add(new Insight("minecraft:iron_sword", "Your hits were only " + self("charge") + "% charged on average. Wait for the full swing: it does far more damage.", -1, 68));
			else if (self("charge") >= 95) l.add(new Insight("minecraft:diamond_sword", "Great timing: your hits were " + self("charge") + "% charged on average.", 1, 35));
		}
		if (swings >= 10) {
			int acc = Math.round(100f * melee / swings);
			if (acc < 45) l.add(new Insight("minecraft:target", acc + "% of your swings hit. Calmer clicks would land more.", -1, 50));
			else if (acc >= 75) l.add(new Insight("minecraft:target", acc + "% of your swings hit. Very precise.", 1, 38));
		}
		if (melee >= 6) {
			int cr = Math.round(100f * crits(0) / melee);
			if (cr >= 50) l.add(new Insight("minecraft:nether_star", cr + "% of your hits were crits.", 1, 42));
			else if (cr <= 10 && !won) l.add(new Insight("minecraft:rabbit_foot", "Only " + cr + "% of your hits were crits. Hit while falling for 50% more damage.", -1, 44));
		}
		int mc = combo(0), ec = m < 0 ? 0 : combo(m);
		if (mc >= 4 && mc > ec) l.add(new Insight("minecraft:blaze_powder", "Your best combo: " + mc + " hits in a row without being hit.", 1, 40 + mc));
		else if (ec >= 4) l.add(new Insight("minecraft:blaze_powder", en.name + " landed " + ec + " hits in a row on you. A pearl or shield breaks a combo.", -1, 40 + ec));
		// totems
		int mp = count('p', 0), ep = 0;
		for (int i : foes) ep += count('p', i);
		if (mp + ep >= 2 && mp != ep) l.add(new Insight("minecraft:totem_of_undying", "Totems: they popped " + ep + ", you popped " + mp + ".", ep > mp ? 1 : -1, 46));
		if (count('s', 0) >= 2) l.add(new Insight("minecraft:shield", "Your shield was knocked out " + count('s', 0) + " times. Lower it when they hold an axe.", -1, 43));
		// numbers
		int friends = side(ALLY).size() + 1;
		if (foes.size() > friends) l.add(new Insight("minecraft:iron_sword", won ? "You won " + friends + " against " + foes.size() + "!" : "It was " + friends + " against " + foes.size() + ".", won ? 1 : 0, won ? 95 : 48));
		if (self("ping") >= 150) l.add(new Insight("minecraft:repeater", "Your ping was around " + self("ping") + " ms, so hits land late.", 0, 41));
		int[] turn = turning();
		if (turn != null) l.add(new Insight("minecraft:compass", "Turning point at " + clock(turn[0]) + ": " + (turn[1] > 0 ? "you were " + hearts(turn[1]) + " better in five seconds." : "you were " + hearts(-turn[1]) + " worse in five seconds."), turn[1] > 0 ? 1 : 0, 52));
		if (dealt > taken * 1.5f && dealt >= 20) l.add(new Insight("minecraft:diamond_sword", "You dealt " + String.format(Locale.ROOT, "%.1f", dealt / Math.max(1, taken)) + " times the damage you took.", 1, 47));
		l.sort((a, b) -> b.weight - a.weight);
		return l.size() > 7 ? new ArrayList<>(l.subList(0, 7)) : l;
	}

	/** {when, how much}: the five seconds that changed the most, or null. */
	public int[] turning() {
		if (len < 20_000) return null;
		float best = 0; int at = 0;
		for (int t = 0; t + 5000 <= len + 1000; t += 500) {
			float d = 0;
			for (Ev e : ev) if (e.k == 'h' && e.v > 0 && e.t >= t && e.t < t + 5000) { if (e.b == 0) d -= e.v; else if (e.a == 0) d += e.v; }
			if (Math.abs(d) > Math.abs(best)) { best = d; at = t; }
		}
		return Math.abs(best) >= 12 ? new int[]{at, Math.round(best)} : null;
	}

	private static String n(int n, String what) { return n + " " + what + (n == 1 ? "" : "s"); }
	private static String sec(int ms) { return ms < 10_000 ? String.format(Locale.ROOT, "%.1f s", ms / 1000f) : ms / 1000 + " s"; }

	private static String advice(String c) {
		return switch (c) {
			case "minecraft:end_crystal", "minecraft:respawn_anchor" -> " Blast Protection or standing one block lower cuts it a lot.";
			case "minecraft:arrow", "minecraft:trident" -> " Close the distance or hold up a shield.";
			case "fall" -> " Feather Falling or a water bucket helps.";
			case "fire", "lava" -> " Fire resistance would have stopped it.";
			case "minecraft:mace" -> " Keep moving sideways, or shield when they are above you.";
			default -> "";
		};
	}

	/** Causes are item ids, or one of a few words. */
	public static String label(String c) {
		return switch (c) {
			case "fist" -> "fists"; case "fall" -> "falling"; case "fire" -> "fire"; case "lava" -> "lava"; case "boom" -> "explosions"; case "magic" -> "potions";
			case "wither" -> "wither"; case "thorns" -> "Thorns"; case "void" -> "the void"; case "mob" -> "mobs"; case "drown" -> "drowning"; case "other", "" -> "something else";
			case "minecraft:end_crystal" -> "end crystals"; case "minecraft:respawn_anchor" -> "anchors and beds"; case "minecraft:arrow" -> "arrows"; case "minecraft:tnt" -> "TNT";
			case "minecraft:tnt_minecart" -> "TNT minecarts"; case "minecraft:ender_pearl" -> "pearl landings"; case "minecraft:wind_charge" -> "wind charges"; case "minecraft:firework_rocket" -> "fireworks";
			default -> { String s = c.substring(c.indexOf(':') + 1).replace('_', ' '); yield s.endsWith("s") || s.endsWith("bow") ? s : s; }
		};
	}

	public static String icon(String c) {
		return switch (c) {
			case "fist" -> "minecraft:leather"; case "fall" -> "minecraft:feather"; case "fire" -> "minecraft:flint_and_steel"; case "lava" -> "minecraft:lava_bucket"; case "boom" -> "minecraft:gunpowder";
			case "magic" -> "minecraft:splash_potion"; case "wither" -> "minecraft:wither_rose"; case "thorns" -> "minecraft:cactus"; case "void" -> "minecraft:end_stone"; case "mob" -> "minecraft:zombie_head";
			case "drown" -> "minecraft:water_bucket"; case "other", "" -> "minecraft:barrier"; default -> c;
		};
	}

	// ------------------------------------------------------------------ saving

	/** What the list and the team see: small. */
	public JsonObject summary() {
		JsonObject o = new JsonObject();
		o.addProperty("id", id); o.addProperty("start", start); o.addProperty("len", len); o.addProperty("res", result);
		o.addProperty("srv", server); o.addProperty("dim", dim); o.addProperty("owner", by);
		o.addProperty("title", title());
		o.addProperty("dealt", Math.round(damage(0, -2) * 10) / 10.0); o.addProperty("taken", Math.round(damage(-1, 0) * 10) / 10.0);
		o.addProperty("hits", hits(0, -2)); o.addProperty("hurt", hits(-2, 0));
		JsonArray a = new JsonArray();
		for (Fighter f : who) {
			if (a.size() >= 12) break;
			JsonObject p = new JsonObject();
			p.addProperty("u", f.uuid); p.addProperty("n", f.name); p.addProperty("s", f.side); p.addProperty("d", f.died);
			a.add(p);
		}
		o.add("who", a);
		// for the progress page
		if (self("bot") > 0) o.addProperty("bot", true);
		int melee = 0;
		for (Ev e : ev) if (e.k == 'h' && e.a == 0 && e.b != 0 && (e.flags & MELEE) != 0) melee++;
		o.addProperty("melee", melee); o.addProperty("miss", self("misses")); o.addProperty("crits", crits(0)); o.addProperty("combo", combo(0)); o.addProperty("charge", self("charge"));
		o.addProperty("pops", count('p', 0));
		if (result == LOST) { o.addProperty("wt", self("totems")); o.addProperty("wg", self("gapples")); }
		o.addProperty("low", self("lowNoHeal"));
		if (!best.isEmpty()) { JsonArray h = new JsonArray(); for (Highlights.Hit x : best) h.add(x.json()); o.add("hl", h); }
		return o;
	}

	public byte[] save() {
		JsonObject o = new JsonObject();
		o.addProperty("v", version);
		o.add("sum", summary());
		JsonArray w = new JsonArray();
		for (Fighter f : who) {
			JsonObject p = new JsonObject();
			p.addProperty("u", f.uuid); p.addProperty("n", f.name); p.addProperty("s", f.side); p.addProperty("hp", f.hp); p.addProperty("max", f.maxHp);
			p.addProperty("end", f.end); p.addProperty("low", f.low); p.addProperty("heal", f.healed); p.addProperty("died", f.died); p.add("gear", f.gear);
			w.add(p);
		}
		o.add("who", w);
		JsonArray e = new JsonArray();
		for (Ev x : ev) {
			JsonArray r = new JsonArray();
			r.add(x.t); r.add(String.valueOf(x.k)); r.add(x.a); r.add(x.b); r.add(Math.round(x.v * 100) / 100.0); r.add(x.s); r.add(x.flags); r.add(x.reach);
			e.add(r);
		}
		o.add("ev", e);
		if (frames != null) {
			// each number as the change since the last sample: packs to almost nothing
			JsonArray fr = new JsonArray();
			int[] last = new int[0];
			for (int[] f : frames) {
				JsonArray r = new JsonArray();
				for (int i = 0; i < f.length; i++) r.add(f[i] == Integer.MIN_VALUE || i < last.length && last[i] == Integer.MIN_VALUE ? "=" + (f[i] == Integer.MIN_VALUE ? "" : f[i]) : String.valueOf(f[i] - (i < last.length ? last[i] : 0)));
				fr.add(r);
				last = f;
			}
			o.add(stride >= 14 ? "fr14" : "fr", fr); // 2.4 shows such a fight without its map instead of a wrong one
		}
		o.addProperty("st", stride);
		JsonArray hd = new JsonArray();
		held.forEach(hd::add);
		o.add("held", hd);
		JsonArray th = new JsonArray();
		for (Thing x : things) { JsonArray r = new JsonArray(); r.add(x.type); r.add(x.end); for (int[] q : x.path) for (int v : q) r.add(v); th.add(r); }
		o.add("things", th);
		if (scene != null) {
			JsonObject m = new JsonObject();
			for (Object[] q : new Object[][]{{"x", scene.x}, {"y", scene.y}, {"z", scene.z}, {"w", scene.w}, {"h", scene.h}, {"d", scene.d}}) m.addProperty((String) q[0], (Integer) q[1]);
			JsonArray p = new JsonArray(), c = new JsonArray(), ch = new JsonArray();
			scene.palette.forEach(p::add);
			for (int i = 0; i < scene.cells.length; ) { int v = scene.cells[i], n = 1; while (i + n < scene.cells.length && scene.cells[i + n] == v) n++; c.add(v); c.add(n); i += n; }
			for (int[] q : scene.changes) for (int v : q) ch.add(v);
			m.add("pal", p); m.add("cells", c); m.add("ch", ch);
			o.add("scene", m);
		}
		if (map != null) {
			JsonObject m = new JsonObject();
			m.addProperty("n", mapN); m.addProperty("s", mapScale); m.addProperty("x", mapX); m.addProperty("z", mapZ); m.addProperty("c", Base64.getEncoder().encodeToString(map));
			o.add("map", m);
		}
		JsonObject s = new JsonObject();
		self.forEach(s::addProperty);
		o.add("self", s);
		try {
			ByteArrayOutputStream b = new ByteArrayOutputStream();
			try (GZIPOutputStream z = new GZIPOutputStream(b)) { z.write(o.toString().getBytes(StandardCharsets.UTF_8)); }
			return b.toByteArray();
		} catch (Exception x) {
			throw new IllegalStateException(x);
		}
	}

	private static String str(JsonObject o, String k, int max) {
		String s = o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
		s = s.replaceAll("[\\p{Cntrl}§]", "");
		return s.length() > max ? s.substring(0, max) : s;
	}
	private static double num(JsonObject o, String k, double d) { try { double v = o.get(k).getAsDouble(); return Double.isFinite(v) ? v : d; } catch (Exception e) { return d; } }

	/** Reads a saved fight; it may come from a teammate, so everything is checked. null = broken. */
	public static Fight load(byte[] data) {
		try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(data))) {
			byte[] raw = in.readNBytes(24_000_001);
			if (raw.length > 24_000_000) return null;
			JsonObject o = com.google.gson.JsonParser.parseString(new String(raw, StandardCharsets.UTF_8)).getAsJsonObject(), s = o.getAsJsonObject("sum");
			Fight f = new Fight();
			f.id = str(s, "id", 16); f.start = (long) num(s, "start", 0); f.len = (int) Math.max(0, Math.min(7_200_000, num(s, "len", 0))); f.result = (int) num(s, "res", 0);
			f.server = str(s, "srv", 100); f.dim = str(s, "dim", 100); f.by = str(s, "owner", 40);
			for (JsonElement e : o.getAsJsonArray("who")) {
				if (f.who.size() >= 40) break;
				JsonObject p = e.getAsJsonObject();
				Fighter w = new Fighter();
				w.uuid = str(p, "u", 40); w.name = str(p, "n", 32); w.side = (int) Math.max(0, Math.min(2, num(p, "s", 2)));
				w.hp = p.has("hp") && p.get("hp").getAsBoolean(); w.maxHp = (float) Math.max(1, Math.min(2048, num(p, "max", 20))); w.end = (float) num(p, "end", -1); w.low = (float) num(p, "low", -1);
				w.healed = (float) num(p, "heal", 0); w.died = p.has("died") && p.get("died").getAsBoolean();
				if (p.has("gear") && p.get("gear").isJsonArray()) w.gear = p.getAsJsonArray("gear");
				f.who.add(w);
			}
			if (f.who.isEmpty()) return null;
			int n = f.who.size();
			for (JsonElement e : o.getAsJsonArray("ev")) {
				if (f.ev.size() >= 6000) break;
				JsonArray r = e.getAsJsonArray();
				Ev x = new Ev();
				x.t = r.get(0).getAsInt(); x.k = (r.get(1).getAsString() + " ").charAt(0); x.a = r.get(2).getAsInt(); x.b = r.get(3).getAsInt(); x.v = r.get(4).getAsFloat();
				x.s = r.get(5).getAsString(); if (x.s.length() > 80) x.s = "other"; x.flags = r.get(6).getAsInt(); x.reach = r.get(7).getAsInt();
				if (x.a < -1 || x.a >= n || x.b < -1 || x.b >= n || !Float.isFinite(x.v)) continue;
				f.ev.add(x);
			}
			String key = o.has("fr14") ? "fr14" : "fr";
			if (o.has(key)) {
				int[] last = new int[0];
				for (JsonElement e : o.getAsJsonArray(key)) {
					if (f.frames.size() >= 13000) break;
					JsonArray r = e.getAsJsonArray();
					int[] a = new int[r.size()];
					for (int i = 0; i < a.length; i++) {
						String t = r.get(i).getAsString();
						a[i] = t.startsWith("=") ? (t.length() == 1 ? Integer.MIN_VALUE : Integer.parseInt(t.substring(1))) : Integer.parseInt(t) + (i < last.length ? last[i] : 0);
					}
					f.frames.add(a);
					last = a;
				}
			}
			int st = o.has("st") ? o.get("st").getAsInt() : 4;
			f.stride = key.equals("fr14") ? 14 : st == 8 ? 8 : 4;
			if (o.has("held")) for (JsonElement e : o.getAsJsonArray("held")) if (f.held.size() < 500) f.held.add(e.getAsString());
			if (o.has("things")) for (JsonElement e : o.getAsJsonArray("things")) {
				if (f.things.size() >= 1500) break;
				JsonArray r = e.getAsJsonArray();
				Thing x = new Thing();
				x.type = r.get(0).getAsString(); x.end = r.get(1).getAsInt();
				for (int i = 2; i + 3 < r.size() && x.path.size() < 700; i += 4) x.path.add(new int[]{r.get(i).getAsInt(), r.get(i + 1).getAsInt(), r.get(i + 2).getAsInt(), r.get(i + 3).getAsInt()});
				if (!x.path.isEmpty() && x.type.matches("[a-z_]{1,40}")) f.things.add(x);
			}
			if (o.has("scene")) {
				JsonObject m = o.getAsJsonObject("scene");
				Scene q = new Scene();
				q.x = m.get("x").getAsInt(); q.y = m.get("y").getAsInt(); q.z = m.get("z").getAsInt(); q.w = m.get("w").getAsInt(); q.h = m.get("h").getAsInt(); q.d = m.get("d").getAsInt();
				if (q.w > 0 && q.h > 0 && q.d > 0 && q.w <= 128 && q.h <= 96 && q.d <= 128) {
					for (JsonElement e : m.getAsJsonArray("pal")) if (q.palette.size() < 4000) q.palette.add(e.getAsString());
					q.cells = new short[q.w * q.h * q.d];
					JsonArray c = m.getAsJsonArray("cells");
					int at = 0, top = q.palette.size() + 2;
					for (int i = 0; i + 1 < c.size(); i += 2) { int v = c.get(i).getAsInt(), m2 = c.get(i + 1).getAsInt(); if (v < 0 || v >= top || m2 < 0) throw new IllegalArgumentException(); for (; m2 > 0 && at < q.cells.length; m2--) q.cells[at++] = (short) v; }
					JsonArray h = m.getAsJsonArray("ch");
					for (int i = 0; i + 3 < h.size() && q.changes.size() < 20000; i += 4) { int[] z = {h.get(i).getAsInt(), h.get(i + 1).getAsInt(), h.get(i + 2).getAsInt(), h.get(i + 3).getAsInt()}; if (z[1] >= 0 && z[1] < q.cells.length && z[2] >= 0 && z[2] < top && z[3] >= 0 && z[3] < top) q.changes.add(z); }
					f.scene = q;
				}
			}
			if (s.has("hl") && s.get("hl").isJsonArray()) for (JsonElement e : s.getAsJsonArray("hl")) { Highlights.Hit h = Highlights.read(e.getAsJsonObject()); if (h != null && f.best.size() < 20) f.best.add(h); }
			if (o.has("map")) {
				JsonObject m = o.getAsJsonObject("map");
				byte[] c = Base64.getDecoder().decode(m.get("c").getAsString());
				int side = (int) num(m, "n", 0);
				if (side > 0 && side <= 128 && c.length == side * side) { f.map = c; f.mapN = side; f.mapScale = (int) Math.max(1, Math.min(8, num(m, "s", 1))); f.mapX = (int) num(m, "x", 0); f.mapZ = (int) num(m, "z", 0); }
			}
			if (o.has("self")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("self").entrySet()) if (f.self.size() < 40) f.self.put(e.getKey(), e.getValue().getAsInt());
			return f;
		} catch (Exception e) {
			return null;
		}
	}

	@Override public String toString() { return title() + " " + clock(len) + " " + Arrays.toString(new float[]{damage(0, -2), damage(-1, 0)}); }
}
