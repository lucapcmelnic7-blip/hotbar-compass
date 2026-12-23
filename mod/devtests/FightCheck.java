package dev.luca.deflink.pvp;

import java.util.Arrays;

/** The recap's numbers on a small made-up fight, and broken files. */
public class FightCheck {
	static int fails;
	static void ok(boolean b, String what) { System.out.println((b ? "PASS " : "FAIL ") + what); if (!b) fails++; }

	static Fight.Ev e(Fight f, int t, char k, int a, int b, float v, String s, int fl) { Fight.Ev x = new Fight.Ev(); x.t = t; x.k = k; x.a = a; x.b = b; x.v = v; x.s = s; x.flags = fl; x.reach = 250; f.ev.add(x); return x; }
	static void who(Fight f, String n, int side, boolean hp) { Fight.Fighter w = new Fight.Fighter(); w.name = n; w.uuid = n; w.side = side; w.hp = hp; f.who.add(w); }

	static boolean has(Fight f, String id) { return Highlights.find(f).stream().anyMatch(h -> h.id().equals(id)); }

	static void highlights() {
		Fight f = new Fight();
		f.len = 40000; f.result = Fight.WON;
		who(f, "Me", 0, true); who(f, "A", 2, true); who(f, "B", 2, true); who(f, "C", 2, true);
		f.who.get(0).end = 12;
		String sw = "minecraft:iron_sword";
		for (int i = 0; i < 9; i++) e(f, 1000 + i * 600, 'h', 0, 1, 2, sw, Fight.MELEE);
		ok(!has(f, "combo10") && !has(f, "lastheart") && !has(f, "onevtwo"), "an ordinary win has no combo highlight");
		ok(has(f, "flawless"), "never hit: flawless");
		e(f, 7000, 'h', 0, 1, 2, sw, Fight.MELEE);
		ok(has(f, "combo10"), "ten in a row");
		e(f, 7100, 'h', 1, 0, 2, sw, Fight.MELEE);
		ok(!has(f, "flawless"), "not flawless any more");
		e(f, 9000, 'h', 0, 1, 9, "minecraft:tnt_minecart", Fight.LETHAL);
		ok(has(f, "cart") && !has(f, "xbowcart"), "a cart without a crossbow is the smaller one");
		e(f, 8000, 'a', 0, -1, -1, "minecraft:crossbow", 0);
		ok(has(f, "xbowcart") && !has(f, "cart"), "crossbow cart");
		for (int i = 1; i <= 3; i++) { f.who.get(i).died = true; e(f, 20000 + i * 5000, 'd', i, 0, -1, "", 0); }
		ok(has(f, "onevthree") && !has(f, "double"), "one against three");
		f.who.get(0).end = 1.5f;
		ok(has(f, "lastheart"), "won on the last heart");
		e(f, 26000, 'h', 0, 1, 24, "minecraft:mace", Fight.MELEE);
		ok(has(f, "mace10") && !has(f, "mace20"), "hammer time");
		// a scene and things survive saving
		f.id = "00000000000000ab";
		Fight.Scene s = new Fight.Scene(); s.w = 4; s.h = 3; s.d = 5; s.x = -7; s.y = 60; s.z = 9; s.palette.add("minecraft:stone"); s.cells = new short[60]; s.cells[7] = 2; s.cells[8] = 1; s.changes.add(new int[]{500, 7, 2, 1});
		f.scene = s; f.held.add("minecraft:bow*");
		Fight.Thing t = new Fight.Thing(); t.type = "arrow"; t.end = 900; t.path.add(new int[]{100, 1, 2, 3}); t.path.add(new int[]{200, 4, 5, 6}); f.things.add(t);
		f.best.addAll(Highlights.find(f));
		f.stride = 8; f.frames.add(new int[]{0, 80, 10, 640, -30, 350, 10, 2, 1}); f.frames.add(new int[]{100, 80, 10, 640, -30, 10, 20, 0, 1});
		Fight g = Fight.load(f.save());
		ok(g != null && Arrays.equals(g.scene.cells, s.cells) && g.scene.palette.equals(s.palette) && Arrays.equals(g.scene.changes.get(0), s.changes.get(0)) && g.scene.index(-7, 61, 10) == 24, "the 3D scene is read back");
		ok(g.things.size() == 1 && Arrays.equals(g.things.get(0).path.get(1), t.path.get(1)) && g.held.equals(f.held) && g.best.equals(f.best), "arrows, items and highlights too");
		ok(Math.abs(((g.poseAt(0, 50)[0] % 360) + 360) % 360 - 0) < 0.01 && g.swingAt(0, 50) > 0, "turning past north takes the short way");
	}

