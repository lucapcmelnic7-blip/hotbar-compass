package dev.luca.deflink.team.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * The rules of one game. Runs only on the PC of whoever opened the table; everyone else sends their moves there and
 * gets back what they are allowed to see (so nobody can peek at ships or cards).
 */
public abstract class Engine {
	/** Seats taken when the game starts. */
	protected int n;
	/** Whose move it is, -1 = nobody's. */
	public int turn = -1;
	/** Null while playing, else how it ended. */
	public String result;
	/** Seat of the winner, -1 = nobody (yet), -2 = draw. */
	public int winner = -1;

	public abstract String kind();
	public abstract int min();
	public abstract int max();
	public void start(int players) { n = players; }
	/** A player's move. False = not allowed, nothing changed. */
	public abstract boolean act(int seat, JsonObject a);
	/** What this seat may see (-1 = someone watching). */
	public abstract JsonObject view(int seat);
	/** Someone left for good. */
	public abstract void left(int seat);
	/** Called now and then (for things that go on by themselves). True = something changed. */
	public boolean tick(long now) { return false; }
	/** What a simple computer player would do now, or null. */
	public abstract JsonObject bot(int seat, java.util.Random r);

	public static Engine of(String kind) {
		return switch (kind) {
			case "checkers" -> new Checkers();
			case "battleship" -> new Battleship();
			case "poker" -> new Poker();
			case "doodle" -> new Doodle();
			default -> null;
		};
	}

	static JsonArray arr(int[] a) { JsonArray j = new JsonArray(); for (int v : a) j.add(v); return j; }
	static int num(JsonObject o, String k, int d) { try { return o.has(k) ? o.get(k).getAsInt() : d; } catch (Exception e) { return d; } }
	public static int[] ints(JsonObject o, String k) {
		if (!o.has(k) || !o.get(k).isJsonArray()) return new int[0];
		JsonArray a = o.getAsJsonArray(k);
		int[] r = new int[a.size()];
		int i = 0;
		for (JsonElement e : a) r[i++] = e.getAsInt();
		return r;
	}
}
