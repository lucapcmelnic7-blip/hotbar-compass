package dev.defynex.purgatory;

import net.minecraft.server.world.ServerWorld;

/**
 * Storms: the snowstorm in the Frozen Wood, the ash storm in the Ash. Every few minutes one rolls in for a minute or so.
 * Each storm blows from one direction; standing behind something solid keeps you out of it.
 */
public final class Storms {
	public static final Storms FOREST = new Storms(Sector.FOREST, 60 * 6, 180, 60, 30);
	public static final Storms ASH = new Storms(Sector.ASH, 60 * 4, 150, 45, 30);

	private final Sector sector;
	private final int gap, gapRand, len, lenRand;
	private long nextStart = -1, end = -1;
	public double dx = 1, dz = 0;

	private Storms(Sector sector, int gap, int gapRand, int len, int lenRand) {
		this.sector = sector;
		this.gap = gap;
		this.gapRand = gapRand;
		this.len = len;
		this.lenRand = lenRand;
	}

	public static Storms of(Sector s) { return s == Sector.FOREST ? FOREST : s == Sector.ASH ? ASH : null; }

	public static boolean active(ServerWorld w) {
		Storms s = of(Sector.of(w.getRegistryKey()));
		return s != null && w.getTime() < s.end;
	}

	public void tick(ServerWorld w) {
		long t = w.getTime();
		if (nextStart < 0 || t > end + 20L * 60 * 30) nextStart = t + 20 * 60 * 3;
		if (t >= nextStart && t >= end) {
			end = t + 20L * (len + w.getRandom().nextInt(lenRand + 1));
			nextStart = end + 20L * (gap + w.getRandom().nextInt(gapRand + 1));
			double a = w.getRandom().nextDouble() * Math.PI * 2;
			dx = Math.cos(a);
			dz = Math.sin(a);
		}
	}

	/** 0..1 how strong the storm is right now (ramps in and out over 8 seconds). */
	public float strength(ServerWorld w) {
		long t = w.getTime();
		if (t >= end) return 0;
		long started = end - 20L * (len + lenRand); // approximate; only for the ramp-in
		return Math.min(1f, Math.min(end - t, Math.max(0, t - started) + 160) / 160f);
	}

	public void forceStart(ServerWorld w) { nextStart = w.getTime(); end = -1; }
}
