package dev.luca.deflink.team.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Battleship on 10x10 with ships of 5, 4, 3, 3 and 2. A hit lets you shoot again. */
public final class Battleship extends Engine {
	public static final int[] SHIPS = {5, 4, 3, 3, 2};
	public static final String[] NAMES = {"Carrier", "Battleship", "Cruiser", "Submarine", "Destroyer"};

	private final int[][] sea = new int[2][100];   // 0 water, 1..5 ship
	private final int[][] shot = new int[2][100];  // shots fired AT this sea: 0 none, 1 miss, 2 hit, 3 sunk
	private final boolean[] ready = new boolean[2];
	private int last = -1, lastSea = -1;

	@Override public String kind() { return "battleship"; }
	@Override public int min() { return 2; }
	@Override public int max() { return 2; }

	/** Ships as {x, y, down?1:0} x5 -> sea, or null if they don't fit. */
	static int[] place(int[] s) {
		if (s.length != 15) return null;
		int[] g = new int[100];
		for (int k = 0; k < 5; k++) for (int i = 0; i < SHIPS[k]; i++) {
			int x = s[k * 3] + (s[k * 3 + 2] == 1 ? 0 : i), y = s[k * 3 + 1] + (s[k * 3 + 2] == 1 ? i : 0);
			if (x < 0 || y < 0 || x > 9 || y > 9 || g[y * 10 + x] != 0) return null;
			g[y * 10 + x] = k + 1;
		}
		return g;
	}

	public static boolean fits(int[] ships) { return place(ships) != null; }

	public static int[] random(Random r) {
		while (true) {
			int[] s = new int[15];
			for (int k = 0; k < 5; k++) { s[k * 3 + 2] = r.nextInt(2); s[k * 3] = r.nextInt(10); s[k * 3 + 1] = r.nextInt(10); }
			if (fits(s)) return s;
		}
	}

	@Override
	public boolean act(int seat, JsonObject a) {
		if (result != null || seat < 0 || seat > 1) return false;
		if (!ready[seat]) {
			int[] g = place(ints(a, "ships"));
			if (g == null) return false;
			sea[seat] = g;
			ready[seat] = true;
			if (ready[0] && ready[1]) turn = 0;
			return true;
		}
		if (seat != turn) return false;
		int at = num(a, "at", -1), foe = 1 - seat;
		if (at < 0 || at > 99 || shot[foe][at] != 0) return false;
		last = at;
		lastSea = foe;
		int ship = sea[foe][at];
		if (ship == 0) { shot[foe][at] = 1; turn = foe; return true; }
		shot[foe][at] = 2;
		boolean down = true, all = true;
		for (int i = 0; i < 100; i++) {
			if (sea[foe][i] == ship && shot[foe][i] < 2) down = false;
			if (sea[foe][i] != 0 && shot[foe][i] < 2) all = false;
		}
		if (down) for (int i = 0; i < 100; i++) if (sea[foe][i] == ship) shot[foe][i] = 3;
		if (all) { winner = seat; result = "won, every ship is sunk"; turn = -1; }
		return true;
	}

	@Override public void left(int seat) { if (result == null) { winner = 1 - seat; result = "won, the other one left"; turn = -1; } }

	@Override
	public JsonObject view(int seat) {
		JsonObject o = new JsonObject();
		JsonArray seas = new JsonArray();
		for (int s = 0; s < 2; s++) {
			int[] v = new int[100];
			// your own ships, sunk ones, and everything once it's over; people watching only see the shots
			for (int i = 0; i < 100; i++) v[i] = shot[s][i] * 10 + (s == seat || shot[s][i] == 3 || result != null ? sea[s][i] : 0);
			seas.add(arr(v));
		}
		o.add("sea", seas);
		o.addProperty("r0", ready[0]);
		o.addProperty("r1", ready[1]);
		o.addProperty("last", last);
		o.addProperty("ls", lastSea);
		return o;
	}

	@Override
	public JsonObject bot(int seat, Random r) {
		JsonObject o = new JsonObject();
		if (!ready[seat]) { o.add("ships", arr(random(r))); return o; }
		if (turn != seat) return null;
		int[] s = shot[1 - seat];
		List<Integer> good = new ArrayList<>(), ok = new ArrayList<>(), any = new ArrayList<>();
		for (int i = 0; i < 100; i++) {
			if (s[i] != 0) continue;
			any.add(i);
			if ((i / 10 + i % 10) % 2 == 0) ok.add(i);
			// next to a hit that isn't sunk; in line with two hits is best
			for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int x = i % 10 + d[0], y = i / 10 + d[1];
				if (x < 0 || y < 0 || x > 9 || y > 9 || s[y * 10 + x] != 2) continue;
				good.add(i);
				int x2 = x + d[0], y2 = y + d[1];
				if (x2 >= 0 && y2 >= 0 && x2 < 10 && y2 < 10 && s[y2 * 10 + x2] == 2) for (int k = 0; k < 6; k++) good.add(i);
			}
		}
		List<Integer> l = !good.isEmpty() ? good : !ok.isEmpty() ? ok : any;
		if (l.isEmpty()) return null;
		o.addProperty("at", l.get(r.nextInt(l.size())));
		return o;
	}
}
