package dev.luca.deflink.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.luca.deflink.DeflinkClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Saved in config/deflink.json. */
public class DeflinkConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static DeflinkConfig instance = new DeflinkConfig();

	/** Where the relay lives. Change this to your own relay's address. */
	public String relayUrl = "ws://localhost:8787";
	/** Let friends see which server you're on. */
	public boolean shareServer = true;
	/** Show popups for messages and friend requests. */
	public boolean toasts = true;

	public static DeflinkConfig get() {
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("deflink.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				DeflinkConfig c = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), DeflinkConfig.class);
				if (c != null) instance = c;
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Couldn't read deflink.json, using defaults", e);
			}
		}
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(instance), StandardCharsets.UTF_8);
		} catch (IOException e) {
			DeflinkClient.LOGGER.warn("Couldn't save deflink.json", e);
		}
	}
}
