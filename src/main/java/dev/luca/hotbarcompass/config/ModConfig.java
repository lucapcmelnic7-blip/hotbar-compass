package dev.luca.hotbarcompass.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.luca.hotbarcompass.HotbarCompassClient;
import dev.luca.hotbarcompass.marks.MarkStyle;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** All settings, saved to config/hotbarcompass.json. */
public class ModConfig {
	public enum Swing { OFF, LOW, MEDIUM, HIGH }
	public enum Position { NEXT_TO_HOTBAR, TOP_LEFT, TOP_RIGHT, BOTTOM_RIGHT }
	public enum MarkAnimation { NONE, BOB, SPIN, BOB_AND_SPIN }

	public static class Mark {
		public String name;
		public MarkStyle style;

		public Mark(String name, MarkStyle style) {
			this.name = name;
			this.style = style;
		}
	}

	public int configVersion = 0; // set by sanitize()

	// --- Compass
	public boolean compassEnabled = true;
	public Position position = Position.NEXT_TO_HOTBAR;
	public float compassScale = 1.0f;
	public float compassOpacity = 1.0f;
	public boolean showDirection = true;
	public boolean showDegrees = true;
	public boolean showAxisHint = false;
	public Swing swing = Swing.MEDIUM;
	public boolean hideWithF3 = true;

	// --- Counters
	public boolean countersEnabled = true;
	public boolean countTotems = true;
	public boolean countCarts = true;

	// --- Marks
	public boolean marksEnabled = true;
	public MarkStyle defaultMarkStyle = MarkStyle.GEM;
	public float markSize = 1.0f;
	public MarkAnimation markAnimation = MarkAnimation.BOB;
	public boolean showMarkDistance = true;
	public boolean markThroughWalls = true;
	/** 0 = infinite */
	public int markMaxDistance = 0;
	/** key = lower-case player name */
	public Map<String, Mark> marks = new LinkedHashMap<>();

	// --- Shield (your own shield, first person)
	public boolean shieldEnabled = false;
	public int shieldColor = 0x3C96DC;      // RGB
	public float shieldTransparency = 0.0f; // 0 = solid, 0.9 = almost invisible
	public float shieldOffsetX = 0.0f;
	public float shieldOffsetY = 0.0f;
	public float shieldOffsetZ = 0.0f;
	public float shieldScale = 1.0f;

	// --- Sounds (file names inside config/hotbarcompass/sounds, null = vanilla sound)
	public String totemSound = null;
	public String shieldBreakSound = null;
	public String maceHitSound = null;
	public float customSoundVolume = 1.0f;

	// ---------------------------------------------------------------------

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ModConfig instance;

	public static ModConfig get() {
		if (instance == null) load();
		return instance;
	}

	public static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("hotbarcompass.json");
	}

	public static Path dataDir() {
		return FabricLoader.getInstance().getConfigDir().resolve("hotbarcompass");
	}

	public static void load() {
		Path file = configFile();
		ModConfig loaded = null;
		if (Files.exists(file)) {
			try (Reader r = Files.newBufferedReader(file)) {
				loaded = GSON.fromJson(r, ModConfig.class);
			} catch (Exception e) {
				HotbarCompassClient.LOGGER.warn("Could not read {}, using defaults", file, e);
			}
		}
		instance = loaded != null ? loaded : new ModConfig();
		instance.sanitize();
	}

	public static void save() {
		try {
			Files.createDirectories(configFile().getParent());
			try (Writer w = Files.newBufferedWriter(configFile())) {
				GSON.toJson(get(), w);
			}
		} catch (Exception e) {
			HotbarCompassClient.LOGGER.warn("Could not save config", e);
		}
	}

	private void sanitize() {
		if (configVersion < 2) { // 2.0.3: marks default to infinite range
			markMaxDistance = 0;
			configVersion = 2;
		}
		if (position == null) position = Position.NEXT_TO_HOTBAR;
		if (swing == null) swing = Swing.MEDIUM;
		if (defaultMarkStyle == null) defaultMarkStyle = MarkStyle.GEM;
		if (markAnimation == null) markAnimation = MarkAnimation.BOB;
		if (marks == null) marks = new LinkedHashMap<>();
		marks.values().removeIf(m -> m == null || m.name == null);
		marks.values().forEach(m -> { if (m.style == null) m.style = defaultMarkStyle; });
	}

	public static String key(String playerName) {
		return playerName.toLowerCase(Locale.ROOT);
	}
}
