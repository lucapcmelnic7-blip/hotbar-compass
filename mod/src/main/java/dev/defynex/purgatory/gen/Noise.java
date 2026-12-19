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

	/** Several octaves of value noise, 0..1, softer and more natural than {@link #fbm}. */
	public static double octaves(long seed, double x, double z, double scale, int n) {
		double sum = 0, amp = 1, norm = 0, f = 1 / scale;
		for (int i = 0; i < n; i++) {
			sum += value(seed + i * 101L, x * f, z * f) * amp;
			norm += amp;
			amp *= 0.5;
			f *= 2.03;
		}
		return sum / norm;
	}

	/** Ridged noise, 0..1: sharp crests at 1 (mountain spines), wide troughs near 0. */
	public static double ridged(long seed, double x, double z, double scale, int n) {
		double sum = 0, amp = 1, norm = 0, f = 1 / scale, weight = 1;
		for (int i = 0; i < n; i++) {
			double v = 1 - Math.abs(value(seed + i * 131L, x * f, z * f) * 2 - 1);
			v *= v;
			v *= weight;
			weight = Math.min(1, v * 2);
			sum += v * amp;
			norm += amp;
			amp *= 0.5;
			f *= 2.1;
		}
		return sum / norm;
	}

	/** 3D value noise, 0..1 (for caves). */
	public static double value3(long seed, double x, double y, double z) {
		long x0 = (long) Math.floor(x), y0 = (long) Math.floor(y), z0 = (long) Math.floor(z);
		double fx = smooth(x - x0), fy = smooth(y - y0), fz = smooth(z - z0);
		double v000 = hash(seed + y0 * 0x632BE5ABL, x0, z0), v100 = hash(seed + y0 * 0x632BE5ABL, x0 + 1, z0);
		double v010 = hash(seed + (y0 + 1) * 0x632BE5ABL, x0, z0), v110 = hash(seed + (y0 + 1) * 0x632BE5ABL, x0 + 1, z0);
		double v001 = hash(seed + y0 * 0x632BE5ABL, x0, z0 + 1), v101 = hash(seed + y0 * 0x632BE5ABL, x0 + 1, z0 + 1);
		double v011 = hash(seed + (y0 + 1) * 0x632BE5ABL, x0, z0 + 1), v111 = hash(seed + (y0 + 1) * 0x632BE5ABL, x0 + 1, z0 + 1);
		double a = lerp(lerp(v000, v100, fx), lerp(v010, v110, fx), fy);
		double b = lerp(lerp(v001, v101, fx), lerp(v011, v111, fx), fy);
		return lerp(a, b, fz);
	}

	public static double lerp(double a, double b, double t) { return a + (b - a) * t; }

	/** Hash of a block position (for scattering details). */
	public static double hash3(long seed, long x, long y, long z) {
		return hash(seed ^ (y * 0x27D4EB2F165667C5L), x, z);
	}

	private static double quint(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }

	private static double g(long seed, long ix, long iz, double dx, double dz) {
		double a = hash(seed, ix, iz) * Math.PI * 2;
		return Math.cos(a) * dx + Math.sin(a) * dz;
	}

	/** 2D gradient noise, about -1..1 (no grid look). Same as tools/noise.py grad(). */
	public static double grad(long seed, double x, double z) {
		long x0 = (long) Math.floor(x), z0 = (long) Math.floor(z);
		double fx = x - x0, fz = z - z0;
		double n00 = g(seed, x0, z0, fx, fz), n10 = g(seed, x0 + 1, z0, fx - 1, fz);
		double n01 = g(seed, x0, z0 + 1, fx, fz - 1), n11 = g(seed, x0 + 1, z0 + 1, fx - 1, fz - 1);
		double u = quint(fx), v = quint(fz);
		return (n00 + (n10 - n00) * u + (n01 - n00) * v + (n00 - n10 - n01 + n11) * u * v) * 1.41;
	}

	private static final double[] ROT_C = new double[8], ROT_S = new double[8];
	static {
		double[] a = {0.0, 0.61, 1.27, 2.03, 2.71, 3.37, 4.11, 4.79};
		for (int i = 0; i < 8; i++) { ROT_C[i] = Math.cos(a[i]); ROT_S[i] = Math.sin(a[i]); }
	}

	/** Gradient fbm, each octave rotated, 0..1. */
	public static double fbm2(long seed, double x, double z, double scale, int n) {
		double s = 0, amp = 1, norm = 0, f = 1 / scale;
		for (int i = 0; i < n; i++) {
			double xr = (x * ROT_C[i] - z * ROT_S[i]) * f, zr = (x * ROT_S[i] + z * ROT_C[i]) * f;
			s += grad(seed + i * 101L, xr, zr) * amp;
			norm += amp;
			amp *= 0.5;
			f *= 2;
		}
		return Math.max(0, Math.min(1, s / norm * 0.5 + 0.5));
	}

	/** Ridged gradient noise, 0..1: crests near 1. */
	public static double ridge2(long seed, double x, double z, double scale, int n) {
		double s = 0, amp = 1, norm = 0, f = 1 / scale, w = 1;
		for (int i = 0; i < n; i++) {
			double xr = (x * ROT_C[i] - z * ROT_S[i]) * f, zr = (x * ROT_S[i] + z * ROT_C[i]) * f;
			double v = 1 - Math.abs(grad(seed + i * 131L, xr, zr));
			v *= v;
			v *= w;
			w = Math.max(0, Math.min(1, v * 1.6));
			s += v * amp;
			norm += amp;
			amp *= 0.5;
			f *= 2;
		}
		return s / norm;
	}
}
