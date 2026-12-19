package dev.defynex.purgatory;

import net.minecraft.server.world.ServerWorld;

/**
 * Snowstorms in the Frozen Wood: every 6 to 9 minutes one rolls in for 60 to 90 seconds.
 * In a storm the cold bites 2.6x faster unless you're under something (the big trees' roots).
 */
public final class Storms {
	private Storms() {}

	private static long nextStart = -1, end = -1;

	public static boolean active(ServerWorld w) {
		if (Sector.of(w.getRegistryKey()) != Sector.FOREST) return false;
		return w.getTime() < end;
	}

	public static void tick(ServerWorld forest) {
		long t = forest.getTime();
		if (nextStart < 0) nextStart = t + 20 * 60 * 4;
		if (t >= nextStart && t >= end) {
			if (end > 0 && t > end + 20 * 60 * 30) { nextStart = t + 20 * 60 * 4; return; } // the world was asleep; start fresh
			end = t + 20 * (60 + forest.getRandom().nextInt(31));
			nextStart = end + 20 * (60 * 6 + forest.getRandom().nextInt(180));
		}
	}

	/** 0..1 how strong the storm is right now (ramps in and out over 8 seconds). */
	public static float strength(ServerWorld w) {
		if (!active(w)) return 0;
		long left = end - w.getTime();
		return Math.min(1f, left / 160f);
	}
}
