package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YouTube and Spotify links in team chat get a card: picture, title, channel/artist, and a button
 * that opens it. (Playing the video or song inside Minecraft isn't possible without extra programs.)
 */
public final class LinkPreview {
	private LinkPreview() {}

	public record Info(String url, boolean youtube, String title, String author, Identifier thumb, int w, int h) {}

	private static final Pattern YT = Pattern.compile("https?://(?:www\\.|m\\.|music\\.)?(?:youtube\\.com/(?:watch\\?[^\\s]*v=|shorts/|live/)|youtu\\.be/)[A-Za-z0-9_-]{6,}[^\\s]*");
	private static final Pattern SP = Pattern.compile("https?://open\\.spotify\\.com/(?:intl-[a-z]+/)?(?:track|album|playlist|episode|artist|show)/[A-Za-z0-9]+[^\\s]*");
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NORMAL).build();
	private static final Map<String, Info> DONE = new ConcurrentHashMap<>();
	private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
	private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

	/** The first YouTube or Spotify link in a message, or null. */
	public static String find(String text) {
		if (text == null || text.length() < 12) return null;
		Matcher m = YT.matcher(text);
		if (m.find()) return m.group();
		m = SP.matcher(text);
		return m.find() ? m.group() : null;
	}

	/** Card info for this link (null while it's still loading or if it can't be loaded). */
	public static Info get(String url) {
		Info i = DONE.get(url);
		if (i != null || FAILED.contains(url) || !PENDING.add(url)) return i;
		Thread t = new Thread(() -> load(url), "Deflink link preview");
		t.setDaemon(true);
		t.start();
		return null;
	}

	public static boolean failed(String url) { return FAILED.contains(url); }

	private static void load(String url) {
		try {
			boolean yt = YT.matcher(url).matches();
			String api = (yt ? "https://www.youtube.com/oembed?format=json&url=" : "https://open.spotify.com/oembed?url=")
					+ URLEncoder.encode(url, StandardCharsets.UTF_8);
			HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(api)).timeout(Duration.ofSeconds(8))
					.header("User-Agent", "Deflink").build(), HttpResponse.BodyHandlers.ofString());
			if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode());
			JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
			String title = o.has("title") ? o.get("title").getAsString() : url;
			String author = o.has("author_name") ? o.get("author_name").getAsString() : (yt ? "YouTube" : "Spotify");
			String thumbUrl = o.has("thumbnail_url") ? o.get("thumbnail_url").getAsString() : null;
			NativeImage img = null;
			if (thumbUrl != null && thumbUrl.startsWith("https://")) {
				HttpResponse<byte[]> tr = HTTP.send(HttpRequest.newBuilder(URI.create(thumbUrl)).timeout(Duration.ofSeconds(8)).build(),
						HttpResponse.BodyHandlers.ofByteArray());
				if (tr.statusCode() == 200 && tr.body().length < 4_000_000) {
					java.awt.image.BufferedImage bi = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(tr.body()));
					if (bi != null) {
						// keep it small: the card only shows a little picture
						int w = Math.min(bi.getWidth(), 320), h = Math.max(1, bi.getHeight() * w / bi.getWidth());
						img = new NativeImage(w, h, false);
						for (int y = 0; y < h; y++)
							for (int x = 0; x < w; x++)
								img.setColorArgb(x, y, bi.getRGB(x * bi.getWidth() / w, y * bi.getHeight() / h) | 0xFF000000);
					}
				}
			}
			NativeImage fin = img;
			MinecraftClient.getInstance().execute(() -> {
				Identifier id = null;
				int w = 16, h = 9;
				if (fin != null) {
					id = Identifier.of(DeflinkClient.MOD_ID, "link/" + Integer.toHexString(url.hashCode()));
					MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "deflink link", fin));
					w = fin.getWidth();
					h = fin.getHeight();
				}
				DONE.put(url, new Info(url, yt, title, author, id, w, h));
				PENDING.remove(url);
			});
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Link preview failed for {}", url, e);
			FAILED.add(url);
			PENDING.remove(url);
		}
	}
}
