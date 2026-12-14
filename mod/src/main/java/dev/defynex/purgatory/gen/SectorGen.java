package dev.defynex.purgatory.gen;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;

/** Builds a whole chunk of a sector column by column from pure functions of (seed, x, z). */
public abstract class SectorGen extends Feature<DefaultFeatureConfig> {
	protected SectorGen() {
		super(DefaultFeatureConfig.CODEC);
	}

	@Override
	public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
		StructureWorldAccess w = ctx.getWorld();
		long seed = w.getSeed();
		int x0 = ctx.getOrigin().getX() & ~15, z0 = ctx.getOrigin().getZ() & ~15;
		Col col = new Col(w);
		for (int dx = 0; dx < 16; dx++) {
			for (int dz = 0; dz < 16; dz++) {
				col.x = x0 + dx;
				col.z = z0 + dz;
				column(col, seed, x0 + dx, z0 + dz);
			}
		}
		return true;
	}

	protected abstract void column(Col c, long seed, int x, int z);

	/** Writes into one column. */
	public static final class Col {
		final StructureWorldAccess w;
		final BlockPos.Mutable p = new BlockPos.Mutable();
		int x, z;

		Col(StructureWorldAccess w) { this.w = w; }

		public void set(int y, BlockState s) {
			if (y < 0 || y > 255) return;
			w.setBlockState(p.set(x, y, z), s, 2);
		}

		public void fill(int y0, int y1, BlockState s) {
			for (int y = Math.max(0, y0); y <= Math.min(255, y1); y++) w.setBlockState(p.set(x, y, z), s, 2);
		}
	}

	static double dist(double ax, double az, double bx, double bz) {
		double dx = ax - bx, dz = az - bz;
		return Math.sqrt(dx * dx + dz * dz);
	}
}
