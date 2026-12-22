package dev.luca.deflink.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import net.fabricmc.loader.api.FabricLoader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Players' real skin faces (face + hat layer), as 8x8 colour grids we draw with plain fills.
 * Skins are cached in config/deflink/heads for a day.
 */
public final class SkinHeads {
	private static final Map<String, int[]> FACES = new ConcurrentHashMap<>();
	private static final Map<String, Boolean> LOADING = new ConcurrentHashMap<>();
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "Deflink skins");
		t.setDaemon(true);
		return t;
	});
	private static final long CACHE_MS = 24L * 3600 * 1000;

	private static final Map<String, int[]> PLAIN = new ConcurrentHashMap<>();

	private SkinHeads() {}

	/** 64 ARGB colours, row by row. Never null: a placeholder face until the real one loads. */
	public static int[] face(String uuid) {
		int[] f = uuid == null ? null : FACES.get(uuid);
		if (f != null) return f;
		if (uuid != null && uuid.length() == 32 && LOADING.putIfAbsent(uuid, true) == null) {
			POOL.execute(() -> load(uuid));
		}
		return PLAIN.computeIfAbsent(uuid == null ? "" : uuid, SkinHeads::placeholder);
	}

	private static Path cacheFile(String uuid) {
		return FabricLoader.getInstance().getConfigDir().resolve("deflink").resolve("heads").resolve(uuid + ".png");
	}

	private static void load(String uuid) {
		try {
			Path cached = cacheFile(uuid);
			byte[] png = null;
			if (Files.exists(cached) && System.currentTimeMillis() - Files.getLastModifiedTime(cached).toMillis() < CACHE_MS) {
				png = Files.readAllBytes(cached);
			}
			if (png == null) {
				png = download(uuid);
				if (png != null) {
					Files.createDirectories(cached.getParent());
					Files.write(cached, png);
				} else if (Files.exists(cached)) {
					png = Files.readAllBytes(cached); // old but better than nothing
				}
			}
			if (png != null) {
				BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
				if (img != null && img.getWidth() >= 64) FACES.put(uuid, extract(img));
			}
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Couldn't load skin for {}", uuid, e);
		} finally {
			// allow a retry later if it failed
			if (!FACES.containsKey(uuid)) {
				POOL.execute(() -> {
					try { Thread.sleep(60_000); } catch (InterruptedException ignored) {}
					LOADING.remove(uuid);
				});
			}
		}
	}

	private static byte[] download(String uuid) throws Exception {
		HttpResponse<String> prof = HTTP.send(HttpRequest.newBuilder(
				URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid))
				.timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString());
		if (prof.statusCode() != 200) return null;
		JsonObject root = JsonParser.parseString(prof.body()).getAsJsonObject();
		for (var el : root.getAsJsonArray("properties")) {
			JsonObject p = el.getAsJsonObject();
			if (!"textures".equals(p.get("name").getAsString())) continue;
			String json = new String(Base64.getDecoder().decode(p.get("value").getAsString()), StandardCharsets.UTF_8);
			JsonObject tex = JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("textures");
			if (tex == null || !tex.has("SKIN")) return null;
			String url = tex.getAsJsonObject("SKIN").get("url").getAsString().replace("http://", "https://");
			HttpResponse<byte[]> img = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).build(),
					HttpResponse.BodyHandlers.ofByteArray());
			return img.statusCode() == 200 ? img.body() : null;
		}
		return null;
	}

	private static int[] extract(BufferedImage img) {
		int[] out = new int[64];
		for (int y = 0; y < 8; y++) {
			for (int x = 0; x < 8; x++) {
				int face = img.getRGB(8 + x, 8 + y) | 0xFF000000;
				int hat = img.getRGB(40 + x, 8 + y);
				out[y * 8 + x] = (hat >>> 24) > 0x80 ? (hat | 0xFF000000) : face;
			}
		}
		return out;
	}

	/** A plain face in the player's colour while the skin loads. */
	private static int[] placeholder(String uuid) {
		String[] rows = {"HHHHHHHH", "HHHHHHHH", "HSSSSSSH", "SSSSSSSS", "SWBSSBWS", "SSSNNSSS", "SSMMMMSS", "SSSSSSSS"};
		int hair = darken(0xFF000000 | (Math.floorMod((uuid == null ? "" : uuid).hashCode(), 0xFFFFFF)), 0.45f);
		int[] out = new int[64];
		for (int y = 0; y < 8; y++) {
			for (int x = 0; x < 8; x++) {
				out[y * 8 + x] = switch (rows[y].charAt(x)) {
					case 'H' -> hair;
					case 'S' -> 0xFFC99A72;
					case 'W' -> 0xFFFFFFFF;
					case 'B' -> 0xFF3557A8;
					case 'N' -> 0xFFA87A55;
					default -> 0xFF6B3A2A;
				};
			}
		}
		return out;
	}

	static int darken(int argb, float f) {
		int r = (int) (((argb >> 16) & 0xFF) * f), g = (int) (((argb >> 8) & 0xFF) * f), b = (int) ((argb & 0xFF) * f);
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}
}
