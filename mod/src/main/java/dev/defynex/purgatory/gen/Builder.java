package dev.defynex.purgatory.gen;

import dev.defynex.purgatory.Purgatory;
import dev.defynex.purgatory.Sector;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * Purgatory's terrain is placed by code, chunk by chunk, as chunks load (the dimensions themselves are empty).
 * A bedrock block at the chunk's corner on y=0 marks it as built.
 */
public final class Builder {
	private Builder() {}

	private static final Deque<Object[]> queue = new ArrayDeque<>();
	private static final Set<String> queued = new HashSet<>();

	public static SectorGen gen(Sector s) {
		return switch (s) {
			case STILL_WATER -> LAKE;
			case RIDGE -> RIDGE;
			case HOLLOW_WOOD -> WOOD;
			case SPREAD -> SPREAD;
		};
	}

	private static final SectorGen LAKE = new LakeGen(), RIDGE = new RidgeGen(), WOOD = new WoodGen(), SPREAD = new SpreadGen();

	private static boolean built(ServerWorld w, int cx, int cz) {
		return w.getBlockState(new BlockPos(cx * 16, 0, cz * 16)).isOf(Blocks.BEDROCK);
	}

	public static void onLoad(ServerWorld w, WorldChunk chunk) {
		Sector s = Sector.of(w.getRegistryKey());
		if (s == null) return;
		ChunkPos cp = chunk.getPos();
		if (chunk.getBlockState(new BlockPos(cp.getStartX(), 0, cp.getStartZ())).isOf(Blocks.BEDROCK)) return;
		String k = s.id + cp.x + "," + cp.z;
		if (queued.add(k)) queue.add(new Object[]{w, cp, k});
	}

	/** Builds a few queued chunks every tick. */
	public static void tick(MinecraftServer server) {
		long start = System.nanoTime();
		while (!queue.isEmpty() && System.nanoTime() - start < 25_000_000L) {
			Object[] job = queue.poll();
			ServerWorld w = (ServerWorld) job[0];
			ChunkPos cp = (ChunkPos) job[1];
			queued.remove((String) job[2]);
			if (!w.isChunkLoaded(cp.x, cp.z)) continue;
			ensure(w, cp.x, cp.z);
		}
	}

	/** Builds this chunk now if it is not built yet. */
	public static void ensure(ServerWorld w, int cx, int cz) {
		Sector s = Sector.of(w.getRegistryKey());
		if (s == null) return;
		w.getChunk(cx, cz);
		if (built(w, cx, cz)) return;
		try {
			gen(s).build(w, cx, cz);
			w.setBlockState(new BlockPos(cx * 16, 0, cz * 16), Blocks.BEDROCK.getDefaultState(), SectorGen.Col.FLAGS);
		} catch (Exception e) {
			Purgatory.LOGGER.error("Could not build {} chunk {} {}", s.id, cx, cz, e);
		}
	}

	/** Builds everything within r chunks of a block position. */
	public static void around(ServerWorld w, double x, double z, int r) {
		int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
		for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) ensure(w, cx + dx, cz + dz);
	}
}
