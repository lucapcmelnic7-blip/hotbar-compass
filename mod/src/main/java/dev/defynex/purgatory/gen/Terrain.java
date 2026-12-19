package dev.defynex.purgatory.gen;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;

/**
 * One sector's endless landscape. Everything is a pure function of (seed, x, z), so the generator,
 * the spawn finder and the gameplay checks always agree on where the ground and the exits are.
 */
public interface Terrain {
	/** Fill one column (y 0..255). */
	void column(Col c, long seed, int x, int z);

	/** The highest solid block in this column (for heightmaps, spawns and the "is there ground here" checks). */
	int top(long seed, int x, int z);

	/** Sea / fluid level the generator reports (only informational). */
	/** For tests: a camera {x, y, z, yaw, pitch} looking at something this sector is proud of, or null. */
	default double[] showcase(long seed) { return null; }

	default int sea() { return 0; }

	BlockState AIR = Blocks.AIR.getDefaultState();

	/** Writes straight into the chunk's sections while it is being generated: fast, no updates, no lighting work. */
	final class Col {
		private final Chunk chunk;
		private final BlockState[] sample;
		int lx, lz;

		public Col(Chunk chunk) { this.chunk = chunk; this.sample = null; }

		public Col(BlockState[] sample) { this.chunk = null; this.sample = sample; }

		public void set(int y, BlockState s) {
			if (y < 0 || y > 255) return;
			if (sample != null) { sample[y] = s; return; }
			ChunkSection sec = chunk.getSection(chunk.getSectionIndex(y));
			sec.setBlockState(lx, y & 15, lz, s, false);
		}

		public void fill(int y0, int y1, BlockState s) {
			for (int y = Math.max(0, y0); y <= Math.min(255, y1); y++) set(y, s);
		}

		public BlockState get(int y) {
			if (y < 0 || y > 255) return AIR;
			if (sample != null) return sample[y] == null ? AIR : sample[y];
			return chunk.getSection(chunk.getSectionIndex(y)).getBlockState(lx, y & 15, lz);
		}
	}

	static double dist(double ax, double az, double bx, double bz) {
		double dx = ax - bx, dz = az - bz;
		return Math.sqrt(dx * dx + dz * dz);
	}
}
