package dev.defynex.worldsmith;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Everything about one Worldsmith dimension. Shared by server (saved as JSON) and client (synced). */
public class DimSettings {
	public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	public enum Template { VOID, FLAT, WATER, LAVA_SEA, CLOUDS, STONE, SAND, SNOW }
	public enum Weather { CLEAR, RAIN, THUNDER }
	public enum Particles { NONE, ASH, WHITE_ASH, SPORES, WARPED_SPORES, SNOW, EMBERS, PETALS, BUBBLES, DUST }
	public enum Mode { KEEP, ADVENTURE, SURVIVAL, CREATIVE, SPECTATOR }
	public enum DeathAction { NORMAL, RESPAWN_HERE, SEND_BACK }
	public enum FogType { NORMAL, NONE, THICK, WALL, HEIGHT, PULSE, STORM }
	public enum Pattern { FALL, RISE, DRIFT, SWIRL, STILL, SPARKLE, RAIN }
	public enum VoidAction { DEATH_ACTION, LOOP_TO_TOP }

	/** One layer of particles drifting around players. */
	public static class ParticleLayer {
		public String type = "minecraft:ash";
		public Pattern pattern = Pattern.FALL;
		public float density = 0.4f, speed = 1f;
		public int radius = 20;
	}

	/** A status effect everyone inside always has. */
	public static class Effect {
		public String id = "minecraft:night_vision";
		public int level = 0;
	}

	// identity
	public String id = "";
	public String name = "";
	public Template template = Template.VOID;
	/** Base layers for new chunks, bottom to top: "minecraft:bedrock*1,minecraft:stone*40". Empty for void. */
	public String layers = "";

	// sky and fog
	public boolean customSky = true;
	public int skyColor = 0x78A7FF, fogColor = 0xC0D8FF, waterFogColor = 0x050533, cloudColor = 0xFFFFFF;
	public float fogStart = 0f, fogEnd = 192f;
	public boolean clouds = true;
	public float cloudHeight = 192f;
	public float stars = 0f;
	public float skyLight = 1f;
	public FogType fogType = FogType.NORMAL;
	/** For height fog: fog gets thick below this y. For pulse/storm: how fast it moves. */
	public int fogHeight = 60;
	public float fogSpeed = 1f;
	// sun, moon and stars
	public boolean customCelestial = false;
	public float sunAngle = 0f, moonAngle = 180f, starAngle = 0f;
	public int moonPhase = 0;
	public int sunsetColor = 0xFF8040, skyLightColor = 0xFFFFFF;
	public boolean customSkyLightColor = false;

	// time and weather
	/** -1 = normal day cycle, otherwise the fixed time of day (0-23999). */
	public long time = 6000;
	public Weather weather = Weather.CLEAR;
	public Particles particles = Particles.NONE;
	public float particleDensity = 0.5f;
	public java.util.List<ParticleLayer> particleLayers = new ArrayList<>();
	public float daySpeed = 1f;
	public int borderSize = 0;
	public double borderX = 0, borderZ = 0;
	public java.util.List<Effect> effects = new ArrayList<>();
	public VoidAction voidAction = VoidAction.DEATH_ACTION;

	// physics (multipliers, 1 = normal)
	public float gravity = 1f, jump = 1f, speed = 1f;
	public boolean fallDamage = true;
	/** Players below this height trigger the death action. -999 = off. */
	public int deathY = -999;

	// rules (players; builders are exempt unless testing)
	public Mode mode = Mode.ADVENTURE;
	public boolean hunger = false, pvp = false, protect = true, separateInventory = false;
	public DeathAction deathAction = DeathAction.RESPAWN_HERE;

	// spawn and sound
	public double spawnX = 0.5, spawnY = 65, spawnZ = 0.5;
	public float spawnYaw = 0, spawnPitch = 0;
	public String music = "";
	public float musicVolume = 0.8f;

	public DimSettings copy() {
		return GSON.fromJson(GSON.toJson(this), DimSettings.class);
	}

	public String toJson() { return GSON.toJson(this); }

