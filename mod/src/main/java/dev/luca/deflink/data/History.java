package dev.luca.deflink.data;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.luca.deflink.DeflinkClient;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Chat history lives on your PC: config/deflink/history/<you>/<friend>.json. The relay keeps nothing. */
public final class History {
	private static final Gson GSON = new Gson();
	private static final int KEEP = 1000;

	private History() {}

	private static Path dir(String me) {
		return FabricLoader.getInstance().getConfigDir().resolve("deflink").resolve("history").resolve(me);
	}

	public static List<ChatMessage> load(String me, String friend) {
		Path f = dir(me).resolve(friend + ".json");
		if (!Files.exists(f)) return new ArrayList<>();
		try {
			List<ChatMessage> list = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), new TypeToken<List<ChatMessage>>() {}.getType());
			if (list == null) return new ArrayList<>();
			// Anything still "sending" when the game closed never made it.
			for (ChatMessage m : list) if (m.state == ChatMessage.State.SENDING) m.state = ChatMessage.State.FAILED;
			return new ArrayList<>(list);
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Couldn't read chat history {}", f, e);
			return new ArrayList<>();
		}
	}

	public static void save(String me, String friend, List<ChatMessage> messages) {
		try {
			Path d = dir(me);
			Files.createDirectories(d);
			List<ChatMessage> keep = messages.size() > KEEP ? messages.subList(messages.size() - KEEP, messages.size()) : messages;
			Files.writeString(d.resolve(friend + ".json"), GSON.toJson(keep), StandardCharsets.UTF_8);
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Couldn't save chat history", e);
		}
	}

	/** uuid -> last known name, so old conversations still show a name. */
	public static java.util.Map<String, String> loadNames(String me) {
		Path f = dir(me).resolve("_names.json");
		try {
			if (Files.exists(f)) {
				java.util.Map<String, String> m = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), new TypeToken<java.util.Map<String, String>>() {}.getType());
				if (m != null) return new java.util.HashMap<>(m);
			}
		} catch (Exception ignored) {
		}
		return new java.util.HashMap<>();
	}

	public static void saveNames(String me, java.util.Map<String, String> names) {
		try {
			Files.createDirectories(dir(me));
			Files.writeString(dir(me).resolve("_names.json"), GSON.toJson(names), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}

	/** Friends we have a saved conversation with. */
	public static List<String> conversations(String me) {
		List<String> out = new ArrayList<>();
		Path d = dir(me);
		if (!Files.isDirectory(d)) return out;
		try (var files = Files.list(d)) {
			files.forEach(p -> {
				String n = p.getFileName().toString();
				if (n.endsWith(".json") && !n.startsWith("_")) out.add(n.substring(0, n.length() - 5));
			});
		} catch (Exception ignored) {
		}
		return out;
	}
}
