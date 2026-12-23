package dev.luca.deflink.pvp;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Moments that hardly ever happen. Found in a recorded fight; most fights have none. */
public final class Highlights {
	private Highlights() {}

	/** tier: 1 rare, 2 epic, 3 legendary. */
	public record Kind(String id, String name, String how, String icon, int tier) {}
	public record Hit(String id, int t, String text) {
		JsonObject json() { JsonObject o = new JsonObject(); o.addProperty("id", id); o.addProperty("t", t); o.addProperty("text", text); return o; }
		public Kind kind() { return Highlights.kind(id); }
	}

	public static final Kind[] ALL = {
			new Kind("combo10", "Ten in a Row", "Land 10 hits in a row without being hit", "minecraft:blaze_powder", 2),
			new Kind("combo15", "Can't Touch This", "Land 15 hits in a row without being hit", "minecraft:blaze_rod", 3),
			new Kind("xbowcart", "Express Delivery", "Finish or pop someone with a TNT cart set off by your crossbow", "minecraft:crossbow", 3),
			new Kind("cart", "Mind the Tracks", "Finish or pop someone with a TNT cart", "minecraft:tnt_minecart", 2),
			new Kind("mace10", "Hammer Time", "One mace hit for 10 hearts or more", "minecraft:mace", 2),
			new Kind("mace20", "Meteor", "Hit someone with a mace after falling 30 blocks", "minecraft:heavy_core", 3),
			new Kind("lastheart", "Last Heart", "Win a fight with 1 heart or less", "minecraft:poppy", 2),
			new Kind("onevthree", "One Man Army", "Beat 3 players alone in one fight", "minecraft:netherite_sword", 3),
			new Kind("onevtwo", "Outnumbered", "Beat 2 players alone in one fight", "minecraft:diamond_sword", 2),
			new Kind("flawless", "Flawless", "Win without being hit once, with at least 8 hits", "minecraft:nether_star", 3),
			new Kind("comeback", "Back from the Dead", "Win after popping 3 more totems than them", "minecraft:totem_of_undying", 2),
			new Kind("pops5", "Totem Rain", "Pop 5 totems of others in 10 seconds", "minecraft:gold_block", 2),
			new Kind("double", "Two for One", "Two enemies die within 3 seconds", "minecraft:skeleton_skull", 2),
			new Kind("sniper", "Eagle Eye", "Kill or pop someone with an arrow from 45 blocks away", "minecraft:spectral_arrow", 2),
			new Kind("pearl", "Delivery from Above", "Win a kill within 2 seconds of landing your pearl", "minecraft:ender_pearl", 2),
			new Kind("allcrit", "Every Single One", "10 hits in one fight, all of them crits", "minecraft:rabbit_foot", 3)};

	public static Kind kind(String id) { for (Kind k : ALL) if (k.id.equals(id)) return k; return ALL[0]; }
	public static String tier(int t) { return t >= 3 ? "Legendary" : t == 2 ? "Epic" : "Rare"; }
	public static int color(int t) { return t >= 3 ? 0xFFFFB02E : t == 2 ? 0xFFC77DFF : 0xFF6FB8FF; }

	static Hit read(JsonObject o) {
		try {
			String id = o.get("id").getAsString(), text = o.get("text").getAsString().replaceAll("[\\p{Cntrl}§]", "");
			for (Kind k : ALL) if (k.id.equals(id)) return new Hit(id, o.get("t").getAsInt(), text.length() > 80 ? text.substring(0, 80) : text);
		} catch (Exception ignored) {}
		return null;
	}