	public static DimSettings fromJson(String json) {
		DimSettings s = GSON.fromJson(json, DimSettings.class);
		if (s == null) s = new DimSettings();
		s.sanitize();
		return s;
	}

	/** Keeps every value in a safe range, whatever was typed or loaded. */
	public void sanitize() {
		if (id == null) id = "";
		id = cleanId(id);
		if (name == null || name.isBlank()) name = id;
		if (name.length() > 40) name = name.substring(0, 40);
		if (template == null) template = Template.VOID;
		if (layers == null) layers = "";
		if (weather == null) weather = Weather.CLEAR;
		if (particles == null) particles = Particles.NONE;
		if (mode == null) mode = Mode.ADVENTURE;
		if (deathAction == null) deathAction = DeathAction.RESPAWN_HERE;
		if (music == null) music = "";
		if (fogType == null) fogType = FogType.NORMAL;
		if (voidAction == null) voidAction = VoidAction.DEATH_ACTION;
		if (particleLayers == null) particleLayers = new ArrayList<>();
		if (effects == null) effects = new ArrayList<>();
		// older saves: one simple particle setting becomes a layer
		if (particles != Particles.NONE && particleLayers.isEmpty()) {
			ParticleLayer l = new ParticleLayer();
			l.type = switch (particles) {
				case ASH -> "minecraft:ash"; case WHITE_ASH -> "minecraft:white_ash"; case SPORES -> "minecraft:crimson_spore";
				case WARPED_SPORES -> "minecraft:warped_spore"; case SNOW -> "minecraft:snowflake"; case EMBERS -> "minecraft:small_flame";
				case PETALS -> "minecraft:spore_blossom_air"; case BUBBLES -> "minecraft:bubble_pop"; default -> "minecraft:mycelium";
			};
			l.density = particleDensity;
			particleLayers.add(l);
		}
		particles = Particles.NONE;
		while (particleLayers.size() > 6) particleLayers.remove(particleLayers.size() - 1);
		particleLayers.removeIf(java.util.Objects::isNull);
		for (ParticleLayer l : particleLayers) {
			if (l.type == null || l.type.isBlank()) l.type = "minecraft:ash";
			if (l.pattern == null) l.pattern = Pattern.FALL;
			l.density = clamp(l.density, 0, 1);
			l.speed = clamp(l.speed, 0, 4);
			l.radius = Math.max(4, Math.min(48, l.radius));
		}
		while (effects.size() > 6) effects.remove(effects.size() - 1);
		effects.removeIf(e -> e == null || e.id == null || e.id.isBlank());
		for (Effect e : effects) e.level = Math.max(0, Math.min(9, e.level));
		fogHeight = Math.max(-64, Math.min(320, fogHeight));
		fogSpeed = clamp(fogSpeed, 0.1f, 5f);
		sunAngle = ((sunAngle % 360) + 360) % 360;
		moonAngle = ((moonAngle % 360) + 360) % 360;
		starAngle = ((starAngle % 360) + 360) % 360;
		moonPhase = Math.floorMod(moonPhase, 8);
		sunsetColor &= 0xFFFFFF;
		skyLightColor &= 0xFFFFFF;
		daySpeed = clamp(daySpeed, 0, 20);
		borderSize = Math.max(0, Math.min(1_000_000, borderSize));
		fogStart = clamp(fogStart, 0, 1024);
		fogEnd = clamp(fogEnd, fogStart + 1, 2048);
		cloudHeight = clamp(cloudHeight, -64, 512);
		stars = clamp(stars, 0, 1);
		skyLight = clamp(skyLight, 0, 1);
		particleDensity = clamp(particleDensity, 0, 1);
		if (time < -1 || time > 23999) time = Math.floorMod(time, 24000L);
		gravity = clamp(gravity, 0.05f, 4f);
		jump = clamp(jump, 0f, 5f);
		speed = clamp(speed, 0.1f, 5f);
		musicVolume = clamp(musicVolume, 0, 1);
		if (deathY < -999) deathY = -999;
		if (deathY > 400) deathY = 400;
		skyColor &= 0xFFFFFF;
		fogColor &= 0xFFFFFF;
		waterFogColor &= 0xFFFFFF;
		cloudColor &= 0xFFFFFF;
	}

