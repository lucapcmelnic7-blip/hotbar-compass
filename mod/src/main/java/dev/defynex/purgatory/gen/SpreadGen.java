package dev.defynex.purgatory.gen;

import dev.defynex.purgatory.Sector;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.Blocks;
import net.minecraft.block.NetherPortalBlock;
import net.minecraft.util.math.Direction;

/** Sector X: a lava sea, stepping stones, deadly portals in the air, and the barrel. */
public class SpreadGen extends SectorGen {
	public static final int LAVA = 30, BASE = 40, STEP = 3;

	/** Unit vector from the start to the exit, and its length. */
	public static double[] path(long seed) {
		double[] e = Sector.SPREAD.exit(seed);
		double len = Math.hypot(e[0], e[1]);
		return new double[]{e[0] / len, e[1] / len, len};
	}

	public static double[] hole(long seed) {
		double[] e = Sector.SPREAD.exit(seed), u = path(seed);
		return new double[]{e[0] + u[0] * 5, e[1] + u[1] * 5};
	}

	@Override
	protected void column(Col c, long seed, int x, int z) {
		c.set(0, Blocks.BEDROCK.getDefaultState());
		c.fill(1, 12, Blocks.BASALT.getDefaultState());
		c.fill(13, LAVA, Blocks.LAVA.getDefaultState());
		double[] u = path(seed), e = Sector.SPREAD.exit(seed), hole = hole(seed);
		double px = x + 0.5, pz = z + 0.5;
		double t = px * u[0] + pz * u[1], w = -px * u[1] + pz * u[0];

		// start platform
		if (dist(px, pz, 0, 0) < 4.5) { c.fill(LAVA - 4, BASE, Blocks.BLACKSTONE.getDefaultState()); c.set(BASE, Blocks.POLISHED_BLACKSTONE.getDefaultState()); return; }
		// the last big stone, the barrel, and the hole behind it
		double de = dist(px, pz, e[0], e[1]);
		if (de < 9.5 || dist(px, pz, hole[0], hole[1]) < 3.5) {
			if (dist(px, pz, hole[0], hole[1]) < 1.6) return; // the hole: straight down
			int topY = BASE + 1 - (int) (Math.max(0, de - 6) * 0.6);
			c.fill(LAVA - 6, topY, Blocks.BLACKSTONE.getDefaultState());
			c.set(topY, Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState());
			if (x == (int) Math.floor(e[0]) && z == (int) Math.floor(e[1])) {
				Direction face = Direction.getFacing(-u[0], 0, -u[1]);
				c.set(topY + 1, Blocks.BARREL.getDefaultState().with(BarrelBlock.FACING, face));
			}
			return;
		}
		// stepping stones along the path
		int k = (int) Math.round(t / STEP);
		if (k >= 2 && k * STEP < u[2] - 9.5) {
			double jw = (Noise.hash(seed + 21, k) - 0.5) * 3.2;
			double ix = u[0] * k * STEP - u[1] * jw, iz = u[1] * k * STEP + u[0] * jw;
			if (dist(px, pz, ix, iz) <= 1.25) {
				int y = BASE + (int) Math.round(Math.sin(k * 0.7) * 1.5);
				c.fill(y - 3, y, Blocks.BLACKSTONE.getDefaultState());
				c.set(y, Blocks.BASALT.getDefaultState());
				return;
			}
		}
		// decoy stones scattered everywhere
		int gx = Math.floorDiv(x, 9), gz = Math.floorDiv(z, 9);
		if (Noise.hash(seed + 23, gx, gz) < 0.35) {
			double sx = gx * 9 + 2 + Noise.hash(seed + 24, gx, gz) * 5, sz = gz * 9 + 2 + Noise.hash(seed + 25, gx, gz) * 5;
			if (dist(px, pz, sx, sz) <= 1.3) {
				int y = 37 + (int) (Noise.hash(seed + 26, gx, gz) * 8);
				c.fill(y - 2, y, Blocks.BLACKSTONE.getDefaultState());
				return;
			}
		}
		// portals floating in the air, kept off the true path
		int qx = Math.floorDiv(x, 7), qz = Math.floorDiv(z, 7);
		if (Noise.hash(seed + 31, qx, qz) < 0.55) {
			int ox = qx * 7 + 1 + (int) (Noise.hash(seed + 32, qx, qz) * 4), oz = qz * 7 + 1 + (int) (Noise.hash(seed + 33, qx, qz) * 4);
			boolean alongX = Noise.hash(seed + 34, qx, qz) < 0.5;
			double ot = (ox + 0.5) * u[0] + (oz + 0.5) * u[1], ow = -(ox + 0.5) * u[1] + (oz + 0.5) * u[0];
			boolean onPath = ot > -6 && ot < u[2] + 12 && Math.abs(ow) < 3.5;
			boolean nearStart = dist(ox, oz, 0, 0) < 8;
			boolean mine = alongX ? (z == oz && (x == ox || x == ox + 1)) : (x == ox && (z == oz || z == oz + 1));
			if (mine && !onPath && !nearStart) {
				int y = 41 + (int) (Noise.hash(seed + 35, qx, qz) * 6);
				c.fill(y, y + 2, Blocks.NETHER_PORTAL.getDefaultState().with(NetherPortalBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z));
			}
		}
	}
}
