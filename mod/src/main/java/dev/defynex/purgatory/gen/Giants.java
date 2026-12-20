package dev.defynex.purgatory.gen;

import dev.defynex.purgatory.Notes;
import dev.defynex.purgatory.Sector;
import dev.defynex.purgatory.gen.terrain.ForestTerrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.SnowBlock;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.Chunk;

/**
 * The Frozen Wood's giants: spruces and pale oaks four or five times the height of any vanilla tree, with flared roots,
 * drooping tiers of snow-laden branches, and pale moss hanging from them. Some are long dead, bare and broken.
 * Placed one chunk at a time, each a pure function of the seed, so a tree that spans chunks always lines up.
 */
public final class Giants {
	private Giants() {}

	private static final int CELL = 36, REACH = 18;

	enum Kind { SPRUCE, PALE, DEAD }

	record Tree(Kind kind, double x, double z, int ground, int height, double radius, double crown, long seed) {}

	private static Tree tree(long seed, int cx, int cz) {
		if (Noise.hash(seed + 300, cx, cz) > 0.62) return null;
		double x = cx * CELL + 6 + Noise.hash(seed + 301, cx, cz) * (CELL - 12), z = cz * CELL + 6 + Noise.hash(seed + 302, cx, cz) * (CELL - 12);
		// keep the way in, every way out and the Author's note in the open
		if (Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < 16) return null;
		double[] e = Exits.nearest(seed, x, z);
		if (e != null && Terrain.dist(x, z, e[0], e[1]) < 26) return null;
		int[] n = Notes.pos(Sector.FOREST, seed);
		if (Terrain.dist(x, z, n[0], n[1]) < 10) return null;
		double k = Noise.hash(seed + 303, cx, cz);
		Kind kind = k < 0.58 ? Kind.SPRUCE : k < 0.88 ? Kind.PALE : Kind.DEAD;
		double size = Noise.hash(seed + 304, cx, cz);
		int ground = ForestTerrain.ground(seed, (int) x, (int) z);
		return switch (kind) {
			case SPRUCE -> new Tree(kind, x, z, ground, 48 + (int) (size * 34), 1.6 + size * 1.3, 9 + size * 5, seed ^ (cx * 31L + cz));
			case PALE -> new Tree(kind, x, z, ground, 34 + (int) (size * 20), 2.2 + size * 1.4, 11 + size * 5, seed ^ (cx * 37L + cz));
			case DEAD -> new Tree(kind, x, z, ground, 30 + (int) (size * 30), 1.5 + size * 1.2, 0, seed ^ (cx * 41L + cz));
		};
	}

	public static void place(StructureWorldAccess w, Chunk chunk, SectorGenerator gen) {
		ChunkPos cp = chunk.getPos();
		int x0 = cp.getStartX(), z0 = cp.getStartZ();
		for (int cx = Math.floorDiv(x0 - REACH, CELL); cx <= Math.floorDiv(x0 + 15 + REACH, CELL); cx++)
			for (int cz = Math.floorDiv(z0 - REACH, CELL); cz <= Math.floorDiv(z0 + 15 + REACH, CELL); cz++) {
				Tree t = tree(gen.seed, cx, cz);
				if (t != null) draw(w, t, x0, z0);
			}
	}

