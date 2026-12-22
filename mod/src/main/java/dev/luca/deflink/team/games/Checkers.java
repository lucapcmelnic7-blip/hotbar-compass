package dev.luca.deflink.team.games;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Checkers on 8x8: men move diagonally forward, kings any diagonal (one step), you have to capture if you can, and
 * keep capturing with the same piece. Seat 0 (light) starts at the bottom. Board: 1/2 = seat 0 man/king, -1/-2 = seat 1.
 */
public final class Checkers extends Engine {
	private int[] b = new int[64];
	private int chain = -1;           // piece that has to go on capturing
	private int from = -1, to = -1;   // last step
	private int quiet;                // moves without a capture or a man moving

	@Override public String kind() { return "checkers"; }
	@Override public int min() { return 2; }
	@Override public int max() { return 2; }

	@Override
	public void start(int players) {
		super.start(players);
		for (int i = 0; i < 64; i++) {
			int r = i / 8, c = i % 8;
			b[i] = (r + c) % 2 == 0 ? 0 : r < 3 ? -1 : r > 4 ? 1 : 0;
		}
		turn = 0;
	}

	private static int side(int p) { return Integer.signum(p); }

	/** Steps {from, to} for the side (1 or -1). Captures only, if there are any. */
	static List<int[]> moves(int[] b, int side, int chain) {
		List<int[]> steps = new ArrayList<>(), takes = new ArrayList<>();
		for (int i = 0; i < 64; i++) {
			if (side(b[i]) != side || chain >= 0 && i != chain) continue;
			boolean king = Math.abs(b[i]) == 2;
			int r = i / 8, c = i % 8;
			for (int dr = -1; dr <= 1; dr += 2) {
				if (!king && dr != -side) continue; // seat 0 moves up (towards row 0)
				for (int dc = -1; dc <= 1; dc += 2) {
					int r1 = r + dr, c1 = c + dc, r2 = r + 2 * dr, c2 = c + 2 * dc;
					if (r1 < 0 || r1 > 7 || c1 < 0 || c1 > 7) continue;
					int m = b[r1 * 8 + c1];
					if (m == 0) { if (chain < 0) steps.add(new int[]{i, r1 * 8 + c1}); }
					else if (side(m) == -side && r2 >= 0 && r2 < 8 && c2 >= 0 && c2 < 8 && b[r2 * 8 + c2] == 0) takes.add(new int[]{i, r2 * 8 + c2});
				}
			}
		}
		return takes.isEmpty() ? steps : takes;
	}

	/** Makes a step; returns true if it was a capture and the piece can go on (it didn't just become a king). */
	private static boolean apply(int[] b, int f, int t) {
		int p = b[f];
		b[f] = 0;
		boolean take = Math.abs(f / 8 - t / 8) == 2;
		if (take) b[(f / 8 + t / 8) / 2 * 8 + (f % 8 + t % 8) / 2] = 0;
		boolean crown = Math.abs(p) == 1 && t / 8 == (p > 0 ? 0 : 7);
		b[t] = crown ? p * 2 : p;
		if (!take || crown) return false;
		List<int[]> more = moves(b, side(p), t);
		return !more.isEmpty() && Math.abs(more.get(0)[0] / 8 - more.get(0)[1] / 8) == 2;
	}

	@Override
	public boolean act(int seat, JsonObject a) {
		if (result != null || seat != turn) return false;
		int f = num(a, "f", -1), t = num(a, "t", -1), side = seat == 0 ? 1 : -1;
		boolean ok = false;
		for (int[] m : moves(b, side, chain)) if (m[0] == f && m[1] == t) ok = true;
		if (!ok) return false;
		boolean man = Math.abs(b[f]) == 1, take = Math.abs(f / 8 - t / 8) == 2;
		boolean again = apply(b, f, t);
		from = f; to = t;
		quiet = man || take ? 0 : quiet + 1;
		if (again) { chain = t; return true; }
		chain = -1;
		turn = 1 - seat;
		if (moves(b, -side, -1).isEmpty()) end(seat, "won");
		else if (quiet >= 80) { result = "Draw (nothing happens any more)"; winner = -2; turn = -1; }
		return true;
	}

	private void end(int win, String how) { winner = win; result = how; turn = -1; }

	@Override public void left(int seat) { if (result == null) end(1 - seat, "won, the other one left"); }

	@Override
	public JsonObject view(int seat) {
		JsonObject o = new JsonObject();
		o.add("b", arr(b));
		o.addProperty("ch", chain);
		o.addProperty("lf", from);
		o.addProperty("lt", to);
		return o;
	}

	/** Legal steps from a view, for showing them. */
	public static List<int[]> legal(JsonObject view, int seat) {
		int[] b = ints(view, "b");
		return b.length != 64 ? List.of() : moves(b, seat == 0 ? 1 : -1, num(view, "ch", -1));
	}

	@Override
	public JsonObject bot(int seat, java.util.Random r) {
		if (seat != turn) return null;
		int side = seat == 0 ? 1 : -1, best = Integer.MIN_VALUE;
		int[] pick = null;
		for (int[] m : moves(b, side, chain)) {
			int[] c = b.clone();
			boolean again = apply(c, m[0], m[1]);
			int s = again ? search(c, side, m[1], 5, -100000, 100000) : -search(c, -side, -1, 5, -100000, 100000);
			s = s * 8 + r.nextInt(12);
			if (s > best) { best = s; pick = m; }
		}
		if (pick == null) return null;
		JsonObject o = new JsonObject();
		o.addProperty("f", pick[0]);
		o.addProperty("t", pick[1]);
		return o;
	}

	private static int search(int[] b, int side, int chain, int depth, int alpha, int beta) {
		List<int[]> ms = moves(b, side, chain);
		if (ms.isEmpty()) return -1000 - depth;
		if (depth <= 0 && Math.abs(ms.get(0)[0] / 8 - ms.get(0)[1] / 8) != 2) {
			int s = 0;
			for (int i = 0; i < 64; i++) if (b[i] != 0) s += side(b[i]) * (Math.abs(b[i]) == 2 ? 28 : 10 + (b[i] > 0 ? 7 - i / 8 : i / 8) / 2);
			return s * side;
		}
		for (int[] m : ms) {
			int[] c = b.clone();
			boolean again = apply(c, m[0], m[1]);
			int s = again ? search(c, side, m[1], depth - 1, alpha, beta) : -search(c, -side, -1, depth - 1, -beta, -alpha);
			if (s > alpha) alpha = s;
			if (alpha >= beta) break;
		}
		return alpha;
	}
}
