package dev.luca.deflink.team.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Random;

/**
 * Doodle Phone: everybody writes a sentence, the next one draws it, the next one says what the drawing is, and so on until
 * every sentence has been to everybody. Then all watch together what became of them.
 */
public final class Doodle extends Engine {
	public static final int WRITE = 45, DRAW = 90, GUESS = 45, MAX_TEXT = 90;
	private static final int MAX_INTS = 16_000;

	/** 0 = playing, 1 = watching the results. */
	private int phase;
	private int step;
	/** What's in each chain so far: {who, text} or {who, strokes}. */
	private JsonObject[][] chain;
	private boolean[] done, gone;
	private long until, stepAt;
	/** Results: which chain, and how much of it is shown. */
	private int shown, upTo;

	@Override public String kind() { return "doodle"; }
	@Override public int min() { return 3; }
	@Override public int max() { return 8; }

	@Override public void start(int players) {
		super.start(players);
		chain = new JsonObject[n][n];
		done = new boolean[n];
		gone = new boolean[n];
		phase = step = shown = upTo = 0;
	}

	private boolean drawing(int s) { return s % 2 == 1; }
	/** Whose chain a seat works on now. Each one goes to the next person every time. */
	private int at(int seat) { return Math.floorMod(seat - step, n); }
	private int seconds() { return step == 0 ? WRITE : drawing(step) ? DRAW : GUESS; }

