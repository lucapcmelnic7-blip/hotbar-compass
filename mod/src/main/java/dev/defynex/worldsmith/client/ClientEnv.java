package dev.defynex.worldsmith.client;

import dev.defynex.worldsmith.DimSettings;
import net.minecraft.client.MinecraftClient;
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
		if (a == EnvironmentAttributes.AMBIENT_PARTICLES_VISUAL) return particles(d);
		if (a == EnvironmentAttributes.MUSIC_VOLUME_AUDIO && !d.music.isEmpty()) return 0f;
		if (!d.customSky) return null;
		if (a == EnvironmentAttributes.SKY_COLOR_VISUAL) return 0xFF000000 | d.skyColor;
		if (a == EnvironmentAttributes.FOG_COLOR_VISUAL) return 0xFF000000 | d.fogColor;
		if (a == EnvironmentAttributes.FOG_START_DISTANCE_VISUAL) return d.fogStart;
		if (a == EnvironmentAttributes.FOG_END_DISTANCE_VISUAL) return d.fogEnd;
		if (a == EnvironmentAttributes.SKY_FOG_END_DISTANCE_VISUAL) return Math.max(d.fogEnd, 16f);
		if (a == EnvironmentAttributes.WATER_FOG_COLOR_VISUAL) return 0xFF000000 | d.waterFogColor;
		if (a == EnvironmentAttributes.CLOUD_COLOR_VISUAL) return d.clouds ? 0xCC000000 | d.cloudColor : 0x00FFFFFF;
		if (a == EnvironmentAttributes.CLOUD_HEIGHT_VISUAL) return d.clouds ? d.cloudHeight : 4000f;
		if (a == EnvironmentAttributes.STAR_BRIGHTNESS_VISUAL) return d.stars;
		if (a == EnvironmentAttributes.SKY_LIGHT_FACTOR_VISUAL) return d.skyLight;
		return null;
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
