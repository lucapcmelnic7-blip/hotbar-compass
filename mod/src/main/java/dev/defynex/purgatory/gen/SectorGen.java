package dev.defynex.purgatory.gen;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Builds a chunk of a sector column by column from pure functions of (seed, x, z). Run by {@link Builder}. */
public abstract class SectorGen {
	public void build(ServerWorld w, int cx, int cz) {
		long seed = w.getSeed();
		Col col = new Col(w);
		for (int dx = 0; dx < 16; dx++) {
			for (int dz = 0; dz < 16; dz++) {
				col.x = cx * 16 + dx;
				col.z = cz * 16 + dz;
				column(col, seed, col.x, col.z);
			}
		}
	}

	protected abstract void column(Col c, long seed, int x, int z);

	/** Writes into one column through the world, so light and clients stay correct. */
	public static final class Col {
		static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
		final ServerWorld w;
		final BlockPos.Mutable p = new BlockPos.Mutable();
		int x, z;

		Col(ServerWorld w) { this.w = w; }

		public void set(int y, BlockState s) {
			if (y < 0 || y > 255) return;
			p.set(x, y, z);
			if (s.isAir() && w.getBlockState(p).isAir()) return;
			w.setBlockState(p, s, FLAGS);
		}

		public void fill(int y0, int y1, BlockState s) {
			for (int y = Math.max(0, y0); y <= Math.min(255, y1); y++) set(y, s);
		}
	}

	static double dist(double ax, double az, double bx, double bz) {
		double dx = ax - bx, dz = az - bz;
		return Math.sqrt(dx * dx + dz * dz);
	}
}
