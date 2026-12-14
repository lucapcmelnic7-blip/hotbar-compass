package dev.defynex.worldsmith.client;

import dev.defynex.worldsmith.DimSettings;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.world.attribute.AmbientParticle;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributes;

import java.util.List;

/** The settings of the Worldsmith dimension you are in, and the sky/fog values they override. */
public final class ClientEnv {
	private ClientEnv() {}

	private static volatile DimSettings current;

	public static void set(String json) {
		current = json == null || json.isEmpty() ? null : DimSettings.fromJson(json);
		Audio.music(current == null ? "" : current.music, current == null ? 0 : current.musicVolume);
	}

	public static DimSettings get() { return current; }

	public static boolean inside() {
		DimSettings d = current;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (d == null || mc.world == null) return false;
		var id = mc.world.getRegistryKey().getValue();
		return id.getNamespace().equals("worldsmith") && id.getPath().equals(d.id);
	}

	private static boolean active() {
		DimSettings d = current;
		if (d == null) return false;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!mc.isOnThread() || mc.world == null) return false;
		var id = mc.world.getRegistryKey().getValue();
		return id.getNamespace().equals("worldsmith") && id.getPath().equals(d.id);
	}

	/** Our value for an attribute, or null to leave the game's own value. */
	public static Object override(EnvironmentAttribute<?> a) {
		if (!active()) return null;
		DimSettings d = current;
		if (a == EnvironmentAttributes.AMBIENT_PARTICLES_VISUAL) return List.of(); // Worldsmith spawns its own particle layers
		if (d.customCelestial) {
			if (a == EnvironmentAttributes.SUN_ANGLE_VISUAL) return d.sunAngle;
			if (a == EnvironmentAttributes.MOON_ANGLE_VISUAL) return d.moonAngle;
			if (a == EnvironmentAttributes.STAR_ANGLE_VISUAL) return d.starAngle;
			if (a == EnvironmentAttributes.SUNRISE_SUNSET_COLOR_VISUAL) return 0xFF000000 | d.sunsetColor;
			if (a == EnvironmentAttributes.MOON_PHASE_VISUAL) return net.minecraft.world.MoonPhase.values()[d.moonPhase % net.minecraft.world.MoonPhase.values().length];
		}
		if (d.customSkyLightColor && a == EnvironmentAttributes.SKY_LIGHT_COLOR_VISUAL) return 0xFF000000 | d.skyLightColor;
		if (a == EnvironmentAttributes.MUSIC_VOLUME_AUDIO && !d.music.isEmpty()) return 0f;
		if (!d.customSky) return null;
		if (a == EnvironmentAttributes.SKY_COLOR_VISUAL) return 0xFF000000 | d.skyColor;
		if (a == EnvironmentAttributes.FOG_COLOR_VISUAL) return 0xFF000000 | d.fogColor;
		if (a == EnvironmentAttributes.FOG_START_DISTANCE_VISUAL) return fog(d)[0];
		if (a == EnvironmentAttributes.FOG_END_DISTANCE_VISUAL) return fog(d)[1];
		if (a == EnvironmentAttributes.SKY_FOG_END_DISTANCE_VISUAL) return Math.max(fog(d)[1], 16f);
		if (a == EnvironmentAttributes.WATER_FOG_COLOR_VISUAL) return 0xFF000000 | d.waterFogColor;
		if (a == EnvironmentAttributes.CLOUD_COLOR_VISUAL) return d.clouds ? 0xCC000000 | d.cloudColor : 0x00FFFFFF;
		if (a == EnvironmentAttributes.CLOUD_HEIGHT_VISUAL) return d.clouds ? d.cloudHeight : 4000f;
		if (a == EnvironmentAttributes.STAR_BRIGHTNESS_VISUAL) return d.stars;
		if (a == EnvironmentAttributes.SKY_LIGHT_FACTOR_VISUAL) return d.skyLight;
		return null;
	}

	private static long fogFrame = -1;
	private static final float[] fogCache = new float[2];

	/** Fog start and end for this frame, after the fog type is applied. */
	static float[] fog(DimSettings d) {
		MinecraftClient mc = MinecraftClient.getInstance();
		long frame = mc.world == null ? 0 : mc.world.getTime() * 4 + (long) (mc.getRenderTickCounter().getTickProgress(false) * 4);
		if (frame == fogFrame) return fogCache;
		fogFrame = frame;
		float start = d.fogStart, end = d.fogEnd;
		double t = (mc.world == null ? 0 : mc.world.getTime()) + mc.getRenderTickCounter().getTickProgress(false);
		switch (d.fogType) {
			case NONE -> { start = 1000f; end = 4000f; }
			case THICK -> { start = 0f; end = Math.max(4f, d.fogEnd * 0.25f); }
			case WALL -> start = Math.max(0f, end - 1.5f);
			case HEIGHT -> {
				double y = mc.gameRenderer.getCamera().getCameraPos().y;
				float k = (float) MathHelper.clamp((d.fogHeight - y) / 12.0 + 0.5, 0, 1);
				start = MathHelper.lerp(k, d.fogStart, 0f);
				end = MathHelper.lerp(k, d.fogEnd, Math.max(5f, d.fogEnd * 0.1f));
			}
			case PULSE -> {
				float k = (float) (0.5 + 0.5 * Math.sin(t * 0.05 * d.fogSpeed));
				start = MathHelper.lerp(k, 0f, d.fogStart);
				end = MathHelper.lerp(k, Math.max(4f, d.fogEnd * 0.3f), d.fogEnd);
			}
			case STORM -> {
				double n = Math.sin(t * 0.13 * d.fogSpeed) * 0.5 + Math.sin(t * 0.071 * d.fogSpeed + 2) * 0.35 + Math.sin(t * 0.31 * d.fogSpeed) * 0.15;
				float k = (float) MathHelper.clamp(0.55 + n * 0.6, 0, 1);
				start = MathHelper.lerp(k, 0f, d.fogStart);
				end = MathHelper.lerp(k, Math.max(4f, d.fogEnd * 0.2f), d.fogEnd);
			}
			default -> {}
		}
		fogCache[0] = start;
		fogCache[1] = Math.max(start + 0.5f, end);
		return fogCache;
	}

	private static List<AmbientParticle> particles(DimSettings d) {
		ParticleEffect p = switch (d.particles) {
			case NONE -> null;
			case ASH -> ParticleTypes.ASH;
			case WHITE_ASH -> ParticleTypes.WHITE_ASH;
			case SPORES -> ParticleTypes.CRIMSON_SPORE;
			case WARPED_SPORES -> ParticleTypes.WARPED_SPORE;
			case SNOW -> ParticleTypes.SNOWFLAKE;
			case EMBERS -> ParticleTypes.SMALL_FLAME;
			case PETALS -> ParticleTypes.SPORE_BLOSSOM_AIR;
			case BUBBLES -> ParticleTypes.BUBBLE_POP;
			case DUST -> ParticleTypes.MYCELIUM;
		};
		if (p == null) return List.of();
		return List.of(new AmbientParticle(p, 0.002f + d.particleDensity * 0.12f));
	}
}
