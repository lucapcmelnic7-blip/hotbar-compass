package dev.luca.deflink.team.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.security.SecureRandom;
import java.util.Random;

/**
 * Texas Hold'em with play chips. Everyone starts with 1000; the blinds go up every 8 hands, so a game ends.
 * Cards: 0..51 = rank * 4 + suit (rank 0 = two ... 12 = ace).
 */
public final class Poker extends Engine {
	private static final int START = 1000;
	private final Random rnd = new SecureRandom();
	private int[] chips, bet, total;       // left, put in this round, put in this hand
	private int[][] hand;
	private boolean[] folded, out, acted;
	private int[] deck;
	private int next, shown, dealer = -1, high, minRaise, hands, blind;
	private final int[] board = new int[5];
	/** 0 before the flop, 1 flop, 2 turn, 3 river, 4 showing cards. */
	private int street;
	private long nextHandAt;
	private String line = "";
	private int[] won;
	private String[] show;

	@Override public String kind() { return "poker"; }
	@Override public int min() { return 2; }
	@Override public int max() { return 8; }

	@Override
	public void start(int players) {
		super.start(players);
		chips = new int[n]; bet = new int[n]; total = new int[n];
		hand = new int[n][2];
		folded = new boolean[n]; out = new boolean[n]; acted = new boolean[n];
		won = new int[n]; show = new String[n];
		java.util.Arrays.fill(chips, START);
		dealer = rnd.nextInt(n);
		deal();
	}

	private int after(int s) { do s = (s + 1) % n; while (out[s]); return s; }
	private int in() { int k = 0; for (int i = 0; i < n; i++) if (!out[i] && !folded[i]) k++; return k; }
	private int left() { int k = 0; for (int i = 0; i < n; i++) if (!out[i]) k++; return k; }

	private void deal() {
		hands++;
		blind = 20 * (1 << Math.min(6, (hands - 1) / 8));
		deck = new int[52];
		for (int i = 0; i < 52; i++) deck[i] = i;
		for (int i = 51; i > 0; i--) { int j = rnd.nextInt(i + 1), t = deck[i]; deck[i] = deck[j]; deck[j] = t; }
		next = 0; street = 0; shown = 0; line = "";
		dealer = after(dealer);
		for (int i = 0; i < n; i++) {
			bet[i] = total[i] = won[i] = 0;
			show[i] = null;
			acted[i] = false;
			folded[i] = out[i];
			if (!out[i]) { hand[i][0] = deck[next++]; hand[i][1] = deck[next++]; }
		}
		for (int i = 0; i < 5; i++) board[i] = deck[next++];
		int sb = left() == 2 ? dealer : after(dealer), bb = after(sb);
		put(sb, blind / 2);
		put(bb, blind);
		high = blind;
		minRaise = blind;
		turn = bb;
		go();
	}

	private void put(int s, int v) {
		v = Math.min(v, chips[s]);
		chips[s] -= v; bet[s] += v; total[s] += v;
	}

	/** On to whoever has to decide next, or the next cards. */
	private void go() {
		if (in() == 1) { showdown(); return; }
		int s = turn;
		for (int k = 0; k < n; k++) {
			s = after(s);
			if (!folded[s] && chips[s] > 0 && (!acted[s] || bet[s] < high)) {
				// nobody else can bet any more and this one owes nothing: no question to ask
				int can = 0;
				for (int i = 0; i < n; i++) if (!out[i] && !folded[i] && chips[i] > 0) can++;
				if (can == 1 && bet[s] >= high) break;
				turn = s;
				return;
			}
		}
		// round over
		java.util.Arrays.fill(bet, 0);
		java.util.Arrays.fill(acted, false);
		high = 0;
		minRaise = blind;
		if (street == 3) { showdown(); return; }
		street++;
		shown = street + 2;
		turn = dealer;
		go();
	}

	@Override
	public boolean act(int seat, JsonObject a) {
		if (result != null || seat != turn || street > 3) return false;
		String m = a.has("m") ? a.get("m").getAsString() : "";
		int owe = high - bet[seat];
		switch (m) {
			case "fold" -> folded[seat] = true;
			case "call" -> put(seat, owe); // or check
			case "raise" -> {
				int to = num(a, "to", 0), all = bet[seat] + chips[seat];
				to = Math.min(to, all);
				if (to <= high) return false;
				if (to < high + minRaise && to < all) return false;
				minRaise = Math.max(minRaise, to - high);
				put(seat, to - bet[seat]);
				high = to;
				for (int i = 0; i < n; i++) if (i != seat) acted[i] = false;
			}
			default -> { return false; }
		}
		acted[seat] = true;
		go();
		return true;
	}

