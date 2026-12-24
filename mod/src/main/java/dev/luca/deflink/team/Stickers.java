package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The team's own stickers. The same pictures work as emojis inside a message (:name:) and as reactions. Game thread only. */
public final class Stickers {
	private Stickers() {}

	public static final int SIZE = 128, MAX_NAME = 16;

	private static final Map<String, Identifier> TEX = new HashMap<>();
	/** When to try again to load one that didn't come. */
	private static final Map<String, Long> RETRY = new HashMap<>();

	public static List<Docs.Doc> all() { return Docs.of("sticker"); }
	public static String name(Docs.Doc d) { return clean(Wire.str(d.d(), "n", "")); }

	/** Small letters, digits and _: works between two colons. */
	public static String clean(String s) {
		s = s.toLowerCase(Locale.ROOT).replace(' ', '_').replaceAll("[^a-z0-9_]", "");
		return s.length() > MAX_NAME ? s.substring(0, MAX_NAME) : s;
	}

	private static Map<String, String> names = Map.of();
	private static int namesAt = -1;

	/** Id of the one with this name, or null. */
	public static String byName(String n) {
		if (namesAt != Docs.version) {
			namesAt = Docs.version;
			Map<String, String> m = new HashMap<>();
			for (Docs.Doc d : all()) m.put(name(d), d.id()); // (newest first, so the oldest keeps its name)
			names = m;
		}
		return names.get(n);
	}

	private static final Map<String, Integer> TRIES = new HashMap<>();

	/** Its picture, or null while it's loading (or gone). */
	public static Identifier tex(String id) {
		Identifier t = TEX.get(id);
		if (t != null) return t;
		long now = System.currentTimeMillis();
		if (now < RETRY.getOrDefault(id, 0L) || !id.matches("[0-9a-f]{16}")) return null;
		int n = TRIES.merge(id, 1, Integer::sum);
		RETRY.put(id, now + Math.min(60, n * n * 2) * 1000L); // (it may still be on its way to the host)
		Docs.file(id, d -> { if (d != null) StandIn.background(() -> decode(id, d)); });
		return null;
	}

	private static void decode(String id, byte[] d) {
		try {
			int[] px = pixels(d);
			if (px == null) return;
			MinecraftClient mc = MinecraftClient.getInstance();
			mc.execute(() -> {
				if (TEX.containsKey(id)) return;
				NativeImage img = new NativeImage(SIZE, SIZE, false);
				for (int i = 0; i < px.length; i++) img.setColorArgb(i % SIZE, i / SIZE, px[i]);
				Identifier t = Identifier.of(DeflinkClient.MOD_ID, "sticker/" + id);
				var nt = new NativeImageBackedTexture(() -> "deflink sticker", img);
				mc.getTextureManager().registerTexture(t, nt);
				TEX.put(id, t);
			});
		} catch (Throwable e) {
			DeflinkClient.LOGGER.debug("Bad sticker", e);
		}
	}

