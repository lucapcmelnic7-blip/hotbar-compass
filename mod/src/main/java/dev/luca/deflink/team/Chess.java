package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Chess with teammates (through the host) or against a simple bot.
 * Board: index = row*8+col, row 0 = rank 8. Pieces: 1 P, 2 N, 3 B, 4 R, 5 Q, 6 K; white > 0, black < 0.
 */
public final class Chess {
	private Chess() {}

	public static final class Game {
		public final int[] b = new int[64];
		public boolean whiteToMove = true;
		public boolean wK = true, wQ = true, bK = true, bQ = true;
		public int ep = -1;
		public String opponent;      // uuid, or "bot"
		public String opponentName;
		public boolean iAmWhite = true;
		public long whiteMs, blackMs, incMs;
		public long lastTick = System.currentTimeMillis();
		public String result;        // null while playing
		public final List<String> moves = new ArrayList<>();
		public int lastFrom = -1, lastTo = -1;
		public boolean drawOffered;

		Game copy() {
			Game g = new Game();
			System.arraycopy(b, 0, g.b, 0, 64);
			g.whiteToMove = whiteToMove; g.wK = wK; g.wQ = wQ; g.bK = bK; g.bQ = bQ; g.ep = ep;
			return g;
		}
	}

	public static Game game;
	public static int selected = -1;
	/** Incoming invites: uuid -> minutes. */
	public static final java.util.Map<String, Integer> invites = new java.util.LinkedHashMap<>();

	static void setup(Game g) {
		int[] back = {4, 2, 3, 5, 6, 3, 2, 4};
		for (int c = 0; c < 8; c++) {
			g.b[c] = -back[c];
			g.b[8 + c] = -1;
			g.b[48 + c] = 1;
			g.b[56 + c] = back[c];
		}
	}

	public static void newGame(String opponent, String name, boolean white, int minutes) {
		Game g = new Game();
		setup(g);
		g.opponent = opponent;
		g.opponentName = name;
		g.iAmWhite = white;
		g.whiteMs = g.blackMs = minutes * 60_000L;
		g.incMs = 0;
		game = g;
		selected = -1;
	}

	// ------------------------------------------------------------------ rules

	static boolean white(int p) { return p > 0; }