	private static final BlockState SPRUCE_LOG = Blocks.SPRUCE_LOG.getDefaultState(), SPRUCE_WOOD = Blocks.SPRUCE_WOOD.getDefaultState(),
			SPRUCE_LEAVES = Blocks.SPRUCE_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true),
			PALE_LOG = Blocks.PALE_OAK_LOG.getDefaultState(), PALE_WOOD = Blocks.PALE_OAK_WOOD.getDefaultState(),
			PALE_LEAVES = Blocks.PALE_OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true),
			DEAD_LOG = Blocks.STRIPPED_SPRUCE_LOG.getDefaultState(), DEAD_WOOD = Blocks.STRIPPED_SPRUCE_WOOD.getDefaultState(),
			MOSS = Blocks.PALE_HANGING_MOSS.getDefaultState(), SNOW = Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, 2);

	/** Draws the part of a tree that falls in this chunk. */
	private static void draw(StructureWorldAccess w, Tree t, int x0, int z0) {
		BlockPos.Mutable p = new BlockPos.Mutable();
		BlockState log = t.kind == Kind.SPRUCE ? SPRUCE_LOG : t.kind == Kind.PALE ? PALE_LOG : DEAD_LOG;
		BlockState wood = t.kind == Kind.SPRUCE ? SPRUCE_WOOD : t.kind == Kind.PALE ? PALE_WOOD : DEAD_WOOD;
		BlockState leaves = t.kind == Kind.SPRUCE ? SPRUCE_LEAVES : PALE_LEAVES;
		int top = t.ground + t.height;
		double lean = (Noise.hash(t.seed, 1) - 0.5) * 0.08, leanZ = (Noise.hash(t.seed, 2) - 0.5) * 0.08;
		int dead = t.kind == Kind.DEAD ? (int) (t.height * (0.55 + Noise.hash(t.seed, 3) * 0.3)) : t.height;
		for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
			int highestLeaf = -1;
			for (int y = t.ground - 4; y <= top + 3; y++) {
				int h = y - t.ground;
				double tx = t.x + lean * h, tz = t.z + leanZ * h;
				double dx = x + 0.5 - tx, dz = z + 0.5 - tz, d = Math.sqrt(dx * dx + dz * dz);
				// the trunk: flared into roots at the foot, tapering to a point
				double taper = Math.max(0.55, 1 - (double) h / t.height * 0.75);
				double flare = h < 6 ? Math.pow((6 - h) / 6.0, 2) * 2.6 : 0;
				double ang = Math.atan2(dz, dx);
				double roots = h < 4 ? Math.max(0, Math.cos(ang * 5 + t.seed % 7)) * (4 - h) * 0.9 : 0;
				double r = t.radius * taper + flare + roots;
				if (h <= dead && d <= r) {
					BlockState cur = w.getBlockState(p.set(x, y, z));
					if (h < 0 && !cur.isAir() && !cur.isReplaceable()) continue; // roots only fill the gaps under it
					w.setBlockState(p, d > r - 1.2 && h < 6 ? wood : log, 2);
					continue;
				}
				if (t.kind == Kind.DEAD) {
					// bare branches reaching out and up
					if (h > dead * 0.35 && h <= dead && branch(t, x, y, z, h, d, ang, 0.5)) w.setBlockState(p.set(x, y, z), wood, 2);
					continue;
				}
				if (leaf(t, x, y, z, h, d, ang)) {
					BlockState cur = w.getBlockState(p.set(x, y, z));
					if (cur.isAir() || cur.isReplaceable()) { w.setBlockState(p, leaves, 2); highestLeaf = y; }
				} else if (branch(t, x, y, z, h, d, ang, 0.75)) {
					w.setBlockState(p.set(x, y, z), wood.with(PillarBlock.AXIS, Math.abs(dx) > Math.abs(dz) ? Direction.Axis.X : Direction.Axis.Z), 2);
				}
			}
			if (highestLeaf > 0) {
				// snow lies on the top of the crown; pale moss hangs below the lowest leaves of the pale oaks
				if (w.getBlockState(p.set(x, highestLeaf + 1, z)).isAir()) w.setBlockState(p, SNOW, 2);
			}
			if (t.kind == Kind.PALE) moss(w, t, x, z, p);
		}
	}

	/** Tiers of drooping branches for the spruces; a broad, lumpy crown for the pale oaks. */
	private static boolean leaf(Tree t, int x, int y, int z, int h, double d, double ang) {
		if (t.kind == Kind.SPRUCE) {
			double start = t.height * 0.28;
			if (h < start || h > t.height + 2) return false;
			double u = (h - start) / (t.height + 2 - start); // 0 at the bottom of the crown, 1 at the tip
			double tier = ((h - start) % 6) / 6.0;            // each tier droops: wide at its bottom, narrow at its top
			double R = t.crown * Math.pow(1 - u, 0.95) * (0.62 + 0.38 * (1 - tier));
			R *= 0.85 + 0.15 * Math.cos(ang * 7 + h);
			if (d > R) return false;
			return Noise.hash3(t.seed + 5, x, y, z) > 0.12 || d < R - 1.5;
		}
		double cy = t.height * 0.82;
		double dy = (h - cy) / (t.crown * 0.55);
		double lump = 0.8 + 0.35 * Noise.value3(t.seed + 6, x / 5.0, y / 4.0, z / 5.0);
		double q = (d / t.crown) * (d / t.crown) + dy * dy;
		return q < lump && (Noise.hash3(t.seed + 7, x, y, z) > 0.1 || q < lump - 0.25);
	}

	/** A few long branches, each a line out and up from the trunk. */
	private static boolean branch(Tree t, int x, int y, int z, int h, double d, double ang, double from) {
		int n = t.kind == Kind.DEAD ? 7 : 5;
		for (int i = 0; i < n; i++) {
			double bh = t.height * (from + (1 - from) * 0.9 * Noise.hash(t.seed + 10, i));
			double ba = Noise.hash(t.seed + 11, i) * Math.PI * 2;
			double len = (t.kind == Kind.DEAD ? 6 : t.crown * 0.7) * (0.6 + 0.4 * Noise.hash(t.seed + 12, i));
			double rise = t.kind == Kind.DEAD ? 0.7 : -0.15;
			double along = d * Math.cos(ang - ba);
			if (along < 0.5 || along > len) continue;
			double side = Math.abs(d * Math.sin(ang - ba));
			double by = bh + along * rise;
			if (side < 0.7 && Math.abs(h - by) < 0.7) return true;
		}
		return false;
	}

	private static void moss(StructureWorldAccess w, Tree t, int x, int z, BlockPos.Mutable p) {
		if (Noise.hash(t.seed + 20, x, z) > 0.3) return;
		int lo = t.ground + (int) (t.height * 0.5), hi = t.ground + t.height + 4;
		for (int y = lo; y <= hi; y++) {
			if (!w.getBlockState(p.set(x, y, z)).isOf(Blocks.PALE_OAK_LEAVES) || !w.getBlockState(p.set(x, y - 1, z)).isAir()) continue;
			int len = 1 + (int) (Noise.hash(t.seed + 21, x, z) * 4);
			for (int k = 1; k <= len; k++) {
				if (!w.getBlockState(p.set(x, y - k, z)).isAir()) break;
				w.setBlockState(p, MOSS.with(Properties.TIP, k == len), 2);
			}
			return;
		}
	}
}
