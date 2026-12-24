package dev.luca.deflink.pvp;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The blocks around a fight, as they were when it began, plus every change. Only what could be seen from where people
 * stood is kept (reached through air), so nothing hidden in the ground ends up in a file.
 */
public final class Scenes {
	private Scenes() {}

	private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	static Fight.Scene capture(Fight f, World w, List<Object[]> changes) {
		int u = f.unit();
		int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
		for (int[] a : f.frames) for (int o = 1; o + f.stride - 1 < a.length; o += f.stride) {
			if (a[o + 2] == Integer.MIN_VALUE) continue;
			int x = Math.floorDiv(a[o + 1], u), y = Math.floorDiv(a[o + 2], u), z = Math.floorDiv(a[o + 3], u);
			if (o > 1 && a[3] != Integer.MIN_VALUE && (Math.abs(x - Math.floorDiv(a[2], u)) > 60 || Math.abs(z - Math.floorDiv(a[4], u)) > 60)) continue;
			x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); z0 = Math.min(z0, z); z1 = Math.max(z1, z);
		}
		if (x0 > x1) return null;
		Fight.Scene s = new Fight.Scene();
		s.w = Math.min(100, x1 - x0 + 41); s.d = Math.min(100, z1 - z0 + 41); s.h = Math.min(60, y1 - y0 + 24);
		s.x = (x0 + x1) / 2 - s.w / 2; s.z = (z0 + z1) / 2 - s.d / 2; s.y = Math.max(w.getBottomY(), y0 - 6);
		s.h = Math.min(s.h, w.getTopYInclusive() + 1 - s.y);
		if (s.h < 3) return null;
		int n = s.w * s.h * s.d;
		// how each changed place looked at the start
		Map<Integer, BlockState> first = new HashMap<>();
		for (Object[] c : changes) { BlockPos p = (BlockPos) c[1]; int i = s.index(p.getX(), p.getY(), p.getZ()); if (i >= 0) first.putIfAbsent(i, (BlockState) c[2]); }
		boolean[] seen = new boolean[n];
		int[] queue = new int[n];
		int head = 0, tail = 0;
		for (int[] a : f.frames) for (int o = 1; o + f.stride - 1 < a.length; o += f.stride) {
			if (a[o + 2] == Integer.MIN_VALUE) continue;
			int i = s.index(Math.floorDiv(a[o + 1], u), Math.floorDiv(a[o + 2], u) + 1, Math.floorDiv(a[o + 3], u));
			if (i >= 0 && !seen[i]) { seen[i] = true; queue[tail++] = i; }
		}
		s.cells = new short[n];
		Map<BlockState, Integer> pal = new HashMap<>();
		BlockPos.Mutable p = new BlockPos.Mutable();
		while (head < tail) {
			int i = queue[head++], x = i % s.w, z = i / s.w % s.d, y = i / s.w / s.d;
			BlockState now = w.getBlockState(p.set(s.x + x, s.y + y, s.z + z)), then = first.getOrDefault(i, now);
			s.cells[i] = (short) number(s, pal, then);
			if (then.isOpaqueFullCube() && now.isOpaqueFullCube()) continue;
			for (int[] q : SIDES) {
				int a = x + q[0], b = y + q[1], c = z + q[2];
				if (a < 0 || b < 0 || c < 0 || a >= s.w || b >= s.h || c >= s.d) continue;
				int j = (b * s.d + c) * s.w + a;
				if (!seen[j]) { seen[j] = true; queue[tail++] = j; }
			}
		}
		for (Object[] c : changes) {
			BlockPos q = (BlockPos) c[1];
			int i = s.index(q.getX(), q.getY(), q.getZ());
			if (i >= 0 && seen[i]) s.changes.add(new int[]{(Integer) c[0], i, number(s, pal, (BlockState) c[2]), number(s, pal, (BlockState) c[3])});
		}
		return s;
	}

	private static int number(Fight.Scene s, Map<BlockState, Integer> pal, BlockState b) {
		if (b.isAir()) return 1;
		return pal.computeIfAbsent(b, k -> { s.palette.add(BlockArgumentParser.stringifyBlockState(k)); return s.palette.size() + 1; });
	}

	/** Reads a palette from a file. Unknown blocks (other mods) become stone. */
	public static BlockState read(String t) {
		try {
			BlockState b = BlockArgumentParser.block(Registries.BLOCK, t, false).blockState();
			Block k = b.getBlock();
			// drawn by special code in the game, so they'd be holes here
			String id = Registries.BLOCK.getId(k).getPath();
			if (id.endsWith("chest")) return (id.equals("ender_chest") ? Blocks.OBSIDIAN : Blocks.OAK_PLANKS).getDefaultState();
			if (id.endsWith("_bed")) return Blocks.RED_WOOL.getDefaultState();
			return b;
		} catch (Exception e) { return Blocks.STONE.getDefaultState(); }
	}
}
