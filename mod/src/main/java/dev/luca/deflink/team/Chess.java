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
		/** How often each position happened (for draw by repetition). */
		public final java.util.Map<String, Integer> seen = new java.util.HashMap<>();
		/** When the last move was made, for the little slide animation. */
		public long lastMoveAt;
		/** Bot strength (elo) when playing the bot. */
		public int botElo = 1200;
		/** Every position so far (for reviewing with the arrow keys). Index 0 = start. */
		public final List<Game> history = new ArrayList<>();
		/** A move queued while waiting for the opponent (premove), -1 = none. */
		public int preFrom = -1, preTo = -1;

		Game copy() {
			Game g = new Game();
			System.arraycopy(b, 0, g.b, 0, 64);
			g.whiteToMove = whiteToMove; g.wK = wK; g.wQ = wQ; g.bK = bK; g.bQ = bQ; g.ep = ep;
			g.lastFrom = lastFrom; g.lastTo = lastTo;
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
		g.history.add(g.copy());
		game = g;
		selected = -1;
		promoMove = -1;
		viewPly = -1;
		botThinking = false;
	}

	/** Bot levels: elo, name, item shown on the button. */
	public static final Object[][] BOTS = {
			{400, "Chicken", "minecraft:egg"}, {800, "Zombie", "minecraft:rotten_flesh"}, {1200, "Villager", "minecraft:emerald"},
			{1600, "Pillager", "minecraft:crossbow"}, {2000, "Warden", "minecraft:sculk_shrieker"}};

	public static void newBot(int elo, String name, int minutes) {
		newGame("bot", name + " (" + elo + ")", RND.nextBoolean(), minutes);
		game.botElo = elo;
	}

	/** -1 = live board; otherwise the move number being reviewed. */
	public static int viewPly = -1;

	/** The position to draw: live, or the one being reviewed. */
	public static Game shown() {
		Game g = game;
		if (g == null || viewPly < 0 || viewPly >= g.history.size()) return g;
		return g.history.get(viewPly);
	}

	/** Arrow keys: step back/forward through the game. */
	public static void review(int step) {
		Game g = game;
		if (g == null || g.history.isEmpty()) return;
		int last = g.history.size() - 1;
		int cur = viewPly < 0 ? last : viewPly;
		cur = Math.max(0, Math.min(last, cur + step));
		viewPly = cur == last ? -1 : cur;
		if (step == Integer.MIN_VALUE / 2) viewPly = 0;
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

	static void apply(Game g, int from, int to) { apply(g, from, to, 5); }

	static void apply(Game g, int from, int to, int promo) {
		if (promo < 2 || promo > 5) promo = 5;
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
		if (t == 1 && (to / 8 == 0 || to / 8 == 7)) g.b[to] = w ? promo : -promo;
		if (t == 6) { if (w) { g.wK = g.wQ = false; } else { g.bK = g.bQ = false; } }
		if (from == 63 || to == 63) g.wK = false;
		if (from == 56 || to == 56) g.wQ = false;
		if (from == 7 || to == 7) g.bK = false;
		if (from == 0 || to == 0) g.bQ = false;
		g.whiteToMove = !g.whiteToMove;
	}

	/** The square of the king that is in check right now, or -1. */
	public static int kingInCheck(Game g) {
		int k = king(g, g.whiteToMove);
		return k >= 0 && attacked(g, k, !g.whiteToMove) ? k : -1;
	}

	/** Only kings, or a king with one bishop/knight: nobody can win. */
	static boolean insufficient(Game g) {
		int minors = 0;
		for (int p : g.b) {
			int t = Math.abs(p);
			if (t == 1 || t == 4 || t == 5) return false;
			if (t == 2 || t == 3) minors++;
		}
		return minors <= 1;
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

	static String notation(Game before, int from, int to, int promo) {
		String s = notation(before, from, to);
		if (Math.abs(before.b[from]) == 1 && (to / 8 == 0 || to / 8 == 7)) s += "=" + "??NBRQ".charAt(Math.max(2, Math.min(5, promo)));
		return s;
	}

	static String notation(Game before, int from, int to) {
		String files = "abcdefgh";
		int p = Math.abs(before.b[from]);
		String piece = new String[]{"", "", "N", "B", "R", "Q", "K"}[p];
		if (p == 6 && Math.abs(to - from) == 2) return to > from ? "O-O" : "O-O-O";
		boolean cap = before.b[to] != 0 || (p == 1 && to == before.ep);
		String s = piece + (p == 1 && cap ? files.charAt(from % 8) + "" : "") + (cap ? "x" : "") + files.charAt(to % 8) + (8 - to / 8);
		return s;
	}

	// ------------------------------------------------------------------ playing

	/** Invites we sent and are waiting on (uuid -> minutes). */
	public static final java.util.Map<String, Integer> sentInvites = new java.util.LinkedHashMap<>();

	public static boolean myTurn() {
		return game != null && game.result == null && game.whiteToMove == game.iAmWhite;
	}

	/** A square was clicked (board coords as we see them). */
	public static void click(int sq) {
		Game g = game;
		if (g == null || g.result != null) return;
		if (viewPly >= 0) { viewPly = -1; return; } // clicking while reviewing goes back to the live game
		if (!myTurn()) {
			// premove: pick one of your pieces, then where it should go once it's your turn
			if (selected >= 0 && sq != selected && g.b[selected] != 0 && white(g.b[selected]) == g.iAmWhite) {
				g.preFrom = selected;
				g.preTo = sq;
				selected = -1;
				return;
			}
			g.preFrom = g.preTo = -1;
			selected = g.b[sq] != 0 && white(g.b[sq]) == g.iAmWhite ? sq : -1;
			return;
		}
		if (selected >= 0) {
			int mv = selected * 64 + sq;
			if (legal(g).contains(mv)) {
				if (Math.abs(g.b[selected]) == 1 && (sq / 8 == 0 || sq / 8 == 7)) {
					promoMove = mv; // ask which piece first
					return;
				}
				move(selected, sq, true);
				botWait = System.currentTimeMillis();
				selected = -1;
				return;
			}
		}
		selected = g.b[sq] != 0 && white(g.b[sq]) == g.iAmWhite ? sq : -1;
	}

	/** A pawn move waiting for "promote to what?" (from * 64 + to), or -1. */
	public static int promoMove = -1;

	/** The player picked a piece for the waiting pawn: 2 knight, 3 bishop, 4 rook, 5 queen. */
	public static void promote(int piece) {
		int mv = promoMove;
		promoMove = -1;
		Game g = game;
		if (mv < 0 || g == null || g.result != null || !myTurn()) return;
		move(mv / 64, mv % 64, true, piece);
		botWait = System.currentTimeMillis();
		selected = -1;
	}

	public static void cancelPromotion() { promoMove = -1; selected = -1; }

	/** Drop the queued premove. */
	public static void cancelPremove() {
		Game g = game;
		if (g != null) g.preFrom = g.preTo = -1;
		selected = -1;
	}

	static void move(int from, int to, boolean mine) { move(from, to, mine, 5); }

	static void move(int from, int to, boolean mine, int promo) {
		promoMove = -1;
		Game g = game;
		if (g == null || g.result != null) return;
		if (from < 0 || from > 63 || to < 0 || to > 63 || !legal(g).contains(from * 64 + to)) return; // never trust a bad move
		updateClock();
		if (g.result != null) return; // flag fell first
		String san = notation(g, from, to, promo);
		boolean wasWhite = g.whiteToMove;
		apply(g, from, to, promo);
		if (wasWhite) g.whiteMs += g.incMs; else g.blackMs += g.incMs;
		g.lastFrom = from;
		g.lastTo = to;
		g.lastMoveAt = System.currentTimeMillis();
		g.drawOffered = false;
		List<Integer> next = legal(g);
		boolean check = attacked(g, king(g, g.whiteToMove), !g.whiteToMove);
		if (next.isEmpty()) {
			g.result = check ? (wasWhite ? "White wins by checkmate" : "Black wins by checkmate") : "Draw by stalemate";
			san += check ? "#" : "";
		} else if (check) {
			san += "+";
		}
		g.moves.add(san);
		g.history.add(g.copy());
		if (g.result == null && insufficient(g)) g.result = "Draw (not enough pieces to mate)";
		if (g.result == null) {
			String key = java.util.Arrays.toString(g.b) + g.whiteToMove + g.wK + g.wQ + g.bK + g.bQ + g.ep;
			if (g.seen.merge(key, 1, Integer::sum) >= 3) g.result = "Draw by repetition";
		}
		if (!mine) {
			botWait = System.currentTimeMillis();
			// play the premove right away if it's still legal
			if (g.result == null && g.preFrom >= 0 && g.whiteToMove == g.iAmWhite) {
				int pf = g.preFrom, pt = g.preTo;
				g.preFrom = g.preTo = -1;
				if (legal(g).contains(pf * 64 + pt)) { move(pf, pt, true); return; }
			}
		}
		if (mine && !"bot".equals(g.opponent)) {
			JsonObject m = Wire.msg("chess");
			m.addProperty("to", g.opponent);
			m.addProperty("op", "move");
			m.addProperty("fs", from); // ("from" is taken: the host fills it with the sender)
			m.addProperty("sq", to);
			m.addProperty("pr", promo);
			TeamClient.get().send(m);
		}
	}

	/** Run the clocks, and let the bot move when it's its turn. Called every frame while the board is shown. */
	public static void tickClock() {
		updateClock();
		Game g = game;
		if (g == null || g.result != null || !"bot".equals(g.opponent) || g.whiteToMove == g.iAmWhite) return;
		int ply = g.moves.size();
		if (!botThinking && botPly != ply) {
			botThinking = true;
			botPly = ply;
			botResult = -1;
			Game copy = g.copy();
			int elo = g.botElo;
			Thread t = new Thread(() -> {
				int mv = -1;
				try { mv = think(copy, elo); } catch (Throwable ignored) {}
				// never leave the game stuck: if the bot failed, it plays any legal move
				if (mv < 0) { try { var l = legal(copy); if (!l.isEmpty()) mv = l.get(0); } catch (Throwable ignored) {} }
				botResult = mv;
				botThinking = false;
			}, "Deflink chess bot");
			t.setDaemon(true);
			t.start();
		}
		// play it once it's ready (and not instantly, so it feels like a person)
		if (!botThinking && botResult >= 0 && botPly == ply && System.currentTimeMillis() - botWait > 450) {
			int mv = botResult;
			botResult = -1;
			if (legal(g).contains(mv)) move(mv / 64, mv % 64, false);
		}
	}

	private static volatile boolean botThinking;
	private static volatile int botResult = -1;
	private static volatile int botPly = -1;
	private static long botWait;

	/**
	 * The bot's move at a given strength. Weaker bots look less far ahead, add "noise" to how they
	 * judge moves and sometimes just blunder.
	 */
	static int think(Game g, int elo) {
		List<Integer> moves = legal(g);
		if (moves.isEmpty()) return -1;
		java.util.Collections.shuffle(moves, RND); // some variety between games
		int depth, noise, budgetMs;
		double blunder;
		if (elo <= 400) { depth = 1; noise = 350; blunder = 0.30; budgetMs = 100; }
		else if (elo <= 800) { depth = 1; noise = 160; blunder = 0.12; budgetMs = 150; }
		else if (elo <= 1200) { depth = 2; noise = 60; blunder = 0.04; budgetMs = 300; }
		else if (elo <= 1600) { depth = 3; noise = 20; blunder = 0.0; budgetMs = 700; }
		else { depth = 5; noise = 0; blunder = 0.0; budgetMs = 1500; }
		if (RND.nextDouble() < blunder) return moves.get(RND.nextInt(moves.size()));
		order(g, moves);
		long deadline = System.nanoTime() + budgetMs * 1_000_000L;
		int best = moves.get(0);
		int[] noiseOf = new int[moves.size()];
		for (int i = 0; i < noiseOf.length; i++) noiseOf[i] = noise == 0 ? 0 : RND.nextInt(noise * 2 + 1) - noise;
		// look 1 move ahead, then 2, ... while there's time; keep the answer of the deepest finished search
		for (int d = 1; d <= depth; d++) {
			int alpha = -1_000_000, bestHere = best;
			boolean finished = true;
			// search the previous best first: better cut-offs
			moves.remove((Integer) best);
			moves.add(0, best);
			for (int i = 0; i < moves.size(); i++) {
				int mv = moves.get(i);
				Game c = g.copy();
				apply(c, mv / 64, mv % 64);
				int score = -search(c, d - 1, -1_000_000, -alpha + noise, deadline) + noiseOf[i];
				if (score > alpha) { alpha = score; bestHere = mv; }
				if (System.nanoTime() > deadline && d > 1) { finished = false; break; }
			}
			if (finished || d == 1) best = bestHere;
			if (System.nanoTime() > deadline) break;
		}
		return best;
	}

	/** Only the clocks (never makes a move, so it's safe to call from move()). */
	static void updateClock() {
		Game g = game;
		if (g == null || g.result != null) return;
		long now = System.currentTimeMillis();
		long dt = now - g.lastTick;
		g.lastTick = now;
		if (g.moves.isEmpty()) return;
		if (g.whiteToMove) g.whiteMs -= dt; else g.blackMs -= dt;
		if (g.whiteMs <= 0) { g.whiteMs = 0; g.result = "Black wins on time"; }
		if (g.blackMs <= 0) { g.blackMs = 0; g.result = "White wins on time"; }
	}

	private static final Random RND = new Random();

	static final int[] VAL = {0, 100, 300, 320, 500, 900, 0};

	/** Captures of valuable pieces first: makes alpha-beta much faster. */
	static void order(Game g, List<Integer> moves) {
		moves.sort((a, b) -> Integer.compare(Math.abs(g.b[b % 64]) * 10 - Math.abs(g.b[b / 64]), Math.abs(g.b[a % 64]) * 10 - Math.abs(g.b[a / 64])));
	}

	/** Negamax with alpha-beta. Scores are from the side to move. */
	static int search(Game g, int depth, int alpha, int beta, long deadline) {
		List<Integer> moves = legal(g);
		if (moves.isEmpty()) {
			int k = king(g, g.whiteToMove);
			return attacked(g, k, !g.whiteToMove) ? -100000 - depth : 0;
		}
		if (depth == 0 || System.nanoTime() > deadline) return eval(g) + moves.size();
		order(g, moves);
		for (int mv : moves) {
			Game c = g.copy();
			apply(c, mv / 64, mv % 64);
			int score = -search(c, depth - 1, -beta, -alpha, deadline);
			if (score > alpha) alpha = score;
			if (alpha >= beta) break;
		}
		return alpha;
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

	// ------------------------------------------------------------------ teammates watching

	private static final java.util.Set<String> SPECTATORS = new java.util.LinkedHashSet<>();
	private static Game announced;
	private static String watchId = "";
	private static long announcedAt;
	private static int sentPly = -1;
	private static String sentResult;

	/** The id teammates know my game by ("" = nothing to watch). */
	public static String watchId() { return watchId; }

	/** One of the two players (white, or whoever plays a bot) shows the game to the team. */
	public static void spectatorTick(long now) {
		Game g = game;
		boolean show = g != null && (g.iAmWhite || "bot".equals(g.opponent)) && TeamClient.get().isOnline();
		if (!show || g != announced) {
			if (!watchId.isEmpty()) { JsonObject m = Wire.msg("game"); m.addProperty("op", "gone"); m.addProperty("id", watchId); TeamClient.get().send(m); }
			watchId = "";
			SPECTATORS.clear();
			announced = null;
			if (!show) return;
			announced = g;
			watchId = "c" + Long.toHexString(new Random().nextLong() | 0x100000000L);
			announcedAt = 0;
			sentPly = -1;
		}
		if (now - announcedAt > 5000 && g.result == null) {
			announcedAt = now;
			JsonObject m = Wire.msg("game");
			m.addProperty("op", "table");
			m.addProperty("id", watchId);
			m.addProperty("kind", "chess");
			com.google.gson.JsonArray n = new com.google.gson.JsonArray(), u = new com.google.gson.JsonArray();
			String me = TeamStore.get().myName(), uu = TeamStore.get().myUuid();
			n.add(g.iAmWhite ? me : g.opponentName); n.add(g.iAmWhite ? g.opponentName : me);
			u.add(g.iAmWhite ? uu : g.opponent); u.add(g.iAmWhite ? g.opponent : uu);
			m.add("seats", n);
			m.add("uuids", u);
			m.addProperty("max", 2);
			m.addProperty("on", true);
			TeamClient.get().send(m);
		}
		if (!SPECTATORS.isEmpty() && (g.moves.size() != sentPly || !java.util.Objects.equals(g.result, sentResult))) showAll();
	}

	private static void showAll() {
		Game g = game;
		sentPly = g.moves.size();
		sentResult = g.result;
		for (String u : SPECTATORS) {
			JsonObject m = Wire.msg("game");
			m.addProperty("op", "view");
			m.addProperty("to", u);
			m.addProperty("id", watchId);
			m.addProperty("kind", "chess");
			m.addProperty("seat", -1);
			com.google.gson.JsonArray n = new com.google.gson.JsonArray(), uu = new com.google.gson.JsonArray(), b = new com.google.gson.JsonArray();
			String me = TeamStore.get().myName(), mu = TeamStore.get().myUuid();
			n.add(g.iAmWhite ? me : g.opponentName); n.add(g.iAmWhite ? g.opponentName : me);
			uu.add(g.iAmWhite ? mu : g.opponent); uu.add(g.iAmWhite ? g.opponent : mu);
			for (int p : g.b) b.add(p);
			m.add("seats", n);
			m.add("uuids", uu);
			m.addProperty("on", true);
			m.addProperty("turn", g.result != null ? -1 : g.whiteToMove ? 0 : 1);
			if (g.result != null) m.addProperty("res", g.result);
			JsonObject v = new JsonObject();
			v.add("b", b);
			v.addProperty("lf", g.lastFrom);
			v.addProperty("lt", g.lastTo);
			v.addProperty("w", g.whiteMs);
			v.addProperty("bl", g.blackMs);
			m.add("v", v);
			TeamClient.get().send(m);
		}
	}

	public static void spectate(String uuid, String op) {
		if (game == null || watchId.isEmpty()) return;
		if (op.equals("leave")) SPECTATORS.remove(uuid);
		else if (op.equals("watch") || op.equals("join")) { if (SPECTATORS.add(uuid)) TeamStore.get().notice(TeamStore.get().nameOf(uuid) + " is watching your chess game"); showAll(); }
	}

	// ------------------------------------------------------------------ messages

	public static void invite(String uuid, int minutes) {
		JsonObject m = Wire.msg("chess");
		m.addProperty("to", uuid);
		m.addProperty("op", "invite");
		m.addProperty("min", minutes);
		TeamClient.get().send(m);
		sentInvites.put(uuid, minutes);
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
		newGame(uuid, TeamStore.get().realName(uuid), false, min); // inviter plays white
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
				int min = Math.max(1, Math.min(60, Wire.num(m, "min", 5)));
				invites.put(from, min);
				ts.ask(ts.nameOf(from) + " wants to play chess", min + " minutes each. You can also answer later in Deflink > Chess.", "minecraft:clock",
						"Play", "Not now", () -> {
							accept(from);
							net.minecraft.client.MinecraftClient.getInstance().setScreen(dev.luca.deflink.ui.DeflinkScreen.open(false, dev.luca.deflink.ui.DeflinkScreen.Tab.CHESS));
						}, null);
			}
			case "accept" -> {
				Integer min = sentInvites.remove(from);
				if (min == null) return; // we never invited them
				newGame(from, ts.realName(from), true, min);
				ts.notice("Chess started. You are white.");
				ts.toast(ts.nameOf(from) + " accepted", "You are white. Open Deflink > Chess", "minecraft:clock", 0xFF55FF55, null);
			}
			case "move" -> {
				if (game != null && from.equals(game.opponent) && game.result == null) move(Wire.num(m, "fs", -1), Wire.num(m, "sq", -1), false, Wire.num(m, "pr", 5));
			}
			case "resign" -> { if (game != null && from.equals(game.opponent)) game.result = (game.iAmWhite ? "White" : "Black") + " wins (resigned)"; }
			case "draw" -> {
				if (game != null && from.equals(game.opponent)) {
					game.drawOffered = true;
					Game offeredIn = game;
					ts.ask(ts.nameOf(from) + " offers a draw", "Accept to end the game as a draw.", "minecraft:white_banner", "Accept draw", "Keep playing",
							() -> { if (game == offeredIn && game.result == null && game.drawOffered) offerDraw(); }, null);
				}
			}
			case "draw_accept" -> { if (game != null && from.equals(game.opponent)) game.result = "Draw agreed"; }
			default -> {}
		}
	}
}
