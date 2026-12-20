package dev.defynex.purgatory;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;

/**
 * The ground round the skull: the land eased smoothly up or down to meet it, trees cleared off its slopes,
 * and a dark pond before its mouth with a causeway through the middle.
 */
public final class Shrine {
	private Shrine() {}

	/** How far out the land is reshaped round the skull. */
	static final int BLEND = 20;

	/** Reshapes the ground round {@code box} (the placed skull) whose mouth faces {@code face}. Returns the protected box. */
	public static BlockBox shape(ServerWorld w, BlockBox box, Direction face) {
		int ground = box.getMinY() - 1;
		int fx = face.getOffsetX(), fz = face.getOffsetZ();
		int rx = -fz, rz = fx; // to the right of the face
		double cx = (box.getMinX() + box.getMaxX()) / 2.0 + 0.5, cz = (box.getMinZ() + box.getMaxZ()) / 2.0 + 0.5;
		double half = (face.getAxis() == Direction.Axis.X ? box.getBlockCountX() : box.getBlockCountZ()) / 2.0;
		var rnd = w.getRandom();
		BlockPos.Mutable m = new BlockPos.Mutable();
		int pad = BLEND + 26;
		for (int x = box.getMinX() - pad; x <= box.getMaxX() + pad; x++) {
			for (int z = box.getMinZ() - pad; z <= box.getMaxZ() + pad; z++) {
				int dx = Math.max(0, Math.max(box.getMinX() - x, x - box.getMaxX()));
				int dz = Math.max(0, Math.max(box.getMinZ() - z, z - box.getMaxZ()));
				double out = Math.sqrt(dx * dx + dz * dz);
				// where this column is relative to the mouth: a = ahead of it, b = to the side
				double px = x + 0.5 - cx, pz = z + 0.5 - cz;
				double a = px * fx + pz * fz - half, b = px * rx + pz * rz;
				double lake = Math.pow((a - 13) / 12.0, 2) + Math.pow(b / 14.0, 2);
				boolean inLake = a > 1 && lake < 1;
				double reach = BLEND + (a > 0 ? 12 : 0);
				if (out > reach && !inLake) continue;
				int top = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
				// skip down past logs, so trees don't count as ground
				while (top > w.getBottomY() && isTree(w.getBlockState(m.set(x, top, z)))) top--;
				BlockState surface = surface(w.getBlockState(m.set(x, top, z)));
				if (out == 0) {
					// under the skull: solid down to the old ground
					for (int y = top + 1; y <= ground; y++) w.setBlockState(m.set(x, y, z), y == ground ? surface : Blocks.DIRT.getDefaultState(), 2);
					continue;
				}
				// a ragged edge, so the reshaped ground has no straight seams
				double wob = (Math.sin(x * 0.31 + z * 0.17) + Math.sin(x * 0.13 - z * 0.29)) * 2.2;
				double t = Math.max(0, Math.min(1, (out + wob) / reach));
				t = t * t * (3 - 2 * t);
				int h = (int) Math.round(ground + (top - ground) * t);
				// clear everything above the new ground near the skull (trees, overhangs); further out only what sits too high
				int clearTo = Math.max(top, h) + (t < 0.75 ? 40 : 6);
				for (int y = h + 1; y <= clearTo; y++) {
					BlockState s = w.getBlockState(m.set(x, y, z));
					if (s.isAir()) continue;
					if (t >= 0.75 && !isTree(s) && y > top) continue;
					w.setBlockState(m, Blocks.AIR.getDefaultState(), 2);
				}
				for (int y = Math.min(top, h) - 2; y <= h; y++) {
					BlockState s = y == h ? surface : y > h - 3 ? Blocks.DIRT.getDefaultState() : Blocks.STONE.getDefaultState();
					if (y < top && !w.getBlockState(m.set(x, y, z)).isAir() && y < h - 2) continue;
					w.setBlockState(m.set(x, y, z), s, 2);
				}
				if (inLake) {
					double edge = 1 - lake;
					boolean causeway = Math.abs(b) < 2.6;
					int water = ground - 1;
					if (causeway) {
						// a raised path through the water straight to the mouth
						for (int y = water - 3; y <= ground; y++) w.setBlockState(m.set(x, y, z), y == ground
								? (rnd.nextFloat() < 0.6f ? Blocks.DIRT_PATH : rnd.nextFloat() < 0.5f ? Blocks.COARSE_DIRT : Blocks.GRAVEL).getDefaultState()
								: Blocks.COBBLED_DEEPSLATE.getDefaultState(), 2);
						for (int y = ground + 1; y <= ground + 8; y++) w.setBlockState(m.set(x, y, z), Blocks.AIR.getDefaultState(), 2);
						continue;
					}
					int depth = 1 + (int) Math.round(edge * 4);
					for (int y = water - depth - 1; y <= ground + 8; y++) {
						BlockState s = y < water - depth ? (rnd.nextFloat() < 0.5f ? Blocks.MUD : Blocks.CLAY).getDefaultState()
								: y <= water ? Blocks.WATER.getDefaultState() : Blocks.AIR.getDefaultState();
						w.setBlockState(m.set(x, y, z), s, 2);
					}
					// reeds and lilies at the margins
					if (edge < 0.25 && rnd.nextFloat() < 0.25f) w.setBlockState(m.set(x, water + 1, z), Blocks.LILY_PAD.getDefaultState(), 2);
				} else if (t < 0.9 && surface.isOf(Blocks.GRASS_BLOCK) && rnd.nextFloat() < 0.18f) {
					w.setBlockState(m.set(x, h + 1, z), (rnd.nextFloat() < 0.8f ? Blocks.SHORT_GRASS : Blocks.FERN).getDefaultState(), 2);
				}
			}
		}
		int r = BLEND + 12;
		return new BlockBox(box.getMinX() - r, ground - 10, box.getMinZ() - r, box.getMaxX() + r, box.getMaxY() + 12, box.getMaxZ() + r);
	}

	private static boolean isTree(BlockState s) {
		return s.isIn(BlockTags.LOGS) || s.isIn(BlockTags.LEAVES) || s.isOf(Blocks.MUSHROOM_STEM) || s.isOf(Blocks.BROWN_MUSHROOM_BLOCK)
				|| s.isOf(Blocks.RED_MUSHROOM_BLOCK) || s.isOf(Blocks.VINE) || s.isOf(Blocks.BAMBOO);
	}

	/** Keep the land's own top (grass, sand, snow...), but never something odd like a leaf or a log. */
	private static BlockState surface(BlockState s) {
		if (s.isOf(Blocks.GRASS_BLOCK) || s.isOf(Blocks.SAND) || s.isOf(Blocks.RED_SAND) || s.isOf(Blocks.PODZOL) || s.isOf(Blocks.SNOW_BLOCK)
				|| s.isOf(Blocks.MYCELIUM) || s.isOf(Blocks.COARSE_DIRT) || s.isOf(Blocks.MUD) || s.isOf(Blocks.STONE) || s.isOf(Blocks.TERRACOTTA))
			return s.getBlock().getDefaultState();
		return Blocks.GRASS_BLOCK.getDefaultState();
	}
}