	public static void main(String[] args) throws Exception {
		highlights();
		Fight f = new Fight();
		f.stride = 4;
		f.id = "00000000000000aa"; f.len = 30000; f.result = Fight.LOST; f.start = 5;
		who(f, "Me", 0, true); who(f, "Mira", 1, true); who(f, "Rival", 2, true); who(f, "Ghost", 2, false);
		String sw = "minecraft:iron_sword";
		for (int i = 0; i < 4; i++) e(f, 1000 + i * 600, 'h', 0, 2, 4, sw, Fight.MELEE | (i == 0 ? Fight.CRIT : 0));
		e(f, 4000, 'h', 2, 0, 3, sw, Fight.MELEE);
		e(f, 5000, 'h', 0, 2, 2, sw, Fight.MELEE);
		e(f, 6000, 'h', -1, 0, 5, "fall", 0);
		e(f, 7000, 'h', 0, 0, 6, "minecraft:end_crystal", 0); // my own crystal
		e(f, 8000, 'h', 1, 2, 7, sw, Fight.MELEE);
		e(f, 9000, 'h', 3, 0, 1, "minecraft:arrow", 0);
		e(f, 9500, 'h', 0, 3, -1, sw, Fight.MELEE);
		e(f, 28000, 'h', 2, 0, 15, "minecraft:end_crystal", 0);
		e(f, 28100, 'd', 0, 2, -1, "", 0);
		f.who.get(0).died = true; f.who.get(2).end = 5;
		f.self.put("totems", 2);
		ok(f.damage(0, -2) == 18, "I dealt 18, my own crystal isn't counted: " + f.damage(0, -2));
		ok(f.damage(-1, 0) == 30, "and lost 30: " + f.damage(-1, 0));
		ok(f.damage(-3, 2) == 25, "together with Mira 25: " + f.damage(-3, 2));
		ok(f.hits(0, -2) == 6 && f.hits(0, 3) == 1, "hits on someone whose health is hidden count");
		ok(f.combo(0) == 4 && f.crits(0) == 1, "combo ends when I'm hit: " + f.combo(0));
		ok(f.mainEnemy() == 2 && f.title().equals("Lost to Rival and Ghost"), f.title());
		ok(f.causes(-1, 0).get(0).getKey().equals("minecraft:end_crystal") && f.causes(-1, 0).get(0).getValue()[0] == 21, "crystals did most");
		var in = f.insights();
		ok(!in.isEmpty() && in.get(0).text().startsWith("You died with 2 totems"), in.isEmpty() ? "no insights" : in.get(0).text());
		ok(in.stream().anyMatch(i -> i.text().contains("Rival was left with 2.5 hearts")), "says how close it was");
		ok(f.turning() != null && Math.abs(f.turning()[1]) == 15, "turning point " + Arrays.toString(f.turning()));
		f.stride = 8; f.frames.add(new int[]{0, 80, 10, 640, -30}); f.frames.add(new int[]{200, 76, 20, 640, -30, 40, 5, 6, 7}); f.frames.add(new int[]{400, -1, 1, Integer.MIN_VALUE, 3, 40, 5, 6, 7}); f.frames.add(new int[]{600, 70, 1000, 640, 3, 40, 5, 6, 7});
		ok(f.hpAt(0, 250) == 19 && f.hpAt(1, 100) == -1 && f.posAt(1, 100) == null && f.posAt(0, 450) == null, "samples with gaps");
		ok(Math.abs(f.posAt(0, 100)[0] - 1.5) < 1e-6, "glides between samples");
		f.map = new byte[16]; f.mapN = 4; f.map[3] = -7;
		byte[] d = f.save();
		Fight g = Fight.load(d);
		boolean same = g != null && g.ev.size() == f.ev.size() && g.frames.size() == 4 && g.who.size() == 4 && Arrays.equals(g.map, f.map) && g.toString().equals(f.toString());
		if (same) for (int i = 0; i < 4; i++) same &= Arrays.equals(g.frames.get(i), f.frames.get(i));
		ok(same, "read back exactly");
		ok(f.summary().toString().length() < 4000, "the summary is small: " + f.summary().toString().length());
		boolean fine = true;
		java.util.Random r = new java.util.Random(3);
		for (int i = 0; i < 400; i++) { byte[] b = d.clone(); b[r.nextInt(b.length)] ^= (byte) (1 << r.nextInt(8)); try { Fight.load(b); } catch (Throwable t) { fine = false; } }
		ok(fine && Fight.load(new byte[0]) == null, "damaged files are refused quietly");
		System.out.println(fails == 0 ? "ALL PASSED" : "FAILURES: " + fails);
		System.exit(fails == 0 ? 0 : 1);
	}
}
