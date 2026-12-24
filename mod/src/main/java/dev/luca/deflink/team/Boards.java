package dev.luca.deflink.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Drawing boards the team draws on together. The host keeps the lines; here they become a picture. Game thread only. */
public final class Boards {
	private Boards() {}

	/** The size of a board's picture. Lines are kept in quarter pixels. */
	public static final int W = 640, H = 400, PER = 4;
	public static final int PAPER = 0xFF1D1F26;

	/** One line somebody drew. */
	public record Stroke(String id, String by, int color, int width, int[] p) {
		public static Stroke read(JsonObject o) {
			JsonArray a = o.getAsJsonArray("p");
			int[] p = new int[a.size()];
			for (int i = 0; i < p.length; i++) p[i] = a.get(i).getAsInt();
			return new Stroke(Wire.str(o, "i", ""), Wire.str(o, "u", ""), Wire.num(o, "c", 0), Math.max(1, Math.min(60, Wire.num(o, "w", 4))), p);
		}
		public JsonObject json() {
			JsonObject o = new JsonObject();
			o.addProperty("i", id); o.addProperty("u", by); o.addProperty("c", color); o.addProperty("w", width);
			JsonArray a = new JsonArray();
			for (int v : p) a.add(v);
			o.add("p", a);
			return o;
		}
	}

	public static final class Board {
		public final String id;
		public String name = "", by = "";
		public boolean loaded, gone;
		public final List<Stroke> strokes = new ArrayList<>();
		/** Lines being drawn right now by others. */
		public final Map<String, Stroke> live = new LinkedHashMap<>();
		private final Map<String, Long> liveAt = new java.util.HashMap<>();
		/** Finished lines, and the same with the unfinished ones on top. */
		private final int[] base = new int[W * H], px = new int[W * H];
		private int painted;
		private boolean dirty = true;
		private NativeImageBackedTexture tex;
		private Identifier texId;
		private long askedAt;

		Board(String id) { this.id = id; java.util.Arrays.fill(base, PAPER); }

		private void redo() { painted = 0; dirty = true; }

		/** Where somebody's pen is now, for the little name beside it. */
		public boolean drawing(String uuid) { return live.containsKey(uuid); }

		/** The picture as it is now, with mine (or null) on top. */
		public Identifier picture(Stroke mine) {
			long now = System.currentTimeMillis();
			if (liveAt.values().removeIf(t -> now - t > 4000)) { live.keySet().retainAll(liveAt.keySet()); dirty = true; }
			if (mine != lastMine) { dirty = true; lastMine = mine; }
			if (!dirty && tex != null) return texId;
			dirty = false;
			if (painted == 0) java.util.Arrays.fill(base, PAPER);
			for (; painted < strokes.size(); painted++) paint(base, strokes.get(painted));
			System.arraycopy(base, 0, px, 0, px.length);
			for (Stroke s : live.values()) paint(px, s);
			if (mine != null) paint(px, mine);
			if (tex == null) {
				tex = new NativeImageBackedTexture(() -> "deflink board", new NativeImage(W, H, false));
				texId = Identifier.of(DeflinkClient.MOD_ID, "board/" + id);
				MinecraftClient.getInstance().getTextureManager().registerTexture(texId, tex);
			}
			NativeImage im = tex.getImage();
			if (im == null) return texId;
			for (int i = 0; i < px.length; i++) im.setColorArgb(i % W, i / W, px[i]);
			tex.upload();
			return texId;
		}
		private Stroke lastMine;

		/** A copy of the finished drawing. */
		public int[] pixels() { picture(null); return base.clone(); }

		/** Show exactly these lines (a drawing that only exists here). */
		public void show(List<Stroke> l) { strokes.clear(); strokes.addAll(l); redo(); }

		public void add(Stroke s) { strokes.add(s); dirty = true; }
	}

	private static final Map<String, Board> ALL = new LinkedHashMap<>(32, 0.75f, true);

