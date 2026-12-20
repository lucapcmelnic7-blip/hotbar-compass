package dev.defynex.purgatory.client;

import net.minecraft.client.MinecraftClient;

/**
 * The fog each sector must have, whatever fog or brightness mods the player runs: applied on top of the vanilla
 * fog, so "no fog" and "fullbright" mods can't lift the dark.
 */
public final class ThickFog {
	private ThickFog() {}

	/** {start, end, r, g, b} (colour < 0 = leave as is), or null outside Purgatory. */
	public static float[] get() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return null;
		var id = mc.world.getRegistryKey().getValue();
		if (!id.getNamespace().equals("purgatory")) return null;
		return switch (id.getPath()) {
			case "lake" -> new float[]{0, 15, 0, 0, 0};
			case "hollow" -> new float[]{0, 40, 0, 0, 0};
			case "forest" -> new float[]{3, 44, -1, 0, 0};
			case "mountain" -> new float[]{4, 64, -1, 0, 0};
			case "caves" -> new float[]{6, 56, -1, 0, 0};
			case "ash" -> new float[]{36, 190, -1, 0, 0};
			case "lava" -> new float[]{18, 150, -1, 0, 0};
			default -> null;
		};
	}

	/** In the dark sectors the gamma setting counts for nothing (fullbright included). */
	public static boolean noGamma() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return false;
		var id = mc.world.getRegistryKey().getValue();
		return id.getNamespace().equals("purgatory") && (id.getPath().equals("lake") || id.getPath().equals("hollow"));
	}
}