	/** Reads a sticker file; looks at its size before unpacking it, since it comes from somebody else. */
	static int[] pixels(byte[] d) throws Exception {
		try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(d))) {
			var it = ImageIO.getImageReadersByFormatName("png");
			if (!it.hasNext()) return null;
			ImageReader r = it.next();
			try {
				r.setInput(in);
				if (r.getWidth(0) != SIZE || r.getHeight(0) != SIZE) return null;
				return r.read(0).getRGB(0, 0, SIZE, SIZE, null, 0, SIZE);
			} finally { r.dispose(); }
		}
	}

	/** Give the team a new one. px: SIZE x SIZE, with see-through parts. Returns its id. */
	public static String add(String name, int[] px) {
		String id = Docs.newId();
		try {
			BufferedImage b = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
			b.setRGB(0, 0, SIZE, SIZE, px, 0, SIZE);
			ByteArrayOutputStream o = new ByteArrayOutputStream();
			ImageIO.write(b, "png", o);
			Docs.putFile(id, o.toByteArray());
			JsonObject d = new JsonObject();
			d.addProperty("n", clean(name));
			Docs.put("sticker", id, d);
			return id;
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Can't make the sticker", e);
			return null;
		}
	}

	/** A free name close to this one. */
	public static String free(String n) {
		n = clean(n);
		if (n.isEmpty()) n = "sticker";
		if (byName(n) == null) return n;
		for (int i = 2; ; i++) { String s = clean(n.substring(0, Math.min(n.length(), MAX_NAME - 3)) + i); if (byName(s) == null) return s; }
	}

	// ------------------------------------------------------------------ cutting the background away

	/**
	 * Makes everything see-through that is reachable from the border without crossing a clear change of colour. tol 0..1:
	 * how different a colour may be from the border it was reached from. The edge is softened by one pixel.
	 */
	public static int[] cut(int[] px, int n, float tol) {
		int[] out = px.clone();
		if (tol <= 0) return out;
		boolean[] gone = new boolean[n * n];
		int[] from = new int[n * n];
		ArrayDeque<Integer> q = new ArrayDeque<>();
		for (int i = 0; i < n; i++) for (int k : new int[]{i, (n - 1) * n + i, i * n, i * n + n - 1}) if (!gone[k]) { gone[k] = true; from[k] = px[k]; q.add(k); }
		float lim = tol * tol * 3 * 255 * 255 * 0.35f;
		while (!q.isEmpty()) {
			int k = q.poll(), x = k % n, y = k / n;
			for (int s = 0; s < 4; s++) {
				int nx = x + (s == 0 ? 1 : s == 1 ? -1 : 0), ny = y + (s == 2 ? 1 : s == 3 ? -1 : 0);
				if (nx < 0 || ny < 0 || nx >= n || ny >= n) continue;
				int j = ny * n + nx;
				if (gone[j] || far(px[j], from[k]) > lim || far(px[j], px[k]) > lim * 0.5f) continue;
				gone[j] = true;
				from[j] = from[k];
				q.add(j);
			}
		}
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			int k = y * n + x;
			if (gone[k]) { out[k] = px[k] & 0xFFFFFF; continue; }
			int c = 0;
			if (x > 0 && gone[k - 1]) c++;
			if (x < n - 1 && gone[k + 1]) c++;
			if (y > 0 && gone[k - n]) c++;
			if (y < n - 1 && gone[k + n]) c++;
			if (c > 0) out[k] = (px[k] >>> 24) * (10 - 2 * c) / 10 << 24 | px[k] & 0xFFFFFF;
		}
		return out;
	}

	private static int far(int a, int b) {
		if (a >>> 24 < 16 && b >>> 24 < 16) return 0;
		int r = (a >> 16 & 255) - (b >> 16 & 255), g = (a >> 8 & 255) - (b >> 8 & 255), bl = (a & 255) - (b & 255), al = (a >>> 24) - (b >>> 24);
		return r * r + g * g + bl * bl + al * al;
	}

	/** A square of a picture at sticker size, averaged so it stays smooth. x, y, side: in picture pixels; outside = see-through. */
	public static int[] crop(int[] img, int w, int h, double x, double y, double side) {
		int[] out = new int[SIZE * SIZE];
		double st = side / SIZE;
		int sub = Math.max(2, Math.min(6, (int) Math.ceil(st)));
		for (int oy = 0; oy < SIZE; oy++) for (int ox = 0; ox < SIZE; ox++) {
			long a = 0, r = 0, g = 0, b = 0;
			for (int j = 0; j < sub; j++) for (int i = 0; i < sub; i++) {
				int sx = (int) Math.floor(x + (ox + (i + 0.5) / sub) * st), sy = (int) Math.floor(y + (oy + (j + 0.5) / sub) * st);
				if (sx < 0 || sy < 0 || sx >= w || sy >= h) continue;
				int c = img[sy * w + sx], al = c >>> 24;
				a += al; r += (long) (c >> 16 & 255) * al; g += (long) (c >> 8 & 255) * al; b += (long) (c & 255) * al;
			}
			if (a > 0) out[oy * SIZE + ox] = (int) (a / (sub * sub)) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
		}
		return out;
	}
}