	static void reset() {
		for (Board b : ALL.values()) if (b.texId != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(b.texId);
		ALL.clear();
	}

	private static final Map<String, Board> PAPERS = new LinkedHashMap<>(32, 0.75f, true);

	/** A drawing outside the chat (games). Nobody else knows about it. */
	public static Board paper(String name) {
		Board b = PAPERS.get(name);
		if (b == null) {
			b = new Board("paper_" + Integer.toHexString(name.hashCode()));
			PAPERS.put(name, b);
			if (PAPERS.size() > 12) { var it = PAPERS.values().iterator(); Board old = it.next(); it.remove(); if (old.texId != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(old.texId); }
		}
		return b;
	}

	public static Board get(String id) {
		Board b = ALL.get(id);
		if (b == null) {
			b = new Board(id);
			ALL.put(id, b);
			// only the ones looked at lately stay in memory
			if (ALL.size() > 24) { var it = ALL.values().iterator(); Board old = it.next(); it.remove(); if (old.texId != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(old.texId); }
		}
		return b;
	}

	/** For the small picture in the chat: asks the host for it when it isn't here yet. */
	public static Board peek(String id) {
		Board b = get(id);
		long now = System.currentTimeMillis();
		if (!b.loaded && !b.gone && now - b.askedAt > 10_000 && TeamClient.get().isOnline()) { b.askedAt = now; send("peek", id, null); }
		return b;
	}

	public static void send(String op, String id, JsonObject extra) {
		JsonObject m = Wire.msg("board");
		m.addProperty("op", op);
		m.addProperty("id", id);
		if (extra != null) for (var e : extra.entrySet()) m.add(e.getKey(), e.getValue());
		TeamClient.get().send(m);
	}

	/** Make one in a conversation; its card appears in the chat. */
	public static Board create(String ch, String name) {
		String id = Docs.newId();
		Board b = get(id);
		b.loaded = true;
		b.name = name;
		b.by = TeamStore.get().myUuid();
		JsonObject o = new JsonObject();
		o.addProperty("ch", ch);
		o.addProperty("name", name);
		send("new", id, o);
		JsonObject x = new JsonObject();
		x.addProperty("board", id);
		TeamStore.get().sendChat(ch, "board", name, x);
		return b;
	}

	public static void open(String id) { send("open", id, null); }
	public static void close(String id) { send("close", id, null); }

	public static String strokeId() { return String.format("%08x", new Random().nextInt()); }

	/** A finished line of mine. */
	public static void draw(Board b, Stroke s) {
		b.add(s);
		JsonObject o = new JsonObject();
		o.add("s", s.json());
		send("add", b.id, o);
	}

	/** My line so far, so the others see it grow (only the newest part of a long one). */
	public static void live(Board b, Stroke s) {
		int[] p = s.p.length > 240 ? java.util.Arrays.copyOfRange(s.p, s.p.length - 240, s.p.length) : s.p;
		JsonObject o = new JsonObject();
		o.add("s", new Stroke(s.id, s.by, s.color, s.width, p).json());
		send("live", b.id, o);
	}

	static void receive(JsonObject m) {
		Board b = get(Wire.str(m, "id", ""));
		switch (Wire.str(m, "op", "")) {
			case "all" -> {
				b.loaded = true;
				b.gone = false;
				b.by = Wire.str(m, "by", ""); b.name = Wire.str(m, "name", "");
				b.strokes.clear();
				for (JsonElement e : m.getAsJsonArray("strokes")) b.strokes.add(Stroke.read(e.getAsJsonObject()));
				b.redo();
			}
			case "none", "gone" -> { b.gone = true; b.strokes.clear(); b.live.clear(); b.redo(); }
			case "add" -> {
				Stroke s = Stroke.read(m.getAsJsonObject("s"));
				b.live.remove(s.by); b.liveAt.remove(s.by);
				b.add(s);
			}
			case "live" -> {
				String who = Wire.str(m, "from", "");
				if (who.equals(TeamStore.get().myUuid()) || !m.has("s")) return;
				Stroke old = b.live.get(who), s = Stroke.read(m.getAsJsonObject("s"));
				if (s.p.length < 2 || s.p.length > 240 || s.p.length % 2 != 0) return;
				if (old != null && old.id.equals(s.id) && s.p.length == 240) {
					// a long line: keep what was there and hang the new part on
					int cut = old.p.length;
					for (int i = 0; i + 1 < old.p.length; i += 2) if (old.p[i] == s.p[0] && old.p[i + 1] == s.p[1]) { cut = i; break; }
					int[] p = java.util.Arrays.copyOf(old.p, Math.min(cut, 4000) + s.p.length);
					System.arraycopy(s.p, 0, p, Math.min(cut, 4000), s.p.length);
					s = new Stroke(s.id, who, s.color, s.width, p);
				}
				b.live.put(who, new Stroke(s.id, who, s.color, s.width, s.p));
				b.liveAt.put(who, System.currentTimeMillis());
				b.dirty = true;
			}
			case "del" -> { String i = Wire.str(m, "i", ""); if (b.strokes.removeIf(s -> s.id.equals(i))) b.redo(); }
			case "clear" -> { b.strokes.clear(); b.redo(); }
			case "full" -> TeamStore.get().notice("This board is full. Start a new one.");
			// the picture in the chat is out of date (whoever has it open gets every line anyway)
			case "rev" -> { if (Wire.num(m, "n", 0) != b.strokes.size() && ALL.containsKey(b.id) && b.loaded) { b.askedAt = System.currentTimeMillis(); send("peek", b.id, null); } }
			default -> {}
		}
	}

	// ------------------------------------------------------------------ painting

	/** Round pen with a soft edge. Everything one line covers is painted once, so it stays even where it crosses itself. */
	static void paint(int[] px, Stroke s) {
		int col = s.color < 0 ? PAPER : 0xFF000000 | s.color;
		float r = s.width / 2f;
		int[] p = s.p;
		float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -1e9f, y1 = -1e9f;
		for (int i = 0; i + 1 < p.length; i += 2) {
			x0 = Math.min(x0, p[i]); x1 = Math.max(x1, p[i]); y0 = Math.min(y0, p[i + 1]); y1 = Math.max(y1, p[i + 1]);
		}
		int bx0 = clamp((int) (x0 / PER - r - 1), W), by0 = clamp((int) (y0 / PER - r - 1), H), bx1 = clamp((int) (x1 / PER + r + 2), W), by1 = clamp((int) (y1 / PER + r + 2), H);
		int bw = bx1 - bx0, bh = by1 - by0;
		if (bw <= 0 || bh <= 0) return;
		byte[] cover = new byte[bw * bh];
		for (int i = 0; i + 1 < p.length; i += 2) {
			int j = Math.min(i + 2, p.length - 2);
			if (i > 0 && i == p.length - 2) break;
			segment(cover, bx0, by0, bw, bh, p[i] / (float) PER, p[i + 1] / (float) PER, p[j] / (float) PER, p[j + 1] / (float) PER, r);
		}
		for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
			int a = cover[y * bw + x] & 255;
			if (a == 0) continue;
			int k = (by0 + y) * W + bx0 + x;
			px[k] = a == 255 ? col : mix(px[k], col, a);
		}
	}

	private static void segment(byte[] cover, int bx, int by, int bw, int bh, float ax, float ay, float cx, float cy, float r) {
		float dx = cx - ax, dy = cy - ay, len = dx * dx + dy * dy;
		int x0 = Math.max(0, (int) (Math.min(ax, cx) - r - 1) - bx), x1 = Math.min(bw, (int) (Math.max(ax, cx) + r + 2) - bx);
		int y0 = Math.max(0, (int) (Math.min(ay, cy) - r - 1) - by), y1 = Math.min(bh, (int) (Math.max(ay, cy) + r + 2) - by);
		for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
			float qx = bx + x + 0.5f - ax, qy = by + y + 0.5f - ay;
			float t = len == 0 ? 0 : Math.max(0, Math.min(1, (qx * dx + qy * dy) / len));
			float ex = qx - t * dx, ey = qy - t * dy;
			float d = r + 0.5f - (float) Math.sqrt(ex * ex + ey * ey);
			if (d <= 0) continue;
			int a = d >= 1 ? 255 : (int) (d * 255);
			int k = y * bw + x;
			if (a > (cover[k] & 255)) cover[k] = (byte) a;
		}
	}

	private static int clamp(int v, int max) { return Math.max(0, Math.min(max, v)); }

	private static int mix(int a, int b, int t) {
		int r = (a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t / 255, g = (a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t / 255, bl = (a & 255) + ((b & 255) - (a & 255)) * t / 255;
		return 0xFF000000 | r << 16 | g << 8 | bl;
	}
}