	private static float clamp(float v, float lo, float hi) {
		if (Float.isNaN(v)) return lo;
		return Math.max(lo, Math.min(hi, v));
	}

	public static String cleanId(String raw) {
		String s = raw.toLowerCase(Locale.ROOT).trim().replace(' ', '_').replaceAll("[^a-z0-9_]", "");
		return s.length() > 32 ? s.substring(0, 32) : s;
	}

	/** A new dimension from a template, with matching layers, sky and spawn. */
	public static DimSettings fromTemplate(String id, Template t) {
		DimSettings s = new DimSettings();
		s.id = cleanId(id);
		s.name = s.id;
		s.template = t;
		switch (t) {
			case VOID -> { s.layers = ""; s.spawnY = 65; }
			case FLAT -> { s.layers = "minecraft:bedrock*1,minecraft:stone*60,minecraft:dirt*3,minecraft:grass_block*1"; s.spawnY = 1; }
			case STONE -> { s.layers = "minecraft:bedrock*1,minecraft:deepslate*40,minecraft:stone*24"; s.spawnY = 1; s.skyColor = 0x6C7480; s.fogColor = 0x8A9099; }
			case SAND -> { s.layers = "minecraft:bedrock*1,minecraft:sandstone*58,minecraft:sand*6"; s.spawnY = 1; s.skyColor = 0xE0C48C; s.fogColor = 0xE8D2A0; }
			case SNOW -> { s.layers = "minecraft:bedrock*1,minecraft:stone*58,minecraft:packed_ice*2,minecraft:snow_block*4"; s.spawnY = 1; s.skyColor = 0xC8D8E8; s.fogColor = 0xE4ECF4; s.particles = Particles.SNOW; s.weather = Weather.CLEAR; }
			case WATER -> { s.layers = "minecraft:bedrock*1,minecraft:stone*40,minecraft:gravel*2,minecraft:water*21"; s.spawnY = 2; s.skyColor = 0x2B3036; s.fogColor = 0x2B3036; s.fogEnd = 64; }
			case LAVA_SEA -> { s.layers = "minecraft:bedrock*1,minecraft:basalt*30,minecraft:lava*20"; s.spawnY = 12; s.skyColor = 0x1C0602; s.fogColor = 0x3A0F05; s.fogEnd = 96; s.particles = Particles.ASH; s.time = 18000; }
			case CLOUDS -> { s.layers = ""; s.spawnY = 130; s.clouds = true; s.cloudHeight = 126; s.skyColor = 0x8FA0B3; s.fogColor = 0xB9C2CC; s.fogEnd = 220; s.deathY = 40; }
		}
		// for layered templates spawnY is "blocks above the top layer"; resolved once layers are known
		if (!s.layers.isEmpty()) s.spawnY = -64 + layerHeight(s.layers) + (s.spawnY - 1);
		s.sanitize();
		return s;
	}

	public record Layer(String block, int count) {}

	public static List<Layer> parseLayers(String spec) {
		List<Layer> out = new ArrayList<>();
		if (spec == null || spec.isBlank()) return out;
		for (String part : spec.split(",")) {
			part = part.trim();
			if (part.isEmpty()) continue;
			int star = part.lastIndexOf('*');
			String block = star > 0 ? part.substring(0, star).trim() : part;
			int n = 1;
			if (star > 0) {
				try { n = Integer.parseInt(part.substring(star + 1).trim()); } catch (NumberFormatException ignored) {}
			}
			if (!block.contains(":")) block = "minecraft:" + block;
			out.add(new Layer(block.toLowerCase(Locale.ROOT), Math.max(1, Math.min(384, n))));
		}
		return out;
	}

	public static int layerHeight(String spec) {
		int h = 0;
		for (Layer l : parseLayers(spec)) h += l.count();
		return Math.min(h, 384);
	}
}