	private void showdown() {
		turn = -1;
		boolean cards = in() > 1;
		if (cards) shown = 5;
		street = 4;
		long[] val = new long[n];
		for (int i = 0; i < n; i++) if (!folded[i] && cards) { val[i] = best(hand[i], board); show[i] = name(val[i]); }
		// side pots: level by level of what people put in
		int[] rest = total.clone();
		while (true) {
			int lvl = Integer.MAX_VALUE;
			for (int i = 0; i < n; i++) if (rest[i] > 0 && !folded[i]) lvl = Math.min(lvl, rest[i]);
			if (lvl == Integer.MAX_VALUE) {
				// only money of people who folded is left over: goes to the winners below
				break;
			}
			int pot = 0;
			long top = -1;
			for (int i = 0; i < n; i++) if (rest[i] > 0 && !folded[i]) top = Math.max(top, val[i]);
			boolean[] w = new boolean[n];
			int ws = 0;
			for (int i = 0; i < n; i++) if (rest[i] > 0 && !folded[i] && val[i] == top) { w[i] = true; ws++; }
			for (int i = 0; i < n; i++) { int t = Math.min(rest[i], lvl); pot += t; rest[i] -= t; }
			int each = pot / ws, odd = pot - each * ws;
			for (int k = 0, s = dealer; k < n; k++) { s = (s + 1) % n; if (w[s]) { won[s] += each + (odd > 0 ? 1 : 0); if (odd > 0) odd--; } }
		}
		// folded players' extra (more than anyone still in) can't happen in normal play, but never lose a chip
		int over = 0;
		for (int v : rest) over += v;
		if (over > 0) for (int i = 0; i < n; i++) if (won[i] > 0) { won[i] += over; break; }
		for (int i = 0; i < n; i++) chips[i] += won[i];
		nextHandAt = System.currentTimeMillis() + (cards ? 7000 : 3000);
	}

	@Override
	public boolean tick(long now) {
		if (result != null || street != 4 || now < nextHandAt) return false;
		for (int i = 0; i < n; i++) if (chips[i] <= 0) out[i] = true;
		if (left() <= 1) {
			for (int i = 0; i < n; i++) if (!out[i]) winner = i;
			result = "won all the chips";
			return true;
		}
		deal();
		return true;
	}

	/** For tests: don't wait between hands. */
	void hurry() { nextHandAt = 0; }
	int sum() { int s = 0; for (int i = 0; i < n; i++) s += chips[i] + (street == 4 ? 0 : total[i]); return s; }

	@Override
	public void left(int seat) {
		if (result != null || out[seat]) return;
		if (street < 4) {
			folded[seat] = true;
			// their chips leave the table with them, what's in the pot stays
			chips[seat] = 0;
			if (turn == seat) go(); else if (in() == 1) showdown();
			out[seat] = true;
		} else { chips[seat] = 0; out[seat] = true; }
		if (left() <= 1) { for (int i = 0; i < n; i++) if (!out[i]) winner = i; result = "won, everyone else left"; turn = -1; }
	}

	@Override
	public JsonObject view(int seat) {
		JsonObject o = new JsonObject();
		JsonArray ps = new JsonArray();
		int pot = 0;
		for (int i = 0; i < n; i++) {
			JsonObject p = new JsonObject();
			p.addProperty("c", chips[i]);
			p.addProperty("b", bet[i]);
			if (folded[i]) p.addProperty("f", true);
			if (out[i]) p.addProperty("o", true);
			if (won[i] > 0) p.addProperty("w", won[i]);
			if (show[i] != null) p.addProperty("s", show[i]);
			if (!out[i] && (i == seat || show[i] != null)) p.add("h", arr(hand[i]));
			ps.add(p);
			pot += total[i];
		}
		o.add("p", ps);
		o.addProperty("pot", pot);
		o.add("bd", arr(java.util.Arrays.copyOf(board, shown)));
		o.addProperty("d", dealer);
		o.addProperty("hi", high);
		o.addProperty("mr", minRaise);
		o.addProperty("bl", blind);
		o.addProperty("st", street);
		o.addProperty("hn", hands);
		return o;
	}