	static int[][] DIRS_N = {{-2, -1}, {-2, 1}, {-1, -2}, {-1, 2}, {1, -2}, {1, 2}, {2, -1}, {2, 1}};
	static int[][] DIRS_B = {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}};
	static int[][] DIRS_R = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
	static int[][] DIRS_K = {{-1, -1}, {-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}, {1, 0}, {1, 1}};

	static boolean attacked(Game g, int sq, boolean byWhite) {
		int r = sq / 8, c = sq % 8;
		int pawnRow = byWhite ? r + 1 : r - 1;
		for (int dc : new int[]{-1, 1}) {
			int cc = c + dc;
			if (pawnRow >= 0 && pawnRow < 8 && cc >= 0 && cc < 8 && g.b[pawnRow * 8 + cc] == (byWhite ? 1 : -1)) return true;
		}
		for (int[] d : DIRS_N) if (at(g, r + d[0], c + d[1]) == (byWhite ? 2 : -2)) return true;
		for (int[] d : DIRS_K) if (at(g, r + d[0], c + d[1]) == (byWhite ? 6 : -6)) return true;
		for (int[] d : DIRS_B) if (slideHits(g, r, c, d, byWhite ? 3 : -3, byWhite ? 5 : -5)) return true;
		for (int[] d : DIRS_R) if (slideHits(g, r, c, d, byWhite ? 4 : -4, byWhite ? 5 : -5)) return true;
		return false;
	}

	static int at(Game g, int r, int c) {
		return r < 0 || r > 7 || c < 0 || c > 7 ? 99 : g.b[r * 8 + c];
	}

	static boolean slideHits(Game g, int r, int c, int[] d, int a, int bq) {
		for (int k = 1; k < 8; k++) {
			int p = at(g, r + d[0] * k, c + d[1] * k);
			if (p == 99) return false;
			if (p != 0) return p == a || p == bq;
		}
		return false;
	}

	/** Pseudo-legal moves encoded as from*64+to. */
	static List<Integer> pseudo(Game g) {
		List<Integer> out = new ArrayList<>();
		boolean w = g.whiteToMove;
		for (int sq = 0; sq < 64; sq++) {
			int p = g.b[sq];
			if (p == 0 || white(p) != w) continue;
			int r = sq / 8, c = sq % 8, t = Math.abs(p);
			switch (t) {
				case 1 -> {
					int dir = w ? -1 : 1;
					int r1 = r + dir;
					if (r1 >= 0 && r1 < 8 && g.b[r1 * 8 + c] == 0) {
						out.add(sq * 64 + r1 * 8 + c);
						int start = w ? 6 : 1;
						int r2 = r + 2 * dir;
						if (r == start && g.b[r2 * 8 + c] == 0) out.add(sq * 64 + r2 * 8 + c);
					}
					for (int dc : new int[]{-1, 1}) {
						int cc = c + dc;
						if (cc < 0 || cc > 7 || r1 < 0 || r1 > 7) continue;
						int tsq = r1 * 8 + cc;
						if ((g.b[tsq] != 0 && white(g.b[tsq]) != w) || tsq == g.ep) out.add(sq * 64 + tsq);
					}
				}
				case 2 -> jump(g, out, sq, r, c, DIRS_N, w);
				case 3 -> slide(g, out, sq, r, c, DIRS_B, w);
				case 4 -> slide(g, out, sq, r, c, DIRS_R, w);
				case 5 -> { slide(g, out, sq, r, c, DIRS_B, w); slide(g, out, sq, r, c, DIRS_R, w); }
				case 6 -> {
					jump(g, out, sq, r, c, DIRS_K, w);
					int home = w ? 60 : 4;
					if (sq == home && !attacked(g, home, !w)) {
						if ((w ? g.wK : g.bK) && g.b[home + 1] == 0 && g.b[home + 2] == 0 && Math.abs(g.b[home + 3]) == 4
								&& !attacked(g, home + 1, !w) && !attacked(g, home + 2, !w)) out.add(sq * 64 + home + 2);
						if ((w ? g.wQ : g.bQ) && g.b[home - 1] == 0 && g.b[home - 2] == 0 && g.b[home - 3] == 0 && Math.abs(g.b[home - 4]) == 4
								&& !attacked(g, home - 1, !w) && !attacked(g, home - 2, !w)) out.add(sq * 64 + home - 2);
					}
				}
				default -> {}
			}
		}
		return out;
	}

	static void jump(Game g, List<Integer> out, int sq, int r, int c, int[][] dirs, boolean w) {
		for (int[] d : dirs) {
			int p = at(g, r + d[0], c + d[1]);
			if (p == 99) continue;
			if (p == 0 || white(p) != w) out.add(sq * 64 + (r + d[0]) * 8 + c + d[1]);
		}
	}

	static void slide(Game g, List<Integer> out, int sq, int r, int c, int[][] dirs, boolean w) {
		for (int[] d : dirs) {
			for (int k = 1; k < 8; k++) {
				int rr = r + d[0] * k, cc = c + d[1] * k;
				int p = at(g, rr, cc);
				if (p == 99) break;
				if (p == 0) { out.add(sq * 64 + rr * 8 + cc); continue; }
				if (white(p) != w) out.add(sq * 64 + rr * 8 + cc);
				break;
			}
		}
	}

	static void apply(Game g, int from, int to) {
		int p = g.b[from];
		int t = Math.abs(p);
		boolean w = p > 0;
		if (t == 1 && to == g.ep) g.b[to + (w ? 8 : -8)] = 0;
		g.ep = (t == 1 && Math.abs(to - from) == 16) ? (from + to) / 2 : -1;
		if (t == 6 && Math.abs(to - from) == 2) {
			if (to > from) { g.b[to - 1] = g.b[to + 1]; g.b[to + 1] = 0; }
			else { g.b[to + 1] = g.b[to - 2]; g.b[to - 2] = 0; }
		}
		g.b[to] = p;
		g.b[from] = 0;
		if (t == 1 && (to / 8 == 0 || to / 8 == 7)) g.b[to] = w ? 5 : -5;
		if (t == 6) { if (w) { g.wK = g.wQ = false; } else { g.bK = g.bQ = false; } }
		if (from == 63 || to == 63) g.wK = false;
		if (from == 56 || to == 56) g.wQ = false;
		if (from == 7 || to == 7) g.bK = false;
		if (from == 0 || to == 0) g.bQ = false;
		g.whiteToMove = !g.whiteToMove;
	}

	static int king(Game g, boolean w) {
		for (int i = 0; i < 64; i++) if (g.b[i] == (w ? 6 : -6)) return i;
		return -1;
	}

	public static List<Integer> legal(Game g) {
		List<Integer> out = new ArrayList<>();
		for (int mv : pseudo(g)) {
			Game c = g.copy();
			apply(c, mv / 64, mv % 64);
			int k = king(c, g.whiteToMove);
			if (k >= 0 && !attacked(c, k, !g.whiteToMove)) out.add(mv);
		}
		return out;
	}

	static String notation(Game before, int from, int to) {
		String files = "abcdefgh";
		int p = Math.abs(before.b[from]);
		String piece = " NBRQK".substring(p, p + 1).trim();
		if (p == 6 && Math.abs(to - from) == 2) return to > from ? "O-O" : "O-O-O";
		boolean cap = before.b[to] != 0 || (p == 1 && to == before.ep);
		String s = piece + (p == 1 && cap ? files.charAt(from % 8) + "" : "") + (cap ? "x" : "") + files.charAt(to % 8) + (8 - to / 8);
		return s;
	}

	// ------------------------------------------------------------------ playing

	public static boolean myTurn() {
		return game != null && game.result == null && game.whiteToMove == game.iAmWhite;
	}

	/** A square was clicked (board coords as we see them). */
	public static void click(int sq) {
		if (!myTurn()) return;
		Game g = game;
		if (selected >= 0) {
			int mv = selected * 64 + sq;
			if (legal(g).contains(mv)) {
				move(selected, sq, true);
				selected = -1;
				return;
			}
		}
		selected = g.b[sq] != 0 && white(g.b[sq]) == g.iAmWhite ? sq : -1;
	}

	static void move(int from, int to, boolean mine) {
		Game g = game;
		tickClock();
		String san = notation(g, from, to);
		boolean wasWhite = g.whiteToMove;
		apply(g, from, to);
		if (wasWhite) g.whiteMs += g.incMs; else g.blackMs += g.incMs;
		g.moves.add(san);
		g.lastFrom = from;
		g.lastTo = to;
		g.drawOffered = false;
		List<Integer> next = legal(g);
		if (next.isEmpty()) {
			int k = king(g, g.whiteToMove);
			g.result = attacked(g, k, !g.whiteToMove) ? (wasWhite ? "White wins by checkmate" : "Black wins by checkmate") : "Draw by stalemate";
		}
		if (mine && !"bot".equals(g.opponent)) {
			JsonObject m = Wire.msg("chess");
			m.addProperty("to", g.opponent);
			m.addProperty("op", "move");
			m.addProperty("from", from);
			m.addProperty("sq", to);
			TeamClient.get().send(m);
		}
	}

	public static void tickClock() {
		Game g = game;
		if (g == null || g.result != null) return;
		long now = System.currentTimeMillis();
		long dt = now - g.lastTick;
		g.lastTick = now;
		if (g.moves.isEmpty()) return;
		if (g.whiteToMove) g.whiteMs -= dt; else g.blackMs -= dt;
		if (g.whiteMs <= 0) { g.whiteMs = 0; g.result = "Black wins on time"; }
		if (g.blackMs <= 0) { g.blackMs = 0; g.result = "White wins on time"; }
		if (g.result == null && "bot".equals(g.opponent) && g.whiteToMove != g.iAmWhite && now - botWait > 600) botMove();
	}

	private static long botWait;
	private static final Random RND = new Random();

	static void botMove() {
		Game g = game;
		List<Integer> moves = legal(g);
		if (moves.isEmpty()) return;
		int best = moves.get(0);
		int bestScore = Integer.MIN_VALUE;
		java.util.Collections.shuffle(moves, RND);
		for (int mv : moves) {
			Game c = g.copy();
			apply(c, mv / 64, mv % 64);
			int score = -search(c, 1);
			if (score > bestScore) { bestScore = score; best = mv; }
		}
		move(best / 64, best % 64, false);
	}

	static final int[] VAL = {0, 100, 300, 320, 500, 900, 0};

	static int search(Game g, int depth) {
		List<Integer> moves = legal(g);
		if (moves.isEmpty()) {
			int k = king(g, g.whiteToMove);
			return attacked(g, k, !g.whiteToMove) ? -100000 : 0;
		}
		if (depth == 0) return eval(g) + moves.size();
		int best = Integer.MIN_VALUE;
		for (int mv : moves) {
			Game c = g.copy();
			apply(c, mv / 64, mv % 64);
			best = Math.max(best, -search(c, depth - 1));
		}
		return best;
	}

	static int eval(Game g) {
		int s = 0;
		for (int i = 0; i < 64; i++) {
			int p = g.b[i];
			if (p == 0) continue;
			int v = VAL[Math.abs(p)];
			int center = 3 - Math.max(Math.abs(3 - i % 8), Math.abs(3 - i / 8));
			v += (Math.abs(p) == 2 || Math.abs(p) == 3 || Math.abs(p) == 1) ? center * 6 : 0;
			s += p > 0 ? v : -v;
		}
		return g.whiteToMove ? s : -s;
	}

	// ------------------------------------------------------------------ messages

	public static void invite(String uuid, int minutes) {
		JsonObject m = Wire.msg("chess");
		m.addProperty("to", uuid);
		m.addProperty("op", "invite");
		m.addProperty("min", minutes);
		TeamClient.get().send(m);
		TeamStore.get().notice("Chess invite sent to " + TeamStore.get().nameOf(uuid));
	}

	public static void accept(String uuid) {
		int min = invites.getOrDefault(uuid, 5);
		invites.remove(uuid);
		JsonObject m = Wire.msg("chess");
		m.addProperty("to", uuid);
		m.addProperty("op", "accept");
		m.addProperty("min", min);
		TeamClient.get().send(m);
		newGame(uuid, TeamStore.get().nameOf(uuid), false, min); // inviter plays white
	}

	public static void resign() {
		if (game == null || game.result != null) return;
		game.result = (game.iAmWhite ? "Black" : "White") + " wins (resigned)";
		send("resign");
	}

	public static void offerDraw() {
		if (game == null || game.result != null) return;
		if (game.drawOffered) { game.result = "Draw agreed"; send("draw_accept"); }
		else send("draw");
	}

	static void send(String op) {
		if (game == null || "bot".equals(game.opponent)) {
			if (game != null && op.equals("draw")) game.result = "Draw agreed";
			return;
		}
		JsonObject m = Wire.msg("chess");
		m.addProperty("to", game.opponent);
		m.addProperty("op", op);
		TeamClient.get().send(m);
	}

	static void receive(JsonObject m) {
		String from = Wire.str(m, "from", "");
		String op = Wire.str(m, "op", "");
		TeamStore ts = TeamStore.get();
		switch (op) {
			case "invite" -> {
				invites.put(from, Wire.num(m, "min", 5));
				ts.toast(ts.nameOf(from) + " wants to play chess", "Open Deflink > Chess", "minecraft:clock", 0xFFE89868, null);
			}
			case "accept" -> {
				newGame(from, ts.nameOf(from), true, Wire.num(m, "min", 5));
				ts.notice("Chess started. You are white.");
			}
			case "move" -> {
				if (game != null && from.equals(game.opponent) && game.result == null) move(Wire.num(m, "from", 0), Wire.num(m, "sq", 0), false);
			}
			case "resign" -> { if (game != null && from.equals(game.opponent)) game.result = (game.iAmWhite ? "White" : "Black") + " wins (resigned)"; }
			case "draw" -> { if (game != null && from.equals(game.opponent)) { game.drawOffered = true; ts.notice(ts.nameOf(from) + " offers a draw"); } }
			case "draw_accept" -> { if (game != null && from.equals(game.opponent)) game.result = "Draw agreed"; }
			default -> {}
		}
	}
}