	/** Everything rare in a fight, from the recorder's side. */
	public static List<Hit> find(Fight f) {
		List<Hit> l = new ArrayList<>();
		if (f.who.isEmpty()) return l;
		List<Integer> foes = f.side(Fight.ENEMY);
		// combos
		int n = 0, bestN = 0, bestT = 0;
		int melee = 0, crits = 0, hurt = 0, landed = 0;
		for (Fight.Ev e : f.ev) {
			if (e.k != 'h') continue;
			if (e.a == 0 && e.b != 0) {
				landed++;
				if ((e.flags & Fight.MELEE) != 0) { melee++; if ((e.flags & Fight.CRIT) != 0) crits++; if (++n > bestN) { bestN = n; bestT = e.t; } }
			} else if (e.b == 0 && e.a > 0) { hurt++; n = 0; }
		}
		if (bestN >= 10) l.add(new Hit(bestN >= 15 ? "combo15" : "combo10", bestT, bestN + " hits in a row"));
		if (melee >= 10 && crits == melee) l.add(new Hit("allcrit", bestT, "All " + melee + " hits were crits"));
		// single hits
		int mace = -1; float maceV = 0;
		for (int i = 0; i < f.ev.size(); i++) {
			Fight.Ev e = f.ev.get(i);
			if (e.k != 'h' || e.a != 0 || e.b <= 0) continue;
			if (e.s.equals("minecraft:mace") && e.v > maceV) { maceV = e.v; mace = i; }
			if (e.s.equals("minecraft:mace")) {
				double[] now = f.posAt(0, e.t);
				double top = -1e9;
				for (int t = Math.max(0, e.t - 5000); now != null && t < e.t; t += 100) { double[] p = f.posAt(0, t); if (p != null) top = Math.max(top, p[1]); }
				if (now != null && top - now[1] >= 30) once(l, new Hit("mace20", e.t, "Fell " + Math.round(top - now[1]) + " blocks onto " + f.who.get(e.b).name));
			}
			boolean last = (e.flags & Fight.LETHAL) != 0;
			String who = f.who.get(e.b).name;
			if (last && e.s.equals("minecraft:tnt_minecart")) {
				boolean bow = false;
				for (Fight.Ev q : f.ev) if (q.k == 'a' && q.a == 0 && q.s.contains("crossbow") && q.t <= e.t && q.t > e.t - 4000) bow = true;
				once(l, new Hit(bow ? "xbowcart" : "cart", e.t, bow ? "Crossbow cart on " + who : "TNT cart on " + who));
			}
			if (last && e.s.equals("minecraft:arrow")) {
				double[] a = f.posAt(0, Math.max(0, e.t - 600)), b = f.posAt(e.b, e.t);
				if (a != null && b != null) { double d = Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2])); if (d >= 45) once(l, new Hit("sniper", e.t, who + " from " + Math.round(d) + " blocks")); }
			}
		}
		if (maceV >= 20) l.add(new Hit("mace10", f.ev.get(mace).t, Fight.hearts(maceV) + " in one smash"));
		// deaths and totems of others
		List<Fight.Ev> kills = new ArrayList<>(), pops = new ArrayList<>();
		for (Fight.Ev e : f.ev) {
			if (e.a <= 0 || f.who.get(e.a).side != Fight.ENEMY) continue;
			if (e.k == 'd' && e.b == 0) kills.add(e);
			if (e.k == 'p' && e.b == 0) pops.add(e);
		}
		for (int i = 1; i < kills.size(); i++) if (kills.get(i).t - kills.get(i - 1).t <= 3000 && kills.get(i).a != kills.get(i - 1).a) once(l, new Hit("double", kills.get(i).t, f.who.get(kills.get(i - 1).a).name + " and " + f.who.get(kills.get(i).a).name));
		for (int i = 4; i < pops.size(); i++) if (pops.get(i).t - pops.get(i - 4).t <= 10_000) once(l, new Hit("pops5", pops.get(i).t, "5 totems in " + Math.max(1, Math.round((pops.get(i).t - pops.get(i - 4).t) / 1000f)) + " s"));
		for (Fight.Ev k : kills) for (Fight.Ev e : f.ev) if (e.k == 'h' && e.b == 0 && e.s.equals("minecraft:ender_pearl") && e.t <= k.t && e.t > k.t - 2000) once(l, new Hit("pearl", k.t, "Pearled in and finished " + f.who.get(k.a).name));
		// the whole fight
		if (f.result == Fight.WON) {
			Fight.Fighter me = f.who.get(0);
			int end = kills.isEmpty() ? f.len : kills.get(kills.size() - 1).t;
			if (me.end > 0 && me.end <= 2) l.add(new Hit("lastheart", end, "Won with " + Fight.hearts(me.end)));
			int down = 0;
			for (int i : foes) if (f.who.get(i).died) down++;
			boolean alone = f.side(Fight.ALLY).isEmpty();
			if (alone && down >= 2 && kills.size() >= 2) l.add(new Hit(down >= 3 ? "onevthree" : "onevtwo", end, "1 against " + foes.size()));
			if (hurt == 0 && landed >= 8) l.add(new Hit("flawless", end, landed + " hits, none taken"));
			int theirs = 0;
			for (int i : foes) theirs += f.count('p', i);
			if (f.count('p', 0) >= theirs + 3) l.add(new Hit("comeback", end, "Down " + f.count('p', 0) + " totems to " + theirs));
		}
		return l;
	}

	private static void once(List<Hit> l, Hit h) { for (Hit x : l) if (x.id.equals(h.id)) return; l.add(h); }
}