	@Override public boolean act(int seat, JsonObject a) {
		if (result != null || seat < 0 || seat >= n) return false;
		if (phase == 1) {
			// anybody may go on, but nothing is skipped by accident
			if (!a.has("next") || System.currentTimeMillis() - stepAt < 900) return false;
			next();
			return true;
		}
		if (done[seat]) {
			if (!a.has("undo") || allButOne()) return false;
			done[seat] = false; // changed their mind
			return true;
		}
		JsonObject it = new JsonObject();
		it.addProperty("who", seat);
		if (drawing(step)) {
			JsonArray s = strokes(a.get("s"));
			if (s == null) return false;
			it.add("s", s);
		} else {
			String t = a.has("t") && a.get("t").isJsonPrimitive() ? a.get("t").getAsString().replaceAll("\\s+", " ").trim() : "";
			if (t.isEmpty()) return false;
			it.addProperty("t", t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT) : t);
		}
		chain[at(seat)][step] = it;
		done[seat] = true;
		check();
		return true;
	}

	private boolean allButOne() { int k = 0; for (boolean d : done) if (!d) k++; return k == 0; }

	/** Drawings come from others: only what a drawing can be gets through. Null = no drawing at all. */
	static JsonArray strokes(JsonElement e) {
		if (e == null || !e.isJsonArray()) return null;
		JsonArray out = new JsonArray();
		int ints = 0;
		try {
			for (JsonElement q : e.getAsJsonArray()) {
				JsonObject o = q.getAsJsonObject(), c = new JsonObject();
				JsonArray p = o.getAsJsonArray("p"), r = new JsonArray();
				if (p.size() < 2 || p.size() % 2 != 0 || out.size() >= 800 || (ints += p.size()) > MAX_INTS) break;
				for (JsonElement v : p) r.add(Math.max(-200, Math.min(2800, v.getAsInt())));
				c.addProperty("c", Math.max(-1, Math.min(0xFFFFFF, o.get("c").getAsInt())));
				c.addProperty("w", Math.max(1, Math.min(60, o.get("w").getAsInt())));
				c.add("p", r);
				out.add(c);
			}
		} catch (Exception x) { return null; }
		return out;
	}

	/** Everybody done: on to the next step. */
	private void check() {
		for (int i = 0; i < n; i++) if (!done[i] && !gone[i]) return;
		fill();
	}

	private void fill() {
		for (int i = 0; i < n; i++) if (chain[at(i)][step] == null) {
			// didn't make it in time
			JsonObject it = new JsonObject();
			it.addProperty("who", i);
			if (drawing(step)) it.add("s", new JsonArray()); else it.addProperty("t", step == 0 ? "Something nobody had time to write" : "No idea");
			chain[at(i)][step] = it;
		}
		java.util.Arrays.fill(done, false);
		step++;
		until = 0;
		if (step >= n) { phase = 1; shown = 0; upTo = 1; stepAt = System.currentTimeMillis(); }
	}

	private void next() {
		stepAt = System.currentTimeMillis();
		if (upTo < n) upTo++;
		else if (shown < n - 1) { shown++; upTo = 1; }
		else { result = "What a mess!"; winner = -2; }
	}

	@Override public boolean tick(long now) {
		if (result != null) return false;
		if (phase == 0) {
			if (until == 0) { until = now + seconds() * 1000L + 1500; return false; }
			if (now < until) return false;
			fill();
			return true;
		}
		// goes on by itself, but slowly enough to laugh
		JsonObject it = chain[shown][upTo - 1];
		if (now - stepAt < (it.has("s") ? 9000 : 6000) + (upTo == n ? 6000 : 0)) return false;
		next();
		return true;
	}

	@Override public JsonObject view(int seat) {
		JsonObject v = new JsonObject();
		v.addProperty("n", n);
		v.addProperty("step", step);
		if (phase == 1) {
			v.addProperty("ph", "show");
			v.addProperty("chain", shown);
			JsonArray l = new JsonArray();
			for (int i = 0; i < upTo; i++) l.add(chain[shown][i]);
			v.add("items", l);
			return v;
		}
		JsonArray d = new JsonArray();
		for (int i = 0; i < n; i++) d.add(done[i] || gone[i]);
		v.add("done", d);
		v.addProperty("secs", seconds());
		if (seat < 0) { v.addProperty("ph", "wait"); return v; }
		v.addProperty("ph", done[seat] ? "wait" : step == 0 ? "write" : drawing(step) ? "draw" : "guess");
		if (step > 0 && !done[seat]) v.add("last", chain[at(seat)][step - 1]);
		return v;
	}

	@Override public void left(int seat) {
		gone[seat] = true;
		int here = 0;
		for (boolean g : gone) if (!g) here++;
		if (here == 0) { result = "Everybody left"; winner = -2; return; }
		if (phase == 0) check();
	}

	// ------------------------------------------------------------------ computer players

	private static final String[] IDEAS = {"A creeper in a birthday hat", "The sun is angry today", "A house on a very small hill", "Two trees holding hands", "A fish that wants to fly", "A ghost eating pizza", "Someone fell into lava again", "A cat on the moon", "A very long sword", "The dragon needs a hug", "A pig driving a boat", "Three hearts and a skull"};
	private static final String[] GUESSES = {"A potato, probably", "My house after a creeper", "An angry cloud", "Somebody dancing badly", "A map to nowhere", "The inside of a chest", "A spider with too few legs", "Modern art", "A sad tree", "Spaghetti with eyes"};

	@Override public JsonObject bot(int seat, Random r) {
		if (phase == 1 || done[seat] || result != null) return null;
		JsonObject a = new JsonObject();
		if (!drawing(step)) { a.addProperty("t", step == 0 ? IDEAS[r.nextInt(IDEAS.length)] : GUESSES[r.nextInt(GUESSES.length)]); return a; }
		String t = chain[at(seat)][step - 1].get("t").getAsString().toLowerCase(java.util.Locale.ROOT);
		JsonArray s = new JsonArray();
		int cx = 900 + r.nextInt(700), cy = 650 + r.nextInt(300), w = 6;
		if (t.contains("house")) { line(s, 0xFF9A3C, w, cx - 300, cy + 300, cx - 300, cy, cx, cy - 260, cx + 300, cy, cx + 300, cy + 300, cx - 300, cy + 300); line(s, 0x8A5A3A, w, cx - 60, cy + 300, cx - 60, cy + 120, cx + 60, cy + 120, cx + 60, cy + 300); }
		if (t.contains("sun") || t.contains("moon")) { circle(s, 0xFFE14A, w, 2100, 320, 150, r); for (int i = 0; i < 8; i++) line(s, 0xFFE14A, w, 2100 + (int) (200 * Math.cos(i * 0.785)), 320 + (int) (200 * Math.sin(i * 0.785)), 2100 + (int) (280 * Math.cos(i * 0.785)), 320 + (int) (280 * Math.sin(i * 0.785))); }
		if (t.contains("tree")) { line(s, 0x8A5A3A, 12, cx + 500, cy + 300, cx + 500, cy); circle(s, 0x6BDB6B, w, cx + 500, cy - 160, 190, r); }
		if (t.contains("creeper") || t.contains("skull")) { int c = t.contains("creeper") ? 0x6BDB6B : 0xF2F2F2; line(s, c, w, cx - 220, cy - 220, cx + 220, cy - 220, cx + 220, cy + 220, cx - 220, cy + 220, cx - 220, cy - 220); line(s, c, 26, cx - 110, cy - 80, cx - 80, cy - 80); line(s, c, 26, cx + 110, cy - 80, cx + 80, cy - 80); line(s, c, 12, cx - 90, cy + 150, cx - 50, cy + 50, cx + 50, cy + 50, cx + 90, cy + 150); }
		if (t.contains("fish") || t.contains("cat") || t.contains("pig") || t.contains("dragon")) { circle(s, 0xFF8AC8, w, cx, cy, 200, r); line(s, 0xFF8AC8, w, cx + 200, cy, cx + 380, cy - 130, cx + 380, cy + 130, cx + 200, cy); circle(s, 0xF2F2F2, w, cx - 90, cy - 60, 25, r); }
		if (t.contains("lava") || t.contains("heart")) for (int i = 0; i < 3; i++) line(s, 0xFF5555, 12, 300, 1200 + i * 90, 900, 1140 + i * 90, 1500, 1220 + i * 90, 2300, 1150 + i * 90);
		if (s.isEmpty()) {
			// no idea what that is: a person, sort of
			circle(s, 0xF2F2F2, w, cx, cy - 250, 120, r);
			line(s, 0xF2F2F2, w, cx, cy - 130, cx, cy + 200);
			line(s, 0xF2F2F2, w, cx - 200, cy - 60 + r.nextInt(120), cx, cy - 40, cx + 200, cy - 60 - r.nextInt(150));
			line(s, 0xF2F2F2, w, cx - 140, cy + 440, cx, cy + 200, cx + 140, cy + 440);
			line(s, new int[]{0x4FD0E0, 0xFF9A3C, 0xB06BFF}[r.nextInt(3)], 12, cx + 220, cy - 200, cx + 420, cy - 420 + r.nextInt(300), cx + 560, cy - 200);
		}
		a.add("s", s);
		return a;
	}

	private static void line(JsonArray s, int c, int w, int... p) { JsonObject o = new JsonObject(); o.addProperty("c", c); o.addProperty("w", w); o.add("p", arr(p)); s.add(o); }
	private static void circle(JsonArray s, int c, int w, int x, int y, int rad, Random r) {
		int[] p = new int[42];
		for (int i = 0; i <= 20; i++) { double a = i * Math.PI / 10, q = rad * (0.94 + r.nextDouble() * 0.12); p[i * 2] = x + (int) (Math.cos(a) * q); p[i * 2 + 1] = y + (int) (Math.sin(a) * q); }
		line(s, c, w, p);
	}
}
