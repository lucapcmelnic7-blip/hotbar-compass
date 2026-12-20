package dev.defynex.purgatory.gen;

import dev.defynex.purgatory.Purgatory;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.loot.LootTable;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;

/** Most barrels and chests in Purgatory hold a little food: bread, apples, a potato, now and then a torch. */
public final class Supplies {
	private Supplies() {}

	public static final RegistryKey<LootTable> TABLE = RegistryKey.of(RegistryKeys.LOOT_TABLE, Identifier.of(Purgatory.MOD_ID, "chests/supplies"));

	private static boolean box(BlockState s) { return s.isOf(Blocks.BARREL) || s.isOf(Blocks.CHEST); }

	public static void fill(StructureWorldAccess w, Chunk chunk, long seed) {
		ChunkPos cp = chunk.getPos();
		BlockPos.Mutable p = new BlockPos.Mutable();
		ChunkSection[] sections = chunk.getSectionArray();
		for (int si = 0; si < sections.length; si++) {
			ChunkSection sec = sections[si];
			if (sec == null || sec.isEmpty() || !sec.hasAny(Supplies::box)) continue;
			int y0 = chunk.sectionIndexToCoord(si) << 4;
			for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
				BlockState st = sec.getBlockState(x, y, z);
				if (!box(st)) continue;
				p.set(cp.getStartX() + x, y0 + y, cp.getStartZ() + z);
				// about two in three hold something
				if (Noise.hash3(seed + 999, p.getX(), p.getY(), p.getZ()) > 0.66) continue;
				if (w.getBlockEntity(p) == null) w.setBlockState(p, st, 2); // made by the terrain: give it its contents holder
				if (w.getBlockEntity(p) instanceof LootableContainerBlockEntity be && be.isEmpty() && be.getLootTable() == null)
					be.setLootTable(TABLE, Noise.hash3(seed + 998, p.getX(), p.getY(), p.getZ()) > 0.5 ? p.asLong() : ~p.asLong());
			}
		}
	}
}
