package dev.defynex.worldsmith.build;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.LinkedHashMap;

/** Terrain sculpting with height maps: smooth, raise, lower, flatten. Grass stays on top, dirt goes under. */
final class Sculpt {
	private Sculpt() {}

	interface Target { double height(int ix, int iz, double now, double blurred); }

	/** Smooths the ground in a rectangle. weight (optional) fades the effect toward the edges. */
	static LinkedHashMap<Long, BlockState> smooth(ServerWorld w, int x0, int z0, int x1, int z1, int yMin, int yMax, int passes, double[][] weight) {
		return run(w, x0, z0, x1, z1, yMin, yMax, passes, weight, (ix, iz, now, blurred) -> blurred);
	}

	static LinkedHashMap<Long, BlockState> brush(ServerWorld w, BlockPos c, int r, ToolSettings.BrushMode mode, ToolSettings.BrushShape shape) {
		int x0 = c.getX() - r, x1 = c.getX() + r, z0 = c.getZ() - r, z1 = c.getZ() + r;
		int yMin = Math.max(w.getBottomY(), c.getY() - r * 2 - 2), yMax = Math.min(w.getTopYInclusive() - 1, c.getY() + r * 2 + 2);
		int n = 2 * r + 1;
		double[][] weight = new double[n][n];
		for (int i = 0; i < n; i++)
			for (int j = 0; j < n; j++) {
				double d = Math.sqrt((i - r) * (i - r) + (j - r) * (j - r));
				weight[i][j] = shape == ToolSettings.BrushShape.CUBE ? 1 : Math.max(0, 1 - d / (r + 0.5));
			}
		int centerTop = Tools.top(w, c.getX(), c.getZ(), yMin, yMax);
		int amount = Math.max(1, (int) Math.round(r / 3.0));
		return switch (mode) {
			case SMOOTH -> run(w, x0, z0, x1, z1, yMin, yMax, 2, weight, (ix, iz, now, blurred) -> blurred);
			case RAISE -> run(w, x0, z0, x1, z1, yMin, yMax, 0, null, (ix, iz, now, b) -> now + Math.round(weight[ix][iz] * amount));
			case LOWER -> run(w, x0, z0, x1, z1, yMin, yMax, 0, null, (ix, iz, now, b) -> now - Math.round(weight[ix][iz] * amount));
			case FLATTEN -> run(w, x0, z0, x1, z1, yMin, yMax, 0, null, (ix, iz, now, b) -> weight[ix][iz] > 0.05 ? centerTop : now);
			default -> new LinkedHashMap<>();
		};
	}

	private static LinkedHashMap<Long, BlockState> run(ServerWorld w, int x0, int z0, int x1, int z1, int yMin, int yMax, int passes, double[][] weight, Target target) {
		int nx = x1 - x0 + 1, nz = z1 - z0 + 1;
		int[][] h = new int[nx][nz];
		for (int i = 0; i < nx; i++) for (int j = 0; j < nz; j++) h[i][j] = Tools.top(w, x0 + i, z0 + j, yMin, yMax);
		double[][] cur = new double[nx][nz];
		for (int i = 0; i < nx; i++) for (int j = 0; j < nz; j++) cur[i][j] = h[i][j];
		for (int p = 0; p < passes; p++) {
			double[][] next = new double[nx][nz];
			for (int i = 0; i < nx; i++)
				for (int j = 0; j < nz; j++) {
					if (h[i][j] < yMin) { next[i][j] = cur[i][j]; continue; }
					double sum = 0, wsum = 0;
					for (int di = -1; di <= 1; di++)
						for (int dj = -1; dj <= 1; dj++) {
							int a = i + di, b = j + dj;
							if (a < 0 || b < 0 || a >= nx || b >= nz || h[a][b] < yMin) continue;
							double k = (di == 0 ? 2 : 1) * (dj == 0 ? 2 : 1);
							sum += cur[a][b] * k;
							wsum += k;
						}
					next[i][j] = wsum == 0 ? cur[i][j] : sum / wsum;
				}
			cur = next;
		}
		LinkedHashMap<Long, BlockState> plan = new LinkedHashMap<>();
		BlockPos.Mutable m = new BlockPos.Mutable();
		BlockState air = Blocks.AIR.getDefaultState();
		for (int i = 0; i < nx; i++)
			for (int j = 0; j < nz; j++) {
				int old = h[i][j];
				if (old < yMin) continue; // no ground in this column
				double goal = target.height(i, j, old, cur[i][j]);
				if (weight != null && passes > 0) goal = old + (goal - old) * weight[i][j];
				int now = (int) Math.round(Math.max(yMin, Math.min(yMax, goal)));
				if (now == old) continue;
				int x = x0 + i, z = z0 + j;
				BlockState top = w.getBlockState(m.set(x, old, z));
				BlockState under = w.getBlockState(m.set(x, old - 1, z));
				if (!Tools.solid(under)) under = top;
				if (top.isOf(Blocks.GRASS_BLOCK) || top.isOf(Blocks.MYCELIUM) || top.isOf(Blocks.PODZOL)) {
					if (!Tools.solid(under) || under.isOf(top.getBlock())) under = Blocks.DIRT.getDefaultState();
				}
				if (now > old) {
					plan.put(m.set(x, old, z).asLong(), under);
					for (int y = old + 1; y < now; y++) plan.put(m.set(x, y, z).asLong(), under);
					plan.put(m.set(x, now, z).asLong(), top);
					// plants on the old surface get buried; one on top would float, so drop it
				} else {
					for (int y = old; y > now; y--) plan.put(m.set(x, y, z).asLong(), air);
					plan.put(m.set(x, now, z).asLong(), top);
					BlockState above = w.getBlockState(m.set(x, old + 1, z));
					if (!above.isAir() && above.isReplaceable()) plan.put(m.asLong(), air);
				}
			}
		return plan;
	}
}
