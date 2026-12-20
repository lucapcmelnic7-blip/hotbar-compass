package dev.defynex.purgatory.client;

import dev.defynex.purgatory.net.Net;
import net.minecraft.client.MinecraftClient;

/**
 * The fog each place must have, drawn by Purgatory itself over the finished picture (see {@link FogPass}),
 * so "no fog" and "fullbright" mods can't lift it.
 */
public final class ThickFog {
	private ThickFog() {}

	/** One look of fog. */
	public record Look(float r, float g, float b, float skyCover, float start, float end, float strength, float wisps,
					   float topY, float fade, float ground) {}

	private static Net.Shrine shrine;
	private static float shrineMix = 0;

	public static void shrine(Net.Shrine s) { shrine = s.world().isEmpty() ? null : s; }

	private static Look sector(String path) {
		return switch (path) {
			// a lake of ink: nothing past a dozen blocks
			case "lake" -> new Look(0f, 0f, 0f, 1f, 5f, 36f, 0.97f, 0.15f, 0, 0, 0);
			// the Ridge drowns in white: wisps blow through it
			case "mountain" -> new Look(0.91f, 0.93f, 0.95f, 0.9f, 3f, 46f, 1f, 0.45f, 150f, 40f, 0.25f);
			case "forest" -> new Look(0.55f, 0.6f, 0.66f, 0.75f, 2f, 38f, 1f, 0.3f, 0, 0, 0);
			case "hollow" -> new Look(0f, 0f, 0f, 1f, 0f, 30f, 1f, 0.1f, 0, 0, 0);
			case "caves" -> new Look(0.03f, 0.03f, 0.04f, 1f, 4f, 46f, 1f, 0.15f, 0, 0, 0);
			case "ash" -> new Look(0.36f, 0.35f, 0.34f, 0.7f, 8f, 95f, 1f, 0.35f, 0, 0, 0);
			case "sky" -> new Look(0.86f, 0.9f, 0.96f, 0f, 60f, 190f, 0.8f, 0.2f, 0, 0, 0);
			case "lava" -> new Look(0.22f, 0.06f, 0.03f, 0.55f, 12f, 120f, 1f, 0.25f, 0, 0, 0);
			default -> null;
		};
	}

	/** The fog for this frame, or null for none. */
	public static Look get() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null) return null;
		var id = mc.world.getRegistryKey().getValue();
		if (id.getNamespace().equals("purgatory")) return sector(id.getPath());
		// round the skull: a low grey-violet haze that thickens as you come near
		float want = 0;
		if (shrine != null && id.toString().equals(shrine.world())) {
			double d = Math.hypot(mc.player.getX() - shrine.x(), mc.player.getZ() - shrine.z());
			want = (float) Math.max(0, Math.min(1, (130 - d) / 60));
		}
		shrineMix += (want - shrineMix) * 0.02f;
		if (shrineMix < 0.01f) return null;
		float m = shrineMix;
		return new Look(0.25f, 0.23f, 0.28f, 0.35f * m, 4f, 40f + (1 - m) * 120f, 0.92f * m, 0.5f,
				shrine.y() + 6f, 10f, 0.35f * m);
	}

	/** In the dark places the gamma setting counts for nothing (fullbright included). */
	public static boolean noGamma() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return false;
		var id = mc.world.getRegistryKey().getValue();
		return id.getNamespace().equals("purgatory") && (id.getPath().equals("lake") || id.getPath().equals("hollow") || id.getPath().equals("caves"));
	}
}
