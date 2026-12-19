package dev.defynex.purgatory.gen;

/**
 * Where the ways out are. The world is cut into 500x500 cells and every cell holds one exit at a random
 * spot (never near a cell edge), except the cell you arrive in. Finding one is a real search: no hints.
 */
public final class Exits {
	private Exits() {}

	public static final int CELL = 500;
	/** Exits stay this far from cell edges, so a structure around them never spans two cells. */
	private static final int MARGIN = 70;

	/** The exit in cell (cx, cz): {x, z}, or null for the arrival cell. */
	public static double[] inCell(long seed, int cx, int cz) {
		if (cx == 0 && cz == 0) return null;
		double x = cx * CELL + MARGIN + Noise.hash(seed ^ 0xE817L, cx, cz) * (CELL - 2 * MARGIN);
		double z = cz * CELL + MARGIN + Noise.hash(seed ^ 0x2A31L, cx, cz) * (CELL - 2 * MARGIN);
		return new double[]{Math.floor(x) + 0.5, Math.floor(z) + 0.5};
	}

	/** The exit of the cell this point is in (null in the arrival cell). */
	public static double[] near(long seed, double x, double z) {
		return inCell(seed, Math.floorDiv((int) Math.floor(x), CELL), Math.floorDiv((int) Math.floor(z), CELL));
	}

	/** Distance from this point to its cell's exit, or infinity. */
	public static double distance(long seed, double x, double z) {
		double[] e = near(seed, x, z);
		return e == null ? Double.MAX_VALUE : Terrain.dist(x, z, e[0], e[1]);
	}

	/** The closest exit in this or a neighbouring cell (admin help and tests). */
	public static double[] nearest(long seed, double x, double z) {
		int cx = Math.floorDiv((int) Math.floor(x), CELL), cz = Math.floorDiv((int) Math.floor(z), CELL);
		double[] best = null;
		double bd = Double.MAX_VALUE;
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
			double[] e = inCell(seed, cx + dx, cz + dz);
			if (e == null) continue;
			double d = Terrain.dist(x, z, e[0], e[1]);
			if (d < bd) { bd = d; best = e; }
		}
		return best;
	}

	/** Arrival point: the middle of the first cell, so the nearest exit is always a real walk away. */
	public static final int ARRIVE_X = CELL / 2, ARRIVE_Z = CELL / 2;
}
