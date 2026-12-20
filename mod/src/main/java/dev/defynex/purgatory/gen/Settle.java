package dev.defynex.purgatory.gen;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.Chunk;

/**
 * The last pass over a chunk on the ground: nothing hangs in the air. Fallen logs and boulders over a drop go,
 * and then every plant, carpet and snow layer left without something to stand on.
 */
final class Settle {
	private Settle() {}

	static void chunk(StructureWorldAccess w, Chunk chunk) {
		var cp = chunk.getPos();
		int x0 = cp.getStartX(), z0 = cp.getStartZ();
		int lo = w.getBottomY() + 1, hi = w.getTopYInclusive() - 1;
		BlockPos.Mutable m = new BlockPos.Mutable(), b = new BlockPos.Mutable();
		for (int pass = 0; pass < 2; pass++) {
			for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) for (int y = hi; y > lo; y--) {
				BlockState s = w.getBlockState(m.set(x, y, z));
				if (s.isAir()) continue;
				if (loose(s)) {
					if (!air(w, b.set(x, y - 1, z)) || !air(w, b.set(x, y - 2, z))) continue;
					// a lone block or a fallen log with nothing under it and little round it
					int open = 0;
					for (Direction d : Direction.Type.HORIZONTAL) if (air(w, b.set(x + d.getOffsetX(), y, z + d.getOffsetZ()))) open++;
					boolean log = s.isIn(BlockTags.LOGS);
					if (open >= (log ? 2 : 3)) w.setBlockState(m, Blocks.AIR.getDefaultState(), 2);
				} else if (sits(s) && !s.canPlaceAt(w, m)) {
					w.setBlockState(m, Blocks.AIR.getDefaultState(), 2);
					if (s.contains(net.minecraft.block.TallPlantBlock.HALF)) {
						BlockState up = w.getBlockState(b.set(x, y + 1, z));
						if (up.isOf(s.getBlock())) w.setBlockState(b, Blocks.AIR.getDefaultState(), 2);
					}
				}
			}
		}
	}

	private static boolean air(StructureWorldAccess w, BlockPos p) { return w.getBlockState(p).isAir(); }

	/** Natural loose things that may be left over a drop. */
	private static boolean loose(BlockState s) {
		if (s.isIn(BlockTags.LOGS) && s.contains(PillarBlock.AXIS) && s.get(PillarBlock.AXIS) != Direction.Axis.Y) return true;
		return s.isOf(Blocks.MOSSY_COBBLESTONE) || s.isOf(Blocks.COBBLESTONE) || s.isOf(Blocks.PALE_MOSS_BLOCK) || s.isOf(Blocks.MOSS_BLOCK)
				|| s.isOf(Blocks.SNOW_BLOCK) || s.isOf(Blocks.DIRT) || s.isOf(Blocks.COARSE_DIRT) || s.isOf(Blocks.PODZOL) || s.isOf(Blocks.GRASS_BLOCK);
	}

	/** Things that need ground under them. */
	private static boolean sits(BlockState s) {
		return s.isIn(BlockTags.FLOWERS) || s.isIn(BlockTags.REPLACEABLE_BY_TREES) || s.isOf(Blocks.SNOW) || s.isOf(Blocks.PALE_MOSS_CARPET)
				|| s.isOf(Blocks.MOSS_CARPET) || s.isOf(Blocks.BROWN_MUSHROOM) || s.isOf(Blocks.RED_MUSHROOM) || s.isOf(Blocks.SWEET_BERRY_BUSH)
				|| s.isOf(Blocks.DEAD_BUSH) || s.isOf(Blocks.LEAF_LITTER) || s.isIn(BlockTags.SAPLINGS);
	}
}
