package dev.defynex.purgatory.gen;

/** Small deterministic hash + value noise, so terrain and gameplay checks agree everywhere. */
public final class Noise {
	private Noise() {}

	public static long mix(long h) {
		h ^= h >>> 33;
		h *= 0xff51afd7ed558ccdL;
		h ^= h >>> 33;
		h *= 0xc4ceb9fe1a85ec53L;
		h ^= h >>> 33;
		return h;
	}

	/** Uniform 0..1 for an integer lattice point. */
	public static double hash(long seed, long x, long z) {
		long h = mix(seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL));
		return (h >>> 11) * 0x1.0p-53;
	}

	public static double hash(long seed, long a) {
		return hash(seed, a, 0x5bd1e995L);
	}

	private static double smooth(double t) {
		return t * t * (3 - 2 * t);
	}

	/** Smooth value noise in 0..1. */
	public static double value(long seed, double x, double z) {
		long x0 = (long) Math.floor(x), z0 = (long) Math.floor(z);
		double fx = smooth(x - x0), fz = smooth(z - z0);
		double a = hash(seed, x0, z0), b = hash(seed, x0 + 1, z0);
		double c = hash(seed, x0, z0 + 1), d = hash(seed, x0 + 1, z0 + 1);
		double top = a + (b - a) * fx, bottom = c + (d - c) * fx;
		return top + (bottom - top) * fz;
	}

	/** Two octaves, 0..1. */
	public static double fbm(long seed, double x, double z, double scale) {
		return (value(seed, x / scale, z / scale) * 2 + value(seed + 17, x / (scale / 2.3), z / (scale / 2.3))) / 3;
	}
}