	@Override
	public JsonObject bot(int seat, Random r) {
		if (seat != turn) return null;
		JsonObject o = new JsonObject();
		// how often this hand would win against random cards
		int others = in() - 1, wins = 0, runs = 60;
		for (int k = 0; k < runs; k++) {
			int[] d = deckWithout(hand[seat], shown);
			for (int i = 0; i < d.length; i++) { int j = i + r.nextInt(d.length - i), t = d[i]; d[i] = d[j]; d[j] = t; }
			int p = 0;
			int[] bd = board.clone();
			for (int i = shown; i < 5; i++) bd[i] = d[p++];
			long mine = best(hand[seat], bd);
			boolean win = true;
			for (int i = 0; i < others && win; i++) win = mine >= best(new int[]{d[p++], d[p++]}, bd);
			if (win) wins++;
		}
		double w = wins / (double) runs + (r.nextDouble() - 0.5) * 0.12;
		int owe = high - bet[seat], pot = 0;
		for (int t : total) pot += t;
		double price = owe / (double) Math.max(1, pot + owe);
		if (w > 0.62 && r.nextDouble() < 0.7 || w > 0.3 && r.nextDouble() < 0.06) {
			o.addProperty("m", "raise");
			o.addProperty("to", Math.max(high + minRaise, high + (int) (pot * (0.4 + r.nextDouble() * 0.5)) / 10 * 10));
			if (bet[seat] + chips[seat] > high) return o;
		}
		o.addProperty("m", owe == 0 || w > price * 0.95 ? "call" : "fold");
		return o;
	}

	private int[] deckWithout(int[] mine, int seen) {
		int[] d = new int[52 - 2 - seen];
		int k = 0;
		next:
		for (int c = 0; c < 52; c++) {
			if (c == mine[0] || c == mine[1]) continue;
			for (int i = 0; i < seen; i++) if (board[i] == c) continue next;
			d[k++] = c;
		}
		return d;
	}

	// ------------------------------------------------------------------ how good is a hand

	/** The best five of seven, as a number: higher is better. */
	static long best(int[] h, int[] bd) {
		int[] c = {h[0], h[1], bd[0], bd[1], bd[2], bd[3], bd[4]};
		int[] rank = new int[13], suit = new int[4];
		int[] bySuit = new int[4];
		int all = 0;
		for (int x : c) { rank[x >> 2]++; suit[x & 3]++; bySuit[x & 3] |= 1 << (x >> 2); all |= 1 << (x >> 2); }
		int fl = -1;
		for (int s = 0; s < 4; s++) if (suit[s] >= 5) fl = s;
		if (fl >= 0) { int st = straight(bySuit[fl]); if (st >= 0) return val(8, st); }
		int four = -1, three = -1, three2 = -1, p1 = -1, p2 = -1;
		for (int r = 12; r >= 0; r--) {
			if (rank[r] == 4) four = r;
			else if (rank[r] == 3) { if (three < 0) three = r; else three2 = Math.max(three2, r); }
			else if (rank[r] == 2) { if (p1 < 0) p1 = r; else if (p2 < 0) p2 = r; }
		}
		if (four >= 0) return val(7, four, kick(all, 1, four));
		if (three >= 0 && (three2 >= 0 || p1 >= 0)) return val(6, three, Math.max(three2, p1));
		if (fl >= 0) return val(5, kick(bySuit[fl], 5));
		int st = straight(all);
		if (st >= 0) return val(4, st);
		if (three >= 0) return val(3, three, kick(all, 2, three));
		if (p2 >= 0) return val(2, p1, p2, kick(all, 1, p1, p2));
		if (p1 >= 0) return val(1, p1, kick(all, 3, p1));
		return val(0, kick(all, 5));
	}

	private static int straight(int bits) {
		for (int r = 12; r >= 4; r--) if ((bits >> r - 4 & 31) == 31) return r;
		return (bits & 0x100F) == 0x100F ? 3 : -1; // A2345
	}

	private static int kick(int bits, int count, int... not) {
		for (int x : not) bits &= ~(1 << x);
		int v = 0;
		for (int r = 12; r >= 0 && count > 0; r--) if ((bits >> r & 1) != 0) { v = v * 13 + r; count--; }
		return v;
	}

	private static long val(int cat, int... k) {
		long v = cat;
		for (int i = 0; i < 3; i++) v = v * 371_293 + (i < k.length ? k[i] : 0); // 13^5
		return v;
	}

	private static final String[] CAT = {"High card", "Pair", "Two pair", "Three of a kind", "Straight", "Flush", "Full house", "Four of a kind", "Straight flush"};

	private static String name(long v) { return CAT[(int) (v / (371_293L * 371_293L * 371_293L))]; }
}
